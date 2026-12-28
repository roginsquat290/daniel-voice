package com.daniel.voice

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Vérifier un message : SMS, mail, lien ou capture d'écran. On colle le texte, ou on le partage à Daniel depuis n'importe
 * quelle appli (« Partager », ou texte sélectionné puis « Vérifier avec Daniel »). Aucune autorisation n'est nécessaire et
 * l'analyse se fait sur le téléphone. Le message vient d'un inconnu : il est seulement lu, jamais pris pour une demande.
 */
class ScamActivity : DanielScreen() {

    companion object {
        const val TITLE = "Vérifier un message"
        private const val EXTRA_VICTIM = "victime"
        private const val MAX = 8000

        fun open(ctx: Context, text: String? = null, victim: Boolean = false) {
            try {
                ctx.startActivity(
                    Intent(ctx, ScamActivity::class.java).putExtra(Intent.EXTRA_TEXT, text).putExtra(EXTRA_VICTIM, victim)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
            } catch (_: Exception) {
            }
        }
    }

    private lateinit var result: LinearLayout
    private lateinit var steps: LinearLayout
    private lateinit var input: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen()
        topBar(TITLE, "SMS, mail, lien ou capture d'écran")
        result = card().apply { tag = "verif_resultat"; visibility = android.view.View.GONE }
        page.addView(result)

        section("Depuis le message, en trois gestes", R.drawable.ic_share) {
            container.tag = "verif_partage"
            listOf(
                "Garde le doigt appuyé sur le texte du message, sans toucher le lien.",
                "Touche « Partager ». Il est parfois caché derrière trois points.",
                "Choisis « Vérifier avec Daniel »."
            ).forEachIndexed { i, t -> para("${i + 1}. $t", 15f) }
            para("Une capture d'écran se partage de la même façon.", 13f)
        }

        section("Ou colle-le ici", R.drawable.ic_shield) {
            input = field("Le message qui te paraît louche", "").apply {
                tag = "verif:champ"
                contentDescription = "Message à vérifier"
                isSingleLine = false; minLines = 3; maxLines = 8
            }
            button("Coller le message copié") {
                val clip = (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).primaryClip
                val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
                if (text.isBlank()) toast("Rien n'est copié. Dans le message, garde le doigt appuyé sur le texte puis touche « Copier ».", true)
                else { input.setText(text.take(MAX)); check(text) }
            }.icon(R.drawable.ic_copy).apply { tag = "verif:coller" }
            button("Vérifier", primary = true) {
                val text = input.text.toString()
                if (text.isBlank()) toast("Colle d'abord le message à vérifier.") else check(text)
            }.icon(R.drawable.ic_shield).apply { tag = "verif:verifier"; contentDescription = "Vérifier si ce message est une arnaque" }
            para("L'analyse se fait sur ton téléphone, sans internet. Rien n'est envoyé.", 13f)
        }

        steps = section("J'ai déjà cliqué, payé ou donné un code", R.drawable.ic_warning) {
            container.tag = "verif_victime"
            para("Ça arrive à beaucoup de gens, et on peut agir. Dans l'ordre :")
            ScamDetector.STEPS.forEachIndexed { i, t -> para("${i + 1}. $t", 15f) }
            button("Appeler Info Escroqueries (gratuit)") {
                open(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${ScamDetector.HELP_NUMBER}")))
            }.icon(R.drawable.ic_phone).apply { tag = "verif:aide" }
            button("Ouvrir 17cyber.gouv.fr") { open(Intent(Intent.ACTION_VIEW, Uri.parse("https://17cyber.gouv.fr"))) }.icon(R.drawable.ic_web)
        }
        section("C'est un appel, pas un message ?", R.drawable.ic_phone) {
            para("Daniel dit d'où vient un numéro inconnu : portable, démarchage, numéro surtaxé, étranger.")
            button(ReadyAnswers.question(ReadyAnswers.NUMBER)) { open(AnswerActivity.intent(this, ReadyAnswers.question(ReadyAnswers.NUMBER))) }.icon(R.drawable.ic_search).tag = "verif:numero"
        }
        if (savedInstanceState == null) receive(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receive(intent)
    }

    /** Message reçu d'une autre appli (partage, texte sélectionné, image) ou de Daniel. */
    private fun receive(i: Intent) {
        if (i.getBooleanExtra(EXTRA_VICTIM, false)) steps.post { (page.parent as? android.widget.ScrollView)?.smoothScrollTo(0, steps.top) }
        val image = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else @Suppress("DEPRECATION") i.getParcelableExtra(Intent.EXTRA_STREAM)
        val text = listOfNotNull(
            i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString(), i.getStringExtra(Intent.EXTRA_SUBJECT), i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        ).filter { it.isNotBlank() }.joinToString("\n").take(MAX)
        when {
            text.isNotBlank() -> { input.setText(text); check(text) }
            image != null -> readImage(image)
        }
    }

    /** Capture d'écran partagée : le texte est lu sur le téléphone. */
    private fun readImage(uri: Uri) {
        // Seulement une image donnée par une autre appli, jamais un chemin de fichier ni un fichier de Daniel
        if (uri.scheme != "content" || uri.authority.orEmpty().startsWith(packageName)) { toast("Je ne peux pas lire cette image.", true); return }
        show("Je lis l'image…", emptyList(), "Un instant.", LILAC, R.drawable.ic_refresh)
        Thread {
            val text = try { decode(uri)?.let { PhotoTranslator.read(it) }.orEmpty() } catch (_: Throwable) { "" }
            ui.post {
                if (isFinishing || isDestroyed) return@post
                if (text.isBlank()) show("Je ne vois pas de texte sur cette image", emptyList(), "Essaie avec une capture d'écran plus nette, ou colle le message.", AMBER, R.drawable.ic_warning)
                else { input.setText(text.take(MAX)); check(text) }
            }
        }.start()
    }

    private fun decode(uri: Uri): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, size) }
        if (size.outWidth <= 0) return null
        var scale = 1
        while (maxOf(size.outWidth, size.outHeight) / scale > 4000) scale *= 2
        return contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = scale }) }
    }

    // ------------------------------------------------------------------ résultat

    private fun check(text: String) {
        // Un numéro tout seul n'est pas un message : c'est celui d'un appel
        UnknownNumber.only(text)?.let { open(AnswerActivity.intent(this, it)); return }
        val v = ScamDetector.analyze(text)
        show(v, text)
        // Une IA prête peut donner un second avis, mais seulement si on le demande : le message part alors chez elle
        if (AiText.ready(this, "chat")) result.addView(newButton("Demander aussi l'avis de l'IA").apply {
            icon(R.drawable.ic_ai); tag = "verif:ia"
            setOnClickListener {
                isEnabled = false; this.text = "L'IA lit le message…"
                Thread {
                    val ai = try { ScamDetector.parseAi(AiText.ask(this@ScamActivity, ScamDetector.AI_SYSTEM, text.take(3000), json = true)) } catch (_: Exception) { null }
                    ui.post {
                        if (isFinishing || isDestroyed) return@post
                        if (ai == null) { this.text = "L'IA n'a pas répondu, réessayer"; isEnabled = true }
                        else { show(ScamDetector.merge(v, ai), text); toast(if (ai.level > v.level) "L'IA est plus méfiante que moi." else "L'IA ne voit rien de plus.", true) }
                    }
                }.start()
            }
        }, lpFull(dp(6)))
    }

    private fun show(v: ScamDetector.Verdict, text: String) {
        val color = when (v.level) { 2 -> RED; 1 -> AMBER; else -> CYAN }
        show(ScamDetector.title(v), v.reasons.take(4), ScamDetector.advice(v), color, if (v.level > 0) R.drawable.ic_warning else R.drawable.ic_shield)
        if (v.level > 0) {
            result.addView(newButton("Signaler ce SMS au 33700").apply {
                icon(R.drawable.ic_send); tag = "verif:signaler"
                setOnClickListener {
                    // Transférer le SMS tel quel, sans commentaire : c'est ce que demande le service. L'envoi reste ton geste.
                    open(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${ScamDetector.REPORT_SMS}")).putExtra("sms_body", text))
                }
            }, lpFull(dp(10)))
            // La réponse automatique du 33700 pourrait passer pour une autre arnaque
            result.addView(TextView(this).apply {
                this.text = "Le SMS s'ouvre tout prêt : il ne te reste qu'à l'envoyer. Le 33700 te demandera ensuite qui te l'a envoyé, c'est normal."
                textSize = 13.5f; setTextColor(LILAC); setPadding(dp(4), dp(4), dp(4), dp(4)); setLineSpacing(0f, 1.1f)
            }, lpFull())
            result.addView(newButton("J'ai déjà cliqué ou payé").apply {
                icon(R.drawable.ic_help); tag = "verif:trop_tard"
                setOnClickListener { (page.parent as? android.widget.ScrollView)?.smoothScrollTo(0, steps.top) }
            }, lpFull(dp(6)))
        }
        (page.parent as? android.widget.ScrollView)?.post { (page.parent as? android.widget.ScrollView)?.smoothScrollTo(0, 0) }
    }

    private fun show(title: String, reasons: List<String>, advice: String, color: Int, icon: Int) {
        result.removeAllViews()
        result.visibility = android.view.View.VISIBLE
        result.addView(TextView(this).apply {
            tag = "verif:titre"
            text = title; textSize = 19f; setTypeface(typeface, Typeface.BOLD); setTextColor(Color.WHITE)
            icon(icon, color)
        })
        if (reasons.isNotEmpty()) result.addView(TextView(this).apply {
            tag = "verif:raisons"
            text = reasons.joinToString("\n") { "- " + it.replaceFirstChar { c -> c.uppercaseChar() } }
            textSize = 15.5f; setTextColor(LILAC); setPadding(0, dp(8), 0, 0); setLineSpacing(0f, 1.15f)
        })
        result.addView(TextView(this).apply {
            tag = "verif:conseil"
            text = advice; textSize = 16f; setTextColor(Color.WHITE); setPadding(0, dp(10), 0, dp(4)); setLineSpacing(0f, 1.15f)
        })
        result.announceForAccessibility("$title. ${reasons.joinToString(". ")}. $advice")
    }
}
