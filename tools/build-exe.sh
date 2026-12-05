#!/usr/bin/env bash
# Builds the Windows launchers from the fat jar:
#   dist/elitejar.exe      - console build: CLI works, no arguments opens the GUI
#   dist/elitejar-gui.exe  - GUI build: double-click, no console window
# Launch4j wraps the jar inside the exe, so one file is all a Windows user needs.
# Usage: bash tools/build-exe.sh [path/to/elitejar.jar] [outdir]
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JAR="${1:-$ROOT/cli/build/libs/elitejar.jar}"
OUT="${2:-$ROOT/dist}"
LAUNCH4J_VERSION="3.50"
L4J_HOME="${L4J_HOME:-/tmp/launch4j-$LAUNCH4J_VERSION}"
VERSION="${VERSION:-$(grep -oE 'version = "[^"]+"' "$ROOT/build.gradle.kts" | head -1 | cut -d'"' -f2)}"
WIN_VERSION="$VERSION.0"

if [ ! -f "$JAR" ]; then
  echo "missing jar: $JAR (run the gradle build first)" >&2
  exit 1
fi

if [ ! -f "$L4J_HOME/launch4j.jar" ]; then
  echo "downloading Launch4j $LAUNCH4J_VERSION"
  tmp="$(mktemp -d)"
  curl -fsSL -o "$tmp/launch4j.tgz" \
    "https://downloads.sourceforge.net/project/launch4j/launch4j-3/$LAUNCH4J_VERSION/launch4j-$LAUNCH4J_VERSION-linux-x64.tgz"
  tar -xzf "$tmp/launch4j.tgz" -C "$tmp"
  rm -rf "$L4J_HOME"
  mv "$tmp/launch4j" "$L4J_HOME"
  rm -rf "$tmp"
fi

JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
command -v "$JAVA" >/dev/null || { echo "java not found (set JAVA_HOME)" >&2; exit 1; }

ICON="$ROOT/tools/windows/elitejar.ico"
if [ ! -f "$ICON" ]; then
  echo "missing icon: $ICON" >&2
  exit 1
fi

mkdir -p "$OUT"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

write_config() { # $1 headerType, $2 outfile, $3 extra xml
  cat > "$WORK/$3.xml" <<EOF
<launch4jConfig>
  <headerType>$1</headerType>
  <jar>$(cd "$(dirname "$JAR")" && pwd)/$(basename "$JAR")</jar>
  <dontWrapJar>false</dontWrapJar>
  <outfile>$OUT/$2</outfile>
  <errTitle>elitejar</errTitle>
  <chdir>.</chdir>
  <icon>$ICON</icon>
  <stayAlive>false</stayAlive>
  <restartOnCrash>false</restartOnCrash>
  <jre>
    <path>%JAVA_HOME%;%PATH%</path>
    <minVersion>1.8.0</minVersion>
  </jre>
  <versionInfo>
    <fileVersion>$WIN_VERSION</fileVersion>
    <txtFileVersion>$VERSION</txtFileVersion>
    <fileDescription>elitejar jar obfuscator for Minecraft mods</fileDescription>
    <copyright>MIT License</copyright>
    <productVersion>$WIN_VERSION</productVersion>
    <txtProductVersion>$VERSION</txtProductVersion>
    <productName>elitejar</productName>
    <companyName>piolunson</companyName>
    <internalName>elitejar</internalName>
    <originalFilename>$2</originalFilename>
  </versionInfo>
</launch4jConfig>
EOF
}

write_config console elitejar.exe elitejar
write_config gui elitejar-gui.exe elitejar-gui

for cfg in elitejar elitejar-gui; do
  echo "building $cfg.exe"
  "$JAVA" -jar "$L4J_HOME/launch4j.jar" "$WORK/$cfg.xml"
done

ls -l "$OUT"/elitejar.exe "$OUT"/elitejar-gui.exe
