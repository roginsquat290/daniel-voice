package com.pasapasdev.guidage

/**
 * La recherche est lancée : dans les résultats, l'anneau entoure le bon site, et jamais une publicité ; à l'arrivée, Guidâge dit quel site
 * est ouvert, ou qu'il ne peut pas le vérifier. Chaque page est différente : [Look.advice] regarde seulement ce qui est affiché. Rien de la
 * page n'est gardé ni envoyé à l'IA. Logique pure (WebCoachTest).
 */
internal object WebCoach {

    /** Où la personne en est. [there] : la recherche est finie, il ne reste qu'à fermer la fenêtre des cookies. */
    enum class Move(val there: Boolean = false) {
        WAIT, CLOSE, RESULT, SCROLL, CHOOSE, MISSING, AWAY, OTHER, FAKE,
        THERE(there = true), ELSEWHERE(there = true), UNSURE(there = true), APP(there = true)
    }

    class Advice(val move: Move, val text: String, val zone: Zone? = null, val button: String = "", val finger: String = "")

    /** La barre d'adresse des navigateurs courants, sous le nom qu'ils lui donnent. */
    private val BAR = Regex("url_bar|location_bar_edit_text|search_box_text|mozac_browser_toolbar_(?:edit_)?url_view|url_field|url_edit_text|omnibar\\w*|address_?bar\\w*|url_text|url")
    /** La page ne peut pas se faire passer pour la barre : ce qu'elle contient est marqué [Spot.web]. */
    fun isBar(spot: Spot): Boolean = !spot.web && BAR.matches(spot.view.substringAfter('/').lowercase())

    /**
     * Les navigateurs dont la barre montre toujours l'adresse, et son nom exact. Ailleurs, le même endroit montre parfois le titre de la page, que le
     * site écrit lui-même : « www.impots.gouv.fr » en titre ne prouve rien. Guidâge n'y entoure et n'y confirme donc rien.
     */
    private val SURE = mapOf(
        "url_bar" to listOf("com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.microsoft.emmx", "com.brave.browser"),
        "location_bar_edit_text" to listOf("com.sec.android.app.sbrowser", "com.sec.android.app.sbrowser.beta"),
        "mozac_browser_toolbar_url_view" to listOf("org.mozilla.firefox", "org.mozilla.firefox_beta"),
        "omnibarTextInput" to listOf("com.duckduckgo.mobile.android")
    ).flatMap { (id, pkgs) -> pkgs.map { it to "$it:id/$id" } }.toMap()

    /** Dans ce navigateur, Guidâge sait lire l'adresse. */
    fun knows(pkg: String): Boolean = pkg in SURE
    private fun trusted(bar: Spot, browser: String) = !bar.web && bar.view == SURE[browser]

    private fun bar(s: GuideScreen, browser: String): Spot? = s.spots.firstOrNull { trusted(it, browser) } ?: s.spots.firstOrNull { isBar(it) }
        ?: if (s.spots.any { it.web }) s.spots.firstOrNull { !it.web && WebSearch.host(it.text.ifBlank { it.label }) != null } else null

    /** « about:blank », « data:… » : une page sans site. */
    private val SCHEME = Regex("^[A-Za-z][A-Za-z\\d+.-]*:\\S")

    private val NOT_AN_APP = setOf(
        "android", "com.android.systemui", "com.android.intentresolver", "com.google.android.intentresolver", "com.android.permissioncontroller", "com.google.android.permissioncontroller", "com.google.android.gms"
    )

    /** Ce que l'on a vu de cette recherche. [browser] : l'appli qui affiche la page. [name] : le nom d'une appli. */
    class Look(private val plan: WebSearch.Plan, private val browser: String, private val homes: Set<String>, private val name: (String) -> String) {
        /** Le site lu dans la barre la dernière fois, et si cette barre est sûre. Elle se cache quand la page défile. */
        private var host: String? = null
        private var sure = false
        /** Ce que dit la barre, et depuis quand ; ce qu'elle disait juste après la recherche ; l'heure où une autre appli est passée devant. */
        private var said: String? = null
        private var first: String? = null
        private var start = 0L
        private var since = 0L
        private var left = 0L
        /** La page de résultats a été vue : ce qui s'ouvre ensuite, la personne l'a touché. */
        private var results = 0L
        /** Combien de fois elle a fait défiler les résultats sans que le site y soit. */
        private var drags = 0
        private var lastScroll = 0L

