package com.xstudio.app.xmotion.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class ProjectType(val label: String, val subtitle: String) {
    VIDEO_EDITING("Video Editing", "Multi-track clips, trims, speed & audio"),
    MOTION_GRAPHICS("Motion Graphics", "Keyframes, shapes, typography & VFX"),
    ANIMATION("Animation", "Vector paths, morphs, springs & curves"),
    SOCIAL_MEDIA("Social Media", "9:16 reels, TikToks & vertical edits"),
    CUSTOM("Custom Composition", "Custom canvas size, FPS & color space")
}

@Serializable
enum class AspectRatioPreset(val label: String, val ratioW: Int, val ratioH: Int) {
    R_9_16("9:16", 9, 16),
    R_16_9("16:9", 16, 9),
    R_1_1("1:1", 1, 1),
    R_4_5("4:5", 4, 5),
    R_3_4("3:4", 3, 4),
    R_4_3("4:3", 4, 3),
    CUSTOM("Custom", 0, 0);

    fun dimensionsForShortSide(shortSide: Int): Pair<Int, Int> {
        if (this == CUSTOM || ratioW <= 0 || ratioH <= 0) return 1080 to 1920
        val minR = minOf(ratioW, ratioH).toFloat()
        val w = ((ratioW / minR) * shortSide).toInt().let { it - (it % 2) }.coerceAtLeast(16)
        val h = ((ratioH / minR) * shortSide).toInt().let { it - (it % 2) }.coerceAtLeast(16)
        return w to h
    }
}

@Serializable
enum class ResolutionPreset(val label: String, val shortSidePx: Int) {
    P480("480p", 480),
    P720("720p", 720),
    P1080("1080p", 1080),
    P1440("1440p", 1440),
    P2160("4K (2160p)", 2160),
    CUSTOM("Custom", 1080)
}

@Serializable
enum class BackgroundMode(val label: String) {
    BLACK("Black"),
    WHITE("White"),
    TRANSPARENT("Transparent"),
    CUSTOM_COLOR("Custom Color"),
    GRADIENT("Gradient"),
    IMAGE("Image")
}

@Serializable
data class BackgroundSpec(
    val mode: BackgroundMode = BackgroundMode.BLACK,
    val primaryColor: Long = 0xFF000000L,
    val secondaryColor: Long = 0xFF1A120DL,
    val gradientAngleDeg: Float = 135f,
    val imageUri: String? = null
)

@Serializable
enum class PreviewQuality(val label: String, val scaleFactor: Float) {
    DRAFT("Draft (1/3)", 0.35f),
    BALANCED("Balanced (1/2)", 0.55f),
    HIGH("High (3/4)", 0.75f),
    FULL("Full (1:1)", 1.0f)
}

@Serializable
enum class ColorSpaceOption(val label: String) {
    SDR_REC709("Rec. 709 (SDR)"),
    DISPLAY_P3("Display P3"),
    HDR_HLG("HLG (HDR10)")
}

@Serializable
enum class LayerType(val label: String) {
    VIDEO("Video"),
    IMAGE("Image"),
    AUDIO("Audio"),
    TEXT("Text"),
    SHAPE("Shape"),
    VECTOR("Vector Path"),
    ADJUSTMENT("Adjustment"),
    NULL_CONTROL("Null Control"),
    PRECOMP("Precomp"),
    PARTICLE("Particles"),
    CAMERA_3D("3D Camera")
}

@Serializable
enum class BlendModeType(val label: String) {
    NORMAL("Normal"),
    MULTIPLY("Multiply"),
    SCREEN("Screen"),
    OVERLAY("Overlay"),
    ADD("Add / Linear Dodge"),
    DARKEN("Darken"),
    LIGHTEN("Lighten"),
    DIFFERENCE("Difference"),
    SOFT_LIGHT("Soft Light"),
    HARD_LIGHT("Hard Light"),
    COLOR_DODGE("Color Dodge"),
    COLOR_BURN("Color Burn"),
    EXCLUSION("Exclusion")
}

@Serializable
enum class EasingType(val label: String) {
    LINEAR("Linear"),
    EASE_IN("Ease In"),
    EASE_OUT("Ease Out"),
    EASE_IN_OUT("Ease In-Out"),
    CUBIC_BEZIER("Custom Bézier"),
    SPRING("Spring"),
    BOUNCE("Bounce"),
    OVERSHOOT("Overshoot"),
    STEP("Hold / Step")
}

