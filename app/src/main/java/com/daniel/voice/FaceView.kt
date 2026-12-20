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
import android.os.SystemClock
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Le visage de Daniel : une bulle lumineuse en forme de D, avec des yeux qui suivent votre visage,
 * clignent, sourient, une bouche qui parle et un halo futuriste qui réagit à la voix.
 * Tout est dessiné à la main (aucune image), 60 images par seconde.
 */
class FaceView(context: Context) : View(context) {

    enum class Mood { IDLE, LISTENING, THINKING, SPEAKING, HAPPY, SLEEPY, SURPRISED }

    // ------------------------------------------------------------------ état piloté de l'extérieur
    var mood = Mood.IDLE
        set(v) {
            if (field != v) {
                field = v; moodSince = now()
            }
        }

    /** Position du visage de l'utilisateur, de -1 à 1 (null = personne). */
    private var target: Pair<Float, Float>? = null
    private var lastFaceSeen = 0f
    private var faceAbsentSince = 0f

    /** Niveau sonore du micro (0..1). */
    var level = 0f

    /** Texte affiché en bas (ce que Daniel entend / dit). */
    var caption = ""
    var hint = ""

    /** Mode « analyse » : une lentille ronde s'ouvre (caméra arrière visible dessous). */
    var scanMode = false
    var scanLabel = ""
    val lensRect = RectF()

    var userSmiling = false
    var userLooking = false

    fun lookAt(x: Float, y: Float) {
        val t = now()
        if (t - lastFaceSeen > 5f && mood != Mood.SPEAKING) surpriseUntil = t + 0.6f // il vous « remarque »
        target = x.coerceIn(-1f, 1f) to y.coerceIn(-1f, 1f)
        lastFaceSeen = t
    }

    fun noFace() {
        if (target != null) faceAbsentSince = now()
        target = null
    }

    // ------------------------------------------------------------------ animation interne
    private val start = SystemClock.elapsedRealtime()
    private fun now() = (SystemClock.elapsedRealtime() - start) / 1000f
    private var moodSince = 0f
    private var lastFrame = 0f

    private var eyeX = 0f
    private var eyeY = 0f
    private var eyeVX = 0f
    private var eyeVY = 0f
    private var saccadeX = 0f
    private var saccadeY = 0f
    private var nextSaccade = 1f
    private var blinkStart = -10f
    private var nextBlink = 2f
    private var doubleBlink = false
    private var surpriseUntil = 0f
    private var sleep = 0f
    private var smoothLevel = 0f
    private var mouthOpen = 0f
    private val bars = FloatArray(13)

    private data class Particle(var x: Float, var y: Float, val r: Float, val speed: Float, val phase: Float)

    private val particles = List(46) {
        Particle(Random.nextFloat(), Random.nextFloat(), 0.6f + Random.nextFloat() * 1.8f, 0.004f + Random.nextFloat() * 0.012f, Random.nextFloat() * 6f)
    }

    // ------------------------------------------------------------------ peintures
    private val INDIGO = Color.rgb(91, 91, 247)
    private val CYAN = Color.rgb(34, 211, 238)
    private val NAVY = Color.rgb(14, 17, 51)
    private val NAVY2 = Color.rgb(28, 33, 96)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val head = Path()
    private val tmp = Path()
    private val rect = RectF()
    private val dp = resources.displayMetrics.density

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    /** Forme de la tête (même géométrie que le logo), en unités du logo. */
    private fun buildHead(p: Path) {
        p.reset()
        p.moveTo(136f, 150f)
        p.quadTo(136f, 112f, 174f, 112f)
        p.lineTo(276f, 112f)
        p.arcTo(RectF(132f, 112f, 420f, 400f), -90f, 180f, false)
        p.lineTo(196f, 400f)
        p.quadTo(182f, 400f, 171f, 409f)
        p.lineTo(146f, 431f)
        p.quadTo(136f, 440f, 136f, 426f)
        p.close()
    }

    private fun ease(cur: Float, target: Float, k: Float, dt: Float) = cur + (target - cur) * min(1f, k * dt)

