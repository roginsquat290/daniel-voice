package com.daniel.voice

import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import android.provider.ContactsContract
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Voir puis agir : à partir du texte lu sur une affiche, une carte de visite, une facture ou une boîte de médicament,
 * Daniel propose l'action suivante (agenda, contact, rappel) et ne la fait que si tu dis oui.
 * Chaque action ouvre l'écran d'Android prérempli (agenda, contacts) : rien n'est enregistré sans ta validation.
 */
object SeeAndAct {

    enum class Kind { EVENT, CONTACT, REMINDER }

    /** Une action proposée. [start] en millisecondes (0 = inconnue). */
    data class Proposal(
        val kind: Kind, val question: String, val title: String,
        val start: Long = 0L, val allDay: Boolean = false, val place: String? = null,
        val name: String? = null, val phone: String? = null, val email: String? = null, val company: String? = null,
        val note: String? = null
    )

    internal val AI_SYSTEM = """
Tu aides Daniel, l'assistant d'un téléphone Android. Voici le texte lu par la caméra (affiche, invitation, carte de visite, facture,
avis d'échéance, ordonnance, boîte de médicament, ticket, étiquette). Propose UNE action utile, ou aucune, en JSON uniquement :
{"type":"event|contact|reminder|none","title":"titre court","date":"AAAA-MM-JJ"|null,"time":"HH:MM"|null,"place":"lieu"|null,
"name":"nom"|null,"phone":"numéro"|null,"email":"adresse"|null,"company":"entreprise"|null,"note":"détail utile (montant, posologie)"|null,
"question":"question courte au tutoiement, ex. Je vois un concert le 14 mars à 20 h. Je l'ajoute à ton agenda ?"}
- event : un événement daté (concert, rendez-vous, réunion, spectacle).
- contact : une carte de visite ou des coordonnées.
- reminder : une échéance à ne pas oublier (facture à payer avant une date, renouvellement, prise de médicament). Mets la date du rappel.
- none : rien d'utile à faire. N'invente jamais une date, un numéro ou un nom qui n'est pas dans le texte.
""".trim()

    /** Analyse par l'IA (bloquant, hors fil principal). Si l'IA manque ou échoue, règles locales. */
    fun propose(ctx: Context, text: String, now: Long = System.currentTimeMillis()): Proposal? {
        val clean = text.trim()
        if (clean.length < 6) return null
        if (AiText.ready(ctx, "chat")) {
            try {
                val today = SimpleDateFormat("EEEE d MMMM yyyy", Locale.FRANCE).format(Date(now))
                val raw = AiText.ask(ctx, AI_SYSTEM, "Date du jour : $today\nTexte lu :\n${clean.take(2500)}", usage = "chat", json = true)
                val start = raw.indexOf('{'); val end = raw.lastIndexOf('}')
                if (start >= 0 && end > start) return parseJson(raw.substring(start, end + 1))
            } catch (_: Exception) {
            }
        }
        return fromText(clean, now)
    }

    /** Lit la réponse JSON de l'IA (logique pure, testée). null si rien n'est à faire. */
    fun parseJson(raw: String): Proposal? {
        val j = try { JSONObject(raw) } catch (_: Exception) { return null }
        fun str(k: String) = if (j.has(k) && !j.isNull(k)) j.optString(k).trim().takeIf { it.isNotBlank() && it != "null" } else null
        val kind = when (str("type")) {
            "event" -> Kind.EVENT; "contact" -> Kind.CONTACT; "reminder" -> Kind.REMINDER; else -> return null
        }
        val date = str("date")?.let { parseIso(it) }
        val time = str("time")?.let { Regex("^(\\d{1,2})[:h](\\d{2})?$").find(it) }
        var start = 0L
        var allDay = false
        if (date != null) {
            val c = Calendar.getInstance().apply { timeInMillis = date }
            if (time != null) {
                c.set(Calendar.HOUR_OF_DAY, time.groupValues[1].toInt().coerceIn(0, 23))
                c.set(Calendar.MINUTE, time.groupValues[2].ifEmpty { "0" }.toInt().coerceIn(0, 59))
            } else if (kind == Kind.REMINDER) c.set(Calendar.HOUR_OF_DAY, 9) else allDay = true
            start = c.timeInMillis
        }
        val name = str("name")
        val phone = str("phone")
        val email = str("email")
        if (kind == Kind.CONTACT && name == null && phone == null && email == null) return null
        if (kind != Kind.CONTACT && start == 0L) return null
        val title = str("title") ?: name ?: return null
        return Proposal(
            kind, str("question") ?: defaultQuestion(kind, title, start, allDay), title, start, allDay,
            str("place"), name, phone, email, str("company"), str("note")
        )
    }

    internal fun parseIso(s: String): Long? {
        val m = Regex("^(\\d{4})-(\\d{2})-(\\d{2})").find(s) ?: return null
        return Calendar.getInstance().apply {
            clear()
            set(m.groupValues[1].toInt(), m.groupValues[2].toInt() - 1, m.groupValues[3].toInt(), 0, 0, 0)
        }.timeInMillis
    }

    private val MONTHS = listOf("janvier", "fevrier", "mars", "avril", "mai", "juin", "juillet", "aout", "septembre", "octobre", "novembre", "decembre")

