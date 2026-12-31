package io.github.ducanhdz208.glassenger.call

import io.github.ducanhdz208.glassenger.call.CallPage.Phase

/**
 * The room in which a call waits, as Facebook names it when it rings. [servers] is what its page wants to hear for that, untouched. Whoever has
 * both may get into the call, so neither is ever written down.
 */
data class Room(val number: String, val servers: String) {
    override fun toString() = "Room"

    companion object {
        private val WORDS = Regex("[A-Za-z0-9+/_-]{8,400}={0,2}")

        /** Null for whatever could not stand in an address. */
        fun of(number: String?, servers: String?): Room? =
            if (number != null && servers != null && CallPage.isAccount(number) && WORDS.matches(servers)) Room(number, servers) else null
    }
}

/**
 * Whoever answers gets in by the room: its page is opened while it rings, and only the button is left to press. Beside it Messenger's own page rings
 * as before. This decides when the call is taken there after all. Knows neither Android nor the pages. Times are in milliseconds.
 */
class Shortcut {
    /** [pressed] is when the button of the room was pressed last, or 0, [door] whether it can be, [live] whether a connection is being made, and [rings] whether the page beside it still asks. */
    data class Look(val phase: Phase, val pressed: Long, val door: Boolean, val live: Boolean, val rings: Boolean)

    private var late = 0L // since when the call could be taken beside it, and the room has no button

    /** Why the room is left, or null as long as it is worth waiting for. [answered] is when somebody took the call. */
    fun leaves(look: Look, answered: Long, now: Long): String? {
        if (look.phase == Phase.TALKING || look.phase == Phase.ENDED) return null
        if (look.pressed == 0L && look.phase == Phase.OPENING) {
            late = if (look.door || !look.rings) 0 else if (late == 0L) now else late
            return if (late > 0 && now - late > GRACE) "the room has no button yet" else null
        }
        // Somebody who is in does not ring any more.
        return if (look.rings && now - maxOf(look.pressed, answered) > if (look.live) CONNECTING else JOINING) "the room was entered and it still rings" else null
    }

    companion object {
        /** Taking the call in the other page costs about two seconds more, so the room may be this much later. */
        private const val GRACE = 1_000L
        private const val JOINING = 5_000L
        private const val CONNECTING = 9_000L

        private const val TRIES = 3

        /** Whether the room is tried at all. [luck] is 1 once it worked with this version of Glassenger, and counts downwards for every time that it did not. */
        fun worth(luck: Int): Boolean = luck > -TRIES

        /** [luck] after one more call. Where it has worked before, a single failure only takes that away. */
        fun next(luck: Int, worked: Boolean): Int = if (worked) 1 else luck - 1
    }
}
