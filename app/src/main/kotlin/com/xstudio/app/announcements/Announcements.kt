package com.xstudio.app.announcements

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.xstudio.app.core.designsystem.XActionButton
import com.xstudio.app.core.designsystem.XCard
import com.xstudio.app.core.designsystem.XChip
import com.xstudio.app.core.designsystem.XKit
import com.xstudio.app.core.designsystem.XNotice
import com.xstudio.app.core.designsystem.XNoticeKind
import com.xstudio.app.core.designsystem.XScreen
import com.xstudio.app.core.designsystem.XSectionLabel
import com.xstudio.app.core.designsystem.XTextInput
import com.xstudio.app.core.designsystem.XVariant
import com.xstudio.app.network.SocialApi
import com.xstudio.app.push.DeepLinkBus
import com.xstudio.app.xsocial.SocialFormat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class AppAnnouncement(
    val id: String = "",
    val kind: String = "announcement",
    val title: String = "",
    val body: String = "",
    val url: String? = null,
    @SerialName("version_name") val versionName: String? = null,
    @SerialName("version_code") val versionCode: Int? = null,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("expires_at") val expiresAt: String? = null
)

fun installedVersionCode(ctx: Context): Int = runCatching {
    @Suppress("DEPRECATION")
    ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionCode
}.getOrDefault(0)

private fun openLink(ctx: Context, url: String?) {
    val u = url?.trim().orEmpty()
    if (!(u.startsWith("https://") || u.startsWith("http://"))) return
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/**
 * Shows the newest announcement or "app update" once per device. Refreshes by itself when a push arrives,
 * so users who are inside the app see it immediately. An update notice is skipped if the user already has that version.
 */
@Composable
fun AnnouncementHost() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("xs_announcements", Context.MODE_PRIVATE) }
    var current by remember { mutableStateOf<AppAnnouncement?>(null) }
    var tick by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        DeepLinkBus.refresh.collect { delay(700); tick++ }
    }
    LaunchedEffect(tick) {
        runCatching { SocialApi.rpcList<AppAnnouncement>("get_active_announcements", SocialApi.args("p_limit" to 5)) }
            .onSuccess { rows ->
                val seen = prefs.getStringSet("seen", emptySet()).orEmpty()
                val installed = installedVersionCode(ctx)
                current = rows.firstOrNull { a ->
                    a.id !in seen && !(a.kind == "update" && (a.versionCode ?: Int.MAX_VALUE) <= installed)
                }
            }
    }
    val a = current ?: return
    AnnouncementDialog(
        a = a,
        onDismiss = {
            val seen = prefs.getStringSet("seen", emptySet()).orEmpty().toMutableSet()
            seen.add(a.id)
            prefs.edit().putStringSet("seen", seen).apply()
            current = null
            tick++
        },
        onAction = { openLink(ctx, a.url) }
    )
}

@Composable
private fun AnnouncementDialog(a: AppAnnouncement, onDismiss: () -> Unit, onAction: () -> Unit) {
    val isUpdate = a.kind == "update"
    val shape = RoundedCornerShape(32.dp)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Brush.verticalGradient(listOf(Color(0xFF262626), Color(0xFF161616))), shape)
                .border(1.dp, Brush.linearGradient(listOf(Color(0x66FFB27A), Color(0x14FFFFFF))), shape)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                Modifier.size(64.dp).clip(CircleShape).background(XKit.AccentBrush, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(if (isUpdate) Icons.Filled.SystemUpdateAlt else Icons.Filled.Campaign, null, tint = Color.White, modifier = Modifier.size(32.dp))
            }
            Text(
                if (isUpdate) "APP UPDATE" else "ANNOUNCEMENT",
                color = XKit.Dim, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp
            )
            Text(a.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, lineHeight = 27.sp)
            if (isUpdate && !a.versionName.isNullOrBlank()) {
                Text(
                    "Version ${a.versionName}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(Color(0xFF262626)).padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
            Text(a.body, color = Color(0xE6FFFFFF), fontSize = 15.sp, lineHeight = 22.sp, textAlign = TextAlign.Center)
            Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!a.url.isNullOrBlank()) {
                    XActionButton(
                        text = if (isUpdate) "Update now" else "Learn more",
                        onClick = { onAction(); onDismiss() },
                        modifier = Modifier.fillMaxWidth(),
                        variant = XVariant.Primary
                    )
                }
                XActionButton(
                    text = if (a.url.isNullOrBlank()) "Got it" else "Later",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    variant = if (a.url.isNullOrBlank()) XVariant.Primary else XVariant.Secondary
                )
            }
        }
    }
}

