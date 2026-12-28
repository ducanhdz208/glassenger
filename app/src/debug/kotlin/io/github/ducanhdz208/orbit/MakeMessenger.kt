package io.github.ducanhdz208.orbit

import android.content.Context
import io.github.ducanhdz208.orbit.core.Account
import io.github.ducanhdz208.orbit.core.AccountBook
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Link
import io.github.ducanhdz208.orbit.core.Me
import io.github.ducanhdz208.orbit.core.Message
import io.github.ducanhdz208.orbit.core.Messenger
import io.github.ducanhdz208.orbit.core.Unlocked
import io.github.ducanhdz208.orbit.data.EngineMessenger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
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
        if (!real.exists()) Pretend(account)
        // What the file holds is taken for the cookies of a login, for trying out how a wrong one is answered.
        else EngineMessenger(context, scope, account).also { messenger -> real.readText().trim().takeIf { it.isNotEmpty() }?.let(messenger::login) }
    }

fun firstAccounts() = AccountBook(listOf(Account(), Account("-2")))

/** Invented people and messages. Nothing here is real, and nothing goes over the network. */
private class Pretend(private val account: String) : Messenger {
    private val now = System.currentTimeMillis()
    private val minute = 60_000L

    override val loggedIn = MutableStateFlow<Boolean?>(true)
    override val me = MutableStateFlow(if (account.isEmpty()) Me("11", "Main Account") else Me("29", "Second Account"))
    override val link = MutableStateFlow(Link(Link.ONLINE, encrypted = true, history = Link.LOCKED))
    override val chats = MutableStateFlow<List<Chat>?>(null)
    private val said = MutableStateFlow<Map<String, List<Message>>>(emptyMap())

    init {
        val names = listOf(
            "Mai Phạm" to "wait look at this 😂", "CS study group" to "who has the notes from Friday", "Linh Trần" to "here!", "Dad" to "Call me when you are home",
            "Tuấn Lê" to "ok", "Weekend trip" to "I booked the bus", "Hà Vũ" to "thank you so much", "An Nguyễn" to "see you there", "Kiên Đỗ" to "haha no way",
            "Ngọc" to "good night", "Badminton" to "court 3 at six", "Phúc Hoàng" to "sent you the file", "Trang Bùi" to "sure", "Grandma" to "❤️",
            "Minh Đặng" to "next week then", "Old class" to "ten years already", "Yến" to "yes", "Bảo" to "👍", "Dentist" to "Your appointment is confirmed", "Sơn" to "later",
        ).let { all -> if (account.isEmpty()) all else all.reversed().take(7) }
        val groups = listOf("CS study group", "Weekend trip", "Badminton", "Old class")
        val list = names.mapIndexed { index, (name, words) ->
            Chat(
                "${100200300L + index * 7717L}", name, snippet = words, activity = now - (index * index * 11L + 2) * minute, unread = index in listOf(0, 1),
                encrypted = index % 3 != 1, group = name in groups, mine = index % 4 == 2, muted = index in listOf(5, 10), pinned = index == 0,
                sender = if (name in groups) "Linh" else "",
            )
        }
        chats.value = list
        said.value = list.associate { it.id to (if (it.group) group(it) else pair(it)) }
    }

    private fun pair(chat: Chat): List<Message> {
        val who = chat.short
        var number = 0
        fun say(ago: Long, mine: Boolean, text: String, kind: String = Message.TEXT) =
            Message("${chat.id}-${number++}", if (mine) "Me" else who, mine, chat.activity - ago * minute, kind, text)
        val long = (0 until 240).map { say(60L * 24 * 6 + (240 - it) * 7, it % 3 == 0, "An older line, number ${it + 1}, that is only here so that there is something to scroll through") }
        return long + listOf(
            say(1600, false, "did you finish the lab?"), say(1597, true, "almost"), say(1596, true, "question 4 makes no sense to me"),
            say(1590, false, "same, I just guessed and moved on"), say(1589, false, "the notes are at https://example.com/notes"),
            say(212, true, "you free tonight?"), say(208, false, "yeah, 8?"), say(207, true, "perfect. same place as last time, or somewhere closer to you?"),
            say(205, false, "closer to me 🙏"), say(204, false, "", "Voice message"), say(203, true, "😂😂"), say(0, false, chat.snippet),
        )
    }

    private fun group(chat: Chat): List<Message> {
        val lines = listOf("Linh" to "morning everybody", "Tuấn" to "too early", "Me" to "it is eleven", "Linh" to "exam room is B204", "Linh" to "bring your card", "Kiên" to "thanks!")
        return lines.mapIndexed { index, (who, text) -> Message("${chat.id}-$index", who, who == "Me", chat.activity - (90 - index * 6) * minute, text = text) } +
            Message("${chat.id}-i", "Linh", false, chat.activity - 50 * minute, Message.INFO, "Linh named the group ${chat.name}") +
            Message("${chat.id}-l", "Kiên", false, chat.activity, text = chat.snippet)
    }

    override fun messages(chat: String, limit: Int): Flow<List<Message>> = said.map { it[chat].orEmpty().takeLast(limit) }
    override fun login(cookies: String) { loggedIn.value = true }
    override fun wake() = Unit
    override fun rest(atOnce: Boolean) = Unit
    override fun reconnect() = Unit

    override suspend fun send(chat: String, text: String) {
        val message = Message("new-${System.nanoTime()}", "Me", true, System.currentTimeMillis(), text = text.trim(), state = Message.SENDING)
        said.update { it + (chat to it[chat].orEmpty() + message) }
        chats.update { list -> list?.map { if (it.id == chat) it.copy(snippet = message.text, mine = true, activity = message.ts, unread = false) else it }?.sortedWith(compareBy({ !it.pinned }, { -it.activity })) }
        delay(500)
        // "fail" shows what a message looks like that did not get through.
        settle(chat, message.id, if (message.text == "fail") Message.FAILED else Message.SENT)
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

    override fun noPicture(chat: String, why: String) = Unit
    override suspend fun more() = Unit
    override suspend fun seen(chat: String) { chats.update { list -> list?.map { if (it.id == chat) it.copy(unread = false) else it } } }
    override suspend fun logout() { loggedIn.value = false }
    override fun journal() = "Pretend"
}
