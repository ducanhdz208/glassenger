package io.github.ducanhdz208.glassenger.ui

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import io.github.ducanhdz208.glassenger.MainActivity
import io.github.ducanhdz208.glassenger.GlassengerApp
import io.github.ducanhdz208.glassenger.Wanted
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Member
import io.github.ducanhdz208.glassenger.core.Mention
import io.github.ducanhdz208.glassenger.data.JsonStore
import io.github.ducanhdz208.glassenger.glassenger
import java.io.File
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** Opens another chat from within one, or null where there is only the one, as in a bubble. */
val LocalOpenChat = staticCompositionLocalOf<((Chat) -> Unit)?> { null }

/** Who was named in what was typed and not sent, beside the drafts, so that a draft still names them after a restart. */
internal object DraftNames {
    private var store: JsonStore<Map<String, List<Mention>>>? = null

    private fun of(app: GlassengerApp) = store
        ?: JsonStore(File(app.filesDir, "draft-names.json"), MapSerializer(String.serializer(), ListSerializer(Mention.serializer())), emptyMap(), app.scope).also { store = it }

    fun kept(app: GlassengerApp, draft: String): List<Mention> = of(app).value[draft].orEmpty()

    fun keep(app: GlassengerApp, draft: String, words: String, picked: List<Mention>) {
        val there = picked.filter { (if (it.everyone) "@everyone" else "@${it.name}") in words }
        if (kept(app, draft) != there) of(app).update { if (there.isEmpty()) it - draft else it + (draft to there) }
    }

    fun forget(app: GlassengerApp, account: String) = of(app).update { all -> all.filterKeys { !it.startsWith("$account/") } }
}

/** What a tap on a name in a message does: the chat with that person, or the page about this one where it is theirs. */
@Composable
internal fun rememberMentionTap(chat: Chat, members: List<Member>, onInfo: () -> Unit): (Mention) -> Unit {
    val context = LocalContext.current
    val app = context.glassenger
    val open by rememberUpdatedState(LocalOpenChat.current)
    val known by rememberUpdatedState(members)
    val info by rememberUpdatedState(onInfo)
    val here by rememberUpdatedState(chat)
    return remember(app) {
        tap@{ who: Mention ->
            val messenger = app.messenger
            if (who.id == messenger.me.value.id) return@tap
            if (!here.group && who.id == here.id) return@tap info()
            val member = known.firstOrNull { it.id == who.id }
            val person = messenger.chats.value.orEmpty().firstOrNull { it.id == who.id }
                ?: Chat(who.id, member?.name?.ifEmpty { null } ?: who.name, member?.picture.orEmpty())
            meet(app, who.id)
            open?.invoke(person) ?: openInApp(context, who.id)
        }
    }
}

/** A bubble holds one chat: another one opens in the whole app. */
private fun openInApp(context: Context, chat: String) {
    val app = context.glassenger
    app.wanted.value = Wanted(app.accounts.seat.value.key, chat)
    context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
