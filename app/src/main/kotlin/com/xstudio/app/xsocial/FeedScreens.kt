package com.xstudio.app.xsocial

import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xstudio.app.data.model.SocialComment
import com.xstudio.app.data.model.SocialMediaItem
import com.xstudio.app.data.model.SocialPost
import com.xstudio.app.network.SocialApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class Cursor(val ts: String, val id: String)

suspend fun loadPosts(kind: String, userId: String?, cur: Cursor?, size: Int): Page<SocialPost, Cursor> {
    val base: Array<Pair<String, Any?>> = arrayOf("p_before_ts" to cur?.ts, "p_before_id" to cur?.id, "p_limit" to size)
    val items: List<SocialPost> = when (kind) {
        "user" -> SocialApi.rpcList("social_user_posts", SocialApi.args("p_user" to userId, *base))
        "saved" -> SocialApi.rpcList("social_saved_page", SocialApi.args(*base))
        else -> SocialApi.rpcList("social_feed", SocialApi.args("p_mode" to kind, *base))
    }
    val last = items.lastOrNull()
    return Page(items, if (items.size < size || last == null) null else Cursor(last.createdAt, last.id))
}

@Composable
fun PageHead(title: String, right: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        right()
    }
}

// ------------------------------------------------------------------------- feed

@Composable
fun FeedScreen() {
    val s = LocalSession.current
    val q = rememberPaged<SocialPost, Cursor>("feed") { cur -> loadPosts("explore", null, cur, 8) }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 120.dp)) {
        item {
            PageHead("Feed") { XButton("New post", { s.navigate(XRoute.New) }, icon = Icons.Outlined.AddBox, height = 40.dp) }
        }
        item { StoryTray() }
        postList(q, "No posts yet", "Posts from everyone will show up here. Be the first to post.")
    }
}

fun androidx.compose.foundation.lazy.LazyListScope.postList(q: PagedState<SocialPost, Cursor>, emptyTitle: String, emptyBody: String) {
    when {
        q.error != null && q.items.isEmpty() -> item { XError(q.error.orEmpty(), q::retry) }
        q.loading -> item { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { PostSkeleton(); PostSkeleton() } }
        q.items.isEmpty() -> item { XEmpty(emptyTitle, emptyBody) }
        else -> {
            items(q.items.toList(), key = { it.id }) { p ->
                Box(Modifier.animateItem()) {
                    PostCard(p, onChange = { np -> val i = q.items.indexOfFirst { it.id == np.id }; if (i >= 0) q.items[i] = np },
                        onRemove = { id -> q.items.removeAll { it.id == id } })
                }
            }
            pagedFooter(q)
        }
    }
}

// ------------------------------------------------------------------------- stories tray

