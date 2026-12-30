package io.github.ducanhdz208.orbit.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.runtime.Immutable
import io.github.ducanhdz208.orbit.R
import io.github.ducanhdz208.orbit.core.Frame
import io.github.ducanhdz208.orbit.core.Lens
import io.github.ducanhdz208.orbit.core.Shape
import io.github.ducanhdz208.orbit.core.Dot
import io.github.ducanhdz208.orbit.core.Turn
import java.io.File
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// What is put on a photo, and how it is drawn: the same code paints the screen and the saved file, so the two can't differ.

/** Something on the photo. All places and sizes are in pixels of the photo itself. */
internal sealed interface Mark

/** A line that was drawn with a finger. */
internal class Stroke(val points: List<Dot>, val colour: Int, val width: Float, val marker: Boolean) : Mark

/** Words or one emoji. [size] is the height of the letters, [wrap] where a line breaks, in hundredths of [size]. */
@Immutable
internal data class Label(
    val id: Long, val text: String, val colour: Int, val ground: Boolean, val emoji: Boolean,
    val at: Dot, val size: Float, val angle: Float, val wrap: Int,
) : Mark

/** The photo as it is at one moment. A step back brings an earlier one. */
@Immutable
internal data class Edit(val turn: Turn, val crop: Frame, val shape: Shape, val tall: Boolean, val marks: List<Mark>)

/** The line through the middles between the points, curved toward the points themselves. It grows with the finger. */
internal class Trail(first: Dot) {
    val points = arrayListOf(first)
    private val path = Path().apply { moveTo(first.x, first.y) }

    fun add(next: Dot) {
        val last = points.last()
        if (points.size == 1) path.lineTo((last.x + next.x) / 2, (last.y + next.y) / 2) else path.quadTo(last.x, last.y, (last.x + next.x) / 2, (last.y + next.y) / 2)
        points += next
    }

    /** Up to where the finger is. */
    fun line() = Path(path).apply { lineTo(points.last().x, points.last().y) }

    companion object {
        fun of(points: List<Dot>) = Trail(points.first()).apply { for (at in points.drop(1)) add(at) }.line()
    }
}

/** A letter is laid out this high and then scaled, so that lines break the same way on every size. */
private const val EM = 100f
private const val SIDE = 30f
private const val EDGE = 14f
private const val ROUND = 30f

internal class Ink(context: Context) {
    private val face = context.resources.getFont(R.font.inter)
    private val lines = IdentityHashMap<Stroke, Path>()
    private val words = HashMap<Label, StaticLayout>()
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val ground = Paint(Paint.ANTI_ALIAS_FLAG)
    private val matrix = Matrix()

    /** Sets [canvas] up so that what is drawn in pixels of the photo lands where the photo is seen. */
    fun onPhoto(canvas: Canvas, turn: Turn, lens: Lens, width: Float, height: Float) {
        fun at(x: Float, y: Float) = lens.screen(turn.seen(Dot(x, y), width, height))
        val zero = at(0f, 0f)
        val across = at(width, 0f)
        val down = at(0f, height)
        matrix.setValues(floatArrayOf((across.x - zero.x) / width, (down.x - zero.x) / height, zero.x, (across.y - zero.y) / width, (down.y - zero.y) / height, zero.y, 0f, 0f, 1f))
        canvas.concat(matrix)
    }

    fun draw(canvas: Canvas, mark: Mark, turn: Turn, lens: Lens, width: Float, height: Float) {
        canvas.save()
        when (mark) {
            is Stroke -> {
                onPhoto(canvas, turn, lens, width, height)
                if (mark.points.size == 1) dot(canvas, mark.points[0], mark.colour, mark.width, mark.marker)
                else line(canvas, lines.getOrPut(mark) { Trail.of(mark.points) }, mark.colour, mark.width, mark.marker)
            }
            is Label -> {
                val at = lens.screen(turn.seen(mark.at, width, height))
                canvas.translate(at.x, at.y)
                canvas.rotate(turn.seenAngle(mark.angle))
                val scale = mark.size * lens.scale / EM
                canvas.scale(scale, scale)
                label(canvas, mark)
            }
        }
        canvas.restore()
    }

