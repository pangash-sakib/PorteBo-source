package com.sakib.portebo.service;

import android.content.ComponentName;
import android.content.Context;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import com.sakib.portebo.data.AppTierManager;
import com.sakib.portebo.model.AppItem;

public class PorteBoNotificationListener extends NotificationListenerService {
    private static volatile PorteBoNotificationListener instance;

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        instance = this;
        AppTierManager.init(getApplicationContext());
        cancelAllMutedNotifications();
    }

    @Override
    public void onListenerDisconnected() {
        if (instance == this) instance = null;
        super.onListenerDisconnected();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null || sbn.getPackageName() == null) return;
        String pkg = sbn.getPackageName();
        if (pkg.equals(getPackageName())) return;
        AppTierManager.init(getApplicationContext());
        AppItem item = AppTierManager.getApp(pkg);
        if (item != null && item.isMuted()) {
            try { cancelNotification(sbn.getKey()); } catch (Exception ignored) { }
        }
    }

    private void cancelAllMutedNotifications() {
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active == null) return;
            for (StatusBarNotification sbn : active) {
                if (sbn == null) continue;
                AppItem item = AppTierManager.getApp(sbn.getPackageName());
                if (item != null && item.isMuted()) cancelNotification(sbn.getKey());
            }
        } catch (Exception ignored) { }
    }

    public static void dismissMutedNow(Context context, String packageName) {
        PorteBoNotificationListener service = instance;
        if (service == null || packageName == null) return;
        try {
            StatusBarNotification[] active = service.getActiveNotifications();
            if (active == null) return;
            for (StatusBarNotification sbn : active) {
                if (sbn != null && packageName.equals(sbn.getPackageName())) {
                    service.cancelNotification(sbn.getKey());
                }
            }
        } catch (Exception ignored) { }
    }

    public static ComponentName getComponentName(Context context) {
        return new ComponentName(context, PorteBoNotificationListener.class);
    }
}