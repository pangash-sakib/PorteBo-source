package com.sakib.portebo.update;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.sakib.portebo.R;
import com.sakib.portebo.ui.LanguageManager;
import com.sakib.portebo.ui.MainActivity;
import com.sakib.portebo.ui.ThemePaletteManager;

public final class UpdateNotificationManager {

    private static final String CHANNEL_ID = "portebo_update_progress_v3";
    private static final int NOTIFICATION_ID = 777;
    private static final int INSTALL_PENDING_REQUEST_CODE = 778;

    private UpdateNotificationManager() {
    }

    public static boolean areNotificationsEnabled(Context context) {
        return context != null && NotificationManagerCompat.from(context).areNotificationsEnabled();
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

    public static void hide(Context context) {
        if (context == null) return;
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID);
    }
}