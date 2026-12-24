package com.daniel.voice

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.sin

/** Où poser la carte : tout près de l'endroit à toucher, sans jamais le couvrir s'il y a de la place ailleurs. Logique pure (GuidePlaceTest). */
object GuidePlace {
    enum class Side { BELOW, ABOVE, BESIDE, EDGE }
    data class At(val x: Int, val y: Int, val side: Side)

    /** [w] et [h] : la carte. [top] et [bottom] : la partie libre de l'écran. [gap] : l'écart avec l'endroit entouré. */
    fun of(zone: Zone?, w: Int, h: Int, width: Int, top: Int, bottom: Int, gap: Int, margin: Int): At {
        val low = (bottom - h).coerceAtLeast(top)
        if (zone == null) return At((width - w) / 2, low, Side.EDGE)
        val right = (width - margin - w).coerceAtLeast(margin)
        val x = (zone.cx - w / 2).coerceIn(margin, right)
        val below = At(x, zone.bottom + gap, Side.BELOW).takeIf { it.y >= top && it.y + h <= bottom }
        val above = At(x, zone.top - gap - h, Side.ABOVE).takeIf { it.y >= top && it.y + h <= bottom }
        // La main arrive par le bas : en bas de l'écran, la carte se met au-dessus de l'endroit à toucher
        (if (zone.cy > (top + bottom) / 2) above ?: below else below ?: above)?.let { return it }
        val y = (zone.cy - h / 2).coerceIn(top, low)
        if (zone.right + gap + w + margin <= width) return At(zone.right + gap, y, Side.BESIDE)
        if (zone.left - gap - w >= margin) return At(zone.left - gap - w, y, Side.BESIDE)
        return At(x, if (zone.cy > (top + bottom) / 2) top else low, Side.EDGE)
    }
}

/**
 * Ce que Daniel affiche pendant qu'il montre : un anneau autour de l'endroit à toucher, et la consigne juste à côté. L'anneau laisse
 * passer les touchers. La carte apprend chaque doigt posé ailleurs qu'elle, même dans les applis qui n'en disent rien à l'accessibilité.
 */
class GuideOverlay(private val ctx: Context, private val onTouch: (Long) -> Unit, private val onButton: (Button) -> Unit) {

    enum class Button { DONE, STOP, ACTION }

    private val main = Handler(Looper.getMainLooper())
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private var ring: Ring? = null
    private var card: View? = null
    private var params: WindowManager.LayoutParams? = null
    private lateinit var message: TextView
    private lateinit var counter: TextView
    private lateinit var action: TextView
    private lateinit var next: TextView
    private var shown: GuideCard? = null
    private var keyboardTop = 0
    private var closed = false

    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    fun show(c: GuideCard, keyboard: Int) = main.post {
        if (closed) return@post
        if (card == null) open()
        val before = shown
        shown = c
        keyboardTop = keyboard
        message.text = c.text
        message.textSize = if (c.text.length > 90) 16f else 18f
        counter.text = c.counter
        action.text = c.button
        action.visibility = if (c.button.isEmpty()) View.GONE else View.VISIBLE
        next.visibility = if (c.button.isEmpty()) View.VISIBLE else View.GONE
        main.removeCallbacks(settle)
        // Entre deux gestes, la carte reste où elle est : elle ne bouge qu'une fois, quand l'endroit suivant est trouvé
        val between = c.zone == null && before?.zone != null
        place(stay = between)
        if (between) main.postDelayed(settle, SETTLE_MS)
    }.let { }

    /** Le clavier s'ouvre ou se ferme : la carte reste au-dessus. */
    fun keyboard(top: Int) = main.post { if (!closed && card != null && top != keyboardTop) { keyboardTop = top; place() } }.let { }

    /** Cache tout un instant, le temps d'une image de l'écran. */
    fun veil(on: Boolean) = main.post { (if (on) View.INVISIBLE else View.VISIBLE).let { ring?.visibility = it; card?.visibility = it } }.let { }

    fun close() = main.post {
        closed = true
        main.removeCallbacks(settle)
        listOf(ring, card).forEach { v -> if (v != null) try { wm.removeView(v) } catch (_: Exception) {} }
        ring = null; card = null
    }.let { }

