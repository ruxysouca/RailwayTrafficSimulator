package server;

import model.User;
import model.UserRole;
import service.AuthService;
import service.RailwayService;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.sql.SQLException;

public class ClientHandler implements Runnable {
    private final Socket clientSocket;
    private final AuthService authService;
    private final RailwayService railwayService;
    private User currentUser;

    public ClientHandler(Socket clientSocket, AuthService authService, RailwayService railwayService) {
        this.clientSocket = clientSocket;
        this.authService = authService;
        this.railwayService = railwayService;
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
        if (parts.length < 4) {
            return "ERROR|Usage: REGISTER|username|password|ROLE";
        }
        UserRole role;
        try {
            role = UserRole.valueOf(parts[3].trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return "ERROR|Invalid role. Use ADMIN or OPERATOR";
        }

        boolean created = authService.registerUser(parts[1], parts[2], role);
        if (!created) {
            return "ERROR|Registration failed or username already exists";
        }
        return "OK|REGISTER|User created successfully";
    }

}
