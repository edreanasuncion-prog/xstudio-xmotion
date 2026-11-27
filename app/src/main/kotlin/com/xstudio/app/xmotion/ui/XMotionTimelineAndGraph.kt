package com.xstudio.app.xmotion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xstudio.app.core.designsystem.XChip
import com.xstudio.app.core.designsystem.XDarkBg
import com.xstudio.app.core.designsystem.XGlassBorder
import com.xstudio.app.core.designsystem.XOrange
import com.xstudio.app.core.designsystem.XPanelBg
import com.xstudio.app.core.designsystem.XSecondaryBg
import com.xstudio.app.core.designsystem.XWhite
import com.xstudio.app.core.designsystem.XWhiteMuted
import com.xstudio.app.xmotion.XMotionUiState
import com.xstudio.app.xmotion.XMotionViewModel
import com.xstudio.app.xmotion.engine.KeyframeEvaluator
import com.xstudio.app.xmotion.model.AnimatableProperty
import com.xstudio.app.xmotion.model.EasingCurve
import com.xstudio.app.xmotion.model.EasingType
import com.xstudio.app.xmotion.model.LayerType
import com.xstudio.app.xmotion.model.SceneLayer
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

fun formatTimecode(ms: Float): String {
    val totalMs = ms.toInt().coerceAtLeast(0)
    val mins = totalMs / 60_000
    val secs = (totalMs % 60_000) / 1000
    val hundredths = (totalMs % 1000) / 10
    return "%02d:%02d.%02d".format(mins, secs, hundredths)
}

