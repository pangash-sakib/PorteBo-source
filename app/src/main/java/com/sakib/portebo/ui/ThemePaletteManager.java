package com.sakib.portebo.ui;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.sakib.portebo.R;
import com.sakib.portebo.util.AnimUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

public final class ThemePaletteManager {
    private static final String DEFAULT_PALETTE_ID = "red";
    private static final String PREF_NAME = "portebo_prefs";
    private static final String KEY_COLOR_MODE = "app_color_mode";
    private static final String KEY_SOLID_HEX = "app_color_solid_hex";
    private static final String KEY_GRAD_START = "app_color_grad_start";
    private static final String KEY_GRAD_END = "app_color_grad_end";
    private static final String KEY_GRAD_ANGLE = "app_color_grad_angle";
    private static final String KEY_EYE_COMFORT = "eye_comfort_enabled";
    private static final String TAG_EYE_COMFORT_OVERLAY = "portebo_eye_comfort_overlay";
    private static final long EYE_COMFORT_FADE_MS = 280L;

    // PorteBo Dark Theme -> Manus Dark Paper Eye Comfort palette
    private static final int DARK_BG_APP = 0xFF090D16;
    private static final int DARK_BG_CARD = 0xFF111827;
    private static final int DARK_BG_SUBTLE = 0xFF151E2E;
    private static final int DARK_BG_ELEVATED = 0xFF1E293B;
    private static final int DARK_BORDER_CARD = 0xFF1F2937;
    private static final int DARK_BG_INPUT = 0xFF172030;
    private static final int DARK_PILL_TOGGLE = 0xFF0F1623;
    private static final int DARK_TEXT_PRIMARY = 0xFFF8FAFC;
    private static final int DARK_TEXT_SECONDARY = 0xFF94A3B8;
    private static final int DARK_TEXT_MUTED = 0xFF64748B;
    private static final int DARK_TIER_WHITE = 0xFF10B981;
    private static final int DARK_TIER_GREY = 0xFFF59E0B;
    private static final int DARK_TIER_BLACK = 0xFFEF4444;

    private static final int PAPER_BG_APP = 0xFF191817;
    private static final int PAPER_BG_CARD = 0xFF222120;
    private static final int PAPER_BG_SUBTLE = 0xFF2B2927;
    private static final int PAPER_PILL_INDICATOR = 0xFF35322F;
    private static final int PAPER_BORDER_CARD = 0xFF3A3835;
    private static final int PAPER_BG_INPUT = 0xFF272522;
    private static final int PAPER_PILL_TOGGLE = 0xFF292724;
    private static final int PAPER_TEXT_PRIMARY = 0xFFF5F3F0;
    private static final int PAPER_TEXT_SECONDARY = 0xFFCCC7C1;
    private static final int PAPER_TEXT_MUTED = 0xFFA49D95;
    private static final int PAPER_TIER_WHITE = 0xFF63C992;
    private static final int PAPER_TIER_GREY = 0xFFF1BD68;
    private static final int PAPER_TIER_BLACK = 0xFFFF8A80;

    private static final Map<View, Boolean> DARK_PAPER_APPLIED =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<RecyclerView, Boolean> ATTACHED_RV_HOOKS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<View, Integer> ACCENT_BG_VIEWS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<MaterialButton, int[]> ACCENT_OUTLINE_BUTTONS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<MaterialButton, Integer> NEUTRAL_OUTLINE_BUTTONS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<TextView, Boolean> ACCENT_TEXT_VIEWS =
            Collections.synchronizedMap(new WeakHashMap<>());

    public static final String[] SOLID_PRESETS = {
            "#E50914", "#2563EB", "#7C3AED", "#10B981",
            "#F97316", "#EC4899", "#0D9488", "#475569"
    };

    public static final class GradientPreset {
        public final int labelRes;
        public final String startHex, endHex;
        public final int angle;

        GradientPreset(int labelRes, String startHex, String endHex, int angle) {
            this.labelRes = labelRes;
            this.startHex = startHex;
            this.endHex = endHex;
            this.angle = angle;
        }
    }

