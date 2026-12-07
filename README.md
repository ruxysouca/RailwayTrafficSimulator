# Railway Traffic Simulator

A client-server `java` application designed to simulate railway traffic, manage train schedules across stations, propagate delays dynamically, and detect track capacity conflicts.

## Project Goals
- **Client-Server Architecture:** Multi-threaded TCP server (`server.RailwayServer`) communicating with console clients (`client.RailwayClient`) over sockets using a pipe-delimited text protocol (`COMMAND|param1|param2`).
- **Database Persistence & Reinitialization:** Relational data storage using PostgreSQL (`stations`, `trains`, `train_stops`, `users`, and `conflicts`), initialized from `src/main/resources/schema.sql`. On server startup, `network_init.json` is imported atomically in a single transaction only if the database has no stations; subsequent restarts preserve existing database state without duplicating records.
- **Role-Based Access Control:** Separate privileges for `ADMIN` (station and train CRUD, schedule updates) and `OPERATOR` (traffic monitoring, delay injection, conflict resolution).
- **Transactional Integrity:** Composite operations (JSON import, train creation/schedule updates, delay updates, and conflict resolution) execute inside JDBC transactions (`setAutoCommit(false)` / `commit()` / `rollback()`) with synchronized server state.
- **Delay Propagation & Conflict Detection:** Automatic recalculation of downstream arrival/departure times within the `00:00–23:59` day boundary and real-time verification of station track occupancy.
- **Automated Reporting:** Generation of structured `DAILY` and `WEEKLY` simulation reports in Markdown format (`reports/`), highlighting delays and critical track conflicts.

## Communication Protocol
All client requests are single-line pipe-delimited commands and return either `OK|<COMMAND>|...` or `ERROR|<message>`:

| Command | Role | Format | Description |
| :--- | :--- | :--- | :--- |
| `LOGIN` | Public | `LOGIN\|username\|password` | Authenticates user and starts session |
| `REGISTER` | Public / Admin | `REGISTER\|username\|password[\|ROLE]` | Registers `OPERATOR` (or `ADMIN` if caller is `ADMIN`) |
| `GET_STATIONS` | Operator / Admin | `GET_STATIONS` | Lists all stations (`id,name,totalTracks`) |
| `GET_TRAINS` | Operator / Admin | `GET_TRAINS` | Lists all trains with recalculated schedules and delays |
| `APPLY_DELAY` | Operator / Admin | `APPLY_DELAY\|trainCode\|fromStationId\|minutes` | Propagates delay downstream if within `00:00–23:59` |
| `CHECK_CONFLICT` | Operator / Admin | `CHECK_CONFLICT\|stationId\|HH:mm` | Checks if occupying trains exceed `totalTracks` |
| `RESOLVE_CONFLICT` | Operator / Admin | `RESOLVE_CONFLICT\|stationId\|trainCode\|HH:mm\|extraMin` | Delays train and persists conflict record transactionally |
| `GET_CONFLICTS` | Operator / Admin | `GET_CONFLICTS` | Lists recorded track conflicts |
| `ADD_STATION` | Admin | `ADD_STATION\|name\|totalTracks` | Creates a new station |
| `UPDATE_STATION` | Admin | `UPDATE_STATION\|stationId\|newTotalTracks` | Updates station track capacity |
| `DELETE_STATION` | Admin | `DELETE_STATION\|stationId` | Deletes a station if not used in any train route |
| `ADD_TRAIN` | Admin | `ADD_TRAIN\|trainCode\|stId,arr,dep;stId,arr,dep` | Creates a train with validated chronological stops |
| `UPDATE_TRAIN` | Admin | `UPDATE_TRAIN\|trainCode\|stId,arr,dep;stId,arr,dep` | Replaces an existing train's schedule transactionally |
| `DELETE_TRAIN` | Admin | `DELETE_TRAIN\|trainCode` | Deletes a train and its stops |
| `GENERATE_REPORT` | Operator / Admin | `GENERATE_REPORT\|DAILY` (or `WEEKLY`) | Exports Markdown report to `reports/` |
| `EXIT` | Any | `EXIT` | Closes client session (`BYE\|Connection closed`) |

## Tech Stack
- **Language:** Java 21
- **Build Tool:** Maven
- **Database:** PostgreSQL 14+ (JDBC)
- **JSON Serialization:** Google Gson
- **Testing:** JUnit 5

## How to Run
1. Create the PostgreSQL database (`railway_traffic`), execute `src/main/resources/schema.sql`, and configure credentials in `src/main/resources/db.properties`.
2. Start the server by running `server.RailwayServer` (default port `5555`). On first startup with an empty database, `network_init.json` is automatically imported.
3. Start one or more clients by running `client.RailwayClient` and log in using the default accounts (`admin` / `admin123` or `operator1` / `op123`).

## Running Tests
Run the full JUnit 5 test suite (20 tests covering domain calculations, JSON validation, transactional import, Markdown report generation, RBAC, malformed commands, rollback safety, and concurrent TCP client-server communication):
```bash
mvn test