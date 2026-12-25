package com.sakib.portebo.model;

import android.content.Context;
import com.sakib.portebo.R;
import com.sakib.portebo.ui.LanguageManager;

public class AppItem {
    public enum Tier { WHITELIST, GREYLIST, BLACKLIST }

    private final String packageName;
    private final String name;
    private Tier tier;
    private int quotaSeconds;
    private int usedSeconds;
    private boolean isProtected;
    private boolean isMuted;
    private boolean userSet;

    public AppItem(String packageName, String name, Tier tier, int quotaSeconds, int usedSeconds, boolean isProtected) {
        this(packageName, name, tier, quotaSeconds, usedSeconds, isProtected, true);
    }

    public AppItem(String packageName, String name, Tier tier, int quotaSeconds, int usedSeconds, boolean isProtected, boolean userSet) {
        this.packageName = packageName;
        this.name = name;
        this.tier = tier;
        this.quotaSeconds = quotaSeconds > 0 ? quotaSeconds : 300;
        this.usedSeconds = usedSeconds;
        this.isProtected = isProtected;
        this.userSet = userSet;
    }

    public String getPackageName() { return packageName; }
    public String getName() { return name; }

    public String getRole(Context context) {
        if (context == null) return "";
        return LanguageManager.wrap(context).getString(
                isProtected ? R.string.app_role_system : R.string.app_role_study);
    }

    public Tier getTier() { return tier; }
    public void setTier(Tier tier) { this.tier = tier; }
    public int getQuotaSeconds() { return quotaSeconds; }
    public void setQuotaSeconds(int quotaSeconds) {
        this.quotaSeconds = Math.max(60, Math.min(10800, quotaSeconds));
        this.usedSeconds = Math.min(this.usedSeconds, this.quotaSeconds);
    }
    public int getUsedSeconds() { return usedSeconds; }
    public void setUsedSeconds(int usedSeconds) { this.usedSeconds = usedSeconds; }
    public boolean isProtected() { return isProtected; }
    public void setProtected(boolean isProtected) { this.isProtected = isProtected; }
    public boolean isMuted() { return isMuted; }
    public void setMuted(boolean muted) { this.isMuted = muted; }
    public boolean isUserSet() { return userSet; }
    public void setUserSet(boolean userSet) { this.userSet = userSet; }
}