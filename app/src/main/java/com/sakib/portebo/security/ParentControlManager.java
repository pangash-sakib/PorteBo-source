package com.sakib.portebo.security;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Base64;
import android.widget.Toast;

import com.sakib.portebo.R;
import com.sakib.portebo.ui.LanguageManager;
import com.sakib.portebo.util.AppToast;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Local, offline guardian gate for app-setting edits.
 */
public final class ParentControlManager {

    private static final String PREFS = "guardian_control";
    private static final String PIN_SALT = "pin_salt";
    private static final String PIN_HASH = "pin_hash";
    private static final int PBKDF2_ITERATIONS = 100_000;
    private static final int HASH_BITS = 256;
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final long LOCKOUT_MS = 30_000L;
    private static final long SESSION_MS = 15 * 60_000L;

    private static volatile long unlockedUntilElapsed;

    private ParentControlManager() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean hasPin(Context context) {
        return context != null && !prefs(context).getString(PIN_HASH, "").isEmpty();
    }

    public static boolean isEnabled(Context context) {
        return context != null && hasPin(context) && prefs(context).getBoolean("enabled", false);
    }

    public static boolean setEnabled(Context context, boolean enabled) {
        if (context == null || !hasPin(context) || !isGuardianSessionUnlocked()) {
            return false;
        }
        prefs(context).edit().putBoolean("enabled", enabled).apply();
        if (!enabled) {
            lock();
        }
        return true;
    }

    public static synchronized boolean setPin(Context context, String pin) {
        if (context == null || pin == null || !pin.matches("[0-9]{6,12}")) {
            return false;
        }
        if (hasPin(context) && !isGuardianSessionUnlocked()) {
            return false;
        }
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        try {
            byte[] hash = derive(pin.toCharArray(), salt);
            prefs(context).edit()
                    .putString(PIN_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
                    .putString(PIN_HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
                    .putInt("failed_attempts", 0)
                    .remove("lockout_until")
                    .remove("lockout_until_elapsed")
                    .remove("lockout_boot_count")
                    .apply();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static synchronized boolean verifyPin(Context context, String pin) {
        if (context == null || pin == null || lockoutRemainingMs(context) > 0 || !hasPin(context)) {
            return false;
        }
        SharedPreferences p = prefs(context);
        try {
            byte[] salt = Base64.decode(p.getString(PIN_SALT, ""), Base64.NO_WRAP);
            byte[] expected = Base64.decode(p.getString(PIN_HASH, ""), Base64.NO_WRAP);
            byte[] actual = derive(pin.toCharArray(), salt);
            if (MessageDigest.isEqual(expected, actual)) {
                p.edit()
                        .putInt("failed_attempts", 0)
                        .remove("lockout_until")
                        .remove("lockout_until_elapsed")
                        .remove("lockout_boot_count")
                        .apply();
                return true;
            }
        } catch (Exception ignored) {
        }
        int failures = p.getInt("failed_attempts", 0) + 1;
        SharedPreferences.Editor edit = p.edit();
        if (failures >= MAX_FAILED_ATTEMPTS) {
            edit.putInt("failed_attempts", 0)
                    .remove("lockout_until")
                    .putLong("lockout_until_elapsed", SystemClock.elapsedRealtime() + LOCKOUT_MS)
                    .putInt("lockout_boot_count", currentBootCount(context));
        } else {
            edit.putInt("failed_attempts", failures);
        }
        edit.apply();
        return false;
    }

    private static byte[] derive(char[] pin, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(pin, salt, PBKDF2_ITERATIONS, HASH_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
                    .generateSecret(spec)
                    .getEncoded();
        } finally {
            spec.clearPassword();
            Arrays.fill(pin, '\0');
        }
    }

    public static long getLockoutDurationMs() {
        return LOCKOUT_MS;
    }

    public static long lockoutRemainingMs(Context context) {
        if (context == null) {
            return 0L;
        }
        SharedPreferences p = prefs(context);
        long untilElapsed = p.getLong("lockout_until_elapsed", 0L);
        if (untilElapsed == 0L) {
            return 0L;
        }
        long nowElapsed = SystemClock.elapsedRealtime();
        int savedBoot = p.getInt("lockout_boot_count", -1);
        int nowBoot = currentBootCount(context);
        boolean rebooted = (savedBoot != -1 && nowBoot != -1 && savedBoot != nowBoot)
                || untilElapsed > nowElapsed + LOCKOUT_MS;
        long remaining = untilElapsed - nowElapsed;
        if (rebooted || remaining <= 0L) {
            p.edit()
                    .remove("lockout_until")
                    .remove("lockout_until_elapsed")
                    .remove("lockout_boot_count")
                    .apply();
            return 0L;
        }
        return remaining;
    }

    private static int currentBootCount(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return -1;
        }
        try {
            return Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        } catch (Exception ignored) {
            return -1;
        }
    }

    public static void unlock() {
        unlockedUntilElapsed = SystemClock.elapsedRealtime() + SESSION_MS;
    }

    public static void lock() {
        unlockedUntilElapsed = 0L;
    }

    public static long sessionRemainingMs() {
        return Math.max(0L, unlockedUntilElapsed - SystemClock.elapsedRealtime());
    }

    public static boolean isGuardianSessionUnlocked() {
        return sessionRemainingMs() > 0L;
    }

    public static boolean canEdit(Context context) {
        return context != null && (!isEnabled(context) || sessionRemainingMs() > 0L);
    }

    public static boolean requireEditAccess(Context context) {
        if (canEdit(context)) {
            return true;
        }
        if (context != null) {
            Context localized = LanguageManager.wrap(context);
            String msg = localized.getString(R.string.guardian_only_edit_rules);
            AppToast.warning(context, AppToast.defaultTitle(localized, AppToast.Type.WARNING), msg);
        }
        return false;
    }
}