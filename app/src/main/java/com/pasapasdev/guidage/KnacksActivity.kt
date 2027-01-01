package com.pasapasdev.guidage

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout

/** « Tours de main » : montrer une tâche, lui donner un nom, la faire refaire, l'oublier. */
class KnacksActivity : AppScreen() {

    companion object {
        fun intent(ctx: Context) = Intent(ctx, KnacksActivity::class.java)

        /** L'utilisateur vient de finir sa démonstration : il reste à lui donner un nom. */
        fun open(ctx: Context) {
            try {
                ctx.startActivity(intent(ctx).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            } catch (_: Exception) {
            }
        }
    }

    private lateinit var body: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen()
        topBar(Features.KNACKS, tr("Montre-le une fois, je le refais ensuite"), help = true)
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(body, lpFull())
        refreshers.add { render() }
    }

    override fun tour() = when {
        Gestures.seen != null -> Tour.NAMING
        Knacks(this).all().isNotEmpty() && !prefs.seen(Tour.REDO.key) -> Tour.REDO
        else -> Tour.KNACKS
    }

    private fun render() {
        body.removeAllViews()
        container = body
        try {
            Gestures.seen?.let { name(it) } ?: teach()
            val all = Knacks(this).all()
            if (all.isEmpty() && Gestures.seen == null) emptyState(R.drawable.ill_tours_de_main, 96, tr("Aucun tour de main pour l'instant."))
            all.forEach { k ->
                section(k.name.replaceFirstChar { it.uppercaseChar() }, R.drawable.ic_hand) {
                    para(k.summary, 15f)
                    button(tr("Refaire maintenant"), primary = true) {
                        if (ControlService.isRunning) Gestures.replay(this, k) else askForScreen(tr("Pour refaire tes gestes"))
                    }.icon(R.drawable.ic_play).tag = "tour:refaire:${k.name}"
                    button(tr("Oublier")) {
                        AlertDialog.Builder(this).setTitle(tr("Oublier « {0} » ?", k.name)).setMessage(tr("Il faudra me montrer la tâche à nouveau."))
                            .setPositiveButton(tr("Oublier")) { _, _ -> Knacks(this).forget(k.name); render() }
                            .setNegativeButton(tr("Annuler"), null).show()
                    }.icon(R.drawable.ic_delete).tag = "tour:oublier:${k.name}"
                }
            }
        } finally {
            container = page
        }
    }

    private fun teach() = section(tr("Montre-moi une tâche"), R.drawable.ic_eye) {
        para(tr("Touche « Commencer », ouvre l'application et fais ta tâche comme d'habitude, puis touche le bouton en haut de l'écran. Je ne retiens ni mot de passe, ni code, ni numéro de carte."), 15f)
        button(tr("Commencer"), primary = true) { if (!Gestures.watch(this)) askForScreen(tr("Pour retenir tes gestes")) }.icon(R.drawable.ic_hand).tag = "tour:montrer"
    }

    private fun name(seen: Gestures.Seen) = section(tr("J'ai retenu tes gestes"), R.drawable.ic_check) {
        container.tag = "tour:nommer"
        para(seen.steps.mapIndexed { i, s -> "${i + 1}. ${Lang.cap(s.told())}" }.joinToString("\n"), 16f).tag = "tour:gestes"
        if (seen.password) para(tr("Je n'ai pas retenu ce que tu as écrit de secret (mot de passe, code ou numéro de carte) : tu l'écriras toi-même."), 14f).apply { setTextColor(RUST) }.icon(R.drawable.ic_warning, RUST)
        para(tr("Il manque un geste ? Certaines applications ne me laissent pas tout voir. À cet endroit, je te rendrai la main, puis je continuerai."), 14f)
        para(tr("Donne-lui un nom, pour le retrouver :"), 15f)
        sendRow(tr("Ex. : écrire à Marie"), tr("Garder ce tour de main"), "tour:nom") { n ->
            if (!Knacks(this).keep(n, seen.steps)) { toast(tr("Je ne peux pas garder ces gestes sous ce nom. Essaie un autre nom."), true); return@sendRow false }
            Gestures.seen = null
            toast(tr("C'est retenu."))
            render()
            Bubbles.first(this, Tour.REDO)
            true
        }
        button(tr("Ne pas le garder")) { Gestures.seen = null; render() }.icon(R.drawable.ic_close).tag = "tour:jeter"
    }
}
