package com.daniel.voice

/**
 * Les mots de Daniel pendant qu'il montre : la consigne de chaque geste, et l'endroit où il se fait. L'IA dit quoi toucher et à quoi ça
 * sert. Où c'est, seul le téléphone le sait : il voit l'écran. Logique pure, sans Android ni réseau (GuideTextTest).
 */
object GuideText {
    const val START = "Je te montre."
    const val SEARCHING = "Je cherche le chemin le plus simple."
    /** L'IA du téléphone met parfois plusieurs secondes : le bouton propose mieux, une fois pour toutes. */
    const val SEARCHING_LOCAL = "L'IA du téléphone cherche le chemin. Avec Gemini, gratuit, c'est bien plus rapide."
    const val FASTER = "Obtenir Gemini"
    const val TO_KEY = "Suis les étapes : il faut deux minutes, une seule fois."
    /** Ni connu d'avance, ni déjà montré, et aucune IA pour le trouver. */
    const val NEEDS_AI = "Ce chemin-là, je ne le connais pas encore. Pour le trouver, il me faut une IA : Gemini gratuit ou l'IA du téléphone."
    const val STOPPED = "D'accord, j'arrête de te montrer."
    const val IDLE = "Je m'arrête là. Redemande-moi quand tu veux que je te montre."
    const val LOST = "Je ne retrouve pas la suite sur cet écran. Redemande-moi depuis l'écran où tu es."
    const val OVER = "Voilà, tu connais le chemin."
    const val LOOKING = "Je regarde où c'est."
    const val PRIVATE = "Écran privé : je ne l'envoie pas. Continue, je reprends juste après."
    const val YOUR_CHOICE = "À toi de choisir."
    const val MORE = "Continue à faire défiler."
    /** Une autre discussion est ouverte. */
    const val GO_BACK = "Reviens en arrière jusqu'à la liste des discussions."
    /** Pendant que l'utilisateur garde le doigt sur le micro. Affiché, jamais dit : la voix de Daniel serait enregistrée. */
    const val TALK = "Parle, puis relâche pour envoyer."
    /** Un appui trop court n'enregistre rien. */
    const val HOLD = "Garde le doigt posé sur le micro tant que tu parles."
    /** Le micro a été verrouillé : il enregistre sans le doigt. */
    const val LOCKED = "Touche Envoyer quand tu as fini de parler."

    /** Une phrase d'IA, prête à être dite et écrite : une ligne, sans pictogramme, courte. */
    fun clean(s: String, max: Int = 160): String {
        val t = s.filter { c -> !c.isSurrogate() && Character.getType(c).toByte() != Character.OTHER_SYMBOL && c != '\uFE0F' && c != '\u200D' }
            .replace('\u2019', '\'').replace(Regex("[\\s\\u00A0\\u202F*#`]+"), " ").trim()
        val cut = if (t.length <= max) t else t.take(max).substringBeforeLast(' ') + "…"
        return cut.replaceFirstChar { it.uppercaseChar() }.let { if (it.isEmpty() || it.last() in ".!?…:;,") it else "$it." }
    }

    /** La consigne du geste : l'explication de l'IA si elle en donne une. Un texte à écrire y est toujours en entier, un mot de passe jamais. */
    fun of(step: GuideStep, label: String = "", password: Boolean = false): String {
        val own = plain(step, label, password)
        return when {
            step.say.isEmpty() || password -> own
            step.act == Act.TYPE && step.text.isNotEmpty() && !written(step.text, step.say) -> step.say.trimEnd('.', ' ') + ". " + own
            else -> step.say
        }
    }

    /** Un trajet connu, écrit : une ligne par geste. Ce qui ne sert que si l'on est déjà dans l'appli n'y est pas. */
    fun onPaper(steps: List<GuideStep>): List<String> = steps.filter { it.act != Act.END && it.skip != Skip.NO_CHAT }.map { s ->
        val t = with(expected(s.at), of(s))
        if (s.skip == Skip.ABSENT) "S'il le faut, " + t.replaceFirstChar { it.lowercaseChar() } else t
    }.ifEmpty { steps.map { of(it) } }

