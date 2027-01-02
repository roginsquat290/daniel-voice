package com.pasapasdev.guidage

import org.json.JSONArray
import org.json.JSONObject

/*
 * « Montre-moi comment ». L'IA donne tout le trajet dans une seule réponse ; ce fichier la lit pendant qu'elle arrive et retrouve
 * chaque bouton à l'écran par son nom. Entre deux gestes, Guidâge n'attend donc plus rien d'internet.
 * Logique pure, sans Android ni réseau (GuideRouteTest).
 */

/** Un rectangle de l'écran, en pixels. */
data class Zone(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = (right - left).coerceAtLeast(0)
    val height get() = (bottom - top).coerceAtLeast(0)
    val cx get() = (left + right) / 2
    val cy get() = (top + bottom) / 2
    val area get() = width.toLong() * height

    /** Le centre de l'autre rectangle est dans celui-ci. */
    fun holds(o: Zone) = o.cx in left..right && o.cy in top..bottom

    /** Part du plus petit des deux rectangles couverte par l'autre, de 0 à 1. */
    fun overlap(o: Zone): Float {
        val w = minOf(right, o.right) - maxOf(left, o.left)
        val h = minOf(bottom, o.bottom) - maxOf(top, o.top)
        val small = minOf(area, o.area)
        return if (w <= 0 || h <= 0 || small == 0L) 0f else (w.toLong() * h).toFloat() / small
    }

    fun near(o: Zone, px: Int) = kotlin.math.abs(left - o.left) <= px && kotlin.math.abs(top - o.top) <= px &&
        kotlin.math.abs(right - o.right) <= px && kotlin.math.abs(bottom - o.bottom) <= px
}

/**
 * Un élément visible : bouton, champ, texte. [text] : ce qui est écrit dans un champ. [view] : le nom que l'appli lui donne. [web] : il est
 * dans une page internet, et non dans le navigateur lui-même. [link] : où il mène, si le navigateur le dit ; cela ne sort pas du téléphone.
 * [ref] : l'élément d'Android.
 */
data class Spot(
    val label: String, val zone: Zone,
    val clickable: Boolean = false, val long: Boolean = false, val editable: Boolean = false, val focused: Boolean = false,
    val scrollable: Boolean = false, val checked: Boolean? = null, val password: Boolean = false,
    val pkg: String = "", val text: String = "", val ref: Any? = null, val view: String = "", val web: Boolean = false, val link: String = ""
)

/** L'écran à un instant, sans les fenêtres de Guidâge ni le clavier. */
class GuideScreen(
    val pkg: String, val spots: List<Spot>, val width: Int, val height: Int,
    /** Le volet des notifications (ou des réglages rapides) recouvre l'appli. */
    val shade: Boolean = false,
    /** Haut du clavier, 0 s'il est fermé. */
    val keyboardTop: Int = 0
) {
    /** Ce qui distingue cet écran d'un autre : ses libellés courts, et la place des boutons sans nom. L'heure et les compteurs n'en font pas partie. */
    val signature: Set<String> by lazy {
        spots.mapNotNullTo(LinkedHashSet()) { s ->
            val w = GuideMatch.words(s.label).take(40)
            when {
                w.isNotEmpty() && w.any { it.isLetter() } && !s.editable -> w
                s.clickable && w.isEmpty() && s.zone.area < width.toLong() * height / 3 -> "@${s.zone.cx / 64},${s.zone.cy / 64}"
                else -> null
            }
        }
    }

    /** Une conversation : on y écrit en bas. */
    val chat: Boolean by lazy { (if (keyboardTop > 0) keyboardTop else height).let { h -> spots.any { it.editable && it.zone.cy > h / 2 } } }

    /** Ressemblance avec un autre écran, de 0 (rien en commun) à 1 (le même). */
    fun likeness(o: GuideScreen): Float {
        if (pkg != o.pkg || shade != o.shade) return 0f
        val all = (signature + o.signature).size
        return if (all == 0) 1f else signature.count { it in o.signature }.toFloat() / all
    }
}

