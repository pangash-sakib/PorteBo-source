package com.sakib.portebo.model;

import java.util.Calendar;
import java.util.TimeZone;

public class ExamItem {
    private final String id;
    private final String subject;
    private final String startDate;
    private final String startTime;
    private final String endDate;
    private final String endTime;
    private final boolean examMode;
    private final String timezoneId;

    // Legacy 3-arg constructor kept for compatibility
    public ExamItem(String id, String subject, String date) {
        this(id, subject, date, "18:00", date, "22:00", true, TimeZone.getDefault().getID());
    }

    public ExamItem(
            String id,
            String subject,
            String startDate,
            String startTime,
            String endDate,
            String endTime,
            boolean examMode
    ) {
        this(id, subject, startDate, startTime, endDate, endTime, examMode, TimeZone.getDefault().getID());
    }

    public ExamItem(
            String id,
            String subject,
            String startDate,
            String startTime,
            String endDate,
            String endTime,
            boolean examMode,
            String timezoneId
    ) {
        this.id = id;
        this.subject = subject;
        this.startDate = startDate;
        this.startTime = startTime;
        this.endDate = endDate;
        this.endTime = endTime;
        this.examMode = examMode;
        this.timezoneId = (timezoneId == null || timezoneId.trim().isEmpty())
                ? TimeZone.getDefault().getID()
                : timezoneId.trim();
    }

    public String getId() { return id; }
    public String getSubject() { return subject; }
    public String getDate() { return endDate; }
    public String getStartDate() { return startDate; }
    public String getStartTime() { return startTime; }
    public String getEndDate() { return endDate; }
    public String getEndTime() { return endTime; }
    public boolean isExamMode() { return examMode; }
    public String getTimezoneId() { return timezoneId; }

    public long getStartMillis() {
        return parseDateTime(startDate, startTime, timezoneId);
    }

    public long getEndMillis() {
        return parseDateTime(endDate, endTime, timezoneId);
    }

    private static long parseDateTime(String dateStr, String timeStr, String timezoneId) {
        try {
            String d = dateStr == null ? "" : dateStr.trim();
            String t = timeStr == null ? "00:00" : timeStr.trim();
            String[] dp = d.split("-");
            String[] tp = t.split(":");
            if (dp.length != 3 || tp.length != 2) return 0L;

            int year = Integer.parseInt(dp[0]);
            int month = Integer.parseInt(dp[1]);
            int day = Integer.parseInt(dp[2]);
            int hour = Integer.parseInt(tp[0]);
            int minute = Integer.parseInt(tp[1]);

            String tzId = (timezoneId == null || timezoneId.trim().isEmpty())
                    ? TimeZone.getDefault().getID()
                    : timezoneId.trim();
            Calendar cal = Calendar.getInstance(TimeZone.getTimeZone(tzId));
            cal.setLenient(false);
            cal.set(year, month - 1, day, hour, minute, 0);
            cal.set(Calendar.MILLISECOND, 0);
            return cal.getTimeInMillis();
        } catch (Exception ignored) {
            return 0L;
        }
    }
}