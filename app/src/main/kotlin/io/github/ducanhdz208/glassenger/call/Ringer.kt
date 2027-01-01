package io.github.ducanhdz208.glassenger.call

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
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.ServiceCompat
import androidx.core.graphics.drawable.IconCompat
import io.github.ducanhdz208.glassenger.GlassengerApp
import io.github.ducanhdz208.glassenger.R
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Ring
import io.github.ducanhdz208.glassenger.notify.Bell
import io.github.ducanhdz208.glassenger.glassenger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What a call is about, as it goes from one process to the other. */
data class Callee(val account: String, val self: String, val peer: String, val name: String, val picture: String, val video: Boolean, val room: Room? = null) {
    fun into(intent: Intent): Intent = intent.putExtra("account", account).putExtra("self", self).putExtra("peer", peer).putExtra("name", name).putExtra("picture", picture).putExtra("video", video)
        .putExtra("room", room?.number).putExtra("servers", room?.servers)

    companion object {
        fun from(intent: Intent): Callee? = intent.getStringExtra("peer")?.let {
            Callee(
                intent.getStringExtra("account").orEmpty(), intent.getStringExtra("self").orEmpty(), it, intent.getStringExtra("name").orEmpty(),
                intent.getStringExtra("picture").orEmpty(), intent.getBooleanExtra("video", false), Room.of(intent.getStringExtra("room"), intent.getStringExtra("servers")),
            )
        }
    }
}

/** Rings when somebody calls. The engine hears it in the main process; the call itself has a process of its own. */
class Ringer(private val app: GlassengerApp) {
    private val manager = NotificationManagerCompat.from(app)
    private var ringing: Callee? = null
    private var patience: Job? = null
    private val sound = RingSound(app)
    private val hearsay = Hearsay()
    private val lines = ArrayList<Line>() // the last is of the one who rings, those before still tell somebody no
    private var count = 0
    private var talked = -TALKED // when a call of Glassenger was last over

    /** Whether the process of calls is still needed for somebody who rings. */
    val holds get() = ringing != null || lines.isNotEmpty()

    /** Holds the page of one ring, in the process of calls. */
    private inner class Line(val callee: Callee) : ServiceConnection {
        val number = "${++count}" // the same intent would not be handed to the service twice
        private var door: Messenger? = null
        var refuses = false
            private set

        fun begin() {
            if (runCatching { app.bindService(callee.into(Intent(app, RingService::class.java)).setAction(number), this, Context.BIND_AUTO_CREATE) }.getOrDefault(false)) lines += this
        }

        /** The page has to tell the caller, so the line is held a little longer. */
        fun refuse() {
            refuses = true
            say()
            app.scope.launch(Dispatchers.Main) {
                delay(REFUSING)
                drop()
            }
        }

        private fun say() {
            if (refuses) door?.runCatching { send(Message.obtain(null, RingService.DECLINE)) }
        }

        fun drop() {
            if (lines.remove(this)) runCatching { app.unbindService(this) }
        }

        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            door = Messenger(service)
            say()
        }

