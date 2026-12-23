package com.daniel.voice

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator

/** Couleurs du tableau de bord santé. */
object HealthColors {
    const val NAVY = 0xFF0E1133.toInt()
    const val CARD = 0xFF171C52.toInt()
    const val CARD2 = 0xFF1C2160.toInt()
    const val STROKE = 0xFF2A3080.toInt()
    const val INDIGO = 0xFF5B5BF7.toInt()
    const val CYAN = 0xFF22D3EE.toInt()
    const val LILAC = 0xFFC9CDFB.toInt()
    const val DIM = 0xFF8A90C9.toInt()
    const val TRACK = 0xFF262B6E.toInt()
    const val GOOD = 0xFF34D399.toInt()
    const val WARN = 0xFFFBBF24.toInt()
    const val BAD = 0xFFF87171.toInt()

    fun forScore(s: Int) = when {
        s >= 80 -> GOOD
        s >= 55 -> WARN
        else -> BAD
    }
}

/**
 * Grande jauge circulaire du score global : arc dégradé indigo → cyan sur 270°, graduations, halo,
 * chiffre animé au centre. Sans valeur, un arc tourne (analyse en cours).
 */
class ScoreGaugeView(ctx: Context) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = HealthColors.TRACK }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x553D44A8; strokeWidth = 1.5f * resources.displayMetrics.density }
    private val big = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-light", Typeface.NORMAL) }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = HealthColors.LILAC; textAlign = Paint.Align.CENTER }
    private val verdictP = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val rect = RectF()

    private var target: Int? = null
    private var shown = 0f
    private var spin = 0f
    private var anim: ValueAnimator? = null
    private val spinner = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 1400; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener { spin = it.animatedValue as Float; invalidate() }
    }

    /** Ce qui s'écrit sous la note, s'il faut dire autre chose que ce qu'elle vaut (« À surveiller : sécurité »). */
    var warning: String? = null

    fun setScore(score: Int?) {
        target = score
        anim?.cancel()
        if (score == null) {
            if (!spinner.isStarted) spinner.start()
        } else {
            spinner.cancel()
            anim = ValueAnimator.ofFloat(shown, score.toFloat()).apply {
                duration = 1100; interpolator = DecelerateInterpolator(1.6f)
                addUpdateListener { shown = it.animatedValue as Float; invalidate() }
                start()
            }
        }
        invalidate()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        spinner.cancel(); anim?.cancel()
    }

    override fun onMeasure(w: Int, h: Int) {
        val size = MeasureSpec.getSize(w).coerceAtMost((240 * d).toInt())
        setMeasuredDimension(size, size)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val stroke = w * 0.075f
        val pad = stroke * 1.4f
        rect.set(pad, pad, w - pad, w - pad)
        val cx = w / 2
        track.strokeWidth = stroke
        arc.strokeWidth = stroke
        glow.strokeWidth = stroke * 2.2f

        // graduations
        val rOut = w / 2 - stroke * 0.25f
        val rIn = rOut - stroke * 0.35f
        for (i in 0..40) {
            val a = Math.toRadians(135.0 + i * 270.0 / 40)
            c.drawLine(
                cx + (rIn * Math.cos(a)).toFloat(), cx + (rIn * Math.sin(a)).toFloat(),
                cx + (rOut * Math.cos(a)).toFloat(), cx + (rOut * Math.sin(a)).toFloat(), tick
            )
        }
        c.drawArc(rect, 135f, 270f, false, track)

        val sweepShader = SweepGradient(cx, cx, intArrayOf(HealthColors.INDIGO, HealthColors.CYAN, HealthColors.INDIGO), floatArrayOf(0f, 0.75f, 1f))
        val m = Matrix().apply { setRotate(130f, cx, cx) }
        sweepShader.setLocalMatrix(m)
        arc.shader = sweepShader
        glow.shader = sweepShader
        glow.alpha = 40

        if (target == null) {
            c.drawArc(rect, 135f + spin, 70f, false, glow)
            c.drawArc(rect, 135f + spin, 70f, false, arc)
            small.textSize = w * 0.075f
            small.color = HealthColors.LILAC
            c.drawText("Analyse…", cx, cx + small.textSize / 3, small)
            return
        }
        val sweep = 270f * (shown / 100f).coerceIn(0.005f, 1f)
        c.drawArc(rect, 135f, sweep, false, glow)
        c.drawArc(rect, 135f, sweep, false, arc)

        big.textSize = w * 0.27f
        c.drawText(shown.toInt().toString(), cx, cx + big.textSize * 0.28f, big)
        small.textSize = w * 0.062f
        small.color = HealthColors.DIM
        c.drawText("sur 100", cx, cx + big.textSize * 0.28f + small.textSize * 1.5f, small)
        verdictP.textSize = w * 0.066f
        verdictP.color = if (warning != null) HealthColors.WARN else HealthColors.forScore(shown.toInt())
        c.drawText(warning ?: HealthAnalyzer.verdictOf(shown.toInt()), cx, w - pad * 0.55f, verdictP)
    }
}

