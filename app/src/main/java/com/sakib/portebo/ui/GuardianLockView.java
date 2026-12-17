package com.sakib.portebo.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import androidx.annotation.ColorInt;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import com.sakib.portebo.R;
import com.sakib.portebo.util.AnimUtils;

public class GuardianLockView extends View {
    private static final float UNLOCK_LIFT_DP = 18f;
    private static final float UNLOCK_SWING_DEG = -28f;
    private static final float UNLOCK_LIFT_STIFFNESS = 820f;
    private static final float UNLOCK_LIFT_DAMPING = 0.325f;
    private static final float UNLOCK_SWING_STIFFNESS = 520f;
    private static final float UNLOCK_SWING_DAMPING = 0.58f;
    private static final long UNLOCK_SWING_DELAY_MS = 50L;
    private static final long UNLOCK_DISMISS_DELAY_MS = 350L;

    private static final long LOCK_SWING_MS = 110L;
    private static final long LOCK_DROP_MS = 145L;
    private static final long LOCK_BOUNCE_MS = 120L;
    private static final float LOCK_BOUNCE_DP = 2.2f;
    private static final long JIGGLE_MS = 320L;

    private static final int DARK_PRIMARY_TEXT = 0xFFF8FAFC;
    private static final int PAPER_PRIMARY_TEXT = 0xFFF5F3F0;

    private static final FloatPropertyCompat<GuardianLockView> LIFT_DP =
            new FloatPropertyCompat<GuardianLockView>("liftDp") {
                @Override
                public float getValue(GuardianLockView v) {
                    return v.liftDp;
                }

                @Override
                public void setValue(GuardianLockView v, float value) {
                    v.liftDp = value;
                    v.invalidate();
                }
            };

    private static final FloatPropertyCompat<GuardianLockView> SWING_DEG =
            new FloatPropertyCompat<GuardianLockView>("swingDeg") {
                @Override
                public float getValue(GuardianLockView v) {
                    return v.swingDeg;
                }

                @Override
                public void setValue(GuardianLockView v, float value) {
                    v.swingDeg = value;
                    v.invalidate();
                }
            };

    private final Paint bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shacklePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bodyRect = new RectF();
    private final RectF archRect = new RectF();
    private final RectF stemRect = new RectF();
    private final Path bodyPath = new Path();
    private final Path keyholePath = new Path();
    private final Path stemPath = new Path();
    private final Path shacklePath = new Path();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private float liftDp = 0f;
    private float swingDeg = 0f;
    private float jiggleDeg = 0f;
    private boolean locked = true;
    private boolean hasCustomColor = false;
    @ColorInt
    private int customColor = 0;

    @Nullable
    private SpringAnimation liftSpring;
    @Nullable
    private SpringAnimation swingSpring;
    @Nullable
    private ValueAnimator lockSwingAnim;
    @Nullable
    private ValueAnimator lockDropAnim;
    @Nullable
    private ValueAnimator lockBounceAnim;
    @Nullable
    private ValueAnimator jiggleAnim;
    @Nullable
    private Runnable pendingSwingStart;
    @Nullable
    private Runnable pendingUnlockEnd;

    public GuardianLockView(Context context) {
        super(context);
        init();
    }

    public GuardianLockView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public GuardianLockView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        bodyPaint.setStyle(Paint.Style.FILL);
        shacklePaint.setStyle(Paint.Style.STROKE);
        shacklePaint.setStrokeCap(Paint.Cap.ROUND);
        shacklePaint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setLockColor(@ColorInt int color) {
        hasCustomColor = true;
        customColor = color;
        invalidate();
    }

    public void clearLockColor() {
        hasCustomColor = false;
        invalidate();
    }

    public boolean isLocked() {
        return locked;
    }

    public void setLocked(boolean locked, boolean animate) {
        if (!animate || !AnimUtils.areAnimationsEnabled(getContext())) {
            cancelAnimations();
            this.locked = locked;
            liftDp = locked ? 0f : UNLOCK_LIFT_DP;
            swingDeg = locked ? 0f : UNLOCK_SWING_DEG;
            jiggleDeg = 0f;
            invalidate();
            return;
        }
        if (this.locked == locked) {
            return;
        }
        if (locked) {
            animateLock(null);
        } else {
            animateUnlock(null);
        }
    }

