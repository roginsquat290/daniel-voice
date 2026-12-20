package com.daniel.voice

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Juste après une mise à jour de Daniel : on vérifie que les réglages sont toujours en place. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (Permissions.allGood(context)) {
            Permissions.cancelNotification(context)
        } else {
            Permissions.notifyMissing(
                context,
                "Daniel vient d'être mis à jour et Android a désactivé un réglage. Touchez ici pour le réactiver en un instant."
            )
        }
    }
}
