package com.sakib.portebo.service;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.lockdown.LockdownManager;
import com.sakib.portebo.model.DailyRoutine;
import com.sakib.portebo.model.ExamItem;
import com.sakib.portebo.ui.SettingsFragment;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;
import org.json.JSONArray;
import org.json.JSONObject;

public final class AlarmScheduler {
    public static final String ACTION_LOCKDOWN_REMINDER = "com.sakib.portebo.LOCKDOWN_REMINDER";
    public static final String ACTION_DAILY_UPDATE_CHECK = "com.sakib.portebo.DAILY_UPDATE_CHECK";
    public static final String ACTION_SETUP_REMINDER = "com.sakib.portebo.SETUP_REMINDER";
    private static final long REMINDER_LEAD_MS = 5L * 60_000L;
    private static final long SETUP_REMINDER_DELAY_MS = 60L * 60_000L;
    private static final int REQ_DAILY_ALARM = 8001;
    private static final int REQ_DAILY_REMINDER = 8002;
    private static final int REQ_DAILY_UPDATE_CHECK = 8010;
    private static final int REQ_SETUP_REMINDER = 8011;
    private static final int REQ_EXAM_ALARM_BASE = 9000;
    private static final int REQ_EXAM_REMINDER_BASE = 10000;
    private static final int MAX_EXAM_SLOTS = 1000;
    private static final String PREFS_REMINDER_STATE = "portebo_update_prefs";
    private static final String KEY_SETUP_REMINDER_DONE = "setup_reminder_done";
    private static final String KEY_SETUP_REMINDER_AT_MS = "setup_reminder_at_ms";

    private AlarmScheduler() { }

    public static void scheduleDailyUpdateCheck(Context c) {
        scheduleDailyUpdateCheck(c, false);
    }

    public static void rescheduleDailyUpdateCheck(Context c) {
        scheduleDailyUpdateCheck(c, true);
    }

    private static void scheduleDailyUpdateCheck(Context c, boolean force) {
        if (c == null) return;
        Context appContext = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        AlarmManager am = (AlarmManager) appContext.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent intent = new Intent(appContext, BootReceiver.class).setAction(ACTION_DAILY_UPDATE_CHECK);
        if (!force) {
            PendingIntent existing = PendingIntent.getBroadcast(
                    appContext,
                    REQ_DAILY_UPDATE_CHECK,
                    intent,
                    PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE
            );
            if (existing != null) {
                return;
            }
        }
        PendingIntent pi = PendingIntent.getBroadcast(
                appContext,
                REQ_DAILY_UPDATE_CHECK,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        long triggerElapsed = SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_DAY;
        am.setInexactRepeating(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                triggerElapsed,
                AlarmManager.INTERVAL_DAY,
                pi
        );
    }

    public static void scheduleSetupReminderIfNeeded(Context c) {
        if (c == null) return;
        Context appContext = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        SharedPreferences prefs = appContext.getSharedPreferences(PREFS_REMINDER_STATE, Context.MODE_PRIVATE);
        if (prefs.getBoolean(KEY_SETUP_REMINDER_DONE, false)) {
            return;
        }
        long targetAtWallMs = prefs.getLong(KEY_SETUP_REMINDER_AT_MS, 0L);
        long nowWallMs = System.currentTimeMillis();
        if (targetAtWallMs <= 0L) {
            if (SettingsFragment.isAccessibilityEnabled(appContext)) {
                prefs.edit().putBoolean(KEY_SETUP_REMINDER_DONE, true).apply();
                return;
            }
            targetAtWallMs = nowWallMs + SETUP_REMINDER_DELAY_MS;
            prefs.edit().putLong(KEY_SETUP_REMINDER_AT_MS, targetAtWallMs).apply();
        }
        AlarmManager am = (AlarmManager) appContext.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent intent = new Intent(appContext, BootReceiver.class).setAction(ACTION_SETUP_REMINDER);
        PendingIntent existing = PendingIntent.getBroadcast(
                appContext,
                REQ_SETUP_REMINDER,
                intent,
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE
        );
        if (existing != null) {
            return;
        }
        PendingIntent pi = PendingIntent.getBroadcast(
                appContext,
                REQ_SETUP_REMINDER,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        long remainingMs = Math.max(0L, targetAtWallMs - nowWallMs);
        long triggerElapsed = SystemClock.elapsedRealtime() + remainingMs;
        if (Build.VERSION.SDK_INT >= 23) {
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerElapsed, pi);
        } else {
            am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerElapsed, pi);
        }
    }

