package server;

import model.User;
import service.AuthService;
import service.RailwayService;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;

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
        return "ERROR|Unsupported command: " + request;
    }

}