        /** Ce qu'il faut dire et entourer. [scroll] : l'heure du dernier défilement. */
        fun advice(s: GuideScreen, now: Long, scroll: Long): Advice {
            if (start == 0L) { start = now; since = now }
            if (s.shade || s.pkg in NOT_AN_APP || s.spots.isEmpty()) return wait()
            if (s.pkg != browser) { if (left == 0L) left = now; return if (now - left < CALM_MS) wait() else away(s) }
            left = 0L
            val bar = bar(s, browser)
            // La personne écrit de nouveau dans la barre
            if (bar != null && bar.focused && s.keyboardTop > 0) return wait()
            val shown = bar?.let { it.text.ifBlank { if (it.editable) "" else it.label } }?.trim()?.ifEmpty { null }
            if (bar != null && shown != null) {
                if (shown != said) { if (now - start < SEEKS_MS) first = shown; said = shown; since = now }
                sure = trusted(bar, browser)
                host = WebSearch.whole(shown) ?: if (sure && asked(shown)) ENGINE else null
            }
            if (!sure) return blind(now)
            val at = host ?: return if (now - since < CALM_MS) wait() else unsure()
            if (WebSearch.engine(at)) { if (results == 0L) results = now; return results(s, now, scroll, bar) }
            return if (now - since < CALM_MS) wait() else arrived(at)
        }

        private fun wait() = Advice(Move.WAIT, tr("La page s'ouvre. Patiente un instant."))

        /** Chrome laisse parfois les mots cherchés dans la barre, au lieu de l'adresse : un site, lui, n'a jamais d'espace et toujours un point. */
        private fun asked(shown: String) = WebSearch.address(plan.words) == null && Folded(shown).text == Folded(plan.words).text ||
            WebSearch.host(shown) == null && !SCHEME.containsMatchIn(shown) && (shown.any { it.isWhitespace() } || '.' !in shown)

        /** Cette barre est inconnue, ou introuvable : rien n'est entouré ni confirmé. Une adresse qui en imite une autre est quand même signalée. */
        private fun blind(now: Long): Advice {
            val at = host
            return when {
                now - since < (if (said == null) SEEKS_MS else CALM_MS) -> wait()
                at != null && WebSites.lookalike(at) -> fake(at)
                // Tant qu'elle n'a pas changé, ce sont encore les résultats
                plan.direct || said != first -> unsure()
                else -> Advice(Move.CHOOSE, WebSearch.pick(plan))
            }
        }

        private fun results(s: GuideScreen, now: Long, scroll: Long, bar: Spot?): Advice {
            // Les cookies de Google passent avant tout le reste
            GuideSight.closer(s, alone = false)?.let { return Advice(Move.CLOSE, GuideText.close(it), it.zone) }
            if (plan.hosts.isEmpty()) return Advice(Move.CHOOSE, WebSearch.CHOOSE)
            line(s, bar?.zone?.takeIf { it.cy < s.height / 2 }?.bottom ?: 0)?.let { (h, z) -> return Advice(Move.RESULT, if (plan.official) tr("Touche ce résultat : {0} est une adresse officielle.", h) else tr("Touche ce résultat : c'est le site {0}.", h), z) }
            if (scroll > maxOf(results, lastScroll)) { if (scroll > lastScroll + 500) drags++; lastScroll = scroll }
            if (drags == 0 && now - results < SHOWS_MS) return Advice(Move.WAIT, tr("Les résultats arrivent."))
            return when {
                drags < MOST_DRAGS || now - scroll < 700 ->
                    Advice(Move.SCROLL, if (plan.official) tr("Fais défiler doucement vers le bas. J'entoure un site officiel dès que j'en vois un.") else tr("Fais défiler doucement vers le bas. J'entoure {0} dès que je le vois.", plan.hosts.first()), finger = "up")
                plan.official -> Advice(Move.MISSING, tr("Je ne vois pas de site officiel dans ces résultats. Je peux te montrer comment aller directement sur {0}.", plan.hosts.first()), button = tr("Montre-moi"))
                else -> Advice(Move.MISSING, tr("Je ne vois pas {0} ici.", plan.hosts.first()) + " " + WebSearch.CHOOSE)
            }
        }

