package com.pasapasdev.guidage

/**
 * « When the battery is full, let me know » : lire un réflexe écrit en anglais ([Automations.read]). Un moment se lit d'abord ([ReflexTime]).
 * Sinon la phrase se coupe en deux, d'un côté la condition, de l'autre l'action, dans n'importe quel ordre ; chaque moitié se compare sans
 * l'ordre de ses mots ([Gloss]). L'action est retenue en français, telle que [RuleActions] la comprend. Logique pure (ReflexesTest).
 */
internal object Reflexes {

    /** [need] : dans chacune de ces familles, au moins un mot est dit. [may] : ce qui peut s'y ajouter. */
    private class Shape(need: List<String>, may: String = "") {
        val need = need.map { it.split('|').toSet() }
        private val all = this.need.flatten().toSet() + may.split('|')
        fun fits(words: Set<String>) = need.all { f -> words.any { it in f } } && all.containsAll(words)
    }

    private fun shape(vararg need: String, may: String = "") = Shape(need.toList(), may)

    private const val PHONE = "telephone|chargeur|charge"
    private val CONDITIONS = listOf(
        Automations.Kind.BATTERY_FULL to shape("batterie|telephone", "pleine", may = "charge"),
        Automations.Kind.BATTERY_LOW to shape("batterie", "faible|sous"),
        Automations.Kind.CHARGER_OFF to shape("debrancher", may = PHONE),
        Automations.Kind.HEADPHONES to shape("casque", "brancher|connecter|mettre|utiliser"),
        Automations.Kind.CHARGER_ON to shape("brancher|charge|mettre|connecter", PHONE),
        Automations.Kind.BLUETOOTH to shape("voiture|bluetooth", "connecter|monter|entrer|arriver|brancher", may = "voiture|bluetooth|telephone"),
        Automations.Kind.WIFI_OFF to shape("wifi", "perdre|debrancher|quitter|desactiver", may = "telephone"),
        Automations.Kind.WIFI_ON to shape("wifi", "connecter|arriver", may = "telephone|maison"),
        Automations.Kind.WIFI_ON to shape("maison", "arriver|entrer")
    )
    private val WRITES = "message|sms|mail|ecrire|envoyer|recevoir|repondre|texte|whatsapp|avoir".split('|').toSet()
    private val HEARS = "notification|recevoir|avoir|arriver|application".split('|').toSet()

    private val SET = "mettre|activer|regler|passer|changer|telephone|mode"
    private val OFF = "desactiver|arreter|enlever|debrancher|supprimer"
    private val ACTIONS = listOf(
        "coupe la musique" to shape("musique", "pause|$OFF", may = SET),
        "mets de la musique" to shape("musique", "jouer|mettre|lancer|ouvrir|activer"),
        "remets le son" to shape("silencieux|vibreur", OFF, may = "mode|telephone"),
        "mets le silencieux" to shape("silencieux", may = SET),
        "mets le silencieux" to shape("son", OFF, may = "telephone"),
        "mets le vibreur" to shape("vibreur", may = SET),
        "remets le son" to shape("son", "mettre|activer|remettre", may = "telephone"),
        "desactive ne pas deranger" to shape("deranger", OFF, may = "ne|pas|mode"),
        "active ne pas deranger" to shape("deranger", may = "ne|pas|$SET"),
        "eteins la lampe" to shape("lampe", OFF),
        "allume la lampe" to shape("lampe", "activer|allumer|mettre|lancer|ouvrir"),
        "dis moi l heure" to shape("dire|donner|lire", "heure"),
        "dis moi la date" to shape("dire|donner|lire", "date"),
        "dis moi la batterie" to shape("dire|donner|lire", "batterie", may = "pleine|niveau")
    )
    private val VOLUME = shape("volume|son", may = "$SET|augmenter|baisser|sous")
    private val NOTIFY = shape("prevenir|dire|rappeler", may = "notification|envoyer")
    private val READ = shape("lire|dire", "lire", may = "message|sms|mail|ecrire|texte|dire")

    /** Un petit mot se retire de chaque bout : ce qui est à dire n'en a pas besoin. */
    private fun text(phrase: String, bits: List<Gloss.Bit>) = bits.ifEmpty { null }?.let { phrase.substring(it.first().start, it.last().end).trim().trim(',', '.', ':', '"', '«', '»', '“', '”', ' ') }.orEmpty()

