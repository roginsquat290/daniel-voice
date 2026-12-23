package com.daniel.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

/**
 * Missions longues et journal.
 *
 * Une mission est une tâche en plusieurs étapes que Daniel mène seul (« occupe-toi de retrouver mes factures du mois
 * et fais-m'en un récapitulatif ») : il établit un plan, enchaîne les gestes, note ce qu'il trouve, demande ton accord
 * avant tout envoi ou suppression, puis se relit avant de rendre compte. Chaque tâche confiée à l'IA est inscrite au
 * journal, étape par étape, avec ce qui a été vérifié.
 */
object Missions {

    enum class Status(val label: String) {
        RUNNING("En cours"), DONE("Terminée"), STOPPED("Arrêtée"), CANCELLED("Annulée")
    }

    data class Step(val time: Long, val text: String, val ok: Boolean = true)

    data class Mission(
        val id: Long,
        val goal: String,
        val mission: Boolean,
        val started: Long,
        var ended: Long = 0,
        var status: Status = Status.RUNNING,
        val plan: MutableList<String> = mutableListOf(),
        val steps: MutableList<Step> = mutableListOf(),
        val notes: MutableList<String> = mutableListOf(),
        var report: String = "",
        /** null = pas de relecture (tâche simple ou pas d'IA disponible pour relire). */
        var verified: Boolean? = null,
        var check: String = "",
        /** Envois, paiements, suppressions… faits avec l'accord de l'utilisateur. null : journal d'avant la 1.14.1, qui ne les notait pas. */
        val acts: MutableList<String>? = mutableListOf(),
    )

    data class Verdict(val ok: Boolean, val missing: String, val report: String)

    const val MAX_KEPT = 30
    const val MAX_STEPS_KEPT = 120
    const val MAX_NOTES = 40

    // ------------------------------------------------------------------ reconnaissance de la demande

    private val TRIGGER = Regex(
        "^\\s*(?:daniel\\s*,?\\s*)?(?:" +
            "(?:lance|démarre|demarre|commence|crée|cree)(?: une| la)? (?:nouvelle )?mission|nouvelle mission|en mission|mission|" +
            "occupe[- ]toi(?: de| d'|d’)?|charge[- ]toi(?: de| d'|d’)?|" +
            "prends ton temps(?: pour| et)?|(?:fais |fais-le |fais le )?en arri[eè]re[- ]plan|" +
            "pendant que je fais autre chose|sans que je touche (?:au|le) t[ée]l[ée]phone" +
            ")\\s*[:,]?\\s*(.+)$",
        RegexOption.IGNORE_CASE
    )

    /** « mission : … », « occupe-toi de … », « prends ton temps pour … » → la tâche à mener, sinon null. */
    fun request(raw: String): String? {
        val g = TRIGGER.find(raw.trim())?.groupValues?.get(1)?.trim()?.trim(',', '.', ' ') ?: return null
        // « occupe-toi bien » n'est pas une tâche : il faut au moins deux mots
        if (g.split(Regex("\\s+")).size < 2) return null
        return g.replaceFirstChar { it.uppercase() }
    }

    private val LONG_WORDS = Regex(
        "\\b(recapitulatif|recap|recapitule|tableau|rassemble|compile|synthese|fais (moi )?(la|une) liste|dresse (la|une) liste|" +
            "toutes mes|tous mes|toutes les|tous les|chaque|compare|fais le point|fais un point|bilan de mes)\\b"
    )
    private val RISKY_WORDS = Regex("\\b(supprim|efface|vide|range|trie|deplace|desinstall|paie|paye|achete|commande)")

    /**
     * Une demande en plusieurs temps qui mérite le mode mission sans le dire (« retrouve mes factures et fais un tableau »).
     * Jamais pour une suppression, un rangement ou un achat : ceux-là gardent leurs commandes prudentes.
     */
    fun looksLikeMission(n: String): Boolean {
        val words = n.trim().split(Regex("\\s+")).size
        return words >= 6 && LONG_WORDS.containsMatchIn(n) && !RISKY_WORDS.containsMatchIn(n)
    }

    fun isJournalRequest(n: String) = Regex(
        "^((ouvre|montre|affiche|lis)( moi)? )?(le |mon )?(journal( des missions| de daniel)?|mes missions|les missions|historique des (missions|taches))$|" +
            "^qu (est ce que tu as|as tu) fait( aujourd hui)?$"
    ).containsMatchIn(n)

    fun isStatusRequest(n: String) = Regex(
        "^(ou en est|ou en es)( tu| la mission| ma mission| ta mission)?$|^(ou|comment) (en )?est la mission$|^ca avance$|^tu en es ou$"
    ).containsMatchIn(n)

    // ------------------------------------------------------------------ relecture finale

