package dev.bit.media

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

private val Back = symbol("Back", "M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.42-1.41L7.83 13H20z")
private val Undo = symbol("Undo", "M9 5L2 11l7 6v-4h5q5 0 7 6 0-10-8-10H9z")
private val Redo = symbol("Redo", "M15 5l7 6-7 6v-4h-5q-5 0-7 6 0-10 8-10h4z")
private val Help = symbol("Help", "M10 19h3v-3h-3z M6 8h3a3 3 0 1 1 5 2l-3 2v3h2v-2l3-2a5.5 5.5 0 1 0-10-3")

private enum class Tool { Trim, Output, Effects, File }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConverterEditor(model: LocalConverterModel, info: LocalInfo, running: Boolean, onEdit: (Uri) -> Unit) {
    val context = LocalContext.current
    val player = rememberClipPlayer(checkNotNull(model.uri), info, model)
    val viewport = rememberWindow(info.durationMs)
    var tool by rememberSaveable { mutableStateOf(Tool.Trim) }
    var selected by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var editing by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var help by rememberSaveable { mutableStateOf(false) }
    var full by rememberSaveable { mutableStateOf(false) }
    var result by rememberSaveable { mutableStateOf(false) }
    var awaiting by rememberSaveable { mutableStateOf(running) }
    val prompt = rememberNotificationPrompt()
    var prompting by remember { mutableStateOf(false) }
    fun offerNotifications() {
        prompting = true
        prompt { prompting = false }
    }
    fun minimize() { model.minimized = true }
    BackHandler { if (full) full = false else minimize() }
    fun previewEdge(start: Boolean) {
        if (start) player.seek(model.start) else player.seek(model.end, model.start)
    }
    fun select(start: Boolean) {
        tool = Tool.Trim
        selected = start
        previewEdge(start)
    }

