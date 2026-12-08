package com.sakib.portebo.update;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import com.sakib.portebo.R;
import com.sakib.portebo.ui.LanguageManager;
import com.sakib.portebo.ui.MainActivity;
import com.sakib.portebo.ui.NotificationsActivity;
import com.sakib.portebo.ui.ThemePaletteManager;
import com.sakib.portebo.util.BengaliDateFormat;

public final class UpdateNotificationManager {

    private static final String CHANNEL_ID = "portebo_update_progress_v3";
    private static final String UPDATES_CHANNEL_ID = "portebo_updates";
    private static final String SETUP_CHANNEL_ID = "portebo_setup_reminders";
    private static final int NOTIFICATION_ID = 777;
    private static final int INSTALL_PENDING_REQUEST_CODE = 778;
    private static final int NEW_VERSION_NOTIFICATION_ID = 780;
    private static final int UPDATED_NOTIFICATION_ID = 781;
    private static final int SETUP_REMINDER_NOTIFICATION_ID = 782;
    private static final int NEW_VERSION_REQUEST_CODE = 783;
    private static final int SETUP_REMINDER_REQUEST_CODE = 784;
    private static final int UPDATED_REQUEST_CODE = 785;

    private UpdateNotificationManager() {
    }

    private static Context localizedContext(Context context) {
        Context appContext = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        return LanguageManager.wrap(appContext);
    }

