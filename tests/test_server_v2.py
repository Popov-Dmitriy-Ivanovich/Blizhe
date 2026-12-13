import pytest
from fastapi.testclient import TestClient
import json
import threading
from pathlib import Path
import time

from server.server_v2 import app, DATA, STORE, seed_data, save_data, LOCK, PRESETS
import server.server_v2 as server_v2

client = TestClient(app)

@pytest.fixture(autouse=True)
def reset_data():
    # Backup current data
    if STORE.exists():
        original_data = json.loads(STORE.read_text(encoding="utf-8"))
    else:
        original_data = seed_data()
    
    # Reset to seed data
    with LOCK:
        new_data = seed_data()
        DATA.clear()
        DATA.update(new_data)
        # Clear sessions and pending to ensure isolation
        DATA["sessions"] = {}
        DATA["pending"] = {}
    
    yield
    
    # Restore
    with LOCK:
        DATA.clear()
        DATA.update(original_data)

def test_registration_and_login_flow():
    email = "test@example.com"
    password = "password123"
    
    # 1. Register
    resp = client.post("/api/v1/register", json={"email": email, "password": password})
    assert resp.status_code == 200
    assert resp.json()["confirmation_required"] is True
    
    # 2. Confirm Registration
    resp = client.post("/api/v1/register/confirm", json={
        "email": email,
        "password": password,
        "code": "1234"
    })
    assert resp.status_code == 200
    data = resp.json()
    assert "token" in data
    assert "user_id" in data
    token = data["token"]
    user_id = data["user_id"]
    
    # 3. Login with same credentials (should fail if already registered, but let's check login)
    # Actually, after registration, the user is already logged in (token is returned in confirm)
    # Let's check if we can login
    resp = client.post("/api/v1/login", json={"email": email, "password": password})
    assert resp.status_code == 200
    assert "token" in resp.json()

def test_user_profile_and_location():
    # 1. Register and Login to get a token
    email = "profile@example.com"
    password = "password123"
    client.post("/api/v1/register", json={"email": email, "password": password})
    resp = client.post("/api/v1/register/confirm", json={
        "email": email,
        "password": password,
        "code": "1234"
    })
    token = resp.json()["token"]
    headers = {"Authorization": f"Bearer {token}"}
    
    # 2. Update Profile
    resp = client.patch("/api/v1/users/me", json={
        "name": "New Name",
        "age": 30,
        "bio": "New Bio"
    }, headers=headers)
    assert resp.status_code == 200
    assert resp.json()["name"] == "New Name"
    assert resp.json()["age"] == 30
    assert resp.json()["bio"] == "New Bio"
    
    # 3. Update Location
    resp = client.post("/api/v1/users/me/location", json={
        "lat": 55.7522,
        "lon": 37.6352
    }, headers=headers)
    assert resp.status_code == 200
    
    # 4. Set Avatar Preset
    resp = client.put("/api/v1/users/me/avatar", json={"preset": "f1"}, headers=headers)
    assert resp.status_code == 200
    assert resp.json()["avatar_preset"] == "f1"

def test_discovery_feed():
    # 1. Register and Login
    email = "discover@example.com"
    password = "password123"
    client.post("/api/v1/register", json={"email": email, "password": password})
    resp = client.post("/api/v1/register/confirm", json={
        "email": email,
        "password": password,
        "code": "1234"
    })
    token = resp.json()["token"]
    headers = {"Authorization": f"Bearer {token}"}
    
    # 2. Update my location to be near some seed users
    client.post("/api/v1/users/me/location", json={"lat": 55.79, "lon": 37.62}, headers=headers)
    
    # 3. Get Feed
    resp = client.get("/api/v1/users/feed?lat=55.79&lon=37.62", headers=headers)
    assert resp.status_code == 200
    body = resp.json()
    assert isinstance(body["users"], list)
    assert body["next_cursor"] is None
    # Should contain some people (not seed users with no location)
    # Seed users:
    # 550e8400-e29b-41d4-a716-446655440000: lat 55.796, lon 37.622 (NEAR)
    # 550e8400-e29b-41d4-a716-446655440001: lat 55.820, lon 37.600 (NEAR-ish)
    # ...
    # The seed users in server_v2.py are NOT in the feed because they are seed users (is_seed=True)
    # wait, check server_v2.py line 245:
    # if user["user_id"] == me["user_id"] or user["user_id"] in blocked_uids: continue
    # if user.get("is_seed") or not user.get("has_location") or ...: continue
    # So seed users are NOT in the feed.
    # Let's add a non-seed user to the data in our test.
    
    with LOCK:
        new_user_id = "test-user-id-123"
        DATA["users"].append({
            "user_id": new_user_id,
            "email": "nonseed@example.com",
            "password_hash": "...",
            "salt": "...",
            "name": "NonSeed",
            "age": 25,
            "bio": "I am not seed",
            "is_online": True,
            "is_seed": False,
            "lat": 55.79,
            "lon": 37.62,
            "has_location": True,
            "look": PRESETS["f1"],
        })
    
    resp = client.get("/api/v1/users/feed?lat=55.79&lon=37.62", headers=headers)
    assert resp.status_code == 200
    feed = resp.json()["users"]
    assert any(u["user_id"] == new_user_id for u in feed)

