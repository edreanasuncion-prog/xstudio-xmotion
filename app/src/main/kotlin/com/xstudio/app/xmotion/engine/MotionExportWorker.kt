package com.xstudio.app.xmotion.engine

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.xstudio.app.R
import com.xstudio.app.push.PushNotifier
import com.xstudio.app.xmotion.data.MotionProjectRepository
import java.util.UUID

/**
 * WorkManager foreground export worker using AndroidManifest's existing
 * FOREGROUND_SERVICE_MEDIA_PROCESSING declaration so long X Motion renders
 * continue safely in the background with live notification progress.
 */
class MotionExportWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val projectId = inputData.getString(KEY_PROJECT_ID) ?: return Result.failure()
        val width = inputData.getInt(KEY_WIDTH, 1080)
        val height = inputData.getInt(KEY_HEIGHT, 1920)
        val fps = inputData.getInt(KEY_FPS, 30)
        val codecName = inputData.getString(KEY_CODEC) ?: ExportCodec.H264.name
        val containerName = inputData.getString(KEY_CONTAINER) ?: ExportContainer.MP4.name
        val qualityName = inputData.getString(KEY_QUALITY) ?: ExportQualityPreset.HIGH.name
        val bitrateMbps = inputData.getFloat(KEY_BITRATE_MBPS, 12f)
        val startMs = inputData.getInt(KEY_START_MS, 0)
        val endMs = inputData.getInt(KEY_END_MS, 10_000)
        val fileName = inputData.getString(KEY_FILENAME) ?: "xmotion-export"

        val repo = MotionProjectRepository(applicationContext)
        val comp = repo.loadById(projectId) ?: return Result.failure()

        PushNotifier.ensureChannels(applicationContext)
        runCatching { setForeground(buildForegroundInfo(comp.name, 0, "Preparing export…")) }

        val settings = ExportSettings(
            width = width,
            height = height,
            fps = fps,
            codec = runCatching { ExportCodec.valueOf(codecName) }.getOrDefault(ExportCodec.H264),
            container = runCatching { ExportContainer.valueOf(containerName) }.getOrDefault(ExportContainer.MP4),
            quality = runCatching { ExportQualityPreset.valueOf(qualityName) }.getOrDefault(ExportQualityPreset.HIGH),
            customBitrateMbps = bitrateMbps,
            startMs = startMs,
            endMs = endMs,
            outputFileName = fileName
        )

        return try {
            var lastNotifPct = -1
            val done = MotionExportEngine.exportComposition(
                context = applicationContext,
                composition = comp,
                settings = settings,
                onProgress = { p ->
                    if (p.percent - lastNotifPct >= 4 || p.percent == 100) {
                        lastNotifPct = p.percent
                        setProgressAsync(
                            Data.Builder()
                                .putInt(KEY_PROGRESS_PCT, p.percent)
                                .putInt(KEY_RENDERED_FRAMES, p.renderedFrames)
                                .putInt(KEY_TOTAL_FRAMES, p.totalFrames)
                                .build()
                        )
                    }
                }
            )
            Result.success(
                Data.Builder()
                    .putString(KEY_OUTPUT_PATH, done.file.absolutePath)
                    .putString(KEY_GALLERY_PATH, done.savedToGalleryPath)
                    .build()
            )
        } catch (_: Exception) {
            Result.failure()
        }
    }

    private fun buildForegroundInfo(projectName: String, percent: Int, detail: String): ForegroundInfo {
        val notification = NotificationCompat.Builder(applicationContext, PushNotifier.CH_UPDATES)
            .setSmallIcon(R.drawable.ic_stat_xstudio)
            .setColor(0xFFEE8237.toInt())
            .setContentTitle("Rendering $projectName")
            .setContentText("$percent% · $detail")
            .setProgress(100, percent, percent == 0)
            .setOngoing(true)
            .setSilent(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            ForegroundInfo(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)
        } else {
            ForegroundInfo(NOTIF_ID, notification)
        }
    }

    companion object {
        private const val NOTIF_ID = 42081
        const val KEY_PROJECT_ID = "project_id"
        const val KEY_WIDTH = "width"
        const val KEY_HEIGHT = "height"
        const val KEY_FPS = "fps"
        const val KEY_CODEC = "codec"
        const val KEY_CONTAINER = "container"
        const val KEY_QUALITY = "quality"
        const val KEY_BITRATE_MBPS = "bitrate_mbps"
        const val KEY_START_MS = "start_ms"
        const val KEY_END_MS = "end_ms"
        const val KEY_FILENAME = "filename"
        const val KEY_PROGRESS_PCT = "progress_pct"
        const val KEY_RENDERED_FRAMES = "rendered_frames"
        const val KEY_TOTAL_FRAMES = "total_frames"
        const val KEY_OUTPUT_PATH = "output_path"
        const val KEY_GALLERY_PATH = "gallery_path"

        fun enqueue(context: Context, projectId: String, settings: ExportSettings): UUID {
            val data = Data.Builder()
                .putString(KEY_PROJECT_ID, projectId)
                .putInt(KEY_WIDTH, settings.width)
                .putInt(KEY_HEIGHT, settings.height)
                .putInt(KEY_FPS, settings.fps)
                .putString(KEY_CODEC, settings.codec.name)
                .putString(KEY_CONTAINER, settings.container.name)
                .putString(KEY_QUALITY, settings.quality.name)
                .putFloat(KEY_BITRATE_MBPS, settings.customBitrateMbps)
                .putInt(KEY_START_MS, settings.startMs)
                .putInt(KEY_END_MS, settings.endMs)
                .putString(KEY_FILENAME, settings.outputFileName)
                .build()
            val req = OneTimeWorkRequestBuilder<MotionExportWorker>()
                .setInputData(data)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueue(req)
            return req.id
        }
    }
}
