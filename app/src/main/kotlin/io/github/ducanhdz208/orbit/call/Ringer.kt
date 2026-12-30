package io.github.ducanhdz208.orbit.call

import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Binder
import android.os.IBinder
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.ServiceCompat
import androidx.core.graphics.drawable.IconCompat
import io.github.ducanhdz208.orbit.OrbitApp
import io.github.ducanhdz208.orbit.R
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.notify.Bell
import io.github.ducanhdz208.orbit.orbit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What a call is about, as it goes from one process to the other. */
data class Callee(val account: String, val self: String, val peer: String, val name: String, val picture: String, val video: Boolean) {
    fun into(intent: Intent): Intent = intent.putExtra("account", account).putExtra("self", self).putExtra("peer", peer).putExtra("name", name).putExtra("picture", picture).putExtra("video", video)

    companion object {
        fun from(intent: Intent): Callee? = intent.getStringExtra("peer")?.let {
            Callee(
                intent.getStringExtra("account").orEmpty(), intent.getStringExtra("self").orEmpty(), it, intent.getStringExtra("name").orEmpty(),
                intent.getStringExtra("picture").orEmpty(), intent.getBooleanExtra("video", false),
            )
        }
    }
}

/** Rings when somebody calls. The engine hears it in the main process; the call itself has a process of its own. */
class Ringer(private val app: OrbitApp) {
    private val manager = NotificationManagerCompat.from(app)
    private var ringing: Callee? = null
    private var patience: Job? = null
    private var bound = false
    private val sound = RingSound(app)
    private val line = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) = Unit
        override fun onServiceDisconnected(name: ComponentName) = Unit
    }

    init {
        val system = app.getSystemService(NotificationManager::class.java)
        // The settings of a channel can't be changed later. The first one rang by itself, which some phones keep silent.
        val refused = system.getNotificationChannel("calls")?.importance == NotificationManager.IMPORTANCE_NONE
        system.deleteNotificationChannel("calls")
        val importance = if (refused) NotificationManager.IMPORTANCE_NONE else NotificationManager.IMPORTANCE_HIGH
        system.createNotificationChannel(
            NotificationChannel(RINGING, "Incoming calls", importance).apply {
                description = "Orbit rings and vibrates by itself, with the ringtone of the phone"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            },
        )
        system.createNotificationChannel(
            NotificationChannel(DISTURBING, "Incoming calls in Do Not Disturb", importance).apply {
                description = "Android decides who may ring"
                setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 900, 1_100, 900, 1_100)
                setShowBadge(false)
            },
        )
    }

    fun heard(account: String, peer: String, video: Boolean) {
        app.scope.launch(Dispatchers.Main) {
            if (ringing != null) return@launch app.note("A ring was dropped: somebody else rings")
            if (app.line.running.value != null) return@launch app.note("A ring was dropped: a call goes on")
            val messenger = app.accounts.messenger(account)
            val chat = messenger.chats.value.orEmpty().firstOrNull { it.id == peer } ?: Chat(peer)
            if (chat.muted) return@launch
            val callee = Callee(account, messenger.me.value.id, peer, chat.title, chat.picture.ifEmpty { chat.spare }, video)
            ringing = callee
            // The last call may still be on its way out, and whoever calls back at once is not to be lost.
            var waited = 0L
            while (ringing == callee && waited < CLEARING && CallService.isBusy(app)) {
                delay(250)
                waited += 250
            }
            if (ringing != callee) return@launch app.note("A ring was dropped: it ended while the last call was still going away")
            if (CallService.isBusy(app)) {
                ringing = null
                return@launch app.note("A ring was dropped: the last call did not go away")
            }
            // A line that was declined a moment ago keeps the service started, and a service that lives is not bound anew.
            val was = bound
            hangUp()
            val lived = runCatching { app.stopService(Intent(app, RingService::class.java)) }.getOrDefault(false)
            if (was || lived) delay(1_500)
            val ended = CallProcess.clear(app, account)
            if (ringing != callee) return@launch app.note("A ring was dropped: it ended before the line was free")
            fun screen() = CallActivity.intent(app, callee, incoming = true, answer = false).apply { if (ended) addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK) }
            val quiet = app.getSystemService(NotificationManager::class.java).getNotificationChannel(RINGING)?.importance?.let { it < NotificationManager.IMPORTANCE_DEFAULT } == true
            val plan = sound.plan()
            val how = if (quiet) "calls are kept quiet in the settings" else sound.begin(plan, PATIENCE)
            val overlay = Settings.canDrawOverlays(app)
            val locked = app.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
            app.note("Somebody calls: $how, may be told: ${Bell.allowed(app)}, may fill the screen: ${FullScreenCalls.allowed(app)}, overlay: $overlay, locked: $locked, in view: ${app.inView}")
            // The page needs seconds to open, so it does while it rings.
            bound = runCatching { app.bindService(callee.into(Intent(app, RingService::class.java)), line, Context.BIND_AUTO_CREATE) }.getOrDefault(false)
            patience?.cancel()
            patience = launch {
                delay(PATIENCE)
                over()
            }
            // When Display-over-other-apps is granted, bring up the call screen immediately on lock screen / from background (especially helpful on vivo/OriginOS).
            if (overlay && (locked || !app.inView)) {
                val power = app.getSystemService(PowerManager::class.java)
                if (power != null && !power.isInteractive) {
                    @Suppress("DEPRECATION")
                    runCatching {
                        power.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "orbit:ring").acquire(3_000L)
                    }
                }
                runCatching { app.startActivity(screen()) }
            }
            // Somebody who allows no notifications still sees who calls while Orbit is open.
            if (!Bell.allowed(app)) return@launch if (app.inView) app.startActivity(screen()) else Unit
            show(callee, null, plan)
            val face = app.bell.picture(callee.picture) ?: return@launch // can take seconds
            if (ringing == callee) show(callee, face, plan)
        }
    }

    /** Still rings, but is not heard any more. */
    internal fun hush() = sound.end()

    /** The caller has given up, or somebody answered elsewhere. */
    fun over(peer: String? = null) {
        app.scope.launch(Dispatchers.Main) {
            val was = ringing ?: return@launch
            if (peer != null && was.peer != peer) return@launch
            silence()
            app.sendBroadcast(Intent(CallActivity.OVER).setPackage(app.packageName).putExtra("peer", was.peer))
            hangUp()
        }
    }

    /** A screen that rings wants to know whether it still should: it may have missed the end. */
    internal fun asked(peer: String) {
        if (ringing?.peer != peer) app.sendBroadcast(Intent(CallActivity.OVER).setPackage(app.packageName).putExtra("peer", peer))
    }

    /** A call screen began a call. It holds the line itself, whether it answered or called somebody else. */
    internal fun answered() {
        silence()
        hangUp()
        app.headStart.end()
    }

    internal fun declined() {
        val was = ringing
        silence()
        app.sendBroadcast(Intent(CallActivity.OVER).setPackage(app.packageName).putExtra("peer", was?.peer))
        // The line is held a little longer: the page has to tell the caller.
        if (bound) runCatching { app.startService(Intent(app, RingService::class.java).setAction(RingService.DECLINE)) }
        app.scope.launch(Dispatchers.Main) {
            delay(28_000)
            if (ringing == null) hangUp()
        }
    }

    /** The caller knows. */
    internal fun refused() {
        if (ringing == null) hangUp()
    }

    private fun silence() {
        ringing = null
        patience?.cancel()
        sound.end()
        manager.cancel(ID)
    }

    private fun hangUp() {
        if (bound) runCatching { app.unbindService(line) }
        bound = false
    }

    private fun show(callee: Callee, face: Bitmap?, plan: Ringing) {
        if (app.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(app, 1, CallActivity.intent(app, callee, incoming = true, answer = false), FLAGS)
        val answer = PendingIntent.getActivity(app, 2, CallActivity.intent(app, callee, incoming = true, answer = true), FLAGS)
        val decline = PendingIntent.getBroadcast(app, 3, Intent(app, CallReceiver::class.java).setAction(CallReceiver.DECLINED), FLAGS)
        val person = Person.Builder().setName(callee.name).setImportant(true).apply { face?.let { setIcon(IconCompat.createWithBitmap(it)) } }.build()
        val notice = NotificationCompat.Builder(app, if (plan.system) DISTURBING else RINGING).setSmallIcon(R.drawable.bell).setContentTitle(callee.name).setContentText(if (callee.video) "Video call" else "Voice call")
            .setStyle(NotificationCompat.CallStyle.forIncomingCall(person, decline, answer).setIsVideo(callee.video)).setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX).setContentIntent(open).setFullScreenIntent(open, true).setOngoing(true).setOnlyAlertOnce(true).setTimeoutAfter(PATIENCE + 3_000).build()
        if (plan.system) notice.flags = notice.flags or android.app.Notification.FLAG_INSISTENT
        runCatching { manager.notify(ID, notice) }.onFailure { app.note("The ring could not be shown: ${it.javaClass.simpleName}") }
    }

    companion object {
        const val RINGING = "ringing"
        private const val DISTURBING = "ringing in do not disturb"
        private const val PATIENCE = 55_000L
        private const val CLEARING = 6_000L // a call that ended takes a few seconds to be gone
        private const val ID = 7
        private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    }
}

