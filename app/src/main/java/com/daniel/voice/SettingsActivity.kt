package com.daniel.voice

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/** Les paramètres, sur une seule page : l'écran, l'IA gratuite, la voix, la vie privée, la version. */
class SettingsActivity : AppScreen() {

    companion object {
        private const val EXTRA_GEMINI_GUIDE = "gemini_guide"

        /** Ouvre directement les étapes pour obtenir Gemini. */
        fun gemini(ctx: Context): Intent = Intent(ctx, SettingsActivity::class.java).putExtra(EXTRA_GEMINI_GUIDE, true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen()
        topBar("Paramètres")
        screen(); ai(); voice(); privacy(); about()
        if (intent.getBooleanExtra(EXTRA_GEMINI_GUIDE, false)) page.post { showGeminiGuide(show = true, scroll = true) }
    }

    /** Une ligne qui dit où en est un réglage. */
    private fun state(tag: String, text: () -> Pair<String, Boolean>) {
        val v = para("", 15f).apply { this.tag = tag }
        refreshers.add { text().let { (t, ok) -> v.text = t; v.setTextColor(if (ok) GREEN else RUST); v.icon(if (ok) R.drawable.ic_check else R.drawable.ic_warning, if (ok) GREEN else RUST) } }
    }

    private fun screen() = section("Contrôle de l'écran", R.drawable.ic_accessibility) {
        state("param:ecran") {
            when (Permissions.accessibilityState(this)) {
                Permissions.AccState.RUNNING -> "Activé" to true
                Permissions.AccState.ON_BUT_STOPPED -> "Mis en pause par Android : désactive Guidoigt, puis réactive-le" to false
                Permissions.AccState.OFF -> "Désactivé : rien ne peut être montré à l'écran" to false
            }
        }
        button("Ouvrir le réglage") { openAccessibility() }.tag = "param:ouvrir_ecran"
        Permissions.RESTRICTED?.let { text -> collapsible("L'interrupteur est grisé ?") { para(text, 15f); button("Infos de l'appli") { open(Permissions.appInfoIntent(this)) } } }
        collapsible("Guidoigt s'arrête tout seul ?") {
            para("Certains téléphones arrêtent les applis pour économiser la batterie. Tes réflexes ne se déclenchent alors plus.", 15f)
            onlyIf({ !ignoringBattery() }) { para(Permissions.BATTERY_HOW, 14f); button("Ne pas mettre en veille") { open(Permissions.batteryIntent(this)) } }
            button("Réglages du fabricant") { open(Permissions.keepAliveIntent(this)) }
        }
    }

    private fun ai() = section("IA gratuite : Gemini", R.drawable.ic_ai) {
        state("param:ia") {
            when {
                !prefs.geminiReady -> "Pas encore ajoutée. Les chemins et les réponses les plus courants marchent sans elle" to false
                !prefs.aiEnabled -> "En pause" to false
                else -> "Prête" to true
            }
        }
        para("Elle trouve les chemins que Guidoigt ne connaît pas par cœur, et répond à tes questions. Il faut un compte Google et avoir 18 ans ou plus.", 15f)
        buildGeminiGuide()
        geminiField = field("Ta clé Gemini", prefs.apiKey, password = true).apply {
            contentDescription = "Ta clé Gemini"; tag = "param:cle"
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable) {
                    val key = GeminiKey.normalize(s.toString())
                    // Le résultat affiché parlait de l'ancienne clé
                    if (key != prefs.apiKey) geminiResult?.visibility = View.GONE
                    prefs.apiKey = key; refreshStatusLater()
                }
            })
        }
        button("Coller ma clé") { pasteGeminiKey() }.icon(R.drawable.ic_copy).tag = "param_coller"
        geminiResult = para("", 15f).apply { visibility = View.GONE; tag = "param_cle_etat"; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        onlyIf({ prefs.geminiReady }) {
            button("Vérifier ma clé") { testGeminiKey() }.icon(R.drawable.ic_check).tag = "param_verifier"
            switch("Utiliser Gemini", prefs.aiEnabled) { prefs.aiEnabled = it; refreshAll() }.tag = "param:ia_active"
        }
    }

    private fun voice() = section("Voix", R.drawable.ic_volume) {
        switch("Dire aussi les consignes à voix haute", prefs.speakReplies) { prefs.speakReplies = it; if (!it) Say.hush() }.tag = "param:voix"
        button("Choisir la voix et la vitesse") { VoicePicker.show(this) }.tag = "param:choix_voix"
    }

    private fun privacy() = section("Vie privée", R.drawable.ic_shield) {
        para("Aucun compte, aucune publicité, aucune statistique. Quand Guidoigt reconnaît une banque, une appli de santé ou un mot de passe, il n'envoie rien à Gemini. Il peut se tromper : ajoute ci-dessous ce qui doit rester chez toi.", 15f)
        switch("Gemini peut recevoir une image de l'écran, quand les boutons n'ont pas de nom", prefs.aiUseScreenshots) { prefs.aiUseScreenshots = it }.tag = "param:image"
        para("D'autres applis ou sujets à ne jamais envoyer, séparés par des virgules :", 15f)
        field("Ex. : ma mutuelle, journal", prefs.sensitiveExtra).apply {
            contentDescription = "Applis ou sujets à ne jamais envoyer"; tag = "param:sensible"
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable) { prefs.sensitiveExtra = s.toString() }
            })
        }
        button("Oublier les chemins retenus") { RouteBook(this).forgetAll(); toast("C'est oublié.") }.icon(R.drawable.ic_delete).tag = "param:oublier"
        if (Edition.PLAY) onlyIf({ prefs.accessConsent }) {
            button("Retirer mon accord") { prefs.accessConsent = false; ControlService.instance?.disableSelf(); ui.postDelayed({ refreshAll() }, 500) }.tag = "param:retirer"
        }
        button("Politique de confidentialité") { open(Intent(Intent.ACTION_VIEW, Uri.parse(ConsentActivity.PRIVACY_URL))) }.icon(R.drawable.ic_web)
    }

    private fun about() = section("À propos", R.drawable.ic_help) {
        para("Guidoigt ${Updater.currentVersion(this)}", 15f).tag = "param:version"
        button("Les nouveautés") { open(Intent(Intent.ACTION_VIEW, Uri.parse(Updater.CHANGELOG_URL))) }.icon(R.drawable.ic_notes)
    }

    // ---------------------------------------------------------------- clé Gemini

    private var geminiField: EditText? = null
    private var geminiGuideBox: View? = null
    private var geminiGuideHead: TextView? = null
    private var geminiResult: TextView? = null
    private var clipboardChecked = false
    private var sentToStudio = false
    private var declinedKey: String? = null

    /** Carte repliable « Obtenir ma clé Gemini gratuite » : les étapes, simplement. */
    private fun buildGeminiGuide() {
        val parent = container
        val head = TextView(this).apply {
            text = "Obtenir ma clé Gemini gratuite"; textSize = 15f; setTextColor(RUST); setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = round(FIELD, dp(24), STROKE)
            isClickable = true; isFocusable = true
        }.icon(R.drawable.ic_key, RUST)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE
            setPadding(dp(14), dp(6), dp(14), dp(10))
        }
        head.setOnClickListener { showGeminiGuide(box.visibility != View.VISIBLE, scroll = false) }
        parent.addView(head, lpFull(dp(6)))
        parent.addView(box, lpFull())
        geminiGuideHead = head; geminiGuideBox = box
        container = box
        try {
            para("Deux minutes, sans carte bancaire.", 14f)
            GeminiKey.PRIVACY.forEach { para(it, 14f) }
            GeminiKey.STEPS.forEachIndexed { i, t ->
                para("${i + 1}. $t", 14f)
                if (i == 0) button("Ouvrir Google AI Studio") {
                    sentToStudio = true
                    open(Intent(Intent.ACTION_VIEW, Uri.parse(GeminiKey.URL)))
                    toast(GeminiKey.NEXT, true)
                }.icon(R.drawable.ic_key).tag = "param_studio"
            }
        } finally {
            container = parent
        }
    }

    private fun showGeminiGuide(show: Boolean, scroll: Boolean) {
        val box = geminiGuideBox ?: return
        box.visibility = if (show) View.VISIBLE else View.GONE
        geminiGuideHead?.text = if (show) "Obtenir ma clé Gemini gratuite (masquer)" else "Obtenir ma clé Gemini gratuite"
        if (show && scroll) box.post {
            val sv = generateSequence(box.parent) { it.parent }.filterIsInstance<android.widget.ScrollView>().firstOrNull() ?: return@post
            val a = IntArray(2); val b = IntArray(2)
            (geminiGuideHead ?: box).getLocationInWindow(a); sv.getLocationInWindow(b)
            sv.smoothScrollTo(0, (sv.scrollY + a[1] - b[1] - dp(16)).coerceAtLeast(0))
        }
    }

    private fun clipboardText(): String = try {
        val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString() ?: ""
    } catch (_: Exception) { "" }

    /** « Coller ma clé » : prend le presse-papiers, enlève les espaces, enregistre, puis demande à Google si la clé marche. */
    private fun pasteGeminiKey() {
        val raw = clipboardText()
        val key = GeminiKey.fromPaste(raw)
        when {
            raw.isBlank() -> toast("Rien n'est copié. Copie d'abord ta clé dans Google AI Studio.", true)
            key == null -> toast(GeminiKey.notAKey(raw), true)
            else -> useGeminiKey(key)
        }
    }

    private fun useGeminiKey(key: String) {
        sentToStudio = false
        geminiField?.setText(key); prefs.apiKey = key; refreshAll()
        testGeminiKey()
    }

    private fun testGeminiKey() {
        val out = geminiResult ?: return
        val key = prefs.apiKey
        out.visibility = View.VISIBLE; out.setTextColor(SOFT)
        out.text = "Je vérifie la clé auprès de Google…"
        Thread {
            val r = GeminiKey.check(key)
            ui.post {
                if (isDestroyed || prefs.apiKey != key) return@post
                out.text = r.message
                out.setTextColor(if (r.ok) GREEN else RUST)
            }
        }.start()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Le presse-papiers n'est lisible qu'une fois la fenêtre au premier plan (Android 10+)
        if (!hasFocus || clipboardChecked) return
        clipboardChecked = true
        // Avec une clé déjà en place, seulement au retour de Google AI Studio : la personne vient peut-être d'en créer une nouvelle
        if (prefs.apiKey.isNotBlank() && !sentToStudio) return
        val key = GeminiKey.extract(clipboardText())?.takeIf { it != prefs.apiKey && it != declinedKey } ?: return
        android.app.AlertDialog.Builder(this)
            .setTitle("Utiliser la clé copiée ?")
            .setMessage("Une clé Gemini (${GeminiKey.masked(key)}) est dans ton presse-papiers. " +
                if (prefs.apiKey.isBlank()) "La mettre dans Guidoigt ?" else "La mettre à la place de l'ancienne ?")
            .setPositiveButton("Utiliser") { _, _ -> useGeminiKey(key) }
            .setNegativeButton("Non merci") { _, _ -> declinedKey = key }
            .show()
    }

    override fun onStop() {
        super.onStop()
        clipboardChecked = false   // on revient peut-être avec une clé copiée
    }

    private val statusRefresh = Runnable { refreshAll() }
    private fun refreshStatusLater() {
        ui.removeCallbacks(statusRefresh); ui.postDelayed(statusRefresh, 600)
    }
}
