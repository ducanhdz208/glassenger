package io.github.ducanhdz208.orbit

import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import io.github.ducanhdz208.orbit.core.Talk
import android.widget.Toast
import io.github.ducanhdz208.orbit.share.Incoming
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import io.github.ducanhdz208.orbit.notify.Bell
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.github.ducanhdz208.orbit.ui.Root
import io.github.ducanhdz208.orbit.ui.parts.Frames
import io.github.ducanhdz208.orbit.ui.parts.swift
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.swift()
        // With the app lock, the list of recent apps shows no picture of the chats.
        lifecycleScope.launch { orbit.settings.state.map { it.lock }.distinctUntilChanged().collect { setRecentsScreenshotEnabled(!it) } }
        lifecycleScope.launch {
            // Android wants to ask something before it installs a new version.
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                orbit.updates.question.filterNotNull().collect {
                    orbit.updates.questionShown()
                    startActivity(it)
                }
            }
        }
        if (savedInstanceState == null) take(intent)
        setContent { Root() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    override fun onResume() {
        super.onResume()
        // The setting can be changed while the app is away.
        Talk.hours12 = !DateFormat.is24HourFormat(this)
        orbit.lock.done()
        Frames.watch(this)
    }

    override fun onPause() {
        // The leave to read what was shared ends with this page. Here and not later: the next one may have something new by then.
        if (isFinishing) {
            orbit.incoming.value = null
            orbit.asked.value = null
        }
        super.onPause()
    }

    // Every start of another page passes here, also those of the pickers, so that the app lock knows what is waited for.
    @Deprecated("Deprecated in Java")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        // Glassenger takes nothing of its own, so it is no place to share to from here.
        if (intent.action == Intent.ACTION_CHOOSER) intent.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(componentName))
        @Suppress("DEPRECATION") super.startActivityForResult(intent, requestCode, options)
        orbit.lock.started(intent, requestCode)
    }

    /** A notification was tapped, or another app shared something. */
    private fun take(intent: Intent) {
        // The list of recent apps starts a page again with what started it first. That was taken then.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        Incoming.of(this, intent)?.let { return receive(it, intent.getStringExtra(Intent.EXTRA_SHORTCUT_ID)) }
        val account = intent.getStringExtra(Bell.ACCOUNT) ?: return
        val chat = intent.getStringExtra(Bell.CHAT) ?: return
        if (orbit.accounts.book.value.list.none { it.key == account }) return
        orbit.incoming.value = null
        orbit.asked.value = null
        orbit.wanted.value = Wanted(account, chat)
    }

    /** [shortcut] names the chat that was tapped in the share sheet of the phone, as "account/chat". */
    private fun receive(shared: Incoming, shortcut: String?) {
        if (shared.empty) return Toast.makeText(this, "Glassenger can't share that", Toast.LENGTH_SHORT).show()
        val account = shortcut?.substringBefore('/')
        val there = account != null && '/' in shortcut && orbit.accounts.book.value.list.any { it.key == account }
        // Any app can start this. The account that it names is only shown behind the lock, see Root.
        if (there) orbit.asked.value = account
        orbit.wanted.value = null
        orbit.incoming.value = shared.copy(chat = if (there) shortcut.substringAfter('/') else null)
    }
}
