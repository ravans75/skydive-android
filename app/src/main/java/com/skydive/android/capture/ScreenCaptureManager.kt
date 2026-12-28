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
import android.util.Base64
import com.skydive.android.accessibility.SkydiveAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Captures the current screen as a resized JPEG encoded in Base64.
 * Prefers an active MediaProjection session if granted; otherwise uses
 * AccessibilityService.takeScreenshot() on Android 11+.
 */
class ScreenCaptureManager(private val appContext: Context) {

    private var activeProjection: MediaProjection? = null
    private var mirroredDisplay: VirtualDisplay? = null
    private var frameReader: ImageReader? = null

    private val _projectionReady = MutableStateFlow(false)
    val hasMediaProjection: StateFlow<Boolean> = _projectionReady.asStateFlow()

    fun beginProjection(resultCode: Int, consentIntent: Intent, widthPx: Int, heightPx: Int, dpi: Int) {
        endProjection()
        val projectionService = appContext.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val session = projectionService.getMediaProjection(resultCode, consentIntent) ?: return

        session.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                endProjection()
            }
        }, null)

        val reader = ImageReader.newInstance(widthPx, heightPx, PixelFormat.RGBA_8888, 2)
        val display = session.createVirtualDisplay(
            VIRTUAL_DISPLAY_NAME,
            widthPx,
            heightPx,
            dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            null
        )

        activeProjection = session
        frameReader = reader
        mirroredDisplay = display
        _projectionReady.value = true
    }

    fun endProjection() {
        runCatching { mirroredDisplay?.release() }
        runCatching { frameReader?.close() }
        runCatching { activeProjection?.stop() }
        mirroredDisplay = null
        frameReader = null
        activeProjection = null
        _projectionReady.value = false
    }

    suspend fun grabJpegBase64(maxSidePx: Int, qualityPercent: Int): String? =
        withContext(Dispatchers.IO) {
            val captured = readLatestProjectionBitmap()
                ?: SkydiveAccessibilityService.instance?.takeScreenBitmap()
                ?: return@withContext null

            val resized = shrinkIfLarger(captured, maxSidePx)
            try {
                ByteArrayOutputStream().use { stream ->
                    resized.compress(Bitmap.CompressFormat.JPEG, qualityPercent.coerceIn(30, 95), stream)
                    Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
                }
            } finally {
                if (resized !== captured) {
                    resized.recycle()
                }
                captured.recycle()
            }
        }

    private fun readLatestProjectionBitmap(): Bitmap? {
        val reader = frameReader ?: return null
        val frame: Image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return null
        return frame.use { img ->
            val plane = img.planes.firstOrNull() ?: return null
            val bytesPerPixel = plane.pixelStride.coerceAtLeast(1)
            val extraBytes = plane.rowStride - bytesPerPixel * img.width
            val paddedWidth = img.width + extraBytes / bytesPerPixel
            val canvasBitmap = Bitmap.createBitmap(paddedWidth, img.height, Bitmap.Config.ARGB_8888)
            canvasBitmap.copyPixelsFromBuffer(plane.buffer)
            if (extraBytes == 0) {
                canvasBitmap
            } else {
                val cropped = Bitmap.createBitmap(canvasBitmap, 0, 0, img.width, img.height)
                canvasBitmap.recycle()
                cropped
            }
        }
    }

    private fun shrinkIfLarger(source: Bitmap, maxSidePx: Int): Bitmap {
        val longest = maxOf(source.width, source.height)
        if (longest <= maxSidePx) return source
        val scale = maxSidePx.toFloat() / longest.toFloat()
        val outW = (source.width * scale).toInt().coerceAtLeast(1)
        val outH = (source.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, outW, outH, true)
    }

    companion object {
        private const val VIRTUAL_DISPLAY_NAME = "SkydiveScreenBridge"
    }
}
