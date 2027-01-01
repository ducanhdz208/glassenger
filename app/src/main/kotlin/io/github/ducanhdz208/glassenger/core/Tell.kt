package io.github.ducanhdz208.glassenger.core

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/** How the person wants to be told about messages. */
@Immutable
@Serializable
data class Tell(
    val words: Boolean = true, // or only who has written
    val reactions: Boolean = true,
    val mentions: Boolean = true, // in groups that are muted
    val soft: Boolean = true, // a quiet sound while Glassenger itself is open
    val own: Boolean = false, // Glassenger plays the sound where the phone does not
    val asked: Boolean = false, // the set-up was shown once by itself
    val looked: Set<Step> = emptySet(), // pages of the phone that were opened, for what no app can read
    val bubbles: Boolean = true, // a chat can float above other apps, where the phone offers that
    val hush: Boolean = false, // notifications come silently between these two hours of the day
    val hushFrom: Int = 22,
    val hushUntil: Int = 7,
) {
    /** Whether [hour] of the day, from 0 to 23, is one of the quiet ones. They may run past midnight. */
    fun hushedAt(hour: Int): Boolean = hush && if (hushFrom <= hushUntil) hour >= hushFrom && hour < hushUntil else hour >= hushFrom || hour < hushUntil
}

/** What somebody else has put on an own message. [text] is the message, or what kind it is. */
@Immutable
@Serializable
data class Reacted(val chat: String, val id: String, val from: String = "", val name: String = "", val picture: String = "", val emoji: String = "", val text: String = "", val ts: Long = 0)

/** What notifications ask of [Messenger]. */
interface Telling {
    /** Who has reacted to an own message since then, the latest last. */
    suspend fun reacted(since: Long): List<Reacted>

    /** Silences a chat for some minutes, in Messenger as well. 0 lets it sound again. Null when it went well. */
    suspend fun muteFor(chat: String, minutes: Int): String?
}

// ---- Setting up ----

/** Makers whose systems have switches of their own for each app, or close what runs in the background. */
enum class Maker(val title: String, private val names: List<String>, val switches: String = "", val autostart: List<Pair<String, String>> = emptyList(), val power: List<Pair<String, String>> = emptyList()) {
    // The pages are those that Threema, AutoStarter and others open. None of them is documented, so each may be missing.
    VIVO(
        "vivo", listOf("vivo", "iqoo"), "Floating, Lock screen, Sound and Vibration",
        listOf(
            "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
            "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
            "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
        ),
        // Without this vivo holds the whole app still for hours, whatever Android itself allows.
        power = listOf(
            "com.vivo.abe" to "com.vivo.applicationbehaviorengine.ui.ExcessivePowerManagerActivity",
            "com.iqoo.powersaving" to "com.iqoo.powersaving.PowerSavingManagerActivity",
        ),
    ),
    XIAOMI("Xiaomi", listOf("xiaomi", "redmi", "poco"), "Floating, Lock screen, Sound and Vibration", listOf("com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity")),
    OPPO(
        "ColorOS", listOf("oppo", "realme", "oneplus"), "Lock screen, Banner, Sound and Vibration",
        listOf(
            "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
            "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
            "com.oppo.safe" to "com.oppo.safe.permission.startup.StartupAppListActivity",
            "com.oneplus.security" to "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity",
        ),
    ),
    HUAWEI(
        "This phone", listOf("huawei", "honor"), "Lock screen, Banners, Sound and Vibration",
        listOf(
            "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            "com.hihonor.systemmanager" to "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            "com.huawei.systemmanager" to "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity",
            "com.huawei.systemmanager" to "com.huawei.systemmanager.optimize.process.ProtectActivity",
        ),
    ),
    SAMSUNG(
        "Samsung", listOf("samsung"),
        autostart = listOf(
            "com.samsung.android.lool" to "com.samsung.android.sm.battery.ui.BatteryActivity",
            "com.samsung.android.lool" to "com.samsung.android.sm.ui.battery.BatteryActivity",
        ),
    ),
    OTHER("The phone", emptyList());

    companion object {
        fun of(vararg names: String): Maker = entries.firstOrNull { maker -> names.any { it.lowercase() in maker.names } } ?: OTHER
    }
}

/** What has to be right for a message to be noticed, in the order in which it is asked for. The names are stored, so none may go. */
@Serializable
enum class Step { ALLOWED, STAYING, POWER, SEEN, AUTOSTART, CALLS, POPUPS }

