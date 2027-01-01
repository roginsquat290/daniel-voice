package com.pasapasdev.guidage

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
 * Ajouter l'IA. D'abord celle qui est incluse ([IncludedAi]) : un seul « oui », et c'est prêt. Qui préfère sa propre clé Gemini, gratuite,
 * la crée sur une seconde page : un grand bouton ouvre la page de Google, où l'anneau montre quoi toucher ([KeyCoach]) ; au retour, la clé
 * copiée est prise et vérifiée toute seule. Les étapes par écrit et le collage à la main restent là pour qui préfère.
 */
class AiSetupActivity : KeyScreen() {

    companion object {
        private const val OWN = "ma_cle"

        fun intent(ctx: Context): Intent = Intent(ctx, AiSetupActivity::class.java)
        /** La page de la clé personnelle. */
        fun ownKey(ctx: Context): Intent = intent(ctx).putExtra(OWN, true)
    }

    private var field: EditText? = null
    private lateinit var result: TextView
    private lateinit var over: LinearLayout
    /** Ce qui ne sert plus une fois l'IA prête. */
    private lateinit var steps: LinearLayout

    /** Cette page parle de l'IA incluse, et non de la clé de la personne. */
    private var included = false
    override val takesKeys get() = !included

    override fun tour() = if (prefs.aiReady) null else if (included) Tour.INCLUDED_AI else Tour.ADD_AI

    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); render() }

    private fun render() {
        included = IncludedAi.available && !prefs.geminiReady && !intent.getBooleanExtra(OWN, false)
        refreshers.clear()
        setupScreen()
        if (included) topBar(tr("Ajouter l'IA"), tr("Sans compte et sans clé"), help = true) else topBar(tr("Ajouter Gemini"), tr("L'IA gratuite de Google"), help = true)
        para(tr("L'IA répond à toutes tes questions, et trouve les chemins que je ne connais pas par cœur."), 18f).setTextColor(INK)
        result = para("", 17f).apply { visibility = View.GONE; tag = "ia:etat"; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        over = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }.also { page.addView(it, lpFull()) }
        container = over
        button(tr("Continuer"), primary = true) { finish() }.icon(R.drawable.ic_check).apply { big(); tag = "ia:continuer" }
        container = page
        steps = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also { page.addView(it, lpFull()) }
        container = steps
        if (included) oneYes() else ownSteps()
        container = page
        if (included && AiRouter.ready(this)) {
            ready()
            ownKeyButton("ia:changer")
            button(tr("Ne plus utiliser l'IA")) { prefs.includedAi = false; render() }.icon(R.drawable.ic_close).tag = "ia:arreter"
        }
    }

    /** L'IA incluse : ce qu'elle reçoit, puis un seul bouton. */
    private fun oneYes() {
        section(tr("Avant de dire oui"), R.drawable.ic_shield) {
            facts(IncludedAi.PRIVACY + IncludedAi.needs)
            policyButton()
        }
        button(tr("Oui, utiliser l'IA"), primary = true) { IncludedAi.accept(prefs); render(); Say.aloud(this, result.text.toString()) }.icon(R.drawable.ic_ai).apply { big(); tag = "ia:incluse" }
        ownKeyButton("ia:ma_cle")
    }

    private fun ownKeyButton(tag: String) { button(tr("Plutôt avec ma propre clé Gemini")) { open(ownKey(this)); finish() }.icon(R.drawable.ic_key).tag = tag }

    private fun ready() {
        result.visibility = View.VISIBLE; result.setTextColor(GREEN); result.text = tr("C'est prêt. Pose-moi toutes tes questions.")
        over.visibility = View.VISIBLE
        steps.visibility = View.GONE
    }

    private fun ownSteps() {
        section(tr("Avant de commencer"), R.drawable.ic_shield) {
            para(tr("Il faut un compte Google, et avoir 18 ans ou plus. C'est gratuit, sans carte bancaire."), 16f)
            facts(GeminiKey.PRIVACY)
            policyButton()
        }
        button(tr("Commencer, je t'accompagne"), primary = true) { getKey() }.icon(R.drawable.ic_hand).apply { big(); tag = "ia:commencer" }
        para(tr("La page de Google va s'ouvrir. J'entoure ce qu'il faut toucher, et tu reviens ici à la fin."), 16f)
        collapsible(tr("Les étapes par écrit"), "ia:etapes") {
            GeminiKey.STEPS.forEachIndexed { i, t -> para("${i + 1}. $t", 16f) }
            button(tr("Ouvrir Google AI Studio")) { open(Intent(Intent.ACTION_VIEW, Uri.parse(GeminiKey.URL))) }.icon(R.drawable.ic_web).tag = "ia:studio"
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
                        val had = prefs.geminiReady
                        prefs.apiKey = key
                        if (had != prefs.geminiReady) refreshAll()
                    }
                })
            }
            button(tr("Coller ma clé")) { paste() }.icon(R.drawable.ic_copy).tag = "ia:coller"
            button(tr("Vérifier ma clé")) { if (prefs.geminiReady) check() else toast(tr("Il n'y a pas encore de clé.")) }.icon(R.drawable.ic_check).tag = "ia:verifier"
            onlyIf({ prefs.geminiReady }) { button(tr("Effacer ma clé")) { forget() }.icon(R.drawable.ic_delete).tag = "ia:effacer" }
        }
    }

    /** Sans clé, Guidâge revient à l'IA incluse, s'il y en a une. */
    private fun forget() {
        field?.setText("")
        intent.removeExtra(OWN)
        render()
        toast(tr("Ta clé est effacée."))
    }

    /** « Coller ma clé » : prend le presse-papiers, enlève les espaces, enregistre, puis demande à Google si la clé marche. */
    private fun paste() {
        val raw = clipboardText()
        val key = GeminiKey.fromPaste(raw)
        when {
            raw.isBlank() -> toast(tr("Rien n'est copié. Copie d'abord ta clé sur la page de Google."), true)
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
        say(tr("Je vérifie la clé auprès de Google…"), SOFT)
        checkKey(prefs.apiKey) {
            say(it.message, if (it.ok) GREEN else RUST)
            over.visibility = if (it.ok) View.VISIBLE else View.GONE
            steps.visibility = if (it.ok) View.GONE else View.VISIBLE
            refreshAll()
        }
    }
}
