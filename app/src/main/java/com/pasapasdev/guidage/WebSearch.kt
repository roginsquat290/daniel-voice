package com.pasapasdev.guidage

/**
 * « Cherche sur internet une recette de crêpes » : reconnaît une recherche, dit ce qu'il faut écrire dans le navigateur, et lit les adresses
 * affichées. Un sujet où un faux site coûte cher ne quitte jamais la liste vérifiée ([WebSites]) ; pour le reste, l'IA prépare les mots
 * ([WebAi]), puis [WebCoach] montre le bon résultat. Logique pure, sans réseau (WebSearchTest).
 */
internal object WebSearch {

    /**
     * [subject] : ce qui est cherché, avec les mots de la personne ; vide si elle ne l'a pas dit. [site] : elle demande un site précis.
     * [address] : elle en a écrit l'adresse elle-même.
     */
    data class Ask(val subject: String, val site: Boolean = false, val address: String = "") {
        /** Sans accents ni ponctuation. */
        val words: String get() = Folded(subject).text
    }

    // ------------------------------------------------------------------ reconnaître la demande

    private const val GOOGLES = "maps?|photos?|agenda|calendar|play|drive|traduction|translate|trad|lens|home|meet|messages?|earth|wallet|pay|docs|sheets|keep|actualites|news|assistant|one|fit|tv|duo|contacts?|authenticator|gemini|account"

    /** Les mots d'une langue. [lead] : avant le verbe. [search] : ce verbe ne dit que « chercher ». [more] : celui-ci fait partie de ce que l'on cherche. */
    private class Grammar(lead: String, val web: String, start: String, on: String, online: String, search: String, more: String, noun: String, small: String, vague: String, mine: String) {
        val lead = Regex("^(?:(?:$lead) )+")
        /** « Ouvre Google et cherche… », « Sur internet, … » */
        val start = Regex("^(?:$start)(?: |$)")
        /** « sur internet » */
        val on = Regex("(?:^| )(?:$on)(?= |$)")
        /** « en ligne » ne suffit que pour acheter, payer, réserver : Marie aussi est « en ligne ». */
        val online = Regex("(?:^| )(?:$online)(?= |$)")
        val search = Regex("^(?:$search)(?: |$)")
        val more = Regex("^(?:$more)(?: |$)")
        /** « La météo sur internet » : aucun verbe, et c'est clair quand même. */
        val noun = Regex("^(?:$noun) ")
        val small = Regex("^(?:$small) ")
        val vague = Regex("(?:$vague)")
        /** Ce qui est à elle n'est pas sur internet : « mon téléphone », « mes photos ». */
        val mine = Regex("^(?:$mine)(?: |$)")
    }