/** Les gestes d'un trajet. [target] : il y a un endroit précis à entourer. */
enum class Act(vararg val names: String, val target: Boolean = false) {
    OPEN("open", "open_app", "launch"),
    TAP("tap", "click", "touch", "press", target = true),
    LONG("long", "long_press", "hold", target = true),
    /** L'utilisateur choisit lui-même : une personne, une photo, une date. */
    PICK("pick", "choose", "select"),
    TYPE("type", "write", "input", target = true),
    ENTER("enter", "submit", "validate"),
    SCROLL("scroll"),
    SWIPE("swipe"),
    BACK("back"),
    HOME("home"),
    RECENTS("recents"),
    NOTIFICATIONS("notifications"),
    QUICK("quick", "quick_settings"),
    /** Quelque chose à lire, rien à toucher : « une seule coche grise ? ». La carte a un bouton pour passer à la suite. */
    LOOK("look"),
    /** La demande peut vouloir dire plusieurs choses : une question, et les réponses possibles dans [GuideStep.on]. */
    ASK("ask", "question", "clarify"),
    /** À chercher sur internet : les mots à écrire, et dans [GuideStep.app] le site que l'IA propose. Toujours seul ; [WebSearch] fait la suite. */
    WEB("web", "search_web", "browse"),
    /** Toujours le dernier : ce qui a été obtenu, ou la réponse quand il n'y a rien à montrer. */
    END("end", "done", "finish", "answer");

    companion object {
        fun of(name: String): Act? = name.trim().lowercase().let { n -> entries.firstOrNull { n in it.names } }
    }
}

/** Un trajet connu d'avance ([GuideLibrary]) part de n'importe quel écran de l'appli. Son geste n'a pas lieu d'être si… */
enum class Skip {
    /** la discussion est déjà ouverte, et c'est celle de la personne nommée ; */
    IN_CHAT,
    /** aucune discussion n'est ouverte : il n'y a rien à quitter ; */
    NO_CHAT,
    /** le bouton suivant est déjà à l'écran ; */
    NEXT_HERE,
    /** ce menu, ou cette confirmation, n'existe pas sur ce téléphone. */
    ABSENT;

    companion object {
        fun of(name: String): Skip? = entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }
}

/**
 * Un geste du trajet. [on] : les noms possibles du bouton, le plus probable d'abord. [spot] : l'élément que l'IA a désigné dans l'écran
 * qu'elle a reçu. [at] : où il se trouve (haut, bas, gauche, droite). [xy] : un point, pour une icône vue seulement sur l'image.
 */
data class GuideStep(
    val act: Act, val on: List<String> = emptyList(), val at: String = "", val text: String = "", val app: String = "",
    val dir: String = "", val n: Int = 0, val xy: Pair<Int, Int>? = null, val say: String = "", val spot: Spot? = null, val skip: Skip? = null,
    /** Un bouton du navigateur lui-même : jamais celui, du même nom, de la page affichée. */
    val own: Boolean = false
) {
    /** Le nom à dire ou à écrire pour ce geste. */
    val name: String get() = on.firstOrNull { it.isNotBlank() } ?: spot?.label.orEmpty()

    /** Il y a un endroit précis à entourer. « Garde le doigt sur le message de ton choix » n'en a pas. */
    val located: Boolean get() = act.target && (act == Act.TYPE || on.isNotEmpty() || spot != null)

    /** L'IA oublie parfois de nommer à part le bouton dont elle parle : sa phrase suffit souvent à le retrouver. */
    fun named(): GuideStep = if (on.isNotEmpty() || spot != null || act != Act.TAP && act != Act.LONG) this else GuideText.named(say).let { if (it.isEmpty()) this else copy(on = listOf(it)) }

    /** Un micro : le geste ne finit pas quand le doigt se pose, mais quand on a fini de parler. */
    val talks: Boolean get() = (act == Act.LONG || act == Act.TAP) && (on + spot?.label.orEmpty()).any { GuideMatch.name(it, "micro") >= GuideMatch.SURE }

    fun toJson(): JSONObject = JSONObject().put("do", act.names.first()).apply {
        if (on.isNotEmpty()) put("on", JSONArray(on))
        if (at.isNotEmpty()) put("at", at)
        if (text.isNotEmpty()) put("text", text)
        if (app.isNotEmpty()) put("app", app)
        if (dir.isNotEmpty()) put("dir", dir)
        if (say.isNotEmpty()) put("say", say)
        skip?.let { put("skip", it.name.lowercase()) }
        if (own) put("own", true)
    }

    companion object {
        /** Un geste écrit par l'IA, ou null si ce n'en est pas un. */
        fun of(o: JSONObject): GuideStep? {
            val act = Act.of(o.optString("do")) ?: Act.of(o.optString("type")) ?: return null
            val names = when (val on = o.opt("on") ?: o.opt("label")) {
                is JSONArray -> (0 until on.length()).map { on.optString(it) }
                is String -> listOf(on)
                else -> emptyList()
            }.map { it.trim().take(60) }.filter { it.isNotEmpty() }.distinct().take(5)
            val xy = (o.optJSONArray("xy")?.takeIf { it.length() == 2 }?.let { it.optInt(0, -1) to it.optInt(1, -1) })?.takeIf { it.first >= 0 && it.second >= 0 }
            val n = o.optInt("n", o.optInt("id", 0))
            val at = SIDES.fold(GuideMatch.words(o.optString("at"))) { w, (en, fr) -> w.replace(en, fr) }
            val (say, where) = GuideText.clean(o.optString("say").ifBlank { o.optString("summary") }).let { if (act.target) GuideText.placeless(it, names) else it to "" }
            val step = GuideStep(
                act, names, if (sides(where) > sides(at)) where else at, o.optString("text").trim().take(400), o.optString("app").ifBlank { o.optString("name") }.trim().take(60),
                GuideMatch.words(o.optString("dir").ifBlank { o.optString("direction") }), n, xy, say,
                skip = Skip.of(o.optString("skip")), own = o.optBoolean("own")
            )
            // « Touche la loupe de ton clavier » : ce bouton n'est pas dans l'appli
            if (act == Act.TAP && KEYBOARD.containsMatchIn(say) && names.all { GuideSight.key(it) != null }) return step.copy(act = Act.ENTER, on = emptyList(), at = "", n = 0, xy = null)
            return if (n == 0 && xy == null && act != Act.ASK && act != Act.WEB) step.named() else step
        }

        private val KEYBOARD = Regex("(?<!\\p{L})(?:(?:du|de ton|sur le|sur ton) clavier|(?:the|your) keyboard)(?!\\p{L})", RegexOption.IGNORE_CASE)

        /** En anglais, l'IA place les boutons en anglais. */
        private val SIDES = listOf("bottom" to "bas", "top" to "haut", "left" to "gauche", "right" to "droite")
        private fun sides(at: String) = listOf("haut", "bas", "gauche", "droite").count { it in at }
    }
}

