package io.github.ducanhdz208.orbit.call

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.IBinder
import android.os.PowerManager
import io.github.ducanhdz208.orbit.OrbitApp
import io.github.ducanhdz208.orbit.core.Chat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * In the main process: lets the page of a call open while somebody still chooses how to call. Its process, its browser and Facebook's page
 * take seconds, and those were spent on "Connecting". Nobody's phone rings by it: the button on the page is pressed only once there is a call.
 */
class HeadStart(private val app: OrbitApp) {
    private var whose: String? = null
    private var ending: Job? = null
    private var chosen = false // somebody calls
    private var count = 0
    private val tie = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) = Unit

        // Android would bring the process back, and the page with it.
        override fun onServiceDisconnected(name: ComponentName) = end()
    }

    private val called by lazy { app.getSharedPreferences("called", Context.MODE_PRIVATE) }
    private var guessed = 0L // when a page was last opened on a mere guess

    /** Somebody was called, and may well be again. */
    fun remember(callee: Callee) {
        chosen = true
        called.edit().putLong("${callee.account}/${callee.peer}", System.currentTimeMillis()).apply()
    }

    /**
     * The chat of somebody who was called before is open: their call is prepared before anybody asks for it, for a few minutes. Not when the
     * phone saves power, and not again and again, since Facebook sees every page that is opened.
     */
    fun guess(chat: Chat) {
        val callee = CallActivity.callee(app, chat, video = false)
        val now = System.currentTimeMillis()
        if (whose != null || !likely(called.getLong("${callee.account}/${callee.peer}", 0), guessed, now) || app.getSystemService(PowerManager::class.java).isPowerSaveMode) return
        guessed = now
        begin(chat)
        end(after = KEPT)
    }

    fun begin(chat: Chat) {
        val callee = CallActivity.callee(app, chat, video = false)
        val next = "${callee.account}/${callee.peer}"
        ending?.cancel()
        chosen = false
        if (whose == next) return
        end()
        if (CallService.isBusy(app) || !CallProcess.claim(app, callee.account)) return
        // The same intent would not be handed to the service twice.
        val asks = callee.into(Intent(app, EarlyService::class.java)).setAction("${++count}")
        if (runCatching { app.bindService(asks, tie, Context.BIND_AUTO_CREATE) }.getOrDefault(false)) whose = next
    }

    companion object {
        private const val KEPT = 3 * 60_000L
        private const val DAY = 24 * 3_600_000L

        /** Whether a page is worth opening: for somebody who was called at [last], in the past month but not just now, and not soon after such a [guess]. */
        fun likely(last: Long, guess: Long, now: Long): Boolean = now - last in 60_000..30 * DAY && now - guess > KEPT
    }

    /** The chat is no longer there to call from. A call that was chosen covers it too, and keeps the page. */
    fun leave() {
        if (!chosen) end(after = 20_000) // or comes right back
    }

    /** Nobody calls after all, or the call has the page. [after] is how long either may still happen. */
    fun end(after: Long = 0) {
        ending?.cancel()
        if (whose == null) return
        if (after > 0) {
            ending = app.scope.launch(Dispatchers.Main) {
                delay(after)
                end()
            }
            return
        }
        whose = null
        chosen = false
        runCatching { app.unbindService(tie) }
    }
}

/** Holds the page in the process of calls until there is a call, or none. */
class EarlyService : Service() {
    override fun onBind(intent: Intent): IBinder {
        Callee.from(intent)?.let { Carriers.prepare(this, it) }
        return Binder()
    }

    override fun onDestroy() = Carriers.forget()
}
