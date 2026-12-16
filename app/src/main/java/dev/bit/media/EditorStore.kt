package dev.bit.media

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.edit
import androidx.core.net.toUri
import dev.bit.media.LocalConverterModel.Settings
import org.json.JSONObject

/** Presets and the last working document share the same versioned output settings.
 * A preset never includes a file reference, name or selection. */
internal data class OutputPreset(val audioOnly: Boolean, val format: LocalFormat, val edits: Edits, val motion: Motion) {
    fun supports(info: LocalInfo) = if (audioOnly) info.audio else info.video

    fun json() = JSONObject().apply {
        put("audioOnly", audioOnly); put("format", format.name)
        put("size", motion.size); put("motionFps", motion.fps)
        with(edits) {
            put("mute", mute); put("speed", speed); put("volume", volume)
            put("fadeIn", fadeIn); put("fadeOut", fadeOut)
            put("height", height); put("crf", crf); put("bitrate", bitrate)
            put("audio", audioCodec.name); put("container", container.name)
            put("sampleRate", sampleRate); put("channels", channels); put("fps", fps)
            put("effort", effort.name); put("quality", quality.name)
            put("videoKbps", videoKbps); put("targetKb", targetKb)
        }
    }

    companion object {
        fun read(data: JSONObject) = with(data) {
            val only = getBoolean("audioOnly")
            val format = LocalFormat.valueOf(getString("format"))
            require(format in ConverterOutput(true, only).formats)
            val edits = Edits(mute = getBoolean("mute"), speed = getDouble("speed"), volume = getInt("volume"),
                fadeIn = getInt("fadeIn"), fadeOut = getInt("fadeOut"), height = getInt("height"),
                crf = getInt("crf"), bitrate = getInt("bitrate"), audioCodec = LocalFormat.valueOf(getString("audio")),
                container = ContainerMode.valueOf(getString("container")), sampleRate = getInt("sampleRate"),
                channels = getInt("channels"), fps = getInt("fps"), effort = EncoderEffort.valueOf(getString("effort")),
                quality = QualityMode.valueOf(getString("quality")), videoKbps = getInt("videoKbps"),
                targetKb = getInt("targetKb"))
            require(edits.speed in .25..4.0 && edits.audioCodec in ConverterOutput(true, true).formats)
            OutputPreset(only, format, edits, Motion(getInt("size"), getInt("motionFps")))
        }
    }
}

internal data class EditorDraft(val uri: Uri, val title: String, val duration: Long, val bytes: Long,
                                val settings: Settings, val cursor: Long, val snap: Boolean) {
    fun matches(info: LocalInfo) = info.durationMs == duration && info.tracks.bytes == bytes &&
        info.title == title && settings.start >= 0 && settings.start < settings.end && settings.end <= duration &&
        settings.output.supports(info)
}

internal class EditorStore(context: Context) {
    private val prefs = context.getSharedPreferences("editor-v1", Context.MODE_PRIVATE)
    private val resolver = context.contentResolver
    private val read = Intent.FLAG_GRANT_READ_URI_PERMISSION

    fun presets(): Map<String, OutputPreset> = buildMap {
        for ((key, value) in prefs.all) if (key.startsWith("preset:")) {
            runCatching { OutputPreset.read(JSONObject(value as String)) }.getOrNull()?.let { put(key.drop(7), it) }
        }
    }.toSortedMap(String.CASE_INSENSITIVE_ORDER)

    fun preset(name: String, output: OutputPreset?) {
        prefs.edit { putString("preset:$name", output?.json()?.toString()) }
    }

    fun load(): EditorDraft? = runCatching {
        val data = JSONObject(prefs.getString("draft", null) ?: return null)
        val output = OutputPreset.read(data)
        val settings = Settings(data.getLong("start"), data.getLong("end"), output.audioOnly, output.format,
            output.edits, data.optString("name").ifBlank { null }, output.motion)
        EditorDraft(data.getString("uri").toUri(), data.getString("title"), data.getLong("duration"),
            data.getLong("bytes"), settings, data.getLong("cursor"), data.getBoolean("snap"))
    }.getOrNull()

    fun save(previous: EditorDraft?, next: EditorDraft?) {
        if (previous == next) return
        if (previous?.uri != next?.uri) {
            // OpenDocument offers a persistent grant; shares often only grant temporary access.
            if (next != null) runCatching { resolver.takePersistableUriPermission(next.uri, read) }
            if (previous != null) runCatching { resolver.releasePersistableUriPermission(previous.uri, read) }
        }
        val value = next?.run {
            settings.output.json().put("uri", uri.toString()).put("title", title).put("duration", duration)
                .put("bytes", bytes).put("start", settings.start).put("end", settings.end)
                .put("name", settings.name).put("cursor", cursor).put("snap", snap).toString()
        }
        prefs.edit { putString("draft", value) }
    }
}