@Serializable
data class EasingCurve(
    val type: EasingType = EasingType.EASE_IN_OUT,
    val x1: Float = 0.42f,
    val y1: Float = 0.0f,
    val x2: Float = 0.58f,
    val y2: Float = 1.0f,
    val tension: Float = 2.0f,
    val damping: Float = 0.55f
) {
    companion object {
        val Linear = EasingCurve(EasingType.LINEAR, 0f, 0f, 1f, 1f)
        val EaseIn = EasingCurve(EasingType.EASE_IN, 0.42f, 0f, 1f, 1f)
        val EaseOut = EasingCurve(EasingType.EASE_OUT, 0f, 0f, 0.58f, 1f)
        val EaseInOut = EasingCurve(EasingType.EASE_IN_OUT, 0.42f, 0f, 0.58f, 1f)
        val Snappy = EasingCurve(EasingType.CUBIC_BEZIER, 0.16f, 1f, 0.3f, 1f)
        val Spring = EasingCurve(EasingType.SPRING, 0.2f, 1.3f, 0.4f, 1f, tension = 2.4f, damping = 0.45f)
        val Bounce = EasingCurve(EasingType.BOUNCE)
        val Overshoot = EasingCurve(EasingType.OVERSHOOT, tension = 1.75f)
    }
}

@Serializable
enum class LoopMode(val label: String) {
    NONE("None"),
    LOOP("Loop"),
    PING_PONG("Ping-Pong")
}

@Serializable
enum class AnimatableProperty(val label: String) {
    POS_X("Position X"),
    POS_Y("Position Y"),
    POS_Z("Position Z"),
    SCALE_X("Scale X"),
    SCALE_Y("Scale Y"),
    SCALE_Z("Scale Z"),
    ROT_X("Rotation X"),
    ROT_Y("Rotation Y"),
    ROT_Z("Rotation Z"),
    ANCHOR_X("Anchor X"),
    ANCHOR_Y("Anchor Y"),
    OPACITY("Opacity"),
    SKEW_X("Skew X"),
    SKEW_Y("Skew Y"),
    CORNER_RADIUS("Corner Radius"),
    STROKE_WIDTH("Stroke Width"),
    TRIM_START("Trim Start"),
    TRIM_END("Trim End"),
    TRIM_OFFSET("Trim Offset"),
    VOLUME("Volume"),
    LETTER_SPACING("Tracking"),
    MASK_FEATHER("Mask Feather"),
    CAMERA_FOV("Camera FOV"),
    EFFECT_PARAM("Effect Param")
}

@Serializable
data class PropertyKeyframe(
    val id: String = UUID.randomUUID().toString(),
    val property: AnimatableProperty,
    val timeMs: Int,
    val value: Float,
    val easing: EasingCurve = EasingCurve.EaseInOut,
    val effectInstanceId: String? = null,
    val effectParamKey: String? = null
)

@Serializable
data class Transform3D(
    val posX: Float = 0.5f,          // Normalized project coordinates (0..1, 0.5 = center)
    val posY: Float = 0.5f,          // Normalized project coordinates (0..1, 0.5 = center)
    val posZ: Float = 0f,            // Depth units (-500..+500)
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val scaleZ: Float = 1f,
    val rotX: Float = 0f,            // 3D pitch degrees
    val rotY: Float = 0f,            // 3D yaw degrees
    val rotZ: Float = 0f,            // 2D/3D roll degrees
    val anchorX: Float = 0f,         // Local anchor offset in normalized units (-0.5..0.5)
    val anchorY: Float = 0f,
    val skewX: Float = 0f,
    val skewY: Float = 0f,
    val perspective: Float = 8f,     // Camera distance multiplier
    val flipH: Boolean = false,
    val flipV: Boolean = false
)

@Serializable
enum class ShapeKind(val label: String) {
    RECTANGLE("Rectangle"),
    ROUNDED_RECT("Rounded Rect"),
    ELLIPSE("Ellipse"),
    POLYGON("Polygon"),
    STAR("Star"),
    BEZIER_PATH("Bézier Path"),
    FREEHAND("Freehand")
}

@Serializable
enum class BooleanOp(val label: String) {
    NONE("None"),
    UNION("Union"),
    SUBTRACT("Subtract"),
    INTERSECT("Intersect"),
    EXCLUDE("Exclude")
}

@Serializable
data class PathNode(
    val x: Float,
    val y: Float,
    val inX: Float = x,
    val inY: Float = y,
    val outX: Float = x,
    val outY: Float = y
)

