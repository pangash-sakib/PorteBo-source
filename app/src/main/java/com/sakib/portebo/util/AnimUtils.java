package com.sakib.portebo.util;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Build;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.graphics.ColorUtils;
import com.sakib.portebo.R;
import java.util.WeakHashMap;

public class AnimUtils {
    public static final int LIST_STAGGER_LIMIT = 8;

    public static final Interpolator DECELERATE = new DecelerateInterpolator();
    public static final Interpolator ACCELERATE = new AccelerateInterpolator();
    public static final Interpolator FAST_OUT_SLOW_IN = new PathInterpolator(0.4f, 0f, 0.2f, 1f);
    private static final Interpolator EASE_OUT = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
    private static final Interpolator PRESS_OVERSHOOT = new OvershootInterpolator(1.6f);
    private static final WeakHashMap<View, ValueAnimator> SWITCH_ANIMATORS = new WeakHashMap<>();
    private static final WeakHashMap<ProgressBar, ObjectAnimator> PROGRESS_ANIMATORS = new WeakHashMap<>();
    private static final WeakHashMap<View, ObjectAnimator> SHAKE_ANIMATORS = new WeakHashMap<>();
    private static final WeakHashMap<View, ValueAnimator> SECTION_ANIMATORS = new WeakHashMap<>();
    private static final float PRESS_SCALE = 0.95f;
    private static final float DIALOG_ENTER_SCALE = 0.92f;
    private static final long PRESS_DOWN_MS = 100L;
    private static final long PRESS_UP_MS = 200L;
    private static final long SHAKE_HORIZONTAL_MS = 350L;
    private static final long DIALOG_ENTER_MS = 200L;
    private static final long LIST_STAGGER_STEP_MS = 30L;
    private static final long LIST_ENTER_MS = 220L;
    private static final long TEXT_SWAP_MS = 160L;
    private static final long CARD_ENTER_MS = 240L;
    private static final long SWITCH_COLOR_MS = 180L;
    private static final long SECTION_EXPAND_MS = 220L;
    private static final long SECTION_COLLAPSE_BOUNDS_MS = 200L;
    private static final long MIN_DURATION_MS = 120L;
    private static final long MAX_DURATION_MS = 350L;