    private val french by lazy {
        val watch = "(?:tele\\w*|films?|match\\w*|chaines?|series?|emissions?|replay|journal|direct|videos?|concerts?|messe)"
        val web = "(?:internet|(?:le |la |un |mon )?(?:web|net|toile|navigateur)|(?:google )?chrome|google(?! (?:$GOOGLES)(?: |$))|un moteur de recherche)"
        Grammar(
            lead = "s il te plait|stp|svp|je (?:veux|voudrais|souhaite|souhaiterais|dois|peux|vais|cherche a)|j aimerais|il faut que je|peux tu|tu peux|pourrais tu|tu pourrais|est ce que tu peux|aide moi a|montre moi comment|montre moi|" +
                "comment(?: on)?(?: faire pour| fait on pour| fait pour| puis je| je peux| je fais pour)?|pour|bonjour|va|vas|me(?= (?:trouver|chercher|rechercher|donner|montrer|faire|lire) )",
            web = web,
            start = "(?:sur|dans|via|avec) (?:l )?$web(?: et| puis)?|(?:ouvre[rsz]?|ouvrir|lance[rsz]?|va|vas|aller) (?:sur |dans )?(?:l )?$web (?:et|puis|pour)(?: puis)?",
            on = "(?:sur|dans|via|avec|par|depuis|a partir de|a) (?:l )?$web",
            online = "en ligne",
            search = "(?:(?:faire|fais|fait|faites|lance|lancer|effectue|effectuer) (?:moi )?)?(?:une |des |la |ma )?recherches?(?: $web)?|cherche[rsz]?(?: moi)?|recherche[rsz]?(?: moi)?|trouve[rsz]?(?: moi)?|" +
                "regarde[rsz]?(?! (?:la |le |les |l |une? |des |ma |mon )?$watch)|consulte[rsz]?|(?:se |me )?renseigne[rsz]?(?: moi)?|voir|savoir|connaitre|lire|demande[rsz]?(?= a $web)|tape[rsz]?|verifie[rsz]?|aller(?: voir)?|va(?: voir)?|donne(?: moi)?",
            more = "regarde[rsz]? (?:la |le |les |l |une? |des |ma |mon )?$watch|achete[rsz]?|commande[rsz]?|reserve[rsz]?|compare[rsz]?|loue[rsz]?|paye[rsz]?|paie|regle[rsz]?|declare[rsz]?|renouvele[rsz]?|renouvelle|refaire|demande[rsz]?|prendre|prends|obtenir|telecharge[rsz]?|ecoute[rsz]?|suivre|suis|" +
                "apprendre|apprends|imprime[rsz]?|vendre|vends|faire|fais|calcule[rsz]?|(?:m |s )?inscrire|jouer|joue|traduire|traduis|estime[rsz]?|resilie[rsz]?|contacte[rsz]?|joindre|signale[rsz]?|remplir|creer|cree",
            noun = "une?|des|du|le|la|les|l|recettes?|meteo|horaires?|prix|tarifs?|adresses?|numeros?|programmes?|definitions?|traductions?|paroles|photos? (?:de|d)|images? (?:de|d)|videos? (?:de|d)|infos?|informations?|renseignements?|actualites?|actus?|" +
                "nouvelles|itineraires?|avis|resultats?|plans?|cartes? (?:de|du)|billets?|hotels?|restaurants?",
            small = "une?|des|du|de la|de l|de|d|les?|la|l|sur|a propos d(?:e|es|u)|au sujet d(?:e|es|u)|concernant|pour (?:trouver|savoir|avoir|chercher)|pour|(?:des |les )?(?:informations?|infos?|renseignements?) (?:sur|a propos de)",
            vague = "(?:quelque chose|quelqu un|trucs?|choses?|informations?|infos?|renseignements?|reponses?|ca|cela|internet|google|navigateur|images?|photos?|videos?|mots?|adresses?|recettes?|chansons?|numeros?|definitions?|produits?|articles?|personnes?|" +
                "gens|endroits?|sites?(?: (?:internet|web))?|pages?(?: (?:internet|web))?)?",
            mine = "(?:mon|ma|mes) (?:recherches?|telephone|portable|smartphone|tablette|photos?|videos?|mails?|messages?|comptes?|mots? de passe|contacts?|fichiers?|documents?|historique|applis?|applications?|cles?|onglets?|favoris)|l historique|(?:un |mes |les )?onglets?"
        )
    }

    private val english by lazy {
        val web = "(?:internet|(?:web|net|browser|search engine)|(?:google )?chrome|google(?! (?:$GOOGLES)(?: |$)))"
        Grammar(
            lead = "please|can you|could you|will you|i (?:want|need|would like|d like|have|wish) to|i m (?:looking|trying) to|help me(?: to)?|show me how to|how (?:do|can|should|would) (?:i|you|we)|how to|let s|let me|to|hello|hi|go and|go",
            web = web,
            start = "(?:on|using|with|in) (?:the |my |a )?$web(?: and| then)?|(?:open|launch|start|go (?:on|to|onto)) (?:the |my |a )?$web (?:and|then|to)(?: then)?",
            on = "(?:on|in|through|via|with|using|from|by) (?:the |my |a )?$web",
            online = "online",
            search = "(?:(?:do|make|run|start) (?:an? |some |my )?)?(?:quick )?(?:(?:internet|web|online|google) )?search(?:es|ing)?(?: (?:the |on the |on |in )?$web)?(?: for| on| about)?|look(?:ing)?(?: up| for| at)?|find(?:ing)?(?: out)?(?: about)?|" +
                "check(?: out)?|browse(?: (?:the )?$web)?(?: for)?|see|read(?: about)?|research|learn(?: about)?|ask $web(?: for| about)?|get (?:info|information) (?:on|about)",
            more = "buy|order|book|pay|renew|apply(?: for)?|rent|compare|declare|file|get|make|do|register|sign up|track|shop|download|watch|listen|play|print|sell|reserve|request|replace|report|claim|translate|cancel|fill (?:in|out)|create",
            noun = "the|an?|some|(?:\\w+ ){0,4}recipes?|weather|opening (?:hours|times)|prices?|address(?:es)?|lyrics|pictures? of|photos? of|images? of|videos? (?:of|about)|information|info|news|directions?|reviews?|results?|maps? of|tickets?|hotels?|restaurants?",
            small = "an?|the|some|any|for|about|on|of|(?:some )?(?:information|info|details) (?:on|about)",
            vague = "(?:some ?thing|some ?one|things?|stuff|anything|information|info|answers?|it|this|that|internet|google|web|browser|images?|pictures?|photos?|videos?|words?|address(?:es)?|recipes?|songs?|numbers?|products?|items?|person|people|places?|" +
                "(?:web ?)?sites?|(?:web ?)?pages?)?",
            mine = "(?:my|the) (?:searches|phone|mobile|tablet|photos?|pictures?|videos?|emails?|messages?|accounts?|passwords?|contacts?|files?|documents?|history|apps?|keys|tabs?|bookmarks?)"
        )
    }

