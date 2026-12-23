package com.daniel.voice

import java.net.URLEncoder
import java.text.Normalizer

/**
 * Les grands services utilisés en France : comment on les appelle à voix haute, leur paquet Android, leurs adresses,
 * et la façon de lancer une recherche dedans. Tout est pur (testé sans téléphone).
 *
 * Règle de tenue : rien n'est deviné. Un paquet vient de la page Play Store du service. Un moyen de chercher DANS
 * l'appli n'est noté que s'il est documenté, lu dans le code source de l'appli, ou déclaré par le site lui-même
 * (fichiers publics /.well-known/assetlinks.json et apple-app-site-association). Sinon [Service.ways] reste vide et
 * Daniel passe par la loupe de l'appli ([MagnifierSearch]).
 */
object AppCatalog {

    /** Façon de lancer une recherche dans une appli installée. */
    sealed interface Way {
        /** Lien ouvert dans l'appli (jamais dans le navigateur) ; « {q} » reçoit la recherche. */
        data class Link(val template: String) : Way
        /** Recherche Android classique (ACTION_SEARCH). */
        data object Search : Way
        /** Texte partagé à l'appli, qui le cherche aussitôt (ACTION_SEND). */
        data object Send : Way
    }

    /** Ce que fait le service, quand cela change la façon de comprendre la phrase. */
    enum class Kind {
        OTHER, MUSIC, VIDEO, CHAT, MAPS, SOCIAL, SHOP;

        /** « mets », « joue », « écoute » n'ont de sens que sur ces applis (« mets une annonce sur Leboncoin » veut dire publier). */
        val plays: Boolean get() = this == MUSIC || this == VIDEO
    }

    data class Service(
        val key: String,
        val name: String,
        val kind: Kind,
        /** Autres façons de le dire, et ce que la dictée en écrit parfois (accents, espaces et majuscules ne comptent pas). */
        val spoken: List<String>,
        /** Paquets Android, du plus courant au moins courant (version « Lite » en dernier). */
        val pkgs: List<String>,
        /** Domaines du service, avec un début de chemin si besoin (« google.com/maps »). */
        val domains: List<String>,
        val site: String,
        /** Recherche dans l'appli, vérifiée. Vide : on passe par la loupe. */
        val ways: List<Way> = emptyList(),
        /** Recherche sur le site quand l'appli n'est pas là. null et aucun lien https dans [ways] : on ouvre l'accueil. */
        val siteSearch: String? = null,
        /** Applis de cartes : lien documenté qui mène à cette destination. */
        val route: String? = null
    )

