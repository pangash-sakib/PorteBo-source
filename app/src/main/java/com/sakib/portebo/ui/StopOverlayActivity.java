package com.sakib.portebo.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.TextView;
import com.google.android.material.button.MaterialButton;
import com.sakib.portebo.R;
import com.sakib.portebo.util.AnimUtils;

public class StopOverlayActivity extends PaletteActivity {

    @Override
    protected int getPaletteThemeStyle() {
        return ThemePaletteManager.getSelectedFullscreenThemeStyle(this);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(
                WindowManager.LayoutParams.FLAG_FULLSCREEN
                        | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                        | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                        | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        );
        setContentView(R.layout.overlay_stop_screen);
        TextView title = findViewById(R.id.tvOverlayBlockTitle);
        TextView boxTitle = findViewById(R.id.tvOverlayBlockBoxTitle);
        TextView desc = findViewById(R.id.tvOverlayBlockDesc);
        MaterialButton closeBtn = findViewById(R.id.btnCloseBlockedApp);
        title.setText(LanguageManager.text(this, "Stop — this app is now closed", "থামো — এই App এখন বন্ধ"));
        boxTitle.setText(LanguageManager.text(this, "Lockdown is running", "Lockdown চলছে"));
        desc.setText(LanguageManager.text(this, "This app cannot be used during lockdown.", "Lockdown চলাকালীন এই App ওপেন করা যাবে না।"));
        closeBtn.setText(LanguageManager.text(this, "Close", "বন্ধ করো"));
        ThemePaletteManager.applyAccentBackground(closeBtn, 14);
        AnimUtils.attachPress(closeBtn);
        closeBtn.setOnClickListener(v -> closeToHome());
    }

    private void closeToHome() {
        try {
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(home);
        } catch (Exception ignored) { }
        finish();
    }
}