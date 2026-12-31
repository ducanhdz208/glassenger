package io.github.ducanhdz208.glassenger.core

import java.text.Normalizer

data class ActiveMention(val start: Int, val end: Int, val query: String)

data class MentionCandidate(
    val id: String,
    val name: String,
    val secondary: String = "",
    val picture: String = "",
    val everyone: Boolean = false,
)

/** Handles @mention detection, Vietnamese accent-insensitive filtering, and insertion. */
object Mentions {
    private val marks = Regex("\\p{Mn}+")

    private fun normalize(text: String): String =
        marks.replace(Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD), "").replace('đ', 'd')

    /**
     * Finds an active `@query` immediately before [cursor], or null if the cursor is not in a mention token. What follows somebody of
     * [picked] is no part of their name any more.
     */
    fun active(text: CharSequence, cursor: Int, picked: List<Mention> = emptyList()): ActiveMention? {
        val end = cursor.coerceIn(0, text.length)
        var i = end - 1
        while (i >= 0) {
            val ch = text[i]
            if (ch == '@') {
                if (i > 0 && !text[i - 1].isWhitespace()) return null
                val query = text.subSequence(i + 1, end).toString()
                if (query.length > 32 || '\n' in query || picked.any { query.startsWith("${it.name} ") }) return null
                return ActiveMention(i, end, query)
            }
            if (ch == '\n' || ch == '\r') return null
            if (end - i > 33) return null
            i--
        }
        return null
    }

    /** Returns matching people (plus `@everyone` in groups) for the active `@query`. */
    fun candidates(members: List<Member>, group: Boolean, query: String): List<MentionCandidate> {
        val needle = normalize(query.trim())
        val out = ArrayList<MentionCandidate>(members.size + 1)
        if (group && (needle.isEmpty() || "everyone".startsWith(needle))) {
            out += MentionCandidate(id = "0", name = "everyone", secondary = "Notify everyone in this group", everyone = true)
        }
        for (m in members) {
            if (m.me) continue
            val display = m.nick.ifBlank { m.name }.trim()
            if (display.isEmpty()) continue
            val matches = needle.isEmpty() || matchesQuery(display, needle) || (m.name.isNotBlank() && matchesQuery(m.name, needle))
            if (matches) {
                val sub = if (m.nick.isNotBlank() && m.name.isNotBlank() && m.nick != m.name) m.name else ""
                out += MentionCandidate(id = m.id, name = display, secondary = sub, picture = m.picture)
            }
        }
        return out
    }

    private fun matchesQuery(source: String, needle: String): Boolean {
        val plain = normalize(source)
        if (plain.startsWith(needle) || plain.contains(needle)) return true
        val words = plain.split(' ', '-', ',').filter { it.isNotEmpty() }
        return needle.split(' ').filter { it.isNotEmpty() }.all { want -> words.any { it.startsWith(want) } }
    }

    /** Replaces the active `@query` with `@Name ` and returns the new text and cursor index. */
    fun apply(text: String, active: ActiveMention, pick: MentionCandidate): Pair<String, Int> {
        val inserted = "@${pick.name} "
        val updated = text.substring(0, active.start) + inserted + text.substring(active.end)
        return updated to (active.start + inserted.length)
    }

    /**
     * Where the named people stand in [text], each time they do. A longer name goes before a shorter one that it begins with. Of two
     * people of the same name the first one named is the first one meant.
     */
    fun where(text: String, mentions: List<Mention>): List<Pair<IntRange, Mention>> {
        if (mentions.isEmpty() || '@' !in text) return emptyList()
        val named = mentions.filter { it.everyone || it.name.isNotBlank() }.groupBy { if (it.everyone) "@everyone" else "@${it.name}" }
        val found = ArrayList<Pair<IntRange, Mention>>()
        for (token in named.keys.sortedByDescending { it.length }) {
            val whom = named.getValue(token)
            var at = text.indexOf(token)
            var time = 0
            while (at >= 0) {
                val end = at + token.length
                val alone = (at == 0 || !Character.isLetterOrDigit(text.codePointBefore(at))) && (end == text.length || !Character.isLetterOrDigit(text.codePointAt(end)))
                if (alone && found.none { at <= it.first.last && end > it.first.first }) found += (at until end) to whom[minOf(time++, whom.lastIndex)]
                at = text.indexOf(token, at + 1)
            }
        }
        return found.sortedBy { it.first.first }
    }

    /** One of the picked for every time their name stands in [text], in the order in which they stand there: the engine goes by that. */
    fun collect(text: String, picked: List<Mention>): List<Mention> = where(text, picked).map { it.second }
}
