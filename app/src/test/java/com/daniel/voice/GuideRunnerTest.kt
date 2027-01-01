package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * « Montre-moi comment » sur un téléphone simulé, qui a sa propre horloge : l'utilisateur touche ce que Guidoigt entoure, l'écran change
 * un peu après, et la réponse de l'IA arrive geste par geste.
 */
class GuideRunnerTest {

    private companion object {
        const val WHATSAPP = "com.whatsapp"
        const val SETTINGS = "com.android.settings"
        const val HOME = "com.miui.home"
        const val W = 1080
        const val H = 2400
    }

    /** Un écran simulé : ses boutons, et ce que chacun ouvre. */
    private inner class Page(val pkg: String, vararg labels: String, val fields: List<String> = emptyList(), val shade: Boolean = false) {
        var labels = labels.toList()
        val opens = HashMap<String, () -> Unit>()
        val typed = HashMap<String, String>()
        var focus = ""
        val checked = HashMap<String, Boolean>()
        var hidden = emptyList<String>()
        /** Les boutons qui ne prennent pas toute une ligne. */
        val zones = HashMap<String, Zone>()
        fun zone(label: String) = zones[label] ?: (labels + fields).indexOf(label).let { Zone(0, 200 + it * 160, W, 340 + it * 160) }
        fun screen() = GuideScreen(pkg, labels.map { Spot(it, zone(it), clickable = !it.startsWith("#"), checked = checked[it], pkg = pkg) } +
            fields.map { Spot(typed[it] ?: it, zone(it), clickable = true, editable = true, focused = it == focus, text = typed[it].orEmpty(), pkg = pkg) }, W, H, shade)
    }

    /** Ce que l'appli signale de l'appui : tout, seulement le toucher (écrans Compose, Flutter), ou rien du tout. */
    private enum class Signals { CLICK, TOUCH, NOTHING }

    private inner class Phone(var page: Page, var signals: Signals = Signals.CLICK, val reaction: Long = 900) : GuideDevice {
        var clock = 100_000L
        private val agenda = java.util.PriorityQueue<Pair<Long, () -> Unit>>(compareBy { it.first })
        override val marks = Marks()
        override val homes = setOf(HOME)
        val cards = mutableListOf<Pair<Long, GuideCard>>()
        val spoken = mutableListOf<String>()
        /** Ce que l'on entend, à quelle heure ; "" : Guidoigt se tait. */
        val voice = mutableListOf<Pair<Long, String>>()
        val opened = mutableListOf<String>()
        val touches = mutableListOf<Pair<Long, String>>()
        val apps = hashMapOf("WhatsApp" to WHATSAPP, "Paramètres" to SETTINGS)
        val fronts = HashMap<String, Page>()
        var seen = 0
        var looks = 0
        /** L'utilisateur fait ce qui est entouré. Sinon, le test décide. */
        var obeys = true
        /** Temps que met l'appli à afficher l'écran suivant. */
        var loading = 250L

        fun at(delay: Long, what: () -> Unit) { agenda.add(clock + delay to what) }
        private fun play(until: Long) { while (agenda.isNotEmpty() && agenda.peek()!!.first <= until) agenda.poll()!!.let { clock = maxOf(clock, it.first); it.second() } }

        override fun now() = clock
        override fun await(ms: Long) {
            val until = clock + ms
            val first = agenda.peek()?.first
            if (first != null && first <= until) play(first) else clock = until
            check(clock < 100_000L + 900_000) { "le guidage ne finit pas : ${cards.takeLast(3)}" }
        }
        override fun pause(ms: Long) { val until = clock + ms; play(until); clock = until }
        override fun wake() {}
        override fun screen(): GuideScreen { looks++; pause(40); return page.screen() }
        override fun show(card: GuideCard) {
            val before = cards.lastOrNull()?.second
            cards.add(clock to card)
            if (obeys && card.zone != null && card.zone != before?.zone) {
                val p = page
                at(reaction) { if (page === p && cards.last().second.zone == card.zone) (p.labels + p.fields).firstOrNull { p.zone(it) == card.zone }?.let { touch(it) } }
            }
        }
        override fun say(text: String) { spoken.add(text); voice.add(clock to text) }
        override fun hush() { voice.add(clock to "") }
        override fun seen() { seen++ }
        override fun packageOf(app: String) = apps[app]
        override fun appName(pkg: String) = apps.entries.firstOrNull { it.value == pkg }?.key ?: pkg
        override fun open(pkg: String): Boolean { opened.add(pkg); at(400) { go(fronts.getValue(pkg)) }; return true }
        override fun write(field: Spot, text: String): Boolean { page.fields.firstOrNull { page.zone(it) == field.zone }?.let { page.typed[it] = text; page.focus = it }; marks.text = clock; return true }
        override fun hidden(names: List<String>) = if (page.hidden.any { h -> GuideMatch.name(names, h) >= GuideMatch.SURE }) 1 else 0
        override fun engages(spot: Spot, screen: GuideScreen) = ConsentGuard.kindOf(spot.label, ConsentGuard.Sight(screen.pkg, "", ConsentGuard.Place.CHAT))

        fun go(p: Page) { page = p; if (signals == Signals.TOUCH) marks.content = clock else marks.window = clock }
        fun touch(label: String, long: Boolean = false) {
            val p = page
            touches.add(clock to label)
            if (signals != Signals.NOTHING) marks.touch = clock
            val done = clock + 70
            if (signals == Signals.CLICK) at(70) { marks.click(Click(done, label, { p.zone(label) }, long)) }
            if (label in p.fields) at(100) { p.focus = label; marks.content = clock }
            p.checked[label]?.let { c -> at(100) { p.checked[label] = !c; marks.content = clock } }
            p.opens[label]?.let { o -> at(70 + loading) { o() } }
        }
        fun link(from: Page, label: String, to: Page) { from.opens[label] = { go(to) } }
        fun scroll(more: List<String>) { marks.touch = clock; at(60) { marks.scrolled(clock); page.labels = more }; at(160) { marks.scrolled(clock) }; at(260) { marks.scrolled(clock) } }

        val rings get() = cards.filter { it.second.zone != null }
        /** Entre le toucher et l'anneau suivant. */
        fun delays() = touches.mapNotNull { (t, _) -> rings.firstOrNull { it.first > t }?.let { it.first - t } }
    }

    /** L'IA simulée : le premier geste arrive au bout de [first] ms, les suivants toutes les [each] ms. */
    private inner class Ai(val phone: Phone, vararg answers: List<GuideStep>?, val first: Long = 1000, val each: Long = 150) : GuidePlanner {
        private val left = ArrayDeque(answers.toList())
        val asked = mutableListOf<GuidePlanner.Request>()
        val dropped = mutableListOf<Route>()
        var hides = { _: GuideScreen -> false }
        override fun ask(r: GuidePlanner.Request): Route? {
            asked.add(r)
            val steps = (if (left.isEmpty()) return null else left.removeFirst()) ?: return Route().also { phone.at(first) { it.close("pas de connexion internet") } }
            val route = Route()
            steps.forEachIndexed { k, s -> phone.at(first + k * each) { route.add(s) } }
            phone.at(first + steps.size * each) { route.close() }
            return route
        }
        override fun drop(route: Route) { dropped.add(route) }
        override fun canSee(screen: GuideScreen) = !hides(screen)
    }

