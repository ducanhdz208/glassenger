package io.github.ducanhdz208.orbit.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.util.Log
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Link
import io.github.ducanhdz208.orbit.core.Message
import io.github.ducanhdz208.orbit.core.Messenger
import io.github.ducanhdz208.orbit.engine.Engine
import io.github.ducanhdz208.orbit.engine.Engine_
import io.github.ducanhdz208.orbit.engine.Listener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/** Talks to Messenger through the Go engine. Everything that waits happens off the main thread. */
class EngineMessenger(private val context: Context, private val scope: CoroutineScope) : Messenger, Listener {

    override val loggedIn = MutableStateFlow<Boolean?>(null)
    override val link = MutableStateFlow(Link())
    override val chats = MutableStateFlow<List<Chat>?>(null)

    private val json = Json { ignoreUnknownKeys = true }
    private val login = Secret(context, "login")
    private val engine = CompletableDeferred<Engine_>()

    /** The chat list, or one chat, is no longer what was read last. */
    private val news = MutableSharedFlow<String>(extraBufferCapacity = 256, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private var goodNight: Job? = null

    @Volatile
    private var awake = false

    init {
        scope.launch(Dispatchers.IO) {
            val folder = File(context.noBackupFilesDir, "engine").apply { mkdirs() }
            runCatching { Engine.open(folder.path, this@EngineMessenger) }
                .onSuccess { engine.complete(it) }
                .onFailure {
                    Log.e("Orbit", "The engine did not start", it)
                    link.value = Link(Link.ERROR, "Orbit could not open its storage.")
                }
            loggedIn.value = login.exists()
            if (awake) connect()
        }
        scope.launch(Dispatchers.IO) {
            // News come in bursts; the list is read once per burst.
            news.filter { it == CHATS }.onStart { emit(CHATS) }.conflate().collect {
                val text = runCatching { engine.await().chats() }.getOrNull()
                if (text != null) chats.value = json.decodeFromString<List<Chat>>(text)
                delay(80)
            }
        }
        // Coming back from a tunnel should not take a tap.
        context.getSystemService(ConnectivityManager::class.java)?.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (awake && link.value.state == Link.OFFLINE) scope.launch(Dispatchers.IO) { connect() }
                }
            },
        )
    }

    /** The engine calls this from its own threads. */
    override fun changed(what: String, chat: String) {
        when (what) {
            "state" -> scope.launch(Dispatchers.IO) {
                val now = engine.await()
                link.value = json.decodeFromString(now.state())
                if (link.value.state == Link.ONLINE) keepLogin(now)
            }
            "chats" -> news.tryEmit(CHATS)
            else -> news.tryEmit(chat)
        }
    }

    override fun messages(chat: String, limit: Int): Flow<List<Message>> =
        news.filter { it == chat }.onStart { emit(chat) }.conflate()
            .map { json.decodeFromString<List<Message>>(engine.await().messages(chat, limit.toLong())) }
            .distinctUntilChanged().flowOn(Dispatchers.IO)

    override fun login(cookies: String) {
        scope.launch(Dispatchers.IO) {
            login.write(cookies)
            loggedIn.value = true
            connect()
        }
    }

    override fun wake() {
        awake = true
        goodNight?.cancel()
        if (link.value.state in listOf(Link.OFF, Link.OFFLINE)) scope.launch(Dispatchers.IO) { connect() }
    }

    /** Hangs up a while after the app was left: a connection that nobody looks at only drains the battery. */
    override fun rest() {
        awake = false
        goodNight?.cancel()
        goodNight = scope.launch(Dispatchers.IO) {
            val now = engine.await()
            keepLogin(now)
            delay(60_000)
            now.stop()
        }
    }

    override fun reconnect() {
        scope.launch(Dispatchers.IO) { connect() }
    }

    private suspend fun connect() {
        val cookies = login.read() ?: return
        runCatching { engine.await().start(cookies) }.onFailure { link.value = Link(Link.LOGIN, it.message.orEmpty()) }
    }

    /** Facebook renews parts of the login while it is used. */
    private fun keepLogin(now: Engine_) {
        val cookies = now.cookies()
        if (cookies.isNotEmpty() && loggedIn.value == true) login.write(cookies)
    }

    override suspend fun send(chat: String, text: String) = quietly { engine.await().send(chat, text) }

    override suspend fun again(chat: String, message: String) = quietly { engine.await().again(chat, message) }

    override suspend fun older(chat: String): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().older(chat) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    override suspend fun more() = quietly { engine.await().more() }

    override suspend fun seen(chat: String) = quietly { engine.await().seen(chat) }

    override suspend fun logout() = quietly {
        loggedIn.value = false
        val now = engine.await()
        try {
            now.forget()
        } finally {
            login.forget()
            link.value = Link()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun journal(): String = if (engine.isCompleted) runCatching { engine.getCompleted().log() }.getOrDefault("") else ""

    private suspend fun quietly(work: suspend () -> Unit) = withContext(Dispatchers.IO) {
        runCatching { work() }.onFailure { Log.w("Orbit", "The engine refused: ${it.message}") }
        Unit
    }

    private companion object {
        const val CHATS = ""
    }
}
