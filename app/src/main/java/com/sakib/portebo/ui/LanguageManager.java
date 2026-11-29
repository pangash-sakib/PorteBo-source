package com.sakib.portebo.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import android.view.View;
import java.util.Locale;

public final class LanguageManager {
    public static final String ENGLISH = "en";
    public static final String BANGLA = "bn";

    private LanguageManager() { }

    public static String getLanguage(Context context) {
        if (context == null) return ENGLISH;
        return context.getSharedPreferences("portebo_prefs", Context.MODE_PRIVATE)
                .getString("app_language", ENGLISH);
    }

    public static void setLanguage(Context context, String language) {
        if (context == null || language == null || language.trim().isEmpty()) return;
        context.getSharedPreferences("portebo_prefs", Context.MODE_PRIVATE)
                .edit()
                .putString("app_language", BANGLA.equals(language) ? BANGLA : ENGLISH)
                .apply();
    }

    public static boolean isBangla(Context context) {
        return BANGLA.equals(getLanguage(context));
    }

    public static Context wrap(Context context) {
        Locale locale = isBangla(context) ? new Locale("bn", "BD") : Locale.ENGLISH;
        Resources resources = context.getResources();
        Configuration configuration = new Configuration(resources.getConfiguration());
        if (Build.VERSION.SDK_INT >= 24) {
            configuration.setLocales(new android.os.LocaleList(locale));
        } else {
            configuration.locale = locale;
        }
        configuration.setLayoutDirection(locale);
        return context.createConfigurationContext(configuration);
    }

    public static String text(Context context, String english, String bangla) {
        return isBangla(context) ? bangla : english;
    }

    public static void apply(View view) { }
}