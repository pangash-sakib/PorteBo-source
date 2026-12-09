package com.sakib.portebo;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import androidx.appcompat.app.AppCompatDelegate;
import com.sakib.portebo.data.AppTierManager;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.update.UpdateManager;
import com.sakib.portebo.update.UpdateNotificationManager;
import com.sakib.portebo.util.CrashLogger;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class PorteBoApp extends Application {
    private static PorteBoApp instance;
    private static final AtomicInteger STARTED_COUNT = new AtomicInteger(0);
    private static final AtomicInteger STOPPED_COUNT = new AtomicInteger(0);

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        CrashLogger.install(this);

        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) { }

            @Override
            public void onActivityStarted(Activity activity) {
                STARTED_COUNT.incrementAndGet();
            }

            @Override
            public void onActivityResumed(Activity activity) { }

            @Override
            public void onActivityPaused(Activity activity) { }

            @Override
            public void onActivityStopped(Activity activity) {
                STOPPED_COUNT.incrementAndGet();
            }

            @Override
            public void onActivitySaveInstanceState(Activity activity, Bundle outState) { }

            @Override
            public void onActivityDestroyed(Activity activity) { }
        });

        PrefsManager.init(this);
        UpdateNotificationManager.createChannel(this);
        AppCompatDelegate.setDefaultNightMode(
                PrefsManager.isDarkMode() ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);

        Executors.newSingleThreadExecutor().execute(() -> {
            AppTierManager.init(getApplicationContext());
            UpdateManager.init(getApplicationContext());
        });
    }

    public static boolean isAppVisible() {
        return STARTED_COUNT.get() - STOPPED_COUNT.get() > 0;
    }

    public static PorteBoApp getInstance() { return instance; }
}