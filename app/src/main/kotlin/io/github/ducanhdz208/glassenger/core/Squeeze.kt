package io.github.ducanhdz208.glassenger.core

import kotlin.math.min

/**
 * Whether a video goes out as it was filmed. A phone films a minute in several hundred megabytes, most of which nobody sees on another phone, and
 * all of them have to go up a mobile line. Knows nothing of Android.
 */
object Squeeze {
    /** What a video is made into: its shorter side in pixels, and how many bits a second of its picture takes. */
    data class Plan(val short: Int, val bits: Int)

    /**
     * [frames] is how many pictures a second has, or 0, [most] how many bytes the chat takes, [upwards] how many bits a second the network does, and
     * [pace] what [paceOf] said of the last one. [saving] is whether the person wants to spend little data. Null to leave it as it is.
     */
    fun plan(wide: Int, high: Int, frames: Float, millis: Long, bytes: Long, most: Long, upwards: Long, pace: Float = USUAL, saving: Boolean = false): Plan? {
        if (wide <= 0 || high <= 0 || millis <= 0 || bytes <= 0) return null
        val seconds = millis / 1000.0
        var short = min(min(wide, high), if (saving) SAVING_SHORT else SHORT)
        val shrinks = short / min(wide, high).toDouble()
        var bits = (wide * shrinks * high * shrinks * BITS * if (frames > 45) 1.4 else 1.0).coerceIn(LEAST, if (saving) SAVING_MOST else MOST)
        fun size() = (bits + SOUND) * seconds / 8
        if (size() > most * ROOM) {
            bits = most * ROOM * 8 / seconds - SOUND
            if (bits < LEAST) {
                // Too long to look good. Where it can't be sent as it is, a small and soft picture is still better than none.
                if (bytes <= most || bits < SMEAR) return null
                short = min(short, if (bits < SOFT) 360 else 480)
            } else if (bits < 2_500_000) short = min(short, 720)
        }
        if (bytes > most) return Plan(short, bits.toInt()) // or it could not be sent at all
        // Who saves data gets it smaller however fast the line is.
        if (saving) return Plan(short, bits.toInt()).takeIf { bytes >= TINY && size() < bytes * 0.7 }
        if (bytes < SMALL || size() > bytes * 0.7) return null
        val line = if (upwards <= 0) 10e6 else upwards.toDouble().coerceIn(1e6, 40e6) // what a phone says of its Wi-Fi is never reached
        val saves = (bytes - size()) * 8 / line
        val takes = 1 + seconds * pace * effort(wide, high)
        return if (saves > takes) Plan(short, bits.toInt()) else null
    }

    /** As good as it was: for a video that has to be written anew because a piece of it was cut off, or its sound. */
    fun keep(wide: Int, high: Int, millis: Long, bytes: Long): Plan {
        val bits = bytes * 8 / (millis.coerceAtLeast(1) / 1000.0) - SOUND
        // Not more than it had: what fitted before has to fit afterwards.
        return Plan(min(min(wide, high).coerceAtLeast(2), SHORT), bits.coerceIn(SMEAR, MOST).toInt())
    }

    /** How many seconds this phone works on a second of film, for the next [plan]: it took [took] milliseconds for [millis]. Phones differ a lot in that. */
    fun paceOf(wide: Int, high: Int, millis: Long, took: Long): Float = ((took - 500).coerceAtLeast(0) / millis.coerceAtLeast(1).toDouble() / effort(wide, high)).toFloat().coerceIn(0.03f, 20f)

    private fun effort(wide: Int, high: Int) = if (min(wide, high) > SHORT) 1.75 else 1.0

    const val USUAL = 0.2f

    private const val SHORT = 1080
    private const val BITS = 3.0 // for each pixel in a second: some 6 million at 1080p
    private const val LEAST = 900_000.0
    private const val MOST = 9_000_000.0
    private const val SOUND = 160_000
    private const val ROOM = 0.93 // an encoder does not keep to it exactly
    private const val SMALL = 8_000_000L
    private const val TINY = 2_000_000L
    private const val SAVING_SHORT = 720
    private const val SAVING_MOST = 2_200_000.0
    private const val SOFT = 500_000.0 // below this only 360p still shows something
    private const val SMEAR = 220_000.0
}
