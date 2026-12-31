package io.github.ducanhdz208.glassenger.call

/**
 * What somebody asked of a switch of the page: the microphone or the camera. The screen shows it at once and goes by it until the page has caught
 * up, however often it says something else meanwhile. A press that got lost is made up for. Times are in milliseconds.
 */
data class Wish(val on: Boolean, val at: Long, val again: Long, val presses: Int = 1) {
    enum class Step { WAIT, PRESS, DONE }

    /** [shows] is what the page shows, and [there] whether it has the switch by now. */
    fun next(shows: Boolean, there: Boolean, now: Long): Step = when {
        shows == on -> if (now - at > HOLD) Step.DONE else Step.WAIT // it may only not have heard of the last press yet
        !there -> Step.WAIT
        now - at < again -> Step.WAIT
        presses < MOST -> Step.PRESS
        else -> Step.DONE // it does not do it, and the screen must not say so
    }

    fun pressed(now: Long) = copy(at = now, presses = presses + 1)

    companion object {
        private const val HOLD = 700L
        private const val MOST = 3
        const val MICROPHONE = 600L
        const val CAMERA = 3_000L // which takes a while to open, and a second press would close it
    }
}
