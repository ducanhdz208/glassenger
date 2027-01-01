package io.github.ducanhdz208.glassenger.notify

import android.annotation.SuppressLint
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
import android.content.IntentFilter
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
import io.github.ducanhdz208.glassenger.MainActivity
import io.github.ducanhdz208.glassenger.GlassengerApp
import io.github.ducanhdz208.glassenger.R
import io.github.ducanhdz208.glassenger.core.Link
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Messenger
import io.github.ducanhdz208.glassenger.core.Standstill
import io.github.ducanhdz208.glassenger.glassenger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import android.app.AlarmManager

/**
 * Keeps the process alive so that messages can come in. There is no server that could wake the phone, so Glassenger has to stay
 * connected by itself, and Android wants that to be seen.
 */
class Stay : Service() {

    private var watching: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var words = "Waiting for messages"
    private val waking = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = look()
    }

    override fun onCreate() {
        super.onCreate()
        Channels.make(this) // Android ends an app that stays without its category
        registerReceiver(waking, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED) }, RECEIVER_NOT_EXPORTED)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android starts it again by itself, and at some moments does not allow what it asks for.
        runCatching { ServiceCompat.startForeground(this, ID, sign(words), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) }.onFailure {
            glassenger.note("Android did not let Glassenger stay: ${it.javaClass.simpleName}")
            stopSelf()
            return START_NOT_STICKY
        }
        if (!glassenger.accounts.staying) {
            stopSelf()
            return START_NOT_STICKY
        }
        glassenger.accounts.follow()
        registerNetworkWatch()
        Alarm.next(this)
        if (watching == null) {
            looked = SystemClock.elapsedRealtime()
            begun++
            watching = glassenger.scope.launch {
                launch { tick() }
                watch()
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (glassenger.accounts.staying) {
            Watchman.nudge(this)
            follow(this, true)
        }
        super.onTaskRemoved(rootIntent)
    }

    private fun registerNetworkWatch() {
        if (networkCallback != null) return
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            private var last: Network? = null

            // Android names the one that is there right after this was registered. Only another one breaks the connection.
            override fun onAvailable(network: Network) {
                val other = last != null && last != network
                last = network
                if (other && glassenger.accounts.staying) glassenger.accounts.keepAlive(afterFreeze = true)
            }
        }
        if (runCatching { cm.registerDefaultNetworkCallback(cb) }.isSuccess) networkCallback = cb
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun watch() = combine(glassenger.accounts.seat, glassenger.accounts.book, glassenger.settings.state) { seat, book, _ ->
        // Of the account that is shown, unless that one is not waited for.
        val key = seat.key.takeIf(glassenger.accounts::stays) ?: book.list.firstOrNull { glassenger.accounts.stays(it.key) }?.key ?: seat.key
        glassenger.accounts.messenger(key)
    }.distinctUntilChanged().flatMapLatest { it.link }.map { link ->
        when (link.state) {
            Link.LOGIN -> "Signed out. Open Glassenger to log in again."
            Link.CHECK -> "Facebook wants to check something. Open Glassenger."
            Link.OFFLINE -> "Reconnecting for messages…"
            Link.ERROR -> "Not connected. Open Glassenger to see why."
            else -> "Waiting for messages"
        }
    }.distinctUntilChanged().collect {
        words = it
        getSystemService(android.app.NotificationManager::class.java).notify(ID, sign(it))
    }

    private fun sign(words: String): Notification = NotificationCompat.Builder(this, Channels.CONNECTION).setSmallIcon(R.drawable.bell).setContentTitle(words)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).setOngoing(true).setSilent(true).build()

    /** Once a minute, and at once when the phone wakes up, see [waking]. */
    private suspend fun tick() {
        while (true) {
            delay(60_000)
            look()
        }
    }

    private fun look() {
        val broken = wakes(glassenger)
        if (glassenger.accounts.staying) glassenger.accounts.keepAlive(afterFreeze = broken)
    }

    override fun onDestroy() {
        unregisterReceiver(waking)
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
        private var looked = 0L

        /** Whether the phone has held Glassenger still for so long that no message could come, and nobody has looked at its settings since. */
        @Volatile var froze = false

        /**
         * Glassenger runs at this moment. Tells whether it stood still for so long that the connection should be begun anew. The engine finds out by
         * itself within half a minute that one is dead, as long as it is allowed to run: a phone in a pocket stops for a moment all the time.
         */
        @Synchronized
        fun wakes(app: GlassengerApp, alarm: Boolean = false): Boolean {
            val now = SystemClock.elapsedRealtime()
            val gap = if (looked == 0L) 0 else now - looked
            looked = now
            if (gap > 150_000) {
                still++
                longest = maxOf(longest, gap / 1000)
            }
            if (Standstill.froze(gap)) {
                froze = true
                app.note("The phone held Glassenger still for ${gap / 60_000} minutes, ${if (alarm) "until an alarm came through" else "and no alarm came through"}")
            }
            return Standstill.breaks(gap, alarm)
        }

        /** For the technical log. */
        fun report(): String = if (begun == 0) "not staying" else "staying, begun $begun, held still $still times, longest ${longest}s"

        /** Android refuses this at some moments, for instance when the app was closed for long. The next look at the app makes up for it. */
        fun follow(context: Context, on: Boolean) {
            val service = Intent(context, Stay::class.java)
            runCatching { if (on) context.startForegroundService(service) else context.stopService(service) }.onFailure {
                Log.w("Glassenger", "Could not stay", it)
                context.glassenger.note("Android did not let Glassenger stay in the background: ${it.javaClass.simpleName}")
            }
            Watchman.follow(context, on)
        }

        /** Whether Android lets Glassenger keep its connection while the phone sleeps. */
        fun mayStay(context: Context): Boolean = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    }
}

