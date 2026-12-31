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
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.graphics.ColorUtils;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.sakib.portebo.AppConfig;
import com.sakib.portebo.R;
import com.sakib.portebo.data.AppCategories;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.data.UsageRepository;
import com.sakib.portebo.overlay.DebugLog;
import com.sakib.portebo.security.ParentControlManager;
import com.sakib.portebo.service.AppMonitorService;
import com.sakib.portebo.update.UpdateManager;
import com.sakib.portebo.util.AccessibilityStatus;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.AppToast;
import com.sakib.portebo.util.BengaliDateFormat;
import com.sakib.portebo.util.CrashLogger;
import com.sakib.portebo.util.NotificationMuteHelper;
import com.sakib.portebo.util.UsageAccess;
import com.sakib.portebo.util.SuccessSnackbar;
import java.io.File;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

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
    private MaterialButton devDebugBtn, devUsageAccuracyBtn, devAppCategoriesBtn, devPaletteReportBtn, devTryPaletteBtn, crashCopyBtn, crashShareBtn, crashClearBtn, devSimulateCrashBtn, devLogoutBtn;
    private MaterialButton sendFeedbackBtn, privacyPolicyBtn, collapseAboutBtn, checkUpdatesBtn, showGettingStartedBtn;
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
    private AnimUtils.ScrollRevealHelper scrollRevealHelper;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        long t0 = SystemClock.elapsedRealtime();
        firstDrawLogged = false;
        View v = inflater.inflate(R.layout.fragment_settings, container, false);
        scrollContent = (v instanceof NestedScrollView && ((NestedScrollView) v).getChildCount() > 0 && ((NestedScrollView) v).getChildAt(0) instanceof ViewGroup)
                ? (ViewGroup) ((NestedScrollView) v).getChildAt(0)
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
                devDebugBtn, devUsageAccuracyBtn, devAppCategoriesBtn, devPaletteReportBtn, devTryPaletteBtn, crashCopyBtn, crashShareBtn, crashClearBtn, devSimulateCrashBtn, devLogoutBtn,
                collapseAboutBtn, sendFeedbackBtn, privacyPolicyBtn, checkUpdatesBtn, showGettingStartedBtn, versionPill, footerInstagram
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
        if (view instanceof NestedScrollView) {
            scrollRevealHelper = AnimUtils.ScrollRevealHelper.attach((NestedScrollView) view);
        }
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
        devUsageAccuracyBtn = v.findViewById(R.id.btnDevUsageAccuracy);
        devAppCategoriesBtn = v.findViewById(R.id.btnDevAppCategories);
        devPaletteReportBtn = v.findViewById(R.id.btnDevPaletteReport);
        devTryPaletteBtn = v.findViewById(R.id.btnDevTryPalette);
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
        privacyPolicyBtn = v.findViewById(R.id.btnPrivacyPolicy);
        collapseAboutBtn = v.findViewById(R.id.btnCollapseAbout);
        checkUpdatesBtn = v.findViewById(R.id.btnCheckUpdates);
        showGettingStartedBtn = v.findViewById(R.id.btnShowGettingStarted);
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
            if (next) {
                PrefsManager.markEyeComfortUsed(requireContext());
            }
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
            eyeComfortBtn.setColorFilter(ThemeColors.get(requireContext(), R.color.text_secondary));
        }
        eyeComfortBtn.setContentDescription(getString(
                enabled ? R.string.a11y_eye_comfort_on : R.string.a11y_eye_comfort_off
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
                    ((MainActivity) getActivity()).recreateWithReveal(themeToggle, () -> {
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
        recreateHostingWithCrossfade();
    }

    private void setupColorPicker() {
        chooseColorBtn.setOnClickListener(v -> {
            if (themeSwitching || languageSwitching) return;
            ColorPickerDialog.show(requireContext(), () -> {
                if (themeSwitching || !isAdded()) return;
                themeSwitching = true;
                recreateHostingWithReveal(chooseColorBtn);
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
        recreateHostingWithReveal(null);
    }

    private void recreateHostingWithReveal(@Nullable View originView) {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).recreateWithReveal(originView, null);
        } else if (isAdded()) {
            requireActivity().recreate();
        }
    }

    private void recreateHostingWithCrossfade() {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).recreateWithCrossfade(null);
        } else if (isAdded()) {
            requireActivity().recreate();
        }
    }

    private void setupPermissions() {
        allowAccessibilityBtn.setOnClickListener(v -> {
            if (!ParentControlManager.requireEditAccess(requireContext())) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                AccessibilityStatus.State state = AccessibilityStatus.check(requireContext());
                if (state == AccessibilityStatus.State.DISABLED) {
                    if (restrictedSettingsDialog != null && restrictedSettingsDialog.isShowing()) {
                        DebugLog.add("POPUP suppressed reason=already_showing src=SettingsFragment.btn");
                        return;
                    }
                    restrictedSettingsDialog = showRestrictedSettingsDialog(requireContext(), null);
                    return;
                }
                if (state == AccessibilityStatus.State.STARTING) {
                    DebugLog.add("POPUP suppressed reason=acc_starting src=SettingsFragment.btn");
                    openSettingsIntent(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    return;
                }
            }
            DebugLog.add("POPUP suppressed reason=acc_enabled_or_pre33 src=SettingsFragment.btn");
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
        if (greyWarningInput != null) greyWarningInput.setSaveEnabled(false);
        if (blackWarningInput != null) blackWarningInput.setSaveEnabled(false);
        if (doomscrollInput != null) doomscrollInput.setSaveEnabled(false);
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
                    String text = greyWarningInput.getText() != null ? greyWarningInput.getText().toString() : "";
                    PrefsManager.saveGreylistWarning(text);
                    greyWarningInput.clearFocus();
                }
                if (blackWarningInput != null) {
                    String text = blackWarningInput.getText() != null ? blackWarningInput.getText().toString() : "";
                    PrefsManager.saveBlacklistWarning(text);
                    blackWarningInput.clearFocus();
                }
                if (doomscrollInput != null) {
                    String text = doomscrollInput.getText() != null ? doomscrollInput.getText().toString() : "";
                    PrefsManager.saveDoomscrollQuestion(text);
                    doomscrollInput.clearFocus();
                }
                loadWarningInputs();
                AppToast.success(v, getString(R.string.settings_warnings_saved));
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
        if (devUsageAccuracyBtn != null) {
            devUsageAccuracyBtn.setOnClickListener(v -> showUsageAccuracyReportDialog());
        }
        if (devAppCategoriesBtn != null) {
            devAppCategoriesBtn.setOnClickListener(v -> showAppCategoriesReportDialog());
        }
        if (devPaletteReportBtn != null) {
            devPaletteReportBtn.setOnClickListener(v -> showPaletteReportDialog());
        }
        if (devTryPaletteBtn != null) {
            devTryPaletteBtn.setOnClickListener(v -> showTryPaletteDialog());
        }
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
            AppToast.info(v, getString(R.string.settings_dev_exited));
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
            AppToast.error(requireActivity(), getString(R.string.crash_toast_no_share_app));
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
        if (privacyPolicyBtn != null) {
            privacyPolicyBtn.setOnClickListener(v -> openPrivacyActivity());
        }
        if (showGettingStartedBtn != null) {
            showGettingStartedBtn.setOnClickListener(v -> {
                PrefsManager.resetGettingStarted(requireContext());
                AnimUtils.showButtonSuccess(showGettingStartedBtn, 0);
                AppToast.success(getView(), getString(R.string.settings_show_getting_started_toast));
            });
        }
    }

    private void openPrivacyActivity() {
        if (!isAdded()) return;
        Intent intent = new Intent(requireContext(), PrivacyActivity.class);
        intent.putExtra(PrivacyActivity.EXTRA_REQUIRE_CONSENT, false);
        startActivity(intent);
        if (!AnimUtils.areAnimationsEnabled(requireContext())) {
            Activity act = getActivity();
            if (act != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    act.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, 0, 0);
                } else {
                    act.overridePendingTransition(0, 0);
                }
            }
        }
    }

    private void updateChevronContentDescription(@Nullable ImageView chevron, boolean expanded) {
        if (chevron == null || !isAdded()) return;
        chevron.setContentDescription(getString(expanded ? R.string.btn_collapse : R.string.a11y_expand));
    }

    private void setupUpdateCheck() {
        checkUpdatesBtn.setOnClickListener(v -> {
            checkUpdatesBtn.setEnabled(false);
            checkUpdatesBtn.setText(R.string.update_checking);
            UpdateManager.checkForUpdate(requireContext(), (hasUpdate, latestVersion, releaseNotes) -> {
                if (!isAdded()) return;
                checkUpdatesBtn.setEnabled(true);
                checkUpdatesBtn.setText(R.string.settings_btn_check_updates);
                if (hasUpdate) {
                    showUpdateDialog(latestVersion, releaseNotes);
                } else {
                    String checkError = UpdateManager.getLastCheckError();
                    if (checkError != null && !checkError.isEmpty()) {
                        String failureMessage = ("http_403".equals(checkError) || "http_429".equals(checkError))
                                ? getString(R.string.update_check_failed_rate_limit)
                                : getString(R.string.update_check_failed_connection);
                        AppToast.error(requireActivity(), failureMessage);
                    } else {
                        String upToDateMsg = getString(R.string.update_already_latest);
                        View anchor = getView();
                        if (anchor != null) {
                            SuccessSnackbar.show(anchor, upToDateMsg);
                        } else {
                            AppToast.success(getActivity(), upToDateMsg);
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
        if (devUsageAccuracyBtn != null) {
            ThemePaletteManager.applyNeutralOutline(devUsageAccuracyBtn, 14);
        }
        if (devAppCategoriesBtn != null) {
            ThemePaletteManager.applyNeutralOutline(devAppCategoriesBtn, 14);
        }
        if (devPaletteReportBtn != null) {
            ThemePaletteManager.applyNeutralOutline(devPaletteReportBtn, 14);
        }
        if (devTryPaletteBtn != null) {
            ThemePaletteManager.applyNeutralOutline(devTryPaletteBtn, 14);
        }
        ThemePaletteManager.applyAccentBackground(crashCopyBtn, 12);
        ThemePaletteManager.applyNeutralOutline(crashShareBtn, 12);
        ThemePaletteManager.applyNeutralOutline(crashClearBtn, 12);
        ThemePaletteManager.applyAccentBackground(sendFeedbackBtn, 12);
        if (privacyPolicyBtn != null) {
            ThemePaletteManager.applyNeutralOutline(privacyPolicyBtn, 12);
        }
        ThemePaletteManager.applyNeutralOutline(collapseAboutBtn, 12);
        ThemePaletteManager.applyAccentBackground(checkUpdatesBtn, 14);
        if (showGettingStartedBtn != null) {
            ThemePaletteManager.applyNeutralOutline(showGettingStartedBtn, 14);
        }
        ThemePaletteManager.applyAccentText(versionPill, footerInstagram);

        settingsTitle.setText(R.string.settings_title);
        settingsSubtitle.setText(R.string.settings_subtitle);
        themeDesc.setText(R.string.settings_theme_desc);
        langDesc.setText(R.string.settings_language_desc);
        banglaBtn.setText(R.string.lang_bangla);
        appColorTitle.setText(R.string.settings_app_color_title);
        appColorDesc.setText(R.string.settings_app_color_desc);
        chooseColorBtn.setText(R.string.color_picker_title);
        permTitle.setText(R.string.settings_permissions_title);
        permDesc.setText(R.string.settings_permissions_desc);
        permLockedBadge.setText(R.string.settings_locked_badge);
        mutePermLabel.setText(R.string.perm_mute_notifications);

        if (messagesTitle != null) {
            messagesTitle.setText(R.string.settings_messages_title);
        }
        if (messagesSubtitle != null) {
            messagesSubtitle.setText(R.string.settings_messages_subtitle);
        }
        if (messagesLockedBadge != null) {
            messagesLockedBadge.setText(R.string.settings_locked_badge);
        }
        if (greyWarningLabel != null) {
            greyWarningLabel.setText(R.string.settings_time_up_message_label);
        }
        if (blackWarningLabel != null) {
            blackWarningLabel.setText(R.string.settings_block_message_label);
        }
        if (doomscrollLabel != null) {
            doomscrollLabel.setText(R.string.settings_checkin_prompt_label);
        }
        if (greyWarningInput != null) {
            greyWarningInput.setHint(R.string.settings_time_up_message_label);
        }
        if (blackWarningInput != null) {
            blackWarningInput.setHint(R.string.settings_block_message_label);
        }
        if (doomscrollInput != null) {
            doomscrollInput.setHint(R.string.settings_checkin_prompt_hint);
        }
        if (saveWarningsBtn != null) {
            saveWarningsBtn.setText(R.string.settings_btn_save_messages);
        }

        devToolsTitle.setText(R.string.settings_dev_tools_title);
        devDebugBtn.setText(R.string.debug_log_title);
        if (devUsageAccuracyBtn != null) {
            devUsageAccuracyBtn.setText(R.string.usage_accuracy_btn);
        }
        if (devAppCategoriesBtn != null) {
            devAppCategoriesBtn.setText(R.string.app_categories_report_btn);
        }
        if (devPaletteReportBtn != null) {
            devPaletteReportBtn.setText(R.string.palette_report_btn);
        }
        if (devTryPaletteBtn != null) {
            devTryPaletteBtn.setText(R.string.try_palette_btn);
        }
        lastCrashTitle.setText(R.string.crash_last_section_title);
        crashCopyBtn.setText(R.string.crash_btn_copy);
        crashShareBtn.setText(R.string.crash_btn_share);
        crashClearBtn.setText(R.string.crash_btn_clear);
        devSimulateCrashBtn.setText(R.string.crash_btn_simulate);
        devLogoutBtn.setText(R.string.settings_dev_logout);

        aboutTitle.setText(R.string.settings_about_title);
        aboutSubtitle.setText(R.string.settings_about_subtitle);
        versionPill.setText(getString(
                R.string.settings_version_format,
                BengaliDateFormat.digits(requireContext(), UpdateManager.getCurrentVersionName(requireContext()))
        ));
        guideWhiteTitle.setText(R.string.guide_whitelist_title);
        guideWhiteDesc.setText(R.string.guide_whitelist_desc);
        guideGreyTitle.setText(R.string.guide_greylist_title);
        guideGreyDesc.setText(R.string.guide_greylist_desc);
        guideBlackTitle.setText(R.string.guide_blacklist_title);
        guideBlackDesc.setText(R.string.guide_blacklist_desc);
        sendFeedbackBtn.setText(R.string.settings_btn_send_feedback);
        if (privacyPolicyBtn != null) {
            privacyPolicyBtn.setText(R.string.privacy_settings_button);
        }
        collapseAboutBtn.setText(R.string.btn_collapse);
        checkUpdatesBtn.setText(R.string.settings_btn_check_updates);
        if (showGettingStartedBtn != null) {
            showGettingStartedBtn.setText(R.string.settings_show_getting_started);
        }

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
            if (!ThemePaletteManager.isPaletteActive(button.getContext())) {
                button.setTextColor(0xFFFFFFFF);
            }
            button.setAlpha(1f);
        } else {
            ThemePaletteManager.applyNeutralOutline(button, 14);
            button.setTextColor(ThemeColors.get(requireContext(), R.color.text_secondary));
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
        statusView.setText(granted ? R.string.perm_status_granted : R.string.perm_status_off);
        if (granted) {
            ThemePaletteManager.applyNeutralOutline(btn, 10);
            btn.setTextColor(ThemeColors.get(requireContext(), R.color.text_primary));
            btn.setText(R.string.perm_btn_manage);
        } else {
            ThemePaletteManager.applyAccentBackground(btn, 10);
            if (!ThemePaletteManager.isPaletteActive(btn.getContext())) {
                btn.setTextColor(0xFFFFFFFF);
            }
            btn.setText(R.string.perm_btn_allow);
        }
    }

    private boolean isAccessibilityEnabled() {
        return isAccessibilityEnabled(requireContext());
    }

    public static boolean isAccessibilityEnabled(Context context) {
        return AccessibilityStatus.isEnabled(context);
    }

    @Nullable
    public static AlertDialog showRestrictedSettingsDialog(Context context, @Nullable Runnable onUserDismiss) {
        if (context == null) {
            DebugLog.add("POPUP suppressed reason=null_context src=showRestrictedSettingsDialog");
            return null;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            DebugLog.add("POPUP suppressed reason=pre_api33 src=showRestrictedSettingsDialog");
            return null;
        }
        AccessibilityStatus.State state = AccessibilityStatus.check(context);
        if (state == AccessibilityStatus.State.ENABLED) {
            DebugLog.add("POPUP suppressed reason=acc_enabled src=showRestrictedSettingsDialog");
            return null;
        }
        if (state == AccessibilityStatus.State.STARTING) {
            DebugLog.add("POPUP suppressed reason=acc_starting src=showRestrictedSettingsDialog");
            return null;
        }
        int pad = ThemePaletteManager.dpToPx(context, 20);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(context);
        title.setText(R.string.restricted_settings_title);
        title.setTextColor(ThemeColors.get(context, R.color.text_primary));
        title.setTextSize(18f);
        title.setTypeface(null, Typeface.BOLD);
        root.addView(title);

        TextView message = new TextView(context);
        message.setText(R.string.restricted_settings_message);
        message.setTextColor(ThemeColors.get(context, R.color.text_secondary));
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
        appInfoBtn.setText(R.string.restricted_settings_btn_app_info);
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
        accBtn.setText(R.string.restricted_settings_btn_acc);
        ThemePaletteManager.applyAccentOutline(accBtn, 1, 14);
        LinearLayout.LayoutParams accLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ThemePaletteManager.dpToPx(context, 44)
        );
        accLp.topMargin = ThemePaletteManager.dpToPx(context, 10);
        root.addView(accBtn, accLp);

        MaterialButton closeBtn = new MaterialButton(context);
        closeBtn.setAllCaps(false);
        closeBtn.setText(R.string.tiers_reminder_btn_later);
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
        DebugLog.add("POPUP shown reason=acc_disabled src=showRestrictedSettingsDialog"
                + " instanceReady=" + AppMonitorService.isInstanceReady());
        return dialog;
    }

    @Nullable
    public static AlertDialog showAccessibilityStartTimeoutDialog(Context context, @Nullable Runnable onUserDismiss) {
        if (context == null) {
            DebugLog.add("POPUP suppressed reason=null_context src=showStartTimeoutDialog");
            return null;
        }
        AccessibilityStatus.State state = AccessibilityStatus.check(context);
        if (state == AccessibilityStatus.State.ENABLED) {
            DebugLog.add("POPUP suppressed reason=acc_enabled src=showStartTimeoutDialog");
            return null;
        }

        int pad = ThemePaletteManager.dpToPx(context, 20);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(context);
        title.setText(R.string.acc_start_timeout_title);
        title.setTextColor(ThemeColors.get(context, R.color.text_primary));
        title.setTextSize(18f);
        title.setTypeface(null, Typeface.BOLD);
        root.addView(title);

        TextView message = new TextView(context);
        message.setText(R.string.acc_start_timeout_message);
        message.setTextColor(ThemeColors.get(context, R.color.text_secondary));
        message.setTextSize(13f);
        message.setLineSpacing(0f, 1.25f);
        LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        msgLp.topMargin = ThemePaletteManager.dpToPx(context, 10);
        root.addView(message, msgLp);

        MaterialButton accBtn = new MaterialButton(context);
        accBtn.setAllCaps(false);
        accBtn.setText(R.string.acc_start_timeout_btn_settings);
        accBtn.setTextColor(Color.WHITE);
        ThemePaletteManager.applyAccentBackground(accBtn, 14);
        LinearLayout.LayoutParams accLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ThemePaletteManager.dpToPx(context, 44)
        );
        accLp.topMargin = ThemePaletteManager.dpToPx(context, 16);
        root.addView(accBtn, accLp);

        MaterialButton closeBtn = new MaterialButton(context);
        closeBtn.setAllCaps(false);
        closeBtn.setText(R.string.tiers_reminder_btn_later);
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
        AnimUtils.attachPress(accBtn, closeBtn);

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
        DebugLog.add("POPUP shown reason=acc_start_timeout src=showStartTimeoutDialog"
                + " instanceReady=" + AppMonitorService.isInstanceReady());
        return dialog;
    }

    private static void launchSettingsExternal(Context context, Intent intent) {
        try {
            if (!(context instanceof Activity)) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            context.startActivity(intent);
        } catch (Exception e) {
            Context localized = LanguageManager.wrap(context);
            AppToast.error(
                    context,
                    AppToast.defaultTitle(localized, AppToast.Type.ERROR),
                    localized.getString(R.string.error_open_settings)
            );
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
            DebugLog.init(requireContext());
            refreshLastCrashSection();
        }
    }

    private void showFeedbackMethodDialog() {
        View view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_feedback_methods, null, false);
        TextView subtitle = view.findViewById(R.id.tvFeedbackDialogSubtitle);
        MaterialButton messengerBtn = view.findViewById(R.id.btnFeedbackMessenger);
        MaterialButton instagramBtn = view.findViewById(R.id.btnFeedbackInstagram);
        MaterialButton emailBtn = view.findViewById(R.id.btnFeedbackEmail);

        subtitle.setText(R.string.feedback_dialog_chooser_subtitle);
        messengerBtn.setText(R.string.feedback_method_messenger);
        instagramBtn.setText(R.string.feedback_method_instagram);
        emailBtn.setText(R.string.feedback_method_email);

        ThemePaletteManager.applyNeutralOutline(messengerBtn, 14);
        ThemePaletteManager.applyNeutralOutline(instagramBtn, 14);
        ThemePaletteManager.applyAccentBackground(emailBtn, 14);
        if (!ThemePaletteManager.isPaletteActive(emailBtn.getContext())) {
            emailBtn.setTextColor(Color.WHITE);
        }

        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_PorteBo_Dialog)
                .setTitle(R.string.settings_btn_send_feedback)
                .setView(view)
                .setNegativeButton(R.string.crash_simulate_dialog_cancel, null)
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
        copyToClipboard("Messenger", AppConfig.MESSENGER_URL,
                getString(R.string.toast_value_copied, AppConfig.MESSENGER_URL));
    }

    private void openFeedbackEmail() {
        String subject = getString(
                R.string.feedback_email_subject,
                UpdateManager.getCurrentVersionName(requireContext())
        );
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
            startActivity(Intent.createChooser(fallback, getString(R.string.feedback_send_email_chooser)));
            return;
        } catch (Exception ignored) { }
        copyToClipboard("Email", AppConfig.FEEDBACK_EMAIL,
                getString(R.string.toast_value_copied, AppConfig.FEEDBACK_EMAIL));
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
            AppToast.success(requireActivity(), toastText);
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
            AppToast.info(
                    requireActivity(),
                    null,
                    getString(
                            R.string.settings_dev_taps_remaining,
                            BengaliDateFormat.digits(requireContext(), String.valueOf(left))
                    )
            );
        }
        if (versionTapCount >= 7) {
            versionTapCount = 0;
            PrefsManager.setDevModeEnabled(true);
            refreshDevVisibility();
            AppToast.success(requireActivity(), getString(R.string.settings_dev_unlocked));
        }
    }

    private void showUpdateDialog(String version, String notes) {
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

        tvTitle.setText(R.string.update_dialog_title);
        String verText = (version != null && (version.startsWith("v") || version.startsWith("V")))
                ? version
                : "v" + version;
        tvVersion.setText(verText);
        ThemePaletteManager.applyAccentBackground(tvVersion, 999);
        if (!ThemePaletteManager.isPaletteActive(tvVersion.getContext())) {
            tvVersion.setTextColor(Color.WHITE);
        }
        String currentVer = BengaliDateFormat.digits(requireContext(), UpdateManager.getCurrentVersionName(requireContext()));
        tvCurrent.setText(getString(R.string.update_current_version_format, currentVer));
        tvNotesLabel.setText(R.string.update_release_notes_label);
        tvNotes.setText(notes == null || notes.trim().isEmpty()
                ? getString(R.string.update_release_notes_fallback)
                : notes.trim());
        btnLater.setText(R.string.tiers_reminder_btn_later);
        btnDownload.setText(R.string.update_btn_download_install);
        btnOpenRelease.setText(R.string.btn_open_release_page);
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
            btnDownload.setText(R.string.update_downloading);
            tvStatus.setVisibility(View.VISIBLE);
            tvStatus.setText(R.string.update_starting_download);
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
                            AppToast.success(act, msg);
                        } else {
                            if (btn != null) {
                                btn.setEnabled(true);
                                btn.setText(R.string.btn_try_again);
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
        EditText searchInput = view.findViewById(R.id.etDebugLogSearch);
        MaterialButton loadEarlierBtn = view.findViewById(R.id.btnDebugLoadEarlier);
        RecyclerView rvLog = view.findViewById(R.id.rvDebugLog);
        TextView emptyTv = view.findViewById(R.id.tvDebugLogEmpty);
        MaterialButton share = view.findViewById(R.id.btnDebugShare);
        MaterialButton clear = view.findViewById(R.id.btnDebugClear);

        verboseLabel.setText(R.string.debug_log_verbose);
        searchInput.setHint(R.string.debug_log_search_hint);
        loadEarlierBtn.setText(getString(
                R.string.debug_log_btn_load_earlier,
                BengaliDateFormat.digits(requireContext(), String.valueOf(DebugLog.PAGE_SIZE))
        ));
        share.setText(R.string.debug_log_btn_share);
        clear.setText(R.string.debug_log_btn_clear);
        ThemePaletteManager.applyNeutralOutline(loadEarlierBtn, 12);
        ThemePaletteManager.applyAccentBackground(share, 12);
        ThemePaletteManager.applyNeutralOutline(clear, 12);
        AnimUtils.attachPress(loadEarlierBtn, share, clear);

        int accent = ThemePaletteManager.resolvePrimaryColor(requireContext());
        int offThumb = ThemeColors.get(requireContext(), R.color.text_secondary);
        int offTrack = ThemeColors.get(requireContext(), R.color.border_card);
        int onTrack = ColorUtils.setAlphaComponent(accent, 110);
        verboseSwitch.setChecked(true);
        AnimUtils.animateSwitchColors(verboseSwitch, true, offThumb, accent, offTrack, onTrack, false);

        LinearLayoutManager layoutManager = new LinearLayoutManager(requireContext());
        DebugLogAdapter logAdapter = new DebugLogAdapter();
        rvLog.setLayoutManager(layoutManager);
        rvLog.setAdapter(logAdapter);

        final int[] currentLimit = {DebugLog.PAGE_SIZE};
        final boolean[] scrollToBottomOnLoad = {true};
        final boolean[] preserveTopAnchorOnLoad = {false};
        final int[] prevCountBeforeLoadEarlier = {0};
        final AtomicInteger latestRequestToken = new AtomicInteger(0);

        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_PorteBo_Dialog)
                .setTitle(R.string.debug_log_title)
                .setView(view)
                .setNegativeButton(R.string.debug_log_btn_close, null)
                .create();

        Runnable loadPage = () -> {
            if (!isAdded() || !dialog.isShowing()) return;
            final boolean verbose = verboseSwitch.isChecked();
            final String query = searchInput.getText() != null ? searchInput.getText().toString().trim() : "";
            final int limit = currentLimit[0];
            final int token = DebugLog.nextQueryToken();
            latestRequestToken.set(token);

            DebugLog.queryPageAsync(requireContext(), verbose, query, limit, token, result -> {
                if (!isAdded() || !dialog.isShowing() || token != latestRequestToken.get()) return;
                int shownCount = result.lines.size();
                boolean hasShown = shownCount > 0;
                logAdapter.submitLines(result.lines);

                setPermEnabled(share, result.totalLineCount > 0);
                setPermEnabled(clear, result.totalLineCount > 0);
                loadEarlierBtn.setVisibility(result.hasEarlier ? View.VISIBLE : View.GONE);

                String sizeStr = formatLogByteSize(requireContext(), result.totalBytes);
                String shownDigits = BengaliDateFormat.digits(requireContext(), String.valueOf(shownCount));
                String totalDigits = BengaliDateFormat.digits(requireContext(), String.valueOf(result.totalLineCount));
                boolean hasQuery = !query.isEmpty();

                if (result.totalLineCount == 0) {
                    metaTv.setText(getString(R.string.debug_log_meta_size_exact, shownDigits, sizeStr));
                } else if (hasQuery && result.hasEarlier) {
                    metaTv.setText(getString(R.string.debug_log_meta_size_search_more, shownDigits, totalDigits, sizeStr));
                } else if (!hasQuery && shownCount == result.totalLineCount && !result.hasEarlier) {
                    metaTv.setText(getString(R.string.debug_log_meta_size_exact, shownDigits, sizeStr));
                } else {
                    metaTv.setText(getString(R.string.debug_log_meta_size_partial, shownDigits, totalDigits, sizeStr));
                }

                if (!hasShown) {
                    rvLog.setVisibility(View.GONE);
                    emptyTv.setVisibility(View.VISIBLE);
                    if (result.totalLineCount == 0) {
                        emptyTv.setText(R.string.debug_log_empty);
                    } else if (hasQuery) {
                        emptyTv.setText(R.string.debug_log_empty_search);
                    } else {
                        emptyTv.setText(getString(R.string.debug_log_empty_filtered, result.totalLineCount));
                    }
                    scrollToBottomOnLoad[0] = false;
                    preserveTopAnchorOnLoad[0] = false;
                } else {
                    emptyTv.setVisibility(View.GONE);
                    rvLog.setVisibility(View.VISIBLE);
                    if (scrollToBottomOnLoad[0]) {
                        scrollToBottomOnLoad[0] = false;
                        preserveTopAnchorOnLoad[0] = false;
                        rvLog.scrollToPosition(shownCount - 1);
                    } else if (preserveTopAnchorOnLoad[0]) {
                        preserveTopAnchorOnLoad[0] = false;
                        int added = Math.max(0, shownCount - prevCountBeforeLoadEarlier[0]);
                        layoutManager.scrollToPositionWithOffset(added, 0);
                    }
                }
            });
        };

        final Runnable debouncedSearch = () -> {
            currentLimit[0] = DebugLog.PAGE_SIZE;
            scrollToBottomOnLoad[0] = true;
            preserveTopAnchorOnLoad[0] = false;
            loadPage.run();
        };

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                mainHandler.removeCallbacks(debouncedSearch);
                mainHandler.postDelayed(debouncedSearch, 220L);
            }

            @Override
            public void afterTextChanged(Editable s) { }
        });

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
            currentLimit[0] = DebugLog.PAGE_SIZE;
            scrollToBottomOnLoad[0] = true;
            preserveTopAnchorOnLoad[0] = false;
            loadPage.run();
        });

        loadEarlierBtn.setOnClickListener(v -> {
            prevCountBeforeLoadEarlier[0] = logAdapter.getItemCount();
            currentLimit[0] += DebugLog.PAGE_SIZE;
            scrollToBottomOnLoad[0] = false;
            preserveTopAnchorOnLoad[0] = true;
            loadPage.run();
        });

        share.setOnClickListener(v -> shareDebugLog(share));

        clear.setOnClickListener(v -> {
            DebugLog.clear(requireContext());
            currentLimit[0] = DebugLog.PAGE_SIZE;
            scrollToBottomOnLoad[0] = true;
            preserveTopAnchorOnLoad[0] = false;
            loadPage.run();
            AnimUtils.showButtonSuccess(clear, R.string.btn_cleared);
        });

        dialog.setOnDismissListener(d -> {
            mainHandler.removeCallbacks(debouncedSearch);
            DebugLog.cancelPendingQueries();
        });

        rvLog.setVisibility(View.GONE);
        emptyTv.setVisibility(View.VISIBLE);
        emptyTv.setText(R.string.debug_log_loading);
        metaTv.setText(getString(
                R.string.debug_log_meta_size_exact,
                BengaliDateFormat.digits(requireContext(), "0"),
                getString(R.string.debug_log_size_bytes, BengaliDateFormat.digits(requireContext(), "0"))
        ));
        setPermEnabled(share, false);
        setPermEnabled(clear, false);

        ThemePaletteManager.styleDialog(dialog, requireContext());
        dialog.show();
        loadPage.run();
    }

    private void shareDebugLog(MaterialButton shareBtn) {
        if (!isAdded()) return;
        setPermEnabled(shareBtn, false);
        final Context appCtx = requireContext().getApplicationContext();
        DebugLog.exportFullLogTempFileAsync(appCtx, exportFile -> {
            if (!isAdded()) return;
            setPermEnabled(shareBtn, true);
            if (exportFile == null || !exportFile.isFile()) {
                AppToast.error(requireActivity(), getString(R.string.debug_log_share_failed));
                return;
            }
            try {
                Uri contentUri = FileProvider.getUriForFile(
                        appCtx,
                        appCtx.getPackageName() + ".fileprovider",
                        exportFile
                );
                String subject = getString(R.string.debug_log_share_subject);
                Intent shareIntent = new Intent(Intent.ACTION_SEND);
                shareIntent.setType("text/plain");
                shareIntent.putExtra(Intent.EXTRA_SUBJECT, subject);
                shareIntent.putExtra(Intent.EXTRA_STREAM, contentUri);
                shareIntent.setClipData(ClipData.newRawUri(subject, contentUri));
                shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                Intent chooser = Intent.createChooser(shareIntent, getString(R.string.debug_log_share_chooser_title));
                chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(chooser);
            } catch (Exception e) {
                AppToast.error(requireActivity(), getString(R.string.debug_log_toast_no_share_app));
            }
        });
    }

    private static String formatLogByteSize(Context context, long bytes) {
        if (bytes < 1024L) {
            return context.getString(
                    R.string.debug_log_size_bytes,
                    BengaliDateFormat.digits(context, String.valueOf(Math.max(0L, bytes)))
            );
        }
        if (bytes < 1024L * 1024L) {
            String kb = String.format(Locale.US, "%.1f", bytes / 1024.0);
            return context.getString(R.string.debug_log_size_kb, BengaliDateFormat.digits(context, kb));
        }
        String mb = String.format(Locale.US, "%.2f", bytes / (1024.0 * 1024.0));
        return context.getString(R.string.debug_log_size_mb, BengaliDateFormat.digits(context, mb));
    }

    private static final class DebugLogAdapter extends RecyclerView.Adapter<DebugLogAdapter.LineViewHolder> {
        private final List<String> lines = new ArrayList<>();

        void submitLines(List<String> next) {
            lines.clear();
            if (next != null) {
                lines.addAll(next);
            }
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public LineViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View row = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_debug_log_line, parent, false);
            return new LineViewHolder((TextView) row);
        }

        @Override
        public void onBindViewHolder(@NonNull LineViewHolder holder, int position) {
            holder.lineTv.setText(lines.get(position));
        }

        @Override
        public int getItemCount() {
            return lines.size();
        }

        static final class LineViewHolder extends RecyclerView.ViewHolder {
            final TextView lineTv;

            LineViewHolder(TextView lineTv) {
                super(lineTv);
                this.lineTv = lineTv;
            }
        }
    }

    private void openSettingsIntent(Intent intent) {
        try {
            startActivity(intent);
        } catch (Exception e) {
            AppToast.error(requireActivity(), getString(R.string.error_open_settings));
        }
    }

    private void openInstagram() {
        String url = "https://www.instagram.com/" + AppConfig.INSTAGRAM_USERNAME + "/";
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            startActivity(i);
            return;
        } catch (Exception ignored) { }
        copyToClipboard("Instagram", "@" + AppConfig.INSTAGRAM_USERNAME,
                getString(R.string.toast_value_copied, "@" + AppConfig.INSTAGRAM_USERNAME));
    }

    @Override
    public void onResume() {
        super.onResume();
        if (restrictedSettingsDialog != null && restrictedSettingsDialog.isShowing()
                && (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || isAccessibilityEnabled())) {
            DebugLog.add("POPUP dismissed reason=enabled_on_resume src=SettingsFragment");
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

    private void showUsageAccuracyReportDialog() {
        if (!isAdded()) return;
        Context ctx = requireContext();
        if (!UsageAccess.isGranted(ctx)) {
            AppToast.warning(requireActivity(), getString(R.string.usage_accuracy_no_perm));
            return;
        }
        View view = LayoutInflater.from(ctx).inflate(R.layout.dialog_usage_accuracy, null, false);
        TextView reportTv = view.findViewById(R.id.tvUsageAccuracyReport);
        MaterialButton shareBtn = view.findViewById(R.id.btnUsageAccuracyShare);

        reportTv.setText(R.string.usage_accuracy_loading);
        shareBtn.setEnabled(false);
        shareBtn.setAlpha(0.5f);
        ThemePaletteManager.applyAccentBackground(shareBtn, 12);
        AnimUtils.attachPress(shareBtn);

        AlertDialog dialog = new MaterialAlertDialogBuilder(ctx, R.style.ThemeOverlay_PorteBo_Dialog)
                .setTitle(R.string.usage_accuracy_title)
                .setView(view)
                .setNegativeButton(R.string.debug_log_btn_close, null)
                .create();

        final String[] latestText = {""};
        shareBtn.setOnClickListener(v -> {
            if (!isAdded() || latestText[0].isEmpty()) return;
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_SUBJECT, getString(R.string.usage_accuracy_share_subject));
            send.putExtra(Intent.EXTRA_TEXT, latestText[0]);
            try {
                startActivity(Intent.createChooser(send, getString(R.string.usage_accuracy_title)));
            } catch (Exception ignored) {
            }
        });

        ThemePaletteManager.styleDialog(dialog, ctx);
        dialog.show();

        UsageRepository.buildTodayAccuracyReportAsync(ctx, text -> {
            if (!isAdded() || !dialog.isShowing()) return;
            latestText[0] = text;
            reportTv.setText(text);
            shareBtn.setEnabled(true);
            shareBtn.setAlpha(1f);
        });
    }

    private void showAppCategoriesReportDialog() {
        if (!isAdded()) return;
        Context ctx = requireContext();
        View view = LayoutInflater.from(ctx).inflate(R.layout.dialog_usage_accuracy, null, false);
        TextView reportTv = view.findViewById(R.id.tvUsageAccuracyReport);
        MaterialButton shareBtn = view.findViewById(R.id.btnUsageAccuracyShare);

        reportTv.setText(R.string.app_categories_report_loading);
        shareBtn.setEnabled(false);
        shareBtn.setAlpha(0.5f);
        ThemePaletteManager.applyAccentBackground(shareBtn, 12);
        AnimUtils.attachPress(shareBtn);

        AlertDialog dialog = new MaterialAlertDialogBuilder(ctx, R.style.ThemeOverlay_PorteBo_Dialog)
                .setTitle(R.string.app_categories_report_title)
                .setView(view)
                .setNegativeButton(R.string.debug_log_btn_close, null)
                .create();

        final String[] latestText = {""};
        shareBtn.setOnClickListener(v -> shareAppCategoriesReport(shareBtn, latestText[0]));

        ThemePaletteManager.styleDialog(dialog, ctx);
        dialog.show();

        AppCategories.buildReportAsync(ctx, text -> {
            if (!isAdded() || !dialog.isShowing()) return;
            latestText[0] = text;
            reportTv.setText(text);
            shareBtn.setEnabled(true);
            shareBtn.setAlpha(1f);
        });
    }

    private void shareAppCategoriesReport(MaterialButton shareBtn, String reportText) {
        if (!isAdded() || TextUtils.isEmpty(reportText)) return;
        setPermEnabled(shareBtn, false);
        final Context appCtx = requireContext().getApplicationContext();
        AppCategories.exportReportTempFileAsync(appCtx, reportText, exportFile -> {
            if (!isAdded()) return;
            setPermEnabled(shareBtn, true);
            if (exportFile == null || !exportFile.isFile()) {
                AppToast.error(requireActivity(), getString(R.string.app_categories_report_share_failed));
                return;
            }
            try {
                Uri contentUri = FileProvider.getUriForFile(
                        appCtx,
                        appCtx.getPackageName() + ".fileprovider",
                        exportFile
                );
                String subject = getString(R.string.app_categories_report_share_subject);
                Intent shareIntent = new Intent(Intent.ACTION_SEND);
                shareIntent.setType("text/plain");
                shareIntent.putExtra(Intent.EXTRA_SUBJECT, subject);
                shareIntent.putExtra(Intent.EXTRA_STREAM, contentUri);
                shareIntent.setClipData(ClipData.newRawUri(subject, contentUri));
                shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                Intent chooser = Intent.createChooser(shareIntent, getString(R.string.app_categories_report_title));
                chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(chooser);
            } catch (Exception e) {
                AppToast.error(requireActivity(), getString(R.string.app_categories_report_no_share_app));
            }
        });
    }

    private void showTryPaletteDialog() {
        if (!isAdded() || themeSwitching || languageSwitching) return;
        Context ctx = requireContext();
        int count = Palette.ALL.size() + 1;
        CharSequence[] items = new CharSequence[count];
        items[0] = getString(R.string.try_palette_none);
        String activeId = ThemePaletteManager.getPaletteId(ctx);
        int checked = 0;
        for (int i = 0; i < Palette.ALL.size(); i++) {
            Palette p = Palette.ALL.get(i);
            items[i + 1] = p.name;
            if (p.id.equals(activeId)) checked = i + 1;
        }

        AlertDialog dialog = new MaterialAlertDialogBuilder(ctx, R.style.ThemeOverlay_PorteBo_Dialog)
                .setTitle(R.string.try_palette_title)
                .setSingleChoiceItems(items, checked, (d, which) -> {
                    d.dismiss();
                    if (!isAdded() || themeSwitching) return;
                    if (which == 0) {
                        ThemePaletteManager.clearPaletteId(ctx);
                    } else {
                        ThemePaletteManager.savePaletteId(ctx, Palette.ALL.get(which - 1).id);
                    }
                    themeSwitching = true;
                    recreateHostingWithReveal(devTryPaletteBtn);
                })
                .setNegativeButton(R.string.debug_log_btn_close, null)
                .create();
        ThemePaletteManager.styleDialog(dialog, ctx);
        dialog.show();
    }

    private void showPaletteReportDialog() {
        if (!isAdded()) return;
        Context ctx = requireContext();
        View view = LayoutInflater.from(ctx).inflate(R.layout.dialog_usage_accuracy, null, false);
        TextView reportTv = view.findViewById(R.id.tvUsageAccuracyReport);
        MaterialButton shareBtn = view.findViewById(R.id.btnUsageAccuracyShare);

        reportTv.setText(R.string.palette_report_loading);
        shareBtn.setEnabled(false);
        shareBtn.setAlpha(0.5f);
        ThemePaletteManager.applyAccentBackground(shareBtn, 12);
        AnimUtils.attachPress(shareBtn);

        AlertDialog dialog = new MaterialAlertDialogBuilder(ctx, R.style.ThemeOverlay_PorteBo_Dialog)
                .setTitle(R.string.palette_report_title)
                .setView(view)
                .setNegativeButton(R.string.debug_log_btn_close, null)
                .create();

        final String[] latestText = {""};
        shareBtn.setOnClickListener(v -> sharePaletteReport(shareBtn, latestText[0]));

        ThemePaletteManager.styleDialog(dialog, ctx);
        dialog.show();

        PaletteReport.buildReportAsync(text -> {
            if (!isAdded() || !dialog.isShowing()) return;
            latestText[0] = text;
            reportTv.setText(text);
            shareBtn.setEnabled(true);
            shareBtn.setAlpha(1f);
        });
    }

    private void sharePaletteReport(MaterialButton shareBtn, String reportText) {
        if (!isAdded() || TextUtils.isEmpty(reportText)) return;
        setPermEnabled(shareBtn, false);
        final Context appCtx = requireContext().getApplicationContext();
        PaletteReport.exportReportTempFileAsync(appCtx, reportText, exportFile -> {
            if (!isAdded()) return;
            setPermEnabled(shareBtn, true);
            if (exportFile == null || !exportFile.isFile()) {
                AppToast.error(requireActivity(), getString(R.string.palette_report_share_failed));
                return;
            }
            try {
                Uri contentUri = FileProvider.getUriForFile(
                        appCtx,
                        appCtx.getPackageName() + ".fileprovider",
                        exportFile
                );
                String subject = getString(R.string.palette_report_share_subject);
                Intent shareIntent = new Intent(Intent.ACTION_SEND);
                shareIntent.setType("text/plain");
                shareIntent.putExtra(Intent.EXTRA_SUBJECT, subject);
                shareIntent.putExtra(Intent.EXTRA_STREAM, contentUri);
                shareIntent.setClipData(ClipData.newRawUri(subject, contentUri));
                shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                Intent chooser = Intent.createChooser(shareIntent, getString(R.string.palette_report_title));
                chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(chooser);
            } catch (Exception e) {
                AppToast.error(requireActivity(), getString(R.string.palette_report_no_share_app));
            }
        });
    }

    @Override
    public void onDestroyView() {
        if (scrollRevealHelper != null) {
            scrollRevealHelper.unregister();
            scrollRevealHelper = null;
        }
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