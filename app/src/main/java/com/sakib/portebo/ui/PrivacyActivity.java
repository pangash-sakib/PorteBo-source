package com.sakib.portebo.ui;

import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.sakib.portebo.AppConfig;
import com.sakib.portebo.R;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.update.UpdateManager;
import com.sakib.portebo.util.AnimUtils;
import com.sakib.portebo.util.BengaliDateFormat;

public class PrivacyActivity extends PaletteActivity {
    public static final String EXTRA_REQUIRE_CONSENT = "require_consent";
    private static final String STATE_REACHED_END = "privacy_reached_end";
    private static final long ENABLE_ANIM_MS = 180L;
    private static final long EXIT_ANIM_MS = 200L;
    private static final float DISABLED_ALPHA = 0.45f;

    private boolean requireConsent;
    private boolean hasReachedEnd;
    private boolean isClosing;

    private View rootView;
    private TextView backBtn;
    private ProgressBar readProgressBar;
    private ScrollView scrollView;
    private TextView scrollHintTv;
    private MaterialButton understandBtn;
    private ViewTreeObserver.OnGlobalLayoutListener scrollLayoutListener;

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_privacy);

        requireConsent = getIntent().getBooleanExtra(
                EXTRA_REQUIRE_CONSENT,
                !PrefsManager.isPrivacyAccepted(this)
        ) || !PrefsManager.isPrivacyAccepted(this);
        hasReachedEnd = !requireConsent || (state != null && state.getBoolean(STATE_REACHED_END, false));

        rootView = findViewById(R.id.privacyRoot);
        backBtn = findViewById(R.id.btnPrivacyBack);
        ImageView logoView = findViewById(R.id.ivPrivacyLogo);
        TextView versionPill = findViewById(R.id.tvPrivacyVersionPill);
        TextView contactTv = findViewById(R.id.tvPrivacyContact);
        TextView termsBody = findViewById(R.id.tvPrivacyTermsBody);
        readProgressBar = findViewById(R.id.pbPrivacyReadProgress);
        scrollView = findViewById(R.id.svPrivacyContent);
        scrollHintTv = findViewById(R.id.tvPrivacyScrollHint);
        understandBtn = findViewById(R.id.btnPrivacyUnderstand);

        ThemePaletteManager.applyLogo(logoView, 10);
        ThemePaletteManager.applyAccentText(versionPill);
        ThemePaletteManager.applyAccentBackground(understandBtn, 14);
        readProgressBar.setProgressTintList(ColorStateList.valueOf(ThemePaletteManager.resolvePrimaryColor(this)));

        String verDigits = BengaliDateFormat.digits(this, UpdateManager.getCurrentVersionName(this));
        versionPill.setText(getString(R.string.privacy_version_label, verDigits));
        contactTv.setText(getString(R.string.privacy_contact_label, AppConfig.FEEDBACK_EMAIL));
        termsBody.setText(getString(
                R.string.privacy_terms_body,
                AppConfig.FEEDBACK_EMAIL,
                "@" + AppConfig.INSTAGRAM_USERNAME
        ));

        backBtn.setVisibility(requireConsent ? View.GONE : View.VISIBLE);
        backBtn.setOnClickListener(v -> closeWithAnimation());

        readProgressBar.setVisibility(requireConsent ? View.VISIBLE : View.GONE);

        understandBtn.setText(requireConsent
                ? R.string.privacy_btn_understand
                : R.string.privacy_btn_close);
        understandBtn.setOnClickListener(v -> {
            if (isClosing) {
                return;
            }
            if (requireConsent) {
                if (!hasReachedEnd) {
                    return;
                }
                PrefsManager.setPrivacyAccepted(PrivacyActivity.this, true);
                setResult(RESULT_OK);
            }
            closeWithAnimation();
        });

        AnimUtils.attachPress(backBtn);
        AnimUtils.attachPress(understandBtn);

        applyConsentGateState(false);

        if (requireConsent) {
            scrollView.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) ->
                    updateScrollGate(true));
            scrollLayoutListener = () -> updateScrollGate(true);
            scrollView.getViewTreeObserver().addOnGlobalLayoutListener(scrollLayoutListener);
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (requireConsent && !PrefsManager.isPrivacyAccepted(PrivacyActivity.this)) {
                    moveTaskToBack(true);
                    return;
                }
                closeWithAnimation();
            }
        });
    }

    private void applyConsentGateState(boolean animate) {
        if (understandBtn == null || scrollHintTv == null) {
            return;
        }
        if (!requireConsent || hasReachedEnd) {
            understandBtn.setEnabled(true);
            understandBtn.setClickable(true);
            understandBtn.setFocusable(true);
            if (animate && AnimUtils.areAnimationsEnabled(this)) {
                understandBtn.animate().withEndAction(null).cancel();
                understandBtn.setScaleX(0.96f);
                understandBtn.setScaleY(0.96f);
                understandBtn.animate()
                        .alpha(1f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(ENABLE_ANIM_MS)
                        .setInterpolator(AnimUtils.OVERSHOOT_SMALL)
                        .start();
                if (scrollHintTv.getVisibility() == View.VISIBLE) {
                    scrollHintTv.animate().withEndAction(null).cancel();
                    scrollHintTv.animate()
                            .alpha(0f)
                            .setDuration(140L)
                            .withEndAction(() -> scrollHintTv.setVisibility(View.GONE))
                            .start();
                }
            } else {
                understandBtn.animate().withEndAction(null).cancel();
                understandBtn.setAlpha(1f);
                understandBtn.setScaleX(1f);
                understandBtn.setScaleY(1f);
                scrollHintTv.animate().withEndAction(null).cancel();
                scrollHintTv.setAlpha(1f);
                scrollHintTv.setVisibility(View.GONE);
            }
        } else {
            understandBtn.animate().withEndAction(null).cancel();
            understandBtn.setEnabled(false);
            understandBtn.setClickable(false);
            understandBtn.setFocusable(false);
            understandBtn.setAlpha(DISABLED_ALPHA);
            understandBtn.setScaleX(1f);
            understandBtn.setScaleY(1f);
            scrollHintTv.animate().withEndAction(null).cancel();
            scrollHintTv.setAlpha(1f);
            scrollHintTv.setVisibility(View.VISIBLE);
        }
    }

    private void updateScrollGate(boolean animateEnable) {
        if (!requireConsent || scrollView == null || scrollView.getChildCount() == 0) {
            return;
        }
        View content = scrollView.getChildAt(0);
        int viewportHeight = scrollView.getHeight() - scrollView.getPaddingTop() - scrollView.getPaddingBottom();
        int contentHeight = content.getHeight();
        if (viewportHeight <= 0 || contentHeight <= 0) {
            return;
        }
        int scrollY = Math.max(0, scrollView.getScrollY());
        int maxScroll = Math.max(0, contentHeight - viewportHeight);
        if (readProgressBar != null) {
            int maxProgress = readProgressBar.getMax();
            int progress = maxScroll == 0
                    ? maxProgress
                    : Math.max(0, Math.min(maxProgress, Math.round((scrollY * (float) maxProgress) / maxScroll)));
            readProgressBar.setProgress(progress);
        }
        int thresholdPx = Math.round(16f * getResources().getDisplayMetrics().density);
        boolean atEnd = (scrollY + viewportHeight) >= (contentHeight - thresholdPx);
        if (!hasReachedEnd && atEnd) {
            hasReachedEnd = true;
            applyConsentGateState(animateEnable);
        }
    }

    private void closeWithAnimation() {
        if (isClosing || isFinishing() || isDestroyed()) {
            return;
        }
        isClosing = true;
        if (!AnimUtils.areAnimationsEnabled(this) || rootView == null) {
            finish();
            applyCloseTransition(false);
            return;
        }
        float slidePx = getResources().getDisplayMetrics().density * 12f;
        rootView.animate().withEndAction(null).cancel();
        rootView.setPivotX(rootView.getWidth() * 0.5f);
        rootView.setPivotY(rootView.getHeight() * 0.5f);
        rootView.animate()
                .alpha(0f)
                .translationY(slidePx)
                .scaleX(0.97f)
                .scaleY(0.97f)
                .setDuration(EXIT_ANIM_MS)
                .setInterpolator(AnimUtils.ACCELERATE)
                .withEndAction(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        finish();
                        applyCloseTransition(true);
                    }
                })
                .start();
    }

    @SuppressWarnings("deprecation")
    private void applyCloseTransition(boolean animate) {
        int enter = 0;
        int exit = animate ? R.anim.dialog_exit_fade : 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, enter, exit);
        } else {
            overridePendingTransition(enter, exit);
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_REACHED_END, hasReachedEnd);
    }

    @Override
    protected void onDestroy() {
        if (rootView != null) {
            rootView.animate().withEndAction(null).cancel();
        }
        if (understandBtn != null) {
            understandBtn.animate().withEndAction(null).cancel();
        }
        if (backBtn != null) {
            backBtn.animate().withEndAction(null).cancel();
        }
        if (scrollHintTv != null) {
            scrollHintTv.animate().withEndAction(null).cancel();
        }
        if (scrollView != null && scrollLayoutListener != null) {
            ViewTreeObserver vto = scrollView.getViewTreeObserver();
            if (vto.isAlive()) {
                vto.removeOnGlobalLayoutListener(scrollLayoutListener);
            }
            scrollLayoutListener = null;
        }
        super.onDestroy();
    }
}