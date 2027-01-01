package com.pasapasdev.guidage

import com.pasapasdev.guidage.TaskStep.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Une tâche montrée est refaite sur un téléphone simulé : pages lentes, listes à faire défiler, boutons disparus, codes à écrire soi-même. */
class KnackRunnerTest {

    /** Les mains de Guidâge sur le téléphone simulé : elles touchent, écrivent, reviennent en arrière et font défiler. */
    private class Hands(val phone: Phone) : KnackDevice {
        val did = mutableListOf<String>()
        val cards = mutableListOf<GuideCard?>()
        val names = HashMap<Page, String>()
        val before = HashMap<Page, Page>()
        val below = HashMap<Page, List<List<String>>>()
        private val at = HashMap<Page, Int>()
        var quick: Page? = null
        private var under: Page? = null
        var loupe = true
        var need: (String) -> ConsentGuard.Need? = { null }
        var yes = true
        override val marks get() = phone.marks
        override fun now() = phone.clock
        override fun await(ms: Long) = phone.await(ms)
        /** Un champ garde son indication, même rempli. */
        override fun screen() = phone.screen().run { GuideScreen(pkg, spots.map { s -> if (s.editable) s.copy(label = phone.page.fields.first { phone.page.zone(it) == s.zone }) else s }, width, height, shade, keyboardTop) }
        override fun page() = names[phone.page].orEmpty()
        override fun open(pkg: String, name: String): Boolean { did += "ouvre $name"; if (pkg !in phone.fronts) return false; phone.open(pkg); return true }
        override fun touch(spot: Spot, long: Boolean): Boolean {
            val p = phone.page
            val l = (p.labels + p.fields).first { p.zone(it) == spot.zone }
            did += (if (long) "garde " else "touche ") + l
            val t = phone.clock
            phone.at(30) { marks.click(Click(t + 30, l, { spot.zone }, long)); p.checked[l]?.let { c -> p.checked[l] = !c; marks.content = phone.clock } }
            p.opens[l]?.let { o -> phone.at(phone.loading) { o() } }
            return true
        }
        override fun write(field: Spot, text: String): Boolean { did += "écrit $text"; return phone.write(field, text) }
        override fun enter(field: Spot): Boolean { if (!loupe) return false; did += "loupe"; phone.page.opens[KEY_NAME]?.let { o -> phone.at(phone.loading) { o() } }; return true }
        override fun back(): Boolean { did += "retour"; before[phone.page]?.let { b -> phone.at(200) { phone.go(b) } }; return true }
        override fun tiles(open: Boolean): Boolean { did += if (open) "ouvre le volet" else "ferme le volet"; if (open) { under = phone.page; phone.at(200) { phone.go(quick!!) } } else phone.at(100) { phone.go(under!!) }; return true }
        override fun scroll(down: Boolean): Boolean {
            val p = phone.page; val all = below[p] ?: return false
            val k = (at[p] ?: 0) + if (down) 1 else -1
            if (k !in all.indices) return false
            at[p] = k; did += if (down) "descend" else "monte"; p.labels = all[k]; marks.content = phone.clock
            return true
        }
        override fun need(type: String, spot: Spot, s: GuideScreen) = if (type == "enter") null else need(spot.label)
        override fun ask(need: ConsentGuard.Need): Boolean { did += "demande"; phone.pause(1500); return yes }
        override fun progress(i: Int, n: Int) {}
        override fun turn(card: GuideCard?) { cards += card }
        override fun say(text: String) = phone.say(text)
    }

    private val home = Page(HOME, "WhatsApp", "Paramètres")
    private val chats = Page(WHATSAPP, "Marie", "Paul", "Appels")
    private val marie = Page(WHATSAPP, "Revenir", "Envoyer", fields = listOf("Message"))
    private val phone = Phone(home).apply { fronts[WHATSAPP] = chats; link(chats, "Marie", marie); obeys = false }
    private val hands = Hands(phone).apply { names[chats] = "w/Main"; names[marie] = "w/Chat"; before[marie] = chats }
    private var stop = false
    private var runner: KnackRunner? = null

    private fun tap(l: String, pkg: String = WHATSAPP) = TaskStep(Kind.TAP, l, pkg = pkg)
    private fun write(f: String, t: String) = TaskStep(Kind.TYPE, f, t, WHATSAPP)
    private val open = TaskStep(Kind.OPEN, "WhatsApp", pkg = WHATSAPP)
    private fun run(vararg s: TaskStep) = KnackRunner(s.toList(), hands) { stop }.also { runner = it }.run()
    /** L'utilisateur fait ce geste, [after] millisecondes après que la main lui a été rendue. */
    private fun whenAsked(after: Long = 2000, what: () -> Unit) { var told = false; fun look() { phone.at(100) { if (!told && hands.cards.lastOrNull() != null) { told = true; phone.at(after, what) } else if (!told) look() } }; look() }
    private val cards get() = hands.cards.filterNotNull().map { it.text }

