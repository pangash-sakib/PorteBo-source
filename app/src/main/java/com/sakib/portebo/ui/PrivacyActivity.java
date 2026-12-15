package com.sakib.portebo.ui;

import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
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

    private boolean requireConsent;

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_privacy);

        requireConsent = getIntent().getBooleanExtra(
                EXTRA_REQUIRE_CONSENT,
                !PrefsManager.isPrivacyAccepted(this)
        );

        TextView backBtn = findViewById(R.id.btnPrivacyBack);
        ImageView logoView = findViewById(R.id.ivPrivacyLogo);
        TextView versionPill = findViewById(R.id.tvPrivacyVersionPill);
        TextView contactTv = findViewById(R.id.tvPrivacyContact);
        TextView termsBody = findViewById(R.id.tvPrivacyTermsBody);
        MaterialButton understandBtn = findViewById(R.id.btnPrivacyUnderstand);

        ThemePaletteManager.applyLogo(logoView, 10);
        ThemePaletteManager.applyAccentText(versionPill);
        ThemePaletteManager.applyAccentBackground(understandBtn, 14);

        String verDigits = BengaliDateFormat.digits(this, UpdateManager.getCurrentVersionName(this));
        versionPill.setText(getString(R.string.privacy_version_label, verDigits));
        contactTv.setText(getString(R.string.privacy_contact_label, AppConfig.FEEDBACK_EMAIL));
        termsBody.setText(getString(
                R.string.privacy_terms_body,
                AppConfig.FEEDBACK_EMAIL,
                "@" + AppConfig.INSTAGRAM_USERNAME
        ));

        backBtn.setVisibility(requireConsent ? View.GONE : View.VISIBLE);
        backBtn.setOnClickListener(v -> finishWithAnim());

        understandBtn.setText(requireConsent
                ? R.string.privacy_btn_understand
                : R.string.privacy_btn_close);
        understandBtn.setOnClickListener(v -> {
            PrefsManager.setPrivacyAccepted(PrivacyActivity.this, true);
            setResult(RESULT_OK);
            finishWithAnim();
        });

        AnimUtils.attachPress(backBtn, understandBtn);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (requireConsent && !PrefsManager.isPrivacyAccepted(PrivacyActivity.this)) {
                    setResult(RESULT_CANCELED);
                }
                finishWithAnim();
            }
        });
    }

    private void finishWithAnim() {
        finish();
        if (!AnimUtils.areAnimationsEnabled(this)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0);
            } else {
                overridePendingTransition(0, 0);
            }
        }
    }
}