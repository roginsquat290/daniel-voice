package com.daniel.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle

/**
 * Entretien : un seul point d'entrée pour la santé du téléphone, les fichiers, le réseau et les applis installées.
 * Chaque besoin est posé comme une question simple qui ouvre le bon écran.
 */
class MaintenanceActivity : DanielScreen() {

    companion object {
        fun open(ctx: Context) {
            try {
                ctx.startActivity(
                    Intent(ctx, MaintenanceActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
            } catch (_: Exception) {
            }
        }
    }

    override val tour get() = Tours.MAINTENANCE

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen()
        topBar("Entretien", "Garder ton téléphone en forme, dépanner, se protéger")
        para("Un souci ? Touche-le plus bas dans « Dépannage », ou dis-le à Daniel avec tes mots, par exemple « ma batterie se vide trop vite ».")

        entry(R.drawable.ic_shield, ScamActivity.TITLE, "Un SMS, un mail ou un lien louche : est-ce une arnaque ?", "entretien_arnaque") { ScamActivity.open(this) }
        entry(R.drawable.ic_document, "Expliquer un courrier", "Une lettre à comprendre : qui écrit, quoi faire, avant quand. Avec l'IA", "entretien_courrier") {
            EyesActivity.open(this, EyesActivity.ACT_LETTER)
        }
        entry(R.drawable.ic_smartphone, HealthActivity.Page.CHECKUP.title, "Une note sur 100 : batterie, mémoire, stockage, température", "entretien_sante") {
            HealthActivity.open(this)
        }
        entry(R.drawable.ic_bolt, HealthActivity.Page.SPEED.title, "Les réglages qui le rendent plus rapide, du plus utile au moins utile", "entretien_accelerer") {
            HealthActivity.open(this, section = HealthActivity.SECTION_OPTIMIZE)
        }
        if (Edition.ALL_FILES) entry(R.drawable.ic_folder, FileManagerActivity.TITLE, "Voir ce qui prend de la place, ranger, corbeille, annuler un rangement", "entretien_fichiers") {
            FileManagerActivity.open(this)
        }
        // Édition play : pas d'accès aux fichiers, l'écran de stockage d'Android fait ce travail
        else entry(R.drawable.ic_storage, "Espace libre", "Voir ce qui prend de la place, dans l'écran d'Android. Ce que tu y supprimes, Daniel ne pourra pas le retrouver", "entretien_stockage") {
            PhoneActions(this).openSettings("stockage")
        }
        entry(
            R.drawable.ic_network, NetworkActivity.TITLE,
            if (Edition.APP_USAGE) "Vérifier la connexion, le débit et les données de chaque appli" else "Vérifier la connexion et le débit", "entretien_internet"
        ) {
            NetworkActivity.open(this, "test")
        }
        entry(R.drawable.ic_apps, "Mes applications", "Voir ce qui est installé, ouvrir une appli ou chercher dedans", "entretien_applis") {
            AppsActivity.open(this)
        }

        buildTroubleshooting()
    }

    /** Dépannage : chaque problème courant envoie à Daniel la phrase qu'on lui dirait. Il ne corrige qu'après ton « oui ». */
    private fun buildTroubleshooting() = section("Dépannage", R.drawable.ic_health) {
        container.tag = "entretien_depannage"
        para("Touche ce qui ne va pas. Daniel vérifie les réglages en cause, te dit ce qu'il a trouvé et ne corrige qu'après ton accord.")
        ScreenAccess.TROUBLES.forEach { t ->
            button(t.title) { sendToDaniel(t.phrase, feedback = "Daniel vérifie…") }.icon(t.icon).apply {
                tag = t.tag
                contentDescription = "Dépannage : ${t.title}"
            }
        }
        para("Autre souci ? Écris-le avec tes mots :", 13f)
        sendRow("Ex. : mon casque ne se connecte pas", "Envoyer le problème à Daniel", "entretien_depannage_libre")
    }

    private fun entry(icon: Int, title: String, subtitle: String, tag: String, onClick: () -> Unit) {
        page.addView(tileView(Tile(icon, title, subtitle, tag, onClick), wide = true), lpFull(dp(10)))
    }
}
