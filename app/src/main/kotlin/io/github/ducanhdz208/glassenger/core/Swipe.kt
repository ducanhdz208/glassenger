package io.github.ducanhdz208.glassenger.core

import kotlin.math.abs

/**
 * What a finger that goes sideways over a line of the chat list means. A distance below zero goes to the left, where the chat is put
 * away, and one above it goes to the right, where it can be muted and marked. All of them are in pixels.
 */
object Swipe {
    enum class Claim { WAIT, TAKE, LEAVE }

    enum class Rest { CLOSED, MARKS, PUT, ARCHIVE }

    /** How much of the line has to be passed, so that letting go puts the chat away. */
    private const val AWAY = 0.5f

    /** Whose a finger is that has come so far: that of the line, or that of the list which goes up and down. */
    fun claim(dx: Float, dy: Float, slop: Float): Claim = when {
        abs(dy) > slop && abs(dy) >= abs(dx) -> Claim.LEAVE
        abs(dx) > slop && abs(dx) > abs(dy) * 1.2f -> Claim.TAKE
        else -> Claim.WAIT
    }

    /** Whether it began where Android takes it as a step back. [left] and [right] are 0 with buttons to get around. */
    fun atEdge(x: Float, width: Float, left: Float, right: Float): Boolean = x < left || x > width - right

    /** How far the line goes with the finger. To the right there are two buttons of [button] each, and beyond them it gives way less. */
    fun follow(finger: Float, width: Float, button: Float): Float = when {
        finger > button * 2 -> button * 2 + (finger - button * 2) * 0.2f
        else -> finger.coerceAtLeast(-width)
    }

    /** Whether the chat is put away if the finger lets go now. */
    fun armed(offset: Float, width: Float): Boolean = width > 0 && -offset >= width * AWAY

    /** Where the line goes when the finger leaves it at [offset] with [speed] pixels a second. [fling] is the speed of a flick. */
    fun rest(offset: Float, speed: Float, width: Float, button: Float, fling: Float): Rest = when {
        offset < 0 -> when {
            speed > fling -> Rest.CLOSED
            armed(offset, width) -> Rest.ARCHIVE
            // A flick alone never puts a chat away. It only shows the button.
            -offset > button / 2 -> Rest.PUT
            else -> Rest.CLOSED
        }
        offset > 0 -> when {
            speed < -fling -> Rest.CLOSED
            offset > button || speed > fling -> Rest.MARKS
            else -> Rest.CLOSED
        }
        else -> Rest.CLOSED
    }
}
