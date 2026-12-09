package com.sakib.portebo.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.sakib.portebo.R;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.BengaliDateFormat;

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
        FrameLayout layoutAmPm = view.findViewById(R.id.layoutAmPmToggle);
        View amPmIndicator = view.findViewById(R.id.viewAmPmIndicator);
        TextView tvAm = view.findViewById(R.id.tvPeriodAm);
        TextView tvPm = view.findViewById(R.id.tvPeriodPm);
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
        styleNeutralPill(context, layoutAmPm, 14);
        amPmIndicator.setBackground(activeAccentDrawable(context, 10));
        tvAm.setBackground(null);
        tvPm.setBackground(null);

        final int[] current = {Math.max(0, Math.min(23, initialHour)), Math.max(0, Math.min(59, initialMinute))};
        final boolean[] isPm = {current[0] >= 12};
        final boolean[] manualMode = {false};
        final boolean[] amPmPositioned = {false};

        Runnable syncAmPmIndicator = () -> {
            int innerH = layoutAmPm.getHeight() - layoutAmPm.getPaddingTop() - layoutAmPm.getPaddingBottom();
            if (innerH <= 0) return;
            int halfH = innerH / 2;
            ViewGroup.LayoutParams lp = amPmIndicator.getLayoutParams();
            if (lp.height != halfH) {
                lp.height = halfH;
                amPmIndicator.setLayoutParams(lp);
            }
            float targetY = isPm[0] ? halfH : 0f;
            if (!amPmPositioned[0]) {
                amPmPositioned[0] = true;
                amPmIndicator.animate().cancel();
                amPmIndicator.setTranslationY(targetY);
            } else {
                AnimUtils.animateY(amPmIndicator, targetY, 150L);
            }
        };

        Runnable refreshTiles = () -> {
            AnimUtils.setTextSmooth(tvHourTile, BengaliDateFormat.digits(context, String.valueOf(toDisplayHour12(current[0]))));
            AnimUtils.setTextSmooth(tvMinuteTile, BengaliDateFormat.digits(context, String.format(Locale.US, "%02d", current[1])));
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
            if (isPm[0]) {
                tvAm.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
                tvPm.setTextColor(Color.WHITE);
            } else {
                tvAm.setTextColor(Color.WHITE);
                tvPm.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
            }
            if (layoutAmPm.getHeight() > 0) {
                syncAmPmIndicator.run();
            } else {
                layoutAmPm.post(syncAmPmIndicator);
            }
            btnToggleManual.setText(manualMode[0]
                    ? LanguageManager.text(context, "Clock", "ঘড়ি")
                    : LanguageManager.text(context, "Type", "লিখো"));
        };

        dial.setTime(current[0], current[1]);
        dial.setSelectingHour(true);
        refreshTiles.run();

        tvHourTile.setOnClickListener(v -> {
            dial.setSelectingHour(true);
            refreshTiles.run();
        });
        tvMinuteTile.setOnClickListener(v -> {
            dial.setSelectingHour(false);
            refreshTiles.run();
        });

        View.OnClickListener periodClick = v -> {
            boolean nextPm = (v == tvPm);
            if (isPm[0] == nextPm) return;
            if (manualMode[0]) {
                int h12 = clampInt(etHour.getText().toString(), 1, 12, toDisplayHour12(current[0]));
                current[0] = to24Hour(h12, nextPm);
                current[1] = clampInt(etMinute.getText().toString(), 0, 59, current[1]);
            } else {
                current[0] = to24Hour(toDisplayHour12(current[0]), nextPm);
            }
            isPm[0] = nextPm;
            dial.setPm(nextPm);
            refreshTiles.run();
        };
        tvAm.setOnClickListener(periodClick);
        tvPm.setOnClickListener(periodClick);

        dial.setOnTimeChangedListener((h, m, autoAdvance) -> {
            current[0] = h;
            current[1] = m;
            isPm[0] = h >= 12;
            if (autoAdvance) {
                dial.setSelectingHour(false);
            }
            refreshTiles.run();
        });

        btnToggleManual.setOnClickListener(v -> {
            manualMode[0] = !manualMode[0];
            if (manualMode[0]) {
                etHour.setText(String.format(Locale.US, "%d", toDisplayHour12(current[0])));
                etMinute.setText(String.format(Locale.US, "%02d", current[1]));
                dial.setVisibility(View.GONE);
                manualRow.setVisibility(View.VISIBLE);
            } else {
                int h12 = clampInt(etHour.getText().toString(), 1, 12, toDisplayHour12(current[0]));
                current[0] = to24Hour(h12, isPm[0]);
                current[1] = clampInt(etMinute.getText().toString(), 0, 59, current[1]);
                dial.setTime(current[0], current[1]);
                manualRow.setVisibility(View.GONE);
                dial.setVisibility(View.VISIBLE);
            }
            refreshTiles.run();
        });

        AlertDialog dialog = new AlertDialog.Builder(context).setView(view).create();
        AnimUtils.attachPress(btnToggleManual, tvHourTile, tvMinuteTile, tvAm, tvPm, btnCancel, btnOk);
        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnOk.setOnClickListener(v -> {
            if (manualMode[0]) {
                int h12 = clampInt(etHour.getText().toString(), 1, 12, toDisplayHour12(current[0]));
                current[0] = to24Hour(h12, isPm[0]);
                current[1] = clampInt(etMinute.getText().toString(), 0, 59, current[1]);
            }
            if (listener != null) {
                listener.onTimePicked(current[0], current[1]);
            }
            dialog.dismiss();
        });

        ThemePaletteManager.styleDialog(dialog, context);
        dialog.show();
    }

    private static int toDisplayHour12(int hour24) {
        int h = hour24 % 12;
        return h == 0 ? 12 : h;
    }

    private static int to24Hour(int hour12, boolean isPm) {
        int clamped = Math.max(1, Math.min(12, hour12));
        int base = clamped % 12;
        return isPm ? (12 + base) : base;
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
            String ascii = BengaliDateFormat.toAsciiDigits(raw.trim());
            int v = Integer.parseInt(ascii);
            return Math.max(min, Math.min(max, v));
        } catch (Exception ignored) {
            return fallback;
        }
    }
}