    val SERVICES = listOf(
        Service(
            "youtube", "YouTube", Kind.VIDEO, listOf("yt", "youtub"),
            listOf("com.google.android.youtube"), listOf("youtube.com", "youtu.be"), "https://www.youtube.com",
            listOf(Way.Search, Way.Link("https://www.youtube.com/results?search_query={q}"))
        ),
        Service(
            "youtube_music", "YouTube Music", Kind.MUSIC, listOf("youtube musique", "yt music", "yt musique"),
            listOf("com.google.android.apps.youtube.music"), listOf("music.youtube.com"), "https://music.youtube.com",
            listOf(Way.Link("https://music.youtube.com/search?q={q}"))
        ),
        Service(
            "facebook", "Facebook", Kind.SOCIAL, listOf("fb", "facebook lite"),
            listOf("com.facebook.katana", "com.facebook.lite"), listOf("facebook.com", "fb.com", "fb.watch"), "https://www.facebook.com",
            siteSearch = "https://www.facebook.com/search/top/?q={q}"
        ),
        Service(
            "messenger", "Messenger", Kind.CHAT, listOf("facebook messenger", "messenger facebook"),
            listOf("com.facebook.orca"), listOf("messenger.com", "m.me"), "https://www.messenger.com"
        ),
        Service(
            "leboncoin", "Leboncoin", Kind.SHOP, listOf("bon coin"),
            listOf("fr.leboncoin"), listOf("leboncoin.fr"), "https://www.leboncoin.fr",
            listOf(Way.Link("https://www.leboncoin.fr/recherche?text={q}"))
        ),
        Service(
            "instagram", "Instagram", Kind.SOCIAL, listOf("insta", "insta gramme", "instagram lite"),
            listOf("com.instagram.android", "com.instagram.lite"), listOf("instagram.com"), "https://www.instagram.com"
        ),
        Service(
            "tiktok", "TikTok", Kind.SOCIAL, listOf("tic toc", "tik toc", "tiktok lite"),
            listOf("com.zhiliaoapp.musically", "com.zhiliaoapp.musically.go"), listOf("tiktok.com"), "https://www.tiktok.com",
            siteSearch = "https://www.tiktok.com/search?q={q}"
        ),
        Service(
            "whatsapp", "WhatsApp", Kind.CHAT, listOf("watsap", "watsapp", "whatsap", "watts app", "what s up", "whatsapp business", "wa business"),
            listOf("com.whatsapp", "com.whatsapp.w4b"), listOf("whatsapp.com", "wa.me"), "https://www.whatsapp.com"
        ),
        Service(
            "snapchat", "Snapchat", Kind.CHAT, listOf("snap"),
            listOf("com.snapchat.android"), listOf("snapchat.com"), "https://www.snapchat.com"
        ),
        Service(
            "x", "X", Kind.SOCIAL, listOf("twitter", "x twitter", "reseau x"),
            listOf("com.twitter.android"), listOf("x.com", "twitter.com"), "https://x.com",
            siteSearch = "https://x.com/search?q={q}"
        ),
        Service(
            "pinterest", "Pinterest", Kind.SOCIAL, emptyList(),
            listOf("com.pinterest"), listOf("pinterest.com", "pinterest.fr", "pin.it"), "https://www.pinterest.com",
            siteSearch = "https://www.pinterest.com/search/pins/?q={q}"
        ),
        Service(
            "linkedin", "LinkedIn", Kind.SOCIAL, emptyList(),
            listOf("com.linkedin.android"), listOf("linkedin.com"), "https://www.linkedin.com",
            siteSearch = "https://www.linkedin.com/search/results/all/?keywords={q}"
        ),
        Service(
            "amazon", "Amazon", Kind.SHOP, listOf("amazone", "amazon shopping"),
            listOf("com.amazon.mShop.android.shopping"), listOf("amazon.fr", "amazon.com"), "https://www.amazon.fr",
            siteSearch = "https://www.amazon.fr/s?k={q}"
        ),
        Service(
            "vinted", "Vinted", Kind.SHOP, emptyList(),
            listOf("fr.vinted"), listOf("vinted.fr"), "https://www.vinted.fr",
            listOf(Way.Link("https://www.vinted.fr/catalog?search_text={q}"))
        ),
        Service(
            "ebay", "eBay", Kind.SHOP, listOf("i bay"),
            listOf("com.ebay.mobile"), listOf("ebay.fr", "ebay.com"), "https://www.ebay.fr",
            listOf(Way.Link("https://www.ebay.fr/sch/items/?_nkw={q}"))
        ),
        Service(
            "aliexpress", "AliExpress", Kind.SHOP, listOf("allez express"),
            listOf("com.alibaba.aliexpresshd"), listOf("aliexpress.com"), "https://www.aliexpress.com",
            siteSearch = "https://www.aliexpress.com/wholesale?SearchText={q}"
        ),
        Service(
            "temu", "Temu", Kind.SHOP, listOf("temou"),
            listOf("com.einnovation.temu"), listOf("temu.com"), "https://www.temu.com",
            siteSearch = "https://www.temu.com/search_result.html?search_key={q}"
        ),
        Service(
            "spotify", "Spotify", Kind.MUSIC, listOf("spotify lite"),
            listOf("com.spotify.music", "com.spotify.lite"), listOf("open.spotify.com", "spotify.com"), "https://open.spotify.com",
            listOf(Way.Link("https://open.spotify.com/search/{q}"))
        ),
        Service(
            "deezer", "Deezer", Kind.MUSIC, emptyList(),
            listOf("deezer.android.app", "deezer.android.app.nobilling"), listOf("deezer.com"), "https://www.deezer.com",
            listOf(Way.Link("deezer://www.deezer.com/search/{q}"), Way.Link("https://www.deezer.com/search/{q}"))
        ),
        Service(
            "netflix", "Netflix", Kind.VIDEO, emptyList(),
            listOf("com.netflix.mediaclient"), listOf("netflix.com"), "https://www.netflix.com",
            listOf(Way.Link("https://www.netflix.com/search?q={q}"))
        ),
        Service(
            "maps", "Google Maps", Kind.MAPS, listOf("maps", "google map"),
            listOf("com.google.android.apps.maps"), listOf("maps.google.com", "google.com/maps", "google.fr/maps", "maps.app.goo.gl"),
            "https://www.google.com/maps",
            listOf(Way.Link("https://www.google.com/maps/search/?api=1&query={q}")),
            route = "https://www.google.com/maps/dir/?api=1&destination={q}&dir_action=navigate"
        ),
        Service(
            "waze", "Waze", Kind.MAPS, emptyList(),
            listOf("com.waze"), listOf("waze.com"), "https://www.waze.com",
            listOf(Way.Link("https://waze.com/ul?q={q}")),
            route = "https://waze.com/ul?q={q}"   // « navigate=yes » n'est documenté qu'avec des coordonnées
        ),
        Service(
            "play_store", "Play Store", Kind.OTHER, listOf("google play store", "google play", "magasin d applications"),
            listOf("com.android.vending"), listOf("play.google.com"), "https://play.google.com/store",
            listOf(Way.Link("https://play.google.com/store/search?q={q}&c=apps"))
        ),
        Service(
            "booking", "Booking", Kind.OTHER, listOf("booking point com", "bookingcom"),
            listOf("com.booking"), listOf("booking.com"), "https://www.booking.com",
            listOf(Way.Link("https://www.booking.com/searchresults.html?ss={q}"))
        ),
        Service(
            "airbnb", "Airbnb", Kind.OTHER, listOf("air b and b"),
            listOf("com.airbnb.android"), listOf("airbnb.fr", "airbnb.com"), "https://www.airbnb.fr",
            listOf(Way.Link("https://www.airbnb.fr/s/{q}/homes"))
        ),
        Service(
            "doctolib", "Doctolib", Kind.OTHER, listOf("docto libre"),
            listOf("fr.doctolib.www"), listOf("doctolib.fr"), "https://www.doctolib.fr"
        ),
        Service(
            "sncf", "SNCF Connect", Kind.OTHER, listOf("sncf", "oui sncf"),
            listOf("com.vsct.vsc.mobile.horaireetresa.android"), listOf("sncf-connect.com"), "https://www.sncf-connect.com"
        ),
        Service(
            "uber_eats", "Uber Eats", Kind.OTHER, listOf("uber eat", "uber it", "uber its"),
            listOf("com.ubercab.eats"), listOf("ubereats.com"), "https://www.ubereats.com",
            listOf(Way.Link("https://www.ubereats.com/search?q={q}"))
        ),
        Service(
            "wikipedia", "Wikipédia", Kind.OTHER, listOf("wiki"),
            listOf("org.wikipedia"), listOf("wikipedia.org"), "https://fr.wikipedia.org",
            listOf(Way.Send), siteSearch = "https://fr.wikipedia.org/w/index.php?search={q}"
        ),
        Service(
            "reddit", "Reddit", Kind.SOCIAL, listOf("redit"),
            listOf("com.reddit.frontpage"), listOf("reddit.com"), "https://www.reddit.com",
            siteSearch = "https://www.reddit.com/search?q={q}"
        ),
        Service(
            "twitch", "Twitch", Kind.VIDEO, emptyList(),
            listOf("tv.twitch.android.app"), listOf("twitch.tv"), "https://www.twitch.tv",
            listOf(Way.Link("https://www.twitch.tv/search?term={q}"))
        ),
        Service(
            "google", "Google", Kind.OTHER, emptyList(),
            listOf("com.google.android.googlequicksearchbox"), listOf("google.com", "google.fr"), "https://www.google.com",
            siteSearch = "https://www.google.com/search?q={q}"
        ),
    )

