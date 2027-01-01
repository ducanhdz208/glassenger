package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.call.Ringer
import io.github.ducanhdz208.glassenger.call.CallBrowser
import io.github.ducanhdz208.glassenger.call.CallLine
import io.github.ducanhdz208.glassenger.call.HeadStart
import coil3.SingletonImageLoader
import coil3.ImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.memory.MemoryCache
import java.time.ZoneId
import java.time.Instant
import android.widget.Toast
import android.app.ActivityManager
import android.app.Activity
import android.app.Application
import android.app.UiModeManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import io.github.ducanhdz208.glassenger.core.Front
import io.github.ducanhdz208.glassenger.core.Messenger
import io.github.ducanhdz208.glassenger.core.OwnSettings
import io.github.ducanhdz208.glassenger.core.SkinTone
import io.github.ducanhdz208.glassenger.core.Tell
import io.github.ducanhdz208.glassenger.data.Accounts
import io.github.ducanhdz208.glassenger.data.JsonStore
import io.github.ducanhdz208.glassenger.data.Looks
import io.github.ducanhdz208.glassenger.notify.Bell
import io.github.ducanhdz208.glassenger.notify.Stay
import io.github.ducanhdz208.glassenger.share.Incoming
import io.github.ducanhdz208.glassenger.share.followTargets
import io.github.ducanhdz208.glassenger.ui.AppLock
import androidx.core.app.ActivityCompat
import io.github.ducanhdz208.glassenger.ui.media.KeptStickers
import io.github.ducanhdz208.glassenger.ui.media.Voices
import io.github.ducanhdz208.glassenger.ui.parts.Frames
import io.github.ducanhdz208.glassenger.ui.theme.Look
import io.github.ducanhdz208.glassenger.update.UpdateJob
import io.github.ducanhdz208.glassenger.update.Updates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.io.File
import java.time.LocalTime
import android.os.PowerManager
import kotlinx.coroutines.CoroutineExceptionHandler
import io.github.ducanhdz208.glassenger.ui.Leaving
import io.github.ducanhdz208.glassenger.ui.Prepared
import io.github.ducanhdz208.glassenger.ui.forgetTyped
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** Whether Glassenger is light or dark, or goes with the phone. */
@Serializable
enum class Light { PHONE, LIGHT, DARK }

@Serializable
data class Settings(
    val look: Look = Look.DUSK, // only its accent is used
    val light: Light = Light.PHONE,
    val autoUpdate: Boolean = true,
    val notify: Boolean = false,
    val tell: Tell = Tell(),
    val active: Boolean = true, // seen by others as active, and sees them
    val skinTone: SkinTone = SkinTone.LIGHT,
    val pinLater: Set<String> = emptySet(), // the accounts whose reminder in the chat list was put away
    val photosAsked: Boolean = false, // once more for all of them, after only some were chosen
    val recentEmoji: List<String> = emptyList(), // the latest first
    val quick: List<String> = emptyList(), // the six reactions that are offered first, where they are not the usual ones
    val lock: Boolean = false, // asks for the fingerprint, the face or the PIN of the phone
    val lockAfter: Int = 1, // minutes out of sight
    val receipts: Boolean = true, // others learn that a message was read
    val own: Map<String, OwnSettings> = emptyMap(), // what single accounts do differently, see core/OwnSettings.kt
)

data class Wanted(val account: String, val chat: String)

/** One message of a chat that somebody wants to see. */
data class Sought(val chat: String, val message: String)

