package io.github.ducanhdz208.glassenger.call

import io.github.ducanhdz208.glassenger.call.CallPage.Sight

/**
 * Presses the button on which a call depends, as somebody would who looks at the page: waits until it can be pressed, presses it,
 * sees whether that did anything, and presses again after a while, by finger where the click of a script does not count.
 * Once something goes on it only waits, since pressing again could ring twice. Knows neither Android nor the page itself.
 *
 * [presses] is how often at most: Facebook's page takes a second press for a second call where the first one got through unseen.
 * [clears] is whether questions in front of the button may be put away, and [again] whether a page that stays without the button is worth a
 * second try. Times are in milliseconds, and [began] is on the same clock, as is [seen]: since when the button was there already, or 0.
 */
class Opener(private val began: Long, private val clears: Boolean, private val again: Boolean = false, seen: Long = 0, private val presses: Int = MOST) {
    enum class Move { WAIT, CLICK, FINGER, CLEAR, AGAIN, GIVE_UP }

    /** How often the button was pressed. */
    var pressed = 0
        private set

    /** When it was pressed last, or 0. */
    var at = 0L
        private set
    private var ready = seen // since when it could be pressed, without a gap
    private var going = 0L // since when something goes on
    private var cleared = 0
    private var clearedAt = began
    private var live = 0
    private var given = 0

    /** Whether a connection was made, and maybe somebody's phone rang. */
    var joined = false
        private set
    private var stirred = began // when the page last got something more
    private var fetched = 0

    /** [moaned] is when the page last complained of a mistake: right after a press that did nothing, it will not do more for a second one. */
    fun next(sight: Sight, now: Long, moaned: Long = 0): Move {
        val door = sight.door
        if (sight.fetched != fetched) {
            fetched = sight.fetched
            stirred = now
        }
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
            if (again && pressed == 0 && door == null && stuck(sight, now)) return Move.AGAIN
            return if (now - began > LOADING) Move.GIVE_UP else Move.WAIT
        }
        if (joined) return Move.GIVE_UP
        if (ready == 0L) ready = now
        if (pressed == 1 && presses < MOST && moaned > at && now - at > MOANING) return Move.GIVE_UP
        if (pressed == presses) return if (now - at > if (presses < MOST) SOON else LAST) Move.GIVE_UP else Move.WAIT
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

    /** Whether the page gets no further: nothing more comes in, or all of it is there and the button still is not. A chat has its question at once, or never. */
    private fun stuck(sight: Sight, now: Long): Boolean = now - stirred > STILL || sight.loaded && now - began > if (clears) OVERDUE else UNASKED

    /**
     * Whether the page may be opened once more. Only [before] anything can have come of it: when no button was pressed yet, or the other
     * phone could ring twice. Never when Facebook [refused] it, and never a third time.
     */
    fun mayReopen(before: Boolean, refused: Boolean, phase: CallPage.Phase): Boolean = !before && !refused && pressed == 0 && phase == CallPage.Phase.OPENING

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
        else -> CallPage.FAILED
    }

    companion object {
        const val MOST = 5
        private const val QUESTIONS = 3
        private const val SETTLING = 120L
        private const val UNTAKEN = 3_000L
        private const val HEARING = 8_000L // from the microphone to the connection
        private const val READING = 1_500L
        private const val LAST = 5_000L
        private const val MOANING = 1_200L
        private const val SOON = 2_500L // where there is another way
        private const val LOADING = 45_000L // the first time, all of the page has to come over the mobile network
        private const val GOING = 45_000L // the first call of a phone has to make keys
        private const val STILL = 15_000L
        private const val OVERDUE = 25_000L
        private const val UNASKED = 10_000L
        private val PAUSES = longArrayOf(2_500, 3_000, 4_000, 5_000)
    }
}
