package com.xstudio.app.xmotion.engine

import com.xstudio.app.xmotion.model.AnimatableProperty
import com.xstudio.app.xmotion.model.EasingCurve
import com.xstudio.app.xmotion.model.EasingType
import com.xstudio.app.xmotion.model.LoopMode
import com.xstudio.app.xmotion.model.PropertyKeyframe
import com.xstudio.app.xmotion.model.SceneLayer
import com.xstudio.app.xmotion.model.Transform3D
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Deterministic pure-Kotlin animation & keyframe interpolation engine.
 * Shared identically by the interactive preview, Graph Editor, and offline MP4 exporter.
 */
object KeyframeEvaluator {

    data class EvaluatedTransform(
        val posX: Float,
        val posY: Float,
        val posZ: Float,
        val scaleX: Float,
        val scaleY: Float,
        val scaleZ: Float,
        val rotX: Float,
        val rotY: Float,
        val rotZ: Float,
        val anchorX: Float,
        val anchorY: Float,
        val skewX: Float,
        val skewY: Float,
        val perspective: Float,
        val flipH: Boolean,
        val flipV: Boolean,
        val opacity: Float
    )

    /**
     * Exact Newton-Raphson solver for cubic Bézier timing function P0=(0,0), P1=(x1,y1), P2=(x2,y2), P3=(1,1).
     */
    fun solveCubicBezier(progress: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val x = progress.coerceIn(0f, 1f)
        if (x <= 0f) return 0f
        if (x >= 1f) return 1f
        val cx1 = x1.coerceIn(0f, 1f)
        val cx2 = x2.coerceIn(0f, 1f)

        var u = x
        repeat(8) {
            val bx = cubicSample(u, cx1, cx2) - x
            val dbx = cubicDerivative(u, cx1, cx2)
            if (abs(bx) < 1e-5f || abs(dbx) < 1e-6f) return@repeat
            u = (u - bx / dbx).coerceIn(0f, 1f)
        }
        return cubicSample(u, y1, y2)
    }

    private fun cubicSample(u: Float, p1: Float, p2: Float): Float {
        val inv = 1f - u
        return 3f * inv * inv * u * p1 + 3f * inv * u * u * p2 + u * u * u
    }

    private fun cubicDerivative(u: Float, p1: Float, p2: Float): Float {
        val inv = 1f - u
        return 3f * inv * inv * p1 + 6f * inv * u * (p2 - p1) + 3f * u * u * (1f - p2)
    }

    fun applyEasing(progress: Float, curve: EasingCurve): Float {
        val t = progress.coerceIn(0f, 1f)
        return when (curve.type) {
            EasingType.LINEAR -> t
            EasingType.EASE_IN -> solveCubicBezier(t, 0.42f, 0f, 1f, 1f)
            EasingType.EASE_OUT -> solveCubicBezier(t, 0f, 0f, 0.58f, 1f)
            EasingType.EASE_IN_OUT -> solveCubicBezier(t, 0.42f, 0f, 0.58f, 1f)
            EasingType.CUBIC_BEZIER -> solveCubicBezier(t, curve.x1, curve.y1, curve.x2, curve.y2)
            EasingType.STEP -> if (t >= 1f) 1f else 0f
            EasingType.OVERSHOOT -> {
                val s = curve.tension.coerceIn(0.5f, 4f)
                val u = t - 1f
                u * u * ((s + 1f) * u + s) + 1f
            }
            EasingType.SPRING -> {
                val decay = (4.5f + curve.damping.coerceIn(0.1f, 1f) * 6f)
                val freq = (curve.tension.coerceIn(0.5f, 5f) * PI).toFloat()
                if (t == 0f || t == 1f) t
                else (1.0 - exp((-decay * t).toDouble()) * cos((freq * t).toDouble())).toFloat()
            }
            EasingType.BOUNCE -> bounceOut(t)
        }
    }

