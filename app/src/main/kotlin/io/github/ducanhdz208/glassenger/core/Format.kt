package io.github.ducanhdz208.glassenger.core

import androidx.compose.runtime.Immutable

/**
 * The signs with which Messenger dresses words: *bold*, _italic_, ~struck~, `code`, ``` around a block of code and > before a quote. Only
 * what is shown leaves the signs out; the words themselves stay as they were typed, to be copied, changed and searched. Where a sign may
 * only be meant as itself, as in snake_case or 2*3*4, or where nothing closes it, it stays.
 */
object Format {
    enum class Style { BOLD, ITALIC, STRIKE, CODE }

    enum class Kind { WORDS, QUOTE, CODE }

    /** [range] is in [Block.text]. */
    @Immutable
    data class Span(val style: Style, val range: IntRange)

    /** A stretch of one kind. [from] says for each letter of [text] where it stands in what was typed. */
    @Immutable
    class Block(val kind: Kind, val text: String, val spans: List<Span>, private val from: IntArray) {
        /** Where what was typed at [typed] is shown in [text], or null if nothing of it is shown here. */
        fun shown(typed: IntRange): IntRange? {
            var start = from.binarySearch(typed.first)
            if (start < 0) start = -start - 1
            var end = from.binarySearch(typed.last)
            if (end < 0) end = -end - 2
            return if (start <= end) start..end else null
        }
    }

    private const val FENCE = "```"

    /** [kept] are stretches that are taken as they are, such as addresses and names: no sign in them counts. */
    fun read(text: String, kept: List<IntRange> = emptyList()): List<Block> {
        val held = BooleanArray(text.length)
        for (range in kept) for (at in range) if (at in held.indices) held[at] = true
        val blocks = ArrayList<Block>()
        var from = 0
        for (fence in fences(text, held)) {
            words(text, from, fence.first, held, blocks)
            code(text, fence, blocks)
            from = fence.last + 1
            // The line break after a block is only there to set it apart.
            if (from < text.length && text[from] == '\n') from++
        }
        words(text, from, text.length, held, blocks)
        if (blocks.isEmpty()) blocks += Block(Kind.WORDS, text, emptyList(), IntArray(text.length) { it })
        return blocks
    }

    /** Every stretch from ``` to ``` with something in between, the signs included. */
    private fun fences(text: String, held: BooleanArray): List<IntRange> {
        val found = ArrayList<IntRange>()
        var at = 0
        while (at < text.length) {
            val open = text.indexOf(FENCE, at)
            if (open < 0) break
            if (held[open] || open > 0 && !text[open - 1].isWhitespace()) {
                at = open + 1
                continue
            }
            val close = text.indexOf(FENCE, open + FENCE.length)
            if (close < 0) break
            if (text.substring(open + FENCE.length, close).isBlank()) {
                at = close + FENCE.length
                continue
            }
            found += open until close + FENCE.length
            at = close + FENCE.length
        }
        return found
    }

    private fun code(text: String, fence: IntRange, into: MutableList<Block>) {
        var start = fence.first + FENCE.length
        var end = fence.last + 1 - FENCE.length
        if (text[start] == '\n') start++
        if (end > start && text[end - 1] == '\n') end--
        into += Block(Kind.CODE, text.substring(start, end), emptyList(), IntArray(end - start) { start + it })
    }

    /** What lies between two blocks of code: quotes, which are lines that begin with "> ", and all other lines. */
    private fun words(text: String, start: Int, stop: Int, held: BooleanArray, into: MutableList<Block>) {
        var end = stop
        // The line break before a block of code is only there to set it apart.
        if (end < text.length && end > start && text[end - 1] == '\n') end--
        if (end <= start) return
        val lines = ArrayList<IntRange>()
        var line = start
        for (at in start..end) if (at == end || text[at] == '\n') {
            lines += line until at
            line = at + 1
        }
        fun quoted(one: IntRange) = !one.isEmpty() && text[one.first] == '>' && !held[one.first] && (one.first == one.last || text[one.first + 1] == ' ')
        var first = 0
        while (first < lines.size) {
            val quote = quoted(lines[first])
            var last = first
            while (last + 1 < lines.size && quoted(lines[last + 1]) == quote) last++
            val run = lines.subList(first, last + 1)
            // A lone ">" with nothing behind it is only that.
            val really = quote && run.any { it.first + 2 <= it.last }
            into += block(text, run, if (really) Kind.QUOTE else Kind.WORDS, held)
            first = last + 1
        }
    }