    // ------------------------------------------------------------------ tout se passe bien

    @Test
    fun aTaskIsDoneAgainAndAgain() {
        val sent = Page(WHATSAPP, "Revenir", fields = listOf("Message")); phone.link(marie, "Envoyer", sent); hands.names[sent] = "w/Chat"; hands.before[sent] = chats
        val task = arrayOf(open, tap("Marie"), write("Message", "J'arrive"), tap("Envoyer"), TaskStep(Kind.BACK, page = "w/Main", on = true), tap("Appels"))
        val once = listOf("ouvre WhatsApp", "touche Marie", "écrit J'arrive", "touche Envoyer", "retour", "touche Appels")
        val t0 = phone.clock
        repeat(3) { hands.did.clear(); assertEquals("C'est fait.", run(*task)); assertEquals(once, hands.did) }
        assertTrue("trop lent : ${(phone.clock - t0) / 3} ms par fois", (phone.clock - t0) / 3 < 9000)
        assertTrue(cards.isEmpty())
    }

    @Test
    fun aSlowPageIsWaitedFor() {
        phone.loading = 5000
        assertEquals("C'est fait.", run(open, tap("Marie"), write("Message", "J'arrive")))
        assertEquals(listOf("ouvre WhatsApp", "touche Marie", "écrit J'arrive"), hands.did)
    }

    /** Le bouton est plus bas dans la liste, ou plus haut. */
    @Test
    fun aButtonOffTheScreenIsLookedFor() {
        hands.below[chats] = listOf(listOf("Marie", "Paul"), listOf("Paul", "Zoé"), listOf("Zoé", "Yann"))
        assertEquals("C'est fait.", run(open, tap("Yann"), tap("Marie")))
        assertEquals(listOf("ouvre WhatsApp", "descend", "descend", "touche Yann", "monte", "monte", "touche Marie"), hands.did)
    }

    /** L'interrupteur est déjà comme l'utilisateur l'avait laissé : le toucher ferait l'inverse. */
    @Test
    fun aSwitchAlreadyRightIsLeftAlone() {
        val wifi = Page(SETTINGS, "Wi-Fi", "Bluetooth").apply { checked["Wi-Fi"] = true; checked["Bluetooth"] = false }
        phone.page = wifi
        assertEquals("C'est fait.", run(tap("Wi-Fi", SETTINGS).copy(on = true), tap("Bluetooth", SETTINGS).copy(on = true)))
        assertEquals(listOf("touche Bluetooth"), hands.did); assertEquals(mapOf("Wi-Fi" to true, "Bluetooth" to true), wifi.checked.toMap())
    }

    @Test
    fun aQuickSettingIsChangedThenTheScreenComesBack() {
        phone.page = chats; hands.quick = Page(GuidePhone.SYSTEM_UI, "Wi-Fi, MaBox", "Lampe torche", shade = true).apply { checked["Lampe torche"] = false }
        assertEquals("C'est fait.", run(TaskStep(Kind.TILE, "Lampe torche", pkg = GuidePhone.SYSTEM_UI, on = true), tap("Marie")))
        assertEquals(listOf("ouvre le volet", "touche Lampe torche", "ferme le volet", "touche Marie"), hands.did)
    }

    /** Une recherche se lance avec la loupe du clavier, que personne n'a pu voir : elle part toute seule. */
    @Test
    fun aSearchIsLaunched() {
        val search = Page(WHATSAPP, "Retour", fields = listOf("Rechercher")); val found = Page(WHATSAPP, "Pizza Napoli")
        phone.page = search; phone.link(search, KEY_NAME, found)
        assertEquals("C'est fait.", run(write("Rechercher", "pizza"), tap("Pizza Napoli")))
        assertEquals(listOf("écrit pizza", "loupe", "touche Pizza Napoli"), hands.did)
        // Les propositions apparaissent déjà pendant que l'on écrit : rien de plus à faire
        hands.did.clear(); phone.page = Page(WHATSAPP, "Pizza Napoli", fields = listOf("Rechercher"))
        assertEquals("C'est fait.", run(write("Rechercher", "pizza"), tap("Pizza Napoli"))); assertEquals(listOf("écrit pizza", "touche Pizza Napoli"), hands.did)
        // Une conversation n'est pas une recherche : rien ne part tout seul
        hands.did.clear(); phone.page = marie; assertEquals("C'est fait.", run(write("Message", "J'arrive"))); assertEquals(listOf("écrit J'arrive"), hands.did)
    }

