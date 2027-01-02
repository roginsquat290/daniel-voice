package com.pasapasdev.guidage

/**
 * Les mots de Guidâge pendant qu'il montre : la consigne de chaque geste, et l'endroit où il se fait. L'IA dit quoi toucher et à quoi ça
 * sert. Où c'est, seul le téléphone le sait : il voit l'écran. Logique pure, sans Android ni réseau (GuideTextTest).
 */
object GuideText {
    val START: String get() = tr("Je te montre.")
    val SEARCHING: String get() = tr("Je cherche le chemin le plus simple.")
    /** Ni connu d'avance, ni déjà montré, et aucune IA pour le trouver. */
    val NEEDS_AI: String get() = tr("Ce chemin-là, je ne le connais pas encore. Pour le trouver, il me faut Gemini, l'IA gratuite de Google.")
    val STOPPED: String get() = tr("D'accord, j'arrête de te montrer.")
    val IDLE: String get() = tr("Je m'arrête là. Redemande-moi quand tu veux que je te montre.")
    val LOST: String get() = tr("Je ne retrouve pas la suite sur cet écran. Redemande-moi depuis l'écran où tu es.")
    val OVER: String get() = tr("Voilà, tu connais le chemin.")
    val LOOKING: String get() = tr("Je regarde où c'est.")
    val PRIVATE: String get() = tr("Écran privé : je ne l'envoie pas. Continue, je reprends juste après.")
    val YOUR_CHOICE: String get() = tr("À toi de choisir.")
    val MORE: String get() = tr("Continue à faire défiler.")
    /** Une autre discussion est ouverte. */
    val GO_BACK: String get() = tr("Reviens en arrière jusqu'à la liste des discussions.")
    /** Pendant que l'utilisateur garde le doigt sur le micro. Affiché, jamais dit : la voix de Guidâge serait enregistrée. */
    val TALK: String get() = tr("Parle, puis relâche pour envoyer.")
    /** Un appui trop court n'enregistre rien. */
    val HOLD: String get() = tr("Garde le doigt posé sur le micro tant que tu parles.")
    /** Le micro a été verrouillé : il enregistre sans le doigt. */
    val LOCKED: String get() = tr("Touche Envoyer quand tu as fini de parler.")

    /** La demande reste floue après les questions. */
    val UNCLEAR: String get() = tr("Je n'ai pas bien compris. Redemande-moi avec d'autres mots, par exemple : envoyer une photo à Marie.")
    /** Plusieurs éléments portent le nom cherché : « Marie » deux fois dans la liste. */
    val SEVERAL: String get() = tr("Plusieurs lignes portent ce nom. Touche la bonne.")
    /** Android demande l'empreinte ou le code : la personne répond, et le guidage attend. */
    val LOCK: String get() = tr("Ton téléphone vérifie que c'est bien toi. Pose ton doigt sur le capteur, ou écris ton code. Ne donne ce code à personne. Je reprends juste après.")
    /** La page tarde, et rien ne s'y lit : Android cache parfois cette vérification. */
    val OPENING: String get() = tr("La page s'ouvre. Si une fenêtre de ton téléphone demande ton empreinte ou ton code, réponds-lui. Ne donne ce code à personne. Je reprends juste après.")
    /** La page demande qui est là. */
    fun who(w: GuideSight.Who): String = if (w.account) tr("Touche le compte que tu veux utiliser.") else tr("Touche ton profil : celui qui porte ton nom ou ta photo.")
    /** Une fenêtre s'est ouverte d'elle-même. */
    fun close(c: GuideSight.Closer): String = if (c.name.isEmpty()) tr("Une fenêtre s'est ouverte. Ferme-la avec la croix.") else tr("Une fenêtre s'est ouverte. Pour continuer, touche « {0} ».", c.name)
    fun gate(g: GuideSight.Gate): String = if (g.update) tr("Cette application doit d'abord être mise à jour. Touche « {0} », puis reviens ici.", g.name)
        else if (g.name.isEmpty()) tr("Cette application demande d'abord un compte. Connecte-toi si tu en as un. Je reprends ensuite.")
        else tr("Cette application demande d'abord un compte. Touche « {0} » si tu en as un. Je reprends ensuite.", g.name)
    /** La flèche « précédent » : rien à refaire si c'est déjà fait. */
    val RESUME: String get() = tr("Continuer")
    /** Le clavier s'est fermé avant que la recherche soit lancée. */
    val REOPEN: String get() = tr("Touche ce champ : le clavier revient.")

