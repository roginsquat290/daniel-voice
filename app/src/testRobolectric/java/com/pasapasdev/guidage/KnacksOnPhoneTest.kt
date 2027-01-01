package com.pasapasdev.guidage

import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.widget.EditText
import android.widget.TextView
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

    private fun tapOn(label: String) = TaskStep(TaskStep.Kind.TAP, label)
    private fun write(text: String, field: String = "Message", pkg: String = "") = TaskStep(TaskStep.Kind.TYPE, field, text, pkg)
    private fun replay(vararg s: TaskStep, name: String = "écrire à Paul") { Knacks(app).keep(name, s.toList()); Gestures.replay(app, Knacks(app).find(name)!!) }
    private fun question() { until("question") { onCard<View>("question:oui") != null }; ShadowLooper.idleMainLooper(700, TimeUnit.MILLISECONDS) }
    private fun answer(tag: String) { onCard<View>(tag)!!.performClick(); over() }
    private fun over() = until("fin") { !Gestures.busy && said.isNotEmpty() && onCard<View>("question:oui") == null }
    /** Il a rendu la main : la carte dit quoi faire. */
    private fun handed() { until("la carte") { onCard<View>("guide:fait") != null }; ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS) }

    // ------------------------------------------------------------------ montrer et nommer

    @Test
    fun whatIsShownOnceIsKeptUnderItsName() {
        assertTrue(Gestures.watch(app))
        until("la pastille") { onCard<TextView>("pastille") != null }
        event(AccessibilityEvent.TYPE_VIEW_CLICKED, AMAZON) { contentDescription = "Menu" }
        event(AccessibilityEvent.TYPE_VIEW_CLICKED, app.packageName) { contentDescription = "Guidâge ne se regarde pas" }
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        event(AccessibilityEvent.TYPE_VIEW_CLICKED, AMAZON) { contentDescription = "Mes commandes" }
        event(AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED, AMAZON) { isPassword = true; text.add("azerty123") }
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
        assertEquals("Voir mes commandes", k.name); assertEquals("Amazon › Menu › Mes commandes", k.summary)
        assertEquals("à la place du mot de passe, il rendra la main", TaskStep.Kind.SECRET, k.steps.last().kind)
        val kept = app.getSharedPreferences("tours", 0).all.toString()
        assertTrue("ce qui est gardé se lit ici", "Mes commandes" in kept)
        assertFalse("jamais un mot de passe", "azerty" in kept); assertFalse("ni un code reçu", "482913" in kept)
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

    /** L'appli s'est ouverte, mais ne laisse rien voir : il le dit, au lieu de garder une tâche qui ne ferait rien. */
    @Test
    fun anAppThatHidesTouchesIsSaid() {
        Gestures.watch(app); until("la pastille") { onCard<View>("pastille") != null }
        event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, AMAZON) { className = "com.amazon.Main" }
        onCard<View>("pastille")!!.performClick()
        until("il le dit") { said.lastOrNull()?.startsWith("Je t'ai vu ouvrir Amazon, mais") == true }
        assertNull(Gestures.seen)
    }

    /** Du début à la fin, comme sur un vrai téléphone : l'accueil dit deux fois le nom de l'appli, la page change, et la tâche se refait deux fois. */
    @Test
    fun aTaskShownOnceIsDoneTwice() {
        fun page(name: String, pkg: String = AMAZON) = event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, pkg) { className = name }
        fun orders() { screen(text("Mes commandes", AMAZON), button("Suivre le colis", AMAZON)); page("com.amazon.Orders") }
        fun main() { screen(button("Menu", AMAZON), button("Mes commandes", AMAZON) { orders() }); page("com.amazon.Main") }
        fun finger(label: String) = event(AccessibilityEvent.TYPE_VIEW_CLICKED, AMAZON) { text.add(label) }
        Gestures.watch(app); until("la pastille") { onCard<TextView>("pastille") != null }
        while (shadowOf(app).nextStartedActivity != null) Unit
        main(); until("l'appli repart de sa première page") { shadowOf(app).peekNextStartedActivity()?.let { it.component?.packageName == AMAZON && it.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK != 0 } == true }
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS); finger("Mes commandes"); orders()
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS); finger("Suivre le colis")
        until("il compte") { onCard<TextView>("pastille")?.text?.startsWith("3 gestes retenus") == true }
        onCard<View>("pastille")!!.performClick(); until("à nommer") { Gestures.seen != null }
        assertEquals(listOf("ouvrir Amazon", "toucher Mes commandes", "toucher Suivre le colis"), Gestures.seen!!.steps.map { it.told() })
        Knacks(app).keep("suivre mon colis", Gestures.seen!!.steps)
        repeat(2) {
            done.clear(); said.clear(); main()
            Gestures.replay(app, Knacks(app).find("suivre mon colis")!!)
            until("fait") { said.lastOrNull() == "C'est fait." }
            assertEquals(listOf("touche Mes commandes", "touche Suivre le colis"), done)
        }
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
        replay(write("12 rue des Lilas", "Adresse de livraison"), tapOn("Envoyer"))
        handed(); assertEquals("Touche le champ « Adresse de livraison » toi-même : je ne trouve pas où il est. Je continue ensuite.", sentence())
        until("il s'arrête", 90_000) { said.lastOrNull()?.startsWith("Je me suis arrêté") == true }
        assertEquals(emptyList<String>(), done.toList())
    }

    /** Une autre appli est passée devant : le texte montré dans Amazon ne s'écrit pas dans WhatsApp. */
    @Test
    fun aTextStaysInItsApp() {
        for (label in listOf("Message", "")) {
            said.clear(); chat()
            replay(write("12 rue des Lilas", label, AMAZON))
            until("il s'arrête", 90_000) { said.lastOrNull()?.startsWith("Je me suis arrêté") == true }
        }
        assertEquals(emptyList<String>(), done.toList())
        said.clear(); replay(write("J'arrive", "", WHATSAPP)); until("fait") { said.lastOrNull() == "C'est fait." }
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

    /** Le bouton manque : il rend la main avec une carte, puis continue dès que l'utilisateur a touché. Seul, il finit par s'arrêter. */
    @Test
    fun aMissingButtonIsLeftToTheUser() {
        screen(button("Autre chose", AMAZON))
        replay(tapOn("Mes commandes"), tapOn("Suivre le colis"), name = "voir mes commandes")
        handed(); assertEquals("Touche « Mes commandes » toi-même : je ne trouve pas où c'est. Je continue ensuite.", sentence()); assertEquals("1 sur 2", onCard<TextView>("guide:compteur")!!.text.toString())
        assertNull("une seule chose à la fois", onCard<View>("pastille"))
        touch("Commandes et retours"); screen(button("Suivre le colis", AMAZON)); event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, AMAZON) { className = "com.amazon.Orders" }
        until("fait") { said.lastOrNull() == "C'est fait." }
        assertEquals(listOf("touche Suivre le colis"), done); assertNull("la carte est partie", onCard<View>("guide:fait"))
        done.clear(); said.clear(); screen(button("Autre chose", AMAZON))
        replay(tapOn("Mes commandes"), name = "voir mes commandes")
        until("il s'arrête", 90_000) { said.lastOrNull()?.startsWith("Je me suis arrêté : je ne trouve pas « Mes commandes »") == true }
        assertTrue(done.isEmpty())
    }

    /** « C'est fait » passe au geste suivant ; « Arrêter » arrête tout. */
    @Test
    fun theCardHasItsTwoButtons() {
        screen(button("Valider", AMAZON))
        replay(TaskStep(TaskStep.Kind.SECRET), tapOn("Valider"), name = "ouvrir mon compte")
        handed(); assertEquals("Écris toi-même ton mot de passe ou ton code, puis touche « C'est fait ».", sentence()); assertTrue(done.isEmpty())
        onCard<View>("guide:fait")!!.performClick(); until("fait") { said.lastOrNull() == "C'est fait." }; assertEquals(listOf("touche Valider"), done)
        done.clear(); said.clear(); replay(TaskStep(TaskStep.Kind.SECRET), tapOn("Valider"), name = "ouvrir mon compte")
        handed(); onCard<View>("guide:arreter")!!.performClick(); until("arrêté") { said.lastOrNull() == "Arrêté." }; assertTrue(done.isEmpty())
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
        Knacks(app).keep("voir mes commandes", listOf(tapOn("Mes commandes"))); screen(button("Mes commandes", AMAZON))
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
