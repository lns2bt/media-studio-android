package dev.bit.media

import android.app.Application
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

class LocalConverterModel(application: Application) : AndroidViewModel(application) {
    var uri by mutableStateOf<Uri?>(null)
        private set
    var info by mutableStateOf<LocalInfo?>(null)
        private set
    var wave by mutableStateOf<List<Float>>(emptyList())
        private set
    var readStage by mutableStateOf("Reading source")
        private set
    var readPercent by mutableStateOf<Int?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var start by mutableLongStateOf(0)
        private set
    var end by mutableLongStateOf(0)
        private set
    var from by mutableStateOf("")
        private set
    var until by mutableStateOf("")
        private set
    var audioOnly by mutableStateOf(false)
        private set
    var format by mutableStateOf(LocalFormat.ORIGINAL)
        private set
    /** File name chosen by the user; null derives it from the title. */
    var name by mutableStateOf<String?>(null)
    /** GIF and WebP settings; kept across files like other preferences. */
    var motion by mutableStateOf(Motion())
    private val prefs = application.getSharedPreferences("converter", Application.MODE_PRIVATE)
    internal var asset by mutableStateOf<AssetPreview?>(null)
        private set
    var edits by mutableStateOf(Edits())
        private set
    val defaultCrf get() = if (format == LocalFormat.VP9) 33 else 21
    var loop by mutableStateOf(prefs.getBoolean("loop", false))
        private set
    fun toggleLoop() {
        loop = !loop
        prefs.edit().putBoolean("loop", loop).apply()
    }
    init { motion = Motion(prefs.getInt("size", 480), prefs.getInt("fps", 15)) }
    private var backend: Backend? = null
    private var request: Job? = null
    private var generation = 0L

    fun open(source: Uri) = scan(source, null)

