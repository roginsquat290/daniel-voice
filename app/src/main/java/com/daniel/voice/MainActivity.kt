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
 * Accueil : les fonctionnalités de Daniel, et elles seules (démarrage, visage, visionneuse, scan, QR,
 * santé du téléphone, mémoire, guide). Tous les réglages sont dans [SettingsActivity].
 */
class MainActivity : DanielScreen() {

    companion object {
        const val ACTION_LISTEN = "com.daniel.voice.LISTEN"
    }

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
        if (a == Intent.ACTION_ASSIST || a == ACTION_LISTEN) {
            if (hasMic()) {
                VoiceService.start(this, VoiceService.ACTION_LISTEN_NOW)
                if (a == Intent.ACTION_ASSIST) moveTaskToBack(true)
            } else requestMic()
        }
    }

    override fun onResume() {
        super.onResume()
        checkAfterUpdate(force = fixRequested)
        fixRequested = false
        // Réglages bons et Daniel arrêté alors qu'il tournait avant la mise à jour : on le relance
        if (Permissions.allGood(this) && prefs.wasRunning && !VoiceService.isRunning) VoiceService.start(this)
        // Mémoire sélective : oubli automatique des éléments non gardés (si activé)
        Thread { try { Shortcuts(this).pruneStale() } catch (_: Exception) {} }.start()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MIC && hasMic() && intent?.action == ACTION_LISTEN) {
            VoiceService.start(this, VoiceService.ACTION_LISTEN_NOW)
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
        head.addView(iconButton(R.drawable.ic_settings, "Paramètres", CYAN) { openSettings() }, LinearLayout.LayoutParams(dp(48), dp(48)))
        page.addView(head)
        para(getString(R.string.app_tagline))

        buildGuide()

        // ---- marche / arrêt (un seul bouton « Démarrer » à l'écran)
        val startBtn = button("", primary = true) {
            if (VoiceService.isRunning) {
                VoiceService.stop(this)
            } else {
                if (!hasMic()) {
                    requestMic(); return@button
                }
                VoiceService.start(this, VoiceService.ACTION_LISTEN_NOW)
            }
            page.postDelayed({ refreshAll() }, 600)
        }
        (startBtn.layoutParams as LinearLayout.LayoutParams).topMargin = dp(12)
        refreshers.add {
            startBtn.text = if (VoiceService.isRunning) "Arrêter Daniel" else "Démarrer Daniel"
            startBtn.icon(if (VoiceService.isRunning) R.drawable.ic_stop else R.drawable.ic_play)
            startBtn.visibility = if (!VoiceService.isRunning && guideShowsStart) View.GONE else View.VISIBLE
        }

        buildUpdateCard()

        // ---- fonctionnalités
        page.addView(TextView(this).apply {
            text = "Fonctionnalités"; textSize = 17f; setTypeface(typeface, Typeface.BOLD); setTextColor(Color.WHITE)
            setPadding(dp(4), dp(22), 0, dp(2))
        })
        val tiles = listOf(
            Tile(R.drawable.ic_mic, "Parler à Daniel", "Une demande à la voix") {
                if (hasMic()) VoiceService.start(this, VoiceService.ACTION_LISTEN_NOW) else requestMic()
            },
            Tile(R.drawable.ic_face, "Visage", "Daniel en plein écran") { startActivity(Intent(this, FaceActivity::class.java)) },
            Tile(R.drawable.ic_translate, "Visionneuse", "Traduire en direct") { ViewerActivity.open(this, "translate") },
            Tile(R.drawable.ic_pdf, "Scanner en PDF", "Tableau, page, document") { ViewerActivity.open(this, "pdf") },
            Tile(R.drawable.ic_qr, "QR codes", "Lire et ouvrir") { ViewerActivity.open(this, "qr") },
            Tile(R.drawable.ic_smartphone, "Santé du téléphone", "Analyse et optimisation") { openHealth() },
            Tile(R.drawable.ic_network, "Réseau", "Connexion, tests, données") { NetworkActivity.open(this) },
            Tile(R.drawable.ic_folder, "Mes fichiers", "Explorer et historique") { FileManagerActivity.open(this) },
            Tile(R.drawable.ic_memory, "Mémoire", "Tâches apprises") { startActivity(Intent(this, MemoryActivity::class.java)) },
            Tile(R.drawable.ic_guide, "Tout ce que Daniel sait faire", "Le guide et ses exemples") {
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
        page.addView(tileView(Tile(R.drawable.ic_settings, "Paramètres", "Autorisations, voix, IA, mémoire, mises à jour") { openSettings() }, wide = true), lpFull(dp(10)))
    }

    private class Tile(val icon: Int, val title: String, val subtitle: String, val onClick: () -> Unit)

    private fun tileView(t: Tile, wide: Boolean = false): View {
        val box = LinearLayout(this).apply {
            orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = if (wide) Gravity.CENTER_VERTICAL else Gravity.START
            setPadding(dp(14), dp(14), dp(14), dp(14))
            minimumHeight = if (wide) dp(64) else dp(118)
            background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x3322D3EE), round(NAVY, dp(18), STROKE), null
            )
            isClickable = true; isFocusable = true
            contentDescription = t.title
            setOnClickListener {
                try {
                    t.onClick()
                } catch (_: Exception) {
                    toast("Cette fonction n'est pas disponible pour le moment", true)
                }
            }
        }
        val badge = ImageView(this).apply {
            setImageResource(t.icon)
            imageTintList = android.content.res.ColorStateList.valueOf(CYAN)
            scaleType = ImageView.ScaleType.CENTER
            background = round(0x335B5BF7, dp(12))
        }
        box.addView(badge, LinearLayout.LayoutParams(dp(42), dp(42)))
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(if (wide) dp(14) else 0, if (wide) 0 else dp(10), 0, 0)
        }
        texts.addView(TextView(this).apply {
            text = t.title; textSize = 15f; setTypeface(typeface, Typeface.BOLD); setTextColor(Color.WHITE)
        })
        texts.addView(TextView(this).apply { text = t.subtitle; textSize = 12.5f; setTextColor(DIM); setPadding(0, dp(2), 0, 0) })
        box.addView(texts, if (wide) LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) else lpFull())
        if (wide) box.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_chevron_right)
            imageTintList = android.content.res.ColorStateList.valueOf(DIM)
        })
        return box
    }

    /** Tableau de bord de santé du téléphone (écran fourni par un autre module). */
    private fun openHealth() {
        try {
            startActivity(Intent().setClassName(this, "com.daniel.voice.HealthActivity"))
        } catch (_: Exception) {
            toast("La santé du téléphone n'est pas encore disponible dans cette version", true)
        }
    }

    // ---------------------------------------------------------------- mises à jour

    private var updateCard: LinearLayout? = null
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
    private fun buildGuide() {
        val c = card()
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
                skip.visibility = View.GONE
                head.text = if (missing.size == 1) "Un réglage à faire : ${m.title.lowercase()}"
                else "${missing.size} réglages à faire, d'abord : ${m.title.lowercase()}"
                why.text = m.why
                how.text = m.how
                head.icon(R.drawable.ic_warning, AMBER)
                main.text = m.button
                main.icon(when (m.id) { "mic" -> R.drawable.ic_mic; "acc" -> R.drawable.ic_accessibility; "notif" -> R.drawable.ic_notifications; else -> 0 })
                when (m.id) {
                    "mic" -> main.setOnClickListener { requestMic() }
                    "notif" -> main.setOnClickListener {
                        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_MIC)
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
                head.text = "Daniel est prêt et t'écoute"; head.icon(R.drawable.ic_check, CYAN)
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
            skip.setOnClickListener { skipped = skipped + next; refreshAll() }
            when (next) {
                "ai" -> if (!LocalAi.supported) {
                    head.text = "Ajouter Gemini, l'IA gratuite (conseillé)"; head.icon(R.drawable.ic_ai, CYAN)
                    why.text = "Pour que Daniel comprenne les demandes libres. L'IA intégrée ne fonctionne pas sur ce téléphone, Gemini la remplace."
                    how.text = "Clé gratuite, sans carte bancaire. Le guide t'explique où la prendre et où la mettre, en six étapes."
                    main.text = "Obtenir ma clé Gemini gratuite"; main.icon(R.drawable.ic_key)
                    main.setOnClickListener { openGeminiGuide() }
                } else {
                    extra.visibility = View.VISIBLE
                    extra.text = "Ou utiliser Gemini gratuit (guide de la clé)"; extra.icon(R.drawable.ic_key)
                    extra.setOnClickListener { openGeminiGuide() }
                    val rec = LocalAi.recommended(this)
                    head.text = "Installer l'IA intégrée (conseillé)"; head.icon(R.drawable.ic_ai, CYAN)
                    why.text = "Pour que Daniel comprenne les demandes libres, sans internet ni compte, et garde le sensible sur le téléphone."
                    how.text = "Recommandée pour ton téléphone : ${rec.name}. ${rec.description} Utilise de préférence le Wi-Fi."
                    main.icon(R.drawable.ic_download)
                    main.text = "Installer (${if (rec.sizeMb >= 1000) "%.1f Go".format(rec.sizeMb / 1000.0) else "${rec.sizeMb} Mo"})"
                    main.setOnClickListener { LocalAi.download(this, rec); refreshAll() }
                }
                "battery" -> {
                    head.text = "Éviter que Daniel soit coupé (conseillé)"; head.icon(R.drawable.ic_battery, CYAN)
                    why.text = "Sinon, l'économie de batterie peut arrêter Daniel au bout d'un moment."
                    how.text = "Touche le bouton puis « Autoriser »."
                    main.text = "Autoriser"; main.icon(R.drawable.ic_battery)
                    main.setOnClickListener {
                        @Suppress("BatteryLife")
                        open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
                    }
                }
                "start" -> {
                    head.text = "Tout est réglé"; head.icon(R.drawable.ic_check, CYAN)
                    why.text = "Démarre Daniel, puis dis par exemple « Daniel, ouvre YouTube »."
                    how.text = "Tu peux aussi toucher la bulle flottante pour parler."
                    main.text = "Démarrer Daniel"; main.icon(R.drawable.ic_play)
                    main.setOnClickListener {
                        // Démarre et écoute tout de suite : pas besoin de toucher la bulle ensuite
                        VoiceService.start(this, VoiceService.ACTION_LISTEN_NOW)
                        page.postDelayed({ refreshAll() }, 700)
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
