#!/usr/bin/env bash
# Instaluje JDK 21 (Temurin) i Gradle 8.10.2 do ~/.toolchain — bez roota.
# Użycie: bash tools/setup-toolchain.sh, potem:
#   JAVA_HOME=~/.toolchain/jdk-21* ~/.toolchain/gradle-8.10.2/bin/gradle build
set -euo pipefail

TC="${HOME}/.toolchain"
GRADLE_VERSION="8.10.2"
mkdir -p "$TC"

if ! ls "$TC"/jdk-21* >/dev/null 2>&1; then
    echo "Pobieram JDK 21..."
    if [ "$(uname -m)" = "aarch64" ]; then ARCH="aarch64"; else ARCH="x64"; fi
    curl -fsSL -o "$TC/jdk.tar.gz" \
        "https://api.adoptium.net/v3/binary/latest/21/ga/linux/${ARCH}/jdk/hotspot/normal/eclipse"
    tar xzf "$TC/jdk.tar.gz" -C "$TC"
    rm -f "$TC/jdk.tar.gz"
fi

if [ ! -d "$TC/gradle-${GRADLE_VERSION}" ]; then
    echo "Pobieram Gradle ${GRADLE_VERSION}..."
    curl -fsSL -o "$TC/gradle.zip" \
        "https://services.gradle.org/distributions/gradle-${GRADLE_VERSION}-bin.zip"
    if command -v unzip >/dev/null; then
        unzip -q -o "$TC/gradle.zip" -d "$TC"
    else
        python3 -m zipfile -e "$TC/gradle.zip" "$TC"
    fi
    rm -f "$TC/gradle.zip"
fi

JDK="$(ls -d "$TC"/jdk-21* | head -1)"
echo "JDK=$JDK"
echo "GRADLE=$TC/gradle-${GRADLE_VERSION}/bin/gradle"
