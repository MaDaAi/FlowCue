"""Descriptive statistics over recorded sessions.

These describe recorded session time only. They do not measure concentration or productivity,
and correlations here do not imply causation.
"""
from __future__ import annotations

from collections import defaultdict
from statistics import median
from typing import Any

from .data import parse

WEEKDAYS = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"]


def compute(payload: dict[str, Any]) -> dict[str, Any]:
    sessions, zone = parse(payload)
    counted = [s for s in sessions if s.focus_ms > 0]
    if not counted:
        return {"sessions": 0, "notes": ["No recorded focus sessions yet."]}

    by_hour: dict[int, int] = defaultdict(int)
    by_weekday: dict[int, int] = defaultdict(int)
    days: set = set()
    for s in counted:
        by_hour[s.started.hour] += s.focus_ms
        by_weekday[s.started.weekday()] += s.focus_ms
        days.add(s.started.date())

    durations = [s.focus_ms for s in counted]
    total_focus = sum(durations)
    total_break = sum(s.break_ms for s in counted)
    best_hour = max(by_hour, key=by_hour.get)
    best_day = max(by_weekday, key=by_weekday.get)
    span_days = (counted[-1].started.date() - counted[0].started.date()).days + 1
    completed = sum(1 for s in counted if s.status == "COMPLETED")

    notes = [
        f"Most of your recorded focus time starts around {best_hour:02d}:00.",
        f"{WEEKDAYS[best_day]} has the most recorded focus time.",
        f"You recorded focus on {len(days)} of the last {span_days} days in this range.",
    ]
    return {
        "sessions": len(counted),
        "zone": str(zone),
        "totalFocusMillis": total_focus,
        "totalBreakMillis": total_break,
        "medianSessionMillis": int(median(durations)),
        "breakShare": round(total_break / (total_focus + total_break), 3) if total_focus + total_break else 0.0,
        "completionRate": round(completed / len(counted), 3),
        "activeDays": len(days),
        "spanDays": span_days,
        "bestHour": best_hour,
        "bestWeekday": WEEKDAYS[best_day],
        "focusByHour": {str(h): by_hour[h] for h in sorted(by_hour)},
        "focusByWeekday": {WEEKDAYS[d]: by_weekday[d] for d in sorted(by_weekday)},
        "notes": notes,
        "disclaimer": "Based on recorded session time only; FlowCue does not measure attention.",
    }
