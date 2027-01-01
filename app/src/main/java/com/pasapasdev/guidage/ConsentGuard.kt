package com.pasapasdev.guidage

/**
 * Garde-fou des tours de main : envoyer, appeler, publier, payer, supprimer, installer une appli ou accorder une autorisation
 * n'est refait qu'après un « oui ». Logique pure, testée (ConsentGuardTest).
 */
object ConsentGuard {

    enum class Kind { SEND, CALL, PUBLISH, PAY, DELETE, INSTALL, ALLOW }

    /** Le genre d'écran où l'on se trouve, quand il change le sens d'un bouton ou de la touche Entrée. */
    enum class Place { CHAT, MAIL, SOCIAL, STORE, PHONE, PERMISSION, OTHER }

    /** Un élément de l'écran, sans dépendance à Android. */
    data class Item(
        val label: String,
        val clickable: Boolean = false,
        val editable: Boolean = false,
        /** Texte vraiment saisi dans le champ (vide s'il n'affiche que son indication). */
        val typed: String = "",
        /** Indication et nom technique du champ (« Rechercher », « message_input »). */
        val hint: String = "",
        val focused: Boolean = false
    )

    /** Ce qui est à l'écran au moment d'agir. [app] : le nom de l'appli, comme sous son icône. */
    data class Sight(
        val pkg: String, val app: String, val place: Place = Place.OTHER, val items: List<Item> = emptyList(),
        /** Rang de l'élément visé dans [items] (-1 : inconnu). Plusieurs « Installer » peuvent être à l'écran. */
        val target: Int = -1
    )

    /** Un geste sensible, et la question exacte à poser avant de le faire. */
    data class Need(
        val kind: Kind,
        /** Dite et affichée. */
        val question: String,
        /** Le texte qui partirait (message, publication). */
        val content: String = "",
        /** Le nom affiché en haut de la conversation ouverte : c'est là que partirait le message. */
        val to: String = "",
        /** Le montant affiché (« 23,90 € »). */
        val amount: String = ""
    )

    private fun words(s: String) = AppCatalog.words(s)
    private fun flat(s: String) = AppCatalog.compact(s)

    fun placeOf(pkg: String, kind: AppCatalog.Kind?, roles: Set<AppRole> = emptySet()): Place = when {
        PERMISSION_PKG.containsMatchIn(pkg) -> Place.PERMISSION
        pkg == "com.android.vending" -> Place.STORE
        kind == AppCatalog.Kind.CHAT || AppRole.SMS in roles -> Place.CHAT
        kind == AppCatalog.Kind.SOCIAL -> Place.SOCIAL
        PHONE_PKG.containsMatchIn(pkg) -> Place.PHONE
        AppRole.MAIL in roles -> Place.MAIL
        else -> Place.OTHER
    }

    private val PERMISSION_PKG = Regex("permissioncontroller|packageinstaller")
    private val PHONE_PKG = Regex("dialer|\\.phone$|incallui|\\.contacts$|telecom")

    // ------------------------------------------------------------------ ce que dit un bouton

    private val NEGATIVE = Regex(
        "^(?:annuler|cancel|non|no|retour|back|fermer|close|plus tard|later|pas maintenant|not now|refuser|deny|dismiss|garder|conserver|keep|" +
            "ne pas .*|ne jamais .*|don t .*|do not .*|continuer sans .*|toujours refuser)$"
    )

