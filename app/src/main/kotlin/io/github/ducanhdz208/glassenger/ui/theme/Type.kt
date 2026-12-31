package io.github.ducanhdz208.glassenger.ui.theme

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.ducanhdz208.glassenger.R

/** Inter as one variable font: res/font/inter.ttf, from rsms.me/inter (SIL Open Font License). */
@OptIn(ExperimentalTextApi::class)
private fun inter(vararg weights: Int, opticalSize: Float) = FontFamily(
    weights.map { weight ->
        Font(
            R.font.inter, FontWeight(weight),
            variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.Setting("opsz", opticalSize)),
        )
    },
)

private val TextFace = inter(400, 500, 600, 700, opticalSize = 14f)
private val DisplayFace = inter(500, 600, 700, opticalSize = 32f)

private fun text(size: Int, leading: Int, weight: Int = 400, tracking: Double = -0.011) =
    TextStyle(fontFamily = TextFace, fontSize = size.sp, lineHeight = leading.sp, fontWeight = FontWeight(weight), letterSpacing = tracking.em)

private fun display(size: Int, leading: Int, weight: Int = 700) =
    TextStyle(fontFamily = DisplayFace, fontSize = size.sp, lineHeight = leading.sp, fontWeight = FontWeight(weight), letterSpacing = (-0.02).em)

/** Sizes and leading follow Apple's text styles. All of them grow with the phone's font size. */
object Type {
    val largeTitle = display(34, 41)
    val title = display(28, 34)
    val title2 = display(22, 28)
    val title3 = display(20, 25, 600)
    val headline = text(17, 22, 600)
    val body = text(17, 22)
    val message = text(16, 21) // what is said in a chat, and what is being written there
    val chatTitle = text(16, 21, 400)
    val chatTitleUnread = text(16, 21, 600)
    val chatLine = text(14, 19, 400, tracking = -0.006)
    val chatLineUnread = text(14, 19, 600, tracking = -0.006)
    val subhead = text(15, 20)
    val subheadStrong = text(15, 20, 600)
    val footnote = text(13, 18, tracking = -0.004)
    val footnoteStrong = text(13, 18, 600, tracking = -0.004)
    val caption = text(12, 16, tracking = 0.0)
    val captionStrong = text(12, 16, 600, tracking = 0.0)
    val note = text(11, 13, tracking = 0.0).copy(fontSize = 10.5.sp) // above somebody's head, where as much as possible has to fit
    val tab = text(11, 13, 600, tracking = 0.0)
    val timer = display(64, 70, 600).copy(fontFeatureSettings = "tnum")
}