    private val settle = Runnable { place() }

    private fun place(stay: Boolean = false) {
        val v = card ?: return
        val p = params ?: return
        val c = shown ?: return
        val screen = screen()
        val margin = dp(12)
        val w = minOf(screen.width - 2 * margin, dp(400))
        val bottom = if (keyboardTop > 0) keyboardTop - dp(8) else screen.bottom - dp(8)
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((bottom - screen.top).coerceAtLeast(dp(120)), View.MeasureSpec.AT_MOST))
        val h = v.measuredHeight
        val at = if (stay) GuidePlace.At(p.x, minOf(p.y, bottom - h), GuidePlace.Side.EDGE) else GuidePlace.of(c.zone, w, h, screen.width, screen.top + dp(8), bottom, dp(24), margin)
        if (p.x != at.x || p.y != at.y || p.width != w || p.height != h) {
            p.x = at.x; p.y = at.y; p.width = w; p.height = h
            try { wm.updateViewLayout(v, p) } catch (_: Exception) {}
        }
        ring?.point(c.zone, RectF(at.x.toFloat(), at.y.toFloat(), (at.x + w).toFloat(), (at.y + h).toFloat()))
    }

    /** L'écran, sans la barre d'état ni la barre de navigation. */
    private fun screen(): Zone {
        if (Build.VERSION.SDK_INT >= 30) {
            val m = wm.currentWindowMetrics
            val i = m.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            return Zone(0, i.top, m.bounds.width(), m.bounds.height() - i.bottom)
        }
        val size = android.graphics.Point().also { @Suppress("DEPRECATION") wm.defaultDisplay.getRealSize(it) }
        @SuppressLint("DiscouragedApi", "InternalInsetResource")
        fun bar(name: String, otherwise: Int) = ctx.resources.getIdentifier(name, "dimen", "android").let { if (it > 0) ctx.resources.getDimensionPixelSize(it) else dp(otherwise) }
        return Zone(0, bar("status_bar_height", 24), size.x, size.y - bar("navigation_bar_height", 48))
    }

    private fun window(flags: Int) = WindowManager.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        // Sans prise de focus : le champ de l'appli et son clavier restent en place
        flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        title = "Daniel"
        if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode =
            if (Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }

    private fun open() {
        try {
            ring = Ring(ctx).also { wm.addView(it, window(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)) }
            val v = build()
            val p = window(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            params = p; card = v
            // La place d'abord : la carte n'apparaît jamais ailleurs que là où elle doit être
            p.width = minOf(screen().width - 2 * dp(12), dp(400)); p.height = 1; p.x = dp(12); p.y = screen().bottom - dp(140)
            wm.addView(v, p)
        } catch (_: Exception) {
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    internal fun build(): View {
        fun rect(color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply { cornerRadius = dp(radius).toFloat(); setColor(color); if (stroke != null) setStroke(dp(1), stroke) }
        fun button(label: String, primary: Boolean, tag: String, what: Button) = android.widget.Button(ctx).apply {
            text = label; isAllCaps = false; textSize = 16f; setTextColor(Color.WHITE); stateListAnimator = null; maxLines = 1
            this.tag = tag
            minHeight = dp(48); minimumHeight = dp(48); minWidth = 0; minimumWidth = 0
            setPadding(dp(16), 0, dp(16), 0)
            background = RippleDrawable(
                ColorStateList.valueOf(0x40FFFFFF),
                if (primary) GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(DanielScreen.INDIGO, DanielScreen.BLUE)).apply { cornerRadius = dp(14).toFloat() }
                else rect(DanielScreen.FIELD, 14, DanielScreen.STROKE), null
            )
            setOnClickListener { onButton(what) }
        }
        message = TextView(ctx).apply {
            setTextColor(Color.WHITE); textSize = 18f; setTypeface(typeface, Typeface.BOLD); setLineSpacing(0f, 1.1f); maxLines = 6; ellipsize = TextUtils.TruncateAt.END; tag = "guide:consigne"
        }
        counter = TextView(ctx).apply { setTextColor(DanielScreen.CYAN); textSize = 14f; setTypeface(typeface, Typeface.BOLD); maxLines = 1; ellipsize = TextUtils.TruncateAt.END; tag = "guide:compteur" }
        action = button("", true, "guide:ouvrir", Button.ACTION).apply { visibility = View.GONE }
        next = button("C'est fait", false, "guide:fait", Button.DONE)
        val row = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_daniel_emblem) }, LinearLayout.LayoutParams(dp(24), dp(24)))
            addView(counter, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(8); marginEnd = dp(8) })
            addView(button("Arrêter", false, "guide:arreter", Button.STOP), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(next, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8) })
        }
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(14), dp(12))
            background = rect(DanielScreen.NAVY, 20, DanielScreen.CYAN)
            contentDescription = "Daniel te montre"
            addView(message)
            addView(action, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
            addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
            setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) onTouch(e.eventTime.takeIf { it > 0 } ?: SystemClock.uptimeMillis()); false }
        }
    }

    /** L'anneau, et la flèche qui le relie à la carte. Il bat trois fois en apparaissant, puis reste immobile : rien à redessiner. */
    private class Ring(ctx: Context) : View(ctx) {
        private val d = ctx.resources.displayMetrics.density
        private var zone: Zone? = null
        private var card: RectF? = null
        private var since = 0L
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4 * d; color = DanielScreen.CYAN }
        /** Visible aussi sur une appli claire. */
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 8 * d; color = DanielScreen.NAVY and 0xFFFFFF or (190 shl 24) }
        private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(36, 34, 211, 238) }
        private val tip = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = DanielScreen.CYAN }
        private val path = Path()
        private val box = RectF()
        private val at = IntArray(2)

        fun point(z: Zone?, c: RectF?) {
            if (z != zone) since = SystemClock.uptimeMillis()
            zone = z; card = c
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val z = zone ?: return
            getLocationOnScreen(at)
            canvas.translate(-at[0].toFloat(), -at[1].toFloat())
            val t = SystemClock.uptimeMillis() - since
            val beating = t < BEATS * BEAT_MS && ValueAnimator.areAnimatorsEnabled()
            val grow = 6 * d + if (beating) 7 * d * sin((t % BEAT_MS) / BEAT_MS.toFloat() * Math.PI).toFloat() else 0f
            box.set(z.left - grow, z.top - grow, z.right + grow, z.bottom + grow)
            // Au bord de l'écran, l'anneau reste visible en entier
            box.intersect(3 * d, 3 * d, at[0] + width - 3 * d, at[1] + height - 3 * d)
            val r = minOf(16 * d, box.height() / 2)
            canvas.drawRoundRect(box, r, r, glow); canvas.drawRoundRect(box, r, r, edge); canvas.drawRoundRect(box, r, r, line)
            card?.let { arrow(canvas, it) }
            if (beating) postInvalidateOnAnimation()
        }

        /** Une pointe au bord de la carte, tournée vers l'anneau. */
        private fun arrow(canvas: Canvas, c: RectF) {
            val s = 9 * d
            val x = box.centerX().coerceIn(c.left + 28 * d, c.right - 28 * d)
            val y = box.centerY().coerceIn(c.top + 28 * d, maxOf(c.top + 28 * d, c.bottom - 28 * d))
            path.rewind()
            when {
                c.top >= box.bottom -> { path.moveTo(x - s, c.top + d); path.lineTo(x, c.top - s); path.lineTo(x + s, c.top + d) }
                c.bottom <= box.top -> { path.moveTo(x - s, c.bottom - d); path.lineTo(x, c.bottom + s); path.lineTo(x + s, c.bottom - d) }
                c.left >= box.right -> { path.moveTo(c.left + d, y - s); path.lineTo(c.left - s, y); path.lineTo(c.left + d, y + s) }
                c.right <= box.left -> { path.moveTo(c.right - d, y - s); path.lineTo(c.right + s, y); path.lineTo(c.right - d, y + s) }
                else -> return
            }
            path.close()
            canvas.drawPath(path, tip)
        }
    }

    private companion object {
        const val SETTLE_MS = 700L
        const val BEATS = 3
        const val BEAT_MS = 900L
    }
}
