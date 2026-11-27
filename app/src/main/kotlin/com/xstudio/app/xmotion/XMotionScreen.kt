package com.xstudio.app.xmotion

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.graphics.Path as ComposePath
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.xstudio.app.xmotion.engine.AudioPreviewSyncManager
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xstudio.app.core.designsystem.XDarkBg
import com.xstudio.app.core.designsystem.XGlassBorder
import com.xstudio.app.core.designsystem.XOrange
import com.xstudio.app.core.designsystem.XPanelBg
import com.xstudio.app.core.designsystem.XSecondaryBg
import com.xstudio.app.core.designsystem.XWhite
import com.xstudio.app.core.designsystem.XWhiteMuted
import com.xstudio.app.xmotion.engine.AlightMotionXmlAdapter
import com.xstudio.app.xmotion.model.ShapeKind
import com.xstudio.app.xmotion.ui.XMotionActiveToolPanel
import com.xstudio.app.xmotion.ui.XMotionHubScreen
import com.xstudio.app.xmotion.ui.XMotionMultiTrackTimeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.abs

// ============================================================================
// Backwards-compatible v1 data classes & helpers (kept so existing tests compile)
// ============================================================================

data class MotionKeyframe(
    val timeSec: Float,
    val offsetX: Float,
    val offsetY: Float,
    val scale: Float,
    val rotationDeg: Float
)

data class MotionLayer(
    val id: String,
    val label: String,
    val rounded: Boolean = false,
    val startMs: Int = 0,
    val endMs: Int = 2000,
    var offsetX: Float = 260f,
    var offsetY: Float = 260f,
    var scale: Float = 1f,
    var rotationDeg: Float = 0f,
    var opacity: Float = 1f,
    val fillColor: Color = Color(0xFFEE8237),
    val keyframes: MutableList<MotionKeyframe> = mutableListOf()
)

data class XMotionProject(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "New Project",
    val w: Int = 1080,
    val h: Int = 1920,
    val fps: Int = 60,
    val durationMs: Int = 10000,
    val xmlNotice: String? = null,
    val sourceXml: String? = null,
    val unsupportedElements: Map<String, Int> = emptyMap(),
    val layers: MutableList<MotionLayer> = mutableListOf()
)

fun parseAlightMotionXml(xmlText: String, fallbackName: String): XMotionProject {
    val report = AlightMotionXmlAdapter.parseXml(xmlText, fallbackName)
    val c = report.composition
    val legacyLayers = c.layers.map { l ->
        MotionLayer(
            id = l.id,
            label = l.name,
            rounded = l.vectorStyle?.shapeKind == ShapeKind.ROUNDED_RECT,
            startMs = l.startMs,
            endMs = l.endMs,
            offsetX = l.transform.posX * 520f,
            offsetY = l.transform.posY * 520f,
            scale = l.transform.scaleX,
            rotationDeg = l.transform.rotZ,
            opacity = l.opacity,
            fillColor = Color((l.vectorStyle?.fillColor ?: 0xFFEE8237L).toInt())
        )
    }.toMutableList()
    return XMotionProject(
        id = c.id,
        name = c.name,
        w = c.width,
        h = c.height,
        fps = c.fps,
        durationMs = c.durationMs,
        xmlNotice = report.summaryText,
        sourceXml = xmlText,
        unsupportedElements = report.unsupported,
        layers = legacyLayers
    )
}

fun buildImportNotice(shapeLayerCount: Int, unsupported: Map<String, Int>): String {
    val head = "Imported $shapeLayerCount shape layer(s)."
    return if (unsupported.isEmpty()) {
        "$head No unsupported elements were found."
    } else {
        val list = unsupported.entries.joinToString(", ") { (tag, n) -> "$tag ×$n" }
        "$head NOT imported (not rendered, not exported): $list."
    }
}

fun visibleLayerCount(project: XMotionProject, playheadMs: Float): Int =
    project.layers.count { playheadMs >= it.startMs && playheadMs <= it.endMs }

fun bitmapHasDrawnContent(bmp: Bitmap, background: Int): Boolean {
    val stepX = (bmp.width / 96).coerceAtLeast(1)
    val stepY = (bmp.height / 96).coerceAtLeast(1)
    var y = 0
    while (y < bmp.height) {
        var x = 0
        while (x < bmp.width) {
            if (bmp.getPixel(x, y) != background) return true
            x += stepX
        }
        y += stepY
    }
    return false
}