    // ------------------------------------------------------------------ noms

    /** Minuscules, sans accents ni ponctuation ; l'apostrophe devient une espace (« l'appli » -> « l appli »). */
    fun words(s: String): String = TextUtil.norm(s).replace("'", " ").replace(SPACES, " ").trim()

    /** Le nom sans aucune espace : « le bon coin », « You Tube » et « what's app » deviennent « leboncoin », « youtube », « whatsapp ». */
    fun compact(s: String): String = words(s).replace(" ", "")

    private val SPACES = Regex("\\s+")
    private val ARTICLE = Regex("^(?:le|la|les|l|un|une|mon|ma|mes) ")
    private val APP_LEAD = Regex("^(?:(?:l|mon|ma|une|la|cette|mes|les) )?(?:applications?|applis?|apps?)(?: (?:de la|de l|de|du|des|d|pour)(?= ))? ")

    /** La phrase dit-elle clairement « l'appli … » ? */
    fun saysApp(words: String): Boolean = APP_LEAD.containsMatchIn("$words ")

    /** Sans « l'appli » ni l'article du début, s'il reste quelque chose (« la météo » -> « meteo », « l appli de musique » -> « musique »). */
    fun bare(words: String): String {
        val w = APP_LEAD.replace(words, "").ifBlank { words }
        return ARTICLE.replace(w, "").ifBlank { w }
    }

    private val byCompact: Map<String, Service> = buildMap {
        SERVICES.forEach { s -> (listOf(s.name) + s.spoken).forEach { put(compact(it), s) } }
    }

    /** Noms d'un seul mot, assez longs pour accepter une lettre de travers. Jamais « Google … » : Google Pay n'est pas Google Play. */
    private val fuzzy: Map<String, Service> =
        SERVICES.filter { ' ' !in it.name && it.key != "google" }.associateBy { compact(it.name) }.filterKeys { it.length >= 6 }

