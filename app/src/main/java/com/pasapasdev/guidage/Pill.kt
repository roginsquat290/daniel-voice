package com.pasapasdev.guidage

import android.app.KeyguardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Ce que Guidâge pose par-dessus les autres applis : le bouton « Je regarde », sa question avant un geste qui engage, et un rappel ([Reminders]). */
class Pill(private val ctx: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val wm = ctx.getSystemService(WindowManager::class.java)
    /** Suit le choix des grandes lettres, qui peut changer pendant que le service tourne. */
    private val look get() = Letters.on(ctx)
    private var view: View? = null

    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()
    private fun rect(color: Int, radius: Int, stroke: Int) = GradientDrawable().apply { cornerRadius = dp(radius).toFloat(); setColor(color); setStroke(dp(2), stroke) }

    fun show(text: String, onTap: () -> Unit) = main.post {
        val now = view
        if (now is Button) { now.text = text; now.setOnClickListener { onTap() }; return@post }
        put(Button(look).apply {
            this.text = text; isAllCaps = false; textSize = 15f; setTextColor(Color.WHITE); stateListAnimator = null; tag = "pastille"
            setPadding(dp(18), dp(10), dp(18), dp(10)); minHeight = dp(48); minimumHeight = dp(48)
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_stop, 0, 0, 0)
            compoundDrawableTintList = ColorStateList.valueOf(AppScreen.CORAL); compoundDrawablePadding = dp(8)
            background = rect(AppScreen.NIGHT, 24, AppScreen.CORAL)
            filterTouchesWhenObscured = true
            setOnClickListener { onTap() }
        }, Gravity.TOP, wide = false)
    }.let { }

    fun hide() = main.post { clear() }.let { }

    private fun clear() {
        view?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        view = null
    }

    private fun put(v: View, side: Int, wide: Boolean) {
        clear()
        val w = if (wide) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT
        val p = WindowManager.LayoutParams(
            w, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Sans prise de focus : le champ de l'appli et son clavier restent en place
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply { gravity = side or Gravity.CENTER_HORIZONTAL; y = dp(if (wide) 16 else 56); title = "Guidâge" }
        try { wm.addView(v, p); view = v } catch (_: Exception) {}
    }

    /** Pose la question et attend la réponse, hors du fil principal. Sans réponse, ou téléphone verrouillé : non. */
    fun ask(question: String, detail: String, cancelled: () -> Boolean): Boolean {
        if (ctx.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true) return false
        val answers = LinkedBlockingQueue<Boolean>()
        main.post { put(card(question, detail) { answers.offer(it) }, Gravity.BOTTOM, wide = true) }
        Say.aloud(ctx, question)
        val until = SystemClock.uptimeMillis() + ANSWER_MS
        try {
            while (!cancelled() && SystemClock.uptimeMillis() < until) answers.poll(200, TimeUnit.MILLISECONDS)?.let { return it }
            return false
        } finally {
            hide()
        }
    }

    /** Un bouton de la carte. [primary] : ce qu'elle propose d'abord. */
    class Choice(val label: String, val tag: String, val primary: Boolean, val onTap: () -> Unit)

    /** Une carte qui reste jusqu'à ce qu'un bouton soit touché : [text] en grand, et ses boutons l'un sous l'autre. */
    fun panel(title: String, text: String, choices: List<Choice>) = main.post { put(panelView(title, text, choices), Gravity.BOTTOM, wide = true) }.let { }

    internal fun panelView(title: String, text: String, choices: List<Choice>): View = Sheet().run {
        box.addView(line(title, 15f, AppScreen.NIGHT_SOFT))
        box.addView(line(text, 24f, Color.WHITE).apply { setTypeface(typeface, Typeface.BOLD); maxLines = 6; tag = "rappel:texte" })
        choices.forEach { c -> box.addView(choice(c), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) }) }
        whole()
    }

    internal fun card(question: String, detail: String, onAnswer: (Boolean) -> Unit): View = Sheet().run {
        box.addView(line(question, 18f, Color.WHITE).apply { setTypeface(typeface, Typeface.BOLD) })
        if (detail.isNotBlank() && detail !in question) box.addView(line(detail, 15f, AppScreen.NIGHT_SOFT).apply { maxLines = 6 })
        box.addView(LinearLayout(look).apply {
            addView(choice(Choice(tr("Non"), "question:non", false) { onAnswer(false) }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(choice(Choice(tr("Oui"), "question:oui", true) { onAnswer(true) }), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(10) })
        })
        box.addView(line(tr("Sans réponse, je ne fais rien."), 14f, AppScreen.NIGHT_SOFT).apply { setPadding(0, dp(8), 0, 0) })
        whole()
    }

    /** Le fond de ces cartes, et de quoi les remplir. */
    private inner class Sheet {
        private val openedAt = SystemClock.uptimeMillis()
        val look = this@Pill.look
        val box = LinearLayout(look).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16)); background = rect(AppScreen.NIGHT, 22, AppScreen.CORAL); filterTouchesWhenObscured = true
        }

        fun line(t: String, size: Float, color: Int) = TextView(look).steady().apply { text = t; textSize = size; setTextColor(color); setLineSpacing(0f, 1.1f); setPadding(0, 0, 0, dp(8)) }

        fun choice(c: Choice) = Button(look).apply {
            text = c.label; isAllCaps = false; textSize = 17f; setTextColor(Color.WHITE); stateListAnimator = null; minHeight = dp(56); minimumHeight = dp(56)
            tag = c.tag
            background = rect(if (c.primary) AppScreen.GREEN else AppScreen.NIGHT_FIELD, 24, if (c.primary) AppScreen.CORAL else AppScreen.NIGHT_STROKE)
            filterTouchesWhenObscured = true
            // Un doigt déjà en route vers l'appli ne doit pas répondre à la place de l'utilisateur
            setOnClickListener { if (SystemClock.uptimeMillis() - openedAt >= 600) c.onTap() }
        }

        fun whole(): View = LinearLayout(look).apply { setPadding(dp(12), 0, dp(12), 0); addView(box, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)) }
    }

    private companion object { const val ANSWER_MS = 60_000L }
}
