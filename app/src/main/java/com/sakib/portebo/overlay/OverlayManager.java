package com.sakib.portebo.overlay;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.android.material.button.MaterialButton;
import com.sakib.portebo.R;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.lockdown.LockdownManager;
import com.sakib.portebo.model.AppItem;
import com.sakib.portebo.service.AppMonitorService;
import com.sakib.portebo.ui.LanguageManager;
import com.sakib.portebo.ui.ThemePaletteManager;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.BengaliDateFormat;
import java.util.Locale;

public final class OverlayManager {
    public interface BlockDismissListener {
        void onDismissed(String reason);
    }

    private static final long BLOCK_HOLD_MS = 5_000L;
    private static final long BLOCK_FAILSAFE_MS = 6_000L;
    private static final long BLOCK_FADE_MS = 150L;

    private static OverlayManager instance;
    private final Context appContext;
    private final AccessibilityService service;
    private final Handler main = new Handler(Looper.getMainLooper());
    private View blockView, fallbackView, bubble, doomscrollView;
    private WindowManager blockWm, bubbleWm, doomscrollWm;
    private WindowManager.LayoutParams bubbleParams;
    private boolean blockAttached;
    private boolean blockFadingOut;
    private boolean doomscrollAttached;
    private int blockGen = 0;
    private int doomscrollGen = 0;
    private int bubbleGen = 0;
    private String heldPkg;
    private long holdStartMs;
    private TextView fallbackTitleTv;
    private TextView fallbackCountdownTv;
    private BlockDismissListener blockDismissListener;
    private Runnable pendingBlockAttached;
    private Runnable cooldownTicker;

    private final Runnable blockHoldRunnable = new Runnable() {
        @Override
        public void run() {
            if ((!blockAttached && fallbackView == null) || blockFadingOut) return;
            long elapsed = SystemClock.elapsedRealtime() - holdStartMs;
            long remaining = BLOCK_HOLD_MS - elapsed;
            if (remaining <= 0L) {
                forceHideBlockOverlay("expired");
                return;
            }
            int secLeft = (int) Math.min(5L, Math.max(1L, (remaining + 999L) / 1000L));
            updateBlockCountdownText(secLeft);
            long nextBoundaryMs = (secLeft - 1L) * 1000L;
            long delay = Math.max(50L, remaining - nextBoundaryMs);
            main.postDelayed(this, Math.min(remaining, delay));
        }
    };

    private final Runnable blockFailsafeRunnable = () -> forceHideBlockOverlayImmediate("failsafe");

    private OverlayManager(Context context) {
        appContext = context.getApplicationContext();
        service = context instanceof AccessibilityService ? (AccessibilityService) context : AppMonitorService.getInstance();
    }

    public static synchronized OverlayManager getInstance(Context c) {
        if (instance == null) instance = new OverlayManager(c);
        return instance;
    }

    private int appWindowType() {
        return Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    private WindowManager appWm() {
        return (WindowManager) appContext.getSystemService(Context.WINDOW_SERVICE);
    }

    private WindowManager serviceWm() {
        return service == null ? null : (WindowManager) service.getSystemService(Context.WINDOW_SERVICE);
    }

    private WindowManager.LayoutParams overlayWindowParams(int type) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                -1,
                -1,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_FULLSCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
        p.gravity = Gravity.CENTER;
        return p;
    }

    public boolean isBlockOverlayAttached() {
        return blockAttached || fallbackView != null;
    }

    public String getHeldPackage() {
        return isBlockOverlayAttached() && !blockFadingOut ? heldPkg : null;
    }

    public void showBlacklistOverlay(String pkg, String name, String warning, Runnable attached, BlockDismissListener onDismissed) {
        final int dGen = ++doomscrollGen;
        final int bGen = ++blockGen;
        main.post(() -> {
            if (dGen == doomscrollGen) {
                hideDoomscrollInternal();
            }
            if (bGen == blockGen) {
                showBlockOnMain(pkg, name, warning, attached, onDismissed);
            } else {
                DebugLog.add("OVERLAY skipped reason=stale_gen package=" + name);
            }
        });
    }

