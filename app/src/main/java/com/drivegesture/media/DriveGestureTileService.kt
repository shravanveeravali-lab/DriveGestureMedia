package com.drivegesture.media

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Quick Settings tile so the user can toggle Driving Gesture Mode
 * right next to Wi-Fi, Bluetooth, and Flashlight — like a built-in setting.
 */
class DriveGestureTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        syncTileState()
    }

    override fun onClick() {
        super.onClick()
        val next = !AppPrefs.isEnabled(this)
        AppPrefs.setEnabled(this, next)
        if (next) {
            DrivingMonitorService.start(this)
        } else {
            DrivingMonitorService.stop(this)
        }
        syncTileState()
    }

    private fun syncTileState() {
        val tile = qsTile ?: return
        val enabled = AppPrefs.isEnabled(this)
        tile.state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_label)
        tile.updateTile()
    }
}
