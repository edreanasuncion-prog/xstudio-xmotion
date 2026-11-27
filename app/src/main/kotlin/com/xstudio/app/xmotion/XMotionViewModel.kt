package com.xstudio.app.xmotion

import android.app.Application
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xstudio.app.data.local.MotionProjectEntity
import com.xstudio.app.xmotion.data.MotionProjectRepository
import com.xstudio.app.xmotion.engine.AlightMotionXmlAdapter
import com.xstudio.app.xmotion.engine.AudioEngine
import com.xstudio.app.xmotion.engine.CodecCapabilityReport
import com.xstudio.app.xmotion.engine.EffectRegistry
import com.xstudio.app.xmotion.engine.ExportCompletedInfo
import com.xstudio.app.xmotion.engine.ExportProgress
import com.xstudio.app.xmotion.engine.ExportSettings
import com.xstudio.app.xmotion.engine.KeyframeEvaluator
import com.xstudio.app.xmotion.engine.MotionExportEngine
import com.xstudio.app.xmotion.engine.MotionExportWorker
import com.xstudio.app.xmotion.engine.SceneCompositor
import com.xstudio.app.xmotion.model.PathNode
import com.xstudio.app.xmotion.model.AnimatableProperty
import com.xstudio.app.xmotion.model.AudioClipSpec
import com.xstudio.app.xmotion.model.BackgroundSpec
import com.xstudio.app.xmotion.model.ColorSpaceOption
import com.xstudio.app.xmotion.model.EasingCurve
import com.xstudio.app.xmotion.model.EffectInstance
import com.xstudio.app.xmotion.model.GraphConnection
import com.xstudio.app.xmotion.model.GraphNode
import com.xstudio.app.xmotion.model.LayerType
import com.xstudio.app.xmotion.model.NodeGraphSpec
import com.xstudio.app.xmotion.model.NodeKind
import com.xstudio.app.xmotion.model.ParticlePreset
import com.xstudio.app.xmotion.model.ParticleSpec
import com.xstudio.app.xmotion.model.PreviewQuality
import com.xstudio.app.xmotion.model.ProjectType
import com.xstudio.app.xmotion.model.PropertyKeyframe
import com.xstudio.app.xmotion.model.SceneLayer
import com.xstudio.app.xmotion.model.ShapeKind
import com.xstudio.app.xmotion.model.TextStyleSpec
import com.xstudio.app.xmotion.model.Transform3D
import com.xstudio.app.xmotion.model.VectorStyle
import com.xstudio.app.xmotion.model.VideoClipSpec
import com.xstudio.app.xmotion.model.XMotionComposition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.abs
import kotlin.math.sin

enum class CanvasInteractionMode(val label: String) {
    SELECT("Select"),
    MARQUEE("Box Select"),
    PEN("Pen Bézier"),
    FREEHAND("Draw")
}

enum class EditorBottomTab(val label: String) {
    LAYERS("Layers"),
    EFFECTS("Effects"),
    TEXT("Text"),
    MEDIA("Media"),
    TIMELINE("Timeline"),
    XML("XML"),
    AUDIO("Audio"),
    EXPORT("Export")
}

data class XMotionUiState(
    val projects: List<MotionProjectEntity> = emptyList(),
    val templates: List<MotionProjectEntity> = emptyList(),
    val activeComposition: XMotionComposition? = null,
    val selectedLayerIds: Set<String> = emptySet(),
    val playheadMs: Float = 0f,
    val isPlaying: Boolean = false,
    val timelineZoom: Float = 1.0f,
    val timelineExpanded: Boolean = false,
    val snappingEnabled: Boolean = true,
    val canvasMode: CanvasInteractionMode = CanvasInteractionMode.SELECT,
    val activeTab: EditorBottomTab = EditorBottomTab.LAYERS,
    val activeGraphProperty: AnimatableProperty = AnimatableProperty.POS_X,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val saveStatus: String = "Saved",
    val statusBanner: String? = null,
    val clipboardLayers: List<SceneLayer> = emptyList(),
    val clipboardKeyframes: List<PropertyKeyframe> = emptyList(),
    val deviceCapabilities: CodecCapabilityReport? = null,
    val exportSettings: ExportSettings = ExportSettings(),
    val isExporting: Boolean = false,
    val exportProgress: ExportProgress? = null,
    val exportResult: ExportCompletedInfo? = null,
    val exportError: String? = null
) {
    val primarySelectedLayer: SceneLayer?
        get() {
            val comp = activeComposition ?: return null
            val firstId = selectedLayerIds.firstOrNull() ?: return null
            return comp.layers.firstOrNull { it.id == firstId }
        }
}

class XMotionViewModel(application: Application) : AndroidViewModel(application) {
    val repository = MotionProjectRepository(application)
    private val precompCache = java.util.concurrent.ConcurrentHashMap<String, XMotionComposition>()
    val compositor = SceneCompositor(application, precompLoader = { id -> precompCache[id] })

    private val _uiState = MutableStateFlow(XMotionUiState())
    val uiState: StateFlow<XMotionUiState> = _uiState.asStateFlow()

    private val undoStack = ArrayDeque<XMotionComposition>()
    private val redoStack = ArrayDeque<XMotionComposition>()
    private var autosaveJob: Job? = null
    private var exportJob: Job? = null

    init {
        viewModelScope.launch {
            repository.observeProjects().collect { list ->
                _uiState.update { it.copy(projects = list) }
            }
        }
        viewModelScope.launch {
            repository.observeTemplates().collect { list ->
                _uiState.update { it.copy(templates = list) }
            }
        }
        viewModelScope.launch(Dispatchers.Default) {
            val caps = MotionExportEngine.probeDeviceCapabilities()
            _uiState.update { it.copy(deviceCapabilities = caps) }
        }
    }

