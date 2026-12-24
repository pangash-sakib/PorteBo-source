package com.sakib.portebo.service;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import com.sakib.portebo.data.AppTierManager;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.lockdown.LockdownManager;
import com.sakib.portebo.model.AppItem;
import com.sakib.portebo.overlay.DebugLog;
import com.sakib.portebo.overlay.OverlayManager;
import com.sakib.portebo.util.AccessibilityStatus;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

public class AppMonitorService extends AccessibilityService {
    private static final long DOOMSCROLL_YES_COOLDOWN_MS = 15_000L;
    private static final long HOME_EXIT_GRACE_MS = 550L;
    private static final long STALE_REPLACE_MS = 200L;
    private static final long STALE_ACTIVE_EXIT_MS = 300L;
    private static final long REOPEN_GUARD_MS = 600L;
    private static final long CHECKPOINT_INTERVAL_MS = 20_000L;
    private static final long YES_EXIT_CHECK_DELAY_MS = 1_500L;
    private static final long START_CHECK_RETRY_DELAY_MS = 400L;
    private static final long WATCHDOG_INTERVAL_MS = 1_500L;
    private static final long WATCHDOG_VERBOSE_MS = 10_000L;

    private static final String SESSION_PREFS_NAME = "portebo_greylist_session";
    private static final String KEY_SESSION_PKG = "session_pkg";
    private static final String KEY_SESSION_DAY = "session_day";
    private static final String KEY_SESSION_START_TIME = "session_start_time";
    private static final String KEY_LAST_CHECKPOINT = "last_checkpoint";

    private static AppMonitorService instance;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private final Map<String, Long> nextCheckRemainingMsMap = new HashMap<>();
    private final Set<String> homePackages = new CopyOnWriteArraySet<>();

    private String stablePkg, pendingPkg, activePkg, activeDay;
    private String doomscrollPkg;
    private String closingPkg;
    private String retriedRawPkg;
    private volatile String lastWindowEventPkg;
    private long pendingSetAtMs;
    private long lastActivePkgEventMs;
    private long closingUntilMs;
    private long reopenGuardUntilMs;
    private boolean closingReopenSeen;
    private volatile boolean ready;
    private volatile boolean screenInteractive = true;
    private boolean screenReceiverRegistered;
    private boolean doomscrollPaused;
    private boolean keepVisible;
    private boolean bubbleKeptVisibleLogged;
    private AppItem activeApp;
    private long sessionStartTime;
    private long sessionBaseUsedMs;
    private String yesExitCheckPkg;
    private AppItem yesExitCheckItem;
    private String startCheckRetryPkg;
    private String startCheckRetryActivePkg;
    private long lastWindowSeenAtMs;
    private int watchdogMisses;
    private boolean watchdogLastListed;
    private boolean watchdogHasRun;
    private long watchdogPauseUntilMs = -1L;
    private String lastBubbleState = "unknown";

    private final Runnable stabilize = this::onStableForeground;
    private final Runnable closingRecheckRunnable = this::onClosingRecheck;
    private final Runnable keepVisibleRecheckRunnable = this::onKeepVisibleRecheck;
    private final Runnable yesExitCheckRunnable = this::onYesExitCheck;
    private final Runnable startCheckRetryRunnable = this::onStartCheckRetry;
    private final Runnable sessionWatchdogRunnable = this::onSessionWatchdog;

    private final Runnable bubbleTickRunnable = new Runnable() {
        @Override
        public void run() {
            if (activeApp == null || activePkg == null || doomscrollPaused) return;
            if (!screenInteractive || !isScreenOnAndUnlocked()) {
                screenInteractive = false;
                onScreenOff();
                return;
            }

            long now = SystemClock.elapsedRealtime();
            String day = PrefsManager.getCurrentDayKey();
            if (activeDay != null && !activeDay.equals(day)) {
                sessionBaseUsedMs = 0L;
                sessionStartTime = now;
                activeDay = day;
                activeApp.setUsedSeconds(0);
                PrefsManager.saveGreylistUsedSeconds(activePkg, 0);
                persistSessionStart(activePkg, day, now);

                long remainingQuotaMs = activeApp.getQuotaSeconds() * 1000L;
                long nextCheckMs = scheduleNextCheckMs(activePkg, activeApp.getQuotaSeconds());
                handler.removeCallbacks(quotaExpiryRunnable);
                handler.removeCallbacks(doomscrollCheckRunnable);
                handler.removeCallbacks(checkpointRunnable);
                handler.postDelayed(quotaExpiryRunnable, remainingQuotaMs);
                handler.postDelayed(doomscrollCheckRunnable, Math.max(1_000L, nextCheckMs));
                handler.postDelayed(checkpointRunnable, CHECKPOINT_INTERVAL_MS);
            }

            long quotaTotalMs = activeApp.getQuotaSeconds() * 1000L;
            long elapsedMs = Math.max(0L, now - sessionStartTime);
            long totalUsedMs = Math.min(quotaTotalMs, sessionBaseUsedMs + elapsedMs);
            int usedSec = (int) Math.min(activeApp.getQuotaSeconds(), totalUsedMs / 1000L);
            activeApp.setUsedSeconds(usedSec);

            int remainSec = Math.max(0, activeApp.getQuotaSeconds() - usedSec);
            OverlayManager.getInstance(AppMonitorService.this).updateBubbleTimer(remainSec);

            if (totalUsedMs >= quotaTotalMs || remainSec <= 0) {
                onQuotaExpired();
                return;
            }

            handler.postDelayed(this, 1000L);
        }
    };

    private final Runnable doomscrollCheckRunnable = new Runnable() {
        @Override
        public void run() {
            if (activeApp == null || activePkg == null || doomscrollPaused) return;
            if (!screenInteractive || !isScreenOnAndUnlocked()) {
                screenInteractive = false;
                onScreenOff();
                return;
            }

            final String pkg = activePkg;
            final AppItem item = activeApp;

            long now = SystemClock.elapsedRealtime();
            long quotaTotalMs = item.getQuotaSeconds() * 1000L;
            long elapsedMs = Math.max(0L, now - sessionStartTime);
            long totalUsedMs = Math.min(quotaTotalMs, sessionBaseUsedMs + elapsedMs);
            int usedSec = (int) Math.min(item.getQuotaSeconds(), totalUsedMs / 1000L);

            item.setUsedSeconds(usedSec);
            sessionBaseUsedMs = totalUsedMs;
            sessionStartTime = now;
            PrefsManager.saveGreylistUsedSeconds(pkg, usedSec);
            clearPersistedSession();
            nextCheckRemainingMsMap.remove(pkg);
            stopAllCallbacks();

            if (totalUsedMs >= quotaTotalMs || usedSec >= item.getQuotaSeconds()) {
                onQuotaExpired();
                return;
            }

            triggerDoomscrollOverlay(pkg, item, false, 0);
        }
    };

    private final Runnable quotaExpiryRunnable = this::onQuotaExpired;