    private fun bounceOut(t: Float): Float {
        val n1 = 7.5625f
        val d1 = 2.75f
        return when {
            t < 1f / d1 -> n1 * t * t
            t < 2f / d1 -> { val u = t - 1.5f / d1; n1 * u * u + 0.75f }
            t < 2.5f / d1 -> { val u = t - 2.25f / d1; n1 * u * u + 0.9375f }
            else -> { val u = t - 2.625f / d1; n1 * u * u + 0.984375f }
        }
    }

    /** Remaps playhead time according to layer loop mode (NONE, LOOP, PING_PONG). */
    fun remapLayerTime(timeMs: Float, startMs: Int, endMs: Int, loopMode: LoopMode): Float {
        val span = (endMs - startMs).coerceAtLeast(1).toFloat()
        val rel = (timeMs - startMs).coerceAtLeast(0f)
        return when (loopMode) {
            LoopMode.NONE -> timeMs
            LoopMode.LOOP -> startMs + (rel % span)
            LoopMode.PING_PONG -> {
                val cycle = rel % (span * 2f)
                val mapped = if (cycle <= span) cycle else (span * 2f - cycle)
                startMs + mapped
            }
        }
    }

    fun evaluateProperty(
        keyframes: List<PropertyKeyframe>,
        property: AnimatableProperty,
        defaultValue: Float,
        timeMs: Float,
        effectInstanceId: String? = null,
        effectParamKey: String? = null
    ): Float {
        val matching = keyframes
            .filter {
                it.property == property &&
                    it.effectInstanceId == effectInstanceId &&
                    it.effectParamKey == effectParamKey
            }
            .sortedBy { it.timeMs }

        if (matching.isEmpty()) return defaultValue
        if (matching.size == 1 || timeMs <= matching.first().timeMs) return matching.first().value
        if (timeMs >= matching.last().timeMs) return matching.last().value

        for (i in 0 until matching.lastIndex) {
            val k0 = matching[i]
            val k1 = matching[i + 1]
            if (timeMs >= k0.timeMs && timeMs <= k1.timeMs) {
                val span = (k1.timeMs - k0.timeMs).coerceAtLeast(1).toFloat()
                val rawT = ((timeMs - k0.timeMs) / span).coerceIn(0f, 1f)
                val eased = applyEasing(rawT, k0.easing)
                return k0.value + (k1.value - k0.value) * eased
            }
        }
        return matching.last().value
    }

    /** Computes finite-difference velocity (units / second) for the Velocity Graph Editor. */
    fun evaluateVelocity(
        keyframes: List<PropertyKeyframe>,
        property: AnimatableProperty,
        defaultValue: Float,
        timeMs: Float,
        effectInstanceId: String? = null,
        effectParamKey: String? = null
    ): Float {
        val dt = 4f
        val v0 = evaluateProperty(keyframes, property, defaultValue, timeMs - dt, effectInstanceId, effectParamKey)
        val v1 = evaluateProperty(keyframes, property, defaultValue, timeMs + dt, effectInstanceId, effectParamKey)
        return (v1 - v0) / (2f * dt / 1000f)
    }

