package com.daniel.voice

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.MediaStore
import android.provider.Telephony
import android.telecom.TelecomManager
import java.text.Collator
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Ce qu'Android dit qu'une appli sait faire. */
enum class AppRole { BROWSER, MAIL, SMS, MAPS, MUSIC, SEARCH }

/** Comment Daniel cherche dans une appli. */
enum class SearchBy {
    /** Par un lien ou une recherche que l'appli accepte. */
    DIRECT,
    /** En touchant sa loupe : il faut le contrôle de l'écran. */
    MAGNIFIER,
    /** Rien ne dit que cette appli a une recherche. */
    NONE
}

/** Une appli installée qu'on peut lancer. */
data class InstalledApp(
    val label: String,
    val pkg: String,
    /** Catégorie Android (ApplicationInfo.CATEGORY_…), -1 si l'appli ne la déclare pas. */
    val category: Int = ApplicationInfo.CATEGORY_UNDEFINED,
    val roles: Set<AppRole> = emptySet(),
    /** Écran à lancer quand un même paquet a plusieurs icônes (« Téléphone » et « Contacts »), sinon vide. */
    val activity: String = "",
    val system: Boolean = false
) {
    /** Son nom sans espaces ni accents, sous ses différentes formes (« CANAL+ » : « canal » et « canalplus »). */
    val forms: Set<String> by lazy(LazyThreadSafetyMode.PUBLICATION) { AppNames.forms(label) }

    /** La loupe n'est supposée que là où elle existe toujours : les grands services et les applis d'achats, de musique ou de vidéo. */
    val searchBy: SearchBy by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val s = AppCatalog.byPackage(pkg)
        when {
            AppRole.SEARCH in roles || AppRole.BROWSER in roles || s?.key == "google" || s?.ways?.isNotEmpty() == true -> SearchBy.DIRECT
            s != null || listOf("achats", "musique", "video").any { AppFamily.byKey(it)?.has(this) == true } -> SearchBy.MAGNIFIER
            else -> SearchBy.NONE
        }
    }
}

