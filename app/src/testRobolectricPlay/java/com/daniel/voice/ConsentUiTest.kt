package com.daniel.voice

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

/** Édition Google Play : pas d'écoute ni de lecture de l'écran avant un accord donné dans Daniel, et une réponse de l'IA se signale. */
@RunWith(RobolectricTestRunner::class)
class ConsentUiTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val prefs = Prefs(app)
    private val screens = mutableListOf<ActivityController<out Activity>>()

    @After fun tearDown() { screens.forEach { try { it.pause().stop().destroy() } catch (_: Exception) {} }; Replies.dismiss() }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun <A : Activity> show(cls: Class<A>, i: Intent = Intent(app, cls)): A =
        Robolectric.buildActivity(cls, i).also { screens.add(it) }.setup().get().also { idle() }
    private fun Activity.touch(tag: String) { window.decorView.findViewWithTag<View>(tag)!!.performClick(); idle() }
    private fun asked(): Intent = shadowOf(app).nextStartedActivity.also { assertEquals(ConsentActivity::class.java.name, it.component!!.className) }

    @Test
    fun listeningWaitsForConsent() {
        VoiceService.start(app, VoiceService.ACTION_LISTEN_NOW)
        assertNull("rien n'écoute", shadowOf(app).nextStartedService)
        val refused = show(ConsentActivity::class.java, asked())
        refused.touch("accord:non")
        assertFalse(prefs.micConsent); assertNull(shadowOf(app).nextStartedService); assertTrue(refused.isFinishing)

        VoiceService.start(app, VoiceService.ACTION_LISTEN_NOW)
        show(ConsentActivity::class.java, asked()).touch("accord:oui")
        assertTrue(prefs.micConsent)
        assertEquals("ce qu'on avait demandé", VoiceService.ACTION_LISTEN_NOW, shadowOf(app).nextStartedService.action)
    }

    /** Activé directement dans les réglages d'Android : le service ne lit rien tant que l'accord n'est pas donné ici. */
    @Test
    fun screenAccessWaitsForConsent() {
        val service = Robolectric.buildService(ControlService::class.java).create().get()
        val connect = ControlService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }
        connect.invoke(service)
        assertNull(ControlService.instance)
        val seen = mutableListOf<String>()
        ControlService.onNotification = { _, t -> seen += t }
        val e = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED).apply { packageName = "com.whatsapp"; text.add("Coucou") }
        service.onAccessibilityEvent(e)
        assertEquals(emptyList<String>(), seen); assertNull(ControlService.instance)

        show(ConsentActivity::class.java, asked()).touch("accord:oui")
        assertTrue(prefs.accessConsent)
        service.onAccessibilityEvent(e)
        assertEquals(listOf("Coucou"), seen); assertNotNull(ControlService.instance)
        ControlService.onNotification = null
        service.onDestroy()
    }

    @Test
    fun consentCanBeWithdrawn() {
        prefs.micConsent = true; prefs.accessConsent = true
        show(SettingsActivity::class.java, SettingsActivity.pageIntent(app, SettingsActivity.Page.PRIVACY)).touch("param_retirer")
        assertFalse(prefs.micConsent); assertFalse(prefs.accessConsent)
        VoiceService.start(app); asked()
    }

    @Test
    fun anAiAnswerCanBeReportedFromItsCard() {
        val a = show(MainActivity::class.java)
        Replies.say("Il est 8 heures."); idle()
        assertNull("une réponse de Daniel lui-même n'a pas ce lien", a.window.decorView.findViewWithTag<View>("reponse:signaler"))
        Replies.say(Replies.fromAi("La tour Eiffel mesure 330 mètres.")); idle()
        while (shadowOf(app).nextStartedActivity != null) Unit
        a.touch("reponse:signaler")
        val i = shadowOf(app).nextStartedActivity
        assertEquals(AiReportActivity::class.java.name, i.component!!.className)
        val r = show(AiReportActivity::class.java, i)
        assertEquals("La tour Eiffel mesure 330 mètres.", r.window.decorView.findViewWithTag<EditText>("signaler:texte").text.toString())
        assertEquals("entry.1=Daniel+1.14%0ARaison+%3A+Fausse%0A%0AA+%26+B", AiReportActivity.body("entry.1", "Fausse", "A & B", "1.14"))
        assertTrue(r.window.decorView.findViewWithTag<TextView>("signaler:envoyer").isShown)
    }

    /** Sur la page d'une question, la réponse de l'IA se signale juste en dessous, étapes comprises. Celle de Daniel n'a pas ce lien. */
    @Test
    fun anAiAnswerCanBeReportedFromItsPage() {
        val question = AnswerActivity.intent(app, "comment faire une capture d'écran")
        assertNull(show(AnswerActivity::class.java, question).window.decorView.findViewWithTag<View>("question:signaler"))
        prefs.apiKey = "cle-d-essai"
        AnswerAi.wire = { _, _, _, write -> write("Appuie sur Marche et Volume moins.\n1. Appuie.\n2. Relâche.") }
        try {
            val a = show(AnswerActivity::class.java, question)
            fun link() = a.window.decorView.findViewWithTag<TextView>("question:signaler")
            repeat(200) { if (link() == null) { Thread.sleep(5); idle() } }
            assertEquals("Réponse de Gemini. La signaler", link().text.toString())
            while (shadowOf(app).nextStartedActivity != null) Unit
            a.touch("question:signaler")
            val i = shadowOf(app).nextStartedActivity
            assertEquals(AiReportActivity::class.java.name, i.component!!.className)
            val text = show(AiReportActivity::class.java, i).window.decorView.findViewWithTag<EditText>("signaler:texte").text.toString()
            assertEquals("Appuie sur Marche et Volume moins.\n\nAppuie.\n\nRelâche.", text)
        } finally { AnswerAi.wire = null; prefs.apiKey = "" }
    }
}
