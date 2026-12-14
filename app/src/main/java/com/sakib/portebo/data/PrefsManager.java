package com.sakib.portebo.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.provider.Settings;
import com.sakib.portebo.PorteBoApp;
import com.sakib.portebo.R;
import com.sakib.portebo.model.DailyRoutine;
import com.sakib.portebo.security.ParentControlManager;
import com.sakib.portebo.ui.LanguageManager;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

public final class PrefsManager {
    private static final String CLOCK_PREFS = "portebo_clock_guard";
    private static final String KEY_LAST_WALL = "last_wall";
    private static final String KEY_LAST_ELAPSED = "last_elapsed";
    private static final String KEY_LAST_BOOT_COUNT = "last_boot_count";
    private static final String KEY_TRUSTED_OFFSET = "trusted_offset";
    private static final long DRIFT_THRESHOLD_MS = 5_000L;
    private static final Object CLOCK_LOCK = new Object();

    private static SharedPreferences prefs;
    private static Context appContext;

    private PrefsManager() { }

    public static void init(Context context) {
        if (prefs == null && context != null) {
            appContext = context.getApplicationContext();
            prefs = appContext.getSharedPreferences("portebo_prefs", Context.MODE_PRIVATE);
        }
    }

    public static int getBootCount(Context context) {
        Context ctx = context != null ? context.getApplicationContext() : appContext;
        if (ctx == null) return -1;
        try {
            return Settings.Global.getInt(ctx.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        } catch (Exception ignored) {
            return -1;
        }
    }

    public static long syncClockAndGetTrustedNow(Context context) {
        synchronized (CLOCK_LOCK) {
            long nowWall = System.currentTimeMillis();
            long nowElapsed = SystemClock.elapsedRealtime();
            Context ctx = context != null ? context.getApplicationContext() : appContext;
            if (ctx == null) {
                return nowWall;
            }
            if (appContext == null) {
                appContext = ctx;
            }
            SharedPreferences cp = ctx.getSharedPreferences(CLOCK_PREFS, Context.MODE_PRIVATE);
            int currentBootCount = getBootCount(ctx);
            long trustedOffset = cp.getLong(KEY_TRUSTED_OFFSET, 0L);

            if (!cp.contains(KEY_LAST_WALL) || !cp.contains(KEY_LAST_ELAPSED)) {
                cp.edit()
                        .putLong(KEY_LAST_WALL, nowWall)
                        .putLong(KEY_LAST_ELAPSED, nowElapsed)
                        .putInt(KEY_LAST_BOOT_COUNT, currentBootCount)
                        .putLong(KEY_TRUSTED_OFFSET, trustedOffset)
                        .commit();
                return nowWall - trustedOffset;
            }

            long lastWall = cp.getLong(KEY_LAST_WALL, nowWall);
            long lastElapsed = cp.getLong(KEY_LAST_ELAPSED, nowElapsed);
            int lastBootCount = cp.getInt(KEY_LAST_BOOT_COUNT, -1);

            boolean bootChanged = (currentBootCount != -1 && lastBootCount != -1 && lastBootCount != currentBootCount);
            boolean elapsedRegressed = nowElapsed < lastElapsed;
            boolean offsetChanged = false;

            if (!bootChanged && !elapsedRegressed) {
                long drift = (nowWall - lastWall) - (nowElapsed - lastElapsed);
                if (Math.abs(drift) > DRIFT_THRESHOLD_MS) {
                    trustedOffset += drift;
                    offsetChanged = true;
                }
            }

            SharedPreferences.Editor editor = cp.edit()
                    .putLong(KEY_LAST_WALL, nowWall)
                    .putLong(KEY_LAST_ELAPSED, nowElapsed)
                    .putInt(KEY_LAST_BOOT_COUNT, currentBootCount)
                    .putLong(KEY_TRUSTED_OFFSET, trustedOffset);
            if (bootChanged || elapsedRegressed || offsetChanged) {
                editor.commit();
            } else {
                editor.apply();
            }
            return nowWall - trustedOffset;
        }
    }

    public static String getCurrentDayKey() {
        long trustedNow = appContext != null ? syncClockAndGetTrustedNow(appContext) : System.currentTimeMillis();
        return new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date(trustedNow));
    }

