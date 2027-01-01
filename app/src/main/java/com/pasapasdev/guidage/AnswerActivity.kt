package com.pasapasdev.guidage

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.telecom.TelecomManager
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * « Réponses » : ce qui se fait passe avant ce qui se lit. En haut, le bouton qui montre dans l'appli, geste après geste ([Hand]), ou celui
 * qui ouvre la bonne page ; quand le pas à pas est impossible, les gestes dessinés et animés ([DemoView]). Ensuite la réponse de l'IA
 * ([AnswerAi]). Sans IA, ou si elle ne répond pas, la réponse de secours : écrite d'avance ([ReadyAnswers]), lue dans les chiffres d'un
 * numéro ([UnknownNumber]) ou tirée d'un trajet connu ([GuideLibrary]). Sans question, la liste des plus fréquentes.
 *
 * Aucune autorisation n'est nécessaire. Une page, une appli ou un appel s'ouvrent au toucher, jamais seuls. Le numéro d'une personne ne
 * part que si l'on touche « Le chercher sur Internet ».
 */
class AnswerActivity : AppScreen() {

    companion object {
        val TITLE: String get() = Features.ANSWERS
        /** La question est un numéro à expliquer, tel quel. */
        private const val NUMBER = "numero"
        private const val PICK_PDF = 7
        private const val DRIVE = "com.google.android.apps.docs"
        private const val WORD = "com.microsoft.office.word"
        private const val DIRECTORY_URL = "https://www.surmafacture.fr/"
        private val WHATSAPP = listOf("com.whatsapp", "com.whatsapp.w4b")
        /** Ces boutons commencent ce que la personne demande. Les trois premiers ouvrent une page où les gestes continuent. */
        private val STARTS = setOf(ReadyAnswers.Go.PickPdf, ReadyAnswers.Go.EditPdf, ReadyAnswers.Go.AddGoogle, ReadyAnswers.Go.Camera)

        /** [question] : telle qu'elle a été posée. Null : la liste. */
        fun intent(ctx: Context, question: String? = null): Intent = Intent(ctx, AnswerActivity::class.java).putExtra(Intent.EXTRA_TEXT, question)
        /** Comment faire [goal]. */
        fun how(ctx: Context, goal: String): Intent = intent(ctx, Phrases.how(goal)).putExtra(GOAL, goal)
        private const val GOAL = "but"

        val brand: ReadyAnswers.Brand get() = ReadyAnswers.Brand.of(Build.MANUFACTURER)

        /** Les boutons de cette réponse. Celui de WhatsApp n'a de sens que si WhatsApp est installé. */
        fun buttons(ctx: Context, a: ReadyAnswers.Answer) = a.buttons.filter { it.go != ReadyAnswers.Go.WhatsApp || whatsApp(ctx) != null }
        private fun whatsApp(ctx: Context): Intent? = WHATSAPP.firstNotNullOfOrNull { ctx.packageManager.getLaunchIntentForPackage(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        build()
    }

    /** Une autre question, pendant que cet écran est ouvert. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        build()
    }

    /** Une IA vient d'être choisie, ou une autre question avait pris la place de celle-ci : elle est posée à nouveau. */
    override fun onResume() {
        if (withAi != AiRouter.ready(this) || talk?.state == AnswerAi.State.STOPPED) build()
        super.onResume()
    }

    override fun onStop() {
        super.onStop()
        if (reading) Say.hush()
    }

    override fun onDestroy() {
        super.onDestroy()
        leave()
    }

    private var withAi = false
    /** Cet écran montre la liste, ou une réponse arrivée en entier. */
    private var listing = false
    private var answered = false

    override fun tour() = when { listing -> Tour.ANSWERS; answered -> Tour.ANSWER; else -> null }

    private fun build() {
        leave()
        refreshers.clear()
        withAi = AiRouter.ready(this)
        setupScreen()
        val question = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        val number = if (intent.getBooleanExtra(NUMBER, false)) UnknownNumber.Ask(question) else UnknownNumber.asked(question)
        val answer = ReadyAnswers.find(question, brand)
        val goal = intent.getStringExtra(GOAL) ?: Phrases.howTo(question)
        val steps = if (number == null && answer == null) goal?.let { Hand.known(this, it) } else null
        answered = false
        listing = question.isEmpty()
        when {
            number != null -> number(number.number)
            answer != null -> answer(question, answer)
            goal != null && steps != null -> route(goal, steps)
            question.isNotEmpty() -> free(question, goal)
            else -> list()
        }
    }

    // ------------------------------------------------------------------ la liste

    private fun list() {
        topBar(TITLE, if (withAi) tr("Les questions que tout le monde se pose") else tr("Des réponses prêtes, même sans IA"), help = true)
        val c = card().also { page.addView(it) }
        inside(c) {
            sendRow(tr("Ex. : comment bloquer un numéro ?"), tr("Poser cette question"), "question", mic = tr("Poser ma question à la voix")) { open(intent(this, it)); true }
            offerAi()
        }
        section(tr("Les questions les plus posées"), R.drawable.ic_help) {
            container.tag = "question:liste"
            for (key in ReadyAnswers.LIST) row(icon(key), ReadyAnswers.question(key), "question:$key") { ask(key) }
        }
    }

    /** Sans IA, il n'y a que les réponses de secours. */
    private fun offerAi() {
        if (withAi) return
        para(tr("Avec Gemini, l'IA gratuite de Google, je réponds à toutes tes questions, posées avec tes mots."), 15f)
        aiSettings(IncludedAi.add)
    }

    private fun aiSettings(label: String) {
        button(label) { open(AiSetupActivity.intent(this)) }.tag = "question:ia"
    }

    private fun ask(key: String) {
        // Un réglage s'ouvre directement : c'est Guidâge qui connaît le chemin
        if (key == ReadyAnswers.HOTSPOT) askHow(ReadyAnswers.question(key)) else open(intent(this, ReadyAnswers.question(key)))
    }

    private fun icon(key: String) = when (key) {
        ReadyAnswers.NUMBER, ReadyAnswers.HIDDEN -> R.drawable.ic_phone
        ReadyAnswers.COMPUTER -> R.drawable.ic_screen
        ReadyAnswers.INSTAGRAM, ReadyAnswers.FACEBOOK -> R.drawable.ic_delete
        ReadyAnswers.BLOCKED -> R.drawable.ic_help
        ReadyAnswers.HOTSPOT -> R.drawable.ic_network
        ReadyAnswers.QR -> R.drawable.ic_qr
        ReadyAnswers.MAIL -> R.drawable.ic_edit
        ReadyAnswers.PDF, ReadyAnswers.PDF_FILL -> R.drawable.ic_pdf
        else -> R.drawable.ic_smartphone
    }

    // ------------------------------------------------------------------ la réponse de l'IA

    private var talk: AnswerAi.Talk? = null
    private var follower: (AnswerAi.Talk) -> Unit = {}

    private fun leave() {
        talk?.let { AnswerAi.leave(it, keep = isChangingConfigurations, follower = follower) }
        talk = null
    }

    private fun inside(parent: LinearLayout, body: () -> Unit) {
        val before = container
        container = parent
        try { body() } finally { container = before }
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    /**
     * L'IA répond dans [zone], pendant qu'elle écrit ; [act] donne ensuite de quoi agir. Sans IA, ou si elle ne répond pas : [written].
     * [framed] : la réponse a sa propre carte. [private] : le numéro n'est pas parti. [drawn] : les gestes qu'elle décrit se dessinent.
     */
    private fun reply(
        zone: LinearLayout, ask: AnswerAi.Ask, framed: Boolean = true, private: Boolean = false, again: Boolean = false, act: () -> Unit, drawn: () -> Boolean = { false }, written: () -> Unit
    ) {
        leave()
        zone.removeAllViews()
        val card = if (framed) card().apply { tag = "question:reponse" }.also { zone.addView(it) } else zone
        val lines = column().also { card.addView(it, lpFull()) }
        askAgain = { reply(zone, ask, framed, private, again = true, act, drawn, written) }
        follower = { t ->
            talk = t
            if (t.missing) {
                zone.removeAllViews()
                inside(zone) { written() }
            } else if (t.state != AnswerAi.State.STOPPED) {
                write(lines, t.text)
                if (t.state == AnswerAi.State.DONE) {
                    if (drawn()) illustrate(lines, t.text)
                    inside(card) { signed(t, private); act(); listen(t.text.whole) }
                    if (!Speaker.talking) card.announceForAccessibility(t.text.said)
                }
            }
            if (t.over) { refreshAll(); answered = true; Bubbles.first(this, Tour.ANSWER) }
        }
        AnswerAi.follow(this, ask, again, follower)
    }

    /** Sous une réponse de secours : pourquoi ce n'est pas l'IA qui répond. */
    private fun whyNotAi() {
        val t = talk?.takeIf { it.state == AnswerAi.State.FAILED } ?: return
        val why = t.error?.trim()?.trimEnd('.').orEmpty()
        para(if (why.isEmpty()) tr("L'IA n'a pas répondu. C'est ma réponse de secours.") else tr("L'IA n'a pas répondu : {0}. C'est ma réponse de secours.", why), 14f)
            .icon(R.drawable.ic_warning, RUST).tag = "question:echec"
    }

    private var askAgain = {}
    private fun retry() {
        val failed = talk?.takeIf { it.state == AnswerAi.State.FAILED } ?: return
        if (failed.error == GeminiKey.REFUSED) aiSettings(tr("Créer une nouvelle clé"))
        if (IncludedAi.limited(failed.error)) button(tr("Ajouter ma clé gratuite")) { open(AiSetupActivity.ownKey(this)) }.icon(R.drawable.ic_key).tag = "question:ma_cle"
        button(tr("Redemander à l'IA")) { askAgain() }.icon(R.drawable.ic_refresh).tag = "question:redemander"
    }

    /** Les lignes déjà affichées restent en place : seule la dernière s'allonge. */
    private fun write(into: LinearLayout, text: AnswerText) {
        val shown = text.lines.map { it.shown to it.first }.ifEmpty { listOf(AnswerAi.THINKING to false) }
        inside(into) {
            shown.forEachIndexed { i, (t, first) ->
                val v = into.getChildAt(i) as TextView? ?: para("", 16f).apply { setTextIsSelectable(true) }
                v.tag = "question:ligne$i"
                v.textSize = if (first) 17f else 16f
                v.setTextColor(if (first) INK else SOFT)
                if (v.text.toString() != t) v.text = t
            }
            while (into.childCount > shown.size) into.removeViewAt(into.childCount - 1)
        }
    }

    /** Les étapes écrites par l'IA, dessinées juste après l'essentiel. Une réponse sans geste reconnu reste un texte. */
    private fun illustrate(into: LinearLayout, text: AnswerText) {
        val scenes = Demo.readAll(text.lines.filter { !it.first }.ifEmpty { text.lines }.map { it.text })
        if (Demo.shows(scenes)) into.addView(drawn(scenes), text.lines.count { it.first }, lpFull(dp(12)).apply { bottomMargin = dp(14) })
    }

    /** Qui a répondu. Dans l'édition Google Play, la réponse se signale d'ici. */
    private fun signed(t: AnswerAi.Talk, private: Boolean) {
        val by = tr("Réponse de Gemini, une IA : elle peut se tromper.") + if (private) " " + tr("Le numéro ne lui a pas été envoyé.") else ""
        if (AiReportActivity.available) container.addView(reportLink(by + " " + tr("La signaler"), t.text.whole).apply { tag = "question:signaler" }, lpFull())
        else para(by, 13f).tag = "question:auteur"
    }

    // ------------------------------------------------------------------ montrer

    private fun top(body: () -> Unit) { val c = card().also { page.addView(it) }; inside(c) { body() } }

    /** Le bouton qui montre dans l'appli. Le contrôle de l'écran s'active d'abord, et [show] part tout seul au retour. */
    private fun guide(show: () -> Unit) {
        button(tr("Me montrer pas à pas"), primary = true) { if (accessibilityEnabled()) show() else openAccessibility(show) }.icon(R.drawable.ic_hand).apply { big(); tag = "question:montrer" }
        onlyIf({ !accessibilityEnabled() }) { para(tr("Pour entourer chaque bouton sur ton écran, il me faut le contrôle de l'écran (accessibilité)."), 13f) }
    }

    /** Les gestes dessinés, tant qu'ils ne peuvent pas se montrer dans l'appli. [next] : ils se font sur la page qu'un bouton ouvre. */
    private fun demo(scenes: List<Demo.Scene>, guided: Boolean, next: Boolean = false) {
        if (!Demo.shows(scenes)) return
        onlyIf({ !guided || !accessibilityEnabled() }) {
            if (next) para(tr("Voici ce que tu feras ensuite :"), 16f).setTextColor(INK)
            container.addView(drawn(scenes), lpFull(dp(8)))
        }
    }

    private fun drawn(scenes: List<Demo.Scene>) = DemoView(this, scenes, brand) { Say.aloud(this, it) }.apply { tag = "question:geste" }

    // ------------------------------------------------------------------ une question reconnue

    private fun answer(question: String, a: ReadyAnswers.Answer) {
        topBar(a.question)
        val found = GuideLibrary.answer(a.key, InstalledApps.of(this).all())
        // Une appli qui n'est pas là, ou une page à ouvrir d'abord
        val inApp = found?.takeIf { it.app != null }
        val all = buttons(this, a)
        val first = all.firstOrNull { it.go in STARTS || inApp == null && (it.go is ReadyAnswers.Go.Page || a.key == ReadyAnswers.WHERE) }
        fun key(b: ReadyAnswers.Button, primary: Boolean) =
            button(b.label, primary) { go(b.go) { found?.let { Hand.show(this, a.question, it) } } }.icon(icon(b.go)).apply { if (primary) big(); tag = "question:bouton${all.indexOf(b)}" }

        if (a.key == ReadyAnswers.HIDDEN || inApp != null || first != null) top {
            if (a.key == ReadyAnswers.HIDDEN) hiddenCall()
            // Ce qui ne se rattrape pas se lit avant
            if (a.key == ReadyAnswers.INSTAGRAM || a.key == ReadyAnswers.FACEBOOK) para(a.parts.first().steps.first(), 15f).icon(R.drawable.ic_warning, RUST)
            if (inApp != null) guide { Hand.show(this, a.question, inApp) }
            first?.let { key(it, primary = true) }
        }
        // Les quatre signes de WhatsApp se dessinent mieux qu'ils ne se suivent
        demo(if (inApp != null && a.key != ReadyAnswers.BLOCKED) Demo.of(inApp.steps) else Demo.ready(a), guided = found != null, next = first != null && first.go != ReadyAnswers.Go.Camera && a.key != ReadyAnswers.WHERE)

        val zone = column().also { page.addView(it, lpFull()) }
        fun act() = all.forEach { if (it !== first) key(it, primary = false) }
        reply(zone, AnswerAi.about(question, a), act = ::act) {
            short(a.said) {
                whyNotAi()
                act()
                listen((listOf(a.said) + a.parts.flatMap { listOf(it.title + " :") + it.steps } + a.good).joinToString("\n\n"))
                retry()
            }
            for (p in a.parts) section(p.title) { p.steps.forEachIndexed { i, s -> para("${i + 1}. $s", 15f) } }
            if (a.good.isNotEmpty()) section(tr("Bon à savoir"), R.drawable.ic_notes) { a.good.forEach { para(it, 15f) } }
        }
        others()
    }

    /** La réponse de secours en une ou deux phrases, puis de quoi agir. */
    private fun short(text: String, body: () -> Unit) {
        val c = card().apply { tag = "question:reponse" }
        container.addView(c)
        inside(c) {
            para(text, 17f).apply { setTextColor(INK); setTextIsSelectable(true) }
            body()
        }
    }

    private var reading = false

    /** Tout lire à voix haute, et de quoi l'arrêter. */
    private fun listen(text: String) {
        lateinit var b: Button
        fun set(on: Boolean) { reading = on; b.text = if (on) tr("Arrêter la lecture") else tr("Écouter la réponse"); b.icon(if (on) R.drawable.ic_stop else R.drawable.ic_volume) }
        b = button("") { if (reading) Say.hush() else { set(true); Say.read(this, TextUtil.aloud(text)) { if (!isDestroyed) set(false) } } }
        b.tag = "question:ecouter"
        set(false)
    }

    private fun others() = section(tr("Autres questions"), R.drawable.ic_help) {
        button(tr("Voir la liste")) { open(intent(this)) }.tag = "question:liste"
        offerAi()
    }

    private fun icon(go: ReadyAnswers.Go) = when (go) {
        is ReadyAnswers.Go.Page -> R.drawable.ic_web
        is ReadyAnswers.Go.Other -> icon(go.key)
        ReadyAnswers.Go.Photos -> R.drawable.ic_camera
        ReadyAnswers.Go.PickPdf, ReadyAnswers.Go.EditPdf -> R.drawable.ic_pdf
        ReadyAnswers.Go.AddGoogle -> R.drawable.ic_edit
        ReadyAnswers.Go.WhatsApp -> R.drawable.ic_apps
        ReadyAnswers.Go.Camera -> R.drawable.ic_camera
    }

    /** Ce qui reprend une fois le fichier choisi. */
    private var chosen = {}

    /** [then] : montrer la suite, sur la page qui vient de s'ouvrir. Sans le contrôle de l'écran, la personne a les dessins. */
    private fun go(go: ReadyAnswers.Go, then: () -> Unit = {}) {
        when (go) {
            // Dans le navigateur : l'appli ouvrirait autre chose que la page de suppression
            is ReadyAnswers.Go.Page -> first(
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER).setData(Uri.parse(go.url)),
                Intent(Intent.ACTION_VIEW, Uri.parse(go.url)))
            is ReadyAnswers.Go.Other -> ask(go.key)
            ReadyAnswers.Go.Photos -> first(
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY),
                Intent(Intent.ACTION_VIEW).setDataAndType(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*")
            )
            ReadyAnswers.Go.PickPdf -> pickPdf(DRIVE, then)
            ReadyAnswers.Go.EditPdf -> if (packageManager.getLaunchIntentForPackage(WORD) != null) pickPdf(WORD, then) else {
                toast(tr("Installe Word, puis reviens ici et touche à nouveau « Changer le texte »."), true)
                first(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$WORD")), Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$WORD")))
            }
            ReadyAnswers.Go.AddGoogle -> first(
                Intent(Settings.ACTION_ADD_ACCOUNT).putExtra(Settings.EXTRA_ACCOUNT_TYPES, arrayOf("com.google")),
                Intent(Intent.ACTION_VIEW, Uri.parse("https://accounts.google.com/signup"))
            ).let { if (it != null && ControlService.isRunning) then() }
            ReadyAnswers.Go.WhatsApp -> whatsApp(this)?.let { open(it) }
            // Il vise, sans prendre de photo : aucune autorisation
            ReadyAnswers.Go.Camera -> first(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        }
    }

    /** L'appli à qui le PDF choisi est confié. */
    private var editor = DRIVE

    private fun pickPdf(app: String, then: () -> Unit) = try {
        editor = app
        chosen = then
        @Suppress("DEPRECATION")
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/pdf"), PICK_PDF)
    } catch (_: Exception) {
        toast(tr("Je n'ai pas pu ouvrir tes fichiers sur ce téléphone."), true)
    }

    /** Ouvre le premier que ce téléphone accepte. Null : aucun. */
    private fun first(vararg intents: Intent): Intent? = intents.firstOrNull { try { startActivity(it); true } catch (_: Exception) { false } }
        .also { if (it == null) toast(tr("Impossible d'ouvrir cet écran sur ce téléphone"), true) }

    /** Le PDF choisi s'ouvre dans Word, qui sait en changer le texte, ou dans Google Drive, qui sait le remplir ; sinon, dans l'appli de son choix. */
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (requestCode != PICK_PDF || resultCode != RESULT_OK) return
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/pdf").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val app = Intent(view).setPackage(editor)
        if (first(app, Intent.createChooser(view, tr("Ouvrir le PDF avec"))) === app && ControlService.isRunning) chosen()
    }

