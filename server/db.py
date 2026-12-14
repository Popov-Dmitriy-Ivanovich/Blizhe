import sqlite3
from pathlib import Path

DB_PATH = Path(__file__).resolve().parent / "blizhe.db"

SCHEMA = """
CREATE TABLE IF NOT EXISTS users (
    user_id       TEXT PRIMARY KEY,
    email         TEXT UNIQUE,
    password_hash TEXT,
    salt          TEXT,
    name          TEXT NOT NULL,
    age           INTEGER NOT NULL,
    bio           TEXT NOT NULL DEFAULT '',
    is_online     INTEGER NOT NULL DEFAULT 1,
    is_seed       INTEGER NOT NULL DEFAULT 0,
    lat           REAL,
    lon           REAL,
    has_location  INTEGER NOT NULL DEFAULT 0,
    hair          TEXT NOT NULL DEFAULT '#E6B15A',
    skin          TEXT NOT NULL DEFAULT '#F3C3A8',
    shirt         TEXT NOT NULL DEFAULT '#1F6F78',
    bg            TEXT NOT NULL DEFAULT '#FFD6E8',
    avatar_preset TEXT,
    has_photo     INTEGER NOT NULL DEFAULT 0,
    avatar_rev    INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS sessions (
    token    TEXT PRIMARY KEY,
    user_id  TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS chats (
    chat_id TEXT PRIMARY KEY
);

CREATE TABLE IF NOT EXISTS chat_members (
    chat_id TEXT NOT NULL REFERENCES chats(chat_id) ON DELETE CASCADE,
    user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    PRIMARY KEY (chat_id, user_id)
);

CREATE TABLE IF NOT EXISTS messages (
    message_id INTEGER PRIMARY KEY AUTOINCREMENT,
    chat_id    TEXT NOT NULL REFERENCES chats(chat_id) ON DELETE CASCADE,
    sender_id  TEXT NOT NULL REFERENCES users(user_id),
    text       TEXT NOT NULL,
    timestamp  TEXT NOT NULL,
    is_read    INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS blocks (
    blocker_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    blocked_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    created_at TEXT NOT NULL,
    PRIMARY KEY (blocker_id, blocked_id)
);

CREATE TABLE IF NOT EXISTS reports (
    report_id      TEXT PRIMARY KEY,
    reporter_id    TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    target_user_id TEXT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    reason         TEXT NOT NULL,
    comment        TEXT NOT NULL DEFAULT '',
    created_at     TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS pending_registrations (
    email         TEXT PRIMARY KEY,
    salt          TEXT NOT NULL,
    password_hash TEXT NOT NULL,
    created_at    TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS meta (
    key   TEXT PRIMARY KEY,
    value TEXT NOT NULL
);
"""

_conn: sqlite3.Connection | None = None


def get_conn() -> sqlite3.Connection:
    """Single shared connection (check_same_thread=False so uvicorn threads can use it)."""
    global _conn
    if _conn is None:
        _conn = connect(DB_PATH)
    return _conn


def set_conn(conn: sqlite3.Connection | None) -> None:
    """Install a replacement connection (tests use this to inject an isolated DB)."""
    global _conn
    _conn = conn


def connect(path) -> sqlite3.Connection:
    conn = sqlite3.connect(str(path), check_same_thread=False)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA foreign_keys = ON")
    conn.executescript(SCHEMA)
    conn.commit()
    return conn


# --- Users ---

def user_row_to_dict(row: sqlite3.Row) -> dict:
    d = dict(row)
    d["is_online"] = bool(d["is_online"])
    d["is_seed"] = bool(d["is_seed"])
    d["has_location"] = bool(d["has_location"])
    d["has_photo"] = bool(d["has_photo"])
    d["look"] = {k: d.pop(k) for k in ("hair", "skin", "shirt", "bg")}
    return d


def get_user_by_id(conn: sqlite3.Connection, user_id: str) -> dict | None:
    row = conn.execute("SELECT * FROM users WHERE user_id = ?", (user_id,)).fetchone()
    return user_row_to_dict(row) if row else None


def get_user_by_email(conn: sqlite3.Connection, email: str) -> dict | None:
    row = conn.execute("SELECT * FROM users WHERE email = ?", (email,)).fetchone()
    return user_row_to_dict(row) if row else None


def list_users(conn: sqlite3.Connection) -> list[dict]:
    return [user_row_to_dict(r) for r in conn.execute("SELECT * FROM users").fetchall()]


