package database;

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
}
