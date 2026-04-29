package com.example.orderguest;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;
import java.util.Calendar;

public class AppAlarmManager {
    private static final String ACTION_START = "com.example.orderguest.START_APP";
    private static final String ACTION_STOP = "com.example.orderguest.STOP_APP";
    private static final int TOAST_DELAY = 3500;

    private final Context context;
    private final AlarmManager alarmManager;
    private PendingIntent startPendingIntent;
    private PendingIntent stopPendingIntent;

    public AppAlarmManager(Context context) {
        this.context = context;
        this.alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        setupAlarms();
    }

    private void setupAlarms() {
        startPendingIntent = createPendingIntent(ACTION_START, 0);
        stopPendingIntent = createPendingIntent(ACTION_STOP, 1);
        setDailyAlarms();
    }

    private PendingIntent createPendingIntent(String action, int requestCode) {
        Intent intent = new Intent(context, AlarmReceiver.class);
        intent.setAction(action);
        return PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
    }

    private void setAlarm(Calendar calendar, PendingIntent pendingIntent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarmManager.setAlarmClock(
                new AlarmManager.AlarmClockInfo(calendar.getTimeInMillis(), pendingIntent),
                pendingIntent
            );
        } else {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                calendar.getTimeInMillis(),
                pendingIntent
            );
        }
        Log.d("AppAlarmManager", "알람 설정됨: " + calendar.getTime());
    }

    private Calendar getNextAlarmTime(int hour, int minute) {
        Calendar calendar = Calendar.getInstance();
        calendar.set(Calendar.HOUR_OF_DAY, hour);
        calendar.set(Calendar.MINUTE, minute);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);

        if (calendar.before(Calendar.getInstance())) {
            calendar.add(Calendar.DATE, 1);
        }

        if (calendar.get(Calendar.DAY_OF_WEEK) == Calendar.MONDAY) {
            calendar.add(Calendar.DATE, 1);
        }

        return calendar;
    }

    public void setDailyAlarms() {
        setNextOpen();
        setNextClose();
    }

    private void setNextOpen() {
        Calendar startTime = getNextAlarmTime(AlarmConstants.START_HOUR, AlarmConstants.START_MINUTE);
        Log.d("AppAlarmManager", "시작 알람 설정: " + startTime.getTime());
        setAlarm(startTime, startPendingIntent);
    }

    private void setNextClose() {
        Calendar stopTime = getNextAlarmTime(AlarmConstants.STOP_HOUR, AlarmConstants.STOP_MINUTE);
        Log.d("AppAlarmManager", "종료 알람 설정: " + stopTime.getTime());
        setAlarm(stopTime, stopPendingIntent);
    }

    public void cleanup() {
        if (startPendingIntent != null) {
            alarmManager.cancel(startPendingIntent);
        }
        if (stopPendingIntent != null) {
            alarmManager.cancel(stopPendingIntent);
        }
    }
}
