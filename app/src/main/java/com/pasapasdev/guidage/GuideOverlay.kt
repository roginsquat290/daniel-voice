package com.pasapasdev.guidage

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.SpannableString
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.sin

/**
 * Ce que Guidâge affiche pendant qu'il montre : un anneau autour de l'endroit à toucher, et la consigne à côté, jamais dessus
 * ([GuidePlace]). L'anneau laisse passer les touchers. La carte apprend chaque doigt posé ailleurs qu'elle, même dans les applis qui n'en
 * disent rien à l'accessibilité. On peut aussi la déplacer d'un doigt.
 */
class GuideOverlay(private val ctx: Context, private val onTouch: (Long) -> Unit, private val onButton: (Button) -> Unit, private val onChoice: (String) -> Unit = {}) {

    /** [BACK] : revoir la consigne d'avant. */
    enum class Button { DONE, STOP, ACTION, BACK }

    private val main = Handler(Looper.getMainLooper())
    /** La fenêtre appartient au service ; ce qu'elle contient suit le choix des grandes lettres. */
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private val look = Letters.on(ctx)
    private var ring: Ring? = null
    private var card: View? = null
    private var params: WindowManager.LayoutParams? = null
    private lateinit var message: TextView
    private lateinit var counter: TextView
    private lateinit var action: TextView
    private lateinit var next: TextView
    private lateinit var back: View
    private lateinit var emblem: View
    private lateinit var choices: LinearLayout
    private var shown: GuideCard? = null
    private var keyboardTop = 0
    private var closed = false
    /** Ce que l'écran montre, à ne pas cacher. */
    @Volatile private var things = emptyList<GuidePlace.Thing>()
    /** La carte a déjà une place ; l'utilisateur l'y a mise lui-même. */
    private var placed = false
    private var held = false
    /** L'endroit entouré la dernière fois qu'elle s'est placée. */
    private var aimed: Zone? = null

    private val density get() = ctx.resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()

    fun show(c: GuideCard, keyboard: Int) = main.post {
        if (closed) return@post
        if (card == null) open()
        val before = shown
        shown = c
        keyboardTop = keyboard
        message.text = words(c)
        message.textSize = if (message.length() > 90) 16f else 18f
        counter.text = c.counter
        action.text = c.button
        action.visibility = if (c.button.isEmpty()) View.GONE else View.VISIBLE
        next.visibility = if (c.button.isEmpty() && c.choices.isEmpty()) View.VISIBLE else View.GONE
        back.visibility = if (c.back) View.VISIBLE else View.GONE
        emblem.visibility = if (c.back) View.GONE else View.VISIBLE
        if (c.choices != before?.choices.orEmpty()) offer(c.choices)
        main.removeCallbacks(settle); main.removeCallbacks(clear)
        // Entre deux gestes, la carte reste où elle est : elle ne bouge qu'une fois, quand l'endroit suivant est trouvé
        settling = c.zone == null && before?.zone != null
        place(stay = settling)
        if (settling) main.postDelayed(settle, SETTLE_MS)
    }.let { }

    /** L'écran a changé : dès qu'il est calme, la carte s'écarte si elle cache un bouton. */
    fun around(now: List<GuidePlace.Thing>) {
        if (now == things) return
        things = now
        main.removeCallbacks(clear)
        main.postDelayed(clear, CLEAR_MS)
    }

    /** Les réponses possibles, l'une sous l'autre : un grand bouton chacune. */
    private fun offer(list: List<String>) {
        choices.removeAllViews()
        choices.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
        list.forEachIndexed { k, c ->
            choices.addView(button(c, true, "guide:choix$k") { onChoice(c) }.apply { maxLines = 3; gravity = Gravity.CENTER_VERTICAL or Gravity.START; setPadding(dp(18), dp(10), dp(18), dp(10)) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(if (k == 0) 10 else 8) })
        }
    }

    /** L'endroit en couleur, et rien de coupé avant « » » ou « ! ». */
    internal fun words(c: GuideCard): CharSequence {
        val all = c.said.replace("« ", "«$NB").replace(" »", "$NB»").replace(Regex(" (?=[!?:;])"), NB)
        val at = if (c.place.isEmpty()) -1 else all.indexOf(c.place, ignoreCase = true)
        return if (at < 0) all else SpannableString(all).apply { setSpan(ForegroundColorSpan(AppScreen.PEACH), at, at + c.place.length, 0) }
    }

