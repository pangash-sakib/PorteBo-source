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
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.ImageButton;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.button.MaterialButton;
import com.sakib.portebo.R;
import com.sakib.portebo.data.AppTierManager;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.lockdown.LockdownManager;
import com.sakib.portebo.model.AppItem;
import com.sakib.portebo.overlay.DebugLog;
import com.sakib.portebo.security.ParentControlManager;
import com.sakib.portebo.service.AlarmScheduler;
import com.sakib.portebo.ui.adapter.GreylistMonitorAdapter;
import com.sakib.portebo.ui.adapter.HomeAppAdapter;
import com.sakib.portebo.update.UpdateManager;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.AppToast;
import com.sakib.portebo.util.BengaliDateFormat;
import com.sakib.portebo.util.IconCache;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class HomeFragment extends Fragment {
    private static final int APPS_COLLAPSED_COUNT = 8;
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

    private RecyclerView rvApps, rvGrey;
    private HomeAppAdapter home;
    private GreylistMonitorAdapter grey;
    private TextView status, diagnostic, nextLockdown;
    private TextView appsHeader, goToTiers, stopTitle, stopSubtitle, greyTitle, greyDesc, greySeeMore;
    private TextView updatedNoticeTitle;
    private ImageButton greyInfoBtn, updatedNoticeDismissBtn;
    private ChecklistCard cardHomeChecklist;
    private View cardUpdatedNotice;
    private View badge, cardStatus, cardStopTest;
    private MaterialButton toggleLockdown, seeMore, previewStopButton, updatedSeeWhatsNewBtn;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    private boolean expanded, greyExpanded, cardEntranceDone, firstDrawLogged;
    private long lastNextUpdate;
    private int appsLoadGen = 0;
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
        rvApps = r.findViewById(R.id.rvHomeApps);
        rvGrey = r.findViewById(R.id.rvGreylistTrackers);
        status = r.findViewById(R.id.tvLockdownStatus);
        diagnostic = r.findViewById(R.id.tvDiagnosticLine);
        nextLockdown = r.findViewById(R.id.tvNextLockdown);
        badge = r.findViewById(R.id.tvNoCancelBadge);
        toggleLockdown = r.findViewById(R.id.btnToggleLockdown);
        seeMore = r.findViewById(R.id.btnSeeMore);
        previewStopButton = r.findViewById(R.id.btnPreviewStopScreen);
        appsHeader = r.findViewById(R.id.tvHomeAppsHeader);
        goToTiers = r.findViewById(R.id.btnGoToTiers);
        stopTitle = r.findViewById(R.id.tvStopTestTitle);
        stopSubtitle = r.findViewById(R.id.tvStopTestSubtitle);
        greyTitle = r.findViewById(R.id.tvGreylistTitle);
        greyInfoBtn = r.findViewById(R.id.btnGreylistInfo);
        greyDesc = r.findViewById(R.id.tvGreylistDesc);
        greySeeMore = r.findViewById(R.id.btnGreylistSeeMore);

        goToTiers.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).switchFragment(1);
            }
        });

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

        seeMore.setOnClickListener(v -> {
            expanded = !expanded;
            refreshApps();
        });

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
                toggleLockdown, previewStopButton, goToTiers, seeMore, greySeeMore, greyInfoBtn,
                updatedNoticeDismissBtn, updatedSeeWhatsNewBtn
        );

        rvApps.setLayoutManager(new GridLayoutManager(requireContext(), 4));
        rvApps.setItemAnimator(null);
        home = new HomeAppAdapter(requireContext(), new ArrayList<>());
        rvApps.setAdapter(home);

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
        ThemePaletteManager.applyAccentText(goToTiers, greySeeMore);
        ThemePaletteManager.applyNeutralOutline(seeMore, 14);
        ThemePaletteManager.applyAccentOutline(updatedSeeWhatsNewBtn, 1, 10);

        if (updatedNoticeTitle != null && isAdded()) {
            updatedNoticeTitle.setText(formatUpdatedNoticeTitle(requireContext()));
        }
        if (updatedSeeWhatsNewBtn != null) {
            updatedSeeWhatsNewBtn.setText(R.string.updated_notice_see_whats_new);
        }
        appsHeader.setText(R.string.home_installed_apps);
        goToTiers.setText(R.string.btn_edit_tiers);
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
        if (!isAdded()) return;
        final int gen = ++appsLoadGen;
        final boolean showAll = expanded;
        final Context appCtx = requireContext().getApplicationContext();
        AppTierManager.getAllAppsAsync(appCtx, all -> {
            if (!isAdded() || getView() == null || gen != appsLoadGen) return;
            WORKER.execute(() -> {
                List<AppItem> visibleApps = (!showAll && all.size() > APPS_COLLAPSED_COUNT)
                        ? new ArrayList<>(all.subList(0, APPS_COLLAPSED_COUNT))
                        : new ArrayList<>(all);
                List<AppItem> newGreyApps = new ArrayList<>();
                List<String> iconPkgs = new ArrayList<>(visibleApps.size());
                for (AppItem item : visibleApps) {
                    iconPkgs.add(item.getPackageName());
                }
                for (AppItem item : all) {
                    if (item.getTier() == AppItem.Tier.GREYLIST) {
                        newGreyApps.add(item);
                    }
                }
                IconCache.preload(appCtx, iconPkgs);
                int totalSize = all.size();
                handler.post(() -> {
                    if (!isAdded() || getView() == null || gen != appsLoadGen) return;
                    home.updateData(visibleApps);
                    greyApps = newGreyApps;
                    showGreyApps();
                    seeMore.setVisibility(totalSize > APPS_COLLAPSED_COUNT ? View.VISIBLE : View.GONE);
                    seeMore.setText(expanded ? R.string.btn_see_less : R.string.btn_see_more);
                });
            });
        });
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
            refreshApps();
            updateStatus();
            playCardEntranceOnce();
            handler.removeCallbacks(refreshTick);
            handler.postDelayed(refreshTick, 1000L);
        } else if (hidden) {
            InfoPopover.dismiss();
            if (cardHomeChecklist != null) {
                cardHomeChecklist.cancelPendingWork();
            }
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
        refreshApps();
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
        if (scrollRevealHelper != null) {
            scrollRevealHelper.unregister();
            scrollRevealHelper = null;
        }
        super.onDestroyView();
    }
}