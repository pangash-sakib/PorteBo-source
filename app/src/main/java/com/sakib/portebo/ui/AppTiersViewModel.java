package com.sakib.portebo.ui;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModel;
import com.sakib.portebo.model.AppItem;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public class AppTiersViewModel extends ViewModel {

    public static final class PendingEdit {
        @Nullable public AppItem.Tier tier;
        @Nullable public Integer quotaSeconds;
        @Nullable public Boolean muted;

        public PendingEdit() {
        }

        public PendingEdit(@Nullable AppItem.Tier tier, @Nullable Integer quotaSeconds, @Nullable Boolean muted) {
            this.tier = tier;
            this.quotaSeconds = quotaSeconds;
            this.muted = muted;
        }

        public boolean isEmpty() {
            return tier == null && quotaSeconds == null && muted == null;
        }

        @NonNull
        public PendingEdit copy() {
            return new PendingEdit(tier, quotaSeconds, muted);
        }
    }

    private final Map<String, PendingEdit> staged = new LinkedHashMap<>();

    public boolean hasPending() {
        return !staged.isEmpty();
    }

    public int pendingCount() {
        return staged.size();
    }

    @Nullable
    public PendingEdit get(@NonNull String pkg) {
        PendingEdit entry = staged.get(pkg);
        return entry != null ? entry.copy() : null;
    }

    @NonNull
    public Map<String, PendingEdit> snapshot() {
        Map<String, PendingEdit> copy = new LinkedHashMap<>(staged.size());
        for (Map.Entry<String, PendingEdit> e : staged.entrySet()) {
            if (e.getValue() != null && !e.getValue().isEmpty()) {
                copy.put(e.getKey(), e.getValue().copy());
            }
        }
        return copy;
    }

    public void stageTier(@NonNull AppItem base, @NonNull AppItem.Tier nextTier) {
        if (base.isProtected()) {
            return;
        }
        String pkg = base.getPackageName();
        PendingEdit entry = staged.get(pkg);
        if (nextTier == base.getTier()) {
            if (entry != null) {
                entry.tier = null;
                if (entry.isEmpty()) {
                    staged.remove(pkg);
                }
            }
            return;
        }
        if (entry == null) {
            entry = new PendingEdit();
            staged.put(pkg, entry);
        }
        entry.tier = nextTier;
    }

    public void stageQuota(@NonNull AppItem base, int nextQuotaSeconds) {
        if (base.isProtected()) {
            return;
        }
        int clamped = Math.max(60, Math.min(10800, nextQuotaSeconds));
        String pkg = base.getPackageName();
        PendingEdit entry = staged.get(pkg);
        if (clamped == base.getQuotaSeconds()) {
            if (entry != null) {
                entry.quotaSeconds = null;
                if (entry.isEmpty()) {
                    staged.remove(pkg);
                }
            }
            return;
        }
        if (entry == null) {
            entry = new PendingEdit();
            staged.put(pkg, entry);
        }
        entry.quotaSeconds = clamped;
    }

    public void stageMuted(@NonNull AppItem base, boolean nextMuted) {
        if (base.isProtected()) {
            return;
        }
        String pkg = base.getPackageName();
        PendingEdit entry = staged.get(pkg);
        if (nextMuted == base.isMuted()) {
            if (entry != null) {
                entry.muted = null;
                if (entry.isEmpty()) {
                    staged.remove(pkg);
                }
            }
            return;
        }
        if (entry == null) {
            entry = new PendingEdit();
            staged.put(pkg, entry);
        }
        entry.muted = nextMuted;
    }

    public boolean pruneRemovedPackages(@NonNull Set<String> installedPkgs) {
        boolean removed = false;
        Iterator<String> it = staged.keySet().iterator();
        while (it.hasNext()) {
            if (!installedPkgs.contains(it.next())) {
                it.remove();
                removed = true;
            }
        }
        return removed;
    }

    public void clear() {
        staged.clear();
    }
}