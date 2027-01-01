package com.pasapasdev.guidage

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.text.TextUtils
import com.pasapasdev.guidage.Demo.Glyph
import com.pasapasdev.guidage.Demo.Move
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** La main de Guidâge (brand/source/dessins.py), le bout du doigt en (0, 0) : dans un dessin, ou par-dessus l'appli ([GuideOverlay]). */
internal class HandShape {
    private val shape = Path().apply {
        moveTo(-5.6f, 5.6f); arcTo(RectF(-5.6f, 0f, 5.6f, 11.2f), 180f, 180f); lineTo(5.6f, 21f); lineTo(20f, 21f); arcTo(RectF(12f, 21f, 28f, 37f), -90f, 90f); lineTo(28f, 39f)
        arcTo(RectF(-2f, 24f, 28f, 54f), 0f, 90f); lineTo(6f, 54f); cubicTo(-1f, 54f, -6f, 51f, -9.5f, 45.5f); lineTo(-17.5f, 33f); arcTo(RectF(-18.5f, 25.15f, -8.7f, 34.95f), 142.9f, 180f); lineTo(-5.6f, 31.5f); close()
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SKIN }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = AppScreen.INK }

    fun draw(c: Canvas, size: Float) {
        c.save()
        c.scale(size, size)
        c.drawPath(shape, fill)
        line.strokeWidth = 3f; c.drawPath(shape, line)
        line.strokeWidth = 2.3f; c.drawLine(5.6f, 21f, 5.6f, 30f, line); c.drawLine(13f, 22f, 13f, 30f, line); c.drawLine(20.4f, 22f, 20.4f, 30f, line)
        c.restore()
    }

    companion object { const val SKIN = 0xFFFFF3E6.toInt() }
}

/**
 * Dessine un geste ([Demo.Scene]) à un instant donné : le téléphone vu de près ou en entier, le doigt qui arrive, touche, et ce qui se passe
 * ensuite. Toutes les mesures sont en dp, sur une scène haute de [HEIGHT]. [icon] : la vraie icône d'une appli installée. [low] : sur ce
 * téléphone, le bouton Marche est au-dessus du volume.
 */
internal class DemoPainter(private val ctx: Context, private val brand: ReadyAnswers.Brand, private val low: Boolean = false, private val icon: (String) -> Drawable? = { null }) {

    companion object {
        const val HEIGHT = 300f
        private const val WHITE = 0xFFFFFFFF.toInt()
        private const val MINT = 0xFFCFE6DA.toInt()
        private const val PINK = 0xFFFFD9C7.toInt()
        private const val SKIN = HandShape.SKIN
        private const val GREY = 0xFFE3DCCD.toInt()
        private val INK = AppScreen.INK
        private val CORAL = AppScreen.CORAL

        /** La durée d'un passage : chaque bouton touché a son temps. */
        fun length(s: Demo.Scene): Long = when (s.move) {
            Move.TAP, Move.OPEN -> 2400L * s.names.size.coerceAtLeast(1) + 500
            Move.HOLD, Move.THREE, Move.PALM, Move.PICK, Move.LINK -> 3400
            Move.KEYS, Move.COMPUTER, Move.TYPE, Move.MOUSE, Move.AIM -> 4200
            Move.DIAL -> 5200
            Move.SCROLL, Move.SLIDE, Move.SHADE -> 3000
            Move.STATUS, Move.FACE, Move.TICK, Move.RING, Move.NONE -> 2600
            else -> 2800
        }

        /** L'instant qui en dit le plus, quand rien ne doit bouger. */
        fun still(s: Demo.Scene): Float = when (s.move) {
            Move.TAP, Move.OPEN -> 0.56f / s.names.size.coerceAtLeast(1)
            Move.KEYS, Move.COMPUTER -> 0.44f
            Move.THREE, Move.PALM -> 0.34f
            Move.MOUSE -> 0.6f
            Move.AIM -> 0.8f
            Move.TYPE, Move.DIAL -> 0.66f
            else -> 0.55f
        }
    }

    private val d = ctx.resources.displayMetrics.density
    private val palm = HandShape()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val ink = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    private val box = RectF()
    private val path = Path()
    private lateinit var c: Canvas
    private var w = 0f

    /** [t] : de 0 à 1. [width] : en dp. */
    fun draw(canvas: Canvas, s: Demo.Scene, t: Float, width: Float) {
        c = canvas; w = width
        c.save()
        c.scale(d, d)
        when (s.move) {
            Move.OPEN, Move.TAP -> pages(s, t)
            Move.HOLD -> hold(s, t)
            Move.PICK -> pick(s, t)
            Move.TYPE -> type(s, t)
            Move.ENTER -> enter(s, t)
            Move.SCROLL -> scroll(s, t)
            Move.SLIDE -> slide(s, t)
            Move.SHADE -> shade(s, t)
            Move.BACK, Move.HOME -> bar(s, t)
            Move.KEYS -> keys(s, t)
            Move.THREE -> three(s, t)
            Move.PALM -> side(t)
            Move.AIM, Move.LINK -> aim(s, t)
            Move.DIAL -> dial(s, t)
            Move.STATUS, Move.FACE, Move.TICK -> chat(s, t)
            Move.RING -> call(t)
            Move.COMPUTER -> computer(s, t)
            Move.MOUSE -> mouse(t)
            Move.NONE -> emblem(t)
        }
        c.restore()
    }

    // ------------------------------------------------------------------ le temps

    private fun part(t: Float, from: Float, to: Float) = ((t - from) / (to - from)).coerceIn(0f, 1f)
    private fun ease(x: Float) = x * x * (3 - 2 * x)
    private fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k
    private fun alpha(color: Int, k: Float) = (color and 0xFFFFFF) or (((color ushr 24) * k.coerceIn(0f, 1f)).toInt() shl 24)

    // ------------------------------------------------------------------ les formes

    private fun block(l: Float, t: Float, r: Float, b: Float, round: Float, color: Int, stroke: Int = 0, thick: Float = 0f) {
        box.set(l, t, r, b)
        if (color != 0) { fill.color = color; c.drawRoundRect(box, round, round, fill) }
        if (thick > 0) { line.color = stroke; line.strokeWidth = thick; c.drawRoundRect(box, round, round, line) }
    }

    private fun dot(x: Float, y: Float, r: Float, color: Int) { fill.color = color; c.drawCircle(x, y, r, fill) }
    private fun circle(x: Float, y: Float, r: Float, color: Int, thick: Float) { line.color = color; line.strokeWidth = thick; c.drawCircle(x, y, r, line) }
    /** Un trait gris à la place d'un texte qui n'a pas d'importance. */
    private fun grey(x: Float, y: Float, width: Float, color: Int = GREY, height: Float = 9f) = block(x, y - height / 2, x + width, y + height / 2, height / 2, color)

    /** Un texte d'une ligne, centré sur [y] : il rétrécit pour tenir dans [room], puis se coupe. */
    private fun label(s: String, x: Float, y: Float, size: Float, color: Int = INK, room: Float = w, align: Paint.Align = Paint.Align.LEFT) {
        ink.textSize = size; ink.color = color; ink.textAlign = align
        while (ink.textSize > 11f && ink.measureText(s) > room) ink.textSize -= 0.5f
        val shown = if (ink.measureText(s) > room) TextUtils.ellipsize(s, ink, room, TextUtils.TruncateAt.END).toString() else s
        c.drawText(shown, x, y - (ink.ascent() + ink.descent()) / 2, ink)
    }

    private fun wide(s: String, size: Float): Float { ink.textSize = size; return ink.measureText(s) }

    /** L'anneau corail, comme sur le vrai écran. */
    private fun ring(l: Float, t: Float, r: Float, b: Float, round: Float, k: Float, beat: Float = 0f) {
        if (k <= 0f) return
        val g = 5f + 4f * sin(beat * PI).toFloat()
        block(l - g, t - g, r + g, b + g, round + g, alpha(0x30FF7A45, k))
        block(l - g, t - g, r + g, b + g, round + g, 0, alpha(CORAL, k), 4f)
    }

