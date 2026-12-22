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

        entry(R.drawable.ic_smartphone, "Bilan de santé", "Une note sur 100 : batterie, mémoire, stockage, température", "entretien_sante") {
            HealthActivity.open(this)
        }
        entry(R.drawable.ic_bolt, "Accélérer le téléphone", "Les réglages qui le rendent plus rapide, du plus utile au moins utile", "entretien_accelerer") {
            HealthActivity.open(this, section = HealthActivity.SECTION_OPTIMIZE)
        }
        if (Edition.ALL_FILES) entry(R.drawable.ic_folder, "Fichiers et espace libre", "Voir ce qui prend de la place, ranger, corbeille, annuler un rangement", "entretien_fichiers") {
            FileManagerActivity.open(this)
        }
        // Édition play : pas d'accès aux fichiers, l'écran de stockage d'Android fait ce travail
        else entry(R.drawable.ic_storage, "Espace libre", "Voir ce qui prend de la place et le supprimer, dans l'écran de stockage d'Android", "entretien_stockage") {
            PhoneActions(this).openSettings("stockage")
        }
        entry(
            R.drawable.ic_network, "Tester internet",
            if (Edition.APP_USAGE) "Vérifier la connexion, le débit et les données de chaque appli" else "Vérifier la connexion et le débit", "entretien_internet"
        ) {
            NetworkActivity.open(this, "test")
        }
        entry(R.drawable.ic_apps, "Mes applications", "Voir ce qui est installé, ouvrir une appli ou chercher dedans", "entretien_applis") {
            AppsActivity.open(this)
        }

        buildTroubleshooting()
        buildScamCheck()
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

    /**
     * Anti-arnaque : le message collé est analysé sur le téléphone (rien n'est envoyé).
     * Depuis le message lui-même, la bulle et « est-ce une arnaque » lisent l'écran.
     */
    private fun buildScamCheck() = section("Est-ce une arnaque ?", R.drawable.ic_shield) {
        container.tag = "entretien_arnaque"
        para("Colle ici un SMS, un mail ou un lien qui te paraît louche. L'analyse se fait sur le téléphone.")
        val f = field("Colle le message suspect ici", "").apply {
            tag = "entretien_arnaque:champ"
            contentDescription = "Message suspect à vérifier"
            isSingleLine = false; maxLines = 6
        }
        button("Coller le message copié") {
            val clip = (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).primaryClip
            val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
            if (text.isBlank()) toast("Rien n'est copié. Dans le message, garde le doigt appuyé sur le texte puis touche « Copier ».", true)
            else f.setText(text)
        }.icon(R.drawable.ic_copy).apply { tag = "entretien_arnaque:coller" }
        button("Vérifier", primary = true) {
            val text = f.text.toString()
            if (text.isBlank()) { toast("Colle d'abord le message à vérifier."); return@button }
            val v = ScamDetector.analyze(text)
            android.app.AlertDialog.Builder(this)
                .setTitle(when (v.level) { 2 -> "Attention"; 1 -> "Prudence"; else -> "Pas de signe d'arnaque" })
                .setMessage(ScamDetector.speech(v, asked = true))
                .setPositiveButton("Compris", null)
                .show()
        }.icon(R.drawable.ic_shield).apply {
            tag = "entretien_arnaque:verifier"
            contentDescription = "Vérifier si le message collé est une arnaque"
        }
        para("Le message est déjà à l'écran dans une autre appli ? Touche la bulle de Daniel et dis « est-ce que c'est une arnaque ».", 13f)
        divider()
        para("Une lettre papier à comprendre (impôts, banque, facture) ? Daniel dit qui écrit, ce qu'il faut faire et avant quand.")
        button("Expliquer un courrier papier") { EyesActivity.open(this, EyesActivity.ACT_LETTER) }.icon(R.drawable.ic_document).apply {
            tag = "entretien_courrier"
            contentDescription = "Expliquer un courrier papier avec la caméra"
        }
    }

    private fun entry(icon: Int, title: String, subtitle: String, tag: String, onClick: () -> Unit) {
        page.addView(tileView(Tile(icon, title, subtitle, tag, onClick), wide = true), lpFull(dp(10)))
    }
}
