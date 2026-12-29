package io.github.ducanhdz208.orbit.notify

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.core.app.ServiceCompat
import io.github.ducanhdz208.orbit.MainActivity
import io.github.ducanhdz208.orbit.R
import io.github.ducanhdz208.orbit.core.Link
import io.github.ducanhdz208.orbit.orbit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keeps the process alive so that messages can come in. There is no server that could wake the phone, so Orbit has to stay
 * connected by itself, and Android wants that to be seen.
 */
class Stay : Service() {

    private var watching: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(this, ID, sign("Waiting for messages"), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        if (!orbit.settings.value.notify) {
            stopSelf()
            return START_NOT_STICKY
        }
        orbit.accounts.staying = true
        orbit.accounts.follow()
        registerNetworkWatch()
        if (watching == null) {
            begun++
            watching = orbit.scope.launch {
                launch { tick() }
                watch()
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (orbit.settings.value.notify) {
            Watchman.nudge(this)
            follow(this, true)
        }
        super.onTaskRemoved(rootIntent)
    }

    private fun registerNetworkWatch() {
        if (networkCallback != null) return
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (orbit.settings.value.notify) orbit.accounts.keepAlive(afterFreeze = true)
            }
        }
        if (runCatching { cm.registerDefaultNetworkCallback(cb) }.isSuccess) networkCallback = cb
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun watch() = orbit.accounts.seat.flatMapLatest { it.messenger.link }.map { link ->
        when (link.state) {
            Link.LOGIN -> "Signed out. Open Orbit to log in again."
            Link.CHECK -> "Facebook wants to check something. Open Orbit."
            Link.OFFLINE -> "Reconnecting for messages…"
            Link.ERROR -> "Not connected. Open Orbit to see why."
            else -> "Waiting for messages"
        }
    }.distinctUntilChanged().collect { getSystemService(android.app.NotificationManager::class.java).notify(ID, sign(it)) }

    private fun sign(words: String): Notification = NotificationCompat.Builder(this, Bell.CONNECTION).setSmallIcon(R.drawable.bell).setContentTitle(words)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).setOngoing(true).setSilent(true).build()

    /** Keeps the dedicated notification engine alive continuously and recovers immediately after Doze freezes. */
    private suspend fun tick() {
        var last = SystemClock.elapsedRealtime()
        while (true) {
            delay(20_000)
            val now = SystemClock.elapsedRealtime()
            val frozen = now - last > 45_000
            if (frozen) {
                still++
                longest = maxOf(longest, (now - last) / 1000)
            }
            last = now
            if (orbit.settings.value.notify) orbit.accounts.keepAlive(afterFreeze = frozen)
        }
    }

    override fun onDestroy() {
        networkCallback?.let { runCatching { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(it) } }
        networkCallback = null
        watching?.cancel()
        watching = null
    }

    companion object {
        private const val ID = 1

        @Volatile private var begun = 0
        @Volatile private var still = 0
        @Volatile private var longest = 0L

        /** For the technical log. */
        fun report(): String = if (begun == 0) "not staying" else "staying, begun $begun, held still $still times, longest ${longest}s"

        /** Android refuses this at some moments, for instance when the app was closed for long. The next look at the app makes up for it. */
        fun follow(context: Context, on: Boolean) {
            val service = Intent(context, Stay::class.java)
            runCatching { if (on) context.startForegroundService(service) else context.stopService(service) }.onFailure {
                Log.w("Orbit", "Could not stay", it)
                context.orbit.note("Android did not let Orbit stay in the background: ${it.javaClass.simpleName}")
            }
            Watchman.follow(context, on)
        }

        /** Whether Android lets Orbit keep its connection while the phone sleeps. */
        fun mayStay(context: Context): Boolean = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    }
}

/** Looks from time to time whether Orbit is still there: some phones close everything that runs for long. */
class Watchman : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        if (orbit.settings.value.notify) Stay.follow(this, true)
        orbit.accounts.follow()
        return false
    }

    override fun onStopJob(params: JobParameters): Boolean = false

    companion object {
        private const val ID = 2
        private const val NUDGE = 3

        fun follow(context: Context, on: Boolean) {
            val jobs = context.getSystemService(JobScheduler::class.java)
            if (!on) {
                jobs.cancel(ID)
                jobs.cancel(NUDGE)
                return
            }
            if (jobs.getPendingJob(ID) != null) return
            jobs.schedule(
                JobInfo.Builder(ID, ComponentName(context, Watchman::class.java)).setPeriodic(15 * 60_000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build(),
            )
        }

        fun nudge(context: Context) {
            val jobs = context.getSystemService(JobScheduler::class.java)
            jobs.schedule(
                JobInfo.Builder(NUDGE, ComponentName(context, Watchman::class.java)).setMinimumLatency(1_500L).setOverrideDeadline(5_000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build(),
            )
        }
    }
}

/** The phone was switched on, or Orbit was updated. */
class WakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (context.orbit.settings.value.notify) Stay.follow(context, true)
    }
}

/** The buttons of a notification. */
class DeedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.orbit
        val account = intent.getStringExtra(Bell.ACCOUNT) ?: return
        val chat = intent.getStringExtra(Bell.CHAT) ?: return
        val words = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Bell.WORDS)?.toString().orEmpty()
        val messenger = app.accounts.messenger(account)
        val busy = goAsync()
        app.scope.launch {
            try {
                if (intent.action == Bell.ANSWER && words.isNotBlank()) messenger.send(chat, words)
                messenger.seen(chat)
                delay(300) // Android wants to see its reply field answered before the notification goes
                app.bell.quiet(account, chat)
            } finally {
                busy.finish()
            }
        }
    }
}
