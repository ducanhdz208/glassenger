package io.github.ducanhdz208.glassenger.core

/** What goes of the things that another app has shared. */
object Sharing {
    /** All of [shared] in its order, but no more than [most] of those that are pictures. */
    fun <T> atMost(shared: List<T>, most: Int, picture: (T) -> Boolean): List<T> {
        var pictures = 0
        return shared.filter { !picture(it) || ++pictures <= most }
    }

    /** Up to [most] of several lists, each of them in turn, so that none is left out while another one is long. */
    fun <T> turns(lists: List<List<T>>, most: Int): List<T> =
        (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { at -> lists.mapNotNull { it.getOrNull(at) } }.take(most)

    /**
     * By which limit a video is made smaller for several chats at once: by the smallest, so that all of them get it, unless it can't
     * be made to fit there. [fits] tells whether it can.
     */
    fun limit(limits: List<Long>, fits: (Long) -> Boolean): Long {
        val least = limits.min()
        return if (fits(least)) least else limits.max()
    }
}
