package dev.bit.media

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay

private val Play = symbol("Play", "M7 4v16l13-8z")
private val Pause = symbol("Pause", "M6 4h4v16H6z M14 4h4v16h-4z")
private val Repeat = symbol("Repeat", "M17 2l4 4-4 4V7H5v4H3V5h14z M7 22l-4-4 4-4v3h12v-4h2v6H7z")
private val Start = symbol("Start", "M5 5h2v14H5z M19 5L8 12l11 7z")
private val End = symbol("End", "M17 5h2v14h-2z M5 5l11 7-11 7z")
internal val Stage = Color(0xff141820)
internal val Mint = Color(0xff77e3cc)
internal val Amber = Color(0xffffc487)

/** The cursor may be outside the selection when setting a new in/out point. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class ClipPlayer(private val info: LocalInfo, initial: Long) : Player.Listener {
    private val duration = info.durationMs
    private val audio = PreviewAudio()
    private val handler = Handler(Looper.getMainLooper())
    private var scrubbing = false
    private var outBoundary: Long? = null
    val thumbnails = FilmstripCache()
    var index by mutableStateOf<FrameIndex?>(null)
        private set
    var compare by mutableStateOf(false)
    var modified by mutableStateOf(false)
    var atOut by mutableStateOf(false)
        private set
    val frameNumber get() = index?.number(position, atOut, playing) ?: -1
    var engine by mutableStateOf<ExoPlayer?>(null)
        private set
    var position by mutableLongStateOf(initial)
        private set
    var playing by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var ratio by mutableFloatStateOf(16f / 9f)
        private set
    var loop = false
    private var first = 0L
    private var limit = duration
    private var audition = false

    fun updateIndex(value: FrameIndex?) {
        if (index === value) return
        index = value
        if (atOut && !playing && !scrubbing) engine?.seekTo(decodeTime(outBoundary))
    }

    fun open(context: Context, uri: Uri, outStart: Long?) {
        engine = audio.createPlayer(context).also {
            it.setAudioAttributes(AudioAttributes.DEFAULT, true)
            it.setHandleAudioBecomingNoisy(true)
            it.addListener(this)
            outBoundary = outStart
            atOut = outStart != null || position == duration
            it.setMediaItem(MediaItem.fromUri(uri), decodeTime(outStart))
            it.prepare()
        }
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        engine?.removeListener(this)
        engine?.release()
        engine = null
    }

    override fun onVideoSizeChanged(size: VideoSize) {
        if (size.width > 0 && size.height > 0) ratio = size.width * size.pixelWidthHeightRatio / size.height
    }

    override fun onPlayerError(error: PlaybackException) {
        failed = true
        pause()
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        playing = playWhenReady
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED && playing) finish()
    }

    fun pause() {
        engine?.pause()
        playing = false
    }

    // Display the actual OUT time while showing the last included picture.
    private fun decodeTime(outStart: Long?): Long {
        return if (info.video && (outStart != null || position == duration))
            index?.lastIncluded(outStart ?: 0L, position) ?: endPreviewMs(outStart ?: 0L, position, info.fps)
        else position.coerceAtMost(duration - 1)
    }

    fun listen(volume: Int, speed: Float) {
        modified = volume != 100 || speed != 1f
        if (!modified) compare = false
        engine?.let { audio.apply(it, if (compare) 100 else volume, if (compare) 1f else speed) }
    }

    // Let Media3 skip superseded decodes during bursts. Always settle on an exact seek,
    // including after cancellation or a drag that ends by lifting a second finger.
    private val settle = Runnable { seek(position, outBoundary) }
    fun scrub(ms: Long, finished: Boolean = false, outStart: Long? = null) {
        if (finished || !info.video) {
            seek(ms, outStart)
            return
        }
        if (!scrubbing) {
            pause()
            engine?.isScrubbingModeEnabled = true
            scrubbing = true
        }
        position = ms.coerceIn(0, duration)
        outBoundary = outStart
        atOut = outStart != null || position == duration
        engine?.seekTo(decodeTime(outStart))
        handler.removeCallbacks(settle)
        handler.postDelayed(settle, 120)
    }

    fun seek(ms: Long, outStart: Long? = null) {
        if (scrubbing) {
            handler.removeCallbacks(settle)
            engine?.isScrubbingModeEnabled = false
            scrubbing = false
        }
        pause()
        position = ms.coerceIn(0, duration)
        outBoundary = outStart
        atOut = outStart != null || position == duration
        engine?.seekTo(decodeTime(outStart))
    }

    fun step(forward: Boolean) {
        val target = index?.step(position, forward, atOut, playing) ?: return
        // Stepping forward from an exclusive OUT can change the image at the same timestamp.
        if (target != position || (atOut && forward && position < duration)) seek(target)
    }

    fun toggle(start: Long, end: Long) {
        if (playing) {
            val now = engine?.currentPosition?.coerceIn(0, duration) ?: position
            seek(index?.playingFrameTime(now) ?: now)
        } else play(start, end, false)
    }

    fun play(start: Long, end: Long, previewEdge: Boolean = true) {
        if (failed) return
        if (scrubbing) seek(position, outBoundary)
        atOut = false
        first = start
        limit = end
        audition = previewEdge
        if (previewEdge || position !in start until end || engine?.playbackState == Player.STATE_ENDED) seek(start)
        engine?.play()
    }

    private fun finish() {
        if (loop && !audition) {
            position = first
            engine?.seekTo(first)
            engine?.play()
        } else {
            seek(limit, first)
        }
    }

    fun tick() {
        val p = engine ?: return
        if (p.playbackState != Player.STATE_READY) return
        position = p.currentPosition.coerceIn(0, duration)
        if (position >= limit) finish()
    }
}

@Composable
internal fun rememberClipPlayer(uri: Uri, info: LocalInfo, model: LocalConverterModel): ClipPlayer {
    val context = LocalContext.current.applicationContext
    val owner = LocalLifecycleOwner.current
    var cursor by rememberSaveable(uri) { mutableLongStateOf(model.cursor) }
    var previewingOut by rememberSaveable(uri) { mutableStateOf(false) }
    val player = remember(uri) { ClipPlayer(info, cursor) }
    val loop = model.loop
    val index = model.frameIndex
    SideEffect { player.loop = loop; player.updateIndex(index) }
    DisposableEffect(owner, player) {
        player.updateIndex(index)
        player.open(context, uri, model.start.takeIf { previewingOut && cursor == model.end })
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                player.pause()
                if (model.uri == uri) model.saveDraft()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            if (model.uri == uri) model.saveDraft()
            owner.lifecycle.removeObserver(observer)
            player.release()
        }
    }
    LaunchedEffect(player) {
        snapshotFlow { player.position to player.atOut }.collect { (ms, out) ->
            cursor = ms
            if (model.uri == uri) model.cursor = ms
            previewingOut = out
        }
    }
    LaunchedEffect(player.playing, model.snapKeys) {
        if (!player.playing) snapshotFlow { player.position }.collect { model.scheduleSave() }
    }
    val edits = model.edits
    val volume = if (edits.mute || model.format.animated) 0 else edits.volume
    LaunchedEffect(player, volume, edits.speed, player.compare) {
        player.listen(if (info.audio) volume else 100, edits.speed.toFloat())
    }
    LaunchedEffect(player.playing) {
        while (player.playing) {
            player.tick()
            delay(20)
        }
    }
    return player
}

@Composable
internal fun Transport(model: LocalConverterModel, player: ClipPlayer) {
    Row(Modifier.fillMaxWidth().background(Stage).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        IconButton({ player.seek(model.start) }) { Icon(Start, "Go to start", tint = Color.White) }
        StepOrSkip(false, player)
        FilledIconButton({ player.toggle(model.start, model.end) }, enabled = !player.failed,
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Mint, contentColor = Stage)) {
            if (player.playing) Icon(Pause, "Pause") else Icon(Play, "Play selection")
        }
        StepOrSkip(true, player)
        IconButton({ player.seek(model.end, model.start) }) { Icon(End, "Go to end", tint = Color.White) }
        IconToggleButton(model.loop, { model.toggleLoop() }) {
            Icon(Repeat, "Loop selection", tint = if (model.loop) Mint else Color.LightGray,
                modifier = if (model.loop) Modifier.background(Mint.copy(alpha = .2f), CircleShape).padding(3.dp)
                    else Modifier)
        }
    }
}

@Composable
private fun StepOrSkip(forward: Boolean, player: ClipPlayer) {
    val frame = player.index?.canStep == true
    val sign = if (forward) "+" else "−"
    val label = if (frame) { if (forward) "Next frame" else "Previous frame" } else "Seek $sign 5 seconds"
    IconButton({
        if (frame) player.step(forward) else player.seek(player.position + if (forward) 5000L else -5000L)
    }, Modifier.semantics { contentDescription = label }) {
        Text(sign + if (frame) "1f" else "5s", style = MaterialTheme.typography.labelLarge, color = Color.White)
    }
}
