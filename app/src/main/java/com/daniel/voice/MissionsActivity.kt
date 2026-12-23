package com.daniel.voice

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.LinearLayout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Journal des missions : ce que Daniel a fait à ta place, étape par étape, avec la relecture finale.
 * Sans identifiant : la liste. Avec un identifiant : le détail d'une mission (compte rendu, plan, notes, étapes).
 */
class MissionsActivity : DanielScreen() {

    companion object {
        private const val EXTRA_ID = "mission_id"

        fun intent(ctx: Context, id: Long): Intent = Intent(ctx, MissionsActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .also { if (id > 0) it.putExtra(EXTRA_ID, id) }

        fun open(ctx: Context, id: Long = 0) {
            PhoneActions(ctx).start(intent(ctx, id).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
    }

    private lateinit var list: LinearLayout
    /** La question que Daniel pose en ce moment, en haut de l'écran (hors de la zone reconstruite toutes les 2 s). */
    private lateinit var askBox: LinearLayout
    private val questionWatcher: (Questions.Question?) -> Unit = { ui.post { if (!isDestroyed) renderQuestion() } }
    private var missionId = 0L
    private val main = Handler(Looper.getMainLooper())

    /** Une mission en cours se met à jour toute seule à l'écran. */
    private val ticker = object : Runnable {
        override fun run() {
            if (Missions.all(this@MissionsActivity).any { it.status == Missions.Status.RUNNING }) {
                render(); main.postDelayed(this, 2000)
            }
        }
    }

    override val tour get() = if (missionId > 0) null else Tours.MISSIONS
    override val showsQuestions get() = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        missionId = intent.getLongExtra(EXTRA_ID, 0)
        setupScreen()
        askBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; tag = "question" }
        if (missionId > 0) {
            topBar("Mission", "Le détail de ce que Daniel a fait")
            container.addView(askBox, lpFull())
        } else {
            topBar("Journal des missions", "Ce que Daniel a fait à ta place")
            container.addView(askBox, lpFull())
            para(
                "Confie une longue tâche à Daniel. Il fait un plan, avance seul, te demande ton accord avant d'envoyer, de payer ou de supprimer, puis se relit. " +
                    "Pendant la mission, demande-lui « où en es-tu ».", 14f
            )
        }
        // Le champ « Nouvelle mission » est hors de la zone reconstruite toutes les 2 s : il garde le focus et le texte
        if (missionId <= 0) newMissionSection()
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        container.addView(list, lpFull())
        render()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val id = intent.getLongExtra(EXTRA_ID, 0)
        if (id != missionId) {
            finish(); startActivity(intent)
        }
    }

    override fun onResume() {
        super.onResume()
        if (::list.isInitialized) render()
        Questions.watch(questionWatcher)
        renderQuestion()
        main.removeCallbacks(ticker)
        main.postDelayed(ticker, 2000)
    }

    override fun onPause() {
        super.onPause()
        main.removeCallbacks(ticker)
        Questions.unwatch(questionWatcher)
    }

    private fun renderQuestion() {
        askBox.removeAllViews()
        val q = Questions.current
        askBox.setPadding(0, 0, 0, if (q == null) 0 else dp(14))   // la carte ne touche pas le texte qui la suit
        q ?: return
        val saved = container
        container = askBox
        try {
            section("Daniel te demande", R.drawable.ic_help) {
                if (q.reminder.isNotEmpty()) para(q.reminder)
                para(q.text, 16f)
                if (q.detail.isNotBlank() && !q.text.contains(q.detail)) para(q.detail, 14f).setTextIsSelectable(true)
                // « Non » d'abord, comme sur la carte
                (if (q.yesNo) q.choices.reversed() else q.choices).forEach { c ->
                    button(c, primary = c == "Oui") { if (!Questions.answer(q.id, c)) toast("Cette question n'attend plus de réponse.") }
                }
                if (q.yesNo) para(q.hint(VoiceService.isRunning))
                else {
                    val f = field("Écris ta réponse", "")
                    button("Envoyer la réponse", primary = q.choices.isEmpty()) {
                        val t = f.text.toString().trim()
                        if (t.isEmpty()) toast("Écris d'abord ta réponse.") else Questions.answer(q.id, t)
                    }.icon(R.drawable.ic_send)
                }
            }
        } finally {
            container = saved
        }
    }

    private fun date(t: Long) = SimpleDateFormat("d MMM, HH:mm", Locale.FRANCE).format(Date(t))
    private fun clock(t: Long) = SimpleDateFormat("HH:mm:ss", Locale.FRANCE).format(Date(t))

    private fun render() {
        list.removeAllViews()
        val saved = container
        container = list
        try {
            if (missionId > 0) renderDetail() else renderList()
        } finally {
            container = saved
        }
    }

    /** Aussi au doigt : écrire la mission au lieu de la dire. Construit une seule fois (jamais par render()). */
    private fun newMissionSection() {
        section("Nouvelle mission", R.drawable.ic_edit) {
            container.tag = "missions_nouvelle"
            val f = field("Ex. : retrouve mes factures du mois et fais-m'en un récapitulatif", "").apply {
                tag = "missions_nouvelle:champ"
                contentDescription = "Tâche à confier à Daniel"
                isSingleLine = false; maxLines = 4
            }
            button("Lancer la mission", primary = true) {
                sendMission(f.text.toString()) {
                    f.setText("")
                    main.postDelayed({ render() }, 800)
                    main.removeCallbacks(ticker)
                    main.postDelayed(ticker, 2000)
                }
            }.icon(R.drawable.ic_play).apply { tag = "missions_nouvelle:lancer" }
        }
    }

    private fun renderList() {
        val all = Missions.all(this)
        if (all.isEmpty()) {
            emptyState(R.drawable.ill_journal_vide, 104, "Le journal est vide pour l'instant. Tes missions apparaîtront ici.").tag = "missions_journal"; return
        }
        all.forEachIndexed { i, m ->
            val kind = if (m.mission) "Mission" else "Tâche"
            section(m.goal.take(90), R.drawable.ic_history) {
                para("$kind ${m.status.label.lowercase()} · ${date(m.started)} · ${Missions.duration(m)}", 13f)
                Missions.checkText(m).takeIf { it.isNotBlank() }?.let { para(it, 13f) }
                m.acts?.takeIf { it.isNotEmpty() }?.let { para("Fait avec ton accord : ${it.size} geste${if (it.size > 1) "s" else ""} sensible${if (it.size > 1) "s" else ""}", 13f) }
                if (m.status == Missions.Status.RUNNING) {
                    if (m.plan.isNotEmpty()) para("Plan en ${m.plan.size} parties : ${m.plan.joinToString(", ").take(160)}", 13f)
                    m.steps.lastOrNull()?.let { para("Dernière étape : ${it.text}", 13.5f) }
                    stopButton()
                }
                if (m.report.isNotBlank()) para(m.report.take(220) + if (m.report.length > 220) "…" else "", 14f)
                button("Voir le détail") { open(this, m.id) }.icon(R.drawable.ic_chevron_right)
            }.also { if (i == 0) it.tag = "missions_journal" }
        }
        section("Journal", R.drawable.ic_history) {
            button("Effacer le journal") {
                AlertDialog.Builder(this)
                    .setTitle("Effacer le journal ?")
                    .setMessage("Les comptes rendus des missions seront effacés. Les missions en cours continuent.")
                    .setPositiveButton("Effacer") { _, _ ->
                        val running = Missions.all(this).filter { it.status == Missions.Status.RUNNING }
                        Missions.clear(this); running.forEach { Missions.save(this, it) }; render()
                    }
                    .setNegativeButton("Annuler", null)
                    .show()
            }.icon(R.drawable.ic_delete)
        }
    }

    private fun stopButton() = button("Arrêter la mission") {
        sendToDaniel("stop", feedback = "Daniel s'arrête")
        main.postDelayed({ render() }, 800)
    }.icon(R.drawable.ic_stop).apply { tag = "missions_arreter" }

    private fun renderDetail() {
        val m = Missions.get(this, missionId)
        if (m == null) {
            para("Cette mission n'est plus dans le journal.", 14f); return
        }
        section(m.goal, R.drawable.ic_history) {
            para("${if (m.mission) "Mission" else "Tâche"} ${m.status.label.lowercase()} · ${date(m.started)} · ${Missions.duration(m)}", 13f)
            Missions.checkText(m).takeIf { it.isNotBlank() }?.let { para(it, 13f) }
            if (m.status == Missions.Status.RUNNING) stopButton()
        }
        Missions.actLines(m).takeIf { it.isNotEmpty() }?.let { lines ->
            section("Fait avec ton accord", R.drawable.ic_shield) {
                container.tag = "mission_accords"
                lines.forEach { para(it, 15f) }
            }
        }
        if (m.report.isNotBlank()) section("Compte rendu", R.drawable.ic_document) {
            para(m.report, 15f).setTextIsSelectable(true)
            button("Copier") {
                (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Compte rendu", m.report))
                toast("Compte rendu copié")
            }.icon(R.drawable.ic_copy)
            button("Partager") {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, m.goal)
                    .putExtra(Intent.EXTRA_TEXT, "${m.goal}\n\n${m.report}")
                open(Intent.createChooser(send, "Partager le compte rendu"))
            }.icon(R.drawable.ic_share)
        }
        if (m.plan.isNotEmpty()) section("Plan", R.drawable.ic_notes) {
            m.plan.forEachIndexed { i, p -> para("${i + 1}. $p", 14f) }
        }
        if (m.notes.isNotEmpty()) section("Ce que Daniel a noté", R.drawable.ic_edit) {
            m.notes.forEach { para("· $it", 14f) }
        }
        section("Étapes (${m.steps.size})", R.drawable.ic_history) {
            if (m.steps.isEmpty()) para("Aucune étape enregistrée.", 13f)
            val show = { s: Missions.Step -> para("${clock(s.time)}  ${s.text}${if (s.ok) "" else " (échec)"}", 13f).let { } }
            if (m.steps.size <= 12) m.steps.forEach(show)
            else {
                m.steps.takeLast(8).forEach(show)
                collapsible("Voir les ${m.steps.size - 8} premières étapes") { m.steps.dropLast(8).forEach(show) }
            }
        }
        if (m.status != Missions.Status.RUNNING) section("Cette mission", R.drawable.ic_delete) {
            button("Retirer du journal") {
                AlertDialog.Builder(this)
                    .setTitle("Retirer du journal ?")
                    .setMessage("Le compte rendu de cette mission sera effacé.")
                    .setPositiveButton("Retirer") { _, _ -> Missions.remove(this, m.id); finish() }
                    .setNegativeButton("Annuler", null)
                    .show()
            }.icon(R.drawable.ic_delete)
        }
    }
}
