package io.github.ducanhdz208.glassenger

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import java.io.File

private enum class Hair { SHORT, LONG, BUN, CURLY }

private class Looks(val ground: Long, val skin: Long, val hair: Long, val cut: Hair, val shirt: Long, val glasses: Boolean = false, val beard: Boolean = false)

private const val FAIR = 0xFFFFD9B8
private const val TAN = 0xFFE9B384
private const val BROWN = 0xFFA96F48
private const val BLACK = 0xFF2A2230
private const val CHESTNUT = 0xFF6B3F2A
private const val BLOND = 0xFFE9B949
private const val GINGER = 0xFFC8552B
private const val GREY = 0xFFD5D5DD

private val cast = mapOf(
    "Main" to Looks(0xFFB9A5FF, TAN, BLACK, Hair.SHORT, 0xFF5B3FD6),
    "Mia" to Looks(0xFFFFC2D4, FAIR, CHESTNUT, Hair.LONG, 0xFFE0457B),
    "Lily" to Looks(0xFFBDE8C9, FAIR, GINGER, Hair.BUN, 0xFF2E8B62),
    "Dad" to Looks(0xFFBBD9FF, TAN, CHESTNUT, Hair.SHORT, 0xFF2F5FA8, glasses = true, beard = true),
    "Tom" to Looks(0xFFFFDF9E, BROWN, BLACK, Hair.CURLY, 0xFFE07A2E),
    "Hannah" to Looks(0xFFA8E4E6, FAIR, BLOND, Hair.LONG, 0xFF1F8A91, glasses = true),
    "Anna" to Looks(0xFFFFCDB0, BROWN, BLACK, Hair.BUN, 0xFFD2523C),
    "Kevin" to Looks(0xFFC9D4E6, FAIR, BLACK, Hair.SHORT, 0xFF46566E, glasses = true),
    "Thea" to Looks(0xFFE2C6F7, TAN, BLACK, Hair.LONG, 0xFF8746B8),
    "Grandma" to Looks(0xFFFFE0E6, FAIR, GREY, Hair.BUN, 0xFFA3546B, glasses = true),
)

/** Cartoon faces for the made-up people, the same one for a first name every time. */
class MakeFaces(private val context: Context) {
    fun of(name: String): String {
        val first = name.substringBefore(' ')
        val looks = cast[first] ?: cast.values.toList().let { it[Math.floorMod(first.hashCode(), it.size - 1)] } // Grandma's is hers alone
        val file = File(context.cacheDir, "face-$first.png")
        if (!file.exists()) {
            val picture = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888)
            Canvas(picture).face(looks)
            file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return "file://${file.path}"
    }
}

private fun Canvas.face(looks: Looks) {
    fun fill(color: Long) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toInt() }
    fun line(color: Long, width: Float) = fill(color).apply { style = Paint.Style.STROKE; strokeWidth = width; strokeCap = Paint.Cap.ROUND }
    fun oval(left: Float, top: Float, right: Float, bottom: Float) = Path().apply { addOval(left, top, right, bottom, Path.Direction.CW) }
    val hair = fill(looks.hair)
    val skin = fill(looks.skin)
    drawColor(looks.ground.toInt())
    when (looks.cut) {
        Hair.LONG -> drawRoundRect(82f, 66f, 238f, 268f, 78f, 78f, hair)
        Hair.BUN -> drawCircle(160f, 54f, 30f, hair)
        Hair.CURLY -> for ((x, y) in listOf(104f to 132f, 106f to 98f, 130f to 72f, 162f to 62f, 194f to 74f, 214f to 100f, 216f to 132f)) drawCircle(x, y, 30f, hair)
        Hair.SHORT -> Unit
    }
    drawOval(58f, 246f, 262f, 420f, fill(looks.shirt))
    drawRoundRect(138f, 206f, 182f, 270f, 22f, 22f, skin)
    drawCircle(98f, 158f, 15f, skin)
    drawCircle(222f, 158f, 15f, skin)
    val head = oval(98f, 76f, 222f, 232f)
    drawPath(head, skin)
    if (looks.beard) drawPath(Path(head).apply { op(oval(106f, 60f, 214f, 196f), Path.Op.DIFFERENCE) }, hair)
    // The hair ends in a line across the forehead that leans to one side.
    drawPath(oval(92f, 64f, 228f, 236f).apply { op(oval(92f, 112f, 262f, 330f), Path.Op.DIFFERENCE); op(Path().apply { addRect(80f, 50f, 240f, 158f, Path.Direction.CW) }, Path.Op.INTERSECT) }, hair)
    for (x in listOf(135f, 185f)) {
        drawCircle(x, 160f, 7.5f, fill(0xFF2A2230))
        drawCircle(x + 2.5f, 157f, 2.5f, fill(0xFFFFFFFF))
        drawCircle(if (x < 160) x - 12 else x + 12, 182f, 10f, fill(0x55FF6B6B))
        if (looks.glasses) drawCircle(x, 160f, 20f, line(0xFF3A3346, 5f))
    }
    if (looks.glasses) drawLine(155f, 158f, 165f, 158f, line(0xFF3A3346, 5f))
    drawArc(142f, 176f, 178f, 204f, 20f, 140f, false, line(if (looks.beard) 0xFFFFFFFF else 0xFF8A3B3B, 5.5f))
}
