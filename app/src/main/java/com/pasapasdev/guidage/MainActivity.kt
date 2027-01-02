package com.pasapasdev.guidage

import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** L'accueil : « Pas à pas » d'abord, avec « Réponses » ; puis « Tours de main » et « Réflexes ». Rien d'autre. */
class MainActivity : AppScreen() {

    companion object {
        /** Connus d'avance : ils marchent sans IA. */
        val EXAMPLES get() = listOf(tr("Envoyer une photo sur WhatsApp"), tr("Faire une capture d'écran"), tr("Chercher une recette sur internet"))
        private const val LATER_MS = 3 * 3_600_000L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen()
        header()
        old()
        setup()
        steps()
        knacks()
        reflexes()
        // En dernier, et discret : il ne sert pas à la personne elle-même
        row(R.drawable.ic_people, tr("Aider un proche à distance"), "accueil:aider", page) { open(HelpActivity.intent(this)) }.apply { (layoutParams as LinearLayout.LayoutParams).topMargin = dp(16) }
        buildUpdateCard()
        if (savedInstanceState == null) {
            prefs.forgetLentKey()
            val fresh = prefs.lastVersionCode == 0
            prefs.lastVersionCode = BuildConfig.VERSION_CODE
            if (fresh && !prefs.welcomed) open(WelcomeActivity.first(this))
        }
    }

    /** L'essentiel la première fois ; le reste quelques heures plus tard, un peu à la fois. */
    override fun tour(): Tour {
        fun known(t: Tour) = prefs.seen(t.key) && System.currentTimeMillis() - prefs.seenAt(t.key) > LATER_MS
        return if (!known(Tour.HOME)) Tour.HOME else if (!known(Tour.MORE)) Tour.MORE else Tour.SEARCH
    }

