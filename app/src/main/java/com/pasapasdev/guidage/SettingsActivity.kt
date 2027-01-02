package com.pasapasdev.guidage

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.widget.LinearLayout

/** Les paramètres, sur une seule page : l'écran, la langue, les lettres et la voix, l'IA gratuite, l'aide d'un proche, la vie privée, la version. */
class SettingsActivity : AppScreen() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen()
        topBar(tr("Paramètres"), help = true)
        screen(); comfort(); ai(); relative(); privacy(); about()
    }

    override fun tour() = Tour.SETTINGS

    /** Une ligne qui dit où en est un réglage. */
    private fun state(tag: String, text: () -> Pair<String, Boolean>) {
        val v = para("", 15f).apply { this.tag = tag }
        refreshers.add { text().let { (t, ok) -> v.text = t; v.setTextColor(if (ok) GREEN else RUST); v.icon(if (ok) R.drawable.ic_check else R.drawable.ic_warning, if (ok) GREEN else RUST) } }
    }

    private fun screen() = section(tr("Contrôle de l'écran"), R.drawable.ic_accessibility) {
        state("param:ecran") {
            when (Permissions.accessibilityState(this)) {
                Permissions.AccState.RUNNING -> tr("Activé") to true
                Permissions.AccState.ON_BUT_STOPPED -> tr("Mis en pause par Android : désactive Guidâge, puis réactive-le") to false
                Permissions.AccState.OFF -> tr("Désactivé : rien ne peut être montré à l'écran") to false
            }
        }
        onlyIf({ !ControlService.isRunning }) { button(tr("Faire ce réglage"), primary = true) { openAccessibility() }.icon(R.drawable.ic_accessibility).tag = "param:ouvrir_ecran" }
        collapsible(tr("Guidâge s'arrête tout seul ?")) {
            para(tr("Certains téléphones arrêtent les applis pour économiser la batterie. Tes réflexes ne se déclenchent alors plus."), 15f)
            onlyIf({ !ignoringBattery() }) { para(Permissions.BATTERY_HOW, 14f); button(tr("Ne pas mettre en veille")) { open(Permissions.batteryIntent(this)) } }
            button(tr("Réglages du fabricant")) { open(Permissions.keepAliveIntent(this)) }
        }
    }

    private fun ai() = section(tr("IA gratuite : Gemini"), R.drawable.ic_ai) {
        state("param:ia") {
            when {
                !prefs.aiReady -> tr("Pas encore ajoutée. Les chemins et les réponses les plus courants marchent sans elle") to false
                !prefs.aiEnabled -> tr("En pause") to false
                prefs.geminiReady && IncludedAi.available -> tr("Prête, avec ta clé") to true
                else -> tr("Prête") to true
            }
        }
        para(tr("Elle trouve les chemins que Guidâge ne connaît pas par cœur, et répond à tes questions.") + " " + IncludedAi.needs, 15f)
        val add = button("", primary = true) { open(AiSetupActivity.intent(this)) }.apply { tag = "param:ajouter_ia" }
        refreshers.add {
            add.text = when { prefs.geminiReady -> tr("Changer ou vérifier ma clé"); prefs.aiReady -> tr("Changer d'IA, ou l'arrêter"); IncludedAi.available -> IncludedAi.add; else -> tr("Ajouter Gemini, pas à pas") }
            styleButton(add, !prefs.aiReady); add.icon(if (prefs.geminiReady || !IncludedAi.available) R.drawable.ic_key else R.drawable.ic_ai)
        }
        onlyIf({ prefs.aiReady }) { switch(tr("Utiliser l'IA"), prefs.aiEnabled) { prefs.aiEnabled = it; refreshAll() }.tag = "param:ia_active" }
    }

    private fun comfort() = section(tr("Langue, lettres et voix"), R.drawable.ic_text) {
        button(tr("Langue : {0}", Lang.now.name)) { open(LanguageActivity.intent(this)) }.icon(R.drawable.ic_web).tag = "param:langue"
        switch(tr("Grandes lettres"), prefs.bigLetters) { prefs.bigLetters = it; recreate() }.tag = "param:lettres"
        switch(tr("Lire les consignes à voix haute"), prefs.speakReplies) { prefs.speakReplies = it; if (!it) Say.hush() }.tag = "param:voix"
        button(tr("Choisir la voix et la vitesse")) { open(VoiceActivity.intent(this)) }.icon(R.drawable.ic_volume).tag = "param:choix_voix"
    }

    /** Un proche peut proposer un pas à pas par message ([Helper]). */
    private fun relative() = section(tr("Un proche m'aide à distance"), R.drawable.ic_people) {
        switch(tr("Un proche peut me montrer un geste"), prefs.remoteHelp) { prefs.remoteHelp = it; refreshAll() }.tag = "param:proche"
        para(tr("Il t'envoie un SMS ou un message WhatsApp qui commence par « Guidâge : ». Par exemple : « {0} ». Je te demande si tu es d'accord, puis je te montre où toucher.", Helper.message(tr("envoyer une photo sur WhatsApp"))), 15f)
        val people = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also { container.addView(it, lpFull()) }
        refreshers.add {
            val before = container
            container = people
            people.removeAllViews()
            if (prefs.relatives.isNotEmpty()) para(tr("Tu as dit connaître ces personnes :"), 15f)
            for (who in prefs.relatives.sorted()) button(tr("Retirer {0}", who)) { prefs.relatives -= who; refreshAll() }.icon(R.drawable.ic_delete).tag = "param:retirer:$who"
            container = before
        }
    }

    private fun privacy() = section(tr("Vie privée"), R.drawable.ic_shield) {
        para(tr("Aucun compte, aucune publicité, aucune statistique. Quand Guidâge reconnaît une banque, une appli de santé ou un mot de passe, il n'envoie rien à Gemini. Il peut se tromper : ajoute ci-dessous ce qui doit rester chez toi."), 15f)
        switch(tr("Gemini peut recevoir une image de l'écran, quand il manque le nom d'un bouton"), prefs.aiUseScreenshots) { prefs.aiUseScreenshots = it }.tag = "param:image"
        para(tr("D'autres applis ou sujets à ne jamais envoyer, séparés par des virgules :"), 15f)
        field(tr("Ex. : ma mutuelle, journal"), prefs.sensitiveExtra).apply {
            contentDescription = tr("Applis ou sujets à ne jamais envoyer"); tag = "param:sensible"
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable) { prefs.sensitiveExtra = s.toString() }
            })
        }
        button(tr("Oublier les chemins retenus")) { RouteBook(this).forgetAll(); toast(tr("C'est oublié.")) }.icon(R.drawable.ic_delete).tag = "param:oublier"
        if (Edition.PLAY) onlyIf({ prefs.accessConsent }) {
            button(tr("Retirer mon accord")) { prefs.accessConsent = false; ControlService.instance?.disableSelf(); ui.postDelayed({ refreshAll() }, 500) }.tag = "param:retirer"
        }
        policyButton()
    }

    private fun about() = section(tr("À propos"), R.drawable.ic_help) {
        para("Guidâge ${Updater.currentVersion(this)}", 15f).tag = "param:version"
        button(tr("Refaire les premiers pas")) { open(WelcomeActivity.intent(this)) }.icon(R.drawable.ic_hand).tag = "param:premiers_pas"
        button(tr("Revoir toutes les bulles d'aide")) { Tour.ALL.forEach { prefs.setSeen(it.key, false) }; Bubbles.show(this, Tour.SETTINGS) }.icon(R.drawable.ic_help).tag = "param:bulles"
        button(tr("Les nouveautés")) { open(Intent(Intent.ACTION_VIEW, Uri.parse(Updater.CHANGELOG_URL))) }.icon(R.drawable.ic_notes)
    }
}
