package io.github.ducanhdz208.orbit.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.graphics.drawable.IconCompat
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import io.github.ducanhdz208.orbit.MainActivity
import io.github.ducanhdz208.orbit.OrbitApp
import io.github.ducanhdz208.orbit.R
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Message
import io.github.ducanhdz208.orbit.core.Messenger
import io.github.ducanhdz208.orbit.core.News
import io.github.ducanhdz208.orbit.core.Told
import io.github.ducanhdz208.orbit.data.JsonStore
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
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

/** Announces new messages while nobody is looking at the app. */
class Bell(private val app: OrbitApp) {

    private val memory = JsonStore(File(app.filesDir, "told.json"), Told.serializer(), Told(), app.scope)
    private val manager = NotificationManagerCompat.from(app)

    init {
        val system = app.getSystemService(NotificationManager::class.java)
        system.createNotificationChannel(NotificationChannel(MESSAGES, "Messages", NotificationManager.IMPORTANCE_HIGH))
        system.createNotificationChannel(
            NotificationChannel(CONNECTION, "Connection", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Android shows this while Orbit waits for messages. It can be hidden here."
                setShowBadge(false)
            },
        )
    }

    /** From now on. What came before is no news. */
    fun begin() = memory.update { Told(since = System.currentTimeMillis()) }

    /** Runs as long as notifications are switched on, for every account. */
    suspend fun run() {
        if (memory.value.since == 0L) begin()
        delay(2_000) // somebody may just be opening the app
        app.accounts.book.map { book -> book.list.filter { it.me.id.isNotEmpty() }.map { it.key } }.distinctUntilChanged().collectLatest { accounts ->
            coroutineScope {
                for (account in accounts) launch {
                    val messenger = app.accounts.messenger(account)
                    combine(
                        messenger.chats.filterNotNull(),
                        messenger.arrivals.onStart { emit(0L) },
                        app.looking,
                    ) { chats, _, looking -> chats to looking }.collect { (chats, looking) -> follow(account, messenger, chats, looking) }
                }
            }
        }
    }

    private suspend fun follow(account: String, messenger: Messenger, chats: List<Chat>, looking: Boolean) {
        // What was read, here or in Messenger, needs no notification any more.
        val unread = chats.filter { it.unread }.mapTo(HashSet()) { tag(account, it.id) }
        for (shown in manager.activeNotifications) {
            val tag = shown.tag ?: continue
            if (tag.startsWith("$account/") && tag !in unread) manager.cancel(tag, ID)
        }
        for (chat in chats) {
            val key = tag(account, chat.id)
            if (!News.mayRing(chat, memory.value, key)) continue
            if (looking) {
                memory.update { it.with(key, chat.activity) }
                continue
            }
            // An encrypted message may be announced in the list before it is here itself. Then it rings when it is.
            val messages = withTimeoutOrNull(5_000) { messenger.messages(chat.id, 12).first() }.orEmpty()
            val news = News.of(messages, memory.value, key)
            if (news.isEmpty()) continue
            if (ring(account, messenger, chat, news)) memory.update { it.with(key, news.last().ts) }
        }
    }

    private suspend fun ring(account: String, messenger: Messenger, chat: Chat, news: List<Message>): Boolean {
        if (app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        val face = picture(chat.picture) ?: picture(chat.spare)
        val style = NotificationCompat.MessagingStyle(Person.Builder().setName(messenger.me.value.name.ifBlank { "You" }).build()).setGroupConversation(chat.group)
        if (chat.group) style.conversationTitle = chat.title
        for (message in news) {
            val name = if (chat.group) message.sender.ifBlank { "Somebody" } else chat.title
            val icon = if (chat.group) picture(message.face) else face
            style.addMessage(News.words(message), message.ts, Person.Builder().setKey(message.from).setName(name).apply { icon?.let { setIcon(IconCompat.createWithBitmap(it)) } }.build())
        }
        val tag = tag(account, chat.id)
        val answer = NotificationCompat.Action.Builder(null, "Reply", deed(ANSWER, account, chat.id, PendingIntent.FLAG_MUTABLE))
            .addRemoteInput(RemoteInput.Builder(WORDS).setLabel("Message").build()).setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY).setShowsUserInterface(false).build()
        val read = NotificationCompat.Action.Builder(null, "Mark as read", deed(READ, account, chat.id, PendingIntent.FLAG_IMMUTABLE))
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ).setShowsUserInterface(false).build()
        val open = PendingIntent.getActivity(
            app, 0, Intent(app, MainActivity::class.java).setData(address(account, chat.id)).putExtra(ACCOUNT, account).putExtra(CHAT, chat.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        manager.notify(
            tag, ID,
            NotificationCompat.Builder(app, MESSAGES).setSmallIcon(R.drawable.bell).setStyle(style).setLargeIcon(face).setContentIntent(open).setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE).setWhen(news.last().ts).setShowWhen(true).setGroup("messages$account").addAction(answer).addAction(read)
                // On a locked screen only the person's own setting decides whether the words are seen.
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .build(),
        )
        return true
    }

    private fun deed(what: String, account: String, chat: String, flag: Int) = PendingIntent.getBroadcast(
        app, 0, Intent(app, DeedReceiver::class.java).setAction(what).setData(address(account, chat)).putExtra(ACCOUNT, account).putExtra(CHAT, chat),
        flag or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun quiet(account: String, chat: String) = manager.cancel(tag(account, chat), ID)

    /** Round, as people are everywhere in Orbit. */
    suspend fun picture(address: String): Bitmap? {
        if (address.isEmpty()) return null
        val key = address.substringBefore('?')
        val request = ImageRequest.Builder(app).data(address).memoryCacheKey("$key small").diskCacheKey(key).size(FACE).allowHardware(false).build()
        val found = withTimeoutOrNull(4_000) { SingletonImageLoader.get(app).execute(request) } as? SuccessResult ?: return null
        val square = found.image.toBitmap().let { whole ->
            val side = minOf(whole.width, whole.height)
            Bitmap.createScaledBitmap(Bitmap.createBitmap(whole, (whole.width - side) / 2, (whole.height - side) / 2, side, side), FACE, FACE, true)
        }
        return Bitmap.createBitmap(FACE, FACE, Bitmap.Config.ARGB_8888).also { round ->
            Canvas(round).drawCircle(FACE / 2f, FACE / 2f, FACE / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) })
        }
    }

    companion object {
        const val MESSAGES = "messages"
        const val CONNECTION = "connection"
        const val ACCOUNT = "account"
        const val CHAT = "chat"
        const val WORDS = "words"
        const val ANSWER = "answer"
        const val READ = "read"
        private const val ID = 2
        private const val FACE = 144

        private fun tag(account: String, chat: String) = "$account/$chat"

        /** Android tells two of these apart by their address only. */
        private fun address(account: String, chat: String): Uri = Uri.Builder().scheme("orbit").authority("chat").appendPath("a$account").appendPath(chat).build()

        fun allowed(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
}
