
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
 * Alight Motion XML compatibility adapter.
 *
 * Supported:
 * - Shape, text, image, video, null-object and group layers
 * - Position, scale, rotation and opacity
 * - Fill and stroke colors
 * - Keyframes and cubic-bezier easing
 * - Compatible effect mappings
 * - SVG export and import
 *
 * Unsupported media/audio elements are reported instead of
 * being incorrectly imported as video or image layers.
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

    fun parseColorHex(
        raw: String,
        fallback: Long = 0xFFEE8237L
    ): Long {
        val hex = raw.trim().removePrefix("#")

        return runCatching {
            when (hex.length) {
                8 -> hex.toLong(16) and 0xFFFFFFFFL
                6 -> 0xFF000000L or
                    (hex.toLong(16) and 0xFFFFFFL)
                else -> fallback
            }
        }.getOrDefault(fallback)
    }

    fun parseXml(
        xmlText: String,
        fallbackName: String = "Imported AM Project"
    ): ImportReport {

        if (
            xmlText.contains("<!DOCTYPE", ignoreCase = true) ||
            xmlText.contains("<!ENTITY", ignoreCase = true)
        ) {
            error("XML with DTD or entity declarations is blocked for safety.")
        }

        val factory = DocumentBuilderFactory.newInstance().apply {
            runCatching {
                setFeature(
                    "http://apache.org/xml/features/disallow-doctype-decl",
                    true
                )
            }
            runCatching {
                setFeature(
                    "http://xml.org/sax/features/external-general-entities",
                    false
                )
            }
            runCatching {
                setFeature(
                    "http://xml.org/sax/features/external-parameter-entities",
                    false
                )
            }
            runCatching { isXIncludeAware = false }
            runCatching { isExpandEntityReferences = false }
        }

        val doc = factory.newDocumentBuilder().parse(
            InputSource(StringReader(xmlText))
        )

        val root = doc.documentElement

        if (root.tagName != "scene") {
            error(
                "Valid XML, but not an Alight Motion project " +
                    "(<scene> root element missing)."
            )
        }

        val width = root.getAttribute("width")
            .toIntOrNull()
            ?.takeIf { it > 0 } ?: 1080

        val height = root.getAttribute("height")
            .toIntOrNull()
            ?.takeIf { it > 0 } ?: 1920

        val fps = root.getAttribute("fps")
            .toIntOrNull()
            ?.takeIf { it > 0 } ?: 60

        val title = root.getAttribute("title")
            .ifBlank { fallbackName }

        val bgHex = root.getAttribute("bgcolor")
            .takeIf { it.isNotBlank() }

        val layers = mutableListOf<SceneLayer>()
        val unsupported = linkedMapOf<String, Int>()

        var maxEnd = 4000
        var totalKeyframes = 0
        var totalEffects = 0

        fun skipped(path: String) {
            unsupported[path] = (unsupported[path] ?: 0) + 1
        }

        val children = root.childNodes

        for (i in 0 until children.length) {
            val node = children.item(i) as? Element ?: continue
            val tag = node.tagName

            // Only these layer types are currently imported.
            // media and audio are intentionally reported as unsupported.
            if (
                tag !in setOf(
                    "shape",
                    "text",
                    "image",
                    "video",
                    "nullobj",
                    "group"
                )
            ) {
                skipped(tag)
                continue
            }

            val id = node.getAttribute("id")
                .ifBlank { UUID.randomUUID().toString() }

            val label = node.getAttribute("label")
                .ifBlank {
                    "${tag.replaceFirstChar { it.uppercase() }} ${layers.size + 1}"
                }

            val startMs = node.getAttribute("startTime")
                .toIntOrNull() ?: 0

            val endMs = node.getAttribute("endTime")
                .toIntOrNull()
                ?.coerceAtLeast(startMs + 100) ?: 3000

            if (endMs > maxEnd) maxEnd = endMs

            val parentAttr = node.getAttribute("parent")
                .takeIf { it.isNotBlank() && it != "0" }

            val blend = parseBlendMode(
                node.getAttribute("blending")
            )

            var posX = 0.5f
            var posY = 0.5f
            var posZ = 0f

            var scaleX = 1f
            var scaleY = 1f

            var rotZ = 0f
            var opacity = 1f

            var fillColor = 0xFFEE8237L
            var strokeColor = 0xFFFFFFFFL
            var strokeWidth = 0f

            val keyframes = mutableListOf<PropertyKeyframe>()
            val effects = mutableListOf<EffectInstance>()

            val sub = node.childNodes

            for (j in 0 until sub.length) {
                val element = sub.item(j) as? Element ?: continue

                when (element.tagName) {

                    "transform" -> {
                        val transformChildren = element.childNodes

                        for (k in 0 until transformChildren.length) {
                            val transformElement =
                                transformChildren.item(k) as? Element
                                    ?: continue

                            val value =
                                transformElement.getAttribute("value")

                            when (transformElement.tagName) {

                                "location" -> {
                                    val parts = value.split(",")

                                    if (parts.size >= 2) {
                                        posX = (
                                            (
                                                parts[0].toFloatOrNull()
                                                    ?: (width / 2f)
                                            ) / width.toFloat()
                                        ).coerceIn(-1f, 2f)

                                        posY = (
                                            (
                                                parts[1].toFloatOrNull()
                                                    ?: (height / 2f)
                                            ) / height.toFloat()
                                        ).coerceIn(-1f, 2f)

                                        posZ = parts.getOrNull(2)
                                            ?.toFloatOrNull() ?: 0f
                                    }

                                    parseVectorKeyframes(
                                        transformElement,
                                        startMs,
                                        endMs,
                                        width.toFloat(),
                                        height.toFloat(),
                                        AnimatableProperty.POS_X,
                                        AnimatableProperty.POS_Y,
                                        keyframes
                                    )
                                }

                                "scale" -> {
                                    val parts = value.split(",")

                                    scaleX = (
                                        parts.firstOrNull()
                                            ?.toFloatOrNull() ?: 1f
                                    ).coerceIn(0.05f, 10f)

                                    scaleY = (
                                        parts.getOrNull(1)
                                            ?.toFloatOrNull() ?: scaleX
                                    ).coerceIn(0.05f, 10f)

                                    parseVectorKeyframes(
                                        transformElement,
                                        startMs,
                                        endMs,
                                        1f,
                                        1f,
                                        AnimatableProperty.SCALE_X,
                                        AnimatableProperty.SCALE_Y,
                                        keyframes
                                    )
                                }

                                "rotation" -> {
                                    rotZ = value.toFloatOrNull() ?: 0f

                                    parseScalarKeyframes(
                                        transformElement,
                                        startMs,
                                        endMs,
                                        AnimatableProperty.ROT_Z,
                                        keyframes
                                    )
                                }

                                "opacity" -> {
                                    opacity = (
                                        value.toFloatOrNull() ?: 1f
                                    ).coerceIn(0f, 1f)

                                    parseScalarKeyframes(
                                        transformElement,
                                        startMs,
                                        endMs,
                                        AnimatableProperty.OPACITY,
                                        keyframes
                                    )
                                }

                                else -> {
                                    skipped(
                                        "$tag/transform/${transformElement.tagName}"
                                    )
                                }
                            }
                        }
                    }

                    "fillColor" -> {
                        fillColor = parseColorHex(
                            element.getAttribute("value"),
                            fillColor
                        )
                    }

                    "stroke" -> {
                        strokeWidth =
                            element.getAttribute("size").toFloatOrNull()
                                ?: element.getAttribute("width")
                                    .toFloatOrNull()
                                ?: 4f

                        val stroke = element.getAttribute("color")

                        if (stroke.isNotBlank()) {
                            strokeColor = parseColorHex(
                                stroke,
                                strokeColor
                            )
                        }
                    }

                    "effect" -> {
                        val mapped = mapAlightEffect(
                            element.getAttribute("id")
                        )

                        if (mapped != null) {
                            effects.add(mapped)
                            totalEffects++
                        } else {
                            // Keep a stable identifier without embedding
                            // the source effect ID in the map key.
                            skipped("$tag/effect")
                        }
                    }

                    "content", "property" -> Unit

                    else -> {
                        skipped("$tag/${element.tagName}")
                    }
                }
            }

            totalKeyframes += keyframes.size

            val transform = Transform3D(
                posX = posX,
                posY = posY,
                posZ = posZ,
                scaleX = scaleX,
                scaleY = scaleY,
                rotZ = rotZ
            )

            val sceneLayer = when (tag) {

                "shape" -> {
                    val shapeAttribute =
                        node.getAttribute("s").lowercase()

                    val kind = when {
                        "circle" in shapeAttribute ||
                            "oval" in shapeAttribute ||
                            "ellipse" in shapeAttribute ->
                            ShapeKind.ELLIPSE

                        "star" in shapeAttribute ->
                            ShapeKind.STAR

                        "poly" in shapeAttribute ||
                            "tri" in shapeAttribute ->
                            ShapeKind.POLYGON

                        "round" in shapeAttribute ->
                            ShapeKind.ROUNDED_RECT

                        else -> ShapeKind.RECTANGLE
                    }

                    SceneLayer(
                        id = id,
                        name = label,
                        type = LayerType.SHAPE,
                        trackIndex = layers.size,
                        startMs = startMs,
                        endMs = endMs,
                        parentId = parentAttr,
                        blendMode = blend,
                        opacity = opacity,
                        transform = transform,
                        vectorStyle = VectorStyle(
                            shapeKind = kind,
                            fillColor = fillColor,
                            strokeColor = strokeColor,
                            strokeWidthPx = strokeWidth
                        ),
                        effects = effects,
                        keyframes = keyframes
                    )
                }

                "text" -> {
                    val textValue =
                        node.getElementsByTagName("content")
                            .item(0)?.textContent
                            ?: node.getAttribute("text")
                                .ifBlank { label }

                    val sizeSp =
                        node.getAttribute("size")
                            .toFloatOrNull() ?: 56f

                    SceneLayer(
                        id = id,
                        name = label,
                        type = LayerType.TEXT,
                        trackIndex = layers.size,
                        startMs = startMs,
                        endMs = endMs,
                        parentId = parentAttr,
                        blendMode = blend,
                        opacity = opacity,
                        transform = transform,
                        textStyle = TextStyleSpec(
                            text = textValue,
                            fontSizeSp = sizeSp,
                            fillColor = fillColor
                        ),
                        effects = effects,
                        keyframes = keyframes
                    )
                }

                "nullobj", "group" -> {
                    SceneLayer(
                        id = id,
                        name = label,
                        type = LayerType.NULL_CONTROL,
                        trackIndex = layers.size,
                        startMs = startMs,
                        endMs = endMs,
                        parentId = parentAttr,
                        blendMode = blend,
                        opacity = opacity,
                        transform = transform,
                        effects = effects,
                        keyframes = keyframes
                    )
                }

                "video" -> {
                    SceneLayer(
                        id = id,
                        name = label,
                        type = LayerType.VIDEO,
                        trackIndex = layers.size,
                        startMs = startMs,
                        endMs = endMs,
                        parentId = parentAttr,
                        blendMode = blend,
                        opacity = opacity,
                        transform = transform,
                        video = VideoClipSpec(
                            sourceUri = node.getAttribute("src")
                        ),
                        effects = effects,
                        keyframes = keyframes
                    )
                }

                else -> {
                    // The only remaining supported type here is image.
                    SceneLayer(
                        id = id,
                        name = label,
                        type = LayerType.IMAGE,
                        trackIndex = layers.size,
                        startMs = startMs,
                        endMs = endMs,
                        parentId = parentAttr,
                        blendMode = blend,
                        opacity = opacity,
                        transform = transform,
                        imageUri = node.getAttribute("src")
                            .ifBlank { null },
                        effects = effects,
                        keyframes = keyframes
                    )
                }
            }

            layers.add(sceneLayer)
        }

        val summary = buildString {
            append(
                "Imported ${layers.size} layer(s), " +
                    "$totalKeyframes keyframe(s), " +
                    "and $totalEffects effect(s)."
            )

            if (unsupported.isNotEmpty()) {
                append(
                    " NOT imported " +
                        "(preserved in XML backup; " +
                        "not rendered or exported): "
                )

                append(
                    unsupported.entries.joinToString(", ") {
                        (key, count) -> "$key ×$count"
                    }
                )

                append(".")
            } else {
                append(" All detected elements mapped cleanly.")
            }
        }

        val composition = XMotionComposition(
            name = title,
            projectType = ProjectType.MOTION_GRAPHICS,
            width = width,
            height = height,
            fps = fps,
            durationMs = maxEnd.coerceAtLeast(2000),
            background = if (bgHex != null) {
                com.xstudio.app.xmotion.model.BackgroundSpec(
                    mode = com.xstudio.app.xmotion.model.BackgroundMode.CUSTOM_COLOR,
                    primaryColor = parseColorHex(
                        bgHex,
                        0xFF000000L
                    )
                )
            } else {
                com.xstudio.app.xmotion.model.BackgroundSpec()
            },
            layers = layers,
            xmlNotice = summary,
            unsupportedXmlElements = unsupported,
            sourceXmlBackup = xmlText
        )

        return ImportReport(
            composition = composition,
            importedLayers = layers.size,
            importedKeyframes = totalKeyframes,
            importedEffects = totalEffects,
            unsupported = unsupported,
            summaryText = summary
        )
    }

    private fun parseScalarKeyframes(
        propElement: Element,
        startMs: Int,
        endMs: Int,
        property: AnimatableProperty,
        output: MutableList<PropertyKeyframe>
    ) {
        val keyframes = propElement.getElementsByTagName("kf")
        val span = (endMs - startMs).coerceAtLeast(1)

        for (i in 0 until keyframes.length) {
            val keyframe = keyframes.item(i) as? Element ?: continue

            val fraction =
                keyframe.getAttribute("t").toFloatOrNull() ?: continue

            val value =
                keyframe.getAttribute("v").toFloatOrNull() ?: continue

            val timeMs = startMs + (fraction * span).toInt()
            val easing = parseEasing(
                keyframe.getAttribute("e")
            )

            output.add(
                PropertyKeyframe(
                    property = property,
                    timeMs = timeMs,
                    value = value,
                    easing = easing
                )
            )
        }
    }

    private fun parseVectorKeyframes(
        propElement: Element,
        startMs: Int,
        endMs: Int,
        divX: Float,
        divY: Float,
        propX: AnimatableProperty,
        propY: AnimatableProperty,
        output: MutableList<PropertyKeyframe>
    ) {
        val keyframes = propElement.getElementsByTagName("kf")
        val span = (endMs - startMs).coerceAtLeast(1)

        for (i in 0 until keyframes.length) {
            val keyframe = keyframes.item(i) as? Element ?: continue

            val fraction =
                keyframe.getAttribute("t").toFloatOrNull() ?: continue

            val parts = keyframe.getAttribute("v").split(",")

            if (parts.size < 2) continue

            val valueX =
                (parts[0].toFloatOrNull() ?: continue) / divX

            val valueY =
                (parts[1].toFloatOrNull() ?: continue) / divY

            val timeMs = startMs + (fraction * span).toInt()

            val easing = parseEasing(
                keyframe.getAttribute("e")
            )

            output.add(
                PropertyKeyframe(
                    property = propX,
                    timeMs = timeMs,
                    value = valueX,
                    easing = easing
                )
            )

            output.add(
                PropertyKeyframe(
                    property = propY,
                    timeMs = timeMs,
                    value = valueY,
                    easing = easing
                )
            )
        }
    }

    private fun parseEasing(raw: String): EasingCurve {
        if (raw.isBlank()) return EasingCurve.Linear

        val numbers = raw
            .replace("cubicBezier", "")
            .trim()
            .split(Regex("[,\\s]+"))
            .mapNotNull { it.toFloatOrNull() }

        return if (numbers.size >= 4) {
            EasingCurve(
                EasingType.CUBIC_BEZIER,
                numbers[0],
                numbers[1],
                numbers[2],
                numbers[3]
            )
        } else {
            EasingCurve.EaseInOut
        }
    }

    private fun parseBlendMode(raw: String): BlendModeType =
        when (raw.lowercase()) {
            "multiply" -> BlendModeType.MULTIPLY
            "screen" -> BlendModeType.SCREEN
            "overlay" -> BlendModeType.OVERLAY
            "add", "lighter" -> BlendModeType.ADD
            "darken" -> BlendModeType.DARKEN
            "lighten" -> BlendModeType.LIGHTEN
            "difference" -> BlendModeType.DIFFERENCE
            else -> BlendModeType.NORMAL
        }

    private fun mapAlightEffect(
        alightMotionId: String
    ): EffectInstance? {
        val id = alightMotionId.lowercase()

        val xMotionId = when {
            "gaussian" in id || "blur" in id ->
                "gaussian_blur"

            "glow" in id ->
                "glow"

            "rgb" in id || "chromatic" in id ->
                "rgb_split"

            "wave" in id ->
                "wave_warp"

            "turbulent" in id ->
                "turbulence"

            "vignette" in id ->
                "vignette"

            "exposure" in id ->
                "exposure"

            "hue" in id || "hsl" in id ->
                "hsl_adjust"

            "shadow" in id ->
                "drop_shadow"

            "chroma" in id ->
                "chroma_key"

            "tile" in id ->
                "tile_repeat"

            "sharpen" in id ->
                "sharpen"

            "vhs" in id ->
                "vhs_tape"

            else -> null
        } ?: return null

        return EffectRegistry.find(xMotionId)?.createInstance()
    }

    /** Exports vector layers as a standalone SVG document. */
    fun exportSvg(comp: XMotionComposition): String = buildString {
        append(
            """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${comp.width} ${comp.height}" width="${comp.width}" height="${comp.height}">"""
        )

        append('\n')

        for (
            layer in comp.layers.filter {
                it.visible && it.vectorStyle != null
            }
        ) {
            val style = layer.vectorStyle!!

            val centerX = layer.transform.posX * comp.width
            val centerY = layer.transform.posY * comp.height

            val width =
                style.widthNorm * comp.width * layer.transform.scaleX

            val height =
                style.heightNorm * comp.height * layer.transform.scaleY

            val fillHex = String.format(
                "#%06X",
                style.fillColor.toInt() and 0xFFFFFF
            )

            if (style.shapeKind == ShapeKind.ELLIPSE) {
                append(
                    """  <ellipse cx="$centerX" cy="$centerY" rx="${width / 2f}" ry="${height / 2f}" fill="$fillHex" opacity="${layer.opacity}" />"""
                )
            } else {
                val radius =
                    if (style.shapeKind == ShapeKind.ROUNDED_RECT) {
                        style.cornerRadiusPx
                    } else {
                        0f
                    }

                append(
                    """  <rect x="${centerX - width / 2f}" y="${centerY - height / 2f}" width="$width" height="$height" rx="$radius" fill="$fillHex" opacity="${layer.opacity}" transform="rotate(${layer.transform.rotZ} $centerX $centerY)" />"""
                )
            }

            append('\n')
        }

        append("</svg>")
    }

    /**
     * Imports SVG vector elements into editable X Motion vector layers.
     */
    fun parseSvgToLayers(
        svgText: String,
        compWidth: Int = 1080,
        compHeight: Int = 1920,
        durationMs: Int = 5000
    ): List<SceneLayer> {

        if (
            svgText.contains("<!DOCTYPE", ignoreCase = true) ||
            svgText.contains("<!ENTITY", ignoreCase = true)
        ) {
            error("SVG with DTD or entity declarations is blocked for safety.")
        }

        val factory = DocumentBuilderFactory.newInstance().apply {
            runCatching {
                setFeature(
                    "http://apache.org/xml/features/disallow-doctype-decl",
                    true
                )
            }
            runCatching {
                setFeature(
                    "http://xml.org/sax/features/external-general-entities",
                    false
                )
            }
            runCatching {
                setFeature(
                    "http://xml.org/sax/features/external-parameter-entities",
                    false
                )
            }
            runCatching { isXIncludeAware = false }
            runCatching { isExpandEntityReferences = false }
        }

        val document = factory.newDocumentBuilder().parse(
            InputSource(StringReader(svgText))
        )

        val root = document.documentElement

        val viewBox = root.getAttribute("viewBox")
            .trim()
            .split(Regex("[\\s,]+"))
            .mapNotNull { it.toFloatOrNull() }

        val viewBoxWidth = (
            viewBox.getOrNull(2)
                ?: root.getAttribute("width")
                    .replace("px", "")
                    .toFloatOrNull()
                ?: compWidth.toFloat()
        ).coerceAtLeast(1f)

        val viewBoxHeight = (
            viewBox.getOrNull(3)
                ?: root.getAttribute("height")
                    .replace("px", "")
                    .toFloatOrNull()
                ?: compHeight.toFloat()
        ).coerceAtLeast(1f)

        val output = mutableListOf<SceneLayer>()

        fun walk(element: Element) {
            val tag = element.tagName.lowercase()

            val fill = element.getAttribute("fill")
                .takeIf {
                    it.isNotBlank() && !it.equals("none", true)
                }
                ?.let {
                    parseColorHex(it, 0xFFEE8237L)
                } ?: 0xFFEE8237L

            val stroke = element.getAttribute("stroke")
                .takeIf {
                    it.isNotBlank() && !it.equals("none", true)
                }
                ?.let {
                    parseColorHex(it, 0xFFFFFFFFL)
                } ?: 0xFFFFFFFFL

            val strokeWidth = element
                .getAttribute("stroke-width")
                .toFloatOrNull() ?: 0f

            val opacity = (
                element.getAttribute("opacity")
                    .toFloatOrNull() ?: 1f
            ).coerceIn(0f, 1f)

            when (tag) {

                "rect" -> {
                    val x = element.getAttribute("x")
                        .toFloatOrNull() ?: 0f

                    val y = element.getAttribute("y")
                        .toFloatOrNull() ?: 0f

                    val width = (
                        element.getAttribute("width")
                            .toFloatOrNull()
                            ?: (viewBoxWidth * 0.3f)
                    ).coerceAtLeast(1f)

                    val height = (
                        element.getAttribute("height")
                            .toFloatOrNull()
                            ?: (viewBoxHeight * 0.2f)
                    ).coerceAtLeast(1f)

                    val radius = element.getAttribute("rx")
                        .toFloatOrNull() ?: 0f

                    output.add(
                        SceneLayer(
                            name = "SVG Rect ${output.size + 1}",
                            type = LayerType.VECTOR,
                            trackIndex = output.size,
                            startMs = 0,
                            endMs = durationMs,
                            opacity = opacity,
                            transform = Transform3D(
                                posX = (x + width * 0.5f) / viewBoxWidth,
                                posY = (y + height * 0.5f) / viewBoxHeight
                            ),
                            vectorStyle = VectorStyle(
                                shapeKind = if (radius > 0.5f) {
                                    ShapeKind.ROUNDED_RECT
                                } else {
                                    ShapeKind.RECTANGLE
                                },
                                widthNorm = (
                                    width / viewBoxWidth
                                ).coerceIn(0.05f, 1.5f),
                                heightNorm = (
                                    height / viewBoxHeight
                                ).coerceIn(0.05f, 1.5f),
                                fillColor = fill,
                                strokeColor = stroke,
                                strokeWidthPx = strokeWidth,
                                cornerRadiusPx = radius
                            )
                        )
                    )
                }

                "circle", "ellipse" -> {
                    val centerX = element.getAttribute("cx")
                        .toFloatOrNull() ?: (viewBoxWidth * 0.5f)

                    val centerY = element.getAttribute("cy")
                        .toFloatOrNull() ?: (viewBoxHeight * 0.5f)

                    val radiusX = (
                        element.getAttribute("r").toFloatOrNull()
                            ?: element.getAttribute("rx").toFloatOrNull()
                            ?: (viewBoxWidth * 0.15f)
                    ).coerceAtLeast(1f)

                    val radiusY = (
                        element.getAttribute("r").toFloatOrNull()
                            ?: element.getAttribute("ry").toFloatOrNull()
                            ?: radiusX
                    ).coerceAtLeast(1f)

                    output.add(
                        SceneLayer(
                            name = "SVG Ellipse ${output.size + 1}",
                            type = LayerType.VECTOR,
                            trackIndex = output.size,
                            startMs = 0,
                            endMs = durationMs,
                            opacity = opacity,
                            transform = Transform3D(
                                posX = centerX / viewBoxWidth,
                                posY = centerY / viewBoxHeight
                            ),
                            vectorStyle = VectorStyle(
                                shapeKind = ShapeKind.ELLIPSE,
                                widthNorm = (
                                    (radiusX * 2f) / viewBoxWidth
                                ).coerceIn(0.05f, 1.5f),
                                heightNorm = (
                                    (radiusY * 2f) / viewBoxHeight
                                ).coerceIn(0.05f, 1.5f),
                                fillColor = fill,
                                strokeColor = stroke,
                                strokeWidthPx = strokeWidth
                            )
                        )
                    )
                }

                "polygon", "polyline", "path" -> {
                    val raw = if (tag == "path") {
                        element.getAttribute("d")
                    } else {
                        element.getAttribute("points")
                    }

                    val numbers = Regex("-?\\d+(?:\\.\\d+)?")
                        .findAll(raw)
                        .map { it.value.toFloat() }
                        .toList()

                    if (numbers.size >= 4) {
                        val points = mutableListOf<Pair<Float, Float>>()

                        var index = 0

                        while (index + 1 < numbers.size) {
                            points.add(
                                numbers[index] to numbers[index + 1]
                            )
                            index += 2
                        }

                        val minX = points.minOf { it.first }
                        val maxX = points.maxOf { it.first }
                        val minY = points.minOf { it.second }
                        val maxY = points.maxOf { it.second }

                        val boundsWidth = (maxX - minX).coerceAtLeast(1f)
                        val boundsHeight = (maxY - minY).coerceAtLeast(1f)

                        val centerX = (minX + maxX) * 0.5f
                        val centerY = (minY + maxY) * 0.5f

                        val nodes = points.map { (pointX, pointY) ->
                            val normalizedX = (
                                (pointX - centerX) /
                                    (boundsWidth * 0.5f)
                            ).coerceIn(-1.2f, 1.2f)

                            val normalizedY = (
                                (pointY - centerY) /
                                    (boundsHeight * 0.5f)
                            ).coerceIn(-1.2f, 1.2f)

                            com.xstudio.app.xmotion.model.PathNode(
                                x = normalizedX,
                                y = normalizedY,
                                inX = normalizedX,
                                inY = normalizedY,
                                outX = normalizedX,
                                outY = normalizedY
                            )
                        }

                        output.add(
                            SceneLayer(
                                name = "SVG Path ${output.size + 1}",
                                type = LayerType.VECTOR,
                                trackIndex = output.size,
                                startMs = 0,
                                endMs = durationMs,
                                opacity = opacity,
                                transform = Transform3D(
                                    posX = centerX / viewBoxWidth,
                                    posY = centerY / viewBoxHeight
                                ),
                                vectorStyle = VectorStyle(
                                    shapeKind = if (tag == "polyline") {
                                        ShapeKind.FREEHAND
                                    } else {
                                        ShapeKind.BEZIER_PATH
                                    },
                                    widthNorm = (
                                        boundsWidth / viewBoxWidth
                                    ).coerceIn(0.08f, 1.5f),
                                    heightNorm = (
                                        boundsHeight / viewBoxHeight
                                    ).coerceIn(0.08f, 1.5f),
                                    fillColor = fill,
                                    strokeColor = stroke,
                                    strokeWidthPx = if (
                                        tag == "polyline" &&
                                        strokeWidth <= 0f
                                    ) {
                                        4f
                                    } else {
                                        strokeWidth
                                    },
                                    customNodes = nodes
                                )
                            )
                        )
                    }
                }
            }

            val children = element.childNodes

            for (i in 0 until children.length) {
                val child = children.item(i) as? Element ?: continue
                walk(child)
            }
        }

        walk(root)

        return output
    }
}
