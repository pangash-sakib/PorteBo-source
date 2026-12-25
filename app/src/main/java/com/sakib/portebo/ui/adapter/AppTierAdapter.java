package com.sakib.portebo.ui.adapter;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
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
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;
import com.sakib.portebo.R;
import com.sakib.portebo.data.AppTierManager;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.model.AppItem;
import com.sakib.portebo.security.ParentControlManager;
import com.sakib.portebo.service.AppMonitorService;
import com.sakib.portebo.ui.ThemePaletteManager;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.BengaliDateFormat;
import com.sakib.portebo.util.IconCache;
import com.sakib.portebo.util.NotificationMuteHelper;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class AppTierAdapter extends RecyclerView.Adapter<AppTierAdapter.Holder> {
    private static final String PAYLOAD_ACCESS = "ACCESS";
    private static final String PAYLOAD_META = "META";

    public interface TierChangeListener {
        void onChanged(AppItem.Tier oldTier, AppItem.Tier newTier);
    }

    public interface OnListChangedListener {
        void onListChanged(@NonNull List<AppItem> shownItems);
    }

    private final Context c;
    private final List<AppItem> all = new ArrayList<>();
    private final List<AppItem> shown = new ArrayList<>();
    private final Map<String, String> subtitleByPkg = new HashMap<>();
    private final Map<String, String> categoryByPkg = new HashMap<>();
    private final Map<String, Long> stableIds = new HashMap<>();
    private long nextStableId = 1L;
    private final TierChangeListener changed;
    private OnListChangedListener listChanged;
    private AppTierSortPopover.SortMode sortMode = AppTierSortPopover.SortMode.NAME_ASC;
    private String query = "";
    private AppItem.Tier tierFilter;
    private boolean editingEnabled = true;
    private boolean staggerActive = true;
    private int lastAnimatedPosition = -1;

    public AppTierAdapter(Context c, List<AppItem> a, TierChangeListener changed) {
        this.c = c;
        this.changed = changed;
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

    public Map<String, String> getSubtitlesSnapshot() {
        return new HashMap<>(subtitleByPkg);
    }

    public Map<String, String> getCategoriesSnapshot() {
        return new HashMap<>(categoryByPkg);
    }

    public static DiffUtil.DiffResult calculateDiff(
            List<AppItem> oldItems,
            Map<String, String> oldSubtitles,
            Map<String, String> oldCategories,
            List<AppItem> newItems,
            Map<String, String> newSubtitles,
            Map<String, String> newCategories
    ) {
        return DiffUtil.calculateDiff(
                new AppDiffCallback(oldItems, oldSubtitles, oldCategories, newItems, newSubtitles, newCategories),
                true
        );
    }

    public void applySortedResult(
            List<AppItem> fullList,
            List<AppItem> filteredList,
            Map<String, String> nextSubtitles,
            Map<String, String> nextCategories,
            AppTierSortPopover.SortMode mode,
            String q,
            AppItem.Tier filter,
            List<AppItem> diffBaseItems,
            Map<String, String> diffBaseSubtitles,
            Map<String, String> diffBaseCategories,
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
        if (diff == null || !sameSnapshot(shown, diffBaseItems, subtitleByPkg, diffBaseSubtitles, categoryByPkg, diffBaseCategories)) {
            diff = calculateDiff(shown, subtitleByPkg, categoryByPkg, filteredList, nextSubtitles, nextCategories);
        }
        subtitleByPkg.clear();
        if (nextSubtitles != null) {
            subtitleByPkg.putAll(nextSubtitles);
        }
        categoryByPkg.clear();
        if (nextCategories != null) {
            categoryByPkg.putAll(nextCategories);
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
        DiffUtil.DiffResult diff = calculateDiff(shown, subtitleByPkg, categoryByPkg, filteredList, subtitleByPkg, categoryByPkg);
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
            Map<String, String> baseCats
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
            String s1 = curSubs != null ? curSubs.get(x.getPackageName()) : null;
            String s2 = baseSubs != null ? baseSubs.get(y.getPackageName()) : null;
            if (!String.valueOf(s1).equals(String.valueOf(s2))) {
                return false;
            }
            String c1 = curCats != null ? curCats.get(x.getPackageName()) : null;
            String c2 = baseCats != null ? baseCats.get(y.getPackageName()) : null;
            if (!String.valueOf(c1).equals(String.valueOf(c2))) {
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
        private final List<AppItem> newItems;
        private final Map<String, String> newSubs;
        private final Map<String, String> newCats;

        AppDiffCallback(
                List<AppItem> oldItems,
                Map<String, String> oldSubs,
                Map<String, String> oldCats,
                List<AppItem> newItems,
                Map<String, String> newSubs,
                Map<String, String> newCats
        ) {
            this.oldItems = oldItems;
            this.oldSubs = oldSubs;
            this.oldCats = oldCats;
            this.newItems = newItems;
            this.newSubs = newSubs;
            this.newCats = newCats;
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
            return String.valueOf(x.getName()).equals(String.valueOf(y.getName()))
                    && x.getTier() == y.getTier()
                    && x.getQuotaSeconds() == y.getQuotaSeconds()
                    && x.isMuted() == y.isMuted()
                    && x.isProtected() == y.isProtected()
                    && String.valueOf(s1).equals(String.valueOf(s2))
                    && String.valueOf(c1).equals(String.valueOf(c2));
        }

        @Override
        public Object getChangePayload(int oldItemPosition, int newItemPosition) {
            AppItem x = oldItems.get(oldItemPosition);
            AppItem y = newItems.get(newItemPosition);
            boolean coreSame = String.valueOf(x.getName()).equals(String.valueOf(y.getName()))
                    && x.getTier() == y.getTier()
                    && x.getQuotaSeconds() == y.getQuotaSeconds()
                    && x.isMuted() == y.isMuted()
                    && x.isProtected() == y.isProtected();
            if (coreSame) {
                return PAYLOAD_META;
            }
            return null;
        }
    }

    public void filter(String q) {
        if (lastAnimatedPosition >= 0) {
            staggerActive = false;
        }
        query = q == null ? "" : q;
        applyFilters();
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
        String x = query.toLowerCase(Locale.ROOT).trim();
        List<AppItem> nextShown = new ArrayList<>();
        for (AppItem a : all) {
            boolean matchesText = x.isEmpty()
                    || a.getName().toLowerCase(Locale.ROOT).contains(x)
                    || a.getPackageName().toLowerCase(Locale.ROOT).contains(x);
            boolean matchesTier = tierFilter == null || a.getTier() == tierFilter;
            if (matchesText && matchesTier) nextShown.add(a);
        }
        DiffUtil.DiffResult diff = calculateDiff(shown, subtitleByPkg, categoryByPkg, nextShown, subtitleByPkg, categoryByPkg);
        shown.clear();
        shown.addAll(nextShown);
        diff.dispatchUpdatesTo(this);
        notifyListChanged();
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
        h.indicator.animate().cancel();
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

        String accentKey = ThemePaletteManager.isGradientMode(c)
                + ":" + ThemePaletteManager.resolvePrimaryColor(c)
                + ":" + ThemePaletteManager.resolveSecondaryGradientColor(c)
                + ":" + ThemePaletteManager.getGradientAngle(c)
                + ":" + ThemePaletteManager.isEyeComfortEnabled(c);
        if (!accentKey.equals(h.accentKey)) {
            h.accentKey = accentKey;
            ThemePaletteManager.applyAccentBackground(h.indicator, 13);
            ThemePaletteManager.applyAccentText(h.protectedBadge);
        }

        if (a.isProtected()) {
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
        h.quota.setVisibility(a.getTier() == AppItem.Tier.GREYLIST ? View.VISIBLE : View.GONE);

        applyEditState(h);

        styleMutePill(h, a.isMuted());
        h.muteBtn.setOnClickListener(v -> {
            if (!canEdit()) return;
            boolean nextMuted = !a.isMuted();
            a.setMuted(nextMuted);
            AppTierManager.saveTiersDebounced(c);
            NotificationMuteHelper.setMuted(c, a.getPackageName(), nextMuted);
            styleMutePill(h, nextMuted);
        });

        h.white.setOnClickListener(v -> setTier(h, a, AppItem.Tier.WHITELIST, 0));
        h.grey.setOnClickListener(v -> setTier(h, a, AppItem.Tier.GREYLIST, 1));
        h.black.setOnClickListener(v -> setTier(h, a, AppItem.Tier.BLACKLIST, 2));

        positionIndicator(h, a, index(a.getTier()));
        color(h, a.getTier());

        h.quotaLabel.setText(c.getString(R.string.tier_daily_quota_label));
        h.quotaValue.setText(formatMinutes(a.getQuotaSeconds() / 60));
        h.quotaValue.setOnClickListener(v -> {
            if (canEdit()) editQuota(a, h);
        });
        h.dec.setOnClickListener(v -> {
            if (!canEdit()) return;
            int n = Math.max(60, a.getQuotaSeconds() - 60);
            a.setQuotaSeconds(n);
            AppTierManager.saveTiersDebounced(c);
            AppMonitorService.onQuotaChanged(c, a.getPackageName());
            h.quotaValue.setText(formatMinutes(a.getQuotaSeconds() / 60));
        });
        h.inc.setOnClickListener(v -> {
            if (!canEdit()) return;
            int n = Math.min(10800, a.getQuotaSeconds() + 60);
            a.setQuotaSeconds(n);
            AppTierManager.saveTiersDebounced(c);
            AppMonitorService.onQuotaChanged(c, a.getPackageName());
            h.quotaValue.setText(formatMinutes(a.getQuotaSeconds() / 60));
        });
    }

    private void positionIndicator(Holder h, AppItem a, int ix) {
        int available = h.pill.getWidth() - h.pill.getPaddingLeft() - h.pill.getPaddingRight();
        if (available > 0) {
            int w = available / 3;
            ViewGroup.LayoutParams lp = h.indicator.getLayoutParams();
            if (w > 0 && lp.width != w) {
                lp.width = w;
                h.indicator.setLayoutParams(lp);
            }
            h.indicator.setTranslationX(ix * w);
        } else {
            h.pill.post(() -> {
                if (h.bound != a) return;
                int w = (h.pill.getWidth() - h.pill.getPaddingLeft() - h.pill.getPaddingRight()) / 3;
                ViewGroup.LayoutParams lp = h.indicator.getLayoutParams();
                if (w > 0 && lp.width != w) {
                    lp.width = w;
                    h.indicator.setLayoutParams(lp);
                }
                h.indicator.setTranslationX(ix * w);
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
            int sec = ContextCompat.getColor(c, R.color.text_secondary);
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
        input.setText(String.valueOf(Math.max(1, app.getQuotaSeconds() / 60)));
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
            int used = app.getUsedSeconds();
            app.setQuotaSeconds(seconds);
            if (used > seconds) {
                app.setUsedSeconds(seconds);
                PrefsManager.saveGreylistUsedSeconds(app.getPackageName(), seconds);
            }
            AppTierManager.saveTiersDebounced(c);
            AppMonitorService.onQuotaChanged(c, app.getPackageName());
            if (holder.bound == app) {
                holder.quotaValue.setText(formatMinutes(app.getQuotaSeconds() / 60));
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
        int white = 0xFFFFFFFF;
        int normal = ContextCompat.getColor(c, R.color.text_secondary);
        h.white.setTextColor(t == AppItem.Tier.WHITELIST ? white : normal);
        h.grey.setTextColor(t == AppItem.Tier.GREYLIST ? white : normal);
        h.black.setTextColor(t == AppItem.Tier.BLACKLIST ? white : normal);
    }

    private void setTier(Holder h, AppItem a, AppItem.Tier t, int ix) {
        if (!canEdit() || a.getTier() == t) return;
        AppItem.Tier old = a.getTier();
        AppTierManager.setTier(c, a.getPackageName(), t);
        int w = (h.pill.getWidth() - h.pill.getPaddingLeft() - h.pill.getPaddingRight()) / 3;
        ViewGroup.LayoutParams lp = h.indicator.getLayoutParams();
        if (w > 0 && lp.width != w) {
            lp.width = w;
            h.indicator.setLayoutParams(lp);
        }
        float x = ix * w;
        AnimUtils.animateX(h.indicator, x, 220L);
        color(h, t);
        h.quota.setVisibility(t == AppItem.Tier.GREYLIST ? View.VISIBLE : View.GONE);
        h.quotaValue.setText(formatMinutes(a.getQuotaSeconds() / 60));
        if (changed != null) changed.onChanged(old, t);
    }

    @Override
    public void onViewRecycled(@NonNull Holder holder) {
        holder.itemView.animate().cancel();
        holder.indicator.animate().cancel();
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
        final View indicator, muteBtn;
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