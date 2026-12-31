package io.github.ducanhdz208.orbit

import io.github.ducanhdz208.orbit.core.News
import io.github.ducanhdz208.orbit.core.Told
import io.github.ducanhdz208.orbit.core.AccountBook
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Crowd
import io.github.ducanhdz208.orbit.core.Field
import io.github.ducanhdz208.orbit.core.Friend
import io.github.ducanhdz208.orbit.core.Line
import io.github.ducanhdz208.orbit.core.LoginPage
import io.github.ducanhdz208.orbit.core.Reader
import io.github.ducanhdz208.orbit.core.Message
import io.github.ducanhdz208.orbit.core.Talk
import io.github.ducanhdz208.orbit.core.search
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

class FieldTest {
    private val phones = listOf(344f to 470f, 344f to 560f, 376f to 600f, 396f to 680f, 464f to 740f, 344f to 330f)

    private fun people(count: Int, seed: Int) = List(count) { "${1000003L * (it + 1) + seed * 7919L}" }

    @Test
    fun `orbs do not cover each other and stay on the screen`() {
        for ((width, height) in phones) for (seed in 0 until 5) for (count in 1..Field.room(width, height)) {
            val spots = Field.place(people(count, seed), width, height)
            for ((i, a) in spots.withIndex()) {
                assertTrue("$count on $width x $height leaves at the side", abs(a.x) + a.size / 2 <= width / 2 + 0.5f)
                assertTrue("$count on $width x $height leaves at the end", abs(a.y) + (a.size + Field.LABEL) / 2 <= height / 2 + 0.5f)
                assertTrue("covers the middle: $a", abs(a.x) + 0.1f >= (max(a.size, Field.LABEL_WIDTH) + Field.CENTRE) / 2 - 1f || abs(a.y) + 0.1f >= (a.size + Field.LABEL + 74f) / 2 - 1f)
                for (b in spots.drop(i + 1)) {
                    val apart = max(abs(a.x - b.x) - (max(a.size, Field.LABEL_WIDTH) + max(b.size, Field.LABEL_WIDTH)) / 2, abs(a.y - b.y) - (a.size + b.size + 2 * Field.LABEL) / 2)
                    assertTrue("$count on $width x $height, seed $seed: overlap of ${-apart}", apart > -1.1f)
                }
            }
        }
    }

    @Test
    fun `usual phones have eight seats or ten`() = phones.dropLast(1).forEach { (width, height) -> assertEquals("$width x $height", if (height >= 545f) 10 else 8, Field.room(width, height)) }

    @Test
    fun `a phone on its side still shows somebody`() = assertTrue(Field.room(780f, 180f) >= 4)

    @Test
    fun `the latest are larger and closer`() {
        val spots = Field.place(people(10, 3), 376f, 600f)
        assertTrue(spots.first().size > spots.last().size)
        val near = spots.take(4).map { hypot(it.x, it.y) }.average()
        val far = spots.drop(4).map { hypot(it.x, it.y) }.average()
        assertTrue("$near is not closer than $far", near < far)
    }

    @Test
    fun `the same people always stand in the same places`() =
        assertEquals(Field.place(people(10, 1), 376f, 600f), Field.place(people(10, 1), 376f, 600f))
}

class TalkTest {
    private val noon = LocalDate.of(2026, 12, 29).atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private val today = LocalDate.of(2026, 12, 29)
    private val minute = 60_000L

    private fun say(id: String, at: Long, mine: Boolean = false, sender: String = if (mine) "Me" else "Mai") =
        Message(id, sender, sender, mine = mine, ts = at, text = id)

    private fun lines(vararg messages: Message) = Talk.lines(messages.toList(), ZoneOffset.UTC, today)

