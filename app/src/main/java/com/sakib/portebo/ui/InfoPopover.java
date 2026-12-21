package com.sakib.portebo.ui;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import com.google.android.material.card.MaterialCardView;
import com.sakib.portebo.R;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.util.AnimUtils;
import java.lang.ref.WeakReference;

public final class InfoPopover {

    private static final long ENTER_DURATION_MS = 180L;
    private static final float ENTER_START_SCALE = 0.9f;

    @Nullable
    private static ActiveState activeState;

    private static final class ActiveState {
        final WeakReference<View> anchorRef;
        final WeakReference<FrameLayout> scrimRef;
        final WeakReference<MaterialCardView> cardRef;
        @Nullable
        ViewTreeObserver.OnScrollChangedListener scrollListener;
        @Nullable
        View.OnAttachStateChangeListener attachListener;

        ActiveState(@NonNull View anchor, @NonNull FrameLayout scrim, @NonNull MaterialCardView card) {
            this.anchorRef = new WeakReference<>(anchor);
            this.scrimRef = new WeakReference<>(scrim);
            this.cardRef = new WeakReference<>(card);
        }
    }

    private InfoPopover() { }

    public static void show(@NonNull View anchor, @StringRes int titleRes, @StringRes int bodyRes) {
        show(anchor, titleRes, bodyRes, null);
    }

