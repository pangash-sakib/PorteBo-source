package com.sakib.portebo.ui.adapter;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;
import com.sakib.portebo.R;
import com.sakib.portebo.model.DailyRoutine;
import com.sakib.portebo.security.ParentControlManager;
import com.sakib.portebo.ui.LanguageManager;
import com.sakib.portebo.ui.ThemePaletteManager;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.BengaliDateFormat;
import java.util.List;

public class DailyRoutineAdapter extends RecyclerView.Adapter<DailyRoutineAdapter.ViewHolder> {
    public interface DeleteListener {
        void onDeleteStarted(DailyRoutine item, int originalPosition);
        void onDeleteCompleted(DailyRoutine item, int originalPosition);
    }

    private static final String PAYLOAD_ACCESS = "ACCESS";
    private static final String PAYLOAD_COPY = "COPY";
    private static final long DELETE_COLLAPSE_MS = 200L;

    private final Context context;
    private final List<DailyRoutine> items;
    @Nullable
    private final DeleteListener deleteListener;
    @Nullable
    private RecyclerView attachedRecyclerView;
    private boolean deletingActive = false;
    @Nullable
    private ValueAnimator activeCollapse;
    private boolean lastCanEdit;
    private String lastLanguage;

    public DailyRoutineAdapter(
            Context context,
            List<DailyRoutine> items,
            @Nullable DeleteListener deleteListener
    ) {
        this.context = context;
        this.items = items;
        this.deleteListener = deleteListener;
        this.lastCanEdit = ParentControlManager.canEdit(context);
        this.lastLanguage = LanguageManager.getLanguage(context);
        setHasStableIds(true);
    }

