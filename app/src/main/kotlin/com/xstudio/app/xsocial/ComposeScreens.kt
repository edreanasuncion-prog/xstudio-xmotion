@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.xstudio.app.xsocial

import android.net.Uri
import com.xstudio.app.picker.PickKind
import com.xstudio.app.picker.rememberXPicker
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xstudio.app.network.SocialApi
import kotlinx.coroutines.launch
import java.util.UUID

private class PickedItem(
    val id: String = UUID.randomUUID().toString(),
    val kind: String,
    val uri: Uri?,
    val mainBytes: ByteArray?,
    val mime: String,
    val ext: String,
    val thumbBytes: ByteArray?,
    val w: Int,
    val h: Int,
    val bytes: Long,
    /** Original photo, kept so HD can re-encode it at full quality when publishing. */
    val src: Uri? = null
)

/** The bytes that will really be uploaded for one picked item (HD re-encode already applied). */
private class PreparedMain(val bytes: ByteArray?, val w: Int, val h: Int, val size: Long)

@Composable
private fun PreviewTile(bytes: ByteArray?, modifier: Modifier = Modifier) {
    val bmp = remember(bytes) { bytes?.let { runCatching { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() } }
    if (bmp != null) androidx.compose.foundation.Image(bmp, null, contentScale = ContentScale.Crop, modifier = modifier)
    else Box(modifier.background(Color(0xFF262626)))
}

private fun Modifier.dashedBorder(radius: Float = 16f) = drawBehind {
    drawRoundRect(Color(0x59FFFFFF), size = Size(size.width, size.height), cornerRadius = CornerRadius(radius.dp.toPx()),
        style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))))
}

