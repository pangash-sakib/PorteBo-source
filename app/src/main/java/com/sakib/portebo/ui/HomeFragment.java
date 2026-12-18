package com.sakib.portebo.ui;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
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
import android.widget.LinearLayout;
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
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.AppToast;
import com.sakib.portebo.util.BengaliDateFormat;
import com.sakib.portebo.util.IconCache;
import com.sakib.portebo.util.SuccessTickView;
import java.util.ArrayList;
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
    private TextView getStartedTitle, getStartedProgress, getStartedAllSet;
    private TextView stepTiersLabel, stepRoutineLabel, stepGuardianLabel;
    private TextView newFeaturesTitle, newFeaturesProgress;
    private ImageButton greyInfoBtn, getStartedDismissBtn, stepGuardianInfoBtn, newFeaturesDismissBtn;
    private ViewGroup layoutHomeContent;
    private LinearLayout newFeaturesRowsContainer;
    private View badge, cardGetStarted, cardNewFeatures, cardStatus, cardStopTest;
    private View circleStepTiers, circleStepRoutine, circleStepGuardian;
    private SuccessTickView tickStepTiers, tickStepRoutine, tickStepGuardian;
    private MaterialButton toggleLockdown, seeMore, previewStopButton;
    private MaterialButton stepTiersOpenBtn, stepRoutineOpenBtn, stepGuardianOpenBtn;
    private final List<NewFeatureRowHolder> newFeatureRows = new ArrayList<>();
    private long renderedNewFeaturesPrev = -1L;
    private long renderedNewFeaturesCurr = -1L;
    private boolean gettingStartedCompleteScheduled = false;
    private boolean newFeaturesCompleteScheduled = false;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    private static final class NewFeatureRowHolder {
        final NewFeatures.FeatureEntry entry;
        final View circleView;
        final SuccessTickView tickView;
        final TextView titleView;
        final TextView descView;
        final MaterialButton openBtn;

        NewFeatureRowHolder(
                NewFeatures.FeatureEntry entry,
                View circleView,
                SuccessTickView tickView,
                TextView titleView,
                TextView descView,
                MaterialButton openBtn
        ) {
            this.entry = entry;
            this.circleView = circleView;
            this.tickView = tickView;
            this.titleView = titleView;
            this.descView = descView;
            this.openBtn = openBtn;
        }
    }

    private boolean expanded, greyExpanded, cardEntranceDone, firstDrawLogged;
    private long lastNextUpdate;
    private int appsLoadGen = 0;
    @Nullable
    private AnimUtils.ScrollRevealHelper scrollRevealHelper;
    private List<AppItem> greyApps = new ArrayList<>();
    private SharedPreferences routinePrefs, tiersPrefs;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable completeGettingStartedRunnable = () -> {
        gettingStartedCompleteScheduled = false;
        if (!isAdded() || getView() == null || cardGetStarted == null) return;
        PrefsManager.markGettingStartedCompleted(requireContext());
        collapseHomeCard(cardGetStarted);
    };
    private final Runnable completeNewFeaturesRunnable = () -> {
        newFeaturesCompleteScheduled = false;
        if (!isAdded() || getView() == null || cardNewFeatures == null) return;
        PrefsManager.markNewFeaturesCompleted(requireContext());
        collapseHomeCard(cardNewFeatures);
    };
    private final Runnable refreshRoutineRunnable = () -> {
        if (!isAdded() || getView() == null) return;
        lastNextUpdate = 0L;
        updateStatus();
        refreshGettingStartedCard(true);
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener routinePrefsListener =
            (sharedPreferences, key) -> {
                handler.removeCallbacks(refreshRoutineRunnable);
                handler.post(refreshRoutineRunnable);
            };
    private final Runnable refreshTiersRunnable = () -> {
        if (!isAdded() || getView() == null) return;
        refreshApps();
        refreshGettingStartedCard(true);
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
        layoutHomeContent = r.findViewById(R.id.layoutHomeContent);
        cardGetStarted = r.findViewById(R.id.cardGetStarted);
        getStartedTitle = r.findViewById(R.id.tvGetStartedTitle);
        getStartedProgress = r.findViewById(R.id.tvGetStartedProgress);
        getStartedAllSet = r.findViewById(R.id.tvGetStartedAllSet);
        getStartedDismissBtn = r.findViewById(R.id.btnGetStartedDismiss);
        circleStepTiers = r.findViewById(R.id.circleStepTiers);
        tickStepTiers = r.findViewById(R.id.tickStepTiers);
        stepTiersLabel = r.findViewById(R.id.tvStepTiers);
        stepTiersOpenBtn = r.findViewById(R.id.btnStepTiersOpen);
        circleStepRoutine = r.findViewById(R.id.circleStepRoutine);
        tickStepRoutine = r.findViewById(R.id.tickStepRoutine);
        stepRoutineLabel = r.findViewById(R.id.tvStepRoutine);
        stepRoutineOpenBtn = r.findViewById(R.id.btnStepRoutineOpen);
        circleStepGuardian = r.findViewById(R.id.circleStepGuardian);
        tickStepGuardian = r.findViewById(R.id.tickStepGuardian);
        stepGuardianLabel = r.findViewById(R.id.tvStepGuardian);
        stepGuardianInfoBtn = r.findViewById(R.id.btnStepGuardianInfo);
        stepGuardianOpenBtn = r.findViewById(R.id.btnStepGuardianOpen);
        cardNewFeatures = r.findViewById(R.id.cardNewFeatures);
        newFeaturesTitle = r.findViewById(R.id.tvNewFeaturesTitle);
        newFeaturesProgress = r.findViewById(R.id.tvNewFeaturesProgress);
        newFeaturesDismissBtn = r.findViewById(R.id.btnNewFeaturesDismiss);
        newFeaturesRowsContainer = r.findViewById(R.id.layoutNewFeaturesRows);
        cardStatus = r.findViewById(R.id.cardHomeStatus);
        cardStopTest = r.findViewById(R.id.cardHomeStopTest);
        cardEntranceDone = false;
        gettingStartedCompleteScheduled = false;
        newFeaturesCompleteScheduled = false;
        renderedNewFeaturesPrev = -1L;
        renderedNewFeaturesCurr = -1L;
        newFeatureRows.clear();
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
        if (getStartedDismissBtn != null) {
            getStartedDismissBtn.setOnClickListener(v -> {
                cancelGettingStartedComplete();
                PrefsManager.markGettingStartedDismissed(requireContext());
                collapseHomeCard(cardGetStarted);
                AppToast.info(getView(), getString(R.string.get_started_dismissed_toast));
            });
        }
        if (newFeaturesDismissBtn != null) {
            newFeaturesDismissBtn.setOnClickListener(v -> {
                cancelNewFeaturesComplete();
                PrefsManager.markNewFeaturesDismissed(requireContext());
                collapseHomeCard(cardNewFeatures);
            });
        }
        if (stepTiersOpenBtn != null) {
            stepTiersOpenBtn.setOnClickListener(v -> {
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).switchFragment(1);
                }
            });
        }
        if (stepRoutineOpenBtn != null) {
            stepRoutineOpenBtn.setOnClickListener(v -> {
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).switchFragment(2);
                }
            });
        }
        if (stepGuardianOpenBtn != null) {
            stepGuardianOpenBtn.setOnClickListener(v -> {
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).openGuardianSetup();
                }
            });
        }
        if (stepGuardianInfoBtn != null) {
            stepGuardianInfoBtn.setOnClickListener(v ->
                    InfoPopover.show(stepGuardianInfoBtn, R.string.info_guardian_title, R.string.info_guardian_body)
            );
        }
        AnimUtils.attachPress(
                toggleLockdown, previewStopButton, goToTiers, seeMore, greySeeMore, greyInfoBtn,
                getStartedDismissBtn, stepTiersOpenBtn, stepRoutineOpenBtn, stepGuardianOpenBtn,
                stepGuardianInfoBtn, newFeaturesDismissBtn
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
        refreshGettingStartedCard(false);
        refreshNewFeaturesCard(false);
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
        ThemePaletteManager.applyAccentOutline(stepTiersOpenBtn, 1, 10);
        ThemePaletteManager.applyAccentOutline(stepRoutineOpenBtn, 1, 10);
        ThemePaletteManager.applyAccentOutline(stepGuardianOpenBtn, 1, 10);

        if (getStartedTitle != null) getStartedTitle.setText(R.string.get_started_title);
        if (getStartedAllSet != null) getStartedAllSet.setText(R.string.get_started_all_set);
        if (stepTiersLabel != null) stepTiersLabel.setText(R.string.get_started_step_tiers);
        if (stepRoutineLabel != null) stepRoutineLabel.setText(R.string.get_started_step_routine);
        if (stepGuardianLabel != null) stepGuardianLabel.setText(R.string.get_started_step_guardian);
        if (stepTiersOpenBtn != null) stepTiersOpenBtn.setText(R.string.get_started_open);
        if (stepRoutineOpenBtn != null) stepRoutineOpenBtn.setText(R.string.get_started_open);
        if (stepGuardianOpenBtn != null) stepGuardianOpenBtn.setText(R.string.get_started_open);
        if (newFeaturesTitle != null) newFeaturesTitle.setText(R.string.new_features_title);
        for (NewFeatureRowHolder holder : newFeatureRows) {
            ThemePaletteManager.applyAccentOutline(holder.openBtn, 1, 10);
            holder.titleView.setText(holder.entry.titleRes);
            holder.descView.setText(holder.entry.descRes);
            holder.openBtn.setText(R.string.get_started_open);
        }

        appsHeader.setText(R.string.home_installed_apps);
        goToTiers.setText(R.string.btn_edit_tiers);
        stopTitle.setText(R.string.home_stop_screen_test_title);
        stopSubtitle.setText(R.string.home_stop_screen_test_subtitle);
        previewStopButton.setText(R.string.preview_stop_screen);
        greyTitle.setText(R.string.greylist_trackers_title);
        greyDesc.setText(R.string.greylist_trackers_desc);
    }

    private void cancelGettingStartedComplete() {
        gettingStartedCompleteScheduled = false;
        handler.removeCallbacks(completeGettingStartedRunnable);
    }

    private void cancelNewFeaturesComplete() {
        newFeaturesCompleteScheduled = false;
        handler.removeCallbacks(completeNewFeaturesRunnable);
    }

    private void collapseHomeCard(@Nullable View cardView) {
        if (cardView == null || cardView.getVisibility() == View.GONE) return;
        Context ctx = getContext();
        if (ctx != null && AnimUtils.areAnimationsEnabled(ctx)
                && layoutHomeContent != null && layoutHomeContent.isLaidOut()) {
            TransitionManager.endTransitions(layoutHomeContent);
            TransitionSet transition = new TransitionSet()
                    .setOrdering(TransitionSet.ORDERING_TOGETHER)
                    .addTransition(new Fade(Fade.OUT))
                    .addTransition(new ChangeBounds())
                    .setDuration(260L)
                    .setInterpolator(AnimUtils.FAST_OUT_SLOW_IN);
            TransitionManager.beginDelayedTransition(layoutHomeContent, transition);
        }
        cardView.setVisibility(View.GONE);
    }

    private void refreshNewFeaturesCard(boolean allowAnimations) {
        if (!isAdded() || cardNewFeatures == null || newFeaturesRowsContainer == null) return;
        Context ctx = requireContext();
        if (!PrefsManager.isNewFeaturesVisible(ctx)) {
            cancelNewFeaturesComplete();
            cardNewFeatures.setVisibility(View.GONE);
            return;
        }
        long prev = PrefsManager.getNewFeaturesPreviousVersion(ctx);
        long curr = PrefsManager.getNewFeaturesCurrentVersion(ctx);
        List<NewFeatures.FeatureEntry> items = NewFeatures.getForRange(prev, curr);
        if (items.isEmpty()) {
            cancelNewFeaturesComplete();
            cardNewFeatures.setVisibility(View.GONE);
            return;
        }
        cardNewFeatures.setVisibility(View.VISIBLE);

        if (renderedNewFeaturesPrev != prev || renderedNewFeaturesCurr != curr || newFeatureRows.isEmpty()) {
            renderedNewFeaturesPrev = prev;
            renderedNewFeaturesCurr = curr;
            newFeatureRows.clear();
            newFeaturesRowsContainer.removeAllViews();
            LayoutInflater inflater = LayoutInflater.from(ctx);
            for (NewFeatures.FeatureEntry entry : items) {
                View row = inflater.inflate(R.layout.item_new_feature_row, newFeaturesRowsContainer, false);
                View circleView = row.findViewById(R.id.circleNewFeature);
                SuccessTickView tickView = row.findViewById(R.id.tickNewFeature);
                TextView titleView = row.findViewById(R.id.tvNewFeatureTitle);
                TextView descView = row.findViewById(R.id.tvNewFeatureDesc);
                MaterialButton openBtn = row.findViewById(R.id.btnNewFeatureOpen);

                titleView.setText(entry.titleRes);
                descView.setText(entry.descRes);
                openBtn.setText(R.string.get_started_open);
                ThemePaletteManager.applyAccentOutline(openBtn, 1, 10);
                AnimUtils.attachPress(openBtn);
                openBtn.setOnClickListener(v -> onOpenNewFeatureTarget(entry));

                newFeaturesRowsContainer.addView(row);
                newFeatureRows.add(new NewFeatureRowHolder(entry, circleView, tickView, titleView, descView, openBtn));
            }
        }

        int checkedCount = 0;
        for (NewFeatureRowHolder holder : newFeatureRows) {
            boolean checked = PrefsManager.isNewFeatureChecked(ctx, holder.entry.id);
            if (checked) {
                checkedCount++;
                holder.circleView.setVisibility(View.GONE);
                holder.tickView.setVisibility(View.VISIBLE);
                boolean newlyChecked = !PrefsManager.isNewFeatureSeen(ctx, holder.entry.id);
                if (newlyChecked) {
                    PrefsManager.markNewFeatureSeen(ctx, holder.entry.id);
                    if (allowAnimations && AnimUtils.areAnimationsEnabled(ctx)) {
                        if (holder.tickView.isAttachedToWindow()) {
                            holder.tickView.play();
                        } else {
                            holder.tickView.post(holder.tickView::play);
                        }
                    } else {
                        holder.tickView.showCompleted();
                    }
                } else {
                    holder.tickView.showCompleted();
                }
                holder.titleView.setAlpha(0.65f);
                holder.descView.setAlpha(0.65f);
                holder.openBtn.setVisibility(View.GONE);
            } else {
                holder.circleView.setVisibility(View.VISIBLE);
                holder.tickView.reset();
                holder.tickView.setVisibility(View.GONE);
                holder.titleView.setAlpha(1f);
                holder.descView.setAlpha(1f);
                holder.openBtn.setVisibility(View.VISIBLE);
            }
        }

        int total = newFeatureRows.size();
        String progressText = getString(
                R.string.get_started_progress,
                BengaliDateFormat.digits(ctx, String.valueOf(checkedCount)),
                BengaliDateFormat.digits(ctx, String.valueOf(total))
        );
        if (newFeaturesProgress != null) {
            if (allowAnimations) {
                AnimUtils.setTextSmooth(newFeaturesProgress, progressText);
            } else {
                newFeaturesProgress.setText(progressText);
            }
        }

        if (checkedCount >= total) {
            if (!AnimUtils.areAnimationsEnabled(ctx)) {
                cancelNewFeaturesComplete();
                PrefsManager.markNewFeaturesCompleted(ctx);
                cardNewFeatures.setVisibility(View.GONE);
            } else if (!newFeaturesCompleteScheduled) {
                newFeaturesCompleteScheduled = true;
                handler.removeCallbacks(completeNewFeaturesRunnable);
                handler.postDelayed(completeNewFeaturesRunnable, NEW_FEATURES_DONE_HOLD_MS);
            }
        } else {
            cancelNewFeaturesComplete();
        }
    }

    private void onOpenNewFeatureTarget(NewFeatures.FeatureEntry entry) {
        if (!isAdded() || entry == null) return;
        Context ctx = requireContext();
        switch (entry.targetScreen) {
            case HOME:
                PrefsManager.markNewFeatureChecked(ctx, entry.id);
                refreshNewFeaturesCard(true);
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

    private void refreshGettingStartedCard(boolean allowAnimations) {
        if (!isAdded() || cardGetStarted == null) return;
        Context ctx = requireContext();
        if (!PrefsManager.isGettingStartedVisible(ctx)) {
            cancelGettingStartedComplete();
            cardGetStarted.setVisibility(View.GONE);
            return;
        }
        cardGetStarted.setVisibility(View.VISIBLE);

        boolean step1Done = PrefsManager.hasChangedTier(ctx);
        boolean step2Done = PrefsManager.isGettingStartedRoutineDone(ctx);
        boolean step3Done = ParentControlManager.hasPin(ctx);

        bindGettingStartedStep(ctx, STEP_BIT_TIERS, step1Done,
                circleStepTiers, tickStepTiers, stepTiersLabel, stepTiersOpenBtn, allowAnimations);
        bindGettingStartedStep(ctx, STEP_BIT_ROUTINE, step2Done,
                circleStepRoutine, tickStepRoutine, stepRoutineLabel, stepRoutineOpenBtn, allowAnimations);
        bindGettingStartedStep(ctx, STEP_BIT_GUARDIAN, step3Done,
                circleStepGuardian, tickStepGuardian, stepGuardianLabel, stepGuardianOpenBtn, allowAnimations);

        int doneCount = (step1Done ? 1 : 0) + (step2Done ? 1 : 0) + (step3Done ? 1 : 0);
        String progressText = getString(
                R.string.get_started_progress,
                BengaliDateFormat.digits(ctx, String.valueOf(doneCount)),
                BengaliDateFormat.digits(ctx, "3")
        );
        if (getStartedProgress != null) {
            if (allowAnimations) {
                AnimUtils.setTextSmooth(getStartedProgress, progressText);
            } else {
                getStartedProgress.setText(progressText);
            }
        }

        if (doneCount == 3) {
            if (getStartedAllSet != null && getStartedAllSet.getVisibility() != View.VISIBLE) {
                getStartedAllSet.setVisibility(View.VISIBLE);
                if (allowAnimations && AnimUtils.areAnimationsEnabled(ctx)) {
                    AnimUtils.fadeInSlideUp(getStartedAllSet, 0);
                } else {
                    getStartedAllSet.setAlpha(1f);
                    getStartedAllSet.setTranslationY(0f);
                }
            }
            if (!gettingStartedCompleteScheduled) {
                gettingStartedCompleteScheduled = true;
                handler.removeCallbacks(completeGettingStartedRunnable);
                handler.postDelayed(completeGettingStartedRunnable, GET_STARTED_DONE_HOLD_MS);
            }
        } else {
            cancelGettingStartedComplete();
            if (getStartedAllSet != null) {
                getStartedAllSet.setVisibility(View.GONE);
            }
        }
    }

    private void bindGettingStartedStep(
            Context ctx,
            int stepBit,
            boolean done,
            @Nullable View circleView,
            @Nullable SuccessTickView tickView,
            @Nullable TextView labelView,
            @Nullable MaterialButton openBtn,
            boolean allowAnimations
    ) {
        if (done) {
            if (circleView != null) circleView.setVisibility(View.GONE);
            if (tickView != null) {
                tickView.setVisibility(View.VISIBLE);
                boolean newlyCompleted = !PrefsManager.isGettingStartedStepSeen(ctx, stepBit);
                if (newlyCompleted) {
                    PrefsManager.markGettingStartedStepSeen(ctx, stepBit);
                    if (allowAnimations && AnimUtils.areAnimationsEnabled(ctx)) {
                        if (tickView.isAttachedToWindow()) {
                            tickView.play();
                        } else {
                            tickView.post(tickView::play);
                        }
                    } else {
                        tickView.showCompleted();
                    }
                } else {
                    tickView.showCompleted();
                }
            }
            if (labelView != null) labelView.setAlpha(0.65f);
            if (openBtn != null) openBtn.setVisibility(View.GONE);
        } else {
            if (circleView != null) circleView.setVisibility(View.VISIBLE);
            if (tickView != null) {
                tickView.reset();
                tickView.setVisibility(View.GONE);
            }
            if (labelView != null) labelView.setAlpha(1f);
            if (openBtn != null) openBtn.setVisibility(View.VISIBLE);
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
            refreshGettingStartedCard(true);
        }
    }

    private void playCardEntranceOnce() {
        if (cardEntranceDone || !isAdded()) return;
        cardEntranceDone = true;
        int delay = 0;
        if (cardGetStarted != null && cardGetStarted.getVisibility() == View.VISIBLE) {
            AnimUtils.cardEntrance(cardGetStarted, delay);
            delay += 40;
        }
        if (cardNewFeatures != null && cardNewFeatures.getVisibility() == View.VISIBLE) {
            AnimUtils.cardEntrance(cardNewFeatures, delay);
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
            refreshGettingStartedCard(true);
            refreshNewFeaturesCard(true);
            refreshApps();
            updateStatus();
            playCardEntranceOnce();
            handler.removeCallbacks(refreshTick);
            handler.postDelayed(refreshTick, 1000L);
        } else if (hidden) {
            InfoPopover.dismiss();
            cancelGettingStartedComplete();
            cancelNewFeaturesComplete();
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
        refreshNewFeaturesCard(true);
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
        cancelGettingStartedComplete();
        cancelNewFeaturesComplete();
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
        cancelGettingStartedComplete();
        cancelNewFeaturesComplete();
        if (scrollRevealHelper != null) {
            scrollRevealHelper.unregister();
            scrollRevealHelper = null;
        }
        super.onDestroyView();
    }
}