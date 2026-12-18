-- FlowCue schema v1. All timestamps are UTC epoch milliseconds.
CREATE TABLE preferences (
    key        TEXT PRIMARY KEY,
    value      TEXT    NOT NULL,
    updated_at INTEGER NOT NULL
);

CREATE TABLE project (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    name        TEXT    NOT NULL,
    color       TEXT,
    description TEXT,
    archived    INTEGER NOT NULL DEFAULT 0,
    created_at  INTEGER NOT NULL
);

CREATE TABLE task (
    id               INTEGER PRIMARY KEY AUTOINCREMENT,
    title            TEXT    NOT NULL,
    notes            TEXT,
    priority         TEXT    NOT NULL DEFAULT 'NORMAL',
    due_date         TEXT,
    estimate_minutes INTEGER,
    project_id       INTEGER REFERENCES project (id) ON DELETE SET NULL,
    completed        INTEGER NOT NULL DEFAULT 0,
    created_at       INTEGER NOT NULL,
    completed_at     INTEGER
);
CREATE INDEX idx_task_project ON task (project_id);

CREATE TABLE focus_profile (
    id             INTEGER PRIMARY KEY AUTOINCREMENT,
    name           TEXT    NOT NULL,
    music_provider TEXT,
    playlist_uri   TEXT,
    playback       TEXT    NOT NULL,
    mode           TEXT    NOT NULL,
    focus_minutes  INTEGER NOT NULL,
    break_minutes  INTEGER NOT NULL,
    break_music    TEXT    NOT NULL,
    restriction    TEXT    NOT NULL,
    project_id     INTEGER REFERENCES project (id) ON DELETE SET NULL,
    auto_resume    INTEGER NOT NULL DEFAULT 0,
    is_default     INTEGER NOT NULL DEFAULT 0,
    built_in       INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE focus_session (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    started_at  INTEGER NOT NULL,
    ended_at    INTEGER,
    focus_ms    INTEGER NOT NULL DEFAULT 0,
    break_ms    INTEGER NOT NULL DEFAULT 0,
    break_count INTEGER NOT NULL DEFAULT 0,
    mode        TEXT    NOT NULL,
    status      TEXT    NOT NULL,
    profile_id  INTEGER REFERENCES focus_profile (id) ON DELETE SET NULL,
    task_id     INTEGER REFERENCES task (id) ON DELETE SET NULL,
    project_id  INTEGER REFERENCES project (id) ON DELETE SET NULL,
    intention   TEXT,
    CHECK (focus_ms >= 0 AND break_ms >= 0)
);
CREATE INDEX idx_session_started ON focus_session (started_at);
CREATE INDEX idx_session_project ON focus_session (project_id);
CREATE INDEX idx_session_task ON focus_session (task_id);

CREATE TABLE break_session (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    session_id INTEGER NOT NULL REFERENCES focus_session (id) ON DELETE CASCADE,
    started_at INTEGER NOT NULL,
    ended_at   INTEGER NOT NULL,
    actual_ms  INTEGER NOT NULL,
    planned_ms INTEGER
);
CREATE INDEX idx_break_session ON break_session (session_id);

CREATE TABLE active_session (
    id       INTEGER PRIMARY KEY CHECK (id = 1),
    payload  TEXT    NOT NULL,
    saved_at INTEGER NOT NULL
);

-- Connection metadata only. Tokens are never stored in this database.
CREATE TABLE music_provider_connection (
    provider     TEXT PRIMARY KEY,
    display_name TEXT,
    connected_at INTEGER NOT NULL,
    scopes       TEXT
);

CREATE TABLE playback_context (
    provider    TEXT PRIMARY KEY,
    track_uri   TEXT,
    track_name  TEXT,
    artist      TEXT,
    context_uri TEXT,
    position_ms INTEGER,
    device_id   TEXT,
    device_name TEXT,
    was_playing INTEGER NOT NULL DEFAULT 0,
    saved_at    INTEGER NOT NULL
);

CREATE TABLE distraction_rule (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    kind       TEXT    NOT NULL,
    pattern    TEXT    NOT NULL,
    label      TEXT,
    allow      INTEGER NOT NULL DEFAULT 0,
    enabled    INTEGER NOT NULL DEFAULT 1,
    profile_id INTEGER REFERENCES focus_profile (id) ON DELETE CASCADE
);

CREATE TABLE focus_schedule (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    name       TEXT    NOT NULL,
    days       TEXT    NOT NULL,
    start_time TEXT    NOT NULL,
    end_time   TEXT    NOT NULL,
    profile_id INTEGER REFERENCES focus_profile (id) ON DELETE SET NULL,
    remind     INTEGER NOT NULL DEFAULT 1,
    auto_start INTEGER NOT NULL DEFAULT 0,
    enabled    INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE focus_goal (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    type       TEXT    NOT NULL,
    target     INTEGER NOT NULL,
    project_id INTEGER REFERENCES project (id) ON DELETE CASCADE,
    enabled    INTEGER NOT NULL DEFAULT 1
);
