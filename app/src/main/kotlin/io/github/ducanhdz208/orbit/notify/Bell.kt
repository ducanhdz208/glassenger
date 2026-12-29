package io.github.ducanhdz208.orbit.notify

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.LocusIdCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import io.github.ducanhdz208.orbit.MainActivity
import io.github.ducanhdz208.orbit.OrbitApp
import io.github.ducanhdz208.orbit.R
import io.github.ducanhdz208.orbit.Wanted
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Ear
import io.github.ducanhdz208.orbit.core.Link
import io.github.ducanhdz208.orbit.core.Message
import io.github.ducanhdz208.orbit.core.Messenger
import io.github.ducanhdz208.orbit.core.News
import io.github.ducanhdz208.orbit.core.Noise
import io.github.ducanhdz208.orbit.core.Reacted
import io.github.ducanhdz208.orbit.core.Sound
import io.github.ducanhdz208.orbit.core.Told
import io.github.ducanhdz208.orbit.data.JsonStore
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Something that came in while Orbit is open, for the banner at the top. */
data class Fresh(val account: String, val chat: Chat, val words: String, val at: Long)

/** Announces new messages: by a notification while nobody is looking at the app, and by a banner in it otherwise. */
class Bell(private val app: OrbitApp) {

    private val memory = JsonStore(File(app.filesDir, "told.json"), Told.serializer(), Told(), app.scope)
    private val manager = NotificationManagerCompat.from(app)
    val chime = Chime(app)

    /** The chat that is on the screen. What is said there needs no banner. */
    val open = MutableStateFlow<Wanted?>(null)
    val fresh = MutableStateFlow<Fresh?>(null)

    /** Whether the page is up that goes through everything a notification needs. */
    val setup = MutableStateFlow(false)

    private val ears = ConcurrentHashMap<String, Ear>()

    @Volatile
    private var lookedAt = System.currentTimeMillis()

    init {
        Channels.make(app)
    }

    /** From now on. What came before is no news. */
    fun begin() = memory.update { Told(since = System.currentTimeMillis()) }

    /** Nothing is announced any more. */
    fun end() {
        for (shown in ours()) manager.cancel(shown.tag, shown.id)
    }

    /** Runs as long as Orbit does, for every account. */
    suspend fun run() {
        if (memory.value.since == 0L) begin()
        app.scope.launch { app.looking.collect { if (it) lookedAt = System.currentTimeMillis() } }
        delay(2_000) // somebody may just be opening the app
        app.accounts.book.map { book -> book.list.filter { it.me.id.isNotEmpty() }.map { it.key } }.distinctUntilChanged().collectLatest { accounts ->
            tidy(accounts)
            coroutineScope {
                for (account in accounts) launch {
                    val messenger = app.accounts.messenger(account)
                    combine(messenger.chats.filterNotNull(), messenger.arrivals.onStart { emit(0L) }, app.looking, messenger.link, open) { chats, _, _, _, _ -> chats }
                        .collect { chats -> follow(account, messenger, chats) }
                }
            }
        }
    }

    /** Nothing may be left of an account that has logged out. */
    private fun tidy(accounts: List<String>) {
        val gone = { account: String -> account !in accounts }
        for (shown in ours()) if (gone(shown.tag.substringBefore('/'))) manager.cancel(shown.tag, shown.id)
        runCatching {
            val old = ShortcutManagerCompat.getShortcuts(app, ShortcutManagerCompat.FLAG_MATCH_DYNAMIC or ShortcutManagerCompat.FLAG_MATCH_CACHED).map { it.id }.filter { gone(it.substringBefore('/')) }
            if (old.isNotEmpty()) ShortcutManagerCompat.removeLongLivedShortcuts(app, old)
        }
        memory.update { told -> told.without(gone).let { it.copy(told = it.told.filterValues { at -> at > System.currentTimeMillis() - KEPT }) } }
    }

