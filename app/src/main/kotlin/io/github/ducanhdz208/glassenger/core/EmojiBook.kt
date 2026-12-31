package io.github.ducanhdz208.glassenger.core

import java.text.Normalizer
import java.util.Locale

/** Every emoji there is: in groups, to be looked for in English and Vietnamese, and in the skin tones of those that have one. */
object EmojiBook {
    class Group(val name: String, val sign: String, val emoji: List<String>)

    val groups: List<Group> by lazy {
        listOf(
            Group("Smileys and people", "😀", listed(EmojiList.smileys)),
            Group("Animals and nature", "🐻", listed(EmojiList.nature)),
            Group("Food and drink", "🍔", listed(EmojiList.food)),
            Group("Travel and places", "🚗", listed(EmojiList.travel)),
            Group("Activities", "⚽", listed(EmojiList.activities)),
            Group("Objects", "💡", listed(EmojiList.objects)),
            Group("Symbols", "🔣", listed(EmojiList.symbols)),
            Group("Flags", "🏁", listed(EmojiList.flags)),
        )
    }

    private fun listed(words: String): List<String> = words.split(' ', '\n').filter { it.isNotEmpty() }

    /** Each emoji as the book writes it, found without the sign that asks for colour. */
    private val written: Map<String, String> by lazy { groups.flatMap { it.emoji }.associateBy(::uncoloured) }

    private const val JOINER = "\u200D"
    private const val COLOUR = "\uFE0F"
    private val tones = 0x1F3FB..0x1F3FF
    private const val HEART = 0x2764
    private const val HANDSHAKE = 0x1F91D

    private fun uncoloured(emoji: String) = emoji.replace(COLOUR, "")

    // Skin tones

    /** Unicode's Emoji_Modifier_Base: what has a skin. */
    private val skinned: Set<Int> by lazy {
        ("261D 26F9 270A-270D 1F385 1F3C2-1F3C4 1F3C7 1F3CA-1F3CC 1F442-1F443 1F446-1F450 1F466-1F469 1F46B-1F46E 1F470-1F478 1F47C " +
            "1F481-1F483 1F485-1F487 1F48F 1F491 1F4AA 1F574-1F575 1F57A 1F590 1F595-1F596 1F645-1F647 1F64B-1F64F 1F6A3 1F6B4-1F6B6 " +
            "1F6C0 1F6CC 1F90C 1F90F 1F918-1F91F 1F926 1F930-1F939 1F93D-1F93E 1F977 1F9B5-1F9B6 1F9B8-1F9B9 1F9BB 1F9CD-1F9CF " +
            "1F9D1-1F9DD 1FAC3-1FAC5 1FAF0-1FAF8").split(' ').flatMapTo(HashSet()) {
            val ends = it.split('-').map { end -> end.toInt(16) }
            ends.first()..ends.last()
        }
    }

    fun stripTone(emoji: String): String {
        if ('\uD83C' !in emoji) return emoji
        val bare = StringBuilder()
        var at = 0
        while (at < emoji.length) {
            val point = emoji.codePointAt(at)
            if (point !in tones) bare.appendCodePoint(point)
            at += Character.charCount(point)
        }
        return bare.toString()
    }

    /** Which of the joined parts of an emoji take the tone, or null where none does. */
    private fun skin(parts: List<String>): BooleanArray? {
        val first = IntArray(parts.size) { if (parts[it].isEmpty()) 0 else parts[it].codePointAt(0) }
        val takes = BooleanArray(parts.size) { first[it] in skinned }
        if (parts.size > 1) {
            val hands = HANDSHAKE in first
            // A family has one colour for all: only those who hold hands or love each other have their own.
            if (takes.indices.count { takes[it] && first[it] != HANDSHAKE } > 1 && !hands && HEART !in first) return null
            // 🧑‍🤝‍🧑: the two have a skin, the hands between them none of their own.
            if (hands) for (i in takes.indices) if (first[i] == HANDSHAKE) takes[i] = false
        }
        return takes.takeIf { true in it }
    }

    fun toneable(emoji: String): Boolean = skin(stripTone(emoji).split(JOINER)) != null

    /** [emoji] with the skin of [tone], whatever it had before. What has no skin stays as it is. */
    fun withTone(emoji: String, tone: SkinTone): String {
        val bare = stripTone(emoji)
        if (skin(bare.split(JOINER)) == null) return emoji
        val full = written[uncoloured(bare)] ?: bare
        if (tone.modifier.isEmpty()) return full
        val parts = full.split(JOINER)
        val takes = skin(parts) ?: return emoji
        return parts.indices.joinToString(JOINER) { i ->
            val part = parts[i]
            if (!takes[i]) return@joinToString part
            // The tone stands right after the person, in the place of the sign for colour.
            val person = Character.charCount(part.codePointAt(0))
            part.substring(0, person) + tone.modifier + part.substring(person).removePrefix(COLOUR)
        }
    }

