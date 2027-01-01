package com.daniel.voice

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.DateFormat
import java.util.Calendar

/**
 * Les réflexes, « quand… alors… » : des automatisations écrites en une phrase, avec des conditions du téléphone.
 * « Quand la batterie est pleine, préviens-moi », « quand Paul m'écrit, lis-moi son message »,
 * « quand je branche mon casque, mets de la musique », « tous les jours à 8 heures, dis-moi la date ».
 * L'analyse de la phrase est pure (testée) ; [AutomationEngine] les déclenche.
 */
object Automations {

    enum class Kind {
        BATTERY_FULL, BATTERY_LOW, CHARGER_ON, CHARGER_OFF, HEADPHONES, BLUETOOTH,
        MESSAGE_FROM, APP_NOTIFICATION, WIFI_ON, WIFI_OFF, TIME
    }

    /** Ce que fait l'automatisation : prévenir, lire le message reçu, ou faire une action de [RuleActions]. */
    enum class Act { NOTIFY, READ, COMMAND }

    data class Rule(
        val id: Long,
        val phrase: String,
        val kind: Kind,
        /** Nom du contact, de l'appli, seuil de batterie, ou heure « HH:MM ». */
        val param: String,
        val act: Act,
        /** L'action, en français quelle que soit la langue : [RuleActions] la comprend, même si la personne en change. */
        val command: String,
        val enabled: Boolean = true,
        /** L'action, telle que la personne l'a écrite. */
        val shown: String = command
    )

    /** Montrés sous le champ, et quand une phrase n'est pas comprise. */
    val EXAMPLES: List<String> get() = listOf(
        tr("Quand la batterie est pleine, préviens-moi"), tr("Quand Paul m'écrit, lis-moi son message"),
        tr("Quand je branche mon casque, mets de la musique"), tr("Tous les jours à 22 h, active Ne pas déranger")
    )

    /** Ce que la personne a écrit, dans sa langue. Null si ce n'est pas un réflexe. */
    fun read(phrase: String): Rule? = (if (Lang.french) french(phrase) else Reflexes.read(phrase, Lang.now.book.gloss))?.copy(phrase = phrase.trim())

    /** La virgule sépare la condition de l'action, comme le ferait « alors » : « un message de mon petit-fils, lis-le-moi ». */
    private fun french(phrase: String): Rule? = (if (',' in phrase) parse(TextUtil.norm(phrase.replaceFirst(",", " alors "))) else null) ?: parse(TextUtil.norm(phrase))

    private val MESSAGE_APPS = listOf(
        "messaging", "mms", "sms", "whatsapp", "telegram", "signal", "messenger", "orca", "android.gm", "email", "mail", "outlook", "viber", "instagram", "snapchat"
    )

    fun isMessageApp(pkg: String): Boolean = pkg.lowercase().let { p -> MESSAGE_APPS.any { it in p } }

    private const val LEAD = "^(?:daniel )?(?:quand|lorsque|des que|chaque fois que|a chaque fois que|si|au moment ou) "

    private val ACT_NOTIFY = Regex("^(?:previens moi|previens|dis le moi|dis moi|avertis moi|alerte moi|fais moi signe|signale le moi|signale moi|notifie moi|dis le)$")
    private val ACT_READ = Regex("^(?:lis moi (?:son|le|ce|leur) (?:message|sms|mail)|lis le moi|lis le|lis moi le|lis moi ce qu (?:il|elle) (?:dit|ecrit|a ecrit)|dis moi ce qu (?:il|elle) (?:dit|ecrit|a ecrit)|lis (?:son|le) (?:message|sms))$")

    private fun clean(n: String) = n.replace("'", " ").replace(Regex("[,.;:!?]"), " ").replace(Regex("\\s+"), " ").trim()

    internal fun hour(h: String, m: String?): String? {
        val hh = h.toIntOrNull() ?: return null
        val mm = m?.toIntOrNull() ?: 0
        if (hh !in 0..23 || mm !in 0..59) return null
        return "%02d:%02d".format(hh, mm)
    }

    /**
     * Le nom de l'expéditeur (ou de l'application) peut faire plusieurs mots (« Marie Claire », « mon petit-fils »), mais aucun ne doit
     * être le début de l'action : « un sms de Paul lis moi le message » -> « paul ».
     */
    private const val NOT_ACTION =
        "(?!(?:lis|lire|dis|dire|previens|prevenir|annonce|annoncer|mets|met|mettre|ouvre|ouvrir|envoie|envoyer|" +
            "appelle|appeler|alors|fais|faire|tu|daniel|lance|lancer|joue|jouer|coupe|active|desactive|rappelle|affiche|montre|" +
            "donne|baisse|monte|augmente|allume|eteins|remets|remettre|arrete|arreter|passe|ferme|refais|il|je|peux|est)\\b)"

