package com.aura.mirror.phone

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.OvershootInterpolator

/**
 * Tactile motion, subtle hardware-inspired pulse animations, and crisp haptics.
 */
object LuxMotion {

    fun attachSpringPress(vararg views: View) {
        val overshoot = OvershootInterpolator(1.6f)
        for (v in views) {
            v.setOnTouchListener { target, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        target.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        target.animate()
                            .scaleX(0.96f)
                            .scaleY(0.96f)
                            .setDuration(90L)
                            .start()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        target.animate()
                            .scaleX(1.0f)
                            .scaleY(1.0f)
                            .setInterpolator(overshoot)
                            .setDuration(200L)
                            .start()
                    }
                }
                false
            }
        }
    }

    fun startBreathingPulse(view: View): AnimatorSet {
        val sx = ObjectAnimator.ofFloat(view, View.SCALE_X, 0.9f, 1.35f).apply {
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            duration = 1400L
        }
        val sy = ObjectAnimator.ofFloat(view, View.SCALE_Y, 0.9f, 1.35f).apply {
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            duration = 1400L
        }
        val al = ObjectAnimator.ofFloat(view, View.ALPHA, 0.45f, 1.0f).apply {
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            duration = 1400L
        }
        return AnimatorSet().apply {
            interpolator = AccelerateDecelerateInterpolator()
            playTogether(sx, sy, al)
            start()
        }
    }

    fun startCtaSheen(view: View): ObjectAnimator {
        return ObjectAnimator.ofFloat(view, View.ALPHA, 1.0f, 0.90f, 1.0f).apply {
            duration = 3200L
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }
    }

    fun tapConfirmHaptic(view: View) {
        try {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        } catch (_: Exception) {
        }
    }
}