/**
 * Lit la réponse de l'IA morceau par morceau : chaque geste sort dès que son accolade se ferme, sans attendre la suite.
 * Accepte un tableau, {"route":[…]} ou un objet par ligne, avec ou sans texte autour.
 */
class RouteReader {
    private val buf = StringBuilder()
    private val opened = ArrayDeque<Int>()
    private var pos = 0
    private var inString = false
    private var escaped = false

    fun feed(piece: String): List<GuideStep> {
        buf.append(piece)
        val out = mutableListOf<GuideStep>()
        while (pos < buf.length) {
            val c = buf[pos]
            when {
                escaped -> escaped = false
                inString -> if (c == '\\') escaped = true else if (c == '"') inString = false
                c == '"' -> inString = opened.isNotEmpty() // un guillemet hors du JSON (texte d'introduction) n'ouvre rien
                c == '{' -> opened.addLast(pos)
                c == '}' -> opened.removeLastOrNull()?.let { from ->
                    try {
                        GuideStep.of(JSONObject(buf.substring(from, pos + 1)))?.let { out.add(it) }
                    } catch (_: Exception) {
                    }
                }
            }
            pos++
        }
        return out
    }
}

/** Rien ne vient après. */
private val LAST = setOf(Act.END, Act.ASK, Act.WEB)

/** Le trajet en cours : les gestes arrivent de l'IA pendant que l'utilisateur fait déjà les premiers. */
class Route(steps: List<GuideStep> = emptyList(), closed: Boolean = false) {
    private val list = ArrayList<GuideStep>().apply { steps.forEach { put(it) } }

    /** Plus aucun geste n'arrivera. */
    @Volatile
    var closed = closed
        private set

    /** Pourquoi la réponse de l'IA manque ou s'est arrêtée (null si elle est entière). */
    @Volatile
    var error: String? = null
        private set

    @Synchronized
    fun add(s: GuideStep) { if (!closed && list.none { it.act in LAST } && list.size < MAX_STEPS) list.put(s) }

    /** Un geste que l'IA a oublié, avant celui de la place [i]. */
    @Synchronized
    fun insert(i: Int, s: GuideStep) { list.add(i.coerceIn(0, list.size), s) }

    /** « Relâche pour envoyer » termine l'appui qui précède : ce n'est pas un geste de plus. */
    private fun ArrayList<GuideStep>.put(s: GuideStep) { if (s.act == Act.END || !GuideText.releases(s.say) || lastOrNull()?.act !in setOf(Act.LONG, Act.SWIPE)) add(s) }

