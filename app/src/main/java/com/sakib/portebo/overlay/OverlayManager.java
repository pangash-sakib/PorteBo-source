package com.sakib.portebo.overlay;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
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
import com.sakib.portebo.util.BengaliDateFormat;
import java.util.Locale;

public final class OverlayManager {
    public enum OverlayState { NONE, BUBBLE, BLOCK, DOOMSCROLL }

    private static OverlayManager instance;
    private final Context appContext;
    private final AccessibilityService service;
    private final Handler main = new Handler(Looper.getMainLooper());
    private View blockView, fallbackView, bubble, doomscrollView;
    private WindowManager blockWm, bubbleWm, doomscrollWm;
    private WindowManager.LayoutParams bubbleParams;
    private boolean blockAttached;
    private boolean doomscrollAttached;
    private OverlayState state = OverlayState.NONE;

    private int blockGen = 0;
    private int doomscrollGen = 0;
    private int bubbleGen = 0;
    private Runnable delayedBlockHide;
    private Runnable cooldownTicker;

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

    private WindowManager.LayoutParams blockParams(int type) {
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

    private WindowManager.LayoutParams modalOverlayParams(int type) {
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

    public void showBlacklistOverlay(String name, String warning, Runnable attached) {
        final int dGen = ++doomscrollGen;
        final int bGen = ++blockGen;
        main.post(() -> {
            if (dGen == doomscrollGen) {
                hideDoomscrollInternal();
            }
            if (bGen == blockGen) {
                showBlockOnMain(name, warning, attached);
            }
        });
    }

    private void showBlockOnMain(String name, String warning, Runnable attached) {
        cancelDelayedBlockHide();
        try {
            if (blockView == null) {
                ContextThemeWrapper themed = new ContextThemeWrapper(
                        service != null ? service : appContext,
                        ThemePaletteManager.getSelectedThemeStyle(appContext)
                );
                blockView = LayoutInflater.from(themed).inflate(R.layout.overlay_fake_battery, null);
            }
            blockView.setClickable(true);
            blockView.setFocusable(false);
            setBlockText(blockView, name, warning);
            if (blockAttached) {
                View target = fallbackView != null ? fallbackView : blockView;
                if (attached != null && target != null) target.post(attached);
                return;
            }
            WindowManager swm = serviceWm();
            if (swm != null) {
                try {
                    swm.addView(blockView, blockParams(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY));
                    blockWm = swm;
                    markAttached(name, attached);
                    return;
                } catch (WindowManager.BadTokenException | SecurityException | IllegalStateException ex) {
                    DebugLog.add("OVERLAY accessibility add failed package=" + name
                            + " lockdown=" + (LockdownManager.isLockdownActive(appContext) ? "yes" : "no")
                            + " exception=" + ex.getClass().getSimpleName() + ": " + ex.getMessage());
                }
            }
            try {
                WindowManager awm = appWm();
                awm.addView(blockView, blockParams(appWindowType()));
                blockWm = awm;
                markAttached(name, attached);
                return;
            } catch (WindowManager.BadTokenException | SecurityException | IllegalStateException ex) {
                DebugLog.add("OVERLAY app-window add failed package=" + name
                        + " lockdown=" + (LockdownManager.isLockdownActive(appContext) ? "yes" : "no")
                        + " exception=" + ex.getClass().getSimpleName() + ": " + ex.getMessage());
            }
            showProgrammaticFallback(name, warning, attached);
        } catch (Exception ex) {
            DebugLog.add("OVERLAY inflate/setup failed package=" + name
                    + " exception=" + ex.getClass().getSimpleName() + ": " + ex.getMessage());
            showProgrammaticFallback(name, warning, attached);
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

    private void markAttached(String name, Runnable attached) {
        blockAttached = true;
        state = OverlayState.BLOCK;
        DebugLog.add("OVERLAY attached package=" + name
                + " lockdown=" + (LockdownManager.isLockdownActive(appContext) ? "yes" : "no"));
        if (attached != null && blockView != null) blockView.post(attached);
    }

    private void showProgrammaticFallback(String name, String warning, Runnable attached) {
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
            title.setText(LanguageManager.text(appContext, "Blocked: " + name, name + " এখন Block করা") + "\n\n" + warning);
            title.setTextColor(0xFFFFFFFF);
            title.setTextSize(19f);
            title.setGravity(Gravity.CENTER);
            root.addView(title);
            MaterialButton close = new MaterialButton(themed);
            close.setText(LanguageManager.text(appContext, "Close", "বন্ধ করো"));
            close.setTextColor(0xFFFFFFFF);
            ThemePaletteManager.applyAccentBackground(close, 14);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, ThemePaletteManager.dpToPx(appContext, 50));
            lp.topMargin = ThemePaletteManager.dpToPx(appContext, 20);
            close.setOnClickListener(v -> closeBlockedApp());
            root.addView(close, lp);
            WindowManager wm = appWm();
            wm.addView(root, blockParams(appWindowType()));
            fallbackView = root;
            blockWm = wm;
            blockAttached = true;
            state = OverlayState.BLOCK;
            DebugLog.add("OVERLAY programmatic fallback attached package=" + name
                    + " lockdown=" + (LockdownManager.isLockdownActive(appContext) ? "yes" : "no"));
            if (attached != null) root.post(attached);
        } catch (Exception ex) {
            DebugLog.add("OVERLAY fallback failed package=" + name
                    + " exception=" + ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
    }

    public void showGreylistExpiredOverlay(String name, String warning, Runnable attached) {
        String label = LanguageManager.text(appContext, name + " (Time up)", name + " (টাইম শেষ)");
        showBlacklistOverlay(label, warning, attached);
    }

    public void showGreylistExpiredOverlay(String name, String warning) {
        showGreylistExpiredOverlay(name, warning, null);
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
            if (doomscrollView == null || (!doomscrollAttached && doomscrollView.isAttachedToWindow())) {
                ContextThemeWrapper themed = new ContextThemeWrapper(
                        service != null ? service : appContext,
                        ThemePaletteManager.getSelectedThemeStyle(appContext)
                );
                doomscrollView = LayoutInflater.from(themed).inflate(R.layout.overlay_doomscroll_check, null);
            }
            doomscrollView.setClickable(true);
            doomscrollView.setFocusable(false);
            bindDoomscrollView(doomscrollView, appName, remainingSeconds, remainingNoSkips, cooldownSecondsLeft, question, onYes, onNo);
            if (doomscrollAttached && doomscrollView.isAttachedToWindow()) {
                return;
            }
            doomscrollAttached = false;
            WindowManager swm = serviceWm();
            if (swm != null) {
                try {
                    swm.addView(doomscrollView, modalOverlayParams(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY));
                    doomscrollWm = swm;
                    doomscrollAttached = true;
                    state = OverlayState.DOOMSCROLL;
                    DebugLog.add("DOOMSCROLL overlay attached app=" + appName + " cooldown=" + cooldownSecondsLeft + "s noLeft=" + remainingNoSkips);
                    return;
                } catch (WindowManager.BadTokenException | SecurityException | IllegalStateException ex) {
                    DebugLog.add("DOOMSCROLL accessibility add failed exception=" + ex.getClass().getSimpleName());
                }
            }
            WindowManager awm = appWm();
            awm.addView(doomscrollView, modalOverlayParams(appWindowType()));
            doomscrollWm = awm;
            doomscrollAttached = true;
            state = OverlayState.DOOMSCROLL;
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
        if (state == OverlayState.DOOMSCROLL) {
            state = bubble != null ? OverlayState.BUBBLE : OverlayState.NONE;
        }
    }

    public boolean isDoomscrollVisible() {
        return doomscrollAttached && doomscrollView != null && doomscrollView.isAttachedToWindow();
    }

    public boolean isFloatingBubbleVisible() {
        return bubble != null && bubble.isAttachedToWindow();
    }

    public void showFloatingTimerBubble(AppItem app) {
        final int gen = ++bubbleGen;
        main.post(() -> {
            if (gen != bubbleGen) return;
            if (bubble != null && bubble.isAttachedToWindow()) {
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
                if (!doomscrollAttached && !blockAttached) state = OverlayState.BUBBLE;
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
                if (state == OverlayState.BUBBLE) state = OverlayState.NONE;
            }
        });
    }

    public void hideBlockOverlay() {
        final int gen = ++blockGen;
        cancelDelayedBlockHide();
        main.post(() -> {
            if (gen == blockGen) {
                hideBlockInternal();
            }
        });
    }

    private void hideBlockInternal() {
        if (fallbackView != null) {
            try {
                if (blockWm != null) blockWm.removeViewImmediate(fallbackView);
            } catch (Exception ignored) { }
            fallbackView = null;
        }
        if (blockAttached && blockView != null) {
            try {
                if (blockWm != null) blockWm.removeViewImmediate(blockView);
            } catch (Exception ignored) { }
            blockAttached = false;
        }
        blockWm = null;
        if (state == OverlayState.BLOCK) state = OverlayState.NONE;
    }

    private void cancelDelayedBlockHide() {
        if (delayedBlockHide != null) {
            main.removeCallbacks(delayedBlockHide);
            delayedBlockHide = null;
        }
    }

    public void cleanup() {
        hideBlockOverlay();
        hideDoomscrollOverlay();
        hideFloatingBubble();
    }

    private void closeBlockedApp() {
        boolean moved = false;
        try {
            if (service != null) moved = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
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
        if (moved) {
            DebugLog.add("OVERLAY close requested; moved to launcher");
            cancelDelayedBlockHide();
            final int gen = blockGen;
            delayedBlockHide = () -> {
                if (gen == blockGen) {
                    hideBlockInternal();
                }
            };
            main.postDelayed(delayedBlockHide, 350L);
        } else {
            DebugLog.add("OVERLAY close could not open launcher");
        }
    }
}