package com.sakib.portebo.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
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
import androidx.core.graphics.ColorUtils;
import com.google.android.material.card.MaterialCardView;
import com.sakib.portebo.R;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.util.AnimUtils;
import java.lang.ref.WeakReference;

public final class InfoPopover {

    private static final long ENTER_DURATION_MS = 180L;
    private static final long EXIT_DURATION_MS = 140L;
    private static final float ENTER_START_SCALE = 0.92f;
    private static final float EXIT_END_SCALE = 0.92f;
    private static final int BODY_ALPHA = 217;
    private static final float CARET_SIZE_DP = 10f;
    private static final float CARET_TIP_RADIUS_DP = 2f;

    @Nullable
    private static ActiveState activeState;
    @Nullable
    private static ActiveState exitingState;

    private static final class ActiveState {
        final WeakReference<View> anchorRef;
        final WeakReference<FrameLayout> hostRef;
        final WeakReference<FrameLayout> scrimRef;
        final WeakReference<FrameLayout> popoverRef;
        @Nullable
        ViewTreeObserver.OnScrollChangedListener scrollListener;
        @Nullable
        View.OnAttachStateChangeListener attachListener;
        @Nullable
        View.OnLayoutChangeListener hostLayoutListener;
        @Nullable
        View.OnAttachStateChangeListener scrimDetachListener;

        ActiveState(
                @NonNull View anchor,
                @NonNull FrameLayout host,
                @NonNull FrameLayout scrim,
                @NonNull FrameLayout popover
        ) {
            this.anchorRef = new WeakReference<>(anchor);
            this.hostRef = new WeakReference<>(host);
            this.scrimRef = new WeakReference<>(scrim);
            this.popoverRef = new WeakReference<>(popover);
        }
    }

    private static final class CaretView extends View {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path fillPath = new Path();
        private final Path strokePath = new Path();
        private final boolean pointUp;
        private final float strokeWidth;
        private final float caretHeight;
        private final float tipRadiusPx;

        CaretView(
                @NonNull Context context,
                boolean pointUp,
                int fillColor,
                int strokeColor,
                float strokeWidth,
                float caretHeight,
                float tipRadiusPx
        ) {
            super(context);
            this.pointUp = pointUp;
            this.strokeWidth = strokeWidth;
            this.caretHeight = caretHeight;
            this.tipRadiusPx = tipRadiusPx;
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(fillColor);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setColor(strokeColor);
            strokePaint.setStrokeWidth(strokeWidth);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            setOutlineProvider(null);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }
            float halfStroke = strokeWidth * 0.5f;
            float ax = w * 0.5f;
            float ay = halfStroke;
            float lx = halfStroke;
            float rx = w - halfStroke;
            float edgeY = caretHeight + halfStroke;

            float dlx = lx - ax;
            float dly = edgeY - ay;
            float dLen = (float) Math.hypot(dlx, dly);
            float t = dLen > 0f ? Math.min(tipRadiusPx / dLen, 0.35f) : 0f;
            float p1x = ax + dlx * t;
            float p1y = ay + dly * t;
            float p2x = ax + (rx - ax) * t;
            float p2y = ay + (edgeY - ay) * t;

            fillPath.reset();
            fillPath.moveTo(lx, h);
            fillPath.lineTo(lx, edgeY);
            fillPath.lineTo(p1x, p1y);
            fillPath.quadTo(ax, ay, p2x, p2y);
            fillPath.lineTo(rx, edgeY);
            fillPath.lineTo(rx, h);
            fillPath.close();

            strokePath.reset();
            strokePath.moveTo(lx, edgeY);
            strokePath.lineTo(p1x, p1y);
            strokePath.quadTo(ax, ay, p2x, p2y);
            strokePath.lineTo(rx, edgeY);

            if (!pointUp) {
                canvas.save();
                canvas.scale(1f, -1f, w * 0.5f, h * 0.5f);
            }
            canvas.drawPath(fillPath, fillPaint);
            canvas.drawPath(strokePath, strokePaint);
            if (!pointUp) {
                canvas.restore();
            }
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
        dismissImmediate();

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

        scrim.setClipChildren(false);
        scrim.setClipToPadding(false);

        int cardBgColor = ContextCompat.getColor(context, R.color.bg_card);
        int cardBorderColor = ContextCompat.getColor(context, R.color.border_card);
        int strokeW = Math.max(1, ThemePaletteManager.dpToPx(context, 1));
        int cardRadiusPx = ThemePaletteManager.dpToPx(context, 16);