    /**
     * Le service nommé, ou null. La phrase doit être le nom entier : une phrase qui contient seulement un nom ne compte pas.
     * Une lettre de travers passe dans un nom assez long (« pinterst »).
     */
    fun byName(said: String): Service? {
        val w = words(said)
        if (w.isEmpty() || w.length > 40) return null
        val tries = listOf(w, bare(w)).distinct()
        return tries.firstNotNullOfOrNull { byCompact[it.replace(" ", "")] }
            // Un seul mot : « Leboncoin à » n'est pas un nom mal dit, c'est le début de « Leboncoin à Lyon »
            ?: tries.filter { ' ' !in it }.firstNotNullOfOrNull { c -> fuzzy.entries.firstOrNull { closeEnough(c, it.key) }?.value }
    }

    /** Même première lettre et au plus une lettre d'écart (deux dans un nom de dix lettres ou plus) ; jamais sur un nom court. */
    fun closeEnough(a: String, b: String): Boolean {
        val short = minOf(a.length, b.length)
        if (short < 6 || a[0] != b[0]) return false
        val max = if (short >= 10) 2 else 1
        return kotlin.math.abs(a.length - b.length) <= max && TextUtil.levenshtein(a, b) <= max
    }

    fun byPackage(pkg: String): Service? = SERVICES.firstOrNull { pkg in it.pkgs }

    fun byKey(key: String): Service = SERVICES.first { it.key == key }

    /** Le service auquel appartient cette adresse (le domaine le plus précis gagne : music.youtube.com avant youtube.com). */
    fun byUrl(url: String): Service? {
        val rest = url.trim().lowercase().substringAfter("://").substringBefore('#').substringBefore('?')
        val host = rest.substringBefore('/').substringAfter('@').substringBefore(':').removePrefix("www.")
        if (host.isEmpty()) return null
        val path = "/" + rest.substringAfter('/', "")
        return SERVICES.flatMap { s -> s.domains.map { it to s } }
            .filter { (d, _) ->
                val dh = d.substringBefore('/')
                val dp = d.substringAfter('/', "")
                (host == dh || host.endsWith(".$dh")) && (dp.isEmpty() || path == "/$dp" || path.startsWith("/$dp/"))
            }
            .maxByOrNull { it.first.length }?.second
    }

    // ------------------------------------------------------------------ adresses

    fun encode(q: String): String = URLEncoder.encode(q.trim(), "UTF-8").replace("+", "%20")

    fun fill(template: String, q: String): String = template.replace("{q}", encode(q))

    /** Page de recherche du site, ou null si son format n'est pas connu. */
    fun siteSearchUrl(s: Service, q: String): String? =
        (s.siteSearch ?: s.ways.filterIsInstance<Way.Link>().map { it.template }.firstOrNull { it.startsWith("https://") })
            ?.let { fill(it, q) }

    private val SPOKEN_TLD = setOf(
        "fr", "com", "org", "net", "eu", "be", "ch", "ca", "lu", "re", "io", "info", "tv", "co", "app", "dev", "me", "uk",
        "de", "es", "it", "pt", "nl", "us", "biz", "pro", "shop", "store", "online", "site", "ai", "bzh", "paris", "corsica", "alsace"
    )
    private val HOST = Regex("^(?:https?://)?((?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\.)+)([a-z]{2,24})(?::\\d+)?(/\\S*)?$")

    /**
     * L'adresse dite ou écrite, ou null si cela n'y ressemble pas : « marmiton point org » -> « https://marmiton.org »,
     * « www.impots.gouv.fr » -> « https://www.impots.gouv.fr ». Un point dit à voix haute n'est accepté que devant une fin d'adresse
     * connue : « un point fort » n'est pas une adresse.
     */
    fun address(said: String): String? {
        val t = said.trim().trimEnd('.', ',', '!', '?', ' ')
        if (t.isEmpty() || t.length > 200 || t.contains('@')) return null
        val plain = Normalizer.normalize(t, Normalizer.Form.NFD).replace(MARKS, "")
        val typed = plain.contains(Regex("\\S\\.\\S")) && !plain.contains(' ')
        val s = (if (typed) plain else plain
            .replace(Regex("(?i)\\s+(?:point|dot)\\s+"), ".")
            .replace(Regex("\\s*\\.\\s*"), ".")
            .replace(Regex("(?i)\\s+(?:slash|barre oblique)\\s+"), "/")
            .replace(Regex("(?i)\\s+tiret\\s+"), "-")
            .replace(Regex("(?i)^(?:3|trois) w\\b|^w ?w ?w\\b"), "www")
            .replace(SPACES, ""))
        val host = s.substringAfter("://").substringBefore('/')
        val lower = if (s.contains("://")) s.substringBefore("://").lowercase() + "://" + host.lowercase() + s.substringAfter("://").removePrefix(host)
        else host.lowercase() + s.removePrefix(host)
        val m = HOST.find(lower) ?: return null
        if (!typed && m.groupValues[2] !in SPOKEN_TLD) return null
        return if (lower.startsWith("http")) lower else "https://$lower"
    }

