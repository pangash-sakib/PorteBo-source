package com.sakib.portebo.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.sakib.portebo.R;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.Motion;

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
        View dialogRoot = v.findViewById(R.id.layoutColorPickerRoot);
        ScrollView scrollView = v.findViewById(R.id.scrollColorPicker);
        View scrollContent = v.findViewById(R.id.layoutColorPickerContent);
        View actionsDivider = v.findViewById(R.id.dividerColorPickerActions);
        View actionsRow = v.findViewById(R.id.layoutColorPickerActions);
        View modePillIndicator = v.findViewById(R.id.cpModePillIndicator);
        TextView tabSolid = v.findViewById(R.id.tabSingleColor);
        TextView tabGrad = v.findViewById(R.id.tabGradientColor);
        LinearLayout palettesPanel = v.findViewById(R.id.layoutPalettesPanel);
        RecyclerView rvPalettes = v.findViewById(R.id.layoutPaletteGrid);
        LinearLayout gradPanel = v.findViewById(R.id.layoutGradientOptions);
        LinearLayout gradPresetsContainer = v.findViewById(R.id.layoutGradientPresetRows);
        View btnChooseYourself = v.findViewById(R.id.btnChooseYourself);
        TextView tvChooseYourself = v.findViewById(R.id.tvChooseYourself);
        ImageView ivChooseChevron = v.findViewById(R.id.ivChooseYourselfChevron);
        LinearLayout customControls = v.findViewById(R.id.layoutCustomControls);
        View buildGradCard = v.findViewById(R.id.cpBuildGradientCard);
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

        title.setText(R.string.color_picker_title);
        subtitle.setText(R.string.color_picker_subtitle_palettes);
        tabSolid.setText(R.string.color_picker_tab_palettes);
        tabGrad.setText(R.string.color_picker_tab_gradient);
        tvChooseYourself.setText(R.string.color_picker_choose_yourself);
        buildGradTitle.setText(R.string.color_picker_build_gradient);
        Motion.configurePillIndicator(modePillIndicator, context, 12, true, 16f, 4f);
        mixerTitle.setText(R.string.color_picker_custom_mixer);
        hueLabel.setText(R.string.color_picker_hue);
        satLabel.setText(R.string.color_picker_sat);
        valLabel.setText(R.string.color_picker_bri);
        cancelBtn.setText(R.string.crash_simulate_dialog_cancel);
        applyBtn.setText(R.string.btn_apply);
        ThemePaletteManager.applyNeutralOutline(cancelBtn, 14);

        GradientDrawable rainbow = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000}
        );
        rainbow.setCornerRadius(ThemePaletteManager.dpToPx(context, 99));
        trackHue.setBackground(rainbow);

        final boolean isDark = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        final PaletteRoleResolver.Mode resolverMode = isDark
                ? PaletteRoleResolver.Mode.DARK
                : PaletteRoleResolver.Mode.LIGHT;
        final String defaultSolidHex = ThemePaletteManager.SOLID_PRESETS[0];
        final int[] defaultStripColors = {0xFFFFFFFF, 0xFFF1F5F9, 0xFFE50914, 0xFF1E293B, 0xFF090D16};
        final String savedPaletteId = ThemePaletteManager.getPaletteId(context);
        final Palette savedPalette = savedPaletteId != null ? Palette.byId(savedPaletteId) : null;

        final boolean initialIsGradient = savedPalette == null && ThemePaletteManager.isGradientMode(context);
        final boolean[] gradientMode = {initialIsGradient};
        final boolean[] gradientTouched = {false};
        final boolean[] paletteTabTouched = {false};
        final String[] solidHex = {ThemePaletteManager.getSolidHex(context)};
        final String[] startHex = {ThemePaletteManager.getGradientStartHex(context)};
        final String[] endHex = {ThemePaletteManager.getGradientEndHex(context)};
        final int[] angle = {ThemePaletteManager.getGradientAngle(context)};
        final boolean savedGradIsPreset = matchesAnyGradientPreset(startHex[0], endHex[0], angle[0]);
        final String[] selectedPaletteId = {savedPalette != null ? savedPalette.id : null};
        final boolean[] defaultCardSelected = {
                savedPalette == null && !gradientMode[0] && defaultSolidHex.equalsIgnoreCase(solidHex[0])
        };
        final boolean[] customSolidDirty = {
                savedPalette == null && !gradientMode[0] && !defaultCardSelected[0]
        };
        final boolean[] customExpanded = {
                gradientMode[0] ? !savedGradIsPreset : customSolidDirty[0]
        };
        final boolean[] editingEnd = {false};
        final boolean[] updatingSliders = {false};

        final List<Palette> paletteObjects = new ArrayList<>();
        final List<String> paletteIds = new ArrayList<>();
        paletteObjects.add(null);
        paletteIds.add(null);
        for (Palette p : Palette.ALL) {
            paletteObjects.add(p);
            paletteIds.add(p.id);
        }
        final int initialSelectedPaletteIdx;
        if (!gradientMode[0] && !customSolidDirty[0]) {
            if (defaultCardSelected[0]) {
                initialSelectedPaletteIdx = 0;
            } else if (selectedPaletteId[0] != null) {
                int found = paletteIds.indexOf(selectedPaletteId[0]);
                initialSelectedPaletteIdx = found >= 0 ? found : 0;
            } else {
                initialSelectedPaletteIdx = -1;
            }
        } else {
            initialSelectedPaletteIdx = -1;
        }

        final int paletteColGap = ThemePaletteManager.dpToPx(context, 8);
        final int paletteHalfRowGap = (ThemePaletteManager.dpToPx(context, 8) + 1) / 2;
        final int totalPaletteCols = (paletteObjects.size() + 1) / 2;
        final GridLayoutManager paletteLm = new GridLayoutManager(context, 2, RecyclerView.HORIZONTAL, false);
        rvPalettes.setLayoutManager(paletteLm);
        rvPalettes.setNestedScrollingEnabled(false);
        rvPalettes.setHorizontalFadingEdgeEnabled(true);
        rvPalettes.setFadingEdgeLength(ThemePaletteManager.dpToPx(context, 24));
        rvPalettes.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override
            public void getItemOffsets(
                    @NonNull Rect outRect, @NonNull View view,
                    @NonNull RecyclerView parent, @NonNull RecyclerView.State state
            ) {
                int pos = parent.getChildAdapterPosition(view);
                if (pos == RecyclerView.NO_POSITION) return;
                int row = pos % 2;
                int col = pos / 2;
                outRect.bottom = row == 0 ? paletteHalfRowGap : 0;
                outRect.top = row == 1 ? paletteHalfRowGap : 0;
                outRect.right = col < totalPaletteCols - 1 ? paletteColGap : 0;
            }
        });
        final int touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        rvPalettes.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
            float downX;
            float downY;
            boolean decided;

            @Override
            public boolean onInterceptTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
                int action = e.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    downX = e.getX();
                    downY = e.getY();
                    decided = false;
                    if (rv.getParent() != null) rv.getParent().requestDisallowInterceptTouchEvent(true);
                } else if (action == MotionEvent.ACTION_MOVE && !decided) {
                    float dx = Math.abs(e.getX() - downX);
                    float dy = Math.abs(e.getY() - downY);
                    if (dx > touchSlop || dy > touchSlop) {
                        decided = true;
                        if (rv.getParent() != null) rv.getParent().requestDisallowInterceptTouchEvent(dx >= dy);
                    }
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    if (rv.getParent() != null) rv.getParent().requestDisallowInterceptTouchEvent(false);
                }
                return false;
            }
        });

        final Runnable[] refreshUiHolder = new Runnable[1];
        final Runnable[] syncSlidersHolder = new Runnable[1];
        final PaletteCardAdapter paletteAdapter = new PaletteCardAdapter(
                context, paletteObjects, defaultStripColors,
                card -> {
                    gradientMode[0] = false;
                    customSolidDirty[0] = false;
                    paletteTabTouched[0] = true;
                    if (card == null) {
                        selectedPaletteId[0] = null;
                        defaultCardSelected[0] = true;
                        solidHex[0] = defaultSolidHex;
                    } else {
                        selectedPaletteId[0] = card.id;
                        defaultCardSelected[0] = false;
                        PaletteRoleResolver.ResolvedPalette rp = PaletteRoleResolver.resolve(card, resolverMode);
                        solidHex[0] = PaletteRoleResolver.toHex(rp.accent);
                    }
                    if (syncSlidersHolder[0] != null) syncSlidersHolder[0].run();
                    if (refreshUiHolder[0] != null) refreshUiHolder[0].run();
                });
        rvPalettes.setAdapter(paletteAdapter);
                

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

                AnimUtils.attachPress(tile);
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
                AnimUtils.attachPress(item);
                item.setOrientation(LinearLayout.VERTICAL);
                item.setGravity(Gravity.CENTER);
                int p = ThemePaletteManager.dpToPx(context, 5);
                item.setPadding(p, p, p, p);

                View bar = new View(context);
                bar.setBackground(ThemePaletteManager.createDraftDrawable(context, true, gp.startHex, gp.startHex, gp.endHex, gp.angle, 8));
                item.addView(bar, new LinearLayout.LayoutParams(-1, ThemePaletteManager.dpToPx(context, 24)));

                TextView lbl = new TextView(context);
                lbl.setText(gp.labelRes);
                lbl.setTextSize(10f);
                lbl.setTextColor(ThemeColors.get(context, R.color.text_primary));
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
            int primaryTxt = ThemeColors.get(context, R.color.text_primary);
            int secondaryTxt = ThemeColors.get(context, R.color.text_secondary);
            int cardBg = ThemeColors.get(context, R.color.bg_card);
            int cardElevated = ThemeColors.get(context, R.color.bg_card_elevated);
            int borderCol = ThemeColors.get(context, R.color.border_card);
            int dividerCol = ThemeColors.get(context, R.color.divider_subtle);
            actionsDivider.setBackgroundColor(dividerCol);

            Palette activeDraftPalette = (!gradientMode[0] && !customSolidDirty[0] && selectedPaletteId[0] != null)
                    ? Palette.byId(selectedPaletteId[0]) : null;
            if (activeDraftPalette != null) {
                PaletteRoleResolver.ResolvedPalette rp = PaletteRoleResolver.resolve(activeDraftPalette, resolverMode);
                int strokeCol = ColorUtils.calculateContrast(rp.accent, cardBg) < 3.0 ? rp.accentText : 0;
                GradientDrawable bannerBg = makeSolidRounded(context, rp.accent, 14, strokeCol, strokeCol != 0 ? 2 : 0);
                GradientDrawable applyBg = makeSolidRounded(context, rp.accent, 14, strokeCol, strokeCol != 0 ? 2 : 0);
                previewBanner.setBackground(bannerBg);
                applyBtn.setBackground(applyBg);
                previewLabel.setText(R.string.color_picker_palette_preview);
                previewHex.setText(activeDraftPalette.name);
                previewLabel.setTextColor(rp.accentOnFill);
                previewHex.setTextColor(ColorUtils.setAlphaComponent(rp.accentOnFill, 230));
                applyBtn.setTextColor(rp.accentOnFill);
            } else if (!gradientMode[0] && !customSolidDirty[0] && defaultCardSelected[0]) {
                int defCol = ThemePaletteManager.parseSafeColor(defaultSolidHex, 0xFFE50914);
                int onDef = resolveOnDraftColor(defCol);
                previewBanner.setBackground(makeSolidRounded(context, defCol, 14, 0, 0));
                applyBtn.setBackground(makeSolidRounded(context, defCol, 14, 0, 0));
                previewLabel.setText(R.string.color_picker_default_preview);
                previewHex.setText(defaultSolidHex.toUpperCase(Locale.US));
                previewLabel.setTextColor(onDef);
                previewHex.setTextColor(ColorUtils.setAlphaComponent(onDef, 230));
                applyBtn.setTextColor(onDef);
            } else {
                int draftRefColor = gradientMode[0]
                        ? ColorUtils.blendARGB(
                                ThemePaletteManager.parseSafeColor(startHex[0], 0xFF2563EB),
                                ThemePaletteManager.parseSafeColor(endHex[0], 0xFF06B6D4), 0.5f)
                        : activeColor;
                int onDraft = resolveOnDraftColor(draftRefColor);
                previewBanner.setBackground(ThemePaletteManager.createDraftDrawable(
                        context, gradientMode[0], solidHex[0], startHex[0], endHex[0], angle[0], 14));
                applyBtn.setBackground(ThemePaletteManager.createDraftDrawable(
                        context, gradientMode[0], solidHex[0], startHex[0], endHex[0], angle[0], 14));
                previewLabel.setText(gradientMode[0]
                        ? R.string.color_picker_gradient_preview
                        : R.string.color_picker_preview_label);
                previewHex.setText(gradientMode[0]
                        ? startHex[0].toUpperCase(Locale.US) + " -> " + endHex[0].toUpperCase(Locale.US)
                        : solidHex[0].toUpperCase(Locale.US));
                previewLabel.setTextColor(onDraft);
                previewHex.setTextColor(ColorUtils.setAlphaComponent(onDraft, 230));
                applyBtn.setTextColor(onDraft);
            }

            styleModeTab(tabSolid, !gradientMode[0], primaryTxt, secondaryTxt);
            styleModeTab(tabGrad, gradientMode[0], primaryTxt, secondaryTxt);
            palettesPanel.setVisibility(gradientMode[0] ? View.GONE : View.VISIBLE);
            gradPanel.setVisibility(gradientMode[0] ? View.VISIBLE : View.GONE);

            GradientDrawable chooseBg = makeSolidRounded(
                    context, customExpanded[0] ? cardElevated : cardBg, 12, borderCol, 1);
            btnChooseYourself.setBackground(chooseBg);
            tvChooseYourself.setTextColor(primaryTxt);
            ivChooseChevron.setColorFilter(secondaryTxt);
            customControls.setVisibility(customExpanded[0] ? View.VISIBLE : View.GONE);
            buildGradCard.setVisibility(gradientMode[0] ? View.VISIBLE : View.GONE);

            int selectedIdxForAdapter = -1;
            int selectedStroke = ThemePaletteManager.resolveAccentTextColor(context);
            if (!gradientMode[0] && !customSolidDirty[0]) {
                if (defaultCardSelected[0]) {
                    selectedIdxForAdapter = 0;
                    selectedStroke = ThemePaletteManager.parseSafeColor(defaultSolidHex, 0xFFE50914);
                } else if (selectedPaletteId[0] != null) {
                    selectedIdxForAdapter = paletteIds.indexOf(selectedPaletteId[0]);
                    if (selectedIdxForAdapter > 0) {
                        Palette sp = paletteObjects.get(selectedIdxForAdapter);
                        if (sp != null) {
                            PaletteRoleResolver.ResolvedPalette rp = PaletteRoleResolver.resolve(sp, resolverMode);
                            selectedStroke = ColorUtils.calculateContrast(rp.accent, cardBg) < 3.0
                                    ? rp.accentText : rp.accent;
                        }
                    }
                }
            }
            paletteAdapter.updateThemeAndSelection(
                    selectedIdxForAdapter, selectedStroke, cardBg, cardElevated, borderCol, primaryTxt);

            if (gradientMode[0]) {
                swatchHint.setText(editingEnd[0]
                        ? R.string.color_picker_tap_swatch_end
                        : R.string.color_picker_tap_swatch_start);
            } else {
                swatchHint.setText(R.string.color_picker_preset_colors);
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

        refreshUiHolder[0] = refreshUi;
        syncSlidersHolder[0] = syncSlidersFromActiveHex;

        for (int i = 0; i < solidSwatchTiles.size() && i < ThemePaletteManager.SOLID_PRESETS.length; i++) {
            final String hex = ThemePaletteManager.SOLID_PRESETS[i];
            solidSwatchTiles.get(i).setOnClickListener(clicked -> {
                if (gradientMode[0]) {
                    if (editingEnd[0]) endHex[0] = hex;
                    else startHex[0] = hex;
                    gradientTouched[0] = true;
                } else {
                    solidHex[0] = hex;
                    customSolidDirty[0] = true;
                    defaultCardSelected[0] = false;
                    selectedPaletteId[0] = null;
                    paletteTabTouched[0] = true;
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
                gradientTouched[0] = true;
                syncSlidersFromActiveHex.run();
                refreshUi.run();
            });
        }

        final Runnable updateModeIndicatorAnimated = () ->
                moveModeIndicator(modePillIndicator, gradientMode[0] ? tabGrad : tabSolid,
                        AnimUtils.areAnimationsEnabled(context));

        tabSolid.setOnClickListener(clicked -> {
            gradientMode[0] = false;
            syncSlidersFromActiveHex.run();
            refreshUi.run();
            updateModeIndicatorAnimated.run();
        });
        tabGrad.setOnClickListener(clicked -> {
            gradientMode[0] = true;
            syncSlidersFromActiveHex.run();
            refreshUi.run();
            updateModeIndicatorAnimated.run();
        });
        btnChooseYourself.setOnClickListener(clicked -> {
            customExpanded[0] = !customExpanded[0];
            float targetRot = customExpanded[0] ? 180f : 0f;
            if (AnimUtils.areAnimationsEnabled(context)) {
                ivChooseChevron.animate().rotation(targetRot).setDuration(180L).start();
            } else {
                ivChooseChevron.setRotation(targetRot);
            }
            refreshUi.run();
            if (customExpanded[0]) {
                scrollView.post(() -> scrollView.smoothScrollTo(0, btnChooseYourself.getTop()));
            }
        });
        cardStart.setOnClickListener(clicked -> {
            editingEnd[0] = false;
            syncSlidersFromActiveHex.run();
            refreshUi.run();
        });
        cardEnd.setOnClickListener(clicked -> {
            editingEnd[0] = true;
            syncSlidersFromActiveHex.run();
            refreshUi.run();
        });
        swapBtn.setOnClickListener(clicked -> {
            String tmp = startHex[0];
            startHex[0] = endHex[0];
            endHex[0] = tmp;
            gradientTouched[0] = true;
            syncSlidersFromActiveHex.run();
            refreshUi.run();
        });
        dirDiag.setOnClickListener(clicked -> { angle[0] = 135; gradientTouched[0] = true; refreshUi.run(); });
        dirHoriz.setOnClickListener(clicked -> { angle[0] = 90; gradientTouched[0] = true; refreshUi.run(); });
        dirVert.setOnClickListener(clicked -> { angle[0] = 180; gradientTouched[0] = true; refreshUi.run(); });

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
                    gradientTouched[0] = true;
                } else {
                    solidHex[0] = hex;
                    customSolidDirty[0] = true;
                    defaultCardSelected[0] = false;
                    selectedPaletteId[0] = null;
                    paletteTabTouched[0] = true;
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
                        gradientTouched[0] = true;
                    } else {
                        solidHex[0] = norm;
                        customSolidDirty[0] = true;
                        defaultCardSelected[0] = false;
                        selectedPaletteId[0] = null;
                        paletteTabTouched[0] = true;
                    }
                    refreshUi.run();
                }
            }
        });

        AlertDialog dialog = new AlertDialog.Builder(context).setView(v).create();
        AnimUtils.attachPress(tabSolid, tabGrad, btnChooseYourself, cardStart, cardEnd, swapBtn, dirDiag, dirHoriz, dirVert, cancelBtn, applyBtn);
        cancelBtn.setOnClickListener(clicked -> dialog.dismiss());
        applyBtn.setOnClickListener(clicked -> {
            if (gradientMode[0]) {
                if (gradientTouched[0] || initialIsGradient) {
                    ThemePaletteManager.saveGradientColor(context, startHex[0], endHex[0], angle[0]);
                    dialog.dismiss();
                    if (onApplied != null) onApplied.run();
                } else {
                    dialog.dismiss();
                }
            } else {
                if (initialIsGradient && !paletteTabTouched[0]) {
                    dialog.dismiss();
                } else if (!customSolidDirty[0] && selectedPaletteId[0] != null) {
                    ThemePaletteManager.savePaletteId(context, selectedPaletteId[0]);
                    dialog.dismiss();
                    if (onApplied != null) onApplied.run();
                } else if (!customSolidDirty[0] && defaultCardSelected[0]) {
                    ThemePaletteManager.saveSolidColor(context, defaultSolidHex);
                    dialog.dismiss();
                    if (onApplied != null) onApplied.run();
                } else {
                    ThemePaletteManager.saveSolidColor(context, solidHex[0]);
                    dialog.dismiss();
                    if (onApplied != null) onApplied.run();
                }
            }
        });

        ivChooseChevron.setRotation(customExpanded[0] ? 180f : 0f);
        syncSlidersFromActiveHex.run();
        refreshUi.run();
        ThemePaletteManager.styleDialog(dialog, context);
        dialog.show();

        Window window = dialog.getWindow();
        View decor = window != null ? window.getDecorView() : null;
        final int[] cachedSize = {-1, -1, -1}; // [dialogWidth, visibleHeight, refTotalHeight]
        final boolean[] initialScrollDone = {false};

        Runnable applyPaletteCardMetrics = () -> {
            int innerW = scrollContent.getWidth() - scrollContent.getPaddingLeft() - scrollContent.getPaddingRight();
            if (innerW <= 0) return;
            int cardW = Math.max(
                    ThemePaletteManager.dpToPx(context, 92),
                    Math.round((innerW - 2f * paletteColGap) / 2.33f));
            int cardH = measureMaxPaletteCardHeight(context, paletteObjects, cardW);
            paletteAdapter.setCardSize(cardW, cardH);
            int rvH = (cardH + paletteHalfRowGap) * 2;
            ViewGroup.LayoutParams rvLp = rvPalettes.getLayoutParams();
            if (rvLp.height != rvH) {
                rvLp.height = rvH;
                rvPalettes.setLayoutParams(rvLp);
            }
            if (!initialScrollDone[0] && initialSelectedPaletteIdx >= 0) {
                initialScrollDone[0] = true;
                int offsetPx = initialSelectedPaletteIdx <= 1 ? 0 : ThemePaletteManager.dpToPx(context, 16);
                rvPalettes.post(() -> paletteLm.scrollToPositionWithOffset(initialSelectedPaletteIdx, offsetPx));
            }
        };

        Runnable applyFixedDialogHeight = () -> {
            if (decor == null || dialogRoot.getWidth() <= 0) return;
            int dialogW = dialogRoot.getWidth();
            Rect visible = new Rect();
            decor.getWindowVisibleDisplayFrame(visible);
            int visibleH = visible.height();
            if (visibleH <= 0) return;
            if (dialogW != cachedSize[0] || cachedSize[2] <= 0) {
                int savedPalVis = palettesPanel.getVisibility();
                int savedGradVis = gradPanel.getVisibility();
                int savedCustomVis = customControls.getVisibility();
                int savedBuildVis = buildGradCard.getVisibility();
                palettesPanel.setVisibility(View.GONE);
                gradPanel.setVisibility(View.VISIBLE);
                customControls.setVisibility(View.GONE);
                buildGradCard.setVisibility(View.GONE);
                int wSpec = View.MeasureSpec.makeMeasureSpec(dialogW, View.MeasureSpec.EXACTLY);
                int hSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
                scrollContent.measure(wSpec, hSpec);
                actionsDivider.measure(wSpec, hSpec);
                actionsRow.measure(wSpec, hSpec);
                cachedSize[2] = scrollContent.getMeasuredHeight()
                        + actionsDivider.getMeasuredHeight()
                        + actionsRow.getMeasuredHeight();
                palettesPanel.setVisibility(savedPalVis);
                gradPanel.setVisibility(savedGradVis);
                customControls.setVisibility(savedCustomVis);
                buildGradCard.setVisibility(savedBuildVis);
                cachedSize[0] = dialogW;
            }
            int maxWinH = Math.max(
                    ThemePaletteManager.dpToPx(context, 220),
                    visibleH - ThemePaletteManager.dpToPx(context, 32));
            int targetH = Math.min(cachedSize[2], maxWinH);
            ViewGroup.LayoutParams rootLp = dialogRoot.getLayoutParams();
            if (rootLp != null && (rootLp.height != targetH || visibleH != cachedSize[1])) {
                cachedSize[1] = visibleH;
                if (rootLp.height != targetH) {
                    rootLp.height = targetH;
                    dialogRoot.setLayoutParams(rootLp);
                }
            }
        };

        View.OnLayoutChangeListener layoutListener = (lv, l, t, r, b, ol, ot, or, ob) -> {
            if ((b - t) != (ob - ot) || (r - l) != (or - ol)) {
                scrollView.post(() -> {
                    applyPaletteCardMetrics.run();
                    moveModeIndicator(modePillIndicator, gradientMode[0] ? tabGrad : tabSolid, false);
                    applyFixedDialogHeight.run();
                });
            }
        };
        if (decor != null) {
            decor.addOnLayoutChangeListener(layoutListener);
            decor.post(() -> {
                refreshUi.run();
                applyPaletteCardMetrics.run();
                moveModeIndicator(modePillIndicator, gradientMode[0] ? tabGrad : tabSolid, false);
                applyFixedDialogHeight.run();
            });
        }
        dialog.setOnDismissListener(d -> {
            Motion.cancelPillSweep(modePillIndicator);
            if (decor != null) decor.removeOnLayoutChangeListener(layoutListener);
        });
    }

    private static void styleModeTab(TextView tab, boolean selected, int activeTxt, int mutedTxt) {
        tab.setBackground(null);
        tab.setTextColor(selected ? activeTxt : mutedTxt);
    }

    private static void moveModeIndicator(View indicator, View targetTab, boolean animate) {
        if (indicator == null || targetTab == null || targetTab.getWidth() <= 0) return;
        float left = targetTab.getLeft();
        float right = targetTab.getRight();
        Motion.animatePillSweep(indicator, left, right, animate);
    }

    private static boolean matchesAnyGradientPreset(String startHex, String endHex, int angle) {
        for (ThemePaletteManager.GradientPreset gp : ThemePaletteManager.GRADIENT_PRESETS) {
            if (gp.startHex.equalsIgnoreCase(startHex)
                    && gp.endHex.equalsIgnoreCase(endHex)
                    && gp.angle == angle) {
                return true;
            }
        }
        return false;
    }

    private static GradientDrawable makeSolidRounded(
            Context c, int fillColor, int cornerDp, int strokeColor, int strokeDp
    ) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(ThemePaletteManager.dpToPx(c, cornerDp));
        d.setColor(fillColor);
        if (strokeDp > 0 && strokeColor != 0) {
            d.setStroke(ThemePaletteManager.dpToPx(c, strokeDp), strokeColor);
        }
        return d;
    }

    private static void stylePaletteCard(
            Context c, View card, ImageView check, TextView name,
            boolean selected, int accentStroke, int cardBg, int cardElevated, int borderCol, int primaryTxt
    ) {
        card.setBackground(makeSolidRounded(
                c, selected ? cardElevated : cardBg, 12,
                selected ? accentStroke : borderCol, selected ? 2 : 1));
        name.setTextColor(primaryTxt);
        check.setVisibility(selected ? View.VISIBLE : View.GONE);
        if (selected) check.setColorFilter(accentStroke);
    }

    private static int resolveOnDraftColor(int bgColor) {
        return ColorUtils.calculateLuminance(bgColor) > 0.42 ? 0xFF0F172A : Color.WHITE;
    }

    private static int measureMaxPaletteCardHeight(Context c, List<Palette> items, int cardWidth) {
        View sample = LayoutInflater.from(c).inflate(R.layout.item_palette_card, null, false);
        TextView tvName = sample.findViewById(R.id.tvPaletteName);
        ImageView ivCheck = sample.findViewById(R.id.ivPaletteCheck);
        ivCheck.setVisibility(View.VISIBLE);
        int wSpec = View.MeasureSpec.makeMeasureSpec(cardWidth, View.MeasureSpec.EXACTLY);
        int hSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        int maxH = ThemePaletteManager.dpToPx(c, 60);
        for (Palette p : items) {
            if (p == null) {
                tvName.setText(R.string.color_picker_palette_default);
            } else {
                tvName.setText(p.name);
            }
            sample.measure(wSpec, hSpec);
            int h = sample.getMeasuredHeight();
            if (h > maxH) maxH = h;
        }
        return maxH;
    }

    private interface PaletteClickListener {
        void onPaletteClick(Palette palette);
    }

    private static final class PaletteCardAdapter extends RecyclerView.Adapter<PaletteCardAdapter.Holder> {
        private final Context context;
        private final List<Palette> items;
        private final int[] defaultStrip;
        private final PaletteClickListener listener;
        private int cardWidth;
        private int cardHeight;
        private int selectedIndex = -1;
        private int selectedStroke;
        private int cardBg;
        private int cardElevated;
        private int borderCol;
        private int primaryTxt;
        private boolean hasTheme;

        PaletteCardAdapter(
                Context context, List<Palette> items,
                int[] defaultStrip, PaletteClickListener listener
        ) {
            this.context = context;
            this.items = items;
            this.defaultStrip = defaultStrip;
            this.listener = listener;
            this.cardWidth = ThemePaletteManager.dpToPx(context, 118);
            this.cardHeight = ThemePaletteManager.dpToPx(context, 68);
        }

        void setCardSize(int width, int height) {
            if (this.cardWidth == width && this.cardHeight == height) return;
            this.cardWidth = width;
            this.cardHeight = height;
            notifyDataSetChanged();
        }

        void updateThemeAndSelection(
                int selectedIndex, int selectedStroke,
                int cardBg, int cardElevated, int borderCol, int primaryTxt
        ) {
            if (hasTheme
                    && this.selectedIndex == selectedIndex
                    && this.selectedStroke == selectedStroke
                    && this.cardBg == cardBg
                    && this.cardElevated == cardElevated
                    && this.borderCol == borderCol
                    && this.primaryTxt == primaryTxt) {
                return;
            }
            this.hasTheme = true;
            this.selectedIndex = selectedIndex;
            this.selectedStroke = selectedStroke;
            this.cardBg = cardBg;
            this.cardElevated = cardElevated;
            this.borderCol = borderCol;
            this.primaryTxt = primaryTxt;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View card = LayoutInflater.from(context).inflate(R.layout.item_palette_card, parent, false);
            card.setLayoutParams(new RecyclerView.LayoutParams(cardWidth, cardHeight));
            AnimUtils.attachPress(card);
            return new Holder(card, context);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            ViewGroup.LayoutParams lp = holder.itemView.getLayoutParams();
            if (lp.width != cardWidth || lp.height != cardHeight) {
                lp.width = cardWidth;
                lp.height = cardHeight;
                holder.itemView.setLayoutParams(lp);
            }
            Palette p = items.get(position);
            if (p == null) {
                holder.name.setText(R.string.color_picker_palette_default);
                holder.strip.setColors(defaultStrip);
            } else {
                holder.name.setText(p.name);
                holder.strip.setColors(p.getStops());
            }
            boolean selected = position == selectedIndex;
            stylePaletteCard(context, holder.itemView, holder.check, holder.name,
                    selected, selectedStroke, cardBg, cardElevated, borderCol, primaryTxt);
            holder.strip.setBorderColor(borderCol);
            holder.itemView.setOnClickListener(v -> listener.onPaletteClick(p));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static final class Holder extends RecyclerView.ViewHolder {
            final TextView name;
            final ImageView check;
            final PaletteStripView strip;

            Holder(@NonNull View itemView, Context context) {
                super(itemView);
                name = itemView.findViewById(R.id.tvPaletteName);
                check = itemView.findViewById(R.id.ivPaletteCheck);
                FrameLayout stripContainer = itemView.findViewById(R.id.paletteStripContainer);
                strip = new PaletteStripView(context);
                stripContainer.addView(strip, new FrameLayout.LayoutParams(-1, -1));
            }
        }
    }

    private static final class PaletteStripView extends View {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clipPath = new Path();
        private final RectF bounds = new RectF();
        private int[] colors = new int[0];
        private final float radiusPx;

        PaletteStripView(Context context) {
            super(context);
            radiusPx = ThemePaletteManager.dpToPx(context, 6);
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(context.getResources().getDisplayMetrics().density * 0.75f);
            borderPaint.setColor(0x44888888);
        }

        void setColors(int[] stops) {
            this.colors = stops != null ? stops : new int[0];
            invalidate();
        }

        void setBorderColor(int color) {
            if (borderPaint.getColor() != color) {
                borderPaint.setColor(color);
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0 || colors.length == 0) return;
            float inset = borderPaint.getStrokeWidth() * 0.5f;
            bounds.set(inset, inset, w - inset, h - inset);
            clipPath.reset();
            clipPath.addRoundRect(bounds, radiusPx, radiusPx, Path.Direction.CW);
            int save = canvas.save();
            canvas.clipPath(clipPath);
            float segW = (float) w / colors.length;
            for (int i = 0; i < colors.length; i++) {
                fillPaint.setColor(colors[i]);
                float left = i * segW;
                float right = (i == colors.length - 1) ? w : (i + 1) * segW + 0.5f;
                canvas.drawRect(left, 0f, right, h, fillPaint);
            }
            canvas.restoreToCount(save);
            canvas.drawRoundRect(bounds, radiusPx, radiusPx, borderPaint);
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
        d.setColor(ThemeColors.get(c, selected ? R.color.bg_card_elevated : R.color.bg_card));
        d.setStroke(
                ThemePaletteManager.dpToPx(c, selected ? 2 : 1),
                selected ? accentColor : ThemeColors.get(c, R.color.border_card)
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
        int baseBg = ThemeColors.get(c, R.color.bg_card);
        if (active) {
            d.setColor(Color.argb(34, Color.red(stopColor), Color.green(stopColor), Color.blue(stopColor)));
        } else {
            d.setColor(baseBg);
        }
        d.setStroke(
                ThemePaletteManager.dpToPx(c, active ? 2 : 1),
                active ? stopColor : ThemeColors.get(c, R.color.border_card)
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
            d.setColor(ThemeColors.get(c, R.color.bg_card));
            d.setStroke(ThemePaletteManager.dpToPx(c, 1), ThemeColors.get(c, R.color.border_card));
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