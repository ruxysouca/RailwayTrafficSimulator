package server;

import model.User;
import model.Train;
import model.Station;
import model.UserRole;
import model.TrainStop;
import model.ConflictRecord;

import service.AuthService;
import service.RailwayService;
import service.ReportGenerator;

import java.nio.file.Path;
import java.nio.file.Paths;

import java.util.List;
import java.util.ArrayList;
import java.util.StringJoiner;

import java.net.Socket;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.BufferedReader;
import java.io.InputStreamReader;

import java.sql.SQLException;

import java.time.LocalTime;
import java.time.format.DateTimeParseException;

public class ClientHandler implements Runnable {
    private final Socket clientSocket;
    private final AuthService authService;
    private final RailwayService railwayService;
    private final ReportGenerator reportGenerator;
    private User currentUser;

    public ClientHandler(Socket clientSocket, AuthService authService, RailwayService railwayService) {
        this.clientSocket = clientSocket;
        this.authService = authService;
        this.railwayService = railwayService;
        this.reportGenerator = new ReportGenerator();
        this.currentUser = null;
    }

    @Override
    public void run() {
        try (
                BufferedReader in = new BufferedReader(new InputStreamReader(clientSocket.getInputStream()));
                PrintWriter out = new PrintWriter(clientSocket.getOutputStream(), true)
        ) {
            out.println("CONNECTED|Railway Traffic Simulator Server Ready");

            String request;
            while ((request = in.readLine()) != null) {
                if (request.trim().equalsIgnoreCase("EXIT")) {
                    out.println("BYE|Connection closed");
                    break;
                }
                String response = handleRequest(request.trim());
                out.println(response);
            }
        } catch (IOException e) {
            System.err.println("Client connection error: " + e.getMessage());
        } finally {
            try {
                clientSocket.close();
            } catch (IOException ignored) {
            }
        }
    }

    private String handleRequest(String request) {
        String[] parts = request.split("\\|");
        String command = parts[0].toUpperCase();

        try {
            return switch (command) {
                case "LOGIN" -> handleLogin(parts);
                case "REGISTER" -> handleRegister(parts);
                case "GET_STATIONS" -> handleGetStations();
                case "GET_TRAINS" -> handleGetTrains();
                case "APPLY_DELAY" -> handleApplyDelay(parts);
                case "CHECK_CONFLICT" -> handleCheckConflict(parts);
                case "GET_CONFLICTS" -> handleGetConflicts();
                case "RESOLVE_CONFLICT" -> handleResolveConflict(parts);
                case "ADD_STATION" -> handleAddStation(parts);
                case "UPDATE_STATION" -> handleUpdateStation(parts);
                case "DELETE_STATION" -> handleDeleteStation(parts);
                case "ADD_TRAIN" -> handleAddTrain(parts);
                case "UPDATE_TRAIN" -> handleUpdateTrain(parts);
                case "DELETE_TRAIN" -> handleDeleteTrain(parts);
                case "GENERATE_REPORT" -> handleGenerateReport(parts);
                default -> "ERROR|Unsupported command: " + command;
            };
        } catch (SQLException e) {
            return "ERROR| Database error: " + e.getMessage();
        }
    }

    private String handleLogin(String[] parts) throws SQLException {
        if (parts.length < 3) {
            return "ERROR|Usage: LOGIN|username|password";
        }
        User user = authService.login(parts[1], parts[2]);
        if (user == null) {
            return "ERROR|Invalid username or password";
        }
        this.currentUser = user;
        return "OK|LOGIN|" + user.getId() + "|" + user.getUsername() + "|" + user.getRole().name();
    }

    private String handleRegister(String[] parts) throws SQLException {
        if (parts.length < 3) {
            return "ERROR|Usage: REGISTER|username|password";
        }
        UserRole role = UserRole.OPERATOR;
        if (parts.length >= 4 && !parts[3].isBlank()) {
            try {
                UserRole requestedRole = UserRole.valueOf(parts[3].trim().toUpperCase());
                if (requestedRole == UserRole.ADMIN && (currentUser == null || !currentUser.canModifySchedules())) {
                    return "ERROR|Access denied: only an authenticated ADMIN can create ADMIN accounts";
                }
                role = requestedRole;
            } catch (IllegalArgumentException e) {
                return "ERROR|Invalid role. Use ADMIN or OPERATOR";
            }
        }

        boolean created = authService.registerUser(parts[1], parts[2], role);
        if (!created) {
            return "ERROR|Registration failed or username already exists";
        }
        return "OK|REGISTER|User created with role " + role.name();
    }