    /** Identifiant libre : l'heure actuelle, ou juste après le plus grand déjà pris (deux ajouts dans la même milliseconde). */
    fun nextId(now: Long, existing: Collection<Long>): Long = maxOf(now, (existing.maxOrNull() ?: 0L) + 1)

    /**
     * Phrase (normalisée, sans accents) -> règle, ou null si ce n'est pas une automatisation.
     * L'id vaut 0 : il est donné à l'enregistrement.
     */
    fun parse(n0: String): Rule? {
        val n = clean(n0)
        var kind: Kind? = null
        var param = ""
        var rest: String? = null

        // « Tous les jours à 8 heures, … » : sans « quand ». « Tous les soirs à 8 heures » : 20 heures.
        Regex("^(?:daniel )?(?:tous les (?:jours|matins|(soirs))|chaque (?:jour|matin|(soir))) a (\\d{1,2}) ?(?:h|heures?)(?: ?(\\d{1,2}))?( du soir| du matin)?(?: (.*))?$").find(n)?.let { m ->
            val (every, each, hh, mm, part, then) = m.destructured
            val evening = every.isNotEmpty() || each.isNotEmpty() || "soir" in part
            val h = hour(if (evening && (hh.toIntOrNull() ?: 0) in 4..11) "${hh.toInt() + 12}" else hh, mm.ifEmpty { null }) ?: return null
            return finish(n0, Kind.TIME, h, then)
        }
        val lead = Regex(LEAD).find(n) ?: return null
        val body = n.substring(lead.range.last + 1)
        fun on(k: Kind, p: String, paramOf: (MatchResult) -> String = { "" }): Boolean {
            val m = Regex("^(?:$p)(?: (.*))?$").find(body) ?: return false
            kind = k; param = paramOf(m); rest = m.groupValues.last(); return true
        }
        val ok =
            on(Kind.BATTERY_FULL, "(?:la |ma )?batterie (?:est |sera )?(?:pleine|chargee|completement chargee|a 100(?: pour ?cents?| %)?)|le telephone (?:est |sera )?(?:charge|completement charge)") ||
                on(Kind.BATTERY_LOW, "(?:la |ma )?batterie (?:est |passe |descend |tombe )?(?:sous|en dessous de|a|inferieure a|sous les) (\\d{1,2})(?: pour ?cents?| %)?") { it.groupValues[1] } ||
                on(Kind.BATTERY_LOW, "(?:la |ma )?batterie (?:est |devient )?(?:faible|basse|presque vide)") { "20" } ||
                on(Kind.HEADPHONES, "je (?:branche|connecte|mets|met)(?: mon| mes| le| les)? (?:casque|ecouteurs|oreillettes|airpods|buds)|(?:mon |mes |le |les )?(?:casque|ecouteurs|airpods) (?:est |sont )?(?:branches?|connectes?)") ||
                on(Kind.CHARGER_OFF, "je (?:debranche|retire|enleve)(?: le| mon)?(?: telephone| chargeur| cable)?|(?:le |mon )?telephone (?:est )?debranche|(?:le |mon )?chargeur (?:est )?debranche") ||
                on(Kind.CHARGER_ON, "je (?:branche|mets|met)(?: le| mon)? (?:telephone|chargeur|portable)(?: a charger| en charge| sur secteur)?|je (?:le )?mets (?:a|en) charge(?:r)?|(?:le |mon )?telephone (?:est )?(?:branche|en charge)|je le branche") ||
                on(Kind.BLUETOOTH, "je (?:monte|suis|rentre) (?:dans|en) (?:la |ma )?voiture|(?:la |ma )?voiture (?:est |se )?connecte(?:e)?|je me connecte (?:a|en) (?:la |ma )?voiture|je me connecte en bluetooth|(?:le )?bluetooth (?:est |se )?connecte") { "voiture" } ||
                on(Kind.WIFI_OFF, "je (?:perds|quitte|coupe) (?:le )?wi ?fi|(?:le )?wi ?fi (?:est )?(?:coupe|deconnecte|perdu)") ||
                on(Kind.WIFI_ON, "je (?:me connecte|suis connecte) (?:au|a un|a mon) wi ?fi|(?:le )?wi ?fi (?:est |se )?connecte|je (?:rentre|arrive) (?:a la maison|chez moi)") ||
                on(Kind.APP_NOTIFICATION, "(?:je recois|j ai|il y a) une notification (?:de|d|sur) ([\\p{L}0-9]+(?: $NOT_ACTION[\\p{L}0-9]+)?)") { it.groupValues[1] } ||
                on(Kind.MESSAGE_FROM, "(?:je recois|j ai|il y a) un (?:message|sms|mail|texto) (?:de|d) ((?:(?:mon|ma|mes|notre|nos|une?) )?\\p{L}+(?: $NOT_ACTION\\p{L}+){0,2})") { it.groupValues[1] } ||
                on(Kind.MESSAGE_FROM, "(\\p{L}+(?: \\p{L}+){0,3}) m (?:ecrit|envoie (?:une? )?(?:message|sms|mail|texto|photo|video)|repond|a ecrit|envoie quelque chose)") { it.groupValues[1] }
        if (!ok) return null
        val k = kind ?: return null
        // « quand je rentre à la maison » : sans localisation, Guidoigt se fie au Wi-Fi
        return finish(n0, k, param, rest ?: "")
    }