@Composable
fun StoryTray() {
    val s = LocalSession.current
    var tray by remember { mutableStateOf<List<TrayItem>?>(null) }
    var open by remember { mutableStateOf<Int?>(null) }
    var bump by remember { mutableIntStateOf(0) }
    LaunchedEffect(bump) { tray = runCatching { SocialApi.rpcList<TrayItem>("social_story_tray") }.getOrNull() }
    val list = tray ?: return
    val self = s.me.author?.let { it.username to it.avatarPath } ?: s.me.profile?.let { it.username to it.avatarPath } ?: return
    val mineIdx = list.indexOfFirst { it.isMe }
    val ringNew = Brush.linearGradient(listOf(Color(0xFFFFB347), Color(0xFFFF5A7A), Color(0xFFF08A3C)))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(13.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 4.dp)) {
        item {
            Column(Modifier.width(68.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box {
                    Box(
                        Modifier.clip(CircleShape).background(if (mineIdx >= 0) ringNew else Brush.linearGradient(listOf(Color(0x40FFFFFF), Color(0x40FFFFFF)))).padding(3.dp)
                            .clickable { if (mineIdx >= 0) open = mineIdx else s.navigate(XRoute.StoryNew) }
                    ) { XAvatar(self.first, self.second, 56.dp, Modifier.border(2.dp, Color(0xFF101018), CircleShape)) }
                    Box(
                        Modifier.align(Alignment.BottomEnd).offset(x = (-1).dp, y = (-1).dp).size(22.dp).clip(CircleShape).background(XS.Accent)
                            .border(2.dp, Color(0xFF101018), CircleShape).clickable { s.navigate(XRoute.StoryNew) },
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Filled.Add, "Add to your story", tint = Color(0xFF101018), modifier = Modifier.size(14.dp)) }
                }
                Text("Your story", color = XS.Dim, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        items(list.withIndex().filter { !it.value.isMe }.toList(), key = { it.value.author.id }) { (i, t) ->
            Column(Modifier.width(68.dp).clickable { open = i }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.clip(CircleShape).background(if (t.unseen) ringNew else Brush.linearGradient(listOf(Color(0x40FFFFFF), Color(0x40FFFFFF)))).padding(3.dp)) {
                    XAvatar(t.author, 56.dp, Modifier.border(2.dp, Color(0xFF101018), CircleShape))
                }
                Text(t.author.username, color = XS.Dim, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
    }
    open?.let { start ->
        StoryViewer(tray = list, start = start, onClose = { changed -> open = null; if (changed) bump++ })
    }
}

// ------------------------------------------------------------------------- media

@Composable
private fun VideoItem(m: SocialMediaItem) {
    var src by remember(m.id) { mutableStateOf<String?>(null) }
    var busy by remember(m.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val u = src
    if (u != null) {
        XVideoPlayer(u, Modifier.fillMaxSize(), playing = true, controls = true)
    } else {
        Box(Modifier.fillMaxSize().clickable {
            if (!busy) { busy = true; scope.launch { src = SocialApi.signedUrl(SocialApi.B_MEDIA, m.path); busy = false } }
        }, contentAlignment = Alignment.Center) {
            if (!m.thumb.isNullOrBlank()) SignedImage(m.thumb, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color(0x40000000)), contentAlignment = Alignment.Center) {
                if (busy) XSpinner(26.dp) else Icon(Icons.Filled.PlayArrow, "Play video", tint = Color.White, modifier = Modifier.size(40.dp))
            }
        }
    }
}

@Composable
fun MediaView(media: List<SocialMediaItem>, onDoubleTap: () -> Unit = {}) {
    val first = media.firstOrNull() ?: return
    val fw = first.w
    val fh = first.h
    val ratio = if (fw != null && fh != null && fw > 0 && fh > 0) (fw.toFloat() / fh).coerceIn(0.8f, 1.91f) else 1f
    val pager = rememberPagerState(pageCount = { media.size })
    val burst = remember { androidx.compose.animation.core.Animatable(0f) }
    val burstScope = rememberCoroutineScope()
    Box(
        Modifier.fillMaxWidth().aspectRatio(ratio).clip(RoundedCornerShape(18.dp)).background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    onDoubleTap()
                    burstScope.launch {
                        burst.snapTo(0f)
                        burst.animateTo(1f, androidx.compose.animation.core.tween(650))
                    }
                })
            }
    ) {
        HorizontalPager(pager, Modifier.fillMaxSize()) { i ->
            val m = media[i]
            if (m.kind == "video") VideoItem(m) else SignedImage(m.path, Modifier.fillMaxSize())
        }
        if (burst.value > 0f && burst.value < 1f) {
            val b = burst.value
            Icon(
                Icons.Filled.Favorite, null, tint = Color.White,
                modifier = Modifier.align(Alignment.Center).size(96.dp).graphicsLayer {
                    val sc = if (b < 0.3f) 0.4f + b / 0.3f * 0.8f else 1.2f - (b - 0.3f) * 0.3f
                    scaleX = sc; scaleY = sc; alpha = if (b < 0.6f) 1f else 1f - (b - 0.6f) / 0.4f
                }
            )
        }
        if (media.size > 1) {
            Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                media.indices.forEach { i -> Box(Modifier.size(6.dp).clip(CircleShape).background(if (i == pager.currentPage) Color.White else Color(0x73FFFFFF))) }
            }
            Text("${pager.currentPage + 1}/${media.size}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).clip(RoundedCornerShape(99.dp)).background(Color(0x8C000000)).padding(horizontal = 9.dp, vertical = 2.dp))
        }
    }
}

// ------------------------------------------------------------------------- report

private val REPORT_REASONS = listOf(
    "spam" to "Spam", "harassment" to "Harassment or bullying", "hate" to "Hate speech",
    "nudity" to "Nudity or sexual content", "violence" to "Violence or threats", "self_harm" to "Self-harm",
    "impersonation" to "Pretending to be someone else", "other" to "Something else"
)

@Composable
fun ReportSheet(type: String, id: String, onClose: () -> Unit) {
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    var reason by remember { mutableStateOf("") }
    var details by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    XSheet("Report $type", onClose) {
        REPORT_REASONS.forEach { (k, label) ->
            Text(label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                    .background(if (reason == k) Color(0x29FFFFFF) else Color(0x0DFFFFFF))
                    .border(1.dp, if (reason == k) Color(0x99FFFFFF) else XS.Line, RoundedCornerShape(18.dp))
                    .clickable { reason = k }.padding(horizontal = 16.dp, vertical = 14.dp))
        }
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFF262626)).border(1.dp, XS.Line, RoundedCornerShape(18.dp)).padding(horizontal = 14.dp)) {
            XTextField(details, { details = it }, "Add details (optional)", Modifier.fillMaxWidth(), singleLine = false, minHeight = 72.dp, maxLength = 500)
        }
        XButton("Send report", {
            busy = true
            scope.launch {
                try { SocialApi.sendReport(type, id, reason, details); toast.show("Thanks. Our team will review this."); onClose() }
                catch (e: Exception) { toast.show(e.message ?: "Could not send", true); busy = false }
            }
        }, Modifier.fillMaxWidth(), primary = true, enabled = reason.isNotEmpty(), loading = busy)
    }
}

