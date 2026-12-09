package com.aura.mirror.tv

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Official user-consented Accessibility Service enabling 0-click Phone Touch control
 * (tap, swipe scroll, keyboard text injection, Home/Back/Recents) across any TV app
 * including Brave, Chrome, SmartTube, and system menus.
 */
class TvTouchAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: TvTouchAccessibilityService? = null
            private set
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Event passive monitoring not needed; gestures & node input are demand-driven.
    }

    override fun onInterrupt() {
        instance = null
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    fun performTapNorm(xNorm: Float, yNorm: Float): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val dm = resources.displayMetrics
        val x = (xNorm.coerceIn(0f, 1f) * dm.widthPixels).coerceIn(1f, (dm.widthPixels - 2).toFloat())
        val y = (yNorm.coerceIn(0f, 1f) * dm.heightPixels).coerceIn(1f, (dm.heightPixels - 2).toFloat())
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 28L)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun performSwipeNorm(
        x1Norm: Float,
        y1Norm: Float,
        x2Norm: Float,
        y2Norm: Float,
        durationMs: Long = 220L
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val dm = resources.displayMetrics
        val maxW = (dm.widthPixels - 2).toFloat().coerceAtLeast(2f)
        val maxH = (dm.heightPixels - 2).toFloat().coerceAtLeast(2f)
        val x1 = (x1Norm.coerceIn(0f, 1f) * dm.widthPixels).coerceIn(1f, maxW)
        val y1 = (y1Norm.coerceIn(0f, 1f) * dm.heightPixels).coerceIn(1f, maxH)
        val x2 = (x2Norm.coerceIn(0f, 1f) * dm.widthPixels).coerceIn(1f, maxW)
        val y2 = (y2Norm.coerceIn(0f, 1f) * dm.heightPixels).coerceIn(1f, maxH)
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(60L, 800L))
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun triggerGlobal(actionId: Int): Boolean = performGlobalAction(actionId)

    fun performNavDirection(key: String): Boolean {
        return when (key) {
            "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
            "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
            "up" -> performSwipeNorm(0.5f, 0.35f, 0.5f, 0.65f, 180L)
            "down" -> performSwipeNorm(0.5f, 0.65f, 0.5f, 0.35f, 180L)
            "left" -> performSwipeNorm(0.30f, 0.5f, 0.70f, 0.5f, 180L)
            "right" -> performSwipeNorm(0.70f, 0.5f, 0.30f, 0.5f, 180L)
            "ok" -> {
                val focused = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
                    ?: rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                if (focused != null && focused.performAction(AccessibilityNodeInfo.ACTION_CLICK)) true
                else performTapNorm(0.5f, 0.5f)
            }
            else -> false
        }
    }

    fun typeIntoFocusedField(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: findEditableNode(root) ?: return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun findEditableNode(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable && node.isVisibleToUser) return node
        for (i in 0 until node.childCount) {
            val found = findEditableNode(node.getChild(i))
            if (found != null) return found
        }
        return null
    }
}
