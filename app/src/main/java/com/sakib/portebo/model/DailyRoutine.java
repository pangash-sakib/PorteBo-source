package com.sakib.portebo.model;

import java.util.TimeZone;

public final class DailyRoutine {
    private final boolean enabled;
    private final String startTime;
    private final String endTime;
    private final String timezoneId;

    public DailyRoutine(boolean enabled, String startTime, String endTime) {
        this(enabled, startTime, endTime, TimeZone.getDefault().getID());
    }

    public DailyRoutine(boolean enabled, String startTime, String endTime, String timezoneId) {
        this.enabled = enabled;
        this.startTime = startTime == null ? "18:00" : startTime;
        this.endTime = endTime == null ? "22:00" : endTime;
        this.timezoneId = (timezoneId == null || timezoneId.trim().isEmpty())
                ? TimeZone.getDefault().getID()
                : timezoneId.trim();
    }

    public boolean isEnabled() { return enabled; }

    public String getStartTime() { return startTime; }

    public String getEndTime() { return endTime; }

    public String getTimezoneId() { return timezoneId; }
}