package com.daniel.voice

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Ajouter Gemini, sur une seule page : un grand bouton ouvre la page de Google, où l'anneau montre quoi toucher ([KeyCoach]) ; au retour, la
 * clé copiée est prise et vérifiée toute seule. Les étapes par écrit et le collage à la main restent là pour qui préfère.
 */
class AiSetupActivity : KeyScreen() {

    companion object {
        fun intent(ctx: Context): Intent = Intent(ctx, AiSetupActivity::class.java)
    }

    private var field: EditText? = null
    private lateinit var result: TextView
    private lateinit var over: LinearLayout
    /** Ce qui ne sert plus une fois la clé acceptée. */
    private lateinit var steps: LinearLayout

    override fun tour() = if (prefs.geminiReady) null else Tour.ADD_AI

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen()
        topBar(tr("Ajouter Gemini"), tr("L'IA gratuite de Google"), help = true)
        para(tr("Gemini répond à toutes tes questions, et trouve les chemins que je ne connais pas par cœur."), 18f).setTextColor(INK)
        over = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }.also { page.addView(it, lpFull()) }
        container = over
        button(tr("Continuer"), primary = true) { finish() }.icon(R.drawable.ic_check).apply { big(); tag = "ia:continuer" }
        container = page
        result = para("", 17f).apply { visibility = View.GONE; tag = "ia:etat"; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        steps = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also { page.addView(it, lpFull()) }
        container = steps
        section(tr("Avant de commencer"), R.drawable.ic_shield) {
            para(tr("Il faut un compte Google, et avoir 18 ans ou plus. C'est gratuit, sans carte bancaire."), 16f)
            GeminiKey.PRIVACY.forEach { para(it, 16f) }
        }
        button(tr("Commencer, je t'accompagne"), primary = true) { getKey() }.icon(R.drawable.ic_hand).apply { big(); tag = "ia:commencer" }
        para(tr("La page de Google va s'ouvrir. J'entoure ce qu'il faut toucher, et tu reviens ici à la fin."), 16f)
        collapsible(tr("Les étapes par écrit"), "ia:etapes") {
            GeminiKey.STEPS.forEachIndexed { i, t -> para("${i + 1}. $t", 16f) }
            button("Ouvrir Google AI Studio") { open(Intent(Intent.ACTION_VIEW, Uri.parse(GeminiKey.URL))) }.icon(R.drawable.ic_web).tag = "ia:studio"
        }
        collapsible(tr("J'ai déjà une clé"), "ia:deja") {
            field = field(tr("Ta clé Gemini"), prefs.apiKey, password = true).apply {
                contentDescription = tr("Ta clé Gemini"); tag = "ia:cle"
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun afterTextChanged(s: Editable) {
                        val key = GeminiKey.normalize(s.toString())
                        // Le résultat affiché parlait de l'ancienne clé
                        if (key != prefs.apiKey) result.visibility = View.GONE
                        prefs.apiKey = key
                    }
                })
            }
            button(tr("Coller ma clé")) { paste() }.icon(R.drawable.ic_copy).tag = "ia:coller"
            button(tr("Vérifier ma clé")) { if (prefs.geminiReady) check() else toast(tr("Il n'y a pas encore de clé.")) }.icon(R.drawable.ic_check).tag = "ia:verifier"
        }
        container = page
    }

    /** « Coller ma clé » : prend le presse-papiers, enlève les espaces, enregistre, puis demande à Google si la clé marche. */
    private fun paste() {
        val raw = clipboardText()
        val key = GeminiKey.fromPaste(raw)
        when {
            raw.isBlank() -> toast("Rien n'est copié. Copie d'abord ta clé sur la page de Google.", true)
            key == null -> toast(GeminiKey.notAKey(raw), true)
            else -> useKey(key)
        }
    }

    override fun onKey(key: String) { field?.setText(key); check() }

    override fun onNoKey() = say(tr("Je n'ai pas trouvé de clé copiée. Touche « Commencer » pour y retourner : il reste à toucher le bouton qui copie la clé."), RUST)

    private fun say(text: String, color: Int) {
        result.visibility = View.VISIBLE
        result.setTextColor(color); result.text = text
        if (color != SOFT) Say.aloud(this, text)
    }

    private fun check() {
        say("Je vérifie la clé auprès de Google…", SOFT)
        checkKey(prefs.apiKey) {
            say(it.message, if (it.ok) GREEN else RUST)
            over.visibility = if (it.ok) View.VISIBLE else View.GONE
            steps.visibility = if (it.ok) View.GONE else View.VISIBLE
        }
    }
}
