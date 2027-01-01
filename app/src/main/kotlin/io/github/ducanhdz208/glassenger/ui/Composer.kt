package io.github.ducanhdz208.glassenger.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts.CaptureVideo
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.content.FileProvider
import java.io.File
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.layout.layout
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.layout.ContentScale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import coil3.compose.AsyncImage
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.ui.parts.StaysLit
import io.github.ducanhdz208.glassenger.ui.parts.rememberPicture
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Measure
import io.github.ducanhdz208.glassenger.core.Member
import io.github.ducanhdz208.glassenger.core.Mention
import io.github.ducanhdz208.glassenger.core.MentionCandidate
import io.github.ducanhdz208.glassenger.core.Mentions
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Piece
import io.github.ducanhdz208.glassenger.core.Talk
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.share.mayTake
import io.github.ducanhdz208.glassenger.ui.media.HeldMic
import io.github.ducanhdz208.glassenger.ui.media.HeldToSpeak
import io.github.ducanhdz208.glassenger.ui.media.HoldingBar
import io.github.ducanhdz208.glassenger.ui.media.LockHint
import io.github.ducanhdz208.glassenger.ui.media.TellsRecording
import io.github.ducanhdz208.glassenger.ui.media.VoiceRecorder
import io.github.ducanhdz208.glassenger.ui.media.holdToSpeak
import io.github.ducanhdz208.glassenger.ui.parts.GlassBar
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Orb
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.LocalTint
import io.github.ducanhdz208.glassenger.ui.theme.Type
import io.github.ducanhdz208.glassenger.ui.theme.spoken
import io.github.ducanhdz208.glassenger.ui.parts.pane

