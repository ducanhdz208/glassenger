# Glassenger

A native Android app for your Facebook Messenger chats. The chat list is laid out as you know it, and everything
is made of liquid glass.
Android 13 or newer, 64-bit ARM.

<p align="center">
  <img src="docs/preview/chats-light.webp" width="19%" alt="Chats">
  <img src="docs/preview/chat.webp" width="19%" alt="An encrypted chat with a theme">
  <img src="docs/preview/group.webp" width="19%" alt="A group with photos, a poll and a pinned message">
  <img src="docs/preview/info.webp" width="19%" alt="The page about a chat">
  <img src="docs/preview/chats-dark.webp" width="19%" alt="Chats in the dark look">
</p>
<p align="center">
  <img src="docs/preview/landscape.webp" width="48%" alt="Chats in landscape">
  <img src="docs/preview/landscape-chat.webp" width="48%" alt="A chat in landscape">
</p>

The people and messages in these pictures are invented.

Glassenger is not made by Meta, and Meta does not support apps like it: an account may be locked until its owner passes a check.

## How it works

- `engine/` (Go) talks to Messenger with [mautrix-meta](https://github.com/mautrix/meta) and
  [whatsmeow](https://github.com/tulir/whatsmeow), and keeps chats, messages and keys in a database on the phone.
- `app/` (Kotlin, Compose) shows what the engine has stored. The glass is
  [Backdrop](https://github.com/Kyant0/AndroidLiquidGlass) by Kyant.
- You log in on Facebook's own page, once. Glassenger keeps the session, encrypted with a key of the phone, and never sees the password.
- There is no server of Glassenger's own.

It reads, sends and receives text and photos in normal and encrypted chats, with replies, mentions, reactions, editing,
unsending and forwarding. It plays voice messages, wears the themes of Messenger, and shows who is active and who is typing, and the notes of friends and your own. Stickers, GIFs, polls and pinned messages are there too, photos can be edited before they are sent, and an app lock keeps others out. Groups can be made and managed, and a search finds messages as well. Other kinds of messages appear by name. Calls to one person in an
encrypted chat run on Facebook's own call page, below a screen of Glassenger's, and video calls go on in a small window above other apps; others open the official Messenger app. Muting and the emoji of a chat are shared with Messenger, and its color is taken from there; themes, backgrounds
and pins are kept on the phone.

Notifications are off until you switch them on. There is no server that could wake the phone, so Glassenger then stays connected in
the background, without showing you as active.

Old encrypted messages come from Messenger's own backup. It is locked with the PIN of six digits that you chose in Messenger;
Glassenger uses the PIN once and does not store it. Several accounts can be used side by side, each with its own chats, keys and login.

## Build

    engine/build.sh                      # Go, gomobile and the NDK, see the script
    ./gradlew :app:assembleRelease       # JDK 21
    ./gradlew :app:assembleDemo          # the same app with invented chats
    (cd engine && go test ./...) && ./gradlew :app:testDebugUnitTest

## Release

Installed apps look at the latest GitHub release and install its APK by themselves, if it carries the same signature.

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Build. The key is read from `~/.android/glassenger-release.properties`, which is not part of this repository. If it is lost, no
   installed app can be updated any more.
3. Make a release with the tag `v<version>` and the APK.

## License

How notes are asked for and how calls run on Facebook's page was learned from [Pigeon](https://github.com/DavidScann/pigeon) (AGPL).

GNU AGPL, version 3 or later, as mautrix-meta requires. Inter is under the SIL Open Font License, Backdrop under Apache 2.0.
