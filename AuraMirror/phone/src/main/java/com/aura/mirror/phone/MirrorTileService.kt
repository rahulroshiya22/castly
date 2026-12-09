package com.aura.mirror.phone

import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import androidx.media3.common.util.UnstableApi

@RequiresApi(Build.VERSION_CODES.N)
@UnstableApi
class MirrorTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        when {
            MirrorSenderService.isStreaming -> {
                startService(Intent(this, MirrorSenderService::class.java).setAction(MirrorSenderService.ACTION_STOP))
                refreshTile()
            }
            CastSessionService.isCasting -> {
                startService(Intent(this, CastSessionService::class.java).setAction(CastSessionService.ACTION_STOP))
                refreshTile()
            }
            else -> {
                val intent = Intent(this, PhoneMainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        when {
            MirrorSenderService.isStreaming -> {
                tile.state = Tile.STATE_ACTIVE
                tile.label = "Mirroring Live"
            }
            CastSessionService.isCasting -> {
                tile.state = Tile.STATE_ACTIVE
                tile.label = "Playing Video"
            }
            else -> {
                tile.state = Tile.STATE_INACTIVE
                tile.label = "Mirror BY RAHUL"
            }
        }
        tile.updateTile()
    }
}