    private void showBlockOnMain(String pkg, String name, String warning, Runnable attached, BlockDismissListener onDismissed) {
        cancelPendingBlockAttached();
        if (blockFadingOut) {
            DebugLog.add("OVERLAY skipped reason=fading_out package=" + name);
            return;
        }
        try {
            if (blockAttached || fallbackView != null) {
                heldPkg = pkg;
                if (onDismissed != null) {
                    blockDismissListener = onDismissed;
                }
                if (fallbackView != null) {
                    if (fallbackTitleTv != null) {
                        String body = warning != null && !warning.trim().isEmpty()
                                ? warning
                                : LanguageManager.text(appContext, "This app cannot be used during lockdown.", "Lockdown চলাকালীন এই App ওপেন করা যাবে না।");
                        fallbackTitleTv.setText(LanguageManager.text(appContext, "Blocked: " + name, name + " এখন Block করা") + "\n\n" + body);
                    }
                } else if (blockView != null) {
                    setBlockText(blockView, name, warning);
                }
                updateBlockCountdownText(computeRemainingSeconds());
                DebugLog.add("OVERLAY reopen during hold pkg=" + pkg + " name=" + name);
                postBlockAttached(attached);
                return;
            }
            if (blockView == null) {
                ContextThemeWrapper themed = new ContextThemeWrapper(
                        service != null ? service : appContext,
                        ThemePaletteManager.getSelectedThemeStyle(appContext)
                );
                blockView = LayoutInflater.from(themed).inflate(R.layout.overlay_stop_screen, null);
            }
            blockView.animate().cancel();
            blockView.setAlpha(1f);
            blockView.setClickable(true);
            blockView.setFocusable(false);
            setBlockText(blockView, name, warning);
            WindowManager swm = serviceWm();
            if (swm != null) {
                try {
                    swm.addView(blockView, overlayWindowParams(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY));
                    blockWm = swm;
                    markAttached(pkg, name, attached, onDismissed);
                    return;
                } catch (WindowManager.BadTokenException | SecurityException | IllegalStateException ex) {
                    DebugLog.add("OVERLAY accessibility add failed package=" + name
                            + " lockdown=" + (LockdownManager.isLockdownActive(appContext) ? "yes" : "no")
                            + " exception=" + ex.getClass().getSimpleName() + ": " + ex.getMessage());
                }
            }
            try {
                WindowManager awm = appWm();
                awm.addView(blockView, overlayWindowParams(appWindowType()));
                blockWm = awm;
                markAttached(pkg, name, attached, onDismissed);
                return;
            } catch (WindowManager.BadTokenException | SecurityException | IllegalStateException ex) {
                DebugLog.add("OVERLAY app-window add failed package=" + name
                        + " lockdown=" + (LockdownManager.isLockdownActive(appContext) ? "yes" : "no")
                        + " exception=" + ex.getClass().getSimpleName() + ": " + ex.getMessage());
            }
            showProgrammaticFallback(pkg, name, warning, attached, onDismissed);
        } catch (Exception ex) {
            DebugLog.add("OVERLAY inflate/setup failed package=" + name
                    + " exception=" + ex.getClass().getSimpleName() + ": " + ex.getMessage());
            showProgrammaticFallback(pkg, name, warning, attached, onDismissed);
        }
    }

    private void setBlockText(View v, String name, String warning) {
        TextView title = v.findViewById(R.id.tvOverlayBlockTitle);
        TextView boxTitle = v.findViewById(R.id.tvOverlayBlockBoxTitle);
        TextView desc = v.findViewById(R.id.tvOverlayBlockDesc);
        View closeBtn = v.findViewById(R.id.btnCloseBlockedApp);
        if (title != null) {
            title.setText(LanguageManager.text(appContext, "Blocked: " + name, name + " এখন Block করা"));
        }
        if (boxTitle != null) {
            boxTitle.setText(LanguageManager.text(appContext, "Lockdown is running", "Lockdown চলছে"));
        }
        if (desc != null) {
            desc.setText(warning != null && !warning.trim().isEmpty()
                    ? warning
                    : LanguageManager.text(appContext, "This app cannot be used during lockdown.", "Lockdown চলাকালীন এই App ওপেন করা যাবে না।"));
        }
        if (closeBtn != null) {
            ThemePaletteManager.applyAccentBackground(closeBtn, 14);
            if (closeBtn instanceof MaterialButton) {
                ((MaterialButton) closeBtn).setText(LanguageManager.text(appContext, "Close", "বন্ধ করো"));
            }
            closeBtn.setOnClickListener(x -> closeBlockedApp());
        }
    }

