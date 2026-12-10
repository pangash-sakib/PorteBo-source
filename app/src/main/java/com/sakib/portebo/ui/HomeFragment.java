package com.sakib.portebo.ui;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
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
import com.sakib.portebo.util.BengaliDateFormat;
import com.sakib.portebo.util.IconCache;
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

    private RecyclerView rvApps, rvGrey;
    private HomeAppAdapter home;
    private GreylistMonitorAdapter grey;
    private TextView status, diagnostic, nextLockdown;
    private TextView appsHeader, goToTiers, stopTitle, stopSubtitle, greyTitle, greyDesc, greySeeMore;
    private View badge, cardStatus, cardStopTest;
    private MaterialButton toggleLockdown, seeMore, previewStopButton;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    private boolean expanded, greyExpanded, cardEntranceDone, firstDrawLogged;
    private long lastNextUpdate;
    private int appsLoadGen = 0;
    private List<AppItem> greyApps = new ArrayList<>();
    private SharedPreferences routinePrefs, tiersPrefs;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refreshRoutineRunnable = () -> {
        if (!isAdded() || getView() == null) return;
        lastNextUpdate = 0L;
        updateStatus();
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener routinePrefsListener =
            (sharedPreferences, key) -> {
                handler.removeCallbacks(refreshRoutineRunnable);
                handler.post(refreshRoutineRunnable);
            };
    private final Runnable refreshTiersRunnable = () -> {
        if (!isAdded() || getView() == null) return;
        refreshApps();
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
        AnimUtils.attachPress(toggleLockdown, previewStopButton, goToTiers, seeMore, greySeeMore);

        rvApps.setLayoutManager(new GridLayoutManager(requireContext(), 4));
        rvApps.setItemAnimator(null);
        home = new HomeAppAdapter(requireContext(), new ArrayList<>());
        rvApps.setAdapter(home);

        rvGrey.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        rvGrey.setItemAnimator(null);
        grey = new GreylistMonitorAdapter(requireContext(), new ArrayList<>());
        rvGrey.setAdapter(grey);

        applyBrandingAndCopy();
        DebugLog.add("Perf: HomeFragment.onCreateView " + (SystemClock.elapsedRealtime() - t0) + "ms");
        return r;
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

        appsHeader.setText(LanguageManager.text(requireContext(), "Installed apps", "ফোনের সব App"));
        goToTiers.setText(LanguageManager.text(requireContext(), "Change app rules", "Rule চেঞ্জ করো"));
        stopTitle.setText(LanguageManager.text(requireContext(), "Stop screen test", "Block স্ক্রিন টেস্ট"));
        stopSubtitle.setText(LanguageManager.text(requireContext(), "Preview the app block screen", "App ব্লক স্ক্রিন কেমন দেখায় চেক করো"));
        previewStopButton.setText(LanguageManager.text(requireContext(), "Preview stop screen", "Block স্ক্রিন দেখো"));
        greyTitle.setText(LanguageManager.text(requireContext(), "Greylist timers", "Greylist টাইমার"));
        greyDesc.setText(LanguageManager.text(
                requireContext(),
                "Only the currently open app timer runs. Other app timers remain paused.",
                "যে App এখন খোলা থাকবে, শুধু সেটার Timer চলবে। বাকিগুলো Pause থাকবে।"
        ));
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
                    seeMore.setText(expanded
                            ? LanguageManager.text(requireContext(), "See less", "কম দেখো")
                            : LanguageManager.text(requireContext(), "See more", "আরও দেখো"));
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
        greySeeMore.setText(greyExpanded
                ? LanguageManager.text(requireContext(), "See less", "কম দেখো")
                : LanguageManager.text(requireContext(), "See more", "আরও দেখো"));
    }

    private void updateStatus() {
        if (!isAdded()) return;
        boolean active = LockdownManager.isLockdownActive(requireContext());
        badge.setVisibility(active ? View.VISIBLE : View.GONE);
        nextLockdown.setVisibility(active ? View.GONE : View.VISIBLE);

        if (active) {
            updateLockdownTimerText();
            toggleLockdown.setText(LanguageManager.text(
                    requireContext(),
                    "Study lockdown active",
                    "Lockdown অন আছে"
            ));
        } else {
            AnimUtils.setTextSmooth(status, LanguageManager.text(
                    requireContext(),
                    "Put the phone aside and focus on your studies.",
                    "Lockdown এখন বন্ধ। পড়তে বসলে অন করো।"
            ));
            toggleLockdown.setText(LanguageManager.text(
                    requireContext(),
                    "Turn on study lockdown",
                    "পড়ার জন্য Lockdown অন করো"
            ));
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
                diagnostic.setText(LanguageManager.text(
                        requireContext(),
                        "Overlay permission: " + (overlayOn ? "Active" : "Off"),
                        "Overlay পারমিশন: " + (overlayOn ? "অন আছে" : "অফ আছে")
                ));
            });
        });
    }

    private void updateLockdownTimerText() {
        long sec = LockdownManager.getRemainingSeconds(requireContext());
        String clock = String.format(Locale.US, "%02d:%02d", sec / 60L, sec % 60L);
        AnimUtils.setTextSmooth(status, LanguageManager.text(
                requireContext(),
                "Lockdown running · " + clock,
                "Lockdown চলছে · বাকি " + BengaliDateFormat.toBengaliDigits(clock)
        ));
    }

    private void updateNextLockdown(long now, long at) {
        if (at <= 0L) {
            AnimUtils.setTextSmooth(nextLockdown, LanguageManager.text(
                    requireContext(),
                    "No lockdown scheduled. Save a routine.",
                    "কোনো Lockdown সেট করা নেই। Routine সেভ করো।"
            ));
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

        if (!LanguageManager.isBangla(requireContext())) {
            String day = isToday ? "Today" : (isTomorrow ? "Tomorrow" : BengaliDateFormat.formatDateOnly(requireContext(), at));
            String clock = BengaliDateFormat.formatTime(requireContext(), hour, minute);
            String wait = mins < 60L
                    ? mins + " min later"
                    : hrs + " hr" + (remMins == 0 ? "" : " " + remMins + " min") + " later";
            AnimUtils.setTextSmooth(nextLockdown, "Next lockdown: " + day + " at " + clock + " (" + wait + ")");
            return;
        }

        String dayBn = isToday ? "আজ" : (isTomorrow ? "আগামীকাল" : BengaliDateFormat.formatDateOnly(requireContext(), at));
        String clockBn = BengaliDateFormat.formatTime(requireContext(), hour, minute);
        String waitBn = mins < 60L
                ? BengaliDateFormat.toBengaliDigits(mins + " মিনিট পরে")
                : BengaliDateFormat.toBengaliDigits(hrs + " ঘণ্টা" + (remMins == 0 ? "" : " " + remMins + " মিনিট") + " পরে");
        AnimUtils.setTextSmooth(nextLockdown, "নেক্সট Lockdown: " + dayBn + " " + clockBn + " (" + waitBn + ")");
    }

    public void refreshAccess() {
        if (isAdded() && toggleLockdown != null) {
            boolean edit = ParentControlManager.canEdit(requireContext());
            toggleLockdown.setEnabled(edit);
            toggleLockdown.setAlpha(edit ? 1f : 0.45f);
        }
    }

    private void playCardEntranceOnce() {
        if (cardEntranceDone || !isAdded()) return;
        cardEntranceDone = true;
        AnimUtils.cardEntrance(cardStatus, 0);
        AnimUtils.cardEntrance(cardStopTest, 40);
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded() && getView() != null) {
            lastNextUpdate = 0L;
            refreshApps();
            updateStatus();
            playCardEntranceOnce();
            handler.removeCallbacks(refreshTick);
            handler.postDelayed(refreshTick, 1000L);
        } else if (hidden) {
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
        if (routinePrefs != null) {
            routinePrefs.unregisterOnSharedPreferenceChangeListener(routinePrefsListener);
        }
        if (tiersPrefs != null) {
            tiersPrefs.unregisterOnSharedPreferenceChangeListener(tiersPrefsListener);
        }
        super.onPause();
    }
}