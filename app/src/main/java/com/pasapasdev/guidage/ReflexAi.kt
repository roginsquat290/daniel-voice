package com.pasapasdev.guidage

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.TextStyle

/**
 * Une phrase que Guidâge ne comprend pas seul : l'IA la met en forme, et rien d'autre. Elle reçoit la phrase, sans le numéro d'une personne, la
 * langue et la date. Son brouillon
 * ne contient que des moments et des actions que Guidâge connaît, ou il est refusé en entier ; le nom d'une personne ou d'une appli vient de la
 * phrase, jamais d'elle. La personne relit et active ([ReflexActivity]) ; ensuite l'IA n'intervient plus. Lecture pure (ReflexAiTest).
 */
internal object ReflexAi {

    sealed interface Reply {
        /** [note] : pourquoi ce n'est pas exactement ce qui était demandé, ou rien. */
        data class Draft(val rule: Automations.Rule, val note: String) : Reply
        /** Il lui manque quelque chose. Sans [choices], la personne répond avec ses mots. */
        data class Question(val text: String, val choices: List<String>) : Reply
        data class No(val why: String) : Reply
    }

    /** La phrase, puis les questions de l'IA et leurs réponses. */
    data class Said(val phrase: String, val answers: List<Pair<String, String>> = emptyList()) {
        /** Ce que la personne a dit elle-même. */
        val own: String get() = (listOf(phrase) + answers.map { it.second }).joinToString(" . ")
    }

    /** Au-delà, autant choisir dans les listes. */
    const val MOST_QUESTIONS = 3

    // ------------------------------------------------------------------ demander

    class Asking internal constructor(val said: Said) {
        internal var relay: AiRelay<String>? = null
        internal var then: (Asking) -> Unit = {}
        internal var stopped = false
        var over = false
            internal set
        /** Null : aucune réponse utilisable. */
        var reply: Reply? = null
            internal set
        var error: String? = null
            internal set
    }

    /** Tests : tient le rôle de l'IA (reçoit la consigne et la demande). */
    internal var brain: ((String, String) -> String)? = null
        set(v) { field = v; last = null }

    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var last: Asking? = null

    /** Une IA peut lire cette phrase. */
    fun ready(ctx: Context, said: Said): Boolean = (brain != null || AiRouter.ready(ctx)) && !private(ctx, said)

    /** Ce qui touche à la santé, à l'argent ou à un mot de passe ne part jamais. */
    fun private(ctx: Context, said: Said): Boolean = AiRouter.isSensitive(ctx, said.own) || health(said.own)

    /** Un médicament ou un soin. */
    fun health(text: String): Boolean = HEALTH.containsMatchIn(Folded(text).text)
    private val HEALTH = Regex(
        "medicament|comprime|gelule|pilule|cachet|goutte|piqure|insuline|pommade|sirop|vitamine|traitement|ordonnance|inhalateur|\\bpatch|tension|glycemie|" +
            "medicine|medication|\\bpills?\\b|tablet|capsule|\\b(?:my|the|some|eye|ear|nose) ?drops?\\b|insulin|injection|\\bshots?\\b|inhaler|syrup|treatment|prescription|blood (?:pressure|sugar)"
    )

