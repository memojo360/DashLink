package dev.caraalink.aa

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.util.Log
import android.view.Surface
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * H.264 Annex-B decoder for Android Auto video-channel payloads.
 * Codec configuration (SPS/PPS) and picture access units must be queued with
 * different MediaCodec flags. This also guards against lost input slots and
 * oversized access units when the head unit negotiates a larger frame size.
 */
class AaVideoDecoder(private val width: Int, private val height: Int) {
    private var codec: MediaCodec? = null
    private var thread: HandlerThread? = null
    private var freeInputs = LinkedBlockingQueue<Int>()
    @Volatile private var inputFrames = 0L
    @Volatile private var outputFrames = 0L
    @Volatile private var codecConfigBuffers = 0L
    @Volatile private var renderedFrames = 0L

    @Synchronized
    fun start(surface: Surface) {
        stop()
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, (width * height).coerceAtLeast(1024 * 1024))
        }
        val c = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            c.codecInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                .isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_LowLatency)
        ) {
            format.setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
        }
        val inputs = LinkedBlockingQueue<Int>()
        val t = HandlerThread("AaVideoDecoder", Process.THREAD_PRIORITY_URGENT_DISPLAY).also { it.start() }
        c.setOnFrameRenderedListener({ _, presentationTimeUs, nanoTime ->
            val count = ++renderedFrames
            if (count <= 5 || count % 60L == 0L) {
                Log.i(TAG, "DIAG frame-rendered callback #" + count + " ptsUs=" + presentationTimeUs + " nanoTime=" + nanoTime)
            }
        }, Handler(t.looper))
        c.setCallback(object : MediaCodec.Callback() {
            override fun onInputBufferAvailable(codec: MediaCodec, index: Int) { inputs.offer(index) }
            override fun onOutputBufferAvailable(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
                val count = ++outputFrames
                if (count <= 5 || count % 60L == 0L) {
                    Log.i(TAG, "DIAG output#$count size=${info.size} ptsUs=${info.presentationTimeUs} flags=${info.flags} surfaceValid=${surface.isValid}")
                }
                runCatching { codec.releaseOutputBuffer(index, true) }.onFailure { Log.e(TAG, "DIAG releaseOutputBuffer failed at output#$count", it) }
            }
            override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) {
                Log.e(TAG, "decoder error: \${e.diagnosticInfo}; recoverable=\${e.isRecoverable}; transient=\${e.isTransient}", e)
            }
            override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) {
                Log.i(TAG, "DIAG decoder output format changed: $format")
            }
        }, Handler(t.looper))
        try {
            c.configure(format, surface, null, 0)
            c.start()
        } catch (e: Exception) {
            runCatching { c.release() }
            t.quitSafely()
            throw e
        }
        codec = c
        thread = t
        freeInputs = inputs
        Log.i(TAG, "decoder started: \${c.name} \${width}x\${height}")
    }

    @Synchronized
    fun feed(timestampUs: Long, nal: ByteArray) {
        val c = codec ?: return
        if (nal.isEmpty()) return
        dev.caraalink.diagnostics.PerfStats.recordAaFrame(nal.size)
        var index: Int? = null
        try {
            val inputIndex = freeInputs.poll(30, TimeUnit.MILLISECONDS) ?: run {
                dev.caraalink.diagnostics.PerfStats.aaDecoderMisses++
                return
            }
            index = inputIndex
            val buffer = c.getInputBuffer(inputIndex)
            if (buffer == null) {
                freeInputs.offer(inputIndex)
                index = null
                return
            }
            buffer.clear()
            if (nal.size > buffer.remaining()) {
                Log.w(TAG, "dropping oversized H.264 input \${nal.size}B (codec buffer \${buffer.remaining()}B)")
                c.queueInputBuffer(inputIndex, 0, 0, timestampUs, 0)
                index = null
                return
            }
            buffer.put(nal)
            val config = isCodecConfig(nal)
            if (config) codecConfigBuffers++ else inputFrames++
            val count = if (config) codecConfigBuffers else inputFrames
            if (count <= 5 || count % 60L == 0L) Log.i(TAG, "DIAG input config=$config count=$count bytes=${nal.size} tsUs=$timestampUs surfaceValid=${runCatching { c.outputFormat }.isSuccess}")
            c.queueInputBuffer(index, 0, nal.size, timestampUs,
                if (config) MediaCodec.BUFFER_FLAG_CODEC_CONFIG else 0)
            index = null
            if (config) Log.i(TAG, "submitted H.264 codec configuration (\${nal.size}B)")
        } catch (e: Exception) {
            val failedIndex = index
            if (failedIndex != null) runCatching { c.queueInputBuffer(failedIndex, 0, 0, timestampUs, 0) }
            Log.w(TAG, "feed failed (\${nal.size}B)", e)
        }
    }

    @Synchronized
    fun stop() {
        codec?.let {
            runCatching { it.stop() }
            runCatching { it.release() }
        }
        codec = null
        thread?.quitSafely()
        thread = null
        freeInputs.clear()
    }

    /** True for an Annex-B buffer containing SPS/PPS and no picture slice. */
    private fun isCodecConfig(data: ByteArray): Boolean {
        var hasParameterSet = false
        var hasPicture = false
        var i = 0
        while (i < data.size - 3) {
            val headerAt = when {
                i + 3 < data.size && data[i] == 0.toByte() && data[i + 1] == 0.toByte() &&
                    data[i + 2] == 0.toByte() && data[i + 3] == 1.toByte() -> i + 4
                data[i] == 0.toByte() && data[i + 1] == 0.toByte() && data[i + 2] == 1.toByte() -> i + 3
                else -> { i++; continue }
            }
            if (headerAt < data.size) {
                when (data[headerAt].toInt() and 0x1F) {
                    7, 8 -> hasParameterSet = true
                    in 1..5 -> hasPicture = true
                }
            }
            i = headerAt + 1
        }
        return hasParameterSet && !hasPicture
    }

    private companion object { const val TAG = "AaVideoDecoder" }
}