    // ------------------------------------------------------------------ appeler en masqué

    private fun hiddenCall() {
        val f = phoneField(tr("Numéro à appeler"), "question:masque")
        fun call() {
            val n = UnknownNumber.first(f.text.toString())
            when {
                n == null -> toast(tr("Écris d'abord le numéro à appeler."))
                // Les secours voient toujours le numéro : rien ne doit retarder cet appel
                else -> open(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode((if (UnknownNumber.about(n).kind == UnknownNumber.Kind.EMERGENCY) "" else ReadyAnswers.HIDE_ME) + n))))
            }
        }
        f.setOnEditorActionListener { _, _, _ -> call(); true }
        button(tr("Préparer l'appel masqué"), primary = true) { call() }.icon(R.drawable.ic_phone).tag = "question:appeler"
        para(tr("L'appli Téléphone s'ouvre, tout est écrit : il ne te reste qu'à appeler."), 13f)
    }

    private fun phoneField(hint: String, tag: String): EditText = field(hint, "").apply {
        this.tag = tag
        contentDescription = hint
        inputType = InputType.TYPE_CLASS_PHONE
        imeOptions = EditorInfo.IME_ACTION_DONE
    }

    // ------------------------------------------------------------------ à qui est ce numéro

    private fun number(asked: String?) {
        topBar(ReadyAnswers.question(ReadyAnswers.NUMBER), tr("Je lis ses premiers chiffres, sur ton téléphone"))
        val result = card().apply { tag = "numero:resultat"; visibility = View.GONE }
        page.addView(result)
        section(tr("Le numéro qui t'a appelé"), R.drawable.ic_phone) {
            val f = phoneField(tr("Écris-le ici"), "numero:champ")
            fun look(text: String) {
                val n = UnknownNumber.first(text)
                if (n == null) toast(tr("Écris le numéro tel qu'il s'affiche dans tes appels."), true)
                else { f.setText(UnknownNumber.shown(n)); show(result, n) }
            }
            f.setOnEditorActionListener { _, _, _ -> look(f.text.toString()); true }
            button(tr("Coller le numéro copié")) {
                val clip = (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
                if (UnknownNumber.first(clip) == null) toast(tr("Aucun numéro n'est copié. Dans tes appels, garde le doigt appuyé sur le numéro puis touche « {0} ».", sys("Copier")), true) else look(clip)
            }.icon(R.drawable.ic_copy).tag = "numero:coller"
            button(tr("Savoir d'où il vient"), primary = true) { look(f.text.toString()) }.icon(R.drawable.ic_search).tag = "numero:savoir"
            if (asked != null) look(asked)
        }
        section(tr("Personne n'a la liste de tous les noms"), R.drawable.ic_shield) {
            para(tr("Un numéro n'est dans un annuaire que si son propriétaire l'a demandé. Méfie-toi des sites payants qui promettent le nom de n'importe qui."), 15f)
        }
        others()
    }

    /** Ce que disent les chiffres s'affiche aussitôt ; l'IA l'explique. */
    private fun show(result: LinearLayout, n: String) {
        val v = UnknownNumber.about(n, null)
        // Si l'écran tourne, ou revient après un réglage, c'est encore de ce numéro qu'il s'agit
        intent.putExtra(Intent.EXTRA_TEXT, n).putExtra(NUMBER, true)
        result.removeAllViews()
        result.visibility = View.VISIBLE
        val careful = v.kind == UnknownNumber.Kind.AUTOMATIC || v.kind == UnknownNumber.Kind.PAID || v.kind == UnknownNumber.Kind.FOREIGN
        inside(result) {
            result.addView(TextView(this).steady().apply {
                tag = "numero:titre"
                text = v.title; textSize = 19f; setTypeface(typeface, Typeface.BOLD); setTextColor(INK)
                icon(if (careful) R.drawable.ic_warning else R.drawable.ic_phone, if (careful) RUST else RUST)
            })
            para(v.number, 15f).tag = "numero:affiche"
        }
        result.announceForAccessibility("${v.title}.")
        val zone = column().also { result.addView(it, lpFull()) }
        fun written() {
            para(v.why, 16f).apply { tag = "numero:raison"; setTextColor(INK) }
            v.tips.forEach { para(it, 15f) }
            whyNotAi()
            act(v, n)
            retry()
        }
        val ask = AnswerAi.about(v)
        if (ask != null) reply(zone, ask, framed = false, private = !v.kind.named, act = { act(v, n) }, written = ::written)
        else { leave(); inside(zone) { written() } }
        (page.parent as? ScrollView)?.let { s -> s.post { s.smoothScrollTo(0, 0) } }
    }

    /** Quoi faire de ce numéro. */
    private fun act(v: UnknownNumber.Info, n: String) {
        if (v.kind == UnknownNumber.Kind.CONTACT) button(tr("Appeler"), primary = true) { open(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(n)))) }.icon(R.drawable.ic_phone).tag = "numero:appeler"
        // L'annuaire des numéros surtaxés et le 33700 sont des services français
        if (v.kind.service && UnknownNumber.home) button(tr("Voir l'annuaire officiel"), primary = true) { go(ReadyAnswers.Go.Page(DIRECTORY_URL)) }.icon(R.drawable.ic_web).tag = "numero:annuaire"
        if (v.kind.blockable) button(tr("Le bloquer")) { block(n) }.icon(R.drawable.ic_close).tag = "numero:bloquer"
        if ((v.kind.someone || v.kind == UnknownNumber.Kind.PAID) && UnknownNumber.home) button(tr("Le signaler au 33700")) {
            // Ce que demande le service : « spam vocal », puis le numéro. L'envoi reste ton geste.
            open(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${UnknownNumber.REPORT_SMS}")).putExtra("sms_body", "spam vocal $n"))
        }.icon(R.drawable.ic_send).tag = "numero:signaler"
        if (v.kind.someone) {
            button(tr("Le chercher sur Internet")) { open(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode("\"$n\" OR \"${UnknownNumber.shown(n)}\"")))) }.icon(R.drawable.ic_search).tag = "numero:chercher"
            para(tr("Le numéro part alors chez Google. D'autres personnes l'ont peut-être déjà signalé."), 13f)
        }
    }

    /** Android tient la liste des numéros bloqués : le numéro est déjà copié, il ne reste qu'à l'y coller. */
    private fun block(n: String) {
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(tr("Numéro"), n))
        try {
            startActivity((getSystemService(TELECOM_SERVICE) as TelecomManager).createManageBlockedNumbersIntent())
            toast(tr("Le numéro est copié. Touche « {0} » et colle-le.", sys("Ajouter un numéro")), true)
        } catch (_: Exception) {
            toast(tr("Dans l'appli Téléphone, garde le doigt appuyé sur cet appel, puis touche « {0} ».", sys("Bloquer")), true)
        }
    }

    // ------------------------------------------------------------------ un trajet que Guidâge connaît

    private fun route(goal: String, steps: List<GuideStep>) {
        topBar(Phrases.question(goal))
        top { guide { askHow(Phrases.how(goal)) } }
        demo(Demo.of(steps), guided = true)
        val zone = column().also { page.addView(it, lpFull()) }
        val lines = GuideText.onPaper(steps)
        reply(zone, AnswerAi.about(goal, steps, read = true), act = {}) {
            short(tr("Voici les étapes, une par une.")) {
                lines.forEachIndexed { i, s -> para("${i + 1}. $s", 16f).tag = "question:etape$i" }
                steps.lastOrNull()?.takeIf { it.act == Act.END && steps.size > 1 }?.let { para(it.say, 15f) }
                whyNotAi()
                listen(lines.joinToString("\n\n"))
                retry()
            }
        }
        others()
    }

    // ------------------------------------------------------------------ une question libre

    private fun free(question: String, goal: String?) {
        topBar(question.replaceFirstChar { it.uppercaseChar() })
        // C'est l'IA qui trouvera le chemin
        val shows = goal != null && AnswerAi.ready(this, AnswerAi.about(question))
        if (shows) top { guide { askHow(Phrases.how(goal!!)) } }
        val zone = column().also { page.addView(it, lpFull()) }
        reply(zone, AnswerAi.about(question), act = {}, drawn = { !shows || !accessibilityEnabled() }) {
            short(when {
                AiRouter.isSensitive(this, question) -> AiRouter.BLOCKED
                withAi -> tr("Je n'ai pas de réponse écrite pour cette question.")
                else -> tr("Je n'ai pas de réponse écrite pour cette question. Gemini, l'IA gratuite de Google, peut te répondre.")
            }) { whyNotAi(); retry(); if (!withAi) aiSettings(IncludedAi.add) }
        }
        others()
    }
}
