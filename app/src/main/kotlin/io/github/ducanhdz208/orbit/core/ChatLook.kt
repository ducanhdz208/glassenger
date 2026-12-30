package io.github.ducanhdz208.orbit.core

import androidx.compose.runtime.Immutable
import io.github.ducanhdz208.orbit.ui.theme.Tint
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What lies behind the messages. */
@Serializable
enum class Scene(val title: String) {
    @SerialName("PLAIN") THEME("Theme"), // what the chat has in Messenger. Up to 1.2.0 there was only a plain ground, stored under this name
    @SerialName("NONE") PLAIN("Plain"),
    GLOW("Glow"), DAWN("Dawn"), SEA("Sea"), PINE("Pine"), HEARTS("Hearts"), NIGHT("Night"), PHOTO("Photo"),
}

/** How somebody has set up one chat for themself, on this phone only. It counts more than the theme that the chat has in Messenger. */
@Immutable
@Serializable
data class ChatLook(
    val tint: Tint? = null, // null for the color of the theme
    val scene: Scene = Scene.THEME,
    val photo: String = "", // the file behind Scene.PHOTO
    val emoji: String = "", // empty for the one that is set in Messenger
) {
    /** Whether anything hides the theme of the chat. */
    val own: Boolean get() = tint != null || scene != Scene.THEME
}

@Immutable
@Serializable
data class Member(val id: String, val name: String = "", val nick: String = "", val picture: String = "", val me: Boolean = false, val admin: Boolean = false)

@Immutable
@Serializable
data class ChatInfo(val name: String = "", val members: List<Member> = emptyList(), val photos: List<Message> = emptyList(), val invite: String = "")
