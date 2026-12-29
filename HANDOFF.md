# Orbit: state of the work, for whoever goes on with it

As of 1.1.0 (29 December 2026) — **uncommitted work-in-progress toward 1.2.0** (see "In progress for 1.2.0" below). Read this first, then `README.md`. The code is the truth where the two differ.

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
| Doubled pictures dropped, Orbit page by closeness, step back, avatar while pulling (0.12.0) | tests and demo |

## In progress for 1.2.0 (uncommitted in working tree)

All changes below are implemented, built (`app/libs/engine.aar` rebuilt), and unit-tested (Go + Kotlin); **not yet committed/released**.

### Done in working tree
1. **Anti-kickout redirect cookie fix (`engine/redirect.go`, `engine/engine.go`, `engine/detour.go`)**: Go's `net/http` strips `Cookie` on cross-subdomain redirects (`www.facebook.com` → `web.facebook.com` on Vietnam/Asian mobile networks), causing instant false logouts (`ErrTokenInvalidatedRedirect`). Wrapped `CheckRedirect` preserves & updates cookies across HTTPS `*.facebook.com` redirects *after* mautrix-meta's refusal/checkpoint/login.php checks run. `detour.go` also follows sibling `*.facebook.com` media fallback redirects.
2. **Send reliability (`engine/send.go`)**: `deliverOpen`/`deliverSecret` now wait up to 12s for `client`/`secret` while `StateConnecting`/`StateOnline` instead of failing immediately right after waking; `sentID` accepts `LSInsertMessage` fallback confirmation; community chats use `SyncGroup = 104`; `EngineMessenger` nudges `connect()` if sending while `OFF`/`OFFLINE`.
3. **Replies, mentions, edit, unsend, delete-for-me, forward, typist, Messenger theme color (`engine/actions.go`, `engine/store.go`, `engine/apply.go`, `engine/secret.go`, `engine/presence.go`, `engine/engine.go`, `app/libs/engine.aar`)**:
   - SQLite columns added via `laterColumns`: `orbit_chats.theme_color`, `orbit_messages.reply_id`, `reply_sender`, `reply_text`.
   - `SendWith(chat, text, replyToID, mentionsJSON)` (open UTF-16 `MentionData` + `ReplyMetaData`, E2EE `@id@msgr` + `MentionedJID` + `QuotedMessage`), incoming E2EE mention resolution, `Edit`, `Unsend` (2 sides), `DeleteForMe` (1 side), `Forward`, `TypingWho`, `ForceReconnect`.
   - `go vet . && go test -race .` passing (`redirect_test.go`, `actions_test.go`); `engine.aar` rebuilt.
4. **Always-on notification stability (`notify/Stay.kt`, `notify/Bell.kt`, `data/Accounts.kt`, `data/EngineMessenger.kt`, `OrbitApp.kt`)**:
   - `EngineMessenger.rest()` never hangs up while `accounts.staying == true`.
   - `Stay` runs a continuous 20s watchdog, detects Doze freezes (>45s) and network transitions via `ConnectivityManager`, calls `accounts.keepAlive(afterFreeze)` (never retrying `LOGIN`/`CHECK`), and schedules `Watchman.nudge` on `onTaskRemoved`.
   - `Bell` observes `messenger.arrivals` in addition to `chats` so E2EE or identical-snippet messages never get dropped by `StateFlow` conflation.
5. **Calling fixes (`call/CallPage.kt`, `call/CallBrowser.kt`, `CallTest.kt`)**:
   - `CallBrowser` now uses `Engine.browser()` UA, enables third-party cookies, sets cookies for both `www.facebook.com` and `web.facebook.com`, flushes cookies before load, and re-seeds `localStorage.isE2eeMandated` on `onPageStarted` (fixes Vietnam `www` → `web` origin switch losing the E2EE flag).
   - `CallPage` recognizes both English and Vietnamese call labels (`bắt đầu cuộc gọi`, `kết thúc cuộc gọi`, `chấp nhận`, `từ chối`, `Không trả lời`, `trong cuộc gọi khác`, etc.) and allows `*.facebook.com` / `*.messenger.com` / `*.meta.com`.
6. **Chat interactions (`ui/Conversation.kt`, `ui/MessageMenu.kt`, `core/Mentions.kt`, `ui/parts/Icons.kt`)**:
   - Double-tap message = toggle ❤️ reaction with heart-pop spring burst (replaces Copy).
   - Long-press message = `MessageMenu` overlay with reaction bar above + bottom action bar: Reply, Copy, Forward (`ForwardSheet` with search), Edit (composer Edit mode), Unsend (2 sides), Delete for me (1 side).
   - Inward swipe-to-reply (right on theirs, left on mine) + clickable quoted reply chip + Reply/Edit composer banner.
   - `@` mention autocomplete picker above composer (Vietnamese accent-insensitive search + `@everyone` in groups) + bolded `@mentions`.
   - Animated 3-dot `TypingBubble` at bottom of chat with typist's avatar & group name.
   - Outgoing bubbles now render with vertical gradient (`ownBubbleBrush` in `ui/theme/Tint.kt`).
7. **Swipe photo viewer & light skin-tone emojis (`ui/Viewer.kt`, `ui/QuickEmoji.kt`, `ui/Reactions.kt`, `core/Emojis.kt`, `OrbitApp.kt`)**:
   - `PhotoGalleryViewer` with `HorizontalPager` swipe left/right between all chat photos, pinch/double-tap zoom, counter badge, and on-demand encrypted photo decryption.
   - Default `SkinTone.LIGHT` (`👍🏻`, `🙏🏻`, `👏🏻`, etc.) across `LIKE`, quick reactions, and `EmojiGrid` with an inline skin-tone selector.

### Remaining before 1.2.0 release
1. **Hook `PhotoGalleryViewer` in `ui/InfoPage.kt`** (currently still calls single-photo `Viewer(picture)` for the Photos grid — pass `info.photos` to `PhotoGalleryViewer`).
2. **Messenger-like chat themes (`ui/theme/Tint.kt`, `core/ChatLook.kt`, `ui/ChatGround.kt`, `ui/InfoPage.kt`, `ui/Root.kt`)**:
   - Sync `Chat.themeColor` (already loaded from Messenger into `Chat.themeColor`) as default chat color/gradient when no local override is set.
   - Add Messenger-style curated chat themes in `InfoPage` (Classic Messenger Blue, Berry/Love patterned dark plum + soft blush pink bubbles, Dusk Gradient, Ocean, Matcha, Sunset, Midnight) while preserving OG Orbit Liquid Glass / Orbit field / flying orb aesthetics.
   - Verify WCAG contrast in `TintTest.kt`.
3. **Final verification & release 1.2.0**:
   - Run `(cd engine && go vet . && go test -race .)` and `./gradlew :app:testDebugUnitTest :app:assembleDemo`.
   - Visual smoke check on `lockin_api36` emulator (demo APK).
   - Bump `versionCode = 25`, `versionName = "1.2.0"` in `app/build.gradle.kts`, update `HANDOFF.md`, and run `scripts/release.sh 1.2.0 1.1.0 <notes> "Orbit 1.2.0: …"`.

## Not there yet

- Sending videos, files, voice messages and GIFs (a GIF goes out as a still picture); playing videos and voice messages in the app.
- Replying to a message, editing and unsending, forwarding.
- Group calls and calls in chats that are not encrypted: they open Messenger.
- Music in notes, stories, message requests, making groups.
- A bar in the app that leads back to a running call. Now only its notification, or the call button of a chat, does.

First thing to do: ask the user how calls and sending pictures went on the real account, and read the technical log (You →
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
