# Development roadmap

| Phase | Status |
|---|---|
| 1. Foundation: Maven modules, JavaFX app, design system, SQLite, settings, state machine, timers, history, dashboard | Done |
| 2. Music: provider API, Spotify PKCE, playback state, resume chain, devices, fallback, media sessions, local audio, error handling | Done (real Spotify account verification pending) |
| 3. Desktop: tray, mini player, global shortcuts, startup, window persistence, session recovery, multi-monitor positions | Done (Windows) |
| 4. Productivity: tasks, projects, profiles, insights, goals, schedules, export | Done |
| 5. Distractions: detection, gentle reminders, strict minimize, emergency exit, cleanup by design | Done (Windows); browser extension awaiting approval |
| 6. Production readiness: audit, packaging, docs | In progress: signing, installer build, real-account tests |
| 7. Platform expansion: macOS Keychain + media, Linux MPRIS + Secret Service, Android, iOS evaluation | Not started |

## Next up

1. Verify Spotify end-to-end with a real Premium account; record results.
2. Build and test EXE/MSI install, upgrade and uninstall on a clean Windows VM.
3. Add TestFX UI tests for the dashboard flow.
4. Code signing certificate and release signing.
5. Bundle an embeddable Python runtime so media sessions work without a separate install.
6. Linux MPRIS provider (D-Bus) and Secret Service store; macOS Keychain store.
7. Optional browser extension (needs approval for JavaScript/TypeScript).
