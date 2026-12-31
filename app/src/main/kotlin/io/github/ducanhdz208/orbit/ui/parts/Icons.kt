package io.github.ducanhdz208.orbit.ui.parts

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette

/** The app's own symbols, drawn on a 24 by 24 grid with round ends. */
object Icons {

    private val ink = SolidColor(Color.Black)

    private fun icon(name: String, build: ImageVector.Builder.() -> Unit) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply(build).build()

    private fun ImageVector.Builder.line(path: String, width: Float = 2.2f) = addPath(
        addPathNodes(path), stroke = ink, strokeLineWidth = width,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    )

    private fun ImageVector.Builder.solid(path: String) = addPath(addPathNodes(path), fill = ink)

    private fun ImageVector.Builder.evenOdd(path: String) = addPath(addPathNodes(path), pathFillType = PathFillType.EvenOdd, fill = ink)

    private fun circle(x: Float, y: Float, r: Float) =
        "M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

    val Plus = icon("plus") { line("M12 5V19M5 12H19", 2.4f) }
    val Minus = icon("minus") { line("M5 12H19", 2.4f) }
    val Check = icon("check") { line("M5 12.8L10 17.6L19.2 7", 2.6f) }
    val Cross = icon("cross") { line("M6 6L18 18M18 6L6 18", 2.4f) }
    val Back = icon("back") { line("M15.5 4L7.5 12L15.5 20", 2.4f) }
    val Forward = icon("forward") { line("M8.5 4L16.5 12L8.5 20", 2.8f) }
    val Pen = icon("pen") { line("M4.5 19.5L5.6 15L15.8 4.8a2 2 0 0 1 2.8 0l0.6 0.6a2 2 0 0 1 0 2.8L9 18.4z", 2.1f) }
    val Open = icon("open") { line("M10 5H6.5A2 2 0 0 0 4.5 7V17.5a2 2 0 0 0 2 2H17a2 2 0 0 0 2 -2V14M14 4.5H19.5V10M19 5L11.5 12.5", 2.1f) }
    val ArrowUp = icon("send") { line("M12 19.5V5M5.8 11.2L12 5L18.2 11.2", 2.6f) }
    val Search = icon("search") { line(circle(10.5f, 10.5f, 6.3f) + "M15.3 15.3L20 20", 2.4f) }
    val Orbit = icon("orbit") {
        line(circle(12f, 12f, 8.8f), 1.9f)
        solid(circle(12f, 12f, 4.1f) + circle(18.4f, 6f, 2.7f))
    }
    val Chats = icon("chats") { line("M9 6.5H20M9 12H20M9 17.5H20", 2.4f); solid(circle(4.6f, 6.5f, 1.6f) + circle(4.6f, 12f, 1.6f) + circle(4.6f, 17.5f, 1.6f)) }
    val You = icon("you") { solid(circle(12f, 7.8f, 4.2f) + "M4 19.4a8 6.4 0 0 1 16 0a1.3 1.3 0 0 1 -1.3 1.3H5.3A1.3 1.3 0 0 1 4 19.4z") }
    val Lock = icon("lock") {
        line("M8 11V8.2a4 4 0 0 1 8 0V11", 2.2f)
        solid("M7.2 10.4h9.6a2.4 2.4 0 0 1 2.4 2.4v5.4a2.4 2.4 0 0 1 -2.4 2.4h-9.6a2.4 2.4 0 0 1 -2.4 -2.4v-5.4a2.4 2.4 0 0 1 2.4 -2.4z")
    }
    val Pin = icon("pin") {
        solid("M8.2 3.2h7.6a1 1 0 0 1 0.6 1.8l-1.3 1v4.4l2.7 2.3a1.1 1.1 0 0 1 -0.7 1.9H6.9a1.1 1.1 0 0 1 -0.7 -1.9l2.7 -2.3V6l-1.3 -1a1 1 0 0 1 0.6 -1.8z")
        line("M12 14.6V20.6", 2f)
    }
    val Muted = icon("muted") {
        solid("M12 3.2a5.8 5.8 0 0 0 -5.8 5.8v3.6l-1.5 2.9a1 1 0 0 0 0.9 1.5h12.8a1 1 0 0 0 0.9 -1.5l-1.5 -2.9V9A5.8 5.8 0 0 0 12 3.2z")
        line("M4 3.6L20.4 20.6", 2.2f)
    }
    val Picture = icon("picture") {
        evenOdd(
            "M6.2 3.1H17.8A3.4 3.4 0 0 1 21.2 6.5V17.5A3.4 3.4 0 0 1 17.8 20.9H6.2A3.4 3.4 0 0 1 2.8 17.5V6.5A3.4 3.4 0 0 1 6.2 3.1Z " +
                "M4.95 15.1V6.7A1.5 1.5 0 0 1 6.45 5.2H17.55A1.5 1.5 0 0 1 19.05 6.7V15.2" +
                "L14.45 11.8C13.3 10.95 11.85 10.95 10.7 11.8L4.95 15.1Z " +
                circle(8.3f, 8.5f, 1.5f),
        )
    }
    val HangUp = icon("hang up") {
        solid("M12 8.6c-3.6 0 -6.9 1 -9.4 2.9a2 2 0 0 0 -0.7 2.1l0.6 2.2a1.6 1.6 0 0 0 1.9 1.1l3 -0.7a1.6 1.6 0 0 0 1.2 -1.5v-1.9a11.5 11.5 0 0 1 6.8 0v1.9a1.6 1.6 0 0 0 1.2 1.5l3 0.7a1.6 1.6 0 0 0 1.9 -1.1l0.6 -2.2a2 2 0 0 0 -0.7 -2.1C18.9 9.6 15.6 8.6 12 8.6z")
    }
    val Mic = icon("mic") {
        solid("M12 2.3A3.35 3.35 0 0 1 15.35 5.65V10.55A3.35 3.35 0 0 1 8.65 10.55V5.65A3.35 3.35 0 0 1 12 2.3Z")
        line("M5.6 9.9V10.65A6.4 6.4 0 0 0 18.4 10.65V9.9M12 17.05V20.45M8.1 20.45H15.9", 2.3f)
    }
    val MicOff = icon("mic off") {
        solid("M12 2.3A3.35 3.35 0 0 1 15.35 5.65V10.55A3.35 3.35 0 0 1 8.65 10.55V5.65A3.35 3.35 0 0 1 12 2.3Z")
        line("M5.6 9.9V10.65A6.4 6.4 0 0 0 18.4 10.65V9.9M12 17.05V20.45M8.1 20.45H15.9", 2.3f)
        line("M4 3.8L20.2 20.2", 2.25f)
    }
    val Speaker = icon("speaker") { solid("M4.4 9.2h3.2l4.3 -3.7a0.9 0.9 0 0 1 1.5 0.7v11.6a0.9 0.9 0 0 1 -1.5 0.7l-4.3 -3.7H4.4a1.2 1.2 0 0 1 -1.2 -1.2v-3.2a1.2 1.2 0 0 1 1.2 -1.2z"); line("M16.4 9a4.4 4.4 0 0 1 0 6M18.9 6.4a8 8 0 0 1 0 11.2", 2f) }
    val Bluetooth = icon("bluetooth") { line("M6.8 7.6L17 16.4L12 20.8V3.2L17 7.6L6.8 16.4", 2.1f) }
    val Headset = icon("headset") {
        line("M4.6 15.5V12a7.4 7.4 0 0 1 14.8 0v3.5", 2.2f)
        solid("M4 13.4h2.6a1.4 1.4 0 0 1 1.4 1.4v4a1.4 1.4 0 0 1 -1.4 1.4H5.4A1.9 1.9 0 0 1 3.5 18.3v-4.4zM17.4 13.4H20l0.5 0.5v4.4a1.9 1.9 0 0 1 -1.9 1.9h-1.2a1.4 1.4 0 0 1 -1.4 -1.4v-4a1.4 1.4 0 0 1 1.4 -1.4z")
    }
    val Video = icon("video") { solid("M4.8 6.4h8.4a2.4 2.4 0 0 1 2.4 2.4v6.4a2.4 2.4 0 0 1 -2.4 2.4H4.8a2.4 2.4 0 0 1 -2.4 -2.4V8.8a2.4 2.4 0 0 1 2.4 -2.4zM17.2 10.4l3.2 -2.3a0.8 0.8 0 0 1 1.3 0.7v6.4a0.8 0.8 0 0 1 -1.3 0.7l-3.2 -2.3z") }
    val VideoOff = icon("video off") { solid("M4.8 6.4h8.4a2.4 2.4 0 0 1 2.4 2.4v6.4a2.4 2.4 0 0 1 -2.4 2.4H4.8a2.4 2.4 0 0 1 -2.4 -2.4V8.8a2.4 2.4 0 0 1 2.4 -2.4zM17.2 10.4l3.2 -2.3a0.8 0.8 0 0 1 1.3 0.7v6.4a0.8 0.8 0 0 1 -1.3 0.7l-3.2 -2.3z"); line("M4 3.6L20.4 20.6", 2.2f) }
    val Flip = icon("flip") { line("M4.6 11a7.6 7.6 0 0 1 13.2 -4.2L20 9M20 4.4V9H15.4M19.4 13a7.6 7.6 0 0 1 -13.2 4.2L4 15M4 19.6V15H8.6", 2.1f) }
    val Call = icon("call") {
        solid("M7.3 3.6L9.7 7.9a1.6 1.6 0 0 1 -0.35 1.95L8 11a11.6 11.6 0 0 0 5 5l1.15 -1.35a1.6 1.6 0 0 1 1.95 -0.35l4.3 2.4a1.5 1.5 0 0 1 0.7 1.75A3.9 3.9 0 0 1 17.3 21.2C9.6 20.9 3.1 14.4 2.8 6.7A3.9 3.9 0 0 1 5.55 2.9a1.5 1.5 0 0 1 1.75 0.7z")
    }
    val Play = icon("play") { solid("M7.9 5.4a1.4 1.4 0 0 1 2.15 -1.18l9.8 6.6a1.42 1.42 0 0 1 0 2.36l-9.8 6.6a1.4 1.4 0 0 1 -2.15 -1.18z") }
    val Replay = icon("replay") { line("M4.5 9.5A8 8 0 1 1 4.6 15M4.5 4.5V9.5H9.5", 2.2f) }
    val Pause = icon("pause") { solid("M7.4 4.4h1.8a1.4 1.4 0 0 1 1.4 1.4v12.4a1.4 1.4 0 0 1 -1.4 1.4h-1.8a1.4 1.4 0 0 1 -1.4 -1.4v-12.4a1.4 1.4 0 0 1 1.4 -1.4zM14.8 4.4h1.8a1.4 1.4 0 0 1 1.4 1.4v12.4a1.4 1.4 0 0 1 -1.4 1.4h-1.8a1.4 1.4 0 0 1 -1.4 -1.4v-12.4a1.4 1.4 0 0 1 1.4 -1.4z") }
    val File = icon("file") { line("M13.6 3.6H7.6A2 2 0 0 0 5.6 5.6V18.4a2 2 0 0 0 2 2H16.4a2 2 0 0 0 2 -2V8.4zM13.4 3.8V8.6H18.2", 2f) }
    val Clip = icon("clip") { line("M19.6 11.4L12.2 18.8a4.6 4.6 0 0 1 -6.5 -6.5L13.3 4.7a3.1 3.1 0 0 1 4.4 4.4L10.2 16.6a1.55 1.55 0 0 1 -2.2 -2.2L14.7 7.7", 2f) }
    val Save = icon("save") { line("M12 4V14.6M7.2 10.2L12 15L16.8 10.2M4.8 19.4H19.2", 2.2f) }
    val Silent = icon("silent") { solid("M4.4 9.2h3.2l4.3 -3.7a0.9 0.9 0 0 1 1.5 0.7v11.6a0.9 0.9 0 0 1 -1.5 0.7l-4.3 -3.7H4.4a1.2 1.2 0 0 1 -1.2 -1.2v-3.2a1.2 1.2 0 0 1 1.2 -1.2z"); line("M16.6 9.6L21 14.4M21 9.6L16.6 14.4", 2f) }
    val Reply = icon("reply") { line("M9 7L4 12L9 17M4.5 12H14.5a5.5 5.5 0 0 1 5.5 5.5V19", 2.2f) }
    val Copy = icon("copy") { line("M9 9H18.5A1.5 1.5 0 0 1 20 10.5V18.5A1.5 1.5 0 0 1 18.5 20H10.5A1.5 1.5 0 0 1 9 18.5V9zM5.5 15H5A1.5 1.5 0 0 1 3.5 13.5V5.5A1.5 1.5 0 0 1 5 4H13A1.5 1.5 0 0 1 14.5 5.5V6", 2f) }
    val Share = icon("forward") { line("M15 7L20 12L15 17M19.5 12H9.5a5.5 5.5 0 0 0 -5.5 5.5V19", 2.2f) }
    val Unsend = icon("unsend") { line("M4 12a8 8 0 1 0 2.3 -5.6L4 8.7M4 4.5V8.8H8.3", 2.1f) }
    val Trash = icon("delete") { line("M4.5 7H19.5M9.5 4.2H14.5M7 7L7.8 19a1.6 1.6 0 0 0 1.6 1.5H14.6a1.6 1.6 0 0 0 1.6 -1.5L17 7M10.2 10.8V16.5M13.8 10.8V16.5", 2f) }
    val Camera = icon("camera") {
        evenOdd(
            "M5.5 6.75H6.65C7.35 6.75 7.95 6.4 8.32 5.8L8.9 4.9C9.3 4.25 10.0 3.85 10.78 3.85H13.22" +
                "C14.0 3.85 14.7 4.25 15.1 4.9L15.68 5.8C16.05 6.4 16.65 6.75 17.35 6.75H18.5" +
                "A3.35 3.35 0 0 1 21.85 10.1V16.65A3.35 3.35 0 0 1 18.5 20.0H5.5" +
                "A3.35 3.35 0 0 1 2.15 16.65V10.1A3.35 3.35 0 0 1 5.5 6.75Z " +
                circle(12f, 13.15f, 4.5f) + " " +
                circle(12f, 13.15f, 2.75f),
        )
    }
    val Flash = icon("flash") { solid("M13.2 2.4L4.8 13.4h6.1l-1 8.2 9.3 -11.4h-6.2z") }
    val FlashOff = icon("flash off") {
        line("M13.2 2.4L9.2 7.6M16.2 11.4L19.2 10.2h-6.2l0.2 -7.8M4.8 13.4h6.1l-1 8.2 4.2 -5.2", 2f)
        line("M4 4L20 20", 2.2f)
    }
    val MarkUnread = icon("unread") {
        line("M4 7.5A2.5 2.5 0 0 1 6.5 5h11A2.5 2.5 0 0 1 20 7.5v9A2.5 2.5 0 0 1 17.5 19h-11A2.5 2.5 0 0 1 4 16.5z", 2f)
        line("M4.6 7l7.4 5.2L19.4 7", 2f)
    }
    val Archive = icon("archive") {
        line("M3.5 5.5h17v3.2h-17zM5 8.7v9.3a1.6 1.6 0 0 0 1.6 1.6h10.8a1.6 1.6 0 0 0 1.6 -1.6V8.7", 2f)
        line("M10 12.6h4", 2.2f)
    }
    val Block = icon("block") {
        line(circle(12f, 12f, 8.6f), 2.1f)
        line("M6 6L18 18", 2.1f)
    }
    val Leave = icon("leave") {
        line("M14 5H7.2A2.2 2.2 0 0 0 5 7.2v9.6A2.2 2.2 0 0 0 7.2 19H14M10 12h10M16.5 8.5L20 12l-3.5 3.5", 2.1f)
    }
    val Write = icon("write") {
        line("M12.4 5H7.4A3 3 0 0 0 4.4 8V16.6a3 3 0 0 0 3 3H16a3 3 0 0 0 3 -3V11.6", 2.1f)
        line("M10.2 13.9L10.8 11.3L18.6 3.5a1.42 1.42 0 0 1 2 2L12.8 13.3z", 1.9f)
    }
    val Bubble = icon("bubble") {
        solid("M12 3.6c5.2 0 9.2 3.5 9.2 8s-4 8 -9.2 8a11 11 0 0 1 -2.9 -0.38l-3.5 1.6a0.8 0.8 0 0 1 -1.13 -0.8l0.2 -2.86A7.5 7.5 0 0 1 2.8 11.6c0 -4.5 4 -8 9.2 -8z")
    }
    val People = icon("people") {
        solid(circle(9f, 8.2f, 3.7f) + "M2.2 18.6a6.8 5.6 0 0 1 13.6 0a1.2 1.2 0 0 1 -1.2 1.2H3.4a1.2 1.2 0 0 1 -1.2 -1.2z")
        solid("M14.9 11.5a3.35 3.35 0 1 0 -0.3 -6.35a5.4 5.4 0 0 1 0.3 6.35zM17.4 19.8h3.2a1.2 1.2 0 0 0 1.2 -1.2a5.7 5.2 0 0 0 -6.9 -5.1a7 7 0 0 1 2.5 5.1a2.6 2.6 0 0 1 0 1.2z")
    }
    private const val ONE = "M2 19.2a7.4 6.1 0 0 1 14.8 0a1.3 1.3 0 0 1 -1.3 1.3H3.3A1.3 1.3 0 0 1 2 19.2z"
    val AddPerson = icon("add somebody") { solid(circle(9.4f, 7.8f, 4f) + ONE); line("M19 7.4V13.4M16 10.4H22") }
    val RemovePerson = icon("remove somebody") { solid(circle(9.4f, 7.8f, 4f) + ONE); line("M16 10.4H22") }
    val Shield = icon("shield") {
        solid("M12 2.7a1.6 1.6 0 0 1 0.62 0.13l6.1 2.5a1.6 1.6 0 0 1 1 1.48v4.3c0 4.9 -3 8.2 -7.1 10.05a1.5 1.5 0 0 1 -1.24 0C7.3 19.3 4.28 16 4.28 11.1v-4.3a1.6 1.6 0 0 1 1 -1.48l6.1 -2.5A1.6 1.6 0 0 1 12 2.7z")
    }

