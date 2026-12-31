package io.github.ducanhdz208.glassenger.core

import kotlinx.serialization.Serializable

/** One of the person's accounts. [key] names its files on the phone; the first account has the empty one. */
@Serializable
data class Account(val key: String = "", val me: Me = Me())

/** The accounts on this phone, and the one that is shown. */
@Serializable
data class AccountBook(val list: List<Account> = listOf(Account()), val active: String = "") {

    val current: Account get() = list.firstOrNull { it.key == active } ?: list.first()

    /**
     * Finds the account that a login belongs to and makes it the active one. An account that is known already is not
     * added twice, and a login with another account never lands in the chats of the first.
     */
    fun loggedIn(id: String, adding: Boolean): AccountBook {
        val known = list.firstOrNull { it.me.id == id }
            ?: current.takeIf { !adding && it.me.id.isEmpty() }
            ?: return Account("-${nextNumber()}", Me(id)).let { AccountBook(list + it, it.key) }
        return named(known.key, known.me.copy(id = id)).copy(active = known.key)
    }

    fun named(key: String, me: Me): AccountBook = copy(list = list.map { if (it.key == key) it.copy(me = me) else it })

    /** The last account stays as an empty place for the next login. */
    fun without(key: String): AccountBook {
        val rest = list.filter { it.key != key }
        if (rest.isEmpty()) return named(key, Me())
        return AccountBook(rest, if (active == key) rest.first().key else active)
    }

    /** Numbers are not used again while an account with a higher one is there, so that old files are not mistaken for new ones. */
    private fun nextNumber(): Int = (list.mapNotNull { it.key.removePrefix("-").toIntOrNull() }.maxOrNull() ?: 1) + 1
}
