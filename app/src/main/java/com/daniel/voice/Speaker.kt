package com.daniel.voice

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.UUID

/** Synthèse vocale : Daniel répond à voix haute. */
class Speaker(context: Context, private val prefs: Prefs) {
    private val main = Handler(Looper.getMainLooper())
    private var ready = false
    private val pending = mutableListOf<Pair<String, (() -> Unit)?>>()
    private val callbacks = mutableMapOf<String, () -> Unit>()

    @Volatile
    var speaking = false
        private set

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
            ready = true
            applyLanguage()
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {
                    speaking = true
                }

                override fun onDone(id: String?) = finished(id)

                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) = finished(id)
            })
            pending.toList().forEach { speak(it.first, it.second) }
            pending.clear()
        }
    }

    private fun applyLanguage() {
        val loc = Locale.forLanguageTag(prefs.language)
        val r = tts.setLanguage(loc)
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.setLanguage(Locale.FRENCH)
        }
    }

    private fun finished(id: String?) {
        speaking = false
        val cb = synchronized(callbacks) { id?.let { callbacks.remove(it) } }
        if (cb != null) main.post(cb)
    }

    /** Dit le texte puis appelle [onDone] (sur le thread principal). */
    fun speak(text: String, onDone: (() -> Unit)? = null) {
        if (text.isBlank() || !prefs.speakReplies) {
            onDone?.let { main.post(it) }
            return
        }
        if (!ready) {
            pending.add(text to onDone)
            return
        }
        val id = UUID.randomUUID().toString()
        if (onDone != null) synchronized(callbacks) { callbacks[id] = onDone }
        speaking = true
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), id)
    }

    fun stop() {
        tts.stop()
        speaking = false
    }

    fun shutdown() {
        tts.stop()
        tts.shutdown()
    }
}