    /** « Envoyer », « Envoyer le message » ; mais ni « Envoyer un message » ni « Envoyer via… », qui ouvrent seulement un écran. */
    private val SEND = Regex(
        "^(?:(?:bouton|btn|button|fab|action|ic|iv|img|menu|composer|conversation|message) )?(?:(?:(?:re?)?envoyer|r?envoie)\\b" +
            "(?! (?:un|une|des|via|par|avec|vos|votre|commentaires?|de l argent)\\b)|(?:re)?send\\b(?! (?:a|an|via|with|by|using|feedback|more|to phone|money)\\b)).{0,60}$|" +
            "^(?:valider|confirmer) l envoi$|^envoi (?:du |de la |immediat).*$"
    )
    private val CALL = Regex("^(?:appeler|rappeler|call)\\b.{0,60}$|^appel(?: (?:audio|video|vocal|normal))$|^(?:voice|video|audio) call$|^(?:start|passer) (?:a |un |l )?(?:call|appel).*$|^numeroter$|^dial$")
    private val PUBLISH = Regex(
        "^(?:publier|poster|publish|tweeter|tweet|mettre en ligne|mettre en vente|diffuser|go live|post(?: now)?|" +
            "passer en direct|demarrer (?:le|la) (?:direct|diffusion)|(?:deposer|publier|valider) (?:l|mon|cette|votre) annonce|" +
            "partager maintenant|share now|envoyer (?:le|mon) commentaire)\\b.{0,40}$"
    )
    /** Dans un réseau social, « Partager » et « Répondre » publient. */
    private val PUBLISH_SOCIAL = Regex("^(?:partager|share|repondre|reply|commenter|comment)$")
    private val PAY = Regex(
        "^(?:payer|pay|regler (?:la|ma|le|mon|les|\\d|maintenant)|acheter|buy|commander|order now|place (?:your |my )?order|" +
            "passer (?:la |ma |une )?commande|(?:valider|confirmer|finaliser|terminer) (?:et |le |la |ma |mon |l )?(?:payer|paiement|commande|achat|panier|reservation|virement|don|enchere)|" +
            "reserver|book now|reserve now|souscrire|s abonner|subscribe|activer l abonnement|(?:commencer|demarrer|activer) (?:l |mon |un )?essai|start (?:my |your |free )*trial|" +
            "faire un don|donner \\d|encherir|placer (?:une|l) enchere|miser|parier|virer|effectuer (?:le|un|mon) (?:virement|paiement)|" +
            "envoyer de l argent|send money|google pay|g pay|achat en 1 clic|1 clic)\\b.{0,60}$"
    )
    /** « S'abonner » est gratuit sur une chaîne : un paiement seulement si un prix est affiché. */
    private val PAY_IF_PRICE = Regex("^(?:s abonner|subscribe|regler|reserver|transferer|commander)\\b")
    private val DELETE = Regex(
        "^(?:(?:tout |toutes? )?(?:supprimer|effacer|vider)|delete|erase|empty|clear all|desinstaller|uninstall|reinitialiser|reset|formater|format|resilier|cloturer|" +
            "fermer (?:le|mon|ce) compte|close account|quitter (?:le|ce) groupe|leave group|(?:mettre|deplacer|placer|envoyer) (?:a|dans|vers|en) (?:la )?corbeille|move to (?:trash|bin)|" +
            "bloquer|block)\\b.{0,60}$"
    )
    /** Effacer ce qu'on vient d'écrire ou remettre des filtres à zéro ne détruit rien. */
    private val HARMLESS_CLEAR = Regex(
        "^(?:supprimer|effacer|vider|delete|clear|reinitialiser|reset) (?:le |la |les |l |the |ce |cette |tous les |all )?" +
            "(?:texte|recherche|requete|champ|saisie|filtres?|criteres?|zoom|selection|text|search|query|input|field|filters?)\\b"
    )
    private val INSTALL = Regex("^(?:installer|install)(?: (?:l|cette|the) .{0,30})?$|^installer quand meme$|^install anyway$")
    private val ALLOW = Regex("^(?:toujours )?(?:autoriser|allow|always allow|accorder)\\b(?! .*cookies).{0,60}$")

    private val GENERIC = Regex("^(?:ok|oui|yes|valider|confirmer|confirm|je confirme|accepter|accept|d accord|finaliser|proceder|proceed|j accepte)$")
    private val GENERIC_SOFT = Regex("^(?:continuer|continue|terminer|termine|done|suivant|next|enregistrer|save|appliquer|apply)$")

