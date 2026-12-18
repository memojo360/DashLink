package dev.caraalink.video

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicLong

/**
 * Diagnostic loopback: feeds the encoder's H.264 output into a second decoder
 * and samples decoded luma directly from MediaCodec output images.
 * It does not use an ImageReader output Surface, which triggered native
 * crashes on the Samsung decoder during the previous diagnostic build.
 */
internal class EncodedFrameVerifier(
    private val width: Int,
    private val height: Int,
    private val log: (String) -> Unit,
) {
    private data class Encoded(val bytes: ByteArray, val ptsUs: Long, val config: Boolean)

    private val thread = HandlerThread("EncodedFrameVerifier", Process.THREAD_PRIORITY_DISPLAY).also { it.start() }
    private val handler = Handler(thread.looper)
    private val pending = LinkedBlockingQueue<Encoded>()
    private val inputIndices = LinkedBlockingQueue<Int>()
    private val decodedImages = AtomicLong(0)
    private var decoder: MediaCodec? = null
    @Volatile private var stopped = false
    private var submitted = 0L
    private var dropped = 0L

    fun start() {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, (width * height).coerceAtLeast(1024 * 1024))
        }
        val codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        decoder = codec
        codec.setCallback(object : MediaCodec.Callback() {
            override fun onInputBufferAvailable(codec: MediaCodec, index: Int) {
                inputIndices.offer(index)
                pump()
            }

            override fun onOutputBufferAvailable(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
                try {
                    val image = codec.getOutputImage(index)
                    if (image != null) {
                        image.use {
                            val plane = it.planes.firstOrNull()
                            if (plane != null) {
                                val data = plane.buffer
                                val rowStride = plane.rowStride
                                val pixelStride = plane.pixelStride
                                var minY = 255
                                var maxY = 0
                                var sumY = 0L
                                var samples = 0
                                val xs = intArrayOf(width / 8, width / 4, width / 2, width * 3 / 4, width * 7 / 8)
                                val ys = intArrayOf(height / 8, height / 4, height / 2, height * 3 / 4, height * 7 / 8)
                                for (y in ys) for (x in xs) {
                                    val offset = y * rowStride + x * pixelStride
                                    if (offset >= 0 && offset < data.limit()) {
                                        val value = data.get(offset).toInt() and 0xFF
                                        minY = minOf(minY, value)
                                        maxY = maxOf(maxY, value)
                                        sumY += value
                                        samples++
                                    }
                                }
                                val count = decodedImages.incrementAndGet()
                                val avg = if (samples > 0) sumY / samples else -1
                                if (count <= 5 || count % 30L == 0L) {
                                    log("DIAG encoded-loopback decodedImage#$count size=${it.width}x${it.height} yMin=$minY yMax=$maxY yAvg=$avg samples=$samples lumaRange=${maxY - minY}")
                                }
                            }
                        }
                    } else {
                        log("DIAG encoded-loopback getOutputImage returned null")
                    }
                } catch (e: Exception) {
                    log("DIAG encoded-loopback image sampling failed: $e")
                } finally {
                    runCatching { codec.releaseOutputBuffer(index, false) }
                        .onFailure { log("DIAG encoded-loopback releaseOutputBuffer failed: $it") }
                }
            }

            override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) {
                log("DIAG encoded-loopback decoder error diagnostic=${e.diagnosticInfo} recoverable=${e.isRecoverable} transient=${e.isTransient}")
            }

            override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) {
                log("DIAG encoded-loopback output format: $format")
            }
        }, handler)
        codec.configure(format, null, null, 0)
        codec.start()
        log("DIAG encoded-loopback started decoder=${codec.name} size=${width}x$height output=MediaCodecImage")
    }

    fun feed(ptsUs: Long, bytes: ByteArray, isConfig: Boolean, isKey: Boolean) {
        if (stopped || bytes.isEmpty()) return
        if (pending.size >= 90 && !isConfig) {
            dropped++
            if (dropped <= 5 || dropped % 60L == 0L) log("DIAG encoded-loopback dropped queued frame count=$dropped pending=${pending.size}")
            return
        }
        if (isConfig) log("DIAG encoded-loopback received codec-config bytes=${bytes.size}")
        else if (isKey) log("DIAG encoded-loopback received keyframe bytes=${bytes.size} ptsUs=$ptsUs")
        pending.offer(Encoded(bytes.copyOf(), ptsUs, isConfig))
        handler.post { pump() }
    }

    private fun pump() {
        if (stopped) return
        val codec = decoder ?: return
        while (true) {
            val index = inputIndices.poll() ?: return
            val item = pending.poll()
            if (item == null) {
                inputIndices.offer(index)
                return
            }
            try {
                val buffer = codec.getInputBuffer(index)
                if (buffer == null || item.bytes.size > buffer.capacity()) {
                    dropped++
                    log("DIAG encoded-loopback cannot queue frame bytes=${item.bytes.size} inputCapacity=${buffer?.capacity()}")
                    codec.queueInputBuffer(index, 0, 0, item.ptsUs, 0)
                    continue
                }
                buffer.clear()
                buffer.put(item.bytes)
                val flags = if (item.config) MediaCodec.BUFFER_FLAG_CODEC_CONFIG else 0
                codec.queueInputBuffer(index, 0, item.bytes.size, item.ptsUs, flags)
                submitted++
                if (submitted <= 5 || submitted % 60L == 0L) {
                    log("DIAG encoded-loopback submitted#$submitted bytes=${item.bytes.size} config=${item.config} ptsUs=${item.ptsUs} pending=${pending.size}")
                }
            } catch (e: Exception) {
                log("DIAG encoded-loopback input failed: $e")
                return
            }
        }
    }

    fun stop() {
        if (stopped) return
        stopped = true
        handler.post {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            decoder = null
            thread.quitSafely()
        }
    }
}