    /** Demande à l'IA, ou rejoint la demande en cours : l'écran a pu tourner. [then] : sur le fil principal, une fois. */
    fun ask(ctx: Context, said: Said, then: (Asking) -> Unit): Asking {
        last?.takeIf { it.said == said && !it.stopped && (!it.over || it.reply != null) }?.let { a ->
            a.then = then
            if (a.over) main.post { then(a) }
            return a
        }
        last?.let { stop(it) }
        val a = Asking(said).also { it.then = then; last = it }
        if (!ready(ctx, said)) { main.post { end(a, null, null) }; return a }
        val raw = StringBuilder()
        val giveUp = Runnable { end(a, null, tr("elle met trop de temps")) }
        val relay = AiRelay<String>(
            if (brain != null) listOf(AiRelay.Racer("", 0)) else AiRelay.racers(Prefs(ctx).aiModel),
            talk = { me, call, give ->
                val take = { piece: String -> if (piece.isNotEmpty() && !give(piece)) call.cancel() }
                brain?.let { take(it(system(), prompt(said))) } ?: CloudAi.stream(Prefs(ctx), system(), prompt(said), null, call, me.model, onText = take)
            },
            take = { _, piece -> main.post { raw.append(piece); main.removeCallbacks(giveUp); main.postDelayed(giveUp, PATIENCE_MS) } },
            over = { why -> main.post { main.removeCallbacks(giveUp); end(a, read(raw.toString(), said), why ?: tr("réponse illisible")) } }
        )
        a.relay = relay
        main.postDelayed(giveUp, PATIENCE_MS)
        Thread(relay, "guidage-reflexe").start()
        return a
    }

    private fun end(a: Asking, reply: Reply?, why: String?) {
        if (a.over || a.stopped) return
        a.over = true; a.reply = reply; a.error = if (reply == null) why else null
        a.relay?.abandon()
        a.then(a)
    }

    fun stop(a: Asking) { a.stopped = true; a.then = {}; a.relay?.abandon(); if (last === a) last = null }

    private const val PATIENCE_MS = 12_000L

    // ------------------------------------------------------------------ ce qui part

    fun prompt(said: Said): String = buildString {
        fun own(t: String) = UnknownNumber.hide(t)
        append(ai("Phrase : « ${own(said.phrase)} »", "Sentence: « ${own(said.phrase)} »"))
        for ((q, a) in said.answers) append(ai("\nTu as demandé : « ${own(q)} » Réponse : « ${own(a)} »", "\nYou asked: « ${own(q)} » Answer: « ${own(a)} »"))
    }

    /** Le numéro d'une personne n'est pas parti : au retour, il reprend sa place. */
    private val HIDDEN = Regex("\\[?(?:num[ée]ro cach[ée]|hidden number)]?", RegexOption.IGNORE_CASE)
    private fun back(t: String, said: Said): String = if (!HIDDEN.containsMatchIn(t)) t else UnknownNumber.hidden(said.own).distinct().singleOrNull()?.let { n -> HIDDEN.replace(t) { n } } ?: no()

