package com.sakib.portebo;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import androidx.appcompat.app.AppCompatDelegate;
import com.sakib.portebo.data.AppTierManager;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.update.UpdateManager;
import com.sakib.portebo.update.UpdateNotificationManager;
import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class PorteBoApp extends Application {
    private static PorteBoApp instance;
    private static final long MAX_CRASH_LOG_BYTES = 32 * 1024;
    private static final AtomicInteger STARTED_COUNT = new AtomicInteger(0);
    private static final AtomicInteger STOPPED_COUNT = new AtomicInteger(0);

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        final Thread.UncaughtExceptionHandler defaultHandler = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                File crashFile = new File(getFilesDir(), "last_crash.txt");
                if (crashFile.exists() && crashFile.length() > MAX_CRASH_LOG_BYTES) crashFile.delete();
                StringWriter sw = new StringWriter();
                throwable.printStackTrace(new PrintWriter(sw));
                String timestamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
                String crashLog = "=== Crash Report (" + timestamp + ") ===\n"
                        + "Thread: " + thread.getName() + " (id " + thread.getId() + ")\n"
                        + "Exception: " + throwable.getClass().getName() + "\n"
                        + "Message: " + throwable.getMessage() + "\n\nStack Trace:\n" + sw + "\n";
                FileWriter writer = new FileWriter(crashFile, false);
                writer.write(crashLog);
                writer.close();
            } catch (Exception ignored) { }
            if (defaultHandler != null) defaultHandler.uncaughtException(thread, throwable);
        });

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