    private fun plain(step: GuideStep, label: String, password: Boolean): String {
        val name = label.ifBlank { step.name }.substringBefore(" – ").trim().take(50)
        return when (step.act) {
            Act.OPEN -> "Ouvre ${step.app.ifBlank { "l'application" }}."
            Act.TAP -> "Touche ${if (name.isEmpty()) where(step) else "« $name »"}."
            Act.LONG -> "Garde le doigt appuyé sur ${if (name.isEmpty()) where(step) else "« $name »"}."
            Act.PICK -> "Choisis dans la liste."
            Act.TYPE -> if (password) "Écris ton mot de passe." else if (step.text.isEmpty()) "Écris ton texte." else "Écris « ${step.text} »."
            Act.ENTER -> "Valide avec la touche Entrée ou Envoyer de ton clavier."
            Act.SCROLL -> "Fais défiler ${side(step.dir, "vers le bas")}${if (step.on.isEmpty()) "" else " jusqu'à « $name »"}."
            Act.SWIPE -> "Fais glisser ton doigt ${side(step.dir, "sur l'écran")}."
            Act.BACK -> "Reviens en arrière, avec le geste ou le bouton retour."
            Act.HOME -> "Va sur l'écran d'accueil."
            Act.RECENTS -> "Ouvre la liste des applications récentes."
            Act.NOTIFICATIONS -> "Fais glisser le haut de l'écran vers le bas pour voir tes notifications."
            Act.QUICK -> "Fais glisser le haut de l'écran vers le bas, avec deux doigts, pour ouvrir les réglages rapides."
            Act.END -> "C'est fini."
        }
    }

    private fun where(step: GuideStep) = if (step.located) "l'endroit entouré" else "ce que tu veux"

    private fun side(dir: String, otherwise: String) = when (dir) {
        "up", "haut" -> "vers le haut"
        "down", "bas" -> "vers le bas"
        "left", "gauche" -> "vers la gauche"
        "right", "droite" -> "vers la droite"
        else -> otherwise
    }

    /** Le texte demandé est-il écrit ? Sans tenir compte des majuscules, des accents ni de la ponctuation. */
    fun written(expected: String, actual: String): Boolean {
        val e = TextUtil.norm(expected)
        return when {
            expected.isBlank() -> actual.isBlank()
            e.isEmpty() -> actual.contains(expected.trim())
            else -> TextUtil.norm(actual).contains(e)
        }
    }

    /** Un bouton qui engage prévient toujours, même si l'IA a oublié de le dire. */
    fun warning(kind: ConsentGuard.Kind?, said: String): String = when (kind) {
        null -> ""
        in ConsentGuard.kindsIn(said) -> ""
        ConsentGuard.Kind.SEND -> "Attention, ça part tout de suite."
        ConsentGuard.Kind.CALL -> "Attention, l'appel part tout de suite."
        ConsentGuard.Kind.PUBLISH -> "Attention, ce sera visible par les autres."
        ConsentGuard.Kind.PAY -> "Attention, c'est un paiement."
        ConsentGuard.Kind.DELETE -> "Attention, ce bouton supprime."
        else -> ""
    }

    // ------------------------------------------------------------------ où c'est

    /**
     * Où est l'endroit à toucher, comme on le dirait à quelqu'un : « En bas à droite ». Mesuré à cet instant, sur ce téléphone. Vide si
     * l'endroit prend presque toute la page.
     */
    fun place(z: Zone, s: GuideScreen): String {
        if (z.area > s.width.toLong() * s.height / 3) return ""
        val middle = s.width / 2
        val side = when {
            // Un champ ou un bouton large n'est ni à gauche ni à droite, sauf s'il a un voisin de l'autre côté
            z.width > s.width * 0.55 || z.width > s.width * 0.35 && middle in z.left..z.right -> ""
            z.cx < s.width * 0.4 -> "à gauche"
            z.cx > s.width * 0.6 -> "à droite"
            else -> "au milieu"
        }
        val page = if (s.keyboardTop > 0) s.keyboardTop else s.height
        // Le clavier ouvert est le meilleur repère
        if (s.keyboardTop > 0 && z.cy < page && page - z.bottom < s.height / 20) return "Juste au-dessus du clavier" + if (side == "à gauche" || side == "à droite") ", $side" else ""
        val row = when { z.cy < page * 0.33 -> "En haut"; z.cy > page * 0.67 -> "En bas"; else -> "" }
        return when {
            row.isEmpty() -> if (side == "à gauche" || side == "à droite") side.replaceFirstChar { it.uppercaseChar() } else "Au milieu de l'écran"
            side.isEmpty() -> "$row de l'écran"
            else -> "$row $side"
        }
    }

