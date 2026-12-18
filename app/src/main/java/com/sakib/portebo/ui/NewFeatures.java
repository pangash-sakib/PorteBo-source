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

/**
 * Registry of features highlighted in the Home "New in this version" checklist card after an update.
 *
 * How to add a new entry:
 * 1. Pick a unique, stable {@code id} (snake_case, e.g. {@code "focus_timer"}). Never reuse or rename
 *    an id that has already shipped, because seen/checked state is persisted by id.
 * 2. Set {@code introducedIn} to the {@code versionCode} (from {@code app/build.gradle}) of the
 *    release where the feature first ships. An entry is shown only when the user updates from a
 *    version below {@code introducedIn} to a version at or above it.
 * 3. Add matching English and Bengali strings in {@code res/values/strings.xml} and
 *    {@code res/values-bn/strings.xml} for {@code titleRes} and {@code descRes}.
 * 4. Choose {@code targetScreen} ({@code HOME}, {@code ROUTINE}, or {@code SETTINGS}) so the row's
 *    "Open" button navigates to the right place.
 * 5. Optional state check: pass a {@link ChecklistItem.DoneCheck} as the 6th constructor argument
 *    (e.g. {@code PrefsManager::hasUsedEyeComfort}) to mark the item done based on real app state.
 *    If omitted ({@code null}), the item ticks automatically when the user opens its target screen.
 *
 * If an update range contains no entries here, Home shows the compact dismissible "Updated to vX"
 * card instead, linking to {@link NotificationsActivity} once per version.
 */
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