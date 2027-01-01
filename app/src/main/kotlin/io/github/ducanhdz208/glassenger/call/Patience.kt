package io.github.ducanhdz208.glassenger.call

/**
 * For a call of one's own of which not even the page came: how long until it is opened again. Nobody's phone can have rung by then, so it may be
 * done as often as it takes. [began] is when somebody called. Times are in milliseconds.
 */
class Patience(private val began: Long) {
    private var tries = 0

    /** Null once it has taken too long. */
    fun next(now: Long): Long? = if (now - began >= LONGEST) null else PAUSES[minOf(tries++, PAUSES.lastIndex)]

    private companion object {
        const val LONGEST = 60_000L
        val PAUSES = longArrayOf(1_500, 3_000, 5_000)
    }
}

/** Tells a network that has just come from the one that was there. [good] is the one that leads to the internet, or null. */
class Air(private var good: Long?) {
    /** What the phone says of a [network]. True when there is one now that was not there before. */
    fun changes(network: Long, good: Boolean): Boolean {
        if (!good) {
            if (this.good == network) this.good = null
            return false
        }
        if (this.good == network) return false
        this.good = network
        return true
    }
}
