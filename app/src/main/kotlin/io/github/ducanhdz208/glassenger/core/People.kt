package io.github.ducanhdz208.glassenger.core

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/** Somebody whom Facebook has found by name, or a [group]. [about] is what it says about them, such as where they live. */
@Immutable
@Serializable
data class Found(val id: String, val name: String = "", val picture: String = "", val about: String = "", val group: Boolean = false)

/** Whom a search has found, or why it could not. */
@Immutable
data class Finding(val people: List<Found> = emptyList(), val problem: String = "")

/** The new group, or why there is none. */
data class Made(val chat: String = "", val problem: String = "")

/** Groups, and people one has no chat with yet, see people.go. What gives a text gives null when it went well, otherwise what to tell the person. */
interface Groups {
    /** Asks Facebook for people of that name, also those one has never written with. */
    suspend fun findPeople(words: String): Finding

    /** Makes sure that there is a chat with [person], so that it is known whether what is said there has to be encrypted. */
    suspend fun meet(person: String): String?
    suspend fun createGroup(people: List<String>, name: String): Made
    suspend fun rename(chat: String, name: String): String?

    /** [file] is a JPEG. */
    suspend fun groupPicture(chat: String, file: String): String?
    suspend fun addPeople(chat: String, people: List<String>): String?
    suspend fun removePerson(chat: String, person: String): String?
    suspend fun makeAdmin(chat: String, person: String, on: Boolean): String?
}

/** Somebody to choose, as a chat with them, and what is known about them besides. */
@Immutable
data class Someone(val chat: Chat, val about: String = "")

object People {
    /** A group is oneself and at least so many others. */
    const val FEWEST = 2

    /** Facebook is not asked about less than this. */
    const val SHORTEST = 2

    /** Everybody one could write to: those one talks to most first, then the others in Messenger's own order. */
    fun known(chats: List<Chat>, friends: List<Friend>, me: String): List<Chat> {
        val there = chats.mapTo(HashSet()) { it.id }
        val others = friends.filter { !it.me && it.id != me && it.id !in there && it.name.isNotBlank() }
        return chats.filter { !it.group && !it.blocked && it.id != me }.sortedByDescending { it.close } + others.map(Crowd::asChat)
    }

    /**
     * Whom Facebook has found besides [here], who are shown already. Somebody who goes by a nickname is only found by their name
     * there, so it stands below. While the answer is still that to other words, only those stay who fit the new ones as well.
     * Groups are only there for who asks for [groups]: nobody can be chosen for a group who is one.
     */
    fun besides(here: List<Chat>, known: List<Chat>, found: List<Found>, words: String, answered: Boolean, groups: Boolean = false): List<Someone> {
        val shown = here.mapTo(HashSet()) { it.id }
        val chats = known.associateBy { it.id }
        val fits = if (answered) null else search(found.map { Chat(it.id, it.name) }, words).mapTo(HashSet()) { it.id }
        return found.filter { (groups || !it.group) && (fits == null || it.id in fits) && shown.add(it.id) }.map { one ->
            val chat = chats[one.id]
            if (chat == null) Someone(Chat(one.id, one.name, one.picture, group = one.group), one.about) else Someone(chat, if (one.name != chat.title) one.name else one.about)
        }
    }

    /** What a new group is called while it has no name: as in the list of chats, after those in it. */
    fun nameOf(people: List<Chat>): String = people.take(4).joinToString(", ") { it.short }
}

/**
 * What the person may do in a group. Messenger has the last word; this only leaves out what it would refuse anyway. A normal
 * group without any admin belongs to everybody in it. In an encrypted one the admins are only known a moment later.
 */
@Immutable
data class Rights(val change: Boolean, val picture: Boolean, val admins: Boolean, private val remove: Boolean) {

    fun mayRemove(who: Member): Boolean = remove && !who.me

    companion object {
        fun of(chat: Chat, members: List<Member>): Rights {
            val inside = chat.group && !chat.left
            val admin = inside && members.any { it.me && it.admin }
            return Rights(inside, inside && !chat.encrypted, admin, admin || inside && !chat.encrypted && members.isNotEmpty() && members.none { it.admin })
        }
    }
}