    fun evaluateLocalTransform(layer: SceneLayer, timeMs: Float): EvaluatedTransform {
        val t = remapLayerTime(timeMs, layer.startMs, layer.endMs, layer.loopMode)
        val base: Transform3D = layer.transform
        val kfs = layer.keyframes

        var posX = evaluateProperty(kfs, AnimatableProperty.POS_X, base.posX, t)
        var posY = evaluateProperty(kfs, AnimatableProperty.POS_Y, base.posY, t)
        val posZ = evaluateProperty(kfs, AnimatableProperty.POS_Z, base.posZ, t)
        val scaleX = evaluateProperty(kfs, AnimatableProperty.SCALE_X, base.scaleX, t)
        val scaleY = evaluateProperty(kfs, AnimatableProperty.SCALE_Y, base.scaleY, t)
        val scaleZ = evaluateProperty(kfs, AnimatableProperty.SCALE_Z, base.scaleZ, t)
        val rotX = evaluateProperty(kfs, AnimatableProperty.ROT_X, base.rotX, t)
        val rotY = evaluateProperty(kfs, AnimatableProperty.ROT_Y, base.rotY, t)
        var rotZ = evaluateProperty(kfs, AnimatableProperty.ROT_Z, base.rotZ, t)
        val anchorX = evaluateProperty(kfs, AnimatableProperty.ANCHOR_X, base.anchorX, t)
        val anchorY = evaluateProperty(kfs, AnimatableProperty.ANCHOR_Y, base.anchorY, t)
        val skewX = evaluateProperty(kfs, AnimatableProperty.SKEW_X, base.skewX, t)
        val skewY = evaluateProperty(kfs, AnimatableProperty.SKEW_Y, base.skewY, t)
        val opacity = evaluateProperty(kfs, AnimatableProperty.OPACITY, layer.opacity, t).coerceIn(0f, 1f)

        // Motion-path tangent auto-orient when followMotionPath is active
        if (layer.followMotionPath) {
            val dx = evaluateProperty(kfs, AnimatableProperty.POS_X, base.posX, t + 10f) -
                evaluateProperty(kfs, AnimatableProperty.POS_X, base.posX, t - 10f)
            val dy = evaluateProperty(kfs, AnimatableProperty.POS_Y, base.posY, t + 10f) -
                evaluateProperty(kfs, AnimatableProperty.POS_Y, base.posY, t - 10f)
            if (abs(dx) > 1e-4f || abs(dy) > 1e-4f) {
                rotZ += Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())).toFloat()
            }
        }

        return EvaluatedTransform(
            posX = posX,
            posY = posY,
            posZ = posZ,
            scaleX = scaleX,
            scaleY = scaleY,
            scaleZ = scaleZ,
            rotX = rotX,
            rotY = rotY,
            rotZ = rotZ,
            anchorX = anchorX,
            anchorY = anchorY,
            skewX = skewX,
            skewY = skewY,
            perspective = base.perspective,
            flipH = base.flipH,
            flipV = base.flipV,
            opacity = opacity
        )
    }

    /**
     * Resolves parent-child transform inheritance chain (with cycle protection).
     */
    fun resolveWorldTransform(
        layer: SceneLayer,
        allLayers: List<SceneLayer>,
        timeMs: Float
    ): EvaluatedTransform {
        val local = evaluateLocalTransform(layer, timeMs)
        val parentId = layer.parentId ?: return local
        val byId = allLayers.associateBy { it.id }
        val chain = ArrayList<SceneLayer>()
        var curId: String? = parentId
        val visited = hashSetOf(layer.id)
        while (curId != null && curId !in visited) {
            val p = byId[curId] ?: break
            visited.add(curId)
            chain.add(p)
            curId = p.parentId
        }
        if (chain.isEmpty()) return local

        var x = local.posX
        var y = local.posY
        var z = local.posZ
        var sx = local.scaleX
        var sy = local.scaleY
        var sz = local.scaleZ
        var rx = local.rotX
        var ry = local.rotY
        var rz = local.rotZ
        var opacity = local.opacity

        for (ancestor in chain) {
            val pt = evaluateLocalTransform(ancestor, timeMs)
            val dx = (x - 0.5f) * pt.scaleX
            val dy = (y - 0.5f) * pt.scaleY
            val rad = Math.toRadians(pt.rotZ.toDouble())
            val c = cos(rad).toFloat()
            val s = sin(rad).toFloat()
            x = pt.posX + dx * c - dy * s
            y = pt.posY + dx * s + dy * c
            z += pt.posZ
            sx *= pt.scaleX
            sy *= pt.scaleY
            sz *= pt.scaleZ
            rx += pt.rotX
            ry += pt.rotY
            rz += pt.rotZ
            opacity *= pt.opacity
        }

        return local.copy(
            posX = x,
            posY = y,
            posZ = z,
            scaleX = sx,
            scaleY = sy,
            scaleZ = sz,
            rotX = rx,
            rotY = ry,
            rotZ = rz,
            opacity = opacity.coerceIn(0f, 1f)
        )
    }

    /** Upserts a keyframe at [timeMs] (replacing any existing keyframe within 12 ms for the same property). */
    fun upsertKeyframe(
        existing: List<PropertyKeyframe>,
        kf: PropertyKeyframe
    ): List<PropertyKeyframe> {
        val filtered = existing.filterNot {
            it.property == kf.property &&
                it.effectInstanceId == kf.effectInstanceId &&
                it.effectParamKey == kf.effectParamKey &&
                abs(it.timeMs - kf.timeMs) <= 12
        }
        return (filtered + kf).sortedBy { it.timeMs }
    }

    /** Built-in animation presets that inject real keyframes into a layer. */
    fun applyAnimationPreset(layer: SceneLayer, presetId: String): List<PropertyKeyframe> {
        val s = layer.startMs
        val mid = (s + 550).coerceAtMost(layer.endMs)
        val outStart = (layer.endMs - 450).coerceAtLeast(s)
        var kfs = layer.keyframes
        fun add(prop: AnimatableProperty, t: Int, v: Float, curve: EasingCurve = EasingCurve.Snappy) {
            kfs = upsertKeyframe(kfs, PropertyKeyframe(property = prop, timeMs = t, value = v, easing = curve))
        }
        when (presetId) {
            "pop_in" -> {
                add(AnimatableProperty.SCALE_X, s, 0.2f, EasingCurve.Spring)
                add(AnimatableProperty.SCALE_Y, s, 0.2f, EasingCurve.Spring)
                add(AnimatableProperty.OPACITY, s, 0f, EasingCurve.EaseOut)
                add(AnimatableProperty.SCALE_X, mid, layer.transform.scaleX)
                add(AnimatableProperty.SCALE_Y, mid, layer.transform.scaleY)
                add(AnimatableProperty.OPACITY, mid, 1f)
            }
            "slide_up" -> {
                add(AnimatableProperty.POS_Y, s, (layer.transform.posY + 0.18f).coerceAtMost(1.2f), EasingCurve.Snappy)
                add(AnimatableProperty.OPACITY, s, 0f, EasingCurve.EaseOut)
                add(AnimatableProperty.POS_Y, mid, layer.transform.posY)
                add(AnimatableProperty.OPACITY, mid, 1f)
            }
            "spin_in" -> {
                add(AnimatableProperty.ROT_Z, s, layer.transform.rotZ - 180f, EasingCurve.Overshoot)
                add(AnimatableProperty.SCALE_X, s, 0.1f, EasingCurve.Overshoot)
                add(AnimatableProperty.SCALE_Y, s, 0.1f, EasingCurve.Overshoot)
                add(AnimatableProperty.ROT_Z, mid, layer.transform.rotZ)
                add(AnimatableProperty.SCALE_X, mid, layer.transform.scaleX)
                add(AnimatableProperty.SCALE_Y, mid, layer.transform.scaleY)
            }
            "bounce_drop" -> {
                add(AnimatableProperty.POS_Y, s, -0.15f, EasingCurve.Bounce)
                add(AnimatableProperty.POS_Y, (s + 900).coerceAtMost(layer.endMs), layer.transform.posY)
            }
            "fade_in_out" -> {
                add(AnimatableProperty.OPACITY, s, 0f, EasingCurve.EaseInOut)
                add(AnimatableProperty.OPACITY, mid, 1f, EasingCurve.Linear)
                add(AnimatableProperty.OPACITY, outStart, 1f, EasingCurve.EaseInOut)
                add(AnimatableProperty.OPACITY, layer.endMs, 0f)
            }
            "pulse_3d" -> {
                val half = (s + layer.endMs) / 2
                add(AnimatableProperty.ROT_Y, s, -22f, EasingCurve.EaseInOut)
                add(AnimatableProperty.ROT_Y, half, 22f, EasingCurve.EaseInOut)
                add(AnimatableProperty.ROT_Y, layer.endMs, -22f)
            }
        }
        return kfs
    }
}