    override fun onCleared() {
        exportJob?.cancel()
        compositor.clearCaches()
        super.onCleared()
    }

    // ------------------------------------------------------------------ Project Lifecycle

    fun createProject(
        name: String,
        projectType: ProjectType,
        width: Int,
        height: Int,
        fps: Int,
        durationMs: Int,
        background: BackgroundSpec,
        colorSpace: ColorSpaceOption,
        audioSampleRate: Int,
        previewQuality: PreviewQuality,
        initialMediaUri: Uri? = null,
        initialMediaIsVideo: Boolean = false
    ) {
        viewModelScope.launch {
            val initialLayers = mutableListOf<SceneLayer>()
            if (initialMediaUri != null) {
                initialLayers.add(buildMediaLayer(initialMediaUri, initialMediaIsVideo, 0, durationMs))
            } else {
                // Start new composition with an editable title or shape so workspace feels immediately alive
                initialLayers.add(
                    SceneLayer(
                        name = "Title",
                        type = LayerType.TEXT,
                        trackIndex = 0,
                        startMs = 0,
                        endMs = durationMs.coerceAtMost(5000),
                        transform = Transform3D(posX = 0.5f, posY = 0.5f),
                        textStyle = TextStyleSpec(text = name.ifBlank { "X MOTION" }.uppercase(), fontSizeSp = 64f)
                    )
                )
            }
            val comp = XMotionComposition(
                id = UUID.randomUUID().toString(),
                name = name.trim().ifBlank { "Untitled Project" },
                projectType = projectType,
                width = (width - width % 2).coerceIn(240, 3840),
                height = (height - height % 2).coerceIn(240, 3840),
                fps = fps.coerceIn(24, 60),
                durationMs = durationMs.coerceIn(1000, 600_000),
                background = background,
                colorSpace = colorSpace,
                audioSampleRate = audioSampleRate,
                previewQuality = previewQuality,
                layers = initialLayers
            )
            val saved = repository.save(comp)
            openComposition(saved)
        }
    }

    fun openProjectById(id: String) {
        viewModelScope.launch {
            val loaded = repository.loadById(id)
            if (loaded != null) {
                openComposition(loaded)
            } else {
                _uiState.update { it.copy(statusBanner = "Could not load project.") }
            }
        }
    }

