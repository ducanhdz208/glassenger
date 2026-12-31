package io.github.ducanhdz208.glassenger.call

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
import android.os.SystemClock
import io.github.ducanhdz208.glassenger.glassenger
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A call that goes on, as the rest of Glassenger knows it. [since] is when the other one came, or 0, and [floats] whether a small window shows it.
 * [asked] is when somebody called or answered here.
 */
data class Running(
    val peer: String, val name: String, val picture: String, val video: Boolean, val since: Long, val rings: Boolean, val floats: Boolean = false,
    val account: String = "", val incoming: Boolean = false, val asked: Long = 0,
) {
    fun into(): Bundle = Bundle().apply {
        putString("peer", peer)
        putString("name", name)
        putString("picture", picture)
        putBoolean("video", video)
        putLong("since", since)
        putBoolean("rings", rings)
        putBoolean("floats", floats)
        putString("account", account)
        putBoolean("incoming", incoming)
        putLong("asked", asked)
    }

    companion object {
        fun from(bundle: Bundle?): Running? = bundle?.getString("peer")?.let {
            Running(
                it, bundle.getString("name").orEmpty(), bundle.getString("picture").orEmpty(), bundle.getBoolean("video"), bundle.getLong("since"), bundle.getBoolean("rings"), bundle.getBoolean("floats"),
                bundle.getString("account").orEmpty(), bundle.getBoolean("incoming"), bundle.getLong("asked"),
            )
        }
    }
}

/**
 * In the main process, and all of it on its main thread. A browser keeps what belongs to one account and a process can only have one of them, so
 * before a call of another account the process of the last one has to be gone.
 *
 * The process of calls does not end itself: something that this one has just sent there would be lost with it. It says when it has nothing left to
 * do ([done]), and this one, which knows what is on its way, ends it.
 */
internal object CallProcess {
    private var account: String? = null // whose call was the last
    private var sent = -FLIGHT // when something was last sent there
    private var ended = -GONE // when it was ended

    /** Whether what is left of a call of [was] is in the way of one of [next]. Never while a call goes on. */
    fun inTheWay(was: String?, next: String, busy: Boolean): Boolean = was != null && was != next && !busy

    /** Takes the process for an account, if nothing is in the way. */
    fun claim(context: Context, next: String): Boolean {
        val busy = context.glassenger.line.running.value != null
        if (busy || inTheWay(account, next, false)) return false
        account = next
        sent = SystemClock.elapsedRealtime()
        return true
    }

    /** Whether the process may go that has nothing left to do: not while something is on its way there. */
    fun mayEnd(sent: Long, held: Boolean, now: Long): Boolean = !held && now - sent > FLIGHT

    /** The process of calls has nothing left to do. */
    fun done(context: Context, pid: Int) {
        val held = context.glassenger.run { ringer.holds || headStart.holds || line.running.value != null }
        val now = SystemClock.elapsedRealtime()
        if (!mayEnd(sent, held, now) || left(context)?.pid != pid) return
        Process.killProcess(pid)
        account = null
        ended = now
    }

    private fun left(context: Context) = context.getSystemService(ActivityManager::class.java).runningAppProcesses?.firstOrNull { it.processName == context.packageName + CallBrowser.PROCESS }

    /** Makes room for a call of [next]. What is left of one of another account gets a moment to say goodbye. True when the process had to be ended for that. */
    suspend fun clear(context: Context, next: String): Boolean {
        val busy = context.glassenger.line.running.value != null
        val blocked = inTheWay(account, next, busy)
        if (!busy) account = next
        sent = SystemClock.elapsedRealtime()
        if (blocked) {
            wait(context, GOODBYE)
            left(context)?.let { Process.killProcess(it.pid) } ?: return false
        } else if (sent - ended > GONE) return false
        // Android has to see that it is gone, or it would send the call there.
        wait(context, GONE)
        sent = SystemClock.elapsedRealtime()
        return blocked
    }

    private suspend fun wait(context: Context, longest: Long) {
        val began = SystemClock.elapsedRealtime()
        while (left(context) != null && SystemClock.elapsedRealtime() - began < longest) delay(20)
    }

    private const val FLIGHT = 3_000L
    private const val GOODBYE = 1_500L
    private const val GONE = 700L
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
            main.postDelayed(::bind, 50)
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
