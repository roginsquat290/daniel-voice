package com.pasapasdev.guidage

/**
 * Une démonstration : les gestes, un par un, dessinés et animés ([DemoView]). Elle passe devant le texte quand le guidage est impossible :
 * les boutons du téléphone, trois doigts, un ordinateur, ou le contrôle de l'écran encore coupé. Un geste est décrit d'avance ([ready]),
 * vient d'un trajet ([of]) ou se lit dans une phrase ([read]). Une phrase où aucun geste n'est reconnu n'a pas de dessin : un dessin faux
 * tromperait. Logique pure, sans Android (DemoTest).
 */
object Demo {

    enum class Move {
        /** Sur l'écran : un doigt ouvre une appli, touche, reste posé, choisit, écrit, fait défiler, glisse. */
        OPEN, TAP, HOLD, PICK, TYPE, ENTER, SCROLL, SLIDE, SHADE, BACK, HOME,
        /** Sur le téléphone lui-même : ses boutons, trois doigts, la tranche de la main. */
        KEYS, THREE, PALM,
        /** L'appareil photo vise un code ; puis le lien se touche. */
        AIM, LINK,
        /** Le clavier des appels. */
        DIAL,
        /** Ce qui se regarde dans une discussion : sous le nom, la photo, les coches, un appel sans réponse. */
        STATUS, FACE, TICK, RING,
        /** Sur un ordinateur : les touches du clavier, la souris. */
        COMPUTER, MOUSE,
        /** Aucun geste reconnu : la phrase suffit. */
        NONE
    }

    /** L'icône d'un bouton qui n'a pas de texte, reconnue dans la phrase qui en parle. */
    enum class Glyph(words: String) {
        CLIP("trombone|paper ?clip"), DOTS("trois points|three dots"), BARS("trois traits|three lines"), BIN("la corbeille pour|trash can"), PEN("crayon|pencil"), SEARCH("loupe|magnifying glass"),
        PLUS("bouton plus|plus button|bouton des nouvelles|new chat button"), PIN("punaise|the pin(?!\\p{L})"), BOX("boîte avec une flèche|box with an arrow"), CHECK("la coche(?!\\p{L})|check ?mark"),
        VIDEO("la caméra|camera and the call"), CAMERA("l'appareil photo|the camera"), PHONE("le téléphone, l'appel|the phone and the call"), SEND("touche envoyer|tap send"), MIC("le micro(?!\\p{L})|microphone"),
        IMAGE("icône de l'image|picture icon"), FACE("image de profil|profile picture"), CROSS("la croix|the cross"), ARROW("la flèche|the (?:forward )?arrow");

        private val said = Regex(words, RegexOption.IGNORE_CASE)
        companion object { fun of(say: String): Glyph? = entries.firstOrNull { it.said.containsMatchIn(say) } }
    }

    /**
     * Un geste. [say] : la bulle. [names] : les boutons, touchés l'un après l'autre. [at] : où est le bouton (« bas droite »). [text] : ce qui
     * s'écrit. [dir] : le sens (up, down, left, right). [long] : le doigt reste posé. [two] : avec deux doigts. [other] : une autre façon de
     * faire la même chose, pas la suite.
     */
    data class Scene(
        val say: String, val move: Move, val names: List<String> = emptyList(), val at: String = "", val text: String = "", val dir: String = "down",
        val long: Boolean = false, val two: Boolean = false, val other: Boolean = false
    ) {
        val glyph: Glyph? get() = Glyph.of(say)
        /** Un texte qui ne se montre pas. */
        val hidden: Boolean get() = SECRET.containsMatchIn(say)
        /** On choisit une image. */
        val pictures: Boolean get() = PICTURES.containsMatchIn(say)
    }

    private val SECRET = Regex("mot de passe|password|code secret|(?<!\\p{L})pin(?!\\p{L})", RegexOption.IGNORE_CASE)
    private val PICTURES = Regex("(?<!\\p{L})(?:photo|image|vidéo|picture|video)s?(?!\\p{L})", RegexOption.IGNORE_CASE)