    public static boolean markSetupReminderHandled(Context c) {
        if (c == null) return false;
        Context appContext = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        SharedPreferences prefs = appContext.getSharedPreferences(PREFS_REMINDER_STATE, Context.MODE_PRIVATE);
        if (prefs.getBoolean(KEY_SETUP_REMINDER_DONE, false)) {
            return false;
        }
        prefs.edit().putBoolean(KEY_SETUP_REMINDER_DONE, true).commit();
        return true;
    }

    public static void scheduleDaily(Context c, String start, String end) {
        DailyRoutine routine = PrefsManager.getDailyRoutine(c);
        scheduleDaily(c, start, end, routine.getTimezoneId());
    }

    public static void scheduleDaily(Context c, String start, String end, String timezoneId) {
        if (c == null) return;
        cancelDailyReminder(c);
        try {
            long trustedNow = PrefsManager.syncClockAndGetTrustedNow(c);
            int[] a = parse(start), b = parse(end);
            long startTrustedMs = getNextDailyStartMillis(c, start, timezoneId, trustedNow);
            if (startTrustedMs <= 0L) return;
            int duration = (b[0] * 60 + b[1]) - (a[0] * 60 + a[1]);
            if (duration <= 0) duration += 1440;
            Intent i = new Intent(c, BootReceiver.class)
                    .setAction("com.sakib.portebo.DAILY_ROUTINE")
                    .putExtra("duration", duration);
            schedule(c, i, REQ_DAILY_ALARM, startTrustedMs, trustedNow);
            if (startTrustedMs - trustedNow >= REMINDER_LEAD_MS) {
                Intent reminder = buildReminderIntent(
                        c,
                        true,
                        "",
                        startTrustedMs,
                        LockdownReminderNotificationHelper.DAILY_NOTIFICATION_ID,
                        null
                );
                schedule(c, reminder, REQ_DAILY_REMINDER, startTrustedMs - REMINDER_LEAD_MS, trustedNow);
            }
        } catch (Exception ignored) { }
    }

    public static long getNextDailyStartMillis(Context c, String start, String timezoneId) {
        if (c == null) return 0L;
        return getNextDailyStartMillis(c, start, timezoneId, PrefsManager.syncClockAndGetTrustedNow(c));
    }

    private static long getNextDailyStartMillis(Context c, String start, String timezoneId, long trustedNow) {
        try {
            int[] a = parse(start);
            TimeZone tz = TimeZone.getTimeZone(safeTzId(timezoneId));
            Calendar now = Calendar.getInstance(tz);
            now.setTimeInMillis(trustedNow);
            Calendar when = (Calendar) now.clone();
            when.set(Calendar.HOUR_OF_DAY, a[0]);
            when.set(Calendar.MINUTE, a[1]);
            when.set(Calendar.SECOND, 0);
            when.set(Calendar.MILLISECOND, 0);
            if (when.getTimeInMillis() <= trustedNow) {
                when.add(Calendar.DAY_OF_YEAR, 1);
            }
            return when.getTimeInMillis();
        } catch (Exception ignored) {
            return 0L;
        }
    }

    public static void cancelDailyReminder(Context c) {
        if (c == null) return;
        cancelAlarm(c, new Intent(c, LockdownReminderReceiver.class).setAction(ACTION_LOCKDOWN_REMINDER), REQ_DAILY_REMINDER);
        LockdownReminderNotificationHelper.cancelDailyReminder(c);
    }

    public static void cancelDailyAlarms(Context c) {
        if (c == null) return;
        cancelAlarm(c, new Intent(c, BootReceiver.class).setAction("com.sakib.portebo.DAILY_ROUTINE"), REQ_DAILY_ALARM);
        cancelDailyReminder(c);
    }

