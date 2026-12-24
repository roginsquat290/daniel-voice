package com.daniel.voice

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Accueil : les fonctionnalités de Daniel, et elles seules (démarrage, caméra, visionneuse, scan, QR,
 * santé du téléphone, mémoire, guide). Tous les réglages sont dans [SettingsActivity].
 */
class MainActivity : DanielScreen() {

    companion object {
        const val ACTION_LISTEN = "com.daniel.voice.LISTEN"
    }

    override val tour get() = Tours.HOME

    private var fixRequested = false
    private var guideShowsStart = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen()
        buildUi()
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** Appui long sur le bouton d'accueil (assistant) ou tuile : on écoute tout de suite. */
    private fun handleIntent(i: Intent?) {
        val a = i?.action ?: return
        if (a == Permissions.ACTION_FIX) fixRequested = true
        if (a == Intent.ACTION_ASSIST || a == ACTION_LISTEN) withMic {
            VoiceService.start(this, VoiceService.ACTION_LISTEN_NOW)
            if (a == Intent.ACTION_ASSIST) moveTaskToBack(true)
        }
    }

    /** Ce qu'on voulait faire quand le micro a été demandé : fait dès qu'il est accordé. */
    private var afterMic: (() -> Unit)? = null

    private fun withMic(then: () -> Unit) {
        if (hasMic()) then() else { afterMic = then; requestMic() }
    }