def test_feed_pagination():
    """Feed is paginated with cursor/limit: page 1 has `limit` users and a next_cursor,
    the next page returns the rest and next_cursor=None."""
    email = "pager@example.com"
    password = "password123"
    client.post("/api/v1/register", json={"email": email, "password": password})
    resp = client.post("/api/v1/register/confirm", json={
        "email": email,
        "password": password,
        "code": "1234"
    })
    headers = {"Authorization": f"Bearer {resp.json()['token']}"}

    # Inject 5 non-seed users with location so they appear in the feed.
    with LOCK:
        for i in range(5):
            DATA["users"].append({
                "user_id": f"pager-user-{i}",
                "email": f"pager{i}@example.com",
                "password_hash": "...",
                "salt": "...",
                "name": f"Pager{i}",
                "age": 25,
                "bio": "pagination test",
                "is_online": True,
                "is_seed": False,
                "lat": 55.79 + i * 0.001,
                "lon": 37.62,
                "has_location": True,
                "look": PRESETS["f1"],
            })

    resp = client.get("/api/v1/users/feed?lat=55.79&lon=37.62&limit=2", headers=headers)
    assert resp.status_code == 200
    body = resp.json()
    assert len(body["users"]) == 2
    assert body["next_cursor"] == 2

    resp = client.get("/api/v1/users/feed?lat=55.79&lon=37.62&limit=2&cursor=2", headers=headers)
    body = resp.json()
    assert len(body["users"]) == 2
    assert body["next_cursor"] == 4
    first_ids_page1 = {u["user_id"] for u in client.get(
        "/api/v1/users/feed?lat=55.79&lon=37.62&limit=2", headers=headers
    ).json()["users"]}
    assert not first_ids_page1 & {u["user_id"] for u in body["users"]}

    resp = client.get("/api/v1/users/feed?lat=55.79&lon=37.62&limit=2&cursor=4", headers=headers)
    body = resp.json()
    assert len(body["users"]) == 1
    assert body["next_cursor"] is None

def test_messages_pagination():
    """Messages endpoint returns the newest `limit` messages; before_id loads older ones."""
    def create_user(email, password):
        client.post("/api/v1/register", json={"email": email, "password": password})
        resp = client.post("/api/v1/register/confirm", json={
            "email": email,
            "password": password,
            "code": "1234"
        })
        return resp.json()["token"], resp.json()["user_id"]

    token1, uid1 = create_user("mp1@example.com", "pass1")
    _, uid2 = create_user("mp2@example.com", "pass2")
    h1 = {"Authorization": f"Bearer {token1}"}

    chat_id = client.post("/api/v1/chats", json={"target_user_id": uid2}, headers=h1).json()["chat_id"]
    for i in range(25):
        resp = client.post(f"/api/v1/chats/{chat_id}/messages", json={"text": f"msg-{i}"}, headers=h1)
        assert resp.status_code == 200

    # Newest page: 20 messages, next_cursor points at the oldest message of the page.
    resp = client.get(f"/api/v1/chats/{chat_id}/messages?limit=20", headers=h1)
    body = resp.json()
    assert len(body["messages"]) == 20
    assert body["messages"][-1]["text"] == "msg-24"
    assert body["messages"][0]["text"] == "msg-5"
    assert body["next_cursor"] == body["messages"][0]["message_id"]

    # Older page via before_id: remaining 5 messages, no further cursor.
    resp = client.get(f"/api/v1/chats/{chat_id}/messages?limit=20&before_id={body['next_cursor']}", headers=h1)
    body = resp.json()
    assert len(body["messages"]) == 5
    assert body["messages"][0]["text"] == "msg-0"
    assert body["next_cursor"] is None

