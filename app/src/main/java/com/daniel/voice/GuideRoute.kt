package com.daniel.voice

import org.json.JSONArray
import org.json.JSONObject

/*
 * « Montre-moi comment ». L'IA donne tout le trajet dans une seule réponse ; ce fichier la lit pendant qu'elle arrive et retrouve
 * chaque bouton à l'écran par son nom. Entre deux gestes, Daniel n'attend donc plus rien d'internet.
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

/** Un élément visible : bouton, champ, texte. [text] : ce qui est écrit dans un champ. [ref] : l'élément d'Android. */
data class Spot(
    val label: String, val zone: Zone,
    val clickable: Boolean = false, val long: Boolean = false, val editable: Boolean = false, val focused: Boolean = false,
    val scrollable: Boolean = false, val checked: Boolean? = null, val password: Boolean = false,
    val pkg: String = "", val text: String = "", val ref: Any? = null
)

/** L'écran à un instant, sans les fenêtres de Daniel ni le clavier. */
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
    /** Toujours le dernier : ce qui a été obtenu, ou la réponse quand il n'y a rien à montrer. */
    END("end", "done", "finish", "answer");

    companion object {
        fun of(name: String): Act? = name.trim().lowercase().let { n -> entries.firstOrNull { n in it.names } }
    }
}

/**
 * Un geste du trajet. [on] : les noms possibles du bouton, le plus probable d'abord. [spot] : l'élément que l'IA a désigné dans l'écran
 * qu'elle a reçu. [at] : où il se trouve (haut, bas, gauche, droite). [xy] : un point, pour une icône vue seulement sur l'image.
 */