/** Owner / developer only. The database enforces this too (public.xs_is_publisher). */
@Composable
fun AnnouncementPublishScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var kind by remember { mutableStateOf("announcement") }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var versionName by remember { mutableStateOf("") }
    var versionCode by remember { mutableStateOf("") }
    var days by remember { mutableIntStateOf(30) }
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Pair<String, XNoticeKind>?>(null) }
    var recent by remember { mutableStateOf<List<AppAnnouncement>>(emptyList()) }
    var tick by remember { mutableIntStateOf(0) }

    LaunchedEffect(tick) {
        recent = runCatching { SocialApi.rpcList<AppAnnouncement>("get_active_announcements", SocialApi.args("p_limit" to 10)) }.getOrDefault(emptyList())
    }

    val isUpdate = kind == "update"
    val urlOk = url.isBlank() || url.trim().startsWith("https://") || url.trim().startsWith("http://")
    val codeOk = !isUpdate || versionCode.isBlank() || versionCode.toIntOrNull() != null
    val canSend = title.isNotBlank() && body.isNotBlank() && urlOk && codeOk && !busy

    fun publish() {
        busy = true
        result = null
        scope.launch {
            try {
                SocialApi.rpcRaw(
                    "publish_announcement",
                    SocialApi.args(
                        "p_kind" to kind, "p_title" to title.trim(), "p_body" to body.trim(),
                        "p_url" to url.trim().ifBlank { null },
                        "p_version_name" to if (isUpdate) versionName.trim().ifBlank { null } else null,
                        "p_version_code" to if (isUpdate) versionCode.toIntOrNull() else null,
                        "p_expires_in_days" to days
                    )
                )
                result = "Published. Every device with push enabled gets it now, and everyone else sees it next time they open the app." to XNoticeKind.Success
                title = ""; body = ""; url = ""; versionName = ""; versionCode = ""
                tick++
            } catch (e: SocialApi.SocialException) {
                result = (if (e.code == "not_setup") "Announcements are not available on this server yet." else e.message.orEmpty()) to XNoticeKind.Error
            } catch (e: Exception) {
                result = (e.message ?: "Could not publish.") to XNoticeKind.Error
            } finally {
                busy = false
            }
        }
    }

    XScreen(
        title = "Publish",
        subtitle = "Sends a push notification to every user",
        onBack = onBack,
        hasBottomBar = true,
        bottomBar = {
            XActionButton(
                text = if (isUpdate) "Publish app update" else "Publish announcement",
                onClick = { confirm = true },
                icon = Icons.Filled.Send,
                enabled = canSend,
                loading = busy,
                modifier = Modifier.fillMaxWidth(),
                variant = XVariant.Accent
            )
        }
    ) {
        XCard {
            XSectionLabel("Type")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                XChip("Announcement", kind == "announcement", { kind = "announcement" })
                XChip("App update", kind == "update", { kind = "update" })
            }
            XSectionLabel("Title", "${title.length}/80")
            XTextInput(title, { if (it.length <= 80) title = it }, "What is this about?", singleLine = true)
            XSectionLabel("Message", "${body.length}/600")
            XTextInput(body, { if (it.length <= 600) body = it }, "Write the message everyone will see", minHeight = 110.dp)
            XSectionLabel(if (isUpdate) "Download link" else "Link (optional)")
            XTextInput(url, { url = it }, "https://", singleLine = true, keyboardType = KeyboardType.Uri)
            if (!urlOk) XNotice("The link must start with https:// or http://", XNoticeKind.Warning)
            if (isUpdate) {
                XSectionLabel("Version")
                XTextInput(versionName, { versionName = it }, "Version name, e.g. 1.2.0", singleLine = true)
                XTextInput(versionCode, { versionCode = it.filter { c -> c.isDigit() } }, "Version code, e.g. 5", singleLine = true, keyboardType = KeyboardType.Number)
                Text(
                    "Users already on this version code or newer will not see the update popup.",
                    color = XKit.Faint, fontSize = 11.sp, lineHeight = 15.sp
                )
            }
            XSectionLabel("Show for")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(7, 30, 90).forEach { d -> XChip("$d days", days == d, { days = d }) }
            }
        }

        result?.let { (msg, k) -> XNotice(msg, k) }

        if (recent.isNotEmpty()) {
            XSectionLabel("Currently live")
            recent.forEach { r ->
                XCard(radius = 22.dp, padding = 14.dp, animateIn = false) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(r.title, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, maxLines = 1)
                            Text(
                                (if (r.kind == "update") "Update" else "Announcement") + " \u00B7 " + SocialFormat.timeAgo(r.createdAt),
                                color = XKit.Dim, fontSize = 12.sp
                            )
                        }
                        Icon(
                            Icons.Filled.Delete, "Remove", tint = XKit.Danger,
                            modifier = Modifier.size(40.dp).clip(CircleShape).background(Color(0xFF262626), CircleShape)
                                .clickable {
                                    scope.launch {
                                        runCatching { SocialApi.rpcRaw("retract_announcement", SocialApi.args("p_id" to r.id)) }
                                        tick++
                                    }
                                }
                                .padding(10.dp)
                        )
                    }
                }
            }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            containerColor = Color(0xFF1C1C1C), titleContentColor = Color.White, textContentColor = Color(0xCCFFFFFF),
            title = { Text("Send to everyone?", fontWeight = FontWeight.ExtraBold) },
            text = { Text("This sends a push notification to every user right now and cannot be recalled once it is delivered.") },
            confirmButton = { TextButton({ confirm = false; publish() }) { Text("Send", color = Color.White, fontWeight = FontWeight.ExtraBold) } },
            dismissButton = { TextButton({ confirm = false }) { Text("Cancel", color = Color.White) } }
        )
    }
}
