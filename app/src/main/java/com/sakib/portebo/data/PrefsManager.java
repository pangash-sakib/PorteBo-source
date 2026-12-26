package com.sakib.portebo.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Build;
import android.os.LocaleList;
import android.os.SystemClock;
import android.provider.Settings;
import com.sakib.portebo.PorteBoApp;
import com.sakib.portebo.R;
import com.sakib.portebo.model.DailyRoutine;
import com.sakib.portebo.security.ParentControlManager;
import com.sakib.portebo.ui.LanguageManager;
import com.sakib.portebo.ui.NewFeatures;
import com.sakib.portebo.ui.ThemePaletteManager;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.ArrayList;
import java.util.List;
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

    private static String localizedDefaultForLocale(int resId, Locale locale, String fallback) {
        Context ctx = appContext != null ? appContext : PorteBoApp.getInstance();
        if (ctx == null) return fallback;
        Configuration configuration = new Configuration(ctx.getResources().getConfiguration());
        if (Build.VERSION.SDK_INT >= 24) {
            configuration.setLocales(new LocaleList(locale));
        } else {
            configuration.locale = locale;
        }
        return ctx.createConfigurationContext(configuration).getString(resId);
    }

    private static boolean isCustomMessage(String value, int resId, String enFallback, String bnFallback) {
        if (value == null) return false;
        String trimmed = value.trim();
        if (trimmed.isEmpty()) return false;
        String enDefault = localizedDefaultForLocale(resId, Locale.ENGLISH, enFallback).trim();
        String bnDefault = localizedDefaultForLocale(resId, new Locale("bn", "BD"), bnFallback).trim();
        return !trimmed.equals(enDefault) && !trimmed.equals(bnDefault);
    }

    private static String resolveMessage(String key, int resId, String enFallback, String bnFallback) {
        String currentDefault = localizedDefault(resId, enFallback);
        if (prefs == null) return currentDefault;
        String saved = prefs.getString(key, null);
        if (isCustomMessage(saved, resId, enFallback, bnFallback)) {
            return saved.trim();
        }
        return currentDefault;
    }

    private static void saveMessage(String key, String value, int resId, String enFallback, String bnFallback) {
        Context ctx = appContext != null ? appContext : PorteBoApp.getInstance();
        if (prefs == null || !ParentControlManager.canEdit(ctx)) return;
        String trimmed = value == null ? "" : value.trim();
        String currentDefault = localizedDefault(resId, enFallback).trim();
        if (trimmed.isEmpty()
                || trimmed.equals(currentDefault)
                || !isCustomMessage(trimmed, resId, enFallback, bnFallback)) {
            prefs.edit().remove(key).apply();
        } else {
            prefs.edit().putString(key, trimmed).apply();
        }
    }

    public static String getGreylistWarning() {
        return resolveMessage(
                "warning_greylist",
                R.string.default_greylist_warning,
                "Daily quota reached! Back to study.",
                "আজকের টাইম শেষ! এবার পড়তে বসো।"
        );
    }

    public static void saveGreylistWarning(String warning) {
        saveMessage(
                "warning_greylist",
                warning,
                R.string.default_greylist_warning,
                "Daily quota reached! Back to study.",
                "আজকের টাইম শেষ! এবার পড়তে বসো।"
        );
    }

    public static String getBlacklistWarning() {
        return resolveMessage(
                "warning_blacklist",
                R.string.default_blacklist_warning,
                "Blocked during study lockdown.",
                "Lockdown চলাকালীন এই App বন্ধ থাকবে।"
        );
    }

    public static void saveBlacklistWarning(String warning) {
        saveMessage(
                "warning_blacklist",
                warning,
                R.string.default_blacklist_warning,
                "Blocked during study lockdown.",
                "Lockdown চলাকালীন এই App বন্ধ থাকবে।"
        );
    }

    public static String getDoomscrollQuestion() {
        return resolveMessage(
                "doomscroll_question",
                R.string.default_doomscroll_question,
                "Are you doomscrolling?",
                "তুমি কি অকারণে Scroll করছো?"
        );
    }

    public static void saveDoomscrollQuestion(String question) {
        saveMessage(
                "doomscroll_question",
                question,
                R.string.default_doomscroll_question,
                "Are you doomscrolling?",
                "তুমি কি অকারণে Scroll করছো?"
        );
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

    public static boolean isPrivacyAccepted(Context context) {
        init(context);
        return prefs != null && prefs.getBoolean("privacy_accepted", false);
    }

    public static void setPrivacyAccepted(Context context, boolean accepted) {
        init(context);
        if (prefs != null) {
            prefs.edit().putBoolean("privacy_accepted", accepted).apply();
        }
    }

    public static void initOnboardingBaseline(Context context, boolean freshInstall) {
        init(context);
        if (prefs == null || prefs.getBoolean("onboarding_baseline_recorded", false)) {
            return;
        }
        boolean isFresh = freshInstall && prefs.getLong("last_seen_version_code", -1L) < 0L;
        prefs.edit()
                .putBoolean("onboarding_baseline_recorded", true)
                .putBoolean("getting_started_eligible", isFresh)
                .apply();
    }

    public static boolean isGettingStartedVisible(Context context) {
        init(context);
        return prefs != null
                && prefs.getBoolean("getting_started_eligible", false)
                && !prefs.getBoolean("getting_started_dismissed", false)
                && !prefs.getBoolean("getting_started_completed", false);
    }

    public static void markGettingStartedDismissed(Context context) {
        init(context);
        if (prefs != null) {
            prefs.edit().putBoolean("getting_started_dismissed", true).apply();
        }
    }

    public static void markGettingStartedCompleted(Context context) {
        init(context);
        if (prefs != null) {
            prefs.edit().putBoolean("getting_started_completed", true).apply();
        }
    }

    public static boolean isGettingStartedStepSeen(Context context, int stepBit) {
        init(context);
        return prefs != null && (prefs.getInt("getting_started_step_mask", 0) & stepBit) != 0;
    }

    public static void markGettingStartedStepSeen(Context context, int stepBit) {
        init(context);
        if (prefs != null) {
            int next = prefs.getInt("getting_started_step_mask", 0) | stepBit;
            prefs.edit().putInt("getting_started_step_mask", next).apply();
        }
    }

    public static boolean hasStartedQuickLockdown(Context context) {
        init(context);
        return prefs != null && prefs.getBoolean("getting_started_quick_lock_done", false);
    }

    public static void markQuickLockdownStarted(Context context) {
        init(context);
        if (prefs != null && !prefs.getBoolean("getting_started_quick_lock_done", false)) {
            prefs.edit().putBoolean("getting_started_quick_lock_done", true).apply();
        }
    }

    public static boolean hasScheduledLockdown(Context context) {
        if (context == null) return false;
        String examsJson = context.getApplicationContext()
                .getSharedPreferences("routine_data", Context.MODE_PRIVATE)
                .getString("exams", "[]");
        if (examsJson == null) return false;
        String trimmed = examsJson.trim();
        return !trimmed.isEmpty() && !"[]".equals(trimmed);
    }

    public static void markEyeComfortUsed(Context context) {
        init(context);
        if (prefs != null && !prefs.getBoolean("eye_comfort_used_once", false)) {
            prefs.edit().putBoolean("eye_comfort_used_once", true).apply();
        }
    }

    public static boolean hasUsedEyeComfort(Context context) {
        init(context);
        if (prefs != null && prefs.getBoolean("eye_comfort_used_once", false)) {
            return true;
        }
        boolean currentlyOn = context != null && ThemePaletteManager.isEyeComfortEnabled(context);
        if (currentlyOn && prefs != null) {
            prefs.edit().putBoolean("eye_comfort_used_once", true).apply();
        }
        return currentlyOn;
    }

    public static boolean isGettingStartedRoutineDone(Context context) {
        init(context);
        if (prefs == null) return false;
        if (prefs.getBoolean("getting_started_routine_done", false)) return true;
        boolean examSaved = hasScheduledLockdown(context);
        boolean done = hasStartedQuickLockdown(context)
                || getDailyRoutine(context).isEnabled()
                || examSaved;
        if (done) {
            prefs.edit().putBoolean("getting_started_routine_done", true).apply();
        }
        return done;
    }

    public static void resetGettingStarted(Context context) {
        init(context);
        if (prefs != null) {
            SharedPreferences.Editor editor = prefs.edit()
                    .putBoolean("onboarding_baseline_recorded", true)
                    .putBoolean("getting_started_eligible", true)
                    .putBoolean("getting_started_dismissed", false)
                    .putBoolean("getting_started_completed", false)
                    .putInt("getting_started_step_mask", 0);
            if (prefs.getLong("new_features_curr_version", -1L) > 0L) {
                editor.putBoolean("new_features_dismissed", false)
                        .putBoolean("new_features_completed", false)
                        .putString("new_features_checked_ids", "")
                        .putString("new_features_seen_ids", "");
            }
            editor.apply();
        }
    }

    public static void captureUpdateForNewFeatures(
            Context context,
            long previousLastSeenCode,
            long currentVersionCode,
            boolean freshInstall
    ) {
        init(context);
        if (prefs == null || currentVersionCode <= 0L) return;
        long capturedCurr = prefs.getLong("new_features_captured_curr_version", -1L);
        if (capturedCurr >= currentVersionCode) {
            return;
        }
        SharedPreferences.Editor editor = prefs.edit()
                .putLong("new_features_captured_curr_version", currentVersionCode);
        if (!freshInstall && previousLastSeenCode > 0L && previousLastSeenCode < currentVersionCode) {
            editor.putLong("new_features_prev_version", previousLastSeenCode)
                    .putLong("new_features_curr_version", currentVersionCode)
                    .putBoolean("new_features_dismissed", false)
                    .putBoolean("new_features_completed", false)
                    .putString("new_features_checked_ids", "")
                    .putString("new_features_seen_ids", "");
        } else {
            editor.putLong("new_features_prev_version", -1L)
                    .putLong("new_features_curr_version", -1L)
                    .putBoolean("new_features_dismissed", false)
                    .putBoolean("new_features_completed", false)
                    .putString("new_features_checked_ids", "")
                    .putString("new_features_seen_ids", "");
        }
        editor.apply();
    }

    public static long getNewFeaturesPreviousVersion(Context context) {
        init(context);
        return prefs != null ? prefs.getLong("new_features_prev_version", -1L) : -1L;
    }

    public static long getNewFeaturesCurrentVersion(Context context) {
        init(context);
        return prefs != null ? prefs.getLong("new_features_curr_version", -1L) : -1L;
    }

    public static boolean isNewFeaturesVisible(Context context) {
        init(context);
        if (prefs == null) return false;
        if (prefs.getBoolean("new_features_dismissed", false)
                || prefs.getBoolean("new_features_completed", false)) {
            return false;
        }
        long prev = prefs.getLong("new_features_prev_version", -1L);
        long curr = prefs.getLong("new_features_curr_version", -1L);
        return !NewFeatures.getForRange(prev, curr).isEmpty();
    }

    public static void markNewFeaturesDismissed(Context context) {
        init(context);
        if (prefs != null) {
            prefs.edit().putBoolean("new_features_dismissed", true).apply();
        }
    }

    public static void markNewFeaturesCompleted(Context context) {
        init(context);
        if (prefs != null) {
            prefs.edit().putBoolean("new_features_completed", true).apply();
        }
    }

    public static boolean isUpdatedNoticeVisible(Context context) {
        init(context);
        if (prefs == null) return false;
        long prev = prefs.getLong("new_features_prev_version", -1L);
        long curr = prefs.getLong("new_features_curr_version", -1L);
        if (prev <= 0L || curr <= prev) {
            return false;
        }
        if (!NewFeatures.getForRange(prev, curr).isEmpty()) {
            return false;
        }
        return prefs.getLong("updated_notice_dismissed_version", -1L) != curr;
    }

    public static void markUpdatedNoticeDismissed(Context context) {
        init(context);
        if (prefs == null) return;
        long curr = prefs.getLong("new_features_curr_version", -1L);
        if (curr > 0L) {
            prefs.edit().putLong("updated_notice_dismissed_version", curr).apply();
        }
    }

    public static boolean isAnyHomeCardVisible(Context context) {
        return isGettingStartedVisible(context)
                || isNewFeaturesVisible(context)
                || isUpdatedNoticeVisible(context);
    }

    private static boolean hasIdToken(String key, String id) {
        if (prefs == null || id == null || id.isEmpty()) return false;
        String stored = prefs.getString(key, "");
        return stored != null && stored.contains("|" + id + "|");
    }

    private static void addIdToken(String key, String id) {
        if (prefs == null || id == null || id.isEmpty()) return;
        String stored = prefs.getString(key, "");
        if (stored == null) stored = "";
        String token = "|" + id + "|";
        if (!stored.contains(token)) {
            String next = stored.isEmpty() ? token : (stored + id + "|");
            prefs.edit().putString(key, next).apply();
        }
    }

    public static boolean isNewFeatureChecked(Context context, String id) {
        init(context);
        return hasIdToken("new_features_checked_ids", id);
    }

    public static void markNewFeatureChecked(Context context, String id) {
        init(context);
        addIdToken("new_features_checked_ids", id);
    }

    public static void markNewFeatureTargetOpened(Context context, NewFeatures.TargetScreen targetScreen) {
        init(context);
        if (prefs == null || targetScreen == null
                || isGettingStartedVisible(context)
                || !isNewFeaturesVisible(context)) {
            return;
        }
        long prev = getNewFeaturesPreviousVersion(context);
        long curr = getNewFeaturesCurrentVersion(context);
        List<NewFeatures.FeatureEntry> items = NewFeatures.getForRange(prev, curr);
        for (NewFeatures.FeatureEntry entry : items) {
            if (entry.targetScreen == targetScreen && entry.stateCheck == null) {
                addIdToken("new_features_checked_ids", entry.id);
            }
        }
    }

    public static boolean isNewFeatureSeen(Context context, String id) {
        init(context);
        return hasIdToken("new_features_seen_ids", id);
    }

    public static void markNewFeatureSeen(Context context, String id) {
        init(context);
        addIdToken("new_features_seen_ids", id);
    }

    public static final String KEY_USAGE_MODE = "usage_mode";
    public static final String USAGE_MODE_ROLLING = "rolling";
    public static final String USAGE_MODE_CALENDAR = "calendar";

    public static String getUsageMode(Context context) {
        init(context);
        if (prefs == null) return USAGE_MODE_ROLLING;
        String raw = prefs.getString(KEY_USAGE_MODE, USAGE_MODE_ROLLING);
        return USAGE_MODE_CALENDAR.equals(raw) ? USAGE_MODE_CALENDAR : USAGE_MODE_ROLLING;
    }

    public static void setUsageMode(Context context, String mode) {
        init(context);
        if (prefs == null) return;
        String normalized = USAGE_MODE_CALENDAR.equals(mode) ? USAGE_MODE_CALENDAR : USAGE_MODE_ROLLING;
        prefs.edit().putString(KEY_USAGE_MODE, normalized).apply();
    }

    public static final String KEY_APP_TIERS_SORT = "app_tiers_sort";

    public static String getAppTiersSort(Context context) {
        init(context);
        if (prefs == null) return "NAME_ASC";
        return prefs.getString(KEY_APP_TIERS_SORT, "NAME_ASC");
    }

    public static void setAppTiersSort(Context context, String sortKey) {
        init(context);
        if (prefs == null) return;
        String safe = (sortKey == null || sortKey.isEmpty()) ? "NAME_ASC" : sortKey;
        prefs.edit().putString(KEY_APP_TIERS_SORT, safe).apply();
    }

    public static boolean wasAutoTierRunToday(Context context) {
        init(context);
        if (prefs == null) return false;
        String lastDay = prefs.getString("auto_tier_last_day", "");
        return getCurrentDayKey().equals(lastDay);
    }

    public static void markAutoTierRunToday(Context context) {
        init(context);
        if (prefs != null) {
            prefs.edit().putString("auto_tier_last_day", getCurrentDayKey()).apply();
        }
    }

    public static final String KEY_APP_TIERS_RECENT = "app_tiers_recent_pkgs";
    private static final int MAX_RECENT_APP_TIERS = 6;

    public static List<String> getRecentAppTierPkgs(Context context) {
        init(context);
        List<String> out = new ArrayList<>();
        if (prefs == null) return out;
        String raw = prefs.getString(KEY_APP_TIERS_RECENT, "");
        if (raw == null || raw.isEmpty()) return out;
        String[] parts = raw.split(",");
        for (String p : parts) {
            String trimmed = p.trim();
            if (!trimmed.isEmpty() && !out.contains(trimmed)) {
                out.add(trimmed);
                if (out.size() >= MAX_RECENT_APP_TIERS) break;
            }
        }
        return out;
    }

    public static void addRecentAppTierPkg(Context context, String pkg) {
        if (pkg == null || pkg.trim().isEmpty()) return;
        init(context);
        if (prefs == null) return;
        String clean = pkg.trim();
        List<String> list = getRecentAppTierPkgs(context);
        list.remove(clean);
        list.add(0, clean);
        while (list.size() > MAX_RECENT_APP_TIERS) {
            list.remove(list.size() - 1);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(list.get(i));
        }
        prefs.edit().putString(KEY_APP_TIERS_RECENT, sb.toString()).apply();
    }
}