@Composable
fun ComposePostScreen() {
    val s = LocalSession.current
    val toast = LocalToast.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var caption by remember { mutableStateOf("") }
    val items = remember { mutableStateListOf<PickedItem>() }
    var working by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var pct by remember { mutableIntStateOf(0) }
    var err by remember { mutableStateOf<String?>(null) }
    var hd by remember { mutableStateOf(false) }
    val max = minOf(10, s.me.limits.maxMediaPerPost)

    fun add(uris: List<Uri>) {
        val room = (max - items.size - working).coerceAtLeast(0)
        if (uris.size > room) toast.show("You can add up to $max photos or videos.", true)
        uris.take(room).forEach { uri ->
            working++
            scope.launch {
                try {
                    val mime = MediaPrep.mimeOf(ctx, uri)
                    val size = MediaPrep.sizeOf(ctx, uri)
                    if (mime in MediaPrep.IMAGE_TYPES) {
                        if (size > MediaPrep.MAX_IMAGE_SOURCE) throw IllegalArgumentException("That photo is larger than ${MediaPrep.fmtBytes(MediaPrep.MAX_IMAGE_SOURCE)}.")
                        val main = MediaPrep.shrinkImage(ctx, uri, 1280, 82)
                        val thumb = MediaPrep.shrinkImage(ctx, uri, 400, 70)
                        items.add(PickedItem(kind = "image", uri = null, mainBytes = main.bytes, mime = main.mime, ext = main.ext, thumbBytes = thumb.bytes, w = main.w, h = main.h, bytes = main.bytes.size.toLong(), src = uri))
                    } else if (mime in MediaPrep.VIDEO_TYPES) {
                        if (size > MediaPrep.MAX_VIDEO) throw IllegalArgumentException("That video is larger than ${MediaPrep.fmtBytes(MediaPrep.MAX_VIDEO)}.")
                        val info = MediaPrep.videoInfo(ctx, uri)
                        items.add(PickedItem(kind = "video", uri = uri, mainBytes = null, mime = mime, ext = MediaPrep.videoExt(mime), thumbBytes = info.poster?.bytes, w = info.w, h = info.h, bytes = size.coerceAtLeast(0)))
                    } else throw IllegalArgumentException("That is not a supported photo or video.")
                } catch (e: Exception) { toast.show(e.message ?: "Could not add that file.", true) }
                finally { working-- }
            }
        }
    }

    val roomNow = (max - items.size - working).coerceAtLeast(0)
    // X Studio's own gallery: albums, photos and videos together, numbered multi-select.
    val gallery = rememberXPicker { uris -> add(uris) }
    fun launchPicker() = gallery.open(PickKind.MEDIA, roomNow.coerceAtLeast(1))

    fun publish() {
        if (busy || working > 0) return
        busy = true; err = null; pct = 0
        val folder = s.meId + "/" + UUID.randomUUID()
        val done = mutableListOf<String>()
        scope.launch {
            try {
                // HD: re-encode every original photo at 2560 px / quality 92 (standard is 1280 px / 82) BEFORE uploading,
                // so the progress bar reflects the real upload size and a bad file fails early instead of half-way.
                val prepared = items.map { item ->
                    val hdImg = if (hd && item.kind == "image" && item.src != null) MediaPrep.shrinkImage(ctx, item.src, 2560, 92) else null
                    PreparedMain(hdImg?.bytes ?: item.mainBytes, hdImg?.w ?: item.w, hdImg?.h ?: item.h, hdImg?.bytes?.size?.toLong() ?: item.bytes)
                }
                val total = (prepared.sumOf { it.size } + items.sumOf { (it.thumbBytes?.size ?: 0).toLong() }).coerceAtLeast(1)
                var sent = 0L
                val rows = items.mapIndexed { i, it ->
                    val mainPath = "$folder/$i.${it.ext}"
                    val mainBytes = prepared[i].bytes
                    val outW = prepared[i].w
                    val outH = prepared[i].h
                    val outSize = prepared[i].size
                    val body = if (mainBytes != null) SocialApi.UploadBody.ofBytes(mainBytes, it.mime)
                    else SocialApi.UploadBody(it.mime, it.bytes) { ctx.contentResolver.openInputStream(it.uri!!)!! }
                    SocialApi.uploadFile(SocialApi.B_MEDIA, mainPath, body) { f -> pct = (((sent + f * outSize) / total) * 100).toInt().coerceIn(0, 100) }
                    done.add(mainPath); sent += outSize
                    var thumbPath = ""
                    if (it.thumbBytes != null) {
                        thumbPath = "$folder/$i-t.jpg"
                        SocialApi.uploadFile(SocialApi.B_MEDIA, thumbPath, SocialApi.UploadBody.ofBytes(it.thumbBytes, "image/jpeg"))
                        done.add(thumbPath); sent += it.thumbBytes.size
                        pct = ((sent.toFloat() / total) * 100).toInt().coerceIn(0, 100)
                    }
                    SocialApi.args("kind" to it.kind, "storage_path" to mainPath, "thumb_path" to thumbPath,
                        "width" to outW.takeIf { v -> v > 0 }, "height" to outH.takeIf { v -> v > 0 }, "bytes" to outSize)
                }
                SocialApi.rpcRaw("social_create_post", SocialApi.args("p_caption" to caption, "p_media" to rows))
                toast.show("Posted")
                s.navigate(XRoute.Feed)
            } catch (e: Exception) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { SocialApi.removeFiles(SocialApi.B_MEDIA, done) }
                err = e.message ?: "Could not publish"
                busy = false
            }
        }
    }

    val canPost = (items.isNotEmpty() || caption.isNotBlank()) && !busy && working == 0
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHead("New post")
        if (s.me.suspended) { XError("Your account is suspended, so you cannot post right now."); return@Column }
        Column(Modifier.fillMaxWidth().xsCard(28.dp).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color(0xFF262626)).border(1.dp, XS.Line, RoundedCornerShape(22.dp)).padding(horizontal = 16.dp, vertical = 12.dp)) {
                XTextField(caption, { caption = it }, "Write a caption…", Modifier.fillMaxWidth(), singleLine = false, minHeight = 72.dp, maxLength = 2200, enabled = !busy)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items.forEach { it ->
                    Box(Modifier.size(84.dp).clip(RoundedCornerShape(16.dp)).border(1.dp, XS.Line, RoundedCornerShape(16.dp))) {
                        PreviewTile(it.thumbBytes ?: it.mainBytes, Modifier.fillMaxSize())
                        if (it.kind == "video") Icon(Icons.Filled.Videocam, null, tint = Color.White, modifier = Modifier.align(Alignment.TopStart).padding(6.dp).size(16.dp))
                        Text(MediaPrep.fmtBytes(it.bytes), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x99000000)).padding(horizontal = 5.dp))
                        if (!busy) Icon(Icons.Filled.Close, "Remove", tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(3.dp).size(26.dp).clip(CircleShape).background(Color(0xA6000000)).clickable { items.remove(it) }.padding(5.dp))
                    }
                }
                repeat(working) { Box(Modifier.size(84.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF262626)), contentAlignment = Alignment.Center) { XSpinner() } }
                if (items.size + working < max && !busy) Column(
                    Modifier.size(84.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF262626)).dashedBorder().clickable { launchPicker() },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Outlined.AddPhotoAlternate, null, tint = Color.White, modifier = Modifier.size(28.dp))
                    Text("Add", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
            Text("Photos are resized on your phone before upload. Up to $max files; videos up to ${MediaPrep.fmtBytes(MediaPrep.MAX_VIDEO).replace(".0", "")}.", color = XS.Dim, fontSize = 13.sp, lineHeight = 19.sp)
            if (items.any { it.kind == "image" }) {
                com.xstudio.app.core.designsystem.XToggleTile(
                    label = "HD upload",
                    checked = hd,
                    onToggle = { if (!busy) hd = !hd },
                    modifier = Modifier.fillMaxWidth(),
                    hint = if (hd) "Sharper photos up to 2560 px. Bigger files, slower upload." else "Standard: resized to 1280 px. Fast and light."
                )
            }
            if (busy) ProgressPill(pct)
            err?.let { XError(it) { publish() } }
            XButton("Post", { publish() }, Modifier.fillMaxWidth(), primary = canPost, enabled = canPost, loading = busy, height = 50.dp)
        }
    }
}