    /** [now] : pour « demain » et « lundi prochain ». */
    fun system(now: LocalDateTime = LocalDateTime.now()): String {
        val today = "${now.dayOfWeek.getDisplayName(TextStyle.FULL, Lang.locale)} ${now.toLocalDate()}, ${ReflexTime.HHMM.format(now)}"
        return if (Lang.french) """
Tu es Guidâge, une application qui aide une personne âgée à se servir de son téléphone Android. Elle écrit un réflexe : quand il se passe ceci, le téléphone fait cela tout seul.
Traduis sa phrase avec ce JSON, sans rien autour. N'emploie aucun autre champ ni aucune autre valeur.

"when", un seul :
- time : à une heure. "hours" : ["08:00","20:00"], ou "every" : minutes entre deux fois, de "from" à "to". "days" : de 1 (lundi) à 7 (dimanche), absent pour tous les jours. "date" : "2027-03-12" une seule fois, "03-12" chaque année, "05" chaque mois. "step" : tous les combien de jours, 2 pour un jour sur deux, 14 pour une semaine sur deux
- message : "who" lui écrit ; word : un message contient "word" ; unknown_link : un inconnu lui envoie un lien ; missed_call : un appel manqué, de "who" s'il est nommé
- notification : une notification de l'appli "app" ; app_opened : elle ouvre l'appli "app"
- battery_full ; battery_low : sous "level" % ; battery_at : arrive à "level" % ; charger_on ; charger_off
- headphones_on ; headphones_off ; bluetooth_on, bluetooth_off : la voiture ou une enceinte ; wifi_on : elle rentre chez elle ; wifi_off : elle part de chez elle
- silent : la sonnerie vient d'être coupée ; morning : le premier déverrouillage du matin
Sauf avec time, "days", "from" et "to" limitent le réflexe à ces jours et à ces heures.

"do", une à trois actions, dans l'ordre :
- {"act":"remind","text":"…"} : un rappel en grand qui reste à l'écran ; texte court, à l'infinitif
- {"act":"say","text":"…"} : le dire à voix haute ; {"act":"show_how","text":"…"} : proposer de montrer comment faire sur le téléphone, par exemple « appeler Paul en vidéo »
- notify : prévenir de ce qui vient d'arriver ; read : lire à voix haute le message reçu
- tell_time ; tell_date ; tell_battery ; {"act":"open","app":"…"}
- music_on ; music_off ; sound_on ; sound_off : silencieux ; vibrate ; quiet_on, quiet_off : Ne pas déranger ; {"act":"volume","level":40} : musique et vidéos ; {"act":"ring_volume","level":100} : sonnerie ; torch_on ; torch_off

Le téléphone ne sait rien faire d'autre tout seul : ni écrire à quelqu'un, ni appeler, ni répondre, ni payer, ni supprimer, ni savoir où elle est, ni connaître la météo ou un agenda. Pour écrire ou appeler : show_how, et c'est elle qui fera le geste.
S'il y a deux façons de comprendre sa phrase : {"ask":"question courte","choices":["…","…"]}, deux à quatre réponses. Une seule question. Jamais pour une heure, un nom ou une appli : n'écris pas le champ, elle le choisira.
Si c'est impossible : {"no":"pourquoi, en une phrase simple"}, avec en plus "when" et "do" pour ce qui s'en approche le plus.
Un nom de personne ou d'appli s'écrit comme dans sa phrase. N'en propose jamais un autre. Tutoie-la.
Nous sommes : $today.

Exemple : « que je pense à la gym le lundi et le jeudi vers 10 h » donne {"when":"time","hours":["10:00"],"days":[1,4],"do":[{"act":"remind","text":"Aller à la gym"}]}
""".trim() else """
You are Guidâge, an app that helps an older person use their Android phone. They are writing a reflex: when this happens, the phone does that on its own.
Translate their sentence into this JSON, with nothing around it. Use no other field and no other value.

"when", only one:
- time: at a set time. "hours": ["08:00","20:00"], or "every": minutes between two times, "from" and "to". "days": 1 (Monday) to 7 (Sunday), absent for every day. "date": "2027-03-12" only once, "03-12" every year, "05" every month. "step": how many days apart, 2 for every other day, 14 for every other week
- message: "who" writes to them; word: a message contains "word"; unknown_link: a stranger sends them a link; missed_call: a missed call, from "who" if named
- notification: a notification from the app "app"; app_opened: they open the app "app"
- battery_full; battery_low: below "level" %; battery_at: reaches "level" %; charger_on; charger_off
- headphones_on; headphones_off; bluetooth_on, bluetooth_off: the car or a speaker; wifi_on: they get home; wifi_off: they leave home
- silent: the ringer has just been turned off; morning: the first unlock of the morning
Except with time, "days", "from" and "to" limit the reflex to those days and hours.

"do", one to three actions, in order:
- {"act":"remind","text":"…"}: a large reminder that stays on the screen; short text, starting with a verb
- {"act":"say","text":"…"}: say it aloud; {"act":"show_how","text":"…"}: offer to show how to do something on the phone, for example “call Paul on video”
- notify: tell them what has just happened; read: read the message aloud
- tell_time; tell_date; tell_battery; {"act":"open","app":"…"}
- music_on; music_off; sound_on; sound_off: silent mode; vibrate; quiet_on, quiet_off: Do Not Disturb; {"act":"volume","level":40}: music and videos; {"act":"ring_volume","level":100}: ringer; torch_on; torch_off

The phone can do nothing else on its own: it cannot write to someone, call, reply, pay, delete, know where they are, or know the weather or a calendar. To write or call: show_how, and they will make the gesture themselves.
If their sentence can be understood in two ways: {"ask":"short question","choices":["…","…"]}, two to four answers. Only one question. Never for a time, a name or an app: leave the field out, they will choose it.
If it is impossible: {"no":"why, in one simple sentence"}, plus "when" and "do" for whatever comes closest.
Write the name of a person or an app as in their sentence. Never suggest another one. Always write in English, in simple everyday words.
It is now: $today.

Example: « don't let me forget the gym on Monday and Thursday around 10 » gives {"when":"time","hours":["10:00"],"days":[1,4],"do":[{"act":"remind","text":"Go to the gym"}]}
""".trim()
    }

