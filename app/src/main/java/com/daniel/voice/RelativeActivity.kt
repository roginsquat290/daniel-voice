package com.daniel.voice

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle

/**
 * Le lien d'un proche ([HelpLink]) : ce qu'il propose de régler, écrit en clair, et rien n'est fait sans un « oui ». N'importe qui peut
 * fabriquer un tel lien : la page demande si la personne qui l'a envoyé est connue, et ce qu'un escroc voudrait montrer est refusé.
 */
class RelativeActivity : AppScreen() {

    companion object {
        private const val BACK = "retour"

        /** Depuis les premiers pas : un « non » y revient. */
        fun intent(ctx: Context, link: String): Intent = Intent(ctx, RelativeActivity::class.java).setData(Uri.parse(link)).putExtra(BACK, true)
    }

    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); render() }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); render() }

    private fun render() {
        refreshers.clear()
        setupScreen()
        val url = intent.data?.toString().orEmpty()
        // Cette version de Guidoigt n'a peut-être pas l'IA que le lien propose
        val link = HelpLink.of(url)?.let { it.copy(ai = it.ai && IncludedAi.available) }?.takeIf { it.sets || it.ask.isNotEmpty() }
        when {
            // La page d'installation, sans réglages à passer
            url.endsWith("?ouvrir=1") -> home()
            link == null -> broken()
            link.ask.isNotEmpty() && (Helper.risky(link.ask) || AiRouter.isSensitive(this, link.ask)) -> refused()
            link.sets -> settings(link)
            else -> ask(link)
        }
    }

    private fun broken() {
        topBar(tr("Ce lien est incomplet"))
        para(tr("Il en manque un morceau. Demande à ton proche de te le renvoyer, puis touche-le en entier."), 18f).tag = "proche:casse"
        button(tr("Ouvrir Guidoigt"), primary = true) { home() }.big()
    }

    private fun refused() {
        topBar(tr("Attention"))
        para(tr("Ce lien demande quelque chose de risqué : de l'argent, un code, ou la main sur ton téléphone. Je ne le montre pas. Appelle la personne qui te l'a envoyé, pour vérifier que c'est bien elle."), 18f).apply { setTextColor(INK); tag = "proche:risque" }.icon(R.drawable.ic_warning, RUST)
        button(tr("Ouvrir Guidoigt"), primary = true) { home() }.big()
    }

    private fun settings(l: HelpLink) {
        topBar(if (l.from.isEmpty()) tr("Un proche veut t'aider") else tr("{0} veut t'aider", l.from))
        section(tr("Ce que ce lien va régler"), R.drawable.ic_settings) {
            fun does(t: String, name: String) { para(t, 17f).apply { setTextColor(INK); tag = "proche:$name" }.icon(R.drawable.ic_check, GREEN) }
            if (l.letters) does(tr("De grandes lettres dans Guidoigt"), "lettres")
            if (l.voice) does(tr("Les consignes lues à voix haute"), "voix")
            if (l.remote) does(tr("Ton proche pourra t'écrire pour te montrer un geste. Je te demanderai à chaque fois."), "aide")
            if (l.ai) does(tr("L'IA de Google, pour répondre à toutes tes questions. Il faut avoir 18 ans ou plus."), "ia")
            if (l.key.isNotEmpty()) does(tr("L'IA Gemini, avec la clé que ton proche te prête. Il peut voir les questions que tu lui poses."), "cle")
            if (l.key.isNotEmpty() && prefs.geminiReady) para(tr("Elle remplacera la clé que tu as déjà."), 16f)
            if (l.ask.isNotEmpty()) does(tr("Ensuite, je te montrerai : « {0} »", l.ask), "pas")
            if (l.ai) IncludedAi.PRIVACY.forEach { para(it, 16f) }
        }
        para(tr("Dis oui seulement si tu connais la personne qui t'a envoyé ce lien."), 18f).apply { setTextColor(INK) }.icon(R.drawable.ic_people, RUST)
        button(tr("Oui, je la connais"), primary = true) { apply(l) }.icon(R.drawable.ic_check).apply { big(); tag = "proche:oui" }
        button(tr("Non merci")) { home() }.icon(R.drawable.ic_close).apply { big(); tag = "proche:non" }
    }

    private fun apply(l: HelpLink) {
        if (l.letters) prefs.bigLetters = true
        if (l.voice) prefs.speakReplies = true
        if (l.remote) prefs.remoteHelp = true
        if (l.ai) IncludedAi.accept(prefs)
        if (l.key.isNotEmpty()) { prefs.apiKey = l.key; prefs.aiEnabled = true }
        prefs.pendingAsk = l.ask.takeIf { it.isNotEmpty() }?.let { l.from to it }
        if (prefs.lastVersionCode == 0) FirstRun.tidy(this)
        // Il ne reste que ce qu'Android demande à la personne elle-même
        open(WelcomeActivity.screen(this))
        finish()
    }

    private fun ask(l: HelpLink) {
        topBar(if (l.from.isEmpty()) tr("Un proche veut te montrer un geste") else tr("{0} veut te montrer un geste", l.from))
        para(tr("« {0} »", l.ask), 22f).apply { setTextColor(INK); setTypeface(typeface, android.graphics.Typeface.BOLD); tag = "proche:geste" }
        para(tr("J'entoure chaque endroit à toucher, et c'est toi qui touches."), 18f)
        button(tr("Montre-moi"), primary = true) { askHow(l.ask) }.icon(R.drawable.ic_hand).apply { big(); tag = "proche:montrer" }
        button(tr("Non merci")) { home() }.icon(R.drawable.ic_close).apply { big(); tag = "proche:non" }
    }

    private fun home() = if (intent.getBooleanExtra(BACK, false)) finish() else goHome()
}
