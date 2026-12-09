package com.ultratv.launcher.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.ultratv.launcher.utils.Constants

class PackageChangeReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "PackageChangeReceiver"
        const val ACTION_APPS_CHANGED = Constants.ACTION_APPS_CHANGED
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pkg = intent.data?.schemeSpecificPart ?: "unknown"

        when (action) {
            Intent.ACTION_PACKAGE_ADDED -> Log.i(TAG, "Package added: $pkg")
            Intent.ACTION_PACKAGE_REMOVED -> Log.i(TAG, "Package removed: $pkg")
            Intent.ACTION_PACKAGE_REPLACED -> Log.i(TAG, "Package replaced: $pkg")
        }

        val localIntent = Intent(ACTION_APPS_CHANGED).apply {
            putExtra("package_name", pkg)
            putExtra("change_action", action)
        }
        LocalBroadcastManager.getInstance(context).sendBroadcast(localIntent)
    }
}