@Composable
private fun ProgressPill(pct: Int) {
    Box(Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(99.dp)).background(Color(0x14FFFFFF)).border(1.dp, XS.Line, RoundedCornerShape(99.dp)), contentAlignment = Alignment.Center) {
        Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(pct / 100f).background(Color(0x73F08A3C)))
        Text(if (pct < 100) "Uploading $pct%" else "Publishing…", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
fun StoryComposeScreen() {
    val s = LocalSession.current
    val toast = LocalToast.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var ready by remember { mutableStateOf<Boolean?>(null) }
    var tab by remember { mutableStateOf("media") }
    var pick by remember { mutableStateOf<PickedItem?>(null) }
    var working by remember { mutableStateOf(false) }
    var caption by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var bg by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var pct by remember { mutableIntStateOf(0) }
    var err by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        ready = try { SocialApi.rpcRaw("social_story_tray"); true } catch (e: SocialApi.SocialException) { e.code != "not_setup" } catch (e: Exception) { true }
    }

    val picker = rememberXPicker { uris ->
        val uri = uris.firstOrNull() ?: return@rememberXPicker
        working = true; err = null
        scope.launch {
            try {
                val mime = MediaPrep.mimeOf(ctx, uri)
                val size = MediaPrep.sizeOf(ctx, uri)
                pick = if (mime in MediaPrep.IMAGE_TYPES) {
                    if (size > MediaPrep.MAX_IMAGE_SOURCE) throw IllegalArgumentException("That photo is larger than ${MediaPrep.fmtBytes(MediaPrep.MAX_IMAGE_SOURCE)}.")
                    val m = MediaPrep.shrinkImage(ctx, uri, 1280, 82)
                    PickedItem(kind = "image", uri = null, mainBytes = m.bytes, mime = m.mime, ext = m.ext, thumbBytes = m.bytes, w = m.w, h = m.h, bytes = m.bytes.size.toLong())
                } else if (mime in MediaPrep.VIDEO_TYPES) {
                    if (size > MediaPrep.MAX_VIDEO) throw IllegalArgumentException("That video is larger than ${MediaPrep.fmtBytes(MediaPrep.MAX_VIDEO)}.")
                    val info = MediaPrep.videoInfo(ctx, uri)
                    PickedItem(kind = "video", uri = uri, mainBytes = null, mime = mime, ext = MediaPrep.videoExt(mime), thumbBytes = info.poster?.bytes, w = info.w, h = info.h, bytes = size.coerceAtLeast(0))
                } else throw IllegalArgumentException("That is not a supported photo or video.")
            } catch (e: Exception) { toast.show(e.message ?: "Could not add that file.", true) }
            finally { working = false }
        }
    }

    fun publish() {
        if (busy || working) return
        busy = true; err = null; pct = 0
        val done = mutableListOf<String>()
        scope.launch {
            try {
                if (tab == "text") {
                    SocialApi.rpcRaw("social_story_create", SocialApi.args("p_kind" to "text", "p_path" to null, "p_thumb" to null, "p_caption" to text.trim(), "p_bg" to bg, "p_w" to null, "p_h" to null, "p_bytes" to null))
                } else {
                    val p = pick ?: return@launch
                    val path = s.meId + "/stories/" + UUID.randomUUID() + "/0." + p.ext
                    val body = if (p.mainBytes != null) SocialApi.UploadBody.ofBytes(p.mainBytes, p.mime) else SocialApi.UploadBody(p.mime, p.bytes) { ctx.contentResolver.openInputStream(p.uri!!)!! }
                    SocialApi.uploadFile(SocialApi.B_MEDIA, path, body) { f -> pct = (f * 100).toInt() }
                    done.add(path); pct = 100
                    SocialApi.rpcRaw("social_story_create", SocialApi.args("p_kind" to p.kind, "p_path" to path, "p_thumb" to "", "p_caption" to caption.trim(), "p_bg" to 0, "p_w" to p.w.takeIf { it > 0 }, "p_h" to p.h.takeIf { it > 0 }, "p_bytes" to p.bytes))
                }
                toast.show("Story posted")
                s.navigate(XRoute.Feed)
            } catch (e: Exception) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { SocialApi.removeFiles(SocialApi.B_MEDIA, done) }
                err = if (e is SocialApi.SocialException && e.code == "not_setup") "Stories are not turned on yet. The database setup for Stories has to be run first." else (e.message ?: "Could not post story")
                busy = false
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHead("New story")
        when {
            s.me.suspended -> XError("Your account is suspended, so you cannot post right now.")
            ready == null -> CenterSpinner()
            ready == false -> XEmpty("Stories are not turned on yet", "The Stories database setup has not been run in Supabase yet. Once it is, this page will work.")
            else -> Column(Modifier.fillMaxWidth().xsCard(28.dp).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(99.dp)).background(Color(0xFF262626)).border(1.dp, XS.Line, RoundedCornerShape(99.dp)).padding(4.dp)) {
                    listOf("media" to "Photo / Video", "text" to "Text").forEach { (k, label) ->
                        Row(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(99.dp)).background(if (tab == k) Color(0x2BFFFFFF) else Color.Transparent).clickable(enabled = !busy) { tab = k },
                            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (k == "media") Icons.Outlined.AddPhotoAlternate else Icons.Outlined.TextFields, null, tint = Color.White, modifier = Modifier.size(17.dp))
                            Text("  $label", color = if (tab == k) Color.White else XS.Dim, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }
                }
                val canvasMod = Modifier.fillMaxWidth(0.62f).aspectRatio(9f / 16f).align(Alignment.CenterHorizontally).clip(RoundedCornerShape(22.dp)).border(1.dp, XS.Line, RoundedCornerShape(22.dp))
                if (tab == "media") {
                    Box(canvasMod.background(Color(0xFF262626)).clickable(enabled = pick == null && !working && !busy) {
                        picker.open(PickKind.MEDIA, 1)
                    }, contentAlignment = Alignment.Center) {
                        val p = pick
                        when {
                            p != null -> {
                                PreviewTile(p.thumbBytes, Modifier.fillMaxSize())
                                if (!busy) Icon(Icons.Filled.Close, "Remove", tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(28.dp).clip(CircleShape).background(Color(0xA6000000)).clickable { pick = null }.padding(6.dp))
                                Text((if (p.kind == "video") "Video · " else "") + MediaPrep.fmtBytes(p.bytes), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.align(Alignment.BottomStart).padding(8.dp).clip(RoundedCornerShape(8.dp)).background(Color(0x99000000)).padding(horizontal = 8.dp))
                            }
                            working -> XSpinner(30.dp)
                            else -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Outlined.AddPhotoAlternate, null, tint = XS.Dim, modifier = Modifier.size(34.dp))
                                Text("Choose a photo or video", color = XS.Dim, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(99.dp)).background(Color(0xFF262626)).border(1.dp, XS.Line, RoundedCornerShape(99.dp)).padding(horizontal = 16.dp)) {
                        XTextField(caption, { caption = it }, "Add a caption (optional)", Modifier.fillMaxWidth(), maxLength = 300, enabled = !busy)
                    }
                } else {
                    Box(canvasMod.background(storyBrush(bg)).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                        if (text.isEmpty()) Text("Type something…", color = Color(0xB3FFFFFF), fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                        BasicTextField(text, { if (it.length <= 300) text = it }, enabled = !busy, cursorBrush = SolidColor(Color.White),
                            textStyle = TextStyle(color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center), modifier = Modifier.fillMaxWidth())
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        STORY_BG.indices.forEach { i ->
                            Box(Modifier.size(34.dp).clip(CircleShape).background(storyBrush(i)).border(2.dp, if (bg == i) Color.White else Color.Transparent, CircleShape).clickable { bg = i })
                        }
                    }
                }
                Text("Stories disappear after 24 hours. Videos up to 50 MB. People who can see your posts can see your story.", color = XS.Dim, fontSize = 13.sp, lineHeight = 19.sp)
                if (busy) ProgressPill(pct)
                err?.let { XError(it) { publish() } }
                val can = !busy && !working && (if (tab == "text") text.isNotBlank() else pick != null)
                XButton("Share to your story", { publish() }, Modifier.fillMaxWidth(), primary = can, enabled = can, loading = busy, height = 50.dp)
            }
        }
    }
}
