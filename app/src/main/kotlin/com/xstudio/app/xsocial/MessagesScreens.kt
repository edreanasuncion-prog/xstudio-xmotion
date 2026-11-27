@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.xstudio.app.xsocial

import com.xstudio.app.picker.PickKind
import com.xstudio.app.picker.rememberXPicker
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xstudio.app.data.model.DirectMessage
import com.xstudio.app.data.model.SocialConversation
import com.xstudio.app.network.SocialApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
private fun Pip(n: Int) {
    if (n <= 0) return
    Text(if (n > 99) "99+" else "$n", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold,
        modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(XS.Like).padding(horizontal = 6.dp, vertical = 2.dp))
}

// ------------------------------------------------------------------------- inbox

@Composable
fun InboxScreen() {
    val s = LocalSession.current
    var tab by remember { mutableStateOf("chats") }
    var list by remember { mutableStateOf<List<SocialConversation>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(tick) {
        try { list = SocialApi.rpcList("social_conversations_list", SocialApi.args("p_limit" to 60)); err = null }
        catch (e: Exception) { err = e.message ?: "Could not load messages." }
        s.refreshCounts()
    }
    // A new message anywhere refreshes the list shortly (several in a row cost one request).
    LaunchedEffect(Unit) {
        s.events.collect { if (it != SocialApi.RtEvent.NotificationAdded) { delay(400); tick++ } }
    }
    val chats = list.orEmpty().filter { it.status == "accepted" }
    val reqs = list.orEmpty().filter { it.status == "pending" }
    val shown = if (tab == "chats") chats else reqs
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 120.dp)) {
        item { PageHead("Messages") }
        item {
            Row(Modifier.fillMaxWidth().xsCard(99.dp).padding(4.dp)) {
                listOf("chats" to "Chats", "requests" to "Requests").forEach { (k, label) ->
                    Row(Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(99.dp)).background(if (tab == k) Color(0x33FFFFFF) else Color.Transparent)
                        .border(1.dp, if (tab == k) Color(0x4DFFFFFF) else Color.Transparent, RoundedCornerShape(99.dp)).clickable { tab = k },
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Text(label, color = if (tab == k) Color.White else XS.Dim, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                        if (k == "requests" && reqs.isNotEmpty()) { Box(Modifier.size(6.dp)); Pip(reqs.sumOf { it.unread }.takeIf { it > 0 } ?: reqs.size) }
                    }
                }
            }
        }
        when {
            err != null && list == null -> item { XError(err.orEmpty()) { tick++ } }
            list == null -> item { CenterSpinner() }
            shown.isEmpty() -> item {
                if (tab == "chats") XEmpty("No conversations yet", "Open someone’s profile and tap Message to start one.", Icons.Outlined.Inbox) {
                    XButton("Find people", { s.navigate(XRoute.Explore) })
                } else XEmpty("No message requests", "Messages from people you do not follow wait here until you accept them.", Icons.Outlined.Inbox)
            }
            else -> items(shown, key = { it.id }) { c ->
                val unread = c.unread > 0
                Row(Modifier.fillMaxWidth().xsCard(24.dp).clickable { s.navigate(XRoute.Chat(c.id)) }.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                    XAvatar(c.other, 48.dp)
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("@${c.other.username}", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            RankBadge(c.other)
                        }
                        Text(SocialFormat.chatPreview(c.last, s.meId), color = if (unread) Color.White else XS.Dim, fontWeight = if (unread) FontWeight.ExtraBold else FontWeight.Normal, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        c.last?.let { Text(SocialFormat.timeAgo(it.createdAt), color = XS.Dim, fontSize = 14.sp) }
                        Pip(c.unread)
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------------- chat

@Composable
fun ChatScreen(id: String) {
    val s = LocalSession.current
    val toast = LocalToast.current
    val confirm = LocalConfirm.current
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var info by remember(id) { mutableStateOf<ConvInfo?>(null) }
    var state by remember(id) { mutableStateOf("loading") }
    var err by remember(id) { mutableStateOf("") }
    val msgs = remember(id) { mutableStateListOf<ChatMsg>() }
    var older by remember(id) { mutableStateOf(true) }
    var text by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var sel by remember { mutableStateOf<String?>(null) }
    var view by remember { mutableStateOf<String?>(null) }
    var sendingImg by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    // While this chat is open its own messages do not also pop a system notification.
    // Tied to the lifecycle, not just to composition: a chat left open while the app is in the background must NOT
    // swallow new-message notifications.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(id, lifecycleOwner) {
        val bus = com.xstudio.app.push.DeepLinkBus
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> bus.activeChat = id
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> if (bus.activeChat == id) bus.activeChat = null
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) bus.activeChat = id
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (bus.activeChat == id) bus.activeChat = null
        }
    }

    suspend fun loadInfo() { info = SocialApi.rpcOrNull<ConvInfo>("social_conversation_get", SocialApi.args("p_conv" to id)) }
    fun mergeServer(rows: List<DirectMessage>) {
        val real = msgs.filter { !it.pending && !it.failed }.map { it.msg }
        val local = msgs.filter { l -> (l.pending || l.failed) && !(l.pending && rows.any { r -> r.mine && r.body == l.msg.body && r.attachmentPath == l.msg.attachmentPath }) }
        val merged = SocialFormat.mergeMessages(real, rows).map { ChatMsg(it) } + local
        msgs.clear(); msgs.addAll(merged)
    }
    suspend fun loadLatest(): Int {
        val rows: List<DirectMessage> = SocialApi.rpcList("social_messages_page", SocialApi.args("p_conv" to id, "p_before_ts" to null, "p_before_id" to null, "p_limit" to 30))
        mergeServer(rows)
        return rows.size
    }
    suspend fun markRead() { runCatching { SocialApi.rpcRaw("social_mark_read", SocialApi.args("p_conv" to id)); s.refreshCounts() } }

    LaunchedEffect(id) {
        try {
            loadInfo()
            if (info == null) { state = "missing"; return@LaunchedEffect }
            older = loadLatest() >= 30
            state = "ready"
            markRead()
        } catch (e: Exception) { err = e.message ?: "Could not open this chat."; state = "error" }
    }
    // Realtime: new/changed messages refresh this thread at once; after a dropped connection it resyncs.
    LaunchedEffect(id) {
        s.events.collect { ev ->
            if (state == "ready" && ev != SocialApi.RtEvent.NotificationAdded) {
                runCatching { loadLatest(); loadInfo(); markRead() }
            }
        }
    }
    // Safety net: poll while the socket is down, and refresh "Seen" now and then.
    LaunchedEffect(id, state, s.live) {
        var n = 0
        while (state == "ready") {
            delay(if (s.live) 20_000 else 5_000)
            n++
            runCatching { if (!s.live) { loadLatest(); markRead() }; loadInfo() }
        }
    }
    LaunchedEffect(msgs.lastOrNull()?.msg?.id, state) { if (state == "ready" && msgs.isNotEmpty()) listState.scrollToItem(msgs.size + 2) }

    suspend fun deliver(tmp: String, body: String?, attachment: String?) {
        try {
            val (rid, created) = SocialApi.sendMessage(id, body, attachment)
            val real = DirectMessage(id = rid.ifBlank { tmp }, senderId = s.meId, mine = true, body = body, attachmentPath = attachment, createdAt = created.ifBlank { java.time.Instant.now().toString() })
            val rest = msgs.filter { it.msg.id != tmp && it.msg.id != rid }
            val merged = SocialFormat.mergeMessages(rest.filter { !it.pending && !it.failed }.map { it.msg }, listOf(real)).map { ChatMsg(it) } + rest.filter { it.pending || it.failed }
            msgs.clear(); msgs.addAll(merged)
            runCatching { loadInfo() }
        } catch (e: Exception) {
            val i = msgs.indexOfFirst { it.msg.id == tmp }
            if (i >= 0) msgs[i] = msgs[i].copy(pending = false, failed = true)
            toast.show(e.message ?: "Message failed", true)
        }
    }
    fun send() {
        val body = text.trim()
        if (body.isEmpty() || info?.canSend != true) return
        val tmp = "tmp-" + UUID.randomUUID()
        text = ""
        msgs.add(ChatMsg(DirectMessage(id = tmp, senderId = s.meId, mine = true, body = body, createdAt = java.time.Instant.now().toString()), pending = true))
        scope.launch { deliver(tmp, body, null) }
    }
    val photoPicker = rememberXPicker { uris ->
        val uri = uris.firstOrNull()
        if (uri == null || info?.canSend != true || sendingImg) return@rememberXPicker
        sendingImg = true
        scope.launch {
            var path = ""
            try {
                val mime = MediaPrep.mimeOf(ctx, uri)
                if (mime !in setOf("image/jpeg", "image/png", "image/webp")) throw IllegalArgumentException("Choose a JPEG, PNG or WebP photo.")
                if (MediaPrep.sizeOf(ctx, uri) > MediaPrep.MAX_IMAGE_SOURCE) throw IllegalArgumentException("That photo is too large.")
                val sh = MediaPrep.shrinkImage(ctx, uri, 1280, 80)
                if (sh.bytes.size > MediaPrep.MAX_DM_IMAGE) throw IllegalArgumentException("That photo is still larger than 5 MB after resizing.")
                path = "$id/${UUID.randomUUID()}.${sh.ext}"
                SocialApi.uploadFile(SocialApi.B_DM, path, SocialApi.UploadBody.ofBytes(sh.bytes, sh.mime))
                val tmp = "tmp-" + UUID.randomUUID()
                msgs.add(ChatMsg(DirectMessage(id = tmp, senderId = s.meId, mine = true, attachmentPath = path, createdAt = java.time.Instant.now().toString()), pending = true))
                deliver(tmp, null, path)
            } catch (e: Exception) {
                if (path.isNotEmpty()) SocialApi.removeFiles(SocialApi.B_DM, listOf(path))
                toast.show(e.message ?: "Could not send photo", true)
            } finally { sendingImg = false }
        }
    }
    fun remove(m: DirectMessage) {
        sel = null
        confirm.ask("Delete this message?", "It is removed for both of you.", "Delete", true) {
            scope.launch {
                try {
                    SocialApi.rpcRaw("social_delete_message", SocialApi.args("p_id" to m.id))
                    val i = msgs.indexOfFirst { it.msg.id == m.id }
                    if (i >= 0) msgs[i] = msgs[i].copy(msg = m.copy(body = null, attachmentPath = null, deleted = true))
                    m.attachmentPath?.let { SocialApi.removeFiles(SocialApi.B_DM, listOf(it)) }
                } catch (e: Exception) { toast.show(e.message ?: "Failed", true) }
            }
        }
    }

    when (state) {
        "loading" -> { CenterSpinner(); return }
        "error" -> { XError(err) { state = "loading" }; return }
        "missing" -> { XEmpty("Conversation not found", "It may have been removed, or you may not be part of it.") { XButton("Back to messages", { s.navigate(XRoute.Messages) }) }; return }
    }
    val inf = info ?: return
    val lastMine = msgs.lastOrNull { it.msg.mine && !it.pending && !it.failed && !it.msg.deleted }
    val seen = lastMine != null && (SocialFormat.parseIso(inf.otherLastReadAt) ?: 0L) >= (SocialFormat.parseIso(lastMine.msg.createdAt) ?: Long.MAX_VALUE)
    val incomingRequest = inf.status == "pending"
    val waiting = inf.otherStatus == "pending"
    val note: String? = when {
        inf.blocked -> "You cannot message this person."
        incomingRequest -> "Accept this request to reply."
        !inf.canSend -> if (waiting) "You have reached the limit for messages until they accept your request." else "You cannot send messages in this conversation right now."
        else -> null
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().xsCard(99.dp).padding(horizontal = 6.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to messages", tint = Color.White, modifier = Modifier.size(44.dp).clip(CircleShape).clickable { s.back() }.padding(11.dp))
            UserLine(inf.other, Modifier.weight(1f), sub = "", size = 36.dp)
            Icon(Icons.Filled.MoreHoriz, "Conversation options", tint = Color.White, modifier = Modifier.size(44.dp).clip(CircleShape).clickable { menu = true }.padding(10.dp))
        }
        if (!s.live) Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(99.dp)).background(Color(0x24FFC864)).padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.WifiOff, null, tint = Color(0xFFFFD9A0), modifier = Modifier.size(16.dp))
            Text("Reconnecting… messages will catch up.", color = Color(0xFFFFD9A0), fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        if (incomingRequest) Column(Modifier.fillMaxWidth().padding(top = 8.dp).xsCard(24.dp).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("@${inf.other.username} wants to message you. They will not know you have seen it until you accept.", color = Color.White, fontSize = 14.sp, lineHeight = 20.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(false to "Decline", true to "Accept").forEach { (acc, label) ->
                    XButton(label, {
                        scope.launch {
                            try {
                                SocialApi.rpcRaw("social_respond_request", SocialApi.args("p_conv" to id, "p_accept" to acc))
                                s.refreshCounts()
                                if (acc) { loadInfo(); toast.show("Request accepted") } else s.navigate(XRoute.Messages)
                            } catch (e: Exception) { toast.show(e.message ?: "Failed", true) }
                        }
                    }, Modifier.weight(1f), primary = acc)
                }
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, verticalArrangement = Arrangement.spacedBy(3.dp), contentPadding = PaddingValues(top = 8.dp, bottom = 12.dp)) {
            if (older) item(key = "older") {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    XButton("Earlier messages", {
                        val first = msgs.firstOrNull { !it.pending && !it.failed }?.msg ?: return@XButton
                        scope.launch {
                            try {
                                val rows: List<DirectMessage> = SocialApi.rpcList("social_messages_page", SocialApi.args("p_conv" to id, "p_before_ts" to first.createdAt, "p_before_id" to first.id, "p_limit" to 30))
                                mergeServer(rows); older = rows.size >= 30
                            } catch (e: Exception) { toast.show(e.message ?: "Failed", true) }
                        }
                    }, height = 36.dp)
                }
            }
            if (msgs.isEmpty()) item(key = "empty") { Text("No messages yet. Say hi.", color = XS.Dim, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().padding(24.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
            itemsIndexed(msgs.toList(), key = { _, m -> m.msg.id }) { i, cm ->
                val m = cm.msg
                val prev = msgs.getOrNull(i - 1)
                val newDay = prev == null || SocialFormat.dayKey(prev.msg.createdAt) != SocialFormat.dayKey(m.createdAt)
                Column(Modifier.fillMaxWidth()) {
                    if (newDay) Text(SocialFormat.dayLabel(m.createdAt), color = XS.Dim, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp, bottom = 8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (m.mine) Arrangement.End else Arrangement.Start) {
                        val shape = if (m.mine) RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp) else RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)
                        val bg = if (m.mine) Brush.verticalGradient(listOf(Color(0x80F08A3C), Color(0x4DB45A1A))) else Brush.verticalGradient(listOf(Color(0x29FFFFFF), Color(0x12FFFFFF)))
                        Column(
                            Modifier.widthIn(max = 290.dp).alpha(if (cm.pending) 0.6f else 1f).clip(shape).background(bg, shape)
                                .border(1.dp, if (cm.failed) XS.Danger else if (m.mine) Color(0x73BEC4FF) else Color(0x24FFFFFF), shape)
                                .combinedClickable(onClick = { sel = if (sel == m.id) null else m.id }, onLongClick = { view = m.id })
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (m.deleted) Text("Message deleted", color = XS.Dim, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, fontSize = 15.sp)
                            else {
                                m.attachmentPath?.let { SignedImage(it, Modifier.size(width = 232.dp, height = 232.dp).clip(RoundedCornerShape(14.dp)), bucket = SocialApi.B_DM) }
                                if (!m.body.isNullOrEmpty()) Text(m.body, color = Color.White, fontSize = 17.sp, lineHeight = 22.sp)
                            }
                        }
                    }
                    if (sel == m.id && !cm.pending && !cm.failed) Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), horizontalArrangement = if (m.mine) Arrangement.End else Arrangement.Start, verticalAlignment = Alignment.CenterVertically) {
                        Text(SocialFormat.timeOfDay(m.createdAt), color = XS.Dim, fontSize = 12.sp)
                        if (m.mine && !m.deleted) Text("   Delete", color = XS.Danger, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { remove(m) })
                    }
                    if (cm.pending) Text("Sending…", color = XS.Dim, fontSize = 12.sp, modifier = Modifier.align(Alignment.End).padding(end = 4.dp))
                    if (cm.failed) Row(Modifier.align(Alignment.End).padding(end = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Not sent.", color = XS.Danger, fontSize = 12.sp)
                        Text("Retry", color = XS.Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                            val i2 = msgs.indexOfFirst { it.msg.id == m.id }; if (i2 >= 0) msgs[i2] = msgs[i2].copy(failed = false, pending = true)
                            scope.launch { deliver(m.id, m.body, m.attachmentPath) }
                        })
                        Text("Discard", color = XS.Danger, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { msgs.removeAll { it.msg.id == m.id } })
                    }
                    if (lastMine != null && m.id == lastMine.msg.id && seen) Text("Seen", color = XS.Dim, fontSize = 12.sp, modifier = Modifier.align(Alignment.End).padding(end = 4.dp))
                }
            }
        }
        val bottom = dockOrImePadding()
        if (note != null) Row(Modifier.fillMaxWidth().padding(bottom = bottom).xsCard(22.dp).padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Block, null, tint = XS.Dim, modifier = Modifier.size(16.dp))
            Text("  $note", color = XS.Dim, fontSize = 13.sp)
        } else Row(Modifier.fillMaxWidth().padding(bottom = bottom).xsCard(99.dp).padding(5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.size(44.dp).clip(CircleShape).clickable(enabled = !sendingImg) { photoPicker.open(PickKind.IMAGES, 1) }, contentAlignment = Alignment.Center) {
                if (sendingImg) XSpinner(20.dp) else Icon(Icons.Outlined.AddPhotoAlternate, "Send a photo", tint = Color.White, modifier = Modifier.size(24.dp))
            }
            Box(Modifier.weight(1f).clip(RoundedCornerShape(99.dp)).background(Color(0x1AFFFFFF)).padding(horizontal = 16.dp)) {
                XTextField(text, { text = it }, "Message", Modifier.fillMaxWidth(), maxLength = 2000)
            }
            Box(Modifier.size(44.dp).clip(CircleShape).background(if (text.isNotBlank()) Color(0x73F08A3C) else Color.Transparent).clickable(enabled = text.isNotBlank()) { send() }, contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = if (text.isNotBlank()) Color.White else XS.Dim, modifier = Modifier.size(22.dp))
            }
        }
    }

    view?.let { vid ->
        val cm = msgs.firstOrNull { it.msg.id == vid }
        if (cm == null) view = null else XSheet("Message", { view = null }) {
            val m = cm.msg
            Text(if (m.mine) "You" else "@${inf.other.username}", color = XS.Dim, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            if (m.deleted) Text("Message deleted", color = XS.Dim)
            else {
                m.attachmentPath?.let { SignedImage(it, Modifier.fillMaxWidth().heightIn(max = 360.dp).clip(RoundedCornerShape(16.dp)), bucket = SocialApi.B_DM, contentScale = ContentScale.Fit) }
                if (!m.body.isNullOrEmpty()) Text(m.body, color = Color.White, fontSize = 17.sp, lineHeight = 24.sp)
            }
            Text(SocialFormat.parseIso(m.createdAt)?.let { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.LONG, java.text.DateFormat.SHORT).format(java.util.Date(it)) }.orEmpty(), color = XS.Dim, fontSize = 13.sp)
            if (cm.pending) Text("Sending…", color = XS.Dim, fontSize = 13.sp)
            if (cm.failed) Text("Not sent", color = XS.Danger, fontSize = 13.sp)
            if (!m.deleted && !m.body.isNullOrEmpty()) MenuRow(Icons.Outlined.ContentCopy, "Copy text") { clip.setText(AnnotatedString(m.body)); toast.show("Copied"); view = null }
            if (m.mine && !m.deleted && !cm.pending && !cm.failed) MenuRow(Icons.Outlined.Delete, "Delete message", danger = true) { view = null; remove(m) }
        }
    }
    if (menu) XSheet("Conversation", { menu = false }) {
        MenuRow(Icons.Outlined.Person, "View profile") { menu = false; s.navigate(XRoute.Profile(inf.other.username)) }
        MenuRow(Icons.Outlined.Delete, "Clear conversation", danger = true) {
            menu = false
            confirm.ask("Clear this conversation?", "Messages are removed from your view only. The other person keeps their copy.", "Clear", true) {
                scope.launch {
                    try { SocialApi.rpcRaw("social_clear_conversation", SocialApi.args("p_conv" to id)); msgs.clear(); older = false; s.refreshCounts() }
                    catch (e: Exception) { toast.show(e.message ?: "Failed", true) }
                }
            }
        }
    }
}
