package com.xstudio.app.xmotion.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlendMode
import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import com.xstudio.app.xmotion.model.AnimatableProperty
import com.xstudio.app.xmotion.model.BackgroundMode
import com.xstudio.app.xmotion.model.BlendModeType
import com.xstudio.app.xmotion.model.BooleanOp
import com.xstudio.app.xmotion.model.LayerType
import com.xstudio.app.xmotion.model.MaskKind
import com.xstudio.app.xmotion.model.NodeGraphSpec
import com.xstudio.app.xmotion.model.NodeKind
import com.xstudio.app.xmotion.model.ParticlePreset
import com.xstudio.app.xmotion.model.SceneLayer
import com.xstudio.app.xmotion.model.ShapeKind
import com.xstudio.app.xmotion.model.TextAlignMode
import com.xstudio.app.xmotion.model.TextAnimatorMode
import com.xstudio.app.xmotion.model.XMotionComposition
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Unified WYSIWYG Scene Compositor for X Motion.
 * Renders the exact same composition graph for both adaptive-resolution live preview
 * and full-resolution MediaCodec MP4 / PNG export.
 *
 * Includes:
 * - Bounded LRU caches for decoded images & video frames (never loads whole video into memory)
 * - 3D perspective camera projection + directional/ambient lighting
 * - Vector shapes, Bezier paths, trim paths, repeaters, gradients, strokes, extrusions
 * - Typography engine with character/word/line/typewriter/wave animators, glow, shadow, stroke
 * - Deterministic 2D & 3D particle emitter simulation
 * - Per-layer masks, blend modes, adjustment layers, and executable Node Graph evaluation
 * - Accurate canvas hit-testing for direct manipulation
 */