    private const val LEAD = "(?:when|whenever|if|once|as soon as|every time|each time)"
    private val ALSO = Regex("(?i)\\b$LEAD\\b|\\?\\s*$")
    private val FIRST = Regex("(?i)$LEAD (.+?), (.+)")
    private val LAST = Regex("(?i)(.+?),? $LEAD (.+)")
    private const val WIRES = "(?:headphones?|earphones?|earbuds?|headset|airpods)"
    /** Une condition entière, et le nom ou le nombre qu'elle attend. */
    private val EVENTS = listOf(
        Automations.Kind.BATTERY_ABOVE to "(?:the |my )?battery (?:reaches|gets to|hits|goes above|is above|goes over|is charged to) (\\d{1,2})(?: percent)?",
        Automations.Kind.BATTERY_LOW to "(?:the |my )?battery (?:is at|is|gets down to|goes down to|drops to|falls to) (\\d{1,2})(?: percent)?",
        Automations.Kind.WIFI_OFF to "i (?:leave|go out of) (?:my |the )?(?:home|house|place|apartment|flat)",
        Automations.Kind.HEADPHONES_OFF to "i (?:unplug|remove|take off|take out|disconnect) (?:my |the )?$WIRES",
        Automations.Kind.BLUETOOTH_OFF to "i (?:get out of|leave) (?:my |the )?car|(?:the |my )?(?:car|bluetooth) disconnects",
        Automations.Kind.MISSED_CALL to "i (?:miss|missed|get a missed|have a missed) (?:a )?(?:phone )?call(?: from (.+))?",
        Automations.Kind.UNKNOWN_LINK to "(?:an unknown number|a stranger|someone i don t know|an unknown person) (?:sends|texts|writes) me (?:a )?(?:(?:text |message |text message )with a )?link",
        Automations.Kind.KEYWORD to "an? (?:message|text|text message|email|e mail) (?:contains|says|has|mentions|is about|talks about)(?: the word| (?:an?|the|my)(?= ))? (.+)",
        Automations.Kind.APP_OPENED to "i (?:open|launch|start)(?: the)? (.+?)(?: app)?",
        Automations.Kind.SILENT to "(?:the |my )?phone (?:(?:is|goes|gets|is put|is set)(?: on| to| in| into)? (?:silent|vibrate|mute|muted)(?: mode)?|stops ringing|(?:doesn t|won t) ring(?: any ?more)?)|(?:the |my )?(?:phone s )?(?:ringer|ringtone|sound) (?:is|gets|goes)(?: turned)? off|i (?:mute|silence) (?:my |the )?phone",
        Automations.Kind.UNLOCK to "i (?:wake up|get up|get out of bed)(?: in the morning)?|i (?:unlock|turn on|pick up) (?:my |the )?phone(?: in the morning| for the first time(?: in the morning| of the day)?)?"
    ).map { (kind, r) -> kind to Regex(r) }

    /** « When I open WhatsApp » : la condition, sans « when ». */
    private fun event(clause: String): Pair<Automations.Kind, String>? = Folded(clause).let { f ->
        EVENTS.firstNotNullOfOrNull { (kind, r) -> r.matchEntire(f.text)?.let { m -> kind to (m.groups.drop(1).firstNotNullOfOrNull { it }?.let { g -> f.words(g.range) } ?: if (kind == Automations.Kind.BLUETOOTH_OFF) "voiture" else "") } }
            // « When my battery is at 80% » : elle se charge
            ?.let { (kind, p) -> if (kind == Automations.Kind.BATTERY_LOW && p.toInt() >= 50 && " is " in " ${f.text} ") Automations.Kind.BATTERY_ABOVE to p else kind to p }
            ?.takeIf { (kind, p) -> kind != Automations.Kind.BATTERY_ABOVE && kind != Automations.Kind.BATTERY_LOW || p.toInt() in 5..95 }
    }

    /** L'identifiant vaut 0 : il est donné à l'enregistrement. */
    fun read(phrase: String, gloss: Gloss): Automations.Rule? {
        ReflexTime.read(phrase)?.let { t -> return doing(Automations.Rule(0, phrase, Automations.Kind.TIME, t.hours, Automations.Act.NOTIFY, "", days = t.days, date = t.date), t.rest, gloss) }
        for ((clause, todo) in listOfNotNull(FIRST.matchEntire(phrase.trim())?.destructured?.let { (a, b) -> a to b }, LAST.matchEntire(phrase.trim())?.destructured?.let { (a, b) -> b to a })) {
            val (kind, param) = event(clause) ?: continue
            return doing(Automations.Rule(0, phrase, kind, param, Automations.Act.NOTIFY, ""), todo, gloss)
        }
        // « Remind me to call Paul » : il ne manque que l'heure
        if (!ALSO.containsMatchIn(phrase) && !ReflexTime.odd(phrase)) Folded(phrase).let { f -> REMIND.matchEntire(f.text) }?.let { return Automations.someday(listOf(action(phrase, gloss)!!), phrase.trim()) }
        val bits = gloss.read(phrase)
        if (bits.size < 2 || bits.size > 60) return null
        // La virgule d'abord : c'est là que la plupart des phrases se coupent
        val commas = bits.indices.drop(1).filter { i -> phrase.substring(bits[i - 1].end, maxOf(bits[i - 1].end, bits[i].start)).any { it in ",;" || it == ':' && !(isNumber(bits[i - 1]) && isNumber(bits[i])) } }
        for (i in commas + (1 until bits.size).filter { it !in commas }) {
            val (a, b) = bits.subList(0, i) to bits.subList(i, bits.size)
            pair(phrase, a, b, gloss)?.let { return it }
            pair(phrase, b, a, gloss)?.let { return it }
        }
        return null
    }