    @Test
    fun `a quick exchange is tight and a silence is seen`() {
        val lines = lines(say("a", noon), say("b", noon + minute), say("c", noon + 2 * minute, mine = true), say("d", noon + 200 * minute))
        assertEquals(listOf("Today", "a", "b", "c", "15:20", "d"), lines.map { if (it is Line.Said) it.message.id else (it as Line.Pause).label })
        val said = lines.filterIsInstance<Line.Said>()
        assertEquals(listOf(true, false, true, true), said.map { it.first })
        assertEquals(listOf(false, true, true, true), said.map { it.last })
        assertTrue(said[1].gap < said[2].gap)
    }

    @Test
    fun `days have names`() {
        assertEquals("Yesterday", Talk.dayName(today.minusDays(1), today))
        assertEquals("Friday", Talk.dayName(LocalDate.of(2026, 12, 25), today))
        assertEquals("Tue 1 Dec", Talk.dayName(LocalDate.of(2026, 12, 1), today))
        assertEquals("1 Dec 2025", Talk.dayName(LocalDate.of(2025, 12, 1), today))
    }

    @Test
    fun `keys are unique, or the list would crash`() {
        val lines = lines(say("a", noon - 48 * 60 * minute), say("b", noon - 24 * 60 * minute), say("c", noon), say("d", noon + 90 * minute))
        assertEquals(lines.size, lines.map { it.key }.toSet().size)
    }

    @Test
    fun `everybody stands below the last thing they have seen`() {
        val messages = listOf(say("a", 10, mine = true), say("b", 20), say("c", 30, mine = true), say("d", 40, mine = true).copy(state = Message.SENDING))
        val readers = listOf(Reader("x", upTo = 15), Reader("y", upTo = 90), Reader("z", upTo = 5), Reader("Mai", upTo = 20))
        assertEquals(mapOf("a" to listOf("x"), "c" to listOf("y")), Talk.heads(messages, readers).mapValues { (_, who) -> who.map { it.id } })
        assertEquals(listOf("x", "y", "Mai"), Talk.seenBy(messages[0], readers).map { it.id })
        assertTrue("words of others and what is on its way were seen by nobody", Talk.seenBy(messages[1], readers).isEmpty() && Talk.seenBy(messages[3], readers).isEmpty())
    }

    @Test
    fun `large emoji keep apart`() {
        val said = lines(say("👍", noon), say("👍 ", noon + 1000), say("c", noon + 2000), say("d", noon + 3000)).filterIsInstance<Line.Said>()
        assertTrue("${said.map { it.gap }}", said[1].gap > said[3].gap && said[2].gap > said[3].gap)
    }

    @Test
    fun `silences grow slowly`() {
        assertTrue(Talk.gapAfter(60 * minute) < Talk.gapAfter(10 * 60 * minute))
        assertEquals(64, Talk.gapAfter(365L * 24 * 60 * minute))
    }

    @Test
    fun `only emoji are shown large`() {
        for (text in listOf("❤️", "😂😂", "👨‍👩‍👧", "🇻🇳", "👍🏻")) assertTrue(text, Talk.isEmojiOnly(text))
        for (text in listOf("", "ok 😂", "12", "😂😂😂😂", "yeah")) assertFalse(text, Talk.isEmojiOnly(text))
    }
}

class SearchTest {
    private val chats = listOf("Nguyễn Đức Bình", "Mai Phạm", "Lớp CS 101").map { Chat(it, it) }

    @Test
    fun `finds without accents, by any word`() {
        assertEquals(listOf("Nguyễn Đức Bình"), search(chats, "duc").map { it.id })
        assertEquals(listOf("Mai Phạm"), search(chats, "pham m").map { it.id })
        assertEquals(listOf("Lớp CS 101"), search(chats, "lop 10").map { it.id })
        assertEquals(emptyList<String>(), search(chats, "ai").map { it.id })
        assertEquals(3, search(chats, "  ").size)
    }
}

class ChatLineTest {
    @Test
    fun `the list says who said it`() {
        val chat = Chat("1", "Mai Phạm", snippet = "ok", encrypted = true)
        assertEquals("ok", chat.line)
        assertEquals("You: ok", chat.copy(mine = true).line)
        assertEquals("Linh: ok", chat.copy(sender = "Linh", group = true).line)
        assertEquals("Encrypted chat", chat.copy(snippet = "", mine = true).line)
    }
}