fun renderProjectFrameBitmap(project: XMotionProject, playheadMs: Float, previewRefSize: Float = 520f): Bitmap {
    val bmp = Bitmap.createBitmap(project.w, project.h, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bmp)
    canvas.drawColor(XDarkBg.toArgb())
    val scaleX = project.w.toFloat() / previewRefSize
    val scaleY = project.h.toFloat() / previewRefSize
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    project.layers.forEach { layer ->
        if (playheadMs >= layer.startMs && playheadMs <= layer.endMs) {
            canvas.save()
            canvas.translate(layer.offsetX * scaleX, layer.offsetY * scaleY)
            canvas.rotate(layer.rotationDeg)
            canvas.scale(layer.scale * scaleX, layer.scale * scaleX)
            paint.color = layer.fillColor.copy(alpha = (layer.fillColor.alpha * layer.opacity).coerceIn(0f, 1f)).toArgb()
            val rect = RectF(-70f, -70f, 70f, 70f)
            if (layer.rounded) canvas.drawRoundRect(rect, 28f, 28f, paint) else canvas.drawRect(rect, paint)
            canvas.restore()
        }
    }
    return bmp
}

// ============================================================================
// Main X Motion Entry Screen (Hub + Full Multi-Layer Editing Workspace)
// ============================================================================

