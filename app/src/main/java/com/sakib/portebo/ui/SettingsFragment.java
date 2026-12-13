package com.sakib.portebo.ui;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.sakib.portebo.AppConfig;
import com.sakib.portebo.R;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.overlay.DebugLog;
import com.sakib.portebo.security.ParentControlManager;
import com.sakib.portebo.service.AppMonitorService;
import com.sakib.portebo.update.UpdateManager;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.BengaliDateFormat;
import com.sakib.portebo.util.CrashLogger;
import com.sakib.portebo.util.NotificationMuteHelper;
import com.sakib.portebo.util.SuccessSnackbar;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SettingsFragment extends Fragment {
    private static final int REQ_POST_NOTIFICATIONS = 735;
    private static final int COLOR_GREEN = 0xFF10B981;
    private static final int COLOR_RED = 0xFFEF4444;
    private static final long UPDATE_PROGRESS_ANIM_MS = 220L;

    private ViewGroup scrollContent;
    private ImageView logoView, eyeComfortBtn, messagesChevron, aboutChevron;
    private View colorPreviewView, messagesExpandedLayout, devToolsCard, aboutExpandedLayout;
    private AnimatedThemeToggleView themeToggle;
    private MaterialButton englishBtn, banglaBtn, chooseColorBtn;
    private MaterialButton allowAccessibilityBtn, allowOverlayBtn, allowMuteBtn, saveWarningsBtn;
    private MaterialButton devDebugBtn, crashCopyBtn, crashShareBtn, crashClearBtn, devSimulateCrashBtn, devLogoutBtn;
    private MaterialButton sendFeedbackBtn, collapseAboutBtn, checkUpdatesBtn;
    private ScrollView lastCrashScroll;
    private TextView settingsTitle, settingsSubtitle, themeDesc, langDesc;
    private TextView appColorTitle, appColorDesc, permTitle, permDesc, permLockedBadge, mutePermLabel;
    private TextView accStatus, overlayStatus, muteStatus, devToolsTitle, lastCrashTitle, lastCrashContent;
    private TextView messagesTitle, messagesSubtitle, messagesLockedBadge;
    private TextView greyWarningLabel, blackWarningLabel, doomscrollLabel;
    private TextView aboutTitle, aboutSubtitle, versionPill;
    private TextView guideWhiteTitle, guideWhiteDesc, guideGreyTitle, guideGreyDesc, guideBlackTitle, guideBlackDesc;
    private TextView footerInstagram;
    private EditText greyWarningInput, blackWarningInput, doomscrollInput;
    private AlertDialog restrictedSettingsDialog;

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean messagesExpanded = false;
    private boolean aboutExpanded = false;
    private boolean languageSwitching = false;
    private boolean themeSwitching = false;
    private boolean firstDrawLogged = false;
    private boolean skipNextResumeRefresh = false;
    private int versionTapCount = 0;
    private long firstTapMs = 0L;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        long t0 = SystemClock.elapsedRealtime();
        firstDrawLogged = false;
        View v = inflater.inflate(R.layout.fragment_settings, container, false);
        scrollContent = (v instanceof ScrollView && ((ScrollView) v).getChildCount() > 0 && ((ScrollView) v).getChildAt(0) instanceof ViewGroup)
                ? (ViewGroup) ((ScrollView) v).getChildAt(0)
                : null;
        bindViews(v);
        setupEyeComfortToggle();
        setupThemeToggle();
        setupLanguageButtons();
        setupColorPicker();
        setupPermissions();
        setupMessagesSection(v);
        setupDevTools();
        setupAboutAndFeedback(v);
        setupUpdateCheck();
        AnimUtils.attachPress(
                eyeComfortBtn, themeToggle, englishBtn, banglaBtn, chooseColorBtn,
                allowAccessibilityBtn, allowOverlayBtn, allowMuteBtn, saveWarningsBtn,
                devDebugBtn, crashCopyBtn, crashShareBtn, crashClearBtn, devSimulateCrashBtn, devLogoutBtn,
                collapseAboutBtn, sendFeedbackBtn, checkUpdatesBtn, versionPill, footerInstagram
        );
        applyBrandingAndCopy();
        refreshPermissionStatus();
        refreshAccess();
        refreshDevVisibility();
        skipNextResumeRefresh = true;
        DebugLog.add("Perf: SettingsFragment.onCreateView " + (SystemClock.elapsedRealtime() - t0) + "ms");
        return v;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        long t0 = SystemClock.elapsedRealtime();
        super.onViewCreated(view, savedInstanceState);
        view.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                ViewTreeObserver vto = view.getViewTreeObserver();
                if (vto.isAlive()) {
                    vto.removeOnPreDrawListener(this);
                }
                if (!firstDrawLogged) {
                    firstDrawLogged = true;
                    DebugLog.add("Perf: SettingsFragment.firstDraw " + (SystemClock.elapsedRealtime() - t0) + "ms");
                }
                return true;
            }
        });
        DebugLog.add("Perf: SettingsFragment.onViewCreated " + (SystemClock.elapsedRealtime() - t0) + "ms");
    }

    private void bindViews(View v) {
        logoView = v.findViewById(R.id.ivSettingsAppLogo);
        settingsTitle = v.findViewById(R.id.tvSettingsTitle);
        settingsSubtitle = v.findViewById(R.id.tvSettingsSubtitle);
        themeDesc = v.findViewById(R.id.tvSettingsThemeDesc);
        eyeComfortBtn = v.findViewById(R.id.btnSettingsEyeComfort);
        themeToggle = v.findViewById(R.id.btnSettingsThemeToggle);
        langDesc = v.findViewById(R.id.tvSettingsLanguageDesc);
        englishBtn = v.findViewById(R.id.btnLanguageEnglish);
        banglaBtn = v.findViewById(R.id.btnLanguageBangla);
        appColorTitle = v.findViewById(R.id.tvAppColorTitle);
        appColorDesc = v.findViewById(R.id.tvAppColorDesc);
        colorPreviewView = v.findViewById(R.id.viewCurrentColorPreview);
        chooseColorBtn = v.findViewById(R.id.btnChooseAppColor);
        permTitle = v.findViewById(R.id.tvPermissionsTitle);
        permDesc = v.findViewById(R.id.tvPermissionsDesc);
        permLockedBadge = v.findViewById(R.id.tvPermissionsLockedBadge);
        accStatus = v.findViewById(R.id.tvAccessibilityStatus);
        overlayStatus = v.findViewById(R.id.tvOverlayStatus);
        muteStatus = v.findViewById(R.id.tvMuteStatus);
        mutePermLabel = v.findViewById(R.id.tvMutePermLabel);
        allowAccessibilityBtn = v.findViewById(R.id.btnAllowAccessibility);
        allowOverlayBtn = v.findViewById(R.id.btnAllowOverlay);
        allowMuteBtn = v.findViewById(R.id.btnAllowNotificationMute);
        messagesTitle = v.findViewById(R.id.tvMessagesTitle);
        messagesSubtitle = v.findViewById(R.id.tvMessagesSubtitle);
        messagesLockedBadge = v.findViewById(R.id.tvMessagesLockedBadge);
        messagesChevron = v.findViewById(R.id.tvMessagesChevron);
        messagesExpandedLayout = v.findViewById(R.id.layoutMessagesExpanded);
        greyWarningLabel = v.findViewById(R.id.tvGreylistWarningLabel);
        blackWarningLabel = v.findViewById(R.id.tvBlacklistWarningLabel);
        doomscrollLabel = v.findViewById(R.id.tvDoomscrollQuestionLabel);
        greyWarningInput = v.findViewById(R.id.etGreylistWarning);
        blackWarningInput = v.findViewById(R.id.etBlacklistWarning);
        doomscrollInput = v.findViewById(R.id.etDoomscrollQuestion);
        saveWarningsBtn = v.findViewById(R.id.btnSaveWarnings);
        devToolsCard = v.findViewById(R.id.cardDevTools);
        devToolsTitle = v.findViewById(R.id.tvDevToolsTitle);
        devDebugBtn = v.findViewById(R.id.btnDevDebugLog);
        lastCrashTitle = v.findViewById(R.id.tvLastCrashTitle);
        lastCrashScroll = v.findViewById(R.id.scrollLastCrash);
        lastCrashContent = v.findViewById(R.id.tvLastCrashContent);
        crashCopyBtn = v.findViewById(R.id.btnCrashCopy);
        crashShareBtn = v.findViewById(R.id.btnCrashShare);
        crashClearBtn = v.findViewById(R.id.btnCrashClear);
        devSimulateCrashBtn = v.findViewById(R.id.btnDevSimulateCrash);
        devLogoutBtn = v.findViewById(R.id.btnDevLogout);
        aboutTitle = v.findViewById(R.id.tvAboutCardTitle);
        aboutSubtitle = v.findViewById(R.id.tvAboutCardSubtitle);
        aboutChevron = v.findViewById(R.id.tvAboutChevron);
        aboutExpandedLayout = v.findViewById(R.id.layoutAboutExpanded);
        versionPill = v.findViewById(R.id.tvVersionPill);
        guideWhiteTitle = v.findViewById(R.id.tvGuideWhitelistTitle);
        guideWhiteDesc = v.findViewById(R.id.tvGuideWhitelistDesc);
        guideGreyTitle = v.findViewById(R.id.tvGuideGreylistTitle);
        guideGreyDesc = v.findViewById(R.id.tvGuideGreylistDesc);
        guideBlackTitle = v.findViewById(R.id.tvGuideBlacklistTitle);
        guideBlackDesc = v.findViewById(R.id.tvGuideBlacklistDesc);
        sendFeedbackBtn = v.findViewById(R.id.btnSendFeedback);
        collapseAboutBtn = v.findViewById(R.id.btnCollapseAbout);
        checkUpdatesBtn = v.findViewById(R.id.btnCheckUpdates);
        footerInstagram = v.findViewById(R.id.tvFooterInstagram);
    }

    private void setupEyeComfortToggle() {
        if (eyeComfortBtn == null) return;
        updateEyeComfortButton();
        eyeComfortBtn.setOnClickListener(view -> {
            boolean next = !ThemePaletteManager.isEyeComfortEnabled(requireContext());
            requireContext().getApplicationContext()
                    .getSharedPreferences("portebo_prefs", Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean("eye_comfort_enabled", next)
                    .apply();
            updateEyeComfortButton();
            ThemePaletteManager.applyEyeComfortOverlay(requireActivity(), true);
        });
    }

    private void updateEyeComfortButton() {
        if (eyeComfortBtn == null || !isAdded()) return;
        boolean enabled = ThemePaletteManager.isEyeComfortEnabled(requireContext());
        if (enabled) {
            eyeComfortBtn.setBackgroundTintList(ColorStateList.valueOf(0x33F59E0B));
            eyeComfortBtn.setColorFilter(0xFFD97706);
        } else {
            eyeComfortBtn.setBackgroundTintList(null);
            eyeComfortBtn.setColorFilter(ContextCompat.getColor(requireContext(), R.color.text_secondary));
        }
        eyeComfortBtn.setContentDescription(LanguageManager.text(
                requireContext(),
                enabled ? "Eye comfort on" : "Eye comfort off",
                enabled ? "Eye Comfort অন আছে" : "Eye Comfort অফ আছে"
        ));
    }

    private void setupThemeToggle() {
        themeToggle.setDarkMode(PrefsManager.isDarkMode());
        themeToggle.setOnClickListener(view -> {
            if (themeSwitching || languageSwitching) return;
            themeSwitching = true;
            boolean nextDark = !PrefsManager.isDarkMode();
            Runnable applyTheme = () -> {
                if (!isAdded()) {
                    themeSwitching = false;
                    return;
                }
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).recreateSmoothly(() -> {
                        PrefsManager.setDarkMode(nextDark);
                        AppCompatDelegate.setDefaultNightMode(
                                nextDark ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO
                        );
                    });
                } else {
                    PrefsManager.setDarkMode(nextDark);
                    AppCompatDelegate.setDefaultNightMode(
                            nextDark ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO
                    );
                    recreateHostingActivity();
                }
            };
            if (AnimUtils.areAnimationsEnabled(requireContext())) {
                themeToggle.animateToDarkMode(nextDark, applyTheme);
            } else {
                themeToggle.setDarkMode(nextDark);
                applyTheme.run();
            }
        });
    }

    private void setupLanguageButtons() {
        englishBtn.setOnClickListener(view -> changeLanguage(LanguageManager.ENGLISH, englishBtn));
        banglaBtn.setOnClickListener(view -> changeLanguage(LanguageManager.BANGLA, banglaBtn));
    }

    private void changeLanguage(String language, MaterialButton selectedButton) {
        if (languageSwitching || language.equals(PrefsManager.getLanguage())) return;
        languageSwitching = true;
        PrefsManager.setLanguage(language);
        updateLanguageButtons();
        languageSwitching = false;
        recreateHostingActivity();
    }

    private void setupColorPicker() {
        chooseColorBtn.setOnClickListener(v -> {
            if (themeSwitching || languageSwitching) return;
            ColorPickerDialog.show(requireContext(), () -> {
                if (themeSwitching || !isAdded()) return;
                themeSwitching = true;
                recreateHostingActivity();
            });
        });
    }

    private static View cardTargetForHeader(View header) {
        if (header.getParent() instanceof View && ((View) header.getParent()).getParent() instanceof View) {
            return (View) ((View) header.getParent()).getParent();
        }
        return header;
    }

    private void recreateHostingActivity() {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).recreateSmoothly();
        } else if (isAdded()) {
            requireActivity().recreate();
        }
    }

    private void setupPermissions() {
        allowAccessibilityBtn.setOnClickListener(v -> {
            if (!ParentControlManager.requireEditAccess(requireContext())) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !isAccessibilityEnabled()) {
                if (restrictedSettingsDialog != null && restrictedSettingsDialog.isShowing()) {
                    return;
                }
                restrictedSettingsDialog = showRestrictedSettingsDialog(requireContext(), null);
                return;
            }
            openSettingsIntent(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        });
        allowOverlayBtn.setOnClickListener(v -> {
            if (!ParentControlManager.requireEditAccess(requireContext())) return;
            openSettingsIntent(new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + requireContext().getPackageName())
            ));
        });
        allowMuteBtn.setOnClickListener(v -> {
            if (!ParentControlManager.requireEditAccess(requireContext())) return;
            NotificationMuteHelper.openNotificationAccessSettings(requireContext());
        });
    }

    private void setupMessagesSection(View root) {
        loadWarningInputs();
        AnimUtils.setSectionExpanded(scrollContent, messagesExpandedLayout, messagesChevron, messagesExpanded, false);
        updateChevronContentDescription(messagesChevron, messagesExpanded);
        View header = root.findViewById(R.id.rowMessagesHeader);
        if (header != null) {
            AnimUtils.attachPress(header, cardTargetForHeader(header));
            header.setOnClickListener(v -> {
                messagesExpanded = !messagesExpanded;
                AnimUtils.setSectionExpanded(scrollContent, messagesExpandedLayout, messagesChevron, messagesExpanded, true);
                updateChevronContentDescription(messagesChevron, messagesExpanded);
            });
        }
        if (saveWarningsBtn != null) {
            saveWarningsBtn.setOnClickListener(v -> {
                if (!ParentControlManager.requireEditAccess(requireContext())) return;
                if (greyWarningInput != null) {
                    PrefsManager.saveGreylistWarning(greyWarningInput.getText().toString());
                }
                if (blackWarningInput != null) {
                    PrefsManager.saveBlacklistWarning(blackWarningInput.getText().toString());
                }
                if (doomscrollInput != null) {
                    PrefsManager.saveDoomscrollQuestion(doomscrollInput.getText().toString());
                }
                Toast.makeText(
                        requireContext(),
                        LanguageManager.text(requireContext(), "Warning messages saved.", "মেসেজ Save হয়েছে।"),
                        Toast.LENGTH_SHORT
                ).show();
            });
        }
    }

    private void loadWarningInputs() {
        if (greyWarningInput != null && !greyWarningInput.hasFocus()) {
            greyWarningInput.setText(PrefsManager.getGreylistWarning());
        }
        if (blackWarningInput != null && !blackWarningInput.hasFocus()) {
            blackWarningInput.setText(PrefsManager.getBlacklistWarning());
        }
        if (doomscrollInput != null && !doomscrollInput.hasFocus()) {
            doomscrollInput.setText(PrefsManager.getDoomscrollQuestion());
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupDevTools() {
        devDebugBtn.setOnClickListener(v -> showDebugLogDialog());
        if (lastCrashScroll != null) {
            lastCrashScroll.setOnTouchListener((v, event) -> {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
                    if (v.getParent() != null) {
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    if (v.getParent() != null) {
                        v.getParent().requestDisallowInterceptTouchEvent(false);
                    }
                }
                return false;
            });
        }
        crashCopyBtn.setOnClickListener(v -> {
            String lastCrash = CrashLogger.getLastCrash(requireContext());
            if (!TextUtils.isEmpty(lastCrash) && copyToClipboardSilent("Last crash", lastCrash)) {
                AnimUtils.showButtonSuccess(crashCopyBtn, R.string.btn_copied);
            }
        });
        crashShareBtn.setOnClickListener(v -> shareLastCrash());
        crashClearBtn.setOnClickListener(v -> {
            CrashLogger.clear(requireContext());
            refreshLastCrashSection();
            AnimUtils.showButtonSuccess(crashClearBtn, R.string.btn_cleared);
        });
        devSimulateCrashBtn.setOnClickListener(v -> showSimulateCrashConfirmation());
        devLogoutBtn.setOnClickListener(v -> {
            PrefsManager.setDevModeEnabled(false);
            refreshDevVisibility();
            Toast.makeText(
                    requireContext(),
                    LanguageManager.text(requireContext(), "Exited Developer Mode.", "Dev মোড বন্ধ হয়েছে।"),
                    Toast.LENGTH_SHORT
            ).show();
        });
    }

    private void shareLastCrash() {
        if (!isAdded()) return;
        String lastCrash = CrashLogger.getLastCrash(requireContext());
        if (TextUtils.isEmpty(lastCrash)) return;
        try {
            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("text/plain");
            shareIntent.putExtra(Intent.EXTRA_SUBJECT, getString(R.string.crash_share_subject));
            shareIntent.putExtra(Intent.EXTRA_TEXT, lastCrash);
            startActivity(Intent.createChooser(shareIntent, getString(R.string.crash_share_chooser_title)));
        } catch (Exception e) {
            Toast.makeText(requireContext(), getString(R.string.crash_toast_no_share_app), Toast.LENGTH_SHORT).show();
        }
    }

    private void showSimulateCrashConfirmation() {
        if (!isAdded()) return;
        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_PorteBo_Dialog)
                .setTitle(R.string.crash_simulate_dialog_title)
                .setMessage(R.string.crash_simulate_dialog_message)
                .setPositiveButton(R.string.crash_simulate_dialog_confirm, (d, which) -> {
                    d.dismiss();
                    throw new RuntimeException("Simulated test crash from Developer Tools");
                })
                .setNegativeButton(R.string.crash_simulate_dialog_cancel, null)
                .create();
        ThemePaletteManager.styleDialog(dialog, requireContext());
        dialog.show();
    }

    private void refreshLastCrashSection() {
        if (!isAdded() || lastCrashContent == null) return;
        CrashLogger.getLastCrashAsync(requireContext(), lastCrash -> {
            if (!isAdded() || lastCrashContent == null) return;
            boolean hasCrash = !TextUtils.isEmpty(lastCrash);
            lastCrashContent.setText(hasCrash ? lastCrash : getString(R.string.crash_log_empty));
            if (lastCrashScroll != null && lastCrashScroll.getLayoutParams() != null) {
                ViewGroup.LayoutParams lp = lastCrashScroll.getLayoutParams();
                int targetHeight = hasCrash
                        ? ThemePaletteManager.dpToPx(requireContext(), 180)
                        : ViewGroup.LayoutParams.WRAP_CONTENT;
                if (lp.height != targetHeight) {
                    lp.height = targetHeight;
                    lastCrashScroll.setLayoutParams(lp);
                }
                lastCrashScroll.scrollTo(0, 0);
            }
            setPermEnabled(crashCopyBtn, hasCrash);
            setPermEnabled(crashShareBtn, hasCrash);
            setPermEnabled(crashClearBtn, hasCrash);
        });
    }

    private void setupAboutAndFeedback(View root) {
        AnimUtils.setSectionExpanded(scrollContent, aboutExpandedLayout, aboutChevron, aboutExpanded, false);
        updateChevronContentDescription(aboutChevron, aboutExpanded);
        View aboutHeader = root.findViewById(R.id.rowAboutHeader);
        AnimUtils.attachPress(aboutHeader, cardTargetForHeader(aboutHeader));
        aboutHeader.setOnClickListener(v -> {
            aboutExpanded = !aboutExpanded;
            AnimUtils.setSectionExpanded(scrollContent, aboutExpandedLayout, aboutChevron, aboutExpanded, true);
            updateChevronContentDescription(aboutChevron, aboutExpanded);
        });
        collapseAboutBtn.setOnClickListener(v -> {
            if (!aboutExpanded) return;
            aboutExpanded = false;
            AnimUtils.setSectionExpanded(scrollContent, aboutExpandedLayout, aboutChevron, false, true);
            updateChevronContentDescription(aboutChevron, false);
        });
        versionPill.setOnClickListener(v -> tapVersion());
        footerInstagram.setOnClickListener(v -> openInstagram());
        sendFeedbackBtn.setOnClickListener(v -> showFeedbackMethodDialog());
    }

    private void updateChevronContentDescription(@Nullable ImageView chevron, boolean expanded) {
        if (chevron == null || !isAdded()) return;
        chevron.setContentDescription(LanguageManager.text(
                requireContext(),
                expanded ? "Collapse" : "Expand",
                expanded ? "বন্ধ করুন" : "খুলুন"
        ));
    }

    private void setupUpdateCheck() {
        checkUpdatesBtn.setOnClickListener(v -> {
            checkUpdatesBtn.setEnabled(false);
            checkUpdatesBtn.setText(LanguageManager.text(requireContext(), "Checking for updates…", "চেক হচ্ছে…"));
            UpdateManager.checkForUpdate(requireContext(), (hasUpdate, latestVersion, releaseNotes) -> {
                if (!isAdded()) return;
                checkUpdatesBtn.setEnabled(true);
                checkUpdatesBtn.setText(LanguageManager.text(requireContext(), "Check for updates", "Update চেক করো"));
                if (hasUpdate) {
                    showUpdateDialog(latestVersion, releaseNotes);
                } else {
                    String checkError = UpdateManager.getLastCheckError();
                    if (checkError != null && !checkError.isEmpty()) {
                        String failureMessage = ("http_403".equals(checkError) || "http_429".equals(checkError))
                                ? getString(R.string.update_check_failed_rate_limit)
                                : getString(R.string.update_check_failed_connection);
                        Toast.makeText(requireContext(), failureMessage, Toast.LENGTH_LONG).show();
                    } else {
                        String upToDateMsg = LanguageManager.text(
                                requireContext(),
                                "You already have the latest version.",
                                "তুমি লেটেস্ট Version ব্যবহার করছো।"
                        );
                        View anchor = getView();
                        if (anchor != null) {
                            SuccessSnackbar.show(anchor, upToDateMsg);
                        } else {
                            Toast.makeText(requireContext(), upToDateMsg, Toast.LENGTH_SHORT).show();
                        }
                    }
                }
            });
        });
    }

    private void applyBrandingAndCopy() {
        if (!isAdded()) return;
        ThemePaletteManager.applyLogo(logoView, 18);
        ThemePaletteManager.applyAccentBackground(colorPreviewView, 12);
        ThemePaletteManager.applyAccentOutline(chooseColorBtn, 1, 14);
        if (saveWarningsBtn != null) {
            ThemePaletteManager.applyAccentBackground(saveWarningsBtn, 12);
        }
        ThemePaletteManager.applyNeutralOutline(devDebugBtn, 14);
        ThemePaletteManager.applyAccentBackground(crashCopyBtn, 12);
        ThemePaletteManager.applyNeutralOutline(crashShareBtn, 12);
        ThemePaletteManager.applyNeutralOutline(crashClearBtn, 12);
        ThemePaletteManager.applyAccentBackground(sendFeedbackBtn, 12);
        ThemePaletteManager.applyNeutralOutline(collapseAboutBtn, 12);
        ThemePaletteManager.applyAccentBackground(checkUpdatesBtn, 14);
        ThemePaletteManager.applyAccentText(versionPill, footerInstagram);

        settingsTitle.setText(LanguageManager.text(requireContext(), "Settings", "সেটিংস"));
        settingsSubtitle.setText(LanguageManager.text(
                requireContext(),
                "Customize language, appearance, and permissions",
                "App-এর Language, Theme, Permission আর Color কাস্টমাইজ করো"
        ));
        themeDesc.setText(LanguageManager.text(
                requireContext(),
                "Switch between light and dark mode",
                "Light আর Dark মোড চেঞ্জ করো"
        ));
        langDesc.setText(LanguageManager.text(
                requireContext(),
                "Choose your preferred language",
                "তোমার পছন্দের Language সিলেক্ট করো"
        ));
        banglaBtn.setText(LanguageManager.text(requireContext(), "Bangla", "বাংলা"));
        appColorTitle.setText(LanguageManager.text(requireContext(), "App color", "App-এর Color"));
        appColorDesc.setText(LanguageManager.text(
                requireContext(),
                "Pick any solid color or gradient",
                "একটা Color অথবা Gradient বেছে নাও"
        ));
        chooseColorBtn.setText(LanguageManager.text(requireContext(), "Choose app color", "Color বেছে নাও"));
        permTitle.setText(LanguageManager.text(requireContext(), "Permissions", "Permission সেটিংস"));
        permDesc.setText(LanguageManager.text(
                requireContext(),
                "Enable Accessibility, Display over other apps, and Mute notifications access.",
                "App মনিটর, Block স্ক্রিন আর Notification মিউট করতে এই Permissionগুলো অন রাখো।"
        ));
        permLockedBadge.setText(LanguageManager.text(requireContext(), "Locked", "Guardian লক"));
        mutePermLabel.setText(LanguageManager.text(requireContext(), "Mute notifications", "Notification মিউট"));

        if (messagesTitle != null) {
            messagesTitle.setText(LanguageManager.text(requireContext(), "Block & warning messages", "সতর্কতা ও Block মেসেজ"));
        }
        if (messagesSubtitle != null) {
            messagesSubtitle.setText(LanguageManager.text(
                    requireContext(),
                    "Customize time-up, block, and check-in prompts",
                    "টাইম শেষ, Block ও চেক-ইন মেসেজ ঠিক করো"
            ));
        }
        if (messagesLockedBadge != null) {
            messagesLockedBadge.setText(LanguageManager.text(requireContext(), "Locked", "Guardian লক"));
        }
        if (greyWarningLabel != null) {
            greyWarningLabel.setText(LanguageManager.text(requireContext(), "Time-up message", "টাইম শেষের মেসেজ"));
        }
        if (blackWarningLabel != null) {
            blackWarningLabel.setText(LanguageManager.text(requireContext(), "Block message", "Block মেসেজ"));
        }
        if (doomscrollLabel != null) {
            doomscrollLabel.setText(LanguageManager.text(requireContext(), "Check-in prompt", "চেক-ইন প্রশ্ন"));
        }
        if (greyWarningInput != null) {
            greyWarningInput.setHint(LanguageManager.text(requireContext(), "Time-up message", "টাইম শেষের মেসেজ"));
        }
        if (blackWarningInput != null) {
            blackWarningInput.setHint(LanguageManager.text(requireContext(), "Block message", "Block মেসেজ"));
        }
        if (doomscrollInput != null) {
            doomscrollInput.setHint(LanguageManager.text(
                    requireContext(),
                    "Check-in prompt (e.g., Are you doomscrolling?)",
                    "চেক-ইন প্রশ্ন (যেমন: তুমি কি অকারণে Scroll করছো?)"
            ));
        }
        if (saveWarningsBtn != null) {
            saveWarningsBtn.setText(LanguageManager.text(requireContext(), "Save messages", "মেসেজ Save করো"));
        }

        devToolsTitle.setText(LanguageManager.text(requireContext(), "Developer tools", "Developer টুলস"));
        devDebugBtn.setText(LanguageManager.text(requireContext(), "Debug log", "Debug লগ"));
        lastCrashTitle.setText(getString(R.string.crash_last_section_title));
        crashCopyBtn.setText(getString(R.string.crash_btn_copy));
        crashShareBtn.setText(getString(R.string.crash_btn_share));
        crashClearBtn.setText(getString(R.string.crash_btn_clear));
        devSimulateCrashBtn.setText(getString(R.string.crash_btn_simulate));
        devLogoutBtn.setText(LanguageManager.text(requireContext(), "Logout dev mode", "Dev মোড Logout"));

        aboutTitle.setText(LanguageManager.text(requireContext(), "About Porte Bo!", "Porte Bo! সম্পর্কে"));
        aboutSubtitle.setText(LanguageManager.text(
                requireContext(),
                "App guide, version info, and feedback",
                "App-এর গাইড, Version আর Feedback"
        ));
        versionPill.setText("Version " + UpdateManager.getCurrentVersionName(requireContext()));
        guideWhiteTitle.setText(LanguageManager.text(requireContext(), "1. Whitelist · Always open", "১. Whitelist · সবসময় খোলা"));
        guideWhiteDesc.setText(LanguageManager.text(
                requireContext(),
                "Study apps like Calculator, PDF reader, and Docs always stay open.",
                "Calculator, PDF reader, Docs-এর মতো পড়ার App সবসময় খোলা থাকবে।"
        ));
        guideGreyTitle.setText(LanguageManager.text(requireContext(), "2. Greylist · Timed daily quota", "২. Greylist · ডেইলি Timer"));
        guideGreyDesc.setText(LanguageManager.text(
                requireContext(),
                "Each app gets its own daily timer that pauses when you leave it.",
                "প্রতিটা App-এ আলাদা ডেইলি টাইম থাকবে। বের হলে Timer থেমে থাকবে।"
        ));
        guideBlackTitle.setText(LanguageManager.text(requireContext(), "3. Blacklist · Blocked in lockdown", "৩. Blacklist · Lockdown-এ Block"));
        guideBlackDesc.setText(LanguageManager.text(
                requireContext(),
                "Opening these apps during lockdown triggers the block screen.",
                "Lockdown চলাকালীন এই App ওপেন করলে Block স্ক্রিন দেখাবে।"
        ));
        sendFeedbackBtn.setText(LanguageManager.text(requireContext(), "Send feedback", "Feedback পাঠাও"));
        collapseAboutBtn.setText(LanguageManager.text(requireContext(), "Collapse", "বন্ধ করো"));
        checkUpdatesBtn.setText(LanguageManager.text(requireContext(), "Check for updates", "Update চেক করো"));

        updateEyeComfortButton();
        updateLanguageButtons();
        updateChevronContentDescription(messagesChevron, messagesExpanded);
        updateChevronContentDescription(aboutChevron, aboutExpanded);
    }

    private void updateLanguageButtons() {
        boolean isEn = LanguageManager.ENGLISH.equals(PrefsManager.getLanguage());
        styleLangButton(englishBtn, isEn);
        styleLangButton(banglaBtn, !isEn);
    }

    private void styleLangButton(MaterialButton button, boolean selected) {
        if (selected) {
            ThemePaletteManager.applyAccentBackground(button, 14);
            button.setTextColor(0xFFFFFFFF);
            button.setAlpha(1f);
        } else {
            ThemePaletteManager.applyNeutralOutline(button, 14);
            button.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary));
            button.setAlpha(0.85f);
        }
    }

    private void refreshPermissionStatus() {
        if (!isAdded()) return;
        final Context appCtx = requireContext().getApplicationContext();
        WORKER.execute(() -> {
            final boolean accOn = isAccessibilityEnabled(appCtx);
            final boolean overlayOn = Settings.canDrawOverlays(appCtx);
            final boolean muteOn = NotificationMuteHelper.isNotificationAccessGranted(appCtx);
            mainHandler.post(() -> {
                if (!isAdded() || getView() == null) return;
                applyPermissionRow(accStatus, allowAccessibilityBtn, accOn);
                applyPermissionRow(overlayStatus, allowOverlayBtn, overlayOn);
                applyPermissionRow(muteStatus, allowMuteBtn, muteOn);
            });
        });
    }

    private void applyPermissionRow(TextView statusView, MaterialButton btn, boolean granted) {
        statusView.setTextColor(granted ? COLOR_GREEN : COLOR_RED);
        statusView.setText(granted
                ? LanguageManager.text(requireContext(), "Status: Granted", "অন আছে (Granted)")
                : LanguageManager.text(requireContext(), "Status: Off", "অফ আছে (Not granted)"));
        if (granted) {
            ThemePaletteManager.applyNeutralOutline(btn, 10);
            btn.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_primary));
            btn.setText(LanguageManager.text(requireContext(), "Manage", "সেটিংস"));
        } else {
            ThemePaletteManager.applyAccentBackground(btn, 10);
            btn.setTextColor(0xFFFFFFFF);
            btn.setText(LanguageManager.text(requireContext(), "Allow", "Allow করো"));
        }
    }

    private boolean isAccessibilityEnabled() {
        return isAccessibilityEnabled(requireContext());
    }

    public static boolean isAccessibilityEnabled(Context context) {
        if (context == null) return false;
        try {
            int accessibilityEnabled = Settings.Secure.getInt(
                    context.getContentResolver(),
                    Settings.Secure.ACCESSIBILITY_ENABLED,
                    0
            );
            if (accessibilityEnabled != 1) {
                return false;
            }
            String enabledServices = Settings.Secure.getString(
                    context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            );
            if (enabledServices == null || enabledServices.trim().isEmpty()) {
                return false;
            }
            ComponentName expectedComponent = new ComponentName(context, AppMonitorService.class);
            TextUtils.SimpleStringSplitter splitter = new TextUtils.SimpleStringSplitter(':');
            splitter.setString(enabledServices);
            while (splitter.hasNext()) {
                String serviceStr = splitter.next();
                ComponentName enabledComponent = ComponentName.unflattenFromString(serviceStr);
                if (enabledComponent != null && enabledComponent.equals(expectedComponent)) {
                    return true;
                }
            }
        } catch (Exception ignored) { }
        return false;
    }

    @Nullable
    public static AlertDialog showRestrictedSettingsDialog(Context context, @Nullable Runnable onUserDismiss) {
        if (context == null
                || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || isAccessibilityEnabled(context)) {
            return null;
        }
        int pad = ThemePaletteManager.dpToPx(context, 20);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(context);
        title.setText(LanguageManager.text(
                context,
                "Allow Restricted Settings",
                "Restricted Settings চালু করো"
        ));
        title.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        title.setTextSize(18f);
        title.setTypeface(null, Typeface.BOLD);
        root.addView(title);

        TextView message = new TextView(context);
        message.setText(LanguageManager.text(
                context,
                "On Android 13+, apps installed outside Google Play require enabling restricted settings before turning on Accessibility Service.\n\n"
                        + "1. Tap \"Open App Info\" below.\n"
                        + "2. Tap the ⋮ menu at top-right and choose \"Allow restricted settings\".\n"
                        + "3. Return and tap \"Open Accessibility Settings\" to enable Porte Bo!.",
                "Android 13 বা তার পরের ভার্সনে Play Store-এর বাইরে থেকে ইনস্টল করা App-এ Accessibility চালু করার আগে Restricted Settings অনুমতি দিতে হয়।\n\n"
                        + "১. নিচের \"App Info খোলো\" বাটনে ট্যাপ করো।\n"
                        + "২. উপরে ডান দিকের ⋮ মেনু থেকে \"Allow restricted settings\" সিলেক্ট করো।\n"
                        + "৩. ফিরে এসে \"Accessibility Settings খোলো\" থেকে Porte Bo! অন করো।"
        ));
        message.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        message.setTextSize(13f);
        message.setLineSpacing(0f, 1.25f);
        LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        msgLp.topMargin = ThemePaletteManager.dpToPx(context, 10);
        root.addView(message, msgLp);

        MaterialButton appInfoBtn = new MaterialButton(context);
        appInfoBtn.setAllCaps(false);
        appInfoBtn.setText(LanguageManager.text(context, "1. Open App Info", "১. App Info খোলো"));
        appInfoBtn.setTextColor(Color.WHITE);
        ThemePaletteManager.applyAccentBackground(appInfoBtn, 14);
        LinearLayout.LayoutParams appInfoLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ThemePaletteManager.dpToPx(context, 44)
        );
        appInfoLp.topMargin = ThemePaletteManager.dpToPx(context, 16);
        root.addView(appInfoBtn, appInfoLp);

        MaterialButton accBtn = new MaterialButton(context);
        accBtn.setAllCaps(false);
        accBtn.setText(LanguageManager.text(context, "2. Open Accessibility Settings", "২. Accessibility Settings খোলো"));
        ThemePaletteManager.applyAccentOutline(accBtn, 1, 14);
        LinearLayout.LayoutParams accLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ThemePaletteManager.dpToPx(context, 44)
        );
        accLp.topMargin = ThemePaletteManager.dpToPx(context, 10);
        root.addView(accBtn, accLp);

        MaterialButton closeBtn = new MaterialButton(context);
        closeBtn.setAllCaps(false);
        closeBtn.setText(LanguageManager.text(context, "Later", "পরে"));
        ThemePaletteManager.applyNeutralOutline(closeBtn, 14);
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ThemePaletteManager.dpToPx(context, 42)
        );
        closeLp.topMargin = ThemePaletteManager.dpToPx(context, 10);
        root.addView(closeBtn, closeLp);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_PorteBo_Dialog)
                .setView(root)
                .create();
        AnimUtils.attachPress(appInfoBtn, accBtn, closeBtn);

        appInfoBtn.setOnClickListener(v -> launchSettingsExternal(
                context,
                new Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.getPackageName(), null)
                )
        ));
        accBtn.setOnClickListener(v -> launchSettingsExternal(
                context,
                new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        ));
        closeBtn.setOnClickListener(v -> {
            if (onUserDismiss != null) onUserDismiss.run();
            dialog.dismiss();
        });
        dialog.setOnCancelListener(d -> {
            if (onUserDismiss != null) onUserDismiss.run();
        });

        ThemePaletteManager.styleDialog(dialog, context);
        dialog.show();
        return dialog;
    }

    private static void launchSettingsExternal(Context context, Intent intent) {
        try {
            if (!(context instanceof Activity)) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            context.startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(
                    context,
                    LanguageManager.text(context, "Could not open settings.", "সেটিংস খোলা যায়নি।"),
                    Toast.LENGTH_SHORT
            ).show();
        }
    }

    public void refreshAccess() {
        if (!isAdded() || getView() == null) return;
        boolean edit = ParentControlManager.canEdit(requireContext());
        permLockedBadge.setVisibility(edit ? View.GONE : View.VISIBLE);
        setPermEnabled(allowAccessibilityBtn, edit);
        setPermEnabled(allowOverlayBtn, edit);
        setPermEnabled(allowMuteBtn, edit);
        if (messagesLockedBadge != null) {
            messagesLockedBadge.setVisibility(edit ? View.GONE : View.VISIBLE);
        }
        setPermEnabled(greyWarningInput, edit);
        setPermEnabled(blackWarningInput, edit);
        setPermEnabled(doomscrollInput, edit);
        setPermEnabled(saveWarningsBtn, edit);
    }

    private void setPermEnabled(View view, boolean enabled) {
        if (view == null) return;
        view.setEnabled(enabled);
        view.setAlpha(enabled ? 1f : 0.45f);
    }

    private void refreshDevVisibility() {
        if (!isAdded()) return;
        boolean dev = PrefsManager.isDevModeEnabled();
        devToolsCard.setVisibility(dev ? View.VISIBLE : View.GONE);
        if (dev) {
            DebugLog.loadAsync(requireContext(), null);
            refreshLastCrashSection();
        }
    }

    private void showFeedbackMethodDialog() {
        View view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_feedback_methods, null, false);
        TextView subtitle = view.findViewById(R.id.tvFeedbackDialogSubtitle);
        MaterialButton messengerBtn = view.findViewById(R.id.btnFeedbackMessenger);
        MaterialButton instagramBtn = view.findViewById(R.id.btnFeedbackInstagram);
        MaterialButton emailBtn = view.findViewById(R.id.btnFeedbackEmail);

        subtitle.setText(LanguageManager.text(
                requireContext(),
                "Choose how you would like to send feedback to the developer.",
                "Developer-কে Feedback পাঠাতে একটি মাধ্যম বেছে নাও।"
        ));
        messengerBtn.setText(LanguageManager.text(requireContext(), "Messenger", "মেসেঞ্জার (Messenger)"));
        instagramBtn.setText(LanguageManager.text(requireContext(), "Instagram", "ইনস্টাগ্রাম (Instagram)"));
        emailBtn.setText(LanguageManager.text(requireContext(), "Email", "ইমেইল (Email)"));

        ThemePaletteManager.applyNeutralOutline(messengerBtn, 14);
        ThemePaletteManager.applyNeutralOutline(instagramBtn, 14);
        ThemePaletteManager.applyAccentBackground(emailBtn, 14);
        emailBtn.setTextColor(Color.WHITE);

        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_PorteBo_Dialog)
                .setTitle(LanguageManager.text(requireContext(), "Send feedback", "Feedback পাঠাও"))
                .setView(view)
                .setNegativeButton(LanguageManager.text(requireContext(), "Cancel", "বাতিল"), null)
                .create();
        AnimUtils.attachPress(messengerBtn, instagramBtn, emailBtn);

        messengerBtn.setOnClickListener(v -> {
            dialog.dismiss();
            openMessenger();
        });
        instagramBtn.setOnClickListener(v -> {
            dialog.dismiss();
            openInstagram();
        });
        emailBtn.setOnClickListener(v -> {
            dialog.dismiss();
            openFeedbackEmail();
        });

        ThemePaletteManager.styleDialog(dialog, requireContext());
        dialog.show();
    }

    private void openMessenger() {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(AppConfig.MESSENGER_URL));
            startActivity(intent);
            return;
        } catch (Exception ignored) { }
        copyToClipboard("Messenger", AppConfig.MESSENGER_URL, AppConfig.MESSENGER_URL + " copied.");
    }

    private void openFeedbackEmail() {
        String subject = "Porte Bo! Feedback (v" + UpdateManager.getCurrentVersionName(requireContext()) + ")";
        try {
            Intent intent = new Intent(Intent.ACTION_SENDTO);
            intent.setData(Uri.parse("mailto:" + AppConfig.FEEDBACK_EMAIL + "?subject=" + Uri.encode(subject)));
            startActivity(intent);
            return;
        } catch (Exception ignored) { }
        try {
            Intent fallback = new Intent(Intent.ACTION_SEND);
            fallback.setType("message/rfc822");
            fallback.putExtra(Intent.EXTRA_EMAIL, new String[]{AppConfig.FEEDBACK_EMAIL});
            fallback.putExtra(Intent.EXTRA_SUBJECT, subject);
            startActivity(Intent.createChooser(fallback, LanguageManager.text(requireContext(), "Send email", "ইমেইল পাঠাও")));
            return;
        } catch (Exception ignored) { }
        copyToClipboard("Email", AppConfig.FEEDBACK_EMAIL, AppConfig.FEEDBACK_EMAIL + " copied.");
    }

    private boolean copyToClipboardSilent(String label, String value) {
        try {
            ClipboardManager c = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
            if (c != null) {
                c.setPrimaryClip(ClipData.newPlainText(label, value));
                return true;
            }
        } catch (Exception ignored) { }
        return false;
    }

    private void copyToClipboard(String label, String value, String toastText) {
        if (copyToClipboardSilent(label, value)) {
            Toast.makeText(requireContext(), toastText, Toast.LENGTH_SHORT).show();
        }
    }

    private void tapVersion() {
        if (PrefsManager.isDevModeEnabled()) return;
        long now = System.currentTimeMillis();
        if (now - firstTapMs > 5000L) {
            versionTapCount = 0;
            firstTapMs = now;
        }
        versionTapCount++;
        if (versionTapCount >= 3 && versionTapCount < 7) {
            int left = 7 - versionTapCount;
            Toast.makeText(
                    requireContext(),
                    LanguageManager.text(
                            requireContext(),
                            left + " more taps to unlock Developer Tools.",
                            "Dev টুলস খুলতে আর " + BengaliDateFormat.toBengaliDigits(String.valueOf(left)) + " বার ট্যাপ করো।"
                    ),
                    Toast.LENGTH_SHORT
            ).show();
        }
        if (versionTapCount >= 7) {
            versionTapCount = 0;
            PrefsManager.setDevModeEnabled(true);
            refreshDevVisibility();
            Toast.makeText(
                    requireContext(),
                    LanguageManager.text(requireContext(), "Developer tools unlocked.", "Developer টুলস চালু হয়েছে।"),
                    Toast.LENGTH_SHORT
            ).show();
        }
    }

    private void showUpdateDialog(String version, String notes) {
        boolean bn = LanguageManager.BANGLA.equals(LanguageManager.getLanguage(requireContext()));
        View view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_update_available, null, false);
        TextView tvTitle = view.findViewById(R.id.tvUpdateTitle);
        TextView tvVersion = view.findViewById(R.id.tvUpdateVersion);
        TextView tvCurrent = view.findViewById(R.id.tvUpdateCurrentVersion);
        TextView tvNotesLabel = view.findViewById(R.id.tvUpdateNotesLabel);
        TextView tvNotes = view.findViewById(R.id.tvUpdateNotes);
        TextView tvStatus = view.findViewById(R.id.tvUpdateStatus);
        ProgressBar pb = view.findViewById(R.id.pbUpdateProgress);
        MaterialButton btnLater = view.findViewById(R.id.btnUpdateLater);
        MaterialButton btnDownload = view.findViewById(R.id.btnUpdateDownload);
        MaterialButton btnOpenRelease = view.findViewById(R.id.btnUpdateOpenReleasePage);

        tvTitle.setText(LanguageManager.text(requireContext(), "New version available", "নতুন Version পাওয়া গেছে"));
        String verText = (version != null && (version.startsWith("v") || version.startsWith("V")))
                ? version
                : "v" + version;
        tvVersion.setText(verText);
        ThemePaletteManager.applyAccentBackground(tvVersion, 999);
        tvVersion.setTextColor(Color.WHITE);
        String currentVer = BengaliDateFormat.digits(requireContext(), UpdateManager.getCurrentVersionName(requireContext()));
        tvCurrent.setText(LanguageManager.text(requireContext(), "Current version: ", "বর্তমান ভার্সন: ") + currentVer);
        tvNotesLabel.setText(LanguageManager.text(requireContext(), "Release notes", "নতুন যা আছে"));
        tvNotes.setText(notes == null || notes.trim().isEmpty()
                ? LanguageManager.text(requireContext(), "Improvements and fixes included in this update.", "এই আপডেটে নতুন উন্নতি যোগ করা হয়েছে।")
                : notes.trim());
        btnLater.setText(LanguageManager.text(requireContext(), "Later", "পরে"));
        btnDownload.setText(LanguageManager.text(requireContext(), "Download & install", "Download ও Install"));
        btnOpenRelease.setText(getString(R.string.btn_open_release_page));
        ThemePaletteManager.applyNeutralOutline(btnLater, 14);
        ThemePaletteManager.applyAccentBackground(btnDownload, 14);
        ThemePaletteManager.applyNeutralOutline(btnOpenRelease, 14);

        int accent = ThemePaletteManager.resolvePrimaryColor(requireContext());
        pb.setProgressTintList(ColorStateList.valueOf(accent));
        pb.setIndeterminateTintList(ColorStateList.valueOf(accent));

        AlertDialog dialog = new AlertDialog.Builder(requireContext()).setView(view).create();
        AnimUtils.attachPress(btnLater, btnDownload, btnOpenRelease);
        btnLater.setOnClickListener(v -> dialog.dismiss());
        btnOpenRelease.setOnClickListener(v -> UpdateManager.openReleasePage(requireContext()));
        btnDownload.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    && ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(
                        requireActivity(),
                        new String[]{Manifest.permission.POST_NOTIFICATIONS},
                        REQ_POST_NOTIFICATIONS
                );
            }
            btnDownload.setEnabled(false);
            btnDownload.setText(bn ? "ডাউনলোড হচ্ছে…" : "Downloading…");
            tvStatus.setVisibility(View.VISIBLE);
            tvStatus.setText(bn ? "ডাউনলোড শুরু হচ্ছে…" : "Starting download…");
            pb.setVisibility(View.VISIBLE);
            pb.setIndeterminate(true);
            final WeakReference<SettingsFragment> fragRef = new WeakReference<>(this);
            final WeakReference<AlertDialog> dialogRef = new WeakReference<>(dialog);
            final WeakReference<TextView> statusRef = new WeakReference<>(tvStatus);
            final WeakReference<ProgressBar> pbRef = new WeakReference<>(pb);
            final WeakReference<MaterialButton> btnRef = new WeakReference<>(btnDownload);
            UpdateManager.downloadAndInstall(
                    requireActivity(),
                    null,
                    (percent, stage, eta) -> {
                        SettingsFragment frag = fragRef.get();
                        AlertDialog d = dialogRef.get();
                        TextView st = statusRef.get();
                        ProgressBar bar = pbRef.get();
                        Activity act = frag != null ? frag.getActivity() : null;
                        if (frag == null || !frag.isAdded() || act == null || act.isFinishing() || act.isDestroyed()
                                || d == null || !d.isShowing() || st == null || bar == null) {
                            return;
                        }
                        String statusLine = (eta != null && !eta.trim().isEmpty())
                                ? (stage + " · " + eta)
                                : stage;
                        st.setText(statusLine);
                        if (percent > 0) {
                            if (bar.isIndeterminate()) {
                                bar.setIndeterminate(false);
                                bar.setMax(100);
                                bar.setProgress(0);
                            }
                            AnimUtils.animateProgress(bar, Math.min(100, percent), UPDATE_PROGRESS_ANIM_MS, true);
                        } else {
                            AnimUtils.cancelProgressAnimation(bar);
                            bar.setIndeterminate(true);
                        }
                    },
                    (ok, msg, url) -> {
                        SettingsFragment frag = fragRef.get();
                        AlertDialog d = dialogRef.get();
                        TextView st = statusRef.get();
                        ProgressBar bar = pbRef.get();
                        MaterialButton btn = btnRef.get();
                        Activity act = frag != null ? frag.getActivity() : null;
                        if (frag == null || !frag.isAdded() || act == null || act.isFinishing() || act.isDestroyed()) {
                            return;
                        }
                        if (ok) {
                            AnimUtils.cancelProgressAnimation(bar);
                            if (d != null && d.isShowing()) {
                                d.dismiss();
                            }
                            Toast.makeText(act.getApplicationContext(), msg, Toast.LENGTH_LONG).show();
                        } else {
                            if (btn != null) {
                                btn.setEnabled(true);
                                btn.setText(bn ? "আবার চেষ্টা করো" : "Try again");
                            }
                            if (bar != null) {
                                AnimUtils.cancelProgressAnimation(bar);
                                bar.setVisibility(View.GONE);
                            }
                            if (st != null) {
                                st.setText(msg);
                            }
                        }
                    }
            );
        });
        dialog.setOnDismissListener(d -> AnimUtils.cancelProgressAnimation(pb));
        ThemePaletteManager.styleDialog(dialog, requireContext());
        dialog.show();
    }

    private void showDebugLogDialog() {
        View view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_debug_log, null, false);
        TextView metaTv = view.findViewById(R.id.tvDebugLogMeta);
        TextView verboseLabel = view.findViewById(R.id.tvDebugVerboseLabel);
        SwitchCompat verboseSwitch = view.findViewById(R.id.switchDebugVerbose);
        ScrollView scroll = view.findViewById(R.id.scrollDebugLog);
        TextView text = view.findViewById(R.id.tvDebugLogContent);
        MaterialButton copy = view.findViewById(R.id.btnDebugCopy);
        MaterialButton share = view.findViewById(R.id.btnDebugShare);
        MaterialButton clear = view.findViewById(R.id.btnDebugClear);

        verboseLabel.setText(R.string.debug_log_verbose);
        copy.setText(R.string.debug_log_btn_copy);
        share.setText(R.string.debug_log_btn_share);
        clear.setText(R.string.debug_log_btn_clear);
        ThemePaletteManager.applyAccentBackground(copy, 12);
        ThemePaletteManager.applyNeutralOutline(share, 12);
        ThemePaletteManager.applyNeutralOutline(clear, 12);
        AnimUtils.attachPress(copy, share, clear);

        int accent = ThemePaletteManager.resolvePrimaryColor(requireContext());
        int offThumb = ContextCompat.getColor(requireContext(), R.color.text_secondary);
        int offTrack = ContextCompat.getColor(requireContext(), R.color.border_card);
        int onTrack = ColorUtils.setAlphaComponent(accent, 110);
        verboseSwitch.setChecked(true);
        AnimUtils.animateSwitchColors(verboseSwitch, true, offThumb, accent, offTrack, onTrack, false);

        final String[] currentText = {""};
        final boolean[] scrolledToBottom = {false};

        Runnable render = () -> {
            if (!isAdded()) return;
            boolean verbose = verboseSwitch.isChecked();
            List<String> shown = DebugLog.getLines(verbose);
            int total = DebugLog.totalLineCount();
            int shownCount = shown.size();
            boolean hasShown = shownCount > 0;
            currentText[0] = hasShown ? DebugLog.joinLines(shown) : "";

            setPermEnabled(copy, hasShown);
            setPermEnabled(share, hasShown);
            setPermEnabled(clear, total > 0);

            if (!hasShown) {
                text.setText(total > 0 && !verbose
                        ? getString(R.string.debug_log_empty_filtered, total)
                        : (!DebugLog.isDiskLoaded()
                            ? getString(R.string.debug_log_loading)
                            : getString(R.string.debug_log_empty)));
                metaTv.setText(getString(R.string.debug_log_lines_count,
                        BengaliDateFormat.digits(requireContext(), "0")));
            } else {
                text.setText(currentText[0]);
                String countPart = verbose
                        ? getString(R.string.debug_log_lines_count,
                                BengaliDateFormat.digits(requireContext(), String.valueOf(shownCount)))
                        : getString(R.string.debug_log_lines_filtered,
                                BengaliDateFormat.digits(requireContext(), String.valueOf(shownCount)),
                                BengaliDateFormat.digits(requireContext(), String.valueOf(total)));
                String firstTime = DebugLog.extractDisplayTime(shown.get(0));
                String lastTime = DebugLog.extractDisplayTime(shown.get(shownCount - 1));
                if (!firstTime.isEmpty() && !lastTime.isEmpty()) {
                    String range = firstTime.equals(lastTime) ? firstTime : (firstTime + " – " + lastTime);
                    metaTv.setText(getString(R.string.debug_log_meta_single, countPart, range));
                } else {
                    metaTv.setText(countPart);
                }
                if (!scrolledToBottom[0]) {
                    scrolledToBottom[0] = true;
                    scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
                }
            }
        };

        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_PorteBo_Dialog)
                .setTitle(R.string.debug_log_title)
                .setView(view)
                .setNegativeButton(R.string.debug_log_btn_close, null)
                .create();

        verboseSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            AnimUtils.animateSwitchColors(
                    verboseSwitch,
                    isChecked,
                    offThumb,
                    accent,
                    offTrack,
                    onTrack,
                    AnimUtils.areAnimationsEnabled(requireContext())
            );
            scrolledToBottom[0] = false;
            render.run();
        });

        copy.setOnClickListener(v -> {
            if (TextUtils.isEmpty(currentText[0])) return;
            ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null) return;
            try {
                cm.setPrimaryClip(ClipData.newPlainText("Debug log", currentText[0]));
            } catch (RuntimeException ex) {
                cm.setPrimaryClip(ClipData.newPlainText("Debug log", trimTailToChars(currentText[0], 150_000)));
            }
            AnimUtils.showButtonSuccess(copy, R.string.btn_copied);
        });

        share.setOnClickListener(v -> shareDebugLog(currentText[0]));

        clear.setOnClickListener(v -> {
            DebugLog.clear(requireContext());
            scrolledToBottom[0] = false;
            render.run();
            AnimUtils.showButtonSuccess(clear, R.string.btn_cleared);
        });

        render.run();
        DebugLog.loadAsync(requireContext(), () -> {
            if (isAdded() && dialog.isShowing()) {
                scrolledToBottom[0] = false;
                render.run();
            }
        });

        ThemePaletteManager.styleDialog(dialog, requireContext());
        dialog.show();
    }

    private void shareDebugLog(String logText) {
        if (!isAdded() || TextUtils.isEmpty(logText)) return;
        String payload = logText.length() > 120_000 ? trimTailToChars(logText, 120_000) : logText;
        try {
            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("text/plain");
            shareIntent.putExtra(Intent.EXTRA_SUBJECT, getString(R.string.debug_log_share_subject));
            shareIntent.putExtra(Intent.EXTRA_TEXT, payload);
            startActivity(Intent.createChooser(shareIntent, getString(R.string.debug_log_share_chooser_title)));
        } catch (Exception e) {
            Toast.makeText(requireContext(), R.string.debug_log_toast_no_share_app, Toast.LENGTH_SHORT).show();
        }
    }

    private static String trimTailToChars(String text, int maxChars) {
        if (text == null || text.length() <= maxChars) return text;
        int start = Math.max(0, text.length() - maxChars);
        int nl = text.indexOf('\n', start);
        if (nl >= 0 && nl + 1 < text.length()) {
            start = nl + 1;
        }
        return text.substring(start);
    }

    private void openSettingsIntent(Intent intent) {
        try {
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(
                    requireContext(),
                    LanguageManager.text(requireContext(), "Could not open settings.", "সেটিংস খোলা যায়নি।"),
                    Toast.LENGTH_SHORT
            ).show();
        }
    }

    private void openInstagram() {
        String url = "https://www.instagram.com/" + AppConfig.INSTAGRAM_USERNAME + "/";
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            startActivity(i);
            return;
        } catch (Exception ignored) { }
        copyToClipboard("Instagram", "@" + AppConfig.INSTAGRAM_USERNAME, "@" + AppConfig.INSTAGRAM_USERNAME + " copied.");
    }

    @Override
    public void onResume() {
        super.onResume();
        if (restrictedSettingsDialog != null && restrictedSettingsDialog.isShowing()
                && (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || isAccessibilityEnabled())) {
            restrictedSettingsDialog.dismiss();
            restrictedSettingsDialog = null;
        }
        if (skipNextResumeRefresh) {
            skipNextResumeRefresh = false;
            return;
        }
        applyBrandingAndCopy();
        loadWarningInputs();
        refreshPermissionStatus();
        refreshAccess();
        refreshDevVisibility();
    }

    @Override
    public void onPause() {
        super.onPause();
        if (getContext() != null) {
            DebugLog.flushAsync(getContext());
        }
    }

    @Override
    public void onDestroyView() {
        AnimUtils.cancelSectionAnimation(messagesExpandedLayout);
        AnimUtils.cancelSectionAnimation(aboutExpandedLayout);
        scrollContent = null;
        if (messagesChevron != null) {
            messagesChevron.animate().cancel();
        }
        if (aboutChevron != null) {
            aboutChevron.animate().cancel();
        }
        if (restrictedSettingsDialog != null && restrictedSettingsDialog.isShowing()) {
            restrictedSettingsDialog.dismiss();
        }
        restrictedSettingsDialog = null;
        super.onDestroyView();
    }
}