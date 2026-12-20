package com.daniel.voice

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Tuile dans les réglages rapides : un appui = parler à Daniel. */
class DanielTileService : TileService() {
    override fun onStartListening() {
        qsTile?.let {
            it.state = if (VoiceService.isRunning) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            it.updateTile()
        }
    }

    override fun onClick() {
        if (VoiceService.isRunning) {
            VoiceService.instance?.listenNow()
            return
        }
        // Le micro ne peut être démarré que depuis l'appli au premier plan : on l'ouvre.
        val i = Intent(this, MainActivity::class.java)
            .setAction(MainActivity.ACTION_LISTEN)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(i)
        }
    }
}