    /** « va sur le site des impôts », « l'adresse du site de la mairie de Nantes » */
    private val SITE = Regex(
        "^(?:(?:aller|va|vas|vais|ouvre|ouvrir|accede|acceder|entre|entrer|retourne|retourner|connecte|(?:me |se )?connecter|trouve|trouver|cherche|chercher|recherche|rechercher|visite|visiter|consulte|consulter|voir|montre|affiche|afficher|donne|" +
            "donner|obtenir|avoir|utiliser|quel(?:le)? est|c est quoi|ou est)(?: moi)? )?(?:(?:a|sur|dans|vers) )?(?:(?:l |une |la )?(?:adresse|page|lien)(?: (?:internet|web))? (?:du |de la |de l |d un |de )?)?(?:(?:le|la|un|mon|leur|ce|au|vrai|bon) )*" +
            "sites?(?: (?:internet|web|officiels?))*(?: (?:qui s appelle|nomme|appele))?(?: (?:de la|de l|de|du|des|d une?|d|pour|sur)(?: (?:les?|la|l))?)?(?: |$)"
    )
    private val SITE_EN = Regex(
        "^(?:(?:(?:go|get|take me|navigate|log ?in|sign ?in|connect)(?: back)? (?:to|on|onto)|open(?: up)?|visit|find|show(?: me)?|look(?:ing)? for|look up|see|access|search for|use|what(?: i| )s|where is) )?(?:the |my |a |an )?(?:real |right )?(?:official )?"
    )
    private val SITE_EN_END = Regex("^(.+?) (?:official )?(?:web ?site|site|web ?page|home ?page)(?: address)?(?: online)?$")
    private val SITE_EN_START = Regex("^(?:web ?site|site|web ?page)(?: address)? (?:of|for|called|from) (?:the )?(.+)$")
    private val NOT_A_SITE = Regex("(?:^| )(?:camp|camping|caravan|building|construction|archaeological|historic|heritage|picnic)$|^(?:build|creat|mak|design|host|block|clos|leav|sav|translat|print|shar|delet|add|publish|updat|edit)(?:e|ing)?(?: |$)")

    /** « google la météo » */
    private val GOOGLED = Regex("^(?:googl(?:e|er|ise|iser|ing)) (?!(?:$GOOGLES|chrome)(?: |$))(?:for )?")

    private val ENDINGS = "fr|com|org|net|eu|gov|edu|info|io|be|ch|ca|uk|us|de|es|it|pt|nl|lu|ie|au|nz|bzh|paris|shop|app|tv|me|co|online|site|store|blog|xyz|top|club|live|click|link|biz|cc|ru|cn|support|help|email|page|website|" +
        "ly|gl|gd|gy|at|to|cm|icu|vip|work|buzz|cyou|sbs|cfd|zip|mov|pw|ws|so|ai|dev|cloud|tech|pro|fun|space|life|world|news|media|host|bar|lat"
    /** Une adresse écrite dans la phrase. « m.Dupont » et « etc.je » n'en sont pas, une adresse e-mail non plus. */
    private val ADDRESS = Regex("(?<![\\w@.-])(?:(?:https?://|www\\.)[^\\s»\"]+|(?:[\\p{L}\\d-]+\\.)+(?-i:$ENDINGS)(?![\\p{L}\\d@-]|\\.\\p{L})(?:/[^\\s»\"]*)?)", RegexOption.IGNORE_CASE)

    /** La recherche que demande cette phrase, ou null si elle demande autre chose. */
    fun of(goal: String): Ask? {
        val g = if (Lang.french) french else english
        val f = Folded(goal)
        var from = (g.lead.find(f.text)?.range?.last ?: -1) + 1
        var said = f.text.substring(from)
        address(goal)?.let { a -> if (GOES.containsMatchIn(said) || said.length <= Folded(a).text.length + 2) return Ask(a, site = true, address = a) }
        if (PAGE.containsMatchIn(said) || ELSE.containsMatchIn(said)) return null
        site(f, from, said)?.let { return Ask(tidy(it, g, site = true), site = true) }
        GOOGLED.find(said)?.let { return Ask(tidy(f.words(from + it.value.length until f.text.length), g)) }
        val first = g.start.find(said)
        if (first != null) {
            from += first.value.length; said = f.text.substring(from)
            g.lead.find(said)?.let { from += it.value.length; said = f.text.substring(from) }
        }
        val verb = g.search.find(said)
        val more = g.more.find(said)
        val on = g.on.findAll(said).map { it.range }.toList()
        val online = g.online.findAll(said).map { it.range }.toList()
        val clear = verb != null && (Regex("(?:^| )${g.web}(?= |$)").containsMatchIn(verb.value) || ALONE.containsMatchIn(verb.value))
        val asked = first != null || clear || (verb != null || more != null) && (on.isNotEmpty() || online.isNotEmpty()) || on.isNotEmpty() && g.noun.containsMatchIn(said)
        if (!asked) return null
        // Ce qui ne dit que « chercher sur internet » s'en va ; les morceaux qui restent, dans l'ordre : « un plombier … à Nantes »
        val gone = on + online + listOfNotNull(verb?.range?.takeIf { more == null || verb.value.length >= more.value.length })
        val parts = ArrayList<IntRange>()
        for (i in said.indices) if (gone.none { i in it }) { if (parts.lastOrNull()?.last == i - 1) parts[parts.lastIndex] = parts.last().first..i else parts.add(i..i) }
        val subject = parts.map { trim(said, it) }.filter { !it.isEmpty() }.joinToString(" ") { f.words(from + it.first..from + it.last) }
        // « Mon compte » est dans une appli, sauf « mon compte Ameli » ou « mon compte formation »
        return if (Folded(subject).text.let { g.mine.containsMatchIn(it) && !WebSites.known(it) }) null else Ask(tidy(subject, g))
    }

