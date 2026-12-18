# Readiness audit — FlowCue 0.1.0

_Audit date: 2026-12-17. Environment: Windows 11 Pro 10.0.26100, JDK 21.0.1, Maven 3.9.9, Python 3.12.6._

The repository was empty when work began. The **initial audit** is the first complete build (all modules and screens implemented), before the manual walk-through. The **final audit** is after fixing the defects that walk-through found. Every status below comes from a test run, a manual run on Windows 11, or reading the code, and the method column says which. Checks that were not exercised are marked NOT TESTED, not PASS.

## Summary

| Status | Initial | Final |
|---|---|---|
| PASS | 101 | 107 |
| FAIL | 3 | 1 |
| PARTIAL | 21 | 19 |
| BLOCKED | 4 | 4 |
| NOT APPLICABLE | 1 | 1 |
| NOT TESTED | 20 | 18 |
| **Total** | 150 | 150 |

- Verified failures/partials repaired: **6**
- Remaining FAIL: **1**; remaining BLOCKED (external): **4**
- Overall verified readiness (PASS / 150): initial **67.3%**, final **71.3%**
- Applicable-check readiness (PASS / (150 − N/A)): initial **67.8%**, final **71.8%**
- N/A justification: DT-15, macOS/Linux native adapters are outside the Windows-first release scope (spec §10). It is not counted as passing.

## Repairs made after the initial audit

- **CORE-07** Session summary is shown and dismissible: Summary skipped when session ended from another screen; now uses the main window as owner
- **CORE-08** Recorded focus time reviewable: Insights render threw on bar accessibility binding; fixed
- **CORE-18** Onboarding is short and skippable: Radio buttons looked like checkboxes and labels truncated; restyled and widened
- **UX-11** Insights charts and heatmap: Render crash fixed
- **UX-15** Background errors handled in UI: Consumer exceptions now caught and logged
- **TQ-02** Python tests pass: Java now sends local times; UTC fallback

Checked for the first time during the walk-through (not counted as repairs):

- **FB-13** Recovery prompt on restart (real process kill): NOT TESTED -> PARTIAL. Prompt shown; Resume restored FOCUS
- **AC-01** Keyboard navigation: NOT TESTED -> PARTIAL. Ctrl+L, Ctrl+8, Ctrl+Shift+E and Enter on dialogs worked; Tab order not walked

## Ledger

Columns: ID · Category · Check · Expected · Verification · Evidence · Initial · Severity · Files · Remediation · Retest · Final

