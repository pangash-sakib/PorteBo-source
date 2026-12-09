package com.sakib.portebo.ui.adapter;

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
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.model.ExamItem;
import com.sakib.portebo.security.ParentControlManager;
import com.sakib.portebo.ui.LanguageManager;
import com.sakib.portebo.ui.ThemePaletteManager;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.BengaliDateFormat;
import java.util.List;
import java.util.UUID;

public class ExamAdapter extends RecyclerView.Adapter<ExamAdapter.ViewHolder> {
    private static final String PAYLOAD_ACCESS = "ACCESS";

    private final Context context;
    private final List<ExamItem> examList;
    @Nullable
    private final Runnable onChanged;
    @Nullable
    private final Runnable onBeforeMutate;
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
        AnimUtils.attachPress(holder.btnDelete);
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (!payloads.isEmpty() && payloads.contains(PAYLOAD_ACCESS)) {
            boolean canEdit = ParentControlManager.canEdit(context);
            holder.btnDelete.setEnabled(canEdit);
            holder.btnDelete.setAlpha(canEdit ? 1f : 0.45f);
            return;
        }
        onBindViewHolder(holder, position);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        ExamItem item = examList.get(position);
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
        boolean canEdit = ParentControlManager.canEdit(context);
        holder.btnDelete.setEnabled(canEdit);
        holder.btnDelete.setAlpha(canEdit ? 1f : 0.45f);
        holder.btnDelete.setOnClickListener(v -> {
            if (!ParentControlManager.requireEditAccess(context)) return;
            int pos = holder.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION) return;
            v.setEnabled(false);
            if (onBeforeMutate != null) {
                onBeforeMutate.run();
            }
            examList.remove(pos);
            notifyItemRemoved(pos);
            if (onChanged != null) {
                onChanged.run();
            }
        });

        if (staggerActive && position > lastAnimatedPosition && position < AnimUtils.LIST_STAGGER_LIMIT) {
            lastAnimatedPosition = position;
            AnimUtils.staggerListItem(holder.itemView, position);
            int limit = Math.min(AnimUtils.LIST_STAGGER_LIMIT, examList.size());
            if (position >= limit - 1) {
                staggerActive = false;
            }
        } else if (holder.itemView.getAlpha() != 1f || holder.itemView.getTranslationY() != 0f) {
            holder.itemView.animate().cancel();
            holder.itemView.setAlpha(1f);
            holder.itemView.setTranslationY(0f);
        }
    }

    @Override
    public void onViewRecycled(@NonNull ViewHolder holder) {
        holder.itemView.animate().cancel();
        holder.itemView.setAlpha(1f);
        holder.itemView.setTranslationY(0f);
        super.onViewRecycled(holder);
    }

    @Override
    public int getItemCount() {
        return examList.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvSubject, tvDate;
        final ImageButton btnDelete;

        ViewHolder(View itemView) {
            super(itemView);
            tvSubject = itemView.findViewById(R.id.tvExamSubject);
            tvDate = itemView.findViewById(R.id.tvExamDate);
            btnDelete = itemView.findViewById(R.id.btnDeleteExam);
        }
    }
}