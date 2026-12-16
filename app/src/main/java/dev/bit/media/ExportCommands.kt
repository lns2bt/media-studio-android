package dev.bit.media

import dev.bit.media.LocalFormat.*

// Self-contained media only: a picked playlist must not fetch other files or URLs.
internal val LOCAL_INPUT = listOf("-protocol_whitelist", "file", "-format_whitelist",
    "mov,matroska,webm,mp3,aac,ogg,flac,wav,aiff,avi,asf,mpeg,mpegts,flv,amr,ac3,eac3,ape,wv,caf,3g2,3gp,m4a,mj2,mp4")

/** Relative paths resolve inside Backend's unique per-export working directory. */
internal fun ExportPlan.commands(): List<List<String>> {
    require(problem == null) { problem.orEmpty() }
    if (direct) return emptyList()
    return (if (twoPass) 1..2 else 2..2).map { pass ->
        buildList {
            addAll(listOf("-nostdin", "-v", "error"))
            if (start > 0) addAll(listOf("-ss", "${start}ms"))
            addAll(LOCAL_INPUT)
            addAll(listOf("-i", "input"))
            if (clipped || edits.speed != 1.0) addAll(listOf("-t", "${duration}ms"))
            if (video != null) {
                addAll(listOf("-map", "0:${source.videoIndex}"))
                when (video) {
                    COPY -> {
                        addAll(listOf("-c:v", "copy"))
                        // -t stops packet copy in decode order. At a known GOP boundary
                        // exclude the next GOP by presentation time too. Never discard a
                        // reference picture at an arbitrary, non-keyframe OUT.
                        if (aligned && end < info.durationMs)
                            addAll(listOf("-bsf:v", "noise=amount=0:drop=gte(pts*tb*1000\\,${length - .001})"))
                    }
                    GIF, WEBP -> addAll(AnimatedImage.outputArgs(video, motion, length.takeIf { end < info.durationMs }))
                    H264, VP9 -> {
                        if (video == H264) addAll(listOf("-c:v", "libx264", "-preset", edits.effort.h264))
                        else addAll(listOf("-c:v", "libvpx-vp9", "-row-mt", "1", "-cpu-used", edits.effort.vp9))
                        if (constantQuality) {
                            addAll(listOf("-crf", edits.crf.toString()))
                            if (video == VP9) addAll(listOf("-b:v", "0"))
                        } else addAll(listOf("-b:v", "${videoKbps}k"))
                        if (twoPass) addAll(listOf("-pass", "$pass", "-passlogfile", "analysis"))
                        addAll(listOf("-vf", edits.videoFilter(length), "-pix_fmt", "yuv420p"))
                    }
                    else -> error("Invalid video encoder.")
                }
            }
            if (pass == 2 && audio != null) {
                addAll(listOf("-map", "0:${source.audioIndex}", "-c:a", when (audio) {
                    COPY -> "copy"
                    MP3 -> "libmp3lame"
                    AAC -> "aac"
                    OPUS -> "libopus"
                    FLAC -> "flac"
                    WAV -> "pcm_s16le"
                    else -> error("Invalid audio encoder.")
                }))
                if (audio == COPY && start > 0 && (!keyCut || aligned)) {
                    // Input seeking may return audio from the previous video keyframe.
                    // Drop complete preroll packets without altering any payload bytes.
                    addAll(listOf("-bsf:a", "noise=amount=0:drop=lte(pts+duration\\,0)"))
                } else if (audioEncode) {
                    if (edits.filtersAudio) addAll(listOf("-af", edits.audioFilter(length)))
                    if (audio != FLAC && audio != WAV) addAll(listOf("-b:a", "${audioKbps}k"))
                    if (edits.channels > 0) addAll(listOf("-ac", "$channels"))
                    if (sampleRate > 0 && (edits.sampleRate > 0 || sampleRate != source.sampleRate))
                        addAll(listOf("-ar", "$sampleRate"))
                }
            }
            addAll(listOf("-map_chapters", "-1", "-progress", "pipe:1", "-nostats"))
            if (pass == 1) addAll(listOf("-an", "-f", "null", "-"))
            else {
                if (extension in listOf("mkv", "mka", "webm") && clipped && (!keyCut || aligned))
                    addAll(listOf("-avoid_negative_ts", "disabled"))
                when (extension) {
                    "m4v" -> addAll(listOf("-f", "mp4"))
                    "aif", "aifc" -> addAll(listOf("-f", "aiff"))
                    "mts", "m2ts" -> addAll(listOf("-f", "mpegts", "-mpegts_m2ts_mode", "1"))
                    "mp4", "m4a", "mov" -> addAll(listOf("-movflags", "+faststart"))
                }
                add("result.$extension")
            }
        }
    }
}

internal fun ExportPlan.commandText() = commands().joinToString("\n\n") { args ->
    "ffmpeg " + args.joinToString(" ") { arg ->
        if (arg.all { it.isLetterOrDigit() || it in "_-.,:=+/" }) arg
        else "'" + arg.replace("'", "'\\''") + "'"
    }
}
