package com.pasapasdev.guidage

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** La bulle de Guidâge, et sa pointe vers le dessin qui est dessous : pour s'entraîner ([Rehearsal]) ou regarder un geste ([DemoView]). [name] : son nom pour les tests. */
@SuppressLint("ViewConstructor")
internal class SpeechBubble(ctx: Context, name: String) : LinearLayout(ctx) {
    private val d = resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()

    private val message = TextView(ctx).steady().apply {
        textSize = 20f; setTextColor(0xFFFFFFFF.toInt()); setTypeface(typeface, Typeface.BOLD); setLineSpacing(0f, 1.1f); tag = name
        setPadding(dp(18), dp(14), dp(18), dp(14))
        background = GradientDrawable().apply { setColor(AppScreen.NIGHT); cornerRadius = 20 * d; setStroke(dp(2), AppScreen.CORAL) }
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val tip = object : View(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AppScreen.CORAL }
        private val path = Path()
        override fun onDraw(canvas: Canvas) {
            val x = if (end) width - 58 * d else width / 2f
            path.rewind(); path.moveTo(x - 13 * d, 0f); path.lineTo(x + 13 * d, 0f); path.lineTo(x, height.toFloat()); path.close()
            canvas.drawPath(path, paint)
        }
    }

    /** Ce qu'elle dit. */
    var said: String
        get() = message.text.toString()
        set(v) { message.text = v }
    /** Elle parle d'un endroit du dessin. */
    var points = true
        set(v) { field = v; tip.visibility = if (v) View.VISIBLE else View.INVISIBLE }
    /** Cet endroit est au bout de la ligne, à droite. */
    var end = false
        set(v) { field = v; tip.invalidate() }

    init {
        orientation = VERTICAL
        addView(message, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(tip, LayoutParams(LayoutParams.MATCH_PARENT, dp(14)).apply { topMargin = -dp(2) })
    }
}
