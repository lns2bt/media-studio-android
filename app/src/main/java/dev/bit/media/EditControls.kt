package dev.bit.media

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
internal fun NumberOption(label: String, value: Int, presets: List<Int>, range: IntRange, unit: String,
                          zero: String? = null, change: (Int) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    fun display(n: Int) = if (n == 0 && zero != null) zero else "$n$unit"
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        TextButton({ editing = true }) { Text("Edit · ${display(value)}") }
    }
    ChipRow {
        presets.forEach { option ->
            FilterChip(option == value, { change(option) }, label = { Text(display(option)) })
        }
    }
    if (editing) {
        var input by rememberSaveable { mutableStateOf(value.toString()) }
        val parsed = input.toIntOrNull()?.takeIf { it in range }
        AlertDialog(onDismissRequest = { editing = false }, title = { Text(label) }, text = {
            OutlinedTextField(input, { input = it }, singleLine = true, isError = parsed == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                supportingText = { Text("${range.first}–${range.last}$unit") })
        }, confirmButton = {
            TextButton({ parsed?.let(change); editing = false }, enabled = parsed != null) { Text("Apply") }
        }, dismissButton = { TextButton({ editing = false }) { Text("Cancel") } })
    }
}

@Composable
internal fun TimingControls(model: LocalConverterModel, info: LocalInfo, busy: Boolean) {
    ChipRow {
        OutlinedButton(model::fullRange) { Text("Full length") }
        for (seconds in listOf(5, 10, 15, 30, 60)) {
            OutlinedButton({ model.duration(seconds) }, enabled = model.rangeError == null) { Text("$seconds s") }
        }
    }
    if (info.video) {
        val context = LocalContext.current
        val prompt = rememberNotificationPrompt()
        var dialog by rememberSaveable { mutableStateOf(false) }
        TextButton({ dialog = true }, enabled = !busy && model.rangeError == null) { Text("Save frame…") }
        if (dialog) {
            var start by rememberSaveable { mutableStateOf(true) }
            var png by rememberSaveable { mutableStateOf(true) }
            val time = if (start) model.start else maxOf(model.start, model.end - 40L)
            AlertDialog(onDismissRequest = { dialog = false }, title = { Text("Save frame") }, text = {
                Column {
                    ChipRow {
                        FilterChip(start, { start = true }, label = { Text("Start") })
                        FilterChip(!start, { start = false }, label = { Text("End") })
                    }
                    Hint("Closest frame to ${LocalTime.format(time)} · original resolution")
                    ChipRow {
                        FilterChip(png, { png = true }, label = { Text("PNG") })
                        FilterChip(!png, { png = false }, label = { Text("JPEG") })
                    }
                }
            }, confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    val title = ExportName.base(info.title, model.name, "") + " · ${time}ms"
                    DownloadService.startAsset(context, AssetSpec(title, frameMs = time, png = png), model.uri)
                    dialog = false
                    prompt {}
                }) { Text("Save") }
            }, dismissButton = { TextButton({ dialog = false }) { Text("Cancel") } })
        }
    }
}

@Composable
internal fun EditControls(model: LocalConverterModel, info: LocalInfo) {
    val video = info.video && !model.audioOnly
    val edits = model.edits
    if (video && info.audio) {
        FilterChip(edits.mute, { model.applyEdits(edits.copy(mute = !edits.mute)) },
            label = { Text(if (edits.mute) "Muted" else "Mute video") })
    }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val length = edits.outputMs(model.end - model.start)
    if (edits.needsEncoder || edits.crf != model.defaultCrf) {
        Hint("Output ≈ ${LocalTime.format(length)} · ${edits.speed}×" +
            (if (edits.height > 0) " · ≤ ${edits.height}p" else "") +
            (if (info.audio && !edits.mute) " · ${edits.volume}% · fades ${edits.fadeIn}/${edits.fadeOut} ms" else ""))
    }
    TextButton({ expanded = !expanded }) { Text(if (expanded) "Hide advanced settings" else "Advanced settings ▾") }
    if (!expanded) return
    Hint("Preview plays the source. Effects apply on export. Changing track mode resets effects.")
    if (model.format == LocalFormat.ORIGINAL)
        Hint("Effects switch from stream copy to ${if (video) "H.264" else "MP3"}. Mute works without encoding.")
    NumberOption("Speed", (edits.speed * 100).roundToInt(), listOf(25, 50, 100, 150, 200, 400), 25..400, "%") {
        model.applyEdits(edits.copy(speed = it / 100.0))
    }
    if (video) {
        NumberOption("Max. height", edits.height, listOf(0, 480, 720, 1080), 0..4320, "p", "Original") {
            model.applyEdits(edits.copy(height = it))
        }
        if (model.format != LocalFormat.ORIGINAL) {
            NumberOption("CRF · lower is better", edits.crf, listOf(18, 21, 28, 33),
                1..if (model.format == LocalFormat.VP9) 63 else 51, "") { model.applyEdits(edits.copy(crf = it)) }
        }
    }
    if (info.audio && !edits.mute) {
        NumberOption("Volume", edits.volume, listOf(50, 100, 125, 150), 0..300, "%") {
            model.applyEdits(edits.copy(volume = it))
        }
        if (edits.volume > 100) Hint("Boosting may cause clipping.")
        for (intro in listOf(true, false)) {
            NumberOption(if (intro) "Fade in" else "Fade out", if (intro) edits.fadeIn else edits.fadeOut,
                listOf(0, 250, 500, 1000, 2000), 0..60000, " ms", "Off") {
                model.applyEdits(if (intro) edits.copy(fadeIn = it) else edits.copy(fadeOut = it))
            }
        }
        if (edits.fadeIn + edits.fadeOut > length) Hint("Fades overlap or exceed the output duration.")
        if (model.format != LocalFormat.FLAC) {
            NumberOption("Audio bitrate", edits.bitrate, listOf(0, 128, 192, 256, 320), 0..320, " kb/s", "Auto") {
                model.applyEdits(edits.copy(bitrate = if (it == 0) 0 else it.coerceAtLeast(32)))
            }
        }
    }
    OutlinedButton({ model.applyEdits(Edits(crf = model.defaultCrf)) }) { Text("Reset effects") }
}
