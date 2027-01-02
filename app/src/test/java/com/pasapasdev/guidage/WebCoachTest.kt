package com.pasapasdev.guidage

import com.pasapasdev.guidage.WebCoach.Move
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dans les résultats : le bon site est entouré, jamais une publicité ni un site qui l'imite ; à l'arrivée, l'adresse lue dans la barre fait foi. */
class WebCoachTest {

    private fun language(l: Lang.Tongue) { Lang.now = l; Lang.phone = l; Lang.locale = java.util.Locale.forLanguageTag(l.tag) }
    @After fun french() = language(Lang.FRENCH)

    private val chrome = "com.android.chrome"
    private val home = "com.launcher"

    private fun bar(text: String, focused: Boolean = false, id: String = "com.android.chrome:id/url_bar") =
        Spot("Rechercher ou saisir une URL", Zone(120, 90, 900, 190), clickable = true, editable = true, focused = focused, pkg = chrome, text = text, view = id)
    private var row = 0
    private fun zone(h: Int = 200) = Zone(40, 300 + row, 1040, 300 + row + h).also { row += h + 40 }
    private fun link(t: String, h: Int = 200) = Spot(t, zone(h), clickable = true, pkg = chrome, web = true)
    private fun text(t: String, h: Int = 60) = Spot(t, zone(h), pkg = chrome, web = true)
    private fun screen(vararg spots: Spot?, pkg: String = chrome, shade: Boolean = false, keys: Int = 0) = GuideScreen(pkg, spots.filterNotNull(), 1080, 2400, shade = shade, keyboardTop = keys).also { row = 0 }

    private val official = WebSearch.Plan("renouveler ma carte d'identité", listOf("ants.gouv.fr", "service-public.gouv.fr"), official = true)
    private val recipe = WebSearch.Plan("recette crêpes facile", listOf("marmiton.org"))
    private val open = WebSearch.Plan("recette crêpes facile")
    private fun look(p: WebSearch.Plan) = WebCoach.Look(p, chrome, setOf(home)) { if (it == chrome) "Chrome" else it }
    /** Ce qui est dit d'un écran affiché depuis un moment. */
    private fun settled(p: WebSearch.Plan, s: GuideScreen): WebCoach.Advice = look(p).run { advice(s, 1_000, 0); advice(s, 9_000, 0) }

    private val results = "google.com/search?q=recette+crepes"

    @Test
    fun theRightResultIsCircled() {
        val good = link("Pâte à crêpes : la recette facile Marmiton https://www.marmiton.org › recettes › recette_pate")
        settled(recipe, screen(bar(results), link("Crêpes de Cyril Cuisine Actuelle https://www.cuisineactuelle.fr › recettes"), good)).let { assertEquals(Move.RESULT, it.move); assertEquals(good.zone, it.zone); assertTrue(it.text, "marmiton.org" in it.text) }
        // L'adresse est un texte à part, dans la ligne ou juste au-dessus du titre
        val cite = Spot("https://www.service-public.gouv.fr › vosdroits › F1341", Zone(140, 500, 900, 540), pkg = chrome, web = true)
        val whole = Spot("Carte d'identité : demande de renouvellement", Zone(40, 480, 1040, 680), clickable = true, pkg = chrome, web = true)
        val title = whole.copy(zone = Zone(40, 560, 1040, 640))
        assertEquals(whole.zone, settled(official, screen(bar(results), whole, cite)).zone)
        assertEquals(title.zone, settled(official, screen(bar(results), cite, title)).zone)
        // Une partie du site officiel est le site officiel ; la barre cachée par le défilement ne change rien
        val look = look(official)
        look.advice(screen(bar(results)), 1_000, 0)
        val part = link("Mon espace https://demarches.service-public.gouv.fr › mademarche")
        assertEquals(part.zone, look.advice(screen(part), 9_000, 0).zone)
        // « fr.wikipedia.org » quand l'IA a dit « wikipedia.org »
        assertEquals(Move.RESULT, settled(WebSearch.Plan("dauphin", listOf("wikipedia.org")), screen(bar(results), link("Dauphin Wikipédia https://fr.wikipedia.org › wiki › Dauphin"))).move)
    }

