package com.sakib.portebo.ui.adapter;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import com.sakib.portebo.R;
import com.sakib.portebo.model.AppItem;
import com.sakib.portebo.ui.LanguageManager;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.BengaliDateFormat;
import com.sakib.portebo.util.IconCache;
import java.util.List;
import java.util.Locale;

public class HomeAppAdapter extends RecyclerView.Adapter<HomeAppAdapter.ViewHolder> {
    private final Context context;
    private List<AppItem> apps;
    private final PackageManager pm;
    private boolean staggerActive = true;
    private int lastAnimatedPosition = -1;

    public HomeAppAdapter(Context context, List<AppItem> apps) {
        this.context = context;
        this.apps = apps;
        this.pm = context.getPackageManager();
    }

    public void updateData(List<AppItem> newApps) {
        if (sameItems(this.apps, newApps)) {
            return;
        }
        this.apps = newApps;
        notifyDataSetChanged();
    }

    private static boolean sameItems(List<AppItem> a, List<AppItem> b) {
        if (a == b) return true;
        if (a == null || b == null || a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            AppItem x = a.get(i);
            AppItem y = b.get(i);
            if (!x.getPackageName().equals(y.getPackageName())
                    || x.getTier() != y.getTier()
                    || x.getQuotaSeconds() != y.getQuotaSeconds()
                    || x.getUsedSeconds() != y.getUsedSeconds()) {
                return false;
            }
        }
        return true;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_home_app, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        AppItem item = apps.get(position);
        holder.tvName.setText(item.getName());
        IconCache.load(context, item.getPackageName(), holder.ivIcon);

        switch (item.getTier()) {
            case WHITELIST:
                holder.tvBadge.setText(LanguageManager.text(context, "Open", "খোলা"));
                holder.tvBadge.setTextColor(ContextCompat.getColor(context, R.color.tier_whitelist));
                break;
            case GREYLIST:
                int rem = Math.max(0, item.getQuotaSeconds() - item.getUsedSeconds());
                String raw = String.format(Locale.US, "%02d:%02d", rem / 60, rem % 60);
                holder.tvBadge.setText(BengaliDateFormat.digits(context, raw));
                holder.tvBadge.setTextColor(ContextCompat.getColor(context, R.color.tier_greylist));
                break;
            case BLACKLIST:
                holder.tvBadge.setText("Block");
                holder.tvBadge.setTextColor(ContextCompat.getColor(context, R.color.tier_blacklist));
                break;
        }

        holder.itemView.setOnClickListener(v ->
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
            int limit = Math.min(AnimUtils.LIST_STAGGER_LIMIT, apps.size());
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
        return apps.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView ivIcon;
        final TextView tvName;
        final TextView tvBadge;

        ViewHolder(View itemView) {
            super(itemView);
            ivIcon = itemView.findViewById(R.id.ivHomeAppIcon);
            tvName = itemView.findViewById(R.id.tvHomeAppName);
            tvBadge = itemView.findViewById(R.id.tvHomeAppTierBadge);
        }
    }
}