    // Keep the preview on the adjusted edge, including undo/redo and duration presets.
    var lastStart by remember { mutableLongStateOf(model.start) }
    var lastEnd by remember { mutableLongStateOf(model.end) }
    LaunchedEffect(model.start, model.end) {
        if (lastStart != model.start || lastEnd != model.end) {
            if (lastStart != model.start) player.scrub(model.start)
            else player.scrub(model.end, outStart = model.start)
            lastStart = model.start
            lastEnd = model.end
        }
    }
    LaunchedEffect(player) {
        snapshotFlow { player.position }.collect { time ->
            if (viewport.value.fraction(time) !in 0f..1f) viewport.value = viewport.value.centered(time)
        }
    }
    LaunchedEffect(running) {
        if (running) {
            full = false
            awaiting = true
            result = false
            player.pause()
        } else if (awaiting) {
            awaiting = false
            result = true
        }
    }
    val panelState = rememberSaveableStateHolder()
    val timeline: @Composable (Boolean) -> Unit = { compact ->
        panelState.SaveableStateProvider("timeline") {
            EditorTimeline(model, info, player, viewport, selected, compact, ::select) { editing = it }
        }
        if (model.loading) {
            StudioProgress(model.readPercent)
            ReadingTime(model.readStage, model.readPercent)
        }
    }
    val tools: @Composable ColumnScope.() -> Unit = {
        Row(Modifier.fillMaxWidth()) {
            for (item in Tool.entries) {
                Tab(tool == item, { tool = item }, Modifier.weight(1f), text = {
                    Text(item.name, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }, selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row {
            for (item in Tool.entries) HorizontalDivider(Modifier.weight(1f), thickness = 2.dp,
                color = if (tool == item) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer)
        }
        key(tool, if (tool == Tool.Trim) selected else null) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                model.error?.let { ProblemNotice(Problems.explain(it)) }
                when (tool) {
                    Tool.Trim -> TrimTools(model, info, player, running, selected, ::select,
                        { editing = it }, { selected = null }) { spec ->
                        player.pause()
                        DownloadService.startAsset(context, spec, model.uri)
                        offerNotifications()
                    }
                    Tool.Output -> OutputTools(model, info)
                    Tool.Effects -> if (model.format.animated) AnimatedOptions(model) else EditControls(model, info)
                    Tool.File -> {
                        val status by Jobs.state.collectAsStateWithLifecycle()
                        EditableTitle(info.title, model.name, model.preview().orEmpty(),
                            MaterialTheme.typography.titleMedium, model::rename)
                        HorizontalDivider()
                        Text("Source · ${LocalTime.format(info.durationMs)}", style = MaterialTheme.typography.titleSmall)
                        info.details.split("  •  ").forEach { Hint(it) }
                        if (!running && status.stage != "Ready")
                            OutlinedButton({ result = true }) { Text("Last export") }
                        TextButton({ minimize() }) { Text("Back to files") }
                    }
                }
            }
        }
    }
    val export: @Composable () -> Unit = {
        if (!running) ExportBar(model, info, { tool = Tool.Output }) {
            model.job()?.let {
                player.pause()
                DownloadService.startLocal(context, it)
                offerNotifications()
            }
        }
    }
    // Resize the same TextureView. Attaching a second surface while paused can
    // advance the decoder one picture without advancing the playhead.
    Column(Modifier.fillMaxSize()) {
        if (!full) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ minimize() }) { Icon(Back, "Back to converter") }
            Column(Modifier.weight(1f).clickable { tool = Tool.File }) {
                Text(model.name ?: info.title, style = MaterialTheme.typography.titleSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(LocalTime.format(info.durationMs), info.details.substringBefore("  •  ")
                    .takeIf { it.isNotBlank() }).joinToString("  ·  "), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            IconButton(model::undo, enabled = model.canUndo) { Icon(Undo, "Undo") }
            IconButton(model::redo, enabled = model.canRedo) { Icon(Redo, "Redo") }
            IconButton({ help = true }) { Icon(Help, "Gesture guide") }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val height = maxHeight
            val width = maxWidth
            val wide = width >= 630.dp && width > height - (if (full) 48.dp else 0.dp)
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        if (info.video) SourceMonitor(model, info, player, Modifier.weight(1f).fillMaxWidth(), full) { full = !full }
                        else AudioMonitor(player, Modifier.weight(1f).fillMaxWidth())
                        if (!full) {
                            Transport(model, player)
                            export()
                        }
                    }
                    if (!full) Column(Modifier.weight(1.12f).fillMaxHeight()) {
                        if (height > 240.dp) timeline(true)
                        panelState.SaveableStateProvider("tools") { tools() }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    if (height >= 455.dp || full) {
                        if (info.video) SourceMonitor(model, info, player, Modifier.fillMaxWidth()
                            .height(if (full) height else minOf(width * 9 / 16, height * .28f)), full) { full = !full }
                        else AudioMonitor(player, Modifier.fillMaxWidth().height(64.dp))
                    }
                    if (!full) {
                        if (height > 215.dp) Transport(model, player)
                        if (height >= 360.dp) timeline(height < 650.dp)
                        Column(Modifier.weight(1f)) { panelState.SaveableStateProvider("tools") { tools() } }
                        export()
                    }
                }
            }
        }
    }

    editing?.let { start ->
        TimeDialog(model, info, start, { editing = null }) { time ->
            model.move(start, time)
            select(start)
            editing = null
        }
    }
    if (help) AlertDialog(onDismissRequest = { help = false }, title = { Text("Editor gestures") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Tap the timeline to seek. Drag the white playhead to scrub.")
            Text("Pinch to zoom. Swipe the zoomed waveform to pan. Tap the zoom value to fit the file.")
            Text("Drag IN or OUT to trim. Hold a handle for a closer view, or double-tap it to enter a time.")
            Text("Tap Step to change precision. Hold − or + in Fine trim to move continuously.")
            Text("Hold inside the selection, then drag to move it without changing its length. Tap with two fingers to undo.")
            if (info.video) {
                Text("Tap the picture to play or pause. Double-tap left or right to skip five seconds. In full screen, tap for controls, swipe to scrub or pinch to inspect details.")
                Text("Use ±1f to step through frames. Tap the timecode for the frame number (≈ means estimated). OUT shows the last included frame.")
                Text("Diamonds mark detected keyframes. Use ‹◆ and ◆› to jump. Snap attracts the cursor and handles to nearby keyframes.")
            }
            Text("Drag the overview below a zoomed timeline to move around the file. Compare A / B when changing volume or mute. Fades apply on export.")
        }
    }, confirmButton = { TextButton({ help = false }) { Text("Got it") } })
    if (result && !running && !prompting) ModalBottomSheet(onDismissRequest = { result = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
            JobPanel(context) { result = false; onEdit(it) }
            TextButton({ result = false }) { Text("Return to editor") }
        }
    }
}

