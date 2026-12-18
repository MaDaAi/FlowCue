# Platform support

Legend: **Verified** = run and checked on that OS. **Implemented** = code exists, automated tests pass, not checked by hand. **Not available** = no implementation yet.

| Capability | Windows 10/11 | macOS | Linux |
|---|---|---|---|
| Focus / break / timers / history / insights | Verified | Compiles; not verified | Compiles; not verified |
| SQLite persistence | Verified | Not verified | Not verified |
| Spotify Web API | Implemented (mocked tests; real account not tested) | same code | same code |
| Local audio (JavaFX Media) | Implemented | Not verified | Not verified (needs GStreamer codecs) |
| System media sessions | Implemented via GSMTC + Python (read verified) | Not available | Not available (MPRIS planned) |
| Media keys | Implemented | Not available | Not available |
| Secure credential storage | DPAPI, verified by tests | Session-only (Keychain planned) | Session-only (Secret Service planned) |
| System tray | Verified (AWT) | AWT menu bar icon, not verified | depends on desktop; not verified |
| Mini player | Verified | Not verified | Not verified |
| Global shortcuts | Verified (RegisterHotKey) | Not available | Not available |
| Launch at sign-in | Implemented (HKCU Run, installed app only) | Not available | Not available |
| Foreground app detection / strict mode | Implemented | Not available | Not available |
| Notifications | Tray balloon / toast | not verified | not verified |
| Installer | app-image verified; EXE/MSI via CI (WiX) | scripts prepared | scripts prepared |
| Android / iOS | Not started | | |

Mobile: Android would reuse `core`, `music` and `analytics` (plain Java) with an Android UI. iOS
would need a separate approach; Screen Time APIs (FamilyControls) require Apple entitlements and a
native component, which would need approval for an additional language. Neither is claimed.