@Serializable
data class VectorStyle(
    val shapeKind: ShapeKind = ShapeKind.ROUNDED_RECT,
    val widthNorm: Float = 0.32f,
    val heightNorm: Float = 0.22f,
    val fillColor: Long = 0xFFEE8237L,
    val useGradientFill: Boolean = false,
    val gradientEndColor: Long = 0xFFFFB27AL,
    val gradientAngleDeg: Float = 45f,
    val strokeColor: Long = 0xFFFFFFFFL,
    val strokeWidthPx: Float = 0f,
    val strokeCapRound: Boolean = true,
    val strokeJoinRound: Boolean = true,
    val dashLengthPx: Float = 0f,
    val dashGapPx: Float = 0f,
    val cornerRadiusPx: Float = 28f,
    val polygonSides: Int = 6,
    val starInnerRatio: Float = 0.45f,
    val trimStart: Float = 0f,
    val trimEnd: Float = 1f,
    val trimOffset: Float = 0f,
    val booleanOp: BooleanOp = BooleanOp.NONE,
    val repeaterCount: Int = 1,
    val repeaterOffsetX: Float = 0.05f,
    val repeaterOffsetY: Float = 0.05f,
    val repeaterRotationDeg: Float = 15f,
    val repeaterScaleStep: Float = 0.92f,
    val extrudeDepth: Int = 0,
    val metallicReflect: Float = 0f,
    val customNodes: List<PathNode> = emptyList()
)

@Serializable
enum class TextAnimatorMode(val label: String) {
    NONE("None"),
    TYPEWRITER("Typewriter"),
    CHARACTER_FADE("Char Fade"),
    WORD_SLIDE("Word Slide"),
    LINE_REVEAL("Line Reveal"),
    WAVE("Wave Bounce")
}

@Serializable
enum class TextAlignMode(val label: String) {
    LEFT("Left"),
    CENTER("Center"),
    RIGHT("Right")
}

@Serializable
data class TextStyleSpec(
    val text: String = "X MOTION",
    val fontFamily: String = "sans-serif",
    val customFontPath: String? = null,
    val fontSizeSp: Float = 68f,
    val bold: Boolean = true,
    val italic: Boolean = false,
    val letterSpacingEm: Float = 0.04f,
    val lineSpacingMult: Float = 1.15f,
    val alignment: TextAlignMode = TextAlignMode.CENTER,
    val fillColor: Long = 0xFFFFFFFFL,
    val useGradient: Boolean = false,
    val gradientEndColor: Long = 0xFFEE8237L,
    val strokeColor: Long = 0xFF000000L,
    val strokeWidthPx: Float = 0f,
    val shadowColor: Long = 0xAA000000L,
    val shadowRadiusPx: Float = 12f,
    val shadowOffsetX: Float = 0f,
    val shadowOffsetY: Float = 8f,
    val glowColor: Long = 0xFFEE8237L,
    val glowRadiusPx: Float = 0f,
    val extrudeDepth: Int = 0,
    val curveArcDeg: Float = 0f,
    val animatorMode: TextAnimatorMode = TextAnimatorMode.NONE,
    val animatorDurationMs: Int = 1200
)

@Serializable
enum class MaskKind(val label: String) {
    NONE("None"),
    RECTANGLE("Rectangle"),
    ELLIPSE("Ellipse"),
    LINEAR_GRADIENT("Linear Mask"),
    RADIAL_GRADIENT("Radial Mask"),
    CHROMA_KEY("Chroma Key"),
    LUMA_MATTE("Luma Matte")
}

@Serializable
data class MaskSpec(
    val kind: MaskKind = MaskKind.NONE,
    val inverted: Boolean = false,
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val widthNorm: Float = 0.6f,
    val heightNorm: Float = 0.6f,
    val featherPx: Float = 18f,
    val expansionPx: Float = 0f,
    val keyColor: Long = 0xFF00FF00L,
    val keyTolerance: Float = 0.25f
)

@Serializable
enum class ParticlePreset(val label: String) {
    SPARKS("Ember Sparks"),
    SNOW("Soft Snow"),
    CONFETTI("Confetti"),
    STARFIELD_3D("3D Starfield"),
    ENERGY_ORBS("Energy Orbs"),
    SMOKE("Atmospheric Dust")
}

@Serializable
data class ParticleSpec(
    val preset: ParticlePreset = ParticlePreset.SPARKS,
    val count: Int = 60,
    val speed: Float = 0.35f,
    val spreadDeg: Float = 360f,
    val directionDeg: Float = -90f,
    val gravity: Float = 0.18f,
    val turbulence: Float = 0.15f,
    val lifetimeMs: Int = 2200,
    val startSizePx: Float = 14f,
    val endSizePx: Float = 2f,
    val startColor: Long = 0xFFEE8237L,
    val endColor: Long = 0x00FFB27AL,
    val spinDegPerSec: Float = 90f,
    val trailSteps: Int = 3,
    val is3D: Boolean = false,
    val seed: Int = 42
)

@Serializable
data class VideoClipSpec(
    val sourceUri: String = "",
    val trimStartMs: Long = 0L,
    val sourceDurationMs: Long = 10000L,
    val speed: Float = 1.0f,
    val reverse: Boolean = false,
    val freezeFrameAtMs: Long? = null,
    val frameBlend: Boolean = false,
    val audioMuted: Boolean = false,
    val proxyPath: String? = null
)

