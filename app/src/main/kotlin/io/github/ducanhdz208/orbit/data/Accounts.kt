package io.github.ducanhdz208.orbit.data

import io.github.ducanhdz208.orbit.call.CallBrowser
import android.app.ActivityManager
import android.content.Context
import android.os.Process
import io.github.ducanhdz208.orbit.core.AccountBook
import io.github.ducanhdz208.orbit.core.Messenger
import io.github.ducanhdz208.orbit.firstAccounts
import io.github.ducanhdz208.orbit.makeMessenger
import io.github.ducanhdz208.orbit.orbit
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

    /** Whether others may see that the person is there. */
    var visible = true
        set(value) {
            field = value
            synchronized(open) { open.values.toList() }.forEach { it.visible(value) }
        }

    /** Tells every account whether others learn what was read. */
    fun receipts(on: Boolean) = synchronized(open) { open.values.toList() }.forEach { it.receipts(on) }

    /** Whether new messages are to be announced, which takes a connection all the time. */
    var staying = false
        set(value) {
            if (field == value) return
            field = value
            follow()
        }

    fun messenger(key: String): Messenger = seat(key).messenger

    /** Brings every connection in line with what it is needed for. */
    fun follow() {
        val shown = current.value.key
        for (key in store.value.list.map { it.key }.toSet() + shown) when {
            key == shown && inView -> messenger(key).wake()
            staying -> messenger(key).doze()
            else -> synchronized(open) { open[key] }?.rest(atOnce = key != shown)
        }
    }

    /** Keeps the persistent notification engine(s) alive without ever resting while notifications are enabled. */
    fun keepAlive(afterFreeze: Boolean = false, afterCheck: Boolean = false) {
        if (!staying) return
        val shown = current.value.key
        for (key in store.value.list.map { it.key }.toSet() + shown) messenger(key).keepAlive(afterFreeze, afterCheck)
    }

    fun show(key: String) = move(key, hangUp = true)

    /** Takes the cookies of a login to the account of [id], which may be a new one. */
    fun login(id: String, cookies: String, adding: Boolean) {
        store.update { it.loggedIn(id, adding) }
        val key = store.value.active
        seat(key).messenger.login(cookies)
        move(key, hangUp = true)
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
        context.orbit.forget(gone.key)
    }

    /**
     * What is left of the calls of an account that has logged out goes before its files do: its browser would write them again. A
     * call of another account is left alone, and so is the process that it is in.
     */
    private suspend fun endCalls(gone: String) = withContext(Dispatchers.Main) {
        val app = context.orbit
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

    private fun move(key: String, hangUp: Boolean) {
        val before = current.value
        if (before.key == key) return
        store.update { it.copy(active = key) }
        current.value = seat(key)
        if (hangUp) before.messenger.run { if (staying) doze() else rest(atOnce = true) }
        if (inView) current.value.messenger.wake()
    }

    private fun seat(key: String): Seat = synchronized(open) {
        Seat(key, open.getOrPut(key) {
            makeMessenger(context, scope, key).also { messenger ->
                messenger.visible(context.orbit.settings.value.active)
                messenger.receipts(context.orbit.settings.value.receipts)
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
