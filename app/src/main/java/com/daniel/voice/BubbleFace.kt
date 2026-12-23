package com.daniel.voice

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.abs
import kotlin.math.sin

/**
 * Le visage de Daniel, dans la bulle flottante : deux yeux et une bouche qui montrent ce qu'il fait.
 * Attente : regard calme, clignements. Écoute : yeux grands ouverts, bouche suit la voix.
 * Réflexion : regard en haut à droite. Parole : bouche qui bouge. Pause : yeux fermés.
 * Dessin vectoriel simple, aux couleurs de Daniel (indigo vers cyan), sans caméra.
 */
class BubbleFace(context: Context) : View(context) {

    var state = Bubble.State.WAITING
        set(v) {
            if (field != v) { field = v; invalidate() }
        }

    /** Niveau de la voix entendue (0 à 1), pendant l'écoute. */
    var level = 0f
        set(v) {
            field = v.coerceIn(0f, 1f)
            if (state == Bubble.State.LISTENING) invalidate()
        }

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.argb(120, 255, 255, 255) }
    private val eye = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
    }
    private val oval = RectF()
    private var nextBlinkAt = SystemClock.uptimeMillis() + 3000

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        bg.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), 0xFF5B5BF7.toInt(), 0xFF22D3EE.toInt(), Shader.TileMode.CLAMP)
        ring.strokeWidth = w * 0.04f
        line.strokeWidth = w * 0.06f
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2
        val cy = h / 2
        val r = minOf(w, h) / 2
        val now = SystemClock.uptimeMillis()

        bg.alpha = if (state == Bubble.State.PAUSED || state == Bubble.State.WAITING) 200 else 255
        canvas.drawCircle(cx, cy, r, bg)
        if (state == Bubble.State.LISTENING) {
            ring.alpha = (120 + 135 * level).toInt()
            canvas.drawCircle(cx, cy, r * (0.9f + 0.08f * level), ring)
        }

        // Regard : vers le haut à droite quand il réfléchit
        val lookX = if (state == Bubble.State.THINKING) r * 0.10f else 0f
        val lookY = if (state == Bubble.State.THINKING) -r * 0.10f else 0f
        val eyeY = cy - r * 0.18f + lookY
        val eyeDx = r * 0.32f
        val eyeW = r * (if (state == Bubble.State.LISTENING) 0.17f else 0.14f)
        var eyeH = r * (if (state == Bubble.State.LISTENING) 0.26f else 0.22f)

        // Clignement de temps en temps (attente et parole)
        if (now >= nextBlinkAt) nextBlinkAt = now + 2500 + (now % 3000)
        val blinking = (state == Bubble.State.WAITING || state == Bubble.State.SPEAKING) && nextBlinkAt - now < 140
        if (blinking) eyeH *= 0.15f

        for (side in listOf(-1, 1)) {
            val ex = cx + side * eyeDx + lookX
            if (state == Bubble.State.PAUSED) {
                canvas.drawLine(ex - eyeW, eyeY, ex + eyeW, eyeY, line)
            } else {
                oval.set(ex - eyeW, eyeY - eyeH, ex + eyeW, eyeY + eyeH)
                canvas.drawOval(oval, eye)
            }
        }

        // Bouche
        val my = cy + r * 0.38f
        val mw = r * 0.30f
        when (state) {
            Bubble.State.SPEAKING -> {
                val open = r * (0.06f + 0.10f * abs(sin(now / 90.0)).toFloat())
                oval.set(cx - mw * 0.7f, my - open, cx + mw * 0.7f, my + open)
                canvas.drawOval(oval, eye)
            }
            Bubble.State.LISTENING -> {
                val open = r * (0.04f + 0.12f * level)
                oval.set(cx - mw * 0.45f, my - open, cx + mw * 0.45f, my + open)
                canvas.drawOval(oval, eye)
            }
            Bubble.State.THINKING -> canvas.drawLine(cx - mw * 0.6f, my, cx + mw * 0.6f, my, line)
            else -> {
                oval.set(cx - mw, my - r * 0.22f, cx + mw, my + r * 0.10f)
                canvas.drawArc(oval, 25f, 130f, false, line)
            }
        }

        // Animation continue seulement quand c'est utile (parole, attente pour les clignements)
        when (state) {
            Bubble.State.SPEAKING -> postInvalidateDelayed(60)
            Bubble.State.WAITING -> postInvalidateDelayed(maxOf(40L, minOf(nextBlinkAt - now, 400L)))
            else -> {}
        }
    }
}