    /** « Suivant », puis « Suivant » sur la page d'après : la première n'est pas touchée deux fois. */
    @Test
    fun theSameButtonOnTwoPages() {
        val a = Page(SETTINGS, "Bienvenue", "Suivant"); val b = Page(SETTINGS, "Langue", "Français", "Suivant"); val c = Page(SETTINGS, "Terminé")
        phone.page = a; phone.loading = 2500; phone.link(a, "Suivant", b); phone.link(b, "Suivant", c)
        assertEquals("C'est fait.", run(tap("Suivant", SETTINGS), tap("Suivant", SETTINGS), tap("Terminé", SETTINGS)))
        assertEquals(listOf("touche Suivant", "touche Suivant", "touche Terminé"), hands.did)
    }

    /** La page s'était refermée toute seule pendant la démonstration : « retour » quitterait l'appli. */
    @Test
    fun aPageThatClosesItselfIsNotLeftTwice() {
        phone.page = marie; phone.at(1500) { phone.go(chats) }
        assertEquals("C'est fait.", run(TaskStep(Kind.BACK, page = "w/Main"), tap("Paul"))); assertEquals(listOf("touche Paul"), hands.did)
        // Le clavier est ouvert : le premier « retour » le ferme
        hands.did.clear(); phone.page = marie.apply { key = "Envoyer"; focus = "Message" }; hands.before.remove(marie)
        phone.at(700) { marie.focus = ""; phone.marks.content = phone.clock; hands.before[marie] = chats }
        assertEquals("C'est fait.", run(TaskStep(Kind.BACK, page = "w/Main", on = true), tap("Paul"))); assertEquals("touche Paul", hands.did.last()); assertTrue("${hands.did}", hands.did.size in 2..4)
    }

    // ------------------------------------------------------------------ un bouton manque

    /** Au lieu de s'arrêter, il demande à l'utilisateur de toucher le bouton, et reprend. */
    @Test
    fun theUserHelpsAndItGoesOn() {
        chats.labels = listOf("Paul", "Maman", "Appels"); phone.link(chats, "Maman", marie)
        whenAsked { phone.touch("Maman") }
        assertEquals("C'est fait.", run(open, tap("Marie"), write("Message", "J'arrive")))
        assertEquals(listOf("Touche « Marie » toi-même : je ne trouve pas où c'est. Je continue ensuite."), cards)
        assertEquals("il le dit aussi", cards, phone.spoken.toList())
        assertEquals("la suite est apparue : il écrit", listOf("ouvre WhatsApp", "écrit J'arrive"), hands.did)
        assertEquals("la carte est rangée", null, hands.cards.last())
    }

    /** Une fenêtre cachait le bouton : l'utilisateur la ferme, et le bouton est entouré. */
    @Test
    fun aButtonThatComesBackIsShown() {
        val ad = Page(WHATSAPP, "Nouveautés", "Fermer"); phone.fronts[WHATSAPP] = ad; phone.link(ad, "Fermer", chats)
        whenAsked { phone.touch("Fermer"); phone.at(3000) { phone.touch("Marie") } }
        assertEquals("C'est fait.", run(open, tap("Marie"), write("Message", "J'arrive")))
        assertEquals(listOf("Touche « Marie » toi-même : je ne trouve pas où c'est. Je continue ensuite.", "Touche « Marie »."), cards)
        assertEquals(chats.zone("Marie"), hands.cards.filterNotNull().last().zone)
        assertEquals(listOf("ouvre WhatsApp", "écrit J'arrive"), hands.did)
    }

    /** Il arrive après dix secondes, sans que personne ne touche rien : la page était lente. */
    @Test
    fun aVerySlowPageNeedsNobody() {
        val wait = Page(WHATSAPP, "Chargement"); phone.fronts[WHATSAPP] = wait; phone.at(14_000) { phone.go(chats) }
        assertEquals("C'est fait.", run(open, tap("Marie"))); assertEquals(listOf("ouvre WhatsApp", "touche Marie"), hands.did)
    }

