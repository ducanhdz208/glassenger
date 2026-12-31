package io.github.ducanhdz208.glassenger.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// The arithmetic of the photo editor. There are three places a point can be: in the photo as it was taken (its own pixels), in the
// photo as it is seen after turning and mirroring, and on the screen. What is drawn or cut is kept in the first, so it stays on the photo.

data class Dot(val x: Float, val y: Float)

data class Frame(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
    val center get() = Dot((left + right) / 2, (top + bottom) / 2)

    fun holds(at: Dot) = at.x in left..right && at.y in top..bottom
    fun within(at: Dot) = Dot(at.x.coerceIn(left, right), at.y.coerceIn(top, bottom))
    fun overlap(other: Frame) = Frame(max(left, other.left), max(top, other.top), min(right, other.right), min(bottom, other.bottom))

    companion object {
        fun around(center: Dot, width: Float, height: Float) = Frame(center.x - width / 2, center.y - height / 2, center.x + width / 2, center.y + height / 2)
        fun between(a: Dot, b: Dot) = Frame(min(a.x, b.x), min(a.y, b.y), max(a.x, b.x), max(a.y, b.y))
    }
}

/** Mirrored first, if at all, and then [quarters] quarter turns with the clock. [width] and [height] are always those of the photo itself. */
data class Turn(val quarters: Int = 0, val mirrored: Boolean = false) {
    val sideways get() = quarters % 2 != 0

    fun turnedLeft() = copy(quarters = (quarters + 3) % 4)
    fun turnedRight() = copy(quarters = (quarters + 1) % 4)

    /** What is seen, mirrored from left to right: the mirror goes before the turns, which then run the other way. */
    fun flipped() = Turn((4 - quarters) % 4, !mirrored)

    fun seenWidth(width: Float, height: Float) = if (sideways) height else width
    fun seenHeight(width: Float, height: Float) = if (sideways) width else height

    fun seen(at: Dot, width: Float, height: Float): Dot {
        val x = if (mirrored) width - at.x else at.x
        return when (quarters) {
            1 -> Dot(height - at.y, x)
            2 -> Dot(width - x, height - at.y)
            3 -> Dot(at.y, width - x)
            else -> Dot(x, at.y)
        }
    }

    fun photo(at: Dot, width: Float, height: Float): Dot {
        val x: Float
        val y: Float
        when (quarters) {
            1 -> { x = at.y; y = height - at.x }
            2 -> { x = width - at.x; y = height - at.y }
            3 -> { x = width - at.y; y = at.x }
            else -> { x = at.x; y = at.y }
        }
        return Dot(if (mirrored) width - x else x, y)
    }

    fun seen(frame: Frame, width: Float, height: Float) = Frame.between(seen(Dot(frame.left, frame.top), width, height), seen(Dot(frame.right, frame.bottom), width, height))
    fun photo(frame: Frame, width: Float, height: Float) = Frame.between(photo(Dot(frame.left, frame.top), width, height), photo(Dot(frame.right, frame.bottom), width, height))

    /** How something tilted by [angle] degrees on the photo is seen. Words keep reading from left to right in a mirror, only their tilt is mirrored. */
    fun seenAngle(angle: Float) = (if (mirrored) -angle else angle) + 90f * quarters
    fun photoAngle(seen: Float) = (seen - 90f * quarters) * if (mirrored) -1 else 1
}

/** How the photo as it is seen lies on the screen: so large, and its corner there. */
data class Lens(val scale: Float, val x: Float, val y: Float) {
    fun screen(at: Dot) = Dot(at.x * scale + x, at.y * scale + y)
    fun seen(at: Dot) = Dot((at.x - x) / scale, (at.y - y) / scale)
    fun screen(frame: Frame) = Frame(frame.left * scale + x, frame.top * scale + y, frame.right * scale + x, frame.bottom * scale + y)
    fun seen(frame: Frame) = Frame((frame.left - x) / scale, (frame.top - y) / scale, (frame.right - x) / scale, (frame.bottom - y) / scale)

