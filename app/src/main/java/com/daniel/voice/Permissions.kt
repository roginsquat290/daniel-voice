package com.daniel.voice

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings

/**
 * Point unique sur les autorisations de Daniel : ce qui manque, pourquoi, et l'écran à ouvrir pour le régler.
 */
object Permissions {

    enum class AccState { OFF, ON_BUT_STOPPED, RUNNING }

    data class Missing(
        val id: String,
        val title: String,
        val why: String,
        val how: String,
        val button: String
    )

    private const val CHANNEL = "daniel_setup"
    private const val NOTIF_ID = 77
    const val ACTION_FIX = "com.daniel.voice.FIX"

    fun granted(ctx: Context, p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    fun component(ctx: Context) = ComponentName(ctx, ControlService::class.java)

    fun accessibilityState(ctx: Context): AccState {
        if (ControlService.isRunning) return AccState.RUNNING
        val list = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
        val me = component(ctx).flattenToString()
        val short = component(ctx).flattenToShortString()
        val on = list.split(':').any { it.equals(me, true) || it.equals(short, true) }
        return if (on) AccState.ON_BUT_STOPPED else AccState.OFF
    }

    /** Autorisations indispensables qui manquent, dans l'ordre où les régler. */
    fun missingRequired(ctx: Context): List<Missing> {
        val out = mutableListOf<Missing>()
        if (!granted(ctx, Manifest.permission.RECORD_AUDIO)) {
            out.add(
                Missing(
                    "mic", "Le micro",
                    "Pour que Daniel vous entende.",
                    "Touchez le bouton puis « Autoriser ».",
                    "🎤 Autoriser le micro"
                )
            )
        }
        when (accessibilityState(ctx)) {
            AccState.OFF -> out.add(
                Missing(
                    "acc", "Le contrôle de l'écran (accessibilité)",
                    "C'est ce qui permet à Daniel d'appuyer sur les boutons, de faire défiler et d'écrire à votre place. " +
                        "Sans lui, Daniel ne peut presque rien faire.",
                    "Le bouton ouvre directement le bon réglage : activez « Daniel – contrôle vocal », acceptez, puis revenez avec la flèche retour." +
                        if (Build.VERSION.SDK_INT >= 33)
                            "\n\nSi l'interrupteur est grisé (« paramètre restreint ») : touchez « Infos sur l'appli » ci-dessous, puis ⋮ en haut à droite > « Autoriser les paramètres restreints », et réessayez."
                        else "",
                    "♿ Activer le contrôle de l'écran"
                )
            )
            AccState.ON_BUT_STOPPED -> out.add(
                Missing(
                    "acc", "Le contrôle de l'écran est bloqué",
                    "Il est activé mais Android l'a mis en veille (cela arrive après une mise à jour ou une économie de batterie).",
                    "Le bouton ouvre le réglage : désactivez « Daniel – contrôle vocal », puis réactivez-le.",
                    "♿ Relancer le contrôle de l'écran"
                )
            )
            AccState.RUNNING -> {}
        }
        if (Build.VERSION.SDK_INT >= 33 && !granted(ctx, Manifest.permission.POST_NOTIFICATIONS)) {
            out.add(
                Missing(
                    "notif", "Les notifications",
                    "Daniel affiche une notification tant qu'il écoute (obligatoire sur Android) et vous prévient s'il manque un réglage.",
                    "Touchez le bouton puis « Autoriser ».",
                    "🔔 Autoriser les notifications"
                )
            )
        }
        return out
    }

    fun allGood(ctx: Context) = missingRequired(ctx).isEmpty()

    /**
     * Ouvre le réglage d'accessibilité au plus près de Daniel :
     * la page de Daniel elle-même quand Android le permet, sinon la liste avec Daniel mis en évidence.
     */
    fun accessibilityIntent(ctx: Context): Intent {
        val comp = component(ctx).flattenToString()
        if (Build.VERSION.SDK_INT >= 31) {
            val direct = Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                .putExtra(Intent.EXTRA_COMPONENT_NAME, comp)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (direct.resolveActivity(ctx.packageManager) != null) return direct
        }
        val args = Bundle().apply { putString(":settings:fragment_args_key", comp) }
        return Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .putExtra(":settings:fragment_args_key", comp)
            .putExtra(":settings:show_fragment_args", args)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun appInfoIntent(ctx: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Notification « il manque un réglage » ; un appui ouvre l'appli sur l'écran de réglage. */
    fun notifyMissing(ctx: Context, text: String? = null) {
        val missing = missingRequired(ctx)
        if (missing.isEmpty()) {
            cancelNotification(ctx); return
        }
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Réglages de Daniel", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val open = PendingIntent.getActivity(
            ctx, 5,
            Intent(ctx, MainActivity::class.java).setAction(ACTION_FIX).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val body = text ?: "À régler : " + missing.joinToString(", ") { it.title.lowercase() } + ". Touchez ici, c'est rapide."
        val b = if (Build.VERSION.SDK_INT >= 26) android.app.Notification.Builder(ctx, CHANNEL)
        else @Suppress("DEPRECATION") android.app.Notification.Builder(ctx)
        val n = b.setSmallIcon(R.drawable.ic_mic)
            .setContentTitle("Daniel a besoin d'un réglage")
            .setContentText(body)
            .setStyle(android.app.Notification.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            nm.notify(NOTIF_ID, n)
        } catch (_: SecurityException) {
        }
    }

    fun cancelNotification(ctx: Context) {
        (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIF_ID)
    }
}