    @Test
    fun theUserCanSayItIsDoneOrStop() {
        phone.page = chats
        whenAsked { runner!!.done = true }
        assertEquals("C'est fait.", run(tap("Zoé"), tap("Appels"))); assertEquals(listOf("touche Appels"), hands.did)
        hands.did.clear(); hands.cards.clear(); whenAsked { stop = true }
        assertEquals("Arrêté.", run(tap("Zoé"), tap("Appels"))); assertTrue(hands.did.isEmpty())
    }

    /** Personne ne répond : il s'arrête, sans rien toucher d'autre. */
    @Test
    fun aloneItStops() {
        phone.page = chats
        assertEquals("Je me suis arrêté : je ne trouve pas « Zoé ». L'appli a peut-être changé. Montre-moi la tâche à nouveau.", run(tap("Zoé"), tap("Appels")))
        assertTrue(hands.did.isEmpty()); assertTrue(phone.clock - 100_000 in 60_000..75_000)
    }

    /** Le champ montré n'est plus là : le texte ne part pas dans un autre. Dès qu'il revient, il est rempli. */
    @Test
    fun aMissingFieldIsNotReplacedByAnother() {
        phone.page = Page(WHATSAPP, "Envoyer", fields = listOf("Rechercher"))
        whenAsked { phone.marks.touch = phone.clock; phone.go(marie) }
        assertEquals("C'est fait.", run(write("Message", "J'arrive"))); assertEquals(listOf("écrit J'arrive"), hands.did); assertTrue(marie.typed["Message"] == "J'arrive")
    }

    @Test
    fun anAppThatIsGoneIsSaid() = assertEquals("Je ne trouve plus « Amazon » sur ce téléphone.", run(TaskStep(Kind.OPEN, "Amazon", pkg = "com.amazon"), tap("Panier")))

    // ------------------------------------------------------------------ ce que seul l'utilisateur peut faire

    /** « Valider » est déjà à l'écran : il attend pourtant que le code soit écrit. */
    @Test
    fun aCodeIsLeftToTheUser() {
        val code = Page(WHATSAPP, "Valider", fields = listOf("Code")); val inside = Page(WHATSAPP, "Mes comptes"); phone.page = code; phone.link(code, "Valider", inside)
        whenAsked(8000) { assertTrue("il attend", hands.did.isEmpty()); runner!!.done = true }
        assertEquals("C'est fait.", run(TaskStep(Kind.SECRET), tap("Valider"), tap("Mes comptes"))); assertEquals(listOf("touche Valider", "touche Mes comptes"), hands.did)
        assertEquals(listOf("Écris toi-même ton mot de passe ou ton code, puis touche « C'est fait »."), cards)
        // L'utilisateur a validé lui-même : ce geste-là aussi est fait
        hands.did.clear(); hands.cards.clear(); phone.page = code; whenAsked { phone.touch("Valider") }
        assertEquals("C'est fait.", run(TaskStep(Kind.SECRET), tap("Valider"), tap("Mes comptes"))); assertEquals(listOf("touche Mes comptes"), hands.did)
    }

    @Test
    fun aButtonWithoutAName() {
        phone.page = chats; val menu = Page(WHATSAPP, "Archiver"); chats.labels += "#sans nom"; phone.link(chats, "#sans nom", menu)
        whenAsked { phone.touch("#sans nom") }
        assertEquals("C'est fait.", run(TaskStep(Kind.YOURS), tap("Archiver"))); assertEquals(listOf("touche Archiver"), hands.did)
    }

    // ------------------------------------------------------------------ un geste qui engage

    @Test
    fun nothingLeavesWithoutAYes() {
        val send = ConsentGuard.Need(ConsentGuard.Kind.SEND, "J'envoie ?"); hands.need = { if (it == "Envoyer") send else null }
        phone.page = marie; hands.yes = false
        assertEquals("D'accord, je m'arrête là, sans le faire.", run(write("Message", "J'arrive"), tap("Envoyer"), tap("Revenir"))); assertEquals(listOf("écrit J'arrive", "demande"), hands.did)
        hands.did.clear(); hands.yes = true
        assertEquals("C'est fait.", run(write("Message", "J'arrive"), tap("Envoyer"))); assertEquals(listOf("écrit J'arrive", "demande", "touche Envoyer"), hands.did)
        // Le message a changé pendant la réponse : il redemande
        hands.did.clear(); var n = 0; hands.need = { if (it == "Envoyer") ConsentGuard.Need(ConsentGuard.Kind.SEND, "J'envoie ?", content = "${++n}") else null }
        assertFalse("touche Envoyer" in run(tap("Envoyer")).let { hands.did }); assertEquals(listOf("demande", "demande", "demande"), hands.did)
    }
}
