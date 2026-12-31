package com.sakib.portebo.util;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import com.sakib.portebo.R;
import com.sakib.portebo.ui.LanguageManager;
import com.sakib.portebo.ui.ThemeColors;
import com.sakib.portebo.ui.ThemePaletteManager;

public final class AppToast {
    public enum Type {
        SUCCESS,
        ERROR,
        WARNING,
        INFO
    }

    public interface Handle {
        void dismiss();
    }

    private static final long DURATION_DEFAULT_MS = 3000L;
    private static final long DURATION_ACTION_MS = 4500L;
    private static final double MIN_CONTRAST = 4.5;
    private static final int CORNER_RADIUS_DP = 20;
    private static final int SHADOW_ALPHA = 102; // ~40%
    private static final int PAPER_CARD_LEFT = 0xFF222120;
    private static final int PAPER_CARD_RIGHT = 0xFF2B2927;
    private static final int PAPER_TEXT_PRIMARY = 0xFFF5F3F0;
    private static final int DARK_CARD_LEFT = 0xFF1A2230;
    private static final int DARK_CARD_RIGHT = 0xFF242E3F;

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final Handle NO_OP_HANDLE = () -> {};

    private AppToast() { }

    @NonNull
    public static Handle success(@Nullable Activity activity, @Nullable String message) {
        return success(activity, defaultTitle(activity, Type.SUCCESS), message);
    }

    @NonNull
    public static Handle success(@Nullable View anchor, @Nullable String message) {
        return success(anchor, anchor != null ? defaultTitle(anchor.getContext(), Type.SUCCESS) : null, message);
    }

    @NonNull
    public static Handle success(@Nullable Activity activity, @Nullable String title, @Nullable String message) {
        return show(Type.SUCCESS, activity, title, message, null, null);
    }

    @NonNull
    public static Handle success(@Nullable View anchor, @Nullable String title, @Nullable String message) {
        return show(Type.SUCCESS, anchor, title, message, null, null);
    }

    @NonNull
    public static Handle success(@Nullable Context context, @Nullable String title, @Nullable String message) {
        return showContext(Type.SUCCESS, context, title, message);
    }

    @NonNull
    public static Handle success(
            @Nullable Activity activity,
            @Nullable String title,
            @Nullable String message,
            @Nullable String actionLabel,
            @Nullable Runnable action
    ) {
        return show(Type.SUCCESS, activity, title, message, actionLabel, action);
    }

    @NonNull
    public static Handle success(
            @Nullable View anchor,
            @Nullable String title,
            @Nullable String message,
            @Nullable String actionLabel,
            @Nullable Runnable action
    ) {
        return show(Type.SUCCESS, anchor, title, message, actionLabel, action);
    }

    @NonNull
    public static Handle error(@Nullable Activity activity, @Nullable String message) {
        return error(activity, defaultTitle(activity, Type.ERROR), message);
    }

    @NonNull
    public static Handle error(@Nullable View anchor, @Nullable String message) {
        return error(anchor, anchor != null ? defaultTitle(anchor.getContext(), Type.ERROR) : null, message);
    }

    @NonNull
    public static Handle error(@Nullable Activity activity, @Nullable String title, @Nullable String message) {
        return show(Type.ERROR, activity, title, message, null, null);
    }

    @NonNull
    public static Handle error(@Nullable View anchor, @Nullable String title, @Nullable String message) {
        return show(Type.ERROR, anchor, title, message, null, null);
    }

    @NonNull
    public static Handle error(@Nullable Context context, @Nullable String title, @Nullable String message) {
        return showContext(Type.ERROR, context, title, message);
    }

    @NonNull
    public static Handle error(
            @Nullable Activity activity,
            @Nullable String title,
            @Nullable String message,
            @Nullable String actionLabel,
            @Nullable Runnable action
    ) {
        return show(Type.ERROR, activity, title, message, actionLabel, action);
    }

    @NonNull
    public static Handle error(
            @Nullable View anchor,
            @Nullable String title,
            @Nullable String message,
            @Nullable String actionLabel,
            @Nullable Runnable action
    ) {
        return show(Type.ERROR, anchor, title, message, actionLabel, action);
    }

    @NonNull
    public static Handle warning(@Nullable Activity activity, @Nullable String message) {
        return warning(activity, defaultTitle(activity, Type.WARNING), message);
    }

    @NonNull
    public static Handle warning(@Nullable View anchor, @Nullable String message) {
        return warning(anchor, anchor != null ? defaultTitle(anchor.getContext(), Type.WARNING) : null, message);
    }

