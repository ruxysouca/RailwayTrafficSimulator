package service;

import model.User;
import model.Train;
import model.Station;
import model.TrainStop;
import model.ConflictRecord;

import database.TrainDAO;
import database.StationDAO;
import database.ConflictDAO;
import database.DatabaseConnection;

import java.sql.Connection;
import java.sql.SQLException;

import java.time.LocalTime;

import java.util.List;
import java.util.ArrayList;

public class RailwayService {
    private final StationDAO stationDAO;
    private final TrainDAO trainDAO;
    private final ConflictDAO conflictDAO;
    private final boolean transactionalPersistence;

    private List<Station> stations;
    private List<Train> trains;

    public RailwayService() {
        this.stationDAO = new StationDAO();
        this.trainDAO = new TrainDAO();
        this.conflictDAO = new ConflictDAO();
        this.transactionalPersistence = true;
        this.stations = new ArrayList<>();
        this.trains = new ArrayList<>();
    }

    public RailwayService(StationDAO stationDAO, TrainDAO trainDAO, ConflictDAO conflictDAO) {
        this.stationDAO = stationDAO;
        this.trainDAO = trainDAO;
        this.conflictDAO = conflictDAO;
        this.transactionalPersistence = false;
        this.stations = new ArrayList<>();
        this.trains = new ArrayList<>();
    }

    public synchronized void loadNetworkData() throws SQLException {
        this.stations = stationDAO.getAllStations();
        this.trains = trainDAO.getAllTrains(this.stations);
    }

    public synchronized List<Station> getStations() {
        return new ArrayList<>(stations);
    }

    public synchronized List<Train> getTrains() {
        return new ArrayList<>(trains);
    }

    public synchronized List<ConflictRecord> getConflicts() throws SQLException {
        return conflictDAO.getAllConflicts();
    }

    public synchronized boolean applyDelayToTrain(String trainCode, int fromStationId, int delayMinutes) throws SQLException {
        if (trainCode == null || delayMinutes <= 0) {
            return false;
        }

        for (Train train : this.trains) {
            if (train.getTrainCode().equalsIgnoreCase(trainCode.trim())) {
                boolean stationOnRoute = false;
                for (TrainStop stop : train.getStops()) {
                    if (stop.getStation().getId() == fromStationId) {
                        stationOnRoute = true;
                        break;
                    }
                }
                if (!stationOnRoute) {
                    return false;
                }

                train.propagateDelay(fromStationId, delayMinutes);

                for (TrainStop stop : train.getStops()) {
                    if (stop.exceedsDayBoundary()) {
                        train.propagateDelay(fromStationId, -delayMinutes);
                        return false;
                    }
                }

                try {
                    trainDAO.updateTrainStopDelays(train);
                } catch (SQLException e) {
                    train.propagateDelay(fromStationId, -delayMinutes);
                    throw e;
                }
                return true;
            }
        }

        return false;
    }

    public synchronized List<Train> getTrainsAtStationAtTime(int stationId, LocalTime time) {
        List<Train> occupyingTrains = new ArrayList<>();
        if (time == null) {
            return occupyingTrains;
        }

        Station targetStation = null;
        for (Station station : this.stations) {
            if (station.getId() == stationId) {
                targetStation = station;
                break;
            }
        }

        if (targetStation == null) {
            return occupyingTrains;
        }

        for (Train train : this.trains) {
            if (targetStation.occupiesTrackAt(train, time)) {
                occupyingTrains.add(train);
            }
        }

        return occupyingTrains;
    }

    public synchronized boolean hasTrackConflict(int stationId, LocalTime time) {
        if (time == null) {
            return false;
        }

        Station targetStation = null;
        for (Station station : this.stations) {
            if (station.getId() == stationId) {
                targetStation = station;
                break;
            }
        }

        if (targetStation == null) {
            return false;
        }

        List<Train> occupyingTrains = getTrainsAtStationAtTime(stationId, time);
        return occupyingTrains.size() > targetStation.getTotalTracks();
    }

