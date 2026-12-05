"""SQLite storage for queued stops, app events and driver progress."""

from __future__ import annotations

import sqlite3
import time
from dataclasses import dataclass
from pathlib import Path

from .privacy import Event

SCHEMA = """
CREATE TABLE IF NOT EXISTS stops (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    address TEXT NOT NULL,
    label TEXT,
    notes TEXT,
    emergency INTEGER NOT NULL DEFAULT 0,
    first INTEGER NOT NULL DEFAULT 0,
    last INTEGER NOT NULL DEFAULT 0,
    created_at INTEGER NOT NULL,
    created_by TEXT,
    acked_at INTEGER,
    removed INTEGER NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS events (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    stop_ref TEXT NOT NULL,
    type TEXT NOT NULL,
    at INTEGER NOT NULL,
    label TEXT NOT NULL,
    reason TEXT,
    received_at INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS progress (
    id INTEGER PRIMARY KEY CHECK (id = 1),
    delivered INTEGER NOT NULL,
    failed INTEGER NOT NULL,
    remaining INTEGER NOT NULL,
    eta_seconds INTEGER,
    updated_at INTEGER NOT NULL
);
"""


def now_ms() -> int:
    return int(time.time() * 1000)


@dataclass
class QueuedStop:
    id: int
    address: str
    label: str | None
    notes: str | None
    emergency: bool
    first: bool
    last: bool
    created_at: int
    acked_at: int | None
    status: str  # queued | on_phone | delivered | failed

    def to_api(self) -> dict:
        return {
            "id": self.id,
            "address": self.address,
            "label": self.label,
            "notes": self.notes,
            "emergency": self.emergency,
            "first": self.first,
            "last": self.last,
            "created_at": self.created_at,
        }


class Store:
    def __init__(self, path: str | Path):
        if str(path) != ":memory:":
            Path(path).parent.mkdir(parents=True, exist_ok=True)
        self.db = sqlite3.connect(str(path))
        self.db.row_factory = sqlite3.Row
        self.db.executescript(SCHEMA)
        self.db.commit()

    def close(self) -> None:
        self.db.close()

    # --- stops queued from Discord ---

    def add_stop(self, address: str, label: str | None = None, notes: str | None = None, *,
                 emergency: bool = False, first: bool = False, last: bool = False,
                 created_by: str | None = None) -> int:
        cur = self.db.execute(
            "INSERT INTO stops (address, label, notes, emergency, first, last, created_at, created_by)"
            " VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            (address, label, notes, int(emergency), int(first), int(last), now_ms(), created_by),
        )
        self.db.commit()
        return int(cur.lastrowid)

    def pending_stops(self, since: int | None = None) -> list[QueuedStop]:
        """Stops the app has not imported yet."""
        sql = "SELECT * FROM stops WHERE acked_at IS NULL AND removed = 0"
        args: tuple = ()
        if since is not None:
            sql += " AND created_at > ?"
            args = (since,)
        return [self._row(r) for r in self.db.execute(sql + " ORDER BY id", args)]

    def ack(self, ids: list[int]) -> int:
        """Marks stops as imported by the app and erases their address and notes: the bot no longer
        needs them, so it doesn't keep them."""
        if not ids:
            return 0
        marks = ",".join("?" for _ in ids)
        cur = self.db.execute(
            f"UPDATE stops SET acked_at = ?, address = '', notes = NULL"
            f" WHERE id IN ({marks}) AND acked_at IS NULL AND removed = 0",
            (now_ms(), *ids),
        )
        self.db.commit()
        return cur.rowcount

    def remove(self, stop_id: int) -> str:
        """Returns 'removed', 'on_phone' (already imported, can't remove remotely) or 'missing'."""
        row = self.db.execute("SELECT * FROM stops WHERE id = ? AND removed = 0", (stop_id,)).fetchone()
        if row is None:
            return "missing"
        if row["acked_at"] is not None:
            return "on_phone"
        self.db.execute("UPDATE stops SET removed = 1, address = '', notes = NULL WHERE id = ?", (stop_id,))
        self.db.commit()
        return "removed"

    def list_stops(self) -> list[QueuedStop]:
        return [self._row(r) for r in self.db.execute("SELECT * FROM stops WHERE removed = 0 ORDER BY id")]

    def get_stop(self, stop_id: int) -> QueuedStop | None:
        row = self.db.execute("SELECT * FROM stops WHERE id = ?", (stop_id,)).fetchone()
        return self._row(row) if row else None

    def _row(self, r: sqlite3.Row) -> QueuedStop:
        status = "queued" if r["acked_at"] is None else "on_phone"
        state = self._stop_state(f"discord-{r['id']}")
        if state:
            status = state
        return QueuedStop(
            id=r["id"], address=r["address"], label=r["label"], notes=r["notes"],
            emergency=bool(r["emergency"]), first=bool(r["first"]), last=bool(r["last"]),
            created_at=r["created_at"], acked_at=r["acked_at"], status=status,
        )

    def _stop_state(self, stop_ref: str) -> str | None:
        row = self.db.execute(
            "SELECT type FROM events WHERE stop_ref = ? AND type IN ('DELIVERED', 'FAILED', 'UNDO')"
            " ORDER BY at DESC, id DESC LIMIT 1",
            (stop_ref,),
        ).fetchone()
        if row is None or row["type"] == "UNDO":
            return None
        return "delivered" if row["type"] == "DELIVERED" else "failed"

    # --- events from the app ---

    def record_event(self, event: Event) -> None:
        self.db.execute(
            "INSERT INTO events (stop_ref, type, at, label, reason, received_at) VALUES (?, ?, ?, ?, ?, ?)",
            (event.stop_id, event.type, event.at, event.label, event.reason, now_ms()),
        )
        if event.progress is not None:
            p = event.progress
            self.db.execute(
                "INSERT INTO progress (id, delivered, failed, remaining, eta_seconds, updated_at)"
                " VALUES (1, ?, ?, ?, ?, ?)"
                " ON CONFLICT(id) DO UPDATE SET delivered = excluded.delivered, failed = excluded.failed,"
                " remaining = excluded.remaining, eta_seconds = excluded.eta_seconds, updated_at = excluded.updated_at",
                (p.get("delivered", 0), p.get("failed", 0), p.get("remaining", 0), p.get("etaSeconds"), event.at),
            )
        self.db.commit()

    def progress(self) -> dict | None:
        row = self.db.execute("SELECT * FROM progress WHERE id = 1").fetchone()
        return dict(row) if row else None

    def summary(self) -> dict:
        """Net result per stop (an UNDO cancels the delivery or failure before it)."""
        rows = self.db.execute(
            "SELECT stop_ref, type, at FROM events WHERE type IN ('DELIVERED', 'FAILED', 'UNDO') ORDER BY at, id"
        ).fetchall()
        final: dict[str, str] = {}
        for r in rows:
            final[r["stop_ref"]] = r["type"]
        times = [r["at"] for r in rows if r["type"] in ("DELIVERED", "FAILED")]
        return {
            "delivered": sum(1 for t in final.values() if t == "DELIVERED"),
            "failed": sum(1 for t in final.values() if t == "FAILED"),
            "first_at": min(times) if times else None,
            "last_at": max(times) if times else None,
            "queued_from_discord": self.db.execute("SELECT COUNT(*) FROM stops WHERE removed = 0").fetchone()[0],
            "progress": self.progress(),
        }

    def clear(self) -> None:
        self.db.executescript("DELETE FROM stops; DELETE FROM events; DELETE FROM progress;")
        self.db.commit()
