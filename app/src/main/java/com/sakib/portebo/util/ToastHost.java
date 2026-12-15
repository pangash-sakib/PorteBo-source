package com.sakib.portebo.util;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.sakib.portebo.R;
import com.sakib.portebo.ui.ThemePaletteManager;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

public final class ToastHost extends FrameLayout {
    public static final int POSITION_BOTTOM = 0;
    public static final int POSITION_TOP = 1;
    public static final int TOAST_POSITION = POSITION_BOTTOM;

    private static final int MAX_VISIBLE = 2;
    private static final long ENTER_DURATION_MS = 240L;
    private static final long BADGE_POP_DURATION_MS = 220L;
    private static final long EXIT_DURATION_MS = 180L;
    private static final long STACK_DURATION_MS = 200L;

    private static final Map<Activity, ToastHost> HOSTS = new WeakHashMap<>();

    private final WeakReference<Activity> activityRef;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<Entry> activeEntries = new ArrayList<>();
    private final ViewTreeObserver.OnGlobalLayoutListener layoutListener;

    private int topInsetPx = 0;
    private int navBarBottomPx = 0;
    private int imeBottomPx = 0;
    private boolean imeVisible = false;
    private boolean layoutListenerAttached = false;
    private boolean destroyed = false;

    interface GlyphController {
        void reset();
        void play();
        void showCompleted();
        void cancel();
    }

    static final class Entry implements AppToast.Handle {
        final WeakReference<ToastHost> hostRef;
        final View rootView;
        final View badgeHalo;
        final View timerStrip;
        final GlyphController glyph;
        final long durationMs;
        final int position;
        final Runnable autoDismissRunnable;

        boolean dismissed = false;
        boolean swipeDragging = false;
        boolean backgroundSlot = false;
        boolean timerStarted = false;
        boolean timerRunning = false;
        boolean timerPaused = false;
        long remainingMs;
        long deadlineUptimeMs = 0L;

        @Nullable AnimatorSet enterAnim;
        @Nullable AnimatorSet badgeAnim;
        @Nullable AnimatorSet stackAnim;
        @Nullable AnimatorSet exitAnim;
        @Nullable AnimatorSet snapAnim;
        @Nullable Choreographer.FrameCallback stripFrameCallback;

        Entry(
                ToastHost host,
                View rootView,
                View badgeHalo,
                View timerStrip,
                GlyphController glyph,
                long durationMs,
                int position
        ) {
            this.hostRef = new WeakReference<>(host);
            this.rootView = rootView;
            this.badgeHalo = badgeHalo;
            this.timerStrip = timerStrip;
            this.glyph = glyph;
            this.durationMs = durationMs;
            this.remainingMs = durationMs;
            this.position = position;
            this.autoDismissRunnable = () -> {
                ToastHost h = hostRef.get();
                if (h == null || dismissed || h.destroyed || !timerRunning || timerPaused) {
                    return;
                }
                stopStripLoop();
                timerRunning = false;
                remainingMs = 0L;
                timerStrip.setScaleX(0f);
                h.dismissEntry(this, true, false, 0f);
            };
        }

        @Override
        public void dismiss() {
            ToastHost h = hostRef.get();
            if (h != null) {
                h.dismissEntry(this, true, false, 0f);
            }
        }

        void startTimerIfNeeded(ToastHost host) {
            if (dismissed || host.destroyed || timerStarted) return;
            timerStarted = true;
            if (timerPaused) {
                return;
            }
            scheduleDeadline(host);
        }

        void pauseTimer() {
            if (dismissed || timerPaused) return;
            timerPaused = true;
            ToastHost h = hostRef.get();
            if (h != null) {
                stopTimerCallbacks(h);
            } else {
                stopStripLoop();
            }
            if (timerRunning) {
                long now = SystemClock.uptimeMillis();
                remainingMs = Math.max(0L, deadlineUptimeMs - now);
                timerRunning = false;
                if (h != null && AnimUtils.areAnimationsEnabled(h.getContext())) {
                    syncStripPivot();
                    timerStrip.setScaleX(computeRemainingFraction(now));
                }
            }
        }

        void resumeTimer() {
            if (dismissed || !timerPaused) return;
            timerPaused = false;
            if (!timerStarted) {
                return;
            }
            ToastHost h = hostRef.get();
            if (h == null || h.destroyed) return;
            scheduleDeadline(h);
        }