    public void animateUnlock(@Nullable Runnable onReadyToDismiss) {
        cancelAnimations();
        locked = false;
        jiggleDeg = 0f;
        if (!AnimUtils.areAnimationsEnabled(getContext())) {
            liftDp = UNLOCK_LIFT_DP;
            swingDeg = UNLOCK_SWING_DEG;
            invalidate();
            if (onReadyToDismiss != null) {
                onReadyToDismiss.run();
            }
            return;
        }

        SpringAnimation lift = new SpringAnimation(this, LIFT_DP);
        lift.setSpring(new SpringForce(UNLOCK_LIFT_DP)
                .setStiffness(UNLOCK_LIFT_STIFFNESS)
                .setDampingRatio(UNLOCK_LIFT_DAMPING));
        lift.setMinValue(0f);
        lift.setMaxValue(32f);
        liftSpring = lift;
        lift.animateToFinalPosition(UNLOCK_LIFT_DP);

        pendingSwingStart = () -> {
            pendingSwingStart = null;
            SpringAnimation swing = new SpringAnimation(this, SWING_DEG);
            swing.setSpring(new SpringForce(UNLOCK_SWING_DEG)
                    .setStiffness(UNLOCK_SWING_STIFFNESS)
                    .setDampingRatio(UNLOCK_SWING_DAMPING));
            swing.setMinValue(-60f);
            swing.setMaxValue(20f);
            swingSpring = swing;
            swing.animateToFinalPosition(UNLOCK_SWING_DEG);
        };
        mainHandler.postDelayed(pendingSwingStart, UNLOCK_SWING_DELAY_MS);

        if (onReadyToDismiss != null) {
            pendingUnlockEnd = () -> {
                pendingUnlockEnd = null;
                onReadyToDismiss.run();
            };
            mainHandler.postDelayed(pendingUnlockEnd, UNLOCK_DISMISS_DELAY_MS);
        }
    }

    public void animateLock(@Nullable Runnable onFinished) {
        cancelAnimations();
        locked = true;
        jiggleDeg = 0f;
        if (!AnimUtils.areAnimationsEnabled(getContext())) {
            liftDp = 0f;
            swingDeg = 0f;
            invalidate();
            if (onFinished != null) {
                onFinished.run();
            }
            return;
        }

        if (Math.abs(swingDeg) > 0.1f) {
            ValueAnimator swingBack = ValueAnimator.ofFloat(swingDeg, 0f);
            swingBack.setDuration(LOCK_SWING_MS);
            swingBack.setInterpolator(AnimUtils.FAST_OUT_SLOW_IN);
            swingBack.addUpdateListener(anim -> {
                swingDeg = (float) anim.getAnimatedValue();
                invalidate();
            });
            lockSwingAnim = swingBack;
            swingBack.start();
        } else {
            swingDeg = 0f;
        }

        float startLift = liftDp > 0.5f ? liftDp : UNLOCK_LIFT_DP * 0.45f;
        ValueAnimator drop = ValueAnimator.ofFloat(startLift, 0f);
        drop.setDuration(LOCK_DROP_MS);
        drop.setInterpolator(new AccelerateInterpolator(1.5f));
        drop.addUpdateListener(anim -> {
            liftDp = (float) anim.getAnimatedValue();
            invalidate();
        });
        drop.addListener(new AnimatorListenerAdapter() {
            private boolean canceled = false;

            @Override
            public void onAnimationCancel(Animator animation) {
                canceled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (lockDropAnim == animation) {
                    lockDropAnim = null;
                }
                if (canceled) {
                    return;
                }
                startClickBounce(onFinished);
            }
        });
        lockDropAnim = drop;
        drop.start();
    }

    private void startClickBounce(@Nullable Runnable onFinished) {
        ValueAnimator bounce = ValueAnimator.ofFloat(0f, LOCK_BOUNCE_DP, 0f);
        bounce.setDuration(LOCK_BOUNCE_MS);
        bounce.setInterpolator(new DecelerateInterpolator());
        bounce.addUpdateListener(anim -> {
            liftDp = (float) anim.getAnimatedValue();
            invalidate();
        });
        bounce.addListener(new AnimatorListenerAdapter() {
            private boolean canceled = false;

            @Override
            public void onAnimationCancel(Animator animation) {
                canceled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (lockBounceAnim == animation) {
                    lockBounceAnim = null;
                }
                if (canceled) {
                    return;
                }
                liftDp = 0f;
                swingDeg = 0f;
                jiggleDeg = 0f;
                invalidate();
                if (onFinished != null) {
                    onFinished.run();
                }
            }
        });
        lockBounceAnim = bounce;
        bounce.start();
    }

