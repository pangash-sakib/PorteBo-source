package com.sakib.portebo.util;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import com.google.android.material.snackbar.Snackbar;
import com.sakib.portebo.R;
import com.sakib.portebo.ui.ThemePaletteManager;
import java.lang.ref.WeakReference;

public final class SuccessSnackbar {
    private static final int PAPER_BG_SUBTLE = 0xFF2B2927;
    private static final int PAPER_BORDER_CARD = 0xFF3A3835;
    private static final int PAPER_TEXT_PRIMARY = 0xFFF5F3F0;
    private static final int PAPER_TIER_WHITE = 0xFF63C992;

    @Nullable
    private static WeakReference<Snackbar> activeSnackbarRef;

    private SuccessSnackbar() {}

    public static void show(@Nullable View anchor, @Nullable String message) {
        if (anchor == null || message == null || message.trim().isEmpty()) {
            return;
        }
        Context context = anchor.getContext();
        if (context == null) {
            return;
        }

        Snackbar previous = activeSnackbarRef != null ? activeSnackbarRef.get() : null;
        if (previous != null) {
            previous.dismiss();
            activeSnackbarRef = null;
        }

        Snackbar snackbar = Snackbar.make(anchor, message, Snackbar.LENGTH_LONG);
        View navAnchor = findBottomNav(anchor);
        if (navAnchor != null && navAnchor.isAttachedToWindow() && navAnchor.getVisibility() == View.VISIBLE) {
            snackbar.setAnchorView(navAnchor);
        }

        boolean isDark = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        boolean darkPaper = isDark && ThemePaletteManager.isEyeComfortEnabled(context);

        int bgColor = darkPaper ? PAPER_BG_SUBTLE : ContextCompat.getColor(context, R.color.bg_floating_nav);
        int strokeColor = darkPaper ? PAPER_BORDER_CARD : ContextCompat.getColor(context, R.color.border_card);
        int textColor = darkPaper ? PAPER_TEXT_PRIMARY : ContextCompat.getColor(context, R.color.text_primary);
        int tickColor = darkPaper ? PAPER_TIER_WHITE : ContextCompat.getColor(context, R.color.tier_whitelist);

        View snackView = snackbar.getView();
        ViewCompat.setBackgroundTintList(snackView, null);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(ThemePaletteManager.dpToPx(context, 16));
        bg.setColor(bgColor);
        bg.setStroke(ThemePaletteManager.dpToPx(context, 1), strokeColor);
        snackView.setBackground(bg);
        snackView.setElevation(ThemePaletteManager.dpToPx(context, 6));

        ViewGroup.LayoutParams lp = snackView.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
            int sideMargin = ThemePaletteManager.dpToPx(context, 16);
            mlp.setMarginStart(sideMargin);
            mlp.setMarginEnd(sideMargin);
            mlp.bottomMargin = ThemePaletteManager.dpToPx(context, 8);
            snackView.setLayoutParams(mlp);
        }

        TextView textView = snackView.findViewById(com.google.android.material.R.id.snackbar_text);
        SuccessTickView addedTick = null;
        if (textView != null) {
            textView.setTextColor(textColor);
            textView.setMaxLines(3);
            if (textView.getParent() instanceof LinearLayout) {
                LinearLayout content = (LinearLayout) textView.getParent();
                SuccessTickView tickView = new SuccessTickView(context);
                tickView.setColor(tickColor);
                tickView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                int tickSize = ThemePaletteManager.dpToPx(context, 20);
                LinearLayout.LayoutParams tickLp = new LinearLayout.LayoutParams(tickSize, tickSize);
                tickLp.gravity = Gravity.CENTER_VERTICAL;
                tickLp.setMarginStart(ThemePaletteManager.dpToPx(context, 12));
                tickLp.setMarginEnd(ThemePaletteManager.dpToPx(context, 10));
                content.addView(tickView, 0, tickLp);
                textView.setPaddingRelative(
                        0,
                        textView.getPaddingTop(),
                        textView.getPaddingEnd(),
                        textView.getPaddingBottom()
                );
                addedTick = tickView;
            }
        }

        final SuccessTickView tickRef = addedTick;
        snackbar.addCallback(new Snackbar.Callback() {
            @Override
            public void onShown(Snackbar sb) {
                if (tickRef != null) {
                    tickRef.play();
                }
            }

            @Override
            public void onDismissed(Snackbar sb, int event) {
                if (tickRef != null) {
                    tickRef.reset();
                }
                Snackbar cur = activeSnackbarRef != null ? activeSnackbarRef.get() : null;
                if (cur == sb) {
                    activeSnackbarRef = null;
                }
            }
        });

        activeSnackbarRef = new WeakReference<>(snackbar);
        snackbar.show();
    }

    @Nullable
    private static View findBottomNav(View anchor) {
        View root = anchor.getRootView();
        if (root != null) {
            View nav = root.findViewById(R.id.floatingNavContainer);
            if (nav != null) {
                return nav;
            }
        }
        Context ctx = anchor.getContext();
        while (ctx instanceof ContextWrapper) {
            if (ctx instanceof Activity) {
                return ((Activity) ctx).findViewById(R.id.floatingNavContainer);
            }
            ctx = ((ContextWrapper) ctx).getBaseContext();
        }
        return null;
    }
}