@Composable
private fun AudioMonitor(player: ClipPlayer, modifier: Modifier) {
    Surface(modifier, color = Stage, contentColor = Mint) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Icon(AudioSymbol, "Source audio")
            Spacer(Modifier.width(10.dp))
            Text(if (player.failed) "Preview unavailable" else LocalTime.format(player.position),
                fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.headlineSmall)
            CompareButton(player, Modifier.padding(start = 12.dp))
        }
    }
}

@Composable
private fun OutputTools(model: LocalConverterModel, info: LocalInfo) {
    if (info.video && info.audio) {
        ChipRow {
            FilterChip(!model.audioOnly, { if (model.audioOnly) model.setTrack(false) }, label = { Text("Video") })
            FilterChip(model.audioOnly, { if (!model.audioOnly) model.setTrack(true) }, label = { Text("Audio only") })
        }
        Hint("Switching tracks resets effects. Undo restores them.")
    }
    LocalFormatMenu(model)
    if (model.format.animated) AnimatedOptions(model)
    else if (model.format == LocalFormat.ORIGINAL) {
        Hint("Copy without re-encoding. For precise video cuts, choose H.264 or VP9.")
    } else {
        Hint("Re-encodes the selected tracks. Adjust quality under Effects.")
    }
    Hint("Saves as ${model.preview().orEmpty()}")
}

@Composable
private fun ExportBar(model: LocalConverterModel, info: LocalInfo, output: () -> Unit, export: () -> Unit) {
    val copy = model.format == LocalFormat.ORIGINAL
    val clipped = model.start != 0L || model.end != info.durationMs
    val mode = when {
        model.format.animated -> "No audio"
        model.audioOnly -> "Audio"
        !info.audio || model.edits.mute -> "Video only"
        else -> "Video + audio"
    }
    val length = LocalTime.format(model.edits.outputMs(model.end - model.start))
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f).clickable(onClick = output)) {
                Text(if (copy) "Stream copy · $mode" else "${model.format.label()} · $mode",
                    style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val note = if (copy && clipped && !model.audioOnly) "Keyframe cut" else if (copy) "Original" else "Encode"
                Text("$length · $note", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(export) { Text("Export") }
        }
    }
}

