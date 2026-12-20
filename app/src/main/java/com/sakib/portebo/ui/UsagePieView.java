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

    public static final int MAX_SLICES = 6; // Top 5 + "Others"
    public static final int OTHERS_INDEX = 5;

    private static final float STROKE_DP = 28f;
    private static final float POP_DP = 7f;
    private static final float GAP_DEG = 2f;
    private static final long SWEEP_MS = 700L;
    private static final long MORPH_MS = 300L;
    private static final long POP_MS = 220L;
    private static final float MIN_CONTRAST = 3.2f;
    private static final float[] HUE_OFFSETS = {0f, 28f, -26f, 58f, -54f};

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

    /**
     * Derives 5 harmonious colors from the user's accent hue family with >= 3:1 contrast
     * against the current card background (Light, Dark, Eye Comfort), plus "Others" as
     * text_secondary at 40% alpha.
     */
    @NonNull
    public static int[] resolveSliceColors(@NonNull Context context) {
        int[] out = new int[MAX_SLICES];
        int cardBg = resolveCardBackgroundColor(context);
        boolean darkCard = ColorUtils.calculateLuminance(cardBg) < 0.35d;
        int accent = ThemePaletteManager.resolvePrimaryColor(context);
        float[] baseHsv = new float[3];
        Color.colorToHSV(accent, baseHsv);

        float baseHue = baseHsv[0];
        float baseSat = Math.max(0.45f, Math.min(0.85f, baseHsv[1]));
        if (darkCard && ThemePaletteManager.isEyeComfortEnabled(context)) {
            baseSat = Math.min(baseSat, 0.62f);
        }

        for (int i = 0; i < 5; i++) {
            float hue = (baseHue + HUE_OFFSETS[i] + 360f) % 360f;
            float sat = Math.max(0.38f, Math.min(0.85f, baseSat - (i * 0.04f)));
            float val = darkCard ? (0.86f - (i % 2) * 0.08f) : (0.72f - (i % 2) * 0.08f);
            int candidate = Color.HSVToColor(new float[]{hue, sat, val});
            out[i] = ensureMinContrast(candidate, cardBg, darkCard, MIN_CONTRAST);
        }

        int textSecondary = ThemePaletteManager.resolveColorForTheme(
                context, ContextCompat.getColor(context, R.color.text_secondary));
        out[OTHERS_INDEX] = ColorUtils.setAlphaComponent(textSecondary, Math.round(255f * 0.40f));
        return out;
    }

    private static int ensureMinContrast(int color, int background, boolean lighten, float targetRatio) {
        if (ColorUtils.calculateContrast(color, background) >= targetRatio) {
            return color;
        }
        float[] hsl = new float[3];
        ColorUtils.colorToHSL(color, hsl);
        int best = color;
        for (int step = 0; step < 18; step++) {
            hsl[2] = lighten ? Math.min(0.92f, hsl[2] + 0.04f) : Math.max(0.16f, hsl[2] - 0.04f);
            int candidate = ColorUtils.HSLToColor(hsl);
            best = candidate;
            if (ColorUtils.calculateContrast(candidate, background) >= targetRatio) {
                return candidate;
            }
        }
        return best;
    }

    public void refreshThemeColors() {
        Context ctx = getContext();
        int[] resolved = resolveSliceColors(ctx);
        System.arraycopy(resolved, 0, sliceColors, 0, MAX_SLICES);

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