    // ------------------------------------------------------------------ lire la réponse

    private val WHEN = mapOf(
        "time" to Automations.Kind.TIME, "message" to Automations.Kind.MESSAGE_FROM, "word" to Automations.Kind.KEYWORD, "unknown_link" to Automations.Kind.UNKNOWN_LINK, "missed_call" to Automations.Kind.MISSED_CALL,
        "notification" to Automations.Kind.APP_NOTIFICATION, "app_opened" to Automations.Kind.APP_OPENED, "battery_full" to Automations.Kind.BATTERY_FULL, "battery_low" to Automations.Kind.BATTERY_LOW, "battery_at" to Automations.Kind.BATTERY_ABOVE,
        "charger_on" to Automations.Kind.CHARGER_ON, "charger_off" to Automations.Kind.CHARGER_OFF, "headphones_on" to Automations.Kind.HEADPHONES, "headphones_off" to Automations.Kind.HEADPHONES_OFF,
        "bluetooth_on" to Automations.Kind.BLUETOOTH, "bluetooth_off" to Automations.Kind.BLUETOOTH_OFF, "wifi_on" to Automations.Kind.WIFI_ON, "wifi_off" to Automations.Kind.WIFI_OFF, "silent" to Automations.Kind.SILENT, "morning" to Automations.Kind.UNLOCK
    )
    private val ACTS = mapOf(
        "remind" to RuleActions.SHOW, "say" to RuleActions.SAY, "show_how" to RuleActions.GUIDANCE, "notify" to RuleActions.NOTIFY, "read" to RuleActions.READ, "open" to RuleActions.OPENS,
        "tell_time" to "dis moi l heure", "tell_date" to "dis moi la date", "tell_battery" to "dis moi la batterie", "music_on" to "mets de la musique", "music_off" to "coupe la musique",
        "sound_on" to "remets le son", "sound_off" to "mets le silencieux", "vibrate" to "mets le vibreur", "quiet_on" to "active ne pas deranger", "quiet_off" to "desactive ne pas deranger",
        "volume" to RuleActions.LOUD, "ring_volume" to RuleActions.LOUD_RING, "torch_on" to "allume la lampe", "torch_off" to "eteins la lampe"
    )
    private val FIELDS = setOf("when", "hours", "every", "from", "to", "days", "date", "step", "who", "word", "app", "level", "do", "ask", "choices", "no")
    private val ACT_FIELDS = setOf("act", "text", "app", "level")
    private const val MOST_TEXT = 120
    private const val MOST_SAID = 220
    private const val MOST_NAME = 40
    /** Un lien ou un numéro que la personne n'a pas écrit : l'IA n'a pas à en donner. */
    private val ADDRESS = Regex("https?:|www\\.|\\b[\\w-]+\\.(?:com|fr|net|org|info|app|io|co|uk|eu)\\b|@|\\d(?:[ .-]?\\d){3,}", RegexOption.IGNORE_CASE)

    /** Ce brouillon ne se lit pas, ou sort du cadre : il est refusé en entier. */
    private class Refused : RuntimeException()
    private fun no(): Nothing = throw Refused()

    fun read(raw: String, said: Said, now: LocalDateTime = LocalDateTime.now()): Reply? = try {
        val from = raw.indexOf('{'); val to = raw.lastIndexOf('}')
        if (from < 0 || to < from) null else reply(JSONObject(raw.substring(from, to + 1)), said, now)
    } catch (_: Exception) { null }

