package com.sakib.portebo.ui;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.transition.ChangeBounds;
import android.transition.Fade;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.TouchDelegate;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.animation.ValueAnimator;
import android.graphics.drawable.GradientDrawable;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.button.MaterialButton;
import com.sakib.portebo.R;
import com.sakib.portebo.data.AppTierManager;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.data.UsageRepository;
import com.sakib.portebo.lockdown.LockdownManager;
import com.sakib.portebo.model.AppItem;
import com.sakib.portebo.overlay.DebugLog;
import com.sakib.portebo.util.Motion;
import com.sakib.portebo.security.ParentControlManager;
import com.sakib.portebo.service.AlarmScheduler;
import com.sakib.portebo.ui.adapter.GreylistMonitorAdapter;
import com.sakib.portebo.update.UpdateManager;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.AppToast;
import com.sakib.portebo.util.BengaliDateFormat;
import com.sakib.portebo.util.UsageAccess;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class HomeFragment extends Fragment {
    private static final int USAGE_COLLAPSED_COUNT = 8;
    private static final int USAGE_SKELETON_COUNT = 5;
    private static final int GREY_COLLAPSED_COUNT = 4;
    private static final int COLOR_ACTIVE_GREEN = 0xFF10B981;
    private static final int COLOR_OFF_RED = 0xFFEF4444;
    private static final String CARD_GET_STARTED = "get_started";
    private static final String CARD_NEW_FEATURES_PREFIX = "new_features_";
    private static final int STEP_BIT_TIERS = 1;
    private static final int STEP_BIT_ROUTINE = 1 << 1;
    private static final int STEP_BIT_GUARDIAN = 1 << 2;
    private static final long GET_STARTED_DONE_HOLD_MS = 2000L;
    private static final long NEW_FEATURES_DONE_HOLD_MS = 1200L;
    private static final long DAY_MS = 24L * 60L * 60L * 1000L;

    private RecyclerView rvGrey;
    private GreylistMonitorAdapter grey;
    private TextView status, diagnostic, nextLockdown;
    private TextView stopTitle, stopSubtitle, greyTitle, greyDesc, greySeeMore;
    private TextView updatedNoticeTitle;
    private ImageButton greyInfoBtn, usageInfoBtn, updatedNoticeDismissBtn;
    private ChecklistCard cardHomeChecklist;
    private View cardUpdatedNotice;
    private View badge, cardStatus, cardStopTest;
    private MaterialButton toggleLockdown, previewStopButton, updatedSeeWhatsNewBtn;

    private View usageStateNoPermission, usageStateLoading, usageStateEmpty, usageStateContent;
    private View usagePeriodIndicator;
    private ViewGroup cardUsageDashboard;
    private LinearLayout llUsagePeriodTabs, llUsageSkeleton, llUsageRows;
    private TextView usageHeader, tabUsage24h, tabUsage7d, tabUsage30d;
    private TextView usagePermTitle, usagePermBody, usageEmptyText, usageDataSince;
    private MaterialButton btnAllowUsageAccess, btnUsageShowAll;
    private UsagePieView usagePieView;
    private final List<UsageRowHolder> usageRowPool = new ArrayList<>();
    private ValueAnimator skeletonPulseAnimator;
    private UsageRepository.Period currentUsagePeriod = UsageRepository.Period.LAST_24H;
    private UsageRepository.UsageReport currentUsageReport;
    private boolean usageExpanded = false;
    private boolean pendingUsageSweep = true;
    private boolean usageDashboardInitialized = false;
    private boolean lastUsageGranted = false;
    private int usageLoadGen = 0;
    private boolean holdRefreshInFlight = false;

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    private boolean greyExpanded, cardEntranceDone, firstDrawLogged;
    private long lastNextUpdate;
    private int greyLoadGen = 0;
    @Nullable
    private AnimUtils.ScrollRevealHelper scrollRevealHelper;
    private List<AppItem> greyApps = new ArrayList<>();
    private SharedPreferences routinePrefs, tiersPrefs;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refreshRoutineRunnable = () -> {
        if (!isAdded() || getView() == null) return;
        lastNextUpdate = 0L;
        updateStatus();
        refreshChecklistCard(true);
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener routinePrefsListener =
            (sharedPreferences, key) -> {
                handler.removeCallbacks(refreshRoutineRunnable);
                handler.post(refreshRoutineRunnable);
            };
    private final Runnable refreshTiersRunnable = () -> {
        if (!isAdded() || getView() == null) return;
        refreshApps();
        refreshChecklistCard(true);
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener tiersPrefsListener =
            (sharedPreferences, key) -> {
                if (!"tiers_json".equals(key)) return;
                handler.removeCallbacks(refreshTiersRunnable);
                handler.post(refreshTiersRunnable);
            };
    private final Runnable refreshTick = new Runnable() {
        @Override
        public void run() {
            if (!isAdded()) return;
            boolean active = LockdownManager.isLockdownActive(requireContext());
            if (active) {
                updateLockdownTimerText();
                if (grey != null) grey.refreshCountdownOnly();
            }
            handler.postDelayed(this, 1000L);
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        long t0 = SystemClock.elapsedRealtime();
        firstDrawLogged = false;
        View r = inflater.inflate(R.layout.fragment_home, container, false);
        cardHomeChecklist = r.findViewById(R.id.cardHomeChecklist);
        cardUpdatedNotice = r.findViewById(R.id.cardUpdatedNotice);
        updatedNoticeTitle = r.findViewById(R.id.tvUpdatedNoticeTitle);
        updatedNoticeDismissBtn = r.findViewById(R.id.btnUpdatedNoticeDismiss);
        updatedSeeWhatsNewBtn = r.findViewById(R.id.btnUpdatedSeeWhatsNew);
        cardStatus = r.findViewById(R.id.cardHomeStatus);
        cardStopTest = r.findViewById(R.id.cardHomeStopTest);
        cardEntranceDone = false;
        rvGrey = r.findViewById(R.id.rvGreylistTrackers);
        status = r.findViewById(R.id.tvLockdownStatus);
        diagnostic = r.findViewById(R.id.tvDiagnosticLine);
        nextLockdown = r.findViewById(R.id.tvNextLockdown);
        badge = r.findViewById(R.id.tvNoCancelBadge);
        toggleLockdown = r.findViewById(R.id.btnToggleLockdown);
        previewStopButton = r.findViewById(R.id.btnPreviewStopScreen);
        usageHeader = r.findViewById(R.id.tvUsageHeader);
        usageInfoBtn = r.findViewById(R.id.btnUsageInfo);
        cardUsageDashboard = r.findViewById(R.id.cardUsageDashboard);
        usagePeriodIndicator = r.findViewById(R.id.usagePeriodIndicator);
        llUsagePeriodTabs = r.findViewById(R.id.llUsagePeriodTabs);
        tabUsage24h = r.findViewById(R.id.tabUsage24h);
        tabUsage7d = r.findViewById(R.id.tabUsage7d);
        tabUsage30d = r.findViewById(R.id.tabUsage30d);
        usageStateNoPermission = r.findViewById(R.id.usageStateNoPermission);
        usageStateLoading = r.findViewById(R.id.usageStateLoading);
        usageStateEmpty = r.findViewById(R.id.usageStateEmpty);
        usageStateContent = r.findViewById(R.id.usageStateContent);
        llUsageSkeleton = r.findViewById(R.id.llUsageSkeleton);
        llUsageRows = r.findViewById(R.id.llUsageRows);
        usagePermTitle = r.findViewById(R.id.tvUsagePermTitle);
        usagePermBody = r.findViewById(R.id.tvUsagePermBody);
        usageEmptyText = r.findViewById(R.id.tvUsageEmpty);
        usageDataSince = r.findViewById(R.id.tvUsageDataSince);
        btnAllowUsageAccess = r.findViewById(R.id.btnAllowUsageAccess);
        btnUsageShowAll = r.findViewById(R.id.btnUsageShowAll);
        usagePieView = r.findViewById(R.id.usagePieView);
        if (usagePieView != null) {
            usagePieView.setOnHoldRefreshListener(this::forceRefreshUsageFromHold);
        }
        stopTitle = r.findViewById(R.id.tvStopTestTitle);
        stopSubtitle = r.findViewById(R.id.tvStopTestSubtitle);
        greyTitle = r.findViewById(R.id.tvGreylistTitle);
        greyInfoBtn = r.findViewById(R.id.btnGreylistInfo);
        greyDesc = r.findViewById(R.id.tvGreylistDesc);
        greySeeMore = r.findViewById(R.id.btnGreylistSeeMore);

        if (usageInfoBtn != null) {
            usageInfoBtn.setOnClickListener(v -> showUsageInfoPopover());
        }

        previewStopButton.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), StopOverlayActivity.class))
        );

        toggleLockdown.setOnClickListener(v -> {
            if (!ParentControlManager.requireEditAccess(requireContext())) return;
            if (!LockdownManager.isLockdownActive(requireContext())) {
                LockdownManager.startLockdown(requireContext(), 60);
            }
            updateStatus();
        });

        btnAllowUsageAccess.setOnClickListener(v -> UsageAccess.openSettings(requireContext()));
        tabUsage24h.setOnClickListener(v -> selectUsagePeriod(UsageRepository.Period.LAST_24H));
        tabUsage7d.setOnClickListener(v -> selectUsagePeriod(UsageRepository.Period.DAYS_7));
        tabUsage30d.setOnClickListener(v -> selectUsagePeriod(UsageRepository.Period.DAYS_30));
        btnUsageShowAll.setOnClickListener(v -> toggleUsageExpanded());
        initUsageSkeleton();
        pendingUsageSweep = true;
        usageDashboardInitialized = false;
        moveUsageIndicator(periodToIndex(currentUsagePeriod), false);

        greySeeMore.setOnClickListener(v -> {
            greyExpanded = !greyExpanded;
            showGreyApps();
        });
        if (greyInfoBtn != null) {
            greyInfoBtn.setOnClickListener(v ->
                    InfoPopover.show(greyInfoBtn, R.string.info_greylist_title, R.string.info_greylist_body)
            );
        }
        if (updatedNoticeDismissBtn != null) {
            updatedNoticeDismissBtn.setOnClickListener(v -> {
                if (!isAdded()) return;
                PrefsManager.markUpdatedNoticeDismissed(requireContext());
                collapseUpdatedNoticeCard();
            });
        }
        if (updatedSeeWhatsNewBtn != null) {
            updatedSeeWhatsNewBtn.setOnClickListener(v -> {
                if (!isAdded()) return;
                PrefsManager.markUpdatedNoticeDismissed(requireContext());
                collapseUpdatedNoticeCard();
                startActivity(new Intent(requireContext(), NotificationsActivity.class));
                if (!AnimUtils.areAnimationsEnabled(requireContext()) && getActivity() != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        getActivity().overrideActivityTransition(MainActivity.OVERRIDE_TRANSITION_OPEN, 0, 0);
                    } else {
                        getActivity().overridePendingTransition(0, 0);
                    }
                }
            });
        }
        AnimUtils.attachPress(
                toggleLockdown, previewStopButton, greySeeMore, greyInfoBtn, usageInfoBtn,
                updatedNoticeDismissBtn, updatedSeeWhatsNewBtn,
                btnAllowUsageAccess, btnUsageShowAll, tabUsage24h, tabUsage7d, tabUsage30d
        );

        rvGrey.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        rvGrey.setItemAnimator(null);
        grey = new GreylistMonitorAdapter(requireContext(), new ArrayList<>());
        rvGrey.setAdapter(grey);

        applyBrandingAndCopy();
        refreshChecklistCard(false);
        DebugLog.add("Perf: HomeFragment.onCreateView " + (SystemClock.elapsedRealtime() - t0) + "ms");
        return r;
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
                    DebugLog.add("Perf: HomeFragment.firstDraw " + (SystemClock.elapsedRealtime() - t0) + "ms");
                }
                return true;
            }
        });
        DebugLog.add("Perf: HomeFragment.onViewCreated " + (SystemClock.elapsedRealtime() - t0) + "ms");
    }

    private void applyBrandingAndCopy() {
        if (!isAdded()) return;
        ThemePaletteManager.applyAccentBackground(toggleLockdown, 14);
        ThemePaletteManager.applyAccentBackground(previewStopButton, 12);
        ThemePaletteManager.applyAccentBackground(badge, 12);
        ThemePaletteManager.applyAccentText(greySeeMore);
        ThemePaletteManager.applyAccentBackground(btnAllowUsageAccess, 14);
        ThemePaletteManager.applyNeutralOutline(btnUsageShowAll, 14);
        ThemePaletteManager.applyAccentOutline(updatedSeeWhatsNewBtn, 1, 10);

        if (updatedNoticeTitle != null && isAdded()) {
            updatedNoticeTitle.setText(formatUpdatedNoticeTitle(requireContext()));
        }
        if (updatedSeeWhatsNewBtn != null) {
            updatedSeeWhatsNewBtn.setText(R.string.updated_notice_see_whats_new);
        }
        if (usageHeader != null) usageHeader.setText(R.string.usage_section_title);
        if (isAdded()) applyUsagePeriodLabels(requireContext());
        if (usagePermTitle != null) usagePermTitle.setText(R.string.usage_perm_title);
        if (usagePermBody != null) usagePermBody.setText(R.string.usage_perm_body);
        if (btnAllowUsageAccess != null) btnAllowUsageAccess.setText(R.string.usage_perm_btn);
        if (usageEmptyText != null) usageEmptyText.setText(R.string.usage_empty);
        if (usagePieView != null) usagePieView.refreshTextAndTrackColors();
        if (currentUsageReport != null && !currentUsageReport.apps.isEmpty()
                && usageStateContent != null && usageStateContent.getVisibility() == View.VISIBLE) {
            Context ctx = requireContext();
            int appCount = currentUsageReport.apps.size();
            int topCount = Math.min(UsagePieView.TOP_APP_SLICES, appCount);
            float topSum = 0f;
            for (int i = 0; i < topCount; i++) {
                topSum += currentUsageReport.apps.get(i).share;
            }
            boolean includeOthers = (appCount > UsagePieView.TOP_APP_SLICES) && ((1f - topSum) >= 0.01f);
            int[] sliceColors = resolveUsageSliceColors(ctx, currentUsageReport, topCount, includeOthers);
            if (usagePieView != null) usagePieView.setSliceColors(sliceColors);
            bindUsageRows(ctx, currentUsageReport, sliceColors, topCount, includeOthers);
        }
        styleUsagePeriodIndicator(periodToIndex(currentUsagePeriod));
        stopTitle.setText(R.string.home_stop_screen_test_title);
        stopSubtitle.setText(R.string.home_stop_screen_test_subtitle);
        previewStopButton.setText(R.string.preview_stop_screen);
        greyTitle.setText(R.string.greylist_trackers_title);
        greyDesc.setText(R.string.greylist_trackers_desc);
    }

    private void refreshChecklistCard(boolean allowAnimations) {
        if (!isAdded() || cardHomeChecklist == null || isHidden()) return;
        Context ctx = requireContext();

        if (PrefsManager.isGettingStartedVisible(ctx)) {
            if (cardUpdatedNotice != null) cardUpdatedNotice.setVisibility(View.GONE);
            bindGettingStartedChecklist(ctx, allowAnimations);
            return;
        }

        if (PrefsManager.isNewFeaturesVisible(ctx)) {
            if (cardUpdatedNotice != null) cardUpdatedNotice.setVisibility(View.GONE);
            bindNewFeaturesChecklist(ctx, allowAnimations);
            return;
        }

        cardHomeChecklist.hide();
        if (cardUpdatedNotice != null) {
            if (PrefsManager.isUpdatedNoticeVisible(ctx)) {
                if (updatedNoticeTitle != null) {
                    updatedNoticeTitle.setText(formatUpdatedNoticeTitle(ctx));
                }
                if (updatedSeeWhatsNewBtn != null) {
                    updatedSeeWhatsNewBtn.setText(R.string.updated_notice_see_whats_new);
                    ThemePaletteManager.applyAccentOutline(updatedSeeWhatsNewBtn, 1, 10);
                }
                cardUpdatedNotice.setVisibility(View.VISIBLE);
            } else {
                cardUpdatedNotice.setVisibility(View.GONE);
            }
        }
    }

    private String formatUpdatedNoticeTitle(@NonNull Context ctx) {
        String rawVersion = UpdateManager.getCurrentVersionName(ctx);
        String cleanVersion = rawVersion == null ? "" : rawVersion.trim().replaceFirst("^[vV]", "");
        if (cleanVersion.isEmpty()) {
            cleanVersion = "1.0";
        }
        return ctx.getString(R.string.updated_notice_title, BengaliDateFormat.digits(ctx, cleanVersion));
    }

    private void collapseUpdatedNoticeCard() {
        if (cardUpdatedNotice == null || cardUpdatedNotice.getVisibility() == View.GONE) return;
        Context ctx = getContext();
        ViewParent parent = cardUpdatedNotice.getParent();
        if (ctx != null
                && AnimUtils.areAnimationsEnabled(ctx)
                && parent instanceof ViewGroup
                && ((ViewGroup) parent).isLaidOut()) {
            ViewGroup container = (ViewGroup) parent;
            TransitionManager.endTransitions(container);
            TransitionSet transition = new TransitionSet()
                    .setOrdering(TransitionSet.ORDERING_TOGETHER)
                    .addTransition(new Fade(Fade.OUT))
                    .addTransition(new ChangeBounds())
                    .setDuration(260L)
                    .setInterpolator(AnimUtils.FAST_OUT_SLOW_IN);
            TransitionManager.beginDelayedTransition(container, transition);
        }
        cardUpdatedNotice.setVisibility(View.GONE);
    }

    private void bindGettingStartedChecklist(@NonNull Context ctx, boolean allowAnimations) {
        List<ChecklistItem> items = Arrays.asList(
                new ChecklistItem(
                        "tiers",
                        R.string.get_started_step_tiers,
                        () -> {
                            if (getActivity() instanceof MainActivity) {
                                ((MainActivity) getActivity()).switchFragment(1);
                            }
                        },
                        PrefsManager::hasChangedTier
                ),
                new ChecklistItem(
                        "routine",
                        R.string.get_started_step_routine,
                        () -> {
                            if (getActivity() instanceof MainActivity) {
                                ((MainActivity) getActivity()).switchFragment(2);
                            }
                        },
                        PrefsManager::isGettingStartedRoutineDone
                ),
                new ChecklistItem(
                        "guardian",
                        R.string.get_started_step_guardian,
                        0,
                        R.string.info_guardian_title,
                        R.string.info_guardian_body,
                        () -> {
                            if (getActivity() instanceof MainActivity) {
                                ((MainActivity) getActivity()).openGuardianSetup();
                            }
                        },
                        ParentControlManager::hasPin
                )
        );

        cardHomeChecklist.bind(
                CARD_GET_STARTED,
                getString(R.string.get_started_title),
                getString(R.string.get_started_dismiss_a11y),
                getString(R.string.get_started_all_set),
                GET_STARTED_DONE_HOLD_MS,
                items,
                new ChecklistCard.Callbacks() {
                    @Override
                    public boolean isItemSeen(@NonNull String itemId) {
                        return PrefsManager.isGettingStartedStepSeen(ctx, stepBitForId(itemId));
                    }

                    @Override
                    public void markItemSeen(@NonNull String itemId) {
                        PrefsManager.markGettingStartedStepSeen(ctx, stepBitForId(itemId));
                    }

                    @Override
                    public void onDismiss(@NonNull String cardId) {
                        if (!isAdded()) return;
                        PrefsManager.markGettingStartedDismissed(requireContext());
                        AppToast.info(getView(), getString(R.string.get_started_dismissed_toast));
                        collapseAndShowNextChecklist();
                    }

                    @Override
                    public void onComplete(@NonNull String cardId) {
                        if (!isAdded()) return;
                        PrefsManager.markGettingStartedCompleted(requireContext());
                        collapseAndShowNextChecklist();
                    }
                },
                allowAnimations,
                true
        );
    }

    private void bindNewFeaturesChecklist(@NonNull Context ctx, boolean allowAnimations) {
        long prev = PrefsManager.getNewFeaturesPreviousVersion(ctx);
        long curr = PrefsManager.getNewFeaturesCurrentVersion(ctx);
        List<NewFeatures.FeatureEntry> entries = NewFeatures.getForRange(prev, curr);
        if (entries.isEmpty()) {
            cardHomeChecklist.hide();
            return;
        }

        String cardId = CARD_NEW_FEATURES_PREFIX + prev + "_" + curr;
        boolean firstAppearance = !cardId.equals(cardHomeChecklist.getBoundCardId());
        List<ChecklistItem> items = new ArrayList<>(entries.size());
        for (NewFeatures.FeatureEntry entry : entries) {
            boolean seen = PrefsManager.isNewFeatureSeen(ctx, entry.id);
            boolean dismissing = cardHomeChecklist.isDismissingItem(entry.id);
            if (seen && !dismissing) {
                continue;
            }
            if (firstAppearance && !seen && entry.isDone(ctx)) {
                PrefsManager.markNewFeatureSeen(ctx, entry.id);
                continue;
            }
            items.add(new ChecklistItem(
                    entry.id,
                    entry.titleRes,
                    entry.descRes,
                    0,
                    0,
                    () -> onOpenNewFeatureTarget(entry),
                    entry::isDone
            ));
        }

        if (items.isEmpty()) {
            PrefsManager.markNewFeaturesCompleted(ctx);
            cardHomeChecklist.hide();
            return;
        }

        cardHomeChecklist.bind(
                cardId,
                getString(R.string.new_features_title),
                getString(R.string.new_features_dismiss_a11y),
                null,
                NEW_FEATURES_DONE_HOLD_MS,
                items,
                new ChecklistCard.Callbacks() {
                    @Override
                    public boolean isItemSeen(@NonNull String itemId) {
                        return PrefsManager.isNewFeatureSeen(ctx, itemId);
                    }

                    @Override
                    public void markItemSeen(@NonNull String itemId) {
                        PrefsManager.markNewFeatureSeen(ctx, itemId);
                    }

                    @Override
                    public void onDismiss(@NonNull String cardId) {
                        if (!isAdded()) return;
                        PrefsManager.markNewFeaturesDismissed(requireContext());
                        cardHomeChecklist.collapse(null);
                    }

                    @Override
                    public void onComplete(@NonNull String cardId) {
                        if (!isAdded()) return;
                        PrefsManager.markNewFeaturesCompleted(requireContext());
                        cardHomeChecklist.collapse(null);
                    }
                },
                allowAnimations,
                false,
                true
        );
    }

    private void collapseAndShowNextChecklist() {
        if (cardHomeChecklist == null) return;
        cardHomeChecklist.collapse(() -> {
            if (!isAdded() || getView() == null) return;
            refreshChecklistCard(true);
            if (!AnimUtils.areAnimationsEnabled(requireContext())) return;
            if (cardHomeChecklist != null && cardHomeChecklist.getVisibility() == View.VISIBLE) {
                AnimUtils.cardEntrance(cardHomeChecklist, 0);
            } else if (cardUpdatedNotice != null && cardUpdatedNotice.getVisibility() == View.VISIBLE) {
                AnimUtils.cardEntrance(cardUpdatedNotice, 0);
            }
        });
    }

    private static int stepBitForId(@NonNull String id) {
        switch (id) {
            case "tiers":
                return STEP_BIT_TIERS;
            case "routine":
                return STEP_BIT_ROUTINE;
            case "guardian":
                return STEP_BIT_GUARDIAN;
            default:
                return 0;
        }
    }

    private void onOpenNewFeatureTarget(NewFeatures.FeatureEntry entry) {
        if (!isAdded() || entry == null) return;
        Context ctx = requireContext();
        switch (entry.targetScreen) {
            case HOME:
                PrefsManager.markNewFeatureChecked(ctx, entry.id);
                refreshChecklistCard(true);
                scrollHomeToGreylist();
                break;
            case ROUTINE:
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).switchFragment(2);
                }
                break;
            case SETTINGS:
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).switchFragment(3);
                }
                break;
        }
    }

    private void scrollHomeToGreylist() {
        View root = getView();
        if (!(root instanceof NestedScrollView) || greyTitle == null) return;
        NestedScrollView scroll = (NestedScrollView) root;
        int y = 0;
        View current = greyTitle;
        while (current != null && current != scroll) {
            y += current.getTop();
            ViewParent p = current.getParent();
            current = p instanceof View ? (View) p : null;
        }
        int targetY = Math.max(0, y - ThemePaletteManager.dpToPx(requireContext(), 16));
        if (AnimUtils.areAnimationsEnabled(requireContext())) {
            scroll.smoothScrollTo(0, targetY);
        } else {
            scroll.scrollTo(0, targetY);
        }
    }

    private void refreshApps() {
        refreshGreyApps();
    }

    private void refreshGreyApps() {
        if (!isAdded()) return;
        final int gen = ++greyLoadGen;
        final Context appCtx = requireContext().getApplicationContext();
        AppTierManager.getAllAppsAsync(appCtx, all -> {
            if (!isAdded() || getView() == null || gen != greyLoadGen) return;
            WORKER.execute(() -> {
                List<AppItem> newGreyApps = new ArrayList<>();
                for (AppItem item : all) {
                    if (item.getTier() == AppItem.Tier.GREYLIST) {
                        newGreyApps.add(item);
                    }
                }
                handler.post(() -> {
                    if (!isAdded() || getView() == null || gen != greyLoadGen) return;
                    greyApps = newGreyApps;
                    showGreyApps();
                });
            });
        });
    }

    private void initUsageSkeleton() {
        if (llUsageSkeleton == null || llUsageSkeleton.getChildCount() > 0) return;
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (int i = 0; i < USAGE_SKELETON_COUNT; i++) {
            View row = inflater.inflate(R.layout.item_usage_skeleton, llUsageSkeleton, false);
            llUsageSkeleton.addView(row);
        }
    }

    private void setSkeletonAnimating(boolean running) {
        if (!running || usageStateLoading == null || !AnimUtils.areAnimationsEnabled(requireContext())) {
            if (skeletonPulseAnimator != null) {
                skeletonPulseAnimator.cancel();
                skeletonPulseAnimator = null;
            }
            if (usageStateLoading != null) usageStateLoading.setAlpha(1f);
            return;
        }
        if (skeletonPulseAnimator != null && skeletonPulseAnimator.isRunning()) return;
        skeletonPulseAnimator = ValueAnimator.ofFloat(0.45f, 0.95f);
        skeletonPulseAnimator.setDuration(900L);
        skeletonPulseAnimator.setRepeatMode(ValueAnimator.REVERSE);
        skeletonPulseAnimator.setRepeatCount(ValueAnimator.INFINITE);
        skeletonPulseAnimator.addUpdateListener(a -> {
            if (usageStateLoading != null) {
                usageStateLoading.setAlpha((Float) a.getAnimatedValue());
            }
        });
        skeletonPulseAnimator.start();
    }

    private int periodToIndex(UsageRepository.Period period) {
        if (period == UsageRepository.Period.DAYS_7) return 1;
        if (period == UsageRepository.Period.DAYS_30) return 2;
        return 0;
    }

    private void selectUsagePeriod(UsageRepository.Period period) {
        if (period == currentUsagePeriod) return;
        currentUsagePeriod = period;
        usageExpanded = false;
        if (usagePieView != null) usagePieView.setSelectedSlice(-1);
        int idx = periodToIndex(period);
        styleUsagePeriodIndicator(idx);
        moveUsageIndicator(idx, AnimUtils.areAnimationsEnabled(requireContext()));
        pendingUsageSweep = true;
        refreshUsageDashboard(true);
    }

    private void styleUsagePeriodIndicator(int activeIndex) {
        if (!isAdded()) return;
        Context ctx = requireContext();
        int onAccent = Motion.resolvePillSelectedTextColor(ctx);
        int inactive = ThemeColors.get(ctx, R.color.text_secondary);
        if (tabUsage24h != null) tabUsage24h.setTextColor(activeIndex == 0 ? onAccent : inactive);
        if (tabUsage7d != null) tabUsage7d.setTextColor(activeIndex == 1 ? onAccent : inactive);
        if (tabUsage30d != null) tabUsage30d.setTextColor(activeIndex == 2 ? onAccent : inactive);
        if (usagePeriodIndicator != null) {
            Motion.configurePillIndicator(usagePeriodIndicator, ctx, 13, true, 16f, 3f);
        }
    }

    private void moveUsageIndicator(int index, boolean animate) {
        if (usagePeriodIndicator == null || llUsagePeriodTabs == null) return;
        Runnable apply = () -> {
            int totalWidth = llUsagePeriodTabs.getWidth();
            if (totalWidth <= 0) return;
            int tabWidth = totalWidth / 3;
            ViewGroup.LayoutParams lp = usagePeriodIndicator.getLayoutParams();
            if (lp.width != totalWidth) {
                lp.width = totalWidth;
                usagePeriodIndicator.setLayoutParams(lp);
            }
            usagePeriodIndicator.setTranslationX(0f);
            float targetLeft = tabWidth * index;
            float targetRight = (index == 2) ? totalWidth : (tabWidth * (index + 1));
            Motion.animatePillSweep(usagePeriodIndicator, targetLeft, targetRight, animate);
        };
        if (llUsagePeriodTabs.getWidth() > 0) {
            apply.run();
        } else {
            llUsagePeriodTabs.post(apply);
        }
    }

    private void showUsageState(View target) {
        if (usageStateNoPermission != null) {
            usageStateNoPermission.setVisibility(target == usageStateNoPermission ? View.VISIBLE : View.GONE);
        }
        if (usageStateLoading != null) {
            usageStateLoading.setVisibility(target == usageStateLoading ? View.VISIBLE : View.GONE);
        }
        if (usageStateEmpty != null) {
            usageStateEmpty.setVisibility(target == usageStateEmpty ? View.VISIBLE : View.GONE);
        }
        if (usageStateContent != null) {
            usageStateContent.setVisibility(target == usageStateContent ? View.VISIBLE : View.GONE);
        }
        setSkeletonAnimating(target == usageStateLoading);
    }

    private void forceRefreshUsageFromHold() {
        if (!isAdded() || getView() == null) {
            if (usagePieView != null) usagePieView.finishHoldWithoutData();
            return;
        }
        Context ctx = requireContext();
        if (!UsageAccess.recheck(ctx)) {
            if (usagePieView != null) usagePieView.finishHoldWithoutData();
            refreshUsageDashboard(false);
            return;
        }
        if (holdRefreshInFlight) {
            if (usagePieView != null) usagePieView.finishHoldWithoutData();
            return;
        }
        holdRefreshInFlight = true;
        final UsageRepository.Period period = currentUsagePeriod;
        final int gen = ++usageLoadGen;
        final Context appCtx = ctx.getApplicationContext();
        pendingUsageSweep = false;
        try {
            WORKER.execute(() -> {
                UsageRepository.UsageReport fresh = null;
                try {
                    fresh = UsageRepository.load(appCtx, period);
                } catch (Throwable ignored) {
                    fresh = null;
                }
                final UsageRepository.UsageReport result = fresh;
                handler.post(() -> {
                    try {
                        if (!isAdded() || getView() == null) return;
                        if (result != null && gen == usageLoadGen) {
                            renderUsageReport(result, true);
                        } else if (usagePieView != null) {
                            usagePieView.finishHoldWithoutData();
                        }
                    } finally {
                        holdRefreshInFlight = false;
                    }
                });
            });
        } catch (Throwable ignored) {
            holdRefreshInFlight = false;
            if (usagePieView != null) usagePieView.finishHoldWithoutData();
        }
    }

    private void refreshUsageDashboard(boolean forceSweepIfPending) {
        if (!isAdded() || getView() == null) return;
        Context ctx = requireContext();
        boolean granted = UsageAccess.recheck(ctx);
        boolean newlyGranted = granted && !lastUsageGranted;
        lastUsageGranted = granted;
        if (!granted) {
            usageLoadGen++;
            currentUsageReport = null;
            if (usagePieView != null) usagePieView.cancelAnimations();
            showUsageState(usageStateNoPermission);
            usageDashboardInitialized = true;
            return;
        }
        if (newlyGranted) {
            pendingUsageSweep = true;
        }

        final UsageRepository.Period period = currentUsagePeriod;
        final int gen = ++usageLoadGen;
        final boolean sweepThisShow = forceSweepIfPending && pendingUsageSweep;
        final Context appCtx = ctx.getApplicationContext();

        UsageRepository.UsageReport mem = UsageRepository.getCachedFromMemory(appCtx, period);
        if (mem != null) {
            renderUsageReport(mem, sweepThisShow);
            if (sweepThisShow) pendingUsageSweep = false;
            usageDashboardInitialized = true;
            WORKER.execute(() -> {
                UsageRepository.UsageReport fresh = UsageRepository.load(appCtx, period);
                handler.post(() -> {
                    if (!isAdded() || getView() == null || gen != usageLoadGen) return;
                    renderUsageReport(fresh, false);
                });
            });
            return;
        }

        if (currentUsageReport == null || currentUsageReport.period != period) {
            showUsageState(usageStateLoading);
        }
        WORKER.execute(() -> {
            final UsageRepository.UsageReport disk = UsageRepository.loadCached(appCtx, period);
            final boolean[] sweptFromDisk = {false};
            if (disk != null) {
                handler.post(() -> {
                    if (!isAdded() || getView() == null || gen != usageLoadGen) return;
                    renderUsageReport(disk, sweepThisShow);
                    if (sweepThisShow) pendingUsageSweep = false;
                    sweptFromDisk[0] = true;
                    usageDashboardInitialized = true;
                });
            }
            UsageRepository.UsageReport fresh = UsageRepository.load(appCtx, period);
            handler.post(() -> {
                if (!isAdded() || getView() == null || gen != usageLoadGen) return;
                boolean sweepNow = !sweptFromDisk[0] && sweepThisShow;
                renderUsageReport(fresh, sweepNow);
                if (sweepNow) pendingUsageSweep = false;
                usageDashboardInitialized = true;
            });
        });
    }

    @NonNull
    private int[] resolveUsageSliceColors(
            @NonNull Context ctx,
            @NonNull UsageRepository.UsageReport report,
            int topCount,
            boolean includeOthers
    ) {
        List<String> topPkgs = new ArrayList<>(topCount);
        for (int i = 0; i < topCount; i++) {
            topPkgs.add(report.apps.get(i).packageName);
        }
        int[] paletteIndices = UsageRepository.resolvePaletteIndices(ctx, topPkgs);
        return UsagePieView.resolveSliceColors(ctx, paletteIndices, topCount, includeOthers);
    }

    private void renderUsageReport(@NonNull UsageRepository.UsageReport report, boolean sweepFromZero) {
        if (!isAdded() || getView() == null) return;
        currentUsageReport = report;
        if (report.apps.isEmpty() || report.totalMs <= 0L) {
            if (usagePieView != null) usagePieView.cancelAnimations();
            showUsageState(usageStateEmpty);
            return;
        }

        showUsageState(usageStateContent);
        Context ctx = requireContext();
        int appCount = report.apps.size();
        int topCount = Math.min(UsagePieView.TOP_APP_SLICES, appCount);

        float[] shares = new float[UsagePieView.MAX_SLICES];
        float topSum = 0f;
        for (int i = 0; i < topCount; i++) {
            UsageRepository.AppUsage u = report.apps.get(i);
            shares[i] = u.share;
            topSum += u.share;
        }

        float othersShare = Math.max(0f, 1f - topSum);
        boolean includeOthers = (appCount > UsagePieView.TOP_APP_SLICES) && (othersShare >= 0.01f);
        int sliceCount = includeOthers ? UsagePieView.MAX_SLICES : topCount;
        if (includeOthers) {
            shares[UsagePieView.OTHERS_INDEX] = othersShare;
        }

        int[] sliceColors = resolveUsageSliceColors(ctx, report, topCount, includeOthers);
        if (usagePieView != null) {
            usagePieView.refreshTextAndTrackColors();
            usagePieView.setSliceColors(sliceColors);
            usagePieView.setData(
                    shares,
                    sliceCount,
                    formatUsageDuration(ctx, report.totalMs),
                    periodLabel(ctx, report.period),
                    formatUsageUpdated(ctx, report.computedAtMillis),
                    sweepFromZero
            );
        }

        updateDataSinceText(ctx, report);
        bindUsageRows(ctx, report, sliceColors, topCount, includeOthers);
    }

    private void updateDataSinceText(@NonNull Context ctx, @NonNull UsageRepository.UsageReport report) {
        if (usageDataSince == null) return;
        if (report.period == UsageRepository.Period.LAST_24H || report.dataSinceMillis <= 0L) {
            usageDataSince.setVisibility(View.GONE);
            return;
        }
        long expectedDays = report.period == UsageRepository.Period.DAYS_7 ? 7L : 30L;
        long expectedStart = System.currentTimeMillis() - ((expectedDays - 1L) * DAY_MS);
        // Show "Data since ..." when recorded history starts noticeably after the requested window start.
        if (report.dataSinceMillis > expectedStart + (DAY_MS / 2L)) {
            usageDataSince.setText(getString(
                    R.string.usage_data_since,
                    BengaliDateFormat.formatDateOnly(ctx, report.dataSinceMillis)
            ));
            usageDataSince.setVisibility(View.VISIBLE);
        } else {
            usageDataSince.setVisibility(View.GONE);
        }
    }

    private void toggleUsageExpanded() {
        if (currentUsageReport == null || currentUsageReport.apps.size() <= USAGE_COLLAPSED_COUNT) return;
        usageExpanded = !usageExpanded;
        if (cardUsageDashboard != null && AnimUtils.areAnimationsEnabled(requireContext())) {
            TransitionSet set = new TransitionSet()
                    .addTransition(new ChangeBounds())
                    .addTransition(new Fade())
                    .setDuration(220L)
                    .setInterpolator(AnimUtils.DECELERATE);
            TransitionManager.beginDelayedTransition(cardUsageDashboard, set);
        }
        Context ctx = requireContext();
        int appCount = currentUsageReport.apps.size();
        int topCount = Math.min(UsagePieView.TOP_APP_SLICES, appCount);
        float topSum = 0f;
        for (int i = 0; i < topCount; i++) {
            topSum += currentUsageReport.apps.get(i).share;
        }
        boolean includeOthers = (appCount > UsagePieView.TOP_APP_SLICES) && ((1f - topSum) >= 0.01f);
        int[] sliceColors = resolveUsageSliceColors(ctx, currentUsageReport, topCount, includeOthers);
        bindUsageRows(ctx, currentUsageReport, sliceColors, topCount, includeOthers);
    }

    private void bindUsageRows(
            @NonNull Context ctx,
            @NonNull UsageRepository.UsageReport report,
            @NonNull int[] sliceColors,
            int topCount,
            boolean includeOthers
    ) {
        if (llUsageRows == null) return;
        List<UsageRepository.AppUsage> apps = report.apps;
        int totalApps = apps.size();
        int visibleCount = (!usageExpanded && totalApps > USAGE_COLLAPSED_COUNT)
                ? USAGE_COLLAPSED_COUNT
                : totalApps;
        LayoutInflater inflater = LayoutInflater.from(ctx);
        float maxShare = apps.isEmpty() ? 1f : Math.max(0.01f, apps.get(0).share);
        int selectedSlice = usagePieView == null ? -1 : usagePieView.getSelectedSlice();
        int selectedBg = ColorUtils.setAlphaComponent(
                ThemePaletteManager.resolvePrimaryColor(ctx), PrefsManager.isDarkMode() ? 32 : 20);
        int othersColor = UsagePieView.resolveOthersColor(ctx);

        while (usageRowPool.size() < visibleCount) {
            View rowView = inflater.inflate(R.layout.item_usage_row, llUsageRows, false);
            UsageRowHolder holder = new UsageRowHolder(rowView);
            usageRowPool.add(holder);
            llUsageRows.addView(rowView);
        }

        for (int i = 0; i < usageRowPool.size(); i++) {
            UsageRowHolder holder = usageRowPool.get(i);
            if (i >= visibleCount) {
                holder.root.setVisibility(View.GONE);
                continue;
            }
            holder.root.setVisibility(View.VISIBLE);
            UsageRepository.AppUsage item = apps.get(i);
            final int sliceIndex;
            final int sliceColor;
            if (i < topCount) {
                sliceIndex = i;
                sliceColor = sliceColors[i];
            } else if (includeOthers) {
                sliceIndex = UsagePieView.OTHERS_INDEX;
                sliceColor = othersColor;
            } else {
                sliceIndex = -1;
                sliceColor = othersColor;
            }

            holder.name.setText(item.label);
            int pct = Math.round(item.share * 100f);
            holder.percent.setText(BengaliDateFormat.digits(ctx, pct + "%"));
            holder.time.setText(formatUsageDuration(ctx, item.foregroundMs));
            UsageRepository.loadIcon(ctx, item.packageName, holder.icon);

            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setColor(sliceColor);
            holder.dot.setBackground(dotBg);

            GradientDrawable fillBg = new GradientDrawable();
            fillBg.setShape(GradientDrawable.RECTANGLE);
            fillBg.setCornerRadius(ThemePaletteManager.dpToPx(ctx, 2));
            fillBg.setColor(sliceColor);
            holder.barFill.setBackground(fillBg);

            final float ratio = Math.max(0.03f, Math.min(1f, item.share / maxShare));
            holder.updateBarRatio(ratio);

            if (sliceIndex >= 0 && selectedSlice == sliceIndex) {
                holder.root.setBackgroundColor(selectedBg);
            } else {
                holder.root.setBackgroundResource(0);
            }
            holder.root.setOnClickListener(v -> {
                if (usagePieView == null || sliceIndex < 0) return;
                usagePieView.setSelectedSlice(sliceIndex);
                bindUsageRows(ctx, report, sliceColors, topCount, includeOthers);
            });
        }

        if (btnUsageShowAll != null) {
            btnUsageShowAll.setVisibility(totalApps > USAGE_COLLAPSED_COUNT ? View.VISIBLE : View.GONE);
            btnUsageShowAll.setText(usageExpanded ? R.string.usage_show_less : R.string.usage_show_all);
        }
    }

    private void applyUsagePeriodLabels(@NonNull Context ctx) {
        boolean isCalendar = PrefsManager.USAGE_MODE_CALENDAR.equals(PrefsManager.getUsageMode(ctx));
        if (tabUsage24h != null) {
            tabUsage24h.setText(isCalendar ? R.string.usage_period_today : R.string.usage_period_24h);
        }
        if (tabUsage7d != null) tabUsage7d.setText(R.string.usage_period_7d);
        if (tabUsage30d != null) tabUsage30d.setText(R.string.usage_period_30d);
    }

    private String periodLabel(@NonNull Context ctx, @NonNull UsageRepository.Period period) {
        boolean isCalendar = PrefsManager.USAGE_MODE_CALENDAR.equals(PrefsManager.getUsageMode(ctx));
        if (period == UsageRepository.Period.DAYS_7) {
            return ctx.getString(isCalendar ? R.string.usage_period_7d_cal_label : R.string.usage_period_7d_label);
        }
        if (period == UsageRepository.Period.DAYS_30) {
            return ctx.getString(isCalendar ? R.string.usage_period_30d_cal_label : R.string.usage_period_30d_label);
        }
        return ctx.getString(isCalendar ? R.string.usage_period_today_label : R.string.usage_period_24h_label);
    }

    private String formatUsageUpdated(@NonNull Context ctx, long computedAtMillis) {
        long ts = computedAtMillis > 0L ? computedAtMillis : System.currentTimeMillis();
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(ts);
        String timeText = BengaliDateFormat.formatTime(
                ctx, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE));
        return ctx.getString(R.string.usage_last_updated, timeText);
    }

    private void showUsageInfoPopover() {
        if (!isAdded() || usageInfoBtn == null) return;
        Context ctx = requireContext();
        String currentMode = PrefsManager.getUsageMode(ctx);
        boolean isCalendarSelected = PrefsManager.USAGE_MODE_CALENDAR.equals(currentMode);

        final int pad = ThemePaletteManager.dpToPx(ctx, 3);
        int baseToggleH = ThemePaletteManager.dpToPx(ctx, 36);
        int baseOptH = baseToggleH - pad * 2;

        TextView optCalendar = buildUsageModeOption(ctx, R.string.usage_mode_calendar, isCalendarSelected);
        TextView optRolling = buildUsageModeOption(ctx, R.string.usage_mode_rolling, !isCalendarSelected);

        int unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        optCalendar.measure(unspecified, unspecified);
        optRolling.measure(unspecified, unspecified);
        int desiredOptW = Math.max(optCalendar.getMeasuredWidth(), optRolling.getMeasuredWidth());
        int desiredOptH = Math.max(baseOptH, Math.max(optCalendar.getMeasuredHeight(), optRolling.getMeasuredHeight()));
        final int toggleH = desiredOptH + pad * 2;
        final int desiredToggleW = desiredOptW * 2 + pad * 2;

        LinearLayout toggle = new LinearLayout(ctx) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int mode = View.MeasureSpec.getMode(widthMeasureSpec);
                int avail = View.MeasureSpec.getSize(widthMeasureSpec);
                int w = (mode == View.MeasureSpec.UNSPECIFIED)
                        ? desiredToggleW
                        : Math.min(desiredToggleW, avail);
                super.onMeasure(
                        View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(toggleH, View.MeasureSpec.EXACTLY)
                );
            }
        };
        toggle.setOrientation(LinearLayout.HORIZONTAL);
        toggle.setBackgroundResource(R.drawable.bg_pill_toggle);
        if (ThemePaletteManager.isPaletteActive(ctx) && !ThemePaletteManager.isDarkEyeComfortActive(ctx)
                && toggle.getBackground() instanceof GradientDrawable) {
            GradientDrawable toggleBg = (GradientDrawable) toggle.getBackground().mutate();
            toggleBg.setColor(ThemeColors.get(ctx, R.color.pill_toggle_bg));
            toggleBg.setStroke(ThemePaletteManager.dpToPx(ctx, 1), ThemeColors.get(ctx, R.color.border_card));
            toggle.setBackground(toggleBg);
        }
        toggle.setPadding(pad, pad, pad, pad);

        toggle.addView(optCalendar, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        toggle.addView(optRolling, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        View.OnClickListener selectCalendar = v -> onUsageModeSelected(PrefsManager.USAGE_MODE_CALENDAR);
        View.OnClickListener selectRolling = v -> onUsageModeSelected(PrefsManager.USAGE_MODE_ROLLING);
        optCalendar.setOnClickListener(selectCalendar);
        optRolling.setOnClickListener(selectRolling);

        FrameLayout row = new FrameLayout(ctx);
        row.addView(toggle, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                toggleH,
                Gravity.CENTER_HORIZONTAL
        ));

        final int minTouchPx = ThemePaletteManager.dpToPx(ctx, 48);
        final int touchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();
        row.post(() -> {
            if (!row.isAttachedToWindow()) return;
            ViewParent vp = row.getParent();
            if (!(vp instanceof ViewGroup)) return;
            ViewGroup parent = (ViewGroup) vp;
            int cw = optCalendar.getWidth();
            int ch = optCalendar.getHeight();
            int rw = optRolling.getWidth();
            int rh = optRolling.getHeight();
            int pw = parent.getWidth();
            int ph = parent.getHeight();
            if (cw <= 0 || ch <= 0 || rw <= 0 || rh <= 0 || pw <= 0 || ph <= 0) return;

            Rect calRect = new Rect(0, 0, cw, ch);
            Rect rollRect = new Rect(0, 0, rw, rh);
            parent.offsetDescendantRectToMyCoords(optCalendar, calRect);
            parent.offsetDescendantRectToMyCoords(optRolling, rollRect);

            int calOrigL = calRect.left;
            int calOrigT = calRect.top;
            int rollOrigL = rollRect.left;
            int rollOrigT = rollRect.top;

            int extraV = Math.max(0, (minTouchPx - Math.min(ch, rh) + 1) / 2);
            calRect.left = Math.max(0, calRect.left - pad);
            calRect.top = Math.max(0, calRect.top - extraV);
            calRect.bottom = Math.min(ph, calRect.bottom + extraV);
            rollRect.right = Math.min(pw, rollRect.right + pad);
            rollRect.top = Math.max(0, rollRect.top - extraV);
            rollRect.bottom = Math.min(ph, rollRect.bottom + extraV);

            parent.setTouchDelegate(new UsageModeTouchDelegate(
                    calRect, optCalendar, calOrigL, calOrigT,
                    rollRect, optRolling, rollOrigL, rollOrigT,
                    touchSlop
            ));
        });

        InfoPopover.show(usageInfoBtn, R.string.info_usage_title, R.string.info_usage_body, row);
    }

    private TextView buildUsageModeOption(@NonNull Context ctx, int labelRes, boolean selected) {
        TextView tv = new TextView(ctx);
        tv.setText(labelRes);
        tv.setGravity(Gravity.CENTER);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        int padH = ThemePaletteManager.dpToPx(ctx, 14);
        tv.setPadding(padH, 0, padH, 0);
        tv.setTextSize(12f);
        tv.setTypeface(tv.getTypeface(), Typeface.BOLD);
        int inactive = ThemeColors.get(ctx, R.color.text_secondary);
        tv.setTextColor(selected ? Motion.resolvePillSelectedTextColor(ctx) : inactive);
        if (selected) {
            tv.setBackground(Motion.createSoftPillDrawable(ctx, 15));
        }
        tv.setElevation(0f);
        tv.setTranslationZ(0f);
        return tv;
    }

    private static final class UsageModeTouchDelegate extends TouchDelegate {
        private final Rect rectA;
        private final View viewA;
        private final int origAx;
        private final int origAy;
        private final Rect rectB;
        private final View viewB;
        private final int origBx;
        private final int origBy;
        private final int slop;
        private View active;

        UsageModeTouchDelegate(
                @NonNull Rect rectA,
                @NonNull View viewA,
                int origAx,
                int origAy,
                @NonNull Rect rectB,
                @NonNull View viewB,
                int origBx,
                int origBy,
                int slop
        ) {
            super(rectA, viewA);
            this.rectA = rectA;
            this.viewA = viewA;
            this.origAx = origAx;
            this.origAy = origAy;
            this.rectB = rectB;
            this.viewB = viewB;
            this.origBx = origBx;
            this.origBy = origBy;
            this.slop = slop;
        }

        @Override
        public boolean onTouchEvent(@NonNull MotionEvent event) {
            int action = event.getActionMasked();
            int ix = (int) event.getX();
            int iy = (int) event.getY();
            if (action == MotionEvent.ACTION_DOWN) {
                if (rectA.contains(ix, iy)) {
                    active = viewA;
                } else if (rectB.contains(ix, iy)) {
                    active = viewB;
                } else {
                    active = null;
                    return false;
                }
            }
            if (active == null) return false;
            boolean isA = (active == viewA);
            Rect targetRect = isA ? rectA : rectB;
            int origL = isA ? origAx : origBx;
            int origT = isA ? origAy : origBy;
            boolean inside = targetRect.contains(ix, iy);
            if (!inside && (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP)) {
                event.setLocation(-slop * 2f, -slop * 2f);
            } else {
                float tx = Math.max(0f, Math.min(active.getWidth() - 1f, event.getX() - origL));
                float ty = Math.max(0f, Math.min(active.getHeight() - 1f, event.getY() - origT));
                event.setLocation(tx, ty);
            }
            boolean handled = active.dispatchTouchEvent(event);
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                active = null;
            }
            return handled;
        }
    }

    private void onUsageModeSelected(@NonNull String mode) {
        InfoPopover.dismiss();
        if (!isAdded()) return;
        Context ctx = requireContext();
        String prev = PrefsManager.getUsageMode(ctx);
        if (mode.equals(prev)) return;
        PrefsManager.setUsageMode(ctx, mode);
        applyUsagePeriodLabels(ctx);
        pendingUsageSweep = true;
        refreshUsageDashboard(true);
    }

    private String formatUsageDuration(@NonNull Context ctx, long ms) {
        if (ms <= 0L) {
            return ctx.getString(R.string.usage_duration_m, BengaliDateFormat.digits(ctx, "0"));
        }
        if (ms < 60_000L) {
            return ctx.getString(R.string.usage_duration_lt1m);
        }
        long totalMin = ms / 60_000L;
        long hrs = totalMin / 60L;
        long mins = totalMin % 60L;
        if (hrs > 0L) {
            return ctx.getString(
                    R.string.usage_duration_hm,
                    BengaliDateFormat.digits(ctx, String.valueOf(hrs)),
                    BengaliDateFormat.digits(ctx, String.format(Locale.US, "%02d", mins))
            );
        }
        return ctx.getString(R.string.usage_duration_m, BengaliDateFormat.digits(ctx, String.valueOf(mins)));
    }

    private static final class UsageRowHolder {
        final View root;
        final ImageView icon;
        final View dot;
        final TextView name;
        final TextView percent;
        final TextView time;
        final View barTrack;
        final View barFill;
        float lastRatio = -1f;

        UsageRowHolder(View root) {
            this.root = root;
            this.icon = root.findViewById(R.id.ivUsageRowIcon);
            this.dot = root.findViewById(R.id.vUsageRowDot);
            this.name = root.findViewById(R.id.tvUsageRowName);
            this.percent = root.findViewById(R.id.tvUsageRowPercent);
            this.time = root.findViewById(R.id.tvUsageRowTime);
            this.barTrack = root.findViewById(R.id.flUsageRowBarTrack);
            this.barFill = root.findViewById(R.id.vUsageRowBarFill);
        }

        void updateBarRatio(final float ratio) {
            lastRatio = ratio;
            Runnable apply = () -> {
                int trackW = barTrack.getWidth();
                if (trackW <= 0) return;
                int targetW = Math.max(1, Math.round(trackW * lastRatio));
                ViewGroup.LayoutParams lp = barFill.getLayoutParams();
                if (lp.width != targetW) {
                    lp.width = targetW;
                    barFill.setLayoutParams(lp);
                }
            };
            if (barTrack.getWidth() > 0) {
                apply.run();
            } else {
                barTrack.post(apply);
            }
        }
    }

    private void showGreyApps() {
        if (!isAdded() || grey == null || greySeeMore == null) return;
        List<AppItem> visible = (!greyExpanded && greyApps.size() > GREY_COLLAPSED_COUNT)
                ? new ArrayList<>(greyApps.subList(0, GREY_COLLAPSED_COUNT))
                : new ArrayList<>(greyApps);
        grey.updateData(visible);
        greySeeMore.setVisibility(greyApps.size() > GREY_COLLAPSED_COUNT ? View.VISIBLE : View.GONE);
        greySeeMore.setText(greyExpanded ? R.string.btn_see_less : R.string.btn_see_more);
    }

    private void updateStatus() {
        if (!isAdded()) return;
        boolean active = LockdownManager.isLockdownActive(requireContext());
        badge.setVisibility(active ? View.VISIBLE : View.GONE);
        nextLockdown.setVisibility(active ? View.GONE : View.VISIBLE);

        if (active) {
            updateLockdownTimerText();
            toggleLockdown.setText(R.string.home_study_lockdown_active);
        } else {
            AnimUtils.setTextSmooth(status, getString(R.string.home_lockdown_off_status));
            toggleLockdown.setText(R.string.lockdown_active_banner);
        }

        final Context appCtx = requireContext().getApplicationContext();
        final boolean needNextUpdate = !active && (lastNextUpdate == 0L || (System.currentTimeMillis() - lastNextUpdate) >= 60000L);
        WORKER.execute(() -> {
            final long now = needNextUpdate ? PrefsManager.syncClockAndGetTrustedNow(appCtx) : 0L;
            final long nextAt = needNextUpdate ? AlarmScheduler.getNextLockdownStart(appCtx) : 0L;
            final boolean overlayOn = Settings.canDrawOverlays(appCtx);
            handler.post(() -> {
                if (!isAdded() || getView() == null) return;
                if (needNextUpdate && !LockdownManager.isLockdownActive(appCtx)) {
                    lastNextUpdate = now;
                    updateNextLockdown(now, nextAt);
                }
                diagnostic.setTextColor(overlayOn ? COLOR_ACTIVE_GREEN : COLOR_OFF_RED);
                diagnostic.setText(overlayOn
                        ? R.string.home_overlay_permission_active
                        : R.string.home_overlay_permission_off);
            });
        });
    }

    private void updateLockdownTimerText() {
        long sec = LockdownManager.getRemainingSeconds(requireContext());
        String clock = String.format(Locale.US, "%02d:%02d", sec / 60L, sec % 60L);
        AnimUtils.setTextSmooth(status, getString(
                R.string.home_lockdown_running_timer,
                BengaliDateFormat.digits(requireContext(), clock)
        ));
    }

    private void updateNextLockdown(long now, long at) {
        if (at <= 0L) {
            AnimUtils.setTextSmooth(nextLockdown, getString(R.string.home_no_lockdown_scheduled));
            return;
        }
        Calendar target = Calendar.getInstance();
        target.setTimeInMillis(at);
        Calendar today = Calendar.getInstance();
        today.setTimeInMillis(now);
        Calendar tomorrow = (Calendar) today.clone();
        tomorrow.add(Calendar.DAY_OF_YEAR, 1);

        boolean isToday = target.get(Calendar.YEAR) == today.get(Calendar.YEAR)
                && target.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR);
        boolean isTomorrow = target.get(Calendar.YEAR) == tomorrow.get(Calendar.YEAR)
                && target.get(Calendar.DAY_OF_YEAR) == tomorrow.get(Calendar.DAY_OF_YEAR);

        int hour = target.get(Calendar.HOUR_OF_DAY);
        int minute = target.get(Calendar.MINUTE);
        long mins = Math.max(1L, (at - now + 59999L) / 60000L);
        long hrs = mins / 60L;
        long remMins = mins % 60L;

        String day = isToday
                ? getString(R.string.label_today)
                : (isTomorrow ? getString(R.string.label_tomorrow) : BengaliDateFormat.formatDateOnly(requireContext(), at));
        String clock = BengaliDateFormat.formatTime(requireContext(), hour, minute);
        String wait;
        if (mins < 60L) {
            wait = getString(R.string.home_wait_minutes,
                    BengaliDateFormat.digits(requireContext(), String.valueOf(mins)));
        } else if (remMins == 0L) {
            wait = getString(R.string.home_wait_hours,
                    BengaliDateFormat.digits(requireContext(), String.valueOf(hrs)));
        } else {
            wait = getString(R.string.home_wait_hours_minutes,
                    BengaliDateFormat.digits(requireContext(), String.valueOf(hrs)),
                    BengaliDateFormat.digits(requireContext(), String.valueOf(remMins)));
        }
        AnimUtils.setTextSmooth(nextLockdown, getString(R.string.home_next_lockdown_format, day, clock, wait));
    }

    public void refreshAccess() {
        if (isAdded() && toggleLockdown != null) {
            boolean edit = ParentControlManager.canEdit(requireContext());
            toggleLockdown.setEnabled(edit);
            toggleLockdown.setAlpha(edit ? 1f : 0.45f);
        }
        if (isAdded() && getView() != null) {
            refreshChecklistCard(true);
        }
    }

    private void playCardEntranceOnce() {
        if (cardEntranceDone || !isAdded()) return;
        cardEntranceDone = true;
        int delay = 0;
        if (cardHomeChecklist != null && cardHomeChecklist.getVisibility() == View.VISIBLE) {
            AnimUtils.cardEntrance(cardHomeChecklist, delay);
            delay += 40;
        } else if (cardUpdatedNotice != null && cardUpdatedNotice.getVisibility() == View.VISIBLE) {
            AnimUtils.cardEntrance(cardUpdatedNotice, delay);
            delay += 40;
        }
        AnimUtils.cardEntrance(cardStatus, delay);
        if (scrollRevealHelper != null) {
            scrollRevealHelper.whenFirstLayoutReady(() -> {
                if (isAdded() && scrollRevealHelper != null && scrollRevealHelper.isRevealed(cardStopTest)) {
                    AnimUtils.cardEntrance(cardStopTest, 40);
                }
            });
        } else {
            AnimUtils.cardEntrance(cardStopTest, 40);
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded() && getView() != null) {
            lastNextUpdate = 0L;
            refreshChecklistCard(true);
            refreshGreyApps();
            pendingUsageSweep = true;
            refreshUsageDashboard(true);
            updateStatus();
            playCardEntranceOnce();
            handler.removeCallbacks(refreshTick);
            handler.postDelayed(refreshTick, 1000L);
        } else if (hidden) {
            InfoPopover.dismiss();
            if (cardHomeChecklist != null) {
                cardHomeChecklist.cancelPendingWork();
            }
            if (usagePieView != null) {
                usagePieView.cancelAnimations();
            }
            setSkeletonAnimating(false);
            handler.removeCallbacks(refreshTick);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (routinePrefs == null) {
            routinePrefs = requireContext().getApplicationContext()
                    .getSharedPreferences("routine_data", Context.MODE_PRIVATE);
        }
        routinePrefs.registerOnSharedPreferenceChangeListener(routinePrefsListener);
        if (tiersPrefs == null) {
            tiersPrefs = requireContext().getApplicationContext()
                    .getSharedPreferences("portebo_tiers", Context.MODE_PRIVATE);
        }
        tiersPrefs.registerOnSharedPreferenceChangeListener(tiersPrefsListener);
        if (isHidden()) {
            return;
        }
        applyBrandingAndCopy();
        refreshAccess();
        lastNextUpdate = 0L;
        refreshGreyApps();
        refreshUsageDashboard(!usageDashboardInitialized);
        updateStatus();
        playCardEntranceOnce();
        handler.removeCallbacks(refreshTick);
        handler.postDelayed(refreshTick, 1000L);
    }

    @Override
    public void onPause() {
        handler.removeCallbacks(refreshTick);
        handler.removeCallbacks(refreshRoutineRunnable);
        handler.removeCallbacks(refreshTiersRunnable);
        if (cardHomeChecklist != null) {
            cardHomeChecklist.cancelPendingWork();
        }
        if (usagePieView != null) {
            usagePieView.cancelHold();
        }
        setSkeletonAnimating(false);
        if (routinePrefs != null) {
            routinePrefs.unregisterOnSharedPreferenceChangeListener(routinePrefsListener);
        }
        if (tiersPrefs != null) {
            tiersPrefs.unregisterOnSharedPreferenceChangeListener(tiersPrefsListener);
        }
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        InfoPopover.dismiss();
        if (cardHomeChecklist != null) {
            cardHomeChecklist.cancelPendingWork();
        }
        if (usagePieView != null) {
            usagePieView.cancelAnimations();
            usagePieView = null;
        }
        Motion.cancelPillSweep(usagePeriodIndicator);
        setSkeletonAnimating(false);
        usageRowPool.clear();
        if (scrollRevealHelper != null) {
            scrollRevealHelper.unregister();
            scrollRevealHelper = null;
        }
        super.onDestroyView();
    }
}