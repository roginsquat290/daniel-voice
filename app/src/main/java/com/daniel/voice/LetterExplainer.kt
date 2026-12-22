package com.daniel.voice

import android.content.Context
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Courrier expliqué : une lettre papier (impôts, banque, assurance, facture, administration) photographiée,
 * expliquée en mots simples : qui écrit, ce que ça dit, ce qu'il faut faire et avant quand.
 * Daniel propose ensuite un rappel avant l'échéance. La partie « lire la réponse de l'IA » est pure et testée.
 */
object LetterExplainer {

    data class Explanation(
        val from: String, val summary: String, val todo: String,
        val deadline: Long?, val amount: String?, val scam: Boolean
    )

    const val AI_SYSTEM =
        "Tu expliques un courrier papier (impôts, banque, assurance, facture, administration, santé, école) à une personne, " +
            "en français très simple, au tutoiement, sans jargon. Voici le texte lu sur la photo. Réponds uniquement en JSON : " +
            "{\"from\": \"qui écrit, court\", \"summary\": \"ce que dit le courrier, deux phrases simples au plus\", " +
            "\"todo\": \"ce qu'il faut faire, une phrase, ou vide s'il n'y a rien à faire\", \"deadline\": \"AAAA-MM-JJ ou null\", " +
            "\"amount\": \"montant à payer ou à recevoir, ex. 82,40 euros, ou null\", \"scam\": true si le courrier semble être une arnaque, sinon false}"

    fun parse(raw: String): Explanation? = try {
        val o = JSONObject(raw.substring(raw.indexOf('{'), raw.lastIndexOf('}') + 1))
        fun str(k: String) = o.optString(k).trim().takeUnless { it.isEmpty() || it == "null" }
        val summary = str("summary") ?: return null
        Explanation(
            str("from") ?: "", summary, str("todo") ?: "",
            str("deadline")?.let { SeeAndAct.parseIso(it) }, str("amount"), o.optBoolean("scam", false)
        )
    } catch (_: Exception) {
        null
    }

    private fun day(ms: Long) = SimpleDateFormat("EEEE d MMMM", Locale.FRENCH).format(Date(ms))

    /** Ce que Daniel dit. */
    fun speech(e: Explanation): String {
        val sb = StringBuilder()
        if (e.scam) sb.append("Attention, ce courrier ressemble à une arnaque. ")
        if (e.from.isNotBlank()) sb.append("Ce courrier vient de ").append(e.from.trimEnd('.')).append(". ")
        sb.append(e.summary.trim().let { if (it.endsWith('.')) it else "$it." }).append(' ')
        if (e.todo.isNotBlank()) {
            sb.append("Ce que tu dois faire : ").append(e.todo.trim().trimEnd('.'))
            e.deadline?.let { sb.append(", avant le ").append(day(it)) }
            sb.append(". ")
        }
        e.amount?.let { sb.append("Montant : ").append(it.trimEnd('.')).append(". ") }
        return sb.toString().trim()
    }

    /** Rappel proposé : trois jours avant l'échéance à 9 h (ou la veille si elle est proche), jamais dans le passé. */
    fun reminder(e: Explanation, now: Long = System.currentTimeMillis()): SeeAndAct.Proposal? {
        val d = e.deadline ?: return null
        if (e.todo.isBlank() || e.scam) return null
        val c = Calendar.getInstance().apply { timeInMillis = d; set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0) }
        val end = c.timeInMillis
        if (end < now) return null
        c.add(Calendar.DAY_OF_YEAR, -3)
        if (c.timeInMillis < now) { c.timeInMillis = end; c.add(Calendar.DAY_OF_YEAR, -1) }
        if (c.timeInMillis < now) c.timeInMillis = end
        val title = e.todo.trim().trimEnd('.').let { if (e.from.isNotBlank()) "$it (${e.from.trimEnd('.')})" else it }.take(90)
        return SeeAndAct.Proposal(
            SeeAndAct.Kind.REMINDER, "Je mets un rappel le ${day(c.timeInMillis)}, avant l'échéance ?", title,
            start = c.timeInMillis, note = listOfNotNull(e.amount, e.summary).joinToString(" - ")
        )
    }

    private val HIDDEN = listOf(
        Regex("\\b[A-Z]{2}\\d{2}(?: ?[A-Z0-9]{4}){3,7}(?: ?[A-Z0-9]{1,3})?\\b") to "[compte caché]",
        Regex("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+") to "[adresse cachée]",
        Regex("\\b[12] ?\\d{2} ?\\d{2} ?\\d[\\dAB] ?\\d{3} ?\\d{3}(?: ?\\d{2})?\\b") to "[numéro caché]",
        Regex("\\b\\d{4}(?:[ -]?\\d{4}){3}\\b") to "[carte cachée]",
        Regex("(?:\\+33 ?|\\b0)[1-9](?:[ .-]?\\d{2}){4}\\b") to "[téléphone caché]",
        Regex("\\b\\d{9,}\\b") to "[numéro caché]",
    )

    /** Le texte sans les numéros de compte, de carte, de sécurité sociale ou de téléphone : inutiles pour expliquer. */
    fun redact(text: String): String = HIDDEN.fold(text) { t, (r, by) -> r.replace(t, by) }

    /**
     * Explication par l'IA (bloquant). null si le texte est trop court ou si l'IA ne répond pas.
     * [agreed] : la personne a accepté que ce courrier, même personnel, parte vers une IA en ligne.
     */
    fun explain(ctx: Context, text: String, agreed: Boolean = false): Explanation? {
        if (text.trim().length < 60 || !AiText.ready(ctx, "chat")) return null
        return parse(AiText.ask(ctx, AI_SYSTEM, redact(text).take(4000), json = true, agreed = agreed))
    }
}
