package com.multimuse.mobile.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * #10 Liquid Heart custom view:
 * - Animated rising liquid sine-wave fill clipped inside a crisp heart path
 * - Elastic pop bounce on toggle
 * - Radiating droplet burst when liked
 */
class LiquidHeartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var isLiked: Boolean = false
    private var fillProgress: Float = 0f
    private var wavePhase: Float = 0f
    private var burstProgress: Float = 0f

    private val heartPath = Path()
    private val wavePath = Path()

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#475569")
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F43F5E")
    }
    private val dropletPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F43F5E")
    }

    private var fillAnim: ValueAnimator? = null
    private var burstAnim: ValueAnimator? = null
    private var waveAnim: ValueAnimator? = null

    fun setLikedState(liked: Boolean, animate: Boolean) {
        isLiked = liked
        strokePaint.color = Color.parseColor(if (liked) "#E11D48" else "#475569")
        fillAnim?.cancel()
        burstAnim?.cancel()
        waveAnim?.cancel()

        if (!animate) {
            fillProgress = if (liked) 1f else 0f
            burstProgress = 0f
            invalidate()
            return
        }

        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        scaleX = 0.82f
        scaleY = 0.82f
        animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(420)
            .setInterpolator(OvershootInterpolator(3.0f))
            .start()

        fillAnim = ValueAnimator.ofFloat(fillProgress, if (liked) 1f else 0f).apply {
            duration = if (liked) 580L else 300L
            interpolator = DecelerateInterpolator()
            addUpdateListener { a ->
                fillProgress = a.animatedValue as Float
                invalidate()
            }
            start()
        }

        waveAnim = ValueAnimator.ofFloat(0f, (2 * PI).toFloat()).apply {
            duration = 620L
            addUpdateListener { a ->
                wavePhase = a.animatedValue as Float
                invalidate()
            }
            start()
        }

        if (liked) {
            burstAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 480L
                interpolator = DecelerateInterpolator()
                addUpdateListener { a ->
                    burstProgress = a.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val pad = minOf(w, h) * 0.22f
        val size = minOf(w, h) - pad * 2f
        val left = (w - size) / 2f
        val top = (h - size) / 2f

        strokePaint.strokeWidth = maxOf(2.2f, size * 0.11f)
        buildHeartPath(heartPath, left, top, size)

        if (fillProgress > 0.01f) {
            canvas.save()
            canvas.clipPath(heartPath)
            val waterY = top + size * (1f - fillProgress)
            val amp = if (fillProgress in 0.05f..0.95f) size * 0.12f else 0f
            wavePath.reset()
            wavePath.moveTo(left - 2f, top + size + 2f)
            wavePath.lineTo(left - 2f, waterY)
            var x = 0f
            while (x <= size + 4f) {
                val y = waterY + sin((x / size * 2f * PI + wavePhase)).toFloat() * amp
                wavePath.lineTo(left + x, y)
                x += size / 12f
            }
            wavePath.lineTo(left + size + 2f, top + size + 2f)
            wavePath.close()
            canvas.drawPath(wavePath, fillPaint)
            canvas.restore()
        }

        canvas.drawPath(heartPath, strokePaint)

        // Radiating droplet burst on like
        if (burstProgress in 0.01f..0.99f) {
            val cx = w / 2f
            val cy = h / 2f
            val dist = size * (0.48f + burstProgress * 0.36f)
            val radius = (size * 0.09f) * (1f - burstProgress * 0.75f)
            dropletPaint.alpha = ((1f - burstProgress) * 255).toInt()
            for (i in 0 until 6) {
                val angle = (i * 60.0 + 15.0) * PI / 180.0
                val dx = cx + cos(angle).toFloat() * dist
                val dy = cy + sin(angle).toFloat() * dist
                canvas.drawCircle(dx, dy, radius, dropletPaint)
            }
        }
    }

    private fun buildHeartPath(path: Path, left: Float, top: Float, size: Float) {
        path.reset()
        path.moveTo(left + size * 0.50f, top + size * 0.90f)
        path.cubicTo(
            left + size * 0.12f, top + size * 0.65f,
            left + size * 0.00f, top + size * 0.38f,
            left + size * 0.16f, top + size * 0.20f
        )
        path.cubicTo(
            left + size * 0.30f, top + size * 0.06f,
            left + size * 0.46f, top + size * 0.14f,
            left + size * 0.50f, top + size * 0.28f
        )
        path.cubicTo(
            left + size * 0.54f, top + size * 0.14f,
            left + size * 0.70f, top + size * 0.06f,
            left + size * 0.84f, top + size * 0.20f
        )
        path.cubicTo(
            left + size * 1.00f, top + size * 0.38f,
            left + size * 0.88f, top + size * 0.65f,
            left + size * 0.50f, top + size * 0.90f
        )
        path.close()
    }
}
