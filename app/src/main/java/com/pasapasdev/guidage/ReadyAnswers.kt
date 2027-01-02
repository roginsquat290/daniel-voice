package com.pasapasdev.guidage

/**
 * Les questions que l'on pose le plus à Google sur son téléphone, et ce que l'on en sait de sûr. L'IA répond en s'appuyant dessus
 * ([AnswerAi]) ; sans IA, ou si elle ne répond pas, c'est la réponse de secours, sans internet ni autorisation. Une question n'est
 * reconnue que si chacun de ses mots est compris : « supprimer une photo sur Instagram » n'est pas « supprimer un compte Instagram ».
 *
 * Les gestes viennent des aides officielles de Google, Xiaomi, Samsung, Microsoft et Apple (docs/DEVELOPPEMENT.md). Logique pure, sans
 * Android ni réseau (ReadyAnswersTest).
 */
object ReadyAnswers {

    /** Les gestes changent d'une marque à l'autre. */
    enum class Brand {
        XIAOMI, SAMSUNG, OTHER;

        companion object {
            /** [name] : le fabricant donné par Android. */
            fun of(name: String?): Brand = when (TextUtil.norm(name)) {
                "xiaomi", "redmi", "poco" -> XIAOMI
                "samsung" -> SAMSUNG
                else -> OTHER
            }

            /** Sur un téléphone de Google, le bouton Marche est au-dessus du volume. */
            fun powerFirst(name: String?): Boolean = TextUtil.norm(name) == "google"
        }
    }

    /** Ce que fait un bouton de la réponse. */
    sealed interface Go {
        /** Une page officielle, dans le navigateur. */
        data class Page(val url: String) : Go
        /** Une autre de ces réponses. */
        data class Other(val key: String) : Go
        data object Photos : Go
        /** Un PDF à choisir, puis à remplir dans Google Drive. */
        data object PickPdf : Go
        /** Un PDF à choisir, puis à changer dans Word. */
        data object EditPdf : Go
        data object AddGoogle : Go
        data object WhatsApp : Go
        data object Camera : Go
    }

    class Button(val label: String, val go: Go)

    /** Des gestes à faire dans l'ordre, ou des signes à regarder. */
    class Part(val title: String, val steps: List<String>)

    /** [question] : telle qu'elle se lit dans la liste. [said] : ce que Guidâge dit, affiché en premier. [good] : bon à savoir. */
    class Answer(
        val key: String, val question: String, val said: String, val parts: List<Part> = emptyList(),
        val good: List<String> = emptyList(), val buttons: List<Button> = emptyList()
    )

    const val CAPTURE = "capture"
    const val COMPUTER = "capture_pc"
    const val WHERE = "capture_ou"
    const val QR = "qr"
    const val HIDDEN = "masque"
    const val BLOCKED = "bloque"
    const val INSTAGRAM = "instagram"
    const val FACEBOOK = "facebook"
    /** Changer le texte d'un PDF ; puis le remplir, le signer, le surligner. */
    const val PDF = "pdf"
    const val PDF_FILL = "pdf_remplir"
    const val MAIL = "mail"
    /** Un réglage : Guidâge ouvre la page au lieu d'expliquer ([SettingsGuide]). */
    const val HOTSPOT = "partage"
    /** Le numéro s'écrit sur la page ([UnknownNumber]). */
    const val NUMBER = "numero"

    /** Composé avant un numéro, ce code cache le sien pour cet appel. L'Amérique du Nord et le Royaume-Uni ont le leur. */
    val HIDE_ME: String get() = when (Lang.country) { "US", "CA" -> "*67"; "GB" -> "141"; else -> "#31#" }

    /** La liste « Questions fréquentes », de la plus posée à la moins posée. */
    val LIST = listOf(NUMBER, CAPTURE, COMPUTER, INSTAGRAM, HIDDEN, BLOCKED, HOTSPOT, QR, FACEBOOK, MAIL, PDF, PDF_FILL)

    fun question(key: String): String = tr(asked(key))