    private fun pair(phrase: String, condition: List<Gloss.Bit>, action: List<Gloss.Bit>, gloss: Gloss): Automations.Rule? {
        val (kind, param) = condition(condition) ?: return null
        return doing(Automations.Rule(0, phrase, kind, param, Automations.Act.NOTIFY, ""), text(phrase, action), gloss)
    }

    private val THEN = Regex("(?i),? (?:and )?then |,? and |, ")

    /** [rule], avec [todo], ce qu'il faut faire. « Open WhatsApp and turn on the flashlight » : deux actions. Null : ce n'en est pas une. */
    private fun doing(rule: Automations.Rule, todo: String, gloss: Gloss): Automations.Rule? {
        val parts = todo.split(THEN).filter { it.isNotBlank() }.map { action(it, gloss) }
        val all = if (parts.size in 2..Automations.MOST_ACTIONS && RuleActions.distinct(parts)) parts.map { it!! } else listOf(action(todo, gloss) ?: return null)
        return if (RuleActions.READ in all && !rule.kind.hears) null else rule.doing(all, todo)
    }

    private val REMIND = Regex("(?:please )?remind me (?:to |of |about |that )?(.+)")
    private val GUIDE = Regex("(?:please )?(?:(?:show|teach) me how to|help me(?: to)?|guide me to|offer to) (.+)")
    private val RING = Regex("(?:set|put|turn)(?: up| down)?(?: the| my)? (?:ringer|ringtone|ring tone|ring)(?: volume)?(?: up| down)?(?: to| at) (?:(\\d{1,3})(?: percent)?|(?:the )?(?:max(?:imum)?|full)(?: volume)?)")
    private val LOUDEST = Regex("(?:set|put|turn)(?: up)?(?: the)? (?:volume|sound)(?: up)? to (?:the )?(?:max(?:imum)?|full)|turn the volume all the way up")

    /** Ce qu'il faut faire, en français ([RuleActions]). Null : ce n'est pas une action. */
    private fun action(todo: String, gloss: Gloss): String? {
        val f = Folded(todo)
        fun words(r: Regex) = r.matchEntire(f.text)?.let { m -> f.words(m.groups[1]?.range) }
        words(REMIND)?.let { return RuleActions.SHOW + Lang.cap(it) }
        words(GUIDE)?.let { return RuleActions.GUIDANCE + it }
        words(RING)?.let { return RuleActions.LOUD_RING + it.ifEmpty { "100" } }
        if (LOUDEST.matches(f.text)) return RuleActions.LOUD + "100"
        return gloss.read(todo).takeIf { it.isNotEmpty() }?.let { action(todo, it) }
    }

    /** « Tell me not to tap the link » : ce qui se dit est « don't tap the link ». */
    private val NOT_TO = Regex("(?i)^not to ")
    private val TO = Regex("(?i)^(?:to|that) ")
    private val TELLS = Regex("^(?:please )?(?:tell|inform|warn|notify) (?!me\\b)")

    private fun numbers(bits: List<Gloss.Bit>) = bits.filter { it.unknown }.flatMap { it.words }.mapNotNull { it.toIntOrNull() }
    private fun isNumber(b: Gloss.Bit) = b.unknown && b.words.all { w -> w.all { it.isDigit() } }

