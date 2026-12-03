package com.sakib.portebo.ui;

import android.Manifest;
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
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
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
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.sakib.portebo.AppConfig;
import com.sakib.portebo.R;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.message.MessageManager;
import com.sakib.portebo.overlay.DebugLog;
import com.sakib.portebo.security.ParentControlManager;
import com.sakib.portebo.service.AppMonitorService;
import com.sakib.portebo.update.UpdateManager;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.BengaliDateFormat;
import com.sakib.portebo.util.NotificationMuteHelper;

public class SettingsFragment extends Fragment {
    private static final int REQ_DEV_LOGIN = 701;
    private static final int REQ_PUBLISH_APK = 732;
    private static final int REQ_FEEDBACK_IMAGE = 734;
    private static final int REQ_POST_NOTIFICATIONS = 735;
    private static final int COLOR_GREEN = 0xFF10B981;
    private static final int COLOR_RED = 0xFFEF4444;

    private ImageView logoView, eyeComfortBtn, attachImageView, feedbackPreviewView;
    private View colorPreviewView, messagesExpandedLayout, devToolsCard, aboutExpandedLayout, feedbackCard, previewRow;
    private AnimatedThemeToggleView themeToggle;
    private MaterialButton englishBtn, banglaBtn, chooseColorBtn;
    private MaterialButton allowAccessibilityBtn, allowOverlayBtn, allowMuteBtn, saveWarningsBtn;
    private MaterialButton devDebugBtn, devInboxBtn, devPublishBtn, devLogoutBtn;
    private MaterialButton sendFeedbackBtn, collapseAboutBtn, checkUpdatesBtn;
    private TextView settingsTitle, settingsSubtitle, themeTitle, themeDesc, langTitle, langDesc;
    private TextView appColorTitle, appColorDesc, permTitle, permDesc, permLockedBadge, mutePermLabel;
    private TextView accStatus, overlayStatus, muteStatus, devToolsTitle;
    private TextView messagesTitle, messagesSubtitle, messagesLockedBadge, messagesChevron;
    private TextView greyWarningLabel, blackWarningLabel, doomscrollLabel;
    private TextView aboutTitle, aboutSubtitle, aboutChevron, versionPill;
    private TextView guideWhiteTitle, guideWhiteDesc, guideGreyTitle, guideGreyDesc, guideBlackTitle, guideBlackDesc;
    private TextView feedbackTitle, chipIssue, chipSuggestion, chipFeedback, imageHint, removeImageBtn, footerInstagram;
    private EditText greyWarningInput, blackWarningInput, doomscrollInput, feedbackInput;
    private AlertDialog restrictedSettingsDialog;

    private boolean messagesExpanded = false;
    private boolean aboutExpanded = false;
    private boolean languageSwitching = false;
    private String selectedCategory = "";
    private Uri selectedFeedbackImage;
    private int versionTapCount = 0;
    private long firstTapMs = 0L;
    private PendingPublish pendingPublish;

    private static final class PendingPublish {
        final String version, title, notes, token;

        PendingPublish(String v, String t, String n, String k) {
            version = v;
            title = t;
            notes = n;
            token = k;
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.fragment_settings, container, false);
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
        applyBrandingAndCopy();
        refreshPermissionStatus();
        refreshAccess();
        refreshDevVisibility();
        return v;
    }

