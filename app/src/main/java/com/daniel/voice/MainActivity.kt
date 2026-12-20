package com.daniel.voice

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Écran principal : configuration pas à pas + réglages + test. */
class MainActivity : Activity() {

    companion object {
        const val ACTION_LISTEN = "com.daniel.voice.LISTEN"
        private const val REQ_MIC = 1
        private const val REQ_OPTIONAL = 2
        private const val CYAN = 0xFF22D3EE.toInt()
    }

    private lateinit var prefs: Prefs
    private lateinit var container: LinearLayout
    private val refreshers = mutableListOf<() -> Unit>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        buildUi()
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** Appui long sur le bouton d'accueil (assistant) ou tuile : on écoute tout de suite. */
    private fun handleIntent(i: Intent?) {
        val a = i?.action ?: return
        if (a == Permissions.ACTION_FIX) fixRequested = true
        if (a == Intent.ACTION_ASSIST || a == ACTION_LISTEN) {
            if (hasMic()) {
                VoiceService.start(this, VoiceService.ACTION_LISTEN_NOW)
                if (a == Intent.ACTION_ASSIST) moveTaskToBack(true)
            } else requestMic()
        }
    }

    private var fixRequested = false
    private var guideShowsStart = false

    override fun onResume() {
        super.onResume()
        refreshers.forEach { it() }
        checkAfterUpdate(force = fixRequested)
        fixRequested = false
        // Réglages bons et Daniel arrêté alors qu'il tournait avant la mise à jour : on le relance
        if (Permissions.allGood(this) && prefs.wasRunning && !VoiceService.isRunning) VoiceService.start(this)
    }

