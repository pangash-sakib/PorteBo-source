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
    @Nullable
    private static WeakReference<Snackbar> activeSnackbarRef;

    private SuccessSnackbar() {}

    public static void show(@Nullable View anchor, @Nullable String message) {
        if (anchor == null || message == null || message.trim().isEmpty()) {
            return;
        }
        AppToast.success(anchor, message);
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