    override fun onResume() {
        super.onResume()
        checkAfterUpdate(force = fixRequested)
        fixRequested = false
        // Réglages bons et Daniel arrêté alors qu'il tournait avant la mise à jour : on le relance
        if (Permissions.allGood(this) && prefs.wasRunning && !VoiceService.isRunning) VoiceService.start(this)
        // Mémoire sélective : oubli automatique des éléments non gardés (si activé)
        Thread { try { Shortcuts(this).pruneStale(); RouteBook(this).pruneStale() } catch (_: Exception) {} }.start()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MIC) {
            val then = afterMic
            afterMic = null
            if (hasMic()) then?.invoke()
        }
    }

    // ---------------------------------------------------------------- écran

    private fun openSettings() = startActivity(Intent(this, SettingsActivity::class.java))
    private fun openGeminiGuide() =
        startActivity(Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_GEMINI_GUIDE, true))

    private fun buildUi() {
        // ---- en-tête : emblème, nom, accès aux paramètres
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(ImageView(this).apply { setImageResource(R.drawable.ic_daniel_emblem) }, LinearLayout.LayoutParams(dp(50), dp(52)))
        head.addView(TextView(this).apply {
            text = "Daniel"; textSize = 30f; setTypeface(typeface, Typeface.BOLD); setTextColor(Color.WHITE)
            setPadding(dp(12), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(helpButton(), LinearLayout.LayoutParams(dp(48), dp(48)))
        head.addView(iconButton(R.drawable.ic_settings, "Paramètres", CYAN) { openSettings() }, LinearLayout.LayoutParams(dp(48), dp(48)))
        page.addView(head)
        para(getString(R.string.app_tagline))

        val guide = buildGuide()

        // ---- marche / arrêt. Un seul bouton bleu à la fois : celui de la carte du dessus, l'étape à faire
        val startBtn = button("") {
            if (VoiceService.isRunning) {
                VoiceService.stop(this)
                page.postDelayed({ refreshAll() }, 600)
            } else startDaniel()
        }
        (startBtn.layoutParams as LinearLayout.LayoutParams).topMargin = dp(12)
        startBtn.tag = "accueil_demarrer"
        refreshers.add {
            startBtn.text = if (VoiceService.isRunning) "Arrêter Daniel" else "Démarrer Daniel"
            startBtn.icon(if (VoiceService.isRunning) R.drawable.ic_stop else R.drawable.ic_play)
            startBtn.visibility = if (VoiceService.isRunning || !guideShowsStart && Permissions.allGood(this)) View.VISIBLE else View.GONE
        }

        // ---- écrire et essayer : en premier tant que les réglages ne sont pas faits, puisque ça marche sans eux
        val tries = buildTypeBox()
        updateSlot = tries
        refreshers.add {
            val first = !Permissions.allGood(this)
            val before = page.indexOfChild(tries) < page.indexOfChild(guide)
            if (first != before) {
                page.removeView(tries)
                page.addView(tries, page.indexOfChild(if (first) guide else startBtn) + if (first) 0 else 1)
            }
        }

        // ---- fonctionnalités : une tuile par besoin, dite avec des mots de tous les jours
        page.addView(TextView(this).apply {
            text = "Que veux-tu faire ?"; textSize = 18f; setTypeface(typeface, Typeface.BOLD); setTextColor(Color.WHITE)
            setPadding(dp(4), dp(22), 0, dp(2))
        })
        val tiles = listOf(
            Tile(R.drawable.ic_mic, "Parler à Daniel", "Demande-lui ce que tu veux, à voix haute", "accueil_parler") {
                withMic { VoiceService.start(this, VoiceService.ACTION_LISTEN_NOW) }
            },
            Tile(R.drawable.ic_eye, "Voir et lire", "La caméra décrit, lit ou traduit pour toi", "accueil_voir") { EyesActivity.open(this) },
            Tile(
                if (Edition.AUTONOMOUS_AI) R.drawable.ic_history else R.drawable.ic_bolt, TasksHubActivity.TITLE,
                if (Edition.AUTONOMOUS_AI) "Daniel le fait à ta place, ou te montre comment" else TasksHubActivity.PLAY_SUBTITLE, "accueil_taches"
            ) {
                TasksHubActivity.open(this)
            },
            Tile(R.drawable.ic_pdf, "Scanner en PDF", "Une feuille devient un PDF. Lit aussi les QR codes", "accueil_scanner") { ViewerActivity.open(this, "pdf") },
            Tile(R.drawable.ic_smartphone, "Entretien", "Téléphone en forme, dépannage, arnaques", "accueil_entretien") { MaintenanceActivity.open(this) },
            Tile(R.drawable.ic_guide, "Guide", "Tout ce que Daniel sait faire, avec des exemples", "accueil_guide") {
                startActivity(Intent(this, GuideActivity::class.java))
            },
        )
        tiles.chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEachIndexed { i, t ->
                row.addView(tileView(t), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                    if (i == 1) marginStart = dp(10)
                })
            }
            if (pair.size == 1) row.addView(View(this), LinearLayout.LayoutParams(0, 0, 1f).apply { marginStart = dp(10) })
            page.addView(row, lpFull(dp(10)))
        }
        // Paramètres : tuile pleine largeur, bien visible
        page.addView(tileView(Tile(R.drawable.ic_settings, "Paramètres", "Autorisations, voix, mémoire, aide", "accueil_parametres") { openSettings() }, wide = true), lpFull(dp(10)))

        // Version et mises à jour : en bas ; remontée sous « Écrire à Daniel » quand une mise à jour attend
        buildUpdateCard()
    }

    // ---------------------------------------------------------------- écrire à Daniel

    /**
     * Écrire à Daniel, et trois exemples à toucher : tout marche sans aucun réglage, on voit tout de suite à quoi sert Daniel.
     * Tags : « accueil_essais », « accueil_ecrire », « accueil_ecrire:champ », « accueil_ecrire:envoyer ».
     */
    private fun buildTypeBox(): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; tag = "accueil_essais" }
        page.addView(box, lpFull())
        val label = TextView(this).apply { textSize = 15f; setTextColor(LILAC); setPadding(dp(4), dp(16), 0, 0) }.icon(R.drawable.ic_edit, CYAN)
        refreshers.add {
            label.text = if (Permissions.allGood(this)) "Écris ta demande, ou touche un exemple" else "Essaie tout de suite, sans rien régler : écris, ou touche un exemple"
        }
        box.addView(label)
        sendRow("Ex. : mets un réveil à 7 heures", "Envoyer à Daniel", "accueil_ecrire", parent = box)
        fun example(icon: Int, t: String, tag: String, onClick: () -> Unit) = box.addView(TextView(this).apply {
            text = t; textSize = 15f; setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL
            minHeight = dp(48)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x3322D3EE), round(NAVY, dp(14), STROKE), null
            )
            icon(icon, CYAN)
            isClickable = true; isFocusable = true
            this.tag = tag
            setOnClickListener { onClick() }
        }, lpFull(dp(6)))
        example(R.drawable.ic_shield, "Ce message est-il une arnaque ?", "accueil_arnaque") { ScamActivity.open(this) }
        example(R.drawable.ic_network, "Pourquoi internet est lent ?", "accueil_internet") { NetworkActivity.open(this, "test") }
        example(R.drawable.ic_search, "Cherche une recette de crêpes sur YouTube", "accueil_exemple") { sendToDaniel("cherche une recette de crêpes sur YouTube") }
        return box
    }

    /** Démarre en attente du mot « Daniel » : il n'écoute la demande qu'après l'avoir entendu. */
    private fun startDaniel() = withMic {
        VoiceService.start(this, VoiceService.ACTION_START)
        page.postDelayed({ refreshAll() }, 700)
    }

    // ---------------------------------------------------------------- mises à jour

    private var updateCard: LinearLayout? = null
    /** Vue après laquelle la carte de mise à jour remonte quand une mise à jour attend. */
    private var updateSlot: View? = null
    private var updateText: TextView? = null
    private var updateBtn: Button? = null
    private var notesBtn: Button? = null
    private var pendingRelease: Updater.Release? = null
    /** Dernière erreur d'installation, affichée sur la carte jusqu'au prochain essai. */
    private var installError: String? = null

    private fun buildUpdateCard() {
        val c = card().apply { visibility = View.GONE }
        page.addView(c)
        val t = TextView(this).apply { textSize = 14f; setTextColor(LILAC); setPadding(0, 0, 0, dp(4)) }
        if (!Edition.SELF_UPDATE) {
            // Édition play : c'est le Play Store qui met Daniel à jour
            t.text = "Daniel ${Updater.currentVersion(this)}. Les mises à jour arrivent par le Play Store."
            c.addView(t)
            c.addView(newButton("Voir Daniel dans le Play Store").apply {
                icon(R.drawable.ic_download)
                tag = "accueil_play_store"
                setOnClickListener {
                    if (!Permissions.openFirst(this@MainActivity, Updater.storeIntents(this@MainActivity))) toast("Le Play Store ne s'ouvre pas sur ce téléphone.", true)
                }
            }, lpFull(dp(6)))
            c.visibility = View.VISIBLE
            return
        }
        val b = newButton("")
        val notes = newButton("Toutes les notes de version").apply {
            icon(R.drawable.ic_notes)
            visibility = View.GONE
            setOnClickListener { open(Intent(Intent.ACTION_VIEW, Uri.parse(Updater.CHANGELOG_URL))) }
        }
        c.addView(t); c.addView(b, lpFull(dp(6))); c.addView(notes, lpFull(dp(6)))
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
        c.visibility = View.VISIBLE
        placeUpdateCard(c, important = Updater.installing || (state != null && state >= 0) || r != null)
        when {
            Updater.installing -> {
                t.text = "Préparation de la mise à jour… Cela peut prendre quelques secondes."
                b.text = "Patiente…"; b.icon(0)
                styleButton(b, false)
                b.setOnClickListener(null)
            }
            state == 100 -> {
                t.text = installError?.let { "Mise à jour téléchargée.\n$it" } ?: "Mise à jour téléchargée."
                b.text = if (installError != null) "Réessayer l'installation" else "Installer la mise à jour"
                b.icon(R.drawable.ic_check)
                styleButton(b, true)
                b.setOnClickListener {
                    installError = null
                    val started = Updater.install(this) { error ->
                        installError = error
                        if (error != null) toast(error, true)
                        if (!isFinishing && !isDestroyed) refreshUpdateCard()
                    }
                    if (started) refreshUpdateCard()
                }
            }
            state != null && state >= 0 -> {
                t.text = "Téléchargement de la mise à jour… $state %"
                b.text = "Patiente…"; b.icon(0)
                b.setOnClickListener(null)
            }
            r != null -> {
                t.text = "Nouvelle version ${r.version} disponible" +
                    (if (r.notes.isNotBlank()) " :\n${r.notes}" else ".")
                notesBtn?.visibility = View.VISIBLE
                b.text = "Mettre à jour (${r.sizeMb} Mo)"; b.icon(R.drawable.ic_download)
                styleButton(b, true)
                b.setOnClickListener {
                    Updater.download(this, r)
                    refreshAll()
                }
            }
            else -> {
                // Toujours visible : la version et la recherche de mise à jour, au même endroit
                t.text = "Daniel ${Updater.currentVersion(this)}" + if (checking) " · recherche d'une mise à jour…" else ""
                b.text = "Rechercher une mise à jour"; b.icon(R.drawable.ic_refresh)
                styleButton(b, false)
                b.setOnClickListener { checkUpdate(manual = true) }
            }
        }
    }

    /** Carte en haut si une mise à jour attend, sinon tout en bas (la version reste consultable). */
    private fun placeUpdateCard(c: View, important: Boolean) {
        val slot = updateSlot ?: return
        val target = if (important) page.indexOfChild(slot) + 1 else page.childCount - 1
        val now = page.indexOfChild(c)
        if (now < 0 || now == target) return
        page.removeView(c)
        page.addView(c, if (important) page.indexOfChild(slot) + 1 else page.childCount)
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
                    if (manual && r == null) toast("Daniel est à jour.", true)
                    refreshUpdateCard()
                }.onFailure { e ->
                    if (manual) toast("Impossible de vérifier : ${e.message}", true)
                }
            }
        }.start()
    }

    // ---------------------------------------------------------------- assistant de démarrage

    /**
     * Carte unique en haut de l'écran : UNE chose à faire à la fois, expliquée, avec un gros bouton
     * qui ouvre directement le bon réglage. Les autorisations indispensables sont revérifiées à chaque ouverture
     * (et donc après chaque mise à jour).
     */
    private fun buildGuide(): View {
        val c = card().apply { tag = "accueil_etape" }
        page.addView(c)
        val head = TextView(this).apply { textSize = 18f; setTypeface(typeface, Typeface.BOLD); setTextColor(Color.WHITE) }
        val why = TextView(this).apply { textSize = 15f; setTextColor(LILAC); setPadding(0, dp(6), 0, dp(4)) }
        val how = TextView(this).apply { textSize = 13.5f; setTextColor(DIM); setPadding(0, dp(4), 0, dp(6)) }
        val main = newButton("", primary = true).apply { textSize = 16f }
        val extra = newButton("Infos sur l'appli (paramètre restreint)")
        val skip = newButton("Plus tard")
        c.addView(head); c.addView(why); c.addView(how)
        c.addView(main, lpFull(dp(6))); c.addView(extra, lpFull(dp(6))); c.addView(skip, lpFull(dp(6)))
        var skipped = setOf<String>()

        val refresh = refresh@{
            extra.visibility = View.GONE
            guideShowsStart = false
            val missing = Permissions.missingRequired(this)
            if (missing.isNotEmpty()) {
                // ---- autorisations indispensables
                val m = missing.first()
                c.visibility = View.VISIBLE
                val name = m.title.replaceFirstChar { it.lowercase() }
                head.text = if (prefs.onboardingDone) "Un réglage à refaire : $name" else step(if (m.id == "acc") 2 else 1, name)
                why.text = m.why
                // Le contrôle de l'écran peut attendre : Daniel démarre sans, avec moins de possibilités
                skip.visibility = if (m.id == "acc" && !VoiceService.isRunning) View.VISIBLE else View.GONE
                skip.text = "Plus tard, démarrer Daniel sans"
                skip.setOnClickListener { startDaniel() }
                how.text = m.how
                val icon = when (m.id) { "mic" -> R.drawable.ic_mic; "acc" -> R.drawable.ic_accessibility; else -> R.drawable.ic_notifications }
                if (prefs.onboardingDone) head.icon(R.drawable.ic_warning, AMBER) else head.icon(icon, CYAN)
                main.text = m.button
                main.icon(icon)
                when (m.id) {
                    "mic" -> main.setOnClickListener { requestMic() }
                    "notif" -> main.setOnClickListener {
                        if (Build.VERSION.SDK_INT >= 33) Permissions.ask(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_MIC)
                    }
                    "acc" -> {
                        main.setOnClickListener { openAccessibility() }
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
            val aiOk = LocalAi.installed(this) != null || prefs.pendingDownloadId >= 0 ||
                prefs.geminiReady || prefs.paidReady
            val next = when {
                !aiOk && "ai" !in skipped && !prefs.onboardingDone -> "ai"
                !ignoringBattery() && "battery" !in skipped && !prefs.onboardingDone -> "battery"
                !VoiceService.isRunning -> "start"
                else -> null
            }
            if (next == null) {
                prefs.onboardingDone = true
                c.visibility = View.VISIBLE
                head.text = "Daniel est prêt"; head.icon(R.drawable.ic_check, CYAN)
                why.text = "Dis « Daniel », puis ta demande. Ou touche la bulle flottante."
                how.text = "Exemples : « Daniel, ouvre YouTube », « Daniel, fais défiler », « Daniel, appelle Marie »."
                main.text = "Parler maintenant"; main.icon(R.drawable.ic_mic)
                main.setOnClickListener { VoiceService.start(this, VoiceService.ACTION_LISTEN_NOW) }
                skip.visibility = View.GONE
                return@refresh
            }
            c.visibility = View.VISIBLE
            guideShowsStart = next == "start"
            skip.visibility = if (next == "start") View.GONE else View.VISIBLE
            skip.text = "Plus tard"
            skip.setOnClickListener { skipped = skipped + next; refreshAll() }
            val aiUse = if (Edition.AUTONOMOUS_AI) "comprenne les demandes libres" else "réponde à tes questions et te montre où toucher"
            when (next) {
                "ai" -> if (!LocalAi.supported) {
                    head.text = step(3, "ajouter Gemini, l'IA gratuite (conseillé)"); head.icon(R.drawable.ic_ai, CYAN)
                    why.text = "Pour que Daniel $aiUse. Ton téléphone ne peut pas faire tourner sa propre IA, Gemini la remplace."
                    how.text = "Clé gratuite, sans carte bancaire, à partir de 18 ans. Le guide t'explique où la prendre et où la mettre, en six étapes."
                    main.text = "Obtenir ma clé Gemini gratuite"; main.icon(R.drawable.ic_key)
                    main.setOnClickListener { openGeminiGuide() }
                } else {
                    extra.visibility = View.VISIBLE
                    extra.text = "Ou utiliser Gemini gratuit (guide de la clé)"; extra.icon(R.drawable.ic_key)
                    extra.setOnClickListener { openGeminiGuide() }
                    val rec = LocalAi.recommended(this)
                    head.text = step(3, "installer l'IA (conseillé)"); head.icon(R.drawable.ic_ai, CYAN)
                    why.text = "Pour que Daniel $aiUse, sans internet ni compte, et garde le sensible sur le téléphone."
                    how.text = "Recommandée pour ton téléphone : ${rec.name}. ${rec.description} Utilise de préférence le Wi-Fi."
                    main.icon(R.drawable.ic_download)
                    main.text = "Installer (${if (rec.sizeMb >= 1000) "%.1f Go".format(rec.sizeMb / 1000.0) else "${rec.sizeMb} Mo"})"
                    main.setOnClickListener { LocalAi.download(this, rec); refreshAll() }
                }
                "battery" -> {
                    head.text = step(4, "éviter que Daniel soit coupé (conseillé)"); head.icon(R.drawable.ic_battery, CYAN)
                    why.text = "Sinon, l'économie de batterie peut arrêter Daniel au bout d'un moment."
                    how.text = Permissions.BATTERY_HOW
                    main.text = if (Edition.ASK_BATTERY) "Autoriser" else "Ouvrir la liste"; main.icon(R.drawable.ic_battery)
                    main.setOnClickListener { open(Permissions.batteryIntent(this)) }
                }
                "start" -> {
                    head.text = if (prefs.onboardingDone) "Daniel est arrêté" else step(5, "démarrer Daniel"); head.icon(R.drawable.ic_check, CYAN)
                    why.text = "Touche le bouton, puis dis par exemple « Daniel, ouvre YouTube »."
                    how.text = "Tu peux aussi toucher la bulle flottante pour parler."
                    main.text = "Démarrer Daniel"; main.icon(R.drawable.ic_play)
                    main.setOnClickListener { startDaniel() }
                }
            }
        }
        refreshers.add(refresh)
        return c
    }

    private fun step(n: Int, what: String) = "Étape $n sur 5 : $what"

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
                        missing.joinToString("\n") { "- " + it.title } +
                        "\n\nTouche « Régler maintenant » : je te guide pas à pas."
                )
                .setPositiveButton("Régler maintenant") { _, _ ->
                    val m = missing.first()
                    when (m.id) {
                        "acc" -> openAccessibility()
                        "mic" -> requestMic()
                        else -> refreshAll()
                    }
                }
                .setNegativeButton("Plus tard", null)
                .show()
        } else if (updated && missing.isEmpty()) {
            toast("Daniel est à jour. Tous les réglages sont bons.", true)
        }
    }
}