    @NonNull
    public static Handle warning(@Nullable Activity activity, @Nullable String title, @Nullable String message) {
        return show(Type.WARNING, activity, title, message, null, null);
    }

    @NonNull
    public static Handle warning(@Nullable View anchor, @Nullable String title, @Nullable String message) {
        return show(Type.WARNING, anchor, title, message, null, null);
    }

    @NonNull
    public static Handle warning(@Nullable Context context, @Nullable String title, @Nullable String message) {
        return showContext(Type.WARNING, context, title, message);
    }

    @NonNull
    public static Handle warning(
            @Nullable Activity activity,
            @Nullable String title,
            @Nullable String message,
            @Nullable String actionLabel,
            @Nullable Runnable action
    ) {
        return show(Type.WARNING, activity, title, message, actionLabel, action);
    }

    @NonNull
    public static Handle warning(
            @Nullable View anchor,
            @Nullable String title,
            @Nullable String message,
            @Nullable String actionLabel,
            @Nullable Runnable action
    ) {
        return show(Type.WARNING, anchor, title, message, actionLabel, action);
    }

    @NonNull
    public static Handle info(@Nullable Activity activity, @Nullable String message) {
        return info(activity, defaultTitle(activity, Type.INFO), message);
    }

    @NonNull
    public static Handle info(@Nullable View anchor, @Nullable String message) {
        return info(anchor, anchor != null ? defaultTitle(anchor.getContext(), Type.INFO) : null, message);
    }

    @NonNull
    public static Handle info(@Nullable Activity activity, @Nullable String title, @Nullable String message) {
        return show(Type.INFO, activity, title, message, null, null);
    }

    @NonNull
    public static Handle info(@Nullable View anchor, @Nullable String title, @Nullable String message) {
        return show(Type.INFO, anchor, title, message, null, null);
    }

    @NonNull
    public static Handle info(@Nullable Context context, @Nullable String title, @Nullable String message) {
        return showContext(Type.INFO, context, title, message);
    }

    @NonNull
    public static Handle info(
            @Nullable Activity activity,
            @Nullable String title,
            @Nullable String message,
            @Nullable String actionLabel,
            @Nullable Runnable action
    ) {
        return show(Type.INFO, activity, title, message, actionLabel, action);
    }

    @NonNull
    public static Handle info(
            @Nullable View anchor,
            @Nullable String title,
            @Nullable String message,
            @Nullable String actionLabel,
            @Nullable Runnable action
    ) {
        return show(Type.INFO, anchor, title, message, actionLabel, action);
    }

    @Nullable
    public static String defaultTitle(@Nullable Context context, @NonNull Type type) {
        if (context == null) return null;
        Context localized = LanguageManager.wrap(context);
        switch (type) {
            case SUCCESS: return localized.getString(R.string.toast_title_success);
            case ERROR: return localized.getString(R.string.toast_title_error);
            case WARNING: return localized.getString(R.string.toast_title_warning);
            case INFO:
            default:
                return localized.getString(R.string.toast_title_info);
        }
    }

    @NonNull
    private static Handle showContext(
            @NonNull Type type,
            @Nullable Context context,
            @Nullable String title,
            @Nullable String message
    ) {
        if (context == null || TextUtils.isEmpty(message)) {
            return NO_OP_HANDLE;
        }
        Activity activity = unwrapActivity(context);
        if (activity != null) {
            return show(type, activity, title, message, null, null);
        }
        Context localized = LanguageManager.wrap(context.getApplicationContext() != null
                ? context.getApplicationContext() : context);
        Runnable showFallback = () -> Toast.makeText(localized, message, Toast.LENGTH_SHORT).show();
        if (Looper.myLooper() == Looper.getMainLooper()) {
            showFallback.run();
        } else {
            MAIN_HANDLER.post(showFallback);
        }
        return NO_OP_HANDLE;
    }

    @NonNull
    private static Handle show(
            @NonNull Type type,
            @Nullable View anchor,
            @Nullable String title,
            @Nullable String message,
            @Nullable String actionLabel,
            @Nullable Runnable action
    ) {
        if (anchor == null) return NO_OP_HANDLE;
        Activity activity = unwrapActivity(anchor.getContext());
        if (activity == null) {
            return showContext(type, anchor.getContext(), title, message);
        }
        return show(type, activity, title, message, actionLabel, action);
    }

