# Known limitations (0.1.0)

- **Spotify needs your own Client ID** and Premium for playback control. A shared Client ID would
  need Spotify extended-quota approval, which FlowCue doesn't have.
- **Spotify was not tested against a real account** during development. All Spotify tests run
  against a local fake of the API. Real-account verification is a release blocker
  (READINESS_AUDIT checks M-01, M-02).
- **Windows media session requires Python 3.12+ and PyWinRT**, installed by the user. Reading
  sessions was verified; sending play/pause through FlowCue was not exercised, to avoid
  interrupting the developer's music during testing.
- **Media keys** can only toggle. FlowCue never toggles automatically.
- **Website restrictions** match browser window titles only. Precise per-page blocking (for
  example Shorts versus normal YouTube) would need a browser extension, which needs approval
  for JavaScript/TypeScript.
- **Strict mode minimizes** listed apps. It can't block them, and it can't touch apps running as
  administrator.
- **Schedules and reminders run only while FlowCue is running** (window or tray).
- **Sleep detection** uses monotonic gaps between 1-second ticks. A gap over 30 s is treated as
  suspension, which also covers a frozen app.
- **Click-through mini player** isn't available (JavaFX limitation).
- **macOS/Linux:** no secure credential store (sign-in lasts one session), and no hotkeys,
  startup, foreground detection or media sessions.
- **No automated UI tests** yet. UI checks were manual.
- **Installers** (EXE/MSI) need WiX and were not built on the development machine. Code signing
  isn't configured, so Windows SmartScreen will warn.
- **Python is not bundled.** Reports and media sessions use a system Python if one is installed.
- The "FlowCue" name hasn't had a trademark or domain check.
