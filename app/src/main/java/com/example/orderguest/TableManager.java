package com.example.orderguest;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Button;
import android.widget.GridLayout;
import android.view.ContextThemeWrapper;
import android.util.TypedValue;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;

public class TableManager {
    private static final String PREF_NAME = "OrderGuestPrefs";
    private static final String KEY_TABLE_NUMBER = "tableNumber";
    private static final String TABLE_NUMBER_FILE = "table_number.dat";
    private static final int DEFAULT_TABLE_NUMBER = 1;

    private final Context context;
    private final SharedPreferences prefs;
    private final Button tableNumberButton;
    private OnTableNumberChangeListener listener;
    private int currentTableNumber;  // 현재 테이블 번호 저장

    public interface OnTableNumberChangeListener {
        void onTableNumberChanged(int newNumber);
    }

    public TableManager(Context context, Button tableNumberButton) {
        this.context = context;
        this.tableNumberButton = tableNumberButton;
        this.prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);

        initializeTableNumber();
        setupLongClickListener();
    }

    public void setOnTableNumberChangeListener(OnTableNumberChangeListener listener) {
        this.listener = listener;
    }

    private void initializeTableNumber() {
        currentTableNumber = loadTableNumber();  // 현재 테이블 번호 초기화
        tableNumberButton.setText(String.valueOf(currentTableNumber));
    }

    private int loadTableNumber() {
        // 내부 저장소에서 테이블 번호 읽기
        File file = new File(context.getFilesDir(), TABLE_NUMBER_FILE);
        if (file.exists()) {
            try (FileInputStream fis = new FileInputStream(file)) {
                byte[] buffer = new byte[4];
                if (fis.read(buffer) != -1) {
                    return ((buffer[0] & 0xFF) << 24) |
                           ((buffer[1] & 0xFF) << 16) |
                           ((buffer[2] & 0xFF) << 8) |
                           (buffer[3] & 0xFF);
                }
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
        return DEFAULT_TABLE_NUMBER;
    }

    private void saveTableNumber(int number) {
        // 내부 저장소에 테이블 번호 저장
        File file = new File(context.getFilesDir(), TABLE_NUMBER_FILE);
        try (FileOutputStream fos = new FileOutputStream(file)) {
            byte[] buffer = new byte[] {
                (byte) ((number >> 24) & 0xFF),
                (byte) ((number >> 16) & 0xFF),
                (byte) ((number >> 8) & 0xFF),
                (byte) (number & 0xFF)
            };
            fos.write(buffer);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void setupLongClickListener() {
        tableNumberButton.setOnLongClickListener(v -> {
            showTableNumberDialog();
            return true;
        });
    }

    private void showTableNumberDialog() {
        Dialog dialog = new Dialog(context);
        dialog.setContentView(R.layout.dialog_table_number);
        dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);

        GridLayout gridLayout = dialog.findViewById(R.id.tableGridLayout);

        // 1~9번 버튼 동적 생성
        for (int i = 1; i <= 9; i++) {
            Button button = createTableButton(i, dialog);
            gridLayout.addView(button);
        }

        Button cancelButton = dialog.findViewById(R.id.btnCancel);
        cancelButton.setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }

    private Button createTableButton(int number, Dialog dialog) {
        Button button = new Button(context);
        button.setText(String.valueOf(number));
        
        // 버튼 기본 스타일 설정
        button.setTextSize(50);  // 50sp
        button.setTextColor(ContextCompat.getColor(context, R.color.white));
        button.setBackgroundColor(ContextCompat.getColor(context, R.color.jujube));
        button.setTypeface(ResourcesCompat.getFont(context, R.font.nanum_gothic_extra_bold));
        
        // GridLayout 파라미터 설정
        GridLayout.LayoutParams params = new GridLayout.LayoutParams();
        params.width = (int) (150 * context.getResources().getDisplayMetrics().density);  // 150dp
        params.height = (int) (100 * context.getResources().getDisplayMetrics().density); // 100dp
        params.setMargins(
            (int) (10 * context.getResources().getDisplayMetrics().density), // left
            (int) (10 * context.getResources().getDisplayMetrics().density), // top
            (int) (10 * context.getResources().getDisplayMetrics().density), // right
            (int) (10 * context.getResources().getDisplayMetrics().density)  // bottom
        );
        button.setLayoutParams(params);

        // 리플 효과 추가 (선택사항)
        TypedValue outValue = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, outValue, true);
        button.setForeground(ContextCompat.getDrawable(context, outValue.resourceId));
        
        button.setOnClickListener(v -> {
            updateTableNumber(number);
            dialog.dismiss();
        });

        return button;
    }

    private void updateTableNumber(int number) {
        // 내부 저장소에 테이블 번호 저장
        saveTableNumber(number);
        
        // 현재 테이블 번호 업데이트
        currentTableNumber = number;
        
        // UI 업데이트
        tableNumberButton.setText(String.valueOf(number));
        
        // 리스너 호출
        if (listener != null) {
            listener.onTableNumberChanged(number);
        }
    }

    // 현재 테이블 번호를 가져오는 메서드
    public int getCurrentTableNumber() {
        return currentTableNumber;
    }
}
