package com.sakib.portebo.ui;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.sakib.portebo.R;
import com.sakib.portebo.util.AnimUtils;

public class AlphabetIndexView extends View {

    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF thumbRect = new RectF();

    private boolean alphabetRequested = true;
    private boolean tallEnoughForLetters = true;
    private boolean alphabetMode = false;
    private String[] labels = new String[0];
    private int[] sectionPositions = new int[0];

    private int activeColor;
    private int textColor;
    private int thumbColor;
    private int activeSectionIndex = -1;
    private int lastJumpTargetPos = -1;
    private static final int INDEX_SLOT_COUNT = 27;

    private boolean dragging = false;
    private float thumbEnterPitchPx;
    private float thumbExitPitchPx;
    private float minLetterTextSizePx;
    private float maxLetterTextSizePx;
    private int lastLayoutW = -1;
    private int lastLayoutH = -1;
    private float cachedTopPadPx = 0f;
    private float cachedUsableH = 0f;
    private float cachedPitchPx = 0f;
    private float cachedTextSizePx = 0f;
    private float cachedTextOffsetY = 0f;
    private float cachedCenterX = 0f;

    private float padTopPx;
    private float padBottomPx;
    private float thumbWidthPx;
    private float minThumbHeightPx;
    private float thumbFraction = 0f;

    @Nullable
    private RecyclerView recyclerView;
    @Nullable
    private TextView bubbleView;
    @Nullable
    private FrameLayout bubbleHost;

    private final Runnable deferredSectionSync = () -> {
        if (alphabetMode && !dragging && recyclerView != null) {
            syncActiveSectionFromRecycler(recyclerView);
        }
    };

