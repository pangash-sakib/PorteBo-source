package com.sakib.portebo.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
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
    private static final float CARET_HEIGHT_DP = 14f;
    private static final float CARET_WIDTH_DP = 16f;
    private static final float CARET_TIP_RADIUS_DP = 2f;
    private static final float TIP_GAP_DP = 3f;
    private static final float DARK_STROKE_WHITE_BLEND = 0.34f;
    private static final float LIGHT_STROKE_TEXT_BLEND = 0.54f;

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

    private static final class BubbleDrawable extends Drawable {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final float strokeWidth;
        private final float cornerRadiusPx;
        private final float caretWidth;
        private final float caretHeight;
        private final float tipRadiusPx;
        private final boolean pointUp;
        private final float caretTipX;

        BubbleDrawable(
                int fillColor,
                int strokeColor,
                float strokeWidth,
                float cornerRadiusPx,
                float caretWidth,
                float caretHeight,
                float tipRadiusPx,
                boolean pointUp,
                float caretTipX
        ) {
            this.strokeWidth = strokeWidth;
            this.cornerRadiusPx = cornerRadiusPx;
            this.caretWidth = caretWidth;
            this.caretHeight = caretHeight;
            this.tipRadiusPx = tipRadiusPx;
            this.pointUp = pointUp;
            this.caretTipX = caretTipX;
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(fillColor);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setColor(strokeColor);
            strokePaint.setStrokeWidth(strokeWidth);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 0 || h <= 0) {
                return;
            }
            float halfStroke = strokeWidth * 0.5f;
            float left = halfStroke;
            float right = w - halfStroke;
            float top = caretHeight + halfStroke;
            float bottom = h - halfStroke;
            float r = Math.min(cornerRadiusPx, Math.min((right - left) * 0.5f, (bottom - top) * 0.5f));

            float halfCaretW = caretWidth * 0.5f;
            float minTipX = Math.min(left + r + halfCaretW, (left + right) * 0.5f);
            float maxTipX = Math.max(minTipX, right - r - halfCaretW);
            float tipX = Math.max(minTipX, Math.min(maxTipX, caretTipX));
            float tipY = halfStroke;
            float blx = tipX - halfCaretW;
            float brx = tipX + halfCaretW;

            float dLen = (float) Math.hypot(halfCaretW, top - tipY);
            float t = dLen > 0f ? Math.min(tipRadiusPx / dLen, 0.35f) : 0f;
            float p1x = tipX + (blx - tipX) * t;
            float p1y = tipY + (top - tipY) * t;
            float p2x = tipX + (brx - tipX) * t;
            float p2y = tipY + (top - tipY) * t;

            path.reset();
            path.moveTo(left + r, top);
            path.lineTo(blx, top);
            path.lineTo(p1x, p1y);
            path.quadTo(tipX, tipY, p2x, p2y);
            path.lineTo(brx, top);
            path.lineTo(right - r, top);
            path.arcTo(right - 2f * r, top, right, top + 2f * r, -90f, 90f, false);
            path.lineTo(right, bottom - r);
            path.arcTo(right - 2f * r, bottom - 2f * r, right, bottom, 0f, 90f, false);
            path.lineTo(left + r, bottom);
            path.arcTo(left, bottom - 2f * r, left + 2f * r, bottom, 90f, 90f, false);
            path.lineTo(left, top + r);
            path.arcTo(left, top, left + 2f * r, top + 2f * r, 180f, 90f, false);
            path.close();

            if (!pointUp) {
                canvas.save();
                canvas.scale(1f, -1f, w * 0.5f, h * 0.5f);
            }
            canvas.drawPath(path, fillPaint);
            canvas.drawPath(path, strokePaint);
            if (!pointUp) {
                canvas.restore();
            }
        }

        @Override
        public void getOutline(@NonNull Outline outline) {
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 0 || h <= 0) {
                return;
            }
            if (pointUp) {
                outline.setRoundRect(0, Math.round(caretHeight), w, h, cornerRadiusPx);
            } else {
                outline.setRoundRect(0, 0, w, Math.round(h - caretHeight), cornerRadiusPx);
            }
        }

        @Override
        public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            strokePaint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            strokePaint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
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

        int cardBgColor = ThemePaletteManager.resolveCardBgColor(context);
        boolean paletteLayout = ThemePaletteManager.isPaletteActive(context)
                && !ThemePaletteManager.isDarkEyeComfortActive(context);
        int cardBorderColor = paletteLayout
                ? ThemeColors.get(context, R.color.border_card)
                : (PrefsManager.isDarkMode()
                        ? ColorUtils.blendARGB(cardBgColor, Color.WHITE, DARK_STROKE_WHITE_BLEND)
                        : ColorUtils.blendARGB(
                                cardBgColor,
                                ThemeColors.get(context, R.color.text_primary),
                                LIGHT_STROKE_TEXT_BLEND
                        ));
        int strokeW = Math.max(1, ThemePaletteManager.dpToPx(context, 1));
        int cardRadiusPx = ThemePaletteManager.dpToPx(context, 16);

        FrameLayout popoverContainer = new FrameLayout(context);
        popoverContainer.setElevation(ThemePaletteManager.dpToPx(context, 6));
        popoverContainer.setClickable(true);
        popoverContainer.setFocusable(true);

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        int padH = ThemePaletteManager.dpToPx(context, 14);
        int padV = ThemePaletteManager.dpToPx(context, 12);
        content.setPadding(padH, padV, padH, padV);

        TextView tvTitle = new TextView(context);
        tvTitle.setText(titleRes);
        tvTitle.setTextColor(ThemeColors.get(context, R.color.text_primary));
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        tvTitle.setTypeface(tvTitle.getTypeface(), Typeface.BOLD);
        content.addView(tvTitle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        TextView tvBody = new TextView(context);
        tvBody.setText(bodyRes);
        tvBody.setTextColor(ColorUtils.setAlphaComponent(
                ThemeColors.get(context, R.color.text_primary), BODY_ALPHA));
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

        int marginH = ThemePaletteManager.dpToPx(context, 16);
        int maxW = Math.min(
                ThemePaletteManager.dpToPx(context, 292),
                Math.max(ThemePaletteManager.dpToPx(context, 180), host.getWidth() - marginH * 2)
        );
        content.measure(
                View.MeasureSpec.makeMeasureSpec(maxW, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        );
        int cardW = content.getMeasuredWidth();
        int cardH = content.getMeasuredHeight();

        int[] hostLoc = new int[2];
        int[] anchorLoc = new int[2];
        host.getLocationInWindow(hostLoc);
        anchor.getLocationInWindow(anchorLoc);

        RectF glyphBounds = new RectF();
        computeVisibleAnchorBounds(anchor, anchorLoc, hostLoc, glyphBounds);
        int anchorTop = Math.round(glyphBounds.top);
        int anchorBottom = Math.round(glyphBounds.bottom);
        float anchorCenterX = glyphBounds.centerX();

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

        int caretW = Math.max(1, Math.round(dpToPxF(context, CARET_WIDTH_DP)));
        int caretH = Math.max(1, Math.round(dpToPxF(context, CARET_HEIGHT_DP)));
        int totalH = cardH + caretH;

        int tipGapPx = Math.round(dpToPxF(context, TIP_GAP_DP));
        int spaceBelow = safeBottom - anchorBottom;
        int spaceAbove = anchorTop - safeTop;
        boolean placeBelow = spaceBelow >= totalH + tipGapPx || spaceBelow >= spaceAbove;

        int minLeft = marginH;
        int maxLeft = Math.max(minLeft, host.getWidth() - marginH - cardW);
        int cardLeft = Math.round(Math.max(minLeft, Math.min(maxLeft, anchorCenterX - cardW * 0.5f)));

        int desiredTop = placeBelow
                ? (anchorBottom + tipGapPx)
                : (anchorTop - tipGapPx - totalH);
        int maxTop = Math.max(safeTop, safeBottom - totalH);
        int containerTop = Math.max(safeTop, Math.min(maxTop, desiredTop));

        float halfCaretW = caretW * 0.5f;
        float halfStroke = strokeW * 0.5f;
        float minTipX = Math.min(halfStroke + cardRadiusPx + halfCaretW, cardW * 0.5f);
        float maxTipX = Math.max(minTipX, cardW - halfStroke - cardRadiusPx - halfCaretW);
        float tipXInCard = Math.max(minTipX, Math.min(maxTipX, anchorCenterX - cardLeft));

        BubbleDrawable bubble = new BubbleDrawable(
                cardBgColor,
                cardBorderColor,
                strokeW,
                cardRadiusPx,
                caretW,
                caretH,
                dpToPxF(context, CARET_TIP_RADIUS_DP),
                placeBelow,
                tipXInCard
        );
        popoverContainer.setBackground(bubble);

        FrameLayout.LayoutParams contentLp = new FrameLayout.LayoutParams(cardW, cardH);
        contentLp.topMargin = placeBelow ? caretH : 0;
        popoverContainer.addView(content, contentLp);

        FrameLayout.LayoutParams containerLp = new FrameLayout.LayoutParams(cardW, totalH);
        containerLp.leftMargin = cardLeft;
        containerLp.topMargin = containerTop;
        scrim.addView(popoverContainer, containerLp);

        host.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        if (activity != null && ((PrefsManager.isDarkMode() && ThemePaletteManager.isEyeComfortEnabled(activity))
                || ThemePaletteManager.isPaletteActive(activity))) {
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

    private static void computeVisibleAnchorBounds(
            @NonNull View anchor,
            @NonNull int[] anchorLoc,
            @NonNull int[] hostLoc,
            @NonNull RectF out
    ) {
        float viewLeft = anchorLoc[0] - hostLoc[0];
        float viewTop = anchorLoc[1] - hostLoc[1];
        float viewRight = viewLeft + anchor.getWidth();
        float viewBottom = viewTop + anchor.getHeight();
        out.set(viewLeft, viewTop, viewRight, viewBottom);

        if (anchor instanceof ImageView) {
            ImageView iv = (ImageView) anchor;
            Drawable d = iv.getDrawable();
            if (d != null && d.getIntrinsicWidth() > 0 && d.getIntrinsicHeight() > 0) {
                RectF drawableRect = new RectF(0f, 0f, d.getIntrinsicWidth(), d.getIntrinsicHeight());
                iv.getImageMatrix().mapRect(drawableRect);
                drawableRect.offset(viewLeft + iv.getPaddingLeft(), viewTop + iv.getPaddingTop());
                if (drawableRect.intersect(viewLeft, viewTop, viewRight, viewBottom)) {
                    out.set(drawableRect);
                }
            }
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