        override fun onServiceDisconnected(name: ComponentName) { door = null }
    }

    init {
        val system = app.getSystemService(NotificationManager::class.java)
        // The settings of a channel can't be changed later. The first one rang by itself, which some phones keep silent.
        val refused = system.getNotificationChannel("calls")?.importance == NotificationManager.IMPORTANCE_NONE
        system.deleteNotificationChannel("calls")
        val importance = if (refused) NotificationManager.IMPORTANCE_NONE else NotificationManager.IMPORTANCE_HIGH
        system.createNotificationChannel(
            NotificationChannel(RINGING, "Incoming calls", importance).apply {
                description = "Glassenger rings and vibrates by itself, with the ringtone of the phone"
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

    /** Follows the calls that go on here, so that a word about the end of one can be told from one about another. */
    fun follow() = app.scope.launch(Dispatchers.Main) {
        app.line.running.collect { call ->
            if (call == null) {
                if (ringing != null) return@collect
                hearsay.leaves(System.currentTimeMillis())
                talked = SystemClock.elapsedRealtime()
            } else if (!call.incoming) hearsay.calls(call.account, call.peer, call.asked)
        }
    }

    /** What the engine heard of a call. It says so on threads of its own. */
    fun told(account: String, what: String, about: String) {
        val word = Word.of(account, what, about) ?: return
        app.scope.launch(Dispatchers.Main) { told(word) }
    }

    private fun told(word: Word) {
        when (word.what) {
            Word.What.RINGS, Word.What.RINGS_VIDEO -> return heard(word)
            Word.What.MINE -> return hearsay.mine(word)
            else -> Unit
        }
        val call = app.line.running.value
        if (!hearsay.ends(word, talks = call != null && call.since > 0, System.currentTimeMillis())) return
        if (ringing != null) return over()
        app.note("Facebook says that the call is over" + if (word.what == Word.What.MISSED) ", nobody took it" else "")
        app.sendBroadcast(CallActivity.over(app, word.peer).putExtra(CallActivity.SURE, true).putExtra(CallActivity.MISSED, word.what == Word.What.MISSED))
    }

    private fun chatOf(word: Word): Chat = app.accounts.messenger(word.account).chats.value.orEmpty().firstOrNull { it.id == word.peer } ?: Chat(word.peer)

    private fun heard(word: Word) {
        val messenger = app.accounts.messenger(word.account)
        val chat = chatOf(word)
        val call = app.line.running.value
        val atHand = ringing?.let { it.account == word.account && it.peer == word.peer } == true || call != null && call.account == word.account && call.peer == word.peer
        val video = word.what == Word.What.RINGS_VIDEO
        when (Ring.of(chat.muted, chat.callsMuted, atHand, busy = ringing != null || call != null)) {
            Ring.Does.NOTHING -> return
            Ring.Does.MISSED -> return missed(word.account, chat, video)
            Ring.Does.WAITS -> {
                app.note("A ring was dropped: " + if (call != null) "a call goes on" else "somebody else rings")
                // A line on the screen of the call, without the name while the app lock is shut.
                if (call != null) app.sendBroadcast(CallActivity.second(app, if (app.lock.veils()) "" else chat.title))
                return missed(word.account, chat, video)
            }
            Ring.Does.RINGS -> Unit
        }
        val callee = Callee(word.account, messenger.me.value.id, word.peer, chat.title, chat.picture.ifEmpty { chat.spare }, word.what == Word.What.RINGS_VIDEO, word.room)
        ringing = callee
        hearsay.rings(word, System.currentTimeMillis())
        // It is heard at once. What is left of the last call goes away meanwhile.
        val quiet = app.getSystemService(NotificationManager::class.java).getNotificationChannel(RINGING)?.importance?.let { it < NotificationManager.IMPORTANCE_DEFAULT } == true
        val plan = sound.plan(alone = SystemClock.elapsedRealtime() - talked < TALKED)
        val how = if (quiet) "calls are kept quiet in the settings" else sound.begin(plan, PATIENCE)
        patience?.cancel()
        patience = app.scope.launch(Dispatchers.Main) {
            delay(PATIENCE)
            over()
        }
        app.scope.launch(Dispatchers.Main.immediate) {
            app.headStart.end()
            val ended = CallProcess.clear(app, callee.account) // waits only for what is left of a call of another account
            if (ringing !== callee) return@launch app.note("A ring ended before its line was free")
            fun screen() = CallActivity.intent(app, callee, incoming = true, answer = false).apply { if (ended) addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK) }
            val locked = app.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
            app.note("Somebody calls: $how, may be told: ${Bell.allowed(app)}, may fill the screen: ${FullScreenCalls.allowed(app)}, locked: $locked, in view: ${app.inView}")
            // The page needs seconds to open, so it does while it rings.
            Line(callee).begin()
            // Bring up the call screen on lock screen / from background (works when Display on lock screen & Background pop-ups are allowed on OEM phones).
            if (locked || !app.inView) {
                val power = app.getSystemService(PowerManager::class.java)
                if (power != null && !power.isInteractive) {
                    @Suppress("DEPRECATION")
                    runCatching {
                        power.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "glassenger:ring").acquire(3_000L)
                    }
                }
                runCatching { app.startActivity(screen()) }
            }
            // Somebody who allows no notifications still sees who calls while Glassenger is open.
            if (!Bell.allowed(app)) return@launch if (app.inView) app.startActivity(screen()) else Unit
            show(callee, null, plan)
            val face = app.bell.picture(callee.picture) ?: return@launch // can take seconds
            if (ringing === callee) show(callee, face, plan)
        }
    }

    private fun missed(account: String, chat: Chat, video: Boolean) {
        app.scope.launch { app.bell.missed(account, chat, video) }
    }

    /** Still rings, but is not heard any more. */
    internal fun hush() = sound.end()

    /** The caller has given up, or somebody answered elsewhere. */
    private fun over() {
        val was = ringing ?: return
        silence()
        app.headStart.rang(was, missed = true)
        app.sendBroadcast(CallActivity.over(app, was.peer))
        hangUp()
    }

    /** The page of the ring has taken its question back. */
    internal fun lapsed(peer: String) {
        if (ringing?.peer == peer) over()
    }

    /** A screen that rings wants to know whether it still should: it may have missed the end. */
    internal fun asked(peer: String) {
        if (ringing?.peer != peer) app.sendBroadcast(CallActivity.over(app, peer))
    }

    /** A call screen began a call. It holds the line itself, whether it answered or called somebody else. */
    internal fun answered(incoming: Boolean) {
        if (incoming) ringing?.let { app.headStart.rang(it, missed = false) }
        silence(answered = incoming)
        hangUp()
        app.headStart.end()
    }

    /** Facebook tells of every call that it hears of. Of this one only the phone knows. */
    internal fun failed(call: Intent) {
        val callee = Callee.from(call) ?: return
        app.scope.launch { app.accounts.messenger(callee.account).callFailed(callee.peer, callee.video, call.getLongExtra("at", System.currentTimeMillis())) }
    }

    internal fun declined() {
        val was = ringing ?: return
        silence()
        app.sendBroadcast(CallActivity.over(app, was.peer))
        lines.lastOrNull()?.refuse()
    }

    /** The caller who rang on the line of this [number] knows. */
    internal fun refused(number: String) = lines.filter { it.number == number }.forEach { it.drop() }

    private fun silence(answered: Boolean = false) {
        if (ringing != null && !answered) hearsay.leaves(System.currentTimeMillis())
        ringing = null
        patience?.cancel()
        sound.end()
        manager.cancel(ID)
    }

    private fun hangUp() = lines.filter { !it.refuses }.forEach { it.drop() }

    private fun show(callee: Callee, face: Bitmap?, plan: Ringing) {
        if (app.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(app, 1, CallActivity.intent(app, callee, incoming = true, answer = false), FLAGS)
        val answer = PendingIntent.getActivity(app, 2, CallActivity.intent(app, callee, incoming = true, answer = true), FLAGS)
        val decline = PendingIntent.getBroadcast(app, 3, Intent(app, CallReceiver::class.java).setAction(CallReceiver.DECLINED), FLAGS)
        val person = Person.Builder().setName(callee.name).setImportant(true).apply { face?.let { setIcon(IconCompat.createWithBitmap(it)) } }.build()
        val channel = if (plan.system) DISTURBING else RINGING
        // Where the lock screen is told to hide what notifications say, it shows this one: without name and face, and still to be answered.
        val unnamed = NotificationCompat.Builder(app, channel).setSmallIcon(R.drawable.bell).setContentTitle(if (callee.video) "Incoming video call" else "Incoming voice call")
            .setCategory(NotificationCompat.CATEGORY_CALL).setContentIntent(open).addAction(0, "Decline", decline).addAction(0, "Answer", answer).build()
        val notice = NotificationCompat.Builder(app, channel).setSmallIcon(R.drawable.bell).setContentTitle(callee.name).setContentText(if (callee.video) "Video call" else "Voice call")
            .setStyle(NotificationCompat.CallStyle.forIncomingCall(person, decline, answer).setIsVideo(callee.video)).setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX).setContentIntent(open).setFullScreenIntent(open, true).setOngoing(true).setOnlyAlertOnce(true).setTimeoutAfter(PATIENCE + 3_000)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(unnamed).build()
        if (plan.system) notice.flags = notice.flags or android.app.Notification.FLAG_INSISTENT
        runCatching { manager.notify(ID, notice) }.onFailure { app.note("The ring could not be shown: ${it.javaClass.simpleName}") }
    }

    companion object {
        const val RINGING = "ringing"
        private const val DISTURBING = "ringing in do not disturb"
        private const val PATIENCE = 55_000L
        private const val REFUSING = 28_000L
        private const val TALKED = 3_000L // for so long after a call the phone may still be set for talking
        private const val ID = 7
        private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    }
}

