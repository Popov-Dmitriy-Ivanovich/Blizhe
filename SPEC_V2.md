# Project Specification: Blizhe (v2 - Thin Client Architecture)

This document provides a technical overview of the Blizhe project, updated to reflect the "Thin Client" architecture (Phase 0).

---

## 1. Backend (server/server.py)

### Overview
A lightweight, standalone Python server using `http.server` and `threading` to facilitate local social discovery and communication for users on the same Wi-Fi network.

### Core Functionality
- **Discovery:** Proximity-based user discovery using the Haversine formula.
- **Communication:** One-on-one text messaging via a session-based chat system.
- **User Profiles:** Manages user identities, including names, ages, bios, and avatars.
- **Privacy & Safety:** Implementation of user blocking and reporting mechanisms.
- **Demo Mode:** Includes "seed" users for immediate testing.

### API Specification

**Base URL:** `http://<server_ip>:8765/api/v1/`  
**Authentication:** Most endpoints require an `Authorization: Bearer <token>` header.

#### Authentication & Session
*Server-side state management is used for registration flows.*
- `POST /register`: Initiates registration. Returns registration status and current flow state.
- `POST /register/confirm`: Confirms registration via a 4-digit code.
- `POST /login`: Authenticates user and returns a session token.
- `POST /logout`: Terminates the current session.

#### User Management
- `GET /users/feed`: Discovers nearby users. **Returns the full consistent list of users in the current viewport/page.** Requires `lat` and `lon` query parameters.
- `GET /users/me`: Fetches current user's profile.
- `PUT/PATCH /users/me`: Updates profile (name, age, bio).
- `POST /users/me/location`: Updates user's current GPS coordinates.
- `PUT /users/me/avatar`: Sets a predefined SVG avatar preset.
- `POST /users/me/avatar`: Uploads a JPEG profile photo.
- `GET /users/{user_id}`: Fetches profile for a specific user.
- `POST /users/{user_id}/block`: Blocks a user. **Returns the updated `chats` and `feed` lists.**
- `DELETE /users/{user_id}/block`: Unblocks a user. **Returns the updated `chats` and `feed` lists.**
- `POST /users/{user_id}/reports`: Reports a user (reasons: `spam`, `insult`, `fake`, `other`).
- `GET /users/blocked`: Lists all blocked users.

#### Messaging
- `GET /chats`: Lists all active chat conversations for the user.
- `POST /chats`: Starts a new chat with a `target_user_id`. **Returns the updated `chats` list.**
- `GET /chats/{chat_id}/messages`: Retrieves chat history (paginated using `cursor`).
- `POST /chats/{chat_id}/messages`: Sends a text message. **Returns the updated `chats` list to refresh previews.**
- `GET /chats/{chat_id}/poll`: Polling endpoint to fetch new messages since `after_id`.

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
    - Manual list filtering, merging, and pagination management have been removed from the client.
    - Registration flow orchestration (e.g., `awaitingCode` state) has been moved to the backend.
- **Networking:** 
    - **`Backend` Interface:** Decouples UI logic from networking.
    - **`RemoteBackend`:** Implements RESTful API calls.
    - **`FakeBackend`:** Provides a local mock implementation for testing/demo purposes.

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
