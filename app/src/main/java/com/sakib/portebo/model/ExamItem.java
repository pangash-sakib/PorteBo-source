package com.sakib.portebo.model;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class ExamItem {
    private final String id;
    private final String subject;
    private final String startDate;
    private final String startTime;
    private final String endDate;
    private final String endTime;
    private final boolean examMode;

    // Legacy 3-arg constructor kept for compatibility
    public ExamItem(String id, String subject, String date) {
        this(id, subject, date, "18:00", date, "22:00", true);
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
        this.id = id;
        this.subject = subject;
        this.startDate = startDate;
        this.startTime = startTime;
        this.endDate = endDate;
        this.endTime = endTime;
        this.examMode = examMode;
    }

    public String getId() { return id; }
    public String getSubject() { return subject; }
    public String getDate() { return endDate; }
    public String getStartDate() { return startDate; }
    public String getStartTime() { return startTime; }
    public String getEndDate() { return endDate; }
    public String getEndTime() { return endTime; }
    public boolean isExamMode() { return examMode; }

    public long getStartMillis() {
        return parseDateTime(startDate, startTime);
    }

    public long getEndMillis() {
        return parseDateTime(endDate, endTime);
    }

    private static long parseDateTime(String dateStr, String timeStr) {
        try {
            SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
            fmt.setLenient(false);
            Date parsed = fmt.parse((dateStr == null ? "" : dateStr.trim()) + " " + (timeStr == null ? "00:00" : timeStr.trim()));
            return parsed == null ? 0L : parsed.getTime();
        } catch (Exception ignored) {
            return 0L;
        }
    }
}