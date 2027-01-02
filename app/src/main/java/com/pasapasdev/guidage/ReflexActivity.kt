package com.pasapasdev.guidage

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.text.format.DateFormat
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.pasapasdev.guidage.Automations.Kind
import com.pasapasdev.guidage.RuleActions.Blank
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.DayOfWeek
import java.time.format.TextStyle

/**
 * Un réflexe avant qu'il marche : Guidâge dit ce qu'il a compris, la personne relit, change d'une touche ce qui ne va pas, puis l'active. Rien
 * n'est enregistré avant. Une phrase qu'il ne comprend pas seul part à l'IA, si la personne l'a permis ([ReflexAi]) ; tout peut aussi se
 * choisir dans des listes, sans rien écrire et sans IA.
 */
class ReflexActivity : AppScreen() {

    companion object {
        private const val PHRASE = "phrase"
        private const val RULE = "reflexe"
        private const val CONTACT = 4300
        private const val MOST_PHRASE = 300
        /** Au-delà, un bouton par heure ne se lit plus. */
        private const val MOST_BUTTONS = 8

        /** Ce que la personne vient d'écrire ou de dire. */
        fun said(ctx: Context, phrase: String): Intent = Intent(ctx, ReflexActivity::class.java).putExtra(PHRASE, phrase)
        /** Un réflexe à relire : une idée, ou l'un des siens à changer. */
        fun edit(ctx: Context, r: Automations.Rule): Intent = Intent(ctx, ReflexActivity::class.java).putExtra(RULE, "${Automations.toJson(r)}")
        /** Tout choisir dans les listes. */
        fun blank(ctx: Context): Intent = edit(ctx, Automations.someday(listOf("")))

        /** Oublier de l'éteindre est grave : il ne faut pas compter sur un seul rappel. */
        private val DANGER = Regex("\\b(?:four|gaz|gaziniere|plaques?|cuisson|cuisiniere|fer a repasser|bougies?|oven|stove|gas|burners?|iron|candles?)\\b")
    }

    /** Ce que montre l'écran. */
    private enum class Step { ALLOW, THINKING, QUESTION, DRAFT, LOST, DONE }

