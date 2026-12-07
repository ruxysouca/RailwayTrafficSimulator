# Railway Traffic Simulator

A client-server `java` application designed to simulate railway traffic, manage train schedules across stations, propagate delays dynamically, and detect track capacity conflicts.

## Project Goals
- **Client-Server Architecture:** Multi-threaded TCP server communicating with console clients over sockets using a pipe-delimited text protocol (`COMMAND|param1|param2`).
- **Database Persistence & Reinitialization:** Relational data storage using PostgreSQL (`stations`, `trains`, `train_stops`, `users`, and `conflicts`). On startup, `network_init.json` is imported atomically in a single transaction only if the database is empty; subsequent restarts preserve existing database state without duplicating records.
- **Role-Based Access Control:** Separate privileges for `ADMIN` (station and train CRUD, schedule updates) and `OPERATOR` (traffic monitoring, delay injection, conflict resolution).
- **Transactional Integrity:** Composite operations (JSON import, train creation/schedule updates, delay updates, and conflict resolution) execute inside JDBC transactions (`setAutoCommit(false)` / `commit()` / `rollback()`) with synchronized server state.
- **Delay Propagation & Conflict Detection:** Automatic recalculation of downstream arrival/departure times within the `00:00–23:59` day boundary and real-time verification of station track occupancy.
- **Automated Reporting:** Generation of structured `DAILY` and `WEEKLY` simulation reports in Markdown format (`reports/`), highlighting delays and critical track conflicts.

## Tech Stack
- **Language:** Java 21
- **Build Tool:** Maven
- **Database:** PostgreSQL 14+ (JDBC)
- **JSON Serialization:** Google Gson
- **Testing:** JUnit 5

## How to Run
1. Configure database credentials in `src/main/resources/db.properties` and ensure PostgreSQL is running.
2. Start the server by running `server.RailwayServer` (default port `5555`).
3. Start one or more clients by running `client.RailwayClient` and log in using the default accounts (`admin` / `admin123` or `operator1` / `op123`).

## Running Tests
Run the full JUnit 5 test suite (18 tests covering domain calculations, JSON validation, Markdown report generation, RBAC, rollback safety, and concurrent TCP client-server communication):
```bash
mvn test