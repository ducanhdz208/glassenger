#!/bin/zsh
# scripts/release.sh <version> <previous version|none> <notes file> <commit message>
# Tests and builds everything anew, checks signatures, tries the update (or fresh install if 'none') on an emulator, looks for what must not be public,
# commits, pushes and publishes. DRY=1 stops before the commit.
# Set versionCode and versionName in app/build.gradle.kts first. Needs gh, JAVA_HOME, a running emulator (EMULATOR, emulator-5590
# by default), the signing key, and ~/.android/glassenger-private-words: one regular expression with what must never be public.
set -euo pipefail
V=$1; OLD=$2; NOTES=${3:A}; SAY=$4; APP=io.github.ducanhdz208.glassenger; REPO=ducanhdz208/glassenger
SDK=~/Library/Android/sdk; A=($SDK/platform-tools/adb -s ${EMULATOR:-emulator-5590})
WORDS=${WORDS:-~/.android/glassenger-private-words}
RELEASE_PROPS=${RELEASE_PROPS:-~/.android/glassenger-release.properties}
CERT=6934ae875993cfa7fdab8ba637316ab4d7c6b41bc12f78671419f361b153dd81
stop() { echo "$1"; exit 1 }
cd ${0:A:h}/..
[ -s $WORDS ] || stop "$WORDS is missing"
[ -s $NOTES ] || stop "$NOTES is missing"
grep -q "versionName = \"$V\"" app/build.gradle.kts || stop "app/build.gradle.kts does not say $V"
[ "$(git branch --show-current)" = main ] || stop "This is not main"
T=$(mktemp -d); trap 'rm -rf $T' EXIT

# Only text goes into the repository, apart from these. A key, a database or an app that lies around by mistake stops here.
git add -A
ODD=$(git diff --cached --numstat --diff-filter=AM | awk -F'\t' '$1 == "-" { print $3 }' | grep -vE '^(app/src/main/res/|docs/preview/[a-z-]+\.webp$|gradle/wrapper/gradle-wrapper\.jar$)' || true)
[ -z "$ODD" ] || stop "Not text: $ODD"
# git grep answers 1 when it finds nothing. Everything else is a find, or a mistake in the words. What scripts/licenses.sh collects is left
# out: there stand the names and addresses of those who made the modules, which have to stay.
FOUND=0; git grep --cached -naiE "$(cat $WORDS)" -- . ':!app/src/main/assets/licenses/Go-modules.txt' || FOUND=$?
[ $FOUND = 1 ] || stop "PRIVATE WORDS FOUND, or they could not be looked for ($FOUND)"

(cd engine && go vet . && go test -race . && ./build.sh)
GRADLE_ARGS=()
[ -s $RELEASE_PROPS ] && GRADLE_ARGS+=(-PreleaseProps=$RELEASE_PROPS)
./gradlew -q :app:testDebugUnitTest :app:assembleRelease "${GRADLE_ARGS[@]}"
cp ~/Library/Caches/glassenger-build/app/outputs/apk/release/app-release.apk $T/Glassenger-$V.apk

check_cert() {
  $SDK/build-tools/36.0.0/apksigner verify --print-certs $1 > $T/certs
  grep -q "SHA-256 digest: $CERT" $T/certs || stop "$1 is not signed with the right key"
}
check_cert $T/Glassenger-$V.apk
mkdir $T/open; unzip -q $T/Glassenger-$V.apk -d $T/open
if grep -raqF "$HOME" $T/open; then stop "The app says where it was built"; fi

$A uninstall $APP >/dev/null 2>&1 || true
if [ "$OLD" != "none" ]; then
  gh release download v$OLD --repo $REPO --pattern "*-$OLD.apk" --output $T/Glassenger-$OLD.apk
  check_cert $T/Glassenger-$OLD.apk
  $A install $T/Glassenger-$OLD.apk >/dev/null; $A shell am start -n $APP/$APP.MainActivity >/dev/null; sleep 2
  $A install -r $T/Glassenger-$V.apk >/dev/null
else
  $A install $T/Glassenger-$V.apk >/dev/null
fi
$A logcat -c; $A shell am start -n $APP/$APP.MainActivity >/dev/null; sleep 3
[ -n "$($A shell pidof $APP || true)" ] || stop "$V does not stay open"
$A logcat -d > $T/log
if grep -q 'FATAL EXC' $T/log; then stop "$V crashes"; fi
$A uninstall $APP >/dev/null
echo "verify $OLD -> $V fine"
[ -z "${DRY:-}" ] || stop "Stopped before the commit, as asked"
git commit -q -m "$SAY"; git push -q origin main
gh release create v$V $T/Glassenger-$V.apk --repo $REPO --target main --title "Glassenger $V" --notes-file $NOTES