    fun openComposition(comp: XMotionComposition) {
        undoStack.clear()
        redoStack.clear()
        // Preload any nested precompositions referenced by this project
        val precompIds = comp.layers.mapNotNull { it.precompProjectId }.distinct()
        if (precompIds.isNotEmpty()) {
            viewModelScope.launch {
                for (pid in precompIds) {
                    repository.loadById(pid)?.let { precompCache[pid] = it }
                }
            }
        }
        _uiState.update {
            it.copy(
                activeComposition = comp,
                selectedLayerIds = comp.layers.firstOrNull()?.let { l -> setOf(l.id) } ?: emptySet(),
                playheadMs = 0f,
                isPlaying = false,
                canUndo = false,
                canRedo = false,
                saveStatus = "Saved",
                statusBanner = comp.xmlNotice,
                exportSettings = ExportSettings(
                    width = comp.width,
                    height = comp.height,
                    fps = comp.fps.coerceAtMost(60),
                    colorSpace = comp.colorSpace,
                    audioSampleRate = comp.audioSampleRate,
                    startMs = 0,
                    endMs = comp.durationMs,
                    outputFileName = comp.name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "xmotion-export" }
                ),
                exportResult = null,
                exportError = null
            )
        }
    }

    fun closeEditor() {
        val current = _uiState.value.activeComposition
        if (current != null) {
            viewModelScope.launch { saveWithThumbnail(current) }
        }
        exportJob?.cancel()
        _uiState.update {
            it.copy(
                activeComposition = null,
                isPlaying = false,
                isExporting = false,
                exportProgress = null,
                statusBanner = null
            )
        }
    }

    fun renameProject(id: String, newName: String) {
        viewModelScope.launch {
            repository.rename(id, newName)
            _uiState.update { state ->
                if (state.activeComposition?.id == id) {
                    state.copy(activeComposition = state.activeComposition.copy(name = newName.trim()))
                } else state
            }
        }
    }

    fun duplicateProject(id: String, asTemplate: Boolean = false) {
        viewModelScope.launch {
            repository.duplicate(id, asTemplate)
            _uiState.update { it.copy(statusBanner = if (asTemplate) "Saved to Templates" else "Project duplicated") }
        }
    }

    fun deleteProject(id: String) {
        viewModelScope.launch { repository.delete(id) }
    }

    fun manualSave(saveAsCopy: Boolean = false) {
        val comp = _uiState.value.activeComposition ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(saveStatus = "Saving…") }
            if (saveAsCopy) {
                val copy = comp.copy(
                    id = UUID.randomUUID().toString(),
                    name = "${comp.name} Copy",
                    createdAtMs = System.currentTimeMillis()
                )
                val saved = saveWithThumbnail(copy)
                openComposition(saved)
                _uiState.update { it.copy(statusBanner = "Saved copy: ${saved.name}") }
            } else {
                saveWithThumbnail(comp)
                _uiState.update { it.copy(saveStatus = "Saved", statusBanner = "Project saved") }
            }
        }
    }

    private suspend fun saveWithThumbnail(comp: XMotionComposition): XMotionComposition {
        val thumbPath = withContext(Dispatchers.Default) {
            runCatching {
                val aspect = comp.width.toFloat() / comp.height.coerceAtLeast(1).toFloat()
                val tw = 320
                val th = (tw / aspect).toInt().coerceIn(180, 560)
                val bmp = compositor.renderFrame(comp, _uiState.value.playheadMs, tw, th, showTransparencyChecker = false)
                val f = repository.thumbnailFileFor(comp.id)
                FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 82, it) }
                bmp.recycle()
                f.absolutePath
            }.getOrNull()
        }
        return repository.save(comp.copy(thumbnailPath = thumbPath ?: comp.thumbnailPath))
    }

    // ------------------------------------------------------------------ Non-Destructive Mutation + Undo/Redo

    fun mutateComposition(recordUndo: Boolean = true, transform: (XMotionComposition) -> XMotionComposition) {
        val current = _uiState.value.activeComposition ?: return
        val updated = transform(current)
        if (updated == current) return
        if (recordUndo) {
            undoStack.addLast(current)
            if (undoStack.size > 50) undoStack.removeFirst()
            redoStack.clear()
        }
        _uiState.update {
            it.copy(
                activeComposition = updated,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                saveStatus = "Unsaved"
            )
        }
        scheduleAutosave(updated)
    }

    fun undo() {
        val current = _uiState.value.activeComposition ?: return
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(current)
        _uiState.update {
            it.copy(
                activeComposition = prev,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                saveStatus = "Unsaved"
            )
        }
        scheduleAutosave(prev)
    }

    fun redo() {
        val current = _uiState.value.activeComposition ?: return
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(current)
        _uiState.update {
            it.copy(
                activeComposition = next,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                saveStatus = "Unsaved"
            )
        }
        scheduleAutosave(next)
    }

    private fun scheduleAutosave(comp: XMotionComposition) {
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch {
            delay(900L)
            saveWithThumbnail(comp)
            _uiState.update { it.copy(saveStatus = "Autosaved") }
        }
    }

    // ------------------------------------------------------------------ Playback & Selection

    fun setPlayhead(ms: Float) {
        val dur = (_uiState.value.activeComposition?.durationMs ?: 10_000).toFloat()
        _uiState.update { it.copy(playheadMs = ms.coerceIn(0f, dur)) }
    }

    fun togglePlay() = _uiState.update { it.copy(isPlaying = !it.isPlaying) }
    fun setPlaying(playing: Boolean) = _uiState.update { it.copy(isPlaying = playing) }
    fun jumpToStart() = _uiState.update { it.copy(playheadMs = 0f, isPlaying = false) }
    fun jumpToEnd() = _uiState.update {
        it.copy(playheadMs = (it.activeComposition?.durationMs ?: 0).toFloat(), isPlaying = false)
    }

    fun setBottomTab(tab: EditorBottomTab) = _uiState.update { it.copy(activeTab = tab) }
    fun setCanvasMode(mode: CanvasInteractionMode) = _uiState.update { it.copy(canvasMode = mode) }
    fun setTimelineZoom(zoom: Float) = _uiState.update { it.copy(timelineZoom = zoom.coerceIn(0.4f, 4.0f)) }
    fun toggleTimelineExpanded() = _uiState.update { it.copy(timelineExpanded = !it.timelineExpanded) }
    fun toggleSnapping() = _uiState.update { it.copy(snappingEnabled = !it.snappingEnabled) }
    fun setGraphProperty(prop: AnimatableProperty) = _uiState.update { it.copy(activeGraphProperty = prop) }
    fun clearBanner() = _uiState.update { it.copy(statusBanner = null) }

    fun selectLayer(layerId: String?, additive: Boolean = false) {
        _uiState.update { state ->
            val next = when {
                layerId == null -> emptySet()
                additive -> if (layerId in state.selectedLayerIds) state.selectedLayerIds - layerId else state.selectedLayerIds + layerId
                else -> setOf(layerId)
            }
            state.copy(selectedLayerIds = next)
        }
    }

    fun selectAllVisibleUnlocked() {
        val comp = _uiState.value.activeComposition ?: return
        val ids = comp.layers.filter { it.visible && !it.locked }.map { it.id }.toSet()
        _uiState.update { it.copy(selectedLayerIds = ids) }
    }

    fun selectLayersInRect(leftNorm: Float, topNorm: Float, rightNorm: Float, bottomNorm: Float) {
        val comp = _uiState.value.activeComposition ?: return
        val t = _uiState.value.playheadMs
        val ids = comp.layers.filter { layer ->
            layer.visible && !layer.locked && t >= layer.startMs && t <= layer.endMs &&
                KeyframeEvaluator.resolveWorldTransform(layer, comp.layers, t).let { wt ->
                    wt.posX in leftNorm..rightNorm && wt.posY in topNorm..bottomNorm
                }
        }.map { it.id }.toSet()
        _uiState.update { it.copy(selectedLayerIds = ids) }
    }

    // ------------------------------------------------------------------ Layer Operations

    fun addShapeLayer(kind: ShapeKind) {
        val comp = _uiState.value.activeComposition ?: return
        val start = _uiState.value.playheadMs.toInt().coerceIn(0, (comp.durationMs - 500).coerceAtLeast(0))
        val end = (start + 3000).coerceAtMost(comp.durationMs)
        val layer = SceneLayer(
            name = kind.label,
            type = if (kind == ShapeKind.BEZIER_PATH || kind == ShapeKind.FREEHAND) LayerType.VECTOR else LayerType.SHAPE,
            trackIndex = comp.layers.size,
            startMs = start,
            endMs = end,
            vectorStyle = VectorStyle(shapeKind = kind)
        )
        mutateComposition { it.copy(layers = it.layers + layer) }
        selectLayer(layer.id)
    }

    fun addTextLayer(text: String = "X MOTION") {
        val comp = _uiState.value.activeComposition ?: return
        val start = _uiState.value.playheadMs.toInt().coerceIn(0, (comp.durationMs - 500).coerceAtLeast(0))
        val layer = SceneLayer(
            name = text.take(18).ifBlank { "Text" },
            type = LayerType.TEXT,
            trackIndex = comp.layers.size,
            startMs = start,
            endMs = (start + 3500).coerceAtMost(comp.durationMs),
            textStyle = TextStyleSpec(text = text)
        )
        mutateComposition { it.copy(layers = it.layers + layer) }
        selectLayer(layer.id)
    }

    fun addParticleLayer(preset: ParticlePreset = ParticlePreset.SPARKS) {
        val comp = _uiState.value.activeComposition ?: return
        val start = _uiState.value.playheadMs.toInt().coerceIn(0, (comp.durationMs - 500).coerceAtLeast(0))
        val layer = SceneLayer(
            name = preset.label,
            type = LayerType.PARTICLE,
            trackIndex = comp.layers.size,
            startMs = start,
            endMs = (start + 5000).coerceAtMost(comp.durationMs),
            particle = ParticleSpec(preset = preset, is3D = preset == ParticlePreset.STARFIELD_3D)
        )
        mutateComposition { it.copy(layers = it.layers + layer) }
        selectLayer(layer.id)
    }

    fun addUtilityLayer(type: LayerType) {
        val comp = _uiState.value.activeComposition ?: return
        val start = _uiState.value.playheadMs.toInt().coerceIn(0, (comp.durationMs - 500).coerceAtLeast(0))
        val layer = SceneLayer(
            name = type.label,
            type = type,
            trackIndex = comp.layers.size,
            startMs = start,
            endMs = comp.durationMs
        )
        mutateComposition { c ->
            val cam = if (type == LayerType.CAMERA_3D) c.camera3D.copy(enabled = true) else c.camera3D
            c.copy(layers = c.layers + layer, camera3D = cam)
        }
        selectLayer(layer.id)
    }

    fun addMediaLayer(uri: Uri, isVideo: Boolean) {
        val comp = _uiState.value.activeComposition ?: return
        viewModelScope.launch {
            val start = _uiState.value.playheadMs.toInt().coerceIn(0, (comp.durationMs - 500).coerceAtLeast(0))
            val layer = buildMediaLayer(uri, isVideo, start, comp.durationMs)
            mutateComposition { c ->
                val newDur = maxOf(c.durationMs, layer.endMs)
                c.copy(durationMs = newDur, layers = c.layers + layer)
            }
            selectLayer(layer.id)
        }
    }

    fun addAudioLayer(uri: Uri, displayName: String = "Audio Track") {
        val comp = _uiState.value.activeComposition ?: return
        viewModelScope.launch {
            val (durMs, peaks) = AudioEngine.extractWaveformPeaks(getApplication(), uri, barCount = 72)
            val start = _uiState.value.playheadMs.toInt().coerceIn(0, (comp.durationMs - 500).coerceAtLeast(0))
            val layer = SceneLayer(
                name = displayName,
                type = LayerType.AUDIO,
                trackIndex = comp.layers.size,
                startMs = start,
                endMs = (start + durMs).coerceAtMost(maxOf(comp.durationMs, start + durMs)),
                audio = AudioClipSpec(sourceUri = uri.toString(), displayName = displayName, waveformPeaks = peaks)
            )
            mutateComposition { c ->
                c.copy(durationMs = maxOf(c.durationMs, layer.endMs), layers = c.layers + layer)
            }
            selectLayer(layer.id)
        }
    }

    /** Appends a Bézier anchor node directly on canvas in Pen mode (creating a vector layer if needed). */
    fun addPenPoint(normX: Float, normY: Float) {
        val comp = _uiState.value.activeComposition ?: return
        val active = _uiState.value.primarySelectedLayer?.takeIf { it.vectorStyle?.shapeKind == ShapeKind.BEZIER_PATH }
        if (active != null) {
            val vs = active.vectorStyle!!
            val lx = ((normX - active.transform.posX) / (vs.widthNorm * 0.5f).coerceAtLeast(0.05f)).coerceIn(-2.5f, 2.5f)
            val ly = ((normY - active.transform.posY) / (vs.heightNorm * 0.5f).coerceAtLeast(0.05f)).coerceIn(-2.5f, 2.5f)
            val prev = vs.customNodes.lastOrNull()
            val node = if (prev != null) {
                val dx = (lx - prev.x) * 0.25f
                val dy = (ly - prev.y) * 0.25f
                PathNode(x = lx, y = ly, inX = lx - dx, inY = ly - dy, outX = lx + dx, outY = ly + dy)
            } else {
                PathNode(x = lx, y = ly)
            }
            updateLayer(active.id) { it.copy(vectorStyle = vs.copy(customNodes = vs.customNodes + node)) }
        } else {
            val start = _uiState.value.playheadMs.toInt().coerceIn(0, (comp.durationMs - 500).coerceAtLeast(0))
            val lx = ((normX - 0.5f) / 0.45f).coerceIn(-1.5f, 1.5f)
            val ly = ((normY - 0.5f) / 0.45f).coerceIn(-1.5f, 1.5f)
            val layer = SceneLayer(
                name = "Pen Path",
                type = LayerType.VECTOR,
                trackIndex = comp.layers.size,
                startMs = start,
                endMs = (start + 4000).coerceAtMost(comp.durationMs),
                transform = Transform3D(posX = 0.5f, posY = 0.5f),
                vectorStyle = VectorStyle(
                    shapeKind = ShapeKind.BEZIER_PATH,
                    widthNorm = 0.9f,
                    heightNorm = 0.9f,
                    fillColor = 0x55EE8237L,
                    strokeColor = 0xFFEE8237L,
                    strokeWidthPx = 8f,
                    customNodes = listOf(PathNode(x = lx, y = ly))
                )
            )
            mutateComposition { it.copy(layers = it.layers + layer) }
            selectLayer(layer.id)
        }
    }

    /** Commits a freehand touch stroke drawn directly on the live preview into a Vector layer. */
    fun commitFreehandStroke(points: List<Pair<Float, Float>>) {
        val comp = _uiState.value.activeComposition ?: return
        if (points.size < 2) return
        val minX = points.minOf { it.first }; val maxX = points.maxOf { it.first }
        val minY = points.minOf { it.second }; val maxY = points.maxOf { it.second }
        val bw = (maxX - minX).coerceAtLeast(0.06f)
        val bh = (maxY - minY).coerceAtLeast(0.06f)
        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val nodes = points.map { (px, py) ->
            val nx = ((px - cx) / (bw * 0.5f)).coerceIn(-1.2f, 1.2f)
            val ny = ((py - cy) / (bh * 0.5f)).coerceIn(-1.2f, 1.2f)
            PathNode(x = nx, y = ny, inX = nx, inY = ny, outX = nx, outY = ny)
        }
        val start = _uiState.value.playheadMs.toInt().coerceIn(0, (comp.durationMs - 500).coerceAtLeast(0))
        val layer = SceneLayer(
            name = "Freehand Stroke",
            type = LayerType.VECTOR,
            trackIndex = comp.layers.size,
            startMs = start,
            endMs = (start + 4000).coerceAtMost(comp.durationMs),
            transform = Transform3D(posX = cx, posY = cy),
            vectorStyle = VectorStyle(
                shapeKind = ShapeKind.FREEHAND,
                widthNorm = bw,
                heightNorm = bh,
                fillColor = 0x00000000L,
                strokeColor = 0xFFEE8237L,
                strokeWidthPx = 10f,
                customNodes = nodes
            )
        )
        mutateComposition { it.copy(layers = it.layers + layer) }
        selectLayer(layer.id)
    }

    /** Copies a user-picked TTF/OTF font into app storage and applies it to a Text layer. */
    fun importCustomFont(layerId: String, uri: Uri) {
        viewModelScope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = java.io.File(getApplication<Application>().filesDir, "xmotion_fonts").apply { mkdirs() }
                    val file = java.io.File(dir, "font_${System.currentTimeMillis()}.ttf")
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
                        file.outputStream().use { output -> input.copyTo(output) }
                    }
                    if (file.isFile && file.length() > 0L) file.absolutePath else null
                }.getOrNull()
            }
            if (savedPath != null) {
                updateLayer(layerId) { l ->
                    l.copy(textStyle = (l.textStyle ?: TextStyleSpec()).copy(customFontPath = savedPath))
                }
                _uiState.update { it.copy(statusBanner = "Custom font applied") }
            } else {
                _uiState.update { it.copy(statusBanner = "Could not load selected font file.") }
            }
        }
    }

    /** Imports SVG vector shapes directly into the active composition. */
    fun importSvg(svgText: String) {
        val comp = _uiState.value.activeComposition ?: return
        viewModelScope.launch {
            runCatching {
                val added = withContext(Dispatchers.Default) {
                    AlightMotionXmlAdapter.parseSvgToLayers(svgText, comp.width, comp.height, comp.durationMs)
                }
                if (added.isEmpty()) error("No vector shapes found in SVG.")
                mutateComposition { c ->
                    val offset = c.layers.size
                    c.copy(layers = c.layers + added.mapIndexed { i, l -> l.copy(trackIndex = offset + i) })
                }
                _uiState.update { it.copy(statusBanner = "Imported ${added.size} SVG vector layer(s)") }
            }.onFailure { e ->
                _uiState.update { it.copy(statusBanner = e.localizedMessage ?: "Invalid SVG file.") }
            }
        }
    }

    /** Packages selected layers into a nested Room-backed Precomposition layer. */
    fun createPrecompFromSelected() {
        val comp = _uiState.value.activeComposition ?: return
        val ids = _uiState.value.selectedLayerIds
        if (ids.isEmpty()) {
            _uiState.update { it.copy(statusBanner = "Select 1+ layers to precompose.") }
            return
        }
        viewModelScope.launch {
            val chosen = comp.layers.filter { it.id in ids }
            val precomp = XMotionComposition(
                id = UUID.randomUUID().toString(),
                name = "${comp.name} Precomp",
                projectType = comp.projectType,
                width = comp.width,
                height = comp.height,
                fps = comp.fps,
                durationMs = comp.durationMs,
                isTemplate = true,
                layers = chosen.mapIndexed { i, l -> l.copy(trackIndex = i) }
            )
            repository.save(precomp)
            precompCache[precomp.id] = precomp
            val preLayer = SceneLayer(
                name = "Precomp (${chosen.size})",
                type = LayerType.PRECOMP,
                trackIndex = comp.layers.size,
                startMs = chosen.minOf { it.startMs },
                endMs = chosen.maxOf { it.endMs },
                precompProjectId = precomp.id
            )
            mutateComposition { c ->
                val remaining = c.layers.filterNot { it.id in ids }
                c.copy(layers = (remaining + preLayer).mapIndexed { i, l -> l.copy(trackIndex = i) })
            }
            selectLayer(preLayer.id)
            _uiState.update { it.copy(statusBanner = "Created nested precomposition") }
        }
    }

    /** Enqueues the current composition for WorkManager foreground background rendering. */
    fun enqueueBackgroundExport() {
        val comp = _uiState.value.activeComposition ?: return
        val settings = _uiState.value.exportSettings
        viewModelScope.launch {
            saveWithThumbnail(comp)
            MotionExportWorker.enqueue(getApplication(), comp.id, settings)
            _uiState.update { it.copy(statusBanner = "Background render queued — check notifications for progress.") }
        }
    }

    private suspend fun buildMediaLayer(uri: Uri, isVideo: Boolean, startMs: Int, compDurationMs: Int): SceneLayer =
        withContext(Dispatchers.IO) {
            if (isVideo) {
                val mmr = MediaMetadataRetriever()
                val dur = try {
                    mmr.setDataSource(getApplication<Application>(), uri)
                    mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 5000L
                } catch (_: Exception) {
                    5000L
                } finally {
                    runCatching { mmr.release() }
                }
                SceneLayer(
                    name = "Video Clip",
                    type = LayerType.VIDEO,
                    startMs = startMs,
                    endMs = (startMs + dur.toInt()).coerceAtLeast(startMs + 500),
                    video = VideoClipSpec(sourceUri = uri.toString(), sourceDurationMs = dur)
                )
            } else {
                SceneLayer(
                    name = "Image Layer",
                    type = LayerType.IMAGE,
                    startMs = startMs,
                    endMs = (startMs + 4000).coerceAtMost(compDurationMs.coerceAtLeast(startMs + 1000)),
                    imageUri = uri.toString()
                )
            }
        }

    fun updateLayer(layerId: String, recordUndo: Boolean = true, updater: (SceneLayer) -> SceneLayer) {
        mutateComposition(recordUndo = recordUndo) { comp ->
            comp.copy(layers = comp.layers.map { if (it.id == layerId) updater(it) else it })
        }
    }

    fun transformSelectedLayers(deltaNormX: Float, deltaNormY: Float, zoomFactor: Float, rotDeltaDeg: Float) {
        val ids = _uiState.value.selectedLayerIds
        if (ids.isEmpty()) return
        val snap = _uiState.value.snappingEnabled
        mutateComposition(recordUndo = false) { comp ->
            comp.copy(
                layers = comp.layers.map { layer ->
                    if (layer.id !in ids || layer.locked) layer
                    else {
                        var nx = layer.transform.posX + deltaNormX
                        var ny = layer.transform.posY + deltaNormY
                        if (snap) {
                            if (abs(nx - 0.5f) < 0.015f) nx = 0.5f
                            if (abs(ny - 0.5f) < 0.015f) ny = 0.5f
                        }
                        layer.copy(
                            transform = layer.transform.copy(
                                posX = nx.coerceIn(-0.5f, 1.5f),
                                posY = ny.coerceIn(-0.5f, 1.5f),
                                scaleX = (layer.transform.scaleX * zoomFactor).coerceIn(0.1f, 8f),
                                scaleY = (layer.transform.scaleY * zoomFactor).coerceIn(0.1f, 8f),
                                rotZ = layer.transform.rotZ + rotDeltaDeg
                            )
                        )
                    }
                }
            )
        }
    }

    fun splitSelectedLayerAtPlayhead() {
        val layer = _uiState.value.primarySelectedLayer ?: return
        val cut = _uiState.value.playheadMs.toInt()
        if (cut <= layer.startMs + 100 || cut >= layer.endMs - 100) {
            _uiState.update { it.copy(statusBanner = "Move playhead inside the layer to split.") }
            return
        }
        val firstHalf = layer.copy(endMs = cut)
        val delta = cut - layer.startMs
        val secondHalf = layer.copy(
            id = UUID.randomUUID().toString(),
            name = "${layer.name} (2)",
            startMs = cut,
            video = layer.video?.copy(trimStartMs = layer.video.trimStartMs + (delta * layer.video.speed).toLong()),
            audio = layer.audio?.copy(trimStartMs = layer.audio.trimStartMs + delta.toLong())
        )
        mutateComposition { comp ->
            comp.copy(layers = comp.layers.flatMap { if (it.id == layer.id) listOf(firstHalf, secondHalf) else listOf(it) })
        }
        selectLayer(secondHalf.id)
    }

    fun duplicateSelectedLayers() {
        val comp = _uiState.value.activeComposition ?: return
        val ids = _uiState.value.selectedLayerIds
        if (ids.isEmpty()) return
        val clones = comp.layers.filter { it.id in ids }.mapIndexed { idx, l ->
            l.copy(
                id = UUID.randomUUID().toString(),
                name = "${l.name} Copy",
                trackIndex = comp.layers.size + idx,
                transform = l.transform.copy(posX = (l.transform.posX + 0.04f).coerceAtMost(0.95f), posY = (l.transform.posY + 0.04f).coerceAtMost(0.95f))
            )
        }
        mutateComposition { it.copy(layers = it.layers + clones) }
        _uiState.update { it.copy(selectedLayerIds = clones.map { c -> c.id }.toSet()) }
    }

    fun deleteSelectedLayers() {
        val ids = _uiState.value.selectedLayerIds
        if (ids.isEmpty()) return
        mutateComposition { comp ->
            comp.copy(layers = comp.layers.filterNot { it.id in ids }.mapIndexed { i, l -> l.copy(trackIndex = i) })
        }
        selectLayer(null)
    }

    fun groupSelectedLayers() {
        val ids = _uiState.value.selectedLayerIds
        if (ids.size < 2) {
            _uiState.update { it.copy(statusBanner = "Select 2+ layers to group.") }
            return
        }
        val comp = _uiState.value.activeComposition ?: return
        val nullId = UUID.randomUUID().toString()
        val groupNull = SceneLayer(
            id = nullId,
            name = "Group Null",
            type = LayerType.NULL_CONTROL,
            trackIndex = comp.layers.size,
            startMs = 0,
            endMs = comp.durationMs
        )
        mutateComposition { c ->
            val updated = c.layers.map { if (it.id in ids) it.copy(parentId = nullId, groupId = nullId) else it }
            c.copy(layers = updated + groupNull)
        }
        selectLayer(nullId)
    }

    fun alignSelected(mode: String) {
        val ids = _uiState.value.selectedLayerIds
        if (ids.isEmpty()) return
        mutateComposition { comp ->
            comp.copy(layers = comp.layers.map { l ->
                if (l.id !in ids) l else when (mode) {
                    "center_h" -> l.copy(transform = l.transform.copy(posX = 0.5f))
                    "center_v" -> l.copy(transform = l.transform.copy(posY = 0.5f))
                    "left" -> l.copy(transform = l.transform.copy(posX = 0.2f))
                    "right" -> l.copy(transform = l.transform.copy(posX = 0.8f))
                    "top" -> l.copy(transform = l.transform.copy(posY = 0.2f))
                    "bottom" -> l.copy(transform = l.transform.copy(posY = 0.8f))
                    else -> l
                }
            })
        }
    }

    fun copySelectedLayers() {
        val comp = _uiState.value.activeComposition ?: return
        val copied = comp.layers.filter { it.id in _uiState.value.selectedLayerIds }
        _uiState.update { it.copy(clipboardLayers = copied, statusBanner = "Copied ${copied.size} layer(s)") }
    }

    fun pasteLayers() {
        val clip = _uiState.value.clipboardLayers
        val comp = _uiState.value.activeComposition ?: return
        if (clip.isEmpty()) return
        val pasted = clip.mapIndexed { idx, l ->
            l.copy(id = UUID.randomUUID().toString(), name = "${l.name} Paste", trackIndex = comp.layers.size + idx)
        }
        mutateComposition { it.copy(layers = it.layers + pasted) }
        _uiState.update { it.copy(selectedLayerIds = pasted.map { p -> p.id }.toSet()) }
    }

    fun moveLayerOrder(layerId: String, delta: Int) {
        mutateComposition { comp ->
            val sorted = comp.layers.sortedBy { it.trackIndex }.toMutableList()
            val idx = sorted.indexOfFirst { it.id == layerId }
            val target = (idx + delta).coerceIn(0, sorted.lastIndex)
            if (idx >= 0 && idx != target) {
                val item = sorted.removeAt(idx)
                sorted.add(target, item)
                comp.copy(layers = sorted.mapIndexed { i, l -> l.copy(trackIndex = i) })
            } else comp
        }
    }

    // ------------------------------------------------------------------ Keyframes & Effects

    fun addOrUpdateKeyframe(layerId: String, prop: AnimatableProperty, value: Float, easing: EasingCurve = EasingCurve.EaseInOut) {
        val timeMs = _uiState.value.playheadMs.toInt()
        updateLayer(layerId) { layer ->
            val next = KeyframeEvaluator.upsertKeyframe(
                layer.keyframes,
                PropertyKeyframe(property = prop, timeMs = timeMs, value = value, easing = easing)
            )
            layer.copy(keyframes = next)
        }
    }

    fun updateKeyframeEasing(layerId: String, kfId: String, easing: EasingCurve) {
        updateLayer(layerId) { layer ->
            layer.copy(keyframes = layer.keyframes.map { if (it.id == kfId) it.copy(easing = easing) else it })
        }
    }

    fun deleteKeyframe(layerId: String, kfId: String) {
        updateLayer(layerId) { layer -> layer.copy(keyframes = layer.keyframes.filterNot { it.id == kfId }) }
    }

    fun applyAnimationPreset(layerId: String, presetId: String) {
        updateLayer(layerId) { layer -> layer.copy(keyframes = KeyframeEvaluator.applyAnimationPreset(layer, presetId)) }
    }

    fun copyKeyframesFromSelected() {
        val layer = _uiState.value.primarySelectedLayer ?: return
        _uiState.update { it.copy(clipboardKeyframes = layer.keyframes, statusBanner = "Copied ${layer.keyframes.size} keyframe(s)") }
    }

    fun pasteKeyframesToSelected() {
        val layer = _uiState.value.primarySelectedLayer ?: return
        val copied = _uiState.value.clipboardKeyframes
        if (copied.isEmpty()) return
        val offset = _uiState.value.playheadMs.toInt() - (copied.minOfOrNull { it.timeMs } ?: 0)
        updateLayer(layer.id) { l ->
            var kfs = l.keyframes
            for (k in copied) {
                kfs = KeyframeEvaluator.upsertKeyframe(kfs, k.copy(id = UUID.randomUUID().toString(), timeMs = (k.timeMs + offset).coerceAtLeast(0)))
            }
            l.copy(keyframes = kfs)
        }
    }

    fun addEffectToSelected(effectId: String) {
        val layer = _uiState.value.primarySelectedLayer ?: return
        val def = EffectRegistry.find(effectId) ?: return
        updateLayer(layer.id) { it.copy(effects = it.effects + def.createInstance()) }
    }

    fun updateEffect(layerId: String, effectInstanceId: String, updater: (EffectInstance) -> EffectInstance) {
        updateLayer(layerId, recordUndo = false) { layer ->
            layer.copy(effects = layer.effects.map { if (it.id == effectInstanceId) updater(it) else it })
        }
    }

    fun removeEffect(layerId: String, effectInstanceId: String) {
        updateLayer(layerId) { layer -> layer.copy(effects = layer.effects.filterNot { it.id == effectInstanceId }) }
    }

    fun moveEffect(layerId: String, effectInstanceId: String, delta: Int) {
        updateLayer(layerId) { layer ->
            val list = layer.effects.toMutableList()
            val idx = list.indexOfFirst { it.id == effectInstanceId }
            val target = (idx + delta).coerceIn(0, list.lastIndex)
            if (idx >= 0 && idx != target) {
                val item = list.removeAt(idx)
                list.add(target, item)
            }
            layer.copy(effects = list)
        }
    }

    // ------------------------------------------------------------------ Node Graph

    fun ensureDefaultNodeGraph() {
        mutateComposition { comp ->
            if (comp.nodeGraph.nodes.isNotEmpty()) {
                comp.copy(nodeGraph = comp.nodeGraph.copy(enabled = !comp.nodeGraph.enabled))
            } else {
                val inNode = GraphNode(kind = NodeKind.MEDIA_INPUT, title = "Scene Input", x = 40f, y = 110f, linkedLayerId = comp.layers.firstOrNull()?.id)
                val fxNode = GraphNode(kind = NodeKind.GLOW, title = "Glow", x = 230f, y = 110f, params = mapOf("intensity" to 1.2f, "radius" to 10f, "threshold" to 0.4f))
                val outNode = GraphNode(kind = NodeKind.OUTPUT, title = "Output", x = 420f, y = 110f)
                comp.copy(
                    nodeGraph = NodeGraphSpec(
                        enabled = true,
                        nodes = listOf(inNode, fxNode, outNode),
                        connections = listOf(
                            GraphConnection(fromNodeId = inNode.id, toNodeId = fxNode.id),
                            GraphConnection(fromNodeId = fxNode.id, toNodeId = outNode.id)
                        )
                    )
                )
            }
        }
    }

    fun addGraphNode(kind: NodeKind) {
        mutateComposition { comp ->
            val cur = comp.nodeGraph
            val node = GraphNode(kind = kind, title = kind.label, x = 140f + (cur.nodes.size * 30f), y = 90f + (cur.nodes.size % 3) * 70f)
            comp.copy(nodeGraph = cur.copy(enabled = true, nodes = cur.nodes + node))
        }
    }

    fun connectNodes(fromId: String, toId: String) {
        if (fromId == toId) return
        mutateComposition { comp ->
            val cur = comp.nodeGraph
            val exists = cur.connections.any { it.fromNodeId == fromId && it.toNodeId == toId }
            if (exists) comp else comp.copy(nodeGraph = cur.copy(connections = cur.connections + GraphConnection(fromNodeId = fromId, toNodeId = toId)))
        }
    }

    // ------------------------------------------------------------------ XML & Native Project Import

    fun importAlightMotionXml(xmlText: String, fallbackName: String) {
        viewModelScope.launch {
            runCatching {
                val report = withContext(Dispatchers.Default) { AlightMotionXmlAdapter.parseXml(xmlText, fallbackName) }
                val saved = repository.save(report.composition)
                openComposition(saved)
            }.onFailure { e ->
                _uiState.update { it.copy(statusBanner = e.localizedMessage ?: "Invalid XML file.") }
            }
        }
    }

    fun importNativeProjectJson(jsonText: String) {
        viewModelScope.launch {
            runCatching {
                val imported = repository.importProjectJson(jsonText)
                val saved = repository.save(imported)
                openComposition(saved)
                _uiState.update { it.copy(statusBanner = "Imported native project: ${saved.name}") }
            }.onFailure { e ->
                _uiState.update { it.copy(statusBanner = "Could not import project JSON: ${e.localizedMessage}") }
            }
        }
    }

    // ------------------------------------------------------------------ Export Pipeline

    fun updateExportSettings(updater: (ExportSettings) -> ExportSettings) {
        _uiState.update { it.copy(exportSettings = updater(it.exportSettings)) }
    }

    fun startExport() {
        val comp = _uiState.value.activeComposition ?: return
        if (_uiState.value.isExporting) return
        val settings = _uiState.value.exportSettings
        _uiState.update { it.copy(isPlaying = false, isExporting = true, exportProgress = ExportProgress(0, 1, 0, 0, "Preparing encoder…"), exportResult = null, exportError = null) }
        exportJob = viewModelScope.launch {
            runCatching {
                MotionExportEngine.exportComposition(
                    context = getApplication(),
                    composition = comp,
                    settings = settings,
                    onProgress = { prog -> _uiState.update { it.copy(exportProgress = prog) } }
                )
            }.onSuccess { result ->
                _uiState.update { it.copy(isExporting = false, exportResult = result, exportProgress = null) }
            }.onFailure { e ->
                _uiState.update { it.copy(isExporting = false, exportProgress = null, exportError = e.localizedMessage ?: "Export cancelled or failed.") }
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
        exportJob = null
        _uiState.update { it.copy(isExporting = false, exportProgress = null, exportError = "Export cancelled.") }
    }
}
