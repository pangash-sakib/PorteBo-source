package com.sakib.portebo.util;

import android.os.Build;
import android.view.HapticFeedbackConstants;
import android.view.View;
import androidx.annotation.Nullable;
import com.sakib.portebo.data.PrefsManager;

public final class Haptics {
    private Haptics() {
    }

    public static void tap(@Nullable View view) {
        perform(view, HapticFeedbackConstants.KEYBOARD_TAP);
    }

    public static void clockTick(@Nullable View view) {
        perform(view, HapticFeedbackConstants.CLOCK_TICK);
    }

    public static void confirm(@Nullable View view) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            perform(view, HapticFeedbackConstants.CONFIRM);
        } else {
            perform(view, HapticFeedbackConstants.KEYBOARD_TAP);
        }
    }

    public static void reject(@Nullable View view) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            perform(view, HapticFeedbackConstants.REJECT);
        }
    }

    private static void perform(@Nullable View view, int feedbackConstant) {
        if (view == null) return;
        PrefsManager.init(view.getContext());
        if (!PrefsManager.isHapticsEnabled()) return;
        int flags = HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            flags |= getLegacyIgnoreGlobalFlag();
        }
        if (view.performHapticFeedback(feedbackConstant, flags)) {
            return;
        }
        if (feedbackConstant != HapticFeedbackConstants.KEYBOARD_TAP
                && view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, flags)) {
            return;
        }
        if (feedbackConstant != HapticFeedbackConstants.VIRTUAL_KEY) {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY, flags);
        }
    }

    @SuppressWarnings("deprecation")
    private static int getLegacyIgnoreGlobalFlag() {
        return HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING;
    }
}