    /** L'endroit d'après l'IA (« bas droite »), tant que le téléphone ne l'a pas trouvé lui-même. */
    fun expected(at: String): String {
        val row = when { "haut" in at || "top" in at -> "en haut"; "bas" in at || "bottom" in at -> "en bas"; else -> "" }
        val side = when { "gauche" in at || "left" in at -> "à gauche"; "droite" in at || "right" in at -> "à droite"; else -> "" }
        return listOf(row, side).filter { it.isNotEmpty() }.joinToString(" ").replaceFirstChar { it.uppercaseChar() }
    }

    private val ORDER = Regex(
        "^(?:touche|retouche|appuie|rappuie|garde|maintiens|reste|laisse|pose|presse|tape|clique|choisis|sélectionne|écris|saisis|entre|coche|décoche|active|désactive|" +
            "ouvre|ferme|valide|confirme|envoie|fais|cherche|glisse|va|reviens|prends|mets|ajoute|supprime|partage|enregistre|copie|colle|lance|démarre|règle|change|modifie|indique|vérifie)(?!\\p{L})",
        RegexOption.IGNORE_CASE
    )

    /** « En bas à droite, touche le trombone. » Une phrase qui ne commence pas par le geste garde son ordre : l'endroit vient après. */
    fun with(place: String, text: String): String = when {
        place.isEmpty() || text.isEmpty() -> text
        ORDER.containsMatchIn(text) -> "$place, ${text.replaceFirstChar { it.lowercaseChar() }}"
        else -> "$text C'est ${place.replaceFirstChar { it.lowercaseChar() }}."
    }

    private const val SIDES = "(?:à|sur la) (?:gauche|droite)"
    private const val PAGE = "(?:écran|page|fenêtre|conversation|discussion|application|appli|téléphone)"

    /** « en bas à droite de l'écran ». Pas « à droite du champ » ni « au milieu de la vidéo », qui situent par rapport à autre chose. */
    private val WHERE = Regex(
        "(?:[,(] ?| )?(?<!\\p{L})(?:(?:qui (?:est|se trouve)|située?s?|placée?s?|tout|juste|là) )*" +
            "(?:en (?:haut|bas)(?:,? (?:tout )?$SIDES|,? au (?:milieu|centre))?|$SIDES(?: en (?:haut|bas))?|au (?:milieu|centre)(?: en (?:haut|bas))?|" +
            "dans le coin(?: (?:en haut|en bas|du haut|du bas|supérieur|inférieur))?(?:,? (?:à )?(?:gauche|droite?))?)" +
            "(?: d[eu] (?:l'|la |ton |cet |cette )?$PAGE)?\\)?(?!\\p{L})(?! (?:du |de |des |d'))",
        RegexOption.IGNORE_CASE
    )
    private val QUOTED = Regex("«[^»]*»")
    /** Ce qui reste de « Touche en bas à droite. » n'apprend rien. */
    private val BARE = Regex("^\\p{L}+(?: (?:sur|dans|longuement|ici|là))*[ .!]*$")

    /**
     * Sépare la consigne de l'endroit qu'elle donne : « Touche le trombone en bas à droite. » devient « Touche le trombone. » et « bas
     * droite ». L'IA imagine l'écran ; c'est le téléphone qui dira où c'est vraiment ([place]). [on] : les noms du bouton, intouchables.
     */
    fun placeless(say: String, on: List<String> = emptyList()): Pair<String, String> {
        val quoted = QUOTED.findAll(say).map { it.range }.toList()
        val found = WHERE.findAll(say).filter { m -> quoted.none { m.range.last in it } && on.none { GuideMatch.words(it).contains(GuideMatch.words(m.value)) } }.toList()
        if (found.isEmpty()) return say to ""
        var t = say
        found.asReversed().forEach { t = t.removeRange(it.range) }
        t = t.replace(Regex(" {2,}"), " ").replace(Regex(" +([,.;])"), "$1").replace(Regex(",(?=[,.;])"), "").trim(' ', ',', ';', ':')
        val at = GuideMatch.words(found.joinToString(" ") { it.value })
        val sides = listOf("haut" to "haut|superieur", "bas" to "bas|inferieur", "gauche" to "gauche", "droite" to "droite?").filter { Regex("(?:^| )(?:${it.second})(?: |$)").containsMatchIn(at) }
        return (if (BARE.matches(t)) "" else clean(t)) to sides.joinToString(" ") { it.first }
    }

