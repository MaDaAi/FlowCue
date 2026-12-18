<p align="center"><img src="assets/icons/flowcue-128.png" width="96" alt="FlowCue icon"></p>

<h1 align="center">FlowCue</h1>
<p align="center"><b>Your music. Your focus. Your flow.</b></p>

FlowCue is a desktop focus app built around music. Press **Lock In** and FlowCue resumes your
music and starts tracking focus time. Take a break, and your music pauses (or keeps playing, as you
prefer) until you're back. No account, no cloud, no setup required before your first session.

## Features

- **One-button focus.** Lock In resumes what you were listening to: current playback, paused
  music, your last playlist, your most recent track, then a fallback playlist.
- **Breaks that respect your music.** Pause, keep playing, lower the volume or switch to a break
  playlist. Resume Focus puts your focus music back.
- **Timers that stay accurate.** Open-ended, countdown and Pomodoro sessions use a monotonic
  clock. Sleep time is excluded by default, clock changes don't corrupt totals, and a session
  interrupted by a crash can be resumed.
- **Music sources:** Spotify (official Web API, with your own Spotify developer Client ID), the
  Windows media session (works with the Spotify desktop app and most players, with no account),
  local audio files, or basic media keys.
- **Desktop integration:** system tray, an always-on-top mini player, configurable global
  shortcuts, launch at sign-in, remembered window positions.
- **Light planning:** tasks, projects, reusable focus profiles, recurring schedules and goals.
- **Insights from your own data:** daily, weekly and monthly charts, project and task
  breakdowns, a 12-month calendar heatmap, and CSV/JSON export.
- **Optional distraction management:** gentle reminders or strict mode (minimizes apps on your
  list during focus). Off by default, never closes apps, and stops immediately on breaks.
- **Private by design:** everything is stored locally in SQLite. Credentials are encrypted with
  Windows DPAPI. No telemetry.

## Download

Windows builds are published on [GitHub Releases](https://github.com/MaDaAi/FlowCue/releases).
They include their own Java runtime, so you don't need to install Java.

## Build from source

Requirements: JDK 21+, Maven 3.9+. Python 3.12+ is optional.

```
mvn package
java -jar app/target/flowcue.jar
```

See [docs/BUILD.md](docs/BUILD.md) for installers and [docs/TESTING.md](docs/TESTING.md) for tests.

## Connecting Spotify

FlowCue uses Spotify's official Web API with OAuth PKCE, so it never needs a client secret or your
password. Spotify requires each app to be registered, so you create a free Spotify developer app
once and paste its Client ID into FlowCue. Playback control requires Spotify Premium. Step-by-step
instructions are in [docs/MUSIC_INTEGRATION.md](docs/MUSIC_INTEGRATION.md).

If you'd rather not, choose **Windows media session**. It controls the Spotify desktop app (and
other players) without any account.

## Platform support

Windows 10/11 is the primary, tested platform. macOS and Linux builds compile and run the core
features, but OS integrations there are not finished. See [docs/PLATFORM_SUPPORT.md](docs/PLATFORM_SUPPORT.md).

## Documentation

[Architecture](docs/ARCHITECTURE.md) · [Security](SECURITY.md) · [Privacy](docs/PRIVACY.md) ·
[Threat model](docs/THREAT_MODEL.md) · [Known limitations](docs/KNOWN_LIMITATIONS.md) ·
[Readiness audit](docs/READINESS_AUDIT.md) · [Roadmap](docs/DEVELOPMENT_ROADMAP.md) ·
[Contributing](CONTRIBUTING.md)

## License

MIT. See [LICENSE](LICENSE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
Spotify is a trademark of Spotify AB. FlowCue is not affiliated with or endorsed by Spotify.
