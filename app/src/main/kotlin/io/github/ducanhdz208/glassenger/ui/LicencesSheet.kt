package io.github.ducanhdz208.glassenger.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.core.Licences
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The licence texts that lie in assets/licenses, and what stands under each. */
private enum class Licence(val file: String, val title: String, val covers: String) {
    AGPL("AGPL-3.0.txt", "GNU Affero General Public License 3.0", "Glassenger itself, and mautrix-meta on which it stands"),
    GO("Go-modules.txt", "Go modules", "Everything the engine is made with, one after the other"),
    MPL("MPL-2.0.txt", "Mozilla Public License 2.0", "whatsmeow and mautrix"),
    GPL("GPL-3.0.txt", "GNU General Public License 3.0", "libsignal, the encryption"),
    APACHE("Apache-2.0.txt", "Apache License 2.0", "Android's libraries, Backdrop and others"),
    INTER("Inter-OFL.txt", "SIL Open Font License 1.1", "The Inter typeface"),
}

/** What Glassenger is made of, and on which terms. */
@Composable
internal fun LicencesSheet(shown: Boolean, onClose: () -> Unit) = SheetOver(shown, onClose, stretches = true) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    var open by remember { mutableStateOf<Licence?>(null) }
    BackHandler(shown && open != null) { open = null }
    AnimatedContent(open, Modifier.fillMaxWidth().weight(1f), transitionSpec = { fadeIn(tween(200, 60)) togetherWith fadeOut(tween(100)) }, label = "licence") { one ->
        Column(Modifier.fillMaxSize().padding(top = 14.dp)) {
            if (one == null) {
                Text("Licenses", Modifier.padding(horizontal = 20.dp).semantics { heading() }, Type.headline)
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(Licence.entries, { it.name }) { licence ->
                        Column(Modifier.fillMaxWidth().clip(RoundedRectangle(20.dp)).background(palette.fill).clickable(role = Role.Button) { open = licence }.padding(horizontal = 18.dp, vertical = 12.dp)) {
                            Text(licence.title)
                            Text(licence.covers, style = Type.footnote, color = palette.secondary)
                        }
                    }
                }
            } else {
                Row(Modifier.padding(horizontal = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { open = null }.semantics { contentDescription = "Back" }, Alignment.Center) { Icon(Icons.Back, null, size = 19.dp) }
                    Text(one.title, Modifier.weight(1f).semantics { heading() }, Type.headline, maxLines = 2)
                }
                val text by produceState(emptyList<String>(), one) {
                    value = withContext(Dispatchers.IO) { runCatching { Licences.paragraphs(context.assets.open("licenses/${one.file}").bufferedReader().use { it.readText() }) }.getOrDefault(listOf("The text could not be read.")) }
                }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(text) { Text(it, style = Type.footnote) }
                }
            }
        }
    }
}
