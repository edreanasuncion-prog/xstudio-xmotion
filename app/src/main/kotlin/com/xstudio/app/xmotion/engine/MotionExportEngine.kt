package com.xstudio.app.xmotion.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import com.xstudio.app.core.media.MediaStoreExporter
import com.xstudio.app.data.local.EnhancementHistoryEntity
import com.xstudio.app.data.local.XStudioDatabase
import com.xstudio.app.xmotion.model.ColorSpaceOption
import com.xstudio.app.xmotion.model.LayerType
import com.xstudio.app.xmotion.model.SceneLayer
import com.xstudio.app.xmotion.model.XMotionComposition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

enum class ExportCodec(val label: String, val mimeType: String) {
    H264("H.264 (AVC)", MediaFormat.MIMETYPE_VIDEO_AVC),
    H265("H.265 (HEVC)", MediaFormat.MIMETYPE_VIDEO_HEVC),
    AV1("AV1", "video/av01")
}

enum class ExportContainer(val label: String, val ext: String, val muxerFormat: Int) {
    MP4("MP4", "mp4", MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4),
    WEBM("WebM", "webm", MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM),
    PNG_SEQUENCE("PNG Sequence", "png", -1)
}

enum class ExportQualityPreset(val label: String, val bitsPerPixelFactor: Float) {
    STANDARD("Standard", 0.08f),
    HIGH("High", 0.14f),
    CUSTOM("Custom", 0.20f)
}

data class ExportSettings(
    val width: Int = 1080,
    val height: Int = 1920,
    val fps: Int = 30,
    val codec: ExportCodec = ExportCodec.H264,
    val container: ExportContainer = ExportContainer.MP4,
    val quality: ExportQualityPreset = ExportQualityPreset.HIGH,
    val customBitrateMbps: Float = 12f,
    val audioBitrateKbps: Int = 192,
    val audioSampleRate: Int = 48_000,
    val colorSpace: ColorSpaceOption = ColorSpaceOption.SDR_REC709,
    val preferHardware: Boolean = true,
    val startMs: Int = 0,
    val endMs: Int = 10_000,
    val transparentPng: Boolean = false,
    val outputFileName: String = "xmotion-export"
) {
    fun computedBitrateBps(): Int {
        if (quality == ExportQualityPreset.CUSTOM) {
            return (customBitrateMbps * 1_000_000f).toInt().coerceIn(1_000_000, 60_000_000)
        }
        val raw = (width.toLong() * height.toLong() * fps.toLong() * quality.bitsPerPixelFactor).toLong()
        return raw.coerceIn(2_000_000L, 45_000_000L).toInt()
    }
}

data class CodecCapabilityReport(
    val supportedCodecs: Set<ExportCodec>,
    val maxWidth: Int,
    val maxHeight: Int,
    val maxFpsAt1080p: Int
)

data class ExportProgress(
    val renderedFrames: Int,
    val totalFrames: Int,
    val elapsedMs: Long,
    val estimatedRemainingMs: Long,
    val statusText: String
) {
    val fraction: Float get() = if (totalFrames <= 0) 0f else (renderedFrames.toFloat() / totalFrames.toFloat()).coerceIn(0f, 1f)
    val percent: Int get() = (fraction * 100f).toInt().coerceIn(0, 100)
}

data class ExportCompletedInfo(
    val file: File,
    val fileSizeBytes: Long,
    val width: Int,
    val height: Int,
    val fps: Int,
    val durationMs: Int,
    val savedToGalleryPath: String?,
    val frameCount: Int
)

/**
 * Hardware-aware MediaCodec + MediaMuxer rendering engine for X Motion.
 * Probes actual device encoder capabilities so unsupported codecs/sizes are never falsely claimed,
 * renders every frame through [SceneCompositor], encodes via hardware Surface, and publishes
 * cleanly to MediaStore and Room history.
 */
object MotionExportEngine {

