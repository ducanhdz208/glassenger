package io.github.ducanhdz208.orbit.core

import androidx.compose.runtime.Immutable
import io.github.ducanhdz208.orbit.ui.theme.Tint
import kotlinx.serialization.Serializable

/** What lies behind the messages. */
@Serializable
enum class Scene(val title: String) { PLAIN("Plain"), GLOW("Glow"), DAWN("Dawn"), SEA("Sea"), PINE("Pine"), HEARTS("Hearts"), NIGHT("Night"), PHOTO("Photo") }

/** A color and a background that go well together. Either can still be changed by itself afterwards. */
enum class ChatTheme(val title: String, val tint: Tint?, val scene: Scene) {
    ORBIT("Orbit", null, Scene.PLAIN),
    CLASSIC("Classic", Tint.BLUE, Scene.PLAIN),
    BERRY("Berry", Tint.PINK, Scene.HEARTS),
    DUSK("Dusk", Tint.VIOLET, Scene.GLOW),
    OCEAN("Ocean", Tint.SKY, Scene.SEA),
    MATCHA("Matcha", Tint.LEAF, Scene.PINE),
    SUNSET("Sunset", Tint.ROSE, Scene.DAWN),
    MIDNIGHT("Midnight", Tint.INDIGO, Scene.NIGHT),
}

/** How somebody has set up one chat, on this phone only. */
@Immutable
@Serializable
data class ChatLook(
    val tint: Tint? = null, // null for the one that comes with the chat
    val scene: Scene = Scene.PLAIN,
    val photo: String = "", // the file behind Scene.PHOTO
    val emoji: String = "", // empty for the one that is set in Messenger
)

@Immutable
@Serializable
data class Member(val id: String, val name: String = "", val nick: String = "", val picture: String = "", val me: Boolean = false)

@Immutable
@Serializable
data class ChatInfo(val name: String = "", val members: List<Member> = emptyList(), val photos: List<Message> = emptyList())
