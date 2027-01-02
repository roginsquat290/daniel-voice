package com.pasapasdev.guidage

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.EditText

/**
 * « Aider un proche à distance » : écrire le message qui lui montre un geste, ou le lien qui prépare son téléphone. Guidâge n'envoie rien :
 * la personne choisit elle-même l'appli et le destinataire, dans le menu de partage d'Android.
 */
class HelpActivity : AppScreen() {

    companion object {
        fun intent(ctx: Context): Intent = Intent(ctx, HelpActivity::class.java)
    }

    override fun tour() = Tour.HELP

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen()
        topBar(tr("Aider un proche"), tr("Même s'il habite loin"), help = true)
        para(tr("Installe-le une fois. Il leur montre mille fois."), 19f).apply { setTextColor(INK); setTypeface(typeface, android.graphics.Typeface.BOLD); tag = "aider:slogan" }
        gesture()
        phone()
    }

    private fun gesture() = section(tr("Lui montrer un geste"), R.drawable.ic_hand) {
        para(tr("Que veut-il faire ? Je prépare le message. Il le reçoit, et son Guidâge lui montre où toucher."), 16f)
        sendRow(tr("Ex. : envoyer une photo sur WhatsApp"), tr("Préparer le message"), "aider:pas", mic = tr("Le dire à voix haute")) { text ->
            val goal = Phrases.goal(text)
            when {
                goal == null -> { toast(tr("Écris ce que ton proche veut faire.")); false }
                Helper.risky(goal) -> { say(tr("Je ne peux pas l'envoyer"), tr("Guidâge ne montre pas à distance ce qui touche à l'argent, aux codes ou à la main sur le téléphone, ni une adresse internet qu'il ne connaît pas. C'est ce que demandent les escrocs.")); false }
                else -> { share(Helper.message(goal)); true }
            }
        }
        para(tr("Il faut que Guidâge soit sur son téléphone, avec « Un proche peut me montrer un geste » activé dans les paramètres. Le lien ci-dessous le fait pour lui."), 15f)
    }

    private var name: EditText? = null
    /** Sa langue, ou null : celle de son téléphone. */
    private var tongue: Lang.Tongue? = null
    private var letters = true
    private var voice = true
    private var remote = true
    private var ai = IncludedAi.available
    private var lend = false

    private fun phone() = section(tr("Préparer son téléphone"), R.drawable.ic_smartphone) {
        para(tr("Envoie-lui un lien : il installe Guidâge, puis fait les réglages pour lui. Il n'a plus qu'à dire oui."), 16f)
        name = field(tr("Ton prénom, pour qu'il te reconnaisse"), "").apply { tag = "aider:prenom"; contentDescription = tr("Ton prénom") }
        val his = button("") { pickTongue() }.icon(R.drawable.ic_web).apply { tag = "aider:langue" }
        refreshers.add { his.text = tongue?.let { tr("Sa langue : {0}", it.name) } ?: tr("Sa langue : celle de son téléphone") }
        switch(tr("De grandes lettres"), letters) { letters = it }.tag = "aider:lettres"
        switch(tr("Les consignes lues à voix haute"), voice) { voice = it }.tag = "aider:voix"
        switch(tr("Je pourrai lui montrer des gestes à distance"), remote) { remote = it }.tag = "aider:distance"
        if (IncludedAi.available) switch(tr("L'IA, pour répondre à toutes ses questions"), ai) { ai = it }.tag = "aider:ia"
        // Sans IA incluse, il ne reste que la clé du proche
        else if (prefs.geminiReady) {
            switch(tr("Lui prêter ma clé Gemini"), lend) { lend = it }.tag = "aider:cle"
            para(tr("Ta clé sera écrite dans le lien : envoie-le seulement à cette personne. Ses questions compteront dans ta limite gratuite, et tu pourras les voir."), 15f)
        }
        button(tr("Envoyer le lien"), primary = true) { link() }.icon(R.drawable.ic_send).apply { big(); tag = "aider:envoyer_lien" }
    }

    private fun pickTongue() {
        val names = listOf(tr("Celle de son téléphone")) + Lang.ALL.map { it.name }
        AlertDialog.Builder(this).setTitle(tr("Sa langue")).setSingleChoiceItems(names.toTypedArray(), Lang.ALL.indexOf(tongue) + 1) { d, i -> tongue = Lang.ALL.getOrNull(i - 1); refreshAll(); d.dismiss() }
            .setNegativeButton(tr("Annuler"), null).show()
    }

    private fun link() {
        val l = HelpLink(name?.text?.toString()?.trim().orEmpty().take(40), tongue?.code.orEmpty(), letters, voice, remote, ai, if (lend) prefs.apiKey else "")
        if (!l.sets) { toast(tr("Choisis au moins un réglage.")); return }
        // Écrit dans la langue de celui qui va le lire
        share((tongue ?: Lang.now).say("Voici Guidâge, l'application qui montre où toucher sur le téléphone. Ouvre ce lien depuis ton téléphone et laisse-toi guider : {0}", l.url()))
    }

    private fun share(text: String) {
        open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), tr("Envoyer à ton proche")))
    }
}
