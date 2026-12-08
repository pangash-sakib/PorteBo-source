package com.sakib.portebo.service;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import com.sakib.portebo.R;
import com.sakib.portebo.ui.LanguageManager;
import com.sakib.portebo.ui.MainActivity;
import com.sakib.portebo.ui.ThemePaletteManager;

public final class LockdownReminderNotificationHelper {
    public static final String CHANNEL_ID = "portebo_lockdown_reminders";
    public static final int DAILY_NOTIFICATION_ID = 8101;
    public static final int SCHEDULED_NOTIFICATION_BASE = 9100;
    private static final int SCHEDULED_NOTIFICATION_SLOTS = 64;
    private static final long TIMEOUT_MS = 5L * 60_000L;

    private LockdownReminderNotificationHelper() {
    }

    private static Context localizedContext(Context context) {
        Context appContext = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        return LanguageManager.wrap(appContext);
    }

    public static boolean canPostNotifications(Context context) {
        if (context == null) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled();
    }

    public static void createChannel(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            Context localized = localizedContext(context);
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    localized.getString(R.string.lockdown_reminder_channel_name),
                    NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription(localized.getString(R.string.lockdown_reminder_channel_desc));
            manager.createNotificationChannel(channel);
        }
    }

    public static void showReminder(
            Context context,
            int notificationId,
            boolean isDaily,
            String subject,
            long wallStartMillis,
            long remainingMs
    ) {
        if (!canPostNotifications(context)) return;
        Context appContext = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        createChannel(appContext);
        Context localized = localizedContext(appContext);

        String title = localized.getString(
                isDaily ? R.string.lockdown_reminder_daily_title : R.string.lockdown_reminder_scheduled_title
        );
        String body = (!isDaily && subject != null && !subject.trim().isEmpty())
                ? subject.trim()
                : localized.getString(R.string.lockdown_reminder_body);

        Intent launchIntent = new Intent(appContext, MainActivity.class);
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(
                appContext,
                notificationId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_logo_porte_glyph)
                .setContentTitle(title)
                .setContentText(body)
                .setColor(ThemePaletteManager.resolvePrimaryColor(appContext))
                .setWhen(wallStartMillis)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .setContentIntent(contentIntent)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            long timeoutMs = Math.max(10_000L, Math.min(TIMEOUT_MS, remainingMs));
            builder.setTimeoutAfter(timeoutMs);
        }

        try {
            NotificationManagerCompat.from(appContext).notify(notificationId, builder.build());
        } catch (SecurityException ignored) {
        }
    }

    public static void cancelDailyReminder(Context context) {
        if (context == null) return;
        NotificationManagerCompat.from(context).cancel(DAILY_NOTIFICATION_ID);
    }

    public static void cancelScheduledReminders(Context context) {
        if (context == null) return;
        NotificationManagerCompat nm = NotificationManagerCompat.from(context);
        for (int i = 0; i < SCHEDULED_NOTIFICATION_SLOTS; i++) {
            nm.cancel(SCHEDULED_NOTIFICATION_BASE + i);
        }
    }
}