/** What the call screen and the buttons of the ring tell the main process. */
class CallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = when (intent.action) {
        ANSWERED -> context.orbit.ringer.answered()
        DECLINED -> context.orbit.ringer.declined()
        REFUSED -> context.orbit.ringer.refused()
        HUSH -> context.orbit.ringer.hush()
        ASK -> context.orbit.ringer.asked(intent.getStringExtra("peer").orEmpty())
        NOTE -> context.orbit.note("Call: " + intent.getStringExtra("words").orEmpty())
        else -> Unit
    }

    companion object {
        const val ANSWERED = "answered"
        const val DECLINED = "declined"
        const val REFUSED = "refused"
        const val HUSH = "hush"
        const val ASK = "ask"
        private const val NOTE = "note"

        /** The process of a call has no log of its own. Never a name, a number or an address with one in it. */
        fun note(context: Context, words: String) = context.sendBroadcast(Intent(context, CallReceiver::class.java).setAction(NOTE).putExtra("words", words))
    }
}

/** Holds the page in the process of calls while it rings. */
class RingService : Service() {
    override fun onBind(intent: Intent): IBinder {
        Callee.from(intent)?.let { Carriers.open(this, it.account, it.self, it.peer, incoming = true, it.video) }
        return Binder()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val line = Carriers.current
        if (intent?.action == DECLINE && line != null && !Carriers.taken) line.refuse {
            stopSelf()
            sendBroadcast(Intent(this, CallReceiver::class.java).setAction(CallReceiver.REFUSED))
        } else stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        // Nobody answered. Where the call screen has the page, it goes with that.
        if (!Carriers.taken) Carriers.close { if (!Carriers.taken && Carriers.current == null && CallActivity.current == null) Process.killProcess(Process.myPid()) }
    }

