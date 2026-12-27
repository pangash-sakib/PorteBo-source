package com.sakib.portebo.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Interpolator;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.LinearSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.sakib.portebo.R;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.Motion;

import java.util.ArrayList;
import java.util.List;

public class WheelPickerView extends FrameLayout {
    public interface OnValueSelectedListener {
        void onValueSelected(int index, String label);
    }

    private static final int VISIBLE_ROW_COUNT = 5;
    private static final int PAD_ROWS = (VISIBLE_ROW_COUNT - 1) / 2;
    private static final int ROW_HEIGHT_DP = 44;
    private static final float SELECTED_SCALE = 1.06f;
    private static final float NEIGHBOR_SCALE = 0.85f;
    private static final float OUTER_SCALE = 0.74f;
    private static final float NEIGHBOR_ALPHA = 0.70f;
    private static final float OUTER_ALPHA = 0.40f;
    private static final float FLING_VELOCITY_DAMPING = 0.85f;
    private static final int TARGET_VIRTUAL_ROWS = 10000;

    private static final int PAPER_BORDER_CARD = 0xFF3A3835;
    private static final int PAPER_TEXT_PRIMARY = 0xFFF5F3F0;
    private static final int PAPER_TEXT_SECONDARY = 0xFFCCC7C1;

    private final List<String> items = new ArrayList<>();
    private boolean wrap = false;
    private int rowHeightPx;
    private int centerOffsetPx;
    private int selectedIndex = 0;
    private int middleBase = 0;
    private int totalAdapterCount = 0;
    private boolean hadScrollSinceIdle = false;
    private float lastScrollDy = 0f;
    @Nullable
    private View lastSettledView = null;
    private boolean suppressCallbacks = false;

    private int primaryTextColor;
    private int secondaryTextColor;

    private float bandSideMarginPx;
    private float bandCornerRadiusPx;
    private final Paint bandFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bandStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bandRect = new RectF();

    private WheelRecyclerView recyclerView;
    private LinearLayoutManager layoutManager;
    private WheelSnapHelper snapHelper;
    private WheelAdapter adapter;
    @Nullable
    private OnValueSelectedListener listener;
    private final Runnable updateTransformsRunnable = this::updateRowTransforms;

    public WheelPickerView(@NonNull Context context) {
        super(context);
        init(context);
    }

    public WheelPickerView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public WheelPickerView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        rowHeightPx = ThemePaletteManager.dpToPx(context, ROW_HEIGHT_DP);
        centerOffsetPx = rowHeightPx * PAD_ROWS;
        bandSideMarginPx = ThemePaletteManager.dpToPx(context, 4);
        bandCornerRadiusPx = ThemePaletteManager.dpToPx(context, 12);
        bandFillPaint.setStyle(Paint.Style.FILL);
        bandStrokePaint.setStyle(Paint.Style.STROKE);

        setClipChildren(true);
        setClipToPadding(true);

        recyclerView = new WheelRecyclerView(context);
        recyclerView.setOverScrollMode(OVER_SCROLL_NEVER);
        recyclerView.setClipToPadding(true);
        recyclerView.setHasFixedSize(true);
        recyclerView.setItemAnimator(null);
        recyclerView.setNestedScrollingEnabled(false);
        recyclerView.setVerticalFadingEdgeEnabled(true);
        recyclerView.setFadingEdgeLength(Math.round(rowHeightPx * VISIBLE_ROW_COUNT * 0.30f));
        recyclerView.setPadding(0, 0, 0, 0);
        recyclerView.addItemDecoration(new BandItemDecoration());