    /** La main, le bout du doigt en ([x], [y]). [down] : de 0 (levée) à 1 (posée). [angle] : -16, elle vient d'en bas ; -74, de la droite. */
    private fun hand(x: Float, y: Float, down: Float = 0f, size: Float = 1.5f, angle: Float = -16f) {
        c.save()
        c.translate(x, y); c.rotate(angle); c.translate(0f, (1 - down) * 7)
        palm.draw(c, size * (1.12f - 0.12f * down))
        c.restore()
    }

    /** Tout en bas de l'écran, la main vient du côté : posée dessous, elle sortirait du dessin. */
    private fun low(x: Float, y: Float, u: Float) {
        val come = ease(part(u, 0.12f, 0.48f)); val go = ease(part(u, 0.84f, 1f))
        wave(x, y, part(u, 0.56f, 0.86f))
        hand(mix(w + 40, x + 4, come) + 60 * go, mix(y - 40, y, come), part(u, 0.48f, 0.56f) - part(u, 0.66f, 0.74f), angle = -66f)
    }

    /** Ce que fait le doigt en touchant : un cercle qui s'ouvre. */
    private fun wave(x: Float, y: Float, k: Float) { if (k > 0f && k < 1f) circle(x, y, 8 + 26 * k, alpha(CORAL, 1 - k), 4f) }

    /** Un doigt seul, la pointe en ([x], [y]). [angle] 0 : il pointe vers le haut ; -90 : vers la gauche. */
    private fun finger(x: Float, y: Float, angle: Float, long: Float, thick: Float = 27f) {
        c.save()
        c.translate(x, y); c.rotate(angle)
        block(-thick / 2, 0f, thick / 2, long, thick / 2, SKIN, INK, 3f)
        // L'ongle
        block(-thick * 0.24f, 5f, thick * 0.24f, 19f, thick * 0.2f, PINK)
        c.restore()
    }

    private fun arrow(x0: Float, y0: Float, x1: Float, y1: Float, k: Float) {
        if (k <= 0f) return
        line.color = alpha(CORAL, k); line.strokeWidth = 6f
        c.drawLine(x0, y0, x1, y1, line)
        val n = max(abs(x1 - x0), abs(y1 - y0)); val ux = (x1 - x0) / n; val uy = (y1 - y0) / n
        path.rewind()
        path.moveTo(x1 - ux * 14 - uy * 12, y1 - uy * 14 + ux * 12); path.lineTo(x1, y1); path.lineTo(x1 - ux * 14 + uy * 12, y1 - uy * 14 - ux * 12)
        c.drawPath(path, line)
    }

    /** Une photo : du ciel, un soleil, deux collines. */
    private fun picture(l: Float, t: Float, r: Float, b: Float, round: Float) {
        c.save()
        path.rewind(); path.addRoundRect(RectF(l, t, r, b), round, round, Path.Direction.CW); c.clipPath(path)
        val tall = b - t; val large = r - l
        fill.color = MINT; c.drawRect(l, t, r, b, fill)
        dot(l + large * 0.7f, t + tall * 0.27f, min(large, tall) * 0.13f, AppScreen.PEACH)
        fill.color = 0xFF7FB79E.toInt(); c.drawOval(l - large * 0.5f, t + tall * 0.52f, l + large * 0.8f, b + tall * 0.6f, fill)
        fill.color = AppScreen.GREEN; c.drawOval(l + large * 0.2f, t + tall * 0.64f, r + large * 0.6f, b + tall * 0.7f, fill)
        c.restore()
    }

    /** Les icônes des boutons, d'un seul trait. */
    private fun glyph(g: Glyph, x: Float, y: Float, size: Float, color: Int = INK) {
        c.save()
        c.translate(x - size / 2, y - size / 2); c.scale(size / 24, size / 24)
        line.color = color; line.strokeWidth = 2.6f; fill.color = color
        fun go(vararg p: Float) { path.rewind(); path.moveTo(p[0], p[1]); for (i in 2 until p.size step 2) path.lineTo(p[i], p[i + 1]); c.drawPath(path, line) }
        when (g) {
            Glyph.DOTS -> for (k in 0..2) c.drawCircle(12f, 5f + 7 * k, 2.1f, fill)
            Glyph.BARS -> { go(4f, 6f, 20f, 6f); go(4f, 12f, 20f, 12f); go(4f, 18f, 20f, 18f) }
            Glyph.PLUS -> { go(12f, 4f, 12f, 20f); go(4f, 12f, 20f, 12f) }
            Glyph.CROSS -> { go(6f, 6f, 18f, 18f); go(18f, 6f, 6f, 18f) }
            Glyph.CHECK -> go(4f, 13f, 9.5f, 18.5f, 20f, 7f)
            Glyph.ARROW -> { go(4f, 12f, 20f, 12f); go(13f, 5f, 20f, 12f, 13f, 19f) }
            Glyph.SEARCH -> { c.drawCircle(10.5f, 10.5f, 6.2f, line); go(15.2f, 15.2f, 20.5f, 20.5f) }
            Glyph.SEND -> { path.rewind(); path.moveTo(3f, 4f); path.lineTo(22f, 12f); path.lineTo(3f, 20f); path.lineTo(6.5f, 12f); path.close(); c.drawPath(path, fill) }
            Glyph.CLIP -> {
                line.strokeWidth = 2.1f
                path.rewind(); path.moveTo(17.5f, 7f); path.lineTo(17.5f, 16.5f); path.cubicTo(17.5f, 24f, 6.5f, 24f, 6.5f, 16.5f); path.lineTo(6.5f, 6f); path.cubicTo(6.5f, 0.6f, 14f, 0.6f, 14f, 6f); path.lineTo(14f, 15.5f)
                path.cubicTo(14f, 18.4f, 10f, 18.4f, 10f, 15.5f); path.lineTo(10f, 7.5f)
                c.rotate(38f, 12f, 12f); c.drawPath(path, line)
            }
            Glyph.BIN -> { go(4f, 7f, 20f, 7f); go(9.5f, 7f, 10f, 4f, 14f, 4f, 14.5f, 7f); go(6.5f, 7f, 7.5f, 20.5f, 16.5f, 20.5f, 17.5f, 7f); go(10.5f, 11f, 10.5f, 16.5f); go(13.5f, 11f, 13.5f, 16.5f) }
            Glyph.PEN -> { go(5f, 19f, 5.8f, 15f, 16f, 4.8f, 19.2f, 8f, 9f, 18.2f, 5f, 19f) }
            Glyph.PIN -> { go(8f, 3.5f, 16f, 3.5f); go(9.5f, 3.5f, 9f, 10f, 6f, 13.5f, 18f, 13.5f, 15f, 10f, 14.5f, 3.5f); go(12f, 13.5f, 12f, 21f) }
            Glyph.BOX -> { go(4f, 8f, 4f, 20f, 20f, 20f, 20f, 8f); go(3f, 4f, 21f, 4f, 20f, 8f, 4f, 8f, 3f, 4f); go(12f, 11f, 12f, 16.5f); go(9.5f, 14f, 12f, 16.5f, 14.5f, 14f) }
            Glyph.CAMERA, Glyph.IMAGE -> {
                c.drawRoundRect(3f, 6.5f, 21f, 19.5f, 3f, 3f, line)
                if (g == Glyph.CAMERA) { c.drawCircle(12f, 13f, 3.4f, line); go(9f, 6.5f, 10f, 4f, 14f, 4f, 15f, 6.5f) } else { go(5f, 17f, 10f, 12f, 13f, 15f, 15.5f, 12.8f, 19f, 16.5f) }
            }
            Glyph.VIDEO -> { c.drawRoundRect(3f, 6.5f, 15.5f, 17.5f, 2.5f, 2.5f, line); go(15.5f, 11f, 21f, 7.5f, 21f, 16.5f, 15.5f, 13f) }
            Glyph.PHONE -> {
                path.rewind(); path.moveTo(7f, 3.8f); path.lineTo(10f, 8.6f); path.lineTo(8.2f, 11f); path.cubicTo(9.4f, 13.4f, 10.8f, 14.8f, 13f, 15.8f); path.lineTo(15.4f, 14f); path.lineTo(20.2f, 17f); path.lineTo(18.6f, 20.4f)
                path.cubicTo(10.5f, 20.6f, 3.4f, 13.4f, 3.8f, 5.4f); path.close(); c.drawPath(path, fill)
            }
            Glyph.MIC -> { c.drawRoundRect(9f, 3f, 15f, 14f, 3f, 3f, fill); path.rewind(); path.moveTo(5.5f, 11.5f); path.cubicTo(5.5f, 20f, 18.5f, 20f, 18.5f, 11.5f); c.drawPath(path, line); go(12f, 18f, 12f, 21.5f) }
            Glyph.FACE -> { c.drawCircle(12f, 8.5f, 4f, line); path.rewind(); path.moveTo(4.5f, 20.5f); path.cubicTo(5.5f, 12.5f, 18.5f, 12.5f, 19.5f, 20.5f); c.drawPath(path, line) }
        }
        c.restore()
    }