/**
 * Wakes the phone for a moment every few minutes to see whether the connection still stands. While it sleeps deeply no clock of the app runs, and a
 * dead connection would only be noticed when somebody takes the phone in their hand.
 */
class Alarm : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!context.glassenger.accounts.staying) return
        next(context)
        val broken = Stay.wakes(context.glassenger, alarm = true)
        context.glassenger.stayUp(if (broken) 25_000 else 8_000) // a new connection takes longer than a look at the old one
        context.glassenger.accounts.keepAlive(afterFreeze = broken, afterCheck = true)
    }

    companion object {
        private fun way(context: Context) = PendingIntent.getBroadcast(context, 0, Intent(context, Alarm::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        @SuppressLint("MissingPermission", "ScheduleExactAlarm") // not needed by those, and refused to all others
        fun next(context: Context) {
            val system = context.getSystemService(AlarmManager::class.java)
            val at = SystemClock.elapsedRealtime() + Standstill.EVERY
            // Android allows the exact one to apps that may stay awake. The other one is put off, by some makers for hours.
            val exact = runCatching { system.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, way(context)) }.isSuccess
            if (!exact) runCatching { system.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, way(context)) }
        }

        fun none(context: Context) = context.getSystemService(AlarmManager::class.java).cancel(way(context))
    }
}

/** Looks from time to time whether Glassenger is still there: some phones close everything that runs for long. */
class Watchman : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        if (glassenger.accounts.staying) Stay.follow(this, true)
        glassenger.accounts.follow()
        return false
    }

    override fun onStopJob(params: JobParameters): Boolean = false

    companion object {
        private const val ID = 2
        private const val NUDGE = 3

        fun follow(context: Context, on: Boolean) {
            val jobs = context.getSystemService(JobScheduler::class.java)
            if (!on) {
                Alarm.none(context)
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

/** The phone was switched on, or Glassenger was updated. */
class WakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (context.glassenger.accounts.staying) Stay.follow(context, true)
    }
}

/** The buttons of a notification. */
class DeedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.glassenger
        val account = intent.getStringExtra(Bell.ACCOUNT) ?: return
        val chat = intent.getStringExtra(Bell.CHAT) ?: return
        // A button that was still up when the lock shut does nothing: whoever holds the phone may not be the person.
        if (app.lock.veils()) {
            app.lock.look()
            app.bell.draw()
            return
        }
        // What was typed, or the emoji of the button.
        val words = if (intent.action == Bell.LIKED) intent.getStringExtra(Bell.WORDS).orEmpty() else RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Bell.WORDS)?.toString().orEmpty()
        val messenger = app.accounts.messenger(account)
        val busy = goAsync()
        app.scope.launch {
            try {
                if ((intent.action == Bell.ANSWER || intent.action == Bell.LIKED) && words.isNotBlank()) {
                    messenger.send(chat, words)
                    app.scope.launch { if (failed(messenger, chat, words.trim())) app.bell.unsent(account, chat, words.trim()) }
                }
                messenger.seen(chat)
                delay(300) // Android wants to see its reply field answered before the notification goes
                app.bell.quiet(account, chat)
            } finally {
                busy.finish()
            }
        }
    }

    /** The engine gives up after less than a minute. */
    private suspend fun failed(messenger: Messenger, chat: String, words: String): Boolean = withTimeoutOrNull(70_000) {
        messenger.messages(chat, 8).mapNotNull { list -> list.lastOrNull { it.mine && it.text == words }?.state }.first { it != Message.SENDING }
    } == Message.FAILED
}