    public static DailyRoutine getDailyRoutine(Context c) {
        if (c == null) return new DailyRoutine(false, "18:00", "22:00", TimeZone.getDefault().getID());
        SharedPreferences p = c.getApplicationContext().getSharedPreferences("routine_data", Context.MODE_PRIVATE);
        String tzId = p.getString("timezone_id", "");
        if (tzId == null || tzId.trim().isEmpty()) {
            tzId = TimeZone.getDefault().getID();
        }
        return new DailyRoutine(
                p.getBoolean("daily_enabled", false),
                p.getString("start", "18:00"),
                p.getString("end", "22:00"),
                tzId
        );
    }

    public static void saveDailyRoutine(Context context, DailyRoutine routine) {
        if (context == null || routine == null || !ParentControlManager.canEdit(context)) return;
        context.getApplicationContext().getSharedPreferences("routine_data", Context.MODE_PRIVATE).edit()
                .putString("start", routine.getStartTime())
                .putString("end", routine.getEndTime())
                .putBoolean("daily_enabled", routine.isEnabled())
                .putString("timezone_id", routine.getTimezoneId())
                .apply();
    }

    public static void checkDailyMidnightReset() {
        if (prefs == null) return;
        String today = getCurrentDayKey();
        if (!today.equals(prefs.getString("last_reset_date", ""))) {
            SharedPreferences.Editor editor = prefs.edit();
            for (String key : prefs.getAll().keySet()) {
                if (key.startsWith("greylist_used_") || key.startsWith("greylist_no_")) {
                    editor.remove(key);
                }
            }
            editor.putString("last_reset_date", today).apply();
        }
    }

    public static void saveGreylistUsedSeconds(String packageName, int seconds) {
        if (prefs != null && packageName != null) {
            checkDailyMidnightReset();
            prefs.edit().putInt("greylist_used_" + packageName, Math.max(0, seconds)).apply();
        }
    }

    public static int getGreylistUsedSeconds(String packageName) {
        if (prefs == null || packageName == null) return 0;
        checkDailyMidnightReset();
        return Math.max(0, prefs.getInt("greylist_used_" + packageName, 0));
    }

    public static int getGreylistNoUsed(String packageName) {
        if (prefs == null || packageName == null) return 0;
        checkDailyMidnightReset();
        return Math.max(0, prefs.getInt("greylist_no_" + packageName, 0));
    }

    public static int incrementGreylistNoUsed(String packageName) {
        if (prefs == null || packageName == null) return 0;
        checkDailyMidnightReset();
        int next = getGreylistNoUsed(packageName) + 1;
        prefs.edit().putInt("greylist_no_" + packageName, next).apply();
        return next;
    }

    public static void setDoomscrollCooldownUntil(String packageName, long elapsedRealtimeMs) {
        if (prefs != null && packageName != null) {
            prefs.edit().putLong("doomscroll_cd_" + packageName, elapsedRealtimeMs).apply();
        }
    }

    public static long getDoomscrollCooldownRemainingMs(String packageName) {
        if (prefs == null || packageName == null) return 0L;
        long until = prefs.getLong("doomscroll_cd_" + packageName, 0L);
        long now = SystemClock.elapsedRealtime();
        // Reset stale value if device rebooted (elapsedRealtime restarted)
        if (until > now + 20_000L) {
            prefs.edit().remove("doomscroll_cd_" + packageName).apply();
            return 0L;
        }
        long remaining = until - now;
        if (remaining <= 0L && until > 0L) {
            prefs.edit().remove("doomscroll_cd_" + packageName).apply();
        }
        return Math.max(0L, remaining);
    }

    public static void saveBubblePosition(int x, int y) {
        if (prefs != null) prefs.edit().putInt("bubble_x", x).putInt("bubble_y", y).apply();
    }

    public static int getBubbleX() { return prefs != null ? prefs.getInt("bubble_x", 100) : 100; }
    public static int getBubbleY() { return prefs != null ? prefs.getInt("bubble_y", 300) : 300; }

    private static String localizedDefault(int resId, String fallback) {
        Context ctx = appContext != null ? appContext : PorteBoApp.getInstance();
        if (ctx == null) return fallback;
        return LanguageManager.wrap(ctx).getString(resId);
    }