// ------------------------------------------------------------------------- post card

@Composable
fun PostCard(post: SocialPost, onChange: (SocialPost) -> Unit, onRemove: (String) -> Unit, detail: Boolean = false) {
    val s = LocalSession.current
    val toast = LocalToast.current
    val confirm = LocalConfirm.current
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf(false) }
    var more by remember(post.id) { mutableStateOf(false) }
    var inflight by remember { mutableStateOf(false) }
    val mine = post.author.id == s.meId
    val staff = s.me.staffRole
    val canMod = staff != null && !mine && !post.removed &&
        (if (staff == "admin") post.author.rank !in listOf("owner", "developer", "admin") else post.author.rank != "owner")
    val long = post.caption.length > 160 && !detail && !more
    val pop = remember { androidx.compose.animation.core.Animatable(1f) }
    var firstLike by remember(post.id) { mutableStateOf(true) }
    LaunchedEffect(post.liked) {
        if (firstLike) firstLike = false
        else if (post.liked) {
            pop.snapTo(0.55f)
            pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.32f, stiffness = 480f))
        }
    }

    fun toggle(like: Boolean) {
        if (inflight) return
        inflight = true
        val before = post
        val next = if (like) !post.liked else !post.saved
        onChange(if (like) post.copy(liked = next, likeCount = (post.likeCount + if (next) 1 else -1).coerceAtLeast(0)) else post.copy(saved = next))
        scope.launch {
            try { if (like) SocialApi.setLike(post.id, s.meId, next) else SocialApi.setSaved(post.id, s.meId, next) }
            catch (e: Exception) { onChange(before); toast.show(e.message ?: "Failed", true) }
            finally { inflight = false }
        }
    }

    Column(Modifier.fillMaxWidth().xsCard(26.dp).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        UserLine(post.author, sub = SocialFormat.timeAgo(post.createdAt), size = 46.dp) {
            Icon(Icons.Filled.MoreHoriz, "Post options", tint = Color.White, modifier = Modifier.size(40.dp).clip(CircleShape).clickable { menu = true }.padding(8.dp))
        }
        if (post.removed) Text("This post was removed by a moderator" + if (mine) " and is only visible to you." else ".", color = Color(0xFFFFD9A0), fontSize = 13.sp)
        if (post.media.isNotEmpty()) MediaView(post.media, onDoubleTap = { if (!post.liked) toggle(true) })
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.clip(RoundedCornerShape(99.dp)).clickable { toggle(true) }.padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(if (post.liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, if (post.liked) "Unlike" else "Like", tint = if (post.liked) XS.Like else Color.White, modifier = Modifier.size(26.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value })
                Text("${post.likeCount}", color = if (post.liked) XS.Like else Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
            Row(Modifier.clip(RoundedCornerShape(99.dp)).clickable { s.navigate(XRoute.Post(post.id)) }.padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.ChatBubbleOutline, "${post.commentCount} comments", tint = Color.White, modifier = Modifier.size(26.dp))
                Text("${post.commentCount}", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.weight(1f))
            Icon(if (post.saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, if (post.saved) "Remove from saved" else "Save",
                tint = if (post.saved) XS.Accent else Color.White, modifier = Modifier.size(42.dp).clip(CircleShape).clickable { toggle(false) }.padding(8.dp))
        }
        if (post.caption.isNotBlank()) {
            Text(if (long) post.caption.take(160) + "… " else post.caption, color = Color.White, fontSize = 16.sp, lineHeight = 22.sp)
            if (long) Text("more", color = XS.Accent, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.clickable { more = true })
        }
        if (!detail && post.commentCount > 0) {
            Text("View all ${post.commentCount} comments", color = XS.Dim, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.clickable { s.navigate(XRoute.Post(post.id)) })
        }
    }

    if (menu) XSheet("Post options", { menu = false }) {
        MenuRow(Icons.Outlined.Share, "Share") {
            menu = false
            val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, "@${post.author.username}: ${post.caption}\n${shareLink(post.id)}") }
            ctx.startActivity(Intent.createChooser(i, "Share post"))
        }
        MenuRow(Icons.Outlined.ContentCopy, "Copy link") { menu = false; clip.setText(AnnotatedString(shareLink(post.id))); toast.show("Link copied") }
        if (!mine) MenuRow(Icons.Outlined.Flag, "Report post") { menu = false; report = true }
        if (!mine) MenuRow(Icons.Outlined.Block, "Block @${post.author.username}", danger = true) {
            menu = false
            confirm.ask("Block @${post.author.username}?", "You will no longer see each other's posts or be able to message each other.", "Block", true) {
                scope.launch { try { SocialApi.blockUser(post.author.id); onRemove(post.id); toast.show("Blocked @${post.author.username}") } catch (e: Exception) { toast.show(e.message ?: "Failed", true) } }
            }
        }
        if (canMod) MenuRow(Icons.Outlined.Shield, "Remove as moderator", danger = true) {
            menu = false
            confirm.ask("Remove this post as a moderator?", "The author is notified. You can restore it later.", "Remove", true) {
                scope.launch {
                    try { SocialApi.rpcRaw("social_moderate", SocialApi.args("p_action" to "remove_post", "p_target" to post.id, "p_reason" to null, "p_until" to null)); onChange(post.copy(removed = true)); toast.show("Post removed") }
                    catch (e: Exception) { toast.show(e.message ?: "Failed", true) }
                }
            }
        }
        if (mine) MenuRow(Icons.Outlined.Delete, "Delete post", danger = true) {
            menu = false
            confirm.ask("Delete this post?", "This cannot be undone.", "Delete", true) {
                scope.launch {
                    try {
                        SocialApi.deletePost(post.id)
                        SocialApi.removeFiles(SocialApi.B_MEDIA, post.media.flatMap { m -> if (!m.thumb.isNullOrBlank()) listOf(m.path, m.thumb) else listOf(m.path) })
                        onRemove(post.id); toast.show("Post deleted")
                        if (detail) s.back()
                    } catch (e: Exception) { toast.show(e.message ?: "Failed", true) }
                }
            }
        }
    }
    if (report) ReportSheet("post", post.id) { report = false }
}

