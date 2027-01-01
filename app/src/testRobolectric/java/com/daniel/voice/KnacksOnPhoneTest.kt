package com.daniel.voice

import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.widget.EditText
import android.widget.TextView
import org.json.JSONArray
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
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** Tours de main et réflexes, du début à la fin : montrer, nommer, refaire, et l'accord avant un geste qui engage. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xxhdpi")
class KnacksOnPhoneTest : FakePhone() {

    private fun steps(vararg s: org.json.JSONObject) = JSONArray(s.toList())
    private fun tapOn(label: String) = act("type" to "tap", "label" to label)
    private fun write(text: String) = act("type" to "type", "label" to "Message", "text" to text)
    private fun replay(vararg s: org.json.JSONObject, name: String = "écrire à Paul") { Knacks(app).keep(name, steps(*s)); Gestures.replay(app, Knacks(app).find(name)!!) }
    private fun question() { until("question") { onCard<View>("question:oui") != null }; ShadowLooper.idleMainLooper(700, TimeUnit.MILLISECONDS) }
    private fun answer(tag: String) { onCard<View>(tag)!!.performClick(); over() }
    private fun over() = until("fin") { !Gestures.busy && said.isNotEmpty() && onCard<View>("question:oui") == null }

    // ------------------------------------------------------------------ montrer et nommer

    @Test
    fun whatIsShownOnceIsKeptUnderItsName() {
        assertTrue(Gestures.watch(app))
        until("la pastille") { onCard<TextView>("pastille") != null }
        event(AccessibilityEvent.TYPE_VIEW_CLICKED, AMAZON) { contentDescription = "Menu" }
        event(AccessibilityEvent.TYPE_VIEW_CLICKED, app.packageName) { contentDescription = "Guidoigt ne se regarde pas" }
        event(AccessibilityEvent.TYPE_VIEW_CLICKED, AMAZON) { contentDescription = "Mes commandes" }
        event(AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED, AMAZON) { isPassword = true; text.add("secret123") }
        event(AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED, AMAZON) { contentDescription = "Code de vérification"; text.add("482913") }
        while (shadowOf(app).nextStartedActivity != null) Unit
        onCard<View>("pastille")!!.performClick()
        until("la page s'ouvre") { shadowOf(app).peekNextStartedActivity() != null }
        assertNull("il ne regarde plus", ControlService.recorder)
        assertNull("la pastille est partie", onCard<View>("pastille"))
        val c = Robolectric.buildActivity(KnacksActivity::class.java, shadowOf(app).nextStartedActivity).setup(); val a = c.get()
        fun <T : View> v(tag: String): T? = a.window.decorView.findViewWithTag(tag)
        v<EditText>("tour:nom:champ")!!.setText("Voir mes commandes"); v<View>("tour:nom:envoyer")!!.performClick(); ShadowLooper.idleMainLooper()
        val k = Knacks(app).all().single()
        assertEquals("Voir mes commandes", k.name); assertEquals("Menu › Mes commandes", k.summary)
        assertFalse("jamais un mot de passe", app.getSharedPreferences("shortcuts", 0).all.toString().contains("secret"))
        assertFalse("ni un code reçu", app.getSharedPreferences("shortcuts", 0).all.toString().contains("482913"))
        assertNull(Gestures.seen); assertNotNull(v<View>("tour:refaire:Voir mes commandes"))
        c.pause().stop().destroy()
    }

    @Test
    fun nothingShownNothingKept() {
        Gestures.watch(app); until("la pastille") { onCard<View>("pastille") != null }
        while (shadowOf(app).nextStartedActivity != null) Unit
        onCard<View>("pastille")!!.performClick()
        until("il le dit") { said.lastOrNull()?.startsWith("Je n'ai vu aucun geste") == true }
        assertNull(shadowOf(app).nextStartedActivity)
    }

    // ------------------------------------------------------------------ refaire

    @Test
    fun anOrdinaryTaskIsDoneAtOnce() {
        screen(button("Mes commandes", AMAZON), text("Bonjour", AMAZON))
        replay(tapOn("Mes commandes"), name = "voir mes commandes")
        until("fait") { said.lastOrNull() == "C'est fait." }
        assertEquals(listOf("touche Mes commandes"), done)
        assertTrue("la pastille est rangée", onCard<View>("pastille") == null)
    }

