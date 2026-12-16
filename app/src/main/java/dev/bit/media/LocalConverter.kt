package dev.bit.media

import android.app.Application
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
    internal var minimized by mutableStateOf(false)
    internal var frameIndex by mutableStateOf<FrameIndex?>(null)
        private set
    internal var snapKeys by mutableStateOf(false)
    private var indexing: Job? = null

    private fun indexVideo(uri: Uri, media: LocalInfo) {
        if (!media.video) return
        frameIndex = FrameIndex(media.durationMs, media.fps)
        indexing = viewModelScope.launch {
            frameIndex = videoSamples(getApplication(), uri, media)
        }
    }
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
    val defaultCrf get() = if (format == LocalFormat.VP9 || format == LocalFormat.ORIGINAL &&
        edits.container == ContainerMode.WEBM) 33 else 21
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

    // History is per document. A gesture token coalesces all moves during one drag.
    internal data class Settings(val start: Long, val end: Long, val audioOnly: Boolean, val format: LocalFormat,
                                 val edits: Edits, val name: String?, val motion: Motion) {
        val output get() = OutputPreset(audioOnly, format, edits, motion)
    }
    private fun settings() = Settings(start, end, audioOnly, format, edits, name, motion)
    internal fun plan(): ExportPlan {
        val media = checkNotNull(info)
        val keys = frameIndex?.keys
        val aligned = keys != null && (start == 0L || keys.binarySearch(start) >= 0) &&
            (end == media.durationMs || keys.binarySearch(end) >= 0)
        return ExportPlan(media, start, end, format, audioOnly, edits, motion, aligned)
    }
    private val store = EditorStore(application)
    internal var presets by mutableStateOf(store.presets())
        private set
    internal var draft by mutableStateOf(store.load())
        private set
    internal var cursor = 0L
    private var saving: Job? = null

    internal fun preset(label: String, remove: Boolean = false) {
        val key = presets.keys.firstOrNull { it.equals(label, true) } ?: label
        store.preset(key, if (remove) null else settings().output)
        presets = store.presets()
    }

    internal fun applyPreset(value: OutputPreset) = change {
        if (value.supports(checkNotNull(info))) {
            audioOnly = value.audioOnly
            format = value.format
            edits = value.edits
            motion = value.motion
        }
    }

    internal fun discardDraft() {
        saving?.cancel()
        store.save(draft, null)
        draft = null
    }

    internal fun saveDraft() {
        val media = info ?: return
        val next = EditorDraft(uri ?: return, media.title, media.durationMs, media.tracks.bytes,
            settings(), cursor.coerceIn(0, media.durationMs), snapKeys)
        store.save(draft, next)
        draft = next
    }

    internal fun scheduleSave() {
        saving?.cancel()
        saving = viewModelScope.launch { delay(300); saveDraft() }
    }
    private val past = mutableStateListOf<Settings>()
    private val future = mutableStateListOf<Settings>()
    private var lastGesture: Any? = null
    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()

    private fun change(gesture: Any? = null, block: () -> Unit) {
        val before = settings()
        block()
        if (settings() == before) return
        if (gesture == null || gesture !== lastGesture) {
            if (past.size == 64) past.removeAt(0)
            past.add(before)
        }
        lastGesture = gesture
        future.clear()
        scheduleSave()
    }

    fun undo() = restoreStep(past, future)
    fun redo() = restoreStep(future, past)
    private fun restoreStep(source: MutableList<Settings>, destination: MutableList<Settings>) {
        if (source.isEmpty()) return
        lastGesture = null
        destination.add(settings())
        restoreEdits(source.removeAt(source.lastIndex))
        scheduleSave()
    }

    private fun clearHistory() {
        saving?.cancel()
        cursor = 0
        indexing?.cancel()
        frameIndex = null
        snapKeys = false
        past.clear()
        future.clear()
        lastGesture = null
        minimized = false
    }

    fun rename(value: String?) = change { name = value }
    fun animate(value: Motion) = change { motion = value }

    fun open(source: Uri) = scan(source, null)

    internal fun resumeDraft(source: Uri) = scan(source, null, locate = true)

    private fun scan(source: Uri, resume: Snapshot?, locate: Boolean = false) {
        saveDraft()
        val saved = draft?.takeIf { locate || it.uri == source }
        clearHistory()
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
                        viewModelScope.launch update@{
                            if (generation == id) {
                                if (locate && saved != null && !saved.matches(result)) {
                                    error = "This file does not match the saved edit. Choose the original source."
                                    return@update
                                }
                                info = result
                                indexVideo(source, result)
                                if (resume != null && resume.info == result) restoreEdits(resume.settings)
                                else if (saved != null && saved.matches(result)) {
                                    restoreEdits(saved.settings)
                                    cursor = saved.cursor
                                    snapKeys = saved.snap
                                } else {
                                    start = 0
                                    end = result.durationMs
                                    loadTrack(!result.video)
                                }
                                scheduleSave()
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

    fun setTrack(onlyAudio: Boolean) = change { loadTrack(onlyAudio) }
    private fun loadTrack(onlyAudio: Boolean) {
        audioOnly = onlyAudio
        val output = ConverterOutput(info?.video == true, onlyAudio)
        format = output.formats.firstOrNull { it.name == prefs.getString(preferenceKey, null) } ?: output.default
        edits = Edits(crf = if (format == LocalFormat.VP9) 33 else 21)
    }

    fun choose(value: LocalFormat) = change {
        if (value == format) return@change
        format = value
        edits = when {
            value.animated -> Edits()
            audioOnly && value in listOf(LocalFormat.FLAC, LocalFormat.WAV) ->
                edits.copy(bitrate = 0, quality = QualityMode.AUTO)
            else -> edits.copy(crf = defaultCrf)
        }
    }

    fun applyEdits(value: Edits) = change {
        val updateCrf = value.container != edits.container && format == LocalFormat.ORIGINAL && edits.crf == defaultCrf
        edits = value
        if (updateCrf) edits = value.copy(crf = defaultCrf)
    }

    fun resetOutput() = change {
        format = LocalFormat.ORIGINAL
        edits = Edits()
    }

    fun fullRange() { info?.let { bounds(0, it.durationMs) } }
    fun duration(seconds: Int) { info?.let { bounds(start, selectionEnd(start, seconds, it.durationMs)) } }

    internal fun bounds(a: Long, b: Long, gesture: Any? = null) {
        if (a >= 0 && a < b && b <= (info?.durationMs ?: 0L)) change(gesture) {
            start = a
            end = b
        }
    }

    fun move(isStart: Boolean, ms: Long, gesture: Any? = null) {
        val duration = info?.durationMs ?: return
        if (isStart) bounds(ms.coerceIn(0, end - 1), end, gesture)
        else bounds(start, ms.coerceIn(start + 1, duration), gesture)
    }

    internal class Snapshot(
        val uri: Uri?, val info: LocalInfo?, val wave: List<Float>, val loading: Boolean, val error: String?,
        val settings: Settings, val asset: AssetPreview?,
    )

    /** Closes the file and clears the editor. A running export is not affected. */
    internal fun reset(): Snapshot {
        val saved = Snapshot(uri, info, wave, loading, error, settings(), asset)
        if (info != null) discardDraft()
        clearHistory()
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
        clearHistory()
        restoreEdits(saved.settings)
        saved.info?.let { indexVideo(source, it) }
        saveDraft()
    }

    private fun restoreEdits(saved: Settings) {
        start = saved.start
        end = saved.end
        motion = saved.motion
        audioOnly = saved.audioOnly
        edits = saved.edits
        format = saved.format
        name = saved.name
    }

    /** Use the same resolved container as the exporter. */
    fun preview(): String? {
        val media = info ?: return null
        val clipped = start != 0L || end != media.durationMs
        val ext = ".${plan().extension}"
        return ExportName.base(media.title, name, if (clipped) clipLabel(start, end) else "") + ext
    }

    fun job(): LocalJob? {
        val source = uri ?: return null
        val media = info ?: return null
        val plan = plan()
        if (plan.problem != null) return null
        saveDraft()
        prefs.edit().putString(preferenceKey, format.name).putInt("size", motion.size)
            .putInt("fps", motion.fps).apply()
        return LocalJob(source, media, start, end, format, audioOnly, name, motion, edits, plan.aligned)
    }

    override fun onCleared() {
        ++generation
        backend?.cancel()
        super.onCleared()
    }
}

internal const val CONVERTER_CLEARED = "Converter cleared"

@Composable
fun LocalConverter() {
    val model: LocalConverterModel = viewModel()
    val running by Jobs.running.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.open(uri)
    }
    val locate = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.resumeDraft(uri)
    }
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
                    val draft = model.draft
                    if (draft != null && !model.loading) {
                        Text("Saved edit · ${draft.title}", style = MaterialTheme.typography.titleSmall)
                        Hint("${LocalTime.format(draft.settings.start)} – ${LocalTime.format(draft.settings.end)}")
                        Button({ model.resumeDraft(draft.uri) }) { Text("Resume saved edit") }
                        Hint("If access has expired, select the same file again.")
                        ChipRow {
                            TextButton({ locate.launch(sourceTypes) }) { Text("Locate source") }
                            TextButton(model::discardDraft) { Text("Discard edit") }
                        }
                    } else if (model.uri == null) TrimIllustration(fromLink = false)
                } else {
                    Text("${if (info.video) "Video" else "Audio"}  •  ${LocalTime.format(info.durationMs)}",
                        style = MaterialTheme.typography.bodyMedium)
                    if (info.details.isNotEmpty()) Hint(info.details)
                    Text(model.name ?: info.title, style = MaterialTheme.typography.titleMedium)
                    Button({ model.minimized = false }, Modifier.fillMaxWidth()) { Text("Resume editing") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (model.uri == null) Button({ picker.launch(sourceTypes) }) { Text("Choose file") }
                    else OutlinedButton({ picker.launch(sourceTypes) }) { Text("Change file") }
                    if (model.uri != null) TextButton(onClick = {
                        val saved = model.reset()
                        val result = Jobs.dismissResult()
                        undo.offer(CONVERTER_CLEARED) {
                            if (model.uri == null) {
                                model.restore(saved)
                                result?.let(Jobs::restoreResult)
                            }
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
    }
}

internal fun LocalFormat.label() = when (this) {
    LocalFormat.ORIGINAL -> "Auto · prefer copy"
    LocalFormat.COPY -> "Copy only"
    LocalFormat.H264 -> "H.264"
    LocalFormat.VP9 -> "VP9"
    LocalFormat.GIF -> "GIF · animated image"
    LocalFormat.WEBP -> "WebP · animated image"
    LocalFormat.OPUS -> "Opus"
    LocalFormat.WAV -> "PCM · 16-bit"
    else -> name
}

/** Size and frame rate for GIF and WebP, with a hint about how quickly animated images grow. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AnimatedOptions(model: LocalConverterModel) {
    val motion = model.motion
    Text("Longest side", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Motion.SIZES.forEach { size ->
            FilterChip(motion.size == size, { model.animate(motion.copy(size = size)) }, label = { Text("$size px") })
        }
    }
    Text("Frame rate", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Motion.RATES.forEach { fps ->
            FilterChip(motion.fps == fps, { model.animate(motion.copy(fps = fps)) }, label = { Text("$fps fps") })
        }
    }
    val long = model.end - model.start > AnimatedImage.LONG_CLIP_MS
    Text(if (long) "Animated images grow with every frame. For chats, keep it under about 10 seconds."
        else if (model.format == LocalFormat.WEBP) "WebP is smaller and more colourful than GIF; GIF works everywhere."
        else "Plays in a loop without sound. GIF works in nearly every app.",
        style = MaterialTheme.typography.bodySmall,
        color = if (long) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
}
