#!/bin/sh
# Downloads the official Gradle distribution, verifies its SHA-256 and runs it.
set -eu
VERSION=8.13
DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
CACHE="${GRADLE_USER_HOME:-$HOME/.gradle}/bootstrap"
BIN="$CACHE/gradle-$VERSION/bin/gradle"
if [ ! -x "$BIN" ]; then
  URL="https://services.gradle.org/distributions/gradle-$VERSION-bin.zip"
  mkdir -p "$CACHE"
  curl -fsSL --retry 3 "$URL" -o "$CACHE/gradle.zip"
  SUM=$(curl -fsSL --retry 3 "$URL.sha256")
  echo "$SUM  $CACHE/gradle.zip" | sha256sum -c -
  unzip -q -o "$CACHE/gradle.zip" -d "$CACHE"
fi
exec "$BIN" -p "$DIR" --stacktrace "$@"
