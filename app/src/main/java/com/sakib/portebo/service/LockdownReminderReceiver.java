package com.sakib.portebo.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import com.sakib.portebo.data.PrefsManager;
import org.json.JSONArray;
import org.json.JSONObject;

public class LockdownReminderReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null || !AlarmScheduler.ACTION_LOCKDOWN_REMINDER.equals(intent.getAction())) {
            return;
        }
        PrefsManager.init(context);
        boolean isDaily = intent.getBooleanExtra("isDaily", false);
        long startMs = intent.getLongExtra("startMs", 0L);
        String subject = intent.getStringExtra("subject");
        String examId = intent.getStringExtra("examId");
        int notifId = intent.getIntExtra(
                "notifId",
                isDaily ? LockdownReminderNotificationHelper.DAILY_NOTIFICATION_ID
                        : LockdownReminderNotificationHelper.SCHEDULED_NOTIFICATION_BASE
        );

        if (isDaily) {
            if (!PrefsManager.getDailyRoutine(context).isEnabled()) {
                return;
            }
        } else if (examId != null && !examId.isEmpty()) {
            if (!isScheduledExamPresent(context, examId)) {
                return;
            }
        }

        long trustedNow = PrefsManager.syncClockAndGetTrustedNow(context);
        long remainingMs = startMs - trustedNow;
        if (remainingMs <= 0L) {
            return;
        }
        long wallStartMs = System.currentTimeMillis() + remainingMs;
        LockdownReminderNotificationHelper.showReminder(
                context,
                notifId,
                isDaily,
                subject,
                wallStartMs,
                remainingMs
        );
    }

    private static boolean isScheduledExamPresent(Context context, String examId) {
        try {
            SharedPreferences p = context.getApplicationContext()
                    .getSharedPreferences("routine_data", Context.MODE_PRIVATE);
            JSONArray a = new JSONArray(p.getString("exams", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null && examId.equals(o.optString("id"))) {
                    return true;
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }
}