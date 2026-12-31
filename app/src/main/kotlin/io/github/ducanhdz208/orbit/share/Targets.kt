package io.github.ducanhdz208.orbit.share

import android.content.Intent
import android.net.Uri
import androidx.core.app.Person
import androidx.core.content.LocusIdCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import io.github.ducanhdz208.orbit.MainActivity
import io.github.ducanhdz208.orbit.OrbitApp
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.notify.Bell
import io.github.ducanhdz208.orbit.notify.Faces
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** As in res/xml/shortcuts.xml: a shortcut of this kind stands for a chat in the share sheet of the phone. */
const val SEND_TARGET = "io.github.ducanhdz208.orbit.SEND"

private const val MOST = 4

/** What a shortcut shows of a chat. */
private data class Target(val id: String, val name: String, val short: String, val picture: String, val spare: String) {
    // The end of an address of a picture changes every few days while the picture stays.
    val seen get() = listOf(id, name, picture.substringBefore('?'), spare.substringBefore('?'))
}

/**
 * Keeps the closest chats of the account that is shown among the shortcuts, also without notifications. Those of an account that logs
 * out are taken away by [Bell], with all its others: they are named alike.
 */
suspend fun followTargets(app: OrbitApp) {
    app.accounts.seat.collectLatest { seat ->
        // While the app lock is shut no names and faces are offered. Bell takes away those that were.
        combine(seat.messenger.loggedIn, seat.messenger.chats, app.lock.veiled) { loggedIn, chats, veiled -> if (loggedIn == true && !veiled) chats?.let(::closest) else null }
            // Published anew when something of this changes, and not with every message.
            .distinctUntilChanged { a, b -> a?.map(Target::seen) == b?.map(Target::seen) }
            .collectLatest { closest ->
                if (closest == null) return@collectLatest
                delay(3_000) // the list has settled by then
                try {
                    publish(app, seat.key, closest)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    app.note("No shortcuts to share with: ${e.javaClass.simpleName}")
                }
            }
    }
}

private fun closest(chats: List<Chat>): List<Target> =
    chats.filter { it.close > 0 && !it.left && !it.blocked }.sortedByDescending { it.close }.take(MOST).map { Target(it.id, it.title, it.short, it.picture, it.spare) }

private suspend fun publish(app: OrbitApp, account: String, closest: List<Target>) {
    fun there() = app.accounts.book.value.list.any { it.key == account && it.me.id.isNotEmpty() }
    // Those of another account would be offered beside these. A conversation that a notification is about keeps its own.
    val others = ShortcutManagerCompat.getDynamicShortcuts(app).map { it.id }.filter { it.substringBefore('/') != account }
    if (others.isNotEmpty()) ShortcutManagerCompat.removeDynamicShortcuts(app, others)
    for ((rank, chat) in closest.withIndex()) {
        val square = Faces.of(app, chat.picture, 5_000) ?: Faces.of(app, chat.spare, 2_000) ?: Faces.ball(chat.id, chat.name)
        if (!there() || app.lock.veils()) return // logged out or locked while the picture was fetched
        val id = "$account/${chat.id}"
        val person = Person.Builder().setKey(chat.id).setName(chat.name).setIcon(IconCompat.createWithBitmap(Faces.round(square))).build()
        // The same way into the chat as from a notification, see Bell.
        val way = Intent(app, MainActivity::class.java).setAction(Intent.ACTION_VIEW)
            .setData(Uri.Builder().scheme("orbit").authority("chat").appendPath("a$account").appendPath(chat.id).build())
            .putExtra(Bell.ACCOUNT, account).putExtra(Bell.CHAT, chat.id)
        ShortcutManagerCompat.pushDynamicShortcut(
            app,
            ShortcutInfoCompat.Builder(app, id).setShortLabel(chat.short.ifBlank { chat.name }).setLongLabel(chat.name).setIcon(Faces.icon(square)).setIntent(way)
                .setLongLived(true).setIsConversation().setLocusId(LocusIdCompat(id)).setPerson(person).setCategories(setOf(SEND_TARGET)).setRank(rank).build(),
        )
    }
}
