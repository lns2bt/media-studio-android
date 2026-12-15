package dev.bit.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.Serializable
import kotlin.math.roundToInt

internal val sourceTypes = arrayOf("audio/*", "video/*", "image/*", "text/plain")

internal data class AssetSpec(
    val title: String,
    val url: String? = null,
    val textFile: String? = null,
    val frameMs: Long? = null,
    val png: Boolean = false,
    val quality: Int = 90,
    val size: Int = 0,
    val rotation: Int = 0,
) : Serializable {
    val extension get() = if (png) "png" else "jpg"
}

internal data class AssetPreview(
    val name: String, val bitmap: Bitmap? = null, val details: String = "", val text: String? = null,
) {
    val draft = TextDraft()
}

internal object Assets {
    fun inspect(context: Context, uri: Uri): AssetPreview? {
        val resolver = context.contentResolver
        val type = resolver.getType(uri).orEmpty()
        if (!type.startsWith("image/") && type != "text/plain") return null
        val name = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0)?.substringBeforeLast('.') else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Media"
        if (type == "text/plain") {
            val text = requireNotNull(resolver.openInputStream(uri)).bufferedReader().use { reader ->
                val data = CharArray(128 * 1024 + 1)
                var n = 0
                while (n < data.size) {
                    val count = reader.read(data, n, data.size - n)
                    if (count < 0) break
                    n += count
                }
                require(n < data.size) { "Text editing supports up to 128 Ki characters." }
                String(data, 0, n)
            }
            return AssetPreview(name, text = text)
        }
        var details = ""
        val preview = decode(context, uri, 800) { info ->
            details = "${info.size.width} × ${info.size.height} · ${info.mimeType}" +
                if (info.isAnimated) " · first frame only" else ""
        }
        return AssetPreview(name, preview, details)
    }

    private fun decode(context: Context, uri: Uri, side: Int,
                       inspect: (ImageDecoder.ImageInfo) -> Unit = {}): Bitmap {
        val src = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            inspect(info)
            val w = info.size.width
            val h = info.size.height
            val ratio = if (side > 0) minOf(1.0, side.toDouble() / maxOf(w, h)) else 1.0
            val width = (w * ratio).roundToInt().coerceAtLeast(1)
            val height = (h * ratio).roundToInt().coerceAtLeast(1)
            require(width.toLong() * height <= 16_000_000) { "Large image. Choose a smaller longest side." }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize(width, height)
        }
    }

    fun downloadedExtension(input: File): String {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(input.path, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "The response is not a readable image." }
        return when (bounds.outMimeType) {
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/gif" -> "gif"
            "image/webp" -> "webp"
            "image/avif" -> "avif"
            "image/heif", "image/heic" -> "heic"
            "image/bmp" -> "bmp"
            else -> error("Unsupported image format.")
        }
    }

    fun encode(context: Context, uri: Uri, spec: AssetSpec, output: File, check: () -> Unit) {
        val source = if (spec.frameMs != null) {
            val player = MediaMetadataRetriever()
            try {
                player.setDataSource(context, uri)
                requireNotNull(player.getFrameAtTime(spec.frameMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST)) {
                    "Cannot read this frame. Move the marker and try again."
                }
            } finally { player.release() }
        } else decode(context, uri, spec.size)
        var bitmap = source
        try {
            check()
            if (spec.rotation != 0 || (!spec.png && source.hasAlpha())) {
                val swap = spec.rotation % 180 != 0
                bitmap = Bitmap.createBitmap(if (swap) source.height else source.width,
                    if (swap) source.width else source.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                if (!spec.png) canvas.drawColor(Color.WHITE)
                val transform = Matrix().apply {
                    postTranslate(-source.width / 2f, -source.height / 2f)
                    postRotate(spec.rotation.toFloat())
                    postTranslate(bitmap.width / 2f, bitmap.height / 2f)
                }
                canvas.drawBitmap(source, transform, null)
                source.recycle()
            }
            check()
            output.outputStream().buffered().use {
                require(bitmap.compress(if (spec.png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,
                    spec.quality, it)) { "Image encoding failed." }
            }
        } finally {
            bitmap.recycle()
            if (!source.isRecycled) source.recycle()
        }
    }
}