    private fun tap(vararg on: String, say: String = "") = GuideStep(Act.TAP, on.toList(), say = say)
    private fun end(say: String) = GuideStep(Act.END, say = say)

    private fun GuidePlanner.first(goal: String = "envoyer une photo") = ask(GuidePlanner.Request(goal, null))!!

    /** Une photo sur WhatsApp : quatre écrans, quatre gestes. */
    private fun photo(signals: Signals): Pair<Phone, List<GuideStep>> {
        val chats = Page(WHATSAPP, "#Discussions", "Paul", "Marie", "Nouvelle discussion")
        val chat = Page(WHATSAPP, "#Marie", "Appel vidéo", "Joindre", "Appareil photo", fields = listOf("Message"))
        val menu = Page(WHATSAPP, "Document", "Galerie", "Contact", "Sondage")
        val album = Page(WHATSAPP, "#Récents", "Photo 1", "Photo 2", "Photo 3")
        val ready = Page(WHATSAPP, "Recadrer", "Envoyer", fields = listOf("Ajouter une légende"))
        val phone = Phone(Page(HOME, "WhatsApp", "Chrome"), signals)
        phone.fronts[WHATSAPP] = chats
        phone.link(chats, "Marie", chat); phone.link(chat, "Joindre", menu); phone.link(menu, "Galerie", album); phone.link(album, "Photo 2", ready); phone.link(ready, "Envoyer", chat)
        return phone to listOf(
            GuideStep(Act.OPEN, app = "WhatsApp"), tap("Marie", say = "Touche Marie."), tap("Pièce jointe", "Joindre", say = "Touche le trombone."), tap("Galerie", say = "Touche Galerie."),
            GuideStep(Act.PICK, say = "Choisis ta photo."), tap("Envoyer", say = "Touche Envoyer, la photo part."), end("Ta photo est partie.")
        )
    }

    /** Pendant « Choisis ta photo », rien n'est entouré : l'utilisateur en touche une. */
    private fun Phone.picks(label: String) = at(0) { }.also {
        val inner = this
        fun watch() { inner.at(200) { if (cards.lastOrNull()?.second?.text == "Choisis ta photo." && page.labels.contains(label) && touches.none { it.second == label }) at(1200) { touch(label) } else watch() } }
        watch()
    }

    /** « Garde le doigt appuyé sur le message de ton choix » : rien n'est entouré, et Guidoigt suit quand même. */
    @Test
    fun aGestureOfTheUsersChoiceIsFollowed() {
        for (signals in listOf(Signals.CLICK, Signals.TOUCH)) {
            val chat = Page(WHATSAPP, "#Marie", "Bonjour", "Tu viens ?", "Joindre")
            val chosen = Page(WHATSAPP, "Annuler la sélection", "Supprimer", "Bonjour", "Tu viens ?")
            val gone = Page(WHATSAPP, "#Marie", "Tu viens ?", "Joindre", "Appel vidéo", "Appel vocal")
            val phone = Phone(chat, signals)
            phone.link(chat, "Bonjour", chosen); phone.link(chosen, "Supprimer", gone)
            val ai = Ai(phone, listOf(GuideStep(Act.LONG, say = "Garde le doigt appuyé sur le message."), tap("Supprimer"), end("Le message est supprimé.")))
            phone.at(3000) { phone.touch("Bonjour", long = true) }
            val r = GuideRunner("supprimer un message", phone, ai, acts = true).run(ai.first("supprimer un message"))
            assertEquals("$signals ${phone.cards}", GuideRunner.End.DONE, r.end)
            assertEquals(1, ai.asked.size)
            assertEquals("ce trajet peut resservir", listOf(Act.LONG, Act.TAP, Act.END), r.steps.map { it.act })
            assertTrue("rien n'est entouré tant que le choix est à l'utilisateur", phone.rings.first().second.text.contains("Supprimer"))
        }
    }

    /** Un bouton sans nom ne se retrouverait pas la fois suivante : le trajet n'est pas retenu. */
    @Test
    fun aButtonWithoutANameIsNotRemembered() {
        val page = Page(WHATSAPP, "#Marie", "Joindre")
        val menu = Page(WHATSAPP, "Document", "Galerie")
        val phone = Phone(page)
        phone.link(page, "Joindre", menu)
        val icon = page.screen().spots[1].copy(label = "")
        page.labels = listOf("#Marie", "Joindre")
        val nameless = object : GuideDevice by phone {
            override fun screen() = phone.screen().let { s -> GuideScreen(s.pkg, s.spots.map { if (it.label == "Joindre") it.copy(label = "") else it }, s.width, s.height) }
        }
        val ai = Ai(phone, listOf(GuideStep(Act.TAP, spot = icon, say = "Touche le trombone."), end("Choisis.")))
        val r = GuideRunner("joindre", nameless, ai, acts = true).run(ai.first("joindre"))
        assertEquals("${phone.cards}", GuideRunner.End.DONE, r.end)
        assertTrue(r.steps.isEmpty())
    }

    // ------------------------------------------------------------------ le but : ne plus attendre

    @Test
    fun oneRequestThenEveryGestureFollowsAtOnce() {
        for (signals in listOf(Signals.CLICK, Signals.TOUCH)) {
            val (phone, steps) = photo(signals)
            phone.picks("Photo 2")
            val ai = Ai(phone, steps)
            val r = GuideRunner("envoyer une photo à Marie sur WhatsApp", phone, ai, acts = true, free = setOf(WHATSAPP)).run(ai.first(), "WhatsApp")
            assertEquals("$signals", GuideRunner.End.DONE, r.end)
            assertEquals("Ta photo est partie.", r.text)
            assertEquals("une seule demande à l'IA pour tout le trajet", 1, ai.asked.size)
            assertEquals(listOf("Marie", "Joindre", "Galerie", "Photo 2", "Envoyer"), phone.touches.map { it.second })
            assertEquals(5, phone.seen)
            // L'appli met 250 ms à changer d'écran : l'anneau suivant est là moins de 400 ms plus tard
            println("$signals : ${phone.delays()} ms entre le toucher et l'anneau suivant, ${phone.clock - 100_000} ms en tout")
            assertTrue("$signals : ${phone.delays()}", phone.delays().dropLast(1).filterIndexed { k, _ -> k != 2 }.all { it <= 70 + 250 + 400 })
            assertEquals("WhatsApp s'ouvre pendant que l'IA répond", listOf(WHATSAPP), phone.opened)
        }
    }

