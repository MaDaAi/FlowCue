"""Validation of session data passed in from the app."""
from __future__ import annotations

from dataclasses import dataclass
from datetime import datetime, timezone, tzinfo
from typing import Any
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError

MAX_SESSIONS = 200_000


@dataclass(frozen=True)
class Session:
    started: datetime  # wall-clock time in the user's zone
    focus_ms: int
    break_ms: int
    status: str
    project: str | None
    task: str | None


def _zone(name: str) -> tzinfo:
    # Windows Pythons often ship without the IANA database (the tzdata package), so fall back to UTC.
    try:
        return ZoneInfo(name)
    except (ZoneInfoNotFoundError, ValueError, OSError):
        return timezone.utc


def parse(payload: dict[str, Any]) -> tuple[list[Session], str]:
    zone_name = payload.get("zone") or "UTC"
    if not isinstance(zone_name, str) or len(zone_name) > 64:
        raise ValueError("zone")
    zone = None
    raw = payload.get("sessions", [])
    if not isinstance(raw, list) or len(raw) > MAX_SESSIONS:
        raise ValueError("sessions")
    out: list[Session] = []
    for item in raw:
        if not isinstance(item, dict):
            raise ValueError("session")
        started_ms = int(item["startedAt"])
        focus = int(item.get("focusMillis", 0))
        brk = int(item.get("breakMillis", 0))
        if focus < 0 or brk < 0 or focus > 7 * 86_400_000:
            raise ValueError("duration")
        local = item.get("startedLocal")
        if isinstance(local, str) and len(local) <= 40:
            # Preferred: Java converts with its own complete time-zone database.
            started = datetime.fromisoformat(local)
        else:
            if zone is None:
                zone = _zone(zone_name)
            started = datetime.fromtimestamp(started_ms / 1000, tz=timezone.utc).astimezone(zone)
        out.append(Session(
            started=started,
            focus_ms=focus,
            break_ms=brk,
            status=str(item.get("status", "COMPLETED"))[:20],
            project=_text(item.get("project")),
            task=_text(item.get("task")),
        ))
    out.sort(key=lambda s: s.started.replace(tzinfo=None))
    return out, zone_name


def _text(v: Any) -> str | None:
    if v is None:
        return None
    s = "".join(ch for ch in str(v) if ch.isprintable())[:200].strip()
    return s or None
