package io.github.ducanhdz208.glassenger

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Reaction
import java.io.File

/** Three invented views, wide, tall and square, in which one sees at once how much of them is cut off. */
fun drawViews(context: Context): List<String> = listOf(
    Triple(1600, 900, listOf(0xFFFF9A5A, 0xFFE0457B, 0xFF2B1B4D)),
    Triple(1080, 1620, listOf(0xFF8FD3F4, 0xFF4A90D9, 0xFF123A5C)),
    Triple(1200, 1200, listOf(0xFFFFE29A, 0xFF7BC67E, 0xFF1F5E4A)),
).mapIndexed { index, (width, height, colors) ->
    val file = File(context.cacheDir, "view-$index.jpg")
    if (!file.exists()) {
        val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val (sky, glow, land) = colors.map { it.toInt() }
        paint.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), sky, glow, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
        paint.color = Color.argb(230, 255, 255, 255)
        canvas.drawCircle(width * 0.7f, height * 0.28f, minOf(width, height) * 0.11f, paint)
        for ((step, peak) in listOf(0.62f, 0.72f, 0.82f).withIndex()) {
            paint.color = land
            paint.alpha = 120 + 60 * step
            canvas.drawPath(
                Path().apply {
                    moveTo(0f, height.toFloat())
                    lineTo(0f, height * (peak + 0.06f))
                    for (part in 1..6) lineTo(width * part / 6f, height * (peak + if ((part + step) % 2 == 0) 0.09f else -0.05f))
                    lineTo(width.toFloat(), height.toFloat())
                    close()
                },
                paint,
            )
        }
        // A thin frame, so that a cut edge is seen.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 14f
        paint.color = Color.WHITE
        canvas.drawRect(20f, 20f, width - 20f, height - 20f, paint)
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }
    "file://${file.path}"
}

/** Things to touch: photos of every shape from both sides, and messages that answer to a reaction in every way that Messenger does. */
fun toTouch(chat: Chat, views: List<String>): List<Message> {
    val who = chat.short
    var number = 0
    fun say(ago: Int, mine: Boolean, text: String = "", view: Int = -1, reactions: List<Reaction> = emptyList(), secret: Boolean = false): Message {
        val (width, height) = listOf(1600 to 900, 1080 to 1620, 1200 to 1200).getOrElse(view) { 0 to 0 }
        return Message(
            "${chat.id}-t${number++}", if (mine) "Me" else who, if (mine) "me" else chat.id, "", mine, chat.activity - ago * 60_000L, if (view < 0) Message.TEXT else Message.PHOTO, text,
            if (view < 0) "" else if (secret) "glassenger:$view" else views[view], width, height, reactions = reactions,
        )
    }
    return listOf(
        say(90, false, view = 0), say(89, true, view = 1), say(80, false, view = 2, reactions = listOf(Reaction("😆", who = who))), say(79, true, view = 0), say(78, false, view = 1, secret = true),
        say(60, false, "ok"), say(59, true, "yes"), say(50, false, "🎉🎉"), say(40, true, "already liked", reactions = listOf(Reaction("❤️", who = who))),
        say(30, false, "this one has both", reactions = listOf(Reaction("😆", 2, who = "Lily, Kevin"), Reaction("👍", who = "Mia"))),
        say(20, true, "a reaction to this comes late"), say(19, false, "a reaction to this is refused"),
        say(10, true, "and this is a longer line of one's own, so that there is something to tap at the far left"),
    )
}
