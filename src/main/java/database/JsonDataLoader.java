package database;

import model.UserRole;

import java.sql.SQLException;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonElement;

public class JsonDataLoader {
    private final StationDAO stationDAO;
    private final TrainDAO trainDAO;
    private final UserDAO userDAO;

    public JsonDataLoader() {
        this(new StationDAO(), new TrainDAO(), new UserDAO());
    }

    public JsonDataLoader(StationDAO stationDAO, TrainDAO trainDAO, UserDAO userDAO) {
        this.stationDAO = stationDAO;
        this.trainDAO = trainDAO;
        this.userDAO = userDAO;
    }

    private void importUsersAndStations(JsonObject root) throws SQLException {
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
                userDAO.insertUser(username, password, role);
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
            stationDAO.insertStation(name, totalTracks);
        }
    }
}
