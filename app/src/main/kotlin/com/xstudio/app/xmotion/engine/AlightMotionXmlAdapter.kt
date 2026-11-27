package com.xstudio.app.xmotion.engine

import com.xstudio.app.xmotion.model.AnimatableProperty
import com.xstudio.app.xmotion.model.BlendModeType
import com.xstudio.app.xmotion.model.EasingCurve
import com.xstudio.app.xmotion.model.EasingType
import com.xstudio.app.xmotion.model.EffectInstance
import com.xstudio.app.xmotion.model.LayerType
import com.xstudio.app.xmotion.model.ProjectType
import com.xstudio.app.xmotion.model.PropertyKeyframe
import com.xstudio.app.xmotion.model.SceneLayer
import com.xstudio.app.xmotion.model.ShapeKind
import com.xstudio.app.xmotion.model.TextStyleSpec
import com.xstudio.app.xmotion.model.Transform3D
import com.xstudio.app.xmotion.model.VectorStyle
import com.xstudio.app.xmotion.model.VideoClipSpec
import com.xstudio.app.xmotion.model.XMotionComposition
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import java.util.UUID
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Modular Alight Motion XML compatibility adapter.
 *
 * Improvements over v1:
 * - Correctly parses Alight Motion #AARRGGBB (and #RRGGBB) hex colors
 * - Supports <scene>, <shape>, <text>, <media>, <audio>, <nullobj>, <group>
 * - Parses animated <kf t="..." v="..." e="..."/> keyframes + cubic-bezier easing curves
 * - Maps compatible Alight Motion effect IDs into X Motion EffectRegistry instances
 * - Preserves source XML backup & generates honest compatibility reports without silent drops
 */
object AlightMotionXmlAdapter {

    data class ImportReport(
        val composition: XMotionComposition,
        val importedLayers: Int,
        val importedKeyframes: Int,
        val importedEffects: Int,
        val unsupported: Map<String, Int>,
        val summaryText: String
    )

    fun parseColorHex(raw: String, fallback: Long = 0xFFEE8237L): Long {
        val hex = raw.trim().removePrefix("#")
        return runCatching {
            when (hex.length) {
                8 -> hex.toLong(16) and 0xFFFFFFFFL // Alight Motion stores #AARRGGBB
                6 -> 0xFF000000L or (hex.toLong(16) and 0xFFFFFFL)
                else -> fallback
            }
        }.getOrDefault(fallback)
    }

