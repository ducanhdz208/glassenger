package io.github.ducanhdz208.orbit.core

/** How somebody hears of a message that has come in while Orbit runs. */
enum class Tells { NOTHING, BANNER, NOTIFICATION }

/**
 * What of Orbit is on the screen: its own pages, and the chats of the bubbles that are expanded. A chat is named by account and chat.
 * [page] is the chat that is open in the pages.
 */
data class Sight(val pages: Boolean = false, val page: String? = null, val bubbles: Set<String> = emptySet()) {

    /** Whether the person is there at all. */
    val there: Boolean get() = pages || bubbles.isNotEmpty()

    /** Whether what is said in this chat is being read. */
    fun reads(chat: String): Boolean = chat in bubbles || pages && chat == page

    fun tells(chat: String): Tells = when {
        reads(chat) -> Tells.NOTHING
        // A banner stands on the pages of Orbit. An expanded bubble lies above them, and alone it has no place for one.
        pages && bubbles.isEmpty() -> Tells.BANNER
        else -> Tells.NOTIFICATION
    }
}
