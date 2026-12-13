# Project Specification: Blizhe

This document provides a comprehensive technical overview of the Blizhe project, covering both the backend server and the Android client.

---

## 1. Backend (server/server.py)

### Overview
A lightweight, standalone Python server using `http.server` and `threading` to facilitate local social discovery and communication for users on the same Wi-Fi network.

### Core Functionality
- **Discovery:** Proximity-based user discovery using the Haversine formula to find users based on their GPS coordinates.
- **Communication:** One-on-one text messaging via a session-based chat system.
- **User Profiles:** Manages user identities, including names, ages, bios, and avatars (SVG presets or JPEG uploads).
- **Privacy & Safety:** Implementation of user blocking and reporting mechanisms.
- **Demo Mode:** Includes "seed" users to allow for immediate testing without registration.

### API Specification

**Base URL:** `http://<server_ip>:8765/api/v1/`  
**Authentication:** Most endpoints require an `Authorization: Bearer <token>` header.

#### Authentication & Session
- `POST /register`: Initiates registration (requires email/password).
- `POST /register/confirm`: Confirms registration via a 4-digit code (Default: `1234`).
- `POST /login`: Authenticates user and returns a session token.
- `POST /logout`: Terminates the current session.

#### User Management
- `GET /users/feed`: Discovers nearby users. **Requires** `lat` and `lon` query parameters.
- `GET /users/me`: Fetches current user's profile.
- `PUT/PATCH /users/me`: Updates profile (name, age, bio).
- `POST /users/me/location`: Updates user's current GPS coordinates.
- `PUT /users/me/avatar`: Sets a predefined SVG avatar preset.
- `POST /users/me/avatar`: Uploads a JPEG profile photo.
- `GET /users/{user_id}`: Fetches profile for a specific user.
- `POST /users/{user_id}/block`: Blocks a user.
- `DELETE /users/{user_id}/block`: Unblocks a user.
- `POST /users/{user_id}/reports`: Reports a user (reasons: `spam`, `insult`, `fake`, `other`).
- `GET /users/blocked`: Lists all blocked users.

#### Messaging
- `GET /chats`: Lists all active chat conversations for the user.
- `POST /chats`: Starts a new chat with a `target_user_id`.
- `GET /chats/{chat_id}/messages`: Retrieves chat history (paginated using `cursor`).
- `POST /chats/{chat_id}/messages`: Sends a text message.
- `GET /chats/{chat_id}/poll`: Polling endpoint to fetch new messages since `after_id`.

---

## 2. Android Client (app/)

### Overview
A modern Android application built with **Jetpack Compose** following the **MVVM (Model-View-ViewModel)** architecture.

### Architecture & State Management
- **Architecture:** Uses a single `AppViewModel` to manage the entire application state, ensuring a single source of truth for the UI.
- **UI Framework:** Fully declarative UI built with **Jetpack Compose**.
- **State Management:** The `AppViewModel` holds multiple `mutableStateOf` properties representing:
    - Current active `Screen`.
    - Current user's profile (`me`).
    - The discovery feed (`feed`).
    - Chat lists and active chat messages (`chats`, `messages`, `chatId`).
    - User-specific UI states like `busy`, `notice`, `awaitingCode`, and `restoring`.
- **Navigation:** A custom stack-based navigation system is implemented within the `AppViewModel`, allowing for "Go to" (push) and "Back" (pop) operations.
- **Networking:** 
    - **`Backend` Interface:** Decouples UI logic from networking.
    - **`RemoteBackend`:** Implements RESTful API calls using `HttpURLConnection` and `JSONObject`.
    - **`FakeBackend`:** Provides a local mock implementation for testing/demo purposes.

### Data Models
- **`Person`**: Represents a user (ID, name, age, bio, avatar/photo, location, online status).
- **`Message`**: A text message (ID, sender ID, text, timestamp).
- **`ChatPreview`**: A summary for the chat list (chat ID, peer profile, last message text, unread count).
- **`Look`**: Color configuration for SVG avatars.
- **`AvatarPreset`**: A combination of a preset ID and a visual `Look`.

### Key User Flows
1.  **Authentication:** A two-step process (Registration $\rightarrow$ Code Confirmation) or direct Login. Sessions are persisted via `SessionStore`.
2.  **Discovery (The Feed):** The app captures the user's location and fetches a paginated list of nearby users. As the user scrolls, it fetches more using a `cursor`.
3.  **Messaging:**
    - Users can initiate a chat with a profile.
    - The client uses **polling** (`poll` endpoint) to fetch new messages in an active chat without requiring a continuous socket connection.
4.  **Profile Customization:** Users can upload JPEG photos or select from a list of SVG-based color/look presets.
5.  **Social Safety:** Users can block people (which removes them from the feed and chats) or report them for moderation.
