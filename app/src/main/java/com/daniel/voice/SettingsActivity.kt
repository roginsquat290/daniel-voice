package com.daniel.voice

import android.Manifest
import android.app.NotificationManager
import android.content.Context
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

/**
 * Les paramètres : un menu court, puis une page par sujet (autorisations, écoute et voix, IA, confidentialité et sécurité, aide).
 * Chaque page est un écran à part entière, ouvert par-dessus le menu : le retour y ramène.
 */
class SettingsActivity : DanielScreen() {

    internal enum class Page(val title: String, val subtitle: String) {
        MENU("Paramètres", ""),
        ACCESS("Autorisations", "Ce que Daniel a le droit de faire"),
        VOICE("Écoute et voix", "Comment tu l'appelles, comment il te répond"),
        AI("Intelligence artificielle", "Pour tes questions et les demandes compliquées"),
        PRIVACY("Confidentialité et sécurité", "Ce qui reste sur ton téléphone, ce qui en sort"),
        HELP("Aide", "Le guide, les bulles d'aide, tes dernières demandes")
    }

    companion object {
        /** Ouvre la page de l'IA directement sur le guide « Obtenir ma clé Gemini gratuite ». */
        const val EXTRA_GEMINI_GUIDE = "gemini_guide"
        private const val EXTRA_PAGE = "page"

        internal fun pageIntent(ctx: Context, p: Page) = Intent(ctx, SettingsActivity::class.java).putExtra(EXTRA_PAGE, p.name)
    }

    private var startWake = ""
    private var startLang = ""
    private var startWakeOn = true

    private val wantsGuide get() = intent?.getBooleanExtra(EXTRA_GEMINI_GUIDE, false) == true
    private val part by lazy {
        if (wantsGuide) Page.AI else intent?.getStringExtra(EXTRA_PAGE).let { n -> Page.entries.firstOrNull { it.name == n } } ?: Page.MENU
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startWake = prefs.wakeWord; startLang = prefs.language; startWakeOn = prefs.wakeWordEnabled
        setupScreen()
        topBar(part.title, if (part == Page.MENU) "Daniel ${try { Updater.currentVersion(this) } catch (_: Exception) { "" }}".trim() else part.subtitle)
        when (part) {
            Page.MENU -> buildMenu()
            Page.ACCESS -> buildPermissions()
            Page.VOICE -> buildListening()
            Page.AI -> buildAi()
            Page.PRIVACY -> buildPrivacy()
            Page.HELP -> buildHelp()
        }
        if (wantsGuide) showGeminiGuide(true, scroll = true)
    }

    override val tour get() = if (part == Page.MENU) Tours.SETTINGS else null

    // ---------------------------------------------------------------- menu

    private fun buildMenu() {
        fun page(p: Page, icon: Int, tag: String, state: () -> Pair<String, Boolean>) = entry(icon, p.title, tag, state) { startActivity(pageIntent(this, p)) }

        page(Page.ACCESS, R.drawable.ic_accessibility, "param_autorisations") {
            val missing = listOfNotNull("le micro".takeIf { !hasMic() }, "le contrôle de l'écran".takeIf { !accessibilityEnabled() })
            if (missing.isEmpty()) "Micro et contrôle de l'écran : autorisés" to false else "À autoriser : ${missing.joinToString(" et ")}" to true
        }
        page(Page.VOICE, R.drawable.ic_volume, "param_voix") { "Le mot « ${prefs.wakeWord} », sa voix, la bulle" to false }
        page(Page.AI, R.drawable.ic_ai, "param_ia") {
            val ready = readyAis()
            when {
                !prefs.aiEnabled -> "Coupée"
                ready.isEmpty() -> "Aucune pour l'instant. Gemini est gratuit"
                else -> "Prête : ${ready.joinToString(", ")}"
            } to false
        }
        page(Page.PRIVACY, R.drawable.ic_shield, "param_confidentialite") { "Données sensibles, arnaques, ce qui part en ligne" to false }
        entry(R.drawable.ic_bookmark, "Mémoire", "param_memoire", {
            val s = Shortcuts(this)
            val l = s.learned().size; val a = s.aliasList().size
            (if (l + a == 0) "Les tâches que Daniel a apprises et tes raccourcis" else "$l tâche${if (l > 1) "s" else ""} apprise${if (l > 1) "s" else ""}, $a raccourci${if (a > 1) "s" else ""}") to false
        }) { startActivity(Intent(this, MemoryActivity::class.java)) }
        entry(R.drawable.ic_bolt, "Mes automatisations", "param_automatisations", { "Tes règles « Quand… alors… »" to false }) { AutomationsActivity.open(this) }
        page(Page.HELP, R.drawable.ic_help, "param_aide") { Page.HELP.subtitle to false }
    }

