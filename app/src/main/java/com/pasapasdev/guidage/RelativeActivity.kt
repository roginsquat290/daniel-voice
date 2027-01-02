package com.pasapasdev.guidage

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
        private const val MINE = "langue"

        /** Depuis les premiers pas : un « non » y revient. */
        fun intent(ctx: Context, link: String): Intent = Intent(ctx, RelativeActivity::class.java).setData(Uri.parse(link)).putExtra(BACK, true)
    }

    /** La langue choisie avant ce lien, ou "" : elle revient si la personne part sans dire oui. */
    private var mine = ""
    private var agreed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mine = savedInstanceState?.getString(MINE) ?: prefs.tongue
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); outState.putString(MINE, mine) }

    override fun onPause() {
        super.onPause()
        if (isFinishing && !agreed && prefs.tongue != mine) Lang.choose(this, Lang.byCode(mine))
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); render() }

    private fun render() {
        refreshers.clear()
        setupScreen()
        val url = intent.data?.toString().orEmpty()
        // Cette version de Guidâge n'a peut-être pas l'IA que le lien propose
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
        button(tr("Ouvrir Guidâge"), primary = true) { home() }.big()
    }

    private fun refused() {
        topBar(tr("Attention"))
        para(tr("Ce lien demande quelque chose de risqué : de l'argent, un code, la main sur ton téléphone, ou un site que je ne connais pas. Je ne le montre pas. Appelle la personne qui te l'a envoyé, pour vérifier que c'est bien elle."), 18f).apply { setTextColor(INK); tag = "proche:risque" }.icon(R.drawable.ic_warning, RUST)
        button(tr("Ouvrir Guidâge"), primary = true) { home() }.big()
    }

    private fun settings(l: HelpLink) {
        // La page s'écrit dans la langue que le proche propose : c'est peut-être la seule que la personne lit
        Lang.byCode(l.tongue)?.takeIf { it !== Lang.now }?.let { Lang.choose(this, it); return }
        topBar(if (l.from.isEmpty()) tr("Un proche veut t'aider") else tr("{0} veut t'aider", l.from))
        section(tr("Ce que ce lien va régler"), R.drawable.ic_settings) {
            fun does(t: String, name: String, icon: Int = R.drawable.ic_check) { para(t, 17f).apply { setTextColor(INK); tag = "proche:$name" }.icon(icon, GREEN) }
            // Chaque langue dit son propre nom
            if (l.tongue.isNotEmpty()) does(tr("Guidâge en français"), "langue")
            if (l.letters) does(tr("De grandes lettres dans Guidâge"), "lettres")
            if (l.voice) does(tr("Les consignes lues à voix haute"), "voix")
            if (l.remote) does(tr("Ton proche pourra t'écrire pour te montrer un geste. Je te demanderai à chaque fois."), "aide")
            // L'IA est seulement proposée : la personne lira ce qui part, et dira oui ou non à part, dans les premiers pas
            if (l.ai || l.key.isNotEmpty()) does(tr("Ton proche te propose aussi l'IA, pour répondre à toutes tes questions. Je te demanderai ton accord juste après."), "ia", R.drawable.ic_ai)
            if (l.ask.isNotEmpty()) does(tr("Ensuite, je te montrerai : « {0} »", l.ask), "pas")
            policyButton()
        }
        para(tr("Dis oui seulement si tu connais la personne qui t'a envoyé ce lien."), 18f).apply { setTextColor(INK) }.icon(R.drawable.ic_people, RUST)
        button(tr("Oui, je la connais"), primary = true) { apply(l) }.icon(R.drawable.ic_check).apply { big(); tag = "proche:oui" }
        button(tr("Non merci")) { home() }.icon(R.drawable.ic_close).apply { big(); tag = "proche:non" }
    }

    private fun apply(l: HelpLink) {
        agreed = true
        if (l.letters) prefs.bigLetters = true
        if (l.voice) prefs.speakReplies = true
        if (l.remote) prefs.remoteHelp = true
        // Ce « oui » ne vaut pas pour l'IA : rien ne part avant celui des premiers pas
        prefs.lentKey = l.key.takeIf { it.isNotEmpty() }?.let { l.from to it }
        prefs.pendingAsk = l.ask.takeIf { it.isNotEmpty() }?.let { l.from to it }
        if (prefs.lastVersionCode == 0) prefs.lastVersionCode = BuildConfig.VERSION_CODE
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
