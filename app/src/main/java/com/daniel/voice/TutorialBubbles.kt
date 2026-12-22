package com.daniel.voice

import android.annotation.SuppressLint
import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher

/**
 * Visites guidées : logique pure (testable en JVM). Une visite est une suite d'étapes ancrées à des vues ;
 * les étapes dont la vue est absente sont sautées, et la visite n'apparaît qu'une fois (clé mémorisée).
 */
object Tutorial {

    /**
     * Une bulle. [anchor] : le tag de la vue à montrer, ou « text:Libellé » pour un texte affiché
     * (écrans sans tags), ou null pour une bulle centrée sans flèche.
     */
    data class Step(val anchor: String?, val text: String)

    data class Tour(val key: String, val steps: List<Step>)

    /** Mémorisation « déjà vu » par clé de visite. */
    interface SeenStore {
        fun isTourSeen(key: String): Boolean
        fun setTourSeen(key: String, seen: Boolean)
        fun resetTours()
    }

    const val MAX_CHARS = 140

    /** Côté de la flèche : vers le haut (bulle sous l'élément), vers le bas (bulle au-dessus), ou aucune. */
    enum class Arrow { NONE, UP, DOWN }

    data class Placement(val y: Int, val arrow: Arrow)

    /**
     * Position verticale de la bulle autour de l'élément [holeTop]..[holeBottom] : dessous si elle tient, sinon
     * dessus, sinon au milieu ; puis bornée à la zone sûre. La flèche est choisie d'après la position FINALE :
     * aucune si la bulle recouvre l'élément.
     */
    fun placeBubble(holeTop: Float, holeBottom: Float, bh: Int, topSafe: Int, bottomSafe: Int, gap: Int): Placement {
        val below = holeBottom + gap
        val above = holeTop - gap - bh
        val wanted = when {
            below + bh <= bottomSafe -> below.toInt()
            above >= topSafe -> above.toInt()
            else -> (topSafe + bottomSafe - bh) / 2
        }
        val y = clampY(wanted, bh, topSafe, bottomSafe)
        val arrow = when {
            y >= holeBottom -> Arrow.UP
            y + bh <= holeTop -> Arrow.DOWN
            else -> Arrow.NONE
        }
        return Placement(y, arrow)
    }

    fun clampY(y: Int, bh: Int, topSafe: Int, bottomSafe: Int): Int =
        y.coerceIn(topSafe.coerceAtMost(bottomSafe - bh).coerceAtLeast(0), (bottomSafe - bh).coerceAtLeast(0))

    fun shouldAutoStart(tour: Tour, store: SeenStore) = tour.steps.isNotEmpty() && !store.isTourSeen(tour.key)

    /**
     * Une visite en cours. Seules les étapes dont l'ancre est présente sont gardées.
     * Toute fin (dernière étape, « Passer », toucher à côté, retour) la marque comme vue.
     * Si rien n'est encore visible, la visite est finie d'emblée mais n'est PAS marquée vue : elle n'a pas été
     * montrée, elle pourra l'être à la prochaine ouverture de l'écran.
     */
    class Run(val tour: Tour, private val store: SeenStore, present: (String) -> Boolean) {
        val steps: List<Step> = tour.steps.filter { it.anchor == null || present(it.anchor) }
        var index = 0
            private set
        var finished = false
            private set
        val total get() = steps.size
        val current: Step? get() = if (finished || steps.isEmpty()) null else steps[index]
        val isLast get() = index >= steps.size - 1
        /** « 2 sur 4 ». */
        fun counter() = "${index + 1} sur $total"

        init {
            if (steps.isEmpty()) finished = true
        }

        /** Étape suivante, ou null (et visite terminée) après la dernière. */
        fun next(): Step? {
            if (finished) return null
            if (isLast) {
                finish(); return null
            }
            index++
            return current
        }

        fun finish() {
            if (!finished) {
                finished = true
                store.setTourSeen(tour.key, true)
            }
        }
    }
}

/** Les visites guidées des écrans de Daniel. Chaque texte tient en 140 caractères. */
object Tours {
    private fun s(anchor: String?, text: String) = Tutorial.Step(anchor, text)

