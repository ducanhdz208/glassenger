package io.github.ducanhdz208.orbit.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

const val MOST_PICTURES = 10
private const val LONGEST = 2048

/** Opens the phone's own picker, which needs no permission: Orbit only ever sees what was chosen. */
@Composable
fun PictureButton(chosen: SnapshotStateList<Uri>) {
    val pick = rememberLauncherForActivityResult(PickMultipleVisualMedia(MOST_PICTURES)) { found ->
        chosen += found.filterNot { it in chosen }.take(MOST_PICTURES - chosen.size)
    }
    Box(
        Modifier.size(46.dp, 54.dp).clickable(null, null, role = Role.Button) { pick.launch(PickVisualMediaRequest(ImageOnly)) }.semantics { contentDescription = "Send pictures" },
        Alignment.CenterEnd,
    ) { Icon(Icons.Picture, null, size = 24.dp, color = LocalPalette.current.control) }
}

/** What was chosen and not sent yet. */
@Composable
fun ChosenPictures(chosen: SnapshotStateList<Uri>) {
    // Stays while the row closes.
    val last = remember { mutableStateOf(emptyList<Uri>()) }.apply { if (chosen.isNotEmpty()) value = chosen.toList() }.value
    AnimatedVisibility(chosen.isNotEmpty(), enter = expandVertically(spring(0.86f, 480f)) + fadeIn(), exit = shrinkVertically(spring(1f, 700f)) + fadeOut()) {
        LazyRow(Modifier.padding(top = 10.dp), contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(if (chosen.isEmpty()) last else chosen, { it.toString() }) { one ->
                Box(Modifier.animateItem().size(84.dp).clip(RoundedRectangle(18.dp)).background(LocalPalette.current.fill)) {
                    AsyncImage(one, "Chosen picture", Modifier.size(84.dp), contentScale = ContentScale.Crop)
                    Box(
                        Modifier.align(Alignment.TopEnd).size(40.dp).clickable(null, null, role = Role.Button) { chosen -= one }.semantics { contentDescription = "Leave this one out" }, Alignment.TopEnd,
                    ) {
                        Box(Modifier.padding(5.dp).size(24.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f)), Alignment.Center) {
                            Icon(Icons.Cross, null, size = 13.dp, color = androidx.compose.ui.graphics.Color.White)
                        }
                    }
                }
            }
        }
    }
}

/** Makes the pictures ready and sends them, then the words. Goes on when the chat is left. */
fun sendPictures(context: Context, chat: String, chosen: List<Uri>, words: String) {
    val app = context.orbit
    val messenger = app.messenger
    app.scope.launch {
        val files = withContext(Dispatchers.IO) { chosen.mapIndexedNotNull { index, uri -> runCatching { ready(context, uri, index) }.onFailure { app.note("A picture could not be opened: ${it.javaClass.simpleName}") }.getOrNull() } }
        val problem = if (files.isEmpty()) null else messenger.sendPictures(chat, files.map { it.path })
        withContext(Dispatchers.IO) { files.forEach { it.delete() } }
        if (words.isNotBlank()) messenger.send(chat, words)
        val lost = chosen.size - files.size
        val say = problem ?: if (lost == 1) "One picture could not be opened" else if (lost > 1) "$lost pictures could not be opened" else return@launch
        withContext(Dispatchers.Main) { Toast.makeText(context.applicationContext, say, Toast.LENGTH_LONG).show() }
    }
}

/** Upright, not larger than anybody needs, and as a new file: where and with what it was taken stays on the phone. */
private fun ready(context: Context, uri: Uri, index: Int): File {
    val opened = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val longest = max(info.size.width, info.size.height)
        if (longest > LONGEST) decoder.setTargetSize(max(1, (info.size.width * (LONGEST / longest.toFloat())).roundToInt()), max(1, (info.size.height * (LONGEST / longest.toFloat())).roundToInt()))
    }
    // A JPEG can't be seen through, and what was clear would turn black.
    val solid = if (!opened.hasAlpha()) opened else Bitmap.createBitmap(opened.width, opened.height, Bitmap.Config.ARGB_8888).also { Canvas(it).run { drawColor(Color.WHITE); drawBitmap(opened, 0f, 0f, null) } }
    return File(context.cacheDir, "outgoing-${System.nanoTime()}-$index.jpg").also { file -> file.outputStream().use { solid.compress(Bitmap.CompressFormat.JPEG, 88, it) } }
}
