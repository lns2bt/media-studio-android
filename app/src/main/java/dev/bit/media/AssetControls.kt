package dev.bit.media

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.io.File

@Composable
internal fun TextEditor(title: String, original: String, busy: Boolean, draftState: TextDraft, source: Uri? = null) {
    val context = LocalContext.current
    val notices = LocalSnackbars.current
    val scope = rememberCoroutineScope()
    val prompt = rememberNotificationPrompt()
    var preparing by remember { mutableStateOf(false) }
    val editable = original.length <= 131072
    var value by remember(draftState) { mutableStateOf(draftState.value ?: original) }
    if (editable) {
        OutlinedTextField(value, { if (it.length <= 131072) { value = it; draftState.value = it } }, Modifier.fillMaxWidth(),
            minLines = 4, maxLines = 10, label = { Text("Text · UTF-8") })
        TextButton(onClick = { value = original; draftState.value = null }, enabled = value != original) { Text("Restore text") }
    } else {
        SelectionContainer { Text(original.take(1500)) }
        Hint("Preview only. Save to include the full text.")
    }
    Button(enabled = !busy && !preparing && value.isNotBlank(), onClick = {
        val content = value
        preparing = true
        scope.launch {
            var draft: File? = null
            try {
                // Keep bulky text out of Binder transactions and saved instance state.
                val name = withContext(Dispatchers.IO) {
                    File.createTempFile("draft-", ".txt", context.cacheDir).also {
                        draft = it
                        it.writeText(content)
                    }.name
                }
                DownloadService.startAsset(context, AssetSpec(title, textFile = name), source)
                draft = null
                prompt {}
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                notices.show("Could not prepare text. Check free space and try again.")
            } finally {
                draft?.delete()
                preparing = false
            }
        }
    }) { Text("Save TXT · ${value.length} characters") }
}

@Composable
internal fun AssetEditor(model: LocalConverterModel, asset: AssetPreview, busy: Boolean) {
    val context = LocalContext.current
    val uri = model.uri ?: return
    val title = ExportName.base(asset.name, model.name, "")
    StudioSection(if (asset.text == null) "Image" else "Text file") {
        if (asset.text != null) {
            EditableTitle(asset.name, model.name, "$title.txt", MaterialTheme.typography.titleMedium) { model.name = it }
            TextEditor(title, asset.text, busy, asset.draft, uri)
        } else {
            var rotation by rememberSaveable { mutableIntStateOf(0) }
            var side by rememberSaveable { mutableIntStateOf(0) }
            var png by rememberSaveable { mutableStateOf(asset.details.contains("png")) }
            var quality by rememberSaveable { mutableIntStateOf(90) }
            val prompt = rememberNotificationPrompt()
            EditableTitle(asset.name, model.name, title + if (png) ".png" else ".jpg",
                MaterialTheme.typography.titleMedium) { model.name = it }
            Hint(asset.details)
            asset.bitmap?.let { bitmap ->
                Image(remember(bitmap) { bitmap.asImageBitmap() }, "Image preview",
                    Modifier.fillMaxWidth().aspectRatio(1f).rotate(rotation.toFloat()))
            }
            ChipRow {
                FilterChip(!png, { png = false }, label = { Text("JPEG") })
                FilterChip(png, { png = true }, label = { Text("PNG") })
                OutlinedButton(onClick = { rotation = (rotation + 90) % 360 }) { Text("Rotate · $rotation°") }
            }
            if (!png) Hint("Transparent areas become white.")
            NumberOption("Longest side", side, listOf(0, 720, 1080, 2048), 0..8192, "px", "Original") { side = it }
            if (!png) NumberOption("JPEG quality", quality, listOf(70, 85, 90, 100), 1..100, "%") { quality = it }
            Button(enabled = !busy, onClick = {
                DownloadService.startAsset(context, AssetSpec(title, png = png, size = side, quality = quality,
                    rotation = rotation), uri)
                prompt {}
            }) { Text("Export image") }
        }
    }
}