    // ------------------------------------------------------------------ le téléphone

    /** L'écran vu de près : le haut du téléphone, ou le bas. [then] dessine dedans. */
    private fun near(bottom: Boolean = false, dark: Boolean = false, then: (RectF) -> Unit): RectF {
        val l = w / 2 - 146; val r = w / 2 + 146
        val t = if (bottom) -60f else 6f; val b = if (bottom) HEIGHT - 6 else HEIGHT + 60
        block(l, t, r, b, 36f, INK)
        block(l + 7, t + 7, r - 7, b - 7, 29f, if (dark) AppScreen.NIGHT_FIELD else WHITE)
        c.save()
        path.rewind(); path.addRoundRect(RectF(l + 7, t + 7, r - 7, b - 7), 29f, 29f, Path.Direction.CW); c.clipPath(path)
        val screen = RectF(l + 7, max(t + 7, 0f), r - 7, min(b - 7, HEIGHT))
        then(screen)
        c.restore()
        if (!bottom) dot(w / 2, 24f, 4.5f, INK)
        return screen
    }

    /** Le téléphone en entier, centré sur [x]. */
    private fun whole(x: Float, then: (RectF) -> Unit) {
        val l = x - 73; val r = x + 73; val t = 8f; val b = HEIGHT - 8
        block(l, t, r, b, 25f, INK)
        block(l + 6, t + 6, r - 6, b - 6, 19f, WHITE)
        c.save()
        path.rewind(); path.addRoundRect(RectF(l + 6, t + 6, r - 6, b - 6), 19f, 19f, Path.Direction.CW); c.clipPath(path)
        then(RectF(l + 6, t + 6, r - 6, b - 6))
        c.restore()
        dot(x, t + 16, 3.5f, INK)
    }

    private val rows = floatArrayOf(66f, 130f, 194f, 258f)
    private fun placeholder(s: RectF, y: Float, dx: Float = 0f, wide: Float = 130f, head: Boolean = false) {
        block(s.left + 14 + dx, y, s.right - 14 + dx, y + 54, 16f, AppScreen.FIELD)
        if (head) dot(s.left + 42 + dx, y + 27, 15f, GREY)
        grey(s.left + (if (head) 68 else 32) + dx, y + 27, wide, GREY)
    }

    // ------------------------------------------------------------------ toucher

    /** Un bouton après l'autre : la page glisse, la suivante arrive. */
    private fun pages(s: Demo.Scene, t: Float) {
        val n = s.names.size.coerceAtLeast(1)
        val end = 1 - 500f / length(s)
        val at = min(t / end * n, n - 0.001f)
        val k = at.toInt()
        val u = if (t >= end) 1f else at - k
        val corner = s.at.isNotEmpty() && n == 1
        val sign = s.glyph?.takeIf { n == 1 && s.move == Move.TAP }
        when {
            k == 0 && s.move == Move.OPEN -> home(s.names[0], u)
            sign != null || corner -> spot(s, sign, u)
            else -> near { scr -> page(scr, s.names.getOrElse(k) { "" }, if (k % 2 == 0) 1 else 2, mix(scr.width(), 0f, if (k == 0) 1f else ease(part(u, 0f, 0.14f))) - scr.width() * 0.3f * (if (k < n - 1) ease(part(u, 0.9f, 1f)) else 0f), u) }
        }
    }

    private fun page(scr: RectF, name: String, row: Int, dx: Float, u: Float) {
        grey(scr.left + 20 + dx, 46f, 96f, MINT, 12f)
        for (i in rows.indices) if (i != row) placeholder(scr, rows[i], dx, if (i % 2 == 0) 150f else 110f)
        val y = rows[row]
        val done = part(u, 0.58f, 0.66f)
        block(scr.left + 14 + dx, y, scr.right - 14 + dx, y + 54, 16f, if (done > 0) PINK else AppScreen.FIELD)
        ring(scr.left + 18 + dx, y + 4, scr.right - 18 + dx, y + 50, 12f, part(u, 0.1f, 0.2f), part(u, 0.58f, 0.8f))
        label(name, scr.left + 32 + dx, y + 27, 19f, room = scr.width() - 64)
        touch(scr.right - 62 + dx, y + 34, u)
    }

    /** Le doigt arrive d'en bas, touche, et s'en va. */
    private fun touch(x: Float, y: Float, u: Float) {
        val come = ease(part(u, 0.12f, 0.48f)); val go = ease(part(u, 0.84f, 1f))
        wave(x, y, part(u, 0.56f, 0.86f))
        hand(mix(w / 2 + 120, x, come), mix(HEIGHT + 20, y, come) + 40 * go, part(u, 0.48f, 0.56f) - part(u, 0.66f, 0.74f))
    }

    /** Un bouton dans un coin, avec son icône ou son nom : « En bas à droite, touche le trombone ». */
    private fun spot(s: Demo.Scene, sign: Glyph?, u: Float) {
        val below = "bas" in s.at || s.at.isEmpty() && sign in setOf(Glyph.SEND, Glyph.MIC)
        val name = s.names.firstOrNull().orEmpty()
        val half = if (sign != null) 24f else min(wide(name, 18f) / 2 + 18, 112f)
        val y = if (below) HEIGHT - 55 else 62f
        val x = when { "gauche" in s.at -> w / 2 - 121 + half; "droite" in s.at || sign != null && s.at.isEmpty() -> w / 2 + 121 - half; else -> w / 2 }
        near(below) { scr ->
            // Le reste de la page : des lignes, et la barre où l'on écrit
            if (below) {
                for (i in 0..2) placeholder(scr, 14f + 62 * i, wide = if (i % 2 == 0) 150f else 110f, head = true)
                if (sign != null && "droite" in s.at) block(scr.left + 14, y - 22, x - half - 12, y + 22, 22f, AppScreen.FIELD)
            } else {
                if ("gauche" !in s.at) grey(scr.left + 20, y, 90f, MINT, 12f) else grey(x + half + 16, y, 120f, MINT, 12f)
                for (i in 1..3) placeholder(scr, rows[i] - 12, wide = if (i % 2 == 0) 150f else 110f)
            }
            block(x - half, y - 24, x + half, y + 24, 24f, if (u > 0.58f) PINK else AppScreen.FIELD)
            ring(x - half + 2, y - 22, x + half - 2, y + 22, 22f, part(u, 0.1f, 0.2f), part(u, 0.58f, 0.8f))
            if (sign != null) glyph(sign, x, y, 27f) else label(name, x, y, 18f, room = half * 2 - 24, align = Paint.Align.CENTER)
            if (!below) touch(x + 4, y + 8, u)
        }
        if (below) low(x, y, u)
    }