    /** « Faire une recherche sur les dauphins », “look up the weather” : rien d'autre ne se cherche ainsi, sauf ce que dit [ELSE]. */
    private val ALONE = Regex("(?:^| )(?:une |des )recherches?(?: |$)|^look(?:ing)? up |^(?:do|make|run|start) an? (?:quick )?search")
    /** « Voir si Marie est en ligne » : dans une messagerie. « Mettre une photo sur internet » : autre chose qu'une recherche. */
    private val ELSE = Regex("(?:^| )(?:est|suis|es|sont|etre|apparai\\w+|parai\\w+|statut|is|are|am|was|appear\\w*|status) (?:\\w+ ){0,3}(?:en ligne|online)(?: |$)|(?:^| )(?:en ligne|online) (?:sur|on|in) (?:whatsapp|messenger|facebook|instagram)|" +
        "(?:^| )(?:mettre|publier|poster|partager|envoyer|connexion|wifi|wi fi|mots? de passe|debit|vocales?|par (?:la voix|image|photo)|avec (?:une|ma|la) (?:photo|voix|image)|dans (?:mes|ma|mon|les|la|le|whatsapp|gmail|facebook|youtube|messenger|play store) ?\\w*|" +
        "sur (?:youtube|facebook|whatsapp|instagram|gmail|messenger|leboncoin|amazon|vinted|spotify|netflix|(?:mon|le|un) (?:telephone|ordinateur|pc))|" +
        "upload|post|publish|share|send|connection|wi ?fi|passwords?|voice|by (?:image|photo)|with (?:a|my) (?:photo|picture|voice|camera)|in (?:my|whatsapp|gmail|facebook|youtube|messenger)|on (?:youtube|facebook|whatsapp|instagram|messenger|amazon|ebay|spotify|netflix|my (?:phone|computer)))(?= |$)")
    /** Ce qui se fait dans la page ouverte, ou dans les réglages. */
    private val PAGE = Regex("(?:^| )(?:cette page|ce site|cet onglet|en favori|favoris|historique|cookies?|this page|this site|this tab|bookmarks?|history)(?= |$)")
    private val GOES = Regex("^(?:(?:aller|va|vas|ouvre|ouvrir|accede|acceder|visite|visiter|consulte|consulter|voir|montre|affiche|afficher|cherche|chercher|trouve|trouver|(?:me |se )?connecter|go|open|visit|find|show|look|see|access|log ?in|sign ?in|search)(?: |$)|(?:sur|dans|vers|a|to|on|le site|the site|site) )")

    /** Ce qui suit « le site de », ou null. */
    private fun site(f: Folded, from: Int, said: String): String? {
        if (Lang.french) return SITE.find(said)?.let { m -> f.words(from + m.value.length until f.text.length) }
        val lead = SITE_EN.find(said)?.value?.length ?: 0
        val rest = said.substring(lead)
        val m = SITE_EN_END.find(rest) ?: SITE_EN_START.find(rest) ?: return if (Regex("^(?:web ?site|site)$").matches(rest)) "" else null
        if (NOT_A_SITE.containsMatchIn(m.groupValues[1])) return null
        return m.groups[1]!!.range.let { f.words(from + lead + it.first..from + lead + it.last) }
    }

    private fun trim(s: String, r: IntRange): IntRange {
        var a = r.first; var b = r.last
        while (a <= b && s[a] == ' ') a++
        while (b >= a && s[b] == ' ') b--
        return a..b
    }

