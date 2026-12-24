package com.daniel.voice

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File

/** Chaque phrase que la documentation propose de dire est comprise par Daniel, sans IA. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DocsPhrasesTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "CHANGELOG.md").exists() }

    /** Les phrases des listes : « … », avant l'explication qui suit les deux-points. */
    private fun phrases(path: String) = File(root, path).readLines().map { it.replace('\u00A0', ' ') }.filter { it.trimStart().startsWith("- «") }
        .flatMap { line -> Regex("« ([^»]+) »").findAll(line.replace(Regex(" » :.*$"), " »")).map { it.groupValues[1] } }

    /** Celles des images : ce que dit la personne dans docs/images/source/generer.mjs. */
    private fun drawn() = Regex("\\b(?:dit|autre)\\(\"« (.+?) »\"").findAll(File(root, "docs/images/source/generer.mjs").readText())
        .map { it.groupValues[1].replace("<br>", " ").replace('’', '\'').removePrefix("Daniel, ") }.toList()

    @Test
    fun everyPhraseIsUnderstood() {
        val app: Application = ApplicationProvider.getApplicationContext()
        // Un téléphone ordinaire : les applis citées en exemple y sont
        FakeApps(app).apply {
            chrome(); youtube(); leboncoin(); facebook(); deezer()
            install("WhatsApp", "com.whatsapp"); install("Maps", "com.google.android.apps.maps"); install("Waze", "com.waze"); install("Météo", "fr.exemple.meteo")
        }
        val said = mutableListOf<String>()
        val cp = CommandProcessor(app, Prefs(app), object : CommandProcessor.Listener {
            override fun say(text: String) { said.add(text) }
            override fun status(text: String) {}
            override fun stopListening() {}
            override fun needAccessibility() {}
            override fun expectFollowUp(prompt: String, handler: (String) -> Unit) {}
        })
        val all = (phrases("README.md") + phrases("docs/COMMANDES.md") + drawn()).distinct()
        assertTrue("trop peu de phrases lues : ${all.size}", all.size > 120)
        val missed = mutableListOf<String>()
        // Comprises seulement pendant une action : la photo qu'on déclenche, un geste montré, la fin d'une démonstration
        for (phrase in all - setOf("vas-y", "c'est fait", "c'est fini")) {
            said.clear()
            cp.handle(phrase) { missed.add(phrase) }
            ShadowLooper.idleMainLooper()
            said.firstOrNull { it.startsWith("Erreur") }?.let { missed.add("$phrase ($it)") }
        }
        assertEquals(emptyList<String>(), missed)
    }
}
