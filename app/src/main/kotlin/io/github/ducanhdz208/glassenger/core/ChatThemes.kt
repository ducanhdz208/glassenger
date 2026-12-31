package io.github.ducanhdz208.glassenger.core

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** How a theme of Messenger looks by day or by night, see themes.go. Colors are ARGB, and 0 where Messenger leaves them to the app. */
@Immutable
@Serializable
data class ThemeSide(
    /** One's own bubbles, from the top of the screen to its bottom. */
    val own: List<Long> = emptyList(),
    val ownWords: Long = 0,
    val theirs: List<Long> = emptyList(),
    val theirWords: Long = 0,
    val ground: List<Long> = emptyList(),
    /** The address of what lies behind the messages. It expires, so a chat takes the file from [Themes.themePicture]. */
    val picture: String = "",
    /** The header, and the field where one writes. */
    val bar: Long = 0,
    val field: Long = 0,
    val accent: Long = 0,
    val pill: Long = 0,
)

/** A theme that the people of a chat choose for everybody in it. */
@Immutable
@Serializable
data class MessengerTheme(
    val id: String,
    val name: String = "",
    /** The blue that every chat begins with. */
    val usual: Boolean = false,
    /** Can be chosen in Messenger now. Chats may still wear others. */
    val offered: Boolean = false,
    val light: ThemeSide = ThemeSide(),
    val dark: ThemeSide? = null,
) {
    fun side(night: Boolean): ThemeSide = if (night) dark ?: light else light

    /** Whether there is a picture behind the messages. Messenger sets the others apart, as colors and gradients. */
    val pictured: Boolean get() = light.picture.isNotEmpty() || dark?.picture?.isNotEmpty() == true

    companion object {
        const val USUAL = "196241301102133" // as in themes.go
    }
}

/** The themes of Messenger, and which chat wears which. */
interface Themes {
    /** By their numbers, in the order in which Messenger offers them. */
    val themes: StateFlow<Map<String, MessengerTheme>>

    /** Brings [themes] up to date for somebody who is about to choose. Null when it went well, otherwise what to tell the person. */
    suspend fun lookForThemes(): String?

    /** A chat was opened: finds out what it wears and how that looks, if that is not known yet. */
    suspend fun lookAtTheme(chat: String)

    /** The file with what lies behind the messages, or null if it can't be had now. */
    suspend fun themePicture(theme: String, night: Boolean): String?

    /** Everybody in the chat sees it, in Messenger as well. It is shown at once and taken back if that fails. Null when it went well. */
    suspend fun setTheme(chat: String, theme: String): String?
}
