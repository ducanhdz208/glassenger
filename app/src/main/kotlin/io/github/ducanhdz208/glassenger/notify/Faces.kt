package io.github.ducanhdz208.glassenger.notify

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.IconCompat
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import io.github.ducanhdz208.glassenger.ui.theme.Tint
import kotlinx.coroutines.withTimeoutOrNull

/** The pictures of people as notifications want them. */
object Faces {
    const val SIZE = 144

    /** Square, or null when it can't be had within [patience]. */
    suspend fun of(context: Context, address: String, patience: Long): Bitmap? {
        if (address.isEmpty()) return null
        val key = address.substringBefore('?')
        val request = ImageRequest.Builder(context).data(address).memoryCacheKey("$key small").diskCacheKey(key).size(SIZE).allowHardware(false).build()
        val found = withTimeoutOrNull(patience) { SingletonImageLoader.get(context).execute(request) } as? SuccessResult ?: return null
        val whole = found.image.toBitmap()
        val side = minOf(whole.width, whole.height)
        return Bitmap.createScaledBitmap(Bitmap.createBitmap(whole, (whole.width - side) / 2, (whole.height - side) / 2, side, side), SIZE, SIZE, true)
    }

    /** Round, as people are everywhere in Glassenger. */
    fun round(square: Bitmap): Bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888).also { round ->
        val middle = SIZE / 2f
        Canvas(round).drawCircle(middle, middle, middle, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) })
    }

    /** Somebody without a picture: the ball that stands for them in the app, as a square. */
    fun ball(id: String, name: String): Bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888).also { square ->
        val tint = Tint.of(id)
        val size = SIZE.toFloat()
        val letters = name.split(' ').filter { it.firstOrNull()?.isLetterOrDigit() == true }.let { listOfNotNull(it.firstOrNull(), it.drop(1).lastOrNull()) }.joinToString("") { it.take(1).uppercase() }
        Canvas(square).apply {
            drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, size, size, tint.from.toArgb(), tint.to.toArgb(), Shader.TileMode.CLAMP) })
            val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; textSize = size * 0.36f; textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
            drawText(letters, size / 2, size / 2 - (ink.ascent() + ink.descent()) / 2, ink)
        }
    }

    /** For the launcher, which cuts its own shape out of the middle two thirds. */
    fun icon(square: Bitmap): IconCompat {
        val whole = SIZE * 3 / 2
        val icon = Bitmap.createBitmap(whole, whole, Bitmap.Config.ARGB_8888)
        val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
        Canvas(icon).apply {
            drawBitmap(square, null, RectF(0f, 0f, whole.toFloat(), whole.toFloat()), smooth) // what shows when the shape is a little larger
            val edge = (whole - SIZE) / 2f
            drawBitmap(square, null, RectF(edge, edge, edge + SIZE, edge + SIZE), smooth)
        }
        return IconCompat.createWithAdaptiveBitmap(icon)
    }
}
