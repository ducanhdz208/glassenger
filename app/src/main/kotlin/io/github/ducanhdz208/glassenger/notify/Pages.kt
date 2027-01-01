package io.github.ducanhdz208.glassenger.notify

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import io.github.ducanhdz208.glassenger.core.Maker
import io.github.ducanhdz208.glassenger.core.Phone
import io.github.ducanhdz208.glassenger.core.Setup
import io.github.ducanhdz208.glassenger.core.Step
import io.github.ducanhdz208.glassenger.glassenger

/** Opens the page of the phone's settings on which something can be switched on. */
object Pages {

    fun open(context: Context, step: Step, phone: Phone) {
        val name = context.packageName
        val about = Uri.parse("package:$name")
        val app = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, name)
        val ways = when (step) {
            Step.ALLOWED -> listOf(app)
            Step.STAYING -> {
                @SuppressLint("BatteryLife") // there is no server that could wake the phone instead
                val ask = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, about)
                listOf(ask, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
            // Where Android's own category is wrong, straight to it. The switches of a maker stand on the page of the whole app.
            Step.SEEN -> listOf(app).let { if (Setup.off(phone).isEmpty() && phone.maker.switches.isNotEmpty()) it else listOf(category(name)) + it }
            Step.AUTOSTART -> phone.maker.autostart.map { (owner, page) -> Intent().setComponent(ComponentName(owner, page)) }
            Step.POWER -> phone.maker.power.map { (owner, page) -> Intent().setComponent(ComponentName(owner, page)) }
            Step.CALLS -> if (Build.VERSION.SDK_INT >= 34) listOf(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, about)) else emptyList()
            Step.POPUPS -> when (phone.maker) {
                Maker.VIVO -> listOf(
                    Intent().setComponent(ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.SoftPermissionDetailActivity")).putExtra("packagename", name),
                )
                Maker.XIAOMI -> listOf(
                    Intent("miui.intent.action.APP_PERM_EDITOR").putExtra("extra_pkgname", name),
                )
                else -> emptyList()
            }
        }
        // The pages of the makers may be missing or closed to other apps. The page about Glassenger is always there.
        val opened = (ways + Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, about)).indexOfFirst { way -> runCatching { context.startActivity(way) }.isSuccess }
        context.glassenger.note("Setting up: $step opened page $opened of ${ways.size}")
    }

    /** The page about one conversation, where its sound and vibration are. A phone without such a page gets that of the whole app. */
    fun conversation(context: Context, conversation: String) {
        val name = context.packageName
        val ways = listOf(category(name).putExtra(Settings.EXTRA_CONVERSATION_ID, conversation), Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, name))
        val opened = ways.indexOfFirst { way -> runCatching { context.startActivity(way.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
        context.glassenger.note("Sound of a chat: opened page $opened of ${ways.size}")
    }

    private fun category(name: String) =
        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, name).putExtra(Settings.EXTRA_CHANNEL_ID, Channels.MESSAGES)
}