class AccountBookTest {
    private val one = AccountBook().loggedIn("100", adding = false)
    private val two = one.loggedIn("200", adding = true)

    @Test
    fun `the first login takes the empty place, whose files 0_1_0 has already made`() {
        assertEquals(1, one.list.size)
        assertEquals("", one.current.key)
        assertEquals("100", one.current.me.id)
    }

    @Test
    fun `a second account gets files of its own and is shown`() {
        assertEquals(listOf("", "-2"), two.list.map { it.key })
        assertEquals("200", two.current.me.id)
    }

    @Test
    fun `the same account is never there twice`() {
        val again = two.loggedIn("100", adding = true)
        assertEquals(2, again.list.size)
        assertEquals("100", again.current.me.id)
    }

    @Test
    fun `logging in again as somebody else does not touch the chats of the first`() {
        val other = one.loggedIn("300", adding = false)
        assertEquals(listOf("100", "300"), other.list.map { it.me.id })
        assertEquals("300", other.current.me.id)
    }

    @Test
    fun `after a logout the other account is shown, and after the last one a place is left`() {
        val left = two.without("-2")
        assertEquals("100", left.current.me.id)
        val none = left.without("")
        assertEquals(1, none.list.size)
        assertEquals("", none.current.me.id)
        assertEquals("", none.loggedIn("400", adding = false).current.key)
    }
}

class LoginPageTest {
    @Test
    fun `the page closes wherever Facebook lets people in`() {
        for (url in listOf(
            "https://www.facebook.com/", "https://www.facebook.com/messages/", "https://www.facebook.com/messages/t/123", "https://www.facebook.com/messages/e2ee/t/123/",
            "https://web.facebook.com/messages/?_rdc=1&_rdr", "https://m.facebook.com/", "https://www.facebook.com/?lsrc=lb|x#", "https://www.facebook.com/home.php",
        )) assertTrue(url, LoginPage.hasArrived(url))
    }

    @Test
    fun `it stays while Facebook asks something, and never trusts another site`() {
        for (url in listOf(
            "https://www.facebook.com/login.php?next=https%3A%2F%2Fwww.facebook.com%2Fmessages%2F", "https://www.facebook.com/login/device-based/regular/login/",
            "https://www.facebook.com/checkpoint/123/", "https://www.facebook.com/two_step_verification/authentication/?x=1", "https://www.facebook.com/auth_platform/codesubmit/",
            "https://facebook.com.example.com/messages/", "https://examplefacebook.com/", "http://www.facebook.com/messages/", "about:blank", "",
        )) assertFalse(url, LoginPage.hasArrived(url))
    }

    @Test
    fun `the log gets no numbers and nothing behind the question mark`() {
        assertEquals("www.facebook.com/messages/t", LoginPage.plain("https://www.facebook.com/messages/t/1234?token=secret"))
        assertEquals("www.facebook.com/checkpoint/#", LoginPage.plain("https://www.facebook.com/checkpoint/1501092823525282/?next=x"))
    }

    @Test
    fun `only Meta login hosts stay inside the login view`() {
        for (url in listOf(
            "https://www.facebook.com/messages/",
            "https://web.facebook.com/two_step_verification/two_factor",
            "https://facebook.com/login.php",
            "https://auth.meta.com/verify",
            "https://accountscenter.meta.com/two_factor",
            "https://meta.com/",
            "https://www.messenger.com/t/123",
            "https://messenger.com/",
        )) assertTrue(url, LoginPage.mayStay(url))

        for (url in listOf(
            "http://www.facebook.com/login.php",
            "https://facebook.com.example.com/",
            "https://notmeta.com/",
            "https://example.com/",
            "javascript:alert(1)",
            "about:blank",
            "",
        )) assertFalse(url, LoginPage.mayStay(url))
    }