    /** L'écran d'accueil du téléphone, et l'appli à ouvrir. */
    private fun home(app: String, u: Float) = near { scr ->
        val cell = scr.width() / 4
        val image = icon(app)
        for (row in 0..2) for (col in 0..3) {
            val x = scr.left + cell * (col + 0.5f); val y = 78f + row * 84
            if (row == 1 && col == 2) continue
            block(x - 22, y - 22, x + 22, y + 22, 14f, listOf(MINT, GREY, PINK)[(row * 2 + col) % 3])
            grey(x - 16, y + 36, 32f, GREY, 7f)
        }
        val x = scr.left + cell * 2.5f; val y = 78f + 84
        if (image != null) { image.setBounds((x - 25).toInt(), (y - 25).toInt(), (x + 25).toInt(), (y + 25).toInt()); image.draw(c) }
        else { block(x - 25, y - 25, x + 25, y + 25, 15f, AppScreen.GREEN); label(app.take(1).uppercase(), x, y, 26f, WHITE, align = Paint.Align.CENTER) }
        label(app, x, y + 40, 15f, room = cell + 26, align = Paint.Align.CENTER)
        val half = max(32f, min(wide(app, 15f), cell + 26) / 2 + 3)
        ring(x - half, y - 30, x + half, y + 50, 16f, part(u, 0.1f, 0.2f), part(u, 0.58f, 0.8f))
        val open = ease(part(u, 0.78f, 0.95f))
        if (open > 0) {
            block(mix(x - 25, scr.left, open), mix(y - 25, scr.top, open), mix(x + 25, scr.right, open), mix(y + 25, scr.bottom + 30, open), mix(15f, 0f, open), WHITE)
            if (open > 0.6f) { label(app, scr.left + 22, 52f, 20f, alpha(INK, part(open, 0.6f, 1f)), room = scr.width() - 44); for (i in 1..3) placeholder(scr, rows[i] - 30, wide = if (i % 2 == 0) 150f else 110f) }
        }
        touch(x + 10, y + 12, u)
    }

    private fun hold(s: Demo.Scene, t: Float) {
        val sign = s.glyph?.takeIf { "bas" in s.at || it == Glyph.MIC }
        val name = s.names.firstOrNull().orEmpty()
        val held = part(t, 0.36f, 0.82f)
        val x = if (sign != null) w / 2 + 97 else w / 2 + 55; val y = if (sign != null) HEIGHT - 55 else rows[1] + 30
        near(sign != null) { scr ->
            if (sign != null) {
                for (i in 0..2) placeholder(scr, 14f + 62 * i, wide = if (i % 2 == 0) 150f else 110f, head = true)
                block(scr.left + 14, y - 22, x - 36, y + 22, 22f, AppScreen.FIELD)
                block(x - 24, y - 24, x + 24, y + 24, 24f, if (held > 0) PINK else AppScreen.FIELD)
                glyph(sign, x, y, 27f)
                ring(x - 22, y - 22, x + 22, y + 22, 22f, part(t, 0.04f, 0.12f))
            } else {
                grey(scr.left + 20, 46f, 96f, MINT, 12f)
                for (i in rows.indices) if (i != 1) placeholder(scr, rows[i], wide = if (i % 2 == 0) 110f else 150f, head = name.isEmpty())
                block(scr.left + 14, rows[1], scr.right - 14, rows[1] + 54, 16f, if (held > 0) PINK else AppScreen.FIELD)
                if (name.isEmpty()) { dot(scr.left + 42, rows[1] + 27, 15f, MINT); grey(scr.left + 68, rows[1] + 27, 100f, MINT) } else label(name, scr.left + 32, rows[1] + 27, 19f, room = scr.width() - 64)
                ring(scr.left + 18, rows[1] + 4, scr.right - 18, rows[1] + 50, 12f, part(t, 0.04f, 0.12f))
            }
        }
        val down = part(t, 0.28f, 0.34f) - part(t, 0.84f, 0.88f)
        val come = ease(part(t, 0.06f, 0.28f)); val go = ease(part(t, 0.86f, 1f))
        if (sign != null) hand(mix(w + 40, x + 4, come) + 60 * go, mix(y - 40, y, come), down, angle = -66f) else hand(mix(w / 2 + 110, x, come), mix(HEIGHT + 20, y, come) + 40 * go, down)
        // Le temps qui passe, autour du doigt
        if (held > 0 && go == 0f) { box.set(x - 27, y - 27, x + 27, y + 27); circle(x, y, 27f, alpha(WHITE, 0.9f), 9f); line.color = CORAL; line.strokeWidth = 7f; c.drawArc(box, -90f, 360 * held, false, line) }
    }

    /** La personne choisit elle-même : le doigt passe sur plusieurs lignes, puis en touche une. */
    private fun pick(s: Demo.Scene, t: Float) = near { scr ->
        grey(scr.left + 20, 46f, 96f, MINT, 12f)
        val chosen = part(t, 0.66f, 0.72f)
        if (s.pictures) {
            val side = (scr.width() - 40) / 3
            for (row in 0..2) for (col in 0..2) {
                val l = scr.left + 14 + col * (side + 6); val y = 68f + row * (side + 6)
                picture(l, y, l + side, y + side, 10f)
                if (row == 1 && col == 1) ring(l + 4, y + 4, l + side - 4, y + side - 4, 8f, chosen, part(t, 0.7f, 0.9f))
            }
        } else for (i in rows.indices) {
            placeholder(scr, rows[i], wide = floatArrayOf(120f, 90f, 140f, 110f)[i], head = true)
            if (i == 1) ring(scr.left + 18, rows[i] + 4, scr.right - 18, rows[i] + 50, 12f, chosen, part(t, 0.7f, 0.9f))
        }
        val y1 = rows[0] + 30; val y2 = rows[2] + 30; val y3 = rows[1] + 30
        val a = ease(part(t, 0.05f, 0.25f)); val b = ease(part(t, 0.28f, 0.44f)); val e = ease(part(t, 0.48f, 0.62f)); val go = ease(part(t, 0.9f, 1f))
        val x = if (s.pictures) w / 2 + 10 else scr.right - 84
        wave(x, y3, part(t, 0.68f, 0.92f))
        hand(mix(w / 2 + 110, x, a), mix(mix(mix(HEIGHT + 20, y1, a), y2, b), y3, e) + 40 * go, part(t, 0.62f, 0.68f) - part(t, 0.78f, 0.84f))
    }

    // ------------------------------------------------------------------ écrire

    private val typed = intArrayOf(12, 4, 21, 8, 17, 2, 14, 24, 6, 19)

    /** Un clavier. [hit] : la touche enfoncée, ou -1. [key] : ce que porte la touche qui valide. Rend le centre de chaque touche. */
    private fun keyboard(scr: RectF, top: Float, hit: Int, key: Glyph? = null): Pair<Float, Float> {
        fill.color = AppScreen.FIELD; c.drawRect(scr.left, top, scr.right, HEIGHT + 60, fill)
        val kw = (scr.width() - 11 * 4) / 10; val kh = 29f
        var i = 0
        var found = scr.right - 30 to top + 8 + 3 * (kh + 5) + kh / 2
        for ((row, n) in listOf(10, 9, 7).withIndex()) for (k in 0 until n) {
            val l = scr.left + 4 + (10 - n) * (kw + 4) / 2 + k * (kw + 4); val y = top + 8 + row * (kh + 5)
            block(l, y, l + kw, y + kh, 6f, if (i == hit) PINK else WHITE)
            if (i == hit) found = l + kw / 2 to y + kh / 2
            i++
        }
        val y = top + 8 + 3 * (kh + 5)
        block(scr.left + 62, y, scr.right - 62, y + kh, 6f, WHITE)
        block(scr.left + 4, y, scr.left + 56, y + kh, 6f, GREY)
        block(scr.right - 56, y, scr.right - 4, y + kh, 14f, AppScreen.GREEN)
        glyph(key ?: Glyph.ARROW, scr.right - 30, y + kh / 2, 20f, WHITE)
        return found
    }