    @Test
    fun aMessageOnlyLeavesAfterAYes() {
        chat()
        replay(write("J'arrive"), tapOn("Envoyer"))
        question()
        assertEquals("rien ne part avant la réponse", listOf("écrit J'arrive"), done)
        assertTrue("$said", said.last().startsWith("J'envoie à « Paul Martin », dans WhatsApp"))
        answer("question:oui"); until("fait") { said.last() == "C'est fait." }
        assertEquals(listOf("écrit J'arrive", "touche Envoyer"), done)
    }

    /** Le champ montré n'est plus là : le texte ne part pas dans un autre champ. */
    @Test
    fun aMissingFieldIsNotReplacedByAnother() {
        screen(text("Paul Martin"), field("Rechercher"), button("Envoyer"))
        replay(act("type" to "type", "label" to "Adresse de livraison", "text" to "12 rue des Lilas"), tapOn("Envoyer"))
        until("il s'arrête") { said.lastOrNull()?.startsWith("Je me suis arrêté") == true }
        assertEquals(emptyList<String>(), done.toList())
    }

    /** Une autre appli est passée devant : le texte montré dans Amazon ne s'écrit pas dans WhatsApp. */
    @Test
    fun aTextStaysInItsApp() {
        for (label in listOf("Message", "")) {
            said.clear(); chat()
            replay(act("type" to "type", "label" to label, "text" to "12 rue des Lilas", "pkg" to AMAZON))
            until("il s'arrête") { said.lastOrNull()?.startsWith("Je me suis arrêté") == true }
        }
        assertEquals(emptyList<String>(), done.toList())
        said.clear(); replay(act("type" to "type", "label" to "", "text" to "J'arrive", "pkg" to WHATSAPP)); until("fait") { said.lastOrNull() == "C'est fait." }
        assertEquals(listOf("écrit J'arrive"), done)
    }

    @Test
    fun noMeansNoAndSilenceToo() {
        chat()
        replay(write("J'arrive"), tapOn("Envoyer")); question(); answer("question:non")
        until("arrêté") { said.last().contains("sans le faire") }
        said.clear(); done.clear(); chat()
        replay(write("J'arrive"), tapOn("Envoyer")); question()
        // Une minute sans réponse
        until("arrêté", 90_000) { said.last().contains("sans le faire") }
        assertFalse("$done", "touche Envoyer" in done)
    }

    /** Un doigt déjà en route vers l'appli ne répond pas à la place de l'utilisateur. */
    @Test
    fun aTouchThatWasAlreadyThereIsNotAnAnswer() {
        chat(); replay(tapOn("Envoyer"))
        until("question") { onCard<View>("question:oui") != null }
        onCard<View>("question:oui")!!.performClick()
        assertTrue(done.isEmpty()); Gestures.stop(); over()
        assertTrue(done.isEmpty())
    }

    @Test
    fun aMissingButtonIsSaid() {
        screen(button("Autre chose", AMAZON))
        replay(tapOn("Mes commandes"), name = "voir mes commandes")
        until("il le dit") { said.lastOrNull()?.startsWith("Je me suis arrêté : je ne trouve pas « Mes commandes »") == true }
        assertTrue(done.isEmpty())
    }

    // ------------------------------------------------------------------ réflexes

    private fun rule(phrase: String) = Automations.add(app, Automations.parse(TextUtil.norm(phrase))!!)
    private fun message(t: String) = event(AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) { text.add(t) }

    @Test
    fun aMessageIsReadWhenTheRuleAsksForIt() {
        rule("quand Paul m'écrit, lis-moi son message")
        message("Pauline : coucou"); message("Paul : tu viens ce soir ?")
        until("lu") { said.isNotEmpty() }
        assertEquals(listOf("Paul t'a écrit. Paul : tu viens ce soir ?"), said.toList())
    }

    @Test
    fun aRuleCanOpenAnAppOrRedoATask() {
        rule("quand Paul m'écrit, ouvre Amazon"); message("Paul : regarde")
        until("ouverte") { shadowOf(app).peekNextStartedActivity()?.component?.packageName == AMAZON }
        Automations.clear(app)
        Knacks(app).keep("voir mes commandes", steps(tapOn("Mes commandes"))); screen(button("Mes commandes", AMAZON))
        rule("quand Paul m'écrit, fais voir mes commandes"); message("Paul : alors ?")
        until("refait") { done.toList() == listOf("touche Mes commandes") }
    }

    /** Le contrôle de l'écran est coupé : plus rien ne se déclenche. */
    @Test
    fun rulesStopWithTheService() {
        rule("quand Paul m'écrit, préviens-moi")
        assertNotNull(AutomationEngine.instance)
        service.get().onUnbind(Intent())
        assertNull(AutomationEngine.instance); assertNull(ControlService.instance)
    }
}
