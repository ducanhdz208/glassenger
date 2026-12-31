package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.core.EmojiBook
import io.github.ducanhdz208.glassenger.core.Emojis
import io.github.ducanhdz208.glassenger.core.SkinTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmojiBookTest {
    private val all = EmojiBook.groups.flatMap { it.emoji }

    @Test
    fun `the book has the emoji up to Unicode 16, each once`() {
        val bare = all.map { it.replace("\uFE0F", "") }
        assertEquals(emptyList<String>(), bare.groupingBy { it }.eachCount().filter { it.value > 1 }.keys.toList())
        assertEquals(8, EmojiBook.groups.size)
        assertEquals("emoji-test.txt has so many fully qualified ones without a skin tone up to 16.0", 1906, all.size)
        for (group in EmojiBook.groups) assertTrue("${group.name}: ${group.emoji.size}", group.emoji.size in 80..600)
        assertEquals("😀", all.first())
        assertTrue(listOf("❤️", "❤️‍🔥", "🏳️‍🌈", "👨‍👩‍👧‍👦", "🧑‍💻", "#️⃣", "🇻🇳", "🫩", "🫟").all { it in all })
    }

    @Test
    fun `every entry is an emoji sequence`() {
        fun pictured(point: Int) = point >= 0x1F000 || point in 0x2000..0x2BFF || point in setOf(0xA9, 0xAE, 0x3030, 0x303D, 0x3297, 0x3299)
        val joined = setOf(0x200D, 0xFE0F, 0x20E3)
        for (emoji in all) {
            val points = emoji.codePoints().toArray()
            val keycap = points.last() == 0x20E3 && points[0].toChar() in "#*0123456789" && points.size == 3
            assertTrue(emoji, keycap || (pictured(points[0]) && points.all { pictured(it) || it in joined || it in 0xE0020..0xE007F }))
            assertFalse(emoji, points.any { it in 0x1F3FB..0x1F3FF })
        }
    }

    @Test
    fun `a tone stands after each person`() {
        val dark = SkinTone.DARK
        assertEquals("👍🏿", EmojiBook.withTone("👍", dark))
        assertEquals("👍🏿", EmojiBook.withTone("👍🏻", dark))
        assertEquals("✌🏿", EmojiBook.withTone("✌️", dark))
        assertEquals("✌️", EmojiBook.withTone("✌🏿", SkinTone.DEFAULT))
        assertEquals("🧑🏿‍💻", EmojiBook.withTone("🧑‍💻", dark))
        assertEquals("🏋🏿‍♀️", EmojiBook.withTone("🏋️‍♀️", dark))
        assertEquals("🚶🏿‍♂️‍➡️", EmojiBook.withTone("🚶‍♂️‍➡️", dark))
        assertEquals("🧑🏿‍🤝‍🧑🏿", EmojiBook.withTone("🧑‍🤝‍🧑", dark))
        assertEquals("👩🏿‍❤️‍💋‍👨🏿", EmojiBook.withTone("👩‍❤️‍💋‍👨", dark))
        assertEquals("🤝🏿", EmojiBook.withTone("🤝", dark))
        for (none in listOf("❤️", "😂", "👨‍👩‍👧", "🧑‍🧑‍🧒", "👪", "👯", "🤼", "🏳️‍🌈", "🔥", "hi", "")) {
            assertFalse(none, EmojiBook.toneable(none))
            assertEquals(none, EmojiBook.withTone(none, dark))
        }
        assertTrue(EmojiBook.toneable("👋"))
        assertTrue(all.count(EmojiBook::toneable) in 300..400)
    }

    @Test
    fun `the six that are offered are one's own when all are chosen`() {
        val own = listOf("🔥", "🥰", "🤣", "🙏🏿", "🎉", "💯")
        assertEquals(own, Emojis.reactions(own, SkinTone.DARK))
        assertEquals(Emojis.quickReactions(SkinTone.DARK), Emojis.reactions(emptyList(), SkinTone.DARK))
        assertEquals("👍🏿", Emojis.reactions(listOf("🔥"), SkinTone.DARK).last())
    }

    private fun first(words: String, count: Int = 12) = EmojiBook.find(words, count)

    @Test
    fun `emoji are found in English`() {
        assertEquals("❤️", first("heart").first())
        assertEquals("❤️", first("red heart").first())
        assertTrue("😂" in first("laugh", 4))
        assertTrue("🔥" in first("Fire", 3))
        assertTrue("👍" in first("thumbs up", 2))
        assertTrue("🧑‍💻" in first("programmer"))
        assertTrue("🇻🇳" in first("vietnam", 3))
        assertTrue("🇯🇵" in first("japan"))
        // Nothing is said about it but its Unicode name.
        assertTrue("🛗" in first("elevator"))
        assertTrue(first("zzqx").isEmpty())
        assertTrue(first("  ").isEmpty())
    }

    @Test
    fun `emoji are found in Vietnamese with and without accents`() {
        for (word in listOf("cuoi", "cười", "Cười")) assertTrue(word, first(word, 8).containsAll(listOf("😂", "🤣")))
        assertEquals("accents that fit come first", "💒", first("cưới", 1).single())
        assertTrue("😭" in first("khoc", 3))
        assertTrue("🍜" in first("pho", 5))
        assertTrue("🎂" in first("sinh nhật", 3))
        assertTrue("đ counts as d", "🍑" in first("dao", 8))
        assertEquals(first("dong y"), first("DONG  Y"))
        assertTrue("👍" in first("dong y", 3))
        assertTrue("🇻🇳" in first("viet nam", 3))
        assertTrue("🇯🇵" in first("nhật bản", 3))
    }

    @Test
    fun `all words must fit and beginnings come before the middle`() {
        val green = first("tim xanh")
        assertTrue(green.containsAll(listOf("💚", "💙")))
        assertFalse("❤️" in green)
        assertEquals("💜", first("tím").first())
        assertEquals("❤️", first("tim").first())
        val found = first("art", 60)
        assertTrue(found.indexOf("🎨") < found.indexOf("❤️").let { if (it < 0) Int.MAX_VALUE else it })
    }

    @Test
    fun `every emoji can be looked for`() {
        // 🇨🇶 and the like have no name in an older Java, but still say that they are flags.
        assertTrue(EmojiBook.find("flag", 400).size >= 255)
        assertTrue(EmojiBook.find("face", 400).isNotEmpty())
    }
}
