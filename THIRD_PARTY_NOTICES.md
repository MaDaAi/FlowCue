# Third-party notices

FlowCue bundles the following components. Versions are pinned in `pom.xml`.

| Component | Version | License | Use |
|---|---|---|---|
| OpenJFX (javafx-base, -graphics, -controls, -media) | 21.0.13 | GPL v2 with Classpath Exception | User interface, local audio playback |
| Jackson (jackson-core, -databind, -annotations) | 2.23.0 | Apache License 2.0 | JSON processing |
| SQLite JDBC (xerial) | 3.54.1.0 | Apache License 2.0 | Local database driver |
| SQLite | bundled with SQLite JDBC | Public domain | Local database |
| JNA and JNA Platform | 5.19.1 | Apache License 2.0 or LGPL 2.1 (dual) | Windows API access |
| OpenJDK runtime (bundled by jlink in installers) | 21 | GPL v2 with Classpath Exception | Java runtime |

Test-only (not distributed): JUnit 5 (EPL 2.0), Mockito (MIT), pytest (MIT).

Optional, installed by the user, not bundled: Python 3.12+ (PSF License),
PyWinRT `winrt-Windows.Media.Control` / `winrt-Windows.Foundation` (MIT).

The full license texts are available from each project:
- OpenJFX: https://openjdk.org/legal/gplv2+ce.html
- Apache License 2.0: https://www.apache.org/licenses/LICENSE-2.0
- LGPL 2.1: https://www.gnu.org/licenses/old-licenses/lgpl-2.1.html

"Spotify" is a trademark of Spotify AB. FlowCue is not affiliated with, endorsed by, or sponsored by Spotify.
FlowCue uses the Spotify Web API under the Spotify Developer Terms. Windows is a trademark of Microsoft Corporation.
