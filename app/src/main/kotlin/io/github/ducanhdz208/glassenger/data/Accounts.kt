package io.github.ducanhdz208.glassenger.data

import io.github.ducanhdz208.glassenger.call.CallBrowser
import android.app.ActivityManager
import android.content.Context
import android.os.Process
import io.github.ducanhdz208.glassenger.core.AccountBook
import io.github.ducanhdz208.glassenger.core.Messenger
import io.github.ducanhdz208.glassenger.core.of
import io.github.ducanhdz208.glassenger.firstAccounts
import io.github.ducanhdz208.glassenger.makeMessenger
import io.github.ducanhdz208.glassenger.glassenger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/** The account that is shown, with its connection. */
class Seat(val key: String, val messenger: Messenger)

/** Several accounts side by side, each with its own chats, keys and login. The one that is shown is connected, and with notifications all of them are. */
class Accounts(private val context: Context, private val scope: CoroutineScope) {

    private val store = JsonStore(File(context.filesDir, "accounts.json"), AccountBook.serializer(), firstAccounts(), scope)
    val book: StateFlow<AccountBook> = store.state

    private val open = HashMap<String, Messenger>()
    private val current = MutableStateFlow(seat(store.value.current.key))
    val seat: StateFlow<Seat> = current.asStateFlow()

    /** Whether somebody is looking at the app. */
    var inView = false
        set(value) {
            field = value
            follow()
        }

    /** What holds for this account: its own choices, or the common ones. */
    private fun own(key: String) = context.glassenger.settings.value.of(key)

    /** Whether new messages of this account are to be announced, which takes a connection all the time. */
    fun stays(key: String): Boolean = own(key).notify

    /** Those that something is still on its way from, and how much. */
    private val busy = HashMap<String, Int>()

    /** Whether this account needs its connection although nobody looks. */
    fun needs(key: String): Boolean = stays(key) || synchronized(busy) { key in busy }

    /** The account keeps its connection until [release] is called for it, as often as this was. */
    fun hold(key: String) = synchronized(busy) { busy[key] = (busy[key] ?: 0) + 1 }

    fun release(key: String) {
        synchronized(busy) {
            val left = (busy[key] ?: 1) - 1
            if (left > 0) busy[key] = left else busy.remove(key)
        }
        follow()
    }

    /** Whether that is so for any of them. */
    val staying: Boolean get() = store.value.list.any { stays(it.key) }

    /** Tells every account whether others may see the person and learn what was read, and connects those that now need it. */
    fun obey() {
        for ((key, messenger) in synchronized(open) { open.toMap() }) tell(key, messenger)
        follow()
    }

    private fun tell(key: String, messenger: Messenger) {
        messenger.visible(own(key).active)
        messenger.receipts(own(key).receipts)
    }

    fun messenger(key: String): Messenger = seat(key).messenger

    /** Brings every connection in line with what it is needed for. */
    fun follow() {
        val shown = current.value.key
        for (key in store.value.list.map { it.key }.toSet() + shown) when {
            key == shown && inView -> messenger(key).wake()
            needs(key) -> messenger(key).doze()
            else -> synchronized(open) { open[key] }?.rest(atOnce = key != shown && key != store.value.active)
        }
    }

    /** Keeps the connections of the accounts that announce messages, without ever resting them. */
    fun keepAlive(afterFreeze: Boolean = false, afterCheck: Boolean = false) {
        if (!staying) return
        val shown = current.value.key
        for (key in store.value.list.map { it.key }.toSet() + shown) if (stays(key) || key == shown && inView) messenger(key).keepAlive(afterFreeze, afterCheck)
    }

    /** The person has chosen this account. */
    fun show(key: String) {
        store.update { it.copy(active = key) }
        move(key, hangUp = true)
    }

    /**
     * Shows an account for a bubble of it, without choosing it: the pages of a chat can only work with the account that is shown.
     * Which one the person has chosen is kept, also over a restart, and [giveBack] shows it again.
     */
    fun lend(key: String) {
        if (store.value.list.any { it.key == key }) move(key, hangUp = true, gently = true)
    }

    fun giveBack() = move(store.value.active, hangUp = true, gently = true)

    /** Takes the cookies of a login to the account of [id], which may be a new one. */
    fun login(id: String, cookies: String, adding: Boolean) {
        store.update { it.loggedIn(id, adding) }
        val key = store.value.active
        seat(key).messenger.login(cookies)
        move(key, hangUp = true) // the book has chosen it already
    }

    /** Logs out of the account that is shown and goes on with another one, if there is one. */
    suspend fun logout() {
        val gone = current.value
        store.update { it.without(gone.key) }
        // It is still connected, so that it can sign off at Facebook, and hangs up by itself after that.
        move(store.value.active, hangUp = false)
        gone.messenger.logout()
        endCalls(gone.key)
        for (root in listOf(context.dataDir, context.cacheDir)) for (name in listOf("app_webview_", "webview_")) java.io.File(root, name + CallBrowser.folder(gone.key)).deleteRecursively()
        context.glassenger.forget(gone.key)
    }

    /**
     * What is left of the calls of an account that has logged out goes before its files do: its browser would write them again. A
     * call of another account is left alone, and so is the process that it is in.
     */
    private suspend fun endCalls(gone: String) = withContext(Dispatchers.Main) {
        val app = context.glassenger
        app.headStart.end() // or Android would bring the process back for the page that was opened beforehand
        val call = app.line.running.value
        if (call != null && call.account != gone) return@withContext
        if (call != null) {
            app.line.hangUp()
            delay(GOODBYE) // for the other one to hear it
        }
        val system = context.getSystemService(ActivityManager::class.java)
        fun there() = system.runningAppProcesses.orEmpty().firstOrNull { it.processName == context.packageName + CallBrowser.PROCESS }
        there()?.let { Process.killProcess(it.pid) }
        withTimeoutOrNull(GOODBYE) { while (there() != null) delay(20) }
    }

    /** [gently] is for an account that is only left for a moment, which keeps its connection a little longer. */
    private fun move(key: String, hangUp: Boolean, gently: Boolean = false) {
        val before = current.value
        if (before.key == key) return
        current.value = seat(key)
        if (hangUp) before.messenger.run { if (needs(before.key)) doze() else rest(atOnce = !gently) }
        if (inView) current.value.messenger.wake()
    }

    private fun seat(key: String): Seat = synchronized(open) {
        Seat(key, open.getOrPut(key) {
            makeMessenger(context, scope, key).also { messenger ->
                tell(key, messenger)
                scope.launch {
                    messenger.me.filter { it.id.isNotEmpty() }.collect { me -> store.update { it.named(key, me) } }
                }
            }
        })
    }

    private companion object {
        const val GOODBYE = 1_500L
    }
}
