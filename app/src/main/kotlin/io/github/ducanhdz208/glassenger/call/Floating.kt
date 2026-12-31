package io.github.ducanhdz208.glassenger.call

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Context
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.util.Rational
import android.widget.FrameLayout
import io.github.ducanhdz208.glassenger.R
import kotlin.math.roundToInt

/** The small window in which a call goes on while somebody is elsewhere: Android's picture-in-picture. */
object Floating {
    /** What the window depends on. Android is only told when one of these changes. */
    data class Look(val floats: Boolean, val wide: Int, val high: Int, val muted: Boolean, val filmed: Boolean, val films: Boolean, val name: String, val video: Boolean)

    /** How wide the window is and how high, for a picture that is [shape] times as wide as high. Never as narrow as a whole screen: that is no small window any more. */
    fun shape(shape: Float): Pair<Int, Int> = ((if (shape > 0) shape else TALL).coerceIn(TALL, 1 / TALL) * 100).roundToInt() to 100

    fun params(context: Context, look: Look, screen: Rect): PictureInPictureParams = PictureInPictureParams.Builder()
        .setAspectRatio(Rational(look.wide, look.high)).setAutoEnterEnabled(look.floats).setSourceRectHint(middle(screen, look)).setSeamlessResizeEnabled(true).setTitle(look.name)
        .setSubtitle(if (look.video) "Video call" else "Voice call")
        .setActions(
            listOfNotNull(
                if (look.films) deed(context, if (look.filmed) R.drawable.call_film else R.drawable.call_film_off, if (look.filmed) "Turn the camera off" else "Turn the camera on", CallService.CAMERA, 9) else null,
                deed(context, if (look.muted) R.drawable.call_mic_off else R.drawable.call_mic, if (look.muted) "Unmute" else "Mute", CallService.MUTE, 8),
                deed(context, R.drawable.call_end, "End call", CallService.END, 5),
            ),
        ).build()

    private fun deed(context: Context, icon: Int, name: String, what: String, id: Int) =
        RemoteAction(Icon.createWithResource(context, icon), name, name, PendingIntent.getService(context, id, CallService.asks(context, what), PendingIntent.FLAG_IMMUTABLE))

    /** The part of the screen that the window takes with it while it shrinks. */
    private fun middle(screen: Rect, look: Look): Rect {
        val shape = look.wide / look.high.toFloat()
        val wide = minOf(screen.width(), (screen.height() * shape).roundToInt())
        val high = minOf(screen.height(), (screen.width() / shape).roundToInt())
        return Rect(0, 0, wide, high).apply { offset(screen.left + (screen.width() - wide) / 2, screen.top + (screen.height() - high) / 2) }
    }

    private const val TALL = 9 / 16f
}

/**
 * Holds the page of a call. In the small window the page keeps the size that it had and is only drawn smaller: a page as wide as a thumb would lay
 * itself out anew, without the buttons that Glassenger presses. The window shows the middle of it, as Android does while the window moves, so that nothing
 * jumps. [onPart] hears how high the window is for its width, or 0 for the whole screen, for the page to fit its pictures into that.
 */
@SuppressLint("ViewConstructor")
class Stage(context: Context, private val small: () -> Boolean, private val onPart: (Float) -> Unit) : FrameLayout(context) {
    private var wide = 0
    private var high = 0
    private var part = 0f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        if (!small() || wide == 0) {
            wide = w
            high = h
        }
        setMeasuredDimension(w, h)
        for (i in 0 until childCount) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(wide, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(high, MeasureSpec.EXACTLY))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val w = right - left
        val shrunk = small() && w > 0 && wide > 0
        val now = if (shrunk) (bottom - top) / w.toFloat() else 0f
        for (i in 0 until childCount) getChildAt(i).run {
            layout(0, 0, wide, high)
            pivotX = 0f
            pivotY = 0f
            scaleX = if (shrunk) w / wide.toFloat() else 1f
            scaleY = scaleX
            translationY = if (shrunk) (now * wide - high) / 2 * scaleY else 0f
        }
        if (now == part) return
        part = now
        onPart(now)
    }
}
