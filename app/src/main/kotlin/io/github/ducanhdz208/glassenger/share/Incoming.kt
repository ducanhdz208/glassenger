package io.github.ducanhdz208.glassenger.share

import android.content.Context
import android.content.Intent
import android.net.Uri

/** What another app has shared with Glassenger and was not sent yet. [chat] is the one that was tapped in the share sheet of the phone. */
data class Incoming(val text: String, val files: List<Uri>, val chat: String? = null) {
    val empty: Boolean get() = text.isEmpty() && files.isEmpty()

    companion object {
        /** Null if the intent shares nothing at all. What may not be taken is left out, so the result can be [empty]. */
        fun of(context: Context, intent: Intent): Incoming? {
            if (intent.action != Intent.ACTION_SEND && intent.action != Intent.ACTION_SEND_MULTIPLE) return null
            // The extras are whatever the other app put there. Something that can't be unpacked must not end Glassenger.
            return runCatching { read(context, intent) }.getOrDefault(Incoming("", emptyList()))
        }

        private fun read(context: Context, intent: Intent): Incoming {
            val extras = intent.extras
            @Suppress("DEPRECATION") // one piece of text, or a list of them
            val said = when (val value = extras?.get(Intent.EXTRA_TEXT)) {
                is CharSequence -> value.toString()
                is List<*> -> value.filterIsInstance<CharSequence>().joinToString("\n")
                else -> ""
            }
            // One file, or a list of them, whichever of the two actions it came with.
            @Suppress("DEPRECATION")
            val streams = when (val value = extras?.get(Intent.EXTRA_STREAM)) {
                is Uri -> listOf(value)
                is List<*> -> value.filterIsInstance<Uri>()
                else -> emptyList()
            }
            val clip = intent.clipData?.let { data -> List(data.itemCount.coerceAtMost(MOST), data::getItemAt) }.orEmpty()
            // A browser puts a small picture of the page into the clip of a link. That is not what was shared.
            val named = streams.ifEmpty { if (intent.type?.startsWith("text/") == true && said.isNotBlank()) emptyList() else clip.mapNotNull { it.uri } }
            val files = named.distinct().filter { mayTake(context, it) }.take(MOST)
            val text = said.ifBlank { if (named.isEmpty()) clip.mapNotNull { it.text }.joinToString("\n") else "" }
            return Incoming(words(text, extras?.getCharSequence(Intent.EXTRA_SUBJECT)?.toString(), named.isNotEmpty()), files)
        }

        private const val MOST = 100
    }
}

internal fun mayTake(context: Context, uri: Uri): Boolean =
    mayTake(uri.scheme, uri.authority, context.packageName) &&
        // Also one of Glassenger's own that goes by another name.
        context.packageManager.resolveContentProvider(uri.authority.orEmpty().substringAfterLast('@'), 0)?.packageName != context.packageName

/**
 * Only content:// is taken, and nothing that Glassenger hands out itself. A file:// path can name Glassenger's private files, and so can its own
 * FileProvider: another app could otherwise make Glassenger send them to somebody. [own] is the name of Glassenger's package.
 */
internal fun mayTake(scheme: String?, authority: String?, own: String): Boolean {
    if (scheme != "content" || authority == null) return false
    // "10@name" means the same place as "name", for Android as well.
    val name = authority.substringAfterLast('@')
    return name.isNotEmpty() && name != own && !name.startsWith("$own.")
}

/** The message that the text and the subject make. A subject is only added where it says something that the text does not. */
internal fun words(text: String?, subject: String?, files: Boolean): String {
    val said = text.orEmpty().trim()
    val about = subject.orEmpty().trim()
    return when {
        // Beside a file the subject is mostly its name, or that of the app.
        files || about.isEmpty() || said.contains(about, ignoreCase = true) -> said
        said.isEmpty() -> about
        else -> "$about\n$said"
    }.take(MOST_WORDS)
}

/** As long as a message of Messenger may be. */
private const val MOST_WORDS = 20_000
