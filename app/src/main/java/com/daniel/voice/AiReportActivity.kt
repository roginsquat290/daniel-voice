package com.daniel.voice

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
 * ce qui part, choisit pourquoi, et envoie sans quitter Daniel. Rien n'est envoyé sans qu'elle touche « Envoyer ».
 */
class AiReportActivity : DanielScreen() {

    companion object {
        private const val EXTRA_ANSWER = "reponse"
        val REASONS = listOf("dangereuse" to "Dangereuse", "choquante" to "Choquante ou insultante", "fausse" to "Fausse", "autre" to "Autre chose")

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
            URLEncoder.encode(field, "UTF-8") + "=" + URLEncoder.encode("Daniel $version\nRaison : $reason\n\n$text", "UTF-8")
    }

    override val showsReplies get() = false
    private var reason = REASONS.first().first

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen()
        topBar("Signaler une réponse", "L'IA peut se tromper. Dis-nous quand elle dérape")
        lateinit var text: EditText
        section("Pourquoi ?", R.drawable.ic_warning) { radios(REASONS, reason) { reason = it }.let { g: RadioGroup -> g.tag = "signaler:raison" } }
        section("Ce qui sera envoyé", R.drawable.ic_edit) {
            para("Relis, et efface ce qui est privé. Seul ce texte part, avec la raison et la version de Daniel.")
            text = field("La réponse de l'IA", intent.getStringExtra(EXTRA_ANSWER).orEmpty()).apply { isSingleLine = false; minLines = 3; maxLines = 10; tag = "signaler:texte" }
        }
        button("Envoyer", primary = true) {
            val t = text.text.toString().trim()
            if (t.isEmpty()) toast("Écris ce que tu veux signaler.") else send(t)
        }.icon(R.drawable.ic_send).apply { tag = "signaler:envoyer" }
    }

    private fun send(t: String) {
        val label = REASONS.first { it.first == reason }.second
        val body = body(BuildConfig.REPORT_FIELD, label, t, Updater.currentVersion(this))
        toast("Envoi…")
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
                if (ok) { toast("Merci, c'est envoyé.", true); finish() }
                // Pas de réseau, ou formulaire non configuré : le même texte, par e-mail
                else if (BuildConfig.CONTACT.isNotBlank()) open(
                    Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${BuildConfig.CONTACT}"))
                        .putExtra(Intent.EXTRA_SUBJECT, "Daniel : réponse de l'IA à signaler").putExtra(Intent.EXTRA_TEXT, "Raison : $label\n\n$t")
                ) else toast("L'envoi n'a pas marché. Vérifie ta connexion et réessaie.", true)
            }
        }.start()
    }
}