    @Test
    fun theFirstRingDoesNotWaitForTheWholeAnswer() {
        val (phone, steps) = photo(Signals.CLICK)
        phone.picks("Photo 2")
        val ai = Ai(phone, steps, first = 900, each = 700) // une IA lente : plus de cinq secondes pour tout écrire
        val t0 = phone.clock
        GuideRunner("envoyer une photo", phone, ai, acts = true, free = setOf(WHATSAPP)).run(ai.first(), "WhatsApp")
        val first = phone.rings.first()
        assertTrue("premier anneau après ${first.first - t0} ms", first.first - t0 <= 900 + 700 + 200)
        assertEquals("tout n'est pas encore connu", "Étape 1", phone.cards.first { it.second.text == "Touche Marie." }.second.counter)
        assertTrue(phone.cards.map { it.second.counter }.contains("5 sur 5"))
    }

    @Test
    fun aPhoneThatReportsNoTouchStillMovesOn() {
        val list = Page(SETTINGS, "Wi-Fi", "Bluetooth", "Affichage")
        val display = Page(SETTINGS, "#Affichage", "Luminosité", "Thème sombre")
        val phone = Phone(list, Signals.NOTHING).apply { link(list, "Affichage", display) }
        val ai = Ai(phone, listOf(tap("Affichage"), tap("Thème sombre"), end("C'est là.")))
        val t0 = phone.clock
        val r = GuideRunner("activer le thème sombre", phone, ai, acts = true).run(ai.first())
        assertEquals("dernier geste jamais vu : Guidoigt attend, puis s'arrête", GuideRunner.End.IDLE, r.end)
        val second = phone.rings.first { it.second.text == "Touche « Thème sombre »." }.first
        assertTrue("${second - t0}", second - t0 < 5000)
    }

    @Test
    fun aCheckboxIsEnoughToKnow() {
        val page = Page(SETTINGS, "#Wi-Fi", "Wi-Fi activé").apply { checked["Wi-Fi activé"] = false }
        val phone = Phone(page, Signals.TOUCH)
        val ai = Ai(phone, listOf(tap("Wi-Fi activé"), end("Le Wi-Fi est activé.")))
        val r = GuideRunner("activer le Wi-Fi", phone, ai, acts = true).run(ai.first())
        assertEquals("Le Wi-Fi est activé.", r.text)
        assertTrue(phone.clock - phone.touches.single().first < 500)
    }

    // ------------------------------------------------------------------ parler dans le micro

    /** La barre du message de WhatsApp, puis ce qui la remplace : doigt posé sur le micro, ou enregistrement verrouillé. */
    private inner class Voice(signals: Signals = Signals.TOUCH) {
        private val top = arrayOf("Retour", "Appel vidéo", "Plus d'options", "#Tu viens ?")
        private val bar = listOf("Émoji", "Message", "Joindre", "Appareil photo", "Message vocal")
        private fun Page.barred() = apply { (bar + "Envoyer" + "Supprimer").forEach { l -> zones[l] = (if (l == "Envoyer") 4 else if (l == "Supprimer") 0 else bar.indexOf(l)).let { Zone(it * 200, 2100, it * 200 + 180, 2230) } }; zones["#0:01"] = Zone(210, 2130, 330, 2200) }
        val chat = Page(WHATSAPP, *top, "Émoji", "Joindre", "Appareil photo", "Message vocal", fields = listOf("Message")).barred()
        val held = Page(WHATSAPP, *top, "#0:01", "#Faites glisser pour annuler", "Message vocal").barred()
        val locked = Page(WHATSAPP, *top, "#0:01", "Supprimer", "Pause", "Envoyer").barred()
        val phone = Phone(chat, signals).apply { obeys = false }
        /** L'heure où l'on a commencé à parler, et celle où le message est parti. */
        var from = 0L
        var to = 0L
        /** Pose le doigt, parle, puis le lève. Entre les deux barres, l'écran se lit vide un instant. */
        fun holds(at: Long, ms: Long = 6000) {
            phone.at(at) { from = phone.clock; phone.marks.touch = phone.clock }
            phone.at(at + 50) { phone.page = Page(WHATSAPP); phone.marks.content = phone.clock }
            phone.at(at + 200) { phone.page = held; phone.marks.content = phone.clock }
            for (t in 1000 until ms step 1000) phone.at(at + t) { phone.marks.content = phone.clock }
            phone.at(at + ms) { to = phone.clock; phone.page = chat; phone.marks.content = phone.clock }
        }
        fun heard() = phone.voice.filter { it.first in from + 1..to && it.second.isNotEmpty() }
        fun run(vararg steps: GuideStep): Pair<GuideRunner.Result, Ai> {
            val ai = Ai(phone, steps.toList(), null)
            return GuideRunner("envoyer un message vocal", phone, ai, acts = true).run(ai.first("envoyer un message vocal")) to ai
        }
    }

    private fun long(say: String, vararg on: String) = GuideStep(Act.LONG, on.toList(), say = say)

    /** « Garde ton doigt appuyé sur le micro » : Guidoigt attend que l'on ait parlé, sans un mot qui serait enregistré. */
    @Test
    fun aVoiceMessageLastsUntilTheFingerIsLifted() {
        for (signals in listOf(Signals.CLICK, Signals.TOUCH)) for (last in listOf(null, tap("Envoyer", say = "Touche Envoyer."), long("Relâche pour envoyer."))) {
            val v = Voice(signals)
            v.holds(3000)
            val (r, ai) = v.run(*listOfNotNull(long("Garde ton doigt appuyé sur le micro pour enregistrer.", "Micro"), last, end("Ton message est parti.")).toTypedArray())
            val cards = v.phone.cards
            assertEquals("$cards", "Ton message est parti.", r.text)
            assertEquals("En bas à droite, garde ton doigt appuyé sur le micro pour enregistrer.", v.phone.spoken.first())
            assertEquals("rien n'est dit pendant l'enregistrement", emptyList<Pair<Long, String>>(), v.heard())
            assertTrue("Guidoigt s'est tu dès que le doigt s'est posé", v.phone.voice.any { it.second.isEmpty() && it.first - v.from < 200 })
            val talk = cards.first { it.second.text == GuideText.TALK }
            assertTrue("il l'a vu aussitôt : ${talk.first - v.from}", talk.first - v.from < 500)
            assertTrue("et a compris que c'était parti : ${v.phone.clock - v.to}", v.phone.clock - v.to < 1200)
            assertEquals("une seule demande à l'IA", 1, ai.asked.size)
            assertEquals("ce trajet peut resservir", listOf(Act.LONG, Act.END), r.steps.map { it.act })
        }
    }

    /** Les versions récentes enregistrent dès que l'on touche le micro : il reste à toucher Envoyer. */
    @Test
    fun aRecordingThatRunsByItselfIsSentByAButton() {
        for (first in listOf(long("Garde ton doigt appuyé sur le micro.", "Message vocal"), tap("Message vocal", say = "Touche le micro."))) {
            val v = Voice()
            v.phone.at(3000) { v.from = v.phone.clock; v.phone.marks.touch = v.phone.clock }
            v.phone.at(3200) { v.phone.page = v.locked; v.phone.marks.content = v.phone.clock }
            v.phone.at(9000) { v.phone.marks.touch = v.phone.clock }
            v.phone.at(9200) { v.to = v.phone.clock; v.phone.page = v.chat; v.phone.marks.content = v.phone.clock }
            val (r, ai) = v.run(first, tap("Envoyer", say = "Touche Envoyer."), end("Ton message est parti."))
            val card = v.phone.cards.first { it.second.text == GuideText.LOCKED }.second
            assertEquals("Envoyer est entouré", v.locked.zone("Envoyer"), card.zone)
            assertEquals("En bas à droite, touche Envoyer quand tu as fini de parler.", card.said)
            assertEquals(emptyList<Pair<Long, String>>(), v.heard())
            assertEquals("Ton message est parti.", r.text)
            assertEquals(1, ai.asked.size)
        }
    }