@Composable
fun XMotionMultiTrackTimeline(
    state: XMotionUiState,
    viewModel: XMotionViewModel,
    modifier: Modifier = Modifier
) {
    val comp = state.activeComposition ?: return
    val durationMs = comp.durationMs.coerceAtLeast(1000)
    val pxPerSec = 88f * state.timelineZoom
    val totalTrackWidthDp = ((durationMs / 1000f) * pxPerSec).coerceAtLeast(280f).dp
    val hScroll = rememberScrollState()
    val density = LocalDensity.current
    val totalTrackWidthPx = with(density) { totalTrackWidthDp.toPx() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(XSecondaryBg)
            .border(1.dp, XGlassBorder, RoundedCornerShape(16.dp))
    ) {
        // Timecode + Zoom header + Ruler
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF121215))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${formatTimecode(state.playheadMs)} / ${formatTimecode(durationMs.toFloat())}",
                color = XOrange,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "SNAP",
                    color = if (state.snappingEnabled) XOrange else XWhiteMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(XPanelBg)
                        .clickable { viewModel.toggleSnapping() }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
                Text(
                    "-",
                    color = XWhite, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(XPanelBg).clickable { viewModel.setTimelineZoom(state.timelineZoom - 0.25f) }.padding(horizontal = 8.dp, vertical = 2.dp)
                )
                Text("${(state.timelineZoom * 100).toInt()}%", color = XWhiteMuted, fontSize = 10.sp)
                Text(
                    "+",
                    color = XWhite, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(XPanelBg).clickable { viewModel.setTimelineZoom(state.timelineZoom + 0.25f) }.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }

        // Interactive Time Ruler (tap or drag to scrub)
        Row(modifier = Modifier.fillMaxWidth().height(24.dp)) {
            Box(
                modifier = Modifier.width(106.dp).fillMaxHeight().background(Color(0xFF141418)).padding(horizontal = 8.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text("${comp.layers.size} TRACKS", color = XWhiteMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .horizontalScroll(hScroll)
                    .pointerInput(durationMs, totalTrackWidthPx) {
                        detectTapGestures { offset ->
                            val t = (offset.x / totalTrackWidthPx.coerceAtLeast(1f)) * durationMs
                            viewModel.setPlayhead(t)
                        }
                    }
                    .pointerInput(durationMs, totalTrackWidthPx) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            val t = (change.position.x / totalTrackWidthPx.coerceAtLeast(1f)) * durationMs
                            viewModel.setPlayhead(t)
                        }
                    }
            ) {
                Canvas(modifier = Modifier.width(totalTrackWidthDp).fillMaxHeight()) {
                    val secs = (durationMs / 1000) + 1
                    for (s in 0..secs) {
                        val x = (s * 1000f / durationMs) * size.width
                        drawLine(Color(0x55FFFFFF), Offset(x, size.height * 0.4f), Offset(x, size.height), strokeWidth = 1.5f)
                        val halfX = ((s + 0.5f) * 1000f / durationMs) * size.width
                        if (halfX <= size.width) {
                            drawLine(Color(0x28FFFFFF), Offset(halfX, size.height * 0.65f), Offset(halfX, size.height), strokeWidth = 1f)
                        }
                    }
                    val playX = (state.playheadMs / durationMs) * size.width
                    drawLine(XOrange, Offset(playX, 0f), Offset(playX, size.height), strokeWidth = 3f)
                    drawCircle(XOrange, radius = 5f, center = Offset(playX, 6f))
                }
            }
        }

        // Tracks List
        val sortedLayers = remember(comp.layers) { comp.layers.sortedByDescending { it.trackIndex } }
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (state.timelineExpanded) 220.dp else 128.dp)
                .padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(sortedLayers, key = { it.id }) { layer ->
                val selected = layer.id in state.selectedLayerIds
                TimelineTrackRow(
                    layer = layer,
                    selected = selected,
                    durationMs = durationMs,
                    playheadMs = state.playheadMs,
                    totalTrackWidthDp = totalTrackWidthDp,
                    totalTrackWidthPx = totalTrackWidthPx,
                    hScroll = hScroll,
                    onSelect = { viewModel.selectLayer(layer.id) },
                    onToggleVisible = { viewModel.updateLayer(layer.id) { it.copy(visible = !it.visible) } },
                    onToggleLock = { viewModel.updateLayer(layer.id) { it.copy(locked = !it.locked) } },
                    onToggleMute = { viewModel.updateLayer(layer.id) { it.copy(muted = !it.muted) } },
                    onShiftRange = { deltaMs ->
                        viewModel.updateLayer(layer.id, recordUndo = false) { l ->
                            val len = l.endMs - l.startMs
                            val newStart = (l.startMs + deltaMs).coerceIn(0, (durationMs - len).coerceAtLeast(0))
                            l.copy(startMs = newStart, endMs = newStart + len)
                        }
                    },
                    onTrimEnd = { deltaMs ->
                        viewModel.updateLayer(layer.id, recordUndo = false) { l ->
                            l.copy(endMs = (l.endMs + deltaMs).coerceIn(l.startMs + 200, durationMs))
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun TimelineTrackRow(
    layer: SceneLayer,
    selected: Boolean,
    durationMs: Int,
    playheadMs: Float,
    totalTrackWidthDp: androidx.compose.ui.unit.Dp,
    totalTrackWidthPx: Float,
    hScroll: androidx.compose.foundation.ScrollState,
    onSelect: () -> Unit,
    onToggleVisible: () -> Unit,
    onToggleLock: () -> Unit,
    onToggleMute: () -> Unit,
    onShiftRange: (Int) -> Unit,
    onTrimEnd: (Int) -> Unit
) {
    val barColor = when (layer.type) {
        LayerType.VIDEO -> Color(0xFF2D5B88)
        LayerType.AUDIO -> Color(0xFF286B53)
        LayerType.TEXT -> Color(0xFF7D4B26)
        LayerType.NULL_CONTROL -> XPanelBg
        LayerType.PARTICLE -> Color(0xFF5D3A7A)
        LayerType.ADJUSTMENT -> Color(0xFF6B5A24)
        else -> Color(0xFF3A3A40)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .background(if (selected) Color(0x26EE8237) else Color.Transparent),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Track Header (name + eye/lock/mute)
        Row(
            modifier = Modifier
                .width(106.dp)
                .fillMaxHeight()
                .background(if (selected) Color(0xFF241B15) else Color(0xFF141418))
                .clickable { onSelect() }
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = layer.name,
                color = if (selected) XOrange else XWhite,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (layer.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                contentDescription = "Visible",
                tint = if (layer.visible) XWhiteMuted else Color(0xFF555555),
                modifier = Modifier.size(14.dp).clickable { onToggleVisible() }
            )
            Icon(
                imageVector = if (layer.locked) Icons.Default.Lock else Icons.Default.LockOpen,
                contentDescription = "Lock",
                tint = if (layer.locked) XOrange else Color(0xFF666666),
                modifier = Modifier.size(13.dp).clickable { onToggleLock() }
            )
            if (layer.type == LayerType.AUDIO || layer.type == LayerType.VIDEO) {
                Icon(
                    imageVector = if (layer.muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                    contentDescription = "Mute",
                    tint = if (layer.muted) Color(0xFFFF6B7A) else XWhiteMuted,
                    modifier = Modifier.size(13.dp).clickable { onToggleMute() }
                )
            }
        }

        // Clip bar + waveform + keyframe diamonds + central playhead line
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .horizontalScroll(hScroll)
        ) {
            Box(modifier = Modifier.width(totalTrackWidthDp).fillMaxHeight()) {
                val startFrac = (layer.startMs.toFloat() / durationMs).coerceIn(0f, 1f)
                val endFrac = (layer.endMs.toFloat() / durationMs).coerceIn(startFrac, 1f)
                val barLeftPx = (startFrac * totalTrackWidthPx).roundToInt()
                val barWidthDp = ((endFrac - startFrac) * totalTrackWidthDp.value).coerceAtLeast(24f).dp

                Box(
                    modifier = Modifier
                        .offset { IntOffset(barLeftPx, 0) }
                        .width(barWidthDp)
                        .fillMaxHeight()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(barColor)
                        .border(if (selected) 1.5.dp else 1.dp, if (selected) XOrange else Color(0x33FFFFFF), RoundedCornerShape(7.dp))
                        .pointerInput(layer.id, layer.locked, durationMs, totalTrackWidthPx) {
                            if (layer.locked) return@pointerInput
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                val deltaMs = ((dragAmount.x / totalTrackWidthPx.coerceAtLeast(1f)) * durationMs).roundToInt()
                                onShiftRange(deltaMs)
                            }
                        }
                        .clickable { onSelect() }
                ) {
                    // Waveform visualization for audio tracks
                    val peaks = layer.audio?.waveformPeaks.orEmpty()
                    if (peaks.isNotEmpty()) {
                        Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 4.dp)) {
                            val step = size.width / peaks.size.coerceAtLeast(1)
                            peaks.forEachIndexed { idx, amp ->
                                val h = size.height * amp
                                val x = idx * step
                                drawLine(Color(0xCCFFFFFF), Offset(x, (size.height - h) / 2f), Offset(x, (size.height + h) / 2f), strokeWidth = 2f)
                            }
                        }
                    } else {
                        Text(
                            text = layer.type.label,
                            color = Color(0xCCFFFFFF),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.align(Alignment.CenterStart).padding(start = 6.dp)
                        )
                    }

                    // Right trim handle
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .width(10.dp)
                            .fillMaxHeight()
                            .background(if (selected) XOrange else Color(0x55FFFFFF))
                            .pointerInput(layer.id, layer.locked, durationMs, totalTrackWidthPx) {
                                if (layer.locked) return@pointerInput
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    val deltaMs = ((dragAmount.x / totalTrackWidthPx.coerceAtLeast(1f)) * durationMs).roundToInt()
                                    onTrimEnd(deltaMs)
                                }
                            }
                    )
                }

                // Keyframe diamonds + Playhead vertical line
                Canvas(modifier = Modifier.fillMaxSize()) {
                    for (kf in layer.keyframes) {
                        val kx = (kf.timeMs.toFloat() / durationMs) * size.width
                        val cy = size.height * 0.5f
                        val r = 5.5f
                        val diamond = Path().apply {
                            moveTo(kx, cy - r)
                            lineTo(kx + r, cy)
                            lineTo(kx, cy + r)
                            lineTo(kx - r, cy)
                            close()
                        }
                        drawPath(diamond, XOrange)
                    }
                    val playX = (playheadMs / durationMs) * size.width
                    drawLine(XOrange, Offset(playX, 0f), Offset(playX, size.height), strokeWidth = 2.5f)
                }
            }
        }
    }
}

