package com.sakib.portebo.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import com.sakib.portebo.R;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.util.AnimUtils;
import java.util.Random;

public class UsagePieView extends View {

    public static final int TOP_APP_SLICES = 8;
    public static final int MAX_SLICES = 9; // Top 8 + "Others"
    public static final int OTHERS_INDEX = 8;

    private static final float STROKE_DP = 30f;
    private static final float POP_DP = 6f;
    private static final float GAP_DEG = 2f;
    private static final float MIN_GAP_SLICE_DEG = 4f;
    private static final long SWEEP_MS = 700L;
    private static final long MORPH_MS = 300L;
    private static final long POP_MS = 220L;
    private static final long HOLD_DURATION_MS = 1500L;
    private static final long HANDOVER_TIMEOUT_MS = 3500L;
    private static final float HOLD_SPRING_MAX = 1000f;
    private static final float HOLD_SCALE_PRESSED = 960f;
    private static final float HOLD_SCALE_NORMAL = 1000f;

    public interface OnHoldRefreshListener {
        void onHoldRefresh();
    }

    private static final int[][] HOLD_GRADIENTS = {
            { 0xFF3B82F6, 0xFF8B5CF6 },
            { 0xFF06B6D4, 0xFF10B981 },
            { 0xFFF59E0B, 0xFFEF4444 },
            { 0xFFEC4899, 0xFF8B5CF6 },
            { 0xFF14B8A6, 0xFF3B82F6 },
            { 0xFF84CC16, 0xFF06B6D4 }
    };
    private static final Random HOLD_RANDOM = new Random();

    // Alternating warm/cool curated palette (8 slots), independent of app icon colors.
    private static final int[] DARK_PALETTE = {
            0xFF5A8ED8, 0xFFD8B25A, 0xFF946ADC, 0xFF5AD8C7,
            0xFFD86B5A, 0xFF5AD864, 0xFFD85A99, 0xFFAED85A
    };
    private static final int[] LIGHT_PALETTE = {
            0xFF2971D6, 0xFFB08521, 0xFF6829D6, 0xFF1E9F8D,
            0xFFD64029, 0xFF1FA32A, 0xFFD62980, 0xFF719A1D
    };

    private final float density;
    private final float strokePx;
    private final float popMaxPx;

    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint centerTimePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint centerPeriodPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint centerUpdatedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint holdRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix holdGradientMatrix = new Matrix();
    private final RectF baseOval = new RectF();
    private final RectF popOval = new RectF();

    private final float[] currentAngles = new float[MAX_SLICES];
    private final float[] startAngles = new float[MAX_SLICES];
    private final float[] targetAngles = new float[MAX_SLICES];
    private final float[] currentPops = new float[MAX_SLICES];
    private final float[] startPops = new float[MAX_SLICES];
    private final float[] targetPops = new float[MAX_SLICES];
    private final int[] sliceColors = new int[MAX_SLICES];

    private int sliceCount = 0;
    private int selectedIndex = -1;
    private float sweepProgress = 1f;
    private String centerTimeText = "";
    private String centerPeriodText = "";
    private String centerUpdatedText = "";

    private ValueAnimator sweepAnimator;
    private ValueAnimator morphAnimator;
    private ValueAnimator popAnimator;

    private final int touchSlopPx;
    private OnHoldRefreshListener holdRefreshListener;
    private boolean holding = false;
    private boolean holdCompleted = false;
    private boolean holdAwaitingSweep = false;
    private long holdStartUptimeMs = 0L;
    private float holdDownX = 0f;
    private float holdDownY = 0f;
    private float holdProgress = 0f;
    private float holdOverlayAlpha = 1f;
    private float holdScale = 1f;
    private ValueAnimator holdFadeAnimator;
    private int lastGradientIndex = -1;
    private int currentGradientStartColor = HOLD_GRADIENTS[0][0];
    private int currentGradientEndColor = HOLD_GRADIENTS[0][1];
    private SweepGradient holdGradient;
    private boolean holdGradientDirty = true;
    private float holdGradientCx = -1f;
    private float holdGradientCy = -1f;