    /** Un appui trop court n'enregistre rien : Guidoigt le voit, et dit ce qui a manqué au lieu de croire que c'est fait. */
    @Test
    fun aTouchTooShortIsExplained() {
        for (first in listOf(long("Garde ton doigt appuyé sur le micro.", "Message vocal"), tap("Message vocal", say = "Touche le micro."))) {
            val v = Voice()
            v.phone.at(3000) { v.phone.marks.touch = v.phone.clock; v.phone.marks.content = v.phone.clock + 100 }
            v.holds(8000)
            val (r, _) = v.run(first, end("Ton message est parti."))
            val hint = v.phone.cards.first { it.second.text == GuideText.HOLD }
            assertTrue("${hint.first - 103_000}", hint.first - 103_000 in 900..2000)
            assertEquals("l'anneau reste sur le micro", v.chat.zone("Message vocal"), hint.second.zone)
            assertEquals("Ton message est parti.", r.text)
            assertTrue("pas avant d'avoir vraiment parlé", v.phone.clock > v.to)
        }
    }

    /** Certaines applis laissent la barre en place et ajoutent seulement un compteur. */
    @Test
    fun aRunningCounterIsEnoughToKnow() {
        val v = Voice()
        v.phone.at(3000) { v.from = v.phone.clock; v.phone.marks.touch = v.phone.clock }
        v.phone.at(3100) { v.chat.labels = v.chat.labels + "#0:01"; v.phone.marks.content = v.phone.clock }
        v.phone.at(8000) { v.to = v.phone.clock; v.chat.labels = v.chat.labels - "#0:01"; v.phone.marks.content = v.phone.clock }
        val shown = object : GuideDevice by v.phone { override fun screen() = v.phone.screen().let { s -> GuideScreen(s.pkg, s.spots.map { if (it.label == "#0:01") it.copy(label = "0:01") else it }, s.width, s.height) } }
        val ai = Ai(v.phone, listOf(long("Garde le micro appuyé.", "Micro"), end("Parti.")))
        assertEquals("Parti.", GuideRunner("un vocal", shown, ai, acts = true).run(ai.first()).text)
        assertTrue(v.phone.clock > v.to && v.heard().isEmpty() && v.phone.cards.any { it.second.text == GuideText.TALK })
    }

    // ------------------------------------------------------------------ les demandes courantes, connues d'avance

    /** WhatsApp, sa liste et ses discussions : ce que Guidoigt sait montrer sans IA ([GuideLibrary]). */
    private inner class Chats(signals: Signals = Signals.TOUCH, home: Boolean = true) {
        private val bar = listOf("Émoji", "Message", "Joindre", "Appareil photo", "Message vocal")
        private fun Page.barred() = apply {
            bar.forEachIndexed { k, l -> zones[l] = Zone(k * 200, 2100, k * 200 + 180, 2230) }
            zones["Envoyer"] = zones.getValue("Message vocal"); zones["#0:01"] = Zone(210, 2130, 330, 2200)
            listOf("Appel vidéo", "Appel vocal", "Plus d'options").forEachIndexed { k, l -> zones[l] = Zone(600 + k * 150, 120, 740 + k * 150, 260) }
        }
        private fun chat(name: String) = Page(WHATSAPP, "#$name", "Appel vidéo", "Appel vocal", "Plus d'options", "#Tu viens ?", "Émoji", "Joindre", "Appareil photo", "Message vocal", fields = listOf("Message")).barred()
        /** Paul vient d'envoyer un message vocal : sa ligne en parle. */
        val list = Page(WHATSAPP, "#WhatsApp", "Plus d'options", "Paul – Message vocal – 12:30", "Marie Dupont – Tu viens ? – 11:02", "Famille – Marie : ok – Hier", "Nouvelle discussion")
            .apply { zones["Plus d'options"] = Zone(900, 120, 1040, 260); zones["Nouvelle discussion"] = Zone(850, 2000, 1040, 2190) }
        val paul = chat("Paul")
        val marie = chat("Marie Dupont")
        val held = Page(WHATSAPP, "#Marie Dupont", "Appel vidéo", "Appel vocal", "Plus d'options", "#Tu viens ?", "#0:01", "#Faites glisser pour annuler", "Message vocal").barred()
        val phone = Phone(if (home) Page(HOME, "WhatsApp", "Chrome", "Photos") else list, signals).apply { obeys = false; fronts[WHATSAPP] = list }
        val ai = Ai(phone, null)
        var ended = 0L

        init { phone.link(list, "Paul – Message vocal – 12:30", paul); phone.link(list, "Marie Dupont – Tu viens ? – 11:02", marie) }

        /** Dès que cette consigne est affichée, l'utilisateur fait [what], au bout d'une seconde. */
        fun on(text: String, what: () -> Unit) {
            fun watch() { phone.at(50) { if (phone.cards.lastOrNull()?.second?.text == text) phone.at(1000) { what() } else watch() } }
            watch()
        }
        fun speaks(on: Page = marie) {
            phone.marks.touch = phone.clock
            phone.at(200) { phone.page = held; phone.marks.content = phone.clock }
            phone.at(5000) { phone.page = on; phone.marks.content = phone.clock }
        }
        fun run(goal: String): GuideRunner.Result {
            val route = GuideLibrary.find(goal, listOf(InstalledApp("WhatsApp", WHATSAPP)), phone.page.pkg)!!.steps
            return GuideRunner(goal, phone, ai, acts = true).run(Route(route, closed = true)).also { ended = phone.clock }
        }
        fun texts() = phone.cards.map { it.second.text }.distinct()
        fun at(text: String) = phone.cards.first { it.second.text == text }.first - 100_000
    }

    private val mic = "Garde le doigt appuyé sur le micro et parle."

    /** L'exemple de Florian. Aucune IA n'est interrogée : la première consigne vient avec l'appli. */
    @Test
    fun aVoiceMessageNeedsNoAi() {
        for (signals in listOf(Signals.CLICK, Signals.TOUCH)) {
            val c = Chats(signals)
            c.on("Touche la discussion de ton choix.") { c.phone.touch("Marie Dupont – Tu viens ? – 11:02") }
            c.on(mic) { c.speaks() }
            val r = c.run("envoyer un message vocal sur WhatsApp")
            assertEquals("Ton message vocal est parti.", r.text)
            assertEquals("sans IA", 0, c.ai.asked.size)
            assertEquals(listOf("J'ouvre WhatsApp.", "Touche la discussion de ton choix.", mic, GuideText.TALK), c.texts())
            assertTrue("l'appli met 400 ms à s'ouvrir, la consigne suit : ${c.at("Touche la discussion de ton choix.")}", c.at("Touche la discussion de ton choix.") < 1100)
            assertTrue("jamais autour d'une ligne de la liste", c.phone.rings.all { it.second.zone == c.marie.zone("Message vocal") })
            val opened = c.phone.touches.single().first + 320
            assertTrue("le micro est entouré dès que la discussion est ouverte", c.phone.rings.first().first - opened < 300)
            assertEquals("1 sur 2", c.phone.cards.first { it.second.text.startsWith("Touche la") }.second.counter)
        }
    }

