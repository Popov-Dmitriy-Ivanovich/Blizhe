import hashlib
import math
import secrets
import sys
import threading
import uuid
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, List, Optional

import uvicorn
from fastapi import FastAPI, Depends, HTTPException, Response, Request
from fastapi.security import HTTPBearer, HTTPAuthorizationCredentials
from pydantic import BaseModel

ROOT = Path(__file__).resolve().parent
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

try:
    from . import db
except ImportError:  # running as a script: python server/server_v2.py
    import db

# --- Constants & Configuration ---
HOST = "0.0.0.0"
PORT = 8765
PHOTOS = ROOT / "photos"
CONFIRM_CODE = "1234"

PRESETS = {
    "f1": {"hair": "#E6B15A", "skin": "#F6C7AE", "shirt": "#F85888", "bg": "#FFD6E8"},
    "f2": {"hair": "#3C2A2A", "skin": "#F3C6AE", "shirt": "#C45A78", "bg": "#FFE4F0"},
    "f3": {"hair": "#A84848", "skin": "#F6D0C0", "shirt": "#E07A92", "bg": "#FFF0F4"},
    "f4": {"hair": "#6B3A2A", "skin": "#F0C0A4", "shirt": "#7A4EA3", "bg": "#F3E8FF"},
    "m1": {"hair": "#2A2420", "skin": "#E0B089", "shirt": "#3E6B8A", "bg": "#E7F0FA"},
    "m2": {"hair": "#4A3428", "skin": "#D7A888", "shirt": "#2F6B4F", "bg": "#E7F6EE"},
    "m3": {"hair": "#1E1E1E", "skin": "#C99878", "shirt": "#44556A", "bg": "#EEF2F6"},
    "m4": {"hair": "#8A4B22", "skin": "#E2B896", "shirt": "#8A5A44", "bg": "#F8EDE4"},
}
REASONS = {"spam", "insult", "fake", "other"}
REPLIES = [
    "О, привет! Ты тоже где-то рядом?",
    "Привет. Как проходит день?",
    "Звучит здорово. Расскажешь ещё?",
    "Я сейчас недалеко, пиши.",
]


# --- Helper Functions ---

