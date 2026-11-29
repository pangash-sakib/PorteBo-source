package com.sakib.portebo.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import com.google.android.material.button.MaterialButton;
import com.sakib.portebo.R;

public final class ThemePaletteManager {
    public static final String DEFAULT_PALETTE_ID = "red";
    private static final String PREF_NAME = "portebo_prefs";
    private static final String KEY_COLOR_MODE = "app_color_mode";
    private static final String KEY_SOLID_HEX = "app_color_solid_hex";
    private static final String KEY_GRAD_START = "app_color_grad_start";
    private static final String KEY_GRAD_END = "app_color_grad_end";
    private static final String KEY_GRAD_ANGLE = "app_color_grad_angle";

    public static final String[] SOLID_PRESETS = {
            "#E50914", "#2563EB", "#7C3AED", "#10B981",
            "#F97316", "#EC4899", "#0D9488", "#475569"
    };

    public static final class GradientPreset {
        public final String label, startHex, endHex;
        public final int angle;
        GradientPreset(String label, String startHex, String endHex, int angle) {
            this.label = label; this.startHex = startHex; this.endHex = endHex; this.angle = angle;
        }
    }

    public static final GradientPreset[] GRADIENT_PRESETS = {
            new GradientPreset("Crimson Flame", "#E50914", "#F97316", 135),
            new GradientPreset("Ocean Pulse", "#2563EB", "#06B6D4", 135),
            new GradientPreset("Aurora Violet", "#EC4899", "#8B5CF6", 135),
            new GradientPreset("Emerald Mint", "#10B981", "#3B82F6", 135),
            new GradientPreset("Sunset Amber", "#F59E0B", "#EF4444", 135),
            new GradientPreset("Midnight Ink", "#0F172A", "#334155", 135)
    };

    private ThemePaletteManager() { }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isGradientMode(Context context) {
        return context != null && "gradient".equals(prefs(context).getString(KEY_COLOR_MODE, "solid"));
    }

    public static String getSolidHex(Context context) {
        if (context == null) return "#E50914";
        String stored = prefs(context).getString(KEY_SOLID_HEX, null);
        if (stored != null && !stored.trim().isEmpty()) return stored;
        String legacy = prefs(context).getString("theme_palette_id", DEFAULT_PALETTE_ID);
        switch (legacy) {
            case "blue": return "#2563EB";
            case "purple": return "#7C3AED";
            case "green": return "#10B981";
            case "orange": return "#F97316";
            case "pink": return "#EC4899";
            case "teal": return "#0D9488";
            case "slate": return "#475569";
            default: return "#E50914";
        }
    }

    public static String getGradientStartHex(Context context) {
        return context == null ? "#2563EB" : prefs(context).getString(KEY_GRAD_START, "#2563EB");
    }

    public static String getGradientEndHex(Context context) {
        return context == null ? "#06B6D4" : prefs(context).getString(KEY_GRAD_END, "#06B6D4");
    }

    public static int getGradientAngle(Context context) {
        return context == null ? 135 : prefs(context).getInt(KEY_GRAD_ANGLE, 135);
    }

    public static void saveSolidColor(Context context, String hex) {
        if (context == null) return;
        prefs(context).edit()
                .putString(KEY_COLOR_MODE, "solid")
                .putString(KEY_SOLID_HEX, normalizeHex(hex, "#E50914"))
                .apply();
    }

    public static void saveGradientColor(Context context, String startHex, String endHex, int angle) {
        if (context == null) return;
        prefs(context).edit()
                .putString(KEY_COLOR_MODE, "gradient")
                .putString(KEY_GRAD_START, normalizeHex(startHex, "#2563EB"))
                .putString(KEY_GRAD_END, normalizeHex(endHex, "#06B6D4"))
                .putInt(KEY_GRAD_ANGLE, angle)
                .apply();
    }

    public static String normalizeHex(String raw, String fallback) {
        if (raw == null) return fallback;
        String s = raw.trim();
        if (!s.startsWith("#")) s = "#" + s;
        try {
            return String.format("#%06X", (0xFFFFFF & Color.parseColor(s)));
        } catch (Exception e) {
            return fallback;
        }
    }

    public static int parseSafeColor(String hex, int fallback) {
        try { return Color.parseColor(normalizeHex(hex, "#E50914")); }
        catch (Exception e) { return fallback; }
    }

    public static int resolvePrimaryColor(Context context) {
        if (context == null) return 0xFFE50914;
        return isGradientMode(context)
                ? parseSafeColor(getGradientStartHex(context), 0xFF2563EB)
                : parseSafeColor(getSolidHex(context), 0xFFE50914);
    }

    public static int resolveSecondaryGradientColor(Context context) {
        if (context == null) return 0xFF06B6D4;
        return isGradientMode(context)
                ? parseSafeColor(getGradientEndHex(context), 0xFF06B6D4)
                : resolvePrimaryColor(context);
    }

