package com.xstudio.app.core.performance

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import android.os.Process
import android.os.SystemClock
import android.content.Context
import android.content.ContextWrapper
import android.app.Activity
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.FrameMetrics
import android.view.Window
import android.view.WindowManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xstudio.app.core.designsystem.XWhite
import com.xstudio.app.core.designsystem.liquidGlass
import kotlin.math.roundToInt

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Live performance pill. Nothing here is simulated:
 *  - FPS  = frames this app actually rendered in the last second, from the platform's FrameMetrics
 *           (an idle screen honestly shows a low number; it is NOT the display refresh rate).
 *  - JANK = frames that took longer than one refresh interval.
 *  - CPU / RAM / BAT come from [DeviceMonitor], which labels how the CPU number was obtained.
 * Sampling only runs while the app is on screen.
 */
@Composable
fun CpuProfileOverlay(
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    if (!enabled) return

    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var fps by remember { mutableStateOf<Int?>(null) }
    var jank by remember { mutableIntStateOf(0) }
    var snap by remember { mutableStateOf<DeviceMonitor.Snapshot?>(null) }
    val frames = remember { java.util.concurrent.atomic.AtomicInteger(0) }
    val janky = remember { java.util.concurrent.atomic.AtomicInteger(0) }

    // Real rendered frames (API 24+; this app's minSdk is higher). Delivered on a background thread, so it costs the UI nothing.
    DisposableEffect(ctx) {
        val window: Window? = ctx.findActivity()?.window
        if (window == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            onDispose { }
        } else {
            @Suppress("DEPRECATION")
            val refresh = (ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.refreshRate
                .takeIf { it >= 30f } ?: 60f
            val budgetNs = (1_000_000_000f / refresh).toLong() + 1_500_000L // one vsync plus a little tolerance
            val thread = HandlerThread("xs-fps").apply { start() }
            val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
                frames.incrementAndGet()
                if (metrics.getMetric(FrameMetrics.TOTAL_DURATION) > budgetNs) janky.incrementAndGet()
            }
            window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper))
            onDispose {
                runCatching { window.removeOnFrameMetricsAvailableListener(listener) }
                thread.quitSafely()
            }
        }
    }
    LaunchedEffect(lifecycleOwner) {
        val sampler = DeviceMonitor.Sampler(ctx)
        // Only measure while the app is visible: no wake-ups or file reads in the background.
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            frames.set(0); janky.set(0)
            var last = SystemClock.elapsedRealtime()
            while (true) {
                delay(1000)
                val now = SystemClock.elapsedRealtime()
                fps = ((frames.getAndSet(0) * 1000f) / (now - last).coerceAtLeast(1)).roundToInt().coerceIn(0, 240)
                jank = janky.getAndSet(0)
                last = now
                snap = withContext(Dispatchers.IO) { sampler.sample() }
            }
        }
    }

    val s = snap
    Row(
        modifier = modifier
            .padding(top = 42.dp, end = 16.dp)
            .liquidGlass(shape = RoundedCornerShape(50), alpha = 0.18f)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("FPS ${fps ?: "--"}", color = XWhite, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        if (jank > 0) Text("JANK $jank", color = XWhite, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        if (s != null) {
            val prefix = when (s.cpuSource) {
                DeviceMonitor.CpuSource.SYSTEM -> "CPU"
                DeviceMonitor.CpuSource.ESTIMATED -> "CPU~"
                DeviceMonitor.CpuSource.APP_ONLY -> "APP"
            }
            Text("$prefix ${s.cpuPercent}%", color = XWhite, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            Text("RAM ${s.ramUsedPercent}%", color = XWhite, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            s.batteryTempC?.let { Text("BAT ${it.roundToInt()}\u00B0C", color = XWhite, fontSize = 11.sp, fontFamily = FontFamily.Monospace) }
            s.thermal?.takeIf { it != "Normal" }?.let { Text(it.uppercase(), color = XWhite, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold) }
        }
    }
}
