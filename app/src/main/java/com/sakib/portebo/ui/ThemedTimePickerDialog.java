package com.sakib.portebo.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.sakib.portebo.R;
import com.sakib.portebo.util.BengaliDateFormat;
import com.sakib.portebo.util.Haptics;

import java.util.Locale;

public final class ThemedTimePickerDialog {

    public interface OnTimePickedListener {
        void onTimePicked(int hour, int minute);
    }

    private ThemedTimePickerDialog() {
    }

    public static void show(Context context, String title, int initialHour, int initialMinute, OnTimePickedListener listener) {
        if (context == null) return;
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_time_picker, null, false);

        TextView tvTitle = view.findViewById(R.id.tvTimePickerTitle);
        TextView btnToggleManual = view.findViewById(R.id.btnToggleManualTime);
        TextView tvHourTile = view.findViewById(R.id.tvHourTile);
        TextView tvMinuteTile = view.findViewById(R.id.tvMinuteTile);
        ClockDialView dial = view.findViewById(R.id.clockDialView);
        LinearLayout manualRow = view.findViewById(R.id.layoutManualTime);
        EditText etHour = view.findViewById(R.id.etManualHour);
        EditText etMinute = view.findViewById(R.id.etManualMinute);
        MaterialButton btnCancel = view.findViewById(R.id.btnTimeCancel);
        MaterialButton btnOk = view.findViewById(R.id.btnTimeOk);

        tvTitle.setText(title);
        btnCancel.setText(LanguageManager.text(context, "Cancel", "বাতিল"));
        btnOk.setText(LanguageManager.text(context, "OK", "ঠিক আছে"));
        ThemePaletteManager.applyNeutralOutline(btnCancel, 14);
        btnOk.setBackground(activeAccentDrawable(context, 14));
        styleNeutralPill(context, btnToggleManual, 12);

        final int[] current = {Math.max(0, Math.min(23, initialHour)), Math.max(0, Math.min(59, initialMinute))};
        final boolean[] manualMode = {false};

        Runnable refreshTiles = () -> {
            tvHourTile.setText(BengaliDateFormat.digits(context, String.format(Locale.US, "%02d", current[0])));
            tvMinuteTile.setText(BengaliDateFormat.digits(context, String.format(Locale.US, "%02d", current[1])));
            boolean hourActive = dial.isSelectingHour();
            if (hourActive) {
                tvHourTile.setBackground(activeAccentDrawable(context, 14));
                tvHourTile.setTextColor(Color.WHITE);
                styleNeutralPill(context, tvMinuteTile, 14);
                tvMinuteTile.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
            } else {
                styleNeutralPill(context, tvHourTile, 14);
                tvHourTile.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
                tvMinuteTile.setBackground(activeAccentDrawable(context, 14));
                tvMinuteTile.setTextColor(Color.WHITE);
            }
            btnToggleManual.setText(manualMode[0]
                    ? LanguageManager.text(context, "Clock", "ঘড়ি")
                    : LanguageManager.text(context, "Type", "লিখো"));
        };

        dial.setTime(current[0], current[1]);
        dial.setSelectingHour(true);
        refreshTiles.run();

        tvHourTile.setOnClickListener(v -> {
            if (!dial.isSelectingHour()) Haptics.tap(v);
            dial.setSelectingHour(true);
            refreshTiles.run();
        });
        tvMinuteTile.setOnClickListener(v -> {
            if (dial.isSelectingHour()) Haptics.tap(v);
            dial.setSelectingHour(false);
            refreshTiles.run();
        });

        dial.setOnTimeChangedListener((h, m, autoAdvance) -> {
            current[0] = h;
            current[1] = m;
            if (autoAdvance) {
                dial.setSelectingHour(false);
            }
            refreshTiles.run();
        });

        btnToggleManual.setOnClickListener(v -> {
            Haptics.tap(v);
            manualMode[0] = !manualMode[0];
            if (manualMode[0]) {
                etHour.setText(String.format(Locale.US, "%02d", current[0]));
                etMinute.setText(String.format(Locale.US, "%02d", current[1]));
                dial.setVisibility(View.GONE);
                manualRow.setVisibility(View.VISIBLE);
            } else {
                current[0] = clampInt(etHour.getText().toString(), 0, 23, current[0]);
                current[1] = clampInt(etMinute.getText().toString(), 0, 59, current[1]);
                dial.setTime(current[0], current[1]);
                manualRow.setVisibility(View.GONE);
                dial.setVisibility(View.VISIBLE);
            }
            refreshTiles.run();
        });

        AlertDialog dialog = new AlertDialog.Builder(context).setView(view).create();
        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnOk.setOnClickListener(v -> {
            if (manualMode[0]) {
                current[0] = clampInt(etHour.getText().toString(), 0, 23, current[0]);
                current[1] = clampInt(etMinute.getText().toString(), 0, 59, current[1]);
            }
            Haptics.confirm(v);
            if (listener != null) {
                listener.onTimePicked(current[0], current[1]);
            }
            dialog.dismiss();
        });

        ThemePaletteManager.styleDialog(dialog, context);
        dialog.show();
    }

    private static GradientDrawable activeAccentDrawable(Context context, int radiusDp) {
        return ThemePaletteManager.createDraftDrawable(
                context,
                ThemePaletteManager.isGradientMode(context),
                ThemePaletteManager.getSolidHex(context),
                ThemePaletteManager.getGradientStartHex(context),
                ThemePaletteManager.getGradientEndHex(context),
                ThemePaletteManager.getGradientAngle(context),
                radiusDp
        );
    }

    private static void styleNeutralPill(Context context, View view, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(ThemePaletteManager.dpToPx(context, radiusDp));
        d.setColor(ContextCompat.getColor(context, R.color.bg_card_elevated));
        d.setStroke(ThemePaletteManager.dpToPx(context, 1), ContextCompat.getColor(context, R.color.border_card));
        view.setBackground(d);
    }

    private static int clampInt(String raw, int min, int max, int fallback) {
        try {
            String ascii = raw.trim()
                    .replace('০', '0').replace('১', '1').replace('২', '2')
                    .replace('৩', '3').replace('৪', '4').replace('৫', '5')
                    .replace('৬', '6').replace('৭', '7').replace('৮', '8')
                    .replace('৯', '9');
            int v = Integer.parseInt(ascii);
            return Math.max(min, Math.min(max, v));
        } catch (Exception ignored) {
            return fallback;
        }
    }
}