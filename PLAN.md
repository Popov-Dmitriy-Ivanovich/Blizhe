# Blizhe Improvement Plan

## Phase 0: Thin Client Migration (Highest Priority)
The current mobile application contains significant business and state management logic (e.g., manual list merging, filtering, and authentication flow orchestration). This phase aims to refactor the app to be a "thin client," where the backend serves as the single source of truth and handles complex state transitions.

### Objectives
- **Centralize State Management:** Move business logic (filtering, merging, pagination, auth state) from the mobile app to the backend.
- **Simplify Client Logic:** Transform the mobile app into a purely presentational layer that responds to backend data.
- **Improve Data Consistency:** Ensure the mobile app's view always reflects the exact state of the backend.

### Tasks
- [x] **Backend: Implement robust state-driven APIs**
  - [x] Refactor list endpoints (e.g., `/api/v1/chats`, `/api/v1/users/feed`) to provide complete, consistent views that allow the client to simply replace local state.
  - [x] Implement endpoints for all mutation actions (e.g., `block`, `unblock`, `send`) that return the updated context (e.g., updated chat lists) to the client.
  - [x] Move authentication/registration flow state (like `pendingEmail`) to the server-side session.
- [x] **Mobile: Refactor `AppViewModel` to simplify state management**
  - [x] Remove manual list filtering and merging logic (e.g., in `confirmBlock` and `refreshChat`).
  - [x] Move pagination and location tracking management to be driven strictly by backend responses.
  - [x] Remove intermediate "pending" states for authentication/registration from the ViewModel.
- [x] **Mobile: Shift to "Replace-on-Change" state strategy**
  - [x] Change the client implementation to replace entire local lists with the full data received from the backend after any mutation, rather than performing client-side patches.
- [x] **Mobile: Simplify UI orchestration**
  - [x] Reduce polling frequency and complex conditional logic in `BlizheApp.kt` by leveraging more efficient backend synchronization.

## Phase 1: Database Migration
The current implementation uses a JSON file (`store.json`) for data persistence. This is not scalable, lacks atomicity, and is prone to data corruption under high concurrency.


### Objectives
- **Transition to a Relational Database:** Move away from JSON-based storage to a structured relational model.
- **Data Integrity:** Implement schema constraints, foreign keys (e.g., for user/chat relationships), and proper data types.
- **Concurrency Support:** Leverage database ACID properties to replace manual `threading.Lock` mechanisms.

### Options
1.  **SQLite (Recommended for simple deployment):**
    - *Pros:* Zero configuration, single-file storage, extremely lightweight.
    - *Cons:* Limited concurrency compared to client-server databases.
    - *Target Use Case:* Small-scale local network deployment.
2.  **PostgreSQL (Recommended for scalability):**
    - *Pros:* High performance, advanced features, industry standard.
    - *Cons:* Requires a separate database server process.
    - *Target Use Case:* If the app moves beyond local network deployment.

### Tasks
- [x] **Define a proper SQL schema for Users, Chats, Messages, Blocks, and Reports.**
- [x] **Implement an ORM (e.g., SQLAlchemy) or a database abstraction layer.** (SQLite via stdlib `sqlite3`, data-access layer in `server/db.py`)
- [x] **Write a migration script to convert existing `store.json` data to the new SQL format.** (obsolete: `store.json` removed; on first launch the server seeds demo data into an empty database)
- [x] **Refactor `server/server.py` to use the new database layer.** (done in `server/server_v2.py`)

## Phase 2: Containerization
Currently, the server requires a manual Python environment setup.

### Objectives
- **Environment Consistency:** Ensure the server runs identically on any machine regardless of the local OS.
- **Simplified Deployment:** Enable one-command setup for users.

### Tasks
- [x] Create a `Dockerfile` to package the Python runtime, dependencies, and application code. (`server/Dockerfile`, python:3.12-slim)
- [x] Create a `docker-compose.yml` file to orchestrate the server and the database (if using PostgreSQL). (root `docker-compose.yml`; no DB service needed since SQLite is used)
- [x] Configure persistent volumes to ensure data survives container restarts. (bind mounts for `server/blizhe.db` and `server/photos/`)
- [x] Implement a health check in the Dockerfile. (`HEALTHCHECK` hitting `/api/v1/health`)