@Composable
private fun TrimTools(model: LocalConverterModel, info: LocalInfo, player: ClipPlayer, running: Boolean,
                      selected: Boolean?, select: (Boolean) -> Unit, edit: (Boolean) -> Unit, done: () -> Unit,
                      saveFrame: (AssetSpec) -> Unit) {
    val length = model.end - model.start
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (start in listOf(true, false)) {
            val marker = if (start) "IN" else "OUT"
            val time = if (start) model.start else model.end
            Surface(onClick = { edit(start) }, modifier = Modifier.weight(1f),
                shape = MaterialTheme.shapes.medium, color = if (selected == start)
                    MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(marker, style = MaterialTheme.typography.labelSmall)
                    Text(LocalTime.format(time), style = MaterialTheme.typography.labelLarge, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
    if (selected != null) {
        var step by rememberSaveable { mutableLongStateOf(100) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text(if (selected) "Fine trim · IN" else "Fine trim · OUT", style = MaterialTheme.typography.titleSmall)
            TextButton({ step = when (step) { 100L -> 10L; 10L -> 1L; else -> 100L } }) { Text("Step: $step ms") }
            TextButton(done) { Text("Done") }
        }
        ChipRow {
            Nudge(model, selected, -step)
            Nudge(model, selected, step)
            FilledTonalButton({
                if (selected) player.play(model.start, minOf(model.end, model.start + 2000))
                else player.play(maxOf(model.start, model.end - 2000), model.end)
            }, enabled = !player.failed) { Text(if (selected) "Play start" else "Play end") }
        }
    }
    ChipRow {
        TextButton({ model.move(true, player.position) }, enabled = player.position < model.end) { Text("Set IN") }
        TextButton({ model.move(false, player.position) }, enabled = player.position > model.start) { Text("Set OUT") }
        Text(LocalTime.format(length) + " selected", Modifier.align(Alignment.CenterVertically),
            style = MaterialTheme.typography.labelMedium)
    }
    TimingControls(model, info, running, saveFrame)
    if (info.video) MarkerFrames(checkNotNull(model.uri), info.durationMs,
        model.frameIndex?.firstIncluded(model.start) ?: model.start,
        model.frameIndex?.lastIncluded(model.start, model.end) ?: endPreviewMs(model.start, model.end, info.fps),
        selected, select)
    Hint("Pinch to zoom. Tap a handle to fine-tune or a time to type it.")
}

@Composable
private fun Nudge(model: LocalConverterModel, start: Boolean, delta: Long) {
    val source = remember { MutableInteractionSource() }
    fun advance(token: Any? = null) {
        model.move(start, (if (start) model.start else model.end) + delta, token)
    }
    // Let the button own click, keyboard and scroll cancellation. A held press
    // repeats until release/cancel, sharing one history entry across all steps.
    var repeating by remember { mutableStateOf(false) }
    LaunchedEffect(source, start, delta) {
        source.interactions.collectLatest { interaction ->
            if (interaction is PressInteraction.Press) {
                repeating = false
                delay(400)
                repeating = true
                while (true) {
                    advance(interaction)
                    delay(90)
                }
            } else if (interaction is PressInteraction.Cancel) repeating = false
        }
    }
    OutlinedButton(onClick = {
        if (!repeating) advance()
        repeating = false
    }, interactionSource = source) {
        Text(if (delta > 0) "+$delta ms" else "−${-delta} ms")
    }
}

@Composable
private fun TimeDialog(model: LocalConverterModel, info: LocalInfo, start: Boolean, dismiss: () -> Unit, apply: (Long) -> Unit) {
    val initial = LocalTime.format(if (start) model.start else model.end)
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length)))
    }
    val time = LocalTime.parse(field.text)
    val error = when {
        time == null -> "Use seconds or m:ss, up to three decimals."
        time > info.durationMs -> "Beyond ${LocalTime.format(info.durationMs)}."
        if (start) time >= model.end else time <= model.start -> "End must be after start."
        else -> null
    }
    val focus = remember { FocusRequester() }
    fun save() { if (error == null && time != null) apply(time) }
    AlertDialog(onDismissRequest = dismiss, title = { Text(if (start) "Start time" else "End time") }, text = {
        LaunchedEffect(Unit) { focus.requestFocus() }
        OutlinedTextField(field, { field = it }, Modifier.focusRequester(focus), singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }), isError = error != null,
            supportingText = { Text(error ?: "Seconds or m:ss.SSS") })
    }, confirmButton = { TextButton(::save, enabled = error == null) { Text("Apply") } },
        dismissButton = { TextButton(dismiss) { Text("Cancel") } })
}