        MaterialCardView card = new MaterialCardView(context);
        card.setCardBackgroundColor(cardBgColor);
        card.setStrokeColor(cardBorderColor);
        card.setStrokeWidth(strokeW);
        card.setRadius(cardRadiusPx);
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
        tvBody.setTextColor(ColorUtils.setAlphaComponent(
                ContextCompat.getColor(context, R.color.text_primary), BODY_ALPHA));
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

        int caretW = Math.max(1, Math.round(dpToPxF(context, CARET_SIZE_DP * 1.4f)));
        int caretH = Math.max(1, Math.round(dpToPxF(context, CARET_SIZE_DP * 0.7f)));
        int baseOverlapPx = strokeW + ThemePaletteManager.dpToPx(context, 2);
        int caretViewW = caretW + strokeW * 2;
        int caretViewH = caretH + baseOverlapPx;
        int totalH = cardH + caretH;

        int iconGap = ThemePaletteManager.dpToPx(context, 2);
        int spaceBelow = safeBottom - anchorBottom;
        int spaceAbove = anchorTop - safeTop;
        boolean placeBelow = spaceBelow >= totalH + iconGap || spaceBelow >= spaceAbove;

        int minLeft = marginH;
        int maxLeft = Math.max(minLeft, host.getWidth() - marginH - cardW);
        int cardLeft = Math.round(Math.max(minLeft, Math.min(maxLeft, anchorCenterX - cardW * 0.5f)));

        int desiredTop = placeBelow
                ? (anchorBottom + iconGap)
                : (anchorTop - iconGap - totalH);
        int maxTop = Math.max(safeTop, safeBottom - totalH);
        int containerTop = Math.max(safeTop, Math.min(maxTop, desiredTop));

        FrameLayout popoverContainer = new FrameLayout(context);
        popoverContainer.setClipChildren(false);
        popoverContainer.setClipToPadding(false);

        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(cardW, cardH);
        cardLp.topMargin = placeBelow ? caretH : 0;
        popoverContainer.addView(card, cardLp);

        float minTipX = Math.min(cardRadiusPx, cardW * 0.5f);
        float tipXInCard = Math.max(minTipX, Math.min(cardW - minTipX, anchorCenterX - cardLeft));
        CaretView caretView = new CaretView(
                context,
                placeBelow,
                cardBgColor,
                cardBorderColor,
                strokeW,
                caretH,
                dpToPxF(context, CARET_TIP_RADIUS_DP)
        );
        caretView.setElevation(ThemePaletteManager.dpToPx(context, 7));
        FrameLayout.LayoutParams caretLp = new FrameLayout.LayoutParams(caretViewW, caretViewH);
        caretLp.leftMargin = Math.round(tipXInCard - caretViewW * 0.5f);
        caretLp.topMargin = placeBelow ? 0 : (cardH - baseOverlapPx);
        popoverContainer.addView(caretView, caretLp);

        FrameLayout.LayoutParams containerLp = new FrameLayout.LayoutParams(cardW, totalH);
        containerLp.leftMargin = cardLeft;
        containerLp.topMargin = containerTop;
        scrim.addView(popoverContainer, containerLp);

        host.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        if (activity != null && PrefsManager.isDarkMode() && ThemePaletteManager.isEyeComfortEnabled(activity)) {
            ThemePaletteManager.applyEyeComfortOverlay(activity, false);
        }

        float pivotX = tipXInCard;
        float pivotY = placeBelow ? 0f : totalH;
        popoverContainer.setPivotX(pivotX);
        popoverContainer.setPivotY(pivotY);
        if (AnimUtils.areAnimationsEnabled(context)) {
            popoverContainer.setAlpha(0f);
            popoverContainer.setScaleX(ENTER_START_SCALE);
            popoverContainer.setScaleY(ENTER_START_SCALE);
            popoverContainer.animate()
                    .setListener(null)
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(ENTER_DURATION_MS)
                    .setInterpolator(AnimUtils.DECELERATE)
                    .start();
        } else {
            popoverContainer.setAlpha(1f);
            popoverContainer.setScaleX(1f);
            popoverContainer.setScaleY(1f);
        }