@Composable
fun XMotionScreen(
    onBack: () -> Unit,
    initialProjectId: String? = null,
    viewModel: XMotionViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsState()

    LaunchedEffect(initialProjectId) {
        if (!initialProjectId.isNullOrBlank() && state.activeComposition?.id != initialProjectId) {
            viewModel.openProjectById(initialProjectId)
        }
    }

    val comp = state.activeComposition
    if (comp == null) {
        XMotionHubScreen(state = state, viewModel = viewModel, onBack = onBack)
        return
    }

    // Real-time synchronized multi-track audio preview (pauses on app background)
    val context = LocalContext.current
    val audioSync = remember(context) { AudioPreviewSyncManager(context) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, audioSync) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                viewModel.setPlaying(false)
                audioSync.pauseAll()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            audioSync.releaseAll()
        }
    }
    LaunchedEffect(comp.layers, state.playheadMs, state.isPlaying) {
        audioSync.sync(comp.layers, state.playheadMs, state.isPlaying)
    }

    // Frame-accurate monotonic playback clock (withFrameNanos — zero timer drift)
    var measuredFps by remember { mutableIntStateOf(comp.fps) }
    LaunchedEffect(state.isPlaying, comp.id, comp.durationMs) {
        if (!state.isPlaying) return@LaunchedEffect
        var lastNanos = 0L
        var playhead = state.playheadMs
        while (state.isPlaying) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dtMs = (now - lastNanos) / 1_000_000f
                    if (dtMs > 0.5f) measuredFps = (1000f / dtMs).toInt().coerceIn(1, 120)
                    playhead += dtMs
                    if (playhead >= comp.durationMs) {
                        playhead = 0f
                        viewModel.setPlayhead(0f)
                        viewModel.setPlaying(false)
                    } else {
                        viewModel.setPlayhead(playhead)
                    }
                }
                lastNanos = now
            }
        }
    }

    // Adaptive off-main-thread WYSIWYG frame render
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(comp, state.playheadMs) {
        val factor = comp.previewQuality.scaleFactor
        val pw = (comp.width * factor).toInt().coerceIn(180, 720)
        val ph = (comp.height * factor).toInt().coerceIn(180, 1280)
        val rendered = withContext(Dispatchers.Default) {
            viewModel.compositor.renderFrame(comp, state.playheadMs, pw, ph, showTransparencyChecker = true)
        }
        val prev = previewBitmap
        previewBitmap = rendered
        if (prev != null && prev !== rendered && !prev.isRecycled) {
            // Safe to defer GC rather than racing Compose draw frame
        }
    }

    var showAddMenu by remember { mutableStateOf(false) }
    var showSaveMenu by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(XDarkBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // ------------------------------------------------------------------ TOP BAR
        Row(
            modifier = Modifier.fillMaxWidth().height(42.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = { viewModel.closeEditor() }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Projects", tint = XWhite)
                }
                Text(comp.name, color = XWhite, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
            Box {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(XPanelBg)
                        .clickable { showSaveMenu = true }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.Save, contentDescription = null, tint = XOrange, modifier = Modifier.size(13.dp))
                    Text(state.saveStatus, color = XWhite, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                DropdownMenu(expanded = showSaveMenu, onDismissRequest = { showSaveMenu = false }, containerColor = XSecondaryBg) {
                    DropdownMenuItem(text = { Text("Save Now", color = XWhite) }, onClick = { showSaveMenu = false; viewModel.manualSave(false) })
                    DropdownMenuItem(text = { Text("Save As Copy", color = XWhite) }, onClick = { showSaveMenu = false; viewModel.manualSave(true) })
                    DropdownMenuItem(text = { Text("Save As Template", color = XWhite) }, onClick = { showSaveMenu = false; viewModel.duplicateProject(comp.id, asTemplate = true) })
                }
            }
        }

        // ------------------------------------------------------------------ PROJECT PREVIEW (Direct Canvas Selection, Marquee, Pen & Freehand)
        val canvasAspect = (comp.width.toFloat() / comp.height.coerceAtLeast(1).toFloat()).coerceIn(0.45f, 2.2f)
        var marqueeStart by remember { mutableStateOf<Offset?>(null) }
        var marqueeEnd by remember { mutableStateOf<Offset?>(null) }
        val activeFreehandPts = remember { mutableStateListOf<Pair<Float, Float>>() }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(if (state.timelineExpanded) 0.72f else 1.05f)
                .clip(RoundedCornerShape(18.dp))
                .background(XSecondaryBg)
                .border(1.dp, XGlassBorder, RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(8.dp)
                    .aspectRatio(canvasAspect)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black)
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(10.dp))
                    .pointerInput(comp.id, state.playheadMs, comp.layers, state.canvasMode) {
                        detectTapGestures { pos ->
                            val nx = (pos.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val ny = (pos.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            if (state.canvasMode == CanvasInteractionMode.PEN) {
                                viewModel.addPenPoint(nx, ny)
                            } else {
                                val hit = viewModel.compositor.hitTestLayer(comp, nx, ny, state.playheadMs)
                                viewModel.selectLayer(hit?.id)
                            }
                        }
                    }
                    .pointerInput(comp.id, state.selectedLayerIds, state.canvasMode) {
                        when (state.canvasMode) {
                            CanvasInteractionMode.SELECT -> {
                                detectTransformGestures { _, pan, zoom, rotation ->
                                    val dnx = pan.x / size.width.coerceAtLeast(1)
                                    val dny = pan.y / size.height.coerceAtLeast(1)
                                    viewModel.transformSelectedLayers(dnx, dny, zoom, rotation)
                                }
                            }
                            CanvasInteractionMode.MARQUEE -> {
                                detectDragGestures(
                                    onDragStart = { start -> marqueeStart = start; marqueeEnd = start },
                                    onDrag = { change, _ -> change.consume(); marqueeEnd = change.position },
                                    onDragEnd = {
                                        val s = marqueeStart; val e = marqueeEnd
                                        if (s != null && e != null) {
                                            val w = size.width.coerceAtLeast(1).toFloat()
                                            val h = size.height.coerceAtLeast(1).toFloat()
                                            viewModel.selectLayersInRect(
                                                minOf(s.x, e.x) / w, minOf(s.y, e.y) / h,
                                                maxOf(s.x, e.x) / w, maxOf(s.y, e.y) / h
                                            )
                                        }
                                        marqueeStart = null; marqueeEnd = null
                                    },
                                    onDragCancel = { marqueeStart = null; marqueeEnd = null }
                                )
                            }
                            CanvasInteractionMode.FREEHAND -> {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        activeFreehandPts.clear()
                                        activeFreehandPts.add((start.x / size.width.coerceAtLeast(1)) to (start.y / size.height.coerceAtLeast(1)))
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val nx = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        val ny = (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        activeFreehandPts.add(nx to ny)
                                    },
                                    onDragEnd = {
                                        viewModel.commitFreehandStroke(activeFreehandPts.toList())
                                        activeFreehandPts.clear()
                                    },
                                    onDragCancel = { activeFreehandPts.clear() }
                                )
                            }
                            CanvasInteractionMode.PEN -> Unit
                        }
                    }
            ) {
                previewBitmap?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Live GPU/Canvas Preview",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Direct Manipulation Bounding Box, Handles, Marquee Box, Live Freehand Path & Snap Guides
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val selectedLayers = comp.layers.filter { it.id in state.selectedLayerIds && it.visible && state.playheadMs >= it.startMs && state.playheadMs <= it.endMs }
                    for (layer in selectedLayers) {
                        val b = viewModel.compositor.layerBoundsNorm(layer, comp.layers, state.playheadMs)
                        val left = b.left * size.width
                        val top = b.top * size.height
                        val right = b.right * size.width
                        val bottom = b.bottom * size.height
                        drawRect(
                            color = XOrange,
                            topLeft = Offset(left, top),
                            size = Size(right - left, bottom - top),
                            style = Stroke(width = 2.dp.toPx())
                        )
                        val corners = listOf(Offset(left, top), Offset(right, top), Offset(left, bottom), Offset(right, bottom))
                        corners.forEach { pt ->
                            drawCircle(XWhite, radius = 5.dp.toPx(), center = pt)
                            drawCircle(XOrange, radius = 3.dp.toPx(), center = pt)
                        }
                        val cx = (left + right) * 0.5f; val cy = (top + bottom) * 0.5f
                        drawCircle(XOrange, radius = 4.dp.toPx(), center = Offset(cx, cy), style = Stroke(width = 1.5.dp.toPx()))
                        if (state.snappingEnabled && abs(layer.transform.posX - 0.5f) < 0.005f) {
                            drawLine(XOrange.copy(alpha = 0.7f), Offset(size.width * 0.5f, 0f), Offset(size.width * 0.5f, size.height), strokeWidth = 1.dp.toPx())
                        }
                        if (state.snappingEnabled && abs(layer.transform.posY - 0.5f) < 0.005f) {
                            drawLine(XOrange.copy(alpha = 0.7f), Offset(0f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), strokeWidth = 1.dp.toPx())
                        }
                    }

                    // Marquee box overlay
                    val ms = marqueeStart; val me = marqueeEnd
                    if (ms != null && me != null) {
                        val tl = Offset(minOf(ms.x, me.x), minOf(ms.y, me.y))
                        val sz = Size(abs(me.x - ms.x), abs(me.y - ms.y))
                        drawRect(color = XOrange.copy(alpha = 0.22f), topLeft = tl, size = sz)
                        drawRect(color = XOrange, topLeft = tl, size = sz, style = Stroke(width = 1.5.dp.toPx()))
                    }

                    // Live freehand drawing preview stroke
                    if (activeFreehandPts.size >= 2) {
                        val p = ComposePath().apply {
                            moveTo(activeFreehandPts[0].first * size.width, activeFreehandPts[0].second * size.height)
                            for (i in 1 until activeFreehandPts.size) {
                                lineTo(activeFreehandPts[i].first * size.width, activeFreehandPts[i].second * size.height)
                            }
                        }
                        drawPath(p, color = XOrange, style = Stroke(width = 3.dp.toPx()))
                    }
                }
            }

            // Resolution & Live FPS HUD Badges
            Text(
                text = comp.resolutionText,
                color = XWhite,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xAA000000))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
            Text(
                text = if (state.isPlaying) "$measuredFps FPS · LIVE" else "${comp.fps} FPS · GPU",
                color = XOrange,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xAA000000))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )

            // Interactive Canvas Mode Switcher (Select / Marquee / Pen Bézier / Freehand Draw)
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xCC121216))
                    .border(1.dp, XGlassBorder, RoundedCornerShape(999.dp))
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CanvasInteractionMode.entries.forEach { mode ->
                    val on = state.canvasMode == mode
                    Text(
                        text = mode.label,
                        color = if (on) XWhite else XWhiteMuted,
                        fontSize = 10.sp,
                        fontWeight = if (on) FontWeight.ExtraBold else FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (on) XOrange else Color.Transparent)
                            .clickable { viewModel.setCanvasMode(mode) }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }

        // ------------------------------------------------------------------ TIMELINE TOOLBAR
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(XSecondaryBg)
                .border(1.dp, XGlassBorder, RoundedCornerShape(14.dp))
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { viewModel.undo() }, enabled = state.canUndo, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.AutoMirrored.Filled.Undo, "Undo", tint = if (state.canUndo) XWhite else Color(0xFF4A4A4A), modifier = Modifier.size(19.dp))
                }
                IconButton(onClick = { viewModel.redo() }, enabled = state.canRedo, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.AutoMirrored.Filled.Redo, "Redo", tint = if (state.canRedo) XWhite else Color(0xFF4A4A4A), modifier = Modifier.size(19.dp))
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = { viewModel.jumpToStart() }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.SkipPrevious, "Start", tint = XWhite, modifier = Modifier.size(20.dp))
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(XOrange)
                        .clickable { viewModel.togglePlay() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Play/Pause", tint = XWhite, modifier = Modifier.size(22.dp))
                }
                IconButton(onClick = { viewModel.jumpToEnd() }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.SkipNext, "End", tint = XWhite, modifier = Modifier.size(20.dp))
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    IconButton(onClick = { showAddMenu = true }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Add, "Add Layer", tint = XOrange, modifier = Modifier.size(21.dp))
                    }
                    DropdownMenu(expanded = showAddMenu, onDismissRequest = { showAddMenu = false }, containerColor = XSecondaryBg) {
                        DropdownMenuItem(text = { Text("Text Layer", color = XWhite) }, onClick = { showAddMenu = false; viewModel.addTextLayer("X MOTION") })
                        DropdownMenuItem(text = { Text("Rounded Shape", color = XWhite) }, onClick = { showAddMenu = false; viewModel.addShapeLayer(ShapeKind.ROUNDED_RECT) })
                        DropdownMenuItem(text = { Text("Star Vector", color = XWhite) }, onClick = { showAddMenu = false; viewModel.addShapeLayer(ShapeKind.STAR) })
                        DropdownMenuItem(text = { Text("Ember Particles", color = XWhite) }, onClick = { showAddMenu = false; viewModel.addParticleLayer() })
                        DropdownMenuItem(text = { Text("Import Video / Photo", color = XOrange) }, onClick = { showAddMenu = false; viewModel.setBottomTab(EditorBottomTab.MEDIA) })
                    }
                }
                IconButton(onClick = { viewModel.toggleTimelineExpanded() }, modifier = Modifier.size(34.dp)) {
                    Icon(
                        if (state.timelineExpanded) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                        "Expand Timeline", tint = XWhite, modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // ------------------------------------------------------------------ MULTI-TRACK TIMELINE
        XMotionMultiTrackTimeline(state = state, viewModel = viewModel)

        // ------------------------------------------------------------------ ACTIVE TOOL PANEL
        XMotionActiveToolPanel(
            state = state,
            viewModel = viewModel,
            modifier = Modifier.weight(0.95f)
        )

        // ------------------------------------------------------------------ BOTTOM 8-TAB TOOLBAR
        val tabs = listOf(
            Triple(EditorBottomTab.LAYERS, "Layers", Icons.Default.Layers),
            Triple(EditorBottomTab.EFFECTS, "Effects", Icons.Default.AutoFixHigh),
            Triple(EditorBottomTab.TEXT, "Text", Icons.Default.TextFields),
            Triple(EditorBottomTab.MEDIA, "Media", Icons.Default.PermMedia),
            Triple(EditorBottomTab.TIMELINE, "Timeline", Icons.Default.Timeline),
            Triple(EditorBottomTab.XML, "XML", Icons.Default.Code),
            Triple(EditorBottomTab.AUDIO, "Audio", Icons.Default.GraphicEq),
            Triple(EditorBottomTab.EXPORT, "Export", Icons.Default.Movie)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(XSecondaryBg)
                .border(1.dp, XGlassBorder, RoundedCornerShape(16.dp))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            tabs.forEach { (tab, label, icon) ->
                val active = state.activeTab == tab
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) Color(0x33EE8237) else Color.Transparent)
                        .border(1.dp, if (active) XOrange else Color.Transparent, RoundedCornerShape(12.dp))
                        .clickable { viewModel.setBottomTab(tab) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(icon, contentDescription = label, tint = if (active) XOrange else XWhiteMuted, modifier = Modifier.size(18.dp))
                    Text(label, color = if (active) XOrange else XWhiteMuted, fontSize = 10.sp, fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Medium)
                }
            }
        }
    }
}