    /** Sans les petits mots du début ni la ponctuation de la fin ; vide si rien de précis n'est dit. */
    private fun tidy(subject: String, g: Grammar, site: Boolean = false): String {
        var s = subject.trim(' ', '.', ',', ';', ':', '?', '!', '"', '«', '»', '\u00A0', '\u202F')
        while (true) {
            val f = Folded(s)
            if (g.vague.matches(f.text)) return ""
            // « Le Bon Coin » garde son article
            val m = (if (site) null else g.small.find(f.text + " ")) ?: return s.take(MOST)
            if (m.value.length >= f.text.length) return s.take(MOST)
            s = f.words(m.value.length until f.text.length)
        }
    }

    private const val MOST = 80

    /** La première adresse écrite dans ce texte, telle quelle. */
    fun address(text: String): String? = ADDRESS.find(text)?.value?.trimEnd('.', ',', ';', ')')

    /** Une adresse que Guidâge n'a pas vérifiée : un proche n'a pas à y envoyer la personne ([Helper]). */
    fun strange(text: String): Boolean = ADDRESS.findAll(text).any { m -> host(m.value)?.let { WebSites.verified(it) } != true }

    // ------------------------------------------------------------------ une démarche, sans « sur internet »

    private val TODO = Regex(
        "^(?:renouvele[rz]|refaire|demander|faire (?:une |la |ma |mes )?(?:demandes?|declarations?|renouvellement)|declarer|payer|regler|obtenir|commander|consulter|contester|contacter|joindre|(?:me |se )?connecter|acceder|aller|ouvrir|calculer|estimer|" +
            "prendre (?:un )?(?:rendez vous|rdv)|signaler|(?:m |s )?inscrire|changer (?:mon |d |l )?adresse|creer (?:mon|un) (?:compte|espace)|trouver|chercher|" +
            "renew|replace|apply|request|pay|declare|file|get|check|contact|claim|register|report|log in|sign in|find|order|change my address)(?: |$)"
    )
    private val ELSEWHERE = Regex("(?:^| )(?:photos?|photographier|scanner|scan|mails?|e mails?|messages?|sms|whatsapp|envoyer|rappels?|reveil|agenda|calendrier|notes?|imprimer|applis?|applications?|notifications?|ecran|notice|boite|emails?|texts?|send|reminders?|alarm|calendar|apps?|screen|picture)(?= |$)|" +
            // Son médecin est dans ses contacts
            "(?:^| )(?:mon|ma|mes|my) (?:medecins?|docteurs?|dentistes?|kine\\w*|infirmi\\w+|notaires?|avocats?|pharmac\\w+|doctors?|dentists?|gp|solicitors?|notary)(?= |$)")

    /** « Renouveler ma carte d'identité » : une démarche dont le site officiel est connu. Null pour tout le reste. */
    fun official(goal: String, country: String): Ask? {
        val g = if (Lang.french) french else english
        val f = Folded(goal)
        val from = (g.lead.find(f.text)?.range?.last ?: -1) + 1
        val said = f.text.substring(from)
        if (!TODO.containsMatchIn(said) || ELSEWHERE.containsMatchIn(said)) return null
        val t = WebSites.topic(said) ?: return null
        // Le médecin se réserve dans son appli, et pas sur le site de l'Assurance maladie
        if (t == WebSites.Topic.HEALTH && Regex("(?:^| )(?:rendez vous|rdv|appointment)(?: |$)").containsMatchIn(said)) return null
        return if (WebSites.official(t, country).isEmpty()) null else Ask(f.words(from until f.text.length).take(MOST))
    }

    // ------------------------------------------------------------------ une appli à installer

    /** « sur internet », « depuis le Play Store », « sur mon téléphone », à la fin de la phrase. */
    private val STORE_END = Regex(
        "(?: (?:(?:sur|dans|depuis|via|par|a partir d(?:e|u)|avec|on|onto|from|off|in|to|through|with) (?:(?:l|le|la|une?|mon|ma|ce|cette|the|my|an?|this) )*(?:internet|web|net|google|(?:google )?play(?: store)?|navigateur|browser|chrome|" +
            "(?:telephone|portable|smartphone|tablette|mobile|phone|cell ?phone|tablet|device)(?: (?:android|portable))?)|gratuit(?:e|ement)?|for free))+$"
    )
    private val INSTALL = Regex(
        "^(?:(?:re ?)?(?:telecharge[rsz]?|installe[rsz]?)|obtenir|avoir|recuperer)(?: moi)? (?:(?:l|une?|la|cette|ma|mon|le|les|des|d|de) )*(?:(?:nouvelles?|bonnes?|vraies?|autres?) )?(?:(?:applications?|applis?|apps?|apk|logiciels?)(?: (.+))?|(.+))$"
    )
    private val INSTALL_EN = Regex(
        "^(?:(?:re ?)?(?:download|install)(?:ing)?|get(?! (?:rid|back|out|into) ))(?: me)? (?:(?:the|an?|my|this|that|some|new|another|official|free|right|real) )*(?:(?:apps?|applications?|apk|software)(?: (.+))?|(.+?) (?:app|application|apk)|(.+))$"
    )
    private val CALLED = Regex("^(?:(?:qui s appelle|nommee?|appelee?|called|named|pour|for|to|de|du|des|d|of|from|by) )+")
    /** « L'application de ma banque » : son nom reste à écrire. */
    private val UNNAMED = Regex("^(?:mon|ma|mes|notre|my|our)(?: |$)")
    /** « … sur ma télé », « … sans compte Google » : elle demande plus que d'installer une appli sur ce téléphone. */
    private val MORE = Regex("(?:^| )(?:sur|dans|depuis|vers|et|sans|avec|on|onto|in|from|and|without|with|ecran|screen|a jour|updates?|up to date)(?: |$)")

