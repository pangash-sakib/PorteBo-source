package com.sakib.portebo.util;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.View;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import com.sakib.portebo.ui.ThemePaletteManager;
import java.util.WeakHashMap;

public final class Motion {

    // Durations (ms)
    public static final long PRESS_DOWN_MS = 100L;
    public static final long SWITCH_POP_UP_MS = 70L;
    public static final long PILL_SWEEP_EDGE_MS = 170L;
    public static final long PILL_SWEEP_TRAIL_DELAY_MS = 130L;
    public static final long PILL_SWEEP_TOTAL_MS = 300L;

    // Scales & offsets
    public static final float PRESS_SCALE = 0.95f;
    public static final float SWITCH_POP_SCALE = 1.12f;
    public static final float WHEEL_SETTLE_OFFSET_DP = 3f;
    public static final float PILL_GLOW_ELEVATION_DP = 4f;
    public static final int PILL_GLOW_ALPHA = 140;

    // Spring tokens
    // Damping 0.74 gives ~3.15% overshoot for press-release.
    public static final float PRESS_STIFFNESS = 480f;
    public static final float PRESS_DAMPING = 0.74f;
    public static final float SWITCH_STIFFNESS = 480f;
    public static final float SWITCH_DAMPING = 0.58f;
    public static final float SWIPE_STIFFNESS = 380f;
    public static final float SWIPE_DAMPING = 0.68f;
    public static final float SWIPE_ROTATION_DAMPING = 0.75f;
    public static final float WHEEL_STIFFNESS = 500f;
    public static final float WHEEL_DAMPING = 0.65f;

    // Interpolator tokens
    public static final Interpolator DECELERATE = new DecelerateInterpolator();
    public static final Interpolator ACCELERATE = new AccelerateInterpolator();
    public static final Interpolator FAST_OUT_SLOW_IN = new PathInterpolator(0.4f, 0f, 0.2f, 1f);
    public static final Interpolator EASE_OUT = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
    public static final Interpolator PRESS_OVERSHOOT = new OvershootInterpolator(1.6f);
    private static final Interpolator LINEAR = new LinearInterpolator();

    private static final int DARK_ON_ACCENT = 0xFF0F172A;

    private static final WeakHashMap<View, SpringAnimation[]> PRESS_SPRINGS = new WeakHashMap<>();
    private static final WeakHashMap<View, SpringAnimation[]> SWITCH_POPS = new WeakHashMap<>();
    private static final WeakHashMap<View, SpringAnimation[]> SWIPE_SPRINGS = new WeakHashMap<>();
    private static final WeakHashMap<View, SpringAnimation> WHEEL_SPRINGS = new WeakHashMap<>();
    private static final WeakHashMap<View, ValueAnimator> PILL_SWEEPS = new WeakHashMap<>();

    private Motion() { }

    public static GradientDrawable createFullAccentDrawable(@NonNull Context context, int cornerDp) {
        GradientDrawable drawable;
        if (ThemePaletteManager.isGradientMode(context)) {
            int c1 = ColorUtils.setAlphaComponent(ThemePaletteManager.resolvePrimaryColor(context), 255);
            int c2 = ColorUtils.setAlphaComponent(ThemePaletteManager.resolveSecondaryGradientColor(context), 255);
            drawable = new GradientDrawable(
                    ThemePaletteManager.getOrientation(ThemePaletteManager.getGradientAngle(context)),
                    new int[]{c1, c2}
            );
        } else {
            drawable = new GradientDrawable();
            drawable.setColor(ColorUtils.setAlphaComponent(ThemePaletteManager.resolvePrimaryColor(context), 255));
        }
        drawable.setCornerRadius(dpToPxF(context, cornerDp));
        return drawable;
    }

    public static int resolveOnAccentColor(@NonNull Context context) {
        int c1 = ColorUtils.setAlphaComponent(ThemePaletteManager.resolvePrimaryColor(context), 255);
        int c2 = ThemePaletteManager.isGradientMode(context)
                ? ColorUtils.setAlphaComponent(ThemePaletteManager.resolveSecondaryGradientColor(context), 255)
                : c1;
        double whiteMin = Math.min(
                ColorUtils.calculateContrast(Color.WHITE, c1),
                ColorUtils.calculateContrast(Color.WHITE, c2)
        );
        double slateMin = Math.min(
                ColorUtils.calculateContrast(DARK_ON_ACCENT, c1),
                ColorUtils.calculateContrast(DARK_ON_ACCENT, c2)
        );
        if (whiteMin >= 4.5d || whiteMin >= slateMin) {
            return Color.WHITE;
        }
        if (slateMin >= 4.5d) {
            return DARK_ON_ACCENT;
        }
        return Color.BLACK;
    }