    private val MARKS = "\\p{InCombiningDiacriticalMarks}+".toRegex()

    // ------------------------------------------------------------------ « cherche … sur … »

    /** Où l'on demande de chercher. */
    enum class Where { APP, SITE, WEB, MAP }

    /** Ce que demande le verbe : chercher (« cherche »), voir (« regarde »), ou lancer la lecture (« mets », « joue »). */
    enum class Verb { FIND, SHOW, PLAY }

    /** Ce que l'utilisateur a demandé : « cherche [query] sur [place] ». */
    data class Ask(
        /** Mots d'origine (accents et majuscules gardés), sans l'article du début ; vide si rien n'a été précisé. */
        val query: String,
        /** Nom de l'appli tel que dit, sans « l'appli » ni « le site de ». */
        val place: String,
        val where: Where = Where.APP,
        val verb: Verb = Verb.FIND,
        /** « mes messages », « mon profil », « la télé » : rien à chercher, il suffit d'ouvrir l'appli (ou de laisser faire l'IA). */
        val openOnly: Boolean = false
    )

    /**
     * Texte normalisé dont chaque lettre sait d'où elle vient : on reconnaît sans accents ni ponctuation,
     * puis on rend les mots d'origine.
     */
    internal class Aligned(private val raw: String) {
        val text: String
        private val origin: IntArray
        /** Mots de [text] (positions). */
        val tokens: List<IntRange>

        init {
            val sb = StringBuilder()
            val from = ArrayList<Int>()
            raw.forEachIndexed { i, ch ->
                val base = when (ch) {
                    'œ', 'Œ' -> "oe"
                    'æ', 'Æ' -> "ae"
                    else -> Normalizer.normalize(ch.lowercase(), Normalizer.Form.NFD).filter { it in 'a'..'z' || it in '0'..'9' }
                }
                when {
                    base.isNotEmpty() -> base.forEach { sb.append(it); from.add(i) }
                    Character.getType(ch) == Character.NON_SPACING_MARK.toInt() -> {}
                    sb.isNotEmpty() && sb.last() != ' ' -> { sb.append(' '); from.add(i) }
                }
            }
            if (sb.isNotEmpty() && sb.last() == ' ') { sb.setLength(sb.length - 1); from.removeAt(from.size - 1) }
            text = sb.toString()
            origin = from.toIntArray()
            tokens = Regex("\\S+").findAll(text).map { it.range }.toList()
        }

        fun word(i: Int): String = text.substring(tokens[i])

        /** Mots [from]..[to] (compris) tels qu'ils ont été dits. */
        fun raw(from: Int, to: Int): String =
            if (from > to || from !in tokens.indices || to !in tokens.indices) ""
            else raw.substring(origin[tokens[from].first], origin[tokens[to].last] + 1).trim()

        fun raw(r: IntRange): String = if (r.isEmpty()) "" else raw.substring(origin[r.first], origin[r.last] + 1).trim()

        /** Premier mot qui commence à [pos] ou après. */
        fun tokenAt(pos: Int): Int = tokens.indexOfFirst { it.first >= pos }.let { if (it < 0) tokens.size else it }
    }

    private const val POLITE = "(?:(?:s il te plait|stp|daniel|est ce que tu peux|est ce que tu pourrais|tu peux|tu pourrais|peux tu|pourrais tu|" +
        "je veux que tu|je voudrais que tu|j aimerais que tu|va|vas y|me|m) )*"
    private const val ME = "(?: moi| nous)?"
    private const val FIND = "(?:re)?cherche[rsz]?$ME|(?:re)?trouve[rsz]?$ME|(?:fais|faire|lance|lancer)$ME une (?:petite )?recherche|" +
        "je (?:re)?cherche|(?:je (?:veux|voudrais)|j aimerais) (?:re)?(?:chercher|trouver|acheter)|est ce qu il y a|y a t il"
    private const val SHOW = "regarde[rsz]?$ME|montre[rsz]?$ME|affiche[rsz]?$ME|fais moi voir|je (?:veux|voudrais) (?:voir|regarder)|voir"
    private const val PLAY = "mets$ME|met$ME|mettre$ME|joue[rsz]?$ME|ecoute[rsz]?$ME|lance[rsz]?$ME|passe$ME|fais moi ecouter|je (?:veux|voudrais) (?:ecouter|entendre)"
    private const val OPEN = "ouvre[rsz]?$ME|ouvrir|lance[rsz]?$ME|demarre[rsz]?$ME|va sur|va dans|aller sur|vas sur"

