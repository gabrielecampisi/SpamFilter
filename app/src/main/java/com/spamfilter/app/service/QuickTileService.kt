package com.spamfilter.app.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.spamfilter.app.data.Prefs

/** Tile rapido nelle impostazioni rapide Android: mette in pausa o riattiva la protezione. */
class QuickTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val prefs = Prefs(this)
        val now = System.currentTimeMillis()
        prefs.pauseUntil = if (prefs.pauseUntil > now) 0L else now + 3600_000L
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val prefs = Prefs(this)
        val paused = prefs.pauseUntil > System.currentTimeMillis()
        tile.state = when {
            !prefs.protectionEnabled -> Tile.STATE_INACTIVE
            paused -> Tile.STATE_INACTIVE
            else -> Tile.STATE_ACTIVE
        }
        tile.label = "SpamFilter"
        tile.subtitle = when {
            !prefs.protectionEnabled -> "Disattivato"
            paused -> "In pausa"
            prefs.monitorOnly -> "Solo monitoraggio"
            else -> "Protezione attiva"
        }
        tile.updateTile()
    }
}
