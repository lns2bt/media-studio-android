package dev.bit.media

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.*

@Composable
internal fun rememberWindow(duration: Long) = rememberSaveable(duration, stateSaver = listSaver(
    save = { w: TimelineWindow -> listOf(w.left, w.span) },
    restore = { TimelineWindow(duration, it[0], it[1]) }
)) { mutableStateOf(TimelineWindow(duration)) }

@Composable
internal fun EditorTimeline(
    model: LocalConverterModel, info: LocalInfo, player: ClipPlayer, viewport: MutableState<TimelineWindow>,
    selected: Boolean?, compact: Boolean, select: (Boolean) -> Unit, edit: (Boolean) -> Unit,
) {
    val window by viewport
    val haptic = LocalHapticFeedback.current
    val selectMarker by rememberUpdatedState(select)
    val editTime by rememberUpdatedState(edit)
    val duration = info.durationMs
    val wave = model.wave
    val edge = 26.dp
    val minuteStyle = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace)
    val index = model.frameIndex
    var tracks by rememberSaveable { mutableStateOf(if (info.audio) TracksView.Both else TracksView.Film) }
    val showFilm = info.video && tracks != TracksView.Wave
    val showWave = !info.video || tracks != TracksView.Film
    val height = if (compact) 100.dp else if (info.video) 134.dp else 172.dp
    val filmHeight = if (!showFilm) 0.dp else if (!showWave) height - 46.dp else if (compact) 30.dp else 48.dp
    val precision = { time: Long ->
        val span = minOf(viewport.value.span, 4000.0)
        viewport.value = TimelineWindow(duration, span = span).centered(time)
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    Column(Modifier.fillMaxWidth().background(Stage)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            if (info.video && info.audio) {
                var menu by remember { mutableStateOf(false) }
                Box {
                    TextButton({ menu = true }, contentPadding = PaddingValues(horizontal = 4.dp)) {
                        Text("${tracks.label} ▾", style = MaterialTheme.typography.labelSmall)
                    }
                    DropdownMenu(menu, { menu = false }) {
                        for (choice in TracksView.entries) DropdownMenuItem(text = { Text(choice.label) },
                            onClick = { tracks = choice; menu = false })
                    }
                }
            } else Text(LocalTime.format(window.time(0f)), style = minuteStyle, color = Color.LightGray, maxLines = 1)
            for (factor in listOf(.5, 1.0, 2.0)) {
                val reset = factor == 1.0
                val label = when (factor) { .5 -> "Zoom out"; 2.0 -> "Zoom in"; else -> "Fit entire file" }
                TextButton(onClick = {
                    if (reset) viewport.value = TimelineWindow(duration)
                    else {
                        val anchor = window.fraction(player.position).takeIf { it in 0f..1f } ?: .5f
                        viewport.value = window.transform(anchor, factor)
                    }
                }, modifier = Modifier.widthIn(min = 42.dp).semantics { contentDescription = label },
                    contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text(when (factor) {
                        .5 -> "−"
                        2.0 -> "+"
                        else -> if (window.zoom == 1.0) "1×" else "%.1f×".format(window.zoom)
                    }, color = if (reset) Mint else Color.White, maxLines = 1,
                        style = if (reset) minuteStyle else MaterialTheme.typography.titleLarge)
                }
            }
            if (index != null && index.keys.isNotEmpty()) {
                KeyButtons(model, player, index)
            } else Text(LocalTime.format(window.time(1f)), style = minuteStyle, color = Color.LightGray, maxLines = 1)
        }
        // Only this strip claims edge swipes. Android Back remains available everywhere else.
        BoxWithConstraints(Modifier.fillMaxWidth().height(height).systemGestureExclusion().pointerInput(model, player, duration) {
            val slop = viewConfiguration.touchSlop
            var lastMarker: Boolean? = null
            var lastTap = 0L
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val inset = edge.toPx()
                val width = (size.width - 2 * inset).coerceAtLeast(1f)
                val original = viewport.value
                val start = model.start
                val end = model.end
                val token = Any()
                val x0 = down.position.x
                val at = original.time((x0 - inset) / width)
                fun near(time: Long) = original.fraction(time) in 0f..1f &&
                    abs(x0 - (inset + width * original.fraction(time))) < 24.dp.toPx()
                val marker = when {
                    down.position.y < 48.dp.toPx() && near(start) -> true
                    down.position.y > size.height - 48.dp.toPx() && near(end) -> false
                    else -> null
                }
                val edgeTime = if (marker == true) start else end
                val scrub = near(player.position) || original.zoom == 1.0
                var moving = false
                var multi = false
                var held = false
                var fine = original
                var previous = down.uptimeMillis
                var snapped: Long? = null
                fun snap(raw: Long): Long {
                    if (!model.snapKeys) return raw
                    val threshold = (fine.span * 10.dp.toPx() / width).roundToLong().coerceIn(1, 350)
                    val target = model.frameIndex?.snap(raw, threshold) ?: raw
                    if (target != raw && target != snapped)
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    snapped = target.takeIf { it != raw }
                    return target
                }
                while (true) {
                    val remaining = viewConfiguration.longPressTimeoutMillis - (previous - down.uptimeMillis)
                    val event = if (moving || multi || held) awaitPointerEvent()
                        else withTimeoutOrNull(remaining.coerceAtLeast(1)) { awaitPointerEvent() }
                    if (event == null) {
                        held = true
                        if (marker != null) {
                            selectMarker(marker)
                            precision(edgeTime)
                            fine = viewport.value
                        } else if (at in start..end) {
                            player.pause()
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        continue
                    }
                    val finger = event.changes.first()
                    previous = finger.uptimeMillis
                    if (event.changes.any { it.isConsumed }) break
                    event.changes.forEach { it.consume() }
                    if (event.changes.size > 1) multi = true
                    val dx = finger.position.x - x0
                    if (multi) {
                        val zoom = event.calculateZoom()
                        val pan = event.calculatePan().x
                        val centroid = event.calculateCentroid(useCurrent = false)
                        if (event.changes.count { it.pressed } > 1 && centroid != Offset.Unspecified) {
                            if (zoom != 1f || pan != 0f) {
                                val next = viewport.value.transform((centroid.x - inset) / width, zoom.toDouble(), pan / width)
                                viewport.value = next
                                if (abs(next.span - original.span) + abs(next.left - original.left) > slop / width * original.span)
                                    moving = true
                            }
                            if (abs(dx) > slop || abs(zoom - 1f) > .02f) moving = true
                        }
                        if (event.changes.none { it.pressed }) {
                            if (!moving && !held && previous - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) {
                                viewport.value = original
                                model.undo()
                            }
                            break
                        }
                        continue
                    }
                    if (!moving && abs(dx) <= slop) {
                        if (finger.pressed) continue
                        if (!held) {
                            if (marker == null) player.seek(snap(at))
                            else {
                                selectMarker(marker)
                                if (lastMarker == marker && previous - lastTap <= viewConfiguration.doubleTapTimeoutMillis)
                                    editTime(marker)
                            }
                            lastMarker = marker
                            lastTap = previous
                        }
                        break
                    }
                    if (!moving && marker != null) selectMarker(marker)
                    moving = true
                    val delta = (dx / width * fine.span).roundToLong()
                    when {
                        marker != null -> model.move(marker, snap(edgeTime + delta), token)
                        held && at in start..end -> {
                            val shift = (snap(start + delta) - start).coerceIn(-start, duration - end)
                            model.bounds(start + shift, end + shift, token)
                        }
                        scrub -> player.scrub(snap(original.time((finger.position.x - inset) / width)), !finger.pressed)
                        else -> viewport.value = original.transform(0f, 1.0, dx / width)
                    }
                    // Coalesced touch events can place the final motion on ACTION_UP.
                    if (!finger.pressed) break
                }
            }
        }) {
            if (showFilm) Filmstrip(checkNotNull(model.uri), window, player.thumbnails, Modifier.fillMaxWidth()
                .padding(horizontal = edge).padding(top = 23.dp).height(filmHeight))
            val marks = remember(index, window, maxWidth) {
                index?.visibleKeys(window, (maxWidth / 6.dp).toInt()).orEmpty()
            }
            Canvas(Modifier.fillMaxSize().semantics {
                contentDescription = "Timeline playback position"
                stateDescription = LocalTime.format(player.position)
                progressBarRangeInfo = ProgressBarRangeInfo(player.position.toFloat(), 0f..duration.toFloat())
                setProgress { player.seek(it.roundToLong()); true }
            }) {
                val inset = edge.toPx()
                val width = size.width - 2 * inset
                fun x(ms: Long) = inset + width * window.fraction(ms)
                val a = x(model.start)
                val b = x(model.end)
                val top = 23.dp.toPx()
                val bottom = size.height - top
                val l = a.coerceIn(inset, inset + width)
                val r = b.coerceIn(inset, inset + width)
                val waveTop = top + filmHeight.toPx()
                val mid = (waveTop + bottom) / 2
                if (showWave) {
                    drawRect(Color(0xff242b36), Offset(inset, waveTop), Size(width, bottom - waveTop))
                    drawRect(Mint.copy(alpha = .14f), Offset(l, waveTop), Size(r - l, bottom - waveTop))
                    drawLine(Color(0xff667280), Offset(inset, mid), Offset(inset + width, mid))
                }
                if (showFilm) {
                    drawRect(Stage.copy(alpha = .68f), Offset(inset, top), Size(l - inset, waveTop - top))
                    drawRect(Stage.copy(alpha = .68f), Offset(r, top), Size(width + inset - r, waveTop - top))
                }
                for (i in 0..40) {
                    val tick = inset + i * width / 40
                    drawLine(Color(0xff697180), Offset(tick, top - (if (i % 5 == 0) 9 else 4).dp.toPx()),
                        Offset(tick, top - 2.dp.toPx()), 1.dp.toPx())
                }
                for (time in marks) {
                    val x = x(time)
                    val y = top - 6.dp.toPx()
                    val d = 3.dp.toPx()
                    val color = if (model.snapKeys) Amber else Color(0xffc7cfdf)
                    rotate(45f, Offset(x, y)) {
                        drawRect(color, Offset(x - d, y - d), Size(2 * d, 2 * d))
                    }
                }
                if (showWave && wave.isNotEmpty()) {
                    val bars = (width / 2.5.dp.toPx()).toInt().coerceAtLeast(1)
                    val first = window.left / duration * wave.size
                    val step = window.span / duration * wave.size / bars
                    for (i in 0 until bars) {
                        val start = (first + i * step).toInt().coerceIn(wave.indices)
                        val stop = ceil(first + (i + 1) * step).toInt().coerceAtMost(wave.size)
                        var peak = 0f
                        for (j in start until stop) peak = maxOf(peak, wave[j])
                        val h = sqrt(peak) * (mid - waveTop)
                        val bar = inset + width * (i + .5f) / bars
                        drawLine(if (bar in a..b) Mint else Color(0xff8590a3),
                            Offset(bar, mid - h), Offset(bar, mid + h), 1.7.dp.toPx())
                    }
                }
                for (isStart in listOf(true, false)) {
                    val mark = if (isStart) a else b
                    if (mark in inset..(inset + width)) drawLine(if (isStart) Mint else Amber,
                        Offset(mark, top), Offset(mark, bottom), 2.dp.toPx())
                }
                val cursor = x(player.position)
                if (cursor in inset..(inset + width)) {
                    drawLine(Color.White, Offset(cursor, top), Offset(cursor, bottom), 1.dp.toPx())
                    drawCircle(Color.White, 3.dp.toPx(), Offset(cursor, top))
                }
            }
            for (isStart in listOf(true, false)) {
                val mark = if (isStart) model.start else model.end
                val fraction = window.fraction(mark)
                if (fraction !in 0f..1f) continue
                Box(Modifier.align(if (isStart) Alignment.TopStart else Alignment.BottomStart)
                    .absoluteOffset {
                        val inset = edge.toPx()
                        IntOffset(((constraints.maxWidth - 2 * inset) * fraction).roundToInt(), 0)
                    }.width(edge * 2).height(24.dp).semantics {
                        contentDescription = if (isStart) "Selection start" else "Selection end"
                        stateDescription = LocalTime.format(mark)
                        this.selected = selected == isStart
                        onClick("Fine trim") { selectMarker(isStart); true }
                        onLongClick("Enter time") { editTime(isStart); true }
                        val range = if (isStart) 0f..(model.end - 1).toFloat() else (model.start + 1).toFloat()..duration.toFloat()
                        progressBarRangeInfo = ProgressBarRangeInfo(mark.toFloat(), range)
                        setProgress { model.move(isStart, it.roundToLong()); true }
                    }, contentAlignment = Alignment.Center) {
                    Text(if (isStart) "IN" else "OUT", color = Stage, style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.background(if (isStart) Mint else Amber, RoundedCornerShape(5.dp))
                            .padding(horizontal = 6.dp, vertical = 3.dp))
                }
            }
        }
        if (window.zoom > 1.001) Overview(viewport, model, player)
        if (showWave && info.audio && !model.loading && (wave.isEmpty() || wave.none { it > 0f })) {
            Text(if (wave.isEmpty()) "Waveform unavailable" else "This track appears silent",
                Modifier.padding(horizontal = 16.dp), color = Color.LightGray, style = minuteStyle)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun KeyButtons(model: LocalConverterModel, player: ClipPlayer, index: FrameIndex) {
    for (forward in listOf(false, true)) {
        if (forward) {
            TextButton({ model.snapKeys = !model.snapKeys }, Modifier.widthIn(min = 45.dp).semantics {
                contentDescription = "Snap to keyframes"
                selected = model.snapKeys
            }, contentPadding = PaddingValues(horizontal = 2.dp)) {
                Text(if (model.snapKeys) "Snap ✓" else "Snap", color = if (model.snapKeys) Amber else Color.LightGray,
                    style = MaterialTheme.typography.labelSmall)
            }
        }
        val target = index.key(player.position, forward)
        IconButton({ target?.let { player.seek(it) } }, Modifier.semantics {
            contentDescription = if (forward) "Next keyframe" else "Previous keyframe"
        }, enabled = target != null) {
            Text(if (forward) "◆›" else "‹◆", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun Overview(viewport: MutableState<TimelineWindow>, model: LocalConverterModel, player: ClipPlayer) {
    val window by viewport
    val full = remember(window.duration) { TimelineWindow(window.duration) }
    Canvas(Modifier.padding(horizontal = 26.dp).fillMaxWidth().height(22.dp)
        .pointerInput(full) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val origin = viewport.value
                val x0 = down.position.x / size.width
                val time = full.time(x0)
                val inside = origin.fraction(time) in 0f..1f
                if (!inside) viewport.value = origin.centered(time)
                val base = viewport.value
                drag(down.id) {
                    it.consume()
                    val delta = (it.position.x / size.width - x0) * full.duration
                    viewport.value = base.centered((base.left + base.span / 2 + delta).roundToLong())
                }
            }
        }) {
        fun x(ms: Long) = full.fraction(ms) * size.width
        val top = 7.dp.toPx()
        val height = size.height - top * 2
        drawRoundRect(Color(0xff374353), Offset(0f, top), Size(size.width, height), CornerRadius(height / 2))
        drawRect(Mint.copy(alpha = .5f), Offset(x(model.start), top), Size(x(model.end) - x(model.start), height))
        val width = (size.width / window.zoom).toFloat().coerceAtLeast(4.dp.toPx())
        val left = x(window.time(0f)).coerceAtMost(size.width - width)
        drawRoundRect(Color.White, Offset(left, top / 2), Size(width, size.height - top), CornerRadius(3.dp.toPx()),
            style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        drawLine(Amber, Offset(x(player.position), top), Offset(x(player.position), size.height - top), 2.dp.toPx())
    }
}
