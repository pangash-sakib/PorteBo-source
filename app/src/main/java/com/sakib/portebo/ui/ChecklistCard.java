package com.sakib.portebo.ui;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Typeface;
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
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.sakib.portebo.R;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.BengaliDateFormat;
import com.sakib.portebo.util.SuccessTickView;
import java.util.ArrayList;
import java.util.List;

public class ChecklistCard extends MaterialCardView {
    public interface Callbacks {
        boolean isItemSeen(@NonNull String itemId);
        void markItemSeen(@NonNull String itemId);
        void onDismiss(@NonNull String cardId);
        void onComplete(@NonNull String cardId);
    }

    private static final long COLLAPSE_DURATION_MS = 260L;

    private static final class RowHolder {
        final ChecklistItem item;
        final View circleView;
        final SuccessTickView tickView;
        final TextView labelView;
        final ImageButton infoBtn;
        final TextView subtextView;
        final MaterialButton openBtn;
        boolean shownCompleted = false;

        RowHolder(
                @NonNull ChecklistItem item,
                @NonNull View circleView,
                @NonNull SuccessTickView tickView,
                @NonNull TextView labelView,
                @NonNull ImageButton infoBtn,
                @NonNull TextView subtextView,
                @NonNull MaterialButton openBtn
        ) {
            this.item = item;
            this.circleView = circleView;
            this.tickView = tickView;
            this.labelView = labelView;
            this.infoBtn = infoBtn;
            this.subtextView = subtextView;
            this.openBtn = openBtn;
        }
    }

    private TextView titleView;
    private TextView progressView;
    private ImageButton dismissBtn;
    private LinearLayout rowsContainer;
    private TextView allSetView;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<RowHolder> rowHolders = new ArrayList<>();
    @Nullable private String boundCardId;
    @Nullable private Callbacks callbacks;
    private boolean hasAllSetText = false;
    private boolean completeScheduled = false;
    @Nullable private Runnable pendingAfterCollapse;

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
        setCardBackgroundColor(ContextCompat.getColor(context, R.color.bg_card));
        setRadius(context.getResources().getDimension(R.dimen.radius_card));
        setCardElevation(0f);
        setStrokeColor(ContextCompat.getColor(context, R.color.border_card));
        setStrokeWidth(ThemePaletteManager.dpToPx(context, 1));

        LayoutInflater.from(context).inflate(R.layout.view_checklist_card, this, true);
        titleView = findViewById(R.id.tvChecklistTitle);
        progressView = findViewById(R.id.tvChecklistProgress);
        dismissBtn = findViewById(R.id.btnChecklistDismiss);
        rowsContainer = findViewById(R.id.layoutChecklistRows);
        allSetView = findViewById(R.id.tvChecklistAllSet);

        AnimUtils.attachPress(dismissBtn);
        dismissBtn.setOnClickListener(v -> {
            cancelPendingWork();
            if (callbacks != null && boundCardId != null) {
                callbacks.onDismiss(boundCardId);
            }
        });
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
        if (items.isEmpty()) {
            hide();
            return;
        }

        Context ctx = getContext();
        boolean structureChanged = !cardId.equals(boundCardId)
                || rowHolders.size() != items.size()
                || !sameItemIds(items);

        if (structureChanged) {
            cancelPendingWork();
        }

        this.boundCardId = cardId;
        this.callbacks = callbacks;
        this.hasAllSetText = allSetText != null && allSetText.length() > 0;

        setVisibility(View.VISIBLE);
        titleView.setText(title);
        dismissBtn.setContentDescription(dismissContentDescription);
        if (hasAllSetText) {
            allSetView.setText(allSetText);
        } else {
            allSetView.setVisibility(View.GONE);
        }

        if (structureChanged) {
            rowHolders.clear();
            rowsContainer.removeAllViews();
            LayoutInflater inflater = LayoutInflater.from(ctx);
            for (ChecklistItem item : items) {
                View row = inflater.inflate(R.layout.item_checklist_row, rowsContainer, false);
                View circleView = row.findViewById(R.id.circleChecklistRow);
                SuccessTickView tickView = row.findViewById(R.id.tickChecklistRow);
                TextView labelView = row.findViewById(R.id.tvChecklistRowLabel);
                ImageButton infoBtn = row.findViewById(R.id.btnChecklistRowInfo);
                TextView subtextView = row.findViewById(R.id.tvChecklistRowSubtext);
                MaterialButton openBtn = row.findViewById(R.id.btnChecklistRowOpen);

                RowHolder holder = new RowHolder(
                        item, circleView, tickView, labelView, infoBtn, subtextView, openBtn
                );
                applyRowTextAndControls(ctx, holder);
                rowsContainer.addView(row);
                rowHolders.add(holder);
            }
            if (isAttachedToWindow() && ThemePaletteManager.isEyeComfortEnabled(ctx)) {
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
                        existing.circleView,
                        existing.tickView,
                        existing.labelView,
                        existing.infoBtn,
                        existing.subtextView,
                        existing.openBtn
                );
                refreshed.shownCompleted = existing.shownCompleted;
                rowHolders.set(i, refreshed);
                applyRowTextAndControls(ctx, refreshed);
            }
        }

        evaluateRows(ctx, completeHoldMs, allowAnimations);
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
            if (hasAllSetText) {
                if (allSetView.getVisibility() != View.VISIBLE) {
                    allSetView.setVisibility(View.VISIBLE);
                    if (allowAnimations && AnimUtils.areAnimationsEnabled(ctx)) {
                        AnimUtils.fadeInSlideUp(allSetView, 0);
                    } else {
                        allSetView.setAlpha(1f);
                        allSetView.setTranslationY(0f);
                    }
                }
            } else {
                allSetView.setVisibility(View.GONE);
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
        } else {
            cancelPendingCompletion();
            allSetView.setVisibility(View.GONE);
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

    public void cancelPendingWork() {
        cancelPendingCompletion();
        pendingAfterCollapse = null;
        handler.removeCallbacks(afterCollapseRunner);
    }

    private void cancelPendingCompletion() {
        completeScheduled = false;
        handler.removeCallbacks(completeRunnable);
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