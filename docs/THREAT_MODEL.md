# Threat model

Scope: FlowCue 0.1.0 desktop app on a single-user machine. Assets: the Spotify refresh token, local
focus history (personal data), the user's control over their computer.

| # | Area | Threat | Mitigation | Residual risk |
|---|---|---|---|---|
| 1 | OAuth | Authorization code interception by another local app | PKCE S256 (code is useless without the verifier, held in memory) | Low |
| 2 | OAuth | CSRF / forged callback to the loopback listener | 256-bit random `state`, constant-time compare; mismatches are rejected without ending sign-in | Low |
| 3 | OAuth | Listener exposed on the network | Bound to 127.0.0.1 only, single context, GET only, closed after use or 5 min | Low |
| 4 | OAuth | Client secret extraction from binary | No client secret exists (public PKCE client); users bring their own Client ID | None |
| 5 | Credentials | Refresh token theft from disk | DPAPI current-user encryption + entropy; other users / other machines cannot decrypt | Malware running as the same user can call DPAPI too (inherent to DPAPI) |
| 6 | Credentials | Token leak via logs/errors | Redaction filter on every log line; error messages are reason codes, not response bodies | Low |
| 7 | Credentials | Plaintext fallback | No plaintext fallback; non-Windows uses memory-only storage | Users re-auth each launch on macOS/Linux |
| 8 | Provider comms | Malicious/garbled metadata (UI spoofing, injection) | Control/bidi stripping, length caps, URI/device-ID patterns, https-only images | Low |
| 9 | Provider comms | Request flooding / account lockout | Backoff, Retry-After, fatal-reason short-circuit, polling ≤ 1 request / 5 s while visible | Low |
| 10 | Database | SQL injection via task/project names | Parameterized statements only (tested) | None known |
| 11 | Database | Corruption / failed migration | Integrity check; corrupt file moved aside (kept); migrations transactional with prior backup | Data in a corrupt file needs manual recovery |
| 12 | OS permissions | Excessive privilege | Runs as the user; no services, drivers or admin rights; HKCU Run key only on opt-in | None |
| 13 | Distraction mgmt | Permanent lockout | Restrictions are in-process only, stop on break/end/quit/crash; protected processes list; never kills apps | None |
| 14 | Distraction mgmt | Privacy of window titles | Only the foreground title is compared in memory, opt-in, never stored or logged | Low |
| 15 | Python subprocess | Command injection | Allowlist, no shell, args via stdin JSON, fixed script path | Low |
| 16 | Python subprocess | Hijacked interpreter / modules | `-E` ignores PYTHON* vars; cwd is the app's tools folder; bundled runtime preferred | A compromised system Python install is out of scope |
| 17 | Python subprocess | Hang / resource abuse | Timeouts kill the process tree; 4 MiB output cap | Low |
| 18 | File handling | Malicious import file | Size cap, format marker, all-or-nothing validation | Low |
| 19 | Export | CSV formula injection | Prefixing neutralization (tested) | Low |
| 20 | Updates | Malicious update | FlowCue has no self-updater; users download signed releases from GitHub Releases | Release signing not yet configured (see RELEASE_CHECKLIST) |
| 21 | Browser extension | n/a | Not implemented | - |
| 22 | Cloud sync | n/a | Not implemented | - |
