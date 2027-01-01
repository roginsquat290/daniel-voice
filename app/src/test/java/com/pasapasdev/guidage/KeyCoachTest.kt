package com.pasapasdev.guidage

import com.pasapasdev.guidage.KeyCoach.Move
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Créer sa clé Gemini : ce que la bulle dit et entoure, devant ce que Google affiche. */
class KeyCoachTest {

    private val chrome = "com.android.chrome"
    private val own = "com.pasapasdev.guidage"
    private val home = "com.launcher"

    private fun screen(vararg spots: Spot, pkg: String = chrome, shade: Boolean = false) = GuideScreen(pkg, spots.toList(), 1080, 2400, shade = shade)
    private var row = 0
    private fun zone() = Zone(40, 100 + 120 * row, 600, 200 + 120 * row).also { row++ }
    private fun button(t: String) = Spot(t, zone(), clickable = true, pkg = chrome)
    private fun text(t: String) = Spot(t, zone(), pkg = chrome)
    private fun box(t: String, on: Boolean) = Spot(t, zone(), clickable = true, checked = on, pkg = chrome)
    private fun move(s: GuideScreen, waited: Long = 0, copied: Boolean = false) = KeyCoach.advice(s, chrome, waited, copied).move

    @Test
    fun theRightButtonIsCircled() {
        for (t in listOf("Create API key", "Créer une clé API", "Créer une clé d'API", "Get API key", "Add Create API key", "Générer une clé API", "Créer une clé")) {
            val b = button(t)
            KeyCoach.advice(screen(text("API Keys"), button("Dashboard"), b), chrome, 0, false).let { assertEquals(t, Move.CREATE, it.move); assertEquals(t, b.zone, it.zone); assertTrue(it.text, "« $t »" in it.text) }
        }
        for (t in listOf("Copy", "Copier", "Copy key", "Copier la clé", "Copier la clé API", "content_copy", "Copy API key")) assertEquals(t, Move.COPY, move(screen(text("AQ.a1B2"), button("Create API key"), button(t))))
        assertEquals("la liste ne montre que la fin", Move.KEY, move(screen(button("...a1B2"), button("Create API key"))))
        // La fenêtre « Créer une clé » s'ouvre par-dessus la page : son bouton est plus bas
        val low = Spot("Create key", Zone(40, 1800, 600, 1900), clickable = true, pkg = chrome)
        assertEquals(low.zone, KeyCoach.advice(screen(button("Create API key"), text("Create a new key"), low), chrome, 0, false).zone)
        assertEquals("un texte n'est pas un bouton", Move.WAIT, move(screen(text("Create API key"), text("Copy"))))
    }

    @Test
    fun theTermsAreTheirs() {
        val terms = box("I agree to the Terms of Service", false)
        KeyCoach.advice(screen(terms, button("Continue")), chrome, 0, false).let { assertEquals(Move.AGREE, it.move); assertEquals(terms.zone, it.zone) }
        assertEquals(Move.GO_ON, move(screen(box("I agree to the Terms of Service", true), button("Continue"))))
        assertEquals(Move.GO_ON, move(screen(text("J'accepte les conditions d'utilisation"), button("Continuer"))))
    }

    /** La connexion à Google ne regarde que la personne : rien n'est entouré, et la bulle le dit. */
    @Test
    fun theSignInIsPrivate() {
        for (s in listOf(
            screen(text("Sign in"), text("Email or phone"), button("Next")), screen(text("Connexion"), text("Adresse e-mail ou téléphone"), button("Suivant")),
            screen(text("Bonjour"), Spot("Saisissez votre mot de passe", zone(), editable = true, password = true), button("Suivant")), screen(text("Choose an account"), button("marie@exemple.fr"))
        )) KeyCoach.advice(s, chrome, 0, false).let { assertEquals(Move.SIGN_IN, it.move); assertNull(it.zone); assertEquals("", it.button) }
    }

    @Test
    fun elsewhere() {
        assertEquals(Move.AWAY, move(screen(text("Code de vérification"), pkg = "com.google.android.gm")))
        assertEquals(Move.AWAY, move(screen(button("Create API key"), shade = true)))
        assertEquals(Move.WAIT, move(screen(), waited = 2_000)); assertEquals(Move.LOOK, move(screen(text("Rate limits")), waited = 20_000))
        KeyCoach.advice(screen(button("Copy")), chrome, 0, true).let { assertEquals(Move.COPIED, it.move); assertTrue(it.button.isNotEmpty()) }
    }

