package database;

import model.User;
import model.Station;
import model.UserRole;

import java.util.Map;
import java.util.List;
import java.util.HashMap;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;

import java.sql.Connection;
import java.sql.SQLException;

import java.time.LocalTime;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonElement;

import java.nio.charset.StandardCharsets;

public class JsonDataLoader {
    private final StationDAO stationDAO;
    private final TrainDAO trainDAO;
    private final UserDAO userDAO;
    private final boolean transactionalImport;

    public JsonDataLoader() {
        this.stationDAO = new StationDAO();
        this.trainDAO = new TrainDAO();
        this.userDAO = new UserDAO();
        this.transactionalImport = true;
    }

    public JsonDataLoader(StationDAO stationDAO, TrainDAO trainDAO, UserDAO userDAO) {
        this.stationDAO = stationDAO;
        this.trainDAO = trainDAO;
        this.userDAO = userDAO;
        this.transactionalImport = false;
    }

    private void importUsersAndStations(Connection conn, JsonObject root) throws SQLException {
        if (root.has("users") && root.get("users").isJsonArray()) {
            JsonArray users = root.getAsJsonArray("users");
            for (JsonElement elem : users) {
                JsonObject u = elem.getAsJsonObject();
                String username = u.has("username") ? u.get("username").getAsString().trim() : "";
                String password = u.has("password") ? u.get("password").getAsString() : "";
                String roleStr = u.has("role") ? u.get("role").getAsString().trim().toUpperCase() : "";

                if (username.isEmpty() || password.isEmpty()) {
                    throw new IllegalArgumentException("Invalid user entry in JSON: missing username or password");
                }
                UserRole role = UserRole.valueOf(roleStr);
                if (conn != null) {
                    userDAO.insertUser(conn, username, User.hashPassword(password), role);
                } else {
                    userDAO.insertUser(username, User.hashPassword(password), role);
                }
            }
        }

        if (!root.has("stations") || !root.get("stations").isJsonArray()) {
            throw new IllegalArgumentException("JSON must contain a 'stations' array");
        }

        JsonArray stations = root.getAsJsonArray("stations");
        for (JsonElement elem : stations) {
            JsonObject s = elem.getAsJsonObject();
            String name = s.has("name") ? s.get("name").getAsString().trim() : "";
            int totalTracks = s.has("totalTracks") ? s.get("totalTracks").getAsInt() : 0;

            if (name.isEmpty() || totalTracks <= 0) {
                throw new IllegalArgumentException("Invalid station in JSON: name must be non-empty and totalTracks > 0");
            }
            if (conn != null) {
                stationDAO.insertStation(conn, name, totalTracks);
            } else {
                stationDAO.insertStation(name, totalTracks);
            }
        }
    }

    public void loadFromResource(String resourceName) throws IOException, SQLException {
        try (InputStream is = JsonDataLoader.class.getClassLoader().getResourceAsStream(resourceName)) {
            if (is == null) {
                throw new IOException("JSON resource not found: " + resourceName);
            }
            JsonObject root = JsonParser.parseReader(new InputStreamReader(is, StandardCharsets.UTF_8)).getAsJsonObject();

            if (transactionalImport) {
                try (Connection conn = DatabaseConnection.getConnection()) {
                    conn.setAutoCommit(false);
                    try {
                        importUsersAndStations(conn, root);
                        importTrains(conn, root);
                        conn.commit();
                    } catch (RuntimeException | SQLException e) {
                        conn.rollback();
                        throw e;
                    } finally {
                        conn.setAutoCommit(true);
                    }
                }
            } else {
                importUsersAndStations(null, root);
                importTrains(null, root);
            }
        }
    }

    private void importTrains(Connection conn, JsonObject root) throws SQLException {
        if (!root.has("trains") || !root.get("trains").isJsonArray()) {
            throw new IllegalArgumentException("JSON must contain a 'trains' array.");
        }

        List<Station> allStations = (conn != null) ? stationDAO.getAllStations(conn) : stationDAO.getAllStations();
        Map<String, Integer> stationIdsByName = new HashMap<>();
        for (Station s : allStations) {
            stationIdsByName.put(s.getName().toLowerCase(), s.getId());
        }

        JsonArray trains = root.getAsJsonArray("trains");
        for (JsonElement trainElem : trains) {
            JsonObject t = trainElem.getAsJsonObject();
            String trainCode = t.has("trainCode") ? t.get("trainCode").getAsString().trim() : "";
            if (trainCode.isEmpty() || !t.has("stops") || !t.get("stops").isJsonArray()) {
                throw new IllegalArgumentException("Invalid train entry in JSON: missing trainCode or stops.");
            }

            JsonArray stops = t.getAsJsonArray("stops");
            if (stops.size() < 2) {
                throw new IllegalArgumentException("Train " + trainCode + " must have at least 2 stops.");
            }

            int trainId = (conn != null) ? trainDAO.insertTrain(conn, trainCode) : trainDAO.insertTrain(trainCode);
            LocalTime previousTime = null;

            for (int i = 0; i < stops.size(); i++) {
                JsonObject stopObj = stops.get(i).getAsJsonObject();
                String stationName = stopObj.has("stationName") ? stopObj.get("stationName").getAsString().trim() : "";
                Integer stationId = stationIdsByName.get(stationName.toLowerCase());
                if (stationId == null) {
                    throw new IllegalArgumentException("Unknown station '" + stationName + "' in train " + trainCode);
                }

                LocalTime arrival = parseNullableTime(stopObj, "plannedArrival");
                LocalTime departure = parseNullableTime(stopObj, "plannedDeparture");

                if (i == 0 && (arrival != null || departure == null)) {
                    throw new IllegalArgumentException("Origin stop for " + trainCode + " must have only plannedDeparture.");
                }
                if (i == stops.size() - 1 && (arrival == null || departure != null)) {
                    throw new IllegalArgumentException("Destination stop for " + trainCode + " must have only plannedArrival.");
                }
                if (i > 0 && i < stops.size() - 1 && (arrival == null || departure == null || departure.isBefore(arrival))) {
                    throw new IllegalArgumentException("Intermediate stop times invalid for " + trainCode);
                }

                LocalTime currentCompare = (arrival != null) ? arrival : departure;
                if (previousTime != null && currentCompare.isBefore(previousTime)) {
                    throw new IllegalArgumentException("Chronological order violated for train " + trainCode);
                }
                previousTime = (departure != null) ? departure : arrival;

                if (conn != null) {
                    trainDAO.insertTrainStop(conn, trainId, stationId, i + 1, arrival, departure);
                } else {
                    trainDAO.insertTrainStop(trainId, stationId, i + 1, arrival, departure);
                }
            }
        }
    }

    private LocalTime parseNullableTime(JsonObject obj, String field) {
        if (!obj.has(field) || obj.get(field).isJsonNull()) {
            return null;
        }
        return LocalTime.parse(obj.get(field).getAsString().trim());
    }
}