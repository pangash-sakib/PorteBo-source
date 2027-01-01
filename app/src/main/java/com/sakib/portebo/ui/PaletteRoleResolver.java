package com.sakib.portebo.ui;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Fix 52 stage 1: Pure Java role resolver for LIGHT and DARK modes.
 * Eye Comfort is intentionally not resolved here (it keeps its own layout
 * colors and will soften only the palette accent in a later stage).
 */
public final class PaletteRoleResolver {

    // Stage 2d neutral surface, text chroma caps and accent hue rule
    public static final float DARK_COOL_HUE_MIN = 195f;
    public static final float DARK_COOL_HUE_MAX = 265f;
    public static final float DARK_SURFACE_COOL_MAX_CHROMA = 0.07f;
    public static final float DARK_SURFACE_OTHER_MAX_CHROMA = 0.03f;
    public static final float DARK_SURFACE_MAX_CHROMA = DARK_SURFACE_COOL_MAX_CHROMA;
    public static final float LIGHT_SURFACE_MAX_CHROMA = 0.035f;
    public static final float TEXT_MAX_CHROMA = 0.06f;
    public static final float MAX_ACCENT_HUE_DIFF = 30f;

    private static final float DARK_BG_APP_L = 0.07f;
    private static final float DARK_BG_CARD_L = 0.115f;
    private static final float DARK_BG_SUBTLE_L = 0.145f;
    private static final float DARK_BG_ELEVATED_L = 0.175f;
    private static final float DARK_BORDER_L = 0.23f;

    private static final float LIGHT_BG_CARD_L = 1.0f;
    private static final float LIGHT_BG_APP_L = 0.965f;
    private static final float LIGHT_BG_SUBTLE_L = 0.975f;
    private static final float LIGHT_BG_ELEVATED_L = 0.94f;
    private static final float LIGHT_BORDER_L = 0.88f;

    // Legacy stage 1 constants (kept for compatibility; unused by stage 2c resolver)
    public static final float DARK_CARD_MAX_L = 0.22f;
    private static final float DARK_SURFACE_MAX_L = 0.30f;
    private static final float DARK_DERIVED_APP_MAX_L = 0.08f;
    private static final float DARK_DERIVED_MAX_S = 0.55f;

    public enum Mode {
        LIGHT,
        DARK
    }

    public enum Origin {
        PALETTE("palette"),
        ADJUSTED("adjusted"),
        DERIVED("derived");

        public final String label;

        Origin(String label) {
            this.label = label;
        }
    }

    @ColorInt
    private static final int WHITE = 0xFFFFFFFF;
    @ColorInt
    private static final int NEAR_BLACK = 0xFF111111;
    @ColorInt
    private static final int PURE_BLACK = 0xFF000000;

    public static final float LOW_CHROMA_THRESHOLD = 0.20f;
    public static final float TEXT_SECONDARY_MUTED_MAX_S = 0.35f;
    private static final float MIN_DARK_SURFACE_STEP = 0.03f;

    @ColorInt
    private static int capSaturation(@ColorInt int color, float maxSat, boolean[] capped) {
        float[] hsl = new float[3];
        ColorUtils.colorToHSL(color | 0xFF000000, hsl);
        if (hsl[1] > maxSat) {
            hsl[1] = maxSat;
            capped[0] = true;
            return ColorUtils.HSLToColor(hsl) | 0xFF000000;
        }
        return color;
    }

    private PaletteRoleResolver() {}

    public static final class ResolvedPalette {
        @NonNull public final Palette palette;
        @NonNull public final Mode mode;
        @NonNull public final String surfaceRule;

        @ColorInt public final int bgApp;
        @ColorInt public final int bgCard;
        @ColorInt public final int bgCardSubtle;
        @ColorInt public final int bgCardElevated;
        @ColorInt public final int border;
        @ColorInt public final int divider;
        @ColorInt public final int bgInput;
        @ColorInt public final int bgNav;
        @ColorInt public final int pillIndicator;
        @ColorInt public final int pillToggle;
        @ColorInt public final int textPrimary;
        @ColorInt public final int textSecondary;
        @ColorInt public final int textMuted;
        @ColorInt public final int accent;
        @ColorInt public final int accentOnFill;
        @ColorInt public final int accentText;
        @ColorInt public final int accentContainer;

        @NonNull public final Map<String, Integer> colors;
        @NonNull public final Map<String, Origin> origins;
        @NonNull public final List<String> failures;
        @NonNull public final String accentSource;
        public final boolean accentAdjusted;
        public final float accentSaturation;
        public final boolean lowChroma;

        ResolvedPalette(
                @NonNull Palette palette,
                @NonNull Mode mode,
                @NonNull String surfaceRule,
                @ColorInt int bgApp,
                @ColorInt int bgCard,
                @ColorInt int bgCardSubtle,
                @ColorInt int bgCardElevated,
                @ColorInt int border,
                @ColorInt int divider,
                @ColorInt int bgInput,
                @ColorInt int bgNav,
                @ColorInt int pillIndicator,
                @ColorInt int pillToggle,
                @ColorInt int textPrimary,
                @ColorInt int textSecondary,
                @ColorInt int textMuted,
                @ColorInt int accent,
                @ColorInt int accentOnFill,
                @ColorInt int accentText,
                @ColorInt int accentContainer,
                @NonNull Map<String, Origin> origins,
                @NonNull List<String> failures,
                @NonNull String accentSource,
                boolean accentAdjusted,
                float accentSaturation
        ) {
            this.palette = palette;
            this.mode = mode;
            this.surfaceRule = surfaceRule;
            this.bgApp = bgApp;
            this.bgCard = bgCard;
            this.bgCardSubtle = bgCardSubtle;
            this.bgCardElevated = bgCardElevated;
            this.border = border;
            this.divider = divider;
            this.bgInput = bgInput;
            this.bgNav = bgNav;
            this.pillIndicator = pillIndicator;
            this.pillToggle = pillToggle;
            this.textPrimary = textPrimary;
            this.textSecondary = textSecondary;
            this.textMuted = textMuted;
            this.accent = accent;
            this.accentOnFill = accentOnFill;
            this.accentText = accentText;
            this.accentContainer = accentContainer;

            LinkedHashMap<String, Integer> colorMap = new LinkedHashMap<>();
            colorMap.put("bgApp", bgApp);
            colorMap.put("bgCard", bgCard);
            colorMap.put("bgCardSubtle", bgCardSubtle);
            colorMap.put("bgCardElevated", bgCardElevated);
            colorMap.put("border", border);
            colorMap.put("divider", divider);
            colorMap.put("bgInput", bgInput);
            colorMap.put("bgNav", bgNav);
            colorMap.put("pillIndicator", pillIndicator);
            colorMap.put("pillToggle", pillToggle);
            colorMap.put("textPrimary", textPrimary);
            colorMap.put("textSecondary", textSecondary);
            colorMap.put("textMuted", textMuted);
            colorMap.put("accent", accent);
            colorMap.put("accentOnFill", accentOnFill);
            colorMap.put("accentText", accentText);
            colorMap.put("accentContainer", accentContainer);
            this.colors = Collections.unmodifiableMap(colorMap);

            this.origins = Collections.unmodifiableMap(new LinkedHashMap<>(origins));
            this.failures = Collections.unmodifiableList(new ArrayList<>(failures));
            this.accentSource = accentSource;
            this.accentAdjusted = accentAdjusted;
            this.accentSaturation = accentSaturation;
            this.lowChroma = accentSaturation < LOW_CHROMA_THRESHOLD;
        }
    }

