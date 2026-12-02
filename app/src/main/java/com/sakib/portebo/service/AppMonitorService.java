package com.sakib.portebo.service;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import com.sakib.portebo.data.AppTierManager;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.lockdown.LockdownManager;
import com.sakib.portebo.model.AppItem;
import com.sakib.portebo.overlay.DebugLog;
import com.sakib.portebo.overlay.OverlayManager;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

public class AppMonitorService extends AccessibilityService {
    private static final long DOOMSCROLL_YES_COOLDOWN_MS = 15_000L;

    private static AppMonitorService instance;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private final Map<String, Integer> nextCheckRemainingMap = new HashMap<>();

    private String stablePkg, pendingPkg, activePkg, activeDay;
    private String doomscrollPkg;
    private volatile boolean ready;
    private boolean doomscrollPaused;
    private AppItem activeApp;
    private long sessionStarted, usedMillis;
    private int ticks;

    private final Runnable stabilize = this::onStableForeground;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (activeApp == null || doomscrollPaused) return;

            long now = SystemClock.elapsedRealtime();
            String day = PrefsManager.getCurrentDayKey();
            if (activeDay != null && !activeDay.equals(day)) {
                usedMillis = 0;
                activeApp.setUsedSeconds(0);
                PrefsManager.saveGreylistUsedSeconds(activePkg, 0);
                scheduleNextCheck(activePkg, activeApp.getQuotaSeconds());
            }
            activeDay = day;

            long deltaMs = Math.max(0L, now - sessionStarted);
            sessionStarted = now;
            usedMillis = Math.min(activeApp.getQuotaSeconds() * 1000L, usedMillis + deltaMs);

            int used = (int) (usedMillis / 1000L);
            activeApp.setUsedSeconds(Math.min(activeApp.getQuotaSeconds(), used));
            int remain = Math.max(0, activeApp.getQuotaSeconds() - activeApp.getUsedSeconds());
            OverlayManager.getInstance(AppMonitorService.this).updateBubbleTimer(remain);

            if (++ticks % 5 == 0) {
                PrefsManager.saveGreylistUsedSeconds(activePkg, activeApp.getUsedSeconds());
            }

            if (remain <= 0) {
                String pkg = activePkg;
                String name = activeApp.getName();
                PrefsManager.saveGreylistUsedSeconds(pkg, activeApp.getQuotaSeconds());
                DebugLog.add("QUOTA expired package=" + pkg + " tier=GREYLIST lockdown="
                        + (LockdownManager.isLockdownActive(AppMonitorService.this) ? "yes" : "no"));
                activeApp = null;
                activePkg = null;
                nextCheckRemainingMap.remove(pkg);
                OverlayManager o = OverlayManager.getInstance(AppMonitorService.this);
                o.hideFloatingBubble();
                o.hideDoomscrollOverlay();
                o.showGreylistExpiredOverlay(name, PrefsManager.getGreylistWarning(),
                        () -> homeAfterOverlay("quota", pkg));
                return;
            }

            int untilCheck = getOrScheduleCheckSeconds(activePkg, activeApp.getQuotaSeconds()) - 1;
            nextCheckRemainingMap.put(activePkg, Math.max(0, untilCheck));

            if (untilCheck <= 0) {
                PrefsManager.saveGreylistUsedSeconds(activePkg, activeApp.getUsedSeconds());
                triggerDoomscrollOverlay(activePkg, activeApp, false, 0);
                return;
            }

