package com.example.orderguest;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Window;
import android.view.WindowManager;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class OrderManager {
    private final Context context;
    private final DatabaseReference dbRef;
    private final Map<String, Integer> orderCounts;
    private final int tableNumber;
    private final SoundManager soundManager;
    private final int dismissTime = 1300;
    private static final long ORDER_DONE_TIMER =  5 * 60 * 1000; // 5분
    private Handler timerHandler;
    private Dialog orderDoneDialog;
    private ValueEventListener orderDoneListener;
    private ValueEventListener tableStateListener;
    private boolean isTimerRunning = false;

    // 메뉴 가격 매핑
    private static final Map<String, Integer> MENU_PRICES = new HashMap<String, Integer>() {{
        put("대추밀냉면", 10000);
        put("대추비빔면", 10000);
        put("수제찐만두", 5000);
        put("소주", 4000);
        put("맥주", 4000);
        put("콜라", 3000);
        put("사이다", 3000);
        put("환타", 3000);
    }};

    public OrderManager(Context context, int tableNumber, Map<String, Integer> orderCounts) {
        this.context = context;
        this.tableNumber = tableNumber;
        this.orderCounts = orderCounts;
        this.dbRef = FirebaseDatabase.getInstance().getReference();
        this.soundManager = SoundManager.getInstance(context);
        this.timerHandler = new Handler(Looper.getMainLooper());
        setupOrderDoneListener();
    }

    public void processOrder() {
        // 주문 수량 체크
        boolean hasOrders = false;
        for (Integer count : orderCounts.values()) {
            if (count != null && count > 0) {
                hasOrders = true;
                break;
            }
        }

        if (!hasOrders) {
            showNoMenuSelectedDialog();
            return;
        }

        //showOrderConfirmDialog();
        checkAndProcessOrder();
    }

    private void checkAndProcessOrder() {
        String tablePath = "t" + tableNumber;
        dbRef.child("1_TABLE_ORDERED").child("1_TABLE_STATE").child(tablePath).get().addOnCompleteListener(task -> {
                if (task.isSuccessful()) {
                    Boolean isTableOccupied = task.getResult().getValue(Boolean.class);
                    
                    if (isTableOccupied == null || !isTableOccupied) {
                        // 첫 주문
                        processFirstOrder();
                    } else {
                        // 주문변경 또는 주문추가 확인
                        checkExistingOrder();
                    }
                }
            });
    }

    private void processFirstOrder() {
        String timeStampStr = String.valueOf(System.currentTimeMillis());
        String tablePath = "t" + tableNumber;
        Map<String, Object> updates = new HashMap<>();

        // 1. 테이블 상태 업데이트
        updates.put(String.format("%s/%s/%s","1_TABLE_ORDERED","1_TABLE_STATE", tablePath), true);

        // 2. 주문 상태 업데이트
        for (Map.Entry<String, Integer> entry : orderCounts.entrySet()) {
            if (entry.getValue() > 0) {
                String menuCode = getMenuCode(entry.getKey());
                updates.put(String.format("%s/%s/%s/%s", "1_TABLE_ORDERED", "2_ORDER_STATE", tablePath, menuCode), entry.getValue());
            }
        }

        // 3. temp_id 저장
        updates.put(String.format("%s/%s/%s/%s", "1_TABLE_ORDERED", "2_ORDER_STATE", tablePath, "17_temp_id"), timeStampStr);

        // 4. 주방 주문 데이터 업데이트
        Map<String, Object> kitchenUpdates = new HashMap<>();
        for (Map.Entry<String, Integer> entry : orderCounts.entrySet()) {
            if (entry.getValue() > 0) {
                String kitchenMenuCode = getKitchenMenuCode(entry.getKey());
                kitchenUpdates.put(kitchenMenuCode, entry.getValue());
            }
        }
        kitchenUpdates.put("tableNumber", tableNumber);
        kitchenUpdates.put("id", timeStampStr);
        kitchenUpdates.put("status", "new");

        updates.put(String.format("%s/%s/%s", "2_KITCHEN", "2_order", timeStampStr), kitchenUpdates);

        // 5. 주방 알림
        updates.put(String.format("%s/1_alarm", "2_KITCHEN"), true);

        // Firebase 업데이트
        dbRef.updateChildren(updates)
            .addOnSuccessListener(aVoid -> showOrderCompleteDialog())
            .addOnFailureListener(e -> showOrderErrorDialog());
    }

    private void processOrderChange(String existingOrderId) {
        String tablePath = "t" + tableNumber;
        Map<String, Object> updates = new HashMap<>();

        // 1. 테이블의 주문 상태 업데이트
        for (Map.Entry<String, Integer> entry : orderCounts.entrySet()) {
            if (entry.getValue() > 0) {
                String menuCode = getMenuCode(entry.getKey());
                updates.put(String.format("%s/%s/%s/%s", "1_TABLE_ORDERED", "2_ORDER_STATE", tablePath, menuCode), entry.getValue());
            }
        }

        // 2. temp_id 유지
        updates.put(String.format("%s/%s/%s/%s", "1_TABLE_ORDERED", "2_ORDER_STATE", tablePath, "17_temp_id"), existingOrderId);

        // 3. 주방 데이터 업데이트
        Map<String, Object> kitchenUpdates = new HashMap<>();
        for (Map.Entry<String, Integer> entry : orderCounts.entrySet()) {
            if (entry.getValue() > 0) {
                String kitchenMenuCode = getKitchenMenuCode(entry.getKey());
                kitchenUpdates.put(kitchenMenuCode, entry.getValue());
            }
        }
        kitchenUpdates.put("status", "changed");
        kitchenUpdates.put("tableNumber", tableNumber);
        kitchenUpdates.put("id", existingOrderId);
        updates.put(String.format("%s/%s/%s", "2_KITCHEN", "2_order", existingOrderId), kitchenUpdates);

        // 4. 주방 알림
        updates.put(String.format("%s/1_alarm", "2_KITCHEN"), true);

        // Firebase 업데이트
        dbRef.updateChildren(updates)
            .addOnSuccessListener(aVoid -> showOrderCompleteDialog())
            .addOnFailureListener(e -> showOrderErrorDialog());
    }

    private void processAdditionalOrder(String existingOrderId) {
        String tablePath = "t" + tableNumber;
        Map<String, Object> updates = new HashMap<>();

        // 1. 테이블의 기존 주문 상태 가져오기
        dbRef.child("1_TABLE_ORDERED").child("2_ORDER_STATE").child(tablePath).get().addOnCompleteListener(task -> {
                if (task.isSuccessful()) {
                    DataSnapshot orderSnapshot = task.getResult();
                    Map<String, Object> orderUpdates = new HashMap<>();

                    // 2. 기존 주문 상태와 새로운 주문 수량 합산
                    for (Map.Entry<String, Integer> entry : orderCounts.entrySet()) {
                        if (entry.getValue() > 0) {
                            String menuCode = getMenuCode(entry.getKey());
                            int existingCount = 0;
                            
                            // 기존 수량 확인
                            DataSnapshot menuSnapshot = orderSnapshot.child(menuCode);
                            if (menuSnapshot.exists()) {
                                existingCount = menuSnapshot.getValue(Integer.class);
                            }
                            
                            // 기존 수량 + 새로운 수량
                            orderUpdates.put(String.format("%s/%s/%s/%s", "1_TABLE_ORDERED", "2_ORDER_STATE", tablePath, menuCode), existingCount + entry.getValue());
                        }
                    }

                    // 3. temp_id 유지
                    orderUpdates.put(String.format("%s/%s/%s/%s", "1_TABLE_ORDERED", "2_ORDER_STATE", tablePath, "17_temp_id"), existingOrderId);

                    // 4. 주방 데이터 업데이트 (선택된 수량 그대로 저장)
                    Map<String, Object> kitchenUpdates = new HashMap<>();
                    for (Map.Entry<String, Integer> entry : orderCounts.entrySet()) {
                        if (entry.getValue() > 0) {
                            String kitchenMenuCode = getKitchenMenuCode(entry.getKey());
                            kitchenUpdates.put(kitchenMenuCode, entry.getValue());
                        }
                    }
                    kitchenUpdates.put("status", "more");
                    kitchenUpdates.put("tableNumber", tableNumber);
                    kitchenUpdates.put("id", existingOrderId);
                    orderUpdates.put(String.format("%s/%s/%s", "2_KITCHEN", "2_order", existingOrderId), kitchenUpdates);

                    // 5. 주방 알림
                    orderUpdates.put(String.format("%s/1_alarm", "2_KITCHEN"), true);

                    // Firebase 업데이트
                    dbRef.updateChildren(orderUpdates)
                        .addOnSuccessListener(aVoid -> showOrderCompleteDialog())
                        .addOnFailureListener(e -> showOrderErrorDialog());
                } else {
                    showOrderErrorDialog();
                }
            });
    }

    private void checkExistingOrder() {
        String tablePath = "t" + tableNumber;
        dbRef.child("1_TABLE_ORDERED").child("2_ORDER_STATE").child(tablePath).child("17_temp_id").get().addOnCompleteListener(task -> {
                if (task.isSuccessful() && task.getResult().exists()) {
                    String currentOrderId = task.getResult().getValue(String.class);
                    
                    // 주방 주문 목록에서 해당 ID 확인
                    dbRef.child("2_KITCHEN").child("2_order").child(currentOrderId).get().addOnCompleteListener(kitchenTask -> {
                            if (kitchenTask.isSuccessful()) {
                                if (kitchenTask.getResult().exists()) {
                                    // 주문변경
                                    processOrderChange(currentOrderId);
                                } else {
                                    // 주문추가
                                    processAdditionalOrder(currentOrderId);
                                }
                            }
                        });
                }
            });
    }

    private String getMenuCode(String menuName) {
        switch (menuName) {
            case "대추밀냉면": return "01_mill";
            case "대추비빔면": return "03_bibim";
            case "수제찐만두": return "05_mandoo";
            case "소주": return "10_sojoo";
            case "맥주": return "11_beer";
            case "콜라": return "18_coke";
            case "사이다": return "19_sidar";
            case "환타": return "20_fanta";
            default: return "";
        }
    }

    private String getKitchenMenuCode(String menuName) {
        switch (menuName) {
            case "대추밀냉면": return "mill";
            case "대추비빔면": return "bibim";
            case "수제찐만두": return "mandoo";
            case "소주": return "sojoo";
            case "맥주": return "beer";
            case "콜라": return "coke";
            case "사이다": return "sidar";
            case "환타": return "fanta";
            default: return "";
        }
    }

    private void showOrderConfirmDialog() {
        Dialog dialog = new Dialog(context);
        dialog.setContentView(R.layout.dialog_order_confirm);
        
        // 다이얼로그 크기 설정
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            WindowManager.LayoutParams params = window.getAttributes();
            
            // dp를 픽셀로 변환
            float density = context.getResources().getDisplayMetrics().density;
            int widthInPixels = (int) (800 * density);
            
            params.width = widthInPixels;  // 800dp
            params.height = WindowManager.LayoutParams.WRAP_CONTENT;
            params.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            params.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
            params.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            params.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
            window.setAttributes(params);

            // 네비게이션 바 비활성화
            window.getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LOW_PROFILE
            );
        }

        TextView orderText = dialog.findViewById(R.id.orderList);
        TextView totalAmountView = dialog.findViewById(R.id.totalAmount);
        Button confirmButton = dialog.findViewById(R.id.btnConfirm);
        Button cancelButton = dialog.findViewById(R.id.btnCancel);

        // 글자 크기 설정
        orderText.setTextSize(24);  // 24sp
        totalAmountView.setTextSize(28);  // 28sp
        confirmButton.setTextSize(24);  // 24sp
        cancelButton.setTextSize(24);  // 24sp

        // 버튼 크기 설정
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        buttonParams.height = 120;  // 120dp
        buttonParams.setMargins(20, 10, 20, 10);  // 좌우 20dp, 상하 10dp 마진
        confirmButton.setLayoutParams(buttonParams);
        cancelButton.setLayoutParams(buttonParams);

        StringBuilder content = new StringBuilder();
        int totalAmount = 0;

        // 메뉴 순서 정의
        String[] menuOrder = {
            "대추밀냉면", "대추비빔면", "수제찐만두",
            "소주", "맥주",
            "콜라", "사이다", "환타"
        };

        // 정해진 순서대로 메뉴 표시
        for (String menuName : menuOrder) {
            Integer count = orderCounts.get(menuName);
            if (count != null && count > 0) {
                int price = MENU_PRICES.get(menuName);
                int menuTotal = price * count;
                content.append(String.format(Locale.getDefault(), 
                    "%s - %d개 - %,d원\n", 
                    menuName, count, menuTotal));
                content.append("----------------------------------------\n");
                totalAmount += menuTotal;
            }
        }

        orderText.setText(content.toString());
        totalAmountView.setText(String.format(Locale.getDefault(), "총 금액: %,d원", totalAmount));

        confirmButton.setOnClickListener(v -> {
            dialog.dismiss();
            
            // 메뉴 이름 초기화
            if (context instanceof MainActivity) {
                MainActivity activity = (MainActivity) context;
                TextView menu1 = activity.findViewById(R.id.menuName1);
                TextView menu2 = activity.findViewById(R.id.menuName2);
                TextView menu3 = activity.findViewById(R.id.menuName3);
                TextView menu4 = activity.findViewById(R.id.menuName4);
                TextView menu5 = activity.findViewById(R.id.menuName5);
                
                if (menu1 != null) menu1.setText("대추밀냉면");
                if (menu2 != null) menu2.setText("대추비빔면");
                if (menu3 != null) menu3.setText("수제찐만두");
                if (menu4 != null) menu4.setText("주류");
                if (menu5 != null) menu5.setText("음료");
            }
            
            checkAndProcessOrder();
        });

        cancelButton.setOnClickListener(v -> {
            if (context instanceof MainActivity) {
                Button orderButton = ((MainActivity) context).findViewById(R.id.orderButton);
                orderButton.setEnabled(true);
            }
            dialog.dismiss();
        });

        dialog.show();
    }

    private void showOrderCompleteDialog() {
        Dialog dialog = new Dialog(context);
        dialog.setContentView(R.layout.dialog_alert);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            WindowManager.LayoutParams params = window.getAttributes();
            params.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            params.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
            params.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            params.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
            window.setAttributes(params);

            // 네비게이션 바 비활성화
            window.getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LOW_PROFILE
            );
        }

        TextView messageView = dialog.findViewById(R.id.alertMessage);
        messageView.setText("주문이 완료되었습니다");

        soundManager.playSound(SoundManager.SOUND_ORDER_COMPLETE);

        dialog.show();

        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            dialog.dismiss();
            if (context instanceof MainActivity) {
                ((MainActivity) context).onOrderComplete();
            }
        }, dismissTime);
    }

    private void showOrderErrorDialog() {
        Dialog dialog = new Dialog(context);
        dialog.setContentView(R.layout.dialog_alert);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            WindowManager.LayoutParams params = window.getAttributes();
            params.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            params.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
            params.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            params.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
            window.setAttributes(params);

            // 네비게이션 바 비활성화
            window.getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LOW_PROFILE
            );
        }

        TextView messageView = dialog.findViewById(R.id.alertMessage);
        messageView.setText("주문 실패");

        soundManager.playSound(SoundManager.SOUND_ERROR);

        dialog.show();

        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            dialog.dismiss();
            if (context instanceof MainActivity) {
                Button orderButton = ((MainActivity) context).findViewById(R.id.orderButton);
                orderButton.setEnabled(true);
            }
        }, dismissTime);
    }

    private void showNoMenuSelectedDialog() {
        Dialog dialog = new Dialog(context);
        dialog.setContentView(R.layout.dialog_alert);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            WindowManager.LayoutParams params = window.getAttributes();
            params.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            params.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
            params.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            params.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
            window.setAttributes(params);

            // 네비게이션 바 비활성화
            window.getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LOW_PROFILE
            );
        }

        TextView messageView = dialog.findViewById(R.id.alertMessage);
        messageView.setText("메뉴를 선택해주세요");

        dialog.show();

        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            dialog.dismiss();
            if (context instanceof MainActivity) {
                Button orderButton = ((MainActivity) context).findViewById(R.id.orderButton);
                orderButton.setEnabled(true);
            }
        }, dismissTime);
    }

    private void setupOrderDoneListener() {
        String tablePath = "t" + tableNumber;
        
        // order_done 상태 감시
        orderDoneListener = dbRef.child("1_TABLE_ORDERED").child("2_ORDER_STATE").child(tablePath).child("15_order_done").addValueEventListener(new ValueEventListener() {
            @Override
            public void onDataChange(DataSnapshot snapshot) {
                Boolean isDone = snapshot.getValue(Boolean.class);
                if (isDone != null && isDone) {
                    Log.i("OrderManager", "order_done = true");
                    startOrderDoneTimer();
                } else {
                    Log.i("OrderManager", "order_done = false");
                    // 타이머가 실행 중이면 취소
                    if (isTimerRunning) {
                        timerHandler.removeCallbacksAndMessages(null);
                        isTimerRunning = false;
                    }
                    dismissOrderDoneDialog();
                }
            }

            @Override
            public void onCancelled(DatabaseError error) {}
        });
    }

    private void startOrderDoneTimer() {
        Log.i("OrderManager", "startOrderDoneTimer() ");
        // 이미 실행 중인 타이머가 있다면 취소
        if (isTimerRunning) {
            timerHandler.removeCallbacksAndMessages(null);
        }

        // 현재 선택된 수량 초기화
        orderCounts.clear();
        
        // 메뉴 이름 초기화
        if (context instanceof MainActivity) {
            MainActivity activity = (MainActivity) context;
            TextView menu1 = activity.findViewById(R.id.menuName1);
            TextView menu2 = activity.findViewById(R.id.menuName2);
            TextView menu3 = activity.findViewById(R.id.menuName3);
            TextView menu4 = activity.findViewById(R.id.menuName4);
            TextView menu5 = activity.findViewById(R.id.menuName5);
            
            if (menu1 != null) menu1.setText("대추밀냉면");
            if (menu2 != null) menu2.setText("대추비빔면");
            if (menu3 != null) menu3.setText("수제찐만두");
            if (menu4 != null) menu4.setText("주류");
            if (menu5 != null) menu5.setText("음료");
        }

        // 새로운 타이머 시작
        isTimerRunning = true;
        timerHandler.postDelayed(() -> {
            // 타이머 실행 시점에 15_order_done 상태를 다시 확인
            dbRef.child("1_TABLE_ORDERED").child("2_ORDER_STATE").child("t" + tableNumber).child("15_order_done").get().addOnCompleteListener(task -> {
                if (task.isSuccessful()) {
                    Boolean isDone = task.getResult().getValue(Boolean.class);
                    if (isDone != null && isDone) {
                        showOrderDoneDialog();
                    }
                }
                isTimerRunning = false;
            });
        }, ORDER_DONE_TIMER);
    }

    private void showOrderDoneDialog() {
        Log.i("OrderManager", "showOrderDoneDialog() ");
        if (context instanceof Activity && !((Activity) context).isFinishing()) {
            // 메뉴 버튼들 비활성화
            if (context instanceof MainActivity) {
                ((MainActivity) context).setMenuButtonsEnabled(false);
            }

            orderDoneDialog = new Dialog(context, R.style.FullScreenDialog);
            orderDoneDialog.setContentView(R.layout.dialog_order_done);
            orderDoneDialog.setCancelable(false);
            orderDoneDialog.setCanceledOnTouchOutside(false);

            Window window = orderDoneDialog.getWindow();
            if (window != null) {
                window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                               WindowManager.LayoutParams.MATCH_PARENT);
                window.setBackgroundDrawableResource(android.R.color.transparent);
                window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
                window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
                window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
                window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);
                window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
                window.getDecorView().setOnTouchListener((v, event) -> true);
                
                // 네비게이션 바 비활성화
                window.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_LOW_PROFILE
                );
            }

            orderDoneDialog.show();
        }
    }

    private void dismissOrderDoneDialog() {
        Log.i("OrderManager", "dismissOrderDoneDialog() ");
        if (orderDoneDialog != null && orderDoneDialog.isShowing()) {
            // 메뉴 버튼들 다시 활성화
            if (context instanceof MainActivity) {
                ((MainActivity) context).setMenuButtonsEnabled(true);
            }
            orderDoneDialog.dismiss();
            orderDoneDialog = null;
        }
    }

    // 액티비티 종료 시 호출할 메서드
    public void cleanup() {
        if (orderDoneListener != null) {
            dbRef.removeEventListener(orderDoneListener);
        }
        if (tableStateListener != null) {
            dbRef.removeEventListener(tableStateListener);
        }
        timerHandler.removeCallbacksAndMessages(null);
        dismissOrderDoneDialog();
    }
}
