package com.sakib.portebo.data;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.LocaleList;
import android.os.Looper;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.WorkerThread;
import com.sakib.portebo.R;
import com.sakib.portebo.model.AppItem;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

public final class AppCategories {
    private static final String ASSET_FILE = "app_categories.json";
    private static final int RESOLVER_VERSION = 2;
    private static final String PREFS_NAME = "portebo_app_categories";
    private static final String KEY_CACHE_JSON = "cache_json";
    private static final String KEY_RULES_HASH = "rules_hash";
    private static final String KEY_SDK_INT = "sdk_int";
    private static final String EXPORT_DIR = "reports";
    private static final String EXPORT_FILE_NAME = "portebo-app-categories.txt";

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final Object LOCK = new Object();

    private static RuleSet loadedRules;
    private static boolean diskCacheLoaded;
    private static volatile boolean invalidated;
    private static final Map<String, CacheEntry> cache = new HashMap<>();

    public enum Category {
        SOCIAL("social", R.string.app_cat_social),
        MESSAGING("messaging", R.string.app_cat_messaging),
        VIDEO("video", R.string.app_cat_video),
        GAMES("games", R.string.app_cat_games),
        BROWSER("browser", R.string.app_cat_browser),
        AI("ai", R.string.app_cat_ai),
        AUDIO("audio", R.string.app_cat_audio),
        SHOPPING("shopping", R.string.app_cat_shopping),
        NEWS("news", R.string.app_cat_news),
        PRODUCTIVITY("productivity", R.string.app_cat_productivity),
        EDUCATION("education", R.string.app_cat_education),
        FINANCE("finance", R.string.app_cat_finance),
        MAPS("maps", R.string.app_cat_maps),
        TOOLS("tools", R.string.app_cat_tools),
        SYSTEM("system", R.string.app_cat_system),
        OTHERS("others", R.string.app_cat_others);

        public final String key;
        @StringRes
        public final int labelRes;

        Category(String key, @StringRes int labelRes) {
            this.key = key;
            this.labelRes = labelRes;
        }

        public String label(@NonNull Context context) {
            return context.getString(labelRes);
        }

        @NonNull
        public static Category fromKey(@Nullable String key) {
            if (key == null) return OTHERS;
            String normalized = key.trim().toLowerCase(Locale.ROOT);
            for (Category c : values()) {
                if (c.key.equals(normalized)) return c;
            }
            return OTHERS;
        }
    }

    public static final class Result {
        @NonNull public final Category category;
        @NonNull public final String rule;

        Result(@NonNull Category category, @NonNull String rule) {
            this.category = category;
            this.rule = rule;
        }
    }

    public interface ReportCallback {
        void onReady(@NonNull String reportText);
    }

    public interface ExportCallback {
        void onReady(@Nullable File exportFile);
    }

    private static final class CacheEntry {
        final Category category;
        final String rule;
        final long lastUpdateTime;

        CacheEntry(Category category, String rule, long lastUpdateTime) {
            this.category = category;
            this.rule = rule;
            this.lastUpdateTime = lastUpdateTime;
        }
    }

    private static final class PrefixRule {
        final String prefix;
        final Category category;

        PrefixRule(String prefix, Category category) {
            this.prefix = prefix;
            this.category = category;
        }
    }

    private static final class RuleSet {
        final int version;
        final String hash;
        final Map<String, Category> exact;
        final List<PrefixRule> prefixes;

        RuleSet(int version, String hash, Map<String, Category> exact, List<PrefixRule> prefixes) {
            this.version = version;
            this.hash = hash;
            this.exact = exact;
            this.prefixes = prefixes;
        }
    }

    private AppCategories() {}

    @Nullable
    public static Category getCachedCategoryIfReady(@NonNull String pkg) {
        synchronized (LOCK) {
            if (!diskCacheLoaded || invalidated) {
                return null;
            }
            CacheEntry entry = cache.get(pkg);
            return entry != null ? entry.category : null;
        }
    }

    public static void invalidate(@Nullable Context context) {
        synchronized (LOCK) {
            cache.clear();
            diskCacheLoaded = false;
            invalidated = true;
        }
        if (context != null) {
            Context appCtx = context.getApplicationContext() != null ? context.getApplicationContext() : context;
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .remove(KEY_CACHE_JSON)
                    .apply();
        }
    }

