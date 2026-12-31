package io.github.ducanhdz208.glassenger.core

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/** Somebody Messenger puts above the chats, whether there is a chat with them or not. */
@Immutable
@Serializable
data class Friend(
    val id: String, val name: String = "", val picture: String = "", val seen: Long = 0, val note: String = "", val noteAt: Long = 0, val me: Boolean = false,
    /** Whether the note can be answered. */
    val answers: Boolean = false,
    /** Of oneself: who sees the note, if that is known, and who sees a new one unless something else is chosen. */
    val audience: String = "", val usual: String = "",
)

/** One place in the row above the chats. */
@Immutable
data class Guest(val chat: Chat, val note: String = "", val noteAt: Long = 0)

object Crowd {
    private const val MOST = 60
    private const val HOUR = 60 * 60_000L

    /** The longest note, counted as Messenger does. */
    const val NOTE = 60

    fun asChat(friend: Friend): Chat = Chat(friend.id, friend.name, friend.picture, seen = friend.seen)

    /**
     * Who is there or has something to say comes first, then who was there within the hour, then those one talks to, then
     * everybody else in Messenger's own order. Within each of these the latest chats come first.
     */
    fun of(friends: List<Friend>, chats: List<Chat>, now: Long): List<Guest> {
        val me = friends.firstOrNull { it.me }?.id
        val known = friends.filter { !it.me }.associateBy { it.id }
        val talks = chats.filter { !it.group && it.id != me }.map { chat ->
            val friend = known[chat.id]
            Guest(if (friend != null && friend.seen > chat.seen) chat.copy(seen = friend.seen) else chat, friend?.note.orEmpty(), friend?.noteAt ?: 0)
        }
        val talking = talks.mapTo(HashSet()) { it.chat.id }
        val others = known.values.filter { it.id !in talking && it.name.isNotBlank() }.map { Guest(asChat(it), it.note, it.noteAt) }
        return (talks + others).sortedBy { guest ->
            when {
                guest.note.isNotEmpty() || Talk.isHere(guest.chat.seen, now) -> 0
                guest.chat.seen > 0 && now - guest.chat.seen < HOUR -> 1
                else -> 2
            }
        }.take(MOST)
    }

    /** "3h" since a note was put up. */
    fun age(at: Long, now: Long): String {
        val minutes = ((now - at) / 60_000).coerceAtLeast(0)
        return if (minutes < 1) "now" else if (minutes < 60) "${minutes}m" else "${minutes / 60}h"
    }
}
