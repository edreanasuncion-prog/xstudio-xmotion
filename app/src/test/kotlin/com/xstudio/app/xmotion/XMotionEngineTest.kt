package com.xstudio.app.xmotion

import com.xstudio.app.xmotion.engine.AlightMotionXmlAdapter
import com.xstudio.app.xmotion.engine.AudioEngine
import com.xstudio.app.xmotion.engine.EffectCategory
import com.xstudio.app.xmotion.engine.EffectRegistry
import com.xstudio.app.xmotion.engine.KeyframeEvaluator
import com.xstudio.app.xmotion.model.AnimatableProperty
import com.xstudio.app.xmotion.model.AudioClipSpec
import com.xstudio.app.xmotion.model.BooleanOp
import com.xstudio.app.xmotion.model.EasingCurve
import com.xstudio.app.xmotion.model.LayerType
import com.xstudio.app.xmotion.model.LoopMode
import com.xstudio.app.xmotion.model.PropertyKeyframe
import com.xstudio.app.xmotion.model.SceneLayer
import com.xstudio.app.xmotion.model.ShapeKind
import com.xstudio.app.xmotion.model.Transform3D
import com.xstudio.app.xmotion.model.VectorStyle
import com.xstudio.app.xmotion.model.XMotionComposition
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class XMotionEngineTest {

    @Test
    fun effectRegistry_hasAtLeast200DistinctEffectsAcrossAll12Categories() {
        val all = EffectRegistry.allEffects
        assertTrue("Expected at least 200 effects, found ${all.size}", all.size >= 200)
        assertEquals("All effect IDs must be unique", all.size, all.map { it.id }.toSet().size)
        for (cat in EffectCategory.entries) {
            val count = EffectRegistry.byCategory(cat).size
            assertTrue("Category ${cat.label} should have effects, found $count", count >= 15)
        }
        for (def in all) {
            assertTrue("Effect ${def.id} must have adjustable parameters", def.params.isNotEmpty())
            val inst = def.createInstance()
            assertEquals(def.id, inst.effectId)
            assertEquals(def.params.size, inst.params.size)
        }
    }

    @Test
    fun keyframeEvaluator_interpolatesLinearBezierSpringAndParentHierarchy() {
        val kfs = listOf(
            PropertyKeyframe(property = AnimatableProperty.POS_X, timeMs = 0, value = 0.2f, easing = EasingCurve.Linear),
            PropertyKeyframe(property = AnimatableProperty.POS_X, timeMs = 1000, value = 0.8f, easing = EasingCurve.Linear)
        )
        assertEquals(0.2f, KeyframeEvaluator.evaluateProperty(kfs, AnimatableProperty.POS_X, 0.5f, 0f), 1e-3f)
        assertEquals(0.5f, KeyframeEvaluator.evaluateProperty(kfs, AnimatableProperty.POS_X, 0.5f, 500f), 1e-3f)
        assertEquals(0.8f, KeyframeEvaluator.evaluateProperty(kfs, AnimatableProperty.POS_X, 0.5f, 1000f), 1e-3f)

        // Cubic Bézier endpoints and smooth midpoint
        assertEquals(0f, KeyframeEvaluator.solveCubicBezier(0f, 0.42f, 0f, 0.58f, 1f), 1e-4f)
        assertEquals(0.5f, KeyframeEvaluator.solveCubicBezier(0.5f, 0.42f, 0f, 0.58f, 1f), 1e-2f)
        assertEquals(1f, KeyframeEvaluator.solveCubicBezier(1f, 0.42f, 0f, 0.58f, 1f), 1e-4f)

        // Ping-pong time remapping
        assertEquals(500f, KeyframeEvaluator.remapLayerTime(1500f, 0, 1000, LoopMode.PING_PONG), 1e-2f)

        // Parent-child world transform inheritance
        val parent = SceneLayer(id = "p1", name = "Parent", type = LayerType.NULL_CONTROL, transform = Transform3D(posX = 0.7f, posY = 0.6f, scaleX = 2f, scaleY = 2f))
        val child = SceneLayer(id = "c1", name = "Child", type = LayerType.SHAPE, parentId = "p1", transform = Transform3D(posX = 0.6f, posY = 0.5f))
        val world = KeyframeEvaluator.resolveWorldTransform(child, listOf(parent, child), 0f)
        assertEquals(0.9f, world.posX, 1e-3f)
        assertEquals(2f, world.scaleX, 1e-3f)
    }

    @Test
    fun alightMotionXmlAdapter_parsesAarrggbbColorsKeyframesEffectsAndBlocksDtd() {
        assertEquals(0xFFEE8237L, AlightMotionXmlAdapter.parseColorHex("#ffee8237"))
        assertEquals(0x80112233L, AlightMotionXmlAdapter.parseColorHex("#80112233"))

        val xml = """
            <scene title="Test AM" width="1080" height="1920" fps="60">
              <shape id="s1" label="HeroBox" s=".roundrect" startTime="0" endTime="2000">
                <transform>
                  <location value="540,960">
                    <kf t="0.0" v="270,960" e="cubicBezier 0.42,0,0.58,1"/>
                    <kf t="1.0" v="810,960"/>
                  </location>
                  <scale value="1.2,1.2"/>
                  <rotation value="15"/>
                  <opacity value="0.9"/>
                </transform>
                <fillColor value="#ffee8237"/>
                <effect id="com.alightcreative.effects.gaussianblur"/>
              </shape>
              <text id="t1" label="Title" startTime="0" endTime="1500" size="64">
                <content>HELLO X MOTION</content>
              </text>
              <bookmark time="500"/>
            </scene>
        """.trimIndent()

        val report = AlightMotionXmlAdapter.parseXml(xml)
        assertEquals("Test AM", report.composition.name)
        assertEquals(2, report.importedLayers)
        assertEquals(4, report.importedKeyframes) // 2 location KFs * (X, Y)
        assertEquals(1, report.importedEffects)
        assertEquals(1, report.unsupported["bookmark"])
        assertEquals(0xFFEE8237L, report.composition.layers[0].vectorStyle?.fillColor)
        assertEquals(ShapeKind.ROUNDED_RECT, report.composition.layers[0].vectorStyle?.shapeKind)

        var blocked = false
        try {
            AlightMotionXmlAdapter.parseXml("<!DOCTYPE foo><scene/>")
        } catch (_: IllegalStateException) {
            blocked = true
        }
        assertTrue("DTD declarations must be rejected", blocked)
    }

    @Test
    fun composition_roundTripsCleanlyThroughKotlinxSerialization() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val comp = XMotionComposition(
            name = "Serialization Check",
            width = 1080,
            height = 1920,
            fps = 60,
            layers = listOf(
                SceneLayer(
                    name = "Vector Star",
                    type = LayerType.SHAPE,
                    vectorStyle = VectorStyle(shapeKind = ShapeKind.STAR, fillColor = 0xFFEE8237L),
                    effects = listOf(EffectRegistry.find("glow")!!.createInstance())
                )
            )
        )
        val encoded = json.encodeToString(comp)
        val decoded = json.decodeFromString<XMotionComposition>(encoded)
        assertEquals(comp.name, decoded.name)
        assertEquals(1, decoded.layers.size)
        assertEquals(ShapeKind.STAR, decoded.layers[0].vectorStyle?.shapeKind)
        assertEquals("glow", decoded.layers[0].effects[0].effectId)
    }

    @Test
    fun svgImportAndAudioEnvelope_workDeterministically() {
        val svg = """
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1000 1000">
              <rect x="100" y="100" width="400" height="200" rx="20" fill="#EE8237"/>
              <circle cx="500" cy="500" r="150" fill="#FFFFFF"/>
              <path d="M 100 100 L 400 100 L 250 400 Z" fill="#00E5FF"/>
            </svg>
        """.trimIndent()
        val layers = AlightMotionXmlAdapter.parseSvgToLayers(svg, 1080, 1920, 4000)
        assertEquals(3, layers.size)
        assertEquals(ShapeKind.ROUNDED_RECT, layers[0].vectorStyle?.shapeKind)
        assertEquals(ShapeKind.ELLIPSE, layers[1].vectorStyle?.shapeKind)
        assertEquals(ShapeKind.BEZIER_PATH, layers[2].vectorStyle?.shapeKind)
        assertEquals(3, layers[2].vectorStyle?.customNodes?.size)

        val audioLayer = SceneLayer(
            name = "Music",
            type = LayerType.AUDIO,
            startMs = 0,
            endMs = 4000,
            audio = AudioClipSpec(sourceUri = "content://test", volume = 1f, fadeInMs = 1000, fadeOutMs = 1000)
        )
        assertEquals(0.5f, AudioEngine.computeLayerGain(audioLayer, 500f), 1e-2f)
        assertEquals(1.0f, AudioEngine.computeLayerGain(audioLayer, 2000f), 1e-2f)
        assertEquals(0.5f, AudioEngine.computeLayerGain(audioLayer, 3500f), 1e-2f)
        assertEquals(0.0f, AudioEngine.computeLayerGain(audioLayer.copy(muted = true), 2000f), 1e-3f)
        assertTrue(BooleanOp.entries.size >= 5)
    }
}
