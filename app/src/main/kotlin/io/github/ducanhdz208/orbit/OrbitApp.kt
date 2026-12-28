package io.github.ducanhdz208.orbit

import android.app.Activity
import android.app.Application
import android.app.UiModeManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import io.github.ducanhdz208.orbit.core.Messenger
import io.github.ducanhdz208.orbit.data.Accounts
import io.github.ducanhdz208.orbit.data.JsonStore
import io.github.ducanhdz208.orbit.data.Looks
import io.github.ducanhdz208.orbit.ui.theme.Look
import io.github.ducanhdz208.orbit.update.UpdateJob
import io.github.ducanhdz208.orbit.update.Updates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
    val pinLater: Set<String> = emptySet(), // the accounts whose reminder in the chat list was put away
)

/** Holds the few things that every screen shares. */
class OrbitApp : Application() {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val accounts by lazy { Accounts(this, scope) }

    /** The one of the account that is shown. */
    val messenger: Messenger get() = accounts.seat.value.messenger
    val updates by lazy { Updates(this, scope) }
    val looks by lazy { Looks(this, scope) }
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

    private val notes = ArrayDeque<String>()

    /** Remembers a technical line for the log that can be copied. Never put names, messages or whole addresses in it. */
    fun note(line: String) = synchronized(notes) {
        notes += "${LocalTime.now().withNano(0)} $line"
        while (notes.size > 60) notes.removeFirst()
    }

    fun technicalLog(): String {
        val app = "Orbit ${BuildConfig.VERSION_NAME}, ${Build.MANUFACTURER}, Android ${Build.VERSION.RELEASE}, accounts: ${accounts.book.value.list.size}"
        val link = messenger.link.value
        val state = "${link.state} ${link.detail}, encrypted ${link.encrypted} ${link.trouble}, history ${link.history}"
        return listOf(app, state, synchronized(notes) { notes.joinToString("\n") }, messenger.journal()).filter { it.isNotBlank() }.joinToString("\n")
    }

    /** Whether somebody is looking at the app. */
    @Volatile
    var inView = false
        private set

    /** Counts the pages of the app, so that going to the login page does not pass for leaving. */
    private val visitors = object : ActivityLifecycleCallbacks {
        private var pages = 0

        override fun onActivityStarted(activity: Activity) {
            if (pages++ > 0 || inView) return
            inView = true
            accounts.inView = true
        }

        override fun onActivityStopped(activity: Activity) {
            if (--pages > 0 || activity.isChangingConfigurations) return
            inView = false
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
        registerActivityLifecycleCallbacks(visitors)
        accounts // opens the database while the first picture is drawn
        scope.launch {
            settings.state.map { it.autoUpdate }.distinctUntilChanged().collect { UpdateJob.follow(this@OrbitApp, it) }
        }
    }
}

val Context.orbit: OrbitApp get() = applicationContext as OrbitApp
