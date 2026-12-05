"""Privacy rules for anything that reaches Discord.

Pharmacy deliveries involve patient health information (Alberta HIA). Discord messages may only
identify a stop by a short label: a bag number, a stop number or initials. Never a name, a
medication or an address. This module is the single place that decides what is allowed.
"""

from __future__ import annotations

import re
from dataclasses import dataclass

MAX_LABEL_LEN = 20

# Words allowed in a label besides initials (3 letters or fewer) and numbers.
_LABEL_WORDS = {"bag", "stop", "box", "tote", "rx", "order", "fridge", "cold", "pkg", "pack", "no"}

# Street words: a label containing one looks like an address.
_STREET_WORDS = {
    "st", "street", "ave", "av", "avenue", "rd", "road", "dr", "drive", "blvd", "boulevard", "way",
    "cres", "crescent", "ct", "court", "ln", "lane", "pl", "place", "trl", "trail", "hwy", "highway",
    "cl", "close", "nw", "ne", "sw", "se", "pkwy", "parkway", "gate", "grove", "hts", "heights",
    "terr", "terrace", "sq", "square", "apt", "suite", "unit",
}

_ALLOWED_CHARS = re.compile(r"[^A-Za-z0-9 #\-.]")

EVENT_TYPES = {"DELIVERED", "FAILED", "UNDO", "ADDED", "DELETED"}
POSTED_EVENT_TYPES = {"DELIVERED", "FAILED", "UNDO"}
FAIL_REASONS = {
    "no_answer": "no answer",
    "wrong_address": "wrong address",
    "refused": "refused",
    "needs_id": "needs ID",
    "other": "other",
}
EVENT_KEYS = {"stopId", "type", "at", "label", "reason", "progress"}
PROGRESS_KEYS = {"delivered", "failed", "remaining", "etaSeconds"}
_STOP_ID = re.compile(r"^[A-Za-z0-9\-]{1,64}$")


class PrivacyError(ValueError):
    """Raised when input would put patient information into Discord."""


def check_label(label: str | None) -> str | None:
    """Returns a cleaned label, None for an empty one, or raises PrivacyError.

    Allowed: "Bag 14", "B14", "#7", "Stop 3", "JS", "J.S. 14". Refused: anything that looks like a
    name ("John Smith") or an address ("12 Elm St").
    """
    if label is None:
        return None
    cleaned = " ".join(label.split())
    if not cleaned:
        return None
    if _ALLOWED_CHARS.search(cleaned):
        raise PrivacyError("Labels can only use letters, numbers, spaces, # - and .")
    if len(cleaned) > MAX_LABEL_LEN:
        raise PrivacyError(f"Labels must be {MAX_LABEL_LEN} characters or fewer")
    words = [w for w in re.split(r"[ \-]+", cleaned) if w]
    for word in words:
        bare = word.strip("#.").lower()
        letters = re.sub(r"[^a-z]", "", bare)
        if not letters:
            continue  # a number like 14 or #7
        if bare in _STREET_WORDS or letters in _STREET_WORDS:
            raise PrivacyError("Labels can't contain an address. Use a bag number or initials.")
        if letters in _LABEL_WORDS:
            continue
        # Initials such as "JS" or "J.S."; or a short code mixing letters and digits like "B14".
        if len(letters) <= 3:
            continue
        raise PrivacyError("Labels can't contain names. Use a bag number, stop number or initials.")
    return cleaned


def safe_label(label: str | None, fallback: str = "a stop") -> str:
    """Like check_label, but never raises: unsafe or empty labels become the fallback."""
    try:
        return check_label(label) or fallback
    except PrivacyError:
        return fallback


@dataclass(frozen=True)
class Event:
    stop_id: str
    type: str
    at: int
    label: str
    reason: str | None
    progress: dict | None


def parse_event(payload: object) -> Event:
    """Validates an event from the app. Refuses any field other than the allowed ones."""
    if not isinstance(payload, dict):
        raise PrivacyError("Event must be a JSON object")
    extra = set(payload) - EVENT_KEYS
    if extra:
        raise PrivacyError(f"Refused fields: {', '.join(sorted(extra))}. Only label and status are accepted.")
    stop_id = payload.get("stopId")
    if not isinstance(stop_id, str) or not _STOP_ID.match(stop_id):
        raise PrivacyError("stopId is missing or invalid")
    etype = payload.get("type")
    if etype not in EVENT_TYPES:
        raise PrivacyError("type is missing or invalid")
    at = payload.get("at")
    if not isinstance(at, int) or isinstance(at, bool) or at <= 0:
        raise PrivacyError("at must be a timestamp in milliseconds")
    reason = payload.get("reason")
    if reason is not None and reason not in FAIL_REASONS:
        raise PrivacyError("reason is invalid")
    progress = payload.get("progress")
    if progress is not None:
        if not isinstance(progress, dict) or set(progress) - PROGRESS_KEYS:
            raise PrivacyError("progress is invalid")
        for key, value in progress.items():
            if value is not None and (not isinstance(value, int) or isinstance(value, bool) or value < 0):
                raise PrivacyError(f"progress.{key} is invalid")
    label = payload.get("label")
    if label is not None and not isinstance(label, str):
        raise PrivacyError("label must be text")
    return Event(stop_id, etype, at, safe_label(label), reason, progress)


def format_event(event: Event, time_text: str) -> str | None:
    """The channel message for an event, or None if this type is not posted."""
    if event.type == "DELIVERED":
        return f"✅ {event.label} delivered {time_text}"
    if event.type == "FAILED":
        why = FAIL_REASONS.get(event.reason or "", "")
        return f"⚠️ {event.label} failed" + (f": {why}" if why else "") + f" {time_text}"
    if event.type == "UNDO":
        return f"↩️ {event.label} undone {time_text}"
    return None
