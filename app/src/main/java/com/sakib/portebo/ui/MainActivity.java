package com.sakib.portebo.ui;

import com.sakib.portebo.util.BengaliDateFormat;

import android.Manifest;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.PixelCopy;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.Lifecycle;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.sakib.portebo.R;
import com.sakib.portebo.data.AppTierManager;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.data.UsageRepository;
import com.sakib.portebo.lockdown.LockdownManager;
import com.sakib.portebo.message.MessageManager;
import com.sakib.portebo.model.AppItem;
import com.sakib.portebo.overlay.DebugLog;
import com.sakib.portebo.security.ParentControlManager;
import com.sakib.portebo.update.UpdateManager;
import com.sakib.portebo.util.AccessibilityStatus;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.NotificationMuteHelper;
import com.sakib.portebo.util.SuccessTickView;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends PaletteActivity {
    private static final int REQ_POST_NOTIFICATIONS = 1091;
    private View indicator;
    private View floatingNavContainer;
    private ImageView logo;
    private TextView subTag;
    private final TextView[] navLabels = new TextView[4];
    private FrameLayout bell;
    private TextView badge;
    private ImageView bellIcon;
    private ImageButton moreBtn;
    private View fragmentContainerView;
    private View navItemsView;
    private GuardianAccessController guardianAccess;
    private OnBackPressedCallback pendingTiersBackCallback;
    private static final long THEME_FADE_IN_MS = 220L;
    private static final ExecutorService IO_EXEC = Executors.newSingleThreadExecutor();
    private static Bitmap recreateOverlayBitmap;
    private static boolean recreateUseCircle = false;
    private static float recreateTapX = -1f;
    private static float recreateTapY = -1f;
    private static int sPendingCaptureToken = 0;
    private static long recreateTriggeredElapsedMs = -1L;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private AnimUtils.ThemeRevealOverlayView activeOverlayView;
    private Bitmap activeOverlayBitmap;
    private Runnable pendingOverlayStart;
    private boolean captureInProgress = false;
    private boolean firstDrawLogged = false;
    private int currentTab = 0;
    private final boolean[] tabAnimatingOut = new boolean[4];
    private Runnable pendingIndicatorRunnable;
    private boolean homeBellSwungThisShow = false;
    private boolean recreatingForTheme = false;
    private boolean pendingSmoothRecreate = false;
    private boolean restrictedDialogDismissed = false;
    private boolean awaitingNotificationPermission = false;
    private boolean startupModalsChecked = false;
    private AlertDialog restrictedSettingsDialog;
    private AlertDialog pendingInstallDialog;
    private AccessibilityStatus.Watcher accWatcher;
    private AlertDialog tiersReminderDialog;
    private AlertDialog setupCompleteDialog;
    private boolean checkingSetupComplete = false;
    private boolean checkingTiersReminder = false;
    private boolean privacyGateLaunched = false;
    private boolean releasesRefreshScheduled = false;

    private final ActivityResultLauncher<Intent> privacyLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                privacyGateLaunched = false;
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (!PrefsManager.isPrivacyAccepted(this)) {
                    updatePrivacyGateContentVisibility(false);
                    launchPrivacyFirstRun();
                    return;
                }
                updatePrivacyGateContentVisibility(true);
                scheduleReleasesRefreshIfNeeded();
                if (!requestNotificationPermissionIfNeeded()) {
                    maybeShowRestrictedSettingsDialog();
                    checkPendingUpdateInstall();
                }
            }
    );

    private final Handler badgeHandler = new Handler(Looper.getMainLooper());
    private final Handler guardianHandler = new Handler(Looper.getMainLooper());

    private final Runnable badgeRefresh = new Runnable() {
        @Override
        public void run() {
            updateBell();
            badgeHandler.postDelayed(this, 5000);
        }
    };

    private final Runnable guardianExpiry = this::refreshGuardianGates;

    @Override
    protected void onCreate(Bundle state) {
        final long onCreateStartMs = SystemClock.elapsedRealtime();
        long stepMs = onCreateStartMs;
        DebugLog.add("Perf: MainActivity.onCreate start"
                + (recreateTriggeredElapsedMs > 0L ? " sinceRecreate=" + (onCreateStartMs - recreateTriggeredElapsedMs) + "ms" : ""));

        PrefsManager.init(this);
        boolean freshInstall = isFreshInstall();
        long currentVersionCode = UpdateManager.getInstalledVersionCode(this);
        long previousLastSeenCode = PrefsManager.getLastSeenVersionCode(this);
        PrefsManager.initOnboardingBaseline(this, freshInstall);
        PrefsManager.captureUpdateForNewFeatures(this, previousLastSeenCode, currentVersionCode, freshInstall);
        if (previousLastSeenCode < 0L || currentVersionCode > previousLastSeenCode) {
            PrefsManager.setLastSeenVersionCode(this, currentVersionCode);
        }
        AppCompatDelegate.setDefaultNightMode(
                PrefsManager.isDarkMode()
                        ? AppCompatDelegate.MODE_NIGHT_YES
                        : AppCompatDelegate.MODE_NIGHT_NO
        );
        super.onCreate(state);
        long now = SystemClock.elapsedRealtime();
        DebugLog.add("Perf: MainActivity.superOnCreate " + (now - stepMs) + "ms");
        stepMs = now;

        setContentView(R.layout.activity_main);
        now = SystemClock.elapsedRealtime();
        DebugLog.add("Perf: MainActivity.setContentView " + (now - stepMs) + "ms");
        stepMs = now;

        bind();
        guardianAccess = new GuardianAccessController(this, this::refreshGuardianGates);
        logo.setOnLongClickListener(view -> {
            guardianAccess.openHiddenEntry();
            return true;
        });

        if (state != null) {
            currentTab = state.getInt("current_tab", 0);
            restrictedDialogDismissed = state.getBoolean("restricted_dialog_dismissed", false);
            startupModalsChecked = state.getBoolean("startup_modals_checked", false);
        }

        setupTabs();
        ensureFragments();
        pendingTiersBackCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                Fragment tiers = getSupportFragmentManager().findFragmentByTag(tag(1));
                if (currentTab == 1 && tiers instanceof AppTiersFragment) {
                    AppTiersFragment atf = (AppTiersFragment) tiers;
                    if (atf.isSearchPanelOpen()) {
                        atf.closeSearchPanelAndClearFocus();
                        return;
                    }
                    if (atf.hasPendingChanges()) {
                        atf.confirmLeave(() -> {
                            pendingTiersBackCallback.setEnabled(false);
                            getOnBackPressedDispatcher().onBackPressed();
                        });
                        return;
                    }
                }
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
            }
        };
        getOnBackPressedDispatcher().addCallback(this, pendingTiersBackCallback);
        updatePendingTiersBackCallback();
        now = SystemClock.elapsedRealtime();
        DebugLog.add("Perf: MainActivity.bindAndFragments " + (now - stepMs) + "ms");
        stepMs = now;

        applyTopAndNavColors();
        updateBellVisibility(currentTab == 0, false);
        updateNavColors(currentTab);
        moveNavIndicator(currentTab, false);
        now = SystemClock.elapsedRealtime();
        DebugLog.add("Perf: MainActivity.colorsAndNav " + (now - stepMs) + "ms");

        attachRecreateOverlayAndFirstDrawHook(state, onCreateStartMs);

        boolean privacyAccepted = PrefsManager.isPrivacyAccepted(this);
        updatePrivacyGateContentVisibility(privacyAccepted);
        if (!privacyAccepted) {
            if (!privacyGateLaunched) {
                launchPrivacyFirstRun();
            }
        } else {
            if (!requestNotificationPermissionIfNeeded()) {
                maybeShowRestrictedSettingsDialog();
            }
            if (state == null) {
                scheduleReleasesRefreshIfNeeded();
            }
        }
        updateBell();
        badgeHandler.postDelayed(badgeRefresh, 5000);
        DebugLog.add("Perf: MainActivity.onCreate end total=" + (SystemClock.elapsedRealtime() - onCreateStartMs) + "ms");
    }

    private void attachRecreateOverlayAndFirstDrawHook(@Nullable Bundle state, long onCreateStartMs) {
        final FrameLayout contentFrame = findViewById(android.R.id.content);
        Bitmap overlayBmp = consumeRecreateOverlayBitmap();
        boolean useCircle = recreateUseCircle;
        float tapX = recreateTapX;
        float tapY = recreateTapY;
        clearPendingRecreateMeta();
        boolean animateIn = AnimUtils.areAnimationsEnabled(this);

        if (state != null && state.getBoolean("smooth_recreate", false)
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            boolean useOsAnim = animateIn && overlayBmp == null;
            overrideActivityTransition(
                    OVERRIDE_TRANSITION_OPEN,
                    useOsAnim ? R.anim.theme_fade_in : 0,
                    useOsAnim ? R.anim.theme_fade_out : 0
            );
        }

        if (overlayBmp != null && contentFrame != null && animateIn) {
            activeOverlayBitmap = overlayBmp;
            AnimUtils.ThemeRevealOverlayView overlay = new AnimUtils.ThemeRevealOverlayView(
                    this, overlayBmp, useCircle, tapX, tapY
            );
            contentFrame.addView(overlay, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
            ));
            activeOverlayView = overlay;
        } else if (overlayBmp != null && !overlayBmp.isRecycled()) {
            overlayBmp.recycle();
        }

        if (contentFrame != null) {
            firstDrawLogged = false;
            contentFrame.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    ViewTreeObserver vto = contentFrame.getViewTreeObserver();
                    if (vto.isAlive()) {
                        vto.removeOnPreDrawListener(this);
                    }
                    if (!firstDrawLogged) {
                        firstDrawLogged = true;
                        long now = SystemClock.elapsedRealtime();
                        long sinceRecreate = recreateTriggeredElapsedMs > 0L ? (now - recreateTriggeredElapsedMs) : -1L;
                        recreateTriggeredElapsedMs = -1L;
                        DebugLog.add("Perf: MainActivity.firstDraw sinceOnCreate=" + (now - onCreateStartMs) + "ms"
                                + (sinceRecreate >= 0L ? " sinceRecreate=" + sinceRecreate + "ms" : ""));
                    }
                    if (activeOverlayView != null) {
                        final AnimUtils.ThemeRevealOverlayView targetOverlay = activeOverlayView;
                        pendingOverlayStart = () -> {
                            pendingOverlayStart = null;
                            if (activeOverlayView == targetOverlay) {
                                fadeOutAndRecycleOverlay();
                            }
                        };
                        contentFrame.post(pendingOverlayStart);
                    }
                    return true;
                }
            });
        }
    }

    private void fadeOutAndRecycleOverlay() {
        final AnimUtils.ThemeRevealOverlayView overlay = activeOverlayView;
        if (overlay == null) return;
        if (isFinishing() || isDestroyed() || !AnimUtils.areAnimationsEnabled(this)) {
            cleanupActiveOverlay();
            return;
        }
        overlay.start(() -> {
            if (activeOverlayView == overlay) {
                cleanupActiveOverlay();
            }
        });
    }

    private void cleanupActiveOverlay() {
        if (pendingOverlayStart != null) {
            View content = findViewById(android.R.id.content);
            if (content != null) {
                content.removeCallbacks(pendingOverlayStart);
            }
            pendingOverlayStart = null;
        }
        if (activeOverlayView != null) {
            activeOverlayView.cancelAndRelease();
            ViewParent parent = activeOverlayView.getParent();
            if (parent instanceof ViewGroup) {
                ((ViewGroup) parent).removeView(activeOverlayView);
            }
            activeOverlayView = null;
        }
        if (activeOverlayBitmap != null) {
            if (!activeOverlayBitmap.isRecycled()) {
                activeOverlayBitmap.recycle();
            }
            activeOverlayBitmap = null;
        }
    }

    @Nullable
    private static Bitmap consumeRecreateOverlayBitmap() {
        Bitmap bmp = recreateOverlayBitmap;
        recreateOverlayBitmap = null;
        return bmp;
    }

    private static void clearPendingRecreateMeta() {
        recreateUseCircle = false;
        recreateTapX = -1f;
        recreateTapY = -1f;
    }

    private static void clearPendingRecreateBitmap() {
        if (recreateOverlayBitmap != null) {
            if (!recreateOverlayBitmap.isRecycled()) {
                recreateOverlayBitmap.recycle();
            }
            recreateOverlayBitmap = null;
        }
        clearPendingRecreateMeta();
    }

    private void bind() {
        indicator = findViewById(R.id.navPillIndicator);
        floatingNavContainer = findViewById(R.id.floatingNavContainer);
        fragmentContainerView = findViewById(R.id.fragmentContainer);
        navItemsView = findViewById(R.id.layoutNavItems);
        logo = findViewById(R.id.ivAppLogo);
        subTag = findViewById(R.id.tvAppSubTag);
        navLabels[0] = findViewById(R.id.tvNavHome);
        navLabels[1] = findViewById(R.id.tvNavTiers);
        navLabels[2] = findViewById(R.id.tvNavRoutine);
        navLabels[3] = findViewById(R.id.tvNavSettings);
        bell = findViewById(R.id.btnNotificationBell);
        badge = findViewById(R.id.tvBellBadge);
        bellIcon = findViewById(R.id.ivBellIcon);
        moreBtn = findViewById(R.id.btnAppTiersMore);
        if (moreBtn != null) {
            moreBtn.setImageDrawable(new MenuCloseDrawable(this));
        }

        if (floatingNavContainer != null) {
            floatingNavContainer.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
            floatingNavContainer.setClipToOutline(true);
        }
    }

    private void updatePrivacyGateContentVisibility(boolean visible) {
        View contentFrame = findViewById(android.R.id.content);
        if (contentFrame != null) {
            contentFrame.setVisibility(visible ? View.VISIBLE : View.INVISIBLE);
        }
    }

    private void scheduleReleasesRefreshIfNeeded() {
        if (releasesRefreshScheduled) {
            return;
        }
        releasesRefreshScheduled = true;
        badgeHandler.postDelayed(() -> {
            if (!isFinishing() && !isDestroyed() && PrefsManager.isPrivacyAccepted(this)) {
                MessageManager.refreshReleases(this);
                UsageRepository.scheduleDailySnapshotIfNeeded(getApplicationContext());
                AppTierManager.scheduleDailyAutoTierPassIfNeeded(getApplicationContext());
            }
        }, 1500L);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (!PrefsManager.isPrivacyAccepted(this)) {
            privacyGateLaunched = false;
            updatePrivacyGateContentVisibility(false);
            launchPrivacyFirstRun();
        }
    }

    private void launchPrivacyFirstRun() {
        if (isFinishing() || isDestroyed() || privacyGateLaunched) {
            return;
        }
        privacyGateLaunched = true;
        Intent intent = new Intent(this, PrivacyActivity.class);
        intent.putExtra(PrivacyActivity.EXTRA_REQUIRE_CONSENT, true);
        intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        privacyLauncher.launch(intent);
        if (!AnimUtils.areAnimationsEnabled(this)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0);
            } else {
                overridePendingTransition(0, 0);
            }
        }
    }

    private boolean requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            awaitingNotificationPermission = true;
            ActivityCompat.requestPermissions(
                    this,
                    new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQ_POST_NOTIFICATIONS
            );
            return true;
        }
        return false;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_POST_NOTIFICATIONS) {
            awaitingNotificationPermission = false;
            maybeShowRestrictedSettingsDialog();
            checkPendingUpdateInstall();
        }
    }

    private void maybeShowRestrictedSettingsDialog() {
        if (isFinishing() || isDestroyed() || restrictedDialogDismissed) {
            DebugLog.add("POPUP suppressed reason="
                    + (restrictedDialogDismissed ? "user_dismissed" : "finishing_or_destroyed")
                    + " src=MainActivity");
            return;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            DebugLog.add("POPUP suppressed reason=pre_api33 src=MainActivity");
            return;
        }
        if (accWatcher == null) {
            accWatcher = new AccessibilityStatus.Watcher(this);
        }
        final boolean alreadyWaiting = accWatcher.isWaiting();
        accWatcher.evaluate(new AccessibilityStatus.Callback() {
            @Override
            public void onEnabled() {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                boolean wasShowing = restrictedSettingsDialog != null && restrictedSettingsDialog.isShowing();
                if (wasShowing) {
                    DebugLog.add("POPUP dismissed reason=enabled src=MainActivity");
                    restrictedSettingsDialog.dismiss();
                    restrictedSettingsDialog = null;
                    checkPendingUpdateInstall();
                } else {
                    DebugLog.add("POPUP suppressed reason=acc_enabled src=MainActivity");
                    if (alreadyWaiting) {
                        checkPendingUpdateInstall();
                    }
                }
            }

            @Override
            public void onDisabled() {
                if (isFinishing() || isDestroyed() || restrictedDialogDismissed) {
                    return;
                }
                if (isAnyStartupDialogShowing()) {
                    DebugLog.add("POPUP suppressed reason=already_showing src=MainActivity");
                    return;
                }
                restrictedSettingsDialog = SettingsFragment.showRestrictedSettingsDialog(
                        MainActivity.this,
                        () -> {
                            restrictedDialogDismissed = true;
                            restrictedSettingsDialog = null;
                            checkPendingUpdateInstall();
                        }
                );
            }

            @Override
            public void onStartTimedOut() {
                if (isFinishing() || isDestroyed() || restrictedDialogDismissed) {
                    return;
                }
                if (isAnyStartupDialogShowing()) {
                    DebugLog.add("POPUP suppressed reason=already_showing src=MainActivity");
                    return;
                }
                restrictedSettingsDialog = SettingsFragment.showAccessibilityStartTimeoutDialog(
                        MainActivity.this,
                        () -> {
                            restrictedDialogDismissed = true;
                            restrictedSettingsDialog = null;
                            checkPendingUpdateInstall();
                        }
                );
            }
        });
        if (accWatcher.isWaiting() && !alreadyWaiting) {
            DebugLog.add("POPUP suppressed reason=acc_starting src=MainActivity");
        }
    }

    private void checkPendingUpdateInstall() {
        if (isFinishing() || isDestroyed() || awaitingNotificationPermission) {
            return;
        }
        if (restrictedSettingsDialog != null && restrictedSettingsDialog.isShowing()) {
            return;
        }
        if (pendingInstallDialog != null && pendingInstallDialog.isShowing()) {
            return;
        }

        if (!UpdateManager.hasPendingInstall(this)) {
            maybeShowStartupModals();
            return;
        }
        final Context appCtx = getApplicationContext();
        IO_EXEC.execute(() -> {
            UpdateManager.PendingUpdate pending = UpdateManager.getValidPendingUpdate(appCtx);
            if (pending == null) {
                badgeHandler.post(this::maybeShowStartupModals);
                return;
            }
            badgeHandler.post(() -> showPendingInstallDialog(pending));
        });
    }

    private void showPendingInstallDialog(UpdateManager.PendingUpdate pending) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (restrictedSettingsDialog != null && restrictedSettingsDialog.isShowing()) {
            return;
        }
        if (pendingInstallDialog != null && pendingInstallDialog.isShowing()) {
            return;
        }

        int pad = ThemePaletteManager.dpToPx(this, 20);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText(R.string.update_ready_install_title);
        title.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        title.setTextSize(18f);
        title.setTypeface(null, Typeface.BOLD);
        root.addView(title);

        TextView message = new TextView(this);
        message.setText(pending.versionName.isEmpty()
                ? getString(R.string.update_ready_install_message)
                : getString(R.string.update_ready_install_message_version,
                        BengaliDateFormat.digits(this, pending.versionName)));
        message.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        message.setTextSize(13f);
        message.setLineSpacing(0f, 1.25f);
        LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        msgLp.topMargin = ThemePaletteManager.dpToPx(this, 10);
        root.addView(message, msgLp);

        MaterialButton installBtn = new MaterialButton(this);
        installBtn.setAllCaps(false);
        installBtn.setText(R.string.btn_install);
        installBtn.setTextColor(Color.WHITE);
        ThemePaletteManager.applyAccentBackground(installBtn, 14);
        LinearLayout.LayoutParams installLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ThemePaletteManager.dpToPx(this, 44)
        );
        installLp.topMargin = ThemePaletteManager.dpToPx(this, 16);
        root.addView(installBtn, installLp);

        MaterialButton dismissBtn = new MaterialButton(this);
        dismissBtn.setAllCaps(false);
        dismissBtn.setText(R.string.btn_dismiss);
        ThemePaletteManager.applyNeutralOutline(dismissBtn, 14);
        AnimUtils.attachPress(installBtn, dismissBtn);
        LinearLayout.LayoutParams dismissLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ThemePaletteManager.dpToPx(this, 42)
        );
        dismissLp.topMargin = ThemePaletteManager.dpToPx(this, 10);
        root.addView(dismissBtn, dismissLp);

        AlertDialog dialog = new MaterialAlertDialogBuilder(this, R.style.ThemeOverlay_PorteBo_Dialog)
                .setView(root)
                .create();

        installBtn.setOnClickListener(v -> {
            UpdateManager.clearPendingInstall(MainActivity.this);
            dialog.dismiss();
            pendingInstallDialog = null;
            UpdateManager.installApk(MainActivity.this, pending.apkFile);
        });

        dismissBtn.setOnClickListener(v -> {
            UpdateManager.clearPendingInstall(MainActivity.this);
            dialog.dismiss();
            pendingInstallDialog = null;
            maybeShowStartupModals();
        });

        dialog.setOnCancelListener(d -> {
            UpdateManager.clearPendingInstall(MainActivity.this);
            pendingInstallDialog = null;
            maybeShowStartupModals();
        });

        ThemePaletteManager.styleDialog(dialog, this);
        dialog.show();
        pendingInstallDialog = dialog;
    }

    private boolean isAnyStartupDialogShowing() {
        return (restrictedSettingsDialog != null && restrictedSettingsDialog.isShowing())
                || (pendingInstallDialog != null && pendingInstallDialog.isShowing())
                || (tiersReminderDialog != null && tiersReminderDialog.isShowing())
                || (setupCompleteDialog != null && setupCompleteDialog.isShowing());
    }

    private void maybeShowStartupModals() {
        if (startupModalsChecked || isFinishing() || isDestroyed()
                || awaitingNotificationPermission || isAnyStartupDialogShowing()) {
            return;
        }
        if (getSupportFragmentManager().isStateSaved()) {
            return;
        }
        startupModalsChecked = true;
        if (!PrefsManager.isSetupCompleteShown(this)) {
            maybeCheckSetupCompleteDialog(true);
            return;
        }
        maybeCheckTiersReminder();
    }

    private boolean isFreshInstall() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return Math.abs(info.lastUpdateTime - info.firstInstallTime) < 5_000L;
        } catch (Exception ignored) {
            return true;
        }
    }

    private void maybeCheckSetupCompleteDialog(boolean fallbackToTiersReminder) {
        if (checkingSetupComplete || isFinishing() || isDestroyed()
                || awaitingNotificationPermission || isAnyStartupDialogShowing()
                || PrefsManager.isSetupCompleteShown(this)) {
            return;
        }
        if (getSupportFragmentManager().isStateSaved()) {
            return;
        }
        checkingSetupComplete = true;
        final Context appCtx = getApplicationContext();
        IO_EXEC.execute(() -> {
            boolean allEnabled = SettingsFragment.isAccessibilityEnabled(appCtx)
                    && Settings.canDrawOverlays(appCtx)
                    && NotificationMuteHelper.isNotificationAccessGranted(appCtx);
            badgeHandler.post(() -> {
                checkingSetupComplete = false;
                if (isFinishing() || isDestroyed() || awaitingNotificationPermission
                        || isAnyStartupDialogShowing() || getSupportFragmentManager().isStateSaved()
                        || PrefsManager.isSetupCompleteShown(MainActivity.this)) {
                    return;
                }
                if (allEnabled) {
                    showSetupCompleteDialog();
                } else if (fallbackToTiersReminder) {
                    maybeCheckTiersReminder();
                }
            });
        });
    }

    private void showSetupCompleteDialog() {
        if (isFinishing() || isDestroyed() || isAnyStartupDialogShowing()
                || PrefsManager.isSetupCompleteShown(this)) {
            return;
        }

        int pad = ThemePaletteManager.dpToPx(this, 20);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(pad, pad, pad, pad);

        SuccessTickView tickView = new SuccessTickView(this);
        int tickSize = ThemePaletteManager.dpToPx(this, 48);
        LinearLayout.LayoutParams tickLp = new LinearLayout.LayoutParams(tickSize, tickSize);
        tickLp.bottomMargin = ThemePaletteManager.dpToPx(this, 14);
        root.addView(tickView, tickLp);

        TextView title = new TextView(this);
        title.setText(R.string.setup_complete_title);
        title.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        title.setTextSize(18f);
        title.setTypeface(null, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        TextView message = new TextView(this);
        message.setText(R.string.setup_complete_message);
        message.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        message.setTextSize(13f);
        message.setLineSpacing(0f, 1.25f);
        message.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        msgLp.topMargin = ThemePaletteManager.dpToPx(this, 8);
        root.addView(message, msgLp);

        MaterialButton openTiersBtn = new MaterialButton(this);
        openTiersBtn.setAllCaps(false);
        openTiersBtn.setText(R.string.setup_complete_btn_open_tiers);
        openTiersBtn.setTextColor(Color.WHITE);
        ThemePaletteManager.applyAccentBackground(openTiersBtn, 14);
        LinearLayout.LayoutParams openLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ThemePaletteManager.dpToPx(this, 44)
        );
        openLp.topMargin = ThemePaletteManager.dpToPx(this, 18);
        root.addView(openTiersBtn, openLp);

        MaterialButton laterBtn = new MaterialButton(this);
        laterBtn.setAllCaps(false);
        laterBtn.setText(R.string.setup_complete_btn_later);
        ThemePaletteManager.applyNeutralOutline(laterBtn, 14);
        AnimUtils.attachPress(openTiersBtn, laterBtn);
        LinearLayout.LayoutParams laterLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ThemePaletteManager.dpToPx(this, 42)
        );
        laterLp.topMargin = ThemePaletteManager.dpToPx(this, 10);
        root.addView(laterBtn, laterLp);

        AlertDialog dialog = new MaterialAlertDialogBuilder(this, R.style.ThemeOverlay_PorteBo_Dialog)
                .setView(root)
                .create();

        openTiersBtn.setOnClickListener(v -> {
            dialog.dismiss();
            setupCompleteDialog = null;
            switchFragment(1);
        });

        laterBtn.setOnClickListener(v -> {
            dialog.dismiss();
            setupCompleteDialog = null;
        });

        dialog.setOnCancelListener(d -> setupCompleteDialog = null);
        dialog.setOnDismissListener(d -> {
            if (setupCompleteDialog == dialog) {
                setupCompleteDialog = null;
            }
        });

        ThemePaletteManager.styleDialog(dialog, this);
        PrefsManager.markSetupCompleteShown(this);
        dialog.show();
        tickView.post(tickView::play);
        setupCompleteDialog = dialog;
    }

    private void maybeCheckTiersReminder() {
        if (checkingTiersReminder || isFinishing() || isDestroyed() || isAnyStartupDialogShowing()) {
            return;
        }
        if (currentTab == 1
                || PrefsManager.isAnyHomeCardVisible(this)
                || PrefsManager.hasChangedTier(this)
                || PrefsManager.getTiersReminderCount(this) >= 3
                || PrefsManager.wasTiersReminderShownToday(this)
                || LockdownManager.isLockdownActive(this)) {
            return;
        }
        checkingTiersReminder = true;
        final Context appCtx = getApplicationContext();
        AppTierManager.getAllAppsAsync(appCtx, apps -> {
            checkingTiersReminder = false;
            if (isFinishing() || isDestroyed() || awaitingNotificationPermission || isAnyStartupDialogShowing()) {
                return;
            }
            if (getSupportFragmentManager().isStateSaved()) {
                return;
            }
            if (currentTab == 1
                    || PrefsManager.isAnyHomeCardVisible(MainActivity.this)
                    || PrefsManager.hasChangedTier(MainActivity.this)
                    || PrefsManager.getTiersReminderCount(MainActivity.this) >= 3
                    || PrefsManager.wasTiersReminderShownToday(MainActivity.this)
                    || LockdownManager.isLockdownActive(MainActivity.this)) {
                return;
            }
            if (apps == null || apps.isEmpty()) {
                return;
            }
            for (AppItem item : apps) {
                if (item != null && (item.getTier() == AppItem.Tier.GREYLIST
                        || item.getTier() == AppItem.Tier.BLACKLIST)) {
                    PrefsManager.markTierChanged(MainActivity.this);
                    return;
                }
            }
            PrefsManager.recordTiersReminderShown(MainActivity.this);
            showTiersReminderDialog();
        });
    }

    private void showTiersReminderDialog() {
        if (isFinishing() || isDestroyed() || isAnyStartupDialogShowing()) {
            return;
        }

        int pad = ThemePaletteManager.dpToPx(this, 20);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText(R.string.tiers_reminder_title);
        title.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        title.setTextSize(18f);
        title.setTypeface(null, Typeface.BOLD);
        root.addView(title);

        TextView message = new TextView(this);
        message.setText(R.string.tiers_reminder_message);
        message.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        message.setTextSize(13f);
        message.setLineSpacing(0f, 1.25f);
        LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        msgLp.topMargin = ThemePaletteManager.dpToPx(this, 10);
        root.addView(message, msgLp);

        MaterialButton chooseBtn = new MaterialButton(this);
        chooseBtn.setAllCaps(false);
        chooseBtn.setText(R.string.tiers_reminder_btn_choose);
        chooseBtn.setTextColor(Color.WHITE);
        ThemePaletteManager.applyAccentBackground(chooseBtn, 14);
        LinearLayout.LayoutParams chooseLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ThemePaletteManager.dpToPx(this, 44)
        );
        chooseLp.topMargin = ThemePaletteManager.dpToPx(this, 16);
        root.addView(chooseBtn, chooseLp);

        MaterialButton laterBtn = new MaterialButton(this);
        laterBtn.setAllCaps(false);
        laterBtn.setText(R.string.tiers_reminder_btn_later);
        ThemePaletteManager.applyNeutralOutline(laterBtn, 14);
        AnimUtils.attachPress(chooseBtn, laterBtn);
        LinearLayout.LayoutParams laterLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ThemePaletteManager.dpToPx(this, 42)
        );
        laterLp.topMargin = ThemePaletteManager.dpToPx(this, 10);
        root.addView(laterBtn, laterLp);

        AlertDialog dialog = new MaterialAlertDialogBuilder(this, R.style.ThemeOverlay_PorteBo_Dialog)
                .setView(root)
                .create();

        chooseBtn.setOnClickListener(v -> {
            dialog.dismiss();
            tiersReminderDialog = null;
            switchFragment(1);
        });

        laterBtn.setOnClickListener(v -> {
            dialog.dismiss();
            tiersReminderDialog = null;
        });

        dialog.setOnCancelListener(d -> tiersReminderDialog = null);
        dialog.setOnDismissListener(d -> {
            if (tiersReminderDialog == dialog) {
                tiersReminderDialog = null;
            }
        });

        ThemePaletteManager.styleDialog(dialog, this);
        dialog.show();
        tiersReminderDialog = dialog;
    }

    public void applyTopAndNavColors() {
        if (logo != null) {
            ThemePaletteManager.applyLogo(logo, 10);
        }
        if (subTag != null) {
            ThemePaletteManager.applyAccentText(subTag);
        }
        if (badge != null) {
            ThemePaletteManager.applyAccentBackground(badge, 8);
        }

        if (navLabels[0] != null) navLabels[0].setText(R.string.nav_home);
        if (navLabels[1] != null) navLabels[1].setText(R.string.nav_app_tiers);
        if (navLabels[2] != null) navLabels[2].setText(R.string.nav_routine);
        if (navLabels[3] != null) navLabels[3].setText(R.string.nav_settings);

        if (indicator != null) {
            int primary = ThemePaletteManager.resolvePrimaryColor(this);
            GradientDrawable pillBg = new GradientDrawable();
            pillBg.setShape(GradientDrawable.RECTANGLE);
            pillBg.setCornerRadius(ThemePaletteManager.dpToPx(this, 22));
            pillBg.setColor(PrefsManager.isDarkMode()
                    ? 0xFF1E293B
                    : ColorUtils.setAlphaComponent(primary, 26));
            indicator.setBackground(pillBg);
        }
        updateNavColors(currentTab);
    }

    private void updateNavColors(int activeIndex) {
        int activeColor = ThemePaletteManager.resolvePrimaryColor(this);
        int inactiveColor = ContextCompat.getColor(this, R.color.text_secondary);
        for (int i = 0; i < navLabels.length; i++) {
            if (navLabels[i] != null) {
                navLabels[i].setTextColor(i == activeIndex ? activeColor : inactiveColor);
            }
        }
    }

    @Nullable
    private static Bitmap captureCanvasSnapshot(@Nullable View content) {
        if (content == null || !content.isLaidOut() || content.getWidth() <= 0 || content.getHeight() <= 0) {
            return null;
        }
        try {
            Bitmap bmp = Bitmap.createBitmap(content.getWidth(), content.getHeight(), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            content.draw(canvas);
            return bmp;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void captureRecreateSnapshotIfEnabled() {
        clearPendingRecreateBitmap();
        if (!AnimUtils.areAnimationsEnabled(this)) {
            return;
        }
        View content = findViewById(android.R.id.content);
        recreateOverlayBitmap = captureCanvasSnapshot(content);
    }

    @Override
    public void recreate() {
        if (recreatingForTheme || isFinishing() || isDestroyed()) {
            return;
        }
        recreatingForTheme = true;
        flushTabExitAnimations();
        boolean animate = AnimUtils.areAnimationsEnabled(this);
        pendingSmoothRecreate = animate;
        if (recreateTriggeredElapsedMs <= 0L) {
            recreateTriggeredElapsedMs = SystemClock.elapsedRealtime();
            DebugLog.add("Perf: recreate() triggered");
        }
        if (animate && recreateOverlayBitmap == null) {
            captureRecreateSnapshotIfEnabled();
        }
        boolean hasSnapshot = animate && recreateOverlayBitmap != null;
        super.recreate();
        applyRecreateTransition(animate && !hasSnapshot);
    }

    public void recreateSmoothly() {
        recreateSmoothly(null);
    }

    public void recreateSmoothly(@Nullable Runnable beforeRecreate) {
        recreateWithReveal(null, beforeRecreate);
    }

    public void recreateWithReveal(@Nullable View originView, @Nullable Runnable beforeRecreate) {
        startRecreateTransition(true, originView, beforeRecreate);
    }

    public void recreateWithCrossfade(@Nullable Runnable beforeRecreate) {
        startRecreateTransition(false, null, beforeRecreate);
    }

    private void startRecreateTransition(
            boolean circleReveal,
            @Nullable View originView,
            @Nullable Runnable beforeRecreate
    ) {
        if (recreatingForTheme || captureInProgress || isFinishing() || isDestroyed()) {
            return;
        }
        if (!AnimUtils.areAnimationsEnabled(this)) {
            cleanupActiveOverlay();
            clearPendingRecreateBitmap();
            pendingSmoothRecreate = false;
            flushTabExitAnimations();
            recreateTriggeredElapsedMs = SystemClock.elapsedRealtime();
            if (beforeRecreate != null) {
                beforeRecreate.run();
            }
            if (!recreatingForTheme) {
                recreate();
            }
            return;
        }

        final View content = findViewById(android.R.id.content);
        float cx = -1f;
        float cy = -1f;
        if (circleReveal && content != null && content.isLaidOut()
                && content.getWidth() > 0 && content.getHeight() > 0) {
            if (originView != null && originView.isAttachedToWindow()
                    && originView.getWidth() > 0 && originView.getHeight() > 0) {
                int[] contentLoc = new int[2];
                int[] originLoc = new int[2];
                content.getLocationInWindow(contentLoc);
                originView.getLocationInWindow(originLoc);
                cx = (originLoc[0] - contentLoc[0]) + originView.getWidth() / 2f;
                cy = (originLoc[1] - contentLoc[1]) + originView.getHeight() / 2f;
            } else {
                cx = content.getWidth() / 2f;
                cy = content.getHeight() / 2f;
            }
        }
        final float tapX = cx;
        final float tapY = cy;
        final int captureToken = ++sPendingCaptureToken;
        captureInProgress = true;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && content != null
                && content.isLaidOut() && content.getWidth() > 0 && content.getHeight() > 0) {
            Window window = getWindow();
            if (window != null) {
                try {
                    int[] loc = new int[2];
                    content.getLocationInWindow(loc);
                    int w = content.getWidth();
                    int h = content.getHeight();
                    Rect srcRect = new Rect(loc[0], loc[1], loc[0] + w, loc[1] + h);
                    Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                    PixelCopy.request(window, srcRect, bmp, copyResult -> {
                        if (captureToken != sPendingCaptureToken || isFinishing()
                                || isDestroyed() || recreatingForTheme) {
                            if (!bmp.isRecycled()) {
                                bmp.recycle();
                            }
                            captureInProgress = false;
                            return;
                        }
                        if (copyResult == PixelCopy.SUCCESS) {
                            finishCaptureAndRecreate(bmp, circleReveal, tapX, tapY, beforeRecreate);
                        } else {
                            if (!bmp.isRecycled()) {
                                bmp.recycle();
                            }
                            finishCaptureAndRecreate(
                                    captureCanvasSnapshot(content),
                                    circleReveal,
                                    tapX,
                                    tapY,
                                    beforeRecreate
                            );
                        }
                    }, uiHandler);
                    return;
                } catch (Throwable ignored) {
                }
            }
        }

        finishCaptureAndRecreate(
                captureCanvasSnapshot(content),
                circleReveal,
                tapX,
                tapY,
                beforeRecreate
        );
    }

    private void finishCaptureAndRecreate(
            @Nullable Bitmap capturedBmp,
            boolean circleReveal,
            float tapX,
            float tapY,
            @Nullable Runnable beforeRecreate
    ) {
        captureInProgress = false;
        if (recreatingForTheme || isFinishing() || isDestroyed()) {
            if (capturedBmp != null && !capturedBmp.isRecycled()) {
                capturedBmp.recycle();
            }
            return;
        }
        cleanupActiveOverlay();
        clearPendingRecreateBitmap();
        recreateOverlayBitmap = capturedBmp;
        recreateUseCircle = circleReveal && capturedBmp != null;
        recreateTapX = tapX;
        recreateTapY = tapY;
        pendingSmoothRecreate = true;
        flushTabExitAnimations();
        recreateTriggeredElapsedMs = SystemClock.elapsedRealtime();
        DebugLog.add("Perf: recreateSmoothly triggered");
        if (beforeRecreate != null) {
            beforeRecreate.run();
        }
        if (!recreatingForTheme) {
            recreate();
        }
    }

    @SuppressWarnings("deprecation")
    private void applyRecreateTransition(boolean animate) {
        int enter = animate ? R.anim.theme_fade_in : 0;
        int exit = animate ? R.anim.theme_fade_out : 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, enter, exit);
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, enter, exit);
        } else {
            overridePendingTransition(enter, exit);
        }
    }

    private void setupTabs() {
        int[] navigationIds = {
                R.id.navTabHome,
                R.id.navTabTiers,
                R.id.navTabRoutine,
                R.id.navTabSettings
        };
        for (int index = 0; index < navigationIds.length; index++) {
            final int tabIndex = index;
            View tab = findViewById(navigationIds[index]);
            AnimUtils.attachPress(tab);
            tab.setOnClickListener(view -> switchFragment(tabIndex));
        }
        AnimUtils.attachPress(bell);
        bell.setOnClickListener(view -> {
            Runnable openNotifs = () -> {
                startActivity(new Intent(this, NotificationsActivity.class));
                if (!AnimUtils.areAnimationsEnabled(this)) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0);
                    } else {
                        overridePendingTransition(0, 0);
                    }
                }
            };
            if (currentTab == 1) {
                Fragment tiers = getSupportFragmentManager().findFragmentByTag(tag(1));
                if (tiers instanceof AppTiersFragment && ((AppTiersFragment) tiers).hasPendingChanges()) {
                    ((AppTiersFragment) tiers).confirmLeave(openNotifs);
                    return;
                }
            }
            openNotifs.run();
        });
        if (moreBtn != null) {
            AnimUtils.attachPress(moreBtn);
            moreBtn.setOnClickListener(view -> {
                Fragment tiers = getSupportFragmentManager().findFragmentByTag(tag(1));
                if (tiers instanceof AppTiersFragment) {
                    ((AppTiersFragment) tiers).showSortMenu(moreBtn);
                }
            });
        }
    }

    private Fragment create(int index) {
        switch (index) {
            case 0: return new HomeFragment();
            case 1: return new AppTiersFragment();
            case 2: return new RoutineFragment();
            default: return new SettingsFragment();
        }
    }

    private String tag(int index) {
        return "TAB_" + index;
    }

    private void ensureFragments() {
        FragmentManager manager = getSupportFragmentManager();
        FragmentTransaction transaction = manager.beginTransaction().setReorderingAllowed(true);
        for (int index = 0; index < 4; index++) {
            Fragment fragment = manager.findFragmentByTag(tag(index));
            if (index == currentTab) {
                if (fragment == null) {
                    fragment = create(index);
                    transaction.add(R.id.fragmentContainer, fragment, tag(index));
                } else {
                    transaction.show(fragment);
                }
                transaction.setMaxLifecycle(fragment, Lifecycle.State.RESUMED);
            } else if (fragment != null) {
                transaction.hide(fragment);
                transaction.setMaxLifecycle(fragment, Lifecycle.State.STARTED);
            }
        }
        transaction.commitNow();
    }

    public void switchFragment(int index) {
        FragmentManager manager = getSupportFragmentManager();
        if (index < 0 || index > 3 || index == currentTab || manager.isStateSaved()) {
            return;
        }
        if (currentTab == 1) {
            Fragment tiers = manager.findFragmentByTag(tag(1));
            if (tiers instanceof AppTiersFragment && ((AppTiersFragment) tiers).hasPendingChanges()) {
                ((AppTiersFragment) tiers).confirmLeave(() -> {
                    if (!isFinishing() && !isDestroyed() && !getSupportFragmentManager().isStateSaved()) {
                        showTab(index, true);
                    }
                });
                return;
            }
        }
        showTab(index, true);
    }

    public void updatePendingTiersBackCallback() {
        if (pendingTiersBackCallback == null) return;
        Fragment tiers = getSupportFragmentManager().findFragmentByTag(tag(1));
        boolean intercept = currentTab == 1
                && tiers instanceof AppTiersFragment
                && (((AppTiersFragment) tiers).hasPendingChanges()
                    || ((AppTiersFragment) tiers).isSearchPanelOpen());
        pendingTiersBackCallback.setEnabled(intercept);
    }

    public void openGuardianSetup() {
        if (!isFinishing() && !isDestroyed() && guardianAccess != null) {
            guardianAccess.openHiddenEntry();
        }
    }

    private void showTab(int index, boolean animate) {
        InfoPopover.dismiss();
        AppTierSortPopover.dismissImmediate();
        final int previousTab = currentTab;
        boolean forward = index >= previousTab;
        boolean shouldAnimate = animate && AnimUtils.areAnimationsEnabled(this);
        FragmentManager manager = getSupportFragmentManager();
        FragmentTransaction transaction = manager.beginTransaction().setReorderingAllowed(true);
        boolean createdNew = false;
        for (int tabIndex = 0; tabIndex < 4; tabIndex++) {
            Fragment fragment = manager.findFragmentByTag(tag(tabIndex));
            if (tabIndex == index) {
                tabAnimatingOut[tabIndex] = false;
                if (fragment == null) {
                    fragment = create(tabIndex);
                    transaction.add(R.id.fragmentContainer, fragment, tag(tabIndex));
                    createdNew = true;
                } else {
                    transaction.show(fragment);
                }
                transaction.setMaxLifecycle(fragment, Lifecycle.State.RESUMED);
            } else if (fragment != null) {
                if (!shouldAnimate || (tabIndex != previousTab && !tabAnimatingOut[tabIndex])) {
                    tabAnimatingOut[tabIndex] = false;
                    transaction.hide(fragment);
                }
                transaction.setMaxLifecycle(fragment, Lifecycle.State.STARTED);
            }
        }
        transaction.commitNow();
        currentTab = index;
        if (index == 2) {
            PrefsManager.markNewFeatureTargetOpened(this, NewFeatures.TargetScreen.ROUTINE);
        } else if (index == 3) {
            PrefsManager.markNewFeatureTargetOpened(this, NewFeatures.TargetScreen.SETTINGS);
        }
        if (index != 0) {
            homeBellSwungThisShow = false;
        }
        refreshGuardianGates();
        if (createdNew && ThemePaletteManager.isEyeComfortEnabled(this) && !isFinishing() && !isDestroyed()) {
            ThemePaletteManager.applyEyeComfortOverlay(MainActivity.this, false);
        }
        updateNavColors(index);
        updateBellVisibility(index == 0, shouldAnimate);
        updateMoreVisibility(index == 1, shouldAnimate);
        moveNavIndicator(index, shouldAnimate);
        animateTabViews(manager, index, previousTab, forward, shouldAnimate);
        updatePendingTiersBackCallback();
        if (index == 0) {
            maybeSwingBellForHome();
        }
    }

    private void animateTabViews(
            FragmentManager manager,
            int index,
            int previousTab,
            boolean forward,
            boolean shouldAnimate
    ) {
        float containerWidth = fragmentContainerView != null && fragmentContainerView.getWidth() > 0
                ? fragmentContainerView.getWidth()
                : getResources().getDisplayMetrics().widthPixels;
        float inOffset = containerWidth * 0.04f;
        float outOffset = containerWidth * 0.03f;

        for (int tabIndex = 0; tabIndex < 4; tabIndex++) {
            Fragment f = manager.findFragmentByTag(tag(tabIndex));
            if (f == null || f.getView() == null) continue;
            final View v = f.getView();

            if (tabIndex == index) {
                boolean wasMidTransition = v.getVisibility() == View.VISIBLE
                        && (v.getAlpha() < 0.999f || v.getTranslationX() != 0f || v.getScaleX() < 0.999f);
                v.animate().cancel();
                v.animate().setListener(null);
                tabAnimatingOut[tabIndex] = false;
                if (!shouldAnimate) {
                    v.setAlpha(1f);
                    v.setTranslationX(0f);
                    v.setScaleX(1f);
                    v.setScaleY(1f);
                } else {
                    if (!wasMidTransition) {
                        v.setAlpha(0f);
                        v.setTranslationX(forward ? inOffset : -inOffset);
                        v.setScaleX(0.985f);
                        v.setScaleY(0.985f);
                    }
                    v.bringToFront();
                    v.animate()
                            .alpha(1f)
                            .translationX(0f)
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(240L)
                            .setInterpolator(AnimUtils.FAST_OUT_SLOW_IN)
                            .setListener(null)
                            .start();
                }
            } else if (tabIndex == previousTab || tabAnimatingOut[tabIndex]) {
                if (!shouldAnimate) {
                    v.animate().cancel();
                    v.animate().setListener(null);
                    tabAnimatingOut[tabIndex] = false;
                    v.setAlpha(1f);
                    v.setTranslationX(0f);
                    v.setScaleX(1f);
                    v.setScaleY(1f);
                    hideInactiveTab(manager, tabIndex);
                } else if (v.getVisibility() == View.VISIBLE) {
                    v.animate().cancel();
                    tabAnimatingOut[tabIndex] = true;
                    final int exitTab = tabIndex;
                    v.animate()
                            .alpha(0f)
                            .translationX(forward ? -outOffset : outOffset)
                            .setDuration(200L)
                            .setInterpolator(AnimUtils.FAST_OUT_SLOW_IN)
                            .setListener(new AnimatorListenerAdapter() {
                                private boolean canceled = false;

                                @Override
                                public void onAnimationCancel(Animator animation) {
                                    canceled = true;
                                }

                                @Override
                                public void onAnimationEnd(Animator animation) {
                                    v.animate().setListener(null);
                                    if (canceled || !tabAnimatingOut[exitTab] || exitTab == currentTab) {
                                        return;
                                    }
                                    tabAnimatingOut[exitTab] = false;
                                    hideInactiveTab(getSupportFragmentManager(), exitTab);
                                }
                            })
                            .start();
                }
            }
        }
    }

    private void hideInactiveTab(FragmentManager manager, int tabIndex) {
        if (isFinishing() || isDestroyed() || manager.isStateSaved() || tabIndex == currentTab) return;
        Fragment f = manager.findFragmentByTag(tag(tabIndex));
        if (f == null) return;
        View v = f.getView();
        if (!f.isHidden()) {
            manager.beginTransaction().setReorderingAllowed(true).hide(f).commitNow();
        }
        if (v != null) {
            v.setAlpha(1f);
            v.setTranslationX(0f);
            v.setScaleX(1f);
            v.setScaleY(1f);
        }
    }

    private void flushTabExitAnimations() {
        FragmentManager manager = getSupportFragmentManager();
        if (manager.isStateSaved()) return;
        for (int tabIndex = 0; tabIndex < 4; tabIndex++) {
            Fragment f = manager.findFragmentByTag(tag(tabIndex));
            if (f != null && f.getView() != null) {
                View v = f.getView();
                v.animate().cancel();
                v.animate().setListener(null);
                v.setAlpha(1f);
                v.setTranslationX(0f);
                v.setScaleX(1f);
                v.setScaleY(1f);
            }
            if (tabIndex != currentTab) {
                tabAnimatingOut[tabIndex] = false;
                hideInactiveTab(manager, tabIndex);
            }
        }
    }

    private void moveNavIndicator(int index, boolean animate) {
        if (navItemsView == null || indicator == null) return;
        if (pendingIndicatorRunnable != null) {
            navItemsView.removeCallbacks(pendingIndicatorRunnable);
            pendingIndicatorRunnable = null;
        }
        Runnable applyPosition = () -> {
            pendingIndicatorRunnable = null;
            int totalWidth = navItemsView.getWidth();
            if (totalWidth <= 0) return;
            float tabWidth = totalWidth / 4f;
            int pillWidth = Math.max(ThemePaletteManager.dpToPx(this, 60), Math.round(tabWidth) - ThemePaletteManager.dpToPx(this, 6));
            if (indicator.getLayoutParams().width != pillWidth) {
                indicator.getLayoutParams().width = pillWidth;
                indicator.requestLayout();
            }
            float x = tabWidth * index + (tabWidth - pillWidth) / 2f;
            if (animate) {
                AnimUtils.animateX(indicator, x, 240L);
            } else {
                indicator.animate().cancel();
                indicator.setTranslationX(x);
            }
        };
        if (navItemsView.isLaidOut() && navItemsView.getWidth() > 0) {
            applyPosition.run();
        } else {
            pendingIndicatorRunnable = applyPosition;
            navItemsView.post(applyPosition);
        }
    }

    private void refreshGuardianGates() {
        if (isFinishing()) return;
        guardianHandler.removeCallbacks(guardianExpiry);
        FragmentManager manager = getSupportFragmentManager();
        Fragment home = manager.findFragmentByTag(tag(0));
        Fragment tiers = manager.findFragmentByTag(tag(1));
        Fragment routine = manager.findFragmentByTag(tag(2));
        Fragment settings = manager.findFragmentByTag(tag(3));
        if (home instanceof HomeFragment) ((HomeFragment) home).refreshAccess();
        if (tiers instanceof AppTiersFragment) ((AppTiersFragment) tiers).refreshAccess();
        if (routine instanceof RoutineFragment) ((RoutineFragment) routine).refreshAccess();
        if (settings instanceof SettingsFragment) ((SettingsFragment) settings).refreshAccess();
        if (ParentControlManager.isEnabled(this)) {
            long remaining = ParentControlManager.sessionRemainingMs();
            if (remaining > 0L) {
                guardianHandler.postDelayed(guardianExpiry, remaining + 100L);
            }
        }
    }

    private void updateBellVisibility(boolean visible, boolean animate) {
        if (bell == null) return;
        bell.animate().cancel();
        bell.setEnabled(visible);
        boolean shouldAnimate = animate && AnimUtils.areAnimationsEnabled(this);
        if (visible) {
            if (bell.getVisibility() == View.VISIBLE && bell.getAlpha() >= 1f) {
                return;
            }
            if (!shouldAnimate) {
                bell.setAlpha(1f);
                bell.setVisibility(View.VISIBLE);
                return;
            }
            if (bell.getVisibility() != View.VISIBLE) {
                bell.setAlpha(0f);
                bell.setVisibility(View.VISIBLE);
            }
            bell.animate()
                    .alpha(1f)
                    .setDuration(120L)
                    .withEndAction(null)
                    .start();
        } else {
            if (bell.getVisibility() == View.GONE) {
                bell.setAlpha(0f);
                return;
            }
            if (!shouldAnimate) {
                bell.setAlpha(0f);
                bell.setVisibility(View.GONE);
                return;
            }
            bell.animate()
                    .alpha(0f)
                    .setDuration(120L)
                    .withEndAction(() -> {
                        if (!isFinishing() && !isDestroyed() && currentTab != 0 && bell != null) {
                            bell.setVisibility(View.GONE);
                        }
                    })
                    .start();
        }
    }

    private void updateMoreVisibility(boolean visible, boolean animate) {
        if (moreBtn == null) return;
        moreBtn.animate().cancel();
        moreBtn.setEnabled(visible);
        boolean shouldAnimate = animate && AnimUtils.areAnimationsEnabled(this);
        if (visible) {
            if (moreBtn.getVisibility() == View.VISIBLE && moreBtn.getAlpha() >= 1f) {
                return;
            }
            if (!shouldAnimate) {
                moreBtn.setAlpha(1f);
                moreBtn.setVisibility(View.VISIBLE);
                return;
            }
            if (moreBtn.getVisibility() != View.VISIBLE) {
                moreBtn.setAlpha(0f);
                moreBtn.setVisibility(View.VISIBLE);
            }
            moreBtn.animate()
                    .alpha(1f)
                    .setDuration(120L)
                    .withEndAction(null)
                    .start();
        } else {
            if (moreBtn.getVisibility() == View.GONE) {
                moreBtn.setAlpha(0f);
                return;
            }
            if (!shouldAnimate) {
                moreBtn.setAlpha(0f);
                moreBtn.setVisibility(View.GONE);
                return;
            }
            moreBtn.animate()
                    .alpha(0f)
                    .setDuration(120L)
                    .withEndAction(() -> {
                        if (!isFinishing() && !isDestroyed() && currentTab != 1 && moreBtn != null) {
                            moreBtn.setVisibility(View.GONE);
                        }
                    })
                    .start();
        }
    }

    private void updateBell() {
        if (badge == null) return;
        int count = MessageManager.getUnreadCount(this);
        badge.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
        if (count > 0) {
            badge.setText(count > 99
                    ? getString(R.string.badge_max_count)
                    : BengaliDateFormat.digits(this, String.valueOf(count)));
        }
        maybeSwingBellForHome();
    }

    private void maybeSwingBellForHome() {
        if (bellIcon == null || currentTab != 0 || homeBellSwungThisShow) return;
        if (MessageManager.hasNewReleaseItem(this)) {
            homeBellSwungThisShow = true;
            if (bellIcon.isLaidOut()) {
                AnimUtils.swingBell(bellIcon);
            } else {
                bellIcon.post(() -> {
                    if (!isFinishing() && !isDestroyed() && currentTab == 0) {
                        AnimUtils.swingBell(bellIcon);
                    }
                });
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (restrictedSettingsDialog != null && restrictedSettingsDialog.isShowing()
                && (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || AccessibilityStatus.isEnabled(this))) {
            DebugLog.add("POPUP dismissed reason=enabled_on_resume src=MainActivity");
            restrictedSettingsDialog.dismiss();
            restrictedSettingsDialog = null;
        }
        applyTopAndNavColors();
        if (badge != null) {
            updateBell();
        }
        refreshGuardianGates();
        if (!PrefsManager.isPrivacyAccepted(this)) {
            updatePrivacyGateContentVisibility(false);
            if (!privacyGateLaunched) {
                launchPrivacyFirstRun();
            }
            return;
        }
        updatePrivacyGateContentVisibility(true);
        if (!awaitingNotificationPermission) {
            maybeShowRestrictedSettingsDialog();
        }
        checkPendingUpdateInstall();
        maybeCheckSetupCompleteDialog(false);
    }

    @Override
    protected void onPause() {
        if (accWatcher != null) {
            accWatcher.cancel();
        }
        InfoPopover.dismiss();
        AppTierSortPopover.dismissImmediate();
        homeBellSwungThisShow = false;
        flushTabExitAnimations();
        super.onPause();
    }

    @Override
    protected void onStop() {
        privacyGateLaunched = false;
        InfoPopover.dismiss();
        AppTierSortPopover.dismissImmediate();
        super.onStop();
        if (ParentControlManager.isEnabled(this)) {
            ParentControlManager.lock();
            guardianHandler.removeCallbacks(guardianExpiry);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("current_tab", currentTab);
        outState.putBoolean("restricted_dialog_dismissed", restrictedDialogDismissed);
        outState.putBoolean("startup_modals_checked", startupModalsChecked);
        outState.putBoolean("smooth_recreate", pendingSmoothRecreate);
    }

    @Override
    protected void onDestroy() {
        View content = findViewById(android.R.id.content);
        if (content != null) {
            content.animate().cancel();
        }
        if (accWatcher != null) {
            accWatcher.cancel();
            accWatcher = null;
        }
        if (restrictedSettingsDialog != null && restrictedSettingsDialog.isShowing()) {
            restrictedSettingsDialog.dismiss();
        }
        restrictedSettingsDialog = null;
        if (pendingInstallDialog != null && pendingInstallDialog.isShowing()) {
            pendingInstallDialog.dismiss();
        }
        pendingInstallDialog = null;
        if (tiersReminderDialog != null && tiersReminderDialog.isShowing()) {
            tiersReminderDialog.dismiss();
        }
        tiersReminderDialog = null;
        if (setupCompleteDialog != null && setupCompleteDialog.isShowing()) {
            setupCompleteDialog.dismiss();
        }
        setupCompleteDialog = null;
        if (navItemsView != null && pendingIndicatorRunnable != null) {
            navItemsView.removeCallbacks(pendingIndicatorRunnable);
            pendingIndicatorRunnable = null;
        }
        if (indicator != null) {
            indicator.animate().cancel();
        }
        if (bell != null) {
            bell.animate().cancel();
        }
        if (bellIcon != null) {
            bellIcon.clearAnimation();
            bellIcon.animate().cancel();
        }
        if (moreBtn != null) {
            moreBtn.animate().cancel();
            if (moreBtn.getDrawable() instanceof MenuCloseDrawable) {
                ((MenuCloseDrawable) moreBtn.getDrawable()).cancelAnimation();
            }
        }
        captureInProgress = false;
        if (!recreatingForTheme) {
            sPendingCaptureToken++;
            clearPendingRecreateBitmap();
        }
        InfoPopover.dismiss();
        AppTierSortPopover.dismissImmediate();
        cleanupActiveOverlay();
        badgeHandler.removeCallbacks(badgeRefresh);
        guardianHandler.removeCallbacks(guardianExpiry);
        super.onDestroy();
    }
}