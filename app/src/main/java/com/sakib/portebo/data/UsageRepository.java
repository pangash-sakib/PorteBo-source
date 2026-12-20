package com.sakib.portebo.data;

import android.app.usage.UsageEvents;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import com.sakib.portebo.util.IconCache;
import com.sakib.portebo.util.UsageAccess;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

public final class UsageRepository {

    public enum Period {
        LAST_24H,
        DAYS_7,
        DAYS_30
    }

    public static final class AppUsage {
        public final String packageName;
        public final String label;
        public final long foregroundMs;
        public final float share;

        public AppUsage(@NonNull String packageName, @NonNull String label, long foregroundMs, float share) {
            this.packageName = packageName;
            this.label = label;
            this.foregroundMs = foregroundMs;
            this.share = share;
        }
    }

    public static final class UsageReport {
        public final Period period;
        public final List<AppUsage> apps;
        public final long totalMs;
        public final long dataSinceMillis;
        public final long computedAtMillis;
        public final boolean fromCache;

        public UsageReport(
                @NonNull Period period,
                @NonNull List<AppUsage> apps,
                long totalMs,
                long dataSinceMillis,
                long computedAtMillis,
                boolean fromCache
        ) {
            this.period = period;
            this.apps = Collections.unmodifiableList(apps);
            this.totalMs = totalMs;
            this.dataSinceMillis = dataSinceMillis;
            this.computedAtMillis = computedAtMillis;
            this.fromCache = fromCache;
        }

        public static UsageReport empty(@NonNull Period period) {
            return new UsageReport(period, Collections.emptyList(), 0L, 0L, System.currentTimeMillis(), false);
        }
    }

    public interface Callback {
        void onResult(@NonNull UsageReport report);
    }

    private static final String SNAPSHOT_FILE = "usage_daily_snapshots.json";
    private static final String CACHE_FILE = "usage_report_cache.json";
    private static final int MAX_SNAPSHOT_DAYS = 45;
    private static final long HOUR_MS = 60L * 60L * 1000L;
    private static final long DAY_24H_MS = 24L * HOUR_MS;
    private static final long LOOKBACK_24H_MS = 6L * HOUR_MS;
    private static final String SYSTEM_UI_PKG = "com.android.systemui";

    private static final int EVENT_ACTIVITY_RESUMED = 1;
    private static final int EVENT_ACTIVITY_PAUSED = 2;
    private static final int EVENT_ACTIVITY_STOPPED = 23;
    private static final int EVENT_SCREEN_NON_INTERACTIVE = 16;
    private static final int EVENT_DEVICE_SHUTDOWN = 26;

    private static final Object SNAPSHOT_LOCK = new Object();
    private static final Object CACHE_LOCK = new Object();