/** Une famille d'applis, comme on la nomme à voix haute : « ma banque », « la musique », « mes mails ». */
class AppFamily private constructor(
    val key: String,
    /** « une appli de musique ». */
    val one: String,
    /** « applis de musique ». */
    val many: String,
    /** « d'appli de musique » (après « je ne vois pas »). */
    val none: String,
    private val names: Set<String>,
    /** « ouvre ma banque » a un sens ; « ouvre la vidéo » parle de l'écran, et « ouvre un jeu » montre la liste. */
    val opens: Boolean,
    /** Plusieurs applis conviennent vraiment : Daniel demande laquelle. false : une seule fait le travail (l'horloge, la calculatrice). */
    val asks: Boolean,
    val kind: AppCatalog.Kind,
    /** Pour ouvrir : celles-ci d'abord, s'il y en a (« mes messages » : les SMS avant WhatsApp). */
    private val first: (InstalledApp) -> Boolean,
    private val test: (InstalledApp, AppCatalog.Service?) -> Boolean
) {
    fun has(a: InstalledApp): Boolean = test(a, AppCatalog.byPackage(a.pkg))

    /** Toutes les applis de la famille, par ordre alphabétique. */
    fun of(apps: List<InstalledApp>): List<InstalledApp> = apps.filter(::has).distinctBy { it.pkg }

    /** Celles à proposer pour « ouvre … ». */
    fun toOpen(apps: List<InstalledApp>): List<InstalledApp> {
        val all = of(apps)
        val best = all.filter(first).ifEmpty { all }
        return if (asks) best else best.sortedByDescending { it.system }
    }

    companion object {
        private fun label(r: String): (InstalledApp) -> Boolean = Regex("(?:^| )(?:$r)(?:$| )").let { re -> { a -> re.containsMatchIn(AppCatalog.words(a.label)) } }
        private fun pkg(r: String): (InstalledApp) -> Boolean = Regex(r).let { re -> { a -> re.containsMatchIn(a.pkg.lowercase()) } }
        private val never: (InstalledApp) -> Boolean = { false }

        private fun family(
            key: String, of: String, names: String, opens: Boolean = true, asks: Boolean = true,
            kind: AppCatalog.Kind = AppCatalog.Kind.OTHER, first: (InstalledApp) -> Boolean = never,
            one: String = "une appli $of", many: String = "applis $of", none: String = "d'appli $of",
            test: (InstalledApp, AppCatalog.Service?) -> Boolean
        ) = AppFamily(key, one, many, none, names.split('|').toSet(), opens, asks, kind, first, test)

        private val bankLabel = label(
            "banques?|bank|banking|banxo|lcl|cic|bnp|sg|credit agricole|credit mutuel|credit du nord|societe generale|caisse d epargne|" +
                "boursorama|boursobank|fortuneo|revolut|n26|nickel|monabanq|bforbank|qonto"
        )
        private val bankPkg = pkg("bank|banque|creditagricole|creditmutuel|bnpparibas|societegenerale|caisseepargne|boursorama|fortuneo|revolut")
        private val musicLabel = label("music|musique|musiques|mp3")
        private val radioLabel = label("radio|radios|fm|france inter|franceinfo|france bleu|ici|rtl|rmc|nrj|nostalgie|skyrock")
        private val notMusic = label("radio|radios|fm|podcasts?|livres?|audible|enregistreur|enregistreur vocal|dictaphone|magnetophone|recorder|egaliseur|equalizer")
        private val mailLabel = label("e ?mails?|gmail|outlook|courriels?")
        /** Payer quelqu'un par son adresse mail n'est pas lire ses mails : ces applis peuvent se déclarer pour « mailto: ». */
        private val payLabel = label("paypal|lydia|wero|wise|pay|wallet")
        private val smsLabel = label("messages?|messaging|messagerie|sms")
        private val chatLabel = label("telegram|signal|viber|discord|skype")
        private val photoLabel = label("galerie|gallery|photos|album")
        private val photoPkg = pkg("gallery|\\.photos$")
        private val cameraLabel = label("appareil photo|camera")
        private val cameraPkg = pkg("camera")
        private val mapLabel = label("maps|gps|navigation|plans|osmand|citymapper|geovelo")
        private val weather = Regex("meteo|weather")
        private val videoLabel = label("tv|video|videos|canal|disney|arte|molotov|tf1|m6|prime video|vlc|cinema|crunchyroll")
        private val newsLabel = label("actu|actus|actualites?|news|le monde|le figaro|liberation|l equipe|franceinfo|bfm|20 minutes|ouest france|le parisien|mediapart")
        private val shopLabel = label("shopping|fnac|cdiscount|leclerc|carrefour|auchan|intermarche|lidl|ikea|leroy merlin|decathlon|zalando|shein|etsy|courses u")

        private fun tool(key: String, of: String, names: String, labels: String, pkgs: String): AppFamily {
            val byLabel = label(labels)
            val byPkg = pkg(pkgs)
            return family(key, of, names, asks = false, first = byLabel) { a, _ -> byLabel(a) || byPkg(a) }
        }

        val ALL: List<AppFamily> = listOf(
            family("banque", "de banque", "banque|banques|banque en ligne|bancaire|bancaires|compte bancaire|comptes bancaires|compte en banque|comptes en banque") { a, _ ->
                bankLabel(a) || bankPkg(a)
            },
            family("musique", "de musique", "musique|musiques|lecteur de musique|lecteur audio|musique en ligne", kind = AppCatalog.Kind.MUSIC) { a, s ->
                if (s != null) s.kind == AppCatalog.Kind.MUSIC
                else !notMusic(a) && (AppRole.MUSIC in a.roles || a.category == ApplicationInfo.CATEGORY_AUDIO || musicLabel(a))
            },
            family("radio", "de radio", "radio|radios|radio fm|webradio", kind = AppCatalog.Kind.MUSIC) { a, s -> s == null && radioLabel(a) },
            family(
                "mails", "de mail", "mail|mails|e mail|e mails|email|emails|courriel|courriels|boite mail|boite mails|boite de reception|messagerie electronique"
            ) { a, _ -> mailLabel(a) || (AppRole.MAIL in a.roles && !payLabel(a) && !bankLabel(a)) },
            family(
                "messages", "de messages", "message|messages|sms|mms|texto|textos|messagerie|messageries|messagerie instantanee",
                kind = AppCatalog.Kind.CHAT, first = { AppRole.SMS in it.roles || smsLabel(it) }
            ) { a, s -> AppRole.SMS in a.roles || s?.kind == AppCatalog.Kind.CHAT || smsLabel(a) || chatLabel(a) },
            family(
                "photos", "de photos", "photo|photos|galerie|galerie photo|galerie photos|galerie de photos|album photo|album photos|images",
                first = { photoLabel(it) || photoPkg(it) }
            ) { a, _ -> !cameraLabel(a) && !cameraPkg(a) && (a.category == ApplicationInfo.CATEGORY_IMAGE || photoLabel(a) || photoPkg(a)) },
            family("cartes", "de cartes", "carte|cartes|gps|plan|plans|navigation|navigation gps|cartographie", kind = AppCatalog.Kind.MAPS) { a, s ->
                s?.kind == AppCatalog.Kind.MAPS || mapLabel(a) || (AppRole.MAPS in a.roles && a.category == ApplicationInfo.CATEGORY_MAPS)
            },
            family("meteo", "de météo", "meteo|previsions meteo|meteorologie") { a, _ ->
                weather.containsMatchIn(AppCatalog.words(a.label)) || weather.containsMatchIn(a.pkg.lowercase())
            },
            family(
                "navigateur", "pour aller sur internet", "navigateur|navigateurs|navigateur internet|navigateur web|internet|web|net"
            ) { a, _ -> AppRole.BROWSER in a.roles },
            // Familles qu'on ne peut que lister
            family("video", "de vidéo", "video|videos|film|films|films et series|series|tele|television|tv|streaming|replay", opens = false, kind = AppCatalog.Kind.VIDEO) { a, s ->
                if (s != null) s.kind == AppCatalog.Kind.VIDEO else a.category == ApplicationInfo.CATEGORY_VIDEO || videoLabel(a)
            },
            family("jeux", "", "jeu|jeux|jeux video", opens = false, one = "un jeu", many = "jeux", none = "de jeu") { a, _ ->
                a.category == ApplicationInfo.CATEGORY_GAME
            },
            family("reseaux", "", "reseau social|reseaux sociaux|reseaux", opens = false, one = "un réseau social", many = "réseaux sociaux", none = "de réseau social") { a, s ->
                if (s != null) s.kind == AppCatalog.Kind.SOCIAL || s.key == "snapchat"
                else a.category == ApplicationInfo.CATEGORY_SOCIAL && AppRole.MAIL !in a.roles && AppRole.SMS !in a.roles && !chatLabel(a) && !smsLabel(a) && !mailLabel(a)
            },
            family("infos", "d'actualités", "info|infos|actualite|actualites|actu|actus|journal|journaux|presse|nouvelles", opens = false) { a, _ ->
                a.category == ApplicationInfo.CATEGORY_NEWS || newsLabel(a)
            },
            family("achats", "d'achats", "achat|achats|shopping|courses|boutique|boutiques|petites annonces|vente|ventes", opens = false) { a, s ->
                s?.kind == AppCatalog.Kind.SHOP || shopLabel(a)
            },
            // Outils du téléphone : un seul fait le travail
            tool("telephone", "de téléphone", "telephone|appels|clavier telephonique", "telephone|phone", "dialer|\\.phone$"),
            tool("appareil_photo", "d'appareil photo", "appareil photo|camera", "appareil photo|camera", "camera"),
            tool("parametres", "de paramètres", "parametres|parametre|reglages|reglage", "parametres|reglages|settings", "\\.settings$"),
            tool("horloge", "d'horloge", "horloge|reveil|reveils|alarme|alarmes|minuteur|chronometre", "horloge|reveil|clock", "clock|alarm"),
            tool("calculatrice", "de calcul", "calculatrice|calculette", "calculatrice|calculette|calculator", "calculator|\\.calc"),
            tool("agenda", "d'agenda", "agenda|calendrier", "agenda|calendrier|calendar", "calendar"),
            tool("fichiers", "de fichiers", "fichiers|fichier|gestionnaire de fichiers|explorateur de fichiers", "fichiers|files|mes fichiers", "documentsui|myfiles|filemanager|fileexplorer|nbu\\.files"),
            tool("contacts", "de contacts", "contacts|contact|repertoire|carnet d adresses", "contacts", "contacts"),
            tool("magasin", "de téléchargement", "magasin|magasin d applis|magasin d applications", "play store", "^com\\.android\\.vending$"),
            tool("notes", "de notes", "notes|bloc notes|bloc note", "notes|keep|bloc notes", "\\.keep$|notepad"),
        )

        /** La famille nommée (« la musique », « mon appli de banque »), ou null. */
        fun named(said: String): AppFamily? {
            val w = AppCatalog.words(said)
            val b = AppCatalog.bare(w)
            return ALL.firstOrNull { w in it.names || b in it.names }
        }

        fun byKey(key: String): AppFamily? = ALL.firstOrNull { it.key == key }
    }
}

