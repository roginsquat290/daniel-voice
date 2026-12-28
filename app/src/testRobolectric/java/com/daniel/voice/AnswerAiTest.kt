package com.daniel.voice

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

/** L'IA répond la première, à la voix, par écrit et au doigt. Les réponses écrites d'avance ne servent que de secours. */
@RunWith(RobolectricTestRunner::class)
class AnswerAiTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val screens = mutableListOf<ActivityController<AnswerActivity>>()
    /** Ce que l'IA a reçu, dans l'ordre. */
    private val sent = CopyOnWriteArrayList<AnswerAi.Ask>()
    private val calls = CopyOnWriteArrayList<CloudAi.Call>()
    private val said = CopyOnWriteArrayList<Replies.Reply>()
    private val listen = { r: Replies.Reply? -> if (r != null) said.add(r) }

    @Before fun setUp() {
        Tours.ALL.forEach { Prefs(app).setTourSeen(it.key, true) }
        Prefs(app).apply { apiKey = "cle-d-essai"; aiEnabled = true }
        Replies.dismiss(); Replies.watch(listen)
        shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS)
    }

    @After fun tearDown() {
        screens.forEach { try { it.pause().stop().destroy() } catch (_: Exception) {} }
        VoiceService.typed(app, "stop"); idle()
        Questions.current?.let { Questions.close(it.id) }
        AnswerAi.wire = null; Prefs(app).apiKey = ""
        Replies.unwatch(listen); Replies.dismiss(); idle()
    }

    private fun idle(ms: Long = 300) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)
    private fun until(what: String, ok: () -> Boolean) {
        repeat(400) { if (!ok()) { Thread.sleep(5); idle(10) } }
        assertTrue("$what. Dit : ${said.map { it.text }}. Demandé : ${sent.map { it.prompt }}", ok())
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
    private fun ask(text: String): Intent? { started(); VoiceService.typed(app, text); idle(50); return started().firstOrNull() }
    private fun reply() = Replies.current?.text.orEmpty()

    // ------------------------------------------------------------------ une seule question, à la voix et à l'écran

    @Test
    fun theAiAnswersOnceForTheVoiceAndThePage() {
        val more = CountDownLatch(1); val end = CountDownLatch(1)
        ai { _, _, write ->
            write("Appuie sur Marche "); more.await(20, TimeUnit.SECONDS); write("et Volume moins.\n\n1. Affiche")
            end.await(20, TimeUnit.SECONDS); write(" la page.\n2. Appuie une seconde.")
        }
        val i = ask("Comment faire une capture d'écran ?")!!
        assertEquals(AnswerActivity::class.java.name, i.component!!.className)
        assertEquals(AnswerAi.THINKING, reply())
        val a = open(i.getStringExtra(Intent.EXTRA_TEXT))
        until("le début s'affiche") { a.lines() == listOf("Appuie sur Marche") }
        assertEquals("rien n'est dit avant que l'essentiel soit entier", AnswerAi.THINKING, reply())
        assertFalse("« Je réfléchis… » n'est pas répété en bas", a.tagged<View>("reponse")?.isShown == true)
        more.countDown()
        until("l'essentiel se dit") { reply() == "Appuie sur Marche et Volume moins." }
        assertTrue("une réponse d'IA peut être signalée", Replies.current!!.ai)
        assertNull("les boutons attendent la fin", a.tagged<View>("question:bouton0"))
        end.countDown()
        until("la fin s'affiche") { a.tagged<View>("question:ecouter") != null }
        assertEquals(listOf("Appuie sur Marche et Volume moins.", "1. Affiche la page.", "2. Appuie une seconde."), a.lines())
        assertNotNull("de quoi agir", a.tagged<View>("question:bouton0"))
        assertTrue("${a.all()}", a.all().any { it.startsWith("Réponse de Gemini.") })
        assertEquals("une seule demande", 1, sent.size)
        assertTrue("l'IA sait ce qui est sûr : ${sent[0]}", sent[0].prompt.startsWith("Comment faire une capture d'écran") && sent[0].system.contains("Volume moins"))
        assertEquals("une seule réponse", listOf(AnswerAi.THINKING, "Appuie sur Marche et Volume moins."), said.map { it.text })
        assertFalse("ce que l'écran montre n'est pas répété en bas", a.tagged<View>("reponse")?.isShown == true)
    }

    /** Une question touchée dans la liste : même réponse, sans rien dire à voix haute. */
    @Test
    fun aTouchedQuestionGoesToTheAiToo() {
        ai { ask, _, write -> write("Réponse à « ${ask.prompt} »") }
        assertTrue(open().all().contains("Touche une question, l'IA te répond"))
        for (key in ReadyAnswers.LIST - ReadyAnswers.HOTSPOT - ReadyAnswers.NUMBER) {
            sent.clear()
            val a = open(ReadyAnswers.question(key))
            until(key) { a.tagged<View>("question:ecouter") != null }
            assertEquals(listOf("Réponse à « ${ReadyAnswers.question(key)} »"), a.lines()); assertEquals(1, sent.size)
            assertNull("l'IA est déjà là", a.tagged<View>("question:ia"))
        }
        assertTrue("$said", said.isEmpty())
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
        val i = ask("comment scanner un qr code ?")!!
        val spare = ReadyAnswers.find("comment scanner un qr code", AnswerActivity.brand)!!.said
        until("le secours se dit") { reply() == "L'IA n'a pas répondu. $spare" }
        assertFalse("ce n'est pas une IA qui l'a écrit", Replies.current!!.ai)
        val a = open(i.getStringExtra(Intent.EXTRA_TEXT))
        assertTrue("${a.all()}", spare in a.all())
        assertEquals("L'IA n'a pas répondu : limite gratuite de Gemini atteinte. C'est ma réponse de secours.", a.text("question:echec"))
        assertFalse("rien n'est répété en bas", a.tagged<View>("reponse")?.isShown == true)
        assertNotNull(a.tagged<View>("question:bouton0"))
        works = true
        a.touch("question:redemander")
        until("l'IA répond enfin") { a.lines() == listOf("Vise le code avec l'appareil photo.") }
        assertNull(a.text("question:echec")); assertFalse(spare in a.all())
        assertEquals("rien d'autre n'est dit", 2, said.size)
    }

    /** Google refuse la clé : la redemander ne servirait à rien, il en faut une autre. */
    @Test
    fun aRefusedKeyIsReplacedFromHere() {
        ai { _, _, _ -> throw CloudAi.CloudException(GeminiKey.REFUSED) }
        val a = open("comment scanner un qr code")
        until("le secours") { a.text("question:echec") != null }
        assertTrue(a.text("question:echec")!!.contains("Google refuse ta clé Gemini"))
        started(); a.touch("question:ia")
        assertEquals(SettingsActivity::class.java.name, started().single().component!!.className)
    }

    /** « Comment… » va à l'IA : la connexion s'ouvre pendant la phrase. L'heure ou la batterie se passent d'elle. */
    @Test
    fun theConnectionOpensOnlyForTheAi() {
        val cp = CommandProcessor(app, Prefs(app), Mute)
        for (p in listOf("comment", "dis-moi comment faire", "pourquoi mon téléphone", "à qui est")) assertTrue(p, cp.asks(p))
        for (p in listOf("quelle heure", "combien de", "qui m'a appelé", "appelle Marie", "commente", "ouvre")) assertFalse(p, cp.asks(p))
    }

    private object Mute : CommandProcessor.Listener {
        override fun say(text: String) {}
        override fun status(text: String) {}
        override fun stopListening() {}
        override fun needAccessibility() {}
        override fun expectFollowUp(prompt: String, handler: (String) -> Unit) {}
        override fun ask(q: Questions.Question) {}
    }

    /** Elle ne répond ni ne refuse : Daniel dit qu'il est toujours là, puis donne sa réponse de secours. */
    @Test
    fun aSilentAiIsNotWaitedForever() {
        ai { _, call, _ -> wait(call) }
        val a = open(ask("comment scanner un qr code ?")!!.getStringExtra(Intent.EXTRA_TEXT))
        idle(3_000); assertEquals(AnswerAi.THINKING, reply())
        idle(1_500); assertEquals("pour qui ne regarde pas l'écran", AnswerAi.STILL, reply())
        assertFalse("la page le dit déjà", a.tagged<View>("reponse")?.isShown == true)
        idle(6_000); assertEquals("une seule fois", AnswerAi.STILL, reply())
        idle(1_500); assertTrue(reply(), reply().startsWith("L'IA n'a pas répondu. "))
        assertTrue("elle est arrêtée", calls.all { it.cancelled })
    }

    /** Sans IA, la réponse de secours arrive aussitôt, et Daniel dit comment avoir une IA. */
    @Test
    fun withoutAnAiTheWrittenAnswerComesAtOnce() {
        Prefs(app).apiKey = ""
        ai { _, _, _ -> error("personne à interroger") }
        val a = open(ask("comment scanner un qr code ?")!!.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals(ReadyAnswers.find("comment scanner un qr code", AnswerActivity.brand)!!.said, reply())
        assertNull(a.text("question:echec")); assertNull(a.tagged<View>("question:redemander"))
        a.touch("question:ia")
        started().single().let { assertEquals(SettingsActivity::class.java.name, it.component!!.className); assertTrue(it.getBooleanExtra(SettingsActivity.EXTRA_GEMINI_GUIDE, false)) }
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
        val a = open(ask("à qui est le 06 12 34 56 78 ?")!!.getStringExtra(Intent.EXTRA_TEXT))
        until("réponse") { a.tagged<View>("numero:signaler") != null }
        assertEquals("C'est un portable français. Laisse sonner.", reply())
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

    /** Pareil dans une question que Daniel ne reconnaît pas. */
    @Test
    fun aNumberInAnyQuestionIsHidden() {
        val asked = CopyOnWriteArrayList<String>()
        AiText.brain = { _, prompt -> asked.add(prompt); "Ouvre tes contacts et touche plus." }
        try {
            ask("comment enregistrer le 06 12 34 56 78 avec une photo ?")
            until("réponse") { reply() == "Ouvre tes contacts et touche plus." }
            assertTrue("$asked", asked.single().let { "[numéro caché]" in it && "12 34" !in it })
        } finally { AiText.brain = null }
        // Ni dans les gestes que Daniel connaît
        val known = AnswerAi.about("envoyer un SMS au 06 12 34 56 78", listOf(GuideStep(Act.TAP, listOf("Commencer"), say = "Écris 06 12 34 56 78."), GuideStep(Act.END)), read = true)
        assertTrue("$known", "[numéro caché]" in known.prompt && "Écris [numéro caché]" in known.system && "12 34" !in known.system)
    }

    /** Un contact, les secours : rien à expliquer, l'IA n'est pas dérangée. */
    @Test
    fun aContactAndTheEmergenciesNeedNoAi() {
        ai { _, _, _ -> error("inutile") }
        Robolectric.setupContentProvider(TypedCommandsUiTest.FakeContacts::class.java, ContactsContract.AUTHORITY)
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
        ask("à qui est le 06 00 00 00 03"); assertTrue(reply(), reply().startsWith("C'est Marie"))
        assertEquals("C'est Marie", open("à qui est le 06 00 00 00 03").text("numero:titre"))
        ask("à qui est le 112 ?"); assertTrue(reply(), reply().isNotEmpty() && reply() != AnswerAi.THINKING)
        ask("à qui est ce numéro ?"); assertEquals(CommandProcessor.ASK_NUMBER, reply())
        assertTrue("$sent", sent.isEmpty())
    }

    // ------------------------------------------------------------------ s'arrêter, changer d'avis

    @Test
    fun stopIsUnderstoodWhileTheAiThinks() {
        ai { _, call, write -> wait(call); write("Trop tard.") }
        ask("comment scanner un qr code ?")
        until("partie") { calls.isNotEmpty() }
        VoiceService.typed(app, "stop"); idle()
        assertEquals("Annulé.", reply())
        assertTrue("plus personne n'attend : l'IA s'arrête", calls.all { it.cancelled })
        idle(15_000); assertEquals("Annulé.", reply())
        // Les autres questions s'arrêtent de la même façon
        val free = CountDownLatch(1)
        AiText.brain = { _, _ -> free.await(20, TimeUnit.SECONDS); "Passe le fil." }
        try {
            ask("comment recoudre un bouton ?"); assertEquals(AnswerAi.THINKING, reply())
            VoiceService.typed(app, "stop"); idle(); free.countDown(); Thread.sleep(100); idle()
            assertEquals("Annulé.", reply())
        } finally { AiText.brain = null }
    }

    @Test
    fun onlyTheLastQuestionIsAnswered() {
        ai { ask, call, write -> if ("qr" in ask.prompt) { wait(call); write("Vise le code.") } else write("Appuie sur Marche.") }
        val first = open(ask("comment scanner un qr code ?")!!.getStringExtra(Intent.EXTRA_TEXT))
        until("partie") { calls.isNotEmpty() }
        ask("comment faire une capture d'écran ?")
        until("la deuxième") { reply() == "Appuie sur Marche." }
        assertTrue(calls.first().cancelled); idle(15_000)
        assertEquals("Appuie sur Marche.", reply())
        // De retour sur la première page, la question est posée à nouveau
        assertEquals(listOf(AnswerAi.THINKING), first.lines())
        ai { _, _, write -> write("Vise le code.") }
        screens.last().pause().resume()
        until("elle a sa réponse") { screens.last().get().lines() == listOf("Vise le code.") }
    }

    @Test
    fun leavingThePageStopsTheAi() {
        ai { _, call, _ -> wait(call) }
        open("comment scanner un qr code")
        until("partie") { calls.isNotEmpty() }
        screens.removeAt(screens.lastIndex).pause().stop().destroy(); idle()
        assertTrue(calls.all { it.cancelled })
    }

    // ------------------------------------------------------------------ ce que Daniel ne peut pas faire, un trajet connu

    @Test
    fun anOrderDanielCannotDoIsAnsweredByTheAi() {
        ai { _, _, write -> write("Appuie sur Marche et Volume moins.") }
        assertEquals(AnswerActivity::class.java.name, ask("fais une capture d'écran")!!.component!!.className)
        until("réponse") { reply().endsWith("Toi, tu peux déjà la faire. Appuie sur Marche et Volume moins.") }
        assertTrue(reply(), reply().startsWith("Pour la faire à ta place, il me faut le contrôle de l'écran."))
    }

    /** Sans accès à l'écran, l'IA écrit les étapes d'après le chemin que Daniel connaît. */
    @Test
    fun aKnownRouteIsWrittenByTheAi() {
        FakeApps(app).install("WhatsApp", "com.whatsapp")
        ai { _, _, write -> write("Ouvre la discussion et touche le trombone.\n1. Ouvre WhatsApp.\n2. Touche le trombone.") }
        val i = ask("comment envoyer une photo sur WhatsApp ?")!!
        val a = open(i.getStringExtra(Intent.EXTRA_TEXT))
        until("réponse") { a.tagged<View>("question:montrer") != null }
        assertEquals("Ouvre la discussion et touche le trombone.", reply())
        assertEquals("2. Touche le trombone.", a.text("question:ligne2"))
        assertEquals("Comment envoyer une photo sur WhatsApp ?", sent.single().prompt)
        assertTrue(sent[0].system, sent[0].system.contains("trombone"))
    }
}