    public static boolean areAnimationsEnabled(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) {
            return false;
        }
        if (context == null) return false;
        try {
            float scale = Settings.Global.getFloat(
                    context.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1.0f
            );
            return scale > 0.05f;
        } catch (Exception e) {
            return true;
        }
    }

    public static void shake(View view) {
        if (view == null) return;
        if (!areAnimationsEnabled(view.getContext())) {
            view.setRotation(0f);
            return;
        }
        view.animate().cancel();
        view.animate()
                .rotation(-12f)
                .setDuration(55L)
                .setInterpolator(EASE_OUT)
                .withEndAction(() -> view.animate()
                        .rotation(12f)
                        .setDuration(55L)
                        .setInterpolator(EASE_OUT)
                        .withEndAction(() -> view.animate()
                                .rotation(-6f)
                                .setDuration(45L)
                                .setInterpolator(EASE_OUT)
                                .withEndAction(() -> view.animate()
                                        .rotation(0f)
                                        .setDuration(45L)
                                        .setInterpolator(EASE_OUT)
                                        .start())
                                .start())
                        .start())
                .start();
    }

    public static void shakeHorizontal(View view) {
        if (view == null) return;
        ObjectAnimator running = SHAKE_ANIMATORS.remove(view);
        if (running != null) {
            running.cancel();
        }
        view.animate().cancel();
        if (!areAnimationsEnabled(view.getContext())) {
            view.setTranslationX(0f);
            return;
        }
        float d = view.getResources().getDisplayMetrics().density * 10f;
        ObjectAnimator anim = ObjectAnimator.ofFloat(
                view,
                View.TRANSLATION_X,
                0f, -d, d, -d * 0.75f, d * 0.75f, -d * 0.4f, d * 0.4f, 0f
        );
        anim.setDuration(SHAKE_HORIZONTAL_MS);
        anim.setInterpolator(DECELERATE);
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (SHAKE_ANIMATORS.get(view) == animation) {
                    SHAKE_ANIMATORS.remove(view);
                }
                view.setTranslationX(0f);
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                if (SHAKE_ANIMATORS.get(view) == animation) {
                    SHAKE_ANIMATORS.remove(view);
                }
                view.setTranslationX(0f);
            }
        });
        SHAKE_ANIMATORS.put(view, anim);
        anim.start();
    }

    public static void swingBell(View view) {
        if (view == null) return;
        view.clearAnimation();
        view.animate().cancel();
        if (!areAnimationsEnabled(view.getContext())) {
            view.setRotation(0f);
            return;
        }
        Animation anim = AnimationUtils.loadAnimation(view.getContext(), R.anim.shake_bell);
        view.startAnimation(anim);
    }

    public static void attachPress(View... views) {
        if (views == null) return;
        for (View view : views) {
            if (view != null) {
                attachPress(view, view);
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    public static void attachPress(View touchView, View animateView) {
        if (touchView == null || animateView == null) return;
        touchView.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                if (v.isEnabled()) {
                    animateView.animate().cancel();
                    if (areAnimationsEnabled(animateView.getContext())) {
                        animateView.animate()
                                .scaleX(PRESS_SCALE)
                                .scaleY(PRESS_SCALE)
                                .setDuration(PRESS_DOWN_MS)
                                .setInterpolator(EASE_OUT)
                                .start();
                    } else {
                        animateView.setScaleX(1f);
                        animateView.setScaleY(1f);
                    }
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                animateView.animate().cancel();
                if (areAnimationsEnabled(animateView.getContext())) {
                    animateView.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(PRESS_UP_MS)
                            .setInterpolator(PRESS_OVERSHOOT)
                            .start();
                } else {
                    animateView.setScaleX(1f);
                    animateView.setScaleY(1f);
                }
            }
            return false;
        });
    }

    public static void pressFeedback(View view, Runnable onEnd) {
        if (view == null) return;
        if (!areAnimationsEnabled(view.getContext())) {
            view.setScaleX(1f);
            view.setScaleY(1f);
            if (onEnd != null) onEnd.run();
            return;
        }
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        view.animate().cancel();
        view.animate()
                .scaleX(PRESS_SCALE)
                .scaleY(PRESS_SCALE)
                .setDuration(PRESS_DOWN_MS)
                .setInterpolator(EASE_OUT)
                .withEndAction(() -> view.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(PRESS_UP_MS)
                        .setInterpolator(PRESS_OVERSHOOT)
                        .withEndAction(() -> {
                            if (onEnd != null) onEnd.run();
                        })
                        .start())
                .start();
    }

    public static void animateX(View view, float targetX, long durationMs) {
        if (view == null) return;
        view.animate().cancel();
        if (!areAnimationsEnabled(view.getContext())) {
            view.setTranslationX(targetX);
            return;
        }
        view.animate()
                .translationX(targetX)
                .setDuration(clampDuration(durationMs))
                .setInterpolator(FAST_OUT_SLOW_IN)
                .start();
    }

    public static void animateY(View view, float targetY, long durationMs) {
        if (view == null) return;
        view.animate().cancel();
        if (!areAnimationsEnabled(view.getContext())) {
            view.setTranslationY(targetY);
            return;
        }
        view.animate()
                .translationY(targetY)
                .setDuration(clampDuration(durationMs))
                .setInterpolator(FAST_OUT_SLOW_IN)
                .start();
    }

    public static void animateSwitchColors(
            SwitchCompat sw,
            boolean checked,
            int offThumb,
            int onThumb,
            int offTrack,
            int onTrack,
            boolean animate
    ) {
        if (sw == null) return;
        ValueAnimator running = SWITCH_ANIMATORS.remove(sw);
        if (running != null) {
            running.cancel();
        }
        int targetThumb = checked ? onThumb : offThumb;
        int targetTrack = checked ? onTrack : offTrack;
        if (!animate || !areAnimationsEnabled(sw.getContext())) {
            sw.setThumbTintList(ColorStateList.valueOf(targetThumb));
            sw.setTrackTintList(ColorStateList.valueOf(targetTrack));
            return;
        }
        ColorStateList curThumbList = sw.getThumbTintList();
        ColorStateList curTrackList = sw.getTrackTintList();
        int fromThumb = curThumbList != null ? curThumbList.getDefaultColor() : (checked ? offThumb : onThumb);
        int fromTrack = curTrackList != null ? curTrackList.getDefaultColor() : (checked ? offTrack : onTrack);

        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(SWITCH_COLOR_MS);
        animator.setInterpolator(FAST_OUT_SLOW_IN);
        animator.addUpdateListener(anim -> {
            float fraction = (float) anim.getAnimatedValue();
            sw.setThumbTintList(ColorStateList.valueOf(ColorUtils.blendARGB(fromThumb, targetThumb, fraction)));
            sw.setTrackTintList(ColorStateList.valueOf(ColorUtils.blendARGB(fromTrack, targetTrack, fraction)));
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (SWITCH_ANIMATORS.get(sw) == animation) {
                    SWITCH_ANIMATORS.remove(sw);
                }
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                if (SWITCH_ANIMATORS.get(sw) == animation) {
                    SWITCH_ANIMATORS.remove(sw);
                }
            }
        });
        SWITCH_ANIMATORS.put(sw, animator);
        animator.start();
    }

    public static void prepareDialogEntrance(Window window, Context context) {
        if (window == null) return;
        View decor = window.getDecorView();
        if (!areAnimationsEnabled(context)) {
            window.setWindowAnimations(0);
            if (decor != null) {
                decor.animate().cancel();
                decor.setAlpha(1f);
                decor.setScaleX(1f);
                decor.setScaleY(1f);
            }
            return;
        }
        window.setWindowAnimations(R.style.PorteBo_DialogWindowAnimations);
        if (decor == null || decor.isAttachedToWindow()) return;
        decor.setAlpha(0f);
        decor.setScaleX(DIALOG_ENTER_SCALE);
        decor.setScaleY(DIALOG_ENTER_SCALE);
        decor.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                ViewTreeObserver vto = decor.getViewTreeObserver();
                if (vto.isAlive()) {
                    vto.removeOnPreDrawListener(this);
                }
                decor.setPivotX(decor.getWidth() * 0.5f);
                decor.setPivotY(decor.getHeight() * 0.5f);
                decor.animate()
                        .alpha(1f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(DIALOG_ENTER_MS)
                        .setInterpolator(DECELERATE)
                        .start();
                return true;
            }
        });
    }

    public static void staggerListItem(View view, int position) {
        if (view == null) return;
        view.animate().cancel();
        if (position < 0 || position >= LIST_STAGGER_LIMIT || !areAnimationsEnabled(view.getContext())) {
            view.setAlpha(1f);
            view.setTranslationY(0f);
            return;
        }
        float offsetPx = view.getResources().getDisplayMetrics().density * 12f;
        view.setAlpha(0f);
        view.setTranslationY(offsetPx);
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(position * LIST_STAGGER_STEP_MS)
                .setDuration(LIST_ENTER_MS)
                .setInterpolator(DECELERATE)
                .start();
    }

    public static void fadeInSlideUp(View view, int delayMs) {
        if (view == null) return;
        view.animate().cancel();
        if (!areAnimationsEnabled(view.getContext())) {
            view.setAlpha(1f);
            view.setTranslationY(0f);
            return;
        }
        float offsetPx = view.getResources().getDisplayMetrics().density * 12f;
        view.setAlpha(0f);
        view.setTranslationY(offsetPx);
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(Math.max(0, Math.min(210, delayMs)))
                .setDuration(LIST_ENTER_MS)
                .setInterpolator(DECELERATE)
                .start();
    }

    public static void cardEntrance(View view, int delayMs) {
        if (view == null) return;
        view.animate().cancel();
        if (!areAnimationsEnabled(view.getContext())) {
            view.setAlpha(1f);
            view.setTranslationY(0f);
            view.setScaleX(1f);
            view.setScaleY(1f);
            return;
        }
        float offsetPx = view.getResources().getDisplayMetrics().density * 8f;
        long clampedDelay = Math.max(0L, Math.min(280L, delayMs));
        view.setAlpha(0f);
        view.setTranslationY(offsetPx);
        view.setScaleX(0.985f);
        view.setScaleY(0.985f);
        Runnable startAnim = () -> {
            view.setPivotX(view.getWidth() * 0.5f);
            view.setPivotY(view.getHeight() * 0.5f);
            view.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setStartDelay(clampedDelay)
                    .setDuration(CARD_ENTER_MS)
                    .setInterpolator(DECELERATE)
                    .start();
        };
        if (view.getWidth() > 0 && view.getHeight() > 0) {
            startAnim.run();
        } else {
            view.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    ViewTreeObserver vto = view.getViewTreeObserver();
                    if (vto.isAlive()) {
                        vto.removeOnPreDrawListener(this);
                    }
                    startAnim.run();
                    return true;
                }
            });
        }
    }

    public static void setTextSmooth(TextView tv, CharSequence nextText) {
        if (tv == null) return;
        CharSequence safeNext = nextText == null ? "" : nextText;
        if (TextUtils.equals(tv.getText(), safeNext)) {
            if (tv.getAlpha() != 1f || tv.getTranslationY() != 0f) {
                tv.animate().cancel();
                tv.setAlpha(1f);
                tv.setTranslationY(0f);
            }
            return;
        }
        tv.animate().cancel();
        if (!areAnimationsEnabled(tv.getContext())
                || tv.getVisibility() != View.VISIBLE
                || !tv.isLaidOut()
                || TextUtils.isEmpty(tv.getText())) {
            tv.setAlpha(1f);
            tv.setTranslationY(0f);
            tv.setText(safeNext);
            return;
        }
        float offsetPx = tv.getResources().getDisplayMetrics().density * 4f;
        tv.setText(safeNext);
        tv.setAlpha(0.35f);
        tv.setTranslationY(offsetPx);
        tv.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(TEXT_SWAP_MS)
                .setInterpolator(DECELERATE)
                .start();
    }

    public static void cancelProgressAnimation(ProgressBar bar) {
        if (bar == null) return;
        ObjectAnimator running = PROGRESS_ANIMATORS.remove(bar);
        if (running != null) {
            running.cancel();
        }
    }

    public static void animateProgress(ProgressBar bar, int targetProgress, long durationMs, boolean animate) {
        if (bar == null) return;
        int clamped = Math.max(0, Math.min(bar.getMax(), targetProgress));
        cancelProgressAnimation(bar);
        int current = bar.getProgress();
        if (!animate || !areAnimationsEnabled(bar.getContext()) || !bar.isLaidOut() || current == clamped) {
            bar.setProgress(clamped);
            return;
        }
        ObjectAnimator anim = ObjectAnimator.ofInt(bar, "progress", current, clamped);
        anim.setDuration(clampDuration(durationMs));
        anim.setInterpolator(FAST_OUT_SLOW_IN);
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (PROGRESS_ANIMATORS.get(bar) == animation) {
                    PROGRESS_ANIMATORS.remove(bar);
                }
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                if (PROGRESS_ANIMATORS.get(bar) == animation) {
                    PROGRESS_ANIMATORS.remove(bar);
                }
            }
        });
        PROGRESS_ANIMATORS.put(bar, anim);
        anim.start();
    }

    public static void cancelSectionAnimation(@Nullable View section) {
        if (section == null) return;
        ValueAnimator running = SECTION_ANIMATORS.remove(section);
        if (running != null) {
            running.cancel();
        }
        section.animate().cancel();
    }

    public static void setSectionExpanded(
            @Nullable ViewGroup sceneRoot,
            @Nullable View section,
            @Nullable View chevron,
            boolean expanded,
            boolean animate
    ) {
        Context ctx = section != null ? section.getContext() : (chevron != null ? chevron.getContext() : null);
        boolean canAnimate = animate && ctx != null && areAnimationsEnabled(ctx);

        if (chevron != null) {
            chevron.animate().cancel();
            float targetRotation = expanded ? 180f : 0f;
            if (canAnimate && chevron.isAttachedToWindow()) {
                chevron.animate()
                        .rotation(targetRotation)
                        .setDuration(SECTION_EXPAND_MS)
                        .setInterpolator(FAST_OUT_SLOW_IN)
                        .start();
            } else {
                chevron.setRotation(targetRotation);
            }
        }

        if (section == null) return;
        ValueAnimator running = SECTION_ANIMATORS.remove(section);
        if (running != null) {
            running.cancel();
        }
        section.animate().cancel();

        int targetVisibility = expanded ? View.VISIBLE : View.GONE;
        ViewGroup.LayoutParams lp = section.getLayoutParams();
        if (!canAnimate || lp == null || sceneRoot == null || !sceneRoot.isAttachedToWindow()) {
            if (lp != null && lp.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                section.setLayoutParams(lp);
            }
            section.setAlpha(1f);
            section.setVisibility(targetVisibility);
            return;
        }

        final int startHeight = section.getVisibility() == View.GONE
                ? 0
                : (lp.height >= 0 ? lp.height : section.getHeight());
        final float startAlpha = section.getVisibility() == View.GONE ? 0f : section.getAlpha();
        final int targetHeight;
        final float targetAlpha;

        if (expanded) {
            int parentWidth = 0;
            if (section.getParent() instanceof View) {
                View parent = (View) section.getParent();
                parentWidth = Math.max(0, parent.getWidth() - parent.getPaddingLeft() - parent.getPaddingRight());
                if (lp instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                    parentWidth = Math.max(0, parentWidth - mlp.leftMargin - mlp.rightMargin);
                }
            }
            int wMode = lp.width == ViewGroup.LayoutParams.MATCH_PARENT
                    ? View.MeasureSpec.EXACTLY
                    : View.MeasureSpec.AT_MOST;
            int wSpec = parentWidth > 0
                    ? View.MeasureSpec.makeMeasureSpec(parentWidth, wMode)
                    : View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
            int hSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
            section.measure(wSpec, hSpec);
            targetHeight = section.getMeasuredHeight();
            targetAlpha = 1f;
            if (targetHeight <= 0 || (startHeight == targetHeight && startAlpha >= 0.99f && running == null)) {
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                section.setLayoutParams(lp);
                section.setAlpha(1f);
                section.setVisibility(View.VISIBLE);
                return;
            }
            section.setVisibility(View.VISIBLE);
            lp.height = startHeight;
            section.setLayoutParams(lp);
            section.setAlpha(startAlpha);
        } else {
            if ((section.getVisibility() == View.GONE || startHeight <= 0) && running == null) {
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                section.setLayoutParams(lp);
                section.setAlpha(1f);
                section.setVisibility(View.GONE);
                return;
            }
            targetHeight = 0;
            targetAlpha = 0f;
            section.setVisibility(View.VISIBLE);
            lp.height = startHeight;
            section.setLayoutParams(lp);
        }

        ValueAnimator animator = ValueAnimator.ofInt(startHeight, targetHeight);
        animator.setDuration(expanded ? SECTION_EXPAND_MS : SECTION_COLLAPSE_BOUNDS_MS);
        animator.setInterpolator(FAST_OUT_SLOW_IN);
        animator.addUpdateListener(anim -> {
            if (!section.isAttachedToWindow()) {
                anim.cancel();
                return;
            }
            ViewGroup.LayoutParams curLp = section.getLayoutParams();
            if (curLp != null) {
                curLp.height = (int) anim.getAnimatedValue();
                section.setLayoutParams(curLp);
            }
            float frac = anim.getAnimatedFraction();
            section.setAlpha(startAlpha + (targetAlpha - startAlpha) * frac);
        });
        animator.addListener(new AnimatorListenerAdapter() {
            private boolean canceled = false;

            @Override
            public void onAnimationCancel(Animator animation) {
                canceled = true;
                if (SECTION_ANIMATORS.get(section) == animation) {
                    SECTION_ANIMATORS.remove(section);
                }
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (SECTION_ANIMATORS.get(section) == animation) {
                    SECTION_ANIMATORS.remove(section);
                }
                if (canceled) return;
                ViewGroup.LayoutParams endLp = section.getLayoutParams();
                if (endLp != null) {
                    endLp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                    section.setLayoutParams(endLp);
                }
                section.setAlpha(1f);
                section.setVisibility(targetVisibility);
            }
        });
        SECTION_ANIMATORS.put(section, animator);
        animator.start();
    }

    private static long clampDuration(long ms) {
        return Math.max(MIN_DURATION_MS, Math.min(MAX_DURATION_MS, ms));
    }
}