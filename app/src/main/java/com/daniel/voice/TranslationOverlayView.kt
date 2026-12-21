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
        var source: String,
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
        val createdAt = SystemClock.uptimeMillis()
        var seenCount = 1
        /** Nouveau texte candidat : il ne remplace l'actuel qu'après avoir été vu plusieurs fois de suite. */
        var pendingText: String? = null
        var pendingSource = ""
        var pendingKey = ""
        var pendingCount = 0
        /** Fin de vie avancée (bloc remplacé par un autre au même endroit). */
        var expireAt = Long.MAX_VALUE
        /** Mesures à l'écran de la dernière image dessinée. */
        var sx = 0f; var sy = 0f; var bw = 0f; var pad = 0f; var drawH = 0f; var halfW = 0f; var halfH = 0f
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
    private var srcRot = -1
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
        /** Un bloc absent des analyses reste affiché tant qu'il n'a pas disparu depuis plus de 1,3 s. */
        private const val KEEP_MS = 1300L
        private const val LERP = 0.25f
        /** Nombre d'analyses de suite où un nouveau texte doit être lu avant de remplacer l'ancien. */
        private const val CONFIRM = 2
    }

    fun clear() {
        tracked.clear()
        codes.clear()
        invalidate()
    }

    /** Texte actuellement affiché, dans l'ordre de lecture (pour « Lire » et « Copier »). */
    fun visibleText(): String {
        if (tracked.isEmpty() || srcH <= 0) return ""
        val now = SystemClock.uptimeMillis()
        return tracked.filter { frozen || (now - it.lastSeen < KEEP_MS && now < it.expireAt) }
            .sortedWith(compareBy({ (it.tcy / (srcH * 0.04f)).toInt() }, { it.tcx }))
            .joinToString("\n") { it.text }
    }

    private fun bigrams(s: String): Set<String> {
        val t = s.lowercase()
        if (t.length < 2) return setOf(t)
        val out = HashSet<String>()
        for (i in 0 until t.length - 1) out.add(t.substring(i, i + 2))
        return out
    }

    private fun similarity(a: String, b: String): Float {
        if (a == b) return 1f
        val ga = bigrams(a)
        val gb = bigrams(b)
        if (ga.isEmpty() || gb.isEmpty()) return 0f
        var inter = 0
        for (g in ga) if (g in gb) inter++
        return 2f * inter / (ga.size + gb.size)
    }

    /** Part de recouvrement des deux cadres (0 à 1, par rapport au plus petit). */
    private fun overlap(t: Tracked, it: LiveTranslator.Item): Float {
        val l = maxOf(t.tcx - t.tw / 2, it.cx - it.w / 2)
        val r = minOf(t.tcx + t.tw / 2, it.cx + it.w / 2)
        val tp = maxOf(t.tcy - t.th / 2, it.cy - it.h / 2)
        val bt = minOf(t.tcy + t.th / 2, it.cy + it.h / 2)
        if (r <= l || bt <= tp) return 0f
        val inter = (r - l) * (bt - tp)
        val small = minOf(t.tw * t.th, it.w * it.h).coerceAtLeast(1f)
        return (inter / small).coerceIn(0f, 1f)
    }

    private fun lum(c: Int) = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)

    private fun mix(a: Int, b: Int, k: Float) = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt(),
    )

    fun setFrame(f: LiveTranslator.Frame) {
        if (frozen) return
        if (f.width != srcW || f.height != srcH || f.rotation != srcRot) {
            // Nouvelle orientation : les anciennes coordonnées ne valent plus rien
            tracked.clear(); srcW = f.width; srcH = f.height; srcRot = f.rotation
        }
        val now = SystemClock.uptimeMillis()
        val used = HashSet<Tracked>()
        val created = ArrayList<Tracked>()
        for (it in f.items) {
            // 1) même texte source ; 2) sinon même endroit (et texte proche de préférence)
            var m = tracked.firstOrNull { t -> t !in used && (t.key == it.key || t.pendingKey == it.key) }
            if (m == null) {
                var best: Tracked? = null
                var bestScore = 0f
                for (t in tracked) {
                    if (t in used) continue
                    val dist = hypot(t.tcx - it.cx, t.tcy - it.cy)
                    val near = dist < maxOf(it.h, t.th, minOf(it.w, t.tw) * 0.4f)
                    val ov = overlap(t, it)
                    if (!near && ov < 0.35f) continue
                    val score = ov + similarity(t.source, it.source) + (if (near) 0.3f else 0f)
                    if (score > bestScore) {
                        bestScore = score; best = t
                    }
                }
                m = best
            }
            if (m != null) {
                updateTracked(m, it, now)
                used.add(m)
            } else {
                val lu = lum(it.bg)
                val t = Tracked(
                    it.key, it.source, it.text, it.cx, it.cy, it.w, it.h, it.angle,
                    it.cx, it.cy, it.w, it.h, it.angle, it.bg, if (lu > 140) Color.rgb(20, 20, 24) else Color.WHITE, now
                )
                tracked.add(t); used.add(t); created.add(t)
            }
        }
        // Un nouveau bloc posé sur un ancien bloc non revu (blocs regroupés ou séparés) : l'ancien s'efface vite
        if (created.isNotEmpty()) {
            for (old in tracked) {
                if (old in used) continue
                for (c in created) {
                    val item = LiveTranslator.Item(c.key, c.source, c.text, c.tcx, c.tcy, c.tw, c.th, 0f, c.bg, c.fg)
                    if (overlap(old, item) > 0.5f) {
                        old.expireAt = minOf(old.expireAt, now + 350)
                        break
                    }
                }
            }
        }
        postInvalidateOnAnimation()
    }

    private fun updateTracked(m: Tracked, it: LiveTranslator.Item, now: Long) {
        m.lastSeen = now
        m.expireAt = Long.MAX_VALUE
        m.seenCount++
        if (it.text == m.text) {
            m.key = it.key; m.source = it.source
            m.pendingText = null; m.pendingCount = 0
        } else {
            // Le texte change : on attend qu'il soit lu pareil plusieurs fois de suite avant de remplacer
            if (it.text == m.pendingText) m.pendingCount++
            else {
                m.pendingText = it.text; m.pendingSource = it.source; m.pendingKey = it.key; m.pendingCount = 1
            }
            val young = now - m.createdAt < 400 && m.seenCount <= 2
            if (m.pendingCount >= CONFIRM || young) {
                m.text = it.text; m.source = it.source; m.key = it.key
                m.pendingText = null; m.pendingCount = 0
            }
        }
        // Position : on ignore les petits tremblements de l'OCR, on suit les vrais mouvements
        val moveTol = maxOf(srcW, srcH) * 0.012f
        if (abs(it.cx - m.tcx) > moveTol || abs(it.cy - m.tcy) > moveTol) {
            m.tcx = it.cx; m.tcy = it.cy
        }
        if (abs(it.w - m.tw) > m.tw * 0.06f || abs(it.h - m.th) > m.th * 0.08f) {
            m.tw = it.w; m.th = it.h
        }
        if (abs(it.angle - m.tangle) > 2f) m.tangle = it.angle
        // Couleurs : lissées, et le texte ne bascule noir/blanc qu'en cas de vrai changement de fond
        m.bg = mix(m.bg, it.bg, 0.3f)
        val lu = lum(m.bg)
        val dark = Color.rgb(20, 20, 24)
        if (m.fg == dark && lu < 115) m.fg = Color.WHITE
        else if (m.fg != dark && lu > 165) m.fg = dark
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
            val map = OverlayGeometry.fillCenter(srcW, srcH, width, height)
            val visible = ArrayList<Tracked>()
            val it = tracked.iterator()
            while (it.hasNext()) {
                val t = it.next()
                val alive = frozen || (now - t.lastSeen < KEEP_MS && now < t.expireAt)
                val targetAlpha = if (alive) 1f else 0f
                if (!frozen) {
                    t.cx += (t.tcx - t.cx) * LERP; t.cy += (t.tcy - t.cy) * LERP
                    t.w += (t.tw - t.w) * LERP; t.h += (t.th - t.h) * LERP
                    t.angle += (t.tangle - t.angle) * LERP
                    t.alpha += (targetAlpha - t.alpha) * (if (alive) 0.35f else 0.2f)
                    if (abs(t.tcx - t.cx) > 0.5f || abs(t.tcy - t.cy) > 0.5f || abs(t.tw - t.w) > 0.5f ||
                        abs(targetAlpha - t.alpha) > 0.02f
                    ) animating = true
                    else t.alpha = targetAlpha
                }
                if (!alive && t.alpha < 0.03f) {
                    it.remove(); continue
                }
                if (alive && !frozen) waitExpiry = true
                if (measure(t, map)) visible.add(t)
            }
            // Cartes lisibles : jamais l'une sur l'autre, toujours dans l'écran
            val boxes = visible.map { OverlayGeometry.Box(it.sx - it.halfW, it.sy - it.halfH, it.sx + it.halfW, it.sy + it.halfH) }
            val shifts = OverlayGeometry.avoidOverlaps(boxes, height.toFloat(), 2f * density)
            for ((i, t) in visible.withIndex()) {
                var x = t.sx
                if (x - t.halfW < 0f) x = t.halfW
                if (x + t.halfW > width) x = maxOf(t.halfW, width - t.halfW)
                drawItem(canvas, t, x, t.sy + shifts[i])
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
        // Tant qu'il y a des traductions à l'écran, on redessine (lissage + disparition douce après 1,3 s sans le revoir)
        if (animating) postInvalidateOnAnimation()
        else if (waitExpiry) postInvalidateDelayed(100)
    }

    /** Taille et place à l'écran d'une carte ; faux si elle est trop petite pour être lue. */
    private fun measure(t: Tracked, map: OverlayGeometry.Mapping): Boolean {
        val bw = minOf(t.w * map.scale, width.toFloat() - 8f * density)
        val bh = t.h * map.scale
        if (bw < 6f || bh < 4f) return false
        val layout = fit(t, bw, bh) ?: return false
        val pad = maxOf(3f * density, minOf(bh, layout.height.toFloat()) * 0.12f)
        val drawH = maxOf(bh, layout.height.toFloat())
        t.bw = bw; t.pad = pad; t.drawH = drawH
        t.sx = map.x(t.cx); t.sy = map.y(t.cy)
        // Carte inclinée : on réserve son encombrement à l'écran
        val rad = Math.toRadians(t.angle.toDouble())
        val c = abs(kotlin.math.cos(rad)).toFloat(); val s = abs(kotlin.math.sin(rad)).toFloat()
        val hw = bw / 2 + pad; val hh = drawH / 2 + pad
        t.halfW = hw * c + hh * s; t.halfH = hw * s + hh * c
        return true
    }

    private fun drawItem(canvas: Canvas, t: Tracked, x: Float, y: Float) {
        val layout = t.layout ?: return
        val bw = t.bw
        val pad = t.pad
        val drawH = t.drawH
        val a = (t.alpha * 255).toInt().coerceIn(0, 255)
        canvas.save()
        canvas.translate(x, y)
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

    /** Plus grande taille de texte qui tient dans le cadre (au moins 11 sp ; au-delà, le cadre s'agrandit). */
    private fun fit(t: Tracked, bw: Float, bh: Float): StaticLayout? {
        val wi = bw.toInt().coerceAtLeast(1)
        val key = "${t.text}|${(bw / 6).toInt()}|${(bh / 6).toInt()}"
        if (key == t.layoutKey) t.layout?.let { if (it.width == wi || abs(it.width - wi) < 8) return it }
        t.paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val minPx = 11f * scaledDensity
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