    override fun onDraw(c: Canvas) {
        val t = now()
        val dt = (t - lastFrame).coerceIn(0.001f, 0.05f)
        lastFrame = t
        val w = width.toFloat()
        val h = height.toFloat()

        update(t, dt)

        // ---------------- fond
        fill.shader = RadialGradient(w * 0.5f, h * 0.38f, max(w, h) * 0.75f, NAVY2, NAVY, Shader.TileMode.CLAMP)
        if (scanMode) {
            tmp.reset()
            tmp.fillType = Path.FillType.EVEN_ODD
            tmp.addRect(0f, 0f, w, h, Path.Direction.CW)
            tmp.addOval(lensRect, Path.Direction.CW)
            c.drawPath(tmp, fill)
        } else c.drawRect(0f, 0f, w, h, fill)
        fill.shader = null

        // particules (étoiles qui montent doucement)
        for (p in particles) {
            p.y -= p.speed * dt * (if (mood == Mood.THINKING) 3f else 1f)
            if (p.y < -0.02f) {
                p.y = 1.02f; p.x = Random.nextFloat()
            }
            val tw = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * 1.7f + p.phase))
            fill.color = Color.argb((tw * 150).toInt(), 200, 230, 255)
            c.drawCircle(p.x * w, p.y * h, p.r * dp, fill)
        }

        if (scanMode) {
            drawLensHud(c, t)
            // petite tête au-dessus de la lentille
            val s = min(w, h) * 0.11f
            drawFace(c, t, w / 2f, lensRect.top - s * 1.25f, s)
        } else {
            val s = min(w * 0.36f, h * 0.24f)
            val cy = h * 0.40f + sin(t * 0.9f) * 6f * dp
            drawHalo(c, t, w / 2f, cy, s)
            drawFace(c, t, w / 2f, cy, s)
            drawBars(c, w / 2f, cy + s * 1.62f, s)
        }

        // ---------------- textes
        text.textSize = 20f * dp
        text.color = Color.WHITE
        val capY = if (scanMode) lensRect.bottom + 46f * dp else h * 0.80f
        drawWrapped(c, caption, w / 2f, capY, w * 0.86f, 2)
        text.textSize = 14f * dp
        text.color = Color.argb(170, 201, 205, 251)
        drawWrapped(c, if (scanMode) scanLabel else hint, w / 2f, capY + 34f * dp, w * 0.86f, 2)

        postInvalidateOnAnimation()
    }

    private fun update(t: Float, dt: Float) {
        // humeur réelle
        val sleepy = target == null && t - lastFaceSeen > 40f && mood == Mood.IDLE && !scanMode
        sleep = ease(sleep, if (sleepy) 1f else 0f, if (sleepy) 0.35f else 4f, dt)

        // regard : visage suivi, sinon petits mouvements d'yeux naturels
        if (t > nextSaccade) {
            saccadeX = (Random.nextFloat() - 0.5f) * (if (target == null) 1.2f else 0.18f)
            saccadeY = (Random.nextFloat() - 0.5f) * (if (target == null) 0.6f else 0.12f)
            nextSaccade = t + 0.8f + Random.nextFloat() * 2.6f
        }
        var tx = (target?.first ?: 0f) + saccadeX
        var ty = (target?.second ?: 0f) + saccadeY
        if (mood == Mood.THINKING) {
            tx = 0.55f + 0.1f * sin(t * 1.3f); ty = -0.7f
        }
        // ressort amorti : le regard « glisse » vers la cible
        val k = 90f
        val d = 2f * kotlin.math.sqrt(k) * 0.9f
        eyeVX += (k * (tx - eyeX) - d * eyeVX) * dt
        eyeVY += (k * (ty - eyeY) - d * eyeVY) * dt
        eyeX += eyeVX * dt
        eyeY += eyeVY * dt

        // clignements
        if (t > nextBlink) {
            blinkStart = t
            doubleBlink = Random.nextFloat() < 0.2f
            nextBlink = t + 2.2f + Random.nextFloat() * 4.2f
        }

        // niveau sonore lissé + barres
        smoothLevel = ease(smoothLevel, level, 12f, dt)
        val speaking = mood == Mood.SPEAKING
        val synth = if (speaking) (0.35f + 0.65f * abs(sin(t * 9.3f) * sin(t * 4.1f + 1f))) else 0f
        mouthOpen = ease(mouthOpen, if (speaking) synth else 0f, 18f, dt)
        for (i in bars.indices) {
            val center = 1f - abs(i - bars.size / 2f) / (bars.size / 2f)
            val src = when (mood) {
                Mood.LISTENING -> smoothLevel
                Mood.SPEAKING -> synth * 0.8f
                else -> 0.04f
            }
            val wobble = 0.55f + 0.45f * sin(t * (6f + i) + i * 1.7f)
            bars[i] = ease(bars[i], src * (0.35f + 0.65f * center) * wobble, 14f, dt)
        }
    }

    private fun blinkFactor(t: Float): Float {
        fun one(st: Float): Float {
            val p = (t - st) / 0.17f
            return if (p in 0f..1f) 1f - sin(p * Math.PI.toFloat()) else 1f
        }
        var b = one(blinkStart)
        if (doubleBlink) b = min(b, one(blinkStart + 0.24f))
        return b
    }

    private fun drawHalo(c: Canvas, t: Float, cx: Float, cy: Float, s: Float) {
        val breath = 0.5f + 0.5f * sin(t * 1.6f)
        val listen = if (mood == Mood.LISTENING) smoothLevel else 0f
        val r = s * (1.75f + 0.08f * breath + 0.35f * listen)
        fill.shader = RadialGradient(
            cx, cy, r, intArrayOf(Color.argb((90 + 70 * listen).toInt(), 34, 211, 238), Color.argb(40, 91, 91, 247), Color.TRANSPARENT),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, r, fill)
        fill.shader = null

        // anneaux HUD
        val ringR = s * 1.42f
        stroke.strokeWidth = 1.2f * dp
        stroke.color = Color.argb(45, 201, 230, 255)
        c.drawCircle(cx, cy, ringR, stroke)
        c.drawCircle(cx, cy, ringR * 1.13f, stroke)

        val speed = when (mood) {
            Mood.THINKING -> 140f; Mood.LISTENING -> 60f; Mood.SPEAKING -> 45f; else -> 18f
        }
        rect.set(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
        stroke.strokeWidth = 3f * dp
        stroke.color = Color.argb(190, 34, 211, 238)
        for (i in 0 until 3) c.drawArc(rect, t * speed + i * 120f, 38f + 10f * sin(t + i), false, stroke)
        val r2 = ringR * 1.13f
        rect.set(cx - r2, cy - r2, cx + r2, cy + r2)
        stroke.strokeWidth = 2f * dp
        stroke.color = Color.argb(150, 91, 91, 247)
        for (i in 0 until 2) c.drawArc(rect, -t * speed * 0.6f + i * 180f, 70f, false, stroke)

        // graduations
        stroke.strokeWidth = 1.4f * dp
        for (i in 0 until 60) {
            val a = Math.toRadians((i * 6f + t * 4f).toDouble())
            val r0 = ringR * 1.22f
            val r1 = r0 + (if (i % 5 == 0) 9f else 4f) * dp
            stroke.color = Color.argb(if (i % 5 == 0) 110 else 50, 201, 230, 255)
            c.drawLine(cx + (cos(a) * r0).toFloat(), cy + (sin(a) * r0).toFloat(), cx + (cos(a) * r1).toFloat(), cy + (sin(a) * r1).toFloat(), stroke)
        }

        // point en orbite quand il réfléchit
        if (mood == Mood.THINKING) {
            for (i in 0 until 3) {
                val a = t * 4f + i * 0.45f
                fill.color = Color.argb(255 - i * 70, 255, 255, 255)
                c.drawCircle(cx + cos(a) * ringR, cy + sin(a) * ringR, (5f - i) * dp, fill)
            }
        }
    }

    private fun drawFace(c: Canvas, t: Float, cx: Float, cy: Float, s: Float) {
        val k = 2f * s / 300f   // unités du logo → pixels
        val breath = 1f + 0.018f * sin(t * 1.6f)
        val surprised = t < surpriseUntil || mood == Mood.SURPRISED
        val bounce = if (t < surpriseUntil) sin((surpriseUntil - t) / 0.6f * Math.PI.toFloat()) * 0.05f else 0f

        c.save()
        c.translate(cx, cy)
        c.rotate(eyeX * 5f + sin(t * 0.7f) * 1.5f)
        c.scale(k * breath * (1f + bounce), k * breath * (1f + bounce))
        c.translate(-278f, -270f)

        buildHead(head)
        fill.shader = LinearGradient(136f, 112f, 420f, 420f, INDIGO, CYAN, Shader.TileMode.CLAMP)
        c.drawPath(head, fill)
        fill.shader = LinearGradient(0f, 112f, 0f, 300f, Color.argb(80, 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        c.drawPath(head, fill)
        fill.shader = null
        stroke.strokeWidth = 2.5f
        stroke.color = Color.argb(70, 255, 255, 255)
        c.drawPath(head, stroke)

        // ---------------- yeux
        val ox = eyeX * 16f
        val oy = eyeY * 11f
        val blink = blinkFactor(t)
        val open = (if (surprised) 1.22f else 1f) * blink * (1f - 0.88f * sleep)
        val happy = mood == Mood.HAPPY || (userSmiling && mood != Mood.THINKING)
        for (ex in floatArrayOf(226f, 306f)) {
            val x = ex + ox
            val y = 229f + oy
            if (happy && blink > 0.5f) {
                // yeux rieurs « ^ ^ »
                stroke.color = Color.WHITE
                stroke.strokeWidth = 14f
                tmp.reset()
                tmp.moveTo(x - 16f, y + 8f)
                tmp.quadTo(x, y - 18f, x + 16f, y + 8f)
                c.drawPath(tmp, stroke)
            } else {
                val eh = max(5f, 50f * open)
                // lueur
                fill.color = Color.argb(70, 200, 245, 255)
                rect.set(x - 19f, y - eh / 2f - 6f, x + 19f, y + eh / 2f + 6f)
                c.drawRoundRect(rect, 19f, 19f, fill)
                fill.color = Color.WHITE
                rect.set(x - 13f, y - eh / 2f, x + 13f, y + eh / 2f)
                c.drawRoundRect(rect, 13f, min(13f, eh / 2f), fill)
                // reflet
                if (eh > 20f) {
                    fill.color = Color.argb(120, 91, 91, 247)
                    c.drawCircle(x + 4f + eyeX * 3f, y - eh * 0.18f + eyeY * 3f, 4.5f, fill)
                }
            }
        }

        // ---------------- bouche
        val mx = 266f + ox * 0.5f
        val my = 312f + oy * 0.4f
        stroke.color = Color.WHITE
        stroke.strokeWidth = 20f
        when {
            mouthOpen > 0.06f -> {
                val mh = 10f + 34f * mouthOpen
                val mw = 64f - 14f * mouthOpen
                fill.color = Color.WHITE
                rect.set(mx - mw / 2f, my - 12f, mx + mw / 2f, my - 12f + mh)
                c.drawRoundRect(rect, mw / 2f, mh / 2f, fill)
                fill.color = Color.argb(200, 40, 50, 140)
                rect.inset(9f, 7f)
                if (rect.height() > 4f) c.drawRoundRect(rect, rect.width() / 2f, rect.height() / 2f, fill)
            }
            mood == Mood.THINKING -> {
                c.drawLine(mx - 18f, my - 2f, mx + 22f, my - 8f, stroke)
            }
            surprised -> {
                stroke.strokeWidth = 14f
                c.drawCircle(mx, my - 4f, 14f, stroke)
            }
            sleep > 0.6f -> {
                c.drawLine(mx - 20f, my, mx + 20f, my, stroke)
            }
            else -> {
                val big = if (happy) 1.25f else if (mood == Mood.LISTENING) 0.8f else 1f
                tmp.reset()
                tmp.moveTo(mx - 52f * big, my - 12f)
                tmp.quadTo(mx, my - 12f + 50f * big, mx + 52f * big, my - 12f)
                c.drawPath(tmp, stroke)
            }
        }

        // ---------------- étincelles
        val tw = 0.75f + 0.25f * sin(t * 2.3f)
        drawSparkle(c, 402f, 104f, 30f * tw, Color.WHITE)
        drawSparkle(c, 446f, 168f, 14f * (1.7f - tw), CYAN)
        if (sleep > 0.7f) {
            text.textSize = 40f
            text.color = Color.argb((180 * sleep).toInt(), 255, 255, 255)
            val zt = (t % 3f) / 3f
            c.drawText("z", 430f + zt * 30f, 120f - zt * 60f, text)
        }
        c.restore()
    }

    private fun drawSparkle(c: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        val kk = r * 0.22f
        tmp.reset()
        tmp.moveTo(cx, cy - r)
        tmp.quadTo(cx + kk, cy - kk, cx + r, cy)
        tmp.quadTo(cx + kk, cy + kk, cx, cy + r)
        tmp.quadTo(cx - kk, cy + kk, cx - r, cy)
        tmp.quadTo(cx - kk, cy - kk, cx, cy - r)
        fill.color = color
        c.drawPath(tmp, fill)
    }

    private fun drawBars(c: Canvas, cx: Float, cy: Float, s: Float) {
        val n = bars.size
        val bw = s * 0.055f
        val gap = s * 0.05f
        val total = n * bw + (n - 1) * gap
        var x = cx - total / 2f
        for (i in 0 until n) {
            val bh = max(bw, bars[i] * s * 0.7f)
            fill.shader = LinearGradient(0f, cy - bh / 2f, 0f, cy + bh / 2f, CYAN, INDIGO, Shader.TileMode.CLAMP)
            rect.set(x, cy - bh / 2f, x + bw, cy + bh / 2f)
            c.drawRoundRect(rect, bw / 2f, bw / 2f, fill)
            x += bw + gap
        }
        fill.shader = null
    }

    private fun drawLensHud(c: Canvas, t: Float) {
        val r = lensRect.width() / 2f
        val cx = lensRect.centerX()
        val cy = lensRect.centerY()
        stroke.color = Color.argb(220, 34, 211, 238)
        stroke.strokeWidth = 3f * dp
        c.drawCircle(cx, cy, r, stroke)
        rect.set(cx - r * 1.08f, cy - r * 1.08f, cx + r * 1.08f, cy + r * 1.08f)
        stroke.strokeWidth = 2f * dp
        stroke.color = Color.argb(160, 91, 91, 247)
        for (i in 0 until 4) c.drawArc(rect, t * 50f + i * 90f, 40f, false, stroke)
        // ligne de balayage
        val sy = cy - r + ((t * 0.6f) % 1f) * 2f * r
        val half = kotlin.math.sqrt(max(0f, r * r - (sy - cy) * (sy - cy)))
        fill.shader = LinearGradient(cx - half, sy, cx + half, sy,
            intArrayOf(Color.TRANSPARENT, Color.argb(200, 34, 211, 238), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        c.drawRect(cx - half, sy - 1.5f * dp, cx + half, sy + 1.5f * dp, fill)
        fill.shader = null
        // coins de visée
        stroke.color = Color.argb(200, 255, 255, 255)
        stroke.strokeWidth = 2.5f * dp
        val q = r * 0.55f
        val l = r * 0.16f
        for ((sx, sy2) in listOf(-1f to -1f, 1f to -1f, -1f to 1f, 1f to 1f)) {
            val x0 = cx + sx * q
            val y0 = cy + sy2 * q
            c.drawLine(x0, y0, x0 - sx * l, y0, stroke)
            c.drawLine(x0, y0, x0, y0 - sy2 * l, stroke)
        }
    }

    private fun drawWrapped(c: Canvas, s: String, cx: Float, y: Float, maxW: Float, maxLines: Int) {
        if (s.isBlank()) return
        val words = s.split(' ')
        val lines = mutableListOf<String>()
        var cur = ""
        for (wd in words) {
            val next = if (cur.isEmpty()) wd else "$cur $wd"
            if (text.measureText(next) > maxW && cur.isNotEmpty()) {
                lines.add(cur); cur = wd
            } else cur = next
        }
        if (cur.isNotEmpty()) lines.add(cur)
        val shown = if (lines.size > maxLines) lines.takeLast(maxLines).toMutableList().also { it[0] = "… " + it[0] } else lines
        shown.forEachIndexed { i, ln -> c.drawText(ln, cx, y + i * text.textSize * 1.3f, text) }
    }
}