    private fun type(s: Demo.Scene, t: Float) = near(bottom = true) { scr ->
        val name = s.names.firstOrNull().orEmpty()
        val top = HEIGHT - 6 - 7 - 144
        if (name.isNotEmpty()) label(name, scr.left + 18, 26f, 17f, AppScreen.SOFT, room = scr.width() - 36) else grey(scr.left + 20, 26f, 96f, MINT, 12f)
        val k = part(t, 0.16f, 0.84f)
        val many = typed.size
        val step = (k * many).toInt().coerceAtMost(many - 1)
        val within = k * many - step
        block(scr.left + 14, 46f, scr.right - 14, 104f, 16f, AppScreen.FIELD)
        ring(scr.left + 18, 50f, scr.right - 18, 100f, 12f, part(t, 0f, 0.08f))
        val from = scr.left + 32
        val end: Float
        if (s.text.isNotEmpty() && !s.hidden) {
            val said = s.text.take((s.text.length * k).toInt().coerceAtLeast(0))
            label(said, from, 75f, 21f, room = scr.width() - 70)
            end = from + min(wide(said, 21f), scr.width() - 70)
        } else {
            // Ce que la personne écrit ne se devine pas : des points pour un mot de passe, des traits pour le reste
            val n = (k * many).toInt()
            if (s.hidden) for (i in 0 until n) dot(from + 6 + i * 19, 75f, 5.5f, INK)
            else { grey(from, 75f, min(n, 4) * 17f, INK, 11f); if (n > 4) grey(from + 4 * 17 + 9, 75f, (n - 4) * 17f, INK, 11f) }
            end = from + n * (if (s.hidden) 19f else 17f) + (if (!s.hidden && n > 4) 9 else 0)
        }
        if ((t * 9).toInt() % 2 == 0) block(end + 4, 60f, end + 7, 90f, 1.5f, CORAL)
        val busy = k > 0f && k < 1f
        val (x, y) = keyboard(scr, top, if (busy && within > 0.35f) typed[step] else -1).let { if (busy) keyAt(scr, top, typed[step]) else if (k >= 1f) keyAt(scr, top, typed[many - 1]) else scr.right - 60 to HEIGHT + 20 }
        val (px, py) = if (busy && step > 0) keyAt(scr, top, typed[step - 1]) else x to y
        val m = if (busy) ease(part(within, 0f, 0.35f)) else 1f
        val away = ease(part(t, 0.88f, 1f)); val come = ease(part(t, 0.06f, 0.16f))
        hand(mix(px, x, m), mix(HEIGHT + 30, mix(py, y, m) + 4, come) + 90 * away, if (busy && within > 0.35f && within < 0.8f) 1f else 0.3f, 1.25f)
    }

    private fun keyAt(scr: RectF, top: Float, key: Int): Pair<Float, Float> {
        val kw = (scr.width() - 11 * 4) / 10
        val (row, col, n) = when { key < 10 -> Triple(0, key, 10); key < 19 -> Triple(1, key - 10, 9); else -> Triple(2, key - 19, 7) }
        return scr.left + 4 + (10 - n) * (kw + 4) / 2 + col * (kw + 4) + kw / 2 to top + 8 + row * 34f + 14
    }

    private fun enter(s: Demo.Scene, t: Float) {
        val top = HEIGHT - 6 - 7 - 144; val x = w / 2 + 109; val y = top + 8 + 3 * 34f + 14.5f
        near(bottom = true) { scr ->
            block(scr.left + 14, 46f, scr.right - 14, 104f, 16f, AppScreen.FIELD)
            grey(scr.left + 32, 75f, 70f, INK, 11f); grey(scr.left + 112, 75f, 50f, INK, 11f)
            keyboard(scr, top, -1, s.glyph ?: Glyph.ARROW)
            ring(x - 24, y - 12, x + 24, y + 12, 12f, part(t, 0.06f, 0.14f), part(t, 0.56f, 0.8f))
        }
        low(x, y, t)
    }

    // ------------------------------------------------------------------ glisser

    private fun scroll(s: Demo.Scene, t: Float) = near { scr ->
        val up = s.dir == "up"
        val name = s.names.firstOrNull().orEmpty()
        // Deux passages du doigt, puis ce que l'on cherche apparaît
        val one = ease(part(t, 0.12f, 0.36f)); val two = ease(part(t, 0.48f, 0.72f))
        val gone = (one + two) * 150 * (if (up) -1 else 1)
        val target = if (up) -3 else 6
        for (i in -5..9) {
            val y = rows[0] + i * 64 - gone
            if (y > HEIGHT || y < 40) continue
            if (i == target && name.isNotEmpty()) {
                block(scr.left + 14, y, scr.right - 14, y + 54, 16f, AppScreen.FIELD)
                label(name, scr.left + 32, y + 27, 19f, room = scr.width() - 64)
                ring(scr.left + 18, y + 4, scr.right - 18, y + 50, 12f, part(t, 0.74f, 0.8f), part(t, 0.8f, 0.96f))
            } else placeholder(scr, y, wide = if (i % 2 == 0) 150f else 110f)
        }
        fill.color = WHITE; c.drawRect(scr.left, 0f, scr.right, 60f, fill); grey(scr.left + 20, 46f, 96f, MINT, 12f)
        val x = scr.right - 70
        val from = if (up) 96f else 226f; val to = if (up) 226f else 96f
        for (k in listOf(part(t, 0.06f, 0.42f), part(t, 0.42f, 0.78f))) if (k > 0f && k < 1f) {
            val m = ease(part(k, 0.16f, 0.84f)); val y = mix(from, to, m)
            arrow(x, from, x, mix(from, to, max(m, 0.2f)), 0.55f * (1 - part(k, 0.84f, 1f)))
            hand(x, y, part(k, 0f, 0.16f) - part(k, 0.84f, 1f))
        }
    }

    private fun slide(s: Demo.Scene, t: Float) = whole(w / 2) { scr ->
        picture(scr.left, scr.top, scr.right, scr.bottom, 0f)
    }.also {
        val k = ease(part(t, 0.24f, 0.68f))
        val (x0, y0, x1, y1) = when (s.dir) { "up" -> floatArrayOf(0f, 70f, 0f, -60f); "left" -> floatArrayOf(60f, 0f, -50f, 0f); "right" -> floatArrayOf(-50f, 0f, 60f, 0f); else -> floatArrayOf(0f, -60f, 0f, 70f) }
        val cx = w / 2; val cy = HEIGHT / 2
        arrow(cx + x0, cy + y0, cx + mix(x0, x1, max(k, 0.15f)), cy + mix(y0, y1, max(k, 0.15f)), part(t, 0.2f, 0.28f) * (1 - part(t, 0.8f, 0.92f)))
        hand(cx + mix(x0, x1, k), cy + mix(y0, y1, k) + 30 * (1 - ease(part(t, 0.06f, 0.2f))), part(t, 0.16f, 0.22f) - part(t, 0.72f, 0.8f))
    }