    private static final class AdjustResult {
        @ColorInt final int color;
        final boolean adjusted;
        final boolean passed;

        AdjustResult(@ColorInt int color, boolean adjusted, boolean passed) {
            this.color = color;
            this.adjusted = adjusted;
            this.passed = passed;
        }
    }

    @NonNull
    public static ResolvedPalette resolve(@NonNull Palette palette, @NonNull Mode mode) {
        return resolveNeutral(palette, mode);
    }

    public static float chroma(@ColorInt int color) {
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        int max = Math.max(r, Math.max(g, b));
        int min = Math.min(r, Math.min(g, b));
        return (max - min) / 255f;
    }

    public static double contrast(@ColorInt int foreground, @ColorInt int background) {
        return ColorUtils.calculateContrast(foreground | 0xFF000000, background | 0xFF000000);
    }

    @NonNull
    public static String toHex(@ColorInt int color) {
        return String.format(Locale.US, "#%06X", (color & 0x00FFFFFF));
    }

    public static float surfaceLightness(@ColorInt int color) {
        return lightness(color);
    }

    public static float colorHue(@ColorInt int color) {
        return hue(color);
    }

    public static float hueDistance(float h1, float h2) {
        float diff = Math.abs(((h1 - h2) % 360f + 360f) % 360f);
        return Math.min(diff, 360f - diff);
    }

    public static float darkSurfaceMaxChroma(float hue) {
        float normHue = ((hue % 360f) + 360f) % 360f;
        return (normHue >= DARK_COOL_HUE_MIN && normHue <= DARK_COOL_HUE_MAX)
                ? DARK_SURFACE_COOL_MAX_CHROMA
                : DARK_SURFACE_OTHER_MAX_CHROMA;
    }

    private static float hue(@ColorInt int color) {
        float[] hsl = new float[3];
        ColorUtils.colorToHSL(color | 0xFF000000, hsl);
        return hsl[0];
    }

    private static float sat(@ColorInt int color) {
        float[] hsl = new float[3];
        ColorUtils.colorToHSL(color | 0xFF000000, hsl);
        return hsl[1];
    }

    private static float lightness(@ColorInt int color) {
        float[] hsl = new float[3];
        ColorUtils.colorToHSL(color | 0xFF000000, hsl);
        return hsl[2];
    }

    @ColorInt
    private static int hslColor(float h, float s, float l) {
        float[] hsl = new float[]{
                ((h % 360f) + 360f) % 360f,
                clamp01(s),
                clamp01(l)
        };
        return ColorUtils.HSLToColor(hsl) | 0xFF000000;
    }

