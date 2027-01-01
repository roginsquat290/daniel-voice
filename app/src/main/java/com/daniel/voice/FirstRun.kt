package com.daniel.voice

import android.content.Context
import java.io.File

/** Au premier lancement après une mise à jour depuis une version d'avant la 2.0 : rendre la place prise par les fonctions retirées. */
object FirstRun {
    private const val V2 = 31
    /** Modèles d'IA et de voix, téléchargés ou déballés par les anciennes versions. Jamais un fichier de l'utilisateur. */
    private val FOLDERS = listOf("models", "model-fr")
    private val SETTINGS = listOf("missions", "daniel_security", "daniel_optimizer", "applis")

    fun tidy(ctx: Context) {
        val prefs = Prefs(ctx)
        val before = prefs.lastVersionCode
        if (before == BuildConfig.VERSION_CODE) return
        prefs.lastVersionCode = BuildConfig.VERSION_CODE
        if (before >= V2) return
        val app = ctx.applicationContext
        Thread {
            listOfNotNull(app.getExternalFilesDir(null), app.filesDir).forEach { d -> FOLDERS.forEach { File(d, it).deleteRecursively() } }
            File(app.cacheDir, "litertlm").deleteRecursively()
            File(app.filesDir, "storage_history.json").delete()
            SETTINGS.forEach { app.deleteSharedPreferences(it) }
        }.start()
    }
}
