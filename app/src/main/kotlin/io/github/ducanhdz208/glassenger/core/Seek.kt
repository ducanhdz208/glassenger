package io.github.ducanhdz208.glassenger.core

import kotlinx.coroutines.delay

/** Looks further back for a message that is not on the phone, a page at a time. */
object Seek {
    /** So many pages are asked for, and no more. */
    const val PAGES = 40
    private const val BETWEEN = 150L

    sealed interface Result {
        /** It is there, [depth] messages from the latest on. */
        data class Found(val depth: Int) : Result

        /** It was not found, and [words] say why. */
        data class Stopped(val words: String) : Result
    }

    /**
     * [depth] is how far down the message lies, 0 while it is not there. [older] asks for one page more, see [Messenger.older].
     * [count] says how many of at most so many messages are stored. Whatever Messenger refuses is not asked again.
     */
    suspend fun older(loaded: Int, depth: suspend () -> Int, older: suspend () -> String?, count: suspend (atMost: Int) -> Int): Result {
        var had = loaded
        var vain = 0
        for (page in 0 until PAGES) {
            val answer = older()
            val at = depth()
            if (at > 0) return Result.Found(at)
            when (answer) {
                null -> Unit
                Link.BEGINNING -> return Result.Stopped(GONE)
                Link.LOCKED -> return Result.Stopped("Older messages are locked with your Messenger PIN")
                else -> return Result.Stopped(answer)
            }
            val now = count(had + STEP)
            // Messenger does not always say that this was all.
            vain = if (now <= had) vain + 1 else 0
            if (vain >= 2) return Result.Stopped(GONE)
            had = now
            delay(BETWEEN)
        }
        return Result.Stopped("That message is too far back to go to")
    }

    private const val GONE = "That message isn't in this chat any more"
    private const val STEP = 100
}
