package com.sakib.portebo.lockdown;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.service.AppMonitorService;
import java.util.Calendar;
import java.util.TimeZone;
import org.json.JSONArray;
import org.json.JSONObject;

public final class LockdownManager {
    public enum LockdownSource { NONE, QUICK, DAILY_ROUTINE, EXAM_ROUTINE }

    private static final String LOCK = "portebo_lockdown";
    private static final String ROUTINE = "routine_data";
    private static final String KEY_END_TIMESTAMP = "end_timestamp";
    private static final String KEY_END_ELAPSED = "end_elapsed";
    private static final String KEY_BOOT_COUNT = "boot_count";
    private static final String KEY_ANCHOR_ELAPSED = "anchor_elapsed";
    private static final String KEY_SOURCE = "lockdown_source";
    private static final Object QUICK_LOCK = new Object();

    private LockdownManager() { }

    public static boolean isLockdownActive() {
        Context c = com.sakib.portebo.PorteBoApp.getInstance();
        return c != null && isLockdownActive(c);
    }

    public static boolean isLockdownActive(Context c) {
        return getLockdownEndTimestamp(c) > 0L;
    }

    public static long getRemainingSeconds() {
        Context c = com.sakib.portebo.PorteBoApp.getInstance();
        return c == null ? 0L : getRemainingSeconds(c);
    }

    public static long getRemainingSeconds(Context c) {
        if (c == null) return 0L;
        Context app = c.getApplicationContext();
        long trustedNow = PrefsManager.syncClockAndGetTrustedNow(app);
        long end = getLockdownEndTimestampWithNow(app, trustedNow);
        return end > trustedNow ? (end - trustedNow) / 1000L : 0L;
    }

    public static long getLockdownEndTimestamp() {
        Context c = com.sakib.portebo.PorteBoApp.getInstance();
        return c == null ? 0L : getLockdownEndTimestamp(c);
    }

    /** Always reads the current persisted quick, daily, and scheduled lockdowns using trusted time. */
    public static long getLockdownEndTimestamp(Context c) {
        if (c == null) return 0L;
        Context app = c.getApplicationContext();
        long trustedNow = PrefsManager.syncClockAndGetTrustedNow(app);
        return getLockdownEndTimestampWithNow(app, trustedNow);
    }

    private static long getLockdownEndTimestampWithNow(Context app, long trustedNow) {
        long end = getQuickLockdownEndTimestamp(app, trustedNow);
        SharedPreferences r = app.getSharedPreferences(ROUTINE, Context.MODE_PRIVATE);
        if (r.getBoolean("daily_enabled", false)) {
            end = Math.max(end, dailyWindowEnd(
                    trustedNow,
                    r.getString("start", "18:00"),
                    r.getString("end", "22:00"),
                    r.getString("timezone_id", "")
            ));
        }
        end = Math.max(end, scheduledWindowEnd(trustedNow, r.getString("exams", "[]")));
        return end > trustedNow ? end : 0L;
    }

    public static LockdownSource getActiveSource() {
        Context c = com.sakib.portebo.PorteBoApp.getInstance();
        if (c == null) return LockdownSource.NONE;
        Context app = c.getApplicationContext();
        long trustedNow = PrefsManager.syncClockAndGetTrustedNow(app);
        if (getQuickLockdownEndTimestamp(app, trustedNow) > trustedNow) {
            String src = app.getSharedPreferences(LOCK, Context.MODE_PRIVATE).getString(KEY_SOURCE, "QUICK");
            try {
                return LockdownSource.valueOf(src);
            } catch (Exception ignored) {
                return LockdownSource.QUICK;
            }
        }
        SharedPreferences r = app.getSharedPreferences(ROUTINE, Context.MODE_PRIVATE);
        if (r.getBoolean("daily_enabled", false)
                && dailyWindowEnd(
                        trustedNow,
                        r.getString("start", "18:00"),
                        r.getString("end", "22:00"),
                        r.getString("timezone_id", "")
                ) > trustedNow) {
            return LockdownSource.DAILY_ROUTINE;
        }
        return scheduledWindowEnd(trustedNow, r.getString("exams", "[]")) > trustedNow
                ? LockdownSource.EXAM_ROUTINE : LockdownSource.NONE;
    }