    private fun finish(phrase: String, kind: Kind, param: String, rest0: String): Rule? {
        val rest = rest0.trim().replace(Regex("^(?:alors|tu|daniel|il faut|je veux que tu|peux tu|est ce que tu peux)\\s+"), "").trim()
        if (rest.isEmpty()) return null
        val act = when {
            ACT_READ.matches(rest) -> Act.READ
            ACT_NOTIFY.matches(rest) -> Act.NOTIFY
            else -> Act.COMMAND
        }
        if (act == Act.READ && kind != Kind.MESSAGE_FROM && kind != Kind.APP_NOTIFICATION) return null
        if (kind == Kind.BATTERY_LOW && (param.toIntOrNull() ?: 0) !in 5..95) return null
        return Rule(0, phrase.trim(), kind, param, act, if (act == Act.COMMAND) rest else "")
    }

    /** Espace insécable : « 8 h 30 » ne se coupe jamais en fin de ligne. */
    private const val NBSP = '\u00A0'

    /** « 08:30 » -> « 8 h 30 », « 08:00 » -> « 8 h ». */
    fun clock(hhmm: String, unit: String): String {
        val (h, m) = hhmm.split(':').map { it.toIntOrNull() ?: 0 }.let { it[0] to it.getOrElse(1) { 0 } }
        return if (m == 0) "$h$NBSP$unit" else "$h$NBSP$unit$NBSP${"%02d".format(m)}"
    }

