package com.sakib.portebo.util;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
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
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import com.sakib.portebo.R;
import com.sakib.portebo.ui.ThemeColors;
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
    private static final int PILL_SOFT_ALPHA_DARK = 46;   // ~18% in dark / Eye Comfort
    private static final int PILL_SOFT_ALPHA_LIGHT = 36;  // ~14% in light
    private static final float PILL_UNDERLINE_HEIGHT_DP = 3f;
    private static final float PILL_UNDERLINE_GAP_DP = 7f;
    private static final float PILL_GLOW_STEP_1_DP = 2f;
    private static final float PILL_GLOW_STEP_2_DP = 4f;
    private static final float PILL_GLOW_STEP_3_DP = 6f;
    private static final int PILL_GLOW_ALPHA_INNER = 71;  // ~28%
    private static final int PILL_GLOW_ALPHA_MID = 41;    // ~16%
    private static final int PILL_GLOW_ALPHA_OUTER = 20;  // ~8%
    private static final float PILL_GLOW_MAX_HEIGHT_FRACTION = 0.28f;
    private static final int PAPER_TEXT_PRIMARY = 0xFFF5F3F0;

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
        if (ThemePaletteManager.isPaletteActive(context)) {
            return ThemePaletteManager.resolveAccentOnFillColor(context);
        }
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

    public static int resolvePillSelectedTextColor(@NonNull Context context) {
        return ThemeColors.get(context, R.color.text_primary);
    }

    public static PillStretchDrawable createSoftPillDrawable(@NonNull Context context, int cornerDp) {
        return buildPillDrawable(context, cornerDp, true);
    }

    private static PillStretchDrawable buildPillDrawable(@NonNull Context context, int cornerDp, boolean fillBounds) {
        boolean isDark = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        boolean gradient = ThemePaletteManager.isGradientMode(context);
        int c1 = ColorUtils.setAlphaComponent(ThemePaletteManager.resolvePrimaryColor(context), 255);
        int c2 = gradient
                ? ColorUtils.setAlphaComponent(ThemePaletteManager.resolveSecondaryGradientColor(context), 255)
                : c1;
        GradientDrawable.Orientation orient =
                ThemePaletteManager.getOrientation(ThemePaletteManager.getGradientAngle(context));
        float strongRatio = isDark
                ? PillStretchDrawable.SOFT_PILL_ALPHA_STRONG_DARK
                : PillStretchDrawable.SOFT_PILL_ALPHA_STRONG_LIGHT;
        int softAlpha = Math.round(strongRatio * 255f);
        float borderStrokePx = dpToPxF(context, PillStretchDrawable.PILL_STRONG_BORDER_DP);
        int borderOverride = ThemePaletteManager.isPaletteAccentLowContrast(context)
                ? ThemePaletteManager.resolveAccentTextColor(context) : 0;
        float cornerPx = dpToPxF(context, cornerDp);
        float underlinePx = dpToPxF(context, PILL_UNDERLINE_HEIGHT_DP);
        float g1 = dpToPxF(context, PILL_GLOW_STEP_1_DP);
        float g2 = dpToPxF(context, PILL_GLOW_STEP_2_DP);
        float g3 = dpToPxF(context, PILL_GLOW_STEP_3_DP);
        PillStretchDrawable d = new PillStretchDrawable(
                c1, c2, gradient, orient, softAlpha, cornerPx, underlinePx, g1, g2, g3,
                fillBounds, false, 0f, 0f, 0f, 0f, 0f, borderStrokePx);
        d.setPaletteOverrides(borderOverride, 0);
        return d;
    }

    public static void applyAccentGlow(@NonNull View view, int accentColor) {
        view.setElevation(0f);
        view.setTranslationZ(0f);
    }

    public static void configurePillIndicator(@Nullable View indicator, @NonNull Context context, int cornerDp) {
        configurePillIndicator(indicator, context, cornerDp, false, 0f, 0f);
    }

    public static void configurePillIndicator(
            @Nullable View indicator,
            @NonNull Context context,
            int cornerDp,
            boolean withUnderline,
            float containerCornerDp,
            float containerPadHDp
    ) {
        if (indicator == null) return;
        boolean isDark = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        boolean gradient = ThemePaletteManager.isGradientMode(context);
        int c1 = ColorUtils.setAlphaComponent(ThemePaletteManager.resolvePrimaryColor(context), 255);
        int c2 = gradient
                ? ColorUtils.setAlphaComponent(ThemePaletteManager.resolveSecondaryGradientColor(context), 255)
                : c1;
        GradientDrawable.Orientation orient =
                ThemePaletteManager.getOrientation(ThemePaletteManager.getGradientAngle(context));
        float softRatio = withUnderline
                ? (isDark ? PillStretchDrawable.SOFT_PILL_ALPHA_WITH_BEAM_DARK : PillStretchDrawable.SOFT_PILL_ALPHA_WITH_BEAM_LIGHT)
                : (isDark ? PillStretchDrawable.SOFT_PILL_ALPHA_STRONG_DARK : PillStretchDrawable.SOFT_PILL_ALPHA_STRONG_LIGHT);
        int softAlpha = Math.round(softRatio * 255f);
        float borderStrokePx = withUnderline ? 0f : dpToPxF(context, PillStretchDrawable.PILL_STRONG_BORDER_DP);
        float cornerPx = dpToPxF(context, cornerDp);
        float underlinePx = dpToPxF(context, PILL_UNDERLINE_HEIGHT_DP);
        float g1 = dpToPxF(context, PILL_GLOW_STEP_1_DP);
        float g2 = dpToPxF(context, PILL_GLOW_STEP_2_DP);
        float g3 = dpToPxF(context, PILL_GLOW_STEP_3_DP);
        float pillInsetPx = withUnderline ? dpToPxF(context, PILL_UNDERLINE_GAP_DP) : 0f;
        float containerCornerPx = withUnderline ? dpToPxF(context, containerCornerDp) : 0f;
        float containerPadHPx = withUnderline ? dpToPxF(context, containerPadHDp) : 0f;
        boolean isEyeComfort = isDark && ThemePaletteManager.isEyeComfortEnabled(context);
        float beamBottomAlpha = isEyeComfort
                ? PillStretchDrawable.BEAM_BOTTOM_ALPHA_EYE_COMFORT
                : (isDark ? PillStretchDrawable.BEAM_BOTTOM_ALPHA_DARK : PillStretchDrawable.BEAM_BOTTOM_ALPHA_LIGHT);
        float lineThicknessPx = withUnderline ? dpToPxF(context, PillStretchDrawable.LINE_THICKNESS_DP) : underlinePx;
        float minLineWidthPx = withUnderline ? dpToPxF(context, PillStretchDrawable.BEAM_MIN_LINE_WIDTH_DP) : 0f;
        Drawable bg = indicator.getBackground();
        boolean lowContrast = ThemePaletteManager.isPaletteAccentLowContrast(context);
        int borderOverride = (!withUnderline && lowContrast)
                ? ThemePaletteManager.resolveAccentTextColor(context) : 0;
        int lineOverride = (withUnderline && lowContrast)
                ? ThemePaletteManager.resolveAccentTextColor(context) : 0;
        PillStretchDrawable d;
        if (bg instanceof PillStretchDrawable) {
            d = (PillStretchDrawable) bg;
            d.updateStyle(
                    c1, c2, gradient, orient, softAlpha, cornerPx, lineThicknessPx, g1, g2, g3,
                    withUnderline, pillInsetPx, containerCornerPx, containerPadHPx,
                    beamBottomAlpha, minLineWidthPx, borderStrokePx);
        } else {
            d = new PillStretchDrawable(
                    c1, c2, gradient, orient, softAlpha, cornerPx, lineThicknessPx, g1, g2, g3,
                    false, withUnderline, pillInsetPx, containerCornerPx, containerPadHPx,
                    beamBottomAlpha, minLineWidthPx, borderStrokePx);
            indicator.setBackground(d);
        }
        d.setPaletteOverrides(borderOverride, lineOverride);
        indicator.setElevation(0f);
        indicator.setTranslationZ(0f);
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
        private static final float LINE_THICKNESS_DP = 3f;
        private static final float BEAM_MIN_LINE_WIDTH_DP = 28f;
        private static final float BEAM_BOTTOM_WIDTH_FACTOR = 0.40f;
        private static final float BEAM_TOP_WIDTH_FACTOR = 1.0f;
        private static final float BEAM_HEIGHT_FRACTION = 0.85f;
        private static final float BEAM_BOTTOM_ALPHA_DARK = 0.40f;
        private static final float BEAM_BOTTOM_ALPHA_LIGHT = 0.30f;
        private static final float BEAM_BOTTOM_ALPHA_EYE_COMFORT = 0.38f;
        private static final float BEAM_MID_STOP_POS = 0.30f;
        private static final float BEAM_MID_STOP_ALPHA_FACTOR = 0.20f;
        private static final float SOFT_PILL_ALPHA_WITH_BEAM_DARK = 0f;
        private static final float SOFT_PILL_ALPHA_WITH_BEAM_LIGHT = 0f;
        private static final float SOFT_PILL_ALPHA_STRONG_DARK = 0.34f;
        private static final float SOFT_PILL_ALPHA_STRONG_LIGHT = 0.26f;
        private static final float PILL_STRONG_BORDER_DP = 1f;
        private static final float PILL_STRONG_BORDER_ALPHA = 0.70f;

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint beamPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix shaderMatrix = new Matrix();
        private final RectF pillRect = new RectF();
        private final RectF tempRect = new RectF();
        private final Path pillPath = new Path();
        private final Path beamPath = new Path();
        private int accentPrimary;
        private int accentSecondary;
        private boolean isGradient;
        private GradientDrawable.Orientation gradientOrientation;
        private int softFillAlpha;
        private float cornerRadiusPx;
        private float underlineHeightPx;
        private float glowStep1Px;
        private float glowStep2Px;
        private float glowStep3Px;
        private final boolean fillBounds;
        private boolean withUnderline;
        private float pillInsetPx;
        private float containerCornerRadiusPx;
        private float containerPadHPx;
        private float beamBottomAlpha;
        private float minLineWidthPx;
        private float borderStrokePx;
        private int borderColorOverride;
        private int lineColorOverride;
        private int drawableAlpha = 255;

        void setPaletteOverrides(int borderColorOverride, int lineColorOverride) {
            this.borderColorOverride = borderColorOverride;
            this.lineColorOverride = lineColorOverride;
            invalidateSelf();
        }
        private Shader pillGradShader;
        private Shader lineGradShader;
        private Shader beamVertMaskShader;
        private Shader beamComposeShader;
        private int cachedShaderColor1;
        private int cachedShaderColor2;
        private boolean cachedShaderGradient;
        private float cachedBeamAlpha = Float.NaN;
        float leftPx;
        float rightPx;
        boolean hasPosition;

        PillStretchDrawable(
                int accentPrimary,
                int accentSecondary,
                boolean isGradient,
                @NonNull GradientDrawable.Orientation gradientOrientation,
                int softFillAlpha,
                float cornerRadiusPx,
                float underlineHeightPx,
                float glowStep1Px,
                float glowStep2Px,
                float glowStep3Px,
                boolean fillBounds,
                boolean withUnderline,
                float pillInsetPx,
                float containerCornerRadiusPx,
                float containerPadHPx,
                float beamBottomAlpha,
                float minLineWidthPx,
                float borderStrokePx
        ) {
            this.accentPrimary = accentPrimary;
            this.accentSecondary = accentSecondary;
            this.isGradient = isGradient;
            this.gradientOrientation = gradientOrientation;
            this.softFillAlpha = softFillAlpha;
            this.cornerRadiusPx = cornerRadiusPx;
            this.underlineHeightPx = underlineHeightPx;
            this.glowStep1Px = glowStep1Px;
            this.glowStep2Px = glowStep2Px;
            this.glowStep3Px = glowStep3Px;
            this.fillBounds = fillBounds;
            this.withUnderline = withUnderline;
            this.pillInsetPx = pillInsetPx;
            this.containerCornerRadiusPx = containerCornerRadiusPx;
            this.containerPadHPx = containerPadHPx;
            this.beamBottomAlpha = beamBottomAlpha;
            this.minLineWidthPx = minLineWidthPx;
            this.borderStrokePx = borderStrokePx;
            paint.setStyle(Paint.Style.FILL);
            borderPaint.setStyle(Paint.Style.STROKE);
            beamPaint.setStyle(Paint.Style.FILL);
            linePaint.setStyle(Paint.Style.FILL);
        }

        void updateStyle(
                int accentPrimary,
                int accentSecondary,
                boolean isGradient,
                @NonNull GradientDrawable.Orientation gradientOrientation,
                int softFillAlpha,
                float cornerRadiusPx,
                float underlineHeightPx,
                float glowStep1Px,
                float glowStep2Px,
                float glowStep3Px,
                boolean withUnderline,
                float pillInsetPx,
                float containerCornerRadiusPx,
                float containerPadHPx,
                float beamBottomAlpha,
                float minLineWidthPx,
                float borderStrokePx
        ) {
            this.accentPrimary = accentPrimary;
            this.accentSecondary = accentSecondary;
            this.isGradient = isGradient;
            this.gradientOrientation = gradientOrientation;
            this.softFillAlpha = softFillAlpha;
            this.cornerRadiusPx = cornerRadiusPx;
            this.underlineHeightPx = underlineHeightPx;
            this.glowStep1Px = glowStep1Px;
            this.glowStep2Px = glowStep2Px;
            this.glowStep3Px = glowStep3Px;
            this.withUnderline = withUnderline;
            this.pillInsetPx = pillInsetPx;
            this.containerCornerRadiusPx = containerCornerRadiusPx;
            this.containerPadHPx = containerPadHPx;
            this.beamBottomAlpha = beamBottomAlpha;
            this.minLineWidthPx = minLineWidthPx;
            this.borderStrokePx = borderStrokePx;
            this.pillGradShader = null;
            this.lineGradShader = null;
            this.beamVertMaskShader = null;
            this.beamComposeShader = null;
            invalidateSelf();
        }

        void setSegment(float leftPx, float rightPx) {
            this.leftPx = leftPx;
            this.rightPx = rightPx;
            this.hasPosition = true;
            invalidateSelf();
        }

        private int scaleAlpha(int baseAlpha) {
            return Math.max(0, Math.min(255, Math.round(baseAlpha * (drawableAlpha / 255f))));
        }

        private void ensureUnitShaders() {
            boolean sameColors = cachedShaderColor1 == accentPrimary
                    && cachedShaderColor2 == accentSecondary
                    && cachedShaderGradient == isGradient;
            if (isGradient && (!sameColors || pillGradShader == null || lineGradShader == null)) {
                pillGradShader = new LinearGradient(
                        0f, 0f, 1f, 0f,
                        accentPrimary, accentSecondary,
                        Shader.TileMode.CLAMP
                );
                lineGradShader = new LinearGradient(
                        0f, 0f, 1f, 0f,
                        accentPrimary, accentSecondary,
                        Shader.TileMode.CLAMP
                );
            } else if (!isGradient) {
                pillGradShader = null;
                lineGradShader = null;
            }
            if (withUnderline && (!sameColors || cachedBeamAlpha != beamBottomAlpha
                    || beamVertMaskShader == null || (isGradient && beamComposeShader == null))) {
                int bot = ColorUtils.setAlphaComponent(accentPrimary, Math.round(beamBottomAlpha * 255f));
                int mid = ColorUtils.setAlphaComponent(
                        accentPrimary, Math.round(beamBottomAlpha * BEAM_MID_STOP_ALPHA_FACTOR * 255f));
                int zero = ColorUtils.setAlphaComponent(accentPrimary, 0);
                // Unit vertical alpha mask: y=0 is top (0 alpha), y=1 is bottom (beamBottomAlpha)
                beamVertMaskShader = new LinearGradient(
                        0f, 0f, 0f, 1f,
                        new int[]{zero, mid, bot},
                        new float[]{0f, 1f - BEAM_MID_STOP_POS, 1f},
                        Shader.TileMode.CLAMP
                );
                if (isGradient) {
                    Shader beamHoriz = new LinearGradient(
                            0f, 0f, 1f, 0f,
                            accentPrimary, accentSecondary,
                            Shader.TileMode.CLAMP
                    );
                    beamComposeShader = new ComposeShader(
                            beamHoriz, beamVertMaskShader, PorterDuff.Mode.DST_IN);
                } else {
                    beamComposeShader = null;
                }
                cachedBeamAlpha = beamBottomAlpha;
            }
            cachedShaderColor1 = accentPrimary;
            cachedShaderColor2 = accentSecondary;
            cachedShaderGradient = isGradient;
        }

        private void mapHorizontalShader(@NonNull Shader shader, float left, float right) {
            float width = Math.max(1f, right - left);
            shaderMatrix.reset();
            shaderMatrix.setScale(width, 1f);
            shaderMatrix.postTranslate(left, 0f);
            shader.setLocalMatrix(shaderMatrix);
        }

        private void mapBeamShader(@NonNull Shader shader, float left, float right, float top, float bottom) {
            float width = Math.max(1f, right - left);
            float height = Math.max(1f, bottom - top);
            shaderMatrix.reset();
            shaderMatrix.setScale(width, height);
            shaderMatrix.postTranslate(left, top);
            shader.setLocalMatrix(shaderMatrix);
        }

        
            

        private void drawGlowLayer(
                @NonNull Canvas canvas,
                float uLeft,
                float uTop,
                float uRight,
                float uBottom,
                float uRadius,
                float expandPx,
                int baseAlpha
        ) {
            int alpha = scaleAlpha(baseAlpha);
            if (isGradient) {
                paint.setAlpha(alpha);
            } else {
                paint.setColor(ColorUtils.setAlphaComponent(accentPrimary, alpha));
            }
            tempRect.set(uLeft - expandPx, uTop - expandPx, uRight + expandPx, uBottom + expandPx);
            float r = uRadius + expandPx;
            canvas.drawRoundRect(tempRect, r, r, paint);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 0 || h <= 0) return;

            float cl;
            float cr;
            if (fillBounds) {
                cl = 0f;
                cr = w;
            } else {
                if (!hasPosition) return;
                cl = Math.max(0f, Math.min(w, leftPx));
                cr = Math.max(cl, Math.min(w, rightPx));
            }
            if (cr <= cl) return;

            float vInset = withUnderline ? Math.min(pillInsetPx, h * 0.4f) : 0f;
            float pillTop = vInset;
            float pillBottom = h - vInset;
            float pillH = pillBottom - pillTop;
            if (pillH <= 0f) return;
            float r = Math.min(cornerRadiusPx, Math.min((cr - cl) * 0.5f, pillH * 0.5f));
            pillRect.set(cl, pillTop, cr, pillBottom);

            ensureUnitShaders();

            // Pill-only indicator (per-app tier pill & Calendar/Rolling popover): strong fill + 1dp border
            if (!withUnderline) {
                int fillAlpha = scaleAlpha(softFillAlpha);
                if (isGradient) {
                    mapHorizontalShader(pillGradShader, cl, cr);
                    paint.setShader(pillGradShader);
                    paint.setAlpha(fillAlpha);
                } else {
                    paint.setShader(null);
                    paint.setColor(ColorUtils.setAlphaComponent(accentPrimary, fillAlpha));
                }
                canvas.drawRoundRect(pillRect, r, r, paint);

                if (borderStrokePx > 0f) {
                    int borderAlpha = scaleAlpha(borderColorOverride != 0 ? 255 : Math.round(PILL_STRONG_BORDER_ALPHA * 255f));
                    borderPaint.setStrokeWidth(borderStrokePx);
                    if (borderColorOverride != 0) {
                        borderPaint.setShader(null);
                        borderPaint.setColor(ColorUtils.setAlphaComponent(borderColorOverride, borderAlpha));
                    } else if (isGradient) {
                        borderPaint.setShader(pillGradShader);
                        borderPaint.setAlpha(borderAlpha);
                    } else {
                        borderPaint.setShader(null);
                        borderPaint.setColor(ColorUtils.setAlphaComponent(accentPrimary, borderAlpha));
                    }
                    float halfStroke = borderStrokePx * 0.5f;
                    tempRect.set(cl + halfStroke, pillTop + halfStroke, cr - halfStroke, pillBottom - halfStroke);
                    float br = Math.max(0f, r - halfStroke);
                    canvas.drawRoundRect(tempRect, br, br, borderPaint);
                }
                return;
            }

            float itemWidth = cr - cl;
            float rawCenter = (cl + cr) * 0.5f;
            float lineThickness = Math.min(underlineHeightPx, h);
            float lineTop = h - lineThickness;
            float lineRadius = lineThickness * 0.5f;
            float beamBottom = lineTop + lineRadius;
            float lineWidth = Math.min(w, Math.max(minLineWidthPx, itemWidth * BEAM_BOTTOM_WIDTH_FACTOR));
            float halfLine = lineWidth * 0.5f;

            // Clamp line center so its ends stay at least containerCornerRadiusPx from the container edges
            float minLineLeft = Math.max(0f, containerCornerRadiusPx - containerPadHPx);
            float maxLineRight = Math.min(w, (w + containerPadHPx) - containerCornerRadiusPx);
            float clampedCenter;
            if (maxLineRight - minLineLeft < lineWidth) {
                clampedCenter = (minLineLeft + maxLineRight) * 0.5f;
            } else {
                float minCenter = minLineLeft + halfLine;
                float maxCenter = maxLineRight - halfLine;
                clampedCenter = Math.max(minCenter, Math.min(maxCenter, rawCenter));
            }
            float lineLeft = clampedCenter - halfLine;
            float lineRight = clampedCenter + halfLine;

            float beamHeight = h * BEAM_HEIGHT_FRACTION;
            float beamTop = Math.max(0f, lineTop - beamHeight);
            float topHalf = Math.max(halfLine, itemWidth * BEAM_TOP_WIDTH_FACTOR * 0.5f);
            float beamLeft = clampedCenter - topHalf;
            float beamRight = clampedCenter + topHalf;

            beamPath.rewind();
            beamPath.moveTo(lineLeft, beamBottom);
            beamPath.lineTo(lineRight, beamBottom);
            beamPath.lineTo(beamRight, beamTop);
            beamPath.lineTo(beamLeft, beamTop);
            beamPath.close();

            int save = canvas.save();
            if (containerCornerRadiusPx > 0f) {
                pillPath.rewind();
                tempRect.set(-containerPadHPx, 0f, w + containerPadHPx, h);
                float crOuter = Math.min(containerCornerRadiusPx, h * 0.5f);
                pillPath.addRoundRect(tempRect, crOuter, crOuter, Path.Direction.CW);
                canvas.clipPath(pillPath);
            }
            canvas.clipRect(0f, 0f, w, h);

            int drawAlpha = scaleAlpha(255);

            // 1. Single beam trapezoid with vertical alpha fade (and full horizontal gradient if enabled)
            Shader activeBeamShader = isGradient ? beamComposeShader : beamVertMaskShader;
            mapBeamShader(activeBeamShader, beamLeft, beamRight, beamTop, lineTop);
            beamPaint.setShader(activeBeamShader);
            beamPaint.setAlpha(drawAlpha);
            canvas.drawPath(beamPath, beamPaint);

            // 2. Soft pill fill (no border on beam indicators)
            if (softFillAlpha > 0) {
                int fillAlpha = scaleAlpha(softFillAlpha);
                if (isGradient) {
                    mapHorizontalShader(pillGradShader, cl, cr);
                    paint.setShader(pillGradShader);
                    paint.setAlpha(fillAlpha);
                } else {
                    paint.setShader(null);
                    paint.setColor(ColorUtils.setAlphaComponent(accentPrimary, fillAlpha));
                }
                canvas.drawRoundRect(pillRect, r, r, paint);
            }

            // 3. Full-strength rounded bottom line (full horizontal gradient across [lineLeft, lineRight])
            if (lineColorOverride != 0) {
                linePaint.setShader(null);
                linePaint.setColor(ColorUtils.setAlphaComponent(lineColorOverride, drawAlpha));
            } else if (isGradient) {
                mapHorizontalShader(lineGradShader, lineLeft, lineRight);
                linePaint.setShader(lineGradShader);
                linePaint.setAlpha(drawAlpha);
            } else {
                linePaint.setShader(null);
                linePaint.setColor(ColorUtils.setAlphaComponent(accentPrimary, drawAlpha));
            }
            tempRect.set(lineLeft, lineTop, lineRight, h);
            canvas.drawRoundRect(tempRect, lineRadius, lineRadius, linePaint);
            canvas.restoreToCount(save);
        }

        @Override
        public void getOutline(@NonNull Outline outline) {
            outline.setEmpty();
        }

        @Override
        public void setAlpha(int alpha) {
            drawableAlpha = Math.max(0, Math.min(255, alpha));
            invalidateSelf();
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}