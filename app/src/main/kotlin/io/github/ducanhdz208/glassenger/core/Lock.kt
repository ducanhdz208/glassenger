package io.github.ducanhdz208.glassenger.core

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

    @Synchronized
    fun opened() {
        shut = false
        leftAt = null
    }

    /** Glassenger has opened something that it waits for: the camera, a picker, a question of the phone, the share sheet, the login page. */
    @Synchronized
    fun errand() {
        errand = true
    }

    /** The person is back on the page that opened it. */
    @Synchronized
    fun done() {
        errand = false
    }

    /** Nothing of Glassenger is in sight any more. */
    @Synchronized
    fun left(now: Long) {
        if (!shut) leftAt = now
    }

    /** Glassenger is in sight again. [after] is how many minutes it may be away. An errand may take longer than that, but not for ever. */
    @Synchronized
    fun back(now: Long, after: Int) {
        if (leftAt == null) return
        if (due(now, after) == 0L) shut = true
        leftAt = null
    }

    /**
     * In how many milliseconds the lock is shut. 0 when it is, also when nobody has come back to find it so: notifications have to
     * know before that. Null while Glassenger is in sight, where nothing runs out.
     */
    @Synchronized
    fun due(now: Long, after: Int): Long? {
        if (shut) return 0
        val away = now - (leftAt ?: return null)
        val most = (if (errand) maxOf(after, ERRAND) else after) * 60_000L
        // A clock that ran backwards is not the one that was asked before, so better ask the person.
        return if (away < 0 || away >= most) 0 else most - away
    }

    private companion object {
        const val ERRAND = 10
    }
}
