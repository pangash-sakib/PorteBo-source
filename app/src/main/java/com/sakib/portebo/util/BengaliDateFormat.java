package com.sakib.portebo.util;

import android.content.Context;
import com.sakib.portebo.PorteBoApp;
import com.sakib.portebo.R;
import com.sakib.portebo.ui.LanguageManager;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

public final class BengaliDateFormat {
    private static final int[] MONTH_RES = {
            R.string.month_jan, R.string.month_feb, R.string.month_mar, R.string.month_apr,
            R.string.month_may, R.string.month_jun, R.string.month_jul, R.string.month_aug,
            R.string.month_sep, R.string.month_oct, R.string.month_nov, R.string.month_dec
    };
    private static final String[] MONTHS_EN = {
            "Jan", "Feb", "Mar", "Apr", "May", "Jun",
            "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    };

    private BengaliDateFormat() { }

    private static Context resolveContext(Context context) {
        return context != null ? context : PorteBoApp.getInstance();
    }

    private static boolean isBn(Context context) {
        Context ctx = resolveContext(context);
        return ctx != null && LanguageManager.isBangla(ctx);
    }

    private static Context localizedContext(Context context) {
        Context ctx = resolveContext(context);
        return ctx != null ? LanguageManager.wrap(ctx) : null;
    }

    public static String format(Context context, String raw) {
        boolean bn = isBn(context);
        Context localized = localizedContext(context);
        Date d = parse(raw);
        if (d == null) {
            return localized != null ? localized.getString(R.string.date_unknown_time) : "Unknown time";
        }
        Calendar c = Calendar.getInstance();
        c.setTime(d);
        int h = c.get(Calendar.HOUR);
        if (h == 0) h = 12;
        int monthIndex = c.get(Calendar.MONTH);
        String month = localized != null ? localized.getString(MONTH_RES[monthIndex]) : MONTHS_EN[monthIndex];
        String period = c.get(Calendar.AM_PM) == Calendar.AM
                ? (localized != null ? localized.getString(R.string.time_period_am) : "AM")
                : (localized != null ? localized.getString(R.string.time_period_pm) : "PM");
        String out = String.format(Locale.US, "%02d %s %04d, %02d:%02d %s",
                c.get(Calendar.DAY_OF_MONTH), month, c.get(Calendar.YEAR),
                h, c.get(Calendar.MINUTE), period);
        return bn ? toBengaliDigits(out) : out;
    }

    private static Date parse(String v) {
        if (v == null || v.trim().isEmpty()) return null;
        try {
            long n = Long.parseLong(v);
            if (v.length() >= 12) return new Date(n);
        } catch (Exception ignored) { }
        String[] patterns = {
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd HH:mm"
        };
        for (String p : patterns) {
            try {
                SimpleDateFormat f = new SimpleDateFormat(p, Locale.US);
                f.setLenient(false);
                if (p.endsWith("'Z'")) f.setTimeZone(TimeZone.getTimeZone("UTC"));
                Date d = f.parse(v);
                if (d != null) return d;
            } catch (Exception ignored) { }
        }
        return null;
    }

    public static String formatTime(Context context, int hour, int minute) {
        int clampedHour = Math.max(0, Math.min(23, hour));
        int clampedMinute = Math.max(0, Math.min(59, minute));
        int h = clampedHour % 12;
        if (h == 0) h = 12;
        Context localized = localizedContext(context);
        String period = clampedHour < 12
                ? (localized != null ? localized.getString(R.string.time_period_am) : "AM")
                : (localized != null ? localized.getString(R.string.time_period_pm) : "PM");
        String out = String.format(Locale.US, "%d:%02d %s", h, clampedMinute, period);
        return isBn(context) ? toBengaliDigits(out) : out;
    }

    public static String formatTime(Context context, String raw24h) {
        if (raw24h == null) return "";
        String[] parts = toAsciiDigits(raw24h.trim()).split(":");
        if (parts.length == 2) {
            try {
                int hour = Integer.parseInt(parts[0].trim());
                int minute = Integer.parseInt(parts[1].trim());
                if (hour >= 0 && hour <= 23 && minute >= 0 && minute <= 59) {
                    return formatTime(context, hour, minute);
                }
            } catch (Exception ignored) { }
        }
        return digits(context, raw24h);
    }

    public static String formatDateOnly(Context context, long millis) {
        boolean bn = isBn(context);
        Context localized = localizedContext(context);
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(millis);
        int monthIndex = c.get(Calendar.MONTH);
        String month = localized != null ? localized.getString(MONTH_RES[monthIndex]) : MONTHS_EN[monthIndex];
        String s = String.format(Locale.US, "%02d %s %04d", c.get(Calendar.DAY_OF_MONTH), month, c.get(Calendar.YEAR));
        return bn ? toBengaliDigits(s) : s;
    }

    public static String digits(Context context, String s) {
        return isBn(context) ? toBengaliDigits(s) : s;
    }

    public static String toBengaliDigits(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            b.append(c >= '0' && c <= '9' ? (char) ('০' + c - '0') : c);
        }
        return b.toString();
    }

    public static String toAsciiDigits(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            b.append(c >= '০' && c <= '৯' ? (char) ('0' + c - '০') : c);
        }
        return b.toString();
    }
}