    public static final GradientPreset[] GRADIENT_PRESETS = {
            new GradientPreset(R.string.gradient_preset_crimson_flame, "#E50914", "#F97316", 135),
            new GradientPreset(R.string.gradient_preset_ocean_pulse, "#2563EB", "#06B6D4", 135),
            new GradientPreset(R.string.gradient_preset_aurora_violet, "#EC4899", "#8B5CF6", 135),
            new GradientPreset(R.string.gradient_preset_emerald_mint, "#10B981", "#3B82F6", 135),
            new GradientPreset(R.string.gradient_preset_sunset_amber, "#F59E0B", "#EF4444", 135),
            new GradientPreset(R.string.gradient_preset_midnight_ink, "#0F172A", "#334155", 135)
    };

    private ThemePaletteManager() { }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isEyeComfortEnabled(Context context) {
        return context != null && prefs(context).getBoolean(KEY_EYE_COMFORT, false);
    }

    public static void applyEyeComfortOverlay(Activity activity) {
        applyEyeComfortOverlay(activity, false);
    }

    public static void applyEyeComfortOverlay(Activity activity, boolean animate) {
        if (activity == null) return;
        applyEyeComfortToWindow(activity.getWindow(), activity, animate);
    }

    public static void applyEyeComfortToWindow(Window window, Context context, boolean animate) {
        if (window == null || context == null) return;
        View decorRaw = window.getDecorView();
        if (!(decorRaw instanceof ViewGroup)) return;
        final ViewGroup decor = (ViewGroup) decorRaw;
        final Context appContext = context.getApplicationContext();
        final View existing = decor.findViewWithTag(TAG_EYE_COMFORT_OVERLAY);
        final boolean enabled = isEyeComfortEnabled(appContext);
        final boolean isDark = isDarkTheme(context);
        final boolean isFloatingDialog = window.isFloating();

        if (isDark) {
            boolean wasPaper = Boolean.TRUE.equals(DARK_PAPER_APPLIED.get(decor));
            if (enabled || wasPaper) {
                applyDarkPaperToTree(decor, enabled);
                refreshTrackedViews(decor, enabled);
                if (enabled) {
                    DARK_PAPER_APPLIED.put(decor, Boolean.TRUE);
                } else {
                    DARK_PAPER_APPLIED.remove(decor);
                }
                if (!isFloatingDialog && context instanceof MainActivity && wasPaper != enabled) {
                    ((MainActivity) context).applyTopAndNavColors();
                }
            }
            if (!isFloatingDialog) {
                int barColor = enabled ? PAPER_BG_APP : ContextCompat.getColor(context, R.color.bg_app);
                window.setStatusBarColor(barColor);
                window.setNavigationBarColor(barColor);
            }
        }

        // Light mode keeps its warm amber filter intact; Dark mode uses a soft warm-paper glaze over Dark Paper
        int tintColor = isDark ? 0x0DF5DFC4 : 0x1AFF9838;

        if (isFloatingDialog) {
            if (existing != null) {
                existing.animate().cancel();
                decor.removeView(existing);
            }
            if (enabled) {
                GradientDrawable dialogTint = new GradientDrawable();
                dialogTint.setShape(GradientDrawable.RECTANGLE);
                dialogTint.setColor(tintColor);
                dialogTint.setCornerRadius(dpToPx(context, 22));
                decor.setForeground(dialogTint);
            } else {
                decor.setForeground(null);
            }
            return;
        }

        if (enabled) {
            if (existing == null) {
                View overlay = new View(context);
                overlay.setTag(TAG_EYE_COMFORT_OVERLAY);
                overlay.setClickable(false);
                overlay.setFocusable(false);
                overlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                overlay.setElevation(dpToPx(context, 40));
                overlay.setBackgroundColor(tintColor);
                decor.addView(overlay, new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                ));
                if (animate) {
                    overlay.setAlpha(0f);
                    overlay.animate().alpha(1f).setDuration(EYE_COMFORT_FADE_MS).start();
                } else {
                    overlay.setAlpha(1f);
                }
            } else {
                existing.animate().cancel();
                existing.setBackgroundColor(tintColor);
                existing.setVisibility(View.VISIBLE);
                existing.bringToFront();
                if (animate && existing.getAlpha() < 1f) {
                    existing.animate().alpha(1f).setDuration(EYE_COMFORT_FADE_MS).start();
                } else {
                    existing.setAlpha(1f);
                }
            }
        } else if (existing != null) {
            existing.animate().cancel();
            if (animate) {
                existing.animate()
                        .alpha(0f)
                        .setDuration(EYE_COMFORT_FADE_MS)
                        .withEndAction(() -> {
                            if (!isEyeComfortEnabled(appContext) && existing.getParent() instanceof ViewGroup) {
                                ((ViewGroup) existing.getParent()).removeView(existing);
                            }
                        })
                        .start();
            } else {
                decor.removeView(existing);
            }
        }
    }

    private static boolean isDarkTheme(Context context) {
        return context != null && (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    private static boolean shouldSoftenDarkAccent(Context context) {
        return isDarkTheme(context) && isEyeComfortEnabled(context);
    }

    private static int softenAccentForEyeComfort(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        // Gentle reduction (~28% saturation, balanced brightness) so buttons feel calm yet never dull
        hsv[1] = hsv[1] * 0.72f;
        hsv[2] = Math.min(0.84f, Math.max(0.56f, hsv[2] * 0.90f));
        int toned = Color.HSVToColor(Color.alpha(color), hsv);
        return ColorUtils.blendARGB(toned, 0xFFF2E6D8, 0.08f);
    }

    public static int resolveCardBgColor(Context context) {
        return shouldSoftenDarkAccent(context) ? PAPER_BG_CARD : ContextCompat.getColor(context, R.color.bg_card);
    }

    private static int resolveSubtleBgColor(Context context) {
        return shouldSoftenDarkAccent(context) ? PAPER_BG_SUBTLE : ContextCompat.getColor(context, R.color.bg_card_subtle);
    }

    private static int resolveBorderColor(Context context) {
        return shouldSoftenDarkAccent(context) ? PAPER_BORDER_CARD : ContextCompat.getColor(context, R.color.border_card);
    }

    private static int resolveTextPrimaryColor(Context context) {
        return shouldSoftenDarkAccent(context) ? PAPER_TEXT_PRIMARY : ContextCompat.getColor(context, R.color.text_primary);
    }

    private static void refreshTrackedViews(ViewGroup decor, boolean toPaper) {
        List<View> bgKeys;
        synchronized (ACCENT_BG_VIEWS) {
            bgKeys = new ArrayList<>(ACCENT_BG_VIEWS.keySet());
        }
        for (View v : bgKeys) {
            Integer corner = ACCENT_BG_VIEWS.get(v);
            if (v != null && corner != null && isDescendant(decor, v)) {
                applyAccentBackground(v, corner);
                if (v instanceof TextView) {
                    TextView tv = (TextView) v;
                    int tc = tv.getCurrentTextColor();
                    if (tc == Color.WHITE || tc == PAPER_TEXT_PRIMARY) {
                        tv.setTextColor(toPaper ? PAPER_TEXT_PRIMARY : Color.WHITE);
                    }
                }
            }
        }

        List<MaterialButton> outlineKeys;
        synchronized (ACCENT_OUTLINE_BUTTONS) {
            outlineKeys = new ArrayList<>(ACCENT_OUTLINE_BUTTONS.keySet());
        }
        for (MaterialButton btn : outlineKeys) {
            int[] cfg = ACCENT_OUTLINE_BUTTONS.get(btn);
            if (btn != null && cfg != null && isDescendant(decor, btn)) {
                applyAccentOutline(btn, cfg[0], cfg[1]);
            }
        }

        List<MaterialButton> neutralKeys;
        synchronized (NEUTRAL_OUTLINE_BUTTONS) {
            neutralKeys = new ArrayList<>(NEUTRAL_OUTLINE_BUTTONS.keySet());
        }
        for (MaterialButton btn : neutralKeys) {
            Integer corner = NEUTRAL_OUTLINE_BUTTONS.get(btn);
            if (btn != null && corner != null && isDescendant(decor, btn)) {
                applyNeutralOutline(btn, corner);
            }
        }

        List<TextView> textKeys;
        synchronized (ACCENT_TEXT_VIEWS) {
            textKeys = new ArrayList<>(ACCENT_TEXT_VIEWS.keySet());
        }
        for (TextView tv : textKeys) {
            if (tv != null && isDescendant(decor, tv)) {
                tv.setTextColor(resolvePrimaryColor(tv.getContext()));
            }
        }
    }

    private static boolean isDescendant(ViewGroup root, View target) {
        View cur = target;
        while (cur != null) {
            if (cur == root) return true;
            if (cur.getParent() instanceof View) cur = (View) cur.getParent();
            else break;
        }
        return false;
    }

    private static void applyDarkPaperToTree(View view, boolean toPaper) {
        if (view == null || TAG_EYE_COMFORT_OVERLAY.equals(view.getTag())) return;
        Drawable bg = view.getBackground();
        if (bg instanceof ColorDrawable) {
            int cur = ((ColorDrawable) bg).getColor();
            int next = mapDarkPaperColor(cur, toPaper);
            if (next != cur) view.setBackgroundColor(next);
        } else if (bg instanceof GradientDrawable && !ACCENT_BG_VIEWS.containsKey(view)) {
            GradientDrawable gd = (GradientDrawable) bg;
            ColorStateList fill = gd.getColor();
            if (fill != null) {
                int cur = fill.getDefaultColor();
                int next = (view.getId() == R.id.floatingNavContainer)
                        ? (toPaper ? PAPER_BG_CARD : DARK_BG_SUBTLE)
                        : mapDarkPaperColor(cur, toPaper);
                if (next != cur) {
                    GradientDrawable mutated = (GradientDrawable) gd.mutate();
                    mutated.setColor(next);
                    boolean hasBorder = cur != DARK_BG_ELEVATED && cur != PAPER_PILL_INDICATOR;
                    if (hasBorder) {
                        mutated.setStroke(dpToPx(view.getContext(), 1),
                                toPaper ? PAPER_BORDER_CARD : DARK_BORDER_CARD);
                    }
                    view.setBackground(mutated);
                }
            }
        }
        if (view instanceof MaterialButton && !ACCENT_BG_VIEWS.containsKey(view)) {
            MaterialButton btn = (MaterialButton) view;
            ColorStateList bgTint = btn.getBackgroundTintList();
            if (bgTint != null) {
                int cur = bgTint.getDefaultColor();
                int next = mapDarkPaperColor(cur, toPaper);
                if (next != cur) btn.setBackgroundTintList(ColorStateList.valueOf(next));
            }
            ColorStateList stroke = btn.getStrokeColor();
            if (stroke != null) {
                int cur = stroke.getDefaultColor();
                int next = mapDarkPaperColor(cur, toPaper);
                if (next != cur) btn.setStrokeColor(ColorStateList.valueOf(next));
            }
        }
        if (view instanceof MaterialCardView) {
            MaterialCardView card = (MaterialCardView) view;
            ColorStateList bgTint = card.getCardBackgroundColor();
            if (bgTint != null) {
                int cur = bgTint.getDefaultColor();
                int next = mapDarkPaperColor(cur, toPaper);
                if (next != cur) card.setCardBackgroundColor(next);
            }
            int stroke = card.getStrokeColor();
            int nextStroke = mapDarkPaperColor(stroke, toPaper);
            if (nextStroke != stroke) card.setStrokeColor(nextStroke);
        }
        if (view instanceof TextView) {
            TextView tv = (TextView) view;
            int cur = tv.getCurrentTextColor();
            int next = mapDarkPaperColor(cur, toPaper);
            if (next != cur) tv.setTextColor(next);
        }
        if (view instanceof RecyclerView) {
            RecyclerView rv = (RecyclerView) view;
            if (!ATTACHED_RV_HOOKS.containsKey(rv)) {
                ATTACHED_RV_HOOKS.put(rv, Boolean.TRUE);
                rv.addOnChildAttachStateChangeListener(new RecyclerView.OnChildAttachStateChangeListener() {
                    @Override
                    public void onChildViewAttachedToWindow(@NonNull View child) {
                        Context ctx = child.getContext();
                        applyDarkPaperToTree(child, isDarkTheme(ctx) && isEyeComfortEnabled(ctx));
                    }

                    @Override
                    public void onChildViewDetachedFromWindow(@NonNull View child) { }
                });
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                applyDarkPaperToTree(vg.getChildAt(i), toPaper);
            }
        }
    }

    private static int mapDarkPaperColor(int color, boolean toPaper) {
        if (toPaper) {
            switch (color) {
                case DARK_BG_APP: return PAPER_BG_APP;
                case DARK_BG_CARD: return PAPER_BG_CARD;
                case DARK_BG_SUBTLE: return PAPER_BG_SUBTLE;
                case DARK_BG_ELEVATED: return PAPER_PILL_INDICATOR;
                case DARK_BORDER_CARD: return PAPER_BORDER_CARD;
                case DARK_BG_INPUT: return PAPER_BG_INPUT;
                case DARK_PILL_TOGGLE: return PAPER_PILL_TOGGLE;
                case DARK_TEXT_PRIMARY: return PAPER_TEXT_PRIMARY;
                case DARK_TEXT_SECONDARY: return PAPER_TEXT_SECONDARY;
                case DARK_TEXT_MUTED: return PAPER_TEXT_MUTED;
                case DARK_TIER_WHITE: return PAPER_TIER_WHITE;
                case DARK_TIER_GREY: return PAPER_TIER_GREY;
                case DARK_TIER_BLACK: return PAPER_TIER_BLACK;
                default: return color;
            }
        } else {
            switch (color) {
                case PAPER_BG_APP: return DARK_BG_APP;
                case PAPER_BG_CARD: return DARK_BG_CARD;
                case PAPER_BG_SUBTLE: return DARK_BG_SUBTLE;
                case PAPER_PILL_INDICATOR: return DARK_BG_ELEVATED;
                case PAPER_BORDER_CARD: return DARK_BORDER_CARD;
                case PAPER_BG_INPUT: return DARK_BG_INPUT;
                case PAPER_PILL_TOGGLE: return DARK_PILL_TOGGLE;
                case PAPER_TEXT_PRIMARY: return DARK_TEXT_PRIMARY;
                case PAPER_TEXT_SECONDARY: return DARK_TEXT_SECONDARY;
                case PAPER_TEXT_MUTED: return DARK_TEXT_MUTED;
                case PAPER_TIER_WHITE: return DARK_TIER_WHITE;
                case PAPER_TIER_GREY: return DARK_TIER_GREY;
                case PAPER_TIER_BLACK: return DARK_TIER_BLACK;
                default: return color;
            }
        }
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

    private static int resolveRawPrimaryColor(Context context) {
        if (context == null) return 0xFFE50914;
        return isGradientMode(context)
                ? parseSafeColor(getGradientStartHex(context), 0xFF2563EB)
                : parseSafeColor(getSolidHex(context), 0xFFE50914);
    }

    private static int resolveRawSecondaryGradientColor(Context context) {
        if (context == null) return 0xFF06B6D4;
        return isGradientMode(context)
                ? parseSafeColor(getGradientEndHex(context), 0xFF06B6D4)
                : resolveRawPrimaryColor(context);
    }

    public static int resolveAppBackgroundColor(Context context) {
        if (context == null) return DARK_BG_APP;
        return shouldSoftenDarkAccent(context) ? PAPER_BG_APP : ContextCompat.getColor(context, R.color.bg_app);
    }

    public static int resolvePrimaryColor(Context context) {
        int raw = resolveRawPrimaryColor(context);
        return shouldSoftenDarkAccent(context) ? softenAccentForEyeComfort(raw) : raw;
    }

    public static int resolveColorForTheme(Context context, int rawColor) {
        return shouldSoftenDarkAccent(context) ? softenAccentForEyeComfort(rawColor) : rawColor;
    }

    public static int resolveSecondaryGradientColor(Context context) {
        int raw = resolveRawSecondaryGradientColor(context);
        return shouldSoftenDarkAccent(context) ? softenAccentForEyeComfort(raw) : raw;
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

    private static GradientDrawable createRawAccentDrawable(Context context, int cornerDp) {
        GradientDrawable drawable;
        if (isGradientMode(context)) {
            drawable = new GradientDrawable(
                    getOrientation(getGradientAngle(context)),
                    new int[]{resolveRawPrimaryColor(context), resolveRawSecondaryGradientColor(context)});
        } else {
            drawable = new GradientDrawable();
            drawable.setColor(resolveRawPrimaryColor(context));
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
        ACCENT_BG_VIEWS.put(view, cornerDp);
        if (view instanceof MaterialButton) {
            MaterialButton btn = (MaterialButton) view;
            btn.setBackgroundTintList(null);
            btn.setStrokeWidth(0);
        }
        view.setBackground(createAccentDrawable(view.getContext(), cornerDp));
    }

    public static void applyAccentOutline(MaterialButton button, int strokeDp, int cornerDp) {
        if (button == null) return;
        ACCENT_OUTLINE_BUTTONS.put(button, new int[]{strokeDp, cornerDp});
        Context context = button.getContext();
        int accent = resolvePrimaryColor(context);
        button.setBackgroundTintList(ColorStateList.valueOf(resolveSubtleBgColor(context)));
        button.setTextColor(accent);
        button.setIconTint(ColorStateList.valueOf(accent));
        button.setStrokeWidth(dpToPx(context, strokeDp));
        button.setStrokeColor(ColorStateList.valueOf(accent));
        button.setCornerRadius(dpToPx(context, cornerDp));
    }

    public static void applyNeutralOutline(MaterialButton button, int cornerDp) {
        if (button == null) return;
        NEUTRAL_OUTLINE_BUTTONS.put(button, cornerDp);
        Context context = button.getContext();
        int text = resolveTextPrimaryColor(context);
        button.setBackgroundTintList(ColorStateList.valueOf(resolveSubtleBgColor(context)));
        button.setTextColor(text);
        button.setIconTint(ColorStateList.valueOf(text));
        button.setStrokeWidth(dpToPx(context, 1));
        button.setStrokeColor(ColorStateList.valueOf(resolveBorderColor(context)));
        button.setCornerRadius(dpToPx(context, cornerDp));
    }

    public static void applyAccentText(TextView... views) {
        if (views == null) return;
        for (TextView tv : views) {
            if (tv != null) {
                ACCENT_TEXT_VIEWS.put(tv, Boolean.TRUE);
                tv.setTextColor(resolvePrimaryColor(tv.getContext()));
            }
        }
    }

    public static void applyLogo(ImageView imageView, int cornerDp) {
        if (imageView == null) return;
        imageView.setImageResource(R.drawable.ic_logo_porte_glyph);
        imageView.setBackground(createRawAccentDrawable(imageView.getContext(), cornerDp));
    }

    public static void styleDialog(AlertDialog dialog, Context context) {
        if (dialog == null || context == null) return;
        final Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(R.drawable.bg_dialog_rounded);
            AnimUtils.prepareDialogEntrance(window, context);
            View decor = window.getDecorView();
            if (decor != null) {
                decor.setClipToOutline(true);
                decor.post(() -> {
                    applyEyeComfortToWindow(window, context, false);
                    applyDialogButtonColors(dialog, context);
                });
            }
        }
        applyDialogButtonColors(dialog, context);
    }

    private static void applyDialogButtonColors(AlertDialog dialog, Context context) {
        int accent = resolvePrimaryColor(context);
        int secondary = shouldSoftenDarkAccent(context)
                ? PAPER_TEXT_SECONDARY
                : ContextCompat.getColor(context, R.color.text_secondary);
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

    public static int getSelectedThemeStyle(Context context) {
        return R.style.Theme_PorteBo;
    }

    public static int getSelectedFullscreenThemeStyle(Context context) {
        return R.style.Theme_PorteBo_FullscreenAMOLED;
    }
}