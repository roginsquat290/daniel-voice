package com.daniel.voice

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper

/** Ouvre une application installée d'après le nom prononcé. La liste vient de l'index commun [InstalledApps], toujours à jour. */
class AppLauncher(private val context: Context) {

    val index: InstalledApps get() = InstalledApps.of(context)

    /** Lit la liste d'avance, en arrière-plan, pour que la première commande n'attende pas. */
    fun prepare() {
        Handler(Looper.getMainLooper()).postDelayed({ index.warmUp() }, 3_000)
    }

    /** Applis lançables, par ordre alphabétique. */
    fun apps(): List<InstalledApp> = index.all()

    /** Ce que désigne ce nom : une appli, plusieurs, un service pas installé, ou rien. */
    fun match(spoken: String): AppMatch = index.match(spoken)

    /**
     * L'appli qui correspond le mieux, sans poser de question (utilisée par l'IA et le dépannage).
     * Le nom doit être toute la phrase : une phrase qui contient par hasard un nom d'appli ne trouve rien.
     */
    fun find(spoken: String): InstalledApp? = when (val m = match(spoken)) {
        is AppMatch.One -> m.app
        is AppMatch.Several -> m.apps.first()
        else -> null
    }

    /**
     * Les paquets qui servent d'écran d'accueil. Les Paramètres d'Android se déclarent aussi, pour le tout premier démarrage du
     * téléphone : ce n'est pas un écran d'accueil.
     */
    fun homes(): Set<String> = try {
        context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .mapNotNull { it.activityInfo?.packageName }.toSet() - "com.android.settings"
    } catch (_: Exception) {
        emptySet()
    }

    /** Lance l'appli. false si elle n'est plus là (l'index est alors corrigé) ou si Android refuse. */
    fun launch(app: InstalledApp): Boolean {
        val i = index.launchIntent(app) ?: return false
        // Par le service d'accessibilité s'il tourne : Android accepte alors l'ouverture depuis l'arrière-plan
        val ctx: Context = ControlService.instance ?: context
        return try {
            ctx.startActivity(i); true
        } catch (_: Exception) {
            false
        }
    }
}
