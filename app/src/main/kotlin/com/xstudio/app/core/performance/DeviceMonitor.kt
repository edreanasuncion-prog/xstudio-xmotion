package com.xstudio.app.core.performance

import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import java.io.File
import java.util.Calendar

/**
 * Honest device monitor.
 *
 * Android 8+ blocks normal apps from reading system-wide CPU (/proc/stat is denied on most phones) and no permission
 * unlocks it. So CPU is reported in the best way available, and labelled:
 *   SYSTEM    exact, from /proc/stat (only on phones that still allow it)
 *   ESTIMATED from CPU clock speeds (cpufreq), a good proxy for load
 *   APP_ONLY  only this app's CPU time (always available)
 * RAM, battery, temperature, thermal state and storage are exact.
 * "Usage access" (PACKAGE_USAGE_STATS) adds screen time and your most used apps today.
 */
object DeviceMonitor {
    enum class CpuSource { SYSTEM, ESTIMATED, APP_ONLY }

    data class Snapshot(
        val cpuPercent: Int,
        val cpuSource: CpuSource,
        val appCpuPercent: Int,
        val ramUsedPercent: Int,
        val ramUsedMb: Long,
        val ramTotalMb: Long,
        val batteryPercent: Int?,
        val batteryTempC: Float?,
        val thermal: String?,
        val storageFreeGb: Float
    )

    class Sampler(context: Context) {
        private val ctx = context.applicationContext
        private val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        private var lastWall = SystemClock.elapsedRealtime()
        private var lastCpu = Process.getElapsedCpuTime()
        private var lastStat: Pair<Long, Long>? = null

        fun sample(): Snapshot {
            val nowWall = SystemClock.elapsedRealtime()
            val nowCpu = Process.getElapsedCpuTime()
            val dWall = (nowWall - lastWall).coerceAtLeast(1)
            val appCpu = (((nowCpu - lastCpu).toFloat() / (dWall * cores)) * 100f).toInt().coerceIn(0, 100)
            lastWall = nowWall
            lastCpu = nowCpu

            var source = CpuSource.APP_ONLY
            var cpu = appCpu
            val stat = readProcStat()
            val prev = lastStat
            if (stat != null) {
                lastStat = stat
                if (prev != null) {
                    val dTotal = stat.second - prev.second
                    val dIdle = stat.first - prev.first
                    if (dTotal > 0) {
                        cpu = ((1f - dIdle.toFloat() / dTotal) * 100f).toInt().coerceIn(0, 100)
                        source = CpuSource.SYSTEM
                    }
                }
            }
            if (source == CpuSource.APP_ONLY) {
                freqLoad()?.let { cpu = it.toInt().coerceIn(0, 100); source = CpuSource.ESTIMATED }
            }

            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
            val totalMb = mi.totalMem / (1024 * 1024)
            val usedMb = (mi.totalMem - mi.availMem) / (1024 * 1024)
            val ramPct = if (mi.totalMem > 0) (((mi.totalMem - mi.availMem).toFloat() / mi.totalMem) * 100f).toInt() else 0

            val bat = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = bat?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = bat?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val tempTenths = bat?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
            val free = runCatching { StatFs(Environment.getDataDirectory().path).availableBytes / 1_073_741_824f }.getOrDefault(0f)

            return Snapshot(
                cpuPercent = cpu,
                cpuSource = source,
                appCpuPercent = appCpu,
                ramUsedPercent = ramPct.coerceIn(0, 100),
                ramUsedMb = usedMb,
                ramTotalMb = totalMb,
                batteryPercent = if (level >= 0 && scale > 0) level * 100 / scale else null,
                batteryTempC = if (tempTenths != Int.MIN_VALUE) tempTenths / 10f else null,
                thermal = thermalLabel(),
                storageFreeGb = free
            )
        }

        private fun thermalLabel(): String? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
            return when (pm.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> "Normal"
                PowerManager.THERMAL_STATUS_LIGHT -> "Warm"
                PowerManager.THERMAL_STATUS_MODERATE -> "Hot"
                PowerManager.THERMAL_STATUS_SEVERE -> "Very hot"
                PowerManager.THERMAL_STATUS_CRITICAL, PowerManager.THERMAL_STATUS_EMERGENCY, PowerManager.THERMAL_STATUS_SHUTDOWN -> "Critical"
                else -> null
            }
        }

        private fun readProcStat(): Pair<Long, Long>? = try {
            File("/proc/stat").bufferedReader().use { it.readLine() }?.let { line ->
                val p = line.trim().split(Regex("\\s+"))
                if (p.size < 8 || p[0] != "cpu") null
                else {
                    val v = p.drop(1).take(8).map { it.toLong() }
                    (v[3] + v[4]) to v.sum()
                }
            }
        } catch (e: Exception) {
            null
        }

        private fun readLong(path: String): Long? = try {
            File(path).readText().trim().toLong()
        } catch (e: Exception) {
            null
        }

        private fun freqLoad(): Float? {
            var sum = 0f
            var n = 0
            for (i in 0 until cores) {
                val base = "/sys/devices/system/cpu/cpu$i/cpufreq/"
                val cur = readLong(base + "scaling_cur_freq") ?: continue
                val max = readLong(base + "cpuinfo_max_freq") ?: continue
                val min = readLong(base + "cpuinfo_min_freq") ?: 0L
                if (max > min) {
                    sum += ((cur - min).toFloat() / (max - min)).coerceIn(0f, 1f)
                    n++
                }
            }
            return if (n == 0) null else sum / n * 100f
        }
    }
}

/** "Usage access" special permission: lets X Studio read how long you used your phone today. */
object UsageAccess {
    fun isGranted(ctx: Context): Boolean = try {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        val mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        mode == AppOpsManager.MODE_ALLOWED
    } catch (e: Exception) {
        false
    }

    data class Today(val totalMs: Long, val thisAppMs: Long, val top: List<Pair<String, Long>>)

    fun today(ctx: Context): Today? {
        if (!isGranted(ctx)) return null
        return try {
            val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val start = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, System.currentTimeMillis())
                .filter { it.totalTimeInForeground > 0 }
            val pm = ctx.packageManager
            fun label(pkg: String) = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }
                .getOrDefault(pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() })
            Today(
                totalMs = stats.sumOf { it.totalTimeInForeground },
                thisAppMs = stats.firstOrNull { it.packageName == ctx.packageName }?.totalTimeInForeground ?: 0L,
                top = stats.sortedByDescending { it.totalTimeInForeground }.take(3).map { label(it.packageName) to it.totalTimeInForeground }
            )
        } catch (e: Exception) {
            null
        }
    }
}
