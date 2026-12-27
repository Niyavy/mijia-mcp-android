#!/bin/sh
# Gradle wrapper entry point for the Android APK.
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
exec sh "$ROOT/gradlew" -p "$ROOT" --no-daemon :app:assembleRelease "$@"