/** Ce que désigne le nom dit par l'utilisateur. */
sealed interface AppMatch {
    data class One(val app: InstalledApp) : AppMatch
    /** Plusieurs applis conviennent : il faut demander laquelle. */
    data class Several(val apps: List<InstalledApp>) : AppMatch
    /** Service connu, mais son appli n'est pas installée. */
    data class Missing(val service: AppCatalog.Service) : AppMatch
    /** « ma banque », alors qu'aucune appli de banque n'est installée. */
    data class Empty(val family: AppFamily) : AppMatch
    data object None : AppMatch
}

/**
 * Reconnaît une appli par le nom dit : accents, espaces en trop ou en moins, surnoms, familles.
 * Le nom doit être toute la phrase : « où est la météo de demain » n'ouvre pas la météo. Pur, testé.
 */
object AppNames {

    private val LEAD_ARTICLE = Regex("^(?:le|la|les|l) ")

    /** Formes sans espaces ni accents d'un libellé : entier, sans son article, sans ce qui suit un tiret ou deux-points, « + » lu « plus ». */
    fun forms(label: String): Set<String> =
        listOf(label, label.replace("+", " plus"), label.substringBefore(" - "), label.substringBefore(" – "), label.substringBefore(":"), label.substringBefore("("))
            .map { AppCatalog.words(it) }
            .flatMap { listOf(it, LEAD_ARTICLE.replace(it, "")) }
            .map { it.replace(" ", "") }.filter { it.isNotEmpty() }.toSet()

    /** Le nom dit, tel quel puis sans « l'appli » ni article. Vide si c'est une phrase et non un nom. */
    private fun said(spoken: String): List<String> {
        val w = AppCatalog.words(AppCatalog.withoutPoliteEnd(spoken))
        if (w.isEmpty() || w.count { it == ' ' } > 6) return emptyList()
        return listOf(w, AppCatalog.bare(w)).distinct()
    }

    /** Les applis dont le libellé est exactement ce nom (deux applis peuvent s'appeler « Messages »). */
    private fun sameName(spoken: String, apps: List<InstalledApp>): List<InstalledApp> {
        val names = said(spoken)
        val tries = names.map { it.replace(" ", "") }
        if (tries.isEmpty()) return emptyList()
        return apps.filter { AppCatalog.compact(it.label) == tries.first() }
            .ifEmpty { apps.filter { a -> tries.any { it in a.forms } } }
            .ifEmpty { ofBrand(names.last(), apps) }
    }

    private val BRANDS = mapOf(
        "google" to Regex("google|^com\\.android\\."), "samsung" to Regex("samsung|^com\\.sec\\."), "xiaomi" to Regex("xiaomi|miui"),
        "microsoft" to Regex("microsoft"), "amazon" to Regex("amazon"), "adobe" to Regex("adobe"), "facebook" to Regex("facebook")
    )

    /** « Google Agenda », « Microsoft Outlook » : l'icône dit souvent « Agenda » ou « Outlook ». La marque dite doit être celle de l'appli. */
    private fun ofBrand(w: String, apps: List<InstalledApp>): List<InstalledApp> {
        val pkg = BRANDS[w.substringBefore(' ')] ?: return emptyList()
        val name = w.substringAfter(' ', "").replace(" ", "")
        return if (name.isEmpty()) emptyList() else apps.filter { name in it.forms && pkg.containsMatchIn(it.pkg.lowercase()) }
    }

    /** L'appli dont le libellé est exactement ce nom, ou null. */
    fun exact(spoken: String, apps: List<InstalledApp>): InstalledApp? = sameName(spoken, apps).firstOrNull()

    /** Ressemblance de 0 à 100 entre le nom dit et une appli. Le nom d'une appli noyé dans une phrase ne compte pas. */
    fun score(spoken: String, app: InstalledApp): Int = score(said(spoken), app)

    private fun score(tries: List<String>, app: InstalledApp): Int =
        tries.withIndex().maxOfOrNull { (i, w) -> score1(w, app, afterArticle = i > 0) } ?: 0

