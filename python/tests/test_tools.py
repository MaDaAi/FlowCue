import io
import json
import subprocess
import sys
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from flowcue_tools import cli, insights, report  # noqa: E402

# 2026-03-02 09:00 UTC (a Monday)
BASE = 1772442000000
HOUR = 3_600_000


def sessions():
    return [
        {"startedAt": BASE, "focusMillis": 50 * 60_000, "breakMillis": 10 * 60_000, "status": "COMPLETED", "project": "Math"},
        {"startedAt": BASE + 2 * HOUR, "focusMillis": 25 * 60_000, "breakMillis": 0, "status": "ENDED_EARLY"},
        {"startedAt": BASE + 24 * HOUR, "focusMillis": 90 * 60_000, "breakMillis": 15 * 60_000, "status": "COMPLETED", "project": "Code"},
    ]


def call(command, payload):
    out = io.StringIO()
    code = cli.main([command], io.StringIO(json.dumps(payload)), out)
    return code, json.loads(out.getvalue())


def test_ping():
    code, res = call("ping", {})
    assert code == 0 and res["ok"] and res["result"]["version"]


def test_unknown_command_rejected():
    out = io.StringIO()
    assert cli.main(["rm -rf"], io.StringIO("{}"), out) == 2
    assert json.loads(out.getvalue())["ok"] is False


def test_insights_values():
    r = insights.compute({"sessions": sessions(), "zone": "UTC"})
    assert r["sessions"] == 3
    assert r["totalFocusMillis"] == 165 * 60_000
    assert r["medianSessionMillis"] == 50 * 60_000
    assert r["completionRate"] == pytest.approx(0.667, abs=0.001)
    assert r["bestWeekday"] == "Tuesday"
    assert r["activeDays"] == 2
    assert "does not measure attention" in r["disclaimer"]


def test_insights_respects_time_zone():
    try:
        from zoneinfo import ZoneInfo
        ZoneInfo("Asia/Tokyo")
    except Exception:
        pytest.skip("no IANA time-zone database on this Python")
    r = insights.compute({"sessions": sessions()[:1], "zone": "Asia/Tokyo"})
    assert r["bestHour"] == 18  # 09:00 UTC = 18:00 JST


def test_local_times_from_java_need_no_tz_database():
    data = sessions()[:1]
    data[0]["startedLocal"] = "2026-03-02T18:00:00"
    r = insights.compute({"sessions": data, "zone": "Asia/Tokyo"})
    assert r["bestHour"] == 18


def test_unknown_zone_falls_back_to_utc():
    r = insights.compute({"sessions": sessions()[:1], "zone": "Not/AZone"})
    assert r["bestHour"] == 9


def test_insights_empty():
    assert insights.compute({"sessions": []})["sessions"] == 0


def test_invalid_input_is_reported_not_raised():
    code, res = call("insights", {"sessions": [{"startedAt": "x"}]})
    assert code == 1 and res["ok"] is False and "invalid input" in res["error"]
    code, res = call("insights", {"sessions": [{"startedAt": BASE, "focusMillis": -1}]})
    assert res["ok"] is False


def test_non_object_input():
    out = io.StringIO()
    assert cli.main(["insights"], io.StringIO("[1,2]"), out) == 1


def test_report_escapes_html():
    data = sessions()
    data[0]["project"] = "<script>alert(1)</script>"
    r = report.build_report({"sessions": data, "zone": "UTC", "title": "<b>x</b>"})
    assert "<script>alert" not in r["html"]
    assert "&lt;script&gt;" in r["html"]
    assert "Content-Security-Policy" in r["html"]
    assert r["sessions"] == 3


def test_media_unavailable_is_clean_error():
    code, res = call("media.state", {})
    # Either winrt is missing / not Windows (clean message) or it works and returns a result.
    assert ("result" in res) or ("error" in res and "internal" not in res["error"])


def test_subprocess_contract():
    proc = subprocess.run(
        [sys.executable, "-E", "-X", "utf8", str(ROOT / "run_flowcue_tools.py"), "ping"],
        input="{}", capture_output=True, text=True, timeout=30, cwd=ROOT,
    )
    assert proc.returncode == 0
    assert json.loads(proc.stdout)["ok"] is True
