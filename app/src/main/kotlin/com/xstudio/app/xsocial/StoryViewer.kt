package com.xstudio.app.xsocial

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xstudio.app.network.SocialApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val STORY_BG: List<Pair<Color, Color>> = listOf(
    0xFF7F5AF0 to 0xFF2CB1BC, 0xFFFF5A7A to 0xFFFFB347, 0xFF11998E to 0xFF38EF7D, 0xFF396AFC to 0xFF2948FF,
    0xFFF953C6 to 0xFFB91D73, 0xFFFC4A1A to 0xFFF7B733, 0xFF1D2B64 to 0xFFF8CDDA, 0xFF0F2027 to 0xFF2C5364,
    0xFF834D9B to 0xFFD04ED6, 0xFF232526 to 0xFF414345, 0xFF00C6FF to 0xFF0072FF, 0xFFEE0979 to 0xFFFF6A00,
    0xFF56AB2F to 0xFFA8E063, 0xFF614385 to 0xFF516395, 0xFFE96443 to 0xFF904E95, 0xFF000000 to 0xFF434343
).map { Color(it.first) to Color(it.second) }

fun storyBrush(i: Int): Brush {
    val p = STORY_BG.getOrElse(i) { STORY_BG[0] }
    return Brush.linearGradient(listOf(p.first, p.second))
}

private const val SECONDS = 5f
private const val MAX_VIDEO_SECONDS = 60_000L

@Composable
fun StoryViewer(tray: List<TrayItem>, start: Int, onClose: (Boolean) -> Unit) {
    var changed by remember { mutableStateOf(false) }
    var closed by remember { mutableStateOf(false) }
    val finish = { if (!closed) { closed = true; onClose(changed) } }
    Dialog(
        onDismissRequest = finish,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)
    ) {
        StoryContent(tray, start, markChanged = { changed = true }, close = finish)
    }
}