    @NonNull
    private static Handle show(
            @NonNull Type type,
            @Nullable Activity activity,
            @Nullable String title,
            @Nullable String message,
            @Nullable String actionLabel,
            @Nullable Runnable action
    ) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || TextUtils.isEmpty(message)) {
            return NO_OP_HANDLE;
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            final MutableHandle deferredHandle = new MutableHandle();
            MAIN_HANDLER.post(() -> deferredHandle.setTarget(
                    showOnMainThread(type, activity, title, message, actionLabel, action)
            ));
            return deferredHandle;
        }
        return showOnMainThread(type, activity, title, message, actionLabel, action);
    }

    @NonNull
    private static Handle showOnMainThread(
            @NonNull Type type,
            @NonNull Activity activity,
            @Nullable String title,
            @NonNull String message,
            @Nullable String actionLabel,
            @Nullable Runnable action
    ) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return NO_OP_HANDLE;
        }
        ToastHost host = ToastHost.getOrCreate(activity);
        if (host == null) {
            return NO_OP_HANDLE;
        }

        Context ctx = host.getContext();
        PaletteSpec palette = resolvePalette(ctx, type);

        View card = LayoutInflater.from(ctx).inflate(R.layout.view_app_toast, host, false);
        View fallbackStrip = card.findViewById(R.id.toastFallbackAccentStrip);
        FrameLayout badgeHalo = card.findViewById(R.id.toastBadgeHalo);
        FrameLayout badgeDisc = card.findViewById(R.id.toastBadgeDisc);
        SuccessTickView tickView = card.findViewById(R.id.toastSuccessTick);
        TextView tvTitle = card.findViewById(R.id.tvToastTitle);
        TextView tvMessage = card.findViewById(R.id.tvToastMessage);
        TextView btnAction = card.findViewById(R.id.btnToastAction);
        ImageView btnDismiss = card.findViewById(R.id.btnToastDismiss);
        View timerStrip = card.findViewById(R.id.toastTimerStrip);

        int cornerRadiusPx = ThemePaletteManager.dpToPx(ctx, CORNER_RADIUS_DP);
        GradientDrawable cardBg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{palette.cardLeftColor, palette.cardRightColor}
        );
        cardBg.setShape(GradientDrawable.RECTANGLE);
        cardBg.setCornerRadius(cornerRadiusPx);
        if (palette.cardBorderColor != 0) {
            cardBg.setStroke(ThemePaletteManager.dpToPx(ctx, 1), palette.cardBorderColor);
        }
        card.setBackground(cardBg);
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), cornerRadiusPx);
            }
        });
        card.setClipToOutline(true);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            int shadowColor = ColorUtils.setAlphaComponent(palette.glowColor, SHADOW_ALPHA);
            card.setOutlineSpotShadowColor(shadowColor);
            card.setOutlineAmbientShadowColor(shadowColor);
        }

        if (palette.darkCardFallback) {
            fallbackStrip.setVisibility(View.VISIBLE);
            fallbackStrip.setBackgroundColor(palette.accentStripColor);
        } else {
            fallbackStrip.setVisibility(View.GONE);
        }

        GradientDrawable haloBg = new GradientDrawable();
        haloBg.setShape(GradientDrawable.OVAL);
        haloBg.setColor(palette.badgeHaloColor);
        badgeHalo.setBackground(haloBg);

        GradientDrawable discBg = new GradientDrawable();
        discBg.setShape(GradientDrawable.OVAL);
        discBg.setColor(Color.WHITE);
        badgeDisc.setBackground(discBg);

        ToastHost.GlyphController glyphController;
        if (type == Type.SUCCESS) {
            tickView.setVisibility(View.VISIBLE);
            tickView.setCircleVisible(false);
            tickView.setColor(palette.glyphDarkHue);
            glyphController = new ToastHost.GlyphController() {
                @Override public void reset() { tickView.reset(); }
                @Override public void play() { tickView.play(); }
                @Override public void showCompleted() { tickView.showCompleted(); }
                @Override public void cancel() { tickView.reset(); }
            };
        } else {
            tickView.setVisibility(View.GONE);
            StatusGlyphView statusGlyph = new StatusGlyphView(ctx, type, palette.glyphDarkHue);
            int glyphSize = ThemePaletteManager.dpToPx(ctx, 20);
            FrameLayout.LayoutParams glyphLp = new FrameLayout.LayoutParams(glyphSize, glyphSize);
            glyphLp.gravity = android.view.Gravity.CENTER;
            badgeDisc.addView(statusGlyph, glyphLp);
            glyphController = new ToastHost.GlyphController() {
                @Override public void reset() { statusGlyph.reset(); }
                @Override public void play() { statusGlyph.play(); }
                @Override public void showCompleted() { statusGlyph.showCompleted(); }
                @Override public void cancel() { statusGlyph.cancel(); }
            };
        }

        boolean hasTitle = !TextUtils.isEmpty(title);
        if (hasTitle) {
            tvTitle.setVisibility(View.VISIBLE);
            tvTitle.setText(title);
            tvTitle.setTextColor(palette.titleColor);
            tvMessage.setText(message);
            tvMessage.setTextColor(palette.messageColor);
            tvMessage.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            ((ViewGroup.MarginLayoutParams) tvMessage.getLayoutParams()).topMargin = ThemePaletteManager.dpToPx(ctx, 2);
        } else {
            tvTitle.setVisibility(View.GONE);
            tvMessage.setText(message);
            tvMessage.setTextColor(palette.titleColor);
            tvMessage.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            ((ViewGroup.MarginLayoutParams) tvMessage.getLayoutParams()).topMargin = 0;
        }

        boolean hasAction = !TextUtils.isEmpty(actionLabel) && action != null;
        if (hasAction) {
            btnAction.setVisibility(View.VISIBLE);
            btnAction.setText(actionLabel);
            btnAction.setTextColor(palette.titleColor);
            GradientDrawable actionBg = new GradientDrawable();
            actionBg.setShape(GradientDrawable.RECTANGLE);
            actionBg.setCornerRadius(ThemePaletteManager.dpToPx(ctx, 12));
            actionBg.setColor(ColorUtils.setAlphaComponent(palette.titleColor, 44));
            btnAction.setBackground(actionBg);
        } else {
            btnAction.setVisibility(View.GONE);
        }

        btnDismiss.setImageDrawable(new CloseGlyphDrawable(ctx, palette.titleColor));
        View contentRow = card.findViewById(R.id.toastContentRow);
        if (contentRow != null) {
            contentRow.post(() -> {
                Rect r = new Rect();
                btnDismiss.getHitRect(r);
                int pad = ThemePaletteManager.dpToPx(ctx, 12);
                r.top -= pad;
                r.bottom += pad;
                r.left -= pad;
                r.right += pad;
                contentRow.setTouchDelegate(new android.view.TouchDelegate(r, btnDismiss));
            });
        }

        timerStrip.setBackgroundColor(palette.timerStripColor);

        long visibleMs = hasAction ? DURATION_ACTION_MS : DURATION_DEFAULT_MS;
        ToastHost.Entry entry = host.enqueue(card, badgeHalo, timerStrip, glyphController, visibleMs, ToastHost.TOAST_POSITION);

        if (hasAction) {
            btnAction.setOnClickListener(v -> {
                if (!entry.dismissed) {
                    host.dismissEntry(entry, true, false, 0f);
                    action.run();
                }
            });
        }
        btnDismiss.setOnClickListener(v -> host.dismissEntry(entry, true, false, 0f));

        attachTouchAndSwipe(host, entry, card);

        String announcement = hasTitle ? (title + ". " + message) : message;
        card.setContentDescription(announcement);
        card.post(() -> {
            if (card.isAttachedToWindow()) {
                card.announceForAccessibility(announcement);
            }
        });

        return entry;
    }

    @SuppressLint("ClickableViewAccessibility")
    private static void attachTouchAndSwipe(ToastHost host, ToastHost.Entry entry, View card) {
        final int touchSlop = ViewConfiguration.get(host.getContext()).getScaledTouchSlop();
        final int minFlingVel = ViewConfiguration.get(host.getContext()).getScaledMinimumFlingVelocity() * 4;

        card.setOnTouchListener(new View.OnTouchListener() {
            private float downRawX;
            private float downRawY;
            private float startTranslationX;
            @Nullable private VelocityTracker velocityTracker;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (entry.dismissed) return false;
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = event.getRawX();
                        downRawY = event.getRawY();
                        startTranslationX = v.getTranslationX();
                        entry.swipeDragging = false;
                        if (entry.snapAnim != null) {
                            entry.snapAnim.cancel();
                            entry.snapAnim = null;
                        }
                        entry.pauseTimer();
                        if (velocityTracker != null) {
                            velocityTracker.recycle();
                        }
                        velocityTracker = VelocityTracker.obtain();
                        velocityTracker.addMovement(event);
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        if (velocityTracker != null) {
                            velocityTracker.addMovement(event);
                        }
                        float dx = event.getRawX() - downRawX;
                        float dy = event.getRawY() - downRawY;
                        if (!entry.swipeDragging && Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy)) {
                            entry.swipeDragging = true;
                            if (v.getParent() != null) {
                                v.getParent().requestDisallowInterceptTouchEvent(true);
                            }
                        }
                        if (entry.swipeDragging) {
                            float tx = startTranslationX + dx;
                            v.setTranslationX(tx);
                            int width = Math.max(v.getWidth(), 1);
                            float fadeRange = width * 0.7f;
                            float frac = Math.min(1f, Math.abs(tx) / fadeRange);
                            v.setAlpha(Math.max(0.15f, entry.targetAlpha() * (1f - frac * 0.85f)));
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        float vx = 0f;
                        if (velocityTracker != null) {
                            velocityTracker.addMovement(event);
                            velocityTracker.computeCurrentVelocity(1000);
                            vx = velocityTracker.getXVelocity();
                            velocityTracker.recycle();
                            velocityTracker = null;
                        }
                        if (entry.swipeDragging) {
                            entry.swipeDragging = false;
                            if (v.getParent() != null) {
                                v.getParent().requestDisallowInterceptTouchEvent(false);
                            }
                            float tx = v.getTranslationX();
                            int width = Math.max(v.getWidth(), 1);
                            if (event.getActionMasked() == MotionEvent.ACTION_UP
                                    && (Math.abs(tx) > width * 0.35f || Math.abs(vx) > minFlingVel)) {
                                float dir = tx != 0f ? tx : vx;
                                host.dismissEntry(entry, true, true, dir);
                            } else {
                                snapBack(host, entry, v);
                                entry.resumeTimer();
                            }
                        } else {
                            entry.resumeTimer();
                        }
                        return true;

                    default:
                        return false;
                }
            }
        });
    }

    private static void snapBack(ToastHost host, ToastHost.Entry entry, View v) {
        if (entry.snapAnim != null) {
            entry.snapAnim.cancel();
            entry.snapAnim = null;
        }
        float targetAlpha = entry.targetAlpha();
        if (!AnimUtils.areAnimationsEnabled(host.getContext())) {
            v.setTranslationX(0f);
            v.setAlpha(targetAlpha);
            return;
        }
        AnimatorSet set = new AnimatorSet();
        set.playTogether(
                ObjectAnimator.ofFloat(v, View.TRANSLATION_X, v.getTranslationX(), 0f),
                ObjectAnimator.ofFloat(v, View.ALPHA, v.getAlpha(), targetAlpha)
        );
        set.setDuration(180L);
        set.setInterpolator(AnimUtils.DECELERATE);
        set.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (entry.snapAnim == animation) {
                    entry.snapAnim = null;
                }
            }
        });
        entry.snapAnim = set;
        set.start();
    }

    @NonNull
    private static PaletteSpec resolvePalette(Context context, Type type) {
        int baseHue;
        switch (type) {
            case ERROR:
                baseHue = ThemePaletteManager.resolveColorForTheme(
                        context,
                        ContextCompat.getColor(context, R.color.tier_blacklist)
                );
                break;
            case WARNING:
                baseHue = ThemePaletteManager.resolveColorForTheme(
                        context,
                        ContextCompat.getColor(context, R.color.tier_greylist)
                );
                break;
            case SUCCESS:
            case INFO:
            default:
                baseHue = ThemePaletteManager.resolvePrimaryColor(context);
                break;
        }

        boolean isDark = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        boolean darkPaper = isDark && ThemePaletteManager.isEyeComfortEnabled(context);
        boolean paletteMode = ThemePaletteManager.isPaletteActive(context) && !darkPaper;
        boolean usePaletteAccent = paletteMode && (type == Type.SUCCESS || type == Type.INFO);
        int textPrimary = usePaletteAccent
                ? ThemePaletteManager.resolveAccentOnFillColor(context)
                : (darkPaper ? PAPER_TEXT_PRIMARY : Color.WHITE);
        boolean darkInk = ColorUtils.calculateLuminance(textPrimary) < 0.5;
        int defaultHaloColor = ColorUtils.setAlphaComponent(Color.WHITE, 51);

        float[] hsl = new float[3];
        ColorUtils.colorToHSL(baseHue, hsl);
        float hue = hsl[0];
        float sat = hsl[1];
        float origL = hsl[2];

        // If base hue is essentially pale grey/white, go directly to dark card fallback
        boolean nearNeutralLight = sat < 0.08f && origL > 0.70f;
        float floorL = Math.min(origL, 0.20f);
        float minAllowedL = Math.max(floorL, origL - 0.30f);

        int resolvedLeft = baseHue;
        int resolvedRight = baseHue;
        boolean passed = false;

        if (!nearNeutralLight) {
            float curL = origL;
            float[] tmp = new float[]{hue, sat, curL};
            for (int i = 0; i < 40; i++) {
                float leftL = Math.max(0f, curL * 0.88f);
                float rightL = Math.min(1f, curL > 0.25f ? curL * 1.06f : curL + 0.02f);

                tmp[2] = leftL;
                int leftColor = ColorUtils.HSLToColor(tmp);
                tmp[2] = rightL;
                int rightColor = ColorUtils.HSLToColor(tmp);

                int effectiveMsgOnRight = ColorUtils.compositeColors(
                        ColorUtils.setAlphaComponent(textPrimary, 230),
                        rightColor
                );
                if (ColorUtils.calculateContrast(textPrimary, rightColor) >= MIN_CONTRAST
                        && ColorUtils.calculateContrast(effectiveMsgOnRight, rightColor) >= MIN_CONTRAST) {
                    resolvedLeft = leftColor;
                    resolvedRight = rightColor;
                    passed = true;
                    break;
                }
                if (darkInk) {
                    if (curL >= 0.94f) {
                        break;
                    }
                    curL = Math.min(0.95f, curL + 0.02f);
                } else {
                    if (curL <= minAllowedL + 0.001f) {
                        break;
                    }
                    curL = Math.max(minAllowedL, curL - 0.02f);
                }
            }
        }

        int glyphDarkHue = computeDarkHueOnWhite(baseHue);
        int msgColor = ColorUtils.setAlphaComponent(textPrimary, 230);

        if (passed) {
            int timerColor = ColorUtils.blendARGB(resolvedRight, usePaletteAccent ? textPrimary : Color.WHITE, 0.72f);
            int cardBorder = (usePaletteAccent && ThemePaletteManager.isPaletteAccentLowContrast(context))
                    ? ThemePaletteManager.resolveAccentTextColor(context)
                    : 0;
            int haloColor = usePaletteAccent
                    ? ColorUtils.setAlphaComponent(textPrimary, 51)
                    : defaultHaloColor;
            return new PaletteSpec(
                    false,
                    resolvedLeft,
                    resolvedRight,
                    textPrimary,
                    msgColor,
                    glyphDarkHue,
                    timerColor,
                    baseHue,
                    resolvedLeft,
                    cardBorder,
                    haloColor
            );
        }

        if (paletteMode) {
            int fbLeft = ThemeColors.get(context, R.color.bg_card_subtle);
            int fbRight = ThemeColors.get(context, R.color.bg_card_elevated);
            int fbText = ThemeColors.get(context, R.color.text_primary);
            int fbMsg = ColorUtils.setAlphaComponent(fbText, 230);
            int fbBorder = ThemeColors.get(context, R.color.border_card);
            int stripHue = ColorUtils.calculateContrast(baseHue, fbRight) >= 3.0
                    ? baseHue
                    : ((type == Type.SUCCESS || type == Type.INFO)
                            ? ThemePaletteManager.resolveAccentTextColor(context)
                            : ColorUtils.blendARGB(baseHue, fbText, 0.35f));
            return new PaletteSpec(
                    true,
                    fbLeft,
                    fbRight,
                    fbText,
                    fbMsg,
                    glyphDarkHue,
                    stripHue,
                    stripHue,
                    stripHue,
                    fbBorder,
                    ColorUtils.setAlphaComponent(fbText, 51)
            );
        }

        int darkLeft = darkPaper ? PAPER_CARD_LEFT : DARK_CARD_LEFT;
        int darkRight = darkPaper ? PAPER_CARD_RIGHT : DARK_CARD_RIGHT;
        int stripHue = ColorUtils.calculateContrast(baseHue, darkRight) >= 3.0
                ? baseHue
                : ColorUtils.blendARGB(baseHue, Color.WHITE, 0.35f);
        return new PaletteSpec(
                true,
                darkLeft,
                darkRight,
                textPrimary,
                msgColor,
                glyphDarkHue,
                stripHue,
                stripHue,
                stripHue,
                0,
                defaultHaloColor
        );
    }

    @ColorInt
    private static int computeDarkHueOnWhite(@ColorInt int baseHue) {
        float[] hsl = new float[3];
        ColorUtils.colorToHSL(baseHue, hsl);
        if (hsl[1] < 0.08f && hsl[2] > 0.70f) {
            return 0xFF334155;
        }
        float curL = Math.min(hsl[2], 0.38f);
        for (int i = 0; i < 20; i++) {
            hsl[2] = curL;
            int candidate = ColorUtils.HSLToColor(hsl);
            if (ColorUtils.calculateContrast(candidate, Color.WHITE) >= MIN_CONTRAST) {
                return candidate;
            }
            if (curL <= 0.14f) {
                return candidate;
            }
            curL = Math.max(0.14f, curL - 0.03f);
        }
        return 0xFF1E293B;
    }

    @Nullable
    private static Activity unwrapActivity(@Nullable Context context) {
        Context cur = context;
        int depth = 0;
        while (cur instanceof ContextWrapper && depth < 12) {
            if (cur instanceof Activity) {
                Activity a = (Activity) cur;
                return (a.isFinishing() || a.isDestroyed()) ? null : a;
            }
            cur = ((ContextWrapper) cur).getBaseContext();
            depth++;
        }
        return cur instanceof Activity ? (Activity) cur : null;
    }

    private static final class MutableHandle implements Handle {
        @Nullable private volatile Handle target;
        private volatile boolean pendingDismiss = false;

        void setTarget(@NonNull Handle target) {
            this.target = target;
            if (pendingDismiss) {
                target.dismiss();
            }
        }

        @Override
        public void dismiss() {
            pendingDismiss = true;
            Handle h = target;
            if (h != null) {
                h.dismiss();
            }
        }
    }

    private static final class PaletteSpec {
        final boolean darkCardFallback;
        final int cardLeftColor;
        final int cardRightColor;
        final int titleColor;
        final int messageColor;
        final int glyphDarkHue;
        final int timerStripColor;
        final int accentStripColor;
        final int glowColor;
        final int cardBorderColor;
        final int badgeHaloColor;

        PaletteSpec(
                boolean darkCardFallback,
                int cardLeftColor,
                int cardRightColor,
                int titleColor,
                int messageColor,
                int glyphDarkHue,
                int timerStripColor,
                int accentStripColor,
                int glowColor,
                int cardBorderColor,
                int badgeHaloColor
        ) {
            this.darkCardFallback = darkCardFallback;
            this.cardLeftColor = cardLeftColor;
            this.cardRightColor = cardRightColor;
            this.titleColor = titleColor;
            this.messageColor = messageColor;
            this.glyphDarkHue = glyphDarkHue;
            this.timerStripColor = timerStripColor;
            this.accentStripColor = accentStripColor;
            this.glowColor = glowColor;
            this.cardBorderColor = cardBorderColor;
            this.badgeHaloColor = badgeHaloColor;
        }
    }

    private static final class CloseGlyphDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int sizePx;

        CloseGlyphDrawable(Context context, @ColorInt int color) {
            float d = context.getResources().getDisplayMetrics().density;
            this.sizePx = Math.round(16f * d);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(Math.max(2f, 1.9f * d));
            paint.setColor(color);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            float inset = Math.min(b.width(), b.height()) * 0.22f;
            canvas.drawLine(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset, paint);
            canvas.drawLine(b.right - inset, b.top + inset, b.left + inset, b.bottom - inset, paint);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(@Nullable ColorFilter colorFilter) { paint.setColorFilter(colorFilter); invalidateSelf(); }
        @Override public int getIntrinsicWidth() { return sizePx; }
        @Override public int getIntrinsicHeight() { return sizePx; }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final class StatusGlyphView extends View {
        private static final long DRAW_DURATION_MS = 220L;

        private final Type type;
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final Path pathPrimary = new Path();
        private final Path pathSecondary = new Path();
        private final Path segmentPath = new Path();
        private final PathMeasure measurePrimary = new PathMeasure();
        private final PathMeasure measureSecondary = new PathMeasure();

        private float lengthPrimary = 0f;
        private float lengthSecondary = 0f;
        private float dotCx = 0f;
        private float dotCy = 0f;
        private float dotRadius = 0f;
        private float progress = 0f;
        @Nullable private ValueAnimator animator;

        StatusGlyphView(Context context, Type type, @ColorInt int color) {
            super(context);
            this.type = type;
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            strokePaint.setColor(color);
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(color);
        }

        void play() {
            cancel();
            if (!AnimUtils.areAnimationsEnabled(getContext())) {
                showCompleted();
                return;
            }
            progress = 0f;
            invalidate();
            ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(DRAW_DURATION_MS);
            anim.setInterpolator(AnimUtils.DECELERATE);
            anim.addUpdateListener(a -> {
                progress = (float) a.getAnimatedValue();
                invalidate();
            });
            anim.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (animator == animation) {
                        animator = null;
                    }
                    progress = 1f;
                    invalidate();
                }
            });
            animator = anim;
            anim.start();
        }

        void showCompleted() {
            cancel();
            progress = 1f;
            invalidate();
        }

        void reset() {
            cancel();
            progress = 0f;
            invalidate();
        }

        void cancel() {
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            int size = Math.min(w, h);
            float cx = w * 0.5f;
            float cy = h * 0.5f;
            float d = getResources().getDisplayMetrics().density;
            float stroke = Math.max(1.8f * d, size * 0.11f);
            strokePaint.setStrokeWidth(stroke);

            pathPrimary.reset();
            pathSecondary.reset();
            dotRadius = 0f;

            float r = (size - stroke) * 0.42f;
            if (type == Type.ERROR) {
                float arm = r * 0.72f;
                pathPrimary.moveTo(cx - arm, cy - arm);
                pathPrimary.lineTo(cx + arm, cy + arm);
                pathSecondary.moveTo(cx + arm, cy - arm);
                pathSecondary.lineTo(cx - arm, cy + arm);
            } else if (type == Type.WARNING) {
                float topY = cy - r * 0.84f;
                float botY = cy + r * 0.76f;
                float halfW = r * 0.92f;
                pathPrimary.moveTo(cx, topY);
                pathPrimary.lineTo(cx + halfW, botY);
                pathPrimary.lineTo(cx - halfW, botY);
                pathPrimary.close();

                pathSecondary.moveTo(cx, cy - r * 0.25f);
                pathSecondary.lineTo(cx, cy + r * 0.18f);
                dotCx = cx;
                dotCy = cy + r * 0.46f;
                dotRadius = Math.max(1.1f * d, stroke * 0.55f);
            } else {
                // INFO "i"
                pathPrimary.moveTo(cx, cy - r * 0.15f);
                pathPrimary.lineTo(cx, cy + r * 0.65f);
                dotCx = cx;
                dotCy = cy - r * 0.56f;
                dotRadius = Math.max(1.2f * d, stroke * 0.58f);
            }

            measurePrimary.setPath(pathPrimary, false);
            lengthPrimary = measurePrimary.getLength();
            measureSecondary.setPath(pathSecondary, false);
            lengthSecondary = measureSecondary.getLength();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (progress <= 0f) return;

            if (type == Type.ERROR) {
                float p1 = Math.min(1f, progress / 0.5f);
                if (p1 > 0f && lengthPrimary > 0f) {
                    segmentPath.reset();
                    measurePrimary.getSegment(0f, lengthPrimary * p1, segmentPath, true);
                    canvas.drawPath(segmentPath, strokePaint);
                }
                if (progress > 0.5f && lengthSecondary > 0f) {
                    float p2 = Math.min(1f, (progress - 0.5f) / 0.5f);
                    segmentPath.reset();
                    measureSecondary.getSegment(0f, lengthSecondary * p2, segmentPath, true);
                    canvas.drawPath(segmentPath, strokePaint);
                }
            } else if (type == Type.WARNING) {
                float p1 = Math.min(1f, progress / 0.68f);
                if (p1 > 0f && lengthPrimary > 0f) {
                    segmentPath.reset();
                    measurePrimary.getSegment(0f, lengthPrimary * p1, segmentPath, true);
                    canvas.drawPath(segmentPath, strokePaint);
                }
                if (progress > 0.62f) {
                    float p2 = Math.min(1f, (progress - 0.62f) / 0.25f);
                    if (lengthSecondary > 0f) {
                        segmentPath.reset();
                        measureSecondary.getSegment(0f, lengthSecondary * p2, segmentPath, true);
                        canvas.drawPath(segmentPath, strokePaint);
                    }
                }
                if (progress > 0.84f && dotRadius > 0f) {
                    float pDot = Math.min(1f, (progress - 0.84f) / 0.16f);
                    canvas.drawCircle(dotCx, dotCy, dotRadius * pDot, fillPaint);
                }
            } else {
                float p1 = Math.min(1f, progress / 0.72f);
                if (p1 > 0f && lengthPrimary > 0f) {
                    segmentPath.reset();
                    measurePrimary.getSegment(0f, lengthPrimary * p1, segmentPath, true);
                    canvas.drawPath(segmentPath, strokePaint);
                }
                if (progress > 0.70f && dotRadius > 0f) {
                    float pDot = Math.min(1f, (progress - 0.70f) / 0.30f);
                    canvas.drawCircle(dotCx, dotCy, dotRadius * pDot, fillPaint);
                }
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            cancel();
            super.onDetachedFromWindow();
        }
    }
}