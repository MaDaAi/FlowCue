"""Command dispatcher implementing the JSON-over-stdio contract."""
from __future__ import annotations

import json
from typing import Any, Callable, TextIO

from . import __version__, insights, report

MAX_INPUT = 32 * 1024 * 1024


def _ping(_: dict[str, Any]) -> dict[str, Any]:
    return {"version": __version__}


def _media(command: str) -> Callable[[dict[str, Any]], Any]:
    def run(payload: dict[str, Any]) -> Any:
        from . import media_windows  # imported lazily: optional dependency

        return media_windows.dispatch(command, payload)

    return run


COMMANDS: dict[str, Callable[[dict[str, Any]], Any]] = {
    "ping": _ping,
    "report": report.build_report,
    "insights": insights.compute,
    "media.sessions": _media("sessions"),
    "media.state": _media("state"),
    "media.command": _media("command"),
}


def main(argv: list[str], stdin: TextIO, stdout: TextIO) -> int:
    if len(argv) != 1 or argv[0] not in COMMANDS:
        _write(stdout, {"ok": False, "error": "unknown command"})
        return 2
    raw = stdin.read(MAX_INPUT + 1)
    if len(raw) > MAX_INPUT:
        _write(stdout, {"ok": False, "error": "input too large"})
        return 2
    try:
        payload = json.loads(raw) if raw.strip() else {}
        if not isinstance(payload, dict):
            raise ValueError("input must be a JSON object")
        result = COMMANDS[argv[0]](payload)
    except UserFacingError as e:
        _write(stdout, {"ok": False, "error": str(e)})
        return 1
    except (ValueError, TypeError, KeyError) as e:
        _write(stdout, {"ok": False, "error": f"invalid input: {type(e).__name__}"})
        return 1
    except Exception:  # never leak tracebacks to the caller
        _write(stdout, {"ok": False, "error": "internal error"})
        return 1
    _write(stdout, {"ok": True, "result": result})
    return 0


def _write(stdout: TextIO, obj: dict[str, Any]) -> None:
    stdout.write(json.dumps(obj, ensure_ascii=False))
    stdout.flush()


class UserFacingError(Exception):
    """An error whose message is safe to show in the app."""
