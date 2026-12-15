package com.sakib.portebo.overlay;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import com.sakib.portebo.PorteBoApp;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class DebugLog {
    public static final int MAX_LINES = 5000;
    private static final long WRITE_THROTTLE_MS = 5000L;
    private static final int MAX_FILE_BYTES = 400 * 1024;
    private static final String LOG_FILE_NAME = "debug_log.txt";
    private static final String TMP_FILE_NAME = "debug_log.txt.tmp";

    private static final ArrayDeque<String> LINES = new ArrayDeque<>();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final ExecutorService IO_EXECUTOR = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean LIFECYCLE_REGISTERED = new AtomicBoolean(false);

    private static volatile Context appContext;
    private static boolean dirty;
    private static boolean writeScheduled;
    private static boolean diskLoaded;
    private static int clearGen;
    private static SimpleDateFormat stampFormat;
    private static Locale stampLocale;

    private static final Runnable THROTTLE_DISPATCH = () -> {
        Context ctx;
        synchronized (DebugLog.class) {
            writeScheduled = false;
            if (!dirty) return;
            ctx = appContext;
        }
        if (ctx != null) {
            IO_EXECUTOR.execute(() -> flushOnIo(ctx));
        }
    };

    private DebugLog() {}

    public static void init(Context context) {
        Context resolved = context != null ? context.getApplicationContext() : PorteBoApp.getInstance();
        if (resolved == null) return;
        if (appContext == null) {
            appContext = resolved;
        }
        if (resolved instanceof Application && LIFECYCLE_REGISTERED.compareAndSet(false, true)) {
            final Application app = (Application) resolved;
            MAIN_HANDLER.post(() -> app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
                @Override
                public void onActivityCreated(Activity activity, Bundle savedInstanceState) { }

                @Override
                public void onActivityStarted(Activity activity) { }

                @Override
                public void onActivityResumed(Activity activity) { }

                @Override
                public void onActivityPaused(Activity activity) {
                    flushAsync(activity);
                }

                @Override
                public void onActivityStopped(Activity activity) { }

                @Override
                public void onActivitySaveInstanceState(Activity activity, Bundle outState) { }

                @Override
                public void onActivityDestroyed(Activity activity) { }
            }));
        }
    }

    public static void add(String line) {
        init(null);
        synchronized (DebugLog.class) {
            Locale loc = Locale.getDefault();
            if (stampFormat == null || !loc.equals(stampLocale)) {
                stampLocale = loc;
                stampFormat = new SimpleDateFormat("HH:mm:ss.SSS", loc);
            }
            String stamp = stampFormat.format(new Date());
            while (LINES.size() >= MAX_LINES) {
                LINES.removeFirst();
            }
            LINES.addLast(stamp + "  " + (line != null ? line : ""));
            dirty = true;
            if (!writeScheduled && appContext != null) {
                writeScheduled = true;
                MAIN_HANDLER.postDelayed(THROTTLE_DISPATCH, WRITE_THROTTLE_MS);
            }
        }
    }

    public static void flushAsync(Context context) {
        init(context);
        final Context ctx;
        synchronized (DebugLog.class) {
            ctx = appContext;
            if (ctx == null || !dirty) return;
            writeScheduled = false;
        }
        MAIN_HANDLER.removeCallbacks(THROTTLE_DISPATCH);
        IO_EXECUTOR.execute(() -> flushOnIo(ctx));
    }

    public static void loadAsync(Context context, Runnable onLoaded) {
        init(context);
        final Context ctx = appContext;
        if (ctx == null) {
            if (onLoaded != null) MAIN_HANDLER.post(onLoaded);
            return;
        }
        boolean alreadyLoaded;
        synchronized (DebugLog.class) {
            alreadyLoaded = diskLoaded;
        }
        if (alreadyLoaded) {
            if (onLoaded != null) MAIN_HANDLER.post(onLoaded);
            return;
        }
        IO_EXECUTOR.execute(() -> {
            ensureDiskLoadedOnIo(ctx);
            if (onLoaded != null) {
                MAIN_HANDLER.post(onLoaded);
            }
        });
    }

    public static synchronized boolean isDiskLoaded() {
        return diskLoaded;
    }

    public static synchronized int totalLineCount() {
        return LINES.size();
    }

    public static synchronized List<String> getLines(boolean verbose) {
        if (verbose) {
            return new ArrayList<>(LINES);
        }
        List<String> filtered = new ArrayList<>(LINES.size());
        for (String s : LINES) {
            if (!isVerboseLine(s)) {
                filtered.add(s);
            }
        }
        return filtered;
    }

    public static synchronized String snapshot() {
        return joinLines(LINES);
    }

    public static synchronized String snapshot(boolean verbose) {
        return verbose ? joinLines(LINES) : joinLines(getLines(false));
    }

    public static String joinLines(Iterable<String> lines) {
        StringBuilder b = new StringBuilder();
        for (String s : lines) {
            if (b.length() > 0) b.append('\n');
            b.append(s);
        }
        return b.toString();
    }

    public static boolean isVerboseLine(String line) {
        if (line == null) return false;
        String msg = extractMessage(line);
        return msg.startsWith("EVENT ") || msg.equals("EVENT")
                || msg.startsWith("PENDING ") || msg.equals("PENDING")
                || msg.startsWith("IGNORE ") || msg.equals("IGNORE");
    }

    public static String extractDisplayTime(String line) {
        if (line == null) return "";
        int ws = line.indexOf(' ');
        if (ws <= 0) return "";
        String token = line.substring(0, ws);
        if (token.indexOf(':') < 0) return "";
        int dot = token.indexOf('.');
        return dot > 0 ? token.substring(0, dot) : token;
    }

    public static void clear() {
        clear(appContext);
    }

    public static void clear(Context context) {
        if (context != null) init(context);
        final Context ctx;
        synchronized (DebugLog.class) {
            LINES.clear();
            dirty = false;
            writeScheduled = false;
            diskLoaded = true;
            clearGen++;
            ctx = appContext;
        }
        MAIN_HANDLER.removeCallbacks(THROTTLE_DISPATCH);
        if (ctx != null) {
            IO_EXECUTOR.execute(() -> {
                File dir = ctx.getFilesDir();
                if (dir == null) return;
                //noinspection ResultOfMethodCallIgnored
                new File(dir, LOG_FILE_NAME).delete();
                //noinspection ResultOfMethodCallIgnored
                new File(dir, TMP_FILE_NAME).delete();
            });
        }
    }

    private static String extractMessage(String line) {
        int ws = line.indexOf(' ');
        if (ws > 0) {
            String prefix = line.substring(0, ws);
            if (prefix.indexOf(':') >= 0) {
                int i = ws;
                int len = line.length();
                while (i < len && line.charAt(i) == ' ') {
                    i++;
                }
                return line.substring(i);
            }
        }
        return line.trim();
    }

    private static void ensureDiskLoadedOnIo(Context ctx) {
        if (ctx == null) return;
        int startGen;
        synchronized (DebugLog.class) {
            if (diskLoaded) return;
            startGen = clearGen;
        }
        File dir = ctx.getFilesDir();
        List<String> diskLines = new ArrayList<>();
        if (dir != null) {
            File file = new File(dir, LOG_FILE_NAME);
            if (file.exists() && file.length() > 0L) {
                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
                    String row;
                    while ((row = br.readLine()) != null) {
                        if (!row.isEmpty()) {
                            diskLines.add(row);
                        }
                    }
                } catch (Throwable ignored) { }
            }
        }
        synchronized (DebugLog.class) {
            if (diskLoaded || clearGen != startGen) {
                return;
            }
            if (!diskLines.isEmpty()) {
                int keepDisk = Math.max(0, MAX_LINES - LINES.size());
                int from = Math.max(0, diskLines.size() - keepDisk);
                ArrayDeque<String> merged = new ArrayDeque<>(Math.min(MAX_LINES, (diskLines.size() - from) + LINES.size()));
                for (int i = from; i < diskLines.size(); i++) {
                    merged.addLast(diskLines.get(i));
                }
                for (String memLine : LINES) {
                    if (merged.size() >= MAX_LINES) merged.removeFirst();
                    merged.addLast(memLine);
                }
                LINES.clear();
                LINES.addAll(merged);
            }
            diskLoaded = true;
        }
    }

    private static void flushOnIo(Context ctx) {
        if (ctx == null) return;
        ensureDiskLoadedOnIo(ctx);
        List<String> snapshot;
        int gen;
        synchronized (DebugLog.class) {
            if (!dirty) return;
            snapshot = new ArrayList<>(LINES);
            gen = clearGen;
            dirty = false;
        }
        File dir = ctx.getFilesDir();
        if (dir == null) return;
        byte[] payload = encodeCappedUtf8(snapshot, MAX_FILE_BYTES);
        synchronized (DebugLog.class) {
            if (clearGen != gen) return;
        }
        File tmp = new File(dir, TMP_FILE_NAME);
        File target = new File(dir, LOG_FILE_NAME);
        try (FileOutputStream fos = new FileOutputStream(tmp, false)) {
            fos.write(payload);
            fos.flush();
        } catch (Throwable ignored) {
            return;
        }
        synchronized (DebugLog.class) {
            if (clearGen != gen) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                return;
            }
        }
        if (!tmp.renameTo(target)) {
            try (FileOutputStream fos = new FileOutputStream(target, false)) {
                fos.write(payload);
                fos.flush();
            } catch (Throwable ignored) { }
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }

    private static byte[] encodeCappedUtf8(List<String> lines, int maxBytes) {
        if (lines.isEmpty()) return new byte[0];
        int n = lines.size();
        byte[][] encoded = new byte[n][];
        int usedBytes = 0;
        int startIdx = n;
        for (int i = n - 1; i >= 0; i--) {
            byte[] rowBytes = lines.get(i).getBytes(StandardCharsets.UTF_8);
            int needed = rowBytes.length + 1;
            if (usedBytes + needed > maxBytes) {
                break;
            }
            encoded[i] = rowBytes;
            usedBytes += needed;
            startIdx = i;
        }
        if (startIdx >= n) return new byte[0];
        ByteArrayOutputStream out = new ByteArrayOutputStream(usedBytes);
        for (int i = startIdx; i < n; i++) {
            byte[] rowBytes = encoded[i];
            if (rowBytes != null) {
                out.write(rowBytes, 0, rowBytes.length);
                out.write('\n');
            }
        }
        return out.toByteArray();
    }
}