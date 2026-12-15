package dev.bit.media

import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import kotlin.math.abs

internal enum class TracksView(val label: String) {
    Both("Film + wave"), Film("Filmstrip"), Wave("Waveform")
}

/** Retained with the clip across full-screen and waveform-only views. */
internal class FilmstripCache : LruCache<Long, ImageBitmap>(48) {
    fun placeholders(times: List<Long>, span: Double): List<ImageBitmap?> {
        val saved = snapshot()
        val radius = span / (2 * times.size)
        return times.map { ms ->
            saved.keys.minByOrNull { abs(ms - it) }?.takeIf { abs(ms - it) <= radius }?.let(saved::get)
        }
    }
}

/** Reuse one retriever and a small set of scaled images. Panning cancels the previous batch. */
@Composable
internal fun Filmstrip(uri: Uri, window: TimelineWindow, cache: FilmstripCache, modifier: Modifier) {
    val context = LocalContext.current.applicationContext
    val source = remember(uri) { FrameSource(context, uri) }
    DisposableEffect(source) {
        onDispose { Thread { source.close() }.apply { isDaemon = true }.start() }
    }
    BoxWithConstraints(modifier.background(Color(0xff262e39)), contentAlignment = Alignment.Center) {
        val count = (maxWidth / 52.dp).toInt().coerceIn(3, 16)
        val times = remember(window, count) {
            List(count) { i -> window.time((i + .5f) / count).coerceAtMost(window.duration - 1) }
        }
        val cells = remember(times, cache) { cache.placeholders(times, window.span).toMutableStateList() }
        var exhausted by remember(times) { mutableStateOf(false) }
        LaunchedEffect(times, source) {
            delay(110)
            for ((i, time) in times.withIndex()) {
                if (cache.get(time) != null) continue
                val image = withContext(Dispatchers.IO) {
                    val job = currentCoroutineContext()
                    source.frame(time, window.duration, 160) { job.isActive }?.image?.asImageBitmap()
                }
                if (image != null) {
                    cache.put(time, image)
                    cells[i] = image
                }
            }
            exhausted = true
        }
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
            for (image in cells) {
                val slot = Modifier.weight(1f).fillMaxHeight()
                if (image == null) Spacer(slot.background(Color(0xff394452)))
                else Image(image, null, slot, contentScale = ContentScale.Crop)
            }
        }
        if (exhausted && cells.all { it == null })
            Text("No thumbnails", style = MaterialTheme.typography.labelSmall, color = Color.White)
    }
}