        private void scheduleDeadline(ToastHost host) {
            if (dismissed || host.destroyed) return;
            stopTimerCallbacks(host);
            remainingMs = Math.max(0L, remainingMs);
            if (remainingMs == 0L) {
                timerRunning = false;
                timerStrip.setScaleX(0f);
                host.dismissEntry(this, true, false, 0f);
                return;
            }
            timerPaused = false;
            timerRunning = true;
            long now = SystemClock.uptimeMillis();
            deadlineUptimeMs = now + remainingMs;
            host.mainHandler.postDelayed(autoDismissRunnable, remainingMs);

            if (AnimUtils.areAnimationsEnabled(host.getContext())) {
                syncStripPivot();
                timerStrip.setScaleX(computeRemainingFraction(now));
                startStripLoop(host);
            } else {
                timerStrip.setScaleX(1f);
            }
        }

        private float computeRemainingFraction(long nowUptimeMs) {
            if (durationMs <= 0L) return 0f;
            long left = Math.max(0L, deadlineUptimeMs - nowUptimeMs);
            return Math.max(0f, Math.min(1f, (float) left / (float) durationMs));
        }

        private void startStripLoop(ToastHost host) {
            stopStripLoop();
            Choreographer.FrameCallback callback = new Choreographer.FrameCallback() {
                @Override
                public void doFrame(long frameTimeNanos) {
                    if (stripFrameCallback != this || dismissed || host.destroyed || !timerRunning || timerPaused) {
                        return;
                    }
                    long now = SystemClock.uptimeMillis();
                    if (now >= deadlineUptimeMs) {
                        stripFrameCallback = null;
                        timerRunning = false;
                        remainingMs = 0L;
                        timerStrip.setScaleX(0f);
                        host.mainHandler.removeCallbacks(autoDismissRunnable);
                        host.dismissEntry(Entry.this, true, false, 0f);
                        return;
                    }
                    syncStripPivot();
                    timerStrip.setScaleX(computeRemainingFraction(now));
                    Choreographer.getInstance().postFrameCallback(this);
                }
            };
            stripFrameCallback = callback;
            Choreographer.getInstance().postFrameCallback(callback);
        }

        private void stopStripLoop() {
            if (stripFrameCallback != null) {
                Choreographer.getInstance().removeFrameCallback(stripFrameCallback);
                stripFrameCallback = null;
            }
        }

        private void stopTimerCallbacks(ToastHost host) {
            host.mainHandler.removeCallbacks(autoDismissRunnable);
            stopStripLoop();
        }

        void syncStripPivot() {
            int w = timerStrip.getWidth();
            if (w <= 0) return;
            boolean isRtl = ViewCompat.getLayoutDirection(timerStrip) == ViewCompat.LAYOUT_DIRECTION_RTL;
            timerStrip.setPivotX(isRtl ? w : 0f);
            timerStrip.setPivotY(timerStrip.getHeight() * 0.5f);
        }

        float targetAlpha() {
            return backgroundSlot ? 0.70f : 1.0f;
        }

        void cancelAllAnimators(ToastHost host) {
            stopTimerCallbacks(host);
            timerRunning = false;
            if (enterAnim != null) {
                enterAnim.cancel();
                enterAnim = null;
            }
            if (badgeAnim != null) {
                badgeAnim.cancel();
                badgeAnim = null;
            }
            if (stackAnim != null) {
                stackAnim.cancel();
                stackAnim = null;
            }
            if (exitAnim != null) {
                exitAnim.cancel();
                exitAnim = null;
            }
            if (snapAnim != null) {
                snapAnim.cancel();
                snapAnim = null;
            }
            badgeHalo.animate().cancel();
            rootView.animate().cancel();
            glyph.cancel();
        }
    }

    private ToastHost(@NonNull Activity activity) {
        super(activity);
        this.activityRef = new WeakReference<>(activity);
        setClickable(false);
        setFocusable(false);
        setClipChildren(false);
        setClipToPadding(false);
        setTranslationZ(ThemePaletteManager.dpToPx(activity, 14));
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);

        layoutListener = this::updateHostPadding;

        ViewCompat.setOnApplyWindowInsetsListener(this, (v, insets) -> {
            Insets status = insets.getInsets(WindowInsetsCompat.Type.statusBars());
            Insets cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout());
            Insets navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());

