package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.core.Called
import io.github.ducanhdz208.glassenger.core.Fetched
import io.github.ducanhdz208.glassenger.core.Further
import io.github.ducanhdz208.glassenger.core.Invite
import io.github.ducanhdz208.glassenger.core.Made
import io.github.ducanhdz208.glassenger.core.Member
import io.github.ducanhdz208.glassenger.core.Mention
import io.github.ducanhdz208.glassenger.core.Reactor
import io.github.ducanhdz208.glassenger.core.Room
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

/** The part of the made-up people that came with 1.10.0. It keeps what is changed until the app ends. */
class MadeFurther(private val account: String) : Further {
    private val first = 100200300L
    private fun chat(place: Int) = "${first + place * 7717L}"
    private val now = System.currentTimeMillis()

    override val knocks = MutableStateFlow(if (account.isEmpty()) 3 else 0)

    private var lost = emptyList<Called>()
    override suspend fun callFailed(chat: String, video: Boolean, at: Long) { lost = listOf(Called("call:failed/$at", chat, at, video, mine = true, failed = true)) + lost }

    override suspend fun calls(limit: Int): List<Called> = if (account.isNotEmpty()) emptyList() else lost + List(24) { index ->
        Called("call-$index", chat(listOf(0, 3, 2, 0, 7, 4)[index % 6]), now - (index * index * 9L + 4) * 60_000, video = index % 3 == 0, mine = index % 4 == 1, missed = index % 5 == 2, length = if (index % 5 == 2) 0 else 41_000L * (index + 1))
    }.take(limit)

    override suspend fun reactors(chat: String, message: String): List<Reactor> = listOf(
        Reactor("11", "Main Account", emoji = "❤️", me = true), Reactor(chat(2), "Lily Turner", emoji = "❤️"), Reactor(chat(8), "Kevin Dunn", emoji = "😆"), Reactor(chat(0), "Mia Parker", emoji = "❤️‍🔥"),
    )

    override suspend fun openOnce(chat: String, message: String): Fetched {
        delay(600)
        return Fetched(problem = "This was looked at already")
    }

    private var invite = Invite("https://m.me/j/Example1/", on = true, asks = true, mayChange = true)
    private var askers = listOf(Member("901", "Example Person"), Member("902", "Another Example"))

    override suspend fun invite(chat: String): Invite = invite.also { delay(400) }
    override suspend fun setInvite(chat: String, on: Boolean, anew: Boolean): String? {
        delay(400)
        invite = invite.copy(on = on, link = if (!on) "" else if (anew || invite.link.isEmpty()) "https://m.me/j/Example${System.currentTimeMillis() % 1000}/" else invite.link)
        return null
    }
    override suspend fun setAsks(chat: String, on: Boolean): String? = null.also { delay(400); invite = invite.copy(asks = on) }
    override suspend fun askers(chat: String): List<Member> = askers
    override suspend fun answerAsker(chat: String, person: String, letIn: Boolean): String? = null.also { delay(400); askers = askers.filterNot { it.id == person } }
    override suspend fun join(link: String): Made = Made(chat(5)).also { delay(500) }
    override suspend fun muteCalls(chat: String, on: Boolean): String? = null
    override suspend fun muteNames(chat: String, on: Boolean): String? = null
    override suspend fun sendPicturesWith(chat: String, files: List<String>, words: String, replyTo: String, mentions: List<Mention>): String? = null

    private var files = 412_000_000L
    override suspend fun room(): Room = Room(38_000_000L, files)
    override suspend fun clearFiles(): String? = null.also { delay(700); files = 0 }
}
