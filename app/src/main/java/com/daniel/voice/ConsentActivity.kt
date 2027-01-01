package com.daniel.voice

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle

/**
 * Accord demandé avant d'activer le contrôle de l'écran (édition Google Play) : ce que Guidoigt lit, pourquoi, où ça va, et deux boutons
 * de même taille. Fermer l'écran ne vaut pas accord. L'accord se retire dans les paramètres.
 */
class ConsentActivity : AppScreen() {

    companion object {
        const val PRIVACY_URL = "https://github.com/roginsquat290/guidoigt/blob/main/docs/CONFIDENTIALITE.md"

        /** L'accord a été donné, ou cette édition ne le demande pas ici. */
        fun given(ctx: Context): Boolean = !Edition.PLAY || Prefs(ctx).accessConsent

        fun open(ctx: Context) {
            try {
                ctx.startActivity(Intent(ctx, ConsentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            } catch (_: Exception) {
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen()
        topBar("Avant d'activer", "Ce que Guidoigt fait du contrôle de l'écran")
        section("À quoi ça sert", R.drawable.ic_accessibility) {
            para("Guidoigt utilise le service d'accessibilité d'Android pour :", 16f)
            para("- ${Features.STEPS} : voir les boutons à l'écran et entourer celui à toucher ;", 16f)
            para("- ${Features.KNACKS} : retenir les gestes que tu lui montres, et les refaire quand tu le demandes ;", 16f)
            para("- ${Features.REFLEXES} : lire tes notifications pour suivre tes règles, comme « quand Paul m'écrit, lis-moi son message » ;", 16f)
            para("- l'aide d'un proche, seulement si tu l'actives : reconnaître, parmi tes notifications, son message qui commence par « Guidoigt ».", 16f)
        }
        section("Ce qu'il lit, et où ça va", R.drawable.ic_shield) {
            para("Guidoigt lit le texte affiché à l'écran et les notifications. Tout est traité sur ton téléphone.", 16f)
            para("Une exception, si tu as ajouté l'IA. Quand tu demandes un pas à pas que Guidoigt ne connaît pas, Gemini, l'IA de Google, reçoit ta demande et le nom des boutons, des titres et des personnes à l'écran, sans le texte de tes messages. Si les boutons n'ont pas de nom, il reçoit une image de l'écran. Rien ne part quand Guidoigt reconnaît une banque, une appli de santé ou un mot de passe.", 16f)
            para("L'IA ne touche jamais l'écran à ta place. Rien n'est vendu.", 16f)
        }
        button("J'accepte, ouvrir le réglage", primary = true) {
            prefs.accessConsent = true
            // Déjà activé dans les réglages d'Android, il n'attendait que cet accord : ne pas y renvoyer la personne
            if (Permissions.accessibilityState(this) == Permissions.AccState.OFF) openSetting(back = null)
            finish()
        }.icon(R.drawable.ic_check).tag = "accord:oui"
        button("Non, continuer sans") { finish() }.icon(R.drawable.ic_close).tag = "accord:non"
        button("Politique de confidentialité") { open(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_URL))) }.icon(R.drawable.ic_web)
        para("Tu peux changer d'avis à tout moment dans Paramètres, Vie privée.", 14f)
    }
}
