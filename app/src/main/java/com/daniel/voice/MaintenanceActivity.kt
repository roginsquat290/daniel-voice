package com.daniel.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle

/**
 * Entretien : un seul point d'entrée pour la santé du téléphone, les fichiers et le réseau.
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen()
        topBar("Entretien", "Garder ton téléphone en forme")
        para("Un souci ? Dis-le simplement à Daniel : « je n'entends pas mes appels », « ma batterie se vide trop vite », « pourquoi mon téléphone rame », « teste ma connexion ».")

        entry(R.drawable.ic_smartphone, "Bilan de santé", "Une note sur 100 : batterie, mémoire, stockage, température") {
            HealthActivity.open(this)
        }
        entry(R.drawable.ic_bolt, "Accélérer le téléphone", "Les réglages qui le rendent plus rapide, du plus utile au moins utile") {
            HealthActivity.open(this, section = HealthActivity.SECTION_OPTIMIZE)
        }
        entry(R.drawable.ic_folder, "Fichiers et espace libre", "Voir ce qui prend de la place, ranger, corbeille, annuler un rangement") {
            FileManagerActivity.open(this)
        }
        entry(R.drawable.ic_network, "Tester internet", "Vérifier la connexion, le débit et les données de chaque appli") {
            NetworkActivity.open(this, "test")
        }
    }

    private fun entry(icon: Int, title: String, subtitle: String, onClick: () -> Unit) {
        page.addView(tileView(Tile(icon, title, subtitle, onClick), wide = true), lpFull(dp(10)))
    }
}