        /** Le premier résultat qui mène à un des sites attendus, hors publicité, et la ligne à toucher. [top] : là où la page commence. */
        private fun line(s: GuideScreen, top: Int): Pair<String, Zone>? {
            val paged = s.spots.any { it.web }
            // La page entière porte un titre, elle aussi
            val page = s.spots.filter { (it.web || !paged) && it.zone.area <= s.width.toLong() * s.height / 2 }
            for (b in page) {
                if (b.editable || !WebSearch.addressed(b.label) && leads(b.link).isNullOrEmpty()) continue
                val row = row(b, s) ?: continue
                // Presque hors de l'écran
                if (row.zone.height < s.width / 16 || WebSearch.ad(b, s)) continue
                // Le navigateur dit où mène le lien : cela passe avant tout ce que le site a écrit
                val to = leads(row.link) ?: continue
                if (to.isNotEmpty()) return to to row.zone
                // Un titre peut citer un site officiel et mener ailleurs : tous les sites nommés, là et autour, doivent être lisibles et être les bons
                val named = WebSearch.named(b.label)
                val h = named.hosts.firstOrNull()?.takeIf { named.clear && named.hosts.all(::expected) } ?: continue
                // La vraie adresse s'affiche au-dessus du titre : tout en haut, elle peut être cachée
                if (row.zone.top - top < s.width / 8) continue
                val edge = s.height / 24
                val near = page.filter { it !== b && it.zone.cy in minOf(b.zone.top, row.zone.top) - edge..maxOf(b.zone.bottom, row.zone.bottom) + edge }
                if (near.all { n -> WebSearch.named(n.label).let { it.clear && it.hosts.all { h -> expected(h) || WebSites.verified(h) } } }) return h to row.zone
            }
            return null
        }

        /** Le site attendu où mène ce lien. Vide si le navigateur n'en dit rien, null si c'est ailleurs, ou une publicité. */
        private fun leads(link: String): String? {
            if (link.isEmpty()) return ""
            val to = WebSearch.behind(link)
            val h = WebSearch.host(to) ?: return null
            return if (expected(h)) h else if (WebSearch.engine(h) && "/aclk" !in to) "" else null
        }

        private fun expected(h: String) = plan.hosts.any { same(WebSites.current(h), it) }

        /** Le même site, ou une partie de ce site : « cfspart.impots.gouv.fr ». Jamais « impots.gouv.fr.exemple.com ». */
        private fun same(h: String, want: String) = h == want || if (plan.official) h.endsWith(".$want") else h.substringBefore('.').length in 1..2 && h.substringAfter('.') == want

        /** Ce qui se touche : la ligne elle-même, celle qui la contient, ou le titre juste dessous. */
        private fun row(b: Spot, s: GuideScreen): Spot? {
            if (b.clickable) return b
            val links = s.spots.filter { it.clickable && !it.editable && it.zone.area in 1 until s.width.toLong() * s.height / 2 }
            return links.filter { it.zone.holds(b.zone) }.minByOrNull { it.zone.area }
                ?: links.filter { it.zone.top >= b.zone.top && it.zone.top - b.zone.bottom < s.height / 24 && it.zone.left < b.zone.right && it.zone.right > b.zone.left }.minByOrNull { it.zone.top }
        }

        private fun arrived(h: String): Advice = when {
            WebSites.verified(h) -> Advice(Move.THERE, tr("Voilà, tu es sur {0}. C'est une adresse officielle.", h))
            expected(h) -> Advice(Move.THERE, tr("Voilà, tu es sur {0}.", h))
            WebSites.lookalike(h) -> fake(h)
            plan.official -> Advice(Move.OTHER, tr("Tu es sur {0}. Je ne connais pas ce site : n'y écris ni mot de passe ni numéro de carte sans en parler à un proche.", h) + " " + tr("Pour revoir les résultats, reviens en arrière."))
            plan.care.isNotEmpty() -> Advice(Move.ELSEWHERE, tr("Tu es sur {0}. Je ne connais pas ce site : n'y écris ni mot de passe ni numéro de carte sans en parler à un proche.", h))
            else -> Advice(Move.ELSEWHERE, tr("Voilà, tu es sur {0}.", h))
        }

