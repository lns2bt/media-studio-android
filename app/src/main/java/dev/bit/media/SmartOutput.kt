package dev.bit.media

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.bit.media.LocalFormat.*

private val Encode = Color(0xff9cc5ff)
private val LocalFormat?.action get() = when (this) { null -> "Removed"; COPY -> "Copy"; else -> "Encode" }
private val LocalFormat?.ink get() = when (this) { null -> Color.LightGray; COPY -> Mint; else -> Encode }

internal fun ExportPlan.summary() = buildAnnotatedString {
    append(extension.uppercase())
    if (info.video) withStyle(SpanStyle(color = video.ink)) { append("  ·  V ${video.action}") }
    if (info.audio) withStyle(SpanStyle(color = audio.ink)) { append("  ·  A ${audio.action}") }
}

internal fun ExportPlan.sizeLabel(): String {
    val size = estimatedBytes ?: return "Size unknown"
    val amount = if (size < 100_000) "${size / 1000} kB" else "%.2f MB".format(size / 1e6)
    return if (direct) amount else "≈ $amount"
}

private enum class Panel(val title: String) {
    VIDEO("Video"), AUDIO("Audio"), PRESETS("Presets"), DETAILS("Export details")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OutputTools(model: LocalConverterModel, info: LocalInfo) {
    val plan = model.plan()
    val edits = model.edits
    var panel by rememberSaveable { mutableStateOf<Panel?>(null) }
    ChipRow {
        if (info.video && info.audio) {
            FilterChip(model.audioOnly, { model.setTrack(!model.audioOnly) }, label = { Text("Audio only") })
        }
        TextButton({ panel = Panel.PRESETS }) { Text("Presets") }
        TextButton({ panel = Panel.DETAILS }) { Text("Details · FFmpeg") }
    }
    if (info.video && !model.audioOnly && !plan.animated) {
        Choice("Container", edits.container, ContainerMode.entries,
            { if (it == ContainerMode.AUTO) "Auto · ${plan.extension.uppercase()}" else it.name }) {
            model.applyEdits(edits.copy(container = it))
        }
    }
    if (info.video && !model.audioOnly) {
        TrackCard("Video", plan.video, plan.videoName, plan.videoEncode && edits.altersVideo) { panel = Panel.VIDEO }
    }
    if (info.audio && !plan.animated) {
        TrackCard("Audio", plan.audio, plan.audioName, plan.audioEncode && edits.altersAudio) { panel = Panel.AUDIO }
    }
    if (plan.animated) AnimatedOptions(model)
    Spacer(Modifier.height(6.dp))
    PlanNote(plan)
    Hint("Saves as ${model.preview()}")
    if (info.video && info.audio) Hint("Switching Audio only resets track settings and effects. Undo restores them.")
    OutlinedButton(model::resetOutput) { Text("Reset output and effects") }
    panel?.let { active ->
        ModalBottomSheet(onDismissRequest = { panel = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).navigationBarsPadding().imePadding()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(active.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton({ panel = null }) { Text("Done") }
                }
                Text(plan.summary(), style = MaterialTheme.typography.labelLarge)
                PlanNote(plan)
                Spacer(Modifier.height(10.dp))
                HorizontalDivider()
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (active) {
                        Panel.VIDEO -> VideoOptions(model, plan)
                        Panel.AUDIO -> AudioOptions(model, plan)
                        Panel.PRESETS -> Presets(model, info) { panel = null }
                        Panel.DETAILS -> Details(plan, model.preview().orEmpty())
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun TrackCard(label: String, codec: LocalFormat?, name: String?, modified: Boolean, click: () -> Unit) {
    Surface(onClick = click, color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.medium) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(name?.uppercase().orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                color = Color.LightGray, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (modified) Text("Modified", color = Amber, style = MaterialTheme.typography.labelSmall)
            Text("${codec.action}  ›", color = codec.ink, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun PlanNote(plan: ExportPlan) {
    val problem = plan.problem
    if (problem != null) Text(problem, color = Amber, style = MaterialTheme.typography.bodySmall)
    else {
        Text("${LocalTime.format(plan.duration)} · ${plan.sizeLabel()}" +
            when { plan.twoPass -> " · Two passes"; plan.rough && !plan.direct && !plan.animated -> " · Rough estimate"; else -> "" },
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (plan.keyCut) Text(if (plan.aligned) "Selection aligned to detected keyframes."
            else "Video copy cuts near keyframes. Encode for precise cuts.", color = if (plan.aligned) Mint else Amber,
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun <T> Choice(label: String, value: T, options: List<T>, display: (T) -> String, choose: (T) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable { menu = true }.heightIn(min = 46.dp).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Box {
            Text("${display(value)}  ▾", color = Mint, style = MaterialTheme.typography.titleSmall)
            DropdownMenu(menu, { menu = false }) {
                options.forEach { option ->
                    DropdownMenuItem(text = { Text(display(option), color = if (option == value) Mint else Color.Unspecified) },
                        onClick = { menu = false; choose(option) })
                }
            }
        }
    }
}

@Composable
private fun VideoOptions(model: LocalConverterModel, plan: ExportPlan) {
    val e = model.edits
    val src = plan.source
    Hint("Source · ${src.videoCodec.uppercase()} · ${src.width} × ${src.height} · %.2f fps".format(plan.info.fps))
    Choice("Codec", model.format, ConverterOutput(true, false).formats, LocalFormat::label, model::choose)
    if (plan.animated) {
        AnimatedOptions(model)
        return
    }
    if (model.format == COPY) {
        Hint("Copy only keeps the bitstream intact. Use Auto to allow filters and conversion.")
        return
    }
    if (plan.video == COPY) Hint("Auto copies the video until processing is needed. Select H.264 or VP9 to force an exact cut.")
    Choice("Quality", e.quality, QualityMode.entries, {
        when (it) {
            QualityMode.AUTO -> "Auto"
            QualityMode.CRF -> "Constant quality"
            QualityMode.BITRATE -> "Average bitrate"
            QualityMode.SIZE -> "Target size"
        }
    }) { model.applyEdits(e.copy(quality = it)) }
    when (e.quality) {
        QualityMode.AUTO, QualityMode.CRF -> if (plan.videoEncode) {
            val vp9 = plan.video == VP9
            NumberOption("CRF · lower is better", e.crf, if (vp9) listOf(24, 28, 33, 40) else listOf(18, 21, 24, 28),
                1..if (vp9) 63 else 51, "") { model.applyEdits(e.copy(crf = it, quality = QualityMode.CRF)) }
        }
        QualityMode.BITRATE -> NumberOption("Video bitrate", e.videoKbps, listOf(1000, 2500, 4000, 8000),
            50..200000, " kb/s") { model.applyEdits(e.copy(videoKbps = it)) }
        QualityMode.SIZE -> TargetSize(model, plan)
    }
    if (plan.videoEncode) Choice("Encoder effort", e.effort, EncoderEffort.entries,
        { it.name.lowercase().replaceFirstChar(Char::uppercase) }) { model.applyEdits(e.copy(effort = it)) }
    NumberOption("Maximum height", e.height, listOf(0, 480, 720, 1080, 2160), 0..4320, "p", "Original") {
        model.applyEdits(e.copy(height = it))
    }
    NumberOption("Frame rate", e.fps, listOf(0, 24, 25, 30, 50, 60), 0..120, " fps", "Original") {
        model.applyEdits(e.copy(fps = it))
    }
}

@Composable
private fun AudioOptions(model: LocalConverterModel, plan: ExportPlan) {
    val e = model.edits
    val src = plan.source
    Hint("Source · ${src.audioCodec.uppercase()} · ${src.sampleRate} Hz · ${src.channels} ch")
    if (!model.audioOnly) {
        FilterChip(e.mute, { model.applyEdits(e.copy(mute = !e.mute)) }, label = {
            Text(if (e.mute) "Audio removed · Restore" else "Remove audio")
        })
        if (e.mute) return
    }
    val selection = if (model.audioOnly) model.format else e.audioCodec
    Choice("Codec", selection, ConverterOutput(true, true).formats, LocalFormat::label) {
        if (model.audioOnly) model.choose(it)
        else model.applyEdits(e.copy(audioCodec = it, bitrate = if (it in listOf(FLAC, WAV)) 0 else e.bitrate))
    }
    if (selection == COPY) {
        Hint("Copy only keeps the original audio. Choose Auto to apply audio effects.")
        return
    }
    if (plan.audio == COPY) Hint("Auto keeps the original codec, sample rate and channels until processing is needed.")
    else Hint("Output · ${plan.audioName?.uppercase()} · ${plan.sampleRate} Hz · ${plan.channels} ch")
    if (selection !in listOf(FLAC, WAV)) {
        if (model.audioOnly) Choice("Rate control", e.quality, listOf(QualityMode.AUTO, QualityMode.SIZE),
            { if (it == QualityMode.SIZE) "Target size" else "Bitrate" }) {
            model.applyEdits(e.copy(quality = it))
        }
        if (model.audioOnly && e.quality == QualityMode.SIZE) TargetSize(model, plan)
        else NumberOption("Audio bitrate", e.bitrate, listOf(0, 96, 128, 192, 256, 320), 0..512, " kb/s", "Auto") {
            model.applyEdits(e.copy(bitrate = it))
        }
    }
    Choice("Channels", e.channels, listOf(0, 1, 2), { when (it) { 1 -> "Mono"; 2 -> "Stereo"; else -> "Original" } }) {
        model.applyEdits(e.copy(channels = it))
    }
    Choice("Sample rate", e.sampleRate, listOf(0, 8000, 16000, 22050, 24000, 32000, 44100, 48000, 96000),
        { if (it == 0) "Auto · prefer original" else "$it Hz" }) { model.applyEdits(e.copy(sampleRate = it)) }
    if (plan.audio == OPUS) Hint("Opus uses a 48 kHz playback clock. Sample rate controls the encoder input.")
}

@Composable
private fun TargetSize(model: LocalConverterModel, plan: ExportPlan) {
    val e = model.edits
    var editing by rememberSaveable { mutableStateOf(false) }
    val amount = (e.targetKb / 1000.0).toString()
    TextButton({ editing = true }) { Text("Target · $amount MB  ›") }
    if (plan.problem == null) Hint(if (model.audioOnly) "Audio · ${plan.audioKbps} kb/s"
        else "Video · ${plan.videoKbps} kb/s  ·  Audio · ${plan.audioKbps} kb/s")
    Hint("Approximate size, including a 2% allowance for the container. Actual size can vary.")
    if (editing) {
        var text by rememberSaveable { mutableStateOf(amount) }
        val kb = text.replace(',', '.').toBigDecimalOrNull()?.takeIf {
            it.scale() in 0..3 && it >= "0.001".toBigDecimal() && it <= 1000000.toBigDecimal()
        }?.movePointRight(3)?.toInt()
        AlertDialog(onDismissRequest = { editing = false }, title = { Text("Target size") }, text = {
            OutlinedTextField(text, { text = it.take(15) }, label = { Text("MB · decimal") }, singleLine = true,
                isError = kb == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                supportingText = { Text("0.001 – 1000000 MB") })
        }, confirmButton = {
            TextButton({ model.applyEdits(e.copy(targetKb = checkNotNull(kb))); editing = false },
                enabled = kb != null) { Text("Apply") }
        }, dismissButton = { TextButton({ editing = false }) { Text("Cancel") } })
    }
}

@Composable
private fun Presets(model: LocalConverterModel, info: LocalInfo, done: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val key = name.trim()
    val exists = model.presets.keys.any { it.equals(key, true) }
    Hint("Save track choices, quality and effects. File names and trim points stay with the current edit.")
    OutlinedTextField(name, { name = it.take(40) }, label = { Text("Preset name") }, singleLine = true,
        modifier = Modifier.fillMaxWidth())
    Button({ model.preset(key); name = "" }, enabled = key.isNotEmpty() && model.plan().problem == null) {
        Text(if (exists) "Replace preset" else "Save current settings")
    }
    OutlinedButton({ model.resetOutput(); done() }) { Text("Reset output and effects") }
    for ((label, preset) in model.presets) {
        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            val available = preset.supports(info)
            Column(Modifier.weight(1f).clickable(enabled = available) { model.applyPreset(preset); done() }
                .padding(vertical = 10.dp)) {
                Text(label, color = if (available) Mint else Color.Gray)
                val mode = when (preset.edits.quality) {
                    QualityMode.SIZE -> "${preset.edits.targetKb / 1000.0} MB"
                    QualityMode.BITRATE -> "${preset.edits.videoKbps} kb/s"
                    QualityMode.CRF -> "CRF ${preset.edits.crf}"
                    QualityMode.AUTO -> preset.format.label()
                }
                Text((if (preset.audioOnly) "Audio" else "Video") + " · $mode" +
                    if (available) "" else " · Unavailable", style = MaterialTheme.typography.labelSmall)
            }
            TextButton({ model.preset(label, remove = true) }) { Text("Delete") }
        }
    }
}

@Composable
private fun Details(plan: ExportPlan, file: String) {
    Text(file, style = MaterialTheme.typography.titleMedium)
    if (plan.direct) {
        Hint("Exact file copy. All original streams and metadata are retained. FFmpeg is not needed.")
        return
    }
    if (plan.problem != null) return
    if (plan.video != null) {
        Text("Video #${plan.source.videoIndex} · ${plan.source.videoCodec} → ${plan.videoName}" +
            if (plan.videoEncode && !plan.animated && !plan.constantQuality) " · ${plan.videoKbps} kb/s" else "")
        Hint(plan.reason(true))
    }
    if (plan.audio != null) {
        Text("Audio #${plan.source.audioIndex} · ${plan.source.audioCodec} → ${plan.audioName}" +
            " · ${plan.sampleRate} Hz · ${plan.channels} ch" +
            if (plan.audioEncode && plan.audio !in listOf(FLAC, WAV)) " · ${plan.audioKbps} kb/s" else "")
        Hint(plan.reason(false))
    }
    if (plan.omittedStreams > 0) Text("Omitted streams: ${plan.omittedStreams}", color = Amber)
    Hint("Only the selected first video and/or audio streams are mapped. Chapters are omitted.")
    if (plan.rough) Hint("Size is approximate. Constant quality uses the source bitrate as a reference. Content, keyframes and codec efficiency affect the result.")
    Text("FFmpeg", style = MaterialTheme.typography.titleMedium)
    Hint("Select text to copy. “input” and “result” are working files in a private folder.")
    SelectionContainer {
        Text(plan.commandText(), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
    }
}
