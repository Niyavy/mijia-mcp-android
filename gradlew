#!/bin/sh
# Small portable launcher. CI installs Gradle via gradle/actions/setup-gradle;
# developers without a Gradle command can use the cached distro or download it.
set -eu
VERSION=9.4.1
if command -v gradle >/dev/null 2>&1; then
    exec gradle "$@"
fi
GHOME=${GRADLE_USER_HOME:-"$HOME/.gradle"}
for CANDIDATE in "$GHOME"/wrapper/dists/gradle-"$VERSION"-bin/*/gradle-"$VERSION"/bin/gradle "$GHOME"/eta-gradle/gradle-"$VERSION"/bin/gradle; do
    if [ -x "$CANDIDATE" ]; then exec "$CANDIDATE" "$@"; fi
done
DEST="$GHOME/eta-gradle/gradle-$VERSION"
ARCHIVE="$GHOME/eta-gradle/gradle-$VERSION-bin.zip"
mkdir -p "$(dirname "$DEST")"
if [ ! -x "$DEST/bin/gradle" ]; then
    command -v curl >/dev/null 2>&1 || { echo 'curl is required to download Gradle' >&2; exit 1; }
    command -v unzip >/dev/null 2>&1 || { echo 'unzip is required to extract Gradle' >&2; exit 1; }
    curl -fL --retry 3 -o "$ARCHIVE" "https://services.gradle.org/distributions/gradle-$VERSION-bin.zip"
    unzip -q -o "$ARCHIVE" -d "$(dirname "$DEST")"
    mv "$(dirname "$DEST")/gradle-$VERSION" "$DEST"
fi
exec "$DEST/bin/gradle" "$@"
