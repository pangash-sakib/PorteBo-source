package com.sakib.portebo.ui.adapter;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import com.sakib.portebo.R;
import com.sakib.portebo.data.AppTierManager;
import com.sakib.portebo.model.AppItem;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.IconCache;
import com.sakib.portebo.util.NotificationMuteHelper;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AppPickerAdapter extends RecyclerView.Adapter<AppPickerAdapter.ViewHolder> {
    public interface OnAppSelectedListener {
        void onAppSelected(String packageName, String name);
    }

    private static final class PickerEntry {
        final String pkg;
        final String name;

        PickerEntry(String pkg, String name) {
            this.pkg = pkg;
            this.name = name;
        }
    }

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile List<PickerEntry> cachedEntries;

    private final Context context;
    private final List<PickerEntry> allLauncherApps = new ArrayList<>();
    private final List<PickerEntry> filteredApps = new ArrayList<>();
    private final OnAppSelectedListener listener;
    private String activeQuery = "";
    private boolean staggerActive = true;
    private int lastAnimatedPosition = -1;

    public AppPickerAdapter(Context context, OnAppSelectedListener listener) {
        this.context = context;
        this.listener = listener;
        List<PickerEntry> snapshot = cachedEntries;
        if (snapshot != null) {
            allLauncherApps.addAll(snapshot);
            filteredApps.addAll(snapshot);
        } else {
            loadEntriesAsync(context.getApplicationContext());
        }
    }

    private void loadEntriesAsync(Context appCtx) {
        WORKER.execute(() -> {
            PackageManager pm = appCtx.getPackageManager();
            Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
            mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> list = pm.queryIntentActivities(mainIntent, 0);
            List<PickerEntry> resolved = new ArrayList<>();
            if (list != null) {
                for (ResolveInfo ri : list) {
                    if (ri.activityInfo == null) continue;
                    String pkg = ri.activityInfo.packageName;
                    CharSequence label = ri.loadLabel(pm);
                    resolved.add(new PickerEntry(pkg, label != null ? label.toString() : pkg));
                }
            }
            cachedEntries = resolved;
            MAIN.post(() -> {
                allLauncherApps.clear();
                allLauncherApps.addAll(resolved);
                filter(activeQuery);
            });
        });
    }

    public void filter(String query) {
        activeQuery = query == null ? "" : query;
        String q = activeQuery.trim().toLowerCase(Locale.ROOT);
        filteredApps.clear();
        for (PickerEntry entry : allLauncherApps) {
            if (q.isEmpty()
                    || entry.name.toLowerCase(Locale.ROOT).contains(q)
                    || entry.pkg.toLowerCase(Locale.ROOT).contains(q)) {
                filteredApps.add(entry);
            }
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_picker_app, parent, false);
        ViewHolder holder = new ViewHolder(view);
        AnimUtils.attachPress(holder.itemView, holder.btnMute);
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        PickerEntry entry = filteredApps.get(position);
        String pkg = entry.pkg;
        String name = entry.name;
        holder.tvName.setText(name);
        holder.tvPackage.setText(pkg);
        IconCache.load(context, pkg, holder.ivIcon);

        AppItem item = AppTierManager.getApp(pkg);
        boolean alreadyAdded = item != null;
        holder.ivCheck.setVisibility(alreadyAdded ? View.VISIBLE : View.GONE);

        if (item != null && !item.isProtected()) {
            holder.btnMute.setVisibility(View.VISIBLE);
            applyMuteVisual(holder.btnMute, item.isMuted());
            holder.btnMute.setOnClickListener(v -> {
                boolean newState = !item.isMuted();
                item.setMuted(newState);
                AppTierManager.saveTiersDebounced(context);
                NotificationMuteHelper.setMuted(context, pkg, newState);
                applyMuteVisual(holder.btnMute, newState);
            });
        } else {
            holder.btnMute.setVisibility(View.GONE);
        }

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onAppSelected(pkg, name);
                notifyItemChanged(holder.getBindingAdapterPosition());
            }
        });

        if (staggerActive && position > lastAnimatedPosition && position < AnimUtils.LIST_STAGGER_LIMIT) {
            lastAnimatedPosition = position;
            AnimUtils.staggerListItem(holder.itemView, position);
            int limit = Math.min(AnimUtils.LIST_STAGGER_LIMIT, filteredApps.size());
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
        holder.btnMute.animate().cancel();
        holder.btnMute.setScaleX(1f);
        holder.btnMute.setScaleY(1f);
        super.onViewRecycled(holder);
    }

    private void applyMuteVisual(ImageView view, boolean muted) {
        if (muted) {
            view.setImageResource(R.drawable.ic_bell_off);
            view.setColorFilter(ContextCompat.getColor(context, R.color.tier_blacklist));
        } else {
            view.setImageResource(R.drawable.ic_notification_bell);
            view.setColorFilter(ContextCompat.getColor(context, R.color.text_muted));
        }
    }

    @Override
    public int getItemCount() {
        return filteredApps.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView ivIcon, ivCheck, btnMute;
        final TextView tvName, tvPackage;

        ViewHolder(View itemView) {
            super(itemView);
            ivIcon = itemView.findViewById(R.id.ivPickerAppIcon);
            tvName = itemView.findViewById(R.id.tvPickerAppName);
            tvPackage = itemView.findViewById(R.id.tvPickerAppPackage);
            ivCheck = itemView.findViewById(R.id.ivPickerAddedCheck);
            btnMute = itemView.findViewById(R.id.btnMuteApp);
        }
    }
}