    private var step = Step.LOST
    private var said = ReflexAi.Said("")
    private var rule = Automations.someday(listOf(""))
    /** Ce qu'il faut savoir de ce brouillon : pourquoi il n'est pas tout à fait ce qui était demandé. */
    private var note = ""
    private var byAi = false
    private var question = ReflexAi.Reply.Question("", emptyList())
    /** Pourquoi il n'y a pas de brouillon. */
    private var why = ""
    /** Ce que Guidâge propose de montrer à la place. */
    private var instead = ""
    private var asking: ReflexAi.Asking? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) { restore(savedInstanceState); if (step == Step.THINKING) think() else build(); return }
        said = ReflexAi.Said(intent.getStringExtra(PHRASE).orEmpty().trim().take(MOST_PHRASE))
        val given = intent.getStringExtra(RULE)?.let { Automations.fromJson(JSONObject(it)) }
        if (given != null) draft(given) else understand()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("etape", step.name); outState.putString(PHRASE, said.phrase); outState.putString(RULE, "${Automations.toJson(rule)}")
        outState.putStringArray("reponses", said.answers.flatMap { listOf(it.first, it.second) }.toTypedArray())
        outState.putString("note", note); outState.putString("pourquoi", why); outState.putString("plutot", instead); outState.putBoolean("ia", byAi)
        outState.putString("question", question.text); outState.putStringArray("choix", question.choices.toTypedArray())
    }

    private fun restore(b: Bundle) {
        step = Step.valueOf(b.getString("etape")!!)
        said = ReflexAi.Said(b.getString(PHRASE)!!, b.getStringArray("reponses")!!.toList().chunked(2).map { it[0] to it[1] })
        rule = Automations.fromJson(JSONObject(b.getString(RULE)!!)) ?: rule
        note = b.getString("note")!!; why = b.getString("pourquoi")!!; instead = b.getString("plutot")!!; byAi = b.getBoolean("ia")
        question = ReflexAi.Reply.Question(b.getString("question")!!, b.getStringArray("choix")!!.toList())
    }

    override fun onResume() {
        super.onResume()
        // L'IA vient d'être ajoutée : la phrase qui l'attendait repart
        if (step == Step.LOST && waited && ReflexAi.ready(this, said)) { waited = false; understand() }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) asking?.let { ReflexAi.stop(it) }
    }

    override fun tour() = if (step == Step.DRAFT) Tour.DRAFT else null

    // ------------------------------------------------------------------ comprendre

    /** Partie ajouter l'IA, pour cette phrase. */
    private var waited = false

    private fun understand() {
        note = ""; byAi = false
        val r = Automations.read(said.phrase)
        val reminder = r != null && !RuleActions.orders(r.shown)
        when {
            said.phrase.isEmpty() -> draft(Automations.someday(listOf("")))
            Automations.wakes(said.phrase) -> lost(tr("Pour te réveiller, l'horloge de ton téléphone est plus sûre qu'un réflexe. Je te montre comment faire ?"), instead = tr("Mettre un réveil"))
            r != null && r.actions.none { RuleActions.blank(it) == null && RuleActions.parse(this, it) == null } -> { if (r.kind == Kind.TIME && r.actions.any { a -> ReflexTime.vague(a) }) note = UNSURE; draft(r) }
            // « Tous les jours à 8 h, mes gouttes » : ce n'est pas un ordre, c'est à rappeler
            reminder && !ReflexTime.vague(r!!.shown) -> remind(r)
            ReflexAi.ready(this, said) -> if (prefs.reflexAi) think() else go(Step.ALLOW)
            reminder -> { note = UNSURE; remind(r!!) }
            // Le moment est compris, pas ce qu'il faut faire : il ne reste que cela à choisir
            r != null -> { note = tr("J'ai compris la condition, pas l'action « {0} ».", r.shown); draft(r.doing(listOf(""))) }
            ReflexAi.private(this, said) -> lost(PRIVATE)
            else -> lost(tr("Je n'ai pas compris cette phrase."))
        }
    }

    private fun remind(r: Automations.Rule) = draft(r.doing(listOf(RuleActions.SHOW + Lang.cap(r.shown)), said.phrase))

    /** « Les débuts de semaine » est resté dans le texte : le jour n'est peut-être pas le bon. */
    private val UNSURE get() = tr("Vérifie bien le jour et l'heure : je ne suis pas sûr d'avoir tout compris.")
    private val PRIVATE get() = tr("Ta phrase parle de santé, d'argent ou d'un mot de passe : je ne l'envoie pas à l'IA. Choisis toi-même, je t'accompagne.")

    private fun think() {
        go(Step.THINKING)
        asking = ReflexAi.ask(this, said) { a -> if (!isDestroyed && step == Step.THINKING) heard(a) }
    }

    private fun heard(a: ReflexAi.Asking) {
        when (val r = a.reply) {
            is ReflexAi.Reply.Draft -> { byAi = true; note = r.note; draft(r.rule) }
            is ReflexAi.Reply.Question -> if (said.answers.size >= ReflexAi.MOST_QUESTIONS) lost(tr("Je n'ai pas compris cette phrase.")) else { question = r; go(Step.QUESTION); Say.aloud(this, r.text) }
            is ReflexAi.Reply.No -> lost(r.why, ai = true)
            null -> lost(a.error?.trim()?.trimEnd('.')?.let { tr("L'IA n'a pas répondu : {0}.", it) } ?: AnswerAi.FAILED)
        }
    }

    private fun answer(a: String) {
        said = said.copy(answers = said.answers + (question.text to a))
        if (ReflexAi.ready(this, said)) think() else lost(PRIVATE)
    }

    private fun lost(reason: String, ai: Boolean = false, instead: String = "") { why = reason; byAi = ai; this.instead = instead; go(Step.LOST); Say.aloud(this, reason) }

    private fun draft(r: Automations.Rule) { rule = r; go(Step.DRAFT); Say.aloud(this, TextUtil.aloud(r.takeIf { it.blanks.isEmpty() }?.let { Automations.describe(it) } ?: return)) }

    /** « Ce n'est pas ça » : l'IA essaie à son tour. Si c'était elle, ou si elle n'est pas là, la phrase se réécrit. */
    private fun wrong() {
        val mine = !byAi
        note = ""
        if (mine && ReflexAi.ready(this, said)) { if (prefs.reflexAi) think() else go(Step.ALLOW) } else lost(tr("D'accord. Écris-le autrement, ou choisis toi-même."))
    }

    // ------------------------------------------------------------------ l'écran

    private fun go(to: Step) { step = to; build() }

    private lateinit var main: Button

    private fun build() {
        refreshers.clear()
        main = newButton("", primary = true).apply { big(); tag = "reflexe:activer"; setOnClickListener { left()?.let { fix(it) } ?: activate() } }
        setupScreen(if (step != Step.DRAFT) null else LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(CARD)
            addView(View(context).apply { setBackgroundColor(STROKE) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)))
            addView(main, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(16), dp(10), dp(16), dp(12)) })
        })
        fill()
        refreshAll()
        tour()?.let { Bubbles.first(this, it) }
    }

    /** Refait la page sans la faire défiler. */
    private fun fill() {
        // Un champ retiré ne doit pas donner la main au suivant : le clavier s'ouvrirait
        page.isFocusableInTouchMode = true
        page.requestFocus()
        page.removeAllViews()
        refreshers.clear()
        container = page
        when (step) {
            Step.ALLOW -> allow()
            Step.THINKING -> thinking()
            Step.QUESTION -> ask()
            Step.DRAFT -> draft()
            Step.LOST -> lost()
            Step.DONE -> done()
        }
    }

    private fun box(tag: String = "", body: () -> Unit) {
        val before = container
        val c = card().also { it.tag = tag; before.addView(it) }
        container = c
        try { body() } finally { container = before }
    }

    private fun large(t: String) = para(t, 19f).apply { setTextColor(INK) }

    /** Ce que la personne a écrit, pour qu'elle s'y retrouve. */
    private fun yours() { if (said.phrase.isNotEmpty()) para(tr("Tu as écrit : « {0} »", said.phrase), 15f) }

    /** Écrit par l'IA, et de quoi le signaler. */
    private fun signed(text: String) {
        val by = tr("Réponse de Gemini, une IA : elle peut se tromper.")
        if (AiReportActivity.available) container.addView(reportLink(by + " " + tr("La signaler"), text).apply { tag = "reflexe:signaler" }, lpFull()) else para(by, 13f).tag = "reflexe:auteur"
    }

    private fun myself(primary: Boolean) {
        button(tr("Choisir moi-même"), primary) { note = ""; byAi = false; said = ReflexAi.Said(""); draft(Automations.someday(listOf(""))) }.icon(R.drawable.ic_list).tag = "reflexe:choisir"
    }

    private fun allow() {
        topBar(tr("Ton réflexe"))
        box("reflexe:accord") {
            large(tr("Je n'ai pas compris tout seul. Je peux demander à l'IA."))
            yours()
            para(tr("J'envoie cette phrase, la date et ta langue à l'IA de Google, comme pour tes questions. Ni tes messages, ni tes contacts. Elle prépare le réflexe, tu le relis, puis elle n'y touche plus."), 16f)
            button(tr("Oui, demander à l'IA"), primary = true) { prefs.reflexAi = true; think() }.icon(R.drawable.ic_ai).apply { big(); tag = "reflexe:ia_oui" }
            myself(false)
        }
    }

    private fun thinking() {
        topBar(tr("Ton réflexe"))
        box("reflexe:attente") {
            large(AnswerAi.THINKING)
            yours()
            button(tr("Arrêter")) { asking?.let { ReflexAi.stop(it) }; lost(tr("D'accord. Écris-le autrement, ou choisis toi-même.")) }.icon(R.drawable.ic_stop).tag = "reflexe:arreter"
        }
    }

    private fun ask() {
        topBar(tr("Une précision"))
        box("reflexe:question") {
            large(question.text)
            question.choices.forEachIndexed { i, c -> row(R.drawable.ic_hand, c, "reflexe:choix$i") { answer(c) } }
            sendRow(tr("Ta réponse…"), tr("Répondre"), "reponse") { answer(it); true }
            signed((listOf(question.text) + question.choices).joinToString("\n"))
        }
        myself(false)
    }

    private fun lost() {
        topBar(tr("Ton réflexe"))
        box("reflexe:perdu") {
            large(why)
            if (byAi) signed(why)
            if (instead.isNotEmpty()) button(tr("Me montrer comment faire"), primary = true) { askHow(instead) }.icon(R.drawable.ic_hand).apply { big(); tag = "reflexe:montrer" }
            sendRow(tr("Quand…, alors…"), tr("Créer ce réflexe"), "reflexe") { said = ReflexAi.Said(it.take(MOST_PHRASE)); understand(); false }.setText(said.phrase)
            myself(primary = instead.isEmpty())
            if (!AiRouter.ready(this) && !ReflexAi.private(this, said)) {
                para(tr("Avec l'IA, je comprends presque toutes les phrases."), 15f)
                button(IncludedAi.add) { waited = true; open(AiSetupActivity.intent(this)) }.icon(R.drawable.ic_ai).tag = "reflexe:ajouter_ia"
            }
        }
        section(tr("Des exemples"), R.drawable.ic_bolt) { Automations.EXAMPLES.forEachIndexed { i, e -> row(R.drawable.ic_bolt, e, "reflexe:exemple$i") { said = ReflexAi.Said(e); understand() } } }
    }

    // ------------------------------------------------------------------ relire et corriger

    private lateinit var text: TextView
    private lateinit var hints: LinearLayout

    private fun draft() {
        topBar(if (rule.id == 0L) tr("Ton réflexe") else tr("Changer ce réflexe"), tr("Relis-le avant de l'activer"), help = true)
        box("reflexe:compris") {
            title(if (said.phrase.isEmpty()) tr("Voici ce que je ferai :") else tr("Voici ce que j'ai compris :")).setPadding(0, 0, 0, dp(4))
            text = large("").apply { tag = "reflexe:texte" }
            if (note.isNotEmpty()) para(note, 15f).icon(R.drawable.ic_warning, RUST).tag = "reflexe:note"
            hints = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also { container.addView(it, lpFull()) }
            if (byAi) signed(listOf(Automations.describe(rule), note).filter { it.isNotEmpty() }.joinToString("\n"))
            if (said.phrase.isNotEmpty()) button(tr("Ce n'est pas ça")) { wrong() }.tag = "reflexe:non"
        }
        moment()
        actions()
        refreshers.add(::refresh)
    }

    /** La phrase, ses avertissements et le bouton suivent chaque changement. */
    private fun refresh() {
        text.text = Automations.describe(rule)
        hints.removeAllViews()
        val before = container
        container = hints
        for (h in hints()) para(h, 14f).icon(R.drawable.ic_help, SOFT)
        container = before
        main.text = when (left()) {
            null -> if (rule.id == 0L) tr("Oui, l'activer") else tr("Enregistrer")
            Blank.HOUR -> tr("Choisir l'heure")
            Blank.DATE -> tr("Choisir la date")
            Blank.NAME -> tr("Choisir la personne")
            Blank.APP, Blank.OPENED -> tr("Choisir l'appli")
            Blank.WORD -> tr("Écrire le mot attendu")
            Blank.TEXT -> tr("Écrire le texte")
            Blank.KNACK -> tr("Choisir le tour de main")
            Blank.ACTION -> tr("Choisir ce que je fais")
        }
    }

    private fun hints(): List<String> {
        val all = rule.actions.map { a -> RuleActions.WORDS.firstOrNull { a.startsWith(it) }?.let { a.removePrefix(it) }.orEmpty() }
        return listOfNotNull(
            if (rule.kind != Kind.TIME) null else if (all.any { ReflexAi.health(it) }) tr("Ce rappel peut avoir quelques minutes de retard, ou manquer si le téléphone est éteint. Il ne remplace pas l'avis de ton médecin.")
                else if (all.any { DANGER.containsMatchIn(Folded(it).text) }) tr("Ce rappel peut avoir quelques minutes de retard, ou manquer si le téléphone est éteint. Mets aussi un minuteur.") else null,
            if (prefs.speakReplies && (RuleActions.READ in rule.actions || all.any { it.isNotBlank() })) tr("Je le dis à voix haute, même si le téléphone est verrouillé.") else null
        )
    }

    /** Ce qu'il reste à choisir : ce qui manque, ou une appli et un tour de main que le téléphone n'a pas. */
    private fun left(): Blank? = rule.blanks.firstOrNull() ?: rule.actions.firstOrNull { RuleActions.parse(this, it) == null }?.let {
        when { it.startsWith(RuleActions.OPENS) -> Blank.OPENED; it.startsWith(RuleActions.REDOES) -> Blank.KNACK; else -> Blank.ACTION }
    }

    /** Mène au prochain choix. */
    private fun fix(b: Blank) {
        val i = rule.actions.indexOfFirst { RuleActions.blank(it) != null }.let { if (it >= 0) it else rule.actions.indexOfFirst { a -> RuleActions.parse(this, a) == null } }.coerceAtLeast(0)
        when (b) {
            Blank.HOUR -> pickHour(null) { change(rule.copy(param = it)) }
            Blank.DATE -> pickDate()
            Blank.NAME -> write("reflexe:nom")
            Blank.WORD -> write("reflexe:mot")
            Blank.TEXT -> write("reflexe:dire$i")
            Blank.APP -> pickApp { change(rule.copy(param = it)) }
            Blank.OPENED -> pickApp { set(i, RuleActions.OPENS + it) }
            Blank.KNACK -> pickKnack(i)
            Blank.ACTION -> pickAction(i)
        }
    }

    /** Ouvre le clavier sur ce champ, à l'endroit à compléter. */
    private fun write(tag: String) {
        val f = page.findViewWithTag<EditText>(tag) ?: return
        f.requestFocus()
        val hole = f.text.indexOf(RuleActions.HOLE)
        if (hole >= 0) f.setSelection(hole, hole + RuleActions.HOLE.length) else f.setSelection(f.length())
        f.post { getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(f, 0) }
    }

    private fun change(r: Automations.Rule) { rule = r; fill(); refreshAll() }
    private fun set(i: Int, command: String) = change(with(i, command))
    private fun with(i: Int, command: String) = rule.doing(rule.actions.toMutableList().also { it[i] = command })

    /** Un champ à compléter : la phrase du haut suit, sans que la page bouge. */
    private fun written(label: String, hint: String, value: String, tag: String, onChange: (String) -> Unit) {
        title(label)
        field(hint, value).apply {
            this.tag = tag; contentDescription = label; textSize = 17f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable) { onChange(s.toString().trim()); refresh() }
            })
        }
    }

    private fun list(title: String, names: List<String>, onPick: (Int) -> Unit) {
        AlertDialog.Builder(this).setTitle(title).setItems(names.toTypedArray()) { _, i -> onPick(i) }.setNegativeButton(tr("Annuler"), null).show()
    }

    // ------------------------------------------------------------------ quand

    private var limited = false

    private fun moment() = section(tr("Quand"), R.drawable.ic_bolt) {
        container.tag = "reflexe:quand"
        row(R.drawable.ic_edit, Automations.PICKS.first { it.kind == rule.kind }.name, "reflexe:moment") { pickMoment() }
        when (rule.kind) {
            Kind.TIME -> { hours(); days() }
            Kind.MESSAGE_FROM, Kind.MISSED_CALL -> person()
            Kind.APP_NOTIFICATION, Kind.APP_OPENED -> app(rule.param, "reflexe:appli") { change(rule.copy(param = it)) }
            Kind.KEYWORD -> written(tr("Le mot attendu dans le message"), tr("Ex. : colis"), rule.param, "reflexe:mot") { rule = rule.copy(param = it) }
            Kind.BATTERY_LOW, Kind.BATTERY_ABOVE -> level(rule.param.toIntOrNull() ?: 20, 5..95, "reflexe:niveau") { change(rule.copy(param = "$it")) }
            else -> {}
        }
        if (rule.kind != Kind.TIME) collapsible(tr("Seulement certains jours ou à certaines heures"), "reflexe:limites", limited || rule.days.isNotEmpty() || rule.from.isNotEmpty(), { limited = it }) { days(); window() }
    }

    private fun pickMoment() = list(tr("Quand ?"), Automations.PICKS.map { it.name }) { i ->
        val p = Automations.PICKS[i]
        if (p.kind == rule.kind) return@list
        // Il n'y a plus de message à lire : Guidâge prévient
        val todo = if (p.kind.hears) rule.actions else rule.actions.map { if (it == RuleActions.READ) RuleActions.NOTIFY else it }.distinct()
        change(rule.copy(kind = p.kind, param = p.param, date = "", from = "", to = "").doing(todo))
        left()?.let { if (it == Blank.HOUR || it == Blank.APP) fix(it) }
    }

    private fun hours() {
        val all = ReflexTime.hours(rule.param)
        title(tr("À quelle heure ?"))
        fun keep(l: List<LocalTime>) = l.distinct().sorted().joinToString(" ") { ReflexTime.HHMM.format(it) }
        if (all.size > MOST_BUTTONS) {
            para(Lang.cap(ReflexTime.text(rule).substringAfter(", ")), 16f).setTextColor(INK)
            button(tr("Choisir d'autres heures")) { pickHour(all.first()) { change(rule.copy(param = it)) } }.tag = "reflexe:heures"
            return
        }
        all.chunked(if (Letters.on(this).resources.configuration.fontScale > 1.3f) 2 else 3).forEach { line ->
            chips(line.map { Automations.clock(ReflexTime.HHMM.format(it)) }, line.size, "reflexe:heure${all.indexOf(line[0])}_", { true }) { i ->
                val at = line[i]
                pickHour(at, if (all.size < 2) null else { -> change(rule.copy(param = keep(all - at))) }) { change(rule.copy(param = keep(all - at + LocalTime.parse(it)))) }
            }
        }
        if (all.size < MOST_BUTTONS) button(if (all.isEmpty()) tr("Choisir l'heure") else tr("Ajouter une heure")) { pickHour(null) { change(rule.copy(param = keep(all + LocalTime.parse(it)))) } }.tag = "reflexe:heure+"
    }

    /** L'horloge du téléphone, la même que pour un réveil. */
    private fun pickHour(at: LocalTime?, remove: (() -> Unit)? = null, title: String = tr("À quelle heure ?"), onPick: (String) -> Unit) {
        val from = at ?: LocalTime.of(9, 0)
        TimePickerDialog(this, { _, h, m -> onPick("%02d:%02d".format(h, m)) }, from.hour, from.minute, Lang.french || DateFormat.is24HourFormat(this)).apply {
            setTitle(title)
            if (remove != null) setButton(DialogInterface.BUTTON_NEUTRAL, tr("Retirer cette heure")) { _, _ -> remove() }
        }.show()
    }

    private fun days() {
        title(tr("Quels jours ?"))
        if (rule.date.isNotEmpty()) {
            val spaced = ReflexTime.spaced(rule.date)
            if (spaced != null) para(ReflexTime.daysText(emptySet(), rule.date), 16f).setTextColor(INK)
            button(if (spaced == null) ReflexTime.daysText(emptySet(), rule.date) else Lang.cap(ReflexTime.sinceText(spaced.first))) { pickDate() }.icon(R.drawable.ic_edit).tag = "reflexe:date"
            button(tr("Plutôt certains jours de la semaine")) { change(rule.copy(date = "")) }.tag = "reflexe:semaine"
            return
        }
        chips(listOf(tr("Tous les jours")), 1, "reflexe:toujours", { rule.days.isEmpty() }) { change(rule.copy(days = emptySet())) }
        val names = (1..7).map { Lang.cap(DayOfWeek.of(it).getDisplayName(TextStyle.SHORT, Lang.locale)) }
        chips(names, if (Letters.on(this).resources.configuration.fontScale > 1.3f) 3 else 4, "reflexe:jour", { it + 1 in rule.days }) { i ->
            val next = if (i + 1 in rule.days) rule.days - (i + 1) else rule.days + (i + 1)
            change(rule.copy(days = if (next == ReflexTime.EVERY_DAY) emptySet() else next))
        }
        if (rule.kind == Kind.TIME) button(tr("Une seule fois, ou autrement")) { pickRhythm() }.tag = "reflexe:une_fois"
    }

    /** Tout ce qui n'est pas « certains jours de la semaine ». */
    private fun pickRhythm() {
        val today = LocalDate.now()
        val all = listOf(
            tr("Une seule fois, à une date") to ReflexTime.SOME_DAY, tr("Un jour sur deux") to ReflexTime.spaced(today, 2), tr("Une semaine sur deux") to ReflexTime.spaced(today, 14),
            tr("Chaque mois, le même jour") to ReflexTime.SOME_MONTHLY, tr("Chaque année, à la même date") to ReflexTime.SOME_YEARLY
        )
        list(tr("Quels jours ?"), all.map { it.first }) { i -> change(rule.copy(date = all[i].second, days = emptySet())); pickDate() }
    }

    private fun pickDate() {
        val like = rule.date
        fun keep(d: LocalDate) = change(rule.copy(date = ReflexTime.spaced(like)?.let { ReflexTime.spaced(d, it.second) } ?: ReflexTime.dated(d, like)))
        if (like.length == 2) { list(tr("Quel jour du mois ?"), (1..31).map { "$it" }) { i -> keep(LocalDate.of(2028, 1, i + 1)) }; return }
        val today = LocalDate.now()
        val from = if (like.startsWith("?")) today else if (like.length == 5) LocalDate.parse("2028-$like").withYear(today.year) else LocalDate.parse(like.take(10))
        DatePickerDialog(this, { _, y, m, d -> keep(LocalDate.of(y, m + 1, d)) }, from.year, from.monthValue - 1, from.dayOfMonth).apply {
            if (like.length > 5) datePicker.minDate = System.currentTimeMillis() - 1_000
        }.show()
    }

    /** Un réflexe peut se taire la nuit, ou ne marcher que l'après-midi. */
    private fun window() {
        title(tr("À quelles heures ?"))
        val limits = rule.from.isNotEmpty() && rule.to.isNotEmpty()
        chips(listOf(tr("À toute heure")), 1, "reflexe:sans_heures", { !limits }) { change(rule.copy(from = "", to = "")) }
        button(if (limits) Lang.cap(tr("entre {0} et {1}", Automations.clock(rule.from), Automations.clock(rule.to))) else tr("Entre deux heures")) {
            pickHour(ReflexTime.hours(rule.from).firstOrNull(), title = tr("À partir de quelle heure ?")) { a ->
                pickHour(ReflexTime.hours(rule.to).firstOrNull() ?: LocalTime.of(20, 0), title = tr("Jusqu'à quelle heure ?")) { b -> change(rule.copy(from = a, to = b)) }
            }
        }.tag = "reflexe:entre"
    }

    /** Le nom à relire, avec ses majuscules. « Ma fille » n'en est pas encore un. */
    private fun named() = if (Automations.unnamed(rule)) Lang.cap(rule.param) else Automations.cap(rule.param)

    private fun person() {
        val call = rule.kind == Kind.MISSED_CALL
        written(if (call) tr("L'appel de qui ? Laisse vide pour tout le monde.") else tr("Son nom, comme dans ton téléphone"), tr("Ex. : Marie Martin"), named(), "reflexe:nom") { rule = rule.copy(param = it) }
        button(tr("Choisir dans mes contacts")) {
            try { @Suppress("DEPRECATION") startActivityForResult(Intent(Intent.ACTION_PICK, ContactsContract.Contacts.CONTENT_URI), CONTACT) } catch (_: Exception) { toast(tr("Les contacts ne s'ouvrent pas sur ce téléphone. Écris son nom."), true) }
        }.icon(R.drawable.ic_people).tag = "reflexe:contacts"
    }

    /** Le contact choisi : Android ne laisse lire que celui-là, sans autorisation. Son nom reste sur le téléphone. */
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != CONTACT || resultCode != RESULT_OK) return
        val name = try { data?.data?.let { u -> contentResolver.query(u, arrayOf(ContactsContract.Contacts.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } } } catch (_: Exception) { null }
        if (name.isNullOrBlank()) toast(tr("Ce contact n'a pas de nom. Écris-le."), true) else change(rule.copy(param = name.trim()))
    }

    private fun app(now: String, tag: String, onPick: (String) -> Unit) {
        button(now.ifBlank { tr("Choisir l'appli") }, primary = now.isBlank()) { pickApp(onPick) }.icon(R.drawable.ic_apps).tag = tag
        if (now.isNotBlank() && AppLauncher(this).find(now) == null) para(tr("Je ne trouve pas cette appli sur ton téléphone."), 14f).apply { setTextColor(RUST) }.icon(R.drawable.ic_warning, RUST)
    }

    private fun pickApp(onPick: (String) -> Unit) = InstalledApps.of(this).all().map { it.label }.distinct().let { all -> list(tr("Quelle appli ?"), all) { onPick(all[it]) } }

    private fun level(now: Int, range: IntRange, tag: String, onPick: (Int) -> Unit) {
        val all = (range step 5).filter { it % 10 == 0 || range.first > 0 && it < 30 }
        button(tr("{0}\u00A0%", now)) { list(tr("Quel niveau ?"), all.map { tr("{0}\u00A0%", it) }) { onPick(all[it]) } }.icon(R.drawable.ic_edit).tag = tag
    }

    // ------------------------------------------------------------------ quoi faire

    private fun actions() = section(tr("Ce que je fais"), R.drawable.ic_hand) {
        container.tag = "reflexe:quoi"
        rule.actions.forEachIndexed { i, c ->
            row(R.drawable.ic_edit, if (c.isBlank()) tr("Choisir ce que je fais") else RuleActions.pick(c)?.name ?: RuleActions.say(c)?.let { Lang.cap(it) } ?: rule.shown, "reflexe:action$i") { pickAction(i) }
            val word = RuleActions.WORDS.firstOrNull { c.startsWith(it) }
            when {
                word != null -> written(
                    when (word) { RuleActions.SHOW -> tr("Le texte du rappel"); RuleActions.SAY -> tr("La phrase à dire"); else -> tr("Ce que je propose de te montrer") },
                    if (word == RuleActions.GUIDANCE) tr("Ex. : appeler Paul en vidéo") else tr("Ex. : arroser les plantes"), c.removePrefix(word), "reflexe:dire$i"
                ) { rule = with(i, word + it) }
                c.startsWith(RuleActions.OPENS.trim()) -> app(c.removePrefix(RuleActions.OPENS.trim()).trim(), "reflexe:ouvrir$i") { set(i, RuleActions.OPENS + it) }
                c.startsWith(RuleActions.REDOES) -> button(c.removePrefix(RuleActions.REDOES).ifBlank { tr("Choisir le tour de main") }) { pickKnack(i) }.icon(R.drawable.ic_hand).tag = "reflexe:tour$i"
                c.startsWith(RuleActions.LOUD) || c.startsWith(RuleActions.LOUD_RING) -> c.takeLastWhile { it.isDigit() }.toIntOrNull()?.let { n -> level(n, 0..100, "reflexe:fort$i") { set(i, c.trimEnd { it.isDigit() } + it) } }
            }
            if (rule.actions.size > 1) button(tr("Retirer")) { change(rule.doing(rule.actions.filterIndexed { j, _ -> j != i })) }.icon(R.drawable.ic_delete).tag = "reflexe:retirer$i"
        }
        if (rule.actions.size < Automations.MOST_ACTIONS && rule.actions.all { RuleActions.blank(it) == null })
            button(tr("Ajouter une action")) { pickAction(rule.actions.size) }.icon(R.drawable.ic_check).tag = "reflexe:ajouter"
    }

    /** [i] : l'action à changer, ou une de plus. */
    private fun pickAction(i: Int) {
        val all = RuleActions.PICKS.filter { (it.command != RuleActions.READ || rule.kind.hears) && (it.command != RuleActions.REDOES || Knacks(this).all().isNotEmpty()) }
        list(tr("Que dois-je faire ?"), all.map { it.name }) { n ->
            val before = rule.actions.getOrNull(i).orEmpty()
            // Le texte déjà écrit reste : « me le rappeler » devient « me le dire »
            val kept = RuleActions.WORDS.firstOrNull { before.startsWith(it) }?.let { before.removePrefix(it) }.orEmpty()
            val picked = all[n].command + if (all[n].command in RuleActions.WORDS) kept else ""
            change(rule.doing(rule.actions.toMutableList().also { if (i < it.size) it[i] = picked else it += picked }))
            left()?.let { if (it == Blank.OPENED || it == Blank.KNACK || it == Blank.TEXT) fix(it) }
        }
    }

    private fun pickKnack(i: Int) = Knacks(this).all().map { it.name }.let { all -> if (all.isEmpty()) pickAction(i) else list(tr("Quel tour de main ?"), all) { set(i, RuleActions.REDOES + all[it]) } }

    // ------------------------------------------------------------------ activer

    private fun activate(sure: Boolean = false) {
        // « Quand ma fille m'écrit » : ses messages arrivent sous le nom qu'elle a dans le téléphone, et c'est lui que le réflexe attend
        if (!sure && Automations.unnamed(rule)) {
            AlertDialog.Builder(this)
                .setTitle(tr("Quel est son nom dans ton téléphone ?"))
                .setMessage(tr("Ses messages arrivent avec le nom que tu lui as donné dans tes contacts. Est-ce bien « {0} » ?", named()))
                .setPositiveButton(tr("Oui, c'est ce nom")) { _, _ -> activate(sure = true) }
                .setNegativeButton(tr("Non, je change le nom")) { _, _ -> write("reflexe:nom") }
                .show()
            return
        }
        val again = rule.id != 0L
        rule = Automations.keep(this, rule.copy(enabled = true, phrase = said.phrase.ifEmpty { rule.phrase }))
        if (again) { toast(tr("C'est noté.")); finish() } else { go(Step.DONE); Say.aloud(this, tr("C'est enregistré")) }
    }

    /** Enregistré : ce qu'il manque encore pour qu'il marche, et de quoi l'essayer. */
    private fun done() {
        topBar(tr("C'est enregistré"))
        box("reflexe:fait") {
            large(Automations.describe(rule))
            onlyIf({ accessibilityEnabled() && quiet() == null }) { para(tr("Il marche dès maintenant. Tu peux le changer, le mettre en pause ou le supprimer dans « {0} ».", Features.REFLEXES), 16f).icon(R.drawable.ic_check, GREEN) }
            val shown = rule.actions.mapNotNull { RuleActions.parse(this, it) }.filter { it is RuleActions.Do.Show || it is RuleActions.Do.Guide }
            if (shown.isNotEmpty()) onlyIf({ ControlService.isRunning }) { button(tr("Voir ce que ça donne")) { shown.forEach { RuleActions.run(this, it) } }.icon(R.drawable.ic_eye).tag = "reflexe:essayer" }
        }
        onlyIf({ !accessibilityEnabled() }) {
            section(tr("Il manque un réglage"), R.drawable.ic_warning) {
                container.tag = "reflexe:ecran"
                para(tr("Un réflexe se déclenche seulement quand le contrôle de l'écran est activé."), 15f)
                button(tr("Activer le contrôle de l'écran"), primary = true) { openAccessibility() }.icon(R.drawable.ic_accessibility)
            }
        }
        onlyIf({ quiet() != null }) {
            section(tr("Encore un réglage"), R.drawable.ic_volume) {
                container.tag = "reflexe:sonnerie"
                para(tr("Pour changer la sonnerie ou « {0} », Android demande ton accord. Active Guidâge dans la liste qui s'ouvre.", sys("Ne pas déranger")), 15f)
                button(tr("Ouvrir la liste"), primary = true) { open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
            }
        }
        if (rule.kind == Kind.TIME) onlyIf({ accessibilityEnabled() && !ignoringBattery() }) {
            section(tr("Pour être à l'heure"), R.drawable.ic_bolt) {
                container.tag = "reflexe:veille"
                para(tr("Pour économiser la batterie, Android peut retarder un rappel de plusieurs minutes, parfois plus. Demande-lui de laisser Guidâge veiller.") + " " + Permissions.BATTERY_HOW, 15f)
                button(tr("Ne pas mettre en veille")) { open(Permissions.batteryIntent(this)) }
            }
        }
        button(tr("Terminé"), primary = true) { finish() }.apply { big(); tag = "reflexe:termine" }
        button(tr("Voir mes réflexes")) { open(AutomationsActivity.intent(this).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)); finish() }.icon(R.drawable.ic_list).tag = "reflexe:liste"
    }

    private fun quiet() = rule.actions.firstNotNullOfOrNull { c -> RuleActions.parse(this, c)?.takeIf { RuleActions.needsQuietAccess(this, it) } }
}
