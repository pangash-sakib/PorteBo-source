package com.sakib.portebo.ui.adapter;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.button.MaterialButton;
import com.sakib.portebo.R;
import com.sakib.portebo.model.AppItem;
import com.sakib.portebo.ui.ThemePaletteManager;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.BengaliDateFormat;
import java.util.List;
import java.util.Locale;

public class GreylistMonitorAdapter extends RecyclerView.Adapter<GreylistMonitorAdapter.ViewHolder> {
    private static final String PAYLOAD_TICK = "TICK";

    private final Context context;
    private List<AppItem> greylistApps;
    private final PackageManager pm;
    private boolean staggerActive = true;
    private int lastAnimatedPosition = -1;

    public GreylistMonitorAdapter(Context context, List<AppItem> greylistApps) {
        this.context = context;
        this.greylistApps = greylistApps;
        this.pm = context.getPackageManager();
    }

    public void updateData(List<AppItem> newApps) {
        this.greylistApps = newApps;
        notifyDataSetChanged();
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
        return new ViewHolder(view);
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
        holder.tvName.setText(item.getName());
        bindCountdown(holder, item, false);

        ThemePaletteManager.applyAccentBackground(holder.btnLaunch, 12);
        holder.btnLaunch.setText("Open");
        holder.btnLaunch.setOnClickListener(v ->
                AnimUtils.pressFeedback(v, () -> {
                    try {
                        Intent launchIntent = pm.getLaunchIntentForPackage(item.getPackageName());
                        if (launchIntent != null) {
                            context.startActivity(launchIntent);
                        }
                    } catch (Exception ignored) {
                    }
                })
        );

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
        holder.tvRemaining.animate().cancel();
        holder.tvRemaining.setAlpha(1f);
        holder.tvRemaining.setTranslationY(0f);
        super.onViewRecycled(holder);
    }

    private void bindCountdown(ViewHolder holder, AppItem item, boolean animateChange) {
        int rem = Math.max(0, item.getQuotaSeconds() - item.getUsedSeconds());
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
        if (rem <= 15) {
            holder.tvRemaining.setTextColor(ContextCompat.getColor(context, R.color.tier_blacklist));
        } else if (rem <= 60) {
            holder.tvRemaining.setTextColor(ContextCompat.getColor(context, R.color.tier_greylist));
        } else {
            holder.tvRemaining.setTextColor(ContextCompat.getColor(context, R.color.tier_whitelist));
        }
    }

    @Override
    public int getItemCount() {
        return greylistApps.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvName, tvRemaining;
        final MaterialButton btnLaunch;

        ViewHolder(View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.tvTrackerAppName);
            tvRemaining = itemView.findViewById(R.id.tvTrackerRemaining);
            btnLaunch = itemView.findViewById(R.id.btnLaunchGreylistApp);
        }
    }
}