    private final FloatValueHolder holdProgressHolder = new FloatValueHolder(0f);
    private final FloatValueHolder holdScaleHolder = new FloatValueHolder(HOLD_SCALE_NORMAL);
    private SpringAnimation holdSpring;
    private SpringAnimation holdScaleSpring;

    private final Runnable holdTickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!holding) return;
            long elapsed = SystemClock.uptimeMillis() - holdStartUptimeMs;
            float frac = Math.max(0f, Math.min(1f, elapsed / (float) HOLD_DURATION_MS));
            if (AnimUtils.areAnimationsEnabled(getContext()) && holdSpring != null) {
                holdSpring.animateToFinalPosition(frac * HOLD_SPRING_MAX);
            }
            if (elapsed >= HOLD_DURATION_MS) {
                completeHold();
                return;
            }
            postOnAnimation(this);
        }
    };

    private final Runnable holdCompleteRunnable = this::completeHold;

    private final Runnable holdHandoverTimeoutRunnable = () -> {
        if (!isAttachedToWindow() || holding || !holdAwaitingSweep) return;
        finishHoldWithoutData();
    };

    public UsagePieView(Context context) {
        this(context, null);
    }

    public UsagePieView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public UsagePieView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        density = context.getResources().getDisplayMetrics().density;
        strokePx = STROKE_DP * density;
        popMaxPx = POP_DP * density;

        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeWidth(strokePx);
        arcPaint.setStrokeCap(Paint.Cap.BUTT);

        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeWidth(strokePx);

        centerTimePaint.setTextAlign(Paint.Align.CENTER);
        centerTimePaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        centerTimePaint.setTextSize(20f * context.getResources().getDisplayMetrics().scaledDensity);

        centerPeriodPaint.setTextAlign(Paint.Align.CENTER);
        centerPeriodPaint.setTextSize(11.5f * context.getResources().getDisplayMetrics().scaledDensity);

        centerUpdatedPaint.setTextAlign(Paint.Align.CENTER);
        centerUpdatedPaint.setTextSize(9.5f * context.getResources().getDisplayMetrics().scaledDensity);

        holdRingPaint.setStyle(Paint.Style.STROKE);
        holdRingPaint.setStrokeWidth(strokePx);
        holdRingPaint.setStrokeCap(Paint.Cap.BUTT);

        touchSlopPx = ViewConfiguration.get(context).getScaledTouchSlop();
        initHoldSprings();

        refreshThemeColors();
    }

    public static int resolveOthersColor(@NonNull Context context) {
        int textSecondary = ThemePaletteManager.resolveColorForTheme(
                context, ContextCompat.getColor(context, R.color.text_secondary));
        return ColorUtils.setAlphaComponent(textSecondary, Math.round(255f * 0.40f));
    }

    public static int resolvePaletteColor(@NonNull Context context, int paletteIndex) {
        int[] palette = PrefsManager.isDarkMode() ? DARK_PALETTE : LIGHT_PALETTE;
        int safeIdx = ((paletteIndex % palette.length) + palette.length) % palette.length;
        int color = palette[safeIdx];
        if (ThemePaletteManager.isEyeComfortEnabled(context)) {
            float[] hsv = new float[3];
            Color.colorToHSV(color, hsv);
            hsv[1] = Math.max(0f, Math.min(1f, hsv[1] * 0.85f));
            color = Color.HSVToColor(Color.alpha(color), hsv);
        }
        return color;
    }

    @NonNull
    public static int[] resolveSliceColors(
            @NonNull Context context,
            @NonNull int[] paletteIndices,
            int appSliceCount,
            boolean includeOthers
    ) {
        int[] out = new int[MAX_SLICES];
        int count = Math.max(0, Math.min(TOP_APP_SLICES, Math.min(appSliceCount, paletteIndices.length)));
        for (int i = 0; i < count; i++) {
            out[i] = resolvePaletteColor(context, paletteIndices[i]);
        }
        if (includeOthers) {
            out[OTHERS_INDEX] = resolveOthersColor(context);
        }
        return out;
    }

    public void setSliceColors(@NonNull int[] colors) {
        int len = Math.min(MAX_SLICES, colors.length);
        System.arraycopy(colors, 0, sliceColors, 0, len);
        invalidate();
    }

    public void refreshThemeColors() {
        refreshTextAndTrackColors();
    }

    public void refreshTextAndTrackColors() {
        Context ctx = getContext();
        int textPrimary = ThemePaletteManager.resolveColorForTheme(
                ctx, ContextCompat.getColor(ctx, R.color.text_primary));
        int textSecondary = ThemePaletteManager.resolveColorForTheme(
                ctx, ContextCompat.getColor(ctx, R.color.text_secondary));
        centerTimePaint.setColor(textPrimary);
        centerPeriodPaint.setColor(textSecondary);
        centerUpdatedPaint.setColor(ColorUtils.setAlphaComponent(textSecondary, Math.round(255f * 0.75f)));
        trackPaint.setColor(ColorUtils.setAlphaComponent(textSecondary, Math.round(255f * 0.14f)));
        invalidate();
    }

    public void setData(
            @NonNull float[] shares,
            int count,
            @NonNull String totalText,
            @NonNull String periodLabel,
            boolean sweepFromZero
    ) {
        setData(shares, count, totalText, periodLabel, "", sweepFromZero);
    }

    public void setData(
            @NonNull float[] shares,
            int count,
            @NonNull String totalText,
            @NonNull String periodLabel,
            @NonNull String updatedLabel,
            boolean sweepFromZero
    ) {
        int clampedCount = Math.max(0, Math.min(MAX_SLICES, count));
        centerTimeText = totalText;
        centerPeriodText = periodLabel;
        centerUpdatedText = updatedLabel;

        float sumShares = 0f;
        for (int i = 0; i < clampedCount; i++) {
            float s = Math.max(0f, shares[i]);
            sumShares += s;
        }
        for (int i = 0; i < MAX_SLICES; i++) {
            startAngles[i] = currentAngles[i];
            if (i < clampedCount && sumShares > 0f) {
                targetAngles[i] = (Math.max(0f, shares[i]) / sumShares) * 360f;
            } else {
                targetAngles[i] = 0f;
            }
        }
        sliceCount = clampedCount;
        if (selectedIndex >= clampedCount) {
            setSelectedSlice(-1);
        }

        boolean animate = AnimUtils.areAnimationsEnabled(getContext());
        if (!animate) {
            cancelDataAnimators();
            if (holdAwaitingSweep) {
                resetHoldState(false);
            }
            System.arraycopy(targetAngles, 0, currentAngles, 0, MAX_SLICES);
            sweepProgress = 1f;
            invalidate();
            return;
        }

        cancelDataAnimators();
        if (holdAwaitingSweep) {
            startHoldOverlayFadeOut();
        }
        if (sweepFromZero) {
            System.arraycopy(targetAngles, 0, currentAngles, 0, MAX_SLICES);
            sweepProgress = 0f;
            sweepAnimator = ValueAnimator.ofFloat(0f, 1f);
            sweepAnimator.setDuration(SWEEP_MS);
            sweepAnimator.setInterpolator(AnimUtils.DECELERATE);
            sweepAnimator.addUpdateListener(anim -> {
                sweepProgress = (Float) anim.getAnimatedValue();
                invalidate();
            });
            sweepAnimator.start();
        } else {
            sweepProgress = 1f;
            morphAnimator = ValueAnimator.ofFloat(0f, 1f);
            morphAnimator.setDuration(MORPH_MS);
            morphAnimator.setInterpolator(AnimUtils.DECELERATE);
            morphAnimator.addUpdateListener(anim -> {
                float f = (Float) anim.getAnimatedValue();
                for (int i = 0; i < MAX_SLICES; i++) {
                    currentAngles[i] = startAngles[i] + (targetAngles[i] - startAngles[i]) * f;
                }
                invalidate();
            });
            morphAnimator.start();
        }
    }

    public int getSelectedSlice() {
        return selectedIndex;
    }

    public void setSelectedSlice(int index) {
        int next = (index >= 0 && index < sliceCount && index == selectedIndex) ? -1 : index;
        if (next < 0 || next >= sliceCount) {
            next = -1;
        }
        selectedIndex = next;
        for (int i = 0; i < MAX_SLICES; i++) {
            startPops[i] = currentPops[i];
            targetPops[i] = (i == selectedIndex) ? popMaxPx : 0f;
        }
        if (popAnimator != null) {
            popAnimator.cancel();
            popAnimator = null;
        }
        if (!AnimUtils.areAnimationsEnabled(getContext())) {
            System.arraycopy(targetPops, 0, currentPops, 0, MAX_SLICES);
            invalidate();
            return;
        }
        popAnimator = ValueAnimator.ofFloat(0f, 1f);
        popAnimator.setDuration(POP_MS);
        popAnimator.setInterpolator(AnimUtils.DECELERATE);
        popAnimator.addUpdateListener(anim -> {
            float f = (Float) anim.getAnimatedValue();
            for (int i = 0; i < MAX_SLICES; i++) {
                currentPops[i] = startPops[i] + (targetPops[i] - startPops[i]) * f;
            }
            invalidate();
        });
        popAnimator.start();
    }

    public void setOnHoldRefreshListener(@Nullable OnHoldRefreshListener listener) {
        this.holdRefreshListener = listener;
    }

    private void initHoldSprings() {
        holdSpring = new SpringAnimation(holdProgressHolder);
        SpringForce progressForce = new SpringForce(0f)
                .setStiffness(140f)
                .setDampingRatio(0.72f);
        holdSpring.setSpring(progressForce);
        holdSpring.setMinimumVisibleChange(1f);
        holdSpring.addUpdateListener((animation, value, velocity) -> {
            holdProgress = value / HOLD_SPRING_MAX;
            invalidate();
        });

        holdScaleSpring = new SpringAnimation(holdScaleHolder);
        SpringForce scaleForce = new SpringForce(HOLD_SCALE_NORMAL)
                .setStiffness(260f)
                .setDampingRatio(0.62f);
        holdScaleSpring.setSpring(scaleForce);
        holdScaleSpring.setMinimumVisibleChange(1f);
        holdScaleSpring.addUpdateListener((animation, value, velocity) -> {
            holdScale = value / HOLD_SCALE_NORMAL;
            invalidate();
        });
    }

    private void pickRandomHoldGradient() {
        int count = HOLD_GRADIENTS.length;
        int idx;
        if (count <= 1) {
            idx = 0;
        } else if (lastGradientIndex < 0) {
            idx = HOLD_RANDOM.nextInt(count);
        } else {
            idx = (lastGradientIndex + 1 + HOLD_RANDOM.nextInt(count - 1)) % count;
        }
        lastGradientIndex = idx;
        int c1 = HOLD_GRADIENTS[idx][0];
        int c2 = HOLD_GRADIENTS[idx][1];
        if (ThemePaletteManager.isEyeComfortEnabled(getContext())) {
            c1 = desaturateForEyeComfort(c1);
            c2 = desaturateForEyeComfort(c2);
        }
        currentGradientStartColor = c1;
        currentGradientEndColor = c2;
        holdGradientDirty = true;
    }

    private static int desaturateForEyeComfort(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[1] = Math.max(0f, Math.min(1f, hsv[1] * 0.85f));
        return Color.HSVToColor(Color.alpha(color), hsv);
    }

    private boolean isInsideDonut(float x, float y) {
        float cx = getWidth() * 0.5f;
        float cy = getHeight() * 0.5f;
        float hitRadius = Math.min(cx, cy);
        float dx = x - cx;
        float dy = y - cy;
        return (dx * dx + dy * dy) <= (hitRadius * hitRadius);
    }

    private void cancelHoldFadeAnimator() {
        if (holdFadeAnimator != null) {
            holdFadeAnimator.cancel();
            holdFadeAnimator = null;
        }
    }

    private void resetHoldState(boolean clearScale) {
        holding = false;
        holdCompleted = false;
        holdAwaitingSweep = false;
        removeCallbacks(holdTickRunnable);
        removeCallbacks(holdCompleteRunnable);
        removeCallbacks(holdHandoverTimeoutRunnable);
        cancelHoldFadeAnimator();
        holdOverlayAlpha = 1f;
        if (holdSpring != null) holdSpring.cancel();
        holdProgressHolder.setValue(0f);
        holdProgress = 0f;
        if (clearScale) {
            if (holdScaleSpring != null) holdScaleSpring.cancel();
            holdScaleHolder.setValue(HOLD_SCALE_NORMAL);
            holdScale = 1f;
        }
        if (getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(false);
        }
        invalidate();
    }

    public void finishHoldWithoutData() {
        if (holding || (!holdAwaitingSweep && !holdCompleted && holdProgress <= 0.002f)) return;
        removeCallbacks(holdHandoverTimeoutRunnable);
        if (AnimUtils.areAnimationsEnabled(getContext())) {
            startHoldOverlayFadeOut();
        } else {
            resetHoldState(true);
        }
    }

    private void startHoldOverlayFadeOut() {
        removeCallbacks(holdHandoverTimeoutRunnable);
        cancelHoldFadeAnimator();
        holdAwaitingSweep = false;
        holdCompleted = false;
        if (holdSpring != null) holdSpring.cancel();
        holdProgressHolder.setValue(HOLD_SPRING_MAX);
        holdProgress = 1f;
        holdOverlayAlpha = 1f;

        final float startAlpha = holdOverlayAlpha;
        ValueAnimator fade = ValueAnimator.ofFloat(startAlpha, 0f);
        fade.setDuration(SWEEP_MS);
        fade.setInterpolator(AnimUtils.DECELERATE);
        fade.addUpdateListener(anim -> {
            holdOverlayAlpha = (Float) anim.getAnimatedValue();
            invalidate();
        });
        fade.addListener(new AnimatorListenerAdapter() {
            private void finishFade(Animator animation) {
                if (holdFadeAnimator == animation) {
                    holdFadeAnimator = null;
                }
                if (!holding && !holdAwaitingSweep) {
                    holdProgressHolder.setValue(0f);
                    holdProgress = 0f;
                    holdOverlayAlpha = 1f;
                    invalidate();
                }
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                finishFade(animation);
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                finishFade(animation);
            }
        });
        holdFadeAnimator = fade;
        fade.start();
    }

    private void startHold() {
        if (holdCompleted || holdAwaitingSweep || holdFadeAnimator != null) {
            resetHoldState(false);
        } else {
            removeCallbacks(holdTickRunnable);
            removeCallbacks(holdCompleteRunnable);
            removeCallbacks(holdHandoverTimeoutRunnable);
            holdOverlayAlpha = 1f;
        }
        holding = true;
        holdCompleted = false;
        holdAwaitingSweep = false;
        holdStartUptimeMs = SystemClock.uptimeMillis();
        pickRandomHoldGradient();

        boolean animate = AnimUtils.areAnimationsEnabled(getContext());
        if (animate && holdSpring != null && holdScaleSpring != null) {
            holdSpring.getSpring().setStiffness(220f).setDampingRatio(0.78f);
            holdScaleSpring.getSpring().setStiffness(260f).setDampingRatio(0.68f);
            holdScaleSpring.animateToFinalPosition(HOLD_SCALE_PRESSED);
            postOnAnimation(holdTickRunnable);
        } else {
            holdProgress = 0f;
            holdScale = 1f;
            invalidate();
        }
        postDelayed(holdCompleteRunnable, HOLD_DURATION_MS);
    }

    private void completeHold() {
        if (!holding || holdCompleted) return;
        holding = false;
        holdCompleted = true;
        removeCallbacks(holdTickRunnable);
        removeCallbacks(holdCompleteRunnable);
        removeCallbacks(holdHandoverTimeoutRunnable);
        cancelHoldFadeAnimator();
        if (getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(false);
        }
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);

        boolean animate = AnimUtils.areAnimationsEnabled(getContext());
        if (animate && holdSpring != null && holdScaleSpring != null) {
            // Keep the ring filled at 100% (no reverse spring); fade out when the new donut sweeps in.
            holdSpring.cancel();
            holdProgressHolder.setValue(HOLD_SPRING_MAX);
            holdProgress = 1f;
            holdOverlayAlpha = 1f;
            holdAwaitingSweep = true;
            holdScaleSpring.getSpring().setStiffness(280f).setDampingRatio(0.58f);
            holdScaleSpring.animateToFinalPosition(HOLD_SCALE_NORMAL);
            postDelayed(holdHandoverTimeoutRunnable, HANDOVER_TIMEOUT_MS);
            invalidate();
        } else {
            resetHoldState(true);
        }

        if (holdRefreshListener != null) {
            holdRefreshListener.onHoldRefresh();
        } else if (holdAwaitingSweep) {
            startHoldOverlayFadeOut();
        }
    }

    private void cancelActiveHold(boolean animateRelease) {
        if (!animateRelease) {
            resetHoldState(true);
            return;
        }
        if (!holding) return;
        holding = false;
        holdCompleted = false;
        holdAwaitingSweep = false;
        removeCallbacks(holdTickRunnable);
        removeCallbacks(holdCompleteRunnable);
        removeCallbacks(holdHandoverTimeoutRunnable);
        cancelHoldFadeAnimator();
        holdOverlayAlpha = 1f;
        if (getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(false);
        }
        springHoldToIdle(AnimUtils.areAnimationsEnabled(getContext()));
    }

    private void springHoldToIdle(boolean animate) {
        if (animate && holdSpring != null && holdScaleSpring != null) {
            holdSpring.getSpring().setStiffness(220f).setDampingRatio(0.62f);
            holdSpring.animateToFinalPosition(0f);
            holdScaleSpring.getSpring().setStiffness(260f).setDampingRatio(0.60f);
            holdScaleSpring.animateToFinalPosition(HOLD_SCALE_NORMAL);
        } else {
            if (holdSpring != null) holdSpring.cancel();
            if (holdScaleSpring != null) holdScaleSpring.cancel();
            holdProgressHolder.setValue(0f);
            holdScaleHolder.setValue(HOLD_SCALE_NORMAL);
            holdProgress = 0f;
            holdScale = 1f;
            invalidate();
        }
    }

    public void cancelHold() {
        cancelActiveHold(false);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (holdRefreshListener == null) {
            return super.onTouchEvent(event);
        }
        int action = event.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                if (!isInsideDonut(event.getX(), event.getY())) {
                    return false;
                }
                holdDownX = event.getX();
                holdDownY = event.getY();
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                startHold();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (holding) {
                    float dx = event.getX() - holdDownX;
                    float dy = event.getY() - holdDownY;
                    if ((dx * dx + dy * dy) > (touchSlopPx * touchSlopPx * 4f)) {
                        cancelActiveHold(true);
                        return false;
                    }
                }
                return holding;
            case MotionEvent.ACTION_UP:
                if (holding) {
                    cancelActiveHold(true);
                }
                performClick();
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (holding) {
                    cancelActiveHold(true);
                }
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    public void cancelAnimations() {
        cancelDataAnimators();
        cancelHold();
        if (popAnimator != null) {
            popAnimator.cancel();
            popAnimator = null;
        }
    }

    private void cancelDataAnimators() {
        if (sweepAnimator != null) {
            sweepAnimator.cancel();
            sweepAnimator = null;
        }
        if (morphAnimator != null) {
            morphAnimator.cancel();
            morphAnimator = null;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelAnimations();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int defaultSize = Math.round(224f * density);
        int w = resolveSize(defaultSize, widthMeasureSpec);
        int h = resolveSize(defaultSize, heightMeasureSpec);
        int size = Math.min(w, h);
        setMeasuredDimension(size, size);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float cx = w * 0.5f;
        float cy = h * 0.5f;
        float inset = (strokePx * 0.5f) + popMaxPx + (2f * density);
        float radius = Math.max(1f, Math.min(cx, cy) - inset);

        boolean applyHoldScale = Math.abs(holdScale - 1f) > 0.001f;
        if (applyHoldScale) {
            canvas.save();
            canvas.scale(holdScale, holdScale, cx, cy);
        }

        baseOval.set(cx - radius, cy - radius, cx + radius, cy + radius);
        canvas.drawArc(baseOval, 0f, 360f, false, trackPaint);

        int activeCount = 0;
        for (int i = 0; i < MAX_SLICES; i++) {
            if (currentAngles[i] > 0.05f) activeCount++;
        }

        if (activeCount > 0) {
            float startDeg = -90f;
            float maxTotalSweep = 360f * sweepProgress;
            float drawnSoFar = 0f;

            for (int i = 0; i < MAX_SLICES; i++) {
                float sector = currentAngles[i];
                if (sector <= 0.05f) continue;

                float allowedSector = Math.min(sector, Math.max(0f, maxTotalSweep - drawnSoFar));
                if (allowedSector > 0.05f) {
                    float drawStart = startDeg;
                    float drawSweep = allowedSector;
                    if (activeCount > 1 && sector >= MIN_GAP_SLICE_DEG) {
                        float halfGap = GAP_DEG * 0.5f;
                        float fullSweep = Math.max(0.5f, sector - GAP_DEG);
                        float visibleSweep = allowedSector - halfGap;
                        if (visibleSweep <= 0f) {
                            startDeg += sector;
                            drawnSoFar += sector;
                            if (drawnSoFar >= maxTotalSweep) break;
                            continue;
                        }
                        drawStart = startDeg + halfGap;
                        drawSweep = Math.min(fullSweep, visibleSweep);
                    } else if (activeCount == 1 && allowedSector >= 359.5f) {
                        drawSweep = 359.9f;
                    }

                    arcPaint.setColor(sliceColors[i]);
                    float pop = currentPops[i];
                    if (pop > 0.1f) {
                        double midRad = Math.toRadians(startDeg + (sector * 0.5f));
                        float dx = (float) Math.cos(midRad) * pop;
                        float dy = (float) Math.sin(midRad) * pop;
                        popOval.set(baseOval.left + dx, baseOval.top + dy, baseOval.right + dx, baseOval.bottom + dy);
                        canvas.drawArc(popOval, drawStart, drawSweep, false, arcPaint);
                    } else {
                        canvas.drawArc(baseOval, drawStart, drawSweep, false, arcPaint);
                    }
                }
                startDeg += sector;
                drawnSoFar += sector;
                if (drawnSoFar >= maxTotalSweep) break;
            }
        }

        float timeBaseline = cy - (2f * density);
        canvas.drawText(centerTimeText, cx, timeBaseline, centerTimePaint);
        float nextBaseline = timeBaseline;
        if (centerPeriodText != null && !centerPeriodText.isEmpty()) {
            nextBaseline = timeBaseline + centerPeriodPaint.getTextSize() + (5f * density);
            canvas.drawText(centerPeriodText, cx, nextBaseline, centerPeriodPaint);
        }
        if (centerUpdatedText != null && !centerUpdatedText.isEmpty()) {
            float updatedBaseline = nextBaseline + centerUpdatedPaint.getTextSize() + (4f * density);
            canvas.drawText(centerUpdatedText, cx, updatedBaseline, centerUpdatedPaint);
        }

        float clampedHold = Math.max(0f, Math.min(1f, holdProgress));
        if (clampedHold > 0.002f) {
            if (holdGradientDirty || holdGradient == null || holdGradientCx != cx || holdGradientCy != cy) {
                holdGradient = new SweepGradient(
                        cx,
                        cy,
                        new int[] { currentGradientStartColor, currentGradientEndColor, currentGradientStartColor },
                        null
                );
                holdGradientMatrix.setRotate(-90f, cx, cy);
                holdGradient.setLocalMatrix(holdGradientMatrix);
                holdGradientCx = cx;
                holdGradientCy = cy;
                holdGradientDirty = false;
            }
            holdRingPaint.setShader(holdGradient);
            float fadeInAlpha = Math.max(0f, Math.min(1f, clampedHold * 5f));
            holdRingPaint.setAlpha(Math.round(255f * fadeInAlpha * holdOverlayAlpha));
            float sweepDeg = clampedHold >= 0.998f ? 359.9f : (clampedHold * 360f);
            canvas.drawArc(baseOval, -90f, sweepDeg, false, holdRingPaint);
        }

        if (applyHoldScale) {
            canvas.restore();
        }
    }
}