    /** Moved by [pan] and made [zoom] times as large, around [about] on the screen. */
    fun moved(about: Dot, zoom: Float, panX: Float, panY: Float) = Lens(scale * zoom, about.x - (about.x - x) * zoom + panX, about.y - (about.y - y) * zoom + panY)

    /** Changed as little as needed for a photo of [width] by [height] (as seen) to fill [window], and no larger than [most]. */
    fun filling(window: Frame, width: Float, height: Float, most: Float): Lens {
        val least = max(window.width / width, window.height / height)
        val next = scale.coerceIn(least, max(least, most))
        val about = window.center
        val sized = moved(about, next / scale, 0f, 0f)
        return Lens(next, sized.x.coerceIn(min(window.right - width * next, window.left), window.left), sized.y.coerceIn(min(window.bottom - height * next, window.top), window.top))
    }

    companion object {
        /** All of [what] as large as fits into [into], in its middle. */
        fun fit(what: Frame, into: Frame) = centred(min(into.width / what.width, into.height / what.height), what, into)

        /** So large that [what] covers [into], in its middle. */
        fun cover(what: Frame, into: Frame) = centred(max(into.width / what.width, into.height / what.height), what, into)

        private fun centred(scale: Float, what: Frame, into: Frame) = Lens(scale, into.center.x - what.center.x * scale, into.center.y - what.center.y * scale)
    }
}

/** A corner or an edge of the crop frame: [across] is -1 for the left side and 1 for the right, [down] the same for top and bottom. */
enum class Handle(val across: Int, val down: Int) {
    TOP_LEFT(-1, -1), TOP(0, -1), TOP_RIGHT(1, -1), RIGHT(1, 0), BOTTOM_RIGHT(1, 1), BOTTOM(0, 1), BOTTOM_LEFT(-1, 1), LEFT(-1, 0)
}

/** Which handle a finger [at] is on, with [reach] to every side of it. Corners win over edges, and of two the nearer one. */
fun Frame.handleAt(at: Dot, reach: Float): Handle? {
    fun offX(handle: Handle) = abs(at.x - if (handle.across < 0) left else right)
    fun offY(handle: Handle) = abs(at.y - if (handle.down < 0) top else bottom)
    Handle.entries.filter { it.across != 0 && it.down != 0 && offX(it) <= reach && offY(it) <= reach }.minByOrNull { offX(it) + offY(it) }?.let { return it }
    return Handle.entries.filter {
        if (it.across == 0) offY(it) <= reach && at.x in left..right else it.down == 0 && offX(it) <= reach && at.y in top..bottom
    }.minByOrNull { if (it.across == 0) offY(it) else offX(it) }
}

/**
 * The frame after [handle] was dragged by [dx] and [dy] from where this one is. It stays inside [bounds], keeps [ratio] (width by height) if
 * there is one, and no side gets shorter than [least].
 */
fun Frame.dragged(handle: Handle, dx: Float, dy: Float, bounds: Frame, ratio: Float?, least: Float): Frame {
    val (across, down) = handle.across to handle.down
    if (ratio == null) {
        val wide = min(least, width)
        val high = min(least, height)
        return Frame(
            if (across < 0) (left + dx).coerceIn(min(bounds.left, right - wide), right - wide) else left,
            if (down < 0) (top + dy).coerceIn(min(bounds.top, bottom - high), bottom - high) else top,
            if (across > 0) (right + dx).coerceIn(left + wide, max(bounds.right, left + wide)) else right,
            if (down > 0) (bottom + dy).coerceIn(top + high, max(bounds.bottom, top + high)) else bottom,
        )
    }
    val roomAcross = if (across > 0) bounds.right - left else if (across < 0) right - bounds.left else bounds.width
    val roomDown = if (down > 0) bounds.bottom - top else if (down < 0) bottom - bounds.top else bounds.height
    // A corner follows the direction in which the finger went further.
    val wanted = if (across != 0 && (down == 0 || abs(dx) >= abs(dy * ratio))) width + across * dx else (height + down * dy) * ratio
    val most = min(roomAcross, roomDown * ratio)
    val wide = wanted.coerceIn(min(max(least, least * ratio), most), most)
    val high = wide / ratio
    val x = if (across > 0) left else if (across < 0) right - wide else (center.x - wide / 2).coerceIn(bounds.left, max(bounds.left, bounds.right - wide))
    val y = if (down > 0) top else if (down < 0) bottom - high else (center.y - high / 2).coerceIn(bounds.top, max(bounds.top, bounds.bottom - high))
    return Frame(x, y, x + wide, y + high)
}

