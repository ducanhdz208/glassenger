package io.github.ducanhdz208.glassenger.core

/** Chance that is no chance: what somebody gets by it, such as their colour, stays theirs. */
object Field {

    /** A number from 0 to 1 that is always the same for the same person. */
    internal fun direction(id: String): Float {
        var hash = 0x811C9DC5.toInt()
        for (c in id) hash = (hash xor c.code) * 0x01000193
        return ((hash ushr 8) and 0xFFFF) / 65536f
    }
}