    /**
     * L'appli à installer, avec les mots de la personne ; "" si elle n'en dit pas le nom, null si la demande est autre. Même « sur internet », une
     * appli ne vient que du Play Store ([GuideLibrary]) : une page peut en donner une copie piégée.
     */
    fun install(goal: String): String? {
        val f = Folded(goal)
        val from = ((if (Lang.french) french else english).lead.find(f.text)?.range?.last ?: -1) + 1
        val said = STORE_END.replace(f.text.substring(from), "")
        val m = (if (Lang.french) INSTALL else INSTALL_EN).matchEntire(said) ?: return null
        val alone = m.groups[m.groups.size - 1]
        // « Télécharger WhatsApp » se comprend sans le mot « application », « télécharger un film » non
        if (alone != null && AppCatalog.byName(alone.value) == null && !Helper.remote(alone.value)) return null
        val r = m.groups.drop(1).firstNotNullOfOrNull { it }?.range ?: return ""
        val name = said.substring(r).let { it.substring(CALLED.find("$it ")?.value?.length?.coerceAtMost(it.length) ?: 0) }
        return if (name.isEmpty() || UNNAMED.containsMatchIn(name)) "" else if (name.length > 40 || MORE.containsMatchIn(name)) null else f.words(from + r.last + 1 - name.length..from + r.last)
    }

    // ------------------------------------------------------------------ quoi écrire, et quoi reconnaître

    data class Plan(
        /** À écrire dans la barre du navigateur. Vide : la personne écrit ce qu'elle cherche. */
        val words: String,
        /** Les sites à entourer dans les résultats, ou celui où mène l'adresse. */
        val hosts: List<String> = emptyList(),
        /** [words] est une adresse : le site s'ouvre sans passer par les résultats. */
        val direct: Boolean = false,
        /** [hosts] vient de la liste vérifiée. */
        val official: Boolean = false,
        /** À dire avant de commencer, et à confirmer. */
        val care: String = ""
    )

    /** Ce que le code sait faire seul. Null : le sujet n'a rien de risqué, l'IA peut proposer mieux. */
    fun plan(a: Ask, country: String): Plan? {
        if (a.address.isNotEmpty()) return written(a.address, country)
        if (a.subject.isEmpty()) return Plan("")
        val said = a.words
        (WebSites.named(said, country) ?: WebSites.named(said.replace(Regex("^(?:les?|la|l|the) "), ""), country))?.let { return Plan(it.address, listOf(it.host), direct = true, official = true) }
        val t = WebSites.topic(said) ?: if (install(a.subject) != null) WebSites.Topic.APP else return null
        val sites = WebSites.official(t, country).map { it.host }
        return if (sites.isEmpty()) Plan(a.subject, care = t.care) else Plan(a.subject, sites, official = true)
    }

    /** L'adresse que la personne a écrite. Si elle imite un site officiel, c'est le vrai qui est proposé. */
    private fun written(address: String, country: String): Plan {
        val h = host(address) ?: return Plan(address, care = tr("Cette adresse est écrite d'une façon inhabituelle : {0}. Vérifie-la auprès d'un proche avant d'y écrire quoi que ce soit.", address))
        if (WebSites.verified(h)) return Plan(address, listOf(h), direct = true, official = true)
        if (!WebSites.lookalike(h)) return Plan(address, listOf(h), direct = true)
        val real = WebSites.topic(h.replace('.', ' ').replace('-', ' '))?.let { WebSites.official(it, country).firstOrNull() }
        return if (real != null) Plan(real.address, listOf(real.host), direct = true, official = true, care = tr("{0} n'est pas une adresse officielle. Le site officiel est {1}.", h, real.host))
            else Plan(address, listOf(h), direct = true, care = tr("Je ne connais pas l'adresse {0}. Compare-la avec celle écrite sur un papier de cet organisme, avant d'y écrire quoi que ce soit.", h))
    }

