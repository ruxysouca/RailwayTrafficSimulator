package server;

import database.JsonDataLoader;

import service.AuthService;
import service.RailwayService;

import java.io.IOException;

import java.net.ServerSocket;
import java.net.Socket;

import java.sql.SQLException;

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

    public void start() {
        try {
            railwayService.loadNetworkData();
            if(railwayService.getStations().isEmpty()) {
                System.out.println("Database is empty. Importing initial network from network_init.json...");
                new JsonDataLoader().loadFromResource("network_init.json");
                railwayService.loadNetworkData();
            }
            System.out.println("Network data loaded: " + railwayService.getStations().size()
                    + " stations, " + railwayService.getTrains().size() + " trains");
        } catch (SQLException | IOException e) {
            System.err.println("Failed to initialize railway network: " + e.getMessage());
            return;
        }

        this.running = true;
        try (ServerSocket serverSocket = new ServerSocket(port)) {
            System.out.println("RailwayServer listening on port " + port + "...");
            while (running) {
                Socket clientSocket = serverSocket.accept();
                System.out.println("New client connected: " + clientSocket.getInetAddress());
                ClientHandler handler = new ClientHandler(clientSocket, authService, railwayService);
                new Thread(handler).start();
            }
        } catch (IOException e) {
            if (running) {
                System.err.println("Server socket error: " + e.getMessage());
            }
        }
    }

    public void stop() {
        this.running = false;
    }

    public static void main(String[] args) {
        RailwayServer server = new RailwayServer();
        server.start();
    }
}
