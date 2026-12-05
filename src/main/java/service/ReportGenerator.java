package service;

import model.Train;
import model.Station;
import model.TrainStop;
import model.ConflictRecord;

import java.io.IOException;

import java.nio.file.Path;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import java.util.List;

public class ReportGenerator {
    private static final DateTimeFormatter TIMESTAMP_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    private static final DateTimeFormatter READABLE_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    public Path generateMarkdownReport(String periodLabel, List<Station> stations,
                                       List<Train> trains, List<ConflictRecord> conflicts,
                                       Path outputDir) throws IOException {
        Files.createDirectories(outputDir);
        String fileName = "railway_report_" + sanitizePeriod(periodLabel) + "_"
                + LocalDateTime.now().format(TIMESTAMP_FORMAT) + ".md";
        Path reportPath = outputDir.resolve(fileName);

        int delayedTrainsCount = 0;
        int totalDestinationDelay = 0;
        for (Train train : trains) {
            int delay = train.getTotalDelayAtDestination();
            if (delay > 0) {
                delayedTrainsCount++;
                totalDestinationDelay += delay;
            }
        }
        double punctualityRate = trains.isEmpty()
                ? 100.0
                : ((trains.size() - delayedTrainsCount) * 100.0) / trains.size();

        StringBuilder md = new StringBuilder();
        md.append("# Railway Traffic Simulation Report\n\n");
        md.append("- **Generated at:** ").append(LocalDateTime.now().format(READABLE_DATE_FORMAT)).append("\n");
        md.append("- **Simulation date:** ").append(LocalDate.now()).append("\n");
        md.append("- **Scope:** ").append(periodLabel).append("\n\n");

        md.append("## 1. Summary Indicators\n\n");
        md.append("| Metric | Value |\n");
        md.append("| :--- | :--- |\n");
        md.append("| Total stations | ").append(stations.size()).append(" |\n");
        md.append("| Total active trains | ").append(trains.size()).append(" |\n");
        md.append("| Delayed trains | ").append(delayedTrainsCount).append(" |\n");
        md.append("| Punctuality rate | ").append(String.format("%.1f%%", punctualityRate)).append(" |\n");
        md.append("| Cumulative destination delay | ").append(totalDestinationDelay).append(" min |\n");
        md.append("| Resolved track conflicts | ").append(conflicts.size()).append(" |\n\n");

        md.append("## 2. Stations Capacity\n\n");
        md.append("| ID | Station Name | Total Tracks |\n");
        md.append("| :--- | :--- | :--- |\n");
        for (Station station : stations) {
            md.append("| ").append(station.getId())
                    .append(" | ").append(station.getName())
                    .append(" | ").append(station.getTotalTracks())
                    .append(" |\n");
        }
        md.append("\n");

        md.append("## 3. Trains & Schedules (Planned vs. Actual)\n\n");
        for (Train train : trains) {
            int destDelay = train.getTotalDelayAtDestination();
            String statusTag = destDelay > 0 ? "**DELAYED (+" + destDelay + " min)**" : "ON TIME";
            md.append("### Train ").append(train.getTrainCode()).append(" — ").append(statusTag).append("\n\n");
            md.append("| Stop # | Station | Planned Arr | Planned Dep | Actual Arr | Actual Dep | Delay |\n");
            md.append("| :--- | :--- | :--- | :--- | :--- | :--- | :--- |\n");

            int stopIndex = 1;
            for (TrainStop stop : train.getStops()) {
                md.append("| ").append(stopIndex++)
                        .append(" | ").append(stop.getStation().getName())
                        .append(" | ").append(formatTime(stop.getPlannedArrival()))
                        .append(" | ").append(formatTime(stop.getPlannedDeparture()))
                        .append(" | ").append(formatTime(stop.getActualArrival()))
                        .append(" | ").append(formatTime(stop.getActualDeparture()))
                        .append(" | +").append(stop.getAccumulatedDelayMinutes()).append(" min |\n");
            }
            md.append("\n");
        }

        md.append("## 4. Track Conflicts Log\n\n");
        if (conflicts.isEmpty()) {
            md.append("No track capacity conflicts recorded.\n");
        } else {
            md.append("| Conflict ID | Station ID | Train ID | User ID | Time | Extra Delay | Severity |\n");
            md.append("| :--- | :--- | :--- | :--- | :--- | :--- | :--- |\n");
            for (ConflictRecord conflict : conflicts) {
                String severity = conflict.isCritical(30) ? "**CRITICAL**" : "NORMAL";
                md.append("| ").append(conflict.getId())
                        .append(" | ").append(conflict.getStationId())
                        .append(" | ").append(conflict.getTrainId())
                        .append(" | ").append(conflict.getUserId())
                        .append(" | ").append(formatTime(conflict.getConflictTime()))
                        .append(" | +").append(conflict.getExtraDelayApplied()).append(" min")
                        .append(" | ").append(severity)
                        .append(" |\n");
            }
        }

        Files.writeString(reportPath, md.toString(), StandardCharsets.UTF_8);
        return reportPath;
    }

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