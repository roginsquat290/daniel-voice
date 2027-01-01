package com.pasapasdev.guidage

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings

/**
 * Les réglages d'Android dont Guidâge a besoin, et l'écran à ouvrir pour chacun.
 */
object Permissions {

    enum class AccState { OFF, ON_BUT_STOPPED, RUNNING }

    fun component(ctx: Context) = ComponentName(ctx, ControlService::class.java)

    fun accessibilityState(ctx: Context): AccState {
        if (ControlService.isRunning) return AccState.RUNNING
        val list = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
        val me = component(ctx).flattenToString()
        val short = component(ctx).flattenToShortString()
        val on = list.split(':').any { it.equals(me, true) || it.equals(short, true) }
        return if (on) AccState.ON_BUT_STOPPED else AccState.OFF
    }

    /** Android 13 et plus récent peut refuser ce réglage, d'abord, à une application qui ne vient pas du Play Store. */
    val RESTRICTED: Boolean get() = Build.VERSION.SDK_INT >= 33 && !Edition.PLAY

    /** Installée depuis un fichier téléchargé : Android refusera la première fois. */
    fun likelyRestricted(ctx: Context): Boolean = RESTRICTED && Build.VERSION.SDK_INT >= 33 && try {
        ctx.packageManager.getInstallSourceInfo(ctx.packageName).packageSource.let { it == PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE || it == PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE }
    } catch (_: Exception) {
        false
    }

    fun isXiaomi() = Build.MANUFACTURER.lowercase().let { it.contains("xiaomi") || it.contains("redmi") || it.contains("poco") }

    /** Ne pas être mis en veille : une demande directe à Android ou, dans l'édition play, sa liste où l'utilisateur choisit Guidâge. */
    fun batteryIntent(ctx: Context): Intent =
        if (Edition.ASK_BATTERY) @Suppress("BatteryLife") Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
        else Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

    /** Le geste à faire sur l'écran ouvert par [batteryIntent]. */
    val BATTERY_HOW: String get() = if (Edition.ASK_BATTERY) tr("Touche le bouton puis « {0} ».", sys("Autoriser"))
    else tr("Dans la liste, affiche toutes les applis (menu en haut), touche Guidâge, puis choisis « {0} ».", sys("Ne pas optimiser"))

    /**
     * Réglage qui empêche le fabricant d'arrêter Guidâge en arrière-plan :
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
     * Les écrans possibles, du plus direct au plus général. Certains téléphones (Xiaomi notamment) refusent
     * l'accès direct à la fiche de Guidâge : on essaie alors la liste d'accessibilité, puis les réglages.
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

    /** Certaines marques rangent Guidâge dans une liste de plus, à l'intérieur de la page « Accessibilité ». */
    fun accessibilityFolder(brand: String = Build.MANUFACTURER): String = brand.lowercase().let { b ->
        when {
            "samsung" in b -> sys("Applications installées")
            "xiaomi" in b || "redmi" in b || "poco" in b -> sys("Applications téléchargées")
            else -> ""
        }
    }

    /** Quoi toucher dans la page d'Android, d'une phrase. Xiaomi ajoute une liste au début, et une page « Danger » à la fin. */
    fun turnOn(): String =
        if (isXiaomi()) tr("Touche « {0} », « Guidâge », puis l'interrupteur. Coche la petite case, attends, puis touche « {1} ».", accessibilityFolder(), "OK")
        else tr("Touche « Guidâge », puis l'interrupteur, puis « {0} ».", sys("Autoriser"))

    /** Chemin à suivre à la main si aucun bouton ne marche. */
    fun accessibilityPath(): String =
        listOf(sys("Paramètres"), if (isXiaomi()) sys("Paramètres supplémentaires") else "", sys("Accessibilité"), accessibilityFolder(), "Guidâge").filter { it.isNotEmpty() }.joinToString(" > ")

    fun appInfoIntent(ctx: Context, pkg: String = ctx.packageName): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
