package com.skydive.android.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.skydive.android.agent.AgentLifecycleState
import com.skydive.android.data.AgentMode
import kotlin.math.abs

/**
 * Manages WindowManager overlays:
 * 1) Full-screen click-through SkydivePointerView
 * 2) Draggable floating voice pill (single-tap: listen/steer, double-tap: emergency stop)
 * 3) Safety confirmation card rendered above any app
 */
class OverlayController(
    private val context: Context,
    private val onMicTap: () -> Unit,
    private val onEmergencyStop: () -> Unit,
    private val onModeToggle: () -> Unit,
    private val onConfirmDecision: (Boolean) -> Unit
) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var pointerView: SkydivePointerView? = null
    private var bubbleView: LinearLayout? = null
    private var bubbleDot: View? = null
    private var bubbleTitle: TextView? = null
    private var bubbleSubtitle: TextView? = null
    private var bubbleModeBadge: TextView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null

    private var confirmView: LinearLayout? = null

    private var lastTapMs = 0L
    private var isShowing = false

    fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(context)

    fun show() {
        mainHandler.post {
            if (isShowing || !canDrawOverlays()) return@post
            attachPointerLayer()
            attachFloatingPill()
            isShowing = true
        }
    }

    fun hide() {
        mainHandler.post {
            dismissConfirmCardInternal()
            bubbleView?.let { runCatching { wm.removeView(it) } }
            pointerView?.let { runCatching { wm.removeView(it) } }
            bubbleView = null
            pointerView = null
            isShowing = false
        }
    }

    fun updateStatus(
        state: AgentLifecycleState,
        subtitle: String,
        mode: AgentMode,
        isLiveStreaming: Boolean = false
    ) {
        mainHandler.post {
            val activeColor = colorForState(state)
            val livePrefix = if (isLiveStreaming) "LIVE • " else ""
            bubbleTitle?.text = "${livePrefix}Skydive • ${state.label}"
            bubbleSubtitle?.text = subtitle.ifBlank { "Tap to speak • 2× stop" }
            bubbleModeBadge?.text = mode.label.uppercase()

            bubbleDot?.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(activeColor)
            }

            (bubbleView?.background as? GradientDrawable)?.setStroke(dp(2), activeColor)

            val borderOn = state == AgentLifecycleState.OBSERVING ||
                state == AgentLifecycleState.THINKING ||
                state == AgentLifecycleState.ACTING
            pointerView?.setActiveBorder(borderOn)
        }
    }

    fun showTapCue(x: Int, y: Int, label: String = "") {
        mainHandler.post { pointerView?.showTap(x, y, label) }
    }

    fun showSwipeCue(x1: Int, y1: Int, x2: Int, y2: Int) {
        mainHandler.post { pointerView?.showSwipe(x1, y1, x2, y2) }
    }

    fun showGuideArrowCue(x1: Int, y1: Int, x2: Int, y2: Int, label: String, explanation: String) {
        mainHandler.post { pointerView?.showGuideArrow(x1, y1, x2, y2, label, explanation) }
    }

    fun showGuideCue(x: Int, y: Int, radius: Int, label: String, explanation: String) {
        mainHandler.post { pointerView?.showGuide(x, y, radius, label, explanation) }
    }

    fun clearPointerCues() {
        mainHandler.post { pointerView?.clearCue() }
    }

    fun showConfirmCard(category: String, reason: String, actionText: String) {
        mainHandler.post {
            dismissConfirmCardInternal()
            if (!canDrawOverlays()) return@post

            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(18), dp(16), dp(18), dp(16))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#F20B1221"))
                    cornerRadius = dp(20).toFloat()
                    setStroke(dp(2), Color.parseColor("#F59E0B"))
                }

                addView(TextView(context).apply {
                    text = "SAFETY CHECK • ${category.uppercase()}"
                    setTextColor(Color.parseColor("#FBBF24"))
                    textSize = 11f
                    typeface = Typeface.DEFAULT_BOLD
                })
                addView(TextView(context).apply {
                    text = actionText
                    setTextColor(Color.WHITE)
                    textSize = 15f
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(0, dp(8), 0, dp(4))
                })
                addView(TextView(context).apply {
                    text = "$reason\nSay \"Yes\" to allow or \"Cancel\" to stop."
                    setTextColor(Color.parseColor("#CBD5E1"))
                    textSize = 12.5f
                    setPadding(0, 0, 0, dp(12))
                })

                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.END

                    addView(Button(context).apply {
                        text = "Cancel"
                        setTextColor(Color.WHITE)
                        background = GradientDrawable().apply {
                            setColor(Color.parseColor("#334155"))
                            cornerRadius = dp(12).toFloat()
                        }
                        setOnClickListener {
                            dismissConfirmCardInternal()
                            onConfirmDecision(false)
                        }
                        layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                            marginEnd = dp(8)
                        }
                    })

                    addView(Button(context).apply {
                        text = "Confirm"
                        setTextColor(Color.parseColor("#082F49"))
                        typeface = Typeface.DEFAULT_BOLD
                        background = GradientDrawable().apply {
                            setColor(Color.parseColor("#38BDF8"))
                            cornerRadius = dp(12).toFloat()
                        }
                        setOnClickListener {
                            dismissConfirmCardInternal()
                            onConfirmDecision(true)
                        }
                        layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f)
                    })
                })
            }

            val params = WindowManager.LayoutParams(
                (context.resources.displayMetrics.widthPixels * 0.92f).toInt(),
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayWindowType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                y = dp(48)
            }

            runCatching {
                wm.addView(card, params)
                confirmView = card
            }
        }
    }

    fun dismissConfirmCard() {
        mainHandler.post { dismissConfirmCardInternal() }
    }

    private fun dismissConfirmCardInternal() {
        confirmView?.let { runCatching { wm.removeView(it) } }
        confirmView = null
    }

    private fun attachPointerLayer() {
        val pv = SkydivePointerView(context)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        runCatching {
            wm.addView(pv, params)
            pointerView = pv
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachFloatingPill() {
        val dot = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(12), dp(12)).apply {
                marginEnd = dp(10)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#38BDF8"))
            }
        }

        val title = TextView(context).apply {
            text = "Skydive • Ready"
            setTextColor(Color.WHITE)
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
        }

        val subtitle = TextView(context).apply {
            text = "Tap to speak • 2× stop"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 11f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        val textCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addView(title)
            addView(subtitle)
        }

        val modeBadge = TextView(context).apply {
            text = "ACT"
            setTextColor(Color.parseColor("#38BDF8"))
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(4), dp(8), dp(4))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E293B"))
                cornerRadius = dp(10).toFloat()
            }
            setOnClickListener { onModeToggle() }
        }

        val pill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EA0B1221"))
                cornerRadius = dp(28).toFloat()
                setStroke(dp(2), Color.parseColor("#38BDF8"))
            }
            addView(dot)
            addView(textCol)
            addView(modeBadge)
        }

        val params = WindowManager.LayoutParams(
            dp(236),
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(90)
        }

        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var dragged = false

        pill.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) {
                        dragged = true
                        params.x = startX + dx
                        params.y = startY + dy
                        runCatching { wm.updateViewLayout(pill, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragged) {
                        val now = System.currentTimeMillis()
                        if (now - lastTapMs < 360L) {
                            lastTapMs = 0L
                            onEmergencyStop()
                        } else {
                            lastTapMs = now
                            mainHandler.postDelayed({
                                if (lastTapMs == now) {
                                    onMicTap()
                                }
                            }, 280L)
                        }
                    }
                    true
                }
                else -> false
            }
        }

        bubbleDot = dot
        bubbleTitle = title
        bubbleSubtitle = subtitle
        bubbleModeBadge = modeBadge
        bubbleParams = params

        runCatching {
            wm.addView(pill, params)
            bubbleView = pill
        }
    }

    private fun overlayWindowType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    private fun colorForState(state: AgentLifecycleState): Int = when (state) {
        AgentLifecycleState.IDLE -> Color.parseColor("#38BDF8")
        AgentLifecycleState.LISTENING -> Color.parseColor("#22C55E")
        AgentLifecycleState.OBSERVING, AgentLifecycleState.THINKING -> Color.parseColor("#818CF8")
        AgentLifecycleState.CONFIRMING -> Color.parseColor("#F59E0B")
        AgentLifecycleState.ACTING -> Color.parseColor("#22D3EE")
        AgentLifecycleState.SPEAKING -> Color.parseColor("#A855F7")
        AgentLifecycleState.PAUSED -> Color.parseColor("#94A3B8")
        AgentLifecycleState.ERROR -> Color.parseColor("#EF4444")
    }

    private fun dp(value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