    public void jiggle() {
        cancelAnimations();
        locked = true;
        swingDeg = 0f;
        if (!AnimUtils.areAnimationsEnabled(getContext())) {
            liftDp = 0f;
            jiggleDeg = 0f;
            invalidate();
            return;
        }
        ValueAnimator jiggle = ValueAnimator.ofFloat(0f, 1f);
        jiggle.setDuration(JIGGLE_MS);
        jiggle.setInterpolator(new LinearInterpolator());
        jiggle.addUpdateListener(anim -> {
            float t = (float) anim.getAnimatedValue();
            float decay = 1f - t;
            jiggleDeg = (float) (Math.sin(t * Math.PI * 5.0) * 6.5 * decay);
            liftDp = (float) (Math.abs(Math.sin(t * Math.PI * 3.0)) * 2.0 * decay);
            invalidate();
        });
        jiggle.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (jiggleAnim == animation) {
                    jiggleAnim = null;
                }
                jiggleDeg = 0f;
                liftDp = 0f;
                invalidate();
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                if (jiggleAnim == animation) {
                    jiggleAnim = null;
                }
                jiggleDeg = 0f;
                liftDp = 0f;
                invalidate();
            }
        });
        jiggleAnim = jiggle;
        jiggle.start();
    }

    public void cancelAnimations() {
        if (pendingSwingStart != null) {
            mainHandler.removeCallbacks(pendingSwingStart);
            pendingSwingStart = null;
        }
        if (pendingUnlockEnd != null) {
            mainHandler.removeCallbacks(pendingUnlockEnd);
            pendingUnlockEnd = null;
        }
        if (liftSpring != null) {
            liftSpring.cancel();
            liftSpring = null;
        }
        if (swingSpring != null) {
            swingSpring.cancel();
            swingSpring = null;
        }
        if (lockSwingAnim != null) {
            lockSwingAnim.cancel();
            lockSwingAnim = null;
        }
        if (lockDropAnim != null) {
            lockDropAnim.cancel();
            lockDropAnim = null;
        }
        if (lockBounceAnim != null) {
            lockBounceAnim.cancel();
            lockBounceAnim = null;
        }
        if (jiggleAnim != null) {
            jiggleAnim.cancel();
            jiggleAnim = null;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelAnimations();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int availW = getWidth() - getPaddingLeft() - getPaddingRight();
        int availH = getHeight() - getPaddingTop() - getPaddingBottom();
        if (availW <= 0 || availH <= 0) {
            return;
        }

        float density = getResources().getDisplayMetrics().density;
        boolean compact = availH < 44f * density;
        float scale = compact ? (availH / (46f * density)) : 1f;

        float bodyW = 21f * density * scale;
        float bodyH = 15.5f * density * scale;
        float shackleHalfW = 6.5f * density * scale;
        float archRise = 10f * density * scale;
        float strokeW = Math.max(1.5f * density, 2.6f * density * scale);

        float cx = getPaddingLeft() + availW * 0.5f;
        float bodyBottom = getPaddingTop() + availH - (3f * density * scale);
        float bodyTop = bodyBottom - bodyH;
        float leftX = cx - shackleHalfW;
        float rightX = cx + shackleHalfW;
        float archCenterY = bodyTop - archRise + shackleHalfW;
        float leftFootY = bodyTop + 1.5f * density * scale;
        float rightFootY = bodyTop + 0.3f * density * scale;
        float liftPx = liftDp * density * scale;

        int color = resolveLockColor();
        bodyPaint.setColor(color);
        shacklePaint.setColor(color);
        shacklePaint.setStrokeWidth(strokeW);

        shacklePath.reset();
        shacklePath.moveTo(leftX, leftFootY);
        shacklePath.lineTo(leftX, archCenterY);
        archRect.set(leftX, archCenterY - shackleHalfW, rightX, archCenterY + shackleHalfW);
        shacklePath.arcTo(archRect, 180f, 180f, false);
        shacklePath.lineTo(rightX, rightFootY);

        int save = canvas.save();
        canvas.translate(0f, -liftPx);
        if (Math.abs(swingDeg) > 0.01f) {
            canvas.rotate(swingDeg, leftX, leftFootY);
        }
        if (Math.abs(jiggleDeg) > 0.01f) {
            canvas.rotate(jiggleDeg, cx, bodyTop);
        }
        canvas.drawPath(shacklePath, shacklePaint);
        canvas.restoreToCount(save);

        float cornerR = bodyW * 0.21f;
        bodyRect.set(cx - bodyW * 0.5f, bodyTop, cx + bodyW * 0.5f, bodyBottom);
        bodyPath.reset();
        bodyPath.addRoundRect(bodyRect, cornerR, cornerR, Path.Direction.CW);

        float holeCy = bodyTop + bodyH * 0.42f;
        float holeR = bodyW * 0.115f;
        float stemHalfW = bodyW * 0.055f;
        keyholePath.reset();
        keyholePath.addCircle(cx, holeCy, holeR, Path.Direction.CW);
        stemRect.set(cx - stemHalfW, holeCy, cx + stemHalfW, bodyTop + bodyH * 0.74f);
        stemPath.reset();
        stemPath.addRoundRect(stemRect, stemHalfW, stemHalfW, Path.Direction.CW);
        keyholePath.op(stemPath, Path.Op.UNION);
        bodyPath.op(keyholePath, Path.Op.DIFFERENCE);

        canvas.drawPath(bodyPath, bodyPaint);
    }

    @ColorInt
    private int resolveLockColor() {
        if (hasCustomColor) {
            return customColor;
        }
        int base = ContextCompat.getColor(getContext(), R.color.text_primary);
        boolean isDark = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        if (isDark && ThemePaletteManager.isEyeComfortEnabled(getContext()) && base == DARK_PRIMARY_TEXT) {
            return PAPER_PRIMARY_TEXT;
        }
        return base;
    }
}