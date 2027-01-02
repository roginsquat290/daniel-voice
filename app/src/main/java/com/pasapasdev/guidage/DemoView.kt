package com.pasapasdev.guidage

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.Button
import android.widget.LinearLayout

/**
 * Les gestes d'une réponse, dessinés et animés, un par un : la bulle dit quoi faire, le dessin le montre ([DemoPainter]), et la personne
 * passe au suivant quand elle a compris. Chaque geste repasse quelques fois, puis s'arrête sur l'instant qui en dit le plus. Rien ne bouge
 * si les animations du téléphone sont coupées, ou si le dessin n'est pas à l'écran.
 */
@SuppressLint("ViewConstructor")
internal class DemoView(ctx: Context, private val scenes: List<Demo.Scene>, brand: ReadyAnswers.Brand, private val onSay: (String) -> Unit) : LinearLayout(ctx) {

    private val d = resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()

    private val bubble = SpeechBubble(ctx, "geste:bulle")
    private val painter = DemoPainter(ctx, brand, low = ReadyAnswers.Brand.powerFirst(Build.MANUFACTURER)) { name -> icon(ctx, name) }
    private val stage = Stage(ctx)
    private val before = key("geste:precedent", R.drawable.ic_arrow_back) { go(at - 1) }
    private val after = key("geste:suivant", 0) { forward() }

    /** Le geste affiché. */
    var at = 0
        private set
    /** Ce que dit la bulle maintenant. */
    val said: String get() = bubble.said
    private val last: Boolean get() = at == scenes.lastIndex
    /** Plusieurs façons de faire la même chose : elles ne se comptent pas. */
    private val ways = scenes.any { it.other }

    init {
        orientation = VERTICAL
        addView(bubble, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(stage, LayoutParams(LayoutParams.MATCH_PARENT, dp(DemoPainter.HEIGHT.toInt() + 2 * EDGE)).apply { topMargin = dp(4) })
        addView(LinearLayout(ctx).apply {
            addView(before, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
            addView(after, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        draw()
    }

    private fun key(name: String, icon: Int, onClick: () -> Unit) = Button(context).apply {
        tag = name
        text = tr("Précédent")
        AppScreen.style(this, primary = false)
        textSize = 17f; minHeight = dp(56); minimumHeight = dp(56)
        mark(icon)
        setOnClickListener { onClick() }
    }

    private fun Button.mark(icon: Int) {
        setCompoundDrawablesRelativeWithIntrinsicBounds(if (icon != 0) context.getDrawable(icon) else null, null, null, null)
        compoundDrawableTintList = textColors
    }

    private fun draw() {
        val s = scenes[at]
        bubble.said = words(at)
        bubble.points = s.move != Demo.Move.NONE
        before.visibility = if (at > 0) View.VISIBLE else View.GONE
        after.text = when { last -> tr("Revoir"); scenes[at + 1].other -> tr("Voir une autre façon"); else -> tr("Suivant") }
        AppScreen.style(after, primary = !last)
        after.textSize = 17f; after.minHeight = dp(56); after.minimumHeight = dp(56)
        after.mark(if (last) R.drawable.ic_refresh else 0)
        stage.play()
    }

    private fun words(i: Int) = scenes[i].say.let { if (scenes.size > 1 && !ways) tr("{0} sur {1}. {2}", i + 1, scenes.size, it) else it }

    private fun go(to: Int) { at = to.coerceIn(0, scenes.lastIndex); draw(); onSay(said); if (!last) Say.prepare(context, words(at + 1)) }
    /** Un seul geste repasse ; à la fin de plusieurs, on repart du premier. */
    private fun forward() = go(if (last) 0 else at + 1)

    /** Le dessin. Un doigt posé dessus passe à la suite, comme sur un vrai écran. */
    private inner class Stage(ctx: Context) : View(ctx) {
        private var since = 0L
        private val seen = Rect()

        init {
            tag = "geste:dessin"
            background = GradientDrawable().apply { setColor(AppScreen.CARD); cornerRadius = 22 * d; setStroke(dp(1), AppScreen.STROKE) }
            clipToOutline = true
            // La bulle dit déjà tout
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            setOnClickListener { forward() }
        }

        fun play() { since = 0L; invalidate() }

        override fun onDraw(canvas: Canvas) {
            val s = scenes[at]
            val now = SystemClock.uptimeMillis()
            if (since == 0L) since = now
            val length = DemoPainter.length(s)
            val moves = ValueAnimator.areAnimatorsEnabled() && now - since < TIMES * length
            canvas.save()
            canvas.translate(0f, EDGE * d)
            painter.draw(canvas, s, if (moves) (now - since) % length / length.toFloat() else DemoPainter.still(s), width / d)
            canvas.restore()
            when {
                !moves -> {}
                getGlobalVisibleRect(seen) -> postInvalidateOnAnimation()
                // Plus bas ou plus haut dans la page : le geste repartira du début
                else -> { since = 0L; postInvalidateDelayed(AWAY_MS) }
            }
        }
    }

    private companion object {
        const val EDGE = 10
        const val TIMES = 8
        const val AWAY_MS = 400L

        /** La vraie icône d'une appli installée. */
        fun icon(ctx: Context, name: String) = try {
            AppNames.exact(name, InstalledApps.of(ctx).all())?.let { ctx.packageManager.getApplicationIcon(it.pkg) }
        } catch (_: Exception) {
            null
        }
    }
}
