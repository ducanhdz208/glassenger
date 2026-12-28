package io.github.ducanhdz208.orbit.core

import kotlinx.serialization.Serializable

/**
 * What the person was told about. [since] is when notifications were switched on: nothing older is ever announced, however
 * late it arrives. [told] has the time of the latest message that was announced or seen, by account and chat.
 */
@Serializable
data class Told(val since: Long = 0, val told: Map<String, Long> = emptyMap()) {

    fun knows(key: String, at: Long): Boolean = at <= maxOf(since, told[key] ?: 0)

    fun with(key: String, at: Long): Told = if (knows(key, at)) this else copy(told = told + (key to at))
}

object News {
    private const val MOST = 5

    /** What others have said since the person last said something or was told, the latest last. */
    fun of(messages: List<Message>, told: Told, key: String): List<Message> =
        messages.takeLastWhile { !it.mine }.filter { it.kind != Message.INFO && it.kind != Message.UNSENT && !told.knows(key, it.ts) }.takeLast(MOST)

    /** Whether it is worth looking into a chat at all. */
    fun mayRing(chat: Chat, told: Told, key: String): Boolean = chat.unread && !chat.muted && !told.knows(key, chat.activity)

    fun words(message: Message): String = message.text.ifBlank { message.kind }.replace('\n', ' ')
}
