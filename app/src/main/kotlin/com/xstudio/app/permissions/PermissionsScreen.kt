package com.xstudio.app.permissions

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.xstudio.app.core.designsystem.XActionButton
import com.xstudio.app.core.designsystem.XCard
import com.xstudio.app.core.designsystem.XKit
import com.xstudio.app.core.designsystem.XNotice
import com.xstudio.app.core.designsystem.XNoticeKind
import com.xstudio.app.core.designsystem.XProgressBar
import com.xstudio.app.core.designsystem.XScreen
import com.xstudio.app.core.designsystem.XSectionLabel
import com.xstudio.app.core.designsystem.XVariant
import com.xstudio.app.core.performance.DeviceMonitor
import com.xstudio.app.core.performance.UsageAccess
import com.xstudio.app.push.PushRegistrar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val PREFS = "xs_permissions"

fun permissionsPromptShown(ctx: Context): Boolean = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("prompt_shown", false)
fun markPermissionsPromptShown(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("prompt_shown", true).apply()

@Composable
private fun PermRow(icon: ImageVector, title: String, why: String, granted: Boolean, partial: Boolean = false, actionLabel: String = "Allow", onAllow: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(Color(0xFF262626)),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            Text(why, color = XKit.Dim, fontSize = 12.sp, lineHeight = 16.sp)
        }
        if (granted) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(XKit.Success), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Check, "Allowed", tint = XKit.Ink, modifier = Modifier.size(18.dp))
            }
        } else {
            XActionButton(if (partial) "Allow all" else actionLabel, onAllow, variant = XVariant.Primary, height = 38.dp)
        }
    }
}

@Composable
fun PermissionsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }

    // Re-read statuses when the user comes back from system settings.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    var deniedHint by remember { mutableStateOf(false) }
    val result = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        deniedHint = res.isNotEmpty() && res.values.none { it }
        tick++
    }

    val notif = remember(tick) { XPerm.notifications(ctx) }
    val images = remember(tick) { XPerm.images(ctx) }
    val videos = remember(tick) { XPerm.videos(ctx) }
    val audio = remember(tick) { XPerm.audio(ctx) }
    val partial = remember(tick) { XPerm.partialMedia(ctx) }
    val usage = remember(tick) { UsageAccess.isGranted(ctx) }
    val pushReady = remember(tick) { PushRegistrar.firebaseReady() }

    fun openAppSettings() {
        ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    fun request(perms: Array<String>) {
        if (perms.isEmpty()) openAppSettings() else result.launch(perms)
    }

    XScreen(
        title = "Permissions",
        subtitle = "Choose what X Studio can access. You can change this any time.",
        onBack = onBack
    ) {
        XCard {
            XSectionLabel("Access")
            PermRow(Icons.Filled.Notifications, "Notifications", "Messages, likes, comments, followers, updates and announcements.", notif) {
                val runtimeGranted = android.os.Build.VERSION.SDK_INT < 33 ||
                    androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                // Granted but still off means the user switched them off in system settings.
                if (runtimeGranted) openAppSettings() else result.launch(XPerm.notificationPermissions())
            }
            PermRow(Icons.Filled.Image, "Photos", "Browse every photo in X Studio's own gallery to enhance and edit.", images, partial = partial) { request(XPerm.photoVideoPermissions()) }
            PermRow(Icons.Filled.VideoLibrary, "Videos", "Browse your videos to enhance and export.", videos, partial = partial) { request(XPerm.photoVideoPermissions()) }
            PermRow(Icons.Filled.Audiotrack, "Music and audio", "Pick audio files for video and motion projects.", audio) { request(XPerm.audioPermissions()) }
            PermRow(
                Icons.Filled.Insights, "Usage access", "Lets X Studio show your screen time and most used apps in the device monitor.", usage, actionLabel = "Open settings"
            ) {
                ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }

        if (deniedHint) XNotice("Android did not allow that. Tap \"Open system app settings\" below and switch it on there.", XNoticeKind.Warning)
        if (partial) XNotice("You chose \"Select photos\", so the gallery only shows the photos you shared. Tap Allow all to browse your whole library.", XNoticeKind.Info)
        if (!pushReady) XNotice("Push notifications are switched off in this build: google-services.json has not been added yet (see backend/PUSH_SETUP.md).", XNoticeKind.Warning)

        DeviceMonitorCard(usage)

        XActionButton("Open system app settings", { openAppSettings() }, Modifier.fillMaxWidth(), variant = XVariant.Secondary)
    }
}

private fun fmtDuration(ms: Long): String {
    val m = ms / 60_000
    return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
}

@Composable
private fun Meter(label: String, percent: Int, detail: String) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(detail, color = XKit.Dim, fontSize = 12.sp)
        }
        XProgressBar(percent / 100f)
    }
}