    @Synchronized
    fun close(error: String? = null) { if (!closed) { this.error = error; closed = true } }

    @Synchronized
    operator fun get(i: Int): GuideStep? = list.getOrNull(i)

    @Synchronized
    fun steps(): List<GuideStep> = ArrayList(list)

    /** Tout le trajet est connu, jusqu'au bout : on peut dire « 2 sur 4 ». */
    val complete: Boolean get() = closed || steps().lastOrNull()?.act in LAST

    private companion object { const val MAX_STEPS = 24 }
}

/** Retrouve à l'écran ce que l'IA a nommé, malgré les petites différences de version, de langue ou d'accents. */
object GuideMatch {
    /** En dessous, ce n'est pas le bon bouton : rien n'est entouré. */
    const val ENOUGH = 70

    /** Assez sûr pour sauter un geste devenu inutile. */
    const val SURE = 84

    class Found(val spot: Spot, val zone: Zone, val score: Int)

    fun words(s: String): String = AppCatalog.words(s)

    /** Chaque ligne : des noms du même bouton d'une appli ou d'une langue à l'autre. */
    private val SAME = """
envoyer, send, envoi, fleche verte, fleche d envoi, avion en papier, green arrow, send arrow, paper plane, paper airplane
rechercher, recherche, chercher, search, loupe, find, trouver, magnifying glass
plus d options, autres options, options supplementaires, more options, more, plus, menu, trois points, trois petits points, trois points verticaux, three dots, three little dots, three small dots, three vertical dots, three dot menu, overflow menu
menu, trois traits, trois barres, menu de navigation, ouvrir le menu de navigation, afficher le menu de navigation, navigation drawer, open navigation drawer, three lines, three bars, hamburger menu
parametres, reglages, settings, preferences, roue dentee, roue crantee, engrenage, gear, gear wheel, cog
retour, precedent, back, navigate up, revenir en haut de la page, revenir en arriere, remonter
joindre, piece jointe, pieces jointes, ajouter une piece jointe, joindre un fichier, attach, attachment, attach file, trombone, paperclip, paper clip
galerie, gallery, photos, album, albums, photos et videos, phototheque
appareil photo, camera, prendre une photo, take photo, take a photo
partager, share, partage
supprimer, delete, effacer, corbeille, mettre a la corbeille, placer dans la corbeille, trash, remove, trash can, bin, recycle bin, move to trash, move to bin
ajouter, add, nouveau, nouvelle, new, creer, create
nouveau message, nouvelle discussion, nouvelle conversation, demarrer une discussion, new message, new chat, start chat, composer, compose, rediger, ecrire, crayon, pencil, write, start a chat, new conversation
suivant, next, continuer, continue
valider, confirmer, confirm, terminer, termine, done, ok
enregistrer, save, sauvegarder
annuler, cancel
fermer, close, dismiss
modifier, edit, editer, crayon, pencil
copier, copy
coller, paste
selectionner, select
tout selectionner, select all
appeler, call, appel vocal, voice call, audio call, passer un appel, combine, telephone vert, handset, green phone
appel video, video call, appel visio
contacts, contact, repertoire, people
discussions, chats, conversations, messages
accueil, home, page d accueil, maison, house, home page
profil, profile, compte, account, mon compte, mon profil
photo de profil, avatar, profile picture, profile photo
confidentialite, privacy, confidentialite et securite
notifications, notification, notifications et barre d etat, notifications et centre de controle, cloche, bell
affichage, ecran, display, affichage et luminosite
son, sons, sound, sons et vibrations, sons et vibration, son et vibration, sound and vibration
batterie, battery, batterie et performances
bloquer, block, liste noire, ajouter a la liste noire, bloquer le contact, bloquer le numero, block contact, block number
telecharger, download, telechargement
installer, install
mettre a jour, update, mise a jour
micro, microphone, mic, message vocal, voice message, enregistrer un message vocal, enregistrement vocal, note vocale, voice note, message audio, record voice message, record audio
emoji, emojis, smiley, emoticone, emoticones
j aime, like, coeur, aimer, heart, thumbs up
activer, allumer, turn on, enable
desactiver, eteindre, turn off, disable
se connecter, connexion, sign in, log in, login
se deconnecter, deconnexion, sign out, log out
infos, info, informations, details, detail, a propos, about
langue, langues, language, langues et saisie, langue et saisie
applications, applis, apps, applications installees, gerer les applications
archiver, archive
epingler, pin
repondre, reply
transferer, forward
autoriser, allow
refuser, deny, ne pas autoriser
position, localisation, location, emplacement
favoris, favori, favorite, favorites, etoile, star
filtrer, filtres, filter, filters
trier, sort
itineraire, directions
lecture, lire, play
document, documents, fichier, fichiers, file, files
""".trim().lines().map { l -> l.split(',').map { it.trim() }.filter { it.isNotEmpty() } }