def insert_user(conn: sqlite3.Connection, u: dict) -> None:
    look = u.get("look") or {}
    conn.execute(
        """INSERT INTO users (user_id, email, password_hash, salt, name, age, bio,
                              is_online, is_seed, lat, lon, has_location,
                              hair, skin, shirt, bg, avatar_preset, has_photo, avatar_rev)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
        (
            u["user_id"], u.get("email"), u.get("password_hash"), u.get("salt"),
            u["name"], u["age"], u.get("bio", ""),
            int(u.get("is_online", True)), int(u.get("is_seed", False)),
            u.get("lat"), u.get("lon"), int(u.get("has_location", False)),
            look.get("hair", "#E6B15A"), look.get("skin", "#F3C3A8"),
            look.get("shirt", "#1F6F78"), look.get("bg", "#FFD6E8"),
            u.get("avatar_preset"), int(u.get("has_photo", False)), int(u.get("avatar_rev", 0)),
        ),
    )


def update_user(conn: sqlite3.Connection, user_id: str, **fields) -> None:
    sets, params = [], []
    for key, value in fields.items():
        if key == "look":
            for c in ("hair", "skin", "shirt", "bg"):
                sets.append(f"{c} = ?")
                params.append(value[c])
        else:
            sets.append(f"{key} = ?")
            params.append(value)
    conn.execute(f"UPDATE users SET {', '.join(sets)} WHERE user_id = ?", (*params, user_id))


# --- Sessions ---

def create_session(conn: sqlite3.Connection, token: str, user_id: str) -> None:
    conn.execute("INSERT INTO sessions (token, user_id) VALUES (?, ?)", (token, user_id))


def get_session_user_id(conn: sqlite3.Connection, token: str) -> str | None:
    row = conn.execute("SELECT user_id FROM sessions WHERE token = ?", (token,)).fetchone()
    return row["user_id"] if row else None


def delete_session(conn: sqlite3.Connection, token: str) -> None:
    conn.execute("DELETE FROM sessions WHERE token = ?", (token,))


# --- Blocks ---

def is_blocked(conn: sqlite3.Connection, a: str, b: str) -> bool:
    row = conn.execute(
        "SELECT 1 FROM blocks WHERE (blocker_id = ? AND blocked_id = ?) OR (blocker_id = ? AND blocked_id = ?)",
        (a, b, b, a),
    ).fetchone()
    return row is not None


def blocked_pairs_for_user(conn: sqlite3.Connection, user_id: str) -> set[tuple[str, str]]:
    rows = conn.execute(
        "SELECT blocker_id, blocked_id FROM blocks WHERE blocker_id = ? OR blocked_id = ?",
        (user_id, user_id),
    ).fetchall()
    return {(r["blocker_id"], r["blocked_id"]) for r in rows}


def add_block(conn: sqlite3.Connection, blocker_id: str, blocked_id: str, created_at: str) -> None:
    conn.execute(
        "INSERT OR IGNORE INTO blocks (blocker_id, blocked_id, created_at) VALUES (?, ?, ?)",
        (blocker_id, blocked_id, created_at),
    )


def remove_block(conn: sqlite3.Connection, blocker_id: str, blocked_id: str) -> None:
    conn.execute("DELETE FROM blocks WHERE blocker_id = ? AND blocked_id = ?", (blocker_id, blocked_id))


# --- Chats & messages ---

def find_chat_between(conn: sqlite3.Connection, u1: str, u2: str) -> str | None:
    row = conn.execute(
        """SELECT c.chat_id FROM chats c
           JOIN chat_members m1 ON m1.chat_id = c.chat_id
           JOIN chat_members m2 ON m2.chat_id = c.chat_id
           WHERE (m1.user_id = ? AND m2.user_id = ?) OR (m1.user_id = ? AND m2.user_id = ?)""",
        (u1, u2, u2, u1),
    ).fetchone()
    return row["chat_id"] if row else None


def get_user_chats(conn: sqlite3.Connection, user_id: str) -> list[dict]:
    rows = conn.execute(
        "SELECT chat_id FROM chat_members WHERE user_id = ?", (user_id,)
    ).fetchall()
    return [{"chat_id": r["chat_id"], "members": _chat_members(conn, r["chat_id"])} for r in rows]


def get_chat(conn: sqlite3.Connection, chat_id: str) -> dict | None:
    row = conn.execute("SELECT chat_id FROM chats WHERE chat_id = ?", (chat_id,)).fetchone()
    if not row:
        return None
    return {"chat_id": chat_id, "members": _chat_members(conn, chat_id)}


def _chat_members(conn: sqlite3.Connection, chat_id: str) -> list[str]:
    rows = conn.execute("SELECT user_id FROM chat_members WHERE chat_id = ?", (chat_id,)).fetchall()
    return [r["user_id"] for r in rows]


def create_chat(conn: sqlite3.Connection, chat_id: str, members: list[str]) -> None:
    conn.execute("INSERT INTO chats (chat_id) VALUES (?)", (chat_id,))
    conn.executemany(
        "INSERT INTO chat_members (chat_id, user_id) VALUES (?, ?)",
        [(chat_id, uid) for uid in members],
    )


def get_messages(conn: sqlite3.Connection, chat_id: str) -> list[dict]:
    rows = conn.execute(
        "SELECT message_id, sender_id, text, timestamp, is_read FROM messages WHERE chat_id = ? ORDER BY message_id",
        (chat_id,),
    ).fetchall()
    return [dict(r, is_read=bool(r["is_read"])) for r in rows]


def insert_message(conn: sqlite3.Connection, chat_id: str, sender_id: str, text: str, timestamp: str, is_read: bool) -> dict:
    cur = conn.execute(
        "INSERT INTO messages (chat_id, sender_id, text, timestamp, is_read) VALUES (?, ?, ?, ?, ?)",
        (chat_id, sender_id, text, timestamp, int(is_read)),
    )
    return {
        "message_id": cur.lastrowid,
        "sender_id": sender_id,
        "text": text,
        "timestamp": timestamp,
        "is_read": is_read,
    }


def mark_messages_read(conn: sqlite3.Connection, chat_id: str, user_id: str) -> None:
    conn.execute(
        "UPDATE messages SET is_read = 1 WHERE chat_id = ? AND sender_id != ?",
        (chat_id, user_id),
    )


# --- Reports ---

def insert_report(conn: sqlite3.Connection, report: dict) -> None:
    conn.execute(
        "INSERT INTO reports (report_id, reporter_id, target_user_id, reason, comment, created_at) VALUES (?, ?, ?, ?, ?, ?)",
        (report["report_id"], report["reporter_id"], report["target_user_id"],
         report["reason"], report["comment"], report["created_at"]),
    )


def list_reports(conn: sqlite3.Connection) -> list[dict]:
    return [dict(r) for r in conn.execute("SELECT * FROM reports").fetchall()]


# --- Pending registrations ---

def set_pending(conn: sqlite3.Connection, email: str, salt: str, password_hash: str, created_at: str) -> None:
    conn.execute(
        """INSERT INTO pending_registrations (email, salt, password_hash, created_at)
           VALUES (?, ?, ?, ?)
           ON CONFLICT(email) DO UPDATE SET salt = excluded.salt,
                                            password_hash = excluded.password_hash,
                                            created_at = excluded.created_at""",
        (email, salt, password_hash, created_at),
    )


def get_pending(conn: sqlite3.Connection, email: str) -> dict | None:
    row = conn.execute("SELECT * FROM pending_registrations WHERE email = ?", (email,)).fetchone()
    return dict(row) if row else None


def delete_pending(conn: sqlite3.Connection, email: str) -> None:
    conn.execute("DELETE FROM pending_registrations WHERE email = ?", (email,))


def list_pending(conn: sqlite3.Connection) -> list[dict]:
    return [dict(r) for r in conn.execute("SELECT * FROM pending_registrations").fetchall()]


# --- Meta (next_message_id) ---

def get_next_message_id(conn: sqlite3.Connection) -> int:
    row = conn.execute("SELECT value FROM meta WHERE key = 'next_message_id'").fetchone()
    return int(row["value"]) if row else 1


def set_next_message_id(conn: sqlite3.Connection, value: int) -> None:
    conn.execute(
        "INSERT INTO meta (key, value) VALUES ('next_message_id', ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
        (str(value),),
    )


# --- Seeding ---

# Well-known historical places of Moscow: (lat, lon, name).
# Test users are placed at these coordinates (cycling through the list) so the
# discovery feed has enough spread-out entries to show pagination working.
MOSCOW_HISTORICAL_PLACES = [
    (55.7539, 37.6208, "Красная площадь"),
    (55.7525, 37.6232, "Собор Василия Блаженного"),
    (55.7520, 37.6175, "Грановитая палата"),
    (55.7420, 37.6156, "Третьяковская галерея"),
    (55.7440, 37.6120, "Музей изобразительных искусств им. Пушкина"),
    (55.7600, 37.6187, "Большой театр"),
    (55.7445, 37.6055, "Храм Христа Спасителя"),
    (55.7276, 37.5589, "Новодевичий монастырь"),
    (55.6606, 37.6606, "Коломенское"),
    (55.6590, 37.6800, "Царицыно"),
]

TEST_USER_COUNT = 40


def seed_users() -> list[dict]:
    return [
        {"user_id": "550e8400-e29b-41d4-a716-446655440000", "email": None, "password_hash": None, "salt": None,
         "name": "Джолин", "age": 21, "bio": "Наполовину ангел — лучший в мире!",
         "is_online": True, "is_seed": True, "lat": 55.796, "lon": 37.622,
         "look": {"hair": "#E6B15A", "skin": "#F6C7AE", "shirt": "#F85888", "bg": "#FFD6E8"}},
        {"user_id": "550e8400-e29b-41d4-a716-446655440001", "email": None, "password_hash": None, "salt": None,
         "name": "Алиса", "age": 23, "bio": "Люблю утренний кофе и длинные прогулки.",
         "is_online": True, "is_seed": True, "lat": 55.820, "lon": 37.600,
         "look": {"hair": "#E6B15A", "skin": "#F6C7AE", "shirt": "#F85888", "bg": "#FFD6E8"}},
        {"user_id": "550e8400-e29b-41d4-a716-446655440002", "email": None, "password_hash": None, "salt": None,
         "name": "Марат", "age": 24, "bio": "Бегаю в парке и ищу компанию на настолки.",
         "is_online": True, "is_seed": True, "lat": 55.760, "lon": 37.680,
         "look": {"hair": "#E6B15A", "skin": "#F6C7AE", "shirt": "#F85888", "bg": "#FFD6E8"}},
        {"user_id": "550e8400-e29b-41d4-a716-446655440003", "email": None, "password_hash": None, "salt": None,
         "name": "Софья", "age": 20, "bio": "Рисую, слушаю инди и опаздываю красиво.",
         "is_online": True, "is_seed": True, "lat": 55.730, "lon": 37.590,
         "look": {"hair": "#E6B15A", "skin": "#F6C7AE", "shirt": "#F85888", "bg": "#FFD6E8"}},
        {"user_id": "550e8400-e29b-41d4-a716-446655440004", "email": None, "password_hash": None, "salt": None,
         "name": "Лев", "age": 27, "bio": "Готовлю пасту и спорю про кино.",
         "is_online": True, "is_seed": True, "lat": 55.700, "lon": 37.710,
         "look": {"hair": "#E6B15A", "skin": "#F6C7AE", "shirt": "#F85888", "bg": "#FFD6E8"}},
        {"user_id": "a1b2c3d4-e5f6-4789-a012-3456789abcde", "email": "demo@mail.ru",
         "password_hash": "b18492ba01b9cf5be83497b35c8f5be235802525c3f7d18af8fcf72a59bb9605",
         "salt": "demo-salt", "name": "Алекс", "age": 22, "bio": "Ищу, с кем выпить кофе после пар.",
         "is_online": True, "is_seed": False, "lat": None, "lon": None, "has_location": False,
         "look": {"hair": "#2A2420", "skin": "#E0B089", "shirt": "#3E6B8A", "bg": "#E7F0FA"}},
    ]


def test_users() -> list[dict]:
    """tester_1..tester_N placed at Moscow historical places (cycling through the list),
    so the discovery feed has enough entries to demonstrate pagination."""
    looks = [
        {"hair": "#E6B15A", "skin": "#F6C7AE", "shirt": "#F85888", "bg": "#FFD6E8"},
        {"hair": "#3C2A2A", "skin": "#F3C6AE", "shirt": "#C45A78", "bg": "#FFE4F0"},
        {"hair": "#2A2420", "skin": "#E0B089", "shirt": "#3E6B8A", "bg": "#E7F0FA"},
        {"hair": "#4A3428", "skin": "#D7A888", "shirt": "#2F6B4F", "bg": "#E7F6EE"},
    ]
    users = []
    for i in range(1, TEST_USER_COUNT + 1):
        lat, lon, place = MOSCOW_HISTORICAL_PLACES[i % len(MOSCOW_HISTORICAL_PLACES)]
        users.append({
            "user_id": f"tester-{i:03d}",
            "email": None,
            "password_hash": None,
            "salt": None,
            "name": f"tester_{i}",
            "age": 18 + i % 15,
            "bio": f"Тестовый пользователь {i}. Рядом: {place}.",
            "is_online": True,
            "is_seed": False,
            "lat": lat,
            "lon": lon,
            "has_location": True,
            "look": looks[i % len(looks)],
        })
    return users


def seed_chats() -> list[dict]:
    return [{
        "chat_id": "7c9e6679-7425-40de-944b-e07fc1f90ae7",
        "members": ["a1b2c3d4-e5f6-4789-a012-3456789abcde", "550e8400-e29b-41d4-a716-446655440000"],
        "messages": [{
            "message_id": 1045,
            "sender_id": "550e8400-e29b-41d4-a716-446655440000",
            "text": "Привет!",
            "timestamp": "2023-10-25T14:30:00Z",
            "is_read": False,
        }],
    }]


def seed_db(conn: sqlite3.Connection) -> None:
    for u in seed_users():
        insert_user(conn, u)
    for u in test_users():
        insert_user(conn, u)
    for chat in seed_chats():
        create_chat(conn, chat["chat_id"], chat["members"])
        for m in chat["messages"]:
            insert_message(conn, chat["chat_id"], m["sender_id"], m["text"], m["timestamp"], m["is_read"])
    set_next_message_id(conn, 1046)
    conn.commit()