    private final Runnable checkpointRunnable = new Runnable() {
        @Override
        public void run() {
            if (activeApp == null || activePkg == null || doomscrollPaused) return;
            if (!screenInteractive || !isScreenOnAndUnlocked()) {
                screenInteractive = false;
                onScreenOff();
                return;
            }

            saveCheckpoint(SystemClock.elapsedRealtime());
            handler.postDelayed(this, CHECKPOINT_INTERVAL_MS);
        }
    };

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            String action = intent.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                screenInteractive = false;
                onScreenOff();
            } else if (Intent.ACTION_USER_PRESENT.equals(action)) {
                if (isScreenOnAndUnlocked()) {
                    screenInteractive = true;
                    onScreenUnlockedResume();
                }
            } else if (Intent.ACTION_TIME_CHANGED.equals(action)
                    || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
                PrefsManager.syncClockAndGetTrustedNow(AppMonitorService.this);
                AlarmScheduler.rescheduleDailyAlarms(AppMonitorService.this);
                onTimeOrTimezoneChanged(AppMonitorService.this);
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        PrefsManager.init(this);
        PrefsManager.syncClockAndGetTrustedNow(this);
        screenInteractive = isScreenOnAndUnlocked();
        registerScreenStateReceiver();
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        DebugLog.add("ACC_SVC onServiceConnected elapsed=" + SystemClock.elapsedRealtime() + "ms");
        AccessibilityStatus.notifyServiceConnected();
        screenInteractive = isScreenOnAndUnlocked();
        registerScreenStateReceiver();
        new Thread(() -> {
            PrefsManager.init(this);
            AppTierManager.init(this);
            refreshHomePackages();
            PrefsManager.syncClockAndGetTrustedNow(this);
            recoverPersistedSession();
            handler.post(() -> {
                ready = true;
                DebugLog.add("ACC_SVC ready=true elapsed=" + SystemClock.elapsedRealtime() + "ms");
                if (screenInteractive) {
                    checkImmediateForegroundLock(this);
                    if (pendingPkg != null) onStableForeground();
                }
            });
        }, "portebo-accessibility-init").start();
    }

    private void registerScreenStateReceiver() {
        if (screenReceiverRegistered) return;
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(screenReceiver, filter);
            }
            screenReceiverRegistered = true;
        } catch (Exception ignored) { }
    }

    private SharedPreferences sessionPrefs() {
        return getApplicationContext().getSharedPreferences(SESSION_PREFS_NAME, Context.MODE_PRIVATE);
    }

    private void persistSessionStart(String pkg, String day, long startElapsedMs) {
        if (pkg == null) return;
        sessionPrefs().edit()
                .putString(KEY_SESSION_PKG, pkg)
                .putString(KEY_SESSION_DAY, day == null ? PrefsManager.getCurrentDayKey() : day)
                .putLong(KEY_SESSION_START_TIME, startElapsedMs)
                .putLong(KEY_LAST_CHECKPOINT, startElapsedMs)
                .apply();
    }

    private void saveCheckpoint(long checkpointElapsedMs) {
        if (activePkg == null) return;
        SharedPreferences sp = sessionPrefs();
        if (!activePkg.equals(sp.getString(KEY_SESSION_PKG, null))) return;
        sp.edit().putLong(KEY_LAST_CHECKPOINT, checkpointElapsedMs).apply();
    }

    private void clearPersistedSession() {
        sessionPrefs().edit()
                .remove(KEY_SESSION_PKG)
                .remove(KEY_SESSION_DAY)
                .remove(KEY_SESSION_START_TIME)
                .remove(KEY_LAST_CHECKPOINT)
                .commit();
    }

    private void recoverPersistedSession() {
        SharedPreferences sp = sessionPrefs();
        String savedPkg = sp.getString(KEY_SESSION_PKG, null);
        String savedDay = sp.getString(KEY_SESSION_DAY, null);
        long savedStart = sp.getLong(KEY_SESSION_START_TIME, -1L);
        long savedCheckpoint = sp.getLong(KEY_LAST_CHECKPOINT, -1L);

        if (savedPkg == null || savedStart < 0L) {
            clearPersistedSession();
            return;
        }

        long now = SystemClock.elapsedRealtime();
        // Reboot detected: elapsedRealtime restarted below sessionStartTime -> discard session
        if (savedStart > now) {
            DebugLog.add("SESSION discard after reboot package=" + savedPkg);
            clearPersistedSession();
            return;
        }

        String today = PrefsManager.getCurrentDayKey();
        if (savedDay != null && !savedDay.equals(today)) {
            DebugLog.add("SESSION discard from previous day package=" + savedPkg);
            clearPersistedSession();
            return;
        }

        long effectiveCheckpoint = Math.min(now, Math.max(savedStart, savedCheckpoint));
        long chargedMs = Math.max(0L, effectiveCheckpoint - savedStart);
        int chargedSec = (int) (chargedMs / 1000L);

        if (chargedSec > 0) {
            int existingUsed = PrefsManager.getGreylistUsedSeconds(savedPkg);
            int updatedUsed = existingUsed + chargedSec;
            AppItem item = AppTierManager.getApp(savedPkg);
            if (item != null) {
                updatedUsed = Math.min(item.getQuotaSeconds(), updatedUsed);
                item.setUsedSeconds(updatedUsed);
            }
            PrefsManager.saveGreylistUsedSeconds(savedPkg, updatedUsed);
            DebugLog.add("SESSION recovered package=" + savedPkg + " charged=" + chargedSec + "s totalUsed=" + updatedUsed + "s");
        }

        // Clear immediately so the persisted session is never charged twice
        clearPersistedSession();
    }

    private boolean isScreenOnAndUnlocked() {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null && !pm.isInteractive()) {
            return false;
        }
        KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        return km == null || !km.isKeyguardLocked();
    }

    private void stopAllCallbacks() {
        handler.removeCallbacks(stabilize);
        handler.removeCallbacks(bubbleTickRunnable);
        handler.removeCallbacks(doomscrollCheckRunnable);
        handler.removeCallbacks(quotaExpiryRunnable);
        handler.removeCallbacks(checkpointRunnable);
        handler.removeCallbacks(keepVisibleRecheckRunnable);
        handler.removeCallbacks(sessionWatchdogRunnable);
        watchdogPauseUntilMs = -1L;
        cancelYesExitCheck();
        cancelStartCheckRetry();
    }

    private void onScreenOff() {
        DebugLog.add("SCREEN_OFF -> pausing greylist & stopping all callbacks");
        handler.removeCallbacks(closingRecheckRunnable);
        handler.removeCallbacks(sessionWatchdogRunnable);
        cancelYesExitCheck();
        cancelStartCheckRetry();
        retriedRawPkg = null;
        pauseActiveGreylistSession(true);
        OverlayManager overlays = OverlayManager.getInstance(this);
        overlays.hideDoomscrollOverlay();
        overlays.forceHideBlockOverlayImmediate("screen_off");
    }

    private void onScreenUnlockedResume() {
        if (!ready) return;
        DebugLog.add("USER_PRESENT -> resuming foreground check");
        stopAllCallbacks();
        handler.removeCallbacks(closingRecheckRunnable);
        retriedRawPkg = null;
        String rootPkg = resolveCurrentRootPackage();
        String targetPkg = (rootPkg != null && !isTransient(rootPkg)) ? rootPkg : stablePkg;
        if (targetPkg != null) {
            DebugLog.add("PENDING set reason=unlock prev=" + pendingPkg + " next=" + targetPkg);
            pendingSetAtMs = SystemClock.elapsedRealtime();
            pendingPkg = targetPkg;
            handler.postDelayed(stabilize, 200L);
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null) return;
        int type = e.getEventType();
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && type != AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            return;
        }

        // Fallback for devices without lock screens where ACTION_USER_PRESENT may not fire
        if (!screenInteractive) {
            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && isScreenOnAndUnlocked()) {
                screenInteractive = true;
            } else {
                return;
            }
        } else if (!isScreenOnAndUnlocked()) {
            screenInteractive = false;
            onScreenOff();
            return;
        }

        CharSequence packageName = e.getPackageName();
        String eventPkg = packageName == null ? null : packageName.toString();
        String rootPkg = resolveCurrentRootPackage();
        String pkg = (eventPkg != null && !eventPkg.isEmpty()) ? eventPkg : rootPkg;
        if (pkg == null || pkg.isEmpty()) {
            if (type == AccessibilityEvent.TYPE_WINDOWS_CHANGED
                    && keepVisible
                    && activeApp != null
                    && activePkg != null
                    && !doomscrollPaused) {
                handler.removeCallbacks(keepVisibleRecheckRunnable);
                handler.postDelayed(keepVisibleRecheckRunnable, 250L);
                DebugLog.add("WINDOWS recheck_scheduled activePkg=" + activePkg + " delay=250ms");
                return;
            }
            DebugLog.add("IGNORE reason=empty_pkg type=" + AccessibilityEvent.eventTypeToString(type) + " root=" + rootPkg);
            return;
        }

        if (isTransient(pkg)) {
            DebugLog.add("IGNORE reason=transient package=" + pkg + " type=" + AccessibilityEvent.eventTypeToString(type) + " root=" + rootPkg);
            return;
        }

        OverlayManager overlays = OverlayManager.getInstance(this);
        long now = SystemClock.elapsedRealtime();
        if (type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            if (rootPkg == null || isTransient(rootPkg)) {
                DebugLog.add("IGNORE reason=windows_transient package=" + pkg + " root=" + rootPkg);
                return;
            }
            boolean activeBubbleOk = activePkg != null && rootPkg.equals(activePkg)
                    && !doomscrollPaused && overlays.isFloatingBubbleVisible();
            boolean activeDoomOk = doomscrollPaused && doomscrollPkg != null
                    && rootPkg.equals(doomscrollPkg) && overlays.isDoomscrollVisible();
            if (activeBubbleOk || activeDoomOk) {
                if (activeBubbleOk && activeApp != null && activeApp.getTier() == AppItem.Tier.GREYLIST) {
                    lastActivePkgEventMs = now;
                }
                DebugLog.add("IGNORE reason=active_ui package=" + rootPkg);
                return;
            }
            pkg = rootPkg;
        }

        lastWindowEventPkg = pkg;

        if (now < reopenGuardUntilMs && isBlockedPackage(pkg)) {
            DebugLog.add("IGNORE reason=reopen_guard package=" + pkg
                    + " type=" + AccessibilityEvent.eventTypeToString(type)
                    + " remMs=" + (reopenGuardUntilMs - now));
            return;
        }

        if (closingPkg != null) {
            if (now >= closingUntilMs) {
                closingPkg = null;
                closingUntilMs = 0L;
                closingReopenSeen = false;
                handler.removeCallbacks(closingRecheckRunnable);
            } else if (pkg.equals(closingPkg)) {
                if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                        && rootPkg != null && !pkg.equals(rootPkg) && !isTransient(rootPkg)) {
                    closingReopenSeen = true;
                }
                handler.removeCallbacks(closingRecheckRunnable);
                handler.postDelayed(closingRecheckRunnable, (closingUntilMs - now) + 60L);
                DebugLog.add("IGNORE reason=grace package=" + pkg + " type=" + AccessibilityEvent.eventTypeToString(type)
                        + " root=" + rootPkg + " reopenSeen=" + closingReopenSeen + " remMs=" + (closingUntilMs - now));
                return;
            }
        }

        DebugLog.add("EVENT type=" + AccessibilityEvent.eventTypeToString(type) + " package=" + pkg);

        if (activeApp != null && activePkg != null && !doomscrollPaused
                && activeApp.getTier() == AppItem.Tier.GREYLIST
                && pkg.equals(activePkg)) {
            lastActivePkgEventMs = now;
        }

        boolean activeUiMissing = (pkg.equals(activePkg) && !doomscrollPaused && !overlays.isFloatingBubbleVisible())
                || (doomscrollPaused && pkg.equals(doomscrollPkg) && !overlays.isDoomscrollVisible());
        boolean activeCooldownPending = pkg.equals(activePkg) && !doomscrollPaused
                && PrefsManager.getDoomscrollCooldownRemainingMs(pkg) > 0L;
        boolean sameAsActive = !activeUiMissing && !activeCooldownPending
                && (pkg.equals(activePkg) || pkg.equals(doomscrollPkg));
        if (sameAsActive) {
            if (pendingPkg != null && !pkg.equals(pendingPkg) && pkg.equals(rootPkg)) {
                DebugLog.add("PENDING cleared reason=active prev=" + pendingPkg + " active=" + pkg);
                pendingPkg = null;
                pendingSetAtMs = 0L;
                handler.removeCallbacks(stabilize);
            }
            DebugLog.add("IGNORE reason=active_session package=" + pkg + " pending=" + pendingPkg);
            return;
        }
        if (activeApp != null && activePkg != null && !doomscrollPaused
                && activeApp.getTier() == AppItem.Tier.GREYLIST
                && !pkg.equals(activePkg)
                && lastActivePkgEventMs > 0L
                && isLauncherOrHomeOrSystemUiOrTransient(pkg)) {
            long sinceActiveMs = now - lastActivePkgEventMs;
            if (sinceActiveMs >= 0L && sinceActiveMs <= STALE_ACTIVE_EXIT_MS) {
                DebugLog.add("ACTIVE keep pkg=" + activePkg + " ignored next=" + pkg + " after " + sinceActiveMs + "ms");
                return;
            }
        }
        if (!pkg.equals(pendingPkg) || type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (pendingPkg != null && !pkg.equals(pendingPkg)) {
                long sinceSetMs = now - pendingSetAtMs;
                if (sinceSetMs >= 0L && sinceSetMs <= STALE_REPLACE_MS
                        && !isTransient(pendingPkg)
                        && !AppTierManager.isProtectedSystemApp(this, pendingPkg)
                        && !isLauncherOrHomePackage(pendingPkg)
                        && isLauncherOrHomeOrSystemUiOrTransient(pkg)) {
                    DebugLog.add("PENDING keep prev=" + pendingPkg + " ignored next=" + pkg + " after " + sinceSetMs + "ms");
                    return;
                }
            }
            if (!pkg.equals(retriedRawPkg)) {
                retriedRawPkg = null;
            }
            DebugLog.add("PENDING " + (pendingPkg == null ? "set" : (pkg.equals(pendingPkg) ? "reset" : "replace"))
                    + " prev=" + pendingPkg + " next=" + pkg + " type=" + AccessibilityEvent.eventTypeToString(type));
            if (!pkg.equals(pendingPkg)) {
                pendingSetAtMs = now;
            }
            pendingPkg = pkg;
            handler.removeCallbacks(stabilize);
            handler.postDelayed(stabilize, 250L);
        } else {
            DebugLog.add("IGNORE reason=pending package=" + pkg + " type=" + AccessibilityEvent.eventTypeToString(type));
        }
    }

    private void refreshHomePackages() {
        try {
            PackageManager pm = getPackageManager();
            if (pm == null) return;
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            Set<String> resolved = new HashSet<>();
            for (ResolveInfo r : pm.queryIntentActivities(home, 0)) {
                if (r.activityInfo != null && r.activityInfo.packageName != null) {
                    resolved.add(r.activityInfo.packageName);
                }
            }
            if (!resolved.isEmpty()) {
                homePackages.clear();
                homePackages.addAll(resolved);
            }
        } catch (Exception ignored) { }
    }

    private boolean isLauncherOrHomePackage(String p) {
        if (p == null) return false;
        if (homePackages.contains(p)) return true;
        String lower = p.toLowerCase(Locale.ROOT);
        return lower.contains("launcher")
                || lower.endsWith(".home")
                || lower.contains(".home.")
                || lower.contains("trebuchet")
                || lower.contains("quickstep")
                || lower.contains("recents");
    }

    private boolean isLauncherOrHomeOrSystemUiOrTransient(String p) {
        return isTransient(p) || isLauncherOrHomePackage(p);
    }

    private void onClosingRecheck() {
        String target = closingPkg;
        boolean reopenSeen = closingReopenSeen;
        closingPkg = null;
        closingUntilMs = 0L;
        closingReopenSeen = false;
        DebugLog.add("RECHECK closing target=" + target + " reopenSeen=" + reopenSeen + " ready=" + ready + " interactive=" + screenInteractive);
        if (!ready || target == null) return;
        if (!screenInteractive || !isScreenOnAndUnlocked()) return;
        String rootPkg = resolveCurrentRootPackage();
        if (target.equals(rootPkg)) {
            DebugLog.add("RECHECK closing hit root=" + rootPkg);
            pendingPkg = target;
            onStableForeground();
        } else if (reopenSeen || rootPkg == null || isTransient(rootPkg)) {
            DebugLog.add("RECHECK closing defer root=" + rootPkg + " reopenSeen=" + reopenSeen);
            pendingSetAtMs = SystemClock.elapsedRealtime();
            pendingPkg = target;
            handler.removeCallbacks(stabilize);
            handler.postDelayed(stabilize, 250L);
        } else {
            DebugLog.add("RECHECK closing dropped target=" + target + " root=" + rootPkg + " reopenSeen=" + reopenSeen);
        }
    }

    private String resolveCurrentRootPackage() {
        // Preserves legacy behavior: always returned null on this device before
        // canRetrieveWindowContent was enabled (root=null in debug logs).
        return null;
    }

    private static final class WindowProbeResult {
        final boolean failed;
        final boolean foundVisible;
        final boolean foundFocused;
        final String list;

        WindowProbeResult(boolean failed, boolean foundVisible, boolean foundFocused, String list) {
            this.failed = failed;
            this.foundVisible = foundVisible;
            this.foundFocused = foundFocused;
            this.list = list;
        }
    }

    private WindowProbeResult probeActiveAppWindows(String targetPkg) {
        StringBuilder winList = new StringBuilder();
        boolean foundVisible = false;
        boolean foundFocused = false;
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows == null) {
                return new WindowProbeResult(true, false, false, "null");
            }
            winList.append('[');
            int logged = 0;
            for (AccessibilityWindowInfo w : windows) {
                if (w == null) continue;
                String wPkg = "null";
                int wType = -1;
                int wLayer = -1;
                boolean wActive = false;
                boolean wFocused = false;
                String wPip = "na";
                try {
                    AccessibilityNodeInfo root = null;
                    try {
                        root = w.getRoot();
                        if (root != null && root.getPackageName() != null) {
                            wPkg = root.getPackageName().toString();
                        }
                    } catch (Throwable ignored) {
                    } finally {
                        if (root != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                            try {
                                root.recycle();
                            } catch (Throwable ignored) { }
                        }
                    }
                    wType = w.getType();
                    wLayer = w.getLayer();
                    wActive = w.isActive();
                    wFocused = w.isFocused();
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        wPip = String.valueOf(w.isInPictureInPictureMode());
                    }
                } finally {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        try {
                            w.recycle();
                        } catch (Throwable ignored) { }
                    }
                }
                if (logged < 8) {
                    if (logged > 0) winList.append(',');
                    winList.append(wPkg)
                            .append(':').append(wType)
                            .append(':').append(wLayer)
                            .append(':').append(wActive)
                            .append(':').append(wFocused)
                            .append(':').append(wPip);
                    logged++;
                }
                if (wType == AccessibilityWindowInfo.TYPE_APPLICATION
                        && targetPkg != null
                        && targetPkg.equals(wPkg)) {
                    foundVisible = true;
                    if (wActive || wFocused) {
                        foundFocused = true;
                    }
                }
            }
            winList.append(']');
            return new WindowProbeResult(false, foundVisible, foundFocused, winList.toString());
        } catch (Throwable t) {
            return new WindowProbeResult(true, false, false, "err:" + t.getClass().getSimpleName());
        }
    }

    private void onKeepVisibleRecheck() {
        if (!ready || !keepVisible || activeApp == null || activePkg == null || doomscrollPaused) return;
        if (!screenInteractive || !isScreenOnAndUnlocked()) {
            screenInteractive = false;
            onScreenOff();
            return;
        }
        WindowProbeResult probe = probeActiveAppWindows(activePkg);
        if (probe.failed) {
            DebugLog.add("WINDOWS recheck decision=PAUSE activePkg=" + activePkg + " list=" + probe.list);
            pauseActiveGreylistSession(true);
        } else if (probe.foundFocused) {
            keepVisible = false;
            bubbleKeptVisibleLogged = false;
            DebugLog.add("WINDOWS recheck decision=KEEP_FOCUSED activePkg=" + activePkg + " list=" + probe.list);
            OverlayManager overlays = OverlayManager.getInstance(this);
            if (!overlays.isFloatingBubbleVisible()) {
                showBubbleTracked(overlays, activeApp, "keep_focused");
            }
        } else if (probe.foundVisible) {
            DebugLog.add("WINDOWS recheck decision=KEEP_VISIBLE activePkg=" + activePkg + " list=" + probe.list);
        } else {
            DebugLog.add("WINDOWS recheck decision=PAUSE activePkg=" + activePkg + " list=" + probe.list);
            pauseActiveGreylistSession(true);
        }
    }

    private void showBubbleTracked(OverlayManager overlays, AppItem item, String reason) {
        lastBubbleState = "shown:" + reason;
        overlays.showFloatingTimerBubble(item, reason);
    }

    private void hideBubbleTracked(OverlayManager overlays, String reason) {
        lastBubbleState = "hidden:" + reason;
        overlays.hideFloatingBubble(reason);
    }

    private void onSessionWatchdog() {
        if (!ready || activeApp == null || activePkg == null || doomscrollPaused) return;
        if (!LockdownManager.isLockdownActive(this)) return;
        if (!screenInteractive || !isScreenOnAndUnlocked()) {
            screenInteractive = false;
            onScreenOff();
            return;
        }

        final String pkg = activePkg;
        long now = SystemClock.elapsedRealtime();
        OverlayManager overlays = OverlayManager.getInstance(this);
        boolean bubbleAttached = overlays.isFloatingBubbleVisible();
        WindowProbeResult probe = probeActiveAppWindows(pkg);
        boolean listed = probe.failed || probe.foundVisible;

        if (listed) {
            watchdogMisses = 0;
            lastWindowSeenAtMs = now;
        } else {
            watchdogMisses++;
        }

        boolean shouldLog = !watchdogHasRun
                || (now - sessionStartTime) < WATCHDOG_VERBOSE_MS
                || listed != watchdogLastListed
                || watchdogMisses > 0
                || !bubbleAttached;
        watchdogHasRun = true;
        watchdogLastListed = listed;

        if (shouldLog) {
            DebugLog.add("WATCHDOG pkg=" + pkg
                    + " listed=" + listed
                    + " misses=" + watchdogMisses
                    + " bubbleAttached=" + bubbleAttached
                    + " keepVisible=" + keepVisible
                    + " list=" + probe.list);
        }

        if (!bubbleAttached) {
            DebugLog.add("WATCHDOG bubble_missing pkg=" + pkg + " state=" + lastBubbleState);
        }

        if (watchdogMisses >= 2) {
            long chargedUntil = Math.min(now, lastWindowSeenAtMs + WATCHDOG_INTERVAL_MS);
            AppItem pausedApp = activeApp;
            watchdogPauseUntilMs = chargedUntil;
            pauseActiveGreylistSession(true);
            int usedSec = pausedApp != null ? pausedApp.getUsedSeconds() : PrefsManager.getGreylistUsedSeconds(pkg);
            DebugLog.add("WATCHDOG pause pkg=" + pkg + " chargedUntil=" + chargedUntil + " usedSec=" + usedSec);
            return;
        }

        handler.removeCallbacks(sessionWatchdogRunnable);
        handler.postDelayed(sessionWatchdogRunnable, WATCHDOG_INTERVAL_MS);
    }

    private void cancelYesExitCheck() {
        handler.removeCallbacks(yesExitCheckRunnable);
        yesExitCheckPkg = null;
        yesExitCheckItem = null;
    }

    private void cancelStartCheckRetry() {
        handler.removeCallbacks(startCheckRetryRunnable);
        startCheckRetryPkg = null;
    }

    private void onStartCheckRetry() {
        final String pkg = startCheckRetryPkg;
        cancelStartCheckRetry();
        if (!ready || pkg == null) return;
        if (!LockdownManager.isLockdownActive(this)) return;
        if (!screenInteractive || !isScreenOnAndUnlocked()) {
            screenInteractive = false;
            onScreenOff();
            return;
        }
        if ((activeApp != null && !pkg.equals(activePkg))
                || (doomscrollPaused && !pkg.equals(doomscrollPkg))) {
            return;
        }
        final String prevPendingPkg = pendingPkg;
        final long prevPendingSetAtMs = pendingSetAtMs;
        startCheckRetryActivePkg = pkg;
        pendingPkg = pkg;
        pendingSetAtMs = SystemClock.elapsedRealtime();
        try {
            onStableForeground();
        } finally {
            startCheckRetryActivePkg = null;
            if (pendingPkg == null && prevPendingPkg != null) {
                pendingPkg = prevPendingPkg;
                pendingSetAtMs = prevPendingSetAtMs;
            }
        }
    }

    private void markKeepVisible(String logContext) {
        keepVisible = true;
        DebugLog.add("WINDOWS decision=KEEP_VISIBLE " + logContext);
    }

    private void onYesExitCheck() {
        final String pkg = yesExitCheckPkg;
        final AppItem capturedItem = yesExitCheckItem;
        yesExitCheckPkg = null;
        yesExitCheckItem = null;
        if (!ready || pkg == null) return;
        if (!LockdownManager.isLockdownActive(this)) return;
        if (!screenInteractive || !isScreenOnAndUnlocked()) {
            screenInteractive = false;
            onScreenOff();
            return;
        }
        if (activeApp != null || doomscrollPaused) return;
        AppItem item = AppTierManager.getApp(pkg);
        if (item == null) item = capturedItem;
        if (item == null || item.getTier() != AppItem.Tier.GREYLIST) return;
        WindowProbeResult probe = probeActiveAppWindows(pkg);
        if (probe.failed || !probe.foundVisible) {
            DebugLog.add("YES_EXIT_CHECK result=closed pkg=" + pkg + " list=" + probe.list);
            return;
        }
        DebugLog.add("YES_EXIT_CHECK result=still_visible pkg=" + pkg + " list=" + probe.list);
        startGreylistSession(pkg, item);
        if (activeApp != null && pkg.equals(activePkg)) {
            markKeepVisible("activePkg=" + activePkg + " newPkg=yes_exit_check list=" + probe.list);
            DebugLog.add("BUBBLE state=kept_visible reason=yes_exit_check");
            lastBubbleState = "kept_visible:yes_exit_check";
            bubbleKeptVisibleLogged = true;
        }
    }

    private boolean isTransient(String p) {
        if (p == null) return true;
        if (p.equals(getPackageName()) || "android".equals(p)) return true;
        String lower = p.toLowerCase(Locale.ROOT);
        return lower.contains("systemui")
                || lower.contains("inputmethod")
                || lower.contains("gboard")
                || lower.contains("honeyboard")
                || lower.contains("swiftkey")
                || lower.contains("permissioncontroller")
                || lower.contains("packageinstaller")
                || lower.contains("screenshot")
                || lower.contains("oplus.exserviceui")
                || lower.contains("coloros.floatassistant")
                || lower.contains("miui.freeform");
    }

    private void onStableForeground() {
        if (!ready) {
            DebugLog.add("IGNORE reason=not_ready pending=" + pendingPkg);
            return;
        }
        if (!screenInteractive || !isScreenOnAndUnlocked()) {
            screenInteractive = false;
            onScreenOff();
            return;
        }

        String rawPkg = pendingPkg;
        pendingPkg = null;
        pendingSetAtMs = 0L;
        if (rawPkg == null) {
            DebugLog.add("IGNORE reason=null_pending");
            return;
        }

        // Always confirm against the actual foreground window so minimize/launch animations don't misfire
        String rootPkg = resolveCurrentRootPackage();
        boolean launchTransition = rootPkg != null && !isTransient(rootPkg) && !rawPkg.equals(rootPkg);
        final String pkg = launchTransition ? rootPkg : rawPkg;
        DebugLog.add("CHECK start raw=" + rawPkg + " root=" + rootPkg + " pkg=" + pkg + " transition=" + launchTransition + " closing=" + closingPkg);

        long now = SystemClock.elapsedRealtime();
        if (closingPkg != null) {
            if (now >= closingUntilMs) {
                closingPkg = null;
                closingUntilMs = 0L;
                closingReopenSeen = false;
                handler.removeCallbacks(closingRecheckRunnable);
            } else if (pkg.equals(closingPkg)) {
                handler.removeCallbacks(closingRecheckRunnable);
                handler.postDelayed(closingRecheckRunnable, (closingUntilMs - now) + 60L);
                DebugLog.add("IGNORE reason=grace_stable package=" + pkg + " raw=" + rawPkg + " remMs=" + (closingUntilMs - now));
                return;
            }
        }

        boolean scheduleRawRetry = launchTransition
                && !rawPkg.equals(closingPkg)
                && !rawPkg.equals(retriedRawPkg)
                && AppTierManager.getApp(rawPkg) != null;
        retriedRawPkg = null;

        final String prevStablePkg = stablePkg;
        stablePkg = pkg;
        OverlayManager overlays = OverlayManager.getInstance(this);

        try {
            // If the doomscroll/cooldown prompt belongs to this exact app, keep it visible and paused
            if (doomscrollPaused && pkg.equals(doomscrollPkg)) {
                AppItem item = AppTierManager.getApp(pkg);
                if (item != null) {
                    int used = PrefsManager.getGreylistUsedSeconds(pkg);
                    item.setUsedSeconds(Math.min(item.getQuotaSeconds(), used));
                    if (used >= item.getQuotaSeconds()) {
                        clearDoomscrollPause("quota_exhausted");
                        pauseActiveGreylistSession(true);
                    } else {
                        activeApp = item;
                        activePkg = pkg;
                        sessionBaseUsedMs = Math.min(item.getQuotaSeconds() * 1000L, used * 1000L);
                        activeDay = PrefsManager.getCurrentDayKey();
                        if (!overlays.isDoomscrollVisible()) {
                            long cooldownMs = PrefsManager.getDoomscrollCooldownRemainingMs(pkg);
                            int cooldownSec = cooldownMs > 0L ? (int) ((cooldownMs + 999L) / 1000L) : 0;
                            triggerDoomscrollOverlay(pkg, item, cooldownSec > 0, cooldownSec);
                        }
                        return;
                    }
                } else {
                    return;
                }
            }

            WindowProbeResult cachedProbe = null;
            AppItem cachedNextItem = null;
            boolean cachedNextIsGreylist = false;
            String cachedProbePkg = null;
            if (doomscrollPaused && !pkg.equals(doomscrollPkg)) {
                String targetPkg = doomscrollPkg != null ? doomscrollPkg : activePkg;
                if (targetPkg != null) {
                    cachedProbePkg = targetPkg;
                    cachedProbe = probeActiveAppWindows(targetPkg);
                    cachedNextItem = AppTierManager.getApp(pkg);
                    cachedNextIsGreylist = cachedNextItem != null && cachedNextItem.getTier() == AppItem.Tier.GREYLIST;
                    boolean pendingFocused = !cachedProbe.failed && cachedProbe.foundFocused;
                    boolean pendingVisible = !cachedProbe.failed && cachedProbe.foundVisible && !cachedNextIsGreylist;
                    if (pendingFocused || pendingVisible) {
                        String reason = pendingFocused ? "keep_focused" : "keep_visible";
                        long cooldownMs = PrefsManager.getDoomscrollCooldownRemainingMs(targetPkg);
                        int cooldownSec = cooldownMs > 0L ? (int) ((cooldownMs + 999L) / 1000L) : 0;
                        stablePkg = targetPkg;
                        DebugLog.add("DOOMSCROLL keep_pending reason=" + reason + " cooldownRemaining=" + cooldownSec);
                        if (!overlays.isDoomscrollVisible()) {
                            AppItem doomItem = (activeApp != null && targetPkg.equals(activePkg))
                                    ? activeApp
                                    : AppTierManager.getApp(targetPkg);
                            if (doomItem != null) {
                                int used = PrefsManager.getGreylistUsedSeconds(targetPkg);
                                doomItem.setUsedSeconds(Math.min(doomItem.getQuotaSeconds(), used));
                                triggerDoomscrollOverlay(targetPkg, doomItem, cooldownSec > 0, cooldownSec);
                            }
                        }
                        return;
                    }
                }
                clearDoomscrollPause("window_gone");
            }

            if (activeApp != null && !pkg.equals(activePkg)) {
                boolean reuseProbe = cachedProbe != null && cachedProbePkg != null && cachedProbePkg.equals(activePkg);
                WindowProbeResult probe = reuseProbe ? cachedProbe : probeActiveAppWindows(activePkg);
                if (!probe.failed && probe.foundFocused) {
                    keepVisible = false;
                    bubbleKeptVisibleLogged = false;
                    handler.removeCallbacks(keepVisibleRecheckRunnable);
                    stablePkg = activePkg;
                    DebugLog.add("WINDOWS decision=KEEP_FOCUSED activePkg=" + activePkg + " newPkg=" + pkg + " list=" + probe.list);
                    if (!overlays.isFloatingBubbleVisible()) {
                        showBubbleTracked(overlays, activeApp, "keep_focused");
                    }
                    return;
                }
                AppItem nextItem = reuseProbe ? cachedNextItem : AppTierManager.getApp(pkg);
                boolean nextIsGreylist = reuseProbe
                        ? cachedNextIsGreylist
                        : (nextItem != null && nextItem.getTier() == AppItem.Tier.GREYLIST);
                if (!probe.failed && probe.foundVisible && !nextIsGreylist) {
                    markKeepVisible("activePkg=" + activePkg + " newPkg=" + pkg + " list=" + probe.list);
                } else {
                    keepVisible = false;
                    bubbleKeptVisibleLogged = false;
                    handler.removeCallbacks(keepVisibleRecheckRunnable);
                    DebugLog.add("WINDOWS decision=PAUSE activePkg=" + activePkg + " newPkg=" + pkg + " list=" + probe.list);
                    pauseActiveGreylistSession(true);
                }
            }

            PrefsManager.syncClockAndGetTrustedNow(this);
            boolean locked = LockdownManager.isLockdownActive(this);
            if (!locked || AppTierManager.isProtectedSystemApp(this, pkg)) {
                DebugLog.add("CHECK package=" + pkg + " tier="
                        + (AppTierManager.isProtectedSystemApp(this, pkg) ? "PROTECTED" : "none")
                        + " lockdown=" + (locked ? "yes" : "no") + " overlay=none");
                if (!locked) {
                    overlays.forceHideBlockOverlay("lockdown_ended");
                } else {
                    overlays.hideBlockOverlay();
                }
                overlays.hideDoomscrollOverlay();
                if (locked && keepVisible) {
                    if (overlays.isFloatingBubbleVisible() && !bubbleKeptVisibleLogged) {
                        DebugLog.add("BUBBLE state=kept_visible reason=protected");
                        lastBubbleState = "kept_visible:protected";
                        bubbleKeptVisibleLogged = true;
                    }
                } else {
                    bubbleKeptVisibleLogged = false;
                    hideBubbleTracked(overlays, locked ? "protected" : "lockdown_ended");
                }
                return;
            }

            AppItem item = AppTierManager.getApp(pkg);
            if (item == null) {
                DebugLog.add("CHECK package=" + pkg + " tier=null saved=" + AppTierManager.isSavedLoaded() + " init=" + AppTierManager.isInitialized() + " lockdown=yes overlay=none");
                overlays.hideBlockOverlay();
                overlays.hideDoomscrollOverlay();
                if (keepVisible) {
                    if (overlays.isFloatingBubbleVisible() && !bubbleKeptVisibleLogged) {
                        DebugLog.add("BUBBLE state=kept_visible reason=untracked");
                        lastBubbleState = "kept_visible:untracked";
                        bubbleKeptVisibleLogged = true;
                    }
                } else {
                    bubbleKeptVisibleLogged = false;
                    hideBubbleTracked(overlays, "untracked");
                }
                return;
            }

            DebugLog.add("CHECK package=" + pkg + " tier=" + item.getTier().name() + " saved=" + AppTierManager.isSavedLoaded() + " init=" + AppTierManager.isInitialized() + " lockdown=yes");
            if (item.getTier() == AppItem.Tier.BLACKLIST) {
                if (!overlays.isBlockOverlayAttached() && SystemClock.elapsedRealtime() < reopenGuardUntilMs) {
                    DebugLog.add("IGNORE reason=reopen_guard_stable package=" + pkg);
                    return;
                }
                bubbleKeptVisibleLogged = false;
                hideBubbleTracked(overlays, "blacklist");
                overlays.hideDoomscrollOverlay();
                overlays.showBlacklistOverlay(pkg, item.getName(), PrefsManager.getBlacklistWarning(),
                        () -> homeAfterOverlay("blacklist", pkg), this::onBlockOverlayDismissed);
                return;
            }

            if (item.getTier() == AppItem.Tier.GREYLIST) {
                overlays.hideBlockOverlay();
                int used = PrefsManager.getGreylistUsedSeconds(pkg);
                item.setUsedSeconds(Math.min(item.getQuotaSeconds(), used));
                if (used >= item.getQuotaSeconds()) {
                    if (!overlays.isBlockOverlayAttached() && SystemClock.elapsedRealtime() < reopenGuardUntilMs) {
                        DebugLog.add("IGNORE reason=reopen_guard_stable package=" + pkg);
                        return;
                    }
                    DebugLog.add("QUOTA already exhausted package=" + pkg + " tier=GREYLIST lockdown=yes");
                    bubbleKeptVisibleLogged = false;
                    hideBubbleTracked(overlays, "greylist_expired");
                    overlays.hideDoomscrollOverlay();
                    overlays.showGreylistExpiredOverlay(pkg, item.getName(), PrefsManager.getGreylistWarning(),
                            () -> homeAfterOverlay("quota", pkg), this::onBlockOverlayDismissed);
                    return;
                }

                boolean isStartRetry = pkg.equals(startCheckRetryActivePkg);
                WindowProbeResult startProbe = probeActiveAppWindows(pkg);
                if (!startProbe.failed && !startProbe.foundVisible) {
                    stablePkg = prevStablePkg;
                    if (isStartRetry) {
                        DebugLog.add("START_CHECK result=rejected pkg=" + pkg + " list=" + startProbe.list);
                    } else if (!pkg.equals(startCheckRetryPkg)) {
                        startCheckRetryPkg = pkg;
                        handler.removeCallbacks(startCheckRetryRunnable);
                        handler.postDelayed(startCheckRetryRunnable, START_CHECK_RETRY_DELAY_MS);
                    }
                    return;
                }
                if (pkg.equals(startCheckRetryPkg)) {
                    cancelStartCheckRetry();
                }
                DebugLog.add("START_CHECK result=accepted pkg=" + pkg + " list=" + startProbe.list);

                // 15-second cooldown check after user tapped "Yes": immediately re-show cooldown overlay
                long cooldownMs = PrefsManager.getDoomscrollCooldownRemainingMs(pkg);
                if (cooldownMs > 0L) {
                    long nowMs = SystemClock.elapsedRealtime();
                    if (activeApp != null && pkg.equals(activePkg) && !doomscrollPaused) {
                        long elapsedMs = Math.max(0L, nowMs - sessionStartTime);
                        long quotaTotalMs = activeApp.getQuotaSeconds() * 1000L;
                        long totalUsedMs = Math.min(quotaTotalMs, sessionBaseUsedMs + elapsedMs);
                        used = (int) Math.min(item.getQuotaSeconds(), totalUsedMs / 1000L);
                        activeApp.setUsedSeconds(used);
                        item.setUsedSeconds(used);
                        PrefsManager.saveGreylistUsedSeconds(pkg, used);
                        DebugLog.add("USED commit pkg=" + pkg + " usedSec=" + used + " reason=cooldown_reentry");
                    }
                    if (used >= item.getQuotaSeconds()) {
                        pauseActiveGreylistSession(true);
                        if (!overlays.isBlockOverlayAttached() && nowMs < reopenGuardUntilMs) {
                            DebugLog.add("IGNORE reason=reopen_guard_stable package=" + pkg);
                            return;
                        }
                        DebugLog.add("QUOTA already exhausted package=" + pkg + " tier=GREYLIST lockdown=yes");
                        bubbleKeptVisibleLogged = false;
                        hideBubbleTracked(overlays, "greylist_expired");
                        overlays.hideDoomscrollOverlay();
                        overlays.showGreylistExpiredOverlay(pkg, item.getName(), PrefsManager.getGreylistWarning(),
                                () -> homeAfterOverlay("quota", pkg), this::onBlockOverlayDismissed);
                        return;
                    }
                    int cooldownSec = (int) ((cooldownMs + 999L) / 1000L);
                    DebugLog.add("DOOMSCROLL cooldown active (" + cooldownSec + "s) package=" + pkg);
                    activeApp = item;
                    activePkg = pkg;
                    sessionBaseUsedMs = used * 1000L;
                    sessionStartTime = nowMs;
                    activeDay = PrefsManager.getCurrentDayKey();
                    triggerDoomscrollOverlay(pkg, item, true, cooldownSec);
                    return;
                }

                if (pkg.equals(activePkg) && activeApp != null && !doomscrollPaused) {
                    keepVisible = false;
                    bubbleKeptVisibleLogged = false;
                    handler.removeCallbacks(keepVisibleRecheckRunnable);
                    if (!overlays.isFloatingBubbleVisible()) {
                        showBubbleTracked(overlays, item, "return_active");
                    }
                    return;
                }

                startGreylistSession(pkg, item);
                return;
            }

            overlays.hideBlockOverlay();
            overlays.hideDoomscrollOverlay();
            if (keepVisible) {
                if (overlays.isFloatingBubbleVisible() && !bubbleKeptVisibleLogged) {
                    DebugLog.add("BUBBLE state=kept_visible reason=whitelist");
                    lastBubbleState = "kept_visible:whitelist";
                    bubbleKeptVisibleLogged = true;
                }
            } else {
                bubbleKeptVisibleLogged = false;
                hideBubbleTracked(overlays, "whitelist");
            }
        } finally {
            if (scheduleRawRetry && pendingPkg == null && !rawPkg.equals(closingPkg)) {
                DebugLog.add("RECHECK rawRetry package=" + rawPkg + " delay=250ms");
                retriedRawPkg = rawPkg;
                pendingSetAtMs = SystemClock.elapsedRealtime();
                pendingPkg = rawPkg;
                handler.removeCallbacks(stabilize);
                handler.postDelayed(stabilize, 250L);
            } else if (launchTransition) {
                DebugLog.add("RECHECK rawRetry_skipped raw=" + rawPkg + " retried=" + retriedRawPkg + " pending=" + pendingPkg + " closing=" + closingPkg);
            }
        }
    }

    private void startGreylistSession(String pkg, AppItem item) {
        stopAllCallbacks();

        int used = PrefsManager.getGreylistUsedSeconds(pkg);
        int quotaSeconds = item.getQuotaSeconds();
        item.setUsedSeconds(Math.min(quotaSeconds, used));

        long quotaTotalMs = quotaSeconds * 1000L;
        sessionBaseUsedMs = Math.min(quotaTotalMs, used * 1000L);
        long remainingQuotaMs = Math.max(0L, quotaTotalMs - sessionBaseUsedMs);

        if (remainingQuotaMs <= 0L) {
            OverlayManager overlays = OverlayManager.getInstance(this);
            if (!overlays.isBlockOverlayAttached() && SystemClock.elapsedRealtime() < reopenGuardUntilMs) {
                DebugLog.add("IGNORE reason=reopen_guard_quota package=" + pkg);
                return;
            }
            bubbleKeptVisibleLogged = false;
            hideBubbleTracked(overlays, "greylist_expired");
            overlays.hideDoomscrollOverlay();
            overlays.showGreylistExpiredOverlay(pkg, item.getName(), PrefsManager.getGreylistWarning(),
                    () -> homeAfterOverlay("quota", pkg), this::onBlockOverlayDismissed);
            return;
        }

        long now = SystemClock.elapsedRealtime();
        activeApp = item;
        activePkg = pkg;
        activeDay = PrefsManager.getCurrentDayKey();
        sessionStartTime = now;
        lastWindowSeenAtMs = now;
        watchdogMisses = 0;
        watchdogHasRun = false;
        watchdogLastListed = true;
        lastActivePkgEventMs = now;
        doomscrollPaused = false;
        doomscrollPkg = null;
        keepVisible = false;
        bubbleKeptVisibleLogged = false;

        persistSessionStart(pkg, activeDay, now);

        long nextCheckMs = Math.max(1_000L, getOrScheduleCheckDelayMs(pkg, quotaSeconds));
        handler.postDelayed(quotaExpiryRunnable, remainingQuotaMs);
        handler.postDelayed(doomscrollCheckRunnable, nextCheckMs);
        handler.postDelayed(checkpointRunnable, CHECKPOINT_INTERVAL_MS);

        if (screenInteractive && isScreenOnAndUnlocked()) {
            showBubbleTracked(OverlayManager.getInstance(this), item, "start");
            handler.postDelayed(bubbleTickRunnable, 1000L);
            handler.removeCallbacks(sessionWatchdogRunnable);
            handler.postDelayed(sessionWatchdogRunnable, WATCHDOG_INTERVAL_MS);
        }
    }

    private void onQuotaExpired() {
        if (activeApp == null || activePkg == null) return;
        final String pkg = activePkg;
        String name = activeApp.getName();
        int quotaSeconds = activeApp.getQuotaSeconds();

        stopAllCallbacks();
        clearPersistedSession();
        activeApp.setUsedSeconds(quotaSeconds);
        PrefsManager.saveGreylistUsedSeconds(pkg, quotaSeconds);
        nextCheckRemainingMsMap.remove(pkg);

        DebugLog.add("QUOTA expired package=" + pkg + " tier=GREYLIST lockdown="
                + (LockdownManager.isLockdownActive(this) ? "yes" : "no"));

        activeApp = null;
        activePkg = null;
        activeDay = null;
        doomscrollPaused = false;
        doomscrollPkg = null;
        keepVisible = false;
        bubbleKeptVisibleLogged = false;

        OverlayManager overlays = OverlayManager.getInstance(this);
        hideBubbleTracked(overlays, "quota_expired");
        overlays.hideDoomscrollOverlay();
        overlays.showGreylistExpiredOverlay(pkg, name, PrefsManager.getGreylistWarning(),
                () -> homeAfterOverlay("quota", pkg), this::onBlockOverlayDismissed);
    }

    private void triggerDoomscrollOverlay(final String pkg, AppItem item, boolean fromCooldown, int cooldownSec) {
        stopAllCallbacks();
        clearPersistedSession();
        doomscrollPaused = true;
        doomscrollPkg = pkg;
        keepVisible = false;
        bubbleKeptVisibleLogged = false;

        int maxNo = getMaxNoSkips(item.getQuotaSeconds());
        int usedNo = PrefsManager.getGreylistNoUsed(pkg);
        int remainingNo = Math.max(0, maxNo - usedNo);
        int remainSec = Math.max(0, item.getQuotaSeconds() - item.getUsedSeconds());

        OverlayManager overlays = OverlayManager.getInstance(this);
        hideBubbleTracked(overlays, "doomscroll");
        overlays.showDoomscrollOverlay(
                item.getName(),
                remainSec,
                remainingNo,
                fromCooldown ? cooldownSec : 0,
                PrefsManager.getDoomscrollQuestion(),
                () -> onDoomscrollYes(pkg),
                () -> onDoomscrollNo(pkg)
        );
    }

    private void onDoomscrollYes(String pkg) {
        stopAllCallbacks();
        clearPersistedSession();
        PrefsManager.setDoomscrollCooldownUntil(pkg, SystemClock.elapsedRealtime() + DOOMSCROLL_YES_COOLDOWN_MS);
        nextCheckRemainingMsMap.remove(pkg);
        doomscrollPaused = false;
        doomscrollPkg = null;
        keepVisible = false;
        bubbleKeptVisibleLogged = false;

        AppItem yesItem = (activeApp != null && pkg.equals(activePkg)) ? activeApp : AppTierManager.getApp(pkg);
        if (activeApp != null && pkg.equals(activePkg)) {
            PrefsManager.saveGreylistUsedSeconds(pkg, activeApp.getUsedSeconds());
        }
        activeApp = null;
        activePkg = null;
        activeDay = null;
        pendingPkg = null;
        pendingSetAtMs = 0L;
        stablePkg = null;

        OverlayManager overlays = OverlayManager.getInstance(this);
        overlays.hideDoomscrollOverlay();
        hideBubbleTracked(overlays, "doomscroll_yes");
        DebugLog.add("DOOMSCROLL YES -> closed " + pkg + " with 15s cooldown");
        homeAfterOverlay("doomscroll_yes", pkg);
        if (yesItem != null && yesItem.getTier() == AppItem.Tier.GREYLIST) {
            yesExitCheckPkg = pkg;
            yesExitCheckItem = yesItem;
            handler.removeCallbacks(yesExitCheckRunnable);
            handler.postDelayed(yesExitCheckRunnable, YES_EXIT_CHECK_DELAY_MS);
        }
    }

    private void onDoomscrollNo(String pkg) {
        if (PrefsManager.getDoomscrollCooldownRemainingMs(pkg) > 0L) {
            return;
        }

        AppItem item = (activeApp != null && pkg.equals(activePkg)) ? activeApp : AppTierManager.getApp(pkg);
        if (item == null) {
            clearDoomscrollPause("doomscroll_no_null_item");
            if (activeApp != null) {
                pauseActiveGreylistSession(true);
            }
            return;
        }

        int maxNo = getMaxNoSkips(item.getQuotaSeconds());
        int usedNo = PrefsManager.getGreylistNoUsed(pkg);
        if (usedNo >= maxNo) {
            return;
        }

        int newUsedNo = PrefsManager.incrementGreylistNoUsed(pkg);
        scheduleNextCheckMs(pkg, item.getQuotaSeconds());
        doomscrollPaused = false;
        doomscrollPkg = null;

        OverlayManager.getInstance(this).hideDoomscrollOverlay();
        startGreylistSession(pkg, item);
        DebugLog.add("DOOMSCROLL NO (" + newUsedNo + "/" + maxNo + ") -> resumed timer package=" + pkg);
    }

    private void clearDoomscrollPause() {
        clearDoomscrollPause("unknown");
    }

    private void clearDoomscrollPause(String reason) {
        if (activeApp != null) {
            DebugLog.add("DOOMSCROLL cleared_with_active_session pkg=" + activePkg + " reason=" + reason);
        }
        doomscrollPaused = false;
        doomscrollPkg = null;
        OverlayManager.getInstance(this).hideDoomscrollOverlay();
    }

    private int getMaxNoSkips(int quotaSeconds) {
        if (quotaSeconds < 300) return 3;
        if (quotaSeconds <= 600) return 4;
        if (quotaSeconds <= 1800) return 5;
        return Math.min(10, 5 + (quotaSeconds - 1800) / 900);
    }

    private long getOrScheduleCheckDelayMs(String pkg, int quotaSeconds) {
        Long existing = nextCheckRemainingMsMap.get(pkg);
        if (existing != null && existing > 0L) {
            return existing;
        }
        return scheduleNextCheckMs(pkg, quotaSeconds);
    }

    private long scheduleNextCheckMs(String pkg, int quotaSeconds) {
        int baseSec;
        if (quotaSeconds < 300) {
            baseSec = 60;
        } else if (quotaSeconds <= 600) {
            baseSec = 120;
        } else {
            baseSec = 180 + random.nextInt(241);
        }
        int jitter = random.nextInt(21) - 10;
        int totalSec = Math.max(15, baseSec + jitter);
        long totalMs = totalSec * 1000L;
        nextCheckRemainingMsMap.put(pkg, totalMs);
        DebugLog.add("DOOMSCROLL scheduled package=" + pkg + " interval=" + totalSec
                + "s (base=" + baseSec + "s, jitter=" + (jitter >= 0 ? "+" : "") + jitter + "s)");
        return totalMs;
    }

    private void homeAfterOverlay(String reason, String pkg) {
        long now = SystemClock.elapsedRealtime();
        if (pkg != null && pkg.equals(closingPkg) && now < closingUntilMs) {
            DebugLog.add("HOME skipped reason=grace package=" + pkg + " remMs=" + (closingUntilMs - now));
            return;
        }
        if (pendingPkg != null) {
            DebugLog.add("PENDING reset reason=home prev=" + pendingPkg + " closing=" + pkg);
        }
        pendingPkg = null;
        pendingSetAtMs = 0L;
        retriedRawPkg = null;
        handler.removeCallbacks(stabilize);
        handler.removeCallbacks(closingRecheckRunnable);
        closingPkg = pkg;
        closingUntilMs = now + HOME_EXIT_GRACE_MS;
        closingReopenSeen = false;
        boolean ok = performGlobalAction(GLOBAL_ACTION_HOME);
        if (!ok) {
            try {
                Intent home = new Intent(Intent.ACTION_MAIN);
                home.addCategory(Intent.CATEGORY_HOME);
                home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(home);
                ok = true;
            } catch (Exception ignored) { }
        }
        DebugLog.add("HOME after overlay reason=" + reason + " package=" + pkg + " result=" + (ok ? "yes" : "no"));
    }

    private void pauseActiveGreylistSession(boolean hideBubble) {
        long chargeUntilOverrideMs = watchdogPauseUntilMs;
        watchdogPauseUntilMs = -1L;
        stopAllCallbacks();
        keepVisible = false;
        bubbleKeptVisibleLogged = false;

        if (activeApp != null && activePkg != null) {
            if (!doomscrollPaused) {
                long now = SystemClock.elapsedRealtime();
                long chargeEndMs = (chargeUntilOverrideMs >= 0L)
                        ? Math.min(now, chargeUntilOverrideMs)
                        : now;
                long elapsedMs = Math.max(0L, chargeEndMs - sessionStartTime);
                long quotaTotalMs = activeApp.getQuotaSeconds() * 1000L;
                long totalUsedMs = Math.min(quotaTotalMs, sessionBaseUsedMs + elapsedMs);
                int used = (int) Math.min(activeApp.getQuotaSeconds(), totalUsedMs / 1000L);
                activeApp.setUsedSeconds(used);

                Long prevCheckMs = nextCheckRemainingMsMap.get(activePkg);
                if (prevCheckMs != null) {
                    nextCheckRemainingMsMap.put(activePkg, Math.max(1_000L, prevCheckMs - elapsedMs));
                }
            }
            PrefsManager.saveGreylistUsedSeconds(activePkg, activeApp.getUsedSeconds());
            DebugLog.add("PAUSE package=" + activePkg + " tier=GREYLIST used=" + activeApp.getUsedSeconds()
                    + " lockdown=" + (LockdownManager.isLockdownActive(this) ? "yes" : "no"));
            activeApp = null;
            activePkg = null;
            activeDay = null;
            lastActivePkgEventMs = 0L;
        }

        clearPersistedSession();
        if (hideBubble) {
            hideBubbleTracked(OverlayManager.getInstance(this), "pause");
        }
    }

    public String getLastWindowEventPackage() {
        return lastWindowEventPkg;
    }

    private boolean isBlockedPackage(String pkg) {
        if (pkg == null || !LockdownManager.isLockdownActive(this) || AppTierManager.isProtectedSystemApp(this, pkg)) {
            return false;
        }
        AppItem item = AppTierManager.getApp(pkg);
        if (item == null) return false;
        if (item.getTier() == AppItem.Tier.BLACKLIST) return true;
        if (item.getTier() == AppItem.Tier.GREYLIST) {
            return PrefsManager.getGreylistUsedSeconds(pkg) >= item.getQuotaSeconds();
        }
        return false;
    }

    private void onBlockOverlayDismissed(String reason) {
        long now = SystemClock.elapsedRealtime();
        if ("close".equals(reason) || "expired".equals(reason) || "failsafe".equals(reason)) {
            reopenGuardUntilMs = now + REOPEN_GUARD_MS;
        }
        pendingPkg = null;
        pendingSetAtMs = 0L;
        retriedRawPkg = null;
        closingPkg = null;
        closingUntilMs = 0L;
        closingReopenSeen = false;
        handler.removeCallbacks(stabilize);
        handler.removeCallbacks(closingRecheckRunnable);
        DebugLog.add("OVERLAY dismissed reason=" + reason + " reopenGuardUntilMs=" + reopenGuardUntilMs);
    }

    public static void onQuotaChanged(Context c, String pkg) {
        AppMonitorService s = instance;
        if (s == null || pkg == null) return;
        s.handler.post(() -> {
            OverlayManager overlays = OverlayManager.getInstance(s);
            AppItem updated = AppTierManager.getApp(pkg);
            if (pkg.equals(overlays.getHeldPackage())) {
                boolean stillBlocked = LockdownManager.isLockdownActive(s)
                        && updated != null
                        && (updated.getTier() == AppItem.Tier.BLACKLIST
                                || (updated.getTier() == AppItem.Tier.GREYLIST
                                        && PrefsManager.getGreylistUsedSeconds(pkg) >= updated.getQuotaSeconds()));
                if (!stillBlocked) {
                    overlays.forceHideBlockOverlay("tier_or_quota_changed");
                }
            }
            if (updated != null) {
                s.scheduleNextCheckMs(pkg, updated.getQuotaSeconds());
            }
            if (s.activeApp != null && pkg.equals(s.activePkg) && !s.doomscrollPaused && updated != null) {
                s.pauseActiveGreylistSession(false);
                if (s.screenInteractive && s.isScreenOnAndUnlocked()) {
                    s.startGreylistSession(pkg, updated);
                }
            }
        });
    }

    public static void onTimeOrTimezoneChanged(Context c) {
        if (c == null) return;
        PrefsManager.syncClockAndGetTrustedNow(c);
        AppMonitorService s = instance;
        if (s == null) return;
        s.handler.post(() -> {
            if (!s.ready) return;
            s.cancelYesExitCheck();
            s.cancelStartCheckRetry();
            if (!LockdownManager.isLockdownActive(s)) {
                s.handler.removeCallbacks(s.sessionWatchdogRunnable);
                s.pauseActiveGreylistSession(true);
                s.clearDoomscrollPause("lockdown_ended");
                OverlayManager overlays = OverlayManager.getInstance(s);
                overlays.forceHideBlockOverlay("lockdown_ended");
                overlays.hideDoomscrollOverlay();
                s.hideBubbleTracked(overlays, "lockdown_ended");
                return;
            }
            checkImmediateForegroundLock(s);
        });
    }

    public static void checkImmediateForegroundLock(Context c) {
        DebugLog.onLockdownStateCheck(c);
        AppMonitorService s = instance;
        if (s == null) return;
        if (!LockdownManager.isLockdownActive(c)) {
            s.handler.post(() -> {
                if (!LockdownManager.isLockdownActive(s)) {
                    s.handler.removeCallbacks(s.sessionWatchdogRunnable);
                    s.cancelYesExitCheck();
                    s.cancelStartCheckRetry();
                    s.pauseActiveGreylistSession(true);
                    s.clearDoomscrollPause("lockdown_ended");
                    OverlayManager overlays = OverlayManager.getInstance(s);
                    overlays.forceHideBlockOverlay("lockdown_ended");
                    overlays.hideDoomscrollOverlay();
                    s.hideBubbleTracked(overlays, "lockdown_ended");
                }
            });
            return;
        }
        s.handler.post(() -> {
            if (!s.isScreenOnAndUnlocked()) {
                s.screenInteractive = false;
                s.onScreenOff();
                return;
            }
            s.screenInteractive = true;
            String pkg = s.resolveCurrentRootPackage();
            if (pkg == null || s.isTransient(pkg)) pkg = s.stablePkg;
            if (pkg != null) {
                DebugLog.add("PENDING set reason=immediate prev=" + s.pendingPkg + " next=" + pkg);
                s.pendingPkg = pkg;
                s.onStableForeground();
            }
        });
    }

    @Override
    public void onInterrupt() {
        DebugLog.add("ACC_SVC onInterrupt elapsed=" + SystemClock.elapsedRealtime() + "ms");
        handler.removeCallbacks(closingRecheckRunnable);
        handler.removeCallbacks(sessionWatchdogRunnable);
        cancelYesExitCheck();
        cancelStartCheckRetry();
        pauseActiveGreylistSession(true);
        clearDoomscrollPause("interrupt");
        OverlayManager.getInstance(this).forceHideBlockOverlayImmediate("interrupt");
    }

    @Override
    public boolean onUnbind(Intent intent) {
        DebugLog.add("ACC_SVC onUnbind elapsed=" + SystemClock.elapsedRealtime() + "ms");
        handler.removeCallbacks(closingRecheckRunnable);
        handler.removeCallbacks(sessionWatchdogRunnable);
        cancelYesExitCheck();
        cancelStartCheckRetry();
        pauseActiveGreylistSession(true);
        clearDoomscrollPause("unbind");
        lastBubbleState = "hidden:cleanup";
        OverlayManager.getInstance(this).cleanupImmediate();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        DebugLog.add("ACC_SVC onDestroy elapsed=" + SystemClock.elapsedRealtime() + "ms");
        handler.removeCallbacks(closingRecheckRunnable);
        handler.removeCallbacks(sessionWatchdogRunnable);
        cancelYesExitCheck();
        cancelStartCheckRetry();
        pauseActiveGreylistSession(true);
        clearDoomscrollPause("destroy");
        if (screenReceiverRegistered) {
            try {
                unregisterReceiver(screenReceiver);
            } catch (Exception ignored) { }
            screenReceiverRegistered = false;
        }
        OverlayManager.getInstance(this).cleanupImmediate();
        instance = null;
        super.onDestroy();
    }

    public static AppMonitorService getInstance() {
        return instance;
    }

    public static boolean isInstanceReady() {
        AppMonitorService s = instance;
        return s != null && s.ready;
    }
}