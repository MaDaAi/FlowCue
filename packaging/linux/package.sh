#!/usr/bin/env bash
# Builds a Linux app image or .deb with a bundled runtime. Usage: packaging/linux/package.sh [app-image|deb|rpm]
# NOTE: Linux packaging is prepared but not yet verified on a Linux machine (see docs/PLATFORM_SUPPORT.md).
set -euo pipefail
TYPE="${1:-app-image}"
VERSION="0.1.0"
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$ROOT"
: "${JAVA_HOME:?Set JAVA_HOME to a JDK 21+}"
mvn -B -q -DskipTests package
rm -rf dist/staging dist/runtime && mkdir -p dist/staging/python
cp app/target/flowcue.jar dist/staging/ && cp -r app/target/lib dist/staging/lib
cp python/run_flowcue_tools.py dist/staging/python/ && cp -r python/flowcue_tools dist/staging/python/
find dist/staging/python -name __pycache__ -prune -exec rm -rf {} +
cp LICENSE THIRD_PARTY_NOTICES.md dist/staging/
"$JAVA_HOME/bin/jlink" --add-modules java.base,java.desktop,java.logging,java.sql,java.net.http,jdk.httpserver,jdk.unsupported,java.xml,java.management,java.naming,java.prefs,java.scripting,jdk.crypto.ec,jdk.localedata,jdk.zipfs \
  --strip-debug --no-header-files --no-man-pages --compress zip-6 --output dist/runtime
EXTRA=()
if [ "$TYPE" != "app-image" ]; then EXTRA=(--linux-shortcut --linux-menu-group Office --linux-app-category productivity); fi
"$JAVA_HOME/bin/jpackage" --type "$TYPE" --name flowcue --app-version "$VERSION" --vendor FlowCue \
  --description "Your music. Your focus. Your flow." --input dist/staging --main-jar flowcue.jar \
  --main-class app.flowcue.app.Launcher --runtime-image dist/runtime --icon assets/icons/flowcue-256.png \
  --java-options "-Dfile.encoding=UTF-8" --java-options "--enable-native-access=ALL-UNNAMED" --dest dist "${EXTRA[@]}"
