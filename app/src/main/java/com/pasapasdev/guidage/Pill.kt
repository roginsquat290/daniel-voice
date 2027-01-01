package com.pasapasdev.guidage

import android.annotation.SuppressLint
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

/** Le bouton posé en haut de l'écran pendant que Guidâge regarde ou refait une tâche, et sa question avant un geste qui engage. */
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

    @SuppressLint("SetTextI18n")
    internal fun card(question: String, detail: String, onAnswer: (Boolean) -> Unit): View {
        val openedAt = SystemClock.uptimeMillis()
        val look = look
        fun line(t: String, size: Float, color: Int) = TextView(look).steady().apply { text = t; textSize = size; setTextColor(color); setLineSpacing(0f, 1.1f); setPadding(0, 0, 0, dp(8)) }
        fun choice(t: String, yes: Boolean) = Button(look).apply {
            text = t; isAllCaps = false; textSize = 17f; setTextColor(Color.WHITE); stateListAnimator = null; minHeight = dp(56); minimumHeight = dp(56)
            tag = if (yes) "question:oui" else "question:non"
            background = rect(if (yes) AppScreen.GREEN else AppScreen.NIGHT_FIELD, 24, if (yes) AppScreen.CORAL else AppScreen.NIGHT_STROKE)
            filterTouchesWhenObscured = true
            // Un doigt déjà en route vers l'appli ne doit pas répondre à la place de l'utilisateur
            setOnClickListener { if (SystemClock.uptimeMillis() - openedAt >= 600) onAnswer(yes) }
        }
        val card = LinearLayout(look).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16)); background = rect(AppScreen.NIGHT, 22, AppScreen.CORAL); filterTouchesWhenObscured = true
            addView(line(question, 18f, Color.WHITE).apply { setTypeface(typeface, Typeface.BOLD) })
            if (detail.isNotBlank() && detail !in question) addView(line(detail, 15f, AppScreen.NIGHT_SOFT).apply { maxLines = 6 })
            addView(LinearLayout(look).apply {
                addView(choice(tr("Non"), false), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(choice(tr("Oui"), true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(10) })
            })
            addView(line(tr("Sans réponse, je ne fais rien."), 14f, AppScreen.NIGHT_SOFT).apply { setPadding(0, dp(8), 0, 0) })
        }
        return LinearLayout(look).apply { setPadding(dp(12), 0, dp(12), 0); addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)) }
    }

    private companion object { const val ANSWER_MS = 60_000L }
}
