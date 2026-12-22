package com.daniel.voice

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout

/** « Quand… alors… » : la liste des automatisations (dites ou écrites), pour les mettre en pause ou les supprimer. */
class AutomationsActivity : DanielScreen() {

    companion object {
        fun open(ctx: Context) {
            PhoneActions(ctx).start(Intent(ctx, AutomationsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
    }

    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen()
        topBar("Mes automatisations", "Quand… alors…, à la voix ou à l'écrit")
        para(
            "Dis à Daniel une condition et ce qu'il doit faire, ou écris-la dans « ${TasksHubActivity.TITLE} ». " +
                "Exemples : « quand la batterie est pleine, préviens-moi », " +
                "« quand Paul m'écrit, lis-moi son message », « quand je branche mon casque, mets de la musique », " +
                "« tous les jours à 8 heures, dis-moi la date ». Elles fonctionnent tant que Daniel est démarré.", 13.5f
        )
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        container.addView(list, lpFull())
        render()
    }

    override fun onResume() {
        super.onResume()
        if (::list.isInitialized) render()
    }

    private fun render() {
        list.removeAllViews()
        val rules = Automations.all(this)
        val saved = container
        container = list
        try {
            if (rules.isEmpty()) {
                emptyState(R.drawable.ill_quand_alors, 76, "Aucune automatisation pour l'instant.")
                return
            }
            if (!VoiceService.isRunning) section("Daniel est arrêté", R.drawable.ic_warning) {
                container.tag = "automatisations_arret"
                para("Tes règles ne marchent que quand il est démarré.")
                button("Démarrer Daniel", primary = true) {
                    if (hasMic()) { VoiceService.start(this); ui.postDelayed({ render() }, 900) } else requestMic()
                }.icon(R.drawable.ic_play)
            }
            rules.forEach { r ->
                section(Automations.describe(r), R.drawable.ic_bolt) {
                    para("Tu as dit : « ${r.phrase} »", 12.5f)
                    switch("Active", r.enabled) { on -> Automations.setEnabled(this, r.id, on) }
                    button("Supprimer") {
                        AlertDialog.Builder(this)
                            .setTitle("Supprimer cette automatisation ?")
                            .setMessage(Automations.describe(r))
                            .setPositiveButton("Supprimer") { _, _ -> Automations.remove(this, r.id); render() }
                            .setNegativeButton("Annuler", null)
                            .show()
                    }.icon(R.drawable.ic_delete)
                }
            }
        } finally {
            container = saved
        }
    }
}
