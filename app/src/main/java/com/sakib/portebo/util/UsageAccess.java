package com.sakib.portebo.util;

import android.Manifest;
import android.app.Activity;
import android.app.AppOpsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Process;
import android.provider.Settings;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.concurrent.CopyOnWriteArraySet;

public final class UsageAccess {

    public interface Listener {
        void onUsageAccessChanged(boolean granted);
    }

    private static final CopyOnWriteArraySet<Listener> LISTENERS = new CopyOnWriteArraySet<>();
    private static volatile Boolean lastKnownGranted = null;

    private UsageAccess() {
    }

    public static void addListener(@NonNull Listener listener) {
        LISTENERS.add(listener);
    }

    public static void removeListener(@NonNull Listener listener) {
        LISTENERS.remove(listener);
    }

    public static boolean isGranted(@Nullable Context context) {
        if (context == null) {
            return false;
        }
        Context app = context.getApplicationContext();
        if (app == null) {
            app = context;
        }
        try {
            AppOpsManager appOps = (AppOpsManager) app.getSystemService(Context.APP_OPS_SERVICE);
            if (appOps == null) {
                return false;
            }
            int mode;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                mode = appOps.unsafeCheckOpNoThrow(
                        AppOpsManager.OPSTR_GET_USAGE_STATS,
                        Process.myUid(),
                        app.getPackageName()
                );
            } else {
                mode = appOps.checkOpNoThrow(
                        AppOpsManager.OPSTR_GET_USAGE_STATS,
                        Process.myUid(),
                        app.getPackageName()
                );
            }
            if (mode == AppOpsManager.MODE_DEFAULT) {
                return app.checkCallingOrSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS)
                        == PackageManager.PERMISSION_GRANTED;
            }
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Re-checks current permission state (e.g., from onResume after returning from Settings)
     * and notifies registered listeners if it changed.
     */
    public static boolean recheck(@Nullable Context context) {
        boolean granted = isGranted(context);
        Boolean prev = lastKnownGranted;
        lastKnownGranted = granted;
        if (prev == null || prev.booleanValue() != granted) {
            for (Listener listener : LISTENERS) {
                listener.onUsageAccessChanged(granted);
            }
        }
        return granted;
    }

    /**
     * Opens Usage Access settings, trying the app-specific package: URI first
     * and falling back to the general list if the device rejects it.
     */
    public static boolean openSettings(@Nullable Context context) {
        if (context == null) {
            return false;
        }
        boolean addNewTask = !(context instanceof Activity);
        try {
            Intent withPackage = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
            withPackage.setData(Uri.parse("package:" + context.getPackageName()));
            if (addNewTask) {
                withPackage.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            context.startActivity(withPackage);
            return true;
        } catch (RuntimeException ignored) {
        }
        try {
            Intent fallback = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
            if (addNewTask) {
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            context.startActivity(fallback);
            return true;
        } catch (RuntimeException ignored) {
            return false;
        }
    }
}