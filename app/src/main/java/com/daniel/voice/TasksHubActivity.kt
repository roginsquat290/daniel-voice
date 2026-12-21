package com.daniel.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle

/**
 * « Confier une tâche » : au doigt, tout ce que Daniel fait à ta place ou t'apprend
 * (missions longues, montre-moi comment, regarde-moi faire, automatisations).
 * Chaque bloc porte un tag (taches_*) pour les bulles d'aide.
 */
class TasksHubActivity : DanielScreen() {

    companion object {
        fun open(ctx: Context) {
            try {
                ctx.startActivity(
                    Intent(ctx, TasksHubActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
            } catch (_: Exception) {
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen()
        topBar("Confier une tâche", "Daniel fait à ta place, ou te montre")

        // ---- missions longues
        section("Une mission en plusieurs étapes", R.drawable.ic_history) {
            container.tag = "taches_missions"
            para("Daniel fait un plan, avance seul pendant que tu fais autre chose, et te demande ton accord avant tout envoi ou suppression.")
            button("Nouvelle mission et journal", primary = true) { MissionsActivity.open(this) }
                .icon(R.drawable.ic_history).apply {
                    tag = "taches_missions:ouvrir"
                    contentDescription = "Ouvrir les missions : en lancer une nouvelle, voir le journal"
                }
        }

        // ---- montre-moi comment
        section("Montre-moi comment", R.drawable.ic_guide) {
            container.tag = "taches_montre"
            para("Écris ce que tu veux apprendre. Daniel entoure l'endroit à toucher et explique chaque étape ; c'est toi qui fais le geste.")
            sendRow("Ex. : envoyer une photo sur WhatsApp", "Me montrer comment faire", "taches_montre") { ScreenAccess.howTo(it) }
        }

        // ---- regarde-moi faire
        section("Regarde-moi faire", R.drawable.ic_eye) {
            container.tag = "taches_regarde"
            para(
                "Daniel apprend une tâche en te regardant. Touche « Commencer », fais la tâche une fois normalement, " +
                    "puis dis « c'est fini ». Il te demande un nom et la refera quand tu le diras. Les mots de passe ne sont jamais retenus."
            )
            button("Commencer à me regarder", primary = true) {
                if (!accessibilityEnabled()) {
                    toast("Pour te regarder faire, Daniel a besoin du contrôle de l'écran (accessibilité).", true)
                    openAccessibility()
                    return@button
                }
                if (sendToDaniel("regarde-moi faire", feedback = null)) moveTaskToBack(true)
            }.icon(R.drawable.ic_play).apply {
                tag = "taches_regarde:commencer"
                contentDescription = "Commencer : Daniel te regarde faire une tâche pour l'apprendre"
            }
        }

        // ---- automatisations
        section("Quand… alors…", R.drawable.ic_bolt) {
            container.tag = "taches_automatisations"
            para("Des règles qui tournent toutes seules, par exemple « quand la batterie est pleine, préviens-moi ». Daniel te redit la règle : réponds « oui » à la voix, ou écris « oui » ici.")
            sendRow("Ex. : quand je branche mon casque, mets de la musique", "Créer la règle", "taches_automatisations")
            button("Mes automatisations") { AutomationsActivity.open(this) }.icon(R.drawable.ic_bolt).apply {
                tag = "taches_automatisations:liste"
                contentDescription = "Mes automatisations : voir, mettre en pause ou supprimer"
            }
        }
    }
}