@Serializable
data class AudioClipSpec(
    val sourceUri: String = "",
    val displayName: String = "Audio Track",
    val trimStartMs: Long = 0L,
    val volume: Float = 1.0f,
    val gainDb: Float = 0f,
    val fadeInMs: Int = 0,
    val fadeOutMs: Int = 0,
    val waveformPeaks: List<Float> = emptyList(),
    val reactiveTargetLayerId: String? = null,
    val reactiveProperty: AnimatableProperty? = null,
    val reactiveStrength: Float = 0.4f
)

@Serializable
data class EffectInstance(
    val id: String = UUID.randomUUID().toString(),
    val effectId: String,
    val enabled: Boolean = true,
    val opacity: Float = 1f,
    val blendMode: BlendModeType = BlendModeType.NORMAL,
    val params: Map<String, Float> = emptyMap(),
    val colorParams: Map<String, Long> = emptyMap()
)

@Serializable
enum class NodeKind(val label: String) {
    MEDIA_INPUT("Media Input"),
    COLOR_SOURCE("Color"),
    TRANSFORM("Transform"),
    BLUR("Blur"),
    GLOW("Glow"),
    DISTORTION("Distortion"),
    COLOR_GRADE("Color Grade"),
    MASK("Mask"),
    BLEND("Blend"),
    COMPOSITE("Composite"),
    OUTPUT("Output")
}

@Serializable
data class GraphNode(
    val id: String = UUID.randomUUID().toString(),
    val kind: NodeKind,
    val title: String = kind.label,
    val x: Float = 100f,
    val y: Float = 100f,
    val enabled: Boolean = true,
    val params: Map<String, Float> = emptyMap(),
    val colorHex: Long = 0xFFEE8237L,
    val linkedLayerId: String? = null
)

@Serializable
data class GraphConnection(
    val id: String = UUID.randomUUID().toString(),
    val fromNodeId: String,
    val toNodeId: String,
    val toSlot: Int = 0
)

@Serializable
data class NodeGraphSpec(
    val enabled: Boolean = false,
    val nodes: List<GraphNode> = emptyList(),
    val connections: List<GraphConnection> = emptyList()
)

@Serializable
data class SceneLayer(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val type: LayerType,
    val trackIndex: Int = 0,
    val startMs: Int = 0,
    val endMs: Int = 4000,
    val parentId: String? = null,
    val groupId: String? = null,
    val visible: Boolean = true,
    val locked: Boolean = false,
    val muted: Boolean = false,
    val solo: Boolean = false,
    val blendMode: BlendModeType = BlendModeType.NORMAL,
    val opacity: Float = 1f,
    val loopMode: LoopMode = LoopMode.NONE,
    val transform: Transform3D = Transform3D(),
    val vectorStyle: VectorStyle? = null,
    val textStyle: TextStyleSpec? = null,
    val mask: MaskSpec = MaskSpec(),
    val particle: ParticleSpec? = null,
    val video: VideoClipSpec? = null,
    val audio: AudioClipSpec? = null,
    val imageUri: String? = null,
    val effects: List<EffectInstance> = emptyList(),
    val keyframes: List<PropertyKeyframe> = emptyList(),
    val precompProjectId: String? = null,
    val motionPathClosed: Boolean = false,
    val followMotionPath: Boolean = false
)

@Serializable
data class Camera3DSettings(
    val enabled: Boolean = false,
    val fovDeg: Float = 50f,
    val posX: Float = 0f,
    val posY: Float = 0f,
    val posZ: Float = -600f,
    val rotX: Float = 0f,
    val rotY: Float = 0f,
    val rotZ: Float = 0f,
    val ambientLight: Float = 0.65f,
    val directionalLightIntensity: Float = 0.55f,
    val directionalLightAngleDeg: Float = 45f,
    val depthOfFieldBlur: Float = 0f
)

@Serializable
data class XMotionComposition(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Untitled Project",
    val projectType: ProjectType = ProjectType.MOTION_GRAPHICS,
    val width: Int = 1080,
    val height: Int = 1920,
    val fps: Int = 60,
    val durationMs: Int = 10_000,
    val background: BackgroundSpec = BackgroundSpec(),
    val colorSpace: ColorSpaceOption = ColorSpaceOption.SDR_REC709,
    val audioSampleRate: Int = 48_000,
    val previewQuality: PreviewQuality = PreviewQuality.BALANCED,
    val isTemplate: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val thumbnailPath: String? = null,
    val layers: List<SceneLayer> = emptyList(),
    val camera3D: Camera3DSettings = Camera3DSettings(),
    val nodeGraph: NodeGraphSpec = NodeGraphSpec(),
    val xmlNotice: String? = null,
    val unsupportedXmlElements: Map<String, Int> = emptyMap(),
    val sourceXmlBackup: String? = null
) {
    val resolutionText: String get() = "$width × $height"
}
