package io.github.ducanhdz208.glassenger.core

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A picture, video, voice message or file that goes out. [file] and [poster] are paths, see outgoing.go. */
@Immutable
@Serializable
data class Piece(
    val kind: String,
    val file: String,
    val mime: String = "",
    val name: String = "",
    /** A JPEG that stands for a video. */
    val poster: String = "",
    val wave: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val duration: Long = 0,
    /** Whether the engine may take the file for itself, because nobody else needs it. */
    val gift: Boolean = false,
    /** Whoever gets it may look at it one time. */
    val once: Boolean = false,
)

/** Where a file lies on the phone, or why it could not be fetched. */
data class Fetched(val path: String? = null, val problem: String = "")

/** The part of [Messenger] for what messages carry besides words. */
interface Carrier {
    /** By the ID of the message: how much of a hundred was sent or fetched, or -1 where nobody knows. What is done is not in it. */
    val progress: StateFlow<Map<String, Int>>

    /** They arrive in this order, the first one as the answer to [replyTo], and [words] with them or right behind. Null when they are in the chat, otherwise what to tell the person. */
    suspend fun sendMedia(chat: String, pieces: List<Piece>, words: String = "", replyTo: String = "", mentions: List<Mention> = emptyList()): String?

    /** Fetches the whole voice message, video, file or picture. */
    suspend fun file(chat: String, message: String): Fetched

    /** The same if it is on the phone already, otherwise null. */
    suspend fun kept(chat: String, message: String): String?

    /** Stops what is being sent or fetched. */
    fun cancel(chat: String, message: String)

    /** How large a file may be in this chat. */
    suspend fun mostBytes(chat: String): Long

    companion object {
        /** What [file] says when somebody has stopped it, see files.go. */
        const val STOPPED = "Stopped"
    }
}

/** Loudness as the engine writes it: one letter per moment from 0 to v, see drawWave in details.go. */
object Wave {
    /** As many as mautrix-meta sends of a long voice message. */
    const val MOST = 300

    /** [count] bars from 0 to 1, or an empty list where nothing is known. */
    fun bars(wave: String, count: Int): List<Float> {
        val values = wave.map { Character.digit(it, 32) }
        if (values.size < 2 || values.any { it < 0 } || count <= 0) return emptyList()
        return resample(values.map { it / 31f }, count)
    }

    /** The other way round. The loudest moment becomes v. */
    fun write(loud: List<Float>): String {
        val most = loud.maxOrNull() ?: 0f
        if (loud.size < 2 || most <= 0f) return ""
        return resample(loud, minOf(loud.size, MOST)).joinToString("") { (it.coerceAtLeast(0f) / most * 31).roundToInt().toString(32) }
    }

    /** Where nothing is known, a calm line that is the same each time. */
    fun calm(count: Int): List<Float> = List(count) { 0.22f + 0.1f * ((it * 7) % 5) / 4f }

    /** Fewer values keep the loudest of each part, more are drawn as steps. */
    private fun resample(values: List<Float>, count: Int): List<Float> = List(count) { i ->
        val from = i * values.size / count
        val to = max(from + 1, (i + 1) * values.size / count)
        (from until to).maxOf { values[it] }
    }
}

/** Lengths, sizes and names in words. */
object Measure {
    fun clock(millis: Long): String {
        val seconds = (millis.coerceAtLeast(0) + 500) / 1000
        val minutes = seconds / 60
        return if (minutes < 60) "%d:%02d".format(Locale.ROOT, minutes, seconds % 60) else "%d:%02d:%02d".format(Locale.ROOT, minutes / 60, minutes % 60, seconds % 60)
    }

    fun size(bytes: Long): String = when {
        bytes <= 0 -> ""
        bytes < 1000 -> "$bytes B"
        bytes < 999_500 -> "${(bytes / 1000.0).roundToInt()} KB"
        bytes < 9_950_000 -> "%.1f MB".format(Locale.ROOT, bytes / 1e6)
        bytes < 999_500_000 -> "${(bytes / 1e6).roundToInt()} MB"
        else -> "%.1f GB".format(Locale.ROOT, bytes / 1e9)
    }

    /** "PDF" for notes.pdf. */
    fun ending(name: String, mime: String): String {
        val own = name.substringAfterLast('.', "")
        return (own.ifEmpty { mime.substringAfter('/', "").substringBefore(';').substringAfterLast('.').removePrefix("x-") }).takeIf { it.length in 1..5 && it.all(Char::isLetterOrDigit) }?.uppercase(Locale.ROOT).orEmpty()
    }

    /** What Glassenger does not open by itself, because it could do anything: apps and what runs like one, also pages of the web with scripts in them. */
    fun runs(name: String, mime: String): Boolean = suffix(name) in RUNNING_ENDINGS || bare(mime) in RUNNING_KINDS