    public static GradientDrawable.Orientation getOrientation(int angle) {
        if (angle == 90) return GradientDrawable.Orientation.LEFT_RIGHT;
        if (angle == 180) return GradientDrawable.Orientation.TOP_BOTTOM;
        return GradientDrawable.Orientation.TL_BR;
    }

    public static GradientDrawable createAccentDrawable(Context context, int cornerDp) {
        GradientDrawable drawable;
        if (isGradientMode(context)) {
            drawable = new GradientDrawable(
                    getOrientation(getGradientAngle(context)),
                    new int[]{resolvePrimaryColor(context), resolveSecondaryGradientColor(context)});
        } else {
            drawable = new GradientDrawable();
            drawable.setColor(resolvePrimaryColor(context));
        }
        drawable.setCornerRadius(dpToPx(context, cornerDp));
        return drawable;
    }

    public static GradientDrawable createDraftDrawable(Context context, boolean gradient, String solidHex,
                                                       String startHex, String endHex, int angle, int cornerDp) {
        GradientDrawable drawable;
        if (gradient) {
            drawable = new GradientDrawable(
                    getOrientation(angle),
                    new int[]{parseSafeColor(startHex, 0xFF2563EB), parseSafeColor(endHex, 0xFF06B6D4)});
        } else {
            drawable = new GradientDrawable();
            drawable.setColor(parseSafeColor(solidHex, 0xFFE50914));
        }
        drawable.setCornerRadius(dpToPx(context, cornerDp));
        return drawable;
    }

    public static void applyAccentBackground(View view, int cornerDp) {
        if (view == null) return;
        if (view instanceof MaterialButton) {
            MaterialButton btn = (MaterialButton) view;
            btn.setBackgroundTintList(null);
            btn.setStrokeWidth(0);
        }
        view.setBackground(createAccentDrawable(view.getContext(), cornerDp));
    }

    public static void applyAccentOutline(MaterialButton button, int strokeDp, int cornerDp) {
        if (button == null) return;
        Context context = button.getContext();
        int accent = resolvePrimaryColor(context);
        button.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(context, R.color.bg_card_subtle)));
        button.setTextColor(accent);
        button.setIconTint(ColorStateList.valueOf(accent));
        button.setStrokeWidth(dpToPx(context, strokeDp));
        button.setStrokeColor(ColorStateList.valueOf(accent));
        button.setCornerRadius(dpToPx(context, cornerDp));
    }

    public static void applyNeutralOutline(MaterialButton button, int cornerDp) {
        if (button == null) return;
        Context context = button.getContext();
        int text = ContextCompat.getColor(context, R.color.text_primary);
        button.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(context, R.color.bg_card_subtle)));
        button.setTextColor(text);
        button.setIconTint(ColorStateList.valueOf(text));
        button.setStrokeWidth(dpToPx(context, 1));
        button.setStrokeColor(ColorStateList.valueOf(ContextCompat.getColor(context, R.color.border_card)));
        button.setCornerRadius(dpToPx(context, cornerDp));
    }

    public static void applyAccentText(TextView... views) {
        if (views == null) return;
        for (TextView tv : views) if (tv != null) tv.setTextColor(resolvePrimaryColor(tv.getContext()));
    }

    public static void applyLogo(ImageView imageView, int cornerDp) {
        if (imageView == null) return;
        imageView.setImageResource(R.drawable.ic_logo_porte_glyph);
        imageView.setBackground(createAccentDrawable(imageView.getContext(), cornerDp));
    }

    public static void styleDialog(AlertDialog dialog, Context context) {
        if (dialog == null || context == null) return;
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawableResource(R.drawable.bg_dialog_rounded);
        int accent = resolvePrimaryColor(context);
        int secondary = ContextCompat.getColor(context, R.color.text_secondary);
        Button pos = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (pos != null) pos.setTextColor(accent);
        Button neg = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        if (neg != null) neg.setTextColor(secondary);
        Button neu = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        if (neu != null) neu.setTextColor(secondary);
    }

    public static int dpToPx(Context context, int dp) {
        return context == null ? dp * 3
                : Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, context.getResources().getDisplayMetrics()));
    }

    public static int getSelectedThemeStyle(Context context) { return getThemeStyle(closestPaletteId(context), false); }
    public static int getSelectedFullscreenThemeStyle(Context context) { return getThemeStyle(closestPaletteId(context), true); }

    private static String closestPaletteId(Context context) {
        float[] hsv = new float[3];
        Color.colorToHSV(resolvePrimaryColor(context), hsv);
        if (hsv[1] < 0.22f) return "slate";
        float hue = hsv[0];
        if (hue < 20 || hue >= 345) return "red";
        if (hue < 45) return "orange";
        if (hue < 160) return "green";
        if (hue < 195) return "teal";
        if (hue < 245) return "blue";
        if (hue < 295) return "purple";
        return "pink";
    }

    private static int getThemeStyle(String id, boolean fullscreen) {
        return fullscreen ? R.style.Theme_PorteBo_FullscreenAMOLED : R.style.Theme_PorteBo;
    }
}