    /** Cette suite vaut un dessin : au moins un geste y est reconnu. */
    fun shows(scenes: List<Scene>): Boolean = scenes.any { it.move != Move.NONE }

    // ------------------------------------------------------------------ d'après un trajet

    /** Les gestes d'un trajet connu. Ce qui n'a peut-être pas lieu d'être reste dans le texte. */
    fun of(steps: List<GuideStep>): List<Scene> = steps.filter { it.act != Act.END && it.act != Act.ASK && it.act != Act.WEB && it.skip != Skip.NO_CHAT && it.skip != Skip.ABSENT }.map { s ->
        val say = GuideText.with(GuideText.expected(s.at), GuideText.of(s))
        val named = s.on.take(1)
        when (s.act) {
            Act.OPEN -> Scene(say, Move.OPEN, listOf(s.app))
            Act.TAP -> Scene(say, if (named.isEmpty() && Glyph.of(say) == null) Move.PICK else Move.TAP, named, s.at)
            Act.LONG -> Scene(say, Move.HOLD, named, s.at)
            Act.TYPE -> Scene(say, Move.TYPE, named, text = s.text)
            Act.ENTER -> Scene(say, Move.ENTER)
            Act.SCROLL -> Scene(say, Move.SCROLL, named, dir = way(s.dir))
            Act.SWIPE -> Scene(say, Move.SLIDE, dir = way(s.dir))
            Act.BACK -> Scene(say, Move.BACK)
            Act.HOME -> Scene(say, Move.HOME)
            Act.NOTIFICATIONS -> Scene(say, Move.SHADE)
            Act.QUICK -> Scene(say, Move.SHADE, two = true)
            Act.PICK -> Scene(say, Move.PICK)
            Act.RECENTS, Act.LOOK, Act.END, Act.ASK, Act.WEB -> Scene(say, Move.NONE)
        }
    }

    private fun way(dir: String) = when (dir) { "up", "haut" -> "up"; "left", "gauche" -> "left"; "right", "droite" -> "right"; else -> "down" }

    // ------------------------------------------------------------------ dans une phrase

    private class Words(fr: String, en: String) {
        private val fr = Regex(fr, RegexOption.IGNORE_CASE)
        private val en = Regex(en, RegexOption.IGNORE_CASE)
        val now get() = if (Lang.french) fr else en
        fun inside(t: String) = now.containsMatchIn(t)
    }

    private val THREE = Words("trois doigts", "three fingers")
    private val TWO = Words("deux doigts", "two fingers")
    private val PALM = Words("tranche de (?:la|ta) main|paume", "(?:edge|side) of (?:your|the) hand|palm")
    private val PRESS = Words("appuie|appuy|maintiens|garde|presse|enfonc", "press|hold|push")
    private val POWER = Words("(?:bouton|touche) (?:marche|power|latéral|d'alimentation|d'allumage|de verrouillage|d'extinction)|marche/arrêt|sur marche(?!\\p{L})", "power|side (?:button|key)")
    private val LOUDER = Words("volume (?:plus|haut|\\+)|(?:augmenter|monter) le (?:son|volume)", "volume[- ]?up")
    private val QUIETER = Words("volume (?:moins|bas|-)|(?:baisser|diminuer) le (?:son|volume)", "volume[- ]?down")
    private val TOP = Words("(?:depuis|du|le) (?:tout )?haut de (?:l'|ton )écran", "from the (?:very )?top")
    private val HOLD = Words(
        "(?:garde|laisse|maintiens|reste|appuie)(?!\\p{L})[^.]{0,30}(?:appuy|doigt pos|longuement|enfonc)|appui long|touche et maintiens",
        "long[- ]press|(?:tap|touch|press) and hold|hold (?:down|your finger)|keep your finger"
    )
    private val SCROLL = Words("fais défiler|défile|descends", "scroll")
    private val SLIDE = Words("glisse|balaie|balaye", "swipe|slide|drag")
    private val UP = Words("vers le haut|remonte", "(?<!\\p{L})up(?!\\p{L})")
    private val LEFT = Words("vers la gauche|à gauche", "left")
    private val RIGHT = Words("vers la droite|à droite", "right")
    private val GO_BACK = Words("reviens en arrière|(?:bouton|geste|touche|flèche) retour", "go back|back (?:button|arrow|gesture)")
    private val AT_HOME = Words("écran d'accueil|page d'accueil du téléphone", "home (?:screen|button)")

