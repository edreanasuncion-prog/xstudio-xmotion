package com.xstudio.app.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.xstudio.app.core.designsystem.HeroXArtwork
import com.xstudio.app.core.designsystem.XChipFill
import com.xstudio.app.core.designsystem.XGlassBorder
import com.xstudio.app.core.designsystem.XKit
import com.xstudio.app.core.designsystem.XOrange
import com.xstudio.app.core.designsystem.XOrangeBrush
import com.xstudio.app.core.designsystem.XPanelBg
import com.xstudio.app.core.designsystem.XSecondaryBg
import com.xstudio.app.core.designsystem.XStudioLogo
import com.xstudio.app.core.designsystem.XWhite
import com.xstudio.app.core.designsystem.XWhiteMuted
import com.xstudio.app.core.designsystem.xAppear
import com.xstudio.app.core.designsystem.xClickable
import com.xstudio.app.data.local.MotionProjectEntity
import com.xstudio.app.data.local.XStudioDatabase
import com.xstudio.app.data.model.SocialPost
import com.xstudio.app.data.model.UserProfile
import com.xstudio.app.network.SocialApi
import com.xstudio.app.xmotion.data.MotionProjectRepository
import com.xstudio.app.xsocial.CenterSpinner
import com.xstudio.app.xsocial.Cursor
import com.xstudio.app.xsocial.Page
import com.xstudio.app.xsocial.PostThumb
import com.xstudio.app.xsocial.SocialFormat
import com.xstudio.app.xsocial.XAvatar
import com.xstudio.app.xsocial.XEmpty
import com.xstudio.app.xsocial.XError
import com.xstudio.app.xsocial.loadPosts
import com.xstudio.app.xsocial.rememberPaged
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class HomeTab(val label: String) {
    Following("Following"),
    ForYou("For You"),
    Photos("Photos"),
    Videos("Videos")
}

private data class HomeCur(val off: Int, val ts: String?, val id: String?)

private const val HOME_PAGE = 20

private suspend fun loadHomePage(tab: HomeTab, cur: HomeCur?): Page<SocialPost, HomeCur> {
    val c = cur ?: HomeCur(0, null, null)
    if (tab == HomeTab.Following) {
        val ts = c.ts
        val id = c.id
        val page = loadPosts("following", null, if (ts != null && id != null) Cursor(ts, id) else null, HOME_PAGE)
        val next = page.next?.let { HomeCur(0, it.ts, it.id) }
        return Page(page.items.filter { !it.removed && it.media.isNotEmpty() }, next)
    }

    val rows: List<SocialPost> = try {
        SocialApi.rpcList<SocialPost>("social_explore_media", SocialApi.args("p_topic" to null, "p_offset" to c.off, "p_limit" to HOME_PAGE))
    } catch (e: SocialApi.SocialException) {
        if (e.code != "not_setup") throw e
        val ts = c.ts
        val id = c.id
        val page = loadPosts("explore", null, if (ts != null && id != null) Cursor(ts, id) else null, HOME_PAGE)
        return Page(filterForTab(tab, page.items), page.next?.let { HomeCur(0, it.ts, it.id) })
    }
    val next: HomeCur? = if (rows.size < HOME_PAGE) null else HomeCur(c.off + rows.size, null, null)
    return Page(filterForTab(tab, rows), next)
}

private fun filterForTab(tab: HomeTab, rows: List<SocialPost>): List<SocialPost> =
    rows.filter { !it.removed && it.media.isNotEmpty() }.filter {
        when (tab) {
            HomeTab.Photos -> it.media.any { m -> m.kind == "image" }
            HomeTab.Videos -> it.media.any { m -> m.kind == "video" }
            else -> true
        }
    }

