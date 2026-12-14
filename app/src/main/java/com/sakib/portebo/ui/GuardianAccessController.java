package com.sakib.portebo.ui;

import android.app.Activity;
import android.content.DialogInterface;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.sakib.portebo.R;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.security.ParentControlManager;
import com.sakib.portebo.util.BengaliDateFormat;

public final class GuardianAccessController {
    private final Activity activity;
    private final Runnable onAccessChanged;

    public GuardianAccessController(Activity activity, Runnable onAccessChanged) {
        this.activity = activity;
        this.onAccessChanged = onAccessChanged;
    }

    public void openHiddenEntry() {
        if (activity.isFinishing()) return;
        if (!ParentControlManager.hasPin(activity)) showPinSetup();
        else showPinEntry();
    }

    private void showPinSetup() {
        String setupMsg = activity.getString(R.string.guardian_pin_setup_message);
        PinDialog views = pinDialog(
                setupMsg,
                activity.getString(R.string.guardian_pin_digit_hint),
                activity.getString(R.string.guardian_pin_reenter_hint),
                true
        );
        AlertDialog dialog = new MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_PorteBo_Dialog)
                .setTitle(activity.getString(R.string.guardian_set_pin_title))
                .setView(views.root, 0, 0, 0, 0)
                .setNegativeButton(activity.getString(R.string.crash_simulate_dialog_cancel), null)
                .setPositiveButton(activity.getString(R.string.guardian_btn_set_pin), null)
                .create();

        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String first = text(views.pin);
            if (!first.matches("[0-9]{6,12}")) {
                views.pinLayout.setError(activity.getString(R.string.guardian_pin_invalid_error));
                views.pin.requestFocus();
                return;
            }
            if (!first.equals(text(views.confirm))) {
                views.confirmLayout.setError(activity.getString(R.string.guardian_pin_mismatch_error));
                views.confirm.requestFocus();
                return;
            }
            if (!ParentControlManager.setPin(activity, first)) {
                views.pinLayout.setError(activity.getString(R.string.guardian_pin_save_error));
                return;
            }
            ParentControlManager.unlock();
            if (!ParentControlManager.setEnabled(activity, true)) {
                views.pinLayout.setError(activity.getString(R.string.guardian_session_expired_retry));
                return;
            }
            dialog.dismiss();
            Toast.makeText(
                    activity,
                    activity.getString(R.string.guardian_enabled_toast),
                    Toast.LENGTH_LONG
            ).show();
            changed();
            showGuardianMenu();
        }));
        showGuardianDialog(dialog);
    }

    private void showPinEntry() {
        PinDialog views = pinDialog(
                null,
                activity.getString(R.string.guardian_pin_label),
                null,
                false
        );
        AlertDialog dialog = new MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_PorteBo_Dialog)
                .setTitle(activity.getString(R.string.guardian_enter_pin_title))
                .setView(views.root, 0, 0, 0, 0)
                .setNegativeButton(activity.getString(R.string.crash_simulate_dialog_cancel), null)
                .setPositiveButton(activity.getString(R.string.guardian_btn_unlock), null)
                .create();

        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            long wait = ParentControlManager.lockoutRemainingMs(activity);
            if (wait > 0L) {
                long secs = (wait + 999L) / 1000L;
                views.pinLayout.setError(activity.getString(
                        R.string.guardian_lockout_wait_error,
                        BengaliDateFormat.digits(activity, String.valueOf(secs))
                ));
                return;
            }
            if (!ParentControlManager.verifyPin(activity, text(views.pin))) {
                wait = ParentControlManager.lockoutRemainingMs(activity);
                views.pin.setText("");
                views.pinLayout.setError(wait > 0L
                        ? activity.getString(R.string.guardian_lockout_started_error)
                        : activity.getString(R.string.guardian_incorrect_pin_error));
                views.pin.requestFocus();
                AnimUtils.shakeHorizontal(views.pinLayout);
                return;
            }
            ParentControlManager.unlock();
            dialog.dismiss();
            Toast.makeText(
                    activity,
                    activity.getString(R.string.guardian_unlocked_toast),
                    Toast.LENGTH_SHORT
            ).show();
            changed();
            showGuardianMenu();
        }));
        showGuardianDialog(dialog);
    }

    private void showGuardianMenu() {
        boolean enabled = ParentControlManager.isEnabled(activity);
        View content = LayoutInflater.from(activity).inflate(R.layout.dialog_guardian_menu, null, false);
        TextView message = content.findViewById(R.id.tvGuardianMenuMessage);
        MaterialButton changePin = content.findViewById(R.id.btnGuardianChangePin);
        MaterialButton toggle = content.findViewById(R.id.btnGuardianToggle);
        MaterialButton lockNow = content.findViewById(R.id.btnGuardianLockNow);

        ThemePaletteManager.applyNeutralOutline(changePin, 14);
        ThemePaletteManager.applyAccentBackground(toggle, 14);
        ThemePaletteManager.applyAccentOutline(lockNow, 1, 14);

        changePin.setText(activity.getString(R.string.guardian_change_pin));
        lockNow.setText(activity.getString(R.string.guardian_lock_now));
        message.setText(enabled
                ? activity.getString(R.string.guardian_menu_unlocked_message)
                : activity.getString(R.string.guardian_menu_disabled_message));
        toggle.setText(enabled
                ? activity.getString(R.string.guardian_btn_turn_off)
                : activity.getString(R.string.guardian_btn_turn_on));
        lockNow.setVisibility(enabled ? View.VISIBLE : View.GONE);

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_PorteBo_Dialog)
                .setTitle(R.string.guardian_control_title)
                .setView(content, 0, 0, 0, 0)
                .setNegativeButton(activity.getString(R.string.debug_log_btn_close), null)
                .create();
        AnimUtils.attachPress(changePin, toggle, lockNow);

        changePin.setOnClickListener(v -> {
            if (!requireSessionOrClose(dialog)) return;
            dialog.dismiss();
            showChangePin();
        });
        toggle.setOnClickListener(v -> {
            if (!requireSessionOrClose(dialog)) return;
            if (enabled) {
                dialog.dismiss();
                confirmDisable();
            } else {
                if (!ParentControlManager.setEnabled(activity, true)) {
                    requireSessionOrClose(dialog);
                    return;
                }
                ParentControlManager.unlock();
                changed();
                dialog.dismiss();
                Toast.makeText(
                        activity,
                        activity.getString(R.string.guardian_enabled_toast),
                        Toast.LENGTH_SHORT
                ).show();
            }
        });
        lockNow.setOnClickListener(v -> {
            if (!requireSessionOrClose(dialog)) return;
            ParentControlManager.lock();
            changed();
            dialog.dismiss();
            Toast.makeText(
                    activity,
                    activity.getString(R.string.guardian_locked_toast),
                    Toast.LENGTH_SHORT
            ).show();
        });
        showGuardianDialog(dialog);
    }

    private void showGuardianDialog(AlertDialog dialog) {
        ThemePaletteManager.styleDialog(dialog, activity);
        dialog.show();
        AnimUtils.attachPress(
                dialog.getButton(AlertDialog.BUTTON_POSITIVE),
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
        );
    }

    private void confirmDisable() {
        AlertDialog guardianDialog = new MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_PorteBo_Dialog)
                .setTitle(activity.getString(R.string.guardian_disable_confirm_title))
                .setMessage(activity.getString(R.string.guardian_disable_confirm_message))
                .setNegativeButton(activity.getString(R.string.btn_no), null)
                .setPositiveButton(activity.getString(R.string.guardian_btn_turn_off_confirm), (dialog, which) -> {
                    if (!requireSessionOrClose(dialog)) return;
                    if (!ParentControlManager.setEnabled(activity, false)) {
                        requireSessionOrClose(dialog);
                        return;
                    }
                    changed();
                    Toast.makeText(
                            activity,
                            activity.getString(R.string.guardian_disabled_toast),
                            Toast.LENGTH_SHORT
                    ).show();
                })
                .create();
        showGuardianDialog(guardianDialog);
    }

    private void showChangePin() {
        PinDialog views = pinDialog(
                activity.getString(R.string.guardian_change_pin_message),
                activity.getString(R.string.guardian_new_pin_hint),
                activity.getString(R.string.guardian_pin_reenter_hint),
                true
        );
        AlertDialog dialog = new MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_PorteBo_Dialog)
                .setTitle(activity.getString(R.string.guardian_change_pin))
                .setView(views.root, 0, 0, 0, 0)
                .setNegativeButton(activity.getString(R.string.crash_simulate_dialog_cancel), null)
                .setPositiveButton(activity.getString(R.string.btn_save), null)
                .create();

        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String first = text(views.pin);
            if (!first.matches("[0-9]{6,12}")) {
                views.pinLayout.setError(activity.getString(R.string.guardian_pin_invalid_error));
                return;
            }
            if (!first.equals(text(views.confirm))) {
                views.confirmLayout.setError(activity.getString(R.string.guardian_pin_mismatch_error));
                return;
            }
            if (!ParentControlManager.isGuardianSessionUnlocked()) {
                requireSessionOrClose(dialog);
                return;
            }
            boolean wasEnabled = ParentControlManager.isEnabled(activity);
            if (!ParentControlManager.setPin(activity, first)) {
                views.pinLayout.setError(activity.getString(R.string.guardian_pin_save_error));
                return;
            }
            ParentControlManager.setEnabled(activity, wasEnabled);
            ParentControlManager.unlock();
            dialog.dismiss();
            changed();
            Toast.makeText(
                    activity,
                    activity.getString(R.string.guardian_pin_updated_toast),
                    Toast.LENGTH_SHORT
            ).show();
        }));
        showGuardianDialog(dialog);
    }   showGuardianMenu();
        }));
        showGuardianDialog(dialog);
    }

    private void showGuardianMenu() {
        boolean enabled = ParentControlManager.isEnabled(activity);
        View content = LayoutInflater.from(activity).inflate(R.layout.dialog_guardian_menu, null, false);
        TextView message = content.findViewById(R.id.tvGuardianMenuMessage);
        MaterialButton changePin = content.findViewById(R.id.btnGuardianChangePin);
        MaterialButton toggle = content.findViewById(R.id.btnGuardianToggle);
        MaterialButton lockNow = content.findViewById(R.id.btnGuardianLockNow);

        ThemePaletteManager.applyNeutralOutline(changePin, 14);
        ThemePaletteManager.applyAccentBackground(toggle, 14);
        ThemePaletteManager.applyAccentOutline(lockNow, 1, 14);

        changePin.setText(LanguageManager.text(activity, "Change PIN", "PIN বদলাও"));
        lockNow.setText(LanguageManager.text(activity, "Lock now", "এখনই লক করো"));
        message.setText(enabled
                ? LanguageManager.text(activity, "You can now edit app rules, routine, and permissions.", "এখন তুমি অ্যাপের নিয়ম ও রুটিন পরিবর্তন করতে পারবে।")
                : LanguageManager.text(activity, "Guardian Control is off. Enable it to lock rules and permissions.", "Guardian Control বন্ধ আছে। চালু করলে শিক্ষার্থী নিয়ম বদলাতে পারবে না।"));
        toggle.setText(enabled
                ? LanguageManager.text(activity, "Turn off Guardian Control", "Guardian Control বন্ধ করো")
                : LanguageManager.text(activity, "Turn on Guardian Control", "Guardian Control চালু করো"));
        lockNow.setVisibility(enabled ? View.VISIBLE : View.GONE);

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_PorteBo_Dialog)
                .setTitle("Guardian Control")
                .setView(content, 0, 0, 0, 0)
                .setNegativeButton(LanguageManager.text(activity, "Close", "বন্ধ"), null)
                .create();
        AnimUtils.attachPress(changePin, toggle, lockNow);

        changePin.setOnClickListener(v -> {
            if (!requireSessionOrClose(dialog)) return;
            dialog.dismiss();
            showChangePin();
        });
        toggle.setOnClickListener(v -> {
            if (!requireSessionOrClose(dialog)) return;
            if (enabled) {
                dialog.dismiss();
                confirmDisable();
            } else {
                if (!ParentControlManager.setEnabled(activity, true)) {
                    requireSessionOrClose(dialog);
                    return;
                }
                ParentControlManager.unlock();
                changed();
                dialog.dismiss();
                Toast.makeText(
                        activity,
                        LanguageManager.text(activity, "Guardian Control enabled.", "Guardian Control চালু হয়েছে।"),
                        Toast.LENGTH_SHORT
                ).show();
            }
        });
        lockNow.setOnClickListener(v -> {
            if (!requireSessionOrClose(dialog)) return;
            ParentControlManager.lock();
            changed();
            dialog.dismiss();
            Toast.makeText(
                    activity,
                    LanguageManager.text(activity, "Guardian session locked.", "Guardian session লক হয়েছে।"),
                    Toast.LENGTH_SHORT
            ).show();
        });
        showGuardianDialog(dialog);
    }

    private void showGuardianDialog(AlertDialog dialog) {
        ThemePaletteManager.styleDialog(dialog, activity);
        dialog.show();
        AnimUtils.attachPress(
                dialog.getButton(AlertDialog.BUTTON_POSITIVE),
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
        );
    }

    private void confirmDisable() {
        AlertDialog guardianDialog = new MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_PorteBo_Dialog)
                .setTitle(LanguageManager.text(activity, "Turn off Guardian Control?", "Guardian Control বন্ধ করবে?"))
                .setMessage(LanguageManager.text(
                        activity,
                        "Anyone will be able to change app rules and routines without the PIN.",
                        "বন্ধ করলে PIN ছাড়াই সব নিয়ম ও রুটিন বদলানো যাবে।"
                ))
                .setNegativeButton(LanguageManager.text(activity, "No", "না"), null)
                .setPositiveButton(LanguageManager.text(activity, "Turn off", "বন্ধ করো"), (dialog, which) -> {
                    if (!requireSessionOrClose(dialog)) return;
                    if (!ParentControlManager.setEnabled(activity, false)) {
                        requireSessionOrClose(dialog);
                        return;
                    }
                    changed();
                    Toast.makeText(
                            activity,
                            LanguageManager.text(activity, "Guardian Control turned off.", "Guardian Control বন্ধ হয়েছে।"),
                            Toast.LENGTH_SHORT
                    ).show();
                })
                .create();
        showGuardianDialog(guardianDialog);
    }

    private void showChangePin() {
        PinDialog views = pinDialog(
                LanguageManager.text(activity, "Enter your new PIN twice.", "নতুন PIN দুবার লিখো।"),
                LanguageManager.text(activity, "New 6–12 digit PIN", "নতুন ৬–১২ ডিজিটের PIN"),
                LanguageManager.text(activity, "Re-enter PIN", "PIN আবার লিখো"),
                true
        );
        AlertDialog dialog = new MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_PorteBo_Dialog)
                .setTitle(LanguageManager.text(activity, "Change PIN", "PIN বদলাও"))
                .setView(views.root, 0, 0, 0, 0)
                .setNegativeButton(LanguageManager.text(activity, "Cancel", "বাতিল"), null)
                .setPositiveButton(LanguageManager.text(activity, "Save", "সেভ"), null)
                .create();

        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String first = text(views.pin);
            if (!first.matches("[0-9]{6,12}")) {
                views.pinLayout.setError(LanguageManager.text(activity, "Enter a 6–12 digit PIN", "৬–১২ ডিজিটের PIN দাও"));
                return;
            }
            if (!first.equals(text(views.confirm))) {
                views.confirmLayout.setError(LanguageManager.text(activity, "PINs do not match", "দুটো PIN মেলেনি"));
                return;
            }
            if (!ParentControlManager.isGuardianSessionUnlocked()) {
                requireSessionOrClose(dialog);
                return;
            }
            boolean wasEnabled = ParentControlManager.isEnabled(activity);
            if (!ParentControlManager.setPin(activity, first)) {
                views.pinLayout.setError(LanguageManager.text(activity, "Could not save PIN. Try again.", "PIN সেভ হয়নি। আবার চেষ্টা করো।"));
                return;
            }
            ParentControlManager.setEnabled(activity, wasEnabled);
            ParentControlManager.unlock();
            dialog.dismiss();
            changed();
            Toast.makeText(
                    activity,
                    LanguageManager.text(activity, "Guardian PIN updated.", "Guardian PIN বদলানো হয়েছে।"),
                    Toast.LENGTH_SHORT
            ).show();
        }));
        showGuardianDialog(dialog);
    }

    private PinDialog pinDialog(String message, String pinHint, String confirmHint, boolean showConfirm) {
        View root = LayoutInflater.from(activity).inflate(R.layout.dialog_guardian_pin, null, false);
        TextView messageView = root.findViewById(R.id.tvGuardianPinMessage);
        TextInputLayout pinLayout = root.findViewById(R.id.tilGuardianPin);
        TextInputLayout confirmLayout = root.findViewById(R.id.tilGuardianPinConfirm);
        TextInputEditText pin = root.findViewById(R.id.etGuardianPin);
        TextInputEditText confirm = root.findViewById(R.id.etGuardianPinConfirm);
        if (message == null || message.isEmpty()) messageView.setVisibility(View.GONE);
        else messageView.setText(message);
        pinLayout.setHint(pinHint);
        if (showConfirm) {
            confirmLayout.setHint(confirmHint);
            confirmLayout.setVisibility(View.VISIBLE);
        }
        watchForErrorClear(pin, pinLayout);
        if (showConfirm) watchForErrorClear(confirm, confirmLayout);
        return new PinDialog(root, pinLayout, pin, confirmLayout, confirm);
    }

    private void watchForErrorClear(TextInputEditText input, TextInputLayout layout) {
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { layout.setError(null); }
            @Override public void afterTextChanged(Editable s) {}
        });
    }

    private String text(TextInputEditText input) {
        return input.getText() == null ? "" : input.getText().toString();
    }

    private boolean requireSessionOrClose(DialogInterface dialog) {
        if (ParentControlManager.isGuardianSessionUnlocked()) return true;
        Toast.makeText(
                activity,
                activity.getString(R.string.guardian_session_expired_reenter),
                Toast.LENGTH_SHORT
        ).show();
        dialog.dismiss();
        return false;
    }

    private void changed() {
        if (onAccessChanged != null) onAccessChanged.run();
    }

    private static final class PinDialog {
        final View root;
        final TextInputLayout pinLayout, confirmLayout;
        final TextInputEditText pin, confirm;

        PinDialog(View root, TextInputLayout pinLayout, TextInputEditText pin,
                  TextInputLayout confirmLayout, TextInputEditText confirm) {
            this.root = root;
            this.pinLayout = pinLayout;
            this.pin = pin;
            this.confirmLayout = confirmLayout;
            this.confirm = confirm;
        }
    }
}