    private static long getQuickLockdownEndTimestamp(Context app, long trustedNow) {
        synchronized (QUICK_LOCK) {
            SharedPreferences lockPrefs = app.getSharedPreferences(LOCK, Context.MODE_PRIVATE);
            long endTimestamp = lockPrefs.getLong(KEY_END_TIMESTAMP, 0L);
            if (endTimestamp <= 0L) {
                return 0L;
            }

            long endElapsed = lockPrefs.getLong(KEY_END_ELAPSED, -1L);
            int savedBootCount = lockPrefs.getInt(KEY_BOOT_COUNT, -1);
            long anchorElapsed = lockPrefs.getLong(KEY_ANCHOR_ELAPSED, -1L);
            long nowElapsed = SystemClock.elapsedRealtime();
            int currentBootCount = PrefsManager.getBootCount(app);

            boolean bootChanged = (currentBootCount != -1 && savedBootCount != -1 && currentBootCount != savedBootCount);
            boolean elapsedReboot = ((currentBootCount == -1 || savedBootCount == -1)
                    && anchorElapsed >= 0L && nowElapsed < anchorElapsed);

            if (bootChanged || elapsedReboot || endElapsed <= 0L) {
                long remainingMs = endTimestamp - trustedNow;
                if (remainingMs <= 0L) {
                    clearQuickLockdown(lockPrefs);
                    return 0L;
                }
                long newEndElapsed = nowElapsed + remainingMs;
                lockPrefs.edit()
                        .putLong(KEY_END_ELAPSED, newEndElapsed)
                        .putInt(KEY_BOOT_COUNT, currentBootCount)
                        .putLong(KEY_ANCHOR_ELAPSED, nowElapsed)
                        .commit();
                return endTimestamp;
            }

            long remainingMs = endElapsed - nowElapsed;
            if (remainingMs <= 0L) {
                clearQuickLockdown(lockPrefs);
                return 0L;
            }
            return trustedNow + remainingMs;
        }
    }

    public static void reanchorQuickLockdownOnBoot(Context c) {
        if (c == null) return;
        Context app = c.getApplicationContext();
        long trustedNow = PrefsManager.syncClockAndGetTrustedNow(app);
        synchronized (QUICK_LOCK) {
            SharedPreferences lockPrefs = app.getSharedPreferences(LOCK, Context.MODE_PRIVATE);
            long endTimestamp = lockPrefs.getLong(KEY_END_TIMESTAMP, 0L);
            if (endTimestamp <= 0L) return;

            long remainingMs = endTimestamp - trustedNow;
            if (remainingMs <= 0L) {
                clearQuickLockdown(lockPrefs);
                return;
            }
            long nowElapsed = SystemClock.elapsedRealtime();
            int currentBootCount = PrefsManager.getBootCount(app);
            lockPrefs.edit()
                    .putLong(KEY_END_ELAPSED, nowElapsed + remainingMs)
                    .putInt(KEY_BOOT_COUNT, currentBootCount)
                    .putLong(KEY_ANCHOR_ELAPSED, nowElapsed)
                    .commit();
        }
    }

    private static void clearQuickLockdown(SharedPreferences lockPrefs) {
        lockPrefs.edit()
                .remove(KEY_END_TIMESTAMP)
                .remove(KEY_END_ELAPSED)
                .remove(KEY_BOOT_COUNT)
                .remove(KEY_ANCHOR_ELAPSED)
                .remove(KEY_SOURCE)
                .commit();
    }

    private static String safeTzId(String timezoneId) {
        return (timezoneId == null || timezoneId.trim().isEmpty())
                ? TimeZone.getDefault().getID()
                : timezoneId.trim();
    }

    private static long dailyWindowEnd(long trustedNow, String start, String finish, String timezoneId) {
        try {
            int[] a = parse(start), b = parse(finish);
            TimeZone tz = TimeZone.getTimeZone(safeTzId(timezoneId));
            Calendar base = Calendar.getInstance(tz);
            base.setTimeInMillis(trustedNow);
            for (int back = 0; back <= 1; back++) {
                Calendar s = (Calendar) base.clone();
                s.add(Calendar.DAY_OF_YEAR, -back);
                s.set(Calendar.HOUR_OF_DAY, a[0]);
                s.set(Calendar.MINUTE, a[1]);
                s.set(Calendar.SECOND, 0);
                s.set(Calendar.MILLISECOND, 0);
                Calendar e = (Calendar) s.clone();
                e.set(Calendar.HOUR_OF_DAY, b[0]);
                e.set(Calendar.MINUTE, b[1]);
                if (b[0] * 60 + b[1] <= a[0] * 60 + a[1]) e.add(Calendar.DAY_OF_YEAR, 1);
                if (trustedNow >= s.getTimeInMillis() && trustedNow < e.getTimeInMillis()) {
                    return e.getTimeInMillis();
                }
            }
        } catch (Exception ignored) { }
        return 0L;
    }