    /** Le volet qui descend du haut de l'écran. */
    private fun shade(s: Demo.Scene, t: Float) {
        val k = ease(part(t, 0.24f, 0.62f))
        val y = mix(18f, 168f, k)
        whole(w / 2) { scr ->
            for (row in 0..3) for (col in 0..2) { val x = scr.left + 26 + col * 41f; val ty = 70f + row * 54; block(x - 15, ty - 15, x + 15, ty + 15, 10f, listOf(MINT, GREY, PINK)[(row + col) % 3]) }
            if (k > 0) {
                block(scr.left, scr.top - 20, scr.right, y + 12, 16f, AppScreen.NIGHT_FIELD)
                c.save(); c.clipRect(scr.left, scr.top, scr.right, y + 6)
                for (row in 0..1) for (col in 0..2) { val x = scr.left + 26 + col * 41f; dot(x, 50f + row * 40, 13f, if ((row + col) % 2 == 0) CORAL else AppScreen.NIGHT_STROKE) }
                for (i in 0..1) block(scr.left + 10, 116f + i * 30, scr.right - 10, 140f + i * 30, 9f, WHITE)
                c.restore()
            }
        }
        arrow(w / 2 + 96, 30f, w / 2 + 96, mix(50f, 168f, k), part(t, 0.16f, 0.24f) * (1 - part(t, 0.84f, 0.94f)))
        val down = part(t, 0.16f, 0.22f) - part(t, 0.7f, 0.78f)
        if (s.two) { val lift = 24 * (1 - down); finger(w / 2 - 17, y + lift, 0f, 400f); finger(w / 2 + 17, y + 6 + lift, 0f, 400f) } else hand(w / 2, y, down)
    }

    /** La barre du bas : le triangle du retour, ou le rond de l'accueil. Chaque marque a son ordre. */
    private fun bar(s: Demo.Scene, t: Float) {
        val y = HEIGHT - 47
        val side = if (brand == ReadyAnswers.Brand.OTHER) -83 else 83
        val back = w / 2 + side; val recent = w / 2 - side
        val x = if (s.move == Move.HOME) w / 2 else back
        near(bottom = true) { scr ->
            for (i in 0..2) placeholder(scr, 14f + 62 * i, wide = if (i % 2 == 0) 150f else 110f)
            path.rewind(); path.moveTo(back + 9, y - 12); path.lineTo(back - 11, y); path.lineTo(back + 9, y + 12); path.close(); line.color = INK; line.strokeWidth = 3.4f; c.drawPath(path, line)
            circle(w / 2, y, 11f, INK, 3.4f)
            block(recent - 10, y - 10, recent + 10, y + 10, 3f, 0, INK, 3.4f)
            ring(x - 20, y - 20, x + 20, y + 20, 20f, part(t, 0.06f, 0.14f), part(t, 0.56f, 0.8f))
        }
        low(x, y, t)
    }

    // ------------------------------------------------------------------ les boutons du téléphone, trois doigts, la main

    /** L'écran blanchit, puis l'image se range dans un coin : la capture est faite. */
    private fun shot(scr: RectF, flash: Float, thumb: Float) {
        picture(scr.left, scr.top, scr.right, scr.bottom, 0f)
        if (thumb > 0) {
            val k = ease(thumb)
            val l = if (brand == ReadyAnswers.Brand.XIAOMI) scr.right - 46 else scr.left + 10
            val y = if (brand == ReadyAnswers.Brand.XIAOMI) scr.top + 24 else scr.bottom - 82
            val a = RectF(mix(scr.left, l, k), mix(scr.top, y, k), mix(scr.right, l + 36, k), mix(scr.bottom, y + 72, k))
            block(a.left - 3, a.top - 3, a.right + 3, a.bottom + 3, 7f, WHITE)
            picture(a.left, a.top, a.right, a.bottom, 5f)
            block(a.left - 3, a.top - 3, a.right + 3, a.bottom + 3, 7f, 0, CORAL, 3f)
        }
        val f = if (flash <= 0f || flash >= 1f) 0f else 1 - abs(flash * 2 - 1)
        if (f > 0) { fill.color = alpha(WHITE, f); c.drawRect(scr, fill) }
    }

    private fun keys(s: Demo.Scene, t: Float) {
        val x = w / 2 - 78
        val edge = x + 73
        val volume = if (low) 158f else 76f; val power = if (low) 92f else 178f
        val up = tr("Volume plus"); val down = tr("Volume moins")
        val far = 46 * (1 - ease(part(t, 0.04f, 0.24f))) + 46 * ease(part(t, if (s.long) 0.84f else 0.62f, if (s.long) 0.94f else 0.72f))
        val push = part(t, 0.24f, 0.3f) - part(t, if (s.long) 0.8f else 0.56f, if (s.long) 0.86f else 0.62f)
        // Les boutons dépassent du bord ; enfoncés, ils rentrent
        fun side(y0: Float, y1: Float, on: Boolean) = block(edge - 3, y0, edge + 7 - (if (on) 4 * push else 0f), y1, 3f, if (on) CORAL else INK)
        side(volume, volume + 32, up in s.names); side(volume + 34, volume + 66, down in s.names); side(power, power + 38, tr("Marche") in s.names)
        val both = s.names.size > 1
        whole(x) { scr -> if (both) shot(scr, part(t, 0.56f, 0.7f), part(t, 0.68f, 0.82f)) else picture(scr.left, scr.top, scr.right, scr.bottom, 0f) }
        for (name in s.names) {
            val y = when (name) { up -> volume + 16; down -> volume + 50; else -> power + 19 }
            if (push > 0) for (k in -1..1) { line.color = alpha(CORAL, push); line.strokeWidth = 3.5f; c.drawLine(edge - 14, y + k * 11, edge - 24, y + k * 17, line) }
            finger(edge + 9 - 4 * push + far, y, -90f, w, 29f)
        }
        // Le nom de chaque bouton, du côté où il n'y a pas de doigt
        val tops = s.names.map { n -> n to when (n) { up -> volume + 16; down -> volume + 50; else -> power + 19 } }.sortedBy { it.second }
        tops.forEachIndexed { i, (n, y) -> label(n, edge + 22, y + (if (i == 0) -31 else 31), 19f, room = w - edge - 28) }
    }

    private fun three(s: Demo.Scene, t: Float) {
        val k = ease(part(t, 0.2f, 0.54f))
        val up = s.dir == "up"
        whole(w / 2) { scr -> if (up) picture(scr.left, scr.top, scr.right, scr.bottom, 0f) else shot(scr, part(t, 0.58f, 0.72f), part(t, 0.7f, 0.84f)) }
        val on = part(t, 0.1f, 0.18f) - part(t, 0.56f, 0.64f)
        val y = if (up) mix(190f, 90f, k) else mix(84f, 178f, k)
        arrow(w / 2 + 100, if (up) 200f else 84f, w / 2 + 100, if (up) mix(180f, 90f, k) else mix(104f, 200f, k), part(t, 0.12f, 0.2f) * (1 - part(t, 0.8f, 0.92f)))
        arrow(w / 2 - 100, if (up) 200f else 84f, w / 2 - 100, if (up) mix(180f, 90f, k) else mix(104f, 200f, k), part(t, 0.12f, 0.2f) * (1 - part(t, 0.8f, 0.92f)))
        val lift = (1 - on) * 260
        finger(w / 2 - 34, y + 8 + lift, 0f, 400f, 29f); finger(w / 2, y + lift, 0f, 400f, 29f); finger(w / 2 + 34, y + 10 + lift, 0f, 400f, 29f)
    }

