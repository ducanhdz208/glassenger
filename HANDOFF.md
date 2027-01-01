# Glassenger: state of the work, for whoever goes on with it

As of 2.4.1 (2 January 2027). Read this first, then `README.md`. The code is the truth where the two differ. Why something is as it is, version by
version, stands in `docs/HISTORY.md`: search there for the file or function, don't read all of it.

## What it is

A native Android client for Facebook Messenger with a UI of its own. No web wrapper: Kotlin and Compose on a Go engine. It updates
itself from the GitHub releases of this repository. Licence AGPL-3.0, because of mautrix-meta and Pigeon.

## Map

| Where | What |
|---|---|
| `engine/` | Go, on mautrix-meta (normal chats) and whatsmeow (encrypted chats), stores everything in SQLite |
| `engine/build.sh` | builds `app/libs/engine.aar` with gomobile; run it after every change in `engine/` |
| `app/src/main/…/core` | plain Kotlin without Android, tested: models, lines of a chat |
| `app/src/main/…/data` | `EngineMessenger` is the bridge to Go, `Accounts` for several logins, `Secret` for encrypted cookies |
| `app/src/main/…/ui` | pages (`Root` navigates, `Home` holds the tabs), `ui/parts` pieces and motion, `ui/theme` themes, `ui/glass` Liquid Glass |
| `app/src/main/…/call` | calls, in a process of their own |
| `app/src/main/…/notify` | foreground service and notifications |
| `app/src/main/…/update` | looks for, checks and installs new versions |
| `app/src/debug` | made-up people for the `demo` build; `app/src/release` has the real counterparts |

Files in the engine: `store.go` tables, one-time repairs (`askAgain`) · `apply.go` news from Facebook · `secret.go` the encrypted connection ·
`kinds.go`, `shares.go`, `details.go`, `marks.go`, `incoming.go` what a message is · `send.go`, `outgoing.go`, `pictures.go` sending · `ahead.go` uploads
beside each other, pictures fetched ahead · `media.go`, `detour.go`, `files.go`, `redirect.go` fetching media, and where the login may go · `viewonce.go` ·
`mentions.go` · `history.go` encrypted backup with PIN · `lines.go` keeping both connections alive, catching up · `unread.go` · `pace.go` times for the log ·
`themes.go`, `rethemed.go` themes and who changed them · `groups.go`, `invite.go`, `communities.go`, `people.go` · `manage.go`, `requests.go`, `search.go`, `typing.go` · `polls.go`, `pins.go`, `stickers.go`,
`more.go` · `here.go` who is active · `notes.go`, `answer.go` · `readers.go`, `react.go` · `calls.go` ringing · `room.go` the room of a call ·
`native_login.go` Messenger's own sign-in · `close.go` who one talks to most · `space.go` · `census.go` counts for the log.

Between engine and pages: `core/More.kt` and `core/Further.kt`. The demo answers both with `MakeFurther.kt` and `MakeTalk.kt`.

## Build and test

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
(cd engine && go vet . && go test -race . && ./build.sh)
./gradlew :app:testDebugUnitTest :app:assembleDemo
```

The demo APK lands in `~/Library/Caches/glassenger-build/app/outputs/apk/demo/`. It needs no login. Empty files in
`Android/data/io.github.ducanhdz208.glassenger.demo/files` switch things on, after the app has run once: `real` the real engine, `ring`
somebody calls after six seconds (with `video` in it: a video call), `realcall` Facebook's real call page.

## Trying things in the demo

Empty files in the app's `files` folder, beside `real`, `ring` and `realcall` above: `trycall` plays calls with the page that stands in (words in it: `lost`,
`misses`, `dark`, `shut`, `stuck`, `selfish`), `hush` keeps the made-up people quiet, `say` with `9 some words` lets chat 9 speak (also "3 typing"; it has to be there
before the app starts). Measure speed only after the app ran once and `cmd package compile -m speed-profile`.

## Release

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`.
2. `scripts/release.sh 1.1.0 1.0.1 notes.md "Glassenger 1.1.0: …"`

The key and its properties lie in `~/.android/` (`glassenger-release.jks`, `glassenger-release.properties`) and must never get into the
repository. Without this key no installed Glassenger can be updated, so keep a backup. The script also needs
`~/.android/glassenger-private-words`.

After a release, write what changed and why into `docs/HISTORY.md`, on top. Here only the version above, "What works", "Not there yet" and a new lesson
change, so that this file stays short enough to read whole.

## What works

"Real" means used on the owner's phone with a real account.

