package com.sakib.portebo.data;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

import com.sakib.portebo.lockdown.LockdownManager;
import com.sakib.portebo.model.AppItem;
import com.sakib.portebo.overlay.DebugLog;
import com.sakib.portebo.security.ParentControlManager;
import com.sakib.portebo.service.AppMonitorService;
import androidx.annotation.Nullable;
import com.sakib.portebo.util.NotificationMuteHelper;
import com.sakib.portebo.util.UsageAccess;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Calendar;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class AppTierManager {
    public interface AppListCallback {
        void onLoaded(List<AppItem> items);
    }

    public interface TierDataListener {
        void onTierDataUpdated();
    }

    private static final Map<String, AppItem> appMap = new LinkedHashMap<>();
    private static final Set<String> HOME_PACKAGES = new HashSet<>();
    private static final Set<String> PROTECTED = new HashSet<>(Arrays.asList(
            "com.sakib.portebo", "com.android.settings", "com.google.android.dialer",
            "com.android.dialer", "com.android.phone", "com.android.server.telecom",
            "com.google.android.apps.messaging", "com.android.mms", "com.google.android.deskclock",
            "com.android.deskclock", "com.google.android.GoogleCamera", "com.android.camera",
            "com.android.camera2", "com.google.android.contacts", "com.android.contacts",
            "com.android.systemui"
    ));
    private static final Set<String> AUTO_TIER_SKIP_PACKAGES = new HashSet<>(Arrays.asList(
            "com.google.android.apps.nbu.files",
            "com.google.android.apps.photos",
            "com.google.android.gallery3d"
    ));
    private static final long AUTO_TIER_THRESHOLD_MS_PER_DAY = 10L * 60L * 1000L;
    private static final long DAY_MS = 24L * 60L * 60L * 1000L;
    private static final AtomicBoolean AUTO_TIER_RUNNING = new AtomicBoolean(false);
    private static final Object RECONCILE_LOCK = new Object();
    private static final ExecutorService IO_EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final CopyOnWriteArraySet<TierDataListener> LISTENERS = new CopyOnWriteArraySet<>();
    private static final Runnable NOTIFY_RUNNABLE = () -> {
        for (TierDataListener listener : LISTENERS) {
            listener.onTierDataUpdated();
        }
    };
    private static volatile List<AppItem> cachedSnapshot;
    private static boolean savedLoaded;
    private static volatile boolean initialized;
    private static volatile long dataVersion;
    private static HandlerThread saveThread;
    private static Handler saveHandler;
    private static Context appContext;

    private AppTierManager() {}

    public static void addListener(TierDataListener listener) {
        if (listener != null) {
            LISTENERS.add(listener);
        }
    }

    public static void removeListener(TierDataListener listener) {
        if (listener != null) {
            LISTENERS.remove(listener);
        }
    }

    public static boolean isInitialized() {
        return initialized;
    }

    public static synchronized boolean isSavedLoaded() {
        return savedLoaded;
    }

    public static long getDataVersion() {
        return dataVersion;
    }

    private static void notifyListeners() {
        MAIN_HANDLER.removeCallbacks(NOTIFY_RUNNABLE);
        MAIN_HANDLER.post(NOTIFY_RUNNABLE);
    }

    public static void init(Context c) {
        if (c == null || initialized) return;
        ensureSavedLoaded(c);
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Context ac = c.getApplicationContext();
            IO_EXECUTOR.execute(() -> reconcileWithInstalledApps(ac));
        } else {
            reconcileWithInstalledApps(appContext);
        }
    }

    private static synchronized void ensureSavedLoaded(Context c) {
        if (savedLoaded || c == null) return;
        appContext = c.getApplicationContext();
        PrefsManager.init(appContext);
        loadSavedTiers();
        refreshSnapshot();
        savedLoaded = true;
    }

    private static void refreshSnapshot() {
        cachedSnapshot = Collections.unmodifiableList(new ArrayList<>(appMap.values()));
    }

    public static synchronized boolean isProtectedSystemApp(Context c, String pkg) {
        if (pkg == null) return false;
        if (PROTECTED.contains(pkg) || HOME_PACKAGES.contains(pkg) || (c != null && pkg.equals(c.getPackageName()))) {
            return true;
        }
        String p = pkg.toLowerCase(Locale.ROOT);
        return p.contains("systemui") || p.contains("settings") || p.contains("dialer")
                || p.contains("telecom") || p.contains("phone") || p.contains("contacts")
                || p.contains("messaging") || p.contains(".mms") || p.contains("camera")
                || p.contains("deskclock") || p.contains("clock");
    }

    public static List<AppItem> getAllApps() {
        List<AppItem> snap = cachedSnapshot;
        if (snap != null) {
            return new ArrayList<>(snap);
        }
        synchronized (AppTierManager.class) {
            return new ArrayList<>(appMap.values());
        }
    }

    public static void getAllAppsAsync(Context c, AppListCallback callback) {
        if (callback == null) return;
        List<AppItem> snap = cachedSnapshot;
        if (snap != null && initialized) {
            callback.onLoaded(new ArrayList<>(snap));
            return;
        }
        Context ac = c != null ? c.getApplicationContext() : appContext;
        if (ac != null) {
            ensureSavedLoaded(ac);
            List<AppItem> savedSnap = cachedSnapshot;
            if (savedSnap != null && !savedSnap.isEmpty()) {
                callback.onLoaded(new ArrayList<>(savedSnap));
                if (!initialized) {
                    IO_EXECUTOR.execute(() -> {
                        reconcileWithInstalledApps(ac);
                        List<AppItem> fresh = getAllApps();
                        MAIN_HANDLER.post(() -> callback.onLoaded(fresh));
                    });
                }
                return;
            }
        }
        IO_EXECUTOR.execute(() -> {
            if (ac != null) {
                ensureSavedLoaded(ac);
                synchronized (RECONCILE_LOCK) {
                    if (!initialized) {
                        reconcileWithInstalledApps(ac);
                    }
                }
            }
            List<AppItem> list = getAllApps();
            MAIN_HANDLER.post(() -> callback.onLoaded(list));
        });
    }

    public static synchronized AppItem getApp(String p) {
        return appMap.get(p);
    }

    public static final class StagedEdit {
        @Nullable public final AppItem.Tier tier;
        @Nullable public final Integer quotaSeconds;
        @Nullable public final Boolean muted;

        public StagedEdit(@Nullable AppItem.Tier tier, @Nullable Integer quotaSeconds, @Nullable Boolean muted) {
            this.tier = tier;
            this.quotaSeconds = quotaSeconds;
            this.muted = muted;
        }
    }

    public static boolean applyStaged(Context c, Map<String, StagedEdit> staged) {
        if (c == null) return false;
        if (!ParentControlManager.requireEditAccess(c)) return false;
        if (staged == null || staged.isEmpty()) return true;

        List<String> quotaOrTierChangedPkgs = new ArrayList<>();
        List<Map.Entry<String, Boolean>> muteChangedEntries = new ArrayList<>();
        boolean anyTierChanged = false;
        boolean anyChanged = false;

        synchronized (AppTierManager.class) {
            for (Map.Entry<String, StagedEdit> entry : staged.entrySet()) {
                String pkg = entry.getKey();
                StagedEdit edit = entry.getValue();
                if (pkg == null || edit == null) continue;
                AppItem item = appMap.get(pkg);
                if (item == null || item.isProtected()) continue;

                boolean itemTierChanged = false;
                boolean itemQuotaChanged = false;
                if (edit.tier != null && item.getTier() != edit.tier) {
                    item.setTier(edit.tier);
                    item.setUserSet(true);
                    itemTierChanged = true;
                    anyTierChanged = true;
                }
                if (edit.quotaSeconds != null) {
                    int clampedQuota = Math.max(60, Math.min(10800, edit.quotaSeconds));
                    if (item.getQuotaSeconds() != clampedQuota) {
                        int used = item.getUsedSeconds();
                        item.setQuotaSeconds(clampedQuota);
                        if (used > clampedQuota) {
                            item.setUsedSeconds(clampedQuota);
                            PrefsManager.saveGreylistUsedSeconds(pkg, clampedQuota);
                        }
                        itemQuotaChanged = true;
                    }
                }
                if (edit.muted != null && item.isMuted() != edit.muted) {
                    item.setMuted(edit.muted);
                    muteChangedEntries.add(new AbstractMap.SimpleEntry<>(pkg, edit.muted));
                    anyChanged = true;
                }
                if (itemTierChanged || itemQuotaChanged) {
                    quotaOrTierChangedPkgs.add(pkg);
                    anyChanged = true;
                }
            }
            if (anyTierChanged) {
                PrefsManager.markTierChanged(c);
            }
            if (anyChanged) {
                refreshSnapshot();
                dataVersion++;
                saveTiersDebounced(c);
            }
        }

        if (anyChanged) {
            notifyListeners();
        }
        for (String pkg : quotaOrTierChangedPkgs) {
            AppMonitorService.onQuotaChanged(c, pkg);
        }
        if (!muteChangedEntries.isEmpty()) {
            if (NotificationMuteHelper.isNotificationAccessGranted(c)) {
                for (Map.Entry<String, Boolean> me : muteChangedEntries) {
                    NotificationMuteHelper.setMuted(c, me.getKey(), me.getValue());
                }
            } else {
                Map.Entry<String, Boolean> first = muteChangedEntries.get(0);
                NotificationMuteHelper.setMuted(c, first.getKey(), first.getValue());
            }
        }
        if (LockdownManager.isLockdownActive(c)) {
            AppMonitorService.checkImmediateForegroundLock(c);
        }
        return true;
    }

    public static synchronized void setTier(Context c, String pkg, AppItem.Tier tier) {
        if (!ParentControlManager.canEdit(c)) return;
        AppItem x = appMap.get(pkg);
        if (x == null || x.isProtected() || tier == null) return;
        boolean changed = x.getTier() != tier;
        x.setTier(tier);
        if (changed) {
            x.setUserSet(true);
            PrefsManager.markTierChanged(c);
        }
        refreshSnapshot();
        dataVersion++;
        saveTiersDebounced(c);
        notifyListeners();
        if (changed && c != null) {
            AppMonitorService.onQuotaChanged(c, pkg);
        }
    }

    private static AppItem.Tier defaultTierForCategory(AppCategories.Category cat) {
        if (cat == null) return AppItem.Tier.WHITELIST;
        switch (cat) {
            case SOCIAL:
            case MESSAGING:
            case VIDEO:
                return AppItem.Tier.GREYLIST;
            case GAMES:
                return AppItem.Tier.BLACKLIST;
            default:
                return AppItem.Tier.WHITELIST;
        }
    }

    public static synchronized void addApp(Context c, String pkg, String name) {
        if (!ParentControlManager.canEdit(c) || appMap.containsKey(pkg)) return;
        boolean p = isProtectedSystemApp(c, pkg);
        AppItem.Tier defTier = p
                ? AppItem.Tier.WHITELIST
                : defaultTierForCategory(AppCategories.getCachedCategoryIfReady(pkg));
        appMap.put(pkg, new AppItem(pkg, name, defTier, 300, 0, p, false));
        refreshSnapshot();
        dataVersion++;
        saveTiersDebounced(c);
        notifyListeners();
    }

    public static void reconcileWithInstalledApps(Context c) {
        if (c == null) return;
        Context ac = c.getApplicationContext();
        ensureSavedLoaded(ac);

        synchronized (RECONCILE_LOCK) {
            PackageManager pm = ac.getPackageManager();
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            Set<String> newHome = new HashSet<>();
            for (ResolveInfo r : pm.queryIntentActivities(home, 0)) {
                if (r.activityInfo != null) newHome.add(r.activityInfo.packageName);
            }

            Intent launch = new Intent(Intent.ACTION_MAIN);
            launch.addCategory(Intent.CATEGORY_LAUNCHER);
            Map<String, ResolveInfo> installed = new LinkedHashMap<>();
            for (ResolveInfo r : pm.queryIntentActivities(launch, 0)) {
                if (r.activityInfo != null) installed.putIfAbsent(r.activityInfo.packageName, r);
            }
            // Do not purge saved data if Android returned no launcher apps unexpectedly.
            if (installed.isEmpty()) {
                initialized = true;
                notifyListeners();
                return;
            }

            Set<String> knownKeys;
            synchronized (AppTierManager.class) {
                knownKeys = new HashSet<>(appMap.keySet());
            }

            Map<String, String> newLabels = new HashMap<>();
            for (Map.Entry<String, ResolveInfo> entry : installed.entrySet()) {
                String pkg = entry.getKey();
                if (!knownKeys.contains(pkg)) {
                    newLabels.put(pkg, String.valueOf(entry.getValue().loadLabel(pm)));
                }
            }

            List<String> newlyAddedUnprotected = new ArrayList<>();
            List<AppItem> snapshotForCats = null;
            synchronized (AppTierManager.class) {
                HOME_PACKAGES.clear();
                HOME_PACKAGES.addAll(newHome);
                appMap.keySet().retainAll(installed.keySet());
                for (Map.Entry<String, ResolveInfo> entry : installed.entrySet()) {
                    String pkg = entry.getKey();
                    AppItem existing = appMap.get(pkg);
                    if (existing == null) {
                        boolean prot = isProtectedSystemApp(ac, pkg);
                        String label = newLabels.get(pkg);
                        if (label == null) label = pkg;
                        appMap.put(pkg, new AppItem(
                                pkg,
                                label,
                                AppItem.Tier.WHITELIST,
                                300,
                                PrefsManager.getGreylistUsedSeconds(pkg),
                                prot,
                                false
                        ));
                        if (!prot) {
                            newlyAddedUnprotected.add(pkg);
                        }
                    }
                }
                for (AppItem item : appMap.values()) {
                    if (isProtectedSystemApp(ac, item.getPackageName())) {
                        item.setProtected(true);
                        item.setTier(AppItem.Tier.WHITELIST);
                    }
                }
                if (!newlyAddedUnprotected.isEmpty()) {
                    snapshotForCats = new ArrayList<>(appMap.values());
                } else {
                    refreshSnapshot();
                    dataVersion++;
                    initialized = true;
                    saveTiersDebounced(ac);
                }
            }

            if (snapshotForCats != null) {
                Map<String, AppCategories.Result> catResults = null;
                if (Looper.myLooper() != Looper.getMainLooper()) {
                    try {
                        catResults = AppCategories.resolveAll(ac, snapshotForCats);
                    } catch (Exception ignored) { }
                }
                synchronized (AppTierManager.class) {
                    for (String pkg : newlyAddedUnprotected) {
                        AppItem item = appMap.get(pkg);
                        if (item == null || item.isProtected() || item.isUserSet()
                                || item.getTier() != AppItem.Tier.WHITELIST) {
                            continue;
                        }
                        AppCategories.Category cat = null;
                        if (catResults != null) {
                            AppCategories.Result res = catResults.get(pkg);
                            if (res != null) cat = res.category;
                        } else {
                            cat = AppCategories.getCachedCategoryIfReady(pkg);
                        }
                        AppItem.Tier defTier = defaultTierForCategory(cat);
                        if (defTier != AppItem.Tier.WHITELIST) {
                            item.setTier(defTier);
                        }
                    }
                    refreshSnapshot();
                    dataVersion++;
                    initialized = true;
                    saveTiersDebounced(ac);
                }
            }
            notifyListeners();
        }
    }

    private static void loadSavedTiers() {
        if (appContext == null) return;
        String s = appContext.getSharedPreferences("portebo_tiers", 0).getString("tiers_json", null);
        if (s != null) {
            try {
                JSONArray a = new JSONArray(s);
                for (int n = 0; n < a.length(); n++) {
                    JSONObject o = a.getJSONObject(n);
                    String p = o.getString("pkg");
                    boolean prot = isProtectedSystemApp(appContext, p);
                    AppItem.Tier t = prot ? AppItem.Tier.WHITELIST : AppItem.Tier.valueOf(o.getString("tier"));
                    AppItem item = new AppItem(
                            p,
                            o.optString("name", p),
                            t,
                            o.optInt("quota", 300),
                            PrefsManager.getGreylistUsedSeconds(p),
                            prot,
                            o.optBoolean("userSet", true)
                    );
                    item.setMuted(o.optBoolean("muted", false));
                    appMap.put(p, item);
                }
            } catch (Exception ignored) {
                appMap.clear();
            }
        }
    }

    public static synchronized void saveTiersDebounced(Context c) {
        if (c == null) return;
        if (saveThread == null) {
            saveThread = new HandlerThread("tier-save");
            saveThread.start();
            saveHandler = new Handler(saveThread.getLooper());
        }
        saveHandler.removeCallbacksAndMessages(null);
        Context ac = c.getApplicationContext();
        saveHandler.postDelayed(() -> {
            synchronized (AppTierManager.class) {
                writeSnapshot(ac);
            }
        }, 250);
    }

    private static void writeSnapshot(Context c) {
        try {
            JSONArray a = new JSONArray();
            for (AppItem x : appMap.values()) {
                JSONObject o = new JSONObject();
                o.put("pkg", x.getPackageName());
                o.put("name", x.getName());
                o.put("tier", x.getTier().name());
                o.put("quota", x.getQuotaSeconds());
                o.put("muted", x.isMuted());
                o.put("userSet", x.isUserSet());
                a.put(o);
            }
            c.getSharedPreferences("portebo_tiers", 0).edit().putString("tiers_json", a.toString()).apply();
        } catch (Exception ignored) { }
    }

    public static void scheduleDailyAutoTierPassIfNeeded(Context c) {
        if (c == null) return;
        Context ac = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        IO_EXECUTOR.execute(() -> runDailyAutoTierPassIfNeeded(ac));
    }

    public static void runDailyAutoTierPassIfNeededAsync(Context c, Runnable onDone) {
        if (c == null) {
            if (onDone != null) onDone.run();
            return;
        }
        Context ac = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        IO_EXECUTOR.execute(() -> {
            try {
                runDailyAutoTierPassIfNeeded(ac);
            } finally {
                if (onDone != null) onDone.run();
            }
        });
    }

    private static void runDailyAutoTierPassIfNeeded(Context ac) {
        if (ac == null) return;
        if (LockdownManager.isLockdownActive(ac) || PrefsManager.wasAutoTierRunToday(ac)) {
            return;
        }
        if (!AUTO_TIER_RUNNING.compareAndSet(false, true)) {
            return;
        }
        try {
            if (LockdownManager.isLockdownActive(ac) || PrefsManager.wasAutoTierRunToday(ac)) {
                return;
            }
            ensureSavedLoaded(ac);
            synchronized (RECONCILE_LOCK) {
                if (!initialized) {
                    reconcileWithInstalledApps(ac);
                }
            }
            List<AppItem> snapshot = getAllApps();
            boolean hasCandidate = false;
            for (AppItem item : snapshot) {
                if (!item.isProtected() && !item.isUserSet() && item.getTier() == AppItem.Tier.WHITELIST) {
                    hasCandidate = true;
                    break;
                }
            }
            if (!hasCandidate) {
                PrefsManager.markAutoTierRunToday(ac);
                return;
            }

            Map<String, AppCategories.Result> catResults = null;
            try {
                catResults = AppCategories.resolveAll(ac, snapshot);
            } catch (Exception ignored) { }

            boolean hasUsage = UsageAccess.isGranted(ac);
            Map<String, Long> fgByPkg = new HashMap<>();
            long spanDays = 7L;
            if (hasUsage) {
                try {
                    UsageRepository.UsageReport report = UsageRepository.loadCached(ac, UsageRepository.Period.DAYS_7);
                    if (report == null) {
                        report = UsageRepository.load(ac, UsageRepository.Period.DAYS_7);
                    }
                    if (report != null && report.dataSinceMillis > 0L) {
                        Calendar today = Calendar.getInstance();
                        today.set(Calendar.HOUR_OF_DAY, 0);
                        today.set(Calendar.MINUTE, 0);
                        today.set(Calendar.SECOND, 0);
                        today.set(Calendar.MILLISECOND, 0);
                        long elapsedDays = Math.round((today.getTimeInMillis() - report.dataSinceMillis) / (double) DAY_MS) + 1L;
                        spanDays = Math.max(1L, Math.min(7L, elapsedDays));
                        for (UsageRepository.AppUsage u : report.apps) {
                            if (u != null && u.packageName != null && u.foregroundMs > 0L) {
                                fgByPkg.put(u.packageName, u.foregroundMs);
                            }
                        }
                    }
                } catch (Exception ignored) { }
            }

            PackageManager pm = ac.getPackageManager();
            Map<String, AppItem.Tier> pendingUpdates = new HashMap<>();
            Map<String, Double> usageAvgMins = new HashMap<>();
            for (AppItem item : snapshot) {
                if (item.isProtected() || item.isUserSet() || item.getTier() != AppItem.Tier.WHITELIST) {
                    continue;
                }
                String pkg = item.getPackageName();
                AppItem.Tier target = null;
                if (catResults != null) {
                    AppCategories.Result res = catResults.get(pkg);
                    if (res != null) {
                        AppItem.Tier catDefault = defaultTierForCategory(res.category);
                        if (catDefault == AppItem.Tier.GREYLIST || catDefault == AppItem.Tier.BLACKLIST) {
                            target = catDefault;
                        }
                    }
                }
                if (target == null && hasUsage && !AUTO_TIER_SKIP_PACKAGES.contains(pkg)) {
                    Long fgObj = fgByPkg.get(pkg);
                    if (fgObj != null && fgObj > spanDays * AUTO_TIER_THRESHOLD_MS_PER_DAY) {
                        try {
                            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                            boolean isSys = (ai.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
                            boolean isImage = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                                    && ai.category == ApplicationInfo.CATEGORY_IMAGE;
                            if (isSys && !isImage) {
                                target = AppItem.Tier.GREYLIST;
                                usageAvgMins.put(pkg, (fgObj / 60_000.0) / spanDays);
                            }
                        } catch (Exception ignored) { }
                    }
                }
                if (target != null) {
                    pendingUpdates.put(pkg, target);
                }
            }

            if (LockdownManager.isLockdownActive(ac)) {
                return;
            }

            List<String> logLines = new ArrayList<>();
            int changedCount = 0;
            synchronized (AppTierManager.class) {
                if (LockdownManager.isLockdownActive(ac)) {
                    return;
                }
                for (Map.Entry<String, AppItem.Tier> e : pendingUpdates.entrySet()) {
                    String pkg = e.getKey();
                    AppItem.Tier target = e.getValue();
                    AppItem live = appMap.get(pkg);
                    if (live == null || live.isProtected() || live.isUserSet()
                            || live.getTier() != AppItem.Tier.WHITELIST) {
                        continue;
                    }
                    if (target != AppItem.Tier.GREYLIST && target != AppItem.Tier.BLACKLIST) {
                        continue;
                    }
                    live.setTier(target);
                    if (target == AppItem.Tier.GREYLIST) {
                        live.setQuotaSeconds(300);
                    }
                    changedCount++;
                    Double avgMin = usageAvgMins.get(pkg);
                    if (avgMin != null) {
                        logLines.add("AUTOTIER pkg=" + pkg
                                + " avgMin=" + String.format(Locale.US, "%.1f", avgMin)
                                + " from=WHITELIST to=GREYLIST");
                    }
                }
                PrefsManager.markAutoTierRunToday(ac);
                if (changedCount > 0) {
                    refreshSnapshot();
                    dataVersion++;
                    saveTiersDebounced(ac);
                }
            }

            if (!logLines.isEmpty()) {
                DebugLog.init(ac);
                for (String line : logLines) {
                    DebugLog.add(line);
                }
            }
            if (changedCount > 0) {
                notifyListeners();
            }
        } finally {
            AUTO_TIER_RUNNING.set(false);
        }
    }
}