package com.daniel.voice

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Looper
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Clavier "mains libres" affiché par-dessus l'écran du visage.
 *
 * - Le pointeur est piloté par la tête (lacet / tangage calculés ailleurs) via [setPointer].
 * - Une touche est pressée quand le curseur y reste [dwellMs] (2 s par défaut),
 *   ou immédiatement via [select] (clignement long, détecté ailleurs).
 * - Le toucher classique fonctionne aussi (ACTION_UP sur une tuile), pour tester à la main.
 *
 * Grille 4 x 4 :
 *   ligne 0 : 3 suggestions de mots | Effacer
 *   lignes 1-2, colonnes 0-2 : 6 groupes de caractères (ou les caractères du groupe choisi)
 *   lignes 1-2, colonne 3 : Espace / Valider
 *   ligne 3 : 123|ABC | Phrases | Lire | Fermer
 *
 * Page "Phrases" : les 8 tuiles des lignes 1-2 deviennent 8 phrases rapides.
 *
 * CHOIX POUR "COPIER" : quand la page Phrases est ouverte, la ligne du bas change :
 *   - la tuile "123 / ABC" (inutile sur cette page) devient "Copier"
 *     -> listener.onCommit(text, Action.COPY) ;
 *   - la tuile "Phrases" devient "Retour" (referme la page).
 * Ainsi "Copier" est toujours à deux appuis maximum (Phrases puis Copier), sans
 * réduire le nombre de phrases ni ajouter de geste spécial.
 *
 * Valider / Lire / Copier ne vident pas le texte : c'est à l'appelant d'appeler [clear]
 * s'il le souhaite. Les mots du texte envoyé sont mémorisés pour les suggestions.
 */
class EyeKeyboardView(context: Context) : View(context) {

    enum class Action { TYPE_IN_APP, SPEAK, COPY }

    interface Listener {
        fun onCommit(text: String, action: Action)
        fun onClose()
        fun onKeyPressed() {}          // pour un petit retour haptique
    }

    var listener: Listener? = null
    var dwellMs: Long = 2000

    /** Texte actuellement saisi (lisible depuis n'importe quel thread). */
    val text: String get() = textSnapshot

    // ---------------------------------------------------------------- constantes

    private companion object {
        const val COLS = 4
        const val ROWS = 4
        const val SLOTS = COLS * ROWS

        // Types de tuiles
        const val K_NONE = 0        // tuile vide / désactivée
        const val K_SUGGEST = 1
        const val K_BACKSPACE = 2
        const val K_GROUP = 3
        const val K_CHAR = 4
        const val K_BACK = 5        // retour aux groupes
        const val K_SPACE = 6
        const val K_VALIDATE = 7
        const val K_MODE = 8
        const val K_PHRASES = 9     // ouvre / ferme la page Phrases
        const val K_SPEAK = 10
        const val K_CLOSE = 11
        const val K_PHRASE = 12
        const val K_COPY = 13

        // Icônes (dessinées avec des Path sur une grille 24 x 24)
        const val I_NONE = -1
        const val I_BACKSPACE = 0
        const val I_SPACE = 1
        const val I_CHECK = 2
        const val I_SPEAKER = 3
        const val I_CLOSE = 4
        const val I_COPY = 5
        const val I_BACK = 6
        const val I_BUBBLE = 7

        const val SMOOTHING = 0.35f         // lissage exponentiel par pas de ~33 ms
        const val REPEAT_LOCK_MS = 1200L    // délai avant de pouvoir répéter la même tuile
        const val FLASH_MS = 280L
        const val MAX_TEXT_LINES = 3

        const val HINT = "Bouge la tête pour viser, reste 2 s ou ferme les yeux longtemps pour appuyer."
        const val PLACEHOLDER = "Ton message"

        val LETTER_GROUPS: Array<Array<String>> = arrayOf(
            arrayOf("A", "B", "C", "D", "E"),
            arrayOf("F", "G", "H", "I", "J"),
            arrayOf("K", "L", "M", "N", "O"),
            arrayOf("P", "Q", "R", "S", "T"),
            arrayOf("U", "V", "W", "X", "Y"),
            arrayOf("Z", "É", "È", "À", "Ç"),
        )
        val LETTER_GROUP_LABELS = arrayOf("ABCDE", "FGHIJ", "KLMNO", "PQRST", "UVWXY", "Z É È À Ç")

        val NUMBER_GROUPS: Array<Array<String>> = arrayOf(
            arrayOf("0", "1", "2", "3", "4"),
            arrayOf("5", "6", "7", "8", "9"),
            arrayOf(".", ",", "?", "!", "'"),
            arrayOf("@", "-", ":", "/", "("),
            arrayOf("ê", "â", "î", "ô", "û"),
            arrayOf("ù", "ë", "ï", ")", "%"),
        )
        val NUMBER_GROUP_LABELS = arrayOf("0 1 2 3 4", "5 6 7 8 9", ". , ? ! '", "@ - : / (", "ê â î ô û", "ù ë ï ) %")

        val PHRASES = arrayOf(
            "Oui", "Non", "D'accord", "Merci",
            "J'arrive", "Rappelle-moi", "Je ne peux pas parler", "J'ai besoin d'aide",
        )

        /** Mots proposés quand on commence une phrase. */
        val STARTERS = arrayOf("je", "tu", "on")
        /** Mots proposés après un espace en milieu de phrase (si rien d'appris). */
        val MID_STARTERS = arrayOf("de", "et", "la")

        /** Les 6 emplacements des groupes (lignes 1-2, colonnes 0-2). */
        val GROUP_SLOTS = intArrayOf(4, 5, 6, 8, 9, 10)
        /** Les 8 emplacements de la page Phrases (lignes 1-2). */
        val PHRASE_SLOTS = intArrayOf(4, 5, 6, 7, 8, 9, 10, 11)

        val COMBINING: Pattern = Pattern.compile("\\p{M}+")
        val WORD_SPLIT: Regex = Regex("[^\\p{L}'\\-]+")

        /** Minuscule sans accents, pour la comparaison de préfixes. */
        fun norm(s: String): String =
            COMBINING.matcher(Normalizer.normalize(s.lowercase(Locale.FRENCH), Normalizer.Form.NFD)).replaceAll("")
    }

