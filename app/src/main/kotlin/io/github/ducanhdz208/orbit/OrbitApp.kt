package io.github.ducanhdz208.orbit

import io.github.ducanhdz208.orbit.call.Ringer
import io.github.ducanhdz208.orbit.call.CallBrowser
import io.github.ducanhdz208.orbit.call.CallLine
import coil3.SingletonImageLoader
import coil3.ImageLoader
import coil3.gif.AnimatedImageDecoder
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
import io.github.ducanhdz208.orbit.core.Messenger
import io.github.ducanhdz208.orbit.core.SkinTone
import io.github.ducanhdz208.orbit.core.Tell
import io.github.ducanhdz208.orbit.data.Accounts
import io.github.ducanhdz208.orbit.data.JsonStore
import io.github.ducanhdz208.orbit.data.Looks
import io.github.ducanhdz208.orbit.notify.Bell
import io.github.ducanhdz208.orbit.notify.Stay
import io.github.ducanhdz208.orbit.ui.media.Voices
import io.github.ducanhdz208.orbit.ui.theme.Look
import io.github.ducanhdz208.orbit.update.UpdateJob
import io.github.ducanhdz208.orbit.update.Updates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.io.File
import java.time.LocalTime

/** Whether Orbit is light or dark, or goes with the phone. */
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
)

data class Wanted(val account: String, val chat: String)

/** Holds the few things that every screen shares. */
class OrbitApp : Application() {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val accounts by lazy { Accounts(this, scope) }

    /** The one of the account that is shown. */
    val messenger: Messenger get() = accounts.seat.value.messenger
    val updates by lazy { Updates(this, scope) }
    val bell by lazy { Bell(this) }
    val ringer by lazy { Ringer(this) }
    val line by lazy { CallLine(this) }
    val looks by lazy { Looks(this, scope) }
    val voices by lazy { Voices(this) }
    val settings by lazy { JsonStore(File(filesDir, "settings.json"), Settings.serializer(), Settings(), scope) }

    /** Android keeps this and starts the app with it, so that nothing flashes in the wrong colour. */
    fun setLight(light: Light) {
        settings.update { it.copy(light = light) }
        getSystemService(UiModeManager::class.java)?.setApplicationNightMode(
            when (light) {
                Light.PHONE -> UiModeManager.MODE_NIGHT_AUTO
                Light.LIGHT -> UiModeManager.MODE_NIGHT_NO
                Light.DARK -> UiModeManager.MODE_NIGHT_YES
            },
        )
    }

    /** What could not be shared, so that nobody has to write it again. */
    val unshared = HashMap<String, String>()

    /** Works on while the person goes on, and tells how it went. */
    fun shareNote(text: String, audience: String) {
        val key = accounts.seat.value.key
        scope.launch(Dispatchers.Main) {
            val problem = messenger.setNote(text, audience)
            if (problem == null) unshared.remove(key) else if (text.isNotEmpty()) unshared[key] = text
            Toast.makeText(this@OrbitApp, problem ?: if (text.isEmpty()) "Note deleted" else "Note shared", Toast.LENGTH_SHORT).show()
        }
    }

    fun answerNote(person: String, text: String, reaction: Boolean) {
        scope.launch(Dispatchers.Main) {
            val problem = messenger.answerNote(person, text, reaction)
            Toast.makeText(this@OrbitApp, problem ?: if (reaction) "Sent $text" else "Reply sent", Toast.LENGTH_SHORT).show()
        }
    }

    fun setNickname(chat: String, person: String, name: String) {
        scope.launch(Dispatchers.Main) { messenger.nickname(chat, person, name)?.let { Toast.makeText(this@OrbitApp, it, Toast.LENGTH_SHORT).show() } }
    }

    /** Why Android ended Orbit the last times. */
    private fun endings(): String = getSystemService(ActivityManager::class.java)?.getHistoricalProcessExitReasons(null, 0, 5).orEmpty().joinToString("; ") {
        val at = Instant.ofEpochMilli(it.timestamp).atZone(ZoneId.systemDefault())
        "${at.toLocalDate().dayOfMonth}. ${at.toLocalTime().withNano(0)} reason ${it.reason}.${it.status} importance ${it.importance}"
    }

    fun setActive(on: Boolean) {
        settings.update { it.copy(active = on) }
        accounts.visible = on
    }

    fun setNotify(on: Boolean) {
        settings.update { it.copy(notify = on) }
        if (on) bell.begin() else bell.end()
        accounts.staying = on
        Stay.follow(this, on)
    }

    private val notes = ArrayDeque<String>()

    /** Remembers a technical line for the log that can be copied. Never put names, messages or whole addresses in it. */
    fun note(line: String) = synchronized(notes) {
        notes += "${LocalTime.now().withNano(0)} $line"
        while (notes.size > 60) notes.removeFirst()
        if (BuildConfig.DEBUG || BuildConfig.APPLICATION_ID.endsWith(".demo")) android.util.Log.i("Orbit", line)
    }

    fun technicalLog(): String {
        val app = "Orbit ${BuildConfig.VERSION_NAME}, ${Build.MANUFACTURER}, Android ${Build.VERSION.RELEASE}, accounts: ${accounts.book.value.list.size}"
        val link = messenger.link.value
        val state = "${link.state} ${link.detail}, notifications ${settings.value.notify} ${Bell.allowed(this)} ${Stay.mayStay(this)} (${Stay.report()}; ${bell.report()}), active ${settings.value.active}, encrypted ${link.encrypted} ${link.trouble}, history ${link.history}"
        return listOf(app, state, "ended: ${endings()}", synchronized(notes) { notes.joinToString("\n") }, messenger.journal()).filter { it.isNotBlank() }.joinToString("\n")
    }

    /** Whether somebody is looking at the app. */
    val looking = MutableStateFlow(false)
    var inView by looking::value
        private set

    /** The chat that a notification was tapped for, until it is open. */
    val wanted = MutableStateFlow<Wanted?>(null)

    /** Counts the pages of the app, so that going to the login page does not pass for leaving. */
    private val visitors = object : ActivityLifecycleCallbacks {
        private var pages = 0

        override fun onActivityStarted(activity: Activity) {
            if (pages++ > 0 || inView) return
            inView = true
            accounts.inView = true
            if (settings.value.notify) Stay.follow(this@OrbitApp, true)
        }

        override fun onActivityStopped(activity: Activity) {
            if (--pages > 0 || activity.isChangingConfigurations) return
            inView = false
            voices.pause()
            accounts.inView = false
            updates.whenLeft()
        }

        override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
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
        SingletonImageLoader.setSafe { ImageLoader.Builder(it).components { add(AnimatedImageDecoder.Factory()) }.build() }
        ringer
        line
        registerActivityLifecycleCallbacks(visitors)
        accounts.staying = settings.value.notify
        if (settings.value.notify) Stay.follow(this, true)
        accounts // opens the database while the first picture is drawn
        scope.launch { bell.run() }
        scope.launch {
            settings.state.map { it.autoUpdate }.distinctUntilChanged().collect { UpdateJob.follow(this@OrbitApp, it) }
        }
    }
}

val Context.orbit: OrbitApp get() = applicationContext as OrbitApp
