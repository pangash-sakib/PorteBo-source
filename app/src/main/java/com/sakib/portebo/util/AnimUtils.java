package com.sakib.portebo.util;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Region;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.transition.ChangeBounds;
import android.transition.Fade;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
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
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.widget.NestedScrollView;
import com.google.android.material.button.MaterialButton;
import com.sakib.portebo.R;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

public class AnimUtils {
    public static final int LIST_STAGGER_LIMIT = 8;

    public static final Interpolator DECELERATE = new DecelerateInterpolator();
    public static final Interpolator ACCELERATE = new AccelerateInterpolator();
    public static final Interpolator FAST_OUT_SLOW_IN = new PathInterpolator(0.4f, 0f, 0.2f, 1f);
    public static final Interpolator OVERSHOOT_SMALL = new OvershootInterpolator(1.5f);
    private static final Interpolator EASE_OUT = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
    private static final Interpolator PRESS_OVERSHOOT = new OvershootInterpolator(1.6f);
    private static final WeakHashMap<View, ValueAnimator> SWITCH_ANIMATORS = new WeakHashMap<>();
    private static final WeakHashMap<ProgressBar, ObjectAnimator> PROGRESS_ANIMATORS = new WeakHashMap<>();
    private static final WeakHashMap<View, ObjectAnimator> SHAKE_ANIMATORS = new WeakHashMap<>();
    private static final WeakHashMap<View, ValueAnimator> SECTION_ANIMATORS = new WeakHashMap<>();
    private static final WeakHashMap<MaterialButton, ButtonSuccessState> BUTTON_SUCCESS_STATES = new WeakHashMap<>();
    private static final Handler BUTTON_SUCCESS_HANDLER = new Handler(Looper.getMainLooper());
    private static final long BUTTON_SUCCESS_HOLD_MS = 400L;
    private static final long BUTTON_SUCCESS_FADE_MS = 150L;
    private static final long BUTTON_SUCCESS_STATIC_MS = 600L;
    private static final long BUTTON_SUCCESS_TRANSITION_MS = 150L;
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
    private static final long SCROLL_REVEAL_MS = 220L;
    private static final float SCROLL_REVEAL_OFFSET_DP = 12f;
    public static final long THEME_REVEAL_MS = 380L;
    public static final long THEME_FALLBACK_FADE_MS = 250L;
    public static final long LANGUAGE_CROSSFADE_MS = 220L;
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

    public static void showButtonSuccess(@Nullable MaterialButton button, @StringRes int pressedLabel /* 0 keeps the label */) {
        if (button == null) return;
        Context context = button.getContext();
        if (context == null) return;

        ButtonSuccessState state = BUTTON_SUCCESS_STATES.get(button);
        if (state == null) {
            state = new ButtonSuccessState(button);
            BUTTON_SUCCESS_STATES.put(button, state);
        }

        if (!state.active) {
            state.originalIcon = button.getIcon();
            state.originalIconGravity = button.getIconGravity();
            state.originalIconTint = button.getIconTint();
            state.originalIconSize = button.getIconSize();
            state.originalIconPadding = button.getIconPadding();
            state.originalText = button.getText();
            state.originalContentDescription = button.getContentDescription();
            state.active = true;
            if (state.attachListener == null) {
                final WeakReference<MaterialButton> ref = new WeakReference<>(button);
                state.attachListener = new View.OnAttachStateChangeListener() {
                    @Override
                    public void onViewAttachedToWindow(View v) {}

                    @Override
                    public void onViewDetachedFromWindow(View v) {
                        MaterialButton b = ref.get();
                        if (b != null) {
                            cancelButtonSuccess(b);
                        }
                    }
                };
                button.addOnAttachStateChangeListener(state.attachListener);
            }
        } else {
            clearButtonSuccessTimers(state);
        }

        float density = button.getResources().getDisplayMetrics().density;
        int iconSizePx = Math.round(16f * density);
        int iconPaddingPx = Math.round(6f * density);
        SuccessTickView.TickDrawable tick = new SuccessTickView.TickDrawable(context, iconSizePx);
        state.tickDrawable = tick;

        ColorStateList textTint = button.getTextColors();
        if (textTint == null) {
            textTint = ColorStateList.valueOf(button.getCurrentTextColor());
        }
        tick.setTintList(textTint);
        tick.setAlpha(255);

        CharSequence a11yText;
        if (pressedLabel != 0) {
            a11yText = context.getString(pressedLabel);
        } else {
            CharSequence base = state.originalText;
            a11yText = TextUtils.isEmpty(base)
                    ? context.getString(R.string.a11y_success_tick_done, "")
                    : context.getString(R.string.a11y_success_tick_done, base);
        }
        button.setContentDescription(a11yText);
        if (!TextUtils.isEmpty(a11yText)) {
            button.announceForAccessibility(a11yText);
        }

        boolean canAnimate = areAnimationsEnabled(context) && button.isAttachedToWindow();
        if (canAnimate) {
            beginButtonLayoutTransition(button);
        }

        button.setIconSize(iconSizePx);
        button.setIconPadding(iconPaddingPx);
        button.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_END);
        button.setIconTint(textTint);
        button.setIcon(tick);
        if (pressedLabel != 0) {
            button.setText(pressedLabel);
        }