    /** Réponse de l'IA à la relecture : {"ok":true,"missing":"","report":"…"}. Une réponse illisible n'est pas validée. */
    fun parseVerdict(text: String): Verdict? {
        val t = text.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val s = t.indexOf('{')
        val e = t.lastIndexOf('}')
        if (s < 0 || e <= s) return null
        return try {
            val o = JSONObject(t.substring(s, e + 1))
            Verdict(o.optBoolean("ok", false), o.optString("missing").trim(), o.optString("report").trim())
        } catch (_: Exception) {
            null
        }
    }

    const val VERIFY_FIRST = 5
    const val VERIFY_LAST = 25

    /** Identifiant de notification et requestCode dérivés de l'identifiant de mission (sans collision en pratique). */
    fun notificationId(id: Long): Int = (id xor (id ushr 32)).toInt()

    fun verifyPrompt(goal: String, plan: List<String>, history: List<String>, notes: List<String>, summary: String) = buildString {
        append("Mission demandée : « ").append(goal).append(" »\n")
        if (plan.isNotEmpty()) append("Plan prévu :\n").append(plan.joinToString("\n") { "- $it" }).append('\n')
        append("Étapes faites :\n")
        // Les premières étapes (le début du travail) et les dernières ; le milieu est signalé, jamais caché en silence
        if (history.size <= VERIFY_FIRST + VERIFY_LAST) history.forEach { append("- ").append(it.take(300)).append('\n') }
        else {
            history.take(VERIFY_FIRST).forEach { append("- ").append(it.take(300)).append('\n') }
            val omitted = history.size - VERIFY_FIRST - VERIFY_LAST
            append("- (").append(omitted).append(" étape").append(if (omitted > 1) "s" else "").append(" omise").append(if (omitted > 1) "s" else "").append(" ici)\n")
            history.takeLast(VERIFY_LAST).forEach { append("- ").append(it.take(300)).append('\n') }
        }
        if (notes.isNotEmpty()) append("Informations notées :\n").append(notes.joinToString("\n") { "- $it" }).append('\n')
        append("Résumé de l'agent : ").append(summary)
    }

    val VERIFY_SYSTEM = """
Tu relis le travail d'un assistant qui vient de mener une mission sur un téléphone Android, pour son utilisateur francophone.
Vérifie, d'après les étapes et les informations notées, si la mission demandée est vraiment accomplie en entier.
Ne suppose rien qui n'apparaît pas dans les étapes.
Réponds UNIQUEMENT en JSON : {"ok": true, "missing": "", "report": ""}
- "ok" : true seulement si tout ce qui était demandé a été fait.
- "missing" : si ok vaut false, ce qui manque, en une phrase d'instruction (ex : « il reste à ajouter le rendez-vous de mardi »).
- "report" : le compte rendu final pour l'utilisateur, clair et court, avec les résultats utiles
  (le récapitulatif demandé, les chiffres, ce qui a été ajouté). Pas d'emoji. Jamais de numéro de téléphone complet.
""".trimIndent()

    // ------------------------------------------------------------------ journal (stockage)

    private fun sp(ctx: Context) = ctx.getSharedPreferences("missions", Context.MODE_PRIVATE)

    @Synchronized
    fun all(ctx: Context): List<Mission> = decodeAll(sp(ctx).getString("list", "[]") ?: "[]")

    fun get(ctx: Context, id: Long) = all(ctx).firstOrNull { it.id == id }

    @Synchronized
    fun save(ctx: Context, m: Mission) {
        val list = all(ctx).filter { it.id != m.id }.toMutableList()
        list.add(0, m)
        sp(ctx).edit().putString("list", encodeAll(list.sortedByDescending { it.started }.take(MAX_KEPT))).apply()
    }

    @Synchronized
    fun remove(ctx: Context, id: Long) {
        sp(ctx).edit().putString("list", encodeAll(all(ctx).filter { it.id != id })).apply()
    }

    @Synchronized
    fun clear(ctx: Context) {
        sp(ctx).edit().putString("list", "[]").apply()
    }

    /** Une tâche restée « en cours » après un arrêt brutal de Daniel est marquée arrêtée. */
    @Synchronized
    fun closeStale(ctx: Context, runningId: Long?) {
        val list = all(ctx)
        if (list.none { it.status == Status.RUNNING && it.id != runningId }) return
        list.forEach { if (it.status == Status.RUNNING && it.id != runningId) { it.status = Status.STOPPED; it.ended = it.ended.takeIf { e -> e > 0 } ?: it.started } }
        sp(ctx).edit().putString("list", encodeAll(list)).apply()
    }

