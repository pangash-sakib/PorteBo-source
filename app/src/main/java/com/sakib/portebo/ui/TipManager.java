package com.sakib.portebo.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.IdRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.button.MaterialButton;
import com.sakib.portebo.R;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.overlay.OverlayManager;
import com.sakib.portebo.update.UpdateManager;
import com.sakib.portebo.util.AnimUtils;
import java.lang.ref.WeakReference;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class TipManager {
    public enum Screen {
        HOME,
        APP_TIERS,
        ROUTINE,
        SETTINGS
    }

    public enum Trigger {
        ON_SCREEN_OPEN
    }

    public static final class Tip {
        public final String id;
        public final long versionCode;
        public final Screen screen;
        @IdRes
        public final int anchorViewId;
        @StringRes
        public final int textResId;
        public final Trigger trigger;

        public Tip(
                @NonNull String id,
                long versionCode,
                @NonNull Screen screen,
                @IdRes int anchorViewId,
                @StringRes int textResId,
                @NonNull Trigger trigger
        ) {
            this.id = id;
            this.versionCode = versionCode;
            this.screen = screen;
            this.anchorViewId = anchorViewId;
            this.textResId = textResId;
            this.trigger = trigger;
        }
    }

    private static final String PREF_NAME = "portebo_tips";
    private static final String KEY_LAST_SEEN_VERSION = "last_seen_version_code";
    private static final String KEY_SEEN_IDS = "seen_tip_ids";
    private static final String KEY_QUEUED_IDS = "queued_tip_ids";
    private static final String KEY_DAILY_DATE = "daily_tip_date";
    private static final String KEY_DAILY_COUNT = "daily_tip_count";
    private static final int MAX_TIPS_PER_DAY = 3;
    private static final long TAB_SETTLE_DELAY_MS = 280L;
    private static final long SCREEN_READY_DELAY_MS = 140L;
    private static final long ENTER_ANIM_MS = 200L;
    private static final long EXIT_ANIM_MS = 140L;
    private static final float ENTER_START_SCALE = 0.92f;
    private static final int PAPER_BG_SUBTLE = 0xFF2B2927;
    private static final int PAPER_BORDER_CARD = 0xFF3A3835;
    private static final int PAPER_TEXT_PRIMARY = 0xFFF5F3F0;
    private static final int DARK_BORDER_ELEVATED = 0xFF334155;

    private static final List<Tip> TIPS = new ArrayList<>();

    static {
        TIPS.add(new Tip(
                "tip_guardian_pin",
                1L,
                Screen.HOME,
                R.id.ivAppLogo,
                R.string.tip_guardian_pin,
                Trigger.ON_SCREEN_OPEN
        ));
        TIPS.add(new Tip(
                "tip_tiers_overview",
                1L,
                Screen.APP_TIERS,
                R.id.layoutTierFilterBar,
                R.string.tip_tiers_overview,
                Trigger.ON_SCREEN_OPEN
        ));
        TIPS.add(new Tip(
                "tip_greylist_quota",
                1L,
                Screen.APP_TIERS,
                R.id.tvCountGreylist,
                R.string.tip_greylist_quota,
                Trigger.ON_SCREEN_OPEN
        ));
        TIPS.add(new Tip(
                "tip_routine_modes",
                1L,
                Screen.ROUTINE,
                R.id.tvDailyRoutineTitle,
                R.string.tip_routine_modes,
                Trigger.ON_SCREEN_OPEN
        ));
        TIPS.add(new Tip(
                "tip_eye_comfort",
                1L,
                Screen.SETTINGS,
                R.id.btnSettingsEyeComfort,
                R.string.tip_eye_comfort,
                Trigger.ON_SCREEN_OPEN
        ));
    }

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    @Nullable
    private static Screen activeVisitScreen = null;
    private static boolean shownInCurrentVisit = false;
    private static long tabTransitionReadyElapsedMs = 0L;
    @Nullable
    private static Runnable pendingShowRunnable = null;
    @Nullable
    private static WeakReference<View> activeScrimRef = null;
    @Nullable
    private static WeakReference<View> activeBubbleRef = null;
    private static boolean activeDismissing = false;

    private TipManager() { }

    private static SharedPreferences prefs(@NonNull Context context) {
        return context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public static void init(@Nullable Context context) {
        if (context == null) return;
        Context appCtx = context.getApplicationContext();
        SharedPreferences p = prefs(appCtx);
        long currentVersion = UpdateManager.getInstalledVersionCode(appCtx);
        if (currentVersion <= 0L) {
            currentVersion = 1L;
        }

        Set<String> seen = new HashSet<>(p.getStringSet(KEY_SEEN_IDS, Collections.emptySet()));
        Set<String> queued = new LinkedHashSet<>(p.getStringSet(KEY_QUEUED_IDS, Collections.emptySet()));

        if (!p.contains(KEY_LAST_SEEN_VERSION)) {
            if (isFreshInstall(appCtx)) {
                for (Tip tip : TIPS) {
                    if (tip.versionCode <= currentVersion && !seen.contains(tip.id)) {
                        queued.add(tip.id);
                    }
                }
            } else {
                long prevInstalled = PrefsManager.getLastSeenVersionCode(appCtx);
                if (prevInstalled <= 0L) {
                    prevInstalled = Math.max(1L, currentVersion - 1L);
                }
                for (Tip tip : TIPS) {
                    if (tip.versionCode > prevInstalled
                            && tip.versionCode <= currentVersion
                            && !seen.contains(tip.id)) {
                        queued.add(tip.id);
                    }
                }
            }
            p.edit()
                    .putLong(KEY_LAST_SEEN_VERSION, currentVersion)
                    .putStringSet(KEY_QUEUED_IDS, queued)
                    .apply();
            return;
        }

        long prevVersion = p.getLong(KEY_LAST_SEEN_VERSION, currentVersion);
        if (currentVersion > prevVersion) {
            for (Tip tip : TIPS) {
                if (tip.versionCode > prevVersion
                        && tip.versionCode <= currentVersion
                        && !seen.contains(tip.id)) {
                    queued.add(tip.id);
                }
            }
            p.edit()
                    .putLong(KEY_LAST_SEEN_VERSION, currentVersion)
                    .putStringSet(KEY_QUEUED_IDS, queued)
                    .apply();
        }
    }

    private static boolean isFreshInstall(@NonNull Context context) {
        if (PrefsManager.getLastSeenVersionCode(context) > 0L
                || PrefsManager.isSetupCompleteShown(context)) {
            return false;
        }
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return Math.abs(info.lastUpdateTime - info.firstInstallTime) < 5_000L;
        } catch (Exception ignored) {
            return true;
        }
    }

    public static void resetSeenTips(@Nullable Context context) {
        if (context == null) return;
        Context appCtx = context.getApplicationContext();
        long currentVersion = UpdateManager.getInstalledVersionCode(appCtx);
        if (currentVersion <= 0L) {
            currentVersion = 1L;
        }
        Set<String> allQueued = new LinkedHashSet<>();
        for (Tip tip : TIPS) {
            if (tip.versionCode <= currentVersion) {
                allQueued.add(tip.id);
            }
        }
        prefs(appCtx).edit()
                .remove(KEY_SEEN_IDS)
                .putStringSet(KEY_QUEUED_IDS, allQueued)
                .remove(KEY_DAILY_DATE)
                .putInt(KEY_DAILY_COUNT, 0)
                .apply();
        shownInCurrentVisit = false;
        activeVisitScreen = Screen.SETTINGS;
    }

    public static void onAppBackgrounded() {
        activeVisitScreen = null;
        shownInCurrentVisit = false;
        tabTransitionReadyElapsedMs = 0L;
    }

    public static void onScreenVisited(@Nullable MainActivity activity, @NonNull Screen screen, boolean animated) {
        dismissActiveTip(activity, false);
        if (activeVisitScreen != screen) {
            activeVisitScreen = screen;
            shownInCurrentVisit = false;
        }
        long now = SystemClock.elapsedRealtime();
        tabTransitionReadyElapsedMs = animated ? (now + TAB_SETTLE_DELAY_MS) : now;
        scheduleCheckForScreen(activity, screen, animated ? TAB_SETTLE_DELAY_MS : SCREEN_READY_DELAY_MS);
    }

    public static void scheduleCheckForScreen(@Nullable MainActivity activity, @NonNull Screen screen) {
        scheduleCheckForScreen(activity, screen, SCREEN_READY_DELAY_MS);
    }

    private static void scheduleCheckForScreen(
            @Nullable MainActivity activity,
            @NonNull Screen screen,
            long requestedDelayMs
    ) {
        cancelPendingCheck();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (activeVisitScreen == null) {
            activeVisitScreen = screen;
            shownInCurrentVisit = false;
        } else if (activeVisitScreen != screen) {
            return;
        }
        if (shownInCurrentVisit || isTipShowing()) {
            return;
        }
        long remainingTransitionMs = Math.max(0L, tabTransitionReadyElapsedMs - SystemClock.elapsedRealtime());
        long delayMs = Math.max(requestedDelayMs, remainingTransitionMs);
        final WeakReference<MainActivity> activityRef = new WeakReference<>(activity);
        pendingShowRunnable = () -> {
            pendingShowRunnable = null;
            MainActivity act = activityRef.get();
            if (act != null) {
                tryShowNextTip(act, screen);
            }
        };
        MAIN_HANDLER.postDelayed(pendingShowRunnable, delayMs);
    }

    private static void cancelPendingCheck() {
        if (pendingShowRunnable != null) {
            MAIN_HANDLER.removeCallbacks(pendingShowRunnable);
            pendingShowRunnable = null;
        }
    }

    private static boolean isTipShowing() {
        View scrim = activeScrimRef != null ? activeScrimRef.get() : null;
        return scrim != null && scrim.getParent() != null;
    }

    public static void dismissActiveTip(@Nullable Activity activity, boolean animate) {
        cancelPendingCheck();
        View scrim = activeScrimRef != null ? activeScrimRef.get() : null;
        View bubble = activeBubbleRef != null ? activeBubbleRef.get() : null;
        if (scrim == null) {
            activeBubbleRef = null;
            activeDismissing = false;
            return;
        }
        if (activeDismissing && animate) {
            return;
        }
        ViewGroup parent = scrim.getParent() instanceof ViewGroup ? (ViewGroup) scrim.getParent() : null;
        if (parent == null) {
            activeScrimRef = null;
            activeBubbleRef = null;
            activeDismissing = false;
            return;
        }
        boolean canAnimate = animate
                && bubble != null
                && activity != null
                && !activity.isFinishing()
                && !activity.isDestroyed()
                && AnimUtils.areAnimationsEnabled(activity);
        if (!canAnimate) {
            if (bubble != null) {
                bubble.animate().cancel();
            }
            parent.removeView(scrim);
            activeScrimRef = null;
            activeBubbleRef = null;
            activeDismissing = false;
            return;
        }
        activeDismissing = true;
        scrim.setClickable(false);
        bubble.animate().cancel();
        bubble.animate()
                .alpha(0f)
                .scaleX(ENTER_START_SCALE)
                .scaleY(ENTER_START_SCALE)
                .setDuration(EXIT_ANIM_MS)
                .setInterpolator(AnimUtils.ACCELERATE)
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        removeScrimView(scrim);
                    }

                    @Override
                    public void onAnimationCancel(Animator animation) {
                        removeScrimView(scrim);
                    }
                })
                .start();
    }

    private static void removeScrimView(@NonNull View scrim) {
        ViewParent parent = scrim.getParent();
        if (parent instanceof ViewGroup) {
            ((ViewGroup) parent).removeView(scrim);
        }
        if (activeScrimRef != null && activeScrimRef.get() == scrim) {
            activeScrimRef = null;
            activeBubbleRef = null;
            activeDismissing = false;
        }
    }

    private static void tryShowNextTip(@NonNull MainActivity activity, @NonNull Screen screen) {
        if (!canShowNow(activity, screen)) {
            return;
        }
        Tip nextTip = findNextEligibleTip(activity, screen);
        if (nextTip == null) {
            return;
        }
        FrameLayout contentFrame = activity.findViewById(android.R.id.content);
        if (contentFrame == null || !contentFrame.isAttachedToWindow()
                || !contentFrame.isLaidOut() || contentFrame.getWidth() <= 0 || contentFrame.getHeight() <= 0) {
            return;
        }
        View navContainer = activity.findViewById(R.id.floatingNavContainer);
        int[] bounds = computeSafeVerticalBounds(activity, contentFrame, navContainer);
        View anchor = resolveAnchorView(activity, nextTip, contentFrame, bounds[0], bounds[1]);
        if (anchor == null) {
            return;
        }
        markTipShown(activity, nextTip);
        shownInCurrentVisit = true;
        showCoachMarkBubble(activity, contentFrame, anchor, nextTip, bounds[0], bounds[1]);
    }

    private static boolean canShowNow(@NonNull MainActivity activity, @NonNull Screen screen) {
        if (shownInCurrentVisit || isTipShowing()) {
            return false;
        }
        if (activeVisitScreen != screen || activity.getCurrentScreen() != screen) {
            return false;
        }
        if (!activity.canShowInContextTips()) {
            return false;
        }
        if (isLockdownOverlayUp(activity)) {
            return false;
        }
        return getDailyCountToday(activity) < MAX_TIPS_PER_DAY;
    }

    private static boolean isLockdownOverlayUp(@NonNull Context context) {
        try {
            OverlayManager om = OverlayManager.getInstance(context.getApplicationContext());
            return om.isBlockOverlayAttached() || om.isDoomscrollVisible();
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Nullable
    private static Tip findNextEligibleTip(@NonNull Context context, @NonNull Screen screen) {
        SharedPreferences p = prefs(context);
        Set<String> seen = p.getStringSet(KEY_SEEN_IDS, Collections.emptySet());
        Set<String> queued = p.getStringSet(KEY_QUEUED_IDS, Collections.emptySet());
        for (Tip tip : TIPS) {
            if (tip.screen == screen
                    && tip.trigger == Trigger.ON_SCREEN_OPEN
                    && queued.contains(tip.id)
                    && !seen.contains(tip.id)) {
                return tip;
            }
        }
        return null;
    }

    private static int getDailyCountToday(@NonNull Context context) {
        SharedPreferences p = prefs(context);
        String today = todayKey();
        String savedDate = p.getString(KEY_DAILY_DATE, "");
        if (!today.equals(savedDate)) {
            return 0;
        }
        return Math.max(0, p.getInt(KEY_DAILY_COUNT, 0));
    }

    private static void markTipShown(@NonNull Context context, @NonNull Tip tip) {
        SharedPreferences p = prefs(context);
        Set<String> seen = new HashSet<>(p.getStringSet(KEY_SEEN_IDS, Collections.emptySet()));
        Set<String> queued = new LinkedHashSet<>(p.getStringSet(KEY_QUEUED_IDS, Collections.emptySet()));
        seen.add(tip.id);
        queued.remove(tip.id);
        String today = todayKey();
        int nextDailyCount = today.equals(p.getString(KEY_DAILY_DATE, ""))
                ? Math.max(0, p.getInt(KEY_DAILY_COUNT, 0)) + 1
                : 1;
        p.edit()
                .putStringSet(KEY_SEEN_IDS, seen)
                .putStringSet(KEY_QUEUED_IDS, queued)
                .putString(KEY_DAILY_DATE, today)
                .putInt(KEY_DAILY_COUNT, nextDailyCount)
                .apply();
    }

    @NonNull
    private static String todayKey() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(System.currentTimeMillis()));
    }

    @NonNull
    private static int[] computeSafeVerticalBounds(
            @NonNull Context context,
            @NonNull FrameLayout contentFrame,
            @Nullable View navContainer
    ) {
        int safeTop = ThemePaletteManager.dpToPx(context, 4);
        int safeBottom = contentFrame.getHeight() - ThemePaletteManager.dpToPx(context, 16);
        if (navContainer != null && navContainer.getVisibility() == View.VISIBLE && navContainer.getHeight() > 0) {
            int[] contentLoc = new int[2];
            int[] navLoc = new int[2];
            contentFrame.getLocationInWindow(contentLoc);
            navContainer.getLocationInWindow(navLoc);
            int navTopInContent = navLoc[1] - contentLoc[1];
            safeBottom = Math.min(safeBottom, navTopInContent - ThemePaletteManager.dpToPx(context, 8));
        }
        return new int[]{safeTop, safeBottom};
    }

    @Nullable
    private static View resolveAnchorView(
            @NonNull Activity activity,
            @NonNull Tip tip,
            @NonNull FrameLayout contentFrame,
            int safeTop,
            int safeBottom
    ) {
        if ("tip_greylist_quota".equals(tip.id)) {
            RecyclerView rv = activity.findViewById(R.id.rvAppTiers);
            if (rv != null && rv.isShown()) {
                for (int i = 0; i < rv.getChildCount(); i++) {
                    View child = rv.getChildAt(i);
                    View quotaView = child != null ? child.findViewById(R.id.layoutQuotaConfig) : null;
                    if (isAnchorEligible(quotaView, contentFrame, safeTop, safeBottom)) {
                        return quotaView;
                    }
                }
            }
        }
        View direct = activity.findViewById(tip.anchorViewId);
        return isAnchorEligible(direct, contentFrame, safeTop, safeBottom) ? direct : null;
    }

    private static boolean isAnchorEligible(
            @Nullable View anchor,
            @NonNull FrameLayout contentFrame,
            int safeTop,
            int safeBottom
    ) {
        if (anchor == null || !anchor.isAttachedToWindow() || !anchor.isShown()
                || !anchor.isLaidOut() || anchor.getWidth() <= 0 || anchor.getHeight() <= 0
                || anchor.getAlpha() < 0.5f) {
            return false;
        }
        Rect visible = new Rect();
        if (!anchor.getGlobalVisibleRect(visible)) {
            return false;
        }
        if (visible.height() < Math.max(1, anchor.getHeight() / 2)) {
            return false;
        }
        int[] contentLoc = new int[2];
        int[] anchorLoc = new int[2];
        contentFrame.getLocationInWindow(contentLoc);
        anchor.getLocationInWindow(anchorLoc);
        int anchorTop = anchorLoc[1] - contentLoc[1];
        int anchorBottom = anchorTop + anchor.getHeight();
        return anchorBottom > safeTop && anchorTop < safeBottom;
    }

    private static void showCoachMarkBubble(
            @NonNull MainActivity activity,
            @NonNull FrameLayout contentFrame,
            @NonNull View anchor,
            @NonNull Tip tip,
            int safeTop,
            int safeBottom
    ) {
        boolean isDark = PrefsManager.isDarkMode();
        boolean isEyeComfort = isDark && ThemePaletteManager.isEyeComfortEnabled(activity);
        int bgColor;
        int borderColor;
        int textColor;
        int shadowColor;
        if (isEyeComfort) {
            bgColor = PAPER_BG_SUBTLE;
            borderColor = PAPER_BORDER_CARD;
            textColor = PAPER_TEXT_PRIMARY;
            shadowColor = 0x4D000000;
        } else if (isDark) {
            bgColor = ContextCompat.getColor(activity, R.color.bg_card_elevated);
            borderColor = DARK_BORDER_ELEVATED;
            textColor = ContextCompat.getColor(activity, R.color.text_primary);
            shadowColor = 0x4D000000;
        } else {
            bgColor = ContextCompat.getColor(activity, R.color.bg_card);
            borderColor = ContextCompat.getColor(activity, R.color.border_card);
            textColor = ContextCompat.getColor(activity, R.color.text_primary);
            shadowColor = 0x1A0F172A;
        }

        int screenMargin = ThemePaletteManager.dpToPx(activity, 16);
        int maxBubbleWidth = Math.min(
                Math.max(ThemePaletteManager.dpToPx(activity, 200), contentFrame.getWidth() - screenMargin * 2),
                ThemePaletteManager.dpToPx(activity, 300)
        );
        int arrowHeight = ThemePaletteManager.dpToPx(activity, 8);
        int arrowHalfWidth = ThemePaletteManager.dpToPx(activity, 8);
        int cornerRadius = ThemePaletteManager.dpToPx(activity, 14);
        int inset = ThemePaletteManager.dpToPx(activity, 2);
        int padH = ThemePaletteManager.dpToPx(activity, 14) + inset;
        int padV = ThemePaletteManager.dpToPx(activity, 12) + inset;
        int gapFromAnchor = ThemePaletteManager.dpToPx(activity, 4);

        FrameLayout scrim = new FrameLayout(activity);
        scrim.setClickable(true);
        scrim.setFocusable(true);
        scrim.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        scrim.setOnClickListener(v -> dismissActiveTip(activity, true));

        LinearLayout bubble = new LinearLayout(activity);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setClickable(true);
        bubble.setFocusable(false);

        TextView tvText = new TextView(activity);
        tvText.setText(activity.getString(tip.textResId));
        tvText.setTextColor(textColor);
        tvText.setTextSize(13f);
        tvText.setLineSpacing(0f, 1.22f);
        bubble.addView(tvText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        MaterialButton gotItBtn = new MaterialButton(activity);
        gotItBtn.setAllCaps(false);
        gotItBtn.setText(R.string.tip_btn_got_it);
        gotItBtn.setTextSize(12f);
        gotItBtn.setTextColor(isEyeComfort ? PAPER_TEXT_PRIMARY : Color.WHITE);
        gotItBtn.setMinHeight(0);
        gotItBtn.setMinimumHeight(0);
        gotItBtn.setMinWidth(0);
        gotItBtn.setMinimumWidth(0);
        gotItBtn.setInsetTop(0);
        gotItBtn.setInsetBottom(0);
        gotItBtn.setPadding(
                ThemePaletteManager.dpToPx(activity, 14),
                ThemePaletteManager.dpToPx(activity, 6),
                ThemePaletteManager.dpToPx(activity, 14),
                ThemePaletteManager.dpToPx(activity, 6)
        );
        ThemePaletteManager.applyAccentBackground(gotItBtn, 10);
        AnimUtils.attachPress(gotItBtn);
        gotItBtn.setOnClickListener(v -> dismissActiveTip(activity, true));

        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        btnLp.gravity = Gravity.END;
        btnLp.topMargin = ThemePaletteManager.dpToPx(activity, 10);
        bubble.addView(gotItBtn, btnLp);

        int[] contentLoc = new int[2];
        int[] anchorLoc = new int[2];
        contentFrame.getLocationInWindow(contentLoc);
        anchor.getLocationInWindow(anchorLoc);
        int anchorTop = anchorLoc[1] - contentLoc[1];
        int anchorBottom = anchorTop + anchor.getHeight();
        float anchorCenterX = (anchorLoc[0] - contentLoc[0]) + anchor.getWidth() * 0.5f;

        bubble.setPadding(padH, padV + arrowHeight, padH, padV);
        int widthSpec = View.MeasureSpec.makeMeasureSpec(maxBubbleWidth, View.MeasureSpec.AT_MOST);
        int heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        bubble.measure(widthSpec, heightSpec);

        int bubbleW = bubble.getMeasuredWidth();
        int bubbleH = bubble.getMeasuredHeight();
        int spaceBelow = safeBottom - anchorBottom;
        int spaceAbove = anchorTop - safeTop;
        boolean arrowOnTop = spaceBelow >= bubbleH + gapFromAnchor || spaceBelow >= spaceAbove;

        if (!arrowOnTop) {
            bubble.setPadding(padH, padV, padH, padV + arrowHeight);
            bubble.measure(widthSpec, heightSpec);
            bubbleW = bubble.getMeasuredWidth();
            bubbleH = bubble.getMeasuredHeight();
        }

        int minLeft = screenMargin;
        int maxLeft = Math.max(minLeft, contentFrame.getWidth() - screenMargin - bubbleW);
        int bubbleLeft = Math.round(Math.max(minLeft, Math.min(maxLeft, anchorCenterX - bubbleW * 0.5f)));

        int desiredTop = arrowOnTop
                ? (anchorBottom + gapFromAnchor)
                : (anchorTop - gapFromAnchor - bubbleH);
        int maxTop = Math.max(safeTop, safeBottom - bubbleH);
        int bubbleTop = Math.max(safeTop, Math.min(maxTop, desiredTop));

        float desiredTipX = anchorCenterX - bubbleLeft;
        float minTipX = inset + cornerRadius + arrowHalfWidth + ThemePaletteManager.dpToPx(activity, 2);
        float maxTipX = bubbleW - inset - cornerRadius - arrowHalfWidth - ThemePaletteManager.dpToPx(activity, 2);
        float clampedTipX = Math.max(minTipX, Math.min(maxTipX, desiredTipX));

        BubbleDrawable bgDrawable = new BubbleDrawable(
                bgColor,
                borderColor,
                shadowColor,
                cornerRadius,
                arrowHeight,
                arrowHalfWidth,
                inset,
                ThemePaletteManager.dpToPx(activity, 1),
                clampedTipX,
                arrowOnTop
        );
        bubble.setBackground(bgDrawable);

        FrameLayout.LayoutParams bubbleLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        bubbleLp.leftMargin = bubbleLeft;
        bubbleLp.topMargin = bubbleTop;
        scrim.addView(bubble, bubbleLp);

        contentFrame.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        activeScrimRef = new WeakReference<>(scrim);
        activeBubbleRef = new WeakReference<>(bubble);
        activeDismissing = false;

        bubble.setPivotX(clampedTipX);
        bubble.setPivotY(arrowOnTop ? inset : (bubbleH - inset));

        if (AnimUtils.areAnimationsEnabled(activity)) {
            bubble.setAlpha(0f);
            bubble.setScaleX(ENTER_START_SCALE);
            bubble.setScaleY(ENTER_START_SCALE);
            bubble.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(ENTER_ANIM_MS)
                    .setInterpolator(AnimUtils.DECELERATE)
                    .start();
        } else {
            bubble.setAlpha(1f);
            bubble.setScaleX(1f);
            bubble.setScaleY(1f);
        }
    }

    private static final class BubbleDrawable extends Drawable {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF arcRect = new RectF();
        private final float cornerRadius;
        private final float arrowHeight;
        private final float arrowHalfWidth;
        private final float inset;
        private final float tipX;
        private final boolean arrowOnTop;

        BubbleDrawable(
                int bgColor,
                int borderColor,
                int shadowColor,
                float cornerRadius,
                float arrowHeight,
                float arrowHalfWidth,
                float inset,
                float strokeWidth,
                float tipX,
                boolean arrowOnTop
        ) {
            this.cornerRadius = cornerRadius;
            this.arrowHeight = arrowHeight;
            this.arrowHalfWidth = arrowHalfWidth;
            this.inset = inset;
            this.tipX = tipX;
            this.arrowOnTop = arrowOnTop;

            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(bgColor);

            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(Math.max(1f, strokeWidth));
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            strokePaint.setColor(borderColor);

            shadowPaint.setStyle(Paint.Style.STROKE);
            shadowPaint.setStrokeWidth(Math.max(2f, strokeWidth * 2.5f));
            shadowPaint.setStrokeJoin(Paint.Join.ROUND);
            shadowPaint.setColor(shadowColor);
        }

        @Override
        protected void onBoundsChange(@NonNull Rect bounds) {
            super.onBoundsChange(bounds);
            rebuildPath(bounds.width(), bounds.height());
        }

        private void rebuildPath(int w, int h) {
            path.reset();
            if (w <= 0 || h <= 0) return;

            float left = inset;
            float right = w - inset;
            float top = arrowOnTop ? (inset + arrowHeight) : inset;
            float bottom = arrowOnTop ? (h - inset) : (h - inset - arrowHeight);
            float r = Math.min(cornerRadius, Math.min((right - left) * 0.5f, (bottom - top) * 0.5f));
            float clampedTipX = Math.max(left + r + arrowHalfWidth, Math.min(right - r - arrowHalfWidth, tipX));

            path.moveTo(left + r, top);
            if (arrowOnTop) {
                path.lineTo(clampedTipX - arrowHalfWidth, top);
                path.lineTo(clampedTipX, top - arrowHeight);
                path.lineTo(clampedTipX + arrowHalfWidth, top);
            }
            path.lineTo(right - r, top);
            arcRect.set(right - 2f * r, top, right, top + 2f * r);
            path.arcTo(arcRect, -90f, 90f, false);

            path.lineTo(right, bottom - r);
            arcRect.set(right - 2f * r, bottom - 2f * r, right, bottom);
            path.arcTo(arcRect, 0f, 90f, false);

            if (!arrowOnTop) {
                path.lineTo(clampedTipX + arrowHalfWidth, bottom);
                path.lineTo(clampedTipX, bottom + arrowHeight);
                path.lineTo(clampedTipX - arrowHalfWidth, bottom);
            }
            path.lineTo(left + r, bottom);
            arcRect.set(left, bottom - 2f * r, left + 2f * r, bottom);
            path.arcTo(arcRect, 90f, 90f, false);

            path.lineTo(left, top + r);
            arcRect.set(left, top, left + 2f * r, top + 2f * r);
            path.arcTo(arcRect, 180f, 90f, false);
            path.close();
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            canvas.drawPath(path, shadowPaint);
            canvas.drawPath(path, fillPaint);
            canvas.drawPath(path, strokePaint);
        }

        @Override
        public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            strokePaint.setAlpha(alpha);
            shadowPaint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            strokePaint.setColorFilter(colorFilter);
            shadowPaint.setColorFilter(colorFilter);
        }

        @Override
        @SuppressWarnings("deprecation")
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}