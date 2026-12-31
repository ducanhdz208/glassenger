package io.github.ducanhdz208.glassenger

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import io.github.ducanhdz208.glassenger.core.MessengerTheme
import io.github.ducanhdz208.glassenger.core.ThemeSide
import java.io.File
import kotlin.math.sin
import kotlin.random.Random

/** Made-up themes in the shape of Messenger's. Every picture is drawn here; nothing is taken from Meta. */
fun makeThemes(context: Context): List<MessengerTheme> {
    val folder = File(context.cacheDir, "themes").apply { mkdirs() }
    fun draw(name: String, paint: Canvas.() -> Unit): String {
        val file = File(folder, "$name-1.png")
        if (!file.exists()) {
            val picture = Bitmap.createBitmap(WIDE, HIGH, Bitmap.Config.ARGB_8888)
            Canvas(picture).paint()
            file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return "file://${file.path}"
    }
    fun plain(id: Int, name: String, vararg colors: Long) = MessengerTheme("$id", name, offered = true, light = ThemeSide(own = colors.toList()), dark = ThemeSide(own = colors.toList()))
    return listOf(
        MessengerTheme(MessengerTheme.USUAL, "Classic", usual = true, offered = true, light = ThemeSide(own = listOf(0xFF0099FF))),
        // A picture for the day and one for the night, and colours that go through the whole screen.
        MessengerTheme(
            "9001", "Harbour", offered = true,
            light = ThemeSide(
                own = listOf(0xFF1D5B8F, 0xFF2E8C97, 0xFFE07A4B), ownWords = 0xFFFFFFFF, theirs = listOf(0xE6FFFFFF), theirWords = 0xFF12263A, ground = listOf(0xFFD8ECF7),
                picture = draw("harbour-day") { sea(0xFFBFE3F5, 0xFFFBE3CF, 0xFF7FB7CF, 0xFFFFF4D6) }, bar = 0xFFE3F1F8, field = 0xFFEFF7FB, accent = 0xFF1D5B8F, pill = 0xFFFFFFFF,
            ),
            dark = ThemeSide(
                own = listOf(0xFF3A86C8, 0xFF35717F, 0xFFB2522B), ownWords = 0xFFFFFFFF, theirs = listOf(0xE61B2B3C), theirWords = 0xFFE6F2FA, ground = listOf(0xFF07121E),
                picture = draw("harbour-night") { sea(0xFF071523, 0xFF1D3A52, 0xFF0C2234, 0xFFE8EDF5) }, bar = 0xFF0B1B2A, field = 0xFF13273A, accent = 0xFF7CC0F0, pill = 0xFF1B2B3C,
            ),
        ),
        // Without a picture of its own for the night: Messenger has some of these too.
        MessengerTheme(
            "9002", "Meadow", offered = true,
            light = ThemeSide(
                own = listOf(0xFF2F7D32, 0xFF7CB342), theirs = listOf(0xFFF7FBE9), theirWords = 0xFF24361A, ground = listOf(0xFFEAF6D8, 0xFFCDE8B0),
                picture = draw("meadow") { meadow() }, bar = 0xFFF3FAE6, field = 0xFFFFFFFF, accent = 0xFF2F7D32,
            ),
        ),
        // Dark by day as well.
        lanterns(draw("lanterns") { lanterns() }),
        MessengerTheme(
            "9004", "Dusk hills", offered = true,
            light = ThemeSide(own = listOf(0xFF7B3FA0, 0xFFD6508A, 0xFFF39A5B), theirs = listOf(0xFFFFF0F5), theirWords = 0xFF3A1430, ground = listOf(0xFFFFE0D0, 0xFFF3C6E0, 0xFFCFC3F2), bar = 0xFFFFEFE8, accent = 0xFF7B3FA0),
            dark = ThemeSide(own = listOf(0xFF9A5CC4, 0xFFC24A7E, 0xFFB5622B), theirs = listOf(0xFF33203F), theirWords = 0xFFF7E8F5, ground = listOf(0xFF2A1230, 0xFF1A1034, 0xFF0C0A1C), bar = 0xFF241228, accent = 0xFFD9A6F5),
        ),
        plain(9011, "Plum", 0xFF8C3B73),
        plain(9012, "Mango", 0xFFFFDC2D, 0xFFFF8F1F), // light enough to ask for dark letters
        plain(9013, "Lagoon", 0xFF19C9FF, 0xFF0B6CF0),
        plain(9014, "Berry", 0xFF5E1A8A, 0xFFE0355A),
        plain(9015, "Moss", 0xFF13CF13),
        plain(9016, "Coral", 0xFFFF7E80),
        plain(9017, "Refused", 0xFF555B66),
        // No longer offered, and still worn by a chat.
        MessengerTheme("9090", "Last winter", light = ThemeSide(own = listOf(0xFF3E6FB0, 0xFF6FA8DC), theirs = listOf(0xFFE8F1FA), ground = listOf(0xFFF6FAFE, 0xFFDCE9F6)), dark = ThemeSide(own = listOf(0xFF2F5F9E, 0xFF4F86BC), theirs = listOf(0xFF1C2A3A), ground = listOf(0xFF0B131D, 0xFF101E2E))),
    )
}

private fun lanterns(picture: String) = ThemeSide(
    own = listOf(0xFFB3261E, 0xFFE0662F), theirs = listOf(0xD92B1B2E), theirWords = 0xFFFBE9D7, ground = listOf(0xFF140B1C), picture = picture, bar = 0xFF1A0F22, field = 0xFF2A1A30, accent = 0xFFFFB26B, pill = 0xFF3A2438,
).let { MessengerTheme("9003", "Lanterns", offered = true, light = it, dark = it) }

private const val WIDE = 540
private const val HIGH = 1170

private fun Canvas.sky(top: Long, bottom: Long) = drawPaint(Paint().apply { isDither = true; shader = LinearGradient(0f, 0f, 0f, HIGH * 0.7f, top.toInt(), bottom.toInt(), Shader.TileMode.CLAMP) })

private fun Canvas.sea(top: Long, bottom: Long, water: Long, light: Long) {
    sky(top, bottom)
    drawCircle(390f, 300f, 58f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = light.toInt() })
    for (row in 0..6) {
        val wave = Path().apply {
            val from = HIGH * (0.62f + row * 0.06f)
            moveTo(0f, HIGH.toFloat())
            for (x in 0..WIDE step 6) lineTo(x.toFloat(), from + sin(x / (46f + row * 9) + row * 1.7f) * (9f + row * 2.4f))
            lineTo(WIDE.toFloat(), HIGH.toFloat())
            close()
        }
        drawPath(wave, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = water.toInt(); alpha = 70 + row * 26 })
    }
}

