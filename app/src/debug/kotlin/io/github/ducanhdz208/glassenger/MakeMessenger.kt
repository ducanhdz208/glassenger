package io.github.ducanhdz208.glassenger

import kotlinx.coroutines.flow.combine
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import io.github.ducanhdz208.glassenger.core.Account
import io.github.ducanhdz208.glassenger.core.AccountBook
import io.github.ducanhdz208.glassenger.core.Carrier
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.ChatInfo
import io.github.ducanhdz208.glassenger.core.Fetched
import io.github.ducanhdz208.glassenger.core.Finding
import io.github.ducanhdz208.glassenger.core.Found
import io.github.ducanhdz208.glassenger.core.Friend
import io.github.ducanhdz208.glassenger.core.Finds
import io.github.ducanhdz208.glassenger.core.Further
import io.github.ducanhdz208.glassenger.core.Sieve
import io.github.ducanhdz208.glassenger.core.Ballot
import io.github.ducanhdz208.glassenger.core.Link
import io.github.ducanhdz208.glassenger.core.Lot
import io.github.ducanhdz208.glassenger.core.Option
import io.github.ducanhdz208.glassenger.core.Pack
import io.github.ducanhdz208.glassenger.core.Picked
import io.github.ducanhdz208.glassenger.core.Shared
import io.github.ducanhdz208.glassenger.core.Timers
import io.github.ducanhdz208.glassenger.core.Made
import io.github.ducanhdz208.glassenger.core.Me
import io.github.ducanhdz208.glassenger.core.Member
import io.github.ducanhdz208.glassenger.core.Mention
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.MessageHit
import io.github.ducanhdz208.glassenger.core.Messenger
import io.github.ducanhdz208.glassenger.core.People
import io.github.ducanhdz208.glassenger.core.Reacted
import io.github.ducanhdz208.glassenger.core.MessengerTheme
import io.github.ducanhdz208.glassenger.core.Piece
import io.github.ducanhdz208.glassenger.core.Reaction
import io.github.ducanhdz208.glassenger.core.Reader
import io.github.ducanhdz208.glassenger.core.Typist
import io.github.ducanhdz208.glassenger.core.Unlocked
import io.github.ducanhdz208.glassenger.core.search
import io.github.ducanhdz208.glassenger.data.EngineMessenger
import io.github.ducanhdz208.glassenger.ui.withMine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.io.File

/**
 * `adb shell run-as` can't reach a shrunk build, so the choice is made by a file that adb may write:
 * Android/data/<app>/files/real. With it the app uses the real engine, without it made-up people.
 */
fun makeMessenger(context: Context, scope: CoroutineScope, account: String): Messenger =
    File(context.getExternalFilesDir(null), "real").let { real ->
        if (!real.exists()) Pretend(context, account, drawPage(context), scope, drawViews(context), File(real.parentFile, "write"), makeThemes(context)).also {
            // With a file of the name "ring" somebody calls after a while, with the camera if "video" is in it.
            if (account.isEmpty()) io.github.ducanhdz208.glassenger.call.listenForTries(context)
            val ring = File(real.parentFile, "ring")
            if (account.isEmpty() && ring.exists()) scope.launch {
                delay(6_000)
                context.glassenger.ringer.told(account, if ("video" in ring.readText()) "ring video" else "ring voice", "100200300 ${System.currentTimeMillis()} ring")
            }
        }
        // What the file holds is taken for the cookies of a login, for trying out how a wrong one is answered.
        else EngineMessenger(context, scope, account).also { messenger -> real.readText().trim().takeIf { it.isNotEmpty() }?.let(messenger::login) }
    }

fun firstAccounts() = AccountBook(listOf(Account(), Account("-2")))