    public synchronized ConflictRecord resolveConflict(int stationId, String trainCode, int userId,
                                                       LocalTime conflictTime, int extraDelayMinutes) throws SQLException {
        if (trainCode == null || conflictTime == null || extraDelayMinutes <= 0) {
            return null;
        }

        Train targetTrain = null;
        for (Train train : this.trains) {
            if (train.getTrainCode().equalsIgnoreCase(trainCode.trim())) {
                targetTrain = train;
                break;
            }
        }

        if (targetTrain == null) {
            return null;
        }

        targetTrain.propagateDelay(stationId, extraDelayMinutes);
        for (TrainStop stop : targetTrain.getStops()) {
            if (stop.exceedsDayBoundary()) {
                targetTrain.propagateDelay(stationId, -extraDelayMinutes);
                return null;
            }
        }

        if (transactionalPersistence) {
            try (Connection conn = DatabaseConnection.getConnection()) {
                conn.setAutoCommit(false);
                try {
                    trainDAO.updateTrainStopDelays(conn, targetTrain);
                    int conflictId = conflictDAO.insertConflict(
                            conn, stationId, targetTrain.getId(), userId, conflictTime, extraDelayMinutes
                    );
                    conn.commit();
                    return new ConflictRecord(
                            conflictId, stationId, targetTrain.getId(), userId, conflictTime, extraDelayMinutes
                    );
                } catch (SQLException e) {
                    conn.rollback();
                    targetTrain.propagateDelay(stationId, -extraDelayMinutes);
                    throw e;
                } finally {
                    conn.setAutoCommit(true);
                }
            }
        }

        trainDAO.updateTrainStopDelays(targetTrain);
        int conflictId = conflictDAO.insertConflict(
                stationId, targetTrain.getId(), userId, conflictTime, extraDelayMinutes
        );

        return new ConflictRecord(
                conflictId, stationId, targetTrain.getId(), userId, conflictTime, extraDelayMinutes
        );
    }

    public synchronized boolean addStation(User user, String name, int totalTracks) throws SQLException {
        if (user == null || !user.canModifySchedules() || name == null || name.isBlank() || totalTracks <= 0) {
            return false;
        }
        stationDAO.insertStation(name.trim(), totalTracks);
        loadNetworkData();
        return true;
    }

    public synchronized boolean updateStationTracks(User user, int stationId, int newTotalTracks) throws SQLException {
        if (user == null || !user.canModifySchedules() || newTotalTracks <= 0) {
            return false;
        }
        boolean updated = stationDAO.updateStationTracks(stationId, newTotalTracks);
        if (updated) {
            loadNetworkData();
        }
        return updated;
    }

    public synchronized boolean deleteStation(User user, int stationId) throws SQLException {
        if (user == null || !user.canModifySchedules()) {
            return false;
        }
        for (Train train : this.trains) {
            for (TrainStop stop : train.getStops()) {
                if (stop.getStation().getId() == stationId) {
                    return false;
                }
            }
        }
        boolean deleted = stationDAO.deleteStation(stationId);
        if (deleted) {
            loadNetworkData();
        }
        return deleted;
    }

    public boolean validateTrainStops(List<TrainStop> stops) {
        if (stops == null || stops.size() < 2) {
            return false;
        }

        LocalTime previousTime = null;
        for (int i = 0; i < stops.size(); i++) {
            TrainStop stop = stops.get(i);
            if (stop == null || stop.getStation() == null) {
                return false;
            }

            LocalTime arrival = stop.getPlannedArrival();
            LocalTime departure = stop.getPlannedDeparture();

            if (i == 0 && (arrival != null || departure == null)) {
                return false;
            }
            if (i == stops.size() - 1 && (arrival == null || departure != null)) {
                return false;
            }
            if (i > 0 && i < stops.size() - 1 && (arrival == null || departure == null || departure.isBefore(arrival))) {
                return false;
            }

            LocalTime currentCompare = (arrival != null) ? arrival : departure;
            if (previousTime != null && currentCompare.isBefore(previousTime)) {
                return false;
            }
            previousTime = (departure != null) ? departure : arrival;
        }

        return true;
    }

    public synchronized boolean addTrainWithStops(User user, String trainCode, List<TrainStop> stops) throws SQLException {
        if (user == null || !user.canModifySchedules() || trainCode == null || trainCode.isBlank()) {
            return false;
        }
        if (!validateTrainStops(stops)) {
            return false;
        }

        if (transactionalPersistence) {
            trainDAO.insertTrainWithStops(trainCode.trim(), stops);
        } else {
            int trainId = trainDAO.insertTrain(trainCode.trim());
            int stopOrder = 1;
            for (TrainStop stop : stops) {
                trainDAO.insertTrainStop(
                        trainId,
                        stop.getStation().getId(),
                        stopOrder++,
                        stop.getPlannedArrival(),
                        stop.getPlannedDeparture()
                );
            }
        }

        loadNetworkData();
        return true;
    }

    public synchronized boolean updateTrainSchedule(User user, String trainCode, List<TrainStop> stops) throws SQLException {
        if (user == null || !user.canModifySchedules() || trainCode == null || trainCode.isBlank()) {
            return false;
        }
        if (!validateTrainStops(stops)) {
            return false;
        }

        boolean updated = trainDAO.updateTrainSchedule(trainCode.trim(), stops);
        if (updated) {
            loadNetworkData();
        }
        return updated;
    }

    public synchronized boolean deleteTrain(User user, String trainCode) throws SQLException {
        if (user == null || !user.canModifySchedules() || trainCode == null || trainCode.isBlank()) {
            return false;
        }
        boolean deleted = trainDAO.deleteTrain(trainCode.trim());
        if (deleted) {
            loadNetworkData();
        }
        return deleted;
    }
}