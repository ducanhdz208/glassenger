package io.github.ducanhdz208.glassenger.call

/**
 * One thing that the encrypted connection says about a call. [call] is the name that Facebook gave it, or nothing, and [at] when it happened by the
 * clock of the phone, or 0. A ring may name its [room].
 */
data class Word(val what: What, val account: String, val peer: String, val call: String = "", val at: Long = 0, val room: Room? = null) {
    enum class What(val key: String) { RINGS("ring voice"), RINGS_VIDEO("ring video"), MINE("ring mine"), OVER("ring over"), MISSED("ring missed") }

    companion object {
        /** [what] and [about] are as `engine/calls.go` says them. Null when that is about no call. */
        fun of(account: String, what: String, about: String): Word? {
            val kind = What.entries.firstOrNull { it.key == what } ?: return null
            val parts = about.substringBefore('\n').split(' ', limit = 3)
            val way = about.substringAfter('\n', "").split(' ')
            return Word(kind, account, parts[0], parts.getOrElse(2) { "" }, parts.getOrNull(1)?.toLongOrNull() ?: 0, Room.of(way.getOrNull(0), way.getOrNull(1)?.takeIf { way.size == 2 }))
        }
    }
}

/**
 * In the main process: tells whether a word about the end of a call means the one that rings or goes on here. The end of one call may be heard only
 * when the next one with the same person is on its way already, and must not end that. In doubt it does not count: then the page says it, a little
 * later. Knows neither Android nor the page. Times are in milliseconds.
 */
class Hearsay {
    /** [began] is when it began as Facebook says, or 0, and [asked] when it began here. */
    private class Known(val account: String, val peer: String, val mine: Boolean, val asked: Long, var call: String = "", var began: Long = 0) {
        var told = false // Facebook has said that it is over
        var left = 0L // when it ended here

        fun with(word: Word) = account == word.account && peer == word.peer
    }

    private var now: Known? = null
    private var last: Known? = null // the one before, of whose end nothing was heard yet
    private val others = ArrayDeque<String>() // the names of calls that are over, or are made elsewhere

    /** Somebody calls. */
    fun rings(word: Word, phone: Long) {
        leaves(phone)
        now = Known(word.account, word.peer, mine = false, phone, word.call, word.at)
    }

    /** A call of one's own is on its way since [asked]. */
    fun calls(account: String, peer: String, asked: Long) {
        if (now?.run { mine && this.asked == asked } == true) return
        leaves(asked)
        now = Known(account, peer, mine = true, asked)
    }

    /** Nothing rings or goes on here any more. */
    fun leaves(phone: Long) {
        val one = now ?: return
        now = null
        one.left = phone
        if (one.call.isNotEmpty()) forget(one.call)
        if (!one.told) last = one
    }

    /** Facebook has heard of a call that this account makes, here or elsewhere. */
    fun mine(word: Word) {
        val one = now?.takeIf { it.mine && it.call.isEmpty() && it.with(word) } ?: return forget(word.call)
        val before = owed(word, one.asked)?.takeIf { it.mine && it.call.isEmpty() }
        if (before != null && word.at < one.asked - CLOSE) {
            before.call = word.call
            return forget(word.call)
        }
        one.call = word.call
        one.began = word.at
    }

    /** Whether [word] says that the call is over that rings or goes on here. [talks] is whether both are in it. */
    fun ends(word: Word, talks: Boolean, phone: Long): Boolean {
        val one = now?.takeIf { it.with(word) }
        val before = owed(word, phone)
        val known = word.call in others
        if (one != null && word.call.isNotEmpty() && word.call == one.call || one != null && !known && before == null && since(one, word)) {
            if (talks && word.what == Word.What.MISSED) return false // nobody misses a call in which they talk
            one.told = true
            forget(word.call)
            return true
        }
        if (before != null && (!known || word.call == before.call)) last = null
        forget(word.call)
        return false
    }

    /** Whether it happened after [one] began. */
    private fun since(one: Known, word: Word): Boolean = when {
        word.at == 0L -> true
        one.began > 0 -> word.at > one.began - SLACK
        else -> word.at > one.asked - WRONG
    }

    /** The call before with the same person, if the word about its end may still come. */
    private fun owed(word: Word, phone: Long): Known? = last?.takeIf { it.with(word) && phone - it.left < LATE }

    private fun forget(call: String) {
        if (call.isEmpty() || call in others) return
        others += call
        while (others.size > 30) others.removeFirst()
    }

    private companion object {
        const val SLACK = 1_000L
        const val CLOSE = 3_000L
        const val WRONG = 5_000L // so far off may be what the engine knows of Facebook's clock
        const val LATE = 120_000L
    }
}