    /** Les mêmes, avec les noms que portent ces boutons dans la langue du téléphone. */
    private class Names(val phone: Lang.Tongue?) {
        val groups: Map<String, List<List<String>>> = HashMap<String, MutableList<List<String>>>().apply {
            val all = SAME.map { it.toMutableList() }.toMutableList()
            for ((fr, names) in phone?.book?.part(Book.BUTTONS).orEmpty()) {
                val n = names.map { words(it) }
                all.filter { words(fr) in it }.ifEmpty { listOf(mutableListOf(words(fr)).also { all.add(it) }) }.forEach { it.addAll(n) }
            }
            all.forEach { g -> g.distinct().let { d -> d.forEach { getOrPut(it) { mutableListOf() }.add(d) } } }
        }
    }

    @Volatile private var names: Names? = null
    private val BY_NAME: Map<String, List<List<String>>> get() = (names?.takeIf { it.phone === Lang.phone } ?: Names(Lang.phone).also { names = it }).groups

    /** « Bouton Envoyer », « l'icône trombone » : l'IA décrit parfois au lieu de nommer. */
    private val LEAD = Regex(
        "^(?:(?:le|la|les|l|un|une|the|a|an) )?(?:(?:bouton|icone|onglet|touche|champ|case|ligne|option|button|icon|tab|field) )" +
            "(?:(?:de|du|des|d|en forme de|pour) )?(?:(?:le|la|les|l|un|une) )?"
    )
    private val TAIL = Regex(" (?:button|icon|tab|bouton|icone|onglet)$")

    private val SMALL = setOf("le", "la", "les", "l", "un", "une", "des", "de", "du", "d", "the", "a", "an")

    /** Sans pluriel ni petits mots : « Photos de profil » et « Photo du profil » se valent. */
    private fun flat(s: String) = s.split(' ').filter { it !in SMALL }.joinToString(" ") { if (it.length > 3) it.trimEnd('s', 'x') else it }.ifEmpty { s }

    /** [other] : [n] est un autre nom du bouton cherché. « Photos » désigne alors la galerie, et « Photo » une seule image : ce n'est pas pareil. */
    private fun direct(n: String, l: String, other: Boolean = false): Int {
        if (n.isEmpty() || l.isEmpty()) return 0
        if (n == l) return 100
        val extra = 4 * (l.count { it == ' ' } - n.count { it == ' ' })
        if (l.startsWith("$n ")) return 90 - extra
        if (flat(n) == flat(l)) return if (other && ' ' !in n && ' ' !in l) 0 else 92
        if (" $l ".contains(" $n ")) return 82 - extra
        if (l.length >= 3 && " $n ".contains(" $l ")) return 72 + extra // le nom attendu est plus long que ce qui est écrit
        if (n.length >= 5 && l.length >= 5) {
            val sim = 100 - TextUtil.levenshtein(n, l) * 100 / maxOf(n.length, l.length)
            if (sim >= 88) return 76
        }
        return 0
    }

    /** Un nom de bouton courant, sous une forme ou une autre. [n] : passé par [words]. */
    fun known(n: String) = n in BY_NAME

    /** À quel point [label], lu à l'écran, est le bouton que l'IA appelle [name] : 0 (rien à voir) à 100 (le même nom). */
    fun name(name: String, label: String): Int {
        if (name.isBlank() || label.isBlank()) return 0
        if (name.trim().equals(label.trim(), ignoreCase = true)) return 100
        val n = words(name)
        val core = n.replace(LEAD, "").replace(TAIL, "").ifEmpty { n }
        var best = 0
        // « Message vocal, appuyez longuement pour enregistrer » : le nom du bouton vient avant son mode d'emploi
        val head = label.split(PART_END, 2).first()
        for ((i, part) in (listOf(label) + label.split(" – ").filter { it != label } + head.takeIf { it != label && it.length in 2..40 }).filterNotNull().withIndex()) {
            val l = words(part)
            val less = if (i == 0) 0 else 3
            var s = direct(n, l)
            if (core != n) s = maxOf(s, direct(core, l) - 2)
            if (s < SURE) for (group in BY_NAME[core].orEmpty()) for (w in group) if (w != core) s = maxOf(s, minOf(SURE, direct(w, l, other = true) - 6))
            best = maxOf(best, s - less)
        }
        return best.coerceAtLeast(0)
    }

