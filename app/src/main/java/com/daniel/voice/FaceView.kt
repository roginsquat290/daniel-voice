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
 * Le visage de Daniel : une visière holographique en forme de D (le logo), en verre sombre cerclé de lumière,
 * avec des yeux lumineux dont les pupilles suivent votre visage, une bouche-onde qui parle,
 * des anneaux en orbite et un sol en perspective. Il écrit aussi ce qu'il fait (étapes + temps restant).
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
    private var lastFaceSeen = -100f
    private var faceAbsentSince = 0f

    /** Niveau sonore du micro (0..1). */
    var level = 0f

    /** Place réservée aux raccourcis (en bas en portrait, à droite en paysage), en pixels. */
    var insetBottom = 0f
    var insetRight = 0f

    /** Petite ligne d'état de la commande par les yeux (« Clignements : 3/5 », détection indisponible…). */
    var eyeStatus = ""

    /** Texte de Daniel (ce qu'il entend / dit) : toute la réponse, qui défile au rythme de la voix (voir [FaceCaption]). */
    var caption: String
        get() = captionLine.text
        set(v) {
            captionLine.set(v, SystemClock.uptimeMillis(), speechRate)
            captionOffset = 0f
            captionLayout = null
            contentDescription = v
        }
    var hint = ""

    /** Vitesse de la voix (réglages), pour suivre le texte pendant qu'il est dit. */
    var speechRate = 1f

    /** La voix commence / finit de dire le texte affiché. */
    fun speechStarted() = captionLine.onSpeechStart(SystemClock.uptimeMillis())
    fun speechEnded() = captionLine.onSpeechEnd(SystemClock.uptimeMillis())

    private val captionLine = FaceCaption.Timeline()
    private var captionLayout: android.text.StaticLayout? = null
    private var captionLayoutW = 0
    private var captionOffset = 0f
    private var captionShow = 0f
    private var captionBox: FaceCaption.Box? = null
    private var lay: FaceCaption.Layout? = null
    private var captionNeedsRoom = false

    /** Mode « analyse » : une lentille ronde s'ouvre (caméra arrière visible dessous). */
    var scanMode = false
    var scanLabel = ""
    val lensRect = RectF()

    var userSmiling = false
    var userLooking = false

    /** La caméra avant fonctionne (sinon on affiche « caméra indisponible »). */
    var cameraOk = true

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

    private val seesSomeone get() = target != null || now() - lastFaceSeen < 0.6f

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
    private var orbitPhase = 0f
    private var panelShow = 0f
    private val bars = FloatArray(13)

    private data class Particle(var x: Float, var y: Float, val r: Float, val speed: Float, val phase: Float)

    private val particles = List(60) {
        Particle(Random.nextFloat(), Random.nextFloat(), 0.5f + Random.nextFloat() * 1.5f, 0.004f + Random.nextFloat() * 0.012f, Random.nextFloat() * 6f)
    }

    // ------------------------------------------------------------------ peintures
    private val INDIGO = Color.rgb(91, 91, 247)
    private val CYAN = Color.rgb(34, 211, 238)
    private val LILAC = Color.rgb(201, 205, 251)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val head = Path().also { buildHead(it) }
    private val headInner = Path()
    private val tmp = Path()
    private val rect = RectF()
    private val dp = resources.displayMetrics.density

    // Dégradés fixes (en unités du logo : calculés une seule fois)
    private val headFill = LinearGradient(140f, 110f, 420f, 430f,
        intArrayOf(Color.rgb(35, 42, 134), Color.rgb(18, 22, 80), Color.rgb(11, 30, 70)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    private val rimShader = LinearGradient(136f, 112f, 420f, 420f, Color.rgb(125, 125, 255), CYAN, Shader.TileMode.CLAMP)
    private val glossShader = LinearGradient(0f, 112f, 0f, 220f, Color.argb(34, 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
    private val eyeShader = LinearGradient(0f, -28f, 0f, 28f, Color.rgb(232, 253, 255), Color.rgb(95, 227, 245), Shader.TileMode.CLAMP)

    /** Halo doux : un disque de rayon 1 dont l'opacité s'efface vers le bord (mis à l'échelle au dessin). */
    private fun glowPaint(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(0f, 0f, 1f, intArrayOf(color, Color.argb(Color.alpha(color) / 3, Color.red(color), Color.green(color), Color.blue(color)), Color.TRANSPARENT),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
    }
    private val glowCyan = glowPaint(CYAN)
    private val glowIndigo = glowPaint(INDIGO)
    private val glowWhite = glowPaint(Color.WHITE)
    private val glowLilac = glowPaint(Color.rgb(140, 150, 255))

    private fun glow(c: Canvas, p: Paint, x: Float, y: Float, r: Float, alpha: Float) {
        if (r <= 0f || alpha <= 0f) return
        p.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
        c.save()
        c.translate(x, y)
        c.scale(r, r)
        c.drawCircle(0f, 0f, 1f, p)
        c.restore()
    }

    private var bgShader: Shader? = null
    private var bgH = 0

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
        // Contour intérieur (verre) : la tête réduite de 6 %
        val m = android.graphics.Matrix().apply { setScale(0.94f, 0.94f, 278f, 268f) }
        head.transform(m, headInner)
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

    // ------------------------------------------------------------------ dessin
    override fun onDraw(c: Canvas) {
        val t = now()
        val dt = (t - lastFrame).coerceIn(0.001f, 0.05f)
        lastFrame = t
        val fw = width.toFloat()
        val fh = height.toFloat()
        // Zone du visage : l'écran moins la place des raccourcis
        val w = (fw - insetRight).coerceAtLeast(fw * 0.4f)
        val h = (fh - insetBottom).coerceAtLeast(fh * 0.4f)

        update(t, dt)
        val showPanel = TaskStatus.active || (TaskStatus.finishedAt > 0 && SystemClock.uptimeMillis() - TaskStatus.finishedAt < 6000)
        // Une longue réponse prend la place de la carte de tâche (elle est déjà finie quand Daniel répond)
        panelShow = ease(panelShow, if (showPanel && !scanMode && !captionNeedsRoom) 1f else 0f, 7f, dt)
        val nowMs = SystemClock.uptimeMillis()
        val capAlpha = captionLine.alpha(nowMs)
        captionShow = ease(captionShow, if (capAlpha > 0f) 1f else 0f, 6f, dt)
        val placed = computeLayout(w, h, capAlpha > 0f || captionShow > 0.02f)

        // ---------------- fond : nuit bleue, aurores, sol en perspective
        if (bgShader == null || bgH != height) {
            bgShader = LinearGradient(0f, 0f, 0f, fh, Color.rgb(10, 13, 44), Color.rgb(6, 8, 24), Shader.TileMode.CLAMP); bgH = height
        }
        fill.shader = bgShader
        if (scanMode) {
            tmp.reset()
            tmp.fillType = Path.FillType.EVEN_ODD
            tmp.addRect(0f, 0f, fw, fh, Path.Direction.CW)
            tmp.addOval(lensRect, Path.Direction.CW)
            c.drawPath(tmp, fill)
        } else c.drawRect(0f, 0f, fw, fh, fill)
        fill.shader = null
        if (!scanMode) {
            glow(c, glowIndigo, w * 0.2f + sin(t * 0.2f) * 22f * dp, h * 0.22f, w * 0.8f, 0.22f)
            glow(c, glowCyan, w * 0.85f, h * 0.62f + cos(t * 0.17f) * 22f * dp, w * 0.75f, 0.13f)
            drawFloor(c, t, fw, fh)
        }

        // particules (poussière d'étoiles qui monte doucement)
        for (p in particles) {
            p.y -= p.speed * dt * (if (mood == Mood.THINKING) 3f else 1f)
            if (p.y < -0.02f) {
                p.y = 1.02f; p.x = Random.nextFloat()
            }
            val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * 1.7f + p.phase))
            fill.color = Color.argb((tw * 140).toInt(), 200, 230, 255)
            c.drawCircle(p.x * fw, p.y * fh, p.r * dp, fill)
        }

        if (scanMode) {
            drawLensHud(c, t)
            drawHead(c, t, placed.headCx, placed.headCy, placed.headS, small = true)
        } else {
            val s = placed.headS
            val baseY = placed.headCy
            drawHead(c, t, placed.headCx, baseY, s, small = false)
            if (mood == Mood.LISTENING) drawBars(c, placed.headCx, baseY + s * 1.5f, s * 0.8f)
            if (panelShow < 0.5f) drawChip(c, placed.headCx, baseY - s * 1.72f)
        }
        if (panelShow > 0.02f) drawTaskPanel(c, w)

        // ---------------- textes : zone de réponse, ligne d'état, consigne (jamais l'un sur l'autre)
        placed.box?.let { if (capAlpha > 0f) drawCaption(c, it, capAlpha * min(1f, captionShow * 1.4f), nowMs, dt) }
        captionBox = if (capAlpha > 0f) placed.box else null
        text.textSize = 13.5f * dp
        text.color = Color.argb(170, 201, 205, 251)
        drawWrapped(c, if (scanMode) scanLabel else hint, w / 2f, placed.hintTop + 13.5f * dp, w * 0.86f, 2)
        if (eyeStatus.isNotEmpty()) {
            text.textSize = 12.5f * dp
            text.color = CYAN
            drawWrapped(c, eyeStatus, w / 2f, placed.statusTop + 13f * dp, w * 0.9f, 1)
        }

        postInvalidateOnAnimation()
    }

    private var floorShader: Shader? = null
    private var floorH = 0

    private fun drawFloor(c: Canvas, t: Float, w: Float, h: Float) {
        val hz = h * 0.70f
        if (floorShader == null || floorH != height) {
            floorShader = LinearGradient(0f, hz, 0f, hz + (h - hz) * 0.45f, Color.TRANSPARENT, Color.argb(26, 34, 211, 238), Shader.TileMode.CLAMP)
            floorH = height
        }
        stroke.strokeWidth = 1.1f * dp
        // lignes fuyantes : elles naissent à l'horizon et s'affirment en se rapprochant
        stroke.shader = floorShader
        for (i in -14..14) c.drawLine(w / 2f + i * 7f * dp, hz, w / 2f + i * 95f * dp, h, stroke)
        stroke.shader = null
        // lignes horizontales qui avancent
        for (j in 0 until 14) {
            val f = (j + (t * 0.5f) % 1f) / 14f
            val y = hz + (h - hz) * f * f
            val fade = min(1f, f / 0.3f)
            stroke.color = Color.argb(((8 + 34 * f) * fade * fade).toInt(), 34, 211, 238)
            c.drawLine(0f, y, w, y, stroke)
        }
    }

    private fun drawOrbit(c: Canvas, cx: Float, cy: Float, s: Float, tiltDeg: Float, rx: Float, ry: Float, phase: Float, gp: Paint, color: Int, front: Boolean) {
        c.save()
        c.translate(cx, cy)
        c.rotate(tiltDeg)
        stroke.strokeWidth = 1.5f * dp
        stroke.color = Color.argb(85, Color.red(color), Color.green(color), Color.blue(color))
        rect.set(-rx * s, -ry * s, rx * s, ry * s)
        c.drawArc(rect, if (front) 0f else 180f, 180f, false, stroke)
        val a = ((phase % (2 * Math.PI)) + 2 * Math.PI) % (2 * Math.PI)
        val isFront = sin(a) > 0
        if (isFront == front) {
            val x = cos(a).toFloat() * rx * s
            val y = sin(a).toFloat() * ry * s
            glow(c, gp, x, y, 15f * dp, 0.9f)
            fill.color = Color.WHITE
            c.drawCircle(x, y, 3f * dp, fill)
        }
        c.restore()
    }

    private fun drawHead(c: Canvas, t: Float, cx0: Float, cy0: Float, s: Float, small: Boolean) {
        val cx = cx0 + eyeX * s * 0.07f
        val cy = cy0 + eyeY * s * 0.05f + sin(t * 1.1f) * (if (small) 2f else 5f) * dp
        val L = if (mood == Mood.LISTENING) smoothLevel else 0f

        // halo
        glow(c, glowCyan, cx, cy, s * (1.9f + 0.45f * L), 0.20f + 0.25f * L + (if (mood == Mood.SPEAKING) 0.06f * mouthOpen else 0f))
        glow(c, glowIndigo, cx, cy, s * 1.25f, 0.28f)

        // orbites (moitié arrière)
        if (!small) {
            drawOrbit(c, cx0, cy0, s, -20f, 1.55f, 0.36f, orbitPhase, glowCyan, CYAN, false)
            drawOrbit(c, cx0, cy0, s, 29f, 1.45f, 0.30f, -orbitPhase * 0.8f + 2f, glowIndigo, INDIGO, false)
        }

        val k = 2f * s / 300f
        val breath = 1f + 0.015f * sin(t * 1.6f)
        val bounce = if (t < surpriseUntil) sin((surpriseUntil - t) / 0.6f * Math.PI.toFloat()) * 0.05f else 0f
        val squeeze = 1f - abs(eyeX) * 0.05f   // la tête « tourne » un peu vers vous

        c.save()
        c.translate(cx, cy)
        c.rotate(eyeX * 3f + sin(t * 0.7f) * 1.2f)
        c.scale(k * breath * (1f + bounce) * squeeze, k * breath * (1f + bounce))
        c.translate(-278f, -270f)

        // ---- visière en verre sombre
        fill.shader = headFill
        c.drawPath(head, fill)
        c.save()
        c.clipPath(head)
        glow(c, glowLilac, 200f - eyeX * 30f, 150f, 260f, 0.35f)
        fill.shader = null
        fill.color = Color.argb(7, 255, 255, 255)
        var y = 112f
        while (y < 440f) {
            c.drawRect(130f, y, 430f, y + 2f, fill); y += 9f
        }
        // ligne de scan qui descend lentement
        val sy = 112f + ((t * 0.25f) % 1f) * 330f
        fill.color = Color.argb(22, 34, 211, 238)
        c.drawRect(130f, sy, 430f, sy + 6f, fill)
        fill.shader = glossShader
        rect.set(130f, 110f, 380f, 190f)
        c.drawOval(rect, fill)
        fill.shader = null
        c.restore()
        // contour lumineux
        stroke.shader = rimShader
        stroke.alpha = 60
        stroke.strokeWidth = 14f
        c.drawPath(head, stroke)
        stroke.alpha = 255
        stroke.strokeWidth = 5f
        c.drawPath(head, stroke)
        stroke.shader = null
        stroke.color = Color.argb(26, 255, 255, 255)
        stroke.strokeWidth = 1.5f
        c.drawPath(headInner, stroke)

        drawFeatures(c, t)

        c.restore()

        // orbites (moitié avant) et étincelles
        if (!small) {
            drawOrbit(c, cx0, cy0, s, -20f, 1.55f, 0.36f, orbitPhase, glowCyan, CYAN, true)
            drawOrbit(c, cx0, cy0, s, 29f, 1.45f, 0.30f, -orbitPhase * 0.8f + 2f, glowIndigo, INDIGO, true)
        }
        c.save()
        c.translate(cx, cy)
        c.scale(k, k)
        c.translate(-278f, -270f)
        val tw = 0.72f + 0.28f * sin(t * 2.6f)
        glow(c, glowWhite, 402f, 104f, 52f, 0.35f * tw)
        drawSparkle(c, 402f, 104f, 27f * tw, Color.WHITE)
        drawSparkle(c, 448f, 166f, 13f * (1.7f - tw), CYAN)
        if (sleep > 0.7f) {
            text.textSize = 40f
            text.color = Color.argb((180 * sleep).toInt(), 255, 255, 255)
            val zt = (t % 3f) / 3f
            c.drawText("z", 440f + zt * 30f, 130f - zt * 60f, text)
        }
        c.restore()
    }

    /** Yeux, pupilles et bouche (avec parallaxe : ils bougent plus que la visière, effet 3D). */
    private fun drawFeatures(c: Canvas, t: Float) {
        val surprised = t < surpriseUntil || mood == Mood.SURPRISED
        val happy = mood == Mood.HAPPY || (userSmiling && mood != Mood.THINKING && mood != Mood.SPEAKING)
        val ox = eyeX * 30f
        val oy = eyeY * 18f
        val blink = blinkFactor(t)
        val open = (if (surprised) 1.2f else 1f) * blink * (1f - 0.9f * sleep)
        for (ex in floatArrayOf(222f, 310f)) {
            val x = ex + ox
            val yy = 232f + oy
            glow(c, glowCyan, x, yy, 64f, 0.42f + 0.1f * sin(t * 2f))
            if (happy && blink > 0.5f) {
                stroke.color = Color.rgb(200, 250, 255)
                stroke.strokeWidth = 12f
                tmp.reset()
                tmp.moveTo(x - 18f, yy + 8f)
                tmp.quadTo(x, yy - 20f, x + 18f, yy + 8f)
                c.drawPath(tmp, stroke)
                continue
            }
            val eh = max(5f, 56f * open)
            val ew = 34f
            c.save()
            c.translate(x, yy)
            c.scale(1f, eh / 56f)
            fill.shader = eyeShader
            rect.set(-ew / 2f, -28f, ew / 2f, 28f)
            c.drawRoundRect(rect, ew / 2f, ew / 2f, fill)
            fill.shader = null
            c.restore()
            if (eh > 18f) {
                // pupille : elle vous suit
                val px = x + eyeX * 7f
                val py = yy + eyeY * min(12f, eh / 2f - 14f)
                fill.color = Color.argb(220, 18, 22, 80)
                rect.set(px - 9f, py - min(13f, eh / 2f - 3f), px + 9f, py + min(13f, eh / 2f - 3f))
                c.drawOval(rect, fill)
                fill.color = Color.WHITE
                c.drawCircle(px + 4f, py - 5f, 3.2f, fill)
            }
        }

        // ---------------- bouche
        val mx = 266f + ox * 0.7f
        val my = 318f + oy * 0.6f
        glow(c, glowCyan, mx, my, 70f, 0.22f + 0.2f * mouthOpen)
        stroke.color = Color.rgb(200, 250, 255)
        stroke.strokeWidth = 9f
        when {
            mouthOpen > 0.06f -> {
                // la voix devient une onde
                for (i in -5..5) {
                    val hh = 6f + 30f * mouthOpen * abs(sin(t * 9f + i * 1.3f)) * (1f - abs(i) / 7f)
                    fill.color = if (i % 2 == 0) Color.rgb(230, 253, 255) else Color.rgb(120, 240, 255)
                    rect.set(mx + i * 9f - 3f, my - hh / 2f, mx + i * 9f + 3f, my + hh / 2f)
                    c.drawRoundRect(rect, 3f, 3f, fill)
                }
            }
            mood == Mood.THINKING -> {
                // trois points qui pulsent
                for (i in 0..2) {
                    val a = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * 6f - i * 0.9f))
                    fill.color = Color.argb((a * 255).toInt(), 200, 250, 255)
                    c.drawCircle(mx - 18f + i * 18f, my, 5.5f, fill)
                }
            }
            surprised -> {
                stroke.strokeWidth = 8f
                c.drawCircle(mx, my - 2f, 11f, stroke)
            }
            sleep > 0.6f -> c.drawLine(mx - 18f, my, mx + 18f, my, stroke)
            else -> {
                val big = if (happy) 1.2f else if (mood == Mood.LISTENING) 0.8f else 1f
                tmp.reset()
                tmp.moveTo(mx - 40f * big, my - 8f)
                tmp.quadTo(mx, my - 8f + 34f * big, mx + 40f * big, my - 8f)
                c.drawPath(tmp, stroke)
            }
        }
    }

    /** Petite puce « je te vois » au-dessus de la tête. */
    private fun drawChip(c: Canvas, cx: Float, y: Float) {
        val seen = seesSomeone
        val label = when {
            !cameraOk -> "○  CAMÉRA INDISPONIBLE"
            seen -> "●  JE TE VOIS"
            else -> "○  JE TE CHERCHE"
        }
        text.textSize = 12f * dp
        val tw = text.measureText(label) + 28f * dp
        rect.set(cx - tw / 2f, y, cx + tw / 2f, y + 30f * dp)
        fill.color = Color.argb(16, 255, 255, 255)
        c.drawRoundRect(rect, 15f * dp, 15f * dp, fill)
        stroke.color = Color.argb(90, 34, 211, 238)
        stroke.strokeWidth = 1f * dp
        c.drawRoundRect(rect, 15f * dp, 15f * dp, stroke)
        text.color = if (seen && cameraOk) CYAN else Color.argb(180, 201, 205, 251)
        c.drawText(label, cx, y + 20f * dp, text)
    }

    /** Carte en haut : ce que fait Daniel, étape par étape, avec le temps restant. */
    private fun drawTaskPanel(c: Canvas, w: Float) {
        val steps = TaskStatus.steps.toList().takeLast(4)
        val a = panelShow
        val x = 18f * dp
        val pw = w - 36f * dp
        val y = 52f * dp - (1f - a) * 30f * dp
        val ph = (66f + steps.size * 24f + 14f) * dp
        c.save()
        c.saveLayerAlpha(0f, 0f, w, y + ph + 10f * dp, (a * 255).toInt())
        rect.set(x, y, x + pw, y + ph)
        fill.color = Color.argb(160, 20, 26, 80)
        c.drawRoundRect(rect, 20f * dp, 20f * dp, fill)
        stroke.color = Color.argb(90, 120, 140, 255)
        stroke.strokeWidth = 1f * dp
        c.drawRoundRect(rect, 20f * dp, 20f * dp, stroke)

        val left = x + 18f * dp
        val right = x + pw - 18f * dp
        text.textAlign = Paint.Align.LEFT
        text.textSize = 11f * dp
        text.color = CYAN
        c.drawText(TaskStatus.mode.label.uppercase(), left, y + 24f * dp, text)
        text.textAlign = Paint.Align.RIGHT
        text.color = LILAC
        val eta = if (TaskStatus.active) TaskStatus.remainingText() ?: TaskStatus.seconds(TaskStatus.elapsedMs())
        else "TERMINÉ · ${TaskStatus.seconds(TaskStatus.elapsedMs())}"
        c.drawText(eta, right, y + 24f * dp, text)
        text.textAlign = Paint.Align.LEFT
        text.textSize = 16f * dp
        text.color = Color.WHITE
        c.drawText(ellipsize(TaskStatus.goal, right - left), left, y + 48f * dp, text)
        text.textSize = 13.5f * dp
        steps.forEachIndexed { i, st ->
            val yy = y + (74f + i * 24f) * dp
            text.color = if (st.done) Color.argb(150, 201, 205, 251) else Color.WHITE
            c.drawText(ellipsize((if (st.done) "•  " else "›  ") + st.text, right - left), left, yy, text)
        }
        // barre de progression
        val by = y + ph - 14f * dp
        rect.set(left, by, right, by + 4f * dp)
        fill.color = Color.argb(22, 255, 255, 255)
        c.drawRoundRect(rect, 2f * dp, 2f * dp, fill)
        val p = TaskStatus.progress()
        val bw = (right - left)
        if (p != null) {
            rect.set(left, by, left + bw * p, by + 4f * dp)
        } else {
            // durée inconnue : un segment qui va et vient
            val f = (SystemClock.uptimeMillis() % 1400L) / 1400f
            rect.set(left + bw * 0.75f * f, by, left + bw * (0.25f + 0.75f * f), by + 4f * dp)
        }
        fill.color = CYAN
        c.drawRoundRect(rect, 2f * dp, 2f * dp, fill)
        text.textAlign = Paint.Align.CENTER
        c.restore()
        c.restore()
    }

    private fun ellipsize(s: String, maxW: Float): String {
        if (text.measureText(s) <= maxW) return s
        var e = s
        while (e.length > 1 && text.measureText("$e…") > maxW) e = e.dropLast(1)
        return "$e…"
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

        orbitPhase += dt * (if (mood == Mood.THINKING) 2.6f else 0.9f)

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
            fill.color = if (i % 2 == 0) CYAN else Color.rgb(125, 125, 255)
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

    private val captionPaint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val captionTextSize get() = 18f * dp
    private val captionLineH get() = captionTextSize * 1.3f
    private val captionPad get() = 14f * dp

    private fun lineCount(s: String, size: Float, maxW: Float, maxLines: Int): Int {
        if (s.isBlank()) return 0
        text.textSize = size
        var n = 1
        var cur = ""
        for (wd in s.split(' ')) {
            val next = if (cur.isEmpty()) wd else "$cur $wd"
            if (text.measureText(next) > maxW && cur.isNotEmpty()) {
                n++; cur = wd
            } else cur = next
        }
        return min(n, maxLines)
    }

    /** Placement de la tête, du texte et de la consigne ; la tête glisse doucement entre deux placements. */
    private fun computeLayout(w: Float, h: Float, withText: Boolean): FaceCaption.Layout {
        val hintLines = lineCount(if (scanMode) scanLabel else hint, 13.5f * dp, w * 0.86f, 2)
        val hintH = hintLines * 13.5f * dp * 1.3f
        val statusH = if (eyeStatus.isNotEmpty()) 20f * dp else 0f
        val panelBottom = if (panelShow > 0.02f) 52f * dp + (66f + TaskStatus.steps.size.coerceAtMost(4) * 24f + 14f) * dp + 8f * dp else 0f
        val topPad = 44f * dp + (max(44f * dp, panelBottom) - 44f * dp) * panelShow
        val lens = if (scanMode) FaceCaption.Box(lensRect.left, lensRect.top, lensRect.right, lensRect.bottom) else null
        var target = FaceCaption.layout(w, h, dp, topPad, hintH, statusH, withText, captionLineH, lens)
        var shortFit = false
        if (withText && lens == null && w <= h) {
            // Texte court : s'il tient sous la tête sans la déplacer, on garde la tête à sa place
            val still = FaceCaption.layout(w, h, dp, topPad, hintH, statusH, false, captionLineH, null)
            val needed = captionLayoutFor((w - 24f * dp - 2 * captionPad).toInt().coerceAtLeast(1)).height + 2 * captionPad
            val bottom = still.statusTop - 6f * dp
            if (still.head.b + 6f * dp <= bottom - needed) {
                target = still.copy(box = FaceCaption.Box(12f * dp, bottom - needed, w - 12f * dp, bottom)); shortFit = true
            }
        }
        captionNeedsRoom = withText && lens == null && !shortFit
        val prev = lay
        val k = 0.18f
        val out = if (prev == null || scanMode) target
        else FaceCaption.Layout(
            prev.headCx + (target.headCx - prev.headCx) * k,
            prev.headCy + (target.headCy - prev.headCy) * k,
            prev.headS + (target.headS - prev.headS) * k,
            target.box, target.statusTop, target.hintTop
        )
        lay = out
        return out
    }

    /** Zone de réponse : tout le texte, qui défile au rythme de la voix ; on peut aussi la faire défiler du doigt. */
    private fun drawCaption(c: Canvas, box: FaceCaption.Box, alpha: Float, nowMs: Long, dt: Float) {
        val innerW = (box.w - 2 * captionPad).toInt().coerceAtLeast(1)
        val layout = captionLayoutFor(innerW)
        val contentH = layout.height.toFloat()
        // Zone ajustée au texte s'il est court (calée en bas, au-dessus de la consigne)
        val boxH = min(box.h, contentH + 2 * captionPad)
        val top = box.b - boxH
        val viewH = boxH - 2 * captionPad
        if (!captionLine.autoPaused(nowMs)) {
            val idx = (captionLine.progress(nowMs) * captionLine.text.length).toInt().coerceIn(0, max(0, captionLine.text.length - 1))
            val line = layout.getLineForOffset(idx)
            val target = if (captionLine.progress(nowMs) >= 1f) FaceCaption.clampOffset(Float.MAX_VALUE, contentH, viewH)
            else FaceCaption.autoOffset(layout.getLineTop(line).toFloat(), contentH, viewH)
            captionOffset = ease(captionOffset, target, 5f, dt)
        }
        captionOffset = FaceCaption.clampOffset(captionOffset, contentH, viewH)
        captionViewH = viewH; captionContentH = contentH

        val a = (alpha * 255).toInt()
        c.saveLayerAlpha(box.l, top, box.r, box.b, a)
        rect.set(box.l, top, box.r, box.b)
        fill.color = Color.argb(175, 16, 20, 62)
        c.drawRoundRect(rect, 18f * dp, 18f * dp, fill)
        stroke.color = Color.argb(90, 34, 211, 238)
        stroke.strokeWidth = 1f * dp
        c.drawRoundRect(rect, 18f * dp, 18f * dp, stroke)
        c.save()
        c.clipRect(box.l + captionPad, top + captionPad, box.r - captionPad, box.b - captionPad)
        c.translate(box.l + captionPad, top + captionPad - captionOffset)
        layout.draw(c)
        c.restore()
        // Indicateur de défilement : il reste du texte au-dessus / en dessous
        if (contentH > viewH + 1f) {
            val trackTop = top + captionPad
            val trackH = viewH
            val thumbH = max(18f * dp, trackH * viewH / contentH)
            val thumbY = trackTop + (trackH - thumbH) * (captionOffset / (contentH - viewH))
            rect.set(box.r - 6f * dp, thumbY, box.r - 3f * dp, thumbY + thumbH)
            fill.color = Color.argb(150, 34, 211, 238)
            c.drawRoundRect(rect, 1.5f * dp, 1.5f * dp, fill)
        }
        c.restore()
    }

    private fun captionLayoutFor(innerW: Int): android.text.StaticLayout {
        captionLayout?.let { if (captionLayoutW == innerW) return it }
        captionPaint.textSize = captionTextSize
        val t = captionLine.text
        val l = android.text.StaticLayout.Builder.obtain(t, 0, t.length, captionPaint, innerW)
            .setAlignment(android.text.Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.15f)
            .setIncludePad(false)
            .build()
        captionLayout = l; captionLayoutW = innerW
        return l
    }

    private var captionViewH = 0f
    private var captionContentH = 0f
    private var dragY = 0f
    private var dragStartY = 0f
    private var dragging = false
    private var dragMoved = false

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        val box = captionBox
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                if (box != null && e.x in box.l..box.r && e.y in box.t..box.b && captionContentH > captionViewH + 1f) {
                    dragging = true; dragMoved = false
                    dragY = e.y; dragStartY = e.y
                    captionLine.onUserTouch(SystemClock.uptimeMillis())
                    return true
                }
            }
            android.view.MotionEvent.ACTION_MOVE -> if (dragging) {
                if (kotlin.math.abs(e.y - dragStartY) > 8f * dp) dragMoved = true
                captionOffset = FaceCaption.clampOffset(captionOffset - (e.y - dragY), captionContentH, captionViewH)
                dragY = e.y
                captionLine.onUserTouch(SystemClock.uptimeMillis())
                return true
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> if (dragging) {
                dragging = false
                captionLine.onUserTouch(SystemClock.uptimeMillis())
                if (!dragMoved && e.actionMasked == android.view.MotionEvent.ACTION_UP) performClick()
                return true
            }
        }
        return super.onTouchEvent(e)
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
