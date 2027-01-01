package io.github.ducanhdz208.glassenger.data

import io.github.ducanhdz208.glassenger.glassenger
import java.util.TimeZone
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import io.github.ducanhdz208.glassenger.core.Called
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.ChatInfo
import io.github.ducanhdz208.glassenger.core.Fetched
import io.github.ducanhdz208.glassenger.core.Finding
import io.github.ducanhdz208.glassenger.core.Found
import io.github.ducanhdz208.glassenger.core.Friend
import io.github.ducanhdz208.glassenger.core.Invite
import io.github.ducanhdz208.glassenger.core.Link
import io.github.ducanhdz208.glassenger.core.Lot
import io.github.ducanhdz208.glassenger.core.Made
import io.github.ducanhdz208.glassenger.core.Me
import io.github.ducanhdz208.glassenger.core.Member
import io.github.ducanhdz208.glassenger.core.Mention
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.MessageHit
import io.github.ducanhdz208.glassenger.core.Messenger
import io.github.ducanhdz208.glassenger.core.Reacted
import io.github.ducanhdz208.glassenger.core.Reactor
import io.github.ducanhdz208.glassenger.core.MessengerTheme
import io.github.ducanhdz208.glassenger.core.Pack
import io.github.ducanhdz208.glassenger.core.Picked
import io.github.ducanhdz208.glassenger.core.Piece
import io.github.ducanhdz208.glassenger.core.Reader
import io.github.ducanhdz208.glassenger.core.Room
import io.github.ducanhdz208.glassenger.core.Scrub
import io.github.ducanhdz208.glassenger.core.Shared
import io.github.ducanhdz208.glassenger.core.Sieve
import io.github.ducanhdz208.glassenger.core.Steady
import io.github.ducanhdz208.glassenger.core.Typist
import io.github.ducanhdz208.glassenger.core.Unlocked
import io.github.ducanhdz208.glassenger.engine.Engine
import io.github.ducanhdz208.glassenger.engine.Engine_
import io.github.ducanhdz208.glassenger.engine.Listener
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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** Talks to Messenger through the Go engine. Everything that waits happens off the main thread. */
class EngineMessenger(private val context: Context, private val scope: CoroutineScope, private val account: String) : Messenger, Listener {

    override val loggedIn = MutableStateFlow<Boolean?>(null)
    override val link = MutableStateFlow(Link())
    override val me = MutableStateFlow(Me())
    override val chats = MutableStateFlow<List<Chat>?>(null)

    private val json = Json { ignoreUnknownKeys = true }
    private val login = Secret(context, "login$account")
    private val engine = CompletableDeferred<Engine_>()

