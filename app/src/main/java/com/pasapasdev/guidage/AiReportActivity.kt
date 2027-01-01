package com.pasapasdev.guidage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.EditText
import android.widget.RadioGroup
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Signaler une réponse de l'IA (demandé par Google Play pour les applis qui affichent des réponses d'IA) : la personne relit
 * ce qui part, choisit pourquoi, et envoie sans quitter Guidâge. Rien n'est envoyé sans qu'elle touche « Envoyer ».
 */
class AiReportActivity : AppScreen() {

    companion object {
        private const val EXTRA_ANSWER = "reponse"
        /** La raison, telle qu'elle part, et ce que la personne lit. */
        val REASONS get() = listOf("dangereuse" to tr("Dangereuse"), "choquante" to tr("Choquante ou insultante"), "fausse" to tr("Fausse"), "autre" to tr("Autre chose"))

        /** Proposé dans l'édition Google Play, dont les règles le demandent. */
        val available: Boolean get() = Edition.PLAY

        fun open(ctx: Context, answer: String) {
            try {
                ctx.startActivity(Intent(ctx, AiReportActivity::class.java).putExtra(EXTRA_ANSWER, answer.take(2000)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
            }
        }

        /** Corps du message envoyé au formulaire de l'éditeur : seulement ce que la personne a relu. */
        fun body(field: String, reason: String, text: String, version: String) =
            URLEncoder.encode(field, "UTF-8") + "=" + URLEncoder.encode("Guidâge $version\nRaison : $reason\n\n$text", "UTF-8")
    }

    private var reason = REASONS.first().first

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen()
        topBar(tr("Signaler une réponse"), tr("L'IA peut se tromper. Dis-nous quand elle dérape"))
        lateinit var text: EditText
        section(tr("Pourquoi ?"), R.drawable.ic_warning) { radios(REASONS, reason) { reason = it }.let { g: RadioGroup -> g.tag = "signaler:raison" } }
        section(tr("Ce qui sera envoyé"), R.drawable.ic_edit) {
            para(tr("Relis, et efface ce qui est privé. Seul ce texte part, avec la raison et la version de Guidâge."))
            text = field(tr("La réponse de l'IA"), intent.getStringExtra(EXTRA_ANSWER).orEmpty()).apply { isSingleLine = false; minLines = 3; maxLines = 10; tag = "signaler:texte" }
        }
        button(tr("Envoyer"), primary = true) {
            val t = text.text.toString().trim()
            if (t.isEmpty()) toast(tr("Écris ce que tu veux signaler.")) else send(t)
        }.icon(R.drawable.ic_send).apply { tag = "signaler:envoyer" }
    }

    private fun send(t: String) {
        val label = REASONS.first { it.first == reason }.second
        // La raison part toujours en français : c'est l'éditeur qui la lit
        val body = body(BuildConfig.REPORT_FIELD, reason, t, Updater.currentVersion(this))
        toast(tr("Envoi…"))
        Thread {
            val ok = try {
                BuildConfig.REPORT_URL.startsWith("https://") && (URL(BuildConfig.REPORT_URL).openConnection() as HttpURLConnection).run {
                    connectTimeout = 10_000; readTimeout = 10_000
                    requestMethod = "POST"; doOutput = true
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    outputStream.use { it.write(body.toByteArray()) }
                    responseCode in 200..299
                }
            } catch (_: Exception) {
                false
            }
            ui.post {
                if (isFinishing || isDestroyed) return@post
                if (ok) { toast(tr("Merci, c'est envoyé."), true); finish() }
                // Pas de réseau, ou formulaire non configuré : le même texte, par e-mail
                else if (BuildConfig.CONTACT.isNotBlank()) open(
                    Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${BuildConfig.CONTACT}"))
                        .putExtra(Intent.EXTRA_SUBJECT, tr("Guidâge : réponse de l'IA à signaler")).putExtra(Intent.EXTRA_TEXT, tr("Raison : {0}", label) + "\n\n$t")
                ) else toast(tr("L'envoi n'a pas marché. Vérifie ta connexion et réessaie."), true)
            }
        }.start()
    }
}
