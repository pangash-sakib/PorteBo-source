package com.sakib.portebo.util;

import android.content.ComponentName;
import android.content.Context;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.sakib.portebo.overlay.DebugLog;
import com.sakib.portebo.service.AppMonitorService;
import java.util.concurrent.CopyOnWriteArraySet;

public final class AccessibilityStatus {
    public enum State {
        ENABLED,
        STARTING,
        DISABLED
    }

    public interface Callback {
        void onEnabled();
        void onDisabled();
        void onStartTimedOut();
    }

    public static final long POLL_INTERVAL_MS = 500L;
    public static final long START_TIMEOUT_MS = 8_000L;

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final CopyOnWriteArraySet<Runnable> SERVICE_CONNECTED_LISTENERS = new CopyOnWriteArraySet<>();

    private AccessibilityStatus() {
    }

    public static void addServiceConnectedListener(@NonNull Runnable listener) {
        SERVICE_CONNECTED_LISTENERS.add(listener);
    }

    public static void removeServiceConnectedListener(@NonNull Runnable listener) {
        SERVICE_CONNECTED_LISTENERS.remove(listener);
    }

    public static void notifyServiceConnected() {
        if (SERVICE_CONNECTED_LISTENERS.isEmpty()) {
            return;
        }
        MAIN_HANDLER.post(() -> {
            for (Runnable listener : SERVICE_CONNECTED_LISTENERS) {
                listener.run();
            }
        });
    }

    public static boolean isEnabled(@Nullable Context context) {
        return check(context) == State.ENABLED;
    }

    @NonNull
    public static State check(@Nullable Context context) {
        boolean instanceNonNull = AppMonitorService.getInstance() != null;
        boolean instanceReady = AppMonitorService.isInstanceReady();
        if (context == null) {
            State fallback = instanceNonNull ? State.ENABLED : State.DISABLED;
            DebugLog.add("ACC_CHECK result=" + (fallback == State.ENABLED)
                    + " settingsListed=false componentListed=false accInt=-1 rawLen=-1 instanceNonNull="
                    + instanceNonNull + " instanceReady=" + instanceReady + " reason=null_context");
            DebugLog.add("ACC_STATE=" + fallback.name());
            return fallback;
        }

        int accessibilityEnabled = -1;
        String enabledServices = null;
        boolean componentListed = false;
        String err = null;
        try {
            accessibilityEnabled = Settings.Secure.getInt(
                    context.getContentResolver(),
                    Settings.Secure.ACCESSIBILITY_ENABLED,
                    0
            );
            enabledServices = Settings.Secure.getString(
                    context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            );
            if (enabledServices != null && !enabledServices.trim().isEmpty()) {
                ComponentName expectedComponent = new ComponentName(context, AppMonitorService.class);
                TextUtils.SimpleStringSplitter splitter = new TextUtils.SimpleStringSplitter(':');
                splitter.setString(enabledServices);
                while (splitter.hasNext()) {
                    String serviceStr = splitter.next();
                    ComponentName enabledComponent = ComponentName.unflattenFromString(serviceStr);
                    if (enabledComponent != null && enabledComponent.equals(expectedComponent)) {
                        componentListed = true;
                        break;
                    }
                }
            }
        } catch (Exception e) {
            err = e.getClass().getSimpleName();
        }

        boolean settingsListed = componentListed && accessibilityEnabled == 1;
        State state;
        if (instanceNonNull || settingsListed) {
            state = State.ENABLED;
        } else if (componentListed) {
            state = State.STARTING;
        } else {
            state = State.DISABLED;
        }

        int rawLen = enabledServices == null ? -1 : enabledServices.length();
        String extra = "";
        if (state != State.ENABLED) {
            if (err != null) {
                extra = " err=" + err;
            } else if (enabledServices != null) {
                String sample = enabledServices.length() > 140
                        ? enabledServices.substring(0, 140) + "..."
                        : enabledServices;
                extra = " raw=" + sample;
            } else {
                extra = " raw=null";
            }
        }
        DebugLog.add("ACC_CHECK result=" + (state == State.ENABLED)
                + " settingsListed=" + settingsListed
                + " componentListed=" + componentListed
                + " accInt=" + accessibilityEnabled
                + " rawLen=" + rawLen
                + " instanceNonNull=" + instanceNonNull
                + " instanceReady=" + instanceReady
                + " elapsed=" + SystemClock.elapsedRealtime() + "ms"
                + extra);
        DebugLog.add("ACC_STATE=" + state.name());
        return state;
    }

