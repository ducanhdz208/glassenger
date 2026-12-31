package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.core.Format
import io.github.ducanhdz208.glassenger.core.Format.Kind
import io.github.ducanhdz208.glassenger.core.Format.Style
import io.github.ducanhdz208.glassenger.core.Links
import org.junit.Assert.assertEquals
import org.junit.Test

class FormatTest {
    private val marks = mapOf(Style.BOLD to "B", Style.ITALIC to "I", Style.STRIKE to "S", Style.CODE to "C")

    /** What is shown, with every stretch of a style in brackets behind it, and quotes and code marked. */
    private fun read(text: String, kept: List<IntRange> = emptyList()): String = Format.read(text, kept).joinToString("|") { block ->
        val styles = block.spans.sortedWith(compareBy({ it.range.first }, { it.style })).joinToString("") { "[${marks[it.style]}:${block.text.substring(it.range)}]" }
        val kind = when (block.kind) { Kind.WORDS -> ""; Kind.QUOTE -> "quote "; Kind.CODE -> "code " }
        kind + block.text + styles
    }

    private fun same(text: String) = assertEquals(text, read(text))

    @Test
    fun `the four signs of a line`() {
        assertEquals("bold[B:bold]", read("*bold*"))
        assertEquals("italic[I:italic]", read("_italic_"))
        assertEquals("gone[S:gone]", read("~gone~"))
        assertEquals("x = 1[C:x = 1]", read("`x = 1`"))
        assertEquals("a b c d[B:b][I:c]", read("a *b* _c_ d"))
        assertEquals("two words here[B:two words]", read("*two words* here"))
        assertEquals("(yes), \"no\"![B:yes][I:no]", read("(*yes*), \"_no_\"!"))
    }

    @Test
    fun `signs within words and numbers stay`() {
        same("snake_case_name")
        same("2*3*4")
        same("2 * 3 * 4")
        same("a_b and c_d")
        same("file_name_ here")
        same("tiếng_Việt_có_dấu")
        same("e\u0301_x_") // an accent that stands alone belongs to its letter
        same("1~2~3")
        same("x*y* z")
    }

    @Test
    fun `what is not closed stays as typed`() {
        same("*not closed")
        same("not opened*")
        same("* a list item")
        same("a * b")
        same("*space before the end *")
        same("~5 min, ~10 min")
        same("**double**")
        same("___")
        same("*")
        same("``")
        same("`open")
        same("```open")
        same("``````")
        same("``` ```")
        same("*over\ntwo lines*")
    }

    @Test
    fun `faces are no signs`() {
        same("^_^ haha ^_^")
        same("-_- -_-")
        same("=*")
        same(":* :*")
        same(">_<")
        same(">:(")
    }

    @Test
    fun `emoji may stand inside and beside`() {
        assertEquals("😂😂[B:😂😂]", read("*😂😂*"))
        assertEquals("😂haha[B:haha]", read("😂*haha*"))
        assertEquals("❤️yes❤️[I:yes]", read("❤️_yes_❤️"))
        assertEquals("👍🏻ok[B:ok]", read("👍🏻*ok*"))
        same("1️⃣*x*")
    }

    @Test
    fun `signs within signs`() {
        assertEquals("all of it[B:all of it][I:of]", read("*all _of_ it*"))
        assertEquals("x[B:x][I:x]", read("*_x_*"))
        assertEquals("x *y z*[I:x *y z]", read("_x *y z_*"))
        assertEquals("gone bold[S:gone bold][B:bold]", read("~gone *bold*~"))
    }

    @Test
    fun `nothing counts within code`() {
        assertEquals("*a* _b_[C:*a* _b_]", read("`*a* _b_`"))
        assertEquals("a*b and c[C:a*b]", read("`a*b` and c"))
        assertEquals("x y[B:x y][C:y]", read("*x `y`*"))
    }

    @Test
    fun `a block of code stands by itself`() {
        assertEquals("see|code val a = 1\nval b = 2|done", read("see\n```\nval a = 1\nval b = 2\n```\ndone"))
        assertEquals("code x * y * z", read("```x * y * z```"))
        assertEquals("before |code a| after", read("before ```a``` after"))
        assertEquals("code a|code b", read("```a```\n```b```"))
    }

    @Test
    fun `quotes are lines that begin with the sign`() {
        assertEquals("quote said", read("> said"))
        assertEquals("quote one\ntwo|three", read("> one\n> two\nthree"))
        assertEquals("first|quote then[B:then]|last", read("first\n> *then*\nlast"))
        assertEquals("quote one\n\ntwo", read("> one\n>\n> two"))
        same(">no room")
        same("> ")
        same(">")
        same("a > b")
    }

    @Test
    fun `addresses and names are taken as they are`() {
        val text = "see https://example.com/a_b_c and _this_"
        assertEquals("see https://example.com/a_b_c and this[I:this]", read(text, Links.find(text).map { it.range }))
        val name = "@Lan_*Anh* hi"
        assertEquals(name, read(name, listOf(0..9)))
    }

    @Test
    fun `an address between signs is dressed and can still be tapped`() {
        for (text in listOf("*https://example.com*", "_www.example.com_", "~example.com~", "`https://example.com/a`", "*_example.com_*", "```https://example.com```")) {
            val links = Links.find(text)
            val block = Format.read(text, links.map { it.range }).single()
            assertEquals(text, 1, links.size)
            assertEquals(text, block.text, block.text.substring(block.shown(links[0].range)!!))
        }
    }

    @Test
    fun `places are found again in what is shown`() {
        val block = Format.read("a *bc* d").single()
        assertEquals("a bc d", block.text)
        assertEquals(2..3, block.shown(3..4))
        assertEquals(5..5, block.shown(7..7))
        assertEquals(null, block.shown(2..2))
    }
}