    private const val WRITE_FR = "écris|saisis|tape(?! sur)|entre(?! dans)|note|indique|remplis|complète"
    private const val WRITE_EN = "type|write|enter|fill in"
    private const val OPEN_FR = "ouvre|lance|va dans|va sur|rends-toi dans|entre dans"
    private const val OPEN_EN = "open|launch|go to|start"
    private const val TAP_FR = "touche|retouche|appuie|clique|sélectionne|choisis|active|désactive|coche|décoche|valide|confirme|accepte|tape sur|prends"
    private const val TAP_EN = "tap|touch|press|click|select|choose|pick|turn on|turn off|check|uncheck|confirm|accept|agree"
    private const val OTHER_FR = "fais|glisse|balaie|balaye|défile|descends|remonte|garde|maintiens|laisse|reste|passe|reviens"
    private const val OTHER_EN = "scroll|swipe|slide|drag|hold|keep|long[- ]press|go back"
    private val WRITE = Words("^(?:$WRITE_FR)(?!\\p{L})", "^(?:$WRITE_EN)(?!\\p{L})")
    private val OPEN = Words("^(?:$OPEN_FR)(?!\\p{L})", "^(?:$OPEN_EN)(?!\\p{L})")
    private val TAP = Words("^(?:$TAP_FR)(?!\\p{L})", "^(?:$TAP_EN)(?!\\p{L})")
    /** Un geste commence ici. */
    private const val START_FR = "(?=(?:$WRITE_FR|$OPEN_FR|$TAP_FR|$OTHER_FR)(?!\\p{L}))"
    private const val START_EN = "(?=(?:$WRITE_EN|$OPEN_EN|$TAP_EN|$OTHER_EN)(?!\\p{L}))"
    private val NEXT = Words("[,;]? (?:et |et enfin |et ensuite )?(?:puis|ensuite|enfin),? $START_FR|[.!] +$START_FR", "[,;]? (?:and )?then,? $START_EN|[.!] +$START_EN")
    private val FIRST = Words("^(?:puis|ensuite|enfin|d'abord|maintenant|et),? ", "^(?:then|next|first|now|finally|and),? ")

    /** Les gestes d'une phrase, un par dessin : « Écris ton mot de passe, puis touche Supprimer. » en a deux. */
    fun read(text: String): List<Scene> = text.trim().split(NEXT.now).filter { it.isNotBlank() }.map { part ->
        val say = Lang.cap(part.trim().replace(FIRST.now, "")).let { if (it.last() in TextUtil.ENDS) it else "$it." }
        gesture(say)
    }

    /** Ceux d'une réponse, une étape par ligne. */
    fun readAll(lines: List<String>): List<Scene> = lines.flatMap { read(it) }

