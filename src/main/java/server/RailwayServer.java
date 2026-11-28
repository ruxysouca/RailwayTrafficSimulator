package server;

import service.AuthService;
import service.RailwayService;

public class RailwayServer {
    public static final int DEFAULT_PORT = 5555;

    private final int port;
    private final AuthService authService;
    private final RailwayService railwayService;
    private boolean running;

    public RailwayServer() {
        this(DEFAULT_PORT);
    }

    public RailwayServer(int port) {
        this.port = port;
        this.authService = new AuthService();
        this.railwayService = new RailwayService();
        this.running = false;
    }

    public void stop() {
        this.running = false;
    }
}