| Real | Remarks |
|---|---|
| Login, two accounts, chat list, text both ways | |
| Encrypted chats, old messages with the PIN, pictures | |
| Active status, reading notes, community chats shown | |
| Self-update | |
| Notifications with a foreground service | vivo also needs Battery → Background power consumption (2.0.5) |
| Calls, voice and video, with one person in an encrypted chat | not everybody could be called at once (1.5.2) |
| Answering a call, the small window of a video call, camera off and on again, a call begun without a network | whether answering goes through the room (1.8.0) only the log tells |
| Replies, mentions, reactions, editing, unsending, forwarding | |
| Stickers, GIFs, signs for sent, delivered and read, receipts off, search for messages | |
| Sending photos (several at once), videos, files and voice messages, photo editor, shared media | |
| Sharing into the app, bubbles, answering and posting notes, landscape | |

The last five rows were confirmed by the owner on 1 January 2027, with 2.2.0 as the newest version.

**Not confirmed.** The owner said of these "not tested or doesn't work", without saying which is which. Ask before building on one: polls and pins ·
disappearing messages · the camera button, which opens the phone's camera app · groups (making, name, picture, people) · writing to
somebody new · archiving, blocking, leaving, message requests · app lock · messages at night on a vivo phone (2.0.5).

**Mended in 2.3.0, not confirmed yet**: themes that others choose, the line about it in the chat, trying a theme on by holding the ground of the chat.

**Mended in 2.4.1, not confirmed yet**: a video call begins with the camera's button and one's own picture saying the same.

Smaller things of 1.10.0 to 2.2.0 that were not asked about have only met tests and the demo. When the owner confirms something, move it up.

## Not there yet

- Group calls and calls in chats that are not encrypted open Messenger (`CallActivity.canCall`).
- A second caller during a call is dropped; only the technical log says so.
- Music in notes and stories: only its title is shown.
- After `Meet` the chat list may not know yet that a new chat is encrypted, so its lock and call button come with the first message.
- The database is not encrypted. The owner put that off (1.9.1).
- `tellSeen` and `fillHole` use sync group 1 for community chats where sending uses 104 (2.2.0).
- Landscape: "New note" and the share page have almost no room with the keyboard up.
- The library can't do these for Messenger, so they are not offered: new encrypted groups, joining a group by link, sending view-once pictures, timers in
  encrypted groups.

**First thing to do**: ask the owner which of the things under "Not confirmed" fail and how, and for the technical log (You → Copy technical log).
What to look for:

| In the log | Tells |
|---|---|
| `pace:` | how long sending, receiving and uploading take |
| "the room led into the call" / "so the call is taken where it rings" | whether the faster way of answering works (1.8.0) |
| `Call:` lines after a call that failed | what the page complained about (1.5.2) |
| "Could not go on where", "The encrypted line" | the connections |
| "held still … times, longest …" | the phone froze the app (2.0.5) |
| "screen: … pictures too late" | stutter (1.6.2) |
| "A chat has another theme now" | Messenger told that somebody chose another theme (2.3.0) |
| "refused to tell what theme a chat has" | asking every 30 seconds is too much for Facebook: raise `THEME_AGAIN` (2.3.1) |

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
- WebView allows one data directory per process, so a call has its own process, which ends with the call. `GlassengerApp.onCreate` returns
  early there: the engine and its database must never be opened twice.
- `BackHandler`s of a page that is leaving, or lies below another, must be off.
- `flying` in `Root.kt` must be null once the orb has landed, or it flies between the tabs.
- Pages above a chat lie outside `SharedTransitionLayout`, or the flying orb is drawn over them.
- `combinedClickable` already vibrates on a long press.
- What opens at the bottom of a chat needs `imePadding`: the keyboard is usually up, and the menu of a message once opened behind it.
- The photo panel needs READ_MEDIA_IMAGES. Without it, or with only some photos allowed, the phone's own picker is there as well.

Of the UI, learned between 1.5.0 and 2.2.0:

- What a running effect waits for has to be a state, not a plain value that it caught when it began.
- Whatever sends, marks or plays something from a composable has to ask for the lifecycle: Compose goes on while the activity is stopped.
- The first row of a `LazyColumn` must never be one that can be empty, or the list takes every pull at the top for itself.
- No `shadowElevation` under something that one can see through.
- What is drawn beside the pages in `Root.kt` has to be given its locals itself (`LocalGallery`): their defaults are silent.
- What is part of a page must never look at that page as its glass: it would draw itself without end. Glass over one colour is left out (`PlainBackdrop`).
- Scrolling a list from `onSizeChanged` crashes.
- A control that animates must not keep the first value it was given (`LiquidToggle`).
- The process of calls must never touch `app.messenger`: it would open a second engine.
- A notification that carries a bubble must not hang on a summary of ours: cancelling that closes the bubble.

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
- A look (`Looks.kt`) colours the ground, the cards, the bubbles and the send button. A chat with a colour or theme of its own keeps that. `TintTest` checks that every word can be read in every look.
- Fixes that are done and tested are committed, pushed and released without asking.
- The user writes Vietnamese or English; answer briefly in the same language.
