package server;

import database.ConflictDAO;
import database.StationDAO;
import database.TrainDAO;
import database.UserDAO;
import model.ConflictRecord;
import model.Station;
import model.Train;
import model.TrainStop;
import model.User;
import model.UserRole;
import org.junit.jupiter.api.Test;
import service.AuthService;
import service.RailwayService;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.sql.SQLException;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

class ClientServerProtocolTest {

    static class FakeStationDAO extends StationDAO {
        private final List<Station> stations = new ArrayList<>();
        private int nextId = 1;

        @Override
        public void insertStation(String name, int totalTracks) {
            stations.add(new Station(nextId++, name, totalTracks));
        }

        @Override
        public List<Station> getAllStations() {
            return new ArrayList<>(stations);
        }

        @Override
        public boolean updateStationTracks(int stationId, int newTotalTracks) {
            if (newTotalTracks <= 0) {
                return false;
            }
            for (int i = 0; i < stations.size(); i++) {
                Station s = stations.get(i);
                if (s.getId() == stationId) {
                    stations.set(i, new Station(s.getId(), s.getName(), newTotalTracks));
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean deleteStation(int stationId) {
            return stations.removeIf(s -> s.getId() == stationId);
        }
    }

    static class FakeTrainDAO extends TrainDAO {
        private final Map<Integer, String> trainCodes = new HashMap<>();
        private final Map<Integer, List<TrainStop>> trainStops = new HashMap<>();
        private int nextId = 1;
        boolean failOnUpdate = false;

        @Override
        public int insertTrain(String trainCode) {
            int id = nextId++;
            trainCodes.put(id, trainCode);
            trainStops.put(id, new ArrayList<>());
            return id;
        }

        @Override
        public void insertTrainStop(int trainId, int stationId, int stopOrder,
                                    LocalTime plannedArrival, LocalTime plannedDeparture) {
            trainStops.get(trainId).add(
                    new TrainStop(new Station(stationId, "S" + stationId, 1), plannedArrival, plannedDeparture)
            );
        }

        @Override
        public boolean updateTrainSchedule(String trainCode, List<TrainStop> stops) {
            Integer foundId = null;
            for (Map.Entry<Integer, String> entry : trainCodes.entrySet()) {
                if (entry.getValue().equalsIgnoreCase(trainCode)) {
                    foundId = entry.getKey();
                    break;
                }
            }
            if (foundId == null) {
                return false;
            }
            trainStops.put(foundId, new ArrayList<>(stops));
            return true;
        }

        @Override
        public List<Train> getAllTrains(List<Station> stations) {
            List<Train> result = new ArrayList<>();
            for (Map.Entry<Integer, String> entry : trainCodes.entrySet()) {
                Train t = new Train(entry.getKey(), entry.getValue());
                for (TrainStop rawStop : trainStops.get(entry.getKey())) {
                    Station realStation = stations.stream()
                            .filter(s -> s.getId() == rawStop.getStation().getId())
                            .findFirst()
                            .orElse(rawStop.getStation());
                    TrainStop stop = new TrainStop(realStation, rawStop.getPlannedArrival(), rawStop.getPlannedDeparture());
                    if (rawStop.getAccumulatedDelayMinutes() > 0) {
                        stop.addDelay(rawStop.getAccumulatedDelayMinutes());
                    }
                    t.addStop(stop);
                }
                result.add(t);
            }
            return result;
        }

        @Override
        public void updateTrainStopDelays(Train train) throws SQLException {
            if (failOnUpdate) {
                throw new SQLException("Simulated database write failure");
            }
            trainStops.put(train.getId(), new ArrayList<>(train.getStops()));
        }

        @Override
        public boolean deleteTrain(String trainCode) {
            Integer foundId = null;
            for (Map.Entry<Integer, String> entry : trainCodes.entrySet()) {
                if (entry.getValue().equalsIgnoreCase(trainCode)) {
                    foundId = entry.getKey();
                    break;
                }
            }
            if (foundId == null) {
                return false;
            }
            trainCodes.remove(foundId);
            trainStops.remove(foundId);
            return true;
        }
    }

    static class FakeConflictDAO extends ConflictDAO {
        private final List<ConflictRecord> conflicts = new ArrayList<>();
        private int nextId = 1;

        @Override
        public int insertConflict(int stationId, int trainId, int userId,
                                  LocalTime conflictTime, int extraDelayApplied) {
            int id = nextId++;
            conflicts.add(new ConflictRecord(id, stationId, trainId, userId, conflictTime, extraDelayApplied));
            return id;
        }

        @Override
        public List<ConflictRecord> getAllConflicts() {
            return new ArrayList<>(conflicts);
        }
    }

    static class FakeUserDAO extends UserDAO {
        private final Map<String, User> users = new HashMap<>();
        private int nextId = 1;

        @Override
        public void insertUser(String username, String passwordHash, UserRole role) {
            users.putIfAbsent(username, new User(nextId++, username, passwordHash, role));
        }

        @Override
        public User findByUsername(String username) {
            return users.get(username);
        }
    }

    private RailwayService createSeededRailwayService() throws Exception {
        FakeStationDAO stationDAO = new FakeStationDAO();
        FakeTrainDAO trainDAO = new FakeTrainDAO();
        FakeConflictDAO conflictDAO = new FakeConflictDAO();

        stationDAO.insertStation("Brasov", 3);
        stationDAO.insertStation("Predeal", 1);

        int t1 = trainDAO.insertTrain("IR1632");
        trainDAO.insertTrainStop(t1, 1, 1, null, LocalTime.of(10, 0));
        trainDAO.insertTrainStop(t1, 2, 2, LocalTime.of(10, 30), LocalTime.of(10, 45));

        int t2 = trainDAO.insertTrain("R3001");
        trainDAO.insertTrainStop(t2, 1, 1, null, LocalTime.of(10, 5));
        trainDAO.insertTrainStop(t2, 2, 2, LocalTime.of(10, 35), LocalTime.of(10, 50));

        RailwayService service = new RailwayService(stationDAO, trainDAO, conflictDAO);
        service.loadNetworkData();
        return service;
    }

    @Test
    void testConflictDetectionAndResolutionInService() throws Exception {
        RailwayService service = createSeededRailwayService();

        assertTrue(service.hasTrackConflict(2, LocalTime.of(10, 40)));
        assertEquals(2, service.getTrainsAtStationAtTime(2, LocalTime.of(10, 40)).size());

        ConflictRecord resolved = service.resolveConflict(2, "R3001", 1, LocalTime.of(10, 40), 20);
        assertNotNull(resolved);
        assertEquals(1, service.getConflicts().size());

        assertFalse(service.hasTrackConflict(2, LocalTime.of(10, 40)));
    }

    @Test
    void testRoleBasedAccessControlForCrudOperations() throws Exception {
        RailwayService service = createSeededRailwayService();
        User admin = new User(1, "admin", User.hashPassword("admin123"), UserRole.ADMIN);
        User operator = new User(2, "op1", User.hashPassword("op123"), UserRole.OPERATOR);

        assertFalse(service.addStation(operator, "Sinaia", 2));
        assertFalse(service.updateStationTracks(operator, 2, 5));
        assertFalse(service.deleteStation(operator, 2));

        assertFalse(service.deleteStation(admin, 2));

        assertTrue(service.addStation(admin, "Sinaia", 2));
        assertEquals(3, service.getStations().size());
        assertTrue(service.deleteStation(admin, 3));
        assertEquals(2, service.getStations().size());

        assertTrue(service.updateStationTracks(admin, 2, 3));
        assertFalse(service.hasTrackConflict(2, LocalTime.of(10, 40)));
    }

    @Test
    void testTrainScheduleValidationAndUpdate() throws Exception {
        RailwayService service = createSeededRailwayService();
        User admin = new User(1, "admin", User.hashPassword("admin123"), UserRole.ADMIN);
        Station brasov = service.getStations().get(0);
        Station predeal = service.getStations().get(1);

        List<TrainStop> invalidChronology = List.of(
                new TrainStop(brasov, null, LocalTime.of(11, 0)),
                new TrainStop(predeal, LocalTime.of(10, 30), null)
        );
        assertFalse(service.addTrainWithStops(admin, "IR999", invalidChronology));

        List<TrainStop> validUpdatedStops = List.of(
                new TrainStop(brasov, null, LocalTime.of(11, 0)),
                new TrainStop(predeal, LocalTime.of(11, 35), null)
        );
        assertTrue(service.updateTrainSchedule(admin, "IR1632", validUpdatedStops));
        Train updated = service.getTrains().stream()
                .filter(t -> t.getTrainCode().equals("IR1632"))
                .findFirst()
                .orElseThrow();
        assertEquals(LocalTime.of(11, 35), updated.getStops().get(1).getPlannedArrival());
    }

    @Test
    void testInMemoryRollbackOnDatabaseFailureAndConcurrentWrites() throws Exception {
        FakeStationDAO stationDAO = new FakeStationDAO();
        FakeTrainDAO trainDAO = new FakeTrainDAO();
        FakeConflictDAO conflictDAO = new FakeConflictDAO();

        stationDAO.insertStation("Brasov", 3);
        stationDAO.insertStation("Predeal", 2);

        int t1 = trainDAO.insertTrain("IR1632");
        trainDAO.insertTrainStop(t1, 1, 1, null, LocalTime.of(10, 0));
        trainDAO.insertTrainStop(t1, 2, 2, LocalTime.of(10, 30), null);

        RailwayService railwayService = new RailwayService(stationDAO, trainDAO, conflictDAO);
        railwayService.loadNetworkData();

        trainDAO.failOnUpdate = true;
        assertThrows(SQLException.class, () -> railwayService.applyDelayToTrain("IR1632", 1, 15));
        assertEquals(0, railwayService.getTrains().get(0).getTotalDelayAtDestination());
        trainDAO.failOnUpdate = false;

        FakeUserDAO userDAO = new FakeUserDAO();
        userDAO.insertUser("op1", User.hashPassword("op123"), UserRole.OPERATOR);
        userDAO.insertUser("op2", User.hashPassword("op123"), UserRole.OPERATOR);
        AuthService authService = new AuthService(userDAO);

        try (ServerSocket serverSocket = new ServerSocket(0)) {
            int port = serverSocket.getLocalPort();
            ExecutorService pool = Executors.newCachedThreadPool();

            Thread acceptThread = new Thread(() -> {
                while (!serverSocket.isClosed()) {
                    try {
                        Socket client = serverSocket.accept();
                        pool.submit(new ClientHandler(client, authService, railwayService));
                    } catch (Exception ignored) {
                    }
                }
            });
            acceptThread.setDaemon(true);
            acceptThread.start();

            Callable<String> writer1 = () -> {
                try (Socket s = new Socket("127.0.0.1", port);
                     BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream()));
                     PrintWriter out = new PrintWriter(s.getOutputStream(), true)) {
                    in.readLine();
                    out.println("LOGIN|op1|op123");
                    in.readLine();
                    out.println("APPLY_DELAY|IR1632|1|10");
                    String resp = in.readLine();
                    out.println("EXIT");
                    in.readLine();
                    return resp;
                }
            };

            Callable<String> writer2 = () -> {
                try (Socket s = new Socket("127.0.0.1", port);
                     BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream()));
                     PrintWriter out = new PrintWriter(s.getOutputStream(), true)) {
                    in.readLine();
                    out.println("LOGIN|op2|op123");
                    in.readLine();
                    out.println("APPLY_DELAY|IR1632|1|15");
                    String resp = in.readLine();
                    out.println("EXIT");
                    in.readLine();
                    return resp;
                }
            };