    /** La question en français. */
    private fun asked(key: String): String = when (key) {
        CAPTURE -> "Comment faire une capture d'écran ?"
        COMPUTER -> "Comment faire une capture d'écran sur un ordinateur ?"
        WHERE -> "Où sont mes captures d'écran ?"
        QR -> "Comment scanner un QR code ?"
        HIDDEN -> "Comment appeler en masqué ?"
        BLOCKED -> "Comment savoir si on m'a bloqué sur WhatsApp ?"
        INSTAGRAM -> "Comment supprimer un compte Instagram ?"
        FACEBOOK -> "Comment supprimer un compte Facebook ?"
        PDF -> "Comment modifier un PDF ?"
        PDF_FILL -> "Comment remplir ou signer un PDF ?"
        MAIL -> "Comment créer une adresse mail ?"
        HOTSPOT -> "Comment partager ma connexion internet ?"
        NUMBER -> "À qui est ce numéro ?"
        else -> ""
    }

    // ------------------------------------------------------------------ reconnaître la question

    /** [need] : dans chacune de ces familles, au moins un mot est dit. [may] : ce qui peut s'y ajouter sans changer la réponse. [sign] : tournure exigée. */
    private class Topic(val key: String, vararg need: String, may: String = "", val sign: Regex? = null, also: String = "") {
        val need = need.map { it.split('|').toSet() }
        val known = this.need.flatten().toSet() + may.split('|')
        /** Dans une autre langue, où [sign] ne se lit pas : au moins un de ces mots aussi. */
        val also = also.split('|').filter { it.isNotEmpty() }.toSet()
    }

    /** Écrits de plusieurs façons, ces mots n'en font plus qu'un. Des mots entiers, dans l'ordre où ils se simplifient. */
    private val SAME = listOf(
        "wh?at{1,2}h?s?h? ?a{1,2}p{1,2}|what s app" to "whatsapp",
        "face book|fb" to "facebook",
        "insta|insta gram" to "instagram",
        "(?:ordinateur|pc|ordi) (?:portable|fixe|windows)|laptop" to "ordinateur",
        "sans (?:utiliser |toucher |appuyer sur )?(?:les |le |aucun )?boutons?(?: physiques?)?" to "",
        "(?:impression|copie|photo|prise|image|photocopie) (?:de |d |de l |de mon |de ton |de son )?ecran|(?:imprimer|copier|photographier|capturer|capture)(?: l| mon| un| son)? ecran|captures (?:d )?ecran|" +
            "capture (?:de |d |de l |de mon )ecran|(?:screen|print) ?shots?|print ?screen|screens?" to "capture",
        "qui defile|en defilement|avec defilement" to "defilante",
        "flash ?codes?|codes? barres?|qr ?codes?|codes? qr|qr" to "qrcode",
        "(?:adresse|boite|compte|messagerie)s? (?:mails?|e ?mails?|gmail|g mail|google|electronique)|gmail" to "adressemail",
        "(?:ne pas|sans) (?:afficher|montrer|donner|faire apparaitre|faire voir|reveler)" to "masquer",
        "en (?:numero |appel |mode )?(?:inconnu|prive|anonyme|cache|incognito|masquee?)|numero prive" to "masque numero",
        "partages? (?:de |d |de la |de sa |de ma )?(?:connexion|internet|4g|5g|donnees)|partager (?:(?:la|ma|sa|une|de|l|mon|son|les|mes|ses) )*(?:connexion|internet|4g|5g|donnees)|connexion partagee|" +
            "point d acces|hot ?spots?|tethering|comme (?:un )?modem|mode modem" to "partage",
        "s il (?:te|vous) plait|(?:je |j )?(?:n |ne )?(?:arrive|sais|reussis|parviens) (?:pas|plus)(?: a| comment)?|qu est ce qu(?: il|on|e| on)? (?:faut|dois|doit)|est ce qu(?:e| on| il)?|" +
            "quelle est la|quel est le|c est quoi" to ""
    ).map { (from, to) -> Regex("(?<= )(?:$from)(?= )") to to }