    // The groups of the emoji.
    val Recent = icon("recent") { line(circle(12f, 12f, 8.6f) + "M12 7.3V12L15.2 14", 2f) }
    val Face = icon("face") {
        line(circle(12f, 12f, 8.6f) + "M8.3 14.3C9.2 15.6 10.5 16.3 12 16.3S14.8 15.6 15.7 14.3", 2f)
        solid(circle(9.1f, 9.9f, 1.3f) + circle(14.9f, 9.9f, 1.3f))
    }
    val Leaf = icon("leaf") { line("M5.4 18.6C3.6 10.4 9.6 4.4 19.6 4.4C19.6 14.4 13.6 20.4 5.4 18.6ZM4 20L12.6 11.4", 2f) }
    val Cup = icon("cup") { line("M4.6 9.4H16V14.4a4.8 4.8 0 0 1 -4.8 4.8H9.4a4.8 4.8 0 0 1 -4.8 -4.8zM16.2 10.6h0.9a2.6 2.6 0 0 1 0 5.2h-1.4M8.2 3.8V5.9M12.4 3.8V5.9", 2f) }
    val Car = icon("car") {
        line("M4.2 17V12.6L6.2 7.4a1.8 1.8 0 0 1 1.7 -1.2h8.2a1.8 1.8 0 0 1 1.7 1.2l2 5.2V17zM4.4 12.5H19.6M6.6 17.4V19.2M17.4 17.4V19.2", 2f)
        solid(circle(7.6f, 14.8f, 1.1f) + circle(16.4f, 14.8f, 1.1f))
    }
    val Ball = icon("ball") { line(circle(12f, 12f, 8.6f) + "M12 3.4V20.6M3.4 12H20.6M5.9 6c3.4 3.2 3.4 8.8 0 12M18.1 6c-3.4 3.2 -3.4 8.8 0 12", 1.8f) }
    val Bulb = icon("bulb") { line("M9.4 17.2c0 -1.1 -0.4 -1.8 -1.2 -2.6a6 6 0 1 1 7.6 0c-0.8 0.8 -1.2 1.5 -1.2 2.6zM10.2 20.6H13.8", 2f) }
    val Hash = icon("symbols") { line("M10 4.2L7.6 19.8M16.6 4.2L14.2 19.8M5.2 8.9H20M4 15.1H18.8", 2f) }
    val Poll = icon("poll") { line("M5.4 13.4V19.4M12 5V19.4M18.6 9.6V19.4", 3f) }
    val Place = icon("place") { line("M12 21C7.4 16.2 5.2 13 5.2 10a6.8 6.8 0 0 1 13.6 0C18.8 13 16.6 16.2 12 21Z" + circle(12f, 10f, 2.3f), 2f) }
    val Timer = icon("timer") { line(circle(12f, 13.4f, 7.4f) + "M12 9.4V13.4L14.6 15M9.6 3.2H14.4", 2f) }
    val Shelf = icon("stickers") { line("M19.8 12.6A7.9 7.9 0 1 1 11.4 4.2C11.4 9.4 14.4 12.6 19.8 12.6ZM11.4 4.2L19.8 12.6", 2f) }
    val ShareOut = icon("share") { line("M12 14.6V3.8M8 7.6L12 3.6L16 7.6M6.4 11.4V18a2 2 0 0 0 2 2H15.6a2 2 0 0 0 2 -2V11.4", 2.1f) }
    val Files = icon("folder") { line("M3.8 7.4a2 2 0 0 1 2 -2H9.6L11.8 7.8H18.2a2 2 0 0 1 2 2V16.8a2 2 0 0 1 -2 2H5.8a2 2 0 0 1 -2 -2Z", 2.1f) }
    val LinkSign = icon("link") { line("M10 14a4 4 0 0 0 5.9 0.3l3 -3a4 4 0 0 0 -5.7 -5.7L12 6.8M14 10a4 4 0 0 0 -5.9 -0.3l-3 3a4 4 0 0 0 5.7 5.7L12 17.2", 2.1f) }
    val Banner = icon("flags") { line("M5.6 21V4.4M5.6 5c4.2 -2.6 7.4 2.4 13.2 0v9c-5.8 2.4 -9 -2.6 -13.2 0", 2f) }