    private val LEAD = Regex("^$POLITE(?:($FIND)|($SHOW)|($PLAY))(?= |$)")
    /** « ouvre YouTube et cherche des chats », « va sur Leboncoin chercher un vélo ». */
    private val OPEN_THEN = Regex("^$POLITE(?:$OPEN) (.+?)(?: (?:et|pour|puis)(?: tu| y| m y| me)?)? (?:($FIND)|($SHOW)|($PLAY)) (.+)$")
    /** « ouvre la chaîne YouTube de Squeezie », « va sur la page Facebook de la mairie ». */
    private val PAGE_OF = Regex("^$POLITE(?:(?:$OPEN|$SHOW|$FIND) )?(?:la page|le profil|le compte|la chaine|les videos|les photos) (.+?) (?:de|du|des|d) (.+)$")

    private val PREPOSITIONS = setOf("sur", "dans", "avec", "via", "chez", "depuis")
    private val SITE_LEAD = Regex("^(?:le |la |un )?(?:site web|site internet|site officiel|page web|site)(?: (?:de la|de l|de|du|des|d)(?= ))? ")
    private val WEB = setOf("internet", "l internet", "google", "le web", "web", "le net", "net", "la toile", "google search")
    private val MAP = setOf("la carte", "une carte", "carte", "le plan", "un plan")

    /** Ces mots ne désignent jamais une appli dans « cherche … sur … ». */
    private val NOT_PLACES = setOf(
        "telephone", "le telephone", "mon telephone", "portable", "mon portable", "l ecran", "ecran", "la page", "cette page",
        "parametres", "les parametres", "reglages", "les reglages", "pause", "silencieux", "vibreur"
    )

    /** « le son », « en pause », « les notifications » : un réglage de l'appli, pas une recherche. */
    private val CONTROL = Regex(
        "^(?:(?:(?:le|du) )?(?:son|volume)(?: (?:plus|moins|a|au|en|fort|bas|max\\w*|min\\w*)\\b.*)?|(?:plus|moins) de (?:son|volume)|la suite|" +
            "(?:(?:la |le |l |ma |mon )?(?:video|musique|chanson|film|serie|episode|titre|morceau|son|tout) )?(?:(?:en|sur|le) )?(?:pause|plein ecran|sourdine|muet|boucle|arriere plan)|" +
            "(?:la |le |l )?(?:video|musique|chanson|episode|titre|morceau) (?:suivante?|precedente?)|" +
            "(?:(?:les|mes|la|une) )?notifications?\\b.*|(?:les|mes|des|un|une|l|le) (?:parametres?|reglages?|options?)\\b.*|parametres?|reglages?|options?|" +
            "(?:(?:le|en) )?mode (?:sombre|clair|nuit|jour|prive|incognito|avion|silencieux|hors (?:ligne|connexion)|economie|voiture|enfants?|cinema)\\b.*)$"
    )
    /** « l'itinéraire vers Lyon » sur une carte n'est pas un lieu à chercher (« un trajet Paris Lyon » sur SNCF Connect, si). */
    private val ROUTE = Regex("^(?:(?:l|un|le) )?(?:itineraire|trajet|chemin)\\b.*$")

    private val OPEN_ONLY = Regex(
        "^(?:mes|mon|ma|nos|notre|les|le|la|l|des|un|une) (?:derniers? |dernieres? |nouveaux? |nouvelles? |prochaine?s? |anciens? |premiers? |premieres? |deuxieme |seconde? |troisieme )?" +
            "(?:messages?|mails?|e ?mails?|conversations?|discussions?|commandes?|colis|achats?|ventes?|annonces?|favoris|profil|compte|page|" +
            "historique|abonnements?|playlists?|listes?|panier|reservations?|rendez vous|billets?|voyages?|livraisons?|amis?|" +
            "statuts?|story|stories|fil|fil d actualite|actualites?|actus?|infos?|nouvelles|nouveautes?|meteo|previsions?|programmes?|tele|television|direct|live|" +
            "offres?|promos?|promotions?|bonnes affaires|films?|series?|emissions?|episodes?|podcasts?|photos?|videos?)" +
            "(?: (?:recente?s?|non lu(?:e?s)?|recu(?:e?s)?|en cours|d hier|d aujourd hui|du jour|de la semaine|de demain))?$|^(?:si|ce que|ce qu) .+$"
    )

    private val ANY_MUSIC = Regex(
        "^(?:(?:de la|la|une|un peu de|des|du|ma|mes|quelques) )?(?:musiques?|chansons?|son|morceaux?|playlists?)$|^(?:quelque chose|n importe quoi|ce que tu veux)$"
    )