/** How the phone stands to notifications, as far as an app can read it. */
data class Phone(
    val maker: Maker = Maker.OTHER,
    val on: Boolean = false, // in Glassenger
    val allowed: Boolean = false,
    val stays: Boolean = false, // while the phone sleeps
    val pops: Boolean = true,
    val sounds: Boolean = true,
    val shakes: Boolean = true,
    val locked: Boolean = true, // may be seen on the locked screen
    val rings: Boolean = true, // a call may light up the screen
    val froze: Boolean = false, // it has held Glassenger still for long, although it should stay
)

/** UNSURE is what the maker keeps to itself, LOOKED the same after the person has been there. */
enum class Mark { DONE, MISSING, UNSURE, LOOKED }

object Setup {
    fun of(phone: Phone, looked: Set<Step> = emptySet()): List<Pair<Step, Mark>> = Step.entries.mapNotNull { step ->
        when (step) {
            Step.ALLOWED -> read(phone.on && phone.allowed)
            Step.STAYING -> read(phone.stays)
            // It can't be read, but it shows.
            Step.POWER -> if (phone.maker.power.isEmpty()) null else if (phone.froze) Mark.MISSING else unread(step, looked)
            // Who has looked at it and left it as it is wants it so.
            Step.SEEN -> if (off(phone).isNotEmpty()) (if (step in looked) Mark.LOOKED else Mark.MISSING) else if (phone.maker.switches.isEmpty()) Mark.DONE else unread(step, looked)
            Step.AUTOSTART -> if (phone.maker.autostart.isEmpty()) null else unread(step, looked)
            Step.CALLS -> read(phone.rings)
            Step.POPUPS -> if (phone.maker.switches.isEmpty()) null else unread(step, looked)
        }?.let { step to it }
    }

    private fun read(good: Boolean) = if (good) Mark.DONE else Mark.MISSING
    private fun unread(step: Step, looked: Set<Step>) = if (step in looked) Mark.LOOKED else Mark.UNSURE

    /** What is switched off for sure. */
    fun off(phone: Phone): List<String> = listOfNotNull("the banner".takeIf { !phone.pops }, "the sound".takeIf { !phone.sounds }, "the vibration".takeIf { !phone.shakes }, "the lock screen".takeIf { !phone.locked })

    /** The first thing that still has to be done. */
    fun next(steps: List<Pair<Step, Mark>>): Step? = steps.firstOrNull { it.second == Mark.MISSING || it.second == Mark.UNSURE }?.first

    /** For the row on the page "You". */
    fun sum(steps: List<Pair<Step, Mark>>): String {
        val missing = steps.count { it.second == Mark.MISSING }
        return if (missing > 0) "$missing missing" else if (next(steps) != null) "Check" else "All set"
    }
}

/** For how long the app was not allowed to run, in milliseconds, and what follows from it. */
object Standstill {
    /** How often the phone is woken to look at the connection. Android does not allow it more often in Doze. */
    const val EVERY = 9 * 60_000L

    /** Whether the connection should be begun anew. Between two of the alarms ([alarm]) a sleeping phone runs nothing at all, and the connection survives that. */
    fun breaks(gap: Long, alarm: Boolean): Boolean = gap > if (alarm) 2 * EVERY else 150_000L

    /** Whether not even the alarms came through: then it is not Android's sleep, but the maker holds the app still. */
    fun froze(gap: Long): Boolean = gap > 30 * 60_000L
}

// ---- Sound ----

/** How the phone is set at the moment at which a message is announced. */
data class Quiet(val silent: Boolean = false, val vibrates: Boolean = false, val disturb: Boolean = true, val talking: Boolean = false)

enum class Noise { NOTHING, SHAKE, RING }

object Sound {
    /** What may be heard at all: nothing in a call or when the person does not want to be disturbed. */
    fun fit(quiet: Quiet): Noise = when {
        quiet.talking || !quiet.disturb || quiet.silent -> Noise.NOTHING
        quiet.vibrates -> Noise.SHAKE
        else -> Noise.RING
    }

    /**
     * Whether Glassenger steps in for the phone. Only if the person wants it, if the category is meant to be heard, and if the phone was
     * listened to and stayed silent: two sounds at once would be worse than none.
     */
    fun own(tell: Tell, phone: Phone, heard: Boolean, quiet: Quiet): Noise = if (!tell.own || heard || !phone.sounds) Noise.NOTHING else fit(quiet)
}
