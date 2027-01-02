package com.pasapasdev.guidage

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Chaque exemple que la documentation propose d'écrire est compris par Guidâge, sans IA. */
@RunWith(RobolectricTestRunner::class)
class DocsPhrasesTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "CHANGELOG.md").exists() }

    /** Les exemples des listes : « … », avant l'explication qui suit les deux-points. */
    private fun phrases(path: String) = File(root, path).readLines().map { it.replace('\u00A0', ' ') }.filter { it.trimStart().startsWith("- «") }
        .flatMap { line -> Regex("« ([^»]+) »").findAll(line.replace(Regex(" » :.*$"), " »")).map { it.groupValues[1] } }

    private fun understood(app: Application, p: String): Boolean {
        if (Regex("^(?:Quand|Si|Tous|Toutes|Chaque|Un jour sur|À \\d|Dans \\d|Rappelle-moi|[Ww]hen|Every|Remind me|In \\d).*").matches(p)) {
            val a = Automations.read(p) ?: return false
            return a.actions.all { RuleActions.parse(app, it) != null }
        }
        val goal = Phrases.goal(p) ?: return false
        return when (Hand.way(app, p, goal)) { is Hand.Way.Setting, Hand.Way.Read, Hand.Way.Steps -> true; else -> ReadyAnswers.find(p, AnswerActivity.brand) != null }
    }

    @Test
    fun everyExampleIsUnderstood() {
        val app: Application = ApplicationProvider.getApplicationContext()
        // Un téléphone ordinaire : les applis citées en exemple y sont
        FakeApps(app).apply {
            chrome(); youtube(); leboncoin(); facebook(); deezer()
            install("WhatsApp", "com.whatsapp"); install("Maps", "com.google.android.apps.maps"); install("Messages", "com.google.android.apps.messaging"); install("Gmail", "com.google.android.gm")
            install("Photos", "com.google.android.apps.photos"); install("Contacts", "com.google.android.contacts"); install("Horloge", "com.google.android.deskclock"); install("Play Store", "com.android.vending")
            install("Téléphone", "com.google.android.dialer")
        }
        Knacks(app).keep("écrire à Marie", listOf(TaskStep(TaskStep.Kind.TAP, "Marie")))
        val all = (phrases("README.md") + phrases("docs/EXEMPLES.md")).distinct()
        assertTrue("trop peu d'exemples lus : ${all.size}", all.size >= 60)
        assertEquals(emptyList<String>(), all.filterNot { understood(app, it) })
    }

    /** La page d'accueil anglaise, et ce que l'examinateur de Google est invité à écrire. */
    @Test
    fun everyEnglishExampleIsUnderstood() {
        val app: Application = ApplicationProvider.getApplicationContext()
        Lang.now = Lang.ENGLISH; Lang.phone = Lang.ENGLISH
        FakeApps(app).apply { chrome(); install("WhatsApp", "com.whatsapp"); install("Contacts", "com.google.android.contacts"); install("Photos", "com.google.android.apps.photos") }
        val home = File(root, "README.en.md").readLines().filter { it.startsWith("- “") }.flatMap { line -> Regex("“([^”]+)”").findAll(line).map { it.groupValues[1] } }
        val play = Regex("type: ([^.]+)\\.").findAll(File(root, "docs/play/DECLARATIONS.md").readText()).map { it.groupValues[1] }.toList()
        assertTrue("trop peu d'exemples lus : $home, $play", home.size >= 6 && play.size == 3)
        assertEquals(emptyList<String>(), (home + play).filterNot { understood(app, it) })
    }
}
