package com.pasapasdev.guidage

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.DateFormat
import java.util.Calendar

/**
 * Les réflexes, « quand… alors… » : des automatisations écrites en une phrase, avec des conditions du téléphone.
 * « Quand la batterie est pleine, préviens-moi », « quand Paul m'écrit, lis-moi son message »,
 * « quand je branche mon casque, mets de la musique », « tous les lundis à 8 heures, rappelle-moi la gym ».
 * L'analyse de la phrase est pure (testée) ; [AutomationEngine] les déclenche. Ce qu'elle ne comprend pas, l'IA le met en forme ([ReflexAi]).
 */
object Automations {

    enum class Kind {
        BATTERY_FULL, BATTERY_LOW, BATTERY_ABOVE, CHARGER_ON, CHARGER_OFF, HEADPHONES, HEADPHONES_OFF, BLUETOOTH, BLUETOOTH_OFF,
        MESSAGE_FROM, APP_NOTIFICATION, KEYWORD, UNKNOWN_LINK, MISSED_CALL, WIFI_ON, WIFI_OFF, SILENT, UNLOCK, APP_OPENED, TIME;

        /** Il reçoit un message, que Guidâge peut lire. */
        val hears get() = this == MESSAGE_FROM || this == APP_NOTIFICATION || this == KEYWORD
    }

    /** Ce que fait l'automatisation : prévenir, lire le message reçu, ou faire une action de [RuleActions]. */
    enum class Act { NOTIFY, READ, COMMAND }

    data class Rule(
        val id: Long,
        val phrase: String,
        val kind: Kind,
        /** Nom du contact, de l'appli, mot attendu, seuil de batterie, ou heures « 08:00 20:00 ». Vide : pas encore choisi, ou sans objet. */
        val param: String,
        val act: Act,
        /** L'action, en français quelle que soit la langue : [RuleActions] la comprend, même si la personne en change. */
        val command: String,
        val enabled: Boolean = true,
        /** L'action, telle que la personne l'a écrite. */
        val shown: String = command,
        /** Les seuls jours où il marche, de 1 (lundi) à 7 (dimanche). Vide : tous. */
        val days: Set<Int> = emptySet(),
        /** Pour une heure : une date ([ReflexTime]), au lieu des jours. */
        val date: String = "",
        /** Il ne marche qu'entre ces deux heures, « 22:00 » et « 07:00 ». Vides : à toute heure. */
        val from: String = "",
        val to: String = "",
        /** Ce qu'il fait ensuite, comme [command]. */
        val more: List<String> = emptyList()
    ) {
        /** Tout ce qu'il fait, dans l'ordre, tel que [RuleActions] le comprend. */
        val actions: List<String> get() = when (act) { Act.NOTIFY -> listOf(RuleActions.NOTIFY); Act.READ -> listOf(RuleActions.READ); Act.COMMAND -> listOf(command) + more }

        /** Le même, avec ces actions. [written] : telles que la personne les a écrites. */
        fun doing(actions: List<String>, written: String = ""): Rule = when (actions.singleOrNull()) {
            RuleActions.NOTIFY -> copy(act = Act.NOTIFY, command = "", more = emptyList(), shown = "")
            RuleActions.READ -> copy(act = Act.READ, command = "", more = emptyList(), shown = "")
            else -> copy(act = Act.COMMAND, command = actions.first(), more = actions.drop(1), shown = written.ifEmpty { actions.first() })
        }

        /** Ce qu'il reste à choisir avant de pouvoir l'activer, dans l'ordre où cela se lit. */
        val blanks: List<RuleActions.Blank> get() = listOfNotNull(
            when (kind) {
                Kind.TIME -> if (date.startsWith("?")) RuleActions.Blank.DATE else null
                Kind.MESSAGE_FROM -> if (param.isBlank()) RuleActions.Blank.NAME else null
                Kind.APP_NOTIFICATION, Kind.APP_OPENED -> if (param.isBlank()) RuleActions.Blank.APP else null
                Kind.KEYWORD -> if (param.isBlank()) RuleActions.Blank.WORD else null
                else -> null
            },
            if (kind == Kind.TIME && param.isBlank()) RuleActions.Blank.HOUR else null
        ) + actions.mapNotNull { RuleActions.blank(it) }
    }

    /** Trois actions au plus : au-delà, personne ne s'y retrouve. */
    const val MOST_ACTIONS = 3