    public static boolean areNotificationsEnabled(Context context) {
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
        try {
            manager.deleteNotificationChannel("update_channel_id");
            manager.deleteNotificationChannel("portebo_update_channel");
        } catch (Exception ignored) {
        }
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            boolean bn = LanguageManager.BANGLA.equals(LanguageManager.getLanguage(context));
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    bn ? "App Update প্রোগ্রেস" : "App Updates",
                    NotificationManager.IMPORTANCE_DEFAULT
            );
            channel.setDescription(bn
                    ? "App Update ডাউনলোড ও ইনস্টল প্রোগ্রেস দেখায়"
                    : "Shows update download and installation progress");
            channel.setSound(null, null);
            channel.enableVibration(false);
            channel.setShowBadge(false);
            manager.createNotificationChannel(channel);
        }
        createUpdatesChannel(context);
        createSetupReminderChannel(context);
    }

    public static void createUpdatesChannel(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;
        if (manager.getNotificationChannel(UPDATES_CHANNEL_ID) == null) {
            Context localized = localizedContext(context);
            NotificationChannel channel = new NotificationChannel(
                    UPDATES_CHANNEL_ID,
                    localized.getString(R.string.update_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT
            );
            channel.setDescription(localized.getString(R.string.update_channel_desc));
            manager.createNotificationChannel(channel);
        }
    }

    public static void createSetupReminderChannel(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;
        if (manager.getNotificationChannel(SETUP_CHANNEL_ID) == null) {
            Context localized = localizedContext(context);
            NotificationChannel channel = new NotificationChannel(
                    SETUP_CHANNEL_ID,
                    localized.getString(R.string.setup_reminder_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT
            );
            channel.setDescription(localized.getString(R.string.setup_reminder_channel_desc));
            manager.createNotificationChannel(channel);
        }
    }

    public static void showProgress(Context context, int progress, int max, String stage, String eta) {
        if (context == null || !areNotificationsEnabled(context)) return;
        createChannel(context);
        boolean bn = LanguageManager.BANGLA.equals(LanguageManager.getLanguage(context));
        Intent intent = new Intent(context, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        int accent = ThemePaletteManager.resolvePrimaryColor(context);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_logo_porte_glyph)
                .setContentTitle(bn ? "Porte Bo! আপডেট" : "Porte Bo! Update")
                .setContentText(stage)
                .setColor(accent)
                .setProgress(max, progress, max <= 0)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setContentIntent(pendingIntent)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT);

        if (eta != null && !eta.trim().isEmpty()) {
            builder.setSubText(eta);
        }

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build());
        } catch (SecurityException ignored) {
        }
    }

    public static void showInstallReady(Context context, Intent installIntent) {
        if (context == null || installIntent == null || !areNotificationsEnabled(context)) return;
        createChannel(context);
        boolean bn = LanguageManager.BANGLA.equals(LanguageManager.getLanguage(context));
        PendingIntent pendingIntent = PendingIntent.getActivity(
                context,
                INSTALL_PENDING_REQUEST_CODE,
                installIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        int accent = ThemePaletteManager.resolvePrimaryColor(context);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_logo_porte_glyph)
                .setContentTitle(bn ? "Update ইনস্টলের জন্য প্রস্তুত" : "Update ready to install")
                .setContentText(bn ? "ইনস্টলার খুলতে এখানে ট্যাপ করো" : "Tap to open the installer")
                .setColor(accent)
                .setProgress(0, 0, false)
                .setOngoing(false)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .setPriority(NotificationCompat.PRIORITY_HIGH);

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build());
        } catch (SecurityException ignored) {
        }
    }

    public static void showError(Context context, String error) {
        if (context == null || !areNotificationsEnabled(context)) return;
        createChannel(context);
        boolean bn = LanguageManager.BANGLA.equals(LanguageManager.getLanguage(context));
        int redColor = ContextCompat.getColor(context, R.color.tier_blacklist);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_logo_porte_glyph)
                .setContentTitle(bn ? "Update হয়নি" : "Update Failed")
                .setContentText(error)
                .setColor(redColor)
                .setProgress(0, 0, false)
                .setOngoing(false)
                .setAutoCancel(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT);

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build());
        } catch (SecurityException ignored) {
        }
    }

    public static void showInstalling(Context context) {
        if (context == null || !areNotificationsEnabled(context)) return;
        createChannel(context);
        boolean bn = LanguageManager.BANGLA.equals(LanguageManager.getLanguage(context));
        int greenColor = ContextCompat.getColor(context, R.color.tier_whitelist);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_logo_porte_glyph)
                .setContentTitle(bn ? "Update ইনস্টল হচ্ছে" : "Installing Update")
                .setContentText(bn ? "Installer ওপেন হয়েছে…" : "Installer opened…")
                .setColor(greenColor)
                .setProgress(100, 100, false)
                .setOngoing(false)
                .setAutoCancel(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT);

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build());
        } catch (SecurityException ignored) {
        }
    }

    public static boolean showNewVersionAvailable(Context context, String version) {
        if (context == null || !areNotificationsEnabled(context)) return false;
        Context appContext = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        createUpdatesChannel(appContext);
        String cleanVer = version == null ? "" : version.trim().replaceFirst("^[vV]", "");
        if (cleanVer.isEmpty()) return false;

        Context localized = localizedContext(appContext);
        String displayVer = BengaliDateFormat.digits(appContext, cleanVer);
        Intent intent = new Intent(appContext, NotificationsActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                appContext,
                NEW_VERSION_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(appContext, UPDATES_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_logo_porte_glyph)
                .setContentTitle(localized.getString(R.string.update_available_notif_title, displayVer))
                .setContentText(localized.getString(R.string.update_available_notif_body))
                .setSubText(localized.getString(R.string.update_available_notif_subtext))
                .setColor(ThemePaletteManager.resolvePrimaryColor(appContext))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(pendingIntent)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT);

        try {
            NotificationManagerCompat.from(appContext).notify(NEW_VERSION_NOTIFICATION_ID, builder.build());
            return true;
        } catch (SecurityException ignored) {
            return false;
        }
    }

    public static void showUpdatedSuccess(Context context, String version) {
        if (context == null || !areNotificationsEnabled(context)) return;
        Context appContext = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        createUpdatesChannel(appContext);
        String cleanVer = version == null ? "" : version.trim().replaceFirst("^[vV]", "");
        if (cleanVer.isEmpty()) {
            cleanVer = UpdateManager.getCurrentVersionName(appContext).replaceFirst("^[vV]", "");
        }

        Context localized = localizedContext(appContext);
        String displayVer = BengaliDateFormat.digits(appContext, cleanVer);
        Intent intent = new Intent(appContext, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                appContext,
                UPDATED_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(appContext, UPDATES_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_logo_porte_glyph)
                .setContentTitle(localized.getString(R.string.update_installed_notif_title, displayVer))
                .setContentText(localized.getString(R.string.update_installed_notif_body))
                .setColor(ThemePaletteManager.resolvePrimaryColor(appContext))
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT);

        try {
            NotificationManagerCompat.from(appContext).notify(UPDATED_NOTIFICATION_ID, builder.build());
        } catch (SecurityException ignored) {
        }
    }

    public static void showSetupReminder(Context context) {
        if (context == null || !areNotificationsEnabled(context)) return;
        Context appContext = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        createSetupReminderChannel(appContext);
        Context localized = localizedContext(appContext);

        Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                appContext,
                SETUP_REMINDER_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(appContext, SETUP_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_logo_porte_glyph)
                .setContentTitle(localized.getString(R.string.setup_reminder_notif_title))
                .setContentText(localized.getString(R.string.setup_reminder_notif_body))
                .setStyle(new NotificationCompat.BigTextStyle().bigText(
                        localized.getString(R.string.setup_reminder_notif_body)))
                .setColor(ThemePaletteManager.resolvePrimaryColor(appContext))
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT);

        try {
            NotificationManagerCompat.from(appContext).notify(SETUP_REMINDER_NOTIFICATION_ID, builder.build());
        } catch (SecurityException ignored) {
        }
    }

    public static void hide(Context context) {
        if (context == null) return;
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID);
    }
}