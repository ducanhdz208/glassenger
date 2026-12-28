# Orbit: a native Android app for Facebook Messenger

"Orbit" is a working name.

## Why
Everything Messenger does, with a completely new UI, in a real app and not a web wrapper.

## First version (this document)
- Log in once on Facebook's own login page. The app never sees the password, only the session cookies.
- Show the real chat list and open a chat, normal or encrypted.
- Send and receive text live. Other kinds of messages show as a label such as "Photo".
- Update itself, without a new login.
- Orbs instead of an inbox, chats without bubbles, Liquid Glass for what floats.

## Later
Sending photos, voice, files, stickers; replies, reactions, edits, unsend;
encrypted history from before the login; notifications, read from the official Messenger app that stays installed.

## Not possible
Calls and online status: the library has neither. Calls open the official app.

## Approaches
1. Restyled web page: rejected, it would stay a web page.
2. Only Messenger's notifications: no history, can't start a chat.
3. **Chosen:** native app on mautrix-meta (Go, AGPL-3.0), which speaks Messenger's own protocol.
   All of it in Rust was considered: no Rust library speaks Messenger, and Android needs Kotlin for its services.

## Parts
- `engine/` (Go): owns the connection, the encryption keys and a SQLite database of chats and messages. Encrypted messages
  arrive only once, so they are stored before anything else happens. Kotlin sees a handful of functions and plain JSON.
- `app/` (Kotlin, Compose): login, chat list, chat, updates. It draws what the engine has stored.

## Rules
- Cookies are encrypted with Android's keystore. No backup, no logs with message text, no server of our own.
- When Facebook wants a security check, stop and say so. Never retry in a loop: that is what gets accounts locked.
- Updates must keep the login: same app ID, same signing key.
- Never ship a key, token or cookie in the APK or the repository.

## Known risk
Meta does not allow unofficial clients and may lock an account until a check is passed.
