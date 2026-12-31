package io.github.ducanhdz208.glassenger.core

/**
 * When a connection that nobody looks at may be begun anew. The engine finds back by itself after a short break, so this only
 * steps in when that takes long, and then less and less often. What Facebook refused is never asked again: that locks accounts.
 */
class Steady {
    private var since = -1L
    private var wait = FIRST

    /** [now] only ever grows, in milliseconds. */
    @Synchronized
    fun due(state: String, now: Long): Boolean = when (state) {
        Link.ONLINE -> false.also { since = -1L; wait = FIRST }
        Link.OFF, Link.OFFLINE -> {
            if (since < 0) since = now
            // One that was never begun has nothing to wait for the first time.
            val go = now - since >= wait || state == Link.OFF && wait == FIRST
            if (go) { since = now; wait = (wait * 2).coerceAtMost(LONGEST) }
            go
        }
        else -> false
    }

    private companion object {
        const val FIRST = 60_000L
        const val LONGEST = 15 * 60_000L
    }
}
