package io.github.ducanhdz208.orbit.call

import io.github.ducanhdz208.orbit.call.CallPage.Sight

/**
 * Presses the button on which a call depends, as somebody would who looks at the page: waits until it can be pressed, presses it,
 * sees whether that did anything, and presses again after a while, by finger where the click of a script does not count.
 * Once something goes on it only waits, since pressing again could ring twice. Knows neither Android nor the page itself.
 *
 * [clears] is whether questions in front of the button may be put away. Times are in milliseconds, and [began] is on the same clock.
 */
class Opener(private val began: Long, private val clears: Boolean) {
    enum class Move { WAIT, CLICK, FINGER, CLEAR, GIVE_UP }

    /** How often the button was pressed. */
    var pressed = 0
        private set

    private var at = 0L // when it was pressed last
    private var ready = 0L // since when it could be pressed, without a gap
    private var going = 0L // since when something goes on
    private var cleared = 0
    private var clearedAt = began
    private var live = 0
    private var given = 0
    private var joined = false // a connection was made, and maybe somebody's phone rang

    fun next(sight: Sight, now: Long): Move {
        val door = sight.door
        if (pressed > 0 && sight.live > live) joined = true
        if (pressed > 0 && goesOn(sight, now)) {
            ready = 0
            if (going == 0L) going = now
            return if (now - going > GOING) Move.GIVE_UP else clear(sight, now) ?: Move.WAIT
        }
        going = 0
        clear(sight, now)?.let { return it }
        if (door?.ready != true) {
            ready = 0
            return if (now - began > LOADING) Move.GIVE_UP else Move.WAIT
        }
        if (joined) return Move.GIVE_UP
        if (ready == 0L) ready = now
        if (pressed == MOST) return if (now - at > LAST) Move.GIVE_UP else Move.WAIT
        val waits = when {
            pressed > 0 -> PAUSES[pressed - 1]
            door.taken -> SETTLING
            else -> UNTAKEN // not every page may show that its scripts are there
        }
        if (now - maxOf(ready, at) < waits) return Move.WAIT
        pressed++
        at = now
        live = sight.live
        given = sight.given
        return if (pressed % 2 == 0 && door.free) Move.FINGER else Move.CLICK
    }

    /** Whether the page does something since the button was pressed. */
    private fun goesOn(sight: Sight, now: Long): Boolean =
        sight.live > live || sight.asked > sight.given + sight.refused || sight.given > given && now - at < HEARING || sight.door?.ready != true

    private fun clear(sight: Sight, now: Long): Move? {
        val inTheWay = sight.door?.let { !it.ready || !it.free } ?: true
        if (!clears || !sight.aside || !inTheWay && pressed == 0 || cleared == QUESTIONS || now - maxOf(clearedAt, at) < READING) return null
        cleared++
        clearedAt = now
        return Move.CLEAR
    }

    /** Why it did not work, in words for the person. */
    fun why(sight: Sight): String = when {
        sight.why.isNotEmpty() && sight.given == 0 -> if (sight.why == "NotReadableError") "Another app is using the microphone" else "The microphone could not be used"
        pressed == 0 && sight.door == null -> "Facebook's call page did not open"
        else -> "Could not connect"
    }

    companion object {
        const val MOST = 5
        private const val QUESTIONS = 3
        private const val SETTLING = 350L
        private const val UNTAKEN = 3_000L
        private const val HEARING = 8_000L // from the microphone to the connection
        private const val READING = 1_500L
        private const val LAST = 5_000L
        private const val LOADING = 30_000L
        private const val GOING = 30_000L // the first call of a phone has to make keys
        private val PAUSES = longArrayOf(2_500, 3_000, 4_000, 5_000)
    }
}
