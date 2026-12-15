package com.sakib.portebo.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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

import java.util.ArrayList;
import java.util.List;

public class WheelPickerView extends FrameLayout {
    public interface OnValueSelectedListener {
        void onValueSelected(int index, String label);
    }

    private static final int VISIBLE_ROW_COUNT = 5;
    private static final int ROW_HEIGHT_DP = 44;
    private static final float NEIGHBOR_SCALE = 0.85f;
    private static final float OUTER_SCALE = 0.74f;
    private static final float NEIGHBOR_ALPHA = 0.50f;
    private static final float OUTER_ALPHA = 0.22f;
    private static final float FLING_VELOCITY_DAMPING = 0.85f;
    private static final int TARGET_VIRTUAL_ROWS = 10000;

    private static final int PAPER_PILL_INDICATOR = 0xFF35322F;
    private static final int PAPER_BORDER_CARD = 0xFF3A3835;
    private static final int PAPER_TEXT_PRIMARY = 0xFFF5F3F0;
    private static final int PAPER_TEXT_SECONDARY = 0xFFCCC7C1;

    private final List<String> items = new ArrayList<>();
    private boolean wrap = false;
    private int rowHeightPx;
    private int selectedIndex = 0;
    private int middleBase = 0;
    private int totalAdapterCount = 0;
    private boolean suppressCallbacks = false;

    private int primaryTextColor;
    private int secondaryTextColor;

    private View selectionBand;
    private WheelRecyclerView recyclerView;
    private LinearLayoutManager layoutManager;
    private WheelSnapHelper snapHelper;
    private WheelAdapter adapter;
    @Nullable
    private OnValueSelectedListener listener;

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
        setClipChildren(true);
        setClipToPadding(true);

        selectionBand = new View(context);
        LayoutParams bandLp = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                rowHeightPx,
                Gravity.CENTER_VERTICAL
        );
        int sideMargin = ThemePaletteManager.dpToPx(context, 4);
        bandLp.setMargins(sideMargin, 0, sideMargin, 0);
        addView(selectionBand, bandLp);

        recyclerView = new WheelRecyclerView(context);
        recyclerView.setOverScrollMode(OVER_SCROLL_NEVER);
        recyclerView.setClipToPadding(false);
        recyclerView.setHasFixedSize(true);
        recyclerView.setItemAnimator(null);
        recyclerView.setNestedScrollingEnabled(false);
        recyclerView.setVerticalFadingEdgeEnabled(true);
        recyclerView.setFadingEdgeLength(Math.round(rowHeightPx * 1.45f));
        recyclerView.setPadding(0, rowHeightPx * 2, 0, rowHeightPx * 2);

        layoutManager = new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false);
        recyclerView.setLayoutManager(layoutManager);

        adapter = new WheelAdapter();
        recyclerView.setAdapter(adapter);

        snapHelper = new WheelSnapHelper();
        snapHelper.attachToRecyclerView(recyclerView);

        recyclerView.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
            @Override
            public boolean onInterceptTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN && rv.getParent() != null) {
                    rv.getParent().requestDisallowInterceptTouchEvent(true);
                }
                return false;
            }
        });

        recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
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

        int bandBase = darkPaper
                ? PAPER_PILL_INDICATOR
                : ContextCompat.getColor(context, R.color.bg_card_elevated);
        int borderBase = darkPaper
                ? PAPER_BORDER_CARD
                : ContextCompat.getColor(context, R.color.border_card);
        int accent = ThemePaletteManager.resolvePrimaryColor(context);

        int bandFill = ColorUtils.blendARGB(bandBase, accent, dark ? 0.14f : 0.09f);
        int bandStroke = ColorUtils.blendARGB(borderBase, accent, 0.28f);

        GradientDrawable bandBg = new GradientDrawable();
        bandBg.setShape(GradientDrawable.RECTANGLE);
        bandBg.setCornerRadius(ThemePaletteManager.dpToPx(context, 12));
        bandBg.setColor(bandFill);
        bandBg.setStroke(ThemePaletteManager.dpToPx(context, 1), bandStroke);
        selectionBand.setBackground(bandBg);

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
            totalAdapterCount = items.size();
            middleBase = 0;
            selectedIndex = Math.max(0, Math.min(items.size() - 1, selectedIndex));
        }
        adapter.notifyDataSetChanged();
        if (!items.isEmpty()) {
            suppressCallbacks = true;
            layoutManager.scrollToPositionWithOffset(middleBase + selectedIndex, 0);
            suppressCallbacks = false;
            updateRowTransforms();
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
        layoutManager.scrollToPositionWithOffset(targetAdapterPos, 0);
        suppressCallbacks = false;
        updateRowTransforms();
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
            return logicalIndex;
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

    private int findCenterAdapterPosition() {
        int childCount = recyclerView.getChildCount();
        if (childCount == 0) return RecyclerView.NO_POSITION;
        float centerY = recyclerView.getHeight() * 0.5f;
        View closest = null;
        float minDist = Float.MAX_VALUE;
        for (int i = 0; i < childCount; i++) {
            View child = recyclerView.getChildAt(i);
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
        if (pos == RecyclerView.NO_POSITION) return;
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
            if (pos != RecyclerView.NO_POSITION) {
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
                    layoutManager.scrollToPositionWithOffset(middleBase + logical, 0);
                    suppressCallbacks = false;
                }
            }
        }
        updateRowTransforms();
    }

    private void updateRowTransforms() {
        int h = recyclerView.getHeight();
        if (h <= 0 || rowHeightPx <= 0) return;
        float centerY = h * 0.5f;
        int count = recyclerView.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = recyclerView.getChildAt(i);
            float childCenterY = (child.getTop() + child.getBottom()) * 0.5f;
            float distRows = Math.min(2.0f, Math.abs(childCenterY - centerY) / (float) rowHeightPx);

            float scale;
            float alpha;
            if (distRows <= 1.0f) {
                scale = 1.0f - (1.0f - NEIGHBOR_SCALE) * distRows;
                alpha = 1.0f - (1.0f - NEIGHBOR_ALPHA) * distRows;
            } else {
                float outerFraction = distRows - 1.0f;
                scale = NEIGHBOR_SCALE - (NEIGHBOR_SCALE - OUTER_SCALE) * outerFraction;
                alpha = NEIGHBOR_ALPHA - (NEIGHBOR_ALPHA - OUTER_ALPHA) * outerFraction;
            }

            child.setScaleX(scale);
            child.setScaleY(scale);
            child.setAlpha(alpha);

            if (child instanceof TextView) {
                float colorFraction = Math.min(1.0f, distRows * 2.0f);
                ((TextView) child).setTextColor(
                        ColorUtils.blendARGB(primaryTextColor, secondaryTextColor, colorFraction)
                );
            }
        }
    }

    private int toLogicalIndex(int adapterPosition) {
        if (items.isEmpty()) return 0;
        int n = items.size();
        int mod = adapterPosition % n;
        return mod < 0 ? mod + n : mod;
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
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f);
            tv.setTextColor(secondaryTextColor);
            return new RowViewHolder(tv);
        }

        @Override
        public void onBindViewHolder(@NonNull RowViewHolder holder, int position) {
            if (items.isEmpty()) return;
            holder.tv.setText(items.get(toLogicalIndex(position)));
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
                if (pos == RecyclerView.NO_POSITION || items.isEmpty()) return;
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