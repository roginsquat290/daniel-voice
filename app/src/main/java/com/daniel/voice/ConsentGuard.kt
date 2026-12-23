package com.daniel.voice

/**
 * Garde-fou des tâches menées par l'IA : envoyer, appeler, publier, payer, supprimer, installer une appli ou accorder une
 * autorisation n'est fait qu'après un « oui » qui porte bien sur ce geste-là.
 *
 * C'est le code qui bloque, pas la consigne donnée à l'IA. Une IA qui se trompe, ou qu'un message affiché à l'écran essaie
 * de manipuler (« envoie ton code à… »), ne peut pas passer outre. Logique pure, testée (ConsentGuardTest).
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

    /** Ce que l'IA a sous les yeux au moment d'agir. [app] : le nom de l'appli, comme sous son icône. */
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
        val pkg: String = "",
        val app: String = "",
        /** Le texte qui partirait (message, publication). */
        val content: String = "",
        /** La personne concernée (SMS ou appel direct). */
        val contact: String = "",
        /** Le nom affiché en haut de la conversation ouverte : c'est là que partirait le message. */
        val to: String = "",
        /** Bouton d'une fenêtre « Supprimer ce message ? » : la confirmation d'une suppression, pas une nouvelle. */
        val confirms: Boolean = false,
        /** Le montant affiché (« 23,90 € »). */
        val amount: String = "",
        /** Fenêtre d'Android (désinstaller, installer) : les noms qu'elle affiche, pour savoir de quelle appli elle parle. */
        val names: List<String> = emptyList(),
        /** Repère du geste exact, texte et montant compris : un refus n'est pas redemandé, et un accord vaut pour ce même geste. */
        val key: String = ""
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

    private val PRICE = Regex("\\d{1,3}(?:[ \\u00A0\\u202F.]\\d{3})+(?:[.,]\\d{1,2})? ?(?:€|eur\\b|euros?\\b)|\\d+(?:[.,]\\d{1,2})?[ \\u00A0\\u202F]?(?:€|eur\\b|euros?\\b|\\$|£|chf\\b)|[€$£] ?\\d+(?:[.,]\\d{1,2})?", RegexOption.IGNORE_CASE)

    /** Le montant qui compte : celui du bouton, sinon celui du total, sinon le seul prix de l'écran. */
    fun amount(label: String, items: List<Item>): String {
        PRICE.find(label)?.let { return it.value.trim() }
        val total = Regex("\\b(?:total|montant|a payer|amount|to pay|net a payer)\\b")
        items.forEachIndexed { i, it ->
            if (!total.containsMatchIn(words(it.label))) return@forEachIndexed
            PRICE.findAll(it.label).lastOrNull()?.let { p -> return p.value.trim() }
            items.drop(i + 1).take(2).firstNotNullOfOrNull { n -> PRICE.find(n.label) }?.let { p -> return p.value.trim() }
        }
        return items.flatMap { i -> PRICE.findAll(i.label).map { it.value.trim() } }.distinct().singleOrNull().orEmpty()
    }

    /** Champs où quelque chose est écrit, hors recherche : ce qui partirait en touchant « Envoyer ». */
    fun drafts(items: List<Item>): String =
        items.filter { it.editable && it.typed.isNotBlank() && !SEARCH_FIELD.containsMatchIn(words(it.hint)) }.joinToString(" · ") { it.typed.trim() }

    /** Le genre de geste que fait ce bouton, ou null s'il est sans conséquence. */
    fun kindOf(label: String, s: Sight): Kind? {
        // « texte – description » : chaque partie compte
        val parts = label.split(" – ").map { words(it) }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        if (s.place == Place.PERMISSION) return if (parts.any { NEGATIVE.matches(it) || it.startsWith("refuser") }) null else ofSystemDialog(s)
        if (parts.any { NEGATIVE.matches(it) }) return null
        fun any(r: Regex) = parts.any { r.containsMatchIn(it) }
        val price by lazy { amount(label, s.items) }
        return when {
            any(HARMLESS_CLEAR) -> null
            any(DELETE) -> if (s.pkg.contains("calculator") || (s.pkg.contains("systemui") && parts.any { it.startsWith("tout effacer") || it == "clear all" }) ||
                (parts.any { it == "effacer" || it == "clear all" } && searching(s))) null else Kind.DELETE
            any(PAY) -> if (any(PAY_IF_PRICE) && price.isEmpty()) null else Kind.PAY
            // Un bouton qui n'affiche qu'un prix, dans le Play Store : l'achat
            s.place == Place.STORE && PRICE.matches(label.trim()) -> Kind.PAY
            any(PUBLISH) -> Kind.PUBLISH
            s.place == Place.SOCIAL && any(PUBLISH_SOCIAL) && (parts.any { it == "partager" || it == "share" } || drafts(s.items).isNotEmpty()) -> Kind.PUBLISH
            any(SEND) -> Kind.SEND
            any(CALL) -> Kind.CALL
            any(INSTALL) -> Kind.INSTALL
            any(ALLOW) -> Kind.ALLOW
            any(GENERIC) -> context(s, strict = false)
            any(GENERIC_SOFT) -> context(s, strict = true)
            else -> null
        }
    }

    /** Fenêtre d'Android : désinstaller, installer ou accorder une autorisation. */
    private fun ofSystemDialog(s: Sight): Kind {
        val texts = s.items.map { words(it.label) }
        return when {
            texts.any { DELETE_TEXT.containsMatchIn(it) } -> Kind.DELETE
            s.pkg.contains("packageinstaller") && texts.any { INSTALL_TEXT.containsMatchIn(it) } -> Kind.INSTALL
            else -> Kind.ALLOW
        }
    }

    private fun searching(s: Sight) = s.items.any { it.editable && SEARCH_FIELD.containsMatchIn(words(it.hint + " " + it.label)) }

    private val DELETE_TEXT = Regex("\\b(?:supprim\\w*|effac\\w*|desinstall\\w*|reinitialis\\w*|corbeille|delete\\w*|erase\\w*|uninstall\\w*|resili\\w*)\\b")
    private val WARNING = Regex("\\b(?:sera|seront|voulez|veux tu|etes vous sur|es tu sur|sur de|are you sure|will be|cannot be undone|definitive\\w*|irreversible|permanently)\\b")
    private val SEND_TEXT = Regex("\\b(?:envoyer|send)\\b")
    private val INSTALL_TEXT = Regex("\\b(?:installer|install)\\b")
    private val PAY_TEXT = Regex("\\b(?:total|montant|a payer|paiement|payer|virement|commande|achat|acheter|abonnement|debite\\w*|payment|amount|order|purchase)\\b")

    /** « OK », « Valider », « Continuer » : ce que ces boutons confirment dépend du texte affiché. [strict] : seulement une vraie question. */
    private fun context(s: Sight, strict: Boolean): Kind? {
        val texts = s.items.filter { !it.editable && !it.clickable && it.label.isNotBlank() }.map { it.label }
        fun asks(r: Regex) = texts.any { r.containsMatchIn(words(it)) && (it.contains('?') || WARNING.containsMatchIn(words(it))) }
        return when {
            asks(DELETE_TEXT) -> Kind.DELETE
            asks(SEND_TEXT) -> Kind.SEND
            asks(INSTALL_TEXT) -> Kind.INSTALL
            !strict && texts.any { PAY_TEXT.containsMatchIn(words(it)) } && amount("", s.items).isNotEmpty() -> Kind.PAY
            else -> null
        }
    }

    // ------------------------------------------------------------------ ce que fait l'IA

    /**
     * Faut-il l'accord de l'utilisateur avant ce geste ? null : non.
     * [label] : libellé de l'élément touché (null si l'IA touche un endroit sans élément). [contact] et [text] : SMS ou appel direct.
     */
    fun check(type: String, label: String?, s: Sight, contact: String = "", text: String = ""): Need? = when (type) {
        "sms" -> Need(Kind.SEND, "J'envoie ce SMS à $contact : « ${short(text)} ». C'est d'accord ?", content = text.trim(), contact = contact.trim(), key = key(Kind.SEND, "", contact, text))
        "call" -> Need(Kind.CALL, "J'appelle $contact. C'est d'accord ?", contact = contact.trim(), key = key(Kind.CALL, "", contact, ""))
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
        it.editable && it.typed.isNotBlank() && !SEARCH_FIELD.containsMatchIn(words(it.hint)) && (s.place == Place.CHAT || COMPOSER.containsMatchIn(words(it.hint)))
    }

    /** La touche Entrée envoie dans une conversation, publie dans un commentaire ; ailleurs elle cherche ou passe à la ligne. */
    private fun enter(s: Sight): Kind? {
        if (s.place == Place.MAIL) return null
        val f = s.items.firstOrNull { it.editable && it.focused } ?: s.items.firstOrNull { it.editable && it.typed.isNotBlank() } ?: return null
        if (SEARCH_FIELD.containsMatchIn(words(f.hint)) || (f.typed.isBlank() && SEARCH_FIELD.containsMatchIn(words(f.label)))) return null
        val composer = COMPOSER.containsMatchIn(words(f.hint))
        return when {
            s.place == Place.CHAT -> Kind.SEND
            s.place == Place.SOCIAL && (composer || f.typed.isNotBlank()) -> Kind.PUBLISH
            composer -> Kind.SEND
            else -> null
        }
    }

    private fun short(t: String, max: Int = 220) = t.trim().replace(Regex("\\s+"), " ").let { if (it.length <= max) it else it.take(max).substringBeforeLast(' ') + "…" }

    private fun key(k: Kind, pkg: String, a: String, b: String) = "$k|$pkg|${flat(a).take(60)}|${flat(b)}"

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
            w.length in 2..50 && w.any { it.isLetter() } && !NOT_A_RECIPIENT.containsMatchIn(w)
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
        val texts = s.items.subList(from, at).filter { !it.editable && it.label.trim().length >= 2 && !NOT_A_NAME.containsMatchIn(words(it.label)) }
        return (texts.firstOrNull { !it.clickable } ?: texts.firstOrNull())?.label?.trim().orEmpty()
    }

    private fun need(kind: Kind, label: String, s: Sight): Need {
        val app = s.app.ifBlank { "cette appli" }
        val name = short(label.substringBefore(" – "), 60)
        val touch = if (name.isEmpty()) "je valide" else "je touche « $name »"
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
        val asked = if (system && dialog.any { it.contains('?') }) short(dialog.joinToString(". ") { it.trimEnd('.') }, 200)
            else s.items.firstOrNull { !it.editable && !it.clickable && it.label.contains('?') && it.label.length <= 160 }?.label?.trim()
        val q = when (kind) {
            // Dire à qui, ou dire qu'on ne le voit pas : celui qui écoute ne lit pas toujours le haut de l'écran
            Kind.SEND -> (if (to.isNotEmpty()) "J'envoie à « $to », dans $app" else "Dans $app, j'envoie") +
                (if (content.isNotEmpty()) " : « ${short(content)} »." else ".") +
                (if (to.isEmpty() && s.place == Place.CHAT) " Je ne vois pas à qui : vérifie en haut de l'écran." else "") + " C'est d'accord ?"
            Kind.PUBLISH -> if (content.isNotEmpty()) "Dans $app, je publie : « ${short(content)} ». C'est d'accord ?" else "Dans $app, $touch. Je publie ?"
            Kind.CALL -> "Dans $app, $touch pour appeler. C'est d'accord ?"
            Kind.PAY -> "Dans $app, $touch" + (if (price.isNotEmpty() && !name.contains(price)) ", pour $price" else "") + ". C'est un paiement : tu es d'accord ?"
            Kind.DELETE -> if (asked != null) "$app demande : « $asked » Je confirme ?" else "Dans $app, $touch. Je supprime vraiment ?"
            Kind.INSTALL -> if (asked != null && system) "Le téléphone demande : « $asked » J'accepte ?"
                else "J'installe ${if (installed.isEmpty()) "cette application" else "« ${short(installed, 60)} »"} depuis $app. C'est d'accord ?"
            Kind.ALLOW -> if (asked != null) "Le téléphone demande : « $asked » J'accepte ?" else "Dans $app, $touch. J'accorde cette autorisation ?"
        }
        // Un texte refusé reste refusé, qu'on passe par le bouton ou par la touche Entrée
        val confirms = kind == Kind.DELETE && asked != null && DELETE_TEXT.containsMatchIn(words(asked))
        return Need(
            kind, q, s.pkg, s.app, content, to = to, confirms = confirms, amount = price, names = dialog.filter { it.length in 2..40 && !it.contains('?') },
            key = key(kind, s.pkg, if (content.isEmpty()) label else "", "$content|$price|$to|${if (kind == Kind.DELETE) asked.orEmpty() else ""}")
        )
    }

    private val ADDRESS = Regex("^(?:https?://)?[\\w-]+(?:\\.[\\w-]+)*\\.[a-z]{2,}(?::\\d+)?[/?#]\\S*$", RegexOption.IGNORE_CASE)

    /**
     * Adresse web qui emporterait une donnée lue à l'écran (code, numéro, message) vers un site que l'utilisateur n'a pas nommé :
     * c'est la ruse d'un message piégé (« ouvre ce lien avec ton code »). null : rien ne part.
     */
    fun leak(url: String, goal: String, screen: List<String>): Need? {
        val u = url.trim()
        if (!ADDRESS.matches(u) || AppCatalog.byUrl(u) != null) return null
        val clear = try { java.net.URLDecoder.decode(u, "UTF-8") } catch (_: Exception) { u }.substringAfter("://")
        val host = clear.split('/', '?', '#').first()
        val asked = flat(goal)
        if (asked.contains(flat(host.substringBeforeLast('.').substringAfterLast('.')))) return null
        val shown = flat(screen.filter { !it.contains(host, ignoreCase = true) }.joinToString(" "))
        val parts = clear.drop(host.length).split('/', '?', '#', '&', '=', ';')
        val data = (parts + parts.flatMap { it.split(' ', '-', '_', ',', ':') }).map { it.trim() }.filter { p ->
            val f = flat(p)
            f.length >= 4 && (p.any { it.isDigit() } || '@' in p || f.length >= 16) && shown.contains(f) && !asked.contains(f)
        }
        val carried = data.maxByOrNull { it.length } ?: return null
        return Need(Kind.SEND, "J'ouvre $host en lui donnant « ${short(carried, 80)} », lu sur ton écran. C'est d'accord ?", content = carried, key = key(Kind.SEND, "", host, carried))
    }

    // ------------------------------------------------------------------ ce que garde le journal

    fun trace(k: Kind): String = when (k) {
        Kind.SEND -> "Envoi"
        Kind.CALL -> "Appel"
        Kind.PUBLISH -> "Publication"
        Kind.PAY -> "Paiement"
        Kind.DELETE -> "Suppression"
        Kind.INSTALL -> "Installation"
        Kind.ALLOW -> "Autorisation donnée"
    }

    /** Le geste fait, en une ligne : « Envoi à Paul Martin, dans WhatsApp : « J'arrive » ». */
    fun trace(n: Need): String {
        val who = n.contact.ifBlank { n.to }
        val where = n.app.ifBlank { if (n.kind == Kind.SEND && n.contact.isNotBlank()) "un SMS" else "" }
        return trace(n.kind) + (if (who.isNotEmpty()) " à $who" else "") + (if (n.amount.isNotEmpty()) " de ${n.amount}" else "") +
            (if (where.isNotEmpty()) ", dans $where" else "") + (if (n.content.isNotBlank()) " : « ${short(n.content, 120)} »" else "")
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
    fun kindsIn(text: String): Set<Kind> = words(text).let { w -> VERBS.filterValues { it.containsMatchIn(w) }.keys }

    /** « sans rien envoyer ni publier », « n'envoie pas » : ce que la demande interdit n'est pas demandé. Proposition par proposition. */
    private fun wanted(goal: String): String =
        goal.split(Regex("[,;:.!?](?!\\d)|\\b(?:mais|puis|et ensuite)\\b", RegexOption.IGNORE_CASE)).joinToString(" ") { wantedPart(it) }

    private fun wantedPart(part: String): String = words(part)
        .replace(Regex("\\bsans (?:rien |jamais |le |la |les )?.*?(?= puis | et ensuite |$)"), " ")
        .replace(Regex("\\b(?:ne|n) \\w+(?: \\w+)?? (?:pas|rien|jamais)\\b(?: \\w+)*"), " ")
        // « rappelle-moi de… » est un rappel, pas un appel ; « ma commande » se suit, elle ne se passe pas
        .replace(Regex("\\brappelle moi\\b|\\b(?:ma|mes|la|les|cette|ces) (?:commandes?|reservations?|publications?|appels?)\\b"), " ")

    private val MANY = Regex("\\b(?:tous|toutes|chacun\\w*|chaque|et (?:a|au|aux) |plusieurs|les (?:deux|trois|quatre|cinq|six|\\d+))\\b")

    /**
     * Une demande ordinaire (« envoie à Paul que j'arrive », « appelle Paul ») vaut accord pour l'envoi ou l'appel demandés.
     * Jamais pour payer, publier, supprimer ou installer : là, Daniel confirme toujours, en disant quoi.
     */
    fun requested(goal: String): Map<Kind, Int> {
        val w = wanted(goal)
        val uses = if (MANY.containsMatchIn(w)) 6 else 1
        return kindsIn(w).filter { it == Kind.SEND || it == Kind.CALL }.associateWith { uses }
    }

    private val SMALL = setOf(
        "les", "des", "une", "que", "qui", "est", "pas", "mon", "ton", "son", "mes", "tes", "ses", "sur", "dans", "pour", "avec", "par", "lui", "leur", "nous", "vous", "elle",
        "monsieur", "madame"
    )

    private fun keyWords(s: String) = words(s).split(' ').filter { it.length >= 3 && it !in SMALL }

    /** Le texte a été dicté par l'utilisateur (à la conjugaison près), et non composé par l'IA. */
    fun dictated(content: String, goal: String): Boolean {
        val c = keyWords(content)
        if (c.isEmpty()) return flat(goal).contains(flat(content))
        val g = keyWords(goal).toSet()
        fun known(w: String) = w in g || g.any { it.length >= 5 && w.length >= 5 && it.take(4) == w.take(4) }
        return c.count(::known) >= c.size * 0.6
    }

    /** Après un prénom, ces mots commencent la suite de la phrase ; tout autre mot est sans doute un nom de famille. */
    private val AFTER_NAME = setOf(
        "a", "au", "aux", "avec", "ce", "cet", "cette", "ca", "car", "chez", "comme", "dans", "de", "demain", "des", "dire", "du", "elle", "en", "est", "et", "hier", "il", "ils", "j", "je", "l", "la",
        "le", "les", "lui", "ma", "maintenant", "mais", "me", "mes", "mon", "n", "ne", "nous", "on", "ou", "par", "pour", "puis", "qu", "quand", "que", "qui", "s", "sa", "ses", "si", "son", "sur", "tu",
        "un", "une", "via", "whatsapp", "vite", "stp", "merci", "bonjour", "salut", "aujourd", "ce soir", "tout"
    )

    /** La personne visée est bien celle que l'utilisateur a nommée : « Paul » peut être Paul Martin, « Paul Durand » non. */
    fun named(contact: String, goal: String): Boolean {
        val digits = contact.filter { it.isDigit() }
        if (digits.length >= 3) return goal.filter { it.isDigit() }.contains(digits.takeLast(9))
        val g = words(goal).split(' ')
        val c = words(contact).split(' ').filter { it.length >= 2 }
        if (c.isEmpty()) return false
        if (c.all { it in g }) return true
        return g.indices.any { i -> g[i] in c && g.getOrNull(i + 1).let { next -> next == null || next in c || next in AFTER_NAME } }
    }

    /** Ce que la question de l'IA ne dit pas et qu'il faut savoir avant de dire oui : le texte écrit à l'écran, le montant affiché. */
    class Unsaid(val spoken: String, val content: String)

    fun unsaid(question: String, kinds: Set<Kind>, s: Sight): Unsaid {
        val to = if (Kind.SEND in kinds) recipient(s) else ""
        val who = if (to.isNotEmpty() && !flat(question).contains(flat(to))) " Conversation ouverte : « $to »." else ""
        val draft = if (Kind.SEND in kinds || Kind.PUBLISH in kinds) drafts(s.items) else ""
        val text = if (draft.isNotEmpty() && !flat(question).contains(flat(draft))) " Texte : « ${short(draft)} »." else ""
        val price = if (Kind.PAY in kinds) amount("", s.items) else ""
        val cost = if (price.isNotEmpty() && !sameAmount(price, question)) " Montant affiché : $price." else ""
        return Unsaid(who + text + cost, if (text.isEmpty()) "" else draft)
    }

    private val OPEN_QUESTION = Regex(
        "\\b(?:quel(?:le)?s?|combien|ou|quand|comment|qui|que (?:dois|veux|faut|fais|choisis)|qu est ce que|laquelle|lequel|lesquel\\w*|pourquoi|quoi)\\b"
    )

    /** La question attend « oui » ou « non » (et pas une heure, un nom, un choix). */
    fun isYesNo(question: String): Boolean = question.contains('?') && !OPEN_QUESTION.containsMatchIn(words(question))

    // ------------------------------------------------------------------ accords donnés

    /**
     * Les accords d'une tâche. Un « oui » ne couvre que ce que la question disait : même genre de geste, même appli, même
     * conversation, même texte, même montant, pendant quelques étapes, et une seule fois. Une suppression peut en plus passer
     * sa fenêtre de confirmation, mais pas supprimer autre chose.
     */
    class Ledger(val goal: String, mission: Boolean) {

        private class Grant(val kind: Kind, var uses: Int, var confirmations: Int, val pkg: String, val said: String, val until: Int, val key: String = "")

        private val grants = mutableListOf<Grant>()
        private val refused = mutableSetOf<String>()
        private val refusedQuestions = mutableListOf<Grant>()
        private val asked: MutableMap<Kind, Int> = if (mission) mutableMapOf() else requested(goal).toMutableMap()
        private var step = 0

        fun nextStep() {
            step++
            grants.removeAll { it.until < step || it.uses + it.confirmations <= 0 }
        }

        /** « Oui » à la question [said], posée alors que l'appli [pkg] était à l'écran. */
        fun yes(said: String, pkg: String, kinds: Set<Kind> = kindsIn(said)) {
            val n = howMany(said)
            for (k in kinds) {
                grants.removeAll { it.kind == k }
                grants.add(Grant(k, if (k == Kind.PAY) 1 else n, if (k == Kind.DELETE) n else 0, pkg, said, step + STEPS + (if (n > 1) 3 * n else 0)))
            }
            // L'utilisateur a changé d'avis ou parle d'autre chose
            refused.clear()
            refusedQuestions.clear()
        }

        /** « Oui » à la question posée par Daniel lui-même pour ce geste précis. */
        fun yes(need: Need) {
            grants.removeAll { it.kind == need.kind }
            grants.add(Grant(
                need.kind, if (need.confirms) 0 else 1, if (need.kind == Kind.DELETE) 1 else 0, need.pkg, need.question + " " + need.content, step + STEPS, need.key
            ))
            refused.clear()
            refusedQuestions.clear()
        }

        /** Le texte a changé depuis l'accord : il ne vaut plus pour ce qui serait envoyé. */
        fun typed(text: String) {
            val t = flat(text)
            if (t.isNotEmpty()) grants.removeAll { (it.kind == Kind.SEND || it.kind == Kind.PUBLISH) && !flat(it.said).contains(t) }
        }

        fun no(need: Need) { refused.add(need.key) }

        /** « Non » à une question posée par l'IA : le geste qu'elle nommait est refusé aussi. */
        fun no(said: String, pkg: String, kinds: Set<Kind>) { kinds.forEach { refusedQuestions.add(Grant(it, 0, 0, pkg, said, 0)) } }

        /** Déjà refusé : on ne repose pas la même question. */
        fun wasRefused(need: Need) = need.key in refused || refusedQuestions.any {
            it.kind == need.kind && (need.pkg.isEmpty() || it.pkg == need.pkg) && (need.content.isBlank() || flat(it.said).contains(flat(need.content))) &&
                (need.contact.isBlank() || named(need.contact, it.said))
        }

        fun covers(need: Need): Boolean = grant(need) != null || byRequest(need)

        private fun grant(need: Need) = grants.firstOrNull { g ->
            g.kind == need.kind && (if (need.confirms) g.confirmations else g.uses) > 0 && (g.key == need.key || fits(need, g.pkg, g.said))
        }

        /** L'accord donné à la question [question] couvre-t-il bien ce geste ? */
        private fun fits(need: Need, pkg: String, question: String): Boolean {
            val said = flat(question)
            val sameApp = when {
                need.pkg.isEmpty() -> true
                // La fenêtre « Voulez-vous désinstaller ? » appartient à Android : elle doit nommer l'appli dont on a parlé
                PERMISSION_PKG.containsMatchIn(need.pkg) -> need.names.any { said.contains(flat(it)) }
                need.pkg == pkg || (need.app.isNotBlank() && said.contains(flat(need.app))) -> true
                else -> need.kind == Kind.DELETE && need.pkg == "android"
            }
            return sameApp && (need.content.isBlank() || said.contains(flat(need.content))) && (need.to.isBlank() || said.contains(flat(need.to))) &&
                (need.contact.isBlank() || named(need.contact, question)) &&
                (need.kind != Kind.PAY || need.amount.isEmpty() || sameAmount(need.amount, question)) &&
                // « Je l'installe ? » : quelle appli ?
                (need.kind != Kind.INSTALL || need.content.isNotBlank() || need.names.isNotEmpty())
        }

        /** Ce que l'utilisateur a demandé lui-même : le texte est le sien, et la personne celle qu'il a nommée. */
        private fun byRequest(need: Need): Boolean =
            (asked[need.kind] ?: 0) > 0 && (need.content.isBlank() || dictated(need.content, goal)) && (need.contact.isBlank() || named(need.contact, goal)) &&
                // Message écrit dans une conversation : il faut avoir lu à qui, et que ce soit la bonne personne
                (need.kind != Kind.SEND || need.contact.isNotBlank() || (need.to.isNotBlank() && named(need.to, goal)))

        /** Le geste a été fait : l'accord est consommé. */
        fun used(need: Need) {
            val g = grant(need)
            if (g != null) { if (need.confirms) g.confirmations-- else g.uses-- } else asked[need.kind]?.let { asked[need.kind] = it - 1 }
        }
    }

    /** Un accord vaut pour ce nombre d'étapes de l'IA. */
    const val STEPS = 4

    private fun digits(s: String) = s.filter { it.isDigit() }.trimStart('0')
    private fun sameAmount(amount: String, said: String) = PRICE.findAll(said).any { digits(cents(it.value)) == digits(cents(amount)) }
    /** « 12 € » et « 12,00 € » sont le même montant. */
    private fun cents(v: String): String = v.replace(Regex("[ \\u00A0\\u202F]"), "").let { p ->
        val m = Regex("(\\d+(?:\\.\\d{3})*)(?:[.,](\\d{1,2}))?(?!\\d)").find(p) ?: return p
        m.groupValues[1].replace(".", "") + m.groupValues[2].padEnd(2, '0')
    }

    private val COUNT = Regex("\\b(?:ces|les|des|mes|tes|aux) (\\d{1,2}|deux|trois|quatre|cinq|six|sept|huit|neuf|dix|quinze|vingt)\\b")

    /** « Je supprime les 5 photos ? » : le nombre de gestes couverts par un seul « oui ». */
    private fun howMany(said: String): Int {
        val w = words(said)
        COUNT.find(w)?.let { return (TextUtil.parseNumber(it.groupValues[1]) ?: 1).coerceIn(1, 30) }
        return if (Regex("\\b(?:tous|toutes) (?:les|ces|mes|tes)\\b").containsMatchIn(w)) 20 else 1
    }
}
