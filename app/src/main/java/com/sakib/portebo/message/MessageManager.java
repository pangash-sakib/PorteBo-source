package com.sakib.portebo.message;

import android.content.Context;
import android.content.SharedPreferences;
import com.sakib.portebo.AppConfig;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MessageManager {
    private static final String PREF = "portebo_messages";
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

    public static List<MessageItem> getAnnouncements(Context context) {
        return getHistory(context);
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
        return c.getSharedPreferences(PREF, 0).getInt("unread", getHistory(c).size());
    }

    public static void markAllAsRead(Context c) {
        c.getSharedPreferences(PREF, 0).edit().putInt("unread", 0).apply();
    }

    public static void clearUnreadCount(Context c) {
        markAllAsRead(c);
    }

    public static void refreshReleases(Context c) {
        IO.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL u = new URL("https://api.github.com/repos/" + AppConfig.GITHUB_OWNER + "/" + AppConfig.GITHUB_REPO + "/releases?per_page=100");
                conn = (HttpURLConnection) u.openConnection();
                conn.setConnectTimeout(7000);
                conn.setReadTimeout(7000);
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                if (conn.getResponseCode() != 200) return;
                JSONArray a = new JSONArray(read(conn, 200));
                for (int i = a.length() - 1; i >= 0; i--) {
                    JSONObject r = a.getJSONObject(i);
                    String tag = r.optString("tag_name");
                    String title = r.optString("name", tag);
                    String body = r.optString("body", "");
                    String date = r.optString("published_at", "");
                    String id = "release_" + tag;
                    addHistory(c, id, title, body, "Update", date);
                }
            } catch (Exception ignored) {
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private static String read(HttpURLConnection c, int code) throws Exception {
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        if (in == null) return "{}";
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        StringBuilder b = new StringBuilder();
        String l;
        while ((l = r.readLine()) != null) b.append(l);
        r.close();
        return b.toString();
    }
}