    /** [afterArticle] : « la page » -> « page ». Un mot courant ne doit pas ouvrir l'appli dont le nom commence pareil (« Pages Jaunes »). */
    private fun score1(w: String, app: InstalledApp, afterArticle: Boolean): Int {
        val c = w.replace(" ", "")
        if (c in app.forms) return 100
        val l = AppCatalog.words(app.label)
        return when {
            // « maps » pour « Google Maps » : un mot entier du libellé
            w.length >= 3 && " $l ".contains(" $w ") -> if (l.startsWith("$w ") || l.endsWith(" $w")) 90 else 85
            w.contains(' ') && w.split(' ').all { it in l.split(' ') } -> 80
            // « calc » pour « Calculatrice »
            c.length >= (if (afterArticle) 7 else 4) && app.forms.any { it.startsWith(c) } -> 75
            // « crédit agricole » pour « Ma Banque » (fr.creditagricole.…)
            (w.contains(' ') && c.length >= 6 || c.length >= 9) && c in app.pkg.lowercase().replace(".", "").replace("_", "") -> 70
            !afterArticle && app.forms.any { AppCatalog.closeEnough(c, it) } -> 65
            else -> 0
        }
    }

    /** Trouve l'appli, dans l'ordre : nom exact, service connu, famille, nom approché. [defaultFor] : appli choisie par défaut dans Android. */
    fun match(spoken: String, apps: List<InstalledApp>, defaultFor: (AppFamily) -> InstalledApp? = { null }): AppMatch {
        val tries = said(spoken)
        if (tries.isEmpty()) return AppMatch.None
        val family = AppFamily.named(spoken)
        val same = sameName(spoken, apps)
        if (same.size == 1) return AppMatch.One(same.first())
        if (same.size > 1) return AppMatch.One(family?.let(defaultFor)?.takeIf { it in same } ?: same.first())
        val service = AppCatalog.byName(spoken)
        if (service != null) return installed(service, apps)?.let { AppMatch.One(it) } ?: AppMatch.Missing(service)
        if (family != null && family.opens) {
            defaultFor(family)?.let { return AppMatch.One(it) }
            val c = family.toOpen(apps)
            if (c.size == 1 || (c.isNotEmpty() && !family.asks)) return AppMatch.One(c.first())
            if (c.size > 1) return AppMatch.Several(c)
        }
        // Un nom de famille n'est pas un début de nom : « la télé » n'ouvre pas « Téléphone »
        val scored = apps.map { it to score(tries, it) }.filter { it.second >= (if (family != null) 80 else 65) }
        val top = scored.maxOfOrNull { it.second } ?: 0
        val best = scored.filter { it.second == top }.map { it.first }.distinctBy { it.label }
        return when {
            best.size == 1 -> AppMatch.One(best.first())
            // « crédit » : Crédit Agricole et Crédit Mutuel. Au-delà de quatre, le mot est trop vague (« google »).
            best.size in 2..4 && top >= 85 -> AppMatch.Several(best)
            family != null && family.opens -> AppMatch.Empty(family)
            else -> AppMatch.None
        }
    }

    /** Applis dont le nom ou le surnom contient ce qui est écrit (« insta », « bon coin ») ; celles qui commencent ainsi d'abord. */
    fun filter(typed: String, apps: List<InstalledApp>): List<InstalledApp> {
        val c = AppCatalog.compact(typed)
        if (c.isEmpty()) return if (typed.isBlank()) apps else emptyList()
        return apps.filter { a ->
            a.forms.any { c in it } || AppCatalog.byPackage(a.pkg)?.let { s -> (s.spoken + s.name).any { AppCatalog.compact(it).startsWith(c) } } == true
        }.sortedByDescending { a -> a.forms.any { it.startsWith(c) } }
    }

    /** L'appli installée de ce service, ou null. */
    fun installed(s: AppCatalog.Service, apps: List<InstalledApp>): InstalledApp? =
        s.pkgs.firstNotNullOfOrNull { p -> apps.firstOrNull { it.pkg == p } }

    /** Réponse à « laquelle ? » parmi [choices] : « Revolut », « la deuxième », « ouvre la première ». */
    fun choose(answer: String, choices: List<InstalledApp>): InstalledApp? {
        val w = AppCatalog.words(answer).replace(Regex("^(?:ouvre|lance|mets|avec|sur|dans|plutot|prends|je veux|je prefere|euh) "), "")
        exact(w, choices)?.let { return it }
        AppCatalog.byName(w)?.let { s -> installed(s, choices)?.let { return it } }
        val rank = Regex("^(?:(?:le|la|l|numero|le numero) )?(premiere?|1|1er|1ere|un|une|deuxieme|seconde?|2|2e|deux|troisieme|3|3e|trois|quatrieme|4|quatre|derniere?)$").find(w)?.groupValues?.get(1)
        if (rank != null) {
            val i = when {
                rank.startsWith("dern") -> choices.size - 1
                rank.startsWith("prem") || rank.startsWith("1") || rank.startsWith("un") -> 0
                rank.startsWith("deux") || rank.startsWith("second") || rank.startsWith("2") -> 1
                rank.startsWith("tro") || rank.startsWith("3") -> 2
                else -> 3
            }
            return choices.getOrNull(i)
        }
        return choices.map { it to score(w, it) }.filter { it.second > 0 }.maxByOrNull { it.second }?.first
    }

    // ------------------------------------------------------------------ applis citées dans une phrase

    /** Applis dont le nom (ou le surnom) est dans la phrase : « cherche un vélo sur le bon coin » -> Leboncoin. */
    fun mentioned(request: String, apps: List<InstalledApp>): List<InstalledApp> {
        val grams = grams(request)
        if (grams.isEmpty()) return emptyList()
        val services = AppCatalog.SERVICES.filter { s -> mentions(s, grams) }
        return apps.filter { a -> a.forms.any { it.length >= 3 && it in grams } || services.any { a.pkg in it.pkgs } }.distinctBy { it.label }
    }