@Composable
private fun DeviceMonitorCard(usageGranted: Boolean) {
    val ctx = LocalContext.current
    var snap by remember { mutableStateOf<DeviceMonitor.Snapshot?>(null) }
    var today by remember(usageGranted) { mutableStateOf<UsageAccess.Today?>(null) }

    LaunchedEffect(Unit) {
        val sampler = DeviceMonitor.Sampler(ctx)
        while (true) {
            snap = withContext(Dispatchers.IO) { sampler.sample() }
            delay(1000)
        }
    }
    LaunchedEffect(usageGranted) { today = withContext(Dispatchers.IO) { UsageAccess.today(ctx) } }

    XCard {
        XSectionLabel("Device monitor", "live")
        val s = snap
        if (s == null) {
            Text("Reading your device\u2026", color = XKit.Dim, fontSize = 13.sp)
        } else {
            val cpuLabel = when (s.cpuSource) {
                DeviceMonitor.CpuSource.SYSTEM -> "CPU"
                DeviceMonitor.CpuSource.ESTIMATED -> "CPU (estimated from clock speed)"
                DeviceMonitor.CpuSource.APP_ONLY -> "CPU (this app only)"
            }
            Meter(cpuLabel, s.cpuPercent, "${s.cpuPercent}%")
            Meter("Memory", s.ramUsedPercent, "${s.ramUsedMb} / ${s.ramTotalMb} MB")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                com.xstudio.app.core.designsystem.XStatPill("Battery", s.batteryPercent?.let { "$it%" } ?: "n/a", Modifier.weight(1f))
                com.xstudio.app.core.designsystem.XStatPill("Temp", s.batteryTempC?.let { "%.1f\u00B0C".format(it) } ?: "n/a", Modifier.weight(1f))
                com.xstudio.app.core.designsystem.XStatPill("Heat", s.thermal ?: "n/a", Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                com.xstudio.app.core.designsystem.XStatPill("Free storage", "%.1f GB".format(s.storageFreeGb), Modifier.weight(1f))
                com.xstudio.app.core.designsystem.XStatPill("X Studio CPU", "${s.appCpuPercent}%", Modifier.weight(1f))
            }
            if (s.cpuSource == DeviceMonitor.CpuSource.APP_ONLY) {
                Text(
                    "Android does not let apps read total CPU on this phone, so only X Studio's own usage is shown. Memory, battery and heat are exact.",
                    color = XKit.Faint, fontSize = 11.sp, lineHeight = 15.sp
                )
            }
        }
        val t = today
        if (usageGranted && t != null) {
            XSectionLabel("Today")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                com.xstudio.app.core.designsystem.XStatPill("Screen time", fmtDuration(t.totalMs), Modifier.weight(1f))
                com.xstudio.app.core.designsystem.XStatPill("In X Studio", fmtDuration(t.thisAppMs), Modifier.weight(1f))
            }
            t.top.forEach { (name, ms) -> Meter(name, if (t.totalMs > 0) (ms * 100 / t.totalMs).toInt() else 0, fmtDuration(ms)) }
        } else if (!usageGranted) {
            Text("Turn on Usage access above to see your screen time and most used apps here.", color = XKit.Faint, fontSize = 11.sp, lineHeight = 15.sp)
        }
    }
}