    @WorkerThread
    @NonNull
    public static Map<String, Result> resolveAll(@NonNull Context context, @NonNull List<AppItem> apps) {
        Context appCtx = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        PackageManager pm = appCtx.getPackageManager();
        RuleSet rules;
        boolean forceRecompute;
        synchronized (LOCK) {
            rules = ensureRulesLoaded(appCtx);
            forceRecompute = invalidated;
            ensureDiskCacheLoaded(appCtx, rules.hash);
            if (forceRecompute) {
                cache.clear();
                invalidated = false;
            }
        }

        Set<String> presentPkgs = new HashSet<>(apps.size());
        List<AppItem> stale = new ArrayList<>();
        Map<String, Long> updateTimes = new HashMap<>(apps.size());
        Map<String, Result> out = new HashMap<>(apps.size());

        synchronized (LOCK) {
            for (AppItem item : apps) {
                String pkg = item.getPackageName();
                presentPkgs.add(pkg);
                long lastUpdate = getLastUpdateTime(pm, pkg);
                updateTimes.put(pkg, lastUpdate);
                CacheEntry entry = cache.get(pkg);
                if (!forceRecompute && entry != null && entry.lastUpdateTime == lastUpdate) {
                    out.put(pkg, new Result(entry.category, entry.rule));
                } else {
                    stale.add(item);
                }
            }
        }

        boolean cacheChanged = forceRecompute;
        if (!stale.isEmpty()) {
            Set<String> browserPkgs = queryBrowserPackages(pm);
            synchronized (LOCK) {
                for (AppItem item : stale) {
                    String pkg = item.getPackageName();
                    Result res = classifyPackage(pm, pkg, rules, browserPkgs);
                    long lastUpdate = updateTimes.containsKey(pkg) ? updateTimes.get(pkg) : 0L;
                    cache.put(pkg, new CacheEntry(res.category, res.rule, lastUpdate));
                    out.put(pkg, res);
                }
                cacheChanged = true;
            }
        }

        synchronized (LOCK) {
            int before = cache.size();
            cache.keySet().retainAll(presentPkgs);
            if (cache.size() != before) {
                cacheChanged = true;
            }
            if (cacheChanged) {
                saveDiskCache(appCtx, rules.hash);
            }
        }

        return out;
    }

