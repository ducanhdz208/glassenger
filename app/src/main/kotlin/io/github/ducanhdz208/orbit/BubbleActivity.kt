package io.github.ducanhdz208.orbit

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.ducanhdz208.orbit.notify.Bell
import io.github.ducanhdz208.orbit.ui.BubblePage

/** One chat in one of Android's bubbles, which Messenger calls chat heads. */
class BubbleActivity : ComponentActivity() {

    /** The chat of this bubble. */
    val chat: Wanted? by lazy {
        val account = intent.getStringExtra(Bell.ACCOUNT)
        val chat = intent.getStringExtra(Bell.CHAT)
        if (account == null || chat == null) null else Wanted(account, chat)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val here = chat?.takeIf { known(it) } ?: return finish()
        enableEdgeToEdge()
        setContent { BubblePage(here.account, here.chat, ::fold, ::full) }
    }

    override fun onStart() {
        show() // before the app is told that somebody is looking, so that it is this account that wakes up
        super.onStart()
    }

    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        if (isTopResumedActivity) show()
    }

    private fun known(chat: Wanted) = orbit.accounts.book.value.list.any { it.key == chat.account }

    /** Orbit shows one account at a time, and a bubble of another one brings that one forward. */
    private fun show() {
        chat?.takeIf { known(it) }?.let { orbit.accounts.show(it.account) }
    }

    /**
     * Back to the little round picture. That is what Android does with a step back from the only page of a bubble; finishing would take
     * the bubble away, and moving the task back does nothing.
     */
    private fun fold() = onBackPressedDispatcher.onBackPressed()

    /** What a bubble has no room for happens in the whole app, in this chat. */
    private fun full() {
        orbit.wanted.value = chat
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        fold()
    }
}