    /** La tranche de la main passe d'un bord à l'autre. */
    private fun side(t: Float) {
        whole(w / 2) { scr -> shot(scr, part(t, 0.58f, 0.72f), part(t, 0.7f, 0.84f)) }
        val k = ease(part(t, 0.1f, 0.56f))
        val x = mix(w / 2 + 104, w / 2 - 108, k)
        val seen = 1 - part(t, 0.58f, 0.66f)
        if (seen <= 0f) return
        for (i in 0..2) { line.color = alpha(CORAL, 0.8f * part(k, 0.1f, 0.3f) * seen); line.strokeWidth = 5f; c.drawLine(x + 30, 96f + i * 44, min(x + 30 + 60 * k + 12, w / 2 + 110), 96f + i * 44, line) }
        c.save()
        c.translate(x, 150f + (1 - seen) * 160); c.rotate(6f)
        // La main vue de côté : le petit doigt devant, le poignet en bas
        path.rewind()
        path.moveTo(-23f, -76f); path.cubicTo(-23f, -116f, 25f, -116f, 25f, -76f); path.lineTo(25f, 54f); path.cubicTo(25f, 84f, 17f, 88f, 17f, 116f); path.lineTo(17f, 280f); path.lineTo(-13f, 280f); path.lineTo(-13f, 116f)
        path.cubicTo(-13f, 92f, -23f, 84f, -23f, 54f); path.close()
        fill.color = SKIN; c.drawPath(path, fill); line.color = INK; line.strokeWidth = 3f; c.drawPath(path, line)
        line.strokeWidth = 2.4f; path.rewind(); path.moveTo(3f, -84f); path.cubicTo(6f, -44f, 6f, -6f, -1f, 18f); c.drawPath(path, line)
        c.restore()
    }

    // ------------------------------------------------------------------ viser un code, appeler

    private fun code(x: Float, y: Float, side: Float) {
        block(x - side / 2 - 12, y - side / 2 - 12, x + side / 2 + 12, y + side / 2 + 12, 12f, WHITE)
        val n = 15; val m = side / n; val l = x - side / 2; val t = y - side / 2
        fill.color = INK
        for (i in 0 until n) for (j in 0 until n) if (((i * 131 + j * 71) xor (i * j * 17)) % 7 < 3 && !(i < 5 && j < 5) && !(i < 5 && j > n - 6) && !(i > n - 6 && j < 5)) c.drawRect(l + j * m, t + i * m, l + (j + 1) * m, t + (i + 1) * m, fill)
        for ((i, j) in listOf(0 to 0, 0 to n - 4, n - 4 to 0)) {
            block(l + j * m, t + i * m, l + (j + 4) * m, t + (i + 4) * m, 3f, INK); block(l + (j + 0.8f) * m, t + (i + 0.8f) * m, l + (j + 3.2f) * m, t + (i + 3.2f) * m, 2f, WHITE)
            block(l + (j + 1.4f) * m, t + (i + 1.4f) * m, l + (j + 2.6f) * m, t + (i + 2.6f) * m, 1f, INK)
        }
    }

    private fun aim(s: Demo.Scene, t: Float) = near(dark = true) { scr ->
        val link = s.move == Move.LINK
        val k = if (link) 1f else ease(part(t, 0.06f, 0.5f))
        val x = w / 2; val y = 128f
        code(x + 96 * (1 - k), y + 70 * (1 - k), 96f)
        // Le viseur se referme sur le code
        val caught = if (link) 1f else part(t, 0.52f, 0.6f)
        val g = mix(84f, 72f, caught)
        line.color = if (caught > 0.5f) CORAL else WHITE; line.strokeWidth = 5f
        for (sx in listOf(-1, 1)) for (sy in listOf(-1, 1)) { path.rewind(); path.moveTo(x + sx * g, y + sy * (g - 24)); path.lineTo(x + sx * g, y + sy * g); path.lineTo(x + sx * (g - 24), y + sy * g); c.drawPath(path, line) }
        val out = if (link) 1f else ease(part(t, 0.62f, 0.72f))
        if (out > 0) {
            val cy = 246f
            block(x - 104 * out, cy - 24, x + 104 * out, cy + 24, 24f, WHITE)
            if (out > 0.9f) { ic(R.drawable.ic_web, x - 80, cy, 24f, AppScreen.GREEN); label(tr("Ouvrir le lien"), x - 60, cy, 18f, room = 150f) }
            if (link) {
                ring(x - 102, cy - 22, x + 102, cy + 22, 22f, part(t, 0.04f, 0.12f), part(t, 0.58f, 0.8f))
                touch(x + 70, cy + 6, t)
            }
        }
    }

    private fun ic(res: Int, x: Float, y: Float, size: Float, tint: Int) {
        val i = ctx.getDrawable(res)?.mutate() ?: return
        i.setTint(tint); i.setBounds((x - size / 2).toInt(), (y - size / 2).toInt(), (x + size / 2).toInt(), (y + size / 2).toInt()); i.draw(c)
    }

    private val pad = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#")

    private fun dial(s: Demo.Scene, t: Float) = near(bottom = true) { scr ->
        val all = s.text.map { it.toString() }.filter { it in pad }
        val n = all.size.coerceAtLeast(1)
        val k = part(t, 0.08f, 0.74f) * n
        val at = k.toInt().coerceAtMost(n - 1); val u = k - at
        val said = all.take(if (k >= n) n else at + (if (u > 0.55f) 1 else 0)).joinToString("")
        val rest = part(t, 0.78f, 0.94f)
        val wide = wide(said, 30f)
        label(said, scr.left + 26, 30f, 30f, CORAL)
        // Le numéro de la personne, qui reste le sien
        for (i in 0 until (rest * 5).toInt()) grey(scr.left + 34 + wide + i * 27, 32f, 20f, INK, 11f)
        fun key(i: Int) = scr.left + scr.width() * (0.2f + 0.3f * (i % 3)) to 84f + (i / 3) * 56
        for (i in pad.indices) {
            val (x, y) = key(i)
            val hit = k < n && pad[i] == all.getOrNull(at) && u > 0.5f
            block(x - 36, y - 24, x + 36, y + 24, 24f, if (hit) PINK else AppScreen.FIELD)
            if (k < n && pad[i] == all.getOrNull(at)) ring(x - 34, y - 22, x + 34, y + 22, 22f, part(u, 0f, 0.2f))
            label(pad[i], x, y, 24f, align = Paint.Align.CENTER)
        }
        val (x, y) = key(pad.indexOf(all.getOrElse(at) { "0" })); val (px, py) = if (at > 0) key(pad.indexOf(all[at - 1])) else scr.right - 40 to HEIGHT + 40
        val m = ease(part(u, 0f, 0.5f)); val go = ease(part(t, 0.76f, 0.9f))
        hand(mix(mix(px, x + 8, m), scr.right, go), mix(mix(py, y + 8, m), HEIGHT + 60, go), if (u > 0.5f && u < 0.85f) 1f else 0.2f)
    }

    // ------------------------------------------------------------------ des signes à regarder

    /** Un œil, et non un doigt : il n'y a rien à toucher. */
    private fun eye(x: Float, y: Float, t: Float) {
        val r = 19f + 2f * sin(t * 2 * PI).toFloat()
        dot(x, y, r + 3, WHITE); dot(x, y, r, INK); ic(R.drawable.ic_eye, x, y, 24f, WHITE)
    }