/** Petit anneau de sous-score : valeur au centre, couleur selon l'état. */
class MiniRingView(ctx: Context) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = HealthColors.TRACK; strokeCap = Paint.Cap.ROUND }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val rect = RectF()
    private var value = 0f
    private var score = 0
    private var known = true

    /** null = Android ne donne pas cette mesure : un tiret, pas une fausse note. */
    fun setScore(note: Int?) {
        known = note != null
        val s = note ?: 0
        score = s
        ValueAnimator.ofFloat(0f, s.toFloat()).apply {
            duration = 900; interpolator = DecelerateInterpolator()
            addUpdateListener { value = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onMeasure(w: Int, h: Int) {
        val s = (52 * d).toInt()
        setMeasuredDimension(s, s)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val st = w * 0.1f
        rect.set(st, st, w - st, w - st)
        track.strokeWidth = st; arc.strokeWidth = st
        arc.color = HealthColors.forScore(score)
        c.drawArc(rect, 0f, 360f, false, track)
        c.drawArc(rect, -90f, 360f * value / 100f, false, arc)
        text.textSize = w * 0.3f
        c.drawText(if (known) value.toInt().toString() else "–", w / 2, w / 2 + text.textSize / 3, text)
    }
}

/** Barre segmentée (répartition du stockage) ou simple barre de remplissage dégradée. */
class SegmentBarView(ctx: Context) : View(ctx) {
    data class Seg(val value: Long, val color: Int)

    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = HealthColors.TRACK }
    private val rect = RectF()
    private var segs: List<Seg> = emptyList()
    private var total = 1L
    private var gradient = false
    private var progress = 0f

    fun setSegments(s: List<Seg>, total: Long) {
        segs = s; this.total = total.coerceAtLeast(1); gradient = false; animateIn()
    }

    /** Une seule valeur (0..1) avec le dégradé de Daniel. */
    fun setFraction(f: Float) {
        segs = listOf(Seg((f.coerceIn(0f, 1f) * 1000).toLong(), 0)); total = 1000; gradient = true; animateIn()
    }

    private fun animateIn() {
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900; interpolator = DecelerateInterpolator()
            addUpdateListener { progress = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (12 * d).toInt())

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = h / 2
        rect.set(0f, 0f, w, h)
        c.drawRoundRect(rect, r, r, bg)
        c.save()
        val clip = android.graphics.Path().apply { addRoundRect(rect, r, r, android.graphics.Path.Direction.CW) }
        c.clipPath(clip)
        var x = 0f
        for (s in segs) {
            val sw = w * s.value / total * progress
            if (sw <= 0f) continue
            if (gradient) p.shader = LinearGradient(0f, 0f, w, 0f, HealthColors.INDIGO, HealthColors.CYAN, Shader.TileMode.CLAMP)
            else { p.shader = null; p.color = s.color }
            c.drawRect(x, 0f, x + sw, h, p)
            x += sw
            if (!gradient) c.drawRect(x - 1.2f * d, 0f, x, h, bg.apply { color = HealthColors.NAVY })
            bg.color = HealthColors.TRACK
        }
        c.restore()
    }
}