    private fun reply(o: JSONObject, said: Said, now: LocalDateTime): Reply {
        if (o.keys().asSequence().any { it !in FIELDS }) no()
        words(o, "ask", MOST_SAID, said).let { if (it.isNotEmpty()) return Reply.Question(it, strings(o, "choices").map { c -> clean(c, MOST_TEXT, said) }.filter { c -> c.isNotEmpty() }.distinct().also { c -> if (c.size > 4) no() }) }
        val why = words(o, "no", MOST_SAID, said)
        return if (o.has("when")) Reply.Draft(rule(o, said, now), why) else if (why.isNotEmpty()) Reply.No(why) else no()
    }

    private fun rule(o: JSONObject, said: Said, now: LocalDateTime): Automations.Rule {
        val kind = WHEN[o.getString("when")] ?: no()
        val days = o.optJSONArray("days")?.let { a -> (0 until a.length()).map { a.getInt(it) } }.orEmpty().onEach { if (it !in 1..7) no() }.toSet().takeIf { it != ReflexTime.EVERY_DAY }.orEmpty()
        val from = hour(o, "from"); val to = hour(o, "to")
        val blank = Automations.Rule(0, said.phrase, kind, "", Automations.Act.NOTIFY, "", days = days)
        val whenever = blank.copy(from = if (from == null || to == null) "" else ReflexTime.HHMM.format(from), to = if (from == null || to == null) "" else ReflexTime.HHMM.format(to))
        val rule = when (kind) {
            Automations.Kind.TIME -> time(blank, o, from, to, now)
            Automations.Kind.MESSAGE_FROM, Automations.Kind.MISSED_CALL -> whenever.copy(param = name(o, "who", said))
            Automations.Kind.KEYWORD -> whenever.copy(param = name(o, "word", said))
            Automations.Kind.APP_NOTIFICATION, Automations.Kind.APP_OPENED -> whenever.copy(param = name(o, "app", said))
            Automations.Kind.BATTERY_LOW -> whenever.copy(param = "${level(o, 20, 5..95)}")
            Automations.Kind.BATTERY_ABOVE -> whenever.copy(param = "${level(o, 80, 5..95)}")
            Automations.Kind.BLUETOOTH, Automations.Kind.BLUETOOTH_OFF -> whenever.copy(param = "voiture")
            else -> whenever
        }
        val todo = o.getJSONArray("do")
        if (todo.length() !in 1..Automations.MOST_ACTIONS) no()
        val actions = (0 until todo.length()).map { action(todo.get(it), said) }.distinct()
        if (RuleActions.READ in actions && !kind.hears) no()
        return rule.doing(actions, said.phrase)
    }

    private fun time(r: Automations.Rule, o: JSONObject, from: LocalTime?, to: LocalTime?, now: LocalDateTime): Automations.Rule {
        val every = o.optInt("every")
        val hours = if (every != 0) ReflexTime.spread(from ?: LocalTime.of(9, 0), to ?: LocalTime.of(19, 0), every) ?: no()
            else strings(o, "hours").map { clock(it) ?: no() }.distinct().sorted()
        if (hours.size > ReflexTime.MOST_HOURS) no()
        if (o.has("step")) return spaced(r, o, hours, now)
        val date = o.optString("date").trim()
        val good = when (date.length) {
            0 -> true
            2 -> date.toInt() in 1..31
            5 -> LocalDate.parse("2028-$date") != null
            else -> LocalDate.parse(date) != null
        }
        if (!good) no()
        // Un jour déjà passé : la personne choisira le bon
        val past = date.length > 5 && (hours.lastOrNull()?.let { LocalDate.parse(date).atTime(it) <= now } ?: (LocalDate.parse(date) < now.toLocalDate()))
        return r.copy(param = hours.joinToString(" ") { ReflexTime.HHMM.format(it) }, days = if (date.isEmpty()) r.days else emptySet(), date = if (past) ReflexTime.SOME_DAY else date)
    }