    public static void show(
            @NonNull View anchor,
            @StringRes int titleRes,
            @StringRes int bodyRes,
            @Nullable View extraContent
    ) {
        if (!anchor.isAttachedToWindow()) {
            return;
        }
        if (isShowingFor(anchor)) {
            dismiss();
            return;
        }
        dismiss();

        Context context = anchor.getContext();
        Activity activity = unwrapActivity(context);
        FrameLayout host = resolveHostContentFrame(anchor, activity);
        if (host == null || !host.isAttachedToWindow() || host.getWidth() <= 0 || host.getHeight() <= 0) {
            return;
        }

        FrameLayout scrim = new FrameLayout(context);
        scrim.setClickable(true);
        scrim.setFocusable(false);
        scrim.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        scrim.setElevation(ThemePaletteManager.dpToPx(context, 20));
        scrim.setOnClickListener(v -> dismiss());

        MaterialCardView card = new MaterialCardView(context);
        card.setCardBackgroundColor(ContextCompat.getColor(context, R.color.bg_card));
        card.setStrokeColor(ContextCompat.getColor(context, R.color.border_card));
        card.setStrokeWidth(ThemePaletteManager.dpToPx(context, 1));
        card.setRadius(ThemePaletteManager.dpToPx(context, 16));
        card.setCardElevation(ThemePaletteManager.dpToPx(context, 6));
        card.setPreventCornerOverlap(false);
        card.setClickable(true);
        card.setFocusable(true);

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        int padH = ThemePaletteManager.dpToPx(context, 14);
        int padV = ThemePaletteManager.dpToPx(context, 12);
        content.setPadding(padH, padV, padH, padV);

        TextView tvTitle = new TextView(context);
        tvTitle.setText(titleRes);
        tvTitle.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        tvTitle.setTypeface(tvTitle.getTypeface(), Typeface.BOLD);
        content.addView(tvTitle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        TextView tvBody = new TextView(context);
        tvBody.setText(bodyRes);
        tvBody.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        tvBody.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tvBody.setLineSpacing(0f, 1.22f);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        bodyLp.topMargin = ThemePaletteManager.dpToPx(context, 4);
        content.addView(tvBody, bodyLp);

        if (extraContent != null) {
            LinearLayout.LayoutParams extraLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            extraLp.topMargin = ThemePaletteManager.dpToPx(context, 10);
            content.addView(extraContent, extraLp);
        }

        card.addView(content, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        int marginH = ThemePaletteManager.dpToPx(context, 16);
        int maxW = Math.min(
                ThemePaletteManager.dpToPx(context, 292),
                Math.max(ThemePaletteManager.dpToPx(context, 180), host.getWidth() - marginH * 2)
        );
        card.measure(
                View.MeasureSpec.makeMeasureSpec(maxW, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        );
        int cardW = card.getMeasuredWidth();
        int cardH = card.getMeasuredHeight();

        int[] hostLoc = new int[2];
        int[] anchorLoc = new int[2];
        host.getLocationInWindow(hostLoc);
        anchor.getLocationInWindow(anchorLoc);

        int anchorLeft = anchorLoc[0] - hostLoc[0];
        int anchorTop = anchorLoc[1] - hostLoc[1];
        int anchorBottom = anchorTop + anchor.getHeight();
        float anchorCenterX = anchorLeft + anchor.getWidth() * 0.5f;
        float anchorCenterY = anchorTop + anchor.getHeight() * 0.5f;

        int safeTop = ThemePaletteManager.dpToPx(context, 8);
        int safeBottom = host.getHeight() - ThemePaletteManager.dpToPx(context, 16);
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

        int overlapGap = ThemePaletteManager.dpToPx(context, 4);
        int spaceBelow = safeBottom - anchorBottom;
        int spaceAbove = anchorTop - safeTop;
        boolean placeBelow = spaceBelow >= cardH - overlapGap || spaceBelow >= spaceAbove;

        int minLeft = marginH;
        int maxLeft = Math.max(minLeft, host.getWidth() - marginH - cardW);
        int cardLeft = Math.round(Math.max(minLeft, Math.min(maxLeft, anchorCenterX - cardW * 0.5f)));

        int desiredTop = placeBelow
                ? (anchorBottom - overlapGap)
                : (anchorTop + overlapGap - cardH);
        int maxTop = Math.max(safeTop, safeBottom - cardH);
        int cardTop = Math.max(safeTop, Math.min(maxTop, desiredTop));

        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        cardLp.leftMargin = cardLeft;
        cardLp.topMargin = cardTop;
        scrim.addView(card, cardLp);

        host.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        if (activity != null && PrefsManager.isDarkMode() && ThemePaletteManager.isEyeComfortEnabled(activity)) {
            ThemePaletteManager.applyEyeComfortOverlay(activity, false);
        }

        float pivotX = Math.max(0f, Math.min(cardW, anchorCenterX - cardLeft));
        float pivotY = Math.max(0f, Math.min(cardH, anchorCenterY - cardTop));
        card.setPivotX(pivotX);
        card.setPivotY(pivotY);
        if (AnimUtils.areAnimationsEnabled(context)) {
            card.setAlpha(0f);
            card.setScaleX(ENTER_START_SCALE);
            card.setScaleY(ENTER_START_SCALE);
            card.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(ENTER_DURATION_MS)
                    .setInterpolator(AnimUtils.DECELERATE)
                    .start();
        } else {
            card.setAlpha(1f);
            card.setScaleX(1f);
            card.setScaleY(1f);
        }

        final int initialX = anchorLoc[0];
        final int initialY = anchorLoc[1];
        ActiveState state = new ActiveState(anchor, scrim, card);
        state.scrollListener = () -> {
            if (activeState != state) {
                return;
            }
            if (!anchor.isAttachedToWindow()) {
                dismiss();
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
            public void onViewAttachedToWindow(@NonNull View v) { }

            @Override
            public void onViewDetachedFromWindow(@NonNull View v) {
                if (activeState == state) {
                    dismiss();
                }
            }
        };

        ViewTreeObserver vto = anchor.getViewTreeObserver();
        if (vto.isAlive()) {
            vto.addOnScrollChangedListener(state.scrollListener);
        }
        anchor.addOnAttachStateChangeListener(state.attachListener);
        activeState = state;
    }

    public static void dismiss() {
        ActiveState state = activeState;
        if (state == null) {
            return;
        }
        activeState = null;

        View anchor = state.anchorRef.get();
        if (anchor != null) {
            if (state.attachListener != null) {
                anchor.removeOnAttachStateChangeListener(state.attachListener);
            }
            if (state.scrollListener != null) {
                ViewTreeObserver vto = anchor.getViewTreeObserver();
                if (vto.isAlive()) {
                    vto.removeOnScrollChangedListener(state.scrollListener);
                }
            }
        }

        MaterialCardView card = state.cardRef.get();
        if (card != null) {
            card.animate().cancel();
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
        if (activeState == null) {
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