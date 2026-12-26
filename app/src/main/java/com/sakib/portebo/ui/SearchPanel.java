package com.sakib.portebo.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.card.MaterialCardView;
import com.sakib.portebo.R;
import com.sakib.portebo.data.AppCategories;
import com.sakib.portebo.model.AppItem;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.BengaliDateFormat;
import com.sakib.portebo.util.IconCache;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class SearchPanel extends MaterialCardView {

    public interface Listener {
        void onAppSelected(@NonNull AppItem item);
        void onCategorySelected(@NonNull AppCategories.Category category, @NonNull String label);
    }

    public static final class SearchEntry {
        @NonNull public final AppItem item;
        @NonNull public final AppItem.Tier effectiveTier;
        @NonNull public final String categoryLabel;
        @NonNull public final String normalizedTags;

        public SearchEntry(
                @NonNull AppItem item,
                @NonNull AppItem.Tier effectiveTier,
                @NonNull String categoryLabel,
                @NonNull String normalizedTags
        ) {
            this.item = item;
            this.effectiveTier = effectiveTier;
            this.categoryLabel = categoryLabel;
            this.normalizedTags = normalizedTags;
        }
    }

    private static final class Row {
        static final int TYPE_HEADER = 0;
        static final int TYPE_ITEM = 1;

        final int type;
        final String key;
        final String headerText;
        final SearchEntry entry;

        Row(String key, String headerText) {
            this.type = TYPE_HEADER;
            this.key = key;
            this.headerText = headerText;
            this.entry = null;
        }

        Row(String key, SearchEntry entry) {
            this.type = TYPE_ITEM;
            this.key = key;
            this.headerText = null;
            this.entry = entry;
        }
    }

    private static final long PANEL_ANIM_MS = 150L;
    private static final long HIGHLIGHT_SLIDE_MS = 150L;
    private static final int MAX_PANEL_HEIGHT_DP = 360;

    private ScrollView emptyScroll;
    private LinearLayout recentSection;
    private LinearLayout recentContainer;
    private LinearLayout categoriesSection;
    private LinearLayout categoriesContainer;
    private TextView recentHeader;
    private TextView categoriesHeader;
    private FrameLayout resultsLayout;
    private View highlightView;
    private RecyclerView resultsList;
    private TextView noResultsView;

    private ResultsAdapter resultsAdapter;
    private final List<Row> currentRows = new ArrayList<>();
    private final List<View> recentRowViews = new ArrayList<>();
    private String[] activeQueryWords = new String[0];
    private int selectedAdapterPos = -1;
    private boolean open = false;
    private int maxPanelHeightPx;
    private float slideOffsetPx;
    private int accentColor;
    private Listener listener;

    private final RecyclerView.OnScrollListener highlightScrollListener = new RecyclerView.OnScrollListener() {
        @Override
        public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
            if (highlightView != null && highlightView.getVisibility() == View.VISIBLE && dy != 0) {
                highlightView.setTranslationY(highlightView.getTranslationY() - dy);
            }
        }
    };

    public SearchPanel(@NonNull Context context) {
        this(context, null);
    }

    public SearchPanel(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public SearchPanel(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        maxPanelHeightPx = ThemePaletteManager.dpToPx(context, MAX_PANEL_HEIGHT_DP);
        slideOffsetPx = ThemePaletteManager.dpToPx(context, 8);

        setRadius(ThemePaletteManager.dpToPx(context, 18));
        setCardElevation(ThemePaletteManager.dpToPx(context, 12));
        setStrokeWidth(ThemePaletteManager.dpToPx(context, 1));
        setPreventCornerOverlap(false);
        setUseCompatPadding(false);
        setClickable(true);
        setFocusable(false);

        LayoutInflater.from(context).inflate(R.layout.view_search_panel, this, true);
        emptyScroll = findViewById(R.id.searchEmptyScroll);
        recentSection = findViewById(R.id.layoutSearchRecent);
        recentHeader = findViewById(R.id.tvSearchRecentHeader);
        recentContainer = findViewById(R.id.containerSearchRecent);
        categoriesSection = findViewById(R.id.layoutSearchCategories);
        categoriesHeader = findViewById(R.id.tvSearchCategoriesHeader);
        categoriesContainer = findViewById(R.id.containerSearchCategories);
        resultsLayout = findViewById(R.id.layoutSearchResults);
        highlightView = findViewById(R.id.viewSearchHighlight);
        resultsList = findViewById(R.id.rvSearchResults);
        noResultsView = findViewById(R.id.tvSearchNoResults);

        resultsList.setLayoutManager(new LinearLayoutManager(context));
        resultsList.setItemAnimator(null);
        resultsList.addOnScrollListener(highlightScrollListener);
        resultsAdapter = new ResultsAdapter();
        resultsList.setAdapter(resultsAdapter);

        refreshTheme();
    }

    public void setListener(@Nullable Listener listener) {
        this.listener = listener;
    }

    public boolean isOpen() {
        return open;
    }

    public void refreshTheme() {
        Context ctx = getContext();
        Context loc = LanguageManager.wrap(ctx);
        accentColor = ThemePaletteManager.resolvePrimaryColor(ctx);
        setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.bg_card));
        setStrokeColor(ContextCompat.getColor(ctx, R.color.border_card));
        recentHeader.setText(loc.getString(R.string.tier_search_recent));
        categoriesHeader.setText(loc.getString(R.string.tier_search_categories));
        noResultsView.setText(loc.getString(R.string.tier_search_no_results));

        GradientDrawable hl = new GradientDrawable();
        hl.setShape(GradientDrawable.RECTANGLE);
        hl.setCornerRadius(ThemePaletteManager.dpToPx(ctx, 10));
        hl.setColor(ColorUtils.setAlphaComponent(accentColor, 28));
        highlightView.setBackground(hl);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int mode = MeasureSpec.getMode(heightMeasureSpec);
        int size = MeasureSpec.getSize(heightMeasureSpec);
        int cap = (mode == MeasureSpec.UNSPECIFIED) ? maxPanelHeightPx : Math.min(maxPanelHeightPx, size);
        int cappedSpec = MeasureSpec.makeMeasureSpec(Math.max(0, cap), MeasureSpec.AT_MOST);
        super.onMeasure(widthMeasureSpec, cappedSpec);
    }

    public void show() {
        refreshTheme();
        if (open && getVisibility() == View.VISIBLE && getAlpha() >= 0.99f) {
            return;
        }
        open = true;
        animate().cancel();
        setVisibility(View.VISIBLE);
        if (AnimUtils.areAnimationsEnabled(getContext())) {
            if (getAlpha() < 0.05f || getTranslationY() == 0f) {
                setAlpha(0f);
                setTranslationY(-slideOffsetPx);
            }
            animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(PANEL_ANIM_MS)
                    .setInterpolator(AnimUtils.DECELERATE)
                    .withEndAction(null)
                    .start();
        } else {
            setAlpha(1f);
            setTranslationY(0f);
        }
    }

    public void hide(boolean animate) {
        if (!open && getVisibility() == View.GONE) {
            return;
        }
        open = false;
        animate().cancel();
        highlightView.animate().cancel();
        if (animate && AnimUtils.areAnimationsEnabled(getContext()) && getVisibility() == View.VISIBLE) {
            animate()
                    .alpha(0f)
                    .translationY(-slideOffsetPx)
                    .setDuration(PANEL_ANIM_MS)
                    .setInterpolator(AnimUtils.ACCELERATE)
                    .withEndAction(() -> {
                        if (!open) {
                            setVisibility(View.GONE);
                        }
                    })
                    .start();
        } else {
            setAlpha(0f);
            setTranslationY(-slideOffsetPx);
            setVisibility(View.GONE);
        }
    }

    public void cancelAnimations() {
        animate().cancel();
        if (highlightView != null) {
            highlightView.animate().cancel();
        }
        if (resultsList != null) {
            resultsList.stopScroll();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelAnimations();
        super.onDetachedFromWindow();
    }

    public void showEmptyState(
            @NonNull List<SearchEntry> recentEntries,
            @NonNull List<AppCategories.Category> categories
    ) {
        Context ctx = getContext();
        Context loc = LanguageManager.wrap(ctx);
        resultsLayout.setVisibility(View.GONE);
        noResultsView.setVisibility(View.GONE);
        highlightView.setVisibility(View.INVISIBLE);
        selectedAdapterPos = -1;
        emptyScroll.setVisibility(View.VISIBLE);

        // Recent (reuse up to 6 inflated row views)
        int recentCount = Math.min(6, recentEntries.size());
        if (recentCount == 0) {
            recentSection.setVisibility(View.GONE);
        } else {
            recentSection.setVisibility(View.VISIBLE);
            LayoutInflater inflater = LayoutInflater.from(ctx);
            while (recentRowViews.size() < recentCount) {
                View row = inflater.inflate(R.layout.item_search_result, recentContainer, false);
                recentContainer.addView(row);
                recentRowViews.add(row);
            }
            for (int i = 0; i < recentRowViews.size(); i++) {
                View row = recentRowViews.get(i);
                if (i >= recentCount) {
                    row.setVisibility(View.GONE);
                    row.setOnClickListener(null);
                    continue;
                }
                row.setVisibility(View.VISIBLE);
                SearchEntry entry = recentEntries.get(i);
                bindResultViews(ctx, loc, row, entry, null, accentColor);
                row.setOnClickListener(v -> {
                    if (listener != null) {
                        listener.onAppSelected(entry.item);
                    }
                });
            }
        }

        // Categories chips
        if (categories.isEmpty()) {
            categoriesSection.setVisibility(View.GONE);
        } else {
            categoriesSection.setVisibility(View.VISIBLE);
            categoriesContainer.removeAllViews();
            int chipBg = ContextCompat.getColor(ctx, R.color.bg_card_elevated);
            int chipStroke = ContextCompat.getColor(ctx, R.color.border_card);
            int textPrimary = ContextCompat.getColor(ctx, R.color.text_primary);
            int padH = ThemePaletteManager.dpToPx(ctx, 12);
            int padV = ThemePaletteManager.dpToPx(ctx, 7);
            int gap = ThemePaletteManager.dpToPx(ctx, 8);
            int strokePx = ThemePaletteManager.dpToPx(ctx, 1);
            int radiusPx = ThemePaletteManager.dpToPx(ctx, 16);

            for (int i = 0; i < categories.size(); i++) {
                final AppCategories.Category cat = categories.get(i);
                final String label = cat.label(loc);
                TextView chip = new TextView(ctx);
                chip.setText(label);
                chip.setTextSize(12f);
                chip.setTextColor(textPrimary);
                chip.setSingleLine(true);
                chip.setPadding(padH, padV, padH, padV);
                chip.setClickable(true);
                chip.setFocusable(false);
                GradientDrawable bg = new GradientDrawable();
                bg.setShape(GradientDrawable.RECTANGLE);
                bg.setCornerRadius(radiusPx);
                bg.setColor(chipBg);
                bg.setStroke(strokePx, chipStroke);
                chip.setBackground(bg);
                chip.setOnClickListener(v -> {
                    if (listener != null) {
                        listener.onCategorySelected(cat, label);
                    }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );
                if (i < categories.size() - 1) {
                    lp.setMarginEnd(gap);
                }
                categoriesContainer.addView(chip, lp);
            }
        }
    }

    public void showResults(
            @NonNull String[] queryWords,
            @NonNull List<SearchEntry> blacklist,
            @NonNull List<SearchEntry> greylist,
            @NonNull List<SearchEntry> whitelist
    ) {
        Context ctx = getContext();
        Context loc = LanguageManager.wrap(ctx);
        emptyScroll.setVisibility(View.GONE);
        activeQueryWords = queryWords;

        List<Row> nextRows = new ArrayList<>();
        appendGroup(nextRows, loc, "B", R.string.tier_blacklist, blacklist);
        appendGroup(nextRows, loc, "G", R.string.tier_greylist, greylist);
        appendGroup(nextRows, loc, "W", R.string.tier_whitelist, whitelist);

        if (nextRows.isEmpty()) {
            resultsLayout.setVisibility(View.GONE);
            noResultsView.setVisibility(View.VISIBLE);
            highlightView.setVisibility(View.INVISIBLE);
            selectedAdapterPos = -1;
            resultsAdapter.submit(nextRows);
            return;
        }

        noResultsView.setVisibility(View.GONE);
        resultsLayout.setVisibility(View.VISIBLE);
        resultsAdapter.submit(nextRows);

        int firstItemPos = -1;
        for (int i = 0; i < currentRows.size(); i++) {
            if (currentRows.get(i).type == Row.TYPE_ITEM) {
                firstItemPos = i;
                break;
            }
        }
        selectedAdapterPos = firstItemPos;
        resultsList.scrollToPosition(0);
        if (firstItemPos >= 0) {
            final int targetPos = firstItemPos;
            resultsList.post(() -> moveHighlightToPosition(targetPos, true));
        } else {
            highlightView.setVisibility(View.INVISIBLE);
        }
    }

    private void appendGroup(
            List<Row> out,
            Context loc,
            String keyPrefix,
            int titleRes,
            List<SearchEntry> items
    ) {
        if (items.isEmpty()) return;
        String count = BengaliDateFormat.digits(loc, String.valueOf(items.size()));
        String header = loc.getString(titleRes) + " · " + count;
        out.add(new Row("H:" + keyPrefix, header));
        for (SearchEntry e : items) {
            out.add(new Row("I:" + e.item.getPackageName(), e));
        }
    }

    public boolean chooseSelectedResult() {
        if (!open || emptyScroll.getVisibility() == View.VISIBLE) {
            return false;
        }
        if (selectedAdapterPos < 0 || selectedAdapterPos >= currentRows.size()) {
            return false;
        }
        Row row = currentRows.get(selectedAdapterPos);
        if (row.type != Row.TYPE_ITEM || row.entry == null) {
            return false;
        }
        if (listener != null) {
            listener.onAppSelected(row.entry.item);
        }
        return true;
    }

    private void moveHighlightToPosition(int adapterPos, boolean animate) {
        if (highlightView == null || resultsList == null || adapterPos < 0) {
            return;
        }
        RecyclerView.ViewHolder vh = resultsList.findViewHolderForAdapterPosition(adapterPos);
        if (vh == null || vh.itemView.getHeight() <= 0) {
            highlightView.setVisibility(View.INVISIBLE);
            return;
        }
        View target = vh.itemView;
        int targetHeight = target.getHeight();
        float targetY = target.getTop();
        ViewGroup.LayoutParams lp = highlightView.getLayoutParams();
        if (lp.height != targetHeight) {
            lp.height = targetHeight;
            highlightView.setLayoutParams(lp);
        }
        boolean doAnim = animate
                && highlightView.getVisibility() == View.VISIBLE
                && AnimUtils.areAnimationsEnabled(getContext());
        highlightView.animate().cancel();
        if (doAnim) {
            highlightView.animate()
                    .translationY(targetY)
                    .setDuration(HIGHLIGHT_SLIDE_MS)
                    .setInterpolator(AnimUtils.DECELERATE)
                    .start();
        } else {
            highlightView.setTranslationY(targetY);
            highlightView.setVisibility(View.VISIBLE);
        }
    }

    private void bindResultViews(
            Context ctx,
            Context loc,
            View root,
            SearchEntry entry,
            @Nullable String[] queryWords,
            int accent
    ) {
        ImageView icon = root.findViewById(R.id.ivSearchAppIcon);
        TextView name = root.findViewById(R.id.tvSearchAppName);
        TextView cat = root.findViewById(R.id.tvSearchAppCategory);
        TextView tier = root.findViewById(R.id.tvSearchAppTier);

        IconCache.load(ctx, entry.item.getPackageName(), icon);
        name.setText(highlightMatches(entry.item.getName(), queryWords, accent));
        cat.setText(highlightMatches(entry.categoryLabel, queryWords, accent));

        GradientDrawable catBg = new GradientDrawable();
        catBg.setShape(GradientDrawable.RECTANGLE);
        catBg.setCornerRadius(ThemePaletteManager.dpToPx(ctx, 6));
        catBg.setColor(ContextCompat.getColor(ctx, R.color.bg_card_subtle));
        cat.setBackground(catBg);

        int tierColor;
        String tierLabel;
        if (entry.item.isProtected()) {
            tierColor = accent;
            tierLabel = loc.getString(R.string.tier_protected_badge);
        } else if (entry.effectiveTier == AppItem.Tier.BLACKLIST) {
            tierColor = ContextCompat.getColor(ctx, R.color.tier_blacklist);
            tierLabel = loc.getString(R.string.tier_blacklist);
        } else if (entry.effectiveTier == AppItem.Tier.GREYLIST) {
            tierColor = ContextCompat.getColor(ctx, R.color.tier_greylist);
            tierLabel = loc.getString(R.string.tier_greylist);
        } else {
            tierColor = ContextCompat.getColor(ctx, R.color.tier_whitelist);
            tierLabel = loc.getString(R.string.tier_whitelist);
        }
        tier.setText(tierLabel);
        tier.setTextColor(tierColor);
        GradientDrawable tierBg = new GradientDrawable();
        tierBg.setShape(GradientDrawable.RECTANGLE);
        tierBg.setCornerRadius(ThemePaletteManager.dpToPx(ctx, 8));
        tierBg.setColor(ColorUtils.setAlphaComponent(tierColor, 26));
        tier.setBackground(tierBg);
    }

    private static CharSequence highlightMatches(
            @Nullable String raw,
            @Nullable String[] queryWords,
            int accentColor
    ) {
        if (raw == null || raw.isEmpty()) return "";
        if (queryWords == null || queryWords.length == 0) return raw;
        int len = raw.length();
        StringBuilder normBuilder = new StringBuilder(len);
        List<Integer> normToOrigStart = new ArrayList<>(len);
        List<Integer> normToOrigEnd = new ArrayList<>(len);
        for (int i = 0; i < len; ) {
            int cp = raw.codePointAt(i);
            int charCount = Character.charCount(cp);
            String slice = raw.substring(i, i + charCount);
            String nfd = Normalizer.normalize(slice, Normalizer.Form.NFD);
            StringBuilder stripped = new StringBuilder(nfd.length());
            for (int j = 0; j < nfd.length(); j++) {
                char ch = nfd.charAt(j);
                if (ch >= '\u0300' && ch <= '\u036F') continue;
                stripped.append(ch);
            }
            String lower = Normalizer.normalize(stripped.toString(), Normalizer.Form.NFC)
                    .toLowerCase(Locale.ROOT);
            for (int j = 0; j < lower.length(); j++) {
                normBuilder.append(lower.charAt(j));
                normToOrigStart.add(i);
                normToOrigEnd.add(i + charCount);
            }
            i += charCount;
        }
        String norm = normBuilder.toString();
        boolean[] mark = new boolean[len];
        boolean any = false;
        for (String w : queryWords) {
            if (w == null || w.isEmpty()) continue;
            int from = 0;
            while (from <= norm.length() - w.length()) {
                int idx = norm.indexOf(w, from);
                if (idx < 0) break;
                int origStart = normToOrigStart.get(idx);
                int origEnd = normToOrigEnd.get(idx + w.length() - 1);
                for (int k = origStart; k < origEnd && k < len; k++) {
                    mark[k] = true;
                    any = true;
                }
                from = idx + Math.max(1, w.length());
            }
        }
        if (!any) return raw;
        SpannableString ss = new SpannableString(raw);
        int i = 0;
        while (i < len) {
            if (!mark[i]) {
                i++;
                continue;
            }
            int start = i;
            while (i < len && mark[i]) i++;
            ss.setSpan(new ForegroundColorSpan(accentColor), start, i, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            ss.setSpan(new StyleSpan(Typeface.BOLD), start, i, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return ss;
    }

    private final class ResultsAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private final Map<String, Long> ids = new HashMap<>();
        private long nextId = 1L;

        ResultsAdapter() {
            setHasStableIds(true);
        }

        void submit(@NonNull List<Row> nextRows) {
            final List<Row> oldRows = new ArrayList<>(currentRows);
            DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override
                public int getOldListSize() {
                    return oldRows.size();
                }

                @Override
                public int getNewListSize() {
                    return nextRows.size();
                }

                @Override
                public boolean areItemsTheSame(int oldPos, int newPos) {
                    Row o = oldRows.get(oldPos);
                    Row n = nextRows.get(newPos);
                    return o.type == n.type && o.key.equals(n.key);
                }

                @Override
                public boolean areContentsTheSame(int oldPos, int newPos) {
                    Row o = oldRows.get(oldPos);
                    Row n = nextRows.get(newPos);
                    if (o.type == Row.TYPE_HEADER) {
                        return String.valueOf(o.headerText).equals(String.valueOf(n.headerText));
                    }
                    // Always refresh item rows so highlighted characters stay accurate for every keystroke.
                    return false;
                }
            });
            currentRows.clear();
            currentRows.addAll(nextRows);
            diff.dispatchUpdatesTo(this);
        }

        @Override
        public long getItemId(int position) {
            String key = currentRows.get(position).key;
            Long id = ids.get(key);
            if (id == null) {
                id = nextId++;
                ids.put(key, id);
            }
            return id;
        }

        @Override
        public int getItemViewType(int position) {
            return currentRows.get(position).type;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inflater = LayoutInflater.from(parent.getContext());
            if (viewType == Row.TYPE_HEADER) {
                View v = inflater.inflate(R.layout.item_search_header, parent, false);
                return new HeaderHolder(v);
            }
            View v = inflater.inflate(R.layout.item_search_result, parent, false);
            return new ItemHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            Row row = currentRows.get(position);
            if (holder instanceof HeaderHolder) {
                ((HeaderHolder) holder).title.setText(row.headerText);
                return;
            }
            if (row.entry == null) return;
            Context ctx = getContext();
            Context loc = LanguageManager.wrap(ctx);
            bindResultViews(ctx, loc, holder.itemView, row.entry, activeQueryWords, accentColor);
            holder.itemView.setOnClickListener(v -> {
                int pos = holder.getAdapterPosition();
                if (pos != RecyclerView.NO_POSITION) {
                    selectedAdapterPos = pos;
                    moveHighlightToPosition(pos, true);
                }
                if (listener != null) {
                    listener.onAppSelected(row.entry.item);
                }
            });
        }

        @Override
        public int getItemCount() {
            return currentRows.size();
        }
    }

    private static final class HeaderHolder extends RecyclerView.ViewHolder {
        final TextView title;

        HeaderHolder(@NonNull View itemView) {
            super(itemView);
            title = (TextView) itemView;
        }
    }

    private static final class ItemHolder extends RecyclerView.ViewHolder {
        ItemHolder(@NonNull View itemView) {
            super(itemView);
        }
    }
}