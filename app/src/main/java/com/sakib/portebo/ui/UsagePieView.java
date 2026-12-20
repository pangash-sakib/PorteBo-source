package com.sakib.portebo.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import com.sakib.portebo.R;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.util.AnimUtils;

public class UsagePieView extends View {

    public static final int TOP_APP_SLICES = 8;
    public static final int MAX_SLICES = 9; // Top 8 + "Others"
    public static final int OTHERS_INDEX = 8;

    private static final float STROKE_DP = 28f;
    private static final float POP_DP = 7f;
    private static final float GAP_DEG = 2f;
    private static final long SWEEP_MS = 700L;
    private static final long MORPH_MS = 300L;
    private static final long POP_MS = 220L;
    private static final float MIN_CONTRAST = 3.1f;
    private static final double MIN_DELTA_E = 20.0d;
    private static final float HUE_SHIFT_STEP_DEG = 20f;

    private static final int DARK_BG_CARD = 0xFF111827;
    private static final int PAPER_BG_CARD = 0xFF222120;

    private final float density;
    private final float strokePx;
    private final float popMaxPx;

    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint centerTimePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint centerPeriodPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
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

    private ValueAnimator sweepAnimator;
    private ValueAnimator morphAnimator;
    private ValueAnimator popAnimator;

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
        arcPaint.setStrokeCap(Paint.Cap.ROUND);

        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeWidth(strokePx);

        centerTimePaint.setTextAlign(Paint.Align.CENTER);
        centerTimePaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        centerTimePaint.setTextSize(20f * context.getResources().getDisplayMetrics().scaledDensity);

        centerPeriodPaint.setTextAlign(Paint.Align.CENTER);
        centerPeriodPaint.setTextSize(11.5f * context.getResources().getDisplayMetrics().scaledDensity);

