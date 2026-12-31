package io.github.ducanhdz208.glassenger.core

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** The small numbers and words that say that something waits, or keeps quiet. */
object Signs {
    /** How many chats have something new. A muted one asks for no attention. */
    fun unread(chats: List<Chat>): Int = chats.count { it.unread && !it.muted }

    /** What stands in the little round sign. */
    fun badge(count: Int): String = if (count > 99) "99+" else count.toString()

    /** Until when a muted chat keeps quiet. [until] is -1 for ever, and may be unknown, which is 0. */
    fun muted(until: Long, now: Long, zone: ZoneId): String {
        if (until <= now) return if (until < 0) "Muted until you turn it back on" else "Muted"
        val at = Instant.ofEpochMilli(until).atZone(zone)
        val days = ChronoUnit.DAYS.between(Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), at.toLocalDate())
        val clock = at.format(DateTimeFormatter.ofPattern("HH:mm"))
        return when (days) {
            0L -> "Muted until $clock"
            1L -> "Muted until tomorrow, $clock"
            else -> "Muted until ${at.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))}, $clock"
        }
    }
}
