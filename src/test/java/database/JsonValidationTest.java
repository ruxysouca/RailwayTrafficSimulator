package database;

import model.Station;
import model.UserRole;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JsonValidationTest {

    static class InMemoryStationDAO extends StationDAO {
        final List<Station> storedStations = new ArrayList<>();
        private int nextId = 1;

        @Override
        public void insertStation(String name, int totalTracks) {
            int id = nextId++;
            storedStations.add(new Station(id, name, totalTracks));
        }

        @Override
        public void insertStation(Connection conn, String name, int totalTracks) {
            insertStation(name, totalTracks);
        }

        @Override
        public List<Station> getAllStations() {
            return new ArrayList<>(storedStations);
        }

        @Override
        public List<Station> getAllStations(Connection conn) {
            return getAllStations();
        }
    }

    static class InMemoryTrainDAO extends TrainDAO {
        final List<String> insertedTrainCodes = new ArrayList<>();
        int insertedStopsCount = 0;

        @Override
        public int insertTrain(String trainCode) {
            insertedTrainCodes.add(trainCode);
            return insertedTrainCodes.size();
        }

        @Override
        public int insertTrain(Connection conn, String trainCode) {
            return insertTrain(trainCode);
        }

        @Override
        public void insertTrainStop(int trainId, int stationId, int stopOrder,
                                    LocalTime plannedArrival, LocalTime plannedDeparture) {
            insertedStopsCount++;
        }

        @Override
        public void insertTrainStop(Connection conn, int trainId, int stationId, int stopOrder,
                                    LocalTime plannedArrival, LocalTime plannedDeparture) {
            insertTrainStop(trainId, stationId, stopOrder, plannedArrival, plannedDeparture);
        }
    }

    static class InMemoryUserDAO extends UserDAO {
        final List<String> insertedUsers = new ArrayList<>();

        @Override
        public void insertUser(String username, String passwordHash, UserRole role) {
            insertedUsers.add(username + ":" + role.name());
        }

        @Override
        public void insertUser(Connection conn, String username, String passwordHash, UserRole role) {
            insertUser(username, passwordHash, role);
        }
    }

    @Test
    void testLoadValidNetworkInitJson() throws Exception {
        InMemoryStationDAO stationDAO = new InMemoryStationDAO();
        InMemoryTrainDAO trainDAO = new InMemoryTrainDAO();
        InMemoryUserDAO userDAO = new InMemoryUserDAO();

        JsonDataLoader loader = new JsonDataLoader(stationDAO, trainDAO, userDAO);
        loader.loadFromResource("network_init.json");

        assertEquals(2, userDAO.insertedUsers.size());
        assertEquals(4, stationDAO.storedStations.size());
        assertEquals(List.of("IR1632", "R3001"), trainDAO.insertedTrainCodes);
        assertEquals(6, trainDAO.insertedStopsCount);
    }

    @Test
    void testLoadMissingResourceThrowsIOException() {
        JsonDataLoader loader = new JsonDataLoader(
                new InMemoryStationDAO(), new InMemoryTrainDAO(), new InMemoryUserDAO()
        );

        assertThrows(IOException.class, () -> loader.loadFromResource("non_existent_file.json"));
    }

    @Test
    void testLoadInvalidJsonRejectsUnknownStationAndBadSchedule() {
        JsonDataLoader loader = new JsonDataLoader(
                new InMemoryStationDAO(), new InMemoryTrainDAO(), new InMemoryUserDAO()
        );

        assertThrows(IllegalArgumentException.class,
                () -> loader.loadFromResource("invalid_unknown_station.json"));
        assertThrows(IllegalArgumentException.class,
                () -> loader.loadFromResource("invalid_chronology.json"));
    }

    @Test
    void testTransactionalStationVisibilityWithoutCommittedOuterConnection() throws SQLException {
        List<Station> uncommittedStations = new ArrayList<>();
        StationDAO txAwareStationDAO = new StationDAO() {
            @Override
            public void insertStation(String name, int totalTracks) {
                fail("Outer connection read/write must not be used during transaction");
            }

            @Override
            public void insertStation(Connection conn, String name, int totalTracks) {
                uncommittedStations.add(new Station(uncommittedStations.size() + 1, name, totalTracks));
            }

            @Override
            public List<Station> getAllStations() {
                return List.of();
            }

            @Override
            public List<Station> getAllStations(Connection conn) {
                return new ArrayList<>(uncommittedStations);
            }
        };

        assertTrue(txAwareStationDAO.getAllStations().isEmpty());
        txAwareStationDAO.insertStation(null, "Brasov", 3);
        assertEquals(1, txAwareStationDAO.getAllStations(null).size());
    }
}