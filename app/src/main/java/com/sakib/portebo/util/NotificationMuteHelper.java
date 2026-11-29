package com.sakib.portebo.util;

import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import android.widget.Toast;
import androidx.core.app.NotificationManagerCompat;
import com.sakib.portebo.service.PorteBoNotificationListener;
import com.sakib.portebo.ui.LanguageManager;

public final class NotificationMuteHelper {
    private NotificationMuteHelper() { }

    public static boolean isNotificationAccessGranted(Context context) {
        if (context == null) return false;
        return NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.getPackageName());
    }

    public static boolean isDndAccessGranted(Context context) {
        return isNotificationAccessGranted(context);
    }

    public static void openNotificationAccessSettings(Context context) {
        if (context == null) return;
        try {
            Intent intent = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Exception e) {
            try {
                Intent fallback = new Intent(Settings.ACTION_SETTINGS);
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(fallback);
            } catch (Exception ignored) {
                Toast.makeText(context,
                        LanguageManager.text(context, "Could not open Settings.", "সেটিংস খোলা যায়নি।"),
                        Toast.LENGTH_SHORT).show();
            }
        }
    }

    public static void openDndSettings(Context context) { openNotificationAccessSettings(context); }

    public static void setMuted(Context context, String packageName, boolean muted) {
        if (context == null || packageName == null) return;
        if (!isNotificationAccessGranted(context)) {
            Toast.makeText(context,
                    LanguageManager.text(context,
                            "Enable Notification Access for Porte Bo! to mute apps automatically.",
                            "Notification মিউট করতে Porte Bo!-এর Notification Access অন করো।"),
                    Toast.LENGTH_LONG).show();
            openNotificationAccessSettings(context);
            return;
        }
        if (muted) PorteBoNotificationListener.dismissMutedNow(context, packageName);
        Toast.makeText(context,
                muted
                        ? LanguageManager.text(context, "Notifications muted for this app.", "এই App-এর Notification মিউট হয়েছে।")
                        : LanguageManager.text(context, "Notifications unmuted.", "Notification আবার চালু হয়েছে।"),
                Toast.LENGTH_SHORT).show();
    }
}