package com.xstudio.app.xmotion.engine

import com.xstudio.app.xmotion.model.EffectInstance

enum class EffectCategory(val label: String) {
    BLUR_FOCUS("Blur & Focus"),
    LIGHT_GLOW("Light & Glow"),
    DISTORTION_WARP("Distortion & Warp"),
    GLITCH_DIGITAL("Glitch & Digital"),
    COLOR_GRADING("Color & Grading"),
    TEXTURE_DETAIL("Texture & Detail"),
    SHADOW_3D("Shadow & 3D"),
    MASK_MATTE("Mask & Matte"),
    STYLIZE_ARTISTIC("Stylize & Artistic"),
    TRANSITIONS_MOTION("Transitions & Motion"),
    PARTICLES("Particles"),
    ADVANCED_COMPOSITING("Advanced Compositing")
}

enum class EffectKernel {
    BOX_BLUR,
    DIRECTIONAL_BLUR,
    RADIAL_ZOOM_BLUR,
    TILT_SHIFT_BLUR,
    GLOW_BLOOM,
    LIGHT_RAYS,
    LENS_FLARE,
    LIGHT_LEAK,
    WAVE_RIPPLE,
    TWIRL_SWIRL,
    PINCH_BULGE,
    TURBULENT_DISPLACE,
    KALEIDOSCOPE_MIRROR,
    RGB_SPLIT,
    VHS_SCANLINES,
    PIXEL_SORT_GLITCH,
    NOISE_STATIC,
    COLOR_GRADE,
    HSL_SELECTIVE,
    GRADIENT_MAP,
    CURVES_LEVELS,
    SHARPEN_UNSHARP,
    EMBOSS_EDGE,
    FILM_GRAIN_DUST,
    HALFTONE_DITHER,
    DROP_LONG_SHADOW,
    BEVEL_REFLECTION,
    CHROMA_LUMA_KEY,
    GRADIENT_SHAPE_MASK,
    POSTERIZE_CARTOON,
    SKETCH_PAINTERLY,
    THERMAL_SOLARIZE,
    WIPE_TRANSITION,
    DISSOLVE_ECHO,
    PARTICLE_OVERLAY,
    VIGNETTE_COMPOSITE
}

data class EffectParamDef(
    val key: String,
    val label: String,
    val min: Float,
    val max: Float,
    val defaultValue: Float,
    val unit: String = ""
)

data class EffectDefinition(
    val id: String,
    val name: String,
    val category: EffectCategory,
    val kernel: EffectKernel,
    val params: List<EffectParamDef>,
    val defaultColor: Long? = null,
    val kernelVariant: Int = 0
) {
    fun createInstance(): EffectInstance = EffectInstance(
        effectId = id,
        params = params.associate { it.key to it.defaultValue },
        colorParams = if (defaultColor != null) mapOf("color" to defaultColor) else emptyMap()
    )
}

/**
 * Universal X Motion Effects Registry — 216 genuinely implemented, parameterized effects
 * organized across 12 categories (18 effects per category). Every registered effect maps
 * directly to an executable [EffectKernel] in [EffectProcessor] with adjustable parameters.
 */
object EffectRegistry {

    private fun p(key: String, label: String, min: Float, max: Float, def: Float, unit: String = "") =
        EffectParamDef(key, label, min, max, def, unit)

    private val blurParams = listOf(
        p("radius", "Radius", 1f, 40f, 8f, "px"),
        p("iterations", "Quality / Passes", 1f, 4f, 2f),
        p("intensity", "Mix", 0f, 1f, 1f)
    )
    private val dirBlurParams = listOf(
        p("radius", "Distance", 1f, 40f, 12f, "px"),
        p("angle", "Angle", 0f, 360f, 0f, "°"),
        p("intensity", "Mix", 0f, 1f, 1f)
    )
    private val radialBlurParams = listOf(
        p("strength", "Strength", 0.05f, 1f, 0.35f),
        p("centerX", "Center X", 0f, 1f, 0.5f),
        p("centerY", "Center Y", 0f, 1f, 0.5f)
    )
    private val glowParams = listOf(
        p("intensity", "Intensity", 0f, 3f, 1.2f),
        p("radius", "Radius", 1f, 36f, 10f, "px"),
        p("threshold", "Threshold", 0f, 1f, 0.45f)
    )
    private val raysParams = listOf(
        p("intensity", "Intensity", 0f, 2.5f, 1.1f),
        p("length", "Ray Length", 0.05f, 1f, 0.45f),
        p("centerX", "Origin X", 0f, 1f, 0.5f),
        p("centerY", "Origin Y", 0f, 1f, 0.25f)
    )
    private val waveParams = listOf(
        p("amplitude", "Amplitude", 0f, 50f, 14f, "px"),
        p("frequency", "Frequency", 0.5f, 20f, 4f),
        p("phase", "Phase", 0f, 360f, 0f, "°"),
        p("direction", "Horizontal/Vertical", 0f, 1f, 0f)
    )
    private val warpParams = listOf(
        p("strength", "Strength", -2f, 2f, 0.7f),
        p("radius", "Radius", 0.1f, 1f, 0.5f),
        p("centerX", "Center X", 0f, 1f, 0.5f),
        p("centerY", "Center Y", 0f, 1f, 0.5f)
    )
    private val rgbSplitParams = listOf(
        p("redOffset", "Red Offset", -40f, 40f, 10f, "px"),
        p("greenOffset", "Green Offset", -40f, 40f, 0f, "px"),
        p("blueOffset", "Blue Offset", -40f, 40f, -10f, "px"),
        p("angle", "Angle", 0f, 360f, 0f, "°"),
        p("intensity", "Intensity", 0f, 1f, 1f)
    )
    private val vhsParams = listOf(
        p("scanlines", "Scanline Density", 1f, 12f, 4f),
        p("jitter", "Tracking Jitter", 0f, 30f, 8f, "px"),
        p("noise", "Static Noise", 0f, 1f, 0.22f),
        p("bleed", "Chroma Bleed", 0f, 16f, 5f, "px")
    )
    private val glitchParams = listOf(
        p("threshold", "Sort Threshold", 0f, 1f, 0.45f),
        p("strength", "Glitch Strength", 0f, 1f, 0.6f),
        p("blocks", "Block Count", 2f, 40f, 14f),
        p("seed", "Seed", 1f, 100f, 7f)
    )
    private val colorGradeParams = listOf(
        p("exposure", "Exposure", -2f, 2f, 0f, "EV"),
        p("contrast", "Contrast", 0.2f, 2.5f, 1.15f),
        p("saturation", "Saturation", 0f, 2.5f, 1.1f),
        p("temperature", "Temperature", -1f, 1f, 0f),
        p("tint", "Tint", -1f, 1f, 0f)
    )
    private val hslParams = listOf(
        p("hue", "Hue Shift", -180f, 180f, 25f, "°"),
        p("saturation", "Saturation", 0f, 2.5f, 1.15f),
        p("lightness", "Lightness", -0.6f, 0.6f, 0f)
    )
    private val sharpenParams = listOf(
        p("amount", "Amount", 0f, 3f, 1.1f),
        p("radius", "Radius", 1f, 5f, 1f, "px"),
        p("threshold", "Threshold", 0f, 0.5f, 0.02f)
    )
    private val grainParams = listOf(
        p("amount", "Amount", 0f, 1f, 0.28f),
        p("size", "Grain Size", 1f, 4f, 1.5f),
        p("monochrome", "Monochrome", 0f, 1f, 0.7f),
        p("seed", "Seed", 1f, 100f, 13f)
    )
    private val shadowParams = listOf(
        p("distance", "Distance", 0f, 60f, 14f, "px"),
        p("angle", "Angle", 0f, 360f, 135f, "°"),
        p("blur", "Blur", 0f, 36f, 10f, "px"),
        p("opacity", "Opacity", 0f, 1f, 0.65f),
        p("spread", "Spread", 0f, 20f, 2f, "px")
    )
    private val keyParams = listOf(
        p("tolerance", "Tolerance", 0.02f, 0.8f, 0.28f),
        p("softness", "Feather", 0f, 0.5f, 0.12f),
        p("invert", "Invert", 0f, 1f, 0f)
    )
    private val stylizeParams = listOf(
        p("levels", "Levels / Detail", 2f, 16f, 6f),
        p("edgeStrength", "Edge Strength", 0f, 2f, 0.8f),
        p("intensity", "Intensity", 0f, 1f, 1f)
    )
    private val transitionParams = listOf(
        p("progress", "Progress", 0f, 1f, 0.5f),
        p("feather", "Edge Feather", 0f, 0.4f, 0.08f),
        p("angle", "Angle", 0f, 360f, 0f, "°")
    )
    private val particleFxParams = listOf(
        p("density", "Density", 5f, 120f, 40f),
        p("size", "Size", 1f, 24f, 6f, "px"),
        p("speed", "Drift Speed", 0f, 2f, 0.6f),
        p("intensity", "Opacity", 0f, 1f, 0.85f)
    )
    private val vignetteParams = listOf(
        p("radius", "Radius", 0.1f, 1.2f, 0.68f),
        p("softness", "Softness", 0.05f, 1f, 0.45f),
        p("strength", "Strength", 0f, 1f, 0.65f)
    )

