package service;

import model.ConflictRecord;
import model.Station;
import model.Train;
import model.TrainStop;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReportGeneratorTest {

    @TempDir
    Path tempDir;

    @Test
    void testGenerateMarkdownReportWithDelaysAndConflicts() throws IOException {
        Station brasov = new Station(1, "Brasov", 4);
        Station predeal = new Station(2, "Predeal", 1);

        Train train1 = new Train(10, "IR1632");
        train1.addStop(new TrainStop(brasov, null, LocalTime.of(10, 0)));
        train1.addStop(new TrainStop(predeal, LocalTime.of(10, 30), null));
        train1.propagateDelay(1, 15);

        Train train2 = new Train(11, "R3002");
        train2.addStop(new TrainStop(brasov, null, LocalTime.of(11, 0)));
        train2.addStop(new TrainStop(predeal, LocalTime.of(11, 40), null));

        ConflictRecord conflict = new ConflictRecord(1, 2, 10, 1, LocalTime.of(10, 45), 35);

        ReportGenerator generator = new ReportGenerator();
        Path reportPath = generator.generateMarkdownReport(
                "DAILY",
                List.of(brasov, predeal),
                List.of(train1, train2),
                List.of(conflict),
                tempDir
        );

        assertTrue(Files.exists(reportPath));
        assertTrue(reportPath.getFileName().toString().startsWith("railway_report_daily_"));
        assertTrue(reportPath.getFileName().toString().endsWith(".md"));

        String content = Files.readString(reportPath);
        assertTrue(content.contains("# Railway Traffic Simulation Report"));
        assertTrue(content.contains("IR1632"));
        assertTrue(content.contains("R3002"));
        assertTrue(content.contains("**DELAYED (+15 min)**"));
        assertTrue(content.contains("ON TIME"));
        assertTrue(content.contains("50.0%"));
        assertTrue(content.contains("**CRITICAL**"));
    }

    @Test
    void testGenerateMarkdownReportEmptyNetwork() throws IOException {
        ReportGenerator generator = new ReportGenerator();
        Path reportPath = generator.generateMarkdownReport(
                "WEEKLY",
                List.of(),
                List.of(),
                List.of(),
                tempDir
        );

        assertTrue(Files.exists(reportPath));
        String content = Files.readString(reportPath);
        assertTrue(content.contains("100.0%"));
        assertTrue(content.contains("No track capacity conflicts recorded."));
    }

    @Test
    void testGenerateMarkdownReportDefaultPeriodAndNormalConflict() throws IOException {
        Station station = new Station(1, "Sinaia", 2);
        ConflictRecord normalConflict = new ConflictRecord(5, 1, 20, 2, LocalTime.of(16, 10), 15);

        ReportGenerator generator = new ReportGenerator();
        Path reportPath = generator.generateMarkdownReport(
                "",
                List.of(station),
                List.of(),
                List.of(normalConflict),
                tempDir
        );

        assertTrue(Files.exists(reportPath));
        assertTrue(reportPath.getFileName().toString().startsWith("railway_report_daily_"));
        String content = Files.readString(reportPath);
        assertTrue(content.contains("NORMAL"));
        assertFalse(content.contains("**CRITICAL**"));
    }
}