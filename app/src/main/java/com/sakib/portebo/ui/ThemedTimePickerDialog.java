package com.sakib.portebo.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.button.MaterialButton;
import com.sakib.portebo.R;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.BengaliDateFormat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class ThemedTimePickerDialog {

    public interface OnTimePickedListener {
        void onTimePicked(int hour, int minute);
    }

    private ThemedTimePickerDialog() {
    }

    public static void show(Context context, String title, int initialHour, int initialMinute, OnTimePickedListener listener) {
        show(context, title, false, initialHour, initialMinute, listener);
    }

    public static void show(
            Context context,
            String title,
            boolean isEndTime,
            int initialHour,
            int initialMinute,
            OnTimePickedListener listener
    ) {
        if (context == null) return;
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_time_picker, null, false);

        TextView tvTitle = view.findViewById(R.id.tvTimePickerTitle);
        TextView tvPreview = view.findViewById(R.id.tvTimePickerPreview);
        WheelPickerView wheelHour = view.findViewById(R.id.wheelHour);
        WheelPickerView wheelMinute = view.findViewById(R.id.wheelMinute);
        WheelPickerView wheelPeriod = view.findViewById(R.id.wheelPeriod);
        MaterialButton btnCancel = view.findViewById(R.id.btnTimeCancel);
        MaterialButton btnOk = view.findViewById(R.id.btnTimeOk);

        tvTitle.setText(title);
        ThemePaletteManager.applyAccentText(tvPreview);
        btnCancel.setText(R.string.crash_simulate_dialog_cancel);
        btnOk.setText(R.string.btn_ok);
        ThemePaletteManager.applyNeutralOutline(btnCancel, 14);
        ThemePaletteManager.applyAccentBackground(btnOk, 14);

        List<String> hourLabels = new ArrayList<>(12);
        for (int h = 1; h <= 12; h++) {
            hourLabels.add(BengaliDateFormat.digits(context, String.valueOf(h)));
        }
        List<String> minuteLabels = new ArrayList<>(60);
        for (int m = 0; m < 60; m++) {
            minuteLabels.add(BengaliDateFormat.digits(context, String.format(Locale.US, "%02d", m)));
        }
        List<String> periodLabels = Arrays.asList(
                context.getString(R.string.time_period_am),
                context.getString(R.string.time_period_pm)
        );

        wheelHour.setItems(hourLabels, true);
        wheelMinute.setItems(minuteLabels, true);
        wheelPeriod.setItems(periodLabels, false);

        int clampedHour = Math.max(0, Math.min(23, initialHour));
        int clampedMinute = Math.max(0, Math.min(59, initialMinute));
        int initialHour12 = toDisplayHour12(clampedHour);
        boolean initialPm = clampedHour >= 12;

        wheelHour.setSelectedIndex(initialHour12 - 1, false);
        wheelMinute.setSelectedIndex(clampedMinute, false);
        wheelPeriod.setSelectedIndex(initialPm ? 1 : 0, false);

        Runnable updatePreview = () -> {
            int hour12 = wheelHour.getSelectedIndex() + 1;
            int minute = wheelMinute.getSelectedIndex();
            boolean pm = wheelPeriod.getSelectedIndex() == 1;
            int hour24 = to24Hour(hour12, pm);
            String formatted = BengaliDateFormat.formatTime(context, hour24, minute);
            tvPreview.setText(context.getString(
                    isEndTime ? R.string.time_picker_preview_ends_at : R.string.time_picker_preview_starts_at,
                    formatted
            ));
        };

        WheelPickerView.OnValueSelectedListener wheelListener = (index, label) -> updatePreview.run();
        wheelHour.setOnValueSelectedListener(wheelListener);
        wheelMinute.setOnValueSelectedListener(wheelListener);
        wheelPeriod.setOnValueSelectedListener(wheelListener);
        updatePreview.run();

        AlertDialog dialog = new AlertDialog.Builder(context).setView(view).create();
        AnimUtils.attachPress(btnCancel, btnOk);
        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnOk.setOnClickListener(v -> {
            wheelHour.commitPendingSnap();
            wheelMinute.commitPendingSnap();
            wheelPeriod.commitPendingSnap();
            int hour24 = to24Hour(wheelHour.getSelectedIndex() + 1, wheelPeriod.getSelectedIndex() == 1);
            int minute = wheelMinute.getSelectedIndex();
            if (listener != null) {
                listener.onTimePicked(hour24, minute);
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
}