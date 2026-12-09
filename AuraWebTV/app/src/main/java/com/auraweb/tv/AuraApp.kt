package com.auraweb.tv

import android.app.Application
import android.os.Build
import android.os.Looper
import android.webkit.WebSettings
import android.webkit.WebView

/**
 * Application entry point that warms up the WebView Chromium engine off the critical frame
 * so initial page open is near-instant on low-RAM Android TV boxes.
 */
class AuraApp : Application() {

    override fun onCreate() {
        super.onCreate()
        Looper.myQueue().addIdleHandler {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    WebSettings.getDefaultUserAgent(this)
                } else {
                    WebView(this).destroy()
                }
            } catch (_: Throwable) {
            }
            false
        }
    }
}
