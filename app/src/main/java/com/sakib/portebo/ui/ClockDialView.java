package com.sakib.portebo.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import com.sakib.portebo.R;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.BengaliDateFormat;
import java.util.Locale;

public class ClockDialView extends View {
    public interface OnTimeChangedListener {
        void onTimeChanged(int hour, int minute, boolean autoAdvanceToMinute);
    }

    private static final long HAND_SWEEP_MS = 210L;
    private static final long SELECTOR_SCALE_MS = 180L;
    private static final long LABEL_FADE_MS = 180L;

    private final Paint facePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint selectorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outerTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint selectedTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int hour = 18;
    private int minute = 0;
    private boolean selectingHour = true;
    private OnTimeChangedListener listener;

    private float currentAngleDeg = 180f;
    private float selectorScale = 1f;
    private float labelsAlpha = 1f;
    private float downX;
    private float downY;
    private float touchSlop;
    private boolean isDragging;
    private ValueAnimator sweepAnimator;
    private ValueAnimator selectorAnimator;
    private ValueAnimator labelAnimator;

    public ClockDialView(Context context) {
        super(context);
        init();
    }

    public ClockDialView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public ClockDialView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        touchSlop = Math.max(8f, ViewConfiguration.get(getContext()).getScaledTouchSlop());
        facePaint.setStyle(Paint.Style.FILL);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(dp(1f));
        handPaint.setStyle(Paint.Style.STROKE);
        handPaint.setStrokeWidth(dp(2.5f));
        handPaint.setStrokeCap(Paint.Cap.ROUND);
        selectorPaint.setStyle(Paint.Style.FILL);
        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(Color.WHITE);
        outerTextPaint.setTextAlign(Paint.Align.CENTER);
        outerTextPaint.setTextSize(sp(15f));
        selectedTextPaint.setTextAlign(Paint.Align.CENTER);
        selectedTextPaint.setTextSize(sp(15f));
        selectedTextPaint.setFakeBoldText(true);
        selectedTextPaint.setColor(Color.WHITE);
        currentAngleDeg = getTargetAngleDeg();
    }

    public void setOnTimeChangedListener(@Nullable OnTimeChangedListener listener) {
        this.listener = listener;
    }

    public void setTime(int hour, int minute) {
        int nextHour = Math.max(0, Math.min(23, hour));
        int nextMinute = Math.max(0, Math.min(59, minute));
        boolean changed = (this.hour != nextHour || this.minute != nextMinute);
        this.hour = nextHour;
        this.minute = nextMinute;
        if (changed && isLaidOut() && AnimUtils.areAnimationsEnabled(getContext())) {
            animateHandTo(getTargetAngleDeg(), true);
        } else {
            cancelHandAndSelectorAnimations();
            currentAngleDeg = getTargetAngleDeg();
            selectorScale = 1f;
            invalidate();
        }
    }

    public boolean isPm() {
        return hour >= 12;
    }

    public void setPm(boolean pm) {
        int base = hour % 12;
        int nextHour = pm ? (12 + base) : base;
        if (this.hour != nextHour) {
            this.hour = nextHour;
            if (isLaidOut() && AnimUtils.areAnimationsEnabled(getContext())) {
                animateLabelsCrossfade();
            } else {
                labelsAlpha = 1f;
                invalidate();
            }
        }
    }

    public void setSelectingHour(boolean selectingHour) {
        if (this.selectingHour != selectingHour) {
            this.selectingHour = selectingHour;
            if (isLaidOut() && AnimUtils.areAnimationsEnabled(getContext())) {
                animateHandTo(getTargetAngleDeg(), true);
                animateLabelsCrossfade();
            } else {
                cancelAllAnimations();
                currentAngleDeg = getTargetAngleDeg();
                selectorScale = 1f;
                labelsAlpha = 1f;
                invalidate();
            }
        }
    }

    public boolean isSelectingHour() {
        return selectingHour;
    }

    private float getTargetAngleDeg() {
        return selectingHour ? ((hour % 12) * 30f) : (minute * 6f);
    }

    private static float normalizeDeg(float deg) {
        float mod = deg % 360f;
        return mod < 0f ? mod + 360f : mod;
    }

    private void animateHandTo(float targetDeg, boolean animateSelector) {
        if (sweepAnimator != null) {
            sweepAnimator.cancel();
            sweepAnimator = null;
        }
        if (!isLaidOut() || !AnimUtils.areAnimationsEnabled(getContext())) {
            currentAngleDeg = normalizeDeg(targetDeg);
            selectorScale = 1f;
            invalidate();
            return;
        }
        float start = normalizeDeg(currentAngleDeg);
        float target = normalizeDeg(targetDeg);
        float delta = ((target - start) % 360f + 540f) % 360f - 180f;
        if (Math.abs(delta) < 0.5f) {
            currentAngleDeg = target;
            if (animateSelector) {
                animateSelectorCircle();
            } else {
                invalidate();
            }
            return;
        }
        float end = start + delta;
        sweepAnimator = ValueAnimator.ofFloat(start, end);
        sweepAnimator.setDuration(HAND_SWEEP_MS);
        sweepAnimator.setInterpolator(AnimUtils.DECELERATE);
        sweepAnimator.addUpdateListener(anim -> {
            currentAngleDeg = (float) anim.getAnimatedValue();
            invalidate();
        });
        sweepAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                currentAngleDeg = normalizeDeg(currentAngleDeg);
                if (sweepAnimator == animation) {
                    sweepAnimator = null;
                }
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                if (sweepAnimator == animation) {
                    sweepAnimator = null;
                }
            }
        });
        sweepAnimator.start();
        if (animateSelector) {
            animateSelectorCircle();
        }
    }

    private void animateSelectorCircle() {
        if (selectorAnimator != null) {
            selectorAnimator.cancel();
            selectorAnimator = null;
        }
        if (!isLaidOut() || !AnimUtils.areAnimationsEnabled(getContext())) {
            selectorScale = 1f;
            invalidate();
            return;
        }
        selectorAnimator = ValueAnimator.ofFloat(0.8f, 1f);
        selectorAnimator.setDuration(SELECTOR_SCALE_MS);
        selectorAnimator.setInterpolator(AnimUtils.DECELERATE);
        selectorAnimator.addUpdateListener(anim -> {
            selectorScale = (float) anim.getAnimatedValue();
            invalidate();
        });
        selectorAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                selectorScale = 1f;
                if (selectorAnimator == animation) {
                    selectorAnimator = null;
                }
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                if (selectorAnimator == animation) {
                    selectorAnimator = null;
                }
            }
        });
        selectorAnimator.start();
    }

    private void animateLabelsCrossfade() {
        if (labelAnimator != null) {
            labelAnimator.cancel();
            labelAnimator = null;
        }
        if (!isLaidOut() || !AnimUtils.areAnimationsEnabled(getContext())) {
            labelsAlpha = 1f;
            invalidate();
            return;
        }
        labelAnimator = ValueAnimator.ofFloat(0f, 1f);
        labelAnimator.setDuration(LABEL_FADE_MS);
        labelAnimator.setInterpolator(AnimUtils.DECELERATE);
        labelAnimator.addUpdateListener(anim -> {
            labelsAlpha = (float) anim.getAnimatedValue();
            invalidate();
        });
        labelAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                labelsAlpha = 1f;
                if (labelAnimator == animation) {
                    labelAnimator = null;
                }
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                labelsAlpha = 1f;
                if (labelAnimator == animation) {
                    labelAnimator = null;
                }
            }
        });
        labelAnimator.start();
    }

    private void cancelHandAndSelectorAnimations() {
        if (sweepAnimator != null) {
            sweepAnimator.cancel();
            sweepAnimator = null;
        }
        if (selectorAnimator != null) {
            selectorAnimator.cancel();
            selectorAnimator = null;
        }
    }

    private void cancelAllAnimations() {
        cancelHandAndSelectorAnimations();
        if (labelAnimator != null) {
            labelAnimator.cancel();
            labelAnimator = null;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelAllAnimations();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        Context ctx = getContext();
        int width = getWidth();
        int height = getHeight();
        float cx = width / 2f;
        float cy = height / 2f;
        float radius = Math.min(width, height) / 2f - dp(4f);
        if (radius <= 0f) return;

        int accent = ThemePaletteManager.resolvePrimaryColor(ctx);
        int onAccent = ThemePaletteManager.isPaletteActive(ctx)
                ? ThemePaletteManager.resolveAccentOnFillColor(ctx)
                : Color.WHITE;
        facePaint.setColor(ThemeColors.get(ctx, R.color.bg_card_subtle));
        borderPaint.setColor(ThemeColors.get(ctx, R.color.border_card));
        outerTextPaint.setColor(ThemeColors.get(ctx, R.color.text_primary));
        handPaint.setColor(accent);
        selectorPaint.setColor(accent);
        dotPaint.setColor(onAccent);
        selectedTextPaint.setColor(onAccent);

        canvas.drawCircle(cx, cy, radius, facePaint);
        canvas.drawCircle(cx, cy, radius, borderPaint);

        float outerR = radius * 0.78f;
        double targetRad = Math.toRadians(currentAngleDeg);
        float selX = cx + (float) (outerR * Math.sin(targetRad));
        float selY = cy - (float) (outerR * Math.cos(targetRad));

        canvas.drawLine(cx, cy, selX, selY, handPaint);
        canvas.drawCircle(cx, cy, dp(4f), selectorPaint);
        float selR = dp(18f) * selectorScale;
        canvas.drawCircle(selX, selY, selR, selectorPaint);
        if (ThemePaletteManager.isPaletteAccentLowContrast(ctx)) {
            borderPaint.setColor(ThemePaletteManager.resolveAccentTextColor(ctx));
            canvas.drawCircle(selX, selY, selR, borderPaint);
            borderPaint.setColor(ThemeColors.get(ctx, R.color.border_card));
        }

        int alphaInt = Math.max(0, Math.min(255, Math.round(255f * labelsAlpha)));
        outerTextPaint.setAlpha(alphaInt);
        selectedTextPaint.setAlpha(alphaInt);

        if (selectingHour) {
            int activeHour12 = (hour % 12 == 0) ? 12 : (hour % 12);
            for (int i = 0; i < 12; i++) {
                int outerVal = (i == 0) ? 12 : i;
                double rad = Math.toRadians(i * 30.0);
                float tx = cx + (float) (outerR * Math.sin(rad));
                float ty = cy - (float) (outerR * Math.cos(rad));
                String label = BengaliDateFormat.digits(ctx, String.valueOf(outerVal));
                drawCenteredText(canvas, label, tx, ty, activeHour12 == outerVal ? selectedTextPaint : outerTextPaint);
            }
        } else {
            for (int i = 0; i < 12; i++) {
                int minVal = i * 5;
                double rad = Math.toRadians(i * 30.0);
                float tx = cx + (float) (outerR * Math.sin(rad));
                float ty = cy - (float) (outerR * Math.cos(rad));
                String label = BengaliDateFormat.digits(ctx, String.format(Locale.US, "%02d", minVal));
                drawCenteredText(canvas, label, tx, ty, minute == minVal ? selectedTextPaint : outerTextPaint);
            }
            if (minute % 5 != 0) {
                canvas.drawCircle(selX, selY, dp(3.5f) * selectorScale, dotPaint);
            }
        }

        outerTextPaint.setAlpha(255);
        selectedTextPaint.setAlpha(255);
    }

    private void drawCenteredText(Canvas canvas, String text, float x, float y, Paint paint) {
        Paint.FontMetrics fm = paint.getFontMetrics();
        float baseline = y - (fm.ascent + fm.descent) / 2f;
        canvas.drawText(text, x, baseline, paint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            downX = event.getX();
            downY = event.getY();
            isDragging = false;
            applyTouchAngle(downX, downY, false, true);
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            float x = event.getX();
            float y = event.getY();
            if (!isDragging && Math.hypot(x - downX, y - downY) > touchSlop) {
                isDragging = true;
            }
            if (isDragging) {
                applyTouchAngle(x, y, false, false);
            }
            return true;
        }
        if (action == MotionEvent.ACTION_UP) {
            if (isDragging) {
                applyTouchAngle(event.getX(), event.getY(), true, false);
            } else if (listener != null) {
                listener.onTimeChanged(hour, minute, selectingHour);
            }
            isDragging = false;
            return true;
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            isDragging = false;
            return true;
        }
        return super.onTouchEvent(event);
    }

    private void applyTouchAngle(float x, float y, boolean isUp, boolean animateTap) {
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float radius = Math.min(getWidth(), getHeight()) / 2f - dp(4f);
        if (radius <= 0f) return;

        float dx = x - cx;
        float dy = y - cy;
        double angleDeg = Math.toDegrees(Math.atan2(dx, -dy));
        if (angleDeg < 0.0) angleDeg += 360.0;

        boolean changed;
        if (selectingHour) {
            int step = ((int) Math.round(angleDeg / 30.0)) % 12;
            int nextHour = isPm() ? (step == 0 ? 12 : 12 + step) : (step == 0 ? 0 : step);
            changed = (nextHour != hour);
            hour = nextHour;
        } else {
            int nextMinute = ((int) Math.round(angleDeg / 6.0)) % 60;
            changed = (nextMinute != minute);
            minute = nextMinute;
        }

        if (animateTap && !isDragging) {
            animateHandTo(getTargetAngleDeg(), true);
        } else {
            cancelHandAndSelectorAnimations();
            currentAngleDeg = getTargetAngleDeg();
            selectorScale = 1f;
            invalidate();
        }

        if ((changed || isUp) && listener != null) {
            listener.onTimeChanged(hour, minute, isUp && selectingHour);
        }
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return value * getResources().getDisplayMetrics().scaledDensity;
    }
}