    private String handleGetStations() {
        if (currentUser == null) {
            return "ERROR|Authentication required";
        }
        List<Station> stations = railwayService.getStations();
        if (stations.isEmpty()) {
            return "OK|STATIONS|NONE";
        }
        StringJoiner joiner = new StringJoiner(";");
        for (Station s : stations) {
            joiner.add(s.getId() + "," + s.getName() + "," + s.getTotalTracks());
        }
        return "OK|STATIONS|" + joiner;
    }

    private String handleGetTrains() {
        if (currentUser == null) {
            return "ERROR|Authentication required";
        }
        List<Train> trains = railwayService.getTrains();
        if (trains.isEmpty()) {
            return "OK|TRAINS|NONE";
        }

        StringJoiner trainsJoiner = new StringJoiner(";");
        for (Train t : trains) {
            StringJoiner stopsJoiner = new StringJoiner(" -> ");
            for (TrainStop stop : t.getStops()) {
                stopsJoiner.add(stop.getStation().getName()
                        + " [arr=" + stop.getActualArrival()
                        + ", dep=" + stop.getActualDeparture()
                        + ", +" + stop.getAccumulatedDelayMinutes() + "m]");
            }
            trainsJoiner.add(t.getTrainCode()
                    + " (delay: " + t.getTotalDelayAtDestination() + " min): "
                    + stopsJoiner);
        }
        return "OK|TRAINS|" + trainsJoiner;
    }

    private String handleApplyDelay(String[] parts) throws SQLException {
        if (currentUser == null) {
            return "ERROR|Authentication required";
        }
        if (parts.length < 4) {
            return "ERROR|Usage: APPLY_DELAY|trainCode|fromStationId|delayMinutes";
        }

        try {
            String trainCode = parts[1].trim();
            int fromStationId = Integer.parseInt(parts[2].trim());
            int delayMinutes = Integer.parseInt(parts[3].trim());

            boolean applied = railwayService.applyDelayToTrain(trainCode, fromStationId, delayMinutes);
            if (!applied) {
                return "ERROR|Could not apply delay. Check train code or delay value";
            }
            return "OK|APPLY_DELAY|Delay of " + delayMinutes + " min applied to " + trainCode;
        } catch (NumberFormatException e) {
            return "ERROR|Station ID and delay minutes must be integers";
        }
    }

    private String handleCheckConflict(String[] parts) {
        if (currentUser == null) {
            return "ERROR|Authentication required";
        }
        if (parts.length < 3) {
            return "ERROR|Usage: CHECK_CONFLICT|stationId|HH:mm";
        }

        try {
            int stationId = Integer.parseInt(parts[1].trim());
            LocalTime time = LocalTime.parse(parts[2].trim());

            boolean conflict = railwayService.hasTrackConflict(stationId, time);
            List<Train> occupyingTrains = railwayService.getTrainsAtStationAtTime(stationId, time);

            StringJoiner trainCodes = new StringJoiner(",");
            for (Train t : occupyingTrains) {
                trainCodes.add(t.getTrainCode());
            }

            return "OK|CHECK_CONFLICT|" + (conflict ? "CONFLICT" : "CLEAR") + "|"
                    + (occupyingTrains.isEmpty() ? "NONE" : trainCodes);
        } catch (NumberFormatException e) {
            return "ERROR|Station ID must be an integer";
        } catch (DateTimeParseException e) {
            return "ERROR|Invalid time format. Use HH:mm (e.g. 14:30)";
        }
    }

    private String handleGetConflicts() throws SQLException {
        if (currentUser == null) {
            return "ERROR|Authentication required";
        }
        List<ConflictRecord> conflicts = railwayService.getConflicts();
        if (conflicts.isEmpty()) {
            return "OK|CONFLICTS|NONE";
        }
        StringJoiner joiner = new StringJoiner("; ");
        for (ConflictRecord record : conflicts) {
            joiner.add(record.toLogMessage() + (record.isCritical(30) ? " [CRITICAL]" : ""));
        }
        return "OK|CONFLICTS|" + joiner;
    }

