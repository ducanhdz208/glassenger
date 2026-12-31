package io.github.ducanhdz208.glassenger.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.ducanhdz208.glassenger.core.Measure
import io.github.ducanhdz208.glassenger.core.Room
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.parts.Card
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** What Glassenger needs on the phone, and the way to take off what can be fetched again. */
@Composable
internal fun StorageCard() {
    val context = LocalContext.current
    val app = context.glassenger
    val palette = LocalPalette.current
    val seat = app.accounts.seat.value
    var room by remember(seat.key) { mutableStateOf<Room?>(null) }
    var sure by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    LaunchedEffect(seat.key, clearing) { if (!clearing) room = seat.messenger.room() }

    Card {
        Line("Messages", room?.messages)
        Rule()
        Line("Pictures and files", room?.files)
        Rule()
        if (clearing) Text("Clearing…", Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 18.dp, vertical = 16.dp), color = palette.secondary)
        else if (!sure) Action("Clear pictures and files") { sure = true }
        else {
            Text(
                "Messages stay. Pictures and files that Messenger still has are fetched again when you look at them.",
                Modifier.padding(horizontal = 18.dp).padding(top = 14.dp), Type.subhead, palette.secondary,
            )
            Action("Clear them now") {
                sure = false
                clearing = true
                app.scope.launch(Dispatchers.Main) {
                    val problem = seat.messenger.clearFiles()
                    Toast.makeText(app, problem ?: "Pictures and files were cleared", Toast.LENGTH_SHORT).show()
                    clearing = false
                }
            }
            Rule()
            Action("Keep them") { sure = false }
        }
    }
}

@Composable
private fun Line(name: String, bytes: Long?) = Row(
    Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 18.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Text(name, Modifier.weight(1f))
    Text(if (bytes == null) "…" else Measure.size(bytes).ifEmpty { "Nothing" }, color = LocalPalette.current.secondary)
}
