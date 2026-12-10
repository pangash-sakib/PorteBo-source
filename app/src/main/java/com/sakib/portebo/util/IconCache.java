package com.sakib.portebo.util;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;
import com.sakib.portebo.R;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class IconCache {
    private static final LruCache<String, Drawable> CACHE = new LruCache<>(256);
    private static final ExecutorService WORKER = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private IconCache() {}

    public static void load(Context context, String pkg, ImageView view) {
        if (context == null || pkg == null || view == null) return;
        view.setTag(pkg);
        Drawable cached = CACHE.get(pkg);
        if (cached != null) {
            view.setImageDrawable(cached);
            return;
        }
        view.setImageResource(R.drawable.ic_logo_porte);
        Context app = context.getApplicationContext();
        WORKER.execute(() -> {
            try {
                Drawable icon = CACHE.get(pkg);
                if (icon == null) {
                    icon = app.getPackageManager().getApplicationIcon(pkg);
                    CACHE.put(pkg, icon);
                }
                final Drawable finalIcon = icon;
                MAIN.post(() -> {
                    if (pkg.equals(view.getTag())) {
                        view.setImageDrawable(finalIcon);
                    }
                });
            } catch (Exception ignored) { }
        });
    }

    public static void preload(Context context, List<String> packages) {
        if (context == null || packages == null || packages.isEmpty()) return;
        Context app = context.getApplicationContext();
        int limit = Math.min(24, packages.size());
        for (int i = 0; i < limit; i++) {
            String pkg = packages.get(i);
            if (pkg == null || CACHE.get(pkg) != null) continue;
            WORKER.execute(() -> {
                if (CACHE.get(pkg) != null) return;
                try {
                    Drawable icon = app.getPackageManager().getApplicationIcon(pkg);
                    CACHE.put(pkg, icon);
                } catch (Exception ignored) { }
            });
        }
    }
}