    private String handleResolveConflict(String[] parts) throws SQLException {
        if (currentUser == null) {
            return "ERROR|Authentication required";
        }
        if (parts.length < 5) {
            return "ERROR|Usage: RESOLVE_CONFLICT|stationId|trainCode|HH:mm|extraDelayMinutes";
        }

        try {
            int stationId = Integer.parseInt(parts[1].trim());
            String trainCode = parts[2].trim();
            LocalTime conflictTime = LocalTime.parse(parts[3].trim());
            int extraDelayMinutes = Integer.parseInt(parts[4].trim());

            ConflictRecord record = railwayService.resolveConflict(
                    stationId, trainCode, currentUser.getId(), conflictTime, extraDelayMinutes
            );

            if (record == null) {
                return "ERROR|Could not resolve conflict. Check train code or delay value";
            }

            return "OK|RESOLVE_CONFLICT|CONFLICT #" + record.getId()
                    + " resolved by delaying " + trainCode + " by " + extraDelayMinutes + " min";
        } catch (NumberFormatException e) {
            return "ERROR|Station ID and extra delay minutes must be integers";
        } catch (DateTimeParseException e) {
            return "ERROR|Invalid time format. Use HH:mm (e.g. 14:30)";
        }
    }

    private String handleAddStation(String[] parts) throws SQLException {
        if (currentUser == null) {
            return "ERROR|Authentication required";
        }
        if (!currentUser.canModifySchedules()) {
            return "ERROR|Access denied: ADMIN role required";
        }
        if (parts.length < 3) {
            return "ERROR|Usage: ADD_STATION|name|totalTracks";
        }

        try {
            String stationName = parts[1].trim();
            int totalTracks = Integer.parseInt(parts[2].trim());

            boolean added = railwayService.addStation(currentUser, stationName, totalTracks);
            if (!added) {
                return "ERROR|Could not add station. Check name and positive track count";
            }
            return "OK|ADD_STATION|Station '" + stationName + "' saved with " + totalTracks + " tracks";
        } catch (NumberFormatException e) {
            return "ERROR|Total tracks must be an integer";
        }
    }

    private String handleUpdateStation(String[] parts) throws SQLException {
        if (currentUser == null) {
            return "ERROR|Authentication required";
        }
        if (!currentUser.canModifySchedules()) {
            return "ERROR|Access denied: ADMIN role required";
        }
        if (parts.length < 3) {
            return "ERROR|Usage: UPDATE_STATION|stationId|newTotalTracks";
        }

        try {
            int stationId = Integer.parseInt(parts[1].trim());
            int newTotalTracks = Integer.parseInt(parts[2].trim());

            boolean updated = railwayService.updateStationTracks(currentUser, stationId, newTotalTracks);
            if (!updated) {
                return "ERROR|Could not update station. Check station ID and positive track count";
            }
            return "OK|UPDATE_STATION|Station #" + stationId + " updated to " + newTotalTracks + " tracks";
        } catch (NumberFormatException e) {
            return "ERROR|Station ID and track count must be integers";
        }
    }

    private String handleDeleteStation(String[] parts) throws SQLException {
        if (currentUser == null) {
            return "ERROR|Authentication required";
        }
        if (!currentUser.canModifySchedules()) {
            return "ERROR|Access denied: ADMIN role required";
        }
        if (parts.length < 2) {
            return "ERROR|Usage: DELETE_STATION|stationId";
        }

        try {
            int stationId = Integer.parseInt(parts[1].trim());

            boolean deleted = railwayService.deleteStation(currentUser, stationId);
            if (!deleted) {
                return "ERROR|Could not delete station. Check station ID";
            }
            return "OK|DELETE_STATION|Station #" + stationId + " deleted";
        } catch (NumberFormatException e) {
            return "ERROR|Station ID must be an integer";
        }
    }

    private List<TrainStop> parseStopsPayload(String stopsPayload) {
        String[] stopEntries = stopsPayload.trim().split(";");
        if (stopEntries.length < 2) {
            return null;
        }

        List<Station> availableStations = railwayService.getStations();
        List<TrainStop> stops = new ArrayList<>();

        for (String stopEntry : stopEntries) {
            String[] stopFields = stopEntry.trim().split(",");
            if (stopFields.length != 3) {
                return null;
            }

            int stationId = Integer.parseInt(stopFields[0].trim());
            Station station = findStationById(availableStations, stationId);
            if (station == null) {
                return null;
            }

            LocalTime plannedArrival = parseOptionalTime(stopFields[1].trim());
            LocalTime plannedDeparture = parseOptionalTime(stopFields[2].trim());
            stops.add(new TrainStop(station, plannedArrival, plannedDeparture));
        }

        return stops;
    }

