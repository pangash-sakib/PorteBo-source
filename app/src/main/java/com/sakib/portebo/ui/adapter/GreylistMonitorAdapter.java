package com.sakib.portebo.ui.adapter;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.button.MaterialButton;
import com.sakib.portebo.R;
import com.sakib.portebo.model.AppItem;
import com.sakib.portebo.ui.ThemeColors;
import com.sakib.portebo.ui.ThemePaletteManager;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.BengaliDateFormat;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class GreylistMonitorAdapter extends RecyclerView.Adapter<GreylistMonitorAdapter.ViewHolder> {
    private static final String PAYLOAD_TICK = "TICK";
    private static final int PROGRESS_MAX = 1000;
    private static final long PROGRESS_ANIM_MS = 300L;

    private final Context context;
    private List<AppItem> greylistApps;
    private final PackageManager pm;
    private final Map<String, Long> stableIds = new HashMap<>();
    private long nextStableId = 1L;
    private boolean staggerActive = true;
    private int lastAnimatedPosition = -1;

    public GreylistMonitorAdapter(Context context, List<AppItem> greylistApps) {
        this.context = context;
        this.greylistApps = greylistApps;
        this.pm = context.getPackageManager();
        setHasStableIds(true);
    }

    @Override
    public long getItemId(int position) {
        String pkg = greylistApps.get(position).getPackageName();
        Long id = stableIds.get(pkg);
        if (id == null) {
            id = nextStableId++;
            stableIds.put(pkg, id);
        }
        return id;
    }

    public void updateData(List<AppItem> newApps) {
        if (samePackageOrder(this.greylistApps, newApps)) {
            boolean valuesChanged = !sameQuotaAndUsage(this.greylistApps, newApps);
            this.greylistApps = newApps;
            if (valuesChanged) {
                refreshCountdownOnly();
            }
            return;
        }
        this.greylistApps = newApps;
        notifyDataSetChanged();
    }

    private static boolean samePackageOrder(List<AppItem> a, List<AppItem> b) {
        if (a == b) return true;
        if (a == null || b == null || a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            if (!a.get(i).getPackageName().equals(b.get(i).getPackageName())) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameQuotaAndUsage(List<AppItem> a, List<AppItem> b) {
        for (int i = 0; i < a.size(); i++) {
            AppItem x = a.get(i);
            AppItem y = b.get(i);
            if (x.getQuotaSeconds() != y.getQuotaSeconds() || x.getUsedSeconds() != y.getUsedSeconds()) {
                return false;
            }
        }
        return true;
    }

    public void refreshCountdownOnly() {
        if (!greylistApps.isEmpty()) {
            notifyItemRangeChanged(0, greylistApps.size(), PAYLOAD_TICK);
        }
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_greylist_tracker, parent, false);
        ViewHolder holder = new ViewHolder(view);
        AnimUtils.attachPress(holder.btnLaunch);
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (!payloads.isEmpty() && payloads.contains(PAYLOAD_TICK)) {
            bindCountdown(holder, greylistApps.get(position), true);
            return;
        }
        onBindViewHolder(holder, position);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        AppItem item = greylistApps.get(position);
        boolean samePkg = item.getPackageName().equals(holder.boundPkg);
        holder.boundPkg = item.getPackageName();
        holder.tvName.setText(item.getName());
        bindCountdown(holder, item, samePkg);

        ThemePaletteManager.applyAccentBackground(holder.btnLaunch, 12);
        holder.btnLaunch.setText(R.string.btn_open_app);
        holder.btnLaunch.setOnClickListener(v -> {
            try {
                Intent launchIntent = pm.getLaunchIntentForPackage(item.getPackageName());
                if (launchIntent != null) {
                    context.startActivity(launchIntent);
                }
            } catch (Exception ignored) {
            }
        });

        if (staggerActive && position > lastAnimatedPosition && position < AnimUtils.LIST_STAGGER_LIMIT) {
            lastAnimatedPosition = position;
            AnimUtils.staggerListItem(holder.itemView, position);
            int limit = Math.min(AnimUtils.LIST_STAGGER_LIMIT, greylistApps.size());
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
        holder.itemView.setScaleX(1f);
        holder.itemView.setScaleY(1f);
        holder.btnLaunch.animate().cancel();
        holder.btnLaunch.setScaleX(1f);
        holder.btnLaunch.setScaleY(1f);
        holder.tvRemaining.animate().cancel();
        holder.tvRemaining.setAlpha(1f);
        holder.tvRemaining.setTranslationY(0f);
        AnimUtils.cancelProgressAnimation(holder.pbQuota);
        holder.boundPkg = null;
        super.onViewRecycled(holder);
    }

    private void bindCountdown(ViewHolder holder, AppItem item, boolean animateChange) {
        int quota = Math.max(1, item.getQuotaSeconds());
        int rem = Math.max(0, item.getQuotaSeconds() - item.getUsedSeconds());
        int progress = Math.max(0, Math.min(PROGRESS_MAX, Math.round((rem * (float) PROGRESS_MAX) / quota)));
        String formatted = BengaliDateFormat.digits(
                context,
                String.format(Locale.US, "%02d:%02d", rem / 60, rem % 60)
        );
        if (animateChange) {
            AnimUtils.setTextSmooth(holder.tvRemaining, formatted);
        } else {
            holder.tvRemaining.animate().cancel();
            holder.tvRemaining.setAlpha(1f);
            holder.tvRemaining.setTranslationY(0f);
            holder.tvRemaining.setText(formatted);
        }

        int colorRes = rem <= 15 ? R.color.tier_blacklist
                : (rem <= 60 ? R.color.tier_greylist : R.color.tier_whitelist);
        int statusColor = ContextCompat.getColor(context, colorRes);
        holder.tvRemaining.setTextColor(statusColor);
        holder.pbQuota.setMax(PROGRESS_MAX);
        holder.pbQuota.setProgressTintList(ColorStateList.valueOf(statusColor));
        holder.pbQuota.setProgressBackgroundTintList(
                ColorStateList.valueOf(ThemeColors.get(context, R.color.border_card))
        );
        AnimUtils.animateProgress(holder.pbQuota, progress, PROGRESS_ANIM_MS, animateChange);
    }

    @Override
    public int getItemCount() {
        return greylistApps.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        String boundPkg;
        final TextView tvName, tvRemaining;
        final ProgressBar pbQuota;
        final MaterialButton btnLaunch;

        ViewHolder(View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.tvTrackerAppName);
            tvRemaining = itemView.findViewById(R.id.tvTrackerRemaining);
            pbQuota = itemView.findViewById(R.id.pbTrackerQuota);
            btnLaunch = itemView.findViewById(R.id.btnLaunchGreylistApp);
        }
    }
}