    /** « … sur WhatsApp », « … dans l'appli Photos » : la suite de la phrase nomme l'endroit. */
    private val PLACE = Regex(" (?:sur|dans|avec|depuis|via|par)(?: (?:l |mon |ma |mes |la |le |les )?(?:appli|application|app))?(?: (?:l|la|le|les|mon|ma|mes))? ")
    /** « Un message WhatsApp », « l'historique de Chrome ». */
    private val KIND = Regex("(?<= )(?:messages?|vocal|vocaux|vocale|vocales|appels?|photos?|videos?|groupes?|statuts?|conversations?|discussions?|comptes?|profil|historique|corbeille|police|ecriture|texte)(?: de)?(?= )")
    /** La demande porte sur l'appli elle-même (la désinstaller, la mettre à jour, ses notifications) : c'est ailleurs que ça se passe. */
    private val ABOUT_APP = Regex("\\b(?:desinstall\\w*|install\\w*|mettre a jour|mise a jour|notifications?|autorisations?|permissions?|cache|batterie|raccourcis?|icones?|verrouill\\w*|clon\\w*|dupliqu\\w*|temps d ecran|par defaut)\\b")

    /**
     * L'appli où se passe la demande (« envoyer une photo sur WhatsApp ») : elle peut s'ouvrir tout de suite, sans attendre l'IA.
     * Null si la phrase n'en nomme aucune, cite aussi un autre service (« une vidéo YouTube sur WhatsApp »), ou parle de l'appli elle-même.
     */
    fun place(request: String, apps: List<InstalledApp>): InstalledApp? {
        val w = " " + AppCatalog.words(request) + " "
        if (ABOUT_APP.containsMatchIn(w)) return null
        val after = listOf(PLACE, KIND).flatMap { r -> r.findAll(w).map { w.substring(it.range.last + 1).trim().split(' ') } }
        /** Combien de mots de la phrase la nomment : « Google Photos » est l'appli Photos, pas l'appli Google. */
        fun words(a: InstalledApp): List<String> {
            val names = names(a)
            return after.flatMap { next -> (1..minOf(4, next.size)).map { next.take(it) } }.filter { it.joinToString("") in names }.maxByOrNull { it.size }.orEmpty()
        }
        val named = mentioned(request, apps).associateWith { words(it) }.filterValues { it.isNotEmpty() }
        val most = named.values.maxOfOrNull { it.size } ?: return null
        val (app, said) = named.entries.singleOrNull { it.value.size == most } ?: return null
        return app.takeIf { mentioned(w.replaceFirst(" ${said.joinToString(" ")} ", " "), apps).none { it != app && AppCatalog.byPackage(it.pkg) != null } }
    }

    /** Toutes les façons de nommer cette appli, sans espaces : son libellé, les surnoms de son service, « Google Photos » pour « Photos ». */
    fun names(a: InstalledApp): Set<String> =
        a.forms + AppCatalog.SERVICES.filter { a.pkg in it.pkgs }.flatMap { it.spoken + it.name }.map { AppCatalog.compact(it) } +
            BRANDS.filterValues { it.containsMatchIn(a.pkg.lowercase()) }.keys.flatMap { brand -> a.forms.map { brand + it } }

    /** Services connus cités dans la phrase mais pas installés. */
    fun missing(request: String, apps: List<InstalledApp>): List<AppCatalog.Service> {
        val grams = grams(request)
        return AppCatalog.SERVICES.filter { it.key != "google" && mentions(it, grams) && installed(it, apps) == null }
    }

    private fun mentions(s: AppCatalog.Service, grams: Set<String>) = (s.spoken + s.name).any { AppCatalog.compact(it).let { c -> c.length >= 2 && c in grams } }

    /** Suites d'un à quatre mots de la phrase, sans espaces (« le », « lebon », « leboncoin »…). */
    private fun grams(request: String): Set<String> {
        val w = AppCatalog.words(request).split(' ').filter { it.isNotEmpty() }.take(200)
        return buildSet { for (i in w.indices) for (n in 1..4) if (i + n <= w.size) add(w.subList(i, i + n).joinToString("")) }
    }

    private val PRIVATE = Regex(
        "(?:^| )(?:tinder|meetic|bumble|happn|grindr|badoo|adopte|fruitz|hinge|okcupid|gleeden|lovoo|rencontres?|dating|ameli|sante|health|medecins?|medical|" +
            "doctolib|grossesse|pregnancy|regles|cycle|period|flo|clue|diabete|therapie|psy|addict|sobriete|coran|quran|muslim|priere|prieres|prayer|bible|torah|eglise|salat)(?:$| )"
    )

    /** Appli dont le seul nom en dit long sur la personne (santé, rencontres, religion, banque) : jamais donnée à l'IA sans avoir été citée. */
    fun isPrivate(a: InstalledApp): Boolean = PRIVATE.containsMatchIn(AppCatalog.words(a.label)) || AppFamily.byKey("banque")?.has(a) == true
}

/** Questions sur les applis installées : « est-ce que j'ai Leboncoin ? », « combien d'applis j'ai ? ». Pur, testé. */
object AppQuestion {

    sealed interface Q {
        /** [sure] : la phrase parle clairement d'une appli (« installé », « l'appli ») ; sinon le nom doit être connu. */
        data class Has(val name: String, val sure: Boolean) : Q
        data class Of(val family: String) : Q
        data object All : Q
        data object Count : Q
    }

    private const val APPS = "(?:applis?|applications?|apps?)"
    private const val HERE = "(?: (?:installee?s?|presentes?|disponibles?|la))?(?: (?:sur|dans|de|du) (?:mon |le |ce )?(?:telephone|portable|smartphone|mobile|tel))?"
    private const val HAVE = "(?: (?:j ai|ai je|est ce que j ai|il y a|y a t il|tu vois|sont|qui sont|que j ai|dont je dispose))?"
    private const val OF = "(?:de la|de l|de|du|des|d|pour la|pour les|pour le|pour)"