    /** Un jour sur deux, une semaine sur deux : à partir de la date dite, ou du prochain de ces jours dont l'heure n'est pas passée. */
    private fun spaced(r: Automations.Rule, o: JSONObject, hours: List<LocalTime>, now: LocalDateTime): Automations.Rule {
        val step = o.getInt("step").also { if (it !in 2..ReflexTime.MOST_STEP || r.days.size > 1 || r.days.isNotEmpty() && it % 7 != 0) no() }
        val said = o.optString("date").trim().ifEmpty { null }?.let { LocalDate.parse(it) }?.takeIf { it >= now.toLocalDate() }
        val first = (0L..7L).map { now.toLocalDate().plusDays(it) }.first { d -> (r.days.isEmpty() || d.dayOfWeek.value in r.days) && (hours.isEmpty() || hours.any { d.atTime(it) > now }) }
        return r.copy(param = hours.joinToString(" ") { ReflexTime.HHMM.format(it) }, days = emptySet(), date = ReflexTime.spaced(said ?: first, step))
    }

    /** Une action, écrite « notify » ou {"act":"remind","text":"…"}. */
    private fun action(a: Any, said: Said): String {
        val o = a as? JSONObject ?: JSONObject().put("act", a as? String ?: no())
        if (o.keys().asSequence().any { it !in ACT_FIELDS }) no()
        val act = o.getString("act")
        val command = ACTS[act] ?: no()
        return when (act) {
            "remind", "say" -> command + Lang.cap(words(o, "text", MOST_TEXT, said))
            "show_how" -> command + words(o, "text", MOST_TEXT, said)
            "open" -> command + name(o, "app", said)
            "volume" -> command + level(o, 50, 0..100)
            "ring_volume" -> command + level(o, 100, 0..100)
            else -> command
        }
    }

    private fun strings(o: JSONObject, key: String): List<String> = (if (o.has(key)) o.get(key) as? JSONArray ?: no() else return emptyList()).let { a -> (0 until a.length()).map { a.get(it) as? String ?: no() } }

    private fun level(o: JSONObject, usual: Int, range: IntRange) = if (!o.has("level")) usual else o.getInt("level").also { if (it !in range) no() }

    private val CLOCK = Regex("([01]?\\d|2[0-3]):([0-5]\\d)")
    private fun clock(s: String): LocalTime? = CLOCK.matchEntire(s.trim())?.destructured?.let { (h, m) -> LocalTime.of(h.toInt(), m.toInt()) }
    private fun hour(o: JSONObject, key: String): LocalTime? = o.optString(key).ifBlank { null }?.let { clock(it) ?: no() }

    /** Un texte écrit par l'IA, sur une ligne, sans dessin. Trop long, ou avec une adresse que la personne n'a pas donnée : refusé. */
    private fun words(o: JSONObject, key: String, most: Int, said: Said): String = clean(if (o.has(key)) o.get(key) as? String ?: no() else "", most, said)
    private fun clean(s: String, most: Int, said: Said): String {
        val t = back(s.filter { c -> !c.isSurrogate() && Character.getType(c).toByte() != Character.OTHER_SYMBOL && c != '\uFE0F' && c != '\u200D' }.replace(Regex("[*_`\\s]+"), " ").trim(), said)
        val own = said.own.filter { it.isDigit() }
        if (t.length > most || ADDRESS.findAll(t).any { m -> m.value.filter { it.isDigit() }.let { it.isEmpty() || it !in own } }) no()
        return t
    }

    /** Un nom que la personne a dit elle-même. Sinon rien : elle le choisira. */
    private fun name(o: JSONObject, key: String, said: Said): String {
        val n = clean(if (o.has(key)) o.get(key) as? String ?: no() else "", MOST_NAME, said)
        val want = Folded(n).text
        val own = Folded(said.own).text
        return n.takeIf { want.isNotEmpty() && (" $want " in " $own " || want.length >= 4 && want.replace(" ", "") in own.replace(" ", "")) }.orEmpty()
    }
}