    public static void scheduleExams(Context c, List<ExamItem> schedules) {
        if (c == null || schedules == null) return;
        try {
            SharedPreferences p = c.getApplicationContext().getSharedPreferences("routine_data", Context.MODE_PRIVATE);
            JSONArray arr = new JSONArray();
            for (ExamItem x : schedules) {
                JSONObject o = new JSONObject();
                o.put("id", x.getId());
                o.put("subject", x.getSubject());
                o.put("date", x.getEndDate());
                o.put("startDate", x.getStartDate());
                o.put("startTime", x.getStartTime());
                o.put("endDate", x.getEndDate());
                o.put("endTime", x.getEndTime());
                o.put("examMode", x.isExamMode());
                o.put("timezoneId", x.getTimezoneId());
                arr.put(o);
            }
            p.edit().putString("exams", arr.toString()).apply();

            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am != null) {
                for (int old = 0; old < MAX_EXAM_SLOTS; old++) {
                    Intent prior = new Intent(c, BootReceiver.class).setAction("com.sakib.portebo.EXAM_ROUTINE");
                    PendingIntent pending = PendingIntent.getBroadcast(
                            c, REQ_EXAM_ALARM_BASE + old, prior, PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
                    if (pending != null) {
                        am.cancel(pending);
                        pending.cancel();
                    }
                    Intent priorReminder = new Intent(c, LockdownReminderReceiver.class).setAction(ACTION_LOCKDOWN_REMINDER);
                    PendingIntent pendingReminder = PendingIntent.getBroadcast(
                            c, REQ_EXAM_REMINDER_BASE + old, priorReminder, PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
                    if (pendingReminder != null) {
                        am.cancel(pendingReminder);
                        pendingReminder.cancel();
                    }
                }
            }
            LockdownReminderNotificationHelper.cancelScheduledReminders(c);

            long trustedNow = PrefsManager.syncClockAndGetTrustedNow(c);
            boolean anyActiveNow = false;
            for (int n = 0; n < schedules.size(); n++) {
                ExamItem item = schedules.get(n);
                long startMs = item.getStartMillis();
                long endMs = item.getEndMillis();
                if (startMs <= 0L || endMs <= startMs || endMs <= trustedNow) continue;

                long effectiveStart = Math.max(trustedNow, startMs);
                int durationMinutes = Math.max(1, (int) ((endMs - effectiveStart + 59_999L) / 60_000L));
                Intent i = new Intent(c, BootReceiver.class)
                        .setAction("com.sakib.portebo.EXAM_ROUTINE")
                        .putExtra("duration", durationMinutes)
                        .putExtra("examId", item.getId());
                if (startMs <= trustedNow) {
                    anyActiveNow = true;
                } else if (n < MAX_EXAM_SLOTS) {
                    schedule(c, i, REQ_EXAM_ALARM_BASE + n, startMs, trustedNow);
                    if (startMs - trustedNow >= REMINDER_LEAD_MS) {
                        Intent reminder = buildReminderIntent(
                                c,
                                false,
                                item.getSubject(),
                                startMs,
                                LockdownReminderNotificationHelper.SCHEDULED_NOTIFICATION_BASE + n,
                                item.getId()
                        );
                        schedule(c, reminder, REQ_EXAM_REMINDER_BASE + n, startMs - REMINDER_LEAD_MS, trustedNow);
                    }
                }
            }
            if (anyActiveNow && LockdownManager.isLockdownActive(c)) {
                AppMonitorService.checkImmediateForegroundLock(c);
            }
        } catch (Exception ignored) { }
    }

    private static Intent buildReminderIntent(
            Context c,
            boolean isDaily,
            String subject,
            long startMs,
            int notifId,
            String examId
    ) {
        Intent intent = new Intent(c, LockdownReminderReceiver.class)
                .setAction(ACTION_LOCKDOWN_REMINDER)
                .putExtra("isDaily", isDaily)
                .putExtra("startMs", startMs)
                .putExtra("notifId", notifId);
        if (subject != null) {
            intent.putExtra("subject", subject);
        }
        if (examId != null) {
            intent.putExtra("examId", examId);
        }
        return intent;
    }

    private static void cancelAlarm(Context c, Intent intent, int request) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pending = PendingIntent.getBroadcast(
                c, request, intent, PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (pending != null) {
            am.cancel(pending);
            pending.cancel();
        }
    }

    private static void schedule(Context c, Intent i, int request, long atTrustedMs, long trustedNow) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = PendingIntent.getBroadcast(
                c, request, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        long delayMs = Math.max(0L, atTrustedMs - trustedNow);
        long triggerElapsed = SystemClock.elapsedRealtime() + delayMs;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerElapsed, pi);
            } else if (Build.VERSION.SDK_INT >= 23) {
                am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerElapsed, pi);
            } else {
                am.setExact(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerElapsed, pi);
            }
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerElapsed, pi);
        }
    }

    private static String safeTzId(String timezoneId) {
        return (timezoneId == null || timezoneId.trim().isEmpty())
                ? TimeZone.getDefault().getID()
                : timezoneId.trim();
    }

    private static long parseDateTimeInTz(String dateStr, String timeStr, String tzId) {
        try {
            String d = dateStr == null ? "" : dateStr.trim();
            String t = timeStr == null ? "00:00" : timeStr.trim();
            String[] dp = d.split("-");
            String[] tp = t.split(":");
            if (dp.length != 3 || tp.length != 2) return 0L;
            Calendar cal = Calendar.getInstance(TimeZone.getTimeZone(safeTzId(tzId)));
            cal.setLenient(false);
            cal.set(
                    Integer.parseInt(dp[0]),
                    Integer.parseInt(dp[1]) - 1,
                    Integer.parseInt(dp[2]),
                    Integer.parseInt(tp[0]),
                    Integer.parseInt(tp[1]),
                    0
            );
            cal.set(Calendar.MILLISECOND, 0);
            return cal.getTimeInMillis();
        } catch (Exception ignored) {
            return 0L;
        }
    }

    private static int[] parse(String s) {
        String[] p = s.split(":");
        if (p.length != 2) throw new IllegalArgumentException();
        return new int[]{
                Math.max(0, Math.min(23, Integer.parseInt(p[0]))),
                Math.max(0, Math.min(59, Integer.parseInt(p[1])))
        };
    }

    public static long getNextLockdownStart(Context c) {
        if (c == null) return 0L;
        long trustedNow = PrefsManager.syncClockAndGetTrustedNow(c);
        long best = Long.MAX_VALUE;
        SharedPreferences p = c.getApplicationContext().getSharedPreferences("routine_data", Context.MODE_PRIVATE);
        if (p.getBoolean("daily_enabled", false)) {
            try {
                int[] t = parse(p.getString("start", "18:00"));
                TimeZone dailyTz = TimeZone.getTimeZone(safeTzId(p.getString("timezone_id", "")));
                Calendar x = Calendar.getInstance(dailyTz);
                x.setTimeInMillis(trustedNow);
                x.set(Calendar.HOUR_OF_DAY, t[0]);
                x.set(Calendar.MINUTE, t[1]);
                x.set(Calendar.SECOND, 0);
                x.set(Calendar.MILLISECOND, 0);
                if (x.getTimeInMillis() <= trustedNow) x.add(Calendar.DAY_OF_YEAR, 1);
                best = Math.min(best, x.getTimeInMillis());
            } catch (Exception ignored) { }
        }
        try {
            JSONArray a = new JSONArray(p.getString("exams", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                String tzId = safeTzId(o.optString("timezoneId", ""));
                if (o.has("startDate")) {
                    long sMs = parseDateTimeInTz(o.optString("startDate"), o.optString("startTime", "18:00"), tzId);
                    if (sMs > trustedNow) best = Math.min(best, sMs);
                } else {
                    String[] dp = o.optString("date", "").trim().split("-");
                    if (dp.length != 3) continue;
                    Calendar x = Calendar.getInstance(TimeZone.getTimeZone(tzId));
                    x.setLenient(false);
                    x.set(Integer.parseInt(dp[0]), Integer.parseInt(dp[1]) - 1, Integer.parseInt(dp[2]), 0, 0, 0);
                    x.set(Calendar.MILLISECOND, 0);
                    x.add(Calendar.DAY_OF_YEAR, -1);
                    x.set(Calendar.HOUR_OF_DAY, 18);
                    if (x.getTimeInMillis() > trustedNow) best = Math.min(best, x.getTimeInMillis());
                }
            }
        } catch (Exception ignored) { }
        return best == Long.MAX_VALUE ? 0L : best;
    }

    public static void rescheduleDailyAlarms(Context c) {
        if (c == null) return;
        DailyRoutine routine = PrefsManager.getDailyRoutine(c);
        if (routine.isEnabled()) {
            scheduleDaily(c, routine.getStartTime(), routine.getEndTime(), routine.getTimezoneId());
        } else {
            cancelDailyAlarms(c);
        }
        SharedPreferences p = c.getApplicationContext().getSharedPreferences("routine_data", Context.MODE_PRIVATE);
        try {
            JSONArray a = new JSONArray(p.getString("exams", "[]"));
            List<ExamItem> l = new ArrayList<>();
            for (int n = 0; n < a.length(); n++) {
                JSONObject o = a.getJSONObject(n);
                String tzId = o.optString("timezoneId", TimeZone.getDefault().getID());
                if (o.has("startDate") && o.has("endDate")) {
                    l.add(new ExamItem(
                            o.getString("id"),
                            o.getString("subject"),
                            o.getString("startDate"),
                            o.optString("startTime", "18:00"),
                            o.getString("endDate"),
                            o.optString("endTime", "22:00"),
                            o.optBoolean("examMode", false),
                            tzId
                    ));
                } else {
                    l.add(new ExamItem(
                            o.getString("id"),
                            o.getString("subject"),
                            o.getString("date"),
                            "18:00",
                            o.getString("date"),
                            "22:00",
                            true,
                            tzId
                    ));
                }
            }
            scheduleExams(c, l);
        } catch (Exception ignored) { }
    }
}