    val HOME = Tutorial.Tour(
        "accueil", listOf(
            s("accueil_essais", "Écris ta demande ici, ou touche un exemple. Ça marche tout de suite, sans aucun réglage."),
            s("accueil_etape", "Pour lui parler, suis cette carte : elle te dit la prochaine chose à faire, une seule à la fois."),
            s("accueil_parler", "Touche ici pour parler à Daniel. Tu peux aussi dire « Daniel », puis ta demande."),
            s("accueil_taches", if (Edition.AUTONOMOUS_AI) "Ici, confie une longue tâche à Daniel, ou demande-lui de te montrer comment faire."
                else "Ici, Daniel te montre comment faire, ou apprend une tâche en te regardant."),
            s("aide", "Besoin d'un rappel ? Touche ce point d'interrogation pour revoir ces bulles."),
        )
    )

    val TASKS = Tutorial.Tour(
        "taches", listOfNotNull(
            s("taches_missions:ouvrir", "Décris une longue tâche : Daniel fait un plan, avance seul et te demande ton accord avant d'envoyer ou de supprimer.")
                .takeIf { Edition.AUTONOMOUS_AI },
            s("taches_montre:champ", "Écris ce que tu veux apprendre. Daniel te montre où toucher, et c'est toi qui fais le geste."),
            s("taches_regarde:commencer", "Fais une tâche une fois devant Daniel : il la retient et la refera quand tu le lui demanderas."),
            s("taches_automatisations:champ", "Crée une règle qui marche toute seule, par exemple : quand la batterie est pleine, préviens-moi."),
        )
    )

    val MAINTENANCE = Tutorial.Tour(
        "entretien", listOf(
            s("entretien_arnaque", "Un message louche ? Touche ici et colle-le : Daniel l'analyse sur ton téléphone."),
            s("entretien_sante", "Le bilan de santé donne une note sur 100 et dit ce qu'il faut améliorer en premier."),
            s("entretien_depannage", "Un souci ? Touche-le dans cette liste. Daniel cherche la cause et ne change rien sans ton accord."),
        )
    )

    val MISSIONS = Tutorial.Tour(
        "missions", listOf(
            s("missions_nouvelle:champ", "Écris ici la tâche à confier, avec tes mots. Par exemple : retrouve mes factures du mois."),
            s("missions_nouvelle:lancer", "Touche ici pour lancer, puis pose le téléphone : Daniel s'en sert pendant qu'il avance."),
            s("missions_journal", "Chaque mission arrive ici avec son compte rendu. Touche « Voir le détail » pour tout relire."),
        )
    )

    val EYES = Tutorial.Tour(
        "camera", listOf(
            s("text:Lire", "Vise un texte, puis touche ici : Daniel lit à voix haute une étiquette, une notice, une lettre."),
            s("text:Traduire", "Un menu ou un panneau dans une autre langue ? Daniel le traduit en français."),
            s("text:Courrier", "Une lettre compliquée ? Daniel dit qui écrit, quoi faire et avant quand. Il faut une IA, gratuite."),
            s("text:Décrire", "Un objet, une plante, une pièce : Daniel te dit ce qu'il voit. Il faut une IA, gratuite."),
            s("text:Agir", "Vise une carte de visite ou une affiche : Daniel propose de l'ajouter à tes contacts ou à ton agenda."),
        )
    )

    val SETTINGS = Tutorial.Tour(
        "parametres", listOf(
            s("param_autorisations", "Ce que Daniel a le droit de faire. Si tu vois « À autoriser », touche le bouton à côté."),
            s("param_voix", "Choisis le mot qui réveille Daniel, sa voix et s'il te répond à voix haute."),
            s("param_ia", if (Edition.AUTONOMOUS_AI) "L'intelligence artificielle aide Daniel à comprendre les demandes libres. Gemini est gratuit."
                else "L'intelligence artificielle répond à tes questions et te montre où toucher. Gemini est gratuit."),
            s("param_aide", "Pour revoir toutes les bulles d'aide, touche ici. Elles reviendront sur chaque écran."),
        )
    )

    val ALL = listOfNotNull(HOME, TASKS, MAINTENANCE, MISSIONS.takeIf { Edition.AUTONOMOUS_AI }, EYES, SETTINGS)

    fun byKey(key: String?) = ALL.firstOrNull { it.key == key }
}

/**
 * Affichage d'une visite : fond assombri avec une découpe autour de la vue montrée, bulle avec flèche,
 * compteur « 2 sur 4 », boutons « Passer » et « Suivant » (« J'ai compris » à la fin).
 * Un toucher en dehors de la bulle ferme la visite : sur la vue montrée, le toucher passe même jusqu'à elle,
 * pour ne jamais retarder une action urgente. Le bouton retour ferme aussi la visite.
 */
