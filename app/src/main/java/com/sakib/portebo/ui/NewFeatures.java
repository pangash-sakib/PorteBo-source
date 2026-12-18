package com.sakib.portebo.ui;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import com.sakib.portebo.R;
import com.sakib.portebo.data.PrefsManager;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class NewFeatures {
    public enum TargetScreen {
        HOME,
        ROUTINE,
        SETTINGS
    }

    public static final class FeatureEntry {
        @NonNull public final String id;
        public final long introducedIn;
        @StringRes public final int titleRes;
        @StringRes public final int descRes;
        @NonNull public final TargetScreen targetScreen;
        @Nullable public final ChecklistItem.DoneCheck stateCheck;

        public FeatureEntry(
                @NonNull String id,
                long introducedIn,
                @StringRes int titleRes,
                @StringRes int descRes,
                @NonNull TargetScreen targetScreen
        ) {
            this(id, introducedIn, titleRes, descRes, targetScreen, null);
        }

        public FeatureEntry(
                @NonNull String id,
                long introducedIn,
                @StringRes int titleRes,
                @StringRes int descRes,
                @NonNull TargetScreen targetScreen,
                @Nullable ChecklistItem.DoneCheck stateCheck
        ) {
            this.id = id;
            this.introducedIn = introducedIn;
            this.titleRes = titleRes;
            this.descRes = descRes;
            this.targetScreen = targetScreen;
            this.stateCheck = stateCheck;
        }

        public boolean isDone(@NonNull Context context) {
            if (stateCheck != null) {
                return stateCheck.isDone(context);
            }
            return PrefsManager.isNewFeatureChecked(context, id);
        }
    }

    private static final List<FeatureEntry> ENTRIES = Collections.unmodifiableList(Arrays.asList(
            new FeatureEntry(
                    "eye_comfort",
                    41L,
                    R.string.new_feat_eye_comfort_title,
                    R.string.new_feat_eye_comfort_desc,
                    TargetScreen.SETTINGS,
                    PrefsManager::hasUsedEyeComfort
            ),
            new FeatureEntry(
                    "scheduled_lockdown",
                    41L,
                    R.string.new_feat_scheduled_lockdown_title,
                    R.string.new_feat_scheduled_lockdown_desc,
                    TargetScreen.ROUTINE,
                    PrefsManager::hasScheduledLockdown
            ),
            new FeatureEntry(
                    "doomscroll_cooldown",
                    41L,
                    R.string.new_feat_doomscroll_cooldown_title,
                    R.string.new_feat_doomscroll_cooldown_desc,
                    TargetScreen.HOME
            ),
            new FeatureEntry(
                    "lockdown_warning_notif",
                    42L,
                    R.string.new_feat_lockdown_warning_title,
                    R.string.new_feat_lockdown_warning_desc,
                    TargetScreen.ROUTINE
            ),
            new FeatureEntry(
                    "swipe_delete_undo",
                    42L,
                    R.string.new_feat_swipe_undo_title,
                    R.string.new_feat_swipe_undo_desc,
                    TargetScreen.ROUTINE
            ),
            new FeatureEntry(
                    "privacy_and_terms",
                    42L,
                    R.string.new_feat_privacy_terms_title,
                    R.string.new_feat_privacy_terms_desc,
                    TargetScreen.SETTINGS
            )
    ));

    private NewFeatures() {
    }

    @NonNull
    public static List<FeatureEntry> getForRange(long previousVersionCode, long currentVersionCode) {
        if (previousVersionCode <= 0L || currentVersionCode <= previousVersionCode) {
            return Collections.emptyList();
        }
        List<FeatureEntry> matched = new ArrayList<>();
        for (FeatureEntry entry : ENTRIES) {
            if (entry.introducedIn > previousVersionCode && entry.introducedIn <= currentVersionCode) {
                matched.add(entry);
            }
        }
        return matched;
    }
}