    private fun chat(s: Demo.Scene, t: Float) = near { scr ->
        val beat = (t * 2) % 1f
        val on = part(t, 0f, 0.08f)
        block(scr.left, 0f, scr.right, 110f, 0f, AppScreen.FIELD)
        line.color = INK; line.strokeWidth = 3.4f
        path.rewind(); path.moveTo(scr.left + 27, 62f); path.lineTo(scr.left + 18, 71f); path.lineTo(scr.left + 27, 80f); c.drawPath(path, line)
        val ax = scr.left + 66
        dot(ax, 71f, 23f, GREY); glyph(Glyph.FACE, ax, 72f, 30f, WHITE)
        label(tr("Son nom"), scr.left + 104, if (s.move == Move.STATUS) 54f else 71f, 20f)
        glyph(Glyph.PHONE, scr.right - 32, 71f, 24f, AppScreen.SOFT)
        fun bubble(y: Float, l: Float, r: Float, mine: Boolean) { block(l, y, r, y + 46, 16f, if (mine) MINT else AppScreen.FIELD); grey(l + 14, y + 23, r - l - (if (mine) 70 else 34), if (mine) 0xFF9CC9B4.toInt() else GREY) }
        bubble(126f, scr.left + 14, scr.left + 176, false)
        bubble(182f, scr.right - 200, scr.right - 14, true)
        bubble(240f, scr.right - 138, scr.right - 14, true)
        fun tick(x: Float, y: Float, size: Float, color: Int = 0xFF7C8C86.toInt()) = glyph(Glyph.CHECK, x, y, size, color)
        tick(scr.right - 34, 206f, 19f); tick(scr.right - 34, 264f, 19f)
        when (s.move) {
            Move.STATUS -> {
                val l = scr.left + 104; val size = wide(tr("en ligne"), 17f)
                label(tr("en ligne"), l + 4, 86f, 17f, 0xFFA9B5B0.toInt())
                line.color = AppScreen.RUST; line.strokeWidth = 3f; c.drawLine(l, 87f, l + size + 8, 86f, line)
                ring(l, 77f, l + size + 8, 95f, 9f, on, beat)
                eye(l + size + 44, 90f, t)
            }
            Move.FACE -> { ring(ax - 23, 48f, ax + 23, 94f, 23f, on, beat); eye(ax + 8, 118f, t) }
            else -> {
                // Une coche ou deux : ce que chacune veut dire
                ring(scr.right - 46, 194f, scr.right - 22, 218f, 12f, on, beat)
                eye(scr.right - 34, 160f, t)
                block(scr.left + 14, 226f, scr.left + 118, 290f, 14f, WHITE, AppScreen.STROKE, 2f)
                tick(scr.left + 34, 244f, 17f); label(tr("envoyé"), scr.left + 52, 244f, 15f, room = 62f)
                tick(scr.left + 30, 272f, 17f); tick(scr.left + 38, 272f, 17f); label(tr("reçu"), scr.left + 52, 272f, 15f, room = 62f)
            }
        }
    }

    /** Un appel qui sonne dans le vide. */
    private fun call(t: Float) = near(dark = true) { scr ->
        val x = w / 2; val y = 108f
        for (k in 0..1) { val u = (t * 1.5f + k * 0.5f) % 1f; circle(x, y, 40 + 34 * u, alpha(CORAL, 0.8f * (1 - u)), 4f) }
        dot(x, y, 38f, GREY); glyph(Glyph.FACE, x, y + 2, 50f, WHITE)
        label(tr("Son nom"), x, 196f, 21f, WHITE, align = Paint.Align.CENTER)
        label(tr("Appel") + ".".repeat(1 + (t * 6).toInt() % 3), x - wide(tr("Appel") + "..", 18f) / 2, 224f, 18f, AppScreen.NIGHT_SOFT)
        dot(scr.left + 74, 268f, 25f, AppScreen.RUST); glyph(Glyph.CROSS, scr.left + 74, 268f, 24f, WHITE)
        eye(scr.right - 62, 224f, t)
    }

    // ------------------------------------------------------------------ sur un ordinateur

    private fun computer(s: Demo.Scene, t: Float) {
        // Le clavier entier, effacé, derrière les touches à trouver
        block(10f, 34f, w - 10, 266f, 22f, AppScreen.FIELD, AppScreen.STROKE, 2f)
        val small = (w - 20 - 12 * 6) / 11
        for (row in 0..5) for (col in 0..10) block(22 + col * (small + 5.4f), 46 + row * 36f, 22 + col * (small + 5.4f) + small, 46 + row * 36f + 29, 6f, alpha(WHITE, 0.75f))
        val n = s.names.size.coerceAtLeast(1)
        val gap = 26f
        val side = min((w - 36 - gap * (n - 1)) / n, 112f)
        val from = (w - side * n - gap * (n - 1)) / 2
        val down = part(t, 0.3f, 0.36f) - part(t, 0.62f, 0.7f)
        s.names.forEachIndexed { i, name ->
            val l = from + i * (side + gap); val top = 104f + 7 * down; val tall = 84f
            block(l, 111f, l + side, 111f + tall + 8, 16f, INK)
            block(l, top, l + side, top + tall, 16f, if (down > 0.5f) PINK else WHITE, INK, 3f)
            val cx = l + side / 2
            when (name) {
                "Windows" -> { for (a in 0..1) for (b in 0..1) block(cx - 16 + a * 17, top + 14 + b * 17, cx - 1 + a * 17, top + 29 + b * 17, 2f, AppScreen.GREEN); label(name, cx, top + 66, 17f, room = side - 10, align = Paint.Align.CENTER) }
                tr("Maj") -> {
                    path.rewind(); path.moveTo(cx, top + 12); path.lineTo(cx + 17, top + 29); path.lineTo(cx + 8, top + 29); path.lineTo(cx + 8, top + 44); path.lineTo(cx - 8, top + 44); path.lineTo(cx - 8, top + 29); path.lineTo(cx - 17, top + 29); path.close()
                    line.color = AppScreen.GREEN; line.strokeWidth = 3.4f; c.drawPath(path, line)
                    label(name, cx, top + 66, 17f, room = side - 10, align = Paint.Align.CENTER)
                }
                else -> label(name, cx, top + tall / 2, if (name.length == 1) 36f else 21f, room = side - 14, align = Paint.Align.CENTER)
            }
            ring(l + 3, top + 3, l + side - 3, top + tall - 3, 13f, part(t, 0.06f + 0.06f * i, 0.14f + 0.06f * i) * (1 - part(t, 0.9f, 1f)), part(t, 0.36f, 0.6f))
            if (i < n - 1) label("+", l + side + gap / 2, 146f, 26f, align = Paint.Align.CENTER)
        }
    }

    private fun mouse(t: Float) {
        val l = w / 2 - 140; val r = w / 2 + 140
        block(w / 2 - 34, 226f, w / 2 + 34, 272f, 6f, INK); block(w / 2 - 74, 262f, w / 2 + 74, 280f, 9f, INK)
        block(l, 14f, r, 234f, 20f, INK)
        picture(l + 9, 23f, r - 9, 225f, 12f)
        val k = ease(part(t, 0.2f, 0.66f))
        val x0 = l + 62; val y0 = 62f
        val x = mix(mix(r - 60, x0, ease(part(t, 0f, 0.16f))), r - 54, k); val y = mix(mix(200f, y0, ease(part(t, 0f, 0.16f))), 186f, k)
        if (k > 0) {
            // Ce qui est hors du cadre s'assombrit
            c.save(); path.rewind(); path.addRect(x0, y0, x, y, Path.Direction.CW); c.clipOutPath(path)
            block(l + 9, 23f, r - 9, 225f, 12f, 0x6612332B); c.restore()
            line.color = CORAL; line.strokeWidth = 4f; line.pathEffect = DashPathEffect(floatArrayOf(10f, 8f), t * 90)
            c.drawRect(x0, y0, x, y, line); line.pathEffect = null
            val f = part(t, 0.72f, 0.9f).let { if (it <= 0f || it >= 1f) 0f else 1 - abs(it * 2 - 1) }
            if (f > 0) { fill.color = alpha(WHITE, f * 0.9f); c.drawRect(x0, y0, x, y, fill) }
        }
        path.rewind(); path.moveTo(x, y); path.lineTo(x, y + 27); path.lineTo(x + 7, y + 20.5f); path.lineTo(x + 12, y + 31); path.lineTo(x + 17, y + 28.5f); path.lineTo(x + 12.4f, y + 18.4f); path.lineTo(x + 21, y + 18); path.close()
        fill.color = WHITE; c.drawPath(path, fill); line.color = INK; line.strokeWidth = 2.6f; c.drawPath(path, line)
    }

    private fun emblem(t: Float) {
        val s = 104f + 5 * sin(t * 2 * PI).toFloat()
        val i = ctx.getDrawable(R.drawable.ic_emblem) ?: return
        i.setBounds((w / 2 - s / 2).toInt(), (HEIGHT / 2 - s / 2).toInt(), (w / 2 + s / 2).toInt(), (HEIGHT / 2 + s / 2).toInt()); i.draw(c)
    }
}