/**
 * Interactive Cubic Bézier & Velocity Graph Editor.
 * Editing handles updates real [EasingCurve] keyframes used directly by [KeyframeEvaluator].
 */
@Composable
fun XMotionGraphEditor(
    layer: SceneLayer,
    property: AnimatableProperty,
    onSelectProperty: (AnimatableProperty) -> Unit,
    onUpdateEasing: (kfId: String, EasingCurve) -> Unit,
    modifier: Modifier = Modifier
) {
    val propKfs = remember(layer.keyframes, property) {
        layer.keyframes.filter { it.property == property }.sortedBy { it.timeMs }
    }
    var showVelocity by remember { mutableStateOf(false) }
    val activeKf = propKfs.firstOrNull()
    val curve = activeKf?.easing ?: EasingCurve.EaseInOut

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(XDarkBg)
            .border(1.dp, XGlassBorder, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Graph Editor · ${property.label}", color = XWhite, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                XChip("Value", !showVelocity, { showVelocity = false })
                XChip("Velocity", showVelocity, { showVelocity = true })
            }
        }

        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                AnimatableProperty.POS_X, AnimatableProperty.POS_Y,
                AnimatableProperty.SCALE_X, AnimatableProperty.ROT_Z,
                AnimatableProperty.OPACITY, AnimatableProperty.ROT_Y
            ).forEach { p -> XChip(p.label, property == p, { onSelectProperty(p) }) }
        }

        // Interactive Curve Canvas (drag P1 / P2 Bézier handles!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF101014))
                .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(12.dp))
                .pointerInput(activeKf?.id, curve) {
                    if (activeKf == null) return@pointerInput
                    var draggingHandle = 0
                    detectDragGestures(
                        onDragStart = { pos ->
                            val p1 = Offset(curve.x1 * size.width, (1f - curve.y1) * size.height)
                            val p2 = Offset(curve.x2 * size.width, (1f - curve.y2) * size.height)
                            draggingHandle = if (hypot(pos.x - p1.x, pos.y - p1.y) <= hypot(pos.x - p2.x, pos.y - p2.y)) 1 else 2
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val nx = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val ny = (1f - change.position.y / size.height.coerceAtLeast(1)).coerceIn(-0.4f, 1.4f)
                            val next = if (draggingHandle == 1) {
                                curve.copy(type = EasingType.CUBIC_BEZIER, x1 = nx, y1 = ny)
                            } else {
                                curve.copy(type = EasingType.CUBIC_BEZIER, x2 = nx, y2 = ny)
                            }
                            onUpdateEasing(activeKf.id, next)
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                val w = size.width; val h = size.height
                // Grid
                for (i in 0..4) {
                    val gx = w * i / 4f; val gy = h * i / 4f
                    drawLine(Color(0x18FFFFFF), Offset(gx, 0f), Offset(gx, h), 1f)
                    drawLine(Color(0x18FFFFFF), Offset(0f, gy), Offset(w, gy), 1f)
                }
                // Curve path sampled from REAL KeyframeEvaluator
                val path = Path()
                val steps = 48
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    val yVal = if (showVelocity) {
                        val y0 = KeyframeEvaluator.applyEasing((t - 0.01f).coerceAtLeast(0f), curve)
                        val y1 = KeyframeEvaluator.applyEasing((t + 0.01f).coerceAtMost(1f), curve)
                        ((y1 - y0) / 0.02f / 3.5f).coerceIn(0f, 1f)
                    } else {
                        KeyframeEvaluator.applyEasing(t, curve)
                    }
                    val px = t * w
                    val py = (1f - yVal).coerceIn(-0.25f, 1.25f) * h
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                drawPath(path, XOrange, style = Stroke(width = 3.5f))

                if (!showVelocity && activeKf != null) {
                    val p0 = Offset(0f, h)
                    val p1 = Offset(curve.x1 * w, (1f - curve.y1) * h)
                    val p2 = Offset(curve.x2 * w, (1f - curve.y2) * h)
                    val p3 = Offset(w, 0f)
                    drawLine(Color(0x66FFFFFF), p0, p1, 1.5f)
                    drawLine(Color(0x66FFFFFF), p3, p2, 1.5f)
                    drawCircle(XWhite, radius = 8f, center = p1)
                    drawCircle(XOrange, radius = 8f, center = p2)
                }
            }
            if (activeKf == null) {
                Text(
                    "Add 2+ keyframes on ${property.label} to edit easing handles",
                    color = XWhiteMuted, fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }

        if (activeKf != null) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    "Linear" to EasingCurve.Linear,
                    "Ease In" to EasingCurve.EaseIn,
                    "Ease Out" to EasingCurve.EaseOut,
                    "Ease In-Out" to EasingCurve.EaseInOut,
                    "Snappy" to EasingCurve.Snappy,
                    "Spring" to EasingCurve.Spring,
                    "Bounce" to EasingCurve.Bounce,
                    "Overshoot" to EasingCurve.Overshoot
                ).forEach { (label, preset) ->
                    XChip(label, curve.type == preset.type && abs(curve.x1 - preset.x1) < 0.02f, {
                        onUpdateEasing(activeKf.id, preset)
                    })
                }
            }
        }
    }
}
