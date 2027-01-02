package com.pasapasdev.guidage

import android.graphics.Rect
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/** Une recherche sur internet, du premier mot jusqu'au site : l'IA la prépare en silence, la personne dit oui, et l'anneau la mène dans le navigateur. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xxhdpi")
class WebOnPhoneTest : FakePhone() {

    /** Ce que l'IA a reçu pour préparer la recherche. */
    private val asked = CopyOnWriteArrayList<String>()
    private fun ai(reply: String) { WebAi.brain = { _, prompt -> asked.add(prompt); reply } }
    private val crepes = """{"words":"recette crêpes facile","site":"www.marmiton.org","name":"Marmiton"}"""

    @Before fun desk() { while (shadowOf(app).nextStartedActivity != null) {}; screen(button("Appareil photo", HOME), button("Chrome", HOME)) }
    @After fun noAi() { WebAi.brain = null }

    // ------------------------------------------------------------------ Chrome

    private val w get() = app.resources.displayMetrics.widthPixels
    private val h get() = app.resources.displayMetrics.heightPixels
    private fun AccessibilityNodeInfo.at(left: Int, top: Int, right: Int, bottom: Int) = apply { setBoundsInScreen(Rect(left, top, right, bottom)) }

    private fun window(type: Int, size: Rect, vararg children: AccessibilityNodeInfo) = AccessibilityWindowInfo().also { v ->
        val root = AccessibilityNodeInfo().apply { packageName = children.firstOrNull()?.packageName ?: "clavier"; isVisibleToUser = true; setBoundsInScreen(size) }
        children.forEach { shadowOf(root).addChild(it) }
        shadowOf(v).run { setRoot(root); setType(type); setBoundsInScreen(size) }
    }
    private fun bar(text: String, focused: Boolean = false) = field("Rechercher ou saisir une URL", CHROME).at(120, 120, w - 150, 230).apply { viewIdResourceName = "$CHROME:id/url_bar"; isFocused = focused; if (text.isNotEmpty()) this.text = text }
    private fun page(vararg children: AccessibilityNodeInfo) = AccessibilityNodeInfo().apply { packageName = CHROME; className = "android.webkit.WebView"; isVisibleToUser = true; setBoundsInScreen(Rect(0, 240, w, h)) }.also { p -> children.forEach { shadowOf(p).addChild(it) } }
    private fun link(t: String, top: Int) = button(t, CHROME).at(30, top, w - 30, top + 200)

    private fun chrome(bar: AccessibilityNodeInfo, vararg inPage: AccessibilityNodeInfo, keys: Boolean = false) {
        val all = Rect(0, 0, w, h)
        val app = window(AccessibilityWindowInfo.TYPE_APPLICATION, all, bar, page(*inPage))
        val enter = AccessibilityNodeInfo().at(w - 160, h - 260, w - 10, h - 130).apply { packageName = "clavier"; isVisibleToUser = true; contentDescription = "Aller" }
        shadowOf(service.get()).setWindows(listOfNotNull(app, if (keys) window(AccessibilityWindowInfo.TYPE_INPUT_METHOD, Rect(0, h * 2 / 3, w, h), enter) else null))
        event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, CHROME); event(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, CHROME)
    }

    private fun choose(answer: String) {
        until("la question") { onCard<View>("guide:choix0") != null }
        val v = (0..3).mapNotNull { onCard<android.widget.TextView>("guide:choix$it") }.first { it.text.toString() == answer }
        ShadowLooper.idleMainLooper(700, TimeUnit.MILLISECONDS); v.performClick()
    }

    /** De l'ouverture du navigateur jusqu'aux résultats. [words] : ce qui doit être écrit dans la barre. */
    private fun searches(words: String) {
        if (Edition.GUIDE_ACTS) until("Chrome s'ouvre") { shadowOf(app).peekNextStartedActivity()?.component?.packageName == CHROME }
        else { until("c'est à elle d'ouvrir") { consigne() in listOf("Ouvre Chrome.", "Open Chrome.") }; assertNull(shadowOf(app).nextStartedActivity) }
        // Chrome rouvre la dernière page lue
        chrome(bar("lemonde.fr/article"), text("Le titre du jour", CHROME))
        until("la barre") { "ouche la longue barre" in sentence() || "ap the long bar" in sentence() }
        assertTrue("rien n'est écrit avant qu'elle touche : $done", done.isEmpty())
        touch("Rechercher ou saisir une URL")
        val typing = bar("lemonde.fr/article", focused = true)
        chrome(typing, keys = true)
        if (!Edition.GUIDE_ACTS) {
            until("quoi écrire") { words in sentence() }
            typing.text = words; touch("x", told = false); event(AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED, CHROME)
        }
        until("la touche du clavier") { "du clavier" in sentence() || "keyboard" in sentence() }
        assertEquals(if (Edition.GUIDE_ACTS) listOf("écrit $words") else emptyList<String>(), done)
        touch("Aller", told = false)
    }

    @Test
    fun theAiPreparesThenTheRingLeads() {
        ai(crepes)
        show("cherche sur internet une recette de crêpes")
        until("la question") { onCard<View>("guide:choix0") != null }
        assertTrue(sentence(), "Marmiton (marmiton.org)" in sentence()); assertNull("rien ne s'ouvre avant son oui", shadowOf(app).nextStartedActivity)
        assertEquals("seule la demande part", listOf("Recherche : « recette de crêpes »"), asked)
        choose("Oui, montre-moi")
        searches("recette crêpes facile")
        chrome(bar("google.com/search?q=recette"), text("Résultats sponsorisés", CHROME).at(30, 260, 600, 320), link("Crêpière https://www.marmiton.org.exemple.com › creperie", 340))
        until("faire défiler") { "défiler" in sentence() }
        chrome(bar("google.com/search?q=recette"), link("Cuisine https://www.cuisine.exemple.fr › crepes", 400), link("Crêpes faciles Marmiton https://www.marmiton.org › recettes", 700))
        until("le bon résultat") { "marmiton.org" in sentence() && "ouche ce résultat" in sentence() }
        touch("Crêpes faciles"); chrome(bar("marmiton.org/recettes/crepes"), text("Crêpes faciles", CHROME))
        end()
        assertTrue("$said", "Voilà, tu es sur marmiton.org." in said)
        assertEquals("l'IA n'a servi qu'une fois, avant d'ouvrir quoi que ce soit", 1, asked.size); assertTrue(seen.isEmpty())
        assertTrue("rien n'est retenu", RouteBook(app).all().isEmpty())
        assertFalse("Guidâge n'a rien touché : $done", done.any { it.startsWith("touche") || it == "entrée" })
    }

    @Test
    fun shePrefersToChoose() {
        ai(crepes)
        show("cherche sur internet une recette de crêpes")
        choose("Non, je choisirai"); searches("recette crêpes facile")
        chrome(bar("google.com/search?q=recette"), link("Cuisine https://www.cuisine.exemple.fr › crepes", 400), link("Crêpes faciles Marmiton https://www.marmiton.org › recettes", 700))
        until("les résultats") { "Sponsorisé" in sentence() }
        touch("Cuisine"); chrome(bar("cuisine.exemple.fr/crepes"), text("Crêpes", CHROME))
        end()
        assertTrue("$said", "Voilà, tu es sur cuisine.exemple.fr." in said)
    }

    /** Impôts, santé, papiers : l'IA n'est pas interrogée, et seul un site officiel est entouré. */
    @Test
    fun anOfficialSubjectNeverReachesTheAi() {
        ai("""{"words":"impots","site":"www.impots-remboursement.info","name":"Impôts"}""")
        Hand.brain = { p -> seen.add(p); route(act("do" to "end", "say" to "fini")) }
        for (q in listOf("payer mes impôts sur internet", "renouveler ma carte d'identité")) {
            done.clear(); show(q)
            searches(WebSearch.plan(WebSearch.of(q) ?: WebSearch.official(q, "FR")!!, "FR")!!.words); while (shadowOf(app).nextStartedActivity != null) {}
            chrome(bar("google.com/search?q=x"), link("www.service-public.gouv.fr https://aide-papiers.exemple.com › cni", 300), link("Le site https://www.service-public.gouv.fr › vosdroits", 700))
            until("le site officiel") { "service-public.gouv.fr est une adresse officielle" in sentence() }
            Hand.stop(); end(); screen(button("Chrome", HOME))
        }
        assertTrue("$asked $seen", asked.isEmpty() && seen.isEmpty())
    }

    /** Un site officiel demandé par son nom : son adresse s'écrit, sans passer par les résultats. */
    @Test
    fun aKnownSiteIsOpenedByItsAddress() {
        show("aller sur le site des impôts")
        searches("www.impots.gouv.fr"); chrome(bar("impots.gouv.fr/accueil"), text("Bienvenue", CHROME))
        end()
        assertTrue("$said", "Voilà, tu es sur impots.gouv.fr. C'est une adresse officielle." in said)
    }

    /** Un proche, ou un escroc, a donné une adresse qui imite celle des impôts. */
    @Test
    fun aFakeAddressIsReplacedByTheRealOne() {
        show("va sur www.impots-gouv.info")
        until("la mise en garde") { "n'est pas une adresse officielle" in sentence() && "impots.gouv.fr" in sentence() }
        choose("Aller sur impots.gouv.fr"); searches("www.impots.gouv.fr")
        Hand.stop(); end()
    }

    /** Sans liste ni IA pour ce sujet : une mise en garde, puis ses propres mots. */
    @Test
    fun aRiskySubjectIsExplainedFirst() {
        ai(crepes)
        show("trouver le numéro du service client de mon opérateur sur internet")
        until("la mise en garde") { "De faux numéros" in sentence() }
        choose("Arrêter"); end()
        assertNull("rien ne s'est ouvert", shadowOf(app).nextStartedActivity); assertTrue(asked.isEmpty())
    }

    /** Une appli de prise de contrôle : ni son site, ni l'IA, ni une réponse de l'IA n'y mènent. Le numéro d'une personne ne part pas non plus. */
    @Test
    fun whatIsNeverSearchedWithTheAi() {
        ai("""{"words":"anydesk telecharger","site":"anydesk.com","name":"AnyDesk"}""")
        for (q in listOf("cherche anydesk sur internet", "va sur le site anydesk.com", "va sur le site de teamviewer", "ouvre anydesk.com", "télécharger anydesk sur internet")) {
            said.clear(); show(q); end()
            assertTrue("$q : $said", said.any { "commander ton téléphone" in it }); assertNull(q, shadowOf(app).nextStartedActivity)
        }
        assertTrue("$asked", asked.isEmpty())
        said.clear(); show("cherche sur internet comment voir l'écran de ma fille"); end()
        assertEquals("l'IA l'a proposée : même arrêt", 1, asked.size); assertTrue("$said", said.any { "AnyDesk laisse quelqu'un d'autre" in it }); assertNull(shadowOf(app).nextStartedActivity)
        asked.clear(); show("cherche sur internet à qui est le 06 12 34 56 78")
        searches("à qui est le 06 12 34 56 78"); assertTrue("$asked", asked.isEmpty()); Hand.stop(); end()
    }

    /** L'IA du pas à pas a compris qu'il fallait chercher sur internet : le même chemin, avec les mêmes contrôles. */
    @Test
    fun theGuideAiMaySendToTheWeb() {
        routes(route(act("do" to "web", "text" to "horaires piscine Nantes", "app" to "metropole.nantes.fr", "say" to "Nantes Métropole")))
        show("connaître les horaires de la piscine de Nantes")
        choose("Oui, montre-moi"); searches("horaires piscine Nantes")
        Hand.stop(); end(); screen(button("Chrome", HOME)); done.clear(); while (shadowOf(app).nextStartedActivity != null) {}
        // Une adresse douteuse est oubliée, et les mots restent
        routes(route(act("do" to "web", "text" to "horaires piscine Nantes", "app" to "nantes-gouv.info")))
        show("connaître les horaires de la piscine de Nantes")
        searches("horaires piscine Nantes")
        Hand.stop(); end()
    }

    /** En anglais, le même chemin, jusqu'au site officiel du pays de la personne. */
    @Test @Config(qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
    fun theSameInEnglish() {
        ai("""{"words":"easy pancake recipe","site":"www.allrecipes.com","name":"Allrecipes"}""")
        show("search the web for a pancake recipe")
        until("la question") { onCard<View>("guide:choix0") != null }
        assertTrue(sentence(), "Allrecipes (allrecipes.com)" in sentence()); assertEquals(listOf("Search: « pancake recipe »"), asked)
        choose("Yes, show me"); searches("easy pancake recipe")
        chrome(bar("google.com/search?q=x"), text("Sponsored", CHROME).at(30, 260, 600, 320), link("Pancakes https://www.exemple.com › pan", 340)); until("faire défiler") { "Scroll down" in sentence() }
        chrome(bar("google.com/search?q=x"), link("Good Old-Fashioned Pancakes Allrecipes https://www.allrecipes.com › recipe", 400)); until("le bon résultat") { "allrecipes.com" in sentence() && "ap this result" in sentence() }
        touch("Good"); chrome(bar("allrecipes.com/recipe"), text("Pancakes", CHROME)); end()
        assertTrue("$said", "There, you're on allrecipes.com." in said)
        // Une démarche, sans dire « internet »
        done.clear(); while (shadowOf(app).nextStartedActivity != null) {}; screen(button("Chrome", HOME))
        show("how do I renew my passport"); searches("renew my passport")
        chrome(bar("google.com/search?q=x"), link("Renew your passport https://www.passport-help.exemple.com › renew", 300), link("Renew an Adult Passport U.S. Department of State https://travel.state.gov › passports", 700))
        until("le site officiel") { "travel.state.gov is an official address" in sentence() }
        Hand.stop(); end(); assertEquals(1, asked.size)
    }

    /** L'IA ne répond pas : les mots de la personne suffisent. */
    @Test
    fun withoutAnAnswerHerWordsAreUsed() {
        for (r in listOf("", "Je ne sais pas", "{}", """{"words":"https://www.exemple.com"}""")) {
            ai(r); done.clear(); show("cherche sur internet une recette de crêpes")
            searches("recette de crêpes")
            Hand.stop(); end(); screen(button("Chrome", HOME)); while (shadowOf(app).nextStartedActivity != null) {}
        }
    }
}
