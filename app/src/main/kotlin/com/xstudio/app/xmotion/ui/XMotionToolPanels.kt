package com.xstudio.app.xmotion.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.xstudio.app.core.designsystem.XActionButton
import com.xstudio.app.core.designsystem.XChip
import com.xstudio.app.core.designsystem.XDarkBg
import com.xstudio.app.core.designsystem.XGlassBorder
import com.xstudio.app.core.designsystem.XKit
import com.xstudio.app.core.designsystem.XOrange
import com.xstudio.app.core.designsystem.XPanelBg
import com.xstudio.app.core.designsystem.XSecondaryBg
import com.xstudio.app.core.designsystem.XSectionLabel
import com.xstudio.app.core.designsystem.XSliderRow
import com.xstudio.app.core.designsystem.XVariant
import com.xstudio.app.core.designsystem.XWhite
import com.xstudio.app.core.designsystem.XWhiteMuted
import com.xstudio.app.picker.PickKind
import com.xstudio.app.picker.rememberXPicker
import com.xstudio.app.xmotion.EditorBottomTab
import com.xstudio.app.xmotion.XMotionUiState
import com.xstudio.app.xmotion.XMotionViewModel
import com.xstudio.app.xmotion.engine.AlightMotionXmlAdapter
import com.xstudio.app.xmotion.engine.EffectCategory
import com.xstudio.app.xmotion.engine.EffectRegistry
import com.xstudio.app.xmotion.engine.ExportCodec
import com.xstudio.app.xmotion.engine.ExportContainer
import com.xstudio.app.xmotion.engine.ExportQualityPreset
import com.xstudio.app.xmotion.model.AnimatableProperty
import com.xstudio.app.xmotion.model.BlendModeType
import com.xstudio.app.xmotion.model.BooleanOp
import com.xstudio.app.xmotion.model.ColorSpaceOption
import com.xstudio.app.xmotion.model.LayerType
import com.xstudio.app.xmotion.model.LoopMode
import com.xstudio.app.xmotion.model.MaskKind
import com.xstudio.app.xmotion.model.NodeKind
import com.xstudio.app.xmotion.model.ParticlePreset
import com.xstudio.app.xmotion.model.ShapeKind
import com.xstudio.app.xmotion.model.TextAlignMode
import com.xstudio.app.xmotion.model.TextAnimatorMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

private val SWATCH_COLORS = listOf(
    0xFFFFFFFFL, 0xFFEE8237L, 0xFFFFB27AL, 0xFFFF4D6DL,
    0xFF00E5FFL, 0xFF5BE3A8L, 0xFF9B6BFFL, 0xFFFFD166L, 0xFF000000L
)

@Composable
fun XMotionActiveToolPanel(
    state: XMotionUiState,
    viewModel: XMotionViewModel,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(XSecondaryBg)
            .border(1.dp, XGlassBorder, RoundedCornerShape(16.dp))
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        when (state.activeTab) {
            EditorBottomTab.LAYERS -> LayersToolPanel(state, viewModel)
            EditorBottomTab.EFFECTS -> EffectsToolPanel(state, viewModel)
            EditorBottomTab.TEXT -> TextToolPanel(state, viewModel)
            EditorBottomTab.MEDIA -> MediaToolPanel(state, viewModel)
            EditorBottomTab.TIMELINE -> TimelineToolPanel(state, viewModel)
            EditorBottomTab.XML -> XmlToolPanel(state, viewModel)
            EditorBottomTab.AUDIO -> AudioToolPanel(state, viewModel)
            EditorBottomTab.EXPORT -> ExportToolPanel(state, viewModel)
        }
    }
}