        layoutManager = new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false);
        recyclerView.setLayoutManager(layoutManager);

        adapter = new WheelAdapter();
        recyclerView.setAdapter(adapter);

        snapHelper = new WheelSnapHelper();
        snapHelper.attachToRecyclerView(recyclerView);

        recyclerView.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
            @Override
            public boolean onInterceptTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    Motion.cancelWheelSettle(lastSettledView);
                    lastSettledView = null;
                    hadScrollSinceIdle = false;
                    if (rv.getParent() != null) {
                        rv.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                }
                return false;
            }
        });

        recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy != 0) {
                    hadScrollSinceIdle = true;
                    lastScrollDy = dy;
                }
                updateRowTransforms();
                syncSelectionFromCenter(rv.getScrollState() != RecyclerView.SCROLL_STATE_IDLE);
            }

            @Override
            public void onScrollStateChanged(@NonNull RecyclerView rv, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    finalizeSnapAtIdle();
                }
            }
        });

        addView(recyclerView, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                rowHeightPx * VISIBLE_ROW_COUNT
        ));

        applyThemeColors(context);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        applyThemeColors(getContext());
        updateRowTransforms();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (recyclerView != null) {
            recyclerView.removeCallbacks(updateTransformsRunnable);
            Motion.cancelWheelSettle(lastSettledView);
            lastSettledView = null;
            for (int i = 0; i < recyclerView.getChildCount(); i++) {
                recyclerView.getChildAt(i).animate().cancel();
            }
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int fixedHeightSpec = MeasureSpec.makeMeasureSpec(rowHeightPx * VISIBLE_ROW_COUNT, MeasureSpec.EXACTLY);
        super.onMeasure(widthMeasureSpec, fixedHeightSpec);
    }

    public void applyThemeColors(Context context) {
        if (context == null) return;
        boolean dark = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        boolean darkPaper = dark && ThemePaletteManager.isEyeComfortEnabled(context);

        primaryTextColor = darkPaper
                ? PAPER_TEXT_PRIMARY
                : ContextCompat.getColor(context, R.color.text_primary);
        secondaryTextColor = darkPaper
                ? PAPER_TEXT_SECONDARY
                : ContextCompat.getColor(context, R.color.text_secondary);

        int borderBase = darkPaper
                ? PAPER_BORDER_CARD
                : ContextCompat.getColor(context, R.color.border_card);
        int accent = ThemePaletteManager.resolvePrimaryColor(context);

        int bandFill = ColorUtils.setAlphaComponent(accent, dark ? 36 : 22);
        int bandStroke = ColorUtils.setAlphaComponent(
                ColorUtils.blendARGB(borderBase, accent, 0.35f),
                dark ? 160 : 128
        );

        bandFillPaint.setColor(bandFill);
        bandStrokePaint.setColor(bandStroke);
        bandStrokePaint.setStrokeWidth(ThemePaletteManager.dpToPx(context, 1));
        if (recyclerView != null) {
            recyclerView.invalidateItemDecorations();
        }

        updateRowTransforms();
    }

    public void setItems(@NonNull List<String> labels, boolean wrap) {
        items.clear();
        items.addAll(labels);
        this.wrap = wrap && items.size() > 1;
        if (items.isEmpty()) {
            totalAdapterCount = 0;
            middleBase = 0;
            selectedIndex = 0;
        } else if (this.wrap) {
            int n = items.size();
            int loops = Math.max(200, TARGET_VIRTUAL_ROWS / n);
            if ((loops & 1) == 1) {
                loops++;
            }
            totalAdapterCount = loops * n;
            middleBase = (loops / 2) * n;
            selectedIndex = Math.max(0, Math.min(n - 1, selectedIndex));
        } else {
            totalAdapterCount = items.size() + PAD_ROWS * 2;
            middleBase = PAD_ROWS;
            selectedIndex = Math.max(0, Math.min(items.size() - 1, selectedIndex));
        }
        adapter.notifyDataSetChanged();
        if (!items.isEmpty()) {
            suppressCallbacks = true;
            layoutManager.scrollToPositionWithOffset(middleBase + selectedIndex, centerOffsetPx);
            suppressCallbacks = false;
            updateRowTransforms();
            recyclerView.post(updateTransformsRunnable);
        }
    }

    public void setSelectedIndex(int index, boolean animate) {
        if (items.isEmpty()) return;
        int clamped = Math.max(0, Math.min(items.size() - 1, index));
        boolean changed = clamped != selectedIndex;
        selectedIndex = clamped;

        int targetAdapterPos = resolveClosestAdapterPosition(clamped);
        if (animate && AnimUtils.areAnimationsEnabled(getContext()) && recyclerView.getHeight() > 0) {
            int currentCenterPos = findCenterAdapterPosition();
            if (currentCenterPos != RecyclerView.NO_POSITION) {
                int deltaRows = targetAdapterPos - currentCenterPos;
                if (deltaRows != 0) {
                    recyclerView.smoothScrollBy(0, deltaRows * rowHeightPx);
                    return;
                }
            }
        }
        suppressCallbacks = true;
        layoutManager.scrollToPositionWithOffset(targetAdapterPos, centerOffsetPx);
        suppressCallbacks = false;
        updateRowTransforms();
        recyclerView.post(updateTransformsRunnable);
        if (changed && listener != null) {
            listener.onValueSelected(selectedIndex, items.get(selectedIndex));
        }
    }

    public int getSelectedIndex() {
        return selectedIndex;
    }

    @Nullable
    public String getSelectedLabel() {
        if (selectedIndex < 0 || selectedIndex >= items.size()) return null;
        return items.get(selectedIndex);
    }

    public void setOnValueSelectedListener(@Nullable OnValueSelectedListener listener) {
        this.listener = listener;
    }

    public void commitPendingSnap() {
        if (items.isEmpty()) return;
        recyclerView.stopScroll();
        View snapView = snapHelper.findSnapView(layoutManager);
        if (snapView != null) {
            int[] dist = snapHelper.calculateDistanceToFinalSnap(layoutManager, snapView);
            if (dist != null && (dist[0] != 0 || dist[1] != 0)) {
                recyclerView.scrollBy(dist[0], dist[1]);
            }
            int pos = recyclerView.getChildAdapterPosition(snapView);
            if (pos != RecyclerView.NO_POSITION) {
                int logical = toLogicalIndex(pos);
                if (logical != selectedIndex) {
                    selectedIndex = logical;
                    if (!suppressCallbacks && listener != null) {
                        listener.onValueSelected(selectedIndex, items.get(selectedIndex));
                    }
                }
            }
        }
        updateRowTransforms();
    }

    private int resolveClosestAdapterPosition(int logicalIndex) {
        if (!wrap) {
            return PAD_ROWS + logicalIndex;
        }
        int n = items.size();
        int currentPos = findCenterAdapterPosition();
        if (currentPos == RecyclerView.NO_POSITION) {
            return middleBase + logicalIndex;
        }
        int currentLogical = toLogicalIndex(currentPos);
        int delta = logicalIndex - currentLogical;
        if (delta > n / 2) {
            delta -= n;
        } else if (delta < -n / 2) {
            delta += n;
        }
        int candidate = currentPos + delta;
        if (candidate < n * 2 || candidate >= totalAdapterCount - n * 2) {
            return middleBase + logicalIndex;
        }
        return candidate;
    }

    private boolean isSpacerPosition(int adapterPosition) {
        return !wrap && (adapterPosition < PAD_ROWS || adapterPosition >= PAD_ROWS + items.size());
    }

    private int findCenterAdapterPosition() {
        int childCount = recyclerView.getChildCount();
        if (childCount == 0) return RecyclerView.NO_POSITION;
        float centerY = recyclerView.getHeight() * 0.5f;
        View closest = null;
        float minDist = Float.MAX_VALUE;
        for (int i = 0; i < childCount; i++) {
            View child = recyclerView.getChildAt(i);
            int pos = recyclerView.getChildAdapterPosition(child);
            if (pos == RecyclerView.NO_POSITION || isSpacerPosition(pos)) continue;
            float childCenterY = (child.getTop() + child.getBottom()) * 0.5f;
            float dist = Math.abs(childCenterY - centerY);
            if (dist < minDist) {
                minDist = dist;
                closest = child;
            }
        }
        return closest != null ? recyclerView.getChildAdapterPosition(closest) : RecyclerView.NO_POSITION;
    }

    private void syncSelectionFromCenter(boolean allowHaptic) {
        if (items.isEmpty()) return;
        int pos = findCenterAdapterPosition();
        if (pos == RecyclerView.NO_POSITION || isSpacerPosition(pos)) return;
        int logical = toLogicalIndex(pos);
        if (logical != selectedIndex) {
            selectedIndex = logical;
            if (!suppressCallbacks) {
                if (allowHaptic) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                if (listener != null) {
                    listener.onValueSelected(selectedIndex, items.get(selectedIndex));
                }
            }
        }
    }

    private void finalizeSnapAtIdle() {
        if (items.isEmpty()) return;
        View snapView = snapHelper.findSnapView(layoutManager);
        if (snapView != null) {
            int pos = recyclerView.getChildAdapterPosition(snapView);
            if (pos != RecyclerView.NO_POSITION && !isSpacerPosition(pos)) {
                int logical = toLogicalIndex(pos);
                if (logical != selectedIndex) {
                    selectedIndex = logical;
                    if (!suppressCallbacks && listener != null) {
                        listener.onValueSelected(selectedIndex, items.get(selectedIndex));
                    }
                }
                int n = items.size();
                if (wrap && (pos < n * 10 || pos > totalAdapterCount - n * 10)) {
                    suppressCallbacks = true;
                    layoutManager.scrollToPositionWithOffset(middleBase + logical, centerOffsetPx);
                    suppressCallbacks = false;
                }
            }
        }
        updateRowTransforms();
        if (hadScrollSinceIdle && snapView != null && AnimUtils.areAnimationsEnabled(getContext())) {
            hadScrollSinceIdle = false;
            Motion.cancelWheelSettle(lastSettledView);
            lastSettledView = snapView;
            Motion.playWheelSettle(snapView, lastScrollDy >= 0f ? 1f : -1f);
        } else {
            hadScrollSinceIdle = false;
        }
    }

    private void updateRowTransforms() {
        int h = recyclerView.getHeight();
        if (h <= 0 || rowHeightPx <= 0) return;
        int count = recyclerView.getChildCount();
        for (int i = 0; i < count; i++) {
            applyRowTransform(recyclerView.getChildAt(i));
        }
    }

    private void applyRowTransform(@NonNull View child) {
        int h = recyclerView.getHeight();
        if (h <= 0 || rowHeightPx <= 0) return;
        int pos = recyclerView.getChildAdapterPosition(child);
        if (pos != RecyclerView.NO_POSITION && isSpacerPosition(pos)) {
            child.animate().cancel();
            child.setAlpha(0f);
            child.setScaleX(1f);
            child.setScaleY(1f);
            return;
        }
        float centerY = h * 0.5f;
        float childCenterY = (child.getTop() + child.getBottom()) * 0.5f;
        float distRows = Math.min(2.0f, Math.abs(childCenterY - centerY) / (float) rowHeightPx);

        float scale;
        float alpha;
        if (distRows <= 1.0f) {
            scale = SELECTED_SCALE - (SELECTED_SCALE - NEIGHBOR_SCALE) * distRows;
            alpha = 1.0f - (1.0f - NEIGHBOR_ALPHA) * distRows;
        } else {
            float outerFraction = distRows - 1.0f;
            scale = NEIGHBOR_SCALE - (NEIGHBOR_SCALE - OUTER_SCALE) * outerFraction;
            alpha = NEIGHBOR_ALPHA - (NEIGHBOR_ALPHA - OUTER_ALPHA) * outerFraction;
        }

        child.animate().cancel();
        if (child.getWidth() > 0 && child.getHeight() > 0) {
            child.setPivotX(child.getWidth() * 0.5f);
            child.setPivotY(child.getHeight() * 0.5f);
        }
        child.setScaleX(scale);
        child.setScaleY(scale);
        child.setAlpha(alpha);

        if (child instanceof TextView) {
            TextView tv = (TextView) child;
            float colorFraction = Math.min(1.0f, distRows);
            tv.setTextColor(
                    ColorUtils.blendARGB(primaryTextColor, secondaryTextColor, colorFraction)
            );
            Typeface targetTypeface = distRows < 0.35f ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
            if (tv.getTypeface() != targetTypeface) {
                tv.setTypeface(targetTypeface);
            }
        }
    }

    private int toLogicalIndex(int adapterPosition) {
        if (items.isEmpty()) return 0;
        if (!wrap) {
            int idx = adapterPosition - PAD_ROWS;
            return Math.max(0, Math.min(items.size() - 1, idx));
        }
        int n = items.size();
        int mod = adapterPosition % n;
        return mod < 0 ? mod + n : mod;
    }

    private final class BandItemDecoration extends RecyclerView.ItemDecoration {
        @Override
        public void onDraw(@NonNull Canvas c, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
            int w = parent.getWidth();
            int h = parent.getHeight();
            if (w <= 0 || h <= 0 || rowHeightPx <= 0) return;

            float left = bandSideMarginPx;
            float right = w - bandSideMarginPx;
            if (right <= left) return;

            float top = (h - rowHeightPx) * 0.5f;
            float bottom = top + rowHeightPx;
            bandRect.set(left, top, right, bottom);
            c.drawRoundRect(bandRect, bandCornerRadiusPx, bandCornerRadiusPx, bandFillPaint);

            float halfStroke = bandStrokePaint.getStrokeWidth() * 0.5f;
            bandRect.inset(halfStroke, halfStroke);
            float strokeRadius = Math.max(0f, bandCornerRadiusPx - halfStroke);
            c.drawRoundRect(bandRect, strokeRadius, strokeRadius, bandStrokePaint);
        }
    }

    private final class WheelRecyclerView extends RecyclerView {
        WheelRecyclerView(@NonNull Context context) {
            super(context);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            updateRowTransforms();
        }

        @Override
        public boolean fling(int velocityX, int velocityY) {
            int dampedY = Math.round(velocityY * FLING_VELOCITY_DAMPING);
            return super.fling(velocityX, dampedY);
        }

        @Override
        public void smoothScrollBy(int dx, int dy) {
            if (!AnimUtils.areAnimationsEnabled(getContext())) {
                scrollBy(dx, dy);
                updateRowTransforms();
                return;
            }
            super.smoothScrollBy(dx, dy);
        }

        @Override
        public void smoothScrollBy(int dx, int dy, @Nullable Interpolator interpolator) {
            if (!AnimUtils.areAnimationsEnabled(getContext())) {
                scrollBy(dx, dy);
                updateRowTransforms();
                return;
            }
            super.smoothScrollBy(dx, dy, interpolator);
        }
    }

    private final class WheelSnapHelper extends LinearSnapHelper {
        @Nullable
        @Override
        public View findSnapView(RecyclerView.LayoutManager lm) {
            if (items.isEmpty()) return null;
            int childCount = recyclerView.getChildCount();
            if (childCount == 0) return null;
            float centerY = recyclerView.getHeight() * 0.5f;
            View closest = null;
            float minDist = Float.MAX_VALUE;
            for (int i = 0; i < childCount; i++) {
                View child = recyclerView.getChildAt(i);
                int pos = recyclerView.getChildAdapterPosition(child);
                if (pos == RecyclerView.NO_POSITION || isSpacerPosition(pos)) continue;
                float childCenterY = (child.getTop() + child.getBottom()) * 0.5f;
                float dist = Math.abs(childCenterY - centerY);
                if (dist < minDist) {
                    minDist = dist;
                    closest = child;
                }
            }
            return closest;
        }

        @Override
        public int findTargetSnapPosition(RecyclerView.LayoutManager lm, int velocityX, int velocityY) {
            int target = super.findTargetSnapPosition(lm, velocityX, velocityY);
            if (target == RecyclerView.NO_POSITION || items.isEmpty() || wrap) {
                return target;
            }
            return Math.max(PAD_ROWS, Math.min(PAD_ROWS + items.size() - 1, target));
        }

        @Override
        public boolean onFling(int velocityX, int velocityY) {
            if (!AnimUtils.areAnimationsEnabled(getContext())) {
                View snapView = findSnapView(layoutManager);
                if (snapView != null) {
                    int[] dist = calculateDistanceToFinalSnap(layoutManager, snapView);
                    if (dist != null && (dist[0] != 0 || dist[1] != 0)) {
                        recyclerView.scrollBy(dist[0], dist[1]);
                    }
                    finalizeSnapAtIdle();
                }
                return true;
            }
            return super.onFling(velocityX, velocityY);
        }
    }

    private final class WheelAdapter extends RecyclerView.Adapter<RowViewHolder> {
        @NonNull
        @Override
        public RowViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            TextView tv = new TextView(parent.getContext());
            tv.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    rowHeightPx
            ));
            tv.setGravity(Gravity.CENTER);
            tv.setMaxLines(1);
            tv.setIncludeFontPadding(false);
            tv.setTypeface(Typeface.DEFAULT);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f);
            tv.setTextColor(secondaryTextColor);
            return new RowViewHolder(tv);
        }

        @Override
        public void onBindViewHolder(@NonNull RowViewHolder holder, int position) {
            holder.tv.animate().cancel();
            holder.tv.setScaleX(1f);
            holder.tv.setScaleY(1f);
            holder.tv.setTypeface(Typeface.DEFAULT);
            holder.tv.setTextColor(secondaryTextColor);
            if (items.isEmpty() || isSpacerPosition(position)) {
                holder.tv.setText("");
                holder.tv.setAlpha(0f);
                holder.tv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                holder.tv.setClickable(false);
                return;
            }
            holder.tv.setAlpha(1f);
            holder.tv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            holder.tv.setClickable(true);
            holder.tv.setText(items.get(toLogicalIndex(position)));
            recyclerView.post(updateTransformsRunnable);
        }

        @Override
        public void onViewAttachedToWindow(@NonNull RowViewHolder holder) {
            super.onViewAttachedToWindow(holder);
            super.onViewAttachedToWindow(holder);
            if (recyclerView.getHeight() > 0) {
                applyRowTransform(holder.tv);
            }
        }

        @Override
        public void onViewRecycled(@NonNull RowViewHolder holder) {
            holder.tv.animate().cancel();
            holder.tv.setScaleX(1f);
            holder.tv.setScaleY(1f);
            holder.tv.setAlpha(1f);
            holder.tv.setTypeface(Typeface.DEFAULT);
            holder.tv.setTextColor(secondaryTextColor);
            super.onViewRecycled(holder);
        }

        @Override
        public int getItemCount() {
            return totalAdapterCount;
        }
    }

    private final class RowViewHolder extends RecyclerView.ViewHolder {
        final TextView tv;

        RowViewHolder(@NonNull TextView itemView) {
            super(itemView);
            this.tv = itemView;
            itemView.setOnClickListener(v -> {
                int pos = getBindingAdapterPosition();
                if (pos == RecyclerView.NO_POSITION || items.isEmpty() || isSpacerPosition(pos)) return;
                int dy = Math.round(((v.getTop() + v.getBottom()) * 0.5f) - (recyclerView.getHeight() * 0.5f));
                if (Math.abs(dy) <= 2) {
                    finalizeSnapAtIdle();
                    return;
                }
                if (AnimUtils.areAnimationsEnabled(v.getContext())) {
                    recyclerView.smoothScrollBy(0, dy);
                } else {
                    recyclerView.scrollBy(0, dy);
                    finalizeSnapAtIdle();
                }
            });
        }
    }
}