    public static void applyAccentGlow(@NonNull View view, int accentColor) {
        int solid = ColorUtils.setAlphaComponent(accentColor, 255);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            int glow = ColorUtils.setAlphaComponent(solid, PILL_GLOW_ALPHA);
            view.setOutlineAmbientShadowColor(glow);
            view.setOutlineSpotShadowColor(glow);
        }
        view.setElevation(dpToPxF(view.getContext(), PILL_GLOW_ELEVATION_DP));
    }

    public static void configurePillIndicator(@Nullable View indicator, @NonNull Context context, int cornerDp) {
        if (indicator == null) return;
        float cornerPx = dpToPxF(context, cornerDp);
        GradientDrawable fill = createFullAccentDrawable(context, cornerDp);
        Drawable bg = indicator.getBackground();
        if (bg instanceof PillStretchDrawable) {
            ((PillStretchDrawable) bg).updateStyle(fill, cornerPx);
        } else {
            indicator.setBackground(new PillStretchDrawable(fill, cornerPx));
        }
        applyAccentGlow(indicator, ThemePaletteManager.resolvePrimaryColor(context));
        indicator.invalidateOutline();
        indicator.invalidate();
    }

    public static void snapPill(@Nullable View indicator, float leftPx, float rightPx) {
        if (indicator == null) return;
        cancelPillSweep(indicator);
        Drawable bg = indicator.getBackground();
        if (!(bg instanceof PillStretchDrawable)) return;
        PillStretchDrawable d = (PillStretchDrawable) bg;
        d.setSegment(leftPx, rightPx);
        indicator.invalidateOutline();
        indicator.invalidate();
    }

    public static void animatePillSweep(
            @Nullable View indicator,
            float targetLeft,
            float targetRight,
            boolean animate
    ) {
        if (indicator == null) return;
        Drawable bg = indicator.getBackground();
        if (!(bg instanceof PillStretchDrawable)) return;
        PillStretchDrawable d = (PillStretchDrawable) bg;

        float startLeft = d.leftPx;
        float startRight = d.rightPx;
        boolean hadPosition = d.hasPosition;
        cancelPillSweep(indicator);

        if (!animate || !hadPosition || !AnimUtils.areAnimationsEnabled(indicator.getContext())
                || (Math.abs(targetLeft - startLeft) < 0.5f && Math.abs(targetRight - startRight) < 0.5f)) {
            d.setSegment(targetLeft, targetRight);
            indicator.invalidateOutline();
            indicator.invalidate();
            return;
        }

        final boolean movingRight = (targetLeft + targetRight) >= (startLeft + startRight);
        ValueAnimator animator = ValueAnimator.ofFloat(0f, PILL_SWEEP_TOTAL_MS);
        animator.setDuration(PILL_SWEEP_TOTAL_MS);
        animator.setInterpolator(LINEAR);
        animator.addUpdateListener(anim -> {
            float elapsed = (float) anim.getAnimatedValue();
            float leadFrac = clamp01(elapsed / PILL_SWEEP_EDGE_MS);
            float trailFrac = clamp01((elapsed - PILL_SWEEP_TRAIL_DELAY_MS) / PILL_SWEEP_EDGE_MS);
            float leadT = DECELERATE.getInterpolation(leadFrac);
            float trailT = ACCELERATE.getInterpolation(trailFrac);
            float curLeft;
            float curRight;
            if (movingRight) {
                curRight = lerp(startRight, targetRight, leadT);
                curLeft = lerp(startLeft, targetLeft, trailT);
            } else {
                curLeft = lerp(startLeft, targetLeft, leadT);
                curRight = lerp(startRight, targetRight, trailT);
            }
            d.setSegment(curLeft, curRight);
            indicator.invalidateOutline();
            indicator.invalidate();
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (PILL_SWEEPS.get(indicator) == animation) {
                    PILL_SWEEPS.remove(indicator);
                }
                d.setSegment(targetLeft, targetRight);
                indicator.invalidateOutline();
                indicator.invalidate();
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                if (PILL_SWEEPS.get(indicator) == animation) {
                    PILL_SWEEPS.remove(indicator);
                }
            }
        });
        PILL_SWEEPS.put(indicator, animator);
        animator.start();
    }

    public static void cancelPillSweep(@Nullable View indicator) {
        if (indicator == null) return;
        ValueAnimator running = PILL_SWEEPS.remove(indicator);
        if (running != null) {
            running.cancel();
        }
        indicator.animate().cancel();
    }

    public static void springPressDown(@Nullable View view) {
        if (view == null) return;
        cancelPressSpring(view);
        view.animate().cancel();
        if (!AnimUtils.areAnimationsEnabled(view.getContext())) {
            view.setScaleX(1f);
            view.setScaleY(1f);
            return;
        }
        view.animate()
                .scaleX(PRESS_SCALE)
                .scaleY(PRESS_SCALE)
                .setDuration(PRESS_DOWN_MS)
                .setInterpolator(EASE_OUT)
                .start();
    }

    public static void springPressRelease(@Nullable View view) {
        springPressRelease(view, null);
    }

    public static void springPressRelease(@Nullable View view, @Nullable Runnable onEnd) {
        if (view == null) return;
        cancelPressSpring(view);
        view.animate().cancel();
        if (!AnimUtils.areAnimationsEnabled(view.getContext())) {
            view.setScaleX(1f);
            view.setScaleY(1f);
            if (onEnd != null) onEnd.run();
            return;
        }
        SpringAnimation sx = createSpring(view, DynamicAnimation.SCALE_X, 1f, PRESS_STIFFNESS, PRESS_DAMPING);
        SpringAnimation sy = createSpring(view, DynamicAnimation.SCALE_Y, 1f, PRESS_STIFFNESS, PRESS_DAMPING);
        SpringAnimation[] pair = new SpringAnimation[]{sx, sy};
        PRESS_SPRINGS.put(view, pair);
        sx.addEndListener((anim, canceled, value, velocity) -> {
            if (PRESS_SPRINGS.get(view) == pair) {
                PRESS_SPRINGS.remove(view);
            }
            if (!canceled && onEnd != null) {
                onEnd.run();
            }
        });
        sx.start();
        sy.start();
    }

    public static void cancelPressSpring(@Nullable View view) {
        if (view == null) return;
        SpringAnimation[] pair = PRESS_SPRINGS.remove(view);
        if (pair != null) {
            pair[0].cancel();
            pair[1].cancel();
        }
    }

    public static void playSwitchPop(@Nullable View sw) {
        if (sw == null) return;
        cancelSwitchPop(sw);
        sw.animate().cancel();
        if (!AnimUtils.areAnimationsEnabled(sw.getContext())) {
            sw.setScaleX(1f);
            sw.setScaleY(1f);
            return;
        }
        sw.animate()
                .scaleX(SWITCH_POP_SCALE)
                .scaleY(SWITCH_POP_SCALE)
                .setDuration(SWITCH_POP_UP_MS)
                .setInterpolator(DECELERATE)
                .withEndAction(() -> {
                    SpringAnimation sx = createSpring(sw, DynamicAnimation.SCALE_X, 1f, SWITCH_STIFFNESS, SWITCH_DAMPING);
                    SpringAnimation sy = createSpring(sw, DynamicAnimation.SCALE_Y, 1f, SWITCH_STIFFNESS, SWITCH_DAMPING);
                    SpringAnimation[] pair = new SpringAnimation[]{sx, sy};
                    SWITCH_POPS.put(sw, pair);
                    sx.addEndListener((anim, canceled, value, velocity) -> {
                        if (SWITCH_POPS.get(sw) == pair) {
                            SWITCH_POPS.remove(sw);
                        }
                    });
                    sx.start();
                    sy.start();
                })
                .start();
    }

    public static void cancelSwitchPop(@Nullable View sw) {
        if (sw == null) return;
        SpringAnimation[] pair = SWITCH_POPS.remove(sw);
        if (pair != null) {
            pair[0].cancel();
            pair[1].cancel();
        }
    }

    public static void springSwipeBack(@Nullable View itemView, float startTx, float startRotation) {
        if (itemView == null) return;
        cancelSwipeSpring(itemView);
        itemView.animate().cancel();
        if (!AnimUtils.areAnimationsEnabled(itemView.getContext())) {
            itemView.setTranslationX(0f);
            itemView.setRotation(0f);
            return;
        }
        itemView.setTranslationX(startTx);
        itemView.setRotation(startRotation);
        SpringAnimation tx = createSpring(itemView, DynamicAnimation.TRANSLATION_X, 0f, SWIPE_STIFFNESS, SWIPE_DAMPING);
        SpringAnimation rot = createSpring(itemView, DynamicAnimation.ROTATION, 0f, SWIPE_STIFFNESS, SWIPE_ROTATION_DAMPING);
        SpringAnimation[] pair = new SpringAnimation[]{tx, rot};
        SWIPE_SPRINGS.put(itemView, pair);
        tx.addEndListener((anim, canceled, value, velocity) -> {
            if (SWIPE_SPRINGS.get(itemView) == pair) {
                SWIPE_SPRINGS.remove(itemView);
            }
        });
        tx.start();
        rot.start();
    }

    public static void cancelSwipeSpring(@Nullable View itemView) {
        if (itemView == null) return;
        SpringAnimation[] pair = SWIPE_SPRINGS.remove(itemView);
        if (pair != null) {
            pair[0].cancel();
            pair[1].cancel();
        }
    }

    public static void playWheelSettle(@Nullable View view, float directionSign) {
        if (view == null) return;
        cancelWheelSettle(view);
        if (!AnimUtils.areAnimationsEnabled(view.getContext())) {
            view.setTranslationY(0f);
            return;
        }
        float offsetPx = directionSign * dpToPxF(view.getContext(), WHEEL_SETTLE_OFFSET_DP);
        view.setTranslationY(offsetPx);
        SpringAnimation ty = createSpring(view, DynamicAnimation.TRANSLATION_Y, 0f, WHEEL_STIFFNESS, WHEEL_DAMPING);
        WHEEL_SPRINGS.put(view, ty);
        ty.addEndListener((anim, canceled, value, velocity) -> {
            if (WHEEL_SPRINGS.get(view) == ty) {
                WHEEL_SPRINGS.remove(view);
            }
        });
        ty.start();
    }

    public static void cancelWheelSettle(@Nullable View view) {
        if (view == null) return;
        SpringAnimation running = WHEEL_SPRINGS.remove(view);
        if (running != null) {
            running.cancel();
        }
        view.setTranslationY(0f);
    }

    private static SpringAnimation createSpring(
            @NonNull View view,
            @NonNull DynamicAnimation.ViewProperty property,
            float finalPosition,
            float stiffness,
            float dampingRatio
    ) {
        SpringAnimation anim = new SpringAnimation(view, property, finalPosition);
        SpringForce force = anim.getSpring();
        force.setStiffness(stiffness);
        force.setDampingRatio(dampingRatio);
        return anim;
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float dpToPxF(@NonNull Context context, float dp) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                dp,
                context.getResources().getDisplayMetrics()
        );
    }

    public static final class PillStretchDrawable extends Drawable {
        private GradientDrawable fill;
        private float cornerRadiusPx;
        float leftPx;
        float rightPx;
        boolean hasPosition;

        PillStretchDrawable(@NonNull GradientDrawable fill, float cornerRadiusPx) {
            this.fill = fill;
            this.cornerRadiusPx = cornerRadiusPx;
        }

        void updateStyle(@NonNull GradientDrawable fill, float cornerRadiusPx) {
            this.fill = fill;
            this.cornerRadiusPx = cornerRadiusPx;
            invalidateSelf();
        }

        void setSegment(float leftPx, float rightPx) {
            this.leftPx = leftPx;
            this.rightPx = rightPx;
            this.hasPosition = true;
            invalidateSelf();
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (!hasPosition) return;
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 0 || h <= 0) return;
            int cl = Math.round(Math.max(0f, Math.min(w, leftPx)));
            int cr = Math.round(Math.max(cl, Math.min(w, rightPx)));
            if (cr <= cl) return;
            fill.setCornerRadius(cornerRadiusPx);
            fill.setBounds(cl, 0, cr, h);
            fill.draw(canvas);
        }

        @Override
        public void getOutline(@NonNull Outline outline) {
            if (!hasPosition) {
                outline.setEmpty();
                return;
            }
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            int cl = Math.round(Math.max(0f, Math.min(w, leftPx)));
            int cr = Math.round(Math.max(cl, Math.min(w, rightPx)));
            if (cr <= cl || h <= 0) {
                outline.setEmpty();
                return;
            }
            outline.setRoundRect(cl, 0, cr, h, cornerRadiusPx);
        }

        @Override
        public void setAlpha(int alpha) {
            fill.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            fill.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}