/** What the call screen and the buttons of the ring tell the main process. */
class CallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = when (intent.action) {
        ANSWERED -> context.glassenger.ringer.answered(intent.getBooleanExtra("incoming", false))
        DECLINED -> context.glassenger.ringer.declined()
        REFUSED -> context.glassenger.ringer.refused(intent.getStringExtra("ring").orEmpty())
        HUSH -> context.glassenger.ringer.hush()
        ASK -> context.glassenger.ringer.asked(intent.getStringExtra("peer").orEmpty())
        LAPSED -> context.glassenger.ringer.lapsed(intent.getStringExtra("peer").orEmpty())
        FAILED -> context.glassenger.ringer.failed(intent)
        DONE -> CallProcess.done(context, intent.getIntExtra("process", 0))
        NOTE -> context.glassenger.note("Call: " + intent.getStringExtra("words").orEmpty())
        else -> Unit
    }

    companion object {
        const val DECLINED = "declined"
        private const val ANSWERED = "answered"
        private const val HUSH = "hush"
        private const val ASK = "ask"
        private const val REFUSED = "refused"
        private const val LAPSED = "lapsed"
        private const val FAILED = "failed"
        private const val DONE = "done"
        private const val NOTE = "note"

        /** Such a word goes first: it must not wait behind what matters less. */
        private fun tell(context: Context, what: String, fill: Intent.() -> Unit = {}) =
            context.sendBroadcast(Intent(context, CallReceiver::class.java).setAction(what).addFlags(Intent.FLAG_RECEIVER_FOREGROUND).apply(fill))

        fun answered(context: Context, incoming: Boolean) = tell(context, ANSWERED) { putExtra("incoming", incoming) }
        fun declined(context: Context) = tell(context, DECLINED)
        fun hush(context: Context) = tell(context, HUSH)
        fun ask(context: Context, peer: String) = tell(context, ASK) { putExtra("peer", peer) }
        fun refused(context: Context, ring: String) = tell(context, REFUSED) { putExtra("ring", ring) }
        fun lapsed(context: Context, peer: String) = tell(context, LAPSED) { putExtra("peer", peer) }

        /** A call of one's own, begun at [at], never got as far as Facebook. */
        fun failed(context: Context, callee: Callee, at: Long) = tell(context, FAILED) { callee.into(this).putExtra("at", at) }

        /** The process of calls has nothing left to do. */
        fun done(context: Context) = tell(context, DONE) { putExtra("process", Process.myPid()) }

        /** The process of a call has no log of its own. Never a name, a number or an address with one in it. */
        fun note(context: Context, words: String) = context.sendBroadcast(Intent(context, CallReceiver::class.java).setAction(NOTE).putExtra("words", words))
    }
}

