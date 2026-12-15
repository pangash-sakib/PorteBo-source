package com.sakib.portebo.util;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;
import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import com.sakib.portebo.R;

public class SuccessTickView extends View {
    private static final long CIRCLE_DURATION_MS = 220L;
    private static final long TICK_DURATION_MS = 160L;
    private static final long POP_DURATION_MS = 90L;

    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arcBounds = new RectF();
    private final Path tickFullPath = new Path();
    private final Path tickSegmentPath = new Path();
    private final PathMeasure tickMeasure = new PathMeasure();

    private float tickLength = 0f;
    private float circleProgress = 0f;
    private float tickProgress = 0f;
    private boolean drawCircle = true;
    @ColorInt
    private int tickColor;
    @Nullable
    private AnimatorSet runningSet;

    public SuccessTickView(Context context) {
        super(context);
        init(context);
    }

    public SuccessTickView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public SuccessTickView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        tickColor = ContextCompat.getColor(context, R.color.tier_whitelist);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
        strokePaint.setColor(tickColor);
        fillPaint.setStyle(Paint.Style.FILL);
    }

    public void setColor(@ColorInt int color) {
        tickColor = color;
        strokePaint.setColor(tickColor);
        invalidate();
    }

    public void setCircleVisible(boolean visible) {
        if (this.drawCircle != visible) {
            this.drawCircle = visible;
            invalidate();
        }
    }

    public void play() {
        cancelAnimations();
        if (!AnimUtils.areAnimationsEnabled(getContext())) {
            showCompleted();
            return;
        }
        circleProgress = drawCircle ? 0f : 1f;
        tickProgress = 0f;
        setScaleX(1f);
        setScaleY(1f);
        invalidate();

        ValueAnimator circleAnim = ValueAnimator.ofFloat(0f, 1f);
        circleAnim.setDuration(CIRCLE_DURATION_MS);
        circleAnim.setInterpolator(AnimUtils.FAST_OUT_SLOW_IN);
        circleAnim.addUpdateListener(anim -> {
            circleProgress = (float) anim.getAnimatedValue();
            invalidate();
        });

        ValueAnimator tickAnim = ValueAnimator.ofFloat(0f, 1f);
        tickAnim.setDuration(TICK_DURATION_MS);
        tickAnim.setInterpolator(AnimUtils.DECELERATE);
        tickAnim.addUpdateListener(anim -> {
            tickProgress = (float) anim.getAnimatedValue();
            invalidate();
        });

        ObjectAnimator popAnim = ObjectAnimator.ofPropertyValuesHolder(
                this,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.14f, 1f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.14f, 1f)
        );
        popAnim.setDuration(POP_DURATION_MS);
        popAnim.setInterpolator(AnimUtils.DECELERATE);

        AnimatorSet set = new AnimatorSet();
        if (drawCircle) {
            set.playSequentially(circleAnim, tickAnim, popAnim);
        } else {
            set.playSequentially(tickAnim, popAnim);
        }
        set.addListener(new AnimatorListenerAdapter() {
            private boolean canceled = false;

            @Override
            public void onAnimationCancel(Animator animation) {
                canceled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (runningSet == animation) {
                    runningSet = null;
                }
                if (!canceled) {
                    circleProgress = 1f;
                    tickProgress = 1f;
                    setScaleX(1f);
                    setScaleY(1f);
                    invalidate();
                }
            }
        });
        runningSet = set;
        set.start();
    }

    public void showCompleted() {
        cancelAnimations();
        circleProgress = 1f;
        tickProgress = 1f;
        setScaleX(1f);
        setScaleY(1f);
        invalidate();
    }

    public void reset() {
        cancelAnimations();
        circleProgress = 0f;
        tickProgress = 0f;
        setScaleX(1f);
        setScaleY(1f);
        invalidate();
    }

    private void cancelAnimations() {
        if (runningSet != null) {
            runningSet.cancel();
            runningSet = null;
        }
        animate().cancel();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int defaultPx = dpToPx(24f);
        int w = resolveSize(defaultPx + getPaddingLeft() + getPaddingRight(), widthMeasureSpec);
        int h = resolveSize(defaultPx + getPaddingTop() + getPaddingBottom(), heightMeasureSpec);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        setPivotX(w * 0.5f);
        setPivotY(h * 0.5f);

        int availW = Math.max(0, w - getPaddingLeft() - getPaddingRight());
        int availH = Math.max(0, h - getPaddingTop() - getPaddingBottom());
        int size = Math.min(availW, availH);
        float cx = getPaddingLeft() + availW * 0.5f;
        float cy = getPaddingTop() + availH * 0.5f;
        float strokeWidth = Math.max(dpToPx(2f), size * 0.085f);
        strokePaint.setStrokeWidth(strokeWidth);
        float radius = Math.max(0f, (size - strokeWidth) * 0.5f - dpToPx(0.5f));
        arcBounds.set(cx - radius, cy - radius, cx + radius, cy + radius);

        tickFullPath.reset();
        tickFullPath.moveTo(cx - radius * 0.42f, cy + radius * 0.03f);
        tickFullPath.lineTo(cx - radius * 0.10f, cy + radius * 0.35f);
        tickFullPath.lineTo(cx + radius * 0.46f, cy - radius * 0.30f);
        tickMeasure.setPath(tickFullPath, false);
        tickLength = tickMeasure.getLength();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (arcBounds.width() <= 0f || arcBounds.height() <= 0f) {
            return;
        }
        if (drawCircle && circleProgress > 0f) {
            fillPaint.setColor(ColorUtils.setAlphaComponent(tickColor, Math.round(26f * circleProgress)));
            canvas.drawOval(arcBounds, fillPaint);
            canvas.drawArc(arcBounds, -90f, 360f * circleProgress, false, strokePaint);
        }
        if (tickProgress > 0f && tickLength > 0f) {
            tickSegmentPath.reset();
            tickMeasure.getSegment(0f, tickLength * tickProgress, tickSegmentPath, true);
            canvas.drawPath(tickSegmentPath, strokePaint);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelAnimations();
        super.onDetachedFromWindow();
    }

    private int dpToPx(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    public static final class TickDrawable extends Drawable {
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arcBounds = new RectF();
        private final Path tickFullPath = new Path();
        private final Path tickSegmentPath = new Path();
        private final PathMeasure tickMeasure = new PathMeasure();
        private final int intrinsicSizePx;
        private final float density;

        private float cx = 0f;
        private float cy = 0f;
        private float tickLength = 0f;
        private float circleProgress = 0f;
        private float tickProgress = 0f;
        private float popScale = 1f;
        private int drawableAlpha = 255;
        @ColorInt
        private int tickColor;
        @Nullable
        private ColorStateList tintList;
        @Nullable
        private AnimatorSet runningSet;

        public TickDrawable(Context context, int sizePx) {
            this.intrinsicSizePx = sizePx;
            this.density = context.getResources().getDisplayMetrics().density;
            this.tickColor = ContextCompat.getColor(context, R.color.tier_whitelist);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            fillPaint.setStyle(Paint.Style.FILL);
        }

        public void play(Context context, @Nullable Runnable onDrawComplete) {
            cancel();
            if (!AnimUtils.areAnimationsEnabled(context)) {
                showCompleted();
                if (onDrawComplete != null) onDrawComplete.run();
                return;
            }
            circleProgress = 0f;
            tickProgress = 0f;
            popScale = 1f;
            invalidateSelf();

            ValueAnimator circleAnim = ValueAnimator.ofFloat(0f, 1f);
            circleAnim.setDuration(CIRCLE_DURATION_MS);
            circleAnim.setInterpolator(AnimUtils.FAST_OUT_SLOW_IN);
            circleAnim.addUpdateListener(anim -> {
                circleProgress = (float) anim.getAnimatedValue();
                invalidateSelf();
            });

            ValueAnimator tickAnim = ValueAnimator.ofFloat(0f, 1f);
            tickAnim.setDuration(TICK_DURATION_MS);
            tickAnim.setInterpolator(AnimUtils.DECELERATE);
            tickAnim.addUpdateListener(anim -> {
                tickProgress = (float) anim.getAnimatedValue();
                invalidateSelf();
            });

            ValueAnimator popAnim = ValueAnimator.ofFloat(1f, 1.14f, 1f);
            popAnim.setDuration(POP_DURATION_MS);
            popAnim.setInterpolator(AnimUtils.DECELERATE);
            popAnim.addUpdateListener(anim -> {
                popScale = (float) anim.getAnimatedValue();
                invalidateSelf();
            });

            AnimatorSet set = new AnimatorSet();
            set.playSequentially(circleAnim, tickAnim, popAnim);
            set.addListener(new AnimatorListenerAdapter() {
                private boolean canceled = false;

                @Override
                public void onAnimationCancel(Animator animation) {
                    canceled = true;
                }

                @Override
                public void onAnimationEnd(Animator animation) {
                    if (runningSet == animation) {
                        runningSet = null;
                    }
                    if (!canceled) {
                        circleProgress = 1f;
                        tickProgress = 1f;
                        popScale = 1f;
                        invalidateSelf();
                        if (onDrawComplete != null) onDrawComplete.run();
                    }
                }
            });
            runningSet = set;
            set.start();
        }

        public void showCompleted() {
            cancel();
            circleProgress = 1f;
            tickProgress = 1f;
            popScale = 1f;
            invalidateSelf();
        }

        public void cancel() {
            if (runningSet != null) {
                runningSet.cancel();
                runningSet = null;
            }
        }

        @Override
        protected void onBoundsChange(@NonNull Rect bounds) {
            super.onBoundsChange(bounds);
            int w = Math.max(0, bounds.width());
            int h = Math.max(0, bounds.height());
            int size = Math.min(w, h);
            cx = bounds.left + w * 0.5f;
            cy = bounds.top + h * 0.5f;
            float strokeWidth = Math.max(density * 1.6f, size * 0.095f);
            strokePaint.setStrokeWidth(strokeWidth);
            float radius = Math.max(0f, (size - strokeWidth) * 0.5f - density * 0.5f);
            arcBounds.set(cx - radius, cy - radius, cx + radius, cy + radius);

            tickFullPath.reset();
            tickFullPath.moveTo(cx - radius * 0.42f, cy + radius * 0.03f);
            tickFullPath.lineTo(cx - radius * 0.10f, cy + radius * 0.35f);
            tickFullPath.lineTo(cx + radius * 0.46f, cy - radius * 0.30f);
            tickMeasure.setPath(tickFullPath, false);
            tickLength = tickMeasure.getLength();
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (drawableAlpha <= 0 || arcBounds.width() <= 0f || arcBounds.height() <= 0f) {
                return;
            }
            int save = canvas.save();
            if (popScale != 1f) {
                canvas.scale(popScale, popScale, cx, cy);
            }
            int baseAlpha = Color.alpha(tickColor);
            float alphaFactor = (baseAlpha / 255f) * (drawableAlpha / 255f);
            if (circleProgress > 0f) {
                fillPaint.setColor(ColorUtils.setAlphaComponent(tickColor, Math.round(26f * circleProgress * alphaFactor)));
                canvas.drawOval(arcBounds, fillPaint);
                strokePaint.setColor(ColorUtils.setAlphaComponent(tickColor, Math.round(255f * alphaFactor)));
                canvas.drawArc(arcBounds, -90f, 360f * circleProgress, false, strokePaint);
            }
            if (tickProgress > 0f && tickLength > 0f) {
                strokePaint.setColor(ColorUtils.setAlphaComponent(tickColor, Math.round(255f * alphaFactor)));
                tickSegmentPath.reset();
                tickMeasure.getSegment(0f, tickLength * tickProgress, tickSegmentPath, true);
                canvas.drawPath(tickSegmentPath, strokePaint);
            }
            canvas.restoreToCount(save);
        }

        @Override
        public void setAlpha(int alpha) {
            int clamped = Math.max(0, Math.min(255, alpha));
            if (drawableAlpha != clamped) {
                drawableAlpha = clamped;
                invalidateSelf();
            }
        }

        @Override
        public int getAlpha() {
            return drawableAlpha;
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            strokePaint.setColorFilter(colorFilter);
            fillPaint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public void setTint(@ColorInt int tintColor) {
            tintList = ColorStateList.valueOf(tintColor);
            tickColor = tintColor;
            invalidateSelf();
        }

        @Override
        public void setTintList(@Nullable ColorStateList tint) {
            tintList = tint;
            if (tint != null) {
                tickColor = tint.getColorForState(getState(), tint.getDefaultColor());
                invalidateSelf();
            }
        }

        @Override
        public boolean isStateful() {
            return tintList != null && tintList.isStateful();
        }

        @Override
        protected boolean onStateChange(@NonNull int[] state) {
            if (tintList != null) {
                int next = tintList.getColorForState(state, tintList.getDefaultColor());
                if (next != tickColor) {
                    tickColor = next;
                    invalidateSelf();
                    return true;
                }
            }
            return super.onStateChange(state);
        }

        @NonNull
        @Override
        public Drawable mutate() {
            return this;
        }

        @Override
        public int getIntrinsicWidth() {
            return intrinsicSizePx;
        }

        @Override
        public int getIntrinsicHeight() {
            return intrinsicSizePx;
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}