    /** Sans IA, ou si elle n'a rien trouvé de mieux : les mots de la personne. */
    fun plain(a: Ask) = Plan(if (a.site && a.subject.isNotEmpty()) tr("{0} site officiel", a.subject) else a.subject)

    /** Ce que l'IA a trouvé. [yes] : la personne veut bien que ce site lui soit montré. */
    fun found(r: WebAi.Reply, yes: Boolean) = Plan(r.words, if (yes && r.host.isNotEmpty()) listOf(r.host) else emptyList())

    /** Le site officiel n'est pas dans les résultats : son adresse s'écrit directement. */
    fun straight(p: Plan): Plan = WebSites.all.firstOrNull { it.host == p.hosts.firstOrNull() }?.let { Plan(it.address, listOf(it.host), direct = true, official = true) } ?: p

    /** Le trajet jusqu'aux résultats, dans ce navigateur. [paper] : il sera lu, et non suivi. */
    fun steps(p: Plan, browser: String, paper: Boolean = false): List<GuideStep> = listOfNotNull(
        GuideStep(Act.LOOK, say = p.care).takeIf { paper && p.care.isNotEmpty() },
        GuideStep(Act.OPEN, app = browser),
        GuideStep(Act.TAP, BAR, if (paper) "haut" else "", say = when {
            p.direct && p.official -> tr("Le site officiel est {0}. Touche la longue barre pour écrire son adresse.", p.hosts.first())
            p.direct -> tr("Touche la longue barre pour écrire l'adresse du site.")
            else -> tr("Touche la longue barre : c'est là que l'on écrit ce que l'on cherche.")
        }),
        GuideStep(Act.TYPE, BAR, text = p.words, say = if (p.words.isEmpty()) tr("Écris ce que tu cherches, en deux ou trois mots.") else ""),
        GuideStep(Act.ENTER),
        GuideStep(Act.LOOK, say = pick(p)).takeIf { paper && !p.direct },
        GuideStep(Act.END)
    )

    /** Quoi choisir dans les résultats, quand rien n'y est entouré. */
    fun pick(p: Plan): String = if (p.hosts.isEmpty()) CHOOSE
        else tr("Touche le résultat dont l'adresse est {0}. Passe les lignes « Sponsorisé » : ce sont des publicités.", p.hosts.let { h -> if (h.size > 1) tr("{0} ou {1}", h[0], h[1]) else h[0] })

    val CHOOSE: String get() = tr("Voici les résultats. Touche celui qui te convient, mais pas les lignes « Sponsorisé » : ce sont des publicités.")

    /** Les noms de la barre d'adresse, selon le navigateur. */
    private val BAR: List<String> get() = if (Lang.phone === Lang.FRENCH) BAR_FR + BAR_EN else BAR_EN + BAR_FR
    private val BAR_FR = listOf("Rechercher ou saisir une URL", "Rechercher ou saisir l'adresse Web", "Rechercher ou entrer une adresse Web", "Rechercher ou saisir une adresse", "Rechercher sur Google ou saisir une URL", "Recherchez ou saisissez une adresse Web")
    private val BAR_EN = listOf("Search or type URL", "Search or type web address", "Search or enter web address", "Search or enter address", "Search Google or type a URL", "url bar", "location bar edit text", "search box text", "omnibar text input")

    // ------------------------------------------------------------------ lire une adresse

    private val HOST = Regex("(?:[a-z\\d](?:[a-z\\d-]{0,61}[a-z\\d])?\\.)+[a-z]{2,24}")

    /**
     * Le site d'une adresse affichée, en minuscules et sans « www. ». Null si elle ne se lit pas sûrement : coupée, avec d'autres lettres que
     * les nôtres, un « @ », un port ou des chiffres à la place du nom.
     */
    fun host(shown: String): String? {
        val t = shown.trim().replace(Regex("^https?://", RegexOption.IGNORE_CASE), "")
        val h = t.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(' ').lowercase(java.util.Locale.ROOT)
        if (!HOST.matches(h) || h.split('.').any { it.startsWith("xn--") }) return null
        return h.removePrefix("www.").takeIf { '.' in it }
    }

    /** Le même site, si ce texte n'est rien d'autre qu'une adresse : « www.impots.gouv.fr - Accueil » est un titre. */
    fun whole(text: String): String? = text.trim().let { t -> if (t.any { it.isWhitespace() }) null else host(t) }

    /** Le résultat montre son adresse : « https://www.marmiton.org › recettes ». Une recherche proposée, « impots.gouv.fr mon compte », n'en est pas un. */
    fun addressed(label: String): Boolean = SHOWN.containsMatchIn(label)
    private val SHOWN = Regex("(?<![\\w.@-])(?:https?://|www\\.)[\\w-]|[\\w-]\\.[a-z]{2,24}(?:\\s*›|/\\w)", RegexOption.IGNORE_CASE)

