package com.daniel.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent

/**
 * Tout ce qui se demande à propos des applis installées : les ouvrir, chercher dedans, écouter de la musique, aller sur un site,
 * savoir ce qui est là. Règle commune : l'appli installée passe avant le site, et Daniel le dit quand il ouvre le site à la place.
 */
class AppCommands(
    private val context: Context,
    private val phone: PhoneActions,
    private val launcher: AppLauncher,
    private val listener: CommandProcessor.Listener,
    /** Une IA est prête ET peut toucher l'écran. */
    private val aiReady: () -> Boolean,
    /** L'IA est en train de toucher l'écran. */
    private val aiBusy: () -> Boolean,
    /** Confie une tâche à l'IA (édition play : propose de la montrer). */
    private val askAi: (String) -> Unit,
    /** Traite une phrase comme une nouvelle commande. */
    private val again: (String) -> Unit
) {
    private companion object {
        /** « tu peux … », « je voudrais que tu m'… » : la demande qui suit reste la même. */
        const val CAN = "(?:(?:est ce que )?(?:tu peux|peux tu|tu pourrais|pourrais tu|je veux|je voudrais|j aimerais|on peut)(?: que tu)?(?: me| m)? )?"
    }

    private val main = Handler(Looper.getMainLooper())

    /** Une IA prête fera mieux que ces règles. Édition play : jamais, elle n'a pas le droit de toucher l'écran. */
    private val aiActs: Boolean get() = Edition.AUTONOMOUS_AI && AiRouter.anyReady(context)

    // ------------------------------------------------------------------ « cherche … sur … »

    /**
     * « cherche vélo sur Leboncoin », « mets Stromae sur Deezer », « ouvre YouTube et cherche des chats », « trouve un vol sur internet ».
     * false : la phrase ne demande pas une recherche dans un endroit précis, ou l'IA fera mieux (« regarde mes messages sur WhatsApp »).
     */
    fun search(raw: String): Boolean {
        if (route(raw)) return true
        val ask = AppCatalog.searchRequest(raw, ::kindOf) ?: return false
        when (ask.where) {
            AppCatalog.Where.WEB -> withQuery(ask.query, "sur internet") { phone.webSearch(it) }
            AppCatalog.Where.MAP -> withQuery(ask.query, "sur la carte") { phone.showOnMap(it) }
            AppCatalog.Where.SITE -> searchSite(ask)
            AppCatalog.Where.APP -> return searchApp(ask)
        }
        return true
    }

    private val routeRule = Regex(
        "^$CAN(?:navigue|naviguer|va|aller|emmene moi|guide moi|conduis moi|" +
            "(?:(?:mets|donne|montre|cherche|trouve|calcule|lance|affiche|ouvre|fais)(?: moi)? )?(?:l |un |le |mon )?(?:itineraire|trajet|chemin|route|navigation|gps))" +
            " (?:pour aller (?:a|au|aux|chez|vers)|vers|a|au|aux|jusqu a|jusqu au|pour|chez) (.+) (?:sur|avec|dans|via) (.+)$"
    )

    /** « navigue vers Lyon avec Waze » : l'appli de cartes nommée. false si aucune ne l'est (« va au marché avec Paul »). */
    private fun route(raw: String): Boolean {
        val a = AppCatalog.Aligned(AppCatalog.withoutPolite(raw))
        val m = routeRule.find(a.text) ?: return false
        val to = a.raw(m.groups[1]!!.range)
        val place = a.raw(m.groups[2]!!.range)
        if (AppFamily.named(place)?.key == "cartes") return phone.navigate(to)
        val s = AppCatalog.byName(place)?.takeIf { it.route != null } ?: return false
        val app = launcher.index.forService(s)
        when {
            app != null && phone.navigateWith(app, to) -> { justOpened(app); listener.status("Chemin vers $to avec ${app.label}") }
            app != null -> searchInside(app, to)
            phone.navigate(to) -> listener.say("${s.name} n'est pas installé, j'ouvre une autre appli de cartes.")
            else -> searchMissing(s, to)
        }
        return true
    }

    /** Genre de l'appli nommée, ou null si ce nom ne désigne pas une appli. */
    private fun kindOf(place: String): AppCatalog.Kind? {
        AppCatalog.byName(place)?.let { return it.kind }
        val family = AppFamily.named(place)
        // « dans les photos », « dans les contacts » : le contenu du téléphone, à moins de dire « l'appli … »
        if (family != null) return if (AppCatalog.saysApp(AppCatalog.words(place)) && family.opens) family.kind else null
        return AppNames.exact(place, launcher.apps())?.let(::kindOf)
    }

    private fun kindOf(app: InstalledApp): AppCatalog.Kind = AppCatalog.byPackage(app.pkg)?.kind ?: when {
        AppFamily.byKey("musique")?.has(app) == true || AppFamily.byKey("radio")?.has(app) == true -> AppCatalog.Kind.MUSIC
        AppFamily.byKey("video")?.has(app) == true -> AppCatalog.Kind.VIDEO
        else -> AppCatalog.Kind.OTHER
    }

    private fun searchApp(ask: AppCatalog.Ask): Boolean {
        if (ask.openOnly && aiReady()) return false
        when (val m = launcher.match(ask.place)) {
            is AppMatch.One -> searchIn(m.app, ask)
            is AppMatch.Several -> which(m.apps, "Je cherche dans laquelle ?") { searchIn(it, ask) }
            is AppMatch.Missing ->
                if (ask.openOnly) openSite(m.service)
                else withQuery(ask.query, "sur ${m.service.name}") { searchMissing(m.service, it) }
            else -> return false
        }
        return true
    }

    private fun searchIn(app: InstalledApp, ask: AppCatalog.Ask) {
        val media = ask.verb == AppCatalog.Verb.PLAY && kindOf(app) == AppCatalog.Kind.MUSIC
        when {
            ask.openOnly -> open(app)
            media && AppCatalog.isAnyMusic(ask.query) -> { launcher.index.musicChoice = app.pkg; playIn(app, "") }
            media && ask.query.isNotBlank() -> { launcher.index.musicChoice = app.pkg; playIn(app, ask.query) }
            else -> withQuery(ask.query, "dans ${app.label}") { searchInside(app, it) }
        }
    }

    /** Cherche [q] dans cette appli installée : lien ou recherche qu'elle accepte, sinon sa loupe, sinon l'IA. */
    fun searchInside(app: InstalledApp, q: String) {
        if (phone.searchInApp(app, q)) { justOpened(app); listener.status("Recherche de « $q » dans ${app.label}") }
        else useMagnifier(app, q)
    }

    private fun searchMissing(s: AppCatalog.Service, q: String) {
        listener.say("${s.name} n'est pas installé, j'ouvre le site.")
        if (!phone.openUrl(AppCatalog.siteSearchUrl(s, q) ?: s.site)) listener.say("Je n'ai pas pu ouvrir le site.")
    }

    /** « cherche vélo sur le site de Leboncoin » : le site, même si l'appli est là. */
    private fun searchSite(ask: AppCatalog.Ask) {
        val s = AppCatalog.byName(ask.place)
        val address = AppCatalog.address(ask.place)
        withQuery(ask.query, "sur ce site") { q ->
            when {
                s != null -> phone.openUrl(AppCatalog.siteSearchUrl(s, q) ?: s.site, forceBrowser = true)
                // Site quelconque : la recherche internet, limitée à ce site
                address != null -> phone.webSearch("$q site:" + address.substringAfter("://").substringBefore('/'))
                else -> phone.webSearch("$q ${ask.place}")
            }
        }
    }

    /** Cherche sur un grand service, installé ou non (« youtube chats drôles »). */
    fun searchOn(service: AppCatalog.Service, q: String) {
        val app = launcher.index.forService(service)
        if (app != null) searchInside(app, q) else searchMissing(service, q)
    }

    /** Rien à chercher n'a été dit : Daniel le demande. */
    private fun withQuery(q: String, where: String, then: (String) -> Unit) {
        if (q.isNotBlank()) { then(q); return }
        listener.expectFollowUp("Que veux-tu chercher $where ?") { ans -> if (ans.isNotBlank()) then(ans.trim().trimEnd('.', '?', '!')) }
    }

    // ------------------------------------------------------------------ loupe (contrôle de l'écran)

    /** Recherche par la loupe en cours : un jeton, remplacé ou effacé pour l'annuler. */
    @Volatile
    private var job: Any? = null
    val searching: Boolean get() = job != null

    fun cancel() {
        if (job == null) return
        job = null
        TaskStatus.finish()
    }

    private fun useMagnifier(app: InstalledApp, q: String) {
        if (aiBusy()) { listener.say("Je suis déjà occupé. Dis « stop » pour annuler."); return }
        if (!launcher.launch(app)) { listener.say("Je n'arrive pas à ouvrir ${app.label}."); return }
        justOpened(app)
        val control = ControlService.instance
        if (control == null) {
            listener.say("J'ai ouvert ${app.label}. Touche la loupe et écris « $q ». Pour que je le fasse à ta place, active le contrôle de l'écran dans les réglages de Daniel.")
            return
        }
        listener.status("Je cherche « $q » dans ${app.label}")
        val me = Any()
        job = me
        val chat = kindOf(app) == AppCatalog.Kind.CHAT || AppFamily.byKey("messages")?.has(app) == true
        Thread({
            val r = try {
                MagnifierSearch.run(MagnifierSearch.PhoneScreen(control, app.pkg), q, submit = !chat) { job !== me }
            } catch (_: Exception) {
                MagnifierSearch.Result.NOT_FOUND
            }
            main.post { if (job === me) { job = null; TaskStatus.finish(); magnifierDone(r, app, q) } }
        }, "daniel-loupe").start()
    }

    internal fun magnifierDone(r: MagnifierSearch.Result, app: InstalledApp, q: String) {
        when {
            r == MagnifierSearch.Result.DONE -> listener.say("J'ai cherché « $q » dans ${app.label}.")
            r == MagnifierSearch.Result.LEFT || r == MagnifierSearch.Result.CANCELLED -> listener.say("J'arrête la recherche dans ${app.label}.")
            aiReady() -> askAi(
                "Dans l'application ${app.label} déjà ouverte, cherche « $q » avec sa loupe. " +
                    "Arrête-toi sur la liste des résultats, sans rien envoyer ni publier."
            )
            else -> listener.say("J'ai ouvert ${app.label}, mais je ne trouve pas sa loupe. Touche-la, puis dis : écris $q.")
        }
    }

    // ------------------------------------------------------------------ ouvrir

    private var lastApp: InstalledApp? = null
    private var lastAt = 0L

    private fun justOpened(app: InstalledApp) { lastApp = app; lastAt = android.os.SystemClock.uptimeMillis() }

    /** « ouvre Leboncoin puis cherche un vélo » : la suite se fait dans l'appli qui vient de s'ouvrir. false si aucune ne vient de l'être. */
    fun searchInOpened(q: String): Boolean {
        val app = lastApp?.takeIf { android.os.SystemClock.uptimeMillis() - lastAt < 10_000 } ?: return false
        searchInside(app, q)
        return true
    }

    /** Ce que veut le verbe : « ouvre » et « va sur » sont clairs ; les autres ne veulent dire « ouvre » que devant un nom d'appli sans équivoque. */
    private enum class How { OPEN, SHOW, PUT, LISTEN, GAME }

    private val openRule = Regex(
        "^$CAN(?:(ouvres?|ouvrir|rouvres?|rouvrir|lances?|lancer|relances?|relancer|demarres?|demarrer|va sur|vas sur|aller sur|ailles sur|va dans|va voir|aller voir|" +
            "emmene moi sur|(?:retournes?|retourner|reviens|revenir|retour|passes?|passer|bascules?|basculer) (?:sur|dans))|" +
            "(affiche|afficher|montre|montrer|voir)|(regarde|regarder|mets|met|mettre|remets?|remettre|allumes?|allumer|connecte (?:toi|moi) (?:a|sur))|" +
            "(?:joue|jouer) (?:a|au|aux))(?: moi)?(?: s il te plait| stp)?(?: a nouveau| encore)? (.+)$"
    )
    /** « je veux YouTube », « donne-moi la calculatrice » : seulement devant un nom d'appli sans équivoque. */
    private val wantRule = Regex("^(?:je veux|je voudrais|j aimerais|il me faut|donne moi) (.+)$")

    /**
     * « ouvre Leboncoin », « va sur Facebook », « lance YouTube », « ouvre ma banque », « va sur marmiton point org ».
     * false : ce nom ne désigne ni une appli ni une adresse (peut-être un bouton à l'écran, ou une tâche pour l'IA).
     */
    fun open(raw: String): Boolean {
        val a = AppCatalog.Aligned(AppCatalog.withoutPolite(raw))
        val m = openRule.find(a.text) ?: return wantRule.find(a.text)?.let { openNamed(a.raw(it.groups[1]!!.range), How.SHOW) } == true
        val how = when {
            m.groups[1] != null -> How.OPEN
            m.groups[2] != null -> How.SHOW
            m.groups[3] != null -> How.PUT
            else -> How.GAME
        }
        return openNamed(a.raw(m.groups[4]!!.range), how)
    }

    private val LISTED = setOf("jeux", "reseaux")

    private var unknown = ""
    private var unknownAt = 0L

    /**
     * « Ouvre … » suivi d'un nom que rien ne connaît, et pas d'IA. « Ouvre la conversation avec Paul sur WhatsApp » ouvre au moins WhatsApp.
     * Sinon, la première fois, le nom a peut-être été mal entendu : false, et Daniel fait répéter. Si le même nom revient, il est bien
     * entendu et c'est l'appli qui n'est pas là : il le dit.
     */
    fun notFound(raw: String): Boolean {
        if (aiActs) return false
        if (openAtLeast(raw)) return true
        val a = AppCatalog.Aligned(AppCatalog.withoutPolite(raw))
        val name = a.raw((openRule.find(a.text)?.takeIf { it.groups[1] != null } ?: return false).groups[4]!!.range)
        val now = android.os.SystemClock.uptimeMillis()
        val again = AppCatalog.compact(name) == unknown && now - unknownAt < 60_000
        unknown = if (again) "" else AppCatalog.compact(name)
        unknownAt = now
        if (again) listener.say("Je ne trouve pas « $name » sur ton téléphone.")
        return again
    }

    /** « la photo », « le message » : un élément de l'écran plutôt que l'appli. */
    private val ITEM = Regex("^(?:le|la|l|ce|cet|cette|un|une) (?:photo|image|message|mail|e ?mail|courriel|sms|texto|fichier|contact|note)$")

    private fun openNamed(name: String, how: How): Boolean {
        // L'IA ou le bouton de ce nom d'abord ; l'appli seulement faute de mieux
        if (ITEM.matches(AppCatalog.words(name)) && (aiActs || ControlService.instance?.findBest(name) != null)) return false
        val m = launcher.match(name)
        // Nom entier d'une appli ou d'un grand service (pas seulement ressemblant)
        val clear = AppCatalog.byName(name) != null || AppNames.exact(name, launcher.apps()) != null
        val family = AppFamily.named(name) != null
        when (m) {
            is AppMatch.One -> {
                val fits = when (how) {
                    How.OPEN -> true
                    How.SHOW -> clear || family
                    How.PUT -> clear && (kindOf(m.app).plays || AppCatalog.byPackage(m.app.pkg) != null)
                    How.LISTEN -> clear && kindOf(m.app).plays
                    How.GAME -> clear || AppFamily.byKey("jeux")?.has(m.app) == true
                }
                if (!fits) return false
                open(m.app)
            }
            is AppMatch.Several -> {
                if (how != How.OPEN && !(how == How.SHOW && family)) return false
                which(m.apps, "J'ouvre laquelle ?") { open(it) }
            }
            is AppMatch.Missing -> {
                if (how == How.GAME || (how == How.LISTEN && !m.service.kind.plays)) return false
                openSite(m.service)
            }
            is AppMatch.Empty -> {
                if (how != How.OPEN) return false
                listener.say("Je ne vois pas ${m.family.none} sur ton téléphone.")
            }
            AppMatch.None -> {
                // « ouvre un jeu », « montre mes réseaux sociaux » : la liste, à l'écran et à voix haute (« ouvre le jeu » parle de l'écran)
                val w = AppCatalog.words(name)
                AppFamily.named(name)?.takeIf { !it.opens && (AppCatalog.saysApp(w) || (it.key in LISTED && !w.startsWith("le "))) }?.let {
                    if (how == How.OPEN || how == How.SHOW) { tell(it, launcher.apps()); return true }
                }
                if (how != How.OPEN) return false
                val url = AppCatalog.address(name)
                when {
                    url != null -> if (phone.openUrl(url)) listener.status("J'ouvre $name") else listener.say("Je n'ai pas pu ouvrir cette adresse.")
                    AppCatalog.saysApp(w) -> listener.say("Je ne trouve pas cette appli sur ton téléphone.")
                    else -> return false
                }
            }
        }
        return true
    }

    /**
     * Dernière règle, pour une phrase que rien d'autre n'a comprise : le nom d'une appli dit tout seul (« YouTube », « Leboncoin »),
     * et, sans IA, l'appli dont parle clairement la phrase (« regarde mes messages »).
     */
    fun openBare(said: String): Boolean {
        val raw = AppCatalog.withoutPolite(said)
        val control = ControlService.instance
        named(raw)?.let { (app, service) ->
            // Le même nom est écrit sur un bouton (menu de partage, écran d'accueil) : c'est lui que l'utilisateur désigne
            val button = control?.findBest(raw)?.takeIf { it.clickable && AppCatalog.words(it.label) == AppCatalog.words(raw) }
            when {
                button != null && control.clickElement(button) -> listener.status("Je touche « ${button.label} »")
                app != null -> open(app)
                else -> openSite(service!!)
            }
            return true
        }
        // « Photos », « Paramètres » peuvent être un bouton de l'écran ; l'IA, elle, saura lire ou répondre
        if (aiActs || control?.findBest(raw) != null) return false
        return if (AppFamily.named(raw) != null) openNamed(raw, How.OPEN) else openAtLeast(raw)
    }

    private val lookRule = Regex(
        "^(?:(?:regarde|lis|lire|consulte|verifie|montre|affiche|(?:re)?cherche|trouve|(?:est ce que )?j ai|ai je|je (?:veux|voudrais) (?:voir|lire|regarder))" +
            "(?: moi)?(?: si j ai)?(?: (?:mes|les|des|de|d))?(?: (?:nouveaux?|nouvelles?|derniers?|dernieres?))? |(?=(?:la )?meteo ))(.+)$"
    )
    /** Familles dont l'appli montre justement ce qui est demandé. */
    private val CONTENT = setOf("messages", "mails", "photos", "meteo", "agenda", "contacts", "notes")
    /** Ce que Daniel ne sait pas faire sans IA, mais dont l'appli est nommée. Ni « mets à jour Facebook » ni « ferme Facebook ». */
    private val doRule = Regex(
        "^(?:envoie|ecris|reponds|partage|publie|poste|commente|depose|reserve|commande|achete|vends|prends|suis|mets|met|passe|fais|" +
            "ouvre|ouvrir|affiche|montre|regarde|lis|lire|consulte|verifie|va sur|va dans|va voir)(?: moi| lui)? " +
            "(?!.*\\b(?:a jour|desinstall\\w*|supprim\\w*|ferm\\w*|bloqu\\w*)\\b)(.+)$"
    )
    /** « envoie un WhatsApp à Paul ». */
    private val sendOne = Regex("^(?:un|une) (.+?) (?:a|pour) .+$")
    /** « ouvre YouTube et monte le son » : l'appli, puis la suite. */
    private val thenRule = Regex("^(?:ouvre|ouvrir|lance|lancer|demarre|va sur|va dans)(?: moi)? (.+?) et (?:puis |ensuite |apres )?(.+)$")
    /** La suite se passe dans l'appli : une commande simple irait ailleurs (« ouvre WhatsApp et envoie un message » enverrait un SMS). */
    private val insideRule = Regex("^(?:envoie|ecris|reponds|publie|poste|partage|appelle|commente|lis (?!l ecran)|supprime|efface|(?:re)?cherche|trouve|regarde|montre|affiche)")

    /** Un grand service, ou une appli par son nom exact. Pas une famille : « mes messages » n'est pas un nom d'appli. */
    private fun named(name: String): Pair<InstalledApp?, AppCatalog.Service?>? {
        if (AppFamily.named(name) != null) return null
        val service = AppCatalog.byName(name)
        val app = service?.let { launcher.index.forService(it) } ?: AppNames.exact(name, launcher.apps())
        return if (app == null && service == null) null else app to service
    }

    /**
     * Le nom qui termine la phrase : « … sur Facebook », « mes annonces Leboncoin ». Sans « sur » ni « dans », seul un grand service
     * compte : « une photo de mon chat » ne parle pas de l'appli Chat, ni « le dossier X » du réseau X.
     */
    private fun namedAtEnd(said: String): Pair<InstalledApp?, AppCatalog.Service?>? {
        val w = said.split(' ')
        return (minOf(4, w.size - 1) downTo 1).firstNotNullOfOrNull { n ->
            val name = w.takeLast(n).joinToString(" ")
            val placed = w[w.size - n - 1] in setOf("sur", "dans", "avec", "via", "par")
            named(name)?.takeIf { placed || (it.second != null && name.length >= 3) }
        }
    }

    /**
     * Sans IA, Daniel ne sait ni lire tes messages ni publier à ta place : il ouvre au moins la bonne appli.
     * false : la phrase ne désigne clairement aucune appli (« ferme Facebook » et « j'ai perdu mon téléphone » n'ouvrent rien).
     */
    private fun openAtLeast(raw: String): Boolean {
        val a = AppCatalog.Aligned(AppCatalog.withoutPolite(raw))
        val n = a.text
        thenRule.find(n)?.let { m ->
            val (app, service) = named(m.groupValues[1]) ?: (((launcher.match(m.groupValues[1]) as? AppMatch.One)?.app ?: return@let) to null)
            if (app == null) { openSite(service!!); return true }
            if (insideRule.containsMatchIn(m.groupValues[2])) return openAndExplain(app, raw)
            if (!launcher.launch(app)) return false
            justOpened(app); listener.status("J'ouvre ${app.label}")
            val rest = a.raw(m.groups[2]!!.range)
            main.postDelayed({ again(rest) }, 1_500)
            return true
        }
        val what = doRule.find(n)?.groupValues?.get(1)
        val found = what?.let { namedAtEnd(it) ?: sendOne.find(it)?.let { m -> named(m.groupValues[1]) } }
        if (found != null) {
            val (app, service) = found
            if (app != null) return openAndExplain(app, raw)
            openSite(service!!)
            return true
        }
        lookRule.find(n)?.groupValues?.get(1)?.let { look ->
            // « la météo de demain », « mes messages de Paul » : le début ; « Paul dans mes contacts » : la fin
            val w = look.split(' ')
            val names = (minOf(4, w.size) downTo 1).map { w.take(it).joinToString(" ") } + look.substringAfterLast(" dans ", "")
            names.firstOrNull { AppFamily.named(it)?.key in CONTENT }?.let { return openNamed(it, How.OPEN) }
        }
        return false
    }

    private fun openAndExplain(app: InstalledApp, raw: String): Boolean {
        if (!launcher.launch(app)) return false
        justOpened(app)
        when {
            Edition.AUTONOMOUS_AI -> listener.say("J'ouvre ${app.label}. Pour le faire à ta place, il me faut une IA : Gemini gratuit ou l'IA du téléphone.")
            // Édition play : la suite se montre
            AiRouter.anyReady(context) && ControlService.isRunning -> { listener.status("J'ouvre ${app.label}"); askAi(raw) }
            else -> listener.say("J'ouvre ${app.label}. La suite est à toi." + if (AiRouter.anyReady(context)) "" else " Avec une IA gratuite, je peux te montrer où toucher : tu peux l'ajouter dans les paramètres.")
        }
        return true
    }

    private fun open(app: InstalledApp) {
        if (launcher.launch(app)) { justOpened(app); listener.status("J'ouvre ${app.label}") }
        else listener.say("Je n'arrive pas à ouvrir ${app.label}.")
    }

    /** Service connu dont l'appli n'est pas là : son site, en le disant. */
    private fun openSite(s: AppCatalog.Service) {
        // Une autre appli installée peut ouvrir ce site : openUrl la préfère au navigateur
        listener.say("${s.name} n'est pas installé, j'ouvre le site.")
        if (!phone.openUrl(s.site)) listener.say("Je n'ai pas pu ouvrir le site.")
    }

    private val siteRule = Regex(
        "^(?:(?:est ce que )?(?:tu peux|peux tu) )?((?:va|vas|aller|ouvre|ouvrir|affiche|montre|lance|emmene|je veux aller|je voudrais aller|je veux voir)(?: moi)? )?" +
            "(?:(?:sur|voir|dans) )?(?:(?:le|la|un) )?(site web|site internet|site officiel|page web|site)(?: (?:de la|de l|de|du|des|d)(?= ))? (.+)$"
    )

    private val browserRule = Regex("^$CAN(?:ouvres?|ouvrir|lances?|lancer|va sur|vas sur|aller sur|va voir|affiche|montre)(?: moi)? (.+) (?:sur|dans|avec|via) (.+)$")

    /** « ouvre Facebook sur internet », « va sur marmiton point org avec Firefox » : dans le navigateur, même si l'appli est là. */
    private fun inBrowser(a: AppCatalog.Aligned): Boolean {
        val m = browserRule.find(a.text) ?: return false
        val name = AppCatalog.withoutSite(a.raw(m.groups[1]!!.range))
        val url = AppCatalog.byName(name)?.site ?: AppCatalog.address(name) ?: return false
        val where = a.raw(m.groups[2]!!.range)
        val browser = if (AppFamily.named(where)?.key == "navigateur") null   // « sur internet » : celui par défaut
        else (launcher.match(where) as? AppMatch.One)?.app?.takeIf { AppRole.BROWSER in it.roles } ?: return false
        if (phone.openUrl(url, forceBrowser = true, browser = browser?.pkg)) listener.status("J'ouvre le site") else listener.say("Je n'ai pas pu ouvrir ce site.")
        return true
    }

    /** « va sur le site de Leboncoin », « site marmiton point org » : l'utilisateur veut le site, on ouvre le navigateur même si l'appli est là. */
    fun site(raw: String): Boolean {
        val a = AppCatalog.Aligned(AppCatalog.withoutPolite(raw))
        if (inBrowser(a)) return true
        val m = siteRule.find(a.text) ?: return false
        val name = a.raw(m.groups[3]!!.range)
        val url = AppCatalog.byName(name)?.site ?: AppCatalog.address(name)
        if (url == null) {
            if (m.groups[1] == null) return false   // « le site ne marche pas » n'est pas une demande
            listener.say("Je ne connais pas l'adresse de ce site, je la cherche sur internet.")
            phone.webSearch(a.raw(m.groups[2]!!.range.first..m.groups[3]!!.range.last))   // « site de la Poste »
            return true
        }
        if (phone.openUrl(url, forceBrowser = true)) listener.status("J'ouvre le site") else listener.say("Je n'ai pas pu ouvrir ce site.")
        return true
    }

    // ------------------------------------------------------------------ musique

    private val listenRule = Regex("^$CAN(?:joues?|jouer|ecoutes?|ecouter|fais moi ecouter|faire ecouter)(?: moi)? (.+)$")
    private val putRule = Regex(
        "^$CAN(?:mets|met|mettre|mettes|remets?|remettre|lances?|lancer|relances?|relancer|allumes?|allumer|(passes?|passer))(?: moi)? " +
            "((?:(?:de la|la|une|un|le|les|des|un peu de|l|ma|mes|mon|cette|ce) )?(?:musiques?|chansons?|morceaux?|titres?|album|playlists?|radio)(?: .+)?|du son)$"
    )

    private val NOT_MUSIC = Regex(
        "^(?:moi|toi|nous|ca|bien)$|^bien (?:ce|moi|mes)\\b|^ce qu|^(?:a|au|aux|avec) |" +
            "^(?:mes|les|le|la|mon|ma) (?!(?:chansons?|morceaux?|titres?|albums?|playlists?) )(?:.* )?(?:messages?|messagerie|repondeur|mails?|sms|notifications?)\\b"
    )

    /** « joue Stromae », « écoute la chanson Formidable », « mets de la musique ». false : ce n'est pas de la musique. */
    fun music(raw: String): Boolean {
        val a = AppCatalog.Aligned(AppCatalog.withoutPolite(raw))
        val put = putRule.find(a.text)
        val said = a.raw((put?.groups?.get(2) ?: listenRule.find(a.text)?.groups?.get(1) ?: return false).range)
        val w = AppCatalog.words(said)
        // « écoute-moi », « joue à Candy Crush », « écoute mes messages » : autre chose que de la musique
        if (NOT_MUSIC.containsMatchIn(w)) return false
        when {
            // « passe la chanson » : la suivante ; « passe la chanson Formidable » : celle-là
            put?.groups?.get(1) != null && Regex("^(?:la |le |cette |ce )?(?:musique|chanson|morceau|titre)$").containsMatchIn(w) -> { phone.mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT); return true }
            AppCatalog.isAnyMusic(w) -> { resumeOrStart(); return true }
            Regex("\\b(?:plus (?:fort|haut)|a fond)$").containsMatchIn(w) -> { phone.volume(true); return true }
            Regex("\\b(?:moins (?:fort|haut)|plus (?:bas|doucement))$").containsMatchIn(w) -> { phone.volume(false); return true }
            Regex("^(?:la |le )?(?:musique|chanson|morceau|titre) (?:suivante?|d apres)$").containsMatchIn(w) -> { phone.mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT); return true }
            Regex("^(?:la |le )?(?:musique|chanson|morceau|titre) (?:precedente?|d avant)$").containsMatchIn(w) -> { phone.mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS); return true }
            // « joue la vidéo » : celle de l'écran. L'IA saura la toucher ; sans elle, la touche « lecture ».
            Regex("^(?:la |le |cette |ce |l )?(?:video|film|episode|serie)$").containsMatchIn(w) -> {
                if (aiActs) return false
                phone.mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY); return true
            }
            // « mets la musique en boucle » : un réglage du lecteur
            Regex("^(?:la |le |ma )?(?:musique|chanson|morceau|playlist) (?:en|sur|dans) ").containsMatchIn(w) -> return false
        }
        // « écoute Deezer », « mets la radio » : le nom d'une appli, pas d'un titre
        val radio = AppFamily.named(said)?.key == "radio"
        if (radio && launcher.match(said) is AppMatch.Empty && aiActs) return false   // l'IA trouvera une radio en ligne
        if (openNamed(said, if (radio) How.OPEN else How.LISTEN)) return true
        val q = AppCatalog.clean(said, AppCatalog.Kind.MUSIC)
        withPlayer(none = { phone.youtube(q); listener.status("Je cherche « $q » sur YouTube") }) { playIn(it, q) }
        return true
    }

    /** Joue [q] (vide : ce que l'appli veut) : lecture directe si elle l'accepte, sinon sa recherche. */
    private fun playIn(app: InstalledApp, q: String) {
        val playing = AppRole.MUSIC in app.roles && phone.playMusic(q, app.pkg)
        when {
            playing -> { justOpened(app); listener.status(if (q.isEmpty()) "Musique sur ${app.label}" else "Je mets « $q » sur ${app.label}") }
            q.isEmpty() -> open(app)
            else -> searchInside(app, q)
        }
    }

    /** L'appli de musique à utiliser : celle choisie dans Android, la seule installée, la dernière choisie, sinon on demande une fois. */
    private fun withPlayer(none: () -> Unit, use: (InstalledApp) -> Unit) {
        val index = launcher.index
        val family = AppFamily.byKey("musique") ?: return none()
        val all = family.of(launcher.apps())
        val known = index.defaultFor(family) ?: all.singleOrNull() ?: all.firstOrNull { it.pkg == index.musicChoice }
        when {
            known != null -> use(known)
            all.isEmpty() -> none()
            else -> which(all, "Avec laquelle ? Je m'en souviendrai.") { index.musicChoice = it.pkg; use(it) }
        }
    }

    /** « mets de la musique » : reprend la dernière lecture ; si rien ne démarre, lance l'appli de musique. */
    private fun resumeOrStart() {
        phone.mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
        listener.status("Musique")
        main.postDelayed({
            if (!phone.musicActive) withPlayer(none = { listener.say("Je n'ai pas trouvé d'appli de musique sur ton téléphone.") }) { playIn(it, "") }
        }, 2_500)
    }

    // ------------------------------------------------------------------ questions

    /** « est-ce que j'ai Leboncoin ? », « combien d'applis j'ai ? », « j'ai quoi comme applis de musique ? » */
    fun question(raw: String): Boolean {
        val apps by lazy { launcher.apps() }
        when (val q = AppQuestion.parse(raw)) {
            null -> return false
            AppQuestion.Q.Count, AppQuestion.Q.All -> {
                val n = apps.distinctBy { it.pkg }.size
                AppsActivity.open(context)
                listener.say("Tu as $n appli${if (n > 1) "s" else ""}. Voici la liste.")
            }
            is AppQuestion.Q.Of -> {
                val f = AppFamily.named(q.family) ?: AppFamily.named(q.family.substringAfterLast(' '))
                if (f == null) {
                    AppsActivity.open(context)
                    listener.say("Je ne sais pas trier ce genre d'applis. Voici la liste complète.")
                } else tell(f, apps)
            }
            is AppQuestion.Q.Has -> return has(q)
        }
        return true
    }

    /** Les applis d'une famille, à l'écran et à voix haute. */
    private fun tell(f: AppFamily, apps: List<InstalledApp>) {
        val found = f.of(apps)
        AppsActivity.open(context, family = f.key.takeIf { found.isNotEmpty() })
        listener.say(when (found.size) {
            0 -> "Je ne vois pas ${f.none} sur ton téléphone."
            1 -> "Tu as ${f.one} : ${found[0].label}."
            else -> "Tu as ${found.size} ${f.many} : ${names(found)}."
        })
    }

    private fun has(q: AppQuestion.Q.Has): Boolean {
        // Sans « installé » ni « l'appli », le nom doit être connu : « est-ce que j'ai internet » parle de la connexion
        if (!q.sure && (AppFamily.named(q.name) != null || (AppCatalog.byName(q.name) == null && AppNames.exact(q.name, launcher.apps()) == null))) return false
        when (val m = launcher.match(q.name)) {
            is AppMatch.One -> { AppsActivity.open(context, filter = m.app.label); listener.say("Oui, tu as ${m.app.label}.") }
            is AppMatch.Several -> { AppsActivity.open(context); listener.say("Oui, tu as ${names(m.apps)}.") }
            is AppMatch.Missing -> listener.say("Non, ${m.service.name} n'est pas installé.")
            is AppMatch.Empty -> listener.say("Non, je ne vois pas ${m.family.none} sur ton téléphone.")
            AppMatch.None -> listener.say("Non, je ne trouve pas ${q.name} parmi tes applis.")
        }
        return true
    }

    // ------------------------------------------------------------------ choisir

    /** « Deezer, Spotify et YT Music » ; au-delà de six, le reste est compté. */
    private fun names(apps: List<InstalledApp>): String {
        val l = apps.map { it.label }.distinct()
        if (l.size > 6) return l.take(6).joinToString(", ") + " et ${l.size - 6} autres"
        return if (l.size < 2) l.joinToString() else l.dropLast(1).joinToString(", ") + " et " + l.last()
    }

    /** Plusieurs applis conviennent : Daniel demande laquelle, puis continue avec [then]. */
    private fun which(apps: List<InstalledApp>, question: String, then: (InstalledApp) -> Unit) {
        listener.expectFollowUp("Tu as ${names(apps)}. $question") { ans ->
            val app = AppNames.choose(ans, apps)
            val w = AppCatalog.words(ans)
            when {
                app != null -> then(app)
                Regex("^(?:non|aucune?|rien|laisse|laisse tomber|annule|pas la peine)\\b").containsMatchIn(w) -> listener.say("D'accord.")
                // L'utilisateur est passé à autre chose
                Regex("^(?:ouvre|lance|va|cherche|recherche|mets|joue|appelle|envoie|retour|accueil|quelle?|qui|est ce|montre|affiche|regarde|ecoute)\\b").containsMatchIn(w) -> again(ans)
                else -> listener.say("Je n'ai pas reconnu l'appli. Redemande-moi en disant son nom.")
            }
        }
    }
}
