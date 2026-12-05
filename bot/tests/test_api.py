import pytest

from pharmaroute_bot.api import create_app
from pharmaroute_bot.store import Store

TOKEN = "test-token-0123456789abcdefghij"
AUTH = {"Authorization": f"Bearer {TOKEN}"}


@pytest.fixture
def posted():
    return []


@pytest.fixture
def store():
    return Store(":memory:")


@pytest.fixture
async def client(aiohttp_client, store, posted):
    async def notify(text):
        posted.append(text)
    return await aiohttp_client(create_app(store, TOKEN, notify, "America/Edmonton"))


async def test_health_needs_no_auth(client):
    r = await client.get("/health")
    assert r.status == 200 and (await r.json())["ok"] is True


@pytest.mark.parametrize("headers", [{}, {"Authorization": "Bearer wrong"}, {"Authorization": TOKEN}])
async def test_api_requires_token(client, headers):
    r = await client.get("/api/stops", headers=headers)
    assert r.status == 401


async def test_pull_and_ack(client, store):
    a = store.add_stop("10234 104 St NW, Edmonton", "Bag 14", emergency=True, first=False)
    r = await client.get("/api/stops", headers=AUTH)
    stops = (await r.json())["stops"]
    assert stops == [{
        "id": a, "address": "10234 104 St NW, Edmonton", "label": "Bag 14", "notes": None,
        "emergency": True, "first": False, "last": False, "created_at": stops[0]["created_at"],
    }]
    r = await client.post("/api/stops/ack", json={"ids": [a]}, headers=AUTH)
    assert (await r.json())["acked"] == 1
    r = await client.get("/api/stops", headers=AUTH)
    assert (await r.json())["stops"] == []


async def test_bad_ack(client):
    r = await client.post("/api/stops/ack", json={"ids": ["x"]}, headers=AUTH)
    assert r.status == 400


async def test_event_posts_label_only(client, posted, store):
    # 2026-12-05 15:42 in Edmonton (UTC-7).
    body = {"stopId": "discord-1", "type": "DELIVERED", "at": 1796506920000, "label": "Bag 14",
            "progress": {"delivered": 1, "failed": 0, "remaining": 4, "etaSeconds": 600}}
    r = await client.post("/api/events", json=body, headers=AUTH)
    assert r.status == 202
    assert posted == ["✅ Bag 14 delivered 3:42 PM"]
    assert store.progress()["remaining"] == 4


async def test_event_with_address_is_refused(client, posted):
    body = {"stopId": "s1", "type": "DELIVERED", "at": 1796510520000, "label": "Bag 14", "address": "1 Main St"}
    r = await client.post("/api/events", json=body, headers=AUTH)
    assert r.status == 400
    assert posted == []


async def test_progress_only_events_are_not_posted(client, posted):
    body = {"stopId": "s1", "type": "ADDED", "at": 1796510520000, "label": "Stop #3"}
    r = await client.post("/api/events", json=body, headers=AUTH)
    assert r.status == 202 and posted == []


async def test_discord_outage_does_not_fail_the_request(aiohttp_client, store):
    async def broken(_):
        raise RuntimeError("discord down")
    client = await aiohttp_client(create_app(store, TOKEN, broken))
    body = {"stopId": "s1", "type": "UNDO", "at": 1796510520000, "label": "Bag 1"}
    r = await client.post("/api/events", json=body, headers=AUTH)
    assert r.status == 202
