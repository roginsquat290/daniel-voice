package com.pasapasdev.guidage

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import java.time.LocalDate
import java.time.LocalDateTime

/** « Réflexes » : en créer un, avec ses mots ou à partir d'une idée ; et ceux qui existent, à changer, à mettre en pause ou à supprimer. */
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
        para(tr("Écris ou dis ce que tu veux, avec tes mots. Tu le relis avant de l'activer."), 15f)
        sendRow(tr("Quand…, alors…"), tr("Créer ce réflexe"), "reflexe") { open(ReflexActivity.said(this, it)); true }
        button(tr("Choisir moi-même")) { open(ReflexActivity.blank(this)) }.icon(R.drawable.ic_list).tag = "reflexe:choisir"
        container = page
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(list, lpFull())
        section(tr("Des idées"), R.drawable.ic_bolt, R.drawable.ill_reflexes) {
            container.tag = "reflexe:idees"
            para(tr("Touche celle qui te plaît. Tu changes ensuite l'heure, le nom ou le texte."), 15f)
            ReflexIdeas.ALL.forEachIndexed { t, theme -> collapsible(theme.name, "reflexe:theme$t", open = t == 0) { theme.ideas.forEachIndexed { i, idea -> row(theme.icon, idea.name, "reflexe:idee$t.$i") { open(ReflexActivity.edit(this, idea.rule)) } } } }
        }
        refreshers.add { render() }
    }

    override fun tour() = Tour.REFLEXES

    private fun render() {
        list.removeAllViews()
        container = list
        try {
            val rules = Automations.all(this)
            if (rules.isEmpty()) return
            if (!accessibilityEnabled()) section(tr("Tes réflexes sont à l'arrêt"), R.drawable.ic_warning) {
                container.tag = "reflexes:arret"
                para(tr("Ils se déclenchent seulement quand le contrôle de l'écran est activé."), 15f)
                button(tr("Activer le contrôle de l'écran"), primary = true) { openAccessibility() }.icon(R.drawable.ic_accessibility)
            }
            rules.forEach { one(it) }
            val on = rules.any { it.enabled }
            button(if (on) tr("Tout mettre en pause") else tr("Tout remettre en marche")) { Automations.enableAll(this, !on); render() }.icon(if (on) R.drawable.ic_stop else R.drawable.ic_play).apply {
                tag = "reflexes:pause"; (layoutParams as LinearLayout.LayoutParams).topMargin = dp(16)
            }
        } finally {
            container = page
        }
    }

    private fun one(r: Automations.Rule) = section(Automations.describe(r), R.drawable.ic_bolt) {
        container.tag = "reflexe:${r.id}"
        val actions = r.actions.map { RuleActions.parse(this, it) }
        if (actions.any { it == null }) para(tr("Je ne sais pas, ou plus, faire cette action. Change-la ou supprime ce réflexe."), 14f).apply { setTextColor(RUST) }.icon(R.drawable.ic_warning, RUST)
        if (actions.any { it != null && RuleActions.needsQuietAccess(this, it) }) {
            para(tr("Android n'a pas encore donné son accord pour changer la sonnerie."), 14f).apply { setTextColor(RUST) }.icon(R.drawable.ic_warning, RUST)
            button(tr("Donner l'accord")) { open(Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
        }
        if (r.enabled) ReflexTime.next(r, LocalDateTime.now())?.takeIf { r.kind == Automations.Kind.TIME }?.let { at ->
            val hour = Automations.clock(ReflexTime.HHMM.format(at))
            val today = LocalDate.now()
            para(
                when (at.toLocalDate()) { today -> tr("Prochaine fois : aujourd'hui à {0}", hour); today.plusDays(1) -> tr("Prochaine fois : demain à {0}", hour); else -> tr("Prochaine fois : {0} à {1}", ReflexTime.dayText(at.toLocalDate()), hour) }, 14f
            ).tag = "reflexe:prochain${r.id}"
        }
        switch(tr("Actif"), r.enabled) { on -> Automations.setEnabled(this, r.id, on); render() }.tag = "reflexe:actif${r.id}"
        button(tr("Changer")) { open(ReflexActivity.edit(this, r)) }.icon(R.drawable.ic_edit).tag = "reflexe:changer${r.id}"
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