            handler.postDelayed(this, 1000L);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        new Thread(() -> {
            PrefsManager.init(this);
            AppTierManager.init(this);
            handler.post(() -> {
                ready = true;
                checkImmediateForegroundLock(this);
                if (pendingPkg != null) onStableForeground();
            });
        }, "portebo-accessibility-init").start();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null) return;
        int type = e.getEventType();
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && type != AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            return;
        }
        CharSequence packageName = e.getPackageName();
        String pkg = packageName == null ? null : packageName.toString();
        if (pkg == null || pkg.isEmpty()) {
            try {
                AccessibilityNodeInfo root = getRootInActiveWindow();
                if (root != null && root.getPackageName() != null) {
                    pkg = root.getPackageName().toString();
                }
            } catch (Exception ignored) { }
        }
        if (pkg == null || pkg.isEmpty()) return;
        DebugLog.add("EVENT type=" + AccessibilityEvent.eventTypeToString(type) + " package=" + pkg);
        if (isTransient(pkg)) return;
        if (!pkg.equals(pendingPkg)) {
            pendingPkg = pkg;
            handler.removeCallbacks(stabilize);
            handler.postDelayed(stabilize, 250L);
        }
    }

    private boolean isTransient(String p) {
        return p.equals(getPackageName())
                || p.contains("systemui")
                || p.contains("inputmethod")
                || p.contains("permissioncontroller")
                || p.contains("packageinstaller");
    }

    private void onStableForeground() {
        if (!ready) return;
        String pkg = pendingPkg;
        if (pkg == null) return;
        stablePkg = pkg;

        // If the doomscroll prompt is already visible for this exact app, keep timer paused
        if (doomscrollPaused && pkg.equals(doomscrollPkg)) {
            return;
        }

        if (doomscrollPaused && !pkg.equals(doomscrollPkg)) {
            clearDoomscrollPause();
        }

        if (activeApp != null && !pkg.equals(activePkg)) {
            pauseGreylist();
        }

        boolean locked = LockdownManager.isLockdownActive(this);
        OverlayManager overlays = OverlayManager.getInstance(this);
        if (!locked || AppTierManager.isProtectedSystemApp(this, pkg)) {
            DebugLog.add("CHECK package=" + pkg + " tier="
                    + (AppTierManager.isProtectedSystemApp(this, pkg) ? "PROTECTED" : "none")
                    + " lockdown=" + (locked ? "yes" : "no") + " overlay=none");
            overlays.hideBlockOverlay();
            overlays.hideDoomscrollOverlay();
            overlays.hideFloatingBubble();
            return;
        }

        AppItem item = AppTierManager.getApp(pkg);
        if (item == null) {
            DebugLog.add("CHECK package=" + pkg + " tier=missing lockdown=yes overlay=none");
            overlays.hideBlockOverlay();
            overlays.hideDoomscrollOverlay();
            overlays.hideFloatingBubble();
            return;
        }

        DebugLog.add("CHECK package=" + pkg + " tier=" + item.getTier().name() + " lockdown=yes");
        if (item.getTier() == AppItem.Tier.BLACKLIST) {
            overlays.hideFloatingBubble();
            overlays.hideDoomscrollOverlay();
            overlays.showBlacklistOverlay(item.getName(), PrefsManager.getBlacklistWarning(),
                    () -> homeAfterOverlay("blacklist", pkg));
            return;
        }

        if (item.getTier() == AppItem.Tier.GREYLIST) {
            overlays.hideBlockOverlay();
            int used = PrefsManager.getGreylistUsedSeconds(pkg);
            item.setUsedSeconds(Math.min(item.getQuotaSeconds(), used));
            if (used >= item.getQuotaSeconds()) {
                DebugLog.add("QUOTA already exhausted package=" + pkg + " tier=GREYLIST lockdown=yes");
                overlays.hideFloatingBubble();
                overlays.hideDoomscrollOverlay();
                overlays.showGreylistExpiredOverlay(item.getName(), PrefsManager.getGreylistWarning(),
                        () -> homeAfterOverlay("quota", pkg));
                return;
            }

            // 15-second cooldown check after user tapped "Yes": immediately re-show overlay
            long cooldownMs = PrefsManager.getDoomscrollCooldownRemainingMs(pkg);
            if (cooldownMs > 0L) {
                int cooldownSec = (int) ((cooldownMs + 999L) / 1000L);
                DebugLog.add("DOOMSCROLL cooldown active (" + cooldownSec + "s) package=" + pkg);
                activeApp = item;
                activePkg = pkg;
                usedMillis = used * 1000L;
                activeDay = PrefsManager.getCurrentDayKey();
                triggerDoomscrollOverlay(pkg, item, true, cooldownSec);
                return;
            }

            if (pkg.equals(activePkg) && activeApp != null && !doomscrollPaused) {
                return;
            }

            activeApp = item;
            activePkg = pkg;
            usedMillis = used * 1000L;
            activeDay = PrefsManager.getCurrentDayKey();
            sessionStarted = SystemClock.elapsedRealtime();
            ticks = 0;

            getOrScheduleCheckSeconds(pkg, item.getQuotaSeconds());
            overlays.showFloatingTimerBubble(item);
            handler.removeCallbacks(tick);
            handler.postDelayed(tick, 1000L);
            return;
        }

        overlays.hideBlockOverlay();
        overlays.hideDoomscrollOverlay();
        overlays.hideFloatingBubble();
    }

    private void triggerDoomscrollOverlay(String pkg, AppItem item, boolean fromCooldown, int cooldownSec) {
        handler.removeCallbacks(tick);
        doomscrollPaused = true;
        doomscrollPkg = pkg;

        int maxNo = getMaxNoSkips(item.getQuotaSeconds());
        int usedNo = PrefsManager.getGreylistNoUsed(pkg);
        int remainingNo = Math.max(0, maxNo - usedNo);
        int remainSec = Math.max(0, item.getQuotaSeconds() - item.getUsedSeconds());

        OverlayManager overlays = OverlayManager.getInstance(this);
        overlays.hideFloatingBubble();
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
        handler.removeCallbacks(tick);
        PrefsManager.setDoomscrollCooldownUntil(pkg, SystemClock.elapsedRealtime() + DOOMSCROLL_YES_COOLDOWN_MS);
        nextCheckRemainingMap.remove(pkg);
        doomscrollPaused = false;
        doomscrollPkg = null;

        if (activeApp != null && pkg.equals(activePkg)) {
            PrefsManager.saveGreylistUsedSeconds(pkg, activeApp.getUsedSeconds());
            activeApp = null;
            activePkg = null;
        }

        OverlayManager overlays = OverlayManager.getInstance(this);
        overlays.hideDoomscrollOverlay();
        overlays.hideFloatingBubble();
        DebugLog.add("DOOMSCROLL YES -> closed " + pkg + " with 15s cooldown");
        homeAfterOverlay("doomscroll_yes", pkg);
    }

    private void onDoomscrollNo(String pkg) {
        AppItem item = (activeApp != null && pkg.equals(activePkg)) ? activeApp : AppTierManager.getApp(pkg);
        if (item == null) {
            clearDoomscrollPause();
            return;
        }

        int maxNo = getMaxNoSkips(item.getQuotaSeconds());
        int usedNo = PrefsManager.getGreylistNoUsed(pkg);
        if (usedNo >= maxNo) {
            return;
        }

        int newUsedNo = PrefsManager.incrementGreylistNoUsed(pkg);
        scheduleNextCheck(pkg, item.getQuotaSeconds());
        doomscrollPaused = false;
        doomscrollPkg = null;

        activeApp = item;
        activePkg = pkg;
        usedMillis = item.getUsedSeconds() * 1000L;
        activeDay = PrefsManager.getCurrentDayKey();
        sessionStarted = SystemClock.elapsedRealtime();

        OverlayManager overlays = OverlayManager.getInstance(this);
        overlays.hideDoomscrollOverlay();
        overlays.showFloatingTimerBubble(item);

        DebugLog.add("DOOMSCROLL NO (" + newUsedNo + "/" + maxNo + ") -> resumed timer package=" + pkg);
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 1000L);
    }

    private void clearDoomscrollPause() {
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

    private int getOrScheduleCheckSeconds(String pkg, int quotaSeconds) {
        Integer existing = nextCheckRemainingMap.get(pkg);
        if (existing != null && existing > 0) {
            return existing;
        }
        return scheduleNextCheck(pkg, quotaSeconds);
    }

    private int scheduleNextCheck(String pkg, int quotaSeconds) {
        int baseSec;
        if (quotaSeconds < 300) {
            // Rule 1: < 5 min quota -> every 1 min
            baseSec = 60;
        } else if (quotaSeconds <= 600) {
            // Rule 2: 5–10 min quota -> every 2 min
            baseSec = 120;
        } else {
            // Rule 3: > 10 min quota -> random interval between 3 and 7 min (180..420s)
            baseSec = 180 + random.nextInt(241);
        }
        // Rule 4: +/- 10 seconds jitter
        int jitter = random.nextInt(21) - 10;
        int totalSec = Math.max(15, baseSec + jitter);
        nextCheckRemainingMap.put(pkg, totalSec);
        DebugLog.add("DOOMSCROLL scheduled package=" + pkg + " interval=" + totalSec
                + "s (base=" + baseSec + "s, jitter=" + (jitter >= 0 ? "+" : "") + jitter + "s)");
        return totalSec;
    }

    private void homeAfterOverlay(String reason, String pkg) {
        boolean ok = performGlobalAction(GLOBAL_ACTION_HOME);
        DebugLog.add("HOME after overlay reason=" + reason + " package=" + pkg + " result=" + (ok ? "yes" : "no"));
    }

    private void pauseGreylist() {
        if (activeApp == null) return;
        handler.removeCallbacks(tick);
        if (!doomscrollPaused) {
            long now = SystemClock.elapsedRealtime();
            usedMillis = Math.min(activeApp.getQuotaSeconds() * 1000L, usedMillis + Math.max(0L, now - sessionStarted));
            int used = (int) (usedMillis / 1000L);
            activeApp.setUsedSeconds(Math.min(activeApp.getQuotaSeconds(), used));
        }
        PrefsManager.saveGreylistUsedSeconds(activePkg, activeApp.getUsedSeconds());
        DebugLog.add("PAUSE package=" + activePkg + " tier=GREYLIST used=" + activeApp.getUsedSeconds()
                + " lockdown=" + (LockdownManager.isLockdownActive(this) ? "yes" : "no"));
        activeApp = null;
        activePkg = null;
        activeDay = null;
        OverlayManager.getInstance(this).hideFloatingBubble();
    }

    public static void onQuotaChanged(Context c, String pkg) {
        AppMonitorService s = instance;
        if (s == null || pkg == null) return;
        s.handler.post(() -> {
            AppItem updated = AppTierManager.getApp(pkg);
            if (updated != null) {
                s.scheduleNextCheck(pkg, updated.getQuotaSeconds());
            }
            if (s.activeApp != null && pkg.equals(s.activePkg) && !s.doomscrollPaused) {
                s.handler.removeCallbacks(s.tick);
                s.tick.run();
            }
        });
    }

    public static void checkImmediateForegroundLock(Context c) {
        AppMonitorService s = instance;
        if (s == null || !LockdownManager.isLockdownActive(c)) return;
        s.handler.post(() -> {
            String pkg = s.stablePkg;
            try {
                AccessibilityNodeInfo root = s.getRootInActiveWindow();
                if (root != null && root.getPackageName() != null) {
                    pkg = root.getPackageName().toString();
                }
            } catch (Exception ignored) { }
            if (pkg != null) {
                s.pendingPkg = pkg;
                s.onStableForeground();
            }
        });
    }

    @Override
    public void onInterrupt() {
        pauseGreylist();
        clearDoomscrollPause();
    }

    @Override
    public void onDestroy() {
        pauseGreylist();
        clearDoomscrollPause();
        OverlayManager.getInstance(this).cleanup();
        instance = null;
        super.onDestroy();
    }

    public static AppMonitorService getInstance() {
        return instance;
    }
}