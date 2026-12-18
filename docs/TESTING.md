# Testing

```
mvn test                        # all Java tests
cd python && python -m pytest   # Python tests
```

## What is covered

| Module | Tests | Kind |
|---|---|---|
| core | FocusEngine (29): transitions, invalid transitions, duplicate prevention, timers, pomodoro, countdown, breaks (timed/unlimited/extend/change), sleep handling (pause/end/count), clock jumps, missed ticks, recovery, persistence failure, listener isolation, concurrency | unit, deterministic `ManualClock` |
| core | ScheduleCalculator (7): weekdays, midnight crossing, DST gap and overlap, disabled | unit |
| core | DistractionMatcher (5), PythonRunner (6, real subprocess when Python 3.12+ exists) | unit / integration |
| persistence | 20: migrations, settings round-trip and sanitising, engine persistence, checkpoint codec, orphan repair, corrupt DB quarantine, newer-schema refusal, SQL injection, profiles, rules, schedules, goals, deletion | integration (real SQLite) |
| security | 7: PKCE RFC 7636 vector, state compare, redaction, DPAPI encryption at rest and tamper handling (Windows) | unit / OS integration |
| music | MusicCoordinator (20) with a deterministic fake provider; SpotifyProvider (14) against a **local fake Spotify HTTP server** (no real Spotify calls): refresh, rotation, 401 retry, revoked token, Premium/no-device/allowlist/rate-limit/quota mapping, full PKCE login with forged-state rejection, cancel and deny | mocked integration |
| platform | 6: shortcut parsing and reserved combos, real Win32 hotkey registration (Windows), foreground detection | unit / OS integration |
| analytics | 7: aggregation by local day/week/month/project/task, empty ranges, goals, CSV safety, JSON export, rules import validation | integration |
| app | 3: icon rendering, ICO header, data dir override | unit |
| python | 12: contract, validation, time zones (incl. Pythons without tzdata), HTML escaping, subprocess entry point | unit / integration |

Mocked tests are clearly separated from real integrations: no automated test talks to Spotify.
Real Spotify verification needs a developer Client ID and is a manual step (see the readiness
audit). The UI was checked by hand on Windows 11 (results in READINESS_AUDIT.md). No automated
JavaFX UI tests exist yet; TestFX is on the roadmap.

## Manual verification checklist

See `docs/READINESS_AUDIT.md`, section "Manual verification", for the 18 scenarios and their recorded results.
