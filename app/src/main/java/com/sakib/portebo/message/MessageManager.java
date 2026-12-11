package com.sakib.portebo.message;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.text.Html;
import android.util.Xml;
import com.sakib.portebo.AppConfig;
import com.sakib.portebo.overlay.DebugLog;
import com.sakib.portebo.update.UpdateManager;
import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;
import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MessageManager {
    private static final String PREF = "portebo_messages";
    private static final String KEY_LAST_REFRESH_MS = "last_releases_refresh_ms";
    private static final String KEY_ETAG = "releases_etag";
    private static final long REFRESH_INTERVAL_MS = 6L * 60L * 60L * 1000L;
    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 20000;
    private static final long RETRY_DELAY_MS = 2000L;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();

    private MessageManager() { }

    public static class MessageItem {
        public String id, title, content, date, category;

        public MessageItem(String i, String t, String c, String d) {
            id = i;
            title = t;
            content = c;
            date = d;
            category = "Update";
        }

        public MessageItem(String i, String t, String c, String d, String cat) {
            this(i, t, c, d);
            category = cat;
        }
    }

    private static final class FeedEntry {
        final String tag, title, body, date;

        FeedEntry(String tag, String title, String body, String date) {
            this.tag = tag;
            this.title = title;
            this.body = body;
            this.date = date;
        }
    }

    public static List<MessageItem> getHistory(Context context) {
        SharedPreferences p = context.getSharedPreferences(PREF, 0);
        List<MessageItem> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString("history", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new MessageItem(
                        o.optString("id"),
                        o.optString("title"),
                        o.optString("content"),
                        o.optString("date"),
                        o.optString("category", "Update")
                ));
            }
        } catch (Exception ignored) { }
        return out;
    }

    public static synchronized void addHistory(Context c, String id, String title, String body, String category) {
        addHistory(c, id, title, body, category, new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(new Date()));
    }

    private static synchronized void addHistory(Context c, String id, String title, String body, String category, String date) {
        try {
            List<MessageItem> old = getHistory(c);
            for (MessageItem x : old) {
                if (id.equals(x.id)) return;
            }
            JSONArray a = new JSONArray();
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("title", title);
            o.put("content", body);
            o.put("category", category);
            o.put("date", date);
            a.put(o);
            for (MessageItem x : old) {
                if (id.equals(x.id)) continue;
                JSONObject j = new JSONObject();
                j.put("id", x.id);
                j.put("title", x.title);
                j.put("content", x.content);
                j.put("category", x.category);
                j.put("date", x.date);
                a.put(j);
                if (a.length() >= 100) break;
            }
            SharedPreferences pref = c.getSharedPreferences(PREF, 0);
            int unread = pref.getInt("unread", old.size());
            pref.edit().putString("history", a.toString()).putInt("unread", unread + 1).apply();
        } catch (Exception ignored) { }
    }

    public static int getUnreadCount(Context c) {
        return c.getSharedPreferences(PREF, 0).getInt("unread", 0);
    }

    public static void markAllAsRead(Context c) {
        c.getSharedPreferences(PREF, 0).edit().putInt("unread", 0).apply();
    }

    public static String getReleaseNotesForVersion(Context context, String versionName) {
        if (context == null || versionName == null || versionName.trim().isEmpty()) {
            return "";
        }
        String target = versionName.trim().replaceFirst("^[vV]", "");
        for (MessageItem item : getHistory(context)) {
            if (item == null || item.id == null || !item.id.startsWith("release_")) {
                continue;
            }
            String tag = item.id.substring("release_".length()).trim().replaceFirst("^[vV]", "");
            if (tag.equalsIgnoreCase(target) || compareVersionNames(tag, target) == 0) {
                return item.content == null ? "" : item.content.trim();
            }
        }
        return "";
    }

    public static boolean hasNewReleaseItem(Context context) {
        if (context == null) return false;
        String current = UpdateManager.getCurrentVersionName(context);
        List<MessageItem> items = getHistory(context);
        for (MessageItem item : items) {
            if (item == null || item.id == null || !item.id.startsWith("release_")) continue;
            String ver = item.id.substring("release_".length());
            if (compareVersionNames(ver, current) > 0) {
                return true;
            }
        }
        return false;
    }

    private static int compareVersionNames(String a, String b) {
        try {
            String[] x = (a == null ? "" : a).trim().replaceFirst("^[vV]", "").split("\\.");
            String[] y = (b == null ? "" : b).trim().replaceFirst("^[vV]", "").split("\\.");
            for (int i = 0; i < Math.max(x.length, y.length); i++) {
                String xs = i < x.length ? x[i].replaceAll("[^0-9]", "") : "";
                String ys = i < y.length ? y[i].replaceAll("[^0-9]", "") : "";
                int q = xs.isEmpty() ? 0 : Integer.parseInt(xs);
                int r = ys.isEmpty() ? 0 : Integer.parseInt(ys);
                if (q != r) return q > r ? 1 : -1;
            }
            return 0;
        } catch (Exception e) {
            return String.valueOf(a).compareTo(String.valueOf(b));
        }
    }

    public static void refreshReleases(Context c) {
        refreshReleases(c, false);
    }

    public static void refreshReleases(Context c, boolean force) {
        if (c == null) return;
        Context appContext = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        IO.execute(() -> {
            SharedPreferences pref = appContext.getSharedPreferences(PREF, 0);
            long now = System.currentTimeMillis();
            long lastRefresh = pref.getLong(KEY_LAST_REFRESH_MS, 0L);
            List<MessageItem> currentHistory = getHistory(appContext);
            if (!force && !currentHistory.isEmpty() && lastRefresh > 0L && now >= lastRefresh && (now - lastRefresh) < REFRESH_INTERVAL_MS) {
                return;
            }

            Set<String> existingIds = new HashSet<>();
            for (MessageItem item : currentHistory) {
                if (item.id != null) {
                    existingIds.add(item.id);
                }
            }

            String savedEtag = pref.getString(KEY_ETAG, "");
            String apiUrl = "https://api.github.com/repos/" + AppConfig.GITHUB_OWNER + "/" + AppConfig.GITHUB_REPO + "/releases?per_page=100";
            String apiError = "";

            for (int attempt = 0; attempt < 2; attempt++) {
                HttpURLConnection conn = null;
                try {
                    conn = (HttpURLConnection) new URL(apiUrl).openConnection();
                    conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
                    conn.setReadTimeout(READ_TIMEOUT_MS);
                    conn.setRequestProperty("Accept", "application/vnd.github+json");
                    conn.setRequestProperty("User-Agent", "PorteBo-Android");
                    if (savedEtag != null && !savedEtag.isEmpty()) {
                        conn.setRequestProperty("If-None-Match", savedEtag);
                    }

                    int code = conn.getResponseCode();
                    if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                        pref.edit().putLong(KEY_LAST_REFRESH_MS, System.currentTimeMillis()).apply();
                        DebugLog.add("ReleasesRefresh: api 304 added=0");
                        return;
                    }
                    if (code == HttpURLConnection.HTTP_OK) {
                        JSONArray a = new JSONArray(read(conn));
                        int added = 0;
                        for (int i = a.length() - 1; i >= 0; i--) {
                            JSONObject r = a.getJSONObject(i);
                            String tag = r.optString("tag_name");
                            if (tag == null || tag.trim().isEmpty()) continue;
                            String title = r.optString("name", tag);
                            if (title == null || title.trim().isEmpty()) title = tag;
                            String body = r.optString("body", "");
                            String date = r.optString("published_at", "");
                            String id = "release_" + tag;
                            if (existingIds.add(id)) {
                                addHistory(appContext, id, title, body, "Update", date);
                                added++;
                            }
                        }
                        String etag = conn.getHeaderField("ETag");
                        SharedPreferences.Editor editor = pref.edit()
                                .putLong(KEY_LAST_REFRESH_MS, System.currentTimeMillis());
                        if (etag != null && !etag.trim().isEmpty()) {
                            editor.putString(KEY_ETAG, etag.trim());
                        }
                        editor.apply();
                        DebugLog.add("ReleasesRefresh: api 200 added=" + added);
                        return;
                    }
                    apiError = "api " + code;
                    break;
                } catch (IOException e) {
                    apiError = "api " + e.getClass().getSimpleName();
                    if (attempt == 0) {
                        try {
                            Thread.sleep(RETRY_DELAY_MS);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    }
                } catch (Exception e) {
                    apiError = "api " + e.getClass().getSimpleName();
                    break;
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }

            int feedAdded = refreshFromAtomFeed(appContext, existingIds);
            if (feedAdded >= 0) {
                DebugLog.add("ReleasesRefresh: feed (" + apiError + ") added=" + feedAdded);
            } else {
                DebugLog.add("ReleasesRefresh: " + apiError + " feed_failed added=0");
            }
        });
    }

    private static int refreshFromAtomFeed(Context appContext, Set<String> existingIds) {
        String feedUrl = "https://github.com/" + AppConfig.GITHUB_OWNER + "/" + AppConfig.GITHUB_REPO + "/releases.atom";
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(feedUrl).openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("Accept", "application/atom+xml, application/xml, text/xml");
            conn.setRequestProperty("User-Agent", "PorteBo-Android");
            if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) {
                return -1;
            }
            List<FeedEntry> entries = parseAtomFeed(conn.getInputStream());
            int added = 0;
            for (int i = entries.size() - 1; i >= 0; i--) {
                FeedEntry entry = entries.get(i);
                if (entry.tag.isEmpty()) continue;
                String id = "release_" + entry.tag;
                if (existingIds.add(id)) {
                    addHistory(appContext, id, entry.title, entry.body, "Update", entry.date);
                    added++;
                }
            }
            return added;
        } catch (Exception ignored) {
            return -1;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static List<FeedEntry> parseAtomFeed(InputStream rawInput) throws Exception {
        List<FeedEntry> entries = new ArrayList<>();
        try (InputStream input = new BufferedInputStream(rawInput)) {
            XmlPullParser parser = Xml.newPullParser();
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
            parser.setInput(input, "UTF-8");

            boolean inEntry = false;
            String tag = "";
            String title = "";
            String date = "";
            String body = "";

            int eventType = parser.getEventType();
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG) {
                    String name = parser.getName();
                    if ("entry".equals(name)) {
                        inEntry = true;
                        tag = "";
                        title = "";
                        date = "";
                        body = "";
                    } else if (inEntry && "link".equals(name)) {
                        String parsedTag = extractTagFromLink(parser.getAttributeValue(null, "href"));
                        if (!parsedTag.isEmpty()) {
                            tag = parsedTag;
                        }
                    } else if (inEntry && "title".equals(name)) {
                        String text = parser.nextText();
                        if (text != null) title = text.trim();
                    } else if (inEntry && "updated".equals(name)) {
                        String text = parser.nextText();
                        if (text != null) date = text.trim();
                    } else if (inEntry && "content".equals(name)) {
                        String rawHtml = parser.nextText();
                        if (rawHtml != null && !rawHtml.trim().isEmpty()) {
                            CharSequence spanned = Build.VERSION.SDK_INT >= 24
                                    ? Html.fromHtml(rawHtml, Html.FROM_HTML_MODE_LEGACY)
                                    : Html.fromHtml(rawHtml);
                            body = spanned.toString().trim();
                        }
                    }
                } else if (eventType == XmlPullParser.END_TAG) {
                    if ("entry".equals(parser.getName()) && inEntry) {
                        if (!tag.isEmpty()) {
                            entries.add(new FeedEntry(tag, title.isEmpty() ? tag : title, body, date));
                        }
                        inEntry = false;
                    }
                }
                eventType = parser.next();
            }
        }
        return entries;
    }

    private static String extractTagFromLink(String href) {
        if (href == null) return "";
        String clean = href.trim();
        int q = clean.indexOf('?');
        if (q >= 0) clean = clean.substring(0, q);
        int hash = clean.indexOf('#');
        if (hash >= 0) clean = clean.substring(0, hash);
        while (clean.endsWith("/")) {
            clean = clean.substring(0, clean.length() - 1);
        }
        int tagMarker = clean.lastIndexOf("/tag/");
        if (tagMarker < 0) return "";
        return clean.substring(tagMarker + "/tag/".length()).trim();
    }

    private static String read(HttpURLConnection c) throws Exception {
        InputStream in = c.getInputStream();
        if (in == null) return "{}";
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        StringBuilder b = new StringBuilder();
        String l;
        while ((l = r.readLine()) != null) b.append(l);
        r.close();
        return b.toString();
    }
}