            topInsetPx = Math.max(status.top, cutout.top);
            navBarBottomPx = navBars.bottom;
            imeBottomPx = ime.bottom;
            imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime()) || ime.bottom > navBars.bottom;
            updateHostPadding();
            return insets;
        });

        addOnAttachStateChangeListener(new OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(@NonNull View v) {
                if (!layoutListenerAttached) {
                    ViewTreeObserver vto = getViewTreeObserver();
                    if (vto.isAlive()) {
                        vto.addOnGlobalLayoutListener(layoutListener);
                        layoutListenerAttached = true;
                    }
                }
                ViewCompat.requestApplyInsets(ToastHost.this);
                updateHostPadding();
            }

            @Override
            public void onViewDetachedFromWindow(@NonNull View v) {
                detachLayoutListener();
                cleanupInternal(false);
            }
        });
    }

    @Nullable
    public static ToastHost getOrCreate(@Nullable Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return null;
        }
        ToastHost existing = HOSTS.get(activity);
        if (existing != null && !existing.destroyed && existing.isAttachedToWindow()) {
            existing.updateHostPadding();
            return existing;
        }
        View contentRaw = activity.findViewById(android.R.id.content);
        if (!(contentRaw instanceof ViewGroup)) {
            return null;
        }
        ViewGroup content = (ViewGroup) contentRaw;
        for (int i = content.getChildCount() - 1; i >= 0; i--) {
            View child = content.getChildAt(i);
            if (child instanceof ToastHost) {
                ToastHost found = (ToastHost) child;
                if (!found.destroyed) {
                    HOSTS.put(activity, found);
                    found.updateHostPadding();
                    return found;
                }
                content.removeViewAt(i);
            }
        }
        ToastHost host = new ToastHost(activity);
        content.addView(host, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        HOSTS.put(activity, host);
        host.updateHostPadding();
        return host;
    }

    public static void detach(@Nullable Activity activity) {
        if (activity == null) return;
        ToastHost host = HOSTS.remove(activity);
        if (host != null) {
            host.cleanupInternal(true);
        }
        View contentRaw = activity.findViewById(android.R.id.content);
        if (contentRaw instanceof ViewGroup) {
            ViewGroup content = (ViewGroup) contentRaw;
            for (int i = content.getChildCount() - 1; i >= 0; i--) {
                View child = content.getChildAt(i);
                if (child instanceof ToastHost) {
                    ((ToastHost) child).cleanupInternal(true);
                }
            }
        }
    }

    Entry enqueue(
            View toastView,
            View badgeHalo,
            View timerStrip,
            GlyphController glyph,
            long durationMs,
            int position
    ) {
        if (destroyed) {
            Entry dummy = new Entry(this, toastView, badgeHalo, timerStrip, glyph, durationMs, position);
            dummy.dismissed = true;
            return dummy;
        }

        if (activeEntries.size() >= MAX_VISIBLE) {
            Entry oldest = activeEntries.get(0);
            dismissEntry(oldest, true, false, 0f);
        }

        Entry entry = new Entry(this, toastView, badgeHalo, timerStrip, glyph, durationMs, position);
        updateHostPadding();

        FrameLayout.LayoutParams lp = toastView.getLayoutParams() instanceof FrameLayout.LayoutParams
                ? (FrameLayout.LayoutParams) toastView.getLayoutParams()
                : new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = (position == POSITION_TOP ? Gravity.TOP : Gravity.BOTTOM) | Gravity.CENTER_HORIZONTAL;
        toastView.setLayoutParams(lp);
        toastView.setElevation(ThemePaletteManager.dpToPx(getContext(), 12));

        timerStrip.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft) {
                entry.syncStripPivot();
            }
        });

        for (Entry prev : activeEntries) {
            applyStackSlot(prev, true, true);
        }

        activeEntries.add(entry);
        addView(toastView);
        toastView.bringToFront();

        timerStrip.setScaleX(1f);
        boolean animate = AnimUtils.areAnimationsEnabled(getContext());
        if (animate) {
            startEnterAnimation(entry);
        } else {
            toastView.setAlpha(1f);
            toastView.setTranslationY(0f);
            toastView.setScaleX(1f);
            toastView.setScaleY(1f);
            badgeHalo.setScaleX(1f);
            badgeHalo.setScaleY(1f);
            glyph.showCompleted();
            entry.startTimerIfNeeded(this);
        }
        return entry;
    }

    private void startEnterAnimation(Entry entry) {
        View view = entry.rootView;
        View badge = entry.badgeHalo;
        float startY = entry.position == POSITION_TOP
                ? -dp(56)
                : dp(56);

        view.setAlpha(0f);
        view.setTranslationY(startY);
        view.setScaleX(0.96f);
        view.setScaleY(0.96f);
        badge.setScaleX(0.6f);
        badge.setScaleY(0.6f);
        entry.glyph.reset();

        AnimatorSet enter = new AnimatorSet();
        enter.playTogether(
                ObjectAnimator.ofFloat(view, View.ALPHA, 0f, 1f),
                ObjectAnimator.ofFloat(view, View.TRANSLATION_Y, startY, 0f),
                ObjectAnimator.ofFloat(view, View.SCALE_X, 0.96f, 1f),
                ObjectAnimator.ofFloat(view, View.SCALE_Y, 0.96f, 1f)
        );
        enter.setDuration(ENTER_DURATION_MS);
        enter.setInterpolator(AnimUtils.DECELERATE);
        enter.addListener(new AnimatorListenerAdapter() {
            private boolean canceled = false;

            @Override
            public void onAnimationCancel(Animator animation) {
                canceled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (entry.enterAnim == animation) {
                    entry.enterAnim = null;
                }
                if (canceled || destroyed || entry.dismissed || !view.isAttachedToWindow()) {
                    return;
                }
                startBadgeAndGlyph(entry);
                entry.startTimerIfNeeded(ToastHost.this);
            }
        });
        entry.enterAnim = enter;
        enter.start();
    }

    private void startBadgeAndGlyph(Entry entry) {
        if (destroyed || entry.dismissed || !entry.rootView.isAttachedToWindow()) {
            return;
        }
        View badge = entry.badgeHalo;
        AnimatorSet pop = new AnimatorSet();
        pop.playTogether(
                ObjectAnimator.ofFloat(badge, View.SCALE_X, 0.6f, 1f),
                ObjectAnimator.ofFloat(badge, View.SCALE_Y, 0.6f, 1f)
        );
        pop.setDuration(BADGE_POP_DURATION_MS);
        pop.setInterpolator(AnimUtils.OVERSHOOT_SMALL);
        pop.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (entry.badgeAnim == animation) {
                    entry.badgeAnim = null;
                }
            }
        });
        entry.badgeAnim = pop;
        pop.start();
        entry.glyph.play();
    }

    private void applyStackSlot(Entry entry, boolean background, boolean animate) {
        if (entry.dismissed || destroyed) return;
        if (entry.enterAnim != null) {
            entry.enterAnim.cancel();
            entry.enterAnim = null;
            if (entry.badgeAnim == null) {
                entry.badgeHalo.setScaleX(1f);
                entry.badgeHalo.setScaleY(1f);
            }
            entry.glyph.showCompleted();
            entry.startTimerIfNeeded(this);
        }
        if (entry.stackAnim != null) {
            entry.stackAnim.cancel();
            entry.stackAnim = null;
        }

        entry.backgroundSlot = background;
        float targetY = background
                ? (entry.position == POSITION_TOP ? dp(10) : -dp(10))
                : 0f;
        float targetScale = background ? 0.94f : 1f;
        float targetAlpha = background ? 0.70f : 1f;
        entry.rootView.setElevation(dp(background ? 8 : 12));

        if (!animate || !AnimUtils.areAnimationsEnabled(getContext()) || !entry.rootView.isAttachedToWindow()) {
            entry.rootView.setTranslationY(targetY);
            entry.rootView.setScaleX(targetScale);
            entry.rootView.setScaleY(targetScale);
            entry.rootView.setAlpha(targetAlpha);
            return;
        }

        AnimatorSet set = new AnimatorSet();
        set.playTogether(
                ObjectAnimator.ofFloat(entry.rootView, View.TRANSLATION_Y, entry.rootView.getTranslationY(), targetY),
                ObjectAnimator.ofFloat(entry.rootView, View.SCALE_X, entry.rootView.getScaleX(), targetScale),
                ObjectAnimator.ofFloat(entry.rootView, View.SCALE_Y, entry.rootView.getScaleY(), targetScale),
                ObjectAnimator.ofFloat(entry.rootView, View.ALPHA, entry.rootView.getAlpha(), targetAlpha)
        );
        set.setDuration(STACK_DURATION_MS);
        set.setInterpolator(AnimUtils.DECELERATE);
        set.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (entry.stackAnim == animation) {
                    entry.stackAnim = null;
                }
            }
        });
        entry.stackAnim = set;
        set.start();
    }

    void dismissEntry(Entry entry, boolean animate, boolean bySwipe, float swipeDirectionSign) {
        if (entry.dismissed) return;
        entry.dismissed = true;
        activeEntries.remove(entry);
        entry.cancelAllAnimators(this);

        if (!activeEntries.isEmpty()) {
            Entry top = activeEntries.get(activeEntries.size() - 1);
            if (!top.swipeDragging) {
                applyStackSlot(top, false, !destroyed);
            }
        }

        if (destroyed || !animate || !AnimUtils.areAnimationsEnabled(getContext()) || !entry.rootView.isAttachedToWindow()) {
            removeEntryViewSafely(entry);
            return;
        }

        AnimatorSet exit = new AnimatorSet();
        if (bySwipe) {
            int width = Math.max(entry.rootView.getWidth(), getWidth());
            float dir = swipeDirectionSign >= 0f ? 1f : -1f;
            float targetX = dir * (width > 0 ? width : dp(320));
            exit.playTogether(
                    ObjectAnimator.ofFloat(entry.rootView, View.TRANSLATION_X, entry.rootView.getTranslationX(), targetX),
                    ObjectAnimator.ofFloat(entry.rootView, View.ALPHA, entry.rootView.getAlpha(), 0f)
            );
            exit.setInterpolator(AnimUtils.ACCELERATE);
        } else {
            float slideDelta = entry.position == POSITION_TOP ? -dp(12) : dp(12);
            exit.playTogether(
                    ObjectAnimator.ofFloat(entry.rootView, View.ALPHA, entry.rootView.getAlpha(), 0f),
                    ObjectAnimator.ofFloat(entry.rootView, View.TRANSLATION_Y, entry.rootView.getTranslationY(), entry.rootView.getTranslationY() + slideDelta)
            );
            exit.setInterpolator(AnimUtils.ACCELERATE);
        }
        exit.setDuration(EXIT_DURATION_MS);
        exit.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (entry.exitAnim == animation) {
                    entry.exitAnim = null;
                }
                removeEntryViewSafely(entry);
            }
        });
        entry.exitAnim = exit;
        exit.start();
    }

    private void removeEntryViewSafely(Entry entry) {
        View v = entry.rootView;
        if (v.getParent() == this) {
            removeView(v);
        } else if (v.getParent() instanceof ViewGroup) {
            ((ViewGroup) v.getParent()).removeView(v);
        }
    }

    private void updateHostPadding() {
        if (destroyed) return;
        int topPad = topInsetPx + dp(12);
        int bottomPad = navBarBottomPx + dp(12);

        if (imeVisible && imeBottomPx > 0) {
            bottomPad = Math.max(bottomPad, imeBottomPx + dp(12));
        } else {
            Activity activity = activityRef.get();
            View nav = activity != null ? activity.findViewById(R.id.floatingNavContainer) : null;
            if (nav != null && nav.getVisibility() == View.VISIBLE && nav.isAttachedToWindow()) {
                int navPad = dp(86);
                if (nav.getHeight() > 0 && getHeight() > 0) {
                    int[] hostLoc = new int[2];
                    int[] navLoc = new int[2];
                    getLocationInWindow(hostLoc);
                    nav.getLocationInWindow(navLoc);
                    int hostBottom = hostLoc[1] + getHeight();
                    int occupied = Math.max(0, hostBottom - navLoc[1]);
                    if (occupied > 0) {
                        navPad = occupied + dp(12);
                    }
                }
                bottomPad = Math.max(bottomPad, navPad);
            }
        }

        if (getPaddingTop() != topPad || getPaddingBottom() != bottomPad) {
            setPadding(0, topPad, 0, bottomPad);
        }
    }

    private void detachLayoutListener() {
        if (layoutListenerAttached) {
            ViewTreeObserver vto = getViewTreeObserver();
            if (vto.isAlive()) {
                vto.removeOnGlobalLayoutListener(layoutListener);
            }
            layoutListenerAttached = false;
        }
    }

    private void cleanupInternal(boolean removeFromParent) {
        destroyed = true;
        mainHandler.removeCallbacksAndMessages(null);
        detachLayoutListener();
        List<Entry> copy = new ArrayList<>(activeEntries);
        activeEntries.clear();
        for (Entry entry : copy) {
            entry.dismissed = true;
            entry.cancelAllAnimators(this);
            removeEntryViewSafely(entry);
        }
        removeAllViews();
        Activity act = activityRef.get();
        if (act != null && HOSTS.get(act) == this) {
            HOSTS.remove(act);
        }
        if (removeFromParent) {
            ViewParent parent = getParent();
            if (parent instanceof ViewGroup) {
                ((ViewGroup) parent).removeView(this);
            }
        }
    }

    private int dp(int value) {
        return ThemePaletteManager.dpToPx(getContext(), value);
    }

    static int dpStatic(Context context, int value) {
        return ThemePaletteManager.dpToPx(context, value);
    }
}