def now_utc() -> str:
    return datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def haversine(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    radius = 6371.0
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dphi = math.radians(lat2 - lat1)
    dl = math.radians(lon2 - lon1)
    a = math.sin(dphi / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * radius * math.asin(math.sqrt(a))


def look_svg(look: dict) -> str:
    hair = look.get("hair", "#E6B15A")
    skin = look.get("skin", "#F3C3A8")
    shirt = look.get("shirt", "#1F6F78")
    bg = look.get("bg", "#FFD6E8")
    return f'''<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 200">
  <rect width="200" height="200" fill="{bg}"/>
  <circle cx="100" cy="168" r="70" fill="{shirt}"/>
  <circle cx="100" cy="78" r="46" fill="{hair}"/>
  <circle cx="100" cy="96" r="38" fill="{skin}"/>
  <circle cx="86" cy="96" r="4" fill="#3A2A28"/>
  <circle cx="114" cy="96" r="4" fill="#3A2A28"/>
</svg>'''


def get_preset_look(email: str) -> Dict[str, str]:
    options = [
        {"hair": "#E6B15A", "shirt": "#F85888", "bg": "#FFD6E8", "skin": "#F6C7AE"},
        {"hair": "#3C2A2A", "shirt": "#7A4EA3", "bg": "#F3E8FF", "skin": "#F3C6AE"},
        {"hair": "#A84848", "shirt": "#E07A92", "bg": "#FFF0F4", "skin": "#F6D0C0"},
        {"hair": "#2A2420", "shirt": "#3E6B8A", "bg": "#E7F0FA", "skin": "#E0B089"},
        {"hair": "#C47A2A", "shirt": "#2F6B4F", "bg": "#E7F6EE", "skin": "#F0C2A6"},
    ]
    idx = hashlib.sha256(email.encode()).digest()[0] % len(options)
    return options[idx]


# --- FastAPI App ---

app = FastAPI(title="Blizhe API (v2)")
security = HTTPBearer()


# --- Dependencies ---

def get_db():
    return db.get_conn()


def get_current_user(conn, auth: HTTPAuthorizationCredentials) -> Dict[str, Any]:
    user_id = db.get_session_user_id(conn, auth.credentials)
    if not user_id:
        raise HTTPException(status_code=401, detail="Invalid or missing token")
    user = db.get_user_by_id(conn, user_id)
    if not user:
        raise HTTPException(status_code=401, detail="User not found")
    return user


# --- Helpers ---

def get_public_user(user: Dict[str, Any], lat: Optional[float] = None, lon: Optional[float] = None) -> Dict[str, Any]:
    rev = int(user.get("avatar_rev", 0))
    item = {
        "user_id": user["user_id"],
        "email": user.get("email"),
        "name": user["name"],
        "age": user["age"],
        "avatar_url": f"/assets/avatar/{user['user_id']}?v={rev}",
        "avatar_preset": user.get("avatar_preset"),
        "has_photo": bool(user.get("has_photo")),
        "avatar_rev": rev,
        "bio": user["bio"],
        "is_online": user.get("is_online", False),
        "look": user["look"],
        "lat": user.get("lat"),
        "lon": user.get("lon"),
        "distance_km": None
    }
    if lat is not None and lon is not None and user.get("lat") is not None and user.get("lon") is not None:
        km = haversine(lat, lon, user["lat"], user["lon"])
        item["distance_km"] = round(km, 2 if km < 10 else 1)
    return item


async def get_chats_for_user(conn, me: Dict[str, Any]) -> List[Dict[str, Any]]:
    rows = []
    for chat in db.get_user_chats(conn, me["user_id"]):
        peer_id = next((uid for uid in chat["members"] if uid != me["user_id"]), None)
        if not peer_id:
            continue
        if db.is_blocked(conn, me["user_id"], peer_id):
            continue

        peer = db.get_user_by_id(conn, peer_id)
        if not peer:
            continue

        messages = db.get_messages(conn, chat["chat_id"])
        last = messages[-1] if messages else None
        unread = sum(1 for m in messages if m["sender_id"] != me["user_id"] and not m["is_read"])
        rows.append({
            "chat_id": chat["chat_id"],
            "peer": get_public_user(peer),
            "last_message": None if not last else {
                "message_id": last["message_id"],
                "text": last["text"],
                "timestamp": last["timestamp"],
                "is_read": last["is_read"],
            },
            "unread_count": unread,
        })
    rows.sort(key=lambda x: (x["last_message"]["timestamp"] if x["last_message"] else ""), reverse=True)
    return rows


async def get_feed_for_user(conn, me: Dict[str, Any]) -> List[Dict[str, Any]]:
    blocked_uids = set()
    for blocker_id, blocked_id in db.blocked_pairs_for_user(conn, me["user_id"]):
        blocked_uids.add(blocked_id if blocker_id == me["user_id"] else blocker_id)

    rows = []
    for user in db.list_users(conn):
        if user["user_id"] == me["user_id"] or user["user_id"] in blocked_uids:
            continue
        if user.get("is_seed") or not user.get("has_location") or user.get("lat") is None or user.get("lon") is None:
            continue
        rows.append(get_public_user(user, me.get("lat"), me.get("lon")))
    rows.sort(key=lambda item: (item.get("distance_km", 9999), item["name"]))
    return rows


class LoginSchema(BaseModel):
    email: str
    password: str

class UserCreateSchema(BaseModel):
    email: str
    password: str

class UserConfirmSchema(BaseModel):
    email: str
    password: str
    code: str

class UserUpdateSchema(BaseModel):
    name: Optional[str] = None
    age: Optional[int] = None
    bio: Optional[str] = None

class LocationUpdateSchema(BaseModel):
    lat: float
    lon: float

class AvatarPresetSchema(BaseModel):
    preset: str

class ChatCreateSchema(BaseModel):
    target_user_id: str

class MessageSchema(BaseModel):
    text: str

class ChatPollSchema(BaseModel):
    after_id: int = 0

class ReportSchema(BaseModel):
    reason: str
    comment: Optional[str] = None

# --- Routes ---

@app.get("/api/v1/health")
def health_check():
    return {"ok": True}

@app.post("/api/v1/register")
async def register(req: UserCreateSchema, conn=Depends(get_db)):
    email = req.email.strip().lower()
    if "@" not in email or "." not in email.split("@")[-1]:
        raise HTTPException(status_code=400, detail="Invalid email format")
    if db.get_user_by_email(conn, email):
        raise HTTPException(status_code=409, detail="Email already registered")

    salt = secrets.token_hex(8)
    db.set_pending(conn, email, salt, hashlib.sha256(f"{salt}:{req.password}".encode()).hexdigest(), now_utc())
    conn.commit()
    return {"confirmation_required": True}

@app.post("/api/v1/register/confirm")
async def confirm_register(req: UserConfirmSchema, conn=Depends(get_db)):
    email = req.email.strip().lower()
    if req.code != CONFIRM_CODE:
        raise HTTPException(status_code=400, detail="Invalid code")

    pending = db.get_pending(conn, email)
    if not pending or hashlib.sha256(f"{pending['salt']}:{req.password}".encode()).hexdigest() != pending["password_hash"]:
        raise HTTPException(status_code=400, detail="Invalid credentials or registration state")

    if db.get_user_by_email(conn, email):
        raise HTTPException(status_code=409, detail="Email already registered")

    salt = secrets.token_hex(8)
    new_user = {
        "user_id": str(uuid.uuid4()),
        "email": email,
        "password_hash": hashlib.sha256(f"{salt}:{req.password}".encode()).hexdigest(),
        "salt": salt,
        "name": email.split("@")[0][:40],
        "age": 18,
        "bio": "",
        "is_online": True,
        "is_seed": False,
        "lat": None,
        "lon": None,
        "has_location": False,
        "look": get_preset_look(email),
    }
    db.insert_user(conn, new_user)
    db.delete_pending(conn, email)
    token = secrets.token_urlsafe(24)
    db.create_session(conn, token, new_user["user_id"])
    conn.commit()
    return {"user_id": new_user["user_id"], "token": token}

@app.post("/api/v1/login")
async def api_login(req: LoginSchema, conn=Depends(get_db)):
    email = req.email.strip().lower()
    user = db.get_user_by_email(conn, email)
    if not user or not user.get("salt") or user["password_hash"] != hashlib.sha256(f"{user['salt']}:{req.password}".encode()).hexdigest():
        raise HTTPException(status_code=401, detail="Invalid email or password")

    token = secrets.token_urlsafe(24)
    db.create_session(conn, token, user["user_id"])
    conn.commit()
    return {"token": token, "user_id": user["user_id"]}

@app.post("/api/v1/logout")
async def api_logout(auth: HTTPAuthorizationCredentials = Depends(security), conn=Depends(get_db)):
    token = auth.credentials
    uid = db.get_session_user_id(conn, token)
    if uid:
        db.delete_session(conn, token)
        user = db.get_user_by_id(conn, uid)
        if user and not user.get("is_seed"):
            db.update_user(conn, uid, has_location=False, lat=None, lon=None)
        conn.commit()
    return {"ok": True}

@app.get("/api/v1/users/me")
def get_me(conn=Depends(get_db), auth: HTTPAuthorizationCredentials = Depends(security)):
    user = get_current_user(conn, auth)
    return get_public_user(user)

@app.patch("/api/v1/users/me")
async def update_me(req: UserUpdateSchema, conn=Depends(get_db), auth: HTTPAuthorizationCredentials = Depends(security)):
    user = get_current_user(conn, auth)
    fields = {}
    if req.name is not None:
        fields["name"] = req.name.strip()
    if req.age is not None:
        fields["age"] = req.age
    if req.bio is not None:
        fields["bio"] = req.bio.strip()
    if fields:
        db.update_user(conn, user["user_id"], **fields)
        conn.commit()
        user = db.get_user_by_id(conn, user["user_id"])
    return get_public_user(user)

@app.post("/api/v1/users/me/location")
async def update_location(req: LocationUpdateSchema, conn=Depends(get_db), auth: HTTPAuthorizationCredentials = Depends(security)):
    user = get_current_user(conn, auth)
    if not (-90 <= req.lat <= 90 and -180 <= req.lon <= 180):
        raise HTTPException(status_code=400, detail="Coordinates out of range")

    db.update_user(conn, user["user_id"], lat=req.lat, lon=req.lon, has_location=True)
    conn.commit()
    return {"ok": True}

@app.put("/api/v1/users/me/avatar")
async def set_preset(req: AvatarPresetSchema, conn=Depends(get_db), auth: HTTPAuthorizationCredentials = Depends(security)):
    user = get_current_user(conn, auth)
    preset_id = req.preset
    if preset_id not in PRESETS:
        raise HTTPException(status_code=400, detail="Invalid preset")

    db.update_user(conn, user["user_id"],
                   avatar_preset=preset_id, has_photo=False,
                   avatar_rev=int(user.get("avatar_rev", 0)) + 1)
    conn.commit()
    return get_public_user(db.get_user_by_id(conn, user["user_id"]))

@app.post("/api/v1/users/me/avatar")
async def set_photo(request: Request, auth: HTTPAuthorizationCredentials = Depends(security), conn=Depends(get_db)):
    user = get_current_user(conn, auth)
    file = await request.body()
    if len(file) == 0 or len(file) > 1_500_000:
        raise HTTPException(status_code=400, detail="Invalid file size")
    if not file.startswith(b"\xff\xd8"):
        raise HTTPException(status_code=400, detail="Invalid JPEG")

    PHOTO_FILE = PHOTOS / f"{user['user_id']}.jpg"
    PHOTOS.mkdir(exist_ok=True)
    PHOTO_FILE.write_bytes(file)

    db.update_user(conn, user["user_id"], has_photo=True, avatar_rev=int(user.get("avatar_rev", 0)) + 1)
    conn.commit()
    return get_public_user(db.get_user_by_id(conn, user["user_id"]))

@app.get("/api/v1/users/feed")
async def get_feed(
    lat: float,
    lon: float,
    cursor: int = 0,
    limit: int = 20,
    conn=Depends(get_db),
    auth: HTTPAuthorizationCredentials = Depends(security)
):
    me = get_current_user(conn, auth)
    db.update_user(conn, me["user_id"], lat=lat, lon=lon, has_location=True)
    conn.commit()
    me = db.get_user_by_id(conn, me["user_id"])

    rows = await get_feed_for_user(conn, me)
    page = rows[cursor:cursor + limit]
    next_cursor = cursor + limit if cursor + limit < len(rows) else None
    return {"users": page, "next_cursor": next_cursor}

@app.get("/api/v1/users/blocked")
def api_get_blocked(conn=Depends(get_db), auth: HTTPAuthorizationCredentials = Depends(security)):
    me = get_current_user(conn, auth)
    blocked_uids = set()
    for blocker_id, blocked_id in db.blocked_pairs_for_user(conn, me["user_id"]):
        blocked_uids.add(blocked_id if blocker_id == me["user_id"] else blocker_id)

    rows = []
    for uid in blocked_uids:
        user = db.get_user_by_id(conn, uid)
        if user:
            rows.append(get_public_user(user))
    return {"users": rows}

@app.get("/api/v1/users/{user_id}")
def get_user_detail(user_id: str, conn=Depends(get_db), auth: HTTPAuthorizationCredentials = Depends(security)):
    me = get_current_user(conn, auth)
    user = db.get_user_by_id(conn, user_id)
    if not user:
        raise HTTPException(status_code=404, detail="User not found")

    if db.is_blocked(conn, me["user_id"], user_id):
        raise HTTPException(status_code=403, detail="User is blocked")

    return get_public_user(user, me.get("lat"), me.get("lon"))

@app.post("/api/v1/users/{user_id}/block")
async def block_user(user_id: str, conn=Depends(get_db), auth: HTTPAuthorizationCredentials = Depends(security)):
    me = get_current_user(conn, auth)
    if user_id == me["user_id"]:
        raise HTTPException(status_code=400, detail="Can't block yourself")

    if not db.get_user_by_id(conn, user_id):
        raise HTTPException(status_code=404, detail="User not found")

    if not db.is_blocked(conn, me["user_id"], user_id):
        db.add_block(conn, me["user_id"], user_id, now_utc())
        conn.commit()

    return {
        "ok": True,
        "updated_chats": await get_chats_for_user(conn, me),
        "updated_feed": await get_feed_for_user(conn, me)
    }

@app.delete("/api/v1/users/{user_id}/block")
async def unblock_user(user_id: str, conn=Depends(get_db), auth: HTTPAuthorizationCredentials = Depends(security)):
    me = get_current_user(conn, auth)
    db.remove_block(conn, me["user_id"], user_id)
    conn.commit()

    return {
        "ok": True,
        "updated_chats": await get_chats_for_user(conn, me),
        "updated_feed": await get_feed_for_user(conn, me)
    }

@app.post("/api/v1/users/{user_id}/reports")
def report_user(user_id: str, req: ReportSchema, conn=Depends(get_db), auth: HTTPAuthorizationCredentials = Depends(security)):
    me = get_current_user(conn, auth)
    if user_id == me["user_id"]:
        raise HTTPException(status_code=400, detail="Can't report yourself")

    if not db.get_user_by_id(conn, user_id):
        raise HTTPException(status_code=404, detail="User not found")

    if req.reason not in REASONS:
        raise HTTPException(status_code=400, detail="Invalid reason")

    db.insert_report(conn, {
        "report_id": secrets.token_hex(8),
        "reporter_id": me["user_id"],
        "target_user_id": user_id,
        "reason": req.reason,
        "comment": req.comment or "",
        "created_at": now_utc(),
    })
    conn.commit()
    return {"ok": True}

@app.get("/api/v1/chats")
async def api_get_chats_list(conn=Depends(get_db), auth: HTTPAuthorizationCredentials = Depends(security)):
    me = get_current_user(conn, auth)
    return {"chats": await get_chats_for_user(conn, me), "next_cursor": None}

@app.post("/api/v1/chats")
async def api_create_chat(req: ChatCreateSchema, conn=Depends(get_db), auth: HTTPAuthorizationCredentials = Depends(security)):
    me = get_current_user(conn, auth)
    target_id = req.target_user_id
    if target_id == me["user_id"]:
        raise HTTPException(status_code=400, detail="Can't chat with yourself")

    if not db.get_user_by_id(conn, target_id):
        raise HTTPException(status_code=404, detail="Target user not found")

    if db.is_blocked(conn, me["user_id"], target_id):
        raise HTTPException(status_code=403, detail="You are blocked by the peer or you blocked the peer")

    existing_chat = db.find_chat_between(conn, me["user_id"], target_id)
    if existing_chat:
        return {"chat_id": existing_chat, "updated_chats": await get_chats_for_user(conn, me)}

    new_chat_id = str(uuid.uuid4())
    db.create_chat(conn, new_chat_id, [me["user_id"], target_id])
    conn.commit()

    return {
        "chat_id": new_chat_id,
        "updated_chats": await get_chats_for_user(conn, me)
    }

@app.post("/api/v1/chats/{chat_id}/messages")
async def api_send_message(chat_id: str, req: MessageSchema, conn=Depends(get_db), auth: HTTPAuthorizationCredentials = Depends(security)):
    me = get_current_user(conn, auth)
    chat = db.get_chat(conn, chat_id)
    if not chat or me["user_id"] not in chat["members"]:
        raise HTTPException(status_code=404, detail="Chat not found")

    peer_id = next((uid for uid in chat["members"] if uid != me["user_id"]), None)
    if db.is_blocked(conn, me["user_id"], peer_id):
        raise HTTPException(status_code=403, detail="You are blocked by the peer or you blocked the peer")

    message = db.insert_message(conn, chat_id, me["user_id"], req.text.strip()[:2000], now_utc(), True)
    conn.commit()

    # Auto-reply for demo users
    peer = db.get_user_by_id(conn, peer_id)
    if peer and peer.get("is_seed"):
        threading.Thread(target=schedule_auto_reply, args=(chat_id, peer_id), daemon=True).start()

    return {
        "message": message,
        "updated_chats": await get_chats_for_user(conn, me)
    }

def schedule_auto_reply(chat_id: str, peer_id: str):
    import time
    time.sleep(1.2)
    # Own connection: the request's connection may be busy or closed by then.
    conn = db.connect(db.DB_PATH)
    try:
        chat = db.get_chat(conn, chat_id)
        if not chat or peer_id not in chat["members"]:
            return

        next_id = db.get_next_message_id(conn)
        db.insert_message(conn, chat_id, peer_id, REPLIES[next_id % len(REPLIES)], now_utc(), False)
        db.set_next_message_id(conn, next_id + 1)
        conn.commit()
    finally:
        conn.close()

@app.get("/api/v1/chats/{chat_id}/messages")
def api_get_messages(chat_id: str, after_id: int = 0, before_id: Optional[int] = None, limit: int = 20, conn=Depends(get_db), auth: HTTPAuthorizationCredentials = Depends(security)):
    me = get_current_user(conn, auth)
    chat = db.get_chat(conn, chat_id)
    if not chat or me["user_id"] not in chat["members"]:
        raise HTTPException(status_code=404, detail="Chat not found")

    # Mark as read
    db.mark_messages_read(conn, chat_id, me["user_id"])
    conn.commit()

    pool = [m for m in db.get_messages(conn, chat_id) if m["message_id"] > after_id and (before_id is None or m["message_id"] < before_id)]
    page = pool[-limit:] if limit > 0 else pool
    # next_cursor указывает на самое старое сообщение страницы: клиент передаёт его в before_id,
    # чтобы подгрузить более старые сообщения.
    next_cursor = page[0]["message_id"] if len(pool) > len(page) else None
    return {"messages": page, "next_cursor": next_cursor}

@app.get("/api/v1/chats/{chat_id}/poll")
def api_poll_messages(chat_id: str, after_id: int = 0, conn=Depends(get_db), auth: HTTPAuthorizationCredentials = Depends(security)):
    me = get_current_user(conn, auth)
    chat = db.get_chat(conn, chat_id)
    if not chat or me["user_id"] not in chat["members"]:
        raise HTTPException(status_code=404, detail="Chat not found")

    fresh = [m for m in db.get_messages(conn, chat_id) if m["message_id"] > after_id]
    if fresh:
        db.mark_messages_read(conn, chat_id, me["user_id"])
        conn.commit()
    return {"messages": fresh}

@app.get("/assets/avatar/{user_id}")
def get_avatar_asset(user_id: str, conn=Depends(get_db)):
    user = db.get_user_by_id(conn, user_id)
    if not user:
        raise HTTPException(status_code=404)

    photo_path = PHOTOS / f"{user_id}.jpg"

    if user.get("has_photo") and photo_path.exists():
        content = photo_path.read_bytes()
        return Response(content=content, media_type="image/jpeg")
    else:
        preset_id = user.get("avatar_preset", "f1")
        look = PRESETS.get(preset_id, PRESETS["f1"])
        return Response(content=look_svg(look), media_type="image/svg+xml")

@app.on_event("startup")
def startup_event():
    conn = db.get_conn()
    if not db.list_users(conn):
        # First launch on an empty database: seed demo data.
        db.seed_db(conn)

@app.on_event("shutdown")
def shutdown_event():
    db.get_conn().commit()

if __name__ == "__main__":
    uvicorn.run(app, host=HOST, port=PORT)