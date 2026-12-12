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
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;
import com.sakib.portebo.R;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.model.ExamItem;
import com.sakib.portebo.security.ParentControlManager;
import com.sakib.portebo.ui.LanguageManager;
import com.sakib.portebo.ui.ThemePaletteManager;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.BengaliDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public class ExamAdapter extends RecyclerView.Adapter<ExamAdapter.ViewHolder> {
    public interface DeleteListener {
        void onDeleteStarted(ExamItem item, int originalPosition);
        void onRemoveRequested(ExamItem item, int currentPosition, int originalPosition);
        void onDeleteCompleted(ExamItem item, int originalPosition);
    }

    private static final String PAYLOAD_ACCESS = "ACCESS";
    private static final long DELETE_COLLAPSE_MS = 200L;

    private final Context context;
    private final List<ExamItem> examList;
    @Nullable
    private final Runnable onChanged;
    @Nullable
    private final Runnable onBeforeMutate;
    @Nullable
    private DeleteListener deleteListener;
    @Nullable
    private RecyclerView attachedRecyclerView;
    private final Set<String> deletingIds = new HashSet<>();
    private final Map<String, ValueAnimator> activeCollapses = new HashMap<>();
    private boolean staggerActive;
    private int lastAnimatedPosition = -1;
    private boolean lastCanEdit;

    public ExamAdapter(Context context, List<ExamItem> examList) {
        this(context, examList, null, null);
    }

    public ExamAdapter(Context context, List<ExamItem> examList, @Nullable Runnable onChanged) {
        this(context, examList, onChanged, null);
    }

    public ExamAdapter(
            Context context,
            List<ExamItem> examList,
            @Nullable Runnable onChanged,
            @Nullable Runnable onBeforeMutate
    ) {
        this.context = context;
        this.examList = examList;
        this.onChanged = onChanged;
        this.onBeforeMutate = onBeforeMutate;
        this.staggerActive = !examList.isEmpty();
        this.lastCanEdit = ParentControlManager.canEdit(context);
        setHasStableIds(true);
    }

    public static String itemKey(ExamItem item) {
        if (item.getId() != null && !item.getId().trim().isEmpty()) {
            return item.getId();
        }
        return "anon_" + System.identityHashCode(item);
    }

    public int findPositionByKey(String key) {
        for (int i = 0; i < examList.size(); i++) {
            if (key.equals(itemKey(examList.get(i)))) {
                return i;
            }
        }
        return RecyclerView.NO_POSITION;
    }

    public void setDeleteListener(@Nullable DeleteListener deleteListener) {
        this.deleteListener = deleteListener;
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

    public void endRunningAnimations() {
        if (attachedRecyclerView != null && attachedRecyclerView.getItemAnimator() != null) {
            attachedRecyclerView.getItemAnimator().endAnimations();
        }
    }

    public boolean hasPendingDeletes() {
        return !deletingIds.isEmpty();
    }

    public boolean isDeleting(RecyclerView.ViewHolder holder) {
        int pos = holder.getBindingAdapterPosition();
        if (pos == RecyclerView.NO_POSITION || pos >= examList.size()) return false;
        return deletingIds.contains(itemKey(examList.get(pos)));
    }

    public List<ExamItem> getActiveItemsSnapshot() {
        List<ExamItem> active = new ArrayList<>();
        for (ExamItem item : examList) {
            if (!deletingIds.contains(itemKey(item))) {
                active.add(item);
            }
        }
        return active;
    }

    public void onSwipedDelete(RecyclerView.ViewHolder holder) {
        if (holder instanceof ViewHolder) {
            startDeleteRow((ViewHolder) holder);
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
        for (int i = examList.size() - 1; i >= 0; i--) {
            if (deletingIds.contains(itemKey(examList.get(i)))) {
                examList.remove(i);
                notifyItemRemoved(i);
                removedAny = true;
            }
        }
        deletingIds.clear();
        return removedAny;
    }

    public void submitList(List<ExamItem> newItems) {
        final List<ExamItem> oldSnapshot = new ArrayList<>(examList);
        final List<ExamItem> nextSnapshot = newItems != null ? new ArrayList<>(newItems) : new ArrayList<>();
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
                return itemKey(oldSnapshot.get(oldItemPosition))
                        .equals(itemKey(nextSnapshot.get(newItemPosition)));
            }

            @Override
            public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
                ExamItem a = oldSnapshot.get(oldItemPosition);
                ExamItem b = nextSnapshot.get(newItemPosition);
                return Objects.equals(a.getSubject(), b.getSubject())
                        && Objects.equals(a.getStartDate(), b.getStartDate())
                        && Objects.equals(a.getStartTime(), b.getStartTime())
                        && Objects.equals(a.getEndDate(), b.getEndDate())
                        && Objects.equals(a.getEndTime(), b.getEndTime())
                        && a.isExamMode() == b.isExamMode()
                        && Objects.equals(a.getTimezoneId(), b.getTimezoneId());
            }
        });
        staggerActive = false;
        examList.clear();
        examList.addAll(nextSnapshot);
        diffResult.dispatchUpdatesTo(this);
    }

    @Override
    public long getItemId(int position) {
        String id = examList.get(position).getId();
        if (id == null) return position;
        try {
            long bits = UUID.fromString(id).getMostSignificantBits();
            return bits == RecyclerView.NO_ID ? 0L : bits;
        } catch (IllegalArgumentException ignored) {
            int hash = id.hashCode();
            return hash == RecyclerView.NO_ID ? 0L : hash;
        }
    }

    public void onItemAdded(int position) {
        staggerActive = false;
        notifyItemInserted(position);
    }

    public void refreshAccess() {
        boolean canEdit = ParentControlManager.canEdit(context);
        if (canEdit != lastCanEdit) {
            lastCanEdit = canEdit;
            if (!examList.isEmpty()) {
                notifyItemRangeChanged(0, examList.size(), PAYLOAD_ACCESS);
            }
        }
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_exam, parent, false);
        ViewHolder holder = new ViewHolder(view);
        if (view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            holder.originalBottomMargin = ((ViewGroup.MarginLayoutParams) view.getLayoutParams()).bottomMargin;
        }
        AnimUtils.attachPress(holder.btnDelete);
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (!payloads.isEmpty() && payloads.contains(PAYLOAD_ACCESS)) {
            ExamItem item = examList.get(position);
            boolean canEdit = ParentControlManager.canEdit(context) && !deletingIds.contains(itemKey(item));
            holder.btnDelete.setEnabled(canEdit);
            holder.btnDelete.setAlpha(canEdit ? 1f : 0.45f);
            return;
        }
        onBindViewHolder(holder, position);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        ExamItem item = examList.get(position);
        String key = itemKey(item);
        boolean isDeleting = deletingIds.contains(key);
        if (!isDeleting && holder.collapseAnimator == null) {
            resetRowLayout(holder);
        }

        String heading = item.isExamMode()
                ? item.getSubject() + "  ·  Exam Mode"
                : item.getSubject();
        holder.tvSubject.setText(heading);

        String subtitle = BengaliDateFormat.digits(context, item.getStartDate())
                + " " + BengaliDateFormat.formatTime(context, item.getStartTime())
                + " → " + BengaliDateFormat.digits(context, item.getEndDate())
                + " " + BengaliDateFormat.formatTime(context, item.getEndTime());

        if (item.isExamMode()) {
            long trustedNow = PrefsManager.syncClockAndGetTrustedNow(context);
            long diff = Math.max(0L, item.getEndMillis() - trustedNow);
            long days = diff / 86_400_000L;
            long hours = (diff % 86_400_000L) / 3_600_000L;
            String countdown = diff > 0L
                    ? LanguageManager.text(
                            context,
                            "\nCountdown: " + days + "d " + hours + "h left",
                            "\nকাউন্টডাউন: " + BengaliDateFormat.toBengaliDigits(String.valueOf(days))
                                    + " দিন " + BengaliDateFormat.toBengaliDigits(String.valueOf(hours)) + " ঘণ্টা বাকি")
                    : LanguageManager.text(context, "\nCompleted", "\nসময় শেষ");
            subtitle = subtitle + countdown;
        }

        holder.tvDate.setText(subtitle);
        holder.btnDelete.setColorFilter(ThemePaletteManager.resolvePrimaryColor(context));
        boolean canEdit = ParentControlManager.canEdit(context) && !isDeleting;
        holder.btnDelete.setEnabled(canEdit);
        holder.btnDelete.setAlpha(ParentControlManager.canEdit(context) ? 1f : 0.45f);
        holder.btnDelete.setOnClickListener(v -> {
            if (!ParentControlManager.requireEditAccess(context)) return;
            startDeleteRow(holder);
        });

        if (staggerActive && position > lastAnimatedPosition && position < AnimUtils.LIST_STAGGER_LIMIT) {
            lastAnimatedPosition = position;
            AnimUtils.staggerListItem(holder.itemView, position);
            int limit = Math.min(AnimUtils.LIST_STAGGER_LIMIT, examList.size());
            if (position >= limit - 1) {
                staggerActive = false;
            }
        } else if (!isDeleting && (holder.itemView.getAlpha() != 1f
                || holder.itemView.getTranslationX() != 0f
                || holder.itemView.getTranslationY() != 0f
                || holder.itemView.getRotation() != 0f)) {
            holder.itemView.animate().cancel();
            holder.itemView.setAlpha(1f);
            holder.itemView.setTranslationX(0f);
            holder.itemView.setTranslationY(0f);
            holder.itemView.setRotation(0f);
        }
    }

    private void startDeleteRow(ViewHolder holder) {
        int pos = holder.getBindingAdapterPosition();
        if (pos == RecyclerView.NO_POSITION || pos >= examList.size()) return;
        final ExamItem target = examList.get(pos);
        final String key = itemKey(target);
        if (deletingIds.contains(key)) return;

        deletingIds.add(key);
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
            deletingIds.remove(key);
            if (onBeforeMutate != null) {
                onBeforeMutate.run();
            }
            int currentPos = findPositionByKey(key);
            if (currentPos != RecyclerView.NO_POSITION) {
                if (deleteListener != null) {
                    deleteListener.onRemoveRequested(target, currentPos, pos);
                    deleteListener.onDeleteCompleted(target, pos);
                } else {
                    examList.remove(currentPos);
                    notifyItemRemoved(currentPos);
                    if (onChanged != null) onChanged.run();
                }
            }
            return;
        }

        final ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) rawLp;
        if (holder.originalBottomMargin == Integer.MIN_VALUE) {
            holder.originalBottomMargin = lp.bottomMargin;
        }
        final int startBottomMargin = lp.bottomMargin;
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
            lp.bottomMargin = Math.max(0, Math.round(startBottomMargin * (1f - t)));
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
                if (onBeforeMutate != null) {
                    onBeforeMutate.run();
                }
                int currentPos = findPositionByKey(key);
                if (currentPos != RecyclerView.NO_POSITION) {
                    examList.remove(currentPos);
                    notifyItemRemoved(currentPos);
                    if (deleteListener != null) {
                        deleteListener.onDeleteCompleted(target, pos);
                    } else if (onChanged != null) {
                        onChanged.run();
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
        ViewGroup.LayoutParams rawLp = holder.itemView.getLayoutParams();
        if (rawLp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) rawLp;
            boolean changed = false;
            if (lp.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                changed = true;
            }
            if (holder.originalBottomMargin >= 0 && lp.bottomMargin != holder.originalBottomMargin) {
                lp.bottomMargin = holder.originalBottomMargin;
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
        return examList.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvSubject, tvDate;
        final ImageButton btnDelete;
        int originalBottomMargin = Integer.MIN_VALUE;
        @Nullable
        ValueAnimator collapseAnimator;

        ViewHolder(View itemView) {
            super(itemView);
            tvSubject = itemView.findViewById(R.id.tvExamSubject);
            tvDate = itemView.findViewById(R.id.tvExamDate);
            btnDelete = itemView.findViewById(R.id.btnDeleteExam);
        }
    }
}