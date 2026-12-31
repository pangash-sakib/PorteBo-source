package com.sakib.portebo.ui.adapter;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import com.google.android.material.card.MaterialCardView;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;
import com.sakib.portebo.ui.AppTierSortPopover;
import com.sakib.portebo.ui.AppTiersViewModel;
import com.sakib.portebo.util.Motion;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;
import com.sakib.portebo.R;
import com.sakib.portebo.data.AppTierManager;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.model.AppItem;
import com.sakib.portebo.security.ParentControlManager;
import com.sakib.portebo.service.AppMonitorService;
import com.sakib.portebo.ui.ThemeColors;
import com.sakib.portebo.ui.ThemePaletteManager;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.BengaliDateFormat;
import com.sakib.portebo.util.IconCache;
import java.text.Normalizer;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class AppTierAdapter extends RecyclerView.Adapter<AppTierAdapter.Holder> {
    private static final String PAYLOAD_ACCESS = "ACCESS";
    private static final String PAYLOAD_META = "META";
    private static final String PAYLOAD_STAGED = "STAGED";

    public interface OnStageActionListener {
        void onStageTier(@NonNull AppItem baseItem, @NonNull AppItem.Tier nextTier);
        void onStageQuota(@NonNull AppItem baseItem, int nextQuotaSeconds);
        void onStageMuted(@NonNull AppItem baseItem, boolean nextMuted);
    }

    public interface OnListChangedListener {
        void onListChanged(@NonNull List<AppItem> shownItems);
    }

    private final Context c;
    private final List<AppItem> all = new ArrayList<>();
    private final List<AppItem> shown = new ArrayList<>();
    private final Map<String, String> subtitleByPkg = new HashMap<>();
    private final Map<String, String> categoryByPkg = new HashMap<>();
    private final Map<String, String> searchTagsByPkg = new HashMap<>();
    private final Map<String, AppTiersViewModel.PendingEdit> stagedByPkg = new HashMap<>();
    private final Map<String, Long> stableIds = new HashMap<>();
    private long nextStableId = 1L;
    private final OnStageActionListener stageListener;
    private OnListChangedListener listChanged;
    private AppTierSortPopover.SortMode sortMode = AppTierSortPopover.SortMode.NAME_ASC;
    private String query = "";
    private AppItem.Tier tierFilter;
    private boolean editingEnabled = true;
    private boolean staggerActive = true;
    private int lastAnimatedPosition = -1;
    private static final long PULSE_DURATION_MS = 600L;
    @Nullable
    private String pulsingPkg;
    @Nullable
    private ValueAnimator pulseAnimator;
    @Nullable
    private MaterialCardView pulsingCard;

    public AppTierAdapter(Context c, List<AppItem> a, OnStageActionListener stageListener) {
        this.c = c;
        this.stageListener = stageListener;
        setHasStableIds(true);
        updateData(a);
    }

    public AppTierAdapter(Context c, List<AppItem> a) {
        this(c, a, null);
    }

    @Override
    public long getItemId(int position) {
        String pkg = shown.get(position).getPackageName();
        Long id = stableIds.get(pkg);
        if (id == null) {
            id = nextStableId++;
            stableIds.put(pkg, id);
        }
        return id;
    }

    public void setOnListChangedListener(OnListChangedListener listener) {
        this.listChanged = listener;
    }

    public List<AppItem> getShownSnapshot() {
        return new ArrayList<>(shown);
    }

    public List<AppItem> getAllSnapshot() {
        return new ArrayList<>(all);
    }

    public int getPositionInShown(@Nullable String pkg) {
        if (pkg == null) return -1;
        for (int i = 0; i < shown.size(); i++) {
            if (pkg.equals(shown.get(i).getPackageName())) {
                return i;
            }
        }
        return -1;
    }

    public void pulsePackage(@NonNull RecyclerView rv, @NonNull String pkg) {
        cancelPulse();
        int pos = getPositionInShown(pkg);
        if (pos < 0) return;
        RecyclerView.ViewHolder vh = rv.findViewHolderForAdapterPosition(pos);
        if (vh == null || !(vh.itemView instanceof MaterialCardView)) return;
        if (!AnimUtils.areAnimationsEnabled(c)) return;

        final MaterialCardView card = (MaterialCardView) vh.itemView;
        final int baseStrokeColor = ThemeColors.get(c, R.color.border_card);
        final int baseBgColor = ThemeColors.get(c, R.color.bg_card);
        final int accent = ThemePaletteManager.resolvePrimaryColor(c);
        final int peakBg = ColorUtils.blendARGB(baseBgColor, accent, 0.14f);
        final int baseStrokePx = ThemePaletteManager.dpToPx(c, 1);
        final int peakStrokePx = ThemePaletteManager.dpToPx(c, 2);

        pulsingPkg = pkg;
        pulsingCard = card;
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f, 0f);
        va.setDuration(PULSE_DURATION_MS);
        va.setInterpolator(AnimUtils.FAST_OUT_SLOW_IN);
        va.addUpdateListener(anim -> {
            float f = (float) anim.getAnimatedValue();
            card.setStrokeColor(ColorUtils.blendARGB(baseStrokeColor, accent, f));
            card.setStrokeWidth(Math.round(baseStrokePx + (peakStrokePx - baseStrokePx) * f));
            card.setCardBackgroundColor(ColorUtils.blendARGB(baseBgColor, peakBg, f));
        });
        va.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                resetCardStyle(card);
                if (pulseAnimator == animation) {
                    pulseAnimator = null;
                    pulsingCard = null;
                    pulsingPkg = null;
                }
            }

            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                resetCardStyle(card);
            }
        });
        pulseAnimator = va;
        va.start();
    }

    public void cancelPulse() {
        if (pulseAnimator != null) {
            pulseAnimator.cancel();
            pulseAnimator = null;
        }
        if (pulsingCard != null) {
            resetCardStyle(pulsingCard);
            pulsingCard = null;
        }
        pulsingPkg = null;
    }

    private void resetCardStyle(@NonNull MaterialCardView card) {
        card.setStrokeColor(ThemeColors.get(c, R.color.border_card));
        card.setStrokeWidth(ThemePaletteManager.dpToPx(c, 1));
        card.setCardBackgroundColor(ThemeColors.get(c, R.color.bg_card));
    }

    public Map<String, String> getSubtitlesSnapshot() {
        return new HashMap<>(subtitleByPkg);
    }

    public Map<String, String> getCategoriesSnapshot() {
        return new HashMap<>(categoryByPkg);
    }

    public void setSearchTags(@Nullable Map<String, String> nextSearchTags) {
        searchTagsByPkg.clear();
        if (nextSearchTags != null) {
            searchTagsByPkg.putAll(nextSearchTags);
        }
    }

    @NonNull
    public static String normalizeForSearch(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String nfd = Normalizer.normalize(raw, Normalizer.Form.NFD);
        StringBuilder sb = new StringBuilder(nfd.length());
        for (int i = 0; i < nfd.length(); i++) {
            char ch = nfd.charAt(i);
            if (ch >= '\u0300' && ch <= '\u036F') continue;
            sb.append(ch);
        }
        return Normalizer.normalize(sb.toString(), Normalizer.Form.NFC)
                .toLowerCase(Locale.ROOT)
                .trim();
    }

    @NonNull
    public static String[] splitQueryWords(@Nullable String rawQuery) {
        String norm = normalizeForSearch(rawQuery);
        if (norm.isEmpty()) {
            return new String[0];
        }
        return norm.split("\\s+");
    }

    public static boolean matchesSearch(
            @NonNull AppItem item,
            @Nullable String normalizedTags,
            @Nullable String[] queryWords
    ) {
        if (queryWords == null || queryWords.length == 0) {
            return true;
        }
        String name = normalizeForSearch(item.getName());
        String pkg = normalizeForSearch(item.getPackageName());
        String tags = normalizedTags != null ? normalizedTags : "";
        for (String word : queryWords) {
            if (word.isEmpty()) continue;
            if (!name.contains(word) && !pkg.contains(word) && !tags.contains(word)) {
                return false;
            }
        }
        return true;
    }

    public Map<String, AppTiersViewModel.PendingEdit> getStagedSnapshot() {
        Map<String, AppTiersViewModel.PendingEdit> copy = new HashMap<>(stagedByPkg.size());
        for (Map.Entry<String, AppTiersViewModel.PendingEdit> e : stagedByPkg.entrySet()) {
            if (e.getValue() != null && !e.getValue().isEmpty()) {
                copy.put(e.getKey(), e.getValue().copy());
            }
        }
        return copy;
    }

    public void setStagedEntry(@NonNull String pkg, @Nullable AppTiersViewModel.PendingEdit entry) {
        if (entry == null || entry.isEmpty()) {
            stagedByPkg.remove(pkg);
        } else {
            stagedByPkg.put(pkg, entry.copy());
        }
        for (int i = 0; i < shown.size(); i++) {
            if (pkg.equals(shown.get(i).getPackageName())) {
                notifyItemChanged(i, PAYLOAD_STAGED);
                break;
            }
        }
    }

    public void replaceStagedMap(@Nullable Map<String, AppTiersViewModel.PendingEdit> nextStaged) {
        Set<String> affected = new HashSet<>(stagedByPkg.keySet());
        stagedByPkg.clear();
        if (nextStaged != null) {
            for (Map.Entry<String, AppTiersViewModel.PendingEdit> e : nextStaged.entrySet()) {
                if (e.getValue() != null && !e.getValue().isEmpty()) {
                    stagedByPkg.put(e.getKey(), e.getValue().copy());
                    affected.add(e.getKey());
                }
            }
        }
        for (int i = 0; i < shown.size(); i++) {
            if (affected.contains(shown.get(i).getPackageName())) {
                notifyItemChanged(i, PAYLOAD_STAGED);
            }
        }
    }

    private static boolean stagedEqual(
            @Nullable AppTiersViewModel.PendingEdit a,
            @Nullable AppTiersViewModel.PendingEdit b
    ) {
        boolean aEmpty = a == null || a.isEmpty();
        boolean bEmpty = b == null || b.isEmpty();
        if (aEmpty && bEmpty) return true;
        if (aEmpty || bEmpty) return false;
        return Objects.equals(a.tier, b.tier)
                && Objects.equals(a.quotaSeconds, b.quotaSeconds)
                && Objects.equals(a.muted, b.muted);
    }

    public static DiffUtil.DiffResult calculateDiff(
            List<AppItem> oldItems,
            Map<String, String> oldSubtitles,
            Map<String, String> oldCategories,
            Map<String, AppTiersViewModel.PendingEdit> oldStaged,
            List<AppItem> newItems,
            Map<String, String> newSubtitles,
            Map<String, String> newCategories,
            Map<String, AppTiersViewModel.PendingEdit> newStaged
    ) {
        return DiffUtil.calculateDiff(
                new AppDiffCallback(oldItems, oldSubtitles, oldCategories, oldStaged,
                        newItems, newSubtitles, newCategories, newStaged),
                true
        );
    }

    public void applySortedResult(
            List<AppItem> fullList,
            List<AppItem> filteredList,
            Map<String, String> nextSubtitles,
            Map<String, String> nextCategories,
            Map<String, AppTiersViewModel.PendingEdit> nextStaged,
            AppTierSortPopover.SortMode mode,
            String q,
            AppItem.Tier filter,
            List<AppItem> diffBaseItems,
            Map<String, String> diffBaseSubtitles,
            Map<String, String> diffBaseCategories,
            Map<String, AppTiersViewModel.PendingEdit> diffBaseStaged,
            DiffUtil.DiffResult precomputedDiff,
            @Nullable Runnable commitCallback
    ) {
        if (sortMode != mode || lastAnimatedPosition >= 0) {
            staggerActive = false;
        }
        all.clear();
        all.addAll(fullList);
        sortMode = mode;
        query = q == null ? "" : q;
        tierFilter = filter;

        DiffUtil.DiffResult diff = precomputedDiff;
        if (diff == null || !sameSnapshot(shown, diffBaseItems, subtitleByPkg, diffBaseSubtitles,
                categoryByPkg, diffBaseCategories, stagedByPkg, diffBaseStaged)) {
            diff = calculateDiff(shown, subtitleByPkg, categoryByPkg, stagedByPkg,
                    filteredList, nextSubtitles, nextCategories, nextStaged);
        }
        subtitleByPkg.clear();
        if (nextSubtitles != null) {
            subtitleByPkg.putAll(nextSubtitles);
        }
        categoryByPkg.clear();
        if (nextCategories != null) {
            categoryByPkg.putAll(nextCategories);
        }
        stagedByPkg.clear();
        if (nextStaged != null) {
            for (Map.Entry<String, AppTiersViewModel.PendingEdit> e : nextStaged.entrySet()) {
                if (e.getValue() != null && !e.getValue().isEmpty()) {
                    stagedByPkg.put(e.getKey(), e.getValue().copy());
                }
            }
        }
        shown.clear();
        shown.addAll(filteredList);
        diff.dispatchUpdatesTo(this);
        notifyListChanged();
        if (commitCallback != null) {
            commitCallback.run();
        }
    }

    public void updateData(List<AppItem> a) {
        all.clear();
        all.addAll(a);
        applyFilters();
    }

    public void applyPrecomputed(List<AppItem> fullList, List<AppItem> filteredList, String q, AppItem.Tier filter) {
        all.clear();
        all.addAll(fullList);
        query = q == null ? "" : q;
        tierFilter = filter;
        DiffUtil.DiffResult diff = calculateDiff(shown, subtitleByPkg, categoryByPkg, stagedByPkg,
                filteredList, subtitleByPkg, categoryByPkg, stagedByPkg);
        shown.clear();
        shown.addAll(filteredList);
        diff.dispatchUpdatesTo(this);
        notifyListChanged();
    }

    private static boolean sameSnapshot(
            List<AppItem> curItems,
            List<AppItem> baseItems,
            Map<String, String> curSubs,
            Map<String, String> baseSubs,
            Map<String, String> curCats,
            Map<String, String> baseCats,
            Map<String, AppTiersViewModel.PendingEdit> curStaged,
            Map<String, AppTiersViewModel.PendingEdit> baseStaged
    ) {
        if (baseItems == null || curItems.size() != baseItems.size()) return false;
        for (int i = 0; i < curItems.size(); i++) {
            AppItem x = curItems.get(i);
            AppItem y = baseItems.get(i);
            if (!x.getPackageName().equals(y.getPackageName())
                    || !String.valueOf(x.getName()).equals(String.valueOf(y.getName()))
                    || x.getTier() != y.getTier()
                    || x.getQuotaSeconds() != y.getQuotaSeconds()
                    || x.isMuted() != y.isMuted()
                    || x.isProtected() != y.isProtected()) {
                return false;
            }
            String pkg = x.getPackageName();
            String s1 = curSubs != null ? curSubs.get(pkg) : null;
            String s2 = baseSubs != null ? baseSubs.get(pkg) : null;
            if (!String.valueOf(s1).equals(String.valueOf(s2))) {
                return false;
            }
            String c1 = curCats != null ? curCats.get(pkg) : null;
            String c2 = baseCats != null ? baseCats.get(pkg) : null;
            if (!String.valueOf(c1).equals(String.valueOf(c2))) {
                return false;
            }
            AppTiersViewModel.PendingEdit p1 = curStaged != null ? curStaged.get(pkg) : null;
            AppTiersViewModel.PendingEdit p2 = baseStaged != null ? baseStaged.get(pkg) : null;
            if (!stagedEqual(p1, p2)) {
                return false;
            }
        }
        return true;
    }

    private void notifyListChanged() {
        if (listChanged != null) {
            listChanged.onListChanged(shown);
        }
    }

    private String resolveSubtitle(AppItem a) {
        if (sortMode.isNameSort()) {
            return "";
        }
        String meta = subtitleByPkg.get(a.getPackageName());
        return meta != null ? meta : "";
    }

    private void bindCategoryAndSubtitle(Holder h, AppItem a) {
        String cat = categoryByPkg.get(a.getPackageName());
        if (cat != null && !cat.isEmpty()) {
            h.category.setText(cat);
            h.category.setVisibility(View.VISIBLE);
        } else {
            h.category.setText("");
            h.category.setVisibility(View.GONE);
        }
        String sub = resolveSubtitle(a);
        if (sub != null && !sub.isEmpty()) {
            h.role.setText(sub);
            h.role.setVisibility(View.VISIBLE);
        } else {
            h.role.setText("");
            h.role.setVisibility(View.GONE);
        }
    }

    private static final class AppDiffCallback extends DiffUtil.Callback {
        private final List<AppItem> oldItems;
        private final Map<String, String> oldSubs;
        private final Map<String, String> oldCats;
        private final Map<String, AppTiersViewModel.PendingEdit> oldStaged;
        private final List<AppItem> newItems;
        private final Map<String, String> newSubs;
        private final Map<String, String> newCats;
        private final Map<String, AppTiersViewModel.PendingEdit> newStaged;

        AppDiffCallback(
                List<AppItem> oldItems,
                Map<String, String> oldSubs,
                Map<String, String> oldCats,
                Map<String, AppTiersViewModel.PendingEdit> oldStaged,
                List<AppItem> newItems,
                Map<String, String> newSubs,
                Map<String, String> newCats,
                Map<String, AppTiersViewModel.PendingEdit> newStaged
        ) {
            this.oldItems = oldItems;
            this.oldSubs = oldSubs;
            this.oldCats = oldCats;
            this.oldStaged = oldStaged;
            this.newItems = newItems;
            this.newSubs = newSubs;
            this.newCats = newCats;
            this.newStaged = newStaged;
        }

        @Override
        public int getOldListSize() {
            return oldItems.size();
        }

        @Override
        public int getNewListSize() {
            return newItems.size();
        }

        @Override
        public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
            return oldItems.get(oldItemPosition).getPackageName()
                    .equals(newItems.get(newItemPosition).getPackageName());
        }

        @Override
        public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
            AppItem x = oldItems.get(oldItemPosition);
            AppItem y = newItems.get(newItemPosition);
            String pkg = x.getPackageName();
            String s1 = oldSubs != null ? oldSubs.get(pkg) : null;
            String s2 = newSubs != null ? newSubs.get(pkg) : null;
            String c1 = oldCats != null ? oldCats.get(pkg) : null;
            String c2 = newCats != null ? newCats.get(pkg) : null;
            AppTiersViewModel.PendingEdit p1 = oldStaged != null ? oldStaged.get(pkg) : null;
            AppTiersViewModel.PendingEdit p2 = newStaged != null ? newStaged.get(pkg) : null;
            return String.valueOf(x.getName()).equals(String.valueOf(y.getName()))
                    && x.getTier() == y.getTier()
                    && x.getQuotaSeconds() == y.getQuotaSeconds()
                    && x.isMuted() == y.isMuted()
                    && x.isProtected() == y.isProtected()
                    && String.valueOf(s1).equals(String.valueOf(s2))
                    && String.valueOf(c1).equals(String.valueOf(c2))
                    && stagedEqual(p1, p2);
        }

        @Override
        public Object getChangePayload(int oldItemPosition, int newItemPosition) {
            AppItem x = oldItems.get(oldItemPosition);
            AppItem y = newItems.get(newItemPosition);
            String pkg = x.getPackageName();
            boolean baseSame = String.valueOf(x.getName()).equals(String.valueOf(y.getName()))
                    && x.getTier() == y.getTier()
                    && x.getQuotaSeconds() == y.getQuotaSeconds()
                    && x.isMuted() == y.isMuted()
                    && x.isProtected() == y.isProtected();
            if (!baseSame) {
                return null;
            }
            String s1 = oldSubs != null ? oldSubs.get(pkg) : null;
            String s2 = newSubs != null ? newSubs.get(pkg) : null;
            String c1 = oldCats != null ? oldCats.get(pkg) : null;
            String c2 = newCats != null ? newCats.get(pkg) : null;
            boolean metaSame = String.valueOf(s1).equals(String.valueOf(s2))
                    && String.valueOf(c1).equals(String.valueOf(c2));
            AppTiersViewModel.PendingEdit p1 = oldStaged != null ? oldStaged.get(pkg) : null;
            AppTiersViewModel.PendingEdit p2 = newStaged != null ? newStaged.get(pkg) : null;
            boolean stagedSame = stagedEqual(p1, p2);
            if (!stagedSame && metaSame) {
                return PAYLOAD_STAGED;
            }
            if (stagedSame && !metaSame) {
                return PAYLOAD_META;
            }
            return null;
        }
    }

    public void filter(String q) {
        filter(q, null);
    }

    public void filter(String q, @Nullable Runnable commitCallback) {
        String next = q == null ? "" : q;
        boolean changed = !next.equals(query);
        if (lastAnimatedPosition >= 0) {
            staggerActive = false;
        }
        query = next;
        applyFilters(changed ? commitCallback : null);
    }

    public void setTierFilter(AppItem.Tier tier) {
        if (lastAnimatedPosition >= 0) {
            staggerActive = false;
        }
        tierFilter = tier;
        applyFilters();
    }

    public void removeItemOutsideFilter(AppItem.Tier filter) {
        if (filter == null) return;
        boolean removed = false;
        for (int i = shown.size() - 1; i >= 0; i--) {
            if (shown.get(i).getTier() != filter) {
                shown.remove(i);
                notifyItemRemoved(i);
                removed = true;
            }
        }
        if (removed) {
            notifyListChanged();
        }
    }

    public void setEditingEnabled(boolean enabled) {
        if (editingEnabled == enabled) return;
        editingEnabled = enabled;
        if (!shown.isEmpty()) {
            notifyItemRangeChanged(0, shown.size(), PAYLOAD_ACCESS);
        }
    }

    private boolean canEdit() {
        return ParentControlManager.requireEditAccess(c) && editingEnabled;
    }

    private void applyFilters() {
        applyFilters(null);
    }

    private void applyFilters(@Nullable Runnable commitCallback) {
        String[] queryWords = splitQueryWords(query);
        List<AppItem> nextShown = new ArrayList<>();
        for (AppItem a : all) {
            String tags = searchTagsByPkg.get(a.getPackageName());
            boolean matchesText = matchesSearch(a, tags, queryWords);
            boolean matchesTier = tierFilter == null || a.getTier() == tierFilter;
            if (matchesText && matchesTier) nextShown.add(a);
        }
        DiffUtil.DiffResult diff = calculateDiff(shown, subtitleByPkg, categoryByPkg, stagedByPkg,
                nextShown, subtitleByPkg, categoryByPkg, stagedByPkg);
        shown.clear();
        shown.addAll(nextShown);
        diff.dispatchUpdatesTo(this);
        notifyListChanged();
        if (commitCallback != null) {
            commitCallback.run();
        }
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup p, int t) {
        Holder h = new Holder(LayoutInflater.from(p.getContext()).inflate(R.layout.item_app_tier, p, false));
        AnimUtils.attachPress(h.muteBtn, h.dec, h.inc, h.quotaValue, h.white, h.grey, h.black);
        return h;
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int pos, @NonNull List<Object> payloads) {
        if (!payloads.isEmpty()) {
            AppItem a = shown.get(pos);
            boolean handled = false;
            if (payloads.contains(PAYLOAD_ACCESS)) {
                if (!a.isProtected()) {
                    applyEditState(h);
                }
                handled = true;
            }
            if (payloads.contains(PAYLOAD_META)) {
                bindCategoryAndSubtitle(h, a);
                handled = true;
            }
            if (payloads.contains(PAYLOAD_STAGED)) {
                bindStagedState(h, a, true);
                handled = true;
            }
            if (handled) {
                return;
            }
        }
        onBindViewHolder(h, pos);
    }

    private void applyEditState(Holder h) {
        boolean edit = editingEnabled && ParentControlManager.canEdit(c);
        float editAlpha = edit ? 1f : 0.45f;
        h.muteBtn.setEnabled(edit);
        h.muteBtn.setAlpha(editAlpha);
        h.white.setEnabled(edit);
        h.grey.setEnabled(edit);
        h.black.setEnabled(edit);
        h.quotaValue.setEnabled(edit);
        h.dec.setEnabled(edit);
        h.inc.setEnabled(edit);
        h.white.setAlpha(editAlpha);
        h.grey.setAlpha(editAlpha);
        h.black.setAlpha(editAlpha);
        h.quotaValue.setAlpha(editAlpha);
        h.dec.setAlpha(editAlpha);
        h.inc.setAlpha(editAlpha);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int pos) {
        AppItem a = shown.get(pos);
        h.bound = a;
        Motion.cancelPillSweep(h.indicator);
        if (h.itemView instanceof MaterialCardView && !a.getPackageName().equals(pulsingPkg)) {
            resetCardStyle((MaterialCardView) h.itemView);
        }
        if (staggerActive && pos > lastAnimatedPosition && pos < AnimUtils.LIST_STAGGER_LIMIT) {
            lastAnimatedPosition = pos;
            AnimUtils.staggerListItem(h.itemView, pos);
            int limit = Math.min(AnimUtils.LIST_STAGGER_LIMIT, shown.size());
            if (pos >= limit - 1) {
                staggerActive = false;
            }
        } else if (h.itemView.getAlpha() != 1f || h.itemView.getTranslationY() != 0f) {
            h.itemView.animate().cancel();
            h.itemView.setAlpha(1f);
            h.itemView.setTranslationY(0f);
        }
        h.name.setText(a.getName());
        bindCategoryAndSubtitle(h, a);
        IconCache.load(c, a.getPackageName(), h.icon);

        String accentKey = ThemePaletteManager.getPaletteId(c)
                + ":" + ThemePaletteManager.isGradientMode(c)
                + ":" + ThemePaletteManager.resolvePrimaryColor(c)
                + ":" + ThemePaletteManager.resolveSecondaryGradientColor(c)
                + ":" + ThemePaletteManager.getGradientAngle(c)
                + ":" + ThemePaletteManager.isEyeComfortEnabled(c);
        if (!accentKey.equals(h.accentKey)) {
            h.accentKey = accentKey;
            Motion.configurePillIndicator(h.indicator, c, 17);
            ThemePaletteManager.applyAccentText(h.protectedBadge);
            if (h.stagedDot != null) {
                GradientDrawable dot = new GradientDrawable();
                dot.setShape(GradientDrawable.OVAL);
                dot.setColor(ThemePaletteManager.resolvePrimaryColor(c));
                if (ThemePaletteManager.isPaletteAccentLowContrast(c)) {
                    dot.setStroke(ThemePaletteManager.dpToPx(c, 1), ThemePaletteManager.resolveAccentTextColor(c));
                }
                h.stagedDot.setBackground(dot);
            }
        }

        if (a.isProtected()) {
            if (h.stagedDot != null) h.stagedDot.setVisibility(View.GONE);
            h.protectedBadge.setVisibility(View.VISIBLE);
            h.protectedBadge.setText(c.getString(R.string.tier_protected_badge));
            h.muteBtn.setVisibility(View.GONE);
            h.pill.setVisibility(View.GONE);
            h.quota.setVisibility(View.GONE);
            return;
        }

        h.protectedBadge.setVisibility(View.GONE);
        h.muteBtn.setVisibility(View.VISIBLE);
        h.pill.setVisibility(View.VISIBLE);
        h.quotaLabel.setText(c.getString(R.string.tier_daily_quota_label));

        applyEditState(h);
        bindStagedState(h, a, false);

        h.muteBtn.setOnClickListener(v -> {
            if (!canEdit() || stageListener == null) return;
            stageListener.onStageMuted(a, !effectiveMuted(a));
        });

        h.white.setOnClickListener(v -> setTier(h, a, AppItem.Tier.WHITELIST, 0));
        h.grey.setOnClickListener(v -> setTier(h, a, AppItem.Tier.GREYLIST, 1));
        h.black.setOnClickListener(v -> setTier(h, a, AppItem.Tier.BLACKLIST, 2));

        h.quotaValue.setOnClickListener(v -> {
            if (canEdit()) editQuota(a, h);
        });
        h.dec.setOnClickListener(v -> {
            if (!canEdit() || stageListener == null) return;
            int n = Math.max(60, effectiveQuota(a) - 60);
            stageListener.onStageQuota(a, n);
        });
        h.inc.setOnClickListener(v -> {
            if (!canEdit() || stageListener == null) return;
            int n = Math.min(10800, effectiveQuota(a) + 60);
            stageListener.onStageQuota(a, n);
        });
    }

    private void positionIndicator(Holder h, AppItem a, int ix) {
        int available = h.pill.getWidth() - h.pill.getPaddingLeft() - h.pill.getPaddingRight();
        if (available > 0) {
            int w = available / 3;
            ViewGroup.LayoutParams lp = h.indicator.getLayoutParams();
            if (lp.width != available) {
                lp.width = available;
                h.indicator.setLayoutParams(lp);
            }
            h.indicator.setTranslationX(0f);
            Motion.snapPill(h.indicator, ix * w, (ix == 2) ? available : (ix + 1) * w);
        } else {
            h.pill.post(() -> {
                if (h.bound != a) return;
                int avail = h.pill.getWidth() - h.pill.getPaddingLeft() - h.pill.getPaddingRight();
                if (avail <= 0) return;
                int w = avail / 3;
                ViewGroup.LayoutParams lp = h.indicator.getLayoutParams();
                if (lp.width != avail) {
                    lp.width = avail;
                    h.indicator.setLayoutParams(lp);
                }
                h.indicator.setTranslationX(0f);
                Motion.snapPill(h.indicator, ix * w, (ix == 2) ? avail : (ix + 1) * w);
            });
        }
    }

    private void styleMutePill(Holder h, boolean muted) {
        if (muted) {
            int red = ContextCompat.getColor(c, R.color.tier_blacklist);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(ThemePaletteManager.dpToPx(c, 16));
            bg.setColor(ColorUtils.setAlphaComponent(red, 26));
            bg.setStroke(ThemePaletteManager.dpToPx(c, 1), ColorUtils.setAlphaComponent(red, 110));
            h.muteBtn.setBackground(bg);
            h.muteIcon.setImageResource(R.drawable.ic_bell_off);
            h.muteIcon.setColorFilter(red);
            h.muteLabel.setTextColor(red);
            h.muteLabel.setText(c.getString(R.string.tier_muted_label));
        } else {
            int sec = ThemeColors.get(c, R.color.text_secondary);
            h.muteBtn.setBackgroundResource(R.drawable.bg_pill_toggle);
            h.muteIcon.setImageResource(R.drawable.ic_notification_bell);
            h.muteIcon.setColorFilter(sec);
            h.muteLabel.setTextColor(sec);
            h.muteLabel.setText(c.getString(R.string.tier_mute_label));
        }
    }

    private String formatMinutes(int mins) {
        int safe = Math.max(1, mins);
        return c.getString(R.string.tier_quota_minutes_format, BengaliDateFormat.digits(c, String.valueOf(safe)));
    }

    private void editQuota(AppItem app, Holder holder) {
        if (!canEdit()) return;
        Context context = holder.itemView.getContext();
        View form = LayoutInflater.from(context).inflate(R.layout.dialog_quota_editor, null, false);
        TextView hint = form.findViewById(R.id.tvQuotaEditorHint);
        TextInputLayout field = form.findViewById(R.id.tilQuotaMinutes);
        EditText input = form.findViewById(R.id.etQuotaMinutes);

        hint.setText(context.getString(R.string.quota_editor_hint));
        field.setHint(context.getString(R.string.quota_editor_daily_quota_hint));
        field.setSuffixText(context.getString(R.string.unit_min_short));
        input.setText(String.valueOf(Math.max(1, effectiveQuota(app) / 60)));
        input.setSelection(input.getText().length());

        AlertDialog dialog = new MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_PorteBo_Dialog)
                .setTitle(context.getString(R.string.quota_editor_title))
                .setView(form)
                .setNegativeButton(context.getString(R.string.crash_simulate_dialog_cancel), null)
                .setPositiveButton(context.getString(R.string.btn_save), null)
                .create();

        dialog.setOnShowListener(x -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!canEdit()) return;
            int minutes;
            try {
                minutes = Integer.parseInt(input.getText().toString().trim());
            } catch (Exception e) {
                minutes = 0;
            }
            if (minutes < 1 || minutes > 180) {
                field.setError(context.getString(R.string.quota_editor_range_error));
                input.requestFocus();
                return;
            }
            field.setError(null);
            int seconds = minutes * 60;
            if (stageListener != null) {
                stageListener.onStageQuota(app, seconds);
            }
            dialog.dismiss();
        }));

        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int st, int before, int count) { field.setError(null); }
            @Override public void afterTextChanged(Editable e) {}
        });

        ThemePaletteManager.styleDialog(dialog, context);
        dialog.show();
    }

    private int index(AppItem.Tier t) {
        return t == AppItem.Tier.WHITELIST ? 0 : t == AppItem.Tier.GREYLIST ? 1 : 2;
    }

    private void color(Holder h, AppItem.Tier t) {
        int onAccent = Motion.resolvePillSelectedTextColor(c);
        int normal = ThemeColors.get(c, R.color.text_secondary);
        h.white.setTextColor(t == AppItem.Tier.WHITELIST ? onAccent : normal);
        h.grey.setTextColor(t == AppItem.Tier.GREYLIST ? onAccent : normal);
        h.black.setTextColor(t == AppItem.Tier.BLACKLIST ? onAccent : normal);
    }

    private AppItem.Tier effectiveTier(AppItem a) {
        AppTiersViewModel.PendingEdit p = stagedByPkg.get(a.getPackageName());
        return (p != null && p.tier != null) ? p.tier : a.getTier();
    }

    private int effectiveQuota(AppItem a) {
        AppTiersViewModel.PendingEdit p = stagedByPkg.get(a.getPackageName());
        return (p != null && p.quotaSeconds != null) ? p.quotaSeconds : a.getQuotaSeconds();
    }

    private boolean effectiveMuted(AppItem a) {
        AppTiersViewModel.PendingEdit p = stagedByPkg.get(a.getPackageName());
        return (p != null && p.muted != null) ? p.muted : a.isMuted();
    }

    private void bindStagedState(Holder h, AppItem a, boolean animateIndicator) {
        if (a.isProtected()) {
            if (h.stagedDot != null) h.stagedDot.setVisibility(View.GONE);
            return;
        }
        AppTiersViewModel.PendingEdit pending = stagedByPkg.get(a.getPackageName());
        boolean isPending = pending != null && !pending.isEmpty();
        if (h.stagedDot != null) {
            h.stagedDot.setVisibility(isPending ? View.VISIBLE : View.GONE);
        }
        AppItem.Tier effTier = effectiveTier(a);
        int effQuota = effectiveQuota(a);
        boolean effMuted = effectiveMuted(a);
        styleMutePill(h, effMuted);
        int ix = index(effTier);
        if (animateIndicator && h.pill.getWidth() > 0) {
            int available = h.pill.getWidth() - h.pill.getPaddingLeft() - h.pill.getPaddingRight();
            int w = available / 3;
            ViewGroup.LayoutParams lp = h.indicator.getLayoutParams();
            if (available > 0 && lp.width != available) {
                lp.width = available;
                h.indicator.setLayoutParams(lp);
            }
            h.indicator.setTranslationX(0f);
            Motion.animatePillSweep(h.indicator, ix * w, (ix == 2) ? available : (ix + 1) * w, true);
        } else {
            positionIndicator(h, a, ix);
        }
        color(h, effTier);
        h.quota.setVisibility(effTier == AppItem.Tier.GREYLIST ? View.VISIBLE : View.GONE);
        h.quotaValue.setText(formatMinutes(effQuota / 60));
    }

    private void setTier(Holder h, AppItem a, AppItem.Tier t, int ix) {
        if (!canEdit() || effectiveTier(a) == t || stageListener == null) return;
        stageListener.onStageTier(a, t);
    }

    @Override
    public void onViewRecycled(@NonNull Holder holder) {
        if (holder.itemView == pulsingCard) {
            cancelPulse();
        }
        Motion.cancelPressSpring(holder.itemView);
        Motion.cancelPillSweep(holder.indicator);
        holder.itemView.animate().cancel();
        holder.itemView.setAlpha(1f);
        holder.itemView.setTranslationY(0f);
        holder.itemView.setScaleX(1f);
        holder.itemView.setScaleY(1f);
        for (View v : new View[]{holder.muteBtn, holder.dec, holder.inc, holder.quotaValue, holder.white, holder.grey, holder.black}) {
            if (v != null) {
                v.animate().cancel();
                v.setScaleX(1f);
                v.setScaleY(1f);
            }
        }
        super.onViewRecycled(holder);
    }

    @Override
    public int getItemCount() {
        return shown.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        AppItem bound;
        String accentKey;
        final ImageView icon, muteIcon;
        final TextView name, category, role, protectedBadge, muteLabel, white, grey, black, quotaLabel, quotaValue;
        final FrameLayout pill;
        final View indicator, muteBtn, stagedDot;
        final LinearLayout quota;
        final MaterialButton dec, inc;

        Holder(View v) {
            super(v);
            icon = v.findViewById(R.id.ivAppIcon);
            name = v.findViewById(R.id.tvAppName);
            category = v.findViewById(R.id.tvAppCategory);
            role = v.findViewById(R.id.tvAppRole);
            protectedBadge = v.findViewById(R.id.tvProtectedBadge);
            muteBtn = v.findViewById(R.id.btnMuteApp);
            muteIcon = v.findViewById(R.id.ivMuteIcon);
            muteLabel = v.findViewById(R.id.tvMuteLabel);
            stagedDot = v.findViewById(R.id.viewStagedDot);
            pill = v.findViewById(R.id.pillToggleContainer);
            indicator = v.findViewById(R.id.pillIndicatorView);
            white = v.findViewById(R.id.btnTierWhitelist);
            grey = v.findViewById(R.id.btnTierGreylist);
            black = v.findViewById(R.id.btnTierBlacklist);
            quota = v.findViewById(R.id.layoutQuotaConfig);
            quotaLabel = v.findViewById(R.id.tvDailyQuotaLabel);
            quotaValue = v.findViewById(R.id.tvQuotaValue);
            dec = v.findViewById(R.id.btnQuotaDecrease);
            inc = v.findViewById(R.id.btnQuotaIncrease);
        }
    }
}