@Composable
internal fun WebResults(page: WebPage, busy: Boolean) {
    var showImages by rememberSaveable(page) { mutableStateOf(page.images.isNotEmpty()) }
    var article by rememberSaveable(page) { mutableStateOf(page.article.isNotBlank()) }
    var name by rememberSaveable(page) { mutableStateOf<String?>(null) }
    val title = ExportName.base(page.title, name, "")
    StudioSection("Page contents") {
        EditableTitle(page.title, name, if (showImages) title else "$title.txt", MaterialTheme.typography.titleMedium) { name = it }
        ChipRow {
            FilterChip(showImages, { showImages = true }, label = { Text("Images · ${page.images.size}") })
            FilterChip(!showImages, { showImages = false }, label = { Text("Text") })
        }
        if (showImages && page.images.isNotEmpty()) {
            WebImages(page, title, busy)
        } else if (!showImages && page.text.isNotBlank()) {
            if (page.article.isNotBlank()) {
                ChipRow {
                    FilterChip(article, { article = true }, label = { Text("Article") })
                    FilterChip(!article, { article = false }, label = { Text("Full page") })
                }
            }
            key(article) { TextEditor(title, if (article) page.article else page.text, busy,
                if (article) page.articleDraft else page.pageDraft) }
        } else Hint("No ${if (showImages) "images" else "text"} found in the page markup. Some sites require JavaScript or sign-in.")
    }
}

@Composable
private fun WebImages(page: WebPage, title: String, busy: Boolean) {
    val context = LocalContext.current
    val prompt = rememberNotificationPrompt()
    var index by rememberSaveable(page) { mutableIntStateOf(0) }
    var expanded by remember { mutableStateOf(false) }
    val item = page.images[index]
    val url = Uri.parse(item.url)
    Box {
        OutlinedButton({ expanded = true }) { Text("Image ${index + 1} of ${page.images.size}  ▾") }
        DropdownMenu(expanded, { expanded = false }, Modifier.heightIn(max = 320.dp)) {
            page.images.forEachIndexed { i, image ->
                DropdownMenuItem(text = {
                    Text("${i+1} · ${image.label.ifBlank { Uri.parse(image.url).lastPathSegment.orEmpty() }}",
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }, onClick = { index = i; expanded = false })
            }
        }
    }
    if (item.label.isNotBlank()) Text(item.label)
    Hint("${url.host} · ${url.lastPathSegment.orEmpty().take(100)}")
    var preview by remember { mutableStateOf(false) }
    if (preview) {
        var loading by remember(item) { mutableStateOf(true) }
        val bitmap by produceState<android.graphics.Bitmap?>(null, item) {
            value = null
            delay(180)
            value = withContext(Dispatchers.IO) { Thumbnails.load(item.url, 480) }
            loading = false
        }
        if (loading) StudioProgress(null)
        else bitmap?.let { Image(it.asImageBitmap(), "Selected image", Modifier.fillMaxWidth().heightIn(max = 240.dp)) }
            ?: Hint("Preview unavailable or over 4 MB. You can still try downloading.")
    }
    ChipRow {
        OutlinedButton({ index = maxOf(0, index - 1) }, enabled = index > 0) { Text("Previous") }
        FilterChip(preview, { preview = !preview }, label = { Text("Preview") })
        OutlinedButton({ index = minOf(index + 1, page.images.lastIndex) }, enabled = index < page.images.lastIndex) { Text("Next") }
    }
    var details by rememberSaveable { mutableStateOf(false) }
    TextButton({ details = !details }) { Text(if (details) "Hide URL" else "Show URL") }
    if (details) SelectionContainer { Text(item.url, style = MaterialTheme.typography.bodySmall) }
    Button(enabled = !busy, onClick = {
        DownloadService.startAsset(context, AssetSpec(title, url = item.url))
        prompt {}
    }) { Text("Download original image") }
    Hint("Up to 200 HTTPS sources · 64 MB per image")
}
