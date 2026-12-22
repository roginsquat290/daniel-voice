package com.daniel.voice

import android.app.Activity
import android.app.AppOpsManager
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast

/**
 * Sécurité d'un téléphone que le fabricant ne met plus à jour. Daniel ne peut pas installer le correctif Android
 * lui-même : il le dit honnêtement, puis guide vers les gestes qui ferment la plupart des portes d'entrée
 * (mise à jour système Google Play, Play Protect, applis, Chrome et WebView, sources inconnues, verrouillage, analyse Xiaomi).
 * Les étapes faites sont mémorisées (30 jours pour les gestes à refaire régulièrement).
 */
object SecurityAdvisor {

    data class Step(val key: String, val title: String, val text: String, val button: String, val auto: Boolean, val done: Boolean)

    class State(val unsupported: Boolean, val steps: List<Step>) {
        val doneCount get() = steps.count { it.done }
        val allDone get() = steps.isNotEmpty() && steps.all { it.done }
    }

    private const val VALID_MS = 30L * 86_400_000

    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences("daniel_security", Context.MODE_PRIVATE)

    fun isXiaomi() = Regex("xiaomi|redmi|poco", RegexOption.IGNORE_CASE).containsMatchIn(Build.MANUFACTURER + " " + Build.BRAND)

    /** L'utilisateur a cherché une mise à jour et il n'y en avait pas, pour ce correctif précis. */
    fun noUpdateConfirmed(ctx: Context, patch: String): Boolean = patch.isNotBlank() && sp(ctx).getString("no_update_patch", null) == patch

    fun setNoUpdate(ctx: Context, patch: String, confirmed: Boolean) {
        sp(ctx).edit().apply {
            if (confirmed) putString("no_update_patch", patch).putLong("no_update_at", System.currentTimeMillis()) else remove("no_update_patch")
        }.apply()
    }

    fun markStep(ctx: Context, key: String) = sp(ctx).edit().putLong("step_$key", System.currentTimeMillis()).apply()

    private fun stepDone(ctx: Context, key: String) = System.currentTimeMillis() - sp(ctx).getLong("step_$key", 0) < VALID_MS

    /** Score de la sécurité : honnête sur le correctif, mais qui reconnaît les protections en place. Pur, testé. */
    fun systemScore(patchAgeMonths: Int, unsupported: Boolean, done: Int, total: Int): Int {
        val base = when {
            patchAgeMonths < 0 -> 70
            patchAgeMonths <= 3 -> 100
            patchAgeMonths <= 6 -> 85
            patchAgeMonths <= 12 -> 62
            patchAgeMonths <= 24 -> 40
            else -> 22
        }
        if (total <= 0) return base
        // « Protégé autant que possible » : jusqu'à 80 quand toutes les étapes sont faites sur un téléphone abandonné
        return if (unsupported) maxOf(base, 30 + 50 * done / total) else minOf(100, base + 15 * done / total)
    }