class SceneCompositor(
    context: Context,
    private val precompLoader: ((String) -> XMotionComposition?)? = null
) {
    private val appContext = context.applicationContext

    // Bounded memory caches (max 24 MB images, 18 MB decoded video frames)
    private val imageCache = object : LruCache<String, Bitmap>(24 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.allocationByteCount / 1024).coerceAtLeast(1)
    }
    private val videoFrameCache = object : LruCache<String, Bitmap>(18 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    fun clearCaches() {
        imageCache.evictAll()
        videoFrameCache.evictAll()
    }

    /** Renders the composition at [timeMs] into a new ARGB_8888 Bitmap of size [outWidth] x [outHeight]. */
    fun renderFrame(
        composition: XMotionComposition,
        timeMs: Float,
        outWidth: Int,
        outHeight: Int,
        showTransparencyChecker: Boolean = false,
        depth: Int = 0
    ): Bitmap {
        val w = outWidth.coerceAtLeast(16)
        val h = outHeight.coerceAtLeast(16)
        val output = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)

        // 1. Background
        drawBackground(canvas, composition, w, h, showTransparencyChecker)

        // Compute audio-reactive envelope at timeMs from active audio layers
        val audioEnergy = computeAudioEnergy(composition.layers, timeMs)

        // 2. Visible layers ordered by trackIndex (and z-depth if 3D camera active)
        val hasSolo = composition.layers.any { it.solo && it.visible }
        val activeLayers = composition.layers
            .filter { layer ->
                layer.visible &&
                    (!hasSolo || layer.solo || layer.type == LayerType.CAMERA_3D) &&
                    timeMs >= layer.startMs && timeMs <= layer.endMs
            }
            .sortedWith(compareBy<SceneLayer> { it.trackIndex }.thenByDescending { it.transform.posZ })

        val layerBuffers = HashMap<String, Bitmap>()

        for (layer in activeLayers) {
            when (layer.type) {
                LayerType.NULL_CONTROL, LayerType.AUDIO, LayerType.CAMERA_3D -> continue
                LayerType.ADJUSTMENT -> {
                    if (layer.effects.any { it.enabled }) {
                        val processed = EffectProcessor.applyEffectStack(output, layer.effects, layer.keyframes, timeMs)
                        if (processed !== output) {
                            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                            canvas.drawBitmap(processed, 0f, 0f, null)
                            processed.recycle()
                        }
                    }
                    continue
                }
                else -> Unit
            }

            var world = KeyframeEvaluator.resolveWorldTransform(layer, composition.layers, timeMs)
            // Apply audio-reactive modulation if any audio layer targets this layer
            audioEnergy[layer.id]?.let { (prop, delta) ->
                world = when (prop) {
                    AnimatableProperty.SCALE_X, AnimatableProperty.SCALE_Y ->
                        world.copy(scaleX = world.scaleX + delta, scaleY = world.scaleY + delta)
                    AnimatableProperty.POS_Y -> world.copy(posY = world.posY - delta * 0.12f)
                    AnimatableProperty.ROT_Z -> world.copy(rotZ = world.rotZ + delta * 24f)
                    AnimatableProperty.OPACITY -> world.copy(opacity = (world.opacity + delta).coerceIn(0f, 1f))
                    else -> world
                }
            }

            if (world.opacity <= 0.002f) continue

            val layerBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val lCanvas = Canvas(layerBmp)

            // Apply 2D + 3D perspective camera transform
            val matrix = buildLayerMatrix(world, composition, w, h)
            lCanvas.save()
            lCanvas.concat(matrix)

            when (layer.type) {
                LayerType.SHAPE, LayerType.VECTOR -> drawVectorLayer(lCanvas, layer, w, h, timeMs)
                LayerType.TEXT -> drawTextLayer(lCanvas, layer, w, h, timeMs)
                LayerType.IMAGE -> drawImageLayer(lCanvas, layer, w, h)
                LayerType.VIDEO -> drawVideoLayer(lCanvas, layer, w, h, timeMs)
                LayerType.PARTICLE -> drawParticleLayer(lCanvas, layer, w, h, timeMs)
                LayerType.PRECOMP -> {
                    val nested = if (depth < 3) layer.precompProjectId?.let { precompLoader?.invoke(it) } else null
                    if (nested != null) {
                        val nestedT = (timeMs - layer.startMs).coerceAtLeast(0f) % nested.durationMs.coerceAtLeast(1)
                        val nestedBmp = renderFrame(nested, nestedT, w, h, showTransparencyChecker = false, depth = depth + 1)
                        lCanvas.drawBitmap(nestedBmp, null, RectF(-w * 0.5f, -h * 0.5f, w * 0.5f, h * 0.5f), Paint(Paint.FILTER_BITMAP_FLAG))
                        nestedBmp.recycle()
                    } else {
                        drawVectorLayer(lCanvas, layer, w, h, timeMs)
                    }
                }
                else -> Unit
            }
            lCanvas.restore()

            // Apply per-layer Mask
            var finalLayer = applyLayerMask(layerBmp, layer, w, h)
            if (finalLayer !== layerBmp) layerBmp.recycle()

            // Apply per-layer Effects Stack
            if (layer.effects.any { it.enabled }) {
                val fxOut = EffectProcessor.applyEffectStack(finalLayer, layer.effects, layer.keyframes, timeMs)
                if (fxOut !== finalLayer) {
                    finalLayer.recycle()
                    finalLayer = fxOut
                }
            }

            // Apply 3D directional lighting shading when 3D camera is enabled
            if (composition.camera3D.enabled && (abs(world.rotX) > 1f || abs(world.rotY) > 1f)) {
                applyDirectionalShading(finalLayer, world.rotX, world.rotY, composition)
            }

            if (composition.nodeGraph.enabled) {
                layerBuffers[layer.id] = finalLayer
            } else {
                val compPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                    alpha = (world.opacity * 255f).roundToInt().coerceIn(0, 255)
                    applyBlendMode(this, layer.blendMode)
                }
                canvas.drawBitmap(finalLayer, 0f, 0f, compPaint)
                finalLayer.recycle()
            }
        }

        // 3. Node-Based Compositing Graph execution when enabled
        if (composition.nodeGraph.enabled && composition.nodeGraph.nodes.isNotEmpty()) {
            val nodeResult = evaluateNodeGraph(composition.nodeGraph, layerBuffers, output, w, h, timeMs)
            layerBuffers.values.forEach { if (it !== nodeResult && !it.isRecycled) it.recycle() }
            if (nodeResult != null && nodeResult !== output) {
                canvas.drawBitmap(nodeResult, 0f, 0f, null)
                nodeResult.recycle()
            }
        }

        return output
    }

    /** Hit-tests normalized canvas coordinates (0..1, 0..1) from topmost visible unlocked layer downward. */
    fun hitTestLayer(
        composition: XMotionComposition,
        normX: Float,
        normY: Float,
        timeMs: Float
    ): SceneLayer? {
        val candidates = composition.layers
            .filter { it.visible && !it.locked && timeMs >= it.startMs && timeMs <= it.endMs }
            .filter { it.type != LayerType.AUDIO && it.type != LayerType.ADJUSTMENT && it.type != LayerType.CAMERA_3D }
            .sortedByDescending { it.trackIndex }

        for (layer in candidates) {
            val wt = KeyframeEvaluator.resolveWorldTransform(layer, composition.layers, timeMs)
            val halfW = ((layer.vectorStyle?.widthNorm ?: 0.36f) * abs(wt.scaleX) * 0.5f).coerceAtLeast(0.08f)
            val halfH = ((layer.vectorStyle?.heightNorm ?: 0.22f) * abs(wt.scaleY) * 0.5f).coerceAtLeast(0.06f)
            // Inverse rotate point around layer center
            val dx = normX - wt.posX
            val dy = normY - wt.posY
            val rad = Math.toRadians(-wt.rotZ.toDouble())
            val lx = (dx * cos(rad) - dy * sin(rad)).toFloat()
            val ly = (dx * sin(rad) + dy * cos(rad)).toFloat()
            if (abs(lx) <= halfW && abs(ly) <= halfH) {
                return layer
            }
        }
        return null
    }

    /** Returns normalized bounding box (left, top, right, bottom) for selection overlay handles. */
    fun layerBoundsNorm(layer: SceneLayer, allLayers: List<SceneLayer>, timeMs: Float): RectF {
        val wt = KeyframeEvaluator.resolveWorldTransform(layer, allLayers, timeMs)
        val halfW = ((layer.vectorStyle?.widthNorm ?: 0.38f) * abs(wt.scaleX) * 0.5f).coerceAtLeast(0.07f)
        val halfH = ((layer.vectorStyle?.heightNorm ?: 0.20f) * abs(wt.scaleY) * 0.5f).coerceAtLeast(0.06f)
        return RectF(wt.posX - halfW, wt.posY - halfH, wt.posX + halfW, wt.posY + halfH)
    }

    // ------------------------------------------------------------------ Background & 3D Transform

    private fun drawBackground(canvas: Canvas, comp: XMotionComposition, w: Int, h: Int, checker: Boolean) {
        when (comp.background.mode) {
            BackgroundMode.BLACK -> canvas.drawColor(Color.BLACK)
            BackgroundMode.WHITE -> canvas.drawColor(Color.WHITE)
            BackgroundMode.TRANSPARENT -> {
                if (checker) {
                    val cell = (min(w, h) / 24).coerceAtLeast(12)
                    val pLight = Paint().apply { color = 0xFF282828.toInt() }
                    val pDark = Paint().apply { color = 0xFF181818.toInt() }
                    var y = 0
                    while (y < h) {
                        var x = 0
                        while (x < w) {
                            val isEven = ((x / cell) + (y / cell)) % 2 == 0
                            canvas.drawRect(x.toFloat(), y.toFloat(), (x + cell).toFloat(), (y + cell).toFloat(), if (isEven) pLight else pDark)
                            x += cell
                        }
                        y += cell
                    }
                } else {
                    canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                }
            }
            BackgroundMode.CUSTOM_COLOR -> canvas.drawColor(comp.background.primaryColor.toInt())
            BackgroundMode.GRADIENT -> {
                val rad = Math.toRadians(comp.background.gradientAngleDeg.toDouble())
                val dx = (cos(rad) * w * 0.5f).toFloat()
                val dy = (sin(rad) * h * 0.5f).toFloat()
                val paint = Paint().apply {
                    shader = LinearGradient(
                        w * 0.5f - dx, h * 0.5f - dy,
                        w * 0.5f + dx, h * 0.5f + dy,
                        comp.background.primaryColor.toInt(),
                        comp.background.secondaryColor.toInt(),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            }
            BackgroundMode.IMAGE -> {
                canvas.drawColor(Color.BLACK)
                val uriStr = comp.background.imageUri
                if (!uriStr.isNullOrBlank()) {
                    loadImageCached(uriStr, max(w, h))?.let { bmp ->
                        val dst = RectF(0f, 0f, w.toFloat(), h.toFloat())
                        canvas.drawBitmap(bmp, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
                    }
                }
            }
        }
    }

    private fun buildLayerMatrix(
        wt: KeyframeEvaluator.EvaluatedTransform,
        comp: XMotionComposition,
        w: Int,
        h: Int
    ): Matrix {
        val m = Matrix()
        val px = wt.posX * w
        val py = wt.posY * h
        val ax = wt.anchorX * w
        val ay = wt.anchorY * h

        val use3D = comp.camera3D.enabled || abs(wt.rotX) > 0.05f || abs(wt.rotY) > 0.05f || abs(wt.posZ) > 0.5f
        if (use3D) {
            val cam = Camera()
            cam.save()
            val camZ = -(wt.perspective.coerceIn(3f, 24f) + (60f - comp.camera3D.fovDeg) * 0.08f)
            cam.setLocation(0f, 0f, camZ)
            val totalZ = wt.posZ + (if (comp.camera3D.enabled) comp.camera3D.posZ + 600f else 0f)
            cam.translate(0f, 0f, -totalZ)
            cam.rotateX(wt.rotX + if (comp.camera3D.enabled) comp.camera3D.rotX else 0f)
            cam.rotateY(wt.rotY + if (comp.camera3D.enabled) comp.camera3D.rotY else 0f)
            cam.rotateZ(-(wt.rotZ + if (comp.camera3D.enabled) comp.camera3D.rotZ else 0f))
            cam.getMatrix(m)
            cam.restore()
            m.preTranslate(-ax, -ay)
            m.preScale(wt.scaleX * (if (wt.flipH) -1f else 1f), wt.scaleY * (if (wt.flipV) -1f else 1f))
            if (abs(wt.skewX) > 0.001f || abs(wt.skewY) > 0.001f) m.preSkew(wt.skewX, wt.skewY)
            m.postTranslate(px + if (comp.camera3D.enabled) comp.camera3D.posX else 0f, py + if (comp.camera3D.enabled) comp.camera3D.posY else 0f)
        } else {
            m.postTranslate(-ax, -ay)
            m.postScale(wt.scaleX * (if (wt.flipH) -1f else 1f), wt.scaleY * (if (wt.flipV) -1f else 1f))
            if (abs(wt.skewX) > 0.001f || abs(wt.skewY) > 0.001f) m.postSkew(wt.skewX, wt.skewY)
            m.postRotate(wt.rotZ)
            m.postTranslate(px, py)
        }
        return m
    }

    private fun applyDirectionalShading(bmp: Bitmap, rotX: Float, rotY: Float, comp: XMotionComposition) {
        val lightRad = Math.toRadians(comp.camera3D.directionalLightAngleDeg.toDouble())
        val nx = sin(Math.toRadians(rotY.toDouble())).toFloat()
        val ny = sin(Math.toRadians(rotX.toDouble())).toFloat()
        val dot = (nx * cos(lightRad).toFloat() + ny * sin(lightRad).toFloat()).coerceIn(-1f, 1f)
        val shade = (comp.camera3D.ambientLight + dot * comp.camera3D.directionalLightIntensity).coerceIn(0.35f, 1.35f)
        if (abs(shade - 1f) < 0.03f) return
        val canvas = Canvas(bmp)
        val paint = Paint().apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            color = if (shade < 1f) Color.argb(((1f - shade) * 160f).roundToInt().coerceIn(0, 180), 0, 0, 0)
            else Color.argb(((shade - 1f) * 120f).roundToInt().coerceIn(0, 140), 255, 255, 255)
        }
        canvas.drawRect(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat(), paint)
    }

    // ------------------------------------------------------------------ Layer Renderers

    private fun drawVectorLayer(canvas: Canvas, layer: SceneLayer, w: Int, h: Int, timeMs: Float) {
        val style = layer.vectorStyle ?: return
        val sw = style.widthNorm * w
        val sh = style.heightNorm * h
        val halfW = sw * 0.5f
        val halfH = sh * 0.5f
        val corner = KeyframeEvaluator.evaluateProperty(layer.keyframes, AnimatableProperty.CORNER_RADIUS, style.cornerRadiusPx, timeMs) * (w / 1080f)
        val strokeW = KeyframeEvaluator.evaluateProperty(layer.keyframes, AnimatableProperty.STROKE_WIDTH, style.strokeWidthPx, timeMs) * (w / 1080f)
        val trimStart = KeyframeEvaluator.evaluateProperty(layer.keyframes, AnimatableProperty.TRIM_START, style.trimStart, timeMs).coerceIn(0f, 1f)
        val trimEnd = KeyframeEvaluator.evaluateProperty(layer.keyframes, AnimatableProperty.TRIM_END, style.trimEnd, timeMs).coerceIn(0f, 1f)
        val trimOff = KeyframeEvaluator.evaluateProperty(layer.keyframes, AnimatableProperty.TRIM_OFFSET, style.trimOffset, timeMs)

        val basePath = buildShapePath(style.shapeKind, halfW, halfH, corner, style.polygonSides, style.starInnerRatio, style.customNodes)

        // Real boolean path operations (Union / Subtract / Intersect / Exclude) against offset secondary geometry
        if (style.booleanOp != BooleanOp.NONE) {
            val cutout = Path().apply {
                addCircle(halfW * 0.35f, 0f, min(halfW, halfH) * 0.65f, Path.Direction.CW)
            }
            val op = when (style.booleanOp) {
                BooleanOp.UNION -> Path.Op.UNION
                BooleanOp.SUBTRACT -> Path.Op.DIFFERENCE
                BooleanOp.INTERSECT -> Path.Op.INTERSECT
                BooleanOp.EXCLUDE -> Path.Op.XOR
                BooleanOp.NONE -> Path.Op.UNION
            }
            basePath.op(cutout, op)
        }

        // Trim paths if active
        val drawPath = if (trimStart > 0.001f || trimEnd < 0.999f) {
            val pm = PathMeasure(basePath, false)
            val len = pm.length
            val trimmed = Path()
            val s = ((trimStart + trimOff) % 1f + 1f) % 1f * len
            val e = ((trimEnd + trimOff) % 1f + 1f) % 1f * len
            if (e >= s) pm.getSegment(s, e, trimmed, true)
            else {
                pm.getSegment(s, len, trimmed, true)
                pm.getSegment(0f, e, trimmed, true)
            }
            trimmed
        } else basePath

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.FILL
            if (style.useGradientFill) {
                val rad = Math.toRadians(style.gradientAngleDeg.toDouble())
                shader = LinearGradient(
                    -halfW * cos(rad).toFloat(), -halfH * sin(rad).toFloat(),
                    halfW * cos(rad).toFloat(), halfH * sin(rad).toFloat(),
                    style.fillColor.toInt(), style.gradientEndColor.toInt(), Shader.TileMode.CLAMP
                )
            } else {
                color = style.fillColor.toInt()
            }
        }

        val strokePaint = if (strokeW > 0.2f) Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            color = style.strokeColor.toInt()
            strokeWidth = strokeW
            strokeCap = if (style.strokeCapRound) Paint.Cap.ROUND else Paint.Cap.BUTT
            strokeJoin = if (style.strokeJoinRound) Paint.Join.ROUND else Paint.Join.MITER
            if (style.dashLengthPx > 0f && style.dashGapPx > 0f) {
                pathEffect = DashPathEffect(floatArrayOf(style.dashLengthPx, style.dashGapPx), 0f)
            }
        } else null

        val copies = style.repeaterCount.coerceIn(1, 24)
        for (i in copies - 1 downTo 0) {
            canvas.save()
            if (i > 0) {
                canvas.translate(style.repeaterOffsetX * w * i, style.repeaterOffsetY * h * i)
                canvas.rotate(style.repeaterRotationDeg * i)
                val sc = Math.pow(style.repeaterScaleStep.toDouble(), i.toDouble()).toFloat()
                canvas.scale(sc, sc)
            }
            // 3D shape extrusion depth stack
            if (style.extrudeDepth > 0) {
                val extPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.FILL
                    val c = style.fillColor.toInt()
                    color = Color.argb(Color.alpha(c), (Color.red(c) * 0.45f).toInt(), (Color.green(c) * 0.45f).toInt(), (Color.blue(c) * 0.45f).toInt())
                }
                val depth = style.extrudeDepth.coerceAtMost(24)
                for (d in depth downTo 1) {
                    canvas.save()
                    canvas.translate(d * 1.6f, d * 2.0f)
                    canvas.drawPath(drawPath, extPaint)
                    canvas.restore()
                }
            }
            if (style.shapeKind != ShapeKind.FREEHAND) {
                canvas.drawPath(drawPath, fillPaint)
            }
            strokePaint?.let { canvas.drawPath(drawPath, it) }
            canvas.restore()
        }
    }

    private fun buildShapePath(
        kind: ShapeKind,
        halfW: Float,
        halfH: Float,
        cornerRadius: Float,
        sides: Int,
        starInner: Float,
        nodes: List<com.xstudio.app.xmotion.model.PathNode>
    ): Path {
        val path = Path()
        val rect = RectF(-halfW, -halfH, halfW, halfH)
        when (kind) {
            ShapeKind.RECTANGLE -> path.addRect(rect, Path.Direction.CW)
            ShapeKind.ROUNDED_RECT -> path.addRoundRect(rect, cornerRadius, cornerRadius, Path.Direction.CW)
            ShapeKind.ELLIPSE -> path.addOval(rect, Path.Direction.CW)
            ShapeKind.POLYGON -> {
                val n = sides.coerceIn(3, 16)
                for (i in 0 until n) {
                    val a = -PI / 2.0 + i * (2.0 * PI / n)
                    val px = (cos(a) * halfW).toFloat()
                    val py = (sin(a) * halfH).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
            }
            ShapeKind.STAR -> {
                val pts = sides.coerceIn(3, 16) * 2
                val inner = starInner.coerceIn(0.15f, 0.9f)
                for (i in 0 until pts) {
                    val r = if (i % 2 == 0) 1f else inner
                    val a = -PI / 2.0 + i * (2.0 * PI / pts)
                    val px = (cos(a) * halfW * r).toFloat()
                    val py = (sin(a) * halfH * r).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
            }
            ShapeKind.BEZIER_PATH, ShapeKind.FREEHAND -> {
                if (nodes.size >= 2) {
                    path.moveTo(nodes[0].x * halfW, nodes[0].y * halfH)
                    for (i in 1 until nodes.size) {
                        val prev = nodes[i - 1]; val cur = nodes[i]
                        path.cubicTo(
                            prev.outX * halfW, prev.outY * halfH,
                            cur.inX * halfW, cur.inY * halfH,
                            cur.x * halfW, cur.y * halfH
                        )
                    }
                    if (kind == ShapeKind.BEZIER_PATH) path.close()
                } else {
                    path.addRoundRect(rect, cornerRadius, cornerRadius, Path.Direction.CW)
                }
            }
        }
        return path
    }

    private fun drawTextLayer(canvas: Canvas, layer: SceneLayer, w: Int, h: Int, timeMs: Float) {
        val ts = layer.textStyle ?: return
        val fullText = ts.text
        if (fullText.isEmpty()) return

        val scale = w / 1080f
        val tracking = KeyframeEvaluator.evaluateProperty(layer.keyframes, AnimatableProperty.LETTER_SPACING, ts.letterSpacingEm, timeMs)
        val elapsed = (timeMs - layer.startMs).coerceAtLeast(0f)
        val animProgress = (elapsed / ts.animatorDurationMs.coerceAtLeast(100)).coerceIn(0f, 1f)

        val visibleText = when (ts.animatorMode) {
            TextAnimatorMode.TYPEWRITER -> fullText.take((fullText.length * animProgress).roundToInt().coerceAtLeast(1))
            else -> fullText
        }

        val typeface = resolveTypeface(ts.fontFamily, ts.customFontPath, ts.bold, ts.italic)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = ts.fontSizeSp * scale * 1.45f
            letterSpacing = tracking
            textAlign = when (ts.alignment) {
                TextAlignMode.LEFT -> Paint.Align.LEFT
                TextAlignMode.CENTER -> Paint.Align.CENTER
                TextAlignMode.RIGHT -> Paint.Align.RIGHT
            }
            color = ts.fillColor.toInt()
            if (ts.useGradient) {
                shader = LinearGradient(0f, -textSize, 0f, textSize, ts.fillColor.toInt(), ts.gradientEndColor.toInt(), Shader.TileMode.CLAMP)
            }
            if (ts.shadowRadiusPx > 0.5f) {
                setShadowLayer(ts.shadowRadiusPx * scale, ts.shadowOffsetX * scale, ts.shadowOffsetY * scale, ts.shadowColor.toInt())
            }
        }

        val lines = visibleText.split("\n")
        val lineH = paint.fontSpacing * ts.lineSpacingMult
        val startY = -((lines.size - 1) * lineH) * 0.5f - (paint.descent() + paint.ascent()) * 0.5f

        // Optional outer glow pass
        val glowPaint = if (ts.glowRadiusPx > 0.5f) Paint(paint).apply {
            shader = null
            color = ts.glowColor.toInt()
            setShadowLayer(ts.glowRadiusPx * scale * 1.6f, 0f, 0f, ts.glowColor.toInt())
        } else null

        // Optional stroke pass
        val strokePaint = if (ts.strokeWidthPx > 0.3f) Paint(paint).apply {
            shader = null
            style = Paint.Style.STROKE
            strokeWidth = ts.strokeWidthPx * scale
            color = ts.strokeColor.toInt()
            clearShadowLayer()
        } else null

        lines.forEachIndexed { lineIdx, line ->
            val lineDelay = lineIdx * 0.14f
            val lineT = ((animProgress - lineDelay) / (1f - lineDelay).coerceAtLeast(0.1f)).coerceIn(0f, 1f)
            var y = startY + lineIdx * lineH
            var alphaMult = 1f
            when (ts.animatorMode) {
                TextAnimatorMode.LINE_REVEAL -> {
                    y += (1f - lineT) * 32f * scale
                    alphaMult = lineT
                }
                TextAnimatorMode.WORD_SLIDE -> {
                    y += (1f - KeyframeEvaluator.applyEasing(lineT, com.xstudio.app.xmotion.model.EasingCurve.Snappy)) * 42f * scale
                    alphaMult = lineT
                }
                TextAnimatorMode.CHARACTER_FADE -> alphaMult = lineT
                TextAnimatorMode.WAVE -> y += sin(timeMs * 0.008f + lineIdx * 1.2f) * 14f * scale
                else -> Unit
            }

            paint.alpha = (Color.alpha(ts.fillColor.toInt()) * alphaMult).roundToInt().coerceIn(0, 255)
            // 3D text extrusion stack
            if (ts.extrudeDepth > 0) {
                val extPaint = Paint(paint).apply {
                    shader = null; clearShadowLayer()
                    color = Color.argb(paint.alpha, 40, 40, 46)
                }
                for (d in ts.extrudeDepth.coerceAtMost(20) downTo 1) {
                    canvas.drawText(line, d * 1.5f * scale, y + d * 1.8f * scale, extPaint)
                }
            }
            glowPaint?.let { canvas.drawText(line, 0f, y, it) }
            strokePaint?.let { canvas.drawText(line, 0f, y, it) }
            canvas.drawText(line, 0f, y, paint)
        }
    }

    private fun drawImageLayer(canvas: Canvas, layer: SceneLayer, w: Int, h: Int) {
        val uriStr = layer.imageUri ?: return
        val bmp = loadImageCached(uriStr, max(w, h)) ?: return
        val aspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
        val drawW: Float
        val drawH: Float
        if (aspect > w.toFloat() / h.toFloat()) {
            drawW = w.toFloat(); drawH = w / aspect
        } else {
            drawH = h.toFloat(); drawW = h * aspect
        }
        canvas.drawBitmap(bmp, null, RectF(-drawW * 0.5f, -drawH * 0.5f, drawW * 0.5f, drawH * 0.5f), Paint(Paint.FILTER_BITMAP_FLAG))
    }

    private fun drawVideoLayer(canvas: Canvas, layer: SceneLayer, w: Int, h: Int, timeMs: Float) {
        val clip = layer.video ?: return
        if (clip.sourceUri.isBlank()) return
        val layerElapsed = (timeMs - layer.startMs).coerceAtLeast(0f)
        val rawSourceMs = clip.freezeFrameAtMs ?: run {
            val scaled = (layerElapsed * clip.speed.coerceIn(0.1f, 8f)).toLong()
            if (clip.reverse) (clip.sourceDurationMs - clip.trimStartMs - scaled).coerceAtLeast(0L)
            else (clip.trimStartMs + scaled).coerceAtMost(clip.sourceDurationMs.coerceAtLeast(1L))
        }
        // Quantize to ~33 ms buckets so cache hits are high during scrubbing/playback
        val bucketMs = (rawSourceMs / 33L) * 33L
        val bmp = loadVideoFrameCached(clip.proxyPath ?: clip.sourceUri, bucketMs, max(w, h)) ?: return
        val aspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
        val drawW: Float
        val drawH: Float
        if (aspect > w.toFloat() / h.toFloat()) {
            drawW = w.toFloat(); drawH = w / aspect
        } else {
            drawH = h.toFloat(); drawW = h * aspect
        }
        canvas.drawBitmap(bmp, null, RectF(-drawW * 0.5f, -drawH * 0.5f, drawW * 0.5f, drawH * 0.5f), Paint(Paint.FILTER_BITMAP_FLAG))
    }

    private fun drawParticleLayer(canvas: Canvas, layer: SceneLayer, w: Int, h: Int, timeMs: Float) {
        val ps = layer.particle ?: return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val count = ps.count.coerceIn(4, 240)
        val lifeSec = (ps.lifetimeMs.coerceAtLeast(200)) / 1000f
        val elapsedSec = ((timeMs - layer.startMs).coerceAtLeast(0f)) / 1000f
        val scale = min(w, h).toFloat()

        for (i in 0 until count) {
            val phase = deterministicRand(i, 1, ps.seed) * lifeSec
            val age = ((elapsedSec + phase) % lifeSec)
            val norm = (age / lifeSec).coerceIn(0f, 1f)
            val spreadRad = Math.toRadians((ps.directionDeg + (deterministicRand(i, 2, ps.seed) - 0.5f) * ps.spreadDeg).toDouble())
            val spd = ps.speed * (0.4f + deterministicRand(i, 3, ps.seed) * 0.9f) * scale
            val vx = cos(spreadRad).toFloat() * spd
            val vy = sin(spreadRad).toFloat() * spd
            val turbX = sin(age * 4f + i) * ps.turbulence * scale * 0.12f
            val turbY = cos(age * 3.5f + i) * ps.turbulence * scale * 0.12f

            var px = vx * age + turbX
            var py = vy * age + 0.5f * ps.gravity * scale * age * age + turbY
            var depthScale = 1f
            if (ps.is3D || ps.preset == ParticlePreset.STARFIELD_3D) {
                val z = 1f - norm * 0.85f
                depthScale = (1f / z.coerceAtLeast(0.15f)).coerceAtMost(4f)
                px *= depthScale * 0.5f
                py *= depthScale * 0.5f
            }

            val size = (ps.startSizePx + (ps.endSizePx - ps.startSizePx) * norm) * (w / 1080f) * depthScale
            val c1 = ps.startColor.toInt(); val c2 = ps.endColor.toInt()
            val inv = 1f - norm
            val a = ((Color.alpha(c1) * inv + Color.alpha(c2) * norm) * sin(norm * PI).toFloat().coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
            val r = (Color.red(c1) * inv + Color.red(c2) * norm).roundToInt().coerceIn(0, 255)
            val g = (Color.green(c1) * inv + Color.green(c2) * norm).roundToInt().coerceIn(0, 255)
            val b = (Color.blue(c1) * inv + Color.blue(c2) * norm).roundToInt().coerceIn(0, 255)
            paint.color = Color.argb(a, r, g, b)

            // Trails
            val trails = ps.trailSteps.coerceIn(0, 6)
            for (tr in trails downTo 1) {
                val dt = tr * 0.03f
                val tx = px - vx * dt
                val ty = py - vy * dt
                paint.alpha = (a * (1f - tr.toFloat() / (trails + 1))).roundToInt().coerceIn(0, 255)
                canvas.drawCircle(tx, ty, (size * (1f - tr * 0.14f)).coerceAtLeast(1f), paint)
            }
            paint.alpha = a
            if (ps.preset == ParticlePreset.CONFETTI) {
                canvas.save()
                canvas.translate(px, py)
                canvas.rotate(ps.spinDegPerSec * age + i * 31f)
                canvas.drawRect(-size, -size * 0.45f, size, size * 0.45f, paint)
                canvas.restore()
            } else {
                canvas.drawCircle(px, py, size.coerceAtLeast(1f), paint)
            }
        }
    }

    // ------------------------------------------------------------------ Masks, Blend Modes, Audio & Node Graph

    private fun applyLayerMask(src: Bitmap, layer: SceneLayer, w: Int, h: Int): Bitmap {
        val m = layer.mask
        if (m.kind == MaskKind.NONE) return src
        return when (m.kind) {
            MaskKind.CHROMA_KEY -> {
                val fx = EffectRegistry.find("chroma_key")!!.createInstance().copy(
                    params = mapOf("tolerance" to m.keyTolerance, "softness" to 0.12f, "invert" to if (m.inverted) 1f else 0f),
                    colorParams = mapOf("color" to m.keyColor)
                )
                EffectProcessor.applyEffectStack(src, listOf(fx), emptyList(), 0f)
            }
            MaskKind.LUMA_MATTE -> {
                val fx = EffectRegistry.find("luma_matte")!!.createInstance().copy(
                    params = mapOf("tolerance" to m.keyTolerance, "softness" to 0.15f, "invert" to if (m.inverted) 1f else 0f)
                )
                EffectProcessor.applyEffectStack(src, listOf(fx), emptyList(), 0f)
            }
            MaskKind.RECTANGLE, MaskKind.ELLIPSE, MaskKind.LINEAR_GRADIENT, MaskKind.RADIAL_GRADIENT -> {
                val out = src.copy(Bitmap.Config.ARGB_8888, true)
                val canvas = Canvas(out)
                val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    xfermode = PorterDuffXfermode(if (m.inverted) PorterDuff.Mode.DST_OUT else PorterDuff.Mode.DST_IN)
                    color = Color.WHITE
                }
                val cx = m.centerX * w; val cy = m.centerY * h
                val hw = m.widthNorm * w * 0.5f + m.expansionPx
                val hh = m.heightNorm * h * 0.5f + m.expansionPx
                val rect = RectF(cx - hw, cy - hh, cx + hw, cy + hh)
                when (m.kind) {
                    MaskKind.RECTANGLE -> canvas.drawRect(rect, maskPaint)
                    MaskKind.ELLIPSE -> canvas.drawOval(rect, maskPaint)
                    MaskKind.LINEAR_GRADIENT -> {
                        maskPaint.shader = LinearGradient(rect.left, cy, rect.right, cy, Color.WHITE, Color.TRANSPARENT, Shader.TileMode.CLAMP)
                        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), maskPaint)
                    }
                    MaskKind.RADIAL_GRADIENT -> {
                        maskPaint.shader = android.graphics.RadialGradient(cx, cy, max(hw, hh).coerceAtLeast(8f), Color.WHITE, Color.TRANSPARENT, Shader.TileMode.CLAMP)
                        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), maskPaint)
                    }
                    else -> Unit
                }
                out
            }
            else -> src
        }
    }

    private fun evaluateNodeGraph(
        graph: NodeGraphSpec,
        layerBuffers: Map<String, Bitmap>,
        fallbackBg: Bitmap,
        w: Int,
        h: Int,
        timeMs: Float
    ): Bitmap? {
        val outputNode = graph.nodes.firstOrNull { it.kind == NodeKind.OUTPUT } ?: return null
        val nodesById = graph.nodes.associateBy { it.id }
        val visiting = hashSetOf<String>()
        val cache = HashMap<String, Bitmap>()

        fun eval(nodeId: String): Bitmap {
            cache[nodeId]?.let { return it }
            if (nodeId in visiting) return fallbackBg.copy(Bitmap.Config.ARGB_8888, true)
            visiting.add(nodeId)
            val node = nodesById[nodeId] ?: return fallbackBg.copy(Bitmap.Config.ARGB_8888, true)
            val inputs = graph.connections.filter { it.toNodeId == nodeId }.sortedBy { it.toSlot }.map { eval(it.fromNodeId) }

            val result: Bitmap = when (node.kind) {
                NodeKind.MEDIA_INPUT -> {
                    val linked = node.linkedLayerId?.let { layerBuffers[it] } ?: layerBuffers.values.firstOrNull()
                    linked?.copy(Bitmap.Config.ARGB_8888, true) ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                }
                NodeKind.COLOR_SOURCE -> Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(node.colorHex.toInt()) }
                NodeKind.BLUR -> {
                    val inp = inputs.firstOrNull() ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    if (!node.enabled) inp.copy(Bitmap.Config.ARGB_8888, true)
                    else EffectProcessor.separableBoxBlur(inp, (node.params["radius"] ?: 10f).roundToInt(), 2)
                }
                NodeKind.GLOW -> {
                    val inp = inputs.firstOrNull() ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val fx = EffectRegistry.find("glow")!!.createInstance().copy(params = node.params, colorParams = mapOf("color" to node.colorHex))
                    if (!node.enabled) inp.copy(Bitmap.Config.ARGB_8888, true) else EffectProcessor.applyEffectStack(inp, listOf(fx), emptyList(), timeMs)
                }
                NodeKind.DISTORTION -> {
                    val inp = inputs.firstOrNull() ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val fx = EffectRegistry.find("wave_warp")!!.createInstance().copy(params = node.params)
                    if (!node.enabled) inp.copy(Bitmap.Config.ARGB_8888, true) else EffectProcessor.applyEffectStack(inp, listOf(fx), emptyList(), timeMs)
                }
                NodeKind.COLOR_GRADE -> {
                    val inp = inputs.firstOrNull() ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val fx = EffectRegistry.find("color_balance")!!.createInstance().copy(params = node.params)
                    if (!node.enabled) inp.copy(Bitmap.Config.ARGB_8888, true) else EffectProcessor.applyEffectStack(inp, listOf(fx), emptyList(), timeMs)
                }
                NodeKind.TRANSFORM -> {
                    val inp = inputs.firstOrNull() ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val c = Canvas(out)
                    val m = Matrix().apply {
                        postTranslate(-w * 0.5f, -h * 0.5f)
                        val sc = node.params["scale"] ?: 1f
                        postScale(sc, sc)
                        postRotate(node.params["rotation"] ?: 0f)
                        postTranslate(w * 0.5f + (node.params["offsetX"] ?: 0f) * w, h * 0.5f + (node.params["offsetY"] ?: 0f) * h)
                    }
                    c.drawBitmap(inp, m, Paint(Paint.FILTER_BITMAP_FLAG))
                    out
                }
                NodeKind.BLEND, NodeKind.COMPOSITE -> {
                    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val c = Canvas(out)
                    inputs.forEachIndexed { idx, bmp ->
                        val p = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                            if (idx > 0) applyBlendMode(this, BlendModeType.SCREEN)
                        }
                        c.drawBitmap(bmp, 0f, 0f, p)
                    }
                    out
                }
                NodeKind.MASK -> {
                    val base = inputs.firstOrNull() ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val fx = EffectRegistry.find("radial_mask")!!.createInstance().copy(params = node.params)
                    EffectProcessor.applyEffectStack(base, listOf(fx), emptyList(), timeMs)
                }
                NodeKind.OUTPUT -> {
                    inputs.firstOrNull()?.copy(Bitmap.Config.ARGB_8888, true) ?: fallbackBg.copy(Bitmap.Config.ARGB_8888, true)
                }
            }
            visiting.remove(nodeId)
            cache[nodeId] = result
            return result
        }

        val finalOut = eval(outputNode.id)
        cache.values.forEach { if (it !== finalOut && !it.isRecycled) it.recycle() }
        return finalOut
    }

    private fun computeAudioEnergy(layers: List<SceneLayer>, timeMs: Float): Map<String, Pair<AnimatableProperty, Float>> {
        val out = HashMap<String, Pair<AnimatableProperty, Float>>()
        for (layer in layers) {
            if (layer.type != LayerType.AUDIO || layer.muted || !layer.visible) continue
            if (timeMs < layer.startMs || timeMs > layer.endMs) continue
            val audio = layer.audio ?: continue
            val targetId = audio.reactiveTargetLayerId ?: continue
            val prop = audio.reactiveProperty ?: continue
            val peaks = audio.waveformPeaks
            val energy = if (peaks.isNotEmpty()) {
                val frac = ((timeMs - layer.startMs) / (layer.endMs - layer.startMs).coerceAtLeast(1)).coerceIn(0f, 0.999f)
                peaks[(frac * peaks.size).toInt().coerceIn(0, peaks.lastIndex)]
            } else {
                0.5f + 0.5f * sin(timeMs * 0.014f)
            }
            out[targetId] = prop to (energy * audio.reactiveStrength)
        }
        return out
    }

    private fun applyBlendMode(paint: Paint, mode: BlendModeType) {
        if (mode == BlendModeType.NORMAL) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            paint.blendMode = when (mode) {
                BlendModeType.NORMAL -> BlendMode.SRC_OVER
                BlendModeType.MULTIPLY -> BlendMode.MULTIPLY
                BlendModeType.SCREEN -> BlendMode.SCREEN
                BlendModeType.OVERLAY -> BlendMode.OVERLAY
                BlendModeType.ADD -> BlendMode.PLUS
                BlendModeType.DARKEN -> BlendMode.DARKEN
                BlendModeType.LIGHTEN -> BlendMode.LIGHTEN
                BlendModeType.DIFFERENCE -> BlendMode.DIFFERENCE
                BlendModeType.SOFT_LIGHT -> BlendMode.SOFT_LIGHT
                BlendModeType.HARD_LIGHT -> BlendMode.HARD_LIGHT
                BlendModeType.COLOR_DODGE -> BlendMode.COLOR_DODGE
                BlendModeType.COLOR_BURN -> BlendMode.COLOR_BURN
                BlendModeType.EXCLUSION -> BlendMode.EXCLUSION
            }
        } else {
            paint.xfermode = PorterDuffXfermode(
                when (mode) {
                    BlendModeType.MULTIPLY -> PorterDuff.Mode.MULTIPLY
                    BlendModeType.SCREEN -> PorterDuff.Mode.SCREEN
                    BlendModeType.OVERLAY -> PorterDuff.Mode.OVERLAY
                    BlendModeType.ADD -> PorterDuff.Mode.ADD
                    BlendModeType.DARKEN -> PorterDuff.Mode.DARKEN
                    BlendModeType.LIGHTEN -> PorterDuff.Mode.LIGHTEN
                    else -> PorterDuff.Mode.SRC_OVER
                }
            )
        }
    }

    private fun resolveTypeface(family: String, customPath: String?, bold: Boolean, italic: Boolean): Typeface {
        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        if (!customPath.isNullOrBlank()) {
            runCatching { return Typeface.create(Typeface.createFromFile(customPath), style) }
        }
        val base = when (family.lowercase()) {
            "serif" -> Typeface.SERIF
            "monospace" -> Typeface.MONOSPACE
            else -> Typeface.SANS_SERIF
        }
        return Typeface.create(base, style)
    }

    private fun loadImageCached(uriStr: String, maxEdge: Int): Bitmap? {
        val key = "$uriStr@$maxEdge"
        imageCache.get(key)?.let { if (!it.isRecycled) return it }
        return runCatching {
            val uri = Uri.parse(uriStr)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            appContext.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            val longest = max(bounds.outWidth.coerceAtLeast(1), bounds.outHeight.coerceAtLeast(1))
            while (longest / sample > maxEdge) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            appContext.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?.also { imageCache.put(key, it) }
        }.getOrNull()
    }

    private fun loadVideoFrameCached(uriStr: String, bucketMs: Long, maxEdge: Int): Bitmap? {
        val key = "$uriStr@$bucketMs@$maxEdge"
        videoFrameCache.get(key)?.let { if (!it.isRecycled) return it }
        val mmr = MediaMetadataRetriever()
        return try {
            if (uriStr.startsWith("/")) mmr.setDataSource(uriStr)
            else mmr.setDataSource(appContext, Uri.parse(uriStr))
            val bmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                mmr.getScaledFrameAtTime(bucketMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, maxEdge, maxEdge)
            } else {
                mmr.getFrameAtTime(bucketMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
            bmp?.also { videoFrameCache.put(key, it) }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { mmr.release() }
        }
    }

    private fun deterministicRand(index: Int, channel: Int, seed: Int): Float {
        var h = index * 374761393 + channel * 668265263 + seed * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0x7FFFFFFF).toFloat() / 0x7FFFFFFF.toFloat()
    }
}
