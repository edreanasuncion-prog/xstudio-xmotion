package com.xstudio.app.xsocial

import com.xstudio.app.picker.PickKind
import com.xstudio.app.picker.rememberXPicker
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xstudio.app.data.model.SocialPost
import com.xstudio.app.network.SocialApi
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

@Composable
fun MeScreen() {
    val s = LocalSession.current
    val name = s.me.author?.username ?: s.me.profile?.username
    if (name == null) XEmpty("Profile unavailable", "Your X Social profile is still being created. Try again in a moment.") else ProfileScreen(name)
}

@Composable
fun ProfileScreen(username: String) {
    var pv by remember(username) { mutableStateOf<ProfileView?>(null) }
    var state by remember(username) { mutableStateOf("loading") }
    var err by remember(username) { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(username, tick) {
        try { pv = SocialApi.rpcOrNull<ProfileView>("social_profile_get", SocialApi.args("p_username" to username)); state = if (pv == null || pv?.unavailable == true) "missing" else "ready" }
        catch (e: Exception) { err = e.message ?: "Could not load this profile."; state = "error" }
    }
    when (state) {
        "loading" -> CenterSpinner()
        "error" -> XError(err) { state = "loading"; tick++ }
        "missing" -> XEmpty("Profile not found", "@$username does not exist, or you cannot view it.", Icons.Outlined.PersonOff)
        else -> ProfileBody(pv!!, onReload = { tick++ })
    }
}

@Composable
private fun Stat(n: Int, label: String, onClick: (() -> Unit)?) {
    Column(Modifier.clip(RoundedCornerShape(12.dp)).let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(horizontal = 10.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(SocialFormat.fmtCount(n), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Text(label, color = XS.Dim, fontSize = 14.sp)
    }
}

@Composable
private fun ProfileBody(pv: ProfileView, onReload: () -> Unit) {
    val s = LocalSession.current
    val toast = LocalToast.current
    val confirm = LocalConfirm.current
    val scope = rememberCoroutineScope()
    var tab by remember(pv.author.id) { mutableStateOf("media") }
    var status by remember(pv.author.id, pv.followStatus) { mutableStateOf(pv.followStatus) }
    var followers by remember(pv.author.id, pv.followers) { mutableIntStateOf(pv.followers) }
    var busy by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf(false) }
    var list by remember { mutableStateOf<String?>(null) }
    val uid = pv.author.id
    val q = rememberPaged<SocialPost, Cursor>("uposts:$uid:${pv.canView}") { cur ->
        if (!pv.canView) Page(emptyList(), null) else loadPosts("user", uid, cur, 12)
    }
    val media = q.items.filter { it.media.isNotEmpty() }
    val texts = q.items.filter { it.media.isEmpty() && it.caption.isNotBlank() }

    fun follow() {
        if (busy) return
        val doUnfollow = {
            busy = true
            scope.launch {
                try { SocialApi.unfollowUser(s.meId, uid); if (status == "accepted") followers = (followers - 1).coerceAtLeast(0); status = null }
                catch (e: Exception) { toast.show(e.message ?: "Failed", true) } finally { busy = false }
            }
        }
        if (status == "accepted") confirm.ask("Unfollow @${pv.author.username}?", null, "Unfollow", true) { doUnfollow() }
        else if (status == "pending") doUnfollow()
        else {
            busy = true
            scope.launch {
                try { val r = SocialApi.followUser(uid); status = r; if (r == "accepted") followers++; toast.show(if (r == "pending") "Request sent" else "Following @${pv.author.username}") }
                catch (e: Exception) { toast.show(e.message ?: "Failed", true) } finally { busy = false }
            }
        }
    }

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 120.dp)) {
        item {
            Column(Modifier.fillMaxWidth().xsCard(28.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    XAvatar(pv.author, 84.dp)
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceEvenly) {
                        Stat(pv.posts, "posts", null)
                        Stat(followers, "followers", if (pv.canView) ({ list = "followers" }) else null)
                        Stat(pv.following, "following", if (pv.canView) ({ list = "following" }) else null)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("@${pv.author.username}", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                    RankBadge(pv.author, 20.dp)
                    if (pv.author.isPrivate) Icon(Icons.Outlined.Lock, "Private account", tint = XS.Dim, modifier = Modifier.size(16.dp))
                }
                if (pv.author.displayName.isNotBlank()) Text(pv.author.displayName, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                if (pv.bio.isNotBlank()) Text(pv.bio, color = Color.White, fontSize = 15.sp, lineHeight = 21.sp)
                Text("Joined " + SocialFormat.monthYear(pv.createdAt), color = XS.Dim, fontSize = 15.sp)
                if (pv.followsMe && !pv.isMe) Text("Follows you", color = XS.Dim, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                    if (pv.isMe) {
                        XButton("Edit profile", { s.navigate(XRoute.Settings) }, Modifier.weight(1f), icon = Icons.Outlined.Settings)
                        XButton("Saved", { s.navigate(XRoute.Saved) }, Modifier.weight(1f), icon = Icons.Outlined.BookmarkBorder)
                    } else {
                        XButton(when (status) { "accepted" -> "Following"; "pending" -> "Requested"; else -> "Follow" }, { follow() }, Modifier.weight(1f), primary = status == null, loading = busy, enabled = !pv.blockedByMe)
                        if (!pv.blockedByMe && pv.dmPolicy == "everyone") XButton("Message", {
                            scope.launch {
                                try { s.navigate(XRoute.Chat(SocialApi.rpcString("social_start_conversation", SocialApi.args("p_target" to uid)))) }
                                catch (e: Exception) { toast.show(e.message ?: "Could not start chat", true) }
                            }
                        }, Modifier.weight(1f), icon = Icons.Outlined.ChatBubbleOutline)
                        Icon(Icons.Filled.MoreHoriz, "More", tint = Color.White, modifier = Modifier.size(44.dp).clip(CircleShape).border(1.dp, Color(0x40FFFFFF), CircleShape).clickable { menu = true }.padding(10.dp))
                    }
                }
            }
        }
        if (pv.blockedByMe) item { XEmpty("You blocked @${pv.author.username}", "Unblock them to see their posts.", Icons.Outlined.Block) }
        else if (!pv.canView) item { XEmpty("This account is private", "Follow @${pv.author.username} to see their posts.", Icons.Outlined.Lock) }
        else {
            item {
                Row(Modifier.fillMaxWidth().xsCard(99.dp).padding(4.dp)) {
                    listOf("media" to "Photos/Videos", "text" to "Text Posts").forEach { (k, label) ->
                        Row(Modifier.weight(1f).heightIn(min = 42.dp).clip(RoundedCornerShape(99.dp)).background(if (tab == k) Color(0x4DFFFFFF) else Color.Transparent).border(1.dp, if (tab == k) Color(0x59FFFFFF) else Color.Transparent, RoundedCornerShape(99.dp)).clickable { tab = k },
                            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (k == "media") Icons.Outlined.PhotoLibrary else Icons.Filled.TextFields, null, tint = if (tab == k) Color.White else XS.Dim, modifier = Modifier.size(18.dp))
                            Text("  $label", color = if (tab == k) Color.White else XS.Dim, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                        }
                    }
                }
            }
            when {
                q.error != null && q.items.isEmpty() -> item { XError(q.error.orEmpty(), q::retry) }
                q.loading -> item { CenterSpinner() }
                tab == "media" -> {
                    if (media.isEmpty()) item { XEmpty("No photos or videos yet") }
                    else items(media.chunked(3), key = { it.first().id }) { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            row.forEach { p ->
                                val m = p.media.first()
                                Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(8.dp)).clickable { s.navigate(XRoute.Post(p.id)) }) {
                                    PostThumb(m, Modifier.fillMaxSize())
                                    if (m.kind == "video") Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(18.dp))
                                    else if (p.media.size > 1) Icon(Icons.Outlined.Collections, null, tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(16.dp))
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                else -> {
                    if (texts.isEmpty()) item { XEmpty("No text posts yet") }
                    else items(texts, key = { it.id }) { p ->
                        Column(Modifier.fillMaxWidth().xsCard(24.dp).clickable { s.navigate(XRoute.Post(p.id)) }.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(p.caption, color = Color.White, fontSize = 18.sp, lineHeight = 24.sp, maxLines = 4)
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(SocialFormat.timeAgo(p.createdAt), color = XS.Dim, fontSize = 15.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Outlined.FavoriteBorder, null, tint = XS.Dim, modifier = Modifier.size(17.dp)); Text("${p.likeCount}", color = XS.Dim, fontSize = 15.sp) }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Outlined.ChatBubbleOutline, null, tint = XS.Dim, modifier = Modifier.size(17.dp)); Text("${p.commentCount}", color = XS.Dim, fontSize = 15.sp) }
                            }
                        }
                    }
                }
            }
            pagedFooter(q)
        }
    }

    if (menu) XSheet("@${pv.author.username}", { menu = false }) {
        MenuRow(Icons.Outlined.Flag, "Report account") { menu = false; report = true }
        if (pv.followsMe) MenuRow(Icons.Outlined.PersonOff, "Remove follower") {
            menu = false
            confirm.ask("Remove @${pv.author.username} as a follower?", null, "Remove", true) {
                scope.launch { try { SocialApi.removeFollower(s.meId, uid); toast.show("Follower removed"); onReload() } catch (e: Exception) { toast.show(e.message ?: "Failed", true) } }
            }
        }
        if (pv.blockedByMe) MenuRow(Icons.Outlined.Block, "Unblock") { menu = false; scope.launch { try { SocialApi.unblockUser(s.meId, uid); toast.show("Unblocked"); onReload() } catch (e: Exception) { toast.show(e.message ?: "Failed", true) } } }
        else MenuRow(Icons.Outlined.Block, "Block", danger = true) {
            menu = false
            confirm.ask("Block @${pv.author.username}?", "You will no longer see each other's posts or message each other.", "Block", true) {
                scope.launch { try { SocialApi.blockUser(uid); toast.show("Blocked"); onReload() } catch (e: Exception) { toast.show(e.message ?: "Failed", true) } }
            }
        }
    }
    if (report) ReportSheet("user", uid) { report = false }
    list?.let { kind -> FollowListSheet(uid, kind) { list = null } }
}

