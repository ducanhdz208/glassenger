# Orbit: state of the work, for whoever goes on with it

As of 1.2.0 (29 December 2026). Read this first, then `README.md`. The code is the truth where the two differ.

## What it is

A native Android client for Facebook Messenger with a UI of its own. No web wrapper: Kotlin and Compose on a Go engine. It updates
itself from the GitHub releases of this repository. Licence AGPL-3.0, because of mautrix-meta and Pigeon.

## Map

| Where | What |
|---|---|
| `engine/` | Go, on mautrix-meta (normal chats) and whatsmeow (encrypted chats), stores everything in SQLite |
| `engine/build.sh` | builds `app/libs/engine.aar` with gomobile; run it after every change in `engine/` |
| `app/src/main/…/core` | plain Kotlin without Android, tested: models, lines of a chat, places on the Orbit page |
| `app/src/main/…/data` | `EngineMessenger` is the bridge to Go, `Accounts` for several logins, `Secret` for encrypted cookies |
| `app/src/main/…/ui` | pages (`Root` navigates, `Home` holds the tabs), `ui/parts` pieces and motion, `ui/theme` themes, `ui/glass` Liquid Glass |
| `app/src/main/…/call` | calls, in a process of their own |
| `app/src/main/…/notify` | foreground service and notifications |
| `app/src/main/…/update` | looks for, checks and installs new versions |
| `app/src/debug` | made-up people for the `demo` build; `app/src/release` has the real counterparts |

Files in the engine: `store.go` tables, chat list, one-time repairs (`askAgain`) · `apply.go` news from Facebook · `kinds.go`, `shares.go`
what a message is · `send.go`, `pictures.go` sending · `media.go`, `detour.go` fetching pictures · `history.go` encrypted backup with
PIN · `groups.go`, `communities.go` · `here.go` who is active · `notes.go`, `answer.go` · `readers.go`, `react.go` · `calls.go` ringing ·
`native_login.go` native Messenger Bloks sign-in · `close.go` who one talks to most · `census.go` counts for the technical log.

## Build and test

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
(cd engine && go vet . && go test -race . && ./build.sh)
./gradlew :app:testDebugUnitTest :app:assembleDemo
```

The demo APK lands in `~/Library/Caches/orbit-build/app/outputs/apk/demo/`. It needs no login. Empty files in
`Android/data/io.github.ducanhdz208.orbit.demo/files` switch things on, after the app has run once: `real` the real engine, `ring`
somebody calls after six seconds, `realcall` Facebook's real call page.

## Release

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`.
2. `scripts/release.sh 1.1.0 1.0.1 notes.md "Orbit 1.1.0: …"`

The key and its properties lie in `~/.android/` (`orbit-release.jks`, `orbit-release.properties`) and must never get into the
repository. Without this key no installed Orbit can be updated, so keep a backup. The script also needs
`~/.android/orbit-private-words`.

## What works

"Real" means seen on a real account. "Demo" means only tests and made-up data so far.

| Feature | State |
|---|---|
| Login, two accounts, chat list, sending and receiving text | real |
| Encrypted chats, old messages with the PIN | real |
| Pictures of people and in chats | real |
| Active status, reading notes | real |
| Self-update | real |
| Community chats: shown and loaded | real; name of the community, new messages on opening, sending: demo |
| Notifications with a foreground service | connection stays up on the real phone |
| Reactions, nicknames, read receipts, cards for links, posting and answering notes | demo |
| Calls, voice and video, both ways, one person in an encrypted chat (0.11.0) | demo; Facebook's page opens, no real call was made yet |
| Sending pictures, up to ten (0.12.0), from a photo panel in the place of the keyboard that pulls up to the whole screen (`PhotoPanel.kt`, 1.0.0) | demo; no upload to Facebook was tried yet |
| Replies, mentions, editing, unsending, forwarding, themes, swiping through photos (1.2.0) | tests and demo |
| Doubled pictures dropped, Orbit page by closeness, step back, avatar while pulling (0.12.0) | tests and demo |

## New in 1.2.0

Tested with Go and Kotlin tests and by hand in the demo. Not confirmed on a real account yet.

- **Staying logged in** (`redirect.go`): Go drops the cookies when Facebook leads from `www.` to `web.facebook.com`, as it does on
  Vietnamese mobile networks. That looked like a logout. They are kept now, after mautrix-meta's own checks for login and checkpoint.
- **Sending** (`send.go`): waits up to 12 seconds for a connection that is just waking up. Community chats use sync group 104.
- **Replies, mentions, editing, unsending, deleting for oneself, forwarding, who is typing** (`actions.go`, `MessageMenu.kt`,
  `Mentions.kt`): double tap for a heart, long press for the menu, swipe inwards to reply, `@` for people.
  - Editing is for 15 minutes, as in Messenger. In an encrypted chat no server refuses a later edit, so Orbit has to (`editWindow`).
  - The words of an edit have a field of their own (`rewriting` in `Conversation.kt`), apart from the draft.
  - An edit that comes in for an encrypted message only counts if it is from the one who wrote it (`takeSecret`).
  - With several pictures, the first one carries the reply.