    public static void buildReportAsync(@NonNull Context context, @NonNull ReportCallback callback) {
        final Context appCtx = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        AppTierManager.getAllAppsAsync(appCtx, apps -> WORKER.execute(() -> {
            RuleSet rules;
            synchronized (LOCK) {
                rules = ensureRulesLoaded(appCtx);
            }
            Map<String, Result> resolved = resolveAll(appCtx, apps);
            Context enCtx = englishContext(appCtx);

            List<AppItem> sorted = new ArrayList<>(apps);
            Collections.sort(sorted, (a, b) -> {
                Result ra = resolved.get(a.getPackageName());
                Result rb = resolved.get(b.getPackageName());
                Category ca = ra != null ? ra.category : Category.OTHERS;
                Category cb = rb != null ? rb.category : Category.OTHERS;
                int catCmp = Integer.compare(ca.ordinal(), cb.ordinal());
                if (catCmp != 0) return catCmp;
                String na = a.getName() == null ? "" : a.getName();
                String nb = b.getName() == null ? "" : b.getName();
                int nameCmp = na.compareToIgnoreCase(nb);
                if (nameCmp != 0) return nameCmp;
                return a.getPackageName().compareTo(b.getPackageName());
            });

            EnumMap<Category, Integer> counts = new EnumMap<>(Category.class);
            for (AppItem item : sorted) {
                Result r = resolved.get(item.getPackageName());
                Category cat = r != null ? r.category : Category.OTHERS;
                Integer prev = counts.get(cat);
                counts.put(cat, prev == null ? 1 : prev + 1);
            }

            StringBuilder sb = new StringBuilder(sorted.size() * 96 + 512);
            String stamp = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date());
            sb.append("PorteBo App Categories Report\n");
            sb.append("Generated: ").append(stamp).append('\n');
            sb.append("Total apps: ").append(sorted.size()).append('\n');
            sb.append("Rules version: ").append(rules.version).append('\n');
            sb.append("Rules hash: ").append(rules.hash).append('\n');
            sb.append("Android SDK: ").append(Build.VERSION.SDK_INT).append('\n');
            sb.append('\n');
            sb.append("Summary\n");
            sb.append("-------\n");
            for (Category c : Category.values()) {
                Integer count = counts.get(c);
                if (count != null && count > 0) {
                    sb.append(c.label(enCtx)).append(" (").append(c.key).append("): ").append(count).append('\n');
                }
            }
            sb.append('\n');
            sb.append("Apps\n");
            sb.append("----\n");
            for (AppItem item : sorted) {
                String pkg = item.getPackageName();
                Result r = resolved.get(pkg);
                Category cat = r != null ? r.category : Category.OTHERS;
                String rule = r != null ? r.rule : "default:others";
                String name = item.getName() == null ? pkg : item.getName();
                sb.append(name).append('\n');
                sb.append("  pkg: ").append(pkg).append('\n');
                sb.append("  category: ").append(cat.label(enCtx)).append(" (").append(cat.key).append(")\n");
                sb.append("  rule: ").append(rule);
                if (isWeakRule(rule)) {
                    sb.append(" [weak]");
                }
                sb.append('\n');
            }

            final String text = sb.toString();
            MAIN_HANDLER.post(() -> callback.onReady(text));
        }));
    }

    public static void exportReportTempFileAsync(
            @NonNull Context context,
            @NonNull String reportText,
            @NonNull ExportCallback callback
    ) {
        final Context appCtx = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        WORKER.execute(() -> {
            File outFile = null;
            try {
                File cacheDir = appCtx.getCacheDir();
                if (cacheDir != null) {
                    File exportDir = new File(cacheDir, EXPORT_DIR);
                    if (exportDir.exists() || exportDir.mkdirs()) {
                        File candidate = new File(exportDir, EXPORT_FILE_NAME);
                        try (FileOutputStream fos = new FileOutputStream(candidate, false)) {
                            fos.write(reportText.getBytes(StandardCharsets.UTF_8));
                            fos.flush();
                        }
                        outFile = candidate;
                    }
                }
            } catch (Exception ignored) {
                outFile = null;
            }
            final File result = outFile;
            MAIN_HANDLER.post(() -> callback.onReady(result));
        });
    }

    private static boolean isWeakRule(@NonNull String rule) {
        return rule.startsWith("app_info:");
    }

    private static Result classifyPackage(
            PackageManager pm,
            String pkg,
            RuleSet rules,
            Set<String> browserPkgs
    ) {
        ApplicationInfo ai = null;
        try {
            ai = pm.getApplicationInfo(pkg, 0);
        } catch (Exception ignored) { }

        // (a) system / preinstalled updated-system apps (cannot be uninstalled)
        if (ai != null) {
            if ((ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0) {
                return new Result(Category.SYSTEM, "flag:FLAG_UPDATED_SYSTEM_APP");
            }
            if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0) {
                return new Result(Category.SYSTEM, "flag:FLAG_SYSTEM");
            }
        }

        // (b) rules from assets/app_categories.json (exact package, then longest prefix)
        Category exactCat = rules.exact.get(pkg);
        if (exactCat != null) {
            return new Result(exactCat, "json:exact:" + pkg);
        }
        for (PrefixRule pr : rules.prefixes) {
            if (pkg.startsWith(pr.prefix)) {
                return new Result(pr.category, "json:prefix:" + pr.prefix);
            }
        }

        // (c) browsers via resolving a browsable http intent
        if (browserPkgs.contains(pkg)) {
            return new Result(Category.BROWSER, "intent:http_browsable");
        }

        // (d) ApplicationInfo.category (API 26+; legacy FLAG_IS_GAME on API 24-25), weakest signal
        if (ai != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                switch (ai.category) {
                    case ApplicationInfo.CATEGORY_GAME:
                        return new Result(Category.GAMES, "app_info:CATEGORY_GAME");
                    case ApplicationInfo.CATEGORY_AUDIO:
                        return new Result(Category.AUDIO, "app_info:CATEGORY_AUDIO");
                    case ApplicationInfo.CATEGORY_VIDEO:
                        return new Result(Category.VIDEO, "app_info:CATEGORY_VIDEO");
                    case ApplicationInfo.CATEGORY_IMAGE:
                        return new Result(Category.TOOLS, "app_info:CATEGORY_IMAGE");
                    case ApplicationInfo.CATEGORY_SOCIAL:
                        return new Result(Category.SOCIAL, "app_info:CATEGORY_SOCIAL");
                    case ApplicationInfo.CATEGORY_NEWS:
                        return new Result(Category.NEWS, "app_info:CATEGORY_NEWS");
                    case ApplicationInfo.CATEGORY_MAPS:
                        return new Result(Category.MAPS, "app_info:CATEGORY_MAPS");
                    case ApplicationInfo.CATEGORY_PRODUCTIVITY:
                        return new Result(Category.PRODUCTIVITY, "app_info:CATEGORY_PRODUCTIVITY");
                    default:
                        break;
                }
            } else if ((ai.flags & ApplicationInfo.FLAG_IS_GAME) != 0) {
                return new Result(Category.GAMES, "app_info:FLAG_IS_GAME");
            }
        }

        // (e) fallback
        return new Result(Category.OTHERS, "default:others");
    }

    private static Set<String> queryBrowserPackages(PackageManager pm) {
        Set<String> out = new HashSet<>();
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com"));
            intent.addCategory(Intent.CATEGORY_BROWSABLE);
            int flags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PackageManager.MATCH_ALL : 0;
            List<ResolveInfo> resolved = pm.queryIntentActivities(intent, flags);
            if (resolved != null) {
                for (ResolveInfo ri : resolved) {
                    if (ri != null && ri.activityInfo != null && ri.activityInfo.packageName != null) {
                        out.add(ri.activityInfo.packageName);
                    }
                }
            }
        } catch (Exception ignored) { }
        return out;
    }

    private static long getLastUpdateTime(PackageManager pm, String pkg) {
        try {
            PackageInfo pi = pm.getPackageInfo(pkg, 0);
            return pi != null ? pi.lastUpdateTime : 0L;
        } catch (Exception ignored) {
            return 0L;
        }
    }

    private static RuleSet ensureRulesLoaded(Context appCtx) {
        if (loadedRules != null) return loadedRules;
        int version = 0;
        Map<String, Category> exact = new HashMap<>();
        List<PrefixRule> prefixes = new ArrayList<>();
        String raw = "";
        try (InputStream in = appCtx.getAssets().open(ASSET_FILE);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
            raw = new String(bos.toByteArray(), StandardCharsets.UTF_8);
            JSONObject root = new JSONObject(raw);
            version = root.optInt("version", 1);
            JSONObject exactObj = root.optJSONObject("exact");
            if (exactObj != null) {
                Iterator<String> keys = exactObj.keys();
                while (keys.hasNext()) {
                    String pkg = keys.next();
                    Category cat = Category.fromKey(exactObj.optString(pkg, "others"));
                    exact.put(pkg, cat);
                }
            }
            JSONObject prefixObj = root.optJSONObject("prefixes");
            if (prefixObj != null) {
                Iterator<String> keys = prefixObj.keys();
                while (keys.hasNext()) {
                    String prefix = keys.next();
                    Category cat = Category.fromKey(prefixObj.optString(prefix, "others"));
                    prefixes.add(new PrefixRule(prefix, cat));
                }
            }
            Collections.sort(prefixes, (a, b) -> Integer.compare(b.prefix.length(), a.prefix.length()));
        } catch (Exception ignored) { }
        loadedRules = new RuleSet(version, fnv1aHex(raw) + ":r" + RESOLVER_VERSION, exact, prefixes);
        return loadedRules;
    }

    private static void ensureDiskCacheLoaded(Context appCtx, String rulesHash) {
        if (diskCacheLoaded) return;
        diskCacheLoaded = true;
        cache.clear();
        SharedPreferences sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String savedHash = sp.getString(KEY_RULES_HASH, null);
        int savedSdk = sp.getInt(KEY_SDK_INT, -1);
        if (!rulesHash.equals(savedHash) || savedSdk != Build.VERSION.SDK_INT) {
            return;
        }
        String json = sp.getString(KEY_CACHE_JSON, null);
        if (json == null || json.isEmpty()) return;
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String pkg = o.optString("p", "");
                if (pkg.isEmpty()) continue;
                Category cat = Category.fromKey(o.optString("c", "others"));
                String rule = o.optString("r", "default:others");
                long upd = o.optLong("u", 0L);
                cache.put(pkg, new CacheEntry(cat, rule, upd));
            }
        } catch (Exception ignored) {
            cache.clear();
        }
    }

    private static void saveDiskCache(Context appCtx, String rulesHash) {
        try {
            JSONArray arr = new JSONArray();
            for (Map.Entry<String, CacheEntry> e : cache.entrySet()) {
                JSONObject o = new JSONObject();
                o.put("p", e.getKey());
                o.put("c", e.getValue().category.key);
                o.put("r", e.getValue().rule);
                o.put("u", e.getValue().lastUpdateTime);
                arr.put(o);
            }
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_RULES_HASH, rulesHash)
                    .putInt(KEY_SDK_INT, Build.VERSION.SDK_INT)
                    .putString(KEY_CACHE_JSON, arr.toString())
                    .apply();
        } catch (Exception ignored) { }
    }

    private static Context englishContext(Context context) {
        Configuration configuration = new Configuration(context.getResources().getConfiguration());
        if (Build.VERSION.SDK_INT >= 24) {
            configuration.setLocales(new LocaleList(Locale.ENGLISH));
        } else {
            configuration.locale = Locale.ENGLISH;
        }
        configuration.setLayoutDirection(Locale.ENGLISH);
        return context.createConfigurationContext(configuration);
    }

    private static String fnv1aHex(String s) {
        long hash = 0xcbf29ce484222325L;
        byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
        for (byte b : bytes) {
            hash ^= (b & 0xff);
            hash *= 0x100000001b3L;
        }
        return Long.toHexString(hash);
    }
}