    /** Le clavier s'ouvre ou se ferme : la carte reste au-dessus. */
    fun keyboard(top: Int) = main.post { if (!closed && card != null && top != keyboardTop) { keyboardTop = top; place() } }.let { }

    /** Cache tout un instant, le temps d'une image de l'écran. */
    fun veil(on: Boolean) = main.post { (if (on) View.INVISIBLE else View.VISIBLE).let { ring?.visibility = it; card?.visibility = it } }.let { }

    fun close() = main.post { closed = true; remove() }.let { }

    /** Enlève la carte et l'anneau, jusqu'à la prochaine consigne. */
    fun rest() = main.post { remove() }.let { }

    private fun remove() {
        main.removeCallbacks(settle); main.removeCallbacks(clear)
        listOf(ring, card).forEach { v -> if (v != null) try { wm.removeView(v) } catch (_: Exception) {} }
        ring = null; card = null; shown = null; aimed = null; placed = false
    }

    private val settle = Runnable { settling = false; place() }
    private val clear = Runnable { if (!settling) place() }
    private var settling = false

    /** La place libre : ni les barres d'Android, ni le clavier. */
    private fun room(): Zone = screen().let { s ->
        Zone(dp(12), s.top + dp(8), s.width - dp(12), (if (keyboardTop > 0) keyboardTop else s.bottom) - dp(8))
    }