        final int initialX = anchorLoc[0];
        final int initialY = anchorLoc[1];
        ActiveState state = new ActiveState(anchor, host, scrim, popoverContainer);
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
                    dismissImmediate();
                }
            }
        };
        state.hostLayoutListener = (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (activeState != state) {
                return;
            }
            if ((right - left) != (oldRight - oldLeft) || (bottom - top) != (oldBottom - oldTop)) {
                dismiss();
            }
        };

        ViewTreeObserver vto = anchor.getViewTreeObserver();
        if (vto.isAlive()) {
            vto.addOnScrollChangedListener(state.scrollListener);
        }
        anchor.addOnAttachStateChangeListener(state.attachListener);
        host.addOnLayoutChangeListener(state.hostLayoutListener);
        activeState = state;
    }

    public static void dismiss() {
        cancelExitingImmediate();
        ActiveState state = activeState;
        if (state == null) {
            return;
        }
        activeState = null;
        detachListeners(state);

        FrameLayout scrim = state.scrimRef.get();
        if (scrim != null) {
            scrim.setClickable(false);
            scrim.setFocusable(false);
            scrim.setOnClickListener(null);
        }
        FrameLayout popover = state.popoverRef.get();
        if (popover == null || scrim == null || !scrim.isAttachedToWindow()
                || !AnimUtils.areAnimationsEnabled(scrim.getContext())) {
            if (popover != null) {
                popover.animate().setListener(null).cancel();
            }
            removeScrimImmediate(scrim);
            return;
        }

        exitingState = state;
        state.scrimDetachListener = new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(@NonNull View v) { }

            @Override
            public void onViewDetachedFromWindow(@NonNull View v) {
                if (exitingState == state) {
                    cancelExitingImmediate();
                }
            }
        };
        scrim.addOnAttachStateChangeListener(state.scrimDetachListener);

        popover.animate().cancel();
        popover.animate()
                .alpha(0f)
                .scaleX(EXIT_END_SCALE)
                .scaleY(EXIT_END_SCALE)
                .setDuration(EXIT_DURATION_MS)
                .setInterpolator(AnimUtils.ACCELERATE)
                .setListener(new AnimatorListenerAdapter() {
                    private boolean finished;

                    @Override
                    public void onAnimationEnd(Animator animation) {
                        finishExit();
                    }

                    @Override
                    public void onAnimationCancel(Animator animation) {
                        finishExit();
                    }

                    private void finishExit() {
                        if (finished) {
                            return;
                        }
                        finished = true;
                        popover.animate().setListener(null);
                        if (state.scrimDetachListener != null) {
                            scrim.removeOnAttachStateChangeListener(state.scrimDetachListener);
                            state.scrimDetachListener = null;
                        }
                        if (exitingState == state) {
                            exitingState = null;
                        }
                        removeScrimImmediate(scrim);
                    }
                })
                .start();
    }

    public static void dismissImmediate() {
        cancelExitingImmediate();
        ActiveState state = activeState;
        if (state == null) {
            return;
        }
        activeState = null;
        detachListeners(state);

        FrameLayout popover = state.popoverRef.get();
        if (popover != null) {
            popover.animate().setListener(null).cancel();
        }
        removeScrimImmediate(state.scrimRef.get());
    }

    private static void cancelExitingImmediate() {
        ActiveState state = exitingState;
        if (state == null) {
            return;
        }
        exitingState = null;

        FrameLayout scrim = state.scrimRef.get();
        if (scrim != null && state.scrimDetachListener != null) {
            scrim.removeOnAttachStateChangeListener(state.scrimDetachListener);
            state.scrimDetachListener = null;
        }
        FrameLayout popover = state.popoverRef.get();
        if (popover != null) {
            popover.animate().setListener(null).cancel();
        }
        removeScrimImmediate(scrim);
    }

    private static void detachListeners(@NonNull ActiveState state) {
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
        FrameLayout host = state.hostRef.get();
        if (host != null && state.hostLayoutListener != null) {
            host.removeOnLayoutChangeListener(state.hostLayoutListener);
            state.hostLayoutListener = null;
        }
    }

    private static void removeScrimImmediate(@Nullable FrameLayout scrim) {
        if (scrim == null) {
            return;
        }
        ViewParent parent = scrim.getParent();
        if (parent instanceof ViewGroup) {
            ((ViewGroup) parent).removeView(scrim);
        }
    }

    private static float dpToPxF(@NonNull Context context, float dp) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                dp,
                context.getResources().getDisplayMetrics()
        );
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