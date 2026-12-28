package com.daniel.voice

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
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
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * La réponse de l'IA à une question sur le téléphone ([AnswerAi]), et de quoi agir : la page officielle, l'appel masqué, l'appareil
 * photo… Sans IA, ou si elle ne répond pas, la réponse de secours : écrite d'avance ([ReadyAnswers]), lue dans les chiffres d'un numéro
 * ([UnknownNumber]) ou tirée d'un trajet connu ([GuideLibrary]). Sans question, la liste « Questions fréquentes ».
 *
 * Aucune autorisation n'est nécessaire. Une page, une appli ou un appel s'ouvrent au toucher, jamais seuls. Le numéro d'une personne ne
 * part que si l'on touche « Le chercher sur Internet ».
 */
class AnswerActivity : DanielScreen() {

    companion object {
        const val TITLE = "Questions fréquentes"
        private const val PICK_PDF = 7
        private const val DRIVE = "com.google.android.apps.docs"
        private const val DIRECTORY_URL = "https://www.surmafacture.fr/"
        private val WHATSAPP = listOf("com.whatsapp", "com.whatsapp.w4b")
        private val ACTS = setOf(ReadyAnswers.Go.Scan, ReadyAnswers.Go.PickPdf, ReadyAnswers.Go.AddGoogle)

        /** [question] : telle qu'elle a été posée. Null : la liste. */
        fun intent(ctx: Context, question: String? = null): Intent = Intent(ctx, AnswerActivity::class.java).putExtra(Intent.EXTRA_TEXT, question)

        val brand: ReadyAnswers.Brand get() = ReadyAnswers.Brand.of(Build.MANUFACTURER)

        /** Les gestes de cette demande, si Daniel les connaît. */
        fun steps(ctx: Context, goal: String): List<GuideStep>? = GuideLibrary.find(goal, InstalledApps.of(ctx).all())?.steps ?: RouteBook(ctx).find(goal)?.steps

        /** Les boutons de cette réponse. Celui de WhatsApp n'a de sens que si WhatsApp est installé. */
        fun buttons(ctx: Context, a: ReadyAnswers.Answer) = a.buttons.filter { it.go != ReadyAnswers.Go.WhatsApp || whatsApp(ctx) != null }
        private fun whatsApp(ctx: Context): Intent? = WHATSAPP.firstNotNullOfOrNull { ctx.packageManager.getLaunchIntentForPackage(it) }
    }