    /** Mots qui posent la question sans en changer le sens. */
    private val ASKING = (
        "comment|coment|commen|coma|cmt|on|je|j|tu|il|y|faut|fait|fais|faire|peut|peux|puis|pourrais|pourrait|pouvoir|dois|doit|savoir|sais|dis|dites|dire|moi|me|m|te|t|montre|montrer|montres|" +
            "explique|expliquer|apprends|apprendre|aide|aider|guide|veux|voudrais|aimerais|souhaite|cherche|besoin|ai|que|qu|technique|methode|astuce|manip|manipulation|marche|suivre|moyen|solution|facon|procedure|" +
            "etapes|facilement|facile|simplement|simple|rapidement|rapide|vite|gratuitement|gratuit|bien|merci|stp|svp|guidage|bonjour|salut|bonsoir|ca|cela|possible|alors|donc|" +
            "a|au|aux|d|de|des|du|l|la|le|les|un|une|mon|ma|mes|ton|ta|tes|son|sa|ses|ce|cet|cette|ces|en|sur|avec|dans|depuis|via|pour|par|et|s|se"
        ).split('|').toSet()

    private val XIAOMI = setOf("xiaomi", "redmi", "poco", "mi")
    private val SAMSUNG = setOf("samsung", "galaxy")
    private val OTHERS = setOf("google", "pixel", "huawei", "honor", "oppo", "motorola", "moto", "sony", "xperia", "oneplus", "nokia", "realme", "vivo", "wiko", "crosscall", "fairphone", "nothing")
    private val PHONE = XIAOMI + SAMSUNG + OTHERS + "telephone|portable|smartphone|mobile|tel|cellulaire|android|tablette|note|pro|plus|ultra|lite|max|mini|fe|fold|flip|z".split('|')
    /** « A54 », « S24 », « 13T ». */
    private val MODEL = Regex("[a-z]?\\d{1,3}[a-z]{0,2}")
    private val APPLE = setOf("iphone", "ipad", "ios", "apple")
    private val COMPUTERS = "ordinateur|pc|ordi|windows|mac|macbook|imac|clavier"

    private const val DELETE = "supprimer|suppression|supprime|fermer|fermeture|ferme|cloturer|effacer|efface|desactiver|desactivation|desactive|resilier|quitter|enlever|retirer|desinscrire|desinscription|detruire"
    private const val PAPER = "document|documents|fichier|fichiers|doc|texte|formulaire|ligne|word|drive|internet|application|appli|logiciel|payer|ordinateur|pc|ordi|windows|mac"
    private const val ACCOUNT = "compte|comptes|profil|definitivement|definitif|definitive|completement|temporairement|totalement|ligne|internet|application|appli"
    /** Sans le mot « compte », « supprime Instagram » et « supprimer Instagram de mon téléphone » parlent de l'appli. */
    private val AN_ACCOUNT = Regex("\\b(?:comptes?|profil)\\b|^(?!.*\\b(?:appli|application|app|d[eu] (?:mon |ton |son |ce )?(?:telephone|portable|smartphone|mobile|tel))\\b).*\\b(?:supprimer|suppression|fermer|cloturer|desactiver|resilier|quitter|desinscrire|desinscription)\\b")