    /** Ce qui sépare les mots d'une page. Aucun de ces signes n'existe dans une adresse. */
    private val BREAKS = Regex("[\\s\\p{Z}›»«(),|\"“”<>'’·•–—]+")
    /** Les points qu'un navigateur accepte dans une adresse, ou qui leur ressemblent. */
    private const val DOT = ".\\u3002\\uFF0E\\uFF61\\u2024"
    private val STARTS = Regex("://|^www[$DOT]", RegexOption.IGNORE_CASE)
    /** L'allure d'une adresse, même écrite avec d'autres lettres que les nôtres : « impôts-gouv.com », « impots.fr@exemple.com », « 192.168.1.1 ». */
    private val LIKE = Regex("[\\p{L}\\p{M}\\p{N}-][$DOT][\\p{L}\\p{M}][\\p{L}\\p{M}\\p{N}-]+|^(?:\\d{1,3}\\.){3}\\d{1,3}(?:[:/]|$)")
    /** « la pâte.Ajoutez », « M.Dupont » : il manque un espace. Une adresse, elle, s'affiche en minuscules. */
    private val STUCK = Regex("[^@:/]*[\\p{L}\\p{N}]\\.\\p{Lu}[\\p{Ll}\\p{M}]+")

    /** Les sites que nomme un texte de la page. [clear] : tout s'y lit. Faux s'il est coupé, ou si une adresse y est illisible : elle mène peut-être ailleurs. */
    class Named(val hosts: List<String>, val clear: Boolean)

    fun named(label: String): Named {
        var clear = label.length < GuidePhone.MAX_LABEL
        val hosts = label.split(BREAKS).mapNotNull { piece ->
            val w = piece.trimEnd('.', '…', ':', ';', '!', '?')
            if (!STARTS.containsMatchIn(w) && (!LIKE.containsMatchIn(w) || STUCK.matches(w))) return@mapNotNull null
            // « impots.gouv.fr… » : la suite du nom est cachée
            val cut = piece.drop(w.length).let { '…' in it || ".." in it } && '/' !in w.substringAfter("://")
            (if (cut) null else host(w)).also { if (it == null) clear = false }
        }
        return Named(hosts.distinct(), clear)
    }

    private val REDIRECT = Regex("^https?://[^/?#]+/(?:url|l/?)\\?(?:[^#]*&)?(?:q|url|uddg)=(https?[^&#]+)", RegexOption.IGNORE_CASE)
    /** Où mène ce lien. Google le fait parfois passer par une de ses pages : la vraie adresse est dedans. */
    fun behind(link: String): String = link.takeIf { l -> host(l)?.let(::engine) == true }?.let { REDIRECT.find(it) }?.let { m -> try { java.net.URLDecoder.decode(m.groupValues[1], "UTF-8") } catch (_: Exception) { null } } ?: link

    private val ENGINES = Regex("(?:google\\.(?:com?\\.)?[a-z]{2,3}|(?:.+\\.)?bing\\.com|duckduckgo\\.com|(?:.+\\.)?qwant\\.com|(?:.+\\.)?ecosia\\.org|(?:.+\\.)?search\\.yahoo\\.com|search\\.brave\\.com|startpage\\.com|lilo\\.org|consent\\.google\\.[a-z.]{2,6})")

    /** Une page de résultats, ou celle où Google demande pour ses cookies. */
    fun engine(host: String): Boolean = ENGINES.matches(host)

    private val AD = Regex("^(?:resultats? )?sponsorises?(?: |$)|^sponsored(?: |$)|^(?:annonces?|ads?)(?:$| (?:www|https?) )")
    /** La ligne elle-même le dit : « Crêpes pas chères Sponsorisé https://… » */
    private val IS_AD = Regex("(?:^| )(?:sponsorises?|sponsored)(?: |$)")
    private val ADS_END = Regex("^(?:masquer|hide) .*sponsor")

    /** Ce résultat est une publicité, ou rien ne permet de dire le contraire : une ligne « Sponsorisé » le précède à l'écran, ou « Masquer les résultats sponsorisés » le suit. */
    fun ad(spot: Spot, s: GuideScreen): Boolean {
        if (IS_AD.containsMatchIn(Folded(spot.label).text)) return true
        // Du haut vers le bas : vrai là où les publicités commencent, faux là où elles finissent
        val marks = s.spots.mapNotNull { b -> Folded(b.label.take(60)).text.let { w -> if (ADS_END.containsMatchIn(w)) b.zone.top to false else if (AD.containsMatchIn(w)) b.zone.top to true else null } }.sortedBy { it.first }
        val before = marks.lastOrNull { (top, starts) -> top <= if (starts) spot.zone.bottom else spot.zone.top }
        return before?.second ?: (marks.firstOrNull()?.second == false)
    }
}