    // The photo editor.
    val Undo = icon("undo") { line("M9 4.8L4.4 9.4L9 14M4.8 9.4H14.6a5 5 0 0 1 0 10H10.5", 2.3f) }
    val Crop = icon("crop") { line("M6.8 2.8V15.2a2 2 0 0 0 2 2H21.2M2.8 6.8H15.2a2 2 0 0 1 2 2V21.2", 2.1f) }
    val Turn = icon("turn") {
        line("M5.2 11.6h9.2a1.7 1.7 0 0 1 1.7 1.7v5.4a1.7 1.7 0 0 1 -1.7 1.7H5.2a1.7 1.7 0 0 1 -1.7 -1.7v-5.4a1.7 1.7 0 0 1 1.7 -1.7z", 2f)
        line("M20 12.4V10.6A5 5 0 0 0 15 5.6H10M12.6 2.8L9.8 5.6L12.6 8.4", 2f)
    }
    val Mirror = icon("mirror") {
        line("M12 3V5M12 8.4V10.4M12 13.6V15.6M12 19V21", 2f)
        solid("M8.6 6.6V17.4H3.4a0.7 0.7 0 0 1 -0.65 -1z")
        line("M15.6 7.4V16.6H19.9z", 1.7f)
    }
    val Marker = icon("marker") { line("M8.6 13.4L15.4 3.9a1.6 1.6 0 0 1 2.3 -0.3l2 1.5a1.6 1.6 0 0 1 0.3 2.2L13.2 17zM8.6 13.4L7.2 17l2.2 1.7L13.2 17M4 21.2H12", 2f) }
    val Star = icon("star") { solid("M12 3.2L14.7 8.9L20.9 9.7L16.4 14L17.5 20.2L12 17.2L6.5 20.2L7.6 14L3.1 9.7L9.3 8.9z") }
    val Mosaic = icon("mosaic") { solid("M4 4h5.3v5.3H4zM14.7 4H20v5.3h-5.3zM9.3 9.3h5.4v5.4H9.3zM4 14.7h5.3V20H4zM14.7 14.7H20V20h-5.3z") }
    val Letters = icon("letters") {
        line("M2.8 18.5L8 5.5L13.2 18.5M4.7 14.2H11.3", 2.2f)
        line(circle(17.6f, 15.2f, 3.1f) + "M20.9 11.8V18.5", 2f)
    }
    val Smile = icon("smile") {
        line(circle(12f, 12f, 8.8f) + "M8 14.2a4.8 4.8 0 0 0 8 0", 2.1f)
        solid(circle(9f, 9.6f, 1.35f) + circle(15f, 9.6f, 1.35f))
    }
}

/** [label] is what a screen reader says; null when the words beside the icon say it already. */
@Composable
fun Icon(icon: ImageVector, label: String?, modifier: Modifier = Modifier, size: Dp = 22.dp, color: Color = LocalPalette.current.ink) =
    Image(icon, label, modifier.size(size), colorFilter = ColorFilter.tint(color))