        final ButtonSuccessState activeState = state;
        if (!areAnimationsEnabled(context)) {
            tick.showCompleted();
            Runnable restore = () -> {
                MaterialButton b = activeState.buttonRef.get();
                if (b != null && b.isAttachedToWindow() && activeState.active && activeState.tickDrawable == tick) {
                    restoreButtonSuccess(b, activeState, false);
                }
            };
            activeState.pendingRunnable = restore;
            BUTTON_SUCCESS_HANDLER.postDelayed(restore, BUTTON_SUCCESS_STATIC_MS);
            return;
        }

        tick.play(context, () -> {
            MaterialButton b = activeState.buttonRef.get();
            if (b == null || !b.isAttachedToWindow() || !activeState.active || activeState.tickDrawable != tick) {
                return;
            }
            Runnable fadeOut = () -> {
                MaterialButton target = activeState.buttonRef.get();
                if (target == null || !target.isAttachedToWindow()
                        || !activeState.active || activeState.tickDrawable != tick) {
                    return;
                }
                ValueAnimator fade = ValueAnimator.ofInt(255, 0);
                fade.setDuration(BUTTON_SUCCESS_FADE_MS);
                fade.setInterpolator(DECELERATE);
                fade.addUpdateListener(anim -> {
                    MaterialButton btn = activeState.buttonRef.get();
                    if (btn == null || !btn.isAttachedToWindow()
                            || !activeState.active || activeState.tickDrawable != tick) {
                        anim.cancel();
                        return;
                    }
                    tick.setAlpha((int) anim.getAnimatedValue());
                    btn.invalidate();
                });
                fade.addListener(new AnimatorListenerAdapter() {
                    private boolean canceled = false;

                    @Override
                    public void onAnimationCancel(Animator animation) {
                        canceled = true;
                    }

                    @Override
                    public void onAnimationEnd(Animator animation) {
                        if (activeState.fadeAnimator == animation) {
                            activeState.fadeAnimator = null;
                        }
                        if (canceled) return;
                        MaterialButton btn = activeState.buttonRef.get();
                        if (btn != null && btn.isAttachedToWindow()
                                && activeState.active && activeState.tickDrawable == tick) {
                            restoreButtonSuccess(btn, activeState, areAnimationsEnabled(btn.getContext()));
                        }
                    }
                });
                activeState.fadeAnimator = fade;
                fade.start();
            };
            activeState.pendingRunnable = fadeOut;
            BUTTON_SUCCESS_HANDLER.postDelayed(fadeOut, BUTTON_SUCCESS_HOLD_MS);
        });
    }

    private static void beginButtonLayoutTransition(MaterialButton button) {
        if (!(button.getParent() instanceof ViewGroup) || !button.isLaidOut()) return;
        ViewGroup parent = (ViewGroup) button.getParent();
        TransitionManager.endTransitions(parent);
        TransitionSet transition = new TransitionSet()
                .setOrdering(TransitionSet.ORDERING_TOGETHER)
                .addTransition(new ChangeBounds())
                .addTransition(new Fade())
                .setDuration(BUTTON_SUCCESS_TRANSITION_MS)
                .setInterpolator(FAST_OUT_SLOW_IN);
        TransitionManager.beginDelayedTransition(parent, transition);
    }

    private static void restoreButtonSuccess(MaterialButton button, ButtonSuccessState state, boolean animate) {
        clearButtonSuccessTimers(state);
        if (animate && button.isAttachedToWindow()) {
            beginButtonLayoutTransition(button);
        }
        button.setIcon(state.originalIcon);
        button.setIconGravity(state.originalIconGravity);
        button.setIconTint(state.originalIconTint);
        button.setIconSize(state.originalIconSize);
        button.setIconPadding(state.originalIconPadding);
        button.setText(state.originalText);
        button.setContentDescription(state.originalContentDescription);
        cleanupButtonSuccessState(button, state);
    }

    private static void cancelButtonSuccess(MaterialButton button) {
        ButtonSuccessState state = BUTTON_SUCCESS_STATES.get(button);
        if (state == null) return;
        clearButtonSuccessTimers(state);
        if (state.active) {
            button.setIcon(state.originalIcon);
            button.setIconGravity(state.originalIconGravity);
            button.setIconTint(state.originalIconTint);
            button.setIconSize(state.originalIconSize);
            button.setIconPadding(state.originalIconPadding);
            button.setText(state.originalText);
            button.setContentDescription(state.originalContentDescription);
        }
        cleanupButtonSuccessState(button, state);
    }

    private static void clearButtonSuccessTimers(ButtonSuccessState state) {
        if (state.pendingRunnable != null) {
            BUTTON_SUCCESS_HANDLER.removeCallbacks(state.pendingRunnable);
            state.pendingRunnable = null;
        }
        if (state.tickDrawable != null) {
            state.tickDrawable.cancel();
            state.tickDrawable = null;
        }
        if (state.fadeAnimator != null) {
            state.fadeAnimator.cancel();
            state.fadeAnimator = null;
        }
    }

    private static void cleanupButtonSuccessState(MaterialButton button, ButtonSuccessState state) {
        state.active = false;
        if (state.attachListener != null) {
            button.removeOnAttachStateChangeListener(state.attachListener);
            state.attachListener = null;
        }
        state.originalIcon = null;
        state.originalIconTint = null;
        state.originalText = null;
        state.originalContentDescription = null;
        BUTTON_SUCCESS_STATES.remove(button);
    }

    private static final class ButtonSuccessState {
        final WeakReference<MaterialButton> buttonRef;
        @Nullable Drawable originalIcon;
        int originalIconGravity;
        @Nullable ColorStateList originalIconTint;
        int originalIconSize;
        int originalIconPadding;
        @Nullable CharSequence originalText;
        @Nullable CharSequence originalContentDescription;
        boolean active = false;
        @Nullable SuccessTickView.TickDrawable tickDrawable;
        @Nullable ValueAnimator fadeAnimator;
        @Nullable Runnable pendingRunnable;
        @Nullable View.OnAttachStateChangeListener attachListener;

        ButtonSuccessState(MaterialButton button) {
            this.buttonRef = new WeakReference<>(button);
        }
    }

    public static final class ScrollRevealHelper {
        private final NestedScrollView scrollView;
        private final ViewGroup content;
        private final View[] targets;
        private final boolean[] revealed;
        private final float offsetPx;
        private int pendingCount;
        private boolean firstLayoutDone = false;
        private boolean disposed = false;
        @Nullable
        private Runnable firstLayoutCallback;

        private final NestedScrollView.OnScrollChangeListener scrollListener =
                new NestedScrollView.OnScrollChangeListener() {
                    @Override
                    public void onScrollChange(
                            @NonNull NestedScrollView v,
                            int scrollX,
                            int scrollY,
                            int oldScrollX,
                            int oldScrollY
                    ) {
                        if (!disposed) {
                            evaluate(true);
                        }
                    }
                };

        private final View.OnLayoutChangeListener layoutListener =
                new View.OnLayoutChangeListener() {
                    @Override
                    public void onLayoutChange(
                            View v,
                            int left,
                            int top,
                            int right,
                            int bottom,
                            int oldLeft,
                            int oldTop,
                            int oldRight,
                            int oldBottom
                    ) {
                        if (!disposed) {
                            evaluate(firstLayoutDone);
                        }
                    }
                };

        private ScrollRevealHelper(@NonNull NestedScrollView scrollView, @NonNull ViewGroup content) {
            this.scrollView = scrollView;
            this.content = content;
            int childCount = content.getChildCount();
            this.targets = new View[childCount];
            this.revealed = new boolean[childCount];
            for (int i = 0; i < childCount; i++) {
                this.targets[i] = content.getChildAt(i);
            }
            this.pendingCount = childCount;
            this.offsetPx = scrollView.getResources().getDisplayMetrics().density * SCROLL_REVEAL_OFFSET_DP;
            scrollView.setOnScrollChangeListener(scrollListener);
            scrollView.addOnLayoutChangeListener(layoutListener);
            content.addOnLayoutChangeListener(layoutListener);
        }

        @Nullable
        public static ScrollRevealHelper attach(@Nullable NestedScrollView scrollView) {
            if (scrollView == null || scrollView.getChildCount() == 0) {
                return null;
            }
            View child = scrollView.getChildAt(0);
            if (!(child instanceof ViewGroup)) {
                return null;
            }
            ScrollRevealHelper helper = new ScrollRevealHelper(scrollView, (ViewGroup) child);
            if (scrollView.isLaidOut() && scrollView.getHeight() > 0) {
                helper.evaluate(false);
            }
            return helper;
        }

        public void whenFirstLayoutReady(@Nullable Runnable callback) {
            if (disposed || callback == null) return;
            if (firstLayoutDone) {
                callback.run();
            } else {
                firstLayoutCallback = callback;
            }
        }

        public boolean isRevealed(@Nullable View view) {
            if (view == null) return true;
            for (int i = 0; i < targets.length; i++) {
                if (targets[i] == view) {
                    return revealed[i];
                }
            }
            return true;
        }

        public void unregister() {
            if (disposed) return;
            disposed = true;
            firstLayoutCallback = null;
            scrollView.setOnScrollChangeListener((NestedScrollView.OnScrollChangeListener) null);
            scrollView.removeOnLayoutChangeListener(layoutListener);
            content.removeOnLayoutChangeListener(layoutListener);
            for (int i = 0; i < targets.length; i++) {
                View target = targets[i];
                if (target != null) {
                    target.animate().cancel();
                    targets[i] = null;
                }
            }
        }

        private void evaluate(boolean animateReveal) {
            if (disposed) return;
            if (!areAnimationsEnabled(scrollView.getContext())) {
                revealAllImmediate();
                return;
            }
            if (firstLayoutDone && pendingCount <= 0) {
                return;
            }
            int scrollHeight = scrollView.getHeight();
            if (scrollHeight <= 0 || content.getHeight() <= 0) {
                return;
            }
            int scrollY = scrollView.getScrollY();
            int viewTop = scrollY + scrollView.getPaddingTop();
            int viewBottom = scrollY + Math.max(scrollView.getPaddingTop(), scrollHeight - scrollView.getPaddingBottom());
            int viewportHeight = Math.max(1, viewBottom - viewTop);
            int contentTop = content.getTop();

            if (!firstLayoutDone) {
                firstLayoutDone = true;
                for (int i = 0; i < targets.length; i++) {
                    View target = targets[i];
                    if (target == null) continue;
                    int childTop = contentTop + target.getTop();
                    int childBottom = contentTop + target.getBottom();
                    int childHeight = childBottom - childTop;
                    int overlapTop = Math.max(childTop, viewTop);
                    int overlapBottom = Math.min(childBottom, viewBottom);
                    int visiblePx = overlapBottom - overlapTop;
                    boolean visibleNow = target.getVisibility() == View.VISIBLE
                            && childHeight > 0
                            && visiblePx > 0;
                    if (visibleNow) {
                        revealed[i] = true;
                        pendingCount--;
                    } else {
                        target.setAlpha(0f);
                        target.setTranslationY(offsetPx);
                    }
                }
                Runnable cb = firstLayoutCallback;
                firstLayoutCallback = null;
                if (cb != null) {
                    cb.run();
                }
                return;
            }

            for (int i = 0; i < targets.length; i++) {
                if (revealed[i]) continue;
                View target = targets[i];
                if (target == null || target.getVisibility() != View.VISIBLE) continue;
                int childTop = contentTop + target.getTop();
                int childBottom = contentTop + target.getBottom();
                int childHeight = childBottom - childTop;
                if (childHeight <= 0) continue;
                int overlapTop = Math.max(childTop, viewTop);
                int overlapBottom = Math.min(childBottom, viewBottom);
                int visiblePx = overlapBottom - overlapTop;
                if (visiblePx > 0 && visiblePx * 4 >= Math.min(childHeight, viewportHeight)) {
                    revealTarget(i, animateReveal);
                }
            }
        }

        private void revealTarget(int index, boolean animate) {
            if (revealed[index]) return;
            revealed[index] = true;
            pendingCount--;
            View target = targets[index];
            if (target == null) return;
            target.animate().cancel();
            if (!animate || !areAnimationsEnabled(target.getContext())) {
                target.setAlpha(1f);
                target.setTranslationY(0f);
                return;
            }
            target.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(SCROLL_REVEAL_MS)
                    .setInterpolator(DECELERATE)
                    .start();
        }

        private void revealAllImmediate() {
            firstLayoutDone = true;
            pendingCount = 0;
            for (int i = 0; i < targets.length; i++) {
                if (!revealed[i]) {
                    revealed[i] = true;
                    View target = targets[i];
                    if (target != null) {
                        target.animate().cancel();
                        target.setAlpha(1f);
                        target.setTranslationY(0f);
                    }
                }
            }
            Runnable cb = firstLayoutCallback;
            firstLayoutCallback = null;
            if (cb != null) {
                cb.run();
            }
        }
    }

    public static final class ThemeRevealOverlayView extends View {
        private Bitmap bitmap;
        private final boolean circleReveal;
        private final float tapX;
        private final float tapY;
        private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Rect destRect = new Rect();
        private final Path holePath = new Path();
        private float revealRadius = 0f;
        private boolean clipFailed = false;
        private ValueAnimator revealAnimator;
        private Runnable onClipFailedFallback;

        public ThemeRevealOverlayView(
                Context context,
                Bitmap bitmap,
                boolean circleReveal,
                float tapX,
                float tapY
        ) {
            super(context);
            this.bitmap = bitmap;
            this.circleReveal = circleReveal;
            this.tapX = tapX;
            this.tapY = tapY;
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            if (circleReveal && Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                setLayerType(LAYER_TYPE_SOFTWARE, null);
            }
        }

        public void start(@NonNull Runnable onFinished) {
            if (bitmap == null || bitmap.isRecycled() || getWidth() <= 0 || getHeight() <= 0
                    || !areAnimationsEnabled(getContext())) {
                onFinished.run();
                return;
            }
            if (!circleReveal) {
                playAlphaFade(LANGUAGE_CROSSFADE_MS, onFinished);
                return;
            }
            float w = getWidth();
            float h = getHeight();
            float cx = (tapX >= 0f) ? tapX : w / 2f;
            float cy = (tapY >= 0f) ? tapY : h / 2f;
            float maxRadius = (float) Math.hypot(Math.max(cx, w - cx), Math.max(cy, h - cy));
            cancelAnimator();
            onClipFailedFallback = () -> {
                cancelAnimator();
                playAlphaFade(THEME_FALLBACK_FADE_MS, onFinished);
            };
            ValueAnimator animator = ValueAnimator.ofFloat(0f, maxRadius);
            animator.setDuration(THEME_REVEAL_MS);
            animator.setInterpolator(DECELERATE);
            animator.addUpdateListener(anim -> {
                revealRadius = (float) anim.getAnimatedValue();
                invalidate();
            });
            animator.addListener(new AnimatorListenerAdapter() {
                private boolean canceled = false;

                @Override
                public void onAnimationCancel(Animator animation) {
                    canceled = true;
                }

                @Override
                public void onAnimationEnd(Animator animation) {
                    if (revealAnimator == animation) {
                        revealAnimator = null;
                    }
                    if (!canceled) {
                        onFinished.run();
                    }
                }
            });
            revealAnimator = animator;
            animator.start();
        }

        private void playAlphaFade(long durationMs, @NonNull Runnable onFinished) {
            animate().cancel();
            animate()
                    .alpha(0f)
                    .setDuration(durationMs)
                    .setInterpolator(DECELERATE)
                    .withEndAction(onFinished)
                    .start();
        }

        private void cancelAnimator() {
            if (revealAnimator != null) {
                revealAnimator.removeAllListeners();
                revealAnimator.cancel();
                revealAnimator = null;
            }
        }

        public void cancelAndRelease() {
            onClipFailedFallback = null;
            cancelAnimator();
            animate().cancel();
            bitmap = null;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (bitmap == null || bitmap.isRecycled()) {
                return;
            }
            destRect.set(0, 0, getWidth(), getHeight());
            if (!circleReveal || revealRadius <= 0f || clipFailed) {
                canvas.drawBitmap(bitmap, null, destRect, bitmapPaint);
                return;
            }
            float w = getWidth();
            float h = getHeight();
            float cx = (tapX >= 0f) ? tapX : w / 2f;
            float cy = (tapY >= 0f) ? tapY : h / 2f;
            int saveCount = canvas.save();
            try {
                holePath.reset();
                holePath.addCircle(cx, cy, revealRadius, Path.Direction.CW);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    canvas.clipOutPath(holePath);
                } else {
                    @SuppressWarnings("deprecation")
                    Region.Op diff = Region.Op.DIFFERENCE;
                    canvas.clipPath(holePath, diff);
                }
                canvas.drawBitmap(bitmap, null, destRect, bitmapPaint);
                canvas.restoreToCount(saveCount);
            } catch (Throwable t) {
                canvas.restoreToCount(saveCount);
                clipFailed = true;
                canvas.drawBitmap(bitmap, null, destRect, bitmapPaint);
                Runnable fallback = onClipFailedFallback;
                onClipFailedFallback = null;
                if (fallback != null) {
                    post(fallback);
                }
            }
        }
    }

    private static long clampDuration(long ms) {
        return Math.max(MIN_DURATION_MS, Math.min(MAX_DURATION_MS, ms));
    }
}