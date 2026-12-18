"""Builds a self-contained HTML report of the user's own focus history."""
from __future__ import annotations

import html
from collections import defaultdict
from datetime import date
from typing import Any

from . import insights
from .data import parse


def _fmt(ms: int) -> str:
    minutes = ms // 60_000
    h, m = divmod(minutes, 60)
    return f"{h}h {m:02d}m" if h else f"{m}m"


def build_report(payload: dict[str, Any]) -> dict[str, Any]:
    sessions, zone = parse(payload)
    title = html.escape(str(payload.get("title") or "FlowCue focus report")[:100])
    stats = insights.compute(payload)

    per_day: dict[date, int] = defaultdict(int)
    per_project: dict[str, int] = defaultdict(int)
    for s in sessions:
        per_day[s.started.date()] += s.focus_ms
        per_project[s.project or "No project"] += s.focus_ms

    max_day = max(per_day.values(), default=0) or 1
    day_rows = "".join(
        f"<tr><td>{d.isoformat()}</td><td>{_fmt(ms)}</td>"
        f"<td><div class='bar' style='width:{round(ms / max_day * 100)}%'></div></td></tr>"
        for d, ms in sorted(per_day.items())
    )
    project_rows = "".join(
        f"<tr><td>{html.escape(name)}</td><td>{_fmt(ms)}</td></tr>"
        for name, ms in sorted(per_project.items(), key=lambda kv: -kv[1])
    )
    notes = "".join(f"<li>{html.escape(n)}</li>" for n in stats.get("notes", []))

    doc = f"""<!doctype html>
<html lang="en"><head><meta charset="utf-8">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'">
<title>{title}</title>
<style>
body{{font-family:system-ui,Segoe UI,sans-serif;background:#101216;color:#F5F7FA;margin:2rem auto;max-width:52rem;padding:0 1rem}}
h1{{font-weight:600}} h2{{color:#A7E8BC;font-weight:500;margin-top:2rem}}
table{{width:100%;border-collapse:collapse}} td,th{{padding:.35rem .5rem;border-bottom:1px solid #252A31;text-align:left}}
.bar{{height:.6rem;background:#A7E8BC;border-radius:.3rem}} .muted{{color:#9DA7AE}}
.cards{{display:flex;gap:1rem;flex-wrap:wrap}} .card{{background:#1C2026;border-radius:.75rem;padding:1rem 1.25rem;min-width:9rem}}
.card b{{display:block;font-size:1.4rem}}
</style></head><body>
<h1>{title}</h1>
<p class="muted">Time zone: {html.escape(str(zone))}. Figures are recorded session time, not a measure of attention.</p>
<div class="cards">
<div class="card"><span class="muted">Focus</span><b>{_fmt(stats.get('totalFocusMillis', 0))}</b></div>
<div class="card"><span class="muted">Breaks</span><b>{_fmt(stats.get('totalBreakMillis', 0))}</b></div>
<div class="card"><span class="muted">Sessions</span><b>{stats.get('sessions', 0)}</b></div>
</div>
<h2>Observations</h2><ul>{notes}</ul>
<h2>By day</h2><table><tr><th>Day</th><th>Focus</th><th></th></tr>{day_rows}</table>
<h2>By project</h2><table><tr><th>Project</th><th>Focus</th></tr>{project_rows}</table>
</body></html>"""
    return {"html": doc, "sessions": len(sessions)}