    @Test
    fun `cookies from facebook subdomains merge without dropping valid values`() {
        val merged = LoginPage.cookies(
            "datr=abc; c_user=123; broken",
            "xs=tok=en; c_user=; sb=xyz",
            null,
        )
        assertEquals(mapOf("datr" to "abc", "c_user" to "123", "xs" to "tok=en", "sb" to "xyz"), merged)
    }

    @Test
    fun `cookie input parses header, JSON object, JSON array, curl, headers block, and TSV formats`() {
        val expected = mapOf("c_user" to "123", "xs" to "a:b", "datr" to "d1")
        assertEquals(expected, LoginPage.parseCookiesInput("cookie: c_user=123; xs=a:b; datr=d1"))
        assertEquals(expected, LoginPage.parseCookiesInput("""{"c_user":"123","xs":"a:b","datr":"d1"}"""))
        assertEquals(
            expected,
            LoginPage.parseCookiesInput("""[{"name":"c_user","value":"123"},{"name":"xs","value":"a:b"},{"name":"datr","value":"d1"}]"""),
        )
        assertEquals(
            expected,
            LoginPage.parseCookiesInput("curl 'https://www.facebook.com/' -H 'accept: */*' -b 'c_user=123; xs=a:b; datr=d1'"),
        )
        assertEquals(
            expected,
            LoginPage.parseCookiesInput("curl 'https://www.facebook.com/' -H \$'cookie: c_user=123; xs=a:b; datr=d1'"),
        )
        assertEquals(
            expected,
            LoginPage.parseCookiesInput("curl 'https://www.facebook.com/' -b \$'c_user=123; xs=a:b; datr=d1'"),
        )
        assertEquals(
            expected,
            LoginPage.parseCookiesInput("accept: text/html\ncookie: c_user=123; xs=a:b; datr=d1\nuser-agent: Mozilla/5.0"),
        )
        assertEquals(
            expected,
            LoginPage.parseCookiesInput("c_user=123\nxs=a:b\ndatr=d1"),
        )
        assertEquals(
            expected,
            LoginPage.parseCookiesInput("c_user\t123\t.facebook.com\t/\nxs\ta:b\t.facebook.com\t/\ndatr\td1\t.facebook.com\t/"),
        )
        assertEquals(
            expected,
            LoginPage.parseCookiesInput(".facebook.com\tTRUE\t/\tTRUE\t1799999999\tc_user\t123\n.facebook.com\tTRUE\t/\tTRUE\t1799999999\txs\ta:b\n.facebook.com\tTRUE\t/\tTRUE\t1799999999\tdatr\td1"),
        )
        assertEquals(emptyMap<String, String>(), LoginPage.parseCookiesInput("not cookies at all"))
    }

    @Test
    fun `desktop viewport computes fit-to-width scale for phone screens`() {
        assertEquals("width=1024, initial-scale=0.40, minimum-scale=0.25, maximum-scale=3.0, user-scalable=yes", LoginPage.desktopViewport(410))
        assertEquals("width=1024, initial-scale=1.00, minimum-scale=0.25, maximum-scale=3.0, user-scalable=yes", LoginPage.desktopViewport(1200))
        assertEquals("width=1024, initial-scale=0.35, minimum-scale=0.25, maximum-scale=3.0, user-scalable=yes", LoginPage.desktopViewport(0))
    }

