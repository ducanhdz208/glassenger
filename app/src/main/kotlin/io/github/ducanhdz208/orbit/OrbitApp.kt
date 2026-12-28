package io.github.ducanhdz208.orbit

import android.app.Application
import android.content.Context
import io.github.ducanhdz208.orbit.core.Messenger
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
data class Settings(val look: Look = Look.DUSK, val autoUpdate: Boolean = true)

/** Holds the few things that every screen shares. */
class OrbitApp : Application() {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val messenger: Messenger by lazy { makeMessenger(this, scope) }
    val updates by lazy { Updates(this, scope) }
    val settings by lazy { JsonStore(File(filesDir, "settings.json"), Settings.serializer(), Settings(), scope) }

    /** Whether somebody is looking at the app. */
    @Volatile
    var inView = false
        private set

    fun shown() {
        inView = true
        messenger.wake()
    }

    fun left() {
        inView = false
        messenger.rest()
        updates.whenLeft()
    }

    override fun onCreate() {
        super.onCreate()
        messenger // opens the database while the first picture is drawn
        scope.launch {
            settings.state.map { it.autoUpdate }.distinctUntilChanged().collect { UpdateJob.follow(this@OrbitApp, it) }
        }
    }
}

val Context.orbit: OrbitApp get() = applicationContext as OrbitApp