    // ---------------------------------------------------------------- état du clavier (thread UI)

    private val sb = StringBuilder()
    @Volatile private var textSnapshot: String = ""

    private var numbersMode = false
    private var openGroup = -1          // -1 : vue des groupes ; sinon index du groupe ouvert
    private var phrasesOpen = false

    // Modèle des 16 tuiles (reconstruit à chaque changement d'état, jamais dans onDraw)
    private val tileKind = IntArray(SLOTS)
    private val tileLabel = arrayOfNulls<String>(SLOTS)
    private val tileValue = arrayOfNulls<String>(SLOTS)   // caractère, groupe, mot, phrase…
    private val tileIcon = IntArray(SLOTS) { I_NONE }
    private val tileLayout = arrayOfNulls<StaticLayout>(SLOTS)
    private val tilePaints = Array(SLOTS) { TextPaint(Paint.ANTI_ALIAS_FLAG) }

    // Suggestions courantes
    private val suggestions = arrayOfNulls<String>(3)
    private var suggestReplaceLen = 0   // nb de caractères du mot partiel à remplacer

    // ---------------------------------------------------------------- pointeur (écrit depuis n'importe quel thread)

    @Volatile private var rawX = 0.5f
    @Volatile private var rawY = 0.5f
    @Volatile private var hasPointer = false

    // Lissé / survol (thread UI uniquement)
    private var smoothX = 0.5f
    private var smoothY = 0.5f
    private var smoothInit = false
    private var lastTick = 0L
    private var hoverIndex = -1
    private var hoverStart = 0L          // peut être dans le futur (verrou anti-répétition)
    private var dwellProgress = 0f
    private var flashIndex = -1
    private var flashStart = 0L

    // ---------------------------------------------------------------- dictionnaire (chargé en arrière-plan)

    @Volatile private var dictWords: Array<String>? = null
    @Volatile private var dictNorm: Array<String>? = null
    private val learned = ConcurrentHashMap<String, Int>()
    private val prefs = context.applicationContext.getSharedPreferences("eye_words", Context.MODE_PRIVATE)
    private var loadStarted = false

    // ---------------------------------------------------------------- dessin : objets pré-créés

    private val dp = context.resources.displayMetrics.density
    private fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

    private val typeface: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    private val cBg = Color.argb(235, 14, 17, 51)            // #0E1133 à ~92 %
    private val cGlass = Color.argb(40, 255, 255, 255)
    private val cGlassHover = Color.argb(78, 255, 255, 255)
    private val cGlassDisabled = Color.argb(16, 255, 255, 255)
    private val cBorder = Color.argb(90, 120, 140, 255)
    private val cIndigo = Color.rgb(0x5B, 0x5B, 0xF7)
    private val cCyan = Color.rgb(0x22, 0xD3, 0xEE)
    private val cIndigoTint = Color.argb(60, 0x5B, 0x5B, 0xF7)