@Composable
private fun FollowListSheet(userId: String, kind: String, onClose: () -> Unit) {
    val session = LocalSession.current
    val q = rememberPaged<UserWithTime, String>("fl:$userId:$kind") { cur ->
        val rows: List<UserWithTime> = SocialApi.rpcList("social_follow_list", SocialApi.args("p_user" to userId, "p_kind" to kind, "p_before_ts" to cur, "p_limit" to 30))
        Page(rows, if (rows.size < 30) null else rows.last().createdAt)
    }
    XSheet(if (kind == "followers") "Followers" else "Following", onClose) {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                q.error != null && q.items.isEmpty() -> XError(q.error.orEmpty(), q::retry)
                q.loading -> CenterSpinner()
                q.items.isEmpty() -> XEmpty(if (kind == "followers") "No followers yet" else "Not following anyone yet")
                else -> {
                    q.items.forEach { r -> UserLine(r.user, Modifier.fillMaxWidth().padding(vertical = 3.dp), size = 42.dp, onOpen = { onClose(); session.navigate(XRoute.Profile(r.user.username)) }) }
                    if (!q.done) XButton("Load more", { q.loadMore() }, Modifier.fillMaxWidth(), loading = q.more, height = 40.dp)
                }
            }
        }
    }
}

@Composable
fun SavedScreen() {
    val q = rememberPaged<SocialPost, Cursor>("saved") { cur -> loadPosts("saved", null, cur, 8) }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 120.dp)) {
        item { PageHead("Saved") }
        postList(q, "Nothing saved yet", "Tap the bookmark on a post to keep it here.")
    }
}