    /** La touche du clavier qui valide, comme on la voit. [search] : elle lance une recherche. */
    fun enter(key: GuideSight.Key?, search: Boolean): String = when (key) {
        GuideSight.Key.SEARCH -> tr("Touche la loupe du clavier.")
        GuideSight.Key.SEND -> tr("Touche la flèche du clavier pour envoyer.")
        GuideSight.Key.NEXT -> tr("Touche la flèche du clavier pour passer à la suite.")
        GuideSight.Key.DONE -> tr("Touche la coche du clavier.")
        null -> if (search) tr("Touche la loupe ou la flèche du clavier.") else tr("Touche la flèche ou la coche du clavier.")
        else -> tr("Touche la flèche du clavier.")
    }

    /** Le champ n'est pas prêt : il faut d'abord y poser le doigt, et le clavier s'ouvre. */
    fun tapFirst(text: String): String = if (WRITES.containsMatchIn(text)) tr("Touche ici, puis {0}", text.replaceFirstChar { it.lowercaseChar() }) else text
    private val WRITES = Regex("^(?:écris|saisis|entre|tape|indique|type|write|enter|say)(?!\\p{L})", RegexOption.IGNORE_CASE)

    /** « Quand tu as fini d'écrire, touche Envoyer. » : une pause n'est pas la fin du message. */
    fun afterTyping(text: String): String =
        if ((if (Lang.french) ORDER else ORDER_EN).containsMatchIn(text)) tr("Quand tu as fini d'écrire, {0}", text.replaceFirstChar { it.lowercaseChar() }) else text

    /** Une phrase d'IA, prête à être dite et écrite : une ligne, sans pictogramme, courte. */
    fun clean(s: String, max: Int = 160): String {
        val t = s.filter { c -> !c.isSurrogate() && Character.getType(c).toByte() != Character.OTHER_SYMBOL && c != '\uFE0F' && c != '\u200D' }
            .replace('\u2019', '\'').replace(Regex("[\\s\\u00A0\\u202F*#`]+"), " ").trim()
        val cut = if (t.length <= max) t else t.take(max).substringBeforeLast(' ') + "…"
        return Lang.cap(cut).let { if (it.isEmpty() || it.last() in TextUtil.ENDS) it else "$it." }
    }

    /** La consigne du geste : l'explication de l'IA si elle en donne une. Un texte à écrire y est toujours en entier, un mot de passe jamais. */
    fun of(step: GuideStep, label: String = "", password: Boolean = false): String {
        val own = plain(step, label, password)
        return when {
            step.say.isEmpty() || password -> own
            step.act == Act.TYPE && step.text.isNotEmpty() && !written(step.text, step.say) -> step.say.trimEnd('.', ' ') + ". " + own
            // « Écris dans le champ À. » : la personne ne sait toujours pas quoi écrire
            step.act == Act.TYPE && step.text.isEmpty() -> what(listOf(label) + step.on)?.takeIf { !GuideField.tells(step.say, it) }?.let { tr(it.text) } ?: step.say
            else -> step.say
        }
    }

    private fun what(names: List<String>): GuideField? = names.firstNotNullOfOrNull { GuideField.of(it) }

    /** Un trajet connu, écrit : une ligne par geste. Ce qui ne sert que si l'on est déjà dans l'appli n'y est pas. */
    fun onPaper(steps: List<GuideStep>): List<String> = steps.filter { it.act != Act.END && it.skip != Skip.NO_CHAT }.map { s ->
        val t = with(expected(s.at), of(s))
        when { s.skip != Skip.ABSENT -> t; Lang.french -> "S'il le faut, " + t.replaceFirstChar { it.lowercaseChar() }; else -> tr("S'il le faut : {0}", t) }
    }.ifEmpty { steps.map { of(it) } }

