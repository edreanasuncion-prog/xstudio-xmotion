package com.xstudio.app.picker

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import android.app.Activity
import android.content.ContextWrapper
import android.view.ViewGroup
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.video.VideoFrameDecoder
import com.xstudio.app.core.designsystem.XActionButton
import com.xstudio.app.core.designsystem.XChip
import com.xstudio.app.core.designsystem.XDarkBg
import com.xstudio.app.core.designsystem.XIconButton
import com.xstudio.app.core.designsystem.XKit
import com.xstudio.app.core.designsystem.XVariant
import com.xstudio.app.core.designsystem.xClickable
import com.xstudio.app.permissions.XPerm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** MEDIA shows photos and videos together (used by posts and stories). */
enum class PickKind { IMAGES, VIDEOS, MEDIA }

class XPicker internal constructor(private val openFn: (PickKind, Int) -> Unit) {
    /** Opens the X Studio gallery (asks for photo/video access the first time). */
    fun open(kind: PickKind, max: Int = 1) = openFn(kind, max)
}

private class GalleryItem(val uri: Uri, val album: String, val durationMs: Long, val video: Boolean, val added: Long)

private fun canBrowse(ctx: Context, kind: PickKind): Boolean = when (kind) {
    PickKind.IMAGES -> XPerm.canBrowse(ctx, false)
    PickKind.VIDEOS -> XPerm.canBrowse(ctx, true)
    PickKind.MEDIA -> XPerm.canBrowse(ctx, false) || XPerm.canBrowse(ctx, true)
}

private fun queryTable(ctx: Context, video: Boolean): List<GalleryItem> {
    val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    val idCol = if (video) MediaStore.Video.Media._ID else MediaStore.Images.Media._ID
    val albumCol = if (video) MediaStore.Video.Media.BUCKET_DISPLAY_NAME else MediaStore.Images.Media.BUCKET_DISPLAY_NAME
    val dateCol = if (video) MediaStore.Video.Media.DATE_ADDED else MediaStore.Images.Media.DATE_ADDED
    val projection = if (video) arrayOf(idCol, albumCol, dateCol, MediaStore.Video.Media.DURATION) else arrayOf(idCol, albumCol, dateCol)
    val out = ArrayList<GalleryItem>()
    runCatching {
        ctx.contentResolver.query(base, projection, null, null, "$dateCol DESC")?.use { c ->
            val iId = c.getColumnIndexOrThrow(idCol)
            val iAlbum = c.getColumnIndexOrThrow(albumCol)
            val iDate = c.getColumnIndexOrThrow(dateCol)
            val iDur = if (video) c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION) else -1
            while (c.moveToNext() && out.size < 3000) {
                out.add(
                    GalleryItem(
                        uri = ContentUris.withAppendedId(base, c.getLong(iId)),
                        album = c.getString(iAlbum) ?: "Other",
                        durationMs = if (iDur >= 0) c.getLong(iDur) else 0L,
                        video = video,
                        added = c.getLong(iDate)
                    )
                )
            }
        }
    }
    return out
}

private suspend fun queryGallery(ctx: Context, kind: PickKind): List<GalleryItem> = withContext(Dispatchers.IO) {
    when (kind) {
        PickKind.IMAGES -> queryTable(ctx, false)
        PickKind.VIDEOS -> queryTable(ctx, true)
        PickKind.MEDIA -> (queryTable(ctx, false) + queryTable(ctx, true)).sortedByDescending { it.added }
    }
}

/**
 * The X Studio photo / video gallery. If the user has not granted access it asks once; if they decline,
 * it falls back to Android's built-in picker so the feature still works.
 */
@Composable
fun rememberXPicker(onResult: (List<Uri>) -> Unit): XPicker {
    val ctx = LocalContext.current
    val latest by rememberUpdatedState(onResult)
    var gallery by remember { mutableStateOf<Pair<PickKind, Int>?>(null) }
    var pending by remember { mutableStateOf<Pair<PickKind, Int>?>(null) }
    var systemMax by remember { mutableStateOf(1) }

    val systemSingle = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) latest(listOf(uri))
    }
    val systemMulti = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        if (uris.isNotEmpty()) latest(uris.take(systemMax))
    }
    fun launchSystem(kind: PickKind, max: Int) {
        systemMax = max
        val type = when (kind) {
            PickKind.VIDEOS -> ActivityResultContracts.PickVisualMedia.VideoOnly
            PickKind.IMAGES -> ActivityResultContracts.PickVisualMedia.ImageOnly
            PickKind.MEDIA -> ActivityResultContracts.PickVisualMedia.ImageAndVideo
        }
        val req = PickVisualMediaRequest(type)
        if (max <= 1) systemSingle.launch(req) else systemMulti.launch(req)
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val p = pending
        pending = null
        if (p != null) {
            if (canBrowse(ctx, p.first)) gallery = p else launchSystem(p.first, p.second)
        }
    }

    val picker = remember {
        XPicker { kind, max ->
            if (canBrowse(ctx, kind)) gallery = kind to max
            else {
                pending = kind to max
                permissionLauncher.launch(XPerm.photoVideoPermissions())
            }
        }
    }

    gallery?.let { (kind, max) ->
        XGalleryDialog(
            kind = kind,
            max = max,
            onClose = { gallery = null },
            onDone = { uris -> gallery = null; if (uris.isNotEmpty()) latest(uris) },
            onBrowseFiles = { gallery = null; launchSystem(kind, max) },
            // Android 14+ "Selected photos only": ask again so the user can allow more.
            onManageAccess = { gallery = null; pending = kind to max; permissionLauncher.launch(XPerm.photoVideoPermissions()) }
        )
    }
    return picker
}