def test_messaging():
    # 1. Setup two users
    user1_email = "user1@example.com"
    user1_pass = "pass1"
    user2_email = "user2@example.com"
    user2_pass = "pass2"
    
    def create_user(email, password):
        client.post("/api/v1/register", json={"email": email, "password": password})
        resp = client.post("/api/v1/register/confirm", json={
            "email": email,
            "password": password,
            "code": "1234"
        })
        return resp.json()["token"], resp.json()["user_id"]

    token1, uid1 = create_user(user1_email, user1_pass)
    token2, uid2 = create_user(user2_email, user2_pass)
    
    h1 = {"Authorization": f"Bearer {token1}"}
    h2 = {"Authorization": f"Bearer {token2}"}
    
    # 2. Start a chat
    resp = client.post("/api/v1/chats", json={"target_user_id": uid2}, headers=h1)
    assert resp.status_code == 200
    chat_id = resp.json()["chat_id"]
    
    # 3. Send a message from user1 to user2
    resp = client.post(f"/api/v1/chats/{chat_id}/messages", json={"text": "Hello from user1!"}, headers=h1)
    assert resp.status_code == 200
    assert resp.json()["message"]["text"] == "Hello from user1!"
    
    # 4. Get messages for user2
    resp = client.get(f"/api/v1/chats/{chat_id}/messages?after_id=0", headers=h2)
    assert resp.status_code == 200
    messages = resp.json()["messages"]
    assert len(messages) == 1
    assert messages[0]["text"] == "Hello from user1!"
    assert messages[0]["sender_id"] == uid1
    last_message_id = messages[0]["message_id"]
    
    # 5. Send message from user2 to user1
    resp = client.post(f"/api/v1/chats/{chat_id}/messages", json={"text": "Hi user1!"}, headers=h2)
    assert resp.status_code == 200
    
    # 6. Poll for new messages for user1
    resp = client.get(f"/api/v1/chats/{chat_id}/poll?after_id={last_message_id}", headers=h1)
    assert resp.status_code == 200
    assert len(resp.json()["messages"]) == 1
    assert resp.json()["messages"][0]["text"] == "Hi user1!"

def test_blocking_and_unblocking():
    # 1. Setup two users
    user1_email = "blocker@example.com"
    user1_pass = "pass1"
    user2_email = "blocked@example.com"
    user2_pass = "pass2"
    
    def create_user(email, password):
        client.post("/api/v1/register", json={"email": email, "password": password})
        resp = client.post("/api/v1/register/confirm", json={
            "email": email,
            "password": password,
            "code": "1234"
        })
        return resp.json()["token"], resp.json()["user_id"]

    token1, uid1 = create_user(user1_email, user1_pass)
    token2, uid2 = create_user(user2_email, user2_pass)
    
    h1 = {"Authorization": f"Bearer {token1}"}
    h2 = {"Authorization": f"Bearer {token2}"}
    
    # 2. Block user2
    resp = client.post(f"/api/v1/users/{uid2}/block", headers=h1)
    assert resp.status_code == 200
    
    # 3. Check if user2 is in user1's blocked list
    resp = client.get("/api/v1/users/blocked", headers=h1)
    assert resp.status_code == 200
    assert any(u["user_id"] == uid2 for u in resp.json()["users"])
    
    # 4. Try to start a chat with blocked user (should fail)
    resp = client.post("/api/v1/chats", json={"target_user_id": uid2}, headers=h1)
    assert resp.status_code == 403
    
    # 5. Unblock
    resp = client.delete(f"/api/v1/users/{uid2}/block", headers=h1)
    assert resp.status_code == 200
    
    # 6. Try to start a chat again (should succeed)
    resp = client.post("/api/v1/chats", json={"target_user_id": uid2}, headers=h1)
    assert resp.status_code == 200

def test_reports():
    # 1. Setup two users
    user1_email = "reporter@example.com"
    user1_pass = "pass1"
    user2_email = "reported@example.com"
    user2_pass = "pass2"
    
    def create_user(email, password):
        client.post("/api/v1/register", json={"email": email, "password": password})
        resp = client.post("/api/v1/register/confirm", json={
            "email": email,
            "password": password,
            "code": "1234"
        })
        return resp.json()["token"], resp.json()["user_id"]

    token1, uid1 = create_user(user1_email, user1_pass)
    token2, uid2 = create_user(user2_email, user2_pass)
    
    h1 = {"Authorization": f"Bearer {token1}"}
    
    # 2. Report user2 for spam
    resp = client.post(f"/api/v1/users/{uid2}/reports", json={
        "reason": "spam",
        "comment": "Too much spam!"
    }, headers=h1)
    assert resp.status_code == 200
    
    # 3. Check if report was created
    with LOCK:
        assert len(DATA["reports"]) == 1
        assert DATA["reports"][0]["target_user_id"] == uid2
        assert DATA["reports"][0]["reason"] == "spam"