    private static long scheduledWindowEnd(long trustedNow, String json) {
        try {
            JSONArray a = new JSONArray(json);
            long maxEnd = 0L;
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                String tzId = safeTzId(o.optString("timezoneId", ""));
                if (o.has("startDate") && o.has("endDate")) {
                    long sMs = parseDateTimeInTz(o.optString("startDate"), o.optString("startTime", "18:00"), tzId);
                    long eMs = parseDateTimeInTz(o.optString("endDate"), o.optString("endTime", "22:00"), tzId);
                    if (sMs > 0L && eMs > sMs && trustedNow >= sMs && trustedNow < eMs) {
                        maxEnd = Math.max(maxEnd, eMs);
                    }
                } else {
                    String[] dp = o.optString("date", "").trim().split("-");
                    if (dp.length != 3) continue;
                    Calendar s = Calendar.getInstance(TimeZone.getTimeZone(tzId));
                    s.setLenient(false);
                    s.set(Integer.parseInt(dp[0]), Integer.parseInt(dp[1]) - 1, Integer.parseInt(dp[2]), 0, 0, 0);
                    s.set(Calendar.MILLISECOND, 0);
                    s.add(Calendar.DAY_OF_YEAR, -1);
                    s.set(Calendar.HOUR_OF_DAY, 18);
                    Calendar e = (Calendar) s.clone();
                    e.add(Calendar.HOUR_OF_DAY, 4);
                    long sMs = s.getTimeInMillis();
                    long eMs = e.getTimeInMillis();
                    if (trustedNow >= sMs && trustedNow < eMs) {
                        maxEnd = Math.max(maxEnd, eMs);
                    }
                }
            }
            return maxEnd;
        } catch (Exception ignored) { }
        return 0L;
    }

    private static long parseDateTimeInTz(String dateStr, String timeStr, String tzId) {
        try {
            String d = dateStr == null ? "" : dateStr.trim();
            String t = timeStr == null ? "00:00" : timeStr.trim();
            String[] dp = d.split("-");
            String[] tp = t.split(":");
            if (dp.length != 3 || tp.length != 2) return 0L;
            int year = Integer.parseInt(dp[0]);
            int month = Integer.parseInt(dp[1]);
            int day = Integer.parseInt(dp[2]);
            int hour = Integer.parseInt(tp[0]);
            int minute = Integer.parseInt(tp[1]);
            Calendar cal = Calendar.getInstance(TimeZone.getTimeZone(safeTzId(tzId)));
            cal.setLenient(false);
            cal.set(year, month - 1, day, hour, minute, 0);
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

    public static void startLockdown(Context c, int minutes, LockdownSource source) {
        if (c == null || minutes <= 0) return;
        Context app = c.getApplicationContext();
        long trustedNow = PrefsManager.syncClockAndGetTrustedNow(app);
        long durationMs = minutes * 60L * 1000L;
        long endTimestamp = trustedNow + durationMs;
        long nowElapsed = SystemClock.elapsedRealtime();
        long endElapsed = nowElapsed + durationMs;
        int bootCount = PrefsManager.getBootCount(app);
        synchronized (QUICK_LOCK) {
            app.getSharedPreferences(LOCK, Context.MODE_PRIVATE).edit()
                    .putLong(KEY_END_TIMESTAMP, endTimestamp)
                    .putLong(KEY_END_ELAPSED, endElapsed)
                    .putInt(KEY_BOOT_COUNT, bootCount)
                    .putLong(KEY_ANCHOR_ELAPSED, nowElapsed)
                    .putString(KEY_SOURCE, source == null ? LockdownSource.QUICK.name() : source.name())
                    .commit();
        }
        AppMonitorService.checkImmediateForegroundLock(app);
    }
}