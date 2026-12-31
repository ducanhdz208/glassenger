package io.github.ducanhdz208.glassenger.core

/**
 * What a notification may give away while the app lock is shut: that something has come, and nothing else. No name, no words, no
 * picture, nothing to tap but the notification itself, and no bubble.
 */
object Curtain {
    enum class About { MESSAGE, REACTION, UNSENT, CALL }

    fun words(about: About, count: Int = 1): String = when (about) {
        About.MESSAGE -> News.hidden(maxOf(1, count))
        About.REACTION -> "New reaction"
        About.UNSENT -> "A message was not sent"
        About.CALL -> "Missed call"
    }

    /**
     * What a notification that is up when the lock shuts says from then on, or null when it goes. One that is only there for its
     * bubble ([kept]), or was swiped away while its bubble stayed ([swiped]), has nothing to say.
     */
    fun over(about: About, count: Int, kept: Boolean, swiped: Boolean): String? = if (kept || swiped) null else words(about, count)
}