@Composable
private fun StoryContent(tray: List<TrayItem>, start: Int, markChanged: () -> Unit, close: () -> Unit) {
    val session = LocalSession.current
    val toast = LocalToast.current
    val confirm = LocalConfirm.current
    val scope = rememberCoroutineScope()
    var a by remember { mutableIntStateOf(start.coerceIn(0, (tray.size - 1).coerceAtLeast(0))) }
    var sIdx by remember { mutableIntStateOf(-1) }
    var tick by remember { mutableIntStateOf(0) }
    val lists = remember { mutableStateMapOf<String, List<StoryItem>>() }
    var failed by remember { mutableStateOf<String?>(null) }
    var hold by remember { mutableStateOf(false) }
    var still by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var vp by remember { mutableFloatStateOf(0f) }
    var progress by remember { mutableFloatStateOf(0f) }
    var muted by remember { mutableStateOf(false) }
    var reply by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    val seen = remember { mutableSetOf<String>() }

    val cur = tray.getOrNull(a)
    if (cur == null) { LaunchedEffect(Unit) { close() }; return }
    val uid = cur.author.id
    val list = lists[uid]
    val st = if (list != null && sIdx >= 0) list.getOrNull(sIdx) else null

    fun goto(na: Int, ns: Int) { a = na; sIdx = ns; ready = false; vp = 0f; progress = 0f; tick++ }
    val next: () -> Unit = {
        val l = lists[tray[a].author.id]
        if (l != null) {
            if (sIdx < l.size - 1) goto(a, sIdx + 1) else if (a < tray.size - 1) goto(a + 1, -1) else close()
        }
    }
    val prev: () -> Unit = { if (sIdx > 0) goto(a, sIdx - 1) else if (a > 0) goto(a - 1, -1) else goto(a, 0) }
    val skip: () -> Unit = { if (a < tray.size - 1) goto(a + 1, -1) else close() }
    val nextS by rememberUpdatedState(next)
    val prevS by rememberUpdatedState(prev)
    val skipS by rememberUpdatedState(skip)
    val closeS by rememberUpdatedState(close)

    LaunchedEffect(uid) {
        if (lists[uid] == null) {
            failed = null
            try { lists[uid] = SocialApi.rpcList<StoryItem>("social_user_stories", SocialApi.args("p_user" to uid)) }
            catch (e: Exception) { failed = e.message ?: "Could not load this story." }
        }
    }
    LaunchedEffect(list, sIdx) {
        if (list != null && sIdx == -1) {
            if (list.isEmpty()) skipS() else sIdx = list.indexOfFirst { !it.seen }.let { if (it < 0) 0 else it }
        }
    }
    LaunchedEffect(st?.id) {
        val x = st
        if (x != null && !cur.isMe && seen.add(x.id)) {
            markChanged()
            runCatching { SocialApi.rpcRaw("social_story_view", SocialApi.args("p_story" to x.id)) }
            lists[uid] = lists[uid].orEmpty().map { if (it.id == x.id) it.copy(seen = true) else it }
        }
    }

    val isText = st?.kind == "text"
    val isVideo = st?.kind == "video"
    val userPaused = hold || still || sheet || confirm.request != null
    val pausedNow by rememberUpdatedState(userPaused || !(isText || ready))

    // Image/text stories advance after 5 seconds; the timer stops while held, typing, or still loading.
    LaunchedEffect(a, sIdx, tick, st?.id) {
        progress = 0f
        if (st == null || isVideo) return@LaunchedEffect
        var last = androidx.compose.runtime.withFrameNanos { it }
        while (true) {
            val now = androidx.compose.runtime.withFrameNanos { it }
            val dt = (now - last) / 1_000_000f
            last = now
            if (!pausedNow) {
                progress += dt / (SECONDS * 1000f)
                if (progress >= 1f) { nextS(); break }
            }
        }
    }
    // An image that cannot load must not freeze the story forever.
    LaunchedEffect(st?.id, tick) { if (st != null && !isText && !isVideo) { delay(8000); ready = true } }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
    ) {
        // stage
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            when {
                st == null -> if (failed != null) Text(failed.orEmpty(), color = Color.White, modifier = Modifier.padding(24.dp)) else XSpinner(30.dp)
                isText -> Box(Modifier.fillMaxSize().background(storyBrush(st.bg)).padding(horizontal = 24.dp, vertical = 32.dp), contentAlignment = Alignment.Center) {
                    Text(st.caption, color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, lineHeight = 35.sp)
                }
                isVideo -> key(st.id, tick) {
                    var url by remember { mutableStateOf<String?>(null) }
                    var bad by remember { mutableStateOf(false) }
                    LaunchedEffect(Unit) {
                        val u = st.path?.let { SocialApi.signedUrl(SocialApi.B_MEDIA, it) }
                        if (u == null) { bad = true; ready = true } else url = u
                    }
                    val u = url
                    when {
                        bad -> Text("This story could not be loaded.", color = XS.Dim)
                        u == null -> XSpinner(30.dp)
                        else -> XVideoPlayer(u, Modifier.fillMaxSize(), playing = !userPaused, muted = muted, fit = true,
                            onReady = { ready = true },
                            onProgress = { p, d -> vp = if (d > 0) p.toFloat() / d else 0f; if (p >= MAX_VIDEO_SECONDS) nextS() },
                            onEnded = { nextS() },
                            onError = { bad = true; ready = true })
                    }
                }
                else -> key(st.id, tick) { SignedImage(st.path, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, onLoaded = { ready = true }) }
            }
        }

        // gesture layer: tap left/right, hold to pause, swipe down to close
        if (st != null) Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var finished = false
                    val up = withTimeoutOrNull(220L) {
                        val u = waitForUpOrCancellation()
                        finished = true
                        u
                    }
                    if (up != null) {
                        val dy = up.position.y - down.position.y
                        if (dy > 90.dp.toPx()) closeS()
                        else if (down.position.x < size.width * 0.35f) prevS() else nextS()
                    } else if (!finished) {
                        hold = true
                        waitForUpOrCancellation()
                        hold = false
                    }
                }
            }
        )

        // top: progress bars + author
        Column(
            Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0x8C000000), Color.Transparent))).statusBarsPadding().padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!list.isNullOrEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                list.forEachIndexed { i, _ ->
                    val f = when { i < sIdx -> 1f; i == sIdx -> if (isVideo) vp else progress; else -> 0f }
                    Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x59FFFFFF))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(f.coerceIn(0f, 1f)).background(Color.White))
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                XAvatar(cur.author, 34.dp)
                Text("@${cur.author.username}", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp,
                    modifier = Modifier.clickable { closeS(); session.navigate(XRoute.Profile(cur.author.username)) })
                if (st != null) Text(SocialFormat.timeAgo(st.createdAt), color = Color(0xBFFFFFFF), fontSize = 12.5.sp)
                Spacer(Modifier.weight(1f))
                if (isVideo) Icon(if (muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp, if (muted) "Turn sound on" else "Turn sound off", tint = Color.White,
                    modifier = Modifier.size(40.dp).clip(CircleShape).background(Color(0x4D000000)).clickable { muted = !muted }.padding(9.dp))
                Icon(Icons.Filled.Close, "Close story", tint = Color.White,
                    modifier = Modifier.size(40.dp).clip(CircleShape).background(Color(0x4D000000)).clickable { closeS() }.padding(8.dp))
            }
        }

        if (st != null && !isText && st.caption.isNotBlank()) {
            Text(st.caption, color = Color.White, fontSize = 16.sp, lineHeight = 22.sp, textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 84.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000)))).padding(horizontal = 16.dp, vertical = 16.dp))
        }

        // bottom: owner tools or reply box
        if (st != null && cur.isMe) {
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.clip(RoundedCornerShape(99.dp)).background(Color(0x80000000)).border(1.dp, Color(0x59FFFFFF), RoundedCornerShape(99.dp)).clickable { sheet = true }.padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.Visibility, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    val v = st.views ?: 0
                    Text("$v ${if (v == 1) "viewer" else "viewers"}", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                }
                Spacer(Modifier.weight(1f))
                Icon(Icons.Outlined.Delete, "Delete story", tint = Color.White, modifier = Modifier.size(44.dp).clip(CircleShape).clickable {
                    confirm.ask("Delete this story?", "It will be removed for everyone.", "Delete", true) {
                        scope.launch {
                            try {
                                val paths = SocialApi.rpcList<String>("social_story_delete", SocialApi.args("p_story" to st.id))
                                SocialApi.removeFiles(SocialApi.B_MEDIA, paths)
                                markChanged()
                                val rest = (lists[uid].orEmpty()).filter { it.id != st.id }
                                lists[uid] = rest
                                if (rest.isEmpty()) closeS() else goto(a, minOf(sIdx, rest.size - 1))
                                toast.show("Story deleted")
                            } catch (e: Exception) { toast.show(e.message ?: "Could not delete", true) }
                        }
                    }
                }.padding(10.dp))
            }
        } else if (st != null && cur.author.id != session.meId) {
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(99.dp)).background(Color(0x73000000)).border(1.dp, Color(0x73FFFFFF), RoundedCornerShape(99.dp)).padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
                    if (reply.isEmpty()) Text("Reply to @${cur.author.username}…", color = Color(0xBFFFFFFF), fontSize = 15.sp)
                    BasicTextField(reply, { if (it.length <= 500) reply = it }, singleLine = true, textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                        cursorBrush = SolidColor(Color.White), modifier = Modifier.fillMaxWidth().onFocusChanged { still = it.isFocused })
                }
                Box(Modifier.size(46.dp).clip(CircleShape).background(Color(0x73F08A3C)).clickable(enabled = reply.isNotBlank() && !sending) {
                    val body = reply.trim()
                    sending = true
                    scope.launch {
                        try {
                            val cid = SocialApi.rpcString("social_start_conversation", SocialApi.args("p_target" to cur.author.id))
                            SocialApi.sendMessage(cid, "↩ Replied to your story: $body", null)
                            reply = ""; toast.show("Reply sent")
                        } catch (e: Exception) { toast.show(e.message ?: "Could not send", true) }
                        finally { sending = false }
                    }
                }, contentAlignment = Alignment.Center) {
                    if (sending) XSpinner(18.dp) else Icon(Icons.AutoMirrored.Filled.Send, "Send reply", tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
        }
    }

    if (sheet && st != null) ViewersSheet(st.id) { sheet = false }
}

@Composable
private fun ViewersSheet(id: String, onClose: () -> Unit) {
    var rows by remember { mutableStateOf<List<StoryViewerRow>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(id) {
        try { rows = SocialApi.rpcList("social_story_viewers", SocialApi.args("p_story" to id)) }
        catch (e: Exception) { err = e.message ?: "Could not load viewers." }
    }
    XSheet(if (rows != null) "Seen by ${rows!!.size}" else "Seen by", onClose) {
        when {
            err != null -> XError(err.orEmpty())
            rows == null -> CenterSpinner()
            rows!!.isEmpty() -> XEmpty("No views yet", "People who open your story will show up here.")
            else -> rows!!.forEach { r -> UserLine(r.user, sub = SocialFormat.timeAgo(r.viewedAt), size = 40.dp, onOpen = { onClose() }, modifier = Modifier.padding(vertical = 4.dp)) }
        }
    }
}