    @Override
    public void onAttachedToRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onAttachedToRecyclerView(recyclerView);
        attachedRecyclerView = recyclerView;
    }

    @Override
    public void onDetachedFromRecyclerView(@NonNull RecyclerView recyclerView) {
        if (attachedRecyclerView == recyclerView) {
            attachedRecyclerView = null;
        }
        super.onDetachedFromRecyclerView(recyclerView);
    }

    @Override
    public long getItemId(int position) {
        return 1L;
    }

    public boolean hasPendingDeletes() {
        return deletingActive;
    }

    public boolean isDeleting(RecyclerView.ViewHolder holder) {
        return deletingActive;
    }

    public void endRunningAnimations() {
        if (attachedRecyclerView != null && attachedRecyclerView.getItemAnimator() != null) {
            attachedRecyclerView.getItemAnimator().endAnimations();
        }
    }

    public boolean flushPendingDeletes() {
        if (!deletingActive && activeCollapse == null) {
            return false;
        }
        if (activeCollapse != null) {
            activeCollapse.cancel();
            activeCollapse = null;
        }
        boolean removedAny = !items.isEmpty();
        if (removedAny) {
            items.clear();
            notifyItemRemoved(0);
        }
        deletingActive = false;
        return removedAny;
    }

    public void onItemAdded(int position) {
        notifyItemInserted(position);
    }

    public void onItemUpdated(int position) {
        notifyItemChanged(position);
    }

    public void refreshAccess() {
        boolean canEdit = ParentControlManager.canEdit(context);
        if (canEdit != lastCanEdit) {
            lastCanEdit = canEdit;
            if (!items.isEmpty()) {
                notifyItemRangeChanged(0, items.size(), PAYLOAD_ACCESS);
            }
        }
    }

    public void refreshCopy() {
        String lang = LanguageManager.getLanguage(context);
        if (!lang.equals(lastLanguage)) {
            lastLanguage = lang;
            if (!items.isEmpty()) {
                notifyItemRangeChanged(0, items.size(), PAYLOAD_COPY);
            }
        }
    }

    public void onSwipedDelete(RecyclerView.ViewHolder holder) {
        if (holder instanceof ViewHolder) {
            startDeleteRow((ViewHolder) holder);
        }
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_daily_routine, parent, false);
        ViewHolder holder = new ViewHolder(view);
        if (view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            holder.originalTopMargin = ((ViewGroup.MarginLayoutParams) view.getLayoutParams()).topMargin;
        }
        AnimUtils.attachPress(holder.btnDelete);
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (!payloads.isEmpty() && !payloads.contains(PAYLOAD_COPY) && payloads.contains(PAYLOAD_ACCESS)) {
            boolean canEdit = ParentControlManager.canEdit(context) && !deletingActive;
            holder.btnDelete.setEnabled(canEdit);
            holder.btnDelete.setAlpha(ParentControlManager.canEdit(context) ? 1f : 0.45f);
            return;
        }
        onBindViewHolder(holder, position);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        DailyRoutine item = items.get(position);
        if (!deletingActive && holder.collapseAnimator == null) {
            resetRowLayout(holder);
        }

        holder.tvTitle.setText(LanguageManager.text(context, "Daily routine", "ডেইলি Routine"));
        String range = BengaliDateFormat.formatTime(context, item.getStartTime())
                + " → " + BengaliDateFormat.formatTime(context, item.getEndTime());
        holder.tvTime.setText(range);

        holder.btnDelete.setColorFilter(ThemePaletteManager.resolvePrimaryColor(context));
        boolean canEdit = ParentControlManager.canEdit(context) && !deletingActive;
        holder.btnDelete.setEnabled(canEdit);
        holder.btnDelete.setAlpha(ParentControlManager.canEdit(context) ? 1f : 0.45f);
        holder.btnDelete.setOnClickListener(v -> {
            if (!ParentControlManager.requireEditAccess(context)) return;
            startDeleteRow(holder);
        });
    }

    private void startDeleteRow(ViewHolder holder) {
        int pos = holder.getBindingAdapterPosition();
        if (pos == RecyclerView.NO_POSITION || pos >= items.size() || deletingActive) return;

        final DailyRoutine target = items.get(pos);
        deletingActive = true;
        holder.btnDelete.setEnabled(false);
        if (deleteListener != null) {
            deleteListener.onDeleteStarted(target, pos);
        }

        final View row = holder.itemView;
        final int initialHeight = row.getHeight();
        ViewGroup.LayoutParams rawLp = row.getLayoutParams();
        if (!AnimUtils.areAnimationsEnabled(context)
                || !row.isAttachedToWindow()
                || initialHeight <= 0
                || !(rawLp instanceof ViewGroup.MarginLayoutParams)) {
            deletingActive = false;
            if (!items.isEmpty()) {
                items.remove(0);
                notifyItemRemoved(0);
                if (deleteListener != null) {
                    deleteListener.onDeleteCompleted(target, pos);
                }
            }
            return;
        }

        final ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) rawLp;
        if (holder.originalTopMargin == Integer.MIN_VALUE) {
            holder.originalTopMargin = lp.topMargin;
        }
        final int startTopMargin = lp.topMargin;
        lp.height = initialHeight;
        row.setLayoutParams(lp);

        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(DELETE_COLLAPSE_MS);
        animator.setInterpolator(AnimUtils.FAST_OUT_SLOW_IN);
        animator.addUpdateListener(anim -> {
            float t = (float) anim.getAnimatedValue();
            float fadeT = Math.min(1f, t * 1.35f);
            row.setAlpha(Math.max(0f, 1f - AnimUtils.ACCELERATE.getInterpolation(fadeT)));
            lp.height = Math.max(0, Math.round(initialHeight * (1f - t)));
            lp.topMargin = Math.max(0, Math.round(startTopMargin * (1f - t)));
            row.setLayoutParams(lp);
        });
        final boolean[] cancelled = {false};
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled[0] = true;
                if (activeCollapse == animation) activeCollapse = null;
                if (holder.collapseAnimator == animation) holder.collapseAnimator = null;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (activeCollapse == animation) activeCollapse = null;
                if (holder.collapseAnimator == animation) holder.collapseAnimator = null;
                if (cancelled[0]) return;
                deletingActive = false;
                if (!items.isEmpty()) {
                    items.remove(0);
                    notifyItemRemoved(0);
                    if (deleteListener != null) {
                        deleteListener.onDeleteCompleted(target, pos);
                    }
                } else {
                    resetRowLayout(holder);
                }
            }
        });
        holder.collapseAnimator = animator;
        activeCollapse = animator;
        animator.start();
    }

    private void resetRowLayout(ViewHolder holder) {
        holder.itemView.animate().cancel();
        holder.itemView.setAlpha(1f);
        holder.itemView.setTranslationX(0f);
        holder.itemView.setTranslationY(0f);
        holder.itemView.setRotation(0f);
        holder.itemView.setScaleX(1f);
        holder.itemView.setScaleY(1f);
        holder.itemView.setElevation(holder.originalElevation);
        ViewGroup.LayoutParams rawLp = holder.itemView.getLayoutParams();
        if (rawLp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) rawLp;
            boolean changed = false;
            if (lp.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                changed = true;
            }
            if (holder.originalTopMargin >= 0 && lp.topMargin != holder.originalTopMargin) {
                lp.topMargin = holder.originalTopMargin;
                changed = true;
            }
            if (changed) {
                holder.itemView.setLayoutParams(lp);
            }
        }
    }

    @Override
    public void onViewRecycled(@NonNull ViewHolder holder) {
        if (holder.collapseAnimator != null) {
            holder.collapseAnimator.cancel();
            holder.collapseAnimator = null;
        }
        resetRowLayout(holder);
        super.onViewRecycled(holder);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvTitle, tvTime;
        final ImageButton btnDelete;
        final float originalElevation;
        int originalTopMargin = Integer.MIN_VALUE;
        @Nullable
        ValueAnimator collapseAnimator;

        ViewHolder(View itemView) {
            super(itemView);
            tvTitle = itemView.findViewById(R.id.tvDailyItemTitle);
            tvTime = itemView.findViewById(R.id.tvDailyItemTime);
            btnDelete = itemView.findViewById(R.id.btnDeleteDailyRoutine);
            originalElevation = itemView.getElevation();
        }
    }
}