/** Holds the page in the process of calls while it rings: one line for each ring, by the action of its intent. */
class RingService : Service() {
    private val lines = HashMap<String, CallCarrier>()

    override fun onBind(intent: Intent): IBinder {
        val ring = intent.action.orEmpty()
        val line = Callee.from(intent)?.let { Carriers.open(this, it.account, it.self, it.peer, incoming = true, it.video, it.room) }?.also { lines[ring] = it }
        return Messenger(Handler(Looper.getMainLooper()) { asks ->
            if (asks.what == DECLINE) when {
                line == null -> CallReceiver.refused(applicationContext, ring)
                line !== Carriers.current || !Carriers.taken -> line.refuse { CallReceiver.refused(applicationContext, ring) }
            }
            true
        }).binder
    }

    /** Nobody answered. Where the call screen has the page, it goes with that. */
    override fun onUnbind(intent: Intent): Boolean {
        lines.remove(intent.action)?.let { if (it !== Carriers.current || !Carriers.taken) Carriers.drop(it) }
        Carriers.leave(this)
        return false
    }

    companion object {
        const val DECLINE = 1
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
        if (--asked <= 0 && ends) stopSelf()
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

        private var asked = 0 // how often it was asked to begin, and has not yet
        private var ends = false

        /** [since] is when the other one came, or 0. */
        fun begin(context: Context, name: String, since: Long) {
            ends = false
            if (runCatching { context.startForegroundService(Intent(context, CallService::class.java).putExtra("name", name).putExtra("since", since)) }.isSuccess) asked++
        }

        private val ears = Ears()

        /** What [CallLine] shows. Null as soon as it is over, although the page may still be saying goodbye. */
        fun tell(running: Running?) = ears.tell(running)

        /** Android ends an app whose service is stopped before it has shown its sign. Such a one goes right after that. */
        fun end(context: Context) {
            if (asked > 0) ends = true else context.stopService(Intent(context, CallService::class.java))
        }

        internal fun asks(context: Context, what: String): Intent = Intent(context, CallService::class.java).setAction(what)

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