private fun Canvas.meadow() {
    sky(0xFFEAF6D8, 0xFFB9DC95)
    val chance = Random(3)
    repeat(70) {
        val x = chance.nextFloat() * WIDE
        val y = HIGH * (0.25f + 0.75f * chance.nextFloat())
        val petal = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = listOf(0xFFFFFFFF, 0xFFFFE36E, 0xFFF7B7CF).random(chance).toInt(); alpha = 215 }
        val size = 5f + 7f * chance.nextFloat()
        for (turn in 0..4) { save(); rotate(turn * 72f, x, y); drawCircle(x, y - size, size * 0.72f, petal); restore() }
        drawCircle(x, y, size * 0.6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE8A020.toInt() })
    }
}

private fun Canvas.lanterns() {
    sky(0xFF140B1C, 0xFF3A1A2C)
    val chance = Random(11)
    repeat(26) {
        val x = chance.nextFloat() * WIDE
        val y = chance.nextFloat() * HIGH
        val size = 12f + 26f * chance.nextFloat()
        drawCircle(x, y, size * 3.4f, Paint().apply { shader = RadialGradient(x, y, size * 3.4f, 0x66FF9A3D, Color.TRANSPARENT, Shader.TileMode.CLAMP) })
        drawRoundRect(x - size * 0.7f, y - size, x + size * 0.7f, y + size, size * 0.5f, size * 0.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF2A24A.toInt(); alpha = 170 })
    }
}