// ------------------------------------------------------------------------- post detail + comments

@Composable
fun PostDetailScreen(id: String, recordView: Boolean) {
    val s = LocalSession.current
    val toast = LocalToast.current
    val confirm = LocalConfirm.current
    val scope = rememberCoroutineScope()
    var post by remember(id) { mutableStateOf<SocialPost?>(null) }
    var state by remember(id) { mutableStateOf("loading") }
    var err by remember(id) { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }
    val comments = rememberPaged<SocialComment, Cursor>("comments:$id") { cur ->
        val items: List<SocialComment> = SocialApi.rpcList("social_comments_page",
            SocialApi.args("p_post" to id, "p_parent" to null, "p_after_ts" to cur?.ts, "p_after_id" to cur?.id, "p_limit" to 20))
        val last = items.lastOrNull()
        Page(items, if (items.size < 20 || last == null) null else Cursor(last.createdAt, last.id))
    }
    val replies = remember(id) { mutableStateMapOf<String, List<SocialComment>>() }
    var replyTo by remember { mutableStateOf<SocialComment?>(null) }
    var text by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }

    LaunchedEffect(id, tick) {
        try {
            post = SocialApi.rpcOrNull<SocialPost>("social_post_get", SocialApi.args("p_id" to id))
            state = if (post == null) "missing" else "ready"
        } catch (e: Exception) { err = e.message ?: "Could not load this post."; state = "error" }
    }
    LaunchedEffect(id, recordView) {
        if (recordView) { delay(1000); runCatching { SocialApi.rpcRaw("social_record_view", SocialApi.args("p_post" to id)) } }
    }
    suspend fun loadReplies(parent: String) {
        runCatching {
            val rows: List<SocialComment> = SocialApi.rpcList("social_comments_page",
                SocialApi.args("p_post" to id, "p_parent" to parent, "p_after_ts" to null, "p_after_id" to null, "p_limit" to 50))
            replies[parent] = rows
        }
    }
    val likeInFlight = remember { mutableSetOf<String>() }
    fun like(c: SocialComment, top: Boolean) {
        if (!likeInFlight.add(c.id)) return          // ignore rapid re-taps while the request is running
        fun put(v: SocialComment) {
            if (top) { val i = comments.items.indexOfFirst { it.id == c.id }; if (i >= 0) comments.items[i] = v }
            else { val p = c.parentId; if (p != null) replies[p] = replies[p].orEmpty().map { if (it.id == c.id) v else it } }
        }
        val n = c.copy(liked = !c.liked, likeCount = (c.likeCount + if (!c.liked) 1 else -1).coerceAtLeast(0))
        put(n)
        scope.launch {
            try {
                SocialApi.setCommentLike(c.id, s.meId, n.liked)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                put(c)                                   // roll the heart and count back
                toast.show(e.message ?: "Failed", true)
            } finally {
                likeInFlight.remove(c.id)
            }
        }
    }
    fun delete(c: SocialComment) {
        confirm.ask("Delete this comment?", null, "Delete", true) {
            scope.launch {
                try {
                    SocialApi.deleteComment(c.id)
                    if (c.parentId == null) comments.items.removeAll { it.id == c.id } else replies[c.parentId] = replies[c.parentId].orEmpty().filter { it.id != c.id }
                    post = post?.let { it.copy(commentCount = (it.commentCount - 1).coerceAtLeast(0)) }
                } catch (e: Exception) { toast.show(e.message ?: "Failed", true) }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        when (state) {
            "loading" -> CenterSpinner()
            "error" -> XError(err) { state = "loading"; tick++ }
            "missing" -> XEmpty("Post not found", "It may have been removed, or you may not be able to see it.")
            else -> {
                val p = post!!
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp)) {
                    item { PostCard(p, onChange = { post = it }, onRemove = { s.back() }, detail = true) }
                    item { Text("Comments", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, modifier = Modifier.padding(start = 4.dp)) }
                    if (comments.loading) item { CenterSpinner() }
                    else if (comments.items.isEmpty()) item { Text("No comments yet. Be the first.", color = XS.Dim, fontSize = 14.sp, modifier = Modifier.padding(start = 4.dp)) }
                    items(comments.items.toList(), key = { it.id }) { c ->
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CommentRow(c, s.meId, { replyTo = c }, { like(c, true) }, { delete(c) })
                            val th = replies[c.id]
                            if (th != null) Column(Modifier.padding(start = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                th.forEach { r -> CommentRow(r, s.meId, { replyTo = c }, { like(r, false) }, { delete(r) }) }
                            } else if (c.replyCount > 0) {
                                Text("View ${c.replyCount} ${if (c.replyCount == 1) "reply" else "replies"}", color = XS.Accent, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                                    modifier = Modifier.padding(start = 52.dp).clickable { scope.launch { loadReplies(c.id) } })
                            }
                        }
                    }
                    pagedFooter(comments)
                }
                Column(Modifier.fillMaxWidth().padding(bottom = dockOrImePadding()).xsCard(26.dp).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    replyTo?.let { r ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Replying to @${r.author.username}", color = XS.Dim, fontSize = 13.sp)
                            Text("Cancel", color = XS.Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { replyTo = null })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f).clip(RoundedCornerShape(99.dp)).background(Color(0x1AFFFFFF)).padding(horizontal = 16.dp)) {
                            XTextField(text, { text = it }, "Add a comment…", Modifier.fillMaxWidth(), maxLength = 1000)
                        }
                        Box(Modifier.size(44.dp).clip(CircleShape).background(if (text.isBlank() || sending) Color(0x1AFFFFFF) else Color(0x73F08A3C)).clickable(enabled = text.isNotBlank() && !sending) {
                            val parent = replyTo
                            sending = true
                            scope.launch {
                                try {
                                    SocialApi.addComment(id, text.trim(), parent?.id)
                                    text = ""; replyTo = null
                                    post = post?.let { it.copy(commentCount = it.commentCount + 1) }
                                    if (parent != null) loadReplies(parent.id)
                                    comments.reload()
                                } catch (e: Exception) { toast.show(e.message ?: "Could not post comment", true) }
                                finally { sending = false }
                            }
                        }, contentAlignment = Alignment.Center) {
                            if (sending) XSpinner(18.dp) else Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentRow(c: SocialComment, meId: String, onReply: () -> Unit, onLike: () -> Unit, onDelete: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        UserLine(c.author, sub = SocialFormat.timeAgo(c.createdAt), size = 38.dp)
        Text(c.body, color = Color.White, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(start = 49.dp))
        Row(Modifier.padding(start = 49.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.clickable(onClick = onLike).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(if (c.liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, "Like comment", tint = if (c.liked) XS.Like else XS.Dim, modifier = Modifier.size(17.dp))
                Text("${c.likeCount}", color = if (c.liked) XS.Like else XS.Dim, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Text("Reply", color = XS.Dim, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onReply).padding(vertical = 6.dp))
            if (c.author.id == meId) Text("Delete", color = XS.Danger, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onDelete).padding(vertical = 6.dp))
        }
    }
}
