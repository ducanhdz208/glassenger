package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Mention
import io.github.ducanhdz208.glassenger.core.Message

/** What the made-up people say and are for trying out the page of a chat. */
object MakeTalk {
    private const val MINUTE = 60_000L

    /**
     * Mai and the study group have something that was not read, with the line above it. "Yến" is blocked, and "Old class" was left.
     */
    fun chats(list: List<Chat>): List<Chat> = list.map {
        when (it.name) {
            "Mai Phạm" -> it.copy(readTo = it.activity - 150 * MINUTE)
            "CS study group" -> it.copy(readTo = it.activity - 7 * MINUTE - 15_000)
            "Yến" -> it.copy(blocked = true)
            "Old class" -> it.copy(left = true)
            else -> it
        }
    }

    /** Linh shows how words are dressed, what may be looked at once and what did not get through; the group names people. */
    fun said(all: Map<String, List<Message>>, chats: List<Chat>, picture: String): Map<String, List<Message>> = all.mapValues { (id, messages) ->
        val chat = chats.firstOrNull { it.id == id } ?: return@mapValues messages
        val extra = when (chat.name) {
            "Linh Trần" -> dressed(chat, picture)
            "CS study group" -> named(chat)
            else -> return@mapValues messages
        }
        (messages + extra).sortedBy { it.ts }
    }

    private fun dressed(chat: Chat, picture: String): List<Message> {
        var number = 0
        fun say(before: Long, mine: Boolean, text: String, kind: String = Message.TEXT) =
            Message("${chat.id}-t${number++}", if (mine) "Me" else chat.short, if (mine) "me" else chat.id, "", mine, chat.activity - before, kind, text)
        return listOf(
            say(50_000, false, "*bold*, _italic_, ~gone~ and `code`, but snake_case_name and 2*3*4 stay"),
            say(45_000, false, "> are you coming tonight?\nyes, *of course*\n```\nfor i in range(3):\n    print(i)\n```"),
            say(40_000, true, "see www.a.co, claude.ai and main.go, ok.thanks"),
            say(35_000, false, "", Message.PHOTO).copy(once = Message.ONCE_NEW, width = 540, height = 900),
            say(30_000, false, "", Message.VIDEO).copy(once = Message.ONCE_SEEN),
            say(25_000, false, "Video call\n0:41", Message.CALL),
            say(20_000, true, "this one did not get through").copy(state = Message.FAILED),
            say(15_000, true, "this one is still on its way").copy(state = Message.SENDING),
            say(10_000, false, "A card with a picture\nexample.com", Message.LINK).copy(link = "https://example.com/card", url = picture, width = 540, height = 300),
        )
    }

    private fun named(chat: Chat): List<Message> = listOf(
        Message(
            "${chat.id}-n", "Linh", "Linh!", "", false, chat.activity - 30_000, text = "@Nguyễn Thị Minh Khai and @Kiên bring your cards, @Kiên you too",
            mentions = listOf(Mention("201", "Nguyễn Thị Minh Khai"), Mention("23", "Kiên"), Mention("23", "Kiên")),
        ),
    )
}