    private void markAttached(String pkg, String name, Runnable attached, BlockDismissListener onDismissed) {
        blockAttached = true;
        blockFadingOut = false;
        heldPkg = pkg;
        blockDismissListener = onDismissed;
        holdStartMs = SystemClock.elapsedRealtime();
        updateBlockCountdownText(5);
        fadeInBlockView(blockView);
        startHoldAndFailsafeTimers();
        DebugLog.add("OVERLAY attached package=" + name + " pkg=" + pkg
                + " lockdown=" + (LockdownManager.isLockdownActive(appContext) ? "yes" : "no"));
        postBlockAttached(attached);
    }

    private void fadeInBlockView(View v) {
        if (v == null) return;
        v.animate().cancel();
        if (AnimUtils.areAnimationsEnabled(appContext)) {
            v.setAlpha(0f);
            v.animate().alpha(1f).setDuration(BLOCK_FADE_MS).start();
        } else {
            v.setAlpha(1f);
        }
    }

    private void startHoldAndFailsafeTimers() {
        main.removeCallbacks(blockHoldRunnable);
        main.removeCallbacks(blockFailsafeRunnable);
        main.postDelayed(blockHoldRunnable, 1000L);
        main.postDelayed(blockFailsafeRunnable, BLOCK_FAILSAFE_MS);
    }

    private int computeRemainingSeconds() {
        long elapsed = SystemClock.elapsedRealtime() - holdStartMs;
        long remaining = Math.max(0L, BLOCK_HOLD_MS - elapsed);
        return (int) Math.min(5L, Math.max(1L, (remaining + 999L) / 1000L));
    }

    private void updateBlockCountdownText(int secLeft) {
        String digits = LanguageManager.isBangla(appContext)
                ? BengaliDateFormat.digits(appContext, String.valueOf(secLeft))
                : String.valueOf(secLeft);
        String text = LanguageManager.wrap(appContext).getString(R.string.stop_screen_countdown, digits);
        if (fallbackView != null && fallbackCountdownTv != null) {
            fallbackCountdownTv.setText(text);
            fallbackCountdownTv.setVisibility(View.VISIBLE);
        } else if (blockView != null) {
            TextView countdown = blockView.findViewById(R.id.tvOverlayBlockCountdown);
            if (countdown != null) {
                countdown.setText(text);
                countdown.setVisibility(View.VISIBLE);
            }
        }
    }

    private void postBlockAttached(Runnable attached) {
        cancelPendingBlockAttached();
        if (attached == null) return;
        pendingBlockAttached = () -> {
            pendingBlockAttached = null;
            attached.run();
        };
        main.post(pendingBlockAttached);
    }

    private void cancelPendingBlockAttached() {
        if (pendingBlockAttached != null) {
            main.removeCallbacks(pendingBlockAttached);
            pendingBlockAttached = null;
        }
    }