    private static final LruCache<String, String> LABEL_CACHE = new LruCache<>(256);
    private static final EnumMap<Period, UsageReport> MEMORY_CACHE = new EnumMap<>(Period.class);

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "portebo-usage-repo");
        t.setDaemon(true);
        return t;
    });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private UsageRepository() {
    }

    @Nullable
    public static UsageReport getCachedFromMemory(@NonNull Period period) {
        synchronized (CACHE_LOCK) {
            return MEMORY_CACHE.get(period);
        }
    }

    @WorkerThread
    @Nullable
    public static UsageReport loadCached(@NonNull Context context, @NonNull Period period) {
        assertBackgroundThread();
        synchronized (CACHE_LOCK) {
            UsageReport mem = MEMORY_CACHE.get(period);
            if (mem != null) {
                return mem;
            }
            Context app = appContext(context);
            try {
                File file = new File(app.getFilesDir(), CACHE_FILE);
                if (!file.exists()) {
                    return null;
                }
                JSONObject root = readJson(file);
                if (root == null) {
                    return null;
                }
                JSONObject entry = root.optJSONObject(period.name());
                if (entry == null) {
                    return null;
                }
                long totalMs = entry.optLong("totalMs", 0L);
                long dataSince = entry.optLong("dataSinceMillis", 0L);
                long computedAt = entry.optLong("computedAtMillis", 0L);
                JSONArray arr = entry.optJSONArray("apps");
                List<AppUsage> apps = new ArrayList<>();
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o == null) continue;
                        String pkg = o.optString("p", "");
                        if (pkg.isEmpty()) continue;
                        String label = o.optString("l", pkg);
                        long ms = o.optLong("ms", 0L);
                        float share = (float) o.optDouble("s", 0d);
                        if (ms > 0L) {
                            apps.add(new AppUsage(pkg, label, ms, share));
                            LABEL_CACHE.put(pkg, label);
                        }
                    }
                }
                UsageReport cached = new UsageReport(period, apps, totalMs, dataSince, computedAt, true);
                MEMORY_CACHE.put(period, cached);
                return cached;
            } catch (Exception ignored) {
                return null;
            }
        }
    }

    public static void loadAsync(@NonNull Context context, @NonNull Period period, @NonNull Callback callback) {
        final Context app = appContext(context);
        WORKER.execute(() -> {
            UsageReport report = load(app, period);
            MAIN.post(() -> callback.onResult(report));
        });
    }

    public static void scheduleDailySnapshotIfNeeded(@NonNull Context context) {
        final Context app = appContext(context);
        WORKER.execute(() -> runDailySnapshotIfNeeded(app));
    }

    public static void runDailySnapshotIfNeededAsync(@NonNull Context context, @Nullable Runnable onDone) {
        final Context app = appContext(context);
        WORKER.execute(() -> {
            try {
                runDailySnapshotIfNeeded(app);
            } finally {
                if (onDone != null) {
                    MAIN.post(onDone);
                }
            }
        });
    }

    public static void preloadIcons(@NonNull Context context, @NonNull List<AppUsage> apps) {
        if (apps.isEmpty()) return;
        List<String> pkgs = new ArrayList<>(apps.size());
        for (AppUsage u : apps) {
            pkgs.add(u.packageName);
        }
        IconCache.preload(context, pkgs);
    }

    public static void loadIcon(@NonNull Context context, @NonNull String packageName, @NonNull ImageView target) {
        IconCache.load(context, packageName, target);
    }

    @WorkerThread
    @NonNull
    public static UsageReport load(@NonNull Context context, @NonNull Period period) {
        assertBackgroundThread();
        Context app = appContext(context);
        if (!UsageAccess.isGranted(app)) {
            return UsageReport.empty(period);
        }
        UsageStatsManager usm = (UsageStatsManager) app.getSystemService(Context.USAGE_STATS_SERVICE);
        if (usm == null) {
            return UsageReport.empty(period);
        }

        long now = System.currentTimeMillis();
        TimeZone tz = TimeZone.getDefault();
        PackageFilters filters = buildPackageFilters(app);

        Map<String, Long> totalsByPkg;
        long dataSinceMillis;
        if (period == Period.LAST_24H) {
            UsageEventsResult res = computeLast24hFromEvents(usm, now, filters);
            totalsByPkg = res.totalsByPkg;
            dataSinceMillis = res.dataSinceMillis;
        } else {
            int dayCount = (period == Period.DAYS_7) ? 7 : 30;
            DailyMergeResult res = computeMultiDayMerged(app, usm, now, tz, dayCount, filters);
            totalsByPkg = res.totalsByPkg;
            dataSinceMillis = res.dataSinceMillis;
        }

        long totalMs = 0L;
        List<AppUsage> rawList = new ArrayList<>();
        PackageManager pm = app.getPackageManager();
        for (Map.Entry<String, Long> entry : totalsByPkg.entrySet()) {
            long ms = entry.getValue() == null ? 0L : entry.getValue();
            if (ms <= 0L) continue;
            String pkg = entry.getKey();
            if (!filters.isAllowed(pkg)) continue;
            String label = resolveLabel(pm, pkg);
            rawList.add(new AppUsage(pkg, label, ms, 0f));
            totalMs += ms;
        }

        rawList.sort(new Comparator<AppUsage>() {
            @Override
            public int compare(AppUsage a, AppUsage b) {
                int cmp = Long.compare(b.foregroundMs, a.foregroundMs);
                if (cmp != 0) return cmp;
                return a.label.compareToIgnoreCase(b.label);
            }
        });

        List<AppUsage> finalApps = new ArrayList<>(rawList.size());
        List<String> iconPkgs = new ArrayList<>(Math.min(24, rawList.size()));
        for (int i = 0; i < rawList.size(); i++) {
            AppUsage u = rawList.get(i);
            float share = totalMs > 0L ? ((float) u.foregroundMs / (float) totalMs) : 0f;
            finalApps.add(new AppUsage(u.packageName, u.label, u.foregroundMs, share));
            if (i < 24) {
                iconPkgs.add(u.packageName);
            }
        }

        UsageReport report = new UsageReport(
                period,
                finalApps,
                totalMs,
                totalMs > 0L ? dataSinceMillis : 0L,
                now,
                false
        );
        saveReportCache(app, report);
        if (!iconPkgs.isEmpty()) {
            IconCache.preload(app, iconPkgs);
        }
        return report;
    }

    @WorkerThread
    public static void runDailySnapshotIfNeeded(@NonNull Context context) {
        assertBackgroundThread();
        Context app = appContext(context);
        if (!UsageAccess.isGranted(app)) {
            return;
        }
        UsageStatsManager usm = (UsageStatsManager) app.getSystemService(Context.USAGE_STATS_SERVICE);
        if (usm == null) {
            return;
        }

        synchronized (SNAPSHOT_LOCK) {
            try {
                long now = System.currentTimeMillis();
                TimeZone tz = TimeZone.getDefault();
                Calendar todayStartCal = startOfDay(now, tz);
                String todayKey = formatDayKey(todayStartCal.getTimeInMillis(), tz);

                Calendar yesterdayCal = (Calendar) todayStartCal.clone();
                yesterdayCal.add(Calendar.DAY_OF_YEAR, -1);
                String yesterdayKey = formatDayKey(yesterdayCal.getTimeInMillis(), tz);

                JSONObject root = readSnapshotRoot(app);
                boolean backfilled = root.optBoolean("backfilled", false);
                String lastSnapshotDay = root.optString("lastSnapshotDay", "");
                if (backfilled && yesterdayKey.equals(lastSnapshotDay)) {
                    return;
                }

                JSONObject daysObj = root.optJSONObject("days");
                if (daysObj == null) {
                    daysObj = new JSONObject();
                    root.put("days", daysObj);
                }

                long queryStart;
                if (!backfilled) {
                    Calendar backfillStart = (Calendar) todayStartCal.clone();
                    backfillStart.add(Calendar.DAY_OF_YEAR, -MAX_SNAPSHOT_DAYS);
                    queryStart = backfillStart.getTimeInMillis();
                } else {
                    queryStart = yesterdayCal.getTimeInMillis() - HOUR_MS;
                }
                long queryEnd = todayStartCal.getTimeInMillis() + HOUR_MS;

                Map<String, Map<String, Long>> systemByDay = querySystemDailyByDay(usm, queryStart, queryEnd, tz);
                for (Map.Entry<String, Map<String, Long>> dayEntry : systemByDay.entrySet()) {
                    String dayKey = dayEntry.getKey();
                    // Store completed calendar days only (yesterday and earlier).
                    if (dayKey.compareTo(todayKey) >= 0) {
                        continue;
                    }
                    if (backfilled && !dayKey.equals(yesterdayKey)) {
                        continue;
                    }
                    JSONObject existingDay = daysObj.optJSONObject(dayKey);
                    if (existingDay == null) {
                        existingDay = new JSONObject();
                        daysObj.put(dayKey, existingDay);
                    }
                    for (Map.Entry<String, Long> pkgEntry : dayEntry.getValue().entrySet()) {
                        String pkg = pkgEntry.getKey();
                        long ms = pkgEntry.getValue() == null ? 0L : pkgEntry.getValue();
                        if (ms <= 0L) continue;
                        long prev = existingDay.optLong(pkg, 0L);
                        if (ms > prev) {
                            existingDay.put(pkg, ms);
                        }
                    }
                }

                Calendar cutoffCal = (Calendar) todayStartCal.clone();
                cutoffCal.add(Calendar.DAY_OF_YEAR, -MAX_SNAPSHOT_DAYS);
                String cutoffKey = formatDayKey(cutoffCal.getTimeInMillis(), tz);
                pruneOldDays(daysObj, cutoffKey);

                root.put("backfilled", true);
                root.put("lastSnapshotDay", yesterdayKey);
                writeJsonAtomic(new File(app.getFilesDir(), SNAPSHOT_FILE), root);
            } catch (Exception ignored) {
            }
        }
    }

    private static UsageEventsResult computeLast24hFromEvents(
            @NonNull UsageStatsManager usm,
            long now,
            @NonNull PackageFilters filters
    ) {
        long startMs = now - DAY_24H_MS;
        long lookbackStart = startMs - LOOKBACK_24H_MS;

        Map<String, Long> totalsByPkg = new HashMap<>();
        Map<String, Set<String>> openClassesByPkg = new HashMap<>();
        Map<String, Long> openStartByPkg = new HashMap<>();
        long earliestEventMs = Long.MAX_VALUE;
        boolean sawPreWindowEvent = false;

        UsageEvents events;
        try {
            events = usm.queryEvents(lookbackStart, now);
        } catch (Throwable ignored) {
            return new UsageEventsResult(totalsByPkg, 0L);
        }
        if (events == null) {
            return new UsageEventsResult(totalsByPkg, 0L);
        }

        UsageEvents.Event event = new UsageEvents.Event();
        while (events.hasNextEvent()) {
            events.getNextEvent(event);
            long t = event.getTimeStamp();
            int type = event.getEventType();

            if (t < startMs) {
                sawPreWindowEvent = true;
            } else if (t < earliestEventMs) {
                earliestEventMs = t;
            }

            boolean isStopOrScreenOff = false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                if (type == EVENT_SCREEN_NON_INTERACTIVE || type == EVENT_DEVICE_SHUTDOWN) {
                    flushAllOpenSessions(openStartByPkg, openClassesByPkg, t, startMs, now, totalsByPkg);
                    continue;
                }
                isStopOrScreenOff = (type == EVENT_ACTIVITY_STOPPED);
            }

            String pkg = event.getPackageName();
            if (pkg == null || pkg.isEmpty() || !filters.isAllowed(pkg)) {
                continue;
            }
            String className = event.getClassName() == null ? "" : event.getClassName();

            if (type == EVENT_ACTIVITY_RESUMED) {
                Set<String> classes = openClassesByPkg.get(pkg);
                if (classes == null) {
                    classes = new HashSet<>();
                    openClassesByPkg.put(pkg, classes);
                }
                classes.add(className);
                if (!openStartByPkg.containsKey(pkg)) {
                    openStartByPkg.put(pkg, t);
                }
            } else if (type == EVENT_ACTIVITY_PAUSED || isStopOrScreenOff) {
                Set<String> classes = openClassesByPkg.get(pkg);
                if (classes != null) {
                    classes.remove(className);
                    if (!classes.isEmpty()) {
                        continue;
                    }
                    openClassesByPkg.remove(pkg);
                }
                Long started = openStartByPkg.remove(pkg);
                if (started != null) {
                    addClampedDuration(totalsByPkg, pkg, started, t, startMs, now);
                }
            }
        }

        // Close any still-open sessions at now.
        flushAllOpenSessions(openStartByPkg, openClassesByPkg, now, startMs, now, totalsByPkg);

        long dataSince = 0L;
        if (sawPreWindowEvent) {
            dataSince = startMs;
        } else if (earliestEventMs != Long.MAX_VALUE) {
            dataSince = earliestEventMs;
        }
        return new UsageEventsResult(totalsByPkg, dataSince);
    }

    private static void flushAllOpenSessions(
            @NonNull Map<String, Long> openStartByPkg,
            @NonNull Map<String, Set<String>> openClassesByPkg,
            long closeAt,
            long windowStart,
            long windowEnd,
            @NonNull Map<String, Long> totalsByPkg
    ) {
        for (Map.Entry<String, Long> entry : openStartByPkg.entrySet()) {
            Long started = entry.getValue();
            if (started != null) {
                addClampedDuration(totalsByPkg, entry.getKey(), started, closeAt, windowStart, windowEnd);
            }
        }
        openStartByPkg.clear();
        openClassesByPkg.clear();
    }

    private static void addClampedDuration(
            @NonNull Map<String, Long> totalsByPkg,
            @NonNull String pkg,
            long rawStart,
            long rawEnd,
            long windowStart,
            long windowEnd
    ) {
        long s = Math.max(rawStart, windowStart);
        long e = Math.min(rawEnd, windowEnd);
        if (e <= s) {
            return;
        }
        long dur = e - s;
        Long prev = totalsByPkg.get(pkg);
        totalsByPkg.put(pkg, (prev == null ? 0L : prev) + dur);
    }

    private static DailyMergeResult computeMultiDayMerged(
            @NonNull Context app,
            @NonNull UsageStatsManager usm,
            long now,
            @NonNull TimeZone tz,
            int dayCount,
            @NonNull PackageFilters filters
    ) {
        Calendar todayStart = startOfDay(now, tz);
        Calendar windowStartCal = (Calendar) todayStart.clone();
        windowStartCal.add(Calendar.DAY_OF_YEAR, -(dayCount - 1));
        long windowStartMs = windowStartCal.getTimeInMillis();

        Map<String, Long> dayStartMillisByKey = new HashMap<>();
        Calendar iter = (Calendar) windowStartCal.clone();
        for (int i = 0; i < dayCount; i++) {
            String key = formatDayKey(iter.getTimeInMillis(), tz);
            dayStartMillisByKey.put(key, iter.getTimeInMillis());
            iter.add(Calendar.DAY_OF_YEAR, 1);
        }

        Map<String, Map<String, Long>> systemByDay = querySystemDailyByDay(
                usm, windowStartMs - HOUR_MS, now + HOUR_MS, tz);
        Map<String, Map<String, Long>> snapshotByDay = readSnapshotsForDays(app, dayStartMillisByKey.keySet());

        Map<String, Long> totalsByPkg = new HashMap<>();
        long earliestDayWithData = Long.MAX_VALUE;

        for (Map.Entry<String, Long> dayInfo : dayStartMillisByKey.entrySet()) {
            String dayKey = dayInfo.getKey();
            long dayStartMs = dayInfo.getValue();
            Map<String, Long> sysMap = systemByDay.get(dayKey);
            Map<String, Long> snapMap = snapshotByDay.get(dayKey);

            Set<String> pkgs = new HashSet<>();
            if (sysMap != null) pkgs.addAll(sysMap.keySet());
            if (snapMap != null) pkgs.addAll(snapMap.keySet());
            if (pkgs.isEmpty()) continue;

            boolean dayHasAllowedUsage = false;
            for (String pkg : pkgs) {
                if (!filters.isAllowed(pkg)) continue;
                long sysMs = (sysMap == null || sysMap.get(pkg) == null) ? 0L : sysMap.get(pkg);
                long snapMs = (snapMap == null || snapMap.get(pkg) == null) ? 0L : snapMap.get(pkg);
                long merged = Math.max(sysMs, snapMs);
                if (merged <= 0L) continue;
                dayHasAllowedUsage = true;
                Long prev = totalsByPkg.get(pkg);
                totalsByPkg.put(pkg, (prev == null ? 0L : prev) + merged);
            }
            if (dayHasAllowedUsage && dayStartMs < earliestDayWithData) {
                earliestDayWithData = dayStartMs;
            }
        }

        long dataSince = earliestDayWithData == Long.MAX_VALUE ? 0L : earliestDayWithData;
        return new DailyMergeResult(totalsByPkg, dataSince);
    }

    private static Map<String, Map<String, Long>> querySystemDailyByDay(
            @NonNull UsageStatsManager usm,
            long startMs,
            long endMs,
            @NonNull TimeZone tz
    ) {
        Map<String, Map<String, Long>> result = new HashMap<>();
        List<UsageStats> stats;
        try {
            stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, startMs, endMs);
        } catch (Throwable ignored) {
            return result;
        }
        if (stats == null || stats.isEmpty()) {
            return result;
        }

        // Track per (dayKey, pkg) bucketStart -> max ms to avoid double-counting identical repeated buckets.
        Map<String, Map<String, Map<Long, Long>>> grouped = new HashMap<>();
        for (UsageStats stat : stats) {
            if (stat == null) continue;
            long fg = stat.getTotalTimeInForeground();
            if (fg <= 0L) continue;
            String pkg = stat.getPackageName();
            if (pkg == null || pkg.isEmpty()) continue;

            long first = stat.getFirstTimeStamp();
            long last = stat.getLastTimeStamp();
            if (last < startMs || first > endMs) continue;
            long mid = first + Math.max(0L, (last - first) / 2L);
            String dayKey = formatDayKey(mid, tz);

            Map<String, Map<Long, Long>> byPkg = grouped.get(dayKey);
            if (byPkg == null) {
                byPkg = new HashMap<>();
                grouped.put(dayKey, byPkg);
            }
            Map<Long, Long> byBucket = byPkg.get(pkg);
            if (byBucket == null) {
                byBucket = new HashMap<>();
                byPkg.put(pkg, byBucket);
            }
            Long prev = byBucket.get(first);
            if (prev == null || fg > prev) {
                byBucket.put(first, fg);
            }
        }

        for (Map.Entry<String, Map<String, Map<Long, Long>>> dayEntry : grouped.entrySet()) {
            Map<String, Long> pkgTotals = new HashMap<>();
            for (Map.Entry<String, Map<Long, Long>> pkgEntry : dayEntry.getValue().entrySet()) {
                long sum = 0L;
                for (Long v : pkgEntry.getValue().values()) {
                    if (v != null) sum += v;
                }
                if (sum > 0L) {
                    pkgTotals.put(pkgEntry.getKey(), sum);
                }
            }
            if (!pkgTotals.isEmpty()) {
                result.put(dayEntry.getKey(), pkgTotals);
            }
        }
        return result;
    }

    private static Map<String, Map<String, Long>> readSnapshotsForDays(
            @NonNull Context app,
            @NonNull Set<String> wantedDays
    ) {
        Map<String, Map<String, Long>> out = new HashMap<>();
        synchronized (SNAPSHOT_LOCK) {
            try {
                JSONObject root = readSnapshotRoot(app);
                JSONObject daysObj = root.optJSONObject("days");
                if (daysObj == null) {
                    return out;
                }
                for (String dayKey : wantedDays) {
                    JSONObject dayJson = daysObj.optJSONObject(dayKey);
                    if (dayJson == null) continue;
                    Map<String, Long> map = new HashMap<>();
                    Iterator<String> keys = dayJson.keys();
                    while (keys.hasNext()) {
                        String pkg = keys.next();
                        long ms = dayJson.optLong(pkg, 0L);
                        if (ms > 0L) {
                            map.put(pkg, ms);
                        }
                    }
                    if (!map.isEmpty()) {
                        out.put(dayKey, map);
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    private static JSONObject readSnapshotRoot(@NonNull Context app) {
        File file = new File(app.getFilesDir(), SNAPSHOT_FILE);
        if (!file.exists()) {
            return new JSONObject();
        }
        JSONObject obj = readJson(file);
        return obj == null ? new JSONObject() : obj;
    }

    private static void pruneOldDays(@NonNull JSONObject daysObj, @NonNull String cutoffKey) {
        List<String> toRemove = new ArrayList<>();
        Iterator<String> keys = daysObj.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            if (key.compareTo(cutoffKey) < 0) {
                toRemove.add(key);
            }
        }
        for (String key : toRemove) {
            daysObj.remove(key);
        }
    }

    private static void saveReportCache(@NonNull Context app, @NonNull UsageReport report) {
        synchronized (CACHE_LOCK) {
            MEMORY_CACHE.put(report.period, report);
            try {
                File file = new File(app.getFilesDir(), CACHE_FILE);
                JSONObject root = file.exists() ? readJson(file) : null;
                if (root == null) {
                    root = new JSONObject();
                }
                JSONObject entry = new JSONObject();
                entry.put("totalMs", report.totalMs);
                entry.put("dataSinceMillis", report.dataSinceMillis);
                entry.put("computedAtMillis", report.computedAtMillis);
                JSONArray arr = new JSONArray();
                for (AppUsage u : report.apps) {
                    JSONObject o = new JSONObject();
                    o.put("p", u.packageName);
                    o.put("l", u.label);
                    o.put("ms", u.foregroundMs);
                    o.put("s", u.share);
                    arr.put(o);
                }
                entry.put("apps", arr);
                root.put(report.period.name(), entry);
                writeJsonAtomic(file, root);
            } catch (Exception ignored) {
            }
        }
    }

    private static PackageFilters buildPackageFilters(@NonNull Context app) {
        PackageManager pm = app.getPackageManager();
        Set<String> excluded = new HashSet<>();
        excluded.add(app.getPackageName());
        excluded.add(SYSTEM_UI_PKG);

        try {
            Intent homeIntent = new Intent(Intent.ACTION_MAIN);
            homeIntent.addCategory(Intent.CATEGORY_HOME);
            List<ResolveInfo> homes = pm.queryIntentActivities(homeIntent, 0);
            if (homes != null) {
                for (ResolveInfo r : homes) {
                    if (r.activityInfo != null && r.activityInfo.packageName != null) {
                        excluded.add(r.activityInfo.packageName);
                    }
                }
            }
        } catch (Exception ignored) {
        }

        try {
            InputMethodManager imm = (InputMethodManager) app.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                List<InputMethodInfo> imes = imm.getInputMethodList();
                if (imes != null) {
                    for (InputMethodInfo info : imes) {
                        if (info != null && info.getPackageName() != null) {
                            excluded.add(info.getPackageName());
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }

        Set<String> launcherPkgs = new HashSet<>();
        try {
            Intent launchIntent = new Intent(Intent.ACTION_MAIN);
            launchIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> launchers = pm.queryIntentActivities(launchIntent, 0);
            if (launchers != null) {
                for (ResolveInfo r : launchers) {
                    if (r.activityInfo != null && r.activityInfo.packageName != null) {
                        launcherPkgs.add(r.activityInfo.packageName);
                    }
                }
            }
        } catch (Exception ignored) {
        }

        return new PackageFilters(excluded, launcherPkgs);
    }

    private static String resolveLabel(@NonNull PackageManager pm, @NonNull String pkg) {
        String cached = LABEL_CACHE.get(pkg);
        if (cached != null) {
            return cached;
        }
        String label = pkg;
        try {
            ApplicationInfo info = pm.getApplicationInfo(pkg, 0);
            CharSequence cs = pm.getApplicationLabel(info);
            if (cs != null && cs.length() > 0) {
                label = cs.toString();
            }
        } catch (Exception ignored) {
        }
        LABEL_CACHE.put(pkg, label);
        return label;
    }

    private static Calendar startOfDay(long millis, @NonNull TimeZone tz) {
        Calendar cal = Calendar.getInstance(tz);
        cal.setTimeInMillis(millis);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal;
    }

    private static String formatDayKey(long millis, @NonNull TimeZone tz) {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        sdf.setTimeZone(tz);
        return sdf.format(millis);
    }

    @Nullable
    private static JSONObject readJson(@NonNull File file) {
        FileInputStream fis = null;
        try {
            fis = new FileInputStream(file);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
            return new JSONObject(new String(bos.toByteArray(), StandardCharsets.UTF_8));
        } catch (Exception ignored) {
            return null;
        } finally {
            if (fis != null) {
                try { fis.close(); } catch (Exception ignored) { }
            }
        }
    }

    private static void writeJsonAtomic(@NonNull File file, @NonNull JSONObject obj) {
        File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
        FileOutputStream fos = null;
        try {
            byte[] bytes = obj.toString().getBytes(StandardCharsets.UTF_8);
            fos = new FileOutputStream(tmp);
            fos.write(bytes);
            fos.flush();
            try { fos.getFD().sync(); } catch (Exception ignored) { }
            fos.close();
            fos = null;
            if (!tmp.renameTo(file)) {
                FileOutputStream direct = new FileOutputStream(file);
                try {
                    direct.write(bytes);
                    direct.flush();
                } finally {
                    direct.close();
                }
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        } catch (Exception ignored) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        } finally {
            if (fos != null) {
                try { fos.close(); } catch (Exception ignored) { }
            }
        }
    }

    private static Context appContext(@NonNull Context context) {
        Context app = context.getApplicationContext();
        return app != null ? app : context;
    }

    private static void assertBackgroundThread() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            throw new IllegalStateException("UsageRepository must only be called on a background thread");
        }
    }

    private static final class PackageFilters {
        final Set<String> excluded;
        final Set<String> launcherPkgs;

        PackageFilters(Set<String> excluded, Set<String> launcherPkgs) {
            this.excluded = excluded;
            this.launcherPkgs = launcherPkgs;
        }

        boolean isAllowed(String pkg) {
            if (pkg == null || pkg.isEmpty() || excluded.contains(pkg)) {
                return false;
            }
            return launcherPkgs.contains(pkg);
        }
    }

    private static final class UsageEventsResult {
        final Map<String, Long> totalsByPkg;
        final long dataSinceMillis;

        UsageEventsResult(Map<String, Long> totalsByPkg, long dataSinceMillis) {
            this.totalsByPkg = totalsByPkg;
            this.dataSinceMillis = dataSinceMillis;
        }
    }

    private static final class DailyMergeResult {
        final Map<String, Long> totalsByPkg;
        final long dataSinceMillis;

        DailyMergeResult(Map<String, Long> totalsByPkg, long dataSinceMillis) {
            this.totalsByPkg = totalsByPkg;
            this.dataSinceMillis = dataSinceMillis;
        }
    }
}