    private fun plain(step: GuideStep, label: String, password: Boolean): String {
        val name = label.ifBlank { step.name }.substringBefore(" – ").trim().take(50)
        return when (step.act) {
            Act.OPEN -> if (step.app.isBlank()) tr("Ouvre l'application.") else tr("Ouvre {0}.", step.app)
            Act.TAP -> when { name.isNotEmpty() -> tr("Touche « {0} ».", name); step.located -> tr("Touche l'endroit entouré."); else -> tr("Touche ce que tu veux.") }
            Act.LONG -> when { name.isNotEmpty() -> tr("Garde le doigt appuyé sur « {0} ».", name); step.located -> tr("Garde le doigt appuyé sur l'endroit entouré."); else -> tr("Garde le doigt appuyé sur ce que tu veux.") }
            Act.PICK -> tr("Touche celui que tu veux.")
            Act.TYPE -> when {
                password -> tr("Écris ton mot de passe.")
                step.text.isNotEmpty() -> tr("Écris « {0} ».", step.text)
                else -> what(listOf(label) + step.on)?.let { tr(it.text) } ?: if (name.isEmpty()) tr("Écris ton texte ici.") else tr("Écris ici ce qui est demandé : « {0} ».", name)
            }
            Act.ENTER -> enter(null, false)
            Act.ASK -> tr("Que veux-tu faire exactement ?")
            Act.WEB -> tr("Cherche « {0} » sur internet.", step.text)
            Act.SCROLL -> when (step.dir) {
                "up", "haut" -> if (step.on.isEmpty()) tr("Fais défiler vers le haut.") else tr("Fais défiler vers le haut jusqu'à « {0} ».", name)
                "left", "gauche" -> if (step.on.isEmpty()) tr("Fais défiler vers la gauche.") else tr("Fais défiler vers la gauche jusqu'à « {0} ».", name)
                "right", "droite" -> if (step.on.isEmpty()) tr("Fais défiler vers la droite.") else tr("Fais défiler vers la droite jusqu'à « {0} ».", name)
                else -> if (step.on.isEmpty()) tr("Fais défiler vers le bas.") else tr("Fais défiler vers le bas jusqu'à « {0} ».", name)
            }
            Act.SWIPE -> when (step.dir) {
                "up", "haut" -> tr("Fais glisser ton doigt vers le haut.")
                "down", "bas" -> tr("Fais glisser ton doigt vers le bas.")
                "left", "gauche" -> tr("Fais glisser ton doigt vers la gauche.")
                "right", "droite" -> tr("Fais glisser ton doigt vers la droite.")
                else -> tr("Fais glisser ton doigt sur l'écran.")
            }
            Act.BACK -> tr("Reviens en arrière, avec le geste ou le bouton retour.")
            Act.HOME -> tr("Va sur l'écran d'accueil.")
            Act.RECENTS -> tr("Ouvre la liste des applications récentes.")
            Act.NOTIFICATIONS -> tr("Fais glisser le haut de l'écran vers le bas pour voir tes notifications.")
            Act.QUICK -> tr("Fais glisser le haut de l'écran vers le bas, avec deux doigts, pour ouvrir les réglages rapides.")
            Act.LOOK -> tr("Regarde bien cet endroit.")
            Act.END -> tr("C'est fini.")
        }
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
        ConsentGuard.Kind.SEND -> tr("Attention, ça part tout de suite.")
        ConsentGuard.Kind.CALL -> tr("Attention, l'appel part tout de suite.")
        ConsentGuard.Kind.PUBLISH -> tr("Attention, ce sera visible par les autres.")
        ConsentGuard.Kind.PAY -> tr("Attention, c'est un paiement.")
        ConsentGuard.Kind.DELETE -> tr("Attention, ce bouton supprime.")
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
        if (s.keyboardTop > 0 && z.cy < page && page - z.bottom < s.height / 20) return tr("Juste au-dessus du clavier" + if (side == "à gauche" || side == "à droite") ", $side" else "")
        val row = when { z.cy < page * 0.33 -> "En haut"; z.cy > page * 0.67 -> "En bas"; else -> "" }
        return tr(when {
            row.isEmpty() -> if (side == "à gauche" || side == "à droite") side.replaceFirstChar { it.uppercaseChar() } else "Au milieu de l'écran"
            side.isEmpty() -> "$row de l'écran"
            else -> "$row $side"
        })
    }

    /** Tout ce que disent [place] et [expected] : LanguagesTest vérifie que chaque langue l'a. */
    internal val PLACES = listOf(
        "Juste au-dessus du clavier", "Juste au-dessus du clavier, à gauche", "Juste au-dessus du clavier, à droite", "Au milieu de l'écran", "À gauche", "À droite",
        "En haut", "En haut de l'écran", "En haut à gauche", "En haut à droite", "En haut au milieu", "En bas", "En bas de l'écran", "En bas à gauche", "En bas à droite", "En bas au milieu"
    )

