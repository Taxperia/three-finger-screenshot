package com.taxperia.ucparmakss

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Hızlı ayarlar kutucuğu: hareket kullanılamadığında yedek yol. */
class CaptureTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        if (TouchBridge.client == null) {
            GestureService.start(this)
            CaptureFlow.toast(applicationContext, "Shizuku bağlı değil. 3 Parmak SS uygulamasını açıp kontrol et.")
            return
        }
        CaptureFlow.start(this, fromGesture = false)
    }
}