    private fun place(stay: Boolean = false) {
        val v = card ?: return
        val p = params ?: return
        val c = shown ?: return
        val room = room()
        val w = minOf(room.width, dp(400))
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(room.height.coerceAtLeast(dp(120)), View.MeasureSpec.AT_MOST))
        val h = v.measuredHeight
        val now = if (placed) GuidePlace.At(p.x, p.y) else null
        val joins = c.zone != null && (aimed == null || c.zone.overlap(aimed!!) < 0.5f)
        val at = if (stay && now != null) now.copy(y = minOf(p.y, room.bottom - h))
            else GuidePlace.of(c, things, w, h, room, density, now, if (held) GuidePlace.HELD else if (joins) GuidePlace.JOIN else GuidePlace.STAY)
        aimed = c.zone
        // Elle a dû quitter la place choisie par l'utilisateur : à partir d'ici, elle se place de nouveau seule
        if (held && now != null && kotlin.math.abs(at.y - now.y) > dp(24)) held = false
        placed = true
        move(v, p, at.x, at.y, w, h)
    }

    private fun move(v: View, p: WindowManager.LayoutParams, x: Int, y: Int, w: Int, h: Int) {
        if (p.x != x || p.y != y || p.width != w || p.height != h) {
            p.x = x; p.y = y; p.width = w; p.height = h
            try { wm.updateViewLayout(v, p) } catch (_: Exception) {}
        }
        // Le doigt est déjà posé (« Parle, puis relâche ») : un trait cacherait ce que l'appli montre au-dessus de lui
        val linked = shown?.place?.isNotEmpty() == true
        ring?.point(shown?.zone, RectF(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat()), linked, if (linked && shown?.long == true) "hold" else shown?.finger.orEmpty())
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
        // L'écran se mesure depuis la gauche, même si la langue se lit dans l'autre sens
        @SuppressLint("RtlHardcoded")
        gravity = Gravity.TOP or Gravity.LEFT
        title = "Guidâge"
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
            p.width = minOf(screen().width - 2 * dp(12), dp(400)); p.height = 1; p.x = dp(12); p.y = screen().cy
            wm.addView(v, p)
        } catch (_: Exception) {
        }
    }

    private fun rect(color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply { cornerRadius = dp(radius).toFloat(); setColor(color); if (stroke != null) setStroke(dp(1), stroke) }

    private fun button(label: String, primary: Boolean, tag: String, onTap: () -> Unit) = android.widget.Button(look).apply {
        text = label; isAllCaps = false; textSize = 16f; setTextColor(Color.WHITE); stateListAnimator = null; maxLines = 1
        this.tag = tag
        minHeight = dp(48); minimumHeight = dp(48); minWidth = 0; minimumWidth = 0
        setPadding(dp(16), 0, dp(16), 0)
        background = RippleDrawable(
            ColorStateList.valueOf(0x40FFFFFF),
            if (primary) rect(AppScreen.GREEN, 24, AppScreen.CORAL)
            else rect(AppScreen.NIGHT_FIELD, 24, AppScreen.NIGHT_STROKE), null
        )
        setOnClickListener { onTap() }
    }

    @SuppressLint("ClickableViewAccessibility")
    internal fun build(): View {
        message = TextView(look).apply {
            setTextColor(Color.WHITE); textSize = 18f; setTypeface(typeface, Typeface.BOLD); setLineSpacing(0f, 1.1f); maxLines = if (look === ctx) 6 else 9; ellipsize = TextUtils.TruncateAt.END; tag = "guide:consigne"
        }
        counter = TextView(look).apply {
            setTextColor(AppScreen.PEACH); setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER_VERTICAL; maxLines = 1; tag = "guide:compteur"
            // Avec une grande écriture, il rétrécit plutôt que d'être coupé
            setAutoSizeTextTypeUniformWithConfiguration(8, 14, 1, TypedValue.COMPLEX_UNIT_SP)
        }
        action = button("", true, "guide:ouvrir") { onButton(Button.ACTION) }.apply { visibility = View.GONE }
        next = button(tr("C'est fait"), false, "guide:fait") { onButton(Button.DONE) }
        val stop = button(tr("Arrêter"), false, "guide:arreter") { onButton(Button.STOP) }
        // Un vrai bouton, large comme un doigt : il prend la place de l'emblème dès la deuxième consigne
        back = android.widget.ImageButton(look).apply {
            tag = "guide:precedent"; contentDescription = tr("Revoir la consigne d'avant")
            setImageResource(R.drawable.ic_arrow_back); imageTintList = ColorStateList.valueOf(Color.WHITE); stateListAnimator = null
            background = RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), rect(AppScreen.NIGHT_FIELD, 24, AppScreen.NIGHT_STROKE), null)
            visibility = View.GONE
            setOnClickListener { onButton(Button.BACK) }
        }
        emblem = ImageView(look).apply { setImageResource(R.drawable.ic_emblem) }
        choices = LinearLayout(look).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        // En grandes lettres, les deux boutons ont leur propre ligne : aucun mot n'est coupé
        val large = look.resources.configuration.fontScale > 1.25f
        fun side(first: Boolean) = LinearLayout.LayoutParams(if (large) 0 else ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, if (large) 1f else 0f).apply { if (!first) marginStart = dp(8) }
        val row = LinearLayout(look).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(emblem, LinearLayout.LayoutParams(dp(24), dp(24)))
            addView(back, LinearLayout.LayoutParams(dp(48), dp(48)))
            addView(counter, LinearLayout.LayoutParams(0, if (large) dp(28) else ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { marginStart = dp(8); marginEnd = dp(8) })
            if (!large) { addView(stop, side(true)); addView(next, side(false)) }
        }
        return LinearLayout(look).apply {
            orientation = LinearLayout.VERTICAL
            setPaddingRelative(dp(18), dp(14), dp(14), dp(12))
            background = rect(AppScreen.NIGHT, 20, AppScreen.CORAL)
            contentDescription = tr("Guidâge te montre")
            addView(message)
            addView(choices)
            addView(action, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
            addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
            if (large) addView(LinearLayout(look).apply { addView(stop, side(true)); addView(next, side(false)) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
            setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) { onTouch(e.eventTime.takeIf { it > 0 } ?: SystemClock.uptimeMillis()); false } else drag(e) }
        }
    }

    private var grabX = 0f
    private var grabY = 0f

    /** Un doigt posé sur le texte déplace la carte. Elle reste où on la met, sauf si l'endroit à toucher est dessous. */
    private fun drag(e: MotionEvent): Boolean {
        val v = card ?: return false
        val p = params ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { grabX = e.rawX - p.x; grabY = e.rawY - p.y }
            MotionEvent.ACTION_MOVE -> {
                val room = room()
                val x = (e.rawX - grabX).toInt().coerceIn(room.left, maxOf(room.left, room.right - p.width))
                val y = (e.rawY - grabY).toInt().coerceIn(room.top, maxOf(room.top, room.bottom - p.height))
                if (held || kotlin.math.abs(y - p.y) + kotlin.math.abs(x - p.x) > ViewConfiguration.get(ctx).scaledTouchSlop) { held = true; move(v, p, x, y, p.width, p.height) }
            }
        }
        return true
    }

    /**
     * L'anneau, et la flèche qui le relie à la carte. Il bat trois fois en apparaissant, puis reste immobile : rien à redessiner. Un geste
     * qui ne se dit pas bien (pousser la page, tirer le haut de l'écran, garder le doigt posé), une main le montre, de temps en temps.
     */
    private class Ring(ctx: Context) : View(ctx) {
        private val d = ctx.resources.displayMetrics.density
        private var zone: Zone? = null
        private var card: RectF? = null
        private var linked = false
        private var since = 0L
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4 * d; color = AppScreen.CORAL }
        /** Visible aussi sur une appli claire. */
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 8 * d; color = AppScreen.NIGHT and 0xFFFFFF or (190 shl 24) }
        private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(GLOW, 255, 122, 69) }
        private val tip = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AppScreen.CORAL }
        private val path = Path()
        private val box = RectF()
        private val at = IntArray(2)
        /** La main s'efface au poignet : l'appli reste visible dessous. */
        private val fade = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN); shader = LinearGradient(0f, 110 * d, 0f, 190 * d, -0x1000000, 0, Shader.TileMode.CLAMP) }
        private var finger = ""
        private val trail = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = 14 * d; color = Color.argb(150, 255, 122, 69) }

        fun point(z: Zone?, c: RectF?, linked: Boolean, finger: String) {
            if (z != zone || finger != this.finger) since = SystemClock.uptimeMillis()
            zone = z; card = c; this.linked = linked; this.finger = finger
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val t = SystemClock.uptimeMillis() - since
            getLocationOnScreen(at)
            canvas.translate(-at[0].toFloat(), -at[1].toFloat())
            zone?.let { ring(canvas, it, t) }
            if (finger.isNotEmpty()) hand(canvas, t)
        }

        /** Trois fois le geste, puis une pause : la personne lit la consigne, et regarde à nouveau. */
        private fun hand(canvas: Canvas, t: Long) {
            val moves = ValueAnimator.areAnimatorsEnabled()
            val turn = t % (MOVES * MOVE_MS + REST_MS)
            if (moves && turn >= MOVES * MOVE_MS) { postInvalidateDelayed(MOVES * MOVE_MS + REST_MS - turn); return }
            val k = if (moves) (turn % MOVE_MS) / MOVE_MS.toFloat() else 0.62f
            val w = width.toFloat()
            // La plus grande place libre, au-dessus ou au-dessous de la carte
            val top = at[1].toFloat()
            val end = top + height
            val over = card?.let { it.top - top >= end - it.bottom } ?: true
            val from = if (over) top else card!!.bottom
            val room = (if (over) card?.top ?: end else end) - from
            val z = zone
            val (x0, y0, x1, y1) = when {
                finger == "hold" && z != null -> floatArrayOf(z.cx.toFloat(), z.cy.toFloat(), z.cx.toFloat(), z.cy.toFloat())
                finger.startsWith("shade") -> floatArrayOf(w * 0.5f, top + 8 * d, w * 0.5f, top + height * 0.42f)
                finger == "left" -> floatArrayOf(w * 0.74f, from + room * 0.5f, w * 0.24f, from + room * 0.5f)
                finger == "right" -> floatArrayOf(w * 0.24f, from + room * 0.5f, w * 0.74f, from + room * 0.5f)
                finger == "down" -> floatArrayOf(w * 0.56f, from + room * 0.26f, w * 0.56f, from + room * 0.68f)
                else -> floatArrayOf(w * 0.56f, from + room * 0.74f, w * 0.56f, from + room * 0.3f)
            }
            // Le doigt arrive, se pose, avance, se lève
            val go = ((k - 0.2f) / 0.5f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
            val seen = minOf(k / 0.12f, (1 - k) / 0.14f, 1f).coerceIn(0f, 1f)
            val x = x0 + (x1 - x0) * go
            val y = y0 + (y1 - y0) * go
            val lift = (if (k < 0.2f) 1 - k / 0.2f else (k - 0.84f) / 0.16f).coerceIn(0f, 1f)
            val hand = if (finger == "shade2") HandShape.TWO else HandShape.POINT
            canvas.saveLayerAlpha(minOf(x0, x) - 90 * d, minOf(y0, y) - 50 * d, maxOf(x0, x) + 150 * d, maxOf(y0, y) + 220 * d, (255 * seen).toInt())
            for ((mx, my) in hand.tips) {
                val fx = mx * HAND * d; val fy = my * HAND * d
                if (finger == "hold") canvas.drawCircle(x, y, (12 + 20 * ((k - 0.2f) / 0.6f).coerceIn(0f, 1f)) * d, glow.also { it.alpha = 130 })
                else if (go > 0f) canvas.drawLine(x0 + fx, y0 + fy, x + fx, y + fy, trail)
                if (lift == 0f) { canvas.drawCircle(x + fx, y + fy, 13 * d, edge); canvas.drawCircle(x + fx, y + fy, 13 * d, line) }
            }
            glow.alpha = GLOW
            canvas.translate(x, y + lift * 26 * d)
            // Une deuxième feuille : seule la main s'efface, pas la trace du doigt
            canvas.saveLayer(-90 * d, -20 * d, 150 * d, 200 * d, null)
            hand.draw(canvas, HAND * d, if (finger == "shade2") 0f else -12f, lift)
            canvas.drawPaint(fade)
            canvas.restore()
            canvas.restore()
            if (moves) postInvalidateOnAnimation()
        }

        private fun ring(canvas: Canvas, z: Zone, t: Long) {
            val beating = t < BEATS * BEAT_MS && ValueAnimator.areAnimatorsEnabled()
            val grow = 6 * d + if (beating) 7 * d * sin((t % BEAT_MS) / BEAT_MS.toFloat() * Math.PI).toFloat() else 0f
            box.set(z.left - grow, z.top - grow, z.right + grow, z.bottom + grow)
            // Au bord de l'écran, l'anneau reste visible en entier
            box.intersect(3 * d, 3 * d, at[0] + width - 3 * d, at[1] + height - 3 * d)
            val r = minOf(16 * d, box.height() / 2)
            card?.let { arrow(canvas, it) }
            canvas.drawRoundRect(box, r, r, glow); canvas.drawRoundRect(box, r, r, edge); canvas.drawRoundRect(box, r, r, line)
            if (beating) postInvalidateOnAnimation()
        }

        /** Une pointe au bord de la carte, tournée vers l'anneau ; un trait les relie si l'anneau est loin. */
        private fun arrow(canvas: Canvas, c: RectF) {
            val s = 9 * d
            val x = box.centerX().coerceIn(c.left + 28 * d, c.right - 28 * d)
            val y = box.centerY().coerceIn(c.top + 28 * d, maxOf(c.top + 28 * d, c.bottom - 28 * d))
            if (linked && maxOf(c.top - box.bottom, box.top - c.bottom) > 48 * d) {
                val from = if (c.top > box.bottom) c.top else c.bottom
                val to = if (c.top > box.bottom) box.bottom else box.top
                // Tout droit, dès que l'anneau est en face
                val end = x.coerceIn(minOf(box.left + 16 * d, box.centerX()), maxOf(box.right - 16 * d, box.centerX()))
                canvas.drawLine(x, from, end, to, edge); canvas.drawLine(x, from, end, to, line)
            }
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
        const val CLEAR_MS = 250L
        const val NB = "\u00A0"
        const val BEATS = 3
        const val BEAT_MS = 900L
        const val GLOW = 36
        /** Un millimètre de la main, en dp : plus petite qu'en vrai, pour ne pas cacher l'appli. */
        const val HAND = 1.15f
        const val MOVES = 3
        const val MOVE_MS = 1900L
        const val REST_MS = 4500L
    }
}
