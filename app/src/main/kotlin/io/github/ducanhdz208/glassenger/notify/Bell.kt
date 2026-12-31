package io.github.ducanhdz208.glassenger.notify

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
import io.github.ducanhdz208.glassenger.BubbleActivity
import io.github.ducanhdz208.glassenger.MainActivity
import io.github.ducanhdz208.glassenger.GlassengerApp
import io.github.ducanhdz208.glassenger.R
import io.github.ducanhdz208.glassenger.Wanted
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Curtain
import io.github.ducanhdz208.glassenger.core.Ear
import io.github.ducanhdz208.glassenger.core.Link
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Messenger
import io.github.ducanhdz208.glassenger.core.News
import io.github.ducanhdz208.glassenger.core.Noise
import io.github.ducanhdz208.glassenger.core.Reacted
import io.github.ducanhdz208.glassenger.core.Sight
import io.github.ducanhdz208.glassenger.core.Sound
import io.github.ducanhdz208.glassenger.core.Tells
import io.github.ducanhdz208.glassenger.core.Told
import io.github.ducanhdz208.glassenger.core.of
import io.github.ducanhdz208.glassenger.data.JsonStore
import io.github.ducanhdz208.glassenger.ui.LIKE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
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
import java.time.LocalTime
import java.util.concurrent.ConcurrentHashMap

/** Something that came in while Glassenger is open, for the banner at the top. */
data class Fresh(val account: String, val chat: Chat, val words: String, val at: Long)

/**
 * Announces new messages: by a notification while nobody is looking at the app, and by a banner in it otherwise. See [Sight] for bubbles.
 * While the app lock is shut a notification only says that something came, see [Curtain].
 */
class Bell(private val app: GlassengerApp) {

    private val memory = JsonStore(File(app.filesDir, "told.json"), Told.serializer(), Told(), app.scope)
    private val manager = NotificationManagerCompat.from(app)
    val chime = Chime(app)

    /** The chat that is on the screen. What is said there needs no banner. */
    val open = MutableStateFlow<Wanted?>(null)
    val fresh = MutableStateFlow<Fresh?>(null)

    /** Whether the page is up that goes through everything a notification needs. */
    val setup = MutableStateFlow(false)

    private val ears = ConcurrentHashMap<String, Ear>()

    /** Held while something goes up, so that nothing with names or words gets past [draw]. */
    private val curtain = Any()

    @Volatile
    private var lookedAt = System.currentTimeMillis()

    /** What of Glassenger the person sees at this moment. A page that was just left is seen by nobody, and neither is one below the app lock. */
    private fun sight(): Sight = app.front.value.sight(open.value?.let { tag(it.account, it.chat) }, app.lock.veils())

    init {
        Channels.make(app)
    }

    /** Whether notifications come silently at this hour, because the person wants quiet. */
    private fun hushed() = app.settings.value.tell.hushedAt(LocalTime.now().hour)

    /** From now on. What came before is no news. */
    fun begin() = memory.update { Told(since = System.currentTimeMillis()) }

    /** What is up of messages and reactions of an account whose notifications are off goes. */
    fun end() {
        for (shown in ours()) if ((shown.id == ID || shown.id == LOVED) && !announces(shown.tag.substringBefore('/'))) manager.cancel(shown.tag, shown.id)
    }

    /** Whether the messages of this account are told by notifications. */
    private fun announces(account: String) = app.settings.value.of(account).notify

