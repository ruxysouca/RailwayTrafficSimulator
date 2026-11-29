package client;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.BufferedReader;
import java.io.InputStreamReader;

import java.net.Socket;

import java.util.Scanner;

public class RailwayClient {
    private static final String DEFAULT_HOST = "127.0.0.1";
    private static final int DEFAULT_PORT = 5555;

    private final String host;
    private final int port;
    private String loggedInUsername;
    private String loggedInRole;

    public RailwayClient() {
        this(DEFAULT_HOST, DEFAULT_PORT);
    }

    public RailwayClient(String host, int port) {
        this.host = host;
        this.port = port;
    }

    private boolean handleAuthMenu(Scanner scanner, BufferedReader in, PrintWriter out) throws IOException {
        while (true) {
            System.out.println("\n=== AUTHENTICATION ===\n ");
            System.out.println("1. Login");
            System.out.println("2. Register");
            System.out.println("0. Exit");
            System.out.println("Option: ");
            String choice = scanner.nextLine().trim();

            switch (choice) {
                case "1" -> {
                    System.out.print("Username: ");
                    String user = scanner.nextLine().trim();
                    System.out.print("Password: ");
                    String pass = scanner.nextLine().trim();

                    out.println("LOGIN|" + user + "|" + pass);
                    String response = in.readLine();
                    if (response == null) {
                        System.err.println("Server closed connection");
                        return false;
                    }
                    String[] parts = response.split("\\|");
                    if ("OK".equals(parts[0]) && parts.length >= 5) {
                        this.loggedInUsername = parts[3];
                        this.loggedInRole = parts[4];
                        return true;
                    }
                    System.out.println("Login failed: " + response);
                }
                case "2" -> {
                    System.out.print("New username: ");
                    String user = scanner.nextLine().trim();
                    System.out.print("New password: ");
                    String pass = scanner.nextLine().trim();
                    System.out.print("Role (ADMIN / OPERATOR): ");
                    String role = scanner.nextLine().trim().toUpperCase();

                    out.println("REGISTER|" + user + "|" + pass + "|" + role);
                    System.out.println("Server: " + in.readLine());
                }
                case "0" -> {
                    return false;
                }
                default -> System.out.println("Invalid option");
            }
        }
    }
}
