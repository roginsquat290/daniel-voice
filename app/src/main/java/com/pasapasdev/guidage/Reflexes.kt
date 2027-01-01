package com.pasapasdev.guidage

/**
 * « When the battery is full, let me know » : lire un réflexe écrit en anglais ([Automations.read]). La phrase
 * se coupe en deux, d'un côté la condition, de l'autre l'action, dans n'importe quel ordre ; chaque moitié se compare sans l'ordre de ses
 * mots ([Gloss]). L'action est retenue en français, telle que [RuleActions] la comprend. Logique pure (ReflexesTest).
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

    /** L'identifiant vaut 0 : il est donné à l'enregistrement. */
    fun read(phrase: String, gloss: Gloss): Automations.Rule? {
        val bits = gloss.read(phrase)
        if (bits.size < 2 || bits.size > 60) return null
        // La virgule d'abord : c'est là que la plupart des phrases se coupent
        val commas = bits.indices.drop(1).filter { i -> phrase.substring(bits[i - 1].end, maxOf(bits[i - 1].end, bits[i].start)).any { it in ",;" || it == ':' && !(isNumber(bits[i - 1]) && isNumber(bits[i])) } }
        for (i in commas + (1 until bits.size).filter { it !in commas }) {
            val (a, b) = bits.subList(0, i) to bits.subList(i, bits.size)
            pair(phrase, a, b)?.let { return it }
            pair(phrase, b, a)?.let { return it }
        }
        return null
    }

    private fun pair(phrase: String, condition: List<Gloss.Bit>, action: List<Gloss.Bit>): Automations.Rule? {
        val (kind, param) = condition(condition) ?: return null
        val (act, command) = action(phrase, action) ?: return null
        if (act == Automations.Act.READ && kind != Automations.Kind.MESSAGE_FROM && kind != Automations.Kind.APP_NOTIFICATION) return null
        return Automations.Rule(0, phrase, kind, param, act, command, shown = if (command.isEmpty()) "" else text(phrase, action))
    }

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

    /** Ce qu'il faut faire, et la même chose en français. Null : ce n'est pas une action. */
    private fun action(phrase: String, bits: List<Gloss.Bit>): Pair<Automations.Act, String>? {
        val words = bits.flatMapTo(LinkedHashSet()) { it.to.orEmpty() }
        if ("quand" in words || "tous" in words) return null
        // Le verbe ouvre la phrase. « 8 am » n'en est pas un : c'est la fin de l'heure
        val verb = bits.firstOrNull { it.useful }?.takeIf { v -> !isNumber(v) && (v.unknown || !TIME_WORDS.containsAll(v.to!!)) } ?: return null
        val known = bits.none { it.unknown }
        if (known) {
            if (READ.fits(words)) return Automations.Act.READ to ""
            if (NOTIFY.fits(words)) return Automations.Act.NOTIFY to ""
            ACTIONS.firstOrNull { it.second.fits(words) }?.let { return Automations.Act.COMMAND to it.first }
        }
        val numbers = numbers(bits)
        if (numbers.size == 1 && bits.none { it.unknown && !isNumber(it) } && VOLUME.fits(words)) return Automations.Act.COMMAND to "mets le volume a ${numbers[0]}"
        // Le reste est le nom d'une appli, d'un tour de main, ou ce qu'il faut dire
        val after = bits.drop(bits.indexOf(verb) + 1)
        val rest = text(phrase, if (verb.says("dire")) after else after.dropWhile { !it.useful && it.mark != ">" && it.raw.isNotEmpty() })
        return Automations.Act.COMMAND to when {
            rest.isEmpty() -> text(phrase, bits)
            verb.says("dire") || verb.says("rappeler") -> RuleActions.SAY + rest
            verb.says("ouvrir") || verb.says("lancer") -> "ouvre $rest"
            verb.says("faire") || verb.says("refaire") -> "fais $rest"
            else -> text(phrase, bits)
        }
    }
}