    /** Applis autres que Daniel autorisées à installer des applis (sources inconnues). */
    @Suppress("DEPRECATION")
    fun unknownSourceApps(ctx: Context): List<String> {
        if (Build.VERSION.SDK_INT < 26) return emptyList()
        val pm = ctx.packageManager
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return emptyList()
        return try {
            pm.getInstalledPackages(PackageManager.GET_PERMISSIONS).filter { p ->
                val ai = p.applicationInfo ?: return@filter false
                p.packageName != ctx.packageName && (ai.flags and ApplicationInfo.FLAG_SYSTEM) == 0 &&
                    p.requestedPermissions?.contains(android.Manifest.permission.REQUEST_INSTALL_PACKAGES) == true &&
                    try {
                        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow("android:request_install_packages", ai.uid, p.packageName)
                        else ops.checkOpNoThrow("android:request_install_packages", ai.uid, p.packageName)
                        mode == AppOpsManager.MODE_ALLOWED
                    } catch (_: Exception) {
                        false
                    }
            }.map { p -> p.applicationInfo?.let { pm.getApplicationLabel(it).toString() } ?: p.packageName }.sorted()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun screenLocked(ctx: Context): Boolean = try {
        (ctx.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isDeviceSecure
    } catch (_: Exception) {
        true
    }

    /** Hors du fil principal (liste des applis). */
    fun state(ctx: Context, os: DeviceInfo.Os): State {
        val unknown = unknownSourceApps(ctx)
        val steps = buildList {
            add(Step("play_system", "Mise à jour système Google Play",
                "Google corrige lui-même une partie d'Android (modules du système) même quand le fabricant a arrêté. Installe ce qui est proposé.",
                "Ouvrir", false, stepDone(ctx, "play_system")))
            add(Step("play_protect", "Analyse Play Protect",
                "Lance une analyse : Play Protect repère et bloque les applis malveillantes connues.", "Analyser", false, stepDone(ctx, "play_protect")))
            add(Step("apps", "Mettre à jour toutes les applis",
                "Les applis à jour comblent leurs propres failles. Touche « Tout mettre à jour » dans le Play Store.", "Play Store", false, stepDone(ctx, "apps")))
            add(Step("browser", "Chrome et WebView à jour",
                "Le navigateur est la porte d'entrée la plus visée. Chrome et Android System WebView se mettent à jour par le Play Store, indépendamment du système.",
                "Vérifier", false, stepDone(ctx, "browser")))
            add(Step("unknown", "Pas d'installation hors Play Store",
                if (unknown.isEmpty()) "Aucune appli n'a le droit d'installer d'autres applis." +
                    if (Edition.SELF_UPDATE) " (Daniel le garde seulement pour ses propres mises à jour.)" else ""
                else "Ces applis peuvent installer d'autres applis : ${unknown.take(5).joinToString(", ")}${if (unknown.size > 5) "…" else ""}. Retire-leur ce droit.",
                "Réglages", true, unknown.isEmpty()))
            add(Step("lock", "Verrouillage de l'écran",
                if (screenLocked(ctx)) "Un code, un schéma ou une empreinte protège le téléphone." else "Aucun verrouillage : n'importe qui peut ouvrir le téléphone et ses comptes. Ajoute un code.",
                "Réglages", true, screenLocked(ctx)))
            if (isXiaomi()) add(Step("xiaomi_scan", "Analyse de sécurité Xiaomi",
                "L'appli Sécurité de Xiaomi analyse les applis installées et les réglages risqués.", "Analyser", false, stepDone(ctx, "xiaomi_scan")))
        }
        return State(noUpdateConfirmed(ctx, os.patch), steps)
    }

    const val CUSTOM_ROM_TEXT = "Pour les experts, il existe des systèmes communautaires (« ROM personnalisées », comme LineageOS) qui apportent des " +
        "correctifs récents à certains anciens modèles. Il faut déverrouiller le téléphone, ce qui efface toutes les données, peut le rendre " +
        "inutilisable en cas d'erreur et désactive parfois les applis bancaires. Daniel ne le fait pas à ta place et ne le conseille pas sans " +
        "sauvegarde complète et l'aide d'une personne compétente."

    // ------------------------------------------------------------------ ouverture des écrans (sûre, avec replis)

    private fun tryStart(a: Activity, vararg intents: Intent?): Boolean {
        for (i in intents) {
            if (i == null) continue
            try {
                a.startActivity(i)
                return true
            } catch (_: Exception) {
            }
        }
        return false
    }

    private fun comp(pkg: String, cls: String) = Intent().setComponent(ComponentName(pkg, cls))
    private fun launch(a: Activity, pkg: String) = try { a.packageManager.getLaunchIntentForPackage(pkg) } catch (_: Exception) { null }
    private fun market(id: String) = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$id")).setPackage("com.android.vending")
    private fun web(url: String) = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    private fun toast(a: Activity, t: String) = Toast.makeText(a, t, Toast.LENGTH_LONG).show()

    /** Ouvre le contrôle de mise à jour du système (Xiaomi : l'appli Mise à jour). */
    fun openSystemUpdate(a: Activity): Boolean = tryStart(
        a,
        if (isXiaomi()) launch(a, "com.android.updater") else null,
        if (isXiaomi()) comp("com.android.updater", "com.android.updater.MainActivity") else null,
        Intent("android.settings.SYSTEM_UPDATE_SETTINGS"),
        Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)
    )

    /** Ouvre l'écran d'une étape. Renvoie false si rien n'a pu s'ouvrir. Les étapes manuelles sont notées comme faites. */
    fun open(a: Activity, key: String): Boolean {
        val ok = when (key) {
            "play_system" -> tryStart(
                a,
                comp("com.android.vending", "com.google.android.finsky.systemupdateactivity.SettingsSecurityEntryPoint"),
                comp("com.android.vending", "com.google.android.finsky.systemupdateactivity.SystemUpdateActivity"),
                Intent("android.settings.MODULE_UPDATE_SETTINGS"),
                Intent(Settings.ACTION_SECURITY_SETTINGS)
            ).also { if (it) toast(a, "Cherche « Mise à jour du système Google Play » si l'écran ne s'ouvre pas directement dessus.") }
            "play_protect" -> tryStart(
                a,
                comp("com.google.android.gms", "com.google.android.gms.security.settings.VerifyAppsSettingsActivity"),
                Intent("com.google.android.gms.settings.SECURITY_SETTINGS").setPackage("com.google.android.gms")
            ) || tryStart(a, launch(a, "com.android.vending")).also {
                if (it) toast(a, "Dans le Play Store : touche ton profil, puis « Play Protect » et « Analyser ».")
            }
            "apps" -> tryStart(
                a,
                Intent("com.google.android.finsky.VIEW_MY_DOWNLOADS").setPackage("com.android.vending"),
                launch(a, "com.android.vending"),
                web("https://play.google.com/store/apps")
            ).also { if (it) toast(a, "Touche ton profil, « Gérer les applis et l'appareil », puis « Tout mettre à jour ».") }
            "browser" -> tryStart(a, market("com.google.android.webview"), market("com.android.chrome"), web("https://play.google.com/store/apps/details?id=com.android.chrome"))
                .also { if (it) toast(a, "Touche « Mettre à jour » s'il apparaît, puis fais de même pour Chrome.") }
            "unknown" -> tryStart(a, if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES) else null, Intent(Settings.ACTION_SECURITY_SETTINGS))
            "lock" -> tryStart(a, Intent(Settings.ACTION_SECURITY_SETTINGS), Intent(Settings.ACTION_SETTINGS))
            "xiaomi_scan" -> tryStart(
                a,
                comp("com.miui.securitycenter", "com.miui.securityscan.MainActivity"),
                launch(a, "com.miui.securitycenter"),
                comp("com.miui.securitycenter", "com.miui.securitycenter.Main")
            )
            else -> false
        }
        if (ok && key !in setOf("unknown", "lock")) markStep(a, key)
        if (!ok) toast(a, "Cet écran n'existe pas sur ce téléphone.")
        return ok
    }
}