    @Test
    fun theRightConversationMayAlreadyBeOpen() {
        for (goal in listOf("envoyer un message vocal à Marie sur WhatsApp", "envoyer un message vocal sur WhatsApp")) {
            val c = Chats(home = false)
            c.phone.page = c.marie
            c.on(mic) { c.speaks() }
            assertEquals("Ton message vocal est parti.", c.run(goal).text)
            assertEquals("directement le micro", mic, c.texts().first())
            assertTrue("${c.at(mic)}", c.at(mic) < 300)
            assertEquals("un seul geste : pas de compteur", "", c.phone.cards.first().second.counter)
        }
    }

    /** Un message vocal pour Marie ne doit pas partir chez Paul, dont la discussion est restée ouverte. */
    @Test
    fun anotherConversationIsLeftFirst() {
        val c = Chats()
        c.phone.fronts[WHATSAPP] = c.paul
        c.on(GuideText.GO_BACK) { c.phone.marks.touch = c.phone.clock; c.phone.at(200) { c.phone.go(c.list) } }
        c.on("Touche la discussion avec Marie.") { c.phone.touch("Marie Dupont – Tu viens ? – 11:02") }
        c.on(mic) { c.speaks() }
        val r = c.run("envoyer un message vocal à Marie sur WhatsApp")
        assertEquals("Ton message vocal est parti.", r.text)
        assertEquals(listOf("J'ouvre WhatsApp.", GuideText.GO_BACK, "Touche la discussion avec Marie.", mic, GuideText.TALK), c.texts())
        val row = c.phone.rings.first().second
        assertEquals("la ligne de Marie est entourée, pas celle du groupe où elle a écrit", c.list.zone("Marie Dupont – Tu viens ? – 11:02"), row.zone)
        assertTrue("le micro de Paul n'est jamais montré", c.phone.rings.filter { it.second.text == mic }.all { it.first > c.phone.touches.last().first })
        assertEquals(0, c.ai.asked.size)
    }

    /** L'utilisateur s'est trompé de discussion et revient à la liste : Guidoigt redemande laquelle, sans chercher plus loin. */
    @Test
    fun backToTheListGuidoigtAsksAgain() {
        val c = Chats()
        c.on("Touche la discussion de ton choix.") {
            c.phone.touch("Paul – Message vocal – 12:30")
            c.phone.at(2500) { c.phone.marks.touch = c.phone.clock; c.phone.go(c.list) }
            c.phone.at(6000) { c.phone.touch("Marie Dupont – Tu viens ? – 11:02") }
            c.phone.at(9000) { c.speaks() }
        }
        assertEquals("Ton message vocal est parti.", c.run("envoyer un message vocal sur WhatsApp").text)
        val asks = c.phone.cards.map { it.second.text }
        assertEquals("$asks", listOf("Touche la discussion de ton choix.", mic, "Touche la discussion de ton choix.", mic, GuideText.TALK), asks.drop(1).fold(listOf<String>()) { l, t -> if (l.lastOrNull() == t) l else l + t })
        assertEquals(0, c.ai.asked.size)
    }

    /** WhatsApp demande parfois de confirmer un appel, parfois non : dans les deux cas, Guidoigt suit. */
    @Test
    fun aConfirmationMayOrMayNotAppear() {
        for (signals in listOf(Signals.CLICK, Signals.TOUCH)) for (asks in listOf(true, false)) {
            val c = Chats(signals, home = false)
            c.phone.page = c.marie
            val calling = Page(WHATSAPP, "#Marie Dupont", "#Appel en cours", "Haut-parleur", "Raccrocher")
            val question = Page(WHATSAPP, "#Démarrer un appel vocal ?", "Annuler", "Appeler")
            c.phone.link(c.marie, "Appel vocal", if (asks) question else calling)
            c.phone.link(question, "Appeler", calling)
            c.on("Touche le téléphone, l'appel part.") { c.phone.touch("Appel vocal") }
            c.on("Confirme, l'appel part.") { c.phone.touch("Appeler") }
            val r = c.run("appeler Marie sur WhatsApp")
            assertEquals("Ça sonne.", r.text)
            assertEquals("$signals $asks", if (asks) listOf("Appel vocal", "Appeler") else listOf("Appel vocal"), c.phone.touches.map { it.second })
            assertEquals("$signals $asks ${c.phone.rings}", listOf(c.marie.zone("Appel vocal")) + if (asks) listOf(question.zone("Appeler")) else emptyList(), c.phone.rings.map { it.second.zone }.distinct())
            if (!asks) assertTrue("il n'attend pas une question qui ne vient pas : ${c.ended - c.phone.touches.last().first}", c.ended - c.phone.touches.last().first < 2000)
            assertEquals(0, c.ai.asked.size)
        }
    }

    /** Les réglages partent de la liste : une discussion ouverte a aussi trois points, mais pas le même menu. */
    @Test
    fun theListIsReachedFirst() {
        for (inside in listOf(true, false)) {
            val c = Chats(home = false)
            if (inside) c.phone.page = c.paul
            val menu = Page(WHATSAPP, "Nouveau groupe", "Appareils connectés", "Paramètres")
            val devices = Page(WHATSAPP, "#Appareils connectés", "Connecter un appareil", "#Vos messages personnels sont chiffrés")
            c.phone.link(c.list, "Plus d'options", menu); c.phone.link(menu, "Appareils connectés", devices); c.phone.link(devices, "Connecter un appareil", Page(WHATSAPP, "#Scanner le code QR", "Retour", "Aide"))
            c.on(GuideText.GO_BACK) { c.phone.marks.touch = c.phone.clock; c.phone.at(200) { c.phone.go(c.list) } }
            c.phone.obeys = true
            val r = c.run("utiliser WhatsApp sur mon ordinateur")
            assertEquals("Sur l'ordinateur, ouvre web.whatsapp.com, puis vise le carré affiché.", r.text)
            assertEquals(listOfNotNull(GuideText.GO_BACK.takeIf { inside }, "Touche les trois points.", "Touche Appareils connectés.", "Touche Connecter un appareil."), c.texts())
            assertEquals("le menu de la liste, jamais celui de Paul", c.list.zone("Plus d'options"), c.phone.rings.first().second.zone)
            assertEquals(0, c.ai.asked.size)
        }
    }