@Composable
fun XHomeScreen(
    userProfile: UserProfile? = null,
    onOpenTool: (XToolItem) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenNotifications: () -> Unit = {},
    onOpenProfile: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onOpenMotionProject: (String?) -> Unit = {},
    onOpenPost: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember(context) { MotionProjectRepository(context) }
    val db = remember(context) { XStudioDatabase.getInstance(context) }
    val recentProjects by repo.observeRecentProjects(8).collectAsState(initial = emptyList())
    val recentExports by db.historyDao().observeAllHistory().collectAsState(initial = emptyList())

    var renameTarget by remember { mutableStateOf<MotionProjectEntity?>(null) }
    var renameText by remember { mutableStateOf("") }

    var tabIndex by rememberSaveable { mutableIntStateOf(1) }
    val tabs = HomeTab.entries
    val tab = tabs[tabIndex]
    val feed = rememberPaged<SocialPost, HomeCur>("home:${tab.name}") { cur -> loadHomePage(tab, cur) }
    val posts = feed.items.distinctBy { it.id }

    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(2),
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 130.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalItemSpacing = 14.dp
    ) {
        // ---- A. HEADER ---------------------------------------------------------------------------
        item(span = StaggeredGridItemSpan.FullLine, key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                XStudioLogo(iconSize = 30.dp, showWordmark = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    HeaderIconCircle(Icons.Default.Search, "Search", onOpenSearch)
                    HeaderIconCircle(Icons.Default.Notifications, "Notifications", onOpenNotifications)
                    HeaderIconCircle(Icons.Default.Settings, "Settings", onOpenProfile)
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .xClickable(onClick = onOpenProfile)
                            .clip(CircleShape)
                            .background(XPanelBg)
                            .border(1.dp, XOrange.copy(alpha = 0.6f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!userProfile?.avatarUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = userProfile?.avatarUrl,
                                contentDescription = "Profile",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(Icons.Default.Person, contentDescription = "Profile", tint = XWhite, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }

        // ---- B. HERO SECTION ---------------------------------------------------------------------
        item(span = StaggeredGridItemSpan.FullLine, key = "hero") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .xAppear(40)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF141210), XSecondaryBg)))
                    .border(1.dp, XGlassBorder, RoundedCornerShape(26.dp))
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1.25f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (!userProfile?.username.isNullOrBlank()) "Welcome back, @${userProfile?.username}" else "X STUDIO CREATIVE SUITE",
                            color = XOrange,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.8.sp
                        )
                        Text(
                            text = "Edit, animate & enhance on device.",
                            color = XWhite,
                            fontSize = 21.sp,
                            lineHeight = 25.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Multi-layer motion graphics, 200+ effects, GPU video tools & AI guidance.",
                            color = XWhiteMuted,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                    Box(modifier = Modifier.width(108.dp).height(108.dp), contentAlignment = Alignment.Center) {
                        HeroXArtwork(modifier = Modifier.size(108.dp))
                    }
                }
            }
        }

        // ---- C. QUICK ACCESS (Photo Enhancer, Video Enhancer, Ask X, X Motion) -------------------
        item(span = StaggeredGridItemSpan.FullLine, key = "quick_access") {
            val photoTool = AllXStudioTools.first { it.id == "enhance" }
            val videoTool = AllXStudioTools.first { it.id == "video" }
            val askTool = AllXStudioTools.first { it.id == "askx" }
            val motionTool = AllXStudioTools.first { it.id == "xmotion" }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    QuickAccessCard("Photo Enhancer", "Upscale & sharpen", Icons.Default.AutoAwesome, highlight = false, modifier = Modifier.weight(1f)) { onOpenTool(photoTool) }
                    QuickAccessCard("Video Enhancer", "GPU scale & FPS", Icons.Default.Videocam, highlight = false, modifier = Modifier.weight(1f)) { onOpenTool(videoTool) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    QuickAccessCard("Ask X", "AI workflow helper", Icons.Default.ChatBubble, highlight = false, modifier = Modifier.weight(1f)) { onOpenTool(askTool) }
                    QuickAccessCard("X Motion", "Multi-layer editor", Icons.Default.Animation, highlight = true, modifier = Modifier.weight(1f)) { onOpenTool(motionTool) }
                }
            }
        }

        // ---- D. CREATIVE PROJECTS (Live Room X Motion Projects) ----------------------------------
        item(span = StaggeredGridItemSpan.FullLine, key = "creative_projects") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Creative Projects", color = XWhite, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "+ New Project",
                        color = XOrange,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { onOpenMotionProject(null) }
                    )
                }
                if (recentProjects.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(XSecondaryBg)
                            .border(1.dp, XGlassBorder, RoundedCornerShape(20.dp))
                            .clickable { onOpenMotionProject(null) }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(XOrangeBrush),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = XWhite, modifier = Modifier.size(26.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Start your first X Motion project", color = XWhite, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("Create multi-layer videos, keyframed animations & 200+ effects.", color = XWhiteMuted, fontSize = 12.sp)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        recentProjects.forEach { proj ->
                            HomeProjectCard(
                                proj = proj,
                                onContinue = { onOpenMotionProject(proj.id) },
                                onRename = { renameTarget = proj; renameText = proj.name },
                                onDuplicate = { scope.launch { repo.duplicate(proj.id) } },
                                onDelete = { scope.launch { repo.delete(proj.id) } }
                            )
                        }
                    }
                }
            }
        }

        // ---- E. RECOMMENDED TOOLS + RECENT EXPORTS -----------------------------------------------
        item(span = StaggeredGridItemSpan.FullLine, key = "tools_and_exports") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FeatureStrip(onOpenTool)

                if (recentExports.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Recent Exports", color = XWhite, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                        Text("View all", color = XOrange, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onOpenHistory() })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        recentExports.take(6).forEach { exp ->
                            Row(
                                modifier = Modifier
                                    .width(196.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(XSecondaryBg)
                                    .border(1.dp, XGlassBorder, RoundedCornerShape(16.dp))
                                    .clickable { onOpenHistory() }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AsyncImage(
                                    model = File(exp.enhancedFilePath),
                                    contentDescription = exp.resolutionLabel,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(XPanelBg)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(exp.mediaType, color = XOrange, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                    Text(exp.resolutionLabel, color = XWhite, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }

        // ---- COMMUNITY FEED TABS (Preserved X Social Integration) --------------------------------
        item(span = StaggeredGridItemSpan.FullLine, key = "tabs") {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(26.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEachIndexed { i, t ->
                    val on = i == tabIndex
                    Column(
                        modifier = Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { tabIndex = i },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = t.label,
                            color = if (on) Color.White else Color(0xFF8E8E8E),
                            fontSize = 17.sp,
                            fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1
                        )
                        Spacer(Modifier.height(5.dp))
                        Box(
                            Modifier
                                .width(26.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(if (on) XOrange else Color.Transparent)
                        )
                    }
                }
            }
        }

        // ---- STAGGERED SOCIAL FEED ---------------------------------------------------------------
        when {
            feed.error != null && posts.isEmpty() -> item(span = StaggeredGridItemSpan.FullLine, key = "err") {
                XError(feed.error.orEmpty(), feed::retry)
            }
            feed.loading -> item(span = StaggeredGridItemSpan.FullLine, key = "loading") {
                Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) { CenterSpinner() }
            }
            posts.isEmpty() -> item(span = StaggeredGridItemSpan.FullLine, key = "empty") {
                if (tab == HomeTab.Following) {
                    XEmpty("Nothing here yet", "Follow people in X Social and their posts will show up here.")
                } else {
                    XEmpty("Nothing to show yet", "Photos and videos from public accounts will appear here.")
                }
            }
            else -> {
                items(posts, key = { it.id }) { post ->
                    HomePostCard(post) { onOpenPost(post.id) }
                }
                if (!feed.done && feed.error == null) {
                    item(span = StaggeredGridItemSpan.FullLine, key = "more") {
                        LaunchedEffect(feed.items.size) { feed.loadMore() }
                        Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) { CenterSpinner() }
                    }
                }
            }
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
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = XWhite, unfocusedTextColor = XWhite, focusedBorderColor = XOrange)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val id = target.id; val next = renameText
                    renameTarget = null
                    scope.launch { repo.rename(id, next) }
                }) { Text("Save", color = XOrange, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel", color = XWhiteMuted) }
            }
        )
    }
}