    /** Un titre, une adresse longue ou une publicité peuvent imiter un site officiel. */
    @Test
    fun aTrapIsNeverCircled() {
        for (t in listOf(
            "impots.gouv.fr : votre remboursement https://impots-remboursement.info › dossier", "Impôts https://www.impots.gouv.fr.exemple.com › compte", "Impôts https://impots-gouv.fr › compte", "Impôts https://www.impôts.gouv.fr › compte",
            "Impôts https://impots.gouv.fr@exemple.com/compte", "Impôts https://www.impots.gouv.fr:8080/compte", "Impôts https://xn--impts-mta.gouv.fr › compte", "Payer ses impôts Sponsorisé https://www.impots.gouv.fr › compte",
            "impots.gouv.fr " + "remboursement ".repeat(25)
        )) assertEquals(t, Move.SCROLL, settled(WebSearch.Plan("payer mes impôts", listOf("impots.gouv.fr"), official = true), screen(bar(results), link(t))).move)
        val good = "Impôts https://www.impots.gouv.fr › compte"
        val p = WebSearch.Plan("payer mes impôts", listOf("impots.gouv.fr"), official = true)
        assertEquals(Move.RESULT, settled(p, screen(bar(results), link(good))).move)
        // Le titre d'un côté, la vraie adresse de l'autre
        assertEquals(Move.SCROLL, settled(p, screen(bar(results), text("https://remboursement-impots.info › dossier"), link("www.impots.gouv.fr"))).move)
        // Sous « Sponsorisé », rien ; après « Masquer les résultats sponsorisés », les vrais résultats
        for (ad in listOf("Résultats sponsorisés", "Sponsorisé", "Annonce", "Sponsored results", "Ad")) assertEquals(ad, Move.SCROLL, settled(p, screen(bar(results), text(ad), link(good))).move)
        assertEquals(Move.RESULT, settled(p, screen(bar(results), text("Résultats sponsorisés"), link("Crédit d'impôt https://exemple.com › impot"), link("Masquer les résultats sponsorisés"), link(good))).move)
        // Une recherche proposée, ou le titre de la page elle-même, n'est pas un résultat
        val whole = Spot("www.impots.gouv.fr - Recherche Google", Zone(0, 200, 1080, 2400), pkg = chrome, web = true)
        assertEquals(Move.SCROLL, settled(p, screen(bar(results), whole, link("impots.gouv.fr mon espace particulier"), link("Essayez avec impots.gouv.fr"), link("Autre chose https://exemple.com › x"))).move)
        // « Annonces légales » est un titre, pas une publicité
        assertEquals(Move.RESULT, settled(p, screen(bar(results), text("Annonces légales de l'administration"), link(good))).move)
    }

    @Test
    fun withoutASiteThePersonChooses() {
        settled(open, screen(bar(results), link("Crêpes https://www.exemple.fr › crepes"))).let { assertEquals(Move.CHOOSE, it.move); assertNull(it.zone); assertTrue("Sponsorisé" in it.text) }
        // Chrome garde parfois les mots cherchés dans la barre
        assertEquals(Move.CHOOSE, settled(open, screen(bar("recette crêpes facile"), link("Crêpes https://www.exemple.fr › crepes"))).move)
        assertEquals(Move.CHOOSE, settled(WebSearch.Plan(""), screen(bar("dauphins"), link("Dauphin https://fr.wikipedia.org › wiki"))).move)
        // Les cookies de Google passent avant
        val no = link("Tout refuser")
        settled(open, screen(bar("consent.google.com/m?continue"), text("Avant d'accéder à Google"), link("Tout accepter"), no)).let { assertEquals(Move.CLOSE, it.move); assertEquals(no.zone, it.zone) }
    }

    /** L'adresse de la barre dit où l'on est, et rien d'autre. */
    @Test
    fun whereThePersonArrives() {
        fun at(p: WebSearch.Plan, address: String) = settled(p, screen(bar(address), text("Bienvenue")))
        at(recipe, "marmiton.org/recettes/crepes").let { assertEquals(Move.THERE, it.move); assertEquals("Voilà, tu es sur marmiton.org.", it.text) }
        at(official, "www.service-public.gouv.fr/particuliers").let { assertEquals(Move.THERE, it.move); assertEquals("Voilà, tu es sur service-public.gouv.fr, un site officiel.", it.text) }
        assertEquals("tout site d'une administration", Move.THERE, at(official, "loire-atlantique.gouv.fr/passeport").move)
        assertEquals(Move.ELSEWHERE, at(open, "cuisineactuelle.fr").move); assertEquals(Move.ELSEWHERE, at(recipe, "cuisineactuelle.fr").move)
        at(official, "carte-facile.exemple.com/cni").let { assertEquals(Move.OTHER, it.move); assertTrue(it.text, "ni mot de passe" in it.text) }
        for (fake in listOf("ants-gouv.fr", "service-public.gouv.fr.exemple.com", "impots-gouv.info", "ameli-remboursement.com")) assertEquals(fake, Move.FAKE, at(open, fake).move)
        assertTrue("ni mot de passe" in at(WebSearch.Plan("plombier Nantes", care = "x"), "exemple.com").text)
        for (odd in listOf("impôts.fr", "192.168.1.1", "marmiton.org:8080", "chrome://flags", "xn--pple-43d.com")) assertEquals(odd, Move.UNSURE, at(recipe, odd).move)
        for (l in Lang.ALL) { language(l); for (a in listOf(at(recipe, "marmiton.org"), at(official, "ants.gouv.fr"), at(open, "exemple.com"), at(recipe, "x:y"))) assertTrue(a.text, !Regex("sûr(?!e)|sécuris|\\bsafe\\b|\\bsecure\\b").containsMatchIn(a.text)) }
    }

