# Music integration

## Spotify (official Web API)

FlowCue uses the Authorization Code flow with PKCE, which is Spotify's recommended flow for apps
that can't keep a secret. No client secret is shipped or requested.

### One-time setup

1. Sign in at <https://developer.spotify.com/dashboard> and **Create app**.
2. Redirect URI: `http://127.0.0.1:8765/callback`. Spotify requires the loopback IP, not
   `localhost`. If you change the port in FlowCue, register the matching URI.
3. Choose **Web API**, accept the terms, save.
4. In **User Management**, add the Spotify accounts that will use this app. Development Mode apps
   only work for listed users.
5. Copy the **Client ID** into FlowCue > Music > Spotify and press **Connect Spotify**.

### Spotify rules that affect FlowCue (checked 2026-12-17)

- Playback control endpoints require **Spotify Premium**. Free accounts can connect and see
  what's playing; FlowCue explains why it can't start music.
- Since February 2026, Development Mode apps require the app owner to have Premium, and they
  limit the number of users. Extended quota is for established organisations, so a public FlowCue
  release cannot rely on one shared Client ID without Spotify approving it. That is why users
  bring their own.
- Since July 2026, Development Mode quota is pooled per developer account. Over-quota responses are
  `429` with `reason: QUOTA_EXCEEDED`, which FlowCue reports separately and backs off from.
- Recently-played history has **no playback position**, so restoring from history starts the
  track from the beginning. Positions are restored only from FlowCue's own saved context.

Always re-check <https://developer.spotify.com/documentation/web-api> before release; policies change.

### Scopes

`user-read-playback-state`, `user-modify-playback-state`, `user-read-currently-playing`,
`user-read-recently-played`, `playlist-read-private`. Nothing else.

### Lock In behaviour (Smart resume)

1. Already playing: leave it.
2. Paused with a track loaded: resume, on the active device.
3. Nothing loaded: replay FlowCue's last saved context (playlist + track + position).
4. Otherwise: play the most recent track from Spotify's history (from the start).
5. Otherwise: the profile's focus playlist, or the fallback playlist.
6. Otherwise: explain why (no device, Premium, ...) and offer to open Spotify.

When no device is active, FlowCue picks your preferred device, or the first unrestricted one.
Focus starts in every case.

## Windows media session

This uses Windows' Global System Media Transport Controls, the same source as the volume overlay
and the lock screen. It works with the Spotify desktop app and most players, and needs no
account. FlowCue reaches it through the optional Python bridge (WinRT has no supported pure-Java
API, and JNA can't call WinRT directly):

```
py -m pip install winrt-Windows.Media.Control winrt-Windows.Foundation
```

It has explicit play and pause (not a toggle), next and previous, and title/artist/album. It has
no history, playlists or devices. Browser sessions are skipped unless you choose them, so a video
tab isn't resumed by mistake. This is **not** the official Spotify integration.

## Local audio

JavaFX Media plays MP3, AAC/M4A, WAV and AIFF without extra codecs. FlowCue scans the chosen folder
up to 3 levels deep, with optional shuffle, and remembers the last track and position.

## Media keys

Sends the keyboard Play/Pause, Next and Previous keys. Because a toggle can't know whether music is
playing, FlowCue never sends it automatically on Lock In or breaks. It only drives the player buttons.

## Planned (not available)

Apple Music, YouTube Music, SoundCloud, Linux MPRIS and macOS media controls. They are listed here
as plans only and don't appear in the app.
