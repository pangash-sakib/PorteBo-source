package com.sakib.portebo.ui;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Fix 52 stage 1: Builds and exports the Dev Mode palette role & contrast report.
 */
public final class PaletteReport {

    public interface ReportCallback {
        void onReady(@NonNull String reportText);
    }

    public interface ExportCallback {
        void onReady(@Nullable File file);
    }

    private static final String EXPORT_DIR = "reports";
    private static final String EXPORT_FILE_NAME = "portebo-palette-report.txt";

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private PaletteReport() {}

    public static void buildReportAsync(@NonNull ReportCallback callback) {
        WORKER.execute(() -> {
            final String text = buildReport();
            MAIN_HANDLER.post(() -> callback.onReady(text));
        });
    }

    @NonNull
    public static String buildReport() {
        StringBuilder sb = new StringBuilder();
        List<String> allFailures = new ArrayList<>();
        List<String> lowChromaPalettes = new ArrayList<>();

        sb.append("PorteBo Palette Report (Fix 52 stage 2d)\n");
        sb.append("Palettes: ").append(Palette.ALL.size()).append(" (15 RAMP + 5 ROLE)\n");
        sb.append(String.format(Locale.US,
                "Chroma caps: DARK_COOL(%.0f-%.0f)=%.2f DARK_OTHER=%.2f LIGHT_SURFACE=%.3f TEXT=%.3f\n",
                PaletteRoleResolver.DARK_COOL_HUE_MIN,
                PaletteRoleResolver.DARK_COOL_HUE_MAX,
                PaletteRoleResolver.DARK_SURFACE_COOL_MAX_CHROMA,
                PaletteRoleResolver.DARK_SURFACE_OTHER_MAX_CHROMA,
                PaletteRoleResolver.LIGHT_SURFACE_MAX_CHROMA,
                PaletteRoleResolver.TEXT_MAX_CHROMA));
        sb.append("Shared tokens:\n");
        sb.append("  LIGHT: pillIndicator == pillToggle (matches #EEF2F6)\n");
        sb.append("  DARK:  divider == bgCardElevated (matches #1E293B)\n");
        sb.append("Excluded: tier_whitelist, tier_greylist, tier_blacklist, bg_pure_black\n");
        sb.append("Eye Comfort: not resolved here (accent softened via ThemePaletteManager)\n");
        sb.append("========================================\n\n");

        PaletteRoleResolver.Mode[] modes = new PaletteRoleResolver.Mode[]{
                PaletteRoleResolver.Mode.LIGHT,
                PaletteRoleResolver.Mode.DARK
        };

        for (Palette palette : Palette.ALL) {
            sb.append(palette.name)
                    .append(" (id=").append(palette.id)
                    .append(", kind=").append(palette.kind.name()).append(")\n");

            if (palette.kind == Palette.Kind.RAMP) {
                sb.append("Source stops: ");
                int[] stops = palette.getStops();
                for (int i = 0; i < stops.length; i++) {
                    if (i > 0) sb.append(" ");
                    sb.append(PaletteRoleResolver.toHex(stops[i]));
                }
                sb.append("\n");
            } else {
                sb.append("Source roles: ");
                boolean first = true;
                for (Map.Entry<String, Integer> entry : palette.getNamedColors().entrySet()) {
                    if (!first) sb.append(", ");
                    first = false;
                    sb.append(entry.getKey()).append("=")
                            .append(PaletteRoleResolver.toHex(entry.getValue()));
                }
                sb.append("\n");
            }

            boolean chromaRecorded = false;
            PaletteRoleResolver.ResolvedPalette lightRp = null;
            for (PaletteRoleResolver.Mode mode : modes) {
                PaletteRoleResolver.ResolvedPalette rp = PaletteRoleResolver.resolve(palette, mode);
                if (mode == PaletteRoleResolver.Mode.LIGHT) {
                    lightRp = rp;
                }

                String satStr = String.format(Locale.US, "%.2f", rp.accentSaturation);
                if (!chromaRecorded) {
                    chromaRecorded = true;
                    if (rp.lowChroma) {
                        lowChromaPalettes.add(palette.id + " (" + satStr + ")");
                    }
                }

                sb.append("  --- ").append(mode.name()).append(" ---\n");
                sb.append(String.format(Locale.US,
                        "  Surface rule: %s | L: bgApp=%.3f bgCard=%.3f bgCardSubtle=%.3f bgCardElevated=%.3f border=%.3f | accentSat=%s%s\n",
                        rp.surfaceRule,
                        PaletteRoleResolver.surfaceLightness(rp.bgApp),
                        PaletteRoleResolver.surfaceLightness(rp.bgCard),
                        PaletteRoleResolver.surfaceLightness(rp.bgCardSubtle),
                        PaletteRoleResolver.surfaceLightness(rp.bgCardElevated),
                        PaletteRoleResolver.surfaceLightness(rp.border),
                        satStr,
                        rp.lowChroma ? " [low chroma]" : ""));
                sb.append(String.format(Locale.US,
                        "  Chroma: bgApp=%.3f bgCard=%.3f textPrimary=%.3f textSecondary=%.3f textMuted=%.3f\n",
                        PaletteRoleResolver.chroma(rp.bgApp),
                        PaletteRoleResolver.chroma(rp.bgCard),
                        PaletteRoleResolver.chroma(rp.textPrimary),
                        PaletteRoleResolver.chroma(rp.textSecondary),
                        PaletteRoleResolver.chroma(rp.textMuted)));
                float surfaceHue = PaletteRoleResolver.colorHue(rp.bgApp);
                float accentHue = PaletteRoleResolver.colorHue(rp.accent);
                String hueDiffText = (mode == PaletteRoleResolver.Mode.DARK && lightRp != null)
                        ? String.format(Locale.US, ", dH=%.1f",
                                PaletteRoleResolver.hueDistance(PaletteRoleResolver.colorHue(lightRp.accent), accentHue))
                        : "";
                sb.append(String.format(Locale.US,
                        "  Hue: surface=%.1f accent=%.1f%s\n",
                        surfaceHue, accentHue, hueDiffText));
                sb.append(String.format(Locale.US,
                        "  Accent source: %s (chroma=%.3f, adjusted=%s)\n",
                        rp.accentSource,
                        PaletteRoleResolver.chroma(rp.accent),
                        rp.accentAdjusted ? "yes" : "no"));
                if (mode == PaletteRoleResolver.Mode.LIGHT && "midnight_neon".equals(palette.id)) {
                    sb.append(String.format(Locale.US,
                            "  accentContainer (%s): textPrimary=%.2f textSecondary=%.2f textMuted=%.2f accentText=%.2f\n",
                            PaletteRoleResolver.toHex(rp.accentContainer),
                            PaletteRoleResolver.contrast(rp.textPrimary, rp.accentContainer),
                            PaletteRoleResolver.contrast(rp.textSecondary, rp.accentContainer),
                            PaletteRoleResolver.contrast(rp.textMuted, rp.accentContainer),
                            PaletteRoleResolver.contrast(rp.accentText, rp.accentContainer)));
                }

                for (Map.Entry<String, Integer> entry : rp.colors.entrySet()) {
                    String role = entry.getKey();
                    int color = entry.getValue();
                    PaletteRoleResolver.Origin origin = rp.origins.get(role);
                    String originLabel = origin != null ? origin.label : "derived";
                    boolean failed = rp.failures.contains(role);
                    sb.append(String.format(Locale.US, "  %-16s %s  (%s)%s\n",
                            role,
                            PaletteRoleResolver.toHex(color),
                            originLabel,
                            failed ? " [FAIL]" : ""));
                }

                double tpApp = PaletteRoleResolver.contrast(rp.textPrimary, rp.bgApp);
                double tpCard = PaletteRoleResolver.contrast(rp.textPrimary, rp.bgCard);
                double tsCard = PaletteRoleResolver.contrast(rp.textSecondary, rp.bgCard);
                double tmCard = PaletteRoleResolver.contrast(rp.textMuted, rp.bgCard);
                double atCard = PaletteRoleResolver.contrast(rp.accentText, rp.bgCard);
                double atApp = PaletteRoleResolver.contrast(rp.accentText, rp.bgApp);
                double onAcc = PaletteRoleResolver.contrast(rp.accentOnFill, rp.accent);
                double bdCard = PaletteRoleResolver.contrast(rp.border, rp.bgCard);

                sb.append(String.format(Locale.US,
                        "  Contrast: textPrimary/bgApp=%.2f textPrimary/bgCard=%.2f textSecondary/bgCard=%.2f\n",
                        tpApp, tpCard, tsCard));
                sb.append(String.format(Locale.US,
                        "            textMuted/bgCard=%.2f accentText/bgCard=%.2f accentText/bgApp=%.2f\n",
                        tmCard, atCard, atApp));
                sb.append(String.format(Locale.US,
                        "            accentOnFill/accent=%.2f border/bgCard=%.2f\n",
                        onAcc, bdCard));

                if (!rp.failures.isEmpty()) {
                    StringBuilder failLine = new StringBuilder();
                    failLine.append(palette.id).append(" ").append(mode.name()).append(": ");
                    for (int i = 0; i < rp.failures.size(); i++) {
                        if (i > 0) failLine.append(", ");
                        failLine.append(rp.failures.get(i));
                    }
                    allFailures.add(failLine.toString());
                    sb.append("  FAIL: ").append(failLine).append("\n");
                }
            }
            sb.append("\n");
        }

        sb.append("========================================\n");
        sb.append("SUMMARY\n");
        sb.append("Low chroma (< 0.20): ");
        if (lowChromaPalettes.isEmpty()) {
            sb.append("none\n");
        } else {
            for (int i = 0; i < lowChromaPalettes.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(lowChromaPalettes.get(i));
            }
            sb.append("\n");
        }
        sb.append("FAIL count: ").append(allFailures.size()).append("\n");
        for (String f : allFailures) {
            sb.append("  - ").append(f).append("\n");
        }
        return sb.toString();
    }

    public static void exportReportTempFileAsync(
            @NonNull Context context,
            @NonNull String reportText,
            @NonNull ExportCallback callback
    ) {
        final Context appCtx = context.getApplicationContext() != null
                ? context.getApplicationContext()
                : context;
        WORKER.execute(() -> {
            File outFile = null;
            try {
                File cacheDir = appCtx.getCacheDir();
                if (cacheDir != null) {
                    File exportDir = new File(cacheDir, EXPORT_DIR);
                    if (exportDir.exists() || exportDir.mkdirs()) {
                        File candidate = new File(exportDir, EXPORT_FILE_NAME);
                        try (FileOutputStream fos = new FileOutputStream(candidate, false)) {
                            fos.write(reportText.getBytes(StandardCharsets.UTF_8));
                            fos.flush();
                        }
                        outFile = candidate;
                    }
                }
            } catch (Exception ignored) {
                outFile = null;
            }
            final File result = outFile;
            MAIN_HANDLER.post(() -> callback.onReady(result));
        });
    }
}