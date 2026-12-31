package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.core.Mention
import io.github.ducanhdz208.glassenger.core.Mentions
import org.junit.Assert.assertEquals
import org.junit.Test

class NamedTest {
    private fun found(text: String, vararg named: Mention) = Mentions.where(text, named.toList()).map { (at, who) -> text.substring(at) + ":" + who.id }

    private val khoi = Mention("1", "Nguyễn Minh Khôi")
    private val minh = Mention("2", "Nguyễn Minh")

    @Test
    fun `a name of several words is named whole`() {
        assertEquals(listOf("@Nguyễn Minh Khôi:1"), found("chào @Nguyễn Minh Khôi nhé", khoi))
        assertEquals(listOf("@Nguyễn Thị Minh Khai:3"), found("@Nguyễn Thị Minh Khai ơi", Mention("3", "Nguyễn Thị Minh Khai")))
    }

    @Test
    fun `the longer name goes before the shorter one that it begins with`() {
        assertEquals(listOf("@Nguyễn Minh Khôi:1", "@Nguyễn Minh:2"), found("@Nguyễn Minh Khôi và @Nguyễn Minh", minh, khoi))
    }

    @Test
    fun `each time counts, and two of one name are told apart by their order`() {
        assertEquals(listOf("@An:5", "@An:5"), found("@An, @An!", Mention("5", "An")))
        assertEquals(listOf("@An:5", "@An:6", "@An:6"), found("@An @An @An", Mention("5", "An"), Mention("6", "An")))
    }

    @Test
    fun `what only begins like a name is none`() {
        assertEquals(emptyList<String>(), found("@Anh and mail@An", Mention("5", "An")))
        assertEquals(listOf("@An:5"), found("@An's book", Mention("5", "An")))
        assertEquals(emptyList<String>(), found("no names here", Mention("5", "An")))
    }

    @Test
    fun `everyone is named like anybody else`() {
        assertEquals(listOf("@everyone:0"), found("@everyone look", Mention("0", "everyone", everyone = true)))
    }

    @Test
    fun `what is sent has one for every time a picked name stands there`() {
        val an = Mention("5", "An")
        assertEquals(listOf(an, khoi, an), Mentions.collect("@An @Nguyễn Minh Khôi @An", listOf(khoi, an, an)))
        assertEquals(listOf(an), Mentions.collect("@An", listOf(an, an)))
        assertEquals(emptyList<Mention>(), Mentions.collect("deleted again", listOf(an)))
    }
}
