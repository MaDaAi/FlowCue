"""Validation of session data passed in from the app."""
from __future__ import annotations

from dataclasses import dataclass
from datetime import datetime, timezone
from typing import Any
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError

MAX_SESSIONS = 200_000


@dataclass(frozen=True)
class Session:
    started: datetime  # timezone-aware, converted to the user's zone
    focus_ms: int
    break_ms: int
    status: str
    project: str | None
    task: str | None


def parse(payload: dict[str, Any]) -> tuple[list[Session], ZoneInfo]:
    zone_name = payload.get("zone") or "UTC"
    if not isinstance(zone_name, str) or len(zone_name) > 64:
        raise ValueError("zone")
    try:
        zone = ZoneInfo(zone_name)
    except (ZoneInfoNotFoundError, ValueError):
        zone = ZoneInfo("UTC")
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
        out.append(Session(
            started=datetime.fromtimestamp(started_ms / 1000, tz=timezone.utc).astimezone(zone),
            focus_ms=focus,
            break_ms=brk,
            status=str(item.get("status", "COMPLETED"))[:20],
            project=_text(item.get("project")),
            task=_text(item.get("task")),
        ))
    out.sort(key=lambda s: s.started)
    return out, zone


def _text(v: Any) -> str | None:
    if v is None:
        return None
    s = "".join(ch for ch in str(v) if ch.isprintable())[:200].strip()
    return s or None