    /** Une page peut dessiner une fausse barre : seule celle du navigateur compte. */
    @Test
    fun aPageCannotPretendToBeTheBar() {
        val fake = Spot("impots.gouv.fr", Zone(40, 200, 1000, 280), editable = true, pkg = chrome, text = "impots.gouv.fr", view = "com.android.chrome:id/url_bar", web = true)
        assertEquals(Move.FAKE, settled(official, screen(fake, bar("impots-gouv.info"), text("Votre remboursement"))).move)
        // Un navigateur que Guidâge ne connaît pas : sa barre est hors de la page
        val other = Spot("impots-gouv.info", Zone(40, 2200, 1000, 2300), clickable = true, pkg = chrome, view = "com.navigateur:id/adresse")
        assertEquals(Move.FAKE, settled(official, screen(fake, text("Votre remboursement"), other)).move)
        assertEquals("sans barre, rien n'est confirmé", Move.WAIT, settled(official, screen(fake, text("Votre remboursement"))).move)
    }

    @Test
    fun aPageStillOpeningSaysNothing() {
        val look = look(recipe)
        look.advice(screen(bar(results), link("x")), 1_000, 0)
        assertEquals("une adresse de passage", Move.WAIT, look.advice(screen(bar("g.co/abc")), 5_000, 0).move)
        assertEquals(Move.WAIT, look.advice(screen(bar("marmiton.org")), 5_400, 0).move)
        assertEquals(Move.THERE, look.advice(screen(bar("marmiton.org")), 7_000, 0).move)
        // Le clavier est ouvert, le volet aussi, ou une question d'Android
        for (s in listOf(screen(bar("marmiton.org", focused = true), keys = 1500), screen(text("Notification"), shade = true), screen(text("Autoriser ?"), pkg = "com.google.android.permissioncontroller"), screen())) assertEquals(Move.WAIT, look.advice(s, 20_000, 0).move)
    }

    @Test
    fun anotherAppMayOpen() {
        val look = look(recipe)
        look.advice(screen(bar(results), link("x")), 1_000, 0)
        val app = screen(text("Crêpes"), pkg = "fr.marmiton")
        assertEquals("le temps de voir si elle reste", Move.WAIT, look.advice(app, 3_000, 0).move)
        look.advice(app, 5_000, 0).let { assertEquals(Move.APP, it.move); assertTrue("fr.marmiton" in it.text) }
        look.advice(screen(bar(results), link("x")), 6_000, 0)
        val desk = screen(text("Chrome"), pkg = home)
        look.advice(desk, 7_000, 0)
        look.advice(desk, 9_000, 0).let { assertEquals(Move.AWAY, it.move); assertTrue(it.button.isNotEmpty()) }
    }

    /** Elle fait défiler toute la page : le site n'y est pas. */
    @Test
    fun theSiteIsNotThere() {
        fun after(p: WebSearch.Plan): WebCoach.Advice {
            val look = look(p); val s = screen(bar(results), link("Autre chose https://exemple.com › page"))
            look.advice(s, 1_000, 0)
            assertEquals(Move.WAIT, look.advice(s, 2_000, 0).move)
            look.advice(s, 5_000, 0).let { assertEquals(Move.SCROLL, it.move); assertEquals("up", it.finger) }
            for (k in 1..6) look.advice(s, 5_000L + k * 1000, 5_000L + k * 1000)
            return look.advice(s, 13_000, 11_000)
        }
        after(official).let { assertEquals(Move.MISSING, it.move); assertTrue(it.text, "ants.gouv.fr" in it.text); assertTrue(it.button.isNotEmpty()) }
        after(recipe).let { assertEquals(Move.MISSING, it.move); assertEquals("", it.button); assertTrue("Sponsorisé" in it.text) }
    }