    /** The chat list, or one chat, is no longer what was read last. */
    private val news = MutableSharedFlow<String>(extraBufferCapacity = 256, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val arrivalTick = AtomicLong(0L)
    override val arrivals = MutableSharedFlow<Long>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** Whether somebody looks at the app. One after the other, or the engine might hear the earlier word last. */
    private val looked = MutableStateFlow(true)

    private val shown = MutableStateFlow(true)
    private val roomy = MutableStateFlow(false) // whether the network costs nothing
    private val telltale = MutableStateFlow(true) // whether others learn what was read
    private var goodNight: Job? = null
    private val starting = Mutex()
    private val telling = Mutex()

    /** For what may take a minute. These calls hold their thread, and sending and reading must never wait for a free one. */
    private val slow = Dispatchers.IO.limitedParallelism(6)
    /** Low-concurrency local SQLite preloader so active UI taps always win locks. */
    private val preload = Dispatchers.IO.limitedParallelism(2)
    private val refreshJobs = ConcurrentHashMap<String, Job>()
    private val steady = Steady()

    @Volatile
    private var startedAt = 0L
    private var startedWith = ""

    @Volatile
    private var awake = false

    init {
        scope.launch(Dispatchers.IO) {
            val folder = File(context.noBackupFilesDir, "engine$account").apply { mkdirs() }
            tellZone()
            runCatching { Engine.open(folder.path, this@EngineMessenger) }
                .onSuccess { engine.complete(it) }
                .onFailure {
                    Log.e("Glassenger", "The engine did not start", it)
                    link.value = Link(Link.ERROR, "Glassenger could not open its storage.")
                }
            loggedIn.value = login.exists()
            if (engine.isCompleted) learnMe()
            if (loggedIn.value == true) { readFriends(); readThemes(); readKnocks() }
            if (awake) connect()
        }
        scope.launch(Dispatchers.IO) {
            // News come in bursts; the list is read once per burst.
            news.filter { it == CHATS }.onStart { emit(CHATS) }.conflate().collect {
                val text = runCatching { engine.await().chats() }.getOrNull()
                if (text != null) {
                    chats.value = json.decodeFromString<List<Chat>>(text)
                    learnMe()
                }
                delay(80)
            }
        }
        scope.launch(Dispatchers.IO) { looked.collect { engine.await().look(it) } }
        scope.launch(Dispatchers.IO) { shown.collect { engine.await().visible(it) } }
        scope.launch(Dispatchers.IO) { roomy.collect { engine.await().setRoomy(it) } }
        scope.launch(Dispatchers.IO) { telltale.collect { engine.await().setReceipts(it) } }
        // Gently pre-warm messages & readers for top chats from local SQLite only (never network calls).
        scope.launch(preload) {
            chats.collectLatest { list ->
                if (list.isNullOrEmpty() || loggedIn.value != true) return@collectLatest
                delay(350)
                val eng = engine.await()
                for (chat in list.take(PRELOAD_CHATS)) {
                    if (loggedIn.value != true) break
                    val hasMessages = synchronized(messageCache) { chat.id in messageCache }
                    if (!hasMessages) {
                        val decoded = runCatching { json.decodeFromString<List<Message>>(eng.messages(chat.id, WHOLE.toLong())) }.getOrNull()
                        if (decoded != null && loggedIn.value == true) synchronized(messageCache) { messageCache[chat.id] = decoded }
                    }
                    val hasReaders = synchronized(readerCache) { chat.id in readerCache }
                    if (!hasReaders) {
                        val decoded = runCatching { json.decodeFromString<List<Reader>>(eng.readers(chat.id)) }.getOrNull()
                        if (decoded != null && loggedIn.value == true) synchronized(readerCache) { readerCache[chat.id] = decoded }
                    }
                    delay(10)
                }
            }
        }
        // Keep already-cached chats fresh when new messages arrive so reopening renders the latest message on frame 0.
        scope.launch(preload) {
            news.filter { it != CHATS }.collect { chat ->
                if (loggedIn.value != true) return@collect
                val cached = synchronized(messageCache) { chat in messageCache }
                if (!cached) return@collect
                refreshJobs.remove(chat)?.cancel()
                refreshJobs[chat] = scope.launch(preload) {
                    delay(120)
                    if (loggedIn.value != true) return@launch
                    val eng = engine.await()
                    runCatching { json.decodeFromString<List<Message>>(eng.messages(chat, WHOLE.toLong())) }.getOrNull()?.let { list ->
                        if (loggedIn.value == true) synchronized(messageCache) { messageCache[chat] = list }
                    }
                    runCatching { json.decodeFromString<List<Reader>>(eng.readers(chat)) }.getOrNull()?.let { list ->
                        if (loggedIn.value == true) synchronized(readerCache) { readerCache[chat] = list }
                    }
                }
            }
        }
        // Coming back from a tunnel should not take a tap. And with another network the old connection is dead, but does not know it yet.
        context.getSystemService(ConnectivityManager::class.java)?.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                private var last: Network? = null

                override fun onAvailable(network: Network) {
                    val other = last != null && last != network
                    last = network
                    if (awake && (other || link.value.state != Link.ONLINE)) hurry()
                }

                /** Pictures are fetched before anybody looks at them where that costs nothing. */
                override fun onCapabilitiesChanged(network: Network, about: NetworkCapabilities) { roomy.value = about.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) }

                override fun onLost(network: Network) { roomy.value = false }
            },
        )
    }

    /** The engine calls this from its own threads. */
    override fun changed(what: String, chat: String) {
        if (what == "messages" || what.startsWith("ring")) context.glassenger.stayUp()
        if (what.startsWith("ring")) return context.glassenger.ringer.told(account, what, chat)
        when (what) {
            "state" -> scope.launch(Dispatchers.IO) {
                val now = engine.await()
                telling.withLock { link.value = json.decodeFromString(now.state()) } // or an earlier word might come last
                if (link.value.state == Link.ONLINE) keepLogin(now)
            }
            "chats" -> {
                news.tryEmit(CHATS)
                arrivals.tryEmit(arrivalTick.incrementAndGet())
            }
            "knocks" -> readKnocks()
            "people" -> readFriends()
            "themes" -> readThemes()
            "typing" -> typing(chat, true)
            "quiet" -> typing(chat, false)
            "progress" -> progressed(chat)
            else -> {
                news.tryEmit(chat)
                arrivals.tryEmit(arrivalTick.incrementAndGet())
            }
        }
    }

    override val knocks = MutableStateFlow(0)

    private fun readKnocks() {
        scope.launch(Dispatchers.IO) { runCatching { knocks.value = engine.await().knocks().toInt() } }
    }

    override val friends = MutableStateFlow<List<Friend>>(emptyList())

    private fun readFriends() {
        scope.launch(Dispatchers.IO) { runCatching { friends.value = withNote(json.decodeFromString(engine.await().people())) } }
    }

    /** A note on its way. It is shown as if it were up already, and gone again if Facebook refuses. */
    @Volatile
    private var ahead: Friend? = null

    private fun withNote(list: List<Friend>): List<Friend> {
        val note = ahead ?: return list
        return list.map { if (it.me) it.copy(note = note.note, noteAt = note.noteAt, audience = note.audience.ifEmpty { it.usual }) else it }
    }

    override suspend fun setNote(text: String, audience: String): String? = withContext(Dispatchers.IO) {
        ahead = Friend("", note = text.trim(), noteAt = System.currentTimeMillis(), audience = audience)
        friends.update(::withNote)
        val problem = runCatching { engine.await().setNote(text, audience) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
        ahead = null
        readFriends()
        problem
    }

    override suspend fun answerNote(person: String, text: String, reaction: Boolean): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().answerNote(person, text, reaction) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    override suspend fun refresh(): String? = withContext(Dispatchers.IO) {
        if (link.value.state != Link.ONLINE) {
            connect()
            // Long enough to see how it goes, and no longer than somebody likes to wait.
            withTimeoutOrNull(12_000) { link.first { it.state != Link.CONNECTING } }
            return@withContext if (link.value.state == Link.ONLINE) null else "Not connected"
        }
        runCatching { engine.await().refresh() }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    private suspend fun learnMe() {
        if (loggedIn.value == true) me.value = json.decodeFromString(engine.await().me())
    }

    override val typing = MutableStateFlow<Set<String>>(emptySet())
    override val typists = MutableStateFlow<Map<String, List<Typist>>>(emptyMap())
    private val typistJobs = ConcurrentHashMap<String, Job>() // by "chat person"
    private val reading = Mutex()

    /** Messenger does not always say when somebody stops, so each person is forgotten after a while, here as in the engine. */
    private fun typing(news: String, on: Boolean) {
        val chat = news.substringBefore(' ')
        typistJobs.remove(news)?.cancel()
        readTypists(chat, on)
        if (on) typistJobs[news] = scope.launch {
            delay(TYPING_LASTS)
            readTypists(chat, false)
        }
    }

    /** Who types in a chat now. The last word wins: the list is read one at a time, in the order in which the engine spoke. */
    private fun readTypists(chat: String, somebody: Boolean) {
        if (somebody) typing.update { it + chat } // the dots need no names
        scope.launch(Dispatchers.IO) {
            reading.withLock {
                val who = runCatching { json.decodeFromString<List<Typist>>(engine.await().typingWho(chat)) }.getOrDefault(emptyList())
                typing.update { if (who.isEmpty()) it - chat else it + chat }
                typists.update { if (who.isEmpty()) it - chat else it + (chat to who) }
            }
        }
    }

    override fun recording(chat: String, on: Boolean) {
        scope.launch(Dispatchers.IO) { runCatching { engine.await().recording(chat, on) } }
    }

    private val messageCache = object : LinkedHashMap<String, List<Message>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Message>>?) = size > CACHE_SIZE
    }
    private val readerCache = object : LinkedHashMap<String, List<Reader>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Reader>>?) = size > CACHE_SIZE
    }
    private val infoCache = object : LinkedHashMap<String, ChatInfo>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ChatInfo>?) = size > CACHE_SIZE
    }
    private val pinnedCache = object : LinkedHashMap<String, List<Message>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Message>>?) = size > CACHE_SIZE
    }

    override fun cachedMessages(chat: String): List<Message>? = synchronized(messageCache) { messageCache[chat] }

    override fun cachedReaders(chat: String): List<Reader> = synchronized(readerCache) { readerCache[chat].orEmpty() }

    override fun cachedInfo(chat: String): ChatInfo? = synchronized(infoCache) { infoCache[chat] }

    override fun cachedPinned(chat: String): List<Message>? = synchronized(pinnedCache) { pinnedCache[chat] }

    override fun messages(chat: String, limit: Int): Flow<List<Message>> =
        news.filter { it == chat }.onStart { emit(chat) }.conflate()
            .transform {
                val list = json.decodeFromString<List<Message>>(engine.await().messages(chat, limit.toLong()))
                if (limit >= WHOLE) synchronized(messageCache) { messageCache[chat] = list } // the few that a notification reads are no chat to open
                emit(list)
                delay(60)
            }
            .distinctUntilChanged().flowOn(Dispatchers.IO)

    override fun readers(chat: String): Flow<List<Reader>> =
        news.filter { it == chat }.onStart { emit(chat) }.conflate()
            .transform {
                val list = json.decodeFromString<List<Reader>>(engine.await().readers(chat))
                synchronized(readerCache) { readerCache[chat] = list }
                emit(list)
                delay(60)
            }
            .distinctUntilChanged().flowOn(Dispatchers.IO)

    override fun login(cookies: String) {
        link.value = Link(Link.CONNECTING) // so that wake() leaves the connecting to this
        scope.launch(Dispatchers.IO) {
            login.write(cookies)
            loggedIn.value = true
            connect()
        }
    }

    override fun wake() = connected(looking = true)

    override fun doze() = connected(looking = false)

    override fun visible(on: Boolean) {
        shown.value = on
    }

    private fun connected(looking: Boolean) {
        awake = true
        goodNight?.cancel()
        looked.value = looking
        if (link.value.state == Link.OFF) scope.launch(Dispatchers.IO) { connect() }
        if (link.value.state == Link.OFFLINE) hurry()
    }

    private var waiting: Job? = null

    /** The engine finds its own way back, much faster than by starting anew. That is only for when it does not. */
    private fun hurry() {
        scope.launch(Dispatchers.IO) { runCatching { engine.await().forceReconnect() } }
        if (waiting?.isActive == true) return
        waiting = scope.launch(Dispatchers.IO) {
            delay(20_000)
            if (awake && link.value.state == Link.OFFLINE) connect()
        }
    }

    /** Before something is sent. It is stored and shown at once, and goes out as soon as there is a connection. */
    private suspend fun ready() {
        if (link.value.state == Link.OFF) connect() else if (link.value.state == Link.OFFLINE) hurry()
    }

    /** Hangs up a while after the app was left: a connection that nobody looks at only drains the battery. */
    override fun rest(atOnce: Boolean) {
        if (context.glassenger.accounts.needs(account)) return
        awake = false
        looked.value = false // others would see the person as active until the connection ends
        goodNight?.cancel()
        goodNight = scope.launch(Dispatchers.IO) {
            val now = engine.await()
            keepLogin(now)
            if (!atOnce) delay(60_000)
            if (context.glassenger.accounts.needs(account)) return@launch
            startedAt = 0
            now.stop()
            if (awake) connect() // somebody came back at this very moment
        }
    }

    override fun reconnect() {
        scope.launch(Dispatchers.IO) { connect() }
    }

    override fun keepAlive(afterFreeze: Boolean, afterCheck: Boolean) {
        if (loggedIn.value != true) return
        val state = link.value.state
        val anew = steady.due(state, SystemClock.elapsedRealtime())
        if (state != Link.OFF && state != Link.OFFLINE && state != Link.ONLINE) return
        awake = true
        goodNight?.cancel()
        if (anew) scope.launch(Dispatchers.IO) { connect() }
        else if (state == Link.ONLINE && afterFreeze) scope.launch(Dispatchers.IO) { runCatching { engine.await().forceReconnect() } }
        else if (state == Link.ONLINE && afterCheck) scope.launch(Dispatchers.IO) { runCatching { engine.await().check() } }
    }

    /** Go can't find it out, and it changes with the summer and with where one is. */
    private fun tellZone() = Engine.setZone(TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 1000L)

    /** Several things may ask for a connection at the same moment, and Facebook should see one. */
    private suspend fun connect() {
        starting.withLock {
            val cookies = login.read()
            if (cookies == null) {
                // It is there and can't be read any more. Without a word this would look like a phone without network, for ever.
                if (login.exists()) link.value = Link(Link.LOGIN)
                return
            }
            val now = SystemClock.elapsedRealtime()
            if (cookies == startedWith && now - startedAt < 3_000) return
            startedWith = cookies
            startedAt = now
            engine.await().look(looked.value)
            engine.await().visible(shown.value)
            engine.await().setReceipts(telltale.value)
            tellZone()
            runCatching { engine.await().start(cookies) }.onFailure { link.value = Link(Link.LOGIN, it.message.orEmpty()) }
        }
    }

    /** Facebook renews parts of the login while it is used. */
    private fun keepLogin(now: Engine_) {
        val cookies = now.cookies()
        if (cookies.isNotEmpty() && loggedIn.value == true) login.write(cookies)
    }

    override suspend fun send(chat: String, text: String, replyTo: String, mentions: List<Mention>) = saying {
        ready()
        val mentionsJson = if (mentions.isEmpty()) "" else json.encodeToString(ListSerializer(Mention.serializer()), mentions)
        engine.await().sendWith(chat, text, replyTo, mentionsJson)
    }

    override suspend fun sendPictures(chat: String, files: List<String>, replyTo: String): String? = withContext(Dispatchers.IO) {
        ready()
        runCatching { engine.await().sendPictures(chat, files.joinToString("\n"), replyTo) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    override suspend fun sendPicturesWith(chat: String, files: List<String>, words: String, replyTo: String, mentions: List<Mention>): String? =
        sendMedia(chat, files.map { Piece(Message.PHOTO, it, mime = "image/jpeg") }, words, replyTo, mentions)

    override fun warm(chat: String) {
        scope.launch(Dispatchers.IO) { runCatching { engine.await().warmUpload(chat) } }
    }

    // ---- What messages carry ----

    override val progress = MutableStateFlow<Map<String, Int>>(emptyMap())

    /** "chat/message percent", see tellProgress in files.go. */
    private fun progressed(news: String) {
        val message = news.substringBeforeLast(' ').substringAfter('/')
        val share = news.substringAfterLast(' ').toIntOrNull() ?: return
        progress.update { if (share >= 100) it - message else it + (message to share) }
    }

    override suspend fun sendMedia(chat: String, pieces: List<Piece>, words: String, replyTo: String, mentions: List<Mention>): String? = withContext(Dispatchers.IO) {
        ready()
        val list = json.encodeToString(ListSerializer(Piece.serializer()), pieces)
        val named = if (mentions.isEmpty()) "" else json.encodeToString(ListSerializer(Mention.serializer()), mentions)
        runCatching { engine.await().sendMedia(chat, list, words, replyTo, named) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    override suspend fun file(chat: String, message: String): Fetched = withContext(slow) {
        runCatching { Fetched(engine.await().file(chat, message)) }.getOrElse {
            Log.w("Glassenger", "No file: ${Scrub.words(it.message)}")
            Fetched(problem = it.message.orEmpty().ifEmpty { "That did not work" })
        }
    }

    override suspend fun openOnce(chat: String, message: String): Fetched = withContext(slow) {
        runCatching { Fetched(engine.await().openOnce(chat, message)) }.getOrElse {
            Log.w("Glassenger", "Not opened: ${Scrub.words(it.message)}")
            Fetched(problem = it.message.orEmpty().ifEmpty { "That did not work" })
        }
    }

    override suspend fun closeOnce(chat: String, message: String) = quietly { engine.await().closeOnce(chat, message) }

    override suspend fun kept(chat: String, message: String): String? = withContext(Dispatchers.IO) { runCatching { engine.await().kept(chat, message) }.getOrNull()?.ifEmpty { null } }

    override fun cancel(chat: String, message: String) {
        scope.launch(Dispatchers.IO) { runCatching { engine.await().cancel(chat, message) } }
    }

    override suspend fun mostBytes(chat: String): Long = withContext(Dispatchers.IO) { runCatching { engine.await().mostBytes(chat) }.getOrDefault(25_000_000) }

    override suspend fun again(chat: String, message: String) = saying {
        ready()
        engine.await().again(chat, message)
    }

    override suspend fun edit(chat: String, message: String, text: String): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().edit(chat, message, text) }.exceptionOrNull()?.let { it.message ?: "Could not edit message" }
    }

    override suspend fun unsend(chat: String, message: String): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().unsend(chat, message) }.exceptionOrNull()?.let { it.message ?: "Could not unsend message" }
    }

    override suspend fun deleteForMe(chat: String, message: String): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().deleteForMe(chat, message) }.exceptionOrNull()?.let { it.message ?: "Could not delete message" }
    }

    override suspend fun forward(fromChat: String, message: String, toChat: String): String? = withContext(Dispatchers.IO) {
        ready()
        runCatching { engine.await().forward(fromChat, message, toChat) }.exceptionOrNull()?.let { it.message ?: "Could not forward message" }
    }

    override suspend fun older(chat: String): String? = withContext(slow) {
        runCatching { engine.await().older(chat) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    override suspend fun more() = quietly { engine.await().more() }

    override suspend fun seen(chat: String) = quietly { engine.await().seen(chat) }

    override suspend fun media(chat: String, message: String): String? = withContext(slow) {
        runCatching { engine.await().media(chat, message) }.onFailure { Log.w("Glassenger", "No picture: ${Scrub.words(it.message)}") }.getOrNull()
    }

    override suspend fun unlock(pin: String): Unlocked = withContext(Dispatchers.IO) {
        runCatching { json.decodeFromString<Unlocked>(engine.await().unlock(pin)) }.getOrDefault(Unlocked("retry"))
    }

    override suspend fun pin(chat: String, on: Boolean) = quietly { engine.await().pin(chat, on) }

    override suspend fun mute(chat: String, on: Boolean): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().mute(chat, on) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    // ---- For notifications, see Telling ----

    override suspend fun reacted(since: Long): List<Reacted> = withContext(Dispatchers.IO) {
        runCatching { json.decodeFromString<List<Reacted>>(engine.await().reacted(since)) }.getOrDefault(emptyList())
    }

    override suspend fun muteFor(chat: String, minutes: Int): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().muteFor(chat, minutes.toLong()) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    override suspend fun reactors(chat: String, message: String): List<Reactor> = finding<Reactor> { it.reactors(chat, message) }.list

    override suspend fun react(chat: String, message: String, emoji: String): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().react(chat, message, emoji) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    override suspend fun nickname(chat: String, person: String, name: String): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().nickname(chat, person, name) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    // ---- Chat management, requests & search ----

    override fun sendTyping(chat: String, on: Boolean) {
        scope.launch(Dispatchers.IO) { runCatching { engine.await().types(chat, on) } }
    }

    override suspend fun markUnread(chat: String): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().unread(chat) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    override suspend fun archive(chat: String, away: Boolean): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().archive(chat, away) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    override suspend fun deleteChat(chat: String): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().deleteChat(chat) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    override suspend fun block(person: String, on: Boolean): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().block(person, on) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    override suspend fun leaveGroup(chat: String): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().leave(chat) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    override suspend fun aside(): List<Chat> = withContext(Dispatchers.IO) {
        runCatching { json.decodeFromString<List<Chat>>(engine.await().aside()) }.getOrDefault(emptyList())
    }

    override suspend fun fetchAside(which: String, more: Boolean): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().fetchAside(which, more) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    override suspend fun acceptRequest(chat: String): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().accept(chat) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    override suspend fun searchMessages(words: String, chat: String, limit: Int): List<MessageHit> = withContext(Dispatchers.IO) {
        runCatching { json.decodeFromString<List<MessageHit>>(engine.await().search(words, chat, limit.toLong())) }.getOrDefault(emptyList())
    }

    override suspend fun searchWith(words: String, chat: String, sieve: Sieve, limit: Int): List<MessageHit> = withContext(Dispatchers.IO) {
        runCatching { json.decodeFromString<List<MessageHit>>(engine.await().searchWith(words, chat, sieve.from, sieve.kind, sieve.since, sieve.until, limit.toLong())) }.getOrDefault(emptyList())
    }

    override suspend fun calls(limit: Int): List<Called> = withContext(Dispatchers.IO) {
        runCatching { json.decodeFromString<List<Called>>(engine.await().calls(limit.toLong())) }.getOrDefault(emptyList())
    }

    override suspend fun callFailed(chat: String, video: Boolean, at: Long) {
        withContext(Dispatchers.IO) { runCatching { engine.await().callFailed(chat, video, at) }.onFailure { context.glassenger.note("Call: it could not be written down, ${it.javaClass.simpleName}") } }
    }

    override suspend fun invite(chat: String): Invite = withContext(slow) {
        runCatching { json.decodeFromString<Invite>(engine.await().invite(chat)) }.getOrElse { Invite(problem = it.message ?: "That did not work") }
    }

    override suspend fun setInvite(chat: String, on: Boolean, anew: Boolean): String? = asking { it.setInvite(chat, on, anew) }

    override suspend fun setAsks(chat: String, on: Boolean): String? = asking { it.setAsks(chat, on) }

    override suspend fun askers(chat: String): List<Member> = finding<Member> { it.askers(chat) }.list

    override suspend fun answerAsker(chat: String, person: String, letIn: Boolean): String? = asking { it.answerAsker(chat, person, letIn) }

    override suspend fun join(link: String): Made = withContext(Dispatchers.IO) {
        runCatching { Made(engine.await().join(link)) }.getOrElse { Made(problem = it.message ?: "That did not work") }
    }

    override suspend fun muteCalls(chat: String, on: Boolean): String? = asking { it.muteCalls(chat, on) }

    override suspend fun muteNames(chat: String, on: Boolean): String? = asking { it.muteNames(chat, on) }

    override suspend fun room(): Room = withContext(Dispatchers.IO) {
        runCatching { json.decodeFromString<Room>(engine.await().room()) }.getOrDefault(Room())
    }

    override suspend fun clearFiles(): String? = asking { it.clearFiles() }

    override suspend fun depth(chat: String, message: String): Int = withContext(Dispatchers.IO) { runCatching { engine.await().depth(chat, message).toInt() }.getOrDefault(0) }

    // ---- Groups & new people ----

    override suspend fun findPeople(words: String): Finding = withContext(Dispatchers.IO) {
        runCatching { Finding(json.decodeFromString<List<Found>>(engine.await().findPeople(words))) }.getOrElse { Finding(problem = it.message ?: "That did not work") }
    }

    override suspend fun meet(person: String): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().meet(person) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    override suspend fun createGroup(people: List<String>, name: String): Made = withContext(Dispatchers.IO) {
        runCatching { Made(engine.await().createGroup(people.joinToString(" "), name)) }.getOrElse { Made(problem = it.message ?: "That did not work") }
    }

    override suspend fun rename(chat: String, name: String): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().rename(chat, name) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    override suspend fun groupPicture(chat: String, file: String): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().groupPicture(chat, file) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    override suspend fun addPeople(chat: String, people: List<String>): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().addPeople(chat, people.joinToString(" ")) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    override suspend fun removePerson(chat: String, person: String): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().removePerson(chat, person) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    override suspend fun makeAdmin(chat: String, person: String, on: Boolean): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().makeAdmin(chat, person, on) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    // ---- Stickers, polls, pins and what else came with 1.6.0 ----

    /** Runs something that Messenger may refuse, and gives what to tell the person then. */
    private suspend fun asking(work: suspend (Engine_) -> Unit): String? = withContext(Dispatchers.IO) {
        runCatching { work(engine.await()) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    private suspend inline fun <reified T> finding(crossinline work: (Engine_) -> String): Lot<T> = withContext(slow) {
        runCatching { Lot(json.decodeFromString<List<T>>(work(engine.await()))) }.getOrElse { Lot(problem = it.message ?: "That did not work") }
    }

    override suspend fun sendEmoji(chat: String, emoji: String, size: Int, replyTo: String) = quietly {
        ready()
        engine.await().sendEmoji(chat, emoji, size.toLong(), replyTo)
    }

    override suspend fun stickerPacks(): Lot<Pack> = finding { it.stickerPacks() }
    override suspend fun stickers(pack: String): Lot<Picked> = finding { it.stickersIn(pack) }
    override suspend fun findStickers(words: String): Lot<Picked> = finding { it.findStickers(words) }
    override suspend fun findGifs(words: String): Lot<Picked> = finding { it.findGIFs(words) }
    override suspend fun sendSticker(chat: String, sticker: Picked, replyTo: String): String? = asking { ready(); it.sendSticker(chat, json.encodeToString(Picked.serializer(), sticker), replyTo) }
    override suspend fun sendGif(chat: String, gif: Picked, replyTo: String): String? = asking { ready(); it.sendGIF(chat, json.encodeToString(Picked.serializer(), gif), replyTo) }

    override suspend fun vote(chat: String, poll: String, options: Set<String>): String? = asking { it.vote(chat, poll, options.joinToString(",")) }
    override suspend fun addOption(chat: String, poll: String, text: String): String? = asking { it.addOption(chat, poll, text) }
    override suspend fun newPoll(chat: String, question: String, options: List<String>): String? = asking { it.newPoll(chat, question, json.encodeToString(options)) }

    override fun pinned(chat: String): Flow<List<Message>> =
        news.filter { it == chat }.onStart { emit(chat) }.conflate()
            .transform {
                val list = runCatching { json.decodeFromString<List<Message>>(engine.await().pinned(chat)) }.getOrDefault(emptyList())
                if (loggedIn.value == true) synchronized(pinnedCache) { pinnedCache[chat] = list }
                emit(list)
                delay(200)
            }
            .distinctUntilChanged().flowOn(Dispatchers.IO)

    override suspend fun pinMessage(chat: String, message: String, on: Boolean): String? = asking { it.pinMessage(chat, message, on) }
    override suspend fun setTimer(chat: String, seconds: Long): String? = asking { it.setTimer(chat, seconds) }

    override suspend fun shared(chat: String, what: Shared, limit: Int): List<Message> = finding<Message> { it.shared(chat, what.what, limit.toLong()) }.list
    override suspend fun together(person: String): List<Chat> = finding<Chat> { it.together(person) }.list
    override suspend fun blockedPeople(): List<Member> = finding<Member> { it.blocked() }.list

    override fun receipts(on: Boolean) {
        telltale.value = on
    }

    // ---- Themes ----

    override val themes = MutableStateFlow<Map<String, MessengerTheme>>(emptyMap())

    private fun readThemes() {
        scope.launch(Dispatchers.IO) { runCatching { themes.value = json.decodeFromString<List<MessengerTheme>>(engine.await().themes()).associateBy { it.id } }.onFailure { Log.w("Glassenger", "Unreadable themes: ${it.javaClass.simpleName}") } }
    }

    override suspend fun lookForThemes(): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().lookForThemes() }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    override suspend fun lookAtTheme(chat: String) = quietly { engine.await().lookAtTheme(chat) }

    override suspend fun themePicture(theme: String, night: Boolean): String? = withContext(slow) {
        runCatching { engine.await().themePicture(theme, night) }.onFailure { Log.w("Glassenger", "No picture of a theme: ${Scrub.words(it.message)}") }.getOrNull()
    }

    override suspend fun setTheme(chat: String, theme: String): String? = withContext(Dispatchers.IO) {
        runCatching { engine.await().setTheme(chat, theme) }.exceptionOrNull()?.let { it.message ?: "That did not work" }
    }

    override fun info(chat: String): Flow<ChatInfo> =
        news.filter { it == chat || it == CHATS }.onStart { emit(chat) }.conflate()
            .map {
                json.decodeFromString<ChatInfo>(engine.await().info(chat)).also { loaded ->
                    if (loggedIn.value == true) synchronized(infoCache) { infoCache[chat] = loaded }
                }
            }
            .distinctUntilChanged().flowOn(Dispatchers.IO)

    override fun noPicture(chat: String, why: String) {
        scope.launch(Dispatchers.IO) { runCatching { engine.await().noPicture(chat, why) } }
    }

    override suspend fun logout() = quietly {
        loggedIn.value = false
        val now = engine.await()
        try {
            now.forget()
        } finally {
            login.forget()
            link.value = Link()
            me.value = Me()
            friends.value = emptyList()
            themes.value = emptyMap()
            knocks.value = 0
            // The same object serves the next login where this one had the only place.
            chats.value = null
            ahead = null
            typistJobs.values.forEach { it.cancel() }
            typistJobs.clear()
            refreshJobs.values.forEach { it.cancel() }
            refreshJobs.clear()
            typing.value = emptySet()
            typists.value = emptyMap()
            progress.value = emptyMap()
            synchronized(messageCache) { messageCache.clear() }
            synchronized(readerCache) { readerCache.clear() }
            synchronized(infoCache) { infoCache.clear() }
            synchronized(pinnedCache) { pinnedCache.clear() }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun journal(): String = if (engine.isCompleted) runCatching { engine.getCompleted().log() }.getOrDefault("") else ""

    /** As [quietly], and the person is told what the engine said: a message that is too long, for one, does not go out. */
    private suspend fun saying(work: suspend () -> Unit) = withContext(Dispatchers.IO) {
        runCatching { work() }.onFailure {
            Log.w("Glassenger", "The engine refused: ${Scrub.words(it.message)}")
            withContext(Dispatchers.Main) { Toast.makeText(context.applicationContext, it.message ?: "That did not work", Toast.LENGTH_LONG).show() }
        }
        Unit
    }

    private suspend fun quietly(work: suspend () -> Unit) = withContext(Dispatchers.IO) {
        runCatching { work() }.onFailure { Log.w("Glassenger", "The engine refused: ${Scrub.words(it.message)}") }
        Unit
    }

    private companion object {
        const val CHATS = ""
        const val WHOLE = 60 // a page of a chat
        const val CACHE_SIZE = 60
        const val PRELOAD_CHATS = 30
        const val TYPING_LASTS = 12_000L // as in presence.go
    }
}
