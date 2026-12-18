# Build

## Requirements

- JDK 21 or newer (21 LTS is the target; `maven.compiler.release=21`)
- Maven 3.9+
- Optional: Python 3.12+ (reports, Windows media sessions, Python tests)
- Installers on Windows: WiX Toolset 3.x on `PATH` (jpackage in JDK 21 uses WiX 3)

## Commands

```
mvn package                      # compile, test, build app/target/flowcue.jar + app/target/lib
java -jar app/target/flowcue.jar # run
mvn -DskipTests package          # faster build
```

Useful system properties for development:

| Property | Effect |
|---|---|
| `-Dflowcue.home=<dir>` | use another data folder (portable/testing) |
| `-Dflowcue.python=<dir>` | location of the `python/` tools folder |

## Windows distribution

```
$env:JAVA_HOME = "C:\Program Files\Java\jdk-21"
.\packaging\windows\package.ps1 -Type app-image   # dist\FlowCue\FlowCue.exe (portable, bundled runtime)
.\packaging\windows\package.ps1 -Type exe         # dist\FlowCue-0.1.0.exe installer (needs WiX 3)
.\packaging\windows\package.ps1 -Type msi         # dist\FlowCue-0.1.0.msi (needs WiX 3)
```

The installer is per-user (no admin rights), adds a Start menu entry, offers a desktop shortcut and
a folder choice, and uninstalls cleanly from Settings > Apps. User data in `%LOCALAPPDATA%\FlowCue`
is kept on uninstall.

## macOS / Linux

`packaging/macos/package.sh` and `packaging/linux/package.sh` are prepared but **not yet verified**
on those systems. macOS distribution also needs a Developer ID certificate and notarization.

## Icons

Icons are generated from code (`IconPainter`) so they stay consistent:

```
java -cp app/target/classes app.flowcue.app.desktop.IconPainter assets/icons
```