    @Test
    fun `native login step parses fields, defaults select values, and preserves password whitespace`() {
        val raw = """
            {"kind":"input","stepId":"mfa","instructions":"Choose a method","canCancel":true,"fields":[
              {"id":"mfatype","name":"Method","type":"select","default":"SMS","options":[{"value":"TOTP","label":"Authenticator"},{"value":"SMS","label":"Text message"}]}
            ]}
        """.trimIndent()
        val step = io.github.ducanhdz208.orbit.core.NativeSteps.parse(raw)
        assertEquals("input", step.kind)
        assertTrue(step.canCancel)
        assertEquals(mapOf("mfatype" to "SMS"), io.github.ducanhdz208.orbit.core.NativeSteps.initialValues(step))
        assertTrue(io.github.ducanhdz208.orbit.core.NativeSteps.canSubmit(step, mapOf("mfatype" to "SMS")))
        assertFalse(io.github.ducanhdz208.orbit.core.NativeSteps.canSubmit(step, mapOf("mfatype" to "")))

        val creds = io.github.ducanhdz208.orbit.core.NativeStep(
            kind = "input",
            fields = listOf(
                io.github.ducanhdz208.orbit.core.NativeField("username", "Email", "username"),
                io.github.ducanhdz208.orbit.core.NativeField("password", "Password", "password"),
            ),
        )
        val encoded = io.github.ducanhdz208.orbit.core.NativeSteps.encodeInput(
            creds.fields,
            mapOf("username" to " user@example.com ", "password" to " pass "),
        )
        assertEquals("""{"username":"user@example.com","password":" pass "}""", encoded)
        assertEquals("error", io.github.ducanhdz208.orbit.core.NativeSteps.parse("not json").kind)
    }
}

class PresenceTest {
    private val now = 1_800_000_000_000L
    private val minute = 60_000L

    @Test
    fun `being there wears off`() {
        assertEquals(null, Talk.active(0, now))
        assertEquals("Active now", Talk.active(now - minute, now))
        assertEquals("Active 12m ago", Talk.active(now - 12 * minute, now))
        assertEquals("Active 3h ago", Talk.active(now - 200 * minute, now))
        assertEquals(null, Talk.active(now - 25 * 60 * minute, now))
        assertFalse(Talk.isHere(0, now))
    }
}

class NewsTest {
    private val told = Told(since = 100, told = mapOf("/1" to 200L))
    private fun say(at: Long, mine: Boolean = false, kind: String = Message.TEXT) = Message("$at", mine = mine, ts = at, kind = kind, text = if (kind == Message.TEXT) "$at" else "")

    @Test
    fun `nothing is announced twice and nothing from before`() {
        assertEquals(listOf("250", "300"), News.of(listOf(say(150), say(250), say(300)), told, "/1").map { it.id })
        assertEquals(listOf("150"), News.of(listOf(say(90), say(150)), told, "/2").map { it.id })
        assertTrue(News.of(listOf(say(300)), told.with("/1", 300), "/1").isEmpty())
        assertEquals("time never runs back", 200L, told.with("/1", 150).told["/1"])
    }

    @Test
    fun `an answer ends the news`() = assertEquals(listOf("400"), News.of(listOf(say(250), say(300, mine = true), say(350, kind = Message.INFO), say(400)), told, "/1").map { it.id })

    @Test
    fun `muted and read chats stay quiet`() {
        val chat = Chat("1", unread = true, activity = 300)
        assertTrue(News.mayRing(chat, told, "/1"))
        for (quiet in listOf(chat.copy(muted = true), chat.copy(unread = false), chat.copy(activity = 200))) assertEquals(false, News.mayRing(quiet, told, "/1"))
        assertEquals("Photo", News.words(say(1, kind = Message.PHOTO)))
    }
}

class CrowdTest {
    private val now = 100 * 60 * 60_000L

    @Test
    fun `who is there or has a note comes first and nobody comes twice`() {
        val friends = listOf(
            Friend("me", "Me", me = true, note = "mine"), Friend("a", "Anna", seen = now, note = "hi", noteAt = now), Friend("x", "Xaver"), Friend("y", "Yen", seen = now + 1000), Friend("z", ""),
        )
        val chats = listOf(Chat("b", "Bob"), Chat("g", "Group", group = true, seen = now), Chat("c", "Cid", seen = now - 20 * 60_000), Chat("a", "Annie"), Chat("me", "Me"))
        val crowd = Crowd.of(friends, chats, now)
        assertEquals(listOf("a", "y", "c", "b", "x"), crowd.map { it.chat.id })
        assertEquals("the name from the chat, the note from the friend", "Annie" to "hi", crowd[0].chat.name to crowd[0].note)
        assertEquals(now, crowd[0].chat.seen)
    }

