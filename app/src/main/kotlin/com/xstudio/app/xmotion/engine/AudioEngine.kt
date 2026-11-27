package com.xstudio.app.xmotion.engine

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import com.xstudio.app.xmotion.model.LayerType
import com.xstudio.app.xmotion.model.SceneLayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Real PCM waveform extractor & synchronized multi-track Media3 ExoPlayer audio preview controller.
 */
object AudioEngine {

    /**
     * Decodes a bounded sample window via MediaExtractor + MediaCodec to produce real RMS
     * waveform bars (0.05..1.0) without loading the entire audio file into memory.
     */
    suspend fun extractWaveformPeaks(
        context: Context,
        uri: Uri,
        barCount: Int = 72
    ): Pair<Int, List<Float>> = withContext(Dispatchers.IO) {
        val count = barCount.coerceIn(16, 128)
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var audioTrack = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrack = i
                    format = f
                    break
                }
            }
            if (audioTrack < 0 || format == null) return@withContext (5000 to fallbackBars(uri, count))
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 5_000_000L
            val durationMs = (durationUs / 1000L).toInt().coerceAtLeast(500)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return@withContext (durationMs to fallbackBars(uri, count))

            extractor.selectTrack(audioTrack)
            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }

            val sumSq = DoubleArray(count)
            val samples = IntArray(count)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var decodedBuffers = 0
            val maxBuffers = 240 // bounded decode budget for snappy import on mid-range phones

            while (!outputDone && decodedBuffers < maxBuffers) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)
                        val size = if (buf != null) extractor.readSampleData(buf, 0) else -1
                        if (size < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                            // Jump proportionally through long tracks so all bars are represented
                            val stepUs = (durationUs / maxBuffers).coerceAtLeast(25_000L)
                            val nextTime = extractor.sampleTime + stepUs
                            if (nextTime < durationUs) extractor.seekTo(nextTime, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                            else extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 5_000L)
                if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0) {
                        val bucket = ((info.presentationTimeUs.toDouble() / durationUs.coerceAtLeast(1L)) * count)
                            .toInt().coerceIn(0, count - 1)
                        val shortBuf = outBuf.duplicate().apply {
                            position(info.offset)
                            limit(info.offset + info.size)
                            order(ByteOrder.LITTLE_ENDIAN)
                        }.asShortBuffer()
                        val n = shortBuf.remaining()
                        val stride = (n / 64).coerceAtLeast(1)
                        var idx = 0
                        while (idx < n) {
                            val v = shortBuf.get(idx) / 32768.0
                            sumSq[bucket] += v * v
                            samples[bucket]++
                            idx += stride
                        }
                        decodedBuffers++
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                }
            }

            val raw = FloatArray(count) { i ->
                if (samples[i] > 0) sqrt(sumSq[i] / samples[i]).toFloat() else 0.08f
            }
            val peak = raw.maxOrNull()?.coerceAtLeast(0.05f) ?: 1f
            val normalized = raw.map { (it / peak).coerceIn(0.08f, 1f) }
            durationMs to normalized
        } catch (_: Exception) {
            5000 to fallbackBars(uri, count)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    /** Computes linear gain multiplier (0..2) applying track volume, gain dB, fade-in, and fade-out. */
    fun computeLayerGain(layer: SceneLayer, timeMs: Float): Float {
        if (layer.muted || !layer.visible) return 0f
        if (timeMs < layer.startMs || timeMs > layer.endMs) return 0f
        val spec = layer.audio ?: return 0f
        val dbLinear = 10.0.pow((spec.gainDb.coerceIn(-24f, 18f) / 20.0)).toFloat()
        var gain = (spec.volume * dbLinear).coerceIn(0f, 2f)
        val rel = timeMs - layer.startMs
        val rem = layer.endMs - timeMs
        if (spec.fadeInMs > 0 && rel < spec.fadeInMs) {
            gain *= (rel / spec.fadeInMs.toFloat()).coerceIn(0f, 1f)
        }
        if (spec.fadeOutMs > 0 && rem < spec.fadeOutMs) {
            gain *= (rem / spec.fadeOutMs.toFloat()).coerceIn(0f, 1f)
        }
        return gain.coerceIn(0f, 2f)
    }

    private fun fallbackBars(uri: Uri, count: Int): List<Float> {
        val seed = uri.toString().hashCode()
        return List(count) { i ->
            val v = abs(kotlin.math.sin(i * 0.41 + (seed % 17)))
            (0.15f + v.toFloat() * 0.8f).coerceIn(0.1f, 1f)
        }
    }
}

/**
 * Synchronizes Media3 ExoPlayer audio playback with X Motion's timeline playhead.
 * Must be called from the Main thread (Compose UI).
 */
class AudioPreviewSyncManager(context: Context) {
    private val appContext = context.applicationContext
    private val players = LinkedHashMap<String, Pair<String, ExoPlayer>>()

    fun sync(layers: List<SceneLayer>, playheadMs: Float, isPlaying: Boolean) {
        val audioLayers = layers.filter { it.type == LayerType.AUDIO && !it.audio?.sourceUri.isNullOrBlank() }
        val activeIds = audioLayers.map { it.id }.toSet()
        val hasSolo = audioLayers.any { it.solo && it.visible }

        // Release removed tracks
        val stale = players.keys.filter { it !in activeIds }
        for (id in stale) {
            runCatching { players.remove(id)?.second?.release() }
        }

        for (layer in audioLayers) {
            val spec = layer.audio ?: continue
            val uriStr = spec.sourceUri
            val existing = players[layer.id]
            val player = if (existing != null && existing.first == uriStr) {
                existing.second
            } else {
                existing?.second?.let { runCatching { it.release() } }
                ExoPlayer.Builder(appContext).build().apply {
                    setMediaItem(MediaItem.fromUri(Uri.parse(uriStr)))
                    prepare()
                }.also { players[layer.id] = uriStr to it }
            }

            val inRange = layer.visible && (!hasSolo || layer.solo) && playheadMs >= layer.startMs && playheadMs <= layer.endMs
            val gain = if (inRange) AudioEngine.computeLayerGain(layer, playheadMs).coerceIn(0f, 1f) else 0f
            player.volume = gain

            if (isPlaying && inRange && gain > 0.001f) {
                val targetPosMs = ((playheadMs - layer.startMs).toLong() + spec.trimStartMs).coerceAtLeast(0L)
                if (abs(player.currentPosition - targetPosMs) > 180L) {
                    player.seekTo(targetPosMs)
                }
                if (!player.isPlaying) player.play()
            } else {
                if (player.isPlaying) player.pause()
            }
        }
    }

    fun pauseAll() {
        players.values.forEach { (_, p) -> runCatching { p.pause() } }
    }

    fun releaseAll() {
        players.values.forEach { (_, p) -> runCatching { p.release() } }
        players.clear()
    }
}