    /** Une ligne du menu. [state] : ce qu'elle dit de l'état actuel, et true s'il manque quelque chose (en orange). */
    private fun entry(icon: Int, title: String, tag: String, state: () -> Pair<String, Boolean>, onClick: () -> Unit) {
        val row = tileView(Tile(icon, title, state().first, tag, onClick), wide = true)
        page.addView(row, lpFull(dp(10)))
        val sub = row.findViewWithTag<TextView>("$tag:etat")
        refreshers.add {
            val (text, missing) = state()
            sub.text = text; sub.setTextColor(if (missing) AMBER else LILAC)
            row.contentDescription = "$title. $text"
        }
    }

    /** Les IA prêtes à servir, telles qu'on les nomme à l'écran. */
    private fun readyAis() = listOfNotNull(
        "Gemini".takeIf { prefs.geminiReady },
        "IA du téléphone".takeIf { LocalAi.installed(this) != null },
        CloudAi.label(prefs.paidProvider).takeIf { prefs.paidReady }
    )

    // ---------------------------------------------------------------- aide

    private fun buildHelp() {
        button("Tout ce que Daniel sait faire", primary = true) { startActivity(Intent(this, GuideActivity::class.java)) }.icon(R.drawable.ic_guide)
        section("Bulles d'aide", R.drawable.ic_help) {
            para("Sur les écrans principaux, des bulles t'expliquent les boutons la première fois. Le point d'interrogation, en haut, les remontre.")
            button("Revoir toutes les aides") {
                prefs.resetTours()
                toast("C'est fait : les bulles d'aide reviendront sur chaque écran.", true)
            }.icon(R.drawable.ic_refresh).apply {
                tag = "param_revoir"
                contentDescription = "Revoir toutes les aides : les bulles reviendront sur chaque écran"
            }
        }
        section("Tes dernières demandes", R.drawable.ic_history) {
            val hist = para("")
            refreshers.add {
                hist.text = synchronized(VoiceService.history) { VoiceService.history.take(10).joinToString("\n") { "- $it" } }.ifEmpty { "Aucune pour l'instant." }
            }
            para("Elles ne sont pas enregistrées : la liste s'efface quand Android ferme Daniel.", 13f)
        }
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
     * Ligne d'autorisation : icône d'état, intitulé, statut clair (« Autorisé », « À activer : pour… ») et bouton.
     * [why] : à quoi elle sert. [verb] : "autoriser" ou "activer".
     */
    private fun step(label: String, why: String, main: Boolean, verb: String, isOk: () -> Boolean, action: () -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        val state = ImageView(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(8), 0) }
        val name = TextView(this).apply { text = label; textSize = 15f; setTextColor(Color.WHITE) }
        val status = TextView(this).apply { textSize = 13f; setPadding(0, dp(2), 0, 0) }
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
            val color = if (ok) CYAN else if (main) AMBER else LILAC
            state.setImageResource(if (ok) R.drawable.ic_check else R.drawable.ic_warning)
            state.imageTintList = android.content.res.ColorStateList.valueOf(color)
            status.setTextColor(color)
            status.text = when {
                ok -> done
                main -> "À $verb : $why"
                else -> "Facultatif : $why"
            }
            btn.visibility = if (ok) View.GONE else View.VISIBLE
        }
        refreshers.add(refresh); refresh()
    }

    private fun buildPermissions() {
        section("Les deux principales", R.drawable.ic_accessibility) {
            step("Micro et notifications", "pour t'entendre et te répondre", true, "autoriser", { hasMic() }) { requestMic() }
            step(
                "Contrôle de l'écran (accessibilité)",
                if (Edition.AUTONOMOUS_AI) "pour toucher, écrire et lire à ta place" else "pour faire le geste que tu demandes et te montrer où toucher",
                true, "activer", { accessibilityEnabled() }
            ) { openAccessibility() }
            // Android 13 et plus bloque ce réglage pour une appli installée hors du Play Store
            if (Build.VERSION.SDK_INT >= 33 && !Edition.PLAY) onlyIf({ !accessibilityEnabled() }) {
                para(
                    "Android affiche « Paramètre restreint » ? Touche le bouton ci-dessous, puis le menu en haut à droite et " +
                        "« Autoriser les paramètres restreints ». Reviens ici et réessaie."
                )
                button("Infos sur l'appli") {
                    open(Permissions.appInfoIntent(this))
                    toast("Menu en haut à droite, puis « Autoriser les paramètres restreints ».", true)
                }.icon(R.drawable.ic_settings)
            }
        }
        section("Selon tes besoins", R.drawable.ic_check) {
            // Sans l'autorisation SMS (édition play), un message s'ouvre tout écrit et c'est toi qui l'envoies
            val people = listOfNotNull(
                Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS.takeIf { Edition.DIRECT_SMS }
            )
            step(
                if (Edition.DIRECT_SMS) "Contacts, appels et SMS" else "Contacts et appels",
                if (Edition.DIRECT_SMS) "pour appeler et écrire à tes proches" else "pour appeler tes proches par leur nom", false, "autoriser", { people.all { granted(it) } }
            ) { Permissions.ask(this, people.toTypedArray(), REQ_OPTIONAL) }
            step("Caméra", "pour lire, traduire et décrire ce que tu vises", false, "autoriser", { granted(Manifest.permission.CAMERA) }) {
                Permissions.ask(this, arrayOf(Manifest.permission.CAMERA), REQ_OPTIONAL)
            }
            step("Bulle par-dessus les applis", "pour parler à Daniel depuis n'importe quelle appli", false, "autoriser", { Settings.canDrawOverlays(this) }) {
                open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
            step("Mode silencieux", "pour couper ou remettre la sonnerie", false, "autoriser", {
                (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).isNotificationPolicyAccessGranted
            }) { open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
            step("Luminosité", "pour éclaircir ou assombrir l'écran", false, "autoriser", { Settings.System.canWrite(this) }) {
                open(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
            }
        }
        // L'édition play n'a aucune de ces trois autorisations
        if (Edition.ALL_FILES || Edition.APP_USAGE || Edition.LOCATION) section("Pour ranger et surveiller le téléphone", R.drawable.ic_storage) {
            if (Edition.ALL_FILES) {
                step("Photos, vidéos et musique", "pour voir ce qui prend de la place", false, "autoriser", { StorageAssistant.hasMediaAccess(this) }) {
                    Permissions.ask(this, StorageAssistant.mediaPermissions(), REQ_OPTIONAL)
                }
                if (Build.VERSION.SDK_INT >= 30) step("Tous les fichiers", "pour ranger aussi tes documents et téléchargements", false, "autoriser", { StorageAssistant.hasAllFiles(this) }) {
                    if (!Permissions.openFirst(this, Permissions.allFilesIntents(this))) toast("Impossible d'ouvrir cet écran sur ce téléphone", true)
                }
            }
            if (Edition.APP_USAGE) step("Données d'utilisation", "pour connaître la taille des applis et celles qui ne servent plus", false, "autoriser", { NetworkInfo.hasUsageAccess(this) }) {
                open(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                toast("Touche Daniel dans la liste, puis autorise l'accès.", true)
            }
            if (Edition.LOCATION) step("Position", "pour afficher le nom de ton Wi-Fi et les réseaux voisins", false, "autoriser", { granted(Manifest.permission.ACCESS_FINE_LOCATION) }) {
                Permissions.ask(this, arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), REQ_OPTIONAL)
            }
            para("Daniel te les demande aussi au moment où elles servent. Pour ranger, ni tes fichiers ni leurs noms ne quittent ton téléphone.", 13f)
        }
        section("Si Android arrête Daniel tout seul", R.drawable.ic_battery) {
            step("Économie de batterie", "pour qu'elle ne coupe pas Daniel", false, "autoriser", { ignoringBattery() }) {
                open(Permissions.batteryIntent(this))
                if (!Edition.ASK_BATTERY) toast(Permissions.BATTERY_HOW, true)
            }
            button(if (Permissions.isXiaomi()) "Démarrage automatique (Xiaomi)" else "Autres réglages de batterie") {
                open(Permissions.keepAliveIntent(this))
            }.icon(R.drawable.ic_battery)
        }
    }

    // ---------------------------------------------------------------- écoute et voix

    private fun buildListening() {
        section("Appeler Daniel", R.drawable.ic_mic) {
            needs("Daniel ne t'entend pas encore : il lui faut le micro.", "Autoriser le micro", "param_voix_micro", { !hasMic() }) { requestMic() }
            needs("Daniel est arrêté : il n'écoute pas pour l'instant.", "Démarrer Daniel", "param_voix_demarrer", { hasMic() && !VoiceService.isRunning }) {
                VoiceService.start(this); ui.postDelayed({ if (!isDestroyed) refreshAll() }, 900)
            }
            switch("Réagir quand je dis « ${prefs.wakeWord} »", prefs.wakeWordEnabled) { prefs.wakeWordEnabled = it; refreshAll() }
            val how = para("")
            refreshers.add {
                how.text = if (prefs.wakeWordEnabled) "Il attend ce mot sans internet et sans bip. Tu peux tout dire d'une traite : « ${prefs.wakeWord}, ouvre YouTube »."
                else "Attention : tout ce qui est dit près du téléphone est alors pris pour une demande, et le micro fait un bip toutes les quelques secondes."
            }
            collapsible("Changer le mot ou la langue") {
                label("Le mot qui appelle Daniel")
                field("Daniel", prefs.wakeWord).onText { prefs.wakeWord = it }
                label("Langue (fr-FR, fr-BE, fr-CA…)")
                field("fr-FR", prefs.language).onText { prefs.language = it.trim().ifEmpty { "fr-FR" } }
                switch("Couper le bip du micro", prefs.muteBeeps) { prefs.muteBeeps = it }
            }
        }
        section("Sa voix", R.drawable.ic_volume) {
            switch("Daniel répond à voix haute", prefs.speakReplies) { prefs.speakReplies = it }
            button("Voix de Daniel") { VoicePicker.show(this) }.icon(R.drawable.ic_volume)
            switch("Pouvoir l'interrompre à la voix", prefs.bargeIn) { prefs.bargeIn = it }
            para(
                "Pendant qu'il lit un long texte, dis « ${prefs.wakeWord}, stop », « ${prefs.wakeWord}, moins vite » ou « ${prefs.wakeWord}, plus fort ». « Continue » reprend la lecture. " +
                    "Si Daniel se coupe tout seul, éteins ce réglage : un appui sur la bulle l'arrête toujours.", 13f
            )
        }
        section("L'avoir toujours sous la main", R.drawable.ic_face) {
            switch("Afficher la bulle flottante", prefs.showBubble) {
                prefs.showBubble = it
                if (VoiceService.isRunning) VoiceService.start(this, VoiceService.ACTION_REFRESH)
                refreshAll()
            }
            // La bulle passe par le contrôle de l'écran quand il est activé : l'autorisation à part ne sert que sans lui
            needs(
                "La bulle ne peut pas encore s'afficher par-dessus tes applis.", "Autoriser la bulle", "param_voix_bulle",
                { prefs.showBubble && !Settings.canDrawOverlays(this) && !accessibilityEnabled() }
            ) { open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
            switch("Démarrer Daniel avec le téléphone", prefs.startOnBoot) { prefs.startOnBoot = it; refreshAll() }
            para("Pratique si tu ne peux pas toucher l'écran : après un redémarrage, il t'écoute de nouveau dès que le téléphone est déverrouillé.", 13f)
            needs(
                "Pour redémarrer tout seul, Daniel a besoin du contrôle de l'écran.", "Activer le contrôle de l'écran", "param_voix_demarrage",
                { prefs.startOnBoot && !accessibilityEnabled() }
            ) { openAccessibility() }
            button("L'ouvrir par un appui long sur Accueil") {
                open(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).takeIf { it.resolveActivity(packageManager) != null }
                    ?: Intent("android.settings.MANAGE_DEFAULT_APPS_SETTINGS"))
            }.icon(R.drawable.ic_mic).apply { contentDescription = "Choisir Daniel comme assistant du téléphone, pour l'ouvrir par un appui long sur Accueil" }
            para("Tu peux aussi ajouter la tuile « Daniel » dans les réglages rapides, en haut de l'écran.", 13f)
        }
        section("Sans parler ni toucher", R.drawable.ic_accessibility) {
            para(
                "Android sait piloter le téléphone avec le visage : un sourire pour avancer, un haussement de sourcils pour valider. " +
                    "Dans Accessibilité, active « Contacteurs » (Switch Access), puis choisis la caméra."
            )
            button("Ouvrir les réglages d'accessibilité") {
                open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                toast("Touche « Contacteurs » (Switch Access), active-le, puis choisis la caméra.", true)
            }.icon(R.drawable.ic_accessibility)
        }
    }

    // ---------------------------------------------------------------- IA

    private fun buildAi() {
        page.addView(card().also { container = it })
        val status = para("", 15f)
        refreshers.add {
            val ready = readyAis()
            status.text = when {
                !prefs.aiEnabled -> "L'IA est coupée. Daniel comprend les commandes simples, et rien ne part sur internet."
                ready.isEmpty() -> "Sans IA, Daniel fait déjà beaucoup : ouvrir une appli, régler le son, dépanner, vérifier un message. " +
                    "Avec une IA, il répond aussi à tes questions, décrit une photo et ${if (Edition.AUTONOMOUS_AI) "fait une tâche compliquée à ta place" else "te montre où toucher"}."
                else -> "Prête${if (ready.size > 1) "s" else ""} : ${ready.joinToString(", ")}."
            }
        }
        onlyIf({ readyAis().isNotEmpty() || !prefs.aiEnabled }) {
            switch("Utiliser l'IA", prefs.aiEnabled) { prefs.aiEnabled = it; refreshAll() }.tag = "param_ia_active"
        }
        onlyIf({ prefs.lastGuide.isNotEmpty() }) {
            val last = para("", 13f).apply { tag = "param_dernier_guidage" }
            refreshers.add { last.text = "Dernier « montre-moi comment » : première consigne en ${prefs.lastGuide.replaceFirst(' ', '\u00A0')}." }
        }
        container = page

        section("Gemini, gratuit et en ligne", R.drawable.ic_web) { buildGemini() }
        buildLocalAi()

        // Avec une seule IA, il n'y a rien à choisir
        onlyIf({ readyAis().size > 1 || prefs.aiMode != "auto" }) {
            section("Laquelle utiliser ?", R.drawable.ic_check) {
                radios(AiRouter.MODES.map { it to AiRouter.modeLabel(it) }, prefs.aiMode) { prefs.aiMode = it; refreshAll() }
                para("Automatique : ce qui est sensible reste sur le téléphone, le reste va vers Gemini. S'il est saturé, une autre IA prend le relais.")
            }
        }

        section("Pour aller plus loin", R.drawable.ic_settings) {
            collapsible("IA payante (facultative)") { buildPaidAi() }
            divider()
            collapsible("Réglages avancés") {
                label("Modèle Gemini")
                field(Prefs.DEFAULT_MODEL, prefs.aiModel).onText { prefs.aiModel = it }
                para("Pour chaque usage, choisis une IA précise ou laisse « Suit le choix général ».", 13f)
                val options = listOf("default" to "Suit le choix général") + AiRouter.MODES.map { it to AiRouter.modeLabel(it) }
                AiRouter.USAGES.forEach { (id, name) ->
                    title(name)
                    radios(options, prefs.aiModeRaw(id)) { prefs.setAiModeFor(id, it) }
                }
            }
        }
    }

    private fun buildGemini() {
        para("Pour tes questions, tes photos${if (Edition.AUTONOMOUS_AI) " et les longues tâches" else ""}. Il faut un compte Google et avoir 18 ans ou plus.")
        para("Moins de 18 ans ? Google ne le permet pas. Sans IA, tu peux déjà traduire une photo, la faire lire et scanner en PDF.", 13f)
        buildGeminiGuide()
        label("Ta clé Gemini")
        geminiField = field(CloudAi.keyHint("gemini"), prefs.apiKey, password = true).onText {
            prefs.apiKey = GeminiKey.normalize(it); refreshStatusLater()
        }
        button("Coller ma clé") { pasteGeminiKey() }.icon(R.drawable.ic_copy).tag = "param_coller"
        geminiResult = para("", 15f).apply { visibility = View.GONE; tag = "param_cle_etat"; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        onlyIf({ prefs.geminiReady }) {
            button("Vérifier ma clé") { testGeminiKey() }.icon(R.drawable.ic_check).tag = "param_verifier"
        }
    }

    private fun buildPaidAi() {
        para(
            "Pour plus de précision, ou en renfort quand Gemini est saturé. Il faut une clé (« clé API ») payée à l'usage, créée sur le site du fournisseur. " +
                "Un abonnement Claude Pro ou ChatGPT Plus ne marche pas ici."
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
            para("Deux minutes, sans carte bancaire.", 14f)
            GeminiKey.PRIVACY.forEach { para(it, 14f) }
            GeminiKey.STEPS.forEachIndexed { i, t ->
                para("${i + 1}. $t", 14f)
                if (i == 0) button("Ouvrir Google AI Studio") {
                    sentToStudio = true
                    open(Intent(Intent.ACTION_VIEW, Uri.parse(GeminiKey.URL)))
                    // Là-bas, cet écran n'est plus visible : l'étape suivante reste sous les yeux, et un appui ramène ici
                    toast(GeminiKey.NEXT, true)
                    Permissions.notifyHelp(this, "Ta clé Gemini", GeminiKey.NEXT + " Touche ici pour revenir.", pageIntent(this, Page.AI))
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
        out.visibility = View.VISIBLE; out.setTextColor(LILAC)
        out.text = "Je vérifie la clé auprès de Google…"
        Thread {
            val r = GeminiKey.check(key)
            ui.post {
                if (isDestroyed || prefs.apiKey != key) return@post
                out.text = r.message
                out.setTextColor(if (r.ok) CYAN else AMBER)
            }
        }.start()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Le presse-papiers n'est lisible qu'une fois la fenêtre au premier plan (Android 10+)
        if (part != Page.AI || !hasFocus || clipboardChecked) return
        clipboardChecked = true
        // Avec une clé déjà en place, seulement au retour de Google AI Studio : la personne vient peut-être d'en créer une nouvelle
        if (prefs.apiKey.isNotBlank() && !sentToStudio) return
        val key = GeminiKey.extract(clipboardText())?.takeIf { it != prefs.apiKey && it != declinedKey } ?: return
        android.app.AlertDialog.Builder(this)
            .setTitle("Utiliser la clé copiée ?")
            .setMessage("Une clé Gemini (${GeminiKey.masked(key)}) est dans ton presse-papiers. " +
                if (prefs.apiKey.isBlank()) "La mettre dans Daniel ?" else "La mettre à la place de l'ancienne ?")
            .setPositiveButton("Utiliser") { _, _ -> useGeminiKey(key) }
            .setNegativeButton("Non merci") { _, _ -> declinedKey = key }
            .show()
    }

    override fun onResume() {
        super.onResume()
        if (part == Page.AI) Permissions.cancelHelp(this)
    }

    override fun onStop() {
        super.onStop()
        clipboardChecked = false   // on revient peut-être avec une clé copiée
    }

    private val statusRefresh = Runnable { refreshAll() }
    private fun refreshStatusLater() {
        ui.removeCallbacks(statusRefresh); ui.postDelayed(statusRefresh, 600)
    }

    // ---------------------------------------------------------------- IA du téléphone

    /** L'IA installée sur le téléphone : état, téléchargement, mise à jour. */
    private fun buildLocalAi() = section("IA du téléphone, sans internet", R.drawable.ic_smartphone) {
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
            status.text = "Ton téléphone ne peut pas la faire tourner (il faut un modèle 64 bits). Tu peux utiliser Gemini."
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
                    "Pour ce qui est sensible, et quand internet manque. Rien ne sort du téléphone, mais elle est plus lente et prend de la place.\nPour ton téléphone (environ $ram Go de mémoire) : ${rec.name}. ${rec.description}"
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

    // ---------------------------------------------------------------- confidentialité et sécurité

    /** Ce qui reste sur le téléphone, ce qui part, et comment revenir sur ses accords. */
    private fun buildPrivacy() {
        section("Données sensibles", R.drawable.ic_shield) {
            switch("Ne jamais les envoyer à une IA en ligne", prefs.protectSensitive) { prefs.protectSensitive = it }
            para(
                "Banque, santé, mots de passe, codes : Daniel les repère à l'appli ouverte, aux mots et aux numéros. " +
                    "Il les confie à l'IA du téléphone, ou il refuse. Il peut se tromper : garde l'œil ouvert."
            )
            label("À protéger aussi (sépare par des virgules)")
            field("Ex. : impôts, avocat, mon employeur", prefs.sensitiveExtra).onText { prefs.sensitiveExtra = it }
        }
        section("Arnaques", R.drawable.ic_warning) {
            switch("Me prévenir quand un message ressemble à une arnaque", prefs.scamGuard) { prefs.scamGuard = it }
            button(ScamActivity.TITLE) { ScamActivity.open(this) }.icon(R.drawable.ic_shield)
        }
        section("Ce qui part en ligne", R.drawable.ic_web) {
            container.tag = "param_en_ligne"
            para("Daniel n'a ni compte, ni serveur, ni publicité.")
            title("Ta voix")
            para("Le mot « ${prefs.wakeWord} » est reconnu sur ton téléphone. La phrase qui suit passe par la reconnaissance vocale d'Android, " +
                "souvent celle de Google, qui peut la traiter sur internet. Ce que tu écris n'y passe pas.")
            title("Avec une IA en ligne")
            para(
                "Seulement si tu as ajouté ta clé. Elle reçoit ta question ou ta photo" + (if (Edition.AUTONOMOUS_AI) " et, pendant une tâche, le texte de l'écran."
                else ". Quand Daniel te montre où toucher, elle reçoit aussi le nom des boutons à l'écran, avec son image s'ils n'en ont pas.")
            )
            switch("Envoyer aussi l'image de l'écran à l'IA en ligne (plus précis)", prefs.aiUseScreenshots) { prefs.aiUseScreenshots = it }
            button("Politique de confidentialité") { open(Intent(Intent.ACTION_VIEW, Uri.parse(ConsentActivity.PRIVACY_URL))) }.icon(R.drawable.ic_web)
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
    }
}

/** Clé Gemini : guide, format, test. Partie pure testable (sauf [test], qui appelle Google). */
internal object GeminiKey {
    const val URL = "https://aistudio.google.com/apikey"

    val STEPS = listOf(
        "Touche « Ouvrir Google AI Studio » ci-dessous.",
        "Connecte-toi avec ton compte Google (le même que pour Gmail ou YouTube). La première fois, accepte les conditions d'utilisation.",
        "Touche « Create API key » (« Créer une clé API » si la page est en français). S'il te demande un projet, choisis celui " +
            "qui est proposé (souvent « Default Gemini Project ») ou crées-en un, peu importe son nom. Pour un nouveau compte, " +
            "une clé est parfois déjà créée : elle apparaît dans la liste.",
        "Copie la clé entière avec l'icône de copie, à côté. C'est une longue suite de lettres et de chiffres.",
        "Reviens ici. Daniel te propose la clé copiée ; sinon, touche « Coller ma clé ».",
        "Daniel la vérifie et l'enregistre tout seul. Quand tu lis « Clé valide », c'est fini.",
    )

    /** À lire avant les étapes : ce que deviennent la clé et les échanges. */
    val PRIVACY = listOf(
        "Ta clé reste sur ton téléphone. Ne la donne à personne.",
        "En France et dans l'Union européenne, tes échanges avec Gemini ne servent pas à améliorer les produits de Google. " +
            "Ailleurs, l'offre gratuite peut les utiliser et les faire relire par des personnes."
    )

    /** Le geste suivant, une fois dans Google AI Studio. */
    const val NEXT = "Touche « Create API key », copie la clé, puis reviens dans Daniel."

    /**
     * Depuis le 28 mai 2026, Google AI Studio crée des clés « AQ.… » ; les plus anciennes commencent par AIza.
     * Google ne garantit aucune forme : ces débuts servent à reconnaître une clé dans un texte copié, jamais à en refuser une. Seul l'essai tranche.
     */
    private val KNOWN = Regex("(?:AIza|AQ\\.)[0-9A-Za-z._\\-]{26,250}")
    private val PLAUSIBLE = Regex("[0-9A-Za-z._\\-]{30,260}")

    /** Clé d'un autre fournisseur, collée au mauvais endroit. */
    private fun otherProvider(t: String) = when {
        t.startsWith("sk-ant-") -> "Claude"
        t.startsWith("sk-") -> "ChatGPT"
        else -> null
    }

    /** Enlève espaces, retours à la ligne et guillemets autour. */
    fun normalize(raw: String) = raw.trim().trim('"', '\'', '«', '»', ' ', '\u00A0').replace(Regex("\\s"), "")

    fun looksValid(key: String) = normalize(key).let { PLAUSIBLE.matches(it) && otherProvider(it) == null }

    /** Une clé Gemini reconnue à coup sûr dans un texte copié (même entouré d'autre chose), ou null. Sert à la proposer sans qu'on la demande. */
    fun extract(text: String): String? = (KNOWN.matchEntire(normalize(text)) ?: KNOWN.find(text))?.value?.trimEnd('.')

    /** Ce que la personne vient de coller : une clé reconnue, ou tout ce qui peut en être une. */
    fun fromPaste(text: String): String? = extract(text) ?: normalize(text).takeIf { looksValid(it) }

    fun notAKey(text: String): String = otherProvider(normalize(text))?.let { "C'est une clé $it. Colle-la plus bas, dans « IA payante »." }
        ?: "Ce que tu as copié n'est pas une clé. Dans Google AI Studio, touche l'icône de copie à côté de la clé."

    fun masked(key: String) = if (key.length > 10) key.take(4) + "…" + key.takeLast(4) else "…"

    /** Google refuse cette clé : inutile de réessayer, il en faut une autre. */
    fun refused(code: Int, body: String) = code == 401 || code == 403 || body.uppercase().let { "API_KEY_INVALID" in it || "API KEY NOT VALID" in it }

    /** Ce que Daniel dit quand la clé ne marche plus pendant une demande. */
    const val REFUSED = "Google refuse ta clé Gemini. Crées-en une nouvelle dans Paramètres, Intelligence artificielle"

    data class Result(val ok: Boolean, val message: String)

    /** Traduit la réponse de Google en phrase claire. [code] = -1 : pas de connexion. */
    fun interpret(code: Int, body: String): Result {
        val b = body.uppercase()
        return when {
            code in 200..299 -> Result(true, "Clé valide, et enregistrée sur ton téléphone. C'est fini.")
            code == -1 -> Result(false, "Pas d'internet : vérifie le Wi-Fi ou les données mobiles, puis réessaie.")
            code == 429 || "RESOURCE_EXHAUSTED" in b ->
                Result(true, "La clé marche, mais la limite gratuite du moment est atteinte. Elle se remet à zéro, en général le lendemain.")
            (code == 400 || code == 403) && ("LOCATION" in b || "REGION" in b || "COUNTRY" in b) ->
                Result(false, "Gemini n'est pas disponible pour ce compte ou ce pays.")
            code == 403 && ("SERVICE_DISABLED" in b || "HAS NOT BEEN USED" in b) ->
                Result(false, "Cette clé n'ouvre pas Gemini. Crée-la dans Google AI Studio plutôt que dans Google Cloud.")
            refused(code, b) || code == 400 ->
                Result(false, "Google refuse cette clé. Copie-la de nouveau en entier. Si elle date d'avant juin 2026, crées-en une nouvelle : Google a changé ses clés.")
            code >= 500 -> Result(false, "Google ne répond pas correctement pour l'instant. Réessaie dans quelques minutes.")
            else -> Result(false, "Google a répondu par une erreur ($code). Réessaie, ou crée une nouvelle clé.")
        }
    }

    /** Ce que l'écran appelle : les tests le remplacent, pour ne jamais contacter Google. */
    @Volatile internal var check: (String) -> Result = ::test

    /** Appel réseau : à lancer hors du fil principal. */
    fun test(key: String): Result {
        if (!looksValid(key)) return Result(false, "Cette clé est incomplète. Copie-la en entier avec l'icône de copie.")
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
