package io.github.ducanhdz208.glassenger.ui.theme

import androidx.compose.ui.graphics.Color

enum class Look { MONO, DUSK, SEA, AURORA, EMBER, HONEY, BLOSSOM, IRIS }

fun paletteOf(look: Look, dark: Boolean): Palette = when (look) {
    Look.MONO -> if (dark) MonoDark else MonoLight
    Look.DUSK -> if (dark) DuskDark else DuskLight
    Look.SEA -> if (dark) SeaDark else SeaLight
    Look.AURORA -> if (dark) AuroraDark else AuroraLight
    Look.EMBER -> if (dark) EmberDark else EmberLight
    Look.HONEY -> if (dark) HoneyDark else HoneyLight
    Look.BLOSSOM -> if (dark) BlossomDark else BlossomLight
    Look.IRIS -> if (dark) IrisDark else IrisLight
}

private val MonoLight = Palette(
    dark = false,
    ground = Color(0xFFF2F2F7),
    card = Color(0xFFFFFFFF),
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
    glow = emptyList(),
)

private val MonoDark = Palette(
    dark = true,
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
    glow = emptyList(),
)

private val DuskLight = Palette(
    dark = false,
    ground = Color(0xFFF9F4FB),
    card = Color(0xC7FFFFFF),
    ink = Color(0xFF140A1A),
    secondary = Color(0xFF62566C),
    faint = Color(0xFFC9BDD2),
    rule = Color(0x1F1A0026),
    fill = Color(0x147A4B96),
    pressed = Color(0xFFECE0F1),
    track = Color(0xFFE7DBED),
    accent = listOf(Color(0xFF7C3AED), Color(0xFFC0268F), Color(0xFFE11D48)),
    onAccent = Color(0xFFFFFFFF),
    control = Color(0xFFCB2A86),
    mark = listOf(Color(0xFF7C3AED), Color(0xFFD9268A), Color(0xFFE11D48)),
    danger = Color(0xFFC20013),
    glass = Color(0x8CFDF8FF),
    glow = listOf(Color(0x47A855F7), Color(0x40FF4D8D), Color(0x33FF7A59)),
)

private val DuskDark = Palette(
    dark = true,
    ground = Color(0xFF0A0612),
    card = Color(0xC71E1628),
    ink = Color(0xFFFFFFFF),
    secondary = Color(0xFFB3A8C2),
    faint = Color(0xFF6A5E7C),
    rule = Color(0x2BFFFFFF),
    fill = Color(0x3D9C84BC),
    pressed = Color(0xFF3B2E4C),
    track = Color(0xFF372B45),
    accent = listOf(Color(0xFF7C3AED), Color(0xFFC0268F), Color(0xFFE11D48)),
    onAccent = Color(0xFFFFFFFF),
    control = Color(0xFFE8408F),
    mark = listOf(Color(0xFFA855F7), Color(0xFFF0479A), Color(0xFFFF5468)),
    danger = Color(0xFFFF7A72),
    glass = Color(0x8C1A1222),
    glow = listOf(Color(0x807C3AED), Color(0x61E11D6A), Color(0x47FF4D4D)),
)

private val SeaLight = Palette(
    dark = false,
    ground = Color(0xFFF1F6FB),
    card = Color(0xC7FFFFFF),
    ink = Color(0xFF06111C),
    secondary = Color(0xFF50606F),
    faint = Color(0xFFB9C6D3),
    rule = Color(0x1F001526),
    fill = Color(0x144B7096),
    pressed = Color(0xFFDFE9F2),
    track = Color(0xFFD9E4EE),
    accent = listOf(Color(0xFF38BDF8), Color(0xFF22D3EE)),
    onAccent = Color(0xFF03202C),
    control = Color(0xFF0284C7),
    mark = listOf(Color(0xFF2563EB), Color(0xFF0891B2)),
    danger = Color(0xFFC20013),
    glass = Color(0x8CF8FCFF),
    glow = listOf(Color(0x3D3B82F6), Color(0x4222D3EE), Color(0x2E818CF8)),
)

private val SeaDark = Palette(
    dark = true,
    ground = Color(0xFF040A14),
    card = Color(0xC7111C2B),
    ink = Color(0xFFFFFFFF),
    secondary = Color(0xFFA0AFC1),
    faint = Color(0xFF56667B),
    rule = Color(0x2BFFFFFF),
    fill = Color(0x3D7896BC),
    pressed = Color(0xFF26374D),
    track = Color(0xFF233246),
    accent = listOf(Color(0xFF38BDF8), Color(0xFF22D3EE)),
    onAccent = Color(0xFF03202C),
    control = Color(0xFF38BDF8),
    mark = listOf(Color(0xFF4C8DF8), Color(0xFF22D3EE)),
    danger = Color(0xFFFF7A72),
    glass = Color(0x8C0F1824),
    glow = listOf(Color(0x732563EB), Color(0x4D06B6D4), Color(0x404F46E5)),
)

