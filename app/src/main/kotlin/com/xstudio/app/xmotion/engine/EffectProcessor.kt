package com.xstudio.app.xmotion.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.xstudio.app.xmotion.model.AnimatableProperty
import com.xstudio.app.xmotion.model.EffectInstance
import com.xstudio.app.xmotion.model.PropertyKeyframe
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Real pixel & Canvas/ColorMatrix execution backend for every effect in [EffectRegistry].
 * Supports animated effect parameters via [KeyframeEvaluator] and executes identically
 * in both real-time preview (at adaptive preview resolution) and offline MP4 export.
 */
object EffectProcessor {

    fun applyEffectStack(
        source: Bitmap,
        effects: List<EffectInstance>,
        keyframes: List<PropertyKeyframe>,
        timeMs: Float
    ): Bitmap {
        var current = source
        for (fx in effects) {
            if (!fx.enabled || fx.opacity <= 0.001f) continue
            val def = EffectRegistry.find(fx.effectId) ?: continue
            val resolved = resolveParams(fx, def, keyframes, timeMs)
            val color = (fx.colorParams["color"] ?: def.defaultColor ?: 0xFFEE8237L).toInt()
            val processed = applySingleEffect(current, def, resolved, color, timeMs)
            if (processed !== current) {
                if (fx.opacity < 0.999f) {
                    val blended = current.copy(Bitmap.Config.ARGB_8888, true)
                    val c = Canvas(blended)
                    val p = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (fx.opacity * 255f).roundToInt().coerceIn(0, 255) }
                    c.drawBitmap(processed, 0f, 0f, p)
                    if (!processed.isRecycled) processed.recycle()
                    if (current !== source && !current.isRecycled) current.recycle()
                    current = blended
                } else {
                    if (current !== source && !current.isRecycled) current.recycle()
                    current = processed
                }
            }
        }
        return current
    }

    private fun resolveParams(
        fx: EffectInstance,
        def: EffectDefinition,
        keyframes: List<PropertyKeyframe>,
        timeMs: Float
    ): Map<String, Float> {
        val out = HashMap<String, Float>(def.params.size)
        for (p in def.params) {
            val base = fx.params[p.key] ?: p.defaultValue
            val animated = KeyframeEvaluator.evaluateProperty(
                keyframes = keyframes,
                property = AnimatableProperty.EFFECT_PARAM,
                defaultValue = base,
                timeMs = timeMs,
                effectInstanceId = fx.id,
                effectParamKey = p.key
            )
            out[p.key] = animated.coerceIn(p.min, p.max)
        }
        return out
    }

    private fun applySingleEffect(
        src: Bitmap,
        def: EffectDefinition,
        p: Map<String, Float>,
        color: Int,
        timeMs: Float
    ): Bitmap = when (def.kernel) {
        EffectKernel.BOX_BLUR -> separableBoxBlur(src, (p["radius"] ?: 8f).roundToInt(), (p["iterations"] ?: 2f).roundToInt())
        EffectKernel.DIRECTIONAL_BLUR -> directionalBlur(src, (p["radius"] ?: 10f).roundToInt(), p["angle"] ?: 0f)
        EffectKernel.RADIAL_ZOOM_BLUR -> radialZoomBlur(src, p["strength"] ?: 0.35f, p["centerX"] ?: 0.5f, p["centerY"] ?: 0.5f, spin = def.kernelVariant == 2)
        EffectKernel.TILT_SHIFT_BLUR -> tiltShiftBlur(src, (p["radius"] ?: 8f).roundToInt(), radial = def.kernelVariant == 1)
        EffectKernel.GLOW_BLOOM -> glowBloom(src, p["intensity"] ?: 1.2f, (p["radius"] ?: 10f).roundToInt(), p["threshold"] ?: 0.45f, color)
        EffectKernel.LIGHT_RAYS -> lightRays(src, p["intensity"] ?: 1.1f, p["length"] ?: 0.45f, p["centerX"] ?: 0.5f, p["centerY"] ?: 0.25f, color)
        EffectKernel.LENS_FLARE -> lensFlare(src, p["intensity"] ?: 1.1f, p["centerX"] ?: 0.5f, p["centerY"] ?: 0.3f, color, anamorphic = def.kernelVariant == 2)
        EffectKernel.LIGHT_LEAK -> lightLeak(src, p["intensity"] ?: 1.0f, p["centerX"] ?: 0.2f, p["centerY"] ?: 0.2f, color)
        EffectKernel.WAVE_RIPPLE -> waveRipple(src, p["amplitude"] ?: 14f, p["frequency"] ?: 4f, p["phase"] ?: 0f, ripple = def.kernelVariant == 1, timeMs = timeMs)
        EffectKernel.TWIRL_SWIRL -> twirlWarp(src, p["strength"] ?: 0.7f, p["radius"] ?: 0.5f, p["centerX"] ?: 0.5f, p["centerY"] ?: 0.5f)
        EffectKernel.PINCH_BULGE -> pinchBulge(src, (p["strength"] ?: 0.7f) * (if (def.kernelVariant == 0 || def.kernelVariant == 5) -1f else 1f), p["radius"] ?: 0.5f, p["centerX"] ?: 0.5f, p["centerY"] ?: 0.5f)
        EffectKernel.TURBULENT_DISPLACE -> turbulentDisplace(src, p["amplitude"] ?: 14f, p["frequency"] ?: 4f, p["phase"] ?: 0f, timeMs)
        EffectKernel.KALEIDOSCOPE_MIRROR -> kaleidoscopeMirror(src, def.kernelVariant, p["strength"] ?: 0.7f)
        EffectKernel.RGB_SPLIT -> rgbSplit(src, p["redOffset"] ?: 10f, p["greenOffset"] ?: 0f, p["blueOffset"] ?: -10f, p["angle"] ?: 0f)
        EffectKernel.VHS_SCANLINES -> vhsScanlines(src, (p["scanlines"] ?: 4f).roundToInt(), p["jitter"] ?: 8f, p["noise"] ?: 0.2f, p["bleed"] ?: 5f, timeMs, hologram = def.kernelVariant == 5)
        EffectKernel.PIXEL_SORT_GLITCH -> pixelSortGlitch(src, p["threshold"] ?: 0.45f, p["strength"] ?: 0.6f, (p["blocks"] ?: 14f).roundToInt(), (p["seed"] ?: 7f).roundToInt() + (timeMs / 90f).toInt())
        EffectKernel.NOISE_STATIC -> noiseGrain(src, p["amount"] ?: 0.3f, (p["monochrome"] ?: 0.7f) > 0.5f, (p["seed"] ?: 13f).roundToInt() + (timeMs / 40f).toInt(), scratches = false, dust = false)
        EffectKernel.COLOR_GRADE -> colorGrade(src, p["exposure"] ?: 0f, p["contrast"] ?: 1.15f, p["saturation"] ?: 1.1f, p["temperature"] ?: 0f, p["tint"] ?: 0f, noir = def.kernelVariant == 6, tealOrange = def.kernelVariant == 1)
        EffectKernel.HSL_SELECTIVE -> hslAdjust(src, p["hue"] ?: 0f, p["saturation"] ?: 1.15f, p["lightness"] ?: 0f)
        EffectKernel.GRADIENT_MAP -> gradientMap(src, color, p["saturation"] ?: 1f)
        EffectKernel.CURVES_LEVELS -> curvesLevels(src, p["exposure"] ?: 0f, p["contrast"] ?: 1.2f, fadeBlacks = def.kernelVariant == 2)
        EffectKernel.SHARPEN_UNSHARP -> sharpenUnsharp(src, p["amount"] ?: 1.1f)
        EffectKernel.EMBOSS_EDGE -> embossEdge(src, p["amount"] ?: 1.1f, edgeOnly = def.kernelVariant == 1 || def.kernelVariant == 3, neonColor = if (def.kernelVariant == 3 || def.kernelVariant == 4) color else null)
        EffectKernel.FILM_GRAIN_DUST -> noiseGrain(src, p["amount"] ?: 0.28f, (p["monochrome"] ?: 0.7f) > 0.5f, (p["seed"] ?: 13f).roundToInt() + (timeMs / 50f).toInt(), scratches = def.kernelVariant == 2 || def.kernelVariant == 4, dust = def.kernelVariant == 1 || def.kernelVariant == 4)
        EffectKernel.HALFTONE_DITHER -> halftoneMosaic(src, (p["levels"] ?: 6f).roundToInt().coerceIn(2, 16), mosaic = def.kernelVariant == 2)
        EffectKernel.DROP_LONG_SHADOW -> dropLongShadow(src, p["distance"] ?: 14f, p["angle"] ?: 135f, p["blur"] ?: 10f, p["opacity"] ?: 0.65f, color, longShadow = def.kernelVariant == 2 || def.kernelVariant == 3)
        EffectKernel.BEVEL_REFLECTION -> bevelReflection(src, p["distance"] ?: 14f, p["opacity"] ?: 0.65f, color, reflection = def.kernelVariant == 1)
        EffectKernel.CHROMA_LUMA_KEY -> chromaLumaKey(src, p["tolerance"] ?: 0.28f, p["softness"] ?: 0.12f, (p["invert"] ?: 0f) > 0.5f, color, lumaMode = def.kernelVariant == 1 || def.kernelVariant == 7)
        EffectKernel.GRADIENT_SHAPE_MASK -> gradientShapeMask(src, p["progress"] ?: 0.5f, p["feather"] ?: 0.08f, p["angle"] ?: 0f, def.kernelVariant)
        EffectKernel.POSTERIZE_CARTOON -> posterizeCartoon(src, (p["levels"] ?: 6f).roundToInt().coerceIn(2, 16), p["edgeStrength"] ?: 0.8f)
        EffectKernel.SKETCH_PAINTERLY -> sketchPainterly(src, p["edgeStrength"] ?: 0.9f, blueprint = def.kernelVariant == 4)
        EffectKernel.THERMAL_SOLARIZE -> thermalSolarize(src, def.kernelVariant)
        EffectKernel.WIPE_TRANSITION -> wipeTransition(src, p["progress"] ?: 0.5f, p["feather"] ?: 0.08f, p["angle"] ?: 0f, def.kernelVariant)
        EffectKernel.DISSOLVE_ECHO -> dissolveEcho(src, p["progress"] ?: 0.5f, echoMode = def.kernelVariant >= 1)
        EffectKernel.PARTICLE_OVERLAY -> particleOverlay(src, (p["density"] ?: 40f).roundToInt(), p["size"] ?: 6f, p["speed"] ?: 0.6f, p["intensity"] ?: 0.85f, color, def.kernelVariant, timeMs)
        EffectKernel.VIGNETTE_COMPOSITE -> vignetteComposite(src, p["radius"] ?: 0.68f, p["softness"] ?: 0.45f, p["strength"] ?: 0.65f, color, def.kernelVariant)
    }

    // ------------------------------------------------------------------ Blur Kernels

    fun separableBoxBlur(src: Bitmap, radius: Int, passes: Int = 2): Bitmap {
        val r = radius.coerceIn(1, 32)
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)
        val clampedPasses = passes.coerceIn(1, 3)

        repeat(clampedPasses) {
            // Horizontal pass (sliding window O(w*h))
            val div = 2 * r + 1
            for (y in 0 until h) {
                val row = y * w
                var sa = 0; var sr = 0; var sg = 0; var sb = 0
                for (i in -r..r) {
                    val c = pix[row + i.coerceIn(0, w - 1)]
                    sa += (c ushr 24) and 0xFF
                    sr += (c ushr 16) and 0xFF
                    sg += (c ushr 8) and 0xFF
                    sb += c and 0xFF
                }
                for (x in 0 until w) {
                    tmp[row + x] = ((sa / div) shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                    val addC = pix[row + (x + r + 1).coerceAtMost(w - 1)]
                    val remC = pix[row + (x - r).coerceAtLeast(0)]
                    sa += ((addC ushr 24) and 0xFF) - ((remC ushr 24) and 0xFF)
                    sr += ((addC ushr 16) and 0xFF) - ((remC ushr 16) and 0xFF)
                    sg += ((addC ushr 8) and 0xFF) - ((remC ushr 8) and 0xFF)
                    sb += (addC and 0xFF) - (remC and 0xFF)
                }
            }
            // Vertical pass
            for (x in 0 until w) {
                var sa = 0; var sr = 0; var sg = 0; var sb = 0
                for (i in -r..r) {
                    val c = tmp[i.coerceIn(0, h - 1) * w + x]
                    sa += (c ushr 24) and 0xFF
                    sr += (c ushr 16) and 0xFF
                    sg += (c ushr 8) and 0xFF
                    sb += c and 0xFF
                }
                for (y in 0 until h) {
                    pix[y * w + x] = ((sa / div) shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                    val addC = tmp[(y + r + 1).coerceAtMost(h - 1) * w + x]
                    val remC = tmp[(y - r).coerceAtLeast(0) * w + x]
                    sa += ((addC ushr 24) and 0xFF) - ((remC ushr 24) and 0xFF)
                    sr += ((addC ushr 16) and 0xFF) - ((remC ushr 16) and 0xFF)
                    sg += ((addC ushr 8) and 0xFF) - ((remC ushr 8) and 0xFF)
                    sb += (addC and 0xFF) - (remC and 0xFF)
                }
            }
        }
        return Bitmap.createBitmap(pix, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun directionalBlur(src: Bitmap, distance: Int, angleDeg: Float): Bitmap {
        val w = src.width; val h = src.height
        val inp = IntArray(w * h); val out = IntArray(w * h)
        src.getPixels(inp, 0, w, 0, 0, w, h)
        val steps = distance.coerceIn(2, 16)
        val rad = Math.toRadians(angleDeg.toDouble())
        val dx = cos(rad).toFloat()
        val dy = sin(rad).toFloat()
        val count = steps * 2 + 1
        for (y in 0 until h) {
            for (x in 0 until w) {
                var sa = 0; var sr = 0; var sg = 0; var sb = 0
                for (k in -steps..steps) {
                    val sx = (x + k * dx).roundToInt().coerceIn(0, w - 1)
                    val sy = (y + k * dy).roundToInt().coerceIn(0, h - 1)
                    val c = inp[sy * w + sx]
                    sa += (c ushr 24) and 0xFF; sr += (c ushr 16) and 0xFF; sg += (c ushr 8) and 0xFF; sb += c and 0xFF
                }
                out[y * w + x] = ((sa / count) shl 24) or ((sr / count) shl 16) or ((sg / count) shl 8) or (sb / count)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun radialZoomBlur(src: Bitmap, strength: Float, cxNorm: Float, cyNorm: Float, spin: Boolean): Bitmap {
        val w = src.width; val h = src.height
        val inp = IntArray(w * h); val out = IntArray(w * h)
        src.getPixels(inp, 0, w, 0, 0, w, h)
        val cx = cxNorm * w; val cy = cyNorm * h
        val samples = 9
        val sFactor = strength.coerceIn(0.05f, 0.8f) * 0.25f
        for (y in 0 until h) {
            for (x in 0 until w) {
                var sa = 0; var sr = 0; var sg = 0; var sb = 0
                val vx = x - cx; val vy = y - cy
                for (i in 0 until samples) {
                    val f = (i.toFloat() / samples) * sFactor
                    val sx: Int; val sy: Int
                    if (spin) {
                        val a = f * 1.4f
                        val ca = cos(a); val si = sin(a)
                        sx = (cx + vx * ca - vy * si).roundToInt().coerceIn(0, w - 1)
                        sy = (cy + vx * si + vy * ca).roundToInt().coerceIn(0, h - 1)
                    } else {
                        val scale = 1f - f
                        sx = (cx + vx * scale).roundToInt().coerceIn(0, w - 1)
                        sy = (cy + vy * scale).roundToInt().coerceIn(0, h - 1)
                    }
                    val c = inp[sy * w + sx]
                    sa += (c ushr 24) and 0xFF; sr += (c ushr 16) and 0xFF; sg += (c ushr 8) and 0xFF; sb += c and 0xFF
                }
                out[y * w + x] = ((sa / samples) shl 24) or ((sr / samples) shl 16) or ((sg / samples) shl 8) or (sb / samples)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun tiltShiftBlur(src: Bitmap, radius: Int, radial: Boolean): Bitmap {
        val blurred = separableBoxBlur(src, radius, 2)
        val w = src.width; val h = src.height
        val a = IntArray(w * h); val b = IntArray(w * h); val out = IntArray(w * h)
        src.getPixels(a, 0, w, 0, 0, w, h)
        blurred.getPixels(b, 0, w, 0, 0, w, h)
        blurred.recycle()
        val cx = w * 0.5f; val cy = h * 0.5f; val maxD = hypot(cx, cy).coerceAtLeast(1f)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val dist = if (radial) hypot(x - cx, y - cy) / maxD else abs(y - cy) / (h * 0.5f)
                val t = ((dist - 0.22f) / 0.45f).coerceIn(0f, 1f)
                val idx = y * w + x
                out[idx] = lerpArgb(a[idx], b[idx], t)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    // ------------------------------------------------------------------ Light & Glow

    private fun glowBloom(src: Bitmap, intensity: Float, radius: Int, threshold: Float, tintColor: Int): Bitmap {
        val w = src.width; val h = src.height
        val inp = IntArray(w * h); val bright = IntArray(w * h)
        src.getPixels(inp, 0, w, 0, 0, w, h)
        val thr = (threshold * 255f).roundToInt()
        val tr = Color.red(tintColor) / 255f
        val tg = Color.green(tintColor) / 255f
        val tb = Color.blue(tintColor) / 255f
        for (i in inp.indices) {
            val c = inp[i]
            val a = (c ushr 24) and 0xFF
            val r = (c ushr 16) and 0xFF; val g = (c ushr 8) and 0xFF; val b = c and 0xFF
            val lum = (r * 77 + g * 150 + b * 29) ushr 8
            if (lum >= thr && a > 0) {
                val boost = ((lum - thr).toFloat() / (256 - thr).coerceAtLeast(1))
                bright[i] = (a shl 24) or
                    ((r * (0.5f + 0.5f * tr) * boost).roundToInt().coerceIn(0, 255) shl 16) or
                    ((g * (0.5f + 0.5f * tg) * boost).roundToInt().coerceIn(0, 255) shl 8) or
                    (b * (0.5f + 0.5f * tb) * boost).roundToInt().coerceIn(0, 255)
            }
        }
        val brightBmp = Bitmap.createBitmap(bright, w, h, Bitmap.Config.ARGB_8888)
        val blurred = separableBoxBlur(brightBmp, radius.coerceIn(2, 24), 2)
        brightBmp.recycle()
        val glowPix = IntArray(w * h)
        blurred.getPixels(glowPix, 0, w, 0, 0, w, h)
        blurred.recycle()
        val out = IntArray(w * h)
        for (i in inp.indices) {
            val c = inp[i]; val g = glowPix[i]
            val a = max((c ushr 24) and 0xFF, ((g ushr 24) and 0xFF))
            val r = (((c ushr 16) and 0xFF) + ((g ushr 16) and 0xFF) * intensity).roundToInt().coerceIn(0, 255)
            val gr = (((c ushr 8) and 0xFF) + ((g ushr 8) and 0xFF) * intensity).roundToInt().coerceIn(0, 255)
            val b = ((c and 0xFF) + (g and 0xFF) * intensity).roundToInt().coerceIn(0, 255)
            out[i] = (a shl 24) or (r shl 16) or (gr shl 8) or b
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun lightRays(src: Bitmap, intensity: Float, length: Float, cxNorm: Float, cyNorm: Float, color: Int): Bitmap {
        val zoom = radialZoomBlur(src, length.coerceIn(0.1f, 0.9f), cxNorm, cyNorm, spin = false)
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            alpha = (intensity.coerceIn(0f, 1.5f) / 1.5f * 200f).roundToInt().coerceIn(0, 255)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
            colorFilter = ColorMatrixColorFilter(tintMatrix(color))
        }
        canvas.drawBitmap(zoom, 0f, 0f, paint)
        zoom.recycle()
        return out
    }

    private fun lensFlare(src: Bitmap, intensity: Float, cxNorm: Float, cyNorm: Float, color: Int, anamorphic: Boolean): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val cx = cxNorm * out.width; val cy = cyNorm * out.height
        val maxR = min(out.width, out.height) * 0.45f * intensity.coerceIn(0.2f, 2f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN) }
        val cOpaque = Color.argb((190 * intensity.coerceIn(0f, 1.3f)).roundToInt().coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
        paint.shader = RadialGradient(cx, cy, maxR.coerceAtLeast(10f), intArrayOf(Color.WHITE, cOpaque, Color.TRANSPARENT), floatArrayOf(0f, 0.25f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, maxR, paint)
        if (anamorphic) {
            paint.shader = LinearGradient(0f, cy, out.width.toFloat(), cy, intArrayOf(Color.TRANSPARENT, cOpaque, Color.WHITE, cOpaque, Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, cy - maxR * 0.08f, out.width.toFloat(), cy + maxR * 0.08f, paint)
        }
        return out
    }

    private fun lightLeak(src: Bitmap, intensity: Float, cxNorm: Float, cyNorm: Float, color: Int): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN) }
        val r = max(out.width, out.height) * 0.75f
        val a = (intensity.coerceIn(0f, 1.5f) / 1.5f * 210f).roundToInt().coerceIn(0, 255)
        paint.shader = RadialGradient(
            cxNorm * out.width, cyNorm * out.height, r.coerceAtLeast(10f),
            intArrayOf(Color.argb(a, Color.red(color), Color.green(color), Color.blue(color)), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, out.width.toFloat(), out.height.toFloat(), paint)
        return out
    }

    // ------------------------------------------------------------------ Distortion & Warp

    private fun waveRipple(src: Bitmap, amp: Float, freq: Float, phaseDeg: Float, ripple: Boolean, timeMs: Float): Bitmap {
        val w = src.width; val h = src.height
        val inp = IntArray(w * h); val out = IntArray(w * h)
        src.getPixels(inp, 0, w, 0, 0, w, h)
        val ph = Math.toRadians(phaseDeg.toDouble()).toFloat() + timeMs * 0.004f
        val cx = w * 0.5f; val cy = h * 0.5f
        for (y in 0 until h) {
            for (x in 0 until w) {
                val sx: Int; val sy: Int
                if (ripple) {
                    val dx = x - cx; val dy = y - cy
                    val d = hypot(dx, dy).coerceAtLeast(1f)
                    val offset = sin(d / max(w, h) * freq * 2f * PI.toFloat() - ph) * amp
                    sx = (x + (dx / d) * offset).roundToInt().coerceIn(0, w - 1)
                    sy = (y + (dy / d) * offset).roundToInt().coerceIn(0, h - 1)
                } else {
                    val offset = sin(y.toFloat() / h * freq * 2f * PI.toFloat() + ph) * amp
                    sx = (x + offset).roundToInt().coerceIn(0, w - 1)
                    sy = y
                }
                out[y * w + x] = inp[sy * w + sx]
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun twirlWarp(src: Bitmap, strength: Float, radiusNorm: Float, cxNorm: Float, cyNorm: Float): Bitmap {
        val w = src.width; val h = src.height
        val inp = IntArray(w * h); val out = IntArray(w * h)
        src.getPixels(inp, 0, w, 0, 0, w, h)
        val cx = cxNorm * w; val cy = cyNorm * h
        val maxR = min(w, h) * radiusNorm.coerceIn(0.1f, 1f)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val dx = x - cx; val dy = y - cy
                val d = hypot(dx, dy)
                if (d < maxR) {
                    val pct = (maxR - d) / maxR
                    val theta = pct * pct * strength * 4f
                    val s = sin(theta); val c = cos(theta)
                    val sx = (cx + dx * c - dy * s).roundToInt().coerceIn(0, w - 1)
                    val sy = (cy + dx * s + dy * c).roundToInt().coerceIn(0, h - 1)
                    out[y * w + x] = inp[sy * w + sx]
                } else {
                    out[y * w + x] = inp[y * w + x]
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun pinchBulge(src: Bitmap, strength: Float, radiusNorm: Float, cxNorm: Float, cyNorm: Float): Bitmap {
        val w = src.width; val h = src.height
        val inp = IntArray(w * h); val out = IntArray(w * h)
        src.getPixels(inp, 0, w, 0, 0, w, h)
        val cx = cxNorm * w; val cy = cyNorm * h
        val maxR = min(w, h) * radiusNorm.coerceIn(0.1f, 1f)
        val power = if (strength >= 0f) 1f / (1f + strength) else 1f - strength
        for (y in 0 until h) {
            for (x in 0 until w) {
                val dx = x - cx; val dy = y - cy
                val d = hypot(dx, dy)
                if (d < maxR && d > 0.001f) {
                    val norm = d / maxR
                    val mapped = norm.pow(power) * maxR
                    val ratio = mapped / d
                    val sx = (cx + dx * ratio).roundToInt().coerceIn(0, w - 1)
                    val sy = (cy + dy * ratio).roundToInt().coerceIn(0, h - 1)
                    out[y * w + x] = inp[sy * w + sx]
                } else {
                    out[y * w + x] = inp[y * w + x]
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun turbulentDisplace(src: Bitmap, amp: Float, freq: Float, phaseDeg: Float, timeMs: Float): Bitmap {
        val w = src.width; val h = src.height
        val inp = IntArray(w * h); val out = IntArray(w * h)
        src.getPixels(inp, 0, w, 0, 0, w, h)
        val ph = Math.toRadians(phaseDeg.toDouble()).toFloat() + timeMs * 0.003f
        val f = freq * 0.02f
        for (y in 0 until h) {
            for (x in 0 until w) {
                val ox = sin(y * f + ph) * cos(x * f * 0.7f - ph) * amp
                val oy = cos(x * f + ph) * sin(y * f * 0.7f + ph) * amp
                val sx = (x + ox).roundToInt().coerceIn(0, w - 1)
                val sy = (y + oy).roundToInt().coerceIn(0, h - 1)
                out[y * w + x] = inp[sy * w + sx]
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun kaleidoscopeMirror(src: Bitmap, variant: Int, strength: Float): Bitmap {
        val w = src.width; val h = src.height
        val inp = IntArray(w * h); val out = IntArray(w * h)
        src.getPixels(inp, 0, w, 0, 0, w, h)
        val cx = w * 0.5f; val cy = h * 0.5f
        val segments = (4 + (abs(strength) * 6).roundToInt()).coerceIn(4, 12)
        val segAngle = (2.0 * PI / segments).toFloat()
        for (y in 0 until h) {
            for (x in 0 until w) {
                val sx: Int; val sy: Int
                when (variant) {
                    1 -> { sx = if (x < w / 2) x else w - 1 - x; sy = if (y < h / 2) y else h - 1 - y }
                    3 -> { sx = (x * 2) % w; sy = (y * 2) % h }
                    4 -> { sx = if (x < w / 2) x else w - 1 - x; sy = y }
                    5 -> { sx = x; sy = if (y < h / 2) y else h - 1 - y }
                    else -> {
                        val dx = x - cx; val dy = y - cy
                        val r = hypot(dx, dy)
                        var a = (atan2(dy.toDouble(), dx.toDouble()).toFloat() + (2f * PI.toFloat())) % segAngle
                        if (a > segAngle * 0.5f) a = segAngle - a
                        sx = (cx + r * cos(a)).roundToInt().coerceIn(0, w - 1)
                        sy = (cy + r * sin(a)).roundToInt().coerceIn(0, h - 1)
                    }
                }
                out[y * w + x] = inp[sy * w + sx]
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    // ------------------------------------------------------------------ Glitch & Digital

    private fun rgbSplit(src: Bitmap, rOff: Float, gOff: Float, bOff: Float, angleDeg: Float): Bitmap {
        val w = src.width; val h = src.height
        val inp = IntArray(w * h); val out = IntArray(w * h)
        src.getPixels(inp, 0, w, 0, 0, w, h)
        val rad = Math.toRadians(angleDeg.toDouble())
        val cx = cos(rad).toFloat(); val cy = sin(rad).toFloat()
        val rx = (rOff * cx).roundToInt(); val ry = (rOff * cy).roundToInt()
        val gx = (gOff * cx).roundToInt(); val gy = (gOff * cy).roundToInt()
        val bx = (bOff * cx).roundToInt(); val by = (bOff * cy).roundToInt()
        for (y in 0 until h) {
            for (x in 0 until w) {
                val cr = inp[(y + ry).coerceIn(0, h - 1) * w + (x + rx).coerceIn(0, w - 1)]
                val cg = inp[(y + gy).coerceIn(0, h - 1) * w + (x + gx).coerceIn(0, w - 1)]
                val cb = inp[(y + by).coerceIn(0, h - 1) * w + (x + bx).coerceIn(0, w - 1)]
                val a = max((cr ushr 24) and 0xFF, max((cg ushr 24) and 0xFF, (cb ushr 24) and 0xFF))
                out[y * w + x] = (a shl 24) or (cr and 0x00FF0000) or (cg and 0x0000FF00) or (cb and 0x000000FF)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun vhsScanlines(src: Bitmap, lineStep: Int, jitter: Float, noiseAmt: Float, bleed: Float, timeMs: Float, hologram: Boolean): Bitmap {
        val w = src.width; val h = src.height
        val inp = IntArray(w * h); val out = IntArray(w * h)
        src.getPixels(inp, 0, w, 0, 0, w, h)
        val step = lineStep.coerceIn(2, 12)
        val bleedPx = bleed.roundToInt().coerceIn(0, 16)
        val frameSeed = (timeMs / 33f).toInt()
        for (y in 0 until h) {
            val scanDark = if (y % step == 0) 0.72f else 1f
            val rowJitter = (sin(y * 0.08f + frameSeed * 0.7f) * jitter * 0.35f).roundToInt()
            for (x in 0 until w) {
                val sx = (x + rowJitter).coerceIn(0, w - 1)
                val c = inp[y * w + sx]
                val cBleed = inp[y * w + (sx + bleedPx).coerceIn(0, w - 1)]
                val a = (c ushr 24) and 0xFF
                val n = (hashFloat(x, y, frameSeed) - 0.5f) * 255f * noiseAmt
                var r = (((cBleed ushr 16) and 0xFF) * scanDark + n).roundToInt().coerceIn(0, 255)
                var g = (((c ushr 8) and 0xFF) * scanDark + n).roundToInt().coerceIn(0, 255)
                var b = ((c and 0xFF) * scanDark + n).roundToInt().coerceIn(0, 255)
                if (hologram) { r = (r * 0.35f).roundToInt(); g = (g * 0.95f).roundToInt(); b = min(255, (b * 1.25f).roundToInt()) }
                out[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun pixelSortGlitch(src: Bitmap, threshold: Float, strength: Float, blocks: Int, seed: Int): Bitmap {
        val w = src.width; val h = src.height
        val inp = IntArray(w * h); val out = inp.copyOf()
        src.getPixels(inp, 0, w, 0, 0, w, h)
        System.arraycopy(inp, 0, out, 0, inp.size)
        val sliceCount = blocks.coerceIn(2, 40)
        val maxShift = (w * 0.16f * strength).roundToInt().coerceAtLeast(1)
        for (i in 0 until sliceCount) {
            val y0 = (hashFloat(i, 1, seed) * h).toInt().coerceIn(0, h - 1)
            val sliceH = (4 + hashFloat(i, 2, seed) * (h / 10f)).toInt().coerceAtLeast(2)
            val shift = ((hashFloat(i, 3, seed) - 0.5f) * 2f * maxShift).roundToInt()
            val y1 = (y0 + sliceH).coerceAtMost(h)
            for (y in y0 until y1) {
                for (x in 0 until w) {
                    val sx = (x + shift).coerceIn(0, w - 1)
                    out[y * w + x] = inp[y * w + sx]
                }
            }
        }
        // Subtle luma stretch on high-threshold rows
        val thr = (threshold * 255f).toInt()
        for (y in 0 until h step 3) {
            var runStart = -1
            for (x in 0 until w) {
                val c = out[y * w + x]
                val lum = (((c ushr 16) and 0xFF) * 77 + ((c ushr 8) and 0xFF) * 150 + (c and 0xFF) * 29) ushr 8
                if (lum > thr && runStart < 0) runStart = x
                else if (lum <= thr && runStart >= 0) {
                    if (x - runStart in 4..48) out.sort(y * w + runStart, y * w + x)
                    runStart = -1
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    // ------------------------------------------------------------------ Color & Grading

    private fun colorGrade(src: Bitmap, exposure: Float, contrast: Float, saturation: Float, temp: Float, tint: Float, noir: Boolean, tealOrange: Boolean): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cm = ColorMatrix().apply { setSaturation(if (noir) 0f else saturation) }
        val expScale = 2f.pow(exposure)
        val c = if (noir) contrast * 1.25f else contrast
        val off = (-0.5f * c + 0.5f) * 255f
        val rMul = expScale * c * (1f + temp * 0.2f + if (tealOrange) 0.10f else 0f)
        val gMul = expScale * c * (1f + tint * 0.15f)
        val bMul = expScale * c * (1f - temp * 0.2f + if (tealOrange) 0.08f else 0f)
        cm.postConcat(ColorMatrix(floatArrayOf(
            rMul, 0f, 0f, 0f, off,
            0f, gMul, 0f, 0f, off,
            0f, 0f, bMul, 0f, off,
            0f, 0f, 0f, 1f, 0f
        )))
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(cm) }
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun hslAdjust(src: Bitmap, hueDeg: Float, sat: Float, light: Float): Bitmap {
        val w = src.width; val h = src.height
        val inp = IntArray(w * h); val out = IntArray(w * h)
        src.getPixels(inp, 0, w, 0, 0, w, h)
        val hsv = FloatArray(3)
        for (i in inp.indices) {
            val c = inp[i]
            val a = (c ushr 24) and 0xFF
            if (a == 0) { out[i] = 0; continue }
            Color.colorToHSV(c, hsv)
            hsv[0] = ((hsv[0] + hueDeg) % 360f + 360f) % 360f
            hsv[1] = (hsv[1] * sat).coerceIn(0f, 1f)
            hsv[2] = (hsv[2] + light).coerceIn(0f, 1f)
            out[i] = Color.HSVToColor(a, hsv)
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun gradientMap(src: Bitmap, accentColor: Int, mix: Float): Bitmap {
        val w = src.width; val h = src.height
        val inp = IntArray(w * h); val out = IntArray(w * h)
        src.getPixels(inp, 0, w, 0, 0, w, h)
        val ar = Color.red(accentColor); val ag = Color.green(accentColor); val ab = Color.blue(accentColor)
        val m = mix.coerceIn(0f, 1f)
        for (i in inp.indices) {
            val c = inp[i]
            val a = (c ushr 24) and 0xFF
            val r = (c ushr 16) and 0xFF; val g = (c ushr 8) and 0xFF; val b = c and 0xFF
            val t = (r * 0.299f + g * 0.587f + b * 0.114f) / 255f
            val mr = (ar * t + 255f * (t * t) * 0.35f).roundToInt().coerceIn(0, 255)
            val mg = (ag * t + 255f * (t * t) * 0.35f).roundToInt().coerceIn(0, 255)
            val mb = (ab * t + 255f * (t * t) * 0.35f).roundToInt().coerceIn(0, 255)
            val mapped = (a shl 24) or (mr shl 16) or (mg shl 8) or mb
            out[i] = lerpArgb(c, mapped, m)
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun curvesLevels(src: Bitmap, exposure: Float, contrast: Float, fadeBlacks: Boolean): Bitmap {
        val w = src.width; val h = src.height
        val inp = IntArray(w * h); val out = IntArray(w * h)
        src.getPixels(inp, 0, w, 0, 0, w, h)
        val lut = IntArray(256)
        val expM = 2f.pow(exposure)
        for (v in 0..255) {
            var n = (v / 255f) * expM
            n = ((n - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f)
            if (fadeBlacks) n = 0.08f + n * 0.88f
            lut[v] = (n * 255f).roundToInt().coerceIn(0, 255)
        }
        for (i in inp.indices) {
            val c = inp[i]
            out[i] = (c and 0xFF000000.toInt()) or
                (lut[(c ushr 16) and 0xFF] shl 16) or
                (lut[(c ushr 8) and 0xFF] shl 8) or
                lut[c and 0xFF]
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    // ------------------------------------------------------------------ Texture & Detail

    private fun sharpenUnsharp(src: Bitmap, amount: Float): Bitmap {
        val w = src.width; val h = src.height
        val inp = IntArray(w * h); val out = IntArray(w * h)
        src.getPixels(inp, 0, w, 0, 0, w, h)
        val k = amount * 0.55f
        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = inp[y * w + x]
                val l = inp[y * w + (x - 1).coerceAtLeast(0)]
                val ri = inp[y * w + (x + 1).coerceAtMost(w - 1)]
                val u = inp[(y - 1).coerceAtLeast(0) * w + x]
                val d = inp[(y + 1).coerceAtMost(h - 1) * w + x]
                val a = (c ushr 24) and 0xFF
                val r = (((c ushr 16) and 0xFF) + k * (4 * ((c ushr 16) and 0xFF) - ((l ushr 16) and 0xFF) - ((ri ushr 16) and 0xFF) - ((u ushr 16) and 0xFF) - ((d ushr 16) and 0xFF))).roundToInt().coerceIn(0, 255)
                val g = (((c ushr 8) and 0xFF) + k * (4 * ((c ushr 8) and 0xFF) - ((l ushr 8) and 0xFF) - ((ri ushr 8) and 0xFF) - ((u ushr 8) and 0xFF) - ((d ushr 8) and 0xFF))).roundToInt().coerceIn(0, 255)
                val b = ((c and 0xFF) + k * (4 * (c and 0xFF) - (l and 0xFF) - (ri and 0xFF) - (u and 0xFF) - (d and 0xFF))).roundToInt().coerceIn(0, 255)
                out[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun embossEdge(src: Bitmap, amount: Float, edgeOnly: Boolean, neonColor: Int?): Bitmap {
        val w = src.width; val h = src.height
        val inp = IntArray(w * h); val out = IntArray(w * h)
        src.getPixels(inp, 0, w, 0, 0, w, h)
        val nr = neonColor?.let { Color.red(it) } ?: 255
        val ng = neonColor?.let { Color.green(it) } ?: 255
        val nb = neonColor?.let { Color.blue(it) } ?: 255
        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = inp[y * w + x]
                val a = (c ushr 24) and 0xFF
                val tl = inp[(y - 1).coerceAtLeast(0) * w + (x - 1).coerceAtLeast(0)]
                val br = inp[(y + 1).coerceAtMost(h - 1) * w + (x + 1).coerceAtMost(w - 1)]
                val dr = (((br ushr 16) and 0xFF) - ((tl ushr 16) and 0xFF)) * amount
                val dg = (((br ushr 8) and 0xFF) - ((tl ushr 8) and 0xFF)) * amount
                val db = ((br and 0xFF) - (tl and 0xFF)) * amount
                if (edgeOnly) {
                    val mag = ((abs(dr) + abs(dg) + abs(db)) / 3f).coerceIn(0f, 255f) / 255f
                    out[y * w + x] = (a shl 24) or ((nr * mag).roundToInt() shl 16) or ((ng * mag).roundToInt() shl 8) or (nb * mag).roundToInt()
                } else {
                    val r = (128f + dr).roundToInt().coerceIn(0, 255)
                    val g = (128f + dg).roundToInt().coerceIn(0, 255)
                    val b = (128f + db).roundToInt().coerceIn(0, 255)
                    out[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun noiseGrain(src: Bitmap, amount: Float, mono: Boolean, seed: Int, scratches: Boolean, dust: Boolean): Bitmap {
        val w = src.width; val h = src.height
        val inp = IntArray(w * h); val out = IntArray(w * h)
        src.getPixels(inp, 0, w, 0, 0, w, h)
        val scale = amount * 140f
        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = inp[y * w + x]
                val a = (c ushr 24) and 0xFF
                val n1 = (hashFloat(x, y, seed) - 0.5f) * scale
                val n2 = if (mono) n1 else (hashFloat(x, y, seed + 17) - 0.5f) * scale
                val n3 = if (mono) n1 else (hashFloat(x, y, seed + 31) - 0.5f) * scale
                val r = (((c ushr 16) and 0xFF) + n1).roundToInt().coerceIn(0, 255)
                val g = (((c ushr 8) and 0xFF) + n2).roundToInt().coerceIn(0, 255)
                val b = ((c and 0xFF) + n3).roundToInt().coerceIn(0, 255)
                out[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        val bmp = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
        if (scratches || dust) {
            val canvas = Canvas(bmp)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(120, 255, 250, 235); strokeWidth = 1.5f }
            if (scratches) {
                for (i in 0 until 5) {
                    val sx = hashFloat(i, 7, seed) * w
                    canvas.drawLine(sx, 0f, sx + (hashFloat(i, 9, seed) - 0.5f) * 14f, h.toFloat(), paint)
                }
            }
            if (dust) {
                for (i in 0 until 24) {
                    canvas.drawCircle(hashFloat(i, 11, seed) * w, hashFloat(i, 13, seed) * h, 1f + hashFloat(i, 15, seed) * 2.5f, paint)
                }
            }
        }
        return bmp
    }

    private fun halftoneMosaic(src: Bitmap, cell: Int, mosaic: Boolean): Bitmap {
        val w = src.width; val h = src.height
        val step = cell.coerceIn(3, 24)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (y in 0 until h step step) {
            for (x in 0 until w step step) {
                val c = src.getPixel(x, y)
                if (Color.alpha(c) == 0) continue
                paint.color = c
                if (mosaic) {
                    canvas.drawRect(x.toFloat(), y.toFloat(), (x + step).toFloat(), (y + step).toFloat(), paint)
                } else {
                    val lum = (Color.red(c) * 0.299f + Color.green(c) * 0.587f + Color.blue(c) * 0.114f) / 255f
                    val r = (step * 0.52f * lum).coerceAtLeast(0.8f)
                    canvas.drawCircle(x + step * 0.5f, y + step * 0.5f, r, paint)
                }
            }
        }
        return out
    }

    // ------------------------------------------------------------------ Shadow, 3D & Masks

    private fun dropLongShadow(src: Bitmap, dist: Float, angleDeg: Float, blur: Float, opacity: Float, color: Int, longShadow: Boolean): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val rad = Math.toRadians(angleDeg.toDouble())
        val dx = (cos(rad) * dist).toFloat()
        val dy = (sin(rad) * dist).toFloat()
        val shadowTint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(solidAlphaTintMatrix(color))
            alpha = (opacity * 255f).roundToInt().coerceIn(0, 255)
        }
        if (longShadow) {
            val steps = dist.roundToInt().coerceIn(4, 24)
            for (i in steps downTo 1) {
                val f = i.toFloat() / steps
                shadowTint.alpha = ((1f - f * 0.7f) * opacity * 220f).roundToInt().coerceIn(0, 255)
                canvas.drawBitmap(src, dx * f, dy * f, shadowTint)
            }
        } else {
            val alphaCopy = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
            Canvas(alphaCopy).drawBitmap(src, dx, dy, shadowTint)
            val soft = if (blur >= 2f) separableBoxBlur(alphaCopy, (blur / 2f).roundToInt().coerceIn(1, 14), 1) else alphaCopy
            canvas.drawBitmap(soft, 0f, 0f, null)
            if (soft !== alphaCopy) alphaCopy.recycle()
            if (soft !== src) soft.recycle()
        }
        canvas.drawBitmap(src, 0f, 0f, null)
        return out
    }

    private fun bevelReflection(src: Bitmap, dist: Float, opacity: Float, color: Int, reflection: Boolean): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        if (reflection) {
            val grad = LinearGradient(0f, out.height * 0.5f, 0f, out.height.toFloat(), Color.argb((opacity * 120f).roundToInt(), 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            paint.shader = grad
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            canvas.drawRect(0f, out.height * 0.55f, out.width.toFloat(), out.height.toFloat(), paint)
        } else {
            val sheen = LinearGradient(0f, 0f, out.width.toFloat(), out.height.toFloat(),
                intArrayOf(Color.argb((opacity * 150f).roundToInt(), Color.red(color), Color.green(color), Color.blue(color)), Color.TRANSPARENT, Color.argb((opacity * 90f).roundToInt(), 0, 0, 0)),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            paint.shader = sheen
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            canvas.drawRect(0f, 0f, out.width.toFloat(), out.height.toFloat(), paint)
        }
        return out
    }

    private fun chromaLumaKey(src: Bitmap, tolerance: Float, softness: Float, invert: Boolean, keyColor: Int, lumaMode: Boolean): Bitmap {
        val w = src.width; val h = src.height
        val inp = IntArray(w * h); val out = IntArray(w * h)
        src.getPixels(inp, 0, w, 0, 0, w, h)
        val kr = Color.red(keyColor); val kg = Color.green(keyColor); val kb = Color.blue(keyColor)
        val tol = tolerance.coerceIn(0.01f, 0.95f)
        val soft = softness.coerceIn(0.01f, 0.5f)
        for (i in inp.indices) {
            val c = inp[i]
            val a = (c ushr 24) and 0xFF
            val r = (c ushr 16) and 0xFF; val g = (c ushr 8) and 0xFF; val b = c and 0xFF
            val dist = if (lumaMode) {
                (r * 0.299f + g * 0.587f + b * 0.114f) / 255f
            } else {
                sqrt(((r - kr) * (r - kr) + (g - kg) * (g - kg) + (b - kb) * (b - kb)).toFloat()) / 441.67f
            }
            var alphaKeep = ((dist - tol) / soft).coerceIn(0f, 1f)
            if (invert) alphaKeep = 1f - alphaKeep
            out[i] = ((a * alphaKeep).roundToInt().coerceIn(0, 255) shl 24) or (c and 0x00FFFFFF)
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun gradientShapeMask(src: Bitmap, progress: Float, feather: Float, angleDeg: Float, variant: Int): Bitmap {
        val w = src.width; val h = src.height
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
        val r = max(w, h) * progress.coerceIn(0.05f, 1f)
        when (variant) {
            1, 3, 9 -> {
                paint.shader = RadialGradient(w * 0.5f, h * 0.5f, r.coerceAtLeast(8f), intArrayOf(Color.WHITE, Color.WHITE, Color.TRANSPARENT), floatArrayOf(0f, (1f - feather).coerceIn(0.1f, 0.98f), 1f), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            }
            8 -> {
                val bar = h * 0.12f * progress
                paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_OVER)
                paint.color = Color.BLACK
                canvas.drawRect(0f, 0f, w.toFloat(), bar, paint)
                canvas.drawRect(0f, h - bar, w.toFloat(), h.toFloat(), paint)
            }
            else -> {
                val cut = w * progress
                paint.shader = LinearGradient(0f, 0f, w.toFloat(), 0f, intArrayOf(Color.WHITE, Color.WHITE, Color.TRANSPARENT), floatArrayOf(0f, (cut / w - feather).coerceIn(0f, 0.98f), (cut / w + feather).coerceIn(0.02f, 1f)), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            }
        }
        return out
    }

    // ------------------------------------------------------------------ Stylize, Transitions & Particles

    private fun posterizeCartoon(src: Bitmap, levels: Int, edgeStrength: Float): Bitmap {
        val w = src.width; val h = src.height
        val inp = IntArray(w * h); val out = IntArray(w * h)
        src.getPixels(inp, 0, w, 0, 0, w, h)
        val step = (255f / (levels - 1).coerceAtLeast(1))
        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = inp[y * w + x]
                val a = (c ushr 24) and 0xFF
                var r = (((((c ushr 16) and 0xFF) / step).roundToInt()) * step).roundToInt().coerceIn(0, 255)
                var g = (((((c ushr 8) and 0xFF) / step).roundToInt()) * step).roundToInt().coerceIn(0, 255)
                var b = ((((c and 0xFF) / step).roundToInt()) * step).roundToInt().coerceIn(0, 255)
                if (edgeStrength > 0.05f && x + 1 < w && y + 1 < h) {
                    val right = inp[y * w + x + 1]
                    val down = inp[(y + 1) * w + x]
                    val diff = abs(((c ushr 16) and 0xFF) - ((right ushr 16) and 0xFF)) + abs(((c ushr 8) and 0xFF) - ((down ushr 8) and 0xFF))
                    if (diff * edgeStrength > 55f) { r = (r * 0.25f).toInt(); g = (g * 0.25f).toInt(); b = (b * 0.25f).toInt() }
                }
                out[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun sketchPainterly(src: Bitmap, edgeStrength: Float, blueprint: Boolean): Bitmap {
        val w = src.width; val h = src.height
        val inp = IntArray(w * h); val out = IntArray(w * h)
        src.getPixels(inp, 0, w, 0, 0, w, h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = inp[y * w + x]
                val a = (c ushr 24) and 0xFF
                val r1 = inp[y * w + (x + 1).coerceAtMost(w - 1)]
                val d1 = inp[(y + 1).coerceAtMost(h - 1) * w + x]
                val l0 = (((c ushr 16) and 0xFF) * 77 + ((c ushr 8) and 0xFF) * 150 + (c and 0xFF) * 29) ushr 8
                val lr = (((r1 ushr 16) and 0xFF) * 77 + ((r1 ushr 8) and 0xFF) * 150 + (r1 and 0xFF) * 29) ushr 8
                val ld = (((d1 ushr 16) and 0xFF) * 77 + ((d1 ushr 8) and 0xFF) * 150 + (d1 and 0xFF) * 29) ushr 8
                val edge = ((abs(l0 - lr) + abs(l0 - ld)) * edgeStrength * 2.5f).roundToInt().coerceIn(0, 255)
                if (blueprint) {
                    val v = edge
                    out[y * w + x] = (a shl 24) or ((11 + v * 0.85f).roundToInt().coerceAtMost(255) shl 16) or ((61 + v * 0.75f).roundToInt().coerceAtMost(255) shl 8) or (145 + v * 0.45f).roundToInt().coerceAtMost(255)
                } else {
                    val v = (255 - edge).coerceIn(0, 255)
                    out[y * w + x] = (a shl 24) or (v shl 16) or (v shl 8) or v
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun thermalSolarize(src: Bitmap, variant: Int): Bitmap {
        val w = src.width; val h = src.height
        val inp = IntArray(w * h); val out = IntArray(w * h)
        src.getPixels(inp, 0, w, 0, 0, w, h)
        for (i in inp.indices) {
            val c = inp[i]
            val a = (c ushr 24) and 0xFF
            val r = (c ushr 16) and 0xFF; val g = (c ushr 8) and 0xFF; val b = c and 0xFF
            val lum = (r * 0.299f + g * 0.587f + b * 0.114f) / 255f
            out[i] = when (variant) {
                1 -> (a shl 24) or ((if (r > 128) 255 - r else r) shl 16) or ((if (g > 128) 255 - g else g) shl 8) or (if (b > 128) 255 - b else b)
                2, 4 -> (a shl 24) or ((255 - r) shl 16) or ((255 - g) shl 8) or (255 - b)
                3 -> (a shl 24) or ((lum * 40f).roundToInt() shl 16) or ((lum * 255f).roundToInt() shl 8) or (lum * 70f).roundToInt()
                else -> {
                    val tr = ((lum * 2f).coerceIn(0f, 1f) * 255f).roundToInt()
                    val tg = (((lum - 0.35f) * 2f).coerceIn(0f, 1f) * 255f).roundToInt()
                    val tb = (((1f - lum * 1.6f)).coerceIn(0f, 1f) * 255f).roundToInt()
                    (a shl 24) or (tr shl 16) or (tg shl 8) or tb
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun wipeTransition(src: Bitmap, progress: Float, feather: Float, angleDeg: Float, variant: Int): Bitmap =
        gradientShapeMask(src, progress, feather, angleDeg, variant)

    private fun dissolveEcho(src: Bitmap, progress: Float, echoMode: Boolean): Bitmap {
        val w = src.width; val h = src.height
        if (echoMode) {
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val p = Paint(Paint.FILTER_BITMAP_FLAG)
            for (i in 3 downTo 1) {
                p.alpha = (60 / i)
                canvas.drawBitmap(src, -i * 12f * progress, 0f, p)
            }
            p.alpha = 255
            canvas.drawBitmap(src, 0f, 0f, p)
            return out
        }
        val inp = IntArray(w * h); val out = IntArray(w * h)
        src.getPixels(inp, 0, w, 0, 0, w, h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                out[y * w + x] = if (hashFloat(x / 2, y / 2, 91) <= progress) inp[y * w + x] else 0
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun particleOverlay(src: Bitmap, density: Int, size: Float, speed: Float, intensity: Float, color: Int, variant: Int, timeMs: Float): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val count = density.coerceIn(5, 120)
        val tSec = timeMs / 1000f * speed.coerceIn(0.05f, 3f)
        val w = out.width.toFloat(); val h = out.height.toFloat()
        for (i in 0 until count) {
            val bx = hashFloat(i, 1, variant + 10)
            val by = hashFloat(i, 2, variant + 20)
            val sp = 0.4f + hashFloat(i, 3, variant + 30) * 0.9f
            val x = ((bx + sin(tSec * sp + i) * 0.08f) % 1f + 1f) % 1f * w
            val y = ((by + (if (variant == 0 || variant == 6) -tSec else tSec) * sp * 0.35f) % 1f + 1f) % 1f * h
            val r = size * (0.4f + hashFloat(i, 4, variant + 40) * 0.9f)
            paint.color = Color.argb((intensity * 220f * (0.5f + 0.5f * sin(tSec * 2f + i))).roundToInt().coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
            if (variant == 2 || variant == 15) {
                paint.strokeWidth = (r * 0.35f).coerceAtLeast(1.2f)
                canvas.drawLine(x, y, x + r * 0.5f, y + r * 3.5f, paint)
            } else {
                canvas.drawCircle(x, y, r, paint)
            }
        }
        return out
    }

    private fun vignetteComposite(src: Bitmap, radius: Float, softness: Float, strength: Float, color: Int, variant: Int): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val w = out.width.toFloat(); val h = out.height.toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        when (variant) {
            3 -> { // Safe Area Grid
                paint.color = Color.argb((strength * 140f).roundToInt(), 255, 255, 255)
                paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f
                canvas.drawLine(w / 3f, 0f, w / 3f, h, paint); canvas.drawLine(2f * w / 3f, 0f, 2f * w / 3f, h, paint)
                canvas.drawLine(0f, h / 3f, w, h / 3f, paint); canvas.drawLine(0f, 2f * h / 3f, w, 2f * h / 3f, paint)
            }
            4 -> { // Frame Border
                paint.color = color; paint.style = Paint.Style.STROKE; paint.strokeWidth = (min(w, h) * 0.04f * strength).coerceAtLeast(2f)
                canvas.drawRect(paint.strokeWidth / 2f, paint.strokeWidth / 2f, w - paint.strokeWidth / 2f, h - paint.strokeWidth / 2f, paint)
            }
            6 -> { // CAM Viewfinder HUD
                paint.color = color; paint.style = Paint.Style.STROKE; paint.strokeWidth = 3f
                val m = min(w, h) * 0.06f; val len = min(w, h) * 0.09f
                canvas.drawLine(m, m, m + len, m, paint); canvas.drawLine(m, m, m, m + len, paint)
                canvas.drawLine(w - m, m, w - m - len, m, paint); canvas.drawLine(w - m, m, w - m, m + len, paint)
                canvas.drawLine(m, h - m, m + len, h - m, paint); canvas.drawLine(m, h - m, m, h - m - len, paint)
                canvas.drawLine(w - m, h - m, w - m - len, h - m, paint); canvas.drawLine(w - m, h - m, w - m, h - m - len, paint)
            }
            else -> {
                val maxR = hypot(w * 0.5f, h * 0.5f).coerceAtLeast(10f)
                val vigColor = if (variant == 5) color else Color.BLACK
                val alpha = (strength * 230f).roundToInt().coerceIn(0, 255)
                val edge = Color.argb(alpha, Color.red(vigColor), Color.green(vigColor), Color.blue(vigColor))
                paint.shader = RadialGradient(w * 0.5f, h * 0.5f, maxR, intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, edge), floatArrayOf(0f, (radius * (1f - softness)).coerceIn(0.05f, 0.9f), 1f), Shader.TileMode.CLAMP)
                canvas.drawRect(RectF(0f, 0f, w, h), paint)
            }
        }
        return out
    }

    // ------------------------------------------------------------------ Helpers

    private fun lerpArgb(c1: Int, c2: Int, t: Float): Int {
        val inv = 1f - t
        val a = (((c1 ushr 24) and 0xFF) * inv + ((c2 ushr 24) and 0xFF) * t).roundToInt().coerceIn(0, 255)
        val r = (((c1 ushr 16) and 0xFF) * inv + ((c2 ushr 16) and 0xFF) * t).roundToInt().coerceIn(0, 255)
        val g = (((c1 ushr 8) and 0xFF) * inv + ((c2 ushr 8) and 0xFF) * t).roundToInt().coerceIn(0, 255)
        val b = ((c1 and 0xFF) * inv + (c2 and 0xFF) * t).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun tintMatrix(color: Int): ColorMatrix = ColorMatrix(floatArrayOf(
        Color.red(color) / 255f, 0f, 0f, 0f, 0f,
        0f, Color.green(color) / 255f, 0f, 0f, 0f,
        0f, 0f, Color.blue(color) / 255f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    ))

    private fun solidAlphaTintMatrix(color: Int): ColorMatrix = ColorMatrix(floatArrayOf(
        0f, 0f, 0f, 0f, Color.red(color).toFloat(),
        0f, 0f, 0f, 0f, Color.green(color).toFloat(),
        0f, 0f, 0f, 0f, Color.blue(color).toFloat(),
        0f, 0f, 0f, 1f, 0f
    ))

    private fun hashFloat(x: Int, y: Int, seed: Int): Float {
        var h = x * 374761393 + y * 668265263 + seed * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0x7FFFFFFF).toFloat() / 0x7FFFFFFF.toFloat()
    }
}
