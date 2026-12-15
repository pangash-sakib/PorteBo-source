package com.sakib.portebo.overlay;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import com.sakib.portebo.PorteBoApp;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.lockdown.LockdownManager;
import com.sakib.portebo.update.UpdateManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public final class DebugLog {
    public static final int PAGE_SIZE = 300;
    private static final long WRITE_THROTTLE_MS = 5000L;
    private static final long MAX_FILE_BYTES = 2L * 1024L * 1024L;
    private static final int MAX_PENDING_LINES = 10_000;
    private static final int VERBOSE_MAX_LEN = 120;
    private static final int IO_BUFFER_BYTES = 65_536;
    private static final String FILE_A = "debug_log_a.txt";
    private static final String FILE_B = "debug_log_b.txt";
    private static final String EXPORT_DIR = "debug_logs";
    private static final String EXPORT_FILE_NAME = "portebo-debug-log.txt";
    private static final String PREFS_NAME = "portebo_debug_log";
    private static final String KEY_ACTIVE_SLOT = "active_slot";
    private static final String KEY_LAST_LOCKDOWN_END = "last_lockdown_end";
    private static final byte[] EMPTY_BYTES = new byte[0];

    public static final class PageResult {
        public final List<String> lines;
        public final boolean hasEarlier;
        public final int totalLineCount;
        public final long totalBytes;

        PageResult(List<String> lines, boolean hasEarlier, int totalLineCount, long totalBytes) {
            this.lines = lines;
            this.hasEarlier = hasEarlier;
            this.totalLineCount = totalLineCount;
            this.totalBytes = totalBytes;
        }
    }

    public interface PageCallback {
        void onResult(PageResult result);
    }

    public interface ExportCallback {
        void onReady(File exportFile);
    }

    private static final ArrayList<String> PENDING_LINES = new ArrayList<>();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final ExecutorService IO_EXECUTOR = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean LIFECYCLE_REGISTERED = new AtomicBoolean(false);
    private static final AtomicInteger LOG_GEN = new AtomicInteger(0);
    private static final AtomicInteger QUERY_GEN = new AtomicInteger(0);
    private static final Object LOCKDOWN_STATE_LOCK = new Object();
    private static final Object COUNT_CACHE_LOCK = new Object();

    private static volatile Context appContext;
    private static boolean writeScheduled;
    private static SimpleDateFormat stampFormat;
    private static SimpleDateFormat fullDateFormat;
    private static String pendingResetHeader;
    private static boolean lockdownStateLoaded;
    private static long lastLockdownEndMs;

    private static long cachedLenA = -1L;
    private static long cachedMtimeA = -1L;
    private static int cachedCountA = -1;
    private static long cachedLenB = -1L;
    private static long cachedMtimeB = -1L;
    private static int cachedCountB = -1;

    private static final Runnable THROTTLE_DISPATCH = () -> {
        Context ctx;
        synchronized (DebugLog.class) {
            writeScheduled = false;
            if (PENDING_LINES.isEmpty()) return;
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
            Runnable register = () -> app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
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
            });
            if (Looper.myLooper() == Looper.getMainLooper()) {
                register.run();
            } else {
                MAIN_HANDLER.post(register);
            }
        }
    }

    public static void add(String line) {
        init(null);
        String msg = compactLine(line);
        synchronized (DebugLog.class) {
            if (stampFormat == null) {
                stampFormat = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US);
            }
            String stamp = stampFormat.format(new Date());
            if (PENDING_LINES.size() >= MAX_PENDING_LINES) {
                PENDING_LINES.remove(0);
            }
            PENDING_LINES.add(stamp + "  " + msg);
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
            if (ctx == null || (pendingResetHeader == null && PENDING_LINES.isEmpty())) return;
            writeScheduled = false;
        }
        MAIN_HANDLER.removeCallbacks(THROTTLE_DISPATCH);
        IO_EXECUTOR.execute(() -> flushOnIo(ctx));
    }

    public static void onLockdownStateCheck(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext();
        if (app == null) app = context;
        init(app);

        long trustedNow = PrefsManager.syncClockAndGetTrustedNow(app);
        long end = LockdownManager.getLockdownEndTimestamp(app);
        synchronized (LOCKDOWN_STATE_LOCK) {
            SharedPreferences sp = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            if (!lockdownStateLoaded) {
                lastLockdownEndMs = sp.getLong(KEY_LAST_LOCKDOWN_END, 0L);
                lockdownStateLoaded = true;
            }
            if (end <= 0L) {
                if (lastLockdownEndMs != 0L) {
                    lastLockdownEndMs = 0L;
                    sp.edit().putLong(KEY_LAST_LOCKDOWN_END, 0L).apply();
                }
                return;
            }
            boolean isNew = (lastLockdownEndMs <= 0L)
                    || (trustedNow >= lastLockdownEndMs)
                    || (end < lastLockdownEndMs - 5_000L);
            lastLockdownEndMs = end;
            sp.edit().putLong(KEY_LAST_LOCKDOWN_END, end).apply();
            if (!isNew) {
                return;
            }
            String type = detectLockdownType(app, trustedNow);
            String version = UpdateManager.getCurrentVersionName(app);
            String header;
            synchronized (DebugLog.class) {
                if (stampFormat == null) {
                    stampFormat = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US);
                }
                if (fullDateFormat == null) {
                    fullDateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
                }
                Date startDate = new Date(trustedNow);
                header = stampFormat.format(startDate)
                        + "  === LOCKDOWN START type=" + type
                        + " start=" + fullDateFormat.format(startDate)
                        + " version=" + version + " ===";
                PENDING_LINES.clear();
                pendingResetHeader = header;
                writeScheduled = false;
            }
            final int gen = LOG_GEN.incrementAndGet();
            MAIN_HANDLER.removeCallbacks(THROTTLE_DISPATCH);
            final Context finalApp = app;
            IO_EXECUTOR.execute(() -> resetAndWriteHeaderOnIo(finalApp, gen));
        }
    }

    public static int nextQueryToken() {
        return QUERY_GEN.incrementAndGet();
    }

    public static void cancelPendingQueries() {
        QUERY_GEN.incrementAndGet();
    }

    public static void queryPageAsync(
            Context context,
            boolean includeVerbose,
            String query,
            int limit,
            int queryToken,
            PageCallback callback
    ) {
        init(context);
        final Context ctx = appContext != null ? appContext : context;
        if (ctx == null) {
            if (callback != null) {
                MAIN_HANDLER.post(() -> callback.onResult(new PageResult(Collections.emptyList(), false, 0, 0L)));
            }
            return;
        }
        final String queryLower = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        final int safeLimit = Math.max(PAGE_SIZE, limit);
        IO_EXECUTOR.execute(() -> {
            flushOnIo(ctx);
            if (queryToken != QUERY_GEN.get()) return;
            File[] ordered = getOrderedExistingFiles(ctx);
            long totalBytes = 0L;
            int totalLines = 0;
            for (File f : ordered) {
                if (queryToken != QUERY_GEN.get()) return;
                totalBytes += f.length();
                totalLines += countLinesCached(f);
            }
            List<String> reversed = new ArrayList<>(Math.min(safeLimit + 1, 1024));
            for (int i = ordered.length - 1; i >= 0 && reversed.size() <= safeLimit; i--) {
                if (queryToken != QUERY_GEN.get()) return;
                reverseCollectFromFile(ordered[i], includeVerbose, queryLower, safeLimit + 1, reversed, queryToken);
            }
            if (queryToken != QUERY_GEN.get()) return;
            boolean hasEarlier = reversed.size() > safeLimit;
            if (hasEarlier) {
                reversed = new ArrayList<>(reversed.subList(0, safeLimit));
            }
            Collections.reverse(reversed);
            final PageResult result = new PageResult(reversed, hasEarlier, totalLines, totalBytes);
            if (callback != null && queryToken == QUERY_GEN.get()) {
                MAIN_HANDLER.post(() -> {
                    if (queryToken == QUERY_GEN.get()) {
                        callback.onResult(result);
                    }
                });
            }
        });
    }

    public static void exportFullLogTempFileAsync(Context context, ExportCallback callback) {
        init(context);
        final Context ctx = appContext != null ? appContext : context;
        if (ctx == null) {
            if (callback != null) MAIN_HANDLER.post(() -> callback.onReady(null));
            return;
        }
        IO_EXECUTOR.execute(() -> {
            flushOnIo(ctx);
            File[] ordered = getOrderedExistingFiles(ctx);
            if (ordered.length == 0) {
                if (callback != null) MAIN_HANDLER.post(() -> callback.onReady(null));
                return;
            }
            File cacheDir = ctx.getCacheDir();
            if (cacheDir == null) {
                if (callback != null) MAIN_HANDLER.post(() -> callback.onReady(null));
                return;
            }
            File exportDir = new File(cacheDir, EXPORT_DIR);
            if (!exportDir.exists() && !exportDir.mkdirs()) {
                if (callback != null) MAIN_HANDLER.post(() -> callback.onReady(null));
                return;
            }
            File outFile = new File(exportDir, EXPORT_FILE_NAME);
            byte[] buf = new byte[32_768];
            boolean wroteAny = false;
            try (FileOutputStream fos = new FileOutputStream(outFile, false)) {
                for (File src : ordered) {
                    if (!src.isFile() || src.length() <= 0L) continue;
                    try (FileInputStream fis = new FileInputStream(src)) {
                        int n;
                        while ((n = fis.read(buf)) > 0) {
                            fos.write(buf, 0, n);
                            wroteAny = true;
                        }
                    }
                }
                fos.flush();
            } catch (Throwable ignored) {
                wroteAny = false;
            }
            final File finalOut = wroteAny && outFile.isFile() && outFile.length() > 0L ? outFile : null;
            if (callback != null) {
                MAIN_HANDLER.post(() -> callback.onReady(finalOut));
            }
        });
    }

    public static void generateTestLinesAsync(Context context, int count, Runnable onDone) {
        init(context);
        final Context ctx = appContext != null ? appContext : context;
        if (ctx == null) {
            if (onDone != null) MAIN_HANDLER.post(onDone);
            return;
        }
        final int safeCount = Math.max(1, count);
        final int gen = LOG_GEN.get();
        IO_EXECUTOR.execute(() -> {
            flushOnIo(ctx);
            File dir = ctx.getFilesDir();
            if (dir != null) {
                String stamp;
                synchronized (DebugLog.class) {
                    if (stampFormat == null) {
                        stampFormat = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US);
                    }
                    stamp = stampFormat.format(new Date());
                }
                SharedPreferences sp = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                String activeSlot = normalizeSlot(sp.getString(KEY_ACTIVE_SLOT, "a"));
                File activeFile = slotFile(dir, activeSlot);
                long currentLen = activeFile.isFile() ? activeFile.length() : 0L;
                BufferedOutputStream bos = null;
                try {
                    bos = new BufferedOutputStream(new FileOutputStream(activeFile, true), IO_BUFFER_BYTES);
                    for (int i = 1; i <= safeCount; i++) {
                        if (gen != LOG_GEN.get()) break;
                        String line = (i % 5 == 0)
                                ? (stamp + "  EVENT WSC #" + String.format(Locale.US, "%06d", i) + "\n")
                                : (stamp + "  TEST #" + String.format(Locale.US, "%06d", i) + " ok\n");
                        byte[] rowBytes = line.getBytes(StandardCharsets.UTF_8);
                        if (currentLen > 0L && currentLen + rowBytes.length > MAX_FILE_BYTES) {
                            bos.flush();
                            bos.close();
                            activeSlot = "a".equals(activeSlot) ? "b" : "a";
                            activeFile = slotFile(dir, activeSlot);
                            if (activeFile.exists()) {
                                //noinspection ResultOfMethodCallIgnored
                                activeFile.delete();
                            }
                            sp.edit().putString(KEY_ACTIVE_SLOT, activeSlot).commit();
                            currentLen = 0L;
                            bos = new BufferedOutputStream(new FileOutputStream(activeFile, true), IO_BUFFER_BYTES);
                        }
                        bos.write(rowBytes);
                        currentLen += rowBytes.length;
                    }
                    bos.flush();
                } catch (Throwable ignored) {
                } finally {
                    if (bos != null) {
                        try {
                            bos.close();
                        } catch (Throwable ignored) { }
                    }
                }
                invalidateCountCache();
            }
            if (onDone != null) {
                MAIN_HANDLER.post(onDone);
            }
        });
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
            PENDING_LINES.clear();
            pendingResetHeader = null;
            writeScheduled = false;
            ctx = appContext;
        }
        LOG_GEN.incrementAndGet();
        QUERY_GEN.incrementAndGet();
        MAIN_HANDLER.removeCallbacks(THROTTLE_DISPATCH);
        if (ctx != null) {
            IO_EXECUTOR.execute(() -> {
                deleteBothFilesOnIo(ctx);
                invalidateCountCache();
            });
        }
    }

    private static String compactLine(String raw) {
        if (raw == null) return "";
        String clean = raw.replace('\r', ' ').replace('\n', ' ').trim();
        if (clean.startsWith("EVENT ") || clean.startsWith("PENDING ") || clean.startsWith("IGNORE ")) {
            clean = clean
                    .replace("TYPE_WINDOW_STATE_CHANGED", "WSC")
                    .replace("TYPE_WINDOWS_CHANGED", "WC")
                    .replace("package=", "pkg=")
                    .replace("reason=", "r=")
                    .replace("reopenSeen=", "reopen=");
            if (clean.length() > VERBOSE_MAX_LEN) {
                clean = clean.substring(0, VERBOSE_MAX_LEN - 3) + "...";
            }
        }
        return clean;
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

    private static void resetAndWriteHeaderOnIo(Context ctx, int gen) {
        if (ctx == null || gen != LOG_GEN.get()) return;
        flushOnIo(ctx);
    }

    private static void deleteBothFilesOnIo(Context ctx) {
        File dir = ctx.getFilesDir();
        if (dir != null) {
            //noinspection ResultOfMethodCallIgnored
            new File(dir, FILE_A).delete();
            //noinspection ResultOfMethodCallIgnored
            new File(dir, FILE_B).delete();
        }
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_ACTIVE_SLOT, "a")
                .commit();
    }

    private static void flushOnIo(Context ctx) {
        if (ctx == null) return;
        String resetHeader;
        List<String> batch;
        int gen;
        synchronized (DebugLog.class) {
            resetHeader = pendingResetHeader;
            pendingResetHeader = null;
            if (resetHeader == null && PENDING_LINES.isEmpty()) return;
            batch = new ArrayList<>(PENDING_LINES.size() + (resetHeader != null ? 1 : 0));
            if (resetHeader != null) {
                batch.add(resetHeader);
            }
            batch.addAll(PENDING_LINES);
            PENDING_LINES.clear();
            gen = LOG_GEN.get();
        }
        if (resetHeader != null) {
            deleteBothFilesOnIo(ctx);
            invalidateCountCache();
        }
        if (batch.isEmpty()) return;
        File dir = ctx.getFilesDir();
        if (dir == null) return;

        SharedPreferences sp = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String activeSlot = normalizeSlot(sp.getString(KEY_ACTIVE_SLOT, "a"));
        File activeFile = slotFile(dir, activeSlot);
        long currentLen = activeFile.isFile() ? activeFile.length() : 0L;

        BufferedOutputStream bos = null;
        try {
            bos = new BufferedOutputStream(new FileOutputStream(activeFile, true), 16_384);
            for (int i = 0; i < batch.size(); i++) {
                if (gen != LOG_GEN.get()) break;
                byte[] rowBytes = (batch.get(i) + "\n").getBytes(StandardCharsets.UTF_8);
                if (currentLen > 0L && currentLen + rowBytes.length > MAX_FILE_BYTES) {
                    bos.flush();
                    bos.close();
                    activeSlot = "a".equals(activeSlot) ? "b" : "a";
                    activeFile = slotFile(dir, activeSlot);
                    if (activeFile.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        activeFile.delete();
                    }
                    sp.edit().putString(KEY_ACTIVE_SLOT, activeSlot).commit();
                    currentLen = 0L;
                    bos = new BufferedOutputStream(new FileOutputStream(activeFile, true), 16_384);
                }
                bos.write(rowBytes);
                currentLen += rowBytes.length;
            }
            bos.flush();
        } catch (Throwable ignored) {
        } finally {
            if (bos != null) {
                try {
                    bos.close();
                } catch (Throwable ignored) { }
            }
        }
        invalidateCountCache();
    }

    private static File[] getOrderedExistingFiles(Context ctx) {
        File dir = ctx.getFilesDir();
        if (dir == null) return new File[0];
        SharedPreferences sp = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String activeSlot = normalizeSlot(sp.getString(KEY_ACTIVE_SLOT, "a"));
        String olderSlot = "a".equals(activeSlot) ? "b" : "a";
        File older = slotFile(dir, olderSlot);
        File newer = slotFile(dir, activeSlot);
        boolean hasOlder = older.isFile() && older.length() > 0L;
        boolean hasNewer = newer.isFile() && newer.length() > 0L;
        if (hasOlder && hasNewer) return new File[]{older, newer};
        if (hasNewer) return new File[]{newer};
        if (hasOlder) return new File[]{older};
        return new File[0];
    }

    private static File slotFile(File dir, String slot) {
        return new File(dir, "b".equals(slot) ? FILE_B : FILE_A);
    }

    private static String normalizeSlot(String slot) {
        return "b".equals(slot) ? "b" : "a";
    }

    private static void invalidateCountCache() {
        synchronized (COUNT_CACHE_LOCK) {
            cachedCountA = -1;
            cachedCountB = -1;
        }
    }

    private static int countLinesCached(File file) {
        if (file == null || !file.isFile()) return 0;
        long len = file.length();
        if (len <= 0L) return 0;
        long mtime = file.lastModified();
        String name = file.getName();
        synchronized (COUNT_CACHE_LOCK) {
            if (FILE_A.equals(name) && len == cachedLenA && mtime == cachedMtimeA && cachedCountA >= 0) {
                return cachedCountA;
            }
            if (FILE_B.equals(name) && len == cachedLenB && mtime == cachedMtimeB && cachedCountB >= 0) {
                return cachedCountB;
            }
        }
        int count = 0;
        byte lastByte = 0;
        byte[] buf = new byte[IO_BUFFER_BYTES];
        try (FileInputStream fis = new FileInputStream(file)) {
            int n;
            while ((n = fis.read(buf)) > 0) {
                for (int i = 0; i < n; i++) {
                    if (buf[i] == (byte) '\n') {
                        count++;
                    }
                }
                lastByte = buf[n - 1];
            }
        } catch (Throwable ignored) { }
        if (lastByte != (byte) '\n') {
            count++;
        }
        synchronized (COUNT_CACHE_LOCK) {
            if (FILE_A.equals(name)) {
                cachedLenA = len;
                cachedMtimeA = mtime;
                cachedCountA = count;
            } else if (FILE_B.equals(name)) {
                cachedLenB = len;
                cachedMtimeB = mtime;
                cachedCountB = count;
            }
        }
        return count;
    }

    private static void reverseCollectFromFile(
            File file,
            boolean includeVerbose,
            String queryLower,
            int maxNeeded,
            List<String> outReversed,
            int queryToken
    ) {
        if (file == null || !file.isFile() || file.length() <= 0L) return;
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            long pos = raf.length();
            byte[] chunk = new byte[IO_BUFFER_BYTES];
            byte[] leftover = EMPTY_BYTES;
            while (pos > 0L && outReversed.size() < maxNeeded) {
                if (queryToken != QUERY_GEN.get()) return;
                long chunkStart = Math.max(0L, pos - chunk.length);
                int chunkLen = (int) (pos - chunkStart);
                raf.seek(chunkStart);
                raf.readFully(chunk, 0, chunkLen);

                int end = chunkLen;
                for (int i = chunkLen - 1; i >= 0; i--) {
                    if (chunk[i] == (byte) '\n') {
                        int sliceStart = i + 1;
                        int sliceLen = end - sliceStart;
                        if (sliceLen > 0 || leftover.length > 0) {
                            String row = decodeLine(chunk, sliceStart, sliceLen, leftover);
                            leftover = EMPTY_BYTES;
                            if (matchesFilter(row, includeVerbose, queryLower)) {
                                outReversed.add(row);
                                if (outReversed.size() >= maxNeeded) {
                                    return;
                                }
                            }
                        }
                        end = i;
                    }
                }
                if (end > 0 || leftover.length > 0) {
                    leftover = prependSlice(chunk, end, leftover);
                }
                pos = chunkStart;
            }
            if (leftover.length > 0 && outReversed.size() < maxNeeded && queryToken == QUERY_GEN.get()) {
                String row = new String(leftover, StandardCharsets.UTF_8);
                if (matchesFilter(row, includeVerbose, queryLower)) {
                    outReversed.add(row);
                }
            }
        } catch (Throwable ignored) { }
    }

    private static String decodeLine(byte[] chunk, int start, int len, byte[] leftover) {
        if (leftover.length == 0) {
            return new String(chunk, start, len, StandardCharsets.UTF_8);
        }
        byte[] combined = new byte[len + leftover.length];
        System.arraycopy(chunk, start, combined, 0, len);
        System.arraycopy(leftover, 0, combined, len, leftover.length);
        return new String(combined, StandardCharsets.UTF_8);
    }

    private static byte[] prependSlice(byte[] chunk, int len, byte[] leftover) {
        if (leftover.length == 0) {
            return Arrays.copyOfRange(chunk, 0, len);
        }
        int total = Math.min(16_384, len + leftover.length);
        int keepLeftover = Math.max(0, total - len);
        byte[] combined = new byte[len + keepLeftover];
        System.arraycopy(chunk, 0, combined, 0, len);
        if (keepLeftover > 0) {
            System.arraycopy(leftover, 0, combined, len, keepLeftover);
        }
        return combined;
    }

    private static boolean matchesFilter(String row, boolean includeVerbose, String queryLower) {
        if (row == null || row.isEmpty()) return false;
        if (!includeVerbose && isVerboseLine(row)) return false;
        if (queryLower == null || queryLower.isEmpty()) return true;
        return row.toLowerCase(Locale.ROOT).contains(queryLower);
    }

    private static String detectLockdownType(Context app, long trustedNow) {
        SharedPreferences r = app.getSharedPreferences("routine_data", Context.MODE_PRIVATE);
        boolean dailyActive = r.getBoolean("daily_enabled", false) && isDailyWindowActive(
                trustedNow,
                r.getString("start", "18:00"),
                r.getString("end", "22:00"),
                r.getString("timezone_id", "")
        );
        boolean scheduledActive = false;
        boolean examMode = false;
        try {
            JSONArray a = new JSONArray(r.getString("exams", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                String tzId = safeTzId(o.optString("timezoneId", ""));
                if (o.has("startDate") && o.has("endDate")) {
                    long sMs = parseDateTimeInTz(o.optString("startDate"), o.optString("startTime", "18:00"), tzId);
                    long eMs = parseDateTimeInTz(o.optString("endDate"), o.optString("endTime", "22:00"), tzId);
                    if (sMs > 0L && eMs > sMs && trustedNow >= sMs && trustedNow < eMs) {
                        scheduledActive = true;
                        if (o.optBoolean("examMode", false)) examMode = true;
                    }
                } else {
                    String[] dp = o.optString("date", "").trim().split("-");
                    if (dp.length != 3) continue;
                    Calendar s = Calendar.getInstance(TimeZone.getTimeZone(tzId));
                    s.setLenient(false);
                    s.set(Integer.parseInt(dp[0]), Integer.parseInt(dp[1]) - 1, Integer.parseInt(dp[2]), 0, 0, 0);
                    s.set(Calendar.MILLISECOND, 0);
                    s.add(Calendar.DAY_OF_YEAR, -1);
                    s.set(Calendar.HOUR_OF_DAY, 18);
                    Calendar e = (Calendar) s.clone();
                    e.add(Calendar.HOUR_OF_DAY, 4);
                    if (trustedNow >= s.getTimeInMillis() && trustedNow < e.getTimeInMillis()) {
                        scheduledActive = true;
                        examMode = true;
                    }
                }
            }
        } catch (Exception ignored) { }

        if (dailyActive && scheduledActive) return examMode ? "Daily+Exam" : "Daily+Scheduled";
        if (scheduledActive) return examMode ? "Exam" : "Scheduled";
        if (dailyActive) return "Daily";
        return "Quick";
    }

    private static boolean isDailyWindowActive(long trustedNow, String start, String finish, String timezoneId) {
        try {
            String[] sp = start.split(":");
            String[] fp = finish.split(":");
            if (sp.length != 2 || fp.length != 2) return false;
            int sh = Math.max(0, Math.min(23, Integer.parseInt(sp[0])));
            int sm = Math.max(0, Math.min(59, Integer.parseInt(sp[1])));
            int fh = Math.max(0, Math.min(23, Integer.parseInt(fp[0])));
            int fm = Math.max(0, Math.min(59, Integer.parseInt(fp[1])));
            TimeZone tz = TimeZone.getTimeZone(safeTzId(timezoneId));
            Calendar base = Calendar.getInstance(tz);
            base.setTimeInMillis(trustedNow);
            for (int back = 0; back <= 1; back++) {
                Calendar s = (Calendar) base.clone();
                s.add(Calendar.DAY_OF_YEAR, -back);
                s.set(Calendar.HOUR_OF_DAY, sh);
                s.set(Calendar.MINUTE, sm);
                s.set(Calendar.SECOND, 0);
                s.set(Calendar.MILLISECOND, 0);
                Calendar e = (Calendar) s.clone();
                e.set(Calendar.HOUR_OF_DAY, fh);
                e.set(Calendar.MINUTE, fm);
                if (fh * 60 + fm <= sh * 60 + sm) e.add(Calendar.DAY_OF_YEAR, 1);
                if (trustedNow >= s.getTimeInMillis() && trustedNow < e.getTimeInMillis()) {
                    return true;
                }
            }
        } catch (Exception ignored) { }
        return false;
    }

    private static long parseDateTimeInTz(String dateStr, String timeStr, String tzId) {
        try {
            String d = dateStr == null ? "" : dateStr.trim();
            String t = timeStr == null ? "00:00" : timeStr.trim();
            String[] dp = d.split("-");
            String[] tp = t.split(":");
            if (dp.length != 3 || tp.length != 2) return 0L;
            Calendar cal = Calendar.getInstance(TimeZone.getTimeZone(safeTzId(tzId)));
            cal.setLenient(false);
            cal.set(
                    Integer.parseInt(dp[0]),
                    Integer.parseInt(dp[1]) - 1,
                    Integer.parseInt(dp[2]),
                    Integer.parseInt(tp[0]),
                    Integer.parseInt(tp[1]),
                    0
            );
            cal.set(Calendar.MILLISECOND, 0);
            return cal.getTimeInMillis();
        } catch (Exception ignored) {
            return 0L;
        }
    }

    private static String safeTzId(String timezoneId) {
        return (timezoneId == null || timezoneId.trim().isEmpty())
                ? TimeZone.getDefault().getID()
                : timezoneId.trim();
    }
}