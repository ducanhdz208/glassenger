package io.github.ducanhdz208.glassenger.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The calls of the list, day by day, and what is said about each. */
object CallBook {
    data class Day(val day: LocalDate, val calls: List<Called>)

    fun days(calls: List<Called>, zone: ZoneId): List<Day> =
        calls.sortedByDescending { it.ts }.groupBy { Instant.ofEpochMilli(it.ts).atZone(zone).toLocalDate() }.map { Day(it.key, it.value) }

    /** Only a call that came in and was not taken was missed by the person. */
    fun lost(call: Called): Boolean = call.missed && !call.mine

    fun what(call: Called): String = when {
        lost(call) -> if (call.video) "Missed video call" else "Missed voice call"
        call.failed -> if (call.video) "Video call, not connected" else "Voice call, not connected"
        call.missed -> if (call.video) "Video call, no answer" else "Voice call, no answer"
        call.mine -> if (call.video) "Outgoing video call" else "Outgoing voice call"
        else -> if (call.video) "Incoming video call" else "Incoming voice call"
    }
}
