package io.github.ducanhdz208.orbit.core

import androidx.compose.runtime.Immutable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.ln
import kotlin.math.min

/** One line of a chat on the screen. [gap] is the room above it in dp. */
@Immutable
sealed interface Line {
    val key: String
    val gap: Int

    /** Something that was said. [first] and [last] are the ends of what one person says in one go. [more] are the pictures that came along. */
    data class Said(val message: Message, val first: Boolean, val last: Boolean, override val gap: Int, val more: List<Message> = emptyList()) : Line {
        override val key get() = message.key
        val all: List<Message> get() = listOf(message) + more
    }

    /** A new day, or a long silence. */
    data class Pause(val label: String, override val gap: Int, override val key: String) : Line
}

/** Turns messages into lines. The room between them is real time: a quick exchange is tight, a silence is seen. */
object Talk {

    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE

    private const val CALLED = "call:" // how the engine names what the connection says about a call

    /**
     * Every call once. Messenger tells of one twice: the connection says how it ended and how long it was, and a card without that is sent
     * as a message, somewhere between its beginning and a while after its end.
     */
    fun once(messages: List<Message>): List<Message> {
        val told = messages.filter { it.kind == Message.CALL && it.id.startsWith(CALLED) }
        if (told.isEmpty()) return messages
        val cards = messages.filter { it.kind == Message.CALL && !it.id.startsWith(CALLED) }.toMutableList()
        val twice = HashSet<String>()
        for (call in told) {
            val from = call.ts - length(call.text.substringAfter('\n', "")) - 2 * MINUTE
            val card = cards.filter { it.ts in from..call.ts + 2 * MINUTE }.minByOrNull { kotlin.math.abs(it.ts - call.ts) } ?: continue
            cards -= card
            twice += card.id
        }
        return if (twice.isEmpty()) messages else messages.filterNot { it.id in twice }
    }

    /** Who answered whom, as Messenger says it. [other] is the name of the chat, for the one it is with. */
    fun replied(message: Message, other: String): String {
        val who = if (message.mine) "You" else message.sender.substringBefore(' ').ifEmpty { other }
        val whom = message.replySender
        val self = whom.equals("you", true) || whom.equals("yourself", true)
        return when {
            whom.isEmpty() -> "$who replied"
            self -> if (message.mine) "You replied to yourself" else "$who replied to you"
            !message.mine && whom == message.sender -> "$who replied to themself"
            else -> "$who replied to $whom"
        }
    }

    /** "6:49" or "1:02:03" in milliseconds, and 0 for anything else. */
    private fun length(words: String): Long =
        if (!Regex("\\d{1,3}(:\\d{2}){1,2}").matches(words)) 0 else words.split(':').fold(0L) { all, part -> all * 60 + part.toLong() } * 1_000

    fun lines(messages: List<Message>, zone: ZoneId, today: LocalDate, locale: Locale = Locale.ENGLISH): List<Line> {
        val lines = ArrayList<Line>(messages.size + 8)
        var before: Message? = null
        var day: LocalDate? = null
        for (message in messages) {
            val at = Instant.ofEpochMilli(message.ts).atZone(zone).toLocalDate()
            val silence = message.ts - (before?.ts ?: message.ts)
            val paused = at != day || silence >= HOUR
            if (at != day) {
                lines += Line.Pause(dayName(at, today, locale), if (before == null) 8 else room(silence), "day ${message.id}")
            } else if (silence >= HOUR) {
                lines += Line.Pause(quiet(silence), room(silence), "quiet ${message.id}")
            }
            // Several pictures in one go stand together.
            val open = lines.lastOrNull() as? Line.Said
            if (!paused && open != null && before != null && goesAlong(before, message) && inAlbum(open.message) && open.more.size < MOST_IN_ALBUM - 1) {
                lines[lines.lastIndex] = open.copy(more = open.more + message)
                before = message
                continue
            }
            val sameVoice = !paused && before != null && before.mine == message.mine && before.from == message.from && before.sender == message.sender &&
                before.kind != Message.INFO && message.kind != Message.INFO
            val gap = when {
                paused -> 12
                // Large emoji have no bubble that keeps them apart.
                sameVoice && (isLarge(message) || before != null && isLarge(before)) -> 10
                sameVoice && before?.reactions?.isNotEmpty() == true -> 4
                sameVoice && silence < 3 * MINUTE -> 2
                sameVoice -> 6
                else -> 12
            }
            // Whoever spoke before has only finished when somebody else speaks, or after a pause.
            if (sameVoice) lines[lines.lastIndex] = (lines.last() as Line.Said).copy(last = false)
            lines += Line.Said(message, !sameVoice, true, gap)
            before = message
            day = at
        }
        return lines
    }

    private const val MOST_IN_ALBUM = 10

    /** A picture that says nothing else. */
    private fun inAlbum(message: Message) = message.kind == Message.PHOTO && message.url.isNotEmpty() && message.text.isEmpty() && message.about.isEmpty() && message.state != Message.FAILED

    private fun goesAlong(before: Message, message: Message) = inAlbum(before) && inAlbum(message) && before.mine == message.mine && before.from == message.from &&
        before.sender == message.sender && before.forwarded == message.forwarded && message.replyId.isEmpty() && message.replyText.isEmpty() && message.ts - before.ts < MINUTE

