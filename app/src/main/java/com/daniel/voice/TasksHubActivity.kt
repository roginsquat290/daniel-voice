package com.daniel.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText

/**
 * « Confier une tâche » : au doigt, tout ce que Daniel fait à ta place ou t'apprend
 * (missions longues, montre-moi comment, regarde-moi faire, automatisations).
 * Chaque bloc porte un tag (taches_*) pour les bulles d'aide.
 */
class TasksHubActivity : DanielScreen() {

    companion object {
        /** Nom de cet écran, repris sur l'accueil, dans le guide et les automatisations. Édition play : pas de missions, l'IA montre seulement. */
        val TITLE = if (Edition.AUTONOMOUS_AI) "Confier une tâche" else "Apprendre une tâche"
        const val PLAY_SUBTITLE = "Daniel te montre, apprend de toi ou suit tes règles"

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

    override val tour get() = Tours.TASKS

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen()
        topBar(TITLE, if (Edition.AUTONOMOUS_AI) "Daniel fait à ta place, ou te montre" else PLAY_SUBTITLE)

        // ---- missions longues
        if (Edition.AUTONOMOUS_AI) section("Confier une longue tâche", ill = R.drawable.ill_liste) {
            container.tag = "taches_missions"
            para("Écris-la : Daniel fait un plan et se sert du téléphone à ta place, pose-le pendant ce temps. Il te demande ton accord avant d'envoyer, de payer ou de supprimer.")
            whoSees("Pour ça, il faut une IA. Gemini est gratuit.")
            lateinit var goal: EditText
            goal = sendRow("Ex. : retrouve mes factures du mois", "Confier cette tâche", "taches_missions", submit = { text ->
                // Le journal s'ouvre : on y suit la mission, et on peut l'arrêter
                sendMission(text) { goal.setText(""); MissionsActivity.open(this) }
            })
            button("Journal des missions") { MissionsActivity.open(this) }.icon(R.drawable.ic_history).apply {
                tag = "taches_missions:ouvrir"
                contentDescription = "Journal des missions : suivre, arrêter ou relire ce que Daniel a fait"
            }
        }

        // ---- montre-moi comment
        section("Montre-moi comment", ill = R.drawable.ill_montre) {
            container.tag = "taches_montre"
            para("Écris ce que tu veux apprendre. Daniel entoure l'endroit à toucher et explique chaque étape. C'est toi qui fais le geste.")
            para("Les demandes courantes s'affichent tout de suite, sans IA : un message vocal, une photo, un groupe, un contact, un mail…", 13f)
            if (!Edition.AUTONOMOUS_AI) whoSees("Pour les autres demandes, il faut une IA. Gemini est gratuit.")
            sendRow("Ex. : envoyer une photo sur WhatsApp", "Me montrer comment faire", "taches_montre") { ScreenAccess.howTo(it) }
            button(AnswerActivity.TITLE) { open(AnswerActivity.intent(this)) }.icon(R.drawable.ic_help).apply {
                tag = "taches_montre:questions"
                contentDescription = "Questions fréquentes : l'IA répond à tes questions sur ton téléphone"
            }
        }

        // ---- regarde-moi faire
        section("Regarde-moi faire", ill = R.drawable.ill_regarde) {
            container.tag = "taches_regarde"
            para(
                "Daniel apprend une tâche en te regardant. Touche « Commencer », fais la tâche une fois, puis touche le bouton affiché en haut de l'écran. " +
                    "Il la refera quand tu le lui demanderas. Il ne retient jamais les mots de passe."
            )
            button("Commencer à me regarder") {
                if (!accessibilityEnabled()) {
                    toast("Pour te regarder faire, Daniel a besoin du contrôle de l'écran (accessibilité).", true)
                    openAccessibility()
                    return@button
                }
                sendToDaniel("regarde-moi faire", feedback = null, onSent = { moveTaskToBack(true) })
            }.icon(R.drawable.ic_play).apply {
                tag = "taches_regarde:commencer"
                contentDescription = "Commencer : Daniel te regarde faire une tâche pour l'apprendre"
            }
        }

        // ---- automatisations
        section("Automatiser : quand… alors…", ill = R.drawable.ill_quand_alors) {
            container.tag = "taches_automatisations"
            para("Des règles qui marchent toutes seules, par exemple « quand la batterie est pleine, préviens-moi ». Daniel te relit la règle, et tu touches « Oui » si elle est bonne. Elles marchent tant que Daniel est démarré.")
            sendRow("Ex. : quand je branche mon casque, mets de la musique", "Créer la règle", "taches_automatisations")
            button("Mes automatisations") { AutomationsActivity.open(this) }.icon(R.drawable.ic_bolt).apply {
                tag = "taches_automatisations:liste"
                contentDescription = "Mes automatisations : voir, mettre en pause ou supprimer"
            }
        }
    }

    /** Avant d'écrire la tâche : l'IA qui va s'en occuper, et ce qu'elle voit. Sans IA, le bouton pour en choisir une. */
    private fun whoSees(without: String) {
        needs(without, "Choisir mon IA", "taches_ia", { !AiRouter.anyReady(this) }) {
            startActivity(Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_GEMINI_GUIDE, true))
        }
        val line = para("", 13f).apply { tag = "taches_ia_qui" }
        refreshers.add {
            val ai = AiRouter.order(this, sensitive = false, needVision = false).firstOrNull()
            line.visibility = if (ai == null) View.GONE else View.VISIBLE
            line.text = when {
                ai == null -> ""
                ai.local -> "L'IA de ton téléphone s'en occupe : rien n'est envoyé."
                else -> "${ai.label}, en ligne, voit les écrans traversés." +
                    if (prefs.protectSensitive) " Devant ce que Daniel repère comme sensible (banque, santé, mots de passe), rien n'est envoyé." else ""
            }
        }
    }
}