/**
 * Height of the system navigation / gesture bar at the bottom of the screen.
 * A full-screen Dialog does not always receive window insets (several phones report 0 there), which pushed the
 * bottom button under the screen edge. So take the larger of the dialog's own inset and the Activity's inset.
 */
@Composable
private fun bottomSystemInset(): Dp {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val own = WindowInsets.navigationBars.getBottom(density)
    val fromActivity = remember(ctx) {
        var c = ctx
        while (c is ContextWrapper && c !is Activity) c = c.baseContext
        val decor = (c as? Activity)?.window?.decorView
        decor?.let { ViewCompat.getRootWindowInsets(it) }?.getInsets(WindowInsetsCompat.Type.systemBars())?.bottom ?: 0
    }
    return with(density) { maxOf(own, fromActivity).toDp() }
}

@Composable
private fun XGalleryDialog(
    kind: PickKind, max: Int, onClose: () -> Unit, onDone: (List<Uri>) -> Unit,
    onBrowseFiles: () -> Unit, onManageAccess: () -> Unit
) {
    val ctx = LocalContext.current
    var items by remember { mutableStateOf<List<GalleryItem>?>(null) }
    var album by remember { mutableStateOf<String?>(null) }
    val selected = remember { mutableStateListOf<Uri>() }
    val video = kind == PickKind.VIDEOS
    val limited = remember { XPerm.partialMedia(ctx) }

    LaunchedEffect(kind) { items = queryGallery(ctx, kind) }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // Make the dialog window exactly screen-sized and edge-to-edge so the insets below are measured correctly.
        val dialogView = LocalView.current
        SideEffect {
            ((dialogView.parent as? DialogWindowProvider) ?: (dialogView as? DialogWindowProvider))?.window?.let { w ->
                w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                WindowCompat.setDecorFitsSystemWindows(w, false)
            }
        }
        val bottomInset = bottomSystemInset()
        Box(Modifier.fillMaxSize().background(XDarkBg)) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    XIconButton(Icons.Filled.Close, "Close", onClose)
                    Column(Modifier.weight(1f)) {
                        Text(
                            when {
                                kind == PickKind.MEDIA -> if (max > 1) "Choose photos and videos" else "Choose a photo or video"
                                video -> "Choose a video"
                                max > 1 -> "Choose photos"
                                else -> "Choose a photo"
                            }, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                        Text(
                            if (max > 1) (if (selected.size >= max) "Limit of $max reached" else "${selected.size} of $max selected") else "Tap to select",
                            color = XKit.Dim, fontSize = 12.sp
                        )
                    }
                    XActionButton("Files", onBrowseFiles, variant = XVariant.Secondary, icon = Icons.Filled.PhotoLibrary, height = 40.dp)
                }

                if (limited) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF262626)).xClickable { onManageAccess() }.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Limited access: only the photos you allowed are shown.", color = XKit.Dim, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text("Allow more", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
                val all = items
                if (all == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Loading your library\u2026", color = XKit.Dim) }
                } else if (all.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                        Text(
                            if (kind == PickKind.MEDIA) "No photos or videos found. Tap Files to pick from other places." else if (video) "No videos found. Tap Files to pick from other places." else "No photos found. Tap Files to pick from other places.",
                            color = XKit.Dim, fontSize = 14.sp
                        )
                    }
                } else {
                    val albums = remember(all) { all.groupingBy { it.album }.eachCount().entries.sortedByDescending { it.value } }
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        XChip("All  ${all.size}", album == null, { album = null })
                        albums.forEach { (name, n) -> XChip("$name  $n", album == name, { album = name }) }
                    }
                    val shown = remember(all, album) { if (album == null) all else all.filter { it.album == album } }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(start = 2.dp, end = 2.dp, top = 8.dp, bottom = 130.dp + bottomInset),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(shown, key = { it.uri.toString() }) { g ->
                            val order = selected.indexOf(g.uri)
                            Box(
                                Modifier.aspectRatio(1f).xClickable {
                                    if (max <= 1) onDone(listOf(g.uri))
                                    else if (order >= 0) selected.remove(g.uri)
                                    else if (selected.size < max) selected.add(g.uri)
                                }
                            ) {
                                AsyncImage(
                                    model = ImageRequest.Builder(ctx).data(g.uri).size(320).let {
                                        if (g.video) it.decoderFactory(VideoFrameDecoder.Factory()) else it
                                    }.build(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (order >= 0) Box(Modifier.fillMaxSize().background(Color(0x4DF08A3C)).border(3.dp, Color.White))
                                if (g.video) {
                                    Row(
                                        Modifier.align(Alignment.BottomStart).padding(5.dp).clip(RoundedCornerShape(99.dp)).background(Color(0x99000000)).padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(12.dp))
                                        val s = g.durationMs / 1000
                                        Text("%d:%02d".format(s / 60, s % 60), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (max > 1) Box(
                                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).clip(CircleShape)
                                        .background(if (order >= 0) Color.White else Color(0x59000000), CircleShape)
                                        .border(1.5.dp, Color.White, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (order >= 0) Text("${order + 1}", color = XKit.Ink, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                    }
                }
            }
            if (max > 1) {
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xF00A0A0C))))
                        .padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = bottomInset + 24.dp)
                ) {
                    XActionButton(
                        text = if (selected.isEmpty()) "Select up to $max" else "Done (${selected.size})",
                        onClick = { onDone(selected.toList()) },
                        enabled = selected.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
