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
 * La réponse à une question sur le téléphone : écrite d'avance ([ReadyAnswers]), lue dans les chiffres d'un numéro ([UnknownNumber]) ou
 * tirée d'un trajet connu ([GuideLibrary]). Sans question, la liste « Questions fréquentes ».
 *
 * Aucune autorisation n'est nécessaire et rien ne quitte le téléphone : une page, une appli ou un appel s'ouvrent au toucher, jamais seuls.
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
    }

    /** Ce que cet écran affiche déjà en grand : inutile de le répéter en bas. */
    private var said = ""
    override fun repeats(r: Replies.Reply) = r.text == said

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        build()
    }

    /** Une autre question, posée à la voix pendant que cet écran est ouvert. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        refreshers.clear()
        build()
    }

    private fun build() {
        setupScreen()
        val question = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        val number = UnknownNumber.asked(question)
        val answer = ReadyAnswers.find(question, brand)
        val goal = CommandProcessor.howTo(question)
        val steps = if (number == null && answer == null) goal?.let { steps(this, it) } else null
        when {
            number != null -> number(number.number)
            answer != null -> answer(answer)
            goal != null && steps != null -> route(goal, steps)
            else -> list()
        }
    }

    // ------------------------------------------------------------------ la liste

    private fun list() {
        topBar(TITLE, "La réponse tout de suite, sans internet")
        for (key in ReadyAnswers.LIST) row(icon(key), ReadyAnswers.question(key), "question:$key") { ask(key) }
        section("Une autre question ?", R.drawable.ic_edit) {
            sendRow("Ex. : comment bloquer un numéro ?", "Poser cette question", "question")
        }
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

    // ------------------------------------------------------------------ une réponse

    private fun answer(a: ReadyAnswers.Answer) {
        topBar(a.question)
        short(a.said) {
            if (a.key == ReadyAnswers.HIDDEN) hiddenCall()
            a.buttons.filter { it.go != ReadyAnswers.Go.WhatsApp || whatsApp() != null }.forEachIndexed { i, b ->
                // En bleu, seulement ce qui répond à la question
                button(b.label, primary = i == 0 && (b.go is ReadyAnswers.Go.Page || b.go in ACTS)) { go(b.go) }.icon(icon(b.go)).tag = "question:bouton$i"
            }
            listen((listOf(a.said) + a.parts.flatMap { listOf(it.title + " :") + it.steps } + a.good).joinToString("\n\n"))
        }
        for (p in a.parts) section(p.title) { p.steps.forEachIndexed { i, s -> para("${i + 1}. $s", 15f) } }
        if (a.good.isNotEmpty()) section("Bon à savoir", R.drawable.ic_notes) { a.good.forEach { para(it, 15f) } }
        others()
    }

    /** La réponse en une ou deux phrases, puis de quoi agir. */
    private fun short(text: String, body: () -> Unit) {
        said = text
        val c = card().apply { tag = "question:reponse" }
        page.addView(c)
        val before = container
        container = c
        para(text, 17f).apply { setTextColor(Color.WHITE); setTextIsSelectable(true) }
        body()
        container = before
    }

    /** Tout lire à voix haute, et de quoi l'arrêter. */
    private fun listen(text: String) {
        val read = { t: String -> VoiceService.instance?.read(t) ?: QuietDaniel.read(this, t) }
        button("Écouter la réponse") { read(TextUtil.aloud(text)) }.icon(R.drawable.ic_volume).tag = "question:ecouter"
        container.addView(TalkButton(this, wanted = { true }) { read(it) }.apply { background = round(FIELD, dp(12)); minHeight = dp(44) }, lpFull(dp(6)))
    }

    private fun others() = section("Autres questions", R.drawable.ic_help) {
        button("Voir la liste") { open(intent(this)) }.tag = "question:liste"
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
            ReadyAnswers.Go.WhatsApp -> whatsApp()?.let { open(it) }
        }
    }

    /** Le premier qui s'ouvre sur ce téléphone. */
    private fun first(vararg intents: Intent) {
        if (intents.none { try { startActivity(it); true } catch (_: Exception) { false } }) toast("Impossible d'ouvrir cet écran sur ce téléphone", true)
    }

    private fun whatsApp(): Intent? = WHATSAPP.firstNotNullOfOrNull { packageManager.getLaunchIntentForPackage(it) }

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
        said = CommandProcessor.ASK_NUMBER
        topBar(ReadyAnswers.question(ReadyAnswers.NUMBER), "Rien n'est envoyé : je lis ses premiers chiffres")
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

    private fun show(result: LinearLayout, n: String) {
        val v = UnknownNumber.about(n, PhoneActions(this).nameOf(n))
        said = v.said
        result.removeAllViews()
        result.visibility = View.VISIBLE
        val careful = v.kind == UnknownNumber.Kind.AUTOMATIC || v.kind == UnknownNumber.Kind.PAID || v.kind == UnknownNumber.Kind.FOREIGN
        val before = container
        container = result
        result.addView(TextView(this).apply {
            tag = "numero:titre"
            text = v.title; textSize = 19f; setTypeface(typeface, Typeface.BOLD); setTextColor(Color.WHITE)
            icon(if (careful) R.drawable.ic_warning else R.drawable.ic_phone, if (careful) AMBER else CYAN)
        })
        para(v.number, 15f).tag = "numero:affiche"
        para(v.why, 16f).apply { tag = "numero:raison"; setTextColor(Color.WHITE) }
        v.tips.forEach { para(it, 15f) }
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
        container = before
        result.announceForAccessibility(v.said)
        (page.parent as? ScrollView)?.let { s -> s.post { s.smoothScrollTo(0, 0) } }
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
        val lines = GuideText.onPaper(steps)
        short(CommandProcessor.WRITTEN) {
            lines.forEachIndexed { i, s -> para("${i + 1}. $s", 16f).tag = "question:etape$i" }
            steps.lastOrNull()?.takeIf { it.act == Act.END && steps.size > 1 }?.let { para(it.say, 15f) }
            button("Me le montrer à l'écran", primary = true) {
                if (accessibilityEnabled()) sendToDaniel("montre-moi comment $goal") else openAccessibility()
            }.icon(R.drawable.ic_eye).tag = "question:montrer"
            onlyIf({ !accessibilityEnabled() }) { para("Pour entourer chaque bouton sur ton écran, il me faut le contrôle de l'écran (accessibilité).", 13f) }
            listen(lines.joinToString("\n\n"))
        }
        others()
    }
}