    /** Montrés sous le champ, et quand une phrase n'est pas comprise. */
    val EXAMPLES: List<String> get() = listOf(
        tr("Quand la batterie est pleine, préviens-moi"), tr("Quand Paul m'écrit, lis-moi son message"),
        tr("Quand je branche mon casque, mets de la musique"), tr("Tous les jours à 22 h, active Ne pas déranger")
    )

    /** Ce que la personne a écrit, dans sa langue. Null si ce n'est pas un réflexe. */
    fun read(phrase: String): Rule? = (if (Lang.french) french(phrase) else Reflexes.read(phrase, Lang.now.book.gloss))?.copy(phrase = phrase.trim())

    private fun french(phrase: String): Rule? {
        ReflexTime.read(phrase)?.let { t ->
            return if (t.rest.isEmpty()) null else Rule(0, "", Kind.TIME, t.hours, Act.NOTIFY, "", days = t.days, date = t.date).done(t.rest)
        }
        // « Préviens-moi quand la batterie est pleine » : la condition d'abord
        val said = if (LED.containsMatchIn(Folded(phrase).text)) phrase else TURNED.matchEntire(phrase.trim())?.let { m -> "${m.groupValues[2]}, ${m.groupValues[1]}" } ?: phrase
        // La virgule sépare la condition de l'action, comme le ferait « alors » : « un message de mon petit-fils, lis-le-moi »
        for (s in listOfNotNull(if (',' in said) said.replaceFirst(",", " alors ") else null, said)) {
            val f = Folded(s)
            val r = parse(f.text) ?: continue
            // L'action finit toujours la phrase : ses vrais mots sont les derniers
            return if (r.act == Act.COMMAND) r.done(f.words(f.text.length - r.command.length until f.text.length).replace(Regex(" alors +"), ", ")) else r
        }
        // « Rappelle-moi d'appeler Paul » : il ne manque que l'heure
        if (ReflexTime.odd(phrase)) return null
        return RuleActions.split(phrase.trim()).takeIf { it.singleOrNull()?.startsWith(RuleActions.SHOW) == true && !phrase.trim().endsWith("?") }?.let { someday(it, phrase.trim()) }
    }

    /** Ces actions, à une heure qui reste à choisir. */
    internal fun someday(actions: List<String>, written: String = ""): Rule = Rule(0, written, Kind.TIME, "", Act.NOTIFY, "").doing(actions, written)

    /** « Réveille-moi à 7 h » : un rappel peut manquer, le réveil du téléphone non. Autant montrer comment le mettre. */
    fun wakes(phrase: String): Boolean = WAKES.containsMatchIn(Folded(phrase).text)
    private val WAKES = Regex("\\breveille(?:z|r)? moi\\b|\\bme reveiller\\b|^(?:mets|met|regle|programme)(?: moi)? (?:un|le|mon) reveil\\b|\\bwake me\\b|^(?:set|put)(?: me)? (?:an?|my|the) alarm\\b")

    /** Ce que la personne demande est sans aucun doute un réflexe, même écrit dans « Comment… » : « rappelle-moi le dentiste lundi à 10 h ». */
    fun sure(ctx: Context, phrase: String): Boolean = !ASKED.containsMatchIn(Folded(phrase).text) && read(phrase)?.let { r -> r.actions.all { RuleActions.parse(ctx, it) != null } && (r.kind != Kind.TIME || r.param.isNotEmpty() || r.date.isNotEmpty() || r.days.isNotEmpty() || REMINDS.containsMatchIn(Folded(phrase).text)) } == true
    private val ASKED = Regex("^(?:est ce|faut il|dois je)\\b|\\b(?:comment|pourquoi|combien|quel(?:le)?s?|how|why|what|which|should i|do i)\\b")
    private val REMINDS = Regex("^(?:rappelle|fais moi penser|remind)\\b")

    private val TURNED = Regex("(?i)(.+?),? ((?:quand|lorsque|lorsqu['’]|dès que|dès qu['’]|chaque fois que|chaque fois qu['’]|si(?= )|s['’](?=ils?\\b)) ?.+)")

    /** L'action écrite [written], découpée s'il y en a plusieurs : « coupe la musique puis allume la lampe ». Null : il n'y a pas de message à lire. */
    private fun Rule.done(written: String): Rule? = RuleActions.split(written).let { if (RuleActions.READ in it && !kind.hears) null else doing(it, written) }