    private fun scan(source: Uri, resume: Snapshot?) {
        val id = ++generation
        request?.cancel()
        backend?.cancel()
        val reader = Backend(getApplication<Application>())
        backend = reader
        uri = source
        asset = null
        info = null
        name = null
        wave = emptyList()
        readStage = "Reading source"
        readPercent = null
        loading = true
        error = null
        request = viewModelScope.launch {
            try {
                val preview = runInterruptible(Dispatchers.IO) { Assets.inspect(getApplication(), source) }
                if (generation != id) return@launch
                if (preview != null) {
                    asset = preview
                    return@launch
                }
                runInterruptible(Dispatchers.IO) {
                    reader.inspectLocal(source, onInfo = { result ->
                        viewModelScope.launch {
                            if (generation == id) {
                                info = result
                                if (resume != null && resume.info == result) restoreEdits(resume)
                                else {
                                    bounds(0, result.durationMs)
                                    setTrack(!result.video)
                                }
                            }
                        }
                    }, onProgress = { stage, percent ->
                        viewModelScope.launch {
                            if (generation == id) {
                                readStage = stage
                                readPercent = percent
                            }
                        }
                    }) { samples ->
                        viewModelScope.launch { if (generation == id) wave = samples }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation == id) error = e.localizedMessage ?: "Could not open this file."
            } finally {
                if (generation == id) {
                    loading = false
                    backend = null
                }
            }
        }
    }

    private val preferenceKey get() = when {
        info?.video != true -> "audio"
        audioOnly -> "extract"
        else -> "video"
    }

    fun setTrack(onlyAudio: Boolean) {
        audioOnly = onlyAudio
        val output = ConverterOutput(info?.video == true, onlyAudio)
        format = output.formats.firstOrNull { it.name == prefs.getString(preferenceKey, null) } ?: output.default
        edits = Edits(crf = defaultCrf)
    }

    fun choose(value: LocalFormat) {
        format = value
        edits = when {
            value.animated -> Edits()
            value == LocalFormat.ORIGINAL -> Edits(mute = edits.mute)
            else -> edits.copy(crf = defaultCrf, bitrate = if (value == LocalFormat.FLAC) 0 else edits.bitrate)
        }
    }

    fun applyEdits(value: Edits) {
        if (format == LocalFormat.ORIGINAL && value.needsEncoder)
            format = if (audioOnly) LocalFormat.MP3 else LocalFormat.H264
        edits = value
    }

    fun fullRange() { info?.let { bounds(0, it.durationMs) } }
    fun duration(seconds: Int) { info?.let { bounds(start, selectionEnd(start, seconds, it.durationMs)) } }

    private fun bounds(a: Long, b: Long) {
        start = a
        end = b
        from = LocalTime.format(a)
        until = LocalTime.format(b)
    }

    fun move(isStart: Boolean, ms: Long) {
        val duration = info?.durationMs ?: return
        if (isStart) bounds(ms.coerceIn(0, end - 1), end)
        else bounds(start, ms.coerceIn(start + 1, duration))
    }

    val rangeError: String?
        get() {
            val a = LocalTime.parse(from)
            val b = LocalTime.parse(until)
            return when {
                a == null || b == null -> "Use seconds or m:ss, with up to three decimal places."
                a >= b -> "End must be later than start."
                b > (info?.durationMs ?: 0) -> "End exceeds the file duration."
                else -> null
            }
        }

    fun edit(isStart: Boolean, text: String) {
        if (isStart) from = text else until = text
        if (rangeError == null) {
            start = LocalTime.parse(from)!!
            end = LocalTime.parse(until)!!
        }
    }

    internal class Snapshot(
        val uri: Uri?, val info: LocalInfo?, val wave: List<Float>, val loading: Boolean, val error: String?,
        val start: Long, val end: Long, val from: String, val until: String, val audioOnly: Boolean,
        val format: LocalFormat, val name: String?, val edits: Edits, val asset: AssetPreview?,
    )

    /** Closes the file and clears the editor. A running export is not affected. */
    internal fun reset(): Snapshot {
        val saved = Snapshot(uri, info, wave, loading, error, start, end, from, until, audioOnly, format, name, edits, asset)
        ++generation
        request?.cancel()
        backend?.cancel()
        backend = null
        uri = null
        asset = null
        info = null
        wave = emptyList()
        loading = false
        error = null
        start = 0
        end = 0
        from = ""
        until = ""
        audioOnly = false
        format = LocalFormat.ORIGINAL
        name = null
        return saved
    }

    internal fun restore(saved: Snapshot) {
        val source = saved.uri ?: return
        // The editor is already usable while peaks are being built. Preserve edits
        // across a restarted scan only if the file still matches the snapshot.
        if (saved.loading || (saved.info == null && saved.asset == null)) {
            scan(source, saved)
            return
        }
        ++generation
        request?.cancel()
        backend?.cancel()
        backend = null
        uri = source
        asset = saved.asset
        info = saved.info
        wave = saved.wave
        loading = false
        error = saved.error
        restoreEdits(saved)
    }

    private fun restoreEdits(saved: Snapshot) {
        start = saved.start
        end = saved.end
        from = saved.from
        until = saved.until
        audioOnly = saved.audioOnly
        edits = saved.edits
        format = saved.format
        name = saved.name
    }

    /** The file name the next export receives; the extension is known unless the original is kept. */
    fun preview(): String? {
        val media = info ?: return null
        val clipped = rangeError == null && (start != 0L || end != media.durationMs)
        val ext = when (format) {
            LocalFormat.ORIGINAL -> ""
            LocalFormat.MP3 -> ".mp3"
            LocalFormat.AAC -> ".m4a"
            LocalFormat.OPUS -> ".opus"
            LocalFormat.FLAC -> ".flac"
            LocalFormat.H264 -> ".mp4"
            LocalFormat.VP9 -> ".webm"
            LocalFormat.GIF -> ".gif"
            LocalFormat.WEBP -> ".webp"
        }
        return ExportName.base(media.title, name, if (clipped) clipLabel(start, end) else "") + ext
    }

    fun job(): LocalJob? {
        val source = uri ?: return null
        val media = info ?: return null
        if (rangeError != null) return null
        prefs.edit().putString(preferenceKey, format.name).putInt("size", motion.size)
            .putInt("fps", motion.fps).apply()
        return LocalJob(source, media, start, end, format, audioOnly, name, motion, edits)
    }

    override fun onCleared() {
        ++generation
        backend?.cancel()
        super.onCleared()
    }
}

@Composable
fun LocalConverter() {
    val model: LocalConverterModel = viewModel()
    val context = LocalContext.current
    val running by Jobs.running.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        // The editor is session-scoped. The export service receives its own read grant.
        if (uri != null) model.open(uri)
    }
    val notificationPrompt = rememberNotificationPrompt()
    val undo = LocalSnackbars.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val info = model.info
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (model.asset != null) {
                    Text("Source file", style = MaterialTheme.typography.titleMedium)
                } else if (info == null) {
                    Text("Source file", style = MaterialTheme.typography.titleMedium)
                    Text("Choose audio, video, an image or a plain text file.", style = MaterialTheme.typography.bodyMedium)
                    if (model.uri == null) TrimIllustration(fromLink = false)
                } else {
                    Text("${if (info.video) "Video" else "Audio"}  •  ${LocalTime.format(info.durationMs)}",
                        style = MaterialTheme.typography.bodyMedium)
                    if (info.details.isNotEmpty()) Hint(info.details)
                    EditableTitle(info.title, model.name, model.preview().orEmpty(),
                        MaterialTheme.typography.titleMedium) { model.name = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { picker.launch(sourceTypes) }) {
                        Text(if (model.uri == null) "Choose file" else "Change file")
                    }
                    if (model.uri != null) TextButton(onClick = {
                        val saved = model.reset()
                        val result = Jobs.dismissResult()
                        undo.offer("Converter cleared") {
                            model.restore(saved)
                            result?.let(Jobs::restoreResult)
                        }
                    }) {
                        Icon(CloseSymbol, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reset")
                    }
                }
                if (model.loading) {
                    StudioProgress(model.readPercent)
                    ReadingTime(model.readStage, model.readPercent)
                }
                model.error?.let { message ->
                    ProblemNotice(Problems.explain(message)) {
                        TextButton(onClick = { model.uri?.let(model::open) }) { Text("Try again") }
                    }
                }
            }
        }
        model.asset?.let { asset -> key(model.uri) { AssetEditor(model, asset, running) } }
        if (info != null) {
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Trim selection", style = MaterialTheme.typography.titleMedium)
                    Text("Drag the start and end markers, or enter exact times below.",
                        style = MaterialTheme.typography.bodyMedium)
                    LocalPreview(model, info)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(true, false).forEach { isStart ->
                            OutlinedTextField(if (isStart) model.from else model.until,
                                { model.edit(isStart, it) }, Modifier.weight(1f), singleLine = true,
                                isError = model.rangeError != null,
                                label = { Text(if (isStart) "Start" else "End") })
                        }
                    }
                    model.rangeError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        ?: Text("Selected: ${LocalTime.format(model.end - model.start)}",
                            style = MaterialTheme.typography.labelLarge)
                    TimingControls(model, info, running)
                }
            }
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Output", style = MaterialTheme.typography.titleMedium)
                    if (info.video && info.audio) {
                        Row(Modifier.fillMaxWidth().toggleable(model.audioOnly, role = Role.Checkbox,
                            onValueChange = model::setTrack).heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Checkbox(model.audioOnly, onCheckedChange = null)
                            Text("Audio only")
                        }
                    }
                    LocalFormatMenu(model)
                    if (model.format.animated) AnimatedOptions(model) else EditControls(model, info)
                    if (info.video && !model.audioOnly && model.format == LocalFormat.ORIGINAL &&
                        (model.start > 0 || model.end < info.durationMs))
                        Text("Original video cuts can begin at a nearby keyframe. Choose a video codec for a precise cut.",
                            style = MaterialTheme.typography.bodySmall)
                }
            }
            Button(modifier = Modifier.fillMaxWidth(), enabled = model.rangeError == null && !running,
                onClick = {
                    model.job()?.let { job ->
                        DownloadService.startLocal(context, job)
                        notificationPrompt {}
                    }
                }) { Text("Export selection") }
        }
    }
}

