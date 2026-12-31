package io.github.ducanhdz208.glassenger.core

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/** One answer of a poll. [who] are the names of the others who chose it, and [faces] their pictures. */
@Immutable
@Serializable
data class Option(val id: String, val text: String = "", val count: Int = 0, val mine: Boolean = false, val who: List<String> = emptyList(), val faces: List<String> = emptyList())

/** What can be chosen in a poll. In an encrypted chat it is [sealed]: only Messenger's own apps can vote there. */
@Immutable
@Serializable
data class Ballot(val options: List<Option> = emptyList(), val sealed: Boolean = false) {
    val votes: Int get() = options.sumOf { it.count }
}

@Immutable
@Serializable
data class Pack(val id: String, val name: String = "")

/** A sticker or a GIF of those that can be sent. */
@Immutable
@Serializable
data class Picked(val id: String, val title: String = "", val url: String = "", val small: String = "", val width: Int = 0, val height: Int = 0) {
    /** What is shown to choose from. */
    val look: String get() = small.ifEmpty { url }
    val shape: Float get() = if (width > 0 && height > 0) (width.toFloat() / height).coerceIn(0.5f, 2.2f) else 1f
}

/** What was found, or what to tell the person. */
@Immutable
data class Lot<T>(val list: List<T> = emptyList(), val problem: String? = null)

/** What was shared in a chat. */
enum class Shared(val what: String, val title: String) { MEDIA("media", "Media"), FILES("files", "Files"), LINKS("links", "Links") }

/** After how long messages of an encrypted chat of two disappear. The choices are those of Messenger. */
object Timers {
    val choices = listOf(0L, 24 * 3600L, 7 * 24 * 3600L, 90 * 24 * 3600L)

    /** "24 hours", "7 days" or "Off". */
    fun name(seconds: Long): String = when {
        seconds <= 0 -> "Off"
        seconds > 86_400 && seconds % 86_400 == 0L -> "${seconds / 86_400} days"
        seconds % 3_600 == 0L -> (seconds / 3_600).let { if (it == 1L) "1 hour" else "$it hours" }
        seconds % 60 == 0L -> (seconds / 60).let { if (it == 1L) "1 minute" else "$it minutes" }
        else -> "$seconds seconds"
    }

    /** The same in little room: "24h", "7d". */
    fun short(seconds: Long): String = when {
        seconds > 86_400 && seconds % 86_400 == 0L -> "${seconds / 86_400}d"
        seconds >= 3_600 -> "${seconds / 3_600}h"
        seconds >= 60 -> "${seconds / 60}m"
        else -> "${seconds}s"
    }
}

/** What came with 1.6.0. Whatever gives a text back gives null when it went well, and otherwise what to tell the person. */
interface More {
    /** An emoji that was held for a while, from 1 to 3 in [size]. */
    suspend fun sendEmoji(chat: String, emoji: String, size: Int, replyTo: String = "")

    suspend fun stickerPacks(): Lot<Pack>
    suspend fun stickers(pack: String): Lot<Picked>
    suspend fun findStickers(words: String): Lot<Picked>

    /** Without words those that many like at the moment. */
    suspend fun findGifs(words: String): Lot<Picked>
    suspend fun sendSticker(chat: String, sticker: Picked, replyTo: String = ""): String?
    suspend fun sendGif(chat: String, gif: Picked, replyTo: String = ""): String?

    /** Chooses these options and no others. It is seen at once, and taken back if Messenger refuses. */
    suspend fun vote(chat: String, poll: String, options: Set<String>): String?
    suspend fun addOption(chat: String, poll: String, text: String): String?
    suspend fun newPoll(chat: String, question: String, options: List<String>): String?

    /** The pinned messages of a chat, the one that was pinned last first. */
    fun pinned(chat: String): Flow<List<Message>>

    /** Last known pinned messages in memory, so reopening a chat avoids layout jump on frame 0. */
    fun cachedPinned(chat: String): List<Message>? = null
    suspend fun pinMessage(chat: String, message: String, on: Boolean): String?

    /** After how many seconds messages disappear in an encrypted chat of two, 0 for never. The other one is told. */
    suspend fun setTimer(chat: String, seconds: Long): String?

    /** The latest first. */
    suspend fun shared(chat: String, what: Shared, limit: Int): List<Message>

    /** The groups in which both are. */
    suspend fun together(person: String): List<Chat>
    suspend fun blockedPeople(): List<Member>

    /** Whether others learn that the person has read something. */
    fun receipts(on: Boolean)
}