    private fun header() {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(4), 0, dp(4)) }
        row.addView(ImageView(this).apply { setImageResource(R.drawable.ic_emblem) }, LinearLayout.LayoutParams(dp(52), dp(52)))
        row.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPaddingRelative(dp(12), 0, dp(8), 0)
            addView(TextView(this@MainActivity).apply { text = getString(R.string.app_name); textSize = 26f; setTypeface(typeface, Typeface.BOLD); setTextColor(INK) })
            addView(TextView(this@MainActivity).apply { text = tr("Ton téléphone, du bout du doigt"); textSize = 14f; setTextColor(SOFT) })
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(helpButton { Tour.WHOLE }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(8) })
        row.addView(iconButton(R.drawable.ic_settings, tr("Paramètres")) { open(Intent(this, SettingsActivity::class.java)) }.apply { tag = "accueil:parametres" }, LinearLayout.LayoutParams(dp(48), dp(48)))
        page.addView(row)
        head = row
    }

    /** Le seul réglage indispensable, tant qu'il manque. */
    private fun setup() {
        val c = card().apply { tag = "accueil:reglage"; background = round(CARD, dp(20), CORAL) }
        page.addView(c)
        container = c
        val t = title("").apply { setPadding(0, 0, 0, dp(4)) }
        val why = para("", 15f)
        val b = button("", primary = true) { openAccessibility() }.icon(R.drawable.ic_accessibility)
        b.big(); b.tag = "accueil:activer"
        container = page
        refreshers.add {
            val state = Permissions.accessibilityState(this)
            c.visibility = if (state == Permissions.AccState.RUNNING) View.GONE else View.VISIBLE
            val stuck = state == Permissions.AccState.ON_BUT_STOPPED
            t.text = if (stuck) tr("Android a mis Guidâge en pause") else tr("Un seul réglage pour commencer")
            why.text = if (stuck) tr("Cela arrive après une mise à jour. Touche le bouton : je te montre comment le relancer.")
                else tr("Pour entourer le bouton à toucher, Guidâge doit voir ton écran. Touche le bouton : je t'accompagne.")
            b.text = if (stuck) tr("Relancer Guidâge") else tr("Faire ce réglage")
        }
    }

    /** L'application d'avant, restée à côté de celle-ci ([OldApp]) : proposer de l'enlever. */
    private fun old() {
        var pkg: String? = null
        val c = card().apply { tag = "accueil:ancienne"; visibility = View.GONE; background = round(CARD, dp(20), CORAL) }
        page.addView(c)
        container = c
        title(tr("Enlève l'ancienne application")).setPadding(0, 0, 0, dp(4))
        para(tr("Guidâge remplace « {0} », qui est encore sur ton téléphone. Enlève-la : elle garde son accès à ton écran, et ne sera plus mise à jour.", OldApp.NAME), 15f)
        button(tr("Enlever « {0} »", OldApp.NAME), primary = true) {
            open(Permissions.appInfoIntent(this, pkg ?: return@button)); Say.tell(this, tr("Touche « {0} », puis « {1} ».", sys("Désinstaller"), "OK"))
        }.icon(R.drawable.ic_delete).apply { big(); tag = "accueil:enlever" }
        container = page
        refreshers.add {
            Thread({
                val found = OldApp.find(applicationContext)
                ui.post { if (!isDestroyed) { pkg = found; c.visibility = if (found == null) View.GONE else View.VISIBLE } }
            }, "guidage-ancienne").start()
        }
    }

    /** Une fonction : son dessin, son nom, ce qu'elle fait. */
    private fun feature(ill: Int, height: Int, name: String, what: String, tag: String, big: Boolean = false, body: () -> Unit) {
        val c = card().apply { this.tag = tag }
        page.addView(c)
        val words = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@MainActivity).apply {
                text = name; textSize = if (big) 24f else 20f; setTypeface(typeface, Typeface.BOLD); setTextColor(INK)
                if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
            })
            addView(TextView(this@MainActivity).apply { text = what; textSize = 15f; setTextColor(SOFT); setLineSpacing(0f, 1.1f); setPadding(0, dp(4), 0, dp(6)) })
        }
        c.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(words, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(10) })
            addView(illustration(ill, height))
        })
        container = c
        try { body() } finally { container = page }
    }

    private fun steps() = feature(R.drawable.ill_pas_a_pas, 104, Features.STEPS, tr("Dis-moi ce que tu veux faire. J'entoure le bouton à toucher, geste après geste."), "accueil:pas", big = true) {
        sendRow(tr("Comment…"), tr("Me montrer comment faire"), "pas", mic = tr("Poser ma question à la voix")) {
            // « Rappelle-moi mes gouttes à 8 h » : c'est un réflexe, à relire. Jamais depuis un lien : la personne l'écrit ici elle-même
            if (Automations.sure(this, it)) open(ReflexActivity.said(this, it)) else askHow(it)
            false
        }
        EXAMPLES.forEachIndexed { i, e -> row(R.drawable.ic_hand, e, "pas:exemple$i") { askHow(e) } }
        button(tr("{0} aux questions fréquentes", Features.ANSWERS)) { open(AnswerActivity.intent(this)) }.icon(R.drawable.ic_help).tag = "accueil:reponses"
    }

    private fun knacks() = feature(R.drawable.ill_tours_de_main, 76, Features.KNACKS, tr("Montre-moi une tâche une fois. Je la refais quand tu veux."), "accueil:tours") {
        button(tr("Montrer une tâche")) {
            // La première fois, la page explique d'abord comment faire
            if (!prefs.seen(Tour.KNACKS.key)) open(KnacksActivity.intent(this)) else if (!Gestures.watch(this)) askForScreen(tr("Pour retenir tes gestes"))
        }.icon(R.drawable.ic_eye).tag = "accueil:montrer"
        list("accueil:mes_tours", tr("Mes tours de main"), { Knacks(this).all().size }) { open(KnacksActivity.intent(this)) }
    }

    private fun reflexes() = feature(R.drawable.ill_reflexes, 76, Features.REFLEXES, tr("Quand il se passe ceci, je fais cela, sans que tu y penses."), "accueil:reflexes") {
        sendRow(tr("Quand…, alors…"), tr("Créer ce réflexe"), "reflexe") { open(ReflexActivity.said(this, it)); true }
        list("accueil:mes_reflexes", tr("Mes réflexes"), { Automations.all(this).size }, none = tr("Des idées de réflexes")) { open(AutomationsActivity.intent(this)) }
    }

    /** [none] : le nom du bouton tant que la liste est vide. */
    private fun list(tag: String, name: String, count: () -> Int, none: String = name, onClick: () -> Unit) {
        val b = button(name) { onClick() }.icon(R.drawable.ic_list)
        b.tag = tag
        refreshers.add { b.text = count().let { if (it == 0) none else "$name ($it)" } }
    }

    // ---------------------------------------------------------------- mises à jour

    private var updateCard: LinearLayout? = null
    /** La carte de mise à jour remonte juste après, quand une mise à jour attend. */
    private var head: View? = null
    private var updateText: TextView? = null
    private var updateBtn: Button? = null
    private var notesBtn: Button? = null
    private var pendingRelease: Updater.Release? = null
    /** Dernière erreur d'installation, affichée sur la carte jusqu'au prochain essai. */
    private var installError: String? = null

    private fun buildUpdateCard() {
        val c = card().apply { visibility = View.GONE }
        page.addView(c)
        val t = TextView(this).apply { textSize = 14f; setTextColor(SOFT); setPadding(0, 0, 0, dp(4)) }
        if (!Edition.SELF_UPDATE) {
            // Édition play : les mises à jour viennent du Play Store
            t.text = tr("Guidâge {0}. Les mises à jour arrivent par le Play Store.", Updater.currentVersion(this))
            c.addView(t)
            c.addView(newButton(tr("Voir Guidâge dans le Play Store")).apply {
                icon(R.drawable.ic_download)
                tag = "accueil_play_store"
                setOnClickListener {
                    if (!Permissions.openFirst(this@MainActivity, Updater.storeIntents(this@MainActivity))) toast(tr("Le Play Store ne s'ouvre pas sur ce téléphone."), true)
                }
            }, lpFull(dp(6)))
            c.visibility = View.VISIBLE
            return
        }
        val b = newButton("")
        val notes = newButton(tr("Toutes les notes de version")).apply {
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
                t.text = tr("Préparation de la mise à jour… Cela peut prendre quelques secondes.")
                b.text = tr("Patiente…"); b.icon(0)
                styleButton(b, false)
                b.setOnClickListener(null)
            }
            state == 100 -> {
                t.text = installError?.let { tr("Mise à jour téléchargée.\n{0}", it) } ?: tr("Mise à jour téléchargée.")
                b.text = if (installError != null) tr("Réessayer l'installation") else tr("Installer la mise à jour")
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
                t.text = tr("Téléchargement de la mise à jour… {0} %", state)
                b.text = tr("Patiente…"); b.icon(0)
                b.setOnClickListener(null)
            }
            r != null -> {
                // Les notes sont écrites en français : ailleurs, elles ne diraient rien
                t.text = tr("Nouvelle version {0} disponible", r.version) + (if (r.notes.isNotBlank() && Lang.french) " :\n${r.notes}" else ".")
                notesBtn?.visibility = View.VISIBLE
                b.text = tr("Mettre à jour ({0} Mo)", r.sizeMb); b.icon(R.drawable.ic_download)
                styleButton(b, true)
                b.setOnClickListener {
                    Updater.download(this, r)
                    refreshAll()
                }
            }
            else -> {
                // Toujours visible : la version et la recherche de mise à jour, au même endroit
                t.text = "Guidâge ${Updater.currentVersion(this)}" + if (checking) " · " + tr("recherche d'une mise à jour…") else ""
                b.text = tr("Rechercher une mise à jour"); b.icon(R.drawable.ic_refresh)
                styleButton(b, false)
                b.setOnClickListener { checkUpdate(manual = true) }
            }
        }
    }

    /** Carte en haut si une mise à jour attend, sinon tout en bas (la version reste consultable). */
    private fun placeUpdateCard(c: View, important: Boolean) {
        val slot = head ?: return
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
                    if (manual && r == null) toast(tr("Guidâge est à jour."), true)
                    refreshUpdateCard()
                }.onFailure { e ->
                    if (manual) toast(tr("Impossible de vérifier : {0}", e.message), true)
                }
            }
        }.start()
    }
}
