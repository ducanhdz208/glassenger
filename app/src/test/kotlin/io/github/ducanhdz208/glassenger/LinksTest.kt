package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.core.Links
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinksTest {
    private fun targets(text: String) = Links.find(text).map { it.target }

    @Test
    fun `addresses of the web end where the sentence begins again`() {
        assertEquals(listOf("https://example.com/a?b=1"), targets("look at https://example.com/a?b=1."))
        assertEquals(listOf("https://example.com/a_(b)"), targets("(see https://example.com/a_(b))"))
        assertEquals(listOf("https://www.example.com"), targets("www.example.com, please"))
        assertEquals(listOf("https://example.com/places"), targets("on example.com/places!"))
        assertEquals(listOf("https://a.example.com", "https://example.vn"), targets("a.example.com or example.vn"))
        assertEquals(listOf("https://example.com/A"), targets("Https://example.com/A"))
    }

    @Test
    fun `what only looks like an address is none`() {
        assertEquals(emptyList<String>(), targets("ok.and then"))
        assertEquals(emptyList<String>(), targets("version 1.5.4 is out... at 3.30"))
        assertEquals(emptyList<String>(), targets("haha=)))"))
    }

    @Test
    fun `people are written to`() {
        assertEquals(listOf("mailto:some.one@example.com"), targets("write to some.one@example.com."))
        assertEquals(emptyList<String>(), targets("@someone hello"))
    }

    @Test
    fun `people are called`() {
        assertEquals(listOf("tel:0555010199"), targets("0555 010 199"))
        assertEquals(listOf("tel:0555010199"), targets("call 0555.010.199, ok?"))
        assertEquals(listOf("tel:+15550100199"), targets("+1 (555) 010-0199"))
        assertEquals(listOf("tel:+84555010199"), targets("+84 555 010 199"))
        assertEquals(listOf("tel:0555010199"), targets("0555010199"))
    }

    @Test
    fun `dates and amounts are no telephone numbers`() {
        assertEquals(emptyList<String>(), targets("01-01-2026 12:30"))
        assertEquals(emptyList<String>(), targets("01/02/2026 and 03/04/2026"))
        assertEquals(emptyList<String>(), targets("it costs 1.500.000.000"))
        assertEquals(emptyList<String>(), targets("order 123456789012"))
    }

    @Test
    fun `a tap hands on only the web, mail and telephone`() {
        for (link in listOf("https://example.com/a", "HTTP://example.com", "mailto:a@example.com", "tel:+15550100199")) assertTrue(link, Links.mayOpen(link))
        for (link in listOf("intent://scan/#Intent;scheme=zxing;end", "file:///data/data/a", "content://media/1", "fb-messenger://user-thread/1", "javascript:alert(1)", "market://details?id=a", "example.com", " https://example.com", "")) {
            assertFalse(link, Links.mayOpen(link))
        }
        // What is made of the words of a message always can be tapped.
        for (hit in Links.find("0555 010 199, a@example.com, www.example.com and Https://example.com")) assertTrue(hit.target, Links.mayOpen(hit.target))
    }

    @Test
    fun `the check of Facebook is only opened on Facebook`() {
        for (address in listOf("https://www.facebook.com/checkpoint/1501092823525282/?next=x", "https://web.facebook.com/", "https://facebook.com", "https://m.facebook.com:443/a")) {
            assertTrue(address, Links.onFacebook(address))
        }
        for (address in listOf(
            "http://www.facebook.com/", "https://evilfacebook.com/", "https://facebook.com.example.com/", "https://example.com/?u=https://facebook.com/",
            "https://facebook.com@example.com/", "https://facebook.com\\@example.com/", "intent://www.facebook.com/", "/checkpoint/1", "",
        )) assertFalse(address, Links.onFacebook(address))
    }

    @Test
    fun `several things in one message keep their order`() {
        val text = "0555 010 199 or a@example.com or https://example.com"
        assertEquals(listOf("tel:0555010199", "mailto:a@example.com", "https://example.com"), targets(text))
        assertEquals(listOf("0555 010 199", "a@example.com", "https://example.com"), Links.find(text).map { text.substring(it.range) })
    }

    @Test
    fun `short addresses and those of many countries`() {
        assertEquals(listOf("https://www.a.co"), targets("www.a.co"))
        assertEquals(listOf("https://www.x.ai"), targets("see www.x.ai."))
        for (address in listOf("claude.ai", "bbc.co.uk", "yahoo.co.jp", "heise.de", "gov.sg", "example.cc", "example.cloud", "example.tech", "bit.ly/a", "youtu.be/abc", "t.co/xyz", "goo.gl.it/x")) {
            assertEquals(listOf("https://$address"), targets("go to $address now"))
        }
        assertEquals(emptyList<String>(), targets("www. and www.nothing"))
        assertEquals(emptyList<String>(), targets("http:// and https://..."))
    }

    @Test
    fun `a forgotten space or the name of a file is no address`() {
        for (words in listOf("ok.thanks", "main.go", "build.sh", "notes.md", "script.py", "lib.so", "photo.jpg", "report.pdf", "ok.so", "go.to", "i.am", "join.us", "it.is.fun", "the.world", "done.Me", "done.In", "Ok.No")) {
            assertEquals(words, emptyList<String>(), targets(words))
        }
        // Written with a path, or all in capitals, it is meant.
        assertEquals(listOf("https://example.in/x"), targets("example.in/x"))
        assertEquals(listOf("https://EXAMPLE.COM"), targets("EXAMPLE.COM"))
    }
}