    private val bgPaint = Paint().apply { color = cBg }
    private val tileFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tileStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG)   // dégradé indigo -> cyan (Valider)
    private val flashPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cCyan }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 1.9f                                    // en unités de la grille 24 x 24
        color = Color.WHITE
    }
    private val iconLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = this@EyeKeyboardView.typeface
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
    }
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = this@EyeKeyboardView.typeface
        color = Color.WHITE
    }
    private val placeholderPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = this@EyeKeyboardView.typeface
        color = Color.argb(90, 255, 255, 255)
    }
    private val hintPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = this@EyeKeyboardView.typeface
        color = Color.argb(150, 200, 210, 255)
    }
    private val caretPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cCyan }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = cCyan
    }
    private val ringTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.argb(60, 0x22, 0xD3, 0xEE)
    }

    // Géométrie (calculée dans onSizeChanged)
    private val textArea = RectF()
    private val gridArea = RectF()
    private val tileRects = Array(SLOTS) { RectF() }
    private val tmpRect = RectF()
    private var corner = 18f * dp
    private var hintY = 0f
    private var hintText: CharSequence = HINT
    private var textLayout: StaticLayout? = null
    private var placeholderLayout: StaticLayout? = null
    private var glowRadius = 34f * dp
    private var ringRadius = 22f * dp

    // Icônes sur une grille 24 x 24
    private val icons: Array<Path> = Array(8) { Path() }.also { p ->
        p[I_BACKSPACE].apply {
            moveTo(8f, 5f); lineTo(21f, 5f); lineTo(21f, 19f); lineTo(8f, 19f); lineTo(2.5f, 12f); close()
            moveTo(11.5f, 9f); lineTo(17.5f, 15f); moveTo(17.5f, 9f); lineTo(11.5f, 15f)
        }
        p[I_SPACE].apply { moveTo(3f, 10f); lineTo(3f, 16f); lineTo(21f, 16f); lineTo(21f, 10f) }
        p[I_CHECK].apply { moveTo(4f, 12.5f); lineTo(9.5f, 18f); lineTo(20f, 6.5f) }
        p[I_SPEAKER].apply {
            moveTo(3f, 9f); lineTo(7f, 9f); lineTo(12f, 4.5f); lineTo(12f, 19.5f); lineTo(7f, 15f); lineTo(3f, 15f); close()
            addArc(RectF(10f, 8f, 18f, 16f), -55f, 110f)
            addArc(RectF(9f, 4f, 22f, 20f), -55f, 110f)
        }
        p[I_CLOSE].apply { moveTo(6f, 6f); lineTo(18f, 18f); moveTo(18f, 6f); lineTo(6f, 18f) }
        p[I_COPY].apply {
            addRoundRect(RectF(9f, 9f, 20f, 20f), 2.5f, 2.5f, Path.Direction.CW)
            moveTo(5f, 15f); lineTo(4f, 15f); lineTo(4f, 4f); lineTo(15f, 4f); lineTo(15f, 5f)
        }
        p[I_BACK].apply { moveTo(10f, 6f); lineTo(4f, 12f); lineTo(10f, 18f); moveTo(4.5f, 12f); lineTo(20f, 12f) }
        p[I_BUBBLE].apply {
            moveTo(6f, 4f); lineTo(18f, 4f)
            quadTo(21f, 4f, 21f, 7f); lineTo(21f, 13f); quadTo(21f, 16f, 18f, 16f)
            lineTo(11f, 16f); lineTo(6.5f, 20f); lineTo(7f, 16f); lineTo(6f, 16f)
            quadTo(3f, 16f, 3f, 13f); lineTo(3f, 7f); quadTo(3f, 4f, 6f, 4f); close()
        }
    }

    init {
        isClickable = true
        isFocusable = true
        contentDescription = "Clavier mains libres"
        for (p in tilePaints) {
            p.typeface = typeface
            p.color = Color.WHITE
        }
        startDictionaryLoad()
        rebuild()
    }

    // ================================================================= API publique

    /** Position du pointeur (0..1 sur la zone de la grille). Appelable depuis n'importe quel thread. */
    fun setPointer(nx: Float, ny: Float) {
        rawX = nx.coerceIn(0f, 1f)
        rawY = ny.coerceIn(0f, 1f)
        hasPointer = true
        postInvalidateOnAnimation()
    }

    /** Plus de visage détecté : on cache le curseur et on remet le maintien à zéro. */
    fun pointerLost() {
        hasPointer = false
        postInvalidateOnAnimation()
    }

    /** Appuie tout de suite sur la tuile sous le curseur (clignement long). */
    fun select() = onUi {
        if (!hasPointer) return@onUi
        val idx = if (hoverIndex >= 0) hoverIndex else slotAtNormalized(smoothX, smoothY)
        if (idx >= 0 && tileKind[idx] != K_NONE) pressWithFeedback(idx, SystemClock.uptimeMillis())
    }

    /** Efface le texte et revient à la vue de départ. */
    fun clear() = onUi {
        sb.setLength(0)
        openGroup = -1
        phrasesOpen = false
        numbersMode = false
        rebuild()
    }

    // ================================================================= logique des touches

    private fun onUi(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else post(block)
    }

    /** Appui avec retour visuel + verrou anti-répétition. */
    private fun pressWithFeedback(idx: Int, now: Long) {
        flashIndex = idx
        flashStart = now
        // Il faut quitter la tuile, ou attendre REPEAT_LOCK_MS, avant que le maintien ne recommence.
        hoverStart = now + REPEAT_LOCK_MS
        dwellProgress = 0f
        listener?.onKeyPressed()
        press(idx)
        invalidate()
    }

    private fun press(idx: Int) {
        val value = tileValue[idx]
        when (tileKind[idx]) {
            K_SUGGEST -> if (value != null) applySuggestion(value)
            K_BACKSPACE -> if (sb.isNotEmpty()) sb.setLength(sb.length - 1)
            K_GROUP -> openGroup = value?.toIntOrNull() ?: -1
            K_CHAR -> {
                if (value != null) typeChar(value)
                openGroup = -1
            }
            K_BACK -> openGroup = -1
            K_SPACE -> if (sb.isNotEmpty() && sb[sb.length - 1] != ' ') sb.append(' ')
            K_VALIDATE -> commit(Action.TYPE_IN_APP)
            K_MODE -> {
                numbersMode = !numbersMode
                openGroup = -1
            }
            K_PHRASES -> {
                phrasesOpen = !phrasesOpen
                openGroup = -1
            }
            K_SPEAK -> commit(Action.SPEAK)
            K_COPY -> commit(Action.COPY)
            K_CLOSE -> {
                post { listener?.onClose() }
                return
            }
            K_PHRASE -> {
                if (value != null) {
                    if (sb.isNotEmpty() && sb[sb.length - 1] != ' ') sb.append(' ')
                    sb.append(value).append(' ')
                }
                phrasesOpen = false
            }
            else -> return
        }
        rebuild()
    }

    private fun commit(action: Action) {
        val t = sb.toString().trim()
        if (t.isEmpty()) return
        learnWords(t)
        // Rappel posté : l'appelant peut fermer / modifier la vue sans souci de réentrance.
        post { listener?.onCommit(t, action) }
    }

    /** Majuscule automatique : début du texte, ou après ". ", "? ", "! ". */
    private fun shouldCapitalize(): Boolean {
        if (sb.isEmpty()) return true
        var i = sb.length - 1
        if (sb[i] != ' ') return false
        while (i >= 0 && sb[i] == ' ') i--
        if (i < 0) return true
        val c = sb[i]
        return c == '.' || c == '?' || c == '!'
    }

    private fun typeChar(ch: String) {
        val c = if (ch.length == 1 && ch[0].isLetter()) {
            if (shouldCapitalize()) ch.uppercase(Locale.FRENCH) else ch.lowercase(Locale.FRENCH)
        } else ch
        sb.append(c)
    }

    // ================================================================= suggestions

    /** Longueur du mot partiel en fin de texte (lettres, apostrophe, tiret). */
    private fun partialLength(): Int {
        var i = sb.length
        while (i > 0) {
            val c = sb[i - 1]
            if (c.isLetter() || c == '\'' || c == '-') i-- else break
        }
        return sb.length - i
    }

    private fun computeSuggestions() {
        suggestions.fill(null)
        val fullLen = partialLength()
        val capital: Boolean
        if (fullLen == 0) {
            suggestReplaceLen = 0
            capital = shouldCapitalize()
            if (capital) {
                fillFrom(STARTERS)
            } else {
                // En milieu de phrase : mots appris les plus utilisés, sinon mots courants.
                var n = 0
                for (w in topLearned(null, 3)) suggestions[n++] = w
                for (w in MID_STARTERS) {
                    if (n >= 3) break
                    if (!suggestions.contains(w)) suggestions[n++] = w
                }
            }
        } else {
            val partial = sb.substring(sb.length - fullLen)
            capital = partial[0].isUpperCase()
            suggestReplaceLen = fullLen
            if (!findMatches(partial)) {
                // Ex. "j'arr" : on réessaie avec la partie après l'apostrophe.
                val apos = partial.lastIndexOf('\'')
                if (apos >= 0 && apos < partial.length - 1) {
                    val sub = partial.substring(apos + 1)
                    if (findMatches(sub)) suggestReplaceLen = sub.length
                }
            }
        }
        if (capital) {
            for (i in suggestions.indices) {
                val s = suggestions[i] ?: continue
                suggestions[i] = s.replaceFirstChar { it.titlecase(Locale.FRENCH) }
            }
        }
    }

    private fun fillFrom(words: Array<String>) {
        for (i in 0 until min(3, words.size)) suggestions[i] = words[i]
    }

    /** Remplit [suggestions] avec les mots commençant par [partial] ; true si au moins un trouvé. */
    private fun findMatches(partial: String): Boolean {
        val p = norm(partial)
        if (p.isEmpty()) return false
        var n = 0
        // 1) mots appris, classés par usage
        for (w in topLearned(p, 3)) {
            if (norm(w) == p) continue
            suggestions[n++] = w
            if (n >= 3) return true
        }
        // 2) dictionnaire, par fréquence
        val words = dictWords
        val keys = dictNorm
        if (words != null && keys != null) {
            for (i in keys.indices) {
                val k = keys[i]
                if (k.length > p.length && k.startsWith(p)) {
                    val w = words[i]
                    if (!containsSuggestion(w, n)) {
                        suggestions[n++] = w
                        if (n >= 3) break
                    }
                }
            }
        }
        return n > 0
    }

    private fun containsSuggestion(w: String, n: Int): Boolean {
        for (i in 0 until n) if (suggestions[i] == w) return true
        return false
    }

    /** Mots appris (préfixe normalisé optionnel), du plus utilisé au moins utilisé. */
    private fun topLearned(prefixNorm: String?, limit: Int): List<String> {
        if (learned.isEmpty()) return emptyList()
        return learned.entries
            .asSequence()
            .filter { prefixNorm == null || norm(it.key).startsWith(prefixNorm) }
            .sortedByDescending { it.value }
            .take(limit)
            .map { it.key }
            .toList()
    }

    private fun applySuggestion(word: String) {
        val n = min(suggestReplaceLen, sb.length)
        sb.setLength(sb.length - n)
        sb.append(word).append(' ')
    }

    /** Mémorise les mots envoyés (SharedPreferences "eye_words" : mot -> nombre). */
    private fun learnWords(t: String) {
        val editor = prefs.edit()
        for (raw in t.split(WORD_SPLIT)) {
            val w = raw.trim('\'', '-').lowercase(Locale.FRENCH)
            if (w.length < 2) continue
            val c = (learned[w] ?: 0) + 1
            learned[w] = c
            editor.putInt(w, c)
        }
        editor.apply()
    }

    private fun startDictionaryLoad() {
        if (loadStarted) return
        loadStarted = true
        Thread({
            try {
                for ((k, v) in prefs.all) if (v is Int) learned.merge(k, v) { a, b -> max(a, b) }
            } catch (_: Exception) { }
            try {
                val seen = HashSet<String>()
                val list = ArrayList<String>(2000)
                context.assets.open("mots-fr.txt").bufferedReader(Charsets.UTF_8).useLines { lines ->
                    for (line in lines) {
                        val w = line.trim().lowercase(Locale.FRENCH)
                        if (w.isNotEmpty() && seen.add(w)) list.add(w)
                    }
                }
                val words = list.toTypedArray()
                val keys = Array(words.size) { norm(words[it]) }
                dictNorm = keys
                dictWords = words
            } catch (_: Exception) { }
            post { rebuild() }
        }, "eye-keyboard-dict").apply { isDaemon = true }.start()
    }

    // ================================================================= modèle des tuiles

    private fun setTile(slot: Int, kind: Int, label: String?, value: String? = null, icon: Int = I_NONE) {
        tileKind[slot] = kind
        tileLabel[slot] = label
        tileValue[slot] = value
        tileIcon[slot] = icon
    }

    /** Recalcule tuiles, suggestions et mise en page du texte après un changement d'état. */
    private fun rebuild() {
        textSnapshot = sb.toString()
        computeSuggestions()

        // Ligne 0 : suggestions + Effacer
        for (i in 0 until 3) {
            val s = suggestions[i]
            if (s != null) setTile(i, K_SUGGEST, s, s) else setTile(i, K_NONE, null)
        }
        if (sb.isNotEmpty()) setTile(3, K_BACKSPACE, "Effacer", icon = I_BACKSPACE)
        else setTile(3, K_NONE, "Effacer", icon = I_BACKSPACE)

        if (phrasesOpen) {
            for (i in PHRASE_SLOTS.indices) setTile(PHRASE_SLOTS[i], K_PHRASE, PHRASES[i], PHRASES[i])
            // Ligne 3 en page Phrases : Copier remplace 123/ABC, Retour remplace Phrases.
            setTile(12, if (sb.isNotEmpty()) K_COPY else K_NONE, "Copier", icon = I_COPY)
            setTile(13, K_PHRASES, "Retour", icon = I_BACK)
        } else {
            val groups = if (numbersMode) NUMBER_GROUPS else LETTER_GROUPS
            val labels = if (numbersMode) NUMBER_GROUP_LABELS else LETTER_GROUP_LABELS
            if (openGroup in groups.indices) {
                val chars = groups[openGroup]
                val cap = shouldCapitalize()
                for (i in GROUP_SLOTS.indices) {
                    val slot = GROUP_SLOTS[i]
                    when {
                        i < chars.size -> {
                            val c = chars[i]
                            // On affiche le caractère tel qu'il sera tapé (majuscule auto ou non).
                            val shown = if (c[0].isLetter()) {
                                if (cap) c.uppercase(Locale.FRENCH) else c.lowercase(Locale.FRENCH)
                            } else c
                            setTile(slot, K_CHAR, shown, c)
                        }
                        i == chars.size -> setTile(slot, K_BACK, "Retour", icon = I_BACK)
                        else -> setTile(slot, K_NONE, null)
                    }
                }
            } else {
                for (i in GROUP_SLOTS.indices) setTile(GROUP_SLOTS[i], K_GROUP, labels[i], i.toString())
            }
            setTile(7, K_SPACE, "Espace", icon = I_SPACE)
            setTile(11, if (sb.isNotBlank()) K_VALIDATE else K_NONE, "Valider", icon = I_CHECK)
            setTile(12, K_MODE, if (numbersMode) "ABC" else "123")
            setTile(13, K_PHRASES, "Phrases", icon = I_BUBBLE)
        }
        setTile(14, if (sb.isNotBlank()) K_SPEAK else K_NONE, "Lire", icon = I_SPEAKER)
        setTile(15, K_CLOSE, "Fermer", icon = I_CLOSE)

        layoutTileTexts()
        layoutTypedText()
        invalidate()
    }

    /** Prépare le texte de chaque tuile (taille ajustée pour tenir dans la tuile). */
    private fun layoutTileTexts() {
        if (width == 0) return
        for (i in 0 until SLOTS) {
            val r = tileRects[i]
            val label = tileLabel[i]
            if (label == null || tileIcon[i] != I_NONE) {
                tileLayout[i] = null
                continue
            }
            val pad = 10f * dp
            val availW = max(1f, r.width() - 2 * pad)
            val availH = max(1f, r.height() - 2 * pad)
            val single = label.length <= 2
            var size = when {
                single -> min(r.height() * 0.5f, sp(56f))
                tileKind[i] == K_GROUP || tileKind[i] == K_MODE -> sp(28f)
                else -> sp(22f)
            }
            val minSize = sp(11f)
            val tp = tilePaints[i]
            var lay: StaticLayout? = null
            while (true) {
                tp.textSize = size
                val built = StaticLayout.Builder.obtain(label, 0, label.length, tp, availW.toInt())
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setIncludePad(false)
                    .build()
                lay = built
                if (size <= minSize) break
                // On réduit si le texte déborde en hauteur ou si un mot est coupé.
                var widest = 0f
                for (word in label.split(' ')) widest = max(widest, tp.measureText(word))
                if (built.height <= availH && widest <= availW && built.lineCount <= 3) break
                size *= 0.9f
            }
            tileLayout[i] = lay
        }
    }

    private fun layoutTypedText() {
        if (width == 0) return
        val w = max(1, textArea.width().toInt())
        textLayout = StaticLayout.Builder.obtain(textSnapshot, 0, textSnapshot.length, textPaint, w)
            .setIncludePad(false)
            .build()
    }

    // ================================================================= géométrie

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val margin = 14f * dp
        val gap = 10f * dp
        corner = 18f * dp

        // Zone de texte : ~22 % de la hauteur (texte + ligne d'aide)
        val topH = h * 0.22f
        val hintSize = min(sp(14f), max(sp(10f), topH * 0.1f))
        hintPaint.textSize = hintSize
        val hintW = w - 2 * margin
        // Réduit l'aide jusqu'à tenir sur une ligne, puis coupe avec "..." si besoin.
        while (hintPaint.measureText(HINT) > hintW && hintPaint.textSize > sp(10f)) {
            hintPaint.textSize = hintPaint.textSize * 0.94f
        }
        hintText = TextUtils.ellipsize(HINT, hintPaint, hintW, TextUtils.TruncateAt.END)
        hintY = topH - margin * 0.4f
        val hintTop = hintY - hintPaint.textSize * 1.25f

        textArea.set(margin + 4f * dp, margin, w - margin - 4f * dp, hintTop - 4f * dp)
        val lineH = textArea.height() / MAX_TEXT_LINES
        textPaint.textSize = min(sp(30f), max(sp(14f), lineH * 0.78f))
        placeholderPaint.textSize = textPaint.textSize
        placeholderLayout = StaticLayout.Builder.obtain(PLACEHOLDER, 0, PLACEHOLDER.length, placeholderPaint,
            max(1, textArea.width().toInt())).setIncludePad(false).build()

        // Grille 4 x 4
        gridArea.set(margin, topH + margin * 0.5f, w - margin, h - margin)
        val cellW = (gridArea.width() - gap * (COLS - 1)) / COLS
        val cellH = (gridArea.height() - gap * (ROWS - 1)) / ROWS
        for (r in 0 until ROWS) for (c in 0 until COLS) {
            val left = gridArea.left + c * (cellW + gap)
            val top = gridArea.top + r * (cellH + gap)
            tileRects[r * COLS + c].set(left, top, left + cellW, top + cellH)
        }

        // Dégradé d'accent pour Valider (position fixe : ligne 2, colonne 3)
        val v = tileRects[11]
        accentPaint.shader = LinearGradient(v.left, v.top, v.right, v.bottom, cIndigo, cCyan, Shader.TileMode.CLAMP)

        tileStroke.strokeWidth = 1f * dp
        iconLabelPaint.textSize = min(sp(18f), cellH * 0.16f)
        glowRadius = min(cellW, cellH) * 0.32f
        ringRadius = glowRadius * 0.62f
        ringPaint.strokeWidth = 3.5f * dp
        ringTrackPaint.strokeWidth = 3.5f * dp
        glowPaint.shader = RadialGradient(
            0f, 0f, glowRadius,
            intArrayOf(Color.argb(170, 0x22, 0xD3, 0xEE), Color.argb(60, 0x22, 0xD3, 0xEE), Color.argb(0, 0x22, 0xD3, 0xEE)),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP,
        )

        layoutTileTexts()
        layoutTypedText()
    }

    /** Index de la cellule pour une position normalisée sur la grille (pas de zone morte). */
    private fun slotAtNormalized(nx: Float, ny: Float): Int {
        if (gridArea.isEmpty) return -1
        val c = (nx * COLS).toInt().coerceIn(0, COLS - 1)
        val r = (ny * ROWS).toInt().coerceIn(0, ROWS - 1)
        return r * COLS + c
    }

    private fun slotAtPixel(x: Float, y: Float): Int {
        for (i in 0 until SLOTS) if (tileRects[i].contains(x, y)) return i
        return -1
    }

    // ================================================================= animation / maintien

    /** Met à jour le lissage, le survol et le maintien. Appelé au début de onDraw. */
    private fun tick(now: Long) {
        val dt = if (lastTick == 0L) 16L else (now - lastTick).coerceIn(1L, 200L)
        lastTick = now

        if (!hasPointer) {
            smoothInit = false
            hoverIndex = -1
            dwellProgress = 0f
            return
        }
        val tx = rawX
        val ty = rawY
        if (!smoothInit) {
            smoothX = tx; smoothY = ty; smoothInit = true
        } else {
            // Lissage indépendant de la fréquence d'images : 0.35 par pas de ~33 ms.
            val a = 1f - (1f - SMOOTHING).pow(dt / 33f)
            smoothX += (tx - smoothX) * a
            smoothY += (ty - smoothY) * a
        }

        val idx = slotAtNormalized(smoothX, smoothY)
        if (idx != hoverIndex) {
            hoverIndex = idx
            hoverStart = now            // quitter la tuile lève aussi le verrou anti-répétition
        }
        if (idx < 0 || tileKind[idx] == K_NONE) {
            dwellProgress = 0f
            return
        }
        dwellProgress = ((now - hoverStart).toFloat() / max(1L, dwellMs)).coerceIn(0f, 1f)
        if (dwellProgress >= 1f) {
            // Posté pour ne pas modifier l'état ni appeler le listener pendant le dessin.
            hoverStart = now + REPEAT_LOCK_MS
            dwellProgress = 0f
            val target = idx
            post { if (tileKind[target] != K_NONE) pressWithFeedback(target, SystemClock.uptimeMillis()) }
        }
    }

    // ================================================================= dessin

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        tick(now)

        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        drawTypedText(canvas, now)
        canvas.drawText(hintText, 0, hintText.length, textArea.left, hintY, hintPaint)

        for (i in 0 until SLOTS) drawTile(canvas, i, now)

        if (hasPointer && smoothInit) drawCursor(canvas)

        // Animation : chaque image si curseur ou flash actifs, sinon clignotement du curseur texte.
        if (hasPointer || (flashIndex >= 0 && now - flashStart < FLASH_MS)) {
            postInvalidateOnAnimation()
        } else {
            postInvalidateDelayed(500)
        }
    }

    private fun drawTypedText(canvas: Canvas, now: Long) {
        val caretOn = (now / 530) % 2 == 0L
        val caretW = 2.5f * dp
        val empty = textSnapshot.isEmpty()
        val lay = (if (empty) placeholderLayout else textLayout) ?: return

        canvas.save()
        canvas.clipRect(textArea.left - caretW * 2, textArea.top, textArea.right + caretW * 2, textArea.bottom)
        // On montre toujours la fin du texte (3 dernières lignes au maximum).
        val first = max(0, lay.lineCount - MAX_TEXT_LINES)
        canvas.translate(textArea.left, textArea.top - lay.getLineTop(first))
        lay.draw(canvas)
        if (caretOn) {
            val off = if (empty) 0 else textSnapshot.length
            val line = lay.getLineForOffset(off)
            val x = if (empty) 0f else lay.getPrimaryHorizontal(off)
            tmpRect.set(x + 1f * dp, lay.getLineTop(line) + 3f * dp, x + 1f * dp + caretW, lay.getLineBottom(line) - 2f * dp)
            canvas.drawRoundRect(tmpRect, caretW, caretW, caretPaint)
        }
        canvas.restore()
    }

    private fun drawTile(canvas: Canvas, i: Int, now: Long) {
        val r = tileRects[i]
        val kind = tileKind[i]
        val label = tileLabel[i]
        if (kind == K_NONE && label == null) {
            // Emplacement vide : simple contour discret.
            tileFill.color = cGlassDisabled
            canvas.drawRoundRect(r, corner, corner, tileFill)
            return
        }
        val disabled = kind == K_NONE
        val hovered = i == hoverIndex && hasPointer && !disabled

        // Fond
        if (kind == K_VALIDATE) {
            accentPaint.alpha = if (hovered) 255 else 200
            canvas.drawRoundRect(r, corner, corner, accentPaint)
        } else {
            tileFill.color = when {
                disabled -> cGlassDisabled
                hovered -> cGlassHover
                else -> cGlass
            }
            canvas.drawRoundRect(r, corner, corner, tileFill)
            if (!disabled && (kind == K_SUGGEST || kind == K_SPEAK)) {
                tileFill.color = cIndigoTint
                canvas.drawRoundRect(r, corner, corner, tileFill)
            }
        }

        // Bordure
        if (hovered) {
            tileStroke.color = cCyan
            tileStroke.strokeWidth = 2f * dp
        } else {
            tileStroke.color = if (disabled) Color.argb(40, 120, 140, 255) else cBorder
            tileStroke.strokeWidth = 1f * dp
        }
        canvas.drawRoundRect(r, corner, corner, tileStroke)

        // Contenu
        val alpha = if (disabled) 90 else 255
        val icon = tileIcon[i]
        if (icon != I_NONE) {
            val s = min(r.width(), r.height()) * 0.34f
            val cx = r.centerX()
            val cy = r.top + r.height() * 0.42f
            canvas.save()
            canvas.translate(cx - s / 2f, cy - s / 2f)
            canvas.scale(s / 24f, s / 24f)
            iconPaint.alpha = alpha
            canvas.drawPath(icons[icon], iconPaint)
            canvas.restore()
            if (label != null) {
                iconLabelPaint.alpha = alpha
                canvas.drawText(label, cx, r.top + r.height() * 0.8f, iconLabelPaint)
            }
        } else {
            val lay = tileLayout[i]
            if (lay != null) {
                tilePaints[i].alpha = alpha
                canvas.save()
                canvas.translate(r.left + (r.width() - lay.width) / 2f, r.centerY() - lay.height / 2f)
                lay.draw(canvas)
                canvas.restore()
            }
        }

        // Barre de progression du maintien en bas de la tuile survolée
        if (hovered && dwellProgress > 0f) {
            val pad = corner * 0.6f
            val bh = 4f * dp
            val bottom = r.bottom - 7f * dp
            tmpRect.set(r.left + pad, bottom - bh, r.left + pad + (r.width() - 2 * pad) * dwellProgress, bottom)
            canvas.drawRoundRect(tmpRect, bh, bh, barPaint)
        }

        // Flash après appui
        if (i == flashIndex) {
            val t = now - flashStart
            if (t < FLASH_MS) {
                flashPaint.color = cCyan
                flashPaint.alpha = (110 * (1f - t.toFloat() / FLASH_MS)).toInt()
                canvas.drawRoundRect(r, corner, corner, flashPaint)
            } else {
                flashIndex = -1
            }
        }
    }

    private fun drawCursor(canvas: Canvas) {
        val x = gridArea.left + smoothX * gridArea.width()
        val y = gridArea.top + smoothY * gridArea.height()
        canvas.save()
        canvas.translate(x, y)
        canvas.drawCircle(0f, 0f, glowRadius, glowPaint)
        if (dwellProgress > 0f) {
            tmpRect.set(-ringRadius, -ringRadius, ringRadius, ringRadius)
            canvas.drawOval(tmpRect, ringTrackPaint)
            canvas.drawArc(tmpRect, -90f, 360f * dwellProgress, false, ringPaint)
        }
        dotPaint.color = cCyan
        canvas.drawCircle(0f, 0f, 7f * dp, dotPaint)
        dotPaint.color = Color.WHITE
        canvas.drawCircle(0f, 0f, 3.5f * dp, dotPaint)
        canvas.restore()
    }

    // ================================================================= toucher (tests à la main)

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> return true
            MotionEvent.ACTION_UP -> {
                val idx = slotAtPixel(event.x, event.y)
                if (idx >= 0 && tileKind[idx] != K_NONE) {
                    performClick()
                    pressWithFeedback(idx, SystemClock.uptimeMillis())
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()
}