@Composable
private fun LocalFormatMenu(model: LocalConverterModel) {
    var expanded by remember { mutableStateOf(false) }
    val choices = remember(model.audioOnly, model.info?.video) {
        ConverterOutput(model.info?.video == true, model.audioOnly).formats
    }
    fun label(value: LocalFormat) = when (value) {
        LocalFormat.ORIGINAL -> "Keep original codec"
        LocalFormat.H264 -> "H.264 · MP4"
        LocalFormat.VP9 -> "VP9 · WebM"
        LocalFormat.GIF -> "GIF · animated image"
        LocalFormat.WEBP -> "WebP · animated image"
        LocalFormat.AAC -> "AAC · M4A"
        LocalFormat.OPUS -> "Opus · Ogg"
        else -> value.name
    }
    Box {
        OutlinedButton(onClick = { expanded = true }) { Text("Format: ${label(model.format)}  ▾") }
        DropdownMenu(expanded, { expanded = false }) {
            choices.forEach { format ->
                DropdownMenuItem(text = { Text(label(format)) }, onClick = {
                    model.choose(format)
                    expanded = false
                })
            }
        }
    }
}

/** Size and frame rate for GIF and WebP, with a hint about how quickly animated images grow. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AnimatedOptions(model: LocalConverterModel) {
    val motion = model.motion
    Text("Longest side", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Motion.SIZES.forEach { size ->
            FilterChip(motion.size == size, { model.motion = motion.copy(size = size) }, label = { Text("$size px") })
        }
    }
    Text("Frame rate", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Motion.RATES.forEach { fps ->
            FilterChip(motion.fps == fps, { model.motion = motion.copy(fps = fps) }, label = { Text("$fps fps") })
        }
    }
    val long = model.rangeError == null && model.end - model.start > AnimatedImage.LONG_CLIP_MS
    Text(if (long) "Animated images grow with every frame. For chats, keep it under about 10 seconds."
        else if (model.format == LocalFormat.WEBP) "WebP is smaller and more colourful than GIF; GIF works everywhere."
        else "Plays in a loop without sound. GIF works in nearly every app.",
        style = MaterialTheme.typography.bodySmall,
        color = if (long) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
}