    /** Runs as long as Glassenger does, for every account. */
    suspend fun run() {
        if (memory.value.since == 0L) begin()
        for (shown in ours()) if (shown.id == SUM) manager.cancel(shown.tag, SUM)
        app.scope.launch { app.lock.veiled.collect { if (it) draw() } } // at once, also for what a process before this one has put up
        app.scope.launch { app.paged.collect { if (it) lookedAt = System.currentTimeMillis() } } // banners are only for what comes from now on
        delay(2_000) // somebody may just be opening the app
        app.accounts.book.map { book -> book.list.filter { it.me.id.isNotEmpty() }.map { it.key } }.distinctUntilChanged().collectLatest { accounts ->
            tidy(accounts)
            coroutineScope {
                for (account in accounts) launch {
                    val messenger = app.accounts.messenger(account)
                    // With the lock open again, what was bare gets its words back.
                    val notifies = app.settings.state.map { it.of(account).notify }.distinctUntilChanged()
                    val screen = combine(app.front, app.floating, open, app.lock.veiled, notifies) { _, _, _, _, _ -> }
                    combine(messenger.chats.filterNotNull(), messenger.arrivals.onStart { emit(0L) }, app.looking, messenger.link, screen) { chats, _, _, _, _ -> chats }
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
        Snaps.tidy(app, accounts)
        Channels.forget(app, gone)
        memory.update { told -> told.without(gone).let { it.copy(told = it.told.filterValues { at -> at > System.currentTimeMillis() - KEPT }) } }
    }

    private suspend fun follow(account: String, messenger: Messenger, chats: List<Chat>, settled: Boolean = false) {
        val on = announces(account)
        if (!on && !sight().there) return
        val tell = app.settings.value.tell
        val now = System.currentTimeMillis()
        val floor = listen(account, messenger.link.value, now)
        if (on) refresh(account, messenger, chats)
        var late = false
        for (chat in chats) {
            val key = tag(account, chat.id)
            if (!News.mayRing(chat, memory.value, key, floor)) continue
            // Nothing in it may ring, so it is done with without asking for its messages.
            if (News.silenced(chat, tell)) {
                memory.update { it.with(key, chat.activity) }
                continue
            }
            // An encrypted message may be announced in the list before it is here itself. Then it rings when it is.
            val messages = withTimeoutOrNull(5_000) { messenger.messages(chat.id, READ_BACK).first() }.orEmpty()
            val news = News.loud(chat, News.of(messages, memory.value, key, floor), tell)
            val upTo = maxOf(news.lastOrNull()?.ts ?: 0, if (News.isHere(chat, messages)) chat.activity else 0)
            // Asked for now: the app may have been left while the messages were read.
            if (news.isNotEmpty()) when (sight().tells(key)) {
                Tells.NOTHING -> Unit
                Tells.BANNER -> if (news.last().ts >= lookedAt - 3_000) show(Fresh(account, chat, said(chat, news.last()), now))
                Tells.NOTIFICATION -> {
                    if (!on) continue
                    if (!settled && News.isLate(news, now)) { late = true; continue }
                    if (!awake { ring(account, messenger, chat, news) }) continue
                }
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
        for (shown in ours(account)) {
            // Whoever is in the chat sees there what was not sent, and who has called.
            if ((shown.id == UNSENT || shown.id == MISSED) && sight().reads(tag(account, chatOf(shown.tag)))) {
                manager.cancel(shown.tag, shown.id)
            }
            if (shown.id != ID) continue
            // Kept for its bubble alone. Android takes it away with the bubble when that goes for good: until then it may wait among the older
            // ones, where there is no flag to tell. Only where the phone has no bubbles any more it is of no use at all.
            if (kept(shown)) {
                if (!Bubbles.allowed(app)) manager.cancel(shown.tag, ID)
                continue
            }
            val chat = unread[shown.tag]
            val from = shown.notification.extras.getLong(FROM)
            val messages = if (chat == null) emptyList() else withTimeoutOrNull(5_000) { messenger.messages(chat.id, READ_BACK).first() } ?: continue
            val now = if (chat == null) emptyList() else News.loud(chat, News.shown(messages, from), app.settings.value.tell)
            if (chat == null || now.isEmpty()) {
                settle(account, messenger, chats.firstOrNull { tag(account, it.id) == shown.tag }, shown)
            } else if (sign(chat, now) != shown.notification.extras.getInt(SIGN)) post(account, messenger, chat, now, from, loud = false)
        }
    }

    private suspend fun ring(account: String, messenger: Messenger, chat: Chat, news: List<Message>): Boolean {
        if (!permitted()) return false
        // As long as the notification is up, what comes later is added to it.
        val from = ours(account).firstOrNull { it.tag == tag(account, chat.id) && it.id == ID && !kept(it) }?.notification?.extras?.getLong(FROM)?.takeIf { it > 0 } ?: news.first().ts
        val messages = withTimeoutOrNull(5_000) { messenger.messages(chat.id, READ_BACK).first() }.orEmpty()
        val call = news.any { it.kind == Message.CALL }
        // The notification of the chat tells of it now.
        if (call) manager.cancel(tag(account, chat.id) + MISSED_END, MISSED)
        // Where calls are muted, one that was not taken is no reason for a sound.
        val quietly = chat.callsMuted && news.all { it.kind == Message.CALL }
        post(account, messenger, chat, News.loud(chat, News.shown(messages, from), app.settings.value.tell).ifEmpty { news.takeLast(1) }, from, loud = !quietly)
        return true
    }

    private suspend fun post(account: String, messenger: Messenger, chat: Chat, messages: List<Message>, from: Long, loud: Boolean) {
        if (app.lock.veils()) return postBare(account, chat, messages, from, loud)
        val tell = app.settings.value.tell
        val wanted = (if (chat.group) messages.map { it.face } else emptyList()) + chat.picture
        // A message must not wait for a picture. Those that take longer come in afterwards.
        val faces = wanted.distinct().filter { it.isNotEmpty() }.associateWith { Faces.of(app, it, if (loud) 700 else 8_000) }
        val face = faces[chat.picture] ?: Faces.of(app, chat.spare, if (loud) 300 else 8_000)
        val picture = messages.last().takeIf { tell.words && Snaps.has(it) }?.let { app.scope.async { Snaps.of(app, messenger, account, chat.id, it) } }
        val snap = picture?.let { withTimeoutOrNull(if (loud) 700 else 8_000) { it.await() } }
        val style = NotificationCompat.MessagingStyle(Person.Builder().setName(messenger.me.value.name.ifBlank { "You" }).build()).setGroupConversation(chat.group)
        if (chat.group) style.conversationTitle = chat.title
        fun person(message: Message): Person {
            val name = if (chat.group) message.sender.ifBlank { "Somebody" } else chat.title
            val square = (if (chat.group) faces[message.face] else face) ?: Faces.ball(if (chat.group) message.from else chat.id, name)
            return Person.Builder().setKey(message.from).setName(name).setIcon(IconCompat.createWithBitmap(Faces.round(square))).build()
        }
        if (tell.words) for (message in messages) {
            val line = NotificationCompat.MessagingStyle.Message(News.words(message), message.ts, person(message))
            if (message === messages.last()) snap?.let { line.setData("image/jpeg", it) }
            style.addMessage(line)
        }
        else style.addMessage(News.hidden(messages.size), messages.last().ts, person(messages.last()))
        // What somebody has swiped away while its bubble stays does not come back for a small change.
        val hidden = !loud && ours(account).any { it.tag == tag(account, chat.id) && it.id == ID && it.notification.bubbleMetadata?.isNotificationSuppressed == true }
        val notice = base(account, chat, face, messages.last().ts, loud).setStyle(style).setNumber(messages.size).deeds(account, chat)
            .setPublicVersion(plain(News.hidden(messages.size), messages.last().ts))
            .addExtras(Bundle().apply { putLong(FROM, from); putInt(SIGN, sign(chat, messages)) })
            .apply { if (tell.bubbles) setBubbleMetadata(bubble(account, chat, face, open = false, quiet = hidden)) }.build()
        // The lock may have shut while the pictures were fetched.
        if (!send(tag(account, chat.id), ID, notice, loud)) return postBare(account, chat, messages, from, loud)
        val later = picture != null && snap == null
        if (loud && (later || faces.values.any { it == null } || face == null && chat.picture.isNotEmpty())) app.scope.launch {
            // Fetched into the store of pictures, and then drawn, if nothing has changed meanwhile.
            val now = wanted.distinct().filter { it.isNotEmpty() && faces[it] == null }.count { Faces.of(app, it, 8_000) != null }
            val came = later && withTimeoutOrNull(60_000) { picture?.await() } != null
            val same = ours(account).any { it.tag == tag(account, chat.id) && it.id == ID && it.notification.extras.getInt(SIGN) == sign(chat, messages) }
            if ((now > 0 || came) && same) post(account, messenger, chat, messages, from, loud = false)
        }
    }

    private fun postBare(account: String, chat: Chat, messages: List<Message>, from: Long, loud: Boolean) {
        draw() // whatever else is up has to follow, should the clock of the lock not have done that yet
        val words = Curtain.words(Curtain.About.MESSAGE, messages.size)
        send(tag(account, chat.id), ID, bare(account, chat.id, words, messages.size, messages.last().ts, from, sign(chat, messages), loud), loud, nameless = true)
    }

    /** All that a notification says while the app lock is shut. A tap still leads to the chat, once the lock is open. */
    private fun bare(account: String, chat: String, words: String, count: Int, at: Long, from: Long, sign: Int, loud: Boolean): Notification =
        NotificationCompat.Builder(app, Channels.MESSAGES).setSmallIcon(R.drawable.bell).setContentTitle("Glassenger").setContentText(words).setNumber(count).setWhen(at).setShowWhen(true)
            .setContentIntent(PendingIntent.getActivity(app, 0, way(account, chat), FLAGS)).setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE).setPriority(NotificationCompat.PRIORITY_HIGH).setOnlyAlertOnce(!loud).setSilent(!loud || hushed())
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(plain(words, at))
            .addExtras(Bundle().apply { putLong(FROM, from); putInt(SIGN, sign); putBoolean(VEILED, true) }).build()

    /** Takes names, words and faces out of all that is up, without a sound, once the app lock has shut. */
    fun draw() = synchronized(curtain) {
        if (!app.lock.veils()) return@synchronized
        for (shown in ours()) {
            val up = shown.notification
            if (up.extras.getBoolean(VEILED)) continue
            val about = when (shown.id) {
                ID -> Curtain.About.MESSAGE
                LOVED -> Curtain.About.REACTION
                UNSENT -> Curtain.About.UNSENT
                MISSED -> Curtain.About.CALL
                else -> continue
            }
            val words = Curtain.over(about, up.number, kept(shown), up.bubbleMetadata?.isNotificationSuppressed == true)
            // Taken down first, which also ends its bubble. Should Android refuse the new one, nothing is left rather than what was there.
            manager.cancel(shown.tag, shown.id)
            if (words == null) continue
            val notice = bare(shown.tag.substringBefore('/'), chatOf(shown.tag), words, up.number, up.`when`, up.extras.getLong(FROM), 0, loud = false)
            runCatching { manager.notify(shown.tag, shown.id, notice) }.onFailure { app.note("A notification could not be shown: ${it.javaClass.simpleName}") }
        }
        // The shortcuts of chats have names and faces too, in the launcher and in the share sheet. They come back with the next look.
        runCatching { ShortcutManagerCompat.removeAllDynamicShortcuts(app) }
        Unit
    }

    /** Nothing of an account that has logged out stays up or in mind. [left] are those that stay. */
    fun forget(account: String, left: List<String>) {
        synchronized(curtain) { for (shown in ours(account)) manager.cancel(shown.tag, shown.id) }
        ears.remove(account)
        if (fresh.value?.account == account) fresh.value = null
        tidy(left)
    }

    /** What every notification about a chat has. */
    private fun base(account: String, chat: Chat, face: Bitmap?, at: Long, loud: Boolean): NotificationCompat.Builder {
        val square = face ?: Faces.ball(chat.id, chat.title)
        val id = shortcut(account, chat, square)
        return NotificationCompat.Builder(app, Channels.MESSAGES).setSmallIcon(R.drawable.bell).setLargeIcon(Faces.round(square)).setContentIntent(PendingIntent.getActivity(app, 0, way(account, chat.id), FLAGS)).setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE).setPriority(NotificationCompat.PRIORITY_HIGH).setWhen(at).setShowWhen(true)
            .setOnlyAlertOnce(!loud).setSilent(hushed())
            // Android then takes it for a conversation: it stands above the others and can be made important, for one person alone.
            .setShortcutId(id).setLocusId(LocusIdCompat(id))
            // On a locked screen only the person's own setting decides whether the words are seen.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .apply { app.accounts.book.value.list.takeIf { it.size > 1 }?.firstOrNull { it.key == account }?.let { setSubText(it.me.name) } }
    }

    /** What a locked screen shows of it when it is not to show any words. No name either: the person has asked the phone for that. */
    private fun plain(words: String, at: Long): Notification =
        NotificationCompat.Builder(app, Channels.MESSAGES).setSmallIcon(R.drawable.bell).setContentTitle("Glassenger").setContentText(words).setWhen(at).setShowWhen(true).build()

    /** Answering, and the chat's own emoji, which a locked phone asks to be unlocked for. */
    private fun NotificationCompat.Builder.deeds(account: String, chat: Chat): NotificationCompat.Builder {
        val emoji = app.looks.all.value[app.looks.key(account, chat.id)]?.emoji.orEmpty().ifEmpty { chat.emoji.ifEmpty { LIKE } }
        val answer = NotificationCompat.Action.Builder(null, "Reply", deed(ANSWER, account, chat.id, PendingIntent.FLAG_MUTABLE)).setAuthenticationRequired(true)
            .addRemoteInput(RemoteInput.Builder(WORDS).setLabel("Message").build()).setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY).setShowsUserInterface(false).build()
        val like = NotificationCompat.Action.Builder(null, emoji, deed(LIKED, account, chat.id, PendingIntent.FLAG_IMMUTABLE, emoji)).setAuthenticationRequired(true).setShowsUserInterface(false).build()
        val read = NotificationCompat.Action.Builder(null, "Mark as read", deed(READ, account, chat.id, PendingIntent.FLAG_IMMUTABLE)).setAuthenticationRequired(true)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ).setShowsUserInterface(false).build()
        return addAction(answer).addAction(like).addAction(read)
    }

    // ---- Bubbles ----

    /** Android takes a bubble away together with its notification. So that of a chat with a bubble stays, hidden, once it is read. */
    private suspend fun settle(account: String, messenger: Messenger, chat: Chat?, shown: StatusBarNotification) {
        if (chat != null && app.settings.value.tell.bubbles && !app.lock.veils() && floats(account, shown)) hide(account, messenger, chat, open = false)
        else manager.cancel(shown.tag, shown.id)
    }

    /**
     * Posts the notification of a chat so that nobody sees or hears it, only its bubble. It has the latest of the chat in it, for
     * Android would not take it for a conversation otherwise.
     */
    private suspend fun hide(account: String, messenger: Messenger, chat: Chat, open: Boolean) {
        if (!permitted() || app.lock.veils()) return
        val tell = app.settings.value.tell
        val face = Faces.of(app, chat.picture, 700) ?: Faces.of(app, chat.spare, 300)
        val last = withTimeoutOrNull(3_000) { messenger.messages(chat.id, READ_BACK).first() }.orEmpty().filter { it.kind != Message.INFO }.takeLast(3)
        val style = NotificationCompat.MessagingStyle(Person.Builder().setName(messenger.me.value.name.ifBlank { "You" }).build()).setGroupConversation(chat.group)
        if (chat.group) style.conversationTitle = chat.title
        fun person(id: String, name: String) = Person.Builder().setKey(id).setName(name).setIcon(IconCompat.createWithBitmap(Faces.round(face ?: Faces.ball(chat.id, chat.title)))).build()
        for (message in last) style.addMessage(if (tell.words) News.words(message) else News.hidden(1), message.ts, if (message.mine) null else person(message.from, if (chat.group) message.sender.ifBlank { "Somebody" } else chat.title))
        if (last.isEmpty()) style.addMessage("Open the chat", System.currentTimeMillis(), person(chat.id, chat.title))
        val at = last.lastOrNull()?.ts ?: System.currentTimeMillis()
        val notice = base(account, chat, face, at, loud = false).setStyle(style).deeds(account, chat).setSilent(true)
            .setPublicVersion(plain("Chat", at)).addExtras(Bundle().apply { putBoolean(QUIET, true) })
            .setBubbleMetadata(bubble(account, chat, face, open, quiet = true)).build()
        synchronized(curtain) {
            if (app.lock.veils()) return draw() // shut meanwhile, and a shortcut was made just now
            runCatching { manager.notify(tag(account, chat.id), ID, notice) }.onFailure { app.note("A bubble could not be shown: ${it.javaClass.simpleName}") }
        }
    }

    /**
     * Opens a chat as a bubble because the person has asked for it. Android lets it open by itself only while Glassenger is in front.
     * Null when it is on its way, otherwise what to tell the person.
     */
    fun float(account: String, chat: Chat): String? {
        if (!permitted() || !allowed(app)) return "Allow notifications for Glassenger first"
        if (!app.settings.value.tell.bubbles) return "Chat bubbles are off in the notification settings"
        if (!Bubbles.allowed(app)) return "Your phone has bubbles switched off for Glassenger"
        app.scope.launch { hide(account, app.accounts.messenger(account), chat, open = true) }
        return null
    }

    /** Bubbles were switched off: what waits to be read stays, without one. */
    fun unfloat() {
        for (shown in ours()) when {
            shown.id != ID -> Unit
            kept(shown) -> manager.cancel(shown.tag, ID)
            shown.notification.bubbleMetadata != null -> runCatching {
                manager.notify(shown.tag, ID, Notification.Builder.recoverBuilder(app, shown.notification).setBubbleMetadata(null).setOnlyAlertOnce(true).build())
            }
        }
    }

    /** Whether this chat has a bubble. For a moment after its notification was posted Android does not say so yet. */
    private fun floats(account: String, shown: StatusBarNotification): Boolean = shown.notification.bubbleMetadata != null && Bubbles.allowed(app) &&
        (shown.notification.flags and Notification.FLAG_BUBBLE != 0 || System.currentTimeMillis() - shown.postTime < SETTLING || Wanted(account, chatOf(shown.tag)) in app.floating.value)

    /** Whether a notification is only there for its bubble, and announces nothing. */
    private fun kept(shown: StatusBarNotification) = shown.notification.extras.getBoolean(QUIET)

    /** Makes of the notification of a chat one that Android can show as a bubble. */
    private fun bubble(account: String, chat: Chat, face: Bitmap?, open: Boolean, quiet: Boolean): NotificationCompat.BubbleMetadata {
        val intent = Intent(app, BubbleActivity::class.java).setAction(Intent.ACTION_VIEW).setData(address(account, chat.id)).putExtra(ACCOUNT, account).putExtra(CHAT, chat.id)
        // Android puts into it where the bubble is shown, so it must be open to that.
        val way = PendingIntent.getActivity(app, 0, intent, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.BubbleMetadata.Builder(way, Faces.icon(face ?: Faces.ball(chat.id, chat.title))).setDesiredHeight(600).setAutoExpandBubble(open).setSuppressNotification(open || quiet).build()
    }

    private fun shortcut(account: String, chat: Chat, square: Bitmap): String {
        val id = tag(account, chat.id)
        val person = Person.Builder().setKey(chat.id).setName(chat.title).setIcon(IconCompat.createWithBitmap(Faces.round(square))).build()
        val info = ShortcutInfoCompat.Builder(app, id).setShortLabel(chat.short.ifBlank { chat.title }).setLongLabel(chat.title).setIcon(Faces.icon(square)).setIntent(way(account, chat.id))
            .setLongLived(true).setIsConversation().setLocusId(LocusIdCompat(id)).setPerson(person).setCategories(setOf(io.github.ducanhdz208.glassenger.share.SEND_TARGET)).build()
        runCatching { ShortcutManagerCompat.pushDynamicShortcut(app, info) }.onFailure { app.note("No shortcut for a chat: ${it.javaClass.simpleName}") }
        return id
    }

    /** False when the lock has shut in the meantime: then only what is [nameless] may still go up. */
    @Suppress("DEPRECATION") // Android goes by the category alone, but the systems of some makers still look at these.
    private fun send(tag: String, id: Int, notice: Notification, loud: Boolean, nameless: Boolean = false): Boolean = synchronized(curtain) {
        if (!nameless && app.lock.veils()) return@synchronized false
        val heard = loud && !hushed()
        if (heard) {
            notice.sound = Channels.SOUND
            notice.vibrate = Channels.PATTERN
            notice.defaults = Notification.DEFAULT_LIGHTS
        }
        val listening = if (heard && app.settings.value.tell.own) chime.Listening() else null
        runCatching { manager.notify(tag, id, notice) }.onFailure { app.note("A notification could not be shown: ${it.javaClass.simpleName}") }
        if (listening != null) app.scope.launch { awake { step(listening, "${tag.substringBefore('/')}/${chatOf(tag)}") } }
        true
    }

    /** Glassenger's own sound, where the phone was listened to and stayed silent. Another app that plays one at this moment counts as well. */
    private suspend fun step(listening: Chime.Listening, conversation: String) =
        chime.ring(Sound.own(app.settings.value.tell, Channels.phone(app, true, conversation), listening.end(), chime.quiet()), conversation)

    /** Opens the phone's page on which this chat gets a sound and a vibration of its own. [chat] is of the account that is shown, or of [account]. */
    fun openTonesOf(chat: Chat, account: String = app.accounts.seat.value.key) {
        app.scope.launch(Dispatchers.Main) {
            Channels.make(app)
            val face = Faces.of(app, chat.picture, 700) ?: Faces.of(app, chat.spare, 300) ?: Faces.ball(chat.id, chat.title)
            val conversation = shortcut(account, chat, face)
            Channels.conversation(app, conversation, chat.title)
            Pages.conversation(app, conversation)
        }
    }

    // ---- Reactions to one's own messages ----

    private suspend fun hearts(account: String, messenger: Messenger, chats: List<Chat>, floor: Long, on: Boolean) {
        val tell = app.settings.value.tell
        val key = "$account/hearts"
        val shown = ours(account).filter { it.id == LOVED }
        if (!tell.reactions && shown.isEmpty()) return
        val since = maxOf(memory.value.since, memory.value.told[key] ?: 0, floor)
        val all = messenger.reacted(minOf(since, shown.minOfOrNull { it.notification.extras.getLong(FROM) - 1 } ?: since))
        val sight = sight()
        for (one in shown) {
            val chat = chatOf(one.tag)
            // Taken back, seen in the chat, or answered.
            val seen = sight.reads(tag(account, chat))
            if (seen || all.none { it.chat == chat && it.ts >= one.notification.extras.getLong(FROM) }) {
                manager.cancel(one.tag, LOVED)
            }
        }
        val news = all.filter { it.ts > since }
        if (news.isEmpty()) return
        if (tell.reactions) for ((id, list) in news.groupBy { it.chat }) {
            val chat = chats.firstOrNull { it.id == id && !it.muted } ?: continue
            val tells = sight.tells(tag(account, id))
            if (tells == Tells.NOTIFICATION) { if (on) awake { love(account, messenger, chat, list) } }
            else if (tells == Tells.BANNER && list.last().ts >= lookedAt - 3_000) {
                val last = list.last()
                val words = if (tell.words) News.words(last) else "Reacted to your message"
                show(Fresh(account, chat, if (chat.group && last.name.isNotEmpty()) "${last.name}: $words" else words, System.currentTimeMillis()))
            }
        }
        memory.update { it.with(key, news.last().ts) }
    }

    private suspend fun love(account: String, messenger: Messenger, chat: Chat, list: List<Reacted>) {
        if (!permitted()) return
        val tag = tag(account, chat.id) + HEART
        fun postBare() {
            draw()
            send(tag, LOVED, bare(account, chat.id, Curtain.words(Curtain.About.REACTION), 1, list.last().ts, list.first().ts, 0, loud = true), loud = true, nameless = true)
        }
        if (app.lock.veils()) return postBare()
        val tell = app.settings.value.tell
        val face = Faces.of(app, chat.picture, 700) ?: Faces.of(app, chat.spare, 300)
        val style = NotificationCompat.MessagingStyle(Person.Builder().setName(messenger.me.value.name.ifBlank { "You" }).build()).setGroupConversation(chat.group)
        if (chat.group) style.conversationTitle = chat.title
        for (one in if (tell.words) list.takeLast(4) else list.takeLast(1)) {
            val name = if (chat.group) one.name.ifBlank { "Somebody" } else chat.title
            val square = (if (chat.group) Faces.of(app, one.picture, 700) else face) ?: Faces.ball(one.from, name)
            style.addMessage(if (tell.words) News.words(one) else "Reacted to your message", one.ts, Person.Builder().setKey(one.from).setName(name).setIcon(IconCompat.createWithBitmap(Faces.round(square))).build())
        }
        val notice = base(account, chat, face, list.last().ts, loud = true).setStyle(style).setPublicVersion(plain("New reaction", list.last().ts))
            .addExtras(Bundle().apply { putLong(FROM, list.first().ts) }).build()
        if (!send(tag, LOVED, notice, loud = true)) postBare()
    }

    // ---- Calls that are only told ----

    /** A call that did not ring here: another one was on, or the calls of this chat are muted. It makes no sound. */
    suspend fun missed(account: String, chat: Chat, video: Boolean) {
        if (!permitted()) return
        val tag = tag(account, chat.id) + MISSED_END
        val at = System.currentTimeMillis()
        fun postBare() {
            draw()
            send(tag, MISSED, bare(account, chat.id, Curtain.words(Curtain.About.CALL), 1, at, at, 0, loud = false), loud = false, nameless = true)
        }
        if (app.lock.veils()) return postBare()
        val notice = base(account, chat, Faces.of(app, chat.picture, 700) ?: Faces.of(app, chat.spare, 300), at, loud = false)
            .setContentTitle(chat.title).setContentText(if (video) "Missed video call" else "Missed voice call")
            .setSilent(true).setPublicVersion(plain(Curtain.words(Curtain.About.CALL), at))
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL).setChannelId(Channels.MISSED).build()
        if (!send(tag, MISSED, notice, loud = false)) postBare()
    }

    // ---- While Glassenger is open ----

    private fun said(chat: Chat, message: Message): String {
        val words = if (app.settings.value.tell.words) News.words(message) else News.hidden(1)
        return if (chat.group && message.sender.isNotEmpty()) "${message.sender}: $words" else words
    }

    private fun show(one: Fresh) {
        fresh.value = one
        if (app.settings.value.tell.soft && !hushed()) chime.soft()
    }

    // ---- Trying it out ----

    /** Shows how a message will arrive. Tells whether the phone made a sound for it, or null if it is set to make none. */
    suspend fun test(): Boolean? = awake {
        if (!permitted()) return@awake null
        val person = Person.Builder().setName("Glassenger").setIcon(IconCompat.createWithBitmap(Faces.round(Faces.ball("glassenger", "Glassenger")))).build()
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
        val lock = app.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "glassenger:bell")
        lock.acquire(20_000)
        try {
            return work()
        } finally {
            if (lock.isHeld) lock.release()
        }
    }

