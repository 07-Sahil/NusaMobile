package com.sahil.nusa

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import kotlin.math.sin
import kotlin.random.Random

class KukoAvatarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var state: NotchOverlayService.MascotState = NotchOverlayService.MascotState.IDLE
    private var customAccentColor: Int = Color.parseColor("#7AD6FF")

    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val eyeRect = RectF()
    private val arcPath = Path()

    private var nextBlinkMs = SystemClock.uptimeMillis() + 2600L
    private var blinkEndMs = 0L
    private var lookOffsetX = 0f
    private var targetLookX = 0f
    private var nextLookMs = SystemClock.uptimeMillis() + 1800L

    private val frameRunnable = object : Runnable {
        override fun run() {
            invalidate()
            postDelayed(this, 33L)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        removeCallbacks(frameRunnable)
        post(frameRunnable)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(frameRunnable)
        super.onDetachedFromWindow()
    }

    fun setState(newState: NotchOverlayService.MascotState) {
        if (state != newState) {
            state = newState
            invalidate()
        }
    }

    fun setCustomAccentColor(color: Int) {
        if (customAccentColor != color) {
            customAccentColor = color
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val nowMs = SystemClock.uptimeMillis()
        val nowSec = nowMs / 1000f
        val cx = width * 0.5f
        val cy = height * 0.5f

        if (nowMs >= nextBlinkMs) {
            blinkEndMs = nowMs + 130L
            nextBlinkMs = nowMs + 2400L + Random.nextLong(2200L)
        }
        if (nowMs >= nextLookMs) {
            targetLookX = (Random.nextFloat() - 0.5f) * dp(4.5f)
            nextLookMs = nowMs + 1600L + Random.nextLong(2000L)
        }
        lookOffsetX += (targetLookX - lookOffsetX) * 0.14f

        val isBlinking = nowMs < blinkEndMs
        val bobY = sin(nowSec * 2.6f) * dp(1.2f)
        val eyeSpacing = dp(7.5f)
        val eyeW = dp(5.2f)
        val eyeH = dp(7.2f)

        when (state) {
            NotchOverlayService.MascotState.HAPPY_STUDY -> {
                val color = Color.parseColor("#10B981")
                arcPaint.color = color
                arcPaint.strokeWidth = dp(2.2f)
                val bounce = sin(nowSec * 7.0f) * dp(1.4f)
                for (sign in listOf(-1f, 1f)) {
                    val ex = cx + sign * eyeSpacing
                    val ey = cy + bounce + dp(1.5f)
                    arcPath.reset()
                    arcPath.moveTo(ex - dp(3.2f), ey)
                    arcPath.quadTo(ex, ey - dp(5.5f), ex + dp(3.2f), ey)
                    canvas.drawPath(arcPath, arcPaint)
                }
            }

            NotchOverlayService.MascotState.ANGRY_EGO_HIT -> {
                val color = Color.parseColor("#FF3B30")
                val shakeX = sin(nowSec * 28f) * dp(0.7f)
                drawGlowingEyes(
                    canvas = canvas,
                    cx = cx + shakeX,
                    cy = cy,
                    eyeSpacing = eyeSpacing,
                    eyeW = eyeW * 1.05f,
                    eyeH = if (isBlinking) dp(1.4f) else eyeH * 0.85f,
                    color = color,
                    slantAngleDeg = 20f,
                    lookX = 0f
                )
            }

            NotchOverlayService.MascotState.ANNOYED_REMINDER -> {
                val color = Color.parseColor("#F59E0B")
                drawGlowingEyes(
                    canvas = canvas,
                    cx = cx,
                    cy = cy + bobY * 0.5f,
                    eyeSpacing = eyeSpacing,
                    eyeW = eyeW * 1.1f,
                    eyeH = if (isBlinking) dp(1.3f) else dp(3.6f),
                    color = color,
                    slantAngleDeg = 8f,
                    lookX = lookOffsetX * 0.6f
                )
            }

            NotchOverlayService.MascotState.YOUTUBE_PROMPT -> {
                val color = Color.parseColor("#F59E0B")
                drawGlowingEyes(
                    canvas = canvas,
                    cx = cx,
                    cy = cy + bobY,
                    eyeSpacing = eyeSpacing,
                    eyeW = eyeW * 1.08f,
                    eyeH = if (isBlinking) dp(1.4f) else eyeH * 1.08f,
                    color = color,
                    slantAngleDeg = 0f,
                    lookX = lookOffsetX
                )
            }

            NotchOverlayService.MascotState.WATCHFUL -> {
                drawGlowingEyes(
                    canvas = canvas,
                    cx = cx,
                    cy = cy + bobY,
                    eyeSpacing = eyeSpacing,
                    eyeW = eyeW,
                    eyeH = if (isBlinking) dp(1.4f) else eyeH,
                    color = customAccentColor,
                    slantAngleDeg = 0f,
                    lookX = sin(nowSec * 1.8f) * dp(2.2f)
                )
            }

            NotchOverlayService.MascotState.IDLE,
            NotchOverlayService.MascotState.EXPANDED_DASHBOARD -> {
                drawGlowingEyes(
                    canvas = canvas,
                    cx = cx,
                    cy = cy + bobY,
                    eyeSpacing = eyeSpacing,
                    eyeW = eyeW,
                    eyeH = if (isBlinking) dp(1.3f) else eyeH,
                    color = customAccentColor,
                    slantAngleDeg = 0f,
                    lookX = lookOffsetX
                )
            }
        }
    }

    private fun drawGlowingEyes(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        eyeSpacing: Float,
        eyeW: Float,
        eyeH: Float,
        color: Int,
        slantAngleDeg: Float,
        lookX: Float
    ) {
        glowPaint.color = Color.argb(
            68,
            Color.red(color),
            Color.green(color),
            Color.blue(color)
        )
        eyePaint.color = color

        for (sign in listOf(-1f, 1f)) {
            val ex = cx + sign * eyeSpacing + lookX
            val radius = minOf(eyeW, eyeH) * 0.48f

            canvas.save()
            if (slantAngleDeg != 0f) {
                canvas.rotate(sign * slantAngleDeg, ex, cy)
            }

            eyeRect.set(
                ex - eyeW * 0.5f - dp(1.8f),
                cy - eyeH * 0.5f - dp(1.8f),
                ex + eyeW * 0.5f + dp(1.8f),
                cy + eyeH * 0.5f + dp(1.8f)
            )
            canvas.drawRoundRect(eyeRect, radius + dp(1.5f), radius + dp(1.5f), glowPaint)

            eyeRect.set(
                ex - eyeW * 0.5f,
                cy - eyeH * 0.5f,
                ex + eyeW * 0.5f,
                cy + eyeH * 0.5f
            )
            canvas.drawRoundRect(eyeRect, radius, radius, eyePaint)
            canvas.restore()
        }
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
}