    @ColorInt
    private static int withLightness(@ColorInt int color, float targetL) {
        float[] hsl = new float[3];
        ColorUtils.colorToHSL(color | 0xFF000000, hsl);
        hsl[2] = clamp01(targetL);
        return ColorUtils.HSLToColor(hsl) | 0xFF000000;
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private static boolean passesAll(@ColorInt int candidate, int[] bgs, double[] minRatios) {
        for (int i = 0; i < bgs.length; i++) {
            if (contrast(candidate, bgs[i]) < minRatios[i]) {
                return false;
            }
        }
        return true;
    }

    private static AdjustResult adjustForContrast(
            @ColorInt int base,
            int[] bgs,
            double[] minRatios,
            boolean preferLighter
    ) {
        if (passesAll(base, bgs, minRatios)) {
            return new AdjustResult(base, false, true);
        }
        float[] hsl = new float[3];
        ColorUtils.colorToHSL(base | 0xFF000000, hsl);
        float startL = hsl[2];

        for (int pass = 0; pass < 2; pass++) {
            boolean goLighter = (pass == 0) == preferLighter;
            float step = goLighter ? 0.01f : -0.01f;
            float l = startL;
            for (int iter = 0; iter < 110; iter++) {
                l = clamp01(l + step);
                int candidate = hslColor(hsl[0], hsl[1], l);
                if (passesAll(candidate, bgs, minRatios)) {
                    return new AdjustResult(candidate, true, true);
                }
                if (l == 0f || l == 1f) break;
            }
        }

        int whiteEdge = hslColor(hsl[0], hsl[1], 1f);
        int blackEdge = hslColor(hsl[0], hsl[1], 0f);
        double scoreWhite = minRatioScore(whiteEdge, bgs, minRatios);
        double scoreBlack = minRatioScore(blackEdge, bgs, minRatios);
        int best = scoreWhite >= scoreBlack ? whiteEdge : blackEdge;
        return new AdjustResult(best, true, passesAll(best, bgs, minRatios));
    }

    private static double minRatioScore(@ColorInt int candidate, int[] bgs, double[] minRatios) {
        double minScore = Double.MAX_VALUE;
        for (int i = 0; i < bgs.length; i++) {
            double score = contrast(candidate, bgs[i]) / minRatios[i];
            if (score < minScore) minScore = score;
        }
        return minScore;
    }

    private static AdjustResult pickAccentOnFill(@ColorInt int accent) {
        double cw = contrast(WHITE, accent);
        double cb = contrast(NEAR_BLACK, accent);
        if (cw >= 4.5 && cb >= 4.5) {
            return new AdjustResult(cw >= cb ? WHITE : NEAR_BLACK, false, true);
        }
        if (cw >= 4.5) {
            return new AdjustResult(WHITE, false, true);
        }
        if (cb >= 4.5) {
            return new AdjustResult(NEAR_BLACK, false, true);
        }
        if (contrast(PURE_BLACK, accent) >= 4.5) {
            return new AdjustResult(PURE_BLACK, true, true);
        }
        return new AdjustResult(cw >= cb ? WHITE : NEAR_BLACK, true, false);
    }

    @ColorInt
    private static int selectRoleAccent(@NonNull Palette palette) {
        Integer explicit = palette.getNamedColor("accent");
        if (explicit != null) return explicit;
        Integer secondary = palette.getNamedColor("secondary");
        if (secondary != null) return secondary;

        Integer best = null;
        float bestSat = -1f;
        for (Map.Entry<String, Integer> entry : palette.getNamedColors().entrySet()) {
            String key = entry.getKey();
            if ("background".equals(key) || "text".equals(key) || "neutral".equals(key)) {
                continue;
            }
            int c = entry.getValue();
            float l = lightness(c);
            if (l >= 0.20f && l <= 0.80f) {
                float s = sat(c);
                if (s > bestSat) {
                    bestSat = s;
                    best = c;
                }
            }
        }
        if (best != null) return best;
        Integer primary = palette.getNamedColor("primary");
        return primary != null ? primary : palette.getStop(0);
    }

    private static final class AccentChoice {
        @ColorInt final int color;
        @NonNull final String source;
        final boolean adjusted;
        final boolean passed;

        AccentChoice(@ColorInt int color, @NonNull String source, boolean adjusted, boolean passed) {
            this.color = color;
            this.source = source;
            this.adjusted = adjusted;
            this.passed = passed;
        }
    }

    @ColorInt
    private static int hslWithMaxChroma(float h, float baseSat, float targetL, float maxChroma) {
        float l = clamp01(targetL);
        float denom = 1f - Math.abs(2f * l - 1f);
        if (denom <= 0.0001f) {
            return hslColor(h, 0f, l);
        }
        float s = Math.min(clamp01(baseSat), maxChroma / denom);
        int color = hslColor(h, s, l);
        while (chroma(color) > maxChroma + 0.000001f && s > 0f) {
            s = Math.max(0f, s - 0.005f);
            color = hslColor(h, s, l);
        }
        return color;
    }

    @ColorInt
    private static int capChroma(@ColorInt int color, float maxChroma) {
        if (chroma(color) <= maxChroma + 0.000001f) {
            return color;
        }
        float[] hsl = new float[3];
        ColorUtils.colorToHSL(color | 0xFF000000, hsl);
        return hslWithMaxChroma(hsl[0], hsl[1], hsl[2], maxChroma);
    }

    @ColorInt
    private static int resolveHueSeed(@NonNull Palette palette) {
        if (palette.kind == Palette.Kind.RAMP) {
            return palette.getStop(0);
        }
        Integer primary = palette.getNamedColor("primary");
        if (primary != null) return primary;
        Integer text = palette.getNamedColor("text");
        if (text != null) return text;
        Integer bg = palette.getNamedColor("background");
        if (bg != null) return bg;
        Integer accent = palette.getNamedColor("accent");
        if (accent != null) return accent;
        return palette.getStop(0);
    }

    private static void collectAccentCandidates(
            @NonNull Palette palette,
            @NonNull List<String> names,
            @NonNull List<Integer> values
    ) {
        if (palette.kind == Palette.Kind.RAMP) {
            names.add("stop2");
            values.add(palette.getStop(2));
            names.add("stop3");
            values.add(palette.getStop(3));
            names.add("stop4");
            values.add(palette.getStop(4));
        } else {
            String[] keys = new String[]{"primary", "secondary", "accent", "tertiary"};
            for (String key : keys) {
                Integer c = palette.getNamedColor(key);
                if (c != null) {
                    names.add(key);
                    values.add(c);
                }
            }
        }
    }

    @NonNull
    private static AccentChoice selectModeAccent(@NonNull Palette palette, @ColorInt int bgCard, @NonNull Mode mode) {
        List<String> names = new ArrayList<>();
        List<Integer> values = new ArrayList<>();
        collectAccentCandidates(palette, names, values);
        int bestPassingIdx = -1;
        float bestPassingChroma = -1f;
        int bestAnyIdx = 0;
        float bestAnyChroma = -1f;
        for (int i = 0; i < values.size(); i++) {
            int c = values.get(i);
            float ch = chroma(c);
            if (ch > bestAnyChroma) {
                bestAnyChroma = ch;
                bestAnyIdx = i;
            }
            if (contrast(c, bgCard) >= 3.0 && ch > bestPassingChroma) {
                bestPassingChroma = ch;
                bestPassingIdx = i;
            }
        }
        if (bestPassingIdx >= 0) {
            return new AccentChoice(values.get(bestPassingIdx), names.get(bestPassingIdx), false, true);
        }
        AdjustResult adj = adjustForContrast(
                values.get(bestAnyIdx), new int[]{bgCard}, new double[]{3.0}, mode == Mode.DARK);
        return new AccentChoice(adj.color, names.get(bestAnyIdx), adj.adjusted, adj.passed);
    }

    @NonNull
    private static AccentChoice selectLightAccent(@NonNull Palette palette, @ColorInt int lightBgCard) {
        if ("midnight_neon".equals(palette.id)) {
            Integer secondary = palette.getNamedColor("secondary");
            if (secondary != null) {
                return new AccentChoice(secondary, "secondary", false, contrast(secondary, lightBgCard) >= 3.0);
            }
        }
        return selectModeAccent(palette, lightBgCard, Mode.LIGHT);
    }

    @NonNull
    private static AccentChoice darkenForWhiteText(@NonNull AccentChoice choice, @ColorInt int bgCard) {
        if (contrast(WHITE, choice.color) >= 4.5) {
            return choice;
        }
        AdjustResult res = adjustForContrast(choice.color, new int[]{WHITE}, new double[]{4.5}, false);
        boolean passed = res.passed && contrast(res.color, bgCard) >= 3.0;
        return new AccentChoice(res.color, choice.source, choice.adjusted || res.adjusted, passed);
    }

    @NonNull
    private static AccentChoice selectConsistentDarkAccent(
            @NonNull Palette palette,
            @NonNull AccentChoice lightChoice,
            @ColorInt int darkBgCard
    ) {
        if ("midnight_neon".equals(palette.id)) {
            Integer tertiary = palette.getNamedColor("tertiary");
            if (tertiary != null && contrast(tertiary, darkBgCard) >= 3.0) {
                return new AccentChoice(tertiary, "tertiary", false, true);
            }
        }
        float targetHue = hue(lightChoice.color);
        List<String> names = new ArrayList<>();
        List<Integer> values = new ArrayList<>();
        collectAccentCandidates(palette, names, values);
        int bestIdx = -1;
        float bestChroma = -1f;
        for (int i = 0; i < values.size(); i++) {
            int c = values.get(i);
            if (hueDistance(hue(c), targetHue) <= MAX_ACCENT_HUE_DIFF
                    && contrast(c, darkBgCard) >= 3.0) {
                float ch = chroma(c);
                if (ch > bestChroma) {
                    bestChroma = ch;
                    bestIdx = i;
                }
            }
        }
        if (bestIdx >= 0) {
            return new AccentChoice(values.get(bestIdx), names.get(bestIdx), false, true);
        }
        AdjustResult adj = adjustForContrast(
                lightChoice.color, new int[]{darkBgCard}, new double[]{3.0}, true);
        return new AccentChoice(adj.color, lightChoice.source, adj.adjusted, adj.passed);
    }

    @NonNull
    private static ResolvedPalette resolveNeutral(@NonNull Palette palette, @NonNull Mode mode) {
        LinkedHashMap<String, Origin> origins = new LinkedHashMap<>();
        List<String> failures = new ArrayList<>();

        int seed = resolveHueSeed(palette);
        float h = hue(seed);
        float baseSat = sat(seed);
        boolean isDark = mode == Mode.DARK;
        float darkMaxChroma = darkSurfaceMaxChroma(h);
        String surfaceRule = isDark
                ? String.format(Locale.US, "neutral dark (h=%.0f, maxC=%.2f)", h, darkMaxChroma)
                : "neutral light (maxC=0.035)";

        int bgApp, bgCard, bgCardSubtle, bgCardElevated, border, divider;
        int bgInput, bgNav, pillIndicator, pillToggle;
        int textPrimary, textSecondary, textMuted;

        if (isDark) {
            bgApp = hslWithMaxChroma(h, baseSat, DARK_BG_APP_L, darkMaxChroma);
            bgCard = hslWithMaxChroma(h, baseSat, DARK_BG_CARD_L, darkMaxChroma);
            bgCardSubtle = hslWithMaxChroma(h, baseSat, DARK_BG_SUBTLE_L, darkMaxChroma);
            bgCardElevated = hslWithMaxChroma(h, baseSat, DARK_BG_ELEVATED_L, darkMaxChroma);
            border = hslWithMaxChroma(h, baseSat, DARK_BORDER_L, darkMaxChroma);

            // Matches today's dark theme where divider_subtle == bg_card_elevated
            divider = bgCardElevated;
            bgInput = ColorUtils.blendARGB(bgCard, bgCardSubtle, 0.50f);
            bgNav = bgCardSubtle;
            pillIndicator = bgCardElevated;
            pillToggle = ColorUtils.blendARGB(bgApp, bgCard, 0.65f);

            int tpBase = hslWithMaxChroma(h, Math.min(baseSat, 0.14f), 0.95f, TEXT_MAX_CHROMA);
            AdjustResult tpRes = adjustForContrast(tpBase, new int[]{bgApp, bgCard}, new double[]{7.0, 7.0}, true);
            textPrimary = capChroma(tpRes.color, TEXT_MAX_CHROMA);
            if (!passesAll(textPrimary, new int[]{bgApp, bgCard}, new double[]{7.0, 7.0})) {
                failures.add("textPrimary");
            }

            int tsBase = hslWithMaxChroma(h, Math.min(baseSat, 0.20f), 0.72f, TEXT_MAX_CHROMA);
            AdjustResult tsRes = adjustForContrast(tsBase, new int[]{bgCard}, new double[]{4.5}, true);
            textSecondary = capChroma(tsRes.color, TEXT_MAX_CHROMA);
            if (contrast(textSecondary, bgCard) < 4.5) failures.add("textSecondary");

            int tmBase = hslWithMaxChroma(h, Math.min(baseSat, 0.20f), 0.56f, TEXT_MAX_CHROMA);
            AdjustResult tmRes = adjustForContrast(tmBase, new int[]{bgCard}, new double[]{3.5}, true);
            textMuted = capChroma(tmRes.color, TEXT_MAX_CHROMA);
            if (contrast(textMuted, bgCard) < 3.5) failures.add("textMuted");
        } else {
            bgCard = hslWithMaxChroma(h, baseSat, LIGHT_BG_CARD_L, LIGHT_SURFACE_MAX_CHROMA);
            bgApp = hslWithMaxChroma(h, baseSat, LIGHT_BG_APP_L, LIGHT_SURFACE_MAX_CHROMA);
            bgCardSubtle = hslWithMaxChroma(h, baseSat, LIGHT_BG_SUBTLE_L, LIGHT_SURFACE_MAX_CHROMA);
            bgCardElevated = hslWithMaxChroma(h, baseSat, LIGHT_BG_ELEVATED_L, LIGHT_SURFACE_MAX_CHROMA);
            border = hslWithMaxChroma(h, baseSat, LIGHT_BORDER_L, LIGHT_SURFACE_MAX_CHROMA);

            divider = ColorUtils.blendARGB(bgCard, border, 0.55f);
            bgInput = ColorUtils.blendARGB(bgCard, bgApp, 0.65f);
            bgNav = bgCard;
            // Matches today's light theme where pill_indicator_bg == pill_toggle_bg
            pillIndicator = ColorUtils.blendARGB(bgCard, bgApp, 0.78f);
            pillToggle = pillIndicator;

            int tpBase = hslWithMaxChroma(h, Math.min(baseSat, 0.14f), 0.12f, TEXT_MAX_CHROMA);
            AdjustResult tpRes = adjustForContrast(tpBase, new int[]{bgApp, bgCard}, new double[]{7.0, 7.0}, false);
            textPrimary = capChroma(tpRes.color, TEXT_MAX_CHROMA);
            if (!passesAll(textPrimary, new int[]{bgApp, bgCard}, new double[]{7.0, 7.0})) {
                failures.add("textPrimary");
            }

            int tsBase = hslWithMaxChroma(h, Math.min(baseSat, 0.20f), 0.34f, TEXT_MAX_CHROMA);
            AdjustResult tsRes = adjustForContrast(tsBase, new int[]{bgCard}, new double[]{4.5}, false);
            textSecondary = capChroma(tsRes.color, TEXT_MAX_CHROMA);
            if (contrast(textSecondary, bgCard) < 4.5) failures.add("textSecondary");

            int tmBase = hslWithMaxChroma(h, Math.min(baseSat, 0.20f), 0.45f, TEXT_MAX_CHROMA);
            AdjustResult tmRes = adjustForContrast(tmBase, new int[]{bgCard}, new double[]{3.5}, false);
            textMuted = capChroma(tmRes.color, TEXT_MAX_CHROMA);
            if (contrast(textMuted, bgCard) < 3.5) failures.add("textMuted");
        }

        if (contrast(border, bgCard) < 1.3) failures.add("border");

        origins.put("bgApp", Origin.DERIVED);
        origins.put("bgCard", Origin.DERIVED);
        origins.put("bgCardSubtle", Origin.DERIVED);
        origins.put("bgCardElevated", Origin.DERIVED);
        origins.put("border", Origin.DERIVED);
        origins.put("divider", Origin.DERIVED);
        origins.put("bgInput", Origin.DERIVED);
        origins.put("bgNav", Origin.DERIVED);
        origins.put("pillIndicator", Origin.DERIVED);
        origins.put("pillToggle", Origin.DERIVED);
        origins.put("textPrimary", Origin.DERIVED);
        origins.put("textSecondary", Origin.DERIVED);
        origins.put("textMuted", Origin.DERIVED);

        int lightBgCard = isDark
                ? hslWithMaxChroma(h, baseSat, LIGHT_BG_CARD_L, LIGHT_SURFACE_MAX_CHROMA)
                : bgCard;
        AccentChoice lightBaseAcc = selectLightAccent(palette, lightBgCard);
        AccentChoice lightFinalAcc = darkenForWhiteText(lightBaseAcc, lightBgCard);
        AccentChoice acc = isDark
                ? selectConsistentDarkAccent(palette, lightBaseAcc, bgCard)
                : lightFinalAcc;
        int accent = acc.color;
        origins.put("accent", acc.adjusted ? Origin.ADJUSTED : Origin.PALETTE);
        if (!acc.passed) failures.add("accent");
        if (isDark && hueDistance(hue(lightFinalAcc.color), hue(accent)) > MAX_ACCENT_HUE_DIFF) {
            failures.add("accentHue");
        }

        AdjustResult atRes = adjustForContrast(accent, new int[]{bgCard, bgApp}, new double[]{4.5, 3.0}, isDark);
        int accentText = atRes.color;
        origins.put("accentText", atRes.adjusted ? Origin.ADJUSTED : Origin.PALETTE);
        if (!atRes.passed) failures.add("accentText");

        int accentOnFill;
        if (isDark) {
            AdjustResult onFillRes = pickAccentOnFill(accent);
            accentOnFill = onFillRes.color;
            if (!onFillRes.passed) failures.add("accentOnFill");
        } else {
            accentOnFill = WHITE;
            if (contrast(WHITE, accent) < 4.5) failures.add("accentOnFill");
        }
        origins.put("accentOnFill", Origin.DERIVED);

        int accentContainer;
        if (!isDark && "midnight_neon".equals(palette.id)) {
            Integer neonTint = palette.getNamedColor("background");
            accentContainer = neonTint != null ? neonTint : ColorUtils.blendARGB(bgCard, accent, 0.18f);
            origins.put("accentContainer", Origin.PALETTE);
        } else {
            accentContainer = ColorUtils.blendARGB(bgCard, accent, 0.18f);
            origins.put("accentContainer", Origin.DERIVED);
        }

        checkSurfaceOrder(mode, bgApp, bgCard, bgCardSubtle, bgCardElevated, failures);

        return new ResolvedPalette(
                palette, mode, surfaceRule,
                bgApp, bgCard, bgCardSubtle, bgCardElevated,
                border, divider, bgInput, bgNav,
                pillIndicator, pillToggle,
                textPrimary, textSecondary, textMuted,
                accent, accentOnFill, accentText, accentContainer,
                origins, failures, acc.source, acc.adjusted, sat(accent)
        );
    }

    @SuppressWarnings("unused")
    @NonNull
    private static ResolvedPalette resolveRamp(@NonNull Palette palette, @NonNull Mode mode) {
        int s0 = palette.getStop(0);
        int s1 = palette.getStop(1);
        int s2 = palette.getStop(2);
        int s3 = palette.getStop(3);
        int s4 = palette.getStop(4);
        int s5 = palette.getStop(5);

        LinkedHashMap<String, Origin> origins = new LinkedHashMap<>();
        List<String> failures = new ArrayList<>();

        String surfaceRule;
        int bgApp, bgCard, bgCardSubtle, bgCardElevated, border, divider;
        int bgInput, bgNav, pillIndicator, pillToggle;
        int textPrimary, textSecondary, textMuted, accent, accentText;

        if (mode == Mode.DARK) {
            boolean useStops = false;
            int candApp = s0;
            int candCard = s1;
            int candSubtle = s1;
            int candElevated = s2;
            Origin candCardOrigin = Origin.PALETTE;
            Origin candSubtleOrigin = Origin.PALETTE;
            Origin candElevatedOrigin = Origin.PALETTE;

            if (lightness(s1) <= DARK_CARD_MAX_L && lightness(s2) <= DARK_SURFACE_MAX_L) {
                float lApp = lightness(candApp);
                if (lightness(candCard) < lApp + MIN_DARK_SURFACE_STEP) {
                    candCard = withLightness(candCard, lApp + 0.035f);
                    candCardOrigin = Origin.ADJUSTED;
                }
                float lCard = lightness(candCard);

                candSubtle = ColorUtils.blendARGB(candCard, s2, 0.38f);
                if (lightness(candSubtle) < lCard + MIN_DARK_SURFACE_STEP) {
                    candSubtle = withLightness(candSubtle, lCard + 0.035f);
                    candSubtleOrigin = Origin.ADJUSTED;
                }
                float lSubtle = lightness(candSubtle);

                candElevated = ColorUtils.blendARGB(candCard, s2, 0.78f);
                if (lightness(candElevated) < lSubtle + MIN_DARK_SURFACE_STEP) {
                    candElevated = withLightness(candElevated, lSubtle + 0.035f);
                    candElevatedOrigin = Origin.ADJUSTED;
                }

                if (lightness(candCard) <= DARK_CARD_MAX_L
                        && lightness(candSubtle) <= DARK_SURFACE_MAX_L
                        && lightness(candElevated) <= DARK_SURFACE_MAX_L) {
                    useStops = true;
                }
            }

            if (useStops) {
                surfaceRule = "stops";
                bgApp = candApp;
                bgCard = candCard;
                bgCardSubtle = candSubtle;
                bgCardElevated = candElevated;

                origins.put("bgApp", Origin.PALETTE);
                origins.put("bgCard", candCardOrigin);
                origins.put("bgCardSubtle", candSubtleOrigin);
                origins.put("bgCardElevated", candElevatedOrigin);

                border = s2;
                origins.put("border", Origin.PALETTE);
                AdjustResult borderRes = adjustForContrast(border, new int[]{bgCard}, new double[]{1.3}, true);
                border = borderRes.color;
                if (borderRes.adjusted) origins.put("border", Origin.ADJUSTED);
                if (!borderRes.passed) failures.add("border");

                // Matches today's dark theme where divider_subtle == bg_card_elevated
                divider = bgCardElevated;
                origins.put("divider", origins.get("bgCardElevated"));

                bgInput = ColorUtils.blendARGB(bgCard, bgCardSubtle, 0.50f);
                origins.put("bgInput", Origin.PALETTE);

                bgNav = bgCardSubtle;
                origins.put("bgNav", origins.get("bgCardSubtle"));

                pillIndicator = bgCardElevated;
                origins.put("pillIndicator", origins.get("bgCardElevated"));

                pillToggle = ColorUtils.blendARGB(bgApp, bgCard, 0.65f);
                origins.put("pillToggle", Origin.PALETTE);
            } else {
                surfaceRule = "derived from stop0";
                float h = hue(s0);
                float s = Math.min(sat(s0), DARK_DERIVED_MAX_S);
                float lApp = Math.min(lightness(s0), DARK_DERIVED_APP_MAX_L);

                bgApp = hslColor(h, s, lApp);
                bgCard = hslColor(h, s, lApp + 0.045f);
                bgCardSubtle = hslColor(h, s, lApp + 0.085f);
                bgCardElevated = hslColor(h, s, lApp + 0.12f);

                int borderBase = hslColor(h, s, lApp + 0.16f);
                AdjustResult borderRes = adjustForContrast(borderBase, new int[]{bgCard}, new double[]{1.3}, true);
                border = borderRes.color;
                if (!borderRes.passed) failures.add("border");

                // Matches today's dark theme where divider_subtle == bg_card_elevated
                divider = bgCardElevated;
                bgInput = ColorUtils.blendARGB(bgCard, bgCardSubtle, 0.50f);
                bgNav = bgCardSubtle;
                pillIndicator = bgCardElevated;
                pillToggle = ColorUtils.blendARGB(bgApp, bgCard, 0.65f);

                origins.put("bgApp", Origin.DERIVED);
                origins.put("bgCard", Origin.DERIVED);
                origins.put("bgCardSubtle", Origin.DERIVED);
                origins.put("bgCardElevated", Origin.DERIVED);
                origins.put("border", Origin.DERIVED);
                origins.put("divider", Origin.DERIVED);
                origins.put("bgInput", Origin.DERIVED);
                origins.put("bgNav", Origin.DERIVED);
                origins.put("pillIndicator", Origin.DERIVED);
                origins.put("pillToggle", Origin.DERIVED);
            }

            AdjustResult tpRes = adjustForContrast(s5, new int[]{bgApp, bgCard}, new double[]{7.0, 7.0}, true);
            textPrimary = tpRes.color;
            origins.put("textPrimary", tpRes.adjusted ? Origin.ADJUSTED : Origin.PALETTE);
            if (!tpRes.passed) failures.add("textPrimary");

            boolean[] tsCap = {false};
            int tsBase = capSaturation(ColorUtils.blendARGB(s4, s5, 0.35f), TEXT_SECONDARY_MUTED_MAX_S, tsCap);
            AdjustResult tsRes = adjustForContrast(tsBase, new int[]{bgCard}, new double[]{4.5}, true);
            textSecondary = tsRes.color;
            origins.put("textSecondary", (tsCap[0] || tsRes.adjusted) ? Origin.ADJUSTED : Origin.PALETTE);
            if (!tsRes.passed) failures.add("textSecondary");

            boolean[] tmCap = {false};
            int tmBase = capSaturation(ColorUtils.blendARGB(s3, s4, 0.45f), TEXT_SECONDARY_MUTED_MAX_S, tmCap);
            AdjustResult tmRes = adjustForContrast(tmBase, new int[]{bgCard}, new double[]{3.5}, true);
            textMuted = tmRes.color;
            origins.put("textMuted", (tmCap[0] || tmRes.adjusted) ? Origin.ADJUSTED : Origin.PALETTE);
            if (!tmRes.passed) failures.add("textMuted");

            accent = s3;
            origins.put("accent", Origin.PALETTE);

            AdjustResult atRes = adjustForContrast(accent, new int[]{bgCard, bgApp}, new double[]{4.5, 3.0}, true);
            accentText = atRes.color;
            origins.put("accentText", atRes.adjusted ? Origin.ADJUSTED : Origin.PALETTE);
            if (!atRes.passed) failures.add("accentText");
        } else {
            surfaceRule = "stops";
            bgCard = ColorUtils.blendARGB(s5, WHITE, 0.60f);
            origins.put("bgCard", Origin.PALETTE);

            bgApp = s5;
            origins.put("bgApp", Origin.PALETTE);
            if (lightness(bgCard) <= lightness(bgApp)) {
                bgCard = withLightness(bgCard, Math.min(0.99f, lightness(bgApp) + 0.03f));
                origins.put("bgCard", Origin.ADJUSTED);
            }

            bgCardSubtle = ColorUtils.blendARGB(bgCard, bgApp, 0.38f);
            origins.put("bgCardSubtle", Origin.PALETTE);

            bgCardElevated = ColorUtils.blendARGB(bgCard, bgApp, 0.85f);
            origins.put("bgCardElevated", Origin.PALETTE);
            if (lightness(bgCardElevated) >= lightness(bgCard)) {
                bgCardElevated = withLightness(bgCardElevated, Math.max(0f, lightness(bgCard) - 0.03f));
                origins.put("bgCardElevated", Origin.ADJUSTED);
            }

            int borderBase = ColorUtils.blendARGB(s4, bgApp, 0.40f);
            origins.put("border", Origin.PALETTE);
            AdjustResult borderRes = adjustForContrast(borderBase, new int[]{bgCard}, new double[]{1.3}, false);
            border = borderRes.color;
            if (borderRes.adjusted) origins.put("border", Origin.ADJUSTED);
            if (!borderRes.passed) failures.add("border");

            divider = ColorUtils.blendARGB(bgCard, border, 0.55f);
            origins.put("divider", Origin.PALETTE);

            bgInput = ColorUtils.blendARGB(bgCard, bgApp, 0.65f);
            origins.put("bgInput", Origin.PALETTE);

            bgNav = bgCard;
            origins.put("bgNav", origins.get("bgCard"));

            // Matches today's light theme where pill_indicator_bg == pill_toggle_bg
            pillIndicator = ColorUtils.blendARGB(bgCard, bgApp, 0.78f);
            origins.put("pillIndicator", Origin.PALETTE);
            pillToggle = pillIndicator;
            origins.put("pillToggle", origins.get("pillIndicator"));

            AdjustResult tpRes = adjustForContrast(s0, new int[]{bgApp, bgCard}, new double[]{7.0, 7.0}, false);
            textPrimary = tpRes.color;
            origins.put("textPrimary", tpRes.adjusted ? Origin.ADJUSTED : Origin.PALETTE);
            if (!tpRes.passed) failures.add("textPrimary");

            boolean[] tsCap = {false};
            int tsBase = capSaturation(s1, TEXT_SECONDARY_MUTED_MAX_S, tsCap);
            AdjustResult tsRes = adjustForContrast(tsBase, new int[]{bgCard}, new double[]{4.5}, false);
            textSecondary = tsRes.color;
            origins.put("textSecondary", (tsCap[0] || tsRes.adjusted) ? Origin.ADJUSTED : Origin.PALETTE);
            if (!tsRes.passed) failures.add("textSecondary");

            boolean[] tmCap = {false};
            int tmBase = capSaturation(ColorUtils.blendARGB(s1, s2, 0.55f), TEXT_SECONDARY_MUTED_MAX_S, tmCap);
            AdjustResult tmRes = adjustForContrast(tmBase, new int[]{bgCard}, new double[]{3.5}, false);
            textMuted = tmRes.color;
            origins.put("textMuted", (tmCap[0] || tmRes.adjusted) ? Origin.ADJUSTED : Origin.PALETTE);
            if (!tmRes.passed) failures.add("textMuted");

            accent = s3;
            origins.put("accent", Origin.PALETTE);

            AdjustResult atRes = adjustForContrast(accent, new int[]{bgCard, bgApp}, new double[]{4.5, 3.0}, false);
            accentText = atRes.color;
            origins.put("accentText", atRes.adjusted ? Origin.ADJUSTED : Origin.PALETTE);
            if (!atRes.passed) failures.add("accentText");
        }

        AdjustResult onFillRes = pickAccentOnFill(accent);
        int accentOnFill = onFillRes.color;
        origins.put("accentOnFill", Origin.DERIVED);
        if (!onFillRes.passed) failures.add("accentOnFill");

        int accentContainer = ColorUtils.blendARGB(bgCard, accent, 0.18f);
        origins.put("accentContainer", Origin.DERIVED);

        checkSurfaceOrder(mode, bgApp, bgCard, bgCardSubtle, bgCardElevated, failures);

        return new ResolvedPalette(
                palette, mode, surfaceRule,
                bgApp, bgCard, bgCardSubtle, bgCardElevated,
                border, divider, bgInput, bgNav,
                pillIndicator, pillToggle,
                textPrimary, textSecondary, textMuted,
                accent, accentOnFill, accentText, accentContainer,
                origins, failures, "stop3", false, sat(accent)
        );
    }

    @SuppressWarnings("unused")
    @NonNull
    private static ResolvedPalette resolveRole(@NonNull Palette palette, @NonNull Mode mode) {
        LinkedHashMap<String, Origin> origins = new LinkedHashMap<>();
        List<String> failures = new ArrayList<>();

        int accentSrc = selectRoleAccent(palette);
        String surfaceRule;
        int bgApp, bgCard, bgCardSubtle, bgCardElevated, border, divider;
        int bgInput, bgNav, pillIndicator, pillToggle;
        int textPrimary, textSecondary, textMuted, accent, accentText;

        if (mode == Mode.DARK) {
            surfaceRule = "derived from primary/darkest";
            Integer darkestObj = palette.getNamedColor("primary");
            int darkest;
            if (darkestObj != null) {
                darkest = darkestObj;
            } else {
                darkest = palette.getStop(0);
                double bestLum = ColorUtils.calculateLuminance(darkest);
                for (Integer c : palette.getNamedColors().values()) {
                    double lum = ColorUtils.calculateLuminance(c);
                    if (lum < bestLum) {
                        bestLum = lum;
                        darkest = c;
                    }
                }
            }

            float h = hue(darkest);
            float s = Math.min(0.32f, sat(darkest));

            bgApp = hslColor(h, s, 0.09f);
            origins.put("bgApp", Origin.DERIVED);

            bgCard = hslColor(h, s, 0.13f);
            origins.put("bgCard", Origin.DERIVED);

            bgCardSubtle = hslColor(h, s, 0.17f);
            origins.put("bgCardSubtle", Origin.DERIVED);

            bgCardElevated = hslColor(h, s, 0.21f);
            origins.put("bgCardElevated", Origin.DERIVED);

            int borderBase = hslColor(h, s, 0.26f);
            AdjustResult borderRes = adjustForContrast(borderBase, new int[]{bgCard}, new double[]{1.3}, true);
            border = borderRes.color;
            origins.put("border", Origin.DERIVED);
            if (!borderRes.passed) failures.add("border");

            // Matches today's dark theme where divider_subtle == bg_card_elevated
            divider = bgCardElevated;
            origins.put("divider", Origin.DERIVED);

            bgInput = hslColor(h, s, 0.15f);
            origins.put("bgInput", Origin.DERIVED);

            bgNav = bgCardSubtle;
            origins.put("bgNav", Origin.DERIVED);

            pillIndicator = bgCardElevated;
            origins.put("pillIndicator", Origin.DERIVED);

            pillToggle = hslColor(h, s, 0.11f);
            origins.put("pillToggle", Origin.DERIVED);

            int tpBase = hslColor(h, Math.min(0.14f, s), 0.96f);
            AdjustResult tpRes = adjustForContrast(tpBase, new int[]{bgApp, bgCard}, new double[]{7.0, 7.0}, true);
            textPrimary = tpRes.color;
            origins.put("textPrimary", Origin.DERIVED);
            if (!tpRes.passed) failures.add("textPrimary");

            int tsBase = hslColor(h, Math.min(0.16f, s), 0.72f);
            AdjustResult tsRes = adjustForContrast(tsBase, new int[]{bgCard}, new double[]{4.5}, true);
            textSecondary = tsRes.color;
            origins.put("textSecondary", Origin.DERIVED);
            if (!tsRes.passed) failures.add("textSecondary");

            int tmBase = hslColor(h, Math.min(0.14f, s), 0.56f);
            AdjustResult tmRes = adjustForContrast(tmBase, new int[]{bgCard}, new double[]{3.5}, true);
            textMuted = tmRes.color;
            origins.put("textMuted", Origin.DERIVED);
            if (!tmRes.passed) failures.add("textMuted");

            accent = accentSrc;
            origins.put("accent", Origin.PALETTE);

            AdjustResult atRes = adjustForContrast(accent, new int[]{bgCard, bgApp}, new double[]{4.5, 3.0}, true);
            accentText = atRes.color;
            origins.put("accentText", atRes.adjusted ? Origin.ADJUSTED : Origin.PALETTE);
            if (!atRes.passed) failures.add("accentText");
        } else {
            surfaceRule = "role background";
            Integer bgObj = palette.getNamedColor("background");
            bgApp = bgObj != null ? bgObj : WHITE;
            origins.put("bgApp", Origin.PALETTE);

            bgCard = ColorUtils.blendARGB(bgApp, WHITE, 0.72f);
            origins.put("bgCard", Origin.DERIVED);
            if (lightness(bgCard) <= lightness(bgApp)) {
                bgCard = withLightness(bgCard, Math.min(0.99f, lightness(bgApp) + 0.03f));
            }

            bgCardSubtle = ColorUtils.blendARGB(bgCard, bgApp, 0.40f);
            origins.put("bgCardSubtle", Origin.DERIVED);

            bgCardElevated = ColorUtils.blendARGB(bgCard, bgApp, 0.85f);
            origins.put("bgCardElevated", Origin.DERIVED);

            Integer borderSrc = palette.getNamedColor("neutral");
            if (borderSrc == null) borderSrc = palette.getNamedColor("tertiary");
            if (borderSrc == null) {
                Integer p = palette.getNamedColor("primary");
                borderSrc = ColorUtils.blendARGB(bgApp, p != null ? p : 0xFF333333, 0.25f);
            }
            int borderBase = ColorUtils.blendARGB(borderSrc, bgApp, 0.45f);
            AdjustResult borderRes = adjustForContrast(borderBase, new int[]{bgCard}, new double[]{1.3}, false);
            border = borderRes.color;
            origins.put("border", Origin.DERIVED);
            if (!borderRes.passed) failures.add("border");

            divider = ColorUtils.blendARGB(bgCard, border, 0.55f);
            origins.put("divider", Origin.DERIVED);

            bgInput = ColorUtils.blendARGB(bgCard, bgApp, 0.65f);
            origins.put("bgInput", Origin.DERIVED);

            bgNav = bgCard;
            origins.put("bgNav", Origin.DERIVED);

            // Matches today's light theme where pill_indicator_bg == pill_toggle_bg
            pillIndicator = ColorUtils.blendARGB(bgCard, bgApp, 0.78f);
            origins.put("pillIndicator", Origin.DERIVED);
            pillToggle = pillIndicator;
            origins.put("pillToggle", Origin.DERIVED);

            Integer seedColor = palette.getNamedColor("primary");
            if (seedColor == null) seedColor = palette.getNamedColor("text");
            if (seedColor == null) seedColor = accentSrc;
            float h = hue(seedColor);
            float s = Math.min(0.28f, sat(seedColor));

            Integer textRole = palette.getNamedColor("text");
            Integer primaryRole = palette.getNamedColor("primary");
            if (textRole != null) {
                AdjustResult tpRes = adjustForContrast(textRole, new int[]{bgApp, bgCard}, new double[]{7.0, 7.0}, false);
                textPrimary = tpRes.color;
                origins.put("textPrimary", tpRes.adjusted ? Origin.ADJUSTED : Origin.PALETTE);
                if (!tpRes.passed) failures.add("textPrimary");
            } else if (primaryRole != null) {
                AdjustResult tpRes = adjustForContrast(primaryRole, new int[]{bgApp, bgCard}, new double[]{7.0, 7.0}, false);
                textPrimary = tpRes.color;
                origins.put("textPrimary", tpRes.adjusted ? Origin.ADJUSTED : Origin.PALETTE);
                if (!tpRes.passed) failures.add("textPrimary");
            } else {
                int tpBase = hslColor(h, s, 0.14f);
                AdjustResult tpRes = adjustForContrast(tpBase, new int[]{bgApp, bgCard}, new double[]{7.0, 7.0}, false);
                textPrimary = tpRes.color;
                origins.put("textPrimary", Origin.DERIVED);
                if (!tpRes.passed) failures.add("textPrimary");
            }

            int tsBase = hslColor(h, Math.min(0.22f, s), 0.34f);
            AdjustResult tsRes = adjustForContrast(tsBase, new int[]{bgCard}, new double[]{4.5}, false);
            textSecondary = tsRes.color;
            origins.put("textSecondary", Origin.DERIVED);
            if (!tsRes.passed) failures.add("textSecondary");

            int tmBase = hslColor(h, Math.min(0.18f, s), 0.45f);
            AdjustResult tmRes = adjustForContrast(tmBase, new int[]{bgCard}, new double[]{3.5}, false);
            textMuted = tmRes.color;
            origins.put("textMuted", Origin.DERIVED);
            if (!tmRes.passed) failures.add("textMuted");

            accent = accentSrc;
            origins.put("accent", Origin.PALETTE);

            AdjustResult atRes = adjustForContrast(accent, new int[]{bgCard, bgApp}, new double[]{4.5, 3.0}, false);
            accentText = atRes.color;
            origins.put("accentText", atRes.adjusted ? Origin.ADJUSTED : Origin.PALETTE);
            if (!atRes.passed) failures.add("accentText");
        }

        AdjustResult onFillRes = pickAccentOnFill(accent);
        int accentOnFill = onFillRes.color;
        origins.put("accentOnFill", Origin.DERIVED);
        if (!onFillRes.passed) failures.add("accentOnFill");

        int accentContainer = ColorUtils.blendARGB(bgCard, accent, 0.18f);
        origins.put("accentContainer", Origin.DERIVED);

        checkSurfaceOrder(mode, bgApp, bgCard, bgCardSubtle, bgCardElevated, failures);

        return new ResolvedPalette(
                palette, mode, surfaceRule,
                bgApp, bgCard, bgCardSubtle, bgCardElevated,
                border, divider, bgInput, bgNav,
                pillIndicator, pillToggle,
                textPrimary, textSecondary, textMuted,
                accent, accentOnFill, accentText, accentContainer,
                origins, failures, "role", false, sat(accent)
        );
    }

    private static void checkSurfaceOrder(
            @NonNull Mode mode,
            @ColorInt int bgApp,
            @ColorInt int bgCard,
            @ColorInt int bgCardSubtle,
            @ColorInt int bgCardElevated,
            @NonNull List<String> failures
    ) {
        float lApp = lightness(bgApp);
        float lCard = lightness(bgCard);
        float lSubtle = lightness(bgCardSubtle);
        float lElevated = lightness(bgCardElevated);
        if (mode == Mode.DARK) {
            // 0.028f allows 8-bit RGB quantization of exact 0.030 steps (e.g. 0.145 - 0.116 = 0.029)
            if (lCard - lApp < 0.028f || lSubtle - lCard < 0.028f || lElevated - lSubtle < 0.028f) {
                failures.add("surfaceOrder");
            }
        } else {
            if (lCard <= lApp || lCard <= lElevated) {
                failures.add("surfaceOrder");
            }
        }
    }
}