    private val SEARCH_FIELD = Regex("\\b(?:recherch\\w*|chercher|search|trouver|ou allez vous|destination|url|adresse web|query)\\b")
    private val COMPOSER = Regex("\\b(?:message|msg|repond\\w*|reponse|reply|comment\\w*|ecri\\w*|sms|texto|chat|compose\\w*|exprimez vous|quoi de neuf)\\b")

    private const val MONEY = "(?:€|eur\\b|euros?\\b|[a-z]{0,2}\\$|£|₹|(?:chf|usd|gbp|cad|aud|nzd|sgd|zar|inr|mad|dzd|tnd|dhs?|fcfa|cfa|xof|xaf)(?!\\p{L}))"
    private val PRICE = Regex("\\d{1,3}(?:[ \\u00A0\\u202F.,]\\d{3})+(?:[.,]\\d{1,2})?[ \\u00A0\\u202F]?$MONEY|\\d+(?:[.,]\\d{1,3})?[ \\u00A0\\u202F]?$MONEY|$MONEY[ \\u00A0\\u202F]?\\d+(?:[.,]\\d{1,3})*", RegexOption.IGNORE_CASE)

    private val TOTAL = Regex("\\b(?:total|montant|a payer|amount|to pay|net a payer)\\b")

    /** Le montant qui compte : celui du bouton, sinon celui du total, sinon le seul prix de l'écran. */
    fun amount(label: String, items: List<Item>): String {
        PRICE.find(label)?.let { return it.value.trim() }
        items.forEachIndexed { i, it ->
            if (!says(TOTAL, "total", words(it.label))) return@forEachIndexed
            PRICE.findAll(it.label).lastOrNull()?.let { p -> return p.value.trim() }
            items.drop(i + 1).take(2).firstNotNullOfOrNull { n -> PRICE.find(n.label) }?.let { p -> return p.value.trim() }
        }
        return items.flatMap { i -> PRICE.findAll(i.label).map { it.value.trim() } }.distinct().singleOrNull().orEmpty()
    }

    /** Champs où quelque chose est écrit, hors recherche : ce qui partirait en touchant « Envoyer ». */
    fun drafts(items: List<Item>): String =
        items.filter { it.editable && it.typed.isNotBlank() && !forSearch(words(it.hint)) }.joinToString(" · ") { it.typed.trim() }

    /** « texte – description » : chaque partie compte. [r] : en français et en anglais ; [key] : dans la langue du téléphone et de Guidâge ([Guard]). */
    private fun List<String>.any(r: Regex, key: String) = any { r.containsMatchIn(it) || Guards.starts(key, it) }
    private fun says(r: Regex, key: String, w: String) = r.containsMatchIn(w) || Guards.holds(key, w)