    /** Dans l'ordre : la première qui convient. */
    private val TOPICS = listOf(
        Topic(COMPUTER, "capture|captures|capturer", COMPUTERS, may = "prendre|prends|realiser|effectuer|entiere|partie|toute|page|longue|touche|touches|raccourci|hp|asus|lenovo|dell|acer|msi|air"),
        Topic(
            WHERE, "capture|captures", may = "ou|retrouver|trouver|trouvent|trouve|vont|voir|dossier|album|affiche|afficher|ouvre|ouvrir|regarder|sont|est|passees|passe|passent|enregistrees|enregistree|enregistrent|rangees|stockees|quel|galerie|photos",
            sign = Regex("\\b(?:ou|retrouver|trouver|trouvent|trouve|vont|voir|dossier|album)\\b|^ (?:(?:montre|affiche|ouvre)(?: moi)? )?mes captures? "), also = "ou|trouver|dossier|voir"
        ),
        Topic(
            CAPTURE, "capture|captures|capturer", may = "prendre|prends|realiser|effectuer|longue|defilante|deroulante|entiere|complete|toute|page|site|message|messages|conversation|discussion|sms|whatsapp|facebook|messenger|bouton|boutons|main|doigt|doigts|trois|touche|touches|raccourci",
            // « Montre-moi les captures » n'est pas une question
            sign = Regex("\\b(?:comment|coment|commen|cmt|faire|fais|fait|prendre|prends|realiser|effectuer|capturer|technique|methode|astuce|manip|touches?|boutons?|raccourci|longue|telephone|portable|smartphone|android|tablette|${(XIAOMI + SAMSUNG + OTHERS).joinToString("|")})\\b|^ (?:capture d ecran|screenshot) $")
        ),
        Topic(QR, "qrcode", "scanner|scan|scanne|scannes|scanning|lire|lis|lecture|lecteur|flasher|flash|flashe|ouvrir|utiliser|decoder|dechiffrer|viser", may = "prendre|appareil|photo|camera|wifi|menu|restaurant|affiche|papier|application|appli"),
        Topic(
            HIDDEN, "masque|masquer|masquee|masques|cache|cacher|cachee|anonyme|anonymement", "appeler|appel|appels|appelle|telephoner|numero|passer",
            may = "mettre|mode|quelqu|personne|temporairement|definitivement|tout|temps|tous|toujours|fixe|orange|free|sfr|bouygues|sosh|appelant|identite|identifiant|affichage|quand|lorsque|activer|code",
            // « Appelle le 06… en masqué » : cet appel est à passer
            sign = Regex("^(?!.* (?:le|au|du) \\d)")
        ),
        Topic(
            BLOCKED, "bloque|bloquee|bloques|bloquer", "whatsapp", may = "si|quelqu|contact|personne|ami|amie|copain|copine|numero|voir|verifier|reconnaitre|signes|signe|suis|ete|etre|est|ont|avoir|as|qui|nous|vous|elle",
            // « Bloquer quelqu'un » et « qui j'ai bloqué » sont d'autres questions
            sign = Regex("\\b(?:(?:m|nous|vous) (?:a|as|ont|avait|aurait|ait)|(?:personne|contact|amie?|copain|copine|elle|il|quelqu un) a|(?:ai|a) ete|suis(?: je)?|etre|est) (?:ete )?bloque"), also = "savoir|si|voir"
        ),
        Topic(INSTAGRAM, DELETE, "instagram", may = "$ACCOUNT|page", sign = AN_ACCOUNT, also = "compte"),
        Topic(FACEBOOK, DELETE, "facebook", may = ACCOUNT, sign = AN_ACCOUNT, also = "compte"),
        // « Modifier un formulaire pour le signer » : on le remplit, son texte ne change pas
        Topic(PDF_FILL, "remplir|remplis|rempli|annoter|signer|signature|ecrire|surligner|completer", "pdf", may = "$PAPER|modifier|editer|ou"),
        Topic(PDF, "modifier|modification|modifie|modifiable|editer|edition|changer|corriger", "pdf", may = PAPER),
        Topic(MAIL, "creer|cree|creation|avoir|nouvelle|nouveau|obtenir|faire", "adressemail", may = "gratuite|deuxieme|seconde|autre|personnelle|perso|premiere|internet|electronique"),
        Topic(HOTSPOT, "partage|partager", "partage|connexion", may = "activer|active|mettre|mets|place|utiliser|configurer|lancer|allumer|connexion|wifi|wi|fi|usb|bluetooth|cable|vers|ordinateur|pc|ordi|tele|tv|televiseur|console|autre|appareil|quelqu|internet|donnees|mobiles|4g|5g")
    )

    /** Un numéro de téléphone, une date : la phrase parle d'autre chose. */
    private val A_NUMBER = Regex("\\d{4}|(?:\\b\\d+ ){3}")

    /** « Cherche sur Google comment… » : la recherche demandée passe avant la réponse prête. */
    private val ON_THE_WEB = Regex("^(?:fais (?:moi )?une |lance une )?(?:recherche|cherche|trouve|regarde)\\b.* (?:internet|google|web|net)\\b|^google ")

    private fun plain(raw: String) = TextUtil.norm(raw).replace("'", " ").replace(Regex("\\s+"), " ").trim()

    /** La question reconnue, ou null. */
    fun key(raw: String): String? = read(raw)?.first?.key