    /** L'endroit d'après l'IA (« bas droite »), tant que le téléphone ne l'a pas trouvé lui-même. */
    fun expected(at: String): String {
        val row = when { "haut" in at || "top" in at -> "en haut"; "bas" in at || "bottom" in at -> "en bas"; else -> "" }
        val side = when { "gauche" in at || "left" in at -> "à gauche"; "droite" in at || "right" in at -> "à droite"; else -> "" }
        return listOf(row, side).filter { it.isNotEmpty() }.joinToString(" ").let { if (it.isEmpty()) "" else tr(it.replaceFirstChar { c -> c.uppercaseChar() }) }
    }

    private val ORDER = Regex(
        "^(?:touche|retouche|appuie|rappuie|garde|maintiens|reste|laisse|pose|presse|tape|clique|choisis|sélectionne|écris|saisis|entre|coche|décoche|active|désactive|" +
            "ouvre|ferme|valide|confirme|envoie|fais|cherche|glisse|va|reviens|prends|mets|ajoute|supprime|partage|enregistre|copie|colle|lance|démarre|règle|change|modifie|indique|vérifie)(?!\\p{L})",
        RegexOption.IGNORE_CASE
    )

    private val ORDER_EN = Regex(
        "^(?:tap|touch|press|click|hold|keep|leave|rest|long[- ]press|double[- ]tap|choose|pick|select|type|write|enter|check|tick|uncheck|untick|turn|switch|open|close|confirm|send|make|search|find|look|" +
            "swipe|slide|scroll|drag|go|come|take|put|add|delete|remove|share|save|copy|paste|start|set|change|edit|frame|say|speak|ask|play|call|mute|pin|sign|log)(?!\\p{L})",
        RegexOption.IGNORE_CASE
    )

