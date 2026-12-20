package com.daniel.voice

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Au démarrage du téléphone. Android interdit d'ouvrir le micro directement ici :
 * c'est le service d'accessibilité (relancé automatiquement par Android) qui redémarre l'écoute.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val prefs = Prefs(context)
        if (prefs.startOnBoot && ControlService.isRunning && !VoiceService.isRunning) {
            try {
                VoiceService.start(context)
            } catch (_: Exception) {
            }
        }
    }
}
