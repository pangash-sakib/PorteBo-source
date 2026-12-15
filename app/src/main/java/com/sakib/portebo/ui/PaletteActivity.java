package com.sakib.portebo.ui;

import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import com.sakib.portebo.data.PrefsManager;
import com.sakib.portebo.util.ToastHost;

public abstract class PaletteActivity extends AppCompatActivity {
    protected int getPaletteThemeStyle() {
        return ThemePaletteManager.getSelectedThemeStyle(this);
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LanguageManager.wrap(newBase));
    }

    @Override
    protected void onCreate(@Nullable Bundle state) {
        setTheme(getPaletteThemeStyle());
        super.onCreate(state);
        PrefsManager.init(this);
        getWindow().setBackgroundDrawable(new ColorDrawable(ThemePaletteManager.resolveAppBackgroundColor(this)));
    }

    @Override
    protected void onResume() {
        super.onResume();
        ThemePaletteManager.applyEyeComfortOverlay(this);
    }

    @Override
    protected void onDestroy() {
        ToastHost.detach(this);
        super.onDestroy();
    }
}