    /** Le genre de geste que fait ce bouton, ou null s'il est sans conséquence. */
    fun kindOf(label: String, s: Sight): Kind? {
        // « texte – description » : chaque partie compte
        val parts = label.split(" – ").map { words(it) }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        fun no(w: String) = NEGATIVE.matches(w) || Guards.whole("non", w)
        if (s.place == Place.PERMISSION) return if (parts.any { no(it) || it.startsWith("refuser") || Guards.starts("non", it) }) null else ofSystemDialog(s)
        if (parts.any { no(it) }) return null
        val price by lazy { amount(label, s.items) }
        // « Tout effacer » dans le volet des notifications, « Effacer » dans une recherche : rien n'est perdu
        fun all(w: String) = w.startsWith("tout effacer") || w == "clear all" || Guards.whole("tout effacer", w)
        return when {
            parts.any(HARMLESS_CLEAR, "effacer sans risque") -> null
            parts.any(DELETE, "supprimer") -> if (s.pkg.contains("calculator") || s.pkg.contains("systemui") && parts.any { all(it) } ||
                (parts.any { it == "effacer" || it == "clear all" || Guards.whole("effacer", it) } && searching(s))) null else Kind.DELETE
            parts.any(PAY, "payer") -> if (parts.any(PAY_IF_PRICE, "payer si prix") && price.isEmpty()) null else Kind.PAY
            // Un bouton qui n'affiche qu'un prix, dans le Play Store : l'achat
            s.place == Place.STORE && PRICE.matches(label.trim()) -> Kind.PAY
            parts.any(PUBLISH, "publier") -> Kind.PUBLISH
            s.place == Place.SOCIAL && (parts.any { PUBLISH_SOCIAL.matches(it) || Guards.whole("repondre", it) || Guards.whole("partager", it) }) &&
                (parts.any { it == "partager" || it == "share" || Guards.whole("partager", it) } || drafts(s.items).isNotEmpty()) -> Kind.PUBLISH
            parts.any { SEND.containsMatchIn(it) || Guards.starts("envoyer", it) && !Guards.starts("envoyer plus tard", it) } -> Kind.SEND
            parts.any(CALL, "appeler") -> Kind.CALL
            parts.any(INSTALL, "installer") -> Kind.INSTALL
            parts.any(ALLOW, "autoriser") -> Kind.ALLOW
            parts.any { GENERIC.matches(it) || Guards.whole("ok", it) } -> context(s, strict = false)
            parts.any { GENERIC_SOFT.matches(it) || Guards.whole("continuer", it) } -> context(s, strict = true)
            else -> null
        }
    }

    /** Fenêtre d'Android : désinstaller, installer ou accorder une autorisation. */
    private fun ofSystemDialog(s: Sight): Kind {
        val texts = s.items.map { words(it.label) }
        return when {
            texts.any { says(DELETE_TEXT, "dit supprimer", it) } -> Kind.DELETE
            s.pkg.contains("packageinstaller") && texts.any { says(INSTALL_TEXT, "dit installer", it) } -> Kind.INSTALL
            else -> Kind.ALLOW
        }
    }

    private fun forSearch(w: String) = says(SEARCH_FIELD, "chercher", w)
    private fun forWriting(w: String) = says(COMPOSER, "ecrire", w)
    private fun searching(s: Sight) = s.items.any { it.editable && forSearch(words(it.hint + " " + it.label)) }

    private val DELETE_TEXT = Regex("\\b(?:supprim\\w*|effac\\w*|desinstall\\w*|reinitialis\\w*|corbeille|delete\\w*|erase\\w*|uninstall\\w*|resili\\w*)\\b")
    private val WARNING = Regex("\\b(?:sera|seront|voulez|veux tu|etes vous sur|es tu sur|sur de|are you sure|will be|cannot be undone|definitive\\w*|irreversible|permanently)\\b")
    private val SEND_TEXT = Regex("\\b(?:envoyer|send)\\b")
    private val INSTALL_TEXT = Regex("\\b(?:installer|install)\\b")
    private val PAY_TEXT = Regex("\\b(?:total|montant|a payer|paiement|payer|virement|commande|achat|acheter|abonnement|debite\\w*|payment|amount|order|purchase)\\b")

    /** « OK », « Valider », « Continuer » : ce que ces boutons confirment dépend du texte affiché. [strict] : seulement une vraie question. */
    private fun context(s: Sight, strict: Boolean): Kind? {
        val texts = s.items.filter { !it.editable && !it.clickable && it.label.isNotBlank() }.map { it.label }
        fun asks(r: Regex, key: String) = texts.any { t -> words(t).let { says(r, key, it) && (t.contains('?') || says(WARNING, "attention", it)) } }
        return when {
            asks(DELETE_TEXT, "dit supprimer") -> Kind.DELETE
            asks(SEND_TEXT, "dit envoyer") -> Kind.SEND
            asks(INSTALL_TEXT, "dit installer") -> Kind.INSTALL
            !strict && texts.any { says(PAY_TEXT, "dit payer", words(it)) } && amount("", s.items).isNotEmpty() -> Kind.PAY
            else -> null
        }
    }

