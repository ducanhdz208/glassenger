package io.github.ducanhdz208.orbit.call

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/** Whether an incoming call may light up and fill a locked phone. Since Android 14 people may have to allow that themselves. */
object FullScreenCalls {
    fun allowed(context: Context): Boolean = Build.VERSION.SDK_INT < 34 || context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    fun overlayAllowed(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun askOverlay(context: Context) {
        val app = Uri.parse("package:${context.packageName}")
        val pages = listOf(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, app),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app),
        )
        for (page in pages) if (runCatching { context.startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    }

    /** Opens the phone's switch for it. */
    fun ask(context: Context) {
        val app = Uri.parse("package:${context.packageName}")
        val pages = listOf(
            Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT", app), // the same as Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, which needs Android 14
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
        )
        for (page in pages) if (runCatching { context.startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    }
}
