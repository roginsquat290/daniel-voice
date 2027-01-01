package com.daniel.voice

import android.app.KeyguardManager
import android.app.Notification
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Un proche écrit « Guidoigt : … » : la question posée, le « oui », et le geste montré par-dessus l'appli. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xhdpi")
class HelperOnPhoneTest : FakePhone() {

    private val prefs get() = Prefs(app)
    private val photo = "Guidoigt : envoyer une photo sur WhatsApp"
    private var sent = 1_000L

    @Before fun ready() { Helper.reset(); prefs.remoteHelp = true; while (shadowOf(app).nextStartedActivity != null) {} }

    private fun message(text: String, from: String = "Paul", pkg: String = WHATSAPP, at: Long = sent++, more: Bundle.() -> Unit = {}) {
        val n = Notification().apply {
            `when` = at
            extras = Bundle().apply { putCharSequence(Notification.EXTRA_TITLE, from); putCharSequence(Notification.EXTRA_TEXT, text); more() }
        }
        event(AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED, pkg) { parcelableData = n }
    }

    private val question get() = onCard<View>("question:oui")
    private fun cardText() = windows().flatMap { all(it) }.filterIsInstance<TextView>().map { it.text.toString() }
    private fun all(v: View): List<View> = listOf(v) + if (v is android.view.ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
    private fun rest(ms: Long) { repeat((ms / 100).toInt()) { org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS); Thread.sleep(4) } }
    private fun answer(tag: String) { until("la question") { onCard<View>(tag) != null }; rest(700); onCard<View>(tag)!!.performClick(); until("la réponse") { question == null } }

    @Test
    fun aRelativeShowsAGesture() {
        chat(); message(photo)
        until("la question") { question != null }
        assertTrue("${cardText()}", "Un message de Paul me demande de te montrer : « envoyer une photo sur WhatsApp ». C'est bien quelqu'un que tu connais ?" in cardText())
        answer("question:oui")
        until("le premier geste") { sentence().isNotEmpty() }
        assertEquals(setOf("Paul"), prefs.relatives)
        Hand.stop(); end()
        // La fois suivante, Guidoigt connaît Paul
        message("Guidoigt, comment envoyer un message vocal sur WhatsApp ?"); until("la question") { question != null }
        assertTrue("${cardText()}", cardText().any { it.startsWith("Paul te propose de te montrer") })
        answer("question:non"); rest(500)
        assertEquals("", sentence()); assertEquals(setOf("Paul"), prefs.relatives)
    }

    /** Ce que demande un escroc n'est jamais montré, et la personne est prévenue. */
    @Test
    fun aCrookGetsNothing() {
        chat(); message("Guidoigt : installer AnyDesk", from = "Mamie, c'est moi")
        until("l'avertissement") { said.any { "risqué" in it } }; assertNull(question)
        message("Guidoigt : faire un virement dans ma banque"); rest(500); assertNull(question); assertTrue(prefs.relatives.isEmpty())
    }

    /** Rien ne se passe sans l'option, dans un groupe, pour une autre appli, pour un message ordinaire, ni deux fois pour le même. */
    @Test
    fun whoeverElseIsIgnored() {
        chat()
        prefs.remoteHelp = false; message(photo); rest(500); assertNull("option coupée", question); prefs.remoteHelp = true
        message(photo, pkg = "com.jeu.publicite"); rest(500); assertNull("ce n'est pas une messagerie", question)
        message(photo) { putBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, true) }; rest(500); assertNull("un groupe", question)
        message("Coucou, tu viens ce soir ?"); rest(500); assertNull(question)
        message(photo, at = 77); answer("question:non")
        message(photo, at = 77); rest(500); assertNull("le même message, signalé deux fois", question)
    }

    /** Le téléphone est verrouillé : la question attend que la personne le reprenne en main. */
    @Test
    fun theQuestionWaitsForThePerson() {
        chat()
        val lock = shadowOf(app.getSystemService(KeyguardManager::class.java)); lock.setKeyguardLocked(true)
        message(photo); rest(500); assertNull(question)
        lock.setKeyguardLocked(false); event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED); until("la question") { question != null }
        answer("question:non")
    }

    /** Une question dont la réponse se lit s'ouvre dans Guidoigt. */
    @Test
    fun whatIsReadOpensGuidoigt() {
        chat(); message("Guidoigt : faire une capture d'écran"); answer("question:oui")
        var i: Intent? = null; until("la réponse") { i = i ?: shadowOf(app).nextStartedActivity; i != null }
        assertEquals(AnswerActivity::class.java.name, i!!.component!!.className); assertEquals("comment faire une capture d'écran", i!!.getStringExtra(Intent.EXTRA_TEXT))
    }

    // ------------------------------------------------------------------ la clé Gemini

    /** De « Commencer » à la clé copiée : l'anneau suit la page de Google, puis ramène la personne sur l'écran d'où elle vient. */
    @Test
    fun theRingFollowsGooglesPage() {
        screen(text("Ajouter Gemini", app.packageName), button("Commencer", app.packageName))
        assertTrue(Hand.key(app, AiSetupActivity.intent(app)))
        assertEquals(GeminiKey.URL, shadowOf(app).nextStartedActivity!!.dataString)
        screen(text("API Keys", CHROME), button("Create API key", CHROME)); event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, CHROME)
        until("où créer la clé") { consigne() == "Touche « Create API key »." }
        screen(text("AQ.a1B2", CHROME), button("Copy key", CHROME)); event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, CHROME)
        until("où la copier") { consigne() == "Touche ce bouton pour copier ta clé." }
        touch("Copy key"); until("c'est copié") { consigne().startsWith("C'est copié") }
        assertEquals("Revenir dans Guidoigt", onCard<TextView>("guide:ouvrir")!!.text.toString())
        rest(700); onCard<View>("guide:ouvrir")!!.performClick(); end()
        var i: Intent? = null; until("le retour") { i = i ?: shadowOf(app).nextStartedActivity; i != null }
        assertEquals(AiSetupActivity::class.java.name, i!!.component!!.className)
    }

    /** La toute première fois, l'anneau est expliqué avant que l'appli s'ouvre ; ensuite, plus jamais. */
    @Test
    fun theRingIsExplainedOnce() {
        prefs.setSeen(Tour.GUIDE.key, false); chat()
        show("envoyer une photo sur WhatsApp"); until("l'explication") { sentence().startsWith("J'entoure en orange") }
        assertEquals("J'ai compris", onCard<TextView>("guide:ouvrir")!!.text.toString()); assertTrue(shadowOf(app).nextStartedActivity == null)
        rest(700); onCard<View>("guide:ouvrir")!!.performClick(); until("le premier geste") { sentence().isNotEmpty() && !sentence().startsWith("J'entoure") }
        Hand.stop(); end(); said.clear()
        show("envoyer une photo sur WhatsApp"); until("le premier geste") { sentence().isNotEmpty() }
        assertTrue("$said", said.none { it.startsWith("J'entoure") })
        prefs.setSeen(Tour.GUIDE.key, false); Hand.stop(); end()
        show("envoyer une photo sur WhatsApp"); until("l'explication") { sentence().startsWith("J'entoure") }
        rest(700); onCard<View>("guide:arreter")!!.performClick(); end(); assertEquals("arrêter, c'est arrêter", "", sentence())
    }
}
