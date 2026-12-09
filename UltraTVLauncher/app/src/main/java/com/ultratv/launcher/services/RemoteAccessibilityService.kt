package com.ultratv.launcher.services

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Provides system-wide remote navigation, focus traversal, gesture clicks,
 * and text injection across any TV app when enabled in Accessibility Settings.
 */
class RemoteAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "RemoteA11yService"

        @Volatile
        var instance: RemoteAccessibilityService? = null
            private set

        fun isEnabled(): Boolean = instance != null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.i(TAG, "RemoteAccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Lightweight: no heavy per-event allocation for 476MB RAM TV
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) instance = null
    }

    fun performKey(keyCode: Int): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_HOME -> performGlobalAction(GLOBAL_ACTION_HOME)
            KeyEvent.KEYCODE_BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
            KeyEvent.KEYCODE_APP_SWITCH -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            KeyEvent.KEYCODE_NOTIFICATION -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            KeyEvent.KEYCODE_POWER -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
                } else false
            }
            KeyEvent.KEYCODE_DPAD_UP -> moveFocusDirection(View.FOCUS_UP) || performScrollSwipe(0, -1)
            KeyEvent.KEYCODE_DPAD_DOWN -> moveFocusDirection(View.FOCUS_DOWN) || performScrollSwipe(0, 1)
            KeyEvent.KEYCODE_DPAD_LEFT -> moveFocusDirection(View.FOCUS_LEFT) || performScrollSwipe(-1, 0)
            KeyEvent.KEYCODE_DPAD_RIGHT -> moveFocusDirection(View.FOCUS_RIGHT) || performScrollSwipe(1, 0)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> clickFocusedNode()
            else -> false
        }
    }

    private fun moveFocusDirection(direction: Int): Boolean {
        return try {
            val root = rootInActiveWindow ?: return false
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                ?: root.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
                ?: return false
            val next = focused.focusSearch(direction)
            if (next != null) {
                next.performAction(AccessibilityNodeInfo.ACTION_FOCUS) ||
                    next.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun clickFocusedNode(): Boolean {
        return try {
            val root = rootInActiveWindow ?: return false
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                ?: root.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
            if (focused != null && focused.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
            if (focused != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val rect = Rect()
                focused.getBoundsInScreen(rect)
                if (!rect.isEmpty) {
                    return tapScreen(rect.centerX().toFloat(), rect.centerY().toFloat())
                }
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    fun tapScreen(x: Float, y: Float): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 50)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    private fun performScrollSwipe(dirX: Int, dirY: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val dm = resources.displayMetrics
        val cx = dm.widthPixels / 2f
        val cy = dm.heightPixels / 2f
        val path = Path().apply {
            moveTo(cx, cy)
            lineTo(cx - dirX * 180f, cy - dirY * 140f)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, 120)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    fun injectTextToFocusedField(text: String): Boolean {
        return try {
            val root = rootInActiveWindow ?: return false
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
            val existing = focused.text?.toString() ?: ""
            val newText = when (text) {
                "\b" -> if (existing.isNotEmpty()) existing.dropLast(1) else ""
                "\n" -> {
                    focused.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    return true
                }
                else -> existing + text
            }
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
            }
            focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        } catch (_: Exception) {
            false
        }
    }
}