/** The shapes of a crop. All but the first two can be had upright or on their side; [turned] says which. */
enum class Shape {
    FREE, ORIGINAL, SQUARE, FOUR_THREE, WIDE;

    /** Width by height, for a photo that is seen [width] by [height]. */
    fun ratio(turned: Boolean, width: Float, height: Float): Float? {
        val lying = when (this) {
            FREE -> return null
            ORIGINAL -> width / height
            SQUARE -> 1f
            FOUR_THREE -> 4f / 3f
            WIDE -> 16f / 9f
        }
        return if (turned) 1 / lying else lying
    }
}

/** This frame in another shape: around the same middle, with the longer side as long as it was, as far as [bounds] let it. */
fun Frame.shaped(ratio: Float, bounds: Frame): Frame {
    val long = max(width, height)
    var wide = if (ratio >= 1) long else long * ratio
    val shrink = min(1f, min(bounds.width / wide, bounds.height / (wide / ratio)))
    wide *= shrink
    val high = wide / ratio
    val x = (center.x - wide / 2).coerceIn(bounds.left, max(bounds.left, bounds.right - wide))
    val y = (center.y - high / 2).coerceIn(bounds.top, max(bounds.top, bounds.bottom - high))
    return Frame(x, y, x + wide, y + high)
}

/**
 * How much larger a picture has to be drawn, turned by [degrees] around the middle of a frame of [width] by [height], so that the frame has no
 * empty corners. Then all that is seen lies inside what the frame showed before.
 */
fun coverScale(degrees: Float, width: Float, height: Float): Float {
    if (degrees == 0f || width <= 0 || height <= 0) return 1f
    val turned = Math.toRadians(abs(degrees).toDouble())
    return (kotlin.math.cos(turned) + max(height / width, width / height) * kotlin.math.sin(turned)).toFloat()
}

/** [at] turned by [degrees] with the clock, around nothing. */
fun rotated(at: Dot, degrees: Float): Dot {
    if (degrees == 0f) return at
    val turned = Math.toRadians(degrees.toDouble())
    val across = kotlin.math.cos(turned).toFloat()
    val down = kotlin.math.sin(turned).toFloat()
    return Dot(at.x * across - at.y * down, at.x * down + at.y * across)
}

/** How a straightened picture lies on the screen: turned by [degrees] and drawn [scale] times as large, around [about]. */
data class Tilt(val degrees: Float, val scale: Float, val about: Dot) {
    fun shown(at: Dot): Dot = rotated(Dot((at.x - about.x) * scale, (at.y - about.y) * scale), degrees).let { Dot(it.x + about.x, it.y + about.y) }

    /** The other way round: where a finger at [at] is on the picture as it was before. */
    fun under(at: Dot): Dot = rotated(Dot(at.x - about.x, at.y - about.y), -degrees).let { Dot(it.x / scale + about.x, it.y / scale + about.y) }

    /** A way of the finger as a way of the picture below. */
    fun undone(way: Dot): Dot = rotated(way, -degrees).let { Dot(it.x / scale, it.y / scale) }

    /**
     * The lens under which the picture, straightened around the middle of [frame] with [next] times the size, lies where it lies now. So a
     * frame that was drawn to another shape changes nothing that is seen.
     */
    fun moved(lens: Lens, frame: Dot, next: Float): Lens {
        val off = rotated(Dot(about.x - frame.x, about.y - frame.y), -degrees)
        val ratio = scale / next
        return Lens(lens.scale * ratio, frame.x + off.x / next + ratio * (lens.x - about.x), frame.y + off.y / next + ratio * (lens.y - about.y))
    }
}
