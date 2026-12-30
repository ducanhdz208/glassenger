package io.github.ducanhdz208.orbit.core

/**
 * Whether the app lock has to ask for the person again. The times are those of a clock that only goes forward and counts on while the
 * phone sleeps (SystemClock.elapsedRealtime), so that setting the time of the phone lets nobody in.
 */
class Lock {
    /** Shut from a fresh start on, until somebody has unlocked. */
    var shut = true
        private set
    private var leftAt: Long? = null
    private var errand = false

    fun opened() {
        shut = false
        leftAt = null
    }

    /** Orbit has opened something that it waits for: the camera, a picker, a question of the phone, the share sheet, the login page. */
    fun errand() {
        errand = true
    }

    /** The person is back on the page that opened it. */
    fun done() {
        errand = false
    }

    /** Nothing of Orbit is in sight any more. */
    fun left(now: Long) {
        if (!shut) leftAt = now
    }

    /** Orbit is in sight again. [after] is how many minutes it may be away. An errand may take longer than that, but not for ever. */
    fun back(now: Long, after: Int) {
        val away = now - (leftAt ?: return)
        leftAt = null
        val most = if (errand) maxOf(after, ERRAND) else after
        // A clock that ran backwards is not the one that was asked before, so better ask the person.
        if (away < 0 || away >= most * 60_000L) shut = true
    }

    private companion object {
        const val ERRAND = 10
    }
}