    private final RecyclerView.OnScrollListener scrollListener = new RecyclerView.OnScrollListener() {
        @Override
        public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
            if (dragging) return;
            if (alphabetMode) {
                syncActiveSectionFromRecycler(rv);
            } else {
                syncThumbFromRecycler(rv);
            }
        }
    };

    public AlphabetIndexView(Context context) {
        this(context, null);
    }

    public AlphabetIndexView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public AlphabetIndexView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 11f, getResources().getDisplayMetrics()));
        textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));

        padTopPx = ThemePaletteManager.dpToPx(context, 4);
        padBottomPx = ThemePaletteManager.dpToPx(context, 12);
        thumbWidthPx = ThemePaletteManager.dpToPx(context, 4);
        minThumbHeightPx = ThemePaletteManager.dpToPx(context, 36);
        thumbEnterPitchPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 10f, getResources().getDisplayMetrics());
        thumbExitPitchPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 12f, getResources().getDisplayMetrics());
        minLetterTextSizePx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 8f, getResources().getDisplayMetrics());
        maxLetterTextSizePx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 11f, getResources().getDisplayMetrics());
        refreshTheme();
    }

    public void refreshTheme() {
        Context c = getContext();
        activeColor = ThemePaletteManager.resolvePrimaryColor(c);
        textColor = ThemeColors.get(c, R.color.text_secondary);
        thumbColor = ColorUtils.setAlphaComponent(textColor, 95);
        if (bubbleView != null) {
            bubbleView.setTextColor(ThemePaletteManager.isPaletteActive(c)
                    ? ThemePaletteManager.resolveAccentOnFillColor(c) : 0xFFFFFFFF);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(activeColor);
            if (ThemePaletteManager.isPaletteAccentLowContrast(c)) {
                bg.setStroke(ThemePaletteManager.dpToPx(c, 1), ThemePaletteManager.resolveAccentTextColor(c));
            }
            bubbleView.setBackground(bg);
        }
        invalidate();
    }

    public boolean isAlphabetMode() {
        return alphabetMode;
    }

    public boolean canFitAllLetters() {
        return canFitAllLetters(getHeight());
    }

    public boolean canFitAllLetters(int viewHeightPx) {
        return true;
    }

    private float effectiveTopPad(float h) {
        return h > padTopPx + padBottomPx ? padTopPx : 0f;
    }

    private float effectiveUsableH(float h) {
        return h > padTopPx + padBottomPx ? (h - padTopPx - padBottomPx) : h;
    }

    public void attachToRecyclerView(@NonNull RecyclerView rv) {
        detachFromRecyclerView();
        recyclerView = rv;
        rv.addOnScrollListener(scrollListener);
        if (alphabetMode) {
            syncActiveSectionFromRecycler(rv);
        } else {
            syncThumbFromRecycler(rv);
        }
    }

    public void detachFromRecyclerView() {
        removeCallbacks(deferredSectionSync);
        if (recyclerView != null) {
            recyclerView.removeOnScrollListener(scrollListener);
            recyclerView = null;
        }
        hideBubbleImmediate();
    }

    private void applyEffectiveMode() {
        boolean nextAlphabet = alphabetRequested && tallEnoughForLetters && labels.length > 0;
        boolean changed = nextAlphabet != alphabetMode;
        alphabetMode = nextAlphabet;
        removeCallbacks(deferredSectionSync);
        if (!alphabetMode) {
            if (changed) {
                activeSectionIndex = -1;
                lastJumpTargetPos = -1;
                dragging = false;
                hideBubbleImmediate();
            }
            if (recyclerView != null && !dragging) {
                syncThumbFromRecycler(recyclerView);
            }
        } else if (!dragging) {
            syncActiveSectionFromRecycler(recyclerView);
            if (recyclerView != null) {
                post(deferredSectionSync);
            }
        }
        invalidate();
    }

    public void setAlphabetMode(boolean enabled, @NonNull String[] nextLabels, @NonNull int[] nextPositions) {
        alphabetRequested = enabled;
        labels = nextLabels;
        sectionPositions = nextPositions;
        applyEffectiveMode();
    }

    public void setThumbMode() {
        alphabetRequested = false;
        applyEffectiveMode();
    }

    public void resetToTop() {
        dragging = false;
        thumbFraction = 0f;
        lastJumpTargetPos = -1;
        removeCallbacks(deferredSectionSync);
        if (alphabetMode) {
            activeSectionIndex = firstOccupiedSectionIndex();
            if (recyclerView != null) {
                post(deferredSectionSync);
            }
        } else {
            activeSectionIndex = -1;
        }
        hideBubbleImmediate();
        invalidate();
    }

    private void syncActiveSectionFromRecycler(@Nullable RecyclerView rv) {
        int next = -1;
        if (alphabetMode && labels.length > 0 && sectionPositions.length > 0) {
            int first = RecyclerView.NO_POSITION;
            if (rv != null) {
                RecyclerView.LayoutManager lm = rv.getLayoutManager();
                if (lm instanceof LinearLayoutManager) {
                    first = ((LinearLayoutManager) lm).findFirstVisibleItemPosition();
                }
            }
            if (first != RecyclerView.NO_POSITION) {
                next = findSectionIndexForPosition(first);
            } else {
                next = firstOccupiedSectionIndex();
            }
        }
        if (next != activeSectionIndex) {
            activeSectionIndex = next;
            invalidate();
        }
    }

    private int findSectionIndexForPosition(int pos) {
        if (pos < 0) return -1;
        int limit = Math.min(labels.length, sectionPositions.length);
        int found = -1;
        for (int i = 0; i < limit; i++) {
            int sectionPos = sectionPositions[i];
            if (sectionPos >= 0 && sectionPos <= pos) {
                found = i;
            }
        }
        return found != -1 ? found : firstOccupiedSectionIndex();
    }

    private int firstOccupiedSectionIndex() {
        int limit = Math.min(labels.length, sectionPositions.length);
        for (int i = 0; i < limit; i++) {
            if (sectionPositions[i] >= 0) {
                return i;
            }
        }
        return -1;
    }

    private void syncThumbFromRecycler(@NonNull RecyclerView rv) {
        int range = rv.computeVerticalScrollRange();
        int extent = rv.computeVerticalScrollExtent();
        int offset = rv.computeVerticalScrollOffset();
        int maxOffset = Math.max(0, range - extent);
        thumbFraction = maxOffset > 0 ? Math.max(0f, Math.min(1f, offset / (float) maxOffset)) : 0f;
        invalidate();
    }

    private boolean recomputeMetrics(int w, int h) {
        if (w <= 0 || h <= 0) return false;
        if (w == lastLayoutW && h == lastLayoutH) return false;
        lastLayoutW = w;
        lastLayoutH = h;
        cachedTopPadPx = effectiveTopPad(h);
        cachedUsableH = effectiveUsableH(h);
        cachedPitchPx = cachedUsableH > 0f ? (cachedUsableH / INDEX_SLOT_COUNT) : 0f;
        if (tallEnoughForLetters && cachedPitchPx < thumbEnterPitchPx) {
            tallEnoughForLetters = false;
        } else if (!tallEnoughForLetters && cachedPitchPx >= thumbExitPitchPx) {
            tallEnoughForLetters = true;
        }
        float targetTextPx = 0.8f * cachedPitchPx;
        cachedTextSizePx = Math.max(minLetterTextSizePx, Math.min(maxLetterTextSizePx, targetTextPx));
        textPaint.setTextSize(cachedTextSizePx);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        cachedTextOffsetY = -(fm.ascent + fm.descent) * 0.5f;
        cachedCenterX = w * 0.5f;
        return true;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float topPad = cachedTopPadPx;
        float usableH = cachedUsableH;
        if (w <= 0f || usableH <= 0f) return;

        if (alphabetMode) {
            int n = labels.length;
            if (n <= 0 || cachedPitchPx <= 0f) return;
            for (int i = 0; i < n; i++) {
                if (i == activeSectionIndex) {
                    textPaint.setColor(activeColor);
                    textPaint.setFakeBoldText(true);
                } else {
                    textPaint.setColor(textColor);
                    textPaint.setFakeBoldText(false);
                }
                float cy = topPad + cachedPitchPx * (i + 0.5f) + cachedTextOffsetY;
                canvas.drawText(labels[i], cachedCenterX, cy, textPaint);
            }
            textPaint.setFakeBoldText(false);
            return;
        }

        if (recyclerView == null || recyclerView.getAdapter() == null) return;
        int range = recyclerView.computeVerticalScrollRange();
        int extent = recyclerView.computeVerticalScrollExtent();
        if (range <= extent || extent <= 0) return;

        float thumbH = Math.max(minThumbHeightPx, usableH * (extent / (float) range));
        thumbH = Math.min(usableH, thumbH);
        float top = topPad + (usableH - thumbH) * thumbFraction;
        float left = (w - thumbWidthPx) * 0.5f;
        thumbRect.set(left, top, left + thumbWidthPx, top + thumbH);
        thumbPaint.setColor(dragging ? activeColor : thumbColor);
        float r = thumbWidthPx * 0.5f;
        canvas.drawRoundRect(thumbRect, r, r, thumbPaint);
    }

    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        if (!isEnabled() || getVisibility() != VISIBLE || getAlpha() <= 0.01f) {
            return false;
        }
        if (recyclerView == null || recyclerView.getAdapter() == null
                || recyclerView.getAdapter().getItemCount() == 0) {
            return false;
        }
        int action = event.getActionMasked();
        if (alphabetMode) {
            return handleAlphabetTouch(action, event.getY());
        }
        return handleThumbTouch(action, event.getY());
    }

    private boolean handleAlphabetTouch(int action, float y) {
        int n = labels.length;
        if (n <= 0) return false;
        float topPad = cachedUsableH > 0f ? cachedTopPadPx : effectiveTopPad(getHeight());
        float usableH = cachedUsableH > 0f ? cachedUsableH : effectiveUsableH(getHeight());
        if (usableH <= 0f) return false;

        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
            if (action == MotionEvent.ACTION_DOWN) {
                lastJumpTargetPos = -1;
                removeCallbacks(deferredSectionSync);
            }
            dragging = true;
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            float frac = Math.max(0f, Math.min(0.9999f, (y - topPad) / usableH));
            int idx = Math.max(0, Math.min(n - 1, (int) (frac * n)));
            if (action == MotionEvent.ACTION_DOWN || idx != activeSectionIndex) {
                int targetPos = findNearestSectionPosition(idx);
                activeSectionIndex = idx;
                lastJumpTargetPos = targetPos;
                if (targetPos >= 0 && recyclerView != null) {
                    RecyclerView.LayoutManager lm = recyclerView.getLayoutManager();
                    if (lm instanceof LinearLayoutManager) {
                        ((LinearLayoutManager) lm).scrollToPositionWithOffset(targetPos, 0);
                    } else {
                        recyclerView.scrollToPosition(targetPos);
                    }
                }
                invalidate();
            }
            showOrMoveBubble(labels[idx], y);
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            dragging = false;
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(false);
            }
            hideBubble();
            if (lastJumpTargetPos >= 0) {
                int landed = findSectionIndexForPosition(lastJumpTargetPos);
                lastJumpTargetPos = -1;
                if (landed != activeSectionIndex) {
                    activeSectionIndex = landed;
                    invalidate();
                }
                if (recyclerView != null) {
                    removeCallbacks(deferredSectionSync);
                    post(deferredSectionSync);
                }
            } else {
                syncActiveSectionFromRecycler(recyclerView);
            }
            return true;
        }
        return false;
    }

    private int findNearestSectionPosition(int idx) {
        if (idx < 0) idx = 0;
        for (int i = idx; i < sectionPositions.length; i++) {
            if (sectionPositions[i] >= 0) {
                return sectionPositions[i];
            }
        }
        return -1;
    }

    private boolean handleThumbTouch(int action, float y) {
        if (recyclerView == null || recyclerView.getAdapter() == null) return false;
        int range = recyclerView.computeVerticalScrollRange();
        int extent = recyclerView.computeVerticalScrollExtent();
        if (range <= extent || extent <= 0) return false;

        float topPad = cachedUsableH > 0f ? cachedTopPadPx : effectiveTopPad(getHeight());
        float usableH = cachedUsableH > 0f ? cachedUsableH : effectiveUsableH(getHeight());
        if (usableH <= 0f) return false;

        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
            dragging = true;
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            float frac = Math.max(0f, Math.min(1f, (y - topPad) / usableH));
            thumbFraction = frac;
            int itemCount = recyclerView.getAdapter().getItemCount();
            int targetPos = Math.max(0, Math.min(itemCount - 1, Math.round(frac * (itemCount - 1))));
            RecyclerView.LayoutManager lm = recyclerView.getLayoutManager();
            if (lm instanceof LinearLayoutManager) {
                ((LinearLayoutManager) lm).scrollToPositionWithOffset(targetPos, 0);
            } else {
                recyclerView.scrollToPosition(targetPos);
            }
            invalidate();
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            dragging = false;
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(false);
            }
            invalidate();
            return true;
        }
        return false;
    }

    private void showOrMoveBubble(@NonNull String letter, float localY) {
        Activity activity = unwrapActivity(getContext());
        if (activity == null) return;
        FrameLayout host = resolveContentFrame(activity);
        if (host == null || !host.isAttachedToWindow()) return;

        int size = ThemePaletteManager.dpToPx(getContext(), 52);
        if (bubbleView == null || bubbleHost != host) {
            hideBubbleImmediate();
            Context c = getContext();
            TextView tv = new TextView(c);
            tv.setGravity(Gravity.CENTER);
            tv.setTextColor(ThemePaletteManager.isPaletteActive(c)
                    ? ThemePaletteManager.resolveAccentOnFillColor(c) : 0xFFFFFFFF);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f);
            tv.setTypeface(tv.getTypeface(), Typeface.BOLD);
            tv.setElevation(ThemePaletteManager.dpToPx(c, 6));
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(activeColor);
            if (ThemePaletteManager.isPaletteAccentLowContrast(c)) {
                bg.setStroke(ThemePaletteManager.dpToPx(c, 1), ThemePaletteManager.resolveAccentTextColor(c));
            }
            tv.setBackground(bg);

            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size);
            host.addView(tv, lp);
            bubbleView = tv;
            bubbleHost = host;

            if (AnimUtils.areAnimationsEnabled(getContext())) {
                tv.setAlpha(0f);
                tv.setScaleX(0.85f);
                tv.setScaleY(0.85f);
                tv.animate()
                        .alpha(1f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(120L)
                        .setInterpolator(AnimUtils.DECELERATE)
                        .withEndAction(null)
                        .start();
            } else {
                tv.setAlpha(1f);
                tv.setScaleX(1f);
                tv.setScaleY(1f);
            }
        }

        bubbleView.setText(letter);
        int[] hostLoc = new int[2];
        int[] selfLoc = new int[2];
        host.getLocationInWindow(hostLoc);
        getLocationInWindow(selfLoc);

        boolean isRtl = ViewCompat.getLayoutDirection(this) == ViewCompat.LAYOUT_DIRECTION_RTL;
        int gap = ThemePaletteManager.dpToPx(getContext(), 16);
        int x = isRtl
                ? (selfLoc[0] - hostLoc[0] + getWidth() + gap)
                : (selfLoc[0] - hostLoc[0] - size - gap);
        x = Math.max(ThemePaletteManager.dpToPx(getContext(), 8),
                Math.min(host.getWidth() - size - ThemePaletteManager.dpToPx(getContext(), 8), x));

        float selfH = getHeight();
        float topPad = effectiveTopPad(selfH);
        float bottomPad = selfH > padTopPx + padBottomPx ? padBottomPx : 0f;
        float clampedLocalY = Math.max(topPad, Math.min(selfH - bottomPad, localY));
        int y = Math.round(selfLoc[1] - hostLoc[1] + clampedLocalY - size * 0.5f);
        y = Math.max(ThemePaletteManager.dpToPx(getContext(), 8),
                Math.min(host.getHeight() - size - ThemePaletteManager.dpToPx(getContext(), 8), y));

        bubbleView.setX(x);
        bubbleView.setY(y);
    }

    private void hideBubble() {
        final TextView tv = bubbleView;
        if (tv == null) return;
        if (!AnimUtils.areAnimationsEnabled(getContext())) {
            hideBubbleImmediate();
            return;
        }
        tv.animate().cancel();
        tv.animate()
                .alpha(0f)
                .scaleX(0.85f)
                .scaleY(0.85f)
                .setDuration(120L)
                .setInterpolator(AnimUtils.ACCELERATE)
                .withEndAction(() -> {
                    if (tv == bubbleView) {
                        hideBubbleImmediate();
                    }
                })
                .start();
    }

    public void hideBubbleImmediate() {
        if (bubbleView != null) {
            bubbleView.animate().cancel();
            ViewParent p = bubbleView.getParent();
            if (p instanceof ViewGroup) {
                ((ViewGroup) p).removeView(bubbleView);
            }
            bubbleView = null;
        }
        bubbleHost = null;
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (changed && recomputeMetrics(right - left, bottom - top)) {
            applyEffectiveMode();
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) return;
        if (w != oldw || h != oldh) {
            boolean changed = recomputeMetrics(w, h);
            hideBubbleImmediate();
            if (changed) {
                applyEffectiveMode();
            }
        }
    }

    @Override
    protected void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        padTopPx = ThemePaletteManager.dpToPx(getContext(), 4);
        padBottomPx = ThemePaletteManager.dpToPx(getContext(), 12);
        thumbWidthPx = ThemePaletteManager.dpToPx(getContext(), 4);
        minThumbHeightPx = ThemePaletteManager.dpToPx(getContext(), 36);
        thumbEnterPitchPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 10f, getResources().getDisplayMetrics());
        thumbExitPitchPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 12f, getResources().getDisplayMetrics());
        minLetterTextSizePx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 8f, getResources().getDisplayMetrics());
        maxLetterTextSizePx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 11f, getResources().getDisplayMetrics());
        lastLayoutW = -1;
        lastLayoutH = -1;
        if (recomputeMetrics(getWidth(), getHeight())) {
            applyEffectiveMode();
        }
        hideBubbleImmediate();
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(deferredSectionSync);
        hideBubbleImmediate();
        super.onDetachedFromWindow();
    }

    @Nullable
    private static Activity unwrapActivity(@Nullable Context context) {
        Context cur = context;
        while (cur instanceof ContextWrapper) {
            if (cur instanceof Activity) {
                return (Activity) cur;
            }
            cur = ((ContextWrapper) cur).getBaseContext();
        }
        return null;
    }

    @Nullable
    private static FrameLayout resolveContentFrame(@NonNull Activity activity) {
        View content = activity.findViewById(android.R.id.content);
        return content instanceof FrameLayout ? (FrameLayout) content : null;
    }
}