@SuppressLint("ViewConstructor")
class TutorialBubbles private constructor(
    private val activity: Activity,
    private val run: Tutorial.Run,
) : FrameLayout(activity) {

    companion object {
        /** Extra d'Intent : ouvrir l'écran et relancer sa visite (pour la voix ou un raccourci). */
        const val EXTRA_SHOW_TOUR = "com.daniel.voice.SHOW_TOUR"
        private const val OVERLAY_TAG = "daniel_tutorial_overlay"

        private const val NAVY = 0xFF0E1133.toInt()
        private const val INDIGO = 0xFF5B5BF7.toInt()
        private const val CYAN = 0xFF22D3EE.toInt()
        private const val LILAC = 0xFFC9CDFB.toInt()
        private const val SCRIM = 0xD9050716.toInt()

        /** Lance la visite si elle n'a jamais été vue, une fois l'écran dessiné. */
        fun autoStart(activity: Activity, tour: Tutorial.Tour, delayMs: Long = 700) {
            if (!Tutorial.shouldAutoStart(tour, Prefs(activity))) return
            later(activity, delayMs) {
                if (Tutorial.shouldAutoStart(tour, Prefs(activity))) start(activity, tour)
            }
        }

        /** Lance la visite maintenant (bouton « Revoir l'aide »), même si elle a déjà été vue. */
        fun start(activity: Activity, tour: Tutorial.Tour, delayMs: Long = 0): Boolean {
            if (delayMs > 0) {
                later(activity, delayMs) { start(activity, tour) }
                return true
            }
            if (activity.isFinishing || activity.isDestroyed) return false
            val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return false
            if (content.findViewWithTag<View>(OVERLAY_TAG) != null) return false
            val run = Tutorial.Run(tour, Prefs(activity)) { findAnchor(content, it) != null }
            if (run.finished) return false
            val overlay = TutorialBubbles(activity, run)
            content.addView(overlay, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            overlay.begin(content)
            return true
        }

        /** Visite affichée sur cet écran, s'il y en a une. */
        fun current(activity: Activity): TutorialBubbles? =
            activity.findViewById<ViewGroup>(android.R.id.content)?.findViewWithTag(OVERLAY_TAG)

        private fun later(activity: Activity, delayMs: Long, block: () -> Unit) {
            activity.window?.decorView?.postDelayed({
                if (!activity.isFinishing && !activity.isDestroyed) block()
            }, delayMs)
        }

        /** Vue visible désignée par [anchor] (tag ou « text:Libellé »), hors de la visite elle-même. */
        internal fun findAnchor(root: View, anchor: String): View? {
            if (root.tag == OVERLAY_TAG || root.visibility != View.VISIBLE) return null
            val byText = anchor.removePrefix("text:").takeIf { anchor.startsWith("text:") }
            val match = if (byText != null) root is TextView && root.text?.toString() == byText else root.tag == anchor
            if (match && root.isShown && root.width > 0 && root.height > 0) return root
            if (root is ViewGroup) for (i in 0 until root.childCount) findAnchor(root.getChildAt(i), anchor)?.let { return it }
            return null
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun dpf(v: Float) = v * resources.displayMetrics.density

    private var content: ViewGroup? = null
    private val hidden = mutableListOf<Pair<View, Int>>()
    private var anchorView: View? = null
    private val hole = RectF()
    private var hasHole = false
    private val arrow = Path()
    private var hasArrow = false
    private val bubbleRect = Rect()

    private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SCRIM }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = CYAN; strokeWidth = dpf(3f)
    }
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CYAN }
    private val scrimPath = Path()

    private val counter = TextView(activity).apply {
        textSize = 14f; setTextColor(CYAN); setTypeface(typeface, Typeface.BOLD)
    }
    private val message = TextView(activity).apply {
        textSize = 18f; setTextColor(Color.WHITE); setLineSpacing(0f, 1.15f)
        setPadding(0, dp(6), 0, dp(12))
    }
    private val skip = Button(activity).apply {
        text = "Passer"; isAllCaps = false; textSize = 16f; setTextColor(LILAC)
        stateListAnimator = null
        minHeight = dp(48); minimumHeight = dp(48); minWidth = dp(88); minimumWidth = dp(88)
        background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, GradientDrawable().apply {
            setColor(Color.WHITE); cornerRadius = dpf(14f)
        })
        contentDescription = "Passer l'aide"
        setOnClickListener { close() }
    }
    private val nextBtn = Button(activity).apply {
        isAllCaps = false; textSize = 16f; setTextColor(Color.WHITE); setTypeface(typeface, Typeface.BOLD)
        stateListAnimator = null
        minHeight = dp(48); minimumHeight = dp(48); minWidth = dp(120); minimumWidth = dp(120)
        setPadding(dp(18), 0, dp(18), 0)
        background = RippleDrawable(
            ColorStateList.valueOf(0x40FFFFFF),
            GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(INDIGO, 0xFF3B82F6.toInt())).apply { cornerRadius = dpf(14f) },
            null
        )
        setOnClickListener { advance() }
    }
    private val bubble = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(14), dp(18), dp(12))
        background = GradientDrawable().apply {
            setColor(NAVY); cornerRadius = dpf(18f); setStroke(dp(2), CYAN)
        }
        elevation = dpf(8f)
        if (Build.VERSION.SDK_INT >= 28) accessibilityPaneTitle = "Aide"
        addView(counter)
        addView(message)
        val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(skip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)))
        row.addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f))
        row.addView(nextBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)))
        addView(row)
    }

    private val relayout = ViewTreeObserver.OnGlobalLayoutListener { place() }

    /** Retire le rappel du bouton retour posé par [catchBack]. */
    private var releaseBack: (() -> Unit)? = null

    init {
        tag = OVERLAY_TAG
        setWillNotDraw(false)
        isFocusable = true; isFocusableInTouchMode = true
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(bubble, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START))
        setOnKeyListener { _, code, ev ->
            if (code == KeyEvent.KEYCODE_BACK) {
                if (ev.action == KeyEvent.ACTION_UP) close()
                true
            } else false
        }
    }

    private fun begin(root: ViewGroup) {
        content = root
        // TalkBack ne lit que la bulle tant qu'elle est affichée
        for (i in 0 until root.childCount) {
            val v = root.getChildAt(i)
            if (v === this) continue
            hidden.add(v to v.importantForAccessibility)
            v.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        root.viewTreeObserver.addOnGlobalLayoutListener(relayout)
        requestFocus()
        catchBack()
        showStep(announce = true)
    }

    /**
     * Android 16 n'envoie plus la touche retour aux vues : tant que la visite est affichée, le retour arrive ici.
     * Android 13 à 15 ignore ce rappel et passe par la touche (voir init).
     */
    private fun catchBack() {
        if (Build.VERSION.SDK_INT < 33) return
        val back = OnBackInvokedCallback { close() }
        activity.onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, back)
        releaseBack = { activity.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(back) }
    }

    private fun showStep(announce: Boolean) {
        val step = run.current ?: return close()
        anchorView = step.anchor?.let { a -> content?.let { findAnchor(it, a) } }
        counter.text = if (run.total > 1) "Aide · ${run.counter()}" else "Aide"
        message.text = step.text
        nextBtn.text = if (run.isLast) "J'ai compris" else "Suivant"
        nextBtn.contentDescription = if (run.isLast) "J'ai compris, fermer l'aide" else "Bulle suivante"
        skip.visibility = if (run.isLast) View.INVISIBLE else View.VISIBLE
        bubble.visibility = View.INVISIBLE
        anchorView?.let { scrollIntoView(it) }
        post { post { place(); bubble.visibility = View.VISIBLE } }
        if (announce) {
            val intro = if (run.total > 1) "Aide, bulle ${run.counter()}. " else "Aide. "
            announceForAccessibility(intro + step.text)
        }
    }

    /** Fait défiler l'écran pour que la vue montrée soit au tiers supérieur. */
    private fun scrollIntoView(v: View) {
        var p = v.parent
        while (p != null && p !is ScrollView) p = p.parent
        val scroll = p as? ScrollView ?: return
        val r = Rect()
        v.getDrawingRect(r)
        scroll.offsetDescendantRectToMyCoords(v, r)
        val target = (r.top - scroll.height / 4).coerceAtLeast(0)
        scroll.scrollTo(0, target)
    }

    /** Calcule la découpe, la place de la bulle et la flèche. */
    private fun place() {
        if (width == 0 || height == 0 || run.finished) return
        val me = IntArray(2).also { getLocationInWindow(it) }
        val insets = rootWindowInsets
        val topSafe = (insets?.systemWindowInsetTop ?: 0) + dp(8)
        val bottomSafe = height - (insets?.systemWindowInsetBottom ?: 0) - dp(8)
        val side = dp(16)
        val gap = dp(14)

        // L'écran s'est reconstruit (journal mis à jour) : on retrouve la vue par son ancre
        if (anchorView?.isAttachedToWindow == false) anchorView = run.current?.anchor?.let { an -> content?.let { findAnchor(it, an) } }
        val a = anchorView?.takeIf { it.isShown && it.width > 0 }
        hasHole = a != null
        if (a != null) {
            val loc = IntArray(2).also { a.getLocationInWindow(it) }
            val pad = dpf(6f)
            hole.set(loc[0] - me[0] - pad, loc[1] - me[1] - pad, loc[0] - me[0] + a.width + pad, loc[1] - me[1] + a.height + pad)
        }

        val bw = minOf(width - 2 * side, dp(380))
        bubble.measure(MeasureSpec.makeMeasureSpec(bw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.AT_MOST))
        val bh = bubble.measuredHeight
        var x = (width - bw) / 2
        val y: Int
        hasArrow = false
        if (a != null) {
            x = (hole.centerX() - bw / 2f).toInt().coerceIn(side, width - side - bw)
            // y d'abord borné, puis flèche selon la position finale (aucune si la bulle recouvre l'élément)
            val p = Tutorial.placeBubble(hole.top, hole.bottom, bh, topSafe, bottomSafe, gap)
            y = p.y
            val ax = hole.centerX().coerceIn(x + dpf(24f), x + bw - dpf(24f))
            val half = dpf(11f)
            arrow.reset()
            when (p.arrow) {
                Tutorial.Arrow.UP -> {
                    arrow.moveTo(ax - half, y + 1f); arrow.lineTo(ax, hole.bottom + dpf(3f)); arrow.lineTo(ax + half, y + 1f); arrow.close()
                    hasArrow = true
                }
                Tutorial.Arrow.DOWN -> {
                    arrow.moveTo(ax - half, y + bh - 1f); arrow.lineTo(ax, hole.top - dpf(3f)); arrow.lineTo(ax + half, y + bh - 1f); arrow.close()
                    hasArrow = true
                }
                Tutorial.Arrow.NONE -> {}
            }
        } else {
            y = Tutorial.clampY((topSafe + bottomSafe - bh) / 2, bh, topSafe, bottomSafe)
        }
        bubbleRect.set(x, y, x + bw, y + bh)
        val lp = bubble.layoutParams as LayoutParams
        if (lp.leftMargin != x || lp.topMargin != y || lp.width != bw) {
            lp.leftMargin = x; lp.topMargin = y; lp.width = bw
            bubble.layoutParams = lp
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        scrimPath.reset()
        scrimPath.fillType = Path.FillType.EVEN_ODD
        scrimPath.addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW)
        val r = dpf(16f)
        if (hasHole) scrimPath.addRoundRect(hole, r, r, Path.Direction.CW)
        canvas.drawPath(scrimPath, scrimPaint)
        if (hasHole) canvas.drawRoundRect(hole, r, r, ringPaint)
        if (hasArrow) canvas.drawPath(arrow, arrowPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_DOWN) return true
        val x = event.x.toInt()
        val y = event.y.toInt()
        if (bubbleRect.contains(x, y)) return true
        val onTarget = hasHole && hole.contains(event.x, event.y)
        run.finish()
        post { close() }
        // Sur la vue montrée, le toucher continue jusqu'à elle
        return !onTarget
    }

    override fun performClick(): Boolean {
        super.performClick()
        close()
        return true
    }

    private fun advance() {
        if (run.next() == null) close() else showStep(announce = true)
    }

    /** Ferme la visite et la marque comme vue. */
    fun close() {
        run.finish()
        val root = content ?: return
        content = null
        releaseBack?.invoke()
        releaseBack = null
        root.viewTreeObserver.removeOnGlobalLayoutListener(relayout)
        hidden.forEach { (v, mode) -> v.importantForAccessibility = mode }
        hidden.clear()
        root.removeView(this)
    }

    /** Pour les tests : le texte de la bulle affichée et son compteur. */
    internal val shownText: String get() = message.text.toString()
    internal val shownCounter: String get() = counter.text.toString()
    internal fun pressNext() = nextBtn.performClick()
    internal fun pressSkip() = skip.performClick()
}