@Composable
private fun LayersToolPanel(state: XMotionUiState, viewModel: XMotionViewModel) {
    val comp = state.activeComposition ?: return
    val layer = state.primarySelectedLayer

    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        XChip("Select All", false, { viewModel.selectAllVisibleUnlocked() })
        XChip("Split", false, { viewModel.splitSelectedLayerAtPlayhead() }, icon = Icons.Default.ContentCut)
        XChip("Duplicate", false, { viewModel.duplicateSelectedLayers() }, icon = Icons.Default.ContentCopy)
        XChip("Copy", false, { viewModel.copySelectedLayers() })
        XChip("Paste", false, { viewModel.pasteLayers() })
        XChip("Group", false, { viewModel.groupSelectedLayers() })
        XChip("Precomp", false, { viewModel.createPrecompFromSelected() })
        XChip("Delete", false, { viewModel.deleteSelectedLayers() }, icon = Icons.Default.Delete)
    }

    if (layer == null) {
        Text("Tap a layer on the preview or timeline to transform, mask, parent, or blend it.", color = XWhiteMuted, fontSize = 12.sp)
        return
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("${layer.name} (${layer.type.label})", color = XOrange, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
        Row {
            IconButton(onClick = { viewModel.moveLayerOrder(layer.id, 1) }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.ArrowUpward, "Bring Forward", tint = XWhite, modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = { viewModel.moveLayerOrder(layer.id, -1) }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.ArrowDownward, "Send Backward", tint = XWhite, modifier = Modifier.size(16.dp))
            }
        }
    }

    // 2D + 3D Transform controls with keyframe buttons
    KeyframeSliderRow("Position X", layer.transform.posX, -0.2f..1.2f, "%.2f".format(layer.transform.posX),
        onChange = { v -> viewModel.updateLayer(layer.id, false) { it.copy(transform = it.transform.copy(posX = v)) } },
        onKeyframe = { viewModel.addOrUpdateKeyframe(layer.id, AnimatableProperty.POS_X, layer.transform.posX) }
    )
    KeyframeSliderRow("Position Y", layer.transform.posY, -0.2f..1.2f, "%.2f".format(layer.transform.posY),
        onChange = { v -> viewModel.updateLayer(layer.id, false) { it.copy(transform = it.transform.copy(posY = v)) } },
        onKeyframe = { viewModel.addOrUpdateKeyframe(layer.id, AnimatableProperty.POS_Y, layer.transform.posY) }
    )
    KeyframeSliderRow("Scale", layer.transform.scaleX, 0.1f..4.0f, "%.2fx".format(layer.transform.scaleX),
        onChange = { v -> viewModel.updateLayer(layer.id, false) { it.copy(transform = it.transform.copy(scaleX = v, scaleY = v)) } },
        onKeyframe = {
            viewModel.addOrUpdateKeyframe(layer.id, AnimatableProperty.SCALE_X, layer.transform.scaleX)
            viewModel.addOrUpdateKeyframe(layer.id, AnimatableProperty.SCALE_Y, layer.transform.scaleY)
        }
    )
    KeyframeSliderRow("Rotation Z", layer.transform.rotZ, -360f..360f, "${layer.transform.rotZ.roundToInt()}°",
        onChange = { v -> viewModel.updateLayer(layer.id, false) { it.copy(transform = it.transform.copy(rotZ = v)) } },
        onKeyframe = { viewModel.addOrUpdateKeyframe(layer.id, AnimatableProperty.ROT_Z, layer.transform.rotZ) }
    )
    KeyframeSliderRow("3D Rot X / Pitch", layer.transform.rotX, -85f..85f, "${layer.transform.rotX.roundToInt()}°",
        onChange = { v -> viewModel.updateLayer(layer.id, false) { it.copy(transform = it.transform.copy(rotX = v)) } },
        onKeyframe = { viewModel.addOrUpdateKeyframe(layer.id, AnimatableProperty.ROT_X, layer.transform.rotX) }
    )
    KeyframeSliderRow("3D Rot Y / Yaw", layer.transform.rotY, -85f..85f, "${layer.transform.rotY.roundToInt()}°",
        onChange = { v -> viewModel.updateLayer(layer.id, false) { it.copy(transform = it.transform.copy(rotY = v)) } },
        onKeyframe = { viewModel.addOrUpdateKeyframe(layer.id, AnimatableProperty.ROT_Y, layer.transform.rotY) }
    )
    KeyframeSliderRow("Opacity", layer.opacity, 0f..1f, "${(layer.opacity * 100).roundToInt()}%",
        onChange = { v -> viewModel.updateLayer(layer.id, false) { it.copy(opacity = v) } },
        onKeyframe = { viewModel.addOrUpdateKeyframe(layer.id, AnimatableProperty.OPACITY, layer.opacity) }
    )

    // Align & Flip
    XSectionLabel("Align & Flip")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("left" to "Left", "center_h" to "Center H", "right" to "Right", "top" to "Top", "center_v" to "Center V", "bottom" to "Bottom").forEach { (id, lbl) ->
            XChip(lbl, false, { viewModel.alignSelected(id) })
        }
        XChip("Flip H", layer.transform.flipH, { viewModel.updateLayer(layer.id) { it.copy(transform = it.transform.copy(flipH = !it.transform.flipH)) } })
        XChip("Flip V", layer.transform.flipV, { viewModel.updateLayer(layer.id) { it.copy(transform = it.transform.copy(flipV = !it.transform.flipV)) } })
    }

    // Blend Mode
    XSectionLabel("Blend Mode")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        BlendModeType.entries.forEach { bm ->
            XChip(bm.label, layer.blendMode == bm, { viewModel.updateLayer(layer.id) { it.copy(blendMode = bm) } })
        }
    }

    // Masking
    XSectionLabel("Mask & Matte")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        MaskKind.entries.forEach { mk ->
            XChip(mk.label, layer.mask.kind == mk, { viewModel.updateLayer(layer.id) { it.copy(mask = it.mask.copy(kind = mk)) } })
        }
        if (layer.mask.kind != MaskKind.NONE) {
            XChip("Invert", layer.mask.inverted, { viewModel.updateLayer(layer.id) { it.copy(mask = it.mask.copy(inverted = !it.mask.inverted)) } })
        }
    }

    // Parenting
    val potentialParents = comp.layers.filter { it.id != layer.id }
    if (potentialParents.isNotEmpty()) {
        XSectionLabel("Parent Layer")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            XChip("None", layer.parentId == null, { viewModel.updateLayer(layer.id) { it.copy(parentId = null) } })
            potentialParents.forEach { p ->
                XChip(p.name, layer.parentId == p.id, { viewModel.updateLayer(layer.id) { it.copy(parentId = p.id) } })
            }
        }
    }
}

@Composable
private fun EffectsToolPanel(state: XMotionUiState, viewModel: XMotionViewModel) {
    val layer = state.primarySelectedLayer
    var selectedCategory by remember { mutableStateOf<EffectCategory?>(null) }
    var search by remember { mutableStateOf("") }

    if (layer == null) {
        Text("Select a layer to browse and stack ${EffectRegistry.allEffects.size} GPU/DSP effects.", color = XWhiteMuted, fontSize = 12.sp)
        return
    }

    // Active Effect Stack with full customization
    if (layer.effects.isNotEmpty()) {
        XSectionLabel("Applied Effects (${layer.effects.size})")
        layer.effects.forEach { fx ->
            val def = EffectRegistry.find(fx.effectId)
            if (def != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(XDarkBg)
                        .border(1.dp, if (fx.enabled) XOrange.copy(alpha = 0.5f) else XGlassBorder, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(def.name, color = XWhite, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Switch(checked = fx.enabled, onCheckedChange = { on -> viewModel.updateEffect(layer.id, fx.id) { it.copy(enabled = on) } })
                        IconButton(onClick = { viewModel.moveEffect(layer.id, fx.id, -1) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.ArrowUpward, "Up", tint = XWhiteMuted, modifier = Modifier.size(15.dp))
                        }
                        IconButton(onClick = {
                            viewModel.updateEffect(layer.id, fx.id) { it.copy(params = def.params.associate { p -> p.key to p.defaultValue }) }
                        }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Refresh, "Reset", tint = XWhiteMuted, modifier = Modifier.size(15.dp))
                        }
                        IconButton(onClick = { viewModel.removeEffect(layer.id, fx.id) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Delete, "Remove", tint = XKit.Danger, modifier = Modifier.size(15.dp))
                        }
                    }
                    def.params.forEach { pDef ->
                        val curVal = fx.params[pDef.key] ?: pDef.defaultValue
                        XSliderRow(
                            label = pDef.label,
                            value = curVal,
                            onChange = { next ->
                                viewModel.updateEffect(layer.id, fx.id) { it.copy(params = it.params + (pDef.key to next)) }
                            },
                            range = pDef.min..pDef.max,
                            valueText = "${"%.2f".format(curVal)}${pDef.unit}"
                        )
                    }
                }
            }
        }
    }

    // Searchable 216-effect library
    XSectionLabel("Effects Library", "${EffectRegistry.allEffects.size} effects")
    OutlinedTextField(
        value = search,
        onValueChange = { search = it },
        placeholder = { Text("Search blur, glow, glitch, LUT, transition…", color = XWhiteMuted, fontSize = 12.sp) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XOrange, unfocusedBorderColor = XGlassBorder, focusedTextColor = XWhite, unfocusedTextColor = XWhite)
    )
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        XChip("All (${EffectRegistry.allEffects.size})", selectedCategory == null, { selectedCategory = null })
        EffectCategory.entries.forEach { cat ->
            XChip(cat.label, selectedCategory == cat, { selectedCategory = cat })
        }
    }
    val matches = remember(search, selectedCategory) { EffectRegistry.search(search, selectedCategory) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        matches.take(36).chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                pair.forEach { def ->
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(XPanelBg)
                            .clickable { viewModel.addEffectToSelected(def.id) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(def.name, color = XWhite, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            Text(def.category.label, color = XWhiteMuted, fontSize = 9.sp, maxLines = 1)
                        }
                        Icon(Icons.Default.Add, "Add", tint = XOrange, modifier = Modifier.size(16.dp))
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (matches.size > 36) {
            Text("Showing 36 of ${matches.size} matching effects — pick a category or type to narrow.", color = XWhiteMuted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun TextToolPanel(state: XMotionUiState, viewModel: XMotionViewModel) {
    val layer = state.primarySelectedLayer
    XActionButton("Add Text Layer", { viewModel.addTextLayer("X MOTION") }, icon = Icons.Default.Add, height = 40.dp, modifier = Modifier.fillMaxWidth())

    val ts = layer?.textStyle
    if (layer == null || ts == null) {
        Text("Add or select a Text layer to edit typography, custom TTF/OTF fonts, stroke, glow, 3D extrusion, and text animators.", color = XWhiteMuted, fontSize = 12.sp)
        return
    }

    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importCustomFont(layer.id, uri)
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        XActionButton(
            text = if (ts.customFontPath != null) "Change TTF/OTF Font" else "Import TTF / OTF Font",
            onClick = { fontPicker.launch(arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/octet-stream", "*/*")) },
            variant = XVariant.Secondary,
            height = 38.dp,
            modifier = Modifier.weight(1f)
        )
        if (ts.customFontPath != null) {
            XChip("Reset Font", false, { viewModel.updateLayer(layer.id) { it.copy(textStyle = ts.copy(customFontPath = null)) } })
        }
    }

    OutlinedTextField(
        value = ts.text,
        onValueChange = { txt -> viewModel.updateLayer(layer.id, false) { it.copy(name = txt.take(18).ifBlank { "Text" }, textStyle = ts.copy(text = txt)) } },
        label = { Text("Text Content") },
        modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XOrange, focusedTextColor = XWhite, unfocusedTextColor = XWhite)
    )

    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("sans-serif" to "Sans", "serif" to "Serif", "monospace" to "Mono").forEach { (fam, lbl) ->
            XChip(lbl, ts.fontFamily == fam, { viewModel.updateLayer(layer.id) { it.copy(textStyle = ts.copy(fontFamily = fam)) } })
        }
        XChip("Bold", ts.bold, { viewModel.updateLayer(layer.id) { it.copy(textStyle = ts.copy(bold = !ts.bold)) } })
        XChip("Italic", ts.italic, { viewModel.updateLayer(layer.id) { it.copy(textStyle = ts.copy(italic = !ts.italic)) } })
        TextAlignMode.entries.forEach { a ->
            XChip(a.label, ts.alignment == a, { viewModel.updateLayer(layer.id) { it.copy(textStyle = ts.copy(alignment = a)) } })
        }
    }

    ColorSwatchRow("Text Color", ts.fillColor) { c -> viewModel.updateLayer(layer.id) { it.copy(textStyle = ts.copy(fillColor = c)) } }
    XSliderRow("Font Size", ts.fontSizeSp, { v -> viewModel.updateLayer(layer.id, false) { it.copy(textStyle = ts.copy(fontSizeSp = v)) } }, 18f..160f, "${ts.fontSizeSp.roundToInt()}sp")
    XSliderRow("Letter Spacing", ts.letterSpacingEm, { v -> viewModel.updateLayer(layer.id, false) { it.copy(textStyle = ts.copy(letterSpacingEm = v)) } }, -0.05f..0.4f, "%.2f".format(ts.letterSpacingEm))
    XSliderRow("Stroke Width", ts.strokeWidthPx, { v -> viewModel.updateLayer(layer.id, false) { it.copy(textStyle = ts.copy(strokeWidthPx = v)) } }, 0f..18f, "${ts.strokeWidthPx.roundToInt()}px")
    XSliderRow("Glow Radius", ts.glowRadiusPx, { v -> viewModel.updateLayer(layer.id, false) { it.copy(textStyle = ts.copy(glowRadiusPx = v)) } }, 0f..30f, "${ts.glowRadiusPx.roundToInt()}px")
    XSliderRow("3D Extrusion", ts.extrudeDepth.toFloat(), { v -> viewModel.updateLayer(layer.id, false) { it.copy(textStyle = ts.copy(extrudeDepth = v.roundToInt())) } }, 0f..20f, "${ts.extrudeDepth}")

    XSectionLabel("Text Animator")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TextAnimatorMode.entries.forEach { mode ->
            XChip(mode.label, ts.animatorMode == mode, { viewModel.updateLayer(layer.id) { it.copy(textStyle = ts.copy(animatorMode = mode)) } })
        }
    }
}

@Composable
private fun MediaToolPanel(state: XMotionUiState, viewModel: XMotionViewModel) {
    val comp = state.activeComposition ?: return
    val videoPicker = rememberXPicker { uris -> uris.firstOrNull()?.let { viewModel.addMediaLayer(it, isVideo = true) } }
    val imagePicker = rememberXPicker { uris -> uris.firstOrNull()?.let { viewModel.addMediaLayer(it, isVideo = false) } }

    XSectionLabel("Import Video & Photos")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        XActionButton("Add Video", { videoPicker.open(PickKind.VIDEOS, 1) }, height = 40.dp, modifier = Modifier.weight(1f))
        XActionButton("Add Photo", { imagePicker.open(PickKind.IMAGES, 1) }, variant = XVariant.Secondary, height = 40.dp, modifier = Modifier.weight(1f))
    }

    XSectionLabel("Vector Shapes & Paths")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ShapeKind.entries.forEach { sk -> XChip(sk.label, false, { viewModel.addShapeLayer(sk) }) }
    }

    val sel = state.primarySelectedLayer
    val vs = sel?.vectorStyle
    if (sel != null && vs != null) {
        ColorSwatchRow("Fill Color", vs.fillColor) { c -> viewModel.updateLayer(sel.id) { it.copy(vectorStyle = vs.copy(fillColor = c)) } }
        XSectionLabel("Boolean Path Ops")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BooleanOp.entries.forEach { op ->
                XChip(op.label, vs.booleanOp == op, { viewModel.updateLayer(sel.id) { it.copy(vectorStyle = vs.copy(booleanOp = op)) } })
            }
        }
        XSliderRow("Stroke Width", vs.strokeWidthPx, { v -> viewModel.updateLayer(sel.id, false) { it.copy(vectorStyle = vs.copy(strokeWidthPx = v)) } }, 0f..32f, "${vs.strokeWidthPx.roundToInt()}px")
        XSliderRow("Trim Path End", vs.trimEnd, { v -> viewModel.updateLayer(sel.id, false) { it.copy(vectorStyle = vs.copy(trimEnd = v)) } }, 0.05f..1f, "${(vs.trimEnd * 100).roundToInt()}%")
        XSliderRow("Repeater Copies", vs.repeaterCount.toFloat(), { v -> viewModel.updateLayer(sel.id, false) { it.copy(vectorStyle = vs.copy(repeaterCount = v.roundToInt())) } }, 1f..16f, "${vs.repeaterCount}")
        XSliderRow("3D Shape Extrude", vs.extrudeDepth.toFloat(), { v -> viewModel.updateLayer(sel.id, false) { it.copy(vectorStyle = vs.copy(extrudeDepth = v.roundToInt())) } }, 0f..20f, "${vs.extrudeDepth}")
    }

    XSectionLabel("Particles (2D & 3D)")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ParticlePreset.entries.forEach { p -> XChip(p.label, false, { viewModel.addParticleLayer(p) }) }
    }

    XSectionLabel("3D Camera, Adjustment & Null")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        XChip("3D Camera", comp.camera3D.enabled, {
            viewModel.mutateComposition { it.copy(camera3D = it.camera3D.copy(enabled = !it.camera3D.enabled)) }
        })
        XChip("+ Adjustment Layer", false, { viewModel.addUtilityLayer(LayerType.ADJUSTMENT) })
        XChip("+ Null Control", false, { viewModel.addUtilityLayer(LayerType.NULL_CONTROL) })
    }
    if (comp.camera3D.enabled) {
        XSliderRow("Camera FOV", comp.camera3D.fovDeg, { v -> viewModel.mutateComposition(false) { it.copy(camera3D = it.camera3D.copy(fovDeg = v)) } }, 25f..95f, "${comp.camera3D.fovDeg.roundToInt()}°")
        XSliderRow("Directional Light", comp.camera3D.directionalLightIntensity, { v -> viewModel.mutateComposition(false) { it.copy(camera3D = it.camera3D.copy(directionalLightIntensity = v)) } }, 0f..1.2f, "${(comp.camera3D.directionalLightIntensity * 100).roundToInt()}%")
    }

    // Visual Node-Based Compositor Graph
    XSectionLabel("Node-Based Compositor", if (comp.nodeGraph.enabled) "ACTIVE" else "OFF")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        XChip(if (comp.nodeGraph.enabled) "Disable Node Graph" else "Enable Node Graph", comp.nodeGraph.enabled, { viewModel.ensureDefaultNodeGraph() })
        listOf(NodeKind.BLUR, NodeKind.GLOW, NodeKind.DISTORTION, NodeKind.COLOR_GRADE, NodeKind.MASK, NodeKind.BLEND).forEach { nk ->
            XChip("+ ${nk.label}", false, { viewModel.addGraphNode(nk) })
        }
    }
    if (comp.nodeGraph.nodes.isNotEmpty()) {
        var connectFrom by remember { mutableStateOf<String?>(null) }
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(XDarkBg).border(1.dp, XGlassBorder, RoundedCornerShape(12.dp)).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                if (connectFrom == null) "Tap a node to start connection (${comp.nodeGraph.connections.size} links)" else "Tap destination node to connect…",
                color = XOrange, fontSize = 11.sp
            )
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                comp.nodeGraph.nodes.forEach { node ->
                    val isSrc = connectFrom == node.id
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSrc) XOrange else XPanelBg)
                            .clickable {
                                if (connectFrom == null) connectFrom = node.id
                                else { viewModel.connectNodes(connectFrom!!, node.id); connectFrom = null }
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(node.title, color = XWhite, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text(node.kind.label, color = Color(0xCCFFFFFF), fontSize = 9.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineToolPanel(state: XMotionUiState, viewModel: XMotionViewModel) {
    val layer = state.primarySelectedLayer
    if (layer == null) {
        Text("Select a layer to open the Bézier Graph Editor, animation presets, loop modes, and clip speed.", color = XWhiteMuted, fontSize = 12.sp)
        return
    }

    XMotionGraphEditor(
        layer = layer,
        property = state.activeGraphProperty,
        onSelectProperty = viewModel::setGraphProperty,
        onUpdateEasing = { kfId, curve -> viewModel.updateKeyframeEasing(layer.id, kfId, curve) }
    )

    XSectionLabel("Animation Presets")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(
            "pop_in" to "Pop In", "slide_up" to "Slide Up", "spin_in" to "Spin In",
            "bounce_drop" to "Bounce", "fade_in_out" to "Fade In/Out", "pulse_3d" to "3D Pulse"
        ).forEach { (id, lbl) -> XChip(lbl, false, { viewModel.applyAnimationPreset(layer.id, id) }) }
    }

    XSectionLabel("Loop & Keyframe Clipboard")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LoopMode.entries.forEach { lm ->
            XChip(lm.label, layer.loopMode == lm, { viewModel.updateLayer(layer.id) { it.copy(loopMode = lm) } })
        }
        XChip("Copy KFs", false, { viewModel.copyKeyframesFromSelected() })
        XChip("Paste KFs", false, { viewModel.pasteKeyframesToSelected() })
    }

    // Video speed & reverse controls if video layer
    layer.video?.let { vc ->
        XSectionLabel("Video Clip Speed & Time")
        XSliderRow("Speed", vc.speed, { v -> viewModel.updateLayer(layer.id, false) { it.copy(video = vc.copy(speed = v)) } }, 0.25f..4f, "%.2fx".format(vc.speed))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            XChip("Reverse", vc.reverse, { viewModel.updateLayer(layer.id) { it.copy(video = vc.copy(reverse = !vc.reverse)) } })
            XChip(
                if (vc.freezeFrameAtMs != null) "Unfreeze" else "Freeze Frame",
                vc.freezeFrameAtMs != null,
                {
                    val target = if (vc.freezeFrameAtMs != null) null else state.playheadMs.toLong()
                    viewModel.updateLayer(layer.id) { it.copy(video = vc.copy(freezeFrameAtMs = target)) }
                }
            )
        }
    }
}

@Composable
private fun XmlToolPanel(state: XMotionUiState, viewModel: XMotionViewModel) {
    val comp = state.activeComposition ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exportMsg by remember { mutableStateOf<String?>(null) }

    val xmlPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val txt = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }
                if (!txt.isNullOrBlank()) {
                    if (txt.trimStart().startsWith("{")) viewModel.importNativeProjectJson(txt)
                    else viewModel.importAlightMotionXml(txt, "Imported XML")
                }
            }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        XActionButton("Import AM XML", { xmlPicker.launch(arrayOf("text/xml", "application/xml", "*/*")) }, height = 40.dp, modifier = Modifier.weight(1f))
        XActionButton("Export .xmotion", {
            scope.launch {
                val path = withContext(Dispatchers.IO) {
                    val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "xmotion_exports").apply { mkdirs() }
                    val f = File(dir, "${comp.name.replace(Regex("[^A-Za-z0-9._-]"), "_")}.xmotion.json")
                    f.writeText(viewModel.repository.exportProjectJson(comp))
                    f.absolutePath
                }
                exportMsg = "Saved native project file to: $path"
            }
        }, variant = XVariant.Secondary, height = 40.dp, modifier = Modifier.weight(1f))
    }

    val svgPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val txt = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }
                if (!txt.isNullOrBlank()) viewModel.importSvg(txt)
            }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        XActionButton("Import SVG", { svgPicker.launch(arrayOf("image/svg+xml", "text/xml", "*/*")) }, variant = XVariant.Secondary, height = 38.dp, modifier = Modifier.weight(1f))
        XActionButton("Export SVG", {
            scope.launch {
                val path = withContext(Dispatchers.IO) {
                    val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "xmotion_exports").apply { mkdirs() }
                    val f = File(dir, "${comp.name.replace(Regex("[^A-Za-z0-9._-]"), "_")}.svg")
                    f.writeText(AlightMotionXmlAdapter.exportSvg(comp))
                    f.absolutePath
                }
                exportMsg = "Saved SVG to: $path"
            }
        }, variant = XVariant.Secondary, height = 38.dp, modifier = Modifier.weight(1f))
    }

    exportMsg?.let { Text(it, color = XOrange, fontSize = 11.sp) }

    XSectionLabel("Compatibility Report")
    Text(
        text = comp.xmlNotice ?: "Native X Motion composition (${comp.layers.size} layers). Persisted in Room + crash-recovery backup.",
        color = XWhiteMuted, fontSize = 12.sp
    )
}

@Composable
private fun AudioToolPanel(state: XMotionUiState, viewModel: XMotionViewModel) {
    val comp = state.activeComposition ?: return
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.addAudioLayer(uri, uri.lastPathSegment?.substringAfterLast('/') ?: "Audio Track")
    }

    XActionButton("Import Audio Track", { audioPicker.launch(arrayOf("audio/*")) }, icon = Icons.Default.Add, height = 40.dp, modifier = Modifier.fillMaxWidth())

    val audioLayers = comp.layers.filter { it.type == LayerType.AUDIO }
    if (audioLayers.isEmpty()) {
        Text("Import audio tracks for multi-track mixing, fades, waveforms, and audio-reactive layer animation.", color = XWhiteMuted, fontSize = 12.sp)
        return
    }

    val activeAudio = state.primarySelectedLayer?.takeIf { it.type == LayerType.AUDIO } ?: audioLayers.first()
    val spec = activeAudio.audio ?: return

    Text("Editing: ${spec.displayName}", color = XOrange, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    XSliderRow("Volume", spec.volume, { v -> viewModel.updateLayer(activeAudio.id, false) { it.copy(audio = spec.copy(volume = v)) } }, 0f..2f, "${(spec.volume * 100).roundToInt()}%")
    XSliderRow("Gain (dB)", spec.gainDb, { v -> viewModel.updateLayer(activeAudio.id, false) { it.copy(audio = spec.copy(gainDb = v)) } }, -12f..12f, "${spec.gainDb.roundToInt()} dB")
    XSliderRow("Fade In", spec.fadeInMs.toFloat(), { v -> viewModel.updateLayer(activeAudio.id, false) { it.copy(audio = spec.copy(fadeInMs = v.roundToInt())) } }, 0f..3000f, "${spec.fadeInMs} ms")
    XSliderRow("Fade Out", spec.fadeOutMs.toFloat(), { v -> viewModel.updateLayer(activeAudio.id, false) { it.copy(audio = spec.copy(fadeOutMs = v.roundToInt())) } }, 0f..3000f, "${spec.fadeOutMs} ms")

    XSectionLabel("Audio-Reactive Target")
    val visualLayers = comp.layers.filter { it.type != LayerType.AUDIO }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        XChip("Off", spec.reactiveTargetLayerId == null, { viewModel.updateLayer(activeAudio.id) { it.copy(audio = spec.copy(reactiveTargetLayerId = null)) } })
        visualLayers.forEach { vl ->
            XChip(vl.name, spec.reactiveTargetLayerId == vl.id, {
                viewModel.updateLayer(activeAudio.id) { it.copy(audio = spec.copy(reactiveTargetLayerId = vl.id, reactiveProperty = spec.reactiveProperty ?: AnimatableProperty.SCALE_X)) }
            })
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun ExportToolPanel(state: XMotionUiState, viewModel: XMotionViewModel) {
    val comp = state.activeComposition ?: return
    val context = LocalContext.current
    val caps = state.deviceCapabilities
    val cfg = state.exportSettings

    // 1. Rendering Page
    if (state.isExporting) {
        val p = state.exportProgress
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(XDarkBg).border(1.dp, XOrange, RoundedCornerShape(14.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Rendering ${cfg.width}×${cfg.height} · ${cfg.fps} FPS · ${cfg.codec.label}", color = XWhite, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            LinearProgressIndicator(
                progress = { p?.fraction ?: 0f },
                color = XOrange,
                trackColor = XPanelBg,
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(99.dp))
            )
            if (p != null) {
                Text("${p.percent}% · Frame ${p.renderedFrames}/${p.totalFrames} · Elapsed ${p.elapsedMs / 1000}s · ETA ${p.estimatedRemainingMs / 1000}s", color = XWhiteMuted, fontSize = 11.sp)
                Text(p.statusText, color = XOrange, fontSize = 11.sp)
            }
            XActionButton("Cancel Export", { viewModel.cancelExport() }, variant = XVariant.Danger, height = 40.dp, modifier = Modifier.fillMaxWidth())
        }
        return
    }

    // 2. Post-Export Result Page with ExoPlayer Preview + Share
    state.exportResult?.let { done ->
        val exoPlayer = remember(done.file.absolutePath) {
            if (done.file.extension.equals("mp4", true) || done.file.extension.equals("webm", true)) {
                ExoPlayer.Builder(context).build().apply {
                    setMediaItem(MediaItem.fromUri(Uri.fromFile(done.file)))
                    prepare()
                }
            } else null
        }
        DisposableEffect(exoPlayer) {
            onDispose { exoPlayer?.release() }
        }
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(XDarkBg).border(1.dp, XKit.Success, RoundedCornerShape(14.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Export Complete", color = XKit.Success, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            if (exoPlayer != null) {
                AndroidView(
                    factory = { ctx -> PlayerView(ctx).apply { player = exoPlayer; useController = true } },
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))
                )
            }
            Text("${done.width}×${done.height} · ${done.fps} fps · ${done.durationMs / 1000f}s · ${done.fileSizeBytes / 1024} KB (${done.frameCount} frames)", color = XWhite, fontSize = 12.sp)
            Text("Saved: ${done.savedToGalleryPath ?: done.file.absolutePath}", color = XWhiteMuted, fontSize = 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                XActionButton("Export Again", { viewModel.startExport() }, height = 40.dp, modifier = Modifier.weight(1f))
                XActionButton("Share", {
                    runCatching {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = if (done.file.extension == "png") "image/png" else "video/mp4"
                            putExtra(Intent.EXTRA_TEXT, "Exported from X Motion: ${done.file.name}")
                        }
                        context.startActivity(Intent.createChooser(send, "Share Export"))
                    }
                }, icon = Icons.Default.Share, variant = XVariant.Secondary, height = 40.dp, modifier = Modifier.weight(1f))
            }
        }
        return
    }

    // 3. Export Configuration Page
    XSectionLabel("Project Export", "${comp.name} · ${comp.durationMs / 1000f}s")
    state.exportError?.let { Text(it, color = XKit.Danger, fontSize = 12.sp) }

    XSectionLabel("Resolution (Device Max: ${caps?.maxWidth ?: 1920}×${caps?.maxHeight ?: 1920})")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("480p" to 480, "720p" to 720, "1080p" to 1080, "1440p" to 1440, "4K" to 2160).forEach { (lbl, shortPx) ->
            val ratio = comp.width.toFloat() / comp.height.coerceAtLeast(1).toFloat()
            val w = if (comp.width <= comp.height) shortPx else (shortPx * ratio).roundToInt()
            val h = if (comp.width <= comp.height) (shortPx / ratio).roundToInt() else shortPx
            val supported = caps == null || (w <= caps.maxWidth && h <= caps.maxHeight)
            if (supported) {
                XChip(lbl, cfg.width == w || cfg.height == shortPx, { viewModel.updateExportSettings { it.copy(width = w, height = h) } })
            }
        }
    }

    XSectionLabel("Frame Rate")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(24, 25, 30, 48, 50, 60).forEach { f ->
            XChip("$f FPS", cfg.fps == f, { viewModel.updateExportSettings { it.copy(fps = f) } })
        }
    }

    XSectionLabel("Codec & Container")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ExportCodec.entries.filter { caps == null || it in caps.supportedCodecs }.forEach { codec ->
            XChip(codec.label, cfg.codec == codec, { viewModel.updateExportSettings { it.copy(codec = codec) } })
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ExportContainer.entries.forEach { cont ->
            XChip(cont.label, cfg.container == cont, { viewModel.updateExportSettings { it.copy(container = cont) } })
        }
    }

    XSectionLabel("Quality & Bitrate", "${cfg.computedBitrateBps() / 1_000_000} Mbps")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ExportQualityPreset.entries.forEach { q ->
            XChip(q.label, cfg.quality == q, { viewModel.updateExportSettings { it.copy(quality = q) } })
        }
        ColorSpaceOption.entries.forEach { cs ->
            XChip(cs.label, cfg.colorSpace == cs, { viewModel.updateExportSettings { it.copy(colorSpace = cs) } })
        }
    }
    if (cfg.quality == ExportQualityPreset.CUSTOM) {
        XSliderRow("Bitrate", cfg.customBitrateMbps, { v -> viewModel.updateExportSettings { it.copy(customBitrateMbps = v) } }, 2f..45f, "${cfg.customBitrateMbps.roundToInt()} Mbps")
    }

    XActionButton(
        text = "Render & Export ${cfg.container.label}",
        onClick = { viewModel.startExport() },
        variant = XVariant.Primary,
        modifier = Modifier.fillMaxWidth()
    )
    XActionButton(
        text = "Render in Background (Notification Progress)",
        onClick = { viewModel.enqueueBackgroundExport() },
        variant = XVariant.Secondary,
        height = 42.dp,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun KeyframeSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    onChange: (Float) -> Unit,
    onKeyframe: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(modifier = Modifier.weight(1f)) {
            XSliderRow(label = label, value = value, onChange = onChange, range = range, valueText = valueText)
        }
        IconButton(onClick = onKeyframe, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Default.Diamond, contentDescription = "Add Keyframe", tint = XOrange, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun ColorSwatchRow(label: String, selected: Long, onPick: (Long) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = XWhiteMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            SWATCH_COLORS.forEach { hex ->
                val isSel = hex == selected
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(hex.toInt()))
                        .border(if (isSel) 2.5.dp else 1.dp, if (isSel) XOrange else XGlassBorder, CircleShape)
                        .clickable { onPick(hex) }
                )
            }
        }
    }
}