    private void bindViews(View v) {
        logoView = v.findViewById(R.id.ivSettingsAppLogo);
        settingsTitle = v.findViewById(R.id.tvSettingsTitle);
        settingsSubtitle = v.findViewById(R.id.tvSettingsSubtitle);
        themeTitle = v.findViewById(R.id.tvSettingsThemeTitle);
        themeDesc = v.findViewById(R.id.tvSettingsThemeDesc);
        eyeComfortBtn = v.findViewById(R.id.btnSettingsEyeComfort);
        themeToggle = v.findViewById(R.id.btnSettingsThemeToggle);
        langTitle = v.findViewById(R.id.tvSettingsLanguageTitle);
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
        devInboxBtn = v.findViewById(R.id.btnDevOpenInbox);
        devPublishBtn = v.findViewById(R.id.btnDevPublishRelease);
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
        feedbackCard = v.findViewById(R.id.cardUserFeedback);
        feedbackTitle = v.findViewById(R.id.tvFeedbackTitle);
        chipIssue = v.findViewById(R.id.chipIssue);
        chipSuggestion = v.findViewById(R.id.chipSuggestion);
        chipFeedback = v.findViewById(R.id.chipFeedback);
        feedbackInput = v.findViewById(R.id.etFeedbackMessage);
        attachImageView = v.findViewById(R.id.btnAttachImage);
        imageHint = v.findViewById(R.id.tvFeedbackImageHint);
        sendFeedbackBtn = v.findViewById(R.id.btnSendFeedback);
        previewRow = v.findViewById(R.id.layoutFeedbackPreview);
        feedbackPreviewView = v.findViewById(R.id.ivFeedbackPreview);
        removeImageBtn = v.findViewById(R.id.btnRemoveFeedbackImage);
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
            boolean nextDark = !PrefsManager.isDarkMode();
            Runnable applyTheme = () -> {
                PrefsManager.setDarkMode(nextDark);
                AppCompatDelegate.setDefaultNightMode(
                        nextDark ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO
                );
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
        selectedButton.animate()
                .scaleX(0.94f)
                .scaleY(0.94f)
                .setDuration(90L)
                .withEndAction(() -> selectedButton.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(110L)
                        .withEndAction(() -> {
                            languageSwitching = false;
                            if (getActivity() instanceof MainActivity) {
                                ((MainActivity) getActivity()).recreateSmoothly();
                            } else if (isAdded()) {
                                requireActivity().recreate();
                            }
                        })
                        .start())
                .start();
    }

    private void setupColorPicker() {
        chooseColorBtn.setOnClickListener(v ->
                ColorPickerDialog.show(requireContext(), () -> {
                    applyBrandingAndCopy();
                    if (getActivity() instanceof MainActivity) {
                        ((MainActivity) getActivity()).applyTopAndNavColors();
                    }
                })
        );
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
        View header = root.findViewById(R.id.rowMessagesHeader);
        if (header != null) {
            header.setOnClickListener(v -> {
                messagesExpanded = !messagesExpanded;
                if (messagesExpandedLayout != null) {
                    messagesExpandedLayout.setVisibility(messagesExpanded ? View.VISIBLE : View.GONE);
                }
                if (messagesChevron != null) {
                    messagesChevron.setText(messagesExpanded ? "⌃" : "⌄");
                }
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

    private void setupDevTools() {
        devDebugBtn.setOnClickListener(v -> showDebugLogDialog());
        devInboxBtn.setOnClickListener(v -> startActivity(new Intent(requireContext(), DevInboxActivity.class)));
        devPublishBtn.setOnClickListener(v -> showPublishDialog());
        devLogoutBtn.setOnClickListener(v -> {
            PrefsManager.setDevModeEnabled(false);
            requireContext().getSharedPreferences("dev_auth", Context.MODE_PRIVATE).edit().clear().apply();
            refreshDevVisibility();
            Toast.makeText(
                    requireContext(),
                    LanguageManager.text(requireContext(), "Logged out of Developer Mode.", "Dev মোড থেকে Logout হয়েছে।"),
                    Toast.LENGTH_SHORT
            ).show();
        });
    }

    private void setupAboutAndFeedback(View root) {
        root.findViewById(R.id.rowAboutHeader).setOnClickListener(v -> {
            aboutExpanded = !aboutExpanded;
            aboutExpandedLayout.setVisibility(aboutExpanded ? View.VISIBLE : View.GONE);
            aboutChevron.setText(aboutExpanded ? "⌃" : "⌄");
        });
        collapseAboutBtn.setOnClickListener(v -> {
            aboutExpanded = false;
            aboutExpandedLayout.setVisibility(View.GONE);
            aboutChevron.setText("⌄");
        });
        versionPill.setOnClickListener(v -> tapVersion());
        footerInstagram.setOnClickListener(v -> openInstagram());
        chipIssue.setOnClickListener(v -> selectFeedbackCategory("Issue"));
        chipSuggestion.setOnClickListener(v -> selectFeedbackCategory("Suggestion"));
        chipFeedback.setOnClickListener(v -> selectFeedbackCategory("Feedback"));
        attachImageView.setOnClickListener(v -> pickFeedbackImage());
        removeImageBtn.setOnClickListener(v -> clearFeedbackImage());
        sendFeedbackBtn.setOnClickListener(v -> sendFeedback());
        feedbackInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                updateSendButtonState();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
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
                    Toast.makeText(
                            requireContext(),
                            LanguageManager.text(requireContext(), "You already have the latest version.", "তুমি লেটেস্ট Version ব্যবহার করছো।"),
                            Toast.LENGTH_SHORT
                    ).show();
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
        ThemePaletteManager.applyAccentBackground(devPublishBtn, 14);
        ThemePaletteManager.applyNeutralOutline(devDebugBtn, 14);
        ThemePaletteManager.applyNeutralOutline(devInboxBtn, 14);
        ThemePaletteManager.applyNeutralOutline(collapseAboutBtn, 12);
        ThemePaletteManager.applyAccentBackground(checkUpdatesBtn, 14);
        ThemePaletteManager.applyAccentText(versionPill, footerInstagram);
        attachImageView.setColorFilter(ThemePaletteManager.resolvePrimaryColor(requireContext()));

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
        devInboxBtn.setText(LanguageManager.text(requireContext(), "Developer inbox", "Developer ইনবক্স"));
        devPublishBtn.setText(LanguageManager.text(requireContext(), "Publish new release", "নতুন Version পাবলিশ"));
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
        feedbackTitle.setText(LanguageManager.text(requireContext(), "Message the developer", "Developer-কে মেসেজ পাঠাও"));
        chipIssue.setText(LanguageManager.text(requireContext(), "Report issue", "Problem জানাও"));
        chipSuggestion.setText("Suggestion");
        chipFeedback.setText("Feedback");
        feedbackInput.setHint(LanguageManager.text(requireContext(), "Write a message…", "মেসেজ লেখো…"));
        if (selectedFeedbackImage == null) {
            imageHint.setText(LanguageManager.text(requireContext(), "Screenshot (optional)", "স্ক্রিনশট (দরকার হলে)"));
        }
        removeImageBtn.setText(LanguageManager.text(requireContext(), "Remove", "সরাও"));
        sendFeedbackBtn.setText("Send");
        collapseAboutBtn.setText(LanguageManager.text(requireContext(), "Collapse", "বন্ধ করো"));
        checkUpdatesBtn.setText(LanguageManager.text(requireContext(), "Check for updates", "Update চেক করো"));

        updateEyeComfortButton();
        updateLanguageButtons();
        updateFeedbackChips();
        updateSendButtonState();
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
        boolean accOn = isAccessibilityEnabled();
        boolean overlayOn = Settings.canDrawOverlays(requireContext());
        boolean muteOn = NotificationMuteHelper.isNotificationAccessGranted(requireContext());
        applyPermissionRow(accStatus, allowAccessibilityBtn, accOn);
        applyPermissionRow(overlayStatus, allowOverlayBtn, overlayOn);
        applyPermissionRow(muteStatus, allowMuteBtn, muteOn);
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
        if (!isAdded()) return;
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
        feedbackCard.setVisibility(dev ? View.GONE : View.VISIBLE);
        View inbox = requireActivity().findViewById(R.id.btnDeveloperInbox);
        if (inbox != null) inbox.setVisibility(dev ? View.VISIBLE : View.GONE);
    }

    private void selectFeedbackCategory(String cat) {
        selectedCategory = cat;
        updateFeedbackChips();
        updateSendButtonState();
    }

    private void updateFeedbackChips() {
        styleChip(chipIssue, "Issue".equals(selectedCategory));
        styleChip(chipSuggestion, "Suggestion".equals(selectedCategory));
        styleChip(chipFeedback, "Feedback".equals(selectedCategory));
    }

    private void styleChip(TextView chip, boolean selected) {
        if (selected) {
            ThemePaletteManager.applyAccentBackground(chip, 16);
            chip.setTextColor(0xFFFFFFFF);
        } else {
            chip.setBackgroundResource(R.drawable.bg_card_dark);
            chip.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary));
        }
    }

    private void updateSendButtonState() {
        boolean ready = !selectedCategory.isEmpty() && feedbackInput.getText().toString().trim().length() > 0;
        sendFeedbackBtn.setEnabled(ready);
        ThemePaletteManager.applyAccentBackground(sendFeedbackBtn, 10);
        sendFeedbackBtn.setAlpha(ready ? 1f : 0.45f);
    }

    private void sendFeedback() {
        String text = feedbackInput.getText().toString().trim();
        long now = System.currentTimeMillis();
        if (selectedCategory.isEmpty() || text.isEmpty()) return;
        if (now - PrefsManager.getLastFeedbackMillis() < 30000L) {
            Toast.makeText(
                    requireContext(),
                    LanguageManager.text(requireContext(), "Wait 30 seconds before sending again.", "৩০ সেকেন্ড পরে আবার পাঠাও।"),
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }
        if (PrefsManager.getFeedbackCountToday() >= 5) {
            Toast.makeText(
                    requireContext(),
                    LanguageManager.text(requireContext(), "Daily limit of 5 messages reached.", "আজ ৫টি মেসেজ পাঠানো হয়েছে।"),
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }
        sendFeedbackBtn.setEnabled(false);
        attachImageView.setEnabled(false);
        MessageManager.submitAnonymous(requireContext(), selectedCategory, text, selectedFeedbackImage, (ok, msg) -> {
            if (!isAdded()) return;
            attachImageView.setEnabled(true);
            updateSendButtonState();
            Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show();
            if (ok) {
                PrefsManager.recordFeedback(now);
                feedbackInput.setText("");
                selectedCategory = "";
                updateFeedbackChips();
                clearFeedbackImage();
                updateSendButtonState();
            }
        });
    }

    private void pickFeedbackImage() {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        pick.setType("image/*");
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(pick, REQ_FEEDBACK_IMAGE);
        } catch (Exception e) {
            Toast.makeText(
                    requireContext(),
                    LanguageManager.text(requireContext(), "Could not open image picker.", "ছবি বাছাই খোলা যায়নি।"),
                    Toast.LENGTH_SHORT
            ).show();
        }
    }

    private void clearFeedbackImage() {
        selectedFeedbackImage = null;
        if (feedbackPreviewView != null) feedbackPreviewView.setImageDrawable(null);
        if (previewRow != null) previewRow.setVisibility(View.GONE);
        if (imageHint != null) {
            imageHint.setText(LanguageManager.text(requireContext(), "Screenshot (optional)", "স্ক্রিনশট (দরকার হলে)"));
        }
    }

    private void onFeedbackImageSelected(Uri uri) {
        selectedFeedbackImage = uri;
        feedbackPreviewView.setImageURI(uri);
        previewRow.setVisibility(View.VISIBLE);
        imageHint.setText(LanguageManager.text(requireContext(), "Image attached (compressed <= 225 KB)", "ছবি সংযুক্ত · সর্বোচ্চ ২২৫ KB হবে"));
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
                            left + " more taps to open Developer Login.",
                            "Dev লগইন খুলতে আর " + BengaliDateFormat.toBengaliDigits(String.valueOf(left)) + " বার ট্যাপ করো।"
                    ),
                    Toast.LENGTH_SHORT
            ).show();
        }
        if (versionTapCount >= 7) {
            versionTapCount = 0;
            startActivityForResult(new Intent(requireContext(), DevModeActivity.class), REQ_DEV_LOGIN);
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
        ThemePaletteManager.applyNeutralOutline(btnLater, 14);
        ThemePaletteManager.applyAccentBackground(btnDownload, 14);

        int accent = ThemePaletteManager.resolvePrimaryColor(requireContext());
        pb.setProgressTintList(ColorStateList.valueOf(accent));
        pb.setIndeterminateTintList(ColorStateList.valueOf(accent));

        AlertDialog dialog = new AlertDialog.Builder(requireContext()).setView(view).create();
        btnLater.setOnClickListener(v -> dialog.dismiss());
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
            UpdateManager.downloadAndInstall(
                    requireActivity(),
                    null,
                    (percent, stage, eta) -> {
                        if (!isAdded()) return;
                        String statusLine = (eta != null && !eta.trim().isEmpty())
                                ? (stage + " · " + eta)
                                : stage;
                        tvStatus.setText(statusLine);
                        if (percent > 0) {
                            pb.setIndeterminate(false);
                            pb.setMax(100);
                            pb.setProgress(Math.min(100, percent));
                        } else {
                            pb.setIndeterminate(true);
                        }
                    },
                    (ok, msg, url) -> {
                        if (!isAdded()) return;
                        if (ok) {
                            if (dialog.isShowing()) {
                                dialog.dismiss();
                            }
                            Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show();
                        } else {
                            btnDownload.setEnabled(true);
                            btnDownload.setText(bn ? "আবার চেষ্টা করো" : "Try again");
                            pb.setVisibility(View.GONE);
                            tvStatus.setText(msg);
                        }
                    }
            );
        });
        ThemePaletteManager.styleDialog(dialog, requireContext());
        dialog.show();
    }

