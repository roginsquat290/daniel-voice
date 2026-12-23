package com.daniel.voice

import android.Manifest
import android.app.Activity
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
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast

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
    private const val HELP_ID = 78
    const val ACTION_FIX = "com.daniel.voice.FIX"

    fun granted(ctx: Context, p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    // ------------------------------------------------------------------ poser la question d'Android

    /** Plus vite que ça, personne n'a pu lire la question ni y répondre : Android ne l'a pas affichée. */
    private const val NO_QUESTION_MS = 1_200L
    private var askedAt = 0L
    private var refusedOnce = false

    /** Pose la question d'Android. L'écran passe ensuite la réponse à [openIfNotAsked]. */
    fun ask(a: Activity, perms: Array<String>, code: Int) {
        askedAt = SystemClock.uptimeMillis()
        refusedOnce = perms.any { a.shouldShowRequestPermissionRationale(it) }
        a.requestPermissions(perms, code)
    }

    /**
     * Après deux refus, Android ne pose plus la question : il répond « non » aussitôt et le bouton paraît cassé. Daniel ouvre alors la page
     * où l'autorisation se donne encore, et renvoie true.
     */
    fun openIfNotAsked(a: Activity, perms: Array<out String>, results: IntArray): Boolean {
        val refused = perms.filterIndexed { i, _ -> results.getOrNull(i) != PackageManager.PERMISSION_GRANTED }
        val asked = refusedOnce || refused.any { a.shouldShowRequestPermissionRationale(it) } || SystemClock.uptimeMillis() - askedAt > NO_QUESTION_MS
        if (refused.isEmpty() || asked || !openFirst(a, listOf(appInfoIntent(a)))) return false
        val line = if (refused.all { it == "android.permission.POST_NOTIFICATIONS" }) "Notifications" else "Autorisations"
        Toast.makeText(a, "Android ne pose plus la question. Touche « $line », puis autorise ce dont Daniel a besoin.", Toast.LENGTH_LONG).show()
        return true
    }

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
                    "Pour que Daniel t'entende.",
                    "Touche le bouton puis « Autoriser ».",
                    "Autoriser le micro"
                )
            )
        }
        if (Build.VERSION.SDK_INT >= 33 && !granted(ctx, Manifest.permission.POST_NOTIFICATIONS)) {
            out.add(
                Missing(
                    "notif", "Les notifications",
                    "Daniel affiche une notification tant qu'il écoute (obligatoire sur Android) et te prévient s'il manque un réglage.",
                    "Touche le bouton puis « Autoriser ».",
                    "Autoriser les notifications"
                )
            )
        }
        when (accessibilityState(ctx)) {
            AccState.OFF -> out.add(
                Missing(
                    "acc", "Le contrôle de l'écran (accessibilité)",
                    "C'est ce qui permet à Daniel d'appuyer sur les boutons, de faire défiler et d'écrire à ta place dans tes applis. " +
                        "Sans lui, il les ouvre et te répond, mais ne peut rien toucher dedans.",
                    "Le bouton ouvre directement le bon réglage : active « Daniel – contrôle vocal », accepte, puis reviens avec la flèche retour." +
                        if (Build.VERSION.SDK_INT >= 33)
                            "\n\nSi l'interrupteur est grisé (« paramètre restreint ») : touche « Infos sur l'appli » ci-dessous, puis ⋮ en haut à droite > « Autoriser les paramètres restreints », et réessaie."
                        else "",
                    "Activer le contrôle de l'écran"
                )
            )
            AccState.ON_BUT_STOPPED -> out.add(
                Missing(
                    "acc", "Le contrôle de l'écran est bloqué",
                    "Il est activé mais Android l'a mis en veille (cela arrive après une mise à jour ou une économie de batterie).",
                    "Le bouton ouvre le réglage : désactive « Daniel – contrôle vocal », puis réactive-le " +
                        "(sinon, à la main : ${accessibilityPath()}).\n\n" +
                        "Pour que ça ne revienne pas, touche ensuite « Empêcher qu'Android l'arrête »" +
                        (if (isXiaomi()) " et active le démarrage automatique de Daniel." else " et choisis « Sans restriction » ou « Ne pas optimiser »."),
                    "Relancer le contrôle de l'écran"
                )
            )
            AccState.RUNNING -> {}
        }
        return out
    }

    fun allGood(ctx: Context) = missingRequired(ctx).isEmpty()

    fun isXiaomi() = Build.MANUFACTURER.lowercase().let { it.contains("xiaomi") || it.contains("redmi") || it.contains("poco") }

    /** Ne pas être mis en veille : une demande directe à Android ou, dans l'édition play, sa liste où l'utilisateur choisit Daniel. */
    fun batteryIntent(ctx: Context): Intent =
        if (Edition.ASK_BATTERY) @Suppress("BatteryLife") Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
        else Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

    /** Le geste à faire sur l'écran ouvert par [batteryIntent]. */
    val BATTERY_HOW = if (Edition.ASK_BATTERY) "Touche le bouton puis « Autoriser »."
    else "Dans la liste, affiche toutes les applis (menu en haut), touche Daniel, puis choisis « Ne pas optimiser »."

    /**
     * Réglage qui empêche le fabricant d'arrêter Daniel en arrière-plan :
     * démarrage automatique (Xiaomi, Huawei, Oppo, Vivo…), sinon l'optimisation de batterie, sinon les infos de l'appli.
     */
    fun keepAliveIntent(ctx: Context): Intent {
        val pm = ctx.packageManager
        val candidates = listOf(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
        )
        for (c in candidates) {
            val i = Intent().setComponent(c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (i.resolveActivity(pm) != null) return i
        }
        val pmgr = ctx.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        if (!pmgr.isIgnoringBatteryOptimizations(ctx.packageName)) {
            val i = batteryIntent(ctx)
            if (i.resolveActivity(pm) != null) return i
        }
        return appInfoIntent(ctx)
    }

    /**
     * Ouvre le réglage d'accessibilité au plus près de Daniel :
     * la page de Daniel elle-même quand Android le permet, sinon la liste avec Daniel mis en évidence.
     */
    fun accessibilityIntent(ctx: Context): Intent = accessibilityIntents(ctx).first()

    /**
     * Les écrans possibles, du plus direct au plus général. Certains téléphones (Xiaomi notamment) refusent
     * l'accès direct à la fiche de Daniel : on essaie alors la liste d'accessibilité, puis les réglages.
     */
    fun accessibilityIntents(ctx: Context): List<Intent> {
        val comp = component(ctx).flattenToString()
        val out = mutableListOf<Intent>()
        if (Build.VERSION.SDK_INT >= 31 && !isXiaomi()) {
            out.add(Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                .putExtra(Intent.EXTRA_COMPONENT_NAME, comp)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        val args = Bundle().apply { putString(":settings:fragment_args_key", comp) }
        out.add(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .putExtra(":settings:fragment_args_key", comp)
            .putExtra(":settings:show_fragment_args", args)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        out.add(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        out.add(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return out
    }

    /** Ouvre le premier écran qui accepte de s'ouvrir. */
    fun openFirst(ctx: Context, intents: List<Intent>): Boolean {
        for (i in intents) {
            try {
                ctx.startActivity(i); return true
            } catch (_: Exception) {
            }
        }
        return false
    }

    /** Chemin à suivre à la main si aucun bouton ne marche. */
    fun accessibilityPath(): String =
        if (isXiaomi()) "Paramètres > Paramètres supplémentaires > Accessibilité > Applications téléchargées > Daniel"
        else "Paramètres > Accessibilité > Applications installées (ou Services) > Daniel"

    /** Accès à tous les fichiers (Android 11 et plus) : la fiche de Daniel, sinon la liste des applis. */
    fun allFilesIntents(ctx: Context): List<Intent> = if (Build.VERSION.SDK_INT < 30) emptyList() else listOf(
        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}")),
        Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
    )

    fun appInfoIntent(ctx: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Notification « il manque un réglage » ; un appui ouvre l'appli sur l'écran de réglage. */
    fun notifyMissing(ctx: Context, text: String? = null) {
        val missing = missingRequired(ctx)
        if (missing.isEmpty()) {
            cancelNotification(ctx); return
        }
        val body = text ?: "À régler : " + missing.joinToString(", ") { it.title.lowercase() } + ". Touche ici, c'est rapide."
        post(ctx, NOTIF_ID, R.drawable.ic_mic, "Daniel a besoin d'un réglage", body, Intent(ctx, MainActivity::class.java).setAction(ACTION_FIX))
    }

    /** Le geste suivant, pendant qu'on est dans une autre appli ; un appui ramène sur [back]. */
    fun notifyHelp(ctx: Context, title: String, body: String, back: Intent) =
        post(ctx, HELP_ID, R.drawable.ic_help, title, body, back.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))

    private fun post(ctx: Context, id: Int, icon: Int, title: String, body: String, open: Intent) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Réglages de Daniel", NotificationManager.IMPORTANCE_HIGH))
        val n = android.app.Notification.Builder(ctx, CHANNEL).setSmallIcon(icon)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(android.app.Notification.BigTextStyle().bigText(body))
            .setContentIntent(PendingIntent.getActivity(ctx, id, open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setAutoCancel(true)
            .build()
        try {
            nm.notify(id, n)
        } catch (_: SecurityException) {
        }
    }

    private fun cancel(ctx: Context, id: Int) = (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(id)
    fun cancelNotification(ctx: Context) = cancel(ctx, NOTIF_ID)
    fun cancelHelp(ctx: Context) = cancel(ctx, HELP_ID)
}
