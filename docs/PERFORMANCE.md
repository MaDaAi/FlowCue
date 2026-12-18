# Performance measurements

Measured 2026-12-17 on the packaged app image (`dist/FlowCue/FlowCue.exe`, bundled jlink runtime,
`-Xmx256m`). Scripts: PowerShell `Start-Process` + `Get-Process`, summing all FlowCue processes.

**Test machine:** AMD Ryzen 5 5500 (6 cores / 12 threads), 32 GB RAM, Windows 11 Pro 10.0.26100, NVMe SSD,
many other desktop apps running (browsers, Spotify, Discord, Steam).

| Metric | Result | Method |
|---|---|---|
| Startup, process start to UI ready (first launch after build) | 2.10 s | `UI ready` log line (JVM start to first frame plus deferred work) |
| Startup, repeated launches (4 runs) | 2.05 / 2.25 / 2.38 / 2.09 s | same |
| Idle memory (window open, no session, 15 s after start) | 197 MB working set, 279–286 MB private | 2 runs |
| Idle CPU (30 s window, no session) | 0.004–0.017 % of total CPU (0.016–0.062 CPU-seconds per 30 s) | 2 runs |
| Active-session CPU | not measured separately | timer tick is one 1 s scheduled task plus a UI update |
| Music polling | Spotify: 1 request / 5 s while a player is visible, 1 / 30 s when hidden; media session: 1 / 10 s visible | by design (`MusicService`) |
| Timer accuracy | elapsed time from monotonic segments; tests show no drift from missed ticks or clock changes | `FocusEngineTest` |
| Database | all reads indexed by `started_at`; whole-history queries for insights on a 1-session DB; not load-tested | - |

A true OS cold start (after reboot, empty file cache) was not measured.

Not yet measured: active-session CPU over a long session, memory after hours of use, and
performance with thousands of sessions. These are listed under PR-04 in the readiness audit.
