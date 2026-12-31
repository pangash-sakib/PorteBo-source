package com.sakib.portebo.ui;

import android.content.Context;

import androidx.annotation.ColorInt;
import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.sakib.portebo.R;

/**
 * Fix 52 stage 2 part A: Single color lookup helper for palette-managed tokens.
 * Returns the active palette role (or Eye Comfort PAPER_* in dark Eye Comfort),
 * falling back to ContextCompat.getColor when no palette is set.
 * Tier colors and bg_pure_black are never remapped.
 */
public final class ThemeColors {

    private ThemeColors() {}

    @ColorInt
    public static int get(@NonNull Context context, @ColorRes int colorRes) {
        if (ThemePaletteManager.isDarkEyeComfortActive(context)) {
            if (colorRes == R.color.bg_app) return ThemePaletteManager.PAPER_BG_APP;
            if (colorRes == R.color.bg_card) return ThemePaletteManager.PAPER_BG_CARD;
            if (colorRes == R.color.bg_card_subtle) return ThemePaletteManager.PAPER_BG_SUBTLE;
            if (colorRes == R.color.bg_card_elevated) return ThemePaletteManager.PAPER_PILL_INDICATOR;
            if (colorRes == R.color.border_card) return ThemePaletteManager.PAPER_BORDER_CARD;
            if (colorRes == R.color.divider_subtle) return ThemePaletteManager.PAPER_PILL_INDICATOR;
            if (colorRes == R.color.bg_input) return ThemePaletteManager.PAPER_BG_INPUT;
            if (colorRes == R.color.bg_floating_nav) return ThemePaletteManager.PAPER_BG_CARD;
            if (colorRes == R.color.pill_indicator_bg) return ThemePaletteManager.PAPER_PILL_INDICATOR;
            if (colorRes == R.color.pill_toggle_bg) return ThemePaletteManager.PAPER_PILL_TOGGLE;
            if (colorRes == R.color.text_primary) return ThemePaletteManager.PAPER_TEXT_PRIMARY;
            if (colorRes == R.color.text_secondary) return ThemePaletteManager.PAPER_TEXT_SECONDARY;
            if (colorRes == R.color.text_muted) return ThemePaletteManager.PAPER_TEXT_MUTED;
            return ContextCompat.getColor(context, colorRes);
        }

        PaletteRoleResolver.ResolvedPalette active = ThemePaletteManager.resolveActivePalette(context);
        if (active == null) {
            return ContextCompat.getColor(context, colorRes);
        }

        if (colorRes == R.color.bg_app) return active.bgApp;
        if (colorRes == R.color.bg_card) return active.bgCard;
        if (colorRes == R.color.bg_card_subtle) return active.bgCardSubtle;
        if (colorRes == R.color.bg_card_elevated) return active.bgCardElevated;
        if (colorRes == R.color.border_card) return active.border;
        if (colorRes == R.color.divider_subtle) return active.divider;
        if (colorRes == R.color.bg_input) return active.bgInput;
        if (colorRes == R.color.bg_floating_nav) return active.bgNav;
        if (colorRes == R.color.pill_indicator_bg) return active.pillIndicator;
        if (colorRes == R.color.pill_toggle_bg) return active.pillToggle;
        if (colorRes == R.color.text_primary) return active.textPrimary;
        if (colorRes == R.color.text_secondary) return active.textSecondary;
        if (colorRes == R.color.text_muted) return active.textMuted;
        return ContextCompat.getColor(context, colorRes);
    }
}