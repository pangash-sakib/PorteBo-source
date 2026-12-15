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
import androidx.recyclerview.widget.DiffUtil;
import com.sakib.portebo.util.BengaliDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public class DailyRoutineAdapter extends RecyclerView.Adapter<DailyRoutineAdapter.ViewHolder> {
    public interface DeleteListener {
        void onDeleteStarted(DailyRoutine item, int originalPosition);
        void onRemoveRequested(DailyRoutine item, int currentPosition, int originalPosition);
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
    private final Set<Long> deletingIds = new HashSet<>();
    private final Map<Long, ValueAnimator> activeCollapses = new HashMap<>();
    private final IdentityHashMap<DailyRoutine, Long> stableIds = new IdentityHashMap<>();
    private long nextStableId = 1L;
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

    private long stableIdFor(@Nullable DailyRoutine item) {
        if (item == null) return RecyclerView.NO_ID;
        Long existing = stableIds.get(item);
        if (existing != null) {
            return existing;
        }
        long assigned = nextStableId++;
        if (assigned == RecyclerView.NO_ID) {
            assigned = nextStableId++;
        }
        stableIds.put(item, assigned);
        return assigned;
    }

    private void pruneStableIds() {
        Iterator<DailyRoutine> it = stableIds.keySet().iterator();
        while (it.hasNext()) {
            DailyRoutine key = it.next();
            boolean present = false;
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i) == key) {
                    present = true;
                    break;
                }
            }
            if (!present) {
                it.remove();
            }
        }
    }

    private static boolean sameContent(DailyRoutine a, DailyRoutine b) {
        return a.isEnabled() == b.isEnabled()
                && Objects.equals(a.getStartTime(), b.getStartTime())
                && Objects.equals(a.getEndTime(), b.getEndTime())
                && Objects.equals(a.getTimezoneId(), b.getTimezoneId());
    }

    private void postOrRunNotify(@NonNull Runnable action) {
        RecyclerView rv = attachedRecyclerView;
        if (rv != null && rv.isComputingLayout()) {
            rv.post(() -> {
                if (attachedRecyclerView == rv) {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    public int findPositionByItem(@Nullable DailyRoutine target) {
        if (target == null) return RecyclerView.NO_POSITION;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i) == target) {
                return i;
            }
        }
        return RecyclerView.NO_POSITION;
    }

    public int findPositionByStableId(long stableId) {
        if (stableId == RecyclerView.NO_ID) return RecyclerView.NO_POSITION;
        for (int i = 0; i < items.size(); i++) {
            if (stableIdFor(items.get(i)) == stableId) {
                return i;
            }
        }
        return RecyclerView.NO_POSITION;
    }

    @Override
    public long getItemId(int position) {
        if (position < 0 || position >= items.size()) {
            return RecyclerView.NO_ID;
        }
        return stableIdFor(items.get(position));
    }

    public boolean hasPendingDeletes() {
        return !deletingIds.isEmpty() || !activeCollapses.isEmpty();
    }

    public boolean isDeleting(RecyclerView.ViewHolder holder) {
        int pos = holder.getBindingAdapterPosition();
        if (pos != RecyclerView.NO_POSITION && pos < items.size()) {
            if (deletingIds.contains(stableIdFor(items.get(pos)))) {
                return true;
            }
        }
        if (holder instanceof ViewHolder) {
            ViewHolder vh = (ViewHolder) holder;
            return vh.collapseAnimator != null
                    || (vh.boundStableId != RecyclerView.NO_ID && deletingIds.contains(vh.boundStableId));
        }
        return false;
    }

    public void endRunningAnimations() {
        if (attachedRecyclerView != null && attachedRecyclerView.getItemAnimator() != null) {
            attachedRecyclerView.getItemAnimator().endAnimations();
        }
    }

    public boolean flushPendingDeletes() {
        if (deletingIds.isEmpty() && activeCollapses.isEmpty()) {
            return false;
        }
        List<ValueAnimator> running = new ArrayList<>(activeCollapses.values());
        activeCollapses.clear();
        for (ValueAnimator anim : running) {
            anim.cancel();
        }
        boolean removedAny = false;
        for (int i = items.size() - 1; i >= 0; i--) {
            DailyRoutine item = items.get(i);
            long key = stableIdFor(item);
            if (deletingIds.contains(key)) {
                removeItemAt(i);
                removedAny = true;
            }
        }
        deletingIds.clear();
        pruneStableIds();
        return removedAny;
    }

    public void submitList(@Nullable List<DailyRoutine> newItems) {
        final List<DailyRoutine> nextSnapshot = newItems != null ? new ArrayList<>(newItems) : new ArrayList<>();
        if (items.size() == 1 && nextSnapshot.size() == 1) {
            DailyRoutine current = items.get(0);
            DailyRoutine next = nextSnapshot.get(0);
            if (sameContent(current, next)) {
                return;
            }
            replaceItemAt(0, next);
            return;
        }
        final List<DailyRoutine> oldSnapshot = new ArrayList<>(items);
        DiffUtil.DiffResult diffResult = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return oldSnapshot.size();
            }

            @Override
            public int getNewListSize() {
                return nextSnapshot.size();
            }

            @Override
            public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
                return oldSnapshot.get(oldItemPosition) == nextSnapshot.get(newItemPosition);
            }

            @Override
            public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
                return sameContent(oldSnapshot.get(oldItemPosition), nextSnapshot.get(newItemPosition));
            }
        });
        items.clear();
        items.addAll(nextSnapshot);
        for (int i = 0; i < items.size(); i++) {
            stableIdFor(items.get(i));
        }
        pruneStableIds();
        diffResult.dispatchUpdatesTo(this);
    }

    public void replaceItemAt(int position, DailyRoutine updated) {
        if (position < 0 || position >= items.size() || updated == null) return;
        DailyRoutine previous = items.get(position);
        long keptId = stableIdFor(previous);
        stableIds.remove(previous);
        stableIds.put(updated, keptId);
        items.set(position, updated);
        notifyItemChanged(position);
    }

    public void removeItemAt(int position) {
        if (position < 0 || position >= items.size()) return;
        DailyRoutine removed = items.remove(position);
        Long removedId = stableIds.remove(removed);
        if (removedId != null) {
            deletingIds.remove(removedId);
            ValueAnimator anim = activeCollapses.remove(removedId);
            if (anim != null) {
                anim.cancel();
            }
        }
        notifyItemRemoved(position);
    }

    public void onItemAdded(int position) {
        if (position >= 0 && position < items.size()) {
            stableIdFor(items.get(position));
        }
        notifyItemInserted(position);
    }

    public void onItemUpdated(int position) {
        notifyItemChanged(position);
    }

    public void refreshAccess() {
        boolean canEdit = ParentControlManager.canEdit(context);
        if (canEdit != lastCanEdit) {
            lastCanEdit = canEdit;
            postOrRunNotify(() -> {
                if (!items.isEmpty()) {
                    notifyItemRangeChanged(0, items.size(), PAYLOAD_ACCESS);
                }
            });
        }
    }

    public void refreshCopy() {
        String lang = LanguageManager.getLanguage(context);
        if (!lang.equals(lastLanguage)) {
            lastLanguage = lang;
            postOrRunNotify(() -> {
                if (!items.isEmpty()) {
                    notifyItemRangeChanged(0, items.size(), PAYLOAD_COPY);
                }
            });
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
            DailyRoutine item = items.get(position);
            boolean isDeleting = deletingIds.contains(stableIdFor(item));
            boolean canEdit = ParentControlManager.canEdit(context) && !isDeleting;
            holder.btnDelete.setEnabled(canEdit);
            holder.btnDelete.setAlpha(ParentControlManager.canEdit(context) ? 1f : 0.45f);
            return;
        }
        onBindViewHolder(holder, position);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        DailyRoutine item = items.get(position);
        long stableId = stableIdFor(item);
        holder.boundStableId = stableId;
        boolean isDeleting = deletingIds.contains(stableId);
        if (!isDeleting && holder.collapseAnimator == null) {
            resetRowLayout(holder);
        }

        holder.tvTitle.setText(R.string.daily_focus_title);
        String range = BengaliDateFormat.formatTime(context, item.getStartTime())
                + " → " + BengaliDateFormat.formatTime(context, item.getEndTime());
        holder.tvTime.setText(range);

        holder.btnDelete.setColorFilter(ThemePaletteManager.resolvePrimaryColor(context));
        boolean canEdit = ParentControlManager.canEdit(context) && !isDeleting;
        holder.btnDelete.setEnabled(canEdit);
        holder.btnDelete.setAlpha(ParentControlManager.canEdit(context) ? 1f : 0.45f);
        holder.btnDelete.setOnClickListener(v -> {
            if (!ParentControlManager.requireEditAccess(context)) return;
            startDeleteRow(holder);
        });
    }

    private void startDeleteRow(ViewHolder holder) {
        int pos = holder.getBindingAdapterPosition();
        if (pos == RecyclerView.NO_POSITION || pos >= items.size()) return;

        final DailyRoutine target = items.get(pos);
        final long key = stableIdFor(target);
        if (deletingIds.contains(key)) return;

        endRunningAnimations();
        pos = findPositionByStableId(key);
        if (pos == RecyclerView.NO_POSITION || pos >= items.size()) return;
        final int originalPos = pos;

        deletingIds.add(key);
        holder.boundStableId = key;
        holder.btnDelete.setEnabled(false);
        if (deleteListener != null) {
            deleteListener.onDeleteStarted(target, originalPos);
        }

        final View row = holder.itemView;
        final int initialHeight = row.getHeight();
        ViewGroup.LayoutParams rawLp = row.getLayoutParams();
        if (!AnimUtils.areAnimationsEnabled(context)
                || !row.isAttachedToWindow()
                || initialHeight <= 0
                || !(rawLp instanceof ViewGroup.MarginLayoutParams)) {
            deletingIds.remove(key);
            int currentPos = findPositionByStableId(key);
            if (currentPos != RecyclerView.NO_POSITION) {
                if (deleteListener != null) {
                    deleteListener.onRemoveRequested(target, currentPos, originalPos);
                    deleteListener.onDeleteCompleted(target, originalPos);
                } else {
                    removeItemAt(currentPos);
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
                activeCollapses.remove(key);
                if (holder.collapseAnimator == animation) {
                    holder.collapseAnimator = null;
                }
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                activeCollapses.remove(key);
                if (holder.collapseAnimator == animation) {
                    holder.collapseAnimator = null;
                }
                if (cancelled[0]) return;
                deletingIds.remove(key);
                int currentPos = findPositionByStableId(key);
                if (currentPos != RecyclerView.NO_POSITION) {
                    if (deleteListener != null) {
                        deleteListener.onRemoveRequested(target, currentPos, originalPos);
                        deleteListener.onDeleteCompleted(target, originalPos);
                    } else {
                        removeItemAt(currentPos);
                    }
                } else {
                    resetRowLayout(holder);
                }
            }
        });
        holder.collapseAnimator = animator;
        activeCollapses.put(key, animator);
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
            ValueAnimator anim = holder.collapseAnimator;
            holder.collapseAnimator = null;
            activeCollapses.values().remove(anim);
            anim.cancel();
        }
        if (holder.boundStableId != RecyclerView.NO_ID) {
            deletingIds.remove(holder.boundStableId);
            holder.boundStableId = RecyclerView.NO_ID;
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
        long boundStableId = RecyclerView.NO_ID;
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