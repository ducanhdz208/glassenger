# Glassenger: what each version changed

Newest first, moved here from `HANDOFF.md`. Nobody has to read this from top to bottom: look for a file or function name
(`grep -n 'Root.kt' docs/HISTORY.md`) or a version (`grep -n '^## ' docs/HISTORY.md`). Each section says what had been tried when it was
written. What holds today stands in `HANDOFF.md`.

## New in 2.4.1

Reported by the owner. Kotlin tests, and the demo app on an emulator against the page that stands in for Facebook's. **Not tried with the real Facebook.**

- **A video call began with one's own picture on the screen and the camera's button at off.** Since 2.0.5 the button goes by the page's, but nothing asked the page to agree at the beginning: one that begins with its camera off stayed so,
  while the picture of the camera that Glassenger had opened was shown. Now the page has to follow whenever the camera is meant to be on and its button says off (`CallState.asks`): it gets a second to do so by itself, then it is pressed, up to three times,
  and if it won't, the camera goes off here too. The button is on from the first moment of a video call.
- **White is on, dark is off, for all three buttons of a call.** The microphone was the other way round. Where it is heard is white for everything but the phone's own ear piece.
- `dark` in `trycall` begins with the camera's button at off.

## New in 2.4.0

Asked for by the owner: the looks changed little more than the switches. Kotlin and Go tests, and the demo app on an emulator in every look, by day and by night. **Not tried on a real phone.**

- **A look now colours the whole app**: the ground, the cards, the bubbles of others, and in chats without a colour of their own also one's own bubbles and the send button, which were the same blue in all looks but Mono (`Look.shade`, `dressOf`). Grounds are one plain colour: the owner did not want the gradient ones of the first versions.
- **Default** is new: a plain ground and the blue of Messenger, as it was before. New installs begin with it; whoever had Dusk, which was the one to begin with until now, keeps Dusk.
- **Honey** is gone, at the owner's word. Whoever had it gets Default (`coerceInputValues` in `JsonStore`).
- All looks but Mono are made by `tinged` from a hue and an accent. Words give way until they can be read on every ground (`towards`). The lights behind a page (`glow`), unused for long, are gone.
- A page that is dressed takes its colours from the look anew (`wearing`) instead of from whatever was dressed before.

## New in 2.3.3

Kotlin and Go tests, and the demo app on an emulator, filmed five times slower than usual.

- **Initials flashed for one frame when a chat was opened.** Somebody whose first picture address is dead has a spare one, but each new orb tried the dead one first. Now the address whose picture is in memory already comes first (`Orb`).
- A picture that is in memory in a smaller size is shown until the right one is read (`placeholderMemoryCacheKey` in `rememberPicture`).
- "12m" goes along into the chat and fades on the way, instead of vanishing at the tap (`Header`, `LiveOrb`).

## New in 2.3.2

Kotlin and Go tests, and the demo app on an emulator, filmed five times slower than usual.

- **The green dot stayed behind when one went back from a chat.** In the list only the orb flew (`flies`), and the dot waited in its row below it until the orb had landed. Now `LiveOrb` flies as a whole there too, as it did in the header. It has no `modifier` for the orb alone any more.
- On the way in the orb jumped to its small size at once and the dot came off it: both follow the size of the flight now (`LiveOrb`, `HereDot`).
- "12m" flies along as well, and fades in on the way back, because the orb in the header has none (`Ago`).

## New in 2.3.1

Go tests and a run of the demo app. **Not tried with the real Facebook.**

- The owner wants a new theme to show while the chat is open. So `ChatDress` asks every 30 seconds as long as the chat is on the screen (`THEME_AGAIN`), and not at all otherwise. After a refusal nobody asks for an hour (`themeRest`, "Messenger refused to tell what theme a chat has" in the log).

## New in 2.3.0

The themes of a chat, which the owner reported as broken. Go and Kotlin tests, and the demo app on an emulator. **Not tried with the real Facebook**: whether it names the new theme of an encrypted chat when it is asked, and what its backup entries look like, is only known from the definitions in the libraries.

- **A theme that somebody else chose did not arrive.** Once a chat had told its theme, `LookAtTheme` never asked again. Now it asks each time the chat is opened, when something happens in it and when one comes back to the app, once a minute at most (`themeLook`).
  While a choice made here is on its way nobody asks, or the old theme would come back (`choosing`).
- **"Mai changed the theme to Plum"** (`rethemed.go`). In normal chats Facebook says it. In encrypted ones it stands in the backup as a `MiTransportAdminMessage`, which was thrown away. Until that is there, Glassenger writes "The theme was changed to Plum" itself (ID `theme:here:`), and the line with the name takes its place.
  The backup also gives a chat its theme, if nothing later is known (`theme_at`).
- **Holding the ground of a chat opens its themes** (`ThemeSheet`), and the chat above the sheet tries on what is tapped (`LocalTrying`). Nobody else sees that before "Use this theme". The page about the chat has its small preview as before.
- In the log: "A chat has another theme now, as Messenger told".

## New in 2.2.0

Three bugs reported by the owner, and what a search through the whole code found beside them. Kotlin and Go tests, and the demo app on an emulator. **Not tried on a real phone or with the real Facebook.**

- **"That message is not on this phone" when a quote was tapped**, also for messages that were. Since 2.0.2 `shown` in `Conversation.kt` is a plain value, and `LaunchedEffect(goal)` went on looking into the list that it had begun with. So nothing that was loaded on the way was
  ever found, and back at the bottom the list is cut to 60 again. **What a running effect waits for has to be a state** (`standing`, `belowThem`).