| ID | Category | Check | Expected | Verification | Evidence | Initial | Severity | Files | Remediation | Retest | Final |
|---|---|---|---|---|---|---|---|---|---|---|---|
| CORE-01 | Core functionality | App builds from a clean checkout | `mvn package` succeeds | Build | BUILD SUCCESS, Maven 3.9.9 / JDK 21 | PASS | Critical | `pom.xml` | - | Re-run in final suite | **PASS** |
| CORE-02 | Core functionality | App launches to the dashboard | Main window opens | Manual run, Windows 11 | Screenshot during manual run | PASS | Critical | `FlowCueApp.java` | - | Re-run in final suite | **PASS** |
| CORE-03 | Core functionality | Lock In starts focus | State OFF->FOCUS, timer counts | Manual + FocusEngineTest | Timer 00:03 after click; unit tests | PASS | Critical | `FocusEngine.java` | - | Re-run in final suite | **PASS** |
| CORE-04 | Core functionality | Take a Break pauses focus time | Focus stops, break counts | Manual + tests | Break 09:57 remaining; focusAndBreakTimeAreSeparate | PASS | Critical | `FocusEngine.java` | - | Re-run in final suite | **PASS** |
| CORE-05 | Core functionality | Resume Focus returns to FOCUS | BREAK->FOCUS | Manual + tests | Observed 00:09 focus after resume | PASS | Critical | `FocusEngine.java` | - | Re-run in final suite | **PASS** |
| CORE-06 | Core functionality | End Session returns to OFF and saves | Record stored, OFF | Manual + PersistenceTest | Summary 10s focus, 1 break; row persisted across restart | PASS | Critical | `SessionRepository.java` | - | Re-run in final suite | **PASS** |
| CORE-07 | Core functionality | Session summary is shown and dismissible | Dialog with focus, breaks, status | Manual | Summary dialog seen; after fix it also appears when ending from History (retested) | PARTIAL | Medium | `DashboardView.java` | Summary skipped when session ended from another screen; now uses the main window as owner | Retested: PASS | **PASS** |
| CORE-08 | Core functionality | Recorded focus time reviewable | History and insights show sessions | Manual | Insights tiles 10s / 1 session | PARTIAL | High | `InsightsView.java` | Insights render threw on bar accessibility binding; fixed | Retested: PASS | **PASS** |
| CORE-09 | Core functionality | Settings persist across restarts | Values survive restart | PersistenceTest + manual | settingsRoundTripAndDefaults; theme kept | PASS | High | `SettingsRepository.java` | - | Re-run in final suite | **PASS** |
| CORE-10 | Core functionality | Sessions persist across restarts | History survives restart | Manual + test | fileDatabasePersistsAcrossReopen; 10s shown after relaunch | PASS | Critical | `Database.java` | - | Re-run in final suite | **PASS** |
| CORE-11 | Core functionality | Open-ended mode | Runs until ended | Unit test | focusAndBreakTimeAreSeparate | PASS | High | `FocusEngine.java` | - | Re-run in final suite | **PASS** |
| CORE-12 | Core functionality | Countdown mode | Ends as COMPLETED at target | Unit test | countdownCompletesAutomatically / EndedEarly | PASS | High | `FocusEngine.java` | - | Re-run in final suite | **PASS** |
| CORE-13 | Core functionality | Pomodoro mode | Short/long breaks cycle | Unit test | pomodoroCyclesShortAndLongBreaks | PASS | High | `FocusEngine.java` | - | Re-run in final suite | **PASS** |
| CORE-14 | Core functionality | Task-based focus | Session linked to task/project | Tests | attachTaskUpdatesSession; projectsTasksAndFocusTime | PASS | Medium | `SessionController.java` | - | Re-run in final suite | **PASS** |
| CORE-15 | Core functionality | Quick presets on dashboard | 25/50/90/Pomodoro/Open start | Manual (visual) | Preset chips rendered; start path shared with Lock In | PARTIAL | Low | `DashboardView.java` | Not each preset clicked | Re-run in final suite | **PARTIAL** |
| CORE-16 | Core functionality | Quick Lock In uses last profile | Last profile restored | Code review | SessionController.quickLockIn/initialProfile | NOT TESTED | Medium | `SessionController.java` | - | - | **NOT TESTED** |
| CORE-17 | Core functionality | Intention prompt optional and off by default | Default false; skippable | Code + settings default | AppSettings.intentionPrompt=false; Skip button | PARTIAL | Low | `DashboardView.java` | Dialog not exercised manually | Re-run in final suite | **PARTIAL** |
| CORE-18 | Core functionality | Onboarding is short and skippable | One page, Skip works | Manual | Skip reached dashboard; after fix: round radios, full labels, Start focusing saved choices (retested) | PARTIAL | Medium | `OnboardingDialog.java` | Radio buttons looked like checkboxes and labels truncated; restyled and widened | Retested: PASS | **PASS** |
| CORE-19 | Core functionality | No account or personal info required | Usable with no sign-in | Manual | Full loop done with no account | PASS | High | `-` | - | Re-run in final suite | **PASS** |
| CORE-20 | Core functionality | Every visible control works or is labelled unavailable | No dead controls | Manual walk-through | Unavailable features show reasons; History didn't refresh after a session ended while open (fixed, retested) | PARTIAL | Medium | `views/*` | Not every control clicked; History refresh fixed | Re-run in final suite | **PARTIAL** |
| MUS-01 | Music integration | MusicProvider interface with capability detection | Capabilities declared | Code + tests | MusicCapability; toggleOnlyProvider test | PASS | High | `MusicProvider.java` | - | Re-run in final suite | **PASS** |
| MUS-02 | Music integration | Unsupported capabilities reported | UNSUPPORTED error | Tests | MediaKeys never claims RESUME/PAUSE | PASS | Medium | `MusicProvider.java` | - | Re-run in final suite | **PASS** |
| MUS-03 | Music integration | Spotify PKCE authorization | S256, state, loopback 127.0.0.1 | Mock integration | fullPkceLoginFlow against local fake server | PASS | Critical | `SpotifyAuth.java` | - | Re-run in final suite | **PASS** |
| MUS-04 | Music integration | Spotify connect with a real account | Real sign-in succeeds | Manual with Client ID | No Spotify developer Client ID available in this environment | BLOCKED | High | `SpotifyProvider.java` | Needs user's Client ID + Premium account | - | **BLOCKED** |
| MUS-05 | Music integration | No client secret embedded | None in source/binary | Code search | grep finds no client_secret usage; test asserts not sent | PASS | Critical | `-` | - | Re-run in final suite | **PASS** |
| MUS-06 | Music integration | Token refresh and rotation | Refresh on expiry, store rotated token | Mock integration | refreshesToken..., rotatedRefreshTokenIsStored, expired401 | PASS | High | `SpotifyProvider.java` | - | Re-run in final suite | **PASS** |
| MUS-07 | Music integration | Revoked token handled | Disconnect + clear message | Mock integration | revokedRefreshTokenDisconnects | PASS | High | `SpotifyProvider.java` | - | Re-run in final suite | **PASS** |
| MUS-08 | Music integration | Smart resume chain | playing->resume->saved->recent->fallback | Unit tests | 6 coordinator tests | PASS | Critical | `MusicCoordinator.java` | - | Re-run in final suite | **PASS** |
| MUS-09 | Music integration | Focus continues when music fails | Engine unaffected | Design + tests | Music on separate thread; Outcome never throws | PASS | Critical | `MusicService.java` | - | Re-run in final suite | **PASS** |
| MUS-10 | Music integration | No active device handled | Clear message, offer Open Spotify | Tests | noDeviceFailsWithClearReason; 404 mapping | PASS | High | `MusicCoordinator.java` | - | Re-run in final suite | **PASS** |
| MUS-11 | Music integration | Premium requirement reported | PREMIUM_REQUIRED, no retries | Tests | premiumRequiredStopsFallbackChain | PASS | High | `SpotifyProvider.java` | - | Re-run in final suite | **PASS** |
| MUS-12 | Music integration | Rate limit / quota backoff | Retry-After honoured, no flood | Tests | mapsPremium...RateLimit, quotaExceededIsDistinct, backoff tests | PASS | High | `MusicCoordinator.java` | - | Re-run in final suite | **PASS** |
| MUS-13 | Music integration | Development-mode allowlist error | NOT_ALLOWLISTED message | Mock integration | 403 'not registered' mapped | PASS | Medium | `SpotifyProvider.java` | - | Re-run in final suite | **PASS** |
| MUS-14 | Music integration | Break music behaviours | Pause/continue/lower/playlist/unmanaged | Unit tests | 5 break tests | PASS | High | `MusicCoordinator.java` | - | Re-run in final suite | **PASS** |
| MUS-15 | Music integration | Restore focus music after break | Only undo what FlowCue changed | Unit tests | breakDoesNotResumeMusicTheUserHadPaused etc. | PASS | High | `MusicCoordinator.java` | - | Re-run in final suite | **PASS** |
| MUS-16 | Music integration | Now-playing player UI | Title, artist, art, progress, controls | Manual (no-music state) + code | Player rendered; real track display not seen | PARTIAL | Medium | `PlayerPane.java` | Needs real Spotify/local track | Re-run in final suite | **PARTIAL** |
| MUS-17 | Music integration | Windows media session read | Lists sessions incl. Spotify app | Manual (Python bridge) | Spotify session read; browser session skipped | PASS | High | `media_windows.py` | - | Re-run in final suite | **PASS** |
| MUS-18 | Music integration | Windows media session control from app | Play/pause via FlowCue | Manual | Not exercised (would interrupt user's music); app's Python lacks PyWinRT | NOT TESTED | High | `WindowsMediaSessionProvider.java` | Error message now names missing setup | - | **NOT TESTED** |
| MUS-19 | Music integration | Local audio playback | Plays folder, resumes last track | Manual | Not exercised (no test audio files) | NOT TESTED | Medium | `LocalAudioProvider.java` | - | - | **NOT TESTED** |
| MUS-20 | Music integration | Interruption reminder once | Single reminder | Unit test | interruptionReportedOnce | PASS | Low | `MusicCoordinator.java` | - | Re-run in final suite | **PASS** |
| FB-01 | Focus and break management | Invalid transitions rejected | InvalidTransitionException | Unit test | invalidTransitionsThrow | PASS | High | `FocusEngine.java` | - | Re-run in final suite | **PASS** |
| FB-02 | Focus and break management | Duplicate Lock In prevented | One session | Unit + concurrency test | duplicateLockInIsNoOp, concurrentCommandsProduceOneSession | PASS | Critical | `FocusEngine.java` | - | Re-run in final suite | **PASS** |
| FB-03 | Focus and break management | Break options 5/10/15/20/custom/unlimited | All selectable | Code + manual | Break menu; unlimitedBreakNeverEnds | PASS | Medium | `DashboardView.java` | - | Re-run in final suite | **PASS** |
| FB-04 | Focus and break management | Extend break | +5 min | Unit test | extendAndChangeBreak | PASS | Medium | `FocusEngine.java` | - | Re-run in final suite | **PASS** |
| FB-05 | Focus and break management | Change break duration | New length applies | Unit test | extendAndChangeBreak | PASS | Low | `FocusEngine.java` | - | Re-run in final suite | **PASS** |
| FB-06 | Focus and break management | Timed break end notifies once | One event | Unit test | timedBreakNotifiesOnce... | PASS | Medium | `FocusEngine.java` | - | Re-run in final suite | **PASS** |
| FB-07 | Focus and break management | Auto-resume after break optional | Resumes when enabled | Unit test | timedBreakAutoResumes | PASS | Medium | `FocusEngine.java` | - | Re-run in final suite | **PASS** |
| FB-08 | Focus and break management | Sleep excluded by default | Gap not counted | Unit test | sleepIsExcludedByDefault | PASS | High | `FocusEngine.java` | - | Re-run in final suite | **PASS** |
| FB-09 | Focus and break management | Sleep behaviour configurable | Pause/End/Count | Unit tests | sleepCanEndSession, sleepCanBeCounted | PASS | Medium | `SleepBehavior.java` | - | Re-run in final suite | **PASS** |
| FB-10 | Focus and break management | Real sleep/hibernate on hardware | Excluded after resume | Manual | Not performed (would sleep the development machine) | NOT TESTED | High | `-` | - | - | **NOT TESTED** |
| FB-11 | Focus and break management | Clock changes don't corrupt time | Monotonic elapsed | Unit test | wallClockChangeDoesNotAffectElapsed | PASS | High | `FocusEngine.java` | - | Re-run in final suite | **PASS** |
| FB-12 | Focus and break management | Crash recovery | Resume or save interrupted | Tests | recoverRestoresFocusState/Break, discardRecovery | PASS | High | `FocusEngine.java` | - | Re-run in final suite | **PASS** |
| FB-13 | Focus and break management | Recovery prompt on restart (real process kill) | Dialog offered | Manual: Lock In, kill java.exe, relaunch | Prompt shown; Resume restored FOCUS | NOT TESTED | Medium | `FlowCueApp.java` | Dialog text/buttons were truncated; dialog min width and wrapping added | Retested: PARTIAL | **PARTIAL** |
| FB-14 | Focus and break management | Long-focus break suggestion optional | Off by default | Code | longFocusReminderMinutes=0 | PASS | Low | `SessionController.java` | - | Re-run in final suite | **PASS** |
| FB-15 | Focus and break management | No shaming language | Neutral copy | Review of UI text | Summary 'Session saved.'; goals note | PASS | Low | `views/*` | - | Re-run in final suite | **PASS** |
| UX-01 | UI and UX | Original visual identity | Own palette and icon | Review | Token CSS; IconPainter mark | PASS | Medium | `base.css` | - | Re-run in final suite | **PASS** |
| UX-02 | UI and UX | Default dark palette matches spec | #101216 etc. | Code | dark.css values | PASS | Low | `dark.css` | - | Re-run in final suite | **PASS** |
| UX-03 | UI and UX | Light theme | Readable light UI | Manual | Light dashboard screenshot | PASS | Medium | `light.css` | - | Re-run in final suite | **PASS** |
| UX-04 | UI and UX | System theme | Follows Windows setting | Code | Registry AppsUseLightTheme read | NOT TESTED | Low | `Theme.java` | - | - | **NOT TESTED** |
| UX-05 | UI and UX | Custom accent colour | Validated hex applied | Code | rootStyle validates #RRGGBB | PARTIAL | Low | `Theme.java` | Not checked visually | Re-run in final suite | **PARTIAL** |
| UX-06 | UI and UX | Dashboard: primary action obvious | Large Lock In | Manual | Screenshot | PASS | High | `DashboardView.java` | - | Re-run in final suite | **PASS** |
| UX-07 | UI and UX | Focus indicator not colour-only | Text + symbol | Manual | '● Focusing', '❚❚ On a break' | PASS | Medium | `DashboardView.java` | - | Re-run in final suite | **PASS** |
| UX-08 | UI and UX | Break interface | Remaining time, resume, extend, end | Manual | Break screenshot | PASS | High | `DashboardView.java` | - | Re-run in final suite | **PASS** |
| UX-09 | UI and UX | Minimal focus view | Sidebar hidden | Code | MainWindow.setMinimal | NOT TESTED | Low | `MainWindow.java` | - | - | **NOT TESTED** |
| UX-10 | UI and UX | All 17 screens present | Each reachable | Manual nav | Focus, Music, Tasks, Projects, Profiles, Schedule, Insights, History, Distractions, Settings, Help + onboarding/widget/summary | PASS | Medium | `FlowCueApp.java` | - | Re-run in final suite | **PASS** |
| UX-11 | UI and UX | Insights charts and heatmap | Real data rendered | Manual | Pies, bars, heatmap seen after fix | PARTIAL | Medium | `InsightsView.java` | Render crash fixed | Retested: PASS | **PASS** |
| UX-12 | UI and UX | No fabricated statistics | Empty states show zero | Test | emptyRangeIsZeroNotFabricated | PASS | High | `InsightsService.java` | - | Re-run in final suite | **PASS** |
| UX-13 | UI and UX | Resizable with minimum size | Min 860x600 | Code + manual | Maximize/restore worked | PASS | Low | `MainWindow.java` | - | Re-run in final suite | **PASS** |
| UX-14 | UI and UX | Background work off FX thread | No UI freeze on I/O | Code review | Ui.then/ctx.async everywhere | PASS | High | `Ui.java` | - | Re-run in final suite | **PASS** |
| UX-15 | UI and UX | Background errors handled in UI | No silent crash | Manual | Exception escaped in Ui.then consumer | FAIL | Medium | `Ui.java` | Consumer exceptions now caught and logged | Retested: PASS | **PASS** |
| DT-01 | Desktop and platform integration | System tray icon with menu | Lock In/Break/Resume/End/Open/Quit | Manual | Tray installed (no errors); menu not opened by automation | PARTIAL | High | `TrayManager.java` | - | Re-run in final suite | **PARTIAL** |
| DT-02 | Desktop and platform integration | Tray icon reflects state | Colour + tooltip | Code | Variant per state | NOT TESTED | Low | `TrayManager.java` | - | - | **NOT TESTED** |
| DT-03 | Desktop and platform integration | Close vs Quit distinguished | Close hides to tray | Code | onCloseRequest | NOT TESTED | Medium | `FlowCueApp.java` | - | - | **NOT TESTED** |
| DT-04 | Desktop and platform integration | Floating mini player | Shows state, timer, controls | Manual | Widget shown; Lock In and End used from it | PASS | High | `FloatingWidget.java` | - | Re-run in final suite | **PASS** |
| DT-05 | Desktop and platform integration | Widget always on top / opacity | Settings applied | Manual (on-top) + code | Widget stayed above main window | PARTIAL | Low | `FloatingWidget.java` | - | Re-run in final suite | **PARTIAL** |
| DT-06 | Desktop and platform integration | Widget position remembered, multi-monitor safe | Restores; resets if screen gone | Code | Screen.getScreensForRectangle check | NOT TESTED | Low | `FloatingWidget.java` | - | - | **NOT TESTED** |
| DT-07 | Desktop and platform integration | Widget click-through | Supported or labelled | Review | Labelled unavailable | PASS | Low | `SettingsView.java` | - | Re-run in final suite | **PASS** |
| DT-08 | Desktop and platform integration | Global shortcuts register | Win32 RegisterHotKey | Test + manual | windowsHotkeysRegisterAndDetectConflicts; OS reported the combo held | PASS | Medium | `WindowsHotkeys.java` | - | Re-run in final suite | **PASS** |
| DT-09 | Desktop and platform integration | Shortcut conflicts detected | Failure reported | Code | RegisterHotKey false -> message | PARTIAL | Low | `WindowsHotkeys.java` | Real conflict not provoked | Re-run in final suite | **PARTIAL** |
| DT-10 | Desktop and platform integration | Critical shortcuts refused | Alt+F4, Ctrl+C rejected | Unit test | rejectsUnsafeOrInvalidShortcuts | PASS | Medium | `HotkeyParser.java` | - | Re-run in final suite | **PASS** |
| DT-11 | Desktop and platform integration | Launch at startup | HKCU Run on opt-in | Code | Only for installed exe; not tested | NOT TESTED | Low | `WindowsStartup.java` | - | - | **NOT TESTED** |
| DT-12 | Desktop and platform integration | Start minimized | Starts in tray | Code | --minimized flag | NOT TESTED | Low | `FlowCueApp.java` | - | - | **NOT TESTED** |
| DT-13 | Desktop and platform integration | Window position restored | Bounds saved on close | Code | saveBounds/restoreBounds | NOT TESTED | Low | `MainWindow.java` | - | - | **NOT TESTED** |
| DT-14 | Desktop and platform integration | Foreground app detection | Process name of front window | Test | windowsForegroundDetectionDoesNotThrow | PARTIAL | Medium | `WindowsPlatform.java` | Value not asserted | Re-run in final suite | **PARTIAL** |
| DT-15 | Desktop and platform integration | macOS / Linux integrations | Native adapters | Review | Generic fallback only | NOT APPLICABLE | Informational | `GenericPlatform.java` | Out of scope for Windows-first release (spec section 10) | - | **NOT APPLICABLE** |
| DI-01 | Distraction management | Level 1 music-only is default | No restrictions | Code + test | AppSettings default MUSIC_ONLY | PASS | High | `AppSettings.java` | - | Re-run in final suite | **PASS** |
| DI-02 | Distraction management | Gentle reminders | Dismissible notice | Code | DistractionMonitor.check | NOT TESTED | Medium | `DistractionMonitor.java` | - | - | **NOT TESTED** |
| DI-03 | Distraction management | Strict mode requires explicit opt-in | Confirmation + ack | Test + code | settingsSanitize...StrictNeedsAck | PASS | High | `DistractionsView.java` | - | Re-run in final suite | **PASS** |
| DI-04 | Distraction management | Strict mode minimizes, never kills | ShowWindow minimize only | Code review | No process termination code exists | PARTIAL | High | `WindowsPlatform.java` | Not exercised live | Re-run in final suite | **PARTIAL** |
| DI-05 | Distraction management | Restrictions lifted on break | Monitor paused | Code | pauseForBreak | PARTIAL | High | `SessionController.java` | - | Re-run in final suite | **PARTIAL** |
| DI-06 | Distraction management | Restrictions cleaned after crash/uninstall | Nothing persistent | Design review | No OS state written | PASS | Critical | `DistractionMonitor.java` | - | Re-run in final suite | **PASS** |
| DI-07 | Distraction management | Emergency exit | Pause restrictions 15 min | Code | pauseFor button | PARTIAL | High | `DashboardView.java` | - | Re-run in final suite | **PARTIAL** |
| DI-08 | Distraction management | Allow lists override blocks | Allow wins | Unit test | allowRuleWins | PASS | Medium | `DistractionMatcher.java` | - | Re-run in final suite | **PASS** |
| DI-09 | Distraction management | Import/export rules | Validated JSON | Test | rulesRoundTripAndRejectsBadFiles | PASS | Low | `DataExporter.java` | - | Re-run in final suite | **PASS** |
| DI-10 | Distraction management | Granular website blocking via extension | Per-section blocking | Review | Requires JS/TS approval | BLOCKED | Medium | `-` | Awaiting approval for extension language | - | **BLOCKED** |
| PE-01 | Persistence and data integrity | Versioned migrations | schema_version tracked | Test | migrationCreatesLatestSchema | PASS | High | `Database.java` | - | Re-run in final suite | **PASS** |
| PE-02 | Persistence and data integrity | Migration backup and rollback | Transactional | Code | VACUUM INTO + rollback | PARTIAL | Medium | `Database.java` | No v2 migration yet to exercise | Re-run in final suite | **PARTIAL** |
| PE-03 | Persistence and data integrity | Foreign keys and indexes | Enforced | Test | project delete nulls links | PASS | Medium | `V1__initial.sql` | - | Re-run in final suite | **PASS** |
| PE-04 | Persistence and data integrity | Parameterized queries | Injection inert | Test | sqlInjectionIsInert | PASS | Critical | `*Repository.java` | - | Re-run in final suite | **PASS** |
| PE-05 | Persistence and data integrity | Corrupt DB handling | Quarantine, fresh DB | Test | corruptDatabaseIsQuarantinedNotDeleted | PASS | High | `Database.java` | - | Re-run in final suite | **PASS** |
| PE-06 | Persistence and data integrity | Newer schema refused | Clear error | Test | newerSchemaIsRefused | PASS | Medium | `Database.java` | - | Re-run in final suite | **PASS** |
| PE-07 | Persistence and data integrity | Orphan sessions repaired | ACTIVE rows closed | Test | orphanActiveRowsAreRepaired | PASS | Medium | `SessionRepository.java` | - | Re-run in final suite | **PASS** |
| PE-08 | Persistence and data integrity | Timestamps UTC, local display | Epoch ms; zone conversion | Test | local day aggregation in Berlin | PASS | Medium | `InsightsService.java` | - | Re-run in final suite | **PASS** |
| PE-09 | Persistence and data integrity | Data export CSV/JSON | Files written | Tests | csvExportIsSafe, jsonExport... | PASS | Medium | `DataExporter.java` | - | Re-run in final suite | **PASS** |
| PE-10 | Persistence and data integrity | Data deletion | Single/all/everything | Tests | deleteSingleSessionAndAllHistory, deleteAllPersonalData | PASS | High | `DataStore.java` | - | Re-run in final suite | **PASS** |
| SE-01 | Security and privacy | PKCE S256 correct | RFC 7636 vector | Unit test | pkceMatchesRfc7636AppendixB | PASS | Critical | `Pkce.java` | - | Re-run in final suite | **PASS** |
| SE-02 | Security and privacy | OAuth state validated | Forged callback rejected | Test | fullPkceLoginFlow forged state 400 | PASS | Critical | `SpotifyAuth.java` | - | Re-run in final suite | **PASS** |
| SE-03 | Security and privacy | Loopback listener bound to 127.0.0.1 | Not on LAN | Code | InetAddress.getLoopbackAddress() | PASS | High | `SpotifyAuth.java` | - | Re-run in final suite | **PASS** |
| SE-04 | Security and privacy | Least-privilege scopes | 5 scopes | Code | SpotifyConfig.SCOPES | PASS | Medium | `SpotifyConfig.java` | - | Re-run in final suite | **PASS** |
| SE-05 | Security and privacy | Refresh token encrypted at rest | DPAPI, no plaintext | Test (Windows) | dpapiStoreEncryptsAtRest | PASS | Critical | `DpapiSecretStore.java` | - | Re-run in final suite | **PASS** |
| SE-06 | Security and privacy | No plaintext fallback | Memory-only elsewhere | Code + test | MemorySecretStore | PASS | High | `SecretStores.java` | - | Re-run in final suite | **PASS** |
| SE-07 | Security and privacy | Tokens never logged | Redaction | Unit test | redactsTokens | PASS | High | `Redaction.java` | - | Re-run in final suite | **PASS** |
| SE-08 | Security and privacy | No tokens in database | Schema has no token columns | Review + test | JSON export contains no 'token' | PASS | High | `V1__initial.sql` | - | Re-run in final suite | **PASS** |
| SE-09 | Security and privacy | External metadata sanitized | Control/bidi stripped | Unit test | sanitizerRejectsHostileMetadata | PASS | Medium | `MetadataSanitizer.java` | - | Re-run in final suite | **PASS** |
| SE-10 | Security and privacy | Subprocess safety | Allowlist, no shell, timeout | Tests | PythonRunnerTest (6) | PASS | High | `PythonRunner.java` | - | Re-run in final suite | **PASS** |
| SE-11 | Security and privacy | CSV formula injection prevented | Prefix neutralized | Test | csvExportIsSafe | PASS | Medium | `DataExporter.java` | - | Re-run in final suite | **PASS** |
| SE-12 | Security and privacy | No telemetry | None sent | Code search | No analytics endpoints | PASS | Medium | `-` | - | Re-run in final suite | **PASS** |
| SE-13 | Security and privacy | Privacy policy draft accurate | Describes real behaviour | Review | docs/PRIVACY.md | PASS | Medium | `PRIVACY.md` | - | Re-run in final suite | **PASS** |
| SE-14 | Security and privacy | Threat model documented | Threats/mitigations/residual | Review | docs/THREAT_MODEL.md | PASS | Medium | `THREAT_MODEL.md` | - | Re-run in final suite | **PASS** |
| SE-15 | Security and privacy | Dependency vulnerability audit | Automated scan | CI | dependency-review on PRs only; no full CVE scan run locally | PARTIAL | Medium | `ci.yml` | Run OWASP/OSV scan before release | Re-run in final suite | **PARTIAL** |
| AC-01 | Accessibility | Keyboard navigation | Ctrl+1-9, Ctrl+L/B, Tab order | Manual | Ctrl+L, Ctrl+8, Ctrl+Shift+E and Enter on dialogs worked; Tab order not walked | NOT TESTED | High | `MainWindow.java` | - | Retested: PARTIAL | **PARTIAL** |
| AC-02 | Accessibility | Visible focus indicators | Accent border on focus | Manual | Focused button ring visible in screenshots | PASS | Medium | `base.css` | - | Re-run in final suite | **PASS** |
| AC-03 | Accessibility | Accessible names on icon buttons | accessibleText set | Code | Ui.iconButton | PASS | Medium | `Ui.java` | - | Re-run in final suite | **PASS** |
| AC-04 | Accessibility | Status not colour-only | Text/symbols | Manual | State pills | PASS | Medium | `DashboardView.java` | - | Re-run in final suite | **PASS** |
| AC-05 | Accessibility | Contrast | Readable text | Manual (visual) | No measured ratios | PARTIAL | Medium | `dark.css` | Measure with a contrast tool | Re-run in final suite | **PARTIAL** |
| AC-06 | Accessibility | Scalable text | 0.8x-1.6x | Code | fontScale setting | NOT TESTED | Low | `Theme.java` | - | - | **NOT TESTED** |
| AC-07 | Accessibility | Screen reader (Narrator) | Readable labels | Manual | Not tested | NOT TESTED | Medium | `-` | - | - | **NOT TESTED** |
| AC-08 | Accessibility | Reduced motion | Setting honoured | Code | Setting exists; app has no animations | PARTIAL | Low | `Theme.java` | - | Re-run in final suite | **PARTIAL** |
| PR-01 | Performance and reliability | Cold/warm startup measured | Documented numbers | perf.ps1 on packaged app | See Performance section | PASS | Medium | `PERFORMANCE.md` | - | Re-run in final suite | **PASS** |
| PR-02 | Performance and reliability | Idle memory measured | Documented | perf.ps1 | See Performance section | PASS | Medium | `PERFORMANCE.md` | - | Re-run in final suite | **PASS** |
| PR-03 | Performance and reliability | Idle CPU measured | Documented | perf.ps1 | See Performance section | PASS | Medium | `PERFORMANCE.md` | - | Re-run in final suite | **PASS** |
| PR-04 | Performance and reliability | Active-session CPU measured | Documented | Manual | Not measured separately | NOT TESTED | Low | `-` | - | - | **NOT TESTED** |
| PR-05 | Performance and reliability | Timer accuracy | No drift from tick counting | Unit tests | missedTicksDoNotLoseTime; segment-based | PASS | High | `FocusEngine.java` | - | Re-run in final suite | **PASS** |
| PR-06 | Performance and reliability | Polling bounded | <=1 req/5s visible, 30s hidden | Code | MusicService.schedulePolling | PASS | Medium | `MusicService.java` | - | Re-run in final suite | **PASS** |
| PR-07 | Performance and reliability | Persistence failure doesn't stop focus | Events only | Unit test | persistenceFailureNeverBlocksFocus | PASS | High | `FocusEngine.java` | - | Re-run in final suite | **PASS** |
| TQ-01 | Testing and code quality | Java unit tests pass | All green | mvn test | 124 tests, 0 failures | PASS | High | `*/src/test` | - | Re-run in final suite | **PASS** |
| TQ-02 | Testing and code quality | Python tests pass | All green | pytest locally + CI | 12 passed; first CI run caught a missing-tzdata crash on Windows Python, fixed | FAIL | Medium | `python/tests` | Java now sends local times; UTC fallback | Retested: PASS | **PASS** |
| TQ-03 | Testing and code quality | Deterministic mocked providers | FakeMusicProvider, fake Spotify server | Review | Test sources | PASS | Medium | `music/src/test` | - | Re-run in final suite | **PASS** |
| TQ-04 | Testing and code quality | Mocked vs real tests distinguished | Documented | Review | TESTING.md | PASS | Low | `TESTING.md` | - | Re-run in final suite | **PASS** |
| TQ-05 | Testing and code quality | Automated UI tests | TestFX suite | - | None yet | FAIL | Medium | `-` | Add TestFX (roadmap) | Re-run in final suite | **FAIL** |
| TQ-06 | Testing and code quality | CI workflow | Build/test on 3 OS | Review | First run: Linux + macOS green, Windows failed on Python tests (fixed) | PARTIAL | Medium | `ci.yml` | - | Re-run in final suite | **PARTIAL** |
| TQ-07 | Testing and code quality | No circular module dependencies | Acyclic | Maven reactor | Reactor order resolves | PASS | Medium | `pom.xml` | - | Re-run in final suite | **PASS** |
| TQ-08 | Testing and code quality | Compiler warnings enabled | -Xlint:all | Build | pom compilerArgs | PASS | Low | `pom.xml` | - | Re-run in final suite | **PASS** |
| PK-01 | Packaging and distribution | Self-contained app image with bundled runtime | Runs without Java installed | package.ps1 app-image | dist/FlowCue/FlowCue.exe launched (85 MB) | PASS | High | `package.ps1` | - | Re-run in final suite | **PASS** |
| PK-02 | Packaging and distribution | Windows EXE/MSI installer | Installer built | jpackage + WiX | WiX not installed locally; CI job prepared | BLOCKED | High | `package.ps1` | Install WiX 3 or run CI | - | **BLOCKED** |
| PK-03 | Packaging and distribution | Install/uninstall verified | Clean VM | Manual | Not performed | NOT TESTED | High | `-` | - | - | **NOT TESTED** |
| PK-04 | Packaging and distribution | Original icon in all formats | ICO + PNGs | Generated | assets/icons | PASS | Low | `IconPainter.java` | - | Re-run in final suite | **PASS** |
| PK-05 | Packaging and distribution | Code signing | Signed binaries | - | No certificate | BLOCKED | Medium | `-` | Obtain code-signing certificate | - | **BLOCKED** |
| PK-06 | Packaging and distribution | Third-party notices | Complete | Review vs app/target/lib | THIRD_PARTY_NOTICES.md | PASS | Medium | `THIRD_PARTY_NOTICES.md` | - | Re-run in final suite | **PASS** |
| PK-07 | Packaging and distribution | macOS / Linux packages | dmg / deb | Scripts | Prepared, not run | NOT TESTED | Low | `packaging/*` | - | - | **NOT TESTED** |
## Manual verification (Windows 11, 2026-12-17)

| # | Scenario | Result |
|---|---|---|
| 1 | Open FlowCue and start focus | PASS: Lock In started the timer |
| 2 | Resume a paused Spotify track | BLOCKED: no Spotify developer Client ID in this environment |
| 3 | Begin focus while music is already playing | BLOCKED (Spotify). Mocked test passes |
| 4 | Begin focus with no active playback device | BLOCKED (Spotify). Mocked test passes |
| 5 | Take a break and pause music | PARTIAL: break verified with "No music"; music pause covered by mocked tests only |
| 6 | Resume focus and restore music | PARTIAL: as above |
| 7 | End focus | PASS: summary shown, record saved |
| 8 | Minimize to tray | NOT TESTED: tray installed without errors; close-to-tray not exercised |
| 9 | Use the floating widget | PASS: shown, Lock In and End used from it |
| 10 | Use global shortcuts | PARTIAL: registration verified; the OS reported FlowCue holding Ctrl+Alt+F, but the key press was not sent |
| 11 | Disconnect Spotify | BLOCKED (Spotify). Mocked test passes |
| 12 | Restart the application during focus | PASS: recovery prompt, Resume restored focus |
| 13 | Put the computer to sleep | NOT TESTED: unit tests only |
| 14 | Recover from network loss | PARTIAL: mocked NETWORK mapping test; no live disconnect |
| 15 | Recover from application failure | PASS: force-killed process, recovered on relaunch |
| 16 | Verify distraction restrictions are removed | NOT TESTED live: by design nothing persists |
| 17 | Export session history | NOT TESTED via UI; export code covered by tests |
| 18 | Delete user data | NOT TESTED via UI; deletion code covered by tests |

Also checked by hand: Insights charts and heatmap, light theme, Music screen, Windows media-session
detection (Spotify desktop session found, browser session skipped), and persistence across restarts.

## Performance

See [PERFORMANCE.md](PERFORMANCE.md): about 2.1 s to a ready UI, about 197 MB working set idle, idle CPU below 0.02 %.

## Technology verification

| Item | Value |
|---|---|
| Java source files | 127 main + 13 test |
| Java lines | 14,842 (12,892 main) |
| Python source files | 8 (467 lines) |
| Share of code | about 97 % Java, 3 % Python. Python is used only where it adds something: WinRT media sessions, reports and insights. It was not padded to reach a ratio |
| Other files | Maven XML (8), JavaFX CSS (3), SQL migration (1), Markdown docs, PowerShell/shell packaging scripts (3), GitHub Actions YAML (1), TOML (pyproject), JSON (example config), icons |
| Rust, Cargo, Tauri, Electron | none (checked: no `.rs`, `Cargo.toml`, `package.json`, `tauri` or `electron` references) |
| Additional application languages | none |
