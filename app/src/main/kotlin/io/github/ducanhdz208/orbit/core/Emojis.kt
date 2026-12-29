package io.github.ducanhdz208.orbit.core

import kotlinx.serialization.Serializable

/** Skin tone preference for hand and people emojis, defaulting to Light (🏻). */
@Serializable
enum class SkinTone(val modifier: String, val sample: String, val label: String) {
    LIGHT("\uD83C\uDFFB", "👍🏻", "Light"),
    MEDIUM_LIGHT("\uD83C\uDFFC", "👍🏼", "Medium-Light"),
    MEDIUM("\uD83C\uDFFD", "👍🏽", "Medium"),
    MEDIUM_DARK("\uD83C\uDFFE", "👍🏾", "Medium-Dark"),
    DARK("\uD83C\uDFFF", "👍🏿", "Dark"),
    DEFAULT("", "👍", "Classic"),
}

object Emojis {
    const val DEFAULT_LIKE = "👍🏻"

    private val toneable = setOf(
        "👍", "👎", "🙏", "👏", "🫶", "👌", "✌", "🤞", "🤟", "🤙",
        "👋", "🙌", "💪", "🫡", "🤦", "🤷", "🙋", "💁", "🤝", "🫶",
    )

    private val toneModifiers = Regex("[\uD83C][\uDFFB-\uDFFF]")

    private val gridBase = listOf(
        "👍", "❤️", "😂", "😮", "😢", "😡",
        "🙏", "👏", "🫶", "👌", "✌️", "💪",
        "🔥", "🎉", "💯", "✨", "😍", "🥰",
        "😘", "😎", "🤔", "😴", "💀", "🌸",
    )

    fun stripTone(emoji: String): String = toneModifiers.replace(emoji, "")

    fun withTone(emoji: String, tone: SkinTone): String {
        val bare = stripTone(emoji)
        val key = bare.replace("\uFE0F", "")
        if (key !in toneable) return emoji
        return if (tone.modifier.isEmpty()) bare else key + tone.modifier
    }

    fun quickReactions(tone: SkinTone = SkinTone.LIGHT): List<String> =
        listOf("❤️", "😆", "😮", "😢", "😠", withTone("👍", tone))

    fun gridChoices(tone: SkinTone = SkinTone.LIGHT): List<String> =
        gridBase.map { withTone(it, tone) }
}
