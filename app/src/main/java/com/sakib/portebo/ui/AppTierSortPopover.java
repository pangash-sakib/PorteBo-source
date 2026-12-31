package com.sakib.portebo.ui;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.graphics.drawable.Drawable;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;
import androidx.core.widget.ImageViewCompat;
import com.google.android.material.card.MaterialCardView;
import com.sakib.portebo.R;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.util.AnimUtils;
import java.lang.ref.WeakReference;

public final class AppTierSortPopover {

    public enum SortMode {
        NAME_ASC,
        NAME_DESC,
        USAGE_DESC,
        USAGE_ASC,
        LAST_USED_DESC,
        LAST_USED_ASC,
        SIZE_DESC,
        SIZE_ASC;

        public boolean needsUsageAccess() {
            return this == USAGE_DESC
                    || this == USAGE_ASC
                    || this == LAST_USED_DESC
                    || this == LAST_USED_ASC;
        }

        public boolean isNameSort() {
            return this == NAME_ASC || this == NAME_DESC;
        }

        @NonNull
        public static SortMode fromKey(@Nullable String key) {
            if (key != null) {
                for (SortMode m : values()) {
                    if (m.name().equals(key)) {
                        return m;
                    }
                }
            }
            return NAME_ASC;
        }
    }

    public interface OnSortSelectedListener {
        void onSortSelected(@NonNull SortMode mode);
    }

    private static final float SCALE_HIDDEN = 0.85f;
    private static final long ENTER_MS = 180L;
    private static final long EXIT_MS = 120L;

    private static ActiveState activeState;

    @Nullable
    private static MenuCloseDrawable findMenuIcon(@Nullable View anchor) {
        if (anchor instanceof ImageView) {
            Drawable d = ((ImageView) anchor).getDrawable();
            if (d instanceof MenuCloseDrawable) {
                return (MenuCloseDrawable) d;
            }
        }
        return null;
    }

    private static void morphIcon(@Nullable View anchor, float target, long durationMs, boolean opening) {
        MenuCloseDrawable icon = findMenuIcon(anchor);
        if (icon == null || anchor == null) return;
        icon.animateTo(
                target,
                durationMs,
                opening ? AnimUtils.DECELERATE : AnimUtils.ACCELERATE,
                anchor.getContext()
        );
    }

    private static void resetIconImmediate(@Nullable View anchor) {
        MenuCloseDrawable icon = findMenuIcon(anchor);
        if (icon != null) {
            icon.snapTo(0f);
        }
    }

    private static final class ActiveState {
        final WeakReference<View> anchorRef;
        final WeakReference<FrameLayout> scrimRef;
        final WeakReference<MaterialCardView> cardRef;
        OnBackPressedCallback backCallback;
        ViewTreeObserver.OnScrollChangedListener scrollListener;
        View.OnAttachStateChangeListener attachListener;
        boolean dismissing;

        ActiveState(View anchor, FrameLayout scrim, MaterialCardView card) {
            this.anchorRef = new WeakReference<>(anchor);
            this.scrimRef = new WeakReference<>(scrim);
            this.cardRef = new WeakReference<>(card);
        }
    }

    private AppTierSortPopover() {
    }

    public static void show(
            @NonNull View anchor,
            @NonNull SortMode selected,
            boolean hasUsageAccess,
            @NonNull OnSortSelectedListener onSelected,
            @NonNull Runnable onAllowUsage
    ) {
        show(anchor, selected, hasUsageAccess, onSelected, onAllowUsage, false, null);
    }

