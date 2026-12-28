# Orbit

A native Android app for your Facebook Messenger chats. Your people float around you, and whoever wrote last comes closest.
Android 13 or newer, 64-bit ARM.

Orbit is not made by Meta, and Meta does not support apps like it: an account may be locked until its owner passes a check.

## How it works

- `engine/` (Go) talks to Messenger with [mautrix-meta](https://github.com/mautrix/meta) and
  [whatsmeow](https://github.com/tulir/whatsmeow), and keeps chats, messages and keys in a database on the phone.
- `app/` (Kotlin, Compose) shows what the engine has stored. The glass is
  [Backdrop](https://github.com/Kyant0/AndroidLiquidGlass) by Kyant.
- You log in on Facebook's own page, once. Orbit keeps the session, encrypted with a key of the phone, and never sees the password.
- There is no server of Orbit's own.

It can read, send and receive text in normal and encrypted chats and shows photos of normal chats. Other kinds of messages
appear by name. Calls open the official Messenger app.

## Build

    engine/build.sh                      # Go, gomobile and the NDK, see the script
    ./gradlew :app:assembleRelease       # JDK 21
    ./gradlew :app:assembleDemo          # the same app with invented chats
    (cd engine && go test ./...) && ./gradlew :app:testDebugUnitTest

## Release

Installed apps look at the latest GitHub release and install its APK by themselves, if it carries the same signature.

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Build. The key is read from `~/.android/orbit-release.properties`, which is not part of this repository. If it is lost, no
   installed app can be updated any more.
3. Make a release with the tag `v<version>` and the APK.

## License

GNU AGPL, version 3 or later, as mautrix-meta requires. Inter is under the SIL Open Font License, Backdrop under Apache 2.0.