    /** « En bas à droite, touche le trombone. » Une phrase qui ne commence pas par le geste garde son ordre : l'endroit vient après. */
    fun with(place: String, text: String): String = when {
        place.isEmpty() || text.isEmpty() -> text
        (if (Lang.french) ORDER else ORDER_EN).containsMatchIn(text) -> "$place, ${text.replaceFirstChar { it.lowercaseChar() }}"
        else -> tr("{0} C'est {1}.", text, place.replaceFirstChar { it.lowercaseChar() })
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
    private const val CORNER_EN = "(?:[- ]hand)?(?: (?:corner|side|edge|part))?"

    /** « at the bottom right of the screen ». Pas « to the right of the field », « in the middle of the video » ni « on the right arrow ». */
    private val WHERE_EN = Regex(
        "(?:[,(] ?| )?(?<!\\p{L})(?:(?:which is|that is|that's|located|found|shown|just|right) )*" +
            "((?:at|in|on|near) (?:the )?(?:very |far )?(?:(?:top|bottom|upper|lower)(?:[- ](?:left|right|center|centre|middle))?|left|right|middle|center|centre)$CORNER_EN" +
            "(?:,? (?:at|in|on|to) the (?:very |far )?(?:top|bottom|left|right|middle|center|centre)$CORNER_EN)?(?: of (?:the |your |this )?(?:screen|page|window|conversation|chat|app|phone|display))?)" +
            "(?:\\)|(?=[,.;:!?]|$| (?:to|and|for|then|so|when|until|while|if|\\()))",
        RegexOption.IGNORE_CASE
    )
    /** Ce qui est entre guillemets est écrit sur le téléphone. */
    private val QUOTED = Regex("«\\s*([^»]+?)\\s*»|[“\"]\\s*([^”\"]+?)\\s*[”\"]")
    /** Ce qui reste de « Touche en bas à droite. » n'apprend rien. */
    private val BARE = Regex("^\\p{L}+(?: (?:sur|dans|longuement|ici|là|on|in|here|there|and hold))*[ .!]*$")
    private val SIDE = listOf("haut" to "haut|superieur|top|upper", "bas" to "bas|inferieur|bottom|lower", "gauche" to "gauche|left", "droite" to "droite?|right").map { (at, said) -> at to Regex("(?:^| )(?:$said)(?: |$)") }

    /**
     * Sépare la consigne de l'endroit qu'elle donne : « Touche le trombone en bas à droite. » devient « Touche le trombone. » et « bas
     * droite ». L'IA imagine l'écran ; c'est le téléphone qui dira où c'est vraiment ([place]). [on] : les noms du bouton, intouchables.
     */
    fun placeless(say: String, on: List<String> = emptyList()): Pair<String, String> {
        val quoted = QUOTED.findAll(say).map { it.range }.toList()
        val found = (if (Lang.french) WHERE else WHERE_EN).findAll(say).filter { m -> quoted.none { m.range.last in it } && on.none { GuideMatch.words(it).contains(GuideMatch.words(m.value)) } }.toList()
        if (found.isEmpty()) return say to ""
        var t = say
        found.asReversed().forEach { t = t.removeRange(it.range) }
        t = t.replace(Regex(" {2,}"), " ").replace(Regex(" +([,.;])"), "$1").replace(Regex(",(?=[,.;])"), "").trim(' ', ',', ';', ':')
        val at = GuideMatch.words(found.joinToString(" ") { it.groupValues.getOrElse(1) { _ -> it.value } })
        return (if (BARE.matches(t)) "" else clean(t)) to SIDE.filter { it.second.containsMatchIn(at) }.joinToString(" ") { it.first }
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
        "publication", "resultat", "lien", "page", "position", "lieu", "info", "infos", "ecran", "son", "note",
        "picture", "pictures", "chat", "person", "name", "line", "row", "file", "files", "email", "emails", "text", "time", "day", "item", "number", "app", "post", "result", "link", "location", "place", "screen", "sound", "one"
    )

    private val TOUCH_EN = Regex(
        "(?<!\\p{L})(?:(?:keep|hold|leave|rest|put|place) (?:your|a) finger (?:pressed |held )?(?:down )?on|(?:tap|touch|press|click|select|choose|open|hold)(?: and hold)?(?: down)?(?: on)?) ",
        RegexOption.IGNORE_CASE
    )
    private val ARTICLE_EN = Regex("^(?:the|an?|your|this|that|his|her|their|its) ", RegexOption.IGNORE_CASE)
    private val AFTER_EN = Regex("[,;:.!?()«»“”\"]| (?:to|so|and|then|for|in|on|at|with|when|which|that|until|while|next|near|from|of|you|shaped)(?!\\p{L})", RegexOption.IGNORE_CASE)
    private val CONTROL_EN = Regex(" (?:button|icon|tab|key|symbol|logo|option|box|switch|menu)$", RegexOption.IGNORE_CASE)
    private val LOOKS_EN = Regex("^(?:(?:small|little|tiny|big|large|green|blue|red|white|black|yellow|gr[ea]y|orange|purple|round|square) )+", RegexOption.IGNORE_CASE)

    /**
     * Le bouton dont parle la consigne, quand l'IA ne l'a pas nommé à part : « Garde ton doigt appuyé sur le micro » parle du micro. Vide
     * quand l'utilisateur choisit lui-même, ou que rien n'est nommé clairement.
     */
    fun named(say: String): String {
        val from = (if (Lang.french) PRESS.find(say) ?: TOUCH.find(say) else TOUCH_EN.find(say))?.range?.last ?: return ""
        val rest = say.substring(from + 1).trim()
        QUOTED.find(rest)?.takeIf { it.range.first == 0 }?.let { q -> return q.groupValues.drop(1).first { it.isNotEmpty() }.take(60) }
        val noun = rest.replace(if (Lang.french) ARTICLE else ARTICLE_EN, "")
        val control: Boolean
        val cut: String
        val bare: String
        if (Lang.french) {
            val name = noun.replace(CONTROL, "")
            control = name != noun
            cut = name.split(AFTER, 2).first().trim().replace(SMALL, "").take(60)
            bare = cut.replace(LOOKS, "")
        } else {
            // « the small green Send button » : ce qu'est le bouton vient après son nom, et son allure avant
            val whole = noun.split(AFTER_EN, 2).first().trim().take(60)
            cut = whole.replace(CONTROL_EN, "")
            control = cut != whole
            bare = cut.replace(LOOKS_EN, "")
        }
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
    fun releases(say: String): Boolean = if (Lang.french) RELEASE.containsMatchIn(say) else Guards.starts("relacher", AppCatalog.words(say))

    private val RELEASE = Regex("^(?:puis |ensuite,? |enfin,? )?(?:re)?lâche|^(?:puis |ensuite,? |enfin,? )?(?:lève|retire|enlève) (?:ton|le) doigt", RegexOption.IGNORE_CASE)
}
