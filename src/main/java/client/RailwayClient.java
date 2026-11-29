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


}