/** Holds the few things that every screen shares. */
class GlassengerApp : Application() {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e ->
        // One thing that went wrong in the background is no reason to close the whole app.
        android.util.Log.e("Glassenger", "Something in the background failed", e)
        note("Something in the background failed: ${e.javaClass.simpleName} at ${e.stackTrace.firstOrNull { "glassenger" in it.className }?.run { "$fileName:$lineNumber" }}")
    })
    val accounts by lazy { Accounts(this, scope) }

    /** The one of the account that is shown. */
    val messenger: Messenger get() = accounts.seat.value.messenger
    val updates by lazy { Updates(this, scope) }
    val bell by lazy { Bell(this) }
    val ringer by lazy { Ringer(this) }
    val line by lazy { CallLine(this) }
    val headStart by lazy { HeadStart(this) }
    val looks by lazy { Looks(this, scope) }
    val voices by lazy { Voices(this) }
    val lock by lazy { AppLock(this) }
    val settings by lazy { JsonStore(File(filesDir, "settings.json"), Settings.serializer(), Settings(), scope) }

    /** Glassenger changes at once. Android needs a while and draws everything anew, so it is told by [tellLight] when nothing moves any more. */
    fun setLight(light: Light) = settings.update { it.copy(light = light) }

    /** Android keeps this and starts the app with it, so that nothing flashes in the wrong colour. */
    fun tellLight(light: Light) {
        getSystemService(UiModeManager::class.java)?.setApplicationNightMode(
            when (light) {
                Light.PHONE -> UiModeManager.MODE_NIGHT_AUTO
                Light.LIGHT -> UiModeManager.MODE_NIGHT_NO
                Light.DARK -> UiModeManager.MODE_NIGHT_YES
            },
        )
    }

    val leaving = MutableStateFlow<List<Leaving>>(emptyList())
    val prepared by lazy { Prepared(this) }

    /** Words that were not sent yet, by account and chat. */
    val drafts by lazy { JsonStore(File(filesDir, "drafts.json"), MapSerializer(String.serializer(), String.serializer()), emptyMap(), scope) }

    fun keepDraft(key: String, words: String) {
        if (drafts.value[key].orEmpty() != words) drafts.update { if (words.isBlank()) it - key else it + (key to words) }
    }

    /** Copies that were made for sending, taking pictures or opening files, and are of no use any more. */
    private fun tidy() = sweep(System.currentTimeMillis() - 24 * 60 * 60_000L)

    /** Deletes those of the copies that are from before [old], but for the [kept] ones. */
    private fun sweep(old: Long, kept: Set<String> = emptySet()) {
        val ours = listOf("cam-", "syscam-", "glassenger-camera-", "outgoing-", "media-", "poster-", "voice-", "group-")
        val files = cacheDir.listFiles().orEmpty().filter { file -> file.isFile && ours.any(file.name::startsWith) } +
            listOf("camera", "shared").flatMap { File(cacheDir, it).listFiles().orEmpty().asList() }
        for (file in files) if (file.lastModified() < old && file.path !in kept) file.deleteRecursively() // those in shared have a folder each
    }

    /** What was kept here about an account that has logged out goes. The next login may be given its name again. */
    suspend fun forget(account: String) {
        // Pictures that somebody still wants to send from another account stay.
        val kept = withContext(Dispatchers.Main) {
            voices.pause()
            unshared.remove(account)
            if (wanted.value?.account == account) wanted.value = null
            if (asked.value == account) asked.value = null
            sought.value = null
            forgetTyped(this@GlassengerApp, account)
        }
        looks.forget(account)
        drafts.update { all -> all.filterKeys { !it.startsWith("$account/") } }
        settings.update { it.copy(pinLater = it.pinLater - account, own = it.own - account) }
        // Who was called, see HeadStart.
        val called = getSharedPreferences("called", Context.MODE_PRIVATE)
        called.edit().apply { called.all.keys.filter { it.startsWith("$account/") }.forEach(::remove) }.apply()
        bell.forget(account, accounts.book.value.list.filter { it.me.id.isNotEmpty() }.map { it.key })
        withContext(Dispatchers.IO) {
            File(filesDir, "ringback").delete() // the sound of Facebook's page, see Tones
            KeptStickers.forget(this@GlassengerApp, account)
            sweep(Long.MAX_VALUE, kept)
            // Pictures of people and from chats, those of other accounts too. Those are fetched again.
            SingletonImageLoader.get(this@GlassengerApp).run {
                memoryCache?.clear()
                diskCache?.clear()
            }
        }
    }

    /** What could not be shared, so that nobody has to write it again. */
    val unshared = HashMap<String, String>()

    /** Works on while the person goes on, and tells how it went. */
    fun shareNote(text: String, audience: String) {
        val key = accounts.seat.value.key
        scope.launch(Dispatchers.Main) {
            val problem = messenger.setNote(text, audience)
            if (problem == null) unshared.remove(key) else if (text.isNotEmpty()) unshared[key] = text
            Toast.makeText(this@GlassengerApp, problem ?: if (text.isEmpty()) "Note deleted" else "Note shared", Toast.LENGTH_SHORT).show()
        }
    }

    fun answerNote(person: String, text: String, reaction: Boolean) {
        scope.launch(Dispatchers.Main) {
            val problem = messenger.answerNote(person, text, reaction)
            Toast.makeText(this@GlassengerApp, problem ?: if (reaction) "Sent $text" else "Reply sent", Toast.LENGTH_SHORT).show()
        }
    }

    fun setNickname(chat: String, person: String, name: String) {
        scope.launch(Dispatchers.Main) { messenger.nickname(chat, person, name)?.let { Toast.makeText(this@GlassengerApp, it, Toast.LENGTH_SHORT).show() } }
    }

    /** Why Android ended Glassenger the last times. */
    private fun endings(): String = getSystemService(ActivityManager::class.java)?.getHistoricalProcessExitReasons(null, 0, 5).orEmpty().joinToString("; ") {
        val at = Instant.ofEpochMilli(it.timestamp).atZone(ZoneId.systemDefault())
        "${at.toLocalDate().dayOfMonth}. ${at.toLocalTime().withNano(0)} reason ${it.reason}.${it.status} importance ${it.importance}"
    }

    fun setActive(on: Boolean) = settings.update { it.copy(active = on) }

    fun setReceipts(on: Boolean) = settings.update { it.copy(receipts = on) }

    fun setNotify(on: Boolean) {
        if (on) bell.begin()
        settings.update { it.copy(notify = on) }
    }

    /** Puts into effect what each account is to do. The common settings and those of one account may be changed anywhere. */
    private suspend fun obey() = settings.state.map { listOf(it.active, it.receipts, it.notify, it.own) }.distinctUntilChanged().drop(1).collect {
        accounts.obey()
        bell.end()
        Stay.follow(this, accounts.staying)
    }

    private val notes = ArrayDeque<String>()

    /** Remembers a technical line for the log that can be copied. Never put names, messages or whole addresses in it. */
    fun note(line: String) = synchronized(notes) {
        notes += "${LocalTime.now().withNano(0)} $line"
        while (notes.size > 60) notes.removeFirst()
        if (BuildConfig.DEBUG || BuildConfig.APPLICATION_ID.endsWith(".demo")) android.util.Log.i("Glassenger", line)
    }

    fun technicalLog(): String {
        val app = "Glassenger ${BuildConfig.VERSION_NAME}, ${Build.MANUFACTURER}, Android ${Build.VERSION.RELEASE}, accounts: ${accounts.book.value.list.size}"
        val link = messenger.link.value
        val state = "${link.state} ${link.detail}, notifications ${settings.value.notify} ${Bell.allowed(this)} ${Stay.mayStay(this)} (${Stay.report()}; ${bell.report()}), active ${settings.value.active}, encrypted ${link.encrypted} ${link.trouble}, history ${link.history}"
        return listOf(app, state, Frames.report(), "ended: ${endings()}", synchronized(notes) { notes.joinToString("\n") }, messenger.journal()).filter { it.isNotBlank() }.joinToString("\n")
    }

    private val upright by lazy { getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "glassenger:news").apply { setReferenceCounted(false) } }

    /** News came in while the phone slept. It may fall asleep again before they are read and announced, and then they would come with the next tap. */
    fun stayUp(long: Long = 8_000) {
        if (accounts.staying && !inView) runCatching { upright.acquire(long) }
    }

    /** Whether somebody is looking at the app. */
    val looking = MutableStateFlow(false)
    var inView by looking::value
        private set

    /** Whether a page of the app is on the screen, and not only a bubble. */
    val paged = MutableStateFlow(false)

    /** The chats whose bubbles are expanded. */
    val floating = MutableStateFlow(emptySet<Wanted>())

    /** What is in front of the person, see [Front]. Bubbles go by "account/chat". */
    val front = MutableStateFlow(Front())

    /** An account that something from outside asks for. It is shown once the app lock has let somebody in. */
    val asked = MutableStateFlow<String?>(null)

    /** The chat that a notification was tapped for, until it is open. */
    val wanted = MutableStateFlow<Wanted?>(null)

    /** What another app has shared, until it is sent or put away. */
    val incoming = MutableStateFlow<Incoming?>(null)

    /** The message that a search has found, until its chat shows it. */
    val sought = MutableStateFlow<Sought?>(null)

    /** Counts the pages of the app, so that going to the login page does not pass for leaving. */
    private val visitors = object : ActivityLifecycleCallbacks {
        private var pages = 0
        private var own = 0 // those of the pages that are no bubbles

        override fun onActivityStarted(activity: Activity) {
            // The pages show the account that the person chose, whatever a bubble has shown meanwhile.
            if (activity !is BubbleActivity) accounts.giveBack()
            if (activity is BubbleActivity) activity.chat?.let { floating.value += it }
            else if (own++ == 0) paged.value = true
            if (pages++ > 0 || inView) return
            lock.back() // before anything is drawn
            inView = true
            accounts.inView = true
            if (accounts.staying) Stay.follow(this@GlassengerApp, true)
        }

        override fun onActivityStopped(activity: Activity) {
            if (activity is BubbleActivity) activity.chat?.takeIf { !activity.isChangingConfigurations }?.let { floating.value -= it }
            else if (--own == 0 && !activity.isChangingConfigurations) paged.value = false
            if (--pages > 0 || activity.isChangingConfigurations) return
            lock.left()
            inView = false
            voices.pause()
            accounts.inView = false
            updates.whenLeft()
        }

        override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
        override fun onActivityResumed(activity: Activity) {
            if (activity !is BubbleActivity) front.value = front.value.came()
            else activity.chat?.let { front.value = front.value.came("${it.account}/${it.chat}") }
        }

        override fun onActivityPaused(activity: Activity) {
            if (activity !is BubbleActivity) front.value = front.value.left()
            else activity.chat?.let { front.value = front.value.left("${it.account}/${it.chat}") }
        }

        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    override fun onCreate() {
        super.onCreate()
        if (CallBrowser.isHere()) {
            // The process of a call: no engine, no connection, and nothing written where the other process writes.
            SingletonImageLoader.setSafe { ImageLoader.Builder(it).diskCache(null).build() }
            return
        }
        SingletonImageLoader.setSafe {
            ImageLoader.Builder(it)
                .memoryCache { MemoryCache.Builder().maxSizePercent(it, 0.30).build() }
                .components { add(AnimatedImageDecoder.Factory()) }
                .build()
        }
        ringer.follow()
        registerActivityLifecycleCallbacks(visitors)
        ActivityCompat.setPermissionCompatDelegate(lock)
        lock.watch()
        if (accounts.staying) Stay.follow(this, true) // which also opens the database while the first picture is drawn
        scope.launch(Dispatchers.Main) { obey() }
        scope.launch { bell.run() }
        scope.launch { followTargets(this@GlassengerApp) }
        scope.launch(Dispatchers.IO) { tidy() }
        scope.launch {
            settings.state.map { it.autoUpdate }.distinctUntilChanged().collect { UpdateJob.follow(this@GlassengerApp, it) }
        }
    }
}

val Context.glassenger: GlassengerApp get() = applicationContext as GlassengerApp
