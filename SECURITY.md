# Security

## Reporting a vulnerability

Please report security issues privately through GitHub's
[private vulnerability reporting](https://github.com/MaDaAi/FlowCue/security/advisories/new)
instead of opening a public issue. Include steps to reproduce and the FlowCue version.

## Design summary

| Area | Measure |
|---|---|
| Spotify sign-in | OAuth 2.0 Authorization Code + PKCE (S256); no client secret anywhere; `state` checked in constant time; one-shot listener bound to 127.0.0.1 only, closed after one valid callback or 5 minutes; least-privilege scopes |
| Tokens | access token in memory only; refresh token encrypted with Windows DPAPI (current user + app entropy), written atomically; tampered or foreign blobs are deleted and treated as signed-out |
| No secure store (macOS/Linux for now) | session-only memory store; nothing written in plaintext, and the UI says so |
| Logging | local rotating log; every line passes token redaction (`Bearer`, `access_token`, `refresh_token`, `code`, `code_verifier`); tokens never appear in exceptions shown to users |
| Network | HTTPS to `accounts.spotify.com` and `api.spotify.com` only; redirects not followed; timeouts on every request; `Retry-After` honoured |
| Untrusted metadata | track/artist/device text stripped of control and bidi characters and length-capped; Spotify URIs and device IDs validated with strict patterns; artwork accepted only over https |
| Database | parameterized SQL only; foreign keys; `secure_delete`; integrity check on open |
| Subprocesses | allowlisted commands; JSON on stdin; no shell; size caps; timeouts; `PYTHON*` env removed |
| CSV export | formula-injection neutralized (`= + - @` prefixes) |
| Report HTML | all values escaped; restrictive Content-Security-Policy |
| OS changes | none requiring admin; per-user Run key only when the user enables launch at startup |
| Inline styles | only validated `#RRGGBB` colours reach CSS |

See [docs/THREAT_MODEL.md](docs/THREAT_MODEL.md) for threats, mitigations and residual risks.

## Supported versions

Only the latest release receives security fixes.
