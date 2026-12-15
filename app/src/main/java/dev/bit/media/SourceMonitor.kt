package dev.bit.media

import android.view.TextureView
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import kotlin.math.roundToLong

private val Expand = symbol("Expand", "M3 3h7v2H5v5H3z M14 3h7v7h-2V5h-5z M3 14h2v5h5v2H3z M19 14h2v7h-7v-2h5z")
private val Glass = Color.Black.copy(alpha = .73f)

@Composable
private fun ImmersiveBars() {
    val activity = LocalActivity.current ?: return
    val view = LocalView.current
    DisposableEffect(activity, view) {
        val controller = WindowCompat.getInsetsController(activity.window, view)
        val oldBehavior = controller.systemBarsBehavior
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller.show(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = oldBehavior
        }
    }
}

@Composable
internal fun CompareButton(player: ClipPlayer, modifier: Modifier = Modifier) {
    if (!player.modified) return
    Surface(onClick = { player.compare = !player.compare }, modifier = modifier.semantics {
        contentDescription = "Compare original and edited playback"
        stateDescription = if (player.compare) "Original" else "Edited"
    }, color = Glass, shape = MaterialTheme.shapes.small) {
        Text(if (player.compare) "A  Original" else "B  Edited", Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            style = MaterialTheme.typography.labelMedium, color = if (player.compare) Color.White else Mint)
    }
}

@Composable
private fun PositionReadout(player: ClipPlayer, modifier: Modifier, frames: Boolean, toggle: () -> Unit) {
    val index = player.index
    val canStep = index?.canStep == true
    val label = if (frames && canStep) {
        val approximate = if (index?.indexed == true) "" else "≈"
        "${approximate}F ${player.frameNumber}"
    } else LocalTime.format(player.position)
    Surface(modifier, color = Glass, shape = MaterialTheme.shapes.small) {
        Text(label, Modifier.clickable(enabled = canStep, onClickLabel = "Switch frames and timecode",
            onClick = toggle).padding(horizontal = 10.dp, vertical = 6.dp),
            color = Color.White, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelMedium)
    }
}

/** Reuse the same decoder, playhead and trim limits when entering or leaving full screen. */
@Composable
internal fun SourceMonitor(model: LocalConverterModel, info: LocalInfo, player: ClipPlayer,
                           modifier: Modifier, full: Boolean = false, toggleSize: () -> Unit) {
    if (full) ImmersiveBars()
    var frames by rememberSaveable { mutableStateOf(false) }
    var controls by remember(full) { mutableStateOf(true) }
    var zoom by remember(full) { mutableFloatStateOf(1f) }
    var translation by remember(full) { mutableStateOf(Offset.Zero) }
    var jump by remember { mutableIntStateOf(0) }
    var interaction by remember { mutableIntStateOf(0) }
    LaunchedEffect(player.playing) {
        if (!player.playing) controls = true
    }
    LaunchedEffect(full, controls, player.playing, interaction) {
        if (full && controls && player.playing) {
            delay(2800)
            controls = false
        }
    }
    LaunchedEffect(interaction) {
        delay(530)
        jump = 0
    }
    Box(modifier.background(Color.Black).clipToBounds(), contentAlignment = Alignment.Center) {
        val engine = player.engine
        if (player.failed) {
            Text("No preview · You can still trim and export", Modifier.padding(12.dp),
                color = Color.White, style = MaterialTheme.typography.bodySmall)
        } else if (engine != null) {
            AndroidView(factory = { TextureView(it).also(engine::setVideoTextureView) },
                modifier = Modifier.aspectRatio(player.ratio).graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                    translationX = translation.x
                    translationY = translation.y
                }, onRelease = { engine.clearVideoTextureView(it) }, update = {})
        }
        Box(Modifier.matchParentSize().pointerInput(player, full) {
            detectTapGestures(onTap = {
                if (full) controls = !controls else player.toggle(model.start, model.end)
            }, onDoubleTap = {
                jump = if (it.x < size.width / 2) -5 else 5
                player.seek(player.position + jump * 1000L)
                interaction++
            })
        }.pointerInput(player, full) {
            if (full) detectTransformGestures { centroid, pan, scale, _ ->
                interaction++
                val next = (zoom * scale).coerceIn(1f, 6f)
                if (next > 1f || zoom > 1f || scale != 1f) {
                    val focus = centroid - Offset(size.width / 2f, size.height / 2f)
                    val moved = focus + (translation - focus) * (next / zoom) + pan
                    val x = ((minOf(size.width.toFloat(), size.height * player.ratio) * next - size.width) / 2).coerceAtLeast(0f)
                    val y = ((minOf(size.height.toFloat(), size.width / player.ratio) * next - size.height) / 2).coerceAtLeast(0f)
                    translation = Offset(moved.x.coerceIn(-x, x), moved.y.coerceIn(-y, y))
                    zoom = next
                } else if (pan.x != 0f) {
                    player.scrub(player.position + (pan.x / size.width * minOf(info.durationMs, 60000L)).roundToLong())
                    controls = true
                }
            }
        })
        if (!full || controls) {
            CompareButton(player, Modifier.align(Alignment.TopStart).padding(10.dp))
            IconButton(toggleSize, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                Icon(if (full) CloseSymbol else Expand, if (full) "Exit full screen" else "Full screen",
                    Modifier.background(Glass, MaterialTheme.shapes.small).padding(6.dp), tint = Color.White)
            }
            if (zoom > 1f) TextButton({ zoom = 1f; translation = Offset.Zero }, Modifier.align(Alignment.TopCenter),
                colors = ButtonDefaults.textButtonColors(containerColor = Glass)) { Text("Reset zoom") }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                PositionReadout(player, Modifier.align(Alignment.End).padding(8.dp), frames) { frames = !frames }
                if (full) {
                    Slider(player.position.toFloat(), { player.scrub(it.roundToLong()) },
                        modifier = Modifier.background(Glass).padding(horizontal = 20.dp),
                        valueRange = 0f..info.durationMs.toFloat(), onValueChangeFinished = { player.seek(player.position) })
                    Transport(model, player)
                }
            }
        }
        if (jump != 0) Surface(color = Glass, shape = MaterialTheme.shapes.medium) {
            Text(if (jump < 0) "−5 s" else "+5 s", Modifier.padding(14.dp), color = Color.White)
        }
    }
}
