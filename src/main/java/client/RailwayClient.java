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

                    out.println("REGISTER|" + user + "|" + pass);
                    System.out.println("Server: " + in.readLine());
                }
                case "0" -> {
                    return false;
                }
                default -> System.out.println("Invalid option");
            }
        }
    }

    private String readStopsInput(Scanner scanner) {
        System.out.print("Number of stops (at least 2): ");
        int stopCount;
        try {
            stopCount = Integer.parseInt(scanner.nextLine().trim());
        } catch (NumberFormatException e) {
            System.out.println("Invalid stop count");
            return null;
        }

        StringBuilder stopsBuilder = new StringBuilder();
        for (int stopIndex = 1; stopIndex <= stopCount; stopIndex++) {
            System.out.println("--- Stop " + stopIndex + " ---");
            System.out.print("Station ID: ");
            String stationId = scanner.nextLine().trim();
            System.out.print("Planned arrival (HH:mm or NONE): ");
            String arrival = scanner.nextLine().trim();
            System.out.print("Planned departure (HH:mm or NONE): ");
            String departure = scanner.nextLine().trim();

            if (stopIndex > 1) {
                stopsBuilder.append(";");
            }
            stopsBuilder.append(stationId).append(",").append(arrival).append(",").append(departure);
        }

        return stopsBuilder.toString();
    }

    private void handleMainMenu(Scanner scanner, BufferedReader in, PrintWriter out) throws IOException {
        while (true) {
            System.out.println("\n=== RAILWAY TRAFFIC SIMULATOR (" + loggedInUsername + " - " + loggedInRole + ") ===");
            System.out.println("1. View stations");
            System.out.println("2. View trains and schedules");
            System.out.println("3. Apply delay to a train");
            System.out.println("4. Check track conflict at station");
            System.out.println("5. Resolve track conflict");
            if ("ADMIN".equalsIgnoreCase(loggedInRole)) {
                System.out.println("6. [ADMIN] Add station");
                System.out.println("7. [ADMIN] Update station tracks");
                System.out.println("8. [ADMIN] Delete station");
                System.out.println("9. [ADMIN] Add train");
                System.out.println("10. [ADMIN] Update train schedule");
                System.out.println("11. [ADMIN] Delete train");
            }
            System.out.println("12. Generate report (Markdown)");
            System.out.println("13. View recorded conflicts");
            System.out.println("0. Exit");
            System.out.print("Option: ");
            String choice = scanner.nextLine().trim();

            switch (choice) {
                case "1" -> {
                    out.println("GET_STATIONS");
                    System.out.println("Server: " + in.readLine());
                }
                case "2" -> {
                    out.println("GET_TRAINS");
                    System.out.println("Server: " + in.readLine());
                }
                case "3" -> {
                    System.out.println("Train code (e.g. IR1632): ");
                    String trainCode = scanner.nextLine().trim();
                    System.out.print("From station ID: ");
                    String stationID = scanner.nextLine().trim();
                    System.out.print("Delay minutes: ");
                    String minutes = scanner.nextLine().trim();

                    out.println("APPLY_DELAY|" + trainCode + "|" + stationID + "|" + minutes);
                    System.out.println("Server: " + in.readLine());
                }
                case "4" -> {
                    System.out.print("Station ID: ");
                    String stationID = scanner.nextLine().trim();
                    System.out.print("Time (HH:mm, e.g. 14:30): ");
                    String time = scanner.nextLine().trim();

                    out.println("CHECK_CONFLICT|" + stationID + "|" + time);
                    System.out.println("Server: " + in.readLine());
                }
                case "5" -> {
                    System.out.print("Station ID: ");
                    String stationId = scanner.nextLine().trim();
                    System.out.print("Train code to delay: ");
                    String trainCode = scanner.nextLine().trim();
                    System.out.print("Conflict time (HH:mm): ");
                    String time = scanner.nextLine().trim();
                    System.out.print("Extra delay minutes: ");
                    String extraMinutes = scanner.nextLine().trim();

                    out.println("RESOLVE_CONFLICT|" + stationId + "|" + trainCode + "|" + time + "|" + extraMinutes);
                    System.out.println("Server: " + in.readLine());
                }
                case "6" -> {
                    System.out.print("Station name: ");
                    String stationName = scanner.nextLine().trim();
                    System.out.print("Total tracks: ");
                    String totalTracks = scanner.nextLine().trim();

                    out.println("ADD_STATION|" + stationName + "|" + totalTracks);
                    System.out.println("Server: " + in.readLine());
                }
                case "7" -> {
                    System.out.print("Station ID: ");
                    String stationId = scanner.nextLine().trim();
                    System.out.print("New total tracks: ");
                    String newTotalTracks = scanner.nextLine().trim();

                    out.println("UPDATE_STATION|" + stationId + "|" + newTotalTracks);
                    System.out.println("Server: " + in.readLine());
                }
                case "8" -> {
                    System.out.print("Station ID to delete: ");
                    String stationId = scanner.nextLine().trim();

                    out.println("DELETE_STATION|" + stationId);
                    System.out.println("Server: " + in.readLine());
                }
                case "9" -> {
                    System.out.print("Train code (e.g. IR1741): ");
                    String trainCode = scanner.nextLine().trim();
                    String stopsPayload = readStopsInput(scanner);
                    if (stopsPayload == null) {
                        continue;
                    }

                    out.println("ADD_TRAIN|" + trainCode + "|" + stopsPayload);
                    System.out.println("Server: " + in.readLine());
                }
                case "10" -> {
                    System.out.print("Train code to update (e.g. IR1741): ");
                    String trainCode = scanner.nextLine().trim();
                    String stopsPayload = readStopsInput(scanner);
                    if (stopsPayload == null) {
                        continue;
                    }

                    out.println("UPDATE_TRAIN|" + trainCode + "|" + stopsPayload);
                    System.out.println("Server: " + in.readLine());
                }
                case "11" -> {
                    System.out.print("Train code to delete (e.g. IR1741): ");
                    String trainCode = scanner.nextLine().trim();

                    out.println("DELETE_TRAIN|" + trainCode);
                    System.out.println("Server: " + in.readLine());
                }
                case "12" -> {
                    System.out.print("Report scope (DAILY / WEEKLY): ");
                    String period = scanner.nextLine().trim().toUpperCase();

                    out.println("GENERATE_REPORT|" + period);
                    System.out.println("Server: " + in.readLine());
                }
                case "13" -> {
                    out.println("GET_CONFLICTS");
                    System.out.println("Server: " + in.readLine());
                }
                case "0" -> {
                    out.println("EXIT");
                    System.out.println("Server: " + in.readLine());
                    return;
                }
                default -> System.out.println("Invalid option");
            }
        }
    }

    public void start() {
        try (
                Socket socket = new Socket(host, port);
                BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
                PrintWriter out = new PrintWriter(socket.getOutputStream(), true);
                Scanner scanner = new Scanner(System.in)
        ) {
            String welcome = in.readLine();
            System.out.println("Server: " + welcome);

            if (!handleAuthMenu(scanner, in, out)) {
                out.println("EXIT");
                return;
            }

            handleMainMenu(scanner, in, out);
        } catch (IOException e) {
            System.err.println("Connection error: " + e.getMessage());
        }
    }

    public static void main(String[] args) {
        new RailwayClient().start();
    }
}