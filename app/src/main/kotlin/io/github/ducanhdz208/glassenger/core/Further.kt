package io.github.ducanhdz208.glassenger.core

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** One call of those that were made or came in. [length] is in thousandths of a second, 0 for one that nobody answered. */
@Immutable
@Serializable
data class Called(val id: String, val chat: String, val ts: Long = 0, val video: Boolean = false, val mine: Boolean = false, val missed: Boolean = false, val failed: Boolean = false, val length: Long = 0)

/** Who put which emoji on a message. */
@Immutable
@Serializable
data class Reactor(val id: String, val name: String = "", val picture: String = "", val emoji: String = "", val me: Boolean = false)

/** The way into a group for those who have the link. [asks] means that an admin has to let them in. [mayChange] is whether the person may change any of it. */
@Immutable
@Serializable
data class Invite(val link: String = "", val on: Boolean = false, val asks: Boolean = false, val mayChange: Boolean = false, val problem: String = "")

/** What Glassenger needs on the phone, in bytes: the messages, and the pictures and files that can be fetched again. */
@Immutable
@Serializable
data class Room(val messages: Long = 0, val files: Long = 0)

/** What a search for messages leaves out. Empty means nothing. [kind] is one of those of [Message]. */
@Immutable
@Serializable
data class Sieve(val from: String = "", val kind: String = "", val since: Long = 0, val until: Long = 0)

/** What came with 1.10.0. Whatever gives a text back gives null when it went well, and otherwise what to tell the person. */
interface Further {
    /** How many people ask to be let in, and were not looked at yet. */
    val knocks: StateFlow<Int> get() = nobody

    /** The calls of all chats, the latest first. */
    suspend fun calls(limit: Int): List<Called> = emptyList()
    /** A call to [chat] at [at] got nowhere, so that nobody else tells of it. */
    suspend fun callFailed(chat: String, video: Boolean, at: Long) = Unit
    suspend fun reactors(chat: String, message: String): List<Reactor> = emptyList()

    /** Opens what may be looked at once, see [Message.once]. The file is there until [closeOnce], and can't be had a second time. */
    suspend fun openOnce(chat: String, message: String): Fetched = Fetched(problem = LATER)
    suspend fun closeOnce(chat: String, message: String) = Unit

    /** Whether a picture or video can be sent to be looked at one time, see [Piece.once]. */
    val mayOnce: Boolean get() = false

    /** The person holds the button to speak, which others see like typing. */
    fun recording(chat: String, on: Boolean) = Unit

    /** As the pictures of [Messenger.sendPictures], with [words] on the first of them. */
    suspend fun sendPicturesWith(chat: String, files: List<String>, words: String, replyTo: String = "", mentions: List<Mention> = emptyList()): String? = LATER

    /** As [Manage.searchMessages], without what [sieve] leaves out. */
    suspend fun searchWith(words: String, chat: String, sieve: Sieve, limit: Int): List<MessageHit> = emptyList()

    suspend fun invite(chat: String): Invite = Invite(problem = LATER)

    /** Lets others in by the link or not. [anew] makes another one, and the old one leads nowhere any more. */
    suspend fun setInvite(chat: String, on: Boolean, anew: Boolean = false): String? = LATER
    suspend fun setAsks(chat: String, on: Boolean): String? = LATER
    suspend fun askers(chat: String): List<Member> = emptyList()
    suspend fun answerAsker(chat: String, person: String, letIn: Boolean): String? = LATER

    /** Goes into the group of an m.me or messenger.com link. */
    suspend fun join(link: String): Made = Made(problem = LATER)


    /** Mutes only the calls of a chat, or only being named there, for ever or not at all. */
    suspend fun muteCalls(chat: String, on: Boolean): String? = LATER
    suspend fun muteNames(chat: String, on: Boolean): String? = LATER

    suspend fun room(): Room = Room()

    /** Takes the pictures and files off the phone that Messenger still has. */
    suspend fun clearFiles(): String? = LATER

    private companion object {
        const val LATER = "That does not work yet"
        val nobody = MutableStateFlow(0)
    }
}