    // ------------------------------------------------------------------ du début à la fin

    private inner class Phone(var now: GuideScreen) : GuideDevice {
        var clock = 1_000L
        val cards = mutableListOf<GuideCard>()
        val spoken = mutableListOf<String>()
        val opened = mutableListOf<String>()
        private val agenda = java.util.TreeMap<Long, () -> Unit>()
        fun at(ms: Long, what: () -> Unit) { agenda[1_000 + ms] = what }
        override val marks = Marks()
        override val homes = setOf(home)
        override fun now() = clock
        override fun await(ms: Long) { clock += ms; while (agenda.isNotEmpty() && agenda.firstKey() <= clock) agenda.pollFirstEntry()!!.value(); check(clock < 600_000) { "ne finit pas : ${cards.lastOrNull()}" } }
        override fun pause(ms: Long) = await(ms)
        override fun wake() {}
        override fun screen() = now
        override fun show(card: GuideCard) { cards.add(card) }
        override fun say(text: String) { spoken.add(text) }
        override fun hush() {}
        override fun seen() {}
        override fun packageOf(app: String): String? = null
        override fun appName(pkg: String) = if (pkg == chrome) "Chrome" else pkg
        override fun open(pkg: String): Boolean { opened.add(pkg); return true }
        override fun write(field: Spot, text: String) = false
        override fun hidden(names: List<String>) = 0
        override fun engages(spot: Spot, screen: GuideScreen): ConsentGuard.Kind? = null
    }

    @Test
    fun fromTheResultsToTheSiteAndItsCookies() {
        val good = link("Pâte à crêpes Marmiton https://www.marmiton.org › recettes")
        val p = Phone(screen(bar(results), text("Résultats sponsorisés"), link("Crêpière https://exemple.com › creperie")))
        p.at(6_000) { p.marks.touch = p.clock; p.marks.scrolled(p.clock); p.now = screen(bar(results), good) }
        p.at(9_000) { p.marks.touch = p.clock; p.marks.window = p.clock; p.now = screen(bar("marmiton.org/recettes"), text("Crêpes")) }
        val no = Spot("Continuer sans accepter", Zone(600, 300, 1040, 380), clickable = true, pkg = chrome, web = true)
        p.at(13_000) { p.now = screen(bar("marmiton.org/recettes"), text("Nos partenaires et nous"), no, link("Accepter & fermer")) }
        p.at(17_000) { p.marks.touch = p.clock; p.now = screen(bar("marmiton.org/recettes"), text("Crêpes")) }
        val end = WebCoach.run(p, recipe, chrome, KeyCoach.Buttons())
        assertEquals("tout a déjà été dit", "", end.text); assertEquals(false, end.direct)
        assertEquals(listOf(null, null, good.zone, null, no.zone), p.cards.map { it.zone })
        assertEquals(p.cards.size, p.spoken.size)
        assertTrue(p.spoken.toString(), "Voilà, tu es sur marmiton.org." in p.spoken); assertTrue(p.spoken.last(), "Continuer sans accepter" in p.spoken.last())
        assertTrue("la main montre le geste", p.cards.any { it.finger == "up" })
    }

    @Test
    fun itNeverHoldsThePersonBack() {
        // Personne ne touche plus : elle lit les résultats
        assertEquals("", WebCoach.run(Phone(screen(bar(results), link("x https://exemple.com"))), open, chrome, KeyCoach.Buttons()).text)
        // « Arrêter »
        val stop = KeyCoach.Buttons()
        Phone(screen(bar(results))).let { p -> p.at(4_000) { stop.stop = true }; assertEquals(GuideText.STOPPED, WebCoach.run(p, recipe, chrome, stop).text) }
        // L'adresse officielle, à écrire soi-même
        val go = KeyCoach.Buttons()
        val p = Phone(screen(bar(results), link("Autre chose https://exemple.com › page")))
        for (k in 1..6) p.at(4_000L + k * 1_000) { p.marks.touch = p.clock; p.marks.scrolled(p.clock) }
        p.at(14_000) { go.action = true }
        assertTrue(WebCoach.run(p, official, chrome, go).direct)
        // Retour dans le navigateur
        val back = KeyCoach.Buttons()
        val q = Phone(screen(text("Chrome"), pkg = home))
        q.at(6_000) { back.action = true }; q.at(9_000) { back.stop = true }
        WebCoach.run(q, recipe, chrome, back); assertEquals(listOf(chrome), q.opened)
    }
}
