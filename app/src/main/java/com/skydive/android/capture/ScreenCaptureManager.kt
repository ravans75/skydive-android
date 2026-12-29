package com.skydive.android.capture

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import android.util.Base64
import com.skydive.android.accessibility.SkydiveAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicReference

/**
 * Pure JVM sizing & throttle helper for live video screen share (unit-testable).
 */
object LiveStreamConfig {
    fun computeScaledSize(srcW: Int, srcH: Int, maxSidePx: Int): Pair<Int, Int> {
        val safeW = srcW.coerceAtLeast(1)
        val safeH = srcH.coerceAtLeast(1)
        val safeMax = maxSidePx.coerceIn(240, 1920)
        val longest = maxOf(safeW, safeH)
        if (longest <= safeMax) return safeW to safeH
        val scale = safeMax.toFloat() / longest.toFloat()
        return (safeW * scale).toInt().coerceAtLeast(1) to (safeH * scale).toInt().coerceAtLeast(1)
    }

    fun minFrameIntervalMs(targetFps: Int): Long {
        val safeFps = targetFps.coerceIn(1, 10)
        return (1000L / safeFps).coerceAtLeast(100L)
    }
}

/**
 * Live Video Screen Share manager backed by Android MediaProjection -> VirtualDisplay -> ImageReader
 * running on a dedicated HandlerThread ring buffer.
 *
 * Benefits over one-shot Accessibility screenshots:
 * - Zero screenshot rate-limit errors (ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT)
 * - Live real-time frame preview directly in Cockpit
 * - Instant zero-latency latest-frame access for the Skydive agent loop
 * - Android 14+ compliant (Callback registered before VirtualDisplay; handles resize & stop)
 */
class ScreenCaptureManager(private val appContext: Context) {

    private var streamThread: HandlerThread? = null
    private var streamHandler: Handler? = null
    private var activeProjection: MediaProjection? = null
    private var mirroredDisplay: VirtualDisplay? = null
    private var frameReader: ImageReader? = null

    private val latestFrameRef = AtomicReference<Bitmap?>(null)

    @Volatile
    private var targetFps: Int = 2

    @Volatile
    private var maxStreamDimension: Int = 720

    @Volatile
    private var lastProcessedMs: Long = 0L

    private var fpsWindowStartMs: Long = 0L
    private var fpsFrameCount: Int = 0

    private val _projectionReady = MutableStateFlow(false)
    val hasMediaProjection: StateFlow<Boolean> = _projectionReady.asStateFlow()

    private val _streamFps = MutableStateFlow(0f)
    val streamFps: StateFlow<Float> = _streamFps.asStateFlow()

    private val _streamResolution = MutableStateFlow("")
    val streamResolution: StateFlow<String> = _streamResolution.asStateFlow()

    private val _streamError = MutableStateFlow<String?>(null)
    val streamError: StateFlow<String?> = _streamError.asStateFlow()

    private val _livePreviewFrame = MutableStateFlow<Bitmap?>(null)
    val livePreviewFrame: StateFlow<Bitmap?> = _livePreviewFrame.asStateFlow()

    private val _lastFrameTimestampMs = MutableStateFlow(0L)
    val lastFrameTimestampMs: StateFlow<Long> = _lastFrameTimestampMs.asStateFlow()

    fun configure(fps: Int, maxDim: Int) {
        targetFps = fps.coerceIn(1, 5)
        maxStreamDimension = maxDim.coerceIn(480, 1280)
    }

    fun reportError(message: String) {
        _streamError.value = message
    }

    fun beginProjection(
        resultCode: Int,
        consentIntent: Intent,
        widthPx: Int,
        heightPx: Int,
        dpi: Int,
        fps: Int = targetFps,
        maxDim: Int = maxStreamDimension
    ) {
        endProjection()
        configure(fps, maxDim)
        _streamError.value = null

        val projectionService = appContext.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val session = runCatching {
            projectionService.getMediaProjection(resultCode, consentIntent)
        }.getOrElse { err ->
            _streamError.value = "Could not start live screen share: ${err.message}"
            return
        } ?: run {
            _streamError.value = "Screen share permission was rejected by Android."
            return
        }

        val thread = HandlerThread("SkydiveVideoStream").apply { start() }
        val handler = Handler(thread.looper)
        streamThread = thread
        streamHandler = handler

        val (streamW, streamH) = LiveStreamConfig.computeScaledSize(widthPx, heightPx, maxStreamDimension)
        val scaledDpi = ((dpi.toFloat() * streamW) / widthPx.coerceAtLeast(1)).toInt().coerceAtLeast(120)

        // Android 14+ requires registering callback BEFORE createVirtualDisplay()
        session.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                endProjection()
            }

