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
        topBar("Entretien", "Santé, fichiers et réseau au même endroit")
        para("Tu peux aussi le dire à Daniel : « je n'entends pas mes appels », « ma batterie se vide trop vite », « pourquoi mon téléphone rame », « teste ma connexion ».")

        entry(R.drawable.ic_smartphone, "Mon téléphone va bien ?", "Score de santé, batterie, mémoire, température") {
            HealthActivity.open(this)
        }
        entry(R.drawable.ic_bolt, "Le rendre plus rapide", "Les réglages qui comptent, triés par gain") {
            HealthActivity.open(this, section = HealthActivity.SECTION_OPTIMIZE)
        }
        entry(R.drawable.ic_folder, "Qu'est-ce qui prend de la place ?", "Mes fichiers, corbeille et historique des rangements") {
            FileManagerActivity.open(this)
        }
        entry(R.drawable.ic_network, "État de la connexion", "Test, débit, données par appli") {
            NetworkActivity.open(this, "test")
        }
    }

    private fun entry(icon: Int, title: String, subtitle: String, onClick: () -> Unit) {
        page.addView(tileView(Tile(icon, title, subtitle, onClick), wide = true), lpFull(dp(10)))
    }
}
