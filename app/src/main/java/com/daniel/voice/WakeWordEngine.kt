package com.daniel.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService

/**
 * Écoute permanente hors ligne (Vosk, modèle français intégré à l'appli).
 * Contrairement à la reconnaissance Google, elle ne fait aucun bip et ne coupe jamais le micro.
 * Elle transcrit en continu ; dès qu'une phrase contient « Daniel », on prévient [onPhrase].
 */
class WakeWordEngine(
    private val context: Context,
    /** Phrase entendue en entier (texte en minuscules, sans ponctuation). */
    private val onPhrase: (String) -> Unit,
    /** Texte partiel, pour l'affichage. */
    private val onPartial: (String) -> Unit,
    private val onFailure: (String) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private var model: Model? = null
    private var service: SpeechService? = null

    /** Gardé d'une écoute à l'autre (le recréer coûte du temps à chaque reprise). */
    private var rec: Recognizer? = null
    private var loading = false
    private var wantRunning = false

    val ready: Boolean get() = model != null

    /** Le modèle déjà chargé, pour [BargeIn]. */
    val loaded: Model? get() = model
    val running: Boolean get() = service != null

    /** Charge le modèle (copie depuis l'APK la première fois, quelques secondes). */
    fun load(then: () -> Unit = {}) {
        if (model != null) {
            then(); return
        }
        if (loading) return
        loading = true
        try {
            StorageService.unpack(context, "model-fr", "model-fr",
                { m: Model ->
                    loading = false
                    model = m
                    main.post(then)
                },
                { e: java.io.IOException ->
                    loading = false
                    main.post { onFailure("Modèle vocal hors ligne indisponible : ${e.message}") }
                })
        } catch (t: Throwable) {
            loading = false
            onFailure("Modèle vocal hors ligne indisponible : ${t.message}")
        }
    }

    fun start() {
        wantRunning = true
        val m = model ?: run {
            load { if (wantRunning) start() }
            return
        }
        if (service != null) return
        try {
            val r = rec?.also { it.reset() } ?: Recognizer(m, SAMPLE_RATE).also { rec = it }
            val s = SpeechService(r, SAMPLE_RATE)
            s.startListening(listener)
            service = s
        } catch (t: Throwable) {
            service = null
            try {
                rec?.close()
            } catch (_: Throwable) {
            }
            rec = null
            onFailure("Impossible d'ouvrir le micro : ${t.message}")
        }
    }

    /** Libère le micro (pour laisser la place à la reconnaissance Google ou à la synthèse vocale). */
    fun stop() {
        wantRunning = false
        val s = service ?: return
        service = null
        try {
            s.stop()
            s.shutdown()
        } catch (_: Throwable) {
        }
    }

    fun destroy() {
        stop()
        try {
            rec?.close()
        } catch (_: Throwable) {
        }
        rec = null
        try {
            model?.close()
        } catch (_: Throwable) {
        }
        model = null
    }

    private fun textOf(json: String?, key: String): String =
        try {
            JSONObject(json ?: "{}").optString(key)
        } catch (_: Exception) {
            ""
        }

    private val listener = object : RecognitionListener {
        override fun onPartialResult(hypothesis: String?) {
            val t = textOf(hypothesis, "partial")
            if (t.isNotBlank()) onPartial(t)
        }

        override fun onResult(hypothesis: String?) {
            val t = textOf(hypothesis, "text")
            if (t.isNotBlank()) onPhrase(t)
        }

        override fun onFinalResult(hypothesis: String?) {
            val t = textOf(hypothesis, "text")
            if (t.isNotBlank()) onPhrase(t)
        }

        override fun onError(exception: Exception?) {
            service = null
            onFailure("Erreur du micro : ${exception?.message}")
            if (wantRunning) main.postDelayed({ if (wantRunning) start() }, 2000)
        }

        override fun onTimeout() {
            service = null
            if (wantRunning) main.post { start() }
        }
    }

    companion object {
        const val SAMPLE_RATE = 16000f
    }
}
