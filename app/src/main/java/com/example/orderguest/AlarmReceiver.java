package com.example.orderguest;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.os.Build;

import java.util.Calendar;

public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Log.d("AlarmReceiver", "알람 수신됨");
        String action = intent.getAction();
        Calendar calendar = Calendar.getInstance();
        int dayOfWeek = calendar.get(Calendar.DAY_OF_WEEK);
        Log.d("AlarmReceiver", "액션: " + action + ", 요일: " + dayOfWeek);

        // 월요일 체크
        if (dayOfWeek == Calendar.MONDAY) {
            Log.d("AlarmReceiver", "월요일 체크");
            setNextOpen(context);
            setNextClose(context);
            return;
        }

        if (AlarmConstants.ACTION_START.equals(action)) {
            Log.d("AlarmReceiver", "시작 액션 실행");
            startApp(context);
        } else if (AlarmConstants.ACTION_STOP.equals(action)) {
            Log.d("AlarmReceiver", "종료 액션 실행");
            stopApp(context);
        }
    }

    private void startApp(Context context) {
        PowerManager powerManager = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        PowerManager.WakeLock wakeLock = powerManager.newWakeLock(
                PowerManager.FULL_WAKE_LOCK |
                        PowerManager.ACQUIRE_CAUSES_WAKEUP |
                        PowerManager.ON_AFTER_RELEASE, "OrderGuest:WakeLock");
        wakeLock.acquire(10000);

        try {
            // 앱 시작 시 소리 재생
            SoundManager soundManager = SoundManager.getInstance(context);
            soundManager.playSound(R.raw.order_completed);

            Intent launchIntent = new Intent(context, MainActivity.class);
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            context.startActivity(launchIntent);

            // 다음날 시작 알람 설정
            setNextOpen(context);

            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                if (wakeLock.isHeld()) {
                    wakeLock.release();
                }
            }, 5000);

        } catch (Exception e) {
            if (wakeLock.isHeld()) {
                wakeLock.release();
            }
        }
    }

    private void stopApp(Context context) {
        // 다음날 종료 알람 설정
        setNextClose(context);

        Intent homeIntent = new Intent(Intent.ACTION_MAIN);
        homeIntent.addCategory(Intent.CATEGORY_HOME);
        homeIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(homeIntent);
    }

    private void setNextOpen(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        Calendar calendar = Calendar.getInstance();
        calendar.add(Calendar.DATE, 1);

        // 시작 알람 설정
        Intent startIntent = new Intent(context, AlarmReceiver.class);
        startIntent.setAction(AlarmConstants.ACTION_START);
        PendingIntent startPendingIntent = PendingIntent.getBroadcast(
                context, 0, startIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        calendar.set(Calendar.HOUR_OF_DAY, AlarmConstants.START_HOUR);
        calendar.set(Calendar.MINUTE, AlarmConstants.START_MINUTE);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarmManager.setAlarmClock(
                    new AlarmManager.AlarmClockInfo(calendar.getTimeInMillis(), startPendingIntent),
                    startPendingIntent
            );
        } else {
            alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    calendar.getTimeInMillis(),
                    startPendingIntent
            );
        }
        Log.d("AlarmReceiver", "다음날 시작 알람 설정: " + calendar.getTime());
    }

    private void setNextClose(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        Calendar calendar = Calendar.getInstance();
        calendar.add(Calendar.DATE, 1);

        // 종료 알람 설정
        Intent stopIntent = new Intent(context, AlarmReceiver.class);
        stopIntent.setAction(AlarmConstants.ACTION_STOP);
        PendingIntent stopPendingIntent = PendingIntent.getBroadcast(
                context, 1, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        calendar.set(Calendar.HOUR_OF_DAY, AlarmConstants.STOP_HOUR);
        calendar.set(Calendar.MINUTE, AlarmConstants.STOP_MINUTE);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarmManager.setAlarmClock(
                    new AlarmManager.AlarmClockInfo(calendar.getTimeInMillis(), stopPendingIntent),
                    stopPendingIntent
            );
        } else {
            alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    calendar.getTimeInMillis(),
                    stopPendingIntent
            );
        }
        Log.d("AlarmReceiver", "다음날 종료 알람 설정: " + calendar.getTime());
    }
}