    private fun block(text: String, lines: List<IntRange>, kind: Kind, held: BooleanArray): Block {
        val hidden = HashSet<Int>()
        val styled = ArrayList<Pair<Style, IntRange>>() // in what was typed
        val from = ArrayList<Int>()
        for ((index, line) in lines.withIndex()) {
            val begin = if (kind == Kind.QUOTE) minOf(line.first + 2, line.last + 1) else line.first
            inline(text, begin, line.last + 1, held, hidden, styled)
            if (index > 0) from += line.first - 1 // the line break before it
            for (at in begin..line.last) if (at !in hidden) from += at
        }
        val places = from.toIntArray()
        val shown = buildString(places.size) { for (at in places) append(text[at]) }
        val block = Block(kind, shown, emptyList(), places)
        val spans = styled.mapNotNull { (style, typed) -> block.shown(typed)?.let { Span(style, it) } }
        return Block(kind, shown, spans, places)
    }

    /** The signs of one line, from [start] to before [end]. No sign reaches over the end of its line. */
    private fun inline(text: String, start: Int, end: Int, held: BooleanArray, hidden: MutableSet<Int>, styled: MutableList<Pair<Style, IntRange>>) {
        val literal = BooleanArray(end - start)
        // Code first: nothing in it counts.
        var at = start
        while (at < end) {
            // Two or more of them side by side are no pair, see [fences] for three.
            if (text[at] == '`' && !held[at] && (at == start || text[at - 1] != '`') && mayOpen(text, at, start, end)) {
                var close = at + 2
                while (close < end && !(text[close] == '`' && !held[close] && (close + 1 >= end || text[close + 1] != '`') && mayClose(text, close, start, end))) close++
                if (close < end) {
                    hidden += at
                    hidden += close
                    for (inside in at..close) literal[inside - start] = true
                    styled += Style.CODE to (at + 1 until close)
                    at = close + 1
                    continue
                }
            }
            at++
        }
        val open = ArrayList<Int>()
        for (place in start until end) {
            val sign = text[place]
            if ((sign != '*' && sign != '_' && sign != '~') || held[place] || literal[place - start]) continue
            if (mayClose(text, place, start, end)) {
                val match = open.indexOfLast { text[it] == sign }
                if (match >= 0 && says(text, open[match] + 1, place)) {
                    hidden += open[match]
                    hidden += place
                    styled += style(sign) to (open[match] + 1 until place)
                    while (open.size > match) open.removeAt(open.lastIndex) // what was opened within and not closed stays as typed
                    continue
                }
            }
            if (mayOpen(text, place, start, end)) open += place
        }
    }

    private fun style(sign: Char) = when (sign) { '*' -> Style.BOLD; '_' -> Style.ITALIC; else -> Style.STRIKE }

    /** Between two signs stands something to dress, not only other signs: "-_- -_-" is two faces. */
    private fun says(text: String, start: Int, end: Int): Boolean {
        var at = start
        while (at < end) {
            val point = text.codePointAt(at)
            if (Character.isLetterOrDigit(point) || Character.getType(point) == Character.OTHER_SYMBOL.toInt()) return true
            at += Character.charCount(point)
        }
        return false
    }

    private fun mayOpen(text: String, at: Int, start: Int, end: Int): Boolean {
        val next = at + 1
        // Two of a sign side by side are none.
        if (next >= end || text[next].isWhitespace() || text[next] == text[at]) return false
        if (at == start) return true
        if (text[at - 1] == text[at]) return false
        return apart(before(text, at, start))
    }

    private fun mayClose(text: String, at: Int, start: Int, end: Int): Boolean {
        if (at <= start || text[at - 1].isWhitespace() || text[at - 1] == text[at]) return false
        val next = at + 1
        return next >= end || text[next] != text[at] && apart(text.codePointAt(next))
    }

    /** The sign before [at], without what only changes the look of the one before it, such as an accent that stands alone. */
    private fun before(text: String, at: Int, start: Int): Int {
        var end = at
        while (end > start) {
            val point = text.codePointBefore(end)
            val kind = Character.getType(point)
            if (kind != Character.NON_SPACING_MARK.toInt() && kind != Character.ENCLOSING_MARK.toInt() && kind != Character.COMBINING_SPACING_MARK.toInt()) return point
            end -= Character.charCount(point)
        }
        return ' '.code
    }

    /** Whether [point] can stand right outside a pair of signs: room, punctuation, an emoji or another sign, but no letter and no number. */
    private fun apart(point: Int): Boolean {
        if (Character.isWhitespace(point) || point == '~'.code || point == '`'.code || point in 0x1F3FB..0x1F3FF) return true // the last: a skin of an emoji
        return when (Character.getType(point).toByte()) {
            Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION, Character.START_PUNCTUATION, Character.END_PUNCTUATION,
            Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION, Character.OTHER_PUNCTUATION, Character.OTHER_SYMBOL,
            -> true
            else -> false
        }
    }
}
