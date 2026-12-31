package io.github.ducanhdz208.glassenger.core

import kotlinx.serialization.Serializable

/**
 * What the person was told about. [since] is when notifications were switched on: nothing older is ever announced, however
 * late it arrives. [told] has the time of the latest message that was announced or seen, by account and chat. [ears] tells for
 * each account up to when Glassenger could hear anything at all.
 */
@Serializable
data class Told(val since: Long = 0, val told: Map<String, Long> = emptyMap(), val ears: Map<String, Ear> = emptyMap()) {

    fun knows(key: String, at: Long): Boolean = at <= maxOf(since, told[key] ?: 0)

    fun with(key: String, at: Long): Told = if (knows(key, at)) this else copy(told = told + (key to at))

    /** An account that is gone leaves nothing behind. */
    fun without(gone: (String) -> Boolean): Told = copy(told = told.filterKeys { !gone(it.substringBefore('/')) }, ears = ears.filterKeys { !gone(it) })
}

/**
 * Whether a message is late because the phone could not be reached, or because it is old and only now comes out of the backup.
 * [at] is when Glassenger last heard anything with a working connection. After a silence it is caught up with, until [until], whatever
 * was said since [from].
 */
@Serializable
data class Ear(val at: Long = 0, val from: Long = 0, val until: Long = 0) {

    /** Something came in over a connection that works. */
    fun hears(now: Long): Ear = when {
        at == 0L -> Ear(now, now, now + CATCHING_UP)
        now - at > SILENCE -> Ear(now, if (now < until) from else at, now + CATCHING_UP)
        now <= at -> this // the clock was set back
        else -> copy(at = now)
    }

    /** What was said before this is no news, even if nobody has seen it yet. */
    fun floor(now: Long): Long = (if (now < until) from else now) - LATE

    private companion object {
        const val SILENCE = 5 * 60_000L
        const val CATCHING_UP = 10 * 60_000L
        const val LATE = 10 * 60_000L // also covers a clock that is a little wrong
    }
}

object News {
    private const val STALE = 60_000L

    /** What others have said since the person last said something or was told, the latest last. */
    fun of(messages: List<Message>, told: Told, key: String, floor: Long = 0): List<Message> =
        said(messages).filter { !told.knows(key, it.ts) && it.ts >= floor }

    /** What a notification that began with the message of [from] has to show now: words can change, and messages can go. */
    fun shown(messages: List<Message>, from: Long): List<Message> = said(messages).filter { it.ts >= from }

    private fun said(messages: List<Message>) = messages.takeLastWhile { !it.mine }.filter(::matters)

    /** A call that was taken, or was made by the person, is nothing new to them. */
    private fun matters(message: Message): Boolean = when (message.kind) {
        Message.INFO, Message.UNSENT -> false
        // In the engine's own words, see callName. Facebook's stand in the language of the account and are let through.
        Message.CALL -> !message.text.startsWith("Voice call") && !message.text.startsWith("Video call")
        else -> true
    }

    /** Whether it is worth looking into a chat at all. In a group that is muted somebody may still have called the person by name. */
    fun mayRing(chat: Chat, told: Told, key: String, floor: Long = 0): Boolean =
        chat.unread && (!chat.muted || chat.group) && chat.activity >= floor && !told.knows(key, chat.activity)

    /** Muted so that nothing in it can ring, so it need not be looked into. In a group somebody may still call the person by name. */
    fun silenced(chat: Chat, tell: Tell): Boolean = chat.muted && !(chat.group && tell.mentions && !chat.namesMuted)

    /** What of the news may be heard. */
    fun loud(chat: Chat, news: List<Message>, tell: Tell): List<Message> = when {
        !chat.muted -> news
        silenced(chat, tell) -> emptyList()
        else -> news.filter { it.named }
    }

    /** The list may know of an encrypted message before it is here itself. Then the chat is not done with yet. */
    fun isHere(chat: Chat, messages: List<Message>): Boolean = (messages.lastOrNull()?.ts ?: 0) >= chat.activity

    /** Nothing that was said just now. It may have been read elsewhere, and the word of that is still on its way. */
    fun isLate(news: List<Message>, now: Long): Boolean = news.isNotEmpty() && now - news.last().ts > STALE

    fun words(message: Message): String = message.text.ifBlank { message.kind }.replace('\n', ' ')

    fun words(reacted: Reacted): String = "Reacted ${reacted.emoji} to “${reacted.text.replace('\n', ' ').let { if (it.length > 60) it.take(59) + "…" else it }}”"

    /** What may stand in a notification when the person wants to see names only. */
    fun hidden(count: Int): String = if (count == 1) "New message" else "$count new messages"
}
