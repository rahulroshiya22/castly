package com.ultratv.launcher.services

import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.widget.TextView

/**
 * Lightweight invisible/compact TV IME that accepts real-time text and keystrokes
 * from the Phone Companion app and commits them directly into any TV app input field.
 */
class RemoteKeyboardService : InputMethodService() {

    companion object {
        @Volatile
        var instance: RemoteKeyboardService? = null
            private set

        fun isActive(): Boolean = instance != null
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) instance = null
    }

    override fun onCreateInputView(): View {
        return TextView(this).apply {
            text = "📱 TV Launcher Phone Keyboard Active — Type on your phone"
            textSize = 13f
            setTextColor(0xFF00D2FF.toInt())
            setBackgroundColor(0xE616213E.toInt())
            setPadding(28, 16, 28, 16)
        }
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    fun commitRemoteText(text: String): Boolean {
        val ic = currentInputConnection ?: return false
        mainHandler.post {
            when (text) {
                "\b" -> {
                    val selected = ic.getSelectedText(0)
                    if (selected.isNullOrEmpty()) {
                        ic.deleteSurroundingText(1, 0)
                    } else {
                        ic.commitText("", 1)
                    }
                }
                "\n" -> {
                    sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
                }
                else -> {
                    ic.commitText(text, 1)
                }
            }
        }
        return true
    }

    fun sendRemoteKey(keyCode: Int): Boolean {
        val ic = currentInputConnection ?: return false
        mainHandler.post {
            try {
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            } catch (_: Exception) {
                sendDownUpKeyEvents(keyCode)
            }
        }
        return true
    }
}
