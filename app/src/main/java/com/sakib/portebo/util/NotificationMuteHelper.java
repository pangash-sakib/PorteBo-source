package com.sakib.portebo.util;

import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import android.widget.Toast;
import androidx.core.app.NotificationManagerCompat;
import com.sakib.portebo.R;
import com.sakib.portebo.service.PorteBoNotificationListener;
import com.sakib.portebo.ui.LanguageManager;

public final class NotificationMuteHelper {
    private NotificationMuteHelper() { }

    public static boolean isNotificationAccessGranted(Context context) {
        if (context == null) return false;
        return NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.getPackageName());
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
                Context localized = LanguageManager.wrap(context);
                AppToast.error(
                        context,
                        AppToast.defaultTitle(localized, AppToast.Type.ERROR),
                        localized.getString(R.string.error_open_settings)
                );
            }
        }
    }

    public static void setMuted(Context context, String packageName, boolean muted) {
        if (context == null || packageName == null) return;
        Context localized = LanguageManager.wrap(context);
        if (!isNotificationAccessGranted(context)) {
            AppToast.warning(
                    context,
                    AppToast.defaultTitle(localized, AppToast.Type.WARNING),
                    localized.getString(R.string.mute_permission_required)
            );
            openNotificationAccessSettings(context);
            return;
        }
        if (muted) PorteBoNotificationListener.dismissMutedNow(context, packageName);
        String toastMsg = localized.getString(muted ? R.string.mute_app_muted_toast : R.string.mute_app_unmuted_toast);
        if (muted) {
            AppToast.success(context, AppToast.defaultTitle(localized, AppToast.Type.SUCCESS), toastMsg);
        } else {
            AppToast.info(context, AppToast.defaultTitle(localized, AppToast.Type.INFO), toastMsg);
        }
    }
}