package io.github.ducanhdz208.glassenger.core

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
    /** Another address of the picture, for when the first one is dead. */
    val spare: String = "",
    /** Of a group without a picture of its own: those of two people in it. */
    val faces: List<String> = emptyList(),
    val snippet: String = "",
    /** Who said the snippet: oneself, or somebody in a group. */
    val mine: Boolean = false,
    val sender: String = "",
    val activity: Long = 0,
    val unread: Boolean = false,
    val encrypted: Boolean = false,
    val group: Boolean = false,
    val muted: Boolean = false,
    val pinned: Boolean = false,
    /** The quick emoji that was set in Messenger. */
    val emoji: String = "",
    /** ARGB bubble color synced from Messenger's chat theme, 0 if unset. */
    val themeColor: Long = 0L,
    /** The number of the theme that the chat has in Messenger, see [Themes]. Empty for the usual one, or if nobody has told. */
    val theme: String = "",
    /** When the other one was certainly there the last time, 0 if that is not known. */
    val seen: Long = 0,
    /** How much was said there lately, above all by oneself. */
    val close: Double = 0.0,
    val folder: String = "",
    val mutedUntil: Long = 0L,
    val left: Boolean = false,
    val blocked: Boolean = false,
    /** After how many seconds messages disappear, 0 for never. */
    val timer: Long = 0,
    /** How far the latest message has come if it is an own one: "sending", "failed", "sent", "delivered" or "seen". */
    val mark: String = "",
    /** Up to when the person has read. What came later from others is new. 0 if that is not known. */
    val readTo: Long = 0,
    /** Its calls don't ring, though its messages may. And being named there is not told while the chat is muted. */
    val callsMuted: Boolean = false,
    val namesMuted: Boolean = false,
    /** For short: the nickname or the first name of the other one, empty if neither is known. */
    val called: String = "",
) {
    val title: String get() = name.ifBlank { "Somebody" }

    /** What stands below an orb: the first name of a person, the whole name of a group. */
    val short: String get() = if (group) title else called.ifEmpty { Talk.first(title) }

    /** What the list shows below the name. */
    val line: String get() = when {
        snippet.isBlank() -> if (encrypted) "Encrypted chat" else ""
        mine -> "You: $snippet"
        sender.isNotBlank() -> "$sender: $snippet"
        else -> snippet
    }
}

@Immutable
@Serializable
data class Message(
    val id: String,
    val sender: String = "",
    /** The ID and the picture of who said it. */
    val from: String = "",
    val face: String = "",
    val mine: Boolean = false,
    val ts: Long = 0,
    val kind: String = TEXT,
    val text: String = "",
    val url: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val state: Int = SENT,
    /** The words of the note that this answers. */
    val quote: String = "",
    /** What this answers when that is no message: "note", "story" or "post", see stories.go. [thumb] is the picture of the story. */
    val about: String = "",
    val thumb: String = "",
    /** Where a card leads. */
    val link: String = "",
    val replyId: String = "",
    val replySender: String = "",
    val replyText: String = "",
    val replyUrl: String = "",
    val replyKind: String = "",
    val reactions: List<Reaction> = emptyList(),
    /** The person was mentioned by name, and wants to hear of it. */
    val named: Boolean = false,
    /** Of an own message: stays the same when Facebook gives it another ID. */
    val tag: String = "",
    /** Of a voice message or a video, in thousandths of a second, 0 where nobody has told. */
    val duration: Long = 0,
    /** Of what it carries, in bytes, and what kind of file that is. */
    val size: Long = 0,
    val mime: String = "",
    val name: String = "",
    /** How loud a voice message is, see [Wave]. */
    val wave: String = "",
    /** The words were changed later on, or the whole of it comes from another chat. */
    val edited: Boolean = false,
    val forwarded: Boolean = false,
    /** How large an emoji was sent, from 1 to 3, or 0. */
    val big: Int = 0,
    /** When it disappears, or 0. */
    val expires: Long = 0,
    /** The number of the poll that it asks, and what can be chosen. */
    val poll: String = "",
    val ballot: Ballot? = null,
    /** Who is named in [text], as it stands there behind the @. */
    val mentions: List<Mention> = emptyList(),
    /** A picture or video that may be looked at one time: [ONCE_NEW] or [ONCE_SEEN], 0 for all others. Its kind is that of what it is. */
    val once: Int = 0,
    /** The sender for short, as [Chat.called]. */
    val called: String = "",
) {
    val key: String get() = tag.ifEmpty { id }

    /** The picture is encrypted, and [Messenger.media] opens it. */
    val isSecret: Boolean get() = url.startsWith("glassenger:")

    /** Animated GIF/WebP, including ones Messenger delivered as a file attachment. */
    val isGif: Boolean get() = kind == GIF || (kind == FILE && (mime.equals("image/gif", true) || mime.equals("image/webp", true) || (name.startsWith("gif-", true) && (mime.isEmpty() || mime.startsWith("image/", true)))))

    /** It carries something that has a look of its own, see ui/media. */
    val carries: Boolean get() = kind == VOICE || kind == VIDEO || kind == FILE || kind == GIF

    /** The words, without the name of a file that stands in their place. */
    val words: String get() = if ((kind == FILE || isGif) && text == name) "" else text

    /** What stands above an answer to a note or a story. Whose it is follows from who answers. */
    val answered: String get() {
        val emoji = Talk.isEmojiOnly(text)
        return if (mine) "You ${if (emoji) "reacted" else "replied"} to their $about" else "${if (emoji) "Reacted" else "Replied"} to your $about"
    }

    /** Messenger takes other words for an own message only while it is young, see actions.go. */
    fun mayEdit(now: Long): Boolean = mine && state == SENT && kind == TEXT && text.isNotBlank() && now - ts < EDIT_FOR

    companion object {
        const val SENT = 0
        const val SENDING = 1
        const val FAILED = 2

        const val ONCE_NEW = 1
        const val ONCE_SEEN = 2
        private const val EDIT_FOR = 15 * 60_000L

        // The names that the engine gives to what it can tell apart, see kinds.go.
        const val TEXT = "Text"
        const val PHOTO = "Photo"
        const val GIF = "GIF"
        const val VIDEO = "Video"
        const val VOICE = "Voice message"
        const val FILE = "File"
        const val INFO = "Info"
        const val STICKER = "Sticker"
        const val UNSENT = "Unsent message"
        const val LINK = "Link"
        const val CALL = "Call"
        const val POLL = "Poll"
        const val PLACE = "Place"
        const val CONTACT = "Contact"
    }
}