/** Where one writes: the field in its glass bar, what is answered or changed, and what goes along with the words. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun Composer(
    chat: Chat,
    page: com.kyant.backdrop.Backdrop,
    panel: PhotoPanel,
    draft: TextFieldState,
    focusRequester: FocusRequester,
    pictures: SnapshotStateList<Uri>,
    mentionMembers: List<Member>,
    pickedMentions: SnapshotStateList<Mention>,
    replying: Message?,
    editing: Message?,
    onClearReply: () -> Unit,
    onCancelEdit: () -> Unit,
    onPhotos: () -> Unit,
    onCameraFallback: () -> Unit,
    onStickers: () -> Unit,
    onMedia: (Uri) -> Unit,
    onWriting: (Boolean) -> Unit,
    emoji: String,
    modifier: Modifier,
    onEmoji: (String, Int) -> Unit,
    onVoice: (Piece) -> Unit = {},
    onSend: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val app = context.glassenger
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val recorder = remember(chat.id) { VoiceRecorder(context, scope) }
    val speaking = remember(chat.id) { HeldToSpeak() }
    TellsRecording(chat.id, recorder.recording && !recorder.paused)
    // What else is in the bar steps back while somebody holds the button and speaks.
    val others = animateFloatAsState(if (speaking.held) 0f else 1f, spring(1f, 700f), label = "others")
    DisposableEffect(chat.id) { onDispose { recorder.cancel() } }
    // Out of sight Android gives an app nothing but silence.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { recorder.pause() }
    // Nobody loses what was said by a step back alone. The next one throws it away.
    BackHandler(recorder.recording) { if (recorder.paused) recorder.cancel() else recorder.pause() }
    StaysLit { app.voices.playing || recorder.playing || recorder.recording && !recorder.paused }
    fun record() {
        app.voices.pause() // or it would be heard in the new one
        if (!recorder.start()) Toast.makeText(context, "Could not start recording", Toast.LENGTH_SHORT).show()
    }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    // The camera app of the phone takes photos, and films when the button is held. Kept over Glassenger being ended while that app is in front.
    var cameraFile by rememberSaveable(chat.id) { mutableStateOf<String?>(null) }
    /** What the camera app has left, or nothing where somebody went back. */
    fun fromCamera(ok: Boolean): File? {
        val file = cameraFile?.let { File(cameraFolder(context), it) }
        cameraFile = null
        if (ok && file != null && file.length() > 0L) return file
        file?.delete()
        return null
    }
    val takePhoto = rememberLauncherForActivityResult(TakePicture()) { ok ->
        fromCamera(ok)?.let { if (pictures.size < MOST_PICTURES) pictures += Uri.fromFile(it) else it.delete() }
    }
    val takeFilm = rememberLauncherForActivityResult(CaptureVideo()) { ok ->
        fromCamera(ok)?.let { onMedia(FileProvider.getUriForFile(context, "${context.packageName}.files", it)) }
    }
    fun openCamera(film: Boolean) {
        if (cameraFile != null) return
        if (!film && pictures.size >= MOST_PICTURES) {
            Toast.makeText(context, "You can attach up to $MOST_PICTURES photos", Toast.LENGTH_SHORT).show()
            return
        }
        if (panel.open) panel.close()
        keyboard?.hide()
        focus.clearFocus()
        runCatching {
            val file = File(cameraFolder(context), "syscam-${System.nanoTime()}.${if (film) "mp4" else "jpg"}")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            cameraFile = file.name
            if (film) takeFilm.launch(uri) else takePhoto.launch(uri)
        }.onFailure {
            cameraFile = null
            onCameraFallback() // no camera app on this phone
        }
    }
    val askCamera = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        if (granted) openCamera(film = false) else Toast.makeText(context, "Camera permission is needed to take a photo", Toast.LENGTH_SHORT).show()
    }
    val askFilm = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        if (granted) openCamera(film = true) else Toast.makeText(context, "Camera permission is needed to film", Toast.LENGTH_SHORT).show()
    }
    val askMic = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        if (granted) record() else Toast.makeText(context, "Microphone permission is needed to record voice", Toast.LENGTH_SHORT).show()
    }
    val ready by remember(draft, pictures, editing) { derivedStateOf { draft.text.isNotBlank() || (editing == null && pictures.isNotEmpty()) } }
    // Only close to the most that Messenger takes does the field count, and beyond it nothing is sent.
    val room by remember(draft) { derivedStateOf { Talk.room(draft.text.length) } }
    val over by remember(draft) { derivedStateOf { draft.text.length > Talk.LONGEST } }
    val activeMention by remember(draft, editing, pickedMentions) {
        derivedStateOf { if (editing != null) null else Mentions.active(draft.text, draft.selection.end, pickedMentions) }
    }
    val candidates by remember(activeMention, mentionMembers, chat.group) {
        derivedStateOf {
            val active = activeMention ?: return@derivedStateOf emptyList()
            Mentions.candidates(mentionMembers, chat.group, active.query).take(6)
        }
    }

    // The people to choose from stay what they were while they go: with none of them left the list would fall in on itself first.
    val offered = remember { mutableStateOf(emptyList<MentionCandidate>()) }.apply { if (candidates.isNotEmpty()) value = candidates }.value

    Column(modifier) {
        LockHint(speaking, Modifier.align(Alignment.End).padding(end = 48.dp))
        // It lies over the chat and takes no room of its own, or the messages would move up and down with it.
        AnimatedVisibility(
            candidates.isNotEmpty(),
            Modifier.layout { measurable, constraints ->
                val placed = measurable.measure(constraints)
                layout(placed.width, 0) { placed.place(0, -placed.height - 8.dp.roundToPx()) }
            },
            enter = expandVertically(spring(0.84f, 520f)) + fadeIn(tween(140)),
            exit = shrinkVertically(spring(1f, 700f)) + fadeOut(tween(100)),
        ) {
            MentionPicker(offered, page) { pick ->
                val active = activeMention ?: return@MentionPicker
                val (updated, cursor) = Mentions.apply(draft.text.toString(), active, pick)
                draft.edit {
                    replace(0, length, updated)
                    selection = TextRange(cursor)
                }
                pickedMentions += Mention(pick.id, pick.name, pick.everyone)
            }
        }

        GlassBar(page, Modifier.fillMaxWidth().heightIn(min = 54.dp), { RoundedRectangle(27.dp) }) {
            Column(Modifier.weight(1f)) {
                // Animated Reply / Edit banner inside the composer pill
                AnimatedVisibility(
                    replying != null || editing != null,
                    enter = expandVertically(spring(0.86f, 520f)) + fadeIn(tween(150)),
                    exit = shrinkVertically(spring(1f, 700f)) + fadeOut(tween(100)),
                ) {
                    // Stays what it was while the banner closes.
                    val last = remember { mutableStateOf<Pair<Message, Boolean>?>(null) }
                    (editing ?: replying)?.let { last.value = it to (editing != null) }
                    val target = last.value?.first
                    val isEdit = last.value?.second == true
                    if (target != null) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 2.dp),
                            Arrangement.spacedBy(10.dp),
                            Alignment.CenterVertically,
                        ) {
                            Box(Modifier.width(3.dp).height(28.dp).clip(CircleShape).background(palette.accentBrush))
                            if (!isEdit && target.url.isNotEmpty() && target.once == 0) {
                                val thumb = rememberAddress(chat, target)
                                if (!thumb.value.isNullOrEmpty()) {
                                    AsyncImage(
                                        rememberPicture(thumb.value.orEmpty()), null,
                                        Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)).background(palette.fill),
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                            }
                            Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
                                Text(
                                    if (isEdit) "Editing message" else "Replying to ${if (target.mine) "yourself" else target.sender.ifEmpty { chat.short }}",
                                    style = Type.caption.copy(fontWeight = FontWeight.SemiBold),
                                    color = spoken,
                                    maxLines = 1,
                                )
                                Text(target.text.ifBlank { target.kind }, style = Type.footnote, color = palette.secondary, maxLines = 1)
                            }
                            Box(
                                Modifier.size(34.dp).clip(CircleShape).clickable(role = Role.Button) {
                                    if (isEdit) onCancelEdit() else onClearReply()
                                }.semantics { contentDescription = if (isEdit) "Cancel edit" else "Cancel reply" },
                                Alignment.Center,
                            ) {
                                Icon(Icons.Cross, null, size = 14.dp, color = palette.secondary)
                            }
                        }
                    }
                }
                if (editing == null) ChosenPictures(pictures, !panel.open)
                AnimatedVisibility(room != null, Modifier.align(Alignment.End), enter = expandVertically(spring(0.86f, 520f)) + fadeIn(tween(150)), exit = shrinkVertically(spring(1f, 700f)) + fadeOut(tween(100))) {
                    // Stays what it was while it goes.
                    var left by remember { mutableIntStateOf(0) }
                    room?.let { left = it }
                    Text(
                        "$left",
                        Modifier.padding(end = 20.dp, top = 8.dp).semantics { contentDescription = if (left < 0) "${-left} characters too many" else "$left characters left" },
                        Type.caption, if (left < 0) palette.danger else palette.secondary,
                    )
                }
                if (recorder.recording && !speaking.held) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 8.dp, vertical = 6.dp),
                        Arrangement.spacedBy(8.dp),
                        Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(palette.danger.copy(alpha = 0.14f))
                                .clickable(role = Role.Button) { recorder.cancel() }
                                .semantics { contentDescription = "Cancel voice recording" },
                            Alignment.Center,
                        ) { Icon(Icons.Trash, null, size = 18.dp, color = palette.danger) }
                        // While it pauses one can listen to it.
                        Crossfade(recorder.paused, animationSpec = tween(160), label = "paused") { rests ->
                            if (rests) Box(
                                Modifier.size(38.dp).clip(CircleShape).background(palette.fill).clickable(role = Role.Button) { app.voices.pause(); recorder.listen() }.semantics { contentDescription = if (recorder.playing) "Stop listening" else "Listen to it" }, Alignment.Center,
                            ) { Icon(if (recorder.playing) Icons.Pause else Icons.Play, null, size = 16.dp) }
                            else Box(Modifier.size(12.dp, 38.dp), Alignment.Center) { Box(Modifier.size(8.dp).clip(CircleShape).background(palette.danger)) }
                        }
                        Text(Measure.clock(if (recorder.playing) recorder.heardMs else recorder.elapsedMs), style = Type.subheadStrong, maxLines = 1)
                        Row(Modifier.weight(1f).height(26.dp), Arrangement.spacedBy(2.dp, Alignment.End), Alignment.CenterVertically) {
                            for (amp in recorder.liveBars) {
                                Box(Modifier.width(2.5.dp).height((4 + 20 * amp).dp).clip(CircleShape).background(palette.control))
                            }
                        }
                        Box(
                            Modifier.size(38.dp).clip(CircleShape).background(palette.fill).clickable(role = Role.Button) {
                                if (!recorder.paused) recorder.pause() else if (!recorder.goOn()) Toast.makeText(context, "Could not go on recording", Toast.LENGTH_SHORT).show()
                            }.semantics { contentDescription = if (recorder.paused) "Go on recording" else "Pause recording" },
                            Alignment.Center,
                        ) { Icon(if (recorder.paused) Icons.Mic else Icons.Pause, null, size = 17.dp, color = if (recorder.paused) palette.danger else palette.ink) }
                        Box(
                            Modifier.size(42.dp).clip(CircleShape).background(palette.accentBrush)
                                .clickable(role = Role.Button) {
                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                    recorder.finish()?.let(onVoice)
                                }
                                .semantics { contentDescription = "Send voice message" },
                            Alignment.Center,
                        ) { Icon(Icons.ArrowUp, null, color = palette.onAccent) }
                    }
                } else Box {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (editing == null) Row(
                            Modifier.align(Alignment.Bottom).graphicsLayer { alpha = others.value }.padding(start = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // Whoever writes needs the room for words. What stands beside it must not swing when it comes back.
                            AnimatedVisibility(draft.text.isEmpty(), enter = expandHorizontally(spring(1f, 700f)) + fadeIn(), exit = shrinkHorizontally(spring(1f, 700f)) + fadeOut(tween(100))) {
                                Box(
                                    Modifier.padding(end = 2.dp).size(38.dp, 54.dp)
                                        .combinedClickable(null, null, role = Role.Button, onLongClickLabel = "Film", onLongClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            if (context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) openCamera(film = true)
                                            else askFilm.launch(Manifest.permission.CAMERA)
                                        }) {
                                            if (context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) openCamera(film = false)
                                            else askCamera.launch(Manifest.permission.CAMERA)
                                        }
                                        .semantics { contentDescription = "Take photo" },
                                    Alignment.Center,
                                ) { Icon(Icons.Camera, null, size = 24.dp, color = LocalPalette.current.control) }
                            }
                            PictureButton(panel, pictures, onPhotos)
                        }
                        BasicTextField(
                            draft,
                            Modifier.weight(1f).graphicsLayer { alpha = others.value }.focusRequester(focusRequester).onFocusChanged { onWriting(it.isFocused) }
                                .contentReceiver { given ->
                                    // Stickers, GIFs and pictures of the keyboard, or what was copied.
                                    if (editing != null) given else given.consume { item ->
                                        val uri = item.uri ?: return@consume false
                                        // What was copied may name a file that Glassenger hands out itself, which only another app could have put there.
                                        if (!mayTake(context, uri)) return@consume false
                                        val kind = context.contentResolver.getType(uri).orEmpty()
                                        if (!kind.startsWith("image/")) return@consume false
                                        if (kind == "image/gif" || kind == "image/webp" || pictures.size >= MOST_PICTURES) onMedia(uri) else pictures += uri
                                        true
                                    }
                                },
                            textStyle = Type.message.copy(color = palette.ink),
                            cursorBrush = SolidColor(LocalTint.current.voice(palette.dark)),
                            lineLimits = TextFieldLineLimits.MultiLine(1, 6),
                            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
                            decorator = { field ->
                                // The room around the words belongs to the field, or a tap there would do nothing.
                                Box(Modifier.padding(start = if (editing == null) 14.dp else 18.dp, end = 6.dp).padding(vertical = 14.dp), Alignment.CenterStart) {
                                    if (draft.text.isEmpty()) Text(if (editing != null) "Edit message" else "Message", style = Type.message, color = palette.secondary, maxLines = 1)
                                    field()
                                }
                            },
                        )
                        if (editing == null) Box(
                            Modifier.align(Alignment.Bottom).graphicsLayer { alpha = others.value }.size(38.dp, 54.dp).clickable(null, null, role = Role.Button, onClick = onStickers).semantics { contentDescription = "Stickers and GIFs" }, Alignment.Center,
                        ) { Icon(Icons.Shelf, null, size = 23.dp, color = LocalPalette.current.control) }
                        // Not cut off at its edge: it grows beyond it while it is held.
                        AnimatedVisibility(
                            !ready && editing == null, Modifier.align(Alignment.Bottom),
                            enter = expandHorizontally(spring(1f, 700f), clip = false) + fadeIn(), exit = shrinkHorizontally(spring(1f, 700f), clip = false) + fadeOut(tween(100)),
                        ) {
                            val may = { context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED }
                            Box(
                                Modifier.size(40.dp, 54.dp).holdToSpeak(
                                    speaking,
                                    onTap = { if (may()) record() else askMic.launch(Manifest.permission.RECORD_AUDIO) },
                                    onBegin = {
                                        if (!may()) askMic.launch(Manifest.permission.RECORD_AUDIO) else record()
                                        may() && recorder.recording
                                    },
                                    onSend = { recorder.finish()?.let(onVoice) },
                                    onCancel = { recorder.cancel() },
                                ),
                                Alignment.Center,
                            ) { HeldMic(speaking) }
                        }
                        Box(Modifier.align(Alignment.Bottom).graphicsLayer { alpha = others.value }.size(50.dp, 54.dp), Alignment.Center) {
                            androidx.compose.animation.AnimatedVisibility(!ready && editing == null, enter = fadeIn(spring(1f, 1400f)), exit = fadeOut(spring(1f, 1400f))) {
                                QuickEmoji(emoji, onEmoji)
                            }
                            androidx.compose.animation.AnimatedVisibility(
                                ready, enter = fadeIn(spring(1f, 1400f)) + scaleIn(spring(0.6f, 900f), 0.5f), exit = fadeOut(spring(1f, 1400f)) + scaleOut(spring(1f, 1400f), 0.5f),
                            ) {
                                Box(
                                    Modifier.size(42.dp).graphicsLayer { alpha = if (over) 0.35f else 1f }.clip(CircleShape).background(palette.accentBrush)
                                        .clickable(role = Role.Button) {
                                            if (over) return@clickable Toast.makeText(context, "That is too long to send", Toast.LENGTH_SHORT).show()
                                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                            onSend(draft.text.toString())
                                            draft.clearText()
                                        }
                                        .semantics { contentDescription = if (editing != null) "Save edit" else "Send" },
                                    Alignment.Center,
                                ) { Icon(if (editing != null) Icons.Check else Icons.ArrowUp, null, color = palette.onAccent) }
                            }
                        }
                    }
                    HoldingBar(speaking, recorder, Modifier.matchParentSize().padding(end = 96.dp))
                }
            }
        }
    }
}

@Composable
private fun MentionPicker(candidates: List<MentionCandidate>, page: com.kyant.backdrop.Backdrop, onPick: (MentionCandidate) -> Unit) {
    val palette = LocalPalette.current
    Column(
        Modifier.fillMaxWidth().pane(page, RoundedRectangle(22.dp)).animateContentSize(spring(1f, 700f)).padding(vertical = 4.dp),
    ) {
        for (item in candidates) {
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { onPick(item) }.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 6.dp),
                Arrangement.spacedBy(10.dp),
                Alignment.CenterVertically,
            ) {
                if (item.everyone) {
                    Box(Modifier.size(34.dp).clip(CircleShape).background(palette.accentBrush), Alignment.Center) {
                        Text("@", style = Type.subheadStrong, color = palette.onAccent)
                    }
                } else {
                    Orb(remember(item) { Chat(item.id, item.name, item.picture) }, 34.dp)
                }
                Column(Modifier.weight(1f)) {
                    Text(if (item.everyone) "@everyone" else item.name, style = Type.subheadStrong, maxLines = 1)
                    if (item.secondary.isNotEmpty()) Text(item.secondary, style = Type.caption, color = palette.secondary, maxLines = 1)
                }
            }
        }
    }
}
