package com.example.orderguest;

import android.app.AlarmManager;
import android.app.Dialog;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.AppCompatButton;
import androidx.core.content.ContextCompat;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.Calendar;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends AppCompatActivity implements WifiManager.OnWifiStateChangeListener, TableManager.OnTableNumberChangeListener {
    //==============================================================================================
    // 상수 및 변수 선언
    //==============================================================================================
    private static final String TAG = "MainActivity";
    private static final Map<String, MenuInfo> MENU_INFO = new HashMap<>();
    static {
        MENU_INFO.put("대추밀냉면", new MenuInfo("01_mill", 10000));
        MENU_INFO.put("대추비빔면", new MenuInfo("03_bibim", 10000));
        MENU_INFO.put("수제찐만두", new MenuInfo("05_mandoo", 6000));
        MENU_INFO.put("소주", new MenuInfo("10_sojoo", 4000));
        MENU_INFO.put("맥주", new MenuInfo("11_beer", 4000));
        MENU_INFO.put("콜라", new MenuInfo("18_coke", 3000));
        MENU_INFO.put("사이다", new MenuInfo("19_sidar", 3000));
        MENU_INFO.put("환타", new MenuInfo("20_fanta", 3000));
    }

    // 주문 관련 변수
    private final Map<String, Integer> orderCounts = new HashMap<>();
    private final Map<String, TextView> menuViews = new HashMap<>();
    private int currentTableNumber = 1;  // 기본값 1로 설정
    private Button mandooButton;

    // 매니저 클래스 변수
    private DatabaseReference dbRef;
    private SoundManager soundManager;
    private WifiManager wifiManager;
    private TableManager tableManager;
    private OrderManager orderManager;
    private AppUpdateManager appUpdateManager;
    private AppAlarmManager appAlarmManager;
    private Handler timeCheckHandler;
    private ValueEventListener mandooStateListener;
    private Boolean latestMandooSoldOut;

    // INFO 전체화면 오버레이 관련
    private View infoOverlay;
    private DatabaseReference tableStateRef;
    private DatabaseReference isInfoRef;
    private ValueEventListener tableStateListener;
    private ValueEventListener isInfoListener;
    private Boolean latestTableState;
    private Boolean latestIsInfo;

    //==============================================================================================
    // 액티비티 생명주기 메서드
    //==============================================================================================
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (handleInitialChecks()) return;
        
        setupWindowFlags();
        initializeUI();
        initializeManagers();
        setupEventListeners();
        initializeFirebase();
        setupInfoOverlayListener();
        setupMandooStateListener();
        resetInitialState();
        appUpdateManager = new AppUpdateManager(this);
        appUpdateManager.checkForUpdatesOnLaunch();
        
        // 최초 실행 시 알람 설정
        if (appAlarmManager != null) {
            appAlarmManager.setDailyAlarms();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        // 앱 시작 시 불필요한 사운드 재생 제거
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cleanup();
    }

    //==============================================================================================
    // 초기화 관련 메서드
    //==============================================================================================
    private boolean handleInitialChecks() {
        if ("FINISH".equals(getIntent().getAction())) {
            finish();
            return true;
        }

        Calendar calendar = Calendar.getInstance();
        if (calendar.get(Calendar.DAY_OF_WEEK) == Calendar.MONDAY) {
            Toast.makeText(this, "월요일은 휴무일입니다.", Toast.LENGTH_LONG).show();
            finish();
            return true;
        }
        return false;
    }

    private void initializeUI() {
        setContentView(R.layout.activity_main);
        setupScreenOrientation();
        initializeMenuViews();
        initializeInfoOverlay();
    }

    private void initializeInfoOverlay() {
        infoOverlay = findViewById(R.id.infoOverlay);
        if (infoOverlay != null) {
            infoOverlay.setOnClickListener(v -> infoOverlay.setVisibility(View.GONE));
            infoOverlay.setVisibility(View.GONE);
        }
    }

    private void initializeManagers() {
        soundManager = SoundManager.getInstance(this);
        
        // WiFi 매니저 초기화 및 상태 체크
        wifiManager = new WifiManager(this);
        wifiManager.setOnWifiStateChangeListener(this);
        wifiManager.checkWifiState();  // 초기 WiFi 상태 확인
        
        tableManager = new TableManager(this, findViewById(R.id.tableNumber));
        tableManager.setOnTableNumberChangeListener(this);
        
        // TableManager에서 저장된 테이블 번호 가져오기 (실패 시 기본값 1 사용)
        try {
            int savedTableNumber = tableManager.getCurrentTableNumber();
            if (savedTableNumber > 0) {
                currentTableNumber = savedTableNumber;
            }
        } catch (Exception e) {
            // 에러 발생 시 기본값 1 유지
            Log.e(TAG, "테이블 번호 로드 실패", e);
        }
        
        orderManager = new OrderManager(this, currentTableNumber, orderCounts);
        
        // 알람 매니저 초기화
        appAlarmManager = new AppAlarmManager(this);
    }

    private void initializeFirebase() {
        dbRef = FirebaseDatabase.getInstance().getReference();
    }

    private void setupInfoOverlayListener() {
        detachInfoOverlayListeners();

        if (dbRef == null) return;

        tableStateRef = dbRef.child("1_TABLE_ORDERED")
            .child("1_TABLE_STATE")
            .child("t" + currentTableNumber);

        isInfoRef = dbRef.child("1_TABLE_ORDERED")
            .child("2_ORDER_STATE")
            .child("is_info");

        tableStateListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                latestTableState = snapshot.getValue(Boolean.class);
                updateInfoOverlayVisibility();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "테이블 상태 읽기 실패", error.toException());
            }
        };

        isInfoListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                latestIsInfo = snapshot.getValue(Boolean.class);
                updateInfoOverlayVisibility();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "is_info 읽기 실패", error.toException());
            }
        };

        tableStateRef.addValueEventListener(tableStateListener);
        isInfoRef.addValueEventListener(isInfoListener);
    }

    private void detachInfoOverlayListeners() {
        if (tableStateRef != null && tableStateListener != null) {
            tableStateRef.removeEventListener(tableStateListener);
        }
        if (isInfoRef != null && isInfoListener != null) {
            isInfoRef.removeEventListener(isInfoListener);
        }
        tableStateRef = null;
        isInfoRef = null;
        tableStateListener = null;
        isInfoListener = null;
        latestTableState = null;
        latestIsInfo = null;
    }

    private void updateInfoOverlayVisibility() {
        if (infoOverlay == null) return;
        boolean shouldShow = Boolean.FALSE.equals(latestTableState) && Boolean.TRUE.equals(latestIsInfo);
        infoOverlay.setVisibility(shouldShow ? View.VISIBLE : View.GONE);
    }

    //==============================================================================================
    // UI 설정 관련 메서드
    //==============================================================================================
    private void setupWindowFlags() {
        // 화면 켜짐 유지 설정
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_ALLOW_LOCK_WHILE_SCREEN_ON);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        
        View decorView = getWindow().getDecorView();
        int uiOptions = View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN;
        decorView.setSystemUiVisibility(uiOptions);
    }

    private void setupScreenOrientation() {
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
    }

    private void initializeMenuViews() {
        for (Map.Entry<String, MenuInfo> entry : MENU_INFO.entrySet()) {
            String menuName = entry.getKey();
            int menuId = getResources().getIdentifier(
                "menuName_" + entry.getValue().code, 
                "id", 
                getPackageName()
            );
            TextView menuView = findViewById(menuId);
            if (menuView != null) {
                menuViews.put(menuName, menuView);
                menuView.setText(menuName);
            }
        }
        
        mandooButton = findViewById(R.id.menuButton3);
    }

    //==============================================================================================
    // 이벤트 리스너 설정
    //==============================================================================================
    private void setupEventListeners() {
        setupMenuButtons();
        setupMultiMenuButtons();
        setupOrderButton();
        setupOrderedMenuButton();
    }

    private void setupMenuButtons() {
        setupSingleMenuButton(R.id.menuButton1, "대추밀냉면");
        setupSingleMenuButton(R.id.menuButton2, "대추비빔면");
        setupSingleMenuButton(R.id.menuButton3, "수제찐만두");
    }

    private void setupMultiMenuButtons() {
        // 주류 버튼 설정
        findViewById(R.id.menuButton4).setOnClickListener(v -> {
            soundManager.playSound(SoundManager.SOUND_BUTTON);
            showMultiMenuDialog("주류", new String[]{"소주", "맥주"});
        });

        // 음료 버튼 설정
        findViewById(R.id.menuButton5).setOnClickListener(v -> {
            soundManager.playSound(SoundManager.SOUND_BUTTON);
            showMultiMenuDialog("음료", new String[]{"콜라", "사이다", "환타"});
        });
    }

    private void setupSingleMenuButton(int buttonId, String menuName) {
        findViewById(buttonId).setOnClickListener(v -> {
            soundManager.playSound(SoundManager.SOUND_BUTTON);
            showCountDialog(menuName);
        });
    }

    private void showCountDialog(String menuName) {
        Dialog dialog = new Dialog(this, R.style.RoundedCornersDialog);
        dialog.setContentView(R.layout.dialog_menu_count);
        dialog.setCancelable(true);

        TextView titleView = dialog.findViewById(R.id.menuTitle);
        titleView.setText(menuName);

        TextView countText = dialog.findViewById(R.id.tvCount);
        int currentCount = orderCounts.containsKey(menuName) ? orderCounts.get(menuName) : 0;
        countText.setText(String.valueOf(currentCount));

        // 마이너스 버튼
        dialog.findViewById(R.id.btnMinus).setOnClickListener(v -> {
            soundManager.playSound(SoundManager.SOUND_BUTTON);
            int count = Integer.parseInt(countText.getText().toString());
            if (count > 0) {
                countText.setText(String.valueOf(count - 1));
            }
        });

        // 플러스 버튼
        dialog.findViewById(R.id.btnPlus).setOnClickListener(v -> {
            soundManager.playSound(SoundManager.SOUND_BUTTON);
            int count = Integer.parseInt(countText.getText().toString());
            if (count < 99) {
                countText.setText(String.valueOf(count + 1));
            }
        });

        // 확인 버튼
        dialog.findViewById(R.id.btnConfirm).setOnClickListener(v -> {
            int count = Integer.parseInt(countText.getText().toString());
            
            // 수량 저장
            if (count > 0) {
                orderCounts.put(menuName, count);
            } else {
                orderCounts.remove(menuName);
            }
            
            // 메뉴 이름 업데이트
            TextView menuTextView = null;
            switch (menuName) {
                case "대추밀냉면":
                    menuTextView = findViewById(R.id.menuName1);
                    break;
                case "대추비빔면":
                    menuTextView = findViewById(R.id.menuName2);
                    break;
                case "수제찐만두":
                    menuTextView = findViewById(R.id.menuName3);
                    break;
            }
            
            if (menuTextView != null) {
                if (count > 0) {
                    menuTextView.setText(String.format("%s(%d)", menuName, count));
                } else {
                    menuTextView.setText(menuName);
                }
            }
            
            soundManager.playSound(SoundManager.SOUND_CONFIRM);
            dialog.dismiss();
        });

        // 취소 버튼
        dialog.findViewById(R.id.btnCancel).setOnClickListener(v -> {
            soundManager.playSound(SoundManager.SOUND_CANCEL);
            dialog.dismiss();
        });

        dialog.show();
    }

    private void showMultiMenuDialog(String title, String[] menuItems) {
        Dialog dialog = new Dialog(this, R.style.RoundedCornersDialog);
        dialog.setContentView(R.layout.dialog_multi_menu_count);
        dialog.setCancelable(true);

        TextView titleView = dialog.findViewById(R.id.menuTitle);
        titleView.setText(title);

        LinearLayout container = dialog.findViewById(R.id.menuItemsContainer);
        Map<String, TextView> countViews = new HashMap<>();

        // 각 메뉴 아이템에 대한 뷰 생성
        for (String menuName : menuItems) {
            View itemView = getLayoutInflater().inflate(R.layout.item_menu_count, container, false);
            
            TextView nameView = itemView.findViewById(R.id.tvItemName);
            TextView countView = itemView.findViewById(R.id.tvCount);
            ImageButton minusBtn = itemView.findViewById(R.id.btnMinus);
            ImageButton plusBtn = itemView.findViewById(R.id.btnPlus);

            // 가격 표시 제거
            nameView.setText(menuName);
            
            int currentCount = orderCounts.containsKey(menuName) ? orderCounts.get(menuName) : 0;
            countView.setText(String.valueOf(currentCount));
            countViews.put(menuName, countView);

            // 마이너스 버튼
            minusBtn.setOnClickListener(v -> {
                soundManager.playSound(SoundManager.SOUND_BUTTON);
                int count = Integer.parseInt(countView.getText().toString());
                if (count > 0) {
                    countView.setText(String.valueOf(count - 1));
                }
            });

            // 플러스 버튼
            plusBtn.setOnClickListener(v -> {
                soundManager.playSound(SoundManager.SOUND_BUTTON);
                int count = Integer.parseInt(countView.getText().toString());
                if (count < 99) {
                    countView.setText(String.valueOf(count + 1));
                }
            });

            container.addView(itemView);
        }

        // 확인 버튼
        dialog.findViewById(R.id.btnConfirm).setOnClickListener(v -> {
            soundManager.playSound(SoundManager.SOUND_CONFIRM);
            
            // 각 메뉴의 수량 저장 및 표시 텍스트 생성
            StringBuilder displayText = new StringBuilder();
            for (Map.Entry<String, TextView> entry : countViews.entrySet()) {
                String menuName = entry.getKey();
                int count = Integer.parseInt(entry.getValue().getText().toString());
                
                if (count > 0) {
                    orderCounts.put(menuName, count);
                    if (displayText.length() > 0) {
                        displayText.append("\n");
                    }
                    displayText.append(String.format("%s(%d)", menuName, count));
                } else {
                    orderCounts.remove(menuName);
                }
            }

            // 메뉴 이름 업데이트
            TextView menuTextView = null;
            if (title.equals("주류")) {
                menuTextView = findViewById(R.id.menuName4);
            } else if (title.equals("음료")) {
                menuTextView = findViewById(R.id.menuName5);
            }

            if (menuTextView != null) {
                if (displayText.length() > 0) {
                    menuTextView.setText(displayText.toString());
                } else {
                    menuTextView.setText(title);
                }
            }
            
            dialog.dismiss();
        });

        // 취소 버튼
        dialog.findViewById(R.id.btnCancel).setOnClickListener(v -> {
            soundManager.playSound(SoundManager.SOUND_CANCEL);
            dialog.dismiss();
        });

        dialog.show();
    }

    private void setupOrderButton() {
        AppCompatButton orderButton = findViewById(R.id.orderButton);
        orderButton.setOnClickListener(v -> {
            soundManager.playSound(SoundManager.SOUND_CONFIRM);
            orderManager.processOrder();
        });
    }

    private void setupOrderedMenuButton() {
        Button orderedMenuButton = findViewById(R.id.orderedMenuButton);
        orderedMenuButton.setOnClickListener(v -> {
            soundManager.playSound(SoundManager.SOUND_CONFIRM);
            showOrderSummaryDialog();
        });
    }

    private void setupMandooStateListener() {
        dbRef.child("1_TABLE_ORDERED").child("6_OUT_MANDOO")
            .addValueEventListener(new ValueEventListener() {
                @Override
                public void onDataChange(@NonNull DataSnapshot snapshot) {
                    Boolean isSoldOut = snapshot.getValue(Boolean.class);
                    if (isSoldOut != null) {
                        latestMandooSoldOut = isSoldOut;
                        updateMandooButton(isSoldOut);
                    }
                }

                @Override
                public void onCancelled(@NonNull DatabaseError error) {
                    Log.e(TAG, "만두 상태 읽기 실패", error.toException());
                }
            });
    }

    //==============================================================================================
    // 주문 관련 메서드
    //==============================================================================================
    private void updateMenuNameWithCount(String menuName, int count) {
        TextView menuTextView = null;
        Button menuButton = null;

        // 메뉴별 TextView와 Button 찾기
        switch (menuName) {
            case "대추밀냉면":
                menuTextView = findViewById(R.id.menuName1);
                menuButton = findViewById(R.id.menuButton1);
                break;
            case "대추비빔면":
                menuTextView = findViewById(R.id.menuName2);
                menuButton = findViewById(R.id.menuButton2);
                break;
            case "수제찐만두":
                menuTextView = findViewById(R.id.menuName3);
                menuButton = findViewById(R.id.menuButton3);
                break;
            default:
                return;
        }

        if (menuTextView != null && menuButton != null) {
            if (count > 0) {
                // 수량이 있을 때
                menuTextView.setText(String.format("%s(%d)", menuName, count));
                menuButton.setEnabled(true);
            } else {
                // 수량이 0일 때
                menuTextView.setText(menuName);
                menuButton.setEnabled(true);
            }
        }
    }

    private void showOrderSummaryDialog() {
        Dialog dialog = new Dialog(this, R.style.RoundedCornersDialog);
        dialog.setContentView(R.layout.dialog_order_summary);
        dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        // 전체 화면으로 표시
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }

        TextView contentView = dialog.findViewById(R.id.orderContent);
        TextView totalPriceView = dialog.findViewById(R.id.totalPrice);
        Button confirmButton = dialog.findViewById(R.id.btnConfirm);

        DatabaseReference orderRef = dbRef.child("1_TABLE_ORDERED")
            .child("2_ORDER_STATE")
            .child("t" + currentTableNumber);

        orderRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                StringBuilder content = new StringBuilder();
                int totalPrice = 0;

                // 고정된 메뉴 순서 배열 (51_frozen_food는 없을 수 있음, 표시 위치는 가장 하단)
                String[] orderedMenus = {
                    "대추밀냉면", "대추비빔면", "수제찐만두",
                    "소주", "맥주",
                    "콜라", "사이다", "환타"
                };

                // 정해진 순서대로 메뉴 표시
                for (String menuName : orderedMenus) {
                    MenuInfo menuInfo = MENU_INFO.get(menuName);
                    if (menuInfo != null) {
                        DataSnapshot menuSnapshot = snapshot.child(menuInfo.code);
                        if (menuSnapshot.exists()) {
                            Integer count = menuSnapshot.getValue(Integer.class);
                            if (count != null && count > 0) {
                                int price = menuInfo.price * count;
                                content.append(String.format(Locale.getDefault(),
                                    "%s - %d개 - %,d원\n",
                                    menuName, count, price));
                                totalPrice += price;
                            }
                        }
                    }
                }

                // 냉동식품(51_frozen_food): 외부 프로그램이 올리는 임의 항목을 그대로 읽어서 맨 아래에 표시
                DataSnapshot frozenSnapshot = snapshot.child("51_frozen_food");
                if (frozenSnapshot.exists()) {
                    for (DataSnapshot child : frozenSnapshot.getChildren()) {
                        String itemName = child.getKey();
                        Object val = child.getValue();
                        int itemPrice = 0;
                        if (val instanceof Number) {
                            itemPrice = ((Number) val).intValue();
                        }
                        if (itemName != null && itemPrice > 0) {
                            content.append(String.format(Locale.getDefault(),
                                "%s - %,d원\n", itemName, itemPrice));
                            totalPrice += itemPrice;
                        }
                    }
                }

                if (content.length() > 0) {
                    contentView.setText(content.toString());
                    totalPriceView.setText(String.format(Locale.getDefault(), "총 금액: %,d원", totalPrice));
                } else {
                    contentView.setText("주문 내역이 없습니다.");
                    totalPriceView.setText("");
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Toast.makeText(MainActivity.this, 
                    "주문 현황을 불러오는데 실패했습니다.", 
                    Toast.LENGTH_SHORT).show();
                dialog.dismiss();
            }
        });

        confirmButton.setOnClickListener(v -> {
            soundManager.playSound(SoundManager.SOUND_CONFIRM);
            dialog.dismiss();
        });

        dialog.show();
    }

    private void updateMandooButton(boolean isSoldOut) {
        TextView mandooTextView = findViewById(R.id.menuName3);
        if (mandooTextView == null) return;

        if (isSoldOut) {
            mandooTextView.setText("모두 소진");
            mandooButton.setEnabled(false);
            // 품절 시 주문 수량 초기화
            if (orderCounts.containsKey("수제찐만두")) {
                orderCounts.remove("수제찐만두");
            }
        } else {
            mandooTextView.setText("수제찐만두");
            mandooButton.setEnabled(true);
        }
    }

    //==============================================================================================
    // 인터페이스 구현 메서드
    //==============================================================================================
    @Override
    public void onWifiConnected() {
        // WiFi가 연결되면 다이얼로그가 자동으로 숨겨짐 (WifiManager에서 처리)
    }

    @Override
    public void onWifiDisconnected() {
        // WiFi가 끊어지면 다이얼로그가 자동으로 표시됨 (WifiManager에서 처리)
    }

    @Override
    public void onTableNumberChanged(int newNumber) {
        currentTableNumber = newNumber;
        orderManager = new OrderManager(this, currentTableNumber, orderCounts);
        setupInfoOverlayListener(); // 테이블 번호 변경 시 테이블 상태 경로 갱신
    }

    public void onOrderComplete() {
        // orderCounts.clear() 제거 - 주문 수량 유지
        // 메뉴 이름 초기화
        TextView menu1 = findViewById(R.id.menuName1);
        TextView menu2 = findViewById(R.id.menuName2);
        TextView menu3 = findViewById(R.id.menuName3);
        TextView menu4 = findViewById(R.id.menuName4);
        TextView menu5 = findViewById(R.id.menuName5);
        
        // 각 메뉴의 현재 수량을 유지하면서 표시
        if (menu1 != null) {
            Integer count = orderCounts.get("대추밀냉면");
            menu1.setText(count != null && count > 0 ? String.format("대추밀냉면(%d)", count) : "대추밀냉면");
        }
        if (menu2 != null) {
            Integer count = orderCounts.get("대추비빔면");
            menu2.setText(count != null && count > 0 ? String.format("대추비빔면(%d)", count) : "대추비빔면");
        }
        if (menu3 != null) {
            Integer count = orderCounts.get("수제찐만두");
            menu3.setText(count != null && count > 0 ? String.format("수제찐만두(%d)", count) : "수제찐만두");
        }
        if (menu4 != null) {
            // 주류 메뉴 업데이트
            StringBuilder drinkText = new StringBuilder();
            Integer sojuCount = orderCounts.get("소주");
            Integer beerCount = orderCounts.get("맥주");
            
            if (sojuCount != null && sojuCount > 0) {
                drinkText.append(String.format("소주(%d)", sojuCount));
            }
            if (beerCount != null && beerCount > 0) {
                if (drinkText.length() > 0) drinkText.append("\n");
                drinkText.append(String.format("맥주(%d)", beerCount));
            }
            
            menu4.setText(drinkText.length() > 0 ? drinkText.toString() : "주류");
        }
        if (menu5 != null) {
            // 음료 메뉴 업데이트
            StringBuilder beverageText = new StringBuilder();
            Integer cokeCount = orderCounts.get("콜라");
            Integer sidarCount = orderCounts.get("사이다");
            Integer fantaCount = orderCounts.get("환타");
            
            if (cokeCount != null && cokeCount > 0) {
                beverageText.append(String.format("콜라(%d)", cokeCount));
            }
            if (sidarCount != null && sidarCount > 0) {
                if (beverageText.length() > 0) beverageText.append("\n");
                beverageText.append(String.format("사이다(%d)", sidarCount));
            }
            if (fantaCount != null && fantaCount > 0) {
                if (beverageText.length() > 0) beverageText.append("\n");
                beverageText.append(String.format("환타(%d)", fantaCount));
            }
            
            menu5.setText(beverageText.length() > 0 ? beverageText.toString() : "음료");
        }
    }

    //==============================================================================================
    // 앱 종료 관련 메서드
    //==============================================================================================
    private void cleanup() {
        // WiFi 관련 리소스 정리
        if (wifiManager != null) {
            wifiManager.cleanup();
        }
        
        // OrderManager 정리
        if (orderManager != null) {
            orderManager.cleanup();
        }

        // 업데이트 리소스 정리
        if (appUpdateManager != null) {
            appUpdateManager.cleanup();
        }
        
        // Firebase 리스너 제거
        detachInfoOverlayListeners();
        if (dbRef != null && mandooStateListener != null) {
            dbRef.removeEventListener(mandooStateListener);
        }
        
        // 핸들러 콜백 제거
        if (timeCheckHandler != null) {
            timeCheckHandler.removeCallbacksAndMessages(null);
        }

        // 사운드 매니저 정리
        if (soundManager != null) {
            soundManager.release();
        }

        // 앱 종료 메시지 표시
        Toast.makeText(this, "영업이 종료되었습니다.", Toast.LENGTH_LONG).show();
    }

    public void finish() {
        // 앱 종료 전 정리 작업 수행
        cleanup();
        
        // 다음날 알람 설정
        if (appAlarmManager != null) {
            appAlarmManager.setDailyAlarms();
        }
        
        // 홈 화면으로 이동
        Intent homeIntent = new Intent(Intent.ACTION_MAIN);
        homeIntent.addCategory(Intent.CATEGORY_HOME);
        homeIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(homeIntent);
        
        // Activity 종료
        super.finish();
        
        // 프로세스 종료
        android.os.Process.killProcess(android.os.Process.myPid());
        System.exit(0);
    }

    //==============================================================================================
    // 내부 클래스
    //==============================================================================================
    private static class MenuInfo {
        final String code;
        final int price;

        MenuInfo(String code, int price) {
            this.code = code;
            this.price = price;
        }
    }

    private void resetInitialState() {
        orderCounts.clear();
        // 메뉴 이름 초기화
        TextView menu1 = findViewById(R.id.menuName1);
        TextView menu2 = findViewById(R.id.menuName2);
        TextView menu3 = findViewById(R.id.menuName3);
        
        if (menu1 != null) menu1.setText("대추밀냉면");
        if (menu2 != null) menu2.setText("대추비빔면");
        if (menu3 != null) menu3.setText("수제찐만두");
    }

    // 메뉴 버튼들의 활성화/비활성화를 제어하는 메서드
    public void setMenuButtonsEnabled(boolean enabled) {
        Button orderButton = findViewById(R.id.orderButton);
        Button menu1Button = findViewById(R.id.menuButton1);  // 대추밀냉면
        Button menu2Button = findViewById(R.id.menuButton2);  // 대추비빔면
        Button menu3Button = findViewById(R.id.menuButton3);  // 수제찐만두
        Button menu4Button = findViewById(R.id.menuButton4);  // 주류
        Button menu5Button = findViewById(R.id.menuButton5);  // 음료

        if (orderButton != null) orderButton.setEnabled(enabled);
        if (menu1Button != null) menu1Button.setEnabled(enabled);
        if (menu2Button != null) menu2Button.setEnabled(enabled);
        if (menu3Button != null) menu3Button.setEnabled(enabled);
        if (menu4Button != null) menu4Button.setEnabled(enabled);
        if (menu5Button != null) menu5Button.setEnabled(enabled);

        // 일괄 활성화 이후에도 만두 품절 상태는 유지
        if (enabled && Boolean.TRUE.equals(latestMandooSoldOut) && menu3Button != null) {
            menu3Button.setEnabled(false);
        }
    }
}