    // ------------------------------------------------------------------ du début à la fin

    private inner class Phone(var now: GuideScreen) : GuideDevice {
        var clock = 1_000L
        val cards = mutableListOf<GuideCard>()
        val spoken = mutableListOf<String>()
        private val agenda = java.util.TreeMap<Long, () -> Unit>()
        fun at(ms: Long, what: () -> Unit) { agenda[1_000 + ms] = what }
        override val marks = Marks()
        override val homes = setOf(home)
        override fun now() = clock
        override fun await(ms: Long) { clock += ms; while (agenda.isNotEmpty() && agenda.firstKey() <= clock) agenda.pollFirstEntry()!!.value(); check(clock < 3_600_000) { "ne finit pas" } }
        override fun pause(ms: Long) = await(ms)
        override fun wake() {}
        override fun screen() = now
        override fun show(card: GuideCard) { cards.add(card) }
        override fun say(text: String) { spoken.add(text) }
        override fun hush() {}
        override fun seen() {}
        override fun packageOf(app: String): String? = null
        override fun appName(pkg: String) = pkg
        override fun open(pkg: String) = true
        override fun write(field: Spot, text: String) = false
        override fun hidden(names: List<String>) = 0
        override fun engages(spot: Spot, screen: GuideScreen): ConsentGuard.Kind? = null
    }

    private val guidage = screen(text("Ajouter Gemini"), button("Commencer"), pkg = own)
    private val keys = screen(text("API Keys"), button("Create API key"))
    private val ready = screen(text("AQ.a1B2"), button("Copy key"))

    @Test
    fun fromTheButtonToTheCopiedKey() {
        val p = Phone(guidage); val b = KeyCoach.Buttons()
        p.at(1_000) { p.now = screen(text("Ouvrir avec"), button("Chrome"), button("Firefox"), pkg = "com.android.intentresolver") }
        p.at(3_000) { p.now = screen(text("Sign in"), text("Email or phone")) }
        p.at(20_000) { p.now = keys }
        p.at(25_000) { p.now = ready }
        // L'appli ne signale pas l'appui : le doigt posé suffit
        p.at(30_000) { p.marks.touch = p.clock }
        p.at(35_000) { b.action = true }
        assertEquals(KeyCoach.End.BACK, KeyCoach.run(p, own, b) { error("rien à rouvrir") })
        assertEquals(listOf("La page de Google s'ouvre. Patiente un instant.", "Connecte-toi avec ton compte Google, le même que pour tes mails. Je ne garde ni ton adresse, ni ton mot de passe.",
            "Touche « Create API key ».", "Touche ce bouton pour copier ta clé.", "C'est copié. Reviens maintenant dans Guidâge."), p.cards.map { it.text })
        assertEquals("chaque consigne est lue une fois", p.cards.map { it.text }, p.spoken)
    }

    /** Faire défiler la page n'est pas copier. */
    @Test
    fun aScrollIsNotACopy() {
        val p = Phone(ready); val b = KeyCoach.Buttons()
        p.at(3_000) { p.marks.touch = p.clock; p.marks.scrolled(p.clock + 100) }
        p.at(9_000) { b.stop = true }
        assertEquals(KeyCoach.End.STOPPED, KeyCoach.run(p, own, b) {})
        assertEquals(listOf("Touche ce bouton pour copier ta clé."), p.cards.map { it.text })
    }

    @Test
    fun backAloneOrLost() {
        val p = Phone(keys); p.at(4_000) { p.now = guidage }
        assertEquals("revenue d'elle-même", KeyCoach.End.HERE, KeyCoach.run(p, own, KeyCoach.Buttons()) {})
        var reopened = 0; val b = KeyCoach.Buttons(); val q = Phone(keys)
        q.at(2_000) { q.now = screen(text("Code : 482 193"), button("Répondre"), pkg = "com.google.android.gm") }
        q.at(5_000) { b.action = true }; q.at(8_000) { b.done = true }
        assertEquals(KeyCoach.End.BACK, KeyCoach.run(q, own, b) { reopened++ }); assertEquals(1, reopened)
        assertEquals("plus personne", KeyCoach.End.STOPPED, KeyCoach.run(Phone(keys), own, KeyCoach.Buttons()) {})
    }
}