    public static void show(
            @NonNull View anchor,
            @NonNull SortMode selected,
            boolean hasUsageAccess,
            @NonNull OnSortSelectedListener onSelected,
            @NonNull Runnable onAllowUsage,
            boolean hasPendingChanges,
            @Nullable Runnable onDiscardChanges
    ) {
        if (isShowingFor(anchor)) {
            dismiss();
            return;
        }
        boolean reopenSameAnchor = activeState != null && activeState.anchorRef.get() == anchor;
        dismissImmediate(!reopenSameAnchor);

        Context context = anchor.getContext();
        Context loc = LanguageManager.wrap(context);
        Activity activity = unwrapActivity(context);
        FrameLayout host = resolveHostContentFrame(anchor, activity);
        if (host == null || !host.isAttachedToWindow() || host.getWidth() <= 0 || host.getHeight() <= 0) {
            return;
        }

        boolean isRtl = ViewCompat.getLayoutDirection(host) == ViewCompat.LAYOUT_DIRECTION_RTL;
        int accent = ThemePaletteManager.resolvePrimaryColor(context);
        int textPrimary = ThemeColors.get(context, R.color.text_primary);
        int textSecondary = ThemeColors.get(context, R.color.text_secondary);
        int textMuted = ThemeColors.get(context, R.color.text_muted);
        int dividerColor = ThemeColors.get(context, R.color.divider_subtle);

        FrameLayout scrim = new FrameLayout(context);
        scrim.setClickable(true);
        scrim.setFocusable(false);
        scrim.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        scrim.setElevation(ThemePaletteManager.dpToPx(context, 24));
        scrim.setOnClickListener(v -> dismiss());

        MaterialCardView card = new MaterialCardView(context);
        card.setCardBackgroundColor(ThemeColors.get(context, R.color.bg_card));
        card.setStrokeColor(ThemeColors.get(context, R.color.border_card));
        card.setStrokeWidth(ThemePaletteManager.dpToPx(context, 1));
        card.setRadius(ThemePaletteManager.dpToPx(context, 16));
        card.setCardElevation(ThemePaletteManager.dpToPx(context, 12));
        card.setPreventCornerOverlap(false);
        card.setClickable(true);
        card.setFocusable(true);

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        int padV = ThemePaletteManager.dpToPx(context, 12);
        content.setPadding(0, padV, 0, ThemePaletteManager.dpToPx(context, 8));

        TextView tvTitle = new TextView(context);
        tvTitle.setText(loc.getString(R.string.tier_sort_title));
        tvTitle.setTextColor(textPrimary);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        tvTitle.setTypeface(tvTitle.getTypeface(), Typeface.BOLD);
        int padH = ThemePaletteManager.dpToPx(context, 16);
        tvTitle.setPadding(padH, 0, padH, ThemePaletteManager.dpToPx(context, 6));
        content.addView(tvTitle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        // Group 1: Name
        addGroupHeader(content, context, loc, R.string.tier_sort_group_name, false, false, accent, textMuted, onAllowUsage);
        addOptionRow(content, context, loc, SortMode.NAME_ASC, R.string.tier_sort_name_asc,
                selected == SortMode.NAME_ASC, true, accent, textPrimary, onSelected);
        addOptionRow(content, context, loc, SortMode.NAME_DESC, R.string.tier_sort_name_desc,
                selected == SortMode.NAME_DESC, true, accent, textPrimary, onSelected);

        addDivider(content, context, dividerColor);

        // Group 2: Usage
        addGroupHeader(content, context, loc, R.string.tier_sort_group_usage, !hasUsageAccess, !hasUsageAccess, accent, textMuted, onAllowUsage);
        addOptionRow(content, context, loc, SortMode.USAGE_DESC, R.string.tier_sort_usage_desc,
                hasUsageAccess && selected == SortMode.USAGE_DESC, hasUsageAccess, accent, textPrimary, onSelected);
        addOptionRow(content, context, loc, SortMode.USAGE_ASC, R.string.tier_sort_usage_asc,
                hasUsageAccess && selected == SortMode.USAGE_ASC, hasUsageAccess, accent, textPrimary, onSelected);

        addDivider(content, context, dividerColor);

        // Group 3: Last used
        addGroupHeader(content, context, loc, R.string.tier_sort_group_last_used, !hasUsageAccess, false, accent, textMuted, onAllowUsage);
        addOptionRow(content, context, loc, SortMode.LAST_USED_DESC, R.string.tier_sort_last_used_desc,
                hasUsageAccess && selected == SortMode.LAST_USED_DESC, hasUsageAccess, accent, textPrimary, onSelected);
        addOptionRow(content, context, loc, SortMode.LAST_USED_ASC, R.string.tier_sort_last_used_asc,
                hasUsageAccess && selected == SortMode.LAST_USED_ASC, hasUsageAccess, accent, textPrimary, onSelected);

        addDivider(content, context, dividerColor);

        // Group 4: Size
        addGroupHeader(content, context, loc, R.string.tier_sort_group_size, false, false, accent, textMuted, onAllowUsage);
        addOptionRow(content, context, loc, SortMode.SIZE_DESC, R.string.tier_sort_size_desc,
                selected == SortMode.SIZE_DESC, true, accent, textPrimary, onSelected);
        addOptionRow(content, context, loc, SortMode.SIZE_ASC, R.string.tier_sort_size_asc,
                selected == SortMode.SIZE_ASC, true, accent, textPrimary, onSelected);

        if (hasPendingChanges && onDiscardChanges != null) {
            addDivider(content, context, dividerColor);
            LinearLayout discardRow = new LinearLayout(context);
            discardRow.setOrientation(LinearLayout.HORIZONTAL);
            discardRow.setGravity(Gravity.CENTER_VERTICAL);
            int dPadH = ThemePaletteManager.dpToPx(context, 16);
            int dPadV = ThemePaletteManager.dpToPx(context, 10);
            discardRow.setPadding(dPadH, dPadV, dPadH, dPadV);
            discardRow.setMinimumHeight(ThemePaletteManager.dpToPx(context, 42));
            TypedValue outVal = new TypedValue();
            if (context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, outVal, true)) {
                discardRow.setBackgroundResource(outVal.resourceId);
            }
            discardRow.setClickable(true);
            discardRow.setFocusable(true);
            discardRow.setOnClickListener(v -> {
                dismiss();
                onDiscardChanges.run();
            });
            TextView discardLabel = new TextView(context);
            discardLabel.setText(loc.getString(R.string.tier_discard_changes));
            discardLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            discardLabel.setTextColor(ContextCompat.getColor(context, R.color.tier_blacklist));
            discardLabel.setTypeface(discardLabel.getTypeface(), Typeface.BOLD);
            discardRow.addView(discardLabel, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            ));
            content.addView(discardRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            ));
        }

        scroll.addView(content, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        card.addView(scroll, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        int marginH = ThemePaletteManager.dpToPx(context, 12);
        int cardW = Math.min(
                ThemePaletteManager.dpToPx(context, 240),
                Math.max(ThemePaletteManager.dpToPx(context, 180), host.getWidth() - marginH * 2)
        );
        int[] hostLoc = new int[2];
        int[] anchorLoc = new int[2];
        host.getLocationInWindow(hostLoc);
        anchor.getLocationInWindow(anchorLoc);

        int safeTop = ThemePaletteManager.dpToPx(context, 8);
        int safeBottom = host.getHeight() - ThemePaletteManager.dpToPx(context, 12);
        if (activity != null) {
            View topBar = activity.findViewById(R.id.topBar);
            if (topBar != null && topBar.getVisibility() == View.VISIBLE && topBar.getHeight() > 0) {
                int[] barLoc = new int[2];
                topBar.getLocationInWindow(barLoc);
                int barBottomInHost = (barLoc[1] - hostLoc[1]) + topBar.getHeight();
                safeTop = Math.max(safeTop, barBottomInHost + ThemePaletteManager.dpToPx(context, 4));
            }
            View navContainer = activity.findViewById(R.id.floatingNavContainer);
            if (navContainer != null && navContainer.getVisibility() == View.VISIBLE && navContainer.getHeight() > 0) {
                int[] navLoc = new int[2];
                navContainer.getLocationInWindow(navLoc);
                int navTopInHost = navLoc[1] - hostLoc[1];
                safeBottom = Math.min(safeBottom, navTopInHost - ThemePaletteManager.dpToPx(context, 8));
            }
        }

        int anchorTop = anchorLoc[1] - hostLoc[1];
        int anchorBottom = anchorTop + anchor.getHeight();
        int cardTop = Math.max(safeTop, anchorBottom + ThemePaletteManager.dpToPx(context, 4));
        int maxCardH = Math.max(ThemePaletteManager.dpToPx(context, 140), safeBottom - cardTop);

        card.measure(
                View.MeasureSpec.makeMeasureSpec(cardW, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(maxCardH, View.MeasureSpec.AT_MOST)
        );
        int cardH = Math.min(card.getMeasuredHeight(), maxCardH);

        int anchorStart = anchorLoc[0] - hostLoc[0];
        int anchorEnd = anchorStart + anchor.getWidth();
        int cardLeft;
        if (isRtl) {
            cardLeft = Math.max(marginH, Math.min(host.getWidth() - marginH - cardW, anchorStart));
        } else {
            cardLeft = Math.max(marginH, Math.min(host.getWidth() - marginH - cardW, anchorEnd - cardW));
        }

        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(cardW, cardH);
        cardLp.leftMargin = cardLeft;
        cardLp.topMargin = cardTop;
        scrim.addView(card, cardLp);

        host.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        if (activity != null && ((PrefsManager.isDarkMode() && ThemePaletteManager.isEyeComfortEnabled(activity))
                || ThemePaletteManager.isPaletteActive(activity))) {
            ThemePaletteManager.applyEyeComfortOverlay(activity, false);
        }

        card.setPivotX(isRtl ? 0f : cardW);
        card.setPivotY(0f);
        if (AnimUtils.areAnimationsEnabled(context)) {
            card.setAlpha(0f);
            card.setScaleX(SCALE_HIDDEN);
            card.setScaleY(SCALE_HIDDEN);
            card.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(ENTER_MS)
                    .setInterpolator(AnimUtils.DECELERATE)
                    .withEndAction(null)
                    .start();
        } else {
            card.setAlpha(1f);
            card.setScaleX(1f);
            card.setScaleY(1f);
        }

        final int initialX = anchorLoc[0];
        final int initialY = anchorLoc[1];
        ActiveState state = new ActiveState(anchor, scrim, card);

        if (activity instanceof ComponentActivity) {
            OnBackPressedCallback callback = new OnBackPressedCallback(true) {
                @Override
                public void handleOnBackPressed() {
                    dismiss();
                }
            };
            ((ComponentActivity) activity).getOnBackPressedDispatcher().addCallback(callback);
            state.backCallback = callback;
        }

        state.scrollListener = () -> {
            if (activeState != state || state.dismissing) return;
            if (!anchor.isAttachedToWindow()) {
                dismissImmediate();
                return;
            }
            int[] curLoc = new int[2];
            anchor.getLocationInWindow(curLoc);
            if (Math.abs(curLoc[0] - initialX) > 2 || Math.abs(curLoc[1] - initialY) > 2) {
                dismiss();
            }
        };
        state.attachListener = new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(@NonNull View v) {
            }

            @Override
            public void onViewDetachedFromWindow(@NonNull View v) {
                if (activeState == state) {
                    dismissImmediate();
                }
            }
        };

        ViewTreeObserver vto = anchor.getViewTreeObserver();
        if (vto.isAlive()) {
            vto.addOnScrollChangedListener(state.scrollListener);
        }
        anchor.addOnAttachStateChangeListener(state.attachListener);
        activeState = state;
        morphIcon(anchor, 1f, ENTER_MS, true);
    }

    private static void addGroupHeader(
            LinearLayout parent,
            Context context,
            Context loc,
            @StringRes int titleRes,
            boolean showNeedsUsage,
            boolean showAllowBtn,
            int accent,
            int mutedColor,
            Runnable onAllowUsage
    ) {
        int padH = ThemePaletteManager.dpToPx(context, 16);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(padH, ThemePaletteManager.dpToPx(context, 8), padH, ThemePaletteManager.dpToPx(context, 2));

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);

        TextView tv = new TextView(context);
        tv.setText(loc.getString(titleRes));
        tv.setTextColor(mutedColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        tv.setTypeface(tv.getTypeface(), Typeface.BOLD);
        texts.addView(tv);

        if (showNeedsUsage) {
            TextView note = new TextView(context);
            note.setText(loc.getString(R.string.tier_sort_needs_usage));
            note.setTextColor(mutedColor);
            note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
            texts.addView(note);
        }

        row.addView(texts, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
        ));

        if (showAllowBtn) {
            TextView allow = new TextView(context);
            allow.setText(loc.getString(R.string.tier_sort_allow));
            allow.setTextColor(accent);
            allow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            allow.setTypeface(allow.getTypeface(), Typeface.BOLD);
            int bpH = ThemePaletteManager.dpToPx(context, 10);
            int bpV = ThemePaletteManager.dpToPx(context, 4);
            allow.setPadding(bpH, bpV, bpH, bpV);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(ThemePaletteManager.dpToPx(context, 12));
            bg.setColor(ColorUtils.setAlphaComponent(accent, 22));
            bg.setStroke(ThemePaletteManager.dpToPx(context, 1), ColorUtils.setAlphaComponent(accent, 90));
            allow.setBackground(bg);
            allow.setClickable(true);
            allow.setFocusable(true);
            AnimUtils.attachPress(allow);
            allow.setOnClickListener(v -> {
                dismiss();
                onAllowUsage.run();
            });
            row.addView(allow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            ));
        }

        parent.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
    }

    private static void addOptionRow(
            LinearLayout parent,
            Context context,
            Context loc,
            SortMode mode,
            @StringRes int labelRes,
            boolean isSelected,
            boolean enabled,
            int accent,
            int textPrimary,
            OnSortSelectedListener onSelected
    ) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int padH = ThemePaletteManager.dpToPx(context, 16);
        int padV = ThemePaletteManager.dpToPx(context, 10);
        row.setPadding(padH, padV, padH, padV);
        row.setMinimumHeight(ThemePaletteManager.dpToPx(context, 42));

        if (enabled) {
            TypedValue outValue = new TypedValue();
            if (context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)) {
                row.setBackgroundResource(outValue.resourceId);
            }
            row.setClickable(true);
            row.setFocusable(true);
            row.setAlpha(1f);
            row.setOnClickListener(v -> {
                dismiss();
                onSelected.onSortSelected(mode);
            });
        } else {
            row.setClickable(false);
            row.setFocusable(false);
            row.setEnabled(false);
            row.setAlpha(0.45f);
        }

        TextView label = new TextView(context);
        label.setText(loc.getString(labelRes));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        label.setTextColor(isSelected ? accent : textPrimary);
        if (isSelected) {
            label.setTypeface(label.getTypeface(), Typeface.BOLD);
        }
        row.addView(label, new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
        ));

        ImageView check = new ImageView(context);
        check.setImageResource(R.drawable.ic_check);
        ImageViewCompat.setImageTintList(check, ColorStateList.valueOf(accent));
        check.setVisibility(isSelected ? View.VISIBLE : View.INVISIBLE);
        int iconSize = ThemePaletteManager.dpToPx(context, 18);
        LinearLayout.LayoutParams checkLp = new LinearLayout.LayoutParams(iconSize, iconSize);
        checkLp.setMarginStart(ThemePaletteManager.dpToPx(context, 8));
        row.addView(check, checkLp);

        parent.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
    }

    private static void addDivider(LinearLayout parent, Context context, int color) {
        View div = new View(context);
        div.setBackgroundColor(color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(1, ThemePaletteManager.dpToPx(context, 1))
        );
        lp.topMargin = ThemePaletteManager.dpToPx(context, 4);
        lp.bottomMargin = ThemePaletteManager.dpToPx(context, 2);
        parent.addView(div, lp);
    }

    public static void dismiss() {
        ActiveState state = activeState;
        if (state == null || state.dismissing) {
            return;
        }
        state.dismissing = true;
        detachListeners(state);
        morphIcon(state.anchorRef.get(), 0f, EXIT_MS, false);

        MaterialCardView card = state.cardRef.get();
        FrameLayout scrim = state.scrimRef.get();
        if (card == null || scrim == null || !AnimUtils.areAnimationsEnabled(card.getContext())) {
            removeOverlay(state);
            return;
        }
        card.animate().cancel();
        card.animate()
                .alpha(0f)
                .scaleX(SCALE_HIDDEN)
                .scaleY(SCALE_HIDDEN)
                .setDuration(EXIT_MS)
                .setInterpolator(AnimUtils.ACCELERATE)
                .withEndAction(() -> removeOverlay(state))
                .start();
    }

    public static void dismissImmediate() {
        ActiveState state = activeState;
        if (state == null) {
            return;
        }
        dismissImmediate(true);
    }

    private static void dismissImmediate(boolean resetIcon) {
        ActiveState state = activeState;
        if (state == null) {
            return;
        }
        state.dismissing = true;
        detachListeners(state);
        if (resetIcon) {
            resetIconImmediate(state.anchorRef.get());
        }
        MaterialCardView card = state.cardRef.get();
        if (card != null) {
            card.animate().cancel();
        }
        removeOverlay(state);
    }

    private static void detachListeners(ActiveState state) {
        if (state.backCallback != null) {
            state.backCallback.remove();
            state.backCallback = null;
        }
        View anchor = state.anchorRef.get();
        if (anchor != null) {
            if (state.attachListener != null) {
                anchor.removeOnAttachStateChangeListener(state.attachListener);
                state.attachListener = null;
            }
            if (state.scrollListener != null) {
                ViewTreeObserver vto = anchor.getViewTreeObserver();
                if (vto.isAlive()) {
                    vto.removeOnScrollChangedListener(state.scrollListener);
                }
                state.scrollListener = null;
            }
        }
    }

    private static void removeOverlay(ActiveState state) {
        if (activeState == state) {
            activeState = null;
        }
        FrameLayout scrim = state.scrimRef.get();
        if (scrim != null) {
            ViewParent parent = scrim.getParent();
            if (parent instanceof ViewGroup) {
                ((ViewGroup) parent).removeView(scrim);
            }
        }
    }

    private static boolean isShowingFor(@NonNull View anchor) {
        if (activeState == null || activeState.dismissing) {
            return false;
        }
        View curAnchor = activeState.anchorRef.get();
        FrameLayout scrim = activeState.scrimRef.get();
        return curAnchor == anchor && scrim != null && scrim.getParent() != null;
    }

    @Nullable
    private static Activity unwrapActivity(@Nullable Context context) {
        Context cur = context;
        while (cur instanceof ContextWrapper) {
            if (cur instanceof Activity) {
                return (Activity) cur;
            }
            cur = ((ContextWrapper) cur).getBaseContext();
        }
        return null;
    }

    @Nullable
    private static FrameLayout resolveHostContentFrame(@NonNull View anchor, @Nullable Activity activity) {
        if (activity != null) {
            View content = activity.findViewById(android.R.id.content);
            if (content instanceof FrameLayout) {
                return (FrameLayout) content;
            }
        }
        View root = anchor.getRootView();
        return root instanceof FrameLayout ? (FrameLayout) root : null;
    }
}