def test_health_check():
    resp = client.get("/api/v1/health")
    assert resp.status_code == 200
    assert resp.json() == {"ok": True}

def test_logout():
    # 1. Register and Login
    email = "logout@example.com"
    password = "password123"
    client.post("/api/v1/register", json={"email": email, "password": password})
    resp = client.post("/api/v1/register/confirm", json={
        "email": email,
        "password": password,
        "code": "1234"
    })
    token = resp.json()["token"]
    headers = {"Authorization": f"Bearer {token}"}
    
    # 2. Logout
    resp = client.post("/api/v1/logout", headers=headers)
    assert resp.status_code == 200
    
    # 3. Try to use token again (should fail)
    resp = client.get("/api/v1/users/me", headers=headers)
    assert resp.status_code == 401

def test_get_me():
    email = "me@example.com"
    password = "password123"
    client.post("/api/v1/register", json={"email": email, "password": password})
    resp = client.post("/api/v1/register/confirm", json={
        "email": email,
        "password": password,
        "code": "1234"
    })
    token = resp.json()["token"]
    headers = {"Authorization": f"Bearer {token}"}
    
    resp = client.get("/api/v1/users/me", headers=headers)
    assert resp.status_code == 200
    assert resp.json()["email"] == email

def test_get_user_detail():
    # 1. Register a user
    email = "detail@example.com"
    password = "password123"
    client.post("/api/v1/register", json={"email": email, "password": password})
    resp = client.post("/api/v1/register/confirm", json={
        "email": email,
        "password": password,
        "code": "1234"
    })
    user_id = resp.json()["user_id"]
    token = resp.json()["token"]
    headers = {"Authorization": f"Bearer {token}"}
    
    # 2. Get details
    resp = client.get(f"/api/v1/users/{user_id}", headers=headers)
    assert resp.status_code == 200
    assert resp.json()["user_id"] == user_id
    assert resp.json()["name"] == email.split("@")[0][:40]

def test_get_chats_list():
    # 1. Setup two users and a chat
    email1 = "chatlist1@example.com"
    pass1 = "pass1"
    email2 = "chatlist2@example.com"
    pass2 = "pass2"
    
    def create_user(email, password):
        client.post("/api/v1/register", json={"email": email, "password": password})
        resp = client.post("/api/v1/register/confirm", json={
            "email": email,
            "password": password,
            "code": "1234"
        })
        return resp.json()["token"], resp.json()["user_id"]

    token1, uid1 = create_user(email1, pass1)
    token2, uid2 = create_user(email2, pass2)
    
    h1 = {"Authorization": f"Bearer {token1}"}
    h2 = {"Authorization": f"Bearer {token2}"}

    client.post("/api/v1/chats", json={"target_user_id": uid2}, headers=h1)
    
    # 2. Get chats list
    resp = client.get("/api/v1/chats", headers=h1)
    assert resp.status_code == 200
    assert len(resp.json()["chats"]) >= 1
    assert resp.json()["chats"][0]["peer"]["user_id"] == uid2

def test_get_avatar_asset():
    # 1. Register a user
    email = "avatar@example.com"
    password = "password123"
    client.post("/api/v1/register", json={"email": email, "password": password})
    resp = client.post("/api/v1/register/confirm", json={
        "email": email,
        "password": password,
        "code": "1234"
    })
    user_id = resp.json()["user_id"]
    token = resp.json()["token"]
    
    # 2. Get avatar (SVG preset)
    resp = client.get(f"/assets/avatar/{user_id}")
    assert resp.status_code == 200
    assert "svg" in resp.headers["content-type"]

    # 3. Upload photo and get photo (JPEG)
    headers = {"Authorization": f"Bearer {token}"}
    
    # Create a dummy JPEG (starts with \xff\xd8)
    jpeg_data = b"\xff\xd8\xff\xe0\x00\x10JFIF\x00\x01\x01\x01\x01\x01\x00\x48"
    resp = client.post(f"/api/v1/users/me/avatar", content=jpeg_data, headers=headers)
    assert resp.status_code == 200
    
    resp = client.get(f"/assets/avatar/{user_id}")
    assert resp.status_code == 200
    assert "image/jpeg" in resp.headers["content-type"]