    /** L'heure, comme elle s'écrit ici : « 8 h 30 », « 8:30 AM », « 08:30 ». */
    private fun clock(hhmm: String): String = if (Lang.french) clock(hhmm, "h") else hhmm.split(':').let { (h, m) ->
        Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, h.toInt()); set(Calendar.MINUTE, m.toInt()) }.let { DateFormat.getTimeInstance(DateFormat.SHORT, Lang.locale).format(it.time) }
    }

    private fun cap(s: String) = s.split(' ').joinToString(" ") { Lang.cap(it) }

    /** La condition, en mots simples. */
    fun whenText(r: Rule): String = when (r.kind) {
        Kind.BATTERY_FULL -> tr("Quand la batterie est pleine")
        Kind.BATTERY_LOW -> tr("Quand la batterie passe sous {0}$NBSP%", r.param)
        Kind.CHARGER_ON -> tr("Quand tu branches le téléphone")
        Kind.CHARGER_OFF -> tr("Quand tu débranches le téléphone")
        Kind.HEADPHONES -> tr("Quand tu branches un casque ou des écouteurs")
        Kind.BLUETOOTH -> tr("Quand un appareil Bluetooth audio se connecte (ta voiture, par exemple)")
        Kind.MESSAGE_FROM -> tr("Quand {0} t'écrit", cap(r.param))
        Kind.APP_NOTIFICATION -> tr("Quand tu reçois une notification de {0}", cap(r.param))
        Kind.WIFI_ON -> tr("Quand le téléphone se connecte au Wi-Fi")
        Kind.WIFI_OFF -> tr("Quand le téléphone perd le Wi-Fi")
        Kind.TIME -> tr("Tous les jours à {0}", clock(r.param))
    }

    fun describe(r: Rule): String = when (r.act) {
        Act.NOTIFY -> tr("{0}, je te préviens.", whenText(r))
        Act.READ -> tr("{0}, je te lis le message.", whenText(r))
        Act.COMMAND -> tr("{0}, je fais : « {1} ».", whenText(r), r.shown)
    }

    /** Ce que Guidoigt dit quand la règle se déclenche, pour NOTIFY. */
    fun notifyText(r: Rule): String = when (r.kind) {
        Kind.BATTERY_FULL -> tr("Ta batterie est pleine.")
        Kind.BATTERY_LOW -> tr("Ta batterie est passée sous {0} pour cent.", r.param)
        Kind.CHARGER_ON -> tr("Le téléphone est branché.")
        Kind.CHARGER_OFF -> tr("Le téléphone est débranché.")
        Kind.HEADPHONES -> tr("Ton casque est branché.")
        Kind.BLUETOOTH -> tr("Un appareil Bluetooth est connecté.")
        Kind.MESSAGE_FROM -> tr("{0} t'a écrit.", cap(r.param))
        Kind.APP_NOTIFICATION -> tr("Nouvelle notification de {0}.", cap(r.param))
        Kind.WIFI_ON -> tr("Tu es connecté au Wi-Fi.")
        Kind.WIFI_OFF -> tr("Tu as perdu le Wi-Fi.")
        Kind.TIME -> timeText(r.param)
    }

    /** « Il est 8 heures 30. » */
    internal fun timeText(hhmm: String) = if (Lang.french) "Il est " + clock(hhmm, "heures") + "." else tr("Il est {0}.", clock(hhmm))

    /** « Ma fille » : un message ne porte que le nom de la personne, tel qu'il est enregistré. À demander quand le réflexe se crée. */
    fun unnamed(r: Rule): Boolean = r.kind == Kind.MESSAGE_FROM && (if (Lang.french) RELATIVE.containsMatchIn(TextUtil.norm(r.param)) else Lang.now.book.gloss.read(r.param).any { it.says("quelqu") })
    private val RELATIVE = Regex("^(?:(?:ma|mon|mes|notre|nos|une?) |quelqu)")

    /** Le message reçu concerne-t-il ce contact ? (titre de notification « Paul Martin », « Paul : … ») */
    fun matchesSender(param: String, notification: String): Boolean {
        val words = TextUtil.norm(notification).replace("'", " ").split(' ').filter { it.isNotEmpty() }.take(8)
        val want = TextUtil.norm(param).replace("'", " ").split(' ').filter { it.isNotEmpty() }
        return want.isNotEmpty() && want.all { it in words }
    }

    // ------------------------------------------------------------------ enregistrement

    private const val KEY = "automations"

    private fun toJson(r: Rule) = JSONObject()
        .put("id", r.id).put("phrase", r.phrase).put("kind", r.kind.name).put("param", r.param)
        .put("act", r.act.name).put("command", r.command).put("enabled", r.enabled).put("shown", r.shown)

    private fun fromJson(o: JSONObject): Rule? = try {
        Rule(
            o.getLong("id"), o.optString("phrase"), Kind.valueOf(o.getString("kind")), o.optString("param"),
            Act.valueOf(o.getString("act")), o.optString("command"), o.optBoolean("enabled", true), o.optString("shown").ifEmpty { o.optString("command") }
        )
    } catch (_: Exception) {
        null
    }

    private fun sp(ctx: Context) = ctx.getSharedPreferences("daniel_automations", Context.MODE_PRIVATE)

    fun all(ctx: Context): List<Rule> {
        val arr = try { JSONArray(sp(ctx).getString(KEY, "[]")) } catch (_: Exception) { JSONArray() }
        return (0 until arr.length()).mapNotNull { fromJson(arr.getJSONObject(it)) }
    }

    private fun saveAll(ctx: Context, rules: List<Rule>) {
        val arr = JSONArray(); rules.forEach { arr.put(toJson(it)) }
        sp(ctx).edit().putString(KEY, arr.toString()).apply()
        AutomationEngine.instance?.reload()
    }

    fun add(ctx: Context, r: Rule): Rule {
        val existing = all(ctx)
        val saved = r.copy(id = nextId(System.currentTimeMillis(), existing.map { it.id }))
        saveAll(ctx, existing + saved)
        return saved
    }

    fun remove(ctx: Context, id: Long) = saveAll(ctx, all(ctx).filter { it.id != id })

    fun setEnabled(ctx: Context, id: Long, on: Boolean) = saveAll(ctx, all(ctx).map { if (it.id == id) it.copy(enabled = on) else it })

    fun clear(ctx: Context) = saveAll(ctx, emptyList())
}
