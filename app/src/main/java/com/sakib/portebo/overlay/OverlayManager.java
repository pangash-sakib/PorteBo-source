package com.sakib.portebo.overlay;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.DisplayCutout;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.Interpolator;
import android.view.animation.OvershootInterpolator;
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
    private static final long ISLAND_ENTER_MS = 300L;
    private static final long ISLAND_CONTENT_FADE_MS = 150L;
    private static final long ISLAND_CONTENT_DELAY_MS = 150L;
    private static final long ISLAND_EXIT_MS = 160L;
    private static final long ISLAND_EXIT_CONTENT_MS = 90L;
    private static final int ISLAND_PILL_WIDTH_DP = 120;
    private static final int ISLAND_PILL_HEIGHT_DP = 32;
    private static final int ISLAND_PILL_RADIUS_DP = 16;
    private static final int ISLAND_TOP_MARGIN_DP = 8;
    private static final int BLOCK_CARD_RADIUS_DP = 20;
    private static final Interpolator ISLAND_ENTER_INTERPOLATOR = new OvershootInterpolator(1.05f);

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
    private boolean doomscrollFadingOut;
    private ValueAnimator blockCornerAnimator;
    private ValueAnimator doomscrollCornerAnimator;
    private ValueAnimator blockBackdropAnimator;
    private ValueAnimator doomscrollBackdropAnimator;
    private int blockBackdropAlpha = -1;
    private int doomscrollBackdropAlpha = -1;
    private ViewTreeObserver.OnPreDrawListener blockPreDrawListener;
    private View blockPreDrawTarget;
    private ViewTreeObserver.OnPreDrawListener doomscrollPreDrawListener;
    private View doomscrollPreDrawTarget;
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
            cancelBlockAnimations();
            resetIslandViewState(blockView, R.id.overlayBlockCard, R.id.overlayBlockCardContent, blockCardRadiusPx());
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
        cancelBlockAnimations();
        View card = v.findViewById(R.id.overlayBlockCard);
        View content = v.findViewById(R.id.overlayBlockCardContent);
        if (card != null) {
            if (AnimUtils.areAnimationsEnabled(appContext)) {
                animateIslandIn(true, v, card, content, blockCardRadiusPx(), blockGen);
            } else {
                resetIslandViewState(v, R.id.overlayBlockCard, R.id.overlayBlockCardContent, blockCardRadiusPx());
                v.setAlpha(1f);
            }
            return;
        }
        v.animate().cancel();
        if (AnimUtils.areAnimationsEnabled(appContext)) {
            v.setAlpha(0f);
            v.animate().alpha(1f).setDuration(BLOCK_FADE_MS).start();
        } else {
            v.setAlpha(1f);
        }
    }

    private float blockCardRadiusPx() {
        return ThemePaletteManager.dpToPx(appContext, BLOCK_CARD_RADIUS_DP);
    }

    private float doomscrollCardRadiusPx() {
        return appContext.getResources().getDimension(R.dimen.radius_card_doomscroll);
    }

    private static void cancelViewAnimations(View v) {
        if (v == null) return;
        v.animate().setStartDelay(0L).withEndAction(null).cancel();
    }

    private static void fillCornerRadii(float[] out, float rx, float ry) {
        out[0] = rx;
        out[1] = ry;
        out[2] = rx;
        out[3] = ry;
        out[4] = rx;
        out[5] = ry;
        out[6] = rx;
        out[7] = ry;
    }

    private GradientDrawable getMutableCardBackground(View card) {
        if (card == null) return null;
        Drawable d = card.getBackground();
        if (!(d instanceof GradientDrawable)) return null;
        Drawable mutated = d.mutate();
        if (mutated != d) {
            card.setBackground(mutated);
        }
        return mutated instanceof GradientDrawable ? (GradientDrawable) mutated : null;
    }

    private Drawable getMutableBackdrop(View root) {
        if (root == null) return null;
        Drawable d = root.getBackground();
        if (d == null) return null;
        Drawable mutated = d.mutate();
        if (mutated != d) {
            root.setBackground(mutated);
        }
        return mutated;
    }

    private int getBackdropTargetAlpha(boolean isBlock, View root) {
        Drawable bg = getMutableBackdrop(root);
        if (bg == null) return 255;
        if (isBlock) {
            if (blockBackdropAlpha < 0) {
                blockBackdropAlpha = bg.getAlpha();
            }
            return blockBackdropAlpha;
        }
        if (doomscrollBackdropAlpha < 0) {
            doomscrollBackdropAlpha = bg.getAlpha();
        }
        return doomscrollBackdropAlpha;
    }

    private int resolveTopInsetPx(View root) {
        int inset = 0;
        if (root != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            WindowInsets wi = root.getRootWindowInsets();
            if (wi != null) {
                inset = Math.max(inset, wi.getSystemWindowInsetTop());
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    DisplayCutout cutout = wi.getDisplayCutout();
                    if (cutout != null) {
                        inset = Math.max(inset, cutout.getSafeInsetTop());
                    }
                }
            }
        }
        if (inset <= 0) {
            int resId = appContext.getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (resId > 0) {
                inset = appContext.getResources().getDimensionPixelSize(resId);
            }
        }
        return Math.max(0, inset);
    }

    private void cancelBlockAnimations() {
        if (blockPreDrawListener != null) {
            if (blockPreDrawTarget != null) {
                ViewTreeObserver vto = blockPreDrawTarget.getViewTreeObserver();
                if (vto != null && vto.isAlive()) {
                    vto.removeOnPreDrawListener(blockPreDrawListener);
                }
            }
            blockPreDrawListener = null;
            blockPreDrawTarget = null;
        }
        if (blockCornerAnimator != null) {
            ValueAnimator a = blockCornerAnimator;
            blockCornerAnimator = null;
            a.removeAllUpdateListeners();
            a.removeAllListeners();
            a.cancel();
        }
        if (blockBackdropAnimator != null) {
            ValueAnimator a = blockBackdropAnimator;
            blockBackdropAnimator = null;
            a.removeAllUpdateListeners();
            a.removeAllListeners();
            a.cancel();
        }
        cancelOverlayTreeAnimations(blockView, R.id.overlayBlockCard, R.id.overlayBlockCardContent);
        cancelViewAnimations(fallbackView);
    }

    private void cancelDoomscrollAnimations() {
        if (doomscrollPreDrawListener != null) {
            if (doomscrollPreDrawTarget != null) {
                ViewTreeObserver vto = doomscrollPreDrawTarget.getViewTreeObserver();
                if (vto != null && vto.isAlive()) {
                    vto.removeOnPreDrawListener(doomscrollPreDrawListener);
                }
            }
            doomscrollPreDrawListener = null;
            doomscrollPreDrawTarget = null;
        }
        if (doomscrollCornerAnimator != null) {
            ValueAnimator a = doomscrollCornerAnimator;
            doomscrollCornerAnimator = null;
            a.removeAllUpdateListeners();
            a.removeAllListeners();
            a.cancel();
        }
        if (doomscrollBackdropAnimator != null) {
            ValueAnimator a = doomscrollBackdropAnimator;
            doomscrollBackdropAnimator = null;
            a.removeAllUpdateListeners();
            a.removeAllListeners();
            a.cancel();
        }
        cancelOverlayTreeAnimations(doomscrollView, R.id.overlayDoomscrollCard, R.id.overlayDoomscrollCardContent);
    }

    private static void cancelOverlayTreeAnimations(View root, int cardId, int contentId) {
        if (root == null) return;
        cancelViewAnimations(root);
        View card = root.findViewById(cardId);
        cancelViewAnimations(card);
        View content = root.findViewById(contentId);
        cancelViewAnimations(content);
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View child = vg.getChildAt(i);
                if (child != card) {
                    cancelViewAnimations(child);
                }
            }
        }
    }

    private void resetIslandViewState(View root, int cardId, int contentId, float endRadiusPx) {
        if (root == null) return;
        root.setAlpha(1f);
        Drawable backdrop = getMutableBackdrop(root);
        if (backdrop != null) {
            backdrop.setAlpha(getBackdropTargetAlpha(cardId == R.id.overlayBlockCard, root));
        }
        View card = root.findViewById(cardId);
        View content = root.findViewById(contentId);
        if (card != null) {
            if (card.getWidth() > 0) {
                card.setPivotX(card.getWidth() / 2f);
                card.setPivotY(0f);
            }
            card.setScaleX(1f);
            card.setScaleY(1f);
            card.setTranslationY(0f);
            card.setAlpha(1f);
            GradientDrawable bg = getMutableCardBackground(card);
            if (bg != null) {
                bg.setCornerRadius(endRadiusPx);
            }
        }
        if (content != null) {
            content.setAlpha(1f);
        }
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View child = vg.getChildAt(i);
                if (child != card) {
                    child.setAlpha(1f);
                }
            }
        }
    }

    private void fadeOverlayChildren(View root, View card, View content, boolean fadeIn, long durationMs, long startDelayMs) {
        float targetAlpha = fadeIn ? 1f : 0f;
        float startAlpha = fadeIn ? 0f : 1f;
        Interpolator interp = fadeIn ? AnimUtils.DECELERATE : AnimUtils.ACCELERATE;
        if (content != null) {
            cancelViewAnimations(content);
            if (fadeIn) content.setAlpha(startAlpha);
            content.animate()
                    .alpha(targetAlpha)
                    .setStartDelay(startDelayMs)
                    .setDuration(durationMs)
                    .setInterpolator(interp)
                    .start();
        }
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View child = vg.getChildAt(i);
                if (child == card) continue;
                cancelViewAnimations(child);
                if (fadeIn) child.setAlpha(startAlpha);
                child.animate()
                        .alpha(targetAlpha)
                        .setStartDelay(startDelayMs)
                        .setDuration(durationMs)
                        .setInterpolator(interp)
                        .start();
            }
        }
    }

    private void animateIslandIn(
            final boolean isBlock,
            final View root,
            final View card,
            final View content,
            final float endRadiusPx,
            final int gen
    ) {
        root.setAlpha(1f);
        final Drawable backdrop = getMutableBackdrop(root);
        final int targetBackdropAlpha = getBackdropTargetAlpha(isBlock, root);
        if (backdrop != null) {
            backdrop.setAlpha(0);
        }
        card.setAlpha(0f);
        if (content != null) content.setAlpha(0f);
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View child = vg.getChildAt(i);
                if (child != card) child.setAlpha(0f);
            }
        }
        final ViewTreeObserver.OnPreDrawListener listener = new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                ViewTreeObserver vto = root.getViewTreeObserver();
                if (vto != null && vto.isAlive()) {
                    vto.removeOnPreDrawListener(this);
                }
                if (isBlock) {
                    if (blockPreDrawListener == this) {
                        blockPreDrawListener = null;
                        blockPreDrawTarget = null;
                    }
                    if (gen != blockGen || !blockAttached || blockFadingOut || root != blockView) {
                        return true;
                    }
                } else {
                    if (doomscrollPreDrawListener == this) {
                        doomscrollPreDrawListener = null;
                        doomscrollPreDrawTarget = null;
                    }
                    if (gen != doomscrollGen || !doomscrollAttached || doomscrollFadingOut || root != doomscrollView) {
                        return true;
                    }
                }
                int cardW = card.getWidth();
                int cardH = card.getHeight();
                if (cardW <= 0 || cardH <= 0) {
                    resetIslandViewState(
                            root,
                            isBlock ? R.id.overlayBlockCard : R.id.overlayDoomscrollCard,
                            isBlock ? R.id.overlayBlockCardContent : R.id.overlayDoomscrollCardContent,
                            endRadiusPx
                    );
                    return true;
                }
                float pillW = ThemePaletteManager.dpToPx(appContext, ISLAND_PILL_WIDTH_DP);
                float pillH = ThemePaletteManager.dpToPx(appContext, ISLAND_PILL_HEIGHT_DP);
                float pillRadiusPx = ThemePaletteManager.dpToPx(appContext, ISLAND_PILL_RADIUS_DP);
                float pillTopPx = resolveTopInsetPx(root) + ThemePaletteManager.dpToPx(appContext, ISLAND_TOP_MARGIN_DP);

                float startScaleX = Math.min(1f, Math.max(0.05f, pillW / cardW));
                float startScaleY = Math.min(1f, Math.max(0.05f, pillH / cardH));
                float startTranslationY = -(card.getTop() - pillTopPx);

                card.setPivotX(cardW / 2f);
                card.setPivotY(0f);
                card.setScaleX(startScaleX);
                card.setScaleY(startScaleY);
                card.setTranslationY(startTranslationY);
                card.setAlpha(1f);

                final GradientDrawable bg = getMutableCardBackground(card);
                final float[] radii = new float[8];
                if (bg != null) {
                    fillCornerRadii(radii, pillRadiusPx / startScaleX, pillRadiusPx / startScaleY);
                    bg.setCornerRadii(radii);
                }

                card.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .translationY(0f)
                        .setStartDelay(0L)
                        .setDuration(ISLAND_ENTER_MS)
                        .setInterpolator(ISLAND_ENTER_INTERPOLATOR)
                        .start();

                if (bg != null) {
                    final ValueAnimator cornerAnim = ValueAnimator.ofFloat(0f, 1f);
                    cornerAnim.setDuration(ISLAND_ENTER_MS);
                    cornerAnim.setInterpolator(ISLAND_ENTER_INTERPOLATOR);
                    cornerAnim.addUpdateListener(anim -> {
                        float t = (float) anim.getAnimatedValue();
                        float clampedT = Math.max(0f, Math.min(1f, t));
                        float curScaleX = Math.max(0.05f, card.getScaleX());
                        float curScaleY = Math.max(0.05f, card.getScaleY());
                        float visualRadius = pillRadiusPx + (endRadiusPx - pillRadiusPx) * clampedT;
                        fillCornerRadii(radii, visualRadius / curScaleX, visualRadius / curScaleY);
                        bg.setCornerRadii(radii);
                    });
                    cornerAnim.addListener(new AnimatorListenerAdapter() {
                        private boolean canceled;

                        @Override
                        public void onAnimationCancel(Animator animation) {
                            canceled = true;
                        }

                        @Override
                        public void onAnimationEnd(Animator animation) {
                            if (isBlock && blockCornerAnimator == animation) {
                                blockCornerAnimator = null;
                            } else if (!isBlock && doomscrollCornerAnimator == animation) {
                                doomscrollCornerAnimator = null;
                            }
                            if (!canceled) {
                                card.setScaleX(1f);
                                card.setScaleY(1f);
                                card.setTranslationY(0f);
                                bg.setCornerRadius(endRadiusPx);
                            }
                        }
                    });
                    if (isBlock) {
                        blockCornerAnimator = cornerAnim;
                    } else {
                        doomscrollCornerAnimator = cornerAnim;
                    }
                    cornerAnim.start();
                }

                if (backdrop != null) {
                    final ValueAnimator dimAnim = ValueAnimator.ofInt(0, targetBackdropAlpha);
                    dimAnim.setDuration(ISLAND_ENTER_MS);
                    dimAnim.setInterpolator(AnimUtils.DECELERATE);
                    dimAnim.addUpdateListener(anim -> backdrop.setAlpha((int) anim.getAnimatedValue()));
                    dimAnim.addListener(new AnimatorListenerAdapter() {
                        private boolean canceled;

                        @Override
                        public void onAnimationCancel(Animator animation) {
                            canceled = true;
                        }

                        @Override
                        public void onAnimationEnd(Animator animation) {
                            if (isBlock && blockBackdropAnimator == animation) {
                                blockBackdropAnimator = null;
                            } else if (!isBlock && doomscrollBackdropAnimator == animation) {
                                doomscrollBackdropAnimator = null;
                            }
                            if (!canceled) {
                                backdrop.setAlpha(targetBackdropAlpha);
                            }
                        }
                    });
                    if (isBlock) {
                        blockBackdropAnimator = dimAnim;
                    } else {
                        doomscrollBackdropAnimator = dimAnim;
                    }
                    dimAnim.start();
                }

                fadeOverlayChildren(root, card, content, true, ISLAND_CONTENT_FADE_MS, ISLAND_CONTENT_DELAY_MS);
                return true;
            }
        };
        if (isBlock) {
            blockPreDrawListener = listener;
            blockPreDrawTarget = root;
        } else {
            doomscrollPreDrawListener = listener;
            doomscrollPreDrawTarget = root;
        }
        root.getViewTreeObserver().addOnPreDrawListener(listener);
    }

    private void animateIslandOut(
            final boolean isBlock,
            final View root,
            final View card,
            final View content,
            final float startRadiusPx,
            final int gen,
            final Runnable onEnd
    ) {
        fadeOverlayChildren(root, card, content, false, ISLAND_EXIT_CONTENT_MS, 0L);

        final Drawable backdrop = getMutableBackdrop(root);
        if (backdrop != null) {
            final ValueAnimator dimAnim = ValueAnimator.ofInt(backdrop.getAlpha(), 0);
            dimAnim.setDuration(ISLAND_EXIT_MS);
            dimAnim.setInterpolator(AnimUtils.ACCELERATE);
            dimAnim.addUpdateListener(anim -> backdrop.setAlpha((int) anim.getAnimatedValue()));
            dimAnim.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (isBlock && blockBackdropAnimator == animation) {
                        blockBackdropAnimator = null;
                    } else if (!isBlock && doomscrollBackdropAnimator == animation) {
                        doomscrollBackdropAnimator = null;
                    }
                }
            });
            if (isBlock) {
                blockBackdropAnimator = dimAnim;
            } else {
                doomscrollBackdropAnimator = dimAnim;
            }
            dimAnim.start();
        }

        int cardW = card.getWidth();
        int cardH = card.getHeight();
        if (cardW > 0 && cardH > 0) {
            float pillW = ThemePaletteManager.dpToPx(appContext, ISLAND_PILL_WIDTH_DP);
            float pillH = ThemePaletteManager.dpToPx(appContext, ISLAND_PILL_HEIGHT_DP);
            float pillRadiusPx = ThemePaletteManager.dpToPx(appContext, ISLAND_PILL_RADIUS_DP);
            float pillTopPx = resolveTopInsetPx(root) + ThemePaletteManager.dpToPx(appContext, ISLAND_TOP_MARGIN_DP);

            float endScaleX = Math.min(1f, Math.max(0.05f, pillW / cardW));
            float endScaleY = Math.min(1f, Math.max(0.05f, pillH / cardH));
            float endTranslationY = -(card.getTop() - pillTopPx);

            card.setPivotX(cardW / 2f);
            card.setPivotY(0f);

            card.animate()
                    .scaleX(endScaleX)
                    .scaleY(endScaleY)
                    .translationY(endTranslationY)
                    .alpha(0f)
                    .setStartDelay(0L)
                    .setDuration(ISLAND_EXIT_MS)
                    .setInterpolator(AnimUtils.ACCELERATE)
                    .withEndAction(() -> {
                        if (isBlock) {
                            if (gen == blockGen || blockFadingOut) {
                                onEnd.run();
                            }
                        } else if (gen == doomscrollGen) {
                            onEnd.run();
                        }
                    })
                    .start();

            final GradientDrawable bg = getMutableCardBackground(card);
            if (bg != null) {
                final float[] radii = new float[8];
                final ValueAnimator cornerAnim = ValueAnimator.ofFloat(0f, 1f);
                cornerAnim.setDuration(ISLAND_EXIT_MS);
                cornerAnim.setInterpolator(AnimUtils.ACCELERATE);
                cornerAnim.addUpdateListener(anim -> {
                    float t = Math.max(0f, Math.min(1f, (float) anim.getAnimatedValue()));
                    float curScaleX = Math.max(0.05f, card.getScaleX());
                    float curScaleY = Math.max(0.05f, card.getScaleY());
                    float visualRadius = startRadiusPx + (pillRadiusPx - startRadiusPx) * t;
                    fillCornerRadii(radii, visualRadius / curScaleX, visualRadius / curScaleY);
                    bg.setCornerRadii(radii);
                });
                cornerAnim.addListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        if (isBlock && blockCornerAnimator == animation) {
                            blockCornerAnimator = null;
                        } else if (!isBlock && doomscrollCornerAnimator == animation) {
                            doomscrollCornerAnimator = null;
                        }
                    }
                });
                if (isBlock) {
                    blockCornerAnimator = cornerAnim;
                } else {
                    doomscrollCornerAnimator = cornerAnim;
                }
                cornerAnim.start();
            }
            return;
        }

        root.animate()
                .alpha(0f)
                .setStartDelay(0L)
                .setDuration(ISLAND_EXIT_MS)
                .setInterpolator(AnimUtils.ACCELERATE)
                .withEndAction(() -> {
                    if (isBlock) {
                        if (gen == blockGen || blockFadingOut) {
                            onEnd.run();
                        }
                    } else if (gen == doomscrollGen) {
                        onEnd.run();
                    }
                })
                .start();
    }

    private void animateDoomscrollIn(View root) {
        if (root == null) return;
        cancelDoomscrollAnimations();
        View card = root.findViewById(R.id.overlayDoomscrollCard);
        View content = root.findViewById(R.id.overlayDoomscrollCardContent);
        if (card != null && AnimUtils.areAnimationsEnabled(appContext)) {
            animateIslandIn(false, root, card, content, doomscrollCardRadiusPx(), doomscrollGen);
        } else {
            resetIslandViewState(root, R.id.overlayDoomscrollCard, R.id.overlayDoomscrollCardContent, doomscrollCardRadiusPx());
            root.setAlpha(1f);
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
        cancelDoomscrollAnimations();
        doomscrollFadingOut = false;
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
                resetIslandViewState(doomscrollView, R.id.overlayDoomscrollCard, R.id.overlayDoomscrollCardContent, doomscrollCardRadiusPx());
                doomscrollView.setAlpha(1f);
                return;
            }
            resetIslandViewState(doomscrollView, R.id.overlayDoomscrollCard, R.id.overlayDoomscrollCardContent, doomscrollCardRadiusPx());
            doomscrollView.setAlpha(1f);
            doomscrollAttached = false;
            WindowManager swm = serviceWm();
            if (swm != null) {
                try {
                    swm.addView(doomscrollView, overlayWindowParams(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY));
                    doomscrollWm = swm;
                    doomscrollAttached = true;
                    animateDoomscrollIn(doomscrollView);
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
            animateDoomscrollIn(doomscrollView);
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
                hideDoomscrollWithExit(gen);
            }
        });
    }

    private void hideDoomscrollWithExit(int gen) {
        cancelCooldownTicker();
        cancelDoomscrollAnimations();
        if (doomscrollView == null || (!doomscrollAttached && !doomscrollView.isAttachedToWindow())) {
            hideDoomscrollInternal();
            return;
        }
        if (doomscrollFadingOut) {
            return;
        }
        if (!AnimUtils.areAnimationsEnabled(appContext)) {
            hideDoomscrollInternal();
            return;
        }
        View card = doomscrollView.findViewById(R.id.overlayDoomscrollCard);
        View content = doomscrollView.findViewById(R.id.overlayDoomscrollCardContent);
        if (card == null) {
            hideDoomscrollInternal();
            return;
        }
        doomscrollFadingOut = true;
        animateIslandOut(
                false,
                doomscrollView,
                card,
                content,
                doomscrollCardRadiusPx(),
                gen,
                this::hideDoomscrollInternal
        );
    }

    private void hideDoomscrollInternal() {
        cancelCooldownTicker();
        cancelDoomscrollAnimations();
        if (doomscrollView != null) {
            resetIslandViewState(doomscrollView, R.id.overlayDoomscrollCard, R.id.overlayDoomscrollCardContent, doomscrollCardRadiusPx());
            doomscrollView.setAlpha(1f);
            if (doomscrollAttached || doomscrollView.isAttachedToWindow()) {
                try {
                    if (doomscrollWm != null) doomscrollWm.removeViewImmediate(doomscrollView);
                } catch (Exception ignored) { }
            }
        }
        doomscrollAttached = false;
        doomscrollFadingOut = false;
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
        showFloatingTimerBubble(app, "show");
    }

    public void showFloatingTimerBubble(AppItem app, String reason) {
        final int gen = ++bubbleGen;
        final String safeReason = reason == null ? "show" : reason;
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
                DebugLog.add("BUBBLE state=shown reason=" + safeReason);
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
        hideFloatingBubble("hide");
    }

    public void hideFloatingBubble(String reason) {
        final int gen = ++bubbleGen;
        final String safeReason = reason == null ? "hide" : reason;
        main.post(() -> {
            if (gen != bubbleGen) return;
            if (bubble != null) {
                try {
                    if (bubbleWm != null) bubbleWm.removeViewImmediate(bubble);
                } catch (Exception ignored) { }
                bubble = null;
                bubbleWm = null;
                bubbleParams = null;
                DebugLog.add("BUBBLE state=hidden reason=" + safeReason);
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
            cancelBlockAnimations();
            View card = activeView == blockView ? activeView.findViewById(R.id.overlayBlockCard) : null;
            View content = activeView == blockView ? activeView.findViewById(R.id.overlayBlockCardContent) : null;
            if (card != null) {
                animateIslandOut(
                        true,
                        activeView,
                        card,
                        content,
                        blockCardRadiusPx(),
                        gen,
                        () -> removeBlockViewsNow(reason)
                );
            } else {
                activeView.animate()
                        .alpha(0f)
                        .setStartDelay(0L)
                        .setDuration(BLOCK_FADE_MS)
                        .withEndAction(() -> {
                            if (gen == blockGen || blockFadingOut) {
                                removeBlockViewsNow(reason);
                            }
                        })
                        .start();
            }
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
        cancelBlockAnimations();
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
            resetIslandViewState(blockView, R.id.overlayBlockCard, R.id.overlayBlockCardContent, blockCardRadiusPx());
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
        ++doomscrollGen;
        cancelPendingBlockAttached();
        if (Looper.myLooper() == Looper.getMainLooper()) {
            hideBlockInternalImmediate("cleanup");
            hideDoomscrollInternal();
        } else {
            main.post(() -> {
                hideBlockInternalImmediate("cleanup");
                hideDoomscrollInternal();
            });
        }
        hideFloatingBubble("cleanup");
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