package com.sakib.portebo.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import com.sakib.portebo.R;
import com.sakib.portebo.util.BengaliDateFormat;
import java.util.Locale;

public class ClockDialView extends View {
    public interface OnTimeChangedListener {
        void onTimeChanged(int hour, int minute, boolean autoAdvanceToMinute);
    }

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
    }

    public void setOnTimeChangedListener(@Nullable OnTimeChangedListener listener) {
        this.listener = listener;
    }

    public void setTime(int hour, int minute) {
        this.hour = Math.max(0, Math.min(23, hour));
        this.minute = Math.max(0, Math.min(59, minute));
        invalidate();
    }

    public boolean isPm() {
        return hour >= 12;
    }

    public void setPm(boolean pm) {
        int base = hour % 12;
        int nextHour = pm ? (12 + base) : base;
        if (this.hour != nextHour) {
            this.hour = nextHour;
            invalidate();
        }
    }

    public void setSelectingHour(boolean selectingHour) {
        if (this.selectingHour != selectingHour) {
            this.selectingHour = selectingHour;
            invalidate();
        }
    }

    public boolean isSelectingHour() {
        return selectingHour;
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
        facePaint.setColor(ContextCompat.getColor(ctx, R.color.bg_card_subtle));
        borderPaint.setColor(ContextCompat.getColor(ctx, R.color.border_card));
        outerTextPaint.setColor(ContextCompat.getColor(ctx, R.color.text_primary));
        handPaint.setColor(accent);
        selectorPaint.setColor(accent);

        canvas.drawCircle(cx, cy, radius, facePaint);
        canvas.drawCircle(cx, cy, radius, borderPaint);

        float outerR = radius * 0.78f;
        double targetDeg = selectingHour ? ((hour % 12) * 30.0) : (minute * 6.0);
        double targetRad = Math.toRadians(targetDeg);
        float selX = cx + (float) (outerR * Math.sin(targetRad));
        float selY = cy - (float) (outerR * Math.cos(targetRad));

        canvas.drawLine(cx, cy, selX, selY, handPaint);
        canvas.drawCircle(cx, cy, dp(4f), selectorPaint);
        canvas.drawCircle(selX, selY, dp(18f), selectorPaint);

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
                canvas.drawCircle(selX, selY, dp(3.5f), dotPaint);
            }
        }
    }

    private void drawCenteredText(Canvas canvas, String text, float x, float y, Paint paint) {
        Paint.FontMetrics fm = paint.getFontMetrics();
        float baseline = y - (fm.ascent + fm.descent) / 2f;
        canvas.drawText(text, x, baseline, paint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN && getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        if (action == MotionEvent.ACTION_DOWN
                || action == MotionEvent.ACTION_MOVE
                || action == MotionEvent.ACTION_UP) {
            updateFromTouch(event.getX(), event.getY(), action == MotionEvent.ACTION_UP);
            return true;
        }
        return super.onTouchEvent(event);
    }

    private void updateFromTouch(float x, float y, boolean isUp) {
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float radius = Math.min(getWidth(), getHeight()) / 2f - dp(4f);
        if (radius <= 0f) return;

        float dx = x - cx;
        float dy = y - cy;
        double angleDeg = Math.toDegrees(Math.atan2(dx, -dy));
        if (angleDeg < 0.0) angleDeg += 360.0;

        if (selectingHour) {
            int step = ((int) Math.round(angleDeg / 30.0)) % 12;
            hour = isPm() ? (step == 0 ? 12 : 12 + step) : (step == 0 ? 0 : step);
        } else {
            minute = ((int) Math.round(angleDeg / 6.0)) % 60;
        }
        invalidate();
        if (listener != null) {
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