    // ------------------------------------------------------------------ quoi toucher

    private val PRESS = Regex("(?<!\\p{L})(?:appui|appuy|cliqu|tap|doigt|press|rest|maint|laiss|pos)\\p{L}*[^.:!?«]{0,40}? sur ", RegexOption.IGNORE_CASE)
    private val TOUCH = Regex("(?<!\\p{L})(?:touche|presse|maintiens|garde|ouvre|sélectionne|choisis)(?: et (?:garde|maintiens|laisse))?(?: appuyée?)? ", RegexOption.IGNORE_CASE)
    private val ARTICLE = Regex("^(?:le |la |les |l'|un |une |ton |ta |tes |son |sa |ses |ce |cet |cette )", RegexOption.IGNORE_CASE)
    private val CONTROL = Regex(
        "^(?:petite?s? |grande?s? |gros(?:se)? )?(?:bouton|icône|icone|onglet|touche|symbole|logo|option|case|menu) (?:en forme d(?:e |')|de la |de l'|du |des |de |d')?(?:le |la |les |l'|un |une )?",
        RegexOption.IGNORE_CASE
    )
    private val AFTER = Regex("[,;:.!?()«»]| (?:pour|afin|puis|et|qui|dans|sur|sans|jusqu|en|à|au|avec|quand|tout|situé|appuyé|pendant|juste)(?!\\p{L})", RegexOption.IGNORE_CASE)
    private val SMALL = Regex("^(?:petite?s?|grande?s?|gros(?:se)?) ", RegexOption.IGNORE_CASE)
    private val LOOKS = Regex("(?: (?:verte?s?|bleue?s?|rouges?|blanc(?:he)?s?|noire?s?|jaunes?|grise?s?|orange|violette?|ronde?s?|carrée?s?|petite?s?|grande?s?))+$", RegexOption.IGNORE_CASE)

    /** Ce que l'utilisateur choisit lui-même : « le message », « ta photo ». */
    private val HIS_CHOICE = setOf(
        "message", "messages", "photo", "photos", "image", "images", "video", "videos", "conversation", "conversations", "discussion", "discussions", "contact", "contacts", "personne", "nom",
        "ligne", "fichier", "fichiers", "document", "documents", "mail", "mails", "texte", "date", "heure", "jour", "element", "album", "albums", "numero", "appli", "application", "chat", "chats",
        "publication", "resultat", "lien", "page", "position", "lieu", "info", "infos", "ecran", "son", "note"
    )

    /**
     * Le bouton dont parle la consigne, quand l'IA ne l'a pas nommé à part : « Garde ton doigt appuyé sur le micro » parle du micro. Vide
     * quand l'utilisateur choisit lui-même, ou que rien n'est nommé clairement.
     */
    fun named(say: String): String {
        val from = (PRESS.find(say) ?: TOUCH.find(say))?.range?.last ?: return ""
        val rest = say.substring(from + 1).trim()
        if (rest.startsWith("«")) return rest.drop(1).substringBefore('»').trim().take(60)
        val noun = rest.replace(ARTICLE, "")
        val name = noun.replace(CONTROL, "")
        val control = name != noun
        val cut = name.split(AFTER, 2).first().trim().replace(SMALL, "").take(60)
        val bare = cut.replace(LOOKS, "")
        fun known(n: String) = GuideMatch.words(n).let { it.isNotEmpty() && GuideMatch.known(it) && (control || it !in HIS_CHOICE) }
        return when {
            known(cut) -> cut
            known(bare) -> bare
            // « Touche Nouveau groupe », « le bouton Suivant » : le mot écrit sur le bouton
            cut.firstOrNull()?.isUpperCase() == true && (control || noun == rest) && cut.count { it == ' ' } < 5 -> cut
            else -> ""
        }
    }

    /** « Relâche pour envoyer » : la fin de l'appui précédent, pas un geste de plus. */
    fun releases(say: String): Boolean = RELEASE.containsMatchIn(say)

    private val RELEASE = Regex("^(?:puis |ensuite,? |enfin,? )?(?:re)?lâche|^(?:puis |ensuite,? |enfin,? )?(?:lève|retire|enlève) (?:ton|le) doigt", RegexOption.IGNORE_CASE)
}
