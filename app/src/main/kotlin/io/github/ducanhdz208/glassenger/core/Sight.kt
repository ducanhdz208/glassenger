package io.github.ducanhdz208.glassenger.core

/** How somebody hears of a message that has come in while Glassenger runs. */
enum class Tells { NOTHING, BANNER, NOTIFICATION }

/**
 * What of Glassenger is on the screen: its own pages, and the chats of the bubbles that are expanded. A chat is named by account and chat.
 * [page] is the chat that is open in the pages.
 */
data class Sight(val pages: Boolean = false, val page: String? = null, val bubbles: Set<String> = emptySet()) {

    /** Whether the person is there at all. */
    val there: Boolean get() = pages || bubbles.isNotEmpty()

    /** Whether what is said in this chat is being read. */
    fun reads(chat: String): Boolean = chat in bubbles || pages && chat == page

    fun tells(chat: String): Tells = when {
        reads(chat) -> Tells.NOTHING
        // A banner stands on the pages of Glassenger. An expanded bubble lies above them, and alone it has no place for one.
        pages && bubbles.isEmpty() -> Tells.BANNER
        else -> Tells.NOTIFICATION
    }
}

/**
 * What of Glassenger is in front of the person, counted as Android tells it: a page is left at once, and out of sight only a second or so later.
 * What comes in between is seen by nobody, so it goes by the first. [bubbles] are the chats of the bubbles that are in front.
 */
data class Front(val pages: Int = 0, val bubbles: List<String> = emptyList()) {

    /** A page is in front now, or the bubble of a chat. */
    fun came(bubble: String? = null): Front = if (bubble == null) copy(pages = pages + 1) else copy(bubbles = bubbles + bubble)

    fun left(bubble: String? = null): Front = if (bubble == null) copy(pages = maxOf(0, pages - 1)) else copy(bubbles = bubbles - bubble)

    /** [open] is the chat that is open in the pages. With the app lock over everything ([covered]) nothing is seen. */
    fun sight(open: String?, covered: Boolean = false): Sight = if (covered) Sight(page = open) else Sight(pages > 0, open, bubbles.toSet())
}