    /** In pixels of the photo, see [onPhoto]. */
    fun line(canvas: Canvas, path: Path, colour: Int, width: Float, marker: Boolean) {
        pen.color = colour
        if (marker) pen.alpha = MARKER
        pen.strokeWidth = width
        pen.style = Paint.Style.STROKE
        canvas.drawPath(path, pen)
    }

    fun dot(canvas: Canvas, at: Dot, colour: Int, width: Float, marker: Boolean) {
        pen.color = colour
        if (marker) pen.alpha = MARKER
        pen.style = Paint.Style.FILL
        canvas.drawCircle(at.x, at.y, width / 2, pen)
    }

    private fun label(canvas: Canvas, label: Label) {
        val layout = layout(label)
        val wide = widest(layout)
        if (label.ground) {
            ground.color = label.colour
            canvas.drawRoundRect(RectF(-wide / 2 - SIDE, -layout.height / 2f - EDGE, wide / 2 + SIDE, layout.height / 2f + EDGE), ROUND, ROUND, ground)
        }
        canvas.translate(-layout.width / 2f, -layout.height / 2f)
        layout.draw(canvas)
    }

    private fun widest(layout: StaticLayout) = (0 until layout.lineCount).maxOf { layout.getLineWidth(it) }

    private fun layout(label: Label): StaticLayout = words.getOrPut(label.copy(id = 0, at = Dot(0f, 0f), size = 0f, angle = 0f)) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG)
        paint.textSize = EM
        paint.typeface = face
        paint.fontVariationSettings = "'wght' 700, 'opsz' 28"
        paint.color = if (label.ground) readableOn(label.colour) else label.colour
        // Words without a ground lift off a light photo with a soft shadow.
        if (!label.ground && !label.emoji) paint.setShadowLayer(8f, 0f, 3f, 0x66000000)
        val wide = max(1, min(ceil(Layout.getDesiredWidth(label.text, paint)).toInt(), label.wrap))
        StaticLayout.Builder.obtain(label.text, 0, label.text.length, paint, wide).setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build()
    }

    /** Whether a finger [at] (on the screen) is on [label]. Small words can be taken hold of as if they were [least] wide and high. */
    fun hits(label: Label, at: Dot, turn: Turn, lens: Lens, width: Float, height: Float, least: Float): Boolean {
        val layout = layout(label)
        val middle = lens.screen(turn.seen(label.at, width, height))
        val tilt = -Math.toRadians(turn.seenAngle(label.angle).toDouble())
        val x = at.x - middle.x
        val y = at.y - middle.y
        val scale = label.size * lens.scale / EM
        val across = abs(x * cos(tilt) - y * sin(tilt)).toFloat()
        val down = abs(x * sin(tilt) + y * cos(tilt)).toFloat()
        return across <= max((widest(layout) / 2 + SIDE) * scale, least / 2) && down <= max((layout.height / 2 + EDGE) * scale, least / 2)
    }
}

private const val MARKER = 0x80

/** Black or white, whichever can be read on [colour]. */
internal fun readableOn(colour: Int): Int {
    val light = 0.299 * android.graphics.Color.red(colour) + 0.587 * android.graphics.Color.green(colour) + 0.114 * android.graphics.Color.blue(colour)
    return if (light > 150) android.graphics.Color.BLACK else android.graphics.Color.WHITE
}

/** A photo that is being edited: a copy that is small enough to be moved about, and how large the photo really is, upright. */
internal class Opened(val bitmap: Bitmap, val width: Float, val height: Float)

private const val SHOWN = 2560
private const val LARGEST = 4096

/** More pixels than these are not decoded at once: some 100 MB, whatever the camera made. */
private const val MOST_PIXELS = 24_000_000f

