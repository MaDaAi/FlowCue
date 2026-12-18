# Architecture

FlowCue is a Java 21 / JavaFX desktop application (Maven multi-module) with optional Python
utilities. There is no server: all data lives in a local SQLite database.

```
core ─────────────┐   focus state machine, domain model, settings, schedules, Python bridge
persistence ──────┤   SQLite schema, migrations, repositories            (core)
security ─────────┤   secret storage (DPAPI), PKCE, log redaction        (core)
music ────────────┤   MusicProvider API, coordinator, Spotify provider   (core, security)
platform ─────────┤   Windows adapters, media keys, media sessions       (core, music)
analytics ────────┤   insights, goals, export                            (core, persistence)
app ──────────────┘   JavaFX UI, tray, mini player, services             (all of the above)
python/               optional report/insight tools, Windows media-session bridge
```

Dependencies only point downward; there are no cycles. `core` has no UI, database or OS code.

## Focus state machine (`core/focus/FocusEngine`)

Three user-facing states: `OFF`, `FOCUS`, `BREAK`. Allowed transitions:

| From | Command | To | Notes |
|---|---|---|---|
| OFF | lockIn | FOCUS | creates one session record |
| FOCUS | lockIn | FOCUS | no-op (prevents duplicates) |
| FOCUS | takeBreak(d / unlimited) | BREAK | |
| BREAK | resumeFocus / lockIn | FOCUS | break record saved |
| FOCUS, BREAK | endSession | OFF | record finalized, checkpoint cleared |
| any | timer | | countdown completes, pomodoro breaks, timed break ends |

Anything else throws `InvalidTransitionException`. Public methods are synchronized, and listeners are
called after the lock is released, so listener code can never deadlock the engine.

**Timing.** Time is measured as segments of `System.nanoTime()` (monotonic), not by counting ticks.
The host calls `tick()` every second. A monotonic gap larger than 30 s between ticks means the
process was suspended (sleep or hibernate). The configured `SleepBehavior` then excludes that
time (the default), ends the session, or keeps it. A wall-clock jump with no monotonic gap is
logged and otherwise ignored.

**Recovery.** Every transition, and every 15 s, writes a checkpoint (`active_session` table) and
updates the session row. After a crash, the user can resume the session; time while FlowCue was
closed is not counted. Or they can end it, and it is saved as `INTERRUPTED`. Orphaned `ACTIVE` rows
are repaired on startup.

**Failure isolation.** Persistence failures are reported as events and never stop focus. Music
runs on its own thread and is not part of the engine at all.

## Music

`MusicProvider` declares its capabilities (`PLAYBACK_STATE`, `RESUME`, `PAUSE`, `VOLUME`,
`RECENTLY_PLAYED`, ...) and unsupported calls throw `MusicException(UNSUPPORTED)`. Providers:

| Provider | State | Resume/Pause | History | Notes |
|---|---|---|---|---|
| Spotify (`SpotifyProvider`) | yes | yes | recently played | official Web API, PKCE, Premium for control |
| Windows media session | yes | yes (explicit play/pause) | no | Python + PyWinRT bridge to GSMTC |
| Local audio (`LocalAudioProvider`) | yes | yes | last track/position | JavaFX Media |
| Media keys | no | toggle only | no | never toggled automatically |
| None | - | - | - | focus without music |

`MusicCoordinator` applies the preferences at each transition and returns an `Outcome` instead of
throwing. It remembers exactly what it changed when a break started (paused, volume, playlist), so
resuming undoes only that. Failed commands start a backoff: exponential from 5 s up to 5 min, or
Spotify's `Retry-After`. Fatal reasons such as Premium required or not allowlisted stop the
fallback chain at once, so FlowCue never repeats commands that cannot succeed.

## Threads

| Thread | Work |
|---|---|
| JavaFX Application Thread | UI only |
| `flowcue-core` (1) | engine commands and ticks, session writes |
| `flowcue-music` (1) | all provider calls |
| `flowcue-io` (2) | database reads for screens, export, Python calls |
| `flowcue-timer` (1) | schedules ticks, polling and distraction checks |
| `flowcue-hotkeys` (1) | Win32 message loop for `RegisterHotKey` |

## Persistence

SQLite via `sqlite-jdbc`, WAL mode, `foreign_keys=ON`, `secure_delete=ON`. Migrations are
versioned SQL resources (`/db/V{n}__*.sql`). They are applied in a transaction after a `VACUUM INTO`
backup. A newer schema is refused. A corrupt database is moved aside, never deleted, and a fresh
one is created. All queries are parameterized. Timestamps are stored as UTC epoch milliseconds and
converted to the system time zone for display. Settings are stored as one JSON document, which
avoids a migration for every new preference. No tokens are stored in the database.

## Java to Python contract

`PythonRunner` starts `python -E -X utf8 run_flowcue_tools.py <command>` with no shell.
`PYTHON*` environment variables are removed and the working directory is the tools folder.

- Commands are allowlisted in Java: `ping`, `report`, `insights`, `media.sessions`, `media.state`, `media.command`.
- Input: one JSON object on stdin, at most 32 MiB.
- Output: `{"ok": true, "result": ...}` or `{"ok": false, "error": "..."}` on stdout, at most 4 MiB.
- Every call has a timeout. On timeout the process tree is killed.
- Python never sees credentials. Errors never include tracebacks.

FlowCue works fully without Python. Only HTML reports and the Windows media-session source need it.

## Distraction management

All of it runs in-process: a 2-second foreground-window check runs during FOCUS only. FlowCue
changes nothing in the system configuration (no hosts file, services or policies), so a crash,
reboot or uninstall cannot leave restrictions behind. Shell, recovery and accessibility processes
are protected and are never restricted.