    private fun condition(bits: List<Gloss.Bit>): Pair<Automations.Kind, String>? {
        val words = bits.flatMapTo(LinkedHashSet()) { it.to.orEmpty() }
        if ("tous" in words) return time(bits, words)?.let { Automations.Kind.TIME to it }
        if (!words.remove("quand") || bits.any { it.mark == "!" }) return null
        val numbers = numbers(bits)
        val names = bits.filter { it.unknown && !isNumber(it) }
        if (names.isNotEmpty()) {
            val from = bits.indexOf(names.first())
            val to = bits.indexOf(names.last())
            // Le nom d'une personne ou d'une appli : deux mots au plus, côte à côte
            if (to - from > 1 || numbers.isNotEmpty()) return null
            val name = names.joinToString(" ") { it.raw }
            return when {
                "notification" in words && HEARS.containsAll(words) -> Automations.Kind.APP_NOTIFICATION to name
                words.any { it in WRITES } && WRITES.containsAll(words) -> Automations.Kind.MESSAGE_FROM to name
                else -> null
            }
        }
        // « quand ma fille m'écrit » : c'est son nom qu'il faut ([Automations.unnamed])
        if ("quelqu" in words && (words - "quelqu").let { w -> w.isNotEmpty() && WRITES.containsAll(w) }) return Automations.Kind.MESSAGE_FROM to bits.first { it.says("quelqu") }.raw
        val kind = CONDITIONS.firstOrNull { it.second.fits(words) }?.first ?: return null
        return when (kind) {
            Automations.Kind.BATTERY_LOW -> (if (numbers.isEmpty() && "faible" in words) 20 else numbers.singleOrNull()?.takeIf { it in 5..95 })?.let { kind to "$it" }
            Automations.Kind.BATTERY_FULL -> if (numbers.all { it == 100 }) kind to "" else null
            Automations.Kind.BLUETOOTH -> kind to "voiture"
            else -> if (numbers.isEmpty()) kind to "" else null
        }
    }

    private val TIME_WORDS = setOf("tous", "jour", "matin", "soir", "heure", "quand", "midi", "minuit")
    /** « 8h30 », « 20h », « 10pm ». */
    private val GLUED = Regex("(\\d{1,2})(?:h(\\d{2})?|(am|pm))")

    /** « every day at 10 pm », « every evening at 8 » : 22:00, 20:00. */
    private fun time(bits: List<Gloss.Bit>, words: Set<String>): String? {
        if (!TIME_WORDS.containsAll(words) || bits.any { it.unknown && !isNumber(it) && it.words.none { w -> GLUED.matches(w) } }) return null
        val numbers = bits.filter { it.unknown }.flatMap { it.words }
        val half = numbers.firstNotNullOfOrNull { w -> GLUED.matchEntire(w)?.groupValues?.get(3)?.ifEmpty { null } }
        val said = numbers.joinToString(" ") { w -> GLUED.matchEntire(w)?.let { "${it.groupValues[1]} ${it.groupValues[2]}".trim() } ?: w }.split(' ').mapNotNull { it.toIntOrNull() }
        val h = said.firstOrNull() ?: when { "midi" in words -> 12; "minuit" in words -> 0; else -> return null }
        val m = said.getOrNull(1) ?: 0
        if (said.size > 2) return null
        // « 12 am » est minuit. « Every night at 8 » : 20 heures, mais « every night at 1 » est bien la nuit
        val am = half == "am" || bits.any { it.says("matin") && it.words.joinToString("") == "am" }
        val pm = half == "pm" || bits.any { it.says("soir") && it.words.joinToString("") == "pm" }
        val hour = when { pm && h in 1..11 || "soir" in words && h in 4..11 -> h + 12; am && h == 12 -> 0; else -> h }
        return Automations.hour("$hour", "$m")
    }

    private fun action(phrase: String, bits: List<Gloss.Bit>): String? {
        val words = bits.flatMapTo(LinkedHashSet()) { it.to.orEmpty() }
        if ("quand" in words || "tous" in words) return null
        // Le verbe ouvre la phrase. « 8 am » n'en est pas un : c'est la fin de l'heure
        val verb = bits.firstOrNull { it.useful }?.takeIf { v -> !isNumber(v) && (v.unknown || !TIME_WORDS.containsAll(v.to!!)) } ?: return null
        if (bits.none { it.unknown }) {
            if (READ.fits(words)) return RuleActions.READ
            if (NOTIFY.fits(words)) return RuleActions.NOTIFY
            ACTIONS.firstOrNull { it.second.fits(words) }?.let { return it.first }
        }
        val numbers = numbers(bits)
        if (numbers.size == 1 && bits.none { it.unknown && !isNumber(it) } && VOLUME.fits(words)) return RuleActions.LOUD + numbers[0]
        // « Tell him I'm coming » : c'est écrire à quelqu'un, pas parler
        if (TELLS.containsMatchIn(Folded(phrase).text)) return text(phrase, bits)
        // Le reste est le nom d'une appli, d'un tour de main, ou ce qu'il faut dire
        val after = bits.drop(bits.indexOf(verb) + 1)
        val rest = text(phrase, if (verb.says("dire")) after else after.dropWhile { !it.useful && it.mark != ">" && it.raw.isNotEmpty() })
        return when {
            rest.isEmpty() -> text(phrase, bits)
            verb.says("dire") || verb.says("rappeler") -> RuleActions.SAY + rest.replace(NOT_TO, "don't ").replace(TO, "")
            verb.says("ouvrir") || verb.says("lancer") -> RuleActions.OPENS + rest
            verb.says("faire") || verb.says("refaire") -> RuleActions.REDOES + rest
            else -> text(phrase, bits)
        }
    }
}