/** Null for what can't be read, and for what moves: editing would stop it. */
internal fun openPhoto(context: Context, uri: Uri): Opened? {
    var width = 0
    var height = 0
    var moves = false
    val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        width = info.size.width
        height = info.size.height
        moves = info.isAnimated
        val share = SHOWN / max(width, height).toFloat()
        if (share < 1) decoder.setTargetSize(max(1, (width * share).roundToInt()), max(1, (height * share).roundToInt()))
    }
    return if (moves) null else Opened(bitmap, width.toFloat(), height.toFloat())
}

/**
 * The edited photo as a new file, as sharp as the photo allows up to [LARGEST] pixels on its longer side. It is written from pixels alone:
 * where and with what the photo was taken stays behind.
 */
internal fun savePhoto(context: Context, uri: Uri, edit: Edit, ink: Ink): File {
    var width = 0f
    var height = 0f
    var cut = Rect()
    var shareX = 1f
    var shareY = 1f
    val decoded = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.isMutableRequired = true
        width = info.size.width.toFloat()
        height = info.size.height.toFloat()
        val share = minOf(1f, LARGEST / max(edit.crop.width, edit.crop.height), sqrt(MOST_PIXELS / (width * height)))
        val all = android.util.Size(max(1, (width * share).roundToInt()), max(1, (height * share).roundToInt()))
        if (share < 1) decoder.setTargetSize(all.width, all.height)
        shareX = all.width / width
        shareY = all.height / height
        val left = (edit.crop.left * shareX).roundToInt().coerceIn(0, all.width - 1)
        val top = (edit.crop.top * shareY).roundToInt().coerceIn(0, all.height - 1)
        cut = Rect(left, top, (edit.crop.right * shareX).roundToInt().coerceIn(left + 1, all.width), (edit.crop.bottom * shareY).roundToInt().coerceIn(top + 1, all.height))
        if (cut.width() < all.width || cut.height() < all.height) decoder.crop = cut
    }
    val clear = decoded.hasAlpha() && seenThrough(decoded)
    val turn = edit.turn
    val wide = if (turn.sideways) decoded.height else decoded.width
    val high = if (turn.sideways) decoded.width else decoded.height
    val upright = turn.quarters == 0 && !turn.mirrored
    // The same kind of pixels: a photo of 16 bits has a colour space that 8 bits can't hold.
    val out = if (upright) decoded else Bitmap.createBitmap(wide, high, decoded.config!!, true, decoded.colorSpace!!)
    // A map of what shines brighter would go on shining through the marks.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) out.gainmap = null
    val canvas = Canvas(out)
    // The lens that lays the cut part of the photo, as seen, exactly on the new picture.
    val kept = turn.seen(Frame(cut.left / shareX, cut.top / shareY, cut.right / shareX, cut.bottom / shareY), width, height)
    val lens = Lens(wide / kept.width, -kept.left * wide / kept.width, -kept.top * wide / kept.width)
    if (!upright) {
        canvas.save()
        ink.onPhoto(canvas, turn, lens, width, height)
        canvas.drawBitmap(decoded, null, RectF(cut.left / shareX, cut.top / shareY, cut.right / shareX, cut.bottom / shareY), Paint(Paint.FILTER_BITMAP_FLAG))
        canvas.restore()
        decoded.recycle()
    }
    for (mark in edit.marks) ink.draw(canvas, mark, turn, lens, width, height)
    out.setHasAlpha(clear)
    val file = File(context.cacheDir, "outgoing-edit-${System.nanoTime()}.${if (clear) "png" else "jpg"}")
    file.outputStream().use { check(out.compress(if (clear) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 92, it)) }
    out.recycle()
    return file
}

/** Whether any pixel lets something through. Many files have room for that and don't use it. */
private fun seenThrough(bitmap: Bitmap): Boolean {
    val row = IntArray(bitmap.width)
    return (0 until bitmap.height).any { y ->
        bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
        row.any { it ushr 24 != 0xFF }
    }
}