/** A long picture with lines on it, as somebody would photograph a sheet of paper. */
private fun drawPage(context: Context): String {
    val file = File(context.cacheDir, "page.png")
    if (!file.exists()) {
        val page = Bitmap.createBitmap(540, 900, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(page).apply { drawColor(Color.WHITE) }
        val ink = Paint().apply { color = Color.DKGRAY }
        repeat(24) { canvas.drawRect(50f, 60f + it * 34, if (it % 5 == 4) 260f else 490f, 70f + it * 34, ink) }
        file.outputStream().use { page.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    return "file://${file.path}"
}

/** Invented people and messages. Nothing here is real, and nothing goes over the network. */
private class Pretend(
    private val context: Context, private val account: String, private val page: String, private val scope: CoroutineScope, private val views: List<String>, private val write: File,
    private val drawn: List<MessengerTheme>, private val further: MadeFurther = MadeFurther(account),
) : Messenger, Further by further {
    private val now = System.currentTimeMillis()
    private val minute = 60_000L
    private val faces = MakeFaces(context)

    override val loggedIn = MutableStateFlow<Boolean?>(true)
    override val me = MutableStateFlow(if (account.isEmpty()) Me("11", "Main Account", faces.of("Main")) else Me("29", "Second Account"))
    override val link = MutableStateFlow(Link(Link.ONLINE, encrypted = true, history = Link.LOCKED))
    override val chats = MutableStateFlow<List<Chat>?>(null)
    private val said = MutableStateFlow<Map<String, List<Message>>>(emptyMap())

    init {
        val names = listOf(
            "Mia Parker" to "wait look at this 😂", "CS study group" to "who has the notes from Friday", "Lily Turner" to "here!", "Dad" to "Call me when you are home",
            "Tom Lewis" to "ok", "Weekend trip" to "I booked the bus", "Hannah Ward" to "thank you so much", "Anna Newman" to "see you there", "Kevin Dunn" to "haha no way",
            "Nora" to "good night", "Badminton" to "court 3 at six", "Felix Howard" to "sent you the file", "Tina Brooks" to "sure", "Grandma" to "❤️",
            "Max Dawson" to "next week then", "Old class" to "ten years already", "Yvonne" to "yes", "Ben" to "👍", "Dentist" to "Your appointment is confirmed", "Sam" to "later",
        ).let { all -> if (account.isEmpty()) all else all.reversed().take(7) }
        val groups = listOf("CS study group", "Weekend trip", "Badminton", "Old class")
        val list = names.mapIndexed { index, (name, words) ->
            Chat(
                "${100200300L + index * 7717L}", name, snippet = words, activity = now - (index * index * 11L + 2) * minute, unread = index in listOf(0, 1),
                close = if (index in listOf(3, 6, 8, 2, 4, 9)) 30.0 - index else 1.0,
                encrypted = index % 3 != 1, group = name in groups, mine = index % 4 == 2, mark = listOf("seen", "delivered", "sent", "failed").getOrElse(index / 4) { "seen" }.takeIf { index % 4 == 2 }.orEmpty(),
                timer = if (index == 3) 86_400 else 0, muted = index in listOf(5, 10), pinned = index == 0,
                sender = if (name in groups) "Lily" else "",
                themeColor = if (index == 2) 0xFFE8A33D else 0, // as if somebody had chosen it in Messenger, and nobody could tell more about it
                theme = when (index) { 0 -> "9001"; 1 -> "9003"; 2 -> "9999"; 4 -> "9011"; 5 -> "9012"; 6 -> "9002"; 8 -> "9090"; else -> "" },
                seen = when (index) { 0 -> now + 10 * minute; 2 -> now - 12 * minute; 1, 4 -> now + 10 * minute; 6 -> now - 180 * minute; else -> 0 },
                // Dead addresses, as Facebook gives them: the spare one, or the faces, have to step in.
                picture = if (index in listOf(2, 3, 5)) "http://127.0.0.1:9/dead" else if (name in groups) "" else faces.of(name), spare = if (index in listOf(2, 3)) faces.of(name) else "",
                faces = if (name in groups && name != "Old class") listOf(faces.of("Lily"), faces.of("Tom")) else emptyList(),
            )
        }
        chats.value = MakeTalk.chats(list)
        said.value = MakeTalk.said(list.associate { it.id to (if (it.group) group(it) else pair(it)) }, list, page)
            .mapValues { (_, all) -> all.map { if (it.mine || it.face.isNotEmpty() || it.sender.isEmpty()) it else it.copy(face = faces.of(it.sender)) } }
        if (account.isEmpty()) listen()
    }

    private fun pair(chat: Chat): List<Message> {
        val who = chat.short
        var number = 0
        fun say(ago: Long, mine: Boolean, text: String, kind: String = Message.TEXT) =
            Message("${chat.id}-${number++}", if (mine) "Me" else who, if (mine) "me" else chat.id, "", mine, chat.activity - ago * minute, kind, text)
        val long = (0 until 240).map { say(60L * 24 * 6 + (240 - it) * 7, it % 3 == 0, "An older line, number ${it + 1}, that is only here so that there is something to scroll through") }
        return long + listOf(
            say(1600, false, "did you finish the lab?"), say(1597, true, "almost"), say(1596, true, "question 4 makes no sense to me"),
            say(1590, false, "same, I just guessed and moved on"), say(1589, false, "the notes are at https://example.com/notes"),
            say(212, true, "you free tonight?"), say(208, false, "yeah, 8?"), say(207, true, "perfect. same place as last time, or somewhere closer to you?"),
            say(205, false, "closer to me 🙏"), say(204, false, "", Message.VOICE).copy(id = "${chat.id}-voice-7", duration = 7_000, wave = "02468acegikmnoqsuvutsrqomkigeca86420468acegikmoqsuvsqomkige"),
            say(204, false, "", Message.VOICE).copy(id = "${chat.id}-voice-3", duration = 3_000), say(203, true, "", Message.VOICE).copy(id = "${chat.id}-voice-12", duration = 12_000),
            say(204, false, "Missed voice call", Message.CALL), say(204, false, "Ten quiet places to study\nexample.com", Message.LINK).copy(link = "https://example.com/places"),
            Message("${chat.id}-s", who, chat.id, "", false, chat.activity - 204 * minute, Message.PHOTO, url = "glassenger:s", width = 540, height = 900), say(203, true, "😂😂"),
            say(150, false, "where is that?").copy(about = "story", thumb = page, link = "https://example.com/story"), say(149, true, "😍").copy(about = "story"),
            say(149, false, "Quiet Library\n12 Example Street", Message.PLACE).copy(link = "https://www.google.com/maps/search/?api=1&query=21.028500,105.854200"),
            say(149, false, "Example Person\n+1 (555) 010-0199", Message.CONTACT).copy(link = "tel:+15550100199"), say(149, false, "or write to someone@example.com, or call 0555 010 199").copy(edited = true),
            say(148, true, "no way", Message.TEXT).copy(forwarded = true), say(148, true, "👍").copy(big = 3),
            say(148, false, "I still think about this one").copy(replyId = "${chat.id}-4", replySender = "you", replyText = "An older line, number 5, that is only here so that there is something to scroll through"),
            say(148, false, "good luck!").copy(about = "note", quote = "exam week 😭"), say(147, true, "you can do it").copy(about = "note", quote = "one more page"),
        ) + (if (chat.name == "Tom Lewis") toTouch(chat, views) else emptyList()) + say(0, false, chat.snippet)
    }

    private fun group(chat: Chat): List<Message> {
        val lines = listOf(
            "Lily" to "morning everybody", "Tom" to "too early", "Tom" to "=)))", "Me" to "it is eleven", "Lily" to "exam room is B204", "Lily" to "bring your card",
            "Kevin" to "thanks!", "Me" to "what is on it?", "Me" to "I only know that chapter three is hard and that we need the formulas from the last sheet",
        )
        return lines.mapIndexed { index, (who, text) -> Message("${chat.id}-$index", who, "$who!", "", who == "Me", chat.activity - (90 - index * 7) * minute, text = text) } +
            Message("${chat.id}-i", "Lily", "Lily!", "", false, chat.activity - 88 * minute, Message.INFO, "Lily named the group ${chat.name}") +
            Message("${chat.id}-p", "Tom", "Tom!", "", false, chat.activity - 8 * minute, Message.PHOTO, url = page, width = 540, height = 900) +
            Message("${chat.id}-rp", "Mia", "Mia!", "", false, chat.activity - 7 * minute - 30_000, text = "wait look at this", replyId = "${chat.id}-p", replySender = "Tom", replyText = Message.PHOTO, replyUrl = page, replyKind = Message.PHOTO) +
            Message("${chat.id}-q", "Tom", "Tom!", "", false, chat.activity - 7 * minute, text = "question 3", reactions = listOf(Reaction("😆", 2, who = "Lily, Kevin"), Reaction("❤️", who = "Mia"))) +
            // Looked at once, one still unopened, and somebody who is named twice over.
            Message("${chat.id}-once", "Mia", "Mia!", "", false, chat.activity - 6 * minute - 50_000, Message.PHOTO, once = Message.ONCE_NEW) +
            Message("${chat.id}-seen", "Me", "me", "", true, chat.activity - 6 * minute - 40_000, Message.VIDEO, once = Message.ONCE_SEEN) +
            Message("${chat.id}-shot", "Mia", "Mia!", "", false, chat.activity - 6 * minute - 30_000, Message.INFO, "Mia took a screenshot") +
            Message("${chat.id}-named", "Lily", "Lily!", "", false, chat.activity - 6 * minute - 20_000, text = "@Mia Parker and @Me, ask @everyone", named = true,
                mentions = listOf(Mention("11", "Mia Parker"), Mention("me", "Me"), Mention("0", "everyone", everyone = true))) +
            (0 until 5).map { Message("${chat.id}-album#$it".removeSuffix("#0"), "Kevin", "Kevin!", "", false, chat.activity - 6 * minute, Message.PHOTO, url = views[it % views.size], width = if (it % 2 == 0) 900 else 540, height = if (it % 2 == 0) 600 else 900) } +
            Message("${chat.id}-poll", "Lily", "Lily!", "", false, chat.activity - 5 * minute, Message.POLL, "Where do we meet?", poll = "70", ballot = Ballot(listOf(
                Option("1", "The library", 2, who = listOf("Lily", "Kevin"), faces = listOf(faces.of("Lily"), faces.of("Kevin"))), Option("2", "The café around the corner, the one with the green door", 1, who = listOf("Tom"), faces = listOf(faces.of("Tom"))), Option("3", "At mine"),
            ))) +
            films(chat) +
            Message("${chat.id}-back", "Kevin", "Kevin!", "", false, chat.activity - 2 * minute, text = "bring snacks", replyId = "${chat.id}-7", replySender = "you", replyText = "what is on it?") +
            Message("${chat.id}-l", "Kevin", "Kevin!", "", false, chat.activity, text = chat.snippet)
    }

    /** Videos that somebody has put into the files folder: film-1.mp4, film-2.mp4 and so on. */
    private fun films(chat: Chat): List<Message> = (1..3).mapNotNull { number ->
        val film = File(write.parentFile, "film-$number.mp4").takeIf { it.exists() } ?: return@mapNotNull null
        android.media.MediaMetadataRetriever().use { asked ->
            asked.setDataSource(film.path)
            val still = asked.getFrameAtTime(0) ?: return@mapNotNull null
            val picture = File(context.cacheDir, "film-$number.jpg").also { file -> file.outputStream().use { still.compress(Bitmap.CompressFormat.JPEG, 85, it) } }
            val length = asked.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            Message("${chat.id}-film$number", "Lily", "Lily!", "", false, chat.activity - 4 * minute + number, Message.VIDEO, url = "file://${picture.path}", width = still.width, height = still.height, duration = length, mime = "video/mp4", name = film.name)
        }
    }

    override val friends = MutableStateFlow(
        listOf(Friend("11", "Main Account", faces.of("Main"), me = true, usual = "PUBLIC")) + listOf(
            Triple(0, "exam week 😭", 40), Triple(4, "who wants to play badminton tonight?", 200), Triple(6, "🎵 Rainy day", 3),
        ).map { (index, note, minutes) -> Friend("${100200300L + index * 7717L}", note = note, noteAt = now - minutes * minute, answers = index != 6) } +
            listOf("Logan", "Thea Vaughn", "Quinn", "Hailey York", "Brian", "Daisy").mapIndexed { index, name ->
                Friend("${900 + index}", name, faces.of(name), seen = if (index < 3) now - (index * 9 + 4) * minute else 0, note = if (index == 1) "coffee?" else "", noteAt = now - 9 * minute)
            },
    )

    /** "fail" shows what happens when Facebook refuses. */
    override suspend fun setNote(text: String, audience: String): String? {
        delay(700)
        if (text == "fail") return "The note could not be shared"
        friends.update { list -> list.map { if (it.me) it.copy(note = text, noteAt = System.currentTimeMillis(), audience = audience.ifEmpty { it.usual }) else it } }
        return null
    }

    override suspend fun answerNote(person: String, text: String, reaction: Boolean): String? {
        delay(500)
        if (text == "fail") return "That was not sent"
        val message = Message("new-${System.nanoTime()}", "Me", "me", "", true, System.currentTimeMillis(), text = text, quote = friends.value.first { it.id == person }.note, about = "note")
        said.update { it + (person to it[person].orEmpty() + message) }
        return null
    }

    override suspend fun refresh(): String? {
        delay(1500)
        return null
    }

    override fun messages(chat: String, limit: Int): Flow<List<Message>> = said.map { it[chat].orEmpty().takeLast(limit) }
    override fun readers(chat: String): Flow<List<Reader>> = said.map { all ->
        val list = all[chat].orEmpty()
        val last = list.lastOrNull()?.ts ?: 0
        if (chats.value.orEmpty().any { it.id == chat && it.group }) {
            listOf(Reader("Lily!", "Lily", faces.of("Lily"), last, last), Reader("Mia!", "Mia", faces.of("Mia"), last, last), Reader("Kevin!", "Kevin", faces.of("Kevin"), last, last), Reader("Tom!", "Tom", faces.of("Tom"), list.lastOrNull { it.from == "Tom!" }?.ts ?: 0, last))
        } else {
            // What was said a moment ago has arrived and is not read yet.
            val read = list.lastOrNull { !it.mine || System.currentTimeMillis() - it.ts > 20_000 }?.ts ?: 0
            listOf(Reader(chat, "They", "", read, last))
        }
    }

    override val typing = MutableStateFlow(setOf("${100200300L + 3 * 7717L}", "${100200300L + 5 * 7717L}"))
    override val typists = MutableStateFlow(
        mapOf(
            "${100200300L + 3 * 7717L}" to listOf(Typist("${100200300L + 3 * 7717L}", "Dad", "")),
            "${100200300L + 5 * 7717L}" to listOf(Typist("Lily!", "Lily", faces.of("Lily"), recording = true), Typist("Mia!", "Mia", faces.of("Mia"), recording = true)),
        ),
    )

    /** What is looked at once is the same page every time, and then it is over. */
    override suspend fun openOnce(chat: String, message: String): Fetched {
        delay(600)
        return Fetched(page.removePrefix("file://"))
    }

    override suspend fun closeOnce(chat: String, message: String) =
        said.update { all -> all + (chat to all[chat].orEmpty().map { if (it.id == message) it.copy(once = Message.ONCE_SEEN) else it }) }
    override val arrivals = MutableSharedFlow<Long>(extraBufferCapacity = 16)
    override fun login(cookies: String) { loggedIn.value = true }
    override fun visible(on: Boolean) = Unit

    private var calls: Job? = null
    private var writes: Job? = null

    private fun hear(index: Int, text: String, named: Boolean = false): Message {
        val chat = chats.value.orEmpty().first { it.id == "${100200300L + index * 7717L}" }
        val message = Message("in-${System.nanoTime()}", if (chat.group) "Kevin" else chat.short, if (chat.group) "Kevin!" else chat.id, faces.of(if (chat.group) "Kevin" else chat.short), false, System.currentTimeMillis(), text = text, named = named)
        said.update { it + (chat.id to it[chat.id].orEmpty() + message) }
        chats.update { list -> list?.map { if (it.id == chat.id) it.copy(snippet = text, mine = false, activity = message.ts, unread = true) else it }?.sortedWith(compareBy({ !it.pinned }, { -it.activity })) }
        return message
    }

    /** Whatever is written into a file of the name "say" is said at that moment: the place of the chat among the made-up ones, and the words.
     * With "typing" somebody begins to write there, with "typing no more" they stop. */
    private fun listen() = scope.launch {
        val say = File(write.parentFile, "say")
        var last = runCatching { say.readText() }.getOrDefault("")
        while (true) {
            delay(300)
            val now = runCatching { say.readText() }.getOrDefault("").trim()
            if (now.isEmpty() || now == last) continue
            last = now
            val place = now.substringBefore(' ').toIntOrNull() ?: continue
            val words = now.substringAfter(' ')
            if (words.startsWith("typing")) "${100200300L + place * 7717L}".let { id -> typing.update { if (words == "typing") it + id else it - id } } else hear(place, words)
        }
    }

    /** With a file of the name "write" some people write while Glassenger is open. */
    override fun wake() {
        if (account.isNotEmpty() || writes?.isActive == true || !write.exists()) return
        writes = scope.launch {
            for ((index, text) in listOf(3 to "are you there?", 6 to "look who I met today, you will never guess who it was and what they said", 1 to "found the notes")) {
                delay(6_000)
                hear(index, text)
            }
        }
    }

    /** A few people write a little after the app was left, one likes what was said, and two change their mind. Not with a file of the name "hush". */
    override fun doze() {
        if (calls?.isActive == true || account.isNotEmpty() || File(write.parentFile, "hush").exists()) return
        calls = scope.launch {
            delay(4_000)
            hear(3, "are you up?")
            delay(4_000)
            val second = hear(3, "call me back")
            delay(4_000)
            hear(1, "found the notes")
            delay(4_000)
            val mai = "${100200300L}"
            val own = said.value[mai].orEmpty().last { it.mine }
            said.update { all -> all + (mai to all[mai].orEmpty().map { if (it.id == own.id) it.copy(reactions = listOf(Reaction("❤️", who = "Mia"))) else it }) }
            loved.update { it + Reacted(mai, own.id, mai, "Mia", "", "❤️", own.text, System.currentTimeMillis()) }
            chats.update { list -> list?.map { if (it.id == mai) it.copy(close = it.close + 0.01) else it } }
            delay(4_000)
            hear(10, "somebody forgot the rackets") // muted, so nobody hears of it
            delay(1_000)
            hear(10, "@Main bring yours?", named = true)
            delay(4_000)
            fun change(chat: String, change: (Message) -> Message, which: String) {
                said.update { all -> all + (chat to all[chat].orEmpty().map { if (it.id == which) change(it) else it }) }
                arrivals.tryEmit(System.nanoTime())
            }
            change("${100200300L + 3 * 7717L}", { it.copy(text = "call me back when you can") }, second.id)
            delay(4_000)
            val wrong = hear(4, "that was not for you")
            delay(4_000)
            change("${100200300L + 4 * 7717L}", { it.copy(kind = Message.UNSENT, text = "") }, wrong.id)
        }
    }
    override fun rest(atOnce: Boolean) = Unit
    override fun reconnect() = Unit
    override fun keepAlive(afterFreeze: Boolean, afterCheck: Boolean) = Unit

    override suspend fun send(chat: String, text: String, replyTo: String, mentions: List<Mention>) {
        val target = if (replyTo.isNotEmpty()) said.value[chat].orEmpty().firstOrNull { it.id == replyTo } else null
        val message = Message(
            "new-${System.nanoTime()}", "Me", "me", "", true, System.currentTimeMillis(), text = text.trim(), state = Message.SENDING, mentions = mentions,
            replyId = replyTo, replySender = target?.let { if (it.mine) "You" else it.sender }.orEmpty(), replyText = target?.let { it.text.ifEmpty { it.kind } }.orEmpty(),
            replyUrl = target?.url.orEmpty(), replyKind = target?.kind.orEmpty(),
        )
        said.update { it + (chat to it[chat].orEmpty() + message) }
        listed(chat) { it.copy(snippet = message.text, mine = true, activity = message.ts, unread = false) }
        delay(500)
        // "fail" shows what a message looks like that did not get through.
        settle(chat, message.id, if (message.text == "fail") Message.FAILED else Message.SENT)
    }

    override suspend fun edit(chat: String, message: String, text: String): String? {
        said.update { all -> all + (chat to all[chat].orEmpty().map { if (it.id == message) it.copy(text = text.trim(), edited = true) else it }) }
        return null
    }

    override suspend fun unsend(chat: String, message: String): String? {
        said.update { all -> all + (chat to all[chat].orEmpty().map { if (it.id == message) it.copy(kind = Message.UNSENT, text = "", url = "") else it }) }
        return null
    }

    override suspend fun deleteForMe(chat: String, message: String): String? {
        said.update { all -> all + (chat to all[chat].orEmpty().filterNot { it.id == message }) }
        return null
    }

    override suspend fun forward(fromChat: String, message: String, toChat: String): String? {
        val orig = said.value[fromChat].orEmpty().firstOrNull { it.id == message } ?: return "Message not found"
        val copy = orig.copy(id = "fwd-${System.nanoTime()}", mine = true, sender = "Me", from = "me", ts = System.currentTimeMillis(), reactions = emptyList(), replyId = "", replySender = "", replyText = "", forwarded = named(toChat).encrypted)
        said.update { it + (toChat to it[toChat].orEmpty() + copy) }
        chats.update { list -> list?.map { if (it.id == toChat) it.copy(snippet = copy.text.ifEmpty { copy.kind }, mine = true, activity = copy.ts, unread = false) else it }?.sortedWith(compareBy({ !it.pinned }, { -it.activity })) }
        return null
    }

    override suspend fun sendPictures(chat: String, files: List<String>, replyTo: String): String? {
        val target = said.value[chat].orEmpty().firstOrNull { it.id == replyTo }
        val new = files.mapIndexed { index, file ->
            val copy = File(file).copyTo(File(File(file).parentFile, "sent-${System.nanoTime()}.jpg"))
            Message("new-${System.nanoTime()}", "Me", "me", "", true, System.currentTimeMillis() + index, Message.PHOTO, url = "file://$copy", state = Message.SENDING).let {
                if (index > 0 || target == null) it else it.copy(replyId = target.id, replySender = if (target.mine) "You" else target.sender, replyText = target.text.ifEmpty { target.kind }, replyUrl = target.url, replyKind = target.kind)
            }
        }
        said.update { it + (chat to it[chat].orEmpty() + new) }
        context.glassenger.note("try: ${files.joinToString { "${File(it).length() / 1000} KB" }} handed on")
        // With a file of the name "slow" they take long enough to be stopped.
        val pause = if (File(write.parentFile, "slow").exists()) 900L else 110L
        scope.launch {
            for (message in new) {
                stopped -= message.id
                for (share in listOf(-1, 15, 30, 45, 60, 75, 90)) {
                    if (message.id in stopped) break
                    progress.update { it + (message.id to share) }
                    delay(pause)
                }
                progress.update { it - message.id }
                settle(chat, message.id, if (message.id in stopped) Message.FAILED else Message.SENT)
            }
        }
        return null
    }

    override val mayOnce = true

    /** As in an open chat the words stand on the first picture, and in an encrypted one behind the last. */
    override suspend fun sendPicturesWith(chat: String, files: List<String>, words: String, replyTo: String, mentions: List<Mention>): String? {
        sendPictures(chat, files, replyTo)?.let { return it }
        val first = said.value[chat].orEmpty().takeLast(files.size).first().id
        if (chats.value.orEmpty().firstOrNull { it.id == chat }?.encrypted == false) said.update { all -> all + (chat to all[chat].orEmpty().map { if (it.id == first) it.copy(text = words) else it }) }
        else send(chat, words, "", mentions)
        return null
    }

    override val progress = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val stopped = HashSet<String>()

    /** What Facebook would send, after as long as it would take. What has "fail" in its name does not come. */
    override suspend fun file(chat: String, message: String): Fetched {
        kept(chat, message)?.let { return Fetched(it) }
        stopped -= message
        for (share in listOf(-1, 8, 25, 40, 62, 80, 95)) {
            progress.update { it + (message to share) }
            delay(160)
            if (message in stopped) break
        }
        progress.update { it - message }
        if (message in stopped) return Fetched(problem = Carrier.STOPPED)
        val one = said.value[chat].orEmpty().firstOrNull { it.id == message } ?: return Fetched(problem = "Messenger doesn't give this out any more")
        val made = withContext(Dispatchers.IO) { make(one) } ?: return Fetched(problem = "Could not load it. Try again.")
        fetched[message] = made.path
        return Fetched(made.path)
    }

    private val fetched = HashMap<String, String>()

    private fun make(message: Message): File? = when {
        message.kind == Message.VOICE -> MakeMedia.voice(context, "voice-${message.duration}", (message.duration / 1000).toInt(), 3.0 + message.duration % 5000 / 1000.0)
        message.kind == Message.VIDEO -> File(write.parentFile, message.name).takeIf { it.exists() }
        message.url.startsWith("file://") -> File(message.url.removePrefix("file://"))
        else -> null
    }

    override suspend fun kept(chat: String, message: String): String? = fetched[message]
    override fun cancel(chat: String, message: String) { stopped += message }
    override suspend fun mostBytes(chat: String): Long = if (chats.value.orEmpty().any { it.id == chat && it.encrypted }) 100_000_000 else 25_000_000
    override suspend fun sendMedia(chat: String, pieces: List<Piece>, words: String, replyTo: String, mentions: List<Mention>): String? {
        context.glassenger.note("try: ${pieces.joinToString { "${it.kind} ${it.width} x ${it.height}, ${File(it.file).length() / 1000} KB" }} handed on")
        val target = if (replyTo.isNotEmpty()) said.value[chat].orEmpty().firstOrNull { it.id == replyTo } else null
        val added = pieces.mapIndexed { idx, piece ->
            val copy = File(context.cacheDir, "demo-${System.nanoTime()}-$idx").also { File(piece.file).copyTo(it, overwrite = true) }
            val shownAsIs = piece.kind == Message.GIF || piece.kind == Message.PHOTO || piece.kind == Message.STICKER
            val msg = Message(
                "new-${System.nanoTime()}-$idx", "Me", "me", "", true, System.currentTimeMillis() + idx,
                kind = piece.kind, text = if (idx == 0 && pieces.size == 1 && words.isNotBlank()) words else if (piece.kind == Message.FILE || piece.kind == Message.GIF) piece.name else "",
                url = if (piece.poster.isNotEmpty()) "file://${File(piece.poster).copyTo(File(context.cacheDir, "demo-poster-${System.nanoTime()}"))}" else if (shownAsIs) "file://${copy.path}" else "",
                once = if (piece.once) Message.ONCE_NEW else 0,
                width = piece.width, height = piece.height, duration = piece.duration, mime = piece.mime, name = piece.name, wave = piece.wave,
                state = Message.SENT,
                replyId = if (idx == 0) replyTo else "",
                replySender = if (idx == 0 && target != null) (if (target.mine) "You" else target.sender) else "",
                replyText = if (idx == 0 && target != null) target.text.ifEmpty { target.kind } else "",
            )
            fetched[msg.id] = copy.path
            msg
        }
        said.update { it + (chat to it[chat].orEmpty() + added) }
        // Words that could not stand below one picture or file follow, as they do with the engine.
        if (words.isNotBlank() && pieces.size > 1) send(chat, words)
        return null
    }

    override suspend fun again(chat: String, message: String) {
        settle(chat, message, Message.SENDING)
        delay(500)
        settle(chat, message, Message.SENT)
    }

    private fun settle(chat: String, id: String, state: Int) =
        said.update { all -> all + (chat to all[chat].orEmpty().map { if (it.id == id) it.copy(state = state) else it }) }

    override suspend fun older(chat: String): String? {
        delay(300)
        return if (link.value.history == Link.LOCKED && chats.value.orEmpty().any { it.id == chat && it.encrypted }) Link.LOCKED else Link.BEGINNING
    }

    /** Opens at the second look. */
    private val looked = HashSet<String>()

    override suspend fun media(chat: String, message: String): String? {
        delay(700)
        if (message.endsWith("-t4")) return views[1].removePrefix("file://")
        return if (looked.add(message)) null else page.removePrefix("file://")
    }

    private var tries = 3

    /** 111111 is right. */
    override suspend fun unlock(pin: String): Unlocked {
        delay(900)
        if (pin != "111111") return Unlocked(if (--tries > 0) "wrong" else "blocked", tries)
        link.update { it.copy(history = "open") }
        return Unlocked("open")
    }

    override suspend fun pin(chat: String, on: Boolean) =
        chats.update { list -> list?.map { if (it.id == chat) it.copy(pinned = on) else it }?.sortedWith(compareBy({ !it.pinned }, { -it.activity })) }

    override suspend fun mute(chat: String, on: Boolean): String? {
        chats.update { list -> list?.map { if (it.id == chat) it.copy(muted = on, mutedUntil = if (on) -1 else 0) else it } }
        return null
    }

    private val loved = MutableStateFlow<List<Reacted>>(emptyList())

    override suspend fun reacted(since: Long): List<Reacted> = loved.value.filter { it.ts > since }

    override suspend fun muteFor(chat: String, minutes: Int): String? {
        chats.update { list -> list?.map { if (it.id == chat) it.copy(muted = minutes != 0, mutedUntil = if (minutes > 0) System.currentTimeMillis() + minutes * minute else minutes.toLong()) else it } }
        return null
    }

    override suspend fun muteCalls(chat: String, on: Boolean): String? {
        delay(400)
        chats.update { list -> list?.map { if (it.id == chat) it.copy(callsMuted = on) else it } }
        return null
    }

    override suspend fun muteNames(chat: String, on: Boolean): String? {
        delay(400)
        chats.update { list -> list?.map { if (it.id == chat) it.copy(namesMuted = on) else it } }
        return null
    }

    override suspend fun searchWith(words: String, chat: String, sieve: Sieve, limit: Int): List<MessageHit> = said.value.entries
        .filter { chat.isEmpty() || it.key == chat }
        .flatMap { (cid, list) ->
            list.filter {
                Finds.marks(it.text, words).isNotEmpty() && it.ts >= sieve.since && (sieve.kind.isEmpty() || it.kind == sieve.kind) &&
                    (sieve.from.isEmpty() || if (sieve.from == me.value.id) it.mine else !it.mine && (it.from == sieve.from || cid == sieve.from))
            }.map { MessageHit(cid, it.id, it.sender, it.text, it.ts) }
        }
        .sortedByDescending { it.ts }.take(limit)

    /** Like the engine, it shows the reaction at once and takes it back when Facebook refuses. What a message says may change that. */
    override suspend fun react(chat: String, message: String, emoji: String): String? {
        val one = said.value[chat].orEmpty().firstOrNull { it.id == message } ?: return "Message not found"
        if ("late" in one.text) delay(2_500)
        carry(chat, message, emoji)
        if ("refused" !in one.text || emoji.isEmpty()) return null
        delay(1_300)
        carry(chat, message, "")
        return "The reaction was not sent"
    }

    private fun carry(chat: String, message: String, emoji: String) =
        said.update { all -> all + (chat to all[chat].orEmpty().map { one -> if (one.id == message) one.copy(reactions = one.reactions.withMine(emoji)) else one }) }
    /** At first only what the chats wear is known. The others come in when somebody wants to choose. */
    override val themes = MutableStateFlow(drawn.filter { it.id in listOf("9001", "9002", "9003", "9011", "9012", "9090", MessengerTheme.USUAL) }.associateBy { it.id })

    override suspend fun lookForThemes(): String? {
        delay(if (themes.value.size < drawn.size) 900 else 50)
        themes.value = drawn.associateBy { it.id }
        return null
    }

    override suspend fun lookAtTheme(chat: String) = Unit
    override suspend fun themePicture(theme: String, night: Boolean): String? {
        delay(120)
        return themes.value[theme]?.side(night)?.picture?.removePrefix("file://")?.takeIf { it.isNotEmpty() }
    }

    /** The theme with the name "Refused" shows what happens when Messenger does not want it. */
    override suspend fun setTheme(chat: String, theme: String): String? {
        val before = chats.value.orEmpty().firstOrNull { it.id == chat }?.theme.orEmpty()
        fun wear(id: String) = chats.update { list -> list?.map { if (it.id == chat) it.copy(theme = id) else it } }
        wear(theme)
        delay(1_400)
        if (themes.value[theme]?.name != "Refused") {
            happened(chat, "You changed the theme to ${themes.value[theme]?.name}")
            return null
        }
        wear(before)
        return "Messenger refused the theme"
    }

    private fun idOf(name: String, otherwise: String) = chats.value.orEmpty().firstOrNull { it.name == name }?.id ?: otherwise

    private val nicks = MutableStateFlow(mapOf(idOf("Lily Turner", "21") to "Lily", idOf("Tom Lewis", "22") to "Captain"))

    /** Who is in which group. In one there is nobody who manages it, and in one it is somebody else. */
    private val crowds = MutableStateFlow(
        chats.value.orEmpty().filter { it.group }.associate { chat ->
            chat.id to listOf(
                Member(me.value.id, me.value.name, me = true, admin = chat.name == "CS study group" || chat.name == "Old class"), Member(idOf("Lily Turner", "21"), "Lily Turner", admin = chat.name != "Badminton"),
                Member(idOf("Tom Lewis", "22"), "Tom Lewis"), Member(idOf("Kevin Dunn", "23"), "Kevin Dunn"),
            ).map { it.copy(picture = faces.of(it.name)) }
        },
    )

    override suspend fun nickname(chat: String, person: String, name: String): String? {
        delay(600)
        if (name == "fail") return "Messenger refused the nickname"
        nicks.update { it + (person to name) }
        chats.update { list -> list?.map { if (it.id == chat && it.id == person) it.copy(name = name.ifEmpty { "Mia Parker Jones" }) else it } }
        return null
    }

    override fun info(chat: String): Flow<ChatInfo> = combine(said, nicks, crowds) { all, nick, crowd ->
        // Between two people there is only a list once one has a name for oneself there.
        val inside = crowd[chat] ?: if (me.value.id in nick && !named(chat).group) listOf(Member(me.value.id, me.value.name, me = true)) else emptyList()
        ChatInfo("Mia Parker Jones", inside.map { it.copy(nick = nick[it.id].orEmpty()) }, if (named(chat).let { it.group && !it.encrypted }) "https://m.me/j/Example123/" else "")
    }

    /** On Messenger, but in no list of this phone. */
    private val strangers = listOf(
        "Laura Price" to "Lives in London", "Lily Chase" to "Lives in Leeds", "Mia Adams" to "3 mutual friends", "Max Quinn" to "", "Henry Long" to "Studies in York", "Tom Knight" to "12 mutual friends",
        "Anna Knox" to "Lives in Bath", "Bella Nash" to "", "Hannah Moss" to "1 mutual friend", "Derek Hughes" to "Lives in London",
    ).mapIndexed { index, (name, about) -> Found("${800 + index}", name, if (index % 4 == 1) faces.of(name) else "", about) }

    private fun named(id: String): Chat = chats.value.orEmpty().firstOrNull { it.id == id } ?: strangers.firstOrNull { it.id == id }?.let { Chat(it.id, it.name, it.picture) }
        ?: friends.value.firstOrNull { it.id == id }?.let { Chat(it.id, it.name, it.picture) } ?: crowds.value.values.flatten().firstOrNull { it.id == id }?.let { Chat(it.id, it.name, it.picture) } ?: Chat(id)

    /** Changes a chat, which comes into the list with the first word that is said there. */
    private fun listed(chat: String, change: (Chat) -> Chat) = chats.update { list ->
        val all = list.orEmpty()
        (if (all.any { it.id == chat }) all.map { if (it.id == chat) change(it) else it } else all + change(named(chat).copy(encrypted = true))).sortedWith(compareBy({ !it.pinned }, { -it.activity }))
    }

    /** "fail" shows what a search looks like that Facebook does not answer. Everybody with a chat is found as well, by their real name. */
    override suspend fun findPeople(words: String): Finding {
        delay(800)
        if (words == "fail") return Finding(problem = "Messenger didn't answer")
        val all = strangers + chats.value.orEmpty().filter { !it.group }.map { Found(it.id, it.name, it.picture) }
        val fits = search(all.map { Chat(it.id, it.name) }, words).mapTo(HashSet()) { it.id }
        return Finding(all.filter { it.id in fits })
    }

    override suspend fun meet(person: String): String? {
        delay(900)
        return null
    }

    private fun happened(chat: String, what: String) {
        val line = Message("info-${System.nanoTime()}", ts = System.currentTimeMillis(), kind = Message.INFO, text = what)
        said.update { it + (chat to it[chat].orEmpty() + line) }
        listed(chat) { it.copy(snippet = what, mine = false, sender = "", activity = line.ts) }
    }

    /** A group with the name "fail" does not come about. */
    override suspend fun createGroup(people: List<String>, name: String): Made {
        delay(1_100)
        if (name == "fail") return Made(problem = "Messenger refused")
        val id = "${770_000 + crowds.value.size}"
        val others = people.map(::named)
        crowds.update { all -> all + (id to listOf(Member(me.value.id, me.value.name, me = true, admin = true)) + others.map { Member(it.id, it.name, picture = it.picture) }) }
        chats.update { it.orEmpty() + Chat(id, name.ifEmpty { People.nameOf(others) }, group = true) }
        happened(id, "You created the group")
        return Made(id)
    }

    override suspend fun rename(chat: String, name: String): String? {
        delay(700)
        if (name == "fail") return "Messenger refused"
        listed(chat) { it.copy(name = name) }
        happened(chat, "You named the group $name")
        return null
    }

    override suspend fun groupPicture(chat: String, file: String): String? {
        val copy = withContext(Dispatchers.IO) { File(file).copyTo(File(context.cacheDir, "face-${System.nanoTime()}.jpg")) }
        delay(1_500)
        if (named(chat).encrypted) return "The picture of an encrypted group can only be changed in Messenger"
        listed(chat) { it.copy(picture = "file://$copy") }
        happened(chat, "You changed the picture of the group")
        return null
    }

    private fun crowd(chat: String, change: (List<Member>) -> List<Member>) = crowds.update { it + (chat to change(it[chat].orEmpty())) }

    override suspend fun addPeople(chat: String, people: List<String>): String? {
        delay(900)
        val new = people.map(::named)
        crowd(chat) { inside -> inside + new.filter { one -> inside.none { it.id == one.id } }.map { Member(it.id, it.name, picture = it.picture) } }
        happened(chat, "You added ${People.nameOf(new)}")
        return null
    }

    override suspend fun removePerson(chat: String, person: String): String? {
        delay(900)
        crowd(chat) { inside -> inside.filterNot { it.id == person } }
        happened(chat, "You removed ${named(person).short}")
        return null
    }

    /** The captain wants to be none. */
    override suspend fun makeAdmin(chat: String, person: String, on: Boolean): String? {
        delay(700)
        if (nicks.value[person] == "Captain") return "Messenger refused"
        crowd(chat) { inside -> inside.map { if (it.id == person) it.copy(admin = on) else it } }
        return null
    }

    // ---- Stickers, polls, pins and what else came with 1.6.0 ----

    override suspend fun sendEmoji(chat: String, emoji: String, size: Int, replyTo: String) {
        val message = Message("new-${System.nanoTime()}", "Me", "me", "", true, System.currentTimeMillis(), text = emoji, big = size)
        said.update { it + (chat to it[chat].orEmpty() + message) }
        listed(chat) { it.copy(snippet = emoji, mine = true, activity = message.ts, unread = false, mark = "sent") }
    }

    private fun drawnOnes(what: String, count: Int): List<Picked> = (0 until count).map { index ->
        val file = File(context.cacheDir, "$what-$index.png")
        if (!file.exists()) {
            val wide = if (what == "gif") 240 + index % 3 * 60 else 256
            val high = if (what == "gif") 240 - index % 4 * 30 else 256
            val picture = Bitmap.createBitmap(wide, high, Bitmap.Config.ARGB_8888)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.HSVToColor(floatArrayOf(index * 47f % 360, 0.45f, 0.95f)) }
            Canvas(picture).run {
                if (what == "gif") drawColor(paint.color) else drawCircle(128f, 128f, 112f, paint)
                drawText(listOf("🐱", "🎉", "🍜", "🚲", "🌧️", "🐸", "🎈")[index % 7], wide / 2f, high / 2f + 40, Paint().apply { textSize = 110f; textAlign = Paint.Align.CENTER })
            }
            file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        Picked("$what$index", "Made up", "file://${file.path}", width = 256, height = if (what == "gif") 200 else 256)
    }

    override suspend fun stickerPacks(): Lot<Pack> {
        delay(500)
        return Lot(listOf(Pack("1", "Cats"), Pack("2", "Party"), Pack("3", "Every day")))
    }

    override suspend fun stickers(pack: String): Lot<Picked> {
        delay(400)
        return Lot(withContext(Dispatchers.IO) { drawnOnes("sticker", 24) }.shuffled(kotlin.random.Random(pack.toInt())))
    }

    override suspend fun findStickers(words: String): Lot<Picked> {
        delay(500)
        if (words == "fail") return Lot(problem = "Not connected")
        return if (words == "nothing") Lot() else Lot(withContext(Dispatchers.IO) { drawnOnes("sticker", 9) })
    }

    override suspend fun findGifs(words: String): Lot<Picked> {
        delay(700)
        if (words == "fail") return Lot(problem = "Not connected")
        return if (words == "nothing") Lot() else Lot(withContext(Dispatchers.IO) { drawnOnes("gif", 21) }.drop(words.length))
    }

    private suspend fun sendOne(chat: String, one: Picked, kind: String): String? {
        delay(300)
        val message = Message("new-${System.nanoTime()}", "Me", "me", "", true, System.currentTimeMillis(), kind, url = one.url, width = one.width, height = one.height, state = Message.SENDING)
        said.update { it + (chat to it[chat].orEmpty() + message) }
        scope.launch { delay(900); settle(chat, message.id, Message.SENT) }
        return null
    }

    override suspend fun sendSticker(chat: String, sticker: Picked, replyTo: String): String? = sendOne(chat, sticker, Message.STICKER)
    override suspend fun sendGif(chat: String, gif: Picked, replyTo: String): String? = sendOne(chat, gif, Message.GIF)

    private fun cast(chat: String, poll: String, change: (Option) -> Option) = said.update { all ->
        all + (chat to all[chat].orEmpty().map { one -> if (one.poll == poll) one.copy(ballot = one.ballot?.let { it.copy(options = it.options.map(change)) }) else one })
    }

    /** The third answer is refused, to show how a vote is taken back. */
    override suspend fun vote(chat: String, poll: String, options: Set<String>): String? {
        val before = said.value[chat].orEmpty().firstOrNull { it.poll == poll }?.ballot?.options?.filter { it.mine }?.mapTo(HashSet()) { it.id }.orEmpty()
        fun show(chosen: Set<String>) = cast(chat, poll) { it.copy(mine = it.id in chosen, count = it.who.size + if (it.id in chosen) 1 else 0) }
        show(options)
        delay(900)
        if ("3" !in options || poll != "70") return null
        show(before)
        return "Messenger refused"
    }

    override suspend fun addOption(chat: String, poll: String, text: String): String? {
        delay(700)
        if (text == "fail") return "Messenger refused"
        said.update { all -> all + (chat to all[chat].orEmpty().map { one -> if (one.poll == poll) one.copy(ballot = one.ballot?.let { it.copy(options = it.options + Option("${it.options.size + 1}", text)) }) else one }) }
        return null
    }

    override suspend fun newPoll(chat: String, question: String, options: List<String>): String? {
        delay(900)
        if (question == "fail") return "Messenger refused"
        val id = System.nanoTime()
        said.update { it + (chat to it[chat].orEmpty() + Message("poll-$id", "Me", "me", "", true, System.currentTimeMillis(), Message.POLL, question, poll = "$id", ballot = Ballot(options.mapIndexed { index, text -> Option("${index + 1}", text) }))) }
        return null
    }

    private val pins = MutableStateFlow(chats.value.orEmpty().filter { it.name == "CS study group" }.associate { it.id to listOf("${it.id}-4", "${it.id}-p") })

    override fun pinned(chat: String): Flow<List<Message>> = combine(said, pins) { all, pinned -> pinned[chat].orEmpty().mapNotNull { id -> all[chat].orEmpty().firstOrNull { it.id == id && it.kind != Message.UNSENT } } }

    /** "no pins" in what a message says shows a refusal. */
    override suspend fun pinMessage(chat: String, message: String, on: Boolean): String? {
        val before = pins.value[chat].orEmpty()
        pins.update { it + (chat to if (on) listOf(message) + before.filterNot { id -> id == message } else before.filterNot { id -> id == message }) }
        delay(900)
        if ("no pins" !in said.value[chat].orEmpty().firstOrNull { it.id == message }?.text.orEmpty()) return null
        pins.update { it + (chat to before) }
        return "Messenger refused"
    }

    override suspend fun setTimer(chat: String, seconds: Long): String? {
        delay(700)
        listed(chat) { it.copy(timer = seconds) }
        happened(chat, if (seconds == 0L) "You turned off disappearing messages" else "You set messages to disappear after ${Timers.name(seconds)}")
        return null
    }

    override suspend fun shared(chat: String, what: Shared, limit: Int): List<Message> = said.value[chat].orEmpty().filter {
        when (what) {
            Shared.MEDIA -> it.kind == Message.PHOTO || it.kind == Message.VIDEO || it.kind == Message.GIF
            Shared.FILES -> it.kind == Message.FILE
            Shared.LINKS -> it.kind == Message.LINK || it.kind == Message.TEXT && "https://" in it.text
        }
    }.takeLast(limit).reversed()

    override suspend fun together(person: String): List<Chat> = chats.value.orEmpty().filter { chat -> crowds.value[chat.id].orEmpty().any { it.id == person } }
    override suspend fun blockedPeople(): List<Member> = (chats.value.orEmpty() + asideChats.value).filter { it.blocked }.map { Member(it.id, it.name, picture = it.picture) }
    override fun receipts(on: Boolean) = Unit

    override fun noPicture(chat: String, why: String) = Unit
    override suspend fun more() = Unit
    override suspend fun seen(chat: String) { chats.update { list -> list?.map { if (it.id == chat) it.copy(unread = false) else it } } }

    private val asideChats = MutableStateFlow(
        listOf(
            Chat("990001", "Minh Anh", snippet = "Hey, are we in the same CS lab?", activity = now - 45 * minute, unread = true, folder = "requests"),
            Chat("990003", "Study buddies wanted", snippet = "join us on Friday", sender = "Vy", activity = now - 3 * 60 * minute, unread = true, group = true, folder = "requests"),
            Chat("990004", "Kyle Vance", snippet = "I think this is yours", activity = now - 26 * 60 * minute, folder = "requests"),
            Chat("990005", "Prize Team", snippet = "You have won a phone", activity = now - 50 * 60 * minute, folder = "spam"),
            Chat("990006", "Old Neighbour", snippet = "long time", activity = now - 80 * 60 * minute, folder = "restricted"),
            Chat("990002", "Old dorm group", snippet = "keys returned", activity = now - 12 * 60 * minute, group = true, folder = "archived"),
        ),
    )

    /** What is put away changes the lists beside the chats, and whoever looks at one hears of it. */
    private fun aside(change: (List<Chat>) -> List<Chat>) {
        asideChats.update(change)
        arrivals.tryEmit(System.nanoTime())
    }
    override fun sendTyping(chat: String, on: Boolean) = Unit
    override suspend fun markUnread(chat: String): String? {
        chats.update { list -> list?.map { if (it.id == chat) it.copy(unread = true) else it } }
        return null
    }
    override suspend fun archive(chat: String, away: Boolean): String? {
        if (away) {
            val moved = chats.value.orEmpty().firstOrNull { it.id == chat }?.copy(folder = "archived")
            chats.update { list -> list?.filterNot { it.id == chat } }
            if (moved != null) aside { list -> list.filterNot { it.id == chat } + moved }
        } else {
            val restored = asideChats.value.firstOrNull { it.id == chat }?.copy(folder = "")
            aside { list -> list.filterNot { it.id == chat } }
            if (restored != null) chats.update { list -> (list.orEmpty() + restored).sortedWith(compareBy({ !it.pinned }, { -it.activity })) }
        }
        return null
    }
    override suspend fun deleteChat(chat: String): String? {
        chats.update { list -> list?.filterNot { it.id == chat } }
        aside { list -> list.filterNot { it.id == chat } }
        said.update { it - chat }
        return null
    }
    override suspend fun block(person: String, on: Boolean): String? {
        chats.update { list -> list?.map { if (it.id == person) it.copy(blocked = on) else it } }
        aside { list -> list.map { if (it.id == person) it.copy(blocked = on) else it } }
        return null
    }
    override suspend fun leaveGroup(chat: String): String? {
        crowd(chat) { inside -> inside.filterNot { it.me } }
        chats.update { list -> list?.map { if (it.id == chat) it.copy(left = true) else it } }
        return null
    }
    override suspend fun aside(): List<Chat> = asideChats.value
    private var pages = 0

    /** The archive goes back two pages further. */
    override suspend fun fetchAside(which: String, more: Boolean): String? {
        delay(700)
        if (which == "requests") (knocks as MutableStateFlow).value = 0
        if (more && which == "archived" && pages < 2) {
            val page = ++pages
            aside { list -> list + List(5) { Chat("${991_000 + page * 10 + it}", "Old friend ${(page - 1) * 5 + it + 1}", snippet = "see you", activity = now - (page * 30L + it) * 24 * 60 * minute, folder = "archived") } }
        }
        return null
    }
    override suspend fun acceptRequest(chat: String): String? {
        val accepted = asideChats.value.firstOrNull { it.id == chat }?.copy(folder = "")
        aside { list -> list.filterNot { it.id == chat } }
        if (accepted != null) chats.update { list -> (list.orEmpty() + accepted).sortedWith(compareBy({ !it.pinned }, { -it.activity })) }
        return null
    }
    override suspend fun depth(chat: String, message: String): Int = said.value[chat].orEmpty().let { list -> list.indexOfFirst { it.id == message }.let { if (it < 0) 0 else list.size - it } }

    override suspend fun searchMessages(words: String, chat: String, limit: Int): List<MessageHit> {
        val q = words.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return said.value.entries
            .filter { chat.isEmpty() || it.key == chat }
            .flatMap { (cid, list) -> list.filter { it.text.lowercase().contains(q) }.map { MessageHit(cid, it.id, it.sender, it.text, it.ts) } }
            .sortedByDescending { it.ts }
            .take(limit)
    }

    override suspend fun logout() { loggedIn.value = false }
    override fun journal() = "Pretend"
}