    fun encode(m: Mission): JSONObject = JSONObject()
        .put("id", m.id).put("goal", m.goal).put("mission", m.mission)
        .put("started", m.started).put("ended", m.ended).put("status", m.status.name)
        .put("plan", JSONArray(m.plan)).put("notes", JSONArray(m.notes))
        .put("steps", JSONArray().also { a -> m.steps.forEach { a.put(JSONObject().put("t", it.time).put("x", it.text).put("ok", it.ok)) } })
        .put("report", m.report).put("check", m.check)
        .also { if (m.verified != null) it.put("verified", m.verified); if (m.acts != null) it.put("acts", JSONArray(m.acts)) }

    fun decode(o: JSONObject): Mission {
        fun strings(a: JSONArray?) = MutableList(a?.length() ?: 0) { a!!.optString(it) }
        val steps = o.optJSONArray("steps")
        return Mission(
            id = o.optLong("id"), goal = o.optString("goal"), mission = o.optBoolean("mission"),
            started = o.optLong("started"), ended = o.optLong("ended"),
            status = runCatching { Status.valueOf(o.optString("status")) }.getOrDefault(Status.STOPPED),
            plan = strings(o.optJSONArray("plan")), notes = strings(o.optJSONArray("notes")),
            steps = MutableList(steps?.length() ?: 0) { i ->
                val s = steps!!.optJSONObject(i) ?: JSONObject()
                Step(s.optLong("t"), s.optString("x"), s.optBoolean("ok", true))
            },
            report = o.optString("report"), check = o.optString("check"),
            verified = if (o.has("verified")) o.optBoolean("verified") else null,
            acts = o.optJSONArray("acts")?.let(::strings),
        )
    }

    fun encodeAll(list: List<Mission>): String = JSONArray().also { a -> list.forEach { a.put(encode(it)) } }.toString()

    fun decodeAll(s: String): List<Mission> = try {
        val a = JSONArray(s)
        (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(::decode) }
    } catch (_: Exception) {
        emptyList()
    }

    // ------------------------------------------------------------------ textes

    fun duration(m: Mission): String {
        val ms = ((if (m.ended > 0) m.ended else System.currentTimeMillis()) - m.started).coerceAtLeast(0)
        val s = ms / 1000
        return when {
            s < 60 -> "$s s"
            s < 3600 -> "${s / 60} min" + if (s % 60 == 0L) "" else " ${s % 60} s"
            else -> "${s / 3600} h" + if ((s % 3600) / 60 == 0L) "" else " ${(s % 3600) / 60} min"
        }
    }

    fun checkText(m: Mission): String = when (m.verified) {
        true -> "Relue par Daniel"
        false -> "Relue : incomplète" + (m.check.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "")
        null -> if (m.mission && m.status == Status.DONE) "Pas de relecture possible" else ""
    }

    /** Ce qui engage l'utilisateur, une ligne par geste ; le même geste fait plusieurs fois n'est écrit qu'une fois. Vide : journal ancien. */
    fun actLines(m: Mission): List<String> {
        val acts = m.acts ?: return emptyList()
        if (acts.isEmpty()) return if (m.status == Status.RUNNING) emptyList() else listOf("Aucun envoi, paiement ni suppression repéré.")
        return acts.groupingBy { it }.eachCount().map { (t, n) -> if (n > 1) "$t ($n fois)" else t }
    }

    /** Ce que Daniel répond à « où en es-tu ? ». */
    fun statusSpeech(m: Mission?): String {
        if (m == null || m.status != Status.RUNNING) return "Aucune mission en cours. Dis « journal des missions » pour voir les précédentes."
        Questions.current?.let { return "J'attends ta réponse. ${it.text}" }
        val done = m.steps.size
        val last = m.steps.lastOrNull()?.text?.let { " Dernière étape : $it." } ?: ""
        val plan = if (m.plan.isNotEmpty()) " Le plan compte ${m.plan.size} parties." else ""
        return "Mission en cours depuis ${duration(m)} : ${m.goal}. $done geste${if (done > 1) "s" else ""} faits.$plan$last"
    }

    // ------------------------------------------------------------------ fin de mission : notification

    private const val CHANNEL = "daniel_missions"

    fun notifyDone(ctx: Context, m: Mission) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Missions de Daniel", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val open = PendingIntent.getActivity(
            ctx, notificationId(m.id), MissionsActivity.intent(ctx, m.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = m.report.ifBlank { m.goal }
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(ctx, CHANNEL)
        else @Suppress("DEPRECATION") Notification.Builder(ctx)
        val n = b.setSmallIcon(R.drawable.ic_check)
            .setContentTitle("Mission ${m.status.label.lowercase()} : ${m.goal.take(60)}")
            .setContentText(text.take(120))
            .setStyle(Notification.BigTextStyle().bigText(text.take(1500)))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            nm.notify(notificationId(m.id), n)
        } catch (_: SecurityException) {
            // notifications refusées : le compte rendu reste dans le journal
        }
    }
}
