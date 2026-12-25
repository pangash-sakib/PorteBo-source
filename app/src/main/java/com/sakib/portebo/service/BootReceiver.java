package com.sakib.portebo.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import com.sakib.portebo.data.AppCategories;
import com.sakib.portebo.data.AppTierManager;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.data.UsageRepository;
import com.sakib.portebo.lockdown.LockdownManager;
import com.sakib.portebo.ui.SettingsFragment;
import com.sakib.portebo.update.UpdateManager;
import com.sakib.portebo.update.UpdateNotificationManager;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (c == null || i == null || i.getAction() == null) return;
        PrefsManager.init(c);
        long trustedNow = PrefsManager.syncClockAndGetTrustedNow(c);
        String a = i.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(a)
                || "android.intent.action.QUICKBOOT_POWERON".equals(a)) {
            LockdownReminderNotificationHelper.createChannel(c);
            UpdateNotificationManager.createChannel(c);
            LockdownManager.reanchorQuickLockdownOnBoot(c);
            AlarmScheduler.rescheduleDailyAlarms(c);
            AlarmScheduler.rescheduleDailyUpdateCheck(c);
            AlarmScheduler.scheduleSetupReminderIfNeeded(c);
            if (LockdownManager.isLockdownActive(c)) {
                AppMonitorService.checkImmediateForegroundLock(c);
            }
        } else if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) {
            LockdownReminderNotificationHelper.createChannel(c);
            UpdateNotificationManager.createChannel(c);
            LockdownManager.reanchorQuickLockdownOnBoot(c);
            AlarmScheduler.rescheduleDailyAlarms(c);
            AlarmScheduler.rescheduleDailyUpdateCheck(c);
            AlarmScheduler.scheduleSetupReminderIfNeeded(c);
            if (LockdownManager.isLockdownActive(c)) {
                AppMonitorService.checkImmediateForegroundLock(c);
            }
            if (UpdateManager.consumePendingUpdateSuccess(c)) {
                UpdateNotificationManager.showUpdatedSuccess(c, UpdateManager.getCurrentVersionName(c));
            }
        } else if (AlarmScheduler.ACTION_DAILY_UPDATE_CHECK.equals(a)) {
            final Context appContext = c.getApplicationContext() != null ? c.getApplicationContext() : c;
            final PendingResult pendingResult = goAsync();
            final AtomicBoolean finished = new AtomicBoolean(false);
            final AtomicInteger pendingTasks = new AtomicInteger(3);
            final Handler mainHandler = new Handler(Looper.getMainLooper());
            final Runnable finishSafely = () -> {
                if (finished.compareAndSet(false, true)) {
                    try {
                        pendingResult.finish();
                    } catch (Exception ignored) { }
                }
            };
            final Runnable markTaskDone = () -> {
                if (pendingTasks.decrementAndGet() <= 0) {
                    mainHandler.removeCallbacks(finishSafely);
                    finishSafely.run();
                }
            };
            mainHandler.postDelayed(finishSafely, 45_000L);
            UsageRepository.runDailySnapshotIfNeededAsync(appContext, markTaskDone);
            AppTierManager.runDailyAutoTierPassIfNeededAsync(appContext, markTaskDone);
            try {
                UpdateManager.checkForUpdate(appContext, (hasUpdate, latestVersion, releaseNotes) -> {
                    try {
                        if (hasUpdate
                                && latestVersion != null
                                && !latestVersion.trim().isEmpty()
                                && !UpdateManager.isVersionNotified(appContext, latestVersion)) {
                            if (UpdateNotificationManager.showNewVersionAvailable(appContext, latestVersion)) {
                                UpdateManager.markVersionNotified(appContext, latestVersion);
                            }
                        }
                    } finally {
                        markTaskDone.run();
                    }
                });
            } catch (Throwable t) {
                markTaskDone.run();
            }
        } else if (AlarmScheduler.ACTION_SETUP_REMINDER.equals(a)) {
            if (AlarmScheduler.markSetupReminderHandled(c) && !SettingsFragment.isAccessibilityEnabled(c)) {
                UpdateNotificationManager.showSetupReminder(c);
            }
        } else if (Intent.ACTION_TIME_CHANGED.equals(a)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(a)) {
            AlarmScheduler.rescheduleDailyAlarms(c);
            AppMonitorService.onTimeOrTimezoneChanged(c);
        } else if (Intent.ACTION_PACKAGE_ADDED.equals(a)
                || Intent.ACTION_PACKAGE_REMOVED.equals(a)) {
            final Context appCtx = c.getApplicationContext() != null ? c.getApplicationContext() : c;
            new Thread(() -> {
                AppCategories.invalidate(appCtx);
                AppTierManager.reconcileWithInstalledApps(appCtx);
            }, "portebo-package-refresh").start();
        } else if ("com.sakib.portebo.DAILY_ROUTINE".equals(a)
                || "com.sakib.portebo.EXAM_ROUTINE".equals(a)) {
            if ("com.sakib.portebo.DAILY_ROUTINE".equals(a)) {
                LockdownReminderNotificationHelper.cancelDailyReminder(c);
            } else {
                LockdownReminderNotificationHelper.cancelScheduledReminders(c);
            }
            int durationMinutes = i.getIntExtra("duration", 240);
            long activeEnd = LockdownManager.getLockdownEndTimestamp(c);
            if (activeEnd > trustedNow) {
                int remainingMinutes = Math.max(1, (int) ((activeEnd - trustedNow + 59_999L) / 60_000L));
                LockdownManager.startLockdown(c, remainingMinutes);
            } else {
                LockdownManager.startLockdown(c, Math.max(1, durationMinutes));
            }
            AlarmScheduler.rescheduleDailyAlarms(c);
        }
    }
}