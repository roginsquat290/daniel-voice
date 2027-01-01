package com.pasapasdev.guidage

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout

/** « Réflexes » : en créer un, et la liste de ceux qui existent, à mettre en pause ou à supprimer. */
class AutomationsActivity : AppScreen() {

    companion object {
        fun intent(ctx: Context) = Intent(ctx, AutomationsActivity::class.java)
    }

    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen()
        topBar(Features.REFLEXES, tr("Quand il se passe ceci, fais cela"), help = true)
        val c = card().also { page.addView(it) }
        container = c
        para(tr("Écris une condition, puis une action."), 15f)
        val f = sendRow(tr("Quand…, alors…"), tr("Créer ce réflexe"), "reflexe") { addReflex(it).also { ok -> if (ok) render() } }
        collapsible(tr("Des exemples"), "reflexe:exemples") { Automations.EXAMPLES.forEachIndexed { i, e -> row(R.drawable.ic_bolt, e, "reflexe:exemple$i") { f.setText(e); f.setSelection(e.length) } } }
        collapsible(tr("Tout ce que je sais faire")) { RuleActions.KNOWN.forEach { para("• $it", 15f) } }
        container = page
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(list, lpFull())
        refreshers.add { render() }
    }

    override fun tour() = Tour.REFLEXES

    private fun render() {
        list.removeAllViews()
        container = list
        try {
            val rules = Automations.all(this)
            if (rules.isEmpty()) { emptyState(R.drawable.ill_reflexes, 96, tr("Aucun réflexe pour l'instant.")); return }
            if (!accessibilityEnabled()) section(tr("Tes réflexes sont à l'arrêt"), R.drawable.ic_warning) {
                container.tag = "reflexes:arret"
                para(tr("Ils se déclenchent seulement quand le contrôle de l'écran est activé."), 15f)
                button(tr("Activer le contrôle de l'écran"), primary = true) { openAccessibility() }.icon(R.drawable.ic_accessibility)
            }
            rules.forEach { r ->
                section(Automations.describe(r), R.drawable.ic_bolt) {
                    val action = if (r.act == Automations.Act.COMMAND) RuleActions.parse(this, r.command) else null
                    if (r.act == Automations.Act.COMMAND && action == null)
                        para(tr("Je ne sais pas, ou plus, faire cette action. Supprime ce réflexe et écris-le autrement."), 14f).apply { setTextColor(RUST) }.icon(R.drawable.ic_warning, RUST)
                    if (action != null && RuleActions.needsQuietAccess(this, action)) {
                        para(tr("Android n'a pas encore donné son accord pour changer la sonnerie."), 14f).apply { setTextColor(RUST) }.icon(R.drawable.ic_warning, RUST)
                        button(tr("Donner l'accord")) { open(Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
                    }
                    switch(tr("Actif"), r.enabled) { on -> Automations.setEnabled(this, r.id, on) }.tag = "reflexe:actif${r.id}"
                    button(tr("Supprimer")) {
                        AlertDialog.Builder(this)
                            .setTitle(tr("Supprimer ce réflexe ?"))
                            .setMessage(Automations.describe(r))
                            .setPositiveButton(tr("Supprimer")) { _, _ -> Automations.remove(this, r.id); render() }
                            .setNegativeButton(tr("Annuler"), null)
                            .show()
                    }.icon(R.drawable.ic_delete)
                }
            }
        } finally {
            container = page
        }
    }
}