    // ------------------------------------------------------------------ ce que fait le geste

    /**
     * Faut-il l'accord de l'utilisateur avant ce geste ? null : non.
     * [label] : libellé de l'élément touché (null si le geste touche un endroit sans élément).
     */
    fun check(type: String, label: String?, s: Sight): Need? = when (type) {
        "tap", "long_press", "tap_xy" -> {
            val named = label?.takeIf { it.isNotBlank() }
            val kind = if (named != null) kindOf(named, s) else when {
                s.place == Place.PERMISSION -> ofSystemDialog(s)
                // Bouton sans nom à côté d'un message écrit : sans doute la flèche « Envoyer »
                hasDraft(s) -> if (s.place == Place.SOCIAL) Kind.PUBLISH else Kind.SEND
                else -> null
            }
            // Un appui long ouvre un menu, il n'envoie ni ne supprime rien
            if (type == "long_press" && kind != Kind.ALLOW) null else kind?.let { need(it, named.orEmpty(), s) }
        }
        "enter" -> enter(s)?.let { need(it, "", s) }
        else -> null
    }

    /** Un message est écrit dans un champ de conversation. */
    private fun hasDraft(s: Sight): Boolean = s.items.any {
        it.editable && it.typed.isNotBlank() && !forSearch(words(it.hint)) && (s.place == Place.CHAT || forWriting(words(it.hint)))
    }

    /** La touche Entrée envoie dans une conversation, publie dans un commentaire ; ailleurs elle cherche ou passe à la ligne. */
    private fun enter(s: Sight): Kind? {
        if (s.place == Place.MAIL) return null
        val f = s.items.firstOrNull { it.editable && it.focused } ?: s.items.firstOrNull { it.editable && it.typed.isNotBlank() } ?: return null
        if (forSearch(words(f.hint)) || (f.typed.isBlank() && forSearch(words(f.label)))) return null
        val composer = forWriting(words(f.hint))
        return when {
            s.place == Place.CHAT -> Kind.SEND
            s.place == Place.SOCIAL && (composer || f.typed.isNotBlank()) -> Kind.PUBLISH
            composer -> Kind.SEND
            else -> null
        }
    }

    private fun short(t: String, max: Int = 220) = t.trim().replace(Regex("\\s+"), " ").let { if (it.length <= max) it else it.take(max).substringBeforeLast(' ') + "…" }

    /** Ce qui entoure le nom en haut d'une conversation, sans être le nom. */
    private val NOT_A_RECIPIENT = Regex(
        "^(?:retour|back|navigate up|remonter|revenir|precedent|fermer|close|menu|plus|more|options?|autres?|rechercher?|search|appels?|appeler|call|video|voice|audio|photo|image|avatar|profil|profile|" +
            "infos?|details|en ligne|online|vu|vue|actif|active|hors ligne|offline|ecrit|est en train|typing|aujourd hui|hier|today|yesterday|messages?|discussions?|conversations?|nouveau message|new message|" +
            "envoyer|send|camera|emoji|stickers?|gif|joindre|attach|piece jointe|message ephemere|epingle|muet)\\b|^[\\d ]+$|chiffres? de bout en bout|end to end"
    )

    /** À qui part le message : le premier nom affiché en haut de la conversation (les éléments sont dans l'ordre de lecture). Vide si on ne sait pas. */
    fun recipient(s: Sight): String {
        if (s.place != Place.CHAT) return ""
        val before = s.items.indexOfFirst { it.editable }.let { if (it < 0) s.items.size else it }
        val names = s.items.take(minOf(before, 7)).filter { i ->
            val w = words(i.label)
            w.length in 2..50 && w.any { it.isLetter() } && !NOT_A_RECIPIENT.containsMatchIn(w) && !Guards.starts("pas un nom", w)
        }.map { it.label.substringBefore(" – ").trim() }
        // « Paul Martin en ligne » est la zone à toucher ; « Paul Martin », juste à côté, est le nom
        return names.firstOrNull()?.let { first -> names.filter { first.startsWith(it) }.minByOrNull { it.length } }.orEmpty()
    }