- **The mark around what was looked for** is a ring of the same width on every side of the bubble now (`lit`, `RING`), and no longer a field over the whole row.
- **The name above "Mai replied to you"** is gone: it said the same twice. For that the short name has to be right: the engine tells it (`called`: the nickname whole, or Facebook's first name), and only where it knows neither does the app shorten the
  full one. `Talk.first` knows that "Lê Văn An" is An.
- **The chat ran to its end whenever somebody began or stopped typing**, while one read a little further up. Only a new message may do that (`followed`).
- **Older messages stayed away** after one had been far up and down again, and after a single failed try (`beginning`). In the engine, pages of the backup that bring nothing new no longer count as the end (`untilNew`), and where Messenger refuses the backup of a
  chat, the normal history before it is still read.
- **An answer to a message that is not on the phone shows its words** (`ReplyMessageText`). Whether Facebook always sends them is not known.
- **Several texts written without a network** went out at the same moment after 12 s, in any order. Each waits for the one before as long as that one may take (`sendWithin`).
- All parts of a message that disappears after it was seen do so now, not only the first (`Lasting`).
- Smaller: a double tap on a GIF or a video gives a heart; the arrow at the top pauses a recording first instead of throwing it away; "Go" in an empty search opens nothing; sheets don't come back after a notification; "Forward to" leaves out chats that were left or
  blocked and says what went wrong; nothing that can't work is offered for the phone's own lines about calls or in closed chats; a call that is told twice no longer hides the "seen" faces; old dates have their year.
- The demo's file `say` also takes "3 typing" and "3 typing no more".

Found and left alone, as it can't be tried here: `tellSeen` and `fillHole` use sync group 1 for community chats where sending uses 104. By arithmetic, "New note" and the share page have almost no room in landscape with the keyboard up.

## New in 2.1.2

The demo app on an emulator: a photo and a video from the sheet, and the way back. **Not tried on a real phone.**

- **Photos and videos in "Media, files, and links" did not open** (reported by the owner). Since 2.0.1 the page about a chat is drawn in `InfoOverlay`, outside of what provides `LocalGallery` in `Root.kt`, so a tap called the default, which does nothing.
  **Whatever is drawn beside the pages in `Root.kt` has to be given its locals itself**: their defaults are silent.
- **Pictures in the README** (`docs/preview`, asked for by the owner): taken from the demo app, mostly in the light look. Its people have English names and cartoon faces now (`MakeFaces.kt`). `scripts/release.sh` lets WebP files through there.

## New in 2.1.1

Kotlin and Go tests, and the demo app on an emulator whose network was blocked, switched off and brought back. **Not tried with a real call.**

- **A call made while the phone had no network was lost** (the owner's log of 2.1.0). Nothing came for 15 s, the page was opened again once, failed at once, and the network was back two seconds later. As long as not even the page of the call has come
  (`came` in `CallBrowser.kt`), nobody can have been rung, so it is now opened again for a minute (`holdOut`, `Patience`), and at once when Android has a network that leads to the internet again (`hearNetwork`, `Air`). The screen says
  "Waiting for a connection…". The browser sometimes says that a page opens (`onPageStarted`) right before it says that it did not come, so `came` is taken back there. The log has the browser's own name for the error.
- **Such a call was in no list**: all calls were written down from what Facebook tells, and it had never heard of this one. Now the phone does it (`CallPage.neverLeft`, `CallFailed` in `calls.go`), under IDs that begin with `call:failed/`. Messenger's card
  of a call is never taken for theirs (`calls`, `Talk.once`).
- **A chat that was held flashed grey in the light look when it was let go** (reported by the owner). Its ground fades, and the dark and the shadow below were seen through it; for an elevation near 0 Android even fills the shadow.
  Both leave out the card now (`around` in `HeldChat.kt`). **No `shadowElevation` under something that one can see through.**

## New in 2.1.0

Kotlin and Go tests, and the demo app on an emulator, upright and on its side, filmed. **Not tried on a real phone.**

- **After the phone was turned on its side, a pull at the top made the whole list fly down out of the picture and back** (reported by the owner). The first row there was `Trouble`, which has no height while all is well. Above such a row a `LazyColumn`
  believes that it can go on up: it took every pull for itself (`consumed` = all of it, `canScrollBackward` true), moved nothing, and `animateItem` played the way that it thought it had gone. Now a row of 1 dp comes first
  (`edge` in `ChatsPage.kt`), as `SearchPage.kt` has it. **Never let the first row of a list be one that can be empty.**
- **The photo viewer**: saving has moved to the top right, across from the way out, what stands in the round buttons is larger (`SIGN` in
  `Viewer.kt`), and their ground is a lighter grey (`CHROME`), since they could hardly be seen on black.

## New in 2.0.7

Asked for by the owner, with a picture of the layout. Kotlin and Go tests, and the demo app on an emulator in both looks, filmed frame by frame. **Not tried on a real phone.**

- **A phone on its side**: the people stand in a column on the left, the title stays above the chats, and at the right edge the search lies above the tabs. The search field opens at the top there, as the keyboard takes the lower half.
  `LiquidBottomTabs` can stand upright for that (`upright`), with the same pill that runs to the finger. What the phone's sides take is left free (`sides` in `Home.kt`).
- **Tabs stay once they were shown** (`Tabs` in `Home.kt`), and the others are made while nobody scrolls. Changing them only moves pictures: the longest frame went from 14 to 5 ms on the emulator. What is out of sight isn't placed, so nobody can touch or
  hear it. When the phone is turned those pages go and are made again later, or three pages would have to be laid out in that one moment.
- **Turning**: nothing is laid out anew for an animation (`rememberTurn` only moves and fades). A `LookaheadScope` around the list was tried and dropped: it measured everything twice and made long frames all through the turn.
- When measuring, start the app once and wait some seconds before `cmd package compile -m speed-profile`: only then is its profile there. Without it every number is three times as high.

## New in 2.0.6

- **The camera button opens the phone's camera app again**, as from 1.4.4 to 1.9.1, and films when it is held. The owner did not like Glassenger's own camera of 1.10.0. `CameraSheet.kt` is only the way out where no camera app answers.

## New in 2.0.5

Kotlin tests, and the two scripts in Chromium against pages that stand in for Facebook's. **Not tried with the real Facebook.**

- **The camera of a call stayed off for the other one after it was turned off and on** (reported by the owner). `call_page.js` said that the camera was on as soon as one's own ran, so a press that the page had missed was never made up for.
  In a call the page's button decides now (`films`), and where the page won't turn it on, the camera goes off here too. The log then says "the page did not turn the camera on".
- `call_video.js` opened the camera at the same moment as the page did. Where a phone gives it only once, the page's turn failed every time; elsewhere the second one stayed open after the camera was turned off. Now the page comes first, and
  `again` only helps where it has not opened one 0.4 s later.
- `misses` in `trycall` loses the first press that should turn the camera on again.
- **No messages at night** (the owner's log of 2.0.4, vivo, Android 17): "held still 9 times, longest 22027s". From 06:17 to 12:24 nothing of Glassenger ran, not even its alarms, although the service stood and Android's own battery
  exemption was given. vivo has a switch beside that, Battery → Background power consumption, and it was off. It is a step of the setup now (`Step.POWER`), marked as missing once the phone has held Glassenger still for half an hour.
  The pages that it opens (`Maker.power`) were not seen on the phone. The alarm is an exact one where Android allows that, and one that comes late begins the connection anew (`Standstill`). Whether an exact alarm gets through with the switch off is not known.
- **Faster**: the browser connects to Facebook while the login is still being unlocked (`greet`), where the phone's WebView can. The page is also opened beforehand in the chat of somebody who called, and at once after a call that nobody took (`HeadStart.rang`).

## New in 2.0.1

- **Smoother Chat → Chat Info avatar flight**: isolated `InfoOverlay` with `Animatable` in `Root.kt` so `Pages()` no longer recomposes per frame, moved `Travelling` in `Hero.kt` to sub-pixel draw-phase `graphicsLayer` with `LiveOrb(..., crossfade = false)`, wait one layout frame for `hero.large` before animating, and slightly deferred `ThemePicker` theme fetching.
- **Old pinned messages**: added `glassenger_pin_data` cache and background `fetchMissingPins` in `engine/pins.go` (without polluting `glassenger_messages` pagination), increased `Seek.PAGES` to 40, fixed `ts == 0` display in `PinsSheet`, and added `PinnedDetailSheet` in `MessageSheets.kt` so very old pinned messages can always be read, copied, or unpinned.
- **Auto-loading Media, files, and links**: `SharedSheet` in `InfoMore.kt` now auto-loads older history on open, updates live, supports infinite scroll, PIN unlock prompt (`Link.OPEN`), and a manual "Load older messages" footer; fixed `Older()` `SyncGroup` for community chats in `engine/send.go`.
- **Smaller chat list text**: stepped down chat title (`subhead`/`subheadStrong`) and preview line (`footnote`/`footnoteStrong`) in `ChatsPage.kt`.

## New in 2.0.0

- **Complete rebrand to `io.github.ducanhdz208.glassenger`**: removed all remaining legacy `applicationId` / package / DB / resource traces (`glassenger.db`, `glassenger_*`, `Theme.Glassenger*`, JS call bridges, build scripts, and docs) so Android App Info, processes, and internals cleanly show Glassenger. Because `applicationId` changed, users on `<= 1.12.0` must uninstall the old app and install `2.0.0` fresh (and log in again).
- **Removed `SYSTEM_ALERT_WINDOW` ("Display over other apps")**: replaced `Step.OVERLAY` with `Step.POPUPS` in notification setup (`Tell.kt`, `Pages.kt`, `Telling.kt`) to guide OEM users (vivo/Xiaomi/OPPO/Huawei) to enable **Display on lock screen** and **Background pop-ups** in App permissions instead. `Ringer.kt` attempts to wake and open `CallActivity` when locked or in background without gating on `canDrawOverlays`.

## New in 1.12.0

- **Password managers** can fill in the login (`offered` in `NativeLoginView.kt`): each field says what it is. Tried with a small autofill service on the emulator, not with a real one.
  A manager doesn't know that this app belongs to facebook.com, so the person may have to look for that login. The app must not claim to be that site.
  The session of the Facebook app itself can't be taken over: Android shares it only between apps with Meta's key.
- **Welcome page** (`Welcome.kt`): the icon and what the app is, without the people floating around.

## New in 1.11.0

- **Renamed to Glassenger** in what people see and in the repository address (before 2.0.0 completed the package rename).
- **Chat info** is set smaller (`Type.subhead` for its rows, `LARGE_ORB` 96 dp). Its photos are gone, also from `Info` in the engine, which read up to 90 of them each time a chat was opened.
- **Restricting somebody** is not offered: no request for it is known. `asideRestricted` only shows who was restricted in Messenger.
- **Icon** (1.11.2): on white again, in the colours it always had; the bubble is glass, with light along its rim and around the bolt, and nothing around it (`icon_front.xml`). The one of 1.11.0, clear glass on violet, was not liked.

## New in 1.10.1

What daily use has shown. Seen on the emulator, filmed frame by frame; how smooth it is can only be judged on a phone.

- **The main floating tab is gone.** Its tab holds the calls (`CallsPage.kt`), and the button for them above the chats went with it. Of `core/Field.kt` only `direction` is left, for the colours.
- **Searching**: the bar of the tabs turns into the field in its place (`Home.kt`). `rememberLift` takes what stands at the bottom to where the keyboard *will* end, so a keyboard that arrives in one step or grows by a row is no jerk.
  Nothing flies (`LocalFlight`) while there is a search: shared elements are drawn above everything and covered the field.
- **The field of a chat**: whom to mention lies over the messages and takes no room, camera and microphone come back without swinging.
- **The edge above a chat** is lighter (`TopEdge` in `Conversation.kt`): less blur, less tint, and it ends beside the header.
- **Chat info**: the emoji stands above the nicknames, the headings in line with the words on the cards. What was under "Notifications" is in the sheet of "Mute" (`Quiet` in `GroupSheets.kt`), which opens only while the chat is not muted.
- **Photos**: with access to only some of them, the button asks once for all (`photosAsked`). Android always shows its own question; no app can choose "Allow all".

## New in 1.10.0

What an audit of all features found missing, as far as Facebook's side allows it. Go tests (race detector) and Kotlin tests, and on an emulator with made-up people: the lists, search, requests, calls with the stand-in page (also with a call of the
phone and a second caller in between), camera, editor, voice, sharing, notifications. **Nothing was tried with the real Facebook.** What to try first there, because its form is only known from mautrix-meta: forwarding with `FORWARD`, places in encrypted chats,
@everyone in encrypted groups, GIFs as MP4, compound reactions (❤️‍🔥), a view-once picture, typing and recording signs of several people.

- **The contract** between engine and pages for all of this is `core/Further.kt`; `MakeFurther.kt` and `MakeTalk.kt` answer it in the debug app.
- **Engine**: `mentions.go` (who is named, kept for sending again and editing), `viewonce.go` (opens once, the key goes from the database, never through `Media()`), `incoming.go` (cards, galleries, contacts), `search.go`, `invite.go`, `space.go`.
  - Search reads `glassenger_words`, a narrow table with folded words that triggers keep right ("duc" finds "Đức"). 100,000 messages take 0.4 to 12 ms, FTS5 took up to 128 and needed a build tag. An older database is filled in the background after the update.
  - Reactions go out as Messenger has them: one character without U+FE0F, compound ones with it (`onWire`).
  - Words with an encrypted picture still follow as a message: Messenger on the web hides captions there.
  - Whoever hides that they are active doesn't see it of others.
- **What the library can't do for Messenger**, and Glassenger therefore doesn't offer: new encrypted groups, changing the link of a group, joining a group by link (a link into one's own group opens it), sending view-once pictures (`mayOnce` is false), timers in encrypted groups.
- **Pages**: a chat that was left, blocked or is a request has a bar in place of the field (`ClosedBar`); all links open through `openLink`; formatting is `core/Format.kt`; a call from a card in the chat needs its button, so that nobody is called by a touch in passing.
- **Notifications**: whether Glassenger is looked at goes by paused and resumed (`Front` in `core/Sight.kt`). Before, whatever came in the second after leaving was lost. Quiet hours, a sound for single chats, settings for each account (`core/OwnSettings.kt`, `Settings.of`).
- **Calls**: with a call of the phone the microphone and the page go silent and come back (`CallAudio.phone`, goes by `MODE_IN_CALL`). Telecom (`ConnectionService`) was left out: it takes over the sound and the way a call starts, which can't be proven without the owner's phone.
- **Camera** (until 2.0.6): Glassenger's own comes first (`CameraSheet`, now with `camera-video`), the phone's is one button away. On the emulator it stays black for some seconds, because CameraX waits for a front camera that is not there.
- **Voice** goes on when the chat is left, with a small player above the pages. The choice HD or data saver is `save data` in `shared_prefs/sending.xml`.
- **Licenses**: `scripts/licenses.sh` collects those of all Go modules. Run it when one comes or goes.
- A number inside `LiquidBottomTabs` is tinted away under the glass, so the signs on the tabs are drawn above the bar.

## New in 1.9.1

Asked for by the owner: the whole app was looked through for what others could misuse. Go tests (race detector) and Kotlin tests, and on an emulator: app lock and notifications, a call with the stand-in page, camera, saving,
sharing, logging out, and the self-update with a right version, one with another key and one from another address. **Nothing of it was tried with the real Facebook.**

- **Encrypted messages** (`secret.go`, `changes.go`, `store.go`): only one's own account may say in which chat a message belongs (`whereItWent`), and the ID of an encrypted message may not look like one of Facebook's or Glassenger's (`reserved`). If messages that were
  sent from another device of one's own stand in the wrong chat, look at `whereItWent` first.
- **What is fetched** has a limit by the bytes that really come (`capped`, `mostToFetch`), only goes over https (`staysSealed`), and the login is not taken along to anybody else (`redirect.go`). An address from a message can't name a file of the phone: `sorted` in Go,
  `Reach`, `Trust.mayShow` and `Links.mayOpen` in Kotlin.
- **App lock**: while it is shut, notifications say "New message" and nothing else, without buttons, pictures or a bubble (`Curtain`, `Bell.draw`, `AppLock.veils`). The time runs out by itself (`Shutting`), also when nobody comes back.
- **On the phone**: the database can only be read by Glassenger and what is deleted is written over. It is not encrypted; the owner put that off, because every database would have to be converted. Logging out takes everything of the account along.
  Other apps only get what lies in `cache/camera`, `cache/shared` and `cache/told`.
- **Calls** (`CallPage.mayHear`, `cookie`): microphone and camera only for the addresses at which calls run, and the login leaves the browser before its process ends (`Wipes`). In the log, "given: 0 of" means that an address is missing in `CALL_HOSTS`.
- **Updates** only come from GitHub and are looked at before Android gets them (`Trust`). **Building**: the demo is signed with the debug key and a release without the real key is not signed at all; `engine/build.sh` builds in a folder that says nothing about the
  computer; `scripts/release.sh` tests and builds everything itself. `DRY=1` stops it before the commit.
- The picture of whoever wrote sank below the bubble when a reaction landed there (reported by the owner). It makes room as the bubble does.

## New in 1.9.0

"Speed up everything", asked for by the owner. Go tests (race detector) and Kotlin tests, the debug and the shrunk demo app on an emulator, and a simulated mobile line. **No upload to the real Facebook was tried.**

- **What was measured first**: the store answers in about 1 ms, and a text takes 223 ms in the owner's log, which is the way to Facebook and back. There was nothing to gain. Facebook's upload servers let 10 MB go out at once, so HTTP/2 is no brake either.
  What took long were pictures and videos.
- **Five photos on a simulated line of 20 Mbit/s and 60 ms: 7.2 s instead of 12.8 s**, and the first one after 1.8 s instead of 2.6 s in an encrypted chat (2.8 s in an open one).
  - They were sent one after the other, each waiting for the answer to the one before. `uploadAhead` (`ahead.go`) uploads them beside each other, and only the messages go out in order (`load`, `inTurn` with the chat's number and a minus).
    In encrypted chats the next one begins when the last byte of the one before has left (`allSent`, `lastByte`), in open chats two go at once.
  - JPEG quality is 90 and no longer 95, still up to 4096 pixels: 4.8 MB became 3.1 MB in the test photo.
- **`Prepared.kt`** makes pictures ready when they are chosen, not when they are sent: five were handed to the engine in 0.06 s instead of 3.1 s on the emulator. `sendPictures` hands them on one by one.
- **Videos** (`Squeeze.kt` decides, `Squeezer.kt` does it with Media3): to 1080p with about 6 Mbit/s where that is quicker than sending all of it, or where the chat would not take it otherwise. 24.5 MB became 6.7 MB. The phone's own pace is remembered
  (`film pace` in `shared_prefs/sending.xml`). If it fails or hangs, the video goes out as it was filmed. HDR becomes SDR.
- **`carrier`** fetches and uploads all files: it notices a dead line after 11 s (`SendPingTimeout`), and an encrypted upload that lost its line is tried once more. `WarmUpload` opens the connection when the photos are opened.
- **`fetchAhead`**: pictures in encrypted chats are fetched when they come in, only on networks that cost nothing, up to 6 MB, never from people who ask to be let in.
- The log says "uploading … with … KB each second" in the line "pace:", and "A video of 15 s: 90 MB, now 12 MB, in 4 s". **Read these first when sending is slow.**
- To try it (debug): `glassenger.send`, see `Tryout.kt`.

## New in 1.8.0

Asked for by the owner. Go and Kotlin tests, and the debug and demo apps on an emulator with the stand-in page. **The way in by the room has not met the real Facebook yet.**

- **Answering took 6.1 and 6.7 s** in the owner's log of 1.7.0, and 3.6 and 4.3 s of that went by until the page could accept: Facebook says a ring at once and again after five seconds, and the page is only there for the second one.
- **The room is known when it rings.** `server_info_data` (44 letters, 33 bytes in that log) is a struct of Thrift in compact form: 1 region, 2 name `ROOM:…`, 3 a word for the server, 4 the number of the room. Newer calls have 4 in place of 2.
  `room.go` reads it, and `ring voice/video` has it on a second line. The form was worked out from addresses of old calls that lie in public repositories, and fits the length in the log.
- **`CallPage.joins`** opens `/groupcall/ROOM:<number>/` with it while it rings, and `CallBrowser` presses Start or Join once somebody answers (`straight`). Messenger's own page still rings beside it (`beside`): it declines, and takes the call where the
  room does not (`turn`). `Shortcut` decides when: no button 1 s after the other page could accept, or it still rings 5 s after the press (9 s with a connection under way). Then it is as slow as before, or up to those seconds slower.
- **Nobody gets in before somebody answers.** `CallPage.HOLDS` runs before the page's scripts and keeps `createOffer` and `createAnswer` waiting, and the microphone waits too. Where the browser can't do that, the room is only opened after the tap.
- After three failures in a row the room is left alone until the next version (`rooms <versionCode>` in `shared_prefs/calls.xml`). Once it has worked, the other page begins 2.5 s later, so that the room has the phone to itself.
- **Read these in the log first**: "the room led into the call, … after the tap" is what is hoped for. "so the call is taken where it rings" says why it was not, with the known labels of the page. "its address has …" compares the address that Facebook opened by itself with what was told.
  - If the room never works: look at those labels (the button may be called something else, see `Tap.START`), then at the names in the address.
- **Four more looks**: Ember, Honey, Blossom, Iris (`tinged` in `Looks.kt`: only the accent of a look is seen).
- **Auto | Light | Dark** is `Plate` (`Parts.kt`): flat, and nothing on it moves; the whole screen fades. `Segments` with its glass is left for "Lock after" and the notes.
- To try it (debug): `--ez room true` with a ring of `glassenger.try`, and `shut`, `stuck` or `selfish` in `trycall`.

## New in 1.7.0

Asked for by the owner. Kotlin tests, and seen in the debug app on an emulator. **Not tried with a real account or on the real phone yet.**

- **One viewer for photos and videos** (`Viewer.kt`, `media/Film.kt`; `VideoPlayer.kt` is gone). Both lie in the same pager, so zoom, swiping away and the flight back into the bubble are the same code. One tap hides or shows the
  controls, also for photos, which it used to close.
- `Film` plays with `MediaPlayer` on a `TextureView`. The `VideoView` of before was drawn by the phone itself: it could not be zoomed, fade or fly, and glass could not look at it. HDR videos may look flatter that way.
- `Reel.Offered`: a video that is not on the phone waits for a tap when one swipes to it. The one that was tapped in the chat is fetched at once, in the viewer and not in its bubble any more.
- `Carry.places` knows where the videos of a chat stand, for the flight. Whoever closes on another page than the first gets a fade, as before.
- **Media, files and links** never opened a photo: `InfoSheets` in `Root.kt` had no `LocalGallery`.
- To try it (debug): put `film-1.mp4` to `film-3.mp4` into the files folder, and they stand in the group chats. A file `hush` keeps the banners away.

## New in 1.6.6

- **Moving stickers said "message unavailable" on the other side** (reported by the owner, with a moving bear from the stickers). Moving stickers are WebP, Go can't look into WebP, and so they went into encrypted chats as 0 x 0, also in their
  small picture. Messenger refuses that, says mautrix-meta. `webpSize` in `outgoing.go` reads the size from the first bytes, for stickers, GIFs and what is forwarded; without one it is what the search said, and at last 512 x 512, never nothing.
  Tested with Go and a real WebP file. **Not confirmed on a real account yet**: if it still happens, `isAnimated` of `StickerTransport` is not set, as with mautrix-meta.
- **Stickers | GIFs was a white patch** on the glass of its sheet. It is `Chips` now (`Parts.kt`), flat and like the filters above the chats, also above the shared media. Seen on the emulator by day and by night.

## New in 1.6.5

- **Messages of groups that came late, above one's own answer** (reported by the owner; `late_test.go` repeats it: 3 of 10 were missing). For accounts to which Facebook only announces news (`MessengerOpenWrite`) the list is fetched, and that holds
  only the end of each chat. What lay between was written down as a hole, but only filled when the chat was opened; a chat that had been looked after within 10 s was left out and never asked for again; a fetch over a line that broke was
  given up. Now `bringUp` fills holes at once (the open chat, and up to five that are not muted), comes back for what it may not ask for yet (4 s), and does so again if something came in meanwhile. `expectMore` writes down a hole
  also where Facebook gives no range. A broken fetch is tried twice more, and after every break of the line the list is fetched.
  - This asks Facebook more often than before in a busy group: at most every 4 s for the list, and one page for each hole. **Not tried with a real account.**
- **App icon**: the owner asked for the shape of Messenger's own, in violet to pink, knowing that the shape is Meta's trademark. It was measured from a picture of the real one. `icon_front.xml`, `icon_mono.xml` and `bell.xml` hold the same paths.

## New in 1.6.4

- **A bubble closed by itself right after it was opened** (reported by the owner, repeated on the emulator). It held the last unread message: Glassenger read it and cancelled its own summary "New in 2 chats", and Android cancels everything
  that hangs on a summary (reason 12 in `logcat -b events`, `notification_canceled`), with that the notification that keeps the bubble. There is no summary and no group of Glassenger's own any more; Android puts several together by itself.
- **Glass on one colour** (`PlainBackdrop`, from `rememberCardBackdrop`): `LiquidButton`, `GlassBar` and `LiquidBottomTabs` leave out blur, lens and vibrancy there. A button compared pixel by pixel was the same. Real glass is left where a page lies
  behind it: the bottom bar, the header and the field of a chat, menus and sheets.
- **App icon**: calculated anew; the bolt is the same when it is turned round. The shape is Glassenger's own drawing after Messenger's, not Meta's file: that is a trademark, and this repository is public. The same two paths stand in `icon_front.xml`, `icon_mono.xml` and `bell.xml`.
- To try it (debug): a file `hush` keeps the made-up people quiet. `say` has to be there before the app starts, or its first words are missed.

## New in 1.6.3

- **Why bubbles jumped aside** (measured in a film of the owner's, 120 Hz): the field kept the focus when the bubble was folded, so the keyboard came up while Android still let the window grow. Its left edge went to 70 px, back to 108, and then
  at once to its place at 30. It has nothing to do with which keyboard it is. `InOneGo` clears the focus when the bubble goes out of sight, and the activity is `stateAlwaysHidden`. On the emulator 1.6.2 opened with the keyboard and 1.6.3
  without; the jump itself can't be seen there, it shows too few pictures a second.
- From the owner's log of 1.6.2: the phone runs at 120 Hz, and 10 of 6500 pictures were too late.

## New in 1.6.2

- **Bubbles**: the owner saw the contents jump aside once while one opened (see 1.6.3 for the reason). What was seen on an emulator is that the chat came piece by piece. Now it comes in one go
  (`InOneGo` in `BubblePage.kt`): when the words are there and the size of the window has been the same for four frames. The activity has no transition of its own (`Theme.Glassenger.Bubble`). If it still jumps, log `onConfigurationChanged` of `BubbleActivity`.
  - `Conversation` without `onBack` stands in a bubble: no back button, the header 12 dp from each edge.
  - **A bubble's picture can't be round where the phone's icon shape is not.** Tried with a square mask: a circle in an adaptive icon gets black corners, a plain round bitmap a white plate. The square one stays. Only windows of Glassenger's own (display over other apps) could be round.
- **The You page** redrew the glass of every switch in every frame in which it scrolled. `LiquidToggle` is plain while nobody touches it, and glass above one colour (`plain` in `LiquidBottomTabs`) is not blurred. In the same time 59 pictures instead of 46 on the emulator, where Chats has 64 to 80.
- **Scrolling with a finger on a switch flipped it**, and a tap beside the knob did nothing. A child sees a finger before the page around it, so `inspectDragGestures` asks again in the final pass whether the page has taken it. The whole switch takes the finger now.
- `Window.swift()` turns off Android's saving on the frame rate (15 and newer). The log has a line "screen: 120 of 60 90 120 Hz, 12 of 3400 pictures too late" (`Frames`). **Read that first when something is said to stutter.**

## New in 1.6.1

Asked for by the owner after using 1.6.0. Go and Kotlin tests, and the debug app on an emulator. **The calls met only the stand-in page, not Facebook.**

- **A chat left open read everything by itself.** Compose goes on composing while the activity is stopped, so the `LaunchedEffect` in `Conversation.kt` called `seen` for each message that came, before `Bell` could announce it. Now
  only what is RESUMED is read, and messages are collected with the lifecycle. **Whatever sends, marks or plays something from a composable has to ask for the lifecycle.**
- **Still active after leaving**: without notifications `rest()` never told the engine that nobody looks. And two words about it could overtake each other (`appState`, `greet`).
- `ComeBack` leads to the newest message when something was said while the app was away. The bar leads to the top (`onTap` of `LiquidBottomTabs`, `top` in `Home.kt`). Notes are 10.5 sp with three lines (`Type.note`).
- **Engine** (`signs_test.go`, `speed_test.go`): the list hears how sending went; receipts heal "Not sent"; encrypted messages of one second are set apart (`moment`), so what is told to Facebook is rounded up to the whole second (`wholeSecond`);
  files of messages that are gone go too; logging out empties every table; typing ends with the message. Two partial indices.
  - A guess: a reaction whose time equals that of its message, and that comes without it, counts as "just now" (`reactedAt`). If old reactions are announced after a login, that was wrong.
- **UI**: recording a voice message pauses when the app is left, links can be held, `Https://` opens, fields react to a tap anywhere, unsending needs a second tap, sheets fit in landscape, a tapped notification closes whatever lies above the chat.
- **Calls** (`Carriers.kt`, `Hearsay.kt`, `Wish.kt` are new):
  - The screen goes at once and the page says goodbye out of sight. Lines that are on their way out live beside the next one (`Carriers.going`). The process of calls no longer ends itself: it says `done`, and the main process, which knows what is on its way there, ends it.
  - The engine sends `ring voice/video/mine/over/missed` with "chat time call". `Hearsay` decides whether the end of a call means the one that goes on. In doubt it does not count, and the page says it later.
  - A call is known by its name **and** time (`heardOf`): should Facebook ever use a name again, it still rings. Either clock may say that a ring is new.
  - The page tells by `glassengerStir` that it has changed. While a ring waits for an answer that is ignored, so that the page can load in peace; then it is only read every 0.4 s.
  - A ring stops when the page has taken its question back for 6 s (answered elsewhere). The camera is opened before the page asks (`glassengerVideo.ahead`), and the page loads no pictures. None of the three was seen with the real page.
  - The head start prepares the kind of call that the person was last called with; the other kind takes about 0.5 s longer.
  - The process of calls must never touch `app.messenger`: `Orb` did, and opened a second engine there.
- **From the owner's log of 1.6.0** (vivo, Android 17): answer to talking 6.8 s, of which 3.5 s were waiting for the question on `/messages/`; once that took 7 s. The page is the limit, not Glassenger.
  - The news of a call has `server_info_data`, which names the room: see 1.8.0.
  - The encrypted line ended every 66 s for some time at night and came back within about 3 s: the phone sleeps, and no ping goes out. Nothing was lost. Left alone.
  - "invalid media hmac" for four pictures: cause not known.
- To try it (debug): write `9 some words` into a file `say` in the files folder, and chat 9 says so. Rings: `adb shell am broadcast -a glassenger.try --es what '"ring voice"' --es chat 100200300 --es call one`, with an empty file `trycall`.
  `input swipe` on a busy machine sends only down and up, which is a tap.

Known and open: the picture of the other one can go black for a moment after turning the camera; an ordinary phone call during one of Glassenger's is not handled; the emoji grid is empty for a moment the first time.

## New in 1.6.0

The whole app was gone through against Messenger. **Nothing of this was tried with a real account yet**: Go tests, Kotlin tests and the demo on an emulator (Android 16).

Engine:
- `marks.go`: what a message is besides its words (edited, forwarded, large emoji, when it disappears, delivered), the timer of an encrypted chat of two (`SetTimer`, `vanish`), `SetReceipts`.
  With receipts off nothing is marked as read at Facebook in normal chats, so they stay unread on other devices: there is no private way there.
- `polls.go`: asking, voting, adding answers, only in groups that are not encrypted. Polls of encrypted chats are shown without votes. `pins.go`: pinning; the library skips pins of others in encrypted chats.
- `stickers.go`: packs, search, GIFs; what is picked is downloaded and then sent. `more.go`: shared media, groups in common, blocked people, places, contacts, and real forwarding (`passOn`) for
  what can't be sent as a copy.

App (`core/More.kt` is the interface for all of it):
- **Chat**: `Polls.kt`, `StickerSheet.kt`, `Marks.kt` (signs for sending, sent and delivered; bar of pinned messages), `Album.kt` with `Talk.rows` (pictures of one go stand together, up to ten),
  `core/Links.kt` (phone numbers, e-mail, addresses without http). The menu of a message has Pin, Save and Share, and forwards everything that can be. Holding the quick emoji sends it larger;
  the way to choose another one is now only the info page. Holding the camera button films. GIFs and pictures of the keyboard are taken. A voice message can pause, be listened to and go on.
- **List**: drafts, signs of the latest own message, archived chats behind an icon at the end of the row, "Bubble" in the menu of a chat (only where the phone allows bubbles).
- **Info page** (`InfoMore.kt`): search in the chat, media, files and links, disappearing messages, invite link, groups in common, mute for a time.
- **Photo editor** (`PhotoEditor.kt`, `PhotoInk.kt`, `core/Crop.kt`): crop, turn, mirror, pen, words, emoji, from a chosen picture above the composer. A second edit starts from the flattened copy.
- **All emoji** with search and skin tones (`EmojiPicker.kt`, `core/EmojiBook.kt`), six own quick reactions.
- **App lock** (`core/Lock.kt`, `ui/AppLock.kt`): bubbles stand behind it too. **Sharing into Glassenger** (`share/`, `SharePage.kt`), people as direct targets. **Bubbles** (`BubbleActivity.kt`, `notify/Bubbles.kt`).
- "Send read receipts" and "Blocked people" under You → Privacy.

Known and open: beside the 640 dp column in landscape a long press reaches the chat list below. In landscape the emoji sheet with the keyboard shows only its head, and the photo in the editor is
very small. Not tried: fingerprint and face, TalkBack, bubbles and direct targets on OriginOS, filming by holding the camera button, GIFs from the keyboard.

## New in 1.5.5

- **A video call went blind when its screen was left** (reported by the owner). Repeated on the emulator with a page that stands in for Facebook's: as soon as the window is away the
  browser tells the page that it is hidden, and the camera gives it no more pictures (15 in two seconds before, 0 after), although it stays open. Now:
  - The call goes on in a **small window** above everything else, Android's picture-in-picture (`Floating.kt`): with Home, with Back, and with the arrow to the chats. Both pictures are in it, its
    buttons are camera, microphone and hang up. The page keeps its size there and is only drawn smaller (`Stage`), or it would lay itself out anew without the buttons that Glassenger presses.
  - The page of a video call is not told that its window is away (`Sleepless`), so that the other one goes on seeing something even where the phone does not allow small windows.
  - Whoever closes the small window, or turns the screen off, is not filmed any more: the camera rests and comes back with the screen of the call (`CallActivity.seen`).
  - A voice call has no small window, only the bar in Glassenger and its notification, as before. While the small window is there the bar is not.
- **Switches on the notification card stuck** (reported by the owner: "New messages" could be turned on, but not off again). `LiquidToggle` makes its animation once, and that kept asking the first
  `selected` it was given. Where a caller hands over a plain value (`Switch` in `Telling.kt`) a tap therefore always meant the same thing. It now goes by where the knob is, and tells whoever listens now.
- Dark edges behind the words and buttons of a video call: they could not be seen on a bright picture.
- A menu that was closing while another screen came does not show the rest of that when one comes back (`Pop`).
- To try it: `trycall` in the debug app and a video call. The stand-in has the phone's camera and somebody who moves, and its log counts the pictures (`stand: pictures sent …`). `ring` with
  `video` in it for a call that comes in.

Unit tests, and seen on an emulator with Android 16. **Not seen on the real phone yet**: whether OriginOS opens the window by itself, and how Facebook's own page takes it. The log says
"goes on in a small window", or "its screen is away, without a small window, allowed: …".

## New in 1.5.4

- **The list stayed aside** (a mistake of 1.5.3): whoever went back while a chat was still sliding in was left with the list pushed to the left and dimmed. Its place was an `animateFloat` of the
  seekable transition, which is not brought to its end when the transition turns round. It is an `animateFloatAsState` of its own now (`Root.kt`, `aside`). Five quick
  swipes in and out of one chat, with 0.15 to 0.2 s between them, brought it about in 5 of 10 rounds with 1.5.3 and in none of 10 since. To repeat that on an emulator, pin the app first
  (`am task lock <task>`), or the swipes leave it.
- **App icon**: a speech bubble with a bolt, close to Messenger's but drawn for Glassenger, in violet (`#A855F7` to `#6D28D9`) on white. `icon_front.xml`, `icon_ground.xml`, `icon_mono.xml` (for themed
  icons) and `bell.xml` (status bar and notifications) hold the same two shapes. The orb with its ring is gone from there.

## New in 1.5.3

Asked for by the owner after trying 1.5.2 side by side with Messenger. Unit tests, and seen in the debug app on an emulator, apart from what is marked.

- **Call screen** (`CallScreen.kt`): no bar around the buttons, which are 50 dp now with icons of 25 dp as before; the face is smaller and higher, the background brighter.
- **Sound** (`Tones.kt`): one soft chord, struck twice, from the tap until somebody answers. The sound of Facebook's page takes its place where the page has one. **Not known** whether the real
  page has: look for "the page's own ringing came" in the log. The owner has heard it on the real phone and is content (30 December 2026).
- **A call stood twice in the chat**: the connection says how it ended (`call:…`, with its length), and Messenger also sends a card without a length. `Talk.once` leaves out the card. The owner
  confirmed on the real phone that a call stands there once. The limits are a guess: a card may come up to two minutes before the call began or after it ended.
- **Replies** (`Conversation.kt`: `Replied`, `Quoted`, `tucked`): who answered whom above, a pale bubble of full size, and the answer over its lower edge. Also for notes and stories.
- **Opening a chat** (`Root.kt`): `AnimatedContent` began with an empty page of no size, so the chat grew out of the corner. It fills the screen from the beginning now, slides in from the right, and
  the list gives way a little.

Still open: whether everybody can be called (see 1.5.2), no log of 1.5.2 or later has been seen yet.

## New in 1.5.2

- **Outgoing calls work on the owner's phone, but not to everybody at once.** The guess of 1.5.1 was wrong: a call on `web.facebook.com` connected, 3.9 s after the tap, so the address is not the reason,
  and leading the page back to `www` is gone again (Facebook sent it to `web` anyway). In the same log the first call did nothing on Start, with an error of no known kind. Messenger's own page
  of the chat was opened after that and had no call button after 5 s, and the next call worked. Either the page needs the chat loaded once at that address, or it depends on the person: **not known**.
  - So after a Start that does nothing: the page of the chat (`dial`), and if that has no button within 6 s, the page of the call once more with the chat open beneath (`comeBack`). Nothing after that.
  - A complaint of the page right after the first press leads there after 1.2 s instead of a second press (`moaned`).
  - The log now has the page's complaint with every word taken out that is not from a list (`CallPage.masked`), and the labels of buttons made only of such words. **Read these first.**
- **Faster**: in the chat of somebody who was called in the past month the page is opened 1.2 s after the chat, for three minutes (`HeadStart.guess`). Not while saving power.
- **Ringing**: Facebook's page has a sound for it, which Glassenger mutes. `call_page.js` hands the file over (`tune`), and `LineSound.learn` plays it where the call is heard and keeps it for the next call
  (`files/ringback` on the phone, never in this repository). Until there is one, Glassenger's own tune plays. That the real page has such a file is assumed: look for "the page's own ringing came".
- **Call screen** drawn anew after Messenger's: the person's colours all over, the face above the middle, the buttons in one floating bar.
- **Forward to** and **Other chats** use `TallSheet`: a little more than half of the screen, drawn up to nearly all of it, never under the clock.

## New in 1.5.1

Tested with Kotlin tests and by hand in the debug app on an emulator, films slowed down five times. **The calls have not met the real Facebook yet.**

- **Outgoing calls did not begin** on the owner's phone: a 1.5.0 log has five presses of Start, no connection, and an error of no known kind right after the first.
  - Facebook had led the page from `www` to `web.facebook.com`. An incoming call on the same phone stayed on `www` and worked. What the page keeps for encrypted calls belongs
    to one address, so this is the likely reason, **not proven**. Now `CallPage.home` leads it back, once, and the address says `use_www=true` (a parameter of Facebook's own).
  - If Start still does nothing after two presses and no connection was made, `CallBrowser.dial` opens Messenger's own page of the chat and presses its call button. That page opens the
    call by itself, the way that answering already works. Whichever way got through is tried first the next time (`shared_prefs/calls.xml`, `dials`).
  - The log says more: known words of the page's errors (`CallPage.terms`), of its text (`hints`), and how long after the tap each step came. Never the text itself.
- **The page opens with the call menu** (`HeadStart.kt`), not after the choice. Nothing is pressed, and the page gets no microphone, before somebody calls. About two seconds faster on the emulator.
- **Sounds** (`Tones.kt`): two quiet beats while a call is on its way, then a small tune while it rings. Both are Glassenger's own, calculated, not Messenger's.
- **Holding a message or a chat** flashed on letting go, because the page and the lifted copy changed places a frame apart. Both now read one number while drawing (`ui/parts/Lift.kt`).
- **Appearance** uses the bottom bar's glass pill (`Segments` on `LiquidBottomTabs`). It stuttered because a picture of the old screen lay over the moving pill: now the pill comes to rest, then the
  screen fades (`Repainter`). Glass is only redrawn for a state it has read, never for a colour handed to it: see `rememberCardBackdrop`.
- Message text is 16 sp instead of 17 (`Type.message`).
- To try calls without Facebook, `trycall` also knows `eager`, `web` and `lost` (`Stand.kt`).
- Seen in the same log and left alone: from 02:45 to 02:54 the encrypted line ended about every 66 s while the phone was idle, and came back within 2 s. Nothing got lost, but it may cost battery.

## New in 1.5.0

Tested with Go (with the race detector) and Kotlin tests, and by hand in the demo on an emulator. **Nothing of it has met the real Facebook yet.**

- **Late and missing messages** (`lines.go`, `secret.go`, `unread.go`). What was wrong since 1.4.1, seen in a log as "Got replaced stream error":
  - `ConnectedEvent` asked for the encrypted connection twice at once. Two with the same keys: Facebook ends the first, and nothing brought it back. `joining` lets
    only one be made, `reconnectSecret` brings it back after 2 s, 10 s, 30 s, 2 min, 10 min, then every hour. `barred` is for a ban or an outdated client: no more tries.
  - A connection that was cut by a change of network looked alive for more than three minutes. `probe` asks for a sign of life when the app is opened, `ForceReconnect` replaces
    both at once with another network, and `Alarm` in `Stay.kt` looks every nine minutes while the phone sleeps.
  - `isBehind` compared whole seconds with thousandths, so nearly every encrypted chat loaded its backup with every message. See `lacks` and `mayCatchUp`.
  - Holes in the middle of a normal chat after a longer break are remembered (`glassenger_holes`) and filled when the chat is opened (`fillHole`).
  - Where Facebook only announces that something is new (`MessengerOpenWrite`), the list is fetched at once (`announced`). The library waits 3 to 30 s. Its real answer is
    `NativeMailbox`, which needs the session of the native login; Glassenger does not keep that.
- **Speed**: beginning where the last connection ended (`resume`, note `line` in `glassenger_notes`) instead of loading the page, which took about seven seconds; it falls back to the page when
  the kept state is refused, older than a day or silent for 15 s. The encrypted connection no longer waits for the other one. SQLite writes with `synchronous=NORMAL`, except for what is
  delivered only once (`putForGood`, `archive.sure`). Devices of the people in a chat are fetched when it is opened (`warm`). An own message is only pale after 1.5 s.
- **Sending**: waits up to a minute for a connection, sends once more with the same ID when nothing came back, keeps the order of what was typed quickly (`inTurn`), and outlives the page.
- **The log** has a line "pace:" with the times of sending and receiving. Ask for it before looking into "slow".
- **Store**: taken-back messages in normal chats, reactions and edits that an older backup undid, "delete for me" that came undone, archived chats with something new. See `once_test.go`.
- **Calls** (`CallBrowser.kt`, `Pulse.kt`, `CallActivity.kt`, `Ringer.kt`): a new call took the line of the last one, one network error ended a call, a "call back" button in the chat was
  taken for the end of the call, a call back right after a call was dropped, and an update could install itself during a call (`Updates.needed`). A failed call offers "Call again".
- **Groups and new chats** (`core/People.kt`, `ui/People.kt`, `ui/GroupSheets.kt`): the pen on the Chats page, and a group's info page.
- **Search** opens the chat at the message (`GlassengerApp.sought`, `goal` in `Conversation.kt`), and so does a tap on what an answer is about, also far up.
- **Glass** (`GlassBar.kt`): `pane` for menus and sheets, `SmallButton` in rows. Overlays look at `LocalUnder`, popups at `LocalPage`. What is part of a page must never look at that page:
  it would draw itself without end. Scrolling a list from `onSizeChanged` crashes: that is still inside the measuring.
- Small: drafts survive (`drafts.json`), rotating keeps everything, files open, failed media can be sent again, deleting a chat asks once more, portrait videos keep their shape.

## New in 1.4.3

Fixes and UI fluidity pass from real-device testing on 1.4.2 (applying `ibelick/ui-skills` compositor-only motion & crisp surface rules without redesigning layouts):
- **True in-place long-press message lift** (`MessageMenu.kt`, `Conversation.kt`):
  - Passed `HeldMessage(message, bounds, shape, address)` with exact bubble-only bounds (excluding reaction-pill spacing) and already-resolved media address (no `"Opening…"` flash on photos).
  - Kept the underlying message hidden (`hiddenMenuKey`) through the entire lift AND return spring (zero duplicate ghost bubble on dismiss).
  - Deferred all `rise.value` reads into `graphicsLayer`/`offset` lambdas with `derivedStateOf` active gating (zero per-frame recomposition), pinned lifted bubble to exact `(origin.left, origin.top, origin.width)`, clipped elevation shadow to `held.shape`, normalized reaction bar hearts via `colorEmoji()`, and replaced heavy shadows with subtle crisp `0.75.dp` borders + soft elevation (including `HeldChat.kt`).
- **Highest-quality sent & viewed photos** (`engine/details.go`, `engine/files.go`, `engine/outgoing.go`, `ui/Pictures.kt`, `ui/Viewer.kt`):
  - `pictureOfBlob` & `detailsOfBlob` now prefer `PlayableUrl` / `PreviewUrlLarge` over small `PreviewUrl`.
  - `fetchOpen` renews full-res `play` URLs for older stored photos when `about.Play` is empty.
  - Sending raises max dimension to `4096px` at JPEG quality `95` and sets `ImageTransport_Ancillary_HQ_4K` HD flag for large E2EE photos.
  - `Viewer.kt` loads with `Size.ORIGINAL` + `Precision.EXACT`, silently upgrades open-chat photos to full-res `file()` in background (and uses full-res for Save/Share), and defers all hero flight reads into `layout`/`graphicsLayer` lambdas (zero per-frame recomposition).
- **Scroll & layout fluidity** (`Conversation.kt`): removed per-row `animateContentSize` on every `LazyColumn` message footer (replaced with `AnimatedVisibility` on tapped status only).
- **Redrawn composer icons (`Camera`, `Picture`, `Mic`, `MicOff`)** (`Icons.kt`, `Composer.kt`, `PhotoPanel.kt`): replaced outline icons with Apple SF Symbols-style filled glyphs (`PathFillType.EvenOdd` `camera.fill` / `photo.fill` + `mic.fill`), bumped composer icon size to `24.dp`, visually verified via rendered PNG preview.

## New in 1.4.2

Fixes from real-device testing on 1.4.1:
- **Animated GIF / WebP support** (`engine/details.go`, `engine/media.go`, `libs.versions.toml`, `app/build.gradle.kts`, `GlassengerApp.kt`, `core/Model.kt`, `ui/media/Carried.kt`, `ui/media/MediaBubbles.kt`, `Conversation.kt`):
  - Added `coil-gif` (`AnimatedImageDecoder.Factory()`) to the singleton `ImageLoader` so animated `.gif` and `.webp` play natively in `AsyncImage`.
  - Classified `image/gif`, `image/webp`, and `gif-*` attachments as `kindGIF` in both open chats (`details.go`) and E2EE `DocumentMessage`s (`media.go`, preserving `DocLock` -> `whatsmeow.MediaDocument` decryption key).
  - Added `Message.isGif` + inline `GifBubble` so both new GIFs and already-stored `gif-*` `WEBP` file attachments render inline and animate (with muted looping `TextureView` playback for MP4 GIFs, and hiding duplicate filename bubbles).
- **Smooth chat enter/exit & crisp text rendering** (`Root.kt`, `EngineMessenger.kt`, `core/Model.kt`, `Conversation.kt`, `ChatDress.kt`, `ChatGround.kt`, `Motion.kt`, `Type.kt`):
  - Kept `Home` permanently mounted inside `SharedTransitionLayout` (skipping GPU draw via `drawWithContent` while fully covered) and switched `Modifier.flies()` to `sharedElementWithCallerManagedVisibility` so pressing Back never rebuilds `Home` from scratch, and removed `scaleIn`/`scaleOut` over `layerBackdrop` textures (which caused both stutter and fractional-scale text blur).
  - Added a 12-chat in-memory LRU cache (`cachedMessages` / `cachedReaders`) in `EngineMessenger` so reopening chats renders bubbles on frame 0 with zero mid-transition pop-in, and disabled `animateItem` fade-ins on initial load.
  - Removed `PixelCopy` `repaint` on chat theme load (`ChatDress.kt`), removed redundant double `CompositingStrategy.Offscreen` on `ChatGround.kt`, guarded `Repainting` with `try/finally`, added `700` weight to `TextFace` (`Type.kt`), and tightened `Whisper` shadow from `blurRadius = 7f` to `2f`.

## New in 1.4.1

Fixes from real-device testing on 1.4.0:
- **Live message sync across devices** (`engine/secret.go`, `engine/engine.go`, `engine/here.go`, `engine/unread.go`, `engine/answer.go`, `EngineMessenger.kt`, `Conversation.kt`):
  - Reconnects the encrypted `whatsmeow` socket on `CATRefreshError`, transient `ConnectFailure`, `ReconnectedEvent`, foreground resume (`showUp`), and manual refresh (`Refresh`), instead of leaving E2EE disconnected until restart.
  - Handles `DeviceSentMessage` (`DSM.DestinationJID`) fallback in `takeSecret`.
  - Automatically catches up an open chat (`e.reads`) 1.5s after `take()` sees its activity move ahead of stored messages (`isBehind`), plus triggers `seen()` on `ON_RESUME` in `Conversation.kt`.
  - Changed `EngineMessenger.messages()` / `readers()` burst joining to emit immediately then sleep 60ms (`transform`) instead of delaying every first emission.
- **Red heart reactions** (`engine/react.go`, `Reactions.kt`, `Reacted.kt`): normalized bare `\u2764` / `\u2665` to `\u2764\uFE0F` (`❤️`) in Go storage/aggregation and Kotlin `colorEmoji()` so Messenger hearts never render as black monochrome glyphs.
- **Clean reaction popups** (`Reactions.kt`): removed the clipped drop shadow on `WhoReacted` and `ReactionBar`, replacing it with a subtle `0.75.dp` rule border.
- **Centered voice message bubble** (`VoiceBubble.kt`, `Icons.kt`): aligned play button, waveform bars, and duration text cleanly on one centered horizontal axis with concentric padding and optically centered Play triangle.
- **Composer icons & spacing** (`Icons.kt`, `Composer.kt`, `PhotoPanel.kt`): redrew `Icons.Camera`, `Icons.Mic`, and `Icons.MicOff` to match `Icons.Picture`'s clean rounded-outline weight; grouped Camera + Picture closer together (`2.dp` gap) with wider breathing room (`14.dp`) before the text field.
- **Smooth hero photo viewer** (`Viewer.kt`, `Root.kt`, `Conversation.kt`, `InfoPage.kt`):
  - Stopped photo taps from toggling `timeShown` (which shifted the bubble mid-flight and caused dismiss to snap).
  - Measured exact `Photo` frame bounds (`photoBounds`) and hid the underlying thumbnail (`LocalOpenPhotoKey`) while flying.
  - Rebuilt `PhotoGalleryViewer` with a dedicated rect-to-rect morphing hero frame (`origin` ↔ fitted full-screen rect, morphing corner radius `20dp -> 0dp -> 20dp`) that seamlessly absorbs vertical drag-to-dismiss into the return spring.
- **OriginOS / vivo overlay & lock-screen settings** (`Pages.kt`, `Telling.kt`): `Step.OVERLAY` on vivo tries `ACTION_MANAGE_OVERLAY_PERMISSION` without `package:` first (standard Display over other apps list) and clarifies vivo's Floating window wording; tapping a completed `Step.CALLS` on vivo opens App Info so lock-screen / background pop-up switches are one tap away.

## New in 1.4.0

Passes Go race tests (`go test -race .`), Kotlin unit tests (`:app:testDebugUnitTest`), and release/demo builds. Not yet verified on a real account on phone.

### Phase 1 — Engine fixes
- **Reply photo preview metadata** (`engine/store.go`, `engine/apply.go`, `engine/media.go`, `engine/history.go`, `engine/reply_test.go`):
  - Added `reply_url` column in `glassenger_messages`, plus `ReplyURL` and `ReplyKind` JSON fields on exported `Message`.
  - Joined `rm.url` / `rm.kind` in `said()` with fallback to `m.reply_url` (for replies whose parent message isn't stored yet), rewriting detour/expired URLs to `glassenger:<replyId>` or `glassenger:<id>#reply`.
  - Extended `Engine.Media` and `renewed` to handle the `#reply` suffix cleanly alongside `#story`.
  - Fixed `fromArchive()` in `engine/history.go` to preserve `ReplyID` from `Metadata.QuotedMessage.StanzaID`.
- **Catch up missing messages on chat open** (`engine/unread.go`, `engine/history.go`, `engine/engine.go`):
  - Added `catchUp(chat)` triggered from `Engine.Seen(chat)` (throttled to 45s unless `activity > newest`).
  - Open chats call `CreateThreadTask{SyncGroup: 1}` once to pull the latest messages.
  - Encrypted chats (when backup is open) call `recentSecret()` to fetch/upsert the latest 25 messages without overwriting an existing older `archive_to` / `archive_end` cursor.
  - Community chats continue using `nowReading` -> `openCommunity`.
- **Group member avatar refresh** (`engine/history.go`):
  - `NoPicture` now also emits `messages` for the currently open chat (`e.reads`) so newly fetched member avatars show immediately in the conversation.

### Phase 2 — Chat UI fixes + smooth IME popup
- **Typing indicator** (`Conversation.kt`): avatar + 3-dot bubble only (removed sender name label above it in groups).
- **Group sender name & avatar alignment** (`Conversation.kt`):
  - Sender name uses plain `Whisper` text (readable drop shadow on busy backgrounds, no pill background).
  - Moved `Heads`, failed warning, and tap status (`Sent` / `Seen` / `Seen by ...`) into a footer below the avatar+bubble `Row`, so group avatars always bottom-align with their bubble.
  - Tapping a message now shows the timestamp centered above the bubble row.
- **Reply photo previews** (`core/Model.kt`, `Conversation.kt`, `Composer.kt`, `debug/MakeMessenger.kt`):
  - Added `replyUrl` and `replyKind` to `Message`; renders a rounded `58×74dp` thumbnail above replied-to photo bubbles (hiding redundant `"Photo"` text when no caption) and a `34dp` thumbnail inside the composer reply banner.
- **Lifted-message long-press menu** (`MessageMenu.kt`, `Conversation.kt`):
  - Extracted `MessageBubbleContent`; long-press hides the original bubble (`alpha = 0`), lifts the real bubble (with `InBubble {}` theme colors) from its `boundsInRoot()` with spring motion, and floats reactions above and action bar below it.
- **Eliminated IME popup stutter** (`Conversation.kt`, plus separate `keyboardios` commit `ebed1f0`):
  - Replaced `.above(lift)` constraint shrinking on `LazyColumn` and `Composer` with placement-only `Modifier.offset { IntOffset(0, -extraLift()) }`, avoiding per-frame bubble re-measure/recomposition while the keyboard animates.
  - In `keyboardios` (`KeyboardService.java`): reused the keyboard view in place, cached window blur/outline state, dropped duplicate `applyWindowTheme()` / `refreshStrip()` calls in `onStartInputView()`, and hid Android 15+ `captionBar` once per window session.

### Phase 3 — Call fixes & UI polish
- **Camera-off button fix** (`CallPage.kt`, `call_page.js`, `call_video.js`, `CallActivity.kt`, `CallScreen.kt`):
  - Broadened EN/VI regexes for `CAMERA_ON` / `CAMERA_OFF`.
  - `call_video.js`: `glassengerVideo.allow(false)` immediately disables the track and stops the hardware camera after 450 ms if Facebook's DOM button did not stop it; `glassengerVideo.allow(true)` re-enables or re-opens the track cleanly; exposed `glassengerVideo.active()`.
  - Added optimistic `cameraPending` state in `CallActivity` so tapping Camera responds immediately even while Facebook's button label lags.
- **3D flip & double-tap in video calls** (`call_video.js`, `CallScreen.kt`):
  - Added perspective `rotateY` flip transition on `mine` preview + double-tap on self-preview / full viewfinder to flip cameras + 180° spring spin on the top-right flip icon.
- **Calm call backdrop** (`CallScreen.kt`):
  - Replaced the bright radial gradient glow with a deep dark ground (`#0A0B0E`) + heavily blurred caller photo + smooth vertical dark scrim.
- **Lock-screen & overlay permissions** (`AndroidManifest.xml`, `FullScreenCalls.kt`, `Ringer.kt`, `Tell.kt`, `Channels.kt`, `Pages.kt`, `Telling.kt`):
  - Added `SYSTEM_ALERT_WINDOW`, `showWhenLocked`, and `turnScreenOn` on `CallActivity`.
  - Added `Step.OVERLAY` to notification setup so users can grant "Display over other apps", plus OriginOS/vendor note on `Step.CALLS` for Display on lock screen & Background pop-up.
  - When overlay permission is granted and the phone is locked or in background, `Ringer` wakes the screen briefly and launches `CallActivity` directly alongside the `CallStyle` full-screen notification.

### Phase 4 — In-app multi-lens camera
- **Dependencies** (`gradle/libs.versions.toml`, `app/build.gradle.kts`, `AndroidManifest.xml`, `res/xml/file_paths.xml`):
  - Added CameraX `1.7.0` (`camera-core`, `camera-camera2`, `camera-lifecycle`, `camera-view`, `camera-extensions`).
  - Added `FileProvider` (`${applicationId}.files`) for stock system camera capture fallback.
- **In-app camera UI** (`CameraSheet.kt`, `Composer.kt`, `Conversation.kt`, `Icons.kt`):
  - Discovers physical rear camera focal lengths via `Camera2CameraInfo` / `CameraManager` and exposes deduplicated optical lens pills (e.g. `0.5×`/`0.6×`, `1×`, `2×`, tele) within `[minZoomRatio..maxZoomRatio]`.
  - Uses `CAPTURE_MODE_MAXIMIZE_QUALITY` + high-quality `Camera2Interop` ISP hints (`EDGE_MODE_HIGH_QUALITY`, `NOISE_REDUCTION_MODE_HIGH_QUALITY`, `COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY`) on `Standard`, plus a toggleable mode pill for vendor CameraX Extensions (`Auto`, `HDR`, `Night`) when available.
  - Includes a `System` button launching the device's stock camera app directly via `TakePicture`.
  - Supports 3D perspective `rotateY` flip transition (double-tap viewfinder or tap flip button), pinch-to-zoom, animated lens transitions, tap-to-focus ring, flash (`Auto` / `On` / `Off`), and instant review (`Retake` / `Add` / `Send`).
  - Added `Camera`, `Flash`, and `FlashOff` icons and a camera button beside `PictureButton` in `Composer.kt`.

### Phase 5a — Liquid Glass Segments & root-overlay photo viewer
- **Liquid Glass `Segments`** (`ui/parts/Motion.kt`):
  - Rebuilt with `rememberLayerBackdrop()`, `DampedDragAnimation`, and `drawBackdrop` lens refraction modeled after `LiquidBottomTabs.kt` (tap or drag smoothly across segments, press swell + velocity squash, keeps `selectableGroup()` / `Role.RadioButton` accessibility).
- **Root-overlay hero photo viewer** (`Viewer.kt`, `Root.kt`, `Conversation.kt`, `InfoPage.kt`):
  - Replaced `Dialog` with a root-level overlay hosted in `Root.kt` via `LocalGallery`.
  - Animates from/to the tapped bubble or thumbnail `boundsInRoot()` (`Gallery.origin`).
  - Added vertical drag-to-dismiss when zoomed out (translates photo, scales `1f -> 0.82f`, fades scrim, dismisses past `110dp` or `|velocity| > 900`, otherwise springs back) without interfering with `HorizontalPager`.

### Phase 5b — Chat management, requests, typing, search (`work/manage` merged & wired)
- **Engine (`work/manage` merged & reconciled)** (`manage.go`, `people.go`, `requests.go`, `search.go`, `typing.go`, `store.go`, `info.go`, `send.go`, `unread.go`, `telling.go`, `secret.go`):
  - Integrated message requests/spam/archived lists (`Aside`, `FetchAside`, `Accept`), archive/unarchive (`Archive`), delete chat with `glassenger_gone` tombstone (`DeleteChat`), mark unread (`Unread` raising both `unread_mark` and `news` for 1.3.0 compatibility, cleared cleanly by `unmark`/`Seen`), block (`Block`), leave group (`Leave`), typing broadcast (`Types`), and accent-insensitive message search (`Search`).
  - Rebuilt `app/libs/engine.aar` with all Go race tests passing.
- **UI wiring** (`Model.kt`, `ChatLook.kt`, `EngineMessenger.kt`, `debug/MakeMessenger.kt`, `Conversation.kt`, `HeldChat.kt`, `ChatsPage.kt`, `Home.kt`, `InfoPage.kt`, `Icons.kt`):
  - Live outgoing typing indicator from `Conversation.kt` composer (`sendTyping` throttled 4s, cleared on empty/dispose).
  - `HeldChat`: added Unread, Archive/Unarchive, and Delete tiles in tidy wrapped rows.
  - `ChatsPage`: added `"Archived & Requests"` sheet (`AsideSheet`) with Requests / Archived / Spam tabs and Accept / Unarchive actions.
  - `SearchPage`: added debounced full-text message search below chat results.
  - `InfoPage`: added Block/Unblock (1:1) and Leave group (groups) with confirmation sheet.

### Phase 5c — Media UI + Shared clock & burst joining
- **Shared clock & burst joining** (`ui/parts/Presence.kt`, `data/EngineMessenger.kt`):
  - Replaced per-row `produceState` timers in `rememberNow()` with one shared `StateFlow<Long>` (`SharingStarted.WhileSubscribed(1_000)`).
  - Added `delay(60)` burst-coalescing to `messages()` and `readers()` flows in `EngineMessenger`.
- **Voice recorder, video/file/GIF sending, video player, Save & Share** (`ui/media/VoiceRecorder.kt`, `ui/media/MediaBubbles.kt`, `ui/media/ShareSave.kt`, `ui/media/Carried.kt`, `ui/Pictures.kt`, `ui/PhotoPanel.kt`, `ui/Composer.kt`, `ui/Viewer.kt`, `ui/Conversation.kt`, `core/Model.kt`, `debug/MakeMessenger.kt`):
  - Added `VoiceRecorder` (AAC `.m4a` + live waveform) wired to the Mic button in `Composer.kt`.
  - Added `Video` and `File` pickers in `PhotoPanel.kt` + `sendPickedMedia` (GIF, video with poster/metadata, and files with `mostBytes` validation).
  - Added `VideoBubble` + full-screen `VideoPlayerOverlay` and `FileBubble` + `openDownloadedFile` (via `FileProvider`, blocking executable files via `Measure.runs()`).
  - Added `saveMediaToDevice` and `shareMedia` wired to Save & Share buttons in `Viewer.kt` and `VideoPlayerOverlay`.

## New in 1.3.0

Seven areas were begun at once and stopped halfway. What is listed here is merged, passes the tests of both sides and was seen in the made-up
chats, unless it says otherwise. **None of it has met the real Facebook yet.**

- **Calls** (`Opener.kt`, `res/raw/call_page.js`): the button to start was pressed once, maybe before the page's scripts had it, and never
  again. Now it waits until the button works, presses up to five times (script and real touch in turn), never once a connection stands,
  and gives up with a sentence. While it hangs, the log says which known buttons, questions, connections and microphone answers there are.
  Glassenger rings and vibrates itself (`RingSound.kt`), has the tones of a call (`Tones.kt`), and a bar leads back to a running one (`CallBar.kt`).
  To try it without Facebook: a file `trycall` in the files folder of the debug or demo app with `late`, `off`, `finger`, `question`, `deaf`,
  `silent` or `slow` in it (`Stand.kt`), then call from an encrypted chat. That the lost press was the reason is likely, not proven.
- **Unsending** (`changes.go`): only the author's counts, in the backup too, also when it comes before the message.
- **Answers to notes and stories** (`stories.go`): the words, and above them what they answer, with the picture of a story. Old ones are read
  again once. Whether an open chat gives the words of the note is a guess: look for "A card:" in the log.
- **Unread** (`unread.go`): a chat is unread when `news` > `read_to`, and only live messages of others or Facebook's own mark raise `news`.
  Whatever comes out of the past is stored with `Past: true`. Chats that seemed unread for more than 7 days were marked read once, on the phone only.
- **Active status** (`here.go`): looks once a minute, on opening and on refresh, and hangs up in between. Nothing while nobody looks.
- **Themes** (`themes.go`, `Dress.kt`, `ChatDress.kt`, `ThemePicker.kt`): Messenger's own, by `ThemeFbid`; choosing one changes it for everybody
  in the chat. The made-up ones are gone. Look for "themes: told for" and "last themes:" in the log. If the list is refused, its doc ID
  24474714052117636 may be old; 27551405017886475 was seen too. Asking for encrypted chats in sync group 95 and setting themes in communities (104) are
  weakly sourced. Contents of bubbles belong inside `InBubble {}`, or they can't be read on some themes.
- **The heart** (`Hearts.kt`, `Reacted.kt`): one, which flies from the finger into the pill.
- **Notifications** (`Bell.kt`, `Channels.kt`, `Chime.kt`, `Tell.kt`, `Telling.kt`): a new channel with sound, vibration and lock screen, conversations,
  own sound where the phone stays silent, reactions to own messages, names only if wanted, a banner while Glassenger is open, and a page that
  leads through the settings with a test. vivo and others have switches of their own that no app can flip or read.
- **Voice messages play** (`ui/media`, `files.go`). Winding by finger, the earpiece and pausing for a call were not tried.
- `app/src/release` was left out of the repository by `.gitignore`, so nobody else could build a release. It is in now.

## New in 1.2.0

Tested with Go and Kotlin tests and by hand in the demo. Not confirmed on a real account yet.

- **Staying logged in** (`redirect.go`): Go drops the cookies when Facebook leads from `www.` to `web.facebook.com`, as it does on
  Vietnamese mobile networks. That looked like a logout. They are kept now, after mautrix-meta's own checks for login and checkpoint.
- **Sending** (`send.go`): waits up to 12 seconds for a connection that is just waking up. Community chats use sync group 104.
- **Replies, mentions, editing, unsending, deleting for oneself, forwarding, who is typing** (`actions.go`, `MessageMenu.kt`,
  `Mentions.kt`): double tap for a heart, long press for the menu, swipe inwards to reply, `@` for people.
  - Editing is for 15 minutes, as in Messenger. In an encrypted chat no server refuses a later edit, so Glassenger has to (`editWindow`).
  - The words of an edit have a field of their own (`rewriting` in `Conversation.kt`), apart from the draft.
  - An edit that comes in for an encrypted message only counts if it is from the one who wrote it (`takeSecret`).
  - With several pictures, the first one carries the reply.
- **Notifications** (`Stay.kt`, `Bell.kt`, `Steady.kt`): the connection is watched all the time and begun anew after Doze or another
  network, less and less often, and never after Facebook refused.
- **Calls** (`CallPage.kt`, `CallBrowser.kt`): Vietnamese labels, cookies for `www.` and `web.facebook.com`.
- **Photos** (`Viewer.kt`): swipe between all photos of a chat, from the chat and from its info page.
- **Looks** (`Tint.kt`, `ChatLook.kt`, `InfoPage.kt`): the colour that a chat has in Messenger comes first, and eight themes of
  colour and background. Light skin tone by default, which can be changed below the emoji.
