package com.daniel.voice

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/** Liste les applications installées et ouvre celle qui correspond le mieux au nom prononcé. */
class AppLauncher(private val context: Context) {

    data class App(val label: String, val pkg: String)

    private var cache: List<App> = emptyList()
    private var cacheTime = 0L

    // Noms courants → mots-clés qu'on retrouve dans le nom du paquet
    private val aliases = mapOf(
        "appareil photo" to listOf("camera"),
        "camera" to listOf("camera"),
        "photos" to listOf("photos", "gallery"),
        "galerie" to listOf("gallery", "photos"),
        "telephone" to listOf("dialer", "phone", "contacts"),
        "messages" to listOf("messaging", "mms", "messages"),
        "sms" to listOf("messaging", "mms", "messages"),
        "parametres" to listOf("settings"),
        "reglages" to listOf("settings"),
        "horloge" to listOf("clock", "deskclock"),
        "reveil" to listOf("clock", "deskclock"),
        "calculatrice" to listOf("calculator"),
        "agenda" to listOf("calendar"),
        "calendrier" to listOf("calendar"),
        "navigateur" to listOf("chrome", "browser", "sbrowser"),
        "internet" to listOf("chrome", "browser", "sbrowser"),
        "play store" to listOf("vending"),
        "magasin" to listOf("vending"),
        "mail" to listOf("gm", "email"),
        "email" to listOf("gm", "email"),
        "musique" to listOf("music", "spotify", "deezer"),
        "fichiers" to listOf("files", "documentsui", "myfiles"),
        "carte" to listOf("maps"),
        "cartes" to listOf("maps"),
        "gps" to listOf("maps", "waze"),
        "contacts" to listOf("contacts"),
        "meteo" to listOf("weather")
    )

    fun apps(): List<App> {
        val now = System.currentTimeMillis()
        if (cache.isNotEmpty() && now - cacheTime < 60_000) return cache
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        val list = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        cache = list.map { App(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
        cacheTime = now
        return cache
    }

    fun find(spoken: String): App? {
        val q = TextUtil.norm(spoken)
        if (q.isEmpty()) return null
        val all = apps()
        var best: App? = null
        var bestScore = 0
        for (a in all) {
            var s = TextUtil.matchScore(q, a.label)
            aliases[q]?.let { keys ->
                if (keys.any { a.pkg.lowercase().contains(it) }) s = maxOf(s, 75)
            }
            if (s > bestScore) {
                bestScore = s; best = a
            }
        }
        return if (bestScore >= 55) best else null
    }

    fun launch(app: App): Boolean {
        val i = context.packageManager.getLaunchIntentForPackage(app.pkg) ?: return false
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return try {
            context.startActivity(i); true
        } catch (_: Exception) {
            false
        }
    }
}