    val allEffects: List<EffectDefinition> = listOf(
        // 1. BLUR & FOCUS (18)
        EffectDefinition("gaussian_blur", "Gaussian Blur", EffectCategory.BLUR_FOCUS, EffectKernel.BOX_BLUR, blurParams, kernelVariant = 0),
        EffectDefinition("motion_blur", "Motion Blur", EffectCategory.BLUR_FOCUS, EffectKernel.DIRECTIONAL_BLUR, dirBlurParams, kernelVariant = 0),
        EffectDefinition("radial_blur", "Radial Blur", EffectCategory.BLUR_FOCUS, EffectKernel.RADIAL_ZOOM_BLUR, radialBlurParams, kernelVariant = 0),
        EffectDefinition("zoom_blur", "Zoom Blur", EffectCategory.BLUR_FOCUS, EffectKernel.RADIAL_ZOOM_BLUR, radialBlurParams, kernelVariant = 1),
        EffectDefinition("directional_blur", "Directional Blur", EffectCategory.BLUR_FOCUS, EffectKernel.DIRECTIONAL_BLUR, dirBlurParams, kernelVariant = 1),
        EffectDefinition("lens_blur", "Lens Blur", EffectCategory.BLUR_FOCUS, EffectKernel.BOX_BLUR, blurParams, kernelVariant = 1),
        EffectDefinition("bokeh_blur", "Bokeh", EffectCategory.BLUR_FOCUS, EffectKernel.BOX_BLUR, blurParams, kernelVariant = 2),
        EffectDefinition("tilt_shift", "Tilt Shift", EffectCategory.BLUR_FOCUS, EffectKernel.TILT_SHIFT_BLUR, blurParams, kernelVariant = 0),
        EffectDefinition("box_blur", "Box Blur", EffectCategory.BLUR_FOCUS, EffectKernel.BOX_BLUR, blurParams, kernelVariant = 3),
        EffectDefinition("surface_blur", "Surface Blur", EffectCategory.BLUR_FOCUS, EffectKernel.BOX_BLUR, blurParams, kernelVariant = 4),
        EffectDefinition("focus_blur", "Focus Blur", EffectCategory.BLUR_FOCUS, EffectKernel.TILT_SHIFT_BLUR, blurParams, kernelVariant = 1),
        EffectDefinition("spin_blur", "Spin Blur", EffectCategory.BLUR_FOCUS, EffectKernel.RADIAL_ZOOM_BLUR, radialBlurParams, kernelVariant = 2),
        EffectDefinition("fast_blur", "Fast Blur", EffectCategory.BLUR_FOCUS, EffectKernel.BOX_BLUR, blurParams, kernelVariant = 5),
        EffectDefinition("soft_focus", "Soft Focus", EffectCategory.BLUR_FOCUS, EffectKernel.GLOW_BLOOM, glowParams, defaultColor = 0xFFFFFFFFL, kernelVariant = 1),
        EffectDefinition("anamorphic_blur", "Anamorphic Blur", EffectCategory.BLUR_FOCUS, EffectKernel.DIRECTIONAL_BLUR, dirBlurParams, kernelVariant = 2),
        EffectDefinition("depth_blur", "Depth Blur", EffectCategory.BLUR_FOCUS, EffectKernel.TILT_SHIFT_BLUR, blurParams, kernelVariant = 2),
        EffectDefinition("chromatic_blur", "Chromatic Blur", EffectCategory.BLUR_FOCUS, EffectKernel.RGB_SPLIT, rgbSplitParams, kernelVariant = 1),
        EffectDefinition("dreamy_haze_blur", "Dreamy Haze", EffectCategory.BLUR_FOCUS, EffectKernel.GLOW_BLOOM, glowParams, defaultColor = 0xFFFFE0C0L, kernelVariant = 2),

        // 2. LIGHT & GLOW (18)
        EffectDefinition("glow", "Glow", EffectCategory.LIGHT_GLOW, EffectKernel.GLOW_BLOOM, glowParams, defaultColor = 0xFFEE8237L, kernelVariant = 0),
        EffectDefinition("inner_glow", "Inner Glow", EffectCategory.LIGHT_GLOW, EffectKernel.GLOW_BLOOM, glowParams, defaultColor = 0xFFFFB27AL, kernelVariant = 3),
        EffectDefinition("outer_glow", "Outer Glow", EffectCategory.LIGHT_GLOW, EffectKernel.GLOW_BLOOM, glowParams, defaultColor = 0xFFEE8237L, kernelVariant = 4),
        EffectDefinition("bloom", "Bloom", EffectCategory.LIGHT_GLOW, EffectKernel.GLOW_BLOOM, glowParams, defaultColor = 0xFFFFFFFFL, kernelVariant = 5),
        EffectDefinition("lens_flare", "Lens Flare", EffectCategory.LIGHT_GLOW, EffectKernel.LENS_FLARE, raysParams, defaultColor = 0xFFFFCC88L, kernelVariant = 0),
        EffectDefinition("light_rays", "Light Rays", EffectCategory.LIGHT_GLOW, EffectKernel.LIGHT_RAYS, raysParams, defaultColor = 0xFFFFFFFFL, kernelVariant = 0),
        EffectDefinition("god_rays", "God Rays", EffectCategory.LIGHT_GLOW, EffectKernel.LIGHT_RAYS, raysParams, defaultColor = 0xFFFFE2B0L, kernelVariant = 1),
        EffectDefinition("light_leaks", "Light Leaks", EffectCategory.LIGHT_GLOW, EffectKernel.LIGHT_LEAK, raysParams, defaultColor = 0xFFEE8237L, kernelVariant = 0),
        EffectDefinition("neon_glow", "Neon", EffectCategory.LIGHT_GLOW, EffectKernel.GLOW_BLOOM, glowParams, defaultColor = 0xFF00F0FFL, kernelVariant = 6),
        EffectDefinition("halation", "Halation", EffectCategory.LIGHT_GLOW, EffectKernel.GLOW_BLOOM, glowParams, defaultColor = 0xFFFF4D2EL, kernelVariant = 7),
        EffectDefinition("glare", "Glare", EffectCategory.LIGHT_GLOW, EffectKernel.LENS_FLARE, raysParams, defaultColor = 0xFFFFFFFFL, kernelVariant = 1),
        EffectDefinition("anamorphic_streaks", "Streaks", EffectCategory.LIGHT_GLOW, EffectKernel.LENS_FLARE, raysParams, defaultColor = 0xFF88CCFFL, kernelVariant = 2),
        EffectDefinition("sunburst", "Sunburst", EffectCategory.LIGHT_GLOW, EffectKernel.LIGHT_RAYS, raysParams, defaultColor = 0xFFFFD166L, kernelVariant = 2),
        EffectDefinition("prism_flare", "Prism Flare", EffectCategory.LIGHT_GLOW, EffectKernel.LENS_FLARE, raysParams, defaultColor = 0xFFFF88EEL, kernelVariant = 3),
        EffectDefinition("warm_leak", "Warm Film Leak", EffectCategory.LIGHT_GLOW, EffectKernel.LIGHT_LEAK, raysParams, defaultColor = 0xFFFF6622L, kernelVariant = 1),
        EffectDefinition("cool_leak", "Cool Cyan Leak", EffectCategory.LIGHT_GLOW, EffectKernel.LIGHT_LEAK, raysParams, defaultColor = 0xFF22AAFFL, kernelVariant = 2),
        EffectDefinition("star_glint", "Star Glint", EffectCategory.LIGHT_GLOW, EffectKernel.LENS_FLARE, raysParams, defaultColor = 0xFFFFFFFFL, kernelVariant = 4),
        EffectDefinition("rim_backlight", "Rim Backlight", EffectCategory.LIGHT_GLOW, EffectKernel.GLOW_BLOOM, glowParams, defaultColor = 0xFFEE8237L, kernelVariant = 8),

        // 3. DISTORTION & WARP (18)
        EffectDefinition("displacement_map", "Displacement Map", EffectCategory.DISTORTION_WARP, EffectKernel.TURBULENT_DISPLACE, waveParams, kernelVariant = 0),
        EffectDefinition("turbulence", "Turbulence", EffectCategory.DISTORTION_WARP, EffectKernel.TURBULENT_DISPLACE, waveParams, kernelVariant = 1),
        EffectDefinition("wave_warp", "Wave Warp", EffectCategory.DISTORTION_WARP, EffectKernel.WAVE_RIPPLE, waveParams, kernelVariant = 0),
        EffectDefinition("ripple", "Ripple", EffectCategory.DISTORTION_WARP, EffectKernel.WAVE_RIPPLE, waveParams, kernelVariant = 1),
        EffectDefinition("twirl", "Twirl", EffectCategory.DISTORTION_WARP, EffectKernel.TWIRL_SWIRL, warpParams, kernelVariant = 0),
        EffectDefinition("pinch", "Pinch", EffectCategory.DISTORTION_WARP, EffectKernel.PINCH_BULGE, warpParams, kernelVariant = 0),
        EffectDefinition("bulge", "Bulge", EffectCategory.DISTORTION_WARP, EffectKernel.PINCH_BULGE, warpParams, kernelVariant = 1),
        EffectDefinition("spherize", "Spherize", EffectCategory.DISTORTION_WARP, EffectKernel.PINCH_BULGE, warpParams, kernelVariant = 2),
        EffectDefinition("fisheye", "Fisheye", EffectCategory.DISTORTION_WARP, EffectKernel.PINCH_BULGE, warpParams, kernelVariant = 3),
        EffectDefinition("liquify", "Liquify", EffectCategory.DISTORTION_WARP, EffectKernel.TWIRL_SWIRL, warpParams, kernelVariant = 1),
        EffectDefinition("mesh_warp", "Mesh Warp", EffectCategory.DISTORTION_WARP, EffectKernel.WAVE_RIPPLE, waveParams, kernelVariant = 2),
        EffectDefinition("heat_haze", "Heat Haze", EffectCategory.DISTORTION_WARP, EffectKernel.TURBULENT_DISPLACE, waveParams, kernelVariant = 2),
        EffectDefinition("water_surface", "Water Surface", EffectCategory.DISTORTION_WARP, EffectKernel.WAVE_RIPPLE, waveParams, kernelVariant = 3),
        EffectDefinition("vortex_swirl", "Vortex Swirl", EffectCategory.DISTORTION_WARP, EffectKernel.TWIRL_SWIRL, warpParams, kernelVariant = 2),
        EffectDefinition("barrel_lens", "Barrel Distortion", EffectCategory.DISTORTION_WARP, EffectKernel.PINCH_BULGE, warpParams, kernelVariant = 4),
        EffectDefinition("pincushion_lens", "Pincushion", EffectCategory.DISTORTION_WARP, EffectKernel.PINCH_BULGE, warpParams, kernelVariant = 5),
        EffectDefinition("polar_warp", "Polar Coordinates", EffectCategory.DISTORTION_WARP, EffectKernel.KALEIDOSCOPE_MIRROR, warpParams, kernelVariant = 2),
        EffectDefinition("shear_bend", "Arc Bend", EffectCategory.DISTORTION_WARP, EffectKernel.WAVE_RIPPLE, waveParams, kernelVariant = 4),

        // 4. GLITCH & DIGITAL (18)
        EffectDefinition("rgb_split", "RGB Split", EffectCategory.GLITCH_DIGITAL, EffectKernel.RGB_SPLIT, rgbSplitParams, kernelVariant = 0),
        EffectDefinition("chromatic_aberration", "Chromatic Aberration", EffectCategory.GLITCH_DIGITAL, EffectKernel.RGB_SPLIT, rgbSplitParams, kernelVariant = 2),
        EffectDefinition("vhs_tape", "VHS", EffectCategory.GLITCH_DIGITAL, EffectKernel.VHS_SCANLINES, vhsParams, kernelVariant = 0),
        EffectDefinition("scanlines", "Scanlines", EffectCategory.GLITCH_DIGITAL, EffectKernel.VHS_SCANLINES, vhsParams, kernelVariant = 1),
        EffectDefinition("pixel_sorting", "Pixel Sorting", EffectCategory.GLITCH_DIGITAL, EffectKernel.PIXEL_SORT_GLITCH, glitchParams, kernelVariant = 0),
        EffectDefinition("digital_corruption", "Digital Corruption", EffectCategory.GLITCH_DIGITAL, EffectKernel.PIXEL_SORT_GLITCH, glitchParams, kernelVariant = 1),
        EffectDefinition("frame_tear", "Frame Tear", EffectCategory.GLITCH_DIGITAL, EffectKernel.PIXEL_SORT_GLITCH, glitchParams, kernelVariant = 2),
        EffectDefinition("digital_noise", "Noise", EffectCategory.GLITCH_DIGITAL, EffectKernel.NOISE_STATIC, grainParams, kernelVariant = 0),
        EffectDefinition("tv_static", "Static", EffectCategory.GLITCH_DIGITAL, EffectKernel.NOISE_STATIC, grainParams, kernelVariant = 1),
        EffectDefinition("ghosting", "Ghosting", EffectCategory.GLITCH_DIGITAL, EffectKernel.DISSOLVE_ECHO, transitionParams, kernelVariant = 1),
        EffectDefinition("crt_monitor", "CRT Monitor", EffectCategory.GLITCH_DIGITAL, EffectKernel.VHS_SCANLINES, vhsParams, kernelVariant = 2),
        EffectDefinition("datamosh_shift", "Datamosh Shift", EffectCategory.GLITCH_DIGITAL, EffectKernel.PIXEL_SORT_GLITCH, glitchParams, kernelVariant = 3),
        EffectDefinition("signal_jitter", "Signal Jitter", EffectCategory.GLITCH_DIGITAL, EffectKernel.VHS_SCANLINES, vhsParams, kernelVariant = 3),
        EffectDefinition("interlace_lines", "Interlace", EffectCategory.GLITCH_DIGITAL, EffectKernel.VHS_SCANLINES, vhsParams, kernelVariant = 4),
        EffectDefinition("bitcrush_mosaic", "Mosaic Pixelate", EffectCategory.GLITCH_DIGITAL, EffectKernel.HALFTONE_DITHER, stylizeParams, kernelVariant = 2),
        EffectDefinition("hologram_glitch", "Hologram", EffectCategory.GLITCH_DIGITAL, EffectKernel.VHS_SCANLINES, vhsParams, defaultColor = 0xFF00E5FFL, kernelVariant = 5),
        EffectDefinition("bad_reception", "Bad Reception", EffectCategory.GLITCH_DIGITAL, EffectKernel.NOISE_STATIC, grainParams, kernelVariant = 2),
        EffectDefinition("channel_glitch", "Channel Glitch", EffectCategory.GLITCH_DIGITAL, EffectKernel.RGB_SPLIT, rgbSplitParams, kernelVariant = 3),

        // 5. COLOR & GRADING (18)
        EffectDefinition("hsl_adjust", "HSL", EffectCategory.COLOR_GRADING, EffectKernel.HSL_SELECTIVE, hslParams, kernelVariant = 0),
        EffectDefinition("rgb_curves", "Curves", EffectCategory.COLOR_GRADING, EffectKernel.CURVES_LEVELS, colorGradeParams, kernelVariant = 0),
        EffectDefinition("levels", "Levels", EffectCategory.COLOR_GRADING, EffectKernel.CURVES_LEVELS, colorGradeParams, kernelVariant = 1),
        EffectDefinition("color_balance", "Color Balance", EffectCategory.COLOR_GRADING, EffectKernel.COLOR_GRADE, colorGradeParams, kernelVariant = 0),
        EffectDefinition("colorize", "Colorize", EffectCategory.COLOR_GRADING, EffectKernel.GRADIENT_MAP, hslParams, defaultColor = 0xFFEE8237L, kernelVariant = 0),
        EffectDefinition("tint", "Tint", EffectCategory.COLOR_GRADING, EffectKernel.GRADIENT_MAP, hslParams, defaultColor = 0xFFEE8237L, kernelVariant = 1),
        EffectDefinition("gradient_map", "Gradient Map", EffectCategory.COLOR_GRADING, EffectKernel.GRADIENT_MAP, hslParams, defaultColor = 0xFFEE8237L, kernelVariant = 2),
        EffectDefinition("cinematic_lut", "LUT — Teal & Orange", EffectCategory.COLOR_GRADING, EffectKernel.COLOR_GRADE, colorGradeParams, kernelVariant = 1),
        EffectDefinition("exposure", "Exposure", EffectCategory.COLOR_GRADING, EffectKernel.COLOR_GRADE, colorGradeParams, kernelVariant = 2),
        EffectDefinition("contrast", "Contrast", EffectCategory.COLOR_GRADING, EffectKernel.COLOR_GRADE, colorGradeParams, kernelVariant = 3),
        EffectDefinition("saturation", "Saturation", EffectCategory.COLOR_GRADING, EffectKernel.HSL_SELECTIVE, hslParams, kernelVariant = 1),
        EffectDefinition("vibrance", "Vibrance", EffectCategory.COLOR_GRADING, EffectKernel.HSL_SELECTIVE, hslParams, kernelVariant = 2),
        EffectDefinition("temperature", "Temperature", EffectCategory.COLOR_GRADING, EffectKernel.COLOR_GRADE, colorGradeParams, kernelVariant = 4),
        EffectDefinition("selective_color", "Selective Color", EffectCategory.COLOR_GRADING, EffectKernel.HSL_SELECTIVE, hslParams, kernelVariant = 3),
        EffectDefinition("channel_mixer", "Channel Mixer", EffectCategory.COLOR_GRADING, EffectKernel.COLOR_GRADE, colorGradeParams, kernelVariant = 5),
        EffectDefinition("lut_noir", "LUT — Film Noir", EffectCategory.COLOR_GRADING, EffectKernel.COLOR_GRADE, colorGradeParams, kernelVariant = 6),
        EffectDefinition("lut_cyberpunk", "LUT — Cyberpunk", EffectCategory.COLOR_GRADING, EffectKernel.GRADIENT_MAP, hslParams, defaultColor = 0xFFFF2A85L, kernelVariant = 3),
        EffectDefinition("invert_colors", "Invert", EffectCategory.COLOR_GRADING, EffectKernel.THERMAL_SOLARIZE, stylizeParams, kernelVariant = 2),

        // 6. TEXTURE & DETAIL (18)
        EffectDefinition("sharpen", "Sharpen", EffectCategory.TEXTURE_DETAIL, EffectKernel.SHARPEN_UNSHARP, sharpenParams, kernelVariant = 0),
        EffectDefinition("unsharp_mask", "Unsharp Mask", EffectCategory.TEXTURE_DETAIL, EffectKernel.SHARPEN_UNSHARP, sharpenParams, kernelVariant = 1),
        EffectDefinition("emboss", "Emboss", EffectCategory.TEXTURE_DETAIL, EffectKernel.EMBOSS_EDGE, sharpenParams, kernelVariant = 0),
        EffectDefinition("edge_detect", "Edge Detect", EffectCategory.TEXTURE_DETAIL, EffectKernel.EMBOSS_EDGE, sharpenParams, kernelVariant = 1),
        EffectDefinition("film_grain", "Film Grain", EffectCategory.TEXTURE_DETAIL, EffectKernel.FILM_GRAIN_DUST, grainParams, kernelVariant = 0),
        EffectDefinition("vintage_dust", "Dust", EffectCategory.TEXTURE_DETAIL, EffectKernel.FILM_GRAIN_DUST, grainParams, kernelVariant = 1),
        EffectDefinition("film_scratches", "Scratches", EffectCategory.TEXTURE_DETAIL, EffectKernel.FILM_GRAIN_DUST, grainParams, kernelVariant = 2),
        EffectDefinition("halftone", "Halftone", EffectCategory.TEXTURE_DETAIL, EffectKernel.HALFTONE_DITHER, stylizeParams, kernelVariant = 0),
        EffectDefinition("dither", "Dither", EffectCategory.TEXTURE_DETAIL, EffectKernel.HALFTONE_DITHER, stylizeParams, kernelVariant = 1),
        EffectDefinition("noise_reduction", "Noise Reduction", EffectCategory.TEXTURE_DETAIL, EffectKernel.BOX_BLUR, blurParams, kernelVariant = 6),
        EffectDefinition("clarity_boost", "Clarity", EffectCategory.TEXTURE_DETAIL, EffectKernel.SHARPEN_UNSHARP, sharpenParams, kernelVariant = 2),
        EffectDefinition("high_pass", "High Pass", EffectCategory.TEXTURE_DETAIL, EffectKernel.EMBOSS_EDGE, sharpenParams, kernelVariant = 2),
        EffectDefinition("find_edges_neon", "Neon Edges", EffectCategory.TEXTURE_DETAIL, EffectKernel.EMBOSS_EDGE, sharpenParams, defaultColor = 0xFFEE8237L, kernelVariant = 3),
        EffectDefinition("paper_texture", "Paper Grain", EffectCategory.TEXTURE_DETAIL, EffectKernel.FILM_GRAIN_DUST, grainParams, kernelVariant = 3),
        EffectDefinition("crosshatch", "Crosshatch", EffectCategory.TEXTURE_DETAIL, EffectKernel.SKETCH_PAINTERLY, stylizeParams, kernelVariant = 2),
        EffectDefinition("stipple_dots", "Stipple", EffectCategory.TEXTURE_DETAIL, EffectKernel.HALFTONE_DITHER, stylizeParams, kernelVariant = 3),
        EffectDefinition("micro_contrast", "Micro Contrast", EffectCategory.TEXTURE_DETAIL, EffectKernel.SHARPEN_UNSHARP, sharpenParams, kernelVariant = 3),
        EffectDefinition("super_8_film", "Super 8 Texture", EffectCategory.TEXTURE_DETAIL, EffectKernel.FILM_GRAIN_DUST, grainParams, kernelVariant = 4),

        // 7. SHADOW & 3D (18)
        EffectDefinition("drop_shadow", "Drop Shadow", EffectCategory.SHADOW_3D, EffectKernel.DROP_LONG_SHADOW, shadowParams, defaultColor = 0xCC000000L, kernelVariant = 0),
        EffectDefinition("inner_shadow", "Inner Shadow", EffectCategory.SHADOW_3D, EffectKernel.DROP_LONG_SHADOW, shadowParams, defaultColor = 0xCC000000L, kernelVariant = 1),
        EffectDefinition("long_shadow", "Long Shadow", EffectCategory.SHADOW_3D, EffectKernel.DROP_LONG_SHADOW, shadowParams, defaultColor = 0xAA000000L, kernelVariant = 2),
        EffectDefinition("bevel_emboss", "Bevel", EffectCategory.SHADOW_3D, EffectKernel.BEVEL_REFLECTION, shadowParams, defaultColor = 0xFFFFFFFFL, kernelVariant = 0),
        EffectDefinition("extrusion_3d", "Extrusion", EffectCategory.SHADOW_3D, EffectKernel.DROP_LONG_SHADOW, shadowParams, defaultColor = 0xFF333333L, kernelVariant = 3),
        EffectDefinition("floor_reflection", "Reflection", EffectCategory.SHADOW_3D, EffectKernel.BEVEL_REFLECTION, shadowParams, kernelVariant = 1),
        EffectDefinition("depth_map", "Depth Map", EffectCategory.SHADOW_3D, EffectKernel.GRADIENT_MAP, hslParams, defaultColor = 0xFFFFFFFFL, kernelVariant = 4),
        EffectDefinition("ambient_occlusion", "Ambient Occlusion", EffectCategory.SHADOW_3D, EffectKernel.VIGNETTE_COMPOSITE, vignetteParams, kernelVariant = 1),
        EffectDefinition("specular_highlight", "Specular Highlight", EffectCategory.SHADOW_3D, EffectKernel.BEVEL_REFLECTION, shadowParams, defaultColor = 0xFFFFFFFFL, kernelVariant = 2),
        EffectDefinition("metallic_sheen", "Metallic Sheen", EffectCategory.SHADOW_3D, EffectKernel.BEVEL_REFLECTION, shadowParams, defaultColor = 0xFFDDE4FFL, kernelVariant = 3),
        EffectDefinition("glass_refraction", "Glass Surface", EffectCategory.SHADOW_3D, EffectKernel.BEVEL_REFLECTION, shadowParams, defaultColor = 0x88FFFFFFL, kernelVariant = 4),
        EffectDefinition("soft_contact_shadow", "Contact Shadow", EffectCategory.SHADOW_3D, EffectKernel.DROP_LONG_SHADOW, shadowParams, defaultColor = 0xBB000000L, kernelVariant = 4),
        EffectDefinition("neon_shadow", "Colored Shadow", EffectCategory.SHADOW_3D, EffectKernel.DROP_LONG_SHADOW, shadowParams, defaultColor = 0xBBEE8237L, kernelVariant = 5),
        EffectDefinition("rim_lighting", "Rim Lighting", EffectCategory.SHADOW_3D, EffectKernel.EMBOSS_EDGE, sharpenParams, defaultColor = 0xFFEE8237L, kernelVariant = 4),
        EffectDefinition("perspective_tilt", "3D Perspective", EffectCategory.SHADOW_3D, EffectKernel.BEVEL_REFLECTION, shadowParams, kernelVariant = 5),
        EffectDefinition("anaglyph_3d", "3D Anaglyph", EffectCategory.SHADOW_3D, EffectKernel.RGB_SPLIT, rgbSplitParams, kernelVariant = 4),
        EffectDefinition("bump_light", "Bump Relief", EffectCategory.SHADOW_3D, EffectKernel.EMBOSS_EDGE, sharpenParams, kernelVariant = 5),
        EffectDefinition("studio_key_light", "Studio Key Light", EffectCategory.SHADOW_3D, EffectKernel.LENS_FLARE, raysParams, defaultColor = 0xFFFFF4E0L, kernelVariant = 5),

        // 8. MASK & MATTE (18)
        EffectDefinition("alpha_matte", "Alpha Matte", EffectCategory.MASK_MATTE, EffectKernel.CHROMA_LUMA_KEY, keyParams, kernelVariant = 0),
        EffectDefinition("luma_matte", "Luma Matte", EffectCategory.MASK_MATTE, EffectKernel.CHROMA_LUMA_KEY, keyParams, kernelVariant = 1),
        EffectDefinition("chroma_key", "Chroma Key (Green)", EffectCategory.MASK_MATTE, EffectKernel.CHROMA_LUMA_KEY, keyParams, defaultColor = 0xFF00FF00L, kernelVariant = 2),
        EffectDefinition("color_key", "Color Key", EffectCategory.MASK_MATTE, EffectKernel.CHROMA_LUMA_KEY, keyParams, defaultColor = 0xFF0055FFL, kernelVariant = 3),
        EffectDefinition("linear_mask", "Linear Mask", EffectCategory.MASK_MATTE, EffectKernel.GRADIENT_SHAPE_MASK, transitionParams, kernelVariant = 0),
        EffectDefinition("radial_mask", "Radial Mask", EffectCategory.MASK_MATTE, EffectKernel.GRADIENT_SHAPE_MASK, transitionParams, kernelVariant = 1),
        EffectDefinition("gradient_mask", "Gradient Mask", EffectCategory.MASK_MATTE, EffectKernel.GRADIENT_SHAPE_MASK, transitionParams, kernelVariant = 2),
        EffectDefinition("shape_mask_circle", "Circle Mask", EffectCategory.MASK_MATTE, EffectKernel.GRADIENT_SHAPE_MASK, transitionParams, kernelVariant = 3),
        EffectDefinition("shape_mask_rect", "Rectangle Mask", EffectCategory.MASK_MATTE, EffectKernel.GRADIENT_SHAPE_MASK, transitionParams, kernelVariant = 4),
        EffectDefinition("mask_feather", "Mask Feather", EffectCategory.MASK_MATTE, EffectKernel.GRADIENT_SHAPE_MASK, transitionParams, kernelVariant = 5),
        EffectDefinition("mask_expansion", "Mask Expansion", EffectCategory.MASK_MATTE, EffectKernel.GRADIENT_SHAPE_MASK, transitionParams, kernelVariant = 6),
        EffectDefinition("split_matte", "Split Screen Matte", EffectCategory.MASK_MATTE, EffectKernel.GRADIENT_SHAPE_MASK, transitionParams, kernelVariant = 7),
        EffectDefinition("letterbox_bars", "Cinema Letterbox", EffectCategory.MASK_MATTE, EffectKernel.GRADIENT_SHAPE_MASK, transitionParams, kernelVariant = 8),
        EffectDefinition("vignette_alpha", "Soft Edge Vignette", EffectCategory.MASK_MATTE, EffectKernel.GRADIENT_SHAPE_MASK, transitionParams, kernelVariant = 9),
        EffectDefinition("blue_screen_key", "Blue Screen Key", EffectCategory.MASK_MATTE, EffectKernel.CHROMA_LUMA_KEY, keyParams, defaultColor = 0xFF0033FFL, kernelVariant = 4),
        EffectDefinition("black_knockout", "Unmultiply Black", EffectCategory.MASK_MATTE, EffectKernel.CHROMA_LUMA_KEY, keyParams, defaultColor = 0xFF000000L, kernelVariant = 5),
        EffectDefinition("white_knockout", "Unmultiply White", EffectCategory.MASK_MATTE, EffectKernel.CHROMA_LUMA_KEY, keyParams, defaultColor = 0xFFFFFFFFL, kernelVariant = 6),
        EffectDefinition("inverted_luma_key", "Inverted Luma Key", EffectCategory.MASK_MATTE, EffectKernel.CHROMA_LUMA_KEY, keyParams, kernelVariant = 7),

        // 9. STYLIZE & ARTISTIC (18)
        EffectDefinition("cartoon", "Cartoon", EffectCategory.STYLIZE_ARTISTIC, EffectKernel.POSTERIZE_CARTOON, stylizeParams, kernelVariant = 0),
        EffectDefinition("sketch", "Sketch", EffectCategory.STYLIZE_ARTISTIC, EffectKernel.SKETCH_PAINTERLY, stylizeParams, kernelVariant = 0),
        EffectDefinition("oil_paint", "Oil Paint", EffectCategory.STYLIZE_ARTISTIC, EffectKernel.POSTERIZE_CARTOON, stylizeParams, kernelVariant = 1),
        EffectDefinition("watercolor", "Watercolor", EffectCategory.STYLIZE_ARTISTIC, EffectKernel.POSTERIZE_CARTOON, stylizeParams, kernelVariant = 2),
        EffectDefinition("comic_book", "Comic Book", EffectCategory.STYLIZE_ARTISTIC, EffectKernel.POSTERIZE_CARTOON, stylizeParams, kernelVariant = 3),
        EffectDefinition("pencil_drawing", "Pencil Drawing", EffectCategory.STYLIZE_ARTISTIC, EffectKernel.SKETCH_PAINTERLY, stylizeParams, kernelVariant = 1),
        EffectDefinition("charcoal", "Charcoal", EffectCategory.STYLIZE_ARTISTIC, EffectKernel.SKETCH_PAINTERLY, stylizeParams, kernelVariant = 3),
        EffectDefinition("poster_art", "Poster Art", EffectCategory.STYLIZE_ARTISTIC, EffectKernel.POSTERIZE_CARTOON, stylizeParams, kernelVariant = 4),
        EffectDefinition("kaleidoscope", "Kaleidoscope", EffectCategory.STYLIZE_ARTISTIC, EffectKernel.KALEIDOSCOPE_MIRROR, warpParams, kernelVariant = 0),
        EffectDefinition("mirror_quad", "Mirror", EffectCategory.STYLIZE_ARTISTIC, EffectKernel.KALEIDOSCOPE_MIRROR, warpParams, kernelVariant = 1),
        EffectDefinition("thermal_vision", "Thermal Vision", EffectCategory.STYLIZE_ARTISTIC, EffectKernel.THERMAL_SOLARIZE, stylizeParams, kernelVariant = 0),
        EffectDefinition("solarize", "Solarize", EffectCategory.STYLIZE_ARTISTIC, EffectKernel.THERMAL_SOLARIZE, stylizeParams, kernelVariant = 1),
        EffectDefinition("night_vision", "Night Vision", EffectCategory.STYLIZE_ARTISTIC, EffectKernel.THERMAL_SOLARIZE, stylizeParams, kernelVariant = 3),
        EffectDefinition("duotone_orange", "X Studio Duotone", EffectCategory.STYLIZE_ARTISTIC, EffectKernel.GRADIENT_MAP, hslParams, defaultColor = 0xFFEE8237L, kernelVariant = 5),
        EffectDefinition("pop_art", "Pop Art", EffectCategory.STYLIZE_ARTISTIC, EffectKernel.POSTERIZE_CARTOON, stylizeParams, kernelVariant = 5),
        EffectDefinition("blueprint", "Blueprint", EffectCategory.STYLIZE_ARTISTIC, EffectKernel.SKETCH_PAINTERLY, stylizeParams, defaultColor = 0xFF0B3D91L, kernelVariant = 4),
        EffectDefinition("xray_scan", "X-Ray", EffectCategory.STYLIZE_ARTISTIC, EffectKernel.THERMAL_SOLARIZE, stylizeParams, kernelVariant = 4),
        EffectDefinition("ink_wash", "Ink Wash", EffectCategory.STYLIZE_ARTISTIC, EffectKernel.SKETCH_PAINTERLY, stylizeParams, kernelVariant = 5),

        // 10. TRANSITIONS & MOTION (18)
        EffectDefinition("directional_wipe", "Directional Wipe", EffectCategory.TRANSITIONS_MOTION, EffectKernel.WIPE_TRANSITION, transitionParams, kernelVariant = 0),
        EffectDefinition("radial_wipe", "Radial Wipe", EffectCategory.TRANSITIONS_MOTION, EffectKernel.WIPE_TRANSITION, transitionParams, kernelVariant = 1),
        EffectDefinition("luma_wipe", "Luma Wipe", EffectCategory.TRANSITIONS_MOTION, EffectKernel.WIPE_TRANSITION, transitionParams, kernelVariant = 2),
        EffectDefinition("zoom_transition", "Zoom Transition", EffectCategory.TRANSITIONS_MOTION, EffectKernel.RADIAL_ZOOM_BLUR, radialBlurParams, kernelVariant = 3),
        EffectDefinition("spin_transition", "Spin Transition", EffectCategory.TRANSITIONS_MOTION, EffectKernel.TWIRL_SWIRL, warpParams, kernelVariant = 3),
        EffectDefinition("glitch_transition", "Glitch Cut", EffectCategory.TRANSITIONS_MOTION, EffectKernel.PIXEL_SORT_GLITCH, glitchParams, kernelVariant = 4),
        EffectDefinition("pixel_dissolve", "Pixel Dissolve", EffectCategory.TRANSITIONS_MOTION, EffectKernel.DISSOLVE_ECHO, transitionParams, kernelVariant = 0),
        EffectDefinition("displacement_wipe", "Displacement Wipe", EffectCategory.TRANSITIONS_MOTION, EffectKernel.TURBULENT_DISPLACE, waveParams, kernelVariant = 3),
        EffectDefinition("mask_reveal", "Mask Reveal", EffectCategory.TRANSITIONS_MOTION, EffectKernel.WIPE_TRANSITION, transitionParams, kernelVariant = 3),
        EffectDefinition("motion_trail", "Motion Trail", EffectCategory.TRANSITIONS_MOTION, EffectKernel.DISSOLVE_ECHO, transitionParams, kernelVariant = 2),
        EffectDefinition("echo_trails", "Echo", EffectCategory.TRANSITIONS_MOTION, EffectKernel.DISSOLVE_ECHO, transitionParams, kernelVariant = 3),
        EffectDefinition("frame_blend", "Frame Blend", EffectCategory.TRANSITIONS_MOTION, EffectKernel.DIRECTIONAL_BLUR, dirBlurParams, kernelVariant = 3),
        EffectDefinition("iris_open", "Iris Reveal", EffectCategory.TRANSITIONS_MOTION, EffectKernel.WIPE_TRANSITION, transitionParams, kernelVariant = 4),
        EffectDefinition("blinds_wipe", "Venetian Blinds", EffectCategory.TRANSITIONS_MOTION, EffectKernel.WIPE_TRANSITION, transitionParams, kernelVariant = 5),
        EffectDefinition("flash_burn", "Film Burn Flash", EffectCategory.TRANSITIONS_MOTION, EffectKernel.LIGHT_LEAK, raysParams, defaultColor = 0xFFFF9944L, kernelVariant = 3),
        EffectDefinition("whip_pan", "Whip Pan Blur", EffectCategory.TRANSITIONS_MOTION, EffectKernel.DIRECTIONAL_BLUR, dirBlurParams, kernelVariant = 4),
        EffectDefinition("rgb_flash", "RGB Flash Cut", EffectCategory.TRANSITIONS_MOTION, EffectKernel.RGB_SPLIT, rgbSplitParams, kernelVariant = 5),
        EffectDefinition("shutter_slice", "Shutter Slice", EffectCategory.TRANSITIONS_MOTION, EffectKernel.WIPE_TRANSITION, transitionParams, kernelVariant = 6),

        // 11. PARTICLES (18)
        EffectDefinition("fx_sparks", "Ember Sparks", EffectCategory.PARTICLES, EffectKernel.PARTICLE_OVERLAY, particleFxParams, defaultColor = 0xFFEE8237L, kernelVariant = 0),
        EffectDefinition("fx_snow", "Falling Snow", EffectCategory.PARTICLES, EffectKernel.PARTICLE_OVERLAY, particleFxParams, defaultColor = 0xFFFFFFFFL, kernelVariant = 1),
        EffectDefinition("fx_rain", "Rain Streaks", EffectCategory.PARTICLES, EffectKernel.PARTICLE_OVERLAY, particleFxParams, defaultColor = 0xAACCEEFFL, kernelVariant = 2),
        EffectDefinition("fx_bokeh_particles", "Floating Bokeh", EffectCategory.PARTICLES, EffectKernel.PARTICLE_OVERLAY, particleFxParams, defaultColor = 0x88FFB27AL, kernelVariant = 3),
        EffectDefinition("fx_confetti", "Confetti Burst", EffectCategory.PARTICLES, EffectKernel.PARTICLE_OVERLAY, particleFxParams, defaultColor = 0xFFEE8237L, kernelVariant = 4),
        EffectDefinition("fx_starfield", "Starfield Drift", EffectCategory.PARTICLES, EffectKernel.PARTICLE_OVERLAY, particleFxParams, defaultColor = 0xFFFFFFFFL, kernelVariant = 5),
        EffectDefinition("fx_fireflies", "Fireflies", EffectCategory.PARTICLES, EffectKernel.PARTICLE_OVERLAY, particleFxParams, defaultColor = 0xFFFFE066L, kernelVariant = 6),
        EffectDefinition("fx_ash", "Floating Ash", EffectCategory.PARTICLES, EffectKernel.PARTICLE_OVERLAY, particleFxParams, defaultColor = 0xAA888888L, kernelVariant = 7),
        EffectDefinition("fx_dust_motes", "Sunlit Dust Motes", EffectCategory.PARTICLES, EffectKernel.PARTICLE_OVERLAY, particleFxParams, defaultColor = 0xAAFFF0D0L, kernelVariant = 8),
        EffectDefinition("fx_petals", "Drifting Petals", EffectCategory.PARTICLES, EffectKernel.PARTICLE_OVERLAY, particleFxParams, defaultColor = 0xFFFF99BBL, kernelVariant = 9),
        EffectDefinition("fx_matrix_rain", "Digital Rain", EffectCategory.PARTICLES, EffectKernel.PARTICLE_OVERLAY, particleFxParams, defaultColor = 0xFF33FF77L, kernelVariant = 10),
        EffectDefinition("fx_energy_sparks", "Plasma Sparks", EffectCategory.PARTICLES, EffectKernel.PARTICLE_OVERLAY, particleFxParams, defaultColor = 0xFF44DDFFL, kernelVariant = 11),
        EffectDefinition("fx_bubbles", "Glass Bubbles", EffectCategory.PARTICLES, EffectKernel.PARTICLE_OVERLAY, particleFxParams, defaultColor = 0x88CCEEFFL, kernelVariant = 12),
        EffectDefinition("fx_gold_glitter", "Gold Shimmer", EffectCategory.PARTICLES, EffectKernel.PARTICLE_OVERLAY, particleFxParams, defaultColor = 0xFFFFD700L, kernelVariant = 13),
        EffectDefinition("fx_smoke_puffs", "Smoke Wisps", EffectCategory.PARTICLES, EffectKernel.PARTICLE_OVERLAY, particleFxParams, defaultColor = 0x44CCCCCCL, kernelVariant = 14),
        EffectDefinition("fx_speed_lines", "Anime Speed Lines", EffectCategory.PARTICLES, EffectKernel.PARTICLE_OVERLAY, particleFxParams, defaultColor = 0xCCFFFFFFL, kernelVariant = 15),
        EffectDefinition("fx_hearts", "Floating Pulse Dots", EffectCategory.PARTICLES, EffectKernel.PARTICLE_OVERLAY, particleFxParams, defaultColor = 0xFFFF5577L, kernelVariant = 16),
        EffectDefinition("fx_nebula_stars", "Nebula Dust", EffectCategory.PARTICLES, EffectKernel.PARTICLE_OVERLAY, particleFxParams, defaultColor = 0xAA9966FFL, kernelVariant = 17),

        // 12. ADVANCED COMPOSITING (18)
        EffectDefinition("vignette", "Vignette", EffectCategory.ADVANCED_COMPOSITING, EffectKernel.VIGNETTE_COMPOSITE, vignetteParams, kernelVariant = 0),
        EffectDefinition("cinema_frame", "Cinema Scope Frame", EffectCategory.ADVANCED_COMPOSITING, EffectKernel.VIGNETTE_COMPOSITE, vignetteParams, kernelVariant = 2),
        EffectDefinition("grid_overlay", "Safe Area Grid", EffectCategory.ADVANCED_COMPOSITING, EffectKernel.VIGNETTE_COMPOSITE, vignetteParams, kernelVariant = 3),
        EffectDefinition("border_stroke", "Frame Border", EffectCategory.ADVANCED_COMPOSITING, EffectKernel.VIGNETTE_COMPOSITE, vignetteParams, defaultColor = 0xFFFFFFFFL, kernelVariant = 4),
        EffectDefinition("rounded_corners_fx", "Rounded Frame", EffectCategory.ADVANCED_COMPOSITING, EffectKernel.GRADIENT_SHAPE_MASK, transitionParams, kernelVariant = 10),
        EffectDefinition("split_tone", "Split Toning", EffectCategory.ADVANCED_COMPOSITING, EffectKernel.GRADIENT_MAP, hslParams, defaultColor = 0xFFEE8237L, kernelVariant = 6),
        EffectDefinition("fade_blacks", "Matte Faded Blacks", EffectCategory.ADVANCED_COMPOSITING, EffectKernel.CURVES_LEVELS, colorGradeParams, kernelVariant = 2),
        EffectDefinition("highlight_rolloff", "Highlight Roll-Off", EffectCategory.ADVANCED_COMPOSITING, EffectKernel.CURVES_LEVELS, colorGradeParams, kernelVariant = 3),
        EffectDefinition("tile_repeat", "Motion Tile", EffectCategory.ADVANCED_COMPOSITING, EffectKernel.KALEIDOSCOPE_MIRROR, warpParams, kernelVariant = 3),
        EffectDefinition("flip_mirror_h", "Mirror Horizontal", EffectCategory.ADVANCED_COMPOSITING, EffectKernel.KALEIDOSCOPE_MIRROR, warpParams, kernelVariant = 4),
        EffectDefinition("flip_mirror_v", "Mirror Vertical", EffectCategory.ADVANCED_COMPOSITING, EffectKernel.KALEIDOSCOPE_MIRROR, warpParams, kernelVariant = 5),
        EffectDefinition("chromatic_vignette", "Chromatic Vignette", EffectCategory.ADVANCED_COMPOSITING, EffectKernel.RGB_SPLIT, rgbSplitParams, kernelVariant = 6),
        EffectDefinition("glow_vignette", "Warm Glow Vignette", EffectCategory.ADVANCED_COMPOSITING, EffectKernel.VIGNETTE_COMPOSITE, vignetteParams, defaultColor = 0xFFEE8237L, kernelVariant = 5),
        EffectDefinition("bloom_threshold", "Specular Bloom Pass", EffectCategory.ADVANCED_COMPOSITING, EffectKernel.GLOW_BLOOM, glowParams, defaultColor = 0xFFFFFFFFL, kernelVariant = 9),
        EffectDefinition("dehaze", "Dehaze", EffectCategory.ADVANCED_COMPOSITING, EffectKernel.COLOR_GRADE, colorGradeParams, kernelVariant = 7),
        EffectDefinition("auto_contrast_comp", "Dynamic Contrast", EffectCategory.ADVANCED_COMPOSITING, EffectKernel.CURVES_LEVELS, colorGradeParams, kernelVariant = 4),
        EffectDefinition("color_wash", "Atmospheric Wash", EffectCategory.ADVANCED_COMPOSITING, EffectKernel.LIGHT_LEAK, raysParams, defaultColor = 0xFF334466L, kernelVariant = 4),
        EffectDefinition("rec_overlay", "CAM Viewfinder HUD", EffectCategory.ADVANCED_COMPOSITING, EffectKernel.VIGNETTE_COMPOSITE, vignetteParams, defaultColor = 0xFFEE8237L, kernelVariant = 6)
    )

    private val byIdMap: Map<String, EffectDefinition> = allEffects.associateBy { it.id }

    fun find(id: String): EffectDefinition? = byIdMap[id]

    fun byCategory(category: EffectCategory): List<EffectDefinition> =
        allEffects.filter { it.category == category }

    fun search(query: String, category: EffectCategory? = null): List<EffectDefinition> {
        val base = if (category == null) allEffects else byCategory(category)
        if (query.isBlank()) return base
        val q = query.trim().lowercase()
        return base.filter { it.name.lowercase().contains(q) || it.category.label.lowercase().contains(q) || it.id.contains(q) }
    }
}