    public static String getGreylistWarning() {
        String def = localizedDefault(R.string.default_greylist_warning, "Daily quota reached! Back to study.");
        if (prefs == null) return def;
        String saved = prefs.getString("warning_greylist", null);
        return (saved == null || saved.trim().isEmpty()) ? def : saved;
    }

    public static void saveGreylistWarning(String warning) {
        if (prefs != null && ParentControlManager.canEdit(appContext)) {
            prefs.edit().putString("warning_greylist", warning).apply();
        }
    }

    public static String getBlacklistWarning() {
        String def = localizedDefault(R.string.default_blacklist_warning, "Blocked during study lockdown.");
        if (prefs == null) return def;
        String saved = prefs.getString("warning_blacklist", null);
        return (saved == null || saved.trim().isEmpty()) ? def : saved;
    }

    public static void saveBlacklistWarning(String warning) {
        if (prefs != null && ParentControlManager.canEdit(appContext)) {
            prefs.edit().putString("warning_blacklist", warning).apply();
        }
    }

    public static String getDoomscrollQuestion() {
        String def = localizedDefault(R.string.default_doomscroll_question, "Are you doomscrolling?");
        if (prefs == null) return def;
        String saved = prefs.getString("doomscroll_question", null);
        return (saved == null || saved.trim().isEmpty()) ? def : saved;
    }

    public static void saveDoomscrollQuestion(String question) {
        if (prefs != null && ParentControlManager.canEdit(appContext)) {
            prefs.edit().putString("doomscroll_question", question == null ? "" : question.trim()).apply();
        }
    }

    public static String getLanguage() { return prefs != null ? prefs.getString("app_language", "en") : "en"; }

    public static void setLanguage(String language) {
        if (prefs != null && language != null && !language.trim().isEmpty()) {
            prefs.edit().putString("app_language", "bn".equals(language) ? "bn" : "en").apply();
        }
    }

    public static boolean isDarkMode() { return prefs == null || prefs.getBoolean("dark_mode", true); }

    public static void setDarkMode(boolean darkMode) {
        if (prefs != null) prefs.edit().putBoolean("dark_mode", darkMode).apply();
    }

    public static boolean isDevModeEnabled() { return prefs != null && prefs.getBoolean("dev_mode_unlocked", false); }

    public static void setDevModeEnabled(boolean enabled) {
        if (prefs != null) prefs.edit().putBoolean("dev_mode_unlocked", enabled).apply();
    }

    public static long getLastSeenVersionCode(Context context) {
        init(context);
        return prefs != null ? prefs.getLong("last_seen_version_code", -1L) : -1L;
    }

    public static void setLastSeenVersionCode(Context context, long versionCode) {
        init(context);
        if (prefs != null) {
            prefs.edit().putLong("last_seen_version_code", versionCode).apply();
        }
    }

    public static boolean hasChangedTier(Context context) {
        init(context);
        return prefs != null && prefs.getBoolean("has_changed_tier", false);
    }

    public static void markTierChanged(Context context) {
        init(context);
        if (prefs != null && !prefs.getBoolean("has_changed_tier", false)) {
            prefs.edit().putBoolean("has_changed_tier", true).apply();
        }
    }

    public static int getTiersReminderCount(Context context) {
        init(context);
        return prefs != null ? prefs.getInt("tiers_reminder_count", 0) : 0;
    }

    public static boolean wasTiersReminderShownToday(Context context) {
        init(context);
        if (prefs == null) return false;
        String lastDay = prefs.getString("tiers_reminder_last_day", "");
        return getCurrentDayKey().equals(lastDay);
    }

    public static void recordTiersReminderShown(Context context) {
        init(context);
        if (prefs != null) {
            int nextCount = prefs.getInt("tiers_reminder_count", 0) + 1;
            prefs.edit()
                    .putInt("tiers_reminder_count", nextCount)
                    .putString("tiers_reminder_last_day", getCurrentDayKey())
                    .apply();
        }
    }

    public static boolean isSetupCompleteShown(Context context) {
        init(context);
        return prefs != null && prefs.getBoolean("setup_complete_shown", false);
    }

    public static void markSetupCompleteShown(Context context) {
        init(context);
        if (prefs != null && !prefs.getBoolean("setup_complete_shown", false)) {
            prefs.edit().putBoolean("setup_complete_shown", true).apply();
        }
    }
}