    private void showDebugLogDialog() {
        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        int p = ThemePaletteManager.dpToPx(requireContext(), 18);
        box.setPadding(p, ThemePaletteManager.dpToPx(requireContext(), 8), p, p);

        ScrollView scroll = new ScrollView(requireContext());
        TextView text = new TextView(requireContext());
        text.setText(DebugLog.snapshot());
        text.setTextIsSelectable(true);
        text.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_primary));
        text.setTextSize(12f);
        scroll.addView(text);
        box.addView(scroll, new LinearLayout.LayoutParams(-1, ThemePaletteManager.dpToPx(requireContext(), 300)));

        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = ThemePaletteManager.dpToPx(requireContext(), 12);
        MaterialButton copy = new MaterialButton(requireContext());
        copy.setText(LanguageManager.text(requireContext(), "Copy", "কপি"));
        ThemePaletteManager.applyAccentBackground(copy, 12);
        MaterialButton clear = new MaterialButton(requireContext());
        clear.setText(LanguageManager.text(requireContext(), "Clear", "মুছো"));
        ThemePaletteManager.applyNeutralOutline(clear, 12);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, ThemePaletteManager.dpToPx(requireContext(), 42), 1f);
        cp.setMarginEnd(ThemePaletteManager.dpToPx(requireContext(), 6));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ThemePaletteManager.dpToPx(requireContext(), 42), 1f);
        clp.setMarginStart(ThemePaletteManager.dpToPx(requireContext(), 6));
        row.addView(copy, cp);
        row.addView(clear, clp);
        box.addView(row, rp);

        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_PorteBo_Dialog)
                .setTitle(LanguageManager.text(requireContext(), "Debug log", "Debug লগ"))
                .setView(box)
                .setNegativeButton(LanguageManager.text(requireContext(), "Close", "বন্ধ"), null)
                .create();
        copy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("Debug log", DebugLog.snapshot()));
                Toast.makeText(requireContext(), LanguageManager.text(requireContext(), "Logs copied.", "লগ কপি হয়েছে।"), Toast.LENGTH_SHORT).show();
            }
        });
        clear.setOnClickListener(v -> {
            DebugLog.clear();
            text.setText("");
        });
        ThemePaletteManager.styleDialog(dialog, requireContext());
        dialog.show();
    }

    private void showPublishDialog() {
        View form = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_publish_release, null, false);
        TextView desc = form.findViewById(R.id.tvPublishDesc);
        TextView tokenNote = form.findViewById(R.id.tvPublishTokenNote);
        TextInputLayout versionField = form.findViewById(R.id.tilReleaseVersion);
        TextInputLayout titleField = form.findViewById(R.id.tilReleaseTitle);
        TextInputLayout notesField = form.findViewById(R.id.tilReleaseNotes);
        TextInputLayout tokenField = form.findViewById(R.id.tilGithubToken);
        TextInputEditText version = form.findViewById(R.id.etReleaseVersion);
        TextInputEditText title = form.findViewById(R.id.etReleaseTitle);
        TextInputEditText notes = form.findViewById(R.id.etReleaseNotes);
        TextInputEditText token = form.findViewById(R.id.etGithubToken);

        desc.setText(LanguageManager.text(requireContext(), "Enter release details, then select the APK to publish.", "রিলিজের তথ্য দাও। এরপর APK বেছে নিয়ে প্রকাশ করো।"));
        versionField.setHint(LanguageManager.text(requireContext(), "Version (e.g. 1.8.0)", "ভার্সন নম্বর (যেমন 1.8.0)"));
        titleField.setHint(LanguageManager.text(requireContext(), "Release title", "রিলিজের টাইটেল"));
        notesField.setHint(LanguageManager.text(requireContext(), "Release notes", "রিলিজ নোট"));
        tokenNote.setText(LanguageManager.text(requireContext(), "Token is not saved; used only for this release upload.", "Token সেভ হবে না; শুধু এই Release আপলোডে ইউজ হবে।"));

        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_PorteBo_Dialog)
                .setTitle(LanguageManager.text(requireContext(), "Publish new release", "নতুন Version পাবলিশ করো"))
                .setView(form)
                .setNegativeButton(LanguageManager.text(requireContext(), "Cancel", "বাতিল"), null)
                .setPositiveButton(LanguageManager.text(requireContext(), "Select APK", "APK বেছে নাও"), null)
                .create();

        dialog.setOnShowListener(x -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            versionField.setError(null);
            titleField.setError(null);
            tokenField.setError(null);
            String ver = version.getText() == null ? "" : version.getText().toString().trim();
            String name = title.getText() == null ? "" : title.getText().toString().trim();
            String body = notes.getText() == null ? "" : notes.getText().toString().trim();
            String key = token.getText() == null ? "" : token.getText().toString().trim();
            if (ver.isEmpty()) {
                versionField.setError(LanguageManager.text(requireContext(), "Enter version number", "ভার্সন নম্বর দাও"));
                return;
            }
            if (name.isEmpty()) {
                titleField.setError(LanguageManager.text(requireContext(), "Enter release title", "রিলিজ টাইটেল দাও"));
                return;
            }
            if (key.isEmpty()) {
                tokenField.setError(LanguageManager.text(requireContext(), "Enter GitHub token", "GitHub token দাও"));
                return;
            }
            pendingPublish = new PendingPublish(ver, name, body, key);
            dialog.dismiss();
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.setType("application/vnd.android.package-archive");
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            try {
                startActivityForResult(pick, REQ_PUBLISH_APK);
            } catch (Exception e) {
                Toast.makeText(
                        requireContext(),
                        LanguageManager.text(requireContext(), "Could not open file picker.", "ফাইল বাছাই খোলা যায়নি।"),
                        Toast.LENGTH_SHORT
                ).show();
            }
        }));
        ThemePaletteManager.styleDialog(dialog, requireContext());
        dialog.show();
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
        try {
            ClipboardManager c = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
            if (c != null) {
                c.setPrimaryClip(ClipData.newPlainText("Instagram", "@" + AppConfig.INSTAGRAM_USERNAME));
                Toast.makeText(requireContext(), "@" + AppConfig.INSTAGRAM_USERNAME + " copied.", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception ignored) { }
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_FEEDBACK_IMAGE && resultCode == Activity.RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            try {
                requireContext().getContentResolver().takePersistableUriPermission(
                        uri,
                        data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION
                );
            } catch (Exception ignored) { }
            onFeedbackImageSelected(uri);
            return;
        }
        if (requestCode == REQ_DEV_LOGIN && resultCode == Activity.RESULT_OK) {
            refreshDevVisibility();
            return;
        }
        if (requestCode == REQ_PUBLISH_APK && resultCode == Activity.RESULT_OK && data != null && pendingPublish != null) {
            Uri uri = data.getData();
            if (uri != null) {
                UpdateManager.publishRelease(
                        requireContext(),
                        uri,
                        pendingPublish.version,
                        pendingPublish.title,
                        pendingPublish.notes,
                        pendingPublish.token,
                        (ok, msg, url) -> {
                            if (isAdded()) Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show();
                        }
                );
            }
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (restrictedSettingsDialog != null && restrictedSettingsDialog.isShowing()
                && (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || isAccessibilityEnabled())) {
            restrictedSettingsDialog.dismiss();
            restrictedSettingsDialog = null;
        }
        applyBrandingAndCopy();
        loadWarningInputs();
        refreshPermissionStatus();
        refreshAccess();
        refreshDevVisibility();
    }

    @Override
    public void onDestroyView() {
        if (restrictedSettingsDialog != null && restrictedSettingsDialog.isShowing()) {
            restrictedSettingsDialog.dismiss();
        }
        restrictedSettingsDialog = null;
        super.onDestroyView();
    }
}