private val AuroraLight = Palette(
    dark = false,
    ground = Color(0xFFF0F8F5),
    card = Color(0xC7FFFFFF),
    ink = Color(0xFF04140F),
    secondary = Color(0xFF4C6059),
    faint = Color(0xFFB6CAC2),
    rule = Color(0x1F00261A),
    fill = Color(0x144B967A),
    pressed = Color(0xFFDDECE6),
    track = Color(0xFFD7E7E0),
    accent = listOf(Color(0xFF34D399), Color(0xFF2DD4BF), Color(0xFF5CC8F5)),
    onAccent = Color(0xFF03241B),
    control = Color(0xFF059669),
    mark = listOf(Color(0xFF059669), Color(0xFF0891B2)),
    danger = Color(0xFFC20013),
    glass = Color(0x8CF8FFFC),
    glow = listOf(Color(0x4734D399), Color(0x38A78BFA), Color(0x3367E8F9)),
)

private val AuroraDark = Palette(
    dark = true,
    ground = Color(0xFF040F0C),
    card = Color(0xC710211C),
    ink = Color(0xFFFFFFFF),
    secondary = Color(0xFFACC1BA),
    faint = Color(0xFF557068),
    rule = Color(0x2BFFFFFF),
    fill = Color(0x3D78BCA4),
    pressed = Color(0xFF223F36),
    track = Color(0xFF203831),
    accent = listOf(Color(0xFF34D399), Color(0xFF2DD4BF), Color(0xFF5CC8F5)),
    onAccent = Color(0xFF03241B),
    control = Color(0xFF34D399),
    mark = listOf(Color(0xFF34D399), Color(0xFF38C6E8)),
    danger = Color(0xFFFF7A72),
    glass = Color(0x8C0E1C18),
    glow = listOf(Color(0x6610B981), Color(0x596D5BF0), Color(0x3322D3EE)),
)

/** Only the accent of a look is seen, so the later ones bring nothing else of their own: see [plainPalette]. */
private fun tinged(dark: Boolean, accent: List<Color>, onAccent: Color, control: Color, mark: List<Color>): Palette {
    val base = if (dark) MonoDark else MonoLight
    return Palette(
        dark, ground = base.ground, card = base.card, ink = base.ink, secondary = base.secondary, faint = base.faint, rule = base.rule, fill = base.fill, pressed = base.pressed, track = base.track,
        accent = accent, onAccent = onAccent, control = control, mark = mark, danger = base.danger, glass = base.glass, glow = emptyList(),
    )
}

private val EmberAccent = listOf(Color(0xFFB91C1C), Color(0xFFCB3A0C), Color(0xFFB45309))
private val EmberLight = tinged(false, EmberAccent, Color(0xFFFFFFFF), Color(0xFFC2410C), listOf(Color(0xFFDC2626), Color(0xFFF97316)))
private val EmberDark = tinged(true, EmberAccent, Color(0xFFFFFFFF), Color(0xFFFF7A3D), listOf(Color(0xFFFF5A4F), Color(0xFFFFA24A)))

private val HoneyAccent = listOf(Color(0xFFFFD54A), Color(0xFFFFB627), Color(0xFFFFA047))
private val HoneyLight = tinged(false, HoneyAccent, Color(0xFF2B1A00), Color(0xFF9A5800), listOf(Color(0xFFD98A00), Color(0xFFF2B705)))
private val HoneyDark = tinged(true, HoneyAccent, Color(0xFF2B1A00), Color(0xFFFFC23D), listOf(Color(0xFFFFB020), Color(0xFFFFDD66)))

private val BlossomAccent = listOf(Color(0xFFFFA6C9), Color(0xFFFF9EB5), Color(0xFFFFB3A7))
private val BlossomLight = tinged(false, BlossomAccent, Color(0xFF3A0A1E), Color(0xFFC92A62), listOf(Color(0xFFE64980), Color(0xFFFF8FA3)))
private val BlossomDark = tinged(true, BlossomAccent, Color(0xFF3A0A1E), Color(0xFFFF8FB8), listOf(Color(0xFFFF7EB0), Color(0xFFFFB3A7)))

private val IrisAccent = listOf(Color(0xFF4338CA), Color(0xFF5B45E0), Color(0xFF7C3AED))
private val IrisLight = tinged(false, IrisAccent, Color(0xFFFFFFFF), Color(0xFF5546D6), listOf(Color(0xFF4F46E5), Color(0xFF8B5CF6)))
private val IrisDark = tinged(true, IrisAccent, Color(0xFFFFFFFF), Color(0xFF9D92FF), listOf(Color(0xFF7C74FF), Color(0xFFB79CFF)))