/** One emoji on a message: from how many, whether oneself is among them, and the names of the others. */
@Immutable
@Serializable
data class Reaction(val emoji: String, val count: Int = 1, val mine: Boolean = false, val who: String = "")

/** How far somebody has read a chat: up to the message of that time. [got] is the latest that has reached their phone. */
@Immutable
@Serializable
data class Reader(val id: String, val name: String = "", val picture: String = "", val upTo: Long = 0, val got: Long = 0)

/** How the connection stands. */
@Immutable
@Serializable
data class Link(
    val state: String = OFF,
    val detail: String = "",
    val url: String = "",
    val encrypted: Boolean = false,
    val trouble: String = "",
    val history: String = "",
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

        // As in history.go.
        const val OPEN = "open"
        const val LOCKED = "locked"
        const val BEGINNING = "beginning"
    }
}

/** The answer to a PIN, see history.go. [left] is -1 when Messenger did not say how many tries are left. */
@Serializable
data class Unlocked(val result: String, val left: Int = -1)

/** Whose account it is. Empty before the first login. */
@Immutable
@Serializable
data class Me(val id: String = "", val name: String = "", val picture: String = "")

/** One @mention attached to an outgoing message. */
@Immutable
@Serializable
data class Mention(val id: String, val name: String, val everyone: Boolean = false)

/** Who is currently typing in a chat, or [recording] a voice message. */
@Immutable
@Serializable
data class Typist(val id: String = "", val name: String = "", val picture: String = "", val recording: Boolean = false, val called: String = "")

@Immutable
@Serializable
data class MessageHit(val chat: String, val id: String, val sender: String = "", val text: String = "", val ts: Long = 0)

/** Chat management, aside folders (requests/spam/archived), typing broadcast, and message search. */
interface Manage {
    fun sendTyping(chat: String, on: Boolean)
    suspend fun markUnread(chat: String): String?
    suspend fun archive(chat: String, away: Boolean): String?
    suspend fun deleteChat(chat: String): String?
    suspend fun block(person: String, on: Boolean): String?
    suspend fun leaveGroup(chat: String): String?
    suspend fun aside(): List<Chat>
    suspend fun fetchAside(which: String, more: Boolean = false): String?
    suspend fun acceptRequest(chat: String): String?
    suspend fun searchMessages(words: String, chat: String = "", limit: Int = 30): List<MessageHit>

