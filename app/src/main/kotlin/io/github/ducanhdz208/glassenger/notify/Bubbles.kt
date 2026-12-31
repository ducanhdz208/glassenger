package io.github.ducanhdz208.glassenger.notify

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.provider.Settings

/** How the phone stands to bubbles. */
object Bubbles {
    /** Whether the phone lets chats of Glassenger float. It has a switch for all apps and one for each. */
    fun allowed(context: Context): Boolean = context.getSystemService(NotificationManager::class.java)
        .let { it.areBubblesEnabled() && it.bubblePreference != NotificationManager.BUBBLE_PREFERENCE_NONE }

    /** Opens the page where they are switched on. False on a phone that has none, where the page about Glassenger's notifications opens instead. */
    fun settings(context: Context): Boolean {
        fun open(page: String) = runCatching { context.startActivity(Intent(page).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }.isSuccess
        if (open(Settings.ACTION_APP_NOTIFICATION_BUBBLE_SETTINGS)) return true
        open(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        return false
    }
}