    /** La réponse à cette question, pour ce téléphone ([brand]) ou celui que la question nomme. Null : ce n'en est pas une. */
    fun find(raw: String, brand: Brand): Answer? {
        val (topic, words) = read(raw) ?: return null
        val named = when {
            words.any { it in SAMSUNG } -> Brand.SAMSUNG
            words.any { it in XIAOMI } -> Brand.XIAOMI
            words.any { it in OTHERS } -> Brand.OTHER
            else -> brand
        }
        if (topic.key == COMPUTER && words.any { it.startsWith("mac") || it == "imac" }) return computer(mac = true)
        return of(topic.key, named)
    }

    /**
     * La même chose dans une autre langue. Une question de la liste est reconnue telle quelle ; sinon, chaque mot devient le mot français qui
     * le dit ([Gloss]), et un mot inconnu n'est admis que s'il nomme un téléphone.
     */
    private fun elsewhere(raw: String): Pair<Topic, List<String>>? {
        val asked = plain(raw)
        TOPICS.firstOrNull { plain(question(it.key)) == asked }?.let { return it to emptyList() }
        val gloss = Lang.now.book.gloss
        val said = gloss.said(raw, emptyList())
        if (said.bits.any { it.mark == "!" }) return null
        // « Create a Gmail account » : tous ses mots sont connus, et Gmail n'y est pas une appli
        val all = gloss.read(raw)
        val names = if (all.any { it.unknown }) said.unknown.flatMap { it.words } else emptyList()
        if (names.any { it !in PHONE && it !in APPLE && !MODEL.matches(it) }) return null
        val words = if (all.any { it.unknown }) said.words.toList() + listOfNotNull(said.service?.key) else all.flatMap { it.to.orEmpty() }.distinct()
        for (t in TOPICS) {
            if (t.need.any { family -> words.none { it in family } } || t.also.isNotEmpty() && words.none { it in t.also }) continue
            if (words.all { it in t.known || it in ASKING || it in PHONE || it in t.also }) return t to words + names
        }
        return null
    }

