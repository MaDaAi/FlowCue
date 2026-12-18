"""Windows Global System Media Transport Controls (GSMTC) bridge.

Uses the optional `winrt-Windows.Media.Control` packages (PyWinRT). When they are not installed
every command reports that clearly, and the app falls back to media keys. This reads only the
media session metadata Windows already exposes to the system media overlay.
"""
from __future__ import annotations

import asyncio
import sys
from typing import Any

from .cli import UserFacingError

BROWSERS = ("chrome", "msedge", "firefox", "brave", "opera", "vivaldi")
COMMANDS = ("play", "pause", "toggle", "next", "previous")


def _require():
    if sys.platform != "win32":
        raise UserFacingError("System media sessions are only available on Windows")
    try:
        from winrt.windows.media.control import (  # type: ignore[import-not-found]
            GlobalSystemMediaTransportControlsSessionManager as Manager,
        )
    except ImportError as e:
        raise UserFacingError(
            "Install the optional package: py -m pip install winrt-Windows.Media.Control winrt-Windows.Foundation"
        ) from e
    return Manager


def _clean(v: Any, limit: int = 200) -> str | None:
    if v is None:
        return None
    s = "".join(ch for ch in str(v) if ch.isprintable())[:limit].strip()
    return s or None


async def _sessions():
    manager = await _require().request_async()
    return list(manager.get_sessions()), manager.get_current_session()


def _pick(sessions, current, app_id: str | None):
    if app_id:
        for s in sessions:
            if s.source_app_user_model_id == app_id:
                return s
        return None
    # Prefer a music app; avoid browser tabs (videos) unless nothing else exists.
    non_browser = [s for s in sessions if not any(b in s.source_app_user_model_id.lower() for b in BROWSERS)]
    for s in non_browser:
        if "spotify" in s.source_app_user_model_id.lower():
            return s
    if current is not None and current in non_browser:
        return current
    return non_browser[0] if non_browser else None


async def _describe(s) -> dict[str, Any]:
    info = s.get_playback_info()
    status = int(info.playback_status) if info is not None else 0
    props = None
    try:
        props = await s.try_get_media_properties_async()
    except OSError:
        props = None
    return {
        "appId": _clean(s.source_app_user_model_id, 260),
        "playing": status == 4,  # GlobalSystemMediaTransportControlsSessionPlaybackStatus.PLAYING
        "status": status,
        "title": _clean(getattr(props, "title", None)),
        "artist": _clean(getattr(props, "artist", None)),
        "album": _clean(getattr(props, "album_title", None)),
    }


async def _run(kind: str, payload: dict[str, Any]) -> Any:
    sessions, current = await _sessions()
    if kind == "sessions":
        return [await _describe(s) for s in sessions]
    app_id = payload.get("appId")
    if app_id is not None and (not isinstance(app_id, str) or len(app_id) > 260):
        raise ValueError("appId")
    s = _pick(sessions, current, app_id)
    if kind == "state":
        return await _describe(s) if s else None
    action = payload.get("action")
    if action not in COMMANDS:
        raise ValueError("action")
    if s is None:
        raise UserFacingError("No media app is open. Start Spotify or another player first.")
    ops = {
        "play": s.try_play_async,
        "pause": s.try_pause_async,
        "toggle": s.try_toggle_play_pause_async,
        "next": s.try_skip_next_async,
        "previous": s.try_skip_previous_async,
    }
    ok = await ops[action]()
    return {"accepted": bool(ok)}


def dispatch(kind: str, payload: dict[str, Any]) -> Any:
    return asyncio.run(_run(kind, payload))