            List<Future<String>> responses = pool.invokeAll(List.of(writer1, writer2));
            assertTrue(responses.get(0).get().startsWith("OK|APPLY_DELAY|"));
            assertTrue(responses.get(1).get().startsWith("OK|APPLY_DELAY|"));
            assertEquals(25, railwayService.getTrains().get(0).getTotalDelayAtDestination());

            pool.shutdownNow();
        }
    }

    @Test
    void testTcpSocketProtocolAndConcurrentClients() throws Exception {
        RailwayService railwayService = createSeededRailwayService();
        FakeUserDAO userDAO = new FakeUserDAO();
        userDAO.insertUser("admin", User.hashPassword("admin123"), UserRole.ADMIN);
        userDAO.insertUser("operator1", User.hashPassword("op123"), UserRole.OPERATOR);
        AuthService authService = new AuthService(userDAO);

        try (ServerSocket serverSocket = new ServerSocket(0)) {
            int port = serverSocket.getLocalPort();
            ExecutorService pool = Executors.newCachedThreadPool();

            Thread acceptThread = new Thread(() -> {
                while (!serverSocket.isClosed()) {
                    try {
                        Socket client = serverSocket.accept();
                        pool.submit(new ClientHandler(client, authService, railwayService));
                    } catch (Exception ignored) {
                    }
                }
            });
            acceptThread.setDaemon(true);
            acceptThread.start();

            Callable<String> operatorTask = () -> {
                try (Socket s = new Socket("127.0.0.1", port);
                     BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream()));
                     PrintWriter out = new PrintWriter(s.getOutputStream(), true)) {
                    assertTrue(in.readLine().startsWith("CONNECTED|"));
                    out.println("LOGIN|operator1|op123");
                    assertTrue(in.readLine().startsWith("OK|LOGIN|"));

                    out.println("ADD_STATION|Azuga|2");
                    String deniedResp = in.readLine();
                    assertTrue(deniedResp.startsWith("ERROR|Access denied"));

                    out.println("CHECK_CONFLICT|2|10:40");
                    String conflictResp = in.readLine();
                    out.println("EXIT");
                    in.readLine();
                    return conflictResp;
                }
            };

            Callable<String> adminTask = () -> {
                try (Socket s = new Socket("127.0.0.1", port);
                     BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream()));
                     PrintWriter out = new PrintWriter(s.getOutputStream(), true)) {
                    assertTrue(in.readLine().startsWith("CONNECTED|"));
                    out.println("LOGIN|admin|admin123");
                    assertTrue(in.readLine().startsWith("OK|LOGIN|"));

                    out.println("GET_STATIONS");
                    String stationsResp = in.readLine();
                    out.println("EXIT");
                    in.readLine();
                    return stationsResp;
                }
            };

            Callable<String> unauthenticatedTask = () -> {
                try (Socket s = new Socket("127.0.0.1", port);
                     BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream()));
                     PrintWriter out = new PrintWriter(s.getOutputStream(), true)) {
                    assertTrue(in.readLine().startsWith("CONNECTED|"));
                    out.println("GET_TRAINS");
                    String unauthResp = in.readLine();
                    out.println("EXIT");
                    in.readLine();
                    return unauthResp;
                }
            };

            List<Future<String>> results = pool.invokeAll(List.of(operatorTask, adminTask, unauthenticatedTask));
            assertEquals("OK|CHECK_CONFLICT|CONFLICT|IR1632,R3001", results.get(0).get());
            assertTrue(results.get(1).get().startsWith("OK|STATIONS|1,Brasov,3;2,Predeal,1"));
            assertEquals("ERROR|Authentication required", results.get(2).get());

            pool.shutdownNow();
        }
    }

    @Test
    void testDayBoundaryRejectionAndGetConflicts() throws Exception {
        FakeStationDAO stationDAO = new FakeStationDAO();
        FakeTrainDAO trainDAO = new FakeTrainDAO();
        FakeConflictDAO conflictDAO = new FakeConflictDAO();

        stationDAO.insertStation("Brasov", 3);
        stationDAO.insertStation("Bucuresti Nord", 8);

        int t = trainDAO.insertTrain("IR1999");
        trainDAO.insertTrainStop(t, 1, 1, null, LocalTime.of(22, 0));
        trainDAO.insertTrainStop(t, 2, 2, LocalTime.of(23, 45), null);

        RailwayService service = new RailwayService(stationDAO, trainDAO, conflictDAO);
        service.loadNetworkData();

        assertFalse(service.applyDelayToTrain("IR1999", 1, 20));
        assertEquals(0, service.getTrains().get(0).getTotalDelayAtDestination());

        assertFalse(service.applyDelayToTrain("IR1999", 99, 5));

        assertTrue(service.applyDelayToTrain("IR1999", 1, 10));
        assertEquals(10, service.getTrains().get(0).getTotalDelayAtDestination());
    }

    @Test
    void testMalformedCommandsReturnErrorWithoutDroppingConnection() throws Exception {
        RailwayService railwayService = createSeededRailwayService();
        FakeUserDAO userDAO = new FakeUserDAO();
        userDAO.insertUser("admin", User.hashPassword("admin123"), UserRole.ADMIN);
        AuthService authService = new AuthService(userDAO);

        try (ServerSocket serverSocket = new ServerSocket(0)) {
            int port = serverSocket.getLocalPort();
            ExecutorService pool = Executors.newCachedThreadPool();

            Thread acceptThread = new Thread(() -> {
                while (!serverSocket.isClosed()) {
                    try {
                        Socket client = serverSocket.accept();
                        pool.submit(new ClientHandler(client, authService, railwayService));
                    } catch (Exception ignored) {
                    }
                }
            });
            acceptThread.setDaemon(true);
            acceptThread.start();

            try (Socket s = new Socket("127.0.0.1", port);
                 BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream()));
                 PrintWriter out = new PrintWriter(s.getOutputStream(), true)) {
                assertTrue(in.readLine().startsWith("CONNECTED|"));

                out.println("LOGIN|admin");
                assertTrue(in.readLine().startsWith("ERROR|Usage:"));

                out.println("LOGIN|admin|admin123");
                assertTrue(in.readLine().startsWith("OK|LOGIN|"));

                out.println("APPLY_DELAY|IR1632");
                assertTrue(in.readLine().startsWith("ERROR|Usage:"));

                out.println("ADD_STATION|Sinaia");
                assertTrue(in.readLine().startsWith("ERROR|Usage:"));

                out.println("ADD_TRAIN|IR900");
                assertTrue(in.readLine().startsWith("ERROR|Usage:"));

                out.println("UPDATE_TRAIN|IR1632|1,NONE,10:00");
                assertTrue(in.readLine().startsWith("ERROR|"));

                out.println("GET_STATIONS");
                assertTrue(in.readLine().startsWith("OK|STATIONS|"));

                out.println("EXIT");
                assertTrue(in.readLine().startsWith("BYE|"));
            }

            pool.shutdownNow();
        }
    }
}