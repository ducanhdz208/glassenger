package io.github.ducanhdz208.orbit.call

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import io.github.ducanhdz208.orbit.orbit
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A call that goes on, as the rest of Orbit knows it. [since] is when the other one came, or 0, and [floats] whether a small window shows it. */
data class Running(val peer: String, val name: String, val picture: String, val video: Boolean, val since: Long, val rings: Boolean, val floats: Boolean = false) {
    fun into(): Bundle = Bundle().apply {
        putString("peer", peer)
        putString("name", name)
        putString("picture", picture)
        putBoolean("video", video)
        putLong("since", since)
        putBoolean("rings", rings)
        putBoolean("floats", floats)
    }

    companion object {
        fun from(bundle: Bundle?): Running? = bundle?.getString("peer")?.let {
            Running(it, bundle.getString("name").orEmpty(), bundle.getString("picture").orEmpty(), bundle.getBoolean("video"), bundle.getLong("since"), bundle.getBoolean("rings"), bundle.getBoolean("floats"))
        }
    }
}

/**
 * In the main process. A browser keeps what belongs to one account and a process can only have one of them, so before a call of
 * another account the process of the last one has to be gone.
 */
internal object CallProcess {
    private var account: String? = null // whose call was the last

    /** Whether what is left of a call of [was] is in the way of one of [next]. Never while a call goes on. */
    fun inTheWay(was: String?, next: String, busy: Boolean): Boolean = was != null && was != next && !busy

    /** Takes the process for an account, if nothing is in the way. */
    fun claim(context: Context, next: String): Boolean {
        val busy = context.orbit.line.running.value != null
        if (busy || inTheWay(account, next, false)) return false
        account = next
        return true
    }

    /** Waits for the process to end by itself, as it does once its page has said goodbye, and ends it otherwise. True when it had to. */
    suspend fun clear(context: Context, next: String): Boolean {
        val busy = context.orbit.line.running.value != null
        val blocked = inTheWay(account, next, busy)
        if (!busy) account = next
        if (!blocked) return false
        val manager = context.getSystemService(ActivityManager::class.java)
        val name = context.packageName + CallBrowser.PROCESS
        fun left() = manager.runningAppProcesses?.firstOrNull { it.processName == name }
        var waited = 0L
        while (left() != null && waited < 4_000) {
            delay(250)
            waited += 250
        }
        val there = left() ?: return false
        Process.killProcess(there.pid)
        delay(500) // Android has to see that it is gone
        return true
    }
}

/** In the process of calls: those who want to know, and what they were told. */
internal class Ears {
    private val all = ArrayList<Messenger>()
    private var now: Running? = null
    private val door = Messenger(Handler(Looper.getMainLooper()) { asks ->
        asks.replyTo?.let {
            all += it
            say(it)
        }
        true
    })
    val binder: IBinder get() = door.binder

    fun tell(running: Running?) {
        if (running == now) return
        now = running
        all.toList().forEach(::say)
    }

    private fun say(to: Messenger) {
        runCatching { to.send(Message.obtain().apply { data = now?.into() ?: Bundle() }) }.onFailure { all -= to }
    }
}

/**
 * In the main process: knows whether a call goes on in the other one. It is tied to [CallService] without ever starting it, so
 * Android tells when that comes and when it goes, also when its process dies.
 */
class CallLine(private val context: Context) {
    private val now = MutableStateFlow<Running?>(null)
    val running: StateFlow<Running?> = now.asStateFlow()
    private val main = Handler(Looper.getMainLooper())
    private val ear = Messenger(Handler(Looper.getMainLooper()) { told ->
        now.value = Running.from(told.data)
        true
    })
    private val tie = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            runCatching { Messenger(service).send(Message.obtain().apply { replyTo = ear }) }
        }

        override fun onServiceDisconnected(name: ComponentName) { now.value = null }

        // Such a tie is only good for one call.
        override fun onBindingDied(name: ComponentName) {
            now.value = null
            runCatching { context.unbindService(this) }
            main.postDelayed(::bind, 300)
        }
    }

    init { bind() }

    private fun bind() {
        runCatching { context.bindService(Intent(context, CallService::class.java), tie, 0) }
    }

    /** Back to the screen of the call, as its notification does. */
    fun show() = runCatching { context.startActivity(Intent(context, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    fun hangUp() = runCatching { context.startService(CallService.asks(context, CallService.END)) }
}
