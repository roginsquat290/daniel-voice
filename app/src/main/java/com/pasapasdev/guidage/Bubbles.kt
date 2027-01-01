package com.pasapasdev.guidage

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
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher

/**
 * Une visite ([Tour]) sur un écran de Guidâge : l'écran s'assombrit, l'anneau corail entoure un bouton, la bulle dit à quoi il sert. Les
 * mêmes couleurs que pendant un pas à pas : ce qui est entouré est ce que l'on touche. Un doigt posé à côté ne ferme rien ; posé sur le
 * bouton entouré, il le touche vraiment. Les bulles sont lues à voix haute si la personne l'a demandé.
 */
@SuppressLint("ViewConstructor")
class Bubbles private constructor(private val activity: Activity, private val run: Tour.Run) : FrameLayout(activity) {

    companion object {
        private const val NAME = "bulles"
        private const val SCRIM = 0xD90B231D.toInt()

        /** Montre la visite si elle n'a jamais été vue, une fois l'écran dessiné. */
        fun first(activity: Activity, tour: Tour, delayMs: Long = 700) {
            if (!Prefs(activity).seen(tour.key)) activity.window?.decorView?.postDelayed({ if (!Prefs(activity).seen(tour.key) && activity.hasWindowFocus()) show(activity, tour) }, delayMs)
        }

        /** Montre la visite maintenant, même si elle a déjà été vue. */
        fun show(activity: Activity, tour: Tour): Boolean {
            if (activity.isFinishing || activity.isDestroyed || current(activity) != null) return false
            val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return false
            val run = Tour.Run(tour, Prefs(activity)) { find(content, it) != null }
            if (run.over) return false
            val v = Bubbles(activity, run)
            content.addView(v, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            v.begin(content)
            return true
        }

        fun current(activity: Activity): Bubbles? = activity.findViewById<ViewGroup>(android.R.id.content)?.findViewWithTag(NAME)

        /** La vue visible de ce nom. « tour:refaire » trouve aussi « tour:refaire:écrire à Marie ». */
        internal fun find(root: View, anchor: String): View? {
            if (root.tag == NAME || root.visibility != View.VISIBLE) return null
            val name = root.tag as? String
            if ((name == anchor || name?.startsWith("$anchor:") == true && name.substringAfter("$anchor:") !in PARTS) && root.isShown && root.width > 0 && root.height > 0) return root
            if (root is ViewGroup) for (i in 0 until root.childCount) find(root.getChildAt(i), anchor)?.let { return it }
            return null
        }

        /** Les morceaux d'une ligne « champ et bouton » : c'est la ligne entière que l'on montre. */
        private val PARTS = setOf("micro", "champ", "envoyer")
    }

    private val d = resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()

    private var content: ViewGroup? = null
    private val muted = mutableListOf<Pair<View, Int>>()
    private var target: View? = null
    private val hole = RectF()
    private var tip: Path? = null
    private val box = Rect()
    private val shade = Path()

    private val scrim = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SCRIM }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = AppScreen.CORAL; strokeWidth = 4 * d }
    private val point = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AppScreen.CORAL }

    private fun choice(primary: Boolean, name: String, onClick: () -> Unit) = Button(activity).apply {
        isAllCaps = false; textSize = 18f; setTextColor(Color.WHITE); stateListAnimator = null; tag = name
        minHeight = dp(56); minimumHeight = dp(56); setPadding(dp(20), 0, dp(20), 0)
        background = RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), GradientDrawable().apply {
            cornerRadius = 28 * d; setColor(if (primary) AppScreen.GREEN else AppScreen.NIGHT_FIELD); setStroke(dp(if (primary) 2 else 1), if (primary) AppScreen.CORAL else AppScreen.NIGHT_STROKE)
        }, null)
        setOnClickListener { onClick() }
    }

    private val counter = TextView(activity).apply { textSize = 15f; setTextColor(AppScreen.PEACH); setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER_VERTICAL }
    private val listen = ImageView(activity).apply {
        setImageResource(R.drawable.ic_volume); imageTintList = ColorStateList.valueOf(Color.WHITE); scaleType = ImageView.ScaleType.CENTER
        contentDescription = tr("Écouter"); tag = "bulles:ecouter"; isClickable = true; isFocusable = true
        background = RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), null, GradientDrawable().apply { cornerRadius = 24 * d; setColor(Color.WHITE) })
        setOnClickListener { Say.read(activity, message.text.toString()) {} }
    }
    private val message = TextView(activity).steady().apply { textSize = 20f; setTextColor(Color.WHITE); setLineSpacing(0f, 1.15f); setPaddingRelative(0, 0, dp(8), dp(14)); tag = "bulles:texte" }
    private val skip = choice(false, "bulles:passer") { close() }.apply { text = tr("Passer") }
    private val next = choice(true, "bulles:suivant") { if (run.next() == null) close() else step() }
    private val bubble = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPaddingRelative(dp(20), dp(10), dp(12), dp(16))
        background = GradientDrawable().apply { setColor(AppScreen.NIGHT); cornerRadius = 22 * d; setStroke(dp(2), AppScreen.CORAL) }
        elevation = 8 * d
        if (Build.VERSION.SDK_INT >= 28) accessibilityPaneTitle = tr("Aide")
        addView(LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(counter, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)); addView(listen, LinearLayout.LayoutParams(dp(48), dp(48)))
        })
        addView(message)
        addView(LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(skip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(10) })
            addView(next, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
    }

    private val relayout = ViewTreeObserver.OnGlobalLayoutListener { place() }
    private var releaseBack: (() -> Unit)? = null

    init {
        tag = NAME
        setWillNotDraw(false)
        isFocusable = true; isFocusableInTouchMode = true
        addView(bubble, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.LEFT))
        setOnKeyListener { _, code, e -> if (code == KeyEvent.KEYCODE_BACK) { if (e.action == KeyEvent.ACTION_UP) close(); true } else false }
    }

    private fun begin(root: ViewGroup) {
        content = root
        // TalkBack ne lit que la bulle tant qu'elle est affichée
        for (i in 0 until root.childCount) root.getChildAt(i).let { v ->
            if (v !== this) { muted.add(v to v.importantForAccessibility); v.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
        }
        root.viewTreeObserver.addOnGlobalLayoutListener(relayout)
        requestFocus()
        // Android 16 n'envoie plus la touche retour aux vues ; les versions d'avant passent par la touche
        if (Build.VERSION.SDK_INT >= 33) {
            val back = OnBackInvokedCallback { close() }
            activity.onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, back)
            releaseBack = { activity.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(back) }
        }
        step()
    }

    private fun step() {
        val s = run.current ?: return close()
        target = s.anchor?.let { a -> content?.let { find(it, a) } }
        counter.text = tr("{0} sur {1}", run.index + 1, run.steps.size)
        counter.visibility = if (run.steps.size > 1) View.VISIBLE else View.INVISIBLE
        message.text = s.text
        next.text = if (run.last) tr("J'ai compris") else tr("Suivant")
        skip.visibility = if (run.last) View.GONE else View.VISIBLE
        bubble.visibility = View.INVISIBLE
        target?.let { reveal(it) }
        post { post { place(); bubble.visibility = View.VISIBLE; bubble.announceForAccessibility(s.text) } }
        // TalkBack lit déjà la bulle
        if (activity.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled != true) Say.aloud(activity, s.text)
    }

    /** Fait défiler l'écran pour que le bouton montré soit dans le haut de la page, avec la place de la bulle dessous. */
    private fun reveal(v: View) {
        val scroll = generateSequence(v.parent) { it.parent }.filterIsInstance<ScrollView>().firstOrNull() ?: return
        val r = Rect()
        v.getDrawingRect(r)
        scroll.offsetDescendantRectToMyCoords(v, r)
        scroll.scrollTo(0, (r.top - scroll.height / 5).coerceAtLeast(0))
    }

    private fun place() {
        if (width == 0 || height == 0 || run.over) return
        val me = IntArray(2).also { getLocationInWindow(it) }
        @Suppress("DEPRECATION")
        val from = (rootWindowInsets?.systemWindowInsetTop ?: 0) + dp(8)
        @Suppress("DEPRECATION")
        val to = height - (rootWindowInsets?.systemWindowInsetBottom ?: 0) - dp(8)
        val side = dp(14)
        // L'écran s'est reconstruit : on retrouve la vue par son nom
        if (target?.isAttachedToWindow == false) target = run.current?.anchor?.let { a -> content?.let { find(it, a) } }
        val t = target?.takeIf { it.isShown && it.width > 0 }
        if (t == null) hole.setEmpty() else IntArray(2).also { t.getLocationInWindow(it) }.let { at ->
            val pad = 6 * d
            hole.set(at[0] - me[0] - pad, at[1] - me[1] - pad, at[0] - me[0] + t.width + pad, at[1] - me[1] + t.height + pad)
        }
        val w = minOf(width - 2 * side, dp(420))
        bubble.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.AT_MOST))
        val h = bubble.measuredHeight
        val x = (if (t == null) (width - w) / 2 else (hole.centerX() - w / 2f).toInt()).coerceIn(side, maxOf(side, width - side - w))
        tip = null
        val y = if (t == null) Tour.inside((from + to - h) / 2, h, from, to) else {
            val p = Tour.place(hole.top, hole.bottom, h, from, to, dp(16))
            val ax = hole.centerX().coerceIn(x + 28 * d, x + w - 28 * d)
            val s = 12 * d
            if (p.tip != Tour.Tip.NONE) tip = Path().apply {
                val base = if (p.tip == Tour.Tip.UP) p.y + 1f else p.y + h - 1f
                val end = if (p.tip == Tour.Tip.UP) hole.bottom + 3 * d else hole.top - 3 * d
                moveTo(ax - s, base); lineTo(ax, end); lineTo(ax + s, base); close()
            }
            p.y
        }
        box.set(x, y, x + w, y + h)
        val lp = bubble.layoutParams as LayoutParams
        if (lp.leftMargin != x || lp.topMargin != y || lp.width != w) { lp.leftMargin = x; lp.topMargin = y; lp.width = w; bubble.layoutParams = lp }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = 18 * d
        shade.rewind()
        shade.fillType = Path.FillType.EVEN_ODD
        shade.addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW)
        if (!hole.isEmpty) shade.addRoundRect(hole, r, r, Path.Direction.CW)
        canvas.drawPath(shade, scrim)
        if (!hole.isEmpty) canvas.drawRoundRect(hole, r, r, ring)
        tip?.let { canvas.drawPath(it, point) }
    }

    /** À côté, le doigt ne fait rien ; sur le bouton entouré, la visite se ferme et le toucher va jusqu'à lui. */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_DOWN || box.contains(event.x.toInt(), event.y.toInt()) || !hole.contains(event.x, event.y)) return true
        run.finish()
        post { close() }
        return false
    }

    /** Ferme la visite, et la retient comme vue. */
    fun close() {
        run.finish()
        val root = content ?: return
        release()
        root.removeView(this)
        Say.hush()
    }

    private fun release() {
        releaseBack?.invoke()
        releaseBack = null
        content?.viewTreeObserver?.removeOnGlobalLayoutListener(relayout)
        content = null
        muted.forEach { (v, mode) -> v.importantForAccessibility = mode }
        muted.clear()
    }

    /** L'écran s'est reconstruit sans prévenir : la voix s'arrête avec la bulle, et la visite reviendra. */
    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        if (content == null) return
        release()
        Say.hush()
    }

    /** Tests. */
    internal val text: String get() = message.text.toString()
}