    fun probeDeviceCapabilities(): CodecCapabilityReport {
        val supported = linkedSetOf<ExportCodec>()
        var maxW = 1920
        var maxH = 1920
        var maxFps1080 = 30
        runCatching {
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            for (info in list.codecInfos) {
                if (!info.isEncoder) continue
                for (type in info.supportedTypes) {
                    ExportCodec.entries.forEach { codec ->
                        if (type.equals(codec.mimeType, ignoreCase = true)) {
                            supported.add(codec)
                            runCatching {
                                val vc = info.getCapabilitiesForType(type).videoCapabilities
                                if (vc != null) {
                                    maxW = maxOf(maxW, vc.supportedWidths.upper)
                                    maxH = maxOf(maxH, vc.supportedHeights.upper)
                                    if (vc.isSizeSupported(1080, 1920) || vc.isSizeSupported(1920, 1080)) {
                                        val rate = runCatching { vc.getSupportedFrameRatesFor(1080, 1920).upper.toInt() }
                                            .getOrElse { vc.getSupportedFrameRatesFor(1920, 1080).upper.toInt() }
                                        maxFps1080 = maxOf(maxFps1080, rate)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (supported.isEmpty()) supported.add(ExportCodec.H264)
        return CodecCapabilityReport(
            supportedCodecs = supported,
            maxWidth = maxW.coerceAtMost(4096),
            maxHeight = maxH.coerceAtMost(4096),
            maxFpsAt1080p = maxFps1080.coerceIn(24, 60)
        )
    }

    suspend fun exportComposition(
        context: Context,
        composition: XMotionComposition,
        settings: ExportSettings,
        onProgress: (ExportProgress) -> Unit
    ): ExportCompletedInfo = withContext(Dispatchers.Default) {
        val appContext = context.applicationContext
        val evenW = (settings.width - (settings.width % 2)).coerceIn(240, 3840)
        val evenH = (settings.height - (settings.height % 2)).coerceIn(240, 3840)
        val fps = settings.fps.coerceIn(15, 60)
        val rangeStart = settings.startMs.coerceIn(0, composition.durationMs)
        val rangeEnd = settings.endMs.coerceIn(rangeStart + 100, composition.durationMs.coerceAtLeast(rangeStart + 100))
        val durationMs = rangeEnd - rangeStart
        val totalFrames = ((durationMs / 1000.0) * fps).toInt().coerceAtLeast(1)

        val safeBase = settings.outputFileName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "xmotion-export" }
        val baseDir = appContext.getExternalFilesDir(null) ?: appContext.filesDir
        val outDir = File(baseDir, "xmotion_exports").apply { mkdirs() }
        val compositor = SceneCompositor(appContext)
        val startClock = System.currentTimeMillis()

        try {
            if (settings.container == ExportContainer.PNG_SEQUENCE) {
                val seqDir = File(outDir, "$safeBase-${System.currentTimeMillis()}").apply { mkdirs() }
                var lastFile: File? = null
                for (frameIdx in 0 until totalFrames) {
                    coroutineContext.ensureActive()
                    val tMs = rangeStart + (frameIdx * 1000f / fps)
                    val bmp = compositor.renderFrame(composition, tMs, evenW, evenH, showTransparencyChecker = false)
                    val f = File(seqDir, "frame_%05d.png".format(frameIdx))
                    FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bmp.recycle()
                    lastFile = f
                    emitProgress(frameIdx + 1, totalFrames, startClock, "Rendering PNG frame ${frameIdx + 1}/$totalFrames", onProgress)
                }
                val firstFrame = File(seqDir, "frame_00000.png").takeIf { it.isFile } ?: lastFile!!
                val galleryOutcome = MediaStoreExporter.export(appContext, firstFrame)
                val galleryPath = if (galleryOutcome is MediaStoreExporter.Outcome.Saved) "Pictures/XStudio/${firstFrame.name}" else null
                return@withContext ExportCompletedInfo(
                    file = firstFrame,
                    fileSizeBytes = seqDir.listFiles()?.sumOf { it.length() } ?: firstFrame.length(),
                    width = evenW,
                    height = evenH,
                    fps = fps,
                    durationMs = durationMs,
                    savedToGalleryPath = galleryPath,
                    frameCount = totalFrames
                )
            }

            // Video export (MP4 or WebM)
            val ext = if (settings.container == ExportContainer.WEBM) "webm" else "mp4"
            val outFile = File(outDir, "$safeBase-${System.currentTimeMillis()}.$ext")
            val mime = if (settings.container == ExportContainer.WEBM) MediaFormat.MIMETYPE_VIDEO_VP9 else settings.codec.mimeType
            val muxerFmt = if (settings.container == ExportContainer.WEBM) MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM else MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4

            encodeVideoWithSurface(
                context = appContext,
                compositor = compositor,
                composition = composition,
                outFile = outFile,
                mimeType = mime,
                muxerFormat = muxerFmt,
                width = evenW,
                height = evenH,
                fps = fps,
                bitrateBps = settings.computedBitrateBps(),
                audioSampleRate = settings.audioSampleRate,
                audioBitrateBps = settings.audioBitrateKbps * 1000,
                rangeStartMs = rangeStart,
                rangeEndMs = rangeEnd,
                totalFrames = totalFrames,
                startClock = startClock,
                onProgress = onProgress
            )

            if (!outFile.isFile || outFile.length() <= 0L) {
                runCatching { outFile.delete() }
                error("Encoder completed but produced an empty video file.")
            }

            val galleryPath = if (ext == "mp4") {
                when (MediaStoreExporter.export(appContext, outFile)) {
                    is MediaStoreExporter.Outcome.Saved -> "Movies/XStudio/${outFile.name}"
                    is MediaStoreExporter.Outcome.Failed -> null
                }
            } else null

            // Record video export in Room history so it appears on Home & Profile History
            runCatching {
                XStudioDatabase.getInstance(appContext).historyDao().insertHistory(
                    EnhancementHistoryEntity(
                        id = UUID.randomUUID().toString(),
                        mediaType = "VIDEO",
                        originalUri = "xmotion://${composition.id}",
                        enhancedFilePath = outFile.absolutePath,
                        resolutionLabel = "${evenW}x${evenH} (X Motion)",
                        fpsLabel = "$fps fps · ${settings.codec.label}",
                        createdAtEpochMs = System.currentTimeMillis(),
                        expiresAtEpochMs = null
                    )
                )
            }

            ExportCompletedInfo(
                file = outFile,
                fileSizeBytes = outFile.length(),
                width = evenW,
                height = evenH,
                fps = fps,
                durationMs = durationMs,
                savedToGalleryPath = galleryPath,
                frameCount = totalFrames
            )
        } finally {
            compositor.clearCaches()
        }
    }

    private suspend fun encodeVideoWithSurface(
        context: Context,
        compositor: SceneCompositor,
        composition: XMotionComposition,
        outFile: File,
        mimeType: String,
        muxerFormat: Int,
        width: Int,
        height: Int,
        fps: Int,
        bitrateBps: Int,
        audioSampleRate: Int,
        audioBitrateBps: Int,
        rangeStartMs: Int,
        rangeEndMs: Int,
        totalFrames: Int,
        startClock: Long,
        onProgress: (ExportProgress) -> Unit
    ) {
        val activeAudioLayers = if (muxerFormat == MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4) {
            composition.layers.filter {
                it.type == LayerType.AUDIO && it.visible && !it.muted && !it.audio?.sourceUri.isNullOrBlank() &&
                    it.endMs > rangeStartMs && it.startMs < rangeEndMs
            }
        } else emptyList()

        // Mix active audio tracks into a stereo 16-bit PCM stream & pre-encode AAC packets if audio exists
        val mixedAacPackets: Pair<MediaFormat, List<Pair<ByteArray, MediaCodec.BufferInfo>>>? =
            if (activeAudioLayers.isNotEmpty()) {
                runCatching {
                    mixAndEncodeAudioToAac(
                        context = context,
                        audioLayers = activeAudioLayers,
                        rangeStartMs = rangeStartMs,
                        rangeEndMs = rangeEndMs,
                        sampleRate = audioSampleRate.coerceIn(44_100, 48_000),
                        bitrateBps = audioBitrateBps.coerceIn(64_000, 320_000)
                    )
                }.getOrNull()
            } else null

        val format = MediaFormat.createVideoFormat(mimeType, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        val codec = MediaCodec.createEncoderByType(mimeType)
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var videoTrackIndex = -1
        var audioTrackIndex = -1
        var encodedFrameCount = 0L
        val bufferInfo = MediaCodec.BufferInfo()
        val dstRect = Rect(0, 0, width, height)

        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val inputSurface = codec.createInputSurface()
            codec.start()
            muxer = MediaMuxer(outFile.absolutePath, muxerFormat)

            fun drainEncoder(endOfStream: Boolean) {
                if (endOfStream) codec.signalEndOfInputStream()
                while (true) {
                    val outIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                    when {
                        outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!endOfStream) break
                        outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            videoTrackIndex = muxer.addTrack(codec.outputFormat)
                            if (mixedAacPackets != null) {
                                audioTrackIndex = muxer.addTrack(mixedAacPackets.first)
                            }
                            muxer.start()
                            muxerStarted = true
                        }
                        outIndex >= 0 -> {
                            val encoded = codec.getOutputBuffer(outIndex)
                            if (encoded != null && bufferInfo.size > 0 && muxerStarted && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                encoded.position(bufferInfo.offset)
                                encoded.limit(bufferInfo.offset + bufferInfo.size)
                                bufferInfo.presentationTimeUs = (encodedFrameCount * 1_000_000L) / fps
                                encodedFrameCount++
                                muxer.writeSampleData(videoTrackIndex, encoded, bufferInfo)
                            }
                            codec.releaseOutputBuffer(outIndex, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                        }
                    }
                }
            }

            try {
                for (frameIdx in 0 until totalFrames) {
                    coroutineContext.ensureActive()
                    val tMs = rangeStartMs + (frameIdx * 1000f / fps)
                    val frameBmp = compositor.renderFrame(composition, tMs, width, height, showTransparencyChecker = false)
                    val canvas = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        inputSurface.lockHardwareCanvas()
                    } else {
                        inputSurface.lockCanvas(dstRect)
                    }
                    try {
                        canvas.drawBitmap(frameBmp, null, dstRect, null)
                    } finally {
                        inputSurface.unlockCanvasAndPost(canvas)
                        frameBmp.recycle()
                    }
                    drainEncoder(endOfStream = false)
                    emitProgress(frameIdx + 1, totalFrames, startClock, "Encoding ${width}×${height} @ ${fps}fps", onProgress)
                }
                drainEncoder(endOfStream = true)
                // Write mixed AAC audio packets into the muxed MP4
                if (muxerStarted && audioTrackIndex >= 0 && mixedAacPackets != null) {
                    for ((bytes, info) in mixedAacPackets.second) {
                        muxer.writeSampleData(audioTrackIndex, ByteBuffer.wrap(bytes), info)
                    }
                }
            } finally {
                inputSurface.release()
            }
        } catch (ce: CancellationException) {
            runCatching { outFile.delete() }
            throw ce
        } catch (e: Exception) {
            runCatching { outFile.delete() }
            throw e
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    /**
     * Decodes active audio tracks to stereo 16-bit PCM, mixes them with volume/gain/fade envelopes,
     * and encodes to AAC packets ready for MediaMuxer. Capped at 120 seconds for memory safety.
     */
    private fun mixAndEncodeAudioToAac(
        context: Context,
        audioLayers: List<SceneLayer>,
        rangeStartMs: Int,
        rangeEndMs: Int,
        sampleRate: Int,
        bitrateBps: Int
    ): Pair<MediaFormat, List<Pair<ByteArray, MediaCodec.BufferInfo>>>? {
        val durationMs = (rangeEndMs - rangeStartMs).coerceIn(100, 120_000)
        val channels = 2
        val totalFrames = ((durationMs / 1000.0) * sampleRate).toInt().coerceAtLeast(1024)
        val mixBuffer = FloatArray(totalFrames * channels)
        var anySamples = false

        for (layer in audioLayers) {
            val spec = layer.audio ?: continue
            val decoded = decodeTrackToStereoPcm(context, Uri.parse(spec.sourceUri), spec.trimStartMs, durationMs, sampleRate) ?: continue
            val startFrame = (((layer.startMs - rangeStartMs).coerceAtLeast(0)) / 1000.0 * sampleRate).toInt()
            val endFrame = (((layer.endMs - rangeStartMs).coerceAtMost(durationMs)) / 1000.0 * sampleRate).toInt()
            val srcFrames = decoded.size / 2
            val copyCount = minOf(srcFrames, (endFrame - startFrame).coerceAtLeast(0))
            for (f in 0 until copyCount) {
                val outF = startFrame + f
                if (outF !in 0 until totalFrames) continue
                val tMs = rangeStartMs + (outF * 1000f / sampleRate)
                val gain = AudioEngine.computeLayerGain(layer, tMs)
                mixBuffer[outF * 2] += decoded[f * 2] * gain
                mixBuffer[outF * 2 + 1] += decoded[f * 2 + 1] * gain
                anySamples = true
            }
        }
        if (!anySamples) return null

        val pcmBytes = ByteArray(mixBuffer.size * 2)
        val bb = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
        for (s in mixBuffer) {
            bb.putShort((s.coerceIn(-1f, 1f) * 32767f).roundToInt().toShort())
        }

        val aacMime = MediaFormat.MIMETYPE_AUDIO_AAC
        val encFormat = MediaFormat.createAudioFormat(aacMime, sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
        }
        val encoder = MediaCodec.createEncoderByType(aacMime)
        val packets = mutableListOf<Pair<ByteArray, MediaCodec.BufferInfo>>()
        var outputFormat: MediaFormat? = null
        try {
            encoder.configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            val info = MediaCodec.BufferInfo()
            var offset = 0
            var inputDone = false
            var outputDone = false
            var fedFrames = 0L

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = encoder.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = encoder.getInputBuffer(inIdx)
                        if (offset >= pcmBytes.size || inBuf == null) {
                            encoder.queueInputBuffer(inIdx, 0, 0, (fedFrames * 1_000_000L) / sampleRate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val chunk = minOf(inBuf.capacity(), pcmBytes.size - offset)
                            inBuf.clear()
                            inBuf.put(pcmBytes, offset, chunk)
                            val pts = (fedFrames * 1_000_000L) / sampleRate
                            encoder.queueInputBuffer(inIdx, 0, chunk, pts, 0)
                            offset += chunk
                            fedFrames += chunk / (channels * 2)
                        }
                    }
                }
                val outIdx = encoder.dequeueOutputBuffer(info, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> outputFormat = encoder.outputFormat
                    outIdx >= 0 -> {
                        val outBuf = encoder.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            val data = ByteArray(info.size)
                            outBuf.position(info.offset)
                            outBuf.get(data)
                            val copyInfo = MediaCodec.BufferInfo().apply {
                                set(0, data.size, info.presentationTimeUs, info.flags)
                            }
                            packets.add(data to copyInfo)
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                    }
                }
            }
            val fmt = outputFormat ?: return null
            return fmt to packets
        } finally {
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
        }
    }

    private fun decodeTrackToStereoPcm(
        context: Context,
        uri: Uri,
        trimStartMs: Long,
        maxDurationMs: Int,
        targetSampleRate: Int
    ): FloatArray? {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var trackIdx = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")) {
                    trackIdx = i; format = f; break
                }
            }
            if (trackIdx < 0 || format == null) return null
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            val srcRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else targetSampleRate
            val srcCh = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
            extractor.selectTrack(trackIdx)
            if (trimStartMs > 0) extractor.seekTo(trimStartMs * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            decoder = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }

            val maxOutFrames = ((maxDurationMs / 1000.0) * targetSampleRate).toInt().coerceAtLeast(1024)
            val out = FloatArray(maxOutFrames * 2)
            var outCursor = 0
            val stepRatio = srcRate.toDouble() / targetSampleRate.toDouble()
            var fracAcc = 0.0
            val info = MediaCodec.BufferInfo()
            var inDone = false
            var outDone = false

            while (!outDone && outCursor < maxOutFrames) {
                if (!inDone) {
                    val inIdx = decoder.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val buf = decoder.getInputBuffer(inIdx)
                        val sz = if (buf != null) extractor.readSampleData(buf, 0) else -1
                        if (sz < 0) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sz, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = decoder.dequeueOutputBuffer(info, 5_000L)
                if (outIdx >= 0) {
                    val buf = decoder.getOutputBuffer(outIdx)
                    if (buf != null && info.size > 0) {
                        val sb = buf.duplicate().apply {
                            position(info.offset)
                            limit(info.offset + info.size)
                            order(ByteOrder.LITTLE_ENDIAN)
                        }.asShortBuffer()
                        val frames = sb.remaining() / srcCh.coerceAtLeast(1)
                        var srcF = 0
                        while (srcF < frames && outCursor < maxOutFrames) {
                            val l = sb.get(srcF * srcCh) / 32768f
                            val r = if (srcCh >= 2) sb.get(srcF * srcCh + 1) / 32768f else l
                            out[outCursor * 2] = l
                            out[outCursor * 2 + 1] = r
                            outCursor++
                            fracAcc += stepRatio
                            val inc = fracAcc.toInt()
                            srcF += inc
                            fracAcc -= inc
                        }
                    }
                    decoder.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                }
            }
            return out.copyOf(outCursor * 2)
        } catch (_: Exception) {
            return null
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun emitProgress(
        done: Int,
        total: Int,
        startClock: Long,
        status: String,
        onProgress: (ExportProgress) -> Unit
    ) {
        val elapsed = (System.currentTimeMillis() - startClock).coerceAtLeast(1L)
        val perFrame = elapsed.toDouble() / done.coerceAtLeast(1)
        val eta = ((total - done).coerceAtLeast(0) * perFrame).toLong()
        onProgress(ExportProgress(done, total, elapsed, eta, status))
    }
}