    /** « de la musique », « quelque chose » : aucun titre précis, l'appli choisit. */
    fun isAnyMusic(q: String): Boolean = ANY_MUSIC.matches(words(q))

    /**
     * Comprend « cherche vélo sur Leboncoin », « trouve sur Vinted des chaussures », « ouvre YouTube et mets Stromae »…
     * [placeKind] dit si un nom est une appli connue (et de quel genre), ou null. Renvoie null dès qu'un doute existe :
     * « mets la musique sur pause », « cherche mes clés sur la table », « regarde la télé sur la 2 » ne sont pas des recherches dans une appli.
     */
    fun searchRequest(raw: String, placeKind: (String) -> Kind? = { byName(it)?.kind }): Ask? {
        val a = Aligned(withoutPolite(raw))
        OPEN_THEN.find(a.text)?.let { m ->
            val place = a.raw(m.groups[1]!!.range)
            build(a.raw(m.groups[5]!!.range), place, verbOf(m, 2), placeKind)?.let { return it }
        }
        PAGE_OF.find(a.text)?.let { m ->
            val s = byName(m.groupValues[1])
            if (s != null && (s.kind == Kind.SOCIAL || s.kind == Kind.VIDEO)) return Ask(clean(a.raw(m.groups[2]!!.range), s.kind), s.name, verb = Verb.SHOW)
        }
        val lead = LEAD.find(a.text) ?: return null
        val verb = verbOf(lead, 1)
        val first = a.tokenAt(lead.range.last + 1)
        val last = a.tokens.size - 1
        if (first > last) return null

        // « cherche sur Leboncoin un vélo » : l'appli d'abord, le nom le plus long possible
        if (a.word(first) in PREPOSITIONS && first < last) {
            for (end in minOf(last, first + 7) downTo first + 1) {
                val place = a.raw(first + 1, end)
                build(a.raw(end + 1, last), place, verb, placeKind)?.let { return it }
                if (byName(place) != null) return null   // refusé dans Google Maps : ne pas relire « Google » suivi de « Maps »
            }
        }
        // « cherche un vélo sur Leboncoin » : on part de la fin (« un tuto sur Facebook sur YouTube »)
        for (p in last - 1 downTo first + 1) {
            if (a.word(p) !in PREPOSITIONS) continue
            build(a.raw(first, p - 1), a.raw(p + 1, last), verb, placeKind)?.let { return it }
            if (byName(a.raw(p + 1, last)) != null) return null
            // « cherche un vélo sur Leboncoin à Lyon » : la suite complète la recherche (grands services seulement)
            for (end in minOf(last - 1, p + 4) downTo p + 1) {
                val place = a.raw(p + 1, end)
                if (byName(place) == null) continue
                build(a.raw(first, p - 1) + " " + a.raw(end + 1, last), place, verb, placeKind)?.let { return it }
            }
        }
        return null
    }

    private val POLITE_END = Regex(" (?:s il te plait|s il vous plait|stp|svp|merci|daniel|maintenant|tout de suite)$")

    /** « … s'il te plaît » n'est pas dans la recherche. « Ouvre Daniel » garde son nom : il ne resterait que le verbe. */
    fun withoutPoliteEnd(raw: String): String {
        var left = raw
        while (true) {
            val a = Aligned(left)
            val m = POLITE_END.find(a.text) ?: return left
            val last = a.tokenAt(m.range.first) - 1
            if (last == 0 && m.value == " daniel") return left
            left = a.raw(0, last)
        }
    }

    private val POLITE_START = Regex("^(?:(?:s il te plait|s il vous plait|stp|svp|(?:dis |ok |he |hey |eh )?daniel|alors|euh|vas y) )+(?=\\S)")

    /** Sans les mots de politesse du début ni de la fin : « Daniel, ouvre YouTube s'il te plaît » -> « ouvre YouTube ». */
    fun withoutPolite(raw: String): String {
        val left = withoutPoliteEnd(raw)
        val a = Aligned(left)
        val m = POLITE_START.find(a.text) ?: return left
        return a.raw(a.tokenAt(m.range.last + 1), a.tokens.size - 1)
    }

    private fun verbOf(m: MatchResult, firstGroup: Int): Pair<Verb, Boolean> {
        val find = m.groups[firstGroup]?.value
        return when {
            find != null -> Verb.FIND to (find.contains(" une ") && find.endsWith("recherche"))
            m.groups[firstGroup + 1] != null -> Verb.SHOW to false
            else -> Verb.PLAY to false
        }
    }

