# Project Specification: Blizhe (v2 - Thin Client Architecture)

This document provides a technical overview of the Blizhe project, updated to reflect the "Thin Client" architecture (Phase 0).

---

## 1. Backend (server/server_v2.py)

### Overview
A lightweight Python server built with **FastAPI** and **uvicorn** to facilitate local social discovery and communication for users on the same Wi-Fi network. State is persisted to a **SQLite** database (`server/blizhe.db`, schema and queries in `server/db.py`); on first launch an empty database is seeded with demo data.

### Core Functionality
- **Discovery:** Proximity-based user discovery using the Haversine formula.
- **Communication:** One-on-one text messaging via a session-based chat system.
- **User Profiles:** Manages user identities, including names, ages, bios, and avatars.
- **Privacy & Safety:** Implementation of user blocking and reporting mechanisms.
- **Demo Mode:** Includes "seed" users for immediate testing.

### API Specification

**Base URL:** `http://<server_ip>:8765/api/v1/`  
**Authentication:** Most endpoints require an `Authorization: Bearer <token>` header.

#### Service & Health
- `GET /health`: Returns `{"ok": true}`. No authentication required.

#### Authentication & Session
*Server-side state management is used for registration flows.*
- `POST /register`: Initiates registration. Returns `{"confirmation_required": true}`. Rejects invalid email format (400) and duplicate emails (409).
- `POST /register/confirm`: Confirms registration with email, password, and the fixed 4-digit code `1234`. **Returns `user_id` and session `token`** (user is logged in immediately).
- `POST /login`: Authenticates user and returns a session `token` and `user_id`.
- `POST /logout`: Terminates the current session. Also clears the user's stored location (`has_location=false`, `lat`/`lon` set to `null`).

#### User Management
- `GET /users/feed`: Discovers nearby users. Requires `lat` and `lon` query parameters; supports pagination via `cursor` (default `0`) and `limit` (default `20`). Returns `{"users": [...], "next_cursor": <int|null>}`. The feed excludes seed users, users without a stored location, and blocked users; results are sorted by distance. **The endpoint also updates the caller's stored location.**
- `GET /users/me`: Fetches current user's profile.
- `PATCH /users/me`: Updates profile (name, age, bio). Returns the updated profile.
- `POST /users/me/location`: Updates user's current GPS coordinates. Validates coordinate ranges (400 if out of range).
- `PUT /users/me/avatar`: Sets a predefined SVG avatar preset (`f1`–`f4`, `m1`–`m4`; 400 on invalid preset). Returns the updated profile.
- `POST /users/me/avatar`: Uploads a JPEG profile photo as the raw request body. Validated: non-empty, max 1.5 MB, must start with the JPEG magic bytes (400 otherwise). Returns the updated profile.
- `GET /users/{user_id}`: Fetches profile for a specific user (404 if not found, **403 if the user is blocked**). Includes `distance_km` when both locations are known.
- `POST /users/{user_id}/block`: Blocks a user. **Returns `{"ok": true, "updated_chats": [...], "updated_feed": [...]}`.**
- `DELETE /users/{user_id}/block`: Unblocks a user. **Returns `{"ok": true, "updated_chats": [...], "updated_feed": [...]}`.** Idempotent when the user was not blocked.
- `POST /users/{user_id}/reports`: Reports a user. Body: `reason` (one of `spam`, `insult`, `fake`, `other`; 400 otherwise) and optional `comment`.
- `GET /users/blocked`: Lists all blocked users (both directions: users I blocked and users who blocked me).

#### Messaging
- `GET /chats`: Lists all active chat conversations for the user. Returns `{"chats": [...], "next_cursor": null}`. Chats with blocked peers are excluded.
- `POST /chats`: Starts a new chat with a `target_user_id`. **Returns `{"chat_id": ..., "updated_chats": [...]}`.** If a chat between the two users already exists, it is returned instead of creating a duplicate (403 if blocked, 400 for self-chat, 404 if target not found).
- `GET /chats/{chat_id}/messages`: Retrieves chat history. Paginated via `after_id`, `before_id`, and `limit` (default `20`); returns the newest `limit` messages and a `next_cursor` pointing at the oldest message on the page (pass it as `before_id` to load older messages). **Marks incoming messages as read.**
- `POST /chats/{chat_id}/messages`: Sends a text message (trimmed, max 2000 chars). **Returns `{"message": ..., "updated_chats": [...]}` to refresh previews.** If the peer is a seed user, an automatic demo reply arrives ~1.2 seconds later.
- `GET /chats/{chat_id}/poll`: Polling endpoint to fetch new messages since `after_id`. Returns `{"messages": [...]}` and marks incoming messages as read.

#### Static Assets
- `GET /assets/avatar/{user_id}`: Serves the user's avatar — the uploaded JPEG photo if present, otherwise an SVG generated from the user's preset (default `f1`). No authentication required.

---

## 2. Android Client (app/)

### Overview
A modern Android application built with **Jetpack Compose** following the **MVVM (Model-View-ViewModel)** architecture, refactored to be a "thin client."

### Architecture & State Management
- **Architecture:** Uses a single `AppViewModel` acting as a **purely presentational layer**.
- **UI Framework:** Fully declarative UI built with **Jetpack Compose**.
- **State Management:** The `AppViewModel` holds state properties representing the UI state. It no longer contains business logic.
- **"Replace-on-Change" Strategy:** The client implements a "replace-on-change" strategy. Upon receiving a response from a mutation (e.g., after sending a message or blocking a user), the client replaces its entire local list (e.g., `chats` list, `feed` list) with the fresh data provided by the backend.
- **Simplified Logic:** 
    - Manual list filtering and merging have been removed from the client; the backend returns ready-to-display lists (`updated_chats`, `updated_feed`).
    - Cursor-based pagination is still handled by the client: the feed appends pages via `cursor`/`next_cursor`, and chat history loads older messages via `before_id`.
    - The registration flow is still two-step on the client (`register` → `confirmCode`); the backend only stores pending credentials between the two calls.
- **Networking:** 
    - **`Backend` Interface:** Decouples UI logic from networking.
    - **`RemoteBackend`:** Implements RESTful API calls (the only implementation in the app).

### Data Models
- **`Person`**: Represents a user (ID, name, age, bio, avatar/photo, location, online status).
- **`Message`**: A text message (ID, sender ID, text, timestamp).
- **`ChatPreview`**: A summary for the chat list (chat ID, peer profile, last message text, unread count).
- **`Look`**: Color configuration for SVG avatars.
- **`AvatarPreset`**: A combination of a preset ID and a visual `Look`.

### Key User Flows
1.  **Authentication:** A two-step process (Registration $\rightarrow$ Code Confirmation) or direct Login. The server manages the registration state.
2.  **Discovery (The Feed):** The app fetches a list of nearby users and displays them. The list is replaced entirely if updated.
3.  **Messaging:**
    - Users can initiate a chat.
    - Users send messages, and the client refreshes the chat list using the response.
    - Polling (`poll` endpoint) is used to fetch new messages.
4.  **Profile Customization:** Users can upload JPEG photos or select from a list of SVG-based color/look presets.
5.  **Social Safety:** Users can block/unblock people. The client immediately replaces the `chats` and `feed` lists with the response from the server.