- **Notifications** (`Stay.kt`, `Bell.kt`, `Steady.kt`): the connection is watched all the time and begun anew after Doze or another
  network, less and less often, and never after Facebook refused.
- **Calls** (`CallPage.kt`, `CallBrowser.kt`): Vietnamese labels, cookies for `www.` and `web.facebook.com`.
- **Photos** (`Viewer.kt`): swipe between all photos of a chat, from the chat and from its info page.
- **Looks** (`Tint.kt`, `ChatLook.kt`, `InfoPage.kt`): the colour that a chat has in Messenger comes first, and eight themes of
  colour and background. Light skin tone by default, which can be changed below the emoji.

## Not there yet

- Sending videos, files, voice messages and GIFs (a GIF goes out as a still picture); playing videos and voice messages in the app.
- An encrypted message can be unsent here by anybody in the chat, since `takeSecret` does not look at who asks. Edits are checked.
- Trying again loses the mentions of a message that failed: they are not stored.
- Group calls and calls in chats that are not encrypted: they open Messenger.
- Music in notes, stories, message requests, making groups.
- A bar in the app that leads back to a running call. Now only its notification, or the call button of a chat, does.

First thing to do: ask the user how calls, sending pictures, and editing and unsending went on the real account, and read the technical log (You →
Copy technical log; lines with "Call:" are about calls).

## Things that cost time once

- `go.mod` needs the same `replace` for `imroc/req/v3` as mautrix-meta has.
- Native sign-in (`native_login.go`, `NativeLoginView.kt`, 1.1.0) uses `mautrix-meta`'s `MessengerLiteAndroid` Bloks flow directly (including automatic passkey "Try another way", 2FA method picker, codes, approval polling, and image CAPTCHA), keeping Browser + Cookies as fallbacks. Credentials are never logged or stored.
- Browser login page and engine must use the same user agent (`Engine.browser()`). Because Facebook serves desktop CSS while its modern Meta auth/2FA pages send `width=device-width`, `LoginActivity` rewrites `<meta name="viewport">` to a fit-to-width 1024px desktop viewport (`fitDesktop`). `m.facebook.com/login/` crashes inside Android WebView (`getElementsByTagName` TypeError).
- Facebook often gives pictures as a relative path `/messaging/lightspeed/media_fallback/…`, which needs the cookies: `detour.go`.
- The picture address of a chat between two people is often dead; the person's own comes first.
- A chat that was moved to encryption keeps its number. The old one must not overwrite the new one (`apply.go`, `moved`).
- Encrypted messages are delivered once. They must be stored before they are confirmed (`SynchronousAck`).
- Facebook can name one attachment twice in a message: `once` in `apply.go`.
- Facebook does not push community messages. They are asked for (`communities.go`).
- GraphQL document IDs in `notes.go` change from time to time. Pigeon (DavidScann/pigeon) usually has working ones.
- WebView allows one data directory per process, so a call has its own process, which ends with the call. `OrbitApp.onCreate` returns
  early there: the engine and its database must never be opened twice.
- `BackHandler`s of a page that is leaving, or lies below another, must be off.
- `flying` in `Root.kt` must be null once the orb has landed, or it flies between the tabs.
- Pages above a chat lie outside `SharedTransitionLayout`, or the flying orb is drawn over them.
- `combinedClickable` already vibrates on a long press.
- What opens at the bottom of a chat needs `imePadding`: the keyboard is usually up, and the menu of a message once opened behind it.
- The photo panel needs READ_MEDIA_IMAGES. Without it, or with only some photos allowed, the phone's own picker is there as well.

## Rules

- When Facebook refuses or wants a check, stop and tell the person. Never retry in a loop: accounts get locked.
- The PIN is used once, never stored, logged or retried. Cookies only go to facebook.com hosts.
- The technical log holds no names, messages, numbers of people or whole addresses.
- This repository is public: no names or screenshots of real people, no keys, no private paths.
- No accessibility service.
- Commits carry no co-author line of an AI.

## How the user wants it

- Beautiful, and still fast and functional. Laid out as cleverly as Messenger, but not a copy.
- Nothing appears suddenly: everything is animated, with springs, following the apple-design-skill (github.com/dickwu/apple-design-skill).
- What takes time closes at once and reports later.
- In the Mono theme, blue marks what can be tapped, is on or is new.
- Fixes that are done and tested are committed, pushed and released without asking.
- The user writes Vietnamese or English; answer briefly in the same language.