    /** Règles locales, sans IA : coordonnées (contact) ou date française (événement). */
    fun fromText(text: String, now: Long = System.currentTimeMillis()): Proposal? {
        val n = TextUtil.norm(text)
        val email = Regex("[\\w.+-]+@[\\w-]+\\.[\\w.]{2,}").find(text)?.value
        val phone = Regex("(?:\\+33\\s?|0)[1-9](?:[\\s.-]?\\d{2}){4}").find(text)?.value
        if (email != null || phone != null) {
            val name = text.lines().map { it.trim() }.firstOrNull { l ->
                l.split(' ').size in 2..4 && l.none { it.isDigit() } && !l.contains('@') && l.first().isUpperCase()
            }
            val who = name ?: email ?: phone!!
            return Proposal(Kind.CONTACT, "Je vois les coordonnées de $who. Je crée le contact ?", who, name = name, phone = phone, email = email)
        }
        val d = Regex("\\b(\\d{1,2})(?:er)? (${MONTHS.joinToString("|")})(?: (\\d{4}))?(?:.{0,12}?\\b(\\d{1,2}) ?h ?(\\d{2})?)?").find(n) ?: return null
        val c = Calendar.getInstance().apply { timeInMillis = now }
        val year = d.groupValues[3].toIntOrNull() ?: c.get(Calendar.YEAR)
        c.clear()
        c.set(year, MONTHS.indexOf(d.groupValues[2]), d.groupValues[1].toInt())
        val hasTime = d.groupValues[4].isNotEmpty()
        if (hasTime) {
            c.set(Calendar.HOUR_OF_DAY, d.groupValues[4].toInt().coerceIn(0, 23))
            c.set(Calendar.MINUTE, d.groupValues[5].ifEmpty { "0" }.toInt().coerceIn(0, 59))
        }
        // Une date sans année déjà passée : c'est l'an prochain
        if (d.groupValues[3].isEmpty() && c.timeInMillis < now - 86_400_000L) c.add(Calendar.YEAR, 1)
        val title = text.lines().map { it.trim() }.firstOrNull { it.length in 3..60 && it.any { ch -> ch.isLetter() } } ?: "Événement"
        return Proposal(Kind.EVENT, defaultQuestion(Kind.EVENT, title, c.timeInMillis, !hasTime), title, c.timeInMillis, !hasTime)
    }

    fun defaultQuestion(kind: Kind, title: String, start: Long, allDay: Boolean): String {
        val whenText = if (start == 0L) "" else {
            val c = Calendar.getInstance().apply { timeInMillis = start }
            val day = SimpleDateFormat("d MMMM", Locale.FRANCE).format(Date(start))
            val min = c.get(Calendar.MINUTE)
            " le $day" + if (allDay) "" else " à ${c.get(Calendar.HOUR_OF_DAY)} h" + (if (min > 0) String.format(Locale.FRANCE, " %02d", min) else "")
        }
        return when (kind) {
            Kind.EVENT -> "Je vois « $title »$whenText. Je l'ajoute à ton agenda ?"
            Kind.REMINDER -> "Je te mets un rappel « $title »$whenText ?"
            Kind.CONTACT -> "Je crée le contact $title ?"
        }
    }

    /** Réponse « oui » à la voix. */
    fun isYes(answer: String): Boolean =
        Regex("^(oui|ouais|ok|okay|d accord|vas y|bien sur|volontiers|fais le|ajoute|cree|yes)\\b").containsMatchIn(TextUtil.norm(answer).replace("'", " ").trim())

    /** Fin de l'événement : le lendemain à minuit pour une journée entière, sinon 15 min (rappel) ou 2 h. */
    fun endTime(p: Proposal): Long =
        if (p.allDay) Calendar.getInstance().apply { timeInMillis = p.start; add(Calendar.DAY_OF_YEAR, 1) }.timeInMillis
        else p.start + if (p.kind == Kind.REMINDER) 15 * 60_000L else 2 * 3_600_000L

    /** L'écran d'Android prérempli : l'utilisateur vérifie et enregistre lui-même. */
    fun intent(p: Proposal): Intent = when (p.kind) {
        Kind.CONTACT -> Intent(ContactsContract.Intents.Insert.ACTION).apply {
            type = ContactsContract.RawContacts.CONTENT_TYPE
            p.name?.let { putExtra(ContactsContract.Intents.Insert.NAME, it) }
            p.phone?.let { putExtra(ContactsContract.Intents.Insert.PHONE, it) }
            p.email?.let { putExtra(ContactsContract.Intents.Insert.EMAIL, it) }
            p.company?.let { putExtra(ContactsContract.Intents.Insert.COMPANY, it) }
            p.note?.let { putExtra(ContactsContract.Intents.Insert.NOTES, it) }
        }
        else -> Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, if (p.kind == Kind.REMINDER) "Rappel : ${p.title}" else p.title)
            if (p.start > 0) {
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, p.start)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endTime(p))
                putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, p.allDay)
            }
            p.place?.let { putExtra(CalendarContract.Events.EVENT_LOCATION, it) }
            p.note?.let { putExtra(CalendarContract.Events.DESCRIPTION, it) }
            putExtra(CalendarContract.Events.HAS_ALARM, 1)
        }
    }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
