#!/usr/bin/env bash
# Builds a macOS .app / .dmg. Usage: packaging/macos/package.sh [app-image|dmg|pkg]
# NOTE: prepared but not verified on macOS. Signing/notarization need an Apple Developer ID (not configured).
set -euo pipefail
TYPE="${1:-app-image}"
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$ROOT"
: "${JAVA_HOME:?Set JAVA_HOME to a JDK 21+}"
mvn -B -q -DskipTests package
rm -rf dist/staging dist/runtime dist/FlowCue.iconset && mkdir -p dist/staging/python dist/FlowCue.iconset
cp app/target/flowcue.jar dist/staging/ && cp -r app/target/lib dist/staging/lib
cp python/run_flowcue_tools.py dist/staging/python/ && cp -r python/flowcue_tools dist/staging/python/
for s in 16 32 128 256 512; do cp "assets/icons/flowcue-$s.png" "dist/FlowCue.iconset/icon_${s}x${s}.png"; done
iconutil -c icns dist/FlowCue.iconset -o dist/FlowCue.icns
"$JAVA_HOME/bin/jlink" --add-modules java.base,java.desktop,java.logging,java.sql,java.net.http,jdk.httpserver,jdk.unsupported,java.xml,java.management,java.naming,java.prefs,java.scripting,jdk.crypto.ec,jdk.localedata,jdk.zipfs \
  --strip-debug --no-header-files --no-man-pages --compress zip-6 --output dist/runtime
"$JAVA_HOME/bin/jpackage" --type "$TYPE" --name FlowCue --app-version 0.1.0 --vendor FlowCue \
  --input dist/staging --main-jar flowcue.jar --main-class app.flowcue.app.Launcher --runtime-image dist/runtime \
  --icon dist/FlowCue.icns --mac-package-identifier app.flowcue.desktop --java-options "-Dfile.encoding=UTF-8" --dest dist
