package service;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

public class ReportGenerator {
    private static final DateTimeFormatter TIMESTAMP_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    private static final DateTimeFormatter READABLE_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    private String formatTime(LocalTime time) {
        return time == null ? "-" : time.format(TIME_FORMAT);
    }

    private String sanitizePeriod(String periodLabel) {
        if (periodLabel == null || periodLabel.isBlank()) {
            return "daily";
        }
        return periodLabel.trim().toLowerCase().replaceAll("[^a-z0-9]+", "_");
    }
}