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

    private static final float STROKE_DP = 30f;
    private static final float POP_DP = 6f;
    private static final float GAP_DEG = 2f;
    private static final float MIN_GAP_SLICE_DEG = 4f;
    private static final long SWEEP_MS = 700L;
    private static final long MORPH_MS = 300L;
    private static final long POP_MS = 220L;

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
    }
}