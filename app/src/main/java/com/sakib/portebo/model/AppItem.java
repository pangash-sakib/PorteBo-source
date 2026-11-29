package com.sakib.portebo.model;

import android.content.Context;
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

    public AppItem(String packageName, String name, Tier tier, int quotaSeconds, int usedSeconds) {
        this(packageName, name, tier, quotaSeconds, usedSeconds, false);
    }

    public AppItem(String packageName, String name, Tier tier, int quotaSeconds, int usedSeconds, boolean isProtected) {
        this.packageName = packageName;
        this.name = name;
        this.tier = tier;
        this.quotaSeconds = quotaSeconds > 0 ? quotaSeconds : 300;
        this.usedSeconds = usedSeconds;
        this.isProtected = isProtected;
    }

    public String getPackageName() { return packageName; }
    public String getName() { return name; }
    public String getRole() { return isProtected ? "System app · Always open" : "Study-time app"; }
    public String getRole(Context context) {
        return isProtected
                ? LanguageManager.text(context, "System app · Always open", "System অ্যাপ · সবসময় খোলা")
                : LanguageManager.text(context, "Study-time app", "পড়ার সময়ের App");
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
}