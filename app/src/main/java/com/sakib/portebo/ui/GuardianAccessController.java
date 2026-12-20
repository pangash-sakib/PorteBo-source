package com.sakib.portebo.ui;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.DialogInterface;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.sakib.portebo.R;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.AppToast;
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
                activity.getString(R.string.guardian_set_pin_title),
                setupMsg,
                activity.getString(R.string.guardian_pin_digit_hint),
                activity.getString(R.string.guardian_pin_reenter_hint),
                true
        );
        AlertDialog dialog = new MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_PorteBo_Dialog)
                .setView(views.root, 0, 0, 0, 0)
                .setNegativeButton(activity.getString(R.string.crash_simulate_dialog_cancel), null)
                .setPositiveButton(activity.getString(R.string.guardian_btn_set_pin), null)
                .create();

        views.lockView.setLocked(false, false);
        final boolean[] committing = {false};
        dialog.setOnDismissListener(d -> views.lockView.cancelAnimations());
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (committing[0]) return;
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
            committing[0] = true;
            dialog.setCancelable(false);
            v.setEnabled(false);
            View neg = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
            if (neg != null) neg.setEnabled(false);
            views.lockView.animateLock(() -> {
                if (activity.isFinishing() || activity.isDestroyed() || !dialog.isShowing()) return;
                dialog.dismiss();
                AppToast.success(activity, activity.getString(R.string.guardian_enabled_toast));
                changed();
                showGuardianMenu();
            });
        }));
        showGuardianDialog(dialog);
    }

    private void showPinEntry() {
        PinDialog views = pinDialog(
                activity.getString(R.string.guardian_enter_pin_title),
                null,
                activity.getString(R.string.guardian_pin_label),
                null,
                false
        );
        views.lockView.setLocked(true, false);
        int lockoutColor = ThemePaletteManager.resolveColorForTheme(
                activity, ContextCompat.getColor(activity, R.color.tier_blacklist));
        views.lockoutText.setTextColor(lockoutColor);
        views.lockoutBar.setMax((int) ParentControlManager.getLockoutDurationMs());
        tintLockoutBar(views.lockoutBar, lockoutColor);

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_PorteBo_Dialog)
                .setView(views.root, 0, 0, 0, 0)
                .setNegativeButton(activity.getString(R.string.crash_simulate_dialog_cancel), null)
                .setPositiveButton(activity.getString(R.string.guardian_btn_unlock), null)
                .create();

        final boolean[] unlocking = {false};
        final boolean[] inLockout = {false};
        final Handler lockoutHandler = new Handler(Looper.getMainLooper());
        final Runnable[] lockoutTick = new Runnable[1];
        final ValueAnimator[] lockoutBarAnim = new ValueAnimator[1];

        final Runnable cancelLockoutTimers = () -> {
            if (lockoutTick[0] != null) {
                lockoutHandler.removeCallbacks(lockoutTick[0]);
                lockoutTick[0] = null;
            }
            if (lockoutBarAnim[0] != null) {
                lockoutBarAnim[0].cancel();
                lockoutBarAnim[0] = null;
            }
        };

        dialog.setOnDismissListener(d -> {
            cancelLockoutTimers.run();
            views.pinLayout.animate().cancel();
            View pos = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (pos != null) pos.animate().cancel();
            views.lockView.cancelAnimations();
        });

        dialog.setOnShowListener(ignored -> {
            View positiveBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (positiveBtn == null) return;

            final Runnable endLockout = () -> {
                cancelLockoutTimers.run();
                inLockout[0] = false;
                views.lockoutContainer.setVisibility(View.GONE);
                views.pin.setEnabled(true);
                views.pinLayout.setEnabled(true);
                positiveBtn.setEnabled(true);
                views.pinLayout.animate().cancel();
                positiveBtn.animate().cancel();
                if (AnimUtils.areAnimationsEnabled(activity)) {
                    views.pinLayout.animate().alpha(1f).setDuration(180L).setInterpolator(AnimUtils.DECELERATE).start();
                    positiveBtn.animate().alpha(1f).setDuration(180L).setInterpolator(AnimUtils.DECELERATE).start();
                } else {
                    views.pinLayout.setAlpha(1f);
                    positiveBtn.setAlpha(1f);
                }
                views.pin.requestFocus();
            };

            final Runnable startLockout = () -> {
                cancelLockoutTimers.run();
                long initialRemaining = ParentControlManager.lockoutRemainingMs(activity);
                if (initialRemaining <= 0L) {
                    endLockout.run();
                    return;
                }
                inLockout[0] = true;
                views.pinLayout.animate().cancel();
                positiveBtn.animate().cancel();
                views.pinLayout.setError(null);
                views.pin.setEnabled(false);
                views.pinLayout.setEnabled(false);
                positiveBtn.setEnabled(false);
                views.pinLayout.setAlpha(0.45f);
                positiveBtn.setAlpha(0.45f);
                views.lockoutContainer.setVisibility(View.VISIBLE);
                views.lockoutBar.setProgress((int) initialRemaining);

                final boolean animateBar = AnimUtils.areAnimationsEnabled(activity);
                if (animateBar) {
                    ValueAnimator anim = ValueAnimator.ofInt((int) initialRemaining, 0);
                    anim.setDuration(initialRemaining);
                    anim.setInterpolator(new LinearInterpolator());
                    anim.addUpdateListener(a -> {
                        if (!dialog.isShowing() || activity.isFinishing() || activity.isDestroyed()) {
                            a.cancel();
                            return;
                        }
                        views.lockoutBar.setProgress((Integer) a.getAnimatedValue());
                    });
                    lockoutBarAnim[0] = anim;
                    anim.start();
                }

                lockoutTick[0] = new Runnable() {
                    @Override
                    public void run() {
                        if (!dialog.isShowing() || activity.isFinishing() || activity.isDestroyed()) {
                            cancelLockoutTimers.run();
                            return;
                        }
                        long remaining = ParentControlManager.lockoutRemainingMs(activity);
                        if (remaining <= 0L) {
                            endLockout.run();
                            return;
                        }
                        long secs = (remaining + 999L) / 1000L;
                        views.lockoutText.setText(activity.getString(
                                R.string.guardian_lockout_countdown,
                                BengaliDateFormat.digits(activity, String.valueOf(secs))
                        ));
                        if (!animateBar) {
                            views.lockoutBar.setProgress((int) remaining);
                        }
                        long delayMs = Math.max(50L, ((remaining - 1L) % 1000L) + 1L);
                        lockoutHandler.postDelayed(this, delayMs);
                    }
                };
                lockoutTick[0].run();
            };

            if (ParentControlManager.lockoutRemainingMs(activity) > 0L) {
                startLockout.run();
            }

            positiveBtn.setOnClickListener(v -> {
                if (unlocking[0] || inLockout[0]) return;
                long wait = ParentControlManager.lockoutRemainingMs(activity);
                if (wait > 0L) {
                    startLockout.run();
                    return;
                }
                if (!ParentControlManager.verifyPin(activity, text(views.pin))) {
                    wait = ParentControlManager.lockoutRemainingMs(activity);
                    views.pin.setText("");
                    if (wait > 0L) {
                        views.pinLayout.setError(null);
                        startLockout.run();
                    } else {
                        views.pinLayout.setError(activity.getString(R.string.guardian_incorrect_pin_error));
                        views.pin.requestFocus();
                    }
                    AnimUtils.shakeHorizontal(views.pinLayout);
                    views.lockView.jiggle();
                    return;
                }
                ParentControlManager.unlock();
                unlocking[0] = true;
                dialog.setCancelable(false);
                v.setEnabled(false);
                View neg = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
                if (neg != null) neg.setEnabled(false);
                views.lockView.animateUnlock(() -> {
                    if (activity.isFinishing() || activity.isDestroyed() || !dialog.isShowing()) return;
                    dialog.dismiss();
                    AppToast.success(activity, activity.getString(R.string.guardian_unlocked_toast));
                    changed();
                    showGuardianMenu();
                });
            });
        });
        showGuardianDialog(dialog);
    }

    private void tintLockoutBar(ProgressBar bar, int color) {
        Drawable progressDrawable = bar.getProgressDrawable();
        if (progressDrawable == null) return;
        Drawable mutated = progressDrawable.mutate();
        if (mutated instanceof LayerDrawable) {
            Drawable progressLayer = ((LayerDrawable) mutated).findDrawableByLayerId(android.R.id.progress);
            if (progressLayer != null) {
                progressLayer.mutate().setColorFilter(color, PorterDuff.Mode.SRC_IN);
            }
        }
        bar.setProgressDrawable(mutated);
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
                AppToast.success(activity, activity.getString(R.string.guardian_enabled_toast));
            }
        });
        lockNow.setOnClickListener(v -> {
            if (!requireSessionOrClose(dialog)) return;
            ParentControlManager.lock();
            changed();
            dialog.dismiss();
            AppToast.info(activity, activity.getString(R.string.guardian_locked_toast));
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
                    AppToast.info(activity, activity.getString(R.string.guardian_disabled_toast));
                })
                .create();
        showGuardianDialog(guardianDialog);
    }

    private void showChangePin() {
        PinDialog views = pinDialog(
                activity.getString(R.string.guardian_change_pin),
                activity.getString(R.string.guardian_change_pin_message),
                activity.getString(R.string.guardian_new_pin_hint),
                activity.getString(R.string.guardian_pin_reenter_hint),
                true
        );
        AlertDialog dialog = new MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_PorteBo_Dialog)
                .setView(views.root, 0, 0, 0, 0)
                .setNegativeButton(activity.getString(R.string.crash_simulate_dialog_cancel), null)
                .setPositiveButton(activity.getString(R.string.btn_save), null)
                .create();

        views.lockView.setLocked(false, false);
        final boolean[] committing = {false};
        dialog.setOnDismissListener(d -> views.lockView.cancelAnimations());
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (committing[0]) return;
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
            committing[0] = true;
            dialog.setCancelable(false);
            v.setEnabled(false);
            View neg = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
            if (neg != null) neg.setEnabled(false);
            views.lockView.animateLock(() -> {
                if (activity.isFinishing() || activity.isDestroyed() || !dialog.isShowing()) return;
                dialog.dismiss();
                changed();
                AppToast.success(activity, activity.getString(R.string.guardian_pin_updated_toast));
            });
        }));
        showGuardianDialog(dialog);
    }

    private PinDialog pinDialog(String title, String message, String pinHint, String confirmHint, boolean showConfirm) {
        View root = LayoutInflater.from(activity).inflate(R.layout.dialog_guardian_pin, null, false);
        TextView titleView = root.findViewById(R.id.tvGuardianPinTitle);
        GuardianLockView lockView = root.findViewById(R.id.viewGuardianLock);
        TextView messageView = root.findViewById(R.id.tvGuardianPinMessage);
        TextInputLayout pinLayout = root.findViewById(R.id.tilGuardianPin);
        TextInputLayout confirmLayout = root.findViewById(R.id.tilGuardianPinConfirm);
        TextInputEditText pin = root.findViewById(R.id.etGuardianPin);
        TextInputEditText confirm = root.findViewById(R.id.etGuardianPinConfirm);
        View lockoutContainer = root.findViewById(R.id.layoutGuardianLockout);
        TextView lockoutText = root.findViewById(R.id.tvGuardianLockoutCountdown);
        ProgressBar lockoutBar = root.findViewById(R.id.pbGuardianLockout);
        titleView.setText(title);
        if (message == null || message.isEmpty()) messageView.setVisibility(View.GONE);
        else messageView.setText(message);
        pinLayout.setHint(pinHint);
        if (showConfirm) {
            confirmLayout.setHint(confirmHint);
            confirmLayout.setVisibility(View.VISIBLE);
        }
        watchForErrorClear(pin, pinLayout);
        if (showConfirm) watchForErrorClear(confirm, confirmLayout);
        return new PinDialog(root, lockView, pinLayout, pin, confirmLayout, confirm,
                lockoutContainer, lockoutText, lockoutBar);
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
        dialog.dismiss();
        AppToast.warning(activity, activity.getString(R.string.guardian_session_expired_reenter));
        return false;
    }

    private void changed() {
        if (onAccessChanged != null) onAccessChanged.run();
    }

    private static final class PinDialog {
        final View root;
        final GuardianLockView lockView;
        final TextInputLayout pinLayout, confirmLayout;
        final TextInputEditText pin, confirm;
        final View lockoutContainer;
        final TextView lockoutText;
        final ProgressBar lockoutBar;

        PinDialog(View root, GuardianLockView lockView, TextInputLayout pinLayout, TextInputEditText pin,
                  TextInputLayout confirmLayout, TextInputEditText confirm,
                  View lockoutContainer, TextView lockoutText, ProgressBar lockoutBar) {
            this.root = root;
            this.lockView = lockView;
            this.pinLayout = pinLayout;
            this.pin = pin;
            this.confirmLayout = confirmLayout;
            this.confirm = confirm;
            this.lockoutContainer = lockoutContainer;
            this.lockoutText = lockoutText;
            this.lockoutBar = lockoutBar;
        }
    }
}