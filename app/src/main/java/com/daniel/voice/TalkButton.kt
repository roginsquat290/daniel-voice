package com.daniel.voice

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.SystemClock
import android.view.Gravity
import android.widget.TextView

/**
 * « Arrêter la lecture », puis « Continuer la lecture » : au doigt, la même chose que « Daniel, stop » et « continue ».
 * Visible seulement pendant que Daniel lit, ou quand il vient d'être coupé. [wanted] : le texte est assez long pour en avoir besoin.
 */
@SuppressLint("ViewConstructor", "AppCompatCustomView") // l'appli n'utilise pas AppCompat
class TalkButton(ctx: Context, private val wanted: () -> Boolean, read: (String) -> Unit) : TextView(ctx) {

    private val prefs = Prefs(ctx)
    private val born = SystemClock.elapsedRealtime()
    private val look = object : Runnable {
        override fun run() { refresh(); postDelayed(this, 300) }
    }

    init {
        tag = "lecture"
        textSize = 14f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        visibility = GONE
        setOnClickListener {
            if (Speaker.talking) Speaker.hushAll() else Speaker.takeRest()?.let(read)
            refresh()
        }
    }

    private fun refresh() {
        val talking = Speaker.talking
        visibility = if (wanted() && (talking || Speaker.cutSince(born))) VISIBLE else GONE
        val byVoice = VoiceService.isRunning && prefs.bargeIn && prefs.wakeWordEnabled
        val label = if (!talking) "Continuer la lecture" else if (byVoice) "Arrêter la lecture, ou dis « ${prefs.wakeWord}, stop »" else "Arrêter la lecture"
        if (text.toString() != label) text = label
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); look.run() }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); removeCallbacks(look) }
}