    companion object {
        const val DECLINE = "decline"
    }
}

/** Keeps a call and its microphone while other apps are in front. */
class CallService : Service() {
    private var there = false

    /** Whoever binds hears of the call: see [CallLine]. */
    override fun onBind(intent: Intent?): IBinder = ears.binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        DEEDS[intent?.action]?.let {
            CallActivity.current?.act(it) ?: stopSelf()
            return START_NOT_STICKY
        }
        val camera = checkSelfPermission(android.Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        // Said again when the other one answers, maybe from below another app. Where that fails, the first one stands.
        runCatching {
            ServiceCompat.startForeground(
                this, ID, sign(this, intent?.getStringExtra("name").orEmpty(), intent?.getLongExtra("since", 0) ?: 0),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or if (camera) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0,
            )
            there = true
        }.onFailure { if (!there) stopSelf() }
        return START_NOT_STICKY
    }

    companion object {
        private const val ID = 8
        private const val CHANNEL = "call"
        const val END = "end"
        const val MUTE = "mute"
        const val CAMERA = "camera"

        /** The buttons outside the screen of the call: those of its notification and of its small window. */
        private val DEEDS = mapOf(END to CallDeed.END, MUTE to CallDeed.MUTE, CAMERA to CallDeed.CAMERA)

        /** [since] is when the other one came, or 0. */
        fun begin(context: Context, name: String, since: Long) {
            runCatching { context.startForegroundService(Intent(context, CallService::class.java).putExtra("name", name).putExtra("since", since)) }
        }

        private val ears = Ears()

        /** What [CallLine] shows. Null as soon as it is over, although the page may still be saying goodbye. */
        fun tell(running: Running?) = ears.tell(running)

        fun end(context: Context) {
            context.stopService(Intent(context, CallService::class.java))
        }

        internal fun asks(context: Context, what: String): Intent = Intent(context, CallService::class.java).setAction(what)

        fun isBusy(context: Context): Boolean = runCatching { NotificationManagerCompat.from(context).activeNotifications.any { it.id == ID && it.tag == null } }.getOrDefault(false)

        private fun sign(context: Context, name: String, since: Long): android.app.Notification {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Ongoing call", NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null); enableVibration(false); setShowBadge(false) },
            )
            val open = PendingIntent.getActivity(context, 4, Intent(context, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
            val end = PendingIntent.getService(context, 5, asks(context, END), PendingIntent.FLAG_IMMUTABLE)
            return NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.bell).setContentTitle(name).setContentText(if (since == 0L) "Calling…" else "Ongoing call")
                .setStyle(NotificationCompat.CallStyle.forOngoingCall(Person.Builder().setName(name.ifBlank { "Call" }).setImportant(true).build(), end)).setContentIntent(open).setOngoing(true)
                .setCategory(NotificationCompat.CATEGORY_CALL).setOnlyAlertOnce(true).setShowWhen(since != 0L).setUsesChronometer(since != 0L).apply { if (since != 0L) setWhen(since) }.build()
        }
    }
}