        refreshThemeColors();
    }

    public static int resolveCardBackgroundColor(@NonNull Context context) {
        if (PrefsManager.isDarkMode()) {
            return ThemePaletteManager.isEyeComfortEnabled(context) ? PAPER_BG_CARD : DARK_BG_CARD;
        }
        return ContextCompat.getColor(context, R.color.bg_card);
    }

    public static int resolveOthersColor(@NonNull Context context) {
        int textSecondary = ThemePaletteManager.resolveColorForTheme(
                context, ContextCompat.getColor(context, R.color.text_secondary));
        return ColorUtils.setAlphaComponent(textSecondary, Math.round(255f * 0.40f));
    }

    public static int resolveReadableAppColor(@NonNull Context context, int rawColor) {
        int cardBg = resolveCardBackgroundColor(context);
        boolean lighten = ColorUtils.calculateLuminance(cardBg) < 0.35d;
        return ensureMinContrastKeepHue(rawColor, cardBg, lighten, MIN_CONTRAST);
    }

    /**
     * Adjusts each app's icon color's HSL lightness (keeping hue) to reach >= 3:1 contrast
     * against the card in Light, Dark, and Eye Comfort. Shifts the lower-ranked neighbour's
     * hue in 20-degree steps whenever neighbouring slices (including wrap-around first/last)
     * are closer than CIELAB deltaE 20. "Others" is text_secondary at 40% alpha.
     */
    @NonNull
    public static int[] resolveAppSliceColors(
            @NonNull Context context,
            @NonNull int[] rawAppColors,
            int appSliceCount,
            boolean includeOthers
    ) {
        int[] out = new int[MAX_SLICES];
        int cardBg = resolveCardBackgroundColor(context);
        boolean lighten = ColorUtils.calculateLuminance(cardBg) < 0.35d;
        int count = Math.max(0, Math.min(TOP_APP_SLICES, appSliceCount));
        double[][] labs = new double[count][3];
        float[] hsl = new float[3];

        for (int i = 0; i < count; i++) {
            int c = ensureMinContrastKeepHue(rawAppColors[i], cardBg, lighten, MIN_CONTRAST);
            ColorUtils.colorToLAB(c, labs[i]);

            if (i > 0) {
                boolean checkWrap = (i == count - 1) && count >= 2;
                double dPrev = deltaE(labs[i], labs[i - 1]);
                double dFirst = checkWrap ? deltaE(labs[i], labs[0]) : Double.MAX_VALUE;
                if (dPrev < MIN_DELTA_E || dFirst < MIN_DELTA_E) {
                    ColorUtils.colorToHSL(c, hsl);
                    float originalHue = hsl[0];
                    int bestColor = c;
                    double bestMinDelta = Math.min(dPrev, dFirst);
                    double[] trialLab = new double[3];

                    for (int step = 1; step < 18; step++) {
                        hsl[0] = (originalHue + (step * HUE_SHIFT_STEP_DEG)) % 360f;
                        int candidate = ensureMinContrastKeepHue(
                                ColorUtils.HSLToColor(hsl), cardBg, lighten, MIN_CONTRAST);
                        ColorUtils.colorToLAB(candidate, trialLab);
                        double minDelta = deltaE(trialLab, labs[i - 1]);
                        if (checkWrap) {
                            minDelta = Math.min(minDelta, deltaE(trialLab, labs[0]));
                        }
                        if (minDelta > bestMinDelta) {
                            bestMinDelta = minDelta;
                            bestColor = candidate;
                        }
                        if (minDelta >= MIN_DELTA_E) {
                            bestColor = candidate;
                            break;
                        }
                    }
                    c = bestColor;
                    ColorUtils.colorToLAB(c, labs[i]);
                }
            }
            out[i] = c;
        }

        if (includeOthers) {
            out[OTHERS_INDEX] = resolveOthersColor(context);
        }
        return out;
    }

    private static int ensureMinContrastKeepHue(int color, int background, boolean lighten, float targetRatio) {
        if (ColorUtils.calculateContrast(color, background) >= targetRatio) {
            return color;
        }
        float[] hsl = new float[3];
        ColorUtils.colorToHSL(color, hsl);
        float fixedHue = hsl[0];
        int best = color;
        for (int step = 0; step < 45; step++) {
            hsl[0] = fixedHue;
            hsl[2] = lighten ? Math.min(0.94f, hsl[2] + 0.02f) : Math.max(0.12f, hsl[2] - 0.02f);
            int candidate = ColorUtils.HSLToColor(hsl);
            best = candidate;
            if (ColorUtils.calculateContrast(candidate, background) >= targetRatio) {
                return candidate;
            }
        }
        return best;
    }

    private static double deltaE(double[] a, double[] b) {
        double dL = a[0] - b[0];
        double dA = a[1] - b[1];
        double dB = a[2] - b[2];
        return Math.sqrt(dL * dL + dA * dA + dB * dB);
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
        int clampedCount = Math.max(0, Math.min(MAX_SLICES, count));
        centerTimeText = totalText;
        centerPeriodText = periodLabel;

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
            System.arraycopy(targetAngles, 0, currentAngles, 0, MAX_SLICES);
            sweepProgress = 1f;
            invalidate();
            return;
        }

        cancelDataAnimators();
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

    public void cancelAnimations() {
        cancelDataAnimators();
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

        baseOval.set(cx - radius, cy - radius, cx + radius, cy + radius);
        canvas.drawArc(baseOval, 0f, 360f, false, trackPaint);

        int activeCount = 0;
        for (int i = 0; i < MAX_SLICES; i++) {
            if (currentAngles[i] > 0.05f) activeCount++;
        }

        if (activeCount > 0) {
            float capDeg = (float) Math.toDegrees((strokePx * 0.5f) / radius);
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
                    if (activeCount > 1) {
                        float trim = Math.min(sector - 0.5f, (capDeg * 1.15f) + GAP_DEG);
                        float halfTrim = trim * 0.5f;
                        drawStart = startDeg + halfTrim;
                        drawSweep = Math.max(0.5f, allowedSector - trim);
                    } else if (allowedSector >= 359.5f) {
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

        float timeBaseline = cy + (centerTimePaint.getTextSize() * 0.12f);
        canvas.drawText(centerTimeText, cx, timeBaseline, centerTimePaint);
        if (centerPeriodText != null && !centerPeriodText.isEmpty()) {
            float periodBaseline = timeBaseline + centerPeriodPaint.getTextSize() + (5f * density);
            canvas.drawText(centerPeriodText, cx, periodBaseline, centerPeriodPaint);
        }
    }
}