    /** How many messages have to be read, from the latest on, to reach this one. 0 if it is not there. */
    suspend fun depth(chat: String, message: String): Int = 0
}

/** Where chats come from and messages go to. The app has one that talks to Messenger, and one with made-up chats for pictures. */
interface Messenger : Telling, Themes, Carrier, Manage, Groups, More, Further {
    /** Null until the phone's storage has been read. */
    val loggedIn: StateFlow<Boolean?>
    val link: StateFlow<Link>
    val me: StateFlow<Me>

    /** Null until the first look into the database. */
    val chats: StateFlow<List<Chat>?>

    /** The people above the chats, oneself among them. */
    val friends: StateFlow<List<Friend>>

    /** Null when it went well, otherwise what to tell the person. An empty note takes it down. */
    suspend fun setNote(text: String, audience: String): String?

    /** Goes into the chat with [person], together with their note. Null when it went well. */
    suspend fun answerNote(person: String, text: String, reaction: Boolean): String?

    /** Asks for the chats and the people once more. Null when it went well. */
    suspend fun refresh(): String?

    fun messages(chat: String, limit: Int): Flow<List<Message>>

    /** Last known messages for [chat] in memory, so reopening a chat renders immediately on frame 0. */
    fun cachedMessages(chat: String): List<Message>? = null

    /** Everybody else in the chat who has read anything. */
    fun readers(chat: String): Flow<List<Reader>>

    /** Last known readers for [chat] in memory. */
    fun cachedReaders(chat: String): List<Reader> = emptyList()

    /** The chats in which somebody is typing. */
    val typing: StateFlow<Set<String>>

    /** Who is typing in each chat (name + picture), when known. */
    val typists: StateFlow<Map<String, List<Typist>>>

    /** Emits whenever messages or chats change, even when the chat list snapshot looks equal. */
    val arrivals: Flow<Long>

    fun login(cookies: String)
    fun wake()

    /** Connected for new messages, but nobody is looking, and others don't see the person as active. */
    fun doze()

    /** Whether others may see that the person is there. Who does not want that does not see others either. */
    fun visible(on: Boolean)

    /** Hangs up, after a while or [atOnce]. */
    fun rest(atOnce: Boolean = false)
    fun reconnect()

    /** Keeps a background notification engine alive after Doze or a dropped socket. Never retries auth refusals. */
    fun keepAlive(afterFreeze: Boolean = false, afterCheck: Boolean = false)

    suspend fun send(chat: String, text: String, replyTo: String = "", mentions: List<Mention> = emptyList())
    /** JPEG files, which arrive in this order, the first one as the answer to [replyTo]. Null when they are in the chat, otherwise what to tell the person. */
    suspend fun sendPictures(chat: String, files: List<String>, replyTo: String = ""): String?
    /** Somebody is about to send pictures: the connection for them can be made. Nothing of them goes out by this. */
    fun warm(chat: String) = Unit
    suspend fun again(chat: String, message: String)
    suspend fun edit(chat: String, message: String, text: String): String?
    suspend fun unsend(chat: String, message: String): String?
    suspend fun deleteForMe(chat: String, message: String): String?
    suspend fun forward(fromChat: String, message: String, toChat: String): String?

    /** Null when it went well, [Link.LOCKED], [Link.BEGINNING], or what to tell the person. */
    suspend fun older(chat: String): String?
    suspend fun more()
    suspend fun seen(chat: String)
    /** The file with the opened picture of an encrypted message, or null if it can't be had now. */
    suspend fun media(chat: String, message: String): String?
    suspend fun unlock(pin: String): Unlocked
    suspend fun pin(chat: String, on: Boolean)

    /** Null when it went well, otherwise what to tell the person. */
    suspend fun mute(chat: String, on: Boolean): String?
    /** Puts an emoji on a message, or takes it back when it is empty. Null when it went well, otherwise what to tell the person. */
    suspend fun react(chat: String, message: String, emoji: String): String?
    /** Everybody in the chat sees it, in Messenger as well. An empty one takes it away. Null when it went well. */
    suspend fun nickname(chat: String, person: String, name: String): String?
    fun info(chat: String): Flow<ChatInfo>

    /** Last known chat info in memory, so reopening a chat renders immediately on frame 0. */
    fun cachedInfo(chat: String): ChatInfo? = null

    /** The picture of a chat could not be loaded. */
    fun noPicture(chat: String, why: String)
    suspend fun logout()
    fun journal(): String
}
