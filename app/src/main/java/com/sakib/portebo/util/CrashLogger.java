package com.sakib.portebo.util;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class CrashLogger {
    private static final String CRASH_LOG_FILE = "crash_log.txt";
    private static final String ENTRY_MARKER = "===== PORTEBO CRASH REPORT =====";
    private static final int MAX_FILE_BYTES = 60 * 1024;
    private static final long MAX_READ_BYTES = 512L * 1024L;

    public interface LastCrashCallback {
        void onLoaded(String lastCrash);
    }

    private static final Object LOCK = new Object();
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean installed = false;
    private static volatile boolean cacheLoaded = false;
    private static volatile String cachedLastCrash = null;
    private static Context appContext;
    private static String cachedVersionName = "unknown";
    private static long cachedVersionCode = 0L;
    private static Thread.UncaughtExceptionHandler previousHandler;

    private CrashLogger() {
    }

    public static void install(Context context) {
        if (context == null) return;
        synchronized (LOCK) {
            if (installed) return;
            appContext = context.getApplicationContext() != null
                    ? context.getApplicationContext()
                    : context;
            loadVersionInfo(appContext);
            previousHandler = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
                try {
                    recordCrash(appContext, thread, throwable);
                } catch (Throwable ignored) {
                    // Uncaught exception logger must never throw
                }
                if (previousHandler != null) {
                    previousHandler.uncaughtException(thread, throwable);
                }
            });
            installed = true;
        }
    }

    public static String getLastCrash(Context context) {
        if (cacheLoaded) {
            return cachedLastCrash;
        }
        synchronized (LOCK) {
            if (cacheLoaded) {
                return cachedLastCrash;
            }
            File file = getCrashFile(context);
            if (file == null || !file.exists() || file.length() <= 0L) {
                cachedLastCrash = null;
                cacheLoaded = true;
                return null;
            }
            String content = readFileText(file);
            List<String> entries = parseEntries(content);
            cachedLastCrash = entries.isEmpty() ? null : entries.get(entries.size() - 1);
            cacheLoaded = true;
            return cachedLastCrash;
        }
    }

    public static void getLastCrashAsync(Context context, LastCrashCallback callback) {
        if (callback == null) return;
        if (cacheLoaded) {
            callback.onLoaded(cachedLastCrash);
            return;
        }
        Context app = context != null ? context.getApplicationContext() : appContext;
        IO.execute(() -> {
            String value = getLastCrash(app);
            MAIN.post(() -> callback.onLoaded(value));
        });
    }

    public static void clear(Context context) {
        synchronized (LOCK) {
            cachedLastCrash = null;
            cacheLoaded = true;
            File file = getCrashFile(context);
            if (file == null || !file.exists()) {
                return;
            }
            if (!file.delete()) {
                writeTextSync(file, "");
            }
        }
    }

    @SuppressWarnings("deprecation")
    private static void loadVersionInfo(Context context) {
        try {
            PackageManager pm = context.getPackageManager();
            PackageInfo info = pm.getPackageInfo(context.getPackageName(), 0);
            if (info != null) {
                if (info.versionName != null && !info.versionName.trim().isEmpty()) {
                    cachedVersionName = info.versionName.trim();
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    cachedVersionCode = info.getLongVersionCode();
                } else {
                    cachedVersionCode = info.versionCode;
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void recordCrash(Context context, Thread thread, Throwable throwable) {
        synchronized (LOCK) {
            File file = getCrashFile(context);
            if (file == null) return;

            String newEntry = formatEntry(thread, throwable);
            String existing = file.exists() ? readFileText(file) : "";
            List<String> entries = parseEntries(existing);
            entries.add(newEntry);

            String combined = joinEntries(entries);
            while (entries.size() > 1 && utf8ByteLength(combined) > MAX_FILE_BYTES) {
                entries.remove(0);
                combined = joinEntries(entries);
            }
            if (utf8ByteLength(combined) > MAX_FILE_BYTES) {
                combined = truncateUtf8(combined, MAX_FILE_BYTES);
            }

            writeTextSync(file, combined);
            cachedLastCrash = newEntry;
            cacheLoaded = true;
        }
    }

    private static String formatEntry(Thread thread, Throwable throwable) {
        String timestamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.US).format(new Date());
        String threadInfo = thread != null
                ? thread.getName() + " (id=" + thread.getId() + ")"
                : "unknown";
        String appVersion = cachedVersionName + " (" + cachedVersionCode + ")";
        String androidRelease = Build.VERSION.RELEASE != null ? Build.VERSION.RELEASE : "unknown";
        String androidVersion = "Android " + androidRelease + " (API " + Build.VERSION.SDK_INT + ")";
        String deviceModel = buildDeviceModel();

        String stackTrace;
        if (throwable != null) {
            StringWriter sw = new StringWriter();
            PrintWriter pw = new PrintWriter(sw);
            throwable.printStackTrace(pw);
            pw.flush();
            stackTrace = sw.toString().trim();
        } else {
            stackTrace = "(no throwable)";
        }

        StringBuilder sb = new StringBuilder();
        sb.append(ENTRY_MARKER).append('\n');
        sb.append("Time: ").append(timestamp).append('\n');
        sb.append("Thread: ").append(threadInfo).append('\n');
        sb.append("Version: ").append(appVersion).append('\n');
        sb.append("Android: ").append(androidVersion).append('\n');
        sb.append("Device: ").append(deviceModel).append('\n');
        sb.append("Stack trace:\n").append(stackTrace);
        return sb.toString();
    }

    private static String buildDeviceModel() {
        String manufacturer = Build.MANUFACTURER != null ? Build.MANUFACTURER.trim() : "";
        String model = Build.MODEL != null ? Build.MODEL.trim() : "";
        if (manufacturer.isEmpty()) {
            return model.isEmpty() ? "unknown" : model;
        }
        if (model.isEmpty()) {
            return manufacturer;
        }
        if (model.toLowerCase(Locale.US).startsWith(manufacturer.toLowerCase(Locale.US))) {
            return model;
        }
        return manufacturer + " " + model;
    }

    private static File getCrashFile(Context context) {
        Context safeContext = null;
        if (context != null) {
            safeContext = context.getApplicationContext() != null
                    ? context.getApplicationContext()
                    : context;
        } else if (appContext != null) {
            safeContext = appContext;
        }
        if (safeContext == null) return null;
        File dir = safeContext.getFilesDir();
        return dir != null ? new File(dir, CRASH_LOG_FILE) : null;
    }

    private static String readFileText(File file) {
        if (file == null || !file.exists() || file.length() <= 0L || file.length() > MAX_READ_BYTES) {
            return "";
        }
        try (FileInputStream fis = new FileInputStream(file);
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int read;
            while ((read = fis.read(buf)) != -1) {
                baos.write(buf, 0, read);
            }
            return new String(baos.toByteArray(), StandardCharsets.UTF_8);
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static void writeTextSync(File file, String content) {
        try (FileOutputStream fos = new FileOutputStream(file, false);
             OutputStreamWriter writer = new OutputStreamWriter(fos, StandardCharsets.UTF_8)) {
            writer.write(content != null ? content : "");
            writer.flush();
            try {
                fos.getFD().sync();
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }
    }

    private static List<String> parseEntries(String content) {
        List<String> entries = new ArrayList<>();
        if (content == null || content.trim().isEmpty()) {
            return entries;
        }
        List<Integer> starts = new ArrayList<>();
        int idx = 0;
        while (idx < content.length()) {
            int found = content.indexOf(ENTRY_MARKER, idx);
            if (found < 0) break;
            if (found == 0 || content.charAt(found - 1) == '\n') {
                starts.add(found);
            }
            idx = found + ENTRY_MARKER.length();
        }
        if (starts.isEmpty()) {
            String trimmed = content.trim();
            if (!trimmed.isEmpty()) {
                entries.add(trimmed);
            }
            return entries;
        }
        for (int i = 0; i < starts.size(); i++) {
            int start = starts.get(i);
            int end = (i + 1 < starts.size()) ? starts.get(i + 1) : content.length();
            String chunk = content.substring(start, end).trim();
            if (!chunk.isEmpty()) {
                entries.add(chunk);
            }
        }
        return entries;
    }

    private static String joinEntries(List<String> entries) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < entries.size(); i++) {
            if (i > 0) {
                sb.append("\n\n");
            }
            sb.append(entries.get(i));
        }
        sb.append('\n');
        return sb.toString();
    }

    private static int utf8ByteLength(String text) {
        return text == null ? 0 : text.getBytes(StandardCharsets.UTF_8).length;
    }

    private static String truncateUtf8(String text, int maxBytes) {
        String suffix = "\n... [truncated]\n";
        byte[] suffixBytes = suffix.getBytes(StandardCharsets.UTF_8);
        int allowed = Math.max(0, maxBytes - suffixBytes.length);
        byte[] raw = text.getBytes(StandardCharsets.UTF_8);
        if (raw.length <= maxBytes) {
            return text;
        }
        int end = Math.min(raw.length, allowed);
        while (end > 0 && end < raw.length && (raw[end] & 0xC0) == 0x80) {
            end--;
        }
        return new String(raw, 0, end, StandardCharsets.UTF_8) + suffix;
    }
}