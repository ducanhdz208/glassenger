package io.github.ducanhdz208.glassenger.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

enum class Look {
    DEFAULT, MONO, DUSK, SEA, AURORA, EMBER, BLOSSOM, IRIS;

    /** What a chat wears that has no colour of its own. */
    val shade: Shade by lazy {
        when (this) {
            DEFAULT -> Tint.BLUE
            MONO -> Tint.GRAPHITE
            else -> plainPalette(this, false).let { Mixed.of(it.accent, it.onAccent, pale = plainPalette(this, true).control, deep = it.control) }
        }
    }
}

/** The colours of the app in a look. Default and Mono have a plain ground, the others one with a breath of their colour. */
fun plainPalette(look: Look, dark: Boolean): Palette = when (look) {
    Look.DEFAULT -> tinged(look, dark, null, Tint.BLUE.all, Color.White, Color(0xFF0066E0), Color(0xFF4DA3FF), listOf(Color(0xFF0066E0), Color(0xFF3D9BFF)))
    Look.MONO -> if (dark) MonoDark else MonoLight
    Look.DUSK -> tinged(
        look, dark, Color(0xFF9333EA), listOf(Color(0xFF7C3AED), Color(0xFFC0268F), Color(0xFFE11D48)), Color.White,
        Color(0xFFCB2A86), Color(0xFFFF6FAE), if (dark) listOf(Color(0xFFA855F7), Color(0xFFF0479A), Color(0xFFFF5468)) else listOf(Color(0xFF7C3AED), Color(0xFFD9268A), Color(0xFFE11D48)),
    )
    Look.SEA -> tinged(
        look, dark, Color(0xFF06A6C8), listOf(Color(0xFF38BDF8), Color(0xFF22D3EE)), Color(0xFF03202C),
        Color(0xFF0284C7), Color(0xFF38BDF8), if (dark) listOf(Color(0xFF4C8DF8), Color(0xFF22D3EE)) else listOf(Color(0xFF2563EB), Color(0xFF0891B2)),
    )
    Look.AURORA -> tinged(
        look, dark, Color(0xFF10B981), listOf(Color(0xFF34D399), Color(0xFF2DD4BF), Color(0xFF5CC8F5)), Color(0xFF03241B),
        Color(0xFF059669), Color(0xFF34D399), if (dark) listOf(Color(0xFF34D399), Color(0xFF38C6E8)) else listOf(Color(0xFF059669), Color(0xFF0891B2)),
    )
    Look.EMBER -> tinged(
        look, dark, Color(0xFFEA580C), listOf(Color(0xFFB91C1C), Color(0xFFCB3A0C), Color(0xFFB45309)), Color.White,
        Color(0xFFC2410C), Color(0xFFFF7A3D), if (dark) listOf(Color(0xFFFF5A4F), Color(0xFFFFA24A)) else listOf(Color(0xFFDC2626), Color(0xFFF97316)),
    )
    Look.BLOSSOM -> tinged(
        look, dark, Color(0xFFE848A8), listOf(Color(0xFFFFA6C9), Color(0xFFFF9EB5), Color(0xFFFFB3A7)), Color(0xFF3A0A1E),
        Color(0xFFC92A62), Color(0xFFFF8FB8), if (dark) listOf(Color(0xFFFF7EB0), Color(0xFFFFB3A7)) else listOf(Color(0xFFE64980), Color(0xFFFF8FA3)),
    )
    Look.IRIS -> tinged(
        look, dark, Color(0xFF4F46E5), listOf(Color(0xFF4338CA), Color(0xFF5B45E0), Color(0xFF7C3AED)), Color.White,
        Color(0xFF5546D6), Color(0xFF9D92FF), if (dark) listOf(Color(0xFF7C74FF), Color(0xFFB79CFF)) else listOf(Color(0xFF4F46E5), Color(0xFF8B5CF6)),
    )
}

private val MonoLight = Palette(
    dark = false,
    look = Look.MONO,
    ground = Color.White,
    card = Color(0xFFF2F2F7),
    ink = Color(0xFF0B0B0C),
    secondary = Color(0xFF66666B),
    faint = Color(0xFFC4C4C7),
    rule = Color(0x1F000000),
    fill = Color(0x14787880),
    pressed = Color(0xFFE5E5EA),
    track = Color(0xFFE1E1E6),
    accent = listOf(Color(0xFF18181B)),
    onAccent = Color(0xFFFFFFFF),
    control = Color(0xFF0066E0), // the only colour: it marks what can be tapped, is on, or is new
    mark = listOf(Color(0xFF0066E0)),
    danger = Color(0xFFD70015),
    glass = Color(0x8CFAFAFA),
)

private val MonoDark = Palette(
    dark = true,
    look = Look.MONO,
    ground = Color(0xFF000000),
    card = Color(0xFF1C1C1E),
    ink = Color(0xFFFFFFFF),
    secondary = Color(0xFF98989F),
    faint = Color(0xFF5A5A5F),
    rule = Color(0x2BFFFFFF),
    fill = Color(0x3D787880),
    pressed = Color(0xFF3A3A3C),
    track = Color(0xFF323235),
    accent = listOf(Color(0xFFF4F4F5)),
    onAccent = Color(0xFF0B0B0C),
    control = Color(0xFF4DA3FF),
    mark = listOf(Color(0xFF4DA3FF)),
    danger = Color(0xFFFF6961),
    glass = Color(0x8C1A1A1C),
)

/** Mono with an accent, and with some of [hue] in every surface. Words give way until they can be read on all of them. */
private fun tinged(look: Look, dark: Boolean, hue: Color?, accent: List<Color>, onAccent: Color, byDay: Color, byNight: Color, mark: List<Color>): Palette {
    val base = if (dark) MonoDark else MonoLight
    fun Color.with(share: Float) = if (hue == null) this else lerp(this, hue.copy(alpha = alpha), share)
    val card = base.card.with(0.12f)
    val bubble = base.bubble.with(if (dark) 0.08f else 0.05f) // no further than Mixed reckons with
    return Palette(
        dark, look, ground = base.ground.with(if (dark) 0.18f else 0.07f), card = card, ink = base.ink,
        secondary = towards(towards(base.secondary.with(0.14f), base.ink, bubble), base.ink, card), faint = base.faint.with(0.14f), rule = base.rule, fill = base.fill.with(0.5f),
        pressed = base.pressed.with(0.14f), track = base.track.with(0.14f),
        accent = accent, onAccent = onAccent, control = towards(if (dark) byNight else byDay, base.ink, card), mark = mark, danger = towards(base.danger, base.ink, card),
        glass = base.glass.with(0.07f), bubble = bubble,
    )
}
