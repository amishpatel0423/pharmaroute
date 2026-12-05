"""HTTP API used by the phone app.

GET  /health                 no auth
GET  /api/stops?since=<ms>   stops queued in Discord that the app hasn't imported
POST /api/stops/ack          {"ids": [1, 2]} after the app imported them
POST /api/events             {"stopId", "type", "at", "label", "reason"?, "progress"?}
"""

from __future__ import annotations

import hmac
import logging
from datetime import datetime
from typing import Awaitable, Callable
from zoneinfo import ZoneInfo

from aiohttp import web

from .privacy import POSTED_EVENT_TYPES, PrivacyError, format_event, parse_event
from .store import Store

log = logging.getLogger(__name__)

Notify = Callable[[str], Awaitable[None]]

STORE_KEY = web.AppKey("store", Store)


def format_time(ms: int, tz: str) -> str:
    t = datetime.fromtimestamp(ms / 1000, ZoneInfo(tz))
    return t.strftime("%I:%M %p").lstrip("0")


def create_app(store: Store, api_token: str, notify: Notify, tz: str = "America/Edmonton") -> web.Application:
    expected = f"Bearer {api_token}".encode()

    @web.middleware
    async def auth(request: web.Request, handler):
        if request.path.startswith("/api/"):
            given = request.headers.get("Authorization", "").encode()
            if not hmac.compare_digest(given, expected):
                return web.json_response({"error": "unauthorized"}, status=401)
        return await handler(request)

    async def health(_: web.Request) -> web.Response:
        return web.json_response({"ok": True})

    async def get_stops(request: web.Request) -> web.Response:
        since_raw = request.query.get("since")
        try:
            since = int(since_raw) if since_raw else None
        except ValueError:
            return web.json_response({"error": "since must be a timestamp in milliseconds"}, status=400)
        stops = store.pending_stops(since)
        return web.json_response({"stops": [s.to_api() for s in stops]})

    async def ack(request: web.Request) -> web.Response:
        try:
            body = await request.json()
            ids = body["ids"]
            if not isinstance(ids, list) or not all(isinstance(i, int) and not isinstance(i, bool) for i in ids):
                raise ValueError
        except Exception:
            return web.json_response({"error": "expected {\"ids\": [numbers]}"}, status=400)
        return web.json_response({"acked": store.ack(ids)})

    async def post_event(request: web.Request) -> web.Response:
        try:
            payload = await request.json()
        except Exception:
            return web.json_response({"error": "invalid JSON"}, status=400)
        try:
            event = parse_event(payload)
        except PrivacyError as e:
            return web.json_response({"error": str(e)}, status=400)
        store.record_event(event)
        if event.type in POSTED_EVENT_TYPES:
            message = format_event(event, format_time(event.at, tz))
            if message:
                try:
                    await notify(message)
                except Exception:  # Discord being down must not make the app retry forever
                    log.exception("Could not post event to Discord")
        return web.json_response({"ok": True}, status=202)

    app = web.Application(middlewares=[auth], client_max_size=64 * 1024)
    app[STORE_KEY] = store
    app.router.add_get("/health", health)
    app.router.add_get("/api/stops", get_stops)
    app.router.add_post("/api/stops/ack", ack)
    app.router.add_post("/api/events", post_event)
    return app