def test_no_duplicate_routes():
    """Every (method, path) pair must be registered exactly once."""
    seen = {}
    for route in app.routes:
        methods = getattr(route, "methods", None)
        if not methods:
            continue
        for method in methods:
            key = (method, route.path)
            assert key not in seen, f"Duplicate route registered: {method} {route.path}"
            seen[key] = route.endpoint.__name__

def test_block_returns_updated_chats_and_feed():
    """SPEC: POST /users/{id}/block returns updated chats and feed lists."""
    def create_user(email, password):
        client.post("/api/v1/register", json={"email": email, "password": password})
        resp = client.post("/api/v1/register/confirm", json={
            "email": email, "password": password, "code": "1234"
        })
        return resp.json()["token"], resp.json()["user_id"]

    token1, uid1 = create_user("blocker2@example.com", "pass1")
    token2, uid2 = create_user("blocked2@example.com", "pass2")
    h1 = {"Authorization": f"Bearer {token1}"}
    h2 = {"Authorization": f"Bearer {token2}"}

    # user2 sets a location so they can appear in user1's feed
    client.post("/api/v1/users/me/location", json={"lat": 55.75, "lon": 37.62}, headers=h2)
    # user1 starts a chat with user2
    chat_resp = client.post("/api/v1/chats", json={"target_user_id": uid2}, headers=h1)
    chat_id = chat_resp.json()["chat_id"]

    # Block: response must contain updated_chats and updated_feed
    resp = client.post(f"/api/v1/users/{uid2}/block", headers=h1)
    assert resp.status_code == 200
    body = resp.json()
    assert body["ok"] is True
    assert "updated_chats" in body and "updated_feed" in body
    # Blocked peer must be filtered out of both lists
    assert all(c["peer"]["user_id"] != uid2 for c in body["updated_chats"])
    assert all(u["user_id"] != uid2 for u in body["updated_feed"])

    # GET /chats must also exclude the blocked peer's chat
    resp = client.get("/api/v1/chats", headers=h1)
    assert resp.status_code == 200
    assert all(c["peer"]["user_id"] != uid2 for c in resp.json()["chats"])

    # Unblock: peer must be back in the feed
    resp = client.delete(f"/api/v1/users/{uid2}/block", headers=h1)
    assert resp.status_code == 200
    body = resp.json()
    assert body["ok"] is True
    assert any(u["user_id"] == uid2 for u in body["updated_feed"])
    # The pre-existing chat is visible again
    assert any(c["chat_id"] == chat_id for c in body["updated_chats"])

def test_unblock_idempotent_when_not_blocked():
    """DELETE block on a non-blocked user is a no-op that still returns lists."""
    def create_user(email, password):
        client.post("/api/v1/register", json={"email": email, "password": password})
        resp = client.post("/api/v1/register/confirm", json={
            "email": email, "password": password, "code": "1234"
        })
        return resp.json()["token"], resp.json()["user_id"]

    token1, uid1 = create_user("unblock1@example.com", "pass1")
    token2, uid2 = create_user("unblock2@example.com", "pass2")
    h1 = {"Authorization": f"Bearer {token1}"}

    resp = client.delete(f"/api/v1/users/{uid2}/block", headers=h1)
    assert resp.status_code == 200
    body = resp.json()
    assert body["ok"] is True
    assert "updated_chats" in body and "updated_feed" in body

def test_report_invalid_reason():
    """SPEC: reasons are limited to spam, insult, fake, other."""
    def create_user(email, password):
        client.post("/api/v1/register", json={"email": email, "password": password})
        resp = client.post("/api/v1/register/confirm", json={
            "email": email, "password": password, "code": "1234"
        })
        return resp.json()["token"], resp.json()["user_id"]

    token1, uid1 = create_user("rep1@example.com", "pass1")
    token2, uid2 = create_user("rep2@example.com", "pass2")
    h1 = {"Authorization": f"Bearer {token1}"}

    resp = client.post(f"/api/v1/users/{uid2}/reports", json={"reason": "not-a-reason"}, headers=h1)
    assert resp.status_code == 400
    with LOCK:
        assert len(DATA["reports"]) == 0