    private fun read(raw: String): Pair<Topic, List<String>>? {
        if (!Lang.french) return elsewhere(raw)
        var text = " ${plain(raw)} "
        val asked = text
        if (ON_THE_WEB.containsMatchIn(text.trim())) return null
        for ((from, to) in SAME) text = from.replace(text, " $to ").replace(Regex("\\s+"), " ")
        val words = text.split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty() || words.size > 24 || A_NUMBER.containsMatchIn(text)) return null
        for (t in TOPICS) {
            if (t.need.any { family -> words.none { it in family } }) continue
            if (t.sign?.containsMatchIn(asked) == false) continue
            // Les pages d'Instagram et de Facebook sont les mêmes sur un iPhone
            val apple = t.key == INSTAGRAM || t.key == FACEBOOK
            if (words.all { it in t.known || it in ASKING || it in PHONE || MODEL.matches(it) || apple && it in APPLE || it == "ordinateur" && apple }) return t to words
        }
        return null
    }

    // ------------------------------------------------------------------ les réponses

    /** La réponse écrite pour [key]. Null pour un réglage ou un numéro, que Guidâge traite autrement. */
    fun of(key: String, brand: Brand): Answer? = when (key) {
        CAPTURE -> capture(brand)
        COMPUTER -> computer(mac = false)
        WHERE -> where()
        QR -> qr()
        HIDDEN -> hidden(brand)
        BLOCKED -> blocked()
        INSTAGRAM -> instagram()
        FACEBOOK -> facebook()
        PDF -> pdf()
        PDF_FILL -> fill()
        MAIL -> mail()
        else -> null
    }

    /** Tout est écrit en français, et traduit ici. {0} : le code qui cache son numéro. */
    private fun answer(key: String, said: String, parts: List<Part>, good: List<String>, vararg buttons: Button): Answer {
        return Answer(key, question(key), tr(said, HIDE_ME), parts.map { p -> Part(tr(p.title), p.steps.map { tr(it, HIDE_ME) }) }, good.map { tr(it) }, buttons.map { Button(tr(it.label), it.go) })
    }

    private fun capture(brand: Brand) = answer(
        CAPTURE,
        when (brand) {
            Brand.XIAOMI -> "Appuie en même temps sur le bouton Marche et sur Volume moins. Sur un Xiaomi, tu peux aussi glisser trois doigts vers le bas."
            Brand.SAMSUNG -> "Appuie en même temps sur le bouton Marche et sur Volume moins. Sur un Samsung, tu peux aussi passer la tranche de la main sur l'écran."
            Brand.OTHER -> "Appuie en même temps sur le bouton Marche et sur Volume moins."
        },
        listOfNotNull(
            Part("Avec les boutons", listOf(
                "Affiche ce que tu veux garder.",
                "Appuie en même temps sur le bouton Marche et sur Volume moins, une seconde environ.",
                "Relâche. Un aperçu apparaît au bord de l'écran : c'est fait."
            )),
            when (brand) {
                Brand.XIAOMI -> Part("Avec trois doigts", listOf(
                    "Fais glisser trois doigts vers le bas, au milieu de l'écran.",
                    "Rien ne se passe ? Active ce geste : Paramètres, Paramètres supplémentaires, Raccourcis gestuels, Prendre une capture d'écran."
                ))
                Brand.SAMSUNG -> Part("Avec la main", listOf(
                    "Passe la tranche de la main sur l'écran, d'un bord à l'autre.",
                    "Rien ne se passe ? Active ce geste : Paramètres, Fonctions avancées, Mouvements et gestes, Balayer pour capturer."
                ))
                Brand.OTHER -> null
            },
            Part("Une page plus longue que l'écran", listOf(
                "Fais la capture.",
                when (brand) {
                    Brand.XIAOMI -> "Touche l'aperçu, puis « Faire défiler »."
                    Brand.SAMSUNG -> "Dans la barre qui s'affiche, touche l'icône aux deux flèches vers le bas."
                    Brand.OTHER -> "Touche « Capturer plus », sous l'aperçu. Il faut Android 12 ou plus récent."
                }
            ))
        ),
        listOf(
            "Elle est rangée avec tes photos, dans l'album Captures d'écran.",
            "Les applis des banques et la navigation privée l'interdisent souvent."
        ),
        Button("Voir mes photos", Go.Photos), Button("Et sur un ordinateur ?", Go.Other(COMPUTER))
    )

    internal fun computer(mac: Boolean): Answer {
        val windows = listOf(
            Part("Windows : une partie de l'écran", listOf("Appuie en même temps sur les touches Windows, Maj et S.", "Entoure ce que tu veux garder avec la souris.", "Colle l'image où tu veux avec Ctrl et V.")),
            Part("Windows : tout l'écran", listOf("Appuie sur la touche Impr. écran.", "Colle l'image où tu veux avec Ctrl et V."))
        )
        val apple = Part("Mac", listOf("Tout l'écran : appuie en même temps sur Majuscule, Commande et 3.", "Une partie : appuie sur Majuscule, Commande et 4, puis entoure-la.", "L'image arrive sur le bureau."))
        return answer(
            COMPUTER,
            if (mac) "Sur un Mac, appuie en même temps sur Majuscule, Commande et 4, puis entoure ce que tu veux garder. Avec 3 au lieu de 4, tu prends tout l'écran."
            else "Sous Windows, appuie en même temps sur les touches Windows, Maj et S, puis entoure ce que tu veux garder.",
            if (mac) listOf(apple) + windows else windows + apple,
            listOf("Sous Windows, l'outil Capture d'écran garde aussi l'image dans le dossier Images, puis Captures d'écran."),
            Button("Et sur mon téléphone ?", Go.Other(CAPTURE))
        )
    }

    private fun where() = answer(
        WHERE, "Elles sont avec tes photos, dans l'album Captures d'écran.",
        listOf(Part("Dans Google Photos", listOf("Ouvre Photos.", "Touche Collections, en bas de l'écran.", "Sous « Sur cet appareil », ouvre Captures d'écran."))),
        listOf("Avec une autre appli de photos, cherche l'onglet Albums."),
        Button("Voir mes photos", Go.Photos)
    )

    private fun qr() = answer(
        QR, "Ouvre l'appareil photo, vise le code et touche le lien qui s'affiche.",
        listOf(Part("Avec l'appareil photo", listOf("Ouvre l'appareil photo de ton téléphone.", "Vise le code, sans prendre de photo.", "Touche le lien qui s'affiche."))),
        listOf(
            "Lis l'adresse avant d'ouvrir le lien : un faux code collé sur une affiche ou un parcmètre peut mener à un site piégé."
        ),
        Button("Ouvrir l'appareil photo", Go.Camera)
    )

    private fun hidden(brand: Brand) = answer(
        HIDDEN, if (Lang.french && HIDE_ME == "#31#") "Compose dièse, 31, dièse, puis le numéro. Le tien ne s'affiche pas, pour cet appel seulement." else "Compose {0}, puis le numéro. Le tien ne s'affiche pas, pour cet appel seulement.",
        listOf(
            Part("Toi-même, dans l'appli Téléphone", listOf("Ouvre le clavier de l'appli Téléphone.", "Écris {0} puis le numéro, sans espace.", "Appelle.")),
            Part("Pour tous tes appels", when (brand) {
                Brand.SAMSUNG -> listOf("Dans l'appli Téléphone, touche les trois points, puis Paramètres.", "Touche Services supplémentaires, puis « Affichage de votre ID appelant ».", "Choisis Jamais.")
                else -> listOf("Dans l'appli Téléphone, ouvre le menu, puis Paramètres.", "Touche Comptes d'appel, ta carte SIM, puis Autres paramètres.", "Touche Numéro de l'appelant, puis Masquer le numéro.")
            })
        ),
        if (Lang.country in UnknownNumber.FRANCE) listOf(
            "C'est gratuit, chez tous les opérateurs français.",
            "Le 15, le 17, le 18 et le 112 voient quand même ton numéro.",
            "Ça ne marche pas pour les SMS, et certaines personnes refusent les appels masqués."
        ) else listOf("Les secours voient quand même ton numéro.", "Ça ne marche pas pour les SMS, et certaines personnes refusent les appels masqués.")
    )

    private fun blocked() = answer(
        BLOCKED, "WhatsApp ne le dit jamais. Mais quatre signes réunis le laissent penser : plus de « en ligne », plus de photo, une seule coche, et des appels qui ne passent pas.",
        listOf(Part("Les quatre signes", listOf(
            "Tu ne vois plus « en ligne », ni l'heure de sa dernière connexion.",
            "Sa photo de profil a disparu, ou ne change plus.",
            "Tes messages gardent une seule coche grise : envoyés, jamais reçus.",
            "Tes appels WhatsApp n'aboutissent pas."
        ))),
        listOf(
            "Un signe seul ne prouve rien : un téléphone éteint, sans réseau, ou des réglages de confidentialité font la même chose.",
            "Aucune appli ne peut te donner une réponse sûre. Méfie-toi de celles qui le promettent."
        ),
        Button("Ouvrir WhatsApp", Go.WhatsApp)
    )

    private const val COPY = "Garde d'abord tes photos : demande une copie de tes informations avant de supprimer."

    private fun instagram() = answer(
        INSTAGRAM, "Ouvre la page de suppression d'Instagram, choisis une raison, écris ton mot de passe et valide. Tu as trente jours pour changer d'avis.",
        listOf(
            Part("Sur la page d'Instagram", listOf(COPY, "Touche « Ouvrir la page d'Instagram » et connecte-toi au compte à supprimer.", "Choisis une raison dans la liste.", "Écris ton mot de passe, puis touche Supprimer.")),
            Part("Ou dans l'appli", listOf("Ouvre ton profil, puis le menu, en haut à droite.", "Touche Espace Comptes, puis Informations personnelles.", "Touche Propriété et contrôle du compte, puis Désactivation ou suppression."))
        ),
        listOf(
            "Supprimer l'appli de ton téléphone ne ferme pas le compte.",
            "Reconnecte-toi avant trente jours et la suppression s'annule. Tout effacer peut prendre quatre-vingt-dix jours.",
            "Pour une simple pause, choisis « Désactiver » : le compte est caché et revient quand tu te reconnectes."
        ),
        Button("Ouvrir la page d'Instagram", Go.Page("https://www.instagram.com/accounts/remove/request/permanent/")),
        Button("Comment garder une copie", Go.Page("https://www.facebook.com/help/instagram/181231772500920/"))
    )

    private fun facebook() = answer(
        FACEBOOK, "Ouvre la page de suppression de Facebook, choisis « Supprimer le compte » et écris ton mot de passe. Tu as trente jours pour changer d'avis.",
        listOf(
            Part("Sur la page de Facebook", listOf(COPY, "Touche « Ouvrir la page de Facebook » et connecte-toi au compte à supprimer.", "Choisis Supprimer le compte, puis Continuer.", "Écris ton mot de passe et confirme.")),
            Part("Ou dans l'appli", listOf("Touche Menu, puis Paramètres et confidentialité, puis Paramètres.", "Touche Espace Comptes, puis Informations personnelles.", "Touche Propriété et contrôle du compte, puis Désactivation ou suppression."))
        ),
        listOf(
            "Supprimer l'appli de ton téléphone ne ferme pas le compte.",
            "Messenger s'arrête aussi. Si tu veux le garder, choisis « Désactiver » au lieu de « Supprimer ».",
            "Reconnecte-toi avant trente jours et la suppression s'annule. Tout effacer peut prendre quatre-vingt-dix jours."
        ),
        Button("Ouvrir la page de Facebook", Go.Page("https://www.facebook.com/help/delete_account"))
    )

    private fun pdf() = answer(
        PDF, "Ouvre-le avec l'appli Word : elle en fait un document, et tu changes le texte comme tu veux. Google Drive, lui, sait seulement remplir et surligner.",
        listOf(Part("Changer le texte, sur ton téléphone", listOf(
            "Installe l'appli Microsoft Word si tu ne l'as pas.",
            "Touche « Changer le texte » et prends ton fichier : il s'ouvre dans Word.",
            "Touche l'icône avec un crayon, puis accepte de convertir le PDF.",
            "Touche le texte et change-le.",
            "Enregistre-le en PDF quand tu as fini."
        ))),
        listOf(
            "Dans Word, la mise en page peut bouger un peu.",
            "Word peut demander un compte Microsoft, et parfois un abonnement. Sur un ordinateur, Google Docs fait la même chose gratuitement.",
            "Évite les sites inconnus qui demandent ton fichier : il contient peut-être des informations privées."
        ),
        Button("Changer le texte", Go.EditPdf), Button("Le remplir ou le signer", Go.Other(PDF_FILL))
    )

    private fun fill() = answer(
        PDF_FILL, "Ouvre-le avec Google Drive et touche « Modifier » : tu peux le remplir, y écrire à la main et surligner.",
        listOf(Part("Remplir, signer ou surligner, sur ton téléphone", listOf(
            "Touche « Choisir un PDF » et prends ton fichier.",
            "Ouvre-le avec Google Drive.",
            "Touche « Modifier », en bas à droite, puis le formulaire, le stylo ou le surligneur.",
            "Touche « Enregistrer »."
        ))),
        listOf("Évite les sites inconnus qui demandent ton fichier : il contient peut-être des informations privées."),
        Button("Choisir un PDF", Go.PickPdf), Button("Changer le texte", Go.Other(PDF))
    )

    private fun mail() = answer(
        MAIL, "Le plus simple est une adresse Gmail, gratuite. Touche « Créer mon adresse » et suis les étapes.",
        listOf(Part("Les étapes", listOf(
            "Touche « Créer mon adresse ». Si ton téléphone demande ton empreinte ou ton code, réponds-lui : il vérifie que c'est bien toi.",
            "Touche « Créer un compte », puis « Pour mon usage personnel ».",
            "Écris ton prénom, puis ta date de naissance.",
            "Choisis une adresse proposée, ou écris celle que tu veux.",
            "Choisis un mot de passe que tu n'utilises nulle part ailleurs, et garde-le en lieu sûr.",
            "Lis les conditions, puis accepte."
        ))),
        listOf(
            "Un compte Google est déjà sur ton téléphone ? Tu as sans doute déjà une adresse Gmail : ouvre Gmail et touche ta photo, en haut à droite, pour la voir.",
            "Si l'adresse est déjà prise, ajoute un mot ou un chiffre.",
            "Google peut demander ton numéro de téléphone : il sert à retrouver ton compte si tu perds le mot de passe."
        ),
        Button("Créer mon adresse", Go.AddGoogle)
    )
}
