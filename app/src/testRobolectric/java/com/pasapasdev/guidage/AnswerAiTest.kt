package com.pasapasdev.guidage

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.res.Configuration
import android.provider.ContactsContract
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** L'IA répond la première, à toutes les questions. Les réponses écrites d'avance ne servent que de secours. */
@RunWith(RobolectricTestRunner::class)
class AnswerAiTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val screens = mutableListOf<ActivityController<AnswerActivity>>()
    /** Ce que l'IA a reçu, dans l'ordre. */
    private val sent = CopyOnWriteArrayList<AnswerAi.Ask>()
    private val calls = CopyOnWriteArrayList<CloudAi.Call>()

    @Before fun setUp() {
        Prefs(app).apply { apiKey = "cle-d-essai"; aiEnabled = true }
    }

    @After fun tearDown() {
        screens.forEach { try { it.pause().stop().destroy() } catch (_: Exception) {} }
        AnswerAi.wire = null; Prefs(app).apiKey = ""
        idle()
    }

    private fun idle(ms: Long = 300) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)
    private fun until(what: String, ok: () -> Boolean) {
        repeat(400) { if (!ok()) { Thread.sleep(5); idle(10) } }
        assertTrue("$what. Demandé : ${sent.map { it.prompt }}", ok())
    }

    /** [talk] : ce que fait l'IA, d'après la question. */
    private fun ai(talk: (AnswerAi.Ask, CloudAi.Call, (String) -> Unit) -> Unit) {
        AnswerAi.wire = { ask, _, call, write -> sent.add(ask); calls.add(call); talk(ask, call, write) }
    }
    private fun wait(call: CloudAi.Call) { repeat(3000) { if (!call.cancelled) Thread.sleep(5) } }

    private fun open(question: String? = null): AnswerActivity =
        Robolectric.buildActivity(AnswerActivity::class.java, AnswerActivity.intent(app, question)).also { screens.add(it) }.setup().get().also { idle(50) }
    private fun <T : View> Activity.tagged(tag: String): T? = window.decorView.findViewWithTag(tag)
    private fun Activity.text(tag: String) = tagged<TextView>(tag)?.takeIf { it.isShown }?.text?.toString()
    private fun Activity.touch(tag: String) { assertNotNull(tag, tagged<View>(tag)); tagged<View>(tag)!!.performClick(); idle(50) }
    private fun Activity.lines() = generateSequence(0) { it + 1 }.map { text("question:ligne$it") }.takeWhile { it != null }.map { it!! }.toList()
    private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    private fun Activity.all() = views(window.decorView).filterIsInstance<TextView>().filter { it.isShown }.map { it.text.toString() }
    private fun started() = generateSequence { shadowOf(app).nextStartedActivity }.toList()

    // ------------------------------------------------------------------ la réponse s'écrit

    @Test
    fun theAnswerShowsWhileItIsWritten() {
        val more = CountDownLatch(1); val end = CountDownLatch(1)
        ai { _, _, write ->
            write("Appuie sur Marche "); more.await(20, TimeUnit.SECONDS); write("et Volume moins.\n\n1. Affiche")
            end.await(20, TimeUnit.SECONDS); write(" la page.\n2. Appuie une seconde.")
        }
        val a = open("Comment faire une capture d'écran ?")
        until("le début s'affiche") { a.lines() == listOf("Appuie sur Marche") }
        more.countDown()
        until("la suite") { a.lines().firstOrNull() == "Appuie sur Marche et Volume moins." }
        assertNull("les boutons attendent la fin", a.tagged<View>("question:bouton0"))
        end.countDown()
        until("la fin s'affiche") { a.tagged<View>("question:ecouter") != null }
        assertEquals(listOf("Appuie sur Marche et Volume moins.", "1. Affiche la page.", "2. Appuie une seconde."), a.lines())
        assertNotNull("de quoi agir", a.tagged<View>("question:bouton0"))
        assertTrue("${a.all()}", a.all().any { it.startsWith("Réponse de Gemini, une IA") })
        assertEquals("une seule demande", 1, sent.size)
        assertTrue("l'IA sait ce qui est sûr : ${sent[0]}", sent[0].prompt.startsWith("Comment faire une capture d'écran") && sent[0].system.contains("Volume moins"))
    }

    /** Une question touchée dans la liste : même réponse. */
    @Test
    fun aTouchedQuestionGoesToTheAiToo() {
        ai { ask, _, write -> write("Réponse à « ${ask.prompt} »") }
        assertTrue(open().all().contains("Les questions que tout le monde se pose"))
        for (key in ReadyAnswers.LIST - ReadyAnswers.HOTSPOT - ReadyAnswers.NUMBER) {
            sent.clear()
            val a = open(ReadyAnswers.question(key))
            until(key) { a.tagged<View>("question:ecouter") != null }
            assertEquals(listOf("Réponse à « ${ReadyAnswers.question(key)} »"), a.lines()); assertEquals(1, sent.size)
            assertNull("l'IA est déjà là", a.tagged<View>("question:ia"))
        }
    }

    /** Un écran qui tourne ne repose pas la question. */
    @Test
    fun turningTheScreenAsksNothingMore() {
        val end = CountDownLatch(1)
        ai { _, _, write -> write("Vise le code"); end.await(20, TimeUnit.SECONDS); write(" et touche le lien.") }
        open("comment scanner un qr code")
        until("début") { screens.last().get().lines() == listOf("Vise le code") }
        screens.last().configurationChange(Configuration(app.resources.configuration).apply { orientation = Configuration.ORIENTATION_LANDSCAPE }); idle(50)
        end.countDown()
        until("fin") { screens.last().get().lines() == listOf("Vise le code et touche le lien.") }
        screens.last().recreate(); idle(50)
        assertEquals(listOf("Vise le code et touche le lien."), screens.last().get().lines())
        assertEquals(1, sent.size)
    }

    // ------------------------------------------------------------------ la réponse de secours

    @Test
    fun theWrittenAnswerIsOnlyTheSpare() {
        var works = false
        ai { _, _, write -> if (works) write("Vise le code avec l'appareil photo.") else throw CloudAi.CloudException("limite gratuite de Gemini atteinte") }
        val spare = ReadyAnswers.find("comment scanner un qr code", AnswerActivity.brand)!!.said
        val a = open("comment scanner un qr code ?")
        until("le secours") { a.text("question:echec") != null }
        assertTrue("${a.all()}", spare in a.all())
        assertEquals("L'IA n'a pas répondu : limite gratuite de Gemini atteinte. C'est ma réponse de secours.", a.text("question:echec"))
        works = true
        a.touch("question:redemander")
        until("l'IA répond enfin") { a.lines() == listOf("Vise le code avec l'appareil photo.") }
        assertNull(a.text("question:echec")); assertFalse(spare in a.all())
    }

    /** Google refuse la clé : la redemander ne servirait à rien, il en faut une autre. */
    @Test
    fun aRefusedKeyIsReplacedFromHere() {
        ai { _, _, _ -> throw CloudAi.CloudException(GeminiKey.REFUSED) }
        val a = open("comment scanner un qr code")
        until("le secours") { a.text("question:echec") != null }
        assertTrue(a.text("question:echec")!!.contains("Google refuse ta clé Gemini"))
        started(); a.touch("question:ia")
        assertEquals(AiSetupActivity::class.java.name, started().single().component!!.className)
    }

    /** L'IA incluse a sa limite du jour : sa propre clé, gratuite, permet de continuer. */
    @Test
    fun theLimitOfTheDayHasAWayOut() {
        ai { _, _, _ -> throw CloudAi.CloudException(IncludedAi.LIMIT) }
        val a = open("comment scanner un qr code")
        until("le secours") { a.text("question:echec") != null }
        assertEquals("L'IA n'a pas répondu : ${IncludedAi.LIMIT}. C'est ma réponse de secours.", a.text("question:echec"))
        started(); a.touch("question:ma_cle"); val page = started().single()
        assertEquals(AiSetupActivity::class.java.name, page.component!!.className); assertEquals(AiSetupActivity.ownKey(app).extras!!.keySet(), page.extras!!.keySet())
    }

    /** Elle ne répond ni ne refuse : la réponse de secours la remplace. */
    @Test
    fun aSilentAiIsNotWaitedForever() {
        ai { _, call, _ -> wait(call) }
        val a = open("comment scanner un qr code ?")
        idle(11_000); assertNull(a.text("question:echec"))
        idle(1_500); assertNotNull(a.text("question:echec"))
        assertTrue("elle est arrêtée", calls.all { it.cancelled })
    }

    /** Sans IA, la réponse de secours arrive aussitôt, et Guidâge dit comment avoir une IA. */
    @Test
    fun withoutAnAiTheWrittenAnswerComesAtOnce() {
        Prefs(app).apiKey = ""
        ai { _, _, _ -> error("personne à interroger") }
        val a = open("comment scanner un qr code ?")
        assertNull(a.text("question:echec")); assertNull(a.tagged<View>("question:redemander"))
        a.touch("question:ia")
        assertEquals(AiSetupActivity::class.java.name, started().single().component!!.className)
        // De retour, une IA est choisie : elle répond
        ai { _, _, write -> write("Vise le code.") }
        screens.last().pause(); Prefs(app).apiKey = "cle-d-essai"; screens.last().resume()
        until("l'IA répond") { a.lines() == listOf("Vise le code.") }
        assertTrue(sent.isNotEmpty())
    }

    // ------------------------------------------------------------------ à qui est ce numéro

    @Test
    fun theNumberOfAPersonStaysOnThePhone() {
        ai { _, _, write -> write("C'est un portable français. Laisse sonner.") }
        val a = open("à qui est le 06 12 34 56 78 ?")
        until("réponse") { a.tagged<View>("numero:signaler") != null }
        assertEquals("Un téléphone portable français", a.text("numero:titre")); assertEquals("06 12 34 56 78", a.text("numero:affiche"))
        assertTrue("${a.all()}", a.all().any { it.contains("Le numéro ne lui a pas été envoyé.") })
        assertEquals(1, sent.size)
        assertFalse("${sent[0]}", Regex("\\D").replace(sent[0].system + sent[0].prompt, "").contains("345678"))
        // Le numéro d'un service, lui, est utile à l'IA
        sent.clear()
        a.tagged<EditText>("numero:champ")!!.setText("36 46"); a.touch("numero:savoir")
        until("réponse") { a.tagged<View>("numero:annuaire") != null }
        assertEquals("À qui est le 36 46 ?", sent.single().prompt)
        assertFalse(a.all().any { it.contains("ne lui a pas été envoyé") })
    }

    /** Pareil dans une question que Guidâge ne reconnaît pas. */
    @Test
    fun aNumberInAnyQuestionIsHidden() {
        val asked = CopyOnWriteArrayList<String>()
        AnswerAi.brain = { _, prompt -> asked.add(prompt); "Ouvre tes contacts et touche plus." }
        try {
            open("comment enregistrer le 06 12 34 56 78 avec une photo ?")
            until("réponse") { asked.isNotEmpty() }
            assertTrue("$asked", asked.single().let { "[numéro caché]" in it && "12 34" !in it })
        } finally { AnswerAi.brain = null }
        // Ni dans les gestes que Guidâge connaît
        val known = AnswerAi.about("envoyer un SMS au 06 12 34 56 78", listOf(GuideStep(Act.TAP, listOf("Commencer"), say = "Écris 06 12 34 56 78."), GuideStep(Act.END)), read = true)
        assertTrue("$known", "[numéro caché]" in known.prompt && "Écris [numéro caché]" in known.system && "12 34" !in known.system)
    }

    /** Les secours : rien à expliquer, l'IA n'est pas dérangée. */
    @Test
    fun theEmergenciesNeedNoAi() {
        ai { _, _, _ -> error("inutile") }
        assertTrue(open("à qui est le 112 ?").text("numero:titre")!!.startsWith("Un numéro d'urgence"))
        assertTrue("$sent", sent.isEmpty())
    }

    /** « Pourquoi mon téléphone chauffe ? » : l'IA répond, sans rien savoir de sûr, et on lui dit de ne pas inventer. */
    @Test
    fun aFreeQuestionIsAnswered() {
        ai { _, _, write -> write("Il travaille trop. Ferme les jeux.") }
        val a = open("pourquoi mon téléphone chauffe ?")
        until("réponse") { a.tagged<View>("question:ecouter") != null }
        assertEquals(listOf("Il travaille trop. Ferme les jeux."), a.lines())
        assertNull("ce n'est pas un geste", a.tagged<View>("question:montrer"))
        assertTrue(sent.single().system, "au lieu de l'inventer" in sent.single().system)
    }

    /** Une question libre sur un geste : « Me montrer pas à pas » tout de suite, et les étapes de l'IA dessinées tant que l'écran ne peut pas être entouré. */
    @Test
    fun theStepsOfTheAiAreDrawn() {
        val end = CountDownLatch(1)
        ai { _, _, write -> write("C'est dans les réglages."); end.await(20, TimeUnit.SECONDS); write("\n1. Ouvre Paramètres.\n2. Touche Affichage, puis Taille du texte.") }
        val a = open("comment agrandir les lettres de mes messages ?")
        until("le début") { a.lines() == listOf("C'est dans les réglages.") }
        assertNotNull("sans attendre la fin", a.tagged<View>("question:montrer")); assertNull(a.tagged<View>("question:geste"))
        end.countDown()
        until("la fin") { a.tagged<View>("question:ecouter") != null }
        assertEquals("1 sur 2. Ouvre Paramètres.", a.text("geste:bulle")); assertEquals("2. Touche Affichage, puis Taille du texte.", a.text("question:ligne2"))
    }

    /** L'IA ne reçoit pas le nom des boutons de la page : elle les recopiait à la fin de sa réponse. */
    @Test
    fun theButtonsOfThePageAreNotSent() {
        ai { _, _, write -> write("Voilà.") }
        for (key in ReadyAnswers.LIST - ReadyAnswers.HOTSPOT - ReadyAnswers.NUMBER) {
            sent.clear()
            val a = open(ReadyAnswers.question(key))
            until(key) { a.tagged<View>("question:ecouter") != null }
            assertFalse(key, "Sous ta réponse" in sent.single().system || "à toucher" in sent.single().system)
        }
    }

    // ------------------------------------------------------------------ s'arrêter, changer d'avis

    @Test
    fun onlyTheLastQuestionIsAnswered() {
        ai { ask, call, write -> if ("qr" in ask.prompt) { wait(call); write("Vise le code.") } else write("Appuie sur Marche.") }
        val first = open("comment scanner un qr code ?")
        until("partie") { calls.isNotEmpty() }
        val second = open("comment faire une capture d'écran ?")
        until("la deuxième") { second.lines() == listOf("Appuie sur Marche.") }
        assertTrue(calls.first().cancelled); idle(15_000)
        // De retour sur la première page, la question est posée à nouveau
        assertEquals(listOf(AnswerAi.THINKING), first.lines())
        ai { _, _, write -> write("Vise le code.") }
        screens.first().pause().resume()
        until("elle a sa réponse") { screens.first().get().lines() == listOf("Vise le code.") }
    }

    @Test
    fun leavingThePageStopsTheAi() {
        ai { _, call, _ -> wait(call) }
        open("comment scanner un qr code")
        until("partie") { calls.isNotEmpty() }
        screens.removeAt(screens.lastIndex).pause().stop().destroy(); idle()
        assertTrue(calls.all { it.cancelled })
    }

    // ------------------------------------------------------------------ un trajet connu

    /** Sans accès à l'écran, l'IA écrit les étapes d'après le chemin que Guidâge connaît. */
    @Test
    fun aKnownRouteIsWrittenByTheAi() {
        FakeApps(app).install("WhatsApp", "com.whatsapp")
        ai { _, _, write -> write("Ouvre la discussion et touche le trombone.\n1. Ouvre WhatsApp.\n2. Touche le trombone.") }
        val a = open("comment envoyer une photo sur WhatsApp ?")
        until("réponse") { a.tagged<View>("question:ecouter") != null }
        assertEquals("2. Touche le trombone.", a.text("question:ligne2")); assertNotNull(a.tagged<View>("question:montrer"))
        assertEquals("Comment envoyer une photo sur WhatsApp ?", sent.single().prompt)
        assertTrue(sent[0].system, sent[0].system.contains("trombone"))
    }
}