    private void showProgrammaticFallback(String pkg, String name, String warning, Runnable attached, BlockDismissListener onDismissed) {
        try {
            ContextThemeWrapper themed = new ContextThemeWrapper(appContext, ThemePaletteManager.getSelectedThemeStyle(appContext));
            LinearLayout root = new LinearLayout(themed);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setGravity(Gravity.CENTER);
            root.setBackgroundColor(0xFF000000);
            root.setClickable(true);
            root.setFocusable(false);
            int pad = ThemePaletteManager.dpToPx(appContext, 28);
            root.setPadding(pad, pad, pad, pad);

            TextView title = new TextView(themed);
            String body = warning != null && !warning.trim().isEmpty()
                    ? warning
                    : LanguageManager.text(appContext, "This app cannot be used during lockdown.", "Lockdown চলাকালীন এই App ওপেন করা যাবে না।");
            title.setText(LanguageManager.text(appContext, "Blocked: " + name, name + " এখন Block করা") + "\n\n" + body);
            title.setTextColor(0xFFFFFFFF);
            title.setTextSize(19f);
            title.setGravity(Gravity.CENTER);
            root.addView(title);

            TextView countdown = new TextView(themed);
            countdown.setTextColor(0xFF94A3B8);
            countdown.setTextSize(12f);
            countdown.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
            clp.topMargin = ThemePaletteManager.dpToPx(appContext, 12);
            root.addView(countdown, clp);

            MaterialButton close = new MaterialButton(themed);
            close.setText(LanguageManager.text(appContext, "Close", "বন্ধ করো"));
            close.setTextColor(0xFFFFFFFF);
            ThemePaletteManager.applyAccentBackground(close, 14);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, ThemePaletteManager.dpToPx(appContext, 50));
            lp.topMargin = ThemePaletteManager.dpToPx(appContext, 20);
            close.setOnClickListener(v -> closeBlockedApp());
            root.addView(close, lp);

            WindowManager wm = appWm();
            wm.addView(root, overlayWindowParams(appWindowType()));
            fallbackView = root;
            fallbackTitleTv = title;
            fallbackCountdownTv = countdown;
            blockWm = wm;
            blockAttached = true;
            blockFadingOut = false;
            heldPkg = pkg;
            blockDismissListener = onDismissed;
            holdStartMs = SystemClock.elapsedRealtime();
            updateBlockCountdownText(5);
            fadeInBlockView(root);
            startHoldAndFailsafeTimers();
            DebugLog.add("OVERLAY programmatic fallback attached package=" + name + " pkg=" + pkg
                    + " lockdown=" + (LockdownManager.isLockdownActive(appContext) ? "yes" : "no"));
            postBlockAttached(attached);
        } catch (Exception ex) {
            DebugLog.add("OVERLAY fallback failed package=" + name
                    + " exception=" + ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
    }

    public void showGreylistExpiredOverlay(String pkg, String name, String warning, Runnable attached, BlockDismissListener onDismissed) {
        String label = LanguageManager.text(appContext, name + " (Time up)", name + " (টাইম শেষ)");
        showBlacklistOverlay(pkg, label, warning, attached, onDismissed);
    }

    public void showDoomscrollOverlay(
            String appName,
            int remainingSeconds,
            int remainingNoSkips,
            int cooldownSecondsLeft,
            String question,
            Runnable onYes,
            Runnable onNo
    ) {
        final int gen = ++doomscrollGen;
        main.post(() -> {
            if (gen != doomscrollGen) return;
            showDoomscrollOnMain(
                    appName,
                    remainingSeconds,
                    remainingNoSkips,
                    cooldownSecondsLeft,
                    question,
                    onYes,
                    onNo
            );
        });
    }

    private void showDoomscrollOnMain(
            String appName,
            int remainingSeconds,
            int remainingNoSkips,
            int cooldownSecondsLeft,
            String question,
            Runnable onYes,
            Runnable onNo
    ) {
        try {
            if (doomscrollView == null || (!doomscrollAttached && (doomscrollView.isAttachedToWindow()))) {
                if (doomscrollView != null && doomscrollWm != null) {
                    try {
                        doomscrollWm.removeViewImmediate(doomscrollView);
                    } catch (Exception ignored) { }
                }
                ContextThemeWrapper themed = new ContextThemeWrapper(
                        service != null ? service : appContext,
                        ThemePaletteManager.getSelectedThemeStyle(appContext)
                );
                doomscrollView = LayoutInflater.from(themed).inflate(R.layout.overlay_doomscroll_check, null);
            }
            doomscrollView.setClickable(true);
            doomscrollView.setFocusable(false);
            bindDoomscrollView(doomscrollView, appName, remainingSeconds, remainingNoSkips, cooldownSecondsLeft, question, onYes, onNo);
            if (doomscrollAttached && (doomscrollView.isAttachedToWindow())) {
                return;
            }
            doomscrollAttached = false;
            WindowManager swm = serviceWm();
            if (swm != null) {
                try {
                    swm.addView(doomscrollView, overlayWindowParams(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY));
                    doomscrollWm = swm;
                    doomscrollAttached = true;
                    DebugLog.add("DOOMSCROLL overlay attached app=" + appName + " cooldown=" + cooldownSecondsLeft + "s noLeft=" + remainingNoSkips);
                    return;
                } catch (WindowManager.BadTokenException | SecurityException | IllegalStateException ex) {
                    DebugLog.add("DOOMSCROLL accessibility add failed exception=" + ex.getClass().getSimpleName());
                }
            }
            WindowManager awm = appWm();
            awm.addView(doomscrollView, overlayWindowParams(appWindowType()));
            doomscrollWm = awm;
            doomscrollAttached = true;
            DebugLog.add("DOOMSCROLL app-window attached app=" + appName + " cooldown=" + cooldownSecondsLeft + "s noLeft=" + remainingNoSkips);
        } catch (Exception ex) {
            doomscrollAttached = false;
            DebugLog.add("DOOMSCROLL overlay failed exception=" + ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
    }

    private void bindDoomscrollView(
            View root,
            String appName,
            int remainingSeconds,
            int remainingNoSkips,
            int cooldownSecondsLeft,
            String question,
            Runnable onYes,
            Runnable onNo
    ) {
        cancelCooldownTicker();
        TextView appLabel = root.findViewById(R.id.tvDoomscrollAppLabel);
        TextView questionTv = root.findViewById(R.id.tvDoomscrollQuestion);
        MaterialButton yesBtn = root.findViewById(R.id.btnDoomscrollYes);

        int sec = Math.max(0, remainingSeconds);
        String clock = BengaliDateFormat.digits(appContext, String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60));
        if (appLabel != null) {
            appLabel.setTextColor(ThemePaletteManager.resolvePrimaryColor(appContext));
            appLabel.setText(LanguageManager.text(
                    appContext,
                    appName + " · Timer paused (" + clock + ")",
                    appName + " · টাইমার বিরতি (" + clock + ")"
            ));
        }
        if (questionTv != null) {
            String q = (question != null && !question.trim().isEmpty())
                    ? question.trim()
                    : PrefsManager.getDoomscrollQuestion();
            questionTv.setText(q);
        }
        if (yesBtn != null) {
            ThemePaletteManager.applyAccentBackground(yesBtn, 14);
            yesBtn.setTextColor(0xFFFFFFFF);
            yesBtn.setText(LanguageManager.text(appContext, "Yes · Close app", "Yes · বন্ধ করো"));
            yesBtn.setOnClickListener(v -> {
                if (onYes != null) onYes.run();
            });
        }

        updateDoomscrollCooldownUi(root, Math.max(0, cooldownSecondsLeft), remainingNoSkips, onNo);
        if (cooldownSecondsLeft > 0) {
            final int[] remainingCd = { cooldownSecondsLeft };
            cooldownTicker = new Runnable() {
                @Override
                public void run() {
                    if (!doomscrollAttached || doomscrollView != root) return;
                    remainingCd[0] = Math.max(0, remainingCd[0] - 1);
                    updateDoomscrollCooldownUi(root, remainingCd[0], remainingNoSkips, onNo);
                    if (remainingCd[0] > 0) {
                        main.postDelayed(this, 1000L);
                    }
                }
            };
            main.postDelayed(cooldownTicker, 1000L);
        }
    }

    private void updateDoomscrollCooldownUi(View root, int cooldownSecondsLeft, int remainingNoSkips, Runnable onNo) {
        TextView cooldownBadge = root.findViewById(R.id.tvDoomscrollCooldown);
        TextView skipsTv = root.findViewById(R.id.tvDoomscrollSkipsInfo);
        MaterialButton noBtn = root.findViewById(R.id.btnDoomscrollNo);

        if (cooldownBadge != null) {
            if (cooldownSecondsLeft > 0) {
                cooldownBadge.setVisibility(View.VISIBLE);
                cooldownBadge.setText(LanguageManager.text(
                        appContext,
                        "15s cooldown active (" + cooldownSecondsLeft + "s left)",
                        "১৫ সেকেন্ড Cooldown চলছে (" + BengaliDateFormat.digits(appContext, String.valueOf(cooldownSecondsLeft)) + "s)"
                ));
            } else {
                cooldownBadge.setVisibility(View.GONE);
            }
        }
        if (skipsTv != null) {
            if (cooldownSecondsLeft > 0) {
                skipsTv.setText(LanguageManager.text(
                        appContext,
                        "Wait " + cooldownSecondsLeft + "s before continuing, or tap Yes to close.",
                        "আরও " + BengaliDateFormat.digits(appContext, String.valueOf(cooldownSecondsLeft)) + " সেকেন্ড অপেক্ষা করো অথবা Yes ট্যাপ করে বন্ধ করো।"
                ));
            } else if (remainingNoSkips > 0) {
                skipsTv.setText(LanguageManager.text(
                        appContext,
                        "You can tap \"No\" " + remainingNoSkips + " more " + (remainingNoSkips == 1 ? "time" : "times") + " today.",
                        "আজ আর " + BengaliDateFormat.digits(appContext, String.valueOf(remainingNoSkips)) + " বার \"No\" বলে চালিয়ে যেতে পারবে।"
                ));
            } else {
                skipsTv.setText(LanguageManager.text(
                        appContext,
                        "No skips remaining today. Tap Yes to close and refocus.",
                        "আজকের সব \"No\" সুযোগ শেষ। এখন পড়াশোনায় ফিরো!"
                ));
            }
        }
        if (noBtn != null) {
            ThemePaletteManager.applyNeutralOutline(noBtn, 14);
            noBtn.setBackgroundTintList(ColorStateList.valueOf(0xFF151E2E));
            noBtn.setStrokeColor(ColorStateList.valueOf(0xFF334155));
            boolean canSkip = remainingNoSkips > 0 && cooldownSecondsLeft <= 0;
            noBtn.setEnabled(canSkip);
            noBtn.setAlpha(canSkip ? 1f : 0.40f);
            noBtn.setTextColor(canSkip ? 0xFFF8FAFC : 0xFF94A3B8);
            if (cooldownSecondsLeft > 0) {
                noBtn.setText(LanguageManager.text(
                        appContext,
                        "Wait (" + cooldownSecondsLeft + "s)",
                        "অপেক্ষা (" + BengaliDateFormat.digits(appContext, String.valueOf(cooldownSecondsLeft)) + "s)"
                ));
            } else {
                noBtn.setText(LanguageManager.text(
                        appContext,
                        "No (" + remainingNoSkips + " left)",
                        "No (" + BengaliDateFormat.digits(appContext, String.valueOf(remainingNoSkips)) + ")"
                ));
            }
            noBtn.setOnClickListener(v -> {
                if (canSkip && onNo != null) onNo.run();
            });
        }
    }

    private void cancelCooldownTicker() {
        if (cooldownTicker != null) {
            main.removeCallbacks(cooldownTicker);
            cooldownTicker = null;
        }
    }

    public void hideDoomscrollOverlay() {
        final int gen = ++doomscrollGen;
        main.post(() -> {
            if (gen == doomscrollGen) {
                hideDoomscrollInternal();
            }
        });
    }

    private void hideDoomscrollInternal() {
        cancelCooldownTicker();
        if (doomscrollView != null && (doomscrollAttached || doomscrollView.isAttachedToWindow())) {
            try {
                if (doomscrollWm != null) doomscrollWm.removeViewImmediate(doomscrollView);
            } catch (Exception ignored) { }
        }
        doomscrollAttached = false;
        doomscrollWm = null;
        doomscrollView = null;
    }

    public boolean isDoomscrollVisible() {
        return doomscrollAttached && doomscrollView != null
                && (doomscrollView.isAttachedToWindow());
    }

    public boolean isFloatingBubbleVisible() {
        return bubble != null && (bubble.isAttachedToWindow());
    }

    public void showFloatingTimerBubble(AppItem app) {
        final int gen = ++bubbleGen;
        main.post(() -> {
            if (gen != bubbleGen) return;
            if (bubble != null && (bubble.isAttachedToWindow())) {
                updateBubbleInfo(app);
                return;
            }
            bubble = null;
            try {
                Context ctx = service != null ? service : appContext;
                ContextThemeWrapper themed = new ContextThemeWrapper(ctx, ThemePaletteManager.getSelectedThemeStyle(appContext));
                View v = LayoutInflater.from(themed).inflate(R.layout.overlay_floating_bubble, null);
                TextView timer = v.findViewById(R.id.tvBubbleTimer);
                TextView label = v.findViewById(R.id.tvBubbleAppName);
                if (label != null) label.setText(app.getName());
                if (timer != null) setTimer(timer, app.getQuotaSeconds() - app.getUsedSeconds());
                WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                        -2,
                        -2,
                        Build.VERSION.SDK_INT >= 26
                                ? WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
                                : WindowManager.LayoutParams.TYPE_PHONE,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                        PixelFormat.TRANSLUCENT
                );
                p.gravity = Gravity.TOP | Gravity.START;
                p.x = PrefsManager.getBubbleX();
                p.y = PrefsManager.getBubbleY();
                v.setOnTouchListener(new View.OnTouchListener() {
                    int x, y;
                    float tx, ty;

                    @Override
                    public boolean onTouch(View view, MotionEvent e) {
                        if (bubbleParams == null || bubbleWm == null) return true;
                        if (e.getAction() == MotionEvent.ACTION_DOWN) {
                            x = bubbleParams.x;
                            y = bubbleParams.y;
                            tx = e.getRawX();
                            ty = e.getRawY();
                            return true;
                        }
                        if (e.getAction() == MotionEvent.ACTION_MOVE) {
                            bubbleParams.x = x + (int) (e.getRawX() - tx);
                            bubbleParams.y = y + (int) (e.getRawY() - ty);
                            try {
                                bubbleWm.updateViewLayout(view, bubbleParams);
                            } catch (Exception ignored) { }
                            return true;
                        }
                        if (e.getAction() == MotionEvent.ACTION_UP) {
                            PrefsManager.saveBubblePosition(bubbleParams.x, bubbleParams.y);
                            return true;
                        }
                        return true;
                    }
                });
                WindowManager swm = serviceWm();
                try {
                    if (swm == null) throw new SecurityException("service window manager unavailable");
                    swm.addView(v, p);
                    bubbleWm = swm;
                    bubbleParams = p;
                } catch (WindowManager.BadTokenException | SecurityException first) {
                    DebugLog.add("BUBBLE accessibility add failed package=" + app.getPackageName()
                            + " exception=" + first.getClass().getSimpleName());
                    WindowManager awm = appWm();
                    WindowManager.LayoutParams ap = new WindowManager.LayoutParams(-2, -2, appWindowType(), p.flags, p.format);
                    ap.gravity = p.gravity;
                    ap.x = p.x;
                    ap.y = p.y;
                    awm.addView(v, ap);
                    bubbleParams = ap;
                    bubbleWm = awm;
                }
                bubble = v;
                DebugLog.add("BUBBLE attached package=" + app.getPackageName());
            } catch (Exception ex) {
                DebugLog.add("BUBBLE failed exception=" + ex.getClass().getSimpleName() + ": " + ex.getMessage());
            }
        });
    }

    private void setTimer(TextView t, int sec) {
        int n = Math.max(0, sec);
        String raw = String.format(Locale.US, "%02d:%02d", n / 60, n % 60);
        t.setText(BengaliDateFormat.digits(appContext, raw));
    }

    private void updateBubbleInfo(AppItem a) {
        if (bubble == null) return;
        TextView label = bubble.findViewById(R.id.tvBubbleAppName);
        TextView t = bubble.findViewById(R.id.tvBubbleTimer);
        if (label != null) label.setText(a.getName());
        if (t != null) setTimer(t, a.getQuotaSeconds() - a.getUsedSeconds());
    }

    public void updateBubbleTimer(int remaining) {
        main.post(() -> {
            if (bubble != null) {
                TextView t = bubble.findViewById(R.id.tvBubbleTimer);
                if (t != null) setTimer(t, remaining);
            }
        });
    }

    public void hideFloatingBubble() {
        final int gen = ++bubbleGen;
        main.post(() -> {
            if (gen != bubbleGen) return;
            if (bubble != null) {
                try {
                    if (bubbleWm != null) bubbleWm.removeViewImmediate(bubble);
                } catch (Exception ignored) { }
                bubble = null;
                bubbleWm = null;
                bubbleParams = null;
            }
        });
    }

    public void hideBlockOverlay() {
        main.post(() -> hideBlockInternal(false, "soft"));
    }

    public void forceHideBlockOverlay(String reason) {
        final int gen = ++blockGen;
        cancelPendingBlockAttached();
        if (Looper.myLooper() == Looper.getMainLooper()) {
            hideBlockInternal(true, reason);
            return;
        }
        main.post(() -> {
            if (gen == blockGen) {
                hideBlockInternal(true, reason);
            }
        });
    }

    public void forceHideBlockOverlayImmediate(String reason) {
        ++blockGen;
        cancelPendingBlockAttached();
        if (Looper.myLooper() == Looper.getMainLooper()) {
            hideBlockInternalImmediate(reason);
            return;
        }
        main.post(() -> hideBlockInternalImmediate(reason));
    }

    private boolean isHoldActive() {
        return (blockAttached || fallbackView != null)
                && !blockFadingOut
                && holdStartMs > 0L
                && (SystemClock.elapsedRealtime() - holdStartMs) < BLOCK_HOLD_MS;
    }

    private void hideBlockInternal(boolean force, String reason) {
        if (!blockAttached && fallbackView == null) {
            return;
        }
        if (!force && isHoldActive()) {
            long rem = Math.max(0L, BLOCK_HOLD_MS - (SystemClock.elapsedRealtime() - holdStartMs));
            DebugLog.add("OVERLAY soft_hide ignored reason=" + reason + " holdRemMs=" + rem + " pkg=" + heldPkg);
            return;
        }
        cancelPendingBlockAttached();
        main.removeCallbacks(blockHoldRunnable);
        if (blockFadingOut) {
            return;
        }
        BlockDismissListener listener = blockDismissListener;
        if (listener != null) {
            listener.onDismissed(reason);
        }
        View activeView = fallbackView != null ? fallbackView : blockView;
        if (activeView != null && AnimUtils.areAnimationsEnabled(appContext)) {
            blockFadingOut = true;
            final int gen = blockGen;
            activeView.animate().cancel();
            activeView.animate()
                    .alpha(0f)
                    .setDuration(BLOCK_FADE_MS)
                    .withEndAction(() -> {
                        if (gen == blockGen || blockFadingOut) {
                            removeBlockViewsNow(reason);
                        }
                    })
                    .start();
            DebugLog.add("OVERLAY hiding fade reason=" + reason + " pkg=" + heldPkg);
        } else {
            removeBlockViewsNow(reason);
        }
    }

    private void hideBlockInternalImmediate(String reason) {
        cancelPendingBlockAttached();
        if (!blockAttached && fallbackView == null) {
            main.removeCallbacks(blockHoldRunnable);
            main.removeCallbacks(blockFailsafeRunnable);
            return;
        }
        removeBlockViewsNow(reason);
    }

    private void removeBlockViewsNow(String reason) {
        main.removeCallbacks(blockHoldRunnable);
        main.removeCallbacks(blockFailsafeRunnable);
        if (fallbackView != null) {
            fallbackView.animate().cancel();
            try {
                if (blockWm != null) blockWm.removeViewImmediate(fallbackView);
            } catch (Exception ignored) { }
            fallbackView = null;
            fallbackTitleTv = null;
            fallbackCountdownTv = null;
            DebugLog.add("OVERLAY hidden source=fallback reason=" + reason);
        }
        if (blockAttached && blockView != null) {
            blockView.animate().cancel();
            blockView.setAlpha(1f);
            try {
                if (blockWm != null) blockWm.removeViewImmediate(blockView);
            } catch (Exception ignored) { }
            blockAttached = false;
            DebugLog.add("OVERLAY hidden source=block reason=" + reason);
        }
        blockAttached = false;
        blockFadingOut = false;
        blockWm = null;
        heldPkg = null;
        holdStartMs = 0L;
        BlockDismissListener listener = blockDismissListener;
        blockDismissListener = null;
        if (listener != null) {
            listener.onDismissed(reason);
        }
    }

    public void cleanup() {
        cleanupImmediate();
    }

    public void cleanupImmediate() {
        ++blockGen;
        cancelPendingBlockAttached();
        if (Looper.myLooper() == Looper.getMainLooper()) {
            hideBlockInternalImmediate("cleanup");
        } else {
            main.post(() -> hideBlockInternalImmediate("cleanup"));
        }
        hideDoomscrollOverlay();
        hideFloatingBubble();
    }

    private void closeBlockedApp() {
        if ((!blockAttached && fallbackView == null) || blockFadingOut) return;
        AppMonitorService svc = AppMonitorService.getInstance();
        String recentPkg = svc != null ? svc.getLastWindowEventPackage() : null;
        boolean shouldGoHome = heldPkg != null && heldPkg.equals(recentPkg);
        if (shouldGoHome) {
            boolean moved = false;
            AccessibilityService s = service != null ? service : svc;
            try {
                if (s != null) moved = s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
            } catch (Exception ignored) { }
            if (!moved) {
                try {
                    Intent home = new Intent(Intent.ACTION_MAIN);
                    home.addCategory(Intent.CATEGORY_HOME);
                    home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    appContext.startActivity(home);
                    moved = true;
                } catch (Exception ex) {
                    DebugLog.add("OVERLAY close-to-home failed exception=" + ex.getClass().getSimpleName());
                }
            }
            DebugLog.add("OVERLAY close requested recent=" + recentPkg + " home=" + moved);
        } else {
            DebugLog.add("OVERLAY close requested recent=" + recentPkg + " held=" + heldPkg + " home=skipped");
        }
        forceHideBlockOverlay("close");
    }
}