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
 * - Le pointeur est piloté par la tête via [setPointer] : filtre One Euro (stable à l'arrêt, réactif
 *   quand on bouge franchement), puis aimantation vers la touche la plus proche avec hystérésis
 *   (le pointeur ne saute pas d'une touche à l'autre à la frontière).
 * - Une touche est pressée quand le curseur y reste [dwellMs] (1,2 s par défaut, réglable),
 *   ou immédiatement via [select] (clignement appuyé si [blinkToValidate], ou clignement long).
 * - À l'ouverture, [setCalibrating] affiche « Regarde le centre » pendant que l'appelant mesure la position
 *   de repos de la tête.
 * - Le toucher classique fonctionne aussi (ACTION_UP sur une tuile), pour tester à la main.
 *
 * Grille 4 x 4 :
 *   ligne 0 : 3 suggestions de mots | Effacer (une lettre)
 *   lignes 1-2, colonnes 0-2 : 6 groupes de caractères (ou les caractères du groupe choisi)
 *   lignes 1-2, colonne 3 : Espace / Envoyer à Daniel (commande, ou écrit dans le champ ouvert : l'appelant décide)
 *   ligne 3 : 123|ABC | Phrases | Contacts | Outils
 *
 * Page "Phrases" : les 8 tuiles des lignes 1-2 deviennent 8 phrases rapides (ligne 3 : Copier | Retour | Lire | Outils).
 * Page "Contacts" : favoris et contacts les plus joints, filtrés par les lettres tapées ; un contact -> son numéro
 * (mobile d'abord) -> « Appeler Maman ? » Oui / Non / Message.
 * Page "Outils" : Copier, Écrire dans l'appli, Annuler, Effacer le mot, Tout effacer, Recentrer, durée du maintien,
 * clignement pour valider (ligne 3 : Fermer | Phrases | Lire | Retour).
 *
 * Valider / Lire / Copier / Envoyer ne vident pas le texte : c'est à l'appelant d'appeler [clear]
 * s'il le souhaite. Les mots du texte envoyé (et les enchaînements de mots) sont mémorisés pour les suggestions.
 */
class EyeKeyboardView(context: Context) : View(context) {

    enum class Action { TYPE_IN_APP, SPEAK, COPY, SEND_TO_DANIEL }

    interface Listener {
        fun onCommit(text: String, action: Action)
        fun onClose()
        fun onKeyPressed() {}          // pour un petit retour haptique
        fun onRecenter() {}            // « Recentrer » : l'appelant refait la mesure du centre
        fun onCall(name: String, number: String) {}     // « Appeler Maman ? » -> Oui
        fun onSms(name: String, number: String) {}      // ouvre l'écriture d'un SMS vers ce numéro
        fun onNeedContactsPermission() {}               // accès aux contacts refusé : l'appelant le demande
        fun onAnnounce(text: String) {}                 // phrase courte à dire (compte à rebours avant un appel)
    }

    var listener: Listener? = null
    private val settings = context.applicationContext.getSharedPreferences("eye_keyboard", Context.MODE_PRIVATE)

    /** Durée du maintien pour appuyer (réglable dans Outils, mémorisée). */
    var dwellMs: Long = settings.getLong("dwell_ms", DEFAULT_DWELL)
        set(v) {
            field = v.coerceIn(500L, 4000L)
            settings.edit().putLong("dwell_ms", field).apply()
            updateHint()
        }

    /** Un clignement appuyé valide la touche visée, sans attendre (réglable dans Outils, mémorisé). */
    var blinkToValidate: Boolean = settings.getBoolean("blink_validate", true)
        set(v) {
            field = v
            settings.edit().putBoolean("blink_validate", v).apply()
            updateHint()
        }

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
        const val K_TOOLS = 14      // ouvre / ferme la page Outils
        const val K_SEND = 15       // envoie le texte à Daniel comme une commande
        const val K_UNDO = 16
        const val K_DEL_WORD = 17
        const val K_CLEAR_ALL = 18
        const val K_RECENTER = 19
        const val K_DWELL = 20      // change la durée du maintien
        const val K_BLINK_OPT = 21  // active / désactive le clignement pour valider
        const val K_CONTACTS = 22   // ouvre / ferme la page Contacts
        const val K_CONTACT = 23    // un contact (valeur : index dans la liste filtrée)
        const val K_NUMBER = 24     // un des numéros du contact choisi
        const val K_CALL_YES = 25   // « Oui, appeler »
        const val K_CALL_NO = 26    // « Non »
        const val K_SMS = 27        // « Message »
        const val K_MORE = 28       // contacts suivants
        const val K_WRITE_APP = 29  // écrit le texte dans le champ de l'appli précédente
        const val K_PERM = 30       // demande l'accès aux contacts
        const val K_CANCEL_CALL = 31 // annule le compte à rebours avant l'appel
        const val CALL_COUNTDOWN_S = 3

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
        const val I_TOOLS = 8
        const val I_SEND = 9
        const val I_UNDO = 10
        const val I_TARGET = 11
        const val I_PHONE = 12
        const val I_PEOPLE = 13
        const val I_PEN = 14

        /** Emplacements des tuiles de contacts (lignes 0 à 2). */
        val CONTACT_SLOTS = intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11)

        const val SMOOTHING = 0.5f          // interpolation d'affichage par pas de ~33 ms (le filtrage est fait à l'entrée)
        const val REPEAT_LOCK_MS = 1000L    // délai avant de pouvoir répéter la même tuile
        const val DEFAULT_DWELL = 1200L
        val DWELL_CHOICES = longArrayOf(800L, 1200L, 1600L, 2000L, 2500L)
        const val HYSTERESIS = 0.18f        // part d'une case à dépasser avant de changer de touche
        const val SNAP_REACH = 0.35f        // aimantation vers une touche active voisine (en cases)
        const val MAGNET = 0.35f            // le curseur affiché est attiré vers le centre de la touche
        const val UNDO_MAX = 40
        const val FLASH_MS = 280L
        const val MAX_TEXT_LINES = 3

        const val CALIB_TEXT = "Regarde le centre de l'écran et garde la tête immobile"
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

        fun seconds(ms: Long): String = String.format(Locale.FRENCH, "%.1f s", ms / 1000f).replace(",0 s", " s")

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
    private var toolsOpen = false
    private val undoStack = ArrayDeque<String>()

    // Page Contacts
    private var contactsOpen = false
    @Volatile private var allContacts: List<EyeText.Contact>? = null
    private var contactsLoading = false
    private var shownContacts: List<EyeText.Contact> = emptyList()
    private var contactPage = 0
    private var chosenContact: EyeText.Contact? = null
    private var chosenNumber: EyeText.Number? = null
    // « Appelle maman » validé : nom en attente du chargement des contacts, puis compte à rebours avant l'appel
    private var pendingCallName: String? = null
    private var pendingCallText: String? = null
    private var countdownContact: EyeText.Contact? = null
    private var countdownNumber: EyeText.Number? = null
    private var countdownLeft = 0
    private val countdownTick = object : Runnable {
        override fun run() {
            val c = countdownContact ?: return
            val n = countdownNumber ?: return
            countdownLeft--
            if (countdownLeft <= 0) {
                countdownContact = null
                countdownNumber = null
                EyeContacts.recordUse(context, c.id)
                allContacts = allContacts?.map { if (it.id == c.id) it.copy(localUses = it.localUses + 1) else it }
                closeContacts()
                rebuild()
                listener?.onCall(c.name, n.number)
            } else {
                rebuild()
                postDelayed(this, 1000)
            }
        }
    }

    /** Un appel va partir (compte à rebours affiché) : un clignement l'annule. */
    val callPending: Boolean get() = countdownContact != null
    private val tileInfo = BooleanArray(SLOTS)   // tuile d'information : lisible mais pas pressable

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
    @Volatile private var calibrating = false
    private val filterX = OneEuroFilter(minCutoff = 0.8f, beta = 3f)
    private val filterY = OneEuroFilter(minCutoff = 0.8f, beta = 3f)

    // Lissé / survol (thread UI uniquement)
    private var smoothX = 0.5f
    private var smoothY = 0.5f
    private var smoothInit = false
    private var drawX = 0.5f            // position affichée (aimantée vers la touche visée)
    private var drawY = 0.5f
    private var calibStart = 0L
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
    /** Enchaînements appris : "mot suivant" -> nombre, par mot précédent. */
    private val bigrams = ConcurrentHashMap<String, ConcurrentHashMap<String, Int>>()
    private val bigramPrefs = context.applicationContext.getSharedPreferences("eye_bigrams", Context.MODE_PRIVATE)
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
    private var hintFull: String = buildHint()
    private var hintText: CharSequence = hintFull
    private var textLayout: StaticLayout? = null
    private var placeholderLayout: StaticLayout? = null
    private var glowRadius = 34f * dp
    private var ringRadius = 22f * dp

    // Icônes sur une grille 24 x 24
    private val icons: Array<Path> = Array(15) { Path() }.also { p ->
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
        p[I_TOOLS].apply {
            moveTo(4f, 7f); lineTo(20f, 7f); moveTo(4f, 17f); lineTo(20f, 17f)
            addCircle(9f, 7f, 2.5f, Path.Direction.CW); addCircle(15f, 17f, 2.5f, Path.Direction.CW)
        }
        p[I_SEND].apply {
            moveTo(3f, 11f); lineTo(21f, 4f); lineTo(14f, 21f); lineTo(11f, 13f); close()
            moveTo(11f, 13f); lineTo(21f, 4f)
        }
        p[I_UNDO].apply {
            moveTo(8f, 5f); lineTo(4f, 9f); lineTo(8f, 13f)
            moveTo(4.5f, 9f); lineTo(14f, 9f); quadTo(20f, 9f, 20f, 14.5f); quadTo(20f, 20f, 14f, 20f); lineTo(9f, 20f)
        }
        p[I_TARGET].apply {
            addCircle(12f, 12f, 7.5f, Path.Direction.CW); addCircle(12f, 12f, 2f, Path.Direction.CW)
            moveTo(12f, 1.5f); lineTo(12f, 4.5f); moveTo(12f, 19.5f); lineTo(12f, 22.5f)
            moveTo(1.5f, 12f); lineTo(4.5f, 12f); moveTo(19.5f, 12f); lineTo(22.5f, 12f)
        }
        p[I_PHONE].apply {
            moveTo(6f, 3f); lineTo(9.5f, 3.5f); lineTo(11f, 8f); lineTo(8.5f, 10f)
            quadTo(10.5f, 14f, 14f, 15.5f); lineTo(16f, 13f); lineTo(20.5f, 14.5f); lineTo(21f, 18f)
            quadTo(20f, 21f, 17f, 21f); quadTo(4f, 19f, 3f, 7f); quadTo(3f, 4f, 6f, 3f); close()
        }
        p[I_PEOPLE].apply {
            addCircle(9f, 8f, 3.5f, Path.Direction.CW)
            moveTo(2.5f, 20f); quadTo(3f, 13.5f, 9f, 13.5f); quadTo(15f, 13.5f, 15.5f, 20f)
            addCircle(17f, 8.5f, 2.8f, Path.Direction.CW)
            moveTo(16.5f, 13.5f); quadTo(21f, 13.5f, 21.5f, 19f)
        }
        p[I_PEN].apply {
            moveTo(4f, 20f); lineTo(5f, 15.5f); lineTo(16f, 4.5f); lineTo(19.5f, 8f); lineTo(8.5f, 19f); close()
            moveTo(13.5f, 7f); lineTo(17f, 10.5f)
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
    @Synchronized
    fun setPointer(nx: Float, ny: Float) {
        // Filtre One Euro à l'arrivée de chaque mesure (avant tout affichage) : supprime le tremblement
        val t = SystemClock.uptimeMillis()
        rawX = filterX.filter(nx.coerceIn(0f, 1f), t)
        rawY = filterY.filter(ny.coerceIn(0f, 1f), t)
        hasPointer = true
        postInvalidateOnAnimation()
    }

    /** Plus de visage détecté : on cache le curseur et on remet le maintien à zéro. */
    @Synchronized
    fun pointerLost() {
        hasPointer = false
        filterX.reset(); filterY.reset()
        postInvalidateOnAnimation()
    }

    /** Étape « Regarde le centre » : pas de pointeur ni d'appui pendant la mesure. */
    fun setCalibrating(on: Boolean) = onUi {
        calibrating = on
        calibStart = SystemClock.uptimeMillis()
        if (on) pointerLost() else { filterX.reset(); filterY.reset() }
        invalidate()
    }

    val isCalibrating: Boolean get() = calibrating

    /** Appuie tout de suite sur la tuile visée (clignement appuyé ou long). */
    fun select() = onUi {
        if (countdownContact != null) { cancelCountdown(); return@onUi }
        if (!hasPointer || calibrating) return@onUi
        val idx = if (hoverIndex >= 0) hoverIndex else pickTarget(smoothX, smoothY)
        if (idx >= 0 && tileKind[idx] != K_NONE) pressWithFeedback(idx, SystemClock.uptimeMillis())
    }

    /** Efface le texte et revient à la vue de départ. */
    fun clear() = onUi {
        sb.setLength(0)
        undoStack.clear()
        openGroup = -1
        phrasesOpen = false
        toolsOpen = false
        numbersMode = false
        closeContacts()
        rebuild()
    }

    /** Après l'accord d'accès aux contacts : recharge la page Contacts si elle est ouverte. */
    fun refreshContacts() = onUi {
        allContacts = null
        if (contactsOpen) openContacts()
        rebuild()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(countdownTick)
        countdownContact = null
        super.onDetachedFromWindow()
    }

    /** Annule l'appel en attente (clignement, touche, fermeture du clavier) ; la page Contacts reste ouverte. */
    fun cancelPendingCall() = onUi {
        pendingCallName = null
        pendingCallText = null
        if (countdownContact != null) cancelCountdown()
    }

    private fun cancelCountdown() {
        removeCallbacks(countdownTick)
        val had = countdownContact != null
        countdownContact = null
        countdownNumber = null
        if (had) {
            listener?.onAnnounce("Appel annulé.")
            rebuild()
        }
    }

    /**
     * Demande d'appel tapée (« appelle maman ») : un seul contact correspond -> compte à rebours de 3 s puis appel ;
     * plusieurs -> page Contacts filtrée par le nom ; aucun -> la phrase part à Daniel (numéros d'urgence, etc.).
     */
    private fun handleCallCommand(name: String, text: String) {
        openContacts()
        if (!EyeContacts.hasPermission(context)) { rebuild(); return }   // la page propose d'autoriser l'accès
        val all = allContacts
        if (all == null) {
            pendingCallName = name
            pendingCallText = text
            rebuild()
            return
        }
        resolveCall(all, name, text)
    }

    private fun resolveCall(all: List<EyeText.Contact>, name: String, text: String) {
        val one = EyeText.singleCallMatch(all, name)
        when {
            one != null && one.numbers.isNotEmpty() -> {
                countdownContact = one
                countdownNumber = one.numbers[0]     // mobile d'abord (orderNumbers)
                countdownLeft = CALL_COUNTDOWN_S
                removeCallbacks(countdownTick)
                postDelayed(countdownTick, 1000)
                listener?.onAnnounce(EyeText.countdownText(one.name, CALL_COUNTDOWN_S))
            }
            EyeText.filterContacts(all, name).isEmpty() -> {
                closeContacts()
                listener?.onCommit(text, Action.SEND_TO_DANIEL)
            }
        }
        rebuild()
    }

    private fun closeContacts() {
        removeCallbacks(countdownTick)
        countdownContact = null
        countdownNumber = null
        pendingCallName = null
        pendingCallText = null
        contactsOpen = false
        chosenContact = null
        chosenNumber = null
        contactPage = 0
    }

    /** Ouvre la page Contacts (chargement du répertoire en arrière-plan la première fois). */
    private fun openContacts() {
        contactsOpen = true
        phrasesOpen = false
        toolsOpen = false
        openGroup = -1
        contactPage = 0
        chosenContact = null
        chosenNumber = null
        if (!EyeContacts.hasPermission(context)) return
        if (allContacts == null && !contactsLoading) {
            contactsLoading = true
            val app = context.applicationContext
            Thread({
                val list = EyeContacts.load(app)
                post {
                    allContacts = list
                    contactsLoading = false
                    val name = pendingCallName
                    val text = pendingCallText
                    pendingCallName = null
                    pendingCallText = null
                    if (contactsOpen && name != null && text != null) resolveCall(list, name, text) else rebuild()
                }
            }, "eye-keyboard-contacts").apply { isDaemon = true }.start()
        }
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

    private fun pushUndo() {
        val cur = sb.toString()
        if (undoStack.lastOrNull() == cur) return
        undoStack.addLast(cur)
        while (undoStack.size > UNDO_MAX) undoStack.removeFirst()
    }

    /** Efface le dernier mot (et les espaces qui le suivent). */
    private fun deleteWord() {
        var i = sb.length
        while (i > 0 && sb[i - 1] == ' ') i--
        while (i > 0 && sb[i - 1] != ' ') i--
        sb.setLength(i)
    }

    private fun press(idx: Int) {
        val value = tileValue[idx]
        val kind = tileKind[idx]
        // Pendant le compte à rebours, toute touche annule l'appel.
        if (countdownContact != null) {
            cancelCountdown()
            return
        }
        if (kind == K_SUGGEST || kind == K_BACKSPACE || kind == K_CHAR || kind == K_SPACE || kind == K_PHRASE ||
            kind == K_DEL_WORD || kind == K_CLEAR_ALL
        ) pushUndo()
        when (kind) {
            K_SUGGEST -> if (value != null) applySuggestion(value)
            K_BACKSPACE -> if (sb.isNotEmpty()) sb.setLength(sb.length - 1)
            K_GROUP -> openGroup = value?.toIntOrNull() ?: -1
            K_CHAR -> {
                if (value != null) typeChar(value)
                openGroup = -1
            }
            K_BACK -> openGroup = -1
            K_SPACE -> if (sb.isNotEmpty() && sb[sb.length - 1] != ' ') sb.append(' ')
            K_VALIDATE -> commit(Action.SEND_TO_DANIEL)
            K_WRITE_APP -> commit(Action.TYPE_IN_APP)
            K_CONTACTS -> if (contactsOpen) closeContacts() else openContacts()
            K_PERM -> {
                post { listener?.onNeedContactsPermission() }
                allContacts = null
            }
            K_MORE -> contactPage++
            K_CONTACT -> {
                val c = shownContacts.getOrNull(value?.toIntOrNull() ?: -1)
                if (c != null) {
                    chosenContact = c
                    chosenNumber = if (c.numbers.size == 1) c.numbers[0] else null
                }
            }
            K_NUMBER -> chosenNumber = chosenContact?.numbers?.getOrNull(value?.toIntOrNull() ?: -1)
            K_CALL_NO -> {
                if (chosenNumber != null && (chosenContact?.numbers?.size ?: 0) > 1) chosenNumber = null
                else { chosenContact = null; chosenNumber = null }
            }
            K_CALL_YES, K_SMS -> {
                val c = chosenContact
                val n = chosenNumber
                if (c != null && n != null) {
                    EyeContacts.recordUse(context, c.id)
                    allContacts = allContacts?.map { if (it.id == c.id) it.copy(localUses = it.localUses + 1) else it }
                    closeContacts()
                    rebuild()
                    post { if (kind == K_CALL_YES) listener?.onCall(c.name, n.number) else listener?.onSms(c.name, n.number) }
                    return
                }
            }
            K_MODE -> {
                numbersMode = !numbersMode
                openGroup = -1
            }
            K_PHRASES -> {
                phrasesOpen = !phrasesOpen
                toolsOpen = false
                closeContacts()
                openGroup = -1
            }
            K_TOOLS -> {
                toolsOpen = !toolsOpen
                phrasesOpen = false
                closeContacts()
                openGroup = -1
            }
            K_SPEAK -> commit(Action.SPEAK)
            K_COPY -> commit(Action.COPY)
            K_SEND -> commit(Action.SEND_TO_DANIEL)
            K_UNDO -> undoStack.removeLastOrNull()?.let { sb.setLength(0); sb.append(it) }
            K_DEL_WORD -> deleteWord()
            K_CLEAR_ALL -> sb.setLength(0)
            K_RECENTER -> {
                toolsOpen = false
                rebuild()
                post { listener?.onRecenter() }
                return
            }
            K_DWELL -> {
                val i = DWELL_CHOICES.indexOfFirst { it >= dwellMs }
                dwellMs = DWELL_CHOICES[if (i < 0) 0 else (i + 1) % DWELL_CHOICES.size]
            }
            K_BLINK_OPT -> blinkToValidate = !blinkToValidate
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
        learnBigrams(t)
        // « Appelle maman » : géré ici (contacts du téléphone), jamais écrit dans un champ de texte.
        if (action == Action.SEND_TO_DANIEL || action == Action.TYPE_IN_APP) {
            val name = EyeText.callTarget(t)
            if (name != null) {
                handleCallCommand(name, t)
                return
            }
        }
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
                // En milieu de phrase : mots qui suivent souvent le mot précédent, puis mots appris, puis mots courants.
                var n = 0
                for (w in followers(previousWord(0), null, 3)) suggestions[n++] = w
                for (w in topLearned(null, 3)) {
                    if (n >= 3) break
                    if (!containsSuggestion(w, n)) suggestions[n++] = w
                }
                for (w in MID_STARTERS) {
                    if (n >= 3) break
                    if (!suggestions.contains(w)) suggestions[n++] = w
                }
            }
        } else {
            val partial = sb.substring(sb.length - fullLen)
            capital = partial[0].isUpperCase()
            suggestReplaceLen = fullLen
            if (!findMatches(partial, previousWord(fullLen))) {
                // Ex. "j'arr" : on réessaie avec la partie après l'apostrophe.
                val apos = partial.lastIndexOf('\'')
                if (apos >= 0 && apos < partial.length - 1) {
                    val sub = partial.substring(apos + 1)
                    if (findMatches(sub, null)) suggestReplaceLen = sub.length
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
    private fun findMatches(partial: String, prev: String?): Boolean {
        val p = norm(partial)
        if (p.isEmpty()) return false
        var n = 0
        // 0) mots qui suivent souvent le mot précédent
        for (w in followers(prev, p, 3)) {
            if (norm(w) == p || containsSuggestion(w, n)) continue
            suggestions[n++] = w
            if (n >= 3) return true
        }
        // 1) mots appris, classés par usage
        for (w in topLearned(p, 3)) {
            if (norm(w) == p || containsSuggestion(w, n)) continue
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

    /** Mot complet qui précède le mot partiel de longueur [partialLen] (null s'il n'y en a pas). */
    private fun previousWord(partialLen: Int): String? {
        var end = sb.length - partialLen
        while (end > 0 && sb[end - 1] == ' ') end--
        if (end == 0) return null
        val c = sb[end - 1]
        if (c == '.' || c == '?' || c == '!') return null
        var start = end
        while (start > 0 && (sb[start - 1].isLetter() || sb[start - 1] == '\'' || sb[start - 1] == '-')) start--
        if (start == end) return null
        return sb.substring(start, end).lowercase(Locale.FRENCH)
    }

    /** Mots appris après [prev] (préfixe normalisé optionnel), du plus fréquent au moins fréquent. */
    private fun followers(prev: String?, prefixNorm: String?, limit: Int): List<String> {
        val m = bigrams[prev ?: return emptyList()] ?: return emptyList()
        return m.entries.asSequence()
            .filter { prefixNorm == null || norm(it.key).startsWith(prefixNorm) }
            .sortedByDescending { it.value }
            .take(limit).map { it.key }.toList()
    }

    /** Mémorise les enchaînements de mots envoyés (SharedPreferences "eye_bigrams" : "mot suivant" -> nombre). */
    private fun learnBigrams(t: String) {
        val editor = bigramPrefs.edit()
        for (sentence in t.split('.', '?', '!')) {
            val words = sentence.split(WORD_SPLIT).map { it.trim('\'', '-').lowercase(Locale.FRENCH) }.filter { it.isNotEmpty() }
            for (i in 1 until words.size) {
                val a = words[i - 1]
                val b = words[i]
                if (b.length < 2) continue
                val m = bigrams.getOrPut(a) { ConcurrentHashMap() }
                val c = (m[b] ?: 0) + 1
                m[b] = c
                editor.putInt("$a $b", c)
            }
        }
        editor.apply()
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
                for ((k, v) in bigramPrefs.all) {
                    if (v !is Int) continue
                    val sp = k.indexOf(' ')
                    if (sp <= 0) continue
                    bigrams.getOrPut(k.substring(0, sp)) { ConcurrentHashMap() }.merge(k.substring(sp + 1), v) { a, b -> max(a, b) }
                }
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
        tileInfo[slot] = false
    }

    /** Tuile d'information (non pressable, affichée normalement). */
    private fun setInfo(slot: Int, label: String?) {
        setTile(slot, K_NONE, label)
        tileInfo[slot] = label != null
    }

    /** Page Contacts : liste filtrée par les lettres tapées, choix du numéro, puis confirmation. */
    private fun buildContactsPage() {
        for (i in 0 until 12) setTile(i, K_NONE, null)
        val c = chosenContact
        val n = chosenNumber
        val cd = countdownContact
        when {
            cd != null -> {
                setInfo(1, "Appel de ${cd.name} dans $countdownLeft s")
                setInfo(2, "Cligne pour annuler")
                setTile(5, K_CANCEL_CALL, "Annuler l'appel", icon = I_CLOSE)
                countdownNumber?.let { setInfo(9, EyeText.shortNumber(it)) }
            }
            !EyeContacts.hasPermission(context) -> {
                setInfo(1, "Daniel n'a pas accès à tes contacts.")
                setInfo(2, "Autorise-le pour appeler par le regard.")
                setTile(5, K_PERM, "Autoriser l'accès aux contacts")
            }
            c != null && n != null -> {
                setInfo(1, "Appeler ${c.name} ?")
                setInfo(2, EyeText.shortNumber(n))
                setTile(5, K_CALL_YES, "Oui, appeler", icon = I_PHONE)
                setTile(6, K_CALL_NO, "Non", icon = I_CLOSE)
                setTile(9, K_SMS, "Message", icon = I_BUBBLE)
            }
            c != null -> {
                setInfo(1, "Quel numéro de ${c.name} ?")
                val slots = intArrayOf(4, 5, 6, 7, 8, 9, 10, 11)
                c.numbers.take(slots.size).forEachIndexed { i, num -> setTile(slots[i], K_NUMBER, EyeText.shortNumber(num), i.toString()) }
            }
            else -> {
                val all = allContacts
                val query = EyeText.contactQuery(sb.toString())
                if (all == null) {
                    setInfo(5, "Chargement des contacts…")
                } else {
                    shownContacts = EyeText.filterContacts(all, query)
                    val per = CONTACT_SLOTS.size
                    val pages = max(1, (shownContacts.size + per - 1) / per)
                    if (contactPage >= pages) contactPage = 0
                    val from = contactPage * per
                    val page = shownContacts.drop(from).take(per)
                    if (page.isEmpty()) {
                        setInfo(5, if (query.isEmpty()) "Tape les premières lettres d'un nom" else "Aucun contact pour « $query »")
                    }
                    page.forEachIndexed { i, ct -> setTile(CONTACT_SLOTS[i], K_CONTACT, ct.name, (from + i).toString()) }
                    if (pages > 1) setTile(12, K_MORE, "Suivants ${contactPage + 1}/$pages")
                }
            }
        }
        if (tileKind[12] != K_MORE) setTile(12, K_NONE, null)
        setTile(13, K_CONTACTS, "Retour", icon = I_BACK)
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

        val hasText = sb.isNotBlank()
        if (contactsOpen) {
            buildContactsPage()
        } else if (toolsOpen) {
            setTile(4, if (hasText) K_COPY else K_NONE, "Copier", icon = I_COPY)
            setTile(5, if (hasText) K_WRITE_APP else K_NONE, "Écrire dans l'appli", icon = I_PEN)
            setTile(6, if (undoStack.isNotEmpty()) K_UNDO else K_NONE, "Annuler", icon = I_UNDO)
            setTile(7, K_DWELL, "Maintien ${seconds(dwellMs)}")
            setTile(8, if (sb.isNotEmpty()) K_DEL_WORD else K_NONE, "Effacer le mot")
            setTile(9, if (sb.isNotEmpty()) K_CLEAR_ALL else K_NONE, "Tout effacer")
            setTile(10, K_RECENTER, "Recentrer", icon = I_TARGET)
            setTile(11, K_BLINK_OPT, if (blinkToValidate) "Cligner pour valider : oui" else "Cligner pour valider : non")
            setTile(12, K_CLOSE, "Fermer", icon = I_CLOSE)
            setTile(13, K_PHRASES, "Phrases", icon = I_BUBBLE)
        } else if (phrasesOpen) {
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
            setTile(11, if (sb.isNotBlank()) K_VALIDATE else K_NONE, "Envoyer à Daniel", icon = I_SEND)
            setTile(12, K_MODE, if (numbersMode) "ABC" else "123")
            setTile(13, K_PHRASES, "Phrases", icon = I_BUBBLE)
        }
        // Page principale : Contacts (appel rapide) ; Lire reste dans Phrases et Outils.
        if (!contactsOpen && !phrasesOpen && !toolsOpen) setTile(14, K_CONTACTS, "Contacts", icon = I_PEOPLE)
        else setTile(14, if (hasText) K_SPEAK else K_NONE, "Lire", icon = I_SPEAKER)
        if (toolsOpen) setTile(15, K_TOOLS, "Retour", icon = I_BACK) else setTile(15, K_TOOLS, "Outils", icon = I_TOOLS)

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
            if (label == null || tileIcon[i] != I_NONE || tileKind[i] == K_CONTACT) {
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
        val margin = 12f * dp
        val gap = 7f * dp
        corner = 18f * dp

        // Zone de texte : ~22 % de la hauteur (texte + ligne d'aide)
        val topH = h * 0.22f
        fitHint()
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

    private fun buildHint(): String =
        "Vise avec la tête. Reste ${seconds(dwellMs)}" + (if (blinkToValidate) " ou cligne franchement" else "") + " pour appuyer."

    private fun updateHint() {
        hintFull = buildHint()
        if (width > 0) fitHint()
        rebuild()
    }

    /** Réduit l'aide jusqu'à tenir sur une ligne, puis coupe avec "..." si besoin. */
    private fun fitHint() {
        val hintW = width - 24f * dp
        hintPaint.textSize = min(sp(14f), max(sp(10f), height * 0.22f * 0.1f))
        while (hintPaint.measureText(hintFull) > hintW && hintPaint.textSize > sp(10f)) {
            hintPaint.textSize = hintPaint.textSize * 0.94f
        }
        hintText = TextUtils.ellipsize(hintFull, hintPaint, hintW, TextUtils.TruncateAt.END)
    }

    /**
     * Touche visée par le pointeur (coordonnées normalisées de la grille) :
     *  - on garde la touche actuelle tant qu'on ne la dépasse pas nettement (hystérésis) ;
     *  - sinon la touche sous le pointeur si elle est active ;
     *  - sinon une touche active voisine assez proche (aimantation), ou -1.
     */
    private fun pickTarget(nx: Float, ny: Float): Int {
        if (gridArea.isEmpty) return -1
        val gx = nx * COLS
        val gy = ny * ROWS
        fun dist(i: Int): Float {
            val c = i % COLS
            val r = i / COLS
            val dx = max(0f, max(c - gx, gx - (c + 1)))
            val dy = max(0f, max(r - gy, gy - (r + 1)))
            return kotlin.math.sqrt(dx * dx + dy * dy)
        }
        val cur = hoverIndex
        if (cur in 0 until SLOTS && tileKind[cur] != K_NONE && dist(cur) <= HYSTERESIS) return cur
        var best = -1
        var bestD = Float.MAX_VALUE
        for (i in 0 until SLOTS) {
            if (tileKind[i] == K_NONE) continue
            val d = dist(i)
            if (d < bestD) { bestD = d; best = i }
        }
        return if (bestD <= SNAP_REACH) best else -1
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

        if (!hasPointer || calibrating) {
            smoothInit = false
            hoverIndex = -1
            dwellProgress = 0f
            return
        }
        val tx = rawX
        val ty = rawY
        val a = 1f - (1f - SMOOTHING).pow(dt / 33f)
        if (!smoothInit) {
            smoothX = tx; smoothY = ty; drawX = tx; drawY = ty; smoothInit = true
        } else {
            // Interpolation indépendante de la fréquence d'images (les mesures arrivent ~15 à 30 fois par seconde).
            smoothX += (tx - smoothX) * a
            smoothY += (ty - smoothY) * a
        }

        val idx = pickTarget(smoothX, smoothY)
        if (idx != hoverIndex) {
            hoverIndex = idx
            hoverStart = now            // quitter la tuile lève aussi le verrou anti-répétition
        }
        // Curseur affiché attiré vers le centre de la touche visée : on voit clairement ce qui sera pressé.
        var gx = smoothX
        var gy = smoothY
        if (idx >= 0) {
            gx += (((idx % COLS) + 0.5f) / COLS - gx) * MAGNET
            gy += (((idx / COLS) + 0.5f) / ROWS - gy) * MAGNET
        }
        drawX += (gx - drawX) * a
        drawY += (gy - drawY) * a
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

        if (calibrating) drawCalibration(canvas, now)
        else if (hasPointer && smoothInit) drawCursor(canvas)

        // Animation : chaque image si curseur, mesure ou flash actifs, sinon clignotement du curseur texte.
        if (hasPointer || calibrating || (flashIndex >= 0 && now - flashStart < FLASH_MS)) {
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
        val disabled = kind == K_NONE && !tileInfo[i]
        val hovered = i == hoverIndex && hasPointer && kind != K_NONE

        // Fond
        if (tileInfo[i]) {
            // Information (« Appeler Maman ? ») : pas de fond de touche, texte en clair
        } else if (kind == K_VALIDATE || kind == K_CALL_YES) {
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
                // Libellé long (« Envoyer à Daniel ») : on réduit pour qu'il tienne dans la tuile
                val base = iconLabelPaint.textSize
                val avail = r.width() - 12f * dp
                val tw = iconLabelPaint.measureText(label)
                if (tw > avail) iconLabelPaint.textSize = base * avail / tw
                canvas.drawText(label, cx, r.top + r.height() * 0.8f, iconLabelPaint)
                iconLabelPaint.textSize = base
            }
        } else if (kind == K_CONTACT && label != null) {
            // Pastille avec les initiales (à la place de la photo), nom dessous
            val rad = min(r.width(), r.height()) * 0.22f
            val cx = r.centerX()
            val cy = r.top + r.height() * 0.38f
            tileFill.color = cIndigo
            canvas.drawCircle(cx, cy, rad, tileFill)
            val base = iconLabelPaint.textSize
            iconLabelPaint.textSize = rad * 0.9f
            canvas.drawText(EyeText.initials(label), cx, cy + rad * 0.32f, iconLabelPaint)
            iconLabelPaint.textSize = min(sp(20f), r.height() * 0.17f)
            val avail = r.width() - 12f * dp
            val tw = iconLabelPaint.measureText(label)
            if (tw > avail) iconLabelPaint.textSize = max(sp(11f), iconLabelPaint.textSize * avail / tw)
            val shown = TextUtils.ellipsize(label, TextPaint(iconLabelPaint), avail, TextUtils.TruncateAt.END).toString()
            canvas.drawText(shown, cx, r.top + r.height() * 0.84f, iconLabelPaint)
            iconLabelPaint.textSize = base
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

    /** Étape « Regarde le centre » : grille assombrie, cible qui pulse au centre, consigne. */
    private fun drawCalibration(canvas: Canvas, now: Long) {
        flashPaint.color = Color.argb(200, 14, 17, 51)
        canvas.drawRect(gridArea, flashPaint)
        val cx = gridArea.centerX()
        val cy = gridArea.centerY()
        val pulse = 1f + 0.12f * kotlin.math.sin((now - calibStart) / 160f)
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(pulse, pulse)
        canvas.drawCircle(0f, 0f, glowRadius * 1.4f, glowPaint)
        tmpRect.set(-ringRadius * 1.6f, -ringRadius * 1.6f, ringRadius * 1.6f, ringRadius * 1.6f)
        canvas.drawOval(tmpRect, ringPaint)
        dotPaint.color = Color.WHITE
        canvas.drawCircle(0f, 0f, 6f * dp, dotPaint)
        canvas.restore()
        iconLabelPaint.alpha = 255
        val oldSize = iconLabelPaint.textSize
        iconLabelPaint.textSize = min(sp(20f), gridArea.width() / 22f)
        canvas.drawText(CALIB_TEXT, cx, cy + ringRadius * 3.2f, iconLabelPaint)
        iconLabelPaint.textSize = oldSize
    }

    private fun drawCursor(canvas: Canvas) {
        val x = gridArea.left + drawX * gridArea.width()
        val y = gridArea.top + drawY * gridArea.height()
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