    private fun gesture(say: String): Scene {
        val keys = if (PRESS.inside(say)) listOfNotNull(tr("Volume plus").takeIf { LOUDER.inside(say) }, tr("Volume moins").takeIf { QUIETER.inside(say) }, tr("Marche").takeIf { POWER.inside(say) }) else emptyList()
        val dir = when { UP.inside(say) -> "up"; SLIDE.inside(say) && LEFT.inside(say) -> "left"; SLIDE.inside(say) && RIGHT.inside(say) -> "right"; else -> "down" }
        val names = names(say)
        val at = GuideText.placeless(say, names).second
        return when {
            THREE.inside(say) -> Scene(say, Move.THREE, dir = dir)
            PALM.inside(say) -> Scene(say, Move.PALM)
            keys.isNotEmpty() -> Scene(say, Move.KEYS, keys, long = HOLD.inside(say))
            TOP.inside(say) && (SLIDE.inside(say)) -> Scene(say, Move.SHADE, two = TWO.inside(say))
            HOLD.inside(say) -> Scene(say, Move.HOLD, names.take(1), at)
            WRITE.inside(say) -> Scene(say, Move.TYPE, names.take(1))
            SCROLL.inside(say) -> Scene(say, Move.SCROLL, names.take(1), dir = dir)
            SLIDE.inside(say) -> Scene(say, Move.SLIDE, dir = dir)
            GO_BACK.inside(say) -> Scene(say, Move.BACK)
            AT_HOME.inside(say) && !TAP.inside(say) -> Scene(say, Move.HOME)
            OPEN.inside(say) && names.isNotEmpty() -> Scene(say, Move.OPEN, names)
            TAP.inside(say) -> if (names.isEmpty() && Glyph.of(say) == null) Scene(say, Move.PICK) else Scene(say, Move.TAP, names, at)
            else -> Scene(say, Move.NONE)
        }
    }

    private val QUOTED = Regex("«\\s*([^»]+?)\\s*»|“\\s*([^”]+?)\\s*”|\"([^\"]+)\"")
    private val PIECES = Words(" ?[,;>→] ?(?:puis |et )?| puis ", " ?[,;>→] ?(?:then |and then |and )?| then | and then ")
    /** Ce qui vient avant le nom : « Touche l'onglet », « Ouvre l'application ». */
    private val LEAD = Words(
        "^(?:$OPEN_FR|$TAP_FR)(?: sur| dans)?(?: (?:le bouton|l'onglet|la ligne|l'option|le menu|l'icône|l'application|l'appli|les|le|la|l'))? ?",
        "^(?:$OPEN_EN|$TAP_EN)(?: on)?(?: the)?(?: (?:button|tab|option|menu|icon|app))? ?"
    )

    /** Les boutons nommés dans une phrase : entre guillemets, sinon avec une majuscule (« Touche Réseau et internet, puis Wi-Fi »). */
    internal fun names(say: String): List<String> {
        val quoted = QUOTED.findAll(say).map { m -> m.groupValues.drop(1).first { it.isNotEmpty() } }.toList()
        if (quoted.isNotEmpty()) return quoted.take(MOST)
        return say.trimEnd('.', '!', ' ').split(PIECES.now).map { it.trim().replace(LEAD.now, "").substringBefore(" :").trim() }
            .filter { it.length in 2..40 && it.first().isUpperCase() && it.count { c -> c == ' ' } < 5 }.take(MOST)
    }
    private const val MOST = 4

    // ------------------------------------------------------------------ les réponses prêtes

