package io.github.ducanhdz208.glassenger.core

import java.text.Normalizer

/** Where the words of a search stand in what was found, and what a search leaves out. */
object Finds {
    /** Which kinds of messages can be asked for, and what each is called. */
    val kinds = listOf("" to "Any kind", Message.PHOTO to "Photos", Message.VIDEO to "Videos", Message.VOICE to "Voice messages", Message.FILE to "Files", Message.LINK to "Links")

    enum class Since(val title: String, val days: Int) { ALL("Any time", 0), WEEK("Past week", 7), MONTH("Past month", 30), YEAR("Past year", 365) }

    fun sieve(from: String, kind: String, since: Since, now: Long): Sieve = Sieve(from, kind, if (since.days == 0) 0 else now - since.days * 86_400_000L)

    /** The parts of [text] in which one of the [words] stands. As in the engine, neither capitals nor accents count. */
    fun marks(text: String, words: String): List<IntRange> {
        val wanted = plain(words).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (wanted.isEmpty()) return emptyList()
        // For every letter of the plain text the place in the real one that it comes from.
        val bare = StringBuilder()
        val from = ArrayList<Int>()
        var index = 0
        while (index < text.length) {
            val size = Character.charCount(text.codePointAt(index))
            for (letter in plain(text.substring(index, index + size))) {
                bare.append(letter)
                from += index
            }
            index += size
        }
        val found = ArrayList<IntRange>()
        for (word in wanted) {
            var at = bare.indexOf(word)
            while (at >= 0) {
                val last = from[at + word.length - 1]
                var end = last + Character.charCount(text.codePointAt(last))
                // An accent that is written as a sign of its own belongs to the letter before it.
                while (end < text.length && Character.getType(text[end]) == Character.NON_SPACING_MARK.toInt()) end++
                found += from[at] until end
                at = bare.indexOf(word, at + word.length)
            }
        }
        val joined = ArrayList<IntRange>()
        for (one in found.sortedBy { it.first }) {
            val before = joined.lastOrNull()
            if (before != null && one.first <= before.last + 1) joined[joined.lastIndex] = before.first..maxOf(before.last, one.last)
            else joined += one
        }
        return joined
    }

    /** The text from shortly before the first find on, so that it is seen in two lines. */
    fun around(text: String, words: String, before: Int = 32): String {
        val flat = text.replace('\n', ' ')
        val first = marks(flat, words).firstOrNull()?.first ?: return flat
        if (first <= before) return flat
        val start = first - before
        // Not in the middle of a word, if there is a space shortly after.
        val space = flat.indexOf(' ', start)
        val from = if (space in start until first) space + 1 else if (Character.isLowSurrogate(flat[start])) start - 1 else start
        return "…" + flat.substring(from)
    }

    private val accents = Regex("\\p{Mn}+")

    private fun plain(text: String): String = accents.replace(Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD), "").replace('đ', 'd')
}
