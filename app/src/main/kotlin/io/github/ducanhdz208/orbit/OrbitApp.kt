package io.github.ducanhdz208.orbit

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import io.github.ducanhdz208.orbit.core.Messenger
import io.github.ducanhdz208.orbit.data.Accounts
import io.github.ducanhdz208.orbit.data.JsonStore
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

@Serializable
data class Settings(
    val look: Look = Look.DUSK, // only its accent is used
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
    val settings by lazy { JsonStore(File(filesDir, "settings.json"), Settings.serializer(), Settings(), scope) }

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
