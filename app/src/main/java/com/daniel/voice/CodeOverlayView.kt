package com.daniel.voice

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.view.View

/**
 * Encadre les codes QR et codes-barres repérés par la visionneuse.
 * Les coordonnées reçues sont celles de l'image analysée (redressée) ; l'aperçu est en FILL_CENTER.
 */
class CodeOverlayView(context: Context) : View(context) {

    /** Tant que c'est vrai (image figée), les cadres restent affichés. */
    var frozen = false
        set(v) {
            field = v
            if (!v) codesAt = SystemClock.uptimeMillis()
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private val tmp = RectF()
    private val codes = ArrayList<RectF>()
    private var codeW = 0
    private var codeH = 0
    private var codesAt = 0L
    private val codePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.rgb(34, 211, 238)
        strokeWidth = 3f * density
        strokeCap = Paint.Cap.ROUND
    }
    private val codeFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(40, 34, 211, 238) }

    fun clear() {
        codes.clear()
        invalidate()
    }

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
        if (codes.isEmpty() || codeW <= 0) return
        if (!frozen && SystemClock.uptimeMillis() - codesAt > 700) {
            codes.clear(); return
        }
        val scale = maxOf(width / codeW.toFloat(), height / codeH.toFloat())
        val ox = (width - codeW * scale) / 2f
        val oy = (height - codeH * scale) / 2f
        val r = 10 * density
        for (c in codes) {
            tmp.set(ox + c.left * scale - r / 2, oy + c.top * scale - r / 2, ox + c.right * scale + r / 2, oy + c.bottom * scale + r / 2)
            canvas.drawRoundRect(tmp, r, r, codeFill)
            canvas.drawRoundRect(tmp, r, r, codePaint)
        }
        if (!frozen) postInvalidateDelayed(100)
    }
}
