package dev.bit.media

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Index only timestamps and sync flags. Never decode video or retain sample payloads here. */
internal suspend fun videoSamples(context: Context, uri: Uri, info: LocalInfo): FrameIndex = withContext(Dispatchers.IO) {
    val fallback = FrameIndex(info.durationMs, info.fps)
    val extractor = MediaExtractor()
    try {
        val asset = context.contentResolver.openAssetFileDescriptor(uri, "r") ?: return@withContext fallback
        asset.use {
            extractor.setDataSource(it)
            val track = (0 until extractor.trackCount).firstOrNull { n ->
                extractor.getTrackFormat(n).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: return@withContext fallback
            extractor.selectTrack(track)
            val frames = SampleTimes(600_000)
            val keys = SampleTimes(100_000)
            while (true) {
                currentCoroutineContext().ensureActive()
                val us = extractor.sampleTime
                if (us < 0) break
                val ms = us / 1000
                if (ms < info.durationMs) {
                    frames.add(ms)
                    if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) keys.add(ms)
                }
                if (!extractor.advance()) break
            }
            FrameIndex(info.durationMs, info.fps, frames.sorted(), keys.sorted())
        }
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        // Android's demuxer supports fewer formats than the export backend.
        fallback
    } finally {
        extractor.release()
    }
}

/** Drop a table rather than reporting a partial frame count or a false last keyframe. */
private class SampleTimes(private val limit: Int) {
    private var data = LongArray(1024)
    private var size = 0
    fun add(ms: Long) {
        if (size > limit) return
        if (size == limit) { size++; return }
        if (data.size == size) data = data.copyOf(minOf(size * 2, limit))
        data[size++] = ms
    }

    fun sorted(): LongArray {
        if (size > limit) return longArrayOf()
        data.sort(0, size)
        var n = 0
        for (i in 0 until size) if (n == 0 || data[n - 1] != data[i]) data[n++] = data[i]
        return data.copyOf(n)
    }
}
