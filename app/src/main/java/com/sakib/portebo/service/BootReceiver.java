package com.sakib.portebo.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import com.sakib.portebo.data.AppTierManager;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.lockdown.LockdownManager;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (c == null || i == null || i.getAction() == null) return;
        PrefsManager.init(c);
        long trustedNow = PrefsManager.syncClockAndGetTrustedNow(c);
        String a = i.getAction();

        if (Intent.ACTION_BOOT_COMPLETED.equals(a)
                || "android.intent.action.QUICKBOOT_POWERON".equals(a)) {
            LockdownManager.reanchorQuickLockdownOnBoot(c);
            AlarmScheduler.rescheduleDailyAlarms(c);
            if (LockdownManager.isLockdownActive(c)) {
                AppMonitorService.checkImmediateForegroundLock(c);
            }
        } else if (Intent.ACTION_TIME_CHANGED.equals(a)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(a)) {
            AlarmScheduler.rescheduleDailyAlarms(c);
            AppMonitorService.onTimeOrTimezoneChanged(c);
        } else if (Intent.ACTION_PACKAGE_ADDED.equals(a)
                || Intent.ACTION_PACKAGE_REMOVED.equals(a)) {
            new Thread(() -> AppTierManager.reconcileWithInstalledApps(c), "portebo-package-refresh").start();
        } else if ("com.sakib.portebo.DAILY_ROUTINE".equals(a)
                || "com.sakib.portebo.EXAM_ROUTINE".equals(a)) {
            int durationMinutes = i.getIntExtra("duration", 240);
            LockdownManager.LockdownSource src = "com.sakib.portebo.EXAM_ROUTINE".equals(a)
                    ? LockdownManager.LockdownSource.EXAM_ROUTINE
                    : LockdownManager.LockdownSource.DAILY_ROUTINE;
            long activeEnd = LockdownManager.getLockdownEndTimestamp(c);
            if (activeEnd > trustedNow) {
                int remainingMinutes = Math.max(1, (int) ((activeEnd - trustedNow + 59_999L) / 60_000L));
                LockdownManager.startLockdown(c, remainingMinutes, src);
            } else {
                LockdownManager.startLockdown(c, Math.max(1, durationMinutes), src);
            }
            AlarmScheduler.rescheduleDailyAlarms(c);
        }
    }
}