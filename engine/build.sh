#!/bin/sh
# Turns the Go engine into app/libs/engine.aar. Needs Go, and gomobile in ~/go/bin:
#   go install golang.org/x/mobile/cmd/gomobile@v0.0.0-20261210021432-8278c22f72ca
set -e
cd "$(dirname "$0")"
export PATH="/opt/homebrew/bin:$HOME/go/bin:$PATH"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/27.2.12479018}"
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home}"
mkdir -p ../app/libs
gomobile bind -target=android/arm64 -androidapi 33 -javapkg io.github.ducanhdz208.orbit -trimpath \
  -ldflags="-s -w -extldflags=-Wl,-z,max-page-size=16384" -o ../app/libs/engine.aar .