    /** Ce que cet écran affiche déjà en grand : inutile de le répéter en bas. */
    private var said = setOf<String>()
    override fun repeats(r: Replies.Reply) = r.text in said

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        build()
    }

    /** Une autre question, posée à la voix pendant que cet écran est ouvert. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        build()
    }

    /** Une IA vient d'être choisie, ou une autre question avait pris la place de celle-ci : elle est posée à nouveau. */
    override fun onResume() {
        if (withAi != AiText.ready(this) || talk?.state == AnswerAi.State.STOPPED) build()
        super.onResume()
    }

    override fun onDestroy() {
        super.onDestroy()
        leave()
    }

    private var withAi = false

    private fun build() {
        leave()
        refreshers.clear()
        withAi = AiText.ready(this)
        setupScreen()
        val question = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        val number = UnknownNumber.asked(question)
        val answer = ReadyAnswers.find(question, brand)
        val goal = CommandProcessor.howTo(question)
        val steps = if (number == null && answer == null) goal?.let { steps(this, it) } else null
        when {
            number != null -> number(number.number)
            answer != null -> answer(question, answer)
            goal != null && steps != null -> route(goal, steps)
            else -> list()
        }
    }

    // ------------------------------------------------------------------ la liste

    private fun list() {
        topBar(TITLE, if (withAi) "Touche une question, l'IA te répond" else "Des réponses prêtes, même sans IA")
        for (key in ReadyAnswers.LIST) row(icon(key), ReadyAnswers.question(key), "question:$key") { ask(key) }
        section("Une autre question ?", R.drawable.ic_edit) {
            sendRow("Ex. : comment bloquer un numéro ?", "Poser cette question", "question")
            offerAi()
        }
    }

    /** Sans IA, il n'y a que les réponses de secours. */
    private fun offerAi() {
        if (withAi) return
        para("Avec une IA gratuite, je réponds à toutes tes questions, posées avec tes mots.", 15f)
        aiSettings("Choisir mon IA")
    }

    private fun aiSettings(label: String) {
        button(label) { open(Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_GEMINI_GUIDE, true)) }.tag = "question:ia"
    }

    private fun ask(key: String) {
        // Un réglage s'ouvre directement : c'est Daniel qui connaît le chemin
        if (key == ReadyAnswers.HOTSPOT) sendToDaniel(ReadyAnswers.question(key)) else open(intent(this, ReadyAnswers.question(key)))
    }

    private fun icon(key: String) = when (key) {
        ReadyAnswers.NUMBER, ReadyAnswers.HIDDEN -> R.drawable.ic_phone
        ReadyAnswers.COMPUTER -> R.drawable.ic_screen
        ReadyAnswers.INSTAGRAM, ReadyAnswers.FACEBOOK -> R.drawable.ic_delete
        ReadyAnswers.BLOCKED -> R.drawable.ic_help
        ReadyAnswers.HOTSPOT -> R.drawable.ic_network
        ReadyAnswers.QR -> R.drawable.ic_qr
        ReadyAnswers.MAIL -> R.drawable.ic_edit
        ReadyAnswers.PDF -> R.drawable.ic_pdf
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
     * L'IA répond dans [zone], pendant qu'elle écrit ; [act] donne ensuite de quoi agir. Sans IA, ou si elle ne répond pas : [written],
     * qui rend ce que Daniel dit alors. [framed] : la réponse a sa propre carte. [private] : le numéro n'est pas parti.
     */
    private fun reply(zone: LinearLayout, ask: AnswerAi.Ask, framed: Boolean = true, private: Boolean = false, again: Boolean = false, act: () -> Unit, written: () -> String) {
        leave()
        zone.removeAllViews()
        val card = if (framed) card().apply { tag = "question:reponse" }.also { zone.addView(it) } else zone
        val lines = column().also { card.addView(it, lpFull()) }
        askAgain = { reply(zone, ask, framed, private, again = true, act, written) }
        follower = { t ->
            talk = t
            if (t.missing) {
                zone.removeAllViews()
                inside(zone) { written().let { said = setOf(AnswerAi.THINKING, AnswerAi.STILL, it, "${AnswerAi.FAILED} $it") } }
            } else if (t.state != AnswerAi.State.STOPPED) {
                said = setOf(AnswerAi.THINKING, AnswerAi.STILL, t.text.said)
                write(lines, t.text)
                if (t.state == AnswerAi.State.DONE) {
                    inside(card) { signed(t, private); act(); listen(t.text.whole) }
                    if (!Speaker.talking) card.announceForAccessibility(t.text.said)
                }
            }
            if (t.over) refreshAll()
        }
        AnswerAi.follow(this, ask, again, follower)
    }

    /** Sous une réponse de secours : pourquoi ce n'est pas l'IA qui répond. */
    private fun whyNotAi() {
        val t = talk?.takeIf { it.state == AnswerAi.State.FAILED } ?: return
        val why = t.error?.trim()?.trimEnd('.').orEmpty()
        para("L'IA n'a pas répondu${if (why.isEmpty()) "" else " : $why"}. C'est ma réponse de secours.", 14f)
            .icon(R.drawable.ic_warning, AMBER).tag = "question:echec"
    }

    private var askAgain = {}
    private fun retry() {
        val failed = talk?.takeIf { it.state == AnswerAi.State.FAILED } ?: return
        if (failed.error == GeminiKey.REFUSED) aiSettings("Créer une nouvelle clé")
        button("Redemander à l'IA") { askAgain() }.icon(R.drawable.ic_refresh).tag = "question:redemander"
    }

    /** Les lignes déjà affichées restent en place : seule la dernière s'allonge. */
    private fun write(into: LinearLayout, text: AnswerText) {
        val shown = text.lines.map { it.shown to it.first }.ifEmpty { listOf(AnswerAi.THINKING to false) }
        inside(into) {
            shown.forEachIndexed { i, (t, first) ->
                val v = into.getChildAt(i) as TextView? ?: para("", 16f).apply { setTextIsSelectable(true) }
                v.tag = "question:ligne$i"
                v.textSize = if (first) 17f else 16f
                v.setTextColor(if (first) Color.WHITE else LILAC)
                if (v.text.toString() != t) v.text = t
            }
            while (into.childCount > shown.size) into.removeViewAt(into.childCount - 1)
        }
    }

    /** Qui a répondu. Dans l'édition Google Play, la réponse se signale d'ici. */
    private fun signed(t: AnswerAi.Talk, private: Boolean) {
        val by = "Réponse de ${t.author}." + if (private && t.by?.local == false) " Le numéro ne lui a pas été envoyé." else ""
        if (AiReportActivity.available) container.addView(reportLink("$by La signaler", t.text.whole).apply { tag = "question:signaler" }, lpFull())
        else para(by, 13f).tag = "question:auteur"
    }

    // ------------------------------------------------------------------ une question reconnue

    private fun answer(question: String, a: ReadyAnswers.Answer) {
        topBar(a.question)
        val zone = column().also { page.addView(it, lpFull()) }
        fun act() {
            if (a.key == ReadyAnswers.HIDDEN) hiddenCall()
            buttons(this, a).forEachIndexed { i, b ->
                // En bleu, seulement ce qui répond à la question
                button(b.label, primary = i == 0 && (b.go is ReadyAnswers.Go.Page || b.go in ACTS)) { go(b.go) }.icon(icon(b.go)).tag = "question:bouton$i"
            }
        }
        reply(zone, AnswerAi.about(this, question, a), act = ::act) {
            short(a.said) {
                whyNotAi()
                act()
                listen((listOf(a.said) + a.parts.flatMap { listOf(it.title + " :") + it.steps } + a.good).joinToString("\n\n"))
                retry()
            }
            for (p in a.parts) section(p.title) { p.steps.forEachIndexed { i, s -> para("${i + 1}. $s", 15f) } }
            if (a.good.isNotEmpty()) section("Bon à savoir", R.drawable.ic_notes) { a.good.forEach { para(it, 15f) } }
            a.said
        }
        others()
    }

    /** La réponse de secours en une ou deux phrases, puis de quoi agir. */
    private fun short(text: String, body: () -> Unit) {
        val c = card().apply { tag = "question:reponse" }
        container.addView(c)
        inside(c) {
            para(text, 17f).apply { setTextColor(Color.WHITE); setTextIsSelectable(true) }
            body()
        }
    }

    /** Tout lire à voix haute, et de quoi l'arrêter. */
    private fun listen(text: String) {
        val read = { t: String -> VoiceService.instance?.read(t) ?: QuietDaniel.read(this, t) }
        button("Écouter la réponse") { read(TextUtil.aloud(text)) }.icon(R.drawable.ic_volume).tag = "question:ecouter"
        container.addView(TalkButton(this, wanted = { true }) { read(it) }.apply { background = round(FIELD, dp(12)); minHeight = dp(44) }, lpFull(dp(6)))
    }

    private fun others() = section("Autres questions", R.drawable.ic_help) {
        button("Voir la liste") { open(intent(this)) }.tag = "question:liste"
        offerAi()
    }

    private fun icon(go: ReadyAnswers.Go) = when (go) {
        is ReadyAnswers.Go.Page -> R.drawable.ic_web
        is ReadyAnswers.Go.Other -> icon(go.key)
        ReadyAnswers.Go.Photos -> R.drawable.ic_camera
        ReadyAnswers.Go.Scan -> R.drawable.ic_qr
        ReadyAnswers.Go.PickPdf -> R.drawable.ic_pdf
        ReadyAnswers.Go.AddGoogle -> R.drawable.ic_edit
        ReadyAnswers.Go.WhatsApp -> R.drawable.ic_apps
    }

    private fun go(go: ReadyAnswers.Go) {
        when (go) {
            // Dans le navigateur : l'appli ouvrirait autre chose que la page de suppression
            is ReadyAnswers.Go.Page -> if (!PhoneActions(this).openUrl(go.url, forceBrowser = true)) toast("Je n'ai pas pu ouvrir la page : ${go.url}", true)
            is ReadyAnswers.Go.Other -> ask(go.key)
            ReadyAnswers.Go.Photos -> first(
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY),
                Intent(Intent.ACTION_VIEW).setDataAndType(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*")
            )
            ReadyAnswers.Go.Scan -> ViewerActivity.open(this, "qr")
            ReadyAnswers.Go.PickPdf -> try {
                @Suppress("DEPRECATION")
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/pdf"), PICK_PDF)
            } catch (_: Exception) {
                toast("Je n'ai pas pu ouvrir tes fichiers sur ce téléphone.", true)
            }
            ReadyAnswers.Go.AddGoogle -> first(
                Intent(Settings.ACTION_ADD_ACCOUNT).putExtra(Settings.EXTRA_ACCOUNT_TYPES, arrayOf("com.google")),
                Intent(Intent.ACTION_VIEW, Uri.parse("https://accounts.google.com/signup"))
            )
            ReadyAnswers.Go.WhatsApp -> whatsApp(this)?.let { open(it) }
        }
    }

    /** Le premier qui s'ouvre sur ce téléphone. */
    private fun first(vararg intents: Intent) {
        if (intents.none { try { startActivity(it); true } catch (_: Exception) { false } }) toast("Impossible d'ouvrir cet écran sur ce téléphone", true)
    }

    /** Le PDF choisi s'ouvre dans Google Drive, qui sait le remplir et l'annoter ; sans Drive, dans l'appli de son choix. */
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (requestCode != PICK_PDF || resultCode != RESULT_OK) return
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/pdf").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        first(Intent(view).setPackage(DRIVE), Intent.createChooser(view, "Ouvrir le PDF avec"))
    }

    // ------------------------------------------------------------------ appeler en masqué

    private fun hiddenCall() {
        val f = phoneField("Numéro à appeler", "question:masque")
        fun call() {
            val n = UnknownNumber.first(f.text.toString())
            when {
                n == null -> toast("Écris d'abord le numéro à appeler.")
                // Les secours voient toujours le numéro : rien ne doit retarder cet appel
                else -> open(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode((if (n in PhoneActions.EMERGENCY) "" else ReadyAnswers.HIDE_ME) + n))))
            }
        }
        f.setOnEditorActionListener { _, _, _ -> call(); true }
        button("Préparer l'appel masqué", primary = true) { call() }.icon(R.drawable.ic_phone).tag = "question:appeler"
        para("L'appli Téléphone s'ouvre, tout est écrit : il ne te reste qu'à appeler.", 13f)
    }

    private fun phoneField(hint: String, tag: String): EditText = field(hint, "").apply {
        this.tag = tag
        contentDescription = hint
        inputType = InputType.TYPE_CLASS_PHONE
        imeOptions = EditorInfo.IME_ACTION_DONE
    }

    // ------------------------------------------------------------------ à qui est ce numéro

    private fun number(asked: String?) {
        said = setOf(CommandProcessor.ASK_NUMBER)
        topBar(ReadyAnswers.question(ReadyAnswers.NUMBER), "Je lis ses premiers chiffres, sur ton téléphone")
        val result = card().apply { tag = "numero:resultat"; visibility = View.GONE }
        page.addView(result)
        section("Le numéro qui t'a appelé", R.drawable.ic_phone) {
            val f = phoneField("Écris-le ici", "numero:champ")
            fun look(text: String) {
                val n = UnknownNumber.first(text)
                if (n == null) toast("Écris le numéro tel qu'il s'affiche dans tes appels.", true)
                else { f.setText(UnknownNumber.shown(n)); show(result, n) }
            }
            f.setOnEditorActionListener { _, _, _ -> look(f.text.toString()); true }
            button("Coller le numéro copié") {
                val clip = (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
                if (UnknownNumber.first(clip) == null) toast("Aucun numéro n'est copié. Dans tes appels, garde le doigt appuyé sur le numéro puis touche « Copier ».", true) else look(clip)
            }.icon(R.drawable.ic_copy).tag = "numero:coller"
            button("Savoir d'où il vient", primary = true) { look(f.text.toString()) }.icon(R.drawable.ic_search).tag = "numero:savoir"
            if (asked != null) look(asked)
        }
        section("Personne n'a la liste de tous les noms", R.drawable.ic_shield) {
            para("Un numéro n'est dans un annuaire que si son propriétaire l'a demandé. Méfie-toi des sites payants qui promettent le nom de n'importe qui.", 15f)
            para("Un message louche avec ce numéro ? Je peux aussi le vérifier.", 15f)
            button(ScamActivity.TITLE) { ScamActivity.open(this) }.icon(R.drawable.ic_shield).tag = "numero:message"
        }
        others()
    }

    /** Ce que disent les chiffres s'affiche aussitôt ; l'IA l'explique. */
    private fun show(result: LinearLayout, n: String) {
        val v = UnknownNumber.about(n, PhoneActions(this).nameOf(n))
        // Si l'écran tourne, ou revient après un réglage, c'est encore de ce numéro qu'il s'agit
        intent.putExtra(Intent.EXTRA_TEXT, "à qui est le $n")
        result.removeAllViews()
        result.visibility = View.VISIBLE
        val careful = v.kind == UnknownNumber.Kind.AUTOMATIC || v.kind == UnknownNumber.Kind.PAID || v.kind == UnknownNumber.Kind.FOREIGN
        inside(result) {
            result.addView(TextView(this).apply {
                tag = "numero:titre"
                text = v.title; textSize = 19f; setTypeface(typeface, Typeface.BOLD); setTextColor(Color.WHITE)
                icon(if (careful) R.drawable.ic_warning else R.drawable.ic_phone, if (careful) AMBER else CYAN)
            })
            para(v.number, 15f).tag = "numero:affiche"
        }
        result.announceForAccessibility("${v.title}.")
        val zone = column().also { result.addView(it, lpFull()) }
        fun written(): String {
            para(v.why, 16f).apply { tag = "numero:raison"; setTextColor(Color.WHITE) }
            v.tips.forEach { para(it, 15f) }
            whyNotAi()
            act(v, n)
            retry()
            return v.said
        }
        val ask = AnswerAi.about(v)
        if (ask != null) reply(zone, ask, framed = false, private = !v.kind.named, act = { act(v, n) }, written = ::written)
        else { leave(); inside(zone) { said = setOf(written()) } }
        (page.parent as? ScrollView)?.let { s -> s.post { s.smoothScrollTo(0, 0) } }
    }

    /** Quoi faire de ce numéro. */
    private fun act(v: UnknownNumber.Info, n: String) {
        if (v.kind == UnknownNumber.Kind.CONTACT) button("Appeler", primary = true) { open(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(n)))) }.icon(R.drawable.ic_phone).tag = "numero:appeler"
        if (v.kind.service) button("Voir l'annuaire officiel", primary = true) { go(ReadyAnswers.Go.Page(DIRECTORY_URL)) }.icon(R.drawable.ic_web).tag = "numero:annuaire"
        if (v.kind.blockable) button("Le bloquer") { block(n) }.icon(R.drawable.ic_close).tag = "numero:bloquer"
        if (v.kind.someone || v.kind == UnknownNumber.Kind.PAID) button("Le signaler au 33700") {
            // Ce que demande le service : « spam vocal », puis le numéro. L'envoi reste ton geste.
            open(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${ScamDetector.REPORT_SMS}")).putExtra("sms_body", "spam vocal $n"))
        }.icon(R.drawable.ic_send).tag = "numero:signaler"
        if (v.kind.someone) {
            button("Le chercher sur Internet") { PhoneActions(this).webSearch("\"$n\" OR \"${v.number}\"") }.icon(R.drawable.ic_search).tag = "numero:chercher"
            para("Le numéro part alors chez Google. D'autres personnes l'ont peut-être déjà signalé.", 13f)
        }
    }

    /** Android tient la liste des numéros bloqués : le numéro est déjà copié, il ne reste qu'à l'y coller. */
    private fun block(n: String) {
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Numéro", n))
        try {
            startActivity((getSystemService(TELECOM_SERVICE) as TelecomManager).createManageBlockedNumbersIntent())
            toast("Le numéro est copié. Touche « Ajouter un numéro » et colle-le.", true)
        } catch (_: Exception) {
            toast("Dans l'appli Téléphone, garde le doigt appuyé sur cet appel, puis touche « Bloquer ».", true)
        }
    }

    // ------------------------------------------------------------------ un trajet que Daniel connaît

    private fun route(goal: String, steps: List<GuideStep>) {
        topBar("Comment ${goal.replaceFirstChar { it.lowercaseChar() }} ?")
        val zone = column().also { page.addView(it, lpFull()) }
        val lines = GuideText.onPaper(steps)
        fun act() {
            button("Me le montrer à l'écran", primary = true) {
                if (accessibilityEnabled()) sendToDaniel("montre-moi comment $goal") else openAccessibility()
            }.icon(R.drawable.ic_eye).tag = "question:montrer"
            onlyIf({ !accessibilityEnabled() }) { para("Pour entourer chaque bouton sur ton écran, il me faut le contrôle de l'écran (accessibilité).", 13f) }
        }
        reply(zone, AnswerAi.about(goal, steps, read = true), act = ::act) {
            short(CommandProcessor.WRITTEN) {
                lines.forEachIndexed { i, s -> para("${i + 1}. $s", 16f).tag = "question:etape$i" }
                steps.lastOrNull()?.takeIf { it.act == Act.END && steps.size > 1 }?.let { para(it.say, 15f) }
                whyNotAi()
                act()
                listen(lines.joinToString("\n\n"))
                retry()
            }
            CommandProcessor.WRITTEN
        }
        others()
    }
}
