package com.sakib.portebo.service;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import com.sakib.portebo.model.DailyRoutine;
import com.sakib.portebo.model.ExamItem;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

public final class AlarmScheduler {
    private AlarmScheduler() { }

    public static void scheduleDaily(Context c, String start, String end) {
        try {
            int[] a = parse(start), b = parse(end);
            Calendar now = Calendar.getInstance(), when = (Calendar) now.clone();
            when.set(Calendar.HOUR_OF_DAY, a[0]);
            when.set(Calendar.MINUTE, a[1]);
            when.set(Calendar.SECOND, 0);
            when.set(Calendar.MILLISECOND, 0);
            if (when.getTimeInMillis() <= now.getTimeInMillis()) when.add(Calendar.DAY_OF_YEAR, 1);
            int duration = (b[0] * 60 + b[1]) - (a[0] * 60 + a[1]);
            if (duration <= 0) duration += 1440;
            Intent i = new Intent(c, BootReceiver.class)
                    .setAction("com.sakib.portebo.DAILY_ROUTINE")
                    .putExtra("duration", duration);
            schedule(c, i, 8001, when.getTimeInMillis());
        } catch (Exception ignored) { }
    }

    public static void scheduleExams(Context c, List<ExamItem> schedules) {
        try {
            SharedPreferences p = c.getSharedPreferences("routine_data", Context.MODE_PRIVATE);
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

            long now = System.currentTimeMillis();
            for (int n = 0; n < schedules.size(); n++) {
                ExamItem item = schedules.get(n);
                long startMs = item.getStartMillis();
                long endMs = item.getEndMillis();
                if (startMs <= 0L || endMs <= startMs || endMs <= now) continue;

                long effectiveStart = Math.max(now, startMs);
                int durationMinutes = Math.max(1, (int) ((endMs - effectiveStart) / 60_000L));
                Intent i = new Intent(c, BootReceiver.class)
                        .setAction("com.sakib.portebo.EXAM_ROUTINE")
                        .putExtra("duration", durationMinutes)
                        .putExtra("examId", item.getId());
                if (startMs <= now) {
                    c.sendBroadcast(i);
                } else {
                    schedule(c, i, 9000 + n, startMs);
                }
            }
        } catch (Exception ignored) { }
    }

    private static void schedule(Context c, Intent i, int request, long at) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = PendingIntent.getBroadcast(
                c, request, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try {
            if (Build.VERSION.SDK_INT >= 23) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            else am.setExact(AlarmManager.RTC_WAKEUP, at, pi);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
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
        if (c == null) return 0;
        long now = System.currentTimeMillis(), best = Long.MAX_VALUE;
        SharedPreferences p = c.getApplicationContext().getSharedPreferences("routine_data", Context.MODE_PRIVATE);
        if (p.getBoolean("daily_enabled", false)) {
            try {
                int[] t = parse(p.getString("start", "18:00"));
                Calendar x = Calendar.getInstance();
                x.set(Calendar.HOUR_OF_DAY, t[0]);
                x.set(Calendar.MINUTE, t[1]);
                x.set(Calendar.SECOND, 0);
                x.set(Calendar.MILLISECOND, 0);
                if (x.getTimeInMillis() <= now) x.add(Calendar.DAY_OF_YEAR, 1);
                best = Math.min(best, x.getTimeInMillis());
            } catch (Exception ignored) { }
        }
        try {
            JSONArray a = new JSONArray(p.getString("exams", "[]"));
            SimpleDateFormat dtFmt = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
            SimpleDateFormat dFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            dtFmt.setLenient(false);
            dFmt.setLenient(false);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                if (o.has("startDate")) {
                    Date s = dtFmt.parse(o.optString("startDate") + " " + o.optString("startTime", "18:00"));
                    if (s != null && s.getTime() > now) best = Math.min(best, s.getTime());
                } else {
                    Date d = dFmt.parse(o.optString("date", ""));
                    if (d == null) continue;
                    Calendar x = Calendar.getInstance();
                    x.setTime(d);
                    x.add(Calendar.DAY_OF_YEAR, -1);
                    x.set(Calendar.HOUR_OF_DAY, 18);
                    x.set(Calendar.MINUTE, 0);
                    x.set(Calendar.SECOND, 0);
                    x.set(Calendar.MILLISECOND, 0);
                    if (x.getTimeInMillis() > now) best = Math.min(best, x.getTimeInMillis());
                }
            }
        } catch (Exception ignored) { }
        return best == Long.MAX_VALUE ? 0 : best;
    }

    public static void rescheduleDailyAlarms(Context c) {
        DailyRoutine routine = com.sakib.portebo.data.PrefsManager.getDailyRoutine(c);
        if (routine.isEnabled()) scheduleDaily(c, routine.getStartTime(), routine.getEndTime());
        SharedPreferences p = c.getSharedPreferences("routine_data", Context.MODE_PRIVATE);
        try {
            JSONArray a = new JSONArray(p.getString("exams", "[]"));
            List<ExamItem> l = new ArrayList<>();
            for (int n = 0; n < a.length(); n++) {
                JSONObject o = a.getJSONObject(n);
                if (o.has("startDate") && o.has("endDate")) {
                    l.add(new ExamItem(
                            o.getString("id"),
                            o.getString("subject"),
                            o.getString("startDate"),
                            o.optString("startTime", "18:00"),
                            o.getString("endDate"),
                            o.optString("endTime", "22:00"),
                            o.optBoolean("examMode", false)
                    ));
                } else {
                    l.add(new ExamItem(o.getString("id"), o.getString("subject"), o.getString("date")));
                }
            }
            scheduleExams(c, l);
        } catch (Exception ignored) { }
    }
}