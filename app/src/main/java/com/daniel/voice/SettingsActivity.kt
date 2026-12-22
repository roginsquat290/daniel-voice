package com.daniel.voice

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Les paramètres, et eux seuls : autorisations, écoute et voix, IA, IA intégrée, mémoire, essais. */
class SettingsActivity : DanielScreen() {

    private var startWake = ""
    private var startLang = ""
    private var startWakeOn = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen()
        topBar("Paramètres", "Daniel ${try { Updater.currentVersion(this) } catch (_: Exception) { "" }}".trim())
        buildPermissions().tag = "param_autorisations"
        buildListening()
        buildAi().tag = "param_ia"
        buildLocalAi()
        buildMemory()
        buildTest()
        buildPrivacy()
        buildHelp()
        if (intent?.getBooleanExtra(EXTRA_GEMINI_GUIDE, false) == true) showGeminiGuide(true, scroll = true)
    }

    override val tour get() = Tours.SETTINGS

    /** Ouvert directement sur le guide de la clé Gemini : pas de visite par-dessus. */
    override fun autoTour() = intent?.getBooleanExtra(EXTRA_GEMINI_GUIDE, false) != true

    /** Bulles d'aide : revoir celle de cet écran, ou les remettre toutes à zéro. */
    private fun buildHelp() = section("Bulles d'aide", R.drawable.ic_help) {
        para("La première fois que tu ouvres un écran, des bulles t'expliquent à quoi il sert. Tu peux les revoir quand tu veux.", 14f)
        button("Revoir l'aide de cet écran") { showTour() }.icon(R.drawable.ic_help)
        button("Revoir toutes les aides") {
            prefs.resetTours()
            toast("C'est fait : les bulles d'aide reviendront sur chaque écran.", true)
        }.icon(R.drawable.ic_refresh).apply {
            tag = "param_aide"
            contentDescription = "Revoir toutes les aides : les bulles reviendront sur chaque écran"
        }
    }

    companion object {
        /** Ouvre les paramètres directement sur le guide « Obtenir ma clé Gemini gratuite ». */
        const val EXTRA_GEMINI_GUIDE = "gemini_guide"
    }

    override fun onPause() {
        super.onPause()
        // Mot d'activation ou langue changés : on relance l'écoute pour qu'ils prennent effet
        if (prefs.wakeWord != startWake || prefs.language != startLang || prefs.wakeWordEnabled != startWakeOn) {
            startWake = prefs.wakeWord; startLang = prefs.language; startWakeOn = prefs.wakeWordEnabled
            restartIfRunning()
        }
    }

    /** Champ enregistré à chaque frappe. */
    private fun EditText.onText(save: (String) -> Unit): EditText {
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = save(s?.toString() ?: "")
        })
        return this
    }

    private fun label(t: String) = TextView(this).apply {
        text = t; textSize = 13f; setTextColor(DIM); setPadding(0, dp(10), 0, dp(2))
    }.also { container.addView(it) }

    // ---------------------------------------------------------------- autorisations

    /**
     * Ligne d'autorisation : icône d'état, intitulé, statut clair (« Autorisé », « À activer »…) et bouton.
     * [verb] : "autoriser" ou "activer".
     */
    private fun step(label: String, required: Boolean, verb: String, isOk: () -> Boolean, action: () -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        val state = ImageView(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(8), 0) }
        val name = TextView(this).apply { text = label; textSize = 15f; setTextColor(Color.WHITE) }
        val status = TextView(this).apply { textSize = 13f; setTypeface(typeface, Typeface.BOLD); setPadding(0, dp(2), 0, 0) }
        col.addView(name); col.addView(status)
        val btn = newButton(verb.replaceFirstChar { it.uppercase() }).apply {
            textSize = 14f; minWidth = 0; minimumWidth = 0
            setPadding(dp(14), dp(6), dp(14), dp(6))
            setOnClickListener { action() }
        }
        row.addView(state, LinearLayout.LayoutParams(dp(24), dp(24)))
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(btn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        container.addView(row, lpFull())
        val done = if (verb == "activer") "Activé" else "Autorisé"
        val refresh = {
            val ok = isOk()
            val color = if (ok) CYAN else if (required) AMBER else DIM
            state.setImageResource(if (ok) R.drawable.ic_check else R.drawable.ic_warning)
            state.imageTintList = android.content.res.ColorStateList.valueOf(color)
            status.setTextColor(color)
            status.text = when {
                ok -> done
                required -> "À $verb (indispensable)"
                else -> "Facultatif · à $verb"
            }
            btn.visibility = if (ok) View.GONE else View.VISIBLE
        }
        refreshers.add(refresh); refresh()
    }

    private fun buildPermissions() = section("Autorisations", R.drawable.ic_accessibility) {
        step("Micro et notifications", true, "autoriser", { hasMic() }) { requestMic() }
        step("Service d'accessibilité (pour agir sur l'écran)", true, "activer", { accessibilityEnabled() }) {
            openAccessibility()
        }
        if (Build.VERSION.SDK_INT >= 33) {
            para(
                "Si Android affiche « Paramètre restreint » : ouvre Infos sur l'appli, touche le menu en haut à droite " +
                    "puis « Autoriser les paramètres restreints », et réessaie.", 13f
            )
            button("Infos sur l'appli") { open(Permissions.appInfoIntent(this)) }.icon(R.drawable.ic_settings)
        }
        divider()
        // Sans l'autorisation SMS (édition play), un message s'ouvre tout écrit et c'est toi qui l'envoies
        val people = listOfNotNull(
            Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS.takeIf { Edition.DIRECT_SMS }
        )
        step(if (Edition.DIRECT_SMS) "Contacts, appels et SMS" else "Contacts et appels", false, "autoriser", { people.all { granted(it) } }) {
            requestPermissions(people.toTypedArray(), REQ_OPTIONAL)
        }
        step("Ne pas être coupé par l'économie de batterie", false, "autoriser", { ignoringBattery() }) {
            open(Permissions.batteryIntent(this))
            if (!Edition.ASK_BATTERY) toast(Permissions.BATTERY_HOW, true)
        }
        step("Modifier la luminosité", false, "autoriser", { Settings.System.canWrite(this) }) {
            open(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
        }
        step("Mode silencieux / Ne pas déranger", false, "autoriser", {
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).isNotificationPolicyAccessGranted
        }) { open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
        step("Bulle flottante par-dessus les applis", false, "autoriser", { Settings.canDrawOverlays(this) }) {
            open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        divider()
        button(if (Permissions.isXiaomi()) "Démarrage automatique (Xiaomi) : empêcher qu'Android arrête Daniel" else "Empêcher qu'Android arrête Daniel") {
            open(Permissions.keepAliveIntent(this))
        }.icon(R.drawable.ic_battery)
        button("Définir Daniel comme assistant (appui long sur Accueil)") {
            open(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).takeIf { it.resolveActivity(packageManager) != null }
                ?: Intent("android.settings.MANAGE_DEFAULT_APPS_SETTINGS"))
        }.icon(R.drawable.ic_mic)
        para("Astuce : ajoute la tuile « Daniel » dans tes réglages rapides pour parler d'un geste.", 13f)
    }

    // ---------------------------------------------------------------- écoute et voix

    private fun buildListening() {
        startWake = prefs.wakeWord; startLang = prefs.language; startWakeOn = prefs.wakeWordEnabled
        section("Écoute et voix", R.drawable.ic_volume) {
            container.tag = "param_voix"
            switch("Mot d'activation (dire « Daniel », attendre la vibration, puis la demande)", prefs.wakeWordEnabled) {
                prefs.wakeWordEnabled = it
            }
            label("Mot d'activation")
            field("Daniel", prefs.wakeWord).onText { prefs.wakeWord = it }
            para(
                "Avec le mot d'activation, Daniel écoute sans internet et sans bip. Tu peux aussi tout dire d'une traite : « Daniel, retour ».\n" +
                    "Sans mot d'activation, tout ce qui est dit est traité comme une demande, mais le micro fait un bip toutes les quelques secondes. " +
                    "Tu peux aussi appuyer sur la bulle ou sur « Parler » dans la notification.", 13f
            )
            label("Langue de reconnaissance (ex. fr-FR, fr-BE, fr-CA)")
            field("fr-FR", prefs.language).onText { prefs.language = it.trim().ifEmpty { "fr-FR" } }
            divider()
            switch("Daniel répond à voix haute", prefs.speakReplies) { prefs.speakReplies = it }
            button("Voix de Daniel") { VoicePicker.show(this) }.icon(R.drawable.ic_volume)
            switch("Couper le bip du micro", prefs.muteBeeps) { prefs.muteBeeps = it }
            switch("Afficher la bulle flottante", prefs.showBubble) {
                prefs.showBubble = it
                if (VoiceService.isRunning) VoiceService.start(this, VoiceService.ACTION_REFRESH)
            }
            switch("Démarrer Daniel automatiquement avec le téléphone", prefs.startOnBoot) { prefs.startOnBoot = it }
            switch("Me prévenir des messages qui ressemblent à une arnaque", prefs.scamGuard) { prefs.scamGuard = it }
            divider()
            para(
                "Sans parler ni toucher l'écran : active les « contacteurs caméra » d'Android (Accessibilité › Switch Access). " +
                    "Tu choisis un geste du visage (sourire, hausser les sourcils, ouvrir la bouche) pour avancer et un autre pour valider. " +
                    "C'est plus fiable que les clignements, et c'est gratuit.", 13f
            )
            button("Ouvrir les réglages d'accessibilité") { open(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
    }

    // ---------------------------------------------------------------- IA

    private fun buildAi() = section("Intelligence artificielle", R.drawable.ic_ai) {
        val status = para("", 14f)
        refreshers.add {
            val list = buildList {
                if (LocalAi.installed(this@SettingsActivity) != null) add("IA intégrée")
                if (prefs.geminiReady) add("Gemini")
                if (prefs.paidReady) add(CloudAi.label(prefs.paidProvider))
            }
            status.text = when {
                !prefs.aiEnabled -> "IA désactivée : Daniel comprend seulement les commandes précises, rien ne part sur internet."
                list.isEmpty() -> "Aucune IA prête. Installe l'IA intégrée ou ajoute une clé Gemini gratuite ci-dessous."
                else -> "Prêtes : ${list.joinToString(", ")}. Mode : ${AiRouter.modeLabel(prefs.aiMode)}."
            }
        }
        switch("Activer l'IA", prefs.aiEnabled) { prefs.aiEnabled = it; refreshAll() }

        title("Quelle IA utiliser ?")
        radios(AiRouter.MODES.map { it to AiRouter.modeLabel(it) }, prefs.aiMode) { prefs.aiMode = it; refreshAll() }
        para(
            "Automatique : le privé reste sur le téléphone, le reste va vers Gemini.\n" +
                "IA locale seulement : rien ne sort du téléphone, plus lent.\n" +
                "Gemini seulement : rapide et gratuit.\n" +
                "IA payante d'abord : la plus précise, payante.", 13f
        )
        collapsible("En savoir plus") {
            para(
                "Automatique (conseillé) : les demandes sensibles sont traitées par l'IA intégrée, sur le téléphone. Le reste part vers Gemini " +
                    "(gratuit et rapide). Si Gemini est saturé, l'IA payante prend le relais, puis l'IA intégrée.\n" +
                    "IA locale seulement : seule l'IA intégrée est utilisée, rien ne part sur internet.\n" +
                    "Gemini seulement : Gemini, puis l'IA intégrée en secours. Le sensible reste sur le téléphone si l'option ci-dessous est activée.\n" +
                    "IA payante d'abord : ta clé API payante (Anthropic, OpenAI ou Mistral, facturée à l'usage par le fournisseur), puis Gemini, puis l'IA intégrée.", 13f
            )
        }

        divider()
        title("Données sensibles")
        switch("Garder les données sensibles sur le téléphone (banque, santé, mots de passe, codes)", prefs.protectSensitive) {
            prefs.protectSensitive = it
        }
        para(
            "Daniel les détecte tout seul : applications de banque, de santé ou de mots de passe, champs de mot de passe, " +
                "numéros IBAN ou de carte, et mots comme « code », « virement », « ordonnance ». Ces demandes sont alors traitées " +
                "uniquement par l'IA intégrée.", 13f
        )
        label("Autres applis ou sujets à traiter comme sensibles (séparés par des virgules)")
        field("ex. : impots, avocat, mon employeur", prefs.sensitiveExtra).onText { prefs.sensitiveExtra = it }

        divider()
        title("Gemini (gratuit)")
        para(
            "Gemini rend Daniel plus rapide et plus intelligent. La clé est gratuite, sans carte bancaire. " +
                "Suis le guide ci-dessous, ça prend deux minutes.", 13f
        )
        buildGeminiGuide()
        label("Clé Gemini")
        geminiField = field(CloudAi.keyHint("gemini"), prefs.apiKey, password = true).onText {
            prefs.apiKey = it.trim(); refreshStatusLater()
        }
        button("Coller la clé") { pasteGeminiKey() }.icon(R.drawable.ic_key)
        val testResult = para("", 13f).apply { visibility = View.GONE }
        lateinit var testBtn: Button
        testBtn = button("Tester la clé") {
            val key = GeminiKey.normalize(geminiField?.text?.toString() ?: "")
            testResult.visibility = View.VISIBLE
            if (key.isEmpty()) { testResult.text = "Colle d'abord ta clé dans le champ « Clé Gemini »."; return@button }
            testBtn.isEnabled = false
            testResult.text = "Test en cours..."
            Thread {
                val r = GeminiKey.test(key)
                ui.post {
                    testBtn.isEnabled = true
                    testResult.text = r.message
                    testResult.setTextColor(if (r.ok) CYAN else AMBER)
                }
            }.start()
        }
        button("Enregistrer", primary = true) {
            val key = GeminiKey.normalize(geminiField?.text?.toString() ?: "")
            prefs.apiKey = key
            geminiField?.let { if (it.text.toString() != key) it.setText(key) }
            refreshAll()
            toast(
                when {
                    key.isEmpty() -> "Clé Gemini effacée"
                    GeminiKey.looksValid(key) -> "Clé Gemini enregistrée sur ton téléphone"
                    else -> "Clé enregistrée, mais elle ne ressemble pas à une clé Gemini (AIza...). Vérifie-la."
                }, true
            )
        }
        label("Modèle Gemini")
        field(Prefs.DEFAULT_MODEL, prefs.aiModel).onText { prefs.aiModel = it }

        divider()
        title("IA payante (facultative)")
        para(
            "Pour plus de précision, ou en renfort quand Gemini est saturé. Il faut une clé API payée à l'usage. " +
                "Attention : un abonnement Claude Pro (ou ChatGPT Plus) ne fonctionne pas ici, il faut une clé API Anthropic " +
                "(ou OpenAI, Mistral) créée sur la console du fournisseur.", 13f
        )
        lateinit var keyField: EditText
        lateinit var modelField: EditText
        lateinit var keyBtn: Button
        var loading = false
        fun loadProvider() {
            val p = prefs.paidProvider
            loading = true
            keyField.hint = CloudAi.keyHint(p)
            keyField.setText(prefs.paidKey(p))
            modelField.hint = CloudAi.defaultModel(p)
            modelField.setText(prefs.paidModel(p))
            keyBtn.text = "Créer une clé : ${CloudAi.label(p)}"
            loading = false
        }
        radios(CloudAi.PAID.map { it to CloudAi.label(it) }, prefs.paidProvider) {
            prefs.paidProvider = it; loadProvider(); refreshAll()
        }
        keyBtn = button("") { open(Intent(Intent.ACTION_VIEW, Uri.parse(CloudAi.keyUrl(prefs.paidProvider)))) }.icon(R.drawable.ic_key)
        label("Clé API")
        keyField = field("", "", password = true).onText {
            if (!loading) { prefs.setPaidKey(prefs.paidProvider, it); refreshStatusLater() }
        }
        label("Modèle")
        modelField = field("", "").onText { if (!loading) prefs.setPaidModel(prefs.paidProvider, it) }
        loadProvider()

        divider()
        switch("Envoyer une capture d'écran à l'IA en ligne (plus précis, Android 11+)", prefs.aiUseScreenshots) {
            prefs.aiUseScreenshots = it
        }

        collapsible("Réglages avancés par usage") {
            para("Pour chaque usage, choisis une IA précise ou laisse « Suit le mode général ».", 13f)
            val options = listOf("default" to "Suit le mode général") + AiRouter.MODES.map { it to AiRouter.modeLabel(it) }
            AiRouter.USAGES.forEach { (id, name) ->
                title(name)
                radios(options, prefs.aiModeRaw(id)) { prefs.setAiModeFor(id, it) }
            }
        }
    }

    // ---------------------------------------------------------------- clé Gemini

    private var geminiField: EditText? = null
    private var geminiGuideBox: View? = null
    private var geminiGuideHead: TextView? = null
    private var clipboardChecked = false

    /** Carte repliable « Obtenir ma clé Gemini gratuite » : les étapes, simplement. */
    private fun buildGeminiGuide() {
        val parent = container
        val head = TextView(this).apply {
            text = "Obtenir ma clé Gemini gratuite"; textSize = 15f; setTextColor(CYAN); setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = round(FIELD, dp(12), STROKE)
            isClickable = true; isFocusable = true
        }.icon(R.drawable.ic_key, CYAN)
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
            para("Gratuit, sans carte bancaire. Il faut un compte Google et avoir 18 ans ou plus.", 14f)
            GeminiKey.STEPS.forEachIndexed { i, t ->
                para("${i + 1}. $t", 14f)
                if (i == 0) button("Ouvrir Google AI Studio") {
                    open(Intent(Intent.ACTION_VIEW, Uri.parse(GeminiKey.URL)))
                }.icon(R.drawable.ic_key)
            }
            para(GeminiKey.PRIVACY, 13f)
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

    /** « Coller la clé » : prend le presse-papiers, enlève les espaces, vérifie le format AIza... */
    private fun pasteGeminiKey() {
        val raw = clipboardText()
        val key = GeminiKey.extract(raw)
        when {
            raw.isBlank() -> toast("Le presse-papiers est vide. Copie d'abord ta clé dans Google AI Studio.", true)
            key == null -> toast("Ce que tu as copié n'est pas une clé Gemini. Elle commence par AIza.", true)
            else -> { geminiField?.setText(key); prefs.apiKey = key; refreshStatusLater(); toast("Clé collée. Touche « Tester la clé ».") }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Le presse-papiers n'est lisible qu'une fois la fenêtre au premier plan (Android 10+)
        if (!hasFocus || clipboardChecked) return
        clipboardChecked = true
        if (prefs.apiKey.isNotBlank()) return
        val key = GeminiKey.extract(clipboardText()) ?: return
        android.app.AlertDialog.Builder(this)
            .setTitle("Utiliser la clé copiée ?")
            .setMessage("Une clé Gemini (${GeminiKey.masked(key)}) est dans ton presse-papiers. La mettre dans Daniel ?")
            .setPositiveButton("Utiliser") { _, _ ->
                geminiField?.setText(key); prefs.apiKey = key; refreshAll()
                toast("Clé ajoutée. Touche « Tester la clé » pour vérifier.", true)
            }
            .setNegativeButton("Non merci", null)
            .show()
    }

    private val statusRefresh = Runnable { refreshAll() }
    private fun refreshStatusLater() {
        ui.removeCallbacks(statusRefresh); ui.postDelayed(statusRefresh, 600)
    }

    // ---------------------------------------------------------------- IA intégrée

    /** Bloc « IA intégrée » : état, téléchargement, mise à jour. */
    private fun buildLocalAi() = section("IA intégrée (sans internet)", R.drawable.ic_download) {
        val status = para("", 14f)
        val action = button("") {}
        val other = button("") {}
        val tick = object : Runnable {
            override fun run() {
                refreshLocal(status, action, other)
                if (prefs.pendingDownloadId >= 0) ui.postDelayed(this, 1000)
            }
        }
        refreshers.add {
            ui.removeCallbacks(tick)
            tick.run()
        }
    }

    private fun refreshLocal(status: TextView, action: Button, other: Button) {
        val p = LocalAi.progress(this)
        val inst = LocalAi.installed(this)
        val rec = LocalAi.recommended(this)
        val ram = "%.0f".format(LocalAi.totalRamGb(this) + 0.5)
        other.visibility = View.GONE
        action.visibility = View.VISIBLE
        if (!LocalAi.supported) {
            status.text = "L'IA intégrée demande un téléphone 64 bits, ce qui n'est pas le cas de celui-ci. " +
                "Toutes les commandes vocales fonctionnent quand même, et tu peux utiliser Gemini (section IA)."
            action.visibility = View.GONE
            return
        }
        when {
            p != null && !p.done && !p.failed -> {
                status.text = p.text
                action.text = "Annuler le téléchargement"; action.icon(R.drawable.ic_close)
                action.setOnClickListener {
                    (getSystemService(DOWNLOAD_SERVICE) as android.app.DownloadManager).remove(prefs.pendingDownloadId)
                    prefs.pendingDownloadId = -1
                    refreshAll()
                }
            }
            inst != null -> {
                val upd = LocalAi.updateAvailable(this)
                status.text = "${inst.name} installée.\n" +
                    if (upd != null) "Une nouvelle version est disponible : ${upd.name}." else "Daniel l'utilise pour les demandes sensibles et quand internet manque."
                action.text = if (upd != null) "Mettre à jour l'IA" else "Supprimer l'IA (libère ${inst.sizeMb} Mo)"
                action.icon(if (upd != null) R.drawable.ic_download else R.drawable.ic_delete)
                action.setOnClickListener {
                    if (upd != null) LocalAi.download(this, upd) else LocalAi.delete(this)
                    refreshAll()
                }
                val alt = LocalAi.CATALOG.firstOrNull { it.id != inst.id && it.minRamGb != inst.minRamGb }
                if (alt != null) {
                    other.visibility = View.VISIBLE
                    other.text = "Passer à : ${alt.name}"; other.icon(R.drawable.ic_refresh)
                    other.setOnClickListener { confirmDownload(alt, ram) }
                }
            }
            else -> {
                status.text = (p?.takeIf { it.failed }?.text?.plus("\n\n") ?: "") +
                    "Aucune IA installée. Ton téléphone a environ $ram Go de mémoire.\nRecommandée : ${rec.name}. ${rec.description}"
                action.text = "Installer ${rec.name}"; action.icon(R.drawable.ic_download)
                action.setOnClickListener { LocalAi.download(this, rec); refreshAll() }
                val alt = LocalAi.CATALOG.firstOrNull { it.id != rec.id }
                if (alt != null) {
                    other.visibility = View.VISIBLE
                    other.text = "Ou installer : ${alt.name}"; other.icon(R.drawable.ic_download)
                    other.setOnClickListener { confirmDownload(alt, ram) }
                }
            }
        }
    }

    private fun confirmDownload(m: LocalAi.Model, ram: String) {
        val tooBig = LocalAi.totalRamGb(this) + 0.5 < m.minRamGb
        android.app.AlertDialog.Builder(this)
            .setTitle(m.name)
            .setMessage(
                m.description + "\n\nTaille : ${m.sizeMb} Mo." +
                    if (tooBig) "\n\nAttention : ton téléphone (environ $ram Go) risque d'être trop juste : l'IA pourrait être très lente ou se fermer." else ""
            )
            .setPositiveButton("Télécharger") { _, _ -> LocalAi.download(this, m); refreshAll() }
            .setNegativeButton("Annuler", null)
            .show()
    }

    // ---------------------------------------------------------------- mémoire

    private fun buildMemory() = section("Mémoire et tâches apprises", R.drawable.ic_memory) {
        val info = para("", 14f)
        refreshers.add {
            val s = Shortcuts(this)
            val l = s.learned(); val a = s.aliasList()
            info.text = "${l.size} tâche${if (l.size > 1) "s" else ""} apprise${if (l.size > 1) "s" else ""}, " +
                "${a.size} raccourci${if (a.size > 1) "s" else ""} personnel${if (a.size > 1) "s" else ""}." +
                (if (!Edition.AUTONOMOUS_AI) "" else if (prefs.learnTasks) " Apprentissage automatique activé." else " Apprentissage automatique en pause.")
        }
        button("Ouvrir la mémoire : chercher, garder, oublier", primary = true) {
            startActivity(Intent(this, MemoryActivity::class.java))
        }.icon(R.drawable.ic_memory)
        button("Mes automatisations (Quand… alors…)") { AutomationsActivity.open(this) }.icon(R.drawable.ic_bolt)
        if (Edition.AUTONOMOUS_AI) button("Journal des missions") { MissionsActivity.open(this) }.icon(R.drawable.ic_history)
    }

    // ---------------------------------------------------------------- essais

    /** Ce que Daniel lit et envoie, et comment revenir sur ses accords. */
    private fun buildPrivacy() = section("Confidentialité", R.drawable.ic_shield) {
        container.tag = "param_confidentialite"
        para("Daniel n'a ni compte, ni serveur, ni publicité. Ce qu'il lit reste sur ton téléphone, sauf ce que tu confies à une IA en ligne avec ta clé.")
        button("Politique de confidentialité") { open(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(ConsentActivity.PRIVACY_URL))) }.icon(R.drawable.ic_web)
        if (AiReportActivity.available) button("Signaler une réponse de l'IA") { AiReportActivity.open(this, Replies.aiAnswer.orEmpty()) }
            .icon(R.drawable.ic_warning).apply { tag = "param_signaler" }
        if (Edition.PLAY) button("Retirer mes accords") {
            prefs.micConsent = false; prefs.accessConsent = false
            if (VoiceService.isRunning) VoiceService.stop(this)
            ControlService.instance?.disableSelf()
            toast("C'est fait. Daniel n'écoute plus et ne lit plus l'écran.", true)
            ui.postDelayed({ refreshAll() }, 600)
        }.icon(R.drawable.ic_close).apply { tag = "param_retirer" }
    }

    private fun buildTest() = section("Essayer et historique", R.drawable.ic_history) {
        label("Tester une commande au clavier")
        val testField = field("ex. ouvre les paramètres", "")
        button("Exécuter") {
            val t = testField.text.toString()
            if (t.isBlank()) return@button
            sendToDaniel(t)
        }.icon(R.drawable.ic_play)
        label("Dernières commandes")
        val hist = para("", 13f)
        refreshers.add {
            hist.text = synchronized(VoiceService.history) {
                VoiceService.history.take(10).joinToString("\n") { "- $it" }
            }.ifEmpty { "Aucune pour l'instant." }
        }
        button("Tout ce que Daniel sait faire") { startActivity(Intent(this, GuideActivity::class.java)) }.icon(R.drawable.ic_guide)
    }
}

/** Clé Gemini : guide, format, test. Partie pure testable (sauf [test], qui appelle Google). */
internal object GeminiKey {
    const val URL = "https://aistudio.google.com/apikey"

    val STEPS = listOf(
        "Touche « Ouvrir Google AI Studio » ci-dessous.",
        "Connecte-toi avec ton compte Google (le même que pour Gmail ou YouTube). La première fois, accepte les conditions d'utilisation.",
        "Touche « Create API key » (« Créer une clé API » si la page est en français). S'il te demande un projet, choisis celui " +
            "qui est proposé (souvent « Default Gemini Project ») ou crée-en un, peu importe son nom. Pour un nouveau compte, " +
            "une clé est parfois déjà créée : elle apparaît dans la liste.",
        "Copie la clé : touche l'icône de copie à côté. Elle commence par AIza et fait 39 caractères.",
        "Reviens dans Daniel : Paramètres > Intelligence artificielle > champ « Clé Gemini », puis touche « Coller la clé ».",
        "Touche « Tester la clé ». Si c'est « Clé valide », touche « Enregistrer ». C'est fini.",
    )

    const val PRIVACY =
        "La clé reste sur ton téléphone. Ne la partage avec personne : elle donne accès à ton quota. " +
            "Données : en France et dans l'Union européenne, Google applique à l'offre gratuite les mêmes règles que l'offre payante " +
            "(tes échanges ne servent pas à améliorer ses produits) ; ailleurs, l'offre gratuite peut les utiliser et les faire relire par des personnes. " +
            "Le sensible reste de toute façon sur le téléphone."

    private val KEY = Regex("AIza[0-9A-Za-z_\\-]{30,60}")

    /** Enlève espaces, retours à la ligne et guillemets autour. */
    fun normalize(raw: String) = raw.trim().trim('"', '\'', '«', '»', ' ', '\u00A0').replace(Regex("\\s"), "")

    fun looksValid(key: String) = KEY.matches(normalize(key))

    /** Trouve une clé dans un texte copié (même entouré d'autre chose), ou null. */
    fun extract(text: String): String? {
        val t = normalize(text)
        if (looksValid(t)) return t
        return KEY.find(text)?.value?.takeIf { it.length <= 64 }
    }

    fun masked(key: String) = if (key.length > 10) key.take(6) + "..." + key.takeLast(4) else "AIza..."

    data class Result(val ok: Boolean, val message: String)

    /** Traduit la réponse de Google en phrase claire. [code] = -1 : pas de connexion. */
    fun interpret(code: Int, body: String): Result {
        val b = body.uppercase()
        return when {
            code in 200..299 -> Result(true, "Clé valide. Touche « Enregistrer ».")
            code == -1 -> Result(false, "Pas d'internet : vérifie le Wi-Fi ou les données mobiles, puis réessaie.")
            code == 429 || "RESOURCE_EXHAUSTED" in b ->
                Result(false, "Quota dépassé : la clé marche, mais la limite gratuite est atteinte pour l'instant. Réessaie plus tard (en général le lendemain).")
            "API_KEY_INVALID" in b || "API KEY NOT VALID" in b || code == 400 || code == 401 ->
                Result(false, "Clé invalide : recopie-la depuis Google AI Studio (elle commence par AIza).")
            code == 403 && ("SERVICE_DISABLED" in b || "HAS NOT BEEN USED" in b) ->
                Result(false, "L'API Gemini n'est pas activée pour ce projet. Crée la clé depuis Google AI Studio plutôt que depuis Google Cloud.")
            code == 403 && ("LOCATION" in b || "REGION" in b || "COUNTRY" in b) ->
                Result(false, "Gemini n'est pas disponible pour ce compte ou ce pays.")
            code == 403 -> Result(false, "Clé refusée par Google (accès interdit). Crée une nouvelle clé dans Google AI Studio.")
            code >= 500 -> Result(false, "Google ne répond pas correctement pour l'instant. Réessaie dans quelques minutes.")
            else -> Result(false, "Erreur inattendue (code $code). Réessaie ou crée une nouvelle clé.")
        }
    }

    /** Appel réseau : à lancer hors du fil principal. */
    fun test(key: String): Result {
        if (!looksValid(key)) return Result(false, "Ce n'est pas une clé Gemini : elle doit commencer par AIza et faire 39 caractères.")
        val conn = java.net.URL("https://generativelanguage.googleapis.com/v1beta/models?pageSize=1").openConnection() as java.net.HttpURLConnection
        return try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 15_000; conn.readTimeout = 20_000
            conn.setRequestProperty("x-goog-api-key", key)
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText().take(4000) } ?: ""
            interpret(code, body)
        } catch (_: java.io.IOException) {
            interpret(-1, "")
        } finally {
            conn.disconnect()
        }
    }
}