data class GuideStep(
    val act: Act, val on: List<String> = emptyList(), val at: String = "", val text: String = "", val app: String = "",
    val dir: String = "", val n: Int = 0, val xy: Pair<Int, Int>? = null, val say: String = "", val spot: Spot? = null
) {
    /** Le nom à dire ou à écrire pour ce geste. */
    val name: String get() = on.firstOrNull { it.isNotBlank() } ?: spot?.label.orEmpty()

    /** Il y a un endroit précis à entourer. « Garde le doigt sur le message de ton choix » n'en a pas. */
    val located: Boolean get() = act.target && (act == Act.TYPE || on.isNotEmpty() || spot != null)

    fun toJson(): JSONObject = JSONObject().put("do", act.names.first()).apply {
        if (on.isNotEmpty()) put("on", JSONArray(on))
        if (at.isNotEmpty()) put("at", at)
        if (text.isNotEmpty()) put("text", text)
        if (app.isNotEmpty()) put("app", app)
        if (dir.isNotEmpty()) put("dir", dir)
        if (say.isNotEmpty()) put("say", say)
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
            return GuideStep(
                act, names, GuideMatch.words(o.optString("at")), o.optString("text").trim().take(400), o.optString("app").ifBlank { o.optString("name") }.trim().take(60),
                GuideMatch.words(o.optString("dir").ifBlank { o.optString("direction") }), o.optInt("n", o.optInt("id", 0)), xy, GuideText.clean(o.optString("say").ifBlank { o.optString("summary") })
            )
        }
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

/** Le trajet en cours : les gestes arrivent de l'IA pendant que l'utilisateur fait déjà les premiers. */
class Route(steps: List<GuideStep> = emptyList(), closed: Boolean = false) {
    private val list = ArrayList(steps)

    /** Plus aucun geste n'arrivera. */
    @Volatile
    var closed = closed
        private set

    /** Pourquoi la réponse de l'IA manque ou s'est arrêtée (null si elle est entière). */
    @Volatile
    var error: String? = null
        private set

    @Synchronized
    fun add(s: GuideStep) { if (!closed && list.none { it.act == Act.END } && list.size < MAX_STEPS) list.add(s) }

    @Synchronized
    fun close(error: String? = null) { if (!closed) { this.error = error; closed = true } }

    @Synchronized
    operator fun get(i: Int): GuideStep? = list.getOrNull(i)

    @Synchronized
    fun steps(): List<GuideStep> = ArrayList(list)

    /** Tout le trajet est connu, jusqu'au bout : on peut dire « 2 sur 4 ». */
    val complete: Boolean get() = closed || steps().lastOrNull()?.act == Act.END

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
envoyer, send, envoi
rechercher, recherche, chercher, search, loupe, find, trouver
plus d options, autres options, options supplementaires, more options, more, plus, menu, trois points
parametres, reglages, settings, preferences
retour, precedent, back, navigate up, revenir en haut de la page, revenir en arriere, remonter
joindre, piece jointe, pieces jointes, ajouter une piece jointe, joindre un fichier, attach, attachment, attach file, trombone
galerie, gallery, photos, album, albums, photos et videos, phototheque
appareil photo, camera, prendre une photo, take photo, take a photo
partager, share, partage
supprimer, delete, effacer, corbeille, mettre a la corbeille, placer dans la corbeille, trash, remove
ajouter, add, nouveau, nouvelle, new, creer, create
nouveau message, nouvelle discussion, nouvelle conversation, demarrer une discussion, new message, new chat, start chat, composer, compose, rediger, ecrire
suivant, next, continuer, continue
valider, confirmer, confirm, terminer, termine, done, ok
enregistrer, save, sauvegarder
annuler, cancel
fermer, close, dismiss
modifier, edit, editer
copier, copy
coller, paste
selectionner, select
tout selectionner, select all
appeler, call, appel vocal, voice call, audio call, passer un appel
appel video, video call, appel visio
contacts, contact, repertoire, people
discussions, chats, conversations, messages
accueil, home, page d accueil
profil, profile, compte, account, mon compte, mon profil
confidentialite, privacy, confidentialite et securite
notifications, notification, notifications et barre d etat, notifications et centre de controle
affichage, ecran, display, affichage et luminosite
son, sons, sound, sons et vibrations, sons et vibration, son et vibration, sound and vibration
batterie, battery, batterie et performances
bloquer, block, liste noire, ajouter a la liste noire, bloquer le contact, bloquer le numero, block contact, block number
telecharger, download, telechargement
installer, install
mettre a jour, update, mise a jour
micro, microphone, message vocal, voice message, enregistrer un message vocal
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

    private val BY_NAME: Map<String, List<List<String>>> = HashMap<String, MutableList<List<String>>>().apply {
        SAME.forEach { g -> g.forEach { getOrPut(it) { mutableListOf() }.add(g) } }
    }

    /** « Bouton Envoyer », « l'icône trombone » : l'IA décrit parfois au lieu de nommer. */
    private val LEAD = Regex("^(?:(?:le|la|les|l|un|une|the|a) )?(?:(?:bouton|icone|onglet|touche|champ|case|ligne|option|button|icon|tab|field) )(?:(?:de|du|des|d|en forme de|pour) )?(?:(?:le|la|les|l|un|une) )?")
    private val TAIL = Regex(" (?:button|icon|tab|bouton|icone|onglet)$")

    private val SMALL = setOf("le", "la", "les", "l", "un", "une", "des", "de", "du", "d", "the", "a")

    /** Sans pluriel ni petits mots : « Photos de profil » et « Photo du profil » se valent. */
    private fun flat(s: String) = s.split(' ').filter { it !in SMALL }.joinToString(" ") { if (it.length > 3) it.trimEnd('s', 'x') else it }.ifEmpty { s }

    private fun direct(n: String, l: String): Int {
        if (n.isEmpty() || l.isEmpty()) return 0
        if (n == l) return 100
        val extra = 4 * (l.count { it == ' ' } - n.count { it == ' ' })
        if (l.startsWith("$n ")) return 90 - extra
        if (flat(n) == flat(l)) return 92
        if (" $l ".contains(" $n ")) return 82 - extra
        if (l.length >= 3 && " $n ".contains(" $l ")) return 72 + extra // le nom attendu est plus long que ce qui est écrit
        if (n.length >= 5 && l.length >= 5) {
            val sim = 100 - TextUtil.levenshtein(n, l) * 100 / maxOf(n.length, l.length)
            if (sim >= 88) return 76
        }
        return 0
    }

    /** À quel point [label], lu à l'écran, est le bouton que l'IA appelle [name] : 0 (rien à voir) à 100 (le même nom). */
    fun name(name: String, label: String): Int {
        if (name.isBlank() || label.isBlank()) return 0
        if (name.trim().equals(label.trim(), ignoreCase = true)) return 100
        val n = words(name)
        val core = n.replace(LEAD, "").replace(TAIL, "").ifEmpty { n }
        var best = 0
        for ((i, part) in (listOf(label) + label.split(" – ").filter { it != label }).withIndex()) {
            val l = words(part)
            val less = if (i == 0) 0 else 3
            var s = direct(n, l)
            if (core != n) s = maxOf(s, direct(core, l) - 2)
            if (s < SURE) for (group in BY_NAME[core].orEmpty()) for (w in group) if (w != core) s = maxOf(s, minOf(SURE, direct(w, l) - 6))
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

    /** L'endroit à toucher pour ce geste, ou null s'il n'est pas sur cet écran. */
    fun find(step: GuideStep, screen: GuideScreen): Found? {
        same(step.spot, screen)?.let { return it }
        val writes = step.act == Act.TYPE
        val whole = screen.width.toLong() * screen.height
        var best: Found? = null
        for (s in screen.spots) {
            if (s.zone.area > whole / 2) continue
            var score = name(step.on, s.label)
            if (score < ENOUGH - 13) continue // aucun bonus ne la rattraperait
            val row = row(s, screen, step.act == Act.LONG)
            if (row == null) score -= 20
            if (writes) score += if (s.editable) 10 else -8
            score += place(step.at, (row ?: s).zone, screen)
            val zone = (row ?: s).zone
            if (score >= ENOUGH && (best == null || score > best.score || score == best.score && zone.area < best.zone.area)) best = Found(s, zone, score)
        }
        if (best != null) return best
        if (writes) fields(screen).let { f -> (f.firstOrNull { it.focused } ?: f.singleOrNull())?.let { return Found(it, it.zone, ENOUGH) } }
        return null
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
        return title.split(PART_END).first().trim().take(40).replace(MAIL, "(adresse)").replace(NUMBER, "(numéro)")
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
        val talk = (if (screen.keyboardTop > 0) screen.keyboardTop else screen.height).let { h -> screen.spots.any { it.editable && it.zone.cy > h / 2 } }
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
            val kind = when { s.editable -> "champ"; s.checked != null -> "case"; s.long && bubble(s) -> "appui long"; s.clickable -> "bouton"; s.long -> "appui long"; else -> "texte" }
            val name = if (s.editable && s.text.isNotBlank()) "(rempli)" else if (kind == "appui long" || bubble(s)) "" else brief(s.label)
            val line = "${kept.size + 1} $kind ${if (name.isBlank()) "sans nom" else "« $name »"}${where(s.zone, screen)}${if (s.checked == null) "" else if (s.checked) " cochée" else " décochée"}\n"
            if (sb.length + line.length > chars) break
            sb.append(line); kept.add(s)
        }
        if (screen.spots.any { it.scrollable && it.zone.height > screen.height / 3 }) sb.append("La page défile.\n")
        return Outline(sb.toString(), kept)
    }

    private const val FEW = 12

    private fun where(z: Zone, s: GuideScreen): String {
        val v = when { z.cy < s.height * 0.15 -> "haut"; z.cy > s.height * 0.85 -> "bas"; else -> "" }
        val h = if (z.width > s.width * 0.4) "" else when { z.cx < s.width * 0.33 -> "gauche"; z.cx > s.width * 0.67 -> "droite"; else -> "" }
        return listOf(v, h).filter { it.isNotEmpty() }.joinToString(" ").let { if (it.isEmpty()) "" else " $it" }
    }
}

/** Les mots de Daniel pendant qu'il montre. */
object GuideText {
    const val START = "Je te montre."
    const val SEARCHING = "Je cherche le chemin le plus simple."
    const val STOPPED = "D'accord, j'arrête de te montrer."
    const val IDLE = "Je m'arrête là. Redemande-moi quand tu veux que je te montre."
    const val LOST = "Je ne retrouve pas la suite sur cet écran. Redemande-moi depuis l'écran où tu es."
    const val OVER = "Voilà, tu connais le chemin."
    const val LOOKING = "Je regarde où c'est."
    const val PRIVATE = "Écran privé : je ne l'envoie pas. Continue, je reprends juste après."
    const val YOUR_CHOICE = "À toi de choisir."
    const val MORE = "Continue à faire défiler."

    /** Une phrase d'IA, prête à être dite et écrite : une ligne, sans pictogramme, courte. */
    fun clean(s: String, max: Int = 160): String {
        val t = s.filter { c -> !c.isSurrogate() && Character.getType(c).toByte() != Character.OTHER_SYMBOL && c != '\uFE0F' && c != '\u200D' }
            .replace(Regex("[\\s*#`]+"), " ").trim()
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
}