    fun parseXml(xmlText: String, fallbackName: String = "Imported AM Project"): ImportReport {
        if (xmlText.contains("<!DOCTYPE", ignoreCase = true) || xmlText.contains("<!ENTITY", ignoreCase = true)) {
            error("XML with DTD or entity declarations is blocked for safety.")
        }
        val factory = DocumentBuilderFactory.newInstance().apply {
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xmlText)))
        val root = doc.documentElement
        if (root.tagName != "scene") {
            error("Valid XML, but not an Alight Motion project (<scene> root element missing).")
        }

        val w = root.getAttribute("width").toIntOrNull()?.takeIf { it > 0 } ?: 1080
        val h = root.getAttribute("height").toIntOrNull()?.takeIf { it > 0 } ?: 1920
        val fps = root.getAttribute("fps").toIntOrNull()?.takeIf { it > 0 } ?: 60
        val title = root.getAttribute("title").ifBlank { fallbackName }
        val bgHex = root.getAttribute("bgcolor").takeIf { it.isNotBlank() }

        val layers = mutableListOf<SceneLayer>()
        val unsupported = linkedMapOf<String, Int>()
        var maxEnd = 4000
        var totalKfs = 0
        var totalFx = 0

        fun skipped(path: String) {
            unsupported[path] = (unsupported[path] ?: 0) + 1
        }

        val children = root.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i) as? Element ?: continue
            val tag = node.tagName
            if (tag !in setOf("shape", "text", "image", "video", "media", "audio", "nullobj", "group")) {
                skipped(tag)
                continue
            }

            val id = node.getAttribute("id").ifBlank { UUID.randomUUID().toString() }
            val label = node.getAttribute("label").ifBlank { "${tag.replaceFirstChar { it.uppercase() }} ${layers.size + 1}" }
            val startMs = node.getAttribute("startTime").toIntOrNull() ?: 0
            val endMs = node.getAttribute("endTime").toIntOrNull()?.coerceAtLeast(startMs + 100) ?: 3000
            if (endMs > maxEnd) maxEnd = endMs
            val parentAttr = node.getAttribute("parent").takeIf { it.isNotBlank() && it != "0" }
            val blend = parseBlendMode(node.getAttribute("blending"))

            var posX = 0.5f; var posY = 0.5f; var posZ = 0f
            var scaleX = 1f; var scaleY = 1f
            var rotZ = 0f; var opacity = 1f
            var fillColor = 0xFFEE8237L
            var strokeColor = 0xFFFFFFFFL; var strokeWidth = 0f
            val kfs = mutableListOf<PropertyKeyframe>()
            val effects = mutableListOf<EffectInstance>()

            val sub = node.childNodes
            for (j in 0 until sub.length) {
                val el = sub.item(j) as? Element ?: continue
                when (el.tagName) {
                    "transform" -> {
                        val tKids = el.childNodes
                        for (k in 0 until tKids.length) {
                            val tk = tKids.item(k) as? Element ?: continue
                            val v = tk.getAttribute("value")
                            when (tk.tagName) {
                                "location" -> {
                                    val parts = v.split(",")
                                    if (parts.size >= 2) {
                                        posX = ((parts[0].toFloatOrNull() ?: (w / 2f)) / w.toFloat()).coerceIn(-1f, 2f)
                                        posY = ((parts[1].toFloatOrNull() ?: (h / 2f)) / h.toFloat()).coerceIn(-1f, 2f)
                                        posZ = parts.getOrNull(2)?.toFloatOrNull() ?: 0f
                                    }
                                    parseVectorKeyframes(tk, startMs, endMs, w.toFloat(), h.toFloat(), AnimatableProperty.POS_X, AnimatableProperty.POS_Y, kfs)
                                }
                                "scale" -> {
                                    val parts = v.split(",")
                                    scaleX = (parts.firstOrNull()?.toFloatOrNull() ?: 1f).coerceIn(0.05f, 10f)
                                    scaleY = (parts.getOrNull(1)?.toFloatOrNull() ?: scaleX).coerceIn(0.05f, 10f)
                                    parseVectorKeyframes(tk, startMs, endMs, 1f, 1f, AnimatableProperty.SCALE_X, AnimatableProperty.SCALE_Y, kfs)
                                }
                                "rotation" -> {
                                    rotZ = v.toFloatOrNull() ?: 0f
                                    parseScalarKeyframes(tk, startMs, endMs, AnimatableProperty.ROT_Z, kfs)
                                }
                                "opacity" -> {
                                    opacity = (v.toFloatOrNull() ?: 1f).coerceIn(0f, 1f)
                                    parseScalarKeyframes(tk, startMs, endMs, AnimatableProperty.OPACITY, kfs)
                                }
                                else -> skipped("$tag/transform/${tk.tagName}")
                            }
                        }
                    }
                    "fillColor" -> fillColor = parseColorHex(el.getAttribute("value"), fillColor)
                    "stroke" -> {
                        strokeWidth = el.getAttribute("size").toFloatOrNull() ?: el.getAttribute("width").toFloatOrNull() ?: 4f
                        val sc = el.getAttribute("color")
                        if (sc.isNotBlank()) strokeColor = parseColorHex(sc, strokeColor)
                    }
                    "effect" -> {
                        val mapped = mapAlightEffect(el.getAttribute("id"))
                        if (mapped != null) {
                            effects.add(mapped)
                            totalFx++
                        } else {
                            skipped("$tag/effect:${el.getAttribute("id").ifBlank { "unknown" }}")
                        }
                    }
                    "content", "property" -> Unit
                    else -> skipped("$tag/${el.tagName}")
                }
            }

            totalKfs += kfs.size
            val transform = Transform3D(posX = posX, posY = posY, posZ = posZ, scaleX = scaleX, scaleY = scaleY, rotZ = rotZ)
            val sceneLayer = when (tag) {
                "shape" -> {
                    val shapeAttr = node.getAttribute("s").lowercase()
                    val kind = when {
                        "circle" in shapeAttr || "oval" in shapeAttr || "ellipse" in shapeAttr -> ShapeKind.ELLIPSE
                        "star" in shapeAttr -> ShapeKind.STAR
                        "poly" in shapeAttr || "tri" in shapeAttr -> ShapeKind.POLYGON
                        "round" in shapeAttr -> ShapeKind.ROUNDED_RECT
                        else -> ShapeKind.RECTANGLE
                    }
                    SceneLayer(
                        id = id, name = label, type = LayerType.SHAPE, trackIndex = layers.size,
                        startMs = startMs, endMs = endMs, parentId = parentAttr, blendMode = blend, opacity = opacity,
                        transform = transform,
                        vectorStyle = VectorStyle(shapeKind = kind, fillColor = fillColor, strokeColor = strokeColor, strokeWidthPx = strokeWidth),
                        effects = effects, keyframes = kfs
                    )
                }
                "text" -> {
                    val textVal = node.getElementsByTagName("content").item(0)?.textContent
                        ?: node.getAttribute("text").ifBlank { label }
                    val sizeSp = node.getAttribute("size").toFloatOrNull() ?: 56f
                    SceneLayer(
                        id = id, name = label, type = LayerType.TEXT, trackIndex = layers.size,
                        startMs = startMs, endMs = endMs, parentId = parentAttr, blendMode = blend, opacity = opacity,
                        transform = transform,
                        textStyle = TextStyleSpec(text = textVal, fontSizeSp = sizeSp, fillColor = fillColor),
                        effects = effects, keyframes = kfs
                    )
                }
                "nullobj", "group" -> SceneLayer(
                    id = id, name = label, type = LayerType.NULL_CONTROL, trackIndex = layers.size,
                    startMs = startMs, endMs = endMs, parentId = parentAttr, blendMode = blend, opacity = opacity,
                    transform = transform, effects = effects, keyframes = kfs
                )
                "video", "media" -> SceneLayer(
                    id = id, name = label, type = LayerType.VIDEO, trackIndex = layers.size,
                    startMs = startMs, endMs = endMs, parentId = parentAttr, blendMode = blend, opacity = opacity,
                    transform = transform, video = VideoClipSpec(sourceUri = node.getAttribute("src")),
                    effects = effects, keyframes = kfs
                )
                else -> SceneLayer(
                    id = id, name = label, type = LayerType.IMAGE, trackIndex = layers.size,
                    startMs = startMs, endMs = endMs, parentId = parentAttr, blendMode = blend, opacity = opacity,
                    transform = transform, imageUri = node.getAttribute("src").ifBlank { null },
                    effects = effects, keyframes = kfs
                )
            }
            layers.add(sceneLayer)
        }

        val summary = buildString {
            append("Imported ${layers.size} layer(s), $totalKfs keyframe(s), and $totalFx effect(s).")
            if (unsupported.isNotEmpty()) {
                append(" Unsupported (preserved in XML backup, not rendered): ")
                append(unsupported.entries.joinToString(", ") { (k, v) -> "$k ×$v" })
                append(".")
            } else {
                append(" All detected elements mapped cleanly.")
            }
        }

        val comp = XMotionComposition(
            name = title,
            projectType = ProjectType.MOTION_GRAPHICS,
            width = w,
            height = h,
            fps = fps,
            durationMs = maxEnd.coerceAtLeast(2000),
            background = if (bgHex != null) com.xstudio.app.xmotion.model.BackgroundSpec(
                mode = com.xstudio.app.xmotion.model.BackgroundMode.CUSTOM_COLOR,
                primaryColor = parseColorHex(bgHex, 0xFF000000L)
            ) else com.xstudio.app.xmotion.model.BackgroundSpec(),
            layers = layers,
            xmlNotice = summary,
            unsupportedXmlElements = unsupported,
            sourceXmlBackup = xmlText
        )
        return ImportReport(comp, layers.size, totalKfs, totalFx, unsupported, summary)
    }

    private fun parseScalarKeyframes(
        propEl: Element,
        startMs: Int,
        endMs: Int,
        prop: AnimatableProperty,
        out: MutableList<PropertyKeyframe>
    ) {
        val kfs = propEl.getElementsByTagName("kf")
        val span = (endMs - startMs).coerceAtLeast(1)
        for (i in 0 until kfs.length) {
            val kf = kfs.item(i) as? Element ?: continue
            val tFrac = kf.getAttribute("t").toFloatOrNull() ?: continue
            val value = kf.getAttribute("v").toFloatOrNull() ?: continue
            val timeMs = startMs + (tFrac * span).toInt()
            val curve = parseEasing(kf.getAttribute("e"))
            out.add(PropertyKeyframe(property = prop, timeMs = timeMs, value = value, easing = curve))
        }
    }

    private fun parseVectorKeyframes(
        propEl: Element,
        startMs: Int,
        endMs: Int,
        divX: Float,
        divY: Float,
        propX: AnimatableProperty,
        propY: AnimatableProperty,
        out: MutableList<PropertyKeyframe>
    ) {
        val kfs = propEl.getElementsByTagName("kf")
        val span = (endMs - startMs).coerceAtLeast(1)
        for (i in 0 until kfs.length) {
            val kf = kfs.item(i) as? Element ?: continue
            val tFrac = kf.getAttribute("t").toFloatOrNull() ?: continue
            val parts = kf.getAttribute("v").split(",")
            if (parts.size < 2) continue
            val vx = (parts[0].toFloatOrNull() ?: continue) / divX
            val vy = (parts[1].toFloatOrNull() ?: continue) / divY
            val timeMs = startMs + (tFrac * span).toInt()
            val curve = parseEasing(kf.getAttribute("e"))
            out.add(PropertyKeyframe(property = propX, timeMs = timeMs, value = vx, easing = curve))
            out.add(PropertyKeyframe(property = propY, timeMs = timeMs, value = vy, easing = curve))
        }
    }

    private fun parseEasing(raw: String): EasingCurve {
        if (raw.isBlank()) return EasingCurve.Linear
        val nums = raw.replace("cubicBezier", "").trim().split(Regex("[,\\s]+")).mapNotNull { it.toFloatOrNull() }
        return if (nums.size >= 4) {
            EasingCurve(EasingType.CUBIC_BEZIER, nums[0], nums[1], nums[2], nums[3])
        } else EasingCurve.EaseInOut
    }

    private fun parseBlendMode(raw: String): BlendModeType = when (raw.lowercase()) {
        "multiply" -> BlendModeType.MULTIPLY
        "screen" -> BlendModeType.SCREEN
        "overlay" -> BlendModeType.OVERLAY
        "add", "lighter" -> BlendModeType.ADD
        "darken" -> BlendModeType.DARKEN
        "lighten" -> BlendModeType.LIGHTEN
        "difference" -> BlendModeType.DIFFERENCE
        else -> BlendModeType.NORMAL
    }

    private fun mapAlightEffect(amId: String): EffectInstance? {
        val low = amId.lowercase()
        val xId = when {
            "gaussian" in low || "blur" in low -> "gaussian_blur"
            "glow" in low -> "glow"
            "rgb" in low || "chromatic" in low -> "rgb_split"
            "wave" in low -> "wave_warp"
            "turbulent" in low -> "turbulence"
            "vignette" in low -> "vignette"
            "exposure" in low -> "exposure"
            "hue" in low || "hsl" in low -> "hsl_adjust"
            "shadow" in low -> "drop_shadow"
            "chroma" in low -> "chroma_key"
            "tile" in low -> "tile_repeat"
            "sharpen" in low -> "sharpen"
            "vhs" in low -> "vhs_tape"
            else -> null
        } ?: return null
        return EffectRegistry.find(xId)?.createInstance()
    }

    /** Exports vector layers from a composition as a clean standalone SVG document. */
    fun exportSvg(comp: XMotionComposition): String = buildString {
        append("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${comp.width} ${comp.height}" width="${comp.width}" height="${comp.height}">""")
        append('\n')
        for (layer in comp.layers.filter { it.visible && it.vectorStyle != null }) {
            val s = layer.vectorStyle!!
            val cx = layer.transform.posX * comp.width
            val cy = layer.transform.posY * comp.height
            val rw = s.widthNorm * comp.width * layer.transform.scaleX
            val rh = s.heightNorm * comp.height * layer.transform.scaleY
            val fillHex = String.format("#%06X", s.fillColor.toInt() and 0xFFFFFF)
            if (s.shapeKind == ShapeKind.ELLIPSE) {
                append("""  <ellipse cx="$cx" cy="$cy" rx="${rw / 2f}" ry="${rh / 2f}" fill="$fillHex" opacity="${layer.opacity}" />""")
            } else {
                val rx = if (s.shapeKind == ShapeKind.ROUNDED_RECT) s.cornerRadiusPx else 0f
                append("""  <rect x="${cx - rw / 2f}" y="${cy - rh / 2f}" width="$rw" height="$rh" rx="$rx" fill="$fillHex" opacity="${layer.opacity}" transform="rotate(${layer.transform.rotZ} $cx $cy)" />""")
            }
            append('\n')
        }
        append("</svg>")
    }

    /**
     * Imports SVG vector elements (<rect>, <circle>, <ellipse>, <polygon>, <path>) into editable X Motion vector layers.
     */
    fun parseSvgToLayers(svgText: String, compWidth: Int = 1080, compHeight: Int = 1920, durationMs: Int = 5000): List<SceneLayer> {
        if (svgText.contains("<!DOCTYPE", ignoreCase = true) || svgText.contains("<!ENTITY", ignoreCase = true)) {
            error("SVG with DTD or entity declarations is blocked for safety.")
        }
        val factory = DocumentBuilderFactory.newInstance().apply {
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(svgText)))
        val root = doc.documentElement
        val vb = root.getAttribute("viewBox").trim().split(Regex("[\\s,]+")).mapNotNull { it.toFloatOrNull() }
        val vbW = (vb.getOrNull(2) ?: root.getAttribute("width").replace("px", "").toFloatOrNull() ?: compWidth.toFloat()).coerceAtLeast(1f)
        val vbH = (vb.getOrNull(3) ?: root.getAttribute("height").replace("px", "").toFloatOrNull() ?: compHeight.toFloat()).coerceAtLeast(1f)

        val out = mutableListOf<SceneLayer>()
        fun walk(el: Element) {
            val tag = el.tagName.lowercase()
            val fill = el.getAttribute("fill").takeIf { it.isNotBlank() && !it.equals("none", true) }
                ?.let { parseColorHex(it, 0xFFEE8237L) } ?: 0xFFEE8237L
            val stroke = el.getAttribute("stroke").takeIf { it.isNotBlank() && !it.equals("none", true) }
                ?.let { parseColorHex(it, 0xFFFFFFFFL) } ?: 0xFFFFFFFFL
            val strokeW = el.getAttribute("stroke-width").toFloatOrNull() ?: 0f
            val op = (el.getAttribute("opacity").toFloatOrNull() ?: 1f).coerceIn(0f, 1f)

            when (tag) {
                "rect" -> {
                    val x = el.getAttribute("x").toFloatOrNull() ?: 0f
                    val y = el.getAttribute("y").toFloatOrNull() ?: 0f
                    val w = (el.getAttribute("width").toFloatOrNull() ?: (vbW * 0.3f)).coerceAtLeast(1f)
                    val h = (el.getAttribute("height").toFloatOrNull() ?: (vbH * 0.2f)).coerceAtLeast(1f)
                    val rx = el.getAttribute("rx").toFloatOrNull() ?: 0f
                    out.add(
                        SceneLayer(
                            name = "SVG Rect ${out.size + 1}",
                            type = LayerType.VECTOR,
                            trackIndex = out.size,
                            startMs = 0,
                            endMs = durationMs,
                            opacity = op,
                            transform = Transform3D(posX = (x + w * 0.5f) / vbW, posY = (y + h * 0.5f) / vbH),
                            vectorStyle = VectorStyle(
                                shapeKind = if (rx > 0.5f) ShapeKind.ROUNDED_RECT else ShapeKind.RECTANGLE,
                                widthNorm = (w / vbW).coerceIn(0.05f, 1.5f),
                                heightNorm = (h / vbH).coerceIn(0.05f, 1.5f),
                                fillColor = fill,
                                strokeColor = stroke,
                                strokeWidthPx = strokeW,
                                cornerRadiusPx = rx
                            )
                        )
                    )
                }
                "circle", "ellipse" -> {
                    val cx = el.getAttribute("cx").toFloatOrNull() ?: (vbW * 0.5f)
                    val cy = el.getAttribute("cy").toFloatOrNull() ?: (vbH * 0.5f)
                    val rx = (el.getAttribute("r").toFloatOrNull() ?: el.getAttribute("rx").toFloatOrNull() ?: (vbW * 0.15f)).coerceAtLeast(1f)
                    val ry = (el.getAttribute("r").toFloatOrNull() ?: el.getAttribute("ry").toFloatOrNull() ?: rx).coerceAtLeast(1f)
                    out.add(
                        SceneLayer(
                            name = "SVG Ellipse ${out.size + 1}",
                            type = LayerType.VECTOR,
                            trackIndex = out.size,
                            startMs = 0,
                            endMs = durationMs,
                            opacity = op,
                            transform = Transform3D(posX = cx / vbW, posY = cy / vbH),
                            vectorStyle = VectorStyle(
                                shapeKind = ShapeKind.ELLIPSE,
                                widthNorm = ((rx * 2f) / vbW).coerceIn(0.05f, 1.5f),
                                heightNorm = ((ry * 2f) / vbH).coerceIn(0.05f, 1.5f),
                                fillColor = fill,
                                strokeColor = stroke,
                                strokeWidthPx = strokeW
                            )
                        )
                    )
                }
                "polygon", "polyline", "path" -> {
                    val raw = if (tag == "path") el.getAttribute("d") else el.getAttribute("points")
                    val nums = Regex("-?\\d+(?:\\.\\d+)?").findAll(raw).map { it.value.toFloat() }.toList()
                    if (nums.size >= 4) {
                        val pts = mutableListOf<Pair<Float, Float>>()
                        var i = 0
                        while (i + 1 < nums.size) {
                            pts.add(nums[i] to nums[i + 1])
                            i += 2
                        }
                        val minX = pts.minOf { it.first }; val maxX = pts.maxOf { it.first }
                        val minY = pts.minOf { it.second }; val maxY = pts.maxOf { it.second }
                        val bw = (maxX - minX).coerceAtLeast(1f)
                        val bh = (maxY - minY).coerceAtLeast(1f)
                        val cx = (minX + maxX) * 0.5f
                        val cy = (minY + maxY) * 0.5f
                        val nodes = pts.map { (px, py) ->
                            val nx = ((px - cx) / (bw * 0.5f)).coerceIn(-1.2f, 1.2f)
                            val ny = ((py - cy) / (bh * 0.5f)).coerceIn(-1.2f, 1.2f)
                            com.xstudio.app.xmotion.model.PathNode(x = nx, y = ny, inX = nx, inY = ny, outX = nx, outY = ny)
                        }
                        out.add(
                            SceneLayer(
                                name = "SVG Path ${out.size + 1}",
                                type = LayerType.VECTOR,
                                trackIndex = out.size,
                                startMs = 0,
                                endMs = durationMs,
                                opacity = op,
                                transform = Transform3D(posX = cx / vbW, posY = cy / vbH),
                                vectorStyle = VectorStyle(
                                    shapeKind = if (tag == "polyline") ShapeKind.FREEHAND else ShapeKind.BEZIER_PATH,
                                    widthNorm = (bw / vbW).coerceIn(0.08f, 1.5f),
                                    heightNorm = (bh / vbH).coerceIn(0.08f, 1.5f),
                                    fillColor = fill,
                                    strokeColor = stroke,
                                    strokeWidthPx = if (tag == "polyline" && strokeW <= 0f) 4f else strokeW,
                                    customNodes = nodes
                                )
                            )
                        )
                    }
                }
            }
            val kids = el.childNodes
            for (k in 0 until kids.length) {
                val child = kids.item(k) as? Element ?: continue
                walk(child)
            }
        }
        walk(root)
        return out
    }
}
