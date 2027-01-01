package com.pasapasdev.guidage

import android.content.Intent
import android.net.Uri
import android.os.Bundle

/** Un écran où s'ajoute la clé Gemini : les premiers pas et les paramètres. Aller la chercher chez Google, la reprendre au retour, la vérifier. */
abstract class KeyScreen : AppScreen() {

    private companion object { const val SENT = "parti_chercher_la_cle" }

    /** La personne est partie la créer : au retour, la clé copiée est prise sans poser de question. */
    private var sent = false
    private var looked = false
    private var declined: String? = null

    /** Une clé est choisie : la montrer, la vérifier. Elle est déjà enregistrée. */
    protected abstract fun onKey(key: String)

    /** Une clé copiée a sa place sur cet écran. */
    protected open val takesKeys get() = true

    /** De retour de chez Google sans clé copiée. */
    protected open fun onNoKey() {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sent = savedInstanceState?.getBoolean(SENT) == true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(SENT, sent)
    }

    /** Ouvre la page de Google. Avec le contrôle de l'écran, l'anneau et la bulle y montrent où toucher ([KeyCoach]). */
    protected fun getKey() {
        sent = true
        if (Hand.key(this, intent)) return
        open(Intent(Intent.ACTION_VIEW, Uri.parse(GeminiKey.URL)))
        toast(GeminiKey.NEXT, true)
    }

    protected fun useKey(key: String) {
        sent = false
        prefs.apiKey = key
        prefs.aiEnabled = true
        refreshAll()
        onKey(key)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Le presse-papiers n'est lisible qu'une fois la fenêtre au premier plan (Android 10+)
        if (!hasFocus || looked || !takesKeys) return
        looked = true
        // Avec une clé déjà en place, seulement au retour de chez Google : la personne vient peut-être d'en créer une nouvelle
        if (prefs.apiKey.isNotBlank() && !sent) return
        val key = GeminiKey.extract(clipboardText())?.takeIf { it != prefs.apiKey && it != declined }
        if (key == null) { if (sent) { sent = false; onNoKey() }; return }
        if (sent) { useKey(key); return }
        android.app.AlertDialog.Builder(this)
            .setTitle(tr("Utiliser la clé copiée ?"))
            .setMessage(tr("Une clé Gemini ({0}) est dans ton presse-papiers. La mettre dans Guidâge ?", GeminiKey.masked(key)))
            .setPositiveButton(tr("Utiliser")) { _, _ -> useKey(key) }
            .setNegativeButton(tr("Non merci")) { _, _ -> declined = key }
            .show()
    }

    override fun onStop() {
        super.onStop()
        looked = false   // on revient peut-être avec une clé copiée
    }

    /** Demande à Google si cette clé marche ; [told] reçoit la réponse si l'écran est toujours là et la clé toujours la même. */
    internal fun checkKey(key: String, told: (GeminiKey.Result) -> Unit) {
        Thread {
            val r = GeminiKey.check(key)
            ui.post { if (!isDestroyed && prefs.apiKey == key) told(r) }
        }.start()
    }
}
