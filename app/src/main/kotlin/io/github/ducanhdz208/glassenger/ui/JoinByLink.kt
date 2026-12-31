package io.github.ducanhdz208.glassenger.ui

import android.content.Context
import io.github.ducanhdz208.glassenger.Wanted
import io.github.ducanhdz208.glassenger.core.Invites
import io.github.ducanhdz208.glassenger.glassenger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * For a tap on a link that leads into a group. Where the person is in it already, its chat opens. Nobody but Messenger can let them
 * into another one, so there [otherwise] opens the link like any other. Says whether it was such a link.
 */
internal fun openGroup(context: Context, link: String, otherwise: () -> Unit): Boolean {
    if (!Invites.isGroupLink(link)) return false
    val app = context.glassenger
    val seat = app.accounts.seat.value
    app.scope.launch(Dispatchers.Main) {
        val chat = seat.messenger.join(link.trim()).chat
        if (chat.isEmpty()) otherwise() else app.wanted.value = Wanted(seat.key, chat)
    }
    return true
}
