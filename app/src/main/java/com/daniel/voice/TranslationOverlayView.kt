package com.daniel.voice

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Dessine la traduction par-dessus l'aperçu de la caméra, à la place du texte d'origine :
 * un cadre de la couleur du fond, puis le texte français ajusté au cadre (et incliné comme lui).
 *
 * Les coordonnées reçues sont celles de l'image analysée (redressée). L'aperçu est en FILL_CENTER :
 * même échelle sur les deux axes, puis l'image est centrée et rognée.
 */
class TranslationOverlayView(context: Context) : View(context) {

    private class Tracked(
        var key: String,
        var text: String,
        var cx: Float, var cy: Float, var w: Float, var h: Float, var angle: Float,
        var tcx: Float, var tcy: Float, var tw: Float, var th: Float, var tangle: Float,
        var bg: Int, var fg: Int,
        var lastSeen: Long,
        var alpha: Float = 0f,
    ) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        var layout: StaticLayout? = null
        var layoutKey = ""
    }

    /** Tant que c'est vrai (image figée), rien ne disparaît. */
    var frozen = false
        set(v) {
            field = v
            if (!v) {
                val now = SystemClock.uptimeMillis()
                tracked.forEach { it.lastSeen = now }
                codesAt = now
            }
            invalidate()
        }

    private val tracked = ArrayList<Tracked>()
    private var srcW = 0
    private var srcH = 0
    private val density = resources.displayMetrics.density
    private val scaledDensity = density * resources.configuration.fontScale
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(60, 0, 0, 0) }
    private val tmp = RectF()

    private val codes = ArrayList<RectF>()
    private var codeW = 0
    private var codeH = 0
    private var codesAt = 0L
    private val codePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.rgb(34, 211, 238)
        strokeWidth = 3f * resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
    }
    private val codeFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(40, 34, 211, 238) }

    companion object {
        private const val KEEP_MS = 400L
        private const val LERP = 0.35f
    }

    fun clear() {
        tracked.clear()
        codes.clear()
        invalidate()
    }

    fun setFrame(f: LiveTranslator.Frame) {
        if (frozen) return
        if (f.width != srcW || f.height != srcH) {
            tracked.clear(); srcW = f.width; srcH = f.height
        }
        val now = SystemClock.uptimeMillis()
        val used = HashSet<Tracked>()
        for (it in f.items) {
            var m = tracked.firstOrNull { t -> t !in used && t.key == it.key }
            if (m == null) {
                m = tracked.filter { t -> t !in used }
                    .minByOrNull { t -> hypot(t.tcx - it.cx, t.tcy - it.cy) }
                    ?.takeIf { t -> hypot(t.tcx - it.cx, t.tcy - it.cy) < maxOf(it.h, minOf(it.w, t.tw) * 0.4f) }
            }
            if (m != null) {
                m.key = it.key; m.text = it.text
                m.tcx = it.cx; m.tcy = it.cy; m.tw = it.w; m.th = it.h; m.tangle = it.angle
                m.bg = it.bg; m.fg = it.fg
                m.lastSeen = now
                used.add(m)
            } else {
                val t = Tracked(
                    it.key, it.text, it.cx, it.cy, it.w, it.h, it.angle,
                    it.cx, it.cy, it.w, it.h, it.angle, it.bg, it.fg, now
                )
                tracked.add(t); used.add(t)
            }
        }
        postInvalidateOnAnimation()
    }

    /** Codes QR / codes-barres détectés (coordonnées de l'image redressée). */
    fun setCodes(rects: List<Rect>, w: Int, h: Int) {
        if (frozen) return
        val now = SystemClock.uptimeMillis()
        if (rects.isEmpty() && now - codesAt < 500) return
        codes.clear()
        rects.forEach { codes.add(RectF(it)) }
        codeW = w; codeH = h; codesAt = now
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = SystemClock.uptimeMillis()
        var animating = false
        var waitExpiry = false

        if (srcW > 0 && srcH > 0 && tracked.isNotEmpty()) {
            val scale = maxOf(width / srcW.toFloat(), height / srcH.toFloat())
            val ox = (width - srcW * scale) / 2f
            val oy = (height - srcH * scale) / 2f
            val it = tracked.iterator()
            while (it.hasNext()) {
                val t = it.next()
                val alive = frozen || now - t.lastSeen < KEEP_MS
                val targetAlpha = if (alive) 1f else 0f
                if (!frozen) {
                    t.cx += (t.tcx - t.cx) * LERP; t.cy += (t.tcy - t.cy) * LERP
                    t.w += (t.tw - t.w) * LERP; t.h += (t.th - t.h) * LERP
                    t.angle += (t.tangle - t.angle) * LERP
                    t.alpha += (targetAlpha - t.alpha) * 0.4f
                    if (abs(t.tcx - t.cx) > 0.5f || abs(t.tcy - t.cy) > 0.5f || abs(t.tw - t.w) > 0.5f ||
                        abs(targetAlpha - t.alpha) > 0.02f
                    ) animating = true
                    else t.alpha = targetAlpha
                }
                if (!alive && t.alpha < 0.03f) {
                    it.remove(); continue
                }
                if (alive && !frozen) waitExpiry = true
                drawItem(canvas, t, ox, oy, scale)
            }
        }

        if (codes.isNotEmpty() && codeW > 0) {
            if (!frozen && now - codesAt > 700) codes.clear()
            else {
                val scale = maxOf(width / codeW.toFloat(), height / codeH.toFloat())
                val ox = (width - codeW * scale) / 2f
                val oy = (height - codeH * scale) / 2f
                val r = 10 * density
                for (c in codes) {
                    tmp.set(ox + c.left * scale - r / 2, oy + c.top * scale - r / 2, ox + c.right * scale + r / 2, oy + c.bottom * scale + r / 2)
                    canvas.drawRoundRect(tmp, r, r, codeFill)
                    canvas.drawRoundRect(tmp, r, r, codePaint)
                }
                if (!frozen) waitExpiry = true
            }
        }
        // Tant qu'il y a des traductions à l'écran, on redessine (lissage + disparition douce après 400 ms)
        if (animating) postInvalidateOnAnimation()
        else if (waitExpiry) postInvalidateDelayed(100)
    }

    private fun drawItem(canvas: Canvas, t: Tracked, ox: Float, oy: Float, scale: Float) {
        val bw = t.w * scale
        val bh = t.h * scale
        if (bw < 6f || bh < 4f) return
        val layout = fit(t, bw, bh) ?: return
        val pad = maxOf(3f * density, bh * 0.12f)
        val drawH = maxOf(bh, layout.height.toFloat())
        val a = (t.alpha * 255).toInt().coerceIn(0, 255)
        canvas.save()
        canvas.translate(ox + t.cx * scale, oy + t.cy * scale)
        if (t.angle != 0f) canvas.rotate(t.angle)
        val radius = minOf(8f * density, pad * 1.6f)
        tmp.set(-bw / 2 - pad, -drawH / 2 - pad, bw / 2 + pad, drawH / 2 + pad)
        shadowPaint.alpha = (a * 0.25f).toInt()
        canvas.save(); canvas.translate(0f, density); canvas.drawRoundRect(tmp, radius, radius, shadowPaint); canvas.restore()
        bgPaint.color = t.bg
        bgPaint.alpha = a
        canvas.drawRoundRect(tmp, radius, radius, bgPaint)
        t.paint.color = t.fg
        t.paint.alpha = a
        canvas.translate(-bw / 2, -layout.height / 2f)
        layout.draw(canvas)
        canvas.restore()
    }

    /** Plus grande taille de texte qui tient dans le cadre (au moins 9 sp ; au-delà, le cadre s'agrandit). */
    private fun fit(t: Tracked, bw: Float, bh: Float): StaticLayout? {
        val wi = bw.toInt().coerceAtLeast(1)
        val key = "${t.text}|${(bw / 6).toInt()}|${(bh / 6).toInt()}"
        if (key == t.layoutKey) t.layout?.let { if (it.width == wi || abs(it.width - wi) < 8) return it }
        t.paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val minPx = 9f * scaledDensity
        val maxPx = minOf(bh * 0.92f, 64f * scaledDensity).coerceAtLeast(minPx)
        var lo = minPx
        var hi = maxPx
        var best: StaticLayout? = null
        repeat(8) {
            val mid = (lo + hi) / 2f
            val l = build(t, wi, mid)
            if (l.height <= bh * 1.05f && !breaksWords(l)) {
                best = l; lo = mid
            } else hi = mid
        }
        val chosen = best ?: build(t, wi, minPx)
        t.layout = chosen
        t.layoutKey = key
        return chosen
    }

    private fun build(t: Tracked, w: Int, size: Float): StaticLayout {
        t.paint.textSize = size
        return StaticLayout.Builder.obtain(t.text, 0, t.text.length, t.paint, w)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false)
            .setLineSpacing(0f, 0.95f)
            .build()
    }

    /** Vrai si un mot a dû être coupé au milieu (texte trop gros pour la largeur). */
    private fun breaksWords(l: StaticLayout): Boolean {
        val s = l.text
        for (i in 0 until l.lineCount - 1) {
            val end = l.getLineEnd(i)
            if (end in 1 until s.length && !s[end - 1].isWhitespace() && !s[end].isWhitespace() &&
                s[end - 1].isLetterOrDigit() && s[end].isLetterOrDigit()
            ) return true
        }
        return false
    }
}
