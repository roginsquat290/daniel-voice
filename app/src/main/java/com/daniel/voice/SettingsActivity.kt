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
        buildPermissions()
        buildListening()
        buildAi()
        buildLocalAi()
        buildMemory()
        buildTest()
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
        step("Contacts, appels et SMS", false, "autoriser", {
            granted(Manifest.permission.READ_CONTACTS) && granted(Manifest.permission.CALL_PHONE) && granted(Manifest.permission.SEND_SMS)
        }) {
            requestPermissions(
                arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS),
                REQ_OPTIONAL
            )
        }
        step("Ne pas être coupé par l'économie de batterie", false, "autoriser", { ignoringBattery() }) {
            @Suppress("BatteryLife")
            open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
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
            divider()
            switch("Commande par les yeux et la tête (clignements, clins d'œil, clavier discret)", prefs.eyeControl) { prefs.eyeControl = it }
            para(
                "Sur l'écran du visage : 5 clignements rapides ouvrent un clavier que tu pilotes avec la tête. " +
                    "Un clignement long répond « oui » à Daniel ou le met en pause, deux clignements longs répondent « non ». " +
                    "Dis « lecture mains libres » pour faire défiler n'importe quelle page avec des clins d'œil.", 13f
            )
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
            "La clé est gratuite, sans carte bancaire : connecte-toi avec un compte Google sur AI Studio, " +
                "touche « Create API key » et colle-la ici. Avec l'offre gratuite, Google peut utiliser les échanges pour " +
                "améliorer ses produits : c'est pour cela que le sensible reste sur le téléphone.", 13f
        )
        button("Obtenir une clé gratuite (Google AI Studio)") {
            open(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
        }.icon(R.drawable.ic_key)
        label("Clé API Gemini")
        field(CloudAi.keyHint("gemini"), prefs.apiKey, password = true).onText { prefs.apiKey = it; refreshStatusLater() }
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
                "${a.size} raccourci${if (a.size > 1) "s" else ""} personnel${if (a.size > 1) "s" else ""}. " +
                (if (prefs.learnTasks) "Apprentissage automatique activé." else "Apprentissage automatique en pause.")
        }
        button("Ouvrir la mémoire : chercher, garder, oublier", primary = true) {
            startActivity(Intent(this, MemoryActivity::class.java))
        }.icon(R.drawable.ic_memory)
    }

    // ---------------------------------------------------------------- essais

    private fun buildTest() = section("Essayer et historique", R.drawable.ic_bolt) {
        label("Tester une commande au clavier")
        val testField = field("ex. ouvre les paramètres", "")
        button("Exécuter") {
            val t = testField.text.toString()
            if (t.isBlank()) return@button
            if (!VoiceService.isRunning) {
                if (!hasMic()) {
                    requestMic(); return@button
                }
                VoiceService.start(this)
            }
            ui.postDelayed({ VoiceService.instance?.execute(t) }, 800)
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
