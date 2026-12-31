package com.sakib.portebo.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ArgbEvaluator;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.transition.ChangeBounds;
import android.transition.Fade;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.sakib.portebo.R;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.BengaliDateFormat;
import com.sakib.portebo.util.SuccessTickView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class ChecklistCard extends MaterialCardView {
    public interface Callbacks {
        boolean isItemSeen(@NonNull String itemId);
        void markItemSeen(@NonNull String itemId);
        void onDismiss(@NonNull String cardId);
        void onComplete(@NonNull String cardId);
    }

    private static final long COLLAPSE_DURATION_MS = 260L;
    private static final long STEP_CIRCLE_FILL_MS = 220L;
    private static final long STEP_TICK_DRAW_ONLY_MS = 250L;
    private static final long STEP_SEGMENT_FILL_MS = 300L;
    private static final long STEP_WAKE_MS = 200L;
    private static final long STEP_PULSE_DURATION_MS = 900L;
    private static final long MAX_MULTI_SEQUENCE_MS = 2000L;
    private static final long DISMISS_PAUSE_MS = 300L;
    private static final long DISMISS_SLIDE_MS = 260L;
    private static final long DISMISS_COLLAPSE_MS = 200L;
    private static final long DISMISS_SLIDE_STAGGER_MS = 80L;
    private static final int STEP_CIRCLE_SIZE_DP = 28;
    private static final int DEFAULT_CIRCLE_SIZE_DP = 18;

    private static final class RowHolder {
        final ChecklistItem item;
        final View rowView;
        final View indicatorFrame;
        final View circleView;
        final SuccessTickView tickView;
        final TextView labelView;
        final ImageButton infoBtn;
        final TextView subtextView;
        final MaterialButton openBtn;
        boolean shownCompleted = false;

        RowHolder(
                @NonNull ChecklistItem item,
                @NonNull View rowView,
                @NonNull View indicatorFrame,
                @NonNull View circleView,
                @NonNull SuccessTickView tickView,
                @NonNull TextView labelView,
                @NonNull ImageButton infoBtn,
                @NonNull TextView subtextView,
                @NonNull MaterialButton openBtn
        ) {
            this.item = item;
            this.rowView = rowView;
            this.indicatorFrame = indicatorFrame;
            this.circleView = circleView;
            this.tickView = tickView;
            this.labelView = labelView;
            this.infoBtn = infoBtn;
            this.subtextView = subtextView;
            this.openBtn = openBtn;
        }
    }

    private static final class StepPlan {
        final int index;
        final int segmentIndex;
        final int wakeIndex;

        StepPlan(int index, int segmentIndex, int wakeIndex) {
            this.index = index;
            this.segmentIndex = segmentIndex;
            this.wakeIndex = wakeIndex;
        }
    }

    private static final class StepperRailView extends View {
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private LinearLayout rowsContainer;
        private List<RowHolder> holders;
        private float[] segmentProgress = new float[0];
        private boolean enabled = false;

        StepperRailView(@NonNull Context context) {
            super(context);
            float strokePx = 3f * context.getResources().getDisplayMetrics().density;
            trackPaint.setStyle(Paint.Style.STROKE);
            trackPaint.setStrokeCap(Paint.Cap.ROUND);
            trackPaint.setStrokeWidth(strokePx);
            fillPaint.setStyle(Paint.Style.STROKE);
            fillPaint.setStrokeCap(Paint.Cap.ROUND);
            fillPaint.setStrokeWidth(strokePx);
        }

        void bind(@NonNull LinearLayout rowsContainer, @NonNull List<RowHolder> holders) {
            this.rowsContainer = rowsContainer;
            this.holders = holders;
        }

        void configure(boolean enabled, int trackColor, int fillColor, @NonNull float[] segmentProgress) {
            this.enabled = enabled;
            trackPaint.setColor(trackColor);
            fillPaint.setColor(fillColor);
            this.segmentProgress = segmentProgress;
            setVisibility(enabled ? View.VISIBLE : View.GONE);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (!enabled || rowsContainer == null || holders == null || holders.size() < 2) {
                return;
            }
            int count = holders.size();
            float[] centersY = new float[count];
            float cx = 0f;
            boolean hasCenterX = false;
            int rowsTop = rowsContainer.getTop();
            int rowsLeft = rowsContainer.getLeft();
            for (int i = 0; i < count; i++) {
                RowHolder h = holders.get(i);
                View row = h.rowView;
                View indicator = h.indicatorFrame;
                if (indicator.getHeight() <= 0) {
                    return;
                }
                if (!hasCenterX) {
                    cx = rowsLeft + row.getLeft() + indicator.getLeft() + indicator.getWidth() * 0.5f;
                    hasCenterX = true;
                }
                centersY[i] = rowsTop + row.getTop() + indicator.getTop() + indicator.getHeight() * 0.5f;
            }
            if (!hasCenterX) return;

            canvas.drawLine(cx, centersY[0], cx, centersY[count - 1], trackPaint);
            int segCount = Math.min(count - 1, segmentProgress.length);
            for (int i = 0; i < segCount; i++) {
                float p = segmentProgress[i];
                if (p <= 0f) continue;
                float top = centersY[i];
                float bottom = centersY[i + 1];
                if (bottom <= top) continue;
                float endY = top + (bottom - top) * Math.min(1f, p);
                canvas.save();
                canvas.clipRect(0f, top, getWidth(), bottom);
                canvas.drawLine(cx, top, cx, endY, fillPaint);
                canvas.restore();
            }
        }
    }

    private TextView titleView;
    private TextView progressView;
    private ImageButton dismissBtn;
    private FrameLayout bodyContainer;
    private StepperRailView railView;
    private LinearLayout rowsContainer;
    private View allSetContainer;
    private SuccessTickView allSetTickView;
    private TextView allSetView;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<RowHolder> rowHolders = new ArrayList<>();
    private final ArgbEvaluator argbEvaluator = new ArgbEvaluator();
    private float[] segmentProgress = new float[0];
    @Nullable private String boundCardId;
    @Nullable private Callbacks callbacks;
    private boolean initialized = false;
    private boolean stepperMode = false;
    private boolean dismissMode = false;
    private boolean hasAllSetText = false;
    private boolean completeScheduled = false;
    private boolean sequenceRunning = false;
    private int currentStepIndex = -1;
    private int sequenceToken = 0;
    private int dismissToken = 0;
    @Nullable private Animator pulseAnimator;
    @Nullable private Animator runningSequenceAnimator;
    @Nullable private Runnable pendingStepRunnable;
    @Nullable private Runnable pendingAfterCollapse;
    private final Set<String> dismissingIds = new HashSet<>();
    private final List<Animator> dismissAnimators = new ArrayList<>();
    private final List<Runnable> dismissRunnables = new ArrayList<>();

    private final Runnable completeRunnable = () -> {
        completeScheduled = false;
        if (callbacks != null && boundCardId != null) {
            callbacks.onComplete(boundCardId);
        }
    };

    private final Runnable afterCollapseRunner = () -> {
        Runnable next = pendingAfterCollapse;
        pendingAfterCollapse = null;
        if (next != null) {
            next.run();
        }
    };

    public ChecklistCard(@NonNull Context context) {
        super(context);
        init(context);
    }

    public ChecklistCard(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public ChecklistCard(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(@NonNull Context context) {
        setCardBackgroundColor(ThemeColors.get(context, R.color.bg_card));
        setRadius(context.getResources().getDimension(R.dimen.radius_card));
        setCardElevation(0f);
        setStrokeColor(ThemeColors.get(context, R.color.border_card));
        setStrokeWidth(ThemePaletteManager.dpToPx(context, 1));

        LayoutInflater.from(context).inflate(R.layout.view_checklist_card, this, true);
        titleView = findViewById(R.id.tvChecklistTitle);
        progressView = findViewById(R.id.tvChecklistProgress);
        dismissBtn = findViewById(R.id.btnChecklistDismiss);
        bodyContainer = findViewById(R.id.layoutChecklistBody);
        rowsContainer = findViewById(R.id.layoutChecklistRows);
        allSetContainer = findViewById(R.id.layoutChecklistAllSet);
        allSetTickView = findViewById(R.id.tickChecklistAllSet);
        allSetView = findViewById(R.id.tvChecklistAllSet);

        railView = new StepperRailView(context);
        railView.bind(rowsContainer, rowHolders);
        bodyContainer.addView(railView, 0, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        rowsContainer.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (railView != null) {
                railView.invalidate();
            }
        });

        AnimUtils.attachPress(dismissBtn);
        dismissBtn.setOnClickListener(v -> {
            cancelPendingWork();
            if (callbacks != null && boundCardId != null) {
                callbacks.onDismiss(boundCardId);
            }
        });
        initialized = true;
    }

    @Nullable
    public String getBoundCardId() {
        return boundCardId;
    }

    public boolean isDismissingItem(@NonNull String itemId) {
        return dismissingIds.contains(itemId);
    }

    public void bind(
            @NonNull String cardId,
            @NonNull CharSequence title,
            @Nullable CharSequence dismissContentDescription,
            @Nullable CharSequence allSetText,
            long completeHoldMs,
            @NonNull List<ChecklistItem> items,
            @NonNull Callbacks callbacks,
            boolean allowAnimations
    ) {
        bind(cardId, title, dismissContentDescription, allSetText, completeHoldMs, items, callbacks, allowAnimations, false, false);
    }

    public void bind(
            @NonNull String cardId,
            @NonNull CharSequence title,
            @Nullable CharSequence dismissContentDescription,
            @Nullable CharSequence allSetText,
            long completeHoldMs,
            @NonNull List<ChecklistItem> items,
            @NonNull Callbacks callbacks,
            boolean allowAnimations,
            boolean stepperMode
    ) {
        bind(cardId, title, dismissContentDescription, allSetText, completeHoldMs, items, callbacks, allowAnimations, stepperMode, false);
    }

    public void bind(
            @NonNull String cardId,
            @NonNull CharSequence title,
            @Nullable CharSequence dismissContentDescription,
            @Nullable CharSequence allSetText,
            long completeHoldMs,
            @NonNull List<ChecklistItem> items,
            @NonNull Callbacks callbacks,
            boolean allowAnimations,
            boolean stepperMode,
            boolean dismissMode
    ) {
        if (items.isEmpty()) {
            hide();
            return;
        }

        Context ctx = getContext();
        boolean structureChanged = !cardId.equals(boundCardId)
                || this.stepperMode != stepperMode
                || this.dismissMode != dismissMode
                || rowHolders.size() != items.size()
                || !sameItemIds(items);

        if (structureChanged) {
            cancelPendingWork();
            segmentProgress = new float[Math.max(0, items.size() - 1)];
            currentStepIndex = -1;
        }

        this.boundCardId = cardId;
        this.callbacks = callbacks;
        this.stepperMode = stepperMode;
        this.dismissMode = dismissMode;
        this.hasAllSetText = allSetText != null && allSetText.length() > 0;

        boolean allowOverflow = !dismissMode;
        bodyContainer.setClipChildren(!allowOverflow);
        bodyContainer.setClipToPadding(!allowOverflow);
        rowsContainer.setClipChildren(!allowOverflow);
        rowsContainer.setClipToPadding(!allowOverflow);

        setVisibility(View.VISIBLE);
        titleView.setText(title);
        dismissBtn.setContentDescription(dismissContentDescription);
        if (hasAllSetText) {
            allSetView.setText(allSetText);
        } else {
            allSetContainer.setVisibility(View.GONE);
            allSetTickView.reset();
            allSetTickView.setVisibility(View.GONE);
        }

        if (structureChanged) {
            rowHolders.clear();
            rowsContainer.removeAllViews();
            LayoutInflater inflater = LayoutInflater.from(ctx);
            for (ChecklistItem item : items) {
                View row = inflater.inflate(R.layout.item_checklist_row, rowsContainer, false);
                View indicatorFrame = row.findViewById(R.id.flChecklistStepIndicator);
                View circleView = row.findViewById(R.id.circleChecklistRow);
                SuccessTickView tickView = row.findViewById(R.id.tickChecklistRow);
                TextView labelView = row.findViewById(R.id.tvChecklistRowLabel);
                ImageButton infoBtn = row.findViewById(R.id.btnChecklistRowInfo);
                TextView subtextView = row.findViewById(R.id.tvChecklistRowSubtext);
                MaterialButton openBtn = row.findViewById(R.id.btnChecklistRowOpen);

                RowHolder holder = new RowHolder(
                        item, row, indicatorFrame, circleView, tickView, labelView, infoBtn, subtextView, openBtn
                );
                configureRowIndicatorSize(ctx, holder, stepperMode || dismissMode);
                applyRowTextAndControls(ctx, holder);
                rowsContainer.addView(row);
                rowHolders.add(holder);
            }
            if (isAttachedToWindow() && (ThemePaletteManager.isEyeComfortEnabled(ctx)
                    || ThemePaletteManager.isPaletteActive(ctx))) {
                Activity activity = unwrapActivity(ctx);
                if (activity != null && !activity.isFinishing() && !activity.isDestroyed()) {
                    ThemePaletteManager.applyEyeComfortOverlay(activity, false);
                }
            }
        } else {
            for (int i = 0; i < items.size(); i++) {
                RowHolder existing = rowHolders.get(i);
                ChecklistItem updated = items.get(i);
                RowHolder refreshed = new RowHolder(
                        updated,
                        existing.rowView,
                        existing.indicatorFrame,
                        existing.circleView,
                        existing.tickView,
                        existing.labelView,
                        existing.infoBtn,
                        existing.subtextView,
                        existing.openBtn
                );
                refreshed.shownCompleted = existing.shownCompleted;
                rowHolders.set(i, refreshed);
                configureRowIndicatorSize(ctx, refreshed, stepperMode || dismissMode);
                applyRowTextAndControls(ctx, refreshed);
            }
        }

        if (stepperMode) {
            railView.configure(true, getTrackColor(ctx), getAccentColor(ctx), segmentProgress);
            evaluateStepperRows(ctx, completeHoldMs, allowAnimations);
        } else if (dismissMode) {
            railView.configure(false, 0, 0, segmentProgress);
            evaluateDismissRows(ctx, allowAnimations);
        } else {
            railView.configure(false, 0, 0, segmentProgress);
            evaluateRows(ctx, completeHoldMs, allowAnimations);
        }
    }

    private void configureRowIndicatorSize(@NonNull Context ctx, @NonNull RowHolder holder, boolean modernCircle) {
        int sizePx = ThemePaletteManager.dpToPx(ctx, modernCircle ? STEP_CIRCLE_SIZE_DP : DEFAULT_CIRCLE_SIZE_DP);
        ViewGroup.LayoutParams lp = holder.circleView.getLayoutParams();
        if (lp != null && (lp.width != sizePx || lp.height != sizePx)) {
            lp.width = sizePx;
            lp.height = sizePx;
            holder.circleView.setLayoutParams(lp);
        }
        if (modernCircle) {
            holder.tickView.setCircleVisible(false);
            holder.tickView.setColor(getOnAccentColor(ctx));
        } else {
            holder.tickView.setCircleVisible(true);
            holder.tickView.setColor(ContextCompat.getColor(ctx, R.color.tier_whitelist));
            holder.circleView.setBackgroundResource(R.drawable.bg_step_circle_empty);
            holder.circleView.setScaleX(1f);
            holder.circleView.setScaleY(1f);
            holder.circleView.setAlpha(1f);
        }
    }

    private void applyRowTextAndControls(@NonNull Context ctx, @NonNull RowHolder holder) {
        ChecklistItem item = holder.item;
        holder.labelView.setText(item.getText(ctx));
        CharSequence subtext = item.getSubtext(ctx);
        if (subtext != null && subtext.length() > 0) {
            holder.labelView.setTypeface(holder.labelView.getTypeface(), Typeface.BOLD);
            holder.subtextView.setText(subtext);
            holder.subtextView.setVisibility(View.VISIBLE);
        } else {
            holder.labelView.setTypeface(Typeface.create(holder.labelView.getTypeface(), Typeface.NORMAL));
            holder.subtextView.setVisibility(View.GONE);
        }

        if (item.hasInfoPopover()) {
            holder.infoBtn.setVisibility(View.VISIBLE);
            AnimUtils.attachPress(holder.infoBtn);
            holder.infoBtn.setOnClickListener(v ->
                    InfoPopover.show(holder.infoBtn, item.infoTitleRes, item.infoBodyRes)
            );
        } else {
            holder.infoBtn.setVisibility(View.GONE);
            holder.infoBtn.setOnClickListener(null);
        }

        holder.openBtn.setText(R.string.get_started_open);
        ThemePaletteManager.applyAccentOutline(holder.openBtn, 1, 10);
        AnimUtils.attachPress(holder.openBtn);
        holder.openBtn.setOnClickListener(v -> {
            if (item.onOpen != null) {
                item.onOpen.run();
            }
        });
    }

    private void evaluateRows(@NonNull Context ctx, long completeHoldMs, boolean allowAnimations) {
        int doneCount = 0;
        for (RowHolder holder : rowHolders) {
            boolean done = holder.item.isDone(ctx);
            if (done) {
                doneCount++;
                holder.circleView.setVisibility(View.GONE);
                holder.tickView.setVisibility(View.VISIBLE);
                boolean newlyDone = callbacks != null && !callbacks.isItemSeen(holder.item.id);
                if (newlyDone) {
                    callbacks.markItemSeen(holder.item.id);
                    holder.shownCompleted = true;
                    if (allowAnimations && AnimUtils.areAnimationsEnabled(ctx)) {
                        if (holder.tickView.isAttachedToWindow()) {
                            holder.tickView.play();
                        } else {
                            holder.tickView.post(holder.tickView::play);
                        }
                    } else {
                        holder.tickView.showCompleted();
                    }
                } else if (!holder.shownCompleted) {
                    holder.shownCompleted = true;
                    holder.tickView.showCompleted();
                }
                holder.labelView.setAlpha(0.65f);
                holder.subtextView.setAlpha(0.65f);
                holder.openBtn.setVisibility(View.GONE);
            } else {
                holder.shownCompleted = false;
                holder.circleView.setVisibility(View.VISIBLE);
                holder.tickView.reset();
                holder.tickView.setVisibility(View.GONE);
                holder.labelView.setAlpha(1f);
                holder.subtextView.setAlpha(1f);
                holder.openBtn.setVisibility(View.VISIBLE);
            }
        }

        String progressText = ctx.getString(
                R.string.get_started_progress,
                BengaliDateFormat.digits(ctx, String.valueOf(doneCount)),
                BengaliDateFormat.digits(ctx, String.valueOf(rowHolders.size()))
        );
        if (allowAnimations) {
            AnimUtils.setTextSmooth(progressView, progressText);
        } else {
            progressView.setText(progressText);
        }

        if (doneCount >= rowHolders.size()) {
            showAllSetAndScheduleComplete(ctx, completeHoldMs, allowAnimations, false);
        } else {
            cancelPendingCompletion();
            allSetContainer.setVisibility(View.GONE);
            allSetTickView.reset();
            allSetTickView.setVisibility(View.GONE);
        }
    }

    private void evaluateDismissRows(@NonNull Context ctx, boolean allowAnimations) {
        boolean animate = allowAnimations && AnimUtils.areAnimationsEnabled(ctx);
        int accentColor = getAccentColor(ctx);
        int mutedStroke = getMutedStrokeColor(ctx);
        int cardBg = getCardFillColor();

        List<RowHolder> newlyDoneToAnimate = new ArrayList<>();
        List<RowHolder> instantRemove = new ArrayList<>();

        for (RowHolder holder : rowHolders) {
            if (dismissingIds.contains(holder.item.id)) {
                continue;
            }
            boolean done = holder.item.isDone(ctx);
            boolean seen = callbacks != null && callbacks.isItemSeen(holder.item.id);
            if (done) {
                if (seen) {
                    instantRemove.add(holder);
                } else if (animate) {
                    if (callbacks != null) {
                        callbacks.markItemSeen(holder.item.id);
                    }
                    dismissingIds.add(holder.item.id);
                    newlyDoneToAnimate.add(holder);
                } else {
                    if (callbacks != null) {
                        callbacks.markItemSeen(holder.item.id);
                    }
                    instantRemove.add(holder);
                }
            } else {
                holder.shownCompleted = false;
                holder.rowView.setTranslationX(0f);
                holder.rowView.setAlpha(1f);
                applyCircleRing(ctx, holder.circleView, cardBg, mutedStroke, 1.5f);
                holder.circleView.setVisibility(View.VISIBLE);
                holder.circleView.setScaleX(1f);
                holder.circleView.setScaleY(1f);
                holder.circleView.setAlpha(1f);
                holder.tickView.reset();
                holder.tickView.setCircleVisible(false);
                holder.tickView.setColor(getOnAccentColor(ctx));
                holder.tickView.setVisibility(View.GONE);
                holder.labelView.setAlpha(1f);
                holder.subtextView.setAlpha(1f);
                holder.openBtn.setVisibility(View.VISIBLE);
            }
        }

        for (RowHolder holder : instantRemove) {
            rowsContainer.removeView(holder.rowView);
            rowHolders.remove(holder);
        }

        int total = rowHolders.size();
        if (total == 0 && dismissingIds.isEmpty()) {
            cancelPendingCompletion();
            if (callbacks != null && boundCardId != null) {
                callbacks.onComplete(boundCardId);
            }
            return;
        }

        int exitingCount = dismissingIds.size();
        updateProgressLabel(ctx, exitingCount, total, allowAnimations);

        if (!newlyDoneToAnimate.isEmpty()) {
            final int token = dismissToken;
            for (int i = 0; i < newlyDoneToAnimate.size(); i++) {
                RowHolder holder = newlyDoneToAnimate.get(i);
                long slideDelayMs = DISMISS_PAUSE_MS + (i * DISMISS_SLIDE_STAGGER_MS);
                startDismissRowAnimation(ctx, holder, accentColor, slideDelayMs, token);
            }
        }
    }

    private void startDismissRowAnimation(
            @NonNull Context ctx,
            @NonNull RowHolder holder,
            int accentColor,
            long slideDelayMs,
            int token
    ) {
        if (token != dismissToken || !dismissMode) return;

        holder.openBtn.setVisibility(View.GONE);
        holder.circleView.setBackground(createFilledOval(ctx, accentColor));
        holder.circleView.setVisibility(View.VISIBLE);
        holder.circleView.setScaleX(0.8f);
        holder.circleView.setScaleY(0.8f);
        holder.circleView.setAlpha(0f);
        holder.tickView.reset();
        holder.tickView.setCircleVisible(false);
        holder.tickView.setColor(getOnAccentColor(ctx));
        holder.tickView.setVisibility(View.GONE);
        holder.labelView.animate().alpha(0.65f).setDuration(STEP_CIRCLE_FILL_MS).setInterpolator(AnimUtils.DECELERATE).start();
        holder.subtextView.animate().alpha(0.65f).setDuration(STEP_CIRCLE_FILL_MS).setInterpolator(AnimUtils.DECELERATE).start();

        ObjectAnimator fillPop = ObjectAnimator.ofPropertyValuesHolder(
                holder.circleView,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 0.8f, 1f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.8f, 1f),
                PropertyValuesHolder.ofFloat(View.ALPHA, 0f, 1f)
        );
        fillPop.setDuration(STEP_CIRCLE_FILL_MS);
        fillPop.setInterpolator(AnimUtils.DECELERATE);
        fillPop.addListener(new AnimatorListenerAdapter() {
            private boolean canceled = false;

            @Override
            public void onAnimationCancel(Animator animation) {
                canceled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                dismissAnimators.remove(animation);
                if (canceled || token != dismissToken) return;
                holder.circleView.setScaleX(1f);
                holder.circleView.setScaleY(1f);
                holder.circleView.setAlpha(1f);
                holder.shownCompleted = true;

                holder.tickView.setVisibility(View.VISIBLE);
                if (holder.tickView.isAttachedToWindow()) {
                    holder.tickView.play();
                } else {
                    holder.tickView.post(holder.tickView::play);
                }

                Runnable slideRunner = new Runnable() {
                    @Override
                    public void run() {
                        dismissRunnables.remove(this);
                        if (token != dismissToken || !dismissMode) return;
                        playDismissRowSlideOut(ctx, holder, token);
                    }
                };
                dismissRunnables.add(slideRunner);
                handler.postDelayed(slideRunner, STEP_TICK_DRAW_ONLY_MS + slideDelayMs);
            }
        });
        dismissAnimators.add(fillPop);
        fillPop.start();
    }

    private void playDismissRowSlideOut(@NonNull Context ctx, @NonNull RowHolder holder, int token) {
        if (token != dismissToken || !dismissMode) return;

        float slideDistance = getWidth() > 0 ? getWidth() : ctx.getResources().getDisplayMetrics().widthPixels;
        ObjectAnimator slideAnim = ObjectAnimator.ofPropertyValuesHolder(
                holder.rowView,
                PropertyValuesHolder.ofFloat(View.TRANSLATION_X, holder.rowView.getTranslationX(), slideDistance),
                PropertyValuesHolder.ofFloat(View.ALPHA, holder.rowView.getAlpha(), 0f)
        );
        slideAnim.setDuration(DISMISS_SLIDE_MS);
        slideAnim.setInterpolator(AnimUtils.ACCELERATE);
        slideAnim.addListener(new AnimatorListenerAdapter() {
            private boolean canceled = false;

            @Override
            public void onAnimationCancel(Animator animation) {
                canceled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                dismissAnimators.remove(animation);
                if (canceled || token != dismissToken) return;
                playDismissRowCollapse(ctx, holder, token);
            }
        });
        dismissAnimators.add(slideAnim);
        slideAnim.start();
    }

    private void playDismissRowCollapse(@NonNull Context ctx, @NonNull RowHolder holder, int token) {
        if (token != dismissToken || !dismissMode) return;

        final View row = holder.rowView;
        final int startHeight = row.getHeight();
        final ViewGroup.LayoutParams lp = row.getLayoutParams();
        if (startHeight <= 0 || lp == null) {
            removeDismissedRow(ctx, holder, token);
            return;
        }
        final int startTopMargin = (lp instanceof ViewGroup.MarginLayoutParams)
                ? ((ViewGroup.MarginLayoutParams) lp).topMargin
                : 0;
        ValueAnimator shrink = ValueAnimator.ofFloat(1f, 0f);
        shrink.setDuration(DISMISS_COLLAPSE_MS);
        shrink.setInterpolator(AnimUtils.FAST_OUT_SLOW_IN);
        shrink.addUpdateListener(anim -> {
            if (token != dismissToken) return;
            float t = (float) anim.getAnimatedValue();
            lp.height = Math.max(0, Math.round(startHeight * t));
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ((ViewGroup.MarginLayoutParams) lp).topMargin = Math.max(0, Math.round(startTopMargin * t));
            }
            row.requestLayout();
        });
        shrink.addListener(new AnimatorListenerAdapter() {
            private boolean canceled = false;

            @Override
            public void onAnimationCancel(Animator animation) {
                canceled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                dismissAnimators.remove(animation);
                if (canceled || token != dismissToken) return;
                removeDismissedRow(ctx, holder, token);
            }
        });
        dismissAnimators.add(shrink);
        shrink.start();
    }

    private void removeDismissedRow(@NonNull Context ctx, @NonNull RowHolder holder, int token) {
        if (token != dismissToken) return;
        dismissingIds.remove(holder.item.id);
        rowsContainer.removeView(holder.rowView);
        rowHolders.remove(holder);

        if (rowHolders.isEmpty() && dismissingIds.isEmpty()) {
            cancelPendingCompletion();
            if (callbacks != null && boundCardId != null) {
                callbacks.onComplete(boundCardId);
            }
        } else {
            updateProgressLabel(ctx, dismissingIds.size(), rowHolders.size(), AnimUtils.areAnimationsEnabled(ctx));
        }
    }

    private void evaluateStepperRows(@NonNull Context ctx, long completeHoldMs, boolean allowAnimations) {
        int count = rowHolders.size();
        if (segmentProgress.length != Math.max(0, count - 1)) {
            segmentProgress = new float[Math.max(0, count - 1)];
        }
        railView.configure(true, getTrackColor(ctx), getAccentColor(ctx), segmentProgress);

        boolean animationsEnabled = AnimUtils.areAnimationsEnabled(ctx);
        boolean animate = allowAnimations && animationsEnabled;
        int accentColor = getAccentColor(ctx);
        int mutedStroke = getMutedStrokeColor(ctx);
        int cardBg = getCardFillColor();

        int doneCount = 0;
        int firstNotDone = -1;
        boolean[] doneFlags = new boolean[count];
        List<Integer> newlyDoneIndices = new ArrayList<>();

        for (int i = 0; i < count; i++) {
            RowHolder holder = rowHolders.get(i);
            boolean done = holder.item.isDone(ctx);
            doneFlags[i] = done;
            if (done) {
                doneCount++;
                boolean seen = callbacks != null && callbacks.isItemSeen(holder.item.id);
                if (!seen) {
                    if (callbacks != null) {
                        callbacks.markItemSeen(holder.item.id);
                    }
                    if (animate) {
                        newlyDoneIndices.add(i);
                    } else {
                        holder.shownCompleted = true;
                    }
                }
            } else {
                if (firstNotDone == -1) {
                    firstNotDone = i;
                }
                holder.shownCompleted = false;
                if (i < segmentProgress.length) {
                    segmentProgress[i] = 0f;
                }
            }
        }

        updateProgressLabel(ctx, doneCount, count, allowAnimations);

        if (!newlyDoneIndices.isEmpty() && animate) {
            cancelStepperSequence();
            stopPulse();

            for (int i = 0; i < count; i++) {
                RowHolder holder = rowHolders.get(i);
                if (newlyDoneIndices.contains(i)) {
                    holder.shownCompleted = false;
                    boolean wasCurrent = (i == currentStepIndex);
                    applyCircleRing(ctx, holder.circleView, cardBg, wasCurrent ? accentColor : mutedStroke, wasCurrent ? 2 : 1.5f);
                    holder.circleView.setVisibility(View.VISIBLE);
                    holder.circleView.setScaleX(1f);
                    holder.circleView.setScaleY(1f);
                    holder.circleView.setAlpha(1f);
                    holder.tickView.reset();
                    holder.tickView.setCircleVisible(false);
                    holder.tickView.setColor(getOnAccentColor(ctx));
                    holder.tickView.setVisibility(View.GONE);
                    holder.openBtn.setVisibility(View.GONE);
                    if (i < segmentProgress.length) {
                        segmentProgress[i] = 0f;
                    }
                } else if (doneFlags[i]) {
                    applyCompletedStepInstant(ctx, holder, accentColor);
                    if (i < segmentProgress.length) {
                        segmentProgress[i] = 1f;
                    }
                } else {
                    boolean isActive = (i == firstNotDone);
                    // Defer waking up firstNotDone when a newly completed step sits above it
                    boolean waitForWake = isActive && newlyDoneIndices.get(newlyDoneIndices.size() - 1) < i;
                    applyPendingOrCurrentInstant(ctx, holder, cardBg, accentColor, mutedStroke, isActive && !waitForWake);
                }
            }
            railView.invalidate();

            List<StepPlan> plans = new ArrayList<>();
            List<Integer> overflowInstant = new ArrayList<>();
            long elapsedMs = 0L;
            int lastPos = newlyDoneIndices.size() - 1;
            for (int pos = 0; pos <= lastPos; pos++) {
                int idx = newlyDoneIndices.get(pos);
                int segIdx = -1;
                if (idx < count - 1) {
                    segIdx = idx;
                } else if (idx == count - 1 && count >= 2 && firstNotDone == -1 && segmentProgress[count - 2] < 1f) {
                    segIdx = count - 2;
                }
                int wakeIdx = (pos == lastPos && firstNotDone >= 0 && firstNotDone > idx) ? firstNotDone : -1;
                long dur = STEP_CIRCLE_FILL_MS + STEP_TICK_DRAW_ONLY_MS
                        + (segIdx >= 0 ? STEP_SEGMENT_FILL_MS : 0L)
                        + (wakeIdx >= 0 ? STEP_WAKE_MS : 0L);
                if (pos > 0 && elapsedMs + dur > MAX_MULTI_SEQUENCE_MS) {
                    overflowInstant.add(idx);
                } else {
                    plans.add(new StepPlan(idx, segIdx, wakeIdx));
                    elapsedMs += dur;
                }
            }

            if (firstNotDone == -1) {
                cancelPendingCompletion();
            }
            sequenceRunning = true;
            currentStepIndex = firstNotDone;
            final int token = ++sequenceToken;
            playStepPlanAt(ctx, 0, plans, overflowInstant, doneFlags, firstNotDone, completeHoldMs, token);
            return;
        }

        if (sequenceRunning && firstNotDone == currentStepIndex) {
            return;
        }

        if (sequenceRunning) {
            cancelStepperSequence();
        }

        for (int i = 0; i < count; i++) {
            RowHolder holder = rowHolders.get(i);
            if (doneFlags[i]) {
                applyCompletedStepInstant(ctx, holder, accentColor);
                if (i < segmentProgress.length) {
                    segmentProgress[i] = 1f;
                }
            } else {
                applyPendingOrCurrentInstant(ctx, holder, cardBg, accentColor, mutedStroke, i == firstNotDone);
            }
        }
        if (firstNotDone == -1 && count >= 2 && segmentProgress.length >= count - 1) {
            for (int i = 0; i < count - 1; i++) {
                segmentProgress[i] = 1f;
            }
        }
        railView.invalidate();

        currentStepIndex = firstNotDone;
        if (firstNotDone >= 0) {
            cancelPendingCompletion();
            allSetContainer.setVisibility(View.GONE);
            allSetTickView.reset();
            allSetTickView.setVisibility(View.GONE);
            startPulseIfNeeded();
        } else {
            stopPulse();
            showAllSetAndScheduleComplete(ctx, completeHoldMs, allowAnimations, true);
        }
    }

    private void playStepPlanAt(
            @NonNull Context ctx,
            int pos,
            @NonNull List<StepPlan> plans,
            @NonNull List<Integer> overflowInstant,
            @NonNull boolean[] doneFlags,
            int firstNotDone,
            long completeHoldMs,
            int token
    ) {
        if (token != sequenceToken || !stepperMode) return;
        if (pos >= plans.size()) {
            sequenceRunning = false;
            runningSequenceAnimator = null;
            int accentColor = getAccentColor(ctx);
            for (int idx : overflowInstant) {
                if (idx >= 0 && idx < rowHolders.size()) {
                    applyCompletedStepInstant(ctx, rowHolders.get(idx), accentColor);
                    if (idx < segmentProgress.length) {
                        segmentProgress[idx] = 1f;
                    }
                }
            }
            if (firstNotDone == -1 && segmentProgress.length > 0) {
                for (int i = 0; i < segmentProgress.length; i++) {
                    segmentProgress[i] = 1f;
                }
            }
            railView.invalidate();

            if (firstNotDone >= 0) {
                startPulseIfNeeded();
            } else {
                stopPulse();
                showAllSetAndScheduleComplete(ctx, completeHoldMs, true, true);
            }
            return;
        }

        StepPlan plan = plans.get(pos);
        if (plan.index < 0 || plan.index >= rowHolders.size()) {
            playStepPlanAt(ctx, pos + 1, plans, overflowInstant, doneFlags, firstNotDone, completeHoldMs, token);
            return;
        }
        RowHolder holder = rowHolders.get(plan.index);
        int accentColor = getAccentColor(ctx);

        // Phase (a): circle fills with scale pop 0.8 -> 1.0, then tick draws (~470 ms total)
        holder.circleView.setBackground(createFilledOval(ctx, accentColor));
        holder.circleView.setVisibility(View.VISIBLE);
        holder.circleView.setScaleX(0.8f);
        holder.circleView.setScaleY(0.8f);
        holder.circleView.setAlpha(0f);
        holder.labelView.animate().alpha(0.65f).setDuration(STEP_CIRCLE_FILL_MS).setInterpolator(AnimUtils.DECELERATE).start();
        holder.subtextView.animate().alpha(0.65f).setDuration(STEP_CIRCLE_FILL_MS).setInterpolator(AnimUtils.DECELERATE).start();

        ObjectAnimator fillPop = ObjectAnimator.ofPropertyValuesHolder(
                holder.circleView,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 0.8f, 1f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.8f, 1f),
                PropertyValuesHolder.ofFloat(View.ALPHA, 0f, 1f)
        );
        fillPop.setDuration(STEP_CIRCLE_FILL_MS);
        fillPop.setInterpolator(AnimUtils.DECELERATE);
        fillPop.addListener(new AnimatorListenerAdapter() {
            private boolean canceled = false;

            @Override
            public void onAnimationCancel(Animator animation) {
                canceled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (runningSequenceAnimator == animation) {
                    runningSequenceAnimator = null;
                }
                if (canceled || token != sequenceToken) return;
                holder.circleView.setScaleX(1f);
                holder.circleView.setScaleY(1f);
                holder.circleView.setAlpha(1f);
                holder.shownCompleted = true;

                holder.tickView.setCircleVisible(false);
                holder.tickView.setColor(getOnAccentColor(ctx));
                holder.tickView.setVisibility(View.VISIBLE);
                if (holder.tickView.isAttachedToWindow()) {
                    holder.tickView.play();
                } else {
                    holder.tickView.post(holder.tickView::play);
                }

                pendingStepRunnable = () -> {
                    pendingStepRunnable = null;
                    if (token != sequenceToken) return;
                    playSegmentPhase(ctx, plan, pos, plans, overflowInstant, doneFlags, firstNotDone, completeHoldMs, token);
                };
                handler.postDelayed(pendingStepRunnable, STEP_TICK_DRAW_ONLY_MS);
            }
        });
        runningSequenceAnimator = fillPop;
        fillPop.start();
    }

    private void playSegmentPhase(
            @NonNull Context ctx,
            @NonNull StepPlan plan,
            int pos,
            @NonNull List<StepPlan> plans,
            @NonNull List<Integer> overflowInstant,
            @NonNull boolean[] doneFlags,
            int firstNotDone,
            long completeHoldMs,
            int token
    ) {
        if (token != sequenceToken || !stepperMode) return;
        // Phase (b): fill the line segment from top to bottom (300 ms, decelerate)
        if (plan.segmentIndex >= 0 && plan.segmentIndex < segmentProgress.length) {
            final int segIdx = plan.segmentIndex;
            float startVal = segmentProgress[segIdx];
            ValueAnimator lineAnim = ValueAnimator.ofFloat(startVal, 1f);
            lineAnim.setDuration(STEP_SEGMENT_FILL_MS);
            lineAnim.setInterpolator(AnimUtils.DECELERATE);
            lineAnim.addUpdateListener(anim -> {
                if (token != sequenceToken) return;
                segmentProgress[segIdx] = (float) anim.getAnimatedValue();
                railView.invalidate();
            });
            lineAnim.addListener(new AnimatorListenerAdapter() {
                private boolean canceled = false;

                @Override
                public void onAnimationCancel(Animator animation) {
                    canceled = true;
                }

                @Override
                public void onAnimationEnd(Animator animation) {
                    if (runningSequenceAnimator == animation) {
                        runningSequenceAnimator = null;
                    }
                    if (canceled || token != sequenceToken) return;
                    segmentProgress[segIdx] = 1f;
                    railView.invalidate();
                    playWakePhase(ctx, plan, pos, plans, overflowInstant, doneFlags, firstNotDone, completeHoldMs, token);
                }
            });
            runningSequenceAnimator = lineAnim;
            lineAnim.start();
        } else {
            playWakePhase(ctx, plan, pos, plans, overflowInstant, doneFlags, firstNotDone, completeHoldMs, token);
        }
    }

    private void playWakePhase(
            @NonNull Context ctx,
            @NonNull StepPlan plan,
            int pos,
            @NonNull List<StepPlan> plans,
            @NonNull List<Integer> overflowInstant,
            @NonNull boolean[] doneFlags,
            int firstNotDone,
            long completeHoldMs,
            int token
    ) {
        if (token != sequenceToken || !stepperMode) return;
        // Phase (c): wake up next step ring from muted to accent (200 ms)
        if (plan.wakeIndex >= 0 && plan.wakeIndex < rowHolders.size()) {
            RowHolder nextHolder = rowHolders.get(plan.wakeIndex);
            int cardBg = getCardFillColor();
            int mutedStroke = getMutedStrokeColor(ctx);
            int accentColor = getAccentColor(ctx);
            float startStroke = 1.5f * ctx.getResources().getDisplayMetrics().density;
            float endStroke = 2f * ctx.getResources().getDisplayMetrics().density;
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setColor(cardBg);
            ring.setStroke(Math.round(startStroke), mutedStroke);
            nextHolder.circleView.setBackground(ring);

            ValueAnimator wakeAnim = ValueAnimator.ofFloat(0f, 1f);
            wakeAnim.setDuration(STEP_WAKE_MS);
            wakeAnim.setInterpolator(AnimUtils.DECELERATE);
            wakeAnim.addUpdateListener(anim -> {
                if (token != sequenceToken) return;
                float t = (float) anim.getAnimatedValue();
                int strokeColor = (int) argbEvaluator.evaluate(t, mutedStroke, accentColor);
                float strokeW = startStroke + (endStroke - startStroke) * t;
                ring.setStroke(Math.max(1, Math.round(strokeW)), strokeColor);
                float scale = 1f + 0.08f * (float) Math.sin(t * Math.PI);
                nextHolder.circleView.setScaleX(scale);
                nextHolder.circleView.setScaleY(scale);
            });
            wakeAnim.addListener(new AnimatorListenerAdapter() {
                private boolean canceled = false;

                @Override
                public void onAnimationCancel(Animator animation) {
                    canceled = true;
                }

                @Override
                public void onAnimationEnd(Animator animation) {
                    if (runningSequenceAnimator == animation) {
                        runningSequenceAnimator = null;
                    }
                    if (canceled || token != sequenceToken) return;
                    applyCircleRing(ctx, nextHolder.circleView, cardBg, accentColor, 2f);
                    nextHolder.circleView.setScaleX(1f);
                    nextHolder.circleView.setScaleY(1f);
                    playStepPlanAt(ctx, pos + 1, plans, overflowInstant, doneFlags, firstNotDone, completeHoldMs, token);
                }
            });
            runningSequenceAnimator = wakeAnim;
            wakeAnim.start();
        } else {
            playStepPlanAt(ctx, pos + 1, plans, overflowInstant, doneFlags, firstNotDone, completeHoldMs, token);
        }
    }

    private void applyCompletedStepInstant(@NonNull Context ctx, @NonNull RowHolder holder, int accentColor) {
        holder.shownCompleted = true;
        holder.labelView.animate().cancel();
        holder.subtextView.animate().cancel();
        holder.circleView.animate().cancel();
        holder.circleView.setBackground(createFilledOval(ctx, accentColor));
        holder.circleView.setVisibility(View.VISIBLE);
        holder.circleView.setScaleX(1f);
        holder.circleView.setScaleY(1f);
        holder.circleView.setAlpha(1f);
        holder.tickView.setCircleVisible(false);
        holder.tickView.setColor(getOnAccentColor(ctx));
        holder.tickView.setVisibility(View.VISIBLE);
        holder.tickView.showCompleted();
        holder.labelView.setAlpha(0.65f);
        holder.subtextView.setAlpha(0.65f);
        holder.openBtn.setVisibility(View.GONE);
    }

    private void applyPendingOrCurrentInstant(
            @NonNull Context ctx,
            @NonNull RowHolder holder,
            int cardBg,
            int accentColor,
            int mutedStroke,
            boolean isCurrent
    ) {
        holder.circleView.animate().cancel();
        holder.labelView.animate().cancel();
        holder.subtextView.animate().cancel();
        applyCircleRing(ctx, holder.circleView, cardBg, isCurrent ? accentColor : mutedStroke, isCurrent ? 2f : 1.5f);
        holder.circleView.setVisibility(View.VISIBLE);
        if (!isCurrent || pulseAnimator == null) {
            holder.circleView.setScaleX(1f);
            holder.circleView.setScaleY(1f);
        }
        holder.circleView.setAlpha(1f);
        holder.tickView.reset();
        holder.tickView.setVisibility(View.GONE);
        holder.labelView.setAlpha(1f);
        holder.subtextView.setAlpha(1f);
        holder.openBtn.setVisibility(View.VISIBLE);
    }

    private void applyCircleRing(@NonNull Context ctx, @NonNull View circleView, int fillColor, int strokeColor, float strokeDp) {
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(fillColor);
        int strokePx = Math.max(1, Math.round(strokeDp * ctx.getResources().getDisplayMetrics().density));
        ring.setStroke(strokePx, strokeColor);
        circleView.setBackground(ring);
    }

    private GradientDrawable createFilledOval(@NonNull Context ctx, int fillColor) {
        GradientDrawable fill = new GradientDrawable();
        fill.setShape(GradientDrawable.OVAL);
        fill.setColor(fillColor);
        if (ThemePaletteManager.isPaletteAccentLowContrast(ctx)) {
            fill.setStroke(ThemePaletteManager.dpToPx(ctx, 1), ThemePaletteManager.resolveAccentTextColor(ctx));
        }
        return fill;
    }

    private int getOnAccentColor(@NonNull Context ctx) {
        return ThemePaletteManager.isPaletteActive(ctx)
                ? ThemePaletteManager.resolveAccentOnFillColor(ctx)
                : Color.WHITE;
    }

    private int getAccentColor(@NonNull Context ctx) {
        return ThemePaletteManager.resolvePrimaryColor(ctx);
    }

    private int getTrackColor(@NonNull Context ctx) {
        return ColorUtils.setAlphaComponent(ThemeColors.get(ctx, R.color.text_secondary), 64);
    }

    private int getMutedStrokeColor(@NonNull Context ctx) {
        return ColorUtils.setAlphaComponent(ThemeColors.get(ctx, R.color.text_secondary), 90);
    }

    private int getCardFillColor() {
        return getCardBackgroundColor().getDefaultColor();
    }

    private void updateProgressLabel(@NonNull Context ctx, int doneCount, int totalCount, boolean allowAnimations) {
        String progressText = ctx.getString(
                R.string.get_started_progress,
                BengaliDateFormat.digits(ctx, String.valueOf(doneCount)),
                BengaliDateFormat.digits(ctx, String.valueOf(totalCount))
        );
        if (allowAnimations) {
            AnimUtils.setTextSmooth(progressView, progressText);
        } else {
            progressView.setText(progressText);
        }
    }

    private void showAllSetAndScheduleComplete(@NonNull Context ctx, long completeHoldMs, boolean allowAnimations, boolean showTick) {
        if (hasAllSetText) {
            if (allSetContainer.getVisibility() != View.VISIBLE) {
                allSetContainer.setVisibility(View.VISIBLE);
                if (showTick) {
                    allSetTickView.setVisibility(View.VISIBLE);
                    allSetTickView.setCircleVisible(true);
                    allSetTickView.setColor(getAccentColor(ctx));
                    if (allowAnimations && AnimUtils.areAnimationsEnabled(ctx)) {
                        if (allSetTickView.isAttachedToWindow()) {
                            allSetTickView.play();
                        } else {
                            allSetTickView.post(allSetTickView::play);
                        }
                    } else {
                        allSetTickView.showCompleted();
                    }
                } else {
                    allSetTickView.reset();
                    allSetTickView.setVisibility(View.GONE);
                }
                if (allowAnimations && AnimUtils.areAnimationsEnabled(ctx)) {
                    AnimUtils.fadeInSlideUp(allSetContainer, 0);
                } else {
                    allSetContainer.setAlpha(1f);
                    allSetContainer.setTranslationY(0f);
                }
            }
        } else {
            allSetContainer.setVisibility(View.GONE);
            allSetTickView.reset();
            allSetTickView.setVisibility(View.GONE);
        }

        if (!hasAllSetText && !AnimUtils.areAnimationsEnabled(ctx)) {
            cancelPendingCompletion();
            if (callbacks != null && boundCardId != null) {
                callbacks.onComplete(boundCardId);
            }
        } else if (!completeScheduled) {
            completeScheduled = true;
            handler.removeCallbacks(completeRunnable);
            handler.postDelayed(completeRunnable, Math.max(0L, completeHoldMs));
        }
    }

    private void startPulseIfNeeded() {
        stopPulse();
        Context ctx = getContext();
        if (!stepperMode || sequenceRunning || ctx == null || !AnimUtils.areAnimationsEnabled(ctx)) {
            return;
        }
        if (currentStepIndex < 0 || currentStepIndex >= rowHolders.size()) {
            return;
        }
        if (!isAttachedToWindow() || getVisibility() != View.VISIBLE || getWindowVisibility() != View.VISIBLE) {
            return;
        }
        View target = rowHolders.get(currentStepIndex).circleView;
        ObjectAnimator pulse = ObjectAnimator.ofPropertyValuesHolder(
                target,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.08f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.08f)
        );
        pulse.setDuration(STEP_PULSE_DURATION_MS);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        pulse.setRepeatMode(ValueAnimator.REVERSE);
        pulse.setInterpolator(AnimUtils.FAST_OUT_SLOW_IN);
        pulseAnimator = pulse;
        pulse.start();
    }

    private void stopPulse() {
        if (pulseAnimator != null) {
            pulseAnimator.cancel();
            pulseAnimator = null;
        }
        for (RowHolder holder : rowHolders) {
            if (!sequenceRunning) {
                holder.circleView.setScaleX(1f);
                holder.circleView.setScaleY(1f);
            }
        }
    }

    private void cancelStepperSequence() {
        sequenceToken++;
        sequenceRunning = false;
        if (pendingStepRunnable != null) {
            handler.removeCallbacks(pendingStepRunnable);
            pendingStepRunnable = null;
        }
        if (runningSequenceAnimator != null) {
            runningSequenceAnimator.cancel();
            runningSequenceAnimator = null;
        }
        for (RowHolder holder : rowHolders) {
            holder.circleView.animate().cancel();
            holder.labelView.animate().cancel();
            holder.subtextView.animate().cancel();
        }
    }

    public void hide() {
        cancelPendingWork();
        setVisibility(View.GONE);
    }

    public void collapse(@Nullable Runnable afterCollapse) {
        cancelPendingWork();
        if (getVisibility() == View.GONE) {
            if (afterCollapse != null) {
                afterCollapse.run();
            }
            return;
        }
        Context ctx = getContext();
        ViewParent parent = getParent();
        boolean animate = ctx != null
                && AnimUtils.areAnimationsEnabled(ctx)
                && parent instanceof ViewGroup
                && ((ViewGroup) parent).isLaidOut();
        if (animate) {
            ViewGroup container = (ViewGroup) parent;
            TransitionManager.endTransitions(container);
            TransitionSet transition = new TransitionSet()
                    .setOrdering(TransitionSet.ORDERING_TOGETHER)
                    .addTransition(new Fade(Fade.OUT))
                    .addTransition(new ChangeBounds())
                    .setDuration(COLLAPSE_DURATION_MS)
                    .setInterpolator(AnimUtils.FAST_OUT_SLOW_IN);
            TransitionManager.beginDelayedTransition(container, transition);
        }
        setVisibility(View.GONE);
        if (afterCollapse != null) {
            if (animate) {
                pendingAfterCollapse = afterCollapse;
                handler.postDelayed(afterCollapseRunner, COLLAPSE_DURATION_MS + 20L);
            } else {
                afterCollapse.run();
            }
        }
    }

    private void cancelDismissAnimations() {
        dismissToken++;
        for (Runnable r : new ArrayList<>(dismissRunnables)) {
            handler.removeCallbacks(r);
        }
        dismissRunnables.clear();
        for (Animator a : new ArrayList<>(dismissAnimators)) {
            a.cancel();
        }
        dismissAnimators.clear();
        for (RowHolder holder : rowHolders) {
            holder.rowView.animate().cancel();
            holder.circleView.animate().cancel();
            holder.labelView.animate().cancel();
            holder.subtextView.animate().cancel();
        }
        dismissingIds.clear();
    }

    public void cancelPendingWork() {
        cancelStepperSequence();
        cancelDismissAnimations();
        stopPulse();
        cancelPendingCompletion();
        pendingAfterCollapse = null;
        handler.removeCallbacks(afterCollapseRunner);
    }

    private void cancelPendingCompletion() {
        completeScheduled = false;
        handler.removeCallbacks(completeRunnable);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (initialized && stepperMode && currentStepIndex >= 0 && !sequenceRunning) {
            startPulseIfNeeded();
        }
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (!initialized) return;
        if (visibility == View.VISIBLE && getWindowVisibility() == View.VISIBLE) {
            if (stepperMode && currentStepIndex >= 0 && !sequenceRunning) {
                startPulseIfNeeded();
            }
        } else {
            stopPulse();
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (!initialized) return;
        if (visibility == View.VISIBLE && getVisibility() == View.VISIBLE) {
            if (stepperMode && currentStepIndex >= 0 && !sequenceRunning) {
                startPulseIfNeeded();
            }
        } else {
            stopPulse();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelPendingWork();
        super.onDetachedFromWindow();
    }

    private boolean sameItemIds(@NonNull List<ChecklistItem> items) {
        if (rowHolders.size() != items.size()) return false;
        for (int i = 0; i < items.size(); i++) {
            if (!rowHolders.get(i).item.id.equals(items.get(i).id)) {
                return false;
            }
        }
        return true;
    }

    @Nullable
    private static Activity unwrapActivity(@Nullable Context context) {
        Context cur = context;
        while (cur instanceof ContextWrapper) {
            if (cur instanceof Activity) return (Activity) cur;
            cur = ((ContextWrapper) cur).getBaseContext();
        }
        return null;
    }
}