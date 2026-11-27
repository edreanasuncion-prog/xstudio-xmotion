package com.xstudio.app.xsocial

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.video.VideoFrameDecoder
import com.xstudio.app.data.model.SocialAuthor
import com.xstudio.app.data.model.SocialMediaItem
import com.xstudio.app.data.model.SocialPost
import com.xstudio.app.network.SocialApi
import kotlinx.coroutines.delay

private const val SIZE = 24

private data class ExploreCur(val off: Int, val ts: String?, val id: String?)

/** Thumbnail of a post: stored thumb, else the image itself, else the first frame of the video. */
@Composable
fun PostThumb(m: SocialMediaItem, modifier: Modifier = Modifier) {
    val thumb = m.thumb?.takeIf { it.isNotBlank() } ?: if (m.kind == "image") m.path else null
    if (thumb != null) {
        SignedImage(thumb, modifier)
        return
    }
    val ctx = LocalContext.current
    var url by remember(m.path) { mutableStateOf<String?>(null) }
    LaunchedEffect(m.path) { url = SocialApi.signedUrl(SocialApi.B_MEDIA, m.path) }
    Box(modifier.background(Color(0x14FFFFFF))) {
        val u = url
        if (u != null) AsyncImage(
            model = ImageRequest.Builder(ctx).data(u).decoderFactory(VideoFrameDecoder.Factory())
                .memoryCacheKey("frame/${m.path}").diskCacheKey("frame/${m.path}").build(),
            contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
fun ExploreScreen() {
    val s = LocalSession.current
    var text by remember { mutableStateOf("") }
    var term by remember { mutableStateOf("") }
    var users by remember { mutableStateOf<List<SocialAuthor>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var topic by remember { mutableStateOf<String?>(null) }
    val topics = remember { mutableStateListOf<String>() }
    var ranked by remember { mutableStateOf(true) }

    val q = rememberPaged<SocialPost, ExploreCur>("explore:${topic.orEmpty()}") { cur ->
        val c = cur ?: ExploreCur(0, null, null)
        var out: Page<SocialPost, ExploreCur>? = null
        if (ranked) {
            try {
                val rows: List<SocialPost> = SocialApi.rpcList("social_explore_media", SocialApi.args("p_topic" to topic, "p_offset" to c.off, "p_limit" to SIZE))
                out = Page(rows, if (rows.size < SIZE) null else ExploreCur(c.off + rows.size, null, null))
            } catch (e: SocialApi.SocialException) {
                if (e.code != "not_setup") throw e
                ranked = false
            }
        }
        out ?: run {
            val rows: List<SocialPost> = SocialApi.rpcList("social_feed", SocialApi.args("p_mode" to "explore", "p_before_ts" to c.ts, "p_before_id" to c.id, "p_limit" to SIZE))
            val last = rows.lastOrNull()
            val tag = topic?.let { "#" + it.lowercase() } ?: ""
            Page(rows.filter { it.media.isNotEmpty() && (tag.isEmpty() || it.caption.lowercase().contains(tag)) },
                if (rows.size < SIZE || last == null) null else ExploreCur(0, last.createdAt, last.id))
        }
    }
    val unique = q.items.distinctBy { it.id }

    LaunchedEffect(Unit) {
        runCatching { val t: List<String> = SocialApi.rpcList("social_explore_topics", SocialApi.args("p_limit" to 12)); topics.clear(); topics.addAll(t) }
    }
    LaunchedEffect(text) { delay(300); term = text.trim().removePrefix("@") }
    LaunchedEffect(term) {
        if (term.isEmpty()) { users = null; err = null; return@LaunchedEffect }
        err = null
        try { users = SocialApi.rpcList("social_search_users", SocialApi.args("p_q" to term, "p_limit" to 20)) }
        catch (e: Exception) { err = e.message ?: "Search failed" }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.weight(1f).height(48.dp).xsCard(99.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.Search, null, tint = Color.White, modifier = Modifier.size(22.dp))
                XTextField(text, { text = it }, "Search people", Modifier.weight(1f))
            }
            Icon(Icons.Outlined.BookmarkBorder, "Saved posts", tint = Color.White, modifier = Modifier.size(46.dp).clip(CircleShape).clickable { s.navigate(XRoute.Saved) }.padding(10.dp))
        }
        if (term.isNotEmpty()) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 120.dp)) {
                val u = users
                when {
                    err != null -> item { XError(err.orEmpty()) }
                    u == null -> item { CenterSpinner() }
                    u.isEmpty() -> item { XEmpty("No one found for “$term”", "Check the spelling, or try part of the username.") }
                    else -> items(u, key = { it.id }) { a -> UserLine(a, Modifier.fillMaxWidth().xsCard(24.dp).padding(horizontal = 14.dp, vertical = 11.dp), size = 44.dp) }
                }
            }
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Chip("For you", topic == null) { topic = null } }
                items(topics.toList()) { t -> Chip("#$t", topic == t) { topic = t } }
            }
            when {
                q.error != null && unique.isEmpty() -> XError(q.error.orEmpty(), q::retry)
                q.loading -> CenterSpinner()
                unique.isEmpty() -> XEmpty("Nothing to explore yet", if (topic != null) "No photos or videos with #$topic yet." else "Photos and videos from public accounts will show up here.")
                else -> LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp), contentPadding = PaddingValues(bottom = 120.dp)) {
                    items(unique, key = { it.id }) { p ->
                        val m = p.media.firstOrNull { it.kind == "video" } ?: p.media.firstOrNull()
                        if (m != null) Box(Modifier.aspectRatio(3f / 4f).clip(RoundedCornerShape(6.dp)).clickable { s.navigate(XRoute.Post(p.id, recordView = true)) }) {
                            PostThumb(m, Modifier.fillMaxSize())
                            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.62f to Color.Transparent, 1f to Color(0x8C000000))))
                            if (m.kind == "video") Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp))
                            else if (p.media.size > 1) Icon(Icons.Outlined.Collections, null, tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp))
                            Row(Modifier.align(Alignment.BottomStart).padding(6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                val v = p.views
                                Icon(if (v != null) Icons.Filled.Visibility else Icons.Filled.Favorite, null, tint = Color.White, modifier = Modifier.size(14.dp))
                                Text(SocialFormat.fmtCount(v ?: p.likeCount), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                    if (!q.done && q.error == null) item(span = { GridItemSpan(maxLineSpan) }, key = "more") {
                        LaunchedEffect(q.items.size) { q.loadMore() }
                        CenterSpinner()
                    }
                }
            }
        }
    }
}

@Composable
private fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(if (on) Color(0x33FFFFFF) else Color(0x14FFFFFF))
            .border(1.dp, if (on) Color(0x73FFFFFF) else XS.Line, RoundedCornerShape(99.dp)).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 9.dp))
}
