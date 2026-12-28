package io.github.ducanhdz208.orbit.core

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class Chat(
    val id: String,
    val name: String = "",
    val picture: String = "",
    val snippet: String = "",
    val activity: Long = 0,
    val unread: Boolean = false,
    val encrypted: Boolean = false,
    val group: Boolean = false,
) {
    val title: String get() = name.ifBlank { "Somebody" }

    /** What stands below an orb: the first name of a person, the whole name of a group. */
    val short: String get() = if (group) title else title.substringBefore(' ')
}

@Immutable
@Serializable
data class Message(
    val id: String,
    val sender: String = "",
    val mine: Boolean = false,
    val ts: Long = 0,
    val kind: String = TEXT,
    val text: String = "",
    val url: String = "",
    val state: Int = SENT,
) {
    companion object {
        const val SENT = 0
        const val SENDING = 1
        const val FAILED = 2

        // The names that the engine gives to what it can tell apart, see kinds.go.
        const val TEXT = "Text"
        const val PHOTO = "Photo"
        const val INFO = "Info"
        const val UNSENT = "Unsent message"
    }
}

/** How the connection stands. */
@Immutable
@Serializable
data class Link(
    val state: String = OFF,
    val detail: String = "",
    val url: String = "",
    val encrypted: Boolean = false,
    val trouble: String = "",
) {
    companion object {
        // As in engine.go.
        const val OFF = "off"
        const val CONNECTING = "connecting"
        const val ONLINE = "online"
        const val OFFLINE = "offline"
        const val LOGIN = "login"
        const val CHECK = "check"
        const val ERROR = "error"
    }
}

/** Where chats come from and messages go to. The app has one that talks to Messenger, and one with made-up chats for pictures. */
interface Messenger {
    /** Null until the phone's storage has been read. */
    val loggedIn: StateFlow<Boolean?>
    val link: StateFlow<Link>

    /** Null until the first look into the database. */
    val chats: StateFlow<List<Chat>?>

    fun messages(chat: String, limit: Int): Flow<List<Message>>

    fun login(cookies: String)
    fun wake()
    fun rest()
    fun reconnect()

    suspend fun send(chat: String, text: String)
    suspend fun again(chat: String, message: String)

    /** Null when it went well, otherwise what to tell the person. */
    suspend fun older(chat: String): String?
    suspend fun more()
    suspend fun seen(chat: String)
    suspend fun logout()
    fun journal(): String
}