    private fun build(rawQuery: String, rawPlace: String, verb: Pair<Verb, Boolean>, placeKind: (String) -> Kind?): Ask? {
        val (v, noun) = verb
        var place = rawPlace
        var where = Where.APP
        val said = words(rawPlace)
        when {
            said in WEB -> where = Where.WEB
            said in MAP -> where = Where.MAP
            said in NOT_PLACES -> return null
            SITE_LEAD.containsMatchIn("$said ") -> { where = Where.SITE; place = after(rawPlace, SITE_LEAD) }
            // « mes photos », « mon agenda » : le contenu du téléphone, pas une appli (« mon appli de musique » en est une)
            CONTENT.containsMatchIn(said) && !saysApp(said) -> return null
        }
        if (where == Where.WEB || where == Where.MAP) {
            if (v == Verb.PLAY) return null
            return Ask(clean(rawQuery, Kind.OTHER, noun || where == Where.WEB), place, where)
        }
        if (place.isBlank()) return null
        val kind = placeKind(place) ?: address(place)?.let { byUrl(it) }?.let { place = it.name; it.kind }
            ?: if (where == Where.SITE && rawQuery.isNotBlank()) Kind.OTHER else return null
        if (v == Verb.PLAY && !kind.plays) return null
        val q = words(rawQuery)
        val anyMusic = kind == Kind.MUSIC && isAnyMusic(q)
        if (!anyMusic && (CONTROL.matches(q) || (kind == Kind.MAPS && ROUTE.matches(q)))) return null
        val openOnly = !anyMusic && OPEN_ONLY.matches(q)
        return Ask(if (openOnly) rawQuery.trim() else clean(rawQuery, kind, noun), place, where, v, openOnly)
    }

    private val CONTENT = Regex("^(?:mes|mon|ma|nos|notre|ton|ta|tes|ce|cette) ")

    /** « le site de Facebook » -> « Facebook ». */
    fun withoutSite(name: String): String = if (SITE_LEAD.containsMatchIn(words(name) + " ")) after(name, SITE_LEAD) else name

    /** Ce qui suit [lead] dans la phrase d'origine. */
    private fun after(raw: String, lead: Regex): String {
        val a = Aligned(raw)
        val m = lead.find(a.text + " ") ?: return raw
        return a.raw(a.tokenAt(m.range.last + 1), a.tokens.size - 1)
    }

    private const val OF = "(?: (?:de la|de l|de|du|des|d|avec|par)(?= ))?"
    private val QUESTION_LEAD = Regex("^(?:s il y a|s il y en a|si il y a|s ils ont) ")
    private val NOUN_LEAD = Regex("^(?:sur|pour|de la|de l|de|des|du|d) ")
    private val PROFILE_LEAD = Regex("^(?:le profil|la page|le compte|la chaine|la boutique)$OF ")
    private const val MUSIC_NOUN = "(?:musiques?|chansons?|morceaux?|titres?|artiste|groupe|chanteuse|chanteur|album)"
    private val MUSIC_LEAD = Regex("^(?:de la|la|les|le|l|une|des|un|du) $MUSIC_NOUN$OF |^$MUSIC_NOUN (?:de la|de l|de|du|des|d|par) ")
    private val CHAT_LEAD = Regex("^(?:(?:le|les|la|l|mes|mon|ma|un|des) )?(?:derniers? |derniere )?(?:messages?|conversations?|discussions?|echanges?)$OF ")
    private val INDEFINITE = Regex("^(?:une|un|des|du|de la|de l) ")
    private val DEFINITE = Regex("^(?:les|le|la|l) ")

    /** Enlève ce qui gêne une recherche : « une recette de crêpes » -> « recette de crêpes », « la chanson Formidable » -> « Formidable ». */
    internal fun clean(rawQuery: String, kind: Kind, afterNoun: Boolean = false): String {
        var q = rawQuery.trim().trim(',', ' ')
        fun strip(r: Regex, keepIfName: Boolean = false) {
            val a = Aligned(q)
            val m = r.find(a.text) ?: return
            // Un article écrit avec une majuscule fait partie du nom : « Du Bellay », « Un homme debout »
            if (keepIfName && q.first().isUpperCase()) return
            val rest = a.raw(a.tokenAt(m.range.last + 1), a.tokens.size - 1)
            if (rest.isNotBlank()) q = rest
        }
        if (q.isEmpty()) return q
        strip(QUESTION_LEAD)
        if (afterNoun) strip(NOUN_LEAD, keepIfName = true)
        strip(PROFILE_LEAD)
        if (kind == Kind.MUSIC && !isAnyMusic(q)) strip(MUSIC_LEAD, keepIfName = true)
        if (kind == Kind.CHAT) strip(CHAT_LEAD)
        if (!isAnyMusic(q)) strip(INDEFINITE, keepIfName = true)
        // « regarde les vélos sur Leboncoin » : une annonce ne contient pas forcément « les »
        if (kind == Kind.SHOP) strip(DEFINITE, keepIfName = true)
        return q
    }
}
