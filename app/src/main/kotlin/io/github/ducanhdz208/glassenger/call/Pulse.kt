package io.github.ducanhdz208.glassenger.call

import io.github.ducanhdz208.glassenger.call.CallPage.Phase
import io.github.ducanhdz208.glassenger.call.CallPage.Reading

/**
 * Feels whether a call that was begun still goes on, for the times when the page never says that it is over. A call that hangs would keep
 * the next one from being made. Knows neither Android nor the page itself. Times are in milliseconds.
 */
class Pulse(private val incoming: Boolean) {
    private var phase = Phase.OPENING
    private var since = 0L // when this phase began
    private var gone = 0L // since when nothing of a call is there
    private var cut = 0L // since when no connection stands

    /** Why the call is over, or null as long as it goes on. */
    fun stops(now: Reading, at: Long): String? {
        if (!now.known) return null
        if (now.phase != phase) {
            phase = now.phase
            since = at
            gone = 0
            cut = 0
        }
        gone = if (now.end || now.on || now.sight.live > 0) 0 else if (gone == 0L) at else gone
        cut = if (now.on) 0 else if (cut == 0L) at else cut
        return when (phase) {
            Phase.CALLING -> when {
                gone > 0 && at - gone > FADED -> CallPage.OVER
                at - since > (if (incoming) JOINING else RINGING) -> if (incoming) CallPage.FAILED else CallPage.UNHEARD
                else -> null
            }
            Phase.TALKING -> when {
                gone > 0 && at - gone > GONE -> CallPage.OVER
                cut > 0 && at - cut > CUT -> CallPage.LOST
                else -> null
            }
            else -> null
        }
    }

    private companion object {
        const val JOINING = 40_000L // the one who called may be gone before this side came in
        const val RINGING = 120_000L // Facebook gives up long before
        const val FADED = 5_000L
        const val GONE = 3_000L // a page that finds its way back keeps its button, or its connections
        const val CUT = 60_000L // a phone that changes its network needs a while
    }
}

/** What a line was opened for. */
data class Errand(val account: String, val peer: String, val incoming: Boolean, val video: Boolean = false) {
    enum class Fate { USED, CLOSED, BUSY }

    /**
     * What happens to the line of this errand when one is wanted for [next]. [spent] is whether it leads nowhere any more, and [taken]
     * whether somebody talks on it. A line that nobody has taken yet was opened beforehand, for a ring or by [HeadStart]. Everything else
     * needs a new one.
     */
    fun fate(next: Errand, spent: Boolean, taken: Boolean): Fate = when {
        spent -> Fate.CLOSED
        next.incoming && taken -> Fate.BUSY // whoever rings takes no line away
        !taken && next == this -> Fate.USED
        else -> Fate.CLOSED
    }
}
