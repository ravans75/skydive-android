package com.skydive.android.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.skydive.android.agent.DeviceGlobalAction
import com.skydive.android.agent.ScreenState
import com.skydive.android.agent.ScrollDirection
import com.skydive.android.agent.SystemKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

class SkydiveAccessibilityService : AccessibilityService() {

    private val screenshotExecutor = Executors.newSingleThreadExecutor()
    private val isDispatchingGesture = AtomicBoolean(false)

    @Volatile
    private var lastUserEventTime = 0L

    @Volatile
    private var lastScreenshotAttemptMs = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        _instance = this
        _isConnected.value = true
        _lastError.value = null
        Log.i(TAG, "SkydiveAccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isNotBlank() && pkg != packageName) {
            _currentPackage.value = pkg
        }

        // Detect human touch takeover (tap OR scroll) outside our app while agent isn't dispatching
        val isHumanInput = event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED ||
            event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED
        if (isHumanInput &&
            pkg.isNotBlank() &&
            pkg != packageName &&
            !isDispatchingGesture.get()
        ) {
            val now = System.currentTimeMillis()
            if (now - lastUserEventTime > 450L) {
                lastUserEventTime = now
                _userInteractionEvents.tryEmit(pkg)
            }
        }
    }

    override fun onInterrupt() {
        Log.w(TAG, "SkydiveAccessibilityService interrupted")
    }

    override fun onDestroy() {
        super.onDestroy()
        if (_instance == this) {
            _instance = null
            _isConnected.value = false
        }
        screenshotExecutor.shutdownNow()
    }

    fun getScreenMetrics(): Pair<Int, Int> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width().coerceAtLeast(1) to bounds.height().coerceAtLeast(1)
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels.coerceAtLeast(1) to metrics.heightPixels.coerceAtLeast(1)
        }
    }

    fun captureUiSnapshot(screenshotBase64: String? = null): ScreenState {
        val (w, h) = getScreenMetrics()
        val root = runCatching { rootInActiveWindow }.getOrNull()
        val pkg = root?.packageName?.toString().orEmpty().ifBlank { _currentPackage.value }
        val appName = AppLauncher.getAppLabel(this, pkg)
        val (nodes, refs) = UiTreeExtractor.extract(root, w, h)
        UiTreeExtractor.recycleAll(refs, root)
        return ScreenState(
            packageName = pkg,
            appName = appName,
            screenWidth = w,
            screenHeight = h,
            nodes = nodes,
            screenshotBase64 = screenshotBase64
        )
    }

    suspend fun takeScreenBitmap(): Bitmap? = withContext(Dispatchers.Main) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            _lastError.value = "Use Live Video Screen Share on Android 8–10."
            return@withContext null
        }
        val now = System.currentTimeMillis()
        if (now - lastScreenshotAttemptMs < 1150L) {
            // Respect Android 11+ screenshot rate limit cleanly
            return@withContext null
        }
        lastScreenshotAttemptMs = now

        suspendCancellableCoroutine { cont ->
            try {
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    screenshotExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(result: ScreenshotResult) {
                            _lastError.value = null
                            val bmp = runCatching {
                                val buffer = result.hardwareBuffer
                                val wrapped = Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                                val soft = wrapped?.copy(Bitmap.Config.ARGB_8888, false)
                                wrapped?.recycle()
                                buffer.close()
                                soft
                            }.getOrNull()
                            if (cont.isActive) cont.resume(bmp)
                        }

                        override fun onFailure(errorCode: Int) {
                            val msg = when (errorCode) {
                                ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT -> "Screenshot rate-limited — enable Live Video Share"
                                ERROR_TAKE_SCREENSHOT_SECURE_WINDOW -> "Protected/secure window blocked capture"
                                ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS -> "Accessibility permission missing"
                                else -> "Screenshot failed (code $errorCode) — use Live Video Share"
                            }
                            _lastError.value = msg
                            Log.w(TAG, msg)
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                )
            } catch (t: Throwable) {
                _lastError.value = "Capture error: ${t.message}"
                Log.w(TAG, "takeScreenshot exception", t)
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    suspend fun performTap(x: Int, y: Int, durationMs: Long = 60L): Boolean {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(20L, 2500L))
        return dispatch(GestureDescription.Builder().addStroke(stroke).build())
    }

    suspend fun performDoubleTap(x: Int, y: Int): Boolean {
        val path1 = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val path2 = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val s1 = GestureDescription.StrokeDescription(path1, 0L, 50L)
        val s2 = GestureDescription.StrokeDescription(path2, 120L, 50L)
        return dispatch(GestureDescription.Builder().addStroke(s1).addStroke(s2).build())
    }

    suspend fun performSwipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long = 350L): Boolean {
        val path = Path().apply {
            moveTo(x1.toFloat(), y1.toFloat())
            lineTo(x2.toFloat(), y2.toFloat())
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(80L, 2000L))
        return dispatch(GestureDescription.Builder().addStroke(stroke).build())
    }

    suspend fun performDrag(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long = 700L): Boolean {
        return performSwipe(x1, y1, x2, y2, durationMs.coerceIn(300L, 2500L))
    }

    suspend fun performScroll(direction: ScrollDirection, amount: Float): Boolean {
        val (w, h) = getScreenMetrics()
        val frac = amount.coerceIn(0.2f, 0.85f)
        return when (direction) {
            // Scroll down means swipe finger UP
            ScrollDirection.DOWN -> performSwipe(w / 2, (h * (0.5f + frac / 2f)).toInt(), w / 2, (h * (0.5f - frac / 2f)).toInt(), 360L)
            ScrollDirection.UP -> performSwipe(w / 2, (h * (0.5f - frac / 2f)).toInt(), w / 2, (h * (0.5f + frac / 2f)).toInt(), 360L)
            ScrollDirection.RIGHT -> performSwipe((w * (0.5f + frac / 2f)).toInt(), h / 2, (w * (0.5f - frac / 2f)).toInt(), h / 2, 320L)
            ScrollDirection.LEFT -> performSwipe((w * (0.5f - frac / 2f)).toInt(), h / 2, (w * (0.5f + frac / 2f)).toInt(), h / 2, 320L)
        }
    }

    fun performPaste(text: String, nodeIndex: Int?): Boolean {
        val (w, h) = getScreenMetrics()
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return false
        val (_, refs) = UiTreeExtractor.extract(root, w, h)
        val targetNode: AccessibilityNodeInfo? =
            (nodeIndex?.let { refs[it] })
                ?: root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                ?: refs.values.firstOrNull { it.isEditable && it.isFocused }
                ?: refs.values.firstOrNull { it.isEditable }

        if (targetNode == null || targetNode.isPassword) {
            UiTreeExtractor.recycleAll(refs, root)
            return false
        }

        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Skydive", text))
        targetNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val ok = targetNode.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        UiTreeExtractor.recycleAll(refs, root)
        return ok
    }

    fun performTypeText(text: String, nodeIndex: Int?, clearFirst: Boolean, submit: Boolean): Boolean {
        val (w, h) = getScreenMetrics()
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return false
        val (_, refs) = UiTreeExtractor.extract(root, w, h)

        val targetNode: AccessibilityNodeInfo? =
            (nodeIndex?.let { refs[it] })
                ?: root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                ?: refs.values.firstOrNull { it.isEditable && it.isFocused }
                ?: refs.values.firstOrNull { it.isEditable }

        if (targetNode == null) {
            UiTreeExtractor.recycleAll(refs, root)
            return false
        }

        // Guard against typing into password fields at execution layer too
        if (targetNode.isPassword) {
            UiTreeExtractor.recycleAll(refs, root)
            return false
        }

        val existing = if (clearFirst) "" else targetNode.text?.toString().orEmpty()
        val finalText = if (clearFirst) text else (if (existing.isEmpty() || targetNode.isShowingHintText) text else "$existing$text")

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, finalText)
        }
        targetNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        var success = targetNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

        if (!success) {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Skydive", text))
            success = targetNode.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }

        if (success && submit && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            targetNode.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }

        UiTreeExtractor.recycleAll(refs, root)
        return success
    }

    fun performSystemKey(key: SystemKey): Boolean {
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        val ok = when (key) {
            SystemKey.ENTER -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    focused.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                } else {
                    false
                }
            }
            SystemKey.TAB -> focused.performAction(AccessibilityNodeInfo.ACTION_NEXT_HTML_ELEMENT)
            SystemKey.BACKSPACE -> {
                val txt = focused.text?.toString().orEmpty()
                if (txt.isEmpty()) true
                else {
                    val args = Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, txt.dropLast(1))
                    }
                    focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                }
            }
            SystemKey.DELETE -> {
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
                }
                focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            }
        }
        return ok
    }

    fun performDeviceGlobalAction(action: DeviceGlobalAction): Boolean {
        val code = when (action) {
            DeviceGlobalAction.BACK -> GLOBAL_ACTION_BACK
            DeviceGlobalAction.HOME -> GLOBAL_ACTION_HOME
            DeviceGlobalAction.RECENTS -> GLOBAL_ACTION_RECENTS
            DeviceGlobalAction.NOTIFICATIONS -> GLOBAL_ACTION_NOTIFICATIONS
            DeviceGlobalAction.QUICK_SETTINGS -> GLOBAL_ACTION_QUICK_SETTINGS
            DeviceGlobalAction.LOCK_SCREEN -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) GLOBAL_ACTION_LOCK_SCREEN else return false
            DeviceGlobalAction.POWER_DIALOG -> GLOBAL_ACTION_POWER_DIALOG
        }
        return performGlobalAction(code)
    }

    private suspend fun dispatch(gesture: GestureDescription): Boolean =
        suspendCancellableCoroutine { cont ->
            isDispatchingGesture.set(true)
            val started = dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        isDispatchingGesture.set(false)
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        isDispatchingGesture.set(false)
                        if (cont.isActive) cont.resume(false)
                    }
                },
                null
            )
            if (!started) {
                isDispatchingGesture.set(false)
                if (cont.isActive) cont.resume(false)
            }
        }

    companion object {
        private const val TAG = "SkydiveA11y"

        @Volatile
        private var _instance: SkydiveAccessibilityService? = null
        val instance: SkydiveAccessibilityService? get() = _instance

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _currentPackage = MutableStateFlow("")
        val currentPackage: StateFlow<String> = _currentPackage.asStateFlow()

        private val _userInteractionEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
        val userInteractionEvents: SharedFlow<String> = _userInteractionEvents.asSharedFlow()

        private val _lastError = MutableStateFlow<String?>(null)
        val lastError: StateFlow<String?> = _lastError.asStateFlow()
    }
}
