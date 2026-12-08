package com.sakib.portebo.update;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Html;
import android.util.Xml;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import com.sakib.portebo.AppConfig;
import com.sakib.portebo.PorteBoApp;
import com.sakib.portebo.message.MessageManager;
import com.sakib.portebo.overlay.DebugLog;
import com.sakib.portebo.service.AlarmScheduler;
import com.sakib.portebo.ui.LanguageManager;
import com.sakib.portebo.util.BengaliDateFormat;
import org.xmlpull.v1.XmlPullParser;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class UpdateManager {
    public interface UpdateCallback {
        void onUpdateResult(boolean hasUpdate, String latestVersion, String releaseNotes);
    }

    public interface ReleaseCallback {
        void done(boolean ok, String message, String downloadUrl);
    }

    public interface ProgressListener {
        void onProgress(int percent, String stage, String eta);
    }

    public static final class PendingUpdate {
        public final File apkFile;
        public final String versionName;
        public final long versionCode;

        PendingUpdate(File apkFile, String versionName, long versionCode) {
            this.apkFile = apkFile;
            this.versionName = versionName;
            this.versionCode = versionCode;
        }
    }

    private static final String PREFS_UPDATE = "portebo_update_prefs";
    private static final String KEY_PENDING_INSTALL = "pending_install";
    private static final String KEY_PENDING_APK_PATH = "pending_apk_path";
    private static final String KEY_NOTIFIED_VERSION_TAG = "notified_version_tag";
    private static final String KEY_PENDING_UPDATE_NOTICE = "pending_update_installed_notice";
    private static final String KEY_PRE_UPDATE_VERSION_CODE = "pre_update_version_code";
    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 20000;
    private static final long RETRY_DELAY_MS = 2000L;
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final AtomicBoolean DOWNLOADING = new AtomicBoolean(false);
    private static volatile String apkUrl = "";
    private static volatile String lastCheckError = "";

    private static final class TagResult {
        final String tag;
        final int httpCode;
        final String error;
        final String detail;
        final IOException ioException;

        TagResult(String tag, int httpCode, String error, String detail, IOException ioException) {
            this.tag = tag;
            this.httpCode = httpCode;
            this.error = error;
            this.detail = detail;
            this.ioException = ioException;
        }
    }

    public static String getLastCheckError() {
        return lastCheckError;
    }

    private UpdateManager() {
    }

    public static void init(Context context) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();
        AlarmScheduler.scheduleDailyUpdateCheck(appContext);
        AlarmScheduler.scheduleSetupReminderIfNeeded(appContext);
        checkForUpdate(appContext, null);
        MessageManager.refreshReleases(appContext);
    }

    private static String normalizeTagKey(String versionOrTag) {
        return versionOrTag == null ? "" : versionOrTag.trim().replaceFirst("^[vV]", "");
    }

    public static boolean isVersionNotified(Context context, String versionOrTag) {
        if (context == null) return false;
        String normalized = normalizeTagKey(versionOrTag);
        if (normalized.isEmpty()) return false;
        String saved = updatePrefs(context).getString(KEY_NOTIFIED_VERSION_TAG, "");
        return normalized.equals(normalizeTagKey(saved));
    }

    public static void markVersionNotified(Context context, String versionOrTag) {
        if (context == null) return;
        String normalized = normalizeTagKey(versionOrTag);
        if (normalized.isEmpty()) return;
        updatePrefs(context).edit()
                .putString(KEY_NOTIFIED_VERSION_TAG, normalized)
                .apply();
    }

    public static void markPendingUpdateNotice(Context context) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();
        updatePrefs(appContext).edit()
                .putBoolean(KEY_PENDING_UPDATE_NOTICE, true)
                .putLong(KEY_PRE_UPDATE_VERSION_CODE, getInstalledVersionCode(appContext))
                .commit();
    }

    public static boolean consumePendingUpdateSuccess(Context context) {
        if (context == null) return false;
        Context appContext = context.getApplicationContext();
        SharedPreferences prefs = updatePrefs(appContext);
        if (!prefs.getBoolean(KEY_PENDING_UPDATE_NOTICE, false)) {
            return false;
        }
        long fromVersionCode = prefs.getLong(KEY_PRE_UPDATE_VERSION_CODE, -1L);
        prefs.edit()
                .remove(KEY_PENDING_UPDATE_NOTICE)
                .remove(KEY_PRE_UPDATE_VERSION_CODE)
                .commit();
        return fromVersionCode < 0L || getInstalledVersionCode(appContext) > fromVersionCode;
    }

    public static void openReleasePage(Context context) {
        if (context == null) return;
        String url = "https://github.com/"
                + AppConfig.GITHUB_OWNER + "/" + AppConfig.GITHUB_REPO + "/releases/latest";
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        if (!(context instanceof Activity)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        try {
            context.startActivity(intent);
        } catch (ActivityNotFoundException ignored) {
            boolean bn = LanguageManager.BANGLA.equals(LanguageManager.getLanguage(context));
            Toast.makeText(
                    context.getApplicationContext(),
                    bn ? "রিলিজ পেজ খোলার জন্য কোনো ব্রাউজার পাওয়া যায়নি।" : "No browser app found to open the release page.",
                    Toast.LENGTH_SHORT
            ).show();
        }
    }

    public static long getInstalledVersionCode(Context context) {
        try {
            PackageInfo packageInfo = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            if (Build.VERSION.SDK_INT >= 28) {
                return packageInfo.getLongVersionCode();
            }
            return packageInfo.versionCode;
        } catch (Exception ignored) {
            return 2L;
        }
    }

    public static String getCurrentVersionName(Context context) {
        try {
            String versionName = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0)
                    .versionName;
            return versionName == null ? "1.1" : versionName;
        } catch (Exception ignored) {
            return "1.1";
        }
    }

    private static SharedPreferences updatePrefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_UPDATE, Context.MODE_PRIVATE);
    }

    public static void savePendingInstall(Context context, String apkPath) {
        if (context == null || apkPath == null || apkPath.trim().isEmpty()) return;
        updatePrefs(context).edit()
                .putBoolean(KEY_PENDING_INSTALL, true)
                .putString(KEY_PENDING_APK_PATH, apkPath)
                .commit();
    }

    public static void clearPendingInstall(Context context) {
        if (context == null) return;
        updatePrefs(context).edit()
                .remove(KEY_PENDING_INSTALL)
                .remove(KEY_PENDING_APK_PATH)
                .commit();
    }

    public static boolean hasPendingInstall(Context context) {
        return context != null && updatePrefs(context).getBoolean(KEY_PENDING_INSTALL, false);
    }

    public static String getPendingApkPath(Context context) {
        return context == null ? "" : updatePrefs(context).getString(KEY_PENDING_APK_PATH, "");
    }

    public static PendingUpdate getValidPendingUpdate(Context context) {
        if (context == null) return null;
        Context appContext = context.getApplicationContext();
        if (!hasPendingInstall(appContext)) {
            return null;
        }
        String path = getPendingApkPath(appContext);
        if (path == null || path.trim().isEmpty()) {
            clearPendingInstall(appContext);
            return null;
        }
        File apkFile = new File(path);
        if (!apkFile.isFile() || apkFile.length() < 1024L) {
            clearPendingInstall(appContext);
            return null;
        }
        PackageManager pm = appContext.getPackageManager();
        PackageInfo archiveInfo = pm.getPackageArchiveInfo(apkFile.getAbsolutePath(), 0);
        if (archiveInfo == null || !appContext.getPackageName().equals(archiveInfo.packageName)) {
            clearPendingInstall(appContext);
            return null;
        }
        long apkVersionCode = Build.VERSION.SDK_INT >= 28
                ? archiveInfo.getLongVersionCode()
                : archiveInfo.versionCode;
        if (apkVersionCode <= getInstalledVersionCode(appContext)) {
            clearPendingInstall(appContext);
            return null;
        }
        String versionName = archiveInfo.versionName == null ? "" : archiveInfo.versionName;
        return new PendingUpdate(apkFile, versionName, apkVersionCode);
    }

    public static Intent createInstallIntent(Context context, File apkFile) {
        Context appContext = context.getApplicationContext();
        Uri contentUri = FileProvider.getUriForFile(
                appContext,
                appContext.getPackageName() + ".fileprovider",
                apkFile
        );
        Intent installIntent = new Intent(Intent.ACTION_VIEW);
        installIntent.setDataAndType(contentUri, "application/vnd.android.package-archive");
        installIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return installIntent;
    }

    public static boolean installApk(Context context, File apkFile) {
        if (context == null || apkFile == null || !apkFile.isFile()) return false;
        Context appContext = context.getApplicationContext();
        if (Build.VERSION.SDK_INT >= 26 && !appContext.getPackageManager().canRequestPackageInstalls()) {
            savePendingInstall(appContext, apkFile.getAbsolutePath());
            Intent settingsIntent = new Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + appContext.getPackageName())
            );
            if (!(context instanceof Activity)) {
                settingsIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            UpdateNotificationManager.hide(appContext);
            Runnable openSettings = () -> context.startActivity(settingsIntent);
            if (Looper.myLooper() == Looper.getMainLooper()) {
                openSettings.run();
            } else {
                MAIN.post(openSettings);
            }
            return false;
        }

        Intent installIntent = createInstallIntent(appContext, apkFile);
        clearPendingInstall(appContext);
        markPendingUpdateNotice(appContext);
        Runnable launchInstaller = () -> {
            UpdateNotificationManager.showInstalling(appContext);
            appContext.startActivity(installIntent);
            MAIN.postDelayed(() -> UpdateNotificationManager.hide(appContext), 5000L);
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            launchInstaller.run();
        } else {
            MAIN.post(launchInstaller);
        }
        return true;
    }

    public static void checkForUpdate(Context context, UpdateCallback callback) {
        Context appContext = context.getApplicationContext();
        EXEC.execute(() -> {
            long startMs = System.currentTimeMillis();
            boolean hasUpdate = false;
            String latestVersion = getCurrentVersionName(appContext);
            String releaseNotes = "";

            TagResult tagResult = resolveLatestTag(appContext);
            if (tagResult.error.isEmpty()) {
                lastCheckError = "";
                apkUrl = buildDownloadUrl(tagResult.tag);
                String strippedTag = tagResult.tag.replaceFirst("^[vV]", "");
                if (compare(strippedTag, latestVersion) > 0) {
                    hasUpdate = true;
                    latestVersion = strippedTag;
                    releaseNotes = fetchReleaseNotesFromAtom(appContext, tagResult.tag);
                    String expectedId = "release_" + tagResult.tag;
                    boolean hasHistoryEntry = false;
                    for (MessageManager.MessageItem item : MessageManager.getHistory(appContext)) {
                        if (expectedId.equals(item.id)) {
                            hasHistoryEntry = true;
                            break;
                        }
                    }
                    if (!hasHistoryEntry) {
                        MessageManager.refreshReleases(appContext, true);
                    }
                }
                long elapsedMs = System.currentTimeMillis() - startMs;
                DebugLog.add("UpdateCheck: " + (hasUpdate ? "update_available" : "up_to_date")
                        + " http=" + tagResult.httpCode
                        + " tag=" + tagResult.tag
                        + " ms=" + elapsedMs);
            } else {
                lastCheckError = tagResult.error;
                long elapsedMs = System.currentTimeMillis() - startMs;
                DebugLog.add("UpdateCheck: failed(" + tagResult.error + ")"
                        + " " + tagResult.detail
                        + " tag=-"
                        + " ms=" + elapsedMs);
            }

            final boolean result = hasUpdate;
            final String resultVersion = latestVersion;
            final String resultNotes = releaseNotes;
            MAIN.post(() -> {
                if (callback != null) {
                    callback.onUpdateResult(result, resultVersion, resultNotes);
                }
            });
        });
    }

    private static String buildUserAgent(Context appContext) {
        return "PorteBo/" + getCurrentVersionName(appContext) + " (Android)";
    }

    private static String buildDownloadUrl(String tag) {
        return "https://github.com/"
                + AppConfig.GITHUB_OWNER + "/" + AppConfig.GITHUB_REPO
                + "/releases/download/" + tag + "/PorteBo-" + tag + ".apk";
    }

    private static TagResult resolveLatestTag(Context appContext) {
        String latestUrl = "https://github.com/"
                + AppConfig.GITHUB_OWNER + "/" + AppConfig.GITHUB_REPO + "/releases/latest";
        String userAgent = buildUserAgent(appContext);

        for (int attempt = 0; attempt < 2; attempt++) {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(latestUrl).openConnection();
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
                connection.setReadTimeout(READ_TIMEOUT_MS);
                connection.setRequestProperty("User-Agent", userAgent);
                int code = connection.getResponseCode();
                if (code == HttpURLConnection.HTTP_MOVED_PERM || code == HttpURLConnection.HTTP_MOVED_TEMP) {
                    String location = connection.getHeaderField("Location");
                    String tag = extractTagFromLocation(location);
                    if (tag.isEmpty()) {
                        return new TagResult("", code, "parse", "http=" + code, null);
                    }
                    return new TagResult(tag, code, "", "http=" + code, null);
                }
                return new TagResult("", code, "http_" + code, "http=" + code, null);
            } catch (IOException e) {
                if (attempt == 0) {
                    try {
                        Thread.sleep(RETRY_DELAY_MS);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        return new TagResult("", 0, classifyIoError(e), e.getClass().getSimpleName(), e);
                    }
                    continue;
                }
                return new TagResult("", 0, classifyIoError(e), e.getClass().getSimpleName(), e);
            } catch (Exception e) {
                return new TagResult("", 0, "parse", e.getClass().getSimpleName(), null);
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        }
        return new TagResult("", 0, "network", "unknown", null);
    }

    private static String extractTagFromLocation(String location) {
        if (location == null) return "";
        String clean = location.trim();
        int queryIdx = clean.indexOf('?');
        if (queryIdx >= 0) clean = clean.substring(0, queryIdx);
        int hashIdx = clean.indexOf('#');
        if (hashIdx >= 0) clean = clean.substring(0, hashIdx);
        while (clean.endsWith("/")) {
            clean = clean.substring(0, clean.length() - 1);
        }
        int slashIdx = clean.lastIndexOf('/');
        String segment = slashIdx >= 0 ? clean.substring(slashIdx + 1).trim() : clean;
        if (segment.isEmpty()
                || "releases".equalsIgnoreCase(segment)
                || "latest".equalsIgnoreCase(segment)) {
            return "";
        }
        return segment;
    }

    private static String classifyIoError(IOException e) {
        if (e instanceof java.net.UnknownHostException) return "dns";
        if (e instanceof java.net.SocketTimeoutException) return "timeout";
        return "network";
    }

    private static String fetchReleaseNotesFromAtom(Context appContext, String tag) {
        if (tag == null || tag.trim().isEmpty()) return "";
        String atomUrl = "https://github.com/"
                + AppConfig.GITHUB_OWNER + "/" + AppConfig.GITHUB_REPO + "/releases.atom";
        String userAgent = buildUserAgent(appContext);
        String targetSuffix = "/tag/" + tag.trim();

        for (int attempt = 0; attempt < 2; attempt++) {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(atomUrl).openConnection();
                connection.setInstanceFollowRedirects(true);
                connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
                connection.setReadTimeout(READ_TIMEOUT_MS);
                connection.setRequestProperty("User-Agent", userAgent);
                connection.setRequestProperty("Accept", "application/atom+xml, application/xml, text/xml");

                if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                    return "";
                }

                try (InputStream input = new BufferedInputStream(connection.getInputStream())) {
                    return parseAtomReleaseNotes(input, targetSuffix);
                }
            } catch (IOException e) {
                if (attempt == 0) {
                    try {
                        Thread.sleep(RETRY_DELAY_MS);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        return "";
                    }
                    continue;
                }
                return "";
            } catch (Exception ignored) {
                return "";
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        }
        return "";
    }

    private static String parseAtomReleaseNotes(InputStream input, String targetSuffix) throws Exception {
        XmlPullParser parser = Xml.newPullParser();
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
        parser.setInput(input, "UTF-8");

        boolean inEntry = false;
        boolean matchesTag = false;
        String contentHtml = "";

        int eventType = parser.getEventType();
        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG) {
                String name = parser.getName();
                if ("entry".equals(name)) {
                    inEntry = true;
                    matchesTag = false;
                    contentHtml = "";
                } else if (inEntry && "link".equals(name)) {
                    String href = parser.getAttributeValue(null, "href");
                    if (href != null) {
                        String cleanHref = href.trim();
                        while (cleanHref.endsWith("/")) {
                            cleanHref = cleanHref.substring(0, cleanHref.length() - 1);
                        }
                        if (cleanHref.endsWith(targetSuffix)) {
                            matchesTag = true;
                        }
                    }
                } else if (inEntry && "content".equals(name)) {
                    contentHtml = parser.nextText();
                }
            } else if (eventType == XmlPullParser.END_TAG) {
                if ("entry".equals(parser.getName())) {
                    if (inEntry && matchesTag) {
                        if (contentHtml == null || contentHtml.trim().isEmpty()) {
                            return "";
                        }
                        CharSequence spanned = Build.VERSION.SDK_INT >= 24
                                ? Html.fromHtml(contentHtml, Html.FROM_HTML_MODE_LEGACY)
                                : Html.fromHtml(contentHtml);
                        return spanned.toString().trim();
                    }
                    inEntry = false;
                    matchesTag = false;
                    contentHtml = "";
                }
            }
            eventType = parser.next();
        }
        return "";
    }

    private static int compare(String firstVersion, String secondVersion) {
        try {
            String[] first = firstVersion.replaceFirst("^[vV]", "").split("\\.");
            String[] second = secondVersion.replaceFirst("^[vV]", "").split("\\.");
            int length = Math.max(first.length, second.length);
            for (int i = 0; i < length; i++) {
                int firstNumber = i < first.length ? Integer.parseInt(first[i]) : 0;
                int secondNumber = i < second.length ? Integer.parseInt(second[i]) : 0;
                if (firstNumber != secondNumber) {
                    return firstNumber > secondNumber ? 1 : -1;
                }
            }
            return 0;
        } catch (Exception ignored) {
            return firstVersion.compareTo(secondVersion);
        }
    }

    public static void downloadAndInstall(Context context, String url, ReleaseCallback callback) {
        downloadAndInstall(context, url, null, callback);
    }

    public static void downloadAndInstall(Context context, String url, ProgressListener progressListener, ReleaseCallback callback) {
        Context appContext = context.getApplicationContext();
        if (!DOWNLOADING.compareAndSet(false, true)) {
            boolean bn = LanguageManager.BANGLA.equals(LanguageManager.getLanguage(appContext));
            String busyMessage = bn
                    ? "একটি Update ইতিমধ্যে ডাউনলোড হচ্ছে।"
                    : "An update download is already in progress.";
            MAIN.post(() -> {
                if (callback != null) {
                    callback.done(false, busyMessage, apkUrl);
                }
            });
            return;
        }
        WeakReference<Activity> activityRef = new WeakReference<>(context instanceof Activity ? (Activity) context : null);
        try {
            EXEC.execute(() -> {
                boolean bn = LanguageManager.BANGLA.equals(LanguageManager.getLanguage(appContext));
            boolean success = false;
            String message = bn ? "Update ফাইল ডাউনলোড করা যায়নি।" : "Could not download the update file.";
            HttpURLConnection connection = null;
            File apkFile = null;
            try {
                String targetUrl = url == null || url.trim().isEmpty() ? apkUrl : url.trim();
                if (targetUrl.isEmpty()) {
                    TagResult tagResult = resolveLatestTag(appContext);
                    if (tagResult.error.isEmpty()) {
                        lastCheckError = "";
                        targetUrl = buildDownloadUrl(tagResult.tag);
                        apkUrl = targetUrl;
                    } else {
                        lastCheckError = tagResult.error;
                        if (tagResult.ioException != null) {
                            throw tagResult.ioException;
                        }
                    }
                }
                if (targetUrl.isEmpty()) {
                    throw new IllegalStateException("no_apk_asset");
                }

                String startLabel = bn ? "ডাউনলোড শুরু হচ্ছে…" : "Starting download…";
                UpdateNotificationManager.showProgress(appContext, 0, 0, startLabel, null);
                notifyProgress(progressListener, 0, startLabel, null);

                connection = (HttpURLConnection) new URL(targetUrl).openConnection();
                connection.setInstanceFollowRedirects(true);
                connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
                connection.setReadTimeout(READ_TIMEOUT_MS);
                connection.setRequestProperty("User-Agent", buildUserAgent(appContext));
                int responseCode = connection.getResponseCode();
                if (responseCode != 200) {
                    throw new IllegalStateException("http_" + responseCode);
                }

                File updateFolder = new File(appContext.getCacheDir(), "updates");
                if (!updateFolder.exists() && !updateFolder.mkdirs()) {
                    throw new IllegalStateException("cache_unavailable");
                }
                apkFile = new File(updateFolder, "portebo-update.apk");

                long fileLength = Build.VERSION.SDK_INT >= 24
                        ? connection.getContentLengthLong()
                        : connection.getContentLength();
                long totalBytes = 0L;
                long startTime = System.currentTimeMillis();
                long lastNotifyTime = 0L;

                try (
                        InputStream input = new BufferedInputStream(connection.getInputStream());
                        FileOutputStream output = new FileOutputStream(apkFile)
                ) {
                    byte[] buffer = new byte[16384];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        totalBytes += count;
                        output.write(buffer, 0, count);
                        long now = System.currentTimeMillis();
                        if (now - lastNotifyTime >= 180L || (fileLength > 0L && totalBytes >= fileLength)) {
                            lastNotifyTime = now;
                            if (fileLength > 0L) {
                                int progress = (int) Math.min(100L, (totalBytes * 100L) / fileLength);
                                long timeTaken = Math.max(1L, now - startTime);
                                long etaMillis = (timeTaken * Math.max(0L, fileLength - totalBytes)) / Math.max(1L, totalBytes);
                                int etaSeconds = (int) (etaMillis / 1000L);
                                String pct = BengaliDateFormat.digits(appContext, progress + "%");
                                String stage = bn
                                        ? "Update ডাউনলোড হচ্ছে… " + pct
                                        : "Downloading update… " + pct;
                                String etaText = etaSeconds > 0
                                        ? BengaliDateFormat.digits(appContext, String.valueOf(etaSeconds)) + (bn ? " সেকেন্ড বাকি" : "s left")
                                        : (bn ? "প্রায় শেষ…" : "Almost done…");
                                UpdateNotificationManager.showProgress(appContext, progress, 100, stage, etaText);
                                notifyProgress(progressListener, progress, stage, etaText);
                            } else {
                                long kb = totalBytes / 1024L;
                                String stage = bn
                                        ? "Update ডাউনলোড হচ্ছে (" + BengaliDateFormat.digits(appContext, String.valueOf(kb)) + " KB)…"
                                        : "Downloading update (" + kb + " KB)…";
                                UpdateNotificationManager.showProgress(appContext, 0, 0, stage, null);
                                notifyProgress(progressListener, 0, stage, null);
                            }
                        }
                    }
                    output.flush();
                }

                String verifying = bn ? "APK যাচাই হচ্ছে…" : "Verifying APK…";
                UpdateNotificationManager.showProgress(appContext, 100, 100, verifying, null);
                notifyProgress(progressListener, 100, verifying, null);

                if (!apkFile.isFile() || apkFile.length() < 1024L) {
                    throw new IllegalStateException("empty_apk");
                }
                PackageInfo archiveInfo = appContext.getPackageManager().getPackageArchiveInfo(apkFile.getAbsolutePath(), 0);
                if (archiveInfo == null) {
                    throw new IllegalStateException("invalid_apk");
                }
                if (!appContext.getPackageName().equals(archiveInfo.packageName)) {
                    throw new IllegalStateException("wrong_package");
                }
                long apkVersionCode = Build.VERSION.SDK_INT >= 28
                        ? archiveInfo.getLongVersionCode()
                        : archiveInfo.versionCode;
                if (apkVersionCode <= getInstalledVersionCode(appContext)) {
                    throw new IllegalStateException("not_newer");
                }

                final File downloadedApk = apkFile;
                final Activity hostActivity = activityRef.get();
                final Context launchCtx = (hostActivity != null && !hostActivity.isFinishing())
                        ? hostActivity
                        : appContext;
                boolean canInstallNow = Build.VERSION.SDK_INT < 26
                        || appContext.getPackageManager().canRequestPackageInstalls();

                if (PorteBoApp.isAppVisible()) {
                    if (canInstallNow) {
                        String opening = bn ? "ইনস্টলার খোলা হচ্ছে…" : "Opening installer…";
                        notifyProgress(progressListener, 100, opening, null);
                    }
                    MAIN.post(() -> installApk(launchCtx, downloadedApk));
                    success = canInstallNow;
                    if (canInstallNow) {
                        message = bn
                                ? "Android installer ওপেন হয়েছে। Install কনফার্ম করো।"
                                : "Android installer opened. Confirm installation.";
                    } else {
                        message = bn
                                ? "এই App থেকে APK ইনস্টল Allow করে ফিরে এসো।"
                                : "Allow APK installation from this app, then return to install.";
                    }
                } else if (UpdateNotificationManager.areNotificationsEnabled(appContext)) {
                    if (!canInstallNow) {
                        savePendingInstall(appContext, downloadedApk.getAbsolutePath());
                    } else {
                        clearPendingInstall(appContext);
                        markPendingUpdateNotice(appContext);
                    }
                    Intent installIntent = createInstallIntent(appContext, downloadedApk);
                    UpdateNotificationManager.showInstallReady(appContext, installIntent);
                    success = true;
                    message = bn
                            ? "Update ডাউনলোড হয়েছে। Notification ট্যাপ করে Install করো।"
                            : "Update downloaded. Tap the notification to install.";
                } else {
                    savePendingInstall(appContext, downloadedApk.getAbsolutePath());
                    UpdateNotificationManager.hide(appContext);
                    success = true;
                    message = bn
                            ? "Update ডাউনলোড হয়েছে। App খুললে Install অপশন দেখাবে।"
                            : "Update downloaded. Reopen the app to install.";
                }
            } catch (Exception exception) {
                if (exception instanceof java.net.UnknownHostException
                        || exception instanceof java.net.ConnectException
                        || exception instanceof java.net.SocketTimeoutException) {
                    message = bn ? "ইন্টারনেট কানেকশনে সমস্যা — আবার চেষ্টা করো।" : "Network connection error. Please try again.";
                } else if (exception instanceof SecurityException) {
                    message = bn ? "APK ইনস্টল পারমিশন নেই।" : "Missing APK installation permission.";
                } else if (exception instanceof android.content.ActivityNotFoundException) {
                    message = bn ? "এই ফোনে APK installer খোলা যায়নি।" : "Could not open the APK installer.";
                } else if ("no_apk_asset".equals(exception.getMessage())) {
                    message = bn ? "GitHub release-এ কোনো APK পাওয়া যায়নি।" : "No APK file was found in the GitHub release.";
                } else if ("invalid_apk".equals(exception.getMessage()) || "empty_apk".equals(exception.getMessage())) {
                    message = bn ? "ডাউনলোড করা ফাইলটি সঠিক APK নয়।" : "The downloaded file is not a valid APK.";
                } else if ("wrong_package".equals(exception.getMessage())) {
                    message = bn ? "এই APK-টি Porte Bo!-এর নয়।" : "This APK is not for Porte Bo!.";
                } else if ("not_newer".equals(exception.getMessage())) {
                    message = bn ? "নতুন APK ভার্সন বর্তমানের চেয়ে নতুন নয়।" : "The downloaded APK is not newer than the installed version.";
                }
                UpdateNotificationManager.showError(appContext, message);
                if (apkFile != null && apkFile.exists()) {
                    apkFile.delete();
                }
            } finally {
                    if (connection != null) {
                        connection.disconnect();
                    }
                    DOWNLOADING.set(false);
                }

                final boolean result = success;
                final String resultMessage = message;
                MAIN.post(() -> {
                    if (callback != null) {
                        callback.done(result, resultMessage, apkUrl);
                    }
                });
            });
        } catch (Throwable t) {
            DOWNLOADING.set(false);
            throw t;
        }
    }

    private static void notifyProgress(ProgressListener listener, int percent, String stage, String eta) {
        if (listener == null) return;
        MAIN.post(() -> listener.onProgress(percent, stage, eta));
    }
}