        private fun fake(h: String) = Advice(Move.FAKE, tr("Attention : {0} ressemble à un site officiel, mais je ne le connais pas. N'y écris rien, et reviens en arrière.", h))

        private fun unsure() = Advice(Move.UNSURE, tr("Je ne peux pas vérifier l'adresse de cette page. Lis-la en haut de l'écran avant d'écrire quoi que ce soit."))

        /** Un résultat s'ouvre parfois dans son appli : YouTube, un journal. */
        private fun away(s: GuideScreen): Advice =
            if (s.pkg in homes || results == 0L) Advice(Move.AWAY, tr("Ta recherche est dans {0}.", name(browser)), button = tr("Y revenir"))
            else Advice(Move.APP, tr("Ce résultat s'est ouvert dans l'application {0}.", name(s.pkg)))
    }

    private const val ENGINE = "google.com"
    /** La barre change d'adresse avant que la page arrive, et passe parfois par une autre. */
    private const val CALM_MS = 1_500L
    private const val SHOWS_MS = 2_500L
    /** Sans barre après ce temps, elle ne viendra pas. */
    private const val SEEKS_MS = 5_000L
    /** Une page de résultats fait quatre ou cinq écrans. */
    private const val MOST_DRAGS = 6
    /** La fenêtre des cookies s'ouvre un peu après la page. */
    private const val LANDS_MS = 6_000L
    /** Le temps de lire la mise en garde ; la personne reste sur ce site si elle le veut. */
    private const val WARNS_MS = 20_000L
    /** Personne ne touche plus rien : la personne lit, et n'a plus besoin de la bulle. */
    private const val IDLE_MS = 90_000L

    /** [direct] : la personne veut écrire l'adresse officielle. */
    class Result(val text: String, val direct: Boolean = false)

    /** Suit la personne dans les résultats, jusqu'au site ou jusqu'à ce qu'elle arrête. */
    fun run(phone: GuideDevice, plan: WebSearch.Plan, browser: String, buttons: KeyCoach.Buttons): Result {
        val look = Look(plan, browser, phone.homes, phone::appName)
        var shown: Advice? = null
        var shownAt = 0L
        val start = phone.now()
        fun show(a: Advice, s: GuideScreen) {
            val place = a.zone?.let { GuideText.place(it, s) }.orEmpty()
            if (shown?.let { it.text == a.text && it.zone == a.zone } == true) return
            phone.show(GuideCard(a.text, zone = a.zone, button = a.button, place = place, free = a.zone == null, finger = a.finger))
            if (shown?.text != a.text) { shownAt = phone.now(); phone.say(GuideText.with(place, a.text)) }
            shown = a
        }
        var landed = false
        while (!buttons.stop) {
            val s = phone.screen()
            val now = phone.now()
            val a = look.advice(s, now, phone.marks.scroll)
            if (landed || a.move.there) {
                // Arrivé : il reste parfois une fenêtre à fermer, celle des cookies surtout
                val window = if (a.move.there && a.move != Move.APP) GuideSight.closer(s, alone = false) else null
                if (!landed) show(a, s)
                else if (window != null) show(Advice(Move.CLOSE, GuideText.close(window), window.zone), s)
                else if (shown?.move == Move.CLOSE || now - shownAt > LANDS_MS) return Result("")
                landed = true
            } else if (a.move != Move.WAIT || shown == null) show(a, s)
            if (buttons.done) return Result("")
            if (buttons.action) {
                buttons.action = false
                if (shown?.move == Move.MISSING) return Result("", direct = true)
                if (shown?.move == Move.AWAY) phone.open(browser)
            }
            if (shown?.move == Move.OTHER && now - shownAt > WARNS_MS || now - maxOf(start, phone.marks.user) > IDLE_MS) return Result("")
            phone.await(300)
        }
        return Result(GuideText.STOPPED)
    }
}
