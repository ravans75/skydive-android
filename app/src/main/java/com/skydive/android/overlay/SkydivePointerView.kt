package com.skydive.android.overlay

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Click-through full-screen overlay drawing Skydive's live visual cues:
 * - Subtle active screen-edge glow while controlling the device
 * - Animated tap ripple / crosshair
 * - Swipe / scroll vector arrow
 * - Guide-mode highlight circle with floating callout label
 */
class SkydivePointerView(context: Context) : View(context) {

    private val handler = Handler(Looper.getMainLooper())
    private var clearRunnable: Runnable? = null

    private var borderActive = false
    private var borderAlpha = 0f
    private var borderAnimator: ValueAnimator? = null

    private var activeVisual: VisualCue? = null
    private var cueProgress = 0f
    private var cueAnimator: ValueAnimator? = null

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 10f
        color = Color.parseColor("#38BDF8")
    }

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
        color = Color.parseColor("#38BDF8")
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#3338BDF8")
    }

    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 8f
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#22D3EE")
    }

    private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E60F172A")
    }

    private val badgeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.parseColor("#38BDF8")
    }

    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 36f
        isFakeBoldText = true
    }

    private val guideSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CBD5E1")
        textSize = 30f
    }

    private val guideDashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
        color = Color.parseColor("#FACC15")
        pathEffect = DashPathEffect(floatArrayOf(18f, 12f), 0f)
    }

    sealed class VisualCue {
        data class TapRipple(val x: Float, val y: Float, val label: String) : VisualCue()
        data class SwipeArrow(
            val x1: Float,
            val y1: Float,
            val x2: Float,
            val y2: Float,
            val label: String = "",
            val explanation: String = ""
        ) : VisualCue()
        data class GuideHighlight(
            val x: Float,
            val y: Float,
            val radius: Float,
            val label: String,
            val explanation: String
        ) : VisualCue()
    }

    fun setActiveBorder(active: Boolean) {
        if (borderActive == active) return
        borderActive = active
        borderAnimator?.cancel()
        if (active) {
            borderAnimator = ValueAnimator.ofFloat(0.28f, 0.72f).apply {
                duration = 1200L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                addUpdateListener {
                    borderAlpha = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else {
            borderAlpha = 0f
            invalidate()
        }
    }

    fun showTap(x: Int, y: Int, label: String = "") {
        showCue(VisualCue.TapRipple(x.toFloat(), y.toFloat(), label), 750L)
    }

    fun showSwipe(x1: Int, y1: Int, x2: Int, y2: Int) {
        showCue(VisualCue.SwipeArrow(x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat()), 850L)
    }

    fun showGuideArrow(x1: Int, y1: Int, x2: Int, y2: Int, label: String, explanation: String) {
        showCue(
            VisualCue.SwipeArrow(x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat(), label, explanation),
            5500L
        )
    }

    fun showGuide(x: Int, y: Int, radius: Int, label: String, explanation: String) {
        showCue(
            VisualCue.GuideHighlight(x.toFloat(), y.toFloat(), radius.toFloat(), label, explanation),
            6500L
        )
    }

    fun clearCue() {
        clearRunnable?.let { handler.removeCallbacks(it) }
        cueAnimator?.cancel()
        activeVisual = null
        invalidate()
    }

    private fun showCue(cue: VisualCue, autoClearMs: Long) {
        handler.post {
            clearRunnable?.let { handler.removeCallbacks(it) }
            cueAnimator?.cancel()
            activeVisual = cue
            cueProgress = 0f

            cueAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = if (cue is VisualCue.GuideHighlight) 450L else 600L
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    cueProgress = it.animatedValue as Float
                    invalidate()
                }
                start()
            }

            clearRunnable = Runnable {
                activeVisual = null
                invalidate()
            }.also { handler.postDelayed(it, autoClearMs) }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (borderAlpha > 0f) {
            borderPaint.alpha = (borderAlpha * 255).toInt()
            val inset = 5f
            canvas.drawRoundRect(
                RectF(inset, inset, width - inset, height - inset),
                44f,
                44f,
                borderPaint
            )
        }

        when (val cue = activeVisual) {
            is VisualCue.TapRipple -> drawTapRipple(canvas, cue)
            is VisualCue.SwipeArrow -> drawSwipeArrow(canvas, cue)
            is VisualCue.GuideHighlight -> drawGuideHighlight(canvas, cue)
            null -> Unit
        }
    }

    private fun drawTapRipple(canvas: Canvas, cue: VisualCue.TapRipple) {
        val alpha = ((1f - cueProgress) * 255).toInt().coerceIn(0, 255)
        val radius = 26f + cueProgress * 78f

        fillPaint.alpha = (alpha * 0.35f).toInt()
        ringPaint.alpha = alpha
        ringPaint.strokeWidth = 7f - cueProgress * 3f

        canvas.drawCircle(cue.x, cue.y, radius, fillPaint)
        canvas.drawCircle(cue.x, cue.y, radius, ringPaint)
        canvas.drawCircle(cue.x, cue.y, 12f, Paint(fillPaint).apply {
            color = Color.WHITE
            this.alpha = alpha
        })

        if (cue.label.isNotBlank()) {
            drawBadge(canvas, cue.x, (cue.y - 105f).coerceAtLeast(120f), cue.label, "")
        }
    }

    private fun drawSwipeArrow(canvas: Canvas, cue: VisualCue.SwipeArrow) {
        val curX = cue.x1 + (cue.x2 - cue.x1) * cueProgress
        val curY = cue.y1 + (cue.y2 - cue.y1) * cueProgress
        arrowPaint.alpha = 235

        canvas.drawCircle(cue.x1, cue.y1, 16f, fillPaint.apply { alpha = 180 })
        canvas.drawLine(cue.x1, cue.y1, curX, curY, arrowPaint)

        val angle = atan2((cue.y2 - cue.y1).toDouble(), (cue.x2 - cue.x1).toDouble())
        val headLen = 36f
        val path = Path().apply {
            moveTo(curX, curY)
            lineTo(
                (curX - headLen * cos(angle - 0.55)).toFloat(),
                (curY - headLen * sin(angle - 0.55)).toFloat()
            )
            moveTo(curX, curY)
            lineTo(
                (curX - headLen * cos(angle + 0.55)).toFloat(),
                (curY - headLen * sin(angle + 0.55)).toFloat()
            )
        }
        canvas.drawPath(path, arrowPaint)
        if (cue.label.isNotBlank() || cue.explanation.isNotBlank()) {
            drawBadge(
                canvas,
                (cue.x1 + cue.x2) / 2f,
                (minOf(cue.y1, cue.y2) - 115f).coerceAtLeast(110f),
                cue.label.ifBlank { "Guide" },
                cue.explanation
            )
        }
    }

    private fun drawGuideHighlight(canvas: Canvas, cue: VisualCue.GuideHighlight) {
        val animatedRadius = cue.radius * (0.85f + 0.15f * cueProgress)
        val glowFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#28FACC15")
        }
        canvas.drawCircle(cue.x, cue.y, animatedRadius + 14f, glowFill)
        canvas.drawCircle(cue.x, cue.y, animatedRadius, guideDashPaint)

        val labelY = if (cue.y > height * 0.55f) cue.y - animatedRadius - 90f else cue.y + animatedRadius + 40f
        drawBadge(canvas, cue.x, labelY.coerceIn(110f, height - 220f), cue.label, cue.explanation)
    }

    private fun drawBadge(canvas: Canvas, centerX: Float, topY: Float, title: String, subtitle: String) {
        val t = title.take(36)
        val sub = subtitle.take(54)
        val tW = badgeTextPaint.measureText(t)
        val sW = if (sub.isNotBlank()) guideSubPaint.measureText(sub) else 0f
        val padX = 28f
        val padY = 18f
        val boxW = maxOf(tW, sW) + padX * 2
        val boxH = if (sub.isNotBlank()) 104f else 66f

        val left = (centerX - boxW / 2f).coerceIn(24f, (width - boxW - 24f).coerceAtLeast(24f))
        val rect = RectF(left, topY, left + boxW, topY + boxH)

        canvas.drawRoundRect(rect, 24f, 24f, badgeBgPaint)
        canvas.drawRoundRect(rect, 24f, 24f, badgeStrokePaint)
        canvas.drawText(t, left + padX, topY + padY + 30f, badgeTextPaint)
        if (sub.isNotBlank()) {
            canvas.drawText(sub, left + padX, topY + padY + 72f, guideSubPaint)
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        borderAnimator?.cancel()
        cueAnimator?.cancel()
        clearRunnable?.let { handler.removeCallbacks(it) }
    }
}