    /** Le bouton n'a pas le nom prévu sur ce téléphone : l'IA regarde l'écran et donne la suite, comme avant. */
    @Test
    fun theAiTakesOverWhenAButtonIsMissing() {
        val c = Chats(home = false)
        c.phone.page = c.marie
        c.marie.labels = c.marie.labels.map { if (it == "Joindre") "Ajouter du contenu" else it }
        c.marie.zones["Ajouter du contenu"] = c.marie.zones.getValue("Joindre")
        val menu = Page(WHATSAPP, "Document", "Galerie", "Contact")
        c.phone.link(c.marie, "Ajouter du contenu", menu)
        c.phone.obeys = true
        val ai = Ai(c.phone, listOf(tap("Ajouter du contenu", say = "Touche le plus."), end("Choisis ton document.")))
        val route = GuideLibrary.find("envoyer un document sur WhatsApp", listOf(InstalledApp("WhatsApp", WHATSAPP)))!!.steps
        val r = GuideRunner("envoyer un document sur WhatsApp", c.phone, ai, acts = true).run(Route(route, closed = true))
        assertEquals("Choisis ton document.", r.text)
        assertEquals(1, ai.asked.size)
        assertTrue(ai.asked.single().missing.contains("Joindre"))
        assertEquals("ce qui a été sauté n'est pas un geste fait", listOf("Ouvre WhatsApp."), ai.asked.single().done)
        assertEquals("corrigé, ce trajet peut resservir, même depuis la liste", listOf(Act.OPEN, Act.PICK, Act.TAP, Act.END), r.steps.map { it.act })
        assertEquals(Skip.IN_CHAT, r.steps[1].skip)
    }

    // ------------------------------------------------------------------ quand l'écran n'est pas celui prévu

    @Test
    fun anUnexpectedScreenIsShownToTheAiOnce() {
        val list = Page(SETTINGS, "Connexions", "Écran et luminosité")
        val display = Page(SETTINGS, "#Écran et luminosité", "Mode nuit")
        val phone = Phone(list).apply { link(list, "Écran et luminosité", display) }
        val ai = Ai(phone, listOf(tap("Thème"), tap("Sombre"), end("Fini.")), listOf(tap("Écran et luminosité", say = "Touche Écran et luminosité."), tap("Mode nuit"), end("Le mode nuit est là.")))
        val r = GuideRunner("activer le thème sombre", phone, ai, acts = true).run(ai.first())
        assertEquals("Le mode nuit est là.", r.text)
        assertEquals(2, ai.asked.size)
        assertEquals("« Thème » n'est pas sur cet écran", ai.asked[1].missing)
        assertEquals(listOf("Connexions", "Écran et luminosité"), ai.asked[1].screen!!.spots.map { it.label })
        assertEquals(listOf("Écran et luminosité", "Mode nuit"), phone.touches.map { it.second })
        assertEquals("le trajet retenu est celui qui a marché", listOf(Act.TAP, Act.TAP, Act.END), r.steps.map { it.act })
    }

    @Test
    fun thePlaceMayAppearWhileTheAiIsStillLooking() {
        val page = Page(SETTINGS, "Chargement", "Annuler")
        val phone = Phone(page)
        phone.at(2600) { page.labels = listOf("Wi-Fi", "Bluetooth"); phone.marks.content = phone.clock }
        val ai = Ai(phone, listOf(tap("Bluetooth"), end("Fini.")), listOf(tap("Annuler"), end("Autre chose.")), first = 1000)
        val r = GuideRunner("activer le Bluetooth", phone, ai, acts = true).run(ai.first())
        assertEquals("Fini.", r.text)
        assertEquals("la réponse n'est plus attendue", 1, ai.dropped.size)
        assertEquals(listOf("Bluetooth"), phone.touches.map { it.second })
    }

    @Test
    fun aPrivateScreenIsNeverSent() {
        val login = Page("com.banque", "Identifiant oublié", "Aide")
        val home = Page("com.banque", "Mes comptes", "Virement")
        val phone = Phone(login)
        phone.at(9000) { phone.go(home) }
        val ai = Ai(phone, listOf(tap("Virement"), end("Tu y es.")), listOf(tap("Aide")))
        ai.hides = { "Identifiant oublié" in it.spots.map { s -> s.label } }
        val r = GuideRunner("faire un virement", phone, ai, acts = true).run(ai.first())
        assertEquals(1, ai.asked.size)
        assertTrue(phone.cards.any { it.second.text == GuideText.PRIVATE })
        assertEquals("Guidoigt reprend dès que la suite est là", "Tu y es.", r.text)
        assertEquals("rien n'est retenu", emptyList<GuideStep>(), r.steps)
    }

    @Test
    fun withoutHelpTheUserLooksAndGuidoigtResumes() {
        val list = Page(SETTINGS, "Connexions", "Applications")
        val page = Page(SETTINGS, "Notifications")
        val phone = Phone(list)
        phone.at(8000) { phone.touch("Applications"); phone.go(page) }
        val ai = Ai(phone, listOf(tap("Notifications"), end("C'est ici.")), null)
        val r = GuideRunner("régler les notifications", phone, ai, acts = true).run(ai.first())
        assertTrue(phone.cards.any { it.second.text == "Je ne vois pas « Notifications » ici. Cherche-le : je reprends dès qu'il est à l'écran." })
        assertEquals("pas de demande en boucle", 2, ai.asked.size)
        assertEquals("C'est ici.", r.text)
    }

    @Test
    fun gesturesNoLongerNeededAreSkipped() {
        val page = Page(SETTINGS, "Bluetooth", "Nom de l'appareil")
        val phone = Phone(page)
        val ai = Ai(phone, listOf(tap("Connexions"), tap("Bluetooth"), end("Voilà.")))
        assertEquals("Voilà.", GuideRunner("ouvrir le Bluetooth", phone, ai, acts = true).run(ai.first()).text)
        assertEquals("pas besoin de l'IA pour cela", 1, ai.asked.size)
    }

    @Test
    fun neverStraightToAButtonThatSends() {
        val chat = Page(WHATSAPP, "Envoyer", "Appareil photo")
        val phone = Phone(chat).apply { obeys = false }
        val ai = Ai(phone, listOf(tap("Joindre"), tap("Envoyer"), end("Parti.")), null)
        GuideRunner("envoyer une photo", phone, ai, acts = true).run(ai.first())
        assertFalse("Guidoigt n'entoure pas Envoyer à la place du trombone", phone.rings.any { it.second.zone == chat.zone("Envoyer") })
    }

    @Test
    fun aWrongTouchIsCaughtAndShownAgain() {
        val list = Page(SETTINGS, "Wi-Fi", "Bluetooth", "Affichage")
        val wifi = Page(SETTINGS, "#Wi-Fi", "Réseaux enregistrés")
        val display = Page(SETTINGS, "#Affichage", "Thème sombre")
        val phone = Phone(list, Signals.TOUCH).apply { link(list, "Wi-Fi", wifi); link(list, "Affichage", display); obeys = false }
        phone.at(2500) { phone.touch("Wi-Fi") }              // à côté
        phone.at(3500) { phone.marks.touch = phone.clock; phone.go(list); phone.obeys = true } // il revient en arrière
        val ai = Ai(phone, listOf(tap("Affichage"), tap("Thème sombre"), end("C'est là.")))
        val r = GuideRunner("activer le thème sombre", phone, ai, acts = true).run(ai.first())
        assertEquals("C'est là.", r.text)
        assertEquals(listOf("Wi-Fi", "Affichage", "Thème sombre"), phone.touches.map { it.second })
    }