    // Search

    /** One emoji and what it is looked for by: whole [phrases] and their single [words] without accents, and [marked] words with them. */
    private class Known(val emoji: String, val phrases: List<String>, val words: List<String>, val marked: List<String>)

    /** The most used ones first, in the order of [EmojiWords], then all others as in the book. */
    private val known: List<Known> by lazy {
        val told = LinkedHashMap<String, MutableList<String>>()
        for (table in listOf(EmojiWords.feelings, EmojiWords.people, EmojiWords.nature, EmojiWords.food, EmojiWords.places, EmojiWords.things, EmojiWords.signs, EmojiWords.newest)) {
            for (line in table.lineSequence()) {
                val fields = line.split('|')
                if (fields.size < 2) continue
                val emoji = written[uncoloured(fields[0])] ?: continue
                told.getOrPut(emoji) { ArrayList() } += fields.drop(1).flatMap { it.split(',') }.map { it.trim() }
            }
        }
        for (emoji in written.values) told.getOrPut(emoji) { ArrayList() }
        told.map { (emoji, phrases) ->
            val all = (phrases + named(emoji)).map { Normalizer.normalize(it.lowercase(Locale.ROOT), Normalizer.Form.NFC) }.filter { it.isNotEmpty() }.distinct()
            val bare = all.map(::plain)
            Known(emoji, bare, bare.flatMap { it.split(' ') }.distinct(), all.flatMap { it.split(' ') }.distinct())
        }
    }

    private val parts = mapOf("gbeng" to listOf("england", "cờ anh", "nước anh"), "gbsct" to listOf("scotland"), "gbwls" to listOf("wales", "xứ wales"))

    /** What Unicode or the country calls it. */
    private fun named(emoji: String): List<String> {
        val points = ArrayList<Int>()
        var at = 0
        while (at < emoji.length) {
            val point = emoji.codePointAt(at)
            points += point
            at += Character.charCount(point)
        }
        // A country's flag is two letters, which Unicode only calls by these.
        if (points.size == 2 && points.all { it in 0x1F1E6..0x1F1FF }) {
            val code = points.map { 'A' + (it - 0x1F1E6) }.joinToString("")
            val country = runCatching { Locale.Builder().setRegion(code).build() }.getOrNull() ?: return listOf("flag", "cờ")
            return listOf("flag", "cờ") + listOf(Locale.ENGLISH, Locale.forLanguageTag("vi")).map { country.getDisplayCountry(it) }.filter { it != code }
        }
        val tags = points.filter { it in 0xE0061..0xE007A }.map { (it - 0xE0000).toChar() }.joinToString("")
        if (tags.isNotEmpty()) return listOf("flag", "cờ") + parts[tags].orEmpty()
        return listOf(points.filter { it != 0x200D && it != 0xFE0F }.mapNotNull { Character.getName(it) }.joinToString(" "))
    }

    private val marks = Regex("\\p{Mn}+")

    private fun plain(text: String): String = marks.replace(Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD), "").replace('đ', 'd')

    private class Hit(val emoji: String, val inside: Int, val score: Int)

    /**
     * The emoji that fit all of [words], the best first: words that begin with what was written before words that only contain it, whole
     * words and phrases before beginnings, and among equals the more used one. Accents don't count, but those that fit help.
     */
    fun find(words: String, limit: Int = 60): List<String> {
        val asked = Normalizer.normalize(words.lowercase(Locale.ROOT), Normalizer.Form.NFC).split(' ', '\n').filter { it.isNotEmpty() }
        if (asked.isEmpty()) return emptyList()
        val wanted = asked.map(::plain)
        val whole = wanted.joinToString(" ")
        val hits = ArrayList<Hit>()
        each@ for (one in known) {
            var inside = 0
            var score = 0
            for ((i, want) in wanted.withIndex()) {
                val best = when {
                    want in one.words -> 4
                    one.words.any { it.startsWith(want) } -> 3
                    // One or two letters are in nearly every word.
                    want.length > 2 && one.words.any { want in it } -> 1
                    else -> continue@each
                }
                if (best == 1) inside++
                score += best
                if (asked[i] != want && one.marked.any { it.startsWith(asked[i]) }) score += 3
            }
            score += when {
                whole in one.phrases -> 6
                one.phrases.any { it.startsWith(whole) } -> 3
                else -> 0
            }
            hits += Hit(one.emoji, inside, score)
        }
        // A sort that keeps the order of equals.
        return hits.sortedWith(compareBy<Hit> { it.inside }.thenByDescending { it.score }).take(limit).map { it.emoji }
    }
}
