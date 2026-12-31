package io.github.ducanhdz208.glassenger.core

/** What becomes of a call that comes in. */
object Ring {
    /** [WAITS] is somebody who calls while another call rings or goes on here: they are named, and leave a missed call. */
    enum class Does { RINGS, NOTHING, MISSED, WAITS }

    /**
     * [muted] and [callsMuted] are those of the chat, [atHand] whether it is the call that rings or goes on here, which is said again
     * after a few seconds, and [busy] whether there is such a one at all.
     */
    fun of(muted: Boolean, callsMuted: Boolean, atHand: Boolean, busy: Boolean): Does = when {
        muted || atHand -> Does.NOTHING
        callsMuted -> Does.MISSED
        busy -> Does.WAITS
        else -> Does.RINGS
    }
}
