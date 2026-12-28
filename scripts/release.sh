#!/bin/zsh
# scripts/release.sh <version> <previous version> <notes file> <commit message>
# Builds, checks the signature, tries the update on an emulator, looks for private words, commits, pushes and publishes.
# Set versionCode and versionName in app/build.gradle.kts first. Needs gh, JAVA_HOME, a running emulator (EMULATOR, emulator-5590
# by default), the signing key, and ~/.android/orbit-private-words: one regular expression with what must never be public.
set -e
V=$1; OLD=$2; NOTES=${3:A}; SAY=$4; APP=io.github.ducanhdz208.orbit; REPO=ducanhdz208/orbit
SDK=~/Library/Android/sdk; A=($SDK/platform-tools/adb -s ${EMULATOR:-emulator-5590}); WORDS=~/.android/orbit-private-words
CERT=6934ae875993cfa7fdab8ba637316ab4d7c6b41bc12f78671419f361b153dd81
cd ${0:A:h}/..
[ -s $WORDS ] || { echo "$WORDS is missing"; exit 1; }
grep -q "versionName = \"$V\"" app/build.gradle.kts
T=$(mktemp -d)
./gradlew -q :app:assembleRelease
cp ~/Library/Caches/orbit-build/app/outputs/apk/release/app-release.apk $T/Orbit-$V.apk
$SDK/build-tools/36.0.0/apksigner verify --print-certs $T/Orbit-$V.apk | grep -q $CERT
gh release download v$OLD --repo $REPO --pattern "Orbit-$OLD.apk" --dir $T
$A uninstall $APP >/dev/null 2>&1 || true
$A install $T/Orbit-$OLD.apk >/dev/null; $A shell am start -n $APP/$APP.MainActivity >/dev/null; sleep 2
$A install -r $T/Orbit-$V.apk >/dev/null; $A logcat -c; $A shell am start -n $APP/$APP.MainActivity >/dev/null; sleep 3
[ -n "$($A shell pidof $APP)" ]; [ "$($A logcat -d | grep -c 'FATAL EXC' || true)" = 0 ]; $A uninstall $APP >/dev/null
echo "update $OLD -> $V fine"
git add -A
if git grep --cached -nIiE "$(cat $WORDS)"; then echo "PRIVATE WORDS FOUND"; exit 1; fi
git commit -q -m "$SAY"; git push -q origin main
gh release create v$V $T/Orbit-$V.apk --repo $REPO --target main --title "Orbit $V" --notes-file $NOTES