    private String handleAddTrain(String[] parts) throws SQLException {
        if (currentUser == null) {
            return "ERROR|Authentication required";
        }
        if (!currentUser.canModifySchedules()) {
            return "ERROR|Access denied: ADMIN role required";
        }
        if (parts.length < 3) {
            return "ERROR|Usage: ADD_TRAIN|trainCode|stationId,arrHH:mm,depHH:mm;stationId,arrHH:mm,depHH:mm";
        }

        String trainCode = parts[1].trim();
        List<TrainStop> stops;
        try {
            stops = parseStopsPayload(parts[2]);
        } catch (NumberFormatException e) {
            return "ERROR|Station ID must be an integer";
        } catch (DateTimeParseException e) {
            return "ERROR|Invalid time format in stops. Use HH:mm or NONE";
        }

        if (stops == null) {
            return "ERROR|Invalid stops format or unknown station ID";
        }

        boolean added = railwayService.addTrainWithStops(currentUser, trainCode, stops);
        if (!added) {
            return "ERROR|Could not add train. Check train code and chronological stop times";
        }
        return "OK|ADD_TRAIN|Train '" + trainCode + "' saved with " + stops.size() + " stops";
    }

    private String handleUpdateTrain(String[] parts) throws SQLException {
        if (currentUser == null) {
            return "ERROR|Authentication required";
        }
        if (!currentUser.canModifySchedules()) {
            return "ERROR|Access denied: ADMIN role required";
        }
        if (parts.length < 3) {
            return "ERROR|Usage: UPDATE_TRAIN|trainCode|stationId,arrHH:mm,depHH:mm;stationId,arrHH:mm,depHH:mm";
        }

        String trainCode = parts[1].trim();
        List<TrainStop> stops;
        try {
            stops = parseStopsPayload(parts[2]);
        } catch (NumberFormatException e) {
            return "ERROR|Station ID must be an integer";
        } catch (DateTimeParseException e) {
            return "ERROR|Invalid time format in stops. Use HH:mm or NONE";
        }

        if (stops == null) {
            return "ERROR|Invalid stops format or unknown station ID";
        }

        boolean updated = railwayService.updateTrainSchedule(currentUser, trainCode, stops);
        if (!updated) {
            return "ERROR|Could not update train schedule. Check train code and chronological stop times";
        }
        return "OK|UPDATE_TRAIN|Train '" + trainCode + "' schedule updated with " + stops.size() + " stops";
    }

    private Station findStationById(List<Station> stations, int stationId) {
        for (Station station : stations) {
            if (station.getId() == stationId) {
                return station;
            }
        }
        return null;
    }

    private LocalTime parseOptionalTime(String rawTime) {
        if (rawTime.isEmpty() || rawTime.equalsIgnoreCase("NONE") || rawTime.equals("-")) {
            return null;
        }
        return LocalTime.parse(rawTime);
    }

    private String handleDeleteTrain(String[] parts) throws SQLException {
        if (currentUser == null) {
            return "ERROR|Authentication required";
        }
        if (!currentUser.canModifySchedules()) {
            return "ERROR|Access denied: ADMIN role required";
        }
        if (parts.length < 2) {
            return "ERROR|Usage: DELETE_TRAIN|trainCode";
        }

        String trainCode = parts[1].trim();
        boolean deleted = railwayService.deleteTrain(currentUser, trainCode);
        if (!deleted) {
            return "ERROR|Could not delete train. Check train code";
        }
        return "OK|DELETE_TRAIN|Train '" + trainCode + "' deleted";
    }

    private String handleGenerateReport(String[] parts) throws SQLException {
        if (currentUser == null) {
            return "ERROR|Authentication required";
        }
        String period = (parts.length >= 2 && !parts[1].isBlank()) ? parts[1].trim().toUpperCase() : "DAILY";
        if (!period.equals("DAILY") && !period.equals("WEEKLY")) {
            return "ERROR|Invalid report scope. Use DAILY or WEEKLY";
        }

        try {
            Path reportPath = reportGenerator.generateMarkdownReport(
                    period,
                    railwayService.getStations(),
                    railwayService.getTrains(),
                    railwayService.getConflicts(),
                    Paths.get("reports")
            );
            return "OK|GENERATE_REPORT|Saved to " + reportPath.toString().replace("\\", "/");
        } catch (IOException e) {
            return "ERROR|Failed to generate report: " + e.getMessage();
        }
    }
}