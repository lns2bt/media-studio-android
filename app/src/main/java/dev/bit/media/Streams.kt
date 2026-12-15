package dev.bit.media

import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

internal data class Streams(val main: SourceFormat, val sound: SourceFormat? = null) {
    fun selector(mode: Mode): String? {
        val id = main.id ?: return null
        return when (mode) {
            Mode.AUDIO -> id.takeIf { main.audio }
            Mode.VIDEO -> id.takeIf { main.video }
            Mode.BOTH -> when {
                !main.video -> null
                main.audio -> id
                else -> "$id+${sound?.id ?: "ba"}"
            }
        }
    }

    fun bytes(mode: Mode): Long? {
        val bytes = main.bytes ?: return null
        if (mode != Mode.BOTH || main.audio) return bytes
        return bytes + (sound?.bytes ?: return null)
    }
}

@Composable
internal fun StreamPicker(form: MediaForm, info: Info) {
    val context = LocalContext.current
    val current = form.streams
    val separate = info.formats.any { it.audio && !it.video }
    val choices = remember(info, form.mode) {
        info.formats.asReversed().filter {
            it.id != null && when (form.mode) {
                Mode.AUDIO -> it.audio
                Mode.VIDEO -> it.video
                Mode.BOTH -> it.video && (it.audio || separate)
            }
        }
    }
    if (choices.isEmpty()) return
    var picker by remember(info, form.mode) { mutableStateOf<Boolean?>(null) }
    TextButton(onClick = { picker = false }) {
        Text("Advanced · ${current?.selector(form.mode) ?: "Auto stream"} ▾")
    }
    if (current != null) {
        Hint(current.main.description)
        if (form.mode == Mode.BOTH && !current.main.audio) {
            TextButton(onClick = { picker = true }) { Text("Audio · ${current.sound?.description ?: "Best"} ▾") }
        }
        TextButton(onClick = { form.streams = null }) { Text("Use automatic quality") }
    }
    picker?.let { sound ->
        val list = if (sound) info.formats.filter { it.audio && !it.video && it.id != null }.asReversed() else choices
        AlertDialog(onDismissRequest = { picker = null }, title = { Text(if (sound) "Audio stream" else "Source stream") },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    item { Hint("Exact stream IDs override automatic quality. The site may limit combinations.") }
                    items(list) { item ->
                        Column(Modifier.fillMaxWidth().clickable {
                            form.streams = if (sound) current?.copy(sound = item) else Streams(item)
                            picker = null
                        }.padding(vertical = 12.dp)) {
                            Text("#${item.id} · ${item.description}")
                            item.bytes?.let { Hint(Formatter.formatShortFileSize(context, it)) }
                        }
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = { TextButton({ picker = null }) { Text("Close") } })
    }
}
