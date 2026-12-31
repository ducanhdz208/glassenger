package io.github.ducanhdz208.glassenger

import android.content.Intent
import android.text.format.DateFormat
import io.github.ducanhdz208.glassenger.core.Talk
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import io.github.ducanhdz208.glassenger.data.Accounts
import io.github.ducanhdz208.glassenger.notify.Bell
import io.github.ducanhdz208.glassenger.ui.BubblePage
import io.github.ducanhdz208.glassenger.ui.parts.swift
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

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
        // The bubble itself grows. A page that also slid in from the side, as pages do on some phones, would jump about in it.
        if (Build.VERSION.SDK_INT >= 34) for (way in listOf(OVERRIDE_TRANSITION_OPEN, OVERRIDE_TRANSITION_CLOSE)) overrideActivityTransition(way, 0, 0)
        window.swift()
        enableEdgeToEdge()
        // As in the whole app: with the app lock, Android keeps no picture of the chat for its list of recent apps.
        lifecycleScope.launch { glassenger.settings.state.map { it.lock }.distinctUntilChanged().collect { setRecentsScreenshotEnabled(!it) } }
        setContent { BubblePage(here.account, here.chat, ::full) }
    }

    override fun onStart() {
        show() // before the app is told that somebody is looking, so that it is this account that wakes up
        Talk.hours12 = !DateFormat.is24HourFormat(this)
        super.onStart()
    }

    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        if (isTopResumedActivity) show()
    }

    private fun known(chat: Wanted) = glassenger.accounts.book.value.list.any { it.key == chat.account }

    /** Glassenger shows one account at a time, and a bubble of another one borrows that place, see [Accounts.lend]. */
    private fun show() {
        chat?.takeIf { known(it) }?.let { glassenger.accounts.lend(it.account) }
    }

    override fun onStop() {
        super.onStop()
        // With pages of Glassenger on the screen, they get their account back now. Otherwise the next of them that comes does.
        if (!isChangingConfigurations && glassenger.paged.value) glassenger.accounts.giveBack()
    }

    /**
     * Back to the little round picture. That is what Android does with a step back from the only page of a bubble; finishing would take
     * the bubble away, and moving the task back does nothing.
     */
    private fun fold() = onBackPressedDispatcher.onBackPressed()

    /** What a bubble has no room for happens in the whole app, in this chat. */
    private fun full() {
        chat?.let { glassenger.accounts.show(it.account) } // the person goes over to this account
        glassenger.wanted.value = chat
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        fold()
    }
}