            override fun onCapturedContentResize(width: Int, height: Int) {
                val (nw, nh) = LiveStreamConfig.computeScaledSize(width, height, maxStreamDimension)
                _streamResolution.value = "${nw}x${nh}"
            }
        }, handler)

        val reader = ImageReader.newInstance(streamW, streamH, PixelFormat.RGBA_8888, 3)
        reader.setOnImageAvailableListener({ r -> onNewVideoFrame(r) }, handler)

        val display = runCatching {
            session.createVirtualDisplay(
                VIRTUAL_DISPLAY_NAME,
                streamW,
                streamH,
                scaledDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                handler
            )
        }.getOrElse { err ->
            reader.close()
            session.stop()
            thread.quitSafely()
            _streamError.value = "VirtualDisplay failed: ${err.message}"
            return
        }

        activeProjection = session
        frameReader = reader
        mirroredDisplay = display
        fpsWindowStartMs = System.currentTimeMillis()
        fpsFrameCount = 0
        _streamResolution.value = "${streamW}x${streamH}"
        _projectionReady.value = true
    }

    fun endProjection() {
        runCatching { frameReader?.setOnImageAvailableListener(null, null) }
        runCatching { mirroredDisplay?.release() }
        runCatching { frameReader?.close() }
        runCatching { activeProjection?.stop() }
        runCatching { streamThread?.quitSafely() }
        mirroredDisplay = null
        frameReader = null
        activeProjection = null
        streamThread = null
        streamHandler = null
        latestFrameRef.set(null)
        _livePreviewFrame.value = null
        _streamFps.value = 0f
        _streamResolution.value = ""
        _projectionReady.value = false
    }

    /**
     * Encodes the freshest frame from the live video stream (instant, zero screenshot popup/cooldown).
     * Falls back to AccessibilityService.takeScreenshot() only when live video share isn't active.
     */
    suspend fun grabJpegBase64(maxSidePx: Int, qualityPercent: Int): String? =
        withContext(Dispatchers.IO) {
            val frameFromStream = latestFrameRef.get()?.let { bmp ->
                runCatching { bmp.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
            }

            val sourceBitmap = frameFromStream
                ?: SkydiveAccessibilityService.instance?.takeScreenBitmap()
                ?: run {
                    SkydiveAccessibilityService.lastError.value?.let { err ->
                        if (!_projectionReady.value) _streamError.value = err
                    }
                    return@withContext null
                }

            val (tw, th) = LiveStreamConfig.computeScaledSize(sourceBitmap.width, sourceBitmap.height, maxSidePx)
            val resized = if (tw == sourceBitmap.width && th == sourceBitmap.height) {
                sourceBitmap
            } else {
                Bitmap.createScaledBitmap(sourceBitmap, tw, th, true)
            }
            try {
                ByteArrayOutputStream().use { stream ->
                    resized.compress(Bitmap.CompressFormat.JPEG, qualityPercent.coerceIn(30, 95), stream)
                    Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
                }
            } finally {
                if (resized !== sourceBitmap) resized.recycle()
                sourceBitmap.recycle()
            }
        }

    private fun onNewVideoFrame(reader: ImageReader) {
        val frame: Image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return
        val now = System.currentTimeMillis()
        if (now - lastProcessedMs < LiveStreamConfig.minFrameIntervalMs(targetFps)) {
            frame.close()
            return
        }
        lastProcessedMs = now

        val decoded = frame.use { img ->
            val plane = img.planes.firstOrNull() ?: return
            val bytesPerPixel = plane.pixelStride.coerceAtLeast(1)
            val extraBytes = plane.rowStride - bytesPerPixel * img.width
            val paddedWidth = img.width + extraBytes / bytesPerPixel
            val raw = Bitmap.createBitmap(paddedWidth, img.height, Bitmap.Config.ARGB_8888)
            raw.copyPixelsFromBuffer(plane.buffer)
            if (extraBytes == 0) {
                raw
            } else {
                val cropped = Bitmap.createBitmap(raw, 0, 0, img.width, img.height)
                raw.recycle()
                cropped
            }
        }

        // Update ring buffer reference and live UI preview snapshot
        latestFrameRef.set(decoded)
        _livePreviewFrame.value = decoded
        _lastFrameTimestampMs.value = now

        fpsFrameCount++
        val elapsed = now - fpsWindowStartMs
        if (elapsed >= 1000L) {
            _streamFps.value = (fpsFrameCount * 1000f) / elapsed
            fpsFrameCount = 0
            fpsWindowStartMs = now
        }
    }

    companion object {
        private const val VIRTUAL_DISPLAY_NAME = "SkydiveLiveVideoStream"
    }
}