@Composable
private fun HeaderIconCircle(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .xClickable(onClick = onClick)
            .clip(CircleShape)
            .background(XPanelBg),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = XWhite, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun QuickAccessCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    highlight: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .height(74.dp)
            .xClickable(onClick = onClick)
            .clip(RoundedCornerShape(20.dp))
            .background(if (highlight) XOrangeBrush else androidx.compose.ui.graphics.SolidColor(XPanelBg))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, contentDescription = null, tint = if (highlight) XWhite else XOrange, modifier = Modifier.size(24.dp))
        Column {
            Text(title, color = XWhite, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            Text(subtitle, color = if (highlight) Color(0xE6FFFFFF) else XWhiteMuted, fontSize = 11.sp, maxLines = 1)
        }
    }
}

@Composable
private fun HomeProjectCard(
    proj: MotionProjectEntity,
    onContinue: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    val dateLabel = remember(proj.updatedAtEpochMs) {
        SimpleDateFormat("MMM d · HH:mm", Locale.getDefault()).format(Date(proj.updatedAtEpochMs))
    }
    Column(
        modifier = Modifier
            .width(210.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(XSecondaryBg)
            .border(1.dp, XGlassBorder, RoundedCornerShape(20.dp))
            .clickable { onContinue() }
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .clip(RoundedCornerShape(14.dp))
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
                Icon(Icons.Default.Movie, contentDescription = null, tint = XOrange, modifier = Modifier.size(28.dp))
            }
            Text(
                "${proj.width}×${proj.height}",
                color = XWhite,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xAA000000)).padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(proj.name, color = XWhite, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${proj.projectType.replace('_', ' ')} · $dateLabel", color = XWhiteMuted, fontSize = 10.sp, maxLines = 1)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Continue", color = XOrange, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
            Row {
                IconButton(onClick = onRename, modifier = Modifier.size(26.dp)) {
                    Icon(Icons.Default.Edit, "Rename", tint = XWhiteMuted, modifier = Modifier.size(14.dp))
                }
                IconButton(onClick = onDuplicate, modifier = Modifier.size(26.dp)) {
                    Icon(Icons.Default.ContentCopy, "Duplicate", tint = XWhiteMuted, modifier = Modifier.size(14.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(26.dp)) {
                    Icon(Icons.Default.Delete, "Delete", tint = XKit.Danger, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

@Composable
private fun FeatureStrip(onOpenTool: (XToolItem) -> Unit) {
    val others = AllXStudioTools.filter { it.id !in setOf("enhance", "video", "askx", "xmotion") }
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        others.forEachIndexed { i, tool ->
            Column(
                modifier = Modifier
                    .xAppear(80 + i * 30)
                    .width(92.dp)
                    .height(92.dp)
                    .xClickable { onOpenTool(tool) }
                    .clip(RoundedCornerShape(22.dp))
                    .background(XChipFill)
                    .alpha(if (tool.soon) 0.52f else 1f)
                    .padding(horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(tool.icon, contentDescription = null, tint = Color(0xFFF2F2F2), modifier = Modifier.size(26.dp))
                Spacer(Modifier.height(8.dp))
                Text(
                    text = tool.short,
                    color = Color(0xFFEDEDED),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun HomePostCard(post: SocialPost, onClick: () -> Unit) {
    val media = post.media.firstOrNull { it.kind == "image" } ?: post.media.first()
    val w = media.w ?: 0
    val h = media.h ?: 0
    val ratio = if (w > 0 && h > 0) (w.toFloat() / h.toFloat()).coerceIn(0.66f, 1.3f) else 0.78f
    val isVideo = media.kind == "video"

    Column(
        modifier = Modifier.fillMaxWidth().xClickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .clip(RoundedCornerShape(26.dp))
                .background(XChipFill)
        ) {
            PostThumb(media, Modifier.fillMaxSize())
            if (isVideo) {
                Box(
                    modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).size(28.dp).clip(CircleShape).background(Color(0x66000000)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Video", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            } else if (post.media.size > 1) {
                Text(
                    text = "${post.media.size}",
                    color = Color(0xE6FFFFFF),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .clip(CircleShape)
                        .background(Color(0x66000000))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        val caption = post.caption.trim()
        if (caption.isNotEmpty()) {
            Text(
                text = caption,
                color = Color.White,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            XAvatar(post.author, 22.dp)
            Text(
                text = post.author.displayName.ifBlank { post.author.username },
                color = XWhiteMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(Icons.Default.FavoriteBorder, contentDescription = null, tint = XWhiteMuted, modifier = Modifier.size(15.dp))
            Text(SocialFormat.fmtCount(post.likeCount), color = XWhiteMuted, fontSize = 12.sp)
        }
    }
}