    // ---------------------------------------------------------------- helpers UI

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun title(t: String) = TextView(this).apply {
        text = t; textSize = 20f; setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(22), 0, dp(6))
    }.also { container.addView(it) }

    private fun para(t: String, size: Float = 14f) = TextView(this).apply {
        text = t; textSize = size; setPadding(0, dp(2), 0, dp(6))
    }.also { container.addView(it) }

    private fun button(t: String, onClick: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; setOnClickListener { onClick() }
    }.also { container.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)) }

    /** Icône vectorielle à gauche du texte, teintée (par défaut de la couleur du texte). 0 = aucune icône. */
    private fun <T : TextView> T.icon(res: Int, tint: Int? = null): T {
        setCompoundDrawablesRelativeWithIntrinsicBounds(if (res != 0) this@MainActivity.getDrawable(res) else null, null, null, null)
        compoundDrawablePadding = dp(10)
        compoundDrawableTintList = android.content.res.ColorStateList.valueOf(tint ?: currentTextColor)
        return this
    }

    @Suppress("DEPRECATION")
    private fun switch(t: String, initial: Boolean, onChange: (Boolean) -> Unit) = Switch(this).apply {
        text = t; isChecked = initial; textSize = 15f
        setPadding(0, dp(8), 0, dp(8))
        setOnCheckedChangeListener { _: CompoundButton, v: Boolean -> onChange(v) }
    }.also { container.addView(it) }

    private fun field(hint: String, value: String, password: Boolean = false) = EditText(this).apply {
        this.hint = hint; setText(value); isSingleLine = true
        if (password) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    }.also { container.addView(it) }

    /** Ligne d'étape : état (fait / à faire / facultatif) + texte + bouton. */
    private fun step(label: String, required: Boolean, isOk: () -> Boolean, action: () -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        val tv = TextView(this).apply { textSize = 15f }
        val btn = Button(this).apply { text = "Activer"; isAllCaps = false; setOnClickListener { action() } }
        row.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(btn)
        container.addView(row)
        val refresh = {
            val ok = isOk()
            tv.text = (if (ok) "• Fait : " else if (required) "• À faire : " else "• Facultatif : ") + label
            btn.visibility = if (ok) View.GONE else View.VISIBLE
        }
        refreshers.add(refresh); refresh()
    }

    // ---------------------------------------------------------------- permissions

    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    private fun hasMic() = granted(Manifest.permission.RECORD_AUDIO)

    private fun requestMic() {
        val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        requestPermissions(perms.toTypedArray(), REQ_MIC)
    }

    private fun accessibilityEnabled(): Boolean {
        if (ControlService.isRunning) return true
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val me = ComponentName(this, ControlService::class.java).flattenToString()
        return enabled.split(':').any { it.equals(me, ignoreCase = true) }
    }

    private fun ignoringBattery(): Boolean =
        (getSystemService(POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(packageName)

    /** Ouvre le réglage d'accessibilité, en essayant plusieurs écrans selon le téléphone. */
    private fun openAccessibility() {
        if (Permissions.openFirst(this, Permissions.accessibilityIntents(this))) {
            Toast.makeText(this, "Touchez « Daniel – contrôle vocal » et activez-le, puis revenez", Toast.LENGTH_LONG).show()
        } else {
            Toast.makeText(this, "Ouvrez à la main : ${Permissions.accessibilityPath()}", Toast.LENGTH_LONG).show()
        }
    }

    private fun open(i: Intent) {
        try {
            startActivity(i)
        } catch (_: Exception) {
            Toast.makeText(this, "Impossible d'ouvrir cet écran sur ce téléphone", Toast.LENGTH_LONG).show()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refreshers.forEach { it() }
        if (requestCode == REQ_MIC && hasMic() && intent?.action == ACTION_LISTEN) {
            VoiceService.start(this, VoiceService.ACTION_LISTEN_NOW)
        }
    }

    // ---------------------------------------------------------------- écran

    private fun buildUi() {
        val scroll = ScrollView(this)
        container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(40))
        }
        scroll.addView(container)
        setContentView(scroll)

        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(android.widget.ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.ic_daniel_emblem)
            }, LinearLayout.LayoutParams(dp(56), dp(58)))
            addView(TextView(this@MainActivity).apply {
                text = "Daniel"; textSize = 32f; setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(12), 0, 0, 0)
            })
        }.also { container.addView(it) }
        para(getString(R.string.app_tagline))

        buildUpdateCard()
        buildGuide()
        button("Voir le visage de Daniel") { startActivity(Intent(this, FaceActivity::class.java)) }.icon(R.drawable.ic_face)
        button("Visionneuse : traduire, scanner en PDF, QR codes") { ViewerActivity.open(this, "translate") }.icon(R.drawable.ic_translate)
        button("Tout ce que Daniel sait faire") { startActivity(Intent(this, GuideActivity::class.java)) }.icon(R.drawable.ic_guide)

        // ---- marche / arrêt
        val startBtn = button("") {
            if (VoiceService.isRunning) {
                VoiceService.stop(this)
            } else {
                if (!hasMic()) {
                    requestMic(); return@button
                }
                VoiceService.start(this, VoiceService.ACTION_LISTEN_NOW)
            }
            container.postDelayed({ refreshers.forEach { it() } }, 600)
        }
        refreshers.add {
            startBtn.text = if (VoiceService.isRunning) "Arrêter Daniel" else "Démarrer Daniel"
            startBtn.icon(if (VoiceService.isRunning) R.drawable.ic_stop else R.drawable.ic_play)
            // Un seul bouton « Démarrer » à l'écran : si la carte du haut le propose déjà, on cache celui-ci
            startBtn.visibility = if (!VoiceService.isRunning && guideShowsStart) View.GONE else View.VISIBLE
        }

        // ---- IA locale (toujours visible)
        buildLocalAi()

        // ---- réglages avancés (repliés par défaut)
        val root = container
        val advanced = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val toggle = button("Réglages et autorisations détaillés") {}.icon(R.drawable.ic_settings)
        toggle.setOnClickListener {
            advanced.visibility = if (advanced.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        root.addView(advanced)
        container = advanced

        // ---- configuration
        title("1. Autorisations")
        step("Micro et notifications", true, { hasMic() }) { requestMic() }
        step("Service d'accessibilité (indispensable pour contrôler l'écran)", true, { accessibilityEnabled() }) {
            openAccessibility()
            Toast.makeText(this, "Choisissez « Daniel – contrôle vocal » puis activez-le", Toast.LENGTH_LONG).show()
        }
        if (Build.VERSION.SDK_INT >= 33) {
            para(
                "Si Android affiche « Paramètre restreint » : ouvrez Infos sur l'appli (bouton ci-dessous), " +
                    "touchez ⋮ en haut à droite puis « Autoriser les paramètres restreints », et réessayez.", 13f
            )
            button("Infos sur l'appli") {
                open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
        }
        step("Contacts, appels et SMS", false, {
            granted(Manifest.permission.READ_CONTACTS) && granted(Manifest.permission.CALL_PHONE) && granted(Manifest.permission.SEND_SMS)
        }) {
            requestPermissions(
                arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS),
                REQ_OPTIONAL
            )
        }
        step("Ne pas être coupé par l'économie de batterie", false, { ignoringBattery() }) {
            @Suppress("BatteryLife")
            open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        }
        step("Modifier la luminosité", false, { Settings.System.canWrite(this) }) {
            open(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
        }
        step("Mode silencieux / Ne pas déranger", false, {
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).isNotificationPolicyAccessGranted
        }) { open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
        step("Bulle flottante sans accessibilité", false, { Settings.canDrawOverlays(this) }) {
            open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        button("Définir Daniel comme assistant (appui long sur Accueil)") {
            open(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).takeIf { it.resolveActivity(packageManager) != null }
                ?: Intent("android.settings.MANAGE_DEFAULT_APPS_SETTINGS"))
        }
        para("Astuce : ajoutez aussi la tuile « Daniel » dans vos réglages rapides pour parler d'un geste.", 13f)

        // ---- réglages
        title("2. Réglages")
        switch("Mot d'activation (dire « Daniel », attendre la vibration, puis la commande)", prefs.wakeWordEnabled) {
            prefs.wakeWordEnabled = it; restartIfRunning()
        }
        para("Mot d'activation :", 13f)
        val wake = field("Daniel", prefs.wakeWord)
        para("Avec le mot d'activation, Daniel écoute sans internet et sans bip. On peut aussi dire la commande d'une traite : « Daniel, retour ».\n" +
            "Sans mot d'activation, tout ce qui est dit est traité comme une commande, mais le micro fait un bip toutes les quelques secondes. " +
            "Vous pouvez aussi appuyer sur la bulle ou sur « Parler » dans la notification.", 13f)
        switch("Commande par les yeux et la tête (clignements, clins d'œil, clavier discret)", prefs.eyeControl) { prefs.eyeControl = it }
        para("Sur l'écran du visage : 5 clignements rapides ouvrent un clavier que tu pilotes avec la tête. " +
            "Un clignement long répond « oui » à Daniel ou le met en pause, deux clignements longs répondent « non ». " +
            "Dis « lecture mains libres » pour faire défiler n'importe quelle page avec des clins d'œil.", 13f)
        switch("Daniel répond à voix haute", prefs.speakReplies) { prefs.speakReplies = it }
        switch("Afficher la bulle flottante", prefs.showBubble) {
            prefs.showBubble = it
            if (VoiceService.isRunning) VoiceService.start(this, VoiceService.ACTION_REFRESH)
        }
        switch("Couper le bip du micro", prefs.muteBeeps) { prefs.muteBeeps = it }
        switch("Démarrer Daniel automatiquement avec le téléphone", prefs.startOnBoot) { prefs.startOnBoot = it }
        para("Langue de reconnaissance (ex. fr-FR, fr-BE, fr-CA) :", 13f)
        val lang = field("fr-FR", prefs.language)

        // ---- IA
        title("3. IA en ligne Gemini (gratuite, facultative)")
        para(
            "Sans IA, Daniel comprend des commandes précises (voir la liste plus bas) et ne transmet rien sur internet.\n" +
                "L'IA locale (ci-dessus) fonctionne sans clé ni internet. Gemini, l'IA en ligne de Google, est plus intelligente : il comprend les demandes libres (« réponds à Paul sur WhatsApp que j'arrive ») " +
                "en regardant l'écran et en enchaînant les actions tout seul.\n\n" +
                "La clé est gratuite, sans carte bancaire : connectez-vous avec un compte Google sur AI Studio, " +
                "touchez « Create API key », copiez-la ici.\n" +
                "Attention : avec l'offre gratuite, Google peut utiliser les échanges (dont des captures d'écran) pour améliorer ses produits : " +
                "évitez le mode IA pour des données sensibles (banque, santé, mots de passe).", 13f
        )
        button("Obtenir une clé gratuite (Google AI Studio)") {
            open(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
        }.icon(R.drawable.ic_key)
        switch("Activer l'IA (locale ou Gemini)", prefs.aiEnabled) { prefs.aiEnabled = it }
        switch("Utiliser Gemini plutôt que l'IA locale quand une clé est saisie", prefs.preferGemini) { prefs.preferGemini = it }
        val key = field("Clé API Gemini (AIza…)", prefs.apiKey, password = true)
        para("Modèle :", 13f)
        val model = field(Prefs.DEFAULT_MODEL, prefs.aiModel)
        switch("Envoyer une capture d'écran à l'IA (plus précis, Android 11+)", prefs.aiUseScreenshots) {
            prefs.aiUseScreenshots = it
        }

        button("Enregistrer les réglages") {
            prefs.wakeWord = wake.text.toString()
            prefs.language = lang.text.toString().trim().ifEmpty { "fr-FR" }
            prefs.apiKey = key.text.toString()
            prefs.aiModel = model.text.toString()
            Toast.makeText(this, "Réglages enregistrés", Toast.LENGTH_SHORT).show()
            restartIfRunning()
            refreshers.forEach { it() }
        }.icon(R.drawable.ic_save)

        container = root

        // ---- test au clavier
        title("Tester une commande au clavier")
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
            container.postDelayed({ VoiceService.instance?.execute(t) }, 800)
        }

        // ---- historique
        title("Dernières commandes")
        val hist = para("", 13f)
        refreshers.add {
            hist.text = synchronized(VoiceService.history) {
                VoiceService.history.take(10).joinToString("\n") { "• $it" }
            }.ifEmpty { "Aucune pour l'instant." }
        }

        // ---- aide
        title("Raccourcis")
        val sc = para("", 13f)
        refreshers.add {
            val shortcuts = Shortcuts(this)
            val a = shortcuts.aliases()
            val l = shortcuts.learned()
            sc.text = buildString {
                append("Tes raccourcis : ").append(if (a.isEmpty()) "aucun pour l'instant." else a.entries.joinToString("\n", "\n") { "• « ${it.key} » → ${it.value}" })
                append("\n\nTâches apprises (rejouées sans IA) : ").append(if (l.isEmpty()) "aucune." else l.joinToString("\n", "\n") { "• ${it.phrase}" + if (it.uses > 0) " (${it.uses}×)" else "" })
                append("\n\nPour créer un raccourci, dis : « Quand je dis bonne nuit, fais mode silencieux puis éteins la lampe ».")
            }
        }
        button("Oublier les tâches apprises") {
            Shortcuts(this).forgetLearned(); refreshers.forEach { it() }
        }.icon(R.drawable.ic_delete)
        button("Tout ce que Daniel sait faire") { startActivity(Intent(this, GuideActivity::class.java)) }.icon(R.drawable.ic_guide)

    }

    // ---------------------------------------------------------------- mises à jour

    private var updateCard: LinearLayout? = null
    private var updateText: TextView? = null
    private var updateBtn: Button? = null
    private var notesBtn: Button? = null
    private var pendingRelease: Updater.Release? = null

    private fun buildUpdateCard() {
        val c = card().apply { visibility = View.GONE }
        container.addView(c)
        val t = TextView(this).apply { textSize = 15f; setPadding(0, 0, 0, dp(8)) }
        val b = Button(this).apply { isAllCaps = false; textSize = 16f }
        val notes = Button(this).apply {
            isAllCaps = false; text = "Toutes les notes de version"; icon(R.drawable.ic_notes)
            setOnClickListener { open(Intent(Intent.ACTION_VIEW, Uri.parse(Updater.CHANGELOG_URL))) }
        }
        c.addView(t); c.addView(b); c.addView(notes)
        updateCard = c; updateText = t; updateBtn = b; notesBtn = notes
        val tick = object : Runnable {
            override fun run() {
                refreshUpdateCard()
                if (prefs.updateDownloadId >= 0) ui.postDelayed(this, 1000)
            }
        }
        refreshers.add {
            ui.removeCallbacks(tick); tick.run()
            // Vérification automatique au plus deux fois par jour
            if (System.currentTimeMillis() - prefs.lastUpdateCheck > 12 * 3600_000L) checkUpdate(manual = false)
        }
    }

    private fun refreshUpdateCard() {
        val c = updateCard ?: return
        val t = updateText ?: return
        val b = updateBtn ?: return
        val state = Updater.downloadState(this)
        val r = pendingRelease
        when {
            state == 100 -> {
                c.visibility = View.VISIBLE
                t.text = "Mise à jour téléchargée."
                b.text = "Installer la mise à jour"; b.icon(R.drawable.ic_check)
                b.setOnClickListener { Updater.install(this) }
            }
            state != null && state >= 0 -> {
                c.visibility = View.VISIBLE
                t.text = "Téléchargement de la mise à jour… $state %"
                b.text = "Patientez…"; b.icon(0)
                b.setOnClickListener(null)
            }
            r != null -> {
                c.visibility = View.VISIBLE
                // Notes complètes (plus de coupure), et lien vers toutes les notes de version
                t.text = "Nouvelle version ${r.version} disponible" +
                    (if (r.notes.isNotBlank()) " :\n${r.notes}" else ".")
                notesBtn?.visibility = View.VISIBLE
                b.text = "Mettre à jour (${r.sizeMb} Mo)"; b.icon(R.drawable.ic_download)
                b.setOnClickListener {
                    Updater.download(this, r)
                    refreshers.forEach { it() }
                }
            }
            else -> {
                // Toujours visible : la version et la recherche de mise à jour, au même endroit
                c.visibility = View.VISIBLE
                t.text = "Daniel ${Updater.currentVersion(this)}" + if (checking) " · recherche d'une mise à jour…" else ""
                b.text = "Rechercher une mise à jour"; b.icon(R.drawable.ic_refresh)
                b.setOnClickListener { checkUpdate(manual = true) }
            }
        }
    }

    private var checking = false

    private fun checkUpdate(manual: Boolean) {
        checking = true
        refreshUpdateCard()
        Thread {
            val result = try {
                Result.success(Updater.check(this))
            } catch (e: Exception) {
                Result.failure(e)
            }
            ui.post {
                checking = false
                refreshUpdateCard()
                result.onSuccess { r ->
                    pendingRelease = r
                    if (manual && r == null) Toast.makeText(this, "Daniel est à jour.", Toast.LENGTH_LONG).show()
                    refreshUpdateCard()
                }.onFailure { e ->
                    if (manual) Toast.makeText(this, "Impossible de vérifier : ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    // ---------------------------------------------------------------- assistant de démarrage

    private val ui = android.os.Handler(android.os.Looper.getMainLooper())

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(Color.argb(40, 61, 90, 254))
        }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(12)
        layoutParams = lp
    }

    /**
     * Carte unique en haut de l'écran : UNE chose à faire à la fois, expliquée, avec un gros bouton
     * qui ouvre directement le bon réglage. Les autorisations indispensables sont revérifiées à chaque ouverture
     * (et donc après chaque mise à jour).
     */
    private fun buildGuide() {
        val c = card()
        container.addView(c)
        val head = TextView(this).apply { textSize = 19f; setTypeface(typeface, Typeface.BOLD) }
        val why = TextView(this).apply { textSize = 15f; setPadding(0, dp(6), 0, dp(4)) }
        val how = TextView(this).apply { textSize = 14f; setPadding(0, dp(4), 0, dp(10)); alpha = 0.8f }
        val main = Button(this).apply { isAllCaps = false; textSize = 17f }
        val extra = Button(this).apply { isAllCaps = false; text = "Infos sur l'appli (paramètre restreint)" }
        val skip = Button(this).apply { isAllCaps = false; text = "Plus tard" }
        c.addView(head); c.addView(why); c.addView(how); c.addView(main); c.addView(extra); c.addView(skip)
        var skipped = setOf<String>()

        val refresh = refresh@{
            extra.visibility = View.GONE
            guideShowsStart = false
            val missing = Permissions.missingRequired(this)
            if (missing.isNotEmpty()) {
                // ---- autorisations indispensables
                val m = missing.first()
                c.visibility = View.VISIBLE
                skip.visibility = View.GONE
                head.text = if (missing.size == 1) "Un réglage à faire : ${m.title.lowercase()}"
                else "${missing.size} réglages à faire — d'abord : ${m.title.lowercase()}"
                why.text = m.why
                how.text = m.how
                head.icon(R.drawable.ic_warning, CYAN)
                main.text = m.button
                main.icon(when (m.id) { "mic" -> R.drawable.ic_mic; "acc" -> R.drawable.ic_accessibility; "notif" -> R.drawable.ic_notifications; else -> 0 })
                when (m.id) {
                    "mic" -> main.setOnClickListener { requestMic() }
                    "notif" -> main.setOnClickListener {
                        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_MIC)
                    }
                    "acc" -> {
                        main.setOnClickListener {
                            openAccessibility()
                        }
                        if (Permissions.accessibilityState(this) == Permissions.AccState.ON_BUT_STOPPED) {
                            extra.visibility = View.VISIBLE
                            extra.text = "Empêcher qu'Android l'arrête"; extra.icon(R.drawable.ic_battery)
                            extra.setOnClickListener { open(Permissions.keepAliveIntent(this)) }
                        } else if (Build.VERSION.SDK_INT >= 33) {
                            extra.visibility = View.VISIBLE
                            extra.text = "Infos sur l'appli (paramètre restreint)"; extra.icon(R.drawable.ic_settings)
                            extra.setOnClickListener { open(Permissions.appInfoIntent(this)) }
                        }
                    }
                }
                return@refresh
            }
            Permissions.cancelNotification(this)

            // ---- étapes conseillées puis démarrage
            val aiOk = !LocalAi.supported || LocalAi.installed(this) != null || prefs.pendingDownloadId >= 0 || prefs.geminiReady
            val next = when {
                !aiOk && "ai" !in skipped && !prefs.onboardingDone -> "ai"
                !ignoringBattery() && "battery" !in skipped && !prefs.onboardingDone -> "battery"
                !VoiceService.isRunning -> "start"
                else -> null
            }
            if (next == null) {
                prefs.onboardingDone = true
                c.visibility = View.VISIBLE
                head.text = "Daniel est prêt et vous écoute"; head.icon(R.drawable.ic_check, CYAN)
                why.text = "Dites « Daniel », puis votre commande. Ou touchez la bulle flottante."
                how.text = "Exemples : « Daniel, ouvre YouTube », « Daniel, fais défiler », « Daniel, appelle Marie »."
                main.text = "Parler maintenant"; main.icon(R.drawable.ic_mic)
                main.setOnClickListener { VoiceService.start(this, VoiceService.ACTION_LISTEN_NOW) }
                skip.visibility = View.GONE
                return@refresh
            }
            c.visibility = View.VISIBLE
            guideShowsStart = next == "start"
            skip.visibility = if (next == "start") View.GONE else View.VISIBLE
            skip.setOnClickListener { skipped = skipped + next; refreshers.forEach { it() } }
            when (next) {
                "ai" -> {
                    val rec = LocalAi.recommended(this)
                    head.text = "Installer l'IA intégrée (conseillé)"; head.icon(R.drawable.ic_ai, CYAN)
                    why.text = "Pour que Daniel comprenne les demandes libres, sans internet ni compte."
                    how.text = "Recommandée pour votre téléphone : ${rec.name}. ${rec.description} Utilisez de préférence le Wi-Fi."
                    main.icon(R.drawable.ic_download)
                    main.text = "Installer (${if (rec.sizeMb >= 1000) "%.1f Go".format(rec.sizeMb / 1000.0) else "${rec.sizeMb} Mo"})"
                    main.setOnClickListener { LocalAi.download(this, rec); refreshers.forEach { it() } }
                }
                "battery" -> {
                    head.text = "Éviter que Daniel soit coupé (conseillé)"; head.icon(R.drawable.ic_battery, CYAN)
                    why.text = "Sinon, l'économie de batterie peut arrêter Daniel au bout d'un moment."
                    how.text = "Touchez le bouton puis « Autoriser »."
                    main.text = "Autoriser"; main.icon(R.drawable.ic_battery)
                    main.setOnClickListener {
                        @Suppress("BatteryLife")
                        open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
                    }
                }
                "start" -> {
                    head.text = "Tout est réglé !"; head.icon(R.drawable.ic_check, CYAN)
                    why.text = "Démarrez Daniel, puis dites par exemple « Daniel, ouvre YouTube »."
                    how.text = "Vous pouvez aussi toucher la bulle flottante pour parler."
                    main.text = "Démarrer Daniel"; main.icon(R.drawable.ic_play)
                    main.setOnClickListener {
                        // Démarre et écoute tout de suite : pas besoin de toucher la bulle ensuite
                        VoiceService.start(this, VoiceService.ACTION_LISTEN_NOW)
                        container.postDelayed({ refreshers.forEach { it() } }, 700)
                    }
                }
            }
        }
        refreshers.add(refresh)
    }

    /** Après une mise à jour (ou depuis la notification) : on fait le point sur les réglages. */
    private fun checkAfterUpdate(force: Boolean) {
        val code = if (Build.VERSION.SDK_INT >= 28) packageManager.getPackageInfo(packageName, 0).longVersionCode.toInt()
        else @Suppress("DEPRECATION") packageManager.getPackageInfo(packageName, 0).versionCode
        val updated = prefs.lastVersionCode in 1 until code || (prefs.lastVersionCode == 0 && prefs.onboardingDone)
        prefs.lastVersionCode = code
        val missing = Permissions.missingRequired(this)
        if ((updated || force) && missing.isNotEmpty()) {
            android.app.AlertDialog.Builder(this)
                .setTitle(if (updated) "Daniel a été mis à jour" else "Un réglage est nécessaire")
                .setMessage(
                    (if (updated) "Android a désactivé " + (if (missing.size == 1) "un réglage" else "${missing.size} réglages") + " pendant la mise à jour.\n\n" else "") +
                        missing.joinToString("\n") { "• " + it.title } +
                        "\n\nTouchez « Régler maintenant » : je vous guide pas à pas."
                )
                .setPositiveButton("Régler maintenant") { _, _ ->
                    val m = missing.first()
                    when (m.id) {
                        "acc" -> openAccessibility()
                        "mic" -> requestMic()
                        else -> refreshers.forEach { it() }
                    }
                }
                .setNegativeButton("Plus tard", null)
                .show()
        } else if (updated && missing.isEmpty()) {
            Toast.makeText(this, "Daniel est à jour. Tous les réglages sont bons.", Toast.LENGTH_LONG).show()
        }
    }

    /** Bloc « IA intégrée » : état, téléchargement, mise à jour. */
    private fun buildLocalAi() {
        title("IA intégrée (sans internet)").icon(R.drawable.ic_ai, CYAN)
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
        if (!LocalAi.supported) {
            status.text = "L'IA intégrée demande un téléphone 64 bits, ce qui n'est pas le cas de celui-ci. " +
                "Toutes les commandes vocales fonctionnent quand même, et vous pouvez utiliser l'IA en ligne Gemini (réglages détaillés)."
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
                    refreshers.forEach { it() }
                }
            }
            inst != null -> {
                val upd = LocalAi.updateAvailable(this)
                status.text = "${inst.name} installée.\n" +
                    if (upd != null) "Une nouvelle version est disponible : ${upd.name}." else "Daniel l'utilise pour les demandes libres."
                action.text = if (upd != null) "Mettre à jour l'IA" else "Supprimer l'IA (libère ${inst.sizeMb} Mo)"
                action.icon(if (upd != null) R.drawable.ic_download else R.drawable.ic_delete)
                action.setOnClickListener {
                    if (upd != null) LocalAi.download(this, upd) else LocalAi.delete(this)
                    refreshers.forEach { it() }
                }
                val alt = LocalAi.CATALOG.firstOrNull { it.id != inst.id && it.minRamGb != inst.minRamGb }
                if (alt != null) {
                    other.visibility = View.VISIBLE
                    other.text = "Passer à : ${alt.name}"
                    other.setOnClickListener { confirmDownload(alt, ram) }
                }
            }
            else -> {
                status.text = (p?.takeIf { it.failed }?.text?.plus("\n\n") ?: "") +
                    "Aucune IA installée. Votre téléphone a environ $ram Go de mémoire.\nRecommandée : ${rec.name}. ${rec.description}"
                action.text = "Installer ${rec.name}"; action.icon(R.drawable.ic_download)
                action.setOnClickListener { LocalAi.download(this, rec); refreshers.forEach { it() } }
                val alt = LocalAi.CATALOG.firstOrNull { it.id != rec.id }
                if (alt != null) {
                    other.visibility = View.VISIBLE
                    other.text = "Ou installer : ${alt.name}"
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
                    if (tooBig) "\n\nAttention : votre téléphone (≈ $ram Go) risque d'être trop juste : l'IA pourrait être très lente ou se fermer." else ""
            )
            .setPositiveButton("Télécharger") { _, _ -> LocalAi.download(this, m); refreshers.forEach { it() } }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun restartIfRunning() {
        if (VoiceService.isRunning) {
            VoiceService.stop(this)
            container.postDelayed({ VoiceService.start(this) }, 1200)
        }
    }
}
