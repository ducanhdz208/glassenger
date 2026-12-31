package io.github.ducanhdz208.glassenger.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageInstaller.SessionParams
import android.content.pm.PackageManager
import android.util.Log
import io.github.ducanhdz208.glassenger.BuildConfig
import io.github.ducanhdz208.glassenger.core.Stamp
import io.github.ducanhdz208.glassenger.core.Trust
import io.github.ducanhdz208.glassenger.data.JsonStore
import io.github.ducanhdz208.glassenger.glassenger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.io.IOException
import android.net.ConnectivityManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay

/** Where the app stands with new versions. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object Current : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val share: Float) : UpdateState
    data class Installing(val release: Release) : UpdateState
    data class Failed(val at: Step) : UpdateState

    enum class Step { LOOKING, LOADING, INSTALLING }
}

@Serializable
data class UpdateMemory(val checkedAt: Long = 0)

/**
 * Keeps Glassenger up to date from its releases on GitHub. Android puts a new version in only if it is signed with the
 * same key as this one, and leaves the chats and the login where they are.
 */
class Updates(private val context: Context, private val scope: CoroutineScope) {

    private val memory = JsonStore(File(context.filesDir, "updates.json"), UpdateMemory.serializer(), UpdateMemory(), scope)
    private val current = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = current.asStateFlow()
    private val asked = MutableStateFlow<Intent?>(null)
    private val busy = Mutex()

    /** The installation that Android is busy with. */
    @Volatile
    private var session = NONE

    /** Android's own "Update this app?" window. It waits here until the screen has opened it. */
    val question: StateFlow<Intent?> = asked.asStateFlow()

    fun questionShown() {
        asked.value = null
    }

    /** Android asks once per app whether it may install others, even new versions of itself. */
    fun mayInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun look() {
        scope.launch { check() }
    }

    fun installNow(release: Release) {
        scope.launch { install(release) }
    }

    private var leaving: Job? = null

    /**
     * Somebody just left the app: a good moment, because installing closes it. But a call, the camera and the picker of photos are pages of
     * their own and look the same from here, so it waits a while.
     */
    fun whenLeft() {
        val waiting = current.value as? UpdateState.Available
        if (waiting == null && System.currentTimeMillis() - memory.value.checkedAt < 60 * 60_000L) return
        leaving?.cancel()
        leaving = scope.launch {
            delay(60_000)
            if (!needed() && context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == false) updateQuietly()
        }
    }

    /** Whether closing the app now would take something away from somebody. */
    private fun needed(): Boolean = context.glassenger.inView || context.glassenger.line.running.value != null

    /** Nobody is looking, so it either works without a question or waits for a tap on the page about updates. */
    suspend fun updateQuietly() {
        if (!context.glassenger.settings.value.autoUpdate) return
        val release = check() ?: return
        if (mayInstall() && !needed()) install(release, quietly = true)
    }

    /** Looks for a new version. Null means that there is none, or that it can't be told now. */
    private suspend fun check(): Release? {
        if (!busy.tryLock()) return null
        val before = current.value
        try {
            current.value = UpdateState.Checking
            val release = Releases.latest()
            memory.update { it.copy(checkedAt = System.currentTimeMillis()) }
            val fresh = release?.takeIf { isNewer(it.version, BuildConfig.VERSION_NAME) }
            current.value = fresh?.let(UpdateState::Available) ?: UpdateState.Current
            return fresh
        } catch (e: CancellationException) {
            current.value = before // or it would say "Checking" for ever
            throw e
        } catch (e: IOException) {
            Log.w("Glassenger", "Could not look for a new version", e)
            current.value = UpdateState.Failed(UpdateState.Step.LOOKING)
            return null
        } finally {
            busy.unlock()
        }
    }

    /** Fetches [release] and hands it to Android, which closes the app and puts the new one in its place. */
    private suspend fun install(release: Release, quietly: Boolean = false) {
        if (!busy.tryLock()) return
        try {
            current.value = UpdateState.Downloading(release, 0f)
            val apk = File(context.cacheDir, "update.apk")
            Releases.download(release, apk) { current.value = UpdateState.Downloading(release, it) }
            if (quietly && needed()) { // the download took its time, and a call may have come in
                current.value = UpdateState.Available(release)
                return
            }
            current.value = UpdateState.Installing(release)
            withContext(Dispatchers.IO) { handOver(apk) }
        } catch (e: CancellationException) {
            current.value = UpdateState.Available(release)
            throw e
        } catch (e: Exception) { // Android has many ways to refuse, and none of them may stop the app
            Log.w("Glassenger", "Could not install the new version", e)
            val loading = current.value is UpdateState.Downloading
            current.value = UpdateState.Failed(if (loading) UpdateState.Step.LOADING else UpdateState.Step.INSTALLING)
        } finally {
            busy.unlock()
        }
    }

    private fun handOver(apk: File) {
        inspect(apk)
        val installer = context.packageManager.packageInstaller
        // A question that nobody answered is out of date now.
        for (old in installer.mySessions) installer.abandonSession(old.sessionId)
        val params = SessionParams(SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            setRequireUserAction(SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        session = id
        installer.openSession(id).use { open ->
            open.openWrite("glassenger.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                open.fsync(out)
            }
            val report = PendingIntent.getBroadcast(
                context, 0, Intent(context, InstallReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE, // Android adds the result
            )
            open.commit(report.intentSender)
        }
        apk.delete()
    }

    /** Looks at the file before Android is given it, see [Trust.refusal]. */
    private fun inspect(apk: File) {
        val packages = context.packageManager
        val signed = PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
        // Without the signatures where they can't be read, which some phones make of the whole answer.
        val next = packages.getPackageArchiveInfo(apk.path, signed) ?: packages.getPackageArchiveInfo(apk.path, PackageManager.PackageInfoFlags.of(0))
            ?: throw IOException("Not an app")
        val no = Trust.refusal(stamp(packages.getPackageInfo(context.packageName, signed)), stamp(next)) ?: return
        context.glassenger.note("Update not installed: $no")
        apk.delete()
        throw IOException(no)
    }

    private fun stamp(info: PackageInfo): Stamp {
        val signing = info.signingInfo
        val now = signing?.apkContentsSigners.orEmpty().mapTo(HashSet()) { it.toCharsString() }
        val before = if (signing == null || signing.hasMultipleSigners()) emptyList() else signing.signingCertificateHistory.orEmpty().map { it.toCharsString() }
        return Stamp(info.packageName, info.longVersionCode, now, before.toHashSet())
    }

    /** Android's report on an installation. */
    internal fun report(news: Intent) {
        val about = news.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, NONE)
        if (session != NONE && session != about) return // an older one, which was given up
        when (val status = news.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> Unit // the new version is about to start
            // Shown when the app is open again.
            PackageInstaller.STATUS_PENDING_USER_ACTION -> asked.value = news.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            else -> {
                Log.w("Glassenger", "Not installed: $status ${news.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                questionShown()
                val release = (current.value as? UpdateState.Installing)?.release ?: return
                val byPerson = status == PackageInstaller.STATUS_FAILURE_ABORTED
                current.value =
                    if (byPerson) UpdateState.Available(release) else UpdateState.Failed(UpdateState.Step.INSTALLING)
            }
        }
    }

    private companion object {
        const val NONE = -1
    }
}

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = context.glassenger.updates.report(intent)
}
