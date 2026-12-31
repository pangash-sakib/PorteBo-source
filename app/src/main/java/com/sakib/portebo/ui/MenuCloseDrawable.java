package com.sakib.portebo.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.animation.Interpolator;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import com.sakib.portebo.R;
import com.sakib.portebo.util.AnimUtils;

public final class MenuCloseDrawable extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int sizePx;
    private final int baseColor;
    private int resolvedColor;
    private ColorStateList tintList;
    private ColorFilter colorFilter;
    private int globalAlpha = 255;
    private float progress = 0f;
    private ValueAnimator animator;

    public MenuCloseDrawable(@NonNull Context context) {
        sizePx = ThemePaletteManager.dpToPx(context, 24);
        baseColor = ThemeColors.get(context, R.color.text_primary);
        resolvedColor = baseColor;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    public void refreshTheme(@NonNull Context context) {
        int next = ThemeColors.get(context, R.color.text_primary);
        if (next != baseColor || (tintList == null && resolvedColor != next)) {
            baseColor = next;
            resolvedColor = tintList != null ? tintList.getColorForState(getState(), baseColor) : baseColor;
            invalidateSelf();
        }
    }

    public float getProgress() {
        return progress;
    }

    public void setProgress(float value) {
        float clamped = Math.max(0f, Math.min(1f, value));
        if (progress != clamped) {
            progress = clamped;
            invalidateSelf();
        }
    }

    public void animateTo(
            float target,
            long durationMs,
            @NonNull Interpolator interpolator,
            @NonNull Context context
    ) {
        float clampedTarget = Math.max(0f, Math.min(1f, target));
        cancelAnimation();
        if (!AnimUtils.areAnimationsEnabled(context) || durationMs <= 0L) {
            setProgress(clampedTarget);
            return;
        }
        if (Math.abs(progress - clampedTarget) < 0.001f) {
            setProgress(clampedTarget);
            return;
        }
        animator = ValueAnimator.ofFloat(progress, clampedTarget);
        animator.setDuration(durationMs);
        animator.setInterpolator(interpolator);
        animator.addUpdateListener(anim -> setProgress((float) anim.getAnimatedValue()));
        animator.start();
    }

    public void snapTo(float target) {
        cancelAnimation();
        setProgress(target);
    }

    public void cancelAnimation() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect bounds = getBounds();
        int w = bounds.width();
        int h = bounds.height();
        if (w <= 0 || h <= 0) return;

        float size = Math.min(w, h);
        float unit = size / 24f;
        float cx = bounds.exactCenterX();
        float cy = bounds.exactCenterY();

        int baseAlpha = Color.alpha(resolvedColor);
        int topBotAlpha = (baseAlpha * globalAlpha) / 255;
        float midFactor = Math.max(0f, Math.min(1f, 1f - progress * 1.4f));
        int midAlpha = Math.round(topBotAlpha * midFactor);

        paint.setStrokeWidth(2f * unit);
        paint.setColor(resolvedColor);
        paint.setColorFilter(colorFilter);

        // Top bar -> first diagonal of X
        float topY = lerp(-5f, 0f, progress) * unit;
        float topHalf = lerp(8f, 7.5f, progress) * unit;
        float topRot = lerp(0f, 45f, progress);
        paint.setAlpha(topBotAlpha);
        canvas.save();
        canvas.translate(cx, cy + topY);
        canvas.rotate(topRot);
        canvas.drawLine(-topHalf, 0f, topHalf, 0f, paint);
        canvas.restore();

        // Middle bar fades and collapses
        if (midAlpha > 0) {
            float midHalf = lerp(8f, 0f, progress) * unit;
            paint.setAlpha(midAlpha);
            canvas.drawLine(cx - midHalf, cy, cx + midHalf, cy, paint);
        }

        // Bottom bar -> second diagonal of X
        float botY = lerp(5f, 0f, progress) * unit;
        float botHalf = lerp(8f, 7.5f, progress) * unit;
        float botRot = lerp(0f, -45f, progress);
        paint.setAlpha(topBotAlpha);
        canvas.save();
        canvas.translate(cx, cy + botY);
        canvas.rotate(botRot);
        canvas.drawLine(-botHalf, 0f, botHalf, 0f, paint);
        canvas.restore();
    }

    private static float lerp(float start, float end, float t) {
        return start + (end - start) * t;
    }

    @Override
    public int getIntrinsicWidth() {
        return sizePx;
    }

    @Override
    public int getIntrinsicHeight() {
        return sizePx;
    }

    @Override
    public void setAlpha(int alpha) {
        int clamped = Math.max(0, Math.min(255, alpha));
        if (globalAlpha != clamped) {
            globalAlpha = clamped;
            invalidateSelf();
        }
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        this.colorFilter = colorFilter;
        invalidateSelf();
    }

    @Override
    public void setTintList(@Nullable ColorStateList tint) {
        tintList = tint;
        resolvedColor = tintList != null ? tintList.getColorForState(getState(), baseColor) : baseColor;
        invalidateSelf();
    }

    @Override
    public boolean isStateful() {
        return tintList != null && tintList.isStateful();
    }

    @Override
    protected boolean onStateChange(@NonNull int[] state) {
        if (tintList != null) {
            int next = tintList.getColorForState(state, baseColor);
            if (next != resolvedColor) {
                resolvedColor = next;
                invalidateSelf();
                return true;
            }
        }
        return super.onStateChange(state);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}