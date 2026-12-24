package com.daniel.voice

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle

/**
 * Accord demandé avant d'activer le contrôle de l'écran ou l'écoute en continu (édition Google Play) : ce que Daniel lit,
 * pourquoi, où ça va, et deux boutons de même taille. Fermer l'écran ne vaut pas accord. L'accord se retire dans les paramètres.
 */
class ConsentActivity : DanielScreen() {

    companion object {
        const val ACCESS = "acces"
        const val MIC = "micro"
        const val PRIVACY_URL = "https://github.com/roginsquat290/daniel-voice/blob/main/docs/CONFIDENTIALITE.md"
        private const val EXTRA_KIND = "accord"
        private const val EXTRA_ACTION = "ensuite"

        /** L'accord a été donné, ou cette édition ne le demande pas ici. */
        fun given(ctx: Context, kind: String): Boolean =
            !Edition.PLAY || Prefs(ctx).run { if (kind == MIC) micConsent else accessConsent }

        /** [action] : ce que fera le service une fois l'accord donné pour le micro. */
        fun open(ctx: Context, kind: String, action: String = VoiceService.ACTION_START) {
            try {
                ctx.startActivity(
                    Intent(ctx, ConsentActivity::class.java).putExtra(EXTRA_KIND, kind).putExtra(EXTRA_ACTION, action)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
            } catch (_: Exception) {
            }
        }
    }

    override val showsReplies get() = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen()
        if (intent.getStringExtra(EXTRA_KIND) == MIC) micPage() else accessPage()
    }

    private fun micPage() {
        topBar("Avant d'écouter", "Ce que Daniel fait du micro")
        section("Pour réagir quand tu dis « Daniel »", R.drawable.ic_mic) {
            para("Le micro reste ouvert tant que Daniel est démarré, même quand l'appli est fermée ou l'écran éteint. Une notification le montre en permanence.", 16f)
            para("Le mot « Daniel » est reconnu sur ton téléphone. En attendant ce mot, rien n'est enregistré ni envoyé.", 16f)
            para("Après « Daniel », ta phrase passe par la reconnaissance vocale de ton téléphone, le plus souvent celle de Google, qui peut la traiter sur internet.", 16f)
            para("Pour arrêter : le bouton « Arrêter Daniel » de l'accueil, ou celui de la notification.", 16f)
        }
        choices("J'accepte, démarrer l'écoute", "Non, j'écrirai à Daniel") {
            prefs.micConsent = true
            VoiceService.start(this, intent.getStringExtra(EXTRA_ACTION) ?: VoiceService.ACTION_START)
        }
    }

    private fun accessPage() {
        topBar("Avant d'activer", "Ce que Daniel fait du contrôle de l'écran")
        section("À quoi ça sert", R.drawable.ic_accessibility) {
            para("Daniel utilise le service d'accessibilité d'Android pour :", 16f)
            para("- faire le geste que tu demandes : toucher un bouton, écrire, faire défiler, revenir en arrière ;", 16f)
            para("- te lire l'écran et te montrer où toucher ;", 16f)
            para("- apprendre une tâche que tu lui montres, et suivre tes règles « Quand… alors… » ;", 16f)
            para("- lire les notifications de tes messages, pour t'avertir d'une arnaque.", 16f)
        }
        section("Ce qu'il lit, et où ça va", R.drawable.ic_shield) {
            para("Daniel lit le texte affiché à l'écran et les notifications. Tout est traité sur ton téléphone.", 16f)
            para("Une exception, si tu as ajouté une IA en ligne. Quand tu demandes « montre-moi comment », elle reçoit ta demande et le nom des boutons, des titres et des personnes à l'écran, sans le texte de tes messages. Si les boutons n'ont pas de nom, elle reçoit une image de l'écran. Quand tu demandes « c'est une arnaque ? », elle reçoit seulement le texte.", 16f)
            para("L'IA ne touche jamais l'écran à ta place. Rien n'est vendu.", 16f)
        }
        choices("J'accepte, ouvrir le réglage", "Non, continuer sans") {
            prefs.accessConsent = true
            if (!ControlService.isRunning) openAccessibility()
        }
    }

    private fun choices(yes: String, no: String, onYes: () -> Unit) {
        button(yes, primary = true) { onYes(); finish() }.icon(R.drawable.ic_check).apply { tag = "accord:oui" }
        button(no) { finish() }.icon(R.drawable.ic_close).apply { tag = "accord:non" }
        button("Politique de confidentialité") { open(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_URL))) }.icon(R.drawable.ic_web)
        para("Tu peux changer d'avis à tout moment dans Paramètres > Confidentialité et sécurité.", 13f)
    }
}