    @Test
    fun androidAsksForAPermission() {
        val app = Page(WHATSAPP, "Appareil photo", "Discussions")
        val ask = Page("com.android.permissioncontroller", "Autoriser", "Refuser")
        val camera = Page(WHATSAPP, "Prendre la photo", "Flash")
        val phone = Phone(app).apply { link(app, "Appareil photo", ask); link(ask, "Autoriser", camera) }
        phone.at(4500) { phone.touch("Autoriser") }
        val ai = Ai(phone, listOf(tap("Appareil photo"), tap("Prendre la photo"), end("Souris.")), null)
        val r = GuideRunner("prendre une photo", phone, ai, acts = true).run(ai.first())
        assertTrue(phone.cards.any { it.second.text == GuideText.YOUR_CHOICE && it.second.zone == null })
        assertEquals("Souris.", r.text)
        assertEquals(1, ai.asked.size)
    }

    @Test
    fun backOnTheHomeScreenGuidoigtOffersInsteadOfForcing() {
        val chats = Page(WHATSAPP, "Paul", "Paramètres")
        val settings = Page(WHATSAPP, "Confidentialité", "Compte")
        val home = Page(HOME, "WhatsApp", "Chrome")
        val phone = Phone(chats).apply { link(chats, "Paramètres", settings); fronts[WHATSAPP] = settings }
        phone.link(chats, "Paramètres", home)
        val ai = Ai(phone, listOf(tap("Paramètres"), tap("Confidentialité"), end("C'est là.")), null)
        val runner = GuideRunner("voir la confidentialité", phone, ai, acts = true)
        phone.at(6000) { runner.press() }
        val r = runner.run(ai.first())
        assertEquals("Ouvrir WhatsApp", phone.cards.first { it.second.text == "Pour continuer, reviens dans WhatsApp." }.second.button)
        assertEquals(listOf(WHATSAPP), phone.opened)
        assertEquals("C'est là.", r.text)
        assertEquals(1, ai.asked.size)
    }

    // ------------------------------------------------------------------ écrire, choisir, défiler

    @Test
    fun danielWritesAKnownTextOnlyWhenHeMay() {
        fun page() = Page(SETTINGS, "Annuler", fields = listOf("Rechercher"))
        val steps = listOf(GuideStep(Act.TYPE, listOf("Rechercher"), text = "batterie", say = "Écris batterie."), end("Voilà."))
        val his = Phone(page())
        val ai = Ai(his, steps)
        assertEquals("Voilà.", GuideRunner("chercher la batterie", his, ai, acts = true).run(ai.first()).text)
        assertEquals("batterie", his.page.typed["Rechercher"])

        val mine = Phone(page())
        val ai2 = Ai(mine, steps)
        mine.at(4000) { mine.page.typed["Rechercher"] = "bat"; mine.marks.text = mine.clock }
        mine.at(4600) { mine.page.typed["Rechercher"] = "batterie"; mine.marks.text = mine.clock }
        assertEquals("Voilà.", GuideRunner("chercher la batterie", mine, ai2, acts = false).run(ai2.first()).text)
        assertTrue("fini peu après le dernier caractère", mine.clock - 104_600 in 500..1100)
        assertEquals("Écris batterie.", mine.rings.first().second.text)
    }

    @Test
    fun aSearchBehindAnIconIsOpenedFirst() {
        val list = Page(SETTINGS, "Rechercher", "Wi-Fi")
        val search = Page(SETTINGS, "Effacer", fields = listOf("Rechercher un réglage"))
        val phone = Phone(list).apply { link(list, "Rechercher", search) }
        val ai = Ai(phone, listOf(GuideStep(Act.TYPE, listOf("Rechercher", "Rechercher un réglage"), text = "nfc"), end("Fini.")))
        assertEquals("Fini.", GuideRunner("trouver le NFC", phone, ai, acts = true).run(ai.first()).text)
        assertTrue(phone.rings.any { it.second.text == "Touche « Rechercher »." })
        assertEquals("nfc", search.typed["Rechercher un réglage"])
        assertEquals(1, ai.asked.size)
    }

    @Test
    fun writingThenSendingWithoutWaitingForGuidoigt() {
        val chat = Page(WHATSAPP, "Joindre", "Envoyer", fields = listOf("Message"))
        val sent = Page(WHATSAPP, "Joindre", "Micro", "#Envoyé", "#19:02", fields = listOf("Message"))
        val phone = Phone(chat).apply { link(chat, "Envoyer", sent) }
        phone.at(4000) { chat.typed["Message"] = "Coucou"; phone.marks.text = phone.clock }
        phone.at(4500) { phone.touch("Envoyer") }
        val ai = Ai(phone, listOf(GuideStep(Act.TYPE, listOf("Message"), say = "Écris ton message."), tap("Envoyer", say = "Touche Envoyer, il part."), end("C'est envoyé.")))
        val r = GuideRunner("écrire à Paul", phone, ai, acts = false).run(ai.first())
        assertEquals("C'est envoyé.", r.text)
        assertTrue("${phone.clock}", phone.clock - 104_500 < 700)
    }

    @Test
    fun scrollingStopsAsSoonAsTheNameIsVisible() {
        val page = Page(SETTINGS, "Wi-Fi", "Bluetooth", "Affichage")
        val phone = Phone(page).apply { link(page, "Confidentialité", Page(SETTINGS, "#Autorisations")) }
        phone.at(2500) { phone.scroll(listOf("Affichage", "Son", "Batterie")) }
        phone.at(4000) { phone.scroll(listOf("Batterie", "Confidentialité", "Google")) }
        val ai = Ai(phone, listOf(GuideStep(Act.SCROLL, listOf("Confidentialité"), dir = "bas"), tap("Confidentialité"), end("Voilà.")))
        val r = GuideRunner("voir la confidentialité", phone, ai, acts = true).run(ai.first())
        assertEquals("Voilà.", r.text)
        assertEquals("Fais défiler vers le bas jusqu'à « Confidentialité ».", phone.cards.first { it.second.text != GuideText.SEARCHING }.second.text)
        assertTrue(phone.cards.any { it.second.text == GuideText.MORE })
        val ring = phone.rings.first { it.second.text == "Touche « Confidentialité »." }.first
        assertTrue("${ring - 104_000}", ring - 104_000 < 600)
    }

    @Test
    fun somethingFurtherDownThePageNeedsNoAi() {
        val page = Page(SETTINGS, "Wi-Fi", "Bluetooth").apply { hidden = listOf("Accessibilité") }
        val phone = Phone(page).apply { link(page, "Accessibilité", Page(SETTINGS, "#TalkBack")) }
        phone.at(5000) { page.hidden = emptyList(); phone.scroll(listOf("Accessibilité", "Google")) }
        val ai = Ai(phone, listOf(tap("Accessibilité"), end("Voilà.")), null)
        assertEquals("Voilà.", GuideRunner("ouvrir l'accessibilité", phone, ai, acts = true).run(ai.first()).text)
        assertTrue(phone.cards.any { it.second.text == "Fais défiler vers le bas, jusqu'à « Accessibilité »." })
        assertEquals(1, ai.asked.size)
    }