    fun name(names: List<String>, label: String): Int = names.withIndex().maxOfOrNull { (i, n) -> name(n, label) - minOf(i, 3) }?.coerceAtLeast(0) ?: 0

    /** Ce que l'utilisateur doit vraiment toucher : la ligne entière d'un réglage, et pas seulement son texte. */
    private fun row(s: Spot, screen: GuideScreen, long: Boolean): Spot? {
        if (s.clickable || s.editable || long && s.long) return s
        val max = screen.width.toLong() * screen.height * 3 / 10
        return screen.spots.filter { (it.clickable || long && it.long) && it.zone.area in 1 until max && it.zone.holds(s.zone) }.minByOrNull { it.zone.area }
    }

    private fun place(at: String, z: Zone, screen: GuideScreen): Int {
        if (at.isEmpty()) return 0
        var s = 0
        fun hint(said: Boolean, right: Boolean) { if (said) s += if (right) 3 else -6 }
        hint("haut" in at || "top" in at, z.cy < screen.height * 0.45)
        hint("bas" in at || "bottom" in at, z.cy > screen.height * 0.55)
        hint("gauche" in at || "left" in at, z.cx < screen.width * 0.5)
        hint("droite" in at || "right" in at, z.cx > screen.width * 0.5)
        return s
    }

    /** [raw] : ce que vaut le nom seul, sans compter l'endroit annoncé. */
    private class Candidate(val found: Found, val raw: Int)

    private fun candidates(step: GuideStep, screen: GuideScreen): List<Candidate> {
        val writes = step.act == Act.TYPE
        val whole = screen.width.toLong() * screen.height
        val mic = step.talks
        val out = ArrayList<Candidate>()
        for (s in screen.spots) {
            if (step.own && s.web) continue
            // Une ligne qui résume un message vocal reçu n'est pas un micro
            if (s.zone.area > whole / 2 || mic && s.zone.width > screen.width * 0.45) continue
            val raw = name(step.on, s.label)
            if (raw < ENOUGH - 13) continue // aucun bonus ne la rattraperait
            // « À », « De » : le nom d'une ligne à remplir, ou un filtre de recherche. Seul un champ se remplit
            if (writes && !s.editable && words(s.label).length < 3) continue
            val row = row(s, screen, step.act == Act.LONG)
            if (mic && row != null && row.zone.width > screen.width * 0.45) continue
            val zone = (row ?: s).zone
            out += Candidate(Found(s, zone, raw - (if (row == null) 20 else 0) + (if (!writes) 0 else if (s.editable) 10 else -8) + place(step.at, zone, screen)), raw)
        }
        return out
    }

    /**
     * Le même nom sur plusieurs éléments de la même largeur : les photos d'un album, les « Marie » d'une liste. Aucun n'est « le » bouton, et
     * en entourer un au hasard tromperait. Un nom exact répété sur une seule colonne reste un bouton : les trois points de chaque ligne.
     */
    private fun crowd(best: Candidate, all: List<Candidate>, screen: GuideScreen): List<Candidate> {
        val step = (screen.width / 24).coerceAtLeast(1)
        val same = all.filter { it.raw >= best.raw - 4 && kotlin.math.abs(it.found.zone.width - best.found.zone.width) <= step }.distinctBy { it.found.zone }
        val columns = same.map { it.found.zone.left / step }.distinct().size
        return if (same.size >= (if (best.raw < 95) 3 else 4) && (best.raw < 95 || columns >= 2)) same else emptyList()
    }

    /** L'endroit à toucher pour ce geste, ou null s'il n'est pas sur cet écran. */
    fun find(step: GuideStep, screen: GuideScreen): Found? {
        same(step.spot, screen)?.let { return it }
        val all = candidates(step, screen)
        val best = all.filter { it.found.score >= ENOUGH && !vague(step, it, screen) }.maxWithOrNull(compareBy({ it.found.score }, { -it.found.zone.area }))
        if (best != null) return if (crowd(best, all, screen).isEmpty()) best.found else null
        if (step.act == Act.TYPE) fields(screen).let { f ->
            // Le champ où l'on écrit, ou le seul de la page. Jamais une recherche à la place d'un nom ou d'un message
            (f.firstOrNull { it.focused } ?: f.singleOrNull())?.takeIf { !GuideSight.searches(it.label) || step.on.isEmpty() && it.focused || GuideSight.searches(step) }?.let { return Found(it, it.zone, ENOUGH) }
            if (f.isEmpty() && step.on.isNotEmpty() && GuideSight.searches(step)) GuideSight.searchBar(screen)?.let { return Found(it, it.zone, ENOUGH) }
        }
        return null
    }