    @Test
    fun `the age of a note`() = assertEquals(listOf("now", "5m", "3h"), listOf(0L, 5L, 185L).map { Crowd.age(now - it * 60_000, now) })
}

class MentionsAndEmojiTest {
    @Test
    fun `active @ query detects token at cursor and ignores email addresses`() {
        val hit = io.github.ducanhdz208.orbit.core.Mentions.active("hey @duc", 8)
        assertEquals(io.github.ducanhdz208.orbit.core.ActiveMention(4, 8, "duc"), hit)
        assertEquals(null, io.github.ducanhdz208.orbit.core.Mentions.active("a@b.com", 7))
        assertEquals(io.github.ducanhdz208.orbit.core.ActiveMention(0, 1, ""), io.github.ducanhdz208.orbit.core.Mentions.active("@", 1))
        // Whoever was picked is not offered once more for the space behind the name.
        val picked = listOf(io.github.ducanhdz208.orbit.core.Mention("1", "Linh", false))
        assertEquals(null, io.github.ducanhdz208.orbit.core.Mentions.active("hey @Linh ", 10, picked))
        assertEquals("Linh", io.github.ducanhdz208.orbit.core.Mentions.active("hey @Linh", 9, picked)?.query)
        assertEquals("li", io.github.ducanhdz208.orbit.core.Mentions.active("@Linh @li", 9, picked)?.query)
    }

    @Test
    fun `mention candidates match Vietnamese names without accents and include everyone in groups`() {
        val members = listOf(
            io.github.ducanhdz208.orbit.core.Member("1", "Me", me = true),
            io.github.ducanhdz208.orbit.core.Member("2", "Nguyễn Đức Anh", nick = "Đức"),
            io.github.ducanhdz208.orbit.core.Member("3", "Mai Phạm"),
        )
        val groupAll = io.github.ducanhdz208.orbit.core.Mentions.candidates(members, group = true, query = "")
        assertEquals(listOf("everyone", "Đức", "Mai Phạm"), groupAll.map { it.name })
        val duc = io.github.ducanhdz208.orbit.core.Mentions.candidates(members, group = true, query = "duc")
        assertEquals(listOf("Đức"), duc.map { it.name })
        val dm = io.github.ducanhdz208.orbit.core.Mentions.candidates(members, group = false, query = "every")
        assertTrue(dm.isEmpty())
    }

    @Test
    fun `light skin tone applies to hand emojis and preserves hearts`() {
        assertEquals("👍🏻", io.github.ducanhdz208.orbit.core.Emojis.DEFAULT_LIKE)
        assertEquals("👍🏻", io.github.ducanhdz208.orbit.core.Emojis.withTone("👍", io.github.ducanhdz208.orbit.core.SkinTone.LIGHT))
        assertEquals("🙏🏻", io.github.ducanhdz208.orbit.core.Emojis.withTone("🙏", io.github.ducanhdz208.orbit.core.SkinTone.LIGHT))
        assertEquals("❤️", io.github.ducanhdz208.orbit.core.Emojis.withTone("❤️", io.github.ducanhdz208.orbit.core.SkinTone.LIGHT))
        assertEquals("👍🏻", io.github.ducanhdz208.orbit.core.Emojis.quickReactions().last())
    }
}

class EditTest {
    private val now = 100 * 60 * 60_000L
    private val young = Message("1", mine = true, ts = now - 14 * 60_000, text = "hi")

    @Test
    fun `only own words that are young can be edited`() {
        assertTrue(young.mayEdit(now))
        for (not in listOf(young.copy(ts = now - 15 * 60_000), young.copy(mine = false), young.copy(kind = Message.PHOTO), young.copy(text = ""), young.copy(state = Message.SENDING))) {
            assertEquals("$not", false, not.mayEdit(now))
        }
    }
}