    private val COUNT = Regex("^(?:(?:j ai|il y a|tu vois|dis moi) )?combien (?:d|de|j ai d|ai je d|y a t il d|il y a d) ?$APPS$HAVE$HERE$")
    private val COUNT_OF = Regex("^(?:(?:j ai|il y a|dis moi) )?combien (?:d|de) $APPS $OF (.+?)$HAVE$HERE$")
    private val WHICH = Regex("^(?:(?:quelles?|quels?|c est quoi|dis moi) (?:sont )?(?:(?:toutes )?(?:mes|les) )?$APPS|(?:j ai|ai je|tu vois|il y a) (?:quoi comme|quelles?|quels?) $APPS)$HAVE$HERE$")
    private val WHICH_OF = Regex("^(?:(?:quelles?|quels?|c est quoi|dis moi) (?:sont )?(?:(?:toutes )?(?:mes|les) )?$APPS|(?:j ai|ai je|tu vois|il y a) (?:quoi comme|quelles?|quels?) $APPS) $OF (.+?)$HAVE$HERE$")
    private val LIST = Regex(
        "^(?:(?:ouvre|montre|affiche|liste|donne|lis|dis|cite|voir|fais voir)(?: moi)? )?(?:(?:la )?liste (?:de |des )?)?(?:(?:toutes )?(?:mes |les |l ensemble (?:de mes |des )))?$APPS$HERE$"
    )
    private val LIST_OF = Regex("^(?:(?:ouvre|montre|affiche|liste|donne|lis|dis|cite|voir)(?: moi)? )?(?:(?:toutes )?(?:mes|les) )?$APPS $OF (.+?)$HERE$")
    private val WHAT_AS = Regex("^(?:j ai|ai je) (?:quoi comme|quels?|quelles?) (.+?)$HERE$|^quels? (?:sont )?(?:mes |les )?(jeux|navigateurs|reseaux sociaux)$HAVE$HERE$")
    /** « j'ai quoi comme messages » parle des messages, pas des applis : seules ces familles se passent du mot « appli ». */
    private val WHAT_AS_KEYS = setOf("jeux", "navigateur", "reseaux", "banque")
    private val HAS_FAMILY = Regex("^(?:est ce que )?(?:j ai|ai je|il y a|y a t il) (?:une |des |bien une )$APPS $OF (.+?)$HERE$")
    private val HAS = Regex(
        "^(?:est ce que |dis moi si |sais tu si |tu sais si )?(?:j ai|ai je|il y a|y a t il|tu as|as tu|tu vois|vois tu) (?:bien |deja |encore |toujours )?" +
            "((?:l |une )?$APPS (?:$OF )?)?(.+?)(?: (?:d |est |bien )?(installee?s?))?(?: sur (?:mon|le|ce) (?:telephone|portable|smartphone|mobile|tel))?(?: ou (?:pas|non))?$"
    )
    /** « est-ce que j'ai des jeux » : ces mots ne désignent que des applis. */
    private val HAS_PLAIN = Regex("^(?:est ce que )?(?:j ai|ai je|il y a|y a t il|tu vois) (?:un |une |des |plusieurs )(jeux?|jeux video|navigateurs?|reseaux? socia(?:l|ux))$HERE$")
    private val IS_INSTALLED = Regex(
        "^(est ce que |dis moi si |sais tu si )?(?:(?:l |une )?$APPS (?:$OF )?)?(.+?) (?:est|sont)(?: t)?( il| elle)? (?:bien |deja )?" +
            "(?:installee?s?|sur mon (?:telephone|portable|smartphone))$HERE$"
    )
    private val SINGULAR = Regex("^(?:appli|application|app)$")
    /** « ouvertes », « récentes » : les applis en cours, pas la liste. */
    private val RUNNING = Regex("(?:recente?s?|ouvertes?|lancees?|actives?|en cours)$")
    /** « est-ce que j'ai des messages », « … un rendez-vous » : pas une question sur les applis. */
    private val NOT_A_NAME = Regex("^(?:des|un|une|du|de|d|beaucoup|assez|bien|quelque|mon|ma|mes|quoi|combien|rien) ")

    /** La question posée, ou null si la phrase ne parle pas des applis installées. */
    fun parse(raw: String): Q? {
        val a = AppCatalog.Aligned(AppCatalog.withoutPolite(raw))
        val n = a.text
        if (n.isEmpty() || a.tokens.size > 16) return null
        fun name(m: MatchResult, i: Int) = a.raw(m.groups[i]!!.range)
        if (COUNT.matches(n)) return Q.Count
        if (RUNNING.containsMatchIn(n) || SINGULAR.matches(n)) return null
        if (WHICH.matches(n) || LIST.matches(n)) return Q.All
        for (r in listOf(COUNT_OF, WHICH_OF, HAS_FAMILY, HAS_PLAIN, LIST_OF)) r.find(n)?.let { return Q.Of(name(it, 1)) }
        WHAT_AS.find(n)?.let { m ->
            val f = name(m, if (m.groups[1] != null) 1 else 2)
            if (AppFamily.named(f)?.key in WHAT_AS_KEYS) return Q.Of(f)
        }
        IS_INSTALLED.find(n)?.let { m -> return Q.Has(name(m, 2), m.groups[1] != null || m.groups[3] != null) }
        HAS.find(n)?.let { m ->
            val sure = m.groups[1] != null || m.groups[3] != null
            if (!sure && NOT_A_NAME.containsMatchIn(m.groupValues[2] + " ")) return null
            return Q.Has(name(m, 2), sure)
        }
        return null
    }
}