    /** « Plus » en bas d'une fenêtre fait lire la suite : ce n'est pas le menu « Plus d'options » attendu en haut. */
    private fun vague(step: GuideStep, c: Candidate, screen: GuideScreen): Boolean =
        // Un onglet déjà ouvert peut-être : « Alarme samedi, 09:00 », au milieu de la page, n'est pas l'onglet « Alarme » du bas
        step.skip == Skip.NEXT_HERE && "bas" in step.at && c.found.zone.cy < screen.height * 0.75 && step.on.none { words(it) == words(c.found.spot.label) } ||
        words(c.found.spot.label).let { it == "plus" || it == "more" } && ("haut" in step.at || "top" in step.at) && c.found.zone.cy > screen.height / 2 && step.on.none { n -> words(n).let { it == "plus" || it == "more" } }

    /** Ce que cherche ce geste porte le même nom à plusieurs endroits : ils sont là, et c'est à l'utilisateur de choisir. */
    fun several(step: GuideStep, screen: GuideScreen): Boolean {
        if (!step.located || step.act == Act.TYPE) return false
        val all = candidates(step, screen)
        val best = all.filter { it.found.score >= ENOUGH }.maxWithOrNull(compareBy({ it.found.score }, { -it.found.zone.area })) ?: return false
        return crowd(best, all, screen).isNotEmpty()
    }

    /** L'élément que l'IA a montré du doigt dans l'écran reçu : le même nom au même endroit, ou le même nom ailleurs. */
    private fun same(wanted: Spot?, screen: GuideScreen): Found? {
        if (wanted == null) return null
        val px = screen.height / 40
        val named = if (wanted.label.isBlank()) emptyList() else screen.spots.filter { it.label == wanted.label && it.editable == wanted.editable }
        val s = named.firstOrNull { it.zone.near(wanted.zone, px) } ?: named.singleOrNull()
            ?: screen.spots.firstOrNull { wanted.label.isBlank() && it.label.isBlank() && it.clickable == wanted.clickable && it.zone.near(wanted.zone, px) }
            ?: return null
        return Found(s, (row(s, screen, false) ?: s).zone, 100)
    }

    fun fields(screen: GuideScreen): List<Spot> = screen.spots.filter { it.editable }

    /** « Marie Dupont » est Marie. « Marie, Paul et Léa », « Marie : à demain » et « Marie écrit… » ne sont pas elle. */
    private fun isPerson(name: String, title: String): Boolean {
        val n = words(name)
        val t = words(title)
        return n.isNotEmpty() && (t == n || t.startsWith("$n ") && title.none { it in ",:…" } && "..." !in title)
    }

    /** La discussion ouverte est celle de cette personne : son nom est le titre, tout en haut. */
    fun titled(name: String, screen: GuideScreen): Boolean {
        val bar = screen.height * if (screen.width > screen.height) 0.22 else 0.12
        return screen.spots.any { !it.editable && it.zone.cy < bar && isPerson(name, it.label.substringBefore(" – ")) }
    }

    /** La ligne de cette personne dans une liste, si une seule y ressemble. Elle est nommée au début de la ligne, pas dans le message affiché dessous. */
    fun person(name: String, screen: GuideScreen): Spot? {
        val rows = screen.spots.filter { (it.clickable || it.long) && !it.editable && it.zone.cy > screen.height * 0.1 }.map { it to it.label.split(" – ") }
        val exact = rows.filter { (_, parts) -> parts.take(2).any { words(it) == words(name) } }
        return (exact.ifEmpty { rows.filter { (_, parts) -> isPerson(name, parts.first()) } }).singleOrNull()?.first
    }

    /** L'un de ces noms est-il visible ? (ce que l'on cherche en faisant défiler) */
    fun visible(names: List<String>, screen: GuideScreen): Found? = if (names.isEmpty()) null else find(GuideStep(Act.TAP, names), screen)

    // ------------------------------------------------------------------ l'écran, résumé pour l'IA

    /** [spots] : les éléments numérotés, dans l'ordre des numéros. */
    class Outline(val text: String, val spots: List<Spot>)

