package com.xstudio.app.xsocial

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Icon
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
import com.xstudio.app.network.SocialApi
import kotlinx.coroutines.launch

private val HIDDEN = setOf("message", "message_request")

private fun describe(n: Notif): Pair<String, XRoute?> {
    val who = n.actor?.let { "@${it.username}" } ?: "Someone"
    val post = n.postId?.let { XRoute.Post(it) }
    return when (n.type) {
        "like" -> "$who liked your post" to post
        "comment" -> "$who commented on your post" to post
        "reply" -> "$who replied to your comment" to post
        "follow" -> "$who started following you" to n.actor?.let { XRoute.Profile(it.username) }
        "follow_request" -> "$who requested to follow you" to null
        "moderation" -> (n.data.message ?: ("A moderator took action on your content." + (n.data.reason?.let { " Reason: $it" } ?: ""))) to post
        else -> "New activity" to null
    }
}

@Composable
private fun FollowRequests(onChanged: () -> Unit) {
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<UserWithTime>?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { list = runCatching { SocialApi.rpcList<UserWithTime>("social_follow_requests") }.getOrNull() }
    val l = list ?: return
    if (l.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Follow requests", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, modifier = Modifier.padding(start = 4.dp))
        l.forEach { r ->
            UserLine(r.user, Modifier.fillMaxWidth().xsCard(24.dp).padding(horizontal = 14.dp, vertical = 11.dp), sub = "wants to follow you · ${SocialFormat.timeAgo(r.createdAt)}", size = 44.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(false to Icons.Filled.Close, true to Icons.Filled.Check).forEach { (accept, icon) ->
                        Icon(icon, if (accept) "Accept" else "Decline", tint = if (accept) XS.Ok else Color.White,
                            modifier = Modifier.size(40.dp).clip(CircleShape).clickable(enabled = busy == null) {
                                busy = r.user.id
                                scope.launch {
                                    try {
                                        SocialApi.rpcRaw("social_respond_follow", SocialApi.args("p_follower" to r.user.id, "p_accept" to accept))
                                        list = list?.filter { it.user.id != r.user.id }
                                        toast.show(if (accept) "@${r.user.username} can now see your posts" else "Request declined")
                                        onChanged()
                                    } catch (e: Exception) { toast.show(e.message ?: "Failed", true) }
                                    finally { busy = null }
                                }
                            }.padding(9.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun ActivityScreen() {
    val s = LocalSession.current
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    var reqTick by remember { mutableIntStateOf(0) }
    val seen = remember { mutableSetOf<String>() }
    val q = rememberPaged<Notif, Cursor>("alerts") { cur ->
        val raw: List<Notif> = SocialApi.rpcList("social_notifications_page", SocialApi.args("p_before_ts" to cur?.ts, "p_before_id" to cur?.id, "p_limit" to 20))
        val last = raw.lastOrNull()
        Page(raw.filter { it.type !in HIDDEN }, if (raw.size < 20 || last == null) null else Cursor(last.createdAt, last.id))
    }
    // Opening the screen marks what is shown as read; items stay highlighted until the next visit.
    LaunchedEffect(q.items.size) {
        val fresh = q.items.filter { !it.read && seen.add(it.id) }.map { it.id }
        if (fresh.isNotEmpty()) {
            runCatching { SocialApi.rpcRaw("social_notifications_mark_read", SocialApi.args("p_ids" to fresh)) }.onSuccess { s.refreshCounts() }.onFailure { seen.removeAll(fresh.toSet()) }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 120.dp)) {
        item {
            PageHead("Activity") {
                if (s.notifCount > 0) XButton("Mark all read", {
                    scope.launch {
                        try { SocialApi.rpcRaw("social_notifications_mark_read"); s.refreshCounts(); toast.show("All caught up") }
                        catch (e: Exception) { toast.show(e.message ?: "Failed", true) }
                    }
                }, height = 38.dp)
            }
        }
        item(key = "reqs$reqTick") { FollowRequests { s.refreshCounts(); reqTick++ } }
        when {
            q.error != null && q.items.isEmpty() -> item { XError(q.error.orEmpty(), q::retry) }
            q.loading -> item { CenterSpinner() }
            q.items.isEmpty() -> item { XEmpty("No activity yet", "Likes, comments and new followers will show up here.", Icons.Outlined.Notifications) }
            else -> {
                items(q.items.toList(), key = { it.id }) { n ->
                    val (text, route) = describe(n)
                    Row(
                        Modifier.fillMaxWidth().xsCard(24.dp).let { if (!n.read) it.border(1.dp, Color(0x8CF08A3C), RoundedCornerShape(24.dp)) else it }
                            .clickable(enabled = route != null) { route?.let { s.navigate(it) } }.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (n.actor != null) XAvatar(n.actor, 40.dp)
                        else Box(Modifier.size(40.dp).clip(CircleShape).border(1.dp, XS.Line, CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Notifications, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
                        Column(Modifier.weight(1f)) {
                            Text(text, color = Color.White, fontSize = 16.sp, lineHeight = 21.sp)
                            Text(SocialFormat.timeAgo(n.createdAt), color = XS.Dim, fontSize = 13.sp)
                        }
                    }
                }
                pagedFooter(q)
            }
        }
    }
}