    /** Les gestes d'une réponse que Guidâge connaît, pour le téléphone ou l'ordinateur dont elle parle. */
    fun ready(a: ReadyAnswers.Answer): List<Scene> = when (a.key) {
        ReadyAnswers.CAPTURE -> listOfNotNull(
            Scene(tr("Appuie en même temps sur Marche et Volume moins, une seconde."), Move.KEYS, listOf(tr("Volume moins"), tr("Marche"))),
            Scene(tr("Ou glisse trois doigts vers le bas, au milieu de l'écran."), Move.THREE, other = true).takeIf { a.has("Avec trois doigts") },
            Scene(tr("Ou passe la tranche de la main sur l'écran, d'un bord à l'autre."), Move.PALM, other = true).takeIf { a.has("Avec la main") }
        )
        ReadyAnswers.WHERE -> listOf(
            Scene(tr("Ouvre ton appli de photos."), Move.OPEN, listOf("Photos")),
            Scene(tr("Touche Collections ou Albums, en bas."), Move.TAP, listOf("Collections"), "bas"),
            Scene(tr("Touche Captures d'écran."), Move.TAP, listOf(tr("Captures d'écran")))
        )
        ReadyAnswers.COMPUTER -> if (a.parts.first().title == tr("Mac")) listOf(
            Scene(tr("Sur le clavier, appuie en même temps sur ces trois touches."), Move.COMPUTER, listOf(tr("Maj"), tr("Commande"), "4")),
            Scene(tr("Avec la souris, entoure ce que tu veux garder. L'image arrive sur le bureau."), Move.MOUSE)
        ) else listOf(
            Scene(tr("Sur le clavier, appuie en même temps sur ces trois touches."), Move.COMPUTER, listOf("Windows", tr("Maj"), "S")),
            Scene(tr("Avec la souris, entoure ce que tu veux garder."), Move.MOUSE),
            Scene(tr("Ouvre ton mail ou ton document, puis appuie sur ces deux touches : l'image se colle."), Move.COMPUTER, listOf("Ctrl", "V"))
        )
        ReadyAnswers.QR -> listOf(
            Scene(tr("Ouvre l'appareil photo de ton téléphone."), Move.OPEN, listOf(tr("Appareil photo"))),
            Scene(tr("Vise le code, sans prendre de photo."), Move.AIM),
            Scene(tr("Touche le lien qui s'affiche."), Move.LINK)
        )
        ReadyAnswers.HIDDEN -> listOf(
            Scene(tr("Dans l'appli Téléphone, écris {0}, puis le numéro.", ReadyAnswers.HIDE_ME), Move.DIAL, text = ReadyAnswers.HIDE_ME),
            Scene(tr("Touche le téléphone, l'appel part."), Move.TAP, listOf(tr("Appeler")), "bas")
        )
        ReadyAnswers.BLOCKED -> listOf(
            Scene(tr("Ouvre sa discussion. Sous son nom, tu ne vois plus « en ligne »."), Move.STATUS),
            Scene(tr("Sa photo a disparu, ou ne change plus."), Move.FACE),
            Scene(tr("Tes messages gardent une seule coche grise."), Move.TICK),
            Scene(tr("Tes appels n'aboutissent pas."), Move.RING)
        )
        // Sur la page que le bouton de la réponse ouvre
        ReadyAnswers.INSTAGRAM -> listOf(
            Scene(tr("Choisis une raison dans la liste."), Move.PICK), Scene(tr("Écris ton mot de passe."), Move.TYPE), Scene(tr("Touche Supprimer."), Move.TAP, listOf(tr("Supprimer")))
        )
        ReadyAnswers.FACEBOOK -> listOf(
            Scene(tr("Touche Supprimer le compte."), Move.TAP, listOf(tr("Supprimer le compte"))), Scene(tr("Touche Continuer."), Move.TAP, listOf(tr("Continuer")), "bas"),
            Scene(tr("Écris ton mot de passe, puis confirme."), Move.TYPE)
        )
        ReadyAnswers.PDF -> listOf(
            Scene(tr("Touche l'icône avec un crayon."), Move.TAP, at = "haut droite"),
            Scene(tr("Accepte de convertir le PDF."), Move.TAP, listOf(tr("Convertir")), "bas droite"),
            Scene(tr("Touche le texte et change-le."), Move.TYPE)
        )
        ReadyAnswers.PDF_FILL -> listOf(
            Scene(tr("Touche Modifier, en bas à droite."), Move.TAP, listOf(tr("Modifier")), "bas droite"),
            Scene(tr("Choisis le formulaire, le stylo ou le surligneur."), Move.PICK),
            Scene(tr("Touche Enregistrer, en haut à droite."), Move.TAP, listOf(tr("Enregistrer")), "haut droite")
        )
        ReadyAnswers.MAIL -> listOf(
            Scene(tr("Touche Créer un compte."), Move.TAP, listOf(tr("Créer un compte"))), Scene(tr("Touche Pour mon usage personnel."), Move.TAP, listOf(tr("Pour mon usage personnel"))),
            Scene(tr("Écris ton prénom."), Move.TYPE, listOf(tr("Prénom"))), Scene(tr("Choisis une adresse proposée."), Move.PICK), Scene(tr("Écris un mot de passe."), Move.TYPE)
        )
        else -> emptyList()
    }

    private fun ReadyAnswers.Answer.has(title: String) = parts.any { it.title == tr(title) }
}
