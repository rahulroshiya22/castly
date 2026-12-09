package com.aura.mirror.phone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/**
 * Obsidian Glass Trackpad view for gliding a pointer on TV and tapping to click.
 */
class TouchpadView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    interface Listener {
        fun onPointerMove(dxNorm: Float, dyNorm: Float)
        fun onPointerClick()
        fun onTwoFingerBack()
    }

    var listener: Listener? = null

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var totalDist = 0f
    private var lastEmitMs = 0L
    private var accumDx = 0f
    private var accumDy = 0f
    private var maxPointers = 1

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1EDFB862")
        strokeWidth = 2f
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#8A857C")
        textAlign = Paint.Align.CENTER
        textSize = 32f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        canvas.drawLine(cx - 28f, cy, cx + 28f, cy, gridPaint)
        canvas.drawLine(cx, cy - 28f, cx, cy + 28f, gridPaint)
        canvas.drawText("Slide to move pointer • Tap to click", cx, cy + 68f, textPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                lastX = event.x
                lastY = event.y
                totalDist = 0f
                accumDx = 0f
                accumDy = 0f
                maxPointers = 1
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                maxPointers = maxOf(maxPointers, event.pointerCount)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount == 1) {
                    val dx = event.x - lastX
                    val dy = event.y - lastY
                    lastX = event.x
                    lastY = event.y
                    totalDist += abs(dx) + abs(dy)
                    val w = width.coerceAtLeast(1).toFloat()
                    val h = height.coerceAtLeast(1).toFloat()
                    accumDx += (dx / w) * 1.65f
                    accumDy += (dy / h) * 1.65f

                    val now = SystemClock.elapsedRealtime()
                    if (now - lastEmitMs >= 26L && (abs(accumDx) > 0.002f || abs(accumDy) > 0.002f)) {
                        lastEmitMs = now
                        listener?.onPointerMove(accumDx, accumDy)
                        accumDx = 0f
                        accumDy = 0f
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (maxPointers >= 2 && totalDist < 36f) {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    listener?.onTwoFingerBack()
                } else if (totalDist < 24f) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    listener?.onPointerClick()
                } else if (abs(accumDx) > 0.001f || abs(accumDy) > 0.001f) {
                    listener?.onPointerMove(accumDx, accumDy)
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
