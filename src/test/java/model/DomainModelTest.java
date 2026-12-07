package model;

import org.junit.jupiter.api.Test;

import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.*;

class DomainModelTest {

    @Test
    void testActualTimesCalculationAndDelayPropagation() {
        Station brasov = new Station(1, "Brasov", 4);
        Station predeal = new Station(2, "Predeal", 2);
        Station ploiesti = new Station(3, "Ploiesti", 3);

        Train train = new Train(10, "IR1632");
        TrainStop stop1 = new TrainStop(brasov, null, LocalTime.of(10, 0));
        TrainStop stop2 = new TrainStop(predeal, LocalTime.of(10, 30), LocalTime.of(10, 35));
        TrainStop stop3 = new TrainStop(ploiesti, LocalTime.of(11, 45), null);

        train.addStop(stop1);
        train.addStop(stop2);
        train.addStop(stop3);

        assertTrue(stop1.isOrigin());
        assertFalse(stop1.isDestination());
        assertTrue(stop3.isDestination());

        train.propagateDelay(2, 20);

        assertEquals(0, stop1.getAccumulatedDelayMinutes());
        assertEquals(LocalTime.of(10, 0), stop1.getActualDeparture());

        assertEquals(20, stop2.getAccumulatedDelayMinutes());
        assertEquals(LocalTime.of(10, 50), stop2.getActualArrival());
        assertEquals(LocalTime.of(10, 55), stop2.getActualDeparture());

        assertEquals(20, stop3.getAccumulatedDelayMinutes());
        assertEquals(LocalTime.of(12, 5), stop3.getActualArrival());
        assertEquals(20, train.getTotalDelayAtDestination());
    }

    @Test
    void testExceedsDayBoundaryCornerCase() {
        Station station = new Station(1, "Bucuresti Nord", 8);
        TrainStop lateStop = new TrainStop(station, LocalTime.of(23, 40), null);

        assertFalse(lateStop.exceedsDayBoundary());

        lateStop.addDelay(19);
        assertFalse(lateStop.exceedsDayBoundary());

        lateStop.addDelay(1);
        assertTrue(lateStop.exceedsDayBoundary());
    }

    @Test
    void testStationCapacityAndTrackOccupation() {
        Station predeal = new Station(2, "Predeal", 1);
        Station brasov = new Station(1, "Brasov", 4);

        Train train1 = new Train(1, "IR101");
        train1.addStop(new TrainStop(brasov, null, LocalTime.of(12, 0)));
        train1.addStop(new TrainStop(predeal, LocalTime.of(12, 30), LocalTime.of(12, 40)));

        LocalTime checkTime = LocalTime.of(12, 35);
        assertTrue(predeal.occupiesTrackAt(train1, checkTime));
        assertTrue(predeal.hasAvailableCapacity(0));
        assertFalse(predeal.hasAvailableCapacity(1));
    }

    @Test
    void testUserAuthenticationAndRolePermissions() {
        User admin = new User(1, "admin", User.hashPassword("secret123"), UserRole.ADMIN);
        User operator = new User(2, "op1", User.hashPassword("pass123"), UserRole.OPERATOR);

        assertTrue(admin.verifyPassword("secret123"));
        assertFalse(admin.verifyPassword("wrong"));
        assertTrue(admin.canModifySchedules());

        assertTrue(operator.verifyPassword("pass123"));
        assertFalse(operator.canModifySchedules());
    }

    @Test
    void testConflictRecordCriticalThreshold() {
        ConflictRecord minor = new ConflictRecord(1, 2, 10, 1, LocalTime.of(14, 15), 15);
        ConflictRecord critical = new ConflictRecord(2, 2, 11, 1, LocalTime.of(15, 0), 45);

        assertFalse(minor.isCritical(30));
        assertTrue(critical.isCritical(30));
        assertTrue(critical.toLogMessage().contains("Conflict #2"));
    }

    @Test
    void testTrainUnknownStationAndBoundaryTimes() {
        Station brasov = new Station(1, "Brasov", 2);
        Station sinaia = new Station(2, "Sinaia", 2);

        Train train = new Train(5, "R3001");
        train.addStop(new TrainStop(brasov, null, LocalTime.of(8, 0)));
        train.addStop(new TrainStop(sinaia, LocalTime.of(9, 15), null));

        train.propagateDelay(99, 30);
        assertEquals(0, train.getTotalDelayAtDestination());

        assertTrue(brasov.occupiesTrackAt(train, LocalTime.of(8, 0)));
        assertFalse(brasov.occupiesTrackAt(train, LocalTime.of(8, 1)));

        assertTrue(sinaia.occupiesTrackAt(train, LocalTime.of(9, 15)));
        assertFalse(sinaia.occupiesTrackAt(train, LocalTime.of(9, 14)));
    }
}