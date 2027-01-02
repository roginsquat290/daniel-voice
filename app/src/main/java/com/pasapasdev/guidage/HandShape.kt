package com.pasapasdev.guidage

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Une main comme une vraie, pour les dessins ([DemoPainter]) et par-dessus l'appli ([GuideOverlay]). Tout est en millimètres, aux mesures
 * d'une main d'adulte : des doigts de longueurs différentes, qui s'affinent et se rattachent au dos de la main, les autres repliés. C'est une
 * main droite, doigts vers le haut. La pointe du doigt est en (0, 0) ; avec plusieurs doigts, le milieu de leurs pointes.
 */
internal class HandShape private constructor(private val layers: List<Layer>, private val outline: Path, private val ox: Float, private val oy: Float, tips: List<Pt>) {

    /** Un point, et l'épaisseur du doigt à cet endroit (la moitié de sa largeur). */
    private class Pt(val x: Float, val y: Float, val r: Float = 0f)
    /** Une forme remplie, ou un trait si [width] n'est pas nul. */
    private class Layer(val path: Path, val color: Int, val width: Float = 0f, val shader: Shader? = null, val clip: Path? = null)

    /** La pointe de chaque doigt posé, depuis le point (0, 0). */
    val tips: List<Pair<Float, Float>> = tips.map { it.x - ox to it.y - oy }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL_AND_STROKE; strokeJoin = Paint.Join.ROUND; color = SHADOW }

    /** [size] : ce que mesure un millimètre. [angle] : la main tourne autour du doigt. [lift] : de 0 (posée) à 1 (levée), elle grandit et son ombre s'éloigne. */
    fun draw(c: Canvas, size: Float, angle: Float = 0f, lift: Float = 0f) {
        c.save()
        c.rotate(angle)
        val s = size * (1 + 0.08f * lift)
        c.scale(s, s)
        c.translate(-ox, -oy)
        // L'ombre tombe toujours du même côté de l'écran, et s'adoucit au bord
        val a = -angle * PI.toFloat() / 180
        for (k in 3 downTo 0) {
            val dx = 1.6f + lift * 5 + k * 0.5f; val dy = 2.4f + lift * 8 + k * 0.7f
            c.save()
            c.translate(dx * cos(a) - dy * sin(a), dx * sin(a) + dy * cos(a))
            shade.strokeWidth = k * 2.4f
            c.drawPath(outline, shade)
            c.restore()
        }
        for (l in layers) {
            val p = if (l.width > 0) line else fill
            p.shader = l.shader
            p.color = if (l.shader == null) l.color else -0x1000000
            if (l.width > 0) line.strokeWidth = l.width
            if (l.clip != null) { c.save(); c.clipPath(l.clip) }
            c.drawPath(l.path, p)
            if (l.clip != null) c.restore()
        }
        c.restore()
    }

    /** Un doigt, ou une partie de la main : son contour est ouvert à la base, là où il tient au reste. */
    private class Limb(val line: List<Pt>) {
        val path = Path()
        init {
            val s = curve(line)
            val left = ArrayList<Pt>(); val right = ArrayList<Pt>()
            s.forEachIndexed { i, q ->
                val a = s[maxOf(i - 1, 0)]; val b = s[minOf(i + 1, s.lastIndex)]
                val n = hypot(b.x - a.x, b.y - a.y); val ux = (b.x - a.x) / n; val uy = (b.y - a.y) / n
                left.add(Pt(q.x + uy * q.r, q.y - ux * q.r)); right.add(Pt(q.x - uy * q.r, q.y + ux * q.r))
            }
            val e = s.last(); val f = s[s.lastIndex - 1]
            val way = atan2(e.y - f.y, e.x - f.x)
            for (k in 1..11) { val t = way - PI.toFloat() / 2 + PI.toFloat() * k / 12; val r = e.r * (1 + 0.08f * cos(t - way)); left.add(Pt(e.x + cos(t) * r, e.y + sin(t) * r)) }
            (left + right.reversed()).forEachIndexed { i, q -> if (i == 0) path.moveTo(q.x, q.y) else path.lineTo(q.x, q.y) }
        }
        val closed = Path(path).apply { close() }
    }

    /** Un des quatre doigts : [base], là où il tient à la main ; [thick], son épaisseur par rapport à l'index. */
    private enum class Finger(val base: Pt, val tip: Pt, val thick: Float, val lean: Float) {
        INDEX(Pt(-26f, 2f), Pt(-29f, -82f), 1f, 0.03f), MIDDLE(Pt(-6f, -3f), Pt(-7f, -96f), 1.02f, 0.02f), RING(Pt(13f, 0f), Pt(16f, -87f), 0.97f, -0.02f), LITTLE(Pt(30f, 9f), Pt(38f, -59f), 0.84f, -0.06f)
    }

    /** Dessine, couche après couche, du fond vers l'avant. */
    private class Maker {
        val layers = ArrayList<Layer>()
        val outline = Path()
        private val union = Path()

        fun add(p: Path) { outline.op(p, Path.Op.UNION) }

        /** La lumière vient de la gauche : clair, puis plus sombre. */
        private fun light(x0: Float, y0: Float, x1: Float, y1: Float) = LinearGradient(x0, y0, x1, y1, intArrayOf(SKIN, LIGHT, SKIN, DARK), floatArrayOf(0f, 0.3f, 0.62f, 1f), Shader.TileMode.CLAMP)
        /** La peau, qui se fond dans ce qui l'entoure. */
        fun melt(x: Float, y: Float, r: Float, tall: Float, clip: Path) {
            val g = RadialGradient(0f, 0f, r, intArrayOf(SKIN, SKIN, SKIN and 0xFFFFFF), floatArrayOf(0f, 0.66f, 1f), Shader.TileMode.CLAMP)
            g.setLocalMatrix(Matrix().apply { setScale(1f, tall); postTranslate(x, y) })
            layers.add(Layer(oval(x, y, r, r * tall), SKIN, shader = g, clip = clip))
        }
        fun stroke(p: Path, width: Float = 1.25f, color: Int = LINE) { layers.add(Layer(p, color, width)) }
        fun blot(x: Float, y: Float, rx: Float, ry: Float, color: Int) { layers.add(Layer(oval(x, y, rx, ry), color)) }
        fun skin(p: Path, x0: Float, y0: Float, x1: Float, y1: Float) { layers.add(Layer(p, SKIN, shader = light(x0, y0, x1, y1))) }

        fun limb(l: Limb) {
            add(l.closed)
            val a = l.line.first(); val b = l.line.last(); val m = l.line[l.line.size / 2]
            val n = hypot(b.x - a.x, b.y - a.y); val ux = (b.x - a.x) / n; val uy = (b.y - a.y) / n
            val r = l.line.maxOf { it.r } + 0.5f
            skin(l.closed, m.x + uy * r, m.y - ux * r, m.x - uy * r, m.y + ux * r)
            stroke(l.path)
        }

        /** Des plis de peau en travers du doigt. */
        fun creases(x: Float, y: Float, way: Float, half: Float, count: Int, alpha: Int) {
            val m = Matrix().apply { setRotate(way * 180 / PI.toFloat() + 90); postTranslate(x, y) }
            for (j in 0 until count) {
                val dy = (j - (count - 1) / 2f) * 2.5f; val w = half * if (j == count / 2) 1f else 0.75f
                stroke(Path().apply { moveTo(-w, dy); quadTo(0f, dy + if (j < count / 2f) -1.1f else 1.1f, w, dy); transform(m) }, 0.8f, (LINE and 0xFFFFFF) or (alpha shl 24))
            }
        }

        fun nail(line: List<Pt>) {
            val b = line.last(); val a = line[line.size - 2]; val r = b.r; val w = r * 0.74f
            val m = Matrix().apply { setRotate(atan2(b.y - a.y, b.x - a.x) * 180 / PI.toFloat() + 90); postTranslate(b.x, b.y) }
            val nail = Path().apply { moveTo(-w, 8f); quadTo(0f, 10.5f, w, 8f); lineTo(w * 1.02f, -1.5f); quadTo(w * 0.9f, -r * 0.86f, 0f, -r * 0.9f); quadTo(-w * 0.9f, -r * 0.86f, -w * 1.02f, -1.5f); close(); transform(m) }
            layers.add(Layer(nail, NAIL)); stroke(nail, 0.7f, NAIL_LINE)
            layers.add(Layer(Path().apply { moveTo(-w * 0.95f, -2f); quadTo(-w * 0.85f, -r * 0.82f, 0f, -r * 0.86f); quadTo(w * 0.85f, -r * 0.82f, w * 0.95f, -2f); quadTo(0f, -r * 0.72f, -w * 0.95f, -2f); close(); transform(m) }, NAIL_END))
            layers.add(Layer(oval(-w * 0.35f, 2.5f, 0.8f, 3.6f).apply { transform(m) }, 0x8CFFFFFF.toInt()))
        }

        /** Un doigt tendu jusqu'à [tip]. Plus court que sa longueur, il est un peu plié. */
        fun straight(f: Finger, tip: Pt) {
            val b = f.base; val dx = tip.x - b.x; val dy = tip.y - b.y; val n = hypot(dx, dy)
            fun at(t: Float, r: Float) = Pt(b.x + dx * t, b.y + dy * t, r * f.thick)
            val l = listOf(at(0f, 10f), at(0.24f, 9.1f), at(0.48f, 8.7f), at(0.64f, 7.9f), at(0.8f, 7.4f), at(1 - 7.1f * f.thick / n, 6.6f))
            limb(Limb(l)); nail(l)
            val way = atan2(dy, dx)
            creases(b.x + dx * 0.5f, b.y + dy * 0.5f, way, 5.4f * f.thick, 3, 128)
            creases(b.x + dx * 0.775f, b.y + dy * 0.775f, way, 4.4f * f.thick, 2, 115)
        }

        /** Un doigt replié sous la main : on n'en voit que le premier os, jusqu'à [long]. */
        fun curled(f: Finger, long: Float) {
            val b = f.base; val x = b.x - 2 * f.lean * long; val y = b.y - long
            limb(Limb(listOf(Pt(b.x, b.y, 10f * f.thick), Pt(b.x - f.lean * long, b.y - long / 2, 9.3f * f.thick), Pt(x, y, 9.1f * f.thick))))
            blot(x - 1.5f, y - 1, 4.6f * f.thick, 3.4f * f.thick, 0x8CFFF0E4.toInt())
            creases(x, y - 1, -PI.toFloat() / 2, 4.6f * f.thick, 2, 100)
        }

        /** Le dos de la main, sous les doigts ; puis ce qui le relie à eux. */
        fun back(fingers: List<Finger>, then: () -> Unit) {
            val p = curve(BACK, true)
            val palm = path(p, true)
            add(palm)
            skin(palm, -42f, 20f, 46f, 40f)
            then()
            // La peau recouvre la base des doigts : pas de trait au milieu de la main
            union.set(outline)
            for (f in fingers) melt(f.base.x, f.base.y + 4, 15f, 1.25f, union)
            stroke(path(p.subList(4 * STEPS, 9 * STEPS + 1))); stroke(path(p.subList(10 * STEPS, 15 * STEPS + 5)))
            for (f in fingers) {
                val x = f.base.x; val y = f.base.y
                blot(x - 1, y - 1, 5f, 3.6f, 0x80FFF0E4.toInt())
                stroke(Path().apply { moveTo(x - 5, y + 4); quadTo(x, y + 6.5f, x + 5, y + 4) }, 0.9f, 0x478C563C)
                stroke(Path().apply { moveTo(x * 0.97f, y + 12); lineTo(x * 0.6f, y + 40) }, 1.6f, 0x218C563C)
            }
        }

        /** La manche, d'où sort le poignet : [l] et [r], ses deux bords. */
        fun sleeve(l: Float, r: Float, y: Float) {
            val p = path(curve(listOf(Pt(l, y), Pt((l + r) / 2, y + 3), Pt(r, y), Pt(r + 4, y + 22), Pt(r + 10, y + 190), Pt(l - 10, y + 190), Pt(l - 4, y + 22)), true), true)
            add(p)
            layers.add(Layer(p, AppScreen.GREEN)); stroke(p, color = AppScreen.INK)
            stroke(Path().apply { moveTo(l - 3.2f, y + 13); quadTo((l + r) / 2, y + 17, r + 3.2f, y + 13) }, color = AppScreen.INK)
        }

        fun done(tips: List<Pt>, x: Float = tips.map { it.x }.average().toFloat(), y: Float = tips.map { it.y }.average().toFloat()) = HandShape(layers, outline, x, y, tips)
    }

    companion object {
        private const val SKIN = 0xFFF1C6A4.toInt()
        private const val LIGHT = 0xFFFBDEC7.toInt()
        private const val DARK = 0xFFD9A07C.toInt()
        private const val LINE = 0xFF8C563C.toInt()
        private const val NAIL = 0xFFF9DCD0.toInt()
        private const val NAIL_END = 0xFFFFF6F0.toInt()
        private const val NAIL_LINE = 0xFFC98E72.toInt()
        private const val SHADOW = 0x1012332B

        private const val STEPS = 8
        /** Le contour du dos de la main et du poignet, depuis l'index, dans le sens des aiguilles d'une montre. */
        private val BACK = listOf(
            Pt(-27f, -6f), Pt(-6f, -11f), Pt(13f, -8f), Pt(30f, 1f), Pt(40f, 12f), Pt(41f, 30f), Pt(37f, 55f), Pt(30f, 78f),
            Pt(29f, 100f), Pt(31f, 150f), Pt(-29f, 150f), Pt(-27f, 100f), Pt(-28f, 80f), Pt(-35f, 58f), Pt(-39f, 32f), Pt(-38f, 12f)
        )

        /** L'index montre, le pouce est écarté, les autres doigts sont repliés. */
        val POINT: HandShape by lazy { hand(listOf(Finger.INDEX.tip), thumb = true) }
        val TWO: HandShape by lazy { hand(listOf(Pt(-28f, -83f), Pt(-4f, -88f))) }
        val THREE: HandShape by lazy { hand(listOf(Finger.INDEX, Finger.MIDDLE, Finger.RING).map { it.tip }) }

        /** Un à trois doigts qui appuient en même temps sur le bord du téléphone. [at] : la place de chaque bouton, du plus bas au plus haut. [angle] : celui de la main. */
        fun press(at: List<Float>, angle: Float): HandShape {
            val a = -angle * PI.toFloat() / 180
            val mid = at.average().toFloat()
            val x = floatArrayOf(-27f, -15f, -7f)[at.size - 1]
            return hand(at.map { Pt(x - sin(a) * (it - mid), -82 + cos(a) * (it - mid)) })
        }

        private fun hand(tips: List<Pt>, thumb: Boolean = false): HandShape = Maker().run {
            val out = Finger.entries.take(tips.size); val rest = Finger.entries.drop(tips.size)
            val t = if (thumb) listOf(Pt(-20f, 66f, 13f), Pt(-38f, 40f, 11.5f), Pt(-50f, 14f, 9.6f), Pt(-55f, -6f, 8.6f), Pt(-56f, -20f, 7.2f)) else listOf(Pt(-20f, 66f, 13f), Pt(-37f, 42f, 11f), Pt(-40f, 22f, 9f), Pt(-34f, 8f, 8f))
            limb(Limb(t))
            if (thumb) { nail(t); creases(-52f, 6f, atan2(-20f, -5f), 5f, 2, 128) }
            back(Finger.entries) {
                rest.reversed().forEach { f -> curled(f, if (tips.size == 1) floatArrayOf(0f, 28f, 25f, 20f)[f.ordinal] else floatArrayOf(0f, 0f, 20f, 16f)[f.ordinal]) }
                // Le majeur passe devant ses voisins
                out.indices.sortedBy { if (it == 1) 1 else 0 }.forEach { straight(out[it], tips[it]) }
            }
            sleeve(-33f, 34f, 108f)
            done(tips)
        }

        /** La main posée sur sa tranche : on la voit du côté du pouce. Son milieu est en (0, 0). */
        val EDGE: HandShape by lazy {
            Maker().run {
                val behind = Limb(listOf(Pt(2f, 0f, 12f), Pt(3f, -50f, 9f), Pt(1f, -78f, 7.6f), Pt(-1f, -95f, 6.2f)))
                limb(behind); layers.add(Layer(behind.closed, 0x2EA06242))
                val side = Limb(listOf(Pt(4f, 120f, 20f), Pt(3f, 80f, 17.5f), Pt(2f, 40f, 17f), Pt(1f, 8f, 14.5f), Pt(0f, -18f, 10.5f), Pt(-1f, -46f, 9f), Pt(-2f, -70f, 7.8f), Pt(-3f, -86f, 6.4f)))
                limb(side)
                for ((x, y, w) in listOf(Triple(-5f, -44f, 5f), Triple(-5f, -41f, 4f), Triple(-5f, -67f, 4f), Triple(-4f, -20f, 6f)))
                    stroke(Path().apply { moveTo(x - 3, y); quadTo(x + w / 2, y + 1.5f, x + w, y - 1) }, 0.8f, 0x738C563C)
                // L'ongle de l'index, vu de côté
                val nail = Path().apply { moveTo(3.4f, -88f); quadTo(1.2f, -82f, 4.2f, -76f); lineTo(5.7f, -76.5f); quadTo(5.4f, -84f, 3.4f, -88f); close() }
                layers.add(Layer(nail, NAIL)); stroke(nail, 0.7f, NAIL_LINE)
                val t = listOf(Pt(6f, 80f, 11f), Pt(-4f, 46f, 11.5f), Pt(-9f, 18f, 9.8f), Pt(-9f, -4f, 8.8f), Pt(-8f, -17f, 7.2f))
                limb(Limb(t))
                melt(6f, 76f, 26f, 1.1f, Path(side.closed).apply { op(path(listOf(Pt(-12f, 40f), Pt(19f, 40f), Pt(19f, 110f), Pt(-12f, 110f)), true), Path.Op.INTERSECT) })
                nail(t); creases(-9f, 4f, -PI.toFloat() / 2, 5f, 2, 115)
                sleeve(-19f, 27f, 112f)
                done(emptyList(), 0f, 0f)
            }
        }

        private fun oval(x: Float, y: Float, rx: Float, ry: Float) = Path().apply { addOval(x - rx, y - ry, x + rx, y + ry, Path.Direction.CW) }
        private fun path(p: List<Pt>, close: Boolean = false) = Path().apply { p.forEachIndexed { i, q -> if (i == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y) }; if (close) close() }

        /** Une courbe douce qui passe par tous ces points. */
        private fun curve(p: List<Pt>, round: Boolean = false): List<Pt> {
            val n = p.size
            fun at(i: Int) = if (round) p[(i + n) % n] else p[i.coerceIn(0, n - 1)]
            fun mid(a: Float, b: Float, c: Float, d: Float, t: Float) = 0.5f * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t)
            val out = ArrayList<Pt>()
            for (i in 0 until if (round) n else n - 1) for (k in 0 until STEPS) {
                val a = at(i - 1); val b = at(i); val c = at(i + 1); val d = at(i + 2); val t = k / STEPS.toFloat()
                out.add(Pt(mid(a.x, b.x, c.x, d.x, t), mid(a.y, b.y, c.y, d.y, t), mid(a.r, b.r, c.r, d.r, t)))
            }
            if (!round) out.add(p.last())
            return out
        }
    }
}