    /** What a file is handed on as. It goes by the ending, which other apps go by too, and only then by what the sender said. */
    fun type(name: String, mime: String, byEnding: (String) -> String?): String =
        suffix(name).takeIf { it.isNotEmpty() }?.let(byEnding) ?: bare(mime).takeIf { '/' in it } ?: "*/*"

    /** A name under which a file can lie in a folder, whatever its sender called it. */
    fun fileName(name: String): String {
        // Dots and spaces at the end are left out by some, so they would hide what a file is. A name of dots alone means a folder.
        val plain = whole(name.trimStart()).replace(Regex("[^A-Za-z0-9._-]"), "_")
        if (plain.length <= LONGEST_NAME) return plain.ifEmpty { "file" }
        val tail = plain.substringAfterLast('.', "").let { if (it.isEmpty() || it.length > 16) "" else ".$it" }
        return plain.take(LONGEST_NAME - tail.length) + tail
    }

    private fun whole(name: String) = name.trimEnd { it == '.' || it.isWhitespace() }
    private fun suffix(name: String) = whole(name).substringAfterLast('.', "").lowercase(Locale.ROOT)

    /** A kind of file without what may stand behind it. */
    fun bare(mime: String): String = mime.substringBefore(';').trim().lowercase(Locale.ROOT)

    private const val LONGEST_NAME = 120
    private val RUNNING_ENDINGS = setOf("apk", "apks", "xapk", "apkm", "apex", "aab", "dex", "jar", "so", "sh", "js", "mjs", "htm", "html", "shtml", "xht", "xhtml", "mht", "mhtml", "svg", "svgz")
    private val RUNNING_KINDS = setOf(
        "application/vnd.android.package-archive", "application/vnd.apk", "application/x-apk", "application/java-archive", "application/x-java-archive", "application/x-sh", "application/x-shellscript", "text/x-sh", "text/x-shellscript",
        "text/html", "application/xhtml+xml", "image/svg+xml", "multipart/related", "application/x-mimearchive", "text/javascript", "application/javascript", "application/x-javascript",
    )
}

/** What is left of a video that is to be sent: from and to in thousandths of a second, and whether without its sound. */
data class Cut(val from: Long, val to: Long, val mute: Boolean = false) {
    val length: Long get() = to - from

    /** Whether it is all of a video that is [millis] long, so that there is nothing to do. */
    fun whole(millis: Long): Boolean = !mute && from <= 0 && to >= millis

    /** The left or the right end drawn to [at]. At least [LEAST] stays between them. */
    fun dragged(left: Boolean, at: Long, millis: Long): Cut {
        val room = min(LEAST, millis)
        return if (left) copy(from = at.coerceIn(0, to - room)) else copy(to = at.coerceIn(from + room, millis))
    }

    companion object {
        const val LEAST = 1_000L
    }
}

/** The stickers that are kept on the phone, the latest first. */
@Serializable
data class Shelved(val recent: List<Picked> = emptyList(), val favourites: List<Picked> = emptyList()) {
    val all: List<Picked> get() = recent + favourites

    fun used(one: Picked) = copy(recent = (listOf(one) + recent.filter { it.id != one.id }).take(RECENT))

    fun favoured(one: Picked, on: Boolean) = copy(favourites = (if (on) listOf(one) else emptyList()) + favourites.filter { it.id != one.id })

    fun isFavourite(one: Picked) = favourites.any { it.id == one.id }

    companion object {
        const val RECENT = 24
    }
}

/** Speaking while the button is held. */
object Holding {
    enum class Way { HELD, CANCEL, LOCK }

    /** Where a finger that has moved by [dx] and [dy] has got to: far enough to the left throws it away, far enough up lets go of it. */
    fun way(dx: Float, dy: Float, left: Float, up: Float): Way = when {
        dx <= -left && -dx >= -dy -> Way.CANCEL
        dy <= -up -> Way.LOCK
        else -> Way.HELD
    }

    /** Shorter than this and nothing was said. */
    const val LEAST = 600L
}

/**
 * Which of [count] things that go out carries the words. In an encrypted chat they follow as a message of their own, so they are given with the
 * last one, or they would stand between the pictures.
 */
fun wordsGoWith(count: Int, encrypted: Boolean): Int = if (encrypted) count - 1 else 0

/** The next voice message, if nothing else was said in between. */
fun voiceAfter(messages: List<Message>, current: Message): Message? {
    val at = messages.indexOfFirst { it.key == current.key }
    if (at < 0) return null
    return messages.drop(at + 1).firstOrNull { it.kind != Message.INFO }?.takeIf { it.kind == Message.VOICE && it.state != Message.FAILED }
}
