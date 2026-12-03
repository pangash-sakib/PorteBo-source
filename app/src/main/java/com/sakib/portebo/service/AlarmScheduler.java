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
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;
import org.json.JSONArray;
import org.json.JSONObject;

public final class AlarmScheduler {
    private AlarmScheduler() { }

    public static void scheduleDaily(Context c, String start, String end) {
        DailyRoutine routine = PrefsManager.getDailyRoutine(c);
        scheduleDaily(c, start, end, routine.getTimezoneId());
    }

    public static void scheduleDaily(Context c, String start, String end, String timezoneId) {
        if (c == null) return;
        try {
            long trustedNow = PrefsManager.syncClockAndGetTrustedNow(c);
            int[] a = parse(start), b = parse(end);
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
            int duration = (b[0] * 60 + b[1]) - (a[0] * 60 + a[1]);
            if (duration <= 0) duration += 1440;
            Intent i = new Intent(c, BootReceiver.class)
                    .setAction("com.sakib.portebo.DAILY_ROUTINE")
                    .putExtra("duration", duration);
            schedule(c, i, 8001, when.getTimeInMillis(), trustedNow);
        } catch (Exception ignored) { }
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
                for (int old = 9000; old < 10000; old++) {
                    Intent prior = new Intent(c, BootReceiver.class).setAction("com.sakib.portebo.EXAM_ROUTINE");
                    PendingIntent pending = PendingIntent.getBroadcast(
                            c, old, prior, PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
                    if (pending != null) {
                        am.cancel(pending);
                        pending.cancel();
                    }
                }
            }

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
                } else {
                    schedule(c, i, 9000 + n, startMs, trustedNow);
                }
            }
            if (anyActiveNow && LockdownManager.isLockdownActive(c)) {
                AppMonitorService.checkImmediateForegroundLock(c);
            }
        } catch (Exception ignored) { }
    }

    private static void schedule(Context c, Intent i, int request, long atTrustedMs, long trustedNow) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = PendingIntent.getBroadcast(
                c, request, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        long delayMs = Math.max(0L, atTrustedMs - trustedNow);
        long triggerElapsed = SystemClock.elapsedRealtime() + delayMs;
        try {
            if (Build.VERSION.SDK_INT >= 23) {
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