    public static final class Watcher {
        private final Context appContext;
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final Runnable pollRunnable = () -> recheck("poll");
        private final Runnable serviceConnectedListener = () -> recheck("service_connected");
        private final ContentObserver settingsObserver;

        private boolean waiting = false;
        private boolean observerRegistered = false;
        private long waitStartMs = 0L;
        @Nullable private Callback activeCallback;

        public Watcher(@NonNull Context context) {
            this.appContext = context.getApplicationContext();
            this.settingsObserver = new ContentObserver(handler) {
                @Override
                public void onChange(boolean selfChange) {
                    recheck("settings_observer");
                }
            };
        }

        public boolean isWaiting() {
            return waiting;
        }

        public void evaluate(@NonNull Callback callback) {
            if (waiting) {
                activeCallback = callback;
                recheck("re_evaluate");
                return;
            }

            State state = check(appContext);
            if (state == State.ENABLED) {
                callback.onEnabled();
                return;
            }
            if (state == State.DISABLED) {
                callback.onDisabled();
                return;
            }

            waiting = true;
            activeCallback = callback;
            waitStartMs = SystemClock.elapsedRealtime();
            DebugLog.add("ACC_WAIT start timeout=" + START_TIMEOUT_MS + "ms poll=" + POLL_INTERVAL_MS + "ms");
            registerObserver();
            addServiceConnectedListener(serviceConnectedListener);
            handler.removeCallbacks(pollRunnable);
            handler.postDelayed(pollRunnable, POLL_INTERVAL_MS);
        }

        private void recheck(@NonNull String trigger) {
            if (!waiting) return;
            long waitedMs = Math.max(0L, SystemClock.elapsedRealtime() - waitStartMs);
            State state = check(appContext);
            if (state == State.ENABLED) {
                Callback cb = activeCallback;
                finishWait("enabled", trigger, waitedMs);
                if (cb != null) cb.onEnabled();
                return;
            }
            if (state == State.DISABLED) {
                Callback cb = activeCallback;
                finishWait("disabled", trigger, waitedMs);
                if (cb != null) cb.onDisabled();
                return;
            }
            if (waitedMs >= START_TIMEOUT_MS) {
                Callback cb = activeCallback;
                finishWait("timeout", trigger, waitedMs);
                if (cb != null) cb.onStartTimedOut();
                return;
            }
            handler.removeCallbacks(pollRunnable);
            long remainingMs = Math.max(1L, START_TIMEOUT_MS - waitedMs);
            handler.postDelayed(pollRunnable, Math.min(POLL_INTERVAL_MS, remainingMs));
        }

        private void finishWait(@NonNull String reason, @NonNull String trigger, long waitedMs) {
            cleanupWait();
            DebugLog.add("ACC_WAIT ended reason=" + reason + " trigger=" + trigger + " after " + waitedMs + "ms");
        }

        public void cancel() {
            if (!waiting) return;
            long waitedMs = Math.max(0L, SystemClock.elapsedRealtime() - waitStartMs);
            cleanupWait();
            DebugLog.add("ACC_WAIT ended reason=cancelled after " + waitedMs + "ms");
        }

        private void cleanupWait() {
            waiting = false;
            activeCallback = null;
            handler.removeCallbacks(pollRunnable);
            removeServiceConnectedListener(serviceConnectedListener);
            if (observerRegistered) {
                observerRegistered = false;
                try {
                    appContext.getContentResolver().unregisterContentObserver(settingsObserver);
                } catch (Exception ignored) { }
            }
        }

        private void registerObserver() {
            if (observerRegistered) return;
            boolean registeredAny = false;
            try {
                Uri servicesUri = Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
                if (servicesUri != null) {
                    appContext.getContentResolver().registerContentObserver(servicesUri, false, settingsObserver);
                    registeredAny = true;
                }
                Uri enabledUri = Settings.Secure.getUriFor(Settings.Secure.ACCESSIBILITY_ENABLED);
                if (enabledUri != null) {
                    appContext.getContentResolver().registerContentObserver(enabledUri, false, settingsObserver);
                    registeredAny = true;
                }
            } catch (Exception ignored) { }
            observerRegistered = registeredAny;
        }
    }
}