    /** How many pictures of an album stand in each of its rows. */
    fun rows(count: Int): List<Int> = when {
        count <= 2 -> listOf(count)
        count == 3 -> listOf(1, 2)
        else -> when (count % 3) {
            0 -> List(count / 3) { 3 }
            1 -> listOf(2, 2) + List((count - 4) / 3) { 3 }
            else -> listOf(2) + List((count - 2) / 3) { 3 }
        }
    }

    private fun isLarge(message: Message) = message.kind == Message.TEXT && isEmojiOnly(message.text)

    /**
     * Whose picture stands below which message: below the latest that they have seen, and never below their own.
     * The keys are the IDs of the messages.
     */
    fun heads(messages: List<Message>, readers: List<Reader>): Map<String, List<Reader>> {
        val said = messages.filter { it.state == Message.SENT && it.kind != Message.INFO }
        return readers.mapNotNull { reader ->
            said.lastOrNull { it.ts <= reader.upTo }?.takeIf { it.mine || it.from != reader.id }?.let { it.id to reader }
        }.groupBy({ it.first }, { it.second })
    }

    /** How far an own message has come: "sending", "failed", "sent", "delivered" or "seen", and "" for one of somebody else. */
    fun mark(message: Message, readers: List<Reader>): String = when {
        !message.mine || message.kind == Message.INFO || message.kind == Message.UNSENT -> ""
        message.state == Message.SENDING -> "sending"
        message.state == Message.FAILED -> "failed"
        readers.any { it.upTo >= message.ts } -> "seen"
        readers.any { it.got >= message.ts } -> "delivered"
        else -> "sent"
    }

    /** Who has seen a message of one's own. */
    fun seenBy(message: Message, readers: List<Reader>): List<Reader> =
        if (!message.mine || message.state != Message.SENT) emptyList() else readers.filter { it.upTo >= message.ts }

    /** Grows with the silence, but slower and slower: a month needs no page of its own. */
    internal fun room(silence: Long): Int = min(64, 24 + (8 * ln(1.0 + silence.coerceAtLeast(0) / HOUR.toDouble())).toInt())

    internal fun quiet(silence: Long): String {
        val hours = silence / HOUR
        return if (hours == 1L) "1 quiet hour" else "$hours quiet hours"
    }

    fun dayName(day: LocalDate, today: LocalDate, locale: Locale = Locale.ENGLISH): String = when (ChronoUnit.DAYS.between(day, today)) {
        0L -> "Today"
        1L -> "Yesterday"
        in 2L..6L -> day.format(DateTimeFormatter.ofPattern("EEEE", locale))
        else -> day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "EEE d MMM" else "d MMM yyyy", locale))
    }

    /** The time in the chat list: a clock today, a day before that. */
    fun shortTime(ts: Long, zone: ZoneId, today: LocalDate, locale: Locale = Locale.ENGLISH): String {
        val at = Instant.ofEpochMilli(ts).atZone(zone)
        return when (ChronoUnit.DAYS.between(at.toLocalDate(), today)) {
            0L -> clock(ts, zone)
            in 1L..6L -> at.format(DateTimeFormatter.ofPattern("EEE", locale))
            else -> at.format(DateTimeFormatter.ofPattern("d MMM", locale))
        }
    }

    fun clock(ts: Long, zone: ZoneId): String = Instant.ofEpochMilli(ts).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm"))

    private const val HERE = 2 * MINUTE

    fun isHere(seen: Long, now: Long): Boolean = seen > 0 && now < seen + HERE

    /** "Active now", "Active 12m ago", or null when it is too long ago to be of interest. */
    fun active(seen: Long, now: Long): String? = when {
        seen <= 0 -> null
        isHere(seen, now) -> "Active now"
        now - seen < HOUR -> "Active ${(now - seen) / MINUTE}m ago"
        now - seen < 24 * HOUR -> "Active ${(now - seen) / HOUR}h ago"
        else -> null
    }

    /** One to three emoji and nothing else are shown large. */
    fun isEmojiOnly(text: String): Boolean {
        if (text.isEmpty() || text.length > 24) return false
        var pictures = 0
        var index = 0
        var joined = false
        while (index < text.length) {
            val point = text.codePointAt(index)
            index += Character.charCount(point)
            when {
                point == 0x200D -> joined = true
                point == 0xFE0F || point in 0x1F3FB..0x1F3FF || point == ' '.code -> Unit
                point in 0x1F1E6..0x1F1FF -> { if (!joined) pictures++; joined = !joined } // two letters make a flag
                point in 0x1F300..0x1FAFF || point in 0x2600..0x27BF || point in 0x2B00..0x2BFF -> { if (!joined) pictures++; joined = false }
                else -> return false
            }
        }
        return pictures in 1..3
    }
}

/** Finds chats by the beginning of any word, with or without accents: "duc" finds "Đức". */
fun search(chats: List<Chat>, words: String): List<Chat> {
    val wanted = plain(words).split(' ').filter { it.isNotEmpty() }
    if (wanted.isEmpty()) return chats
    return chats.filter { chat ->
        val parts = plain(chat.title).split(' ', '-', ',').filter { it.isNotEmpty() }
        wanted.all { want -> parts.any { it.startsWith(want) } }
    }
}

private val marks = Regex("\\p{Mn}+")

private fun plain(text: String): String =
    marks.replace(java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD), "").replace('đ', 'd')