    /** Textes d'une fenêtre d'Android, hors boutons : ce qu'elle demande, et à propos de quelle appli. */
    private fun dialogTexts(s: Sight) = s.items.filter { !it.editable && !it.clickable && it.label.isNotBlank() }.map { it.label.trim() }.distinct()

    private val NOT_A_NAME = Regex("^(?:sponsorise\\w*|annonces?|publicite|retour|rechercher?|install\\w*|ouvrir|telecharg\\w*|gratuit|avis|top|nouveau)\\b|^[\\d ]*$|\\b(?:etoiles?|avis|telechargements?|millions?|achats integres)\\b")

    /** Le nom de l'appli au-dessus de ce bouton « Installer » : le premier texte depuis le bouton du même nom qui précède. */
    private fun nameAbove(s: Sight, label: String): String {
        val at = if (s.target in s.items.indices) s.target else s.items.indexOfFirst { it.label == label }
        if (at <= 0) return ""
        val from = (at - 1 downTo 0).firstOrNull { s.items[it].label == s.items[at].label }?.plus(1) ?: 0
        val texts = s.items.subList(from, at).filter { !it.editable && it.label.trim().length >= 2 && words(it.label).let { w -> !NOT_A_NAME.containsMatchIn(w) && !Guards.holds("pas une appli", w) } }
        return (texts.firstOrNull { !it.clickable } ?: texts.firstOrNull())?.label?.trim().orEmpty()
    }

    private fun need(kind: Kind, label: String, s: Sight): Need {
        val app = s.app.ifBlank { tr("cette appli") }
        val name = short(label.substringBefore(" – "), 60)
        val touch = if (name.isEmpty()) tr("Dans {0}, je valide.", app) else tr("Dans {0}, je touche « {1} ».", app, name)
        val system = s.place == Place.PERMISSION
        val dialog = if (system) dialogTexts(s) else emptyList()
        val installed = if (kind == Kind.INSTALL && !system) nameAbove(s, label) else ""
        val content = when {
            kind == Kind.SEND || kind == Kind.PUBLISH -> drafts(s.items)
            // Accorder une autorisation ne vaut que pour celle que la fenêtre d'Android demande
            kind == Kind.ALLOW -> dialog.joinToString(" ")
            else -> installed
        }
        val price = if (kind == Kind.PAY) amount(label, s.items) else ""
        val to = if (kind == Kind.SEND) recipient(s) else ""
        // Une question affichée ne vaut que si elle parle de ce geste : « Tu viens ce soir ? » est un message
        fun question(t: String) = '?' in t
        val asked = if (system && dialog.any { question(it) }) short(dialog.joinToString(". ") { it.trimEnd('.') }, 200)
            else s.items.firstOrNull { !it.editable && !it.clickable && question(it.label) && it.label.length <= 160 && names(kind, words(it.label)) }?.label?.trim()
        val agree = tr("C'est d'accord ?")
        val q = when (kind) {
            // Dire à qui, ou dire qu'on ne le voit pas : celui qui écoute ne lit pas toujours le haut de l'écran
            Kind.SEND -> listOf(
                when {
                    to.isNotEmpty() && content.isNotEmpty() -> tr("J'envoie à « {0} », dans {1} : « {2} ».", to, app, short(content))
                    to.isNotEmpty() -> tr("J'envoie à « {0} », dans {1}.", to, app)
                    content.isNotEmpty() -> tr("Dans {0}, j'envoie : « {1} ».", app, short(content))
                    else -> tr("Dans {0}, j'envoie.", app)
                },
                if (to.isEmpty() && s.place == Place.CHAT) tr("Je ne vois pas à qui : vérifie en haut de l'écran.") else "", agree
            ).filter { it.isNotEmpty() }.joinToString(" ")
            Kind.PUBLISH -> if (content.isNotEmpty()) tr("Dans {0}, je publie : « {1} ».", app, short(content)) + " " + agree else touch + " " + tr("Je publie ?")
            Kind.CALL -> (if (name.isEmpty()) tr("Dans {0}, je valide pour appeler.", app) else tr("Dans {0}, je touche « {1} » pour appeler.", app, name)) + " " + agree
            Kind.PAY -> when { price.isEmpty() || name.contains(price) -> touch; name.isEmpty() -> tr("Dans {0}, je valide, pour {1}.", app, price); else -> tr("Dans {0}, je touche « {1} », pour {2}.", app, name, price) } +
                " " + tr("C'est un paiement : tu es d'accord ?")
            Kind.DELETE -> if (asked != null) tr("{0} demande : « {1} » Je confirme ?", app, asked) else touch + " " + tr("Je supprime vraiment ?")
            Kind.INSTALL -> if (asked != null && system) tr("Le téléphone demande : « {0} » J'accepte ?", asked)
                else (if (installed.isEmpty()) tr("J'installe cette application depuis {0}.", app) else tr("J'installe « {0} » depuis {1}.", short(installed, 60), app)) + " " + agree
            Kind.ALLOW -> if (asked != null) tr("Le téléphone demande : « {0} » J'accepte ?", asked) else touch + " " + tr("J'accorde cette autorisation ?")
        }
        return Need(kind, q, content = content, to = to, amount = price)
    }

