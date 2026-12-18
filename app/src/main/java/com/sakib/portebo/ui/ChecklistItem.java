package com.sakib.portebo.ui;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

public final class ChecklistItem {
    public interface DoneCheck {
        boolean isDone(@NonNull Context context);
    }

    @NonNull public final String id;
    @StringRes public final int textRes;
    @Nullable public final CharSequence text;
    @StringRes public final int subtextRes;
    @Nullable public final CharSequence subtext;
    @StringRes public final int infoTitleRes;
    @StringRes public final int infoBodyRes;
    @Nullable public final Runnable onOpen;
    @NonNull private final DoneCheck doneCheck;

    public ChecklistItem(
            @NonNull String id,
            @NonNull CharSequence text,
            @Nullable Runnable onOpen,
            @NonNull DoneCheck doneCheck
    ) {
        this.id = id;
        this.textRes = 0;
        this.text = text;
        this.subtextRes = 0;
        this.subtext = null;
        this.infoTitleRes = 0;
        this.infoBodyRes = 0;
        this.onOpen = onOpen;
        this.doneCheck = doneCheck;
    }

    public ChecklistItem(
            @NonNull String id,
            @StringRes int textRes,
            @Nullable Runnable onOpen,
            @NonNull DoneCheck doneCheck
    ) {
        this(id, textRes, 0, 0, 0, onOpen, doneCheck);
    }

    public ChecklistItem(
            @NonNull String id,
            @StringRes int textRes,
            @StringRes int subtextRes,
            @StringRes int infoTitleRes,
            @StringRes int infoBodyRes,
            @Nullable Runnable onOpen,
            @NonNull DoneCheck doneCheck
    ) {
        this.id = id;
        this.textRes = textRes;
        this.text = null;
        this.subtextRes = subtextRes;
        this.subtext = null;
        this.infoTitleRes = infoTitleRes;
        this.infoBodyRes = infoBodyRes;
        this.onOpen = onOpen;
        this.doneCheck = doneCheck;
    }

    public boolean isDone(@NonNull Context context) {
        return doneCheck.isDone(context);
    }

    @NonNull
    public CharSequence getText(@NonNull Context context) {
        if (text != null) return text;
        return textRes != 0 ? context.getString(textRes) : "";
    }

    @Nullable
    public CharSequence getSubtext(@NonNull Context context) {
        if (subtext != null) return subtext;
        return subtextRes != 0 ? context.getString(subtextRes) : null;
    }

    public boolean hasInfoPopover() {
        return infoTitleRes != 0 && infoBodyRes != 0;
    }
}