    private val NUMBER = Regex("(?<![\\p{L}\\d])\\+?\\d(?:[ .\\-]?\\d){5,}")
    private val MAIL = Regex("\\S+@\\S+\\.\\S+")

    /** « Marie, Tu viens ce soir ?, 18:30 ». Le point de « Dr. Martin » ne coupe rien. */
    private val PART_END = Regex("(?:[,:;]|(?<=\\p{L}{4})\\.) ")

    /** Le titre d'une ligne, sans ce qui est écrit dessous ni ce qui la suit : « Marie », pas le début de son message. */
    private fun brief(label: String): String {
        val title = label.substringBefore(" – ").replace(Regex("\\s+"), " ").trim()
        return title.split(PART_END).first().trim().take(40).replace(MAIL, ai("(adresse)", "(address)")).replace(NUMBER, ai("(numéro)", "(number)"))
    }

    /**
     * L'écran en quelques lignes : ce qui se touche, et les titres courts du haut de la page. Les textes (messages, mails, articles) n'y
     * sont pas : ils ne servent pas à montrer un bouton, et n'ont donc pas à partir sur internet. Les numéros et les adresses non plus.
     * [letters] : une messagerie ou une boîte mail, où même un titre (l'objet d'un mail) est ce que quelqu'un a écrit.
     */
    fun outline(screen: GuideScreen, max: Int = 60, chars: Int = 2800, letters: Boolean = false): Outline {
        val whole = screen.width.toLong() * screen.height
        fun touch(s: Spot) = s.clickable || s.editable || s.checked != null || s.long
        // Une question d'Android, une petite fenêtre : tous ses textes comptent. Une conversation (on y écrit en bas) : son titre seulement.
        val dialog = !letters && screen.spots.size <= FEW && screen.spots.none { it.editable || it.long }
        val talk = screen.chat
        val bar = screen.height * 0.12
        val top = if (talk || letters) bar else screen.height * 0.3
        // Un message se garde appuyé, ou en dit trop long pour un bouton
        fun bubble(s: Spot) = talk && !s.editable && s.zone.cy > bar && (s.long || words(s.label).count { it == ' ' } >= 4)
        val touched = screen.spots.filter { touch(it) && it.zone.area < whole / 2 }
        val rows = (touched.filter { it.label.isNotBlank() || it.editable }.take(max) + touched.filter { it.label.isBlank() && !it.editable }.take(12))
        val titles = screen.spots.filter { t ->
            !touch(t) && t.label.length in 2..32 && (dialog || t.zone.cy < top) && rows.none { it.zone.holds(t.zone) && words(it.label).contains(words(t.label)) }
        }.take(16)
        val chosen = (rows + titles).sortedWith(compareBy({ it.zone.top / 24 }, { it.zone.left }))
        val kept = mutableListOf<Spot>()
        val sb = StringBuilder()
        for (s in chosen) {
            val hold = ai("appui long", "long press")
            val kind = when { s.editable -> ai("champ", "field"); s.checked != null -> ai("case", "checkbox"); s.long && bubble(s) -> hold; s.clickable -> ai("bouton", "button"); s.long -> hold; else -> ai("texte", "text") }
            val name = if (s.editable && s.text.isNotBlank()) ai("(rempli)", "(filled)") else if (kind == hold || bubble(s)) "" else brief(s.label)
            val box = when (s.checked) { null -> ""; true -> ai(" cochée", " checked"); false -> ai(" décochée", " unchecked") }
            val line = "${kept.size + 1} $kind ${if (name.isBlank()) ai("sans nom", "no name") else "« $name »"}${where(s.zone, screen)}$box\n"
            if (sb.length + line.length > chars) break
            sb.append(line); kept.add(s)
        }
        if (screen.spots.any { it.scrollable && it.zone.height > screen.height / 3 }) sb.append(ai("La page défile.\n", "The page scrolls.\n"))
        return Outline(sb.toString(), kept)
    }

    private const val FEW = 12

    private fun where(z: Zone, s: GuideScreen): String {
        val v = when { z.cy < s.height * 0.15 -> ai("haut", "top"); z.cy > s.height * 0.85 -> ai("bas", "bottom"); else -> "" }
        val h = if (z.width > s.width * 0.4) "" else when { z.cx < s.width * 0.33 -> ai("gauche", "left"); z.cx > s.width * 0.67 -> ai("droite", "right"); else -> "" }
        return listOf(v, h).filter { it.isNotEmpty() }.joinToString(" ").let { if (it.isEmpty()) "" else " $it" }
    }
}