/**
 * L'index des applis installées, toujours à jour. Lu une seule fois, puis corrigé paquet par paquet : Android signale chaque
 * installation, mise à jour ou suppression ([LauncherApps.Callback], enregistré une fois), et le compteur de changements du
 * système ([PackageManager.getChangedPackages]) rattrape ce qui aurait été manqué. Le `<queries>` MAIN/LAUNCHER du manifeste
 * suffit pour voir toutes les applis lançables.
 */
class InstalledApps private constructor(private val context: Context) {

    companion object {
        @Volatile
        private var instance: InstalledApps? = null

        /** Un seul index pour toute l'application (donc un seul abonnement), jamais attaché à un écran. */
        fun of(context: Context): InstalledApps {
            val app = context.applicationContext ?: context
            instance?.let { if (it.context === app) return it }
            return synchronized(this) {
                instance?.takeIf { it.context === app } ?: InstalledApps(app).also { instance?.close(); instance = it }
            }
        }

        private const val RULE = "Utilise l'application installée plutôt que le site : open_app d'abord, " +
            "open_url seulement si aucune application installée ne convient ou si l'utilisateur demande le site."

        /**
         * Applis installées, en court, pour l'invite de l'IA : des noms seulement, au plus [maxChars] caractères en tout.
         * D'abord les applis citées dans [request], puis les grands services, puis les autres. Une appli qui en dit long sur la
         * personne (santé, rencontres, religion, banque) n'est donnée que si [request] la cite. Pur, testé.
         */
        fun promptBlock(apps: List<InstalledApp>, request: String = "", maxChars: Int = 900): String {
            if (maxChars <= RULE.length) return RULE.take(maxChars.coerceAtLeast(0))
            val labels = namesFor(apps, request)
            val missing = AppNames.missing(request, apps).joinToString(", ") { it.name }
                .let { if (it.isEmpty()) "" else "Pas installé : $it.\n" }
            val head = "Applications installées : "
            var room = maxChars - RULE.length - head.length - missing.length - 2
            val more = " (liste incomplète, voir list_apps)"
            val kept = ArrayList<String>()
            for ((i, l) in labels.withIndex()) {
                val need = l.length + (if (kept.isEmpty()) 0 else 2)
                val reserve = if (i < labels.size - 1) more.length else 0
                if (need + reserve > room) break
                kept.add(l); room -= need
            }
            if (kept.isEmpty()) return (missing + RULE).takeIf { it.length <= maxChars } ?: RULE
            return head + kept.joinToString(", ") + (if (kept.size < labels.size) more else "") + ".\n" + missing + RULE
        }

        /** Les noms à donner à l'IA, les plus utiles d'abord : ceux cités dans [request], les grands services, puis les autres. Jamais une appli intime qui n'est pas citée. */
        fun namesFor(apps: List<InstalledApp>, request: String): List<String> {
            val named = AppNames.mentioned(request, apps)
            val others = apps.filter { it !in named && !AppNames.isPrivate(it) && it.pkg != "com.daniel.voice" }
                .sortedByDescending { AppCatalog.byPackage(it.pkg) != null }
            return (named + others).map { it.label.replace('\n', ' ').trim() }.filter { it.isNotEmpty() }.distinct()
        }

        private fun view(uri: Uri) = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
        /** Une adresse que personne ne revendique : seuls les navigateurs répondent. */
        private fun anyWebPage() = view(Uri.parse("https://www.example.com"))
        private fun writeMail() = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
        private fun writeSms() = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))
        private fun showMap() = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=Paris"))
        private fun playMusic() = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtra(SearchManager.QUERY, "")
    }

    private val lock = Any()
    /** Paquets à relire avant la prochaine réponse. */
    private val changed: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private var apps: List<InstalledApp>? = null
    private var sequence = 0
    private var language = ""
    private var callback: LauncherApps.Callback? = null

    /** Toutes les applis lançables, par ordre alphabétique. La première lecture prend quelques dixièmes de seconde, les suivantes presque rien. */
    fun all(): List<InstalledApp> = synchronized(lock) {
        val now = Locale.getDefault().toLanguageTag()
        noteChanges()
        val known = apps
        if (known == null || now != language) {
            listen()
            changed.clear()
            language = now
            return@synchronized read(null).also { apps = it }
        }
        if (changed.isEmpty()) return@synchronized known
        val pkgs = changed.toSet()
        changed.removeAll(pkgs)
        sorted(known.filter { it.pkg !in pkgs } + pkgs.flatMap { read(it) }).also { apps = it }
    }

    /** Lit la liste hors du fil principal, si ce n'est pas déjà fait. */
    fun warmUp() {
        Thread({ try { all() } catch (_: Exception) {} }, "daniel-applis").start()
    }

    private fun noteChanges() {
        try {
            val c = context.packageManager.getChangedPackages(sequence) ?: return
            sequence = c.sequenceNumber
            changed += c.packageNames
        } catch (_: Exception) {
        }
    }

    private fun listen() {
        if (callback != null) return
        val cb = object : LauncherApps.Callback() {
            override fun onPackageAdded(packageName: String, user: UserHandle) { changed += packageName }
            override fun onPackageChanged(packageName: String, user: UserHandle) { changed += packageName }
            override fun onPackageRemoved(packageName: String, user: UserHandle) { changed += packageName }
            override fun onPackagesAvailable(packageNames: Array<String>, user: UserHandle, replacing: Boolean) { changed += packageNames }
            override fun onPackagesUnavailable(packageNames: Array<String>, user: UserHandle, replacing: Boolean) { changed += packageNames }
        }
        try {
            context.getSystemService(LauncherApps::class.java)?.registerCallback(cb, Handler(Looper.getMainLooper()))
            callback = cb
        } catch (_: Exception) {
        }
    }

    private fun close() {
        val cb = callback ?: return
        callback = null
        try {
            context.getSystemService(LauncherApps::class.java)?.unregisterCallback(cb)
        } catch (_: Exception) {
        }
    }

    private fun query(i: Intent, flags: Int): List<ResolveInfo> = try {
        context.packageManager.queryIntentActivities(i, flags).filter { it.activityInfo != null }
    } catch (_: Exception) {
        emptyList()
    }

    /** Lit toutes les applis, ou seulement celles du paquet [only]. */
    private fun read(only: String?): List<InstalledApp> {
        val pm = context.packageManager
        fun ask(i: Intent, flags: Int) = query(if (only != null) i.setPackage(only) else i, flags)
        val roles = HashMap<String, MutableSet<AppRole>>()
        fun role(r: AppRole, i: Intent, flags: Int = PackageManager.MATCH_DEFAULT_ONLY) =
            ask(i, flags).filter { it.activityInfo.exported }.forEach { roles.getOrPut(it.activityInfo.packageName) { mutableSetOf() }.add(r) }
        role(AppRole.BROWSER, anyWebPage(), PackageManager.MATCH_ALL)
        role(AppRole.MAIL, writeMail())
        role(AppRole.SMS, writeSms())
        role(AppRole.MAPS, showMap())
        role(AppRole.MUSIC, playMusic())
        role(AppRole.SEARCH, Intent(Intent.ACTION_SEARCH), 0)

        val icons = ask(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL)
        val found = icons.groupBy { it.activityInfo.packageName }.flatMap { (pkg, infos) ->
            val named = infos.mapNotNull { info ->
                val label = try { info.loadLabel(pm).toString().trim() } catch (_: Exception) { "" }
                if (label.isEmpty()) null else label to info
            }.distinctBy { it.first }
            named.map { (label, info) ->
                val app = info.activityInfo.applicationInfo
                InstalledApp(
                    label, pkg, app?.category ?: ApplicationInfo.CATEGORY_UNDEFINED, roles[pkg] ?: emptySet(),
                    if (named.size > 1) info.activityInfo.name else "",
                    app != null && app.flags and ApplicationInfo.FLAG_SYSTEM != 0
                )
            }
        }
        return sorted(found)
    }

    private fun sorted(l: List<InstalledApp>): List<InstalledApp> {
        val order = Collator.getInstance(Locale.FRENCH).apply { strength = Collator.PRIMARY }
        return l.sortedWith { a, b -> order.compare(a.label, b.label) }
    }

    fun byPackage(pkg: String): InstalledApp? = all().firstOrNull { it.pkg == pkg }

    fun forService(s: AppCatalog.Service): InstalledApp? = AppNames.installed(s, all())

    fun match(spoken: String): AppMatch = AppNames.match(spoken, all(), ::defaultFor)

    /** Ce qu'il faut lancer pour ouvrir l'appli ; null si elle vient d'être supprimée. */
    fun launchIntent(app: InstalledApp): Intent? {
        val i = if (app.activity.isEmpty()) context.packageManager.getLaunchIntentForPackage(app.pkg)
        else Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(app.pkg, app.activity)
        if (i == null) changed += app.pkg
        return i?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    }

    private fun resolved(i: Intent): String? = try {
        context.packageManager.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    } catch (_: Exception) {
        null
    }

    /** L'appli que l'utilisateur a choisie par défaut dans Android pour cette famille, ou null s'il n'a rien choisi. */
    fun defaultFor(f: AppFamily): InstalledApp? = try {
        when (f.key) {
            "messages" -> Telephony.Sms.getDefaultSmsPackage(context)
            "telephone" -> context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
            "navigateur" -> resolved(anyWebPage())
            "mails" -> resolved(writeMail())
            "cartes" -> resolved(showMap())
            "musique" -> resolved(playMusic())
            else -> null
        }?.let { byPackage(it) }?.takeIf { f.has(it) }
    } catch (_: Exception) {
        null
    }

    /** Paquet du navigateur (celui par défaut, sinon le premier trouvé). */
    fun browser(): String? {
        val browsers = all().filter { AppRole.BROWSER in it.roles }.map { it.pkg }
        return resolved(anyWebPage())?.takeIf { it in browsers } ?: browsers.firstOrNull()
    }

    /** Applis installées qui savent ouvrir cette adresse, la plus sûre d'abord. Jamais un navigateur. */
    fun openersOf(uri: Uri): List<String> {
        val installed = all()
        val browsers = installed.filter { AppRole.BROWSER in it.roles }.map { it.pkg }.toSet()
        val launchable = installed.map { it.pkg }.toSet() - browsers - context.packageName
        val known = AppCatalog.byUrl(uri.toString())?.pkgs.orEmpty().filter { it in launchable && resolved(view(uri).setPackage(it)) != null }
        val others = query(view(uri), PackageManager.MATCH_ALL).filter { it.activityInfo.exported }.map { it.activityInfo.packageName }.filter { it in launchable }
        return (known + others).distinct()
    }

    /** Recherche Android classique dans cette appli (écran visé directement), ou null si elle n'en déclare pas. */
    fun searchIntent(app: InstalledApp, q: String): Intent? {
        if (AppRole.SEARCH !in app.roles) return null
        val target = query(Intent(Intent.ACTION_SEARCH).setPackage(app.pkg), 0).firstOrNull { it.activityInfo.exported } ?: return null
        return Intent(Intent.ACTION_SEARCH).setClassName(app.pkg, target.activityInfo.name).putExtra(SearchManager.QUERY, q)
    }

    /** Dernière appli de musique choisie quand plusieurs conviennent : « joue Stromae » ne repose pas la question à chaque fois. */
    var musicChoice: String?
        get() = context.getSharedPreferences("applis", Context.MODE_PRIVATE).getString("musique", null)
        set(v) = context.getSharedPreferences("applis", Context.MODE_PRIVATE).edit().putString("musique", v).apply()
}
