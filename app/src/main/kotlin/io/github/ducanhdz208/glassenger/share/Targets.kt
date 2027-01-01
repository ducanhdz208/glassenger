package io.github.ducanhdz208.glassenger.share

import android.content.Intent
import io.github.ducanhdz208.glassenger.core.Talk
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import io.github.ducanhdz208.glassenger.core.Sharing
import android.net.Uri
import androidx.core.app.Person
import androidx.core.content.LocusIdCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import io.github.ducanhdz208.glassenger.MainActivity
import io.github.ducanhdz208.glassenger.GlassengerApp
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.notify.Bell
import io.github.ducanhdz208.glassenger.notify.Faces
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** As in res/xml/shortcuts.xml: a shortcut of this kind stands for a chat in the share sheet of the phone. */
const val SEND_TARGET = "io.github.ducanhdz208.glassenger.SEND"

private const val MOST = 4

/** What a shortcut shows of a chat. [owner] is whose account it is of, where there are several. */
private data class Target(val account: String, val id: String, val name: String, val short: String, val picture: String, val spare: String, val owner: String = "") {
    // The end of an address of a picture changes every few days while the picture stays.
    val seen get() = listOf(account, id, name, picture.substringBefore('?'), spare.substringBefore('?'), owner)
}

/**
 * Keeps the closest chats of all accounts among the shortcuts, also without notifications, those of the one that is shown first.
 * Those of an account that logs out are taken away by [Bell], with all its others: they are named alike.
 */
@OptIn(ExperimentalCoroutinesApi::class)
suspend fun followTargets(app: GlassengerApp) {
    combine(app.accounts.book, app.accounts.seat) { book, seat -> book.list.filter { it.me.id.isNotEmpty() }.sortedByDescending { it.key == seat.key } }
        .distinctUntilChanged()
        .flatMapLatest { accounts ->
            val each = accounts.map { account ->
                val messenger = app.accounts.messenger(account.key)
                val owner = if (accounts.size > 1) Talk.first(account.me.name) else ""
                combine(messenger.loggedIn, messenger.chats) { loggedIn, chats -> if (loggedIn == true) chats?.let { closest(account.key, owner, it) }.orEmpty() else emptyList() }
            }
            if (each.isEmpty()) emptyFlow() else combine(each) { Sharing.turns(it.toList(), MOST) }
        }
        // While the app lock is shut no names and faces are offered. Bell takes away those that were.
        .combine(app.lock.veiled) { closest, veiled -> closest.takeUnless { veiled } }
        // Published anew when something of this changes, and not with every message.
        .distinctUntilChanged { a, b -> a?.map(Target::seen) == b?.map(Target::seen) }
        .collectLatest { closest ->
            if (closest.isNullOrEmpty()) return@collectLatest
            delay(3_000) // the list has settled by then
            try {
                publish(app, closest)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                app.note("No shortcuts to share with: ${e.javaClass.simpleName}")
            }
        }
}

private fun closest(account: String, owner: String, chats: List<Chat>): List<Target> =
    chats.filter { it.close > 0 && !it.left && !it.blocked }.sortedByDescending { it.close }.take(MOST).map { Target(account, it.id, it.title, it.short, it.picture, it.spare, owner) }

private suspend fun publish(app: GlassengerApp, closest: List<Target>) {
    for ((rank, chat) in closest.withIndex()) {
        val account = chat.account
        val square = Faces.of(app, chat.picture, 5_000) ?: Faces.of(app, chat.spare, 2_000) ?: Faces.ball(chat.id, chat.name)
        // Logged out or locked while the picture was fetched.
        if (app.accounts.book.value.list.none { it.key == account && it.me.id.isNotEmpty() } || app.lock.veils()) return
        val id = "$account/${chat.id}"
        val person = Person.Builder().setKey(chat.id).setName(chat.name).setIcon(IconCompat.createWithBitmap(Faces.round(square))).build()
        // The same way into the chat as from a notification, see Bell.
        val way = Intent(app, MainActivity::class.java).setAction(Intent.ACTION_VIEW)
            .setData(Uri.Builder().scheme("glassenger").authority("chat").appendPath("a$account").appendPath(chat.id).build())
            .putExtra(Bell.ACCOUNT, account).putExtra(Bell.CHAT, chat.id)
        val long = if (chat.owner.isEmpty()) chat.name else "${chat.name} (${chat.owner})"
        ShortcutManagerCompat.pushDynamicShortcut(
            app,
            ShortcutInfoCompat.Builder(app, id).setShortLabel(chat.short.ifBlank { chat.name }).setLongLabel(long).setIcon(Faces.icon(square)).setIntent(way)
                .setLongLived(true).setIsConversation().setLocusId(LocusIdCompat(id)).setPerson(person).setCategories(setOf(SEND_TARGET)).setRank(rank).build(),
        )
    }
}
