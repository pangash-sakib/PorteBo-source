package com.sakib.portebo.ui;

import android.app.usage.StorageStats;
import android.app.usage.StorageStatsManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.text.format.Formatter;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.DiffUtil;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Set;
import com.sakib.portebo.data.AppCategories;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.data.UsageRepository;
import com.sakib.portebo.util.Motion;
import com.sakib.portebo.util.UsageAccess;
import java.io.File;
import java.text.Collator;
import java.text.Normalizer;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.animation.ValueAnimator;
import android.util.TypedValue;
import android.view.ViewTreeObserver;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.ViewCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.button.MaterialButton;
import com.sakib.portebo.R;
import com.sakib.portebo.data.AppTierManager;
import com.sakib.portebo.model.AppItem;
import com.sakib.portebo.overlay.DebugLog;
import com.sakib.portebo.security.ParentControlManager;

import com.sakib.portebo.ui.adapter.AppTierAdapter;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.BengaliDateFormat;
import com.sakib.portebo.util.IconCache;
import com.sakib.portebo.util.AppToast;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AppTiersFragment extends Fragment {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final ExecutorService SEARCH_WORKER = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private RecyclerView list;
    private ProgressBar progressBar;
    private AppTierAdapter adapter;
    private TextView title, all, w, g, b;
    private ImageButton infoBtn;
    private int whiteCount, greyCount, blackCount;
    private int loadGen = 0;
    private long appliedDataVersion = -1L;
    private boolean firstDrawLogged;
    private boolean skipNextResumeLoad;
    private static final long ONE_YEAR_MS = 365L * 24L * 60L * 60L * 1000L;

    private static final class AppMetrics {
        final long usage30dMs;
        final long lastUsedMs;
        final long sizeBytes;
        final boolean sizeApprox;

        AppMetrics(long usage30dMs, long lastUsedMs, long sizeBytes, boolean sizeApprox) {
            this.usage30dMs = usage30dMs;
            this.lastUsedMs = lastUsedMs;
            this.sizeBytes = sizeBytes;
            this.sizeApprox = sizeApprox;
        }
    }

    private EditText search;
    private ImageButton clearSearchBtn;
    private SearchPanel searchPanel;
    private View searchScrim;
    private ValueAnimator searchSizeAnimator;
    private boolean suppressSearchTextReaction = false;
    private int searchGen = 0;
    private Map<String, AppCategories.Category> lastCategoryEnumByPkg = new HashMap<>();
    private Map<String, String> lastCategoryLabelByPkg = new HashMap<>();
    private Map<String, String> lastSearchTagsByPkg = new HashMap<>();
    private List<AppItem> lastAllApps = new ArrayList<>();
    private AppItem.Tier selectedTier;
    private View filterPillIndicator;
    private View llFilterTabs;
    private AppTiersViewModel viewModel;
    private MaterialButton saveButton;
    private boolean saveButtonShown = false;
    private static final long SAVE_SLIDE_MS = 200L;
    private AlphabetIndexView alphabetIndex;
    private AppTierSortPopover.SortMode sortMode = AppTierSortPopover.SortMode.NAME_ASC;
    private Map<String, AppMetrics> cachedMetrics = new HashMap<>();
    private boolean metricsLoadedOnce = false;
    private boolean metricsLoadedForUsage = false;
    private boolean pendingScrollToTop = false;
    private static final long INDEX_FADE_MS = 120L;
    private static final int LIST_MARGIN_END_WITH_INDEX_DP = 24;
    private static final int LIST_MARGIN_END_FULL_DP = 16;
    private View observedRootView;
    private boolean imeVisible = false;
    private boolean searchFocused = false;
    private boolean stripHidden = false;
    private boolean stripStateInitialized = false;
    private final Rect visibleFrameRect = new Rect();
    private final Runnable deferredStripUpdate = () -> {
        if (isAdded() && getView() != null) {
            updateStripVisibility(true);
        }
    };
    private final View.OnLayoutChangeListener stripLayoutListener =
            (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                int h = bottom - top;
                int oldH = oldBottom - oldTop;
                if (h <= 0) {
                    return;
                }
                if (h != oldH) {
                    v.invalidate();
                    if (oldH <= 0) {
                        v.post(() -> {
                            if (isAdded() && getView() != null) {
                                updateStripVisibility(false);
                            }
                        });
                    } else {
                        v.removeCallbacks(deferredStripUpdate);
                        v.post(deferredStripUpdate);
                    }
                }
            };
    private final ViewTreeObserver.OnGlobalLayoutListener imeLayoutListener = () -> {
        View root = observedRootView;
        if (root == null) return;
        View rootView = root.getRootView();
        if (rootView == null) return;
        int screenHeight = rootView.getHeight();
        if (screenHeight <= 0) return;
        rootView.getWindowVisibleDisplayFrame(visibleFrameRect);
        int[] rootLoc = new int[2];
        rootView.getLocationOnScreen(rootLoc);
        int keypadHeight = (rootLoc[1] + screenHeight) - visibleFrameRect.bottom;
        onImeVisibilityChanged(keypadHeight > screenHeight * 0.15f);
    };

    private final UsageAccess.Listener usageAccessListener = granted -> {
        if (!isAdded() || getView() == null) return;
        loadAppsAsync(true);
    };

    private final AppTierManager.TierDataListener tierDataListener = () -> {
        if (!isAdded() || getView() == null || isHidden()) return;
        if (AppTierManager.getDataVersion() == appliedDataVersion) return;
        loadAppsAsync();
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater i, @Nullable ViewGroup c, @Nullable Bundle s) {
        long t0 = SystemClock.elapsedRealtime();
        firstDrawLogged = false;
        View r = i.inflate(R.layout.fragment_app_tiers, c, false);
        title = r.findViewById(R.id.tvAppTiersTitle);
        infoBtn = r.findViewById(R.id.btnAppTiersInfo);
        list = r.findViewById(R.id.rvAppTiers);
        progressBar = r.findViewById(R.id.progressAppTiers);
        alphabetIndex = r.findViewById(R.id.alphabetIndexView);
        sortMode = AppTierSortPopover.SortMode.fromKey(PrefsManager.getAppTiersSort(requireContext()));
        filterPillIndicator = r.findViewById(R.id.filterPillIndicator);
        llFilterTabs = r.findViewById(R.id.llFilterTabs);
        all = r.findViewById(R.id.tvCountAll);
        w = r.findViewById(R.id.tvCountWhitelist);
        g = r.findViewById(R.id.tvCountGreylist);
        b = r.findViewById(R.id.tvCountBlacklist);
        search = r.findViewById(R.id.etSearchApps);
        clearSearchBtn = r.findViewById(R.id.btnClearSearch);
        searchPanel = r.findViewById(R.id.searchPanel);
        searchScrim = r.findViewById(R.id.viewSearchScrim);
        if (clearSearchBtn != null) {
            clearSearchBtn.setOnClickListener(v -> clearSearch());
        }
        if (searchScrim != null) {
            searchScrim.setOnClickListener(v -> closeSearchPanelAndClearFocus());
        }
        if (searchPanel != null) {
            searchPanel.setListener(new SearchPanel.Listener() {
                @Override
                public void onAppSelected(@NonNull AppItem item) {
                    onSearchResultChosen(item);
                }

                @Override
                public void onCategorySelected(@NonNull AppCategories.Category category, @NonNull String label) {
                    onSearchCategoryChosen(label);
                }
            });
        }
        viewModel = new ViewModelProvider(this).get(AppTiersViewModel.class);
        saveButton = r.findViewById(R.id.btnSaveTiers);
        saveButton.setOnClickListener(v -> saveStagedChanges());

        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setItemAnimator(null);
        adapter = new AppTierAdapter(requireContext(), new ArrayList<>(), new AppTierAdapter.OnStageActionListener() {
            @Override
            public void onStageTier(@NonNull AppItem baseItem, @NonNull AppItem.Tier nextTier) {
                if (!isAdded() || !ParentControlManager.canEdit(requireContext()) || baseItem.isProtected()) return;
                viewModel.stageTier(baseItem, nextTier);
                String pkg = baseItem.getPackageName();
                PrefsManager.addRecentAppTierPkg(requireContext(), pkg);
                adapter.setStagedEntry(pkg, viewModel.get(pkg));
                updateSaveButton(true);
                syncBackCallback();
            }

            @Override
            public void onStageQuota(@NonNull AppItem baseItem, int nextQuotaSeconds) {
                if (!isAdded() || !ParentControlManager.canEdit(requireContext()) || baseItem.isProtected()) return;
                viewModel.stageQuota(baseItem, nextQuotaSeconds);
                String pkg = baseItem.getPackageName();
                adapter.setStagedEntry(pkg, viewModel.get(pkg));
                updateSaveButton(true);
                syncBackCallback();
            }

            @Override
            public void onStageMuted(@NonNull AppItem baseItem, boolean nextMuted) {
                if (!isAdded() || !ParentControlManager.canEdit(requireContext()) || baseItem.isProtected()) return;
                viewModel.stageMuted(baseItem, nextMuted);
                String pkg = baseItem.getPackageName();
                adapter.setStagedEntry(pkg, viewModel.get(pkg));
                updateSaveButton(true);
                syncBackCallback();
            }
        });
        adapter.replaceStagedMap(viewModel.snapshot());
        adapter.setOnListChangedListener(this::updateIndexSections);
        list.setAdapter(adapter);
        if (alphabetIndex != null) {
            alphabetIndex.attachToRecyclerView(list);
            alphabetIndex.addOnLayoutChangeListener(stripLayoutListener);
        }

        all.setOnClickListener(v -> selectTier(null));
        w.setOnClickListener(v -> selectTier(AppItem.Tier.WHITELIST));
        g.setOnClickListener(v -> selectTier(AppItem.Tier.GREYLIST));
        b.setOnClickListener(v -> selectTier(AppItem.Tier.BLACKLIST));
        if (infoBtn != null) {
            infoBtn.setOnClickListener(v ->
                    InfoPopover.show(infoBtn, R.string.info_tiers_title, R.string.info_tiers_body)
            );
        }
        AnimUtils.attachPress(saveButton, all, w, g, b, infoBtn, clearSearchBtn);

        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int st, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int st, int before, int count) {
                if (suppressSearchTextReaction) {
                    updateClearButtonVisibility();
                    updateStripVisibility(true);
                    return;
                }
                String q = s != null ? s.toString() : "";
                adapter.filter(q, AppTiersFragment.this::resetListAndStripToTop);
                updateClearButtonVisibility();
                updateStripVisibility(true);
                if (searchFocused && searchPanel != null && searchPanel.isOpen()) {
                    refreshSearchPanelAsync(q);
                }
            }

            @Override
            public void afterTextChanged(Editable e) {}
        });
        search.setOnFocusChangeListener((v, hasFocus) -> {
            searchFocused = hasFocus;
            animateSearchField(hasFocus);
            updateClearButtonVisibility();
            updateStripVisibility(true);
            if (hasFocus) {
                openSearchPanel();
            } else {
                closeSearchPanel(true);
            }
        });
        search.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH
                    || actionId == EditorInfo.IME_ACTION_GO
                    || actionId == EditorInfo.IME_ACTION_DONE) {
                if (searchPanel != null && searchPanel.isOpen() && searchPanel.chooseSelectedResult()) {
                    return true;
                }
                closeSearchPanelAndClearFocus();
                return true;
            }
            return false;
        });

        applyBrandingAndCopy();
        applyFilterHighlights();
        applyAccess();
        updateSaveButton(false);
        syncBackCallback();
        DebugLog.add("Perf: AppTiersFragment.onCreateView " + (SystemClock.elapsedRealtime() - t0) + "ms");
        return r;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        long t0 = SystemClock.elapsedRealtime();
        super.onViewCreated(view, savedInstanceState);
        observedRootView = view;
        searchFocused = search != null && search.hasFocus();
        updateClearButtonVisibility();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
                boolean visible = insets.isVisible(WindowInsetsCompat.Type.ime())
                        || insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                        > insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom;
                onImeVisibilityChanged(visible);
                return insets;
            });
            ViewCompat.requestApplyInsets(view);
        } else {
            ViewTreeObserver vto = view.getViewTreeObserver();
            if (vto.isAlive()) {
                vto.addOnGlobalLayoutListener(imeLayoutListener);
            }
        }
        updateStripVisibility(false);
        if (!isHidden()) {
            skipNextResumeLoad = true;
            loadAppsAsync();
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
                    DebugLog.add("Perf: AppTiersFragment.firstDraw " + (SystemClock.elapsedRealtime() - t0) + "ms");
                }
                return true;
            }
        });
        DebugLog.add("Perf: AppTiersFragment.onViewCreated " + (SystemClock.elapsedRealtime() - t0) + "ms");
    }

    private void applyBrandingAndCopy() {
        if (!isAdded()) return;
        if (saveButton != null) {
            ThemePaletteManager.applyAccentBackground(saveButton, 12);
        }
        if (progressBar != null) {
            progressBar.setIndeterminateTintList(ColorStateList.valueOf(ThemePaletteManager.resolvePrimaryColor(requireContext())));
        }
        title.setText(R.string.app_tiers_title);
        search.setHint(R.string.app_tiers_search_hint);
        updateSaveButton(false);
    }

    public void showSortMenu(@NonNull View anchor) {
        if (!isAdded() || getView() == null) return;
        Context ctx = requireContext();
        AppTierSortPopover.show(
                anchor,
                effectiveSortMode(ctx),
                UsageAccess.isGranted(ctx),
                this::onSortSelected,
                () -> UsageAccess.openSettings(ctx),
                hasPendingChanges(),
                this::discardStagedChanges
        );
    }

    private void onSortSelected(@NonNull AppTierSortPopover.SortMode mode) {
        if (!isAdded()) return;
        sortMode = mode;
        pendingScrollToTop = true;
        PrefsManager.setAppTiersSort(requireContext(), mode.name());
        loadAppsAsync(false);
    }

    private AppTierSortPopover.SortMode effectiveSortMode(@NonNull Context ctx) {
        if (sortMode.needsUsageAccess() && !UsageAccess.isGranted(ctx)) {
            return AppTierSortPopover.SortMode.NAME_ASC;
        }
        return sortMode;
    }

    @Override
    public void onStart() {
        super.onStart();
        AppTierManager.addListener(tierDataListener);
        UsageAccess.addListener(usageAccessListener);
        if (!isHidden() && getView() != null && AppTierManager.isInitialized()
                && AppTierManager.getDataVersion() != appliedDataVersion) {
            loadAppsAsync(false);
        }
    }

    @Override
    public void onStop() {
        AppTierManager.removeListener(tierDataListener);
        UsageAccess.removeListener(usageAccessListener);
        AppTierSortPopover.dismissImmediate();
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        InfoPopover.dismiss();
        AppTierSortPopover.dismissImmediate();
        if (search != null) {
            search.setOnFocusChangeListener(null);
        }
        if (clearSearchBtn != null) {
            clearSearchBtn.setOnClickListener(null);
            clearSearchBtn = null;
        }
        if (searchSizeAnimator != null) {
            searchSizeAnimator.cancel();
            searchSizeAnimator = null;
        }
        if (searchPanel != null) {
            searchPanel.cancelAnimations();
            searchPanel.setListener(null);
            searchPanel = null;
        }
        if (searchScrim != null) {
            searchScrim.setOnClickListener(null);
            searchScrim = null;
        }
        Motion.cancelPillSweep(filterPillIndicator);
        if (adapter != null) {
            adapter.cancelPulse();
        }
        if (observedRootView != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ViewCompat.setOnApplyWindowInsetsListener(observedRootView, null);
            } else {
                ViewTreeObserver vto = observedRootView.getViewTreeObserver();
                if (vto.isAlive()) {
                    vto.removeOnGlobalLayoutListener(imeLayoutListener);
                }
            }
            observedRootView = null;
        }
        if (alphabetIndex != null) {
            alphabetIndex.animate().cancel();
            alphabetIndex.removeCallbacks(deferredStripUpdate);
            alphabetIndex.removeOnLayoutChangeListener(stripLayoutListener);
            alphabetIndex.detachFromRecyclerView();
            alphabetIndex = null;
        }
        imeVisible = false;
        searchFocused = false;
        stripHidden = false;
        stripStateInitialized = false;
        pendingScrollToTop = false;
        if (saveButton != null) {
            saveButton.animate().cancel();
            saveButton = null;
        }
        saveButtonShown = false;
        mainHandler.removeCallbacksAndMessages(null);
        progressBar = null;
        super.onDestroyView();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden) {
            InfoPopover.dismiss();
            AppTierSortPopover.dismissImmediate();
            closeSearchPanel(false);
            if (alphabetIndex != null) alphabetIndex.hideBubbleImmediate();
        } else if (isAdded() && getView() != null) {
            applyBrandingAndCopy();
            applyFilterHighlights();
            applyAccess();
            if (alphabetIndex != null) alphabetIndex.refreshTheme();
            updateStripVisibility(false);
            loadAppsAsync(false);
        }
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        stripStateInitialized = false;
        if (alphabetIndex != null) {
            alphabetIndex.post(() -> {
                if (isAdded() && getView() != null && alphabetIndex != null) {
                    alphabetIndex.invalidate();
                    updateStripVisibility(false);
                }
            });
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (isHidden()) {
            return;
        }
        UsageAccess.recheck(requireContext());
        updateClearButtonVisibility();
        updateStripVisibility(false);
        if (skipNextResumeLoad) {
            skipNextResumeLoad = false;
            return;
        }
        applyBrandingAndCopy();
        if (alphabetIndex != null) alphabetIndex.refreshTheme();
        loadAppsAsync(false);
        applyFilterHighlights();
        applyAccess();
    }

    private void loadAppsAsync() {
        loadAppsAsync(false);
    }

    private void loadAppsAsync(boolean forceRefreshMetrics) {
        if (!isAdded() || getView() == null) return;
        final int gen = ++loadGen;
        if (progressBar != null && (adapter == null || adapter.getItemCount() == 0)) {
            progressBar.setVisibility(View.VISIBLE);
        }
        final Context appCtx = requireContext().getApplicationContext();
        final String currentQuery = search != null && search.getText() != null
                ? search.getText().toString()
                : "";
        final AppItem.Tier tierSnapshot = selectedTier;
        final boolean hasUsage = UsageAccess.isGranted(appCtx);
        final AppTierSortPopover.SortMode mode = effectiveSortMode(appCtx);
        final List<AppItem> diffBaseItems = adapter != null ? adapter.getShownSnapshot() : new ArrayList<>();
        final Map<String, String> diffBaseSubs = adapter != null ? adapter.getSubtitlesSnapshot() : new HashMap<>();
        final Map<String, String> diffBaseCats = adapter != null ? adapter.getCategoriesSnapshot() : new HashMap<>();
        final Map<String, AppTiersViewModel.PendingEdit> diffBaseStaged =
                adapter != null ? adapter.getStagedSnapshot() : new HashMap<>();

        AppTierManager.getAllAppsAsync(appCtx, apps -> {
            if (!isAdded() || getView() == null || gen != loadGen) return;
            final long versionSnapshot = AppTierManager.getDataVersion();
            final Set<String> installedPkgs = new HashSet<>(apps.size());
            for (AppItem item : apps) {
                installedPkgs.add(item.getPackageName());
            }
            if (viewModel != null && viewModel.pruneRemovedPackages(installedPkgs)) {
                updateSaveButton(false);
                syncBackCallback();
            }
            final Map<String, AppTiersViewModel.PendingEdit> nextStaged =
                    viewModel != null ? viewModel.snapshot() : new HashMap<>();
            WORKER.execute(() -> {
                if (forceRefreshMetrics || !metricsLoadedOnce || metricsLoadedForUsage != hasUsage) {
                    cachedMetrics = computeMetrics(appCtx, apps, hasUsage);
                    metricsLoadedOnce = true;
                    metricsLoadedForUsage = hasUsage;
                }
                final Map<String, AppMetrics> metrics = cachedMetrics;
                Map<String, AppCategories.Result> catResults = AppCategories.resolveAll(appCtx, apps);
                List<AppItem> sorted = new ArrayList<>(apps);
                sortApps(sorted, metrics, mode);

                Context loc = LanguageManager.wrap(appCtx);
                Context enCtx = contextForLocale(appCtx, Locale.ENGLISH);
                Context bnCtx = contextForLocale(appCtx, new Locale("bn", "BD"));
                String protectedEn = enCtx.getString(R.string.tier_protected_badge);
                String protectedBn = bnCtx.getString(R.string.tier_protected_badge);
                long nowMs = System.currentTimeMillis();
                Map<String, String> subtitles = new HashMap<>(sorted.size());
                Map<String, String> categories = new HashMap<>(sorted.size());
                Map<String, AppCategories.Category> categoryEnums = new HashMap<>(sorted.size());
                Map<String, String> searchTags = new HashMap<>(sorted.size());
                int wc = 0, gc = 0, bc = 0;
                String[] queryWords = AppTierAdapter.splitQueryWords(currentQuery);
                List<AppItem> filtered = new ArrayList<>(sorted.size());
                List<String> iconPkgs = new ArrayList<>(12);
                for (AppItem item : sorted) {
                    if (item.getTier() == AppItem.Tier.WHITELIST) wc++;
                    else if (item.getTier() == AppItem.Tier.GREYLIST) gc++;
                    else bc++;

                    String pkg = item.getPackageName();
                    AppCategories.Result catRes = catResults.get(pkg);
                    AppCategories.Category cat = catRes != null ? catRes.category : AppCategories.Category.OTHERS;
                    categoryEnums.put(pkg, cat);
                    categories.put(pkg, cat.label(loc));
                    StringBuilder tagBuilder = new StringBuilder();
                    tagBuilder.append(cat.label(enCtx)).append(' ').append(cat.label(bnCtx));
                    if (item.isProtected()) {
                        tagBuilder.append(' ').append(protectedEn).append(' ').append(protectedBn);
                    }
                    String normalizedTags = AppTierAdapter.normalizeForSearch(tagBuilder.toString());
                    searchTags.put(pkg, normalizedTags);

                    if (!mode.isNameSort()) {
                        subtitles.put(
                                pkg,
                                formatMetaSubtitle(loc, mode, metrics.get(pkg), nowMs)
                        );
                    }

                    boolean matchesText = AppTierAdapter.matchesSearch(item, normalizedTags, queryWords);
                    boolean matchesTier = tierSnapshot == null || item.getTier() == tierSnapshot;
                    if (matchesText && matchesTier) {
                        filtered.add(item);
                        if (iconPkgs.size() < 12) {
                            iconPkgs.add(pkg);
                        }
                    }
                }
                IconCache.preload(appCtx, iconPkgs);
                DiffUtil.DiffResult diff = AppTierAdapter.calculateDiff(
                        diffBaseItems, diffBaseSubs, diffBaseCats, diffBaseStaged,
                        filtered, subtitles, categories, nextStaged
                );
                final int fw = wc, fg = gc, fb = bc, ft = sorted.size();
                mainHandler.post(() -> {
                    if (!isAdded() || getView() == null || gen != loadGen) return;
                    final boolean scrollToTop = pendingScrollToTop;
                    pendingScrollToTop = false;
                    appliedDataVersion = versionSnapshot;
                    whiteCount = fw;
                    greyCount = fg;
                    blackCount = fb;
                    final Runnable commitCallback = scrollToTop ? () -> {
                        if (list != null) {
                            list.stopScroll();
                            RecyclerView.LayoutManager lm = list.getLayoutManager();
                            if (lm instanceof LinearLayoutManager) {
                                ((LinearLayoutManager) lm).scrollToPositionWithOffset(0, 0);
                            } else {
                                list.scrollToPosition(0);
                            }
                        }
                        if (alphabetIndex != null) {
                            alphabetIndex.resetToTop();
                        }
                    } : null;
                    lastAllApps = new ArrayList<>(sorted);
                    lastCategoryEnumByPkg = categoryEnums;
                    lastCategoryLabelByPkg = categories;
                    lastSearchTagsByPkg = searchTags;
                    if (adapter != null) {
                        adapter.setSearchTags(searchTags);
                        adapter.applySortedResult(
                                sorted, filtered, subtitles, categories, nextStaged, mode,
                                currentQuery, tierSnapshot,
                                diffBaseItems, diffBaseSubs, diffBaseCats, diffBaseStaged, diff,
                                commitCallback
                        );
                    }
                    if (searchFocused && searchPanel != null && searchPanel.isOpen()) {
                        refreshSearchPanelAsync(currentQuery);
                    }
                    drawCounts(ft);
                    if (progressBar != null && (AppTierManager.isInitialized() || !apps.isEmpty())) {
                        progressBar.setVisibility(View.GONE);
                    }
                });
            });
        });
    }

    private Map<String, AppMetrics> computeMetrics(Context appCtx, List<AppItem> apps, boolean hasUsage) {
        Map<String, Long> usage30dMap = new HashMap<>();
        Map<String, Long> lastUsedMap = new HashMap<>();
        long now = System.currentTimeMillis();

        if (hasUsage) {
            try {
                UsageRepository.UsageReport report = UsageRepository.loadCached(appCtx, UsageRepository.Period.DAYS_30);
                if (report == null) {
                    report = UsageRepository.load(appCtx, UsageRepository.Period.DAYS_30);
                }
                if (report != null) {
                    for (UsageRepository.AppUsage u : report.apps) {
                        usage30dMap.put(u.packageName, u.foregroundMs);
                    }
                }
            } catch (Exception ignored) { }

            try {
                UsageStatsManager usm = (UsageStatsManager) appCtx.getSystemService(Context.USAGE_STATS_SERVICE);
                if (usm != null) {
                    List<UsageStats> stats = usm.queryUsageStats(
                            UsageStatsManager.INTERVAL_BEST,
                            now - ONE_YEAR_MS,
                            now
                    );
                    if (stats != null) {
                        for (UsageStats us : stats) {
                            if (us == null || us.getPackageName() == null) continue;
                            long t = us.getLastTimeUsed();
                            if (t <= 0L || t > now + 60_000L) continue;
                            Long prev = lastUsedMap.get(us.getPackageName());
                            if (prev == null || t > prev) {
                                lastUsedMap.put(us.getPackageName(), t);
                            }
                        }
                    }
                }
            } catch (Exception ignored) { }
        }

        PackageManager pm = appCtx.getPackageManager();
        StorageStatsManager ssm = null;
        if (hasUsage && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                ssm = (StorageStatsManager) appCtx.getSystemService(Context.STORAGE_STATS_SERVICE);
            } catch (Exception ignored) {
                ssm = null;
            }
        }

        Map<String, AppMetrics> out = new HashMap<>(apps.size());
        for (AppItem item : apps) {
            String pkg = item.getPackageName();
            long usageMs = usage30dMap.containsKey(pkg) ? usage30dMap.get(pkg) : 0L;
            long lastUsed = lastUsedMap.containsKey(pkg) ? lastUsedMap.get(pkg) : 0L;
            long sizeBytes = 0L;
            boolean sizeApprox = true;
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                if (ssm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    try {
                        StorageStats ss = ssm.queryStatsForPackage(ai.storageUuid, pkg, Process.myUserHandle());
                        sizeBytes = Math.max(0L, ss.getAppBytes() + ss.getDataBytes());
                        sizeApprox = false;
                    } catch (Exception ignored) { }
                }
                if (sizeApprox) {
                    sizeBytes = computeApkSizeBytes(ai);
                }
            } catch (Exception ignored) { }
            out.put(pkg, new AppMetrics(usageMs, lastUsed, sizeBytes, sizeApprox));
        }
        return out;
    }

    private static long computeApkSizeBytes(ApplicationInfo ai) {
        long total = 0L;
        if (ai.sourceDir != null) {
            total += new File(ai.sourceDir).length();
        }
        if (ai.splitSourceDirs != null) {
            for (String split : ai.splitSourceDirs) {
                if (split != null) {
                    total += new File(split).length();
                }
            }
        }
        return total;
    }

    private static void sortApps(
            List<AppItem> list,
            Map<String, AppMetrics> metrics,
            AppTierSortPopover.SortMode mode
    ) {
        final Collator collator = Collator.getInstance(Locale.getDefault());
        collator.setStrength(Collator.PRIMARY);
        final Comparator<AppItem> nameAsc = (a, b) -> {
            int ba = sectionBucket(a.getName());
            int bb = sectionBucket(b.getName());
            if (ba != bb) return Integer.compare(ba, bb);
            int cmp = collator.compare(
                    a.getName() == null ? "" : a.getName(),
                    b.getName() == null ? "" : b.getName()
            );
            if (cmp != 0) return cmp;
            return a.getPackageName().compareTo(b.getPackageName());
        };

        switch (mode) {
            case NAME_DESC:
                list.sort((a, b) -> nameAsc.compare(b, a));
                break;
            case USAGE_DESC:
                list.sort((a, b) -> {
                    long ua = getUsageMs(metrics, a);
                    long ub = getUsageMs(metrics, b);
                    int cmp = Long.compare(ub, ua);
                    return cmp != 0 ? cmp : nameAsc.compare(a, b);
                });
                break;
            case USAGE_ASC:
                list.sort((a, b) -> {
                    long ua = getUsageMs(metrics, a);
                    long ub = getUsageMs(metrics, b);
                    int cmp = Long.compare(ua, ub);
                    return cmp != 0 ? cmp : nameAsc.compare(a, b);
                });
                break;
            case LAST_USED_DESC:
                list.sort((a, b) -> {
                    long la = getLastUsedMs(metrics, a);
                    long lb = getLastUsedMs(metrics, b);
                    int cmp = Long.compare(lb, la);
                    return cmp != 0 ? cmp : nameAsc.compare(a, b);
                });
                break;
            case LAST_USED_ASC:
                list.sort((a, b) -> {
                    long la = getLastUsedMs(metrics, a);
                    long lb = getLastUsedMs(metrics, b);
                    if (la == 0L && lb > 0L) return 1;
                    if (lb == 0L && la > 0L) return -1;
                    int cmp = Long.compare(la, lb);
                    return cmp != 0 ? cmp : nameAsc.compare(a, b);
                });
                break;
            case SIZE_DESC:
                list.sort((a, b) -> {
                    long sa = getSizeBytes(metrics, a);
                    long sb = getSizeBytes(metrics, b);
                    int cmp = Long.compare(sb, sa);
                    return cmp != 0 ? cmp : nameAsc.compare(a, b);
                });
                break;
            case SIZE_ASC:
                list.sort((a, b) -> {
                    long sa = getSizeBytes(metrics, a);
                    long sb = getSizeBytes(metrics, b);
                    if (sa <= 0L && sb > 0L) return 1;
                    if (sb <= 0L && sa > 0L) return -1;
                    int cmp = Long.compare(sa, sb);
                    return cmp != 0 ? cmp : nameAsc.compare(a, b);
                });
                break;
            case NAME_ASC:
            default:
                list.sort(nameAsc);
                break;
        }
    }

    private static long getUsageMs(Map<String, AppMetrics> metrics, AppItem a) {
        AppMetrics m = metrics.get(a.getPackageName());
        return m != null ? m.usage30dMs : 0L;
    }

    private static long getLastUsedMs(Map<String, AppMetrics> metrics, AppItem a) {
        AppMetrics m = metrics.get(a.getPackageName());
        return m != null ? m.lastUsedMs : 0L;
    }

    private static long getSizeBytes(Map<String, AppMetrics> metrics, AppItem a) {
        AppMetrics m = metrics.get(a.getPackageName());
        return m != null ? m.sizeBytes : 0L;
    }

    private String formatMetaSubtitle(
            Context loc,
            AppTierSortPopover.SortMode mode,
            AppMetrics m,
            long nowMs
    ) {
        if (m == null) return "";
        switch (mode) {
            case USAGE_DESC:
            case USAGE_ASC: {
                if (m.usage30dMs <= 0L) {
                    return loc.getString(R.string.tier_meta_usage_none);
                }
                String dur = formatDurationShort(loc, m.usage30dMs);
                return loc.getString(R.string.tier_meta_usage_30d, dur);
            }
            case LAST_USED_DESC:
            case LAST_USED_ASC: {
                if (m.lastUsedMs <= 0L) {
                    return loc.getString(R.string.tier_meta_last_used_none);
                }
                long diff = Math.max(0L, nowMs - m.lastUsedMs);
                long mins = diff / 60_000L;
                if (mins < 1L) {
                    return loc.getString(R.string.tier_meta_last_used_now);
                }
                if (mins < 60L) {
                    return loc.getString(R.string.tier_meta_last_used_min, BengaliDateFormat.digits(loc, String.valueOf(mins)));
                }
                long hrs = mins / 60L;
                if (hrs < 24L) {
                    return loc.getString(R.string.tier_meta_last_used_hr, BengaliDateFormat.digits(loc, String.valueOf(hrs)));
                }
                long days = hrs / 24L;
                int res = days == 1L ? R.string.tier_meta_last_used_day : R.string.tier_meta_last_used_days;
                return loc.getString(res, BengaliDateFormat.digits(loc, String.valueOf(days)));
            }
            case SIZE_DESC:
            case SIZE_ASC: {
                if (m.sizeBytes <= 0L) {
                    return loc.getString(R.string.tier_meta_size_unknown);
                }
                String size = BengaliDateFormat.digits(loc, formatBinarySizeShort(loc, m.sizeBytes));
                return m.sizeApprox ? loc.getString(R.string.tier_meta_size_approx, size) : size;
            }
            default:
                return "";
        }
    }

    private static String formatBinarySizeShort(Context loc, long sizeBytes) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return Formatter.formatShortFileSize(loc, sizeBytes);
        }
        double result = sizeBytes;
        String unit = "B";
        if (result > 900.0) {
            unit = "KB";
            result /= 1024.0;
        }
        if (result > 900.0) {
            unit = "MB";
            result /= 1024.0;
        }
        if (result > 900.0) {
            unit = "GB";
            result /= 1024.0;
        }
        if (result > 900.0) {
            unit = "TB";
            result /= 1024.0;
        }
        if (result > 900.0) {
            unit = "PB";
            result /= 1024.0;
        }
        String pattern;
        if ("B".equals(unit) || result >= 100.0) {
            pattern = "%.0f";
        } else if (result < 1.0) {
            pattern = "%.2f";
        } else if (result < 10.0) {
            pattern = "%.2f";
        } else {
            pattern = "%.0f";
        }
        return String.format(Locale.US, pattern, result) + " " + unit;
    }

    private static Context contextForLocale(@NonNull Context base, @NonNull Locale locale) {
        Configuration cfg = new Configuration(base.getResources().getConfiguration());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            cfg.setLocales(new android.os.LocaleList(locale));
        } else {
            cfg.locale = locale;
        }
        return base.createConfigurationContext(cfg);
    }

    private static String formatDurationShort(Context loc, long ms) {
        if (ms < 60_000L) {
            return loc.getString(R.string.usage_duration_lt1m);
        }
        long totalMin = ms / 60_000L;
        long hrs = totalMin / 60L;
        long mins = totalMin % 60L;
        if (hrs > 0L) {
            return loc.getString(
                    R.string.usage_duration_hm,
                    BengaliDateFormat.digits(loc, String.valueOf(hrs)),
                    BengaliDateFormat.digits(loc, String.format(Locale.US, "%02d", mins))
            );
        }
        return loc.getString(R.string.usage_duration_m, BengaliDateFormat.digits(loc, String.valueOf(mins)));
    }

    private static char sectionChar(String raw) {
        if (raw == null) return '#';
        String s = raw.trim();
        if (s.isEmpty()) return '#';
        String norm = Normalizer.normalize(s, Normalizer.Form.NFD);
        for (int i = 0; i < norm.length(); i++) {
            char ch = norm.charAt(i);
            if (Character.getType(ch) == Character.NON_SPACING_MARK) continue;
            if (ch >= 'a' && ch <= 'z') return (char) (ch - 'a' + 'A');
            if (ch >= 'A' && ch <= 'Z') return ch;
            return '#';
        }
        return '#';
    }

    private static int sectionBucket(String raw) {
        char c = sectionChar(raw);
        return (c >= 'A' && c <= 'Z') ? (c - 'A') : 26;
    }

    private void updateIndexSections(List<AppItem> shownItems) {
        if (alphabetIndex == null || !isAdded()) return;
        AppTierSortPopover.SortMode mode = effectiveSortMode(requireContext());
        if (!mode.isNameSort()) {
            alphabetIndex.setThumbMode();
            updateStripVisibility(true);
            return;
        }
        boolean desc = mode == AppTierSortPopover.SortMode.NAME_DESC;
        String[] labels = new String[27];
        int[] positions = new int[27];
        for (int i = 0; i < 27; i++) {
            positions[i] = -1;
            int bucket = desc ? (26 - i) : i;
            labels[i] = bucket < 26 ? String.valueOf((char) ('A' + bucket)) : "#";
        }
        for (int pos = 0; pos < shownItems.size(); pos++) {
            int bucket = sectionBucket(shownItems.get(pos).getName());
            int idx = desc ? (26 - bucket) : bucket;
            if (positions[idx] == -1) {
                positions[idx] = pos;
            }
        }
        alphabetIndex.setAlphabetMode(true, labels, positions);
        updateStripVisibility(true);
    }

    private boolean isSearchQueryNonEmpty() {
        return search != null && search.getText() != null && search.getText().length() > 0;
    }

    private void updateClearButtonVisibility() {
        if (clearSearchBtn == null) return;
        boolean show = isSearchQueryNonEmpty() || searchFocused;
        clearSearchBtn.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void resetListAndStripToTop() {
        if (list != null) {
            list.stopScroll();
            RecyclerView.LayoutManager lm = list.getLayoutManager();
            if (lm instanceof LinearLayoutManager) {
                ((LinearLayoutManager) lm).scrollToPositionWithOffset(0, 0);
            } else {
                list.scrollToPosition(0);
            }
        }
        if (alphabetIndex != null) {
            alphabetIndex.resetToTop();
        }
    }

    public boolean isSearchPanelOpen() {
        return searchPanel != null && searchPanel.isOpen();
    }

    public void closeSearchPanelAndClearFocus() {
        closeSearchPanel(true);
        if (search != null) {
            search.clearFocus();
            hideKeyboard(search);
        }
        searchFocused = false;
        updateClearButtonVisibility();
        updateStripVisibility(true);
        syncBackCallback();
    }

    private void openSearchPanel() {
        if (searchPanel == null || !isAdded()) return;
        if (searchScrim != null) {
            searchScrim.setVisibility(View.VISIBLE);
        }
        searchPanel.show();
        syncBackCallback();
        String q = search != null && search.getText() != null ? search.getText().toString() : "";
        refreshSearchPanelAsync(q);
    }

    private void closeSearchPanel(boolean animate) {
        searchGen++;
        if (searchScrim != null) {
            searchScrim.setVisibility(View.GONE);
        }
        if (searchPanel != null) {
            searchPanel.hide(animate);
        }
        syncBackCallback();
    }

    private void animateSearchField(boolean focused) {
        if (search == null || !isAdded()) return;
        Context ctx = requireContext();
        int targetH = ThemePaletteManager.dpToPx(ctx, focused ? 56 : 44);
        float targetSp = focused ? 18f : 13f;
        if (searchSizeAnimator != null) {
            searchSizeAnimator.cancel();
            searchSizeAnimator = null;
        }
        final ViewGroup.LayoutParams lp = search.getLayoutParams();
        if (!AnimUtils.areAnimationsEnabled(ctx)) {
            if (lp != null && lp.height != targetH) {
                lp.height = targetH;
                search.setLayoutParams(lp);
            }
            search.setTextSize(TypedValue.COMPLEX_UNIT_SP, targetSp);
            return;
        }
        final int startH = lp != null && lp.height > 0 ? lp.height : search.getHeight();
        final float startSp = search.getTextSize() / ctx.getResources().getDisplayMetrics().scaledDensity;
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(150L);
        va.setInterpolator(focused ? AnimUtils.DECELERATE : AnimUtils.ACCELERATE);
        va.addUpdateListener(anim -> {
            if (search == null) return;
            float f = (float) anim.getAnimatedValue();
            if (lp != null) {
                lp.height = Math.round(startH + (targetH - startH) * f);
                search.setLayoutParams(lp);
            }
            search.setTextSize(TypedValue.COMPLEX_UNIT_SP, startSp + (targetSp - startSp) * f);
        });
        searchSizeAnimator = va;
        va.start();
    }

    private void refreshSearchPanelAsync(@NonNull String rawQuery) {
        if (!isAdded() || searchPanel == null) return;
        final int gen = ++searchGen;
        final Context appCtx = requireContext().getApplicationContext();
        final List<AppItem> appsSnap = new ArrayList<>(lastAllApps);
        final Map<String, AppCategories.Category> catEnumSnap = new HashMap<>(lastCategoryEnumByPkg);
        final Map<String, String> catLabelSnap = new HashMap<>(lastCategoryLabelByPkg);
        final Map<String, String> tagsSnap = new HashMap<>(lastSearchTagsByPkg);
        final Map<String, AppTiersViewModel.PendingEdit> stagedSnap =
                viewModel != null ? viewModel.snapshot() : new HashMap<>();

        SEARCH_WORKER.execute(() -> {
            String[] words = AppTierAdapter.splitQueryWords(rawQuery);
            Map<String, SearchPanel.SearchEntry> entryByPkg = new HashMap<>(appsSnap.size());
            List<SearchPanel.SearchEntry> blacklist = new ArrayList<>();
            List<SearchPanel.SearchEntry> greylist = new ArrayList<>();
            List<SearchPanel.SearchEntry> whitelist = new ArrayList<>();
            Map<AppCategories.Category, Boolean> presentCats = new HashMap<>();

            for (AppItem item : appsSnap) {
                String pkg = item.getPackageName();
                AppCategories.Category catEnum = catEnumSnap.get(pkg);
                if (catEnum != null) {
                    presentCats.put(catEnum, Boolean.TRUE);
                }
                String catLabel = catLabelSnap.get(pkg);
                if (catLabel == null) catLabel = "";
                String tags = tagsSnap.get(pkg);
                if (tags == null) tags = "";
                AppTiersViewModel.PendingEdit pe = stagedSnap.get(pkg);
                AppItem.Tier effTier = (pe != null && pe.tier != null) ? pe.tier : item.getTier();
                SearchPanel.SearchEntry entry = new SearchPanel.SearchEntry(item, effTier, catLabel, tags);
                entryByPkg.put(pkg, entry);

                if (words.length > 0 && AppTierAdapter.matchesSearch(item, tags, words)) {
                    if (effTier == AppItem.Tier.BLACKLIST) {
                        blacklist.add(entry);
                    } else if (effTier == AppItem.Tier.GREYLIST) {
                        greylist.add(entry);
                    } else {
                        whitelist.add(entry);
                    }
                }
            }

            List<SearchPanel.SearchEntry> recents = new ArrayList<>();
            List<AppCategories.Category> categories = new ArrayList<>();
            if (words.length == 0) {
                List<String> recentPkgs = PrefsManager.getRecentAppTierPkgs(appCtx);
                for (String rp : recentPkgs) {
                    SearchPanel.SearchEntry e = entryByPkg.get(rp);
                    if (e != null) {
                        recents.add(e);
                        if (recents.size() >= 6) break;
                    }
                }
                for (AppCategories.Category c : AppCategories.Category.values()) {
                    if (Boolean.TRUE.equals(presentCats.get(c))) {
                        categories.add(c);
                    }
                }
            }

            mainHandler.post(() -> {
                if (!isAdded() || getView() == null || searchPanel == null || gen != searchGen) return;
                if (words.length == 0) {
                    searchPanel.showEmptyState(recents, categories);
                } else {
                    searchPanel.showResults(words, blacklist, greylist, whitelist);
                }
            });
        });
    }

    private void onSearchCategoryChosen(@NonNull String label) {
        closeSearchPanel(true);
        if (search != null) {
            suppressSearchTextReaction = true;
            search.setText(label);
            search.setSelection(label.length());
            suppressSearchTextReaction = false;
            search.clearFocus();
            hideKeyboard(search);
        }
        searchFocused = false;
        if (adapter != null) {
            adapter.filter(label, AppTiersFragment.this::resetListAndStripToTop);
        }
        updateClearButtonVisibility();
        updateStripVisibility(true);
        syncBackCallback();
    }

    private void onSearchResultChosen(@NonNull AppItem item) {
        if (!isAdded()) return;
        final String pkg = item.getPackageName();
        PrefsManager.addRecentAppTierPkg(requireContext(), pkg);
        closeSearchPanel(true);
        if (search != null) {
            suppressSearchTextReaction = true;
            search.setText("");
            suppressSearchTextReaction = false;
            search.clearFocus();
            hideKeyboard(search);
        }
        searchFocused = false;
        updateClearButtonVisibility();
        updateStripVisibility(true);
        syncBackCallback();

        if (selectedTier != null && selectedTier != item.getTier()) {
            selectedTier = null;
            applyFilterHighlights();
            drawCounts(AppTierManager.getAllApps().size());
        }
        if (adapter != null) {
            if (selectedTier == null) {
                adapter.setTierFilter(null);
            }
            adapter.filter("", null);
            final int pos = adapter.getPositionInShown(pkg);
            if (pos >= 0 && list != null) {
                list.stopScroll();
                RecyclerView.LayoutManager lm = list.getLayoutManager();
                int approxRowH = ThemePaletteManager.dpToPx(requireContext(), 116);
                int approxOffset = Math.max(0, (list.getHeight() - approxRowH) / 2);
                if (lm instanceof LinearLayoutManager) {
                    ((LinearLayoutManager) lm).scrollToPositionWithOffset(pos, approxOffset);
                } else {
                    list.scrollToPosition(pos);
                }
                list.post(() -> {
                    if (!isAdded() || list == null || adapter == null) return;
                    int curPos = adapter.getPositionInShown(pkg);
                    if (curPos < 0) return;
                    RecyclerView.ViewHolder vh = list.findViewHolderForAdapterPosition(curPos);
                    if (vh != null && list.getLayoutManager() instanceof LinearLayoutManager) {
                        int exactOffset = Math.max(0, (list.getHeight() - vh.itemView.getHeight()) / 2);
                        ((LinearLayoutManager) list.getLayoutManager()).scrollToPositionWithOffset(curPos, exactOffset);
                        list.post(() -> {
                            if (isAdded() && list != null && adapter != null) {
                                adapter.pulsePackage(list, pkg);
                            }
                        });
                    } else {
                        adapter.pulsePackage(list, pkg);
                    }
                });
            }
        }
    }

    private void clearSearch() {
        closeSearchPanel(true);
        if (search == null) return;
        search.setText("");
        search.clearFocus();
        searchFocused = false;
        hideKeyboard(search);
        updateClearButtonVisibility();
        updateStripVisibility(true);
        syncBackCallback();
    }

    private void hideKeyboard(@NonNull View view) {
        Context ctx = getContext();
        if (ctx == null) return;
        InputMethodManager imm = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
    }

    private void onImeVisibilityChanged(boolean visible) {
        if (visible == imeVisible) return;
        boolean wasVisible = imeVisible;
        imeVisible = visible;
        if (wasVisible && !visible && search != null && search.hasFocus() && !isSearchQueryNonEmpty()) {
            search.clearFocus();
        }
        updateStripVisibility(true);
    }

    private void updateStripVisibility(boolean animate) {
        if (!isAdded() || alphabetIndex == null || list == null) return;
        boolean shouldHide = searchFocused || imeVisible || isSearchQueryNonEmpty();
        if (stripStateInitialized && shouldHide == stripHidden) {
            return;
        }
        stripStateInitialized = true;
        stripHidden = shouldHide;

        int targetMarginEnd = ThemePaletteManager.dpToPx(
                requireContext(),
                shouldHide ? LIST_MARGIN_END_FULL_DP : LIST_MARGIN_END_WITH_INDEX_DP
        );
        ViewGroup.LayoutParams rawLp = list.getLayoutParams();
        if (rawLp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) rawLp;
            if (lp.getMarginEnd() != targetMarginEnd) {
                lp.setMarginEnd(targetMarginEnd);
                list.setLayoutParams(lp);
            }
        }

        boolean doAnim = animate && AnimUtils.areAnimationsEnabled(getContext());
        alphabetIndex.animate().cancel();
        if (shouldHide) {
            alphabetIndex.hideBubbleImmediate();
            alphabetIndex.setEnabled(false);
            if (doAnim && alphabetIndex.getVisibility() == View.VISIBLE && alphabetIndex.getAlpha() > 0f) {
                alphabetIndex.animate()
                        .alpha(0f)
                        .setDuration(INDEX_FADE_MS)
                        .setInterpolator(AnimUtils.ACCELERATE)
                        .withEndAction(() -> {
                            if (stripHidden && alphabetIndex != null) {
                                alphabetIndex.setVisibility(View.INVISIBLE);
                            }
                        })
                        .start();
            } else {
                alphabetIndex.setAlpha(0f);
                alphabetIndex.setVisibility(View.INVISIBLE);
            }
        } else {
            alphabetIndex.setEnabled(true);
            if (doAnim) {
                if (alphabetIndex.getVisibility() != View.VISIBLE) {
                    alphabetIndex.setAlpha(0f);
                    alphabetIndex.setVisibility(View.VISIBLE);
                }
                alphabetIndex.animate()
                        .alpha(1f)
                        .setDuration(INDEX_FADE_MS)
                        .setInterpolator(AnimUtils.DECELERATE)
                        .withEndAction(null)
                        .start();
            } else {
                alphabetIndex.setAlpha(1f);
                alphabetIndex.setVisibility(View.VISIBLE);
            }
        }
    }

    public void refreshAccess() {
        if (isAdded()) applyAccess();
    }

    private void applyAccess() {
        if (!isAdded()) return;
        boolean edit = ParentControlManager.canEdit(requireContext());
        if (adapter != null) adapter.setEditingEnabled(edit);
    }

    private void selectTier(AppItem.Tier tier) {
        selectedTier = tier;
        adapter.setTierFilter(tier);
        applyFilterHighlights(true);
        drawCounts(AppTierManager.getAllApps().size());
    }

    private void applyFilterHighlights() {
        applyFilterHighlights(false);
    }

    private void applyFilterHighlights(boolean animate) {
        if (!isAdded()) return;
        Context ctx = requireContext();
        int onAccent = Motion.resolvePillSelectedTextColor(ctx);
        if (filterPillIndicator != null) {
            Motion.configurePillIndicator(filterPillIndicator, ctx, 15, true, 16f, 4f);
        }
        applyTabStyle(all, selectedTier == null, onAccent,
                ContextCompat.getColor(ctx, R.color.text_primary));
        applyTabStyle(w, selectedTier == AppItem.Tier.WHITELIST, onAccent,
                ContextCompat.getColor(ctx, R.color.tier_whitelist));
        applyTabStyle(g, selectedTier == AppItem.Tier.GREYLIST, onAccent,
                ContextCompat.getColor(ctx, R.color.tier_greylist));
        applyTabStyle(b, selectedTier == AppItem.Tier.BLACKLIST, onAccent,
                ContextCompat.getColor(ctx, R.color.tier_blacklist));
        int idx = 0;
        if (selectedTier == AppItem.Tier.WHITELIST) idx = 1;
        else if (selectedTier == AppItem.Tier.GREYLIST) idx = 2;
        else if (selectedTier == AppItem.Tier.BLACKLIST) idx = 3;
        moveFilterIndicator(idx, animate);
    }

    private void moveFilterIndicator(int index, boolean animate) {
        if (filterPillIndicator == null || llFilterTabs == null) return;
        Runnable apply = () -> {
            if (!isAdded() || filterPillIndicator == null || llFilterTabs == null) return;
            int totalWidth = llFilterTabs.getWidth();
            if (totalWidth <= 0) return;
            int tabWidth = totalWidth / 4;
            ViewGroup.LayoutParams lp = filterPillIndicator.getLayoutParams();
            if (lp.width != totalWidth) {
                lp.width = totalWidth;
                filterPillIndicator.setLayoutParams(lp);
            }
            filterPillIndicator.setTranslationX(0f);
            float left = tabWidth * index;
            float right = (index == 3) ? totalWidth : (tabWidth * (index + 1));
            Motion.animatePillSweep(filterPillIndicator, left, right, animate);
        };
        if (llFilterTabs.getWidth() > 0) {
            apply.run();
        } else {
            llFilterTabs.post(apply);
        }
    }

    private void applyTabStyle(TextView tab, boolean selected, int onAccentColor, int unselectedColor) {
        tab.setBackground(null);
        tab.setTextColor(selected ? onAccentColor : unselectedColor);
        tab.setAlpha(selected ? 1f : 0.78f);
    }

    private void count() {
        List<AppItem> a = AppTierManager.getAllApps();
        whiteCount = 0;
        greyCount = 0;
        blackCount = 0;
        for (AppItem q : a) {
            if (q.getTier() == AppItem.Tier.WHITELIST) whiteCount++;
            else if (q.getTier() == AppItem.Tier.GREYLIST) greyCount++;
            else blackCount++;
        }
        drawCounts(a.size());
    }

    private void onTierChanged(AppItem.Tier oldTier, AppItem.Tier newTier) {
        appliedDataVersion = AppTierManager.getDataVersion();
        if (oldTier == AppItem.Tier.WHITELIST) whiteCount--;
        else if (oldTier == AppItem.Tier.GREYLIST) greyCount--;
        else blackCount--;

        if (newTier == AppItem.Tier.WHITELIST) whiteCount++;
        else if (newTier == AppItem.Tier.GREYLIST) greyCount++;
        else blackCount++;

        if (selectedTier != null && newTier != selectedTier) {
            adapter.removeItemOutsideFilter(selectedTier);
        }
        drawCounts(AppTierManager.getAllApps().size());
    }

    private void drawCounts(int total) {
        all.setText(getString(R.string.tier_count_all_format,
                BengaliDateFormat.digits(requireContext(), String.valueOf(total))));
        w.setText(getString(R.string.tier_count_open_format,
                BengaliDateFormat.digits(requireContext(), String.valueOf(whiteCount))));
        g.setText(getString(R.string.tier_count_timer_format,
                BengaliDateFormat.digits(requireContext(), String.valueOf(greyCount))));
        b.setText(getString(R.string.tier_count_block_format,
                BengaliDateFormat.digits(requireContext(), String.valueOf(blackCount))));
    }

    public boolean hasPendingChanges() {
        return viewModel != null && viewModel.hasPending();
    }

    public void confirmLeave(@Nullable Runnable onLeave) {
        if (!isAdded() || !hasPendingChanges()) {
            if (onLeave != null) onLeave.run();
            return;
        }
        Context ctx = requireContext();
        AlertDialog dialog = new MaterialAlertDialogBuilder(ctx, R.style.ThemeOverlay_PorteBo_Dialog)
                .setTitle(R.string.tier_unsaved_title)
                .setMessage(R.string.tier_unsaved_message)
                .setNegativeButton(R.string.tier_discard, (d, which) -> {
                    discardStagedChanges();
                    if (onLeave != null) onLeave.run();
                })
                .setPositiveButton(R.string.btn_save, (d, which) -> {
                    if (saveStagedChanges() && onLeave != null) {
                        onLeave.run();
                    }
                })
                .create();
        ThemePaletteManager.styleDialog(dialog, ctx);
        dialog.show();
    }

    private boolean saveStagedChanges() {
        if (!isAdded() || viewModel == null || !viewModel.hasPending()) {
            return true;
        }
        Context ctx = requireContext();
        Map<String, AppTiersViewModel.PendingEdit> snap = viewModel.snapshot();
        Map<String, AppTierManager.StagedEdit> payload = new LinkedHashMap<>(snap.size());
        for (Map.Entry<String, AppTiersViewModel.PendingEdit> e : snap.entrySet()) {
            AppTiersViewModel.PendingEdit p = e.getValue();
            payload.put(e.getKey(), new AppTierManager.StagedEdit(p.tier, p.quotaSeconds, p.muted));
        }
        if (!AppTierManager.applyStaged(ctx, payload)) {
            return false;
        }
        for (String savedPkg : payload.keySet()) {
            PrefsManager.addRecentAppTierPkg(ctx, savedPkg);
        }
        int savedCount = payload.size();
        viewModel.clear();
        if (adapter != null) {
            adapter.replaceStagedMap(new HashMap<>());
        }
        updateSaveButton(true);
        syncBackCallback();
        appliedDataVersion = AppTierManager.getDataVersion();
        AppToast.success(
                requireActivity(),
                getString(R.string.tier_saved_toast, BengaliDateFormat.digits(ctx, String.valueOf(savedCount)))
        );
        loadAppsAsync(false);
        return true;
    }

    private void discardStagedChanges() {
        if (!isAdded() || viewModel == null) return;
        viewModel.clear();
        if (adapter != null) {
            adapter.replaceStagedMap(new HashMap<>());
        }
        updateSaveButton(true);
        syncBackCallback();
    }

    private void syncBackCallback() {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).updatePendingTiersBackCallback();
        }
    }

    private void updateSaveButton(boolean animate) {
        if (saveButton == null || !isAdded()) return;
        Context ctx = requireContext();
        int count = viewModel != null ? viewModel.pendingCount() : 0;
        boolean shouldShow = count > 0;
        boolean shouldAnimate = animate && AnimUtils.areAnimationsEnabled(ctx);
        float hiddenY = ThemePaletteManager.dpToPx(ctx, 48);

        if (shouldShow) {
            saveButton.setText(getString(
                    R.string.tier_save_changes_count,
                    BengaliDateFormat.digits(ctx, String.valueOf(count))
            ));
            saveButton.setEnabled(true);
            applyBottomInsetsForSaveBar(true);
            if (!saveButtonShown) {
                saveButtonShown = true;
                saveButton.animate().cancel();
                saveButton.setVisibility(View.VISIBLE);
                if (shouldAnimate) {
                    saveButton.setTranslationY(hiddenY);
                    saveButton.setAlpha(0f);
                    saveButton.animate()
                            .translationY(0f)
                            .alpha(1f)
                            .setDuration(SAVE_SLIDE_MS)
                            .setInterpolator(AnimUtils.DECELERATE)
                            .withEndAction(null)
                            .start();
                } else {
                    saveButton.setTranslationY(0f);
                    saveButton.setAlpha(1f);
                }
            }
        } else {
            saveButton.setEnabled(false);
            applyBottomInsetsForSaveBar(false);
            if (saveButtonShown || saveButton.getVisibility() == View.VISIBLE) {
                saveButtonShown = false;
                saveButton.animate().cancel();
                if (shouldAnimate) {
                    saveButton.animate()
                            .translationY(hiddenY)
                            .alpha(0f)
                            .setDuration(SAVE_SLIDE_MS)
                            .setInterpolator(AnimUtils.ACCELERATE)
                            .withEndAction(() -> {
                                if (saveButton != null && !hasPendingChanges()) {
                                    saveButton.setVisibility(View.GONE);
                                }
                            })
                            .start();
                } else {
                    saveButton.setTranslationY(hiddenY);
                    saveButton.setAlpha(0f);
                    saveButton.setVisibility(View.GONE);
                }
            }
        }
    }

    private void applyBottomInsetsForSaveBar(boolean visible) {
        if (!isAdded()) return;
        Context ctx = requireContext();
        if (list != null) {
            int padBottom = ThemePaletteManager.dpToPx(ctx, visible ? 144 : 92);
            if (list.getPaddingBottom() != padBottom) {
                list.setPadding(list.getPaddingLeft(), list.getPaddingTop(), list.getPaddingRight(), padBottom);
            }
        }
        }
}