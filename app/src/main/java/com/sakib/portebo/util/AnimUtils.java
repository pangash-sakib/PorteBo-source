package com.sakib.portebo.util;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

public class AnimUtils {
    private static final Interpolator EASE_OUT = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
    private static final float PRESS_SCALE = 0.97f;
    private static final long PRESS_DOWN_MS = 120L;
    private static final long PRESS_UP_MS = 140L;
    private static final long DIALOG_ENTER_MS = 220L;
    private static final long SLIDE_UP_MS = 220L;
    private static final long MIN_DURATION_MS = 120L;
    private static final long MAX_DURATION_MS = 350L;

    public static boolean areAnimationsEnabled(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) {
            return false;
        }
        if (context == null) return false;
        try {
            float scale = Settings.Global.getFloat(
                    context.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1.0f
            );
            return scale > 0.05f;
        } catch (Exception e) {
            return true;
        }
    }

    public static void shake(View view) {
        if (view == null) return;
        if (!areAnimationsEnabled(view.getContext())) {
            view.setRotation(0f);
            return;
        }
        view.animate().cancel();
        view.animate()
                .rotation(-12f)
                .setDuration(55L)
                .setInterpolator(EASE_OUT)
                .withEndAction(() -> view.animate()
                        .rotation(12f)
                        .setDuration(55L)
                        .setInterpolator(EASE_OUT)
                        .withEndAction(() -> view.animate()
                                .rotation(-6f)
                                .setDuration(45L)
                                .setInterpolator(EASE_OUT)
                                .withEndAction(() -> view.animate()
                                        .rotation(0f)
                                        .setDuration(45L)
                                        .setInterpolator(EASE_OUT)
                                        .start())
                                .start())
                        .start())
                .start();
    }

    public static void attachPress(View... views) {
        if (views == null) return;
        for (View view : views) {
            if (view != null) {
                attachPress(view, view);
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    public static void attachPress(View touchView, View animateView) {
        if (touchView == null || animateView == null) return;
        touchView.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                if (v.isEnabled() && areAnimationsEnabled(animateView.getContext())) {
                    animateView.animate().cancel();
                    animateView.animate()
                            .scaleX(PRESS_SCALE)
                            .scaleY(PRESS_SCALE)
                            .setDuration(PRESS_DOWN_MS)
                            .setInterpolator(EASE_OUT)
                            .start();
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                animateView.animate().cancel();
                if (areAnimationsEnabled(animateView.getContext())) {
                    animateView.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(PRESS_UP_MS)
                            .setInterpolator(EASE_OUT)
                            .start();
                } else {
                    animateView.setScaleX(1f);
                    animateView.setScaleY(1f);
                }
            }
            return false;
        });
    }

    public static void pressFeedback(View view, Runnable onEnd) {
        if (view == null) return;
        if (!areAnimationsEnabled(view.getContext())) {
            view.setScaleX(1f);
            view.setScaleY(1f);
            if (onEnd != null) onEnd.run();
            return;
        }
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        view.animate().cancel();
        view.animate()
                .scaleX(PRESS_SCALE)
                .scaleY(PRESS_SCALE)
                .setDuration(PRESS_DOWN_MS)
                .setInterpolator(EASE_OUT)
                .withEndAction(() -> view.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(PRESS_UP_MS)
                        .setInterpolator(EASE_OUT)
                        .withEndAction(() -> {
                            if (onEnd != null) onEnd.run();
                        })
                        .start())
                .start();
    }

    public static void animateX(View view, float targetX, long durationMs) {
        if (view == null) return;
        view.animate().cancel();
        if (!areAnimationsEnabled(view.getContext())) {
            view.setTranslationX(targetX);
            return;
        }
        view.animate()
                .translationX(targetX)
                .setDuration(clampDuration(durationMs))
                .setInterpolator(EASE_OUT)
                .start();
    }

    public static void prepareDialogEntrance(Window window, Context context) {
        if (window == null) return;
        window.setWindowAnimations(0);
        View decor = window.getDecorView();
        if (decor == null || decor.isAttachedToWindow()) return;
        if (!areAnimationsEnabled(context)) {
            decor.setAlpha(1f);
            decor.setScaleX(1f);
            decor.setScaleY(1f);
            return;
        }
        decor.setAlpha(0f);
        decor.setScaleX(0.95f);
        decor.setScaleY(0.95f);
        decor.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                ViewTreeObserver vto = decor.getViewTreeObserver();
                if (vto.isAlive()) {
                    vto.removeOnPreDrawListener(this);
                }
                decor.setPivotX(decor.getWidth() * 0.5f);
                decor.setPivotY(decor.getHeight() * 0.5f);
                decor.animate()
                        .alpha(1f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(DIALOG_ENTER_MS)
                        .setInterpolator(EASE_OUT)
                        .start();
                return true;
            }
        });
    }

    public static void fadeInSlideUp(View view, int delayMs) {
        if (view == null) return;
        if (!areAnimationsEnabled(view.getContext())) {
            view.setAlpha(1f);
            view.setTranslationY(0f);
            return;
        }
        view.animate().cancel();
        view.setAlpha(0f);
        view.setTranslationY(12f);
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(Math.max(0, Math.min(120, delayMs)))
                .setDuration(SLIDE_UP_MS)
                .setInterpolator(EASE_OUT)
                .start();
    }

    private static long clampDuration(long ms) {
        return Math.max(MIN_DURATION_MS, Math.min(MAX_DURATION_MS, ms));
    }
}