    private val MESSAGE_APPS = listOf(
        "messaging", "mms", "sms", "whatsapp", "telegram", "signal", "messenger", "orca", "android.gm", "email", "mail", "outlook", "viber", "instagram", "snapchat"
    )

    fun isMessageApp(pkg: String): Boolean = pkg.lowercase().let { p -> MESSAGE_APPS.any { it in p } }

    private const val LEAD = "^(?:guidage )?(?:quand|lorsque?|des que?|(?:a )?chaque fois que?|si|s(?= ils? )|au moment ou) "
    private val LED = Regex(LEAD)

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
            "appelle|appeler|alors|fais|faire|tu|lance|lancer|joue|jouer|coupe|active|desactive|rappelle|affiche|montre|" +
            "donne|baisse|monte|augmente|allume|eteins|remets|remettre|arrete|arreter|passe|ferme|refais|il|je|peux|est)\\b)"

    /** Un nom de trois mots au plus, « mon petit-fils » compris. */
    private const val NAMED = "(?:(?:mon|ma|mes|notre|nos|une?) )?[\\p{L}0-9]+(?: $NOT_ACTION[\\p{L}0-9]+){0,2}"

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
        Regex("^(?:guidage )?(?:tous les (?:jours|matins|(soirs))|chaque (?:jour|matin|(soir))) a (\\d{1,2}) ?(?:h|heures?)(?: ?(\\d{1,2}))?( du soir| du matin)?(?: (.*))?$").find(n)?.let { m ->
            val (every, each, hh, mm, part, then) = m.destructured
            val evening = every.isNotEmpty() || each.isNotEmpty() || "soir" in part
            val h = hour(if (evening && (hh.toIntOrNull() ?: 0) in 4..11) "${hh.toInt() + 12}" else hh, mm.ifEmpty { null }) ?: return null
            return finish(n0, Kind.TIME, h, then)
        }
        val lead = LED.find(n) ?: return null
        val body = n.substring(lead.range.last + 1)
        fun on(k: Kind, p: String, paramOf: (MatchResult) -> String = { "" }): Boolean {
            val m = Regex("^(?:$p)(?: (.*))?$").find(body) ?: return false
            kind = k; param = paramOf(m); rest = m.groupValues.last(); return true
        }
        // « Quand la batterie est à 15 % » : elle baisse. « À 80 % » : elle se charge.
        val ok =
            on(Kind.BATTERY_ABOVE, "(?:la |ma )?batterie (?:(?:arrive a|monte a|remonte a|atteint|depasse|passe au dessus de|est chargee a) (?=\\d)|est a (?=[5-9]\\d))(\\d{1,2})(?: pour ?cents?| %)?") { it.groupValues[1] } ||
                on(Kind.BATTERY_FULL, "(?:la |ma )?batterie (?:est |sera )?(?:pleine|chargee|completement chargee|a 100(?: pour ?cents?| %)?)|le telephone (?:est |sera )?(?:charge|completement charge)") ||
                on(Kind.BATTERY_LOW, "(?:la |ma )?batterie (?:est |passe |descend |tombe )?(?:sous|en dessous de|a|inferieure a|sous les) (\\d{1,2})(?: pour ?cents?| %)?") { it.groupValues[1] } ||
                on(Kind.BATTERY_LOW, "(?:la |ma )?batterie (?:est |devient )?(?:faible|basse|presque vide)") { "20" } ||
                on(Kind.HEADPHONES, "je (?:branche|connecte|mets|met)(?: mon| mes| le| les)? (?:casque|ecouteurs|oreillettes|airpods|buds)|(?:mon |mes |le |les )?(?:casque|ecouteurs|airpods) (?:est |sont )?(?:branches?|connectes?)") ||
                on(Kind.HEADPHONES_OFF, "je (?:debranche|retire|enleve|deconnecte)(?: mon| mes| le| les)? (?:casque|ecouteurs|oreillettes|airpods|buds)|(?:mon |mes |le |les )?(?:casque|ecouteurs|airpods) (?:est |sont |se )?(?:debranches?|deconnectent?|deconnectes?)") ||
                on(Kind.SILENT, "(?:le |mon )?telephone (?:est|passe|se met|se retrouve) (?:en|sur) (?:mode )?(?:silencieux|vibreur)|je mets (?:le |mon )?telephone en silencieux|(?:la |ma )?sonnerie (?:est |se )(?:coupee?|eteinte)|(?:le |mon )?son (?:est |se )coupe|(?:le |mon )?telephone (?:ne sonne (?:plus|pas)|est muet)|je coupe (?:la |ma |le )?(?:sonnerie|son)") ||
                on(Kind.UNLOCK, "(?:j allume|je deverrouille)(?: le| mon)? telephone(?: le matin| pour la premiere fois| pour la premiere fois de la journee)?|je me (?:reveille|leve)(?: le matin)?") ||
                on(Kind.CHARGER_OFF, "je (?:debranche|retire|enleve)(?: le| mon)?(?: telephone| chargeur| cable)?|(?:le |mon )?telephone (?:est )?debranche|(?:le |mon )?chargeur (?:est )?debranche") ||
                on(Kind.CHARGER_ON, "je (?:branche|mets|met)(?: le| mon)? (?:telephone|chargeur|portable)(?: a charger| en charge| sur secteur)?|je (?:le )?mets (?:a|en) charge(?:r)?|(?:le |mon )?telephone (?:est )?(?:branche|en charge)|je le branche") ||
                on(Kind.BLUETOOTH, "je (?:monte|suis|rentre) (?:dans|en) (?:la |ma )?voiture|(?:la |ma )?voiture (?:est |se )?connecte(?:e)?|je me connecte (?:a|en) (?:la |ma )?voiture|je me connecte en bluetooth|(?:le )?bluetooth (?:est |se )?connecte") { "voiture" } ||
                on(Kind.BLUETOOTH_OFF, "je (?:descends|sors) de (?:la |ma )?voiture|(?:la |ma )?voiture (?:est |se )?deconnecte(?:e)?|(?:le )?bluetooth (?:est |se )?deconnecte") { "voiture" } ||
                on(Kind.WIFI_OFF, "je (?:quitte|pars de|sors de) (?:la maison|chez moi|mon (?:domicile|appartement))|je (?:perds|quitte|coupe) (?:le )?wi ?fi|(?:le )?wi ?fi (?:est )?(?:coupe|deconnecte|perdu)") ||
                on(Kind.WIFI_ON, "je (?:me connecte|suis connecte) (?:au|a un|a mon) wi ?fi|(?:le )?wi ?fi (?:est |se )?connecte|je (?:rentre|arrive) (?:a la maison|chez moi)") ||
                on(Kind.APP_NOTIFICATION, "(?:je recois|j ai|il y a) une notification (?:de|d|sur) ([\\p{L}0-9]+(?: $NOT_ACTION[\\p{L}0-9]+)?)") { it.groupValues[1] } ||
                on(Kind.MISSED_CALL, "(?:je (?:recois|rate|manque)|j ai|il y a) un appel(?: manque)?(?: (?:de|d) ($NAMED))?") { it.groupValues[1] } ||
                on(Kind.UNKNOWN_LINK, "(?:un (?:numero )?inconnu|un numero que je ne connais pas|quelqu un que je ne connais pas) m (?:envoie|ecrit)(?: un)?(?: message)?(?: avec)?(?: un)? lien") ||
                on(Kind.KEYWORD, "un (?:message|mail|sms) (?:(?:contient|dit|mentionne)(?: le mot| (?:un|une|la|le|les|l|mon|ma|mes)(?= ))?|parle (?:du|des|de la|de l|d une?|de mon|de ma|de mes|de|d)) ($NAMED)") { it.groupValues[1] } ||
                on(Kind.APP_OPENED, "j (?:ouvre|lance)(?: l application| l appli)? ($NAMED)") { it.groupValues[1] } ||
                on(Kind.MESSAGE_FROM, "(?:je recois|j ai|il y a) un (?:message|sms|mail|texto) (?:de|d) ($NAMED)") { it.groupValues[1] } ||
                on(Kind.MESSAGE_FROM, "(\\p{L}+(?: \\p{L}+){0,3}) m (?:ecrit|envoie (?:une? )?(?:message|sms|mail|texto|photo|video)|repond|a ecrit|envoie quelque chose)") { it.groupValues[1] }
        if (!ok) return null
        val k = kind ?: return null
        // « quand je rentre à la maison » : sans localisation, Guidâge se fie au Wi-Fi
        return finish(n0, k, param, rest ?: "")
    }

    private fun actOf(rest: String): Act = when (RuleActions.fixed(rest)) { RuleActions.Do.Read -> Act.READ; RuleActions.Do.Notify -> Act.NOTIFY; else -> Act.COMMAND }

    private fun finish(phrase: String, kind: Kind, param: String, rest0: String): Rule? {
        val rest = rest0.trim().replace(Regex("^(?:alors|tu|il faut|je veux que tu|peux tu|est ce que tu peux)\\s+"), "").trim()
        if (rest.isEmpty()) return null
        val act = actOf(rest)
        if (act == Act.READ && !kind.hears) return null
        if ((kind == Kind.BATTERY_LOW || kind == Kind.BATTERY_ABOVE) && (param.toIntOrNull() ?: 0) !in 5..95) return null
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
    internal fun clock(hhmm: String): String = if (Lang.french) clock(hhmm, "h") else hhmm.split(':').let { (h, m) ->
        Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, h.toInt()); set(Calendar.MINUTE, m.toInt()) }.let { DateFormat.getTimeInstance(DateFormat.SHORT, Lang.locale).format(it.time) }
    }

    internal fun cap(s: String) = s.split(' ').joinToString(" ") { Lang.cap(it) }

    /** Le nom tel qu'il se lit dans une phrase de Guidâge : « Paul Martin », ou « ta fille » tant que son nom n'est pas donné. */
    private fun who(r: Rule): String = if (!unnamed(r)) cap(r.param.ifBlank { RuleActions.HOLE }) else r.param.replace(MINE) { YOURS.getValue(it.value.lowercase()) }
    private val YOURS = mapOf("ma" to "ta", "mon" to "ton", "mes" to "tes", "my" to "your")
    private val MINE = Regex("^(?:ma|mon|mes|my)\\b", RegexOption.IGNORE_CASE)

    /** La condition, en mots simples. */
    fun whenText(r: Rule): String = eventText(r) + (if (r.kind == Kind.TIME || r.days.isEmpty()) "" else ", " + ReflexTime.onlyText(r.days)) +
        if (r.from.isEmpty() || r.to.isEmpty()) "" else ", " + tr("entre {0} et {1}", clock(r.from), clock(r.to))

    private fun eventText(r: Rule): String {
        val who = who(r)
        return when (r.kind) {
            Kind.BATTERY_FULL -> tr("Quand la batterie est pleine")
            Kind.BATTERY_LOW -> tr("Quand la batterie passe sous {0}$NBSP%", r.param)
            Kind.CHARGER_ON -> tr("Quand tu branches le téléphone")
            Kind.CHARGER_OFF -> tr("Quand tu débranches le téléphone")
            Kind.HEADPHONES -> tr("Quand tu branches un casque ou des écouteurs")
            Kind.BLUETOOTH -> tr("Quand un appareil Bluetooth audio se connecte (ta voiture, par exemple)")
            Kind.MESSAGE_FROM -> tr("Quand {0} t'écrit", who)
            Kind.APP_NOTIFICATION -> tr("Quand tu reçois une notification de {0}", who)
            Kind.WIFI_ON -> tr("Quand tu rentres à la maison (le téléphone retrouve son Wi-Fi)")
            Kind.WIFI_OFF -> tr("Quand tu quittes la maison (le téléphone perd son Wi-Fi)")
            Kind.BATTERY_ABOVE -> tr("Quand la batterie arrive à {0}$NBSP%", r.param)
            Kind.HEADPHONES_OFF -> tr("Quand tu débranches ton casque ou tes écouteurs")
            Kind.BLUETOOTH_OFF -> tr("Quand un appareil Bluetooth audio se déconnecte (ta voiture, par exemple)")
            Kind.KEYWORD -> tr("Quand un message contient « {0} »", r.param.ifBlank { RuleActions.HOLE })
            Kind.UNKNOWN_LINK -> tr("Quand un numéro inconnu t'envoie un lien")
            Kind.MISSED_CALL -> if (r.param.isBlank()) tr("Quand tu as un appel manqué") else tr("Quand tu as un appel manqué de {0}", who)
            Kind.SILENT -> tr("Quand le téléphone passe en silencieux")
            Kind.UNLOCK -> tr("Le matin, la première fois que tu déverrouilles ton téléphone")
            Kind.APP_OPENED -> tr("Quand tu ouvres {0}", who)
            Kind.TIME -> ReflexTime.text(r)
        }
    }

    /** Un moment à choisir d'une touche ([ReflexActivity]), avec ce qui s'y met d'abord. */
    class Pick(val name: String, val kind: Kind, val param: String = "")

    val PICKS: List<Pick> get() = listOf(
        Pick(tr("À une heure précise"), Kind.TIME),
        Pick(tr("Quand quelqu'un m'écrit"), Kind.MESSAGE_FROM), Pick(tr("Quand j'ai un appel manqué"), Kind.MISSED_CALL), Pick(tr("Quand un inconnu m'envoie un lien"), Kind.UNKNOWN_LINK),
        Pick(tr("Quand un message contient un mot"), Kind.KEYWORD), Pick(tr("Quand une appli m'envoie une notification"), Kind.APP_NOTIFICATION), Pick(tr("Quand j'ouvre une appli"), Kind.APP_OPENED),
        Pick(tr("Quand la batterie est faible"), Kind.BATTERY_LOW, "20"), Pick(tr("Quand la batterie est pleine"), Kind.BATTERY_FULL), Pick(tr("Quand la batterie arrive à un niveau"), Kind.BATTERY_ABOVE, "80"),
        Pick(tr("Quand je branche le téléphone"), Kind.CHARGER_ON), Pick(tr("Quand je débranche le téléphone"), Kind.CHARGER_OFF),
        Pick(tr("Quand je branche mon casque"), Kind.HEADPHONES), Pick(tr("Quand je débranche mon casque"), Kind.HEADPHONES_OFF),
        Pick(tr("Quand je monte en voiture (Bluetooth)"), Kind.BLUETOOTH, "voiture"), Pick(tr("Quand je sors de la voiture (Bluetooth)"), Kind.BLUETOOTH_OFF, "voiture"),
        Pick(tr("Quand je rentre à la maison (Wi-Fi)"), Kind.WIFI_ON), Pick(tr("Quand je quitte la maison (Wi-Fi)"), Kind.WIFI_OFF),
        Pick(tr("Le matin, quand j'allume mon téléphone"), Kind.UNLOCK), Pick(tr("Quand la sonnerie est coupée"), Kind.SILENT)
    )

    /** Le réflexe en entier, écrit par Guidâge et jamais par l'IA : la personne relit exactement ce qui se passera. */
    fun describe(r: Rule): String = "${whenText(r)}, ${ReflexTime.and(r.actions.map { RuleActions.say(it) ?: tr("je fais : « {0} »", r.shown) })}."

    /** Ce que Guidâge dit quand la règle se déclenche, pour NOTIFY. */
    fun notifyText(r: Rule): String = when (r.kind) {
        Kind.BATTERY_FULL -> tr("Ta batterie est pleine.")
        Kind.BATTERY_LOW -> tr("Ta batterie est passée sous {0} pour cent.", r.param)
        Kind.CHARGER_ON -> tr("Le téléphone est branché.")
        Kind.CHARGER_OFF -> tr("Le téléphone est débranché.")
        Kind.HEADPHONES -> tr("Ton casque est branché.")
        Kind.BLUETOOTH -> tr("Un appareil Bluetooth est connecté.")
        Kind.MESSAGE_FROM -> tr("{0} t'a écrit.", Lang.cap(who(r)))
        Kind.APP_NOTIFICATION -> tr("Nouvelle notification de {0}.", cap(r.param))
        Kind.WIFI_ON -> tr("Tu es connecté au Wi-Fi.")
        Kind.WIFI_OFF -> tr("Tu as perdu le Wi-Fi.")
        Kind.BATTERY_ABOVE -> tr("Ta batterie est à {0} pour cent.", r.param)
        Kind.HEADPHONES_OFF -> tr("Ton casque est débranché.")
        Kind.BLUETOOTH_OFF -> tr("L'appareil Bluetooth est déconnecté.")
        Kind.KEYWORD -> tr("Un message contient « {0} ».", r.param)
        Kind.UNKNOWN_LINK -> tr("Attention : un numéro que tu ne connais pas t'envoie un lien. N'y touche pas.")
        Kind.MISSED_CALL -> if (r.param.isEmpty()) tr("Tu as un appel manqué.") else tr("Tu as un appel manqué de {0}.", cap(r.param))
        Kind.SILENT -> tr("Ton téléphone est en silencieux : il ne sonnera pas.")
        Kind.UNLOCK -> tr("Bonjour !")
        Kind.APP_OPENED -> tr("Tu viens d'ouvrir {0}.", cap(r.param))
        Kind.TIME -> timeText(ReflexTime.HHMM.format(ReflexTime.last(r.param)))
    }

    /** « Il est 8 heures 30. » */
    internal fun timeText(hhmm: String) = if (Lang.french) "Il est " + clock(hhmm, "heures") + "." else tr("Il est {0}.", clock(hhmm))

    /** « Ma fille » : un message ne porte que le nom de la personne, tel qu'il est enregistré. À demander quand le réflexe se crée. */
    fun unnamed(r: Rule): Boolean = (r.kind == Kind.MESSAGE_FROM || r.kind == Kind.MISSED_CALL && r.param.isNotEmpty()) && (if (Lang.french) RELATIVE.containsMatchIn(TextUtil.norm(r.param)) else Lang.now.book.gloss.read(r.param).any { it.says("quelqu") })
    private val RELATIVE = Regex("^(?:(?:ma|mon|mes|notre|nos|une?) |quelqu)")

    /** Le message reçu concerne-t-il ce contact ? (titre de notification « Paul Martin », « Paul : … ») */
    fun matchesSender(param: String, notification: String): Boolean {
        val words = TextUtil.norm(notification).replace("'", " ").split(' ').filter { it.isNotEmpty() }.take(8)
        val want = TextUtil.norm(param).replace("'", " ").split(' ').filter { it.isNotEmpty() }.let { all -> all.filter { it !in ARTICLES }.ifEmpty { all } }
        return want.isNotEmpty() && want.all { it in words }
    }
    /** « La banque » : le titre du message dit « Banque Postale ». */
    private val ARTICLES = setOf("le", "la", "les", "l", "the")

    // ------------------------------------------------------------------ enregistrement

    private const val KEY = "automations"

    internal fun toJson(r: Rule) = JSONObject()
        .put("id", r.id).put("phrase", r.phrase).put("kind", r.kind.name).put("param", r.param)
        .put("act", r.act.name).put("command", r.command).put("enabled", r.enabled).put("shown", r.shown)
        .put("days", r.days.sorted().joinToString("")).put("date", r.date).put("from", r.from).put("to", r.to).put("more", JSONArray(r.more))

    internal fun fromJson(o: JSONObject): Rule? = try {
        Rule(
            o.getLong("id"), o.optString("phrase"), Kind.valueOf(o.getString("kind")), o.optString("param"),
            Act.valueOf(o.getString("act")), o.optString("command"), o.optBoolean("enabled", true), o.optString("shown").ifEmpty { o.optString("command") },
            o.optString("days").mapNotNull { it.digitToIntOrNull() }.toSet(), o.optString("date"), o.optString("from"), o.optString("to"),
            o.optJSONArray("more")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
        )
    } catch (_: Exception) {
        null
    }

    private fun sp(ctx: Context) = ctx.getSharedPreferences("automations", Context.MODE_PRIVATE)

    fun all(ctx: Context): List<Rule> {
        val arr = try { JSONArray(sp(ctx).getString(KEY, "[]")) } catch (_: Exception) { JSONArray() }
        return (0 until arr.length()).mapNotNull { fromJson(arr.getJSONObject(it)) }
    }

    private fun saveAll(ctx: Context, rules: List<Rule>) {
        val arr = JSONArray(); rules.forEach { arr.put(toJson(it)) }
        sp(ctx).edit().putString(KEY, arr.toString()).apply()
        AutomationEngine.instance?.reload()
    }

    /** Enregistre [r] : un nouveau, ou le même après un changement. */
    fun keep(ctx: Context, r: Rule): Rule = all(ctx).let { l -> if (l.none { it.id == r.id }) add(ctx, r) else r.also { saveAll(ctx, l.map { if (it.id == r.id) r else it }) } }

    fun add(ctx: Context, r: Rule): Rule {
        val existing = all(ctx)
        val saved = r.copy(id = nextId(System.currentTimeMillis(), existing.map { it.id }))
        saveAll(ctx, existing + saved)
        return saved
    }

    fun remove(ctx: Context, id: Long) = saveAll(ctx, all(ctx).filter { it.id != id })

    fun setEnabled(ctx: Context, id: Long, on: Boolean) = saveAll(ctx, all(ctx).map { if (it.id == id) it.copy(enabled = on) else it })

    /** Tout mettre en pause, ou tout remettre en marche. */
    fun enableAll(ctx: Context, on: Boolean) = saveAll(ctx, all(ctx).map { it.copy(enabled = on) })

    fun clear(ctx: Context) = saveAll(ctx, emptyList())
}