    private suspend fun follow(account: String, messenger: Messenger, chats: List<Chat>, settled: Boolean = false) {
        val on = app.settings.value.notify
        val looking = app.looking.value
        if (!on && !looking) return
        val tell = app.settings.value.tell
        val now = System.currentTimeMillis()
        val floor = listen(account, messenger.link.value, now)
        if (on) refresh(account, messenger, chats)
        var late = false
        for (chat in chats) {
            val key = tag(account, chat.id)
            if (!News.mayRing(chat, memory.value, key, floor)) continue
            // An encrypted message may be announced in the list before it is here itself. Then it rings when it is.
            val messages = withTimeoutOrNull(5_000) { messenger.messages(chat.id, READ_BACK).first() }.orEmpty()
            val news = News.loud(chat, News.of(messages, memory.value, key, floor), tell)
            val upTo = maxOf(news.lastOrNull()?.ts ?: 0, if (News.isHere(chat, messages)) chat.activity else 0)
            when {
                news.isEmpty() -> Unit
                looking -> if (news.last().ts >= lookedAt - 3_000 && open.value != Wanted(account, chat.id)) show(Fresh(account, chat, said(chat, news.last()), now))
                !settled && News.isLate(news, now) -> { late = true; continue }
                !awake { ring(account, messenger, chat, news) } -> continue
            }
            if (upTo > 0) memory.update { it.with(key, upTo) }
        }
        hearts(account, messenger, chats, floor, on)
        if (!late) return
        delay(3_000)
        follow(account, messenger, messenger.chats.value.orEmpty(), settled = true)
    }

    /** Up to when messages may have been missed. The file is written once a minute at most. */
    private fun listen(account: String, link: Link, now: Long): Long {
        val before = ears[account] ?: memory.value.ears[account] ?: Ear()
        val works = link.state == Link.ONLINE && (link.encrypted || link.trouble.isNotEmpty())
        val ear = if (works) before.hears(now) else before
        ears[account] = ear
        if (ear.at - (memory.value.ears[account]?.at ?: 0) > 60_000) memory.update { it.copy(ears = it.ears + (account to ear)) }
        return if (ear.at == 0L) memory.value.since else ear.floor(now)
    }

    /** What is up already is brought in line with the chat: read, unsent, edited, or gone. None of that makes a sound. */
    private suspend fun refresh(account: String, messenger: Messenger, chats: List<Chat>) {
        val unread = chats.filter { it.unread }.associateBy { tag(account, it.id) }
        val left = HashSet<Pair<String, Int>>()
        for (shown in ours(account)) {
            if (shown.id != ID) continue
            val chat = unread[shown.tag]
            val from = shown.notification.extras.getLong(FROM)
            val messages = if (chat == null) emptyList() else withTimeoutOrNull(5_000) { messenger.messages(chat.id, READ_BACK).first() } ?: continue
            val now = if (chat == null) emptyList() else News.loud(chat, News.shown(messages, from), app.settings.value.tell)
            if (chat == null || now.isEmpty()) {
                manager.cancel(shown.tag, ID)
                left += shown.tag to ID
            } else if (sign(chat, now) != shown.notification.extras.getInt(SIGN)) post(account, messenger, chat, now, from, loud = false)
        }
        if (left.isNotEmpty()) gather(account, gone = left)
    }

    private suspend fun ring(account: String, messenger: Messenger, chat: Chat, news: List<Message>): Boolean {
        if (!permitted()) return false
        // As long as the notification is up, what comes later is added to it.
        val from = ours(account).firstOrNull { it.tag == tag(account, chat.id) && it.id == ID }?.notification?.extras?.getLong(FROM)?.takeIf { it > 0 } ?: news.first().ts
        val messages = withTimeoutOrNull(5_000) { messenger.messages(chat.id, READ_BACK).first() }.orEmpty()
        post(account, messenger, chat, News.loud(chat, News.shown(messages, from), app.settings.value.tell).ifEmpty { news.takeLast(1) }, from, loud = true)
        return true
    }