    private fun permitted() = app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Changes when anything that can be seen does, but not when only a picture has another address. */
    private fun sign(chat: Chat, messages: List<Message>): Int =
        listOf(chat.title, app.settings.value.tell.words, app.lock.veils(), messages.map { listOf(it.id, it.sender, News.words(it)) }).hashCode()

    private fun ours(account: String? = null): List<StatusBarNotification> =
        runCatching { manager.activeNotifications }.getOrDefault(emptyList()).filter { it.tag != null && '/' in it.tag && (account == null || it.tag.substringBefore('/') == account) }

    private fun way(account: String, chat: String): Intent =
        Intent(app, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(address(account, chat)).putExtra(ACCOUNT, account).putExtra(CHAT, chat)

    private fun deed(what: String, account: String, chat: String, flag: Int, words: String = "") = PendingIntent.getBroadcast(
        app, 0, Intent(app, DeedReceiver::class.java).setAction(what).setData(address(account, chat)).putExtra(ACCOUNT, account).putExtra(CHAT, chat).putExtra(WORDS, words),
        flag or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** A button of the notification has seen to it. */
    suspend fun quiet(account: String, chat: String) {
        val up = ours(account)
        val shown = up.firstOrNull { it.tag == tag(account, chat) && it.id == ID }
        if (shown == null) manager.cancel(tag(account, chat), ID)
        else app.accounts.messenger(account).let { messenger -> settle(account, messenger, messenger.chats.value.orEmpty().firstOrNull { it.id == chat }, shown) }
    }

    /** An answer that was given in a notification and did not get through. Nobody would see it otherwise. */
    suspend fun unsent(account: String, chat: String, words: String) {
        val one = app.accounts.messenger(account).chats.value.orEmpty().firstOrNull { it.id == chat } ?: Chat(chat)
        if (!permitted()) return
        val tag = tag(account, chat) + "/unsent"
        fun postBare() {
            draw()
            send(tag, UNSENT, bare(account, chat, Curtain.words(Curtain.About.UNSENT), 1, System.currentTimeMillis(), 0, 0, loud = true), loud = true, nameless = true)
        }
        if (app.lock.veils()) return postBare()
        val notice = base(account, one, Faces.of(app, one.picture, 3_000), System.currentTimeMillis(), loud = true).setContentTitle("Not sent to ${one.title}").setContentText(if (app.settings.value.tell.words) words else "Tap to try again")
            .setPublicVersion(plain("A message was not sent", System.currentTimeMillis())).build()
        if (!send(tag, UNSENT, notice, loud = true)) postBare()
    }

    /** Round, as people are everywhere in Glassenger. */
    suspend fun picture(address: String): Bitmap? = Faces.of(app, address, 4_000)?.let(Faces::round)

    companion object {
        const val ACCOUNT = "account"
        const val CHAT = "chat"
        const val WORDS = "words"
        const val ANSWER = "answer"
        const val READ = "read"
        const val LIKED = "liked"
        private const val ID = 2
        private const val LOVED = 3
        /**
         * Up to 1.6.3 Glassenger put one line above several chats. When that went with the last message that was read, Android took away everything
         * below it, and with that the bubbles, also the one that had just been opened. Android puts several together by itself.
         */
        private const val SUM = 4
        private const val TEST = 5
        private const val UNSENT = 6
        private const val MISSED = 7
        private const val HEART = "/heart"
        private const val MISSED_END = "/missed"
        private const val FROM = "glassenger.from"
        private const val SIGN = "glassenger.sign"
        private const val QUIET = "glassenger.quiet"
        private const val VEILED = "glassenger.veiled"
        private const val READ_BACK = 16
        private const val SETTLING = 5_000L
        private const val KEPT = 60 * 24 * 60 * 60_000L
        private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

        private fun tag(account: String, chat: String) = "$account/$chat"
        private fun chatOf(tag: String) = tag.substringAfter('/').substringBefore('/')

        /** Android tells two of these apart by their address only. */
        private fun address(account: String, chat: String): Uri = Uri.Builder().scheme("glassenger").authority("chat").appendPath("a$account").appendPath(chat).build()

        fun allowed(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
}
