package io.github.ducanhdz208.orbit.call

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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A call that goes on, as the rest of Orbit knows it. [since] is when the other one came, or 0. */
data class Running(val peer: String, val name: String, val picture: String, val video: Boolean, val since: Long, val rings: Boolean) {
    fun into(): Bundle = Bundle().apply {
        putString("peer", peer)
        putString("name", name)
        putString("picture", picture)
        putBoolean("video", video)
        putLong("since", since)
        putBoolean("rings", rings)
    }

    companion object {
        fun from(bundle: Bundle?): Running? = bundle?.getString("peer")?.let {
            Running(it, bundle.getString("name").orEmpty(), bundle.getString("picture").orEmpty(), bundle.getBoolean("video"), bundle.getLong("since"), bundle.getBoolean("rings"))
        }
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

    fun hangUp() = runCatching { context.startService(CallService.ending(context)) }
}
