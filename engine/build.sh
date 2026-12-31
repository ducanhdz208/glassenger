#!/bin/sh
# Turns the Go engine into app/libs/engine.aar. Needs Go, and this gomobile in ~/go/bin:
MOBILE=v0.0.0-20261210021432-8278c22f72ca
#   go install golang.org/x/mobile/cmd/gomobile@$MOBILE golang.org/x/mobile/cmd/gobind@$MOBILE
set -eu
cd "$(dirname "$0")"
export PATH="/opt/homebrew/bin:$HOME/go/bin:$PATH"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/27.2.12479018}"
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home}"
for tool in gomobile gobind; do
  go version -m "$(command -v $tool)" | grep -q "golang.org/x/mobile[[:space:]]$MOBILE" || { echo "$tool is not $MOBILE, see the top of this script"; exit 1; }
done
LIBS="$(cd .. && pwd)/app/libs"
mkdir -p "$LIBS"
# Go writes the folder it builds in into the library, also with -trimpath. So it builds in one that says nothing about the computer.
AWAY="$(mktemp -d /tmp/glassenger-engine.XXXXXX)"
trap 'rm -rf "$AWAY"' EXIT
cp ./*.go go.mod go.sum "$AWAY"
cd "$AWAY"
gomobile bind -target=android/arm64 -androidapi 33 -javapkg io.github.ducanhdz208.glassenger -trimpath \
  -ldflags="-s -w -extldflags=-Wl,-z,max-page-size=16384" -o "$LIBS/engine.aar" .
