package com.sakib.portebo.util;

import android.content.Context;
import com.sakib.portebo.PorteBoApp;
import com.sakib.portebo.ui.LanguageManager;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

public final class BengaliDateFormat {
    private static final String[] MONTHS_BN = {
            "জানুয়ারি", "ফেব্রুয়ারি", "মার্চ", "এপ্রিল", "মে", "জুন",
            "জুলাই", "আগস্ট", "সেপ্টেম্বর", "অক্টোবর", "নভেম্বর", "ডিসেম্বর"
    };
    private static final String[] MONTHS_EN = {
            "Jan", "Feb", "Mar", "Apr", "May", "Jun",
            "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    };

    private BengaliDateFormat() { }

    private static boolean isBn(Context context) {
        Context ctx = context != null ? context : PorteBoApp.getInstance();
        return ctx != null && LanguageManager.isBangla(ctx);
    }

    public static String format(String raw) { return format(PorteBoApp.getInstance(), raw); }

    public static String format(Context context, String raw) {
        boolean bn = isBn(context);
        Date d = parse(raw);
        if (d == null) return bn ? "সময় জানা যায়নি" : "Unknown time";
        Calendar c = Calendar.getInstance();
        c.setTime(d);
        int h = c.get(Calendar.HOUR);
        if (h == 0) h = 12;
        String month = bn ? MONTHS_BN[c.get(Calendar.MONTH)] : MONTHS_EN[c.get(Calendar.MONTH)];
        String out = String.format(Locale.US, "%02d %s %04d, %02d:%02d %s",
                c.get(Calendar.DAY_OF_MONTH), month, c.get(Calendar.YEAR),
                h, c.get(Calendar.MINUTE), c.get(Calendar.AM_PM) == Calendar.AM ? "AM" : "PM");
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

    public static String formatTime(int hour, int minute) { return formatTime(PorteBoApp.getInstance(), hour, minute); }

    public static String formatTime(Context context, int hour, int minute) {
        boolean bn = isBn(context);
        int h = hour % 12;
        if (h == 0) h = 12;
        String out = bn
                ? String.format(Locale.US, "%d:%02d", h, minute)
                : String.format(Locale.US, "%d:%02d %s", h, minute, hour < 12 ? "AM" : "PM");
        return bn ? toBengaliDigits(out) : out;
    }

    public static String formatDateOnly(long millis) { return formatDateOnly(PorteBoApp.getInstance(), millis); }

    public static String formatDateOnly(Context context, long millis) {
        boolean bn = isBn(context);
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(millis);
        String month = bn ? MONTHS_BN[c.get(Calendar.MONTH)] : MONTHS_EN[c.get(Calendar.MONTH)];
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
}