    // ------------------------------------------------------------------ ce que dit une question ou une demande

    private val VERBS = linkedMapOf(
        Kind.SEND to Regex("\\b(?:envoi\\w*|envoy\\w*|renvoi\\w*|repond\\w*|transf[ei]r\\w*|expedi\\w*)\\b"),
        Kind.CALL to Regex("\\b(?:appel(?:le|les|er|ez|ons)?|telephon(?:e|er|es)|compose(?:r)?)\\b"),
        Kind.PUBLISH to Regex("\\b(?:publi(?:e|er|es|cation)|post(?:er|es)|poste(?! d)|partag\\w*|tweet\\w*|comment(?:e|er|aire)|(?:mets|mettre|met) en (?:ligne|vente)|depos(?:e|er) (?:l|une|cette|mon) annonce)\\b"),
        Kind.PAY to Regex("\\b(?:pa(?:y|i)e?(?:r|s|ment|ement)?|achet\\w*|achat|command(?:e|er|es)|reserv\\w*|virement|souscri\\w*|abonn\\w*|encheri\\w*|regl(?:e|er) (?:la|le|les|l) (?:facture|commande|note|addition|achat))\\b"),
        Kind.DELETE to Regex("\\b(?:supprim\\w*|effac\\w*|desinstall\\w*|vid(?:e|er)|jet(?:te|er)|reinitialis\\w*|resili\\w*|clotur\\w*|bloqu\\w*|corbeille|quitt\\w* le groupe)\\b"),
        Kind.INSTALL to Regex("\\binstall\\w*\\b"),
        Kind.ALLOW to Regex("\\b(?:autoris\\w*|permission\\w*|(?:donn|accord)\\w* l acces)\\b")
    )

    /** Les gestes sensibles nommés dans une phrase. */
    fun kindsIn(text: String): Set<Kind> = words(text).let { w -> Kind.entries.filterTo(LinkedHashSet()) { names(it, w) } }

    private fun names(kind: Kind, w: String) = says(VERBS.getValue(kind), when (kind) {
        Kind.SEND -> "dit envoyer"; Kind.CALL -> "dit appeler"; Kind.PUBLISH -> "dit publier"; Kind.PAY -> "dit payer"
        Kind.DELETE -> "dit supprimer"; Kind.INSTALL -> "dit installer"; Kind.ALLOW -> "dit autoriser"
    }, w)
}
