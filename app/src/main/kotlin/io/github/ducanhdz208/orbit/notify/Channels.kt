package io.github.ducanhdz208.orbit.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.provider.Settings
import io.github.ducanhdz208.orbit.core.Maker
import io.github.ducanhdz208.orbit.core.Phone

/**
 * The categories that Android shows for Glassenger. Once a category is there, only the person can change how it sounds and where it
 * appears. So one that was made differently needs another name.
 */
object Channels {
    const val MESSAGES = "messages2"
    const val CONNECTION = "connection"
    const val MISSED = "missed calls"

    /** Up to 1.2.0. It had no vibration, and the sound was left to the phone. */
    private const val BEFORE = "messages"

    val PATTERN = longArrayOf(0, 180, 110, 220)
    val AS_MESSAGE: AudioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    val SOUND: Uri get() = Settings.System.DEFAULT_NOTIFICATION_URI

    /** Doing it again changes nothing. */
    fun make(context: Context) {
        val system = context.getSystemService(NotificationManager::class.java)
        val before = system.getNotificationChannel(BEFORE)
        if (system.getNotificationChannel(MESSAGES) == null) system.createNotificationChannel(messages(before))
        if (before != null) system.deleteNotificationChannel(BEFORE)
        system.createNotificationChannel(
            NotificationChannel(MISSED, "Missed calls", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Calls that did not ring here. They make no sound."
                setSound(null, null)
                enableVibration(false)
            },
        )
        system.createNotificationChannel(
            NotificationChannel(CONNECTION, "Connection", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Android shows this while Glassenger waits for messages. It can be hidden here."
                setShowBadge(false)
            },
        )
    }

    /**
     * A category for one conversation alone, which begins as that of all messages is. Android uses it by itself for whatever carries the
     * shortcut [conversation], and there the person can give it a sound and a vibration of its own.
     */
    fun conversation(context: Context, conversation: String, name: String) {
        val system = context.getSystemService(NotificationManager::class.java)
        if (system.getNotificationChannel(MESSAGES, conversation)?.conversationId == conversation) return
        val common = system.getNotificationChannel(MESSAGES) ?: return
        system.createNotificationChannel(
            NotificationChannel("$MESSAGES/$conversation", name, common.importance).apply {
                setSound(common.sound, common.audioAttributes)
                enableVibration(common.shouldVibrate())
                vibrationPattern = common.vibrationPattern
                enableLights(common.shouldShowLights())
                setShowBadge(common.canShowBadge())
                lockscreenVisibility = common.lockscreenVisibility
                setConversationId(MESSAGES, conversation)
            },
        )
    }

    /** Those of conversations of accounts that have logged out go. */
    fun forget(context: Context, gone: (String) -> Boolean) {
        val system = context.getSystemService(NotificationManager::class.java)
        for (channel in system.notificationChannels) {
            val conversation = channel.conversationId ?: continue
            if (gone(conversation.substringBefore('/'))) system.deleteNotificationChannel(channel.id)
        }
    }

    /** That of this conversation where it has one of its own, and otherwise that of all messages. */
    fun of(context: Context, conversation: String?): NotificationChannel? = context.getSystemService(NotificationManager::class.java)
        .let { if (conversation == null) it.getNotificationChannel(MESSAGES) else it.getNotificationChannel(MESSAGES, conversation) }

    /** What the person had changed in the one [before] stays as they wanted it. */
    private fun messages(before: NotificationChannel?): NotificationChannel {
        val importance = before?.takeIf { it.hasUserSetImportance() }?.importance ?: NotificationManager.IMPORTANCE_HIGH
        return NotificationChannel(MESSAGES, "Messages", importance).apply {
            description = "New messages and reactions"
            setSound(if (before?.hasUserSetSound() == true) before.sound else SOUND, AS_MESSAGE)
            enableVibration(true)
            vibrationPattern = PATTERN
            enableLights(true)
            setShowBadge(before?.canShowBadge() ?: true)
            // Android itself leaves this to the person. Each notification says for its own words that they are private.
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
    }

    /** How the phone stands to notifications. What makers add to Android can't be read by any app. */
    fun phone(context: Context, on: Boolean, conversation: String? = null): Phone {
        val system = context.getSystemService(NotificationManager::class.java)
        val channel = of(context, conversation)
        val importance = channel?.importance ?: NotificationManager.IMPORTANCE_HIGH
        val loud = importance >= NotificationManager.IMPORTANCE_DEFAULT
        return Phone(
            Maker.of(Build.MANUFACTURER, Build.BRAND), on, system.areNotificationsEnabled() && importance > NotificationManager.IMPORTANCE_NONE, Stay.mayStay(context),
            pops = importance >= NotificationManager.IMPORTANCE_HIGH, sounds = loud && (channel == null || channel.sound != null), shakes = loud && channel?.shouldVibrate() != false,
            locked = channel?.lockscreenVisibility != Notification.VISIBILITY_SECRET && runCatching { Settings.Secure.getInt(context.contentResolver, "lock_screen_show_notifications", 1) }.getOrDefault(1) != 0,
            rings = Build.VERSION.SDK_INT < 34 || system.canUseFullScreenIntent(),
            overlay = Settings.canDrawOverlays(context),
        )
    }
}