// ------------------------------------------------------------------------- settings / edit profile

@Composable
fun SettingsScreen() {
    val s = LocalSession.current
    val toast = LocalToast.current
    val confirm = LocalConfirm.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val p = s.me.profile
    if (p == null) { XEmpty("Settings unavailable", "Your profile is still being created."); return }
    var username by remember(p.username) { mutableStateOf(p.username) }
    var display by remember(p.displayName) { mutableStateOf(p.displayName) }
    var bio by remember(p.bio) { mutableStateOf(p.bio) }
    var priv by remember(p.isPrivate) { mutableStateOf(p.isPrivate) }
    var dm by remember(p.dmPolicy) { mutableStateOf(p.dmPolicy) }
    var saving by remember { mutableStateOf(false) }
    var avBusy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var blocked by remember { mutableStateOf<List<UserWithTime>?>(null) }
    LaunchedEffect(Unit) { blocked = runCatching { SocialApi.rpcList<UserWithTime>("social_blocked_list") }.getOrNull() }

    val uname = username.trim().lowercase()
    val dirty = uname != p.username || display.trim() != p.displayName || bio.trim() != p.bio || priv != p.isPrivate || dm != p.dmPolicy

    val picker = rememberXPicker { uris ->
        val uri = uris.firstOrNull() ?: return@rememberXPicker
        avBusy = true
        scope.launch {
            val old = p.avatarPath
            var path = ""
            try {
                val mime = MediaPrep.mimeOf(ctx, uri)
                if (mime !in setOf("image/jpeg", "image/png", "image/webp")) throw IllegalArgumentException("Choose a JPEG, PNG or WebP photo.")
                if (MediaPrep.sizeOf(ctx, uri) > MediaPrep.MAX_IMAGE_SOURCE) throw IllegalArgumentException("That photo is larger than ${MediaPrep.fmtBytes(MediaPrep.MAX_IMAGE_SOURCE)}.")
                val sh = MediaPrep.shrinkImage(ctx, uri, 512, 85)
                path = "avatars/${s.meId}/${System.currentTimeMillis()}.${sh.ext}"
                SocialApi.uploadFile(SocialApi.B_PUBLIC, path, SocialApi.UploadBody.ofBytes(sh.bytes, sh.mime))
                SocialApi.updateProfile(s.meId, buildJsonObject { put("avatar_path", JsonPrimitive(path)) })
                if (!old.isNullOrBlank()) SocialApi.removeFiles(SocialApi.B_PUBLIC, listOf(old))
                s.refreshMe(); toast.show("Photo updated")
            } catch (e: Exception) {
                if (path.isNotEmpty()) SocialApi.removeFiles(SocialApi.B_PUBLIC, listOf(path))
                toast.show(e.message ?: "Could not update photo", true)
            } finally { avBusy = false }
        }
    }

    fun save() {
        err = null
        if (!SocialFormat.isValidProfileUsername(uname)) { err = "Usernames are 3 to 24 characters: letters, numbers, underscores and dots."; return }
        val patch = buildJsonObject {
            if (uname != p.username) put("username", JsonPrimitive(uname))
            if (display.trim() != p.displayName) put("display_name", JsonPrimitive(display.trim()))
            if (bio.trim() != p.bio) put("bio", JsonPrimitive(bio.trim()))
            if (priv != p.isPrivate) put("is_private", JsonPrimitive(priv))
            if (dm != p.dmPolicy) put("dm_policy", JsonPrimitive(dm))
        }
        saving = true
        scope.launch {
            try { SocialApi.updateProfile(s.meId, patch); s.refreshMe(); toast.show("Saved") }
            catch (e: Exception) { err = e.message ?: "Could not save" } finally { saving = false }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHead("Settings")
        Column(Modifier.fillMaxWidth().xsCard(28.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                XAvatar(p.username, p.avatarPath, 72.dp)
                XButton("Change photo", { picker.open(PickKind.IMAGES, 1) }, loading = avBusy, height = 40.dp)
                if (!p.avatarPath.isNullOrBlank()) XButton("Remove", {
                    confirm.ask("Remove your photo?", null, "Remove", true) {
                        avBusy = true
                        scope.launch {
                            try { SocialApi.updateProfile(s.meId, buildJsonObject { put("avatar_path", JsonNull) }); SocialApi.removeFiles(SocialApi.B_PUBLIC, listOf(p.avatarPath)); s.refreshMe() }
                            catch (e: Exception) { toast.show(e.message ?: "Failed", true) } finally { avBusy = false }
                        }
                    }
                }, height = 40.dp, enabled = !avBusy)
            }
            Field("Username", username, { username = it }, 24)
            Field("Name", display, { display = it }, 50)
            Field("Bio", bio, { bio = it }, 300, multiline = true)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Private account", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp); Text("Only approved followers see your posts.", color = XS.Dim, fontSize = 13.sp) }
                Switch(priv, { priv = it })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Allow messages", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp); Text("Turn off to stop new messages from anyone.", color = XS.Dim, fontSize = 13.sp) }
                Switch(dm == "everyone", { dm = if (it) "everyone" else "nobody" })
            }
            err?.let { XError(it) }
            XButton("Save changes", { save() }, Modifier.fillMaxWidth(), primary = dirty, enabled = dirty, loading = saving, height = 48.dp)
        }
        s.me.staffRole?.let { r ->
            Column(Modifier.fillMaxWidth().xsCard(24.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Staff account", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                Text("Role: $r. Moderation tools appear in post menus.", color = XS.Dim, fontSize = 13.sp)
            }
        }
        val b = blocked
        if (!b.isNullOrEmpty()) Column(Modifier.fillMaxWidth().xsCard(24.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Blocked accounts", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
            b.forEach { r ->
                UserLine(r.user, size = 38.dp) {
                    XButton("Unblock", { scope.launch { try { SocialApi.unblockUser(s.meId, r.user.id); blocked = blocked?.filter { it.user.id != r.user.id }; toast.show("Unblocked") } catch (e: Exception) { toast.show(e.message ?: "Failed", true) } } }, height = 36.dp)
                }
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit, max: Int, multiline: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = XS.Dim, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(if (multiline) 20.dp else 99.dp)).background(Color(0xFF262626)).border(1.dp, XS.Line, RoundedCornerShape(if (multiline) 20.dp else 99.dp)).padding(horizontal = 16.dp, vertical = if (multiline) 10.dp else 0.dp)) {
            XTextField(value, onChange, label, Modifier.fillMaxWidth(), singleLine = !multiline, minHeight = if (multiline) 84.dp else 46.dp, maxLength = max)
        }
        if (multiline) Text("${value.length}/$max", color = XS.Dim, fontSize = 12.sp)
    }
}


/**
 * The X Social profile card, reusable outside X Social (the main Profile tab). Loads the signed-in user's social
 * profile; if that is unavailable it draws [fallback] so the page never ends up empty.
 */
@Composable
fun SocialProfileHeader(
    onOpenSocial: () -> Unit,
    onEditProfile: () -> Unit,
    onBadgeClick: (com.xstudio.app.data.model.UserRole) -> Unit,
    fallback: @Composable () -> Unit
) {
    var pv by remember { mutableStateOf<ProfileView?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        try {
            val acc = SocialApi.rpcOrNull<com.xstudio.app.data.model.SocialAccount>("social_my_account")
            val name = acc?.author?.username ?: acc?.profile?.username
            if (name != null) pv = SocialApi.rpcOrNull<ProfileView>("social_profile_get", SocialApi.args("p_username" to name))
            if (pv == null) failed = true
        } catch (e: Exception) {
            failed = true
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalBadgePopup provides onBadgeClick) {
        val p = pv
        when {
            p != null -> Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp).xsCard(28.dp).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    XAvatar(p.author, 84.dp)
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceEvenly) {
                        Stat(p.posts, "posts", null)
                        Stat(p.followers, "followers", null)
                        Stat(p.following, "following", null)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("@${p.author.username}", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                    RankBadge(p.author, 20.dp)
                    if (p.author.isPrivate) Icon(Icons.Outlined.Lock, "Private account", tint = XS.Dim, modifier = Modifier.size(16.dp))
                }
                if (p.author.displayName.isNotBlank()) Text(p.author.displayName, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                if (p.bio.isNotBlank()) Text(p.bio, color = Color.White, fontSize = 15.sp, lineHeight = 21.sp)
                Text("Joined " + SocialFormat.monthYear(p.createdAt), color = XS.Dim, fontSize = 15.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                    XButton("Edit profile", onEditProfile, Modifier.weight(1f), icon = Icons.Outlined.Settings)
                    XButton("X Social", onOpenSocial, Modifier.weight(1f), icon = Icons.Outlined.ChatBubbleOutline)
                }
            }
            failed -> fallback()
            else -> Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(200.dp).xsCard(28.dp), contentAlignment = Alignment.Center) { XSpinner(26.dp) }
        }
    }
}