    private suspend fun post(account: String, messenger: Messenger, chat: Chat, messages: List<Message>, from: Long, loud: Boolean) {
        val tell = app.settings.value.tell
        val wanted = (if (chat.group) messages.map { it.face } else emptyList()) + chat.picture
        // A message must not wait for a picture. Those that take longer come in afterwards.
        val faces = wanted.distinct().filter { it.isNotEmpty() }.associateWith { Faces.of(app, it, if (loud) 700 else 8_000) }
        val face = faces[chat.picture] ?: Faces.of(app, chat.spare, if (loud) 300 else 8_000)
        val style = NotificationCompat.MessagingStyle(Person.Builder().setName(messenger.me.value.name.ifBlank { "You" }).build()).setGroupConversation(chat.group)
        if (chat.group) style.conversationTitle = chat.title
        fun person(message: Message): Person {
            val name = if (chat.group) message.sender.ifBlank { "Somebody" } else chat.title
            val square = (if (chat.group) faces[message.face] else face) ?: Faces.ball(if (chat.group) message.from else chat.id, name)
            return Person.Builder().setKey(message.from).setName(name).setIcon(IconCompat.createWithBitmap(Faces.round(square))).build()
        }
        if (tell.words) for (message in messages) style.addMessage(News.words(message), message.ts, person(message))
        else style.addMessage(News.hidden(messages.size), messages.last().ts, person(messages.last()))
        val answer = NotificationCompat.Action.Builder(null, "Reply", deed(ANSWER, account, chat.id, PendingIntent.FLAG_MUTABLE))
            .addRemoteInput(RemoteInput.Builder(WORDS).setLabel("Message").build()).setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY).setShowsUserInterface(false).build()
        val read = NotificationCompat.Action.Builder(null, "Mark as read", deed(READ, account, chat.id, PendingIntent.FLAG_IMMUTABLE))
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ).setShowsUserInterface(false).build()
        val notice = base(account, chat, face, messages.last().ts, loud).setStyle(style).setNumber(messages.size).addAction(answer).addAction(read)
            .setPublicVersion(plain(News.hidden(messages.size), messages.last().ts))
            .addExtras(Bundle().apply { putLong(FROM, from); putInt(SIGN, sign(chat, messages)) }).build()
        send(tag(account, chat.id), ID, notice, loud)
        gather(account, tag(account, chat.id))
        if (loud && (faces.values.any { it == null } || face == null && chat.picture.isNotEmpty())) app.scope.launch {
            // Fetched into the store of pictures, and then drawn, if nothing has changed meanwhile.
            val now = wanted.distinct().filter { it.isNotEmpty() && faces[it] == null }.count { Faces.of(app, it, 8_000) != null }
            val same = ours(account).any { it.tag == tag(account, chat.id) && it.id == ID && it.notification.extras.getInt(SIGN) == sign(chat, messages) }
            if (now > 0 && same) post(account, messenger, chat, messages, from, loud = false)
        }
    }

    /** What every notification about a chat has. */
    private fun base(account: String, chat: Chat, face: Bitmap?, at: Long, loud: Boolean): NotificationCompat.Builder {
        val square = face ?: Faces.ball(chat.id, chat.title)
        val id = shortcut(account, chat, square)
        return NotificationCompat.Builder(app, Channels.MESSAGES).setSmallIcon(R.drawable.bell).setLargeIcon(Faces.round(square)).setContentIntent(PendingIntent.getActivity(app, 0, way(account, chat.id), FLAGS)).setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE).setPriority(NotificationCompat.PRIORITY_HIGH).setWhen(at).setShowWhen(true)
            .setGroup("messages$account").setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN).setOnlyAlertOnce(!loud)
            // Android then takes it for a conversation: it stands above the others and can be made important, for one person alone.
            .setShortcutId(id).setLocusId(LocusIdCompat(id))
            // On a locked screen only the person's own setting decides whether the words are seen.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .apply { app.accounts.book.value.list.takeIf { it.size > 1 }?.firstOrNull { it.key == account }?.let { setSubText(it.me.name) } }
    }

    /** What a locked screen shows of it when it is not to show any words. No name either: the person has asked the phone for that. */
    private fun plain(words: String, at: Long): Notification =
        NotificationCompat.Builder(app, Channels.MESSAGES).setSmallIcon(R.drawable.bell).setContentTitle("Orbit").setContentText(words).setWhen(at).setShowWhen(true).build()

    private fun shortcut(account: String, chat: Chat, square: Bitmap): String {
        val id = tag(account, chat.id)
        val person = Person.Builder().setKey(chat.id).setName(chat.title).setIcon(IconCompat.createWithBitmap(Faces.round(square))).build()
        val info = ShortcutInfoCompat.Builder(app, id).setShortLabel(chat.short.ifBlank { chat.title }).setLongLabel(chat.title).setIcon(Faces.icon(square)).setIntent(way(account, chat.id))
            .setLongLived(true).setIsConversation().setLocusId(LocusIdCompat(id)).setPerson(person).build()
        runCatching { ShortcutManagerCompat.pushDynamicShortcut(app, info) }.onFailure { app.note("No shortcut for a chat: ${it.javaClass.simpleName}") }
        return id
    }

    @Suppress("DEPRECATION") // Android goes by the category alone, but the systems of some makers still look at these.
    private fun send(tag: String, id: Int, notice: Notification, loud: Boolean) {
        if (loud) {
            notice.sound = Channels.SOUND
            notice.vibrate = Channels.PATTERN
            notice.defaults = Notification.DEFAULT_LIGHTS
        }
        val listening = if (loud && app.settings.value.tell.own) chime.Listening() else null
        runCatching { manager.notify(tag, id, notice) }.onFailure { app.note("A notification could not be shown: ${it.javaClass.simpleName}") }
        if (listening != null) app.scope.launch { awake { step(listening) } }
    }

    /** Orbit's own sound, where the phone was listened to and stayed silent. Another app that plays one at this moment counts as well. */
    private suspend fun step(listening: Chime.Listening) =
        chime.ring(Sound.own(app.settings.value.tell, Channels.phone(app, true), listening.end(), chime.quiet()))

    /** One line above several chats. It makes no sound itself, and it takes the others with it when it goes, so it stays until the last one has gone. */
    private fun gather(account: String, just: String? = null, gone: Set<Pair<String, Int>> = emptySet()) {
        val all = ours(account).filter { (it.tag to it.id) !in gone } // Android takes a moment to forget them
        val chats = all.filter { it.id != SUM }.mapTo(HashSet()) { chatOf(it.tag) } + listOfNotNull(just?.let(::chatOf))
        val tag = "$account/"
        if (chats.isEmpty()) return manager.cancel(tag, SUM)
        if (chats.size < 2 && all.none { it.id == SUM }) return
        val open = PendingIntent.getActivity(app, 0, Intent(app, MainActivity::class.java), FLAGS)
        val words = "New in ${chats.size} chats"
        if (!permitted()) return
        manager.notify(
            tag, SUM,
            NotificationCompat.Builder(app, Channels.MESSAGES).setSmallIcon(R.drawable.bell).setContentTitle("Orbit").setContentText(words).setStyle(NotificationCompat.InboxStyle().setSummaryText(words))
                .setGroup("messages$account").setGroupSummary(true).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN).setOnlyAlertOnce(true).setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE).setContentIntent(open).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build(),
        )
    }

    // ---- Reactions to one's own messages ----

    private suspend fun hearts(account: String, messenger: Messenger, chats: List<Chat>, floor: Long, on: Boolean) {
        val tell = app.settings.value.tell
        val key = "$account/hearts"
        val shown = ours(account).filter { it.id == LOVED }
        if (!tell.reactions && shown.isEmpty()) return
        val since = maxOf(memory.value.since, memory.value.told[key] ?: 0, floor)
        val all = messenger.reacted(minOf(since, shown.minOfOrNull { it.notification.extras.getLong(FROM) - 1 } ?: since))
        for (one in shown) {
            val chat = chatOf(one.tag)
            // Taken back, seen in the chat, or answered.
            val seen = open.value == Wanted(account, chat) && app.looking.value
            if (seen || all.none { it.chat == chat && it.ts >= one.notification.extras.getLong(FROM) }) {
                manager.cancel(one.tag, LOVED)
                gather(account, gone = setOf(one.tag to LOVED))
            }
        }
        val news = all.filter { it.ts > since }
        if (news.isEmpty()) return
        if (tell.reactions) for ((id, list) in news.groupBy { it.chat }) {
            val chat = chats.firstOrNull { it.id == id && !it.muted } ?: continue
            if (!app.looking.value) { if (on) awake { love(account, messenger, chat, list) } }
            else if (list.last().ts >= lookedAt - 3_000 && open.value != Wanted(account, id)) {
                val last = list.last()
                val words = if (tell.words) News.words(last) else "Reacted to your message"
                show(Fresh(account, chat, if (chat.group && last.name.isNotEmpty()) "${last.name}: $words" else words, System.currentTimeMillis()))
            }
        }
        memory.update { it.with(key, news.last().ts) }
    }

    private suspend fun love(account: String, messenger: Messenger, chat: Chat, list: List<Reacted>) {
        if (!permitted()) return
        val tell = app.settings.value.tell
        val face = Faces.of(app, chat.picture, 700) ?: Faces.of(app, chat.spare, 300)
        val style = NotificationCompat.MessagingStyle(Person.Builder().setName(messenger.me.value.name.ifBlank { "You" }).build()).setGroupConversation(chat.group)
        if (chat.group) style.conversationTitle = chat.title
        for (one in if (tell.words) list.takeLast(4) else list.takeLast(1)) {
            val name = if (chat.group) one.name.ifBlank { "Somebody" } else chat.title
            val square = (if (chat.group) Faces.of(app, one.picture, 700) else face) ?: Faces.ball(one.from, name)
            style.addMessage(if (tell.words) News.words(one) else "Reacted to your message", one.ts, Person.Builder().setKey(one.from).setName(name).setIcon(IconCompat.createWithBitmap(Faces.round(square))).build())
        }
        val tag = tag(account, chat.id) + HEART
        val notice = base(account, chat, face, list.last().ts, loud = true).setStyle(style).setPublicVersion(plain("New reaction", list.last().ts))
            .addExtras(Bundle().apply { putLong(FROM, list.first().ts) }).build()
        send(tag, LOVED, notice, loud = true)
        gather(account, tag)
    }

    // ---- While Orbit is open ----

    private fun said(chat: Chat, message: Message): String {
        val words = if (app.settings.value.tell.words) News.words(message) else News.hidden(1)
        return if (chat.group && message.sender.isNotEmpty()) "${message.sender}: $words" else words
    }

    private fun show(one: Fresh) {
        fresh.value = one
        if (app.settings.value.tell.soft) chime.soft()
    }

    // ---- Trying it out ----

    /** Shows how a message will arrive. Tells whether the phone made a sound for it, or null if it is set to make none. */
    suspend fun test(): Boolean? = awake {
        if (!permitted()) return@awake null
        val person = Person.Builder().setName("Orbit").setIcon(IconCompat.createWithBitmap(Faces.round(Faces.ball("orbit", "Orbit")))).build()
        val style = NotificationCompat.MessagingStyle(Person.Builder().setName("You").build()).addMessage("It works. This is how a message will reach you.", System.currentTimeMillis(), person)
        val notice = NotificationCompat.Builder(app, Channels.MESSAGES).setSmallIcon(R.drawable.bell).setStyle(style).setAutoCancel(true).setTimeoutAfter(10 * 60_000).setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH).setContentIntent(PendingIntent.getActivity(app, 0, Intent(app, MainActivity::class.java), FLAGS)).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(plain("New message", System.currentTimeMillis())).build()
        manager.cancel(TEST)
        val fit = Sound.fit(chime.quiet())
        val listening = chime.Listening()
        runCatching { manager.notify(TEST, notice) }
        val heard = listening.end()
        app.note("Test notification: sound heard $heard, phone is set to $fit, ${report()}")
        if (!heard) chime.ring(Sound.own(app.settings.value.tell, Channels.phone(app, true), false, chime.quiet()))
        if (heard) true else if (fit == Noise.RING && Channels.phone(app, true).sounds) false else null
    }

    /** For the technical log. */
    fun report(): String = Channels.phone(app, app.settings.value.notify).run { "category: banner $pops, sound $sounds, vibration $shakes, locked screen $locked, calls over it $rings, own sound ${app.settings.value.tell.own}, up ${ours().size}" }

    // ---- Small parts ----

    private suspend fun <T> awake(work: suspend () -> T): T {
        val lock = app.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "orbit:bell")
        lock.acquire(20_000)
        try {
            return work()
        } finally {
            if (lock.isHeld) lock.release()
        }
    }

    private fun permitted() = app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Changes when anything that can be seen does, but not when only a picture has another address. */
    private fun sign(chat: Chat, messages: List<Message>): Int = listOf(chat.title, app.settings.value.tell.words, messages.map { listOf(it.id, it.sender, News.words(it)) }).hashCode()

    private fun ours(account: String? = null): List<StatusBarNotification> =
        runCatching { manager.activeNotifications }.getOrDefault(emptyList()).filter { it.tag != null && '/' in it.tag && (account == null || it.tag.substringBefore('/') == account) }

    private fun way(account: String, chat: String): Intent =
        Intent(app, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(address(account, chat)).putExtra(ACCOUNT, account).putExtra(CHAT, chat)

    private fun deed(what: String, account: String, chat: String, flag: Int) = PendingIntent.getBroadcast(
        app, 0, Intent(app, DeedReceiver::class.java).setAction(what).setData(address(account, chat)).putExtra(ACCOUNT, account).putExtra(CHAT, chat),
        flag or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun quiet(account: String, chat: String) {
        manager.cancel(tag(account, chat), ID)
        if (ours(account).none { it.id != SUM && (it.tag != tag(account, chat) || it.id != ID) }) manager.cancel("$account/", SUM)
    }

    /** An answer that was given in a notification and did not get through. Nobody would see it otherwise. */
    suspend fun unsent(account: String, chat: String, words: String) {
        val one = app.accounts.messenger(account).chats.value.orEmpty().firstOrNull { it.id == chat } ?: Chat(chat)
        if (!permitted()) return
        val notice = base(account, one, Faces.of(app, one.picture, 3_000), System.currentTimeMillis(), loud = true).setContentTitle("Not sent to ${one.title}").setContentText(if (app.settings.value.tell.words) words else "Tap to try again")
            .setPublicVersion(plain("A message was not sent", System.currentTimeMillis())).build()
        send(tag(account, chat) + "/unsent", UNSENT, notice, loud = true)
        gather(account, tag(account, chat))
    }

    /** Round, as people are everywhere in Orbit. */
    suspend fun picture(address: String): Bitmap? = Faces.of(app, address, 4_000)?.let(Faces::round)

    companion object {
        const val ACCOUNT = "account"
        const val CHAT = "chat"
        const val WORDS = "words"
        const val ANSWER = "answer"
        const val READ = "read"
        private const val ID = 2
        private const val LOVED = 3
        private const val SUM = 4
        private const val TEST = 5
        private const val UNSENT = 6
        private const val HEART = "/heart"
        private const val FROM = "orbit.from"
        private const val SIGN = "orbit.sign"
        private const val READ_BACK = 16
        private const val KEPT = 60 * 24 * 60 * 60_000L
        private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

        private fun tag(account: String, chat: String) = "$account/$chat"
        private fun chatOf(tag: String) = tag.substringAfter('/').substringBefore('/')

        /** Android tells two of these apart by their address only. */
        private fun address(account: String, chat: String): Uri = Uri.Builder().scheme("orbit").authority("chat").appendPath("a$account").appendPath(chat).build()

        fun allowed(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
}
