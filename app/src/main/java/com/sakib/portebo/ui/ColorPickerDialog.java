package com.sakib.portebo.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.sakib.portebo.R;
import com.sakib.portebo.util.Haptics;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ColorPickerDialog {
    private ColorPickerDialog() {}

    public static void show(Context context, Runnable onApplied) {
        View v = LayoutInflater.from(context).inflate(R.layout.dialog_color_picker, null, false);

        TextView title = v.findViewById(R.id.tvColorPickerTitle);
        TextView subtitle = v.findViewById(R.id.tvColorPickerSubtitle);
        View previewBanner = v.findViewById(R.id.layoutColorPreviewBanner);
        TextView previewLabel = v.findViewById(R.id.tvColorPreviewLabel);
        TextView previewHex = v.findViewById(R.id.tvColorPreviewHex);
        TextView tabSolid = v.findViewById(R.id.tabSingleColor);
        TextView tabGrad = v.findViewById(R.id.tabGradientColor);
        LinearLayout gradPanel = v.findViewById(R.id.layoutGradientOptions);
        LinearLayout gradPresetsContainer = v.findViewById(R.id.layoutGradientPresetRows);
        TextView buildGradTitle = v.findViewById(R.id.tvBuildGradientTitle);
        TextView swapBtn = v.findViewById(R.id.btnSwapGradient);
        View cardStart = v.findViewById(R.id.cardStopStart);
        View cardEnd = v.findViewById(R.id.cardStopEnd);
        View swatchStart = v.findViewById(R.id.swatchStopStart);
        View swatchEnd = v.findViewById(R.id.swatchStopEnd);
        TextView hexStart = v.findViewById(R.id.tvStopStartHex);
        TextView hexEnd = v.findViewById(R.id.tvStopEndHex);
        TextView dirDiag = v.findViewById(R.id.btnDirDiag);
        TextView dirHoriz = v.findViewById(R.id.btnDirHoriz);
        TextView dirVert = v.findViewById(R.id.btnDirVert);
        TextView swatchHint = v.findViewById(R.id.tvTapSwatchHint);
        LinearLayout quickSwatches = v.findViewById(R.id.layoutQuickSwatches);
        TextView mixerTitle = v.findViewById(R.id.tvCustomMixerTitle);
        EditText etHex = v.findViewById(R.id.etCustomHex);
        TextView hueLabel = v.findViewById(R.id.tvHueLabel);
        TextView satLabel = v.findViewById(R.id.tvSatLabel);
        TextView valLabel = v.findViewById(R.id.tvValLabel);
        TextView hueVal = v.findViewById(R.id.tvHueVal);
        TextView satVal = v.findViewById(R.id.tvSatVal);
        TextView valVal = v.findViewById(R.id.tvValVal);
        View trackHue = v.findViewById(R.id.trackHue);
        View trackSat = v.findViewById(R.id.trackSat);
        View trackVal = v.findViewById(R.id.trackVal);
        SeekBar seekHue = v.findViewById(R.id.seekHue);
        SeekBar seekSat = v.findViewById(R.id.seekSaturation);
        SeekBar seekVal = v.findViewById(R.id.seekValue);
        MaterialButton cancelBtn = v.findViewById(R.id.btnColorCancel);
        MaterialButton applyBtn = v.findViewById(R.id.btnColorApply);

        title.setText(LanguageManager.text(context, "Choose app color", "App-এর Color বেছে নাও"));
        subtitle.setText(LanguageManager.text(context, "Pick any custom single color or gradient style", "একটা Color অথবা Gradient সিলেক্ট করো"));
        buildGradTitle.setText(LanguageManager.text(context, "Build custom gradient", "নিজের Gradient বানাও"));
        mixerTitle.setText(LanguageManager.text(context, "Custom color mixer", "নিজের মতো Color বানাও"));
        hueLabel.setText(LanguageManager.text(context, "Hue", "রঙ"));
        satLabel.setText(LanguageManager.text(context, "Sat", "গাঢ়"));
        valLabel.setText(LanguageManager.text(context, "Bri", "আলো"));
        cancelBtn.setText(LanguageManager.text(context, "Cancel", "বাতিল"));
        applyBtn.setText(LanguageManager.text(context, "Apply", "Apply করো"));
        ThemePaletteManager.applyNeutralOutline(cancelBtn, 14);

        GradientDrawable rainbow = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000}
        );
        rainbow.setCornerRadius(ThemePaletteManager.dpToPx(context, 99));
        trackHue.setBackground(rainbow);

        final boolean[] gradientMode = {ThemePaletteManager.isGradientMode(context)};
        final String[] solidHex = {ThemePaletteManager.getSolidHex(context)};
        final String[] startHex = {ThemePaletteManager.getGradientStartHex(context)};
        final String[] endHex = {ThemePaletteManager.getGradientEndHex(context)};
        final int[] angle = {ThemePaletteManager.getGradientAngle(context)};
        final boolean[] editingEnd = {false};
        final boolean[] updatingSliders = {false};

        final List<FrameLayout> solidSwatchTiles = new ArrayList<>();
        final List<ImageView> solidSwatchChecks = new ArrayList<>();
        final List<LinearLayout> gradientPresetCards = new ArrayList<>();

        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
            if (r > 0) rp.topMargin = ThemePaletteManager.dpToPx(context, 8);
            quickSwatches.addView(row, rp);
            for (int c = 0; c < 4; c++) {
                FrameLayout tile = new FrameLayout(context);
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, ThemePaletteManager.dpToPx(context, 40), 1f);
                cp.setMargins(ThemePaletteManager.dpToPx(context, 5), 0, ThemePaletteManager.dpToPx(context, 5), 0);

                ImageView check = new ImageView(context);
                check.setImageResource(R.drawable.ic_check);
                check.setColorFilter(Color.WHITE);
                int iconSize = ThemePaletteManager.dpToPx(context, 16);
                tile.addView(check, new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER));

                solidSwatchTiles.add(tile);
                solidSwatchChecks.add(check);
                row.addView(tile, cp);
            }
        }

        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
            if (r > 0) rp.topMargin = ThemePaletteManager.dpToPx(context, 6);
            gradPresetsContainer.addView(row, rp);
            for (int c = 0; c < 3; c++) {
                ThemePaletteManager.GradientPreset gp = ThemePaletteManager.GRADIENT_PRESETS[r * 3 + c];
                LinearLayout item = new LinearLayout(context);
                item.setOrientation(LinearLayout.VERTICAL);
                item.setGravity(Gravity.CENTER);
                int p = ThemePaletteManager.dpToPx(context, 5);
                item.setPadding(p, p, p, p);

                View bar = new View(context);
                bar.setBackground(ThemePaletteManager.createDraftDrawable(context, true, gp.startHex, gp.startHex, gp.endHex, gp.angle, 8));
                item.addView(bar, new LinearLayout.LayoutParams(-1, ThemePaletteManager.dpToPx(context, 24)));

                TextView lbl = new TextView(context);
                lbl.setText(gp.label);
                lbl.setTextSize(10f);
                lbl.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
                lbl.setGravity(Gravity.CENTER);
                lbl.setMaxLines(1);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.topMargin = ThemePaletteManager.dpToPx(context, 4);
                item.addView(lbl, lp);

                LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(0, -2, 1f);
                ip.setMargins(ThemePaletteManager.dpToPx(context, 3), 0, ThemePaletteManager.dpToPx(context, 3), 0);
                gradientPresetCards.add(item);
                row.addView(item, ip);
            }
        }

        Runnable refreshUi = () -> {
            String activeHex = gradientMode[0] ? (editingEnd[0] ? endHex[0] : startHex[0]) : solidHex[0];
            int activeColor = ThemePaletteManager.parseSafeColor(activeHex, 0xFFE50914);

            previewBanner.setBackground(ThemePaletteManager.createDraftDrawable(
                    context, gradientMode[0], solidHex[0], startHex[0], endHex[0], angle[0], 14));
            applyBtn.setBackground(ThemePaletteManager.createDraftDrawable(
                    context, gradientMode[0], solidHex[0], startHex[0], endHex[0], angle[0], 14));
            previewLabel.setText(gradientMode[0]
                    ? LanguageManager.text(context, "Gradient Preview", "Gradient প্রিভিউ")
                    : LanguageManager.text(context, "Color Preview", "Single Color প্রিভিউ"));
            previewHex.setText(gradientMode[0]
                    ? startHex[0].toUpperCase(Locale.US) + " -> " + endHex[0].toUpperCase(Locale.US)
                    : solidHex[0].toUpperCase(Locale.US));

            int primaryTxt = ContextCompat.getColor(context, R.color.text_primary);
            int secondaryTxt = ContextCompat.getColor(context, R.color.text_secondary);

            styleModeTab(context, tabSolid, !gradientMode[0], primaryTxt, secondaryTxt);
            styleModeTab(context, tabGrad, gradientMode[0], primaryTxt, secondaryTxt);
            gradPanel.setVisibility(gradientMode[0] ? View.VISIBLE : View.GONE);

            if (gradientMode[0]) {
                swatchHint.setText(LanguageManager.text(
                        context,
                        editingEnd[0] ? "Tap a swatch for Color 2 (End):" : "Tap a swatch for Color 1 (Start):",
                        editingEnd[0] ? "Color 2-এর জন্য নিচ থেকে ট্যাপ করো:" : "Color 1-এর জন্য নিচ থেকে ট্যাপ করো:"
                ));
            } else {
                swatchHint.setText(LanguageManager.text(context, "Preset colors:", "Preset কালার:"));
            }

            for (int i = 0; i < solidSwatchTiles.size() && i < ThemePaletteManager.SOLID_PRESETS.length; i++) {
                String presetHex = ThemePaletteManager.SOLID_PRESETS[i];
                int col = ThemePaletteManager.parseSafeColor(presetHex, 0xFFE50914);
                boolean selected = presetHex.equalsIgnoreCase(activeHex);
                styleSwatchTile(context, solidSwatchTiles.get(i), col, selected);
                solidSwatchChecks.get(i).setVisibility(selected ? View.VISIBLE : View.GONE);
            }

            for (int i = 0; i < gradientPresetCards.size() && i < ThemePaletteManager.GRADIENT_PRESETS.length; i++) {
                ThemePaletteManager.GradientPreset gp = ThemePaletteManager.GRADIENT_PRESETS[i];
                boolean selected = gp.startHex.equalsIgnoreCase(startHex[0])
                        && gp.endHex.equalsIgnoreCase(endHex[0])
                        && gp.angle == angle[0];
                stylePresetCard(context, gradientPresetCards.get(i),
                        ThemePaletteManager.parseSafeColor(gp.startHex, 0xFFE50914), selected);
            }

            int startCol = ThemePaletteManager.parseSafeColor(startHex[0], 0xFFE50914);
            int endCol = ThemePaletteManager.parseSafeColor(endHex[0], 0xFFF97316);
            setRoundSwatch(swatchStart, startCol, 8, context);
            setRoundSwatch(swatchEnd, endCol, 8, context);
            hexStart.setText(startHex[0].toUpperCase(Locale.US));
            hexEnd.setText(endHex[0].toUpperCase(Locale.US));

            styleStopCard(cardStart, startCol, !editingEnd[0], context);
            styleStopCard(cardEnd, endCol, editingEnd[0], context);

            styleDirectionButton(context, dirDiag, angle[0] == 135, gradientMode[0], solidHex[0], startHex[0], endHex[0], angle[0], secondaryTxt);
            styleDirectionButton(context, dirHoriz, angle[0] == 90, gradientMode[0], solidHex[0], startHex[0], endHex[0], angle[0], secondaryTxt);
            styleDirectionButton(context, dirVert, angle[0] == 180, gradientMode[0], solidHex[0], startHex[0], endHex[0], angle[0], secondaryTxt);

            float[] hsv = new float[3];
            Color.colorToHSV(activeColor, hsv);
            hueVal.setText(Math.round(hsv[0]) + "°");
            satVal.setText(Math.round(hsv[1] * 100f) + "%");
            valVal.setText(Math.round(hsv[2] * 100f) + "%");

            int pureHueColor = Color.HSVToColor(new float[]{hsv[0], 1f, 1f});
            int satLow = Color.HSVToColor(new float[]{hsv[0], 0f, hsv[2]});
            int satHigh = Color.HSVToColor(new float[]{hsv[0], 1f, hsv[2]});
            int valHigh = Color.HSVToColor(new float[]{hsv[0], hsv[1], 1f});

            GradientDrawable satGrad = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{satLow, satHigh});
            satGrad.setCornerRadius(ThemePaletteManager.dpToPx(context, 99));
            trackSat.setBackground(satGrad);

            GradientDrawable valGrad = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFF000000, valHigh});
            valGrad.setCornerRadius(ThemePaletteManager.dpToPx(context, 99));
            trackVal.setBackground(valGrad);

            seekHue.setThumb(makeThumbDrawable(context, pureHueColor));
            seekSat.setThumb(makeThumbDrawable(context, activeColor));
            seekVal.setThumb(makeThumbDrawable(context, activeColor));
        };

        Runnable syncSlidersFromActiveHex = () -> {
            updatingSliders[0] = true;
            String active = gradientMode[0] ? (editingEnd[0] ? endHex[0] : startHex[0]) : solidHex[0];
            float[] hsv = new float[3];
            Color.colorToHSV(ThemePaletteManager.parseSafeColor(active, 0xFFE50914), hsv);
            seekHue.setProgress(Math.round(hsv[0]));
            seekSat.setProgress(Math.round(hsv[1] * 100f));
            seekVal.setProgress(Math.round(hsv[2] * 100f));
            etHex.setText(active.toUpperCase(Locale.US));
            updatingSliders[0] = false;
        };

        for (int i = 0; i < solidSwatchTiles.size() && i < ThemePaletteManager.SOLID_PRESETS.length; i++) {
            final String hex = ThemePaletteManager.SOLID_PRESETS[i];
            solidSwatchTiles.get(i).setOnClickListener(clicked -> {
                if (gradientMode[0]) {
                    if (editingEnd[0]) endHex[0] = hex;
                    else startHex[0] = hex;
                } else {
                    solidHex[0] = hex;
                }
                syncSlidersFromActiveHex.run();
                refreshUi.run();
            });
        }

        for (int i = 0; i < gradientPresetCards.size() && i < ThemePaletteManager.GRADIENT_PRESETS.length; i++) {
            final ThemePaletteManager.GradientPreset gp = ThemePaletteManager.GRADIENT_PRESETS[i];
            gradientPresetCards.get(i).setOnClickListener(clicked -> {
                startHex[0] = gp.startHex;
                endHex[0] = gp.endHex;
                angle[0] = gp.angle;
                syncSlidersFromActiveHex.run();
                refreshUi.run();
            });
        }

        tabSolid.setOnClickListener(clicked -> {
            if (gradientMode[0]) Haptics.tap(clicked);
            gradientMode[0] = false;
            syncSlidersFromActiveHex.run();
            refreshUi.run();
        });
        tabGrad.setOnClickListener(clicked -> {
            if (!gradientMode[0]) Haptics.tap(clicked);
            gradientMode[0] = true;
            syncSlidersFromActiveHex.run();
            refreshUi.run();
        });
        cardStart.setOnClickListener(clicked -> {
            Haptics.tap(clicked);
            editingEnd[0] = false;
            syncSlidersFromActiveHex.run();
            refreshUi.run();
        });
        cardEnd.setOnClickListener(clicked -> {
            Haptics.tap(clicked);
            editingEnd[0] = true;
            syncSlidersFromActiveHex.run();
            refreshUi.run();
        });
        swapBtn.setOnClickListener(clicked -> {
            Haptics.tap(clicked);
            String tmp = startHex[0];
            startHex[0] = endHex[0];
            endHex[0] = tmp;
            syncSlidersFromActiveHex.run();
            refreshUi.run();
        });
        dirDiag.setOnClickListener(clicked -> { Haptics.tap(clicked); angle[0] = 135; refreshUi.run(); });
        dirHoriz.setOnClickListener(clicked -> { Haptics.tap(clicked); angle[0] = 90; refreshUi.run(); });
        dirVert.setOnClickListener(clicked -> { Haptics.tap(clicked); angle[0] = 180; refreshUi.run(); });

        SeekBar.OnSeekBarChangeListener sliderListener = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (updatingSliders[0] || !fromUser) return;
                int color = Color.HSVToColor(new float[]{
                        seekHue.getProgress(),
                        seekSat.getProgress() / 100f,
                        seekVal.getProgress() / 100f
                });
                String hex = String.format(Locale.US, "#%06X", (0xFFFFFF & color));
                if (gradientMode[0]) {
                    if (editingEnd[0]) endHex[0] = hex;
                    else startHex[0] = hex;
                } else {
                    solidHex[0] = hex;
                }
                updatingSliders[0] = true;
                etHex.setText(hex);
                updatingSliders[0] = false;
                refreshUi.run();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        };
        seekHue.setOnSeekBarChangeListener(sliderListener);
        seekSat.setOnSeekBarChangeListener(sliderListener);
        seekVal.setOnSeekBarChangeListener(sliderListener);

        etHex.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                if (updatingSliders[0]) return;
                String raw = s.toString().trim();
                if (raw.matches("^#?[0-9A-Fa-f]{6}$")) {
                    String norm = ThemePaletteManager.normalizeHex(raw, solidHex[0]);
                    if (gradientMode[0]) {
                        if (editingEnd[0]) endHex[0] = norm;
                        else startHex[0] = norm;
                    } else {
                        solidHex[0] = norm;
                    }
                    refreshUi.run();
                }
            }
        });

        AlertDialog dialog = new AlertDialog.Builder(context).setView(v).create();
        cancelBtn.setOnClickListener(clicked -> dialog.dismiss());
        applyBtn.setOnClickListener(clicked -> {
            if (gradientMode[0]) {
                ThemePaletteManager.saveGradientColor(context, startHex[0], endHex[0], angle[0]);
            } else {
                ThemePaletteManager.saveSolidColor(context, solidHex[0]);
            }
            Haptics.confirm(clicked);
            dialog.dismiss();
            if (onApplied != null) onApplied.run();
        });

        syncSlidersFromActiveHex.run();
        refreshUi.run();
        ThemePaletteManager.styleDialog(dialog, context);
        dialog.show();
    }

    private static void styleModeTab(Context c, TextView tab, boolean selected, int activeTxt, int mutedTxt) {
        if (selected) {
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.RECTANGLE);
            d.setCornerRadius(ThemePaletteManager.dpToPx(c, 12));
            d.setColor(ContextCompat.getColor(c, R.color.bg_card_elevated));
            d.setStroke(ThemePaletteManager.dpToPx(c, 1), ContextCompat.getColor(c, R.color.border_card));
            tab.setBackground(d);
            tab.setTextColor(activeTxt);
        } else {
            tab.setBackground(null);
            tab.setTextColor(mutedTxt);
        }
    }

    private static void styleSwatchTile(Context c, View v, int color, boolean selected) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(ThemePaletteManager.dpToPx(c, 14));
        d.setColor(color);
        d.setStroke(ThemePaletteManager.dpToPx(c, selected ? 3 : 1), selected ? 0xFFFFFFFF : 0x44FFFFFF);
        v.setBackground(d);
    }

    private static void stylePresetCard(Context c, View v, int accentColor, boolean selected) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(ThemePaletteManager.dpToPx(c, 12));
        d.setColor(ContextCompat.getColor(c, selected ? R.color.bg_card_elevated : R.color.bg_card));
        d.setStroke(
                ThemePaletteManager.dpToPx(c, selected ? 2 : 1),
                selected ? accentColor : ContextCompat.getColor(c, R.color.border_card)
        );
        v.setBackground(d);
    }

    private static void setRoundSwatch(View v, int color, int cornerDp, Context c) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(ThemePaletteManager.dpToPx(c, cornerDp));
        d.setColor(color);
        d.setStroke(ThemePaletteManager.dpToPx(c, 1), 0x66FFFFFF);
        v.setBackground(d);
    }

    private static void styleStopCard(View v, int stopColor, boolean active, Context c) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(ThemePaletteManager.dpToPx(c, 12));
        int baseBg = ContextCompat.getColor(c, R.color.bg_card);
        if (active) {
            d.setColor(Color.argb(34, Color.red(stopColor), Color.green(stopColor), Color.blue(stopColor)));
        } else {
            d.setColor(baseBg);
        }
        d.setStroke(
                ThemePaletteManager.dpToPx(c, active ? 2 : 1),
                active ? stopColor : ContextCompat.getColor(c, R.color.border_card)
        );
        v.setBackground(d);
    }

    private static void styleDirectionButton(
            Context c, TextView btn, boolean selected,
            boolean grad, String solidHex, String startHex, String endHex, int angle, int mutedTxt
    ) {
        if (selected) {
            btn.setBackground(ThemePaletteManager.createDraftDrawable(c, grad, solidHex, startHex, endHex, angle, 10));
            btn.setTextColor(Color.WHITE);
        } else {
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.RECTANGLE);
            d.setCornerRadius(ThemePaletteManager.dpToPx(c, 10));
            d.setColor(ContextCompat.getColor(c, R.color.bg_card));
            d.setStroke(ThemePaletteManager.dpToPx(c, 1), ContextCompat.getColor(c, R.color.border_card));
            btn.setBackground(d);
            btn.setTextColor(mutedTxt);
        }
    }

    private static GradientDrawable makeThumbDrawable(Context c, int fillColor) {
        int size = ThemePaletteManager.dpToPx(c, 18);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setSize(size, size);
        d.setColor(fillColor);
        d.setStroke(ThemePaletteManager.dpToPx(c, 2), Color.WHITE);
        return d;
    }
}