package com.xstudio.app.xmotion.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.xstudio.app.core.designsystem.XActionButton
import com.xstudio.app.core.designsystem.XChip
import com.xstudio.app.core.designsystem.XDarkBg
import com.xstudio.app.core.designsystem.XGlassBorder
import com.xstudio.app.core.designsystem.XKit
import com.xstudio.app.core.designsystem.XOrange
import com.xstudio.app.core.designsystem.XOrangeBrush
import com.xstudio.app.core.designsystem.XPanelBg
import com.xstudio.app.core.designsystem.XSecondaryBg
import com.xstudio.app.core.designsystem.XSectionLabel
import com.xstudio.app.core.designsystem.XVariant
import com.xstudio.app.core.designsystem.XWhite
import com.xstudio.app.core.designsystem.XWhiteMuted
import com.xstudio.app.data.local.MotionProjectEntity
import com.xstudio.app.picker.PickKind
import com.xstudio.app.picker.rememberXPicker
import com.xstudio.app.xmotion.XMotionUiState
import com.xstudio.app.xmotion.XMotionViewModel
import com.xstudio.app.xmotion.model.AspectRatioPreset
import com.xstudio.app.xmotion.model.BackgroundMode
import com.xstudio.app.xmotion.model.BackgroundSpec
import com.xstudio.app.xmotion.model.ColorSpaceOption
import com.xstudio.app.xmotion.model.PreviewQuality
import com.xstudio.app.xmotion.model.ProjectType
import com.xstudio.app.xmotion.model.ResolutionPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XMotionHubScreen(
    state: XMotionUiState,
    viewModel: XMotionViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var hubTab by remember { mutableStateOf("Projects") }
    var search by remember { mutableStateOf("") }
    var showCreateSheet by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<MotionProjectEntity?>(null) }
    var renameInput by remember { mutableStateOf("") }

    val xmlPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }
                if (!text.isNullOrBlank()) {
                    if (text.trimStart().startsWith("{")) {
                        viewModel.importNativeProjectJson(text)
                    } else {
                        viewModel.importAlightMotionXml(text, "Imported Project")
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(XDarkBg)
            .statusBarsPadding()
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("X MOTION", color = XWhite, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                Text("Multi-layer video & motion graphics studio", color = XWhiteMuted, fontSize = 12.sp)
            }
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(XPanelBg)
                    .border(1.dp, XGlassBorder, CircleShape)
                    .clickable { onBack() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Home, contentDescription = "Home", tint = XWhite, modifier = Modifier.size(20.dp))
            }
        }

        // Import XML / Native Project bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(XSecondaryBg)
                .border(1.dp, XGlassBorder, RoundedCornerShape(22.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.UploadFile, contentDescription = null, tint = XOrange, modifier = Modifier.size(22.dp))
                Column {
                    Text("Import AM XML or Project", color = XWhite, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text("Shapes, text, keyframes, effects & .xmotion.json", color = XWhiteMuted, fontSize = 11.sp)
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(XPanelBg)
                    .clickable { xmlPicker.launch(arrayOf("text/xml", "application/xml", "application/json", "*/*")) }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text("Import", color = XWhite, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }

        state.statusBanner?.let { msg ->
            Text(msg, color = XOrange, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }

        // Hub Tabs
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Projects", "Templates", "Elements").forEach { tab ->
                XChip(tab, hubTab == tab, { hubTab = tab })
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search projects & templates", color = XWhiteMuted) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = XWhiteMuted) },
            singleLine = true,
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = XOrange,
                unfocusedBorderColor = XGlassBorder,
                focusedTextColor = XWhite,
                unfocusedTextColor = XWhite,
                focusedContainerColor = XSecondaryBg,
                unfocusedContainerColor = XSecondaryBg
            )
        )

        val sourceList = if (hubTab == "Templates") state.templates else state.projects
        val filtered = remember(sourceList, search) {
            if (search.isBlank()) sourceList
            else sourceList.filter { it.name.contains(search, ignoreCase = true) || it.projectType.contains(search, ignoreCase = true) }
        }

        if (hubTab == "Elements") {
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val starterElements = listOf(
                    Triple("Kinetic Title Opener", "1080×1920 · 60 FPS · Animated Typography", ProjectType.MOTION_GRAPHICS),
                    Triple("9:16 Social Reel Template", "1080×1920 · 30 FPS · Video + Particles", ProjectType.SOCIAL_MEDIA),
                    Triple("16:9 Cinema Grade Comp", "1920×1080 · 24 FPS · LUT + Glow", ProjectType.VIDEO_EDITING),
                    Triple("3D Parallax Motion Card", "1080×1080 · 60 FPS · 3D Camera + Extrusion", ProjectType.ANIMATION)
                )
                items(starterElements) { (title, desc, type) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(XSecondaryBg)
                            .border(1.dp, XGlassBorder, RoundedCornerShape(18.dp))
                            .clickable {
                                val (w, h) = when (type) {
                                    ProjectType.VIDEO_EDITING -> 1920 to 1080
                                    ProjectType.ANIMATION -> 1080 to 1080
                                    else -> 1080 to 1920
                                }
                                viewModel.createProject(
                                    name = title, projectType = type, width = w, height = h,
                                    fps = if (type == ProjectType.VIDEO_EDITING) 24 else 60,
                                    durationMs = 8000, background = BackgroundSpec(),
                                    colorSpace = ColorSpaceOption.SDR_REC709, audioSampleRate = 48_000,
                                    previewQuality = PreviewQuality.BALANCED
                                )
                            }
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, color = XWhite, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(desc, color = XWhiteMuted, fontSize = 11.sp)
                        }
                        Icon(Icons.Default.Add, contentDescription = "Use", tint = XOrange)
                    }
                }
            }
        } else if (filtered.isEmpty()) {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Default.Movie, contentDescription = null, tint = XOrange, modifier = Modifier.size(44.dp))
                Spacer(Modifier.height(10.dp))
                Text("No ${hubTab.lowercase()} yet", color = XWhite, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                Text("Create a multi-layer project or import media", color = XWhiteMuted, fontSize = 13.sp)
                Spacer(Modifier.height(16.dp))
                XActionButton(
                    text = "Create New Project",
                    onClick = { showCreateSheet = true },
                    icon = Icons.Default.Add,
                    variant = XVariant.Primary
                )
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(filtered, key = { it.id }) { proj ->
                    ProjectListCard(
                        proj = proj,
                        onOpen = { viewModel.openProjectById(proj.id) },
                        onRename = { renameTarget = proj; renameInput = proj.name },
                        onDuplicate = { viewModel.duplicateProject(proj.id) },
                        onDelete = { viewModel.deleteProject(proj.id) }
                    )
                }
            }
        }

        // Hub Bottom Bar
        Box(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xD9141414))
                    .border(1.dp, XGlassBorder, RoundedCornerShape(999.dp))
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onBack() }) {
                    Icon(Icons.Default.Home, contentDescription = "Home", tint = XWhiteMuted, modifier = Modifier.size(20.dp))
                    Text("Home", color = XWhiteMuted, fontSize = 10.sp)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { hubTab = "Projects" }) {
                    Icon(Icons.Default.Layers, contentDescription = "Projects", tint = if (hubTab == "Projects") XOrange else XWhiteMuted, modifier = Modifier.size(20.dp))
                    Text("Projects", color = if (hubTab == "Projects") XOrange else XWhiteMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(XOrangeBrush)
                        .clickable { showCreateSheet = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Add, contentDescription = "New Project", tint = XWhite, modifier = Modifier.size(26.dp))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { hubTab = "Templates" }) {
                    Icon(Icons.Default.Dashboard, contentDescription = "Templates", tint = if (hubTab == "Templates") XOrange else XWhiteMuted, modifier = Modifier.size(20.dp))
                    Text("Templates", color = if (hubTab == "Templates") XOrange else XWhiteMuted, fontSize = 10.sp)
                }
            }
        }
    }

    if (showCreateSheet) {
        ModalBottomSheet(
            onDismissRequest = { showCreateSheet = false },
            containerColor = XSecondaryBg,
            contentColor = XWhite
        ) {
            ProjectCreationSheet(
                onDismiss = { showCreateSheet = false },
                onCreate = { name, type, w, h, fps, durMs, bg, cs, sr, pq, mediaUri, isVideo ->
                    showCreateSheet = false
                    viewModel.createProject(name, type, w, h, fps, durMs, bg, cs, sr, pq, mediaUri, isVideo)
                }
            )
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = XSecondaryBg,
            titleContentColor = XWhite,
            title = { Text("Rename Project", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = XWhite, unfocusedTextColor = XWhite, focusedBorderColor = XOrange)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameProject(target.id, renameInput)
                    renameTarget = null
                }) { Text("Save", color = XOrange, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel", color = XWhiteMuted) }
            }
        )
    }
}

@Composable
private fun ProjectListCard(
    proj: MotionProjectEntity,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    val dateStr = remember(proj.updatedAtEpochMs) {
        SimpleDateFormat("MMM d · HH:mm", Locale.getDefault()).format(Date(proj.updatedAtEpochMs))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(XSecondaryBg)
            .border(1.dp, XGlassBorder, RoundedCornerShape(18.dp))
            .clickable { onOpen() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(XPanelBg),
            contentAlignment = Alignment.Center
        ) {
            if (!proj.thumbnailPath.isNullOrBlank() && File(proj.thumbnailPath).isFile) {
                AsyncImage(
                    model = File(proj.thumbnailPath),
                    contentDescription = proj.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(Icons.Default.Movie, contentDescription = null, tint = XOrange, modifier = Modifier.size(24.dp))
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(proj.name, color = XWhite, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
            Text("${proj.width}×${proj.height} · ${proj.fps} fps · ${proj.layerCount} layers", color = XWhiteMuted, fontSize = 11.sp)
            Text(dateStr, color = XKit.Faint, fontSize = 10.sp)
        }
        IconButton(onClick = onRename, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Default.Edit, contentDescription = "Rename", tint = XWhiteMuted, modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onDuplicate, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate", tint = XWhiteMuted, modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = XKit.Danger, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun ProjectCreationSheet(
    onDismiss: () -> Unit,
    onCreate: (
        name: String,
        type: ProjectType,
        width: Int,
        height: Int,
        fps: Int,
        durationMs: Int,
        background: BackgroundSpec,
        colorSpace: ColorSpaceOption,
        audioSampleRate: Int,
        previewQuality: PreviewQuality,
        initialMediaUri: Uri?,
        initialMediaIsVideo: Boolean
    ) -> Unit
) {
    var name by remember { mutableStateOf("New X Motion Project") }
    var projectType by remember { mutableStateOf(ProjectType.MOTION_GRAPHICS) }
    var aspect by remember { mutableStateOf(AspectRatioPreset.R_9_16) }
    var resPreset by remember { mutableStateOf(ResolutionPreset.P1080) }
    var customW by remember { mutableStateOf("1080") }
    var customH by remember { mutableStateOf("1920") }
    var fps by remember { mutableIntStateOf(60) }
    var bgMode by remember { mutableStateOf(BackgroundMode.BLACK) }
    var durationSec by remember { mutableIntStateOf(10) }
    var colorSpace by remember { mutableStateOf(ColorSpaceOption.SDR_REC709) }
    var sampleRate by remember { mutableIntStateOf(48_000) }
    var previewQuality by remember { mutableStateOf(PreviewQuality.BALANCED) }
    var importedUri by remember { mutableStateOf<Uri?>(null) }
    var importedIsVideo by remember { mutableStateOf(false) }

    val videoPicker = rememberXPicker { uris ->
        uris.firstOrNull()?.let { importedUri = it; importedIsVideo = true }
    }
    val imagePicker = rememberXPicker { uris ->
        uris.firstOrNull()?.let { importedUri = it; importedIsVideo = false }
    }

    val (resolvedW, resolvedH) = remember(aspect, resPreset, customW, customH) {
        if (aspect == AspectRatioPreset.CUSTOM || resPreset == ResolutionPreset.CUSTOM) {
            (customW.toIntOrNull() ?: 1080).coerceIn(240, 3840) to (customH.toIntOrNull() ?: 1920).coerceIn(240, 3840)
        } else {
            aspect.dimensionsForShortSide(resPreset.shortSidePx)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Create New Project", color = XWhite, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Project Name", color = XWhiteMuted) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XOrange, unfocusedBorderColor = XGlassBorder, focusedTextColor = XWhite, unfocusedTextColor = XWhite)
        )

        XSectionLabel("Project Type")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProjectType.entries.forEach { t -> XChip(t.label, projectType == t, { projectType = t }) }
        }

        XSectionLabel("Aspect Ratio", "$resolvedW × $resolvedH")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AspectRatioPreset.entries.forEach { a -> XChip(a.label, aspect == a, { aspect = a }) }
        }

        XSectionLabel("Resolution")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ResolutionPreset.entries.forEach { r -> XChip(r.label, resPreset == r, { resPreset = r }) }
        }

        if (aspect == AspectRatioPreset.CUSTOM || resPreset == ResolutionPreset.CUSTOM) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = customW, onValueChange = { customW = it.filter { c -> c.isDigit() } },
                    label = { Text("Width") }, singleLine = true, modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XOrange, focusedTextColor = XWhite, unfocusedTextColor = XWhite)
                )
                OutlinedTextField(
                    value = customH, onValueChange = { customH = it.filter { c -> c.isDigit() } },
                    label = { Text("Height") }, singleLine = true, modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XOrange, focusedTextColor = XWhite, unfocusedTextColor = XWhite)
                )
            }
        }

        XSectionLabel("Frame Rate")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(24, 25, 30, 48, 50, 60).forEach { f -> XChip("$f FPS", fps == f, { fps = f }) }
        }

        XSectionLabel("Background")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BackgroundMode.entries.forEach { b -> XChip(b.label, bgMode == b, { bgMode = b }) }
        }

        XSectionLabel("Duration & Quality")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(5, 10, 15, 30, 60).forEach { s -> XChip("${s}s", durationSec == s, { durationSec = s }) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PreviewQuality.entries.forEach { pq -> XChip(pq.label, previewQuality == pq, { previewQuality = pq }) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ColorSpaceOption.entries.forEach { cs -> XChip(cs.label, colorSpace == cs, { colorSpace = cs }) }
            listOf(44_100, 48_000).forEach { sr -> XChip("${sr / 1000}kHz", sampleRate == sr, { sampleRate = sr }) }
        }

        XSectionLabel("Optional Media Import")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            XActionButton(
                text = if (importedUri != null && importedIsVideo) "Video Ready" else "Import Video",
                onClick = { videoPicker.open(PickKind.VIDEOS, 1) },
                icon = Icons.Default.VideoLibrary,
                variant = XVariant.Secondary,
                height = 42.dp,
                modifier = Modifier.weight(1f)
            )
            XActionButton(
                text = if (importedUri != null && !importedIsVideo) "Photo Ready" else "Import Image",
                onClick = { imagePicker.open(PickKind.IMAGES, 1) },
                variant = XVariant.Secondary,
                height = 42.dp,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(4.dp))
        XActionButton(
            text = "Start Project",
            onClick = {
                val bgSpec = BackgroundSpec(
                    mode = bgMode,
                    primaryColor = when (bgMode) {
                        BackgroundMode.WHITE -> 0xFFFFFFFFL
                        BackgroundMode.CUSTOM_COLOR -> 0xFF161210L
                        BackgroundMode.GRADIENT -> 0xFF1E130CL
                        else -> 0xFF000000L
                    },
                    secondaryColor = 0xFF0A0A0CL
                )
                onCreate(name, projectType, resolvedW, resolvedH, fps, durationSec * 1000, bgSpec, colorSpace, sampleRate, previewQuality, importedUri, importedIsVideo)
            },
            variant = XVariant.Primary,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(16.dp))
    }
}
