# Privacy policy (draft)

_Last updated: 2026-12-17. This is a draft and is not legal advice. Have it reviewed before public release._

FlowCue is a desktop app that runs on your computer. It has no accounts and no servers, and it
sends no telemetry.

## What FlowCue stores on your computer

In a local database (on Windows, `%LOCALAPPDATA%\FlowCue\flowcue.db`):
- focus sessions and breaks (start/end times, durations, the profile, task, project and the short intention you typed)
- tasks, projects, focus profiles, schedules, goals, distraction rules
- your settings
- the last playback context per music source (track/playlist identifiers and names, position, device name)
- the name of your connected Spotify account and the permissions granted

If you connect Spotify, a refresh token is encrypted with Windows DPAPI and stored in
`%LOCALAPPDATA%\FlowCue\secrets`. A rotating diagnostic log (`logs/`) records app events, with
tokens redacted.

## What FlowCue sends, and to whom

- **Spotify**, only if you connect it: FlowCue talks directly to Spotify's servers to sign you in,
  read what's playing, your devices, recently played tracks and playlists, and to control
  playback. Spotify's own privacy policy applies to that data.
- Nothing else. FlowCue does not contact FlowCue servers, analytics services or advertisers.

## What FlowCue never collects

Keystrokes, screen contents, microphone audio, passwords, private messages, browsing history or
unrelated window contents. If you enable website matching for distractions, FlowCue compares the
title of the browser window in front with your own list, in memory, and never stores or logs it.

## Music data and analytics

Music metadata is used only to show what's playing and to restore your music. FlowCue does not
combine your Spotify listening data with productivity analytics or build profiles from it.

## Your control

- Export everything: History > Export (CSV or JSON).
- Delete individual sessions, all history, preferences, or everything: Settings > Privacy & data.
- Disconnect Spotify: Music or Settings > Privacy & data. Also remove FlowCue under Apps in your
  Spotify account to revoke access on Spotify's side.
- Uninstalling the app leaves your data folder in place, so you can reinstall without losing it. Delete it by hand to remove everything.

## Children

FlowCue doesn't knowingly collect data from anyone, because it doesn't collect data at all.

## Contact

Open an issue at https://github.com/MaDaAi/FlowCue.
