package io.github.ducanhdz208.orbit.core

import androidx.compose.runtime.Immutable
import io.github.ducanhdz208.orbit.ui.theme.Tint
import kotlinx.serialization.Serializable

/** What lies behind the messages. */
@Serializable
enum class Scene { PLAIN, GLOW, DAWN, SEA, PINE, PHOTO }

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
