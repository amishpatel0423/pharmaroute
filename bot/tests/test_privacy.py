import pytest

from pharmaroute_bot.privacy import PrivacyError, check_label, format_event, parse_event, safe_label


@pytest.mark.parametrize("label", ["Bag 14", "B14", "#7", "Stop 3", "JS", "J.S.", "J.S. 14", "Rx 22", "Tote 3-B", "Stop #12"])
def test_allowed_labels(label):
    assert check_label(label) == " ".join(label.split())


@pytest.mark.parametrize("label", [
    "John Smith",          # a name
    "Margaret",            # a name
    "12 Elm St",           # an address
    "Apt 4",               # part of an address
    "104 Ave NW",          # an address
    "metformin 500",       # a medication
    "Bag 14 <@everyone>",  # markup
    "A" * 25,              # too long
])
def test_refused_labels(label):
    with pytest.raises(PrivacyError):
        check_label(label)


def test_empty_label_is_none():
    assert check_label("   ") is None
    assert check_label(None) is None


def test_safe_label_falls_back():
    assert safe_label("John Smith") == "a stop"
    assert safe_label("Bag 9") == "Bag 9"


def _event(**over):
    base = {"stopId": "discord-4", "type": "DELIVERED", "at": 1_765_000_000_000, "label": "Bag 14",
            "progress": {"delivered": 3, "failed": 0, "remaining": 5, "etaSeconds": 1200}}
    base.update(over)
    return base


def test_parse_valid_event():
    e = parse_event(_event())
    assert e.stop_id == "discord-4" and e.label == "Bag 14" and e.progress["remaining"] == 5


@pytest.mark.parametrize("extra", ["address", "name", "notes", "phone", "medication"])
def test_event_with_extra_fields_is_refused(extra):
    with pytest.raises(PrivacyError):
        parse_event(_event(**{extra: "anything"}))


def test_event_with_name_as_label_is_posted_without_it():
    e = parse_event(_event(label="Jane Doe"))
    assert e.label == "a stop"
    assert "Jane" not in format_event(e, "3:42 PM")


@pytest.mark.parametrize("bad", [
    {"type": "HACK"}, {"at": "yesterday"}, {"at": True}, {"stopId": "a b"}, {"reason": "free text here"},
    {"progress": {"delivered": -1}}, {"progress": {"names": 1}}, {"label": 5},
])
def test_invalid_events(bad):
    with pytest.raises(PrivacyError):
        parse_event(_event(**bad))


def test_messages():
    assert format_event(parse_event(_event()), "3:42 PM") == "✅ Bag 14 delivered 3:42 PM"
    assert format_event(parse_event(_event(type="FAILED", reason="no_answer", label="Bag 9")), "3:50 PM") == "⚠️ Bag 9 failed: no answer 3:50 PM"
    assert format_event(parse_event(_event(type="UNDO")), "3:43 PM") == "↩️ Bag 14 undone 3:43 PM"
    assert format_event(parse_event(_event(type="ADDED")), "3:43 PM") is None
