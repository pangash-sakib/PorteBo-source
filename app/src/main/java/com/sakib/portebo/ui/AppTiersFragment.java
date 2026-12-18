package com.sakib.portebo.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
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
import com.sakib.portebo.ui.adapter.AppPickerAdapter;
import com.sakib.portebo.ui.adapter.AppTierAdapter;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.BengaliDateFormat;
import com.sakib.portebo.util.IconCache;
import com.sakib.portebo.util.SuccessSnackbar;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AppTiersFragment extends Fragment {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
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
    private EditText search;
    private AppItem.Tier selectedTier;
    private MaterialButton addAppButton;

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
        all = r.findViewById(R.id.tvCountAll);
        w = r.findViewById(R.id.tvCountWhitelist);
        g = r.findViewById(R.id.tvCountGreylist);
        b = r.findViewById(R.id.tvCountBlacklist);
        search = r.findViewById(R.id.etSearchApps);
        addAppButton = r.findViewById(R.id.btnAddNewApp);

        addAppButton.setOnClickListener(v -> {
            if (ParentControlManager.requireEditAccess(requireContext())) {
                showPicker();
            }
        });

        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setItemAnimator(null);
        adapter = new AppTierAdapter(requireContext(), new ArrayList<>(), this::onTierChanged);
        list.setAdapter(adapter);

        all.setOnClickListener(v -> selectTier(null));
        w.setOnClickListener(v -> selectTier(AppItem.Tier.WHITELIST));
        g.setOnClickListener(v -> selectTier(AppItem.Tier.GREYLIST));
        b.setOnClickListener(v -> selectTier(AppItem.Tier.BLACKLIST));
        if (infoBtn != null) {
            infoBtn.setOnClickListener(v ->
                    InfoPopover.show(infoBtn, R.string.info_tiers_title, R.string.info_tiers_body)
            );
        }
        AnimUtils.attachPress(addAppButton, all, w, g, b, infoBtn);

        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int st, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int st, int before, int count) {
                adapter.filter(s.toString());
            }

            @Override
            public void afterTextChanged(Editable e) {}
        });

        applyBrandingAndCopy();
        applyFilterHighlights();
        applyAccess();
        DebugLog.add("Perf: AppTiersFragment.onCreateView " + (SystemClock.elapsedRealtime() - t0) + "ms");
        return r;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        long t0 = SystemClock.elapsedRealtime();
        super.onViewCreated(view, savedInstanceState);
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
        ThemePaletteManager.applyAccentBackground(addAppButton, 12);
        if (progressBar != null) {
            progressBar.setIndeterminateTintList(ColorStateList.valueOf(ThemePaletteManager.resolvePrimaryColor(requireContext())));
        }
        title.setText(R.string.app_tiers_title);
        search.setHint(R.string.app_tiers_search_hint);
        addAppButton.setText(R.string.app_tiers_add_app);
    }

    @Override
    public void onStart() {
        super.onStart();
        AppTierManager.addListener(tierDataListener);
        if (!isHidden() && getView() != null && AppTierManager.isInitialized()
                && AppTierManager.getDataVersion() != appliedDataVersion) {
            loadAppsAsync();
        }
    }

    @Override
    public void onStop() {
        AppTierManager.removeListener(tierDataListener);
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        InfoPopover.dismiss();
        mainHandler.removeCallbacksAndMessages(null);
        progressBar = null;
        super.onDestroyView();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden) {
            InfoPopover.dismiss();
        } else if (isAdded() && getView() != null) {
            applyBrandingAndCopy();
            applyFilterHighlights();
            applyAccess();
            loadAppsAsync();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (isHidden()) {
            return;
        }
        if (skipNextResumeLoad) {
            skipNextResumeLoad = false;
            return;
        }
        applyBrandingAndCopy();
        loadAppsAsync();
        applyFilterHighlights();
        applyAccess();
    }

    private void loadAppsAsync() {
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
        AppTierManager.getAllAppsAsync(appCtx, apps -> {
            if (!isAdded() || getView() == null || gen != loadGen) return;
            final long versionSnapshot = AppTierManager.getDataVersion();
            WORKER.execute(() -> {
                int wc = 0, gc = 0, bc = 0;
                String q = currentQuery.toLowerCase(Locale.ROOT).trim();
                List<String> iconPkgs = new ArrayList<>(12);
                for (AppItem item : apps) {
                    if (item.getTier() == AppItem.Tier.WHITELIST) wc++;
                    else if (item.getTier() == AppItem.Tier.GREYLIST) gc++;
                    else bc++;

                    boolean matchesText = q.isEmpty()
                            || item.getName().toLowerCase(Locale.ROOT).contains(q)
                            || item.getPackageName().toLowerCase(Locale.ROOT).contains(q);
                    boolean matchesTier = tierSnapshot == null || item.getTier() == tierSnapshot;
                    if (matchesText && matchesTier && iconPkgs.size() < 12) {
                        iconPkgs.add(item.getPackageName());
                    }
                }
                IconCache.preload(appCtx, iconPkgs);
                final int fw = wc, fg = gc, fb = bc, ft = apps.size();
                mainHandler.post(() -> {
                    if (!isAdded() || getView() == null || gen != loadGen) return;
                    appliedDataVersion = versionSnapshot;
                    whiteCount = fw;
                    greyCount = fg;
                    blackCount = fb;
                    if (adapter != null) {
                        adapter.updateData(apps);
                    }
                    drawCounts(ft);
                    if (progressBar != null && (AppTierManager.isInitialized() || !apps.isEmpty())) {
                        progressBar.setVisibility(View.GONE);
                    }
                });
            });
        });
    }

    public void refreshAccess() {
        if (isAdded()) applyAccess();
    }

    private void applyAccess() {
        if (!isAdded()) return;
        boolean edit = ParentControlManager.canEdit(requireContext());
        if (addAppButton != null) {
            addAppButton.setEnabled(edit);
            addAppButton.setAlpha(edit ? 1f : 0.45f);
        }
        if (adapter != null) adapter.setEditingEnabled(edit);
    }

    private void selectTier(AppItem.Tier tier) {
        selectedTier = tier;
        adapter.setTierFilter(tier);
        applyFilterHighlights();
        drawCounts(AppTierManager.getAllApps().size());
    }

    private void applyFilterHighlights() {
        applyTabStyle(all, selectedTier == null);
        applyTabStyle(w, selectedTier == AppItem.Tier.WHITELIST);
        applyTabStyle(g, selectedTier == AppItem.Tier.GREYLIST);
        applyTabStyle(b, selectedTier == AppItem.Tier.BLACKLIST);
    }

    private void applyTabStyle(TextView tab, boolean selected) {
        if (selected) {
            tab.setBackgroundResource(R.drawable.bg_card_surface);
            tab.setAlpha(1f);
        } else {
            tab.setBackground(null);
            tab.setAlpha(0.75f);
        }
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

    private void showPicker() {
        if (!ParentControlManager.requireEditAccess(requireContext())) return;
        View v = getLayoutInflater().inflate(R.layout.dialog_app_picker, null);
        TextView pickerTitle = v.findViewById(R.id.tvPickerTitle);
        EditText pickerSearch = v.findViewById(R.id.etPickerSearch);
        RecyclerView rv = v.findViewById(R.id.rvPickerApps);
        MaterialButton doneBtn = v.findViewById(R.id.btnDonePicker);

        pickerTitle.setText(R.string.picker_title);
        pickerSearch.setHint(R.string.picker_search_hint);
        doneBtn.setText(R.string.btn_done);
        ThemePaletteManager.applyAccentBackground(doneBtn, 14);

        final boolean[] addedAny = {false};
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        AppPickerAdapter a = new AppPickerAdapter(requireContext(), (p, n) -> {
            if (!ParentControlManager.requireEditAccess(requireContext())) return;
            AppTierManager.addApp(requireContext(), p, n);
            addedAny[0] = true;
            appliedDataVersion = AppTierManager.getDataVersion();
            adapter.updateData(AppTierManager.getAllApps());
            count();
        });
        rv.setAdapter(a);

        pickerSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                a.filter(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        AlertDialog d = new AlertDialog.Builder(requireContext()).setView(v).create();
        AnimUtils.attachPress(doneBtn);
        doneBtn.setOnClickListener(x -> {
            d.dismiss();
            if (addedAny[0] && isAdded() && getView() != null) {
                SuccessSnackbar.show(getView(), getString(R.string.tiers_picker_done_snackbar));
            }
        });
        ThemePaletteManager.styleDialog(d, requireContext());
        d.show();
    }
}