from pharmaroute_bot.privacy import parse_event
from pharmaroute_bot.store import Store


def event(stop_id, etype, at, **kw):
    return parse_event({"stopId": stop_id, "type": etype, "at": at, "label": "Bag 1", **kw})


def test_queue_ack_and_address_is_erased():
    s = Store(":memory:")
    a = s.add_stop("10234 104 St NW, Edmonton", "Bag 14", "gate 1234", emergency=True)
    b = s.add_stop("8882 170 St NW, Edmonton")
    assert [x.id for x in s.pending_stops()] == [a, b]
    assert s.ack([a]) == 1
    assert [x.id for x in s.pending_stops()] == [b]
    acked = s.get_stop(a)
    assert acked.address == "" and acked.notes is None and acked.label == "Bag 14"
    assert acked.status == "on_phone"


def test_remove_only_before_pickup():
    s = Store(":memory:")
    a = s.add_stop("1 Main St")
    b = s.add_stop("2 Main St")
    s.ack([b])
    assert s.remove(a) == "removed"
    assert s.remove(b) == "on_phone"
    assert s.remove(999) == "missing"
    assert s.pending_stops() == []


def test_status_follows_latest_event_and_undo():
    s = Store(":memory:")
    a = s.add_stop("1 Main St", "Bag 1")
    s.ack([a])
    ref = f"discord-{a}"
    s.record_event(event(ref, "DELIVERED", 1000))
    assert s.get_stop(a).status == "delivered"
    s.record_event(event(ref, "UNDO", 2000))
    assert s.get_stop(a).status == "on_phone"
    s.record_event(event(ref, "FAILED", 3000, reason="no_answer"))
    assert s.get_stop(a).status == "failed"


def test_summary_counts_net_results_and_progress():
    s = Store(":memory:")
    s.record_event(event("x1", "DELIVERED", 1000))
    s.record_event(event("x2", "DELIVERED", 2000))
    s.record_event(event("x2", "UNDO", 2500))
    s.record_event(event("x3", "FAILED", 3000, progress={"delivered": 1, "failed": 1, "remaining": 4, "etaSeconds": 900}))
    summ = s.summary()
    assert summ["delivered"] == 1 and summ["failed"] == 1
    assert summ["first_at"] == 1000 and summ["last_at"] == 3000
    assert summ["progress"]["remaining"] == 4 and summ["progress"]["eta_seconds"] == 900


def test_since_filter_and_clear():
    s = Store(":memory:")
    s.add_stop("1 Main St")
    created = s.pending_stops()[0].created_at
    assert s.pending_stops(since=created) == []
    s.clear()
    assert s.list_stops() == [] and s.progress() is None
