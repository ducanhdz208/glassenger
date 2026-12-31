package io.github.ducanhdz208.glassenger.core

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

    private val gridBase = listOf(
        "👍", "❤️", "😂", "😮", "😢", "😡",
        "🙏", "👏", "🫶", "👌", "✌️", "💪",
        "🔥", "🎉", "💯", "✨", "😍", "🥰",
        "😘", "😎", "🤔", "😴", "💀", "🌸",
    )

    fun stripTone(emoji: String): String = EmojiBook.stripTone(emoji)

    fun withTone(emoji: String, tone: SkinTone): String = EmojiBook.withTone(emoji, tone)

    fun quickReactions(tone: SkinTone = SkinTone.LIGHT): List<String> =
        listOf("❤️", "😆", "😮", "😢", "😠", withTone("👍", tone))

    /** The six that are offered first: one's [own] where all six were chosen, or the usual ones. */
    fun reactions(own: List<String>, tone: SkinTone): List<String> = if (own.size == 6) own else quickReactions(tone)

    fun gridChoices(tone: SkinTone = SkinTone.LIGHT): List<String> =
        gridBase.map { withTone(it, tone) }
}
