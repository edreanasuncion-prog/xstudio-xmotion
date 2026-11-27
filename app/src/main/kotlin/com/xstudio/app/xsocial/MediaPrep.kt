package com.xstudio.app.xsocial

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max

/** On-device media preparation, mirroring the website's img.ts (photos are resized on the phone before upload). */
object MediaPrep {
    val IMAGE_TYPES = setOf("image/jpeg", "image/png", "image/webp", "image/gif")
    val VIDEO_TYPES = setOf("video/mp4", "video/webm", "video/quicktime")
    const val MAX_IMAGE_SOURCE = 30L * 1024 * 1024
    const val MAX_VIDEO = 50L * 1024 * 1024
    const val MAX_DM_IMAGE = 5L * 1024 * 1024

    class Shrunk(val bytes: ByteArray, val w: Int, val h: Int, val ext: String = "jpg", val mime: String = "image/jpeg")
    class VideoInfo(val w: Int, val h: Int, val poster: Shrunk?)

    fun fmtBytes(n: Long): String = when {
        n < 1024 -> "$n B"
        n < 1024 * 1024 -> "${(n / 1024.0).toInt()} KB"
        else -> String.format("%.1f MB", n / 1048576.0)
    }

    fun mimeOf(ctx: Context, uri: Uri): String {
        val t = ctx.contentResolver.getType(uri)
        if (!t.isNullOrBlank()) return t
        val n = uri.toString().lowercase()
        return when {
            n.endsWith(".mp4") -> "video/mp4"
            n.endsWith(".webm") -> "video/webm"
            n.endsWith(".mov") -> "video/quicktime"
            n.endsWith(".png") -> "image/png"
            n.endsWith(".webp") -> "image/webp"
            n.endsWith(".gif") -> "image/gif"
            n.endsWith(".jpg") || n.endsWith(".jpeg") -> "image/jpeg"
            else -> ""
        }
    }

    fun sizeOf(ctx: Context, uri: Uri): Long {
        runCatching {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val i = c.getColumnIndex(OpenableColumns.SIZE)
                    if (i >= 0 && !c.isNull(i)) return c.getLong(i)
                }
            }
        }
        return runCatching { ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: -1L
    }

    fun videoExt(mime: String) = when (mime) {
        "video/webm" -> "webm"
        "video/quicktime" -> "mov"
        else -> "mp4"
    }

    suspend fun shrinkImage(ctx: Context, uri: Uri, maxEdge: Int, quality: Int): Shrunk = withContext(Dispatchers.IO) {
        val cr = ctx.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "That is not a readable photo." }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxEdge) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: throw IllegalArgumentException("Your phone could not read this file. Pick it again, or try a smaller one.")
        val orientation = runCatching {
            cr.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
        }
        val longest = max(bmp.width, bmp.height)
        if (longest > maxEdge) {
            val f = maxEdge.toFloat() / longest
            m.postScale(f, f)
        }
        if (!m.isIdentity) {
            val t = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (t !== bmp) bmp.recycle()
            bmp = t
        }
        if (bmp.hasAlpha()) {
            // JPEG has no transparency: flatten onto white instead of letting transparent pixels turn black.
            val flat = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
            android.graphics.Canvas(flat).apply { drawColor(android.graphics.Color.WHITE); drawBitmap(bmp, 0f, 0f, null) }
            bmp.recycle()
            bmp = flat
        }
        val out = ByteArrayOutputStream()
        check(bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)) { "Could not compress that photo." }
        val r = Shrunk(out.toByteArray(), bmp.width, bmp.height)
        bmp.recycle()
        r
    }

    suspend fun videoInfo(ctx: Context, uri: Uri): VideoInfo = withContext(Dispatchers.IO) {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(ctx, uri)
            var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
            val frame = r.getFrameAtTime(100_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            val poster = frame?.let { f ->
                val longest = max(f.width, f.height)
                val sc = if (longest > 400) 400f / longest else 1f
                val s = if (sc < 1f) Bitmap.createScaledBitmap(f, (f.width * sc).toInt(), (f.height * sc).toInt(), true) else f
                val out = ByteArrayOutputStream()
                s.compress(Bitmap.CompressFormat.JPEG, 70, out)
                Shrunk(out.toByteArray(), s.width, s.height)
            }
            VideoInfo(w, h, poster)
        } catch (e: Exception) {
            VideoInfo(0, 0, null)
        } finally {
            runCatching { r.release() }
        }
    }
}