    @Test
    fun scrollingAwayFromTheRingIsNotATouch() {
        val page = Page(SETTINGS, "#Paramètres", "Wi-Fi", "Bluetooth", "Affichage", "Son")
        val phone = Phone(page).apply { obeys = false; link(page, "Wi-Fi", Page(SETTINGS, "#Réseaux")) }
        phone.at(2500) { phone.scroll(listOf("#Paramètres", "Affichage", "Son", "Batterie", "Google")) }
        phone.at(4000) { phone.scroll(listOf("#Paramètres", "Wi-Fi", "Bluetooth", "Affichage", "Son")) }
        phone.at(5500) { phone.touch("Wi-Fi") }
        val ai = Ai(phone, listOf(tap("Wi-Fi"), end("Voilà.")), null)
        val r = GuideRunner("régler le Wi-Fi", phone, ai, acts = true).run(ai.first())
        assertEquals("Voilà.", r.text)
        assertTrue("pas avant le vrai toucher", phone.clock > 105_500)
    }

    // ------------------------------------------------------------------ l'utilisateur décide

    @Test
    fun nextRepeatAndStop() {
        val page = Page(SETTINGS, "Wi-Fi", "Bluetooth")
        val phone = Phone(page).apply { obeys = false }
        val ai = Ai(phone, listOf(tap("Wi-Fi", say = "Touche Wi-Fi."), tap("Bluetooth", say = "Touche Bluetooth."), end("Tout est réglé.")))
        val runner = GuideRunner("tout régler", phone, ai, acts = true)
        phone.at(3000) { runner.repeat() }
        phone.at(5000) { runner.next() }
        phone.at(7000) { runner.next() }
        val r = runner.run(ai.first())
        assertEquals(listOf("En haut de l'écran, touche Wi-Fi.", "En haut de l'écran, touche Wi-Fi.", "En haut de l'écran, touche Bluetooth."), phone.spoken)
        assertEquals("Guidoigt n'a rien vu : il ne prétend pas que c'est fait", GuideText.OVER, r.text)
        assertEquals(emptyList<GuideStep>(), r.steps)

        val other = Phone(page).apply { obeys = false }
        val ai2 = Ai(other, listOf(tap("Wi-Fi"), end("Fini.")))
        val second = GuideRunner("tout régler", other, ai2, acts = true)
        other.at(3000) { second.stop() }
        assertEquals(GuideRunner.End.STOPPED, second.run(ai2.first()).end)
        assertTrue(other.clock <= 103_050)
    }

    @Test
    fun nobodyTouchesAnything() {
        val phone = Phone(Page(SETTINGS, "Wi-Fi", "Bluetooth")).apply { obeys = false }
        val ai = Ai(phone, listOf(tap("Wi-Fi", say = "Touche Wi-Fi."), end("Fini.")))
        val r = GuideRunner("régler le Wi-Fi", phone, ai, acts = true).run(ai.first())
        assertEquals(GuideRunner.End.IDLE, r.end)
        assertEquals("dit, puis répété une seule fois", listOf("En haut de l'écran, touche Wi-Fi.", "En haut de l'écran, touche Wi-Fi."), phone.spoken)
        assertTrue(phone.clock - 100_000 in 90_000..130_000)
    }

    @Test
    fun inThePlayEditionTheUserOpensTheAppTheAiChose() {
        val home = Page(HOME, "WhatsApp")
        val chats = Page(WHATSAPP, "Paul")
        val phone = Phone(home).apply { fronts[WHATSAPP] = chats }
        val ai = Ai(phone, listOf(GuideStep(Act.OPEN, app = "WhatsApp"), tap("Paul"), end("Voilà.")))
        val runner = GuideRunner("écrire à Paul", phone, ai, acts = false)
        phone.at(5000) { assertEquals(emptyList<String>(), phone.opened); assertEquals("Ouvrir WhatsApp", phone.cards.last().second.button); runner.press() }
        assertEquals("Voilà.", runner.run(ai.first()).text)
        assertEquals(listOf(WHATSAPP), phone.opened)
    }

    @Test
    fun anAppThatIsNotInstalled() {
        val phone = Phone(Page(HOME, "Chrome"))
        val ai = Ai(phone, listOf(GuideStep(Act.OPEN, app = "Signal"), tap("Paul")), listOf(end("Signal n'est pas installé.")))
        val r = GuideRunner("écrire sur Signal", phone, ai, acts = true).run(ai.first())
        assertEquals("Signal n'est pas installé.", r.text)
        assertEquals("l'application « Signal » n'est pas installée", ai.asked[1].missing)
    }

    // ------------------------------------------------------------------ réponses courtes, coupures

    @Test
    fun aSimpleAnswerAndAFailure() {
        val phone = Phone(Page(HOME, "Chrome"))
        val ai = Ai(phone, listOf(end("Il n'y a rien à toucher : c'est automatique.")), null)
        val answer = GuideRunner("les mises à jour", phone, ai, acts = true).run(ai.first())
        assertEquals(GuideRunner.End.ANSWER, answer.end)
        assertEquals("Il n'y a rien à toucher : c'est automatique.", answer.text)
        val failed = GuideRunner("les mises à jour", phone, ai, acts = true).run(ai.first())
        assertEquals(GuideRunner.End.FAILED, failed.end)
        assertEquals("pas de connexion internet", failed.text)
    }

    @Test
    fun anAnswerCutShortIsContinued() {
        val list = Page(SETTINGS, "Affichage", "Son")
        val display = Page(SETTINGS, "#Affichage", "Thème sombre")
        val phone = Phone(list).apply { link(list, "Affichage", display) }
        val ai = Ai(phone, listOf(tap("Affichage")), listOf(tap("Thème sombre"), end("C'est activé.")))
        val r = GuideRunner("activer le thème sombre", phone, ai, acts = true).run(ai.first())
        assertEquals("C'est activé.", r.text)
        assertEquals(listOf("Touche « Affichage »."), ai.asked[1].done)
        assertEquals(listOf("Affichage", "Thème sombre"), phone.touches.map { it.second })
    }

    @Test
    fun whatIsKeptUsesTheNamesReadOnThisPhone() {
        val (phone, steps) = photo(Signals.CLICK)
        phone.picks("Photo 2")
        val ai = Ai(phone, steps)
        val kept = GuideRunner("envoyer une photo à Marie", phone, ai, acts = true, free = setOf(WHATSAPP)).run(ai.first(), "WhatsApp").steps
        assertEquals(listOf(Act.OPEN, Act.TAP, Act.TAP, Act.TAP, Act.PICK, Act.TAP, Act.END), kept.map { it.act })
        assertEquals("le vrai nom d'abord", listOf("Joindre", "Pièce jointe"), kept[2].on)
        assertNull("la photo choisie n'est pas retenue", kept[4].on.firstOrNull())
    }
}
