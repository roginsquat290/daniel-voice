package com.pasapasdev.guidage

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.MonthDay
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

/**
 * Quand, dans un réflexe à heure fixe : « tous les lundis à 8 h et à 20 h », « every 2 hours from 9 am to 7 pm », « le 12 mars à 10 h ». Ce qui
 * dit le moment se retire de la phrase, où qu'il soit ; le reste dit quoi faire. Aucune IA : un rappel de médicament n'en voit jamais.
 *
 * Les heures sont écrites « 08:00 20:00 ». Une date : « 2027-03-12 » (une seule fois), « 03-12 » (chaque année) ou « 05 » (chaque mois).
 * Logique pure (ReflexTimeTest).
 */
internal object ReflexTime {

    /** [hours] : vide si la phrase ne dit pas l'heure. [rest] : ce qu'il reste de la phrase. */
    data class Found(val hours: String, val days: Set<Int>, val date: String, val rest: String)

    val EVERY_DAY = (1..7).toSet()
    private val WEEK = (1..5).toSet()
    private val WEEKEND = setOf(6, 7)
    /** « Toutes les 10 minutes » : ce n'est plus un rappel, et Android n'en laisserait pas passer autant. */
    private const val SHORTEST = 15
    const val MOST_HOURS = 24

    private enum class Part(val usual: String) { MORNING("08:00"), NOON("12:00"), AFTERNOON("15:00"), EVENING("20:00"), NONE("") }
    /** [once] : la date à calculer depuis aujourd'hui. */
    private class Days(val days: Set<Int> = emptySet(), val date: String = "", val part: Part = Part.NONE)

    /** Les mots d'une langue. Chaque expression se cherche dans la phrase sans accents ([Folded]). */
    private abstract class Words(dayNames: String, monthNames: String, numbers: String) {
        private val names = dayNames.split(' ')
        private val months = monthNames.split(' ').map { it.split('/') }
        private val said = numbers.split(' ').flatMapIndexed { i, w -> w.split('/').map { it to i + 1 } }.toMap()
        val day = "(?:${names.joinToString("|")})s?"
        val month = "(?:${months.flatten().joinToString("|")})"
        val number = "(?:\\d{1,3}|${said.keys.joinToString("|")})"
        /** Une seule heure. */
        abstract val hour: String
        /** Ce que [hour] a trouvé : l'heure, les minutes, « et demie », midi ou minuit, et le moment de la journée. */
        abstract fun pieces(g: List<String>): List<String>
        abstract val hours: Regex
        abstract val window: Regex
        /** 1 combien, 2 de quoi. */
        abstract val every: Regex
        /** La phrase attend que quelque chose arrive : ce n'est pas une heure. */
        abstract val event: Regex
        abstract fun days(t: String, today: LocalDate): Pair<IntRange, Days>?
        abstract fun step(m: MatchResult): Int
        abstract val edges: Regex

        fun dayOf(w: String) = names.indexOfFirst { w.trimEnd('s') == it.trimEnd('s') } + 1
        fun daysIn(t: String): List<Int> = Regex("\\b$day\\b").findAll(t).map { dayOf(it.value) }.toList()
        fun monthOf(w: String) = months.indexOfFirst { w in it } + 1
        fun numberOf(w: String): Int? = w.toIntOrNull() ?: said[w]
        fun span(from: Int, to: Int): Set<Int> = generateSequence(from) { if (it == to) null else it % 7 + 1 }.toSet()
        fun part(w: String): Part = when {
            Regex("matin|morning").containsMatchIn(w) -> Part.MORNING
            Regex("apres midi|afternoon").containsMatchIn(w) -> Part.AFTERNOON
            Regex("midi|noon").containsMatchIn(w) -> Part.NOON
            Regex("soir|nuit|evening|night").containsMatchIn(w) -> Part.EVENING
            else -> Part.NONE
        }

        /** « 8 h du soir » : 20 heures. « Tous les soirs à 8 h » aussi, mais « à 1 h » reste la nuit. */
        fun read(m: MatchResult, part: Part): LocalTime? {
            val (h, min, more, word, own) = pieces(m.groupValues)
            val p = part(own).takeIf { it != Part.NONE } ?: part
            val minutes = min.toIntOrNull() ?: when { more.startsWith("demi") || more == "half" -> 30; "quart" in more -> 15; else -> 0 }
            val pm = own.trim() in setOf("pm", "p m")
            val am = own.trim() in setOf("am", "a m")
            val n = h.toIntOrNull() ?: if (word.startsWith("minuit") || word == "midnight") 0 else 12
            val at = when {
                word.isNotEmpty() -> n
                am -> n % 12
                pm && n < 12 || p == Part.EVENING && n in 4..11 || p == Part.AFTERNOON && n in 1..7 -> n + 12
                else -> n
            }
            return if (at in 0..23 && minutes in 0..59) LocalTime.of(at, minutes) else null
        }

        /** Une date sans année : la prochaine fois qu'elle arrive. */
        fun date(day: Int?, month: Int, year: Int?, yearly: Boolean, today: LocalDate): String? = try {
            val md = MonthDay.of(month, day!!)
            if (yearly) "%02d-%02d".format(month, day) else (year?.let { LocalDate.of(it, month, day) } ?: md.atYear(today.year).let { if (it < today) md.atYear(today.year + 1) else it }).toString()
        } catch (_: Exception) { null }
    }

    private object French : Words(
        "lundi mardi mercredi jeudi vendredi samedi dimanche",
        "janvier fevrier mars avril mai juin juillet aout septembre octobre novembre decembre",
        "une/un deux trois quatre cinq six sept huit neuf dix onze douze treize quatorze quinze"
    ) {
        override val hour = "(?:(\\d{1,2})(?:(?: ?(?:heures?|h) ?|:)([0-5]\\d)(?! ?(?:heures?|h)\\b)| ?(?:heures?|h)(?: et (demie?|quart))?)|(midi|minuit))( du (?:matin|soir)| de l apres midi)?"
        override fun pieces(g: List<String>) = g.drop(1)
        override val hours = Regex("\\b(?:a|vers|des) $hour(?:(?: et|) (?:a |vers )?$hour)*(?![\\p{L}\\d])")
        override val window = Regex("\\b(?:entre|de|des) $hour (?:et|a|jusqu a) $hour(?![\\p{L}\\d])")
        override val every = Regex("\\b(?:toutes les|tous les|chaque) (?:($number) )?(demi heures?|quarts? d heure|heures?|minutes?)\\b")
        override val event = Regex("^(?:guidage )?(?:quand|lorsque|lorsqu|des que|des qu|si|s il|chaque fois|a chaque fois|au moment ou|apres que)\\b")
        override val edges = Regex("^(?:(?:alors|puis|et|il faut|je veux que tu|peux tu|tu) )+|(?: (?:alors|puis|et))+$")
        private const val PART = "(?: (matin|midi|soir|apres midi|nuit)s?)?"
        private val RANGE = Regex("\\b(?:du|de) ($day) (?:au|a|jusqu au) ($day)\\b$PART")
        private val WEEKLY = Regex("\\b(?:tous les|chaque|les?) $day(?:(?: et| ou|)(?: tous les| chaque| les?|) $day)*\\b$PART")
        private val SEVERAL = Regex("\\b$day(?: et|)(?: $day(?: et|))* $day\\b$PART")
        private val ONE = Regex("\\b(?:ce )?($day)(?: prochain| qui vient)?\\b$PART")
        private val WORKING = Regex("\\b(?:en semaine|(?:tous )?les jours (?:de|en) semaine|les jours ouvres|les jours ouvrables)\\b$PART")
        private val ENDS = Regex("\\b(?:tous les|chaque|les?) week ?ends?\\b$PART")
        private val FIRST = "(\\d{1,2}|1ers?|premiers?)"
        private val MONTHLY = Regex("\\b(?:tous )?les? $FIRST (?:de chaque mois|du mois|chaque mois|tous les mois)\\b|\\b(?:tous les mois|chaque mois) le $FIRST(?: du mois)?\\b")
        private val DATE = Regex("\\b(tous les ans |chaque annee )?(le|tous les)(?: $day)? $FIRST ($month)(?: (20\\d\\d))?( tous les ans| chaque annee| de chaque annee)?\\b")
        private val SOON = Regex("\\b(apres demain|demain|aujourd hui|ce|cet|cette)(?: (matin|midi|soir|apres midi|nuit))?\\b")
        private val DAILY = Regex("\\b(?:tous les (?:jours|matins|midis|soirs|apres midis?)|toutes les nuits|chaque (?:jour|matin|midi|soir|apres midi|nuit)|le (?:matin|midi|soir)|l apres midi|la nuit|quotidiennement)\\b")

        private fun first(w: String) = w.toIntOrNull() ?: 1

        override fun days(t: String, today: LocalDate): Pair<IntRange, Days>? {
            DATE.find(t)?.let { m ->
                val g = m.groupValues
                return date(first(g[3]), monthOf(g[4]), g[5].toIntOrNull(), g[1].isNotEmpty() || g[6].isNotEmpty() || g[2] == "tous les", today)?.let { m.range to Days(date = it) }
            }
            MONTHLY.find(t)?.let { m -> return first(m.groupValues[1].ifEmpty { m.groupValues[2] }).takeIf { it in 1..31 }?.let { m.range to Days(date = "%02d".format(it)) } }
            RANGE.find(t)?.let { m -> return m.range to Days(span(dayOf(m.groupValues[1]), dayOf(m.groupValues[2])), part = part(m.groupValues[3])) }
            WORKING.find(t)?.let { m -> return m.range to Days(WEEK, part = part(m.groupValues[1])) }
            ENDS.find(t)?.let { m -> return m.range to Days(WEEKEND, part = part(m.groupValues[1])) }
            (WEEKLY.find(t) ?: SEVERAL.find(t))?.let { m -> return m.range to Days(daysIn(m.value).toSet(), part = part(m.groupValues[1])) }
            DAILY.find(t)?.let { m -> return m.range to Days(EVERY_DAY, part = part(m.value)) }
            SOON.find(t)?.takeIf { it.groupValues[1] in NAMED || it.groupValues[2].isNotEmpty() }?.let { m ->
                val later = when (m.groupValues[1]) { "demain" -> 1L; "apres demain" -> 2L; else -> 0L }
                return m.range to Days(date = today.plusDays(later).toString(), part = part(m.groupValues[2]))
            }
            return ONE.find(t)?.let { m -> m.range to Days(date = next(dayOf(m.groupValues[1]), today), part = part(m.groupValues[2])) }
        }

        private val NAMED = setOf("demain", "apres demain", "aujourd hui")

        override fun step(m: MatchResult): Int = when {
            m.groupValues[2].startsWith("demi") -> 30
            m.groupValues[2].startsWith("quart") -> 15
            else -> (if (m.groupValues[1].isEmpty()) 1 else numberOf(m.groupValues[1]) ?: 0) * if (m.groupValues[2].startsWith("heure")) 60 else 1
        }
    }

    private object English : Words(
        "monday tuesday wednesday thursday friday saturday sunday",
        "january/jan february/feb march/mar april/apr may june/jun july/jul august/aug september/sept/sep october/oct november/nov december/dec",
        "one/an/a two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen"
    ) {
        override val hour = "(?:(?:(half|(?:a )?quarter) past )?(\\d{1,2})(?:h|(?:h|[: ])([0-5]\\d)(?! ?(?:am|pm|o clock)? ?\\d))?(?: o clock)?|(noon|midday|midnight))( ?(?:am|pm|a m|p m)\\b| in the (?:morning|evening|afternoon)| at night)?"
        override fun pieces(g: List<String>) = listOf(g[2], g[3], g[1], g[4], g[5])
        override val hours = Regex("\\b(?:at|around|about) $hour(?:(?: (?:and|or)(?: at)?| at) $hour)*(?![\\p{L}\\d]| \\d)")
        override val window = Regex("\\b(?:between|from) $hour (?:and|to|until|till) $hour(?![\\p{L}\\d])")
        override val every = Regex("\\b(?:(?:every|each) (?:($number|other) )?(half(?: an)? hour|hours?|minutes?)|()(hourly))\\b")
        override val event = Regex("\\b(?:when|whenever|if|once|as soon as|every time|each time)\\b")
        override val edges = Regex("^(?:(?:then|and|please|to|i want you to|can you|could you) )+|(?: (?:then|and|please))+$")
        private const val PART = "(?: (morning|noon|afternoon|evening|night)s?)?"
        private val RANGE = Regex("\\b(?:from |every )?($day) (?:to|through|until|till) ($day)\\b$PART")
        private val WEEKLY = Regex("\\b(?:(?:every|each) $day|on $day(?=(?: and| or|)(?: on| every| each|) $day)|(?:on )?(?:${"monday tuesday wednesday thursday friday saturday sunday".split(' ').joinToString("|") { it + "s" }}))(?:(?: and| or|)(?: on| every| each|) $day)*\\b$PART")
        private val ONE = Regex("\\b(?:on |this |next )?($day)\\b$PART")
        private val WORKING = Regex("\\b(?:(?:on |every |each )(?:weekday|week day)s?|weekdays|during the week)\\b$PART")
        private val ENDS = Regex("\\b(?:on|at|every|each|during)(?: the)? week ?ends?\\b$PART")
        private const val NTH = "(\\d{1,2})(?:st|nd|rd|th)?"
        private val MONTHLY = Regex("\\b(?:on )?the $NTH (?:day )?(?:of (?:every|each|the) month|every month|each month)\\b|\\b(?:every month|each month|monthly) on the $NTH\\b")
        private val DATE = Regex("\\b(every year |each year )?(?:on |every )?(?:the )?(?:$NTH (?:of )?($month)|($month) (?:the )?$NTH)\\b(?: (20\\d\\d))?( every year| each year)?")
        private val SOON = Regex("\\b(the day after tomorrow|tomorrow|today|tonight|this)(?: (morning|noon|afternoon|evening|night))?\\b")
        private val DAILY = Regex("\\b(?:(?:every|each) (?:single )?(?:day|morning|noon|afternoon|evening|night)|in the (?:morning|evening|afternoon)s?|at night|everyday|daily|nightly)\\b")

        override fun days(t: String, today: LocalDate): Pair<IntRange, Days>? {
            DATE.find(t)?.let { m ->
                val g = m.groupValues
                val yearly = g[1].isNotEmpty() || g[7].isNotEmpty() || m.value.startsWith("every ")
                return date(g[2].ifEmpty { g[5] }.toIntOrNull(), monthOf(g[3].ifEmpty { g[4] }), g[6].toIntOrNull(), yearly, today)?.let { m.range to Days(date = it) }
            }
            MONTHLY.find(t)?.let { m -> return m.groupValues[1].ifEmpty { m.groupValues[2] }.toInt().takeIf { it in 1..31 }?.let { m.range to Days(date = "%02d".format(it)) } }
            RANGE.find(t)?.let { m -> return m.range to Days(span(dayOf(m.groupValues[1]), dayOf(m.groupValues[2])), part = part(m.groupValues[3])) }
            WORKING.find(t)?.let { m -> return m.range to Days(WEEK, part = part(m.groupValues[1])) }
            ENDS.find(t)?.let { m -> return m.range to Days(WEEKEND, part = part(m.groupValues[1])) }
            WEEKLY.find(t)?.let { m -> return m.range to Days(daysIn(m.value).toSet(), part = part(m.groupValues[1])) }
            SOON.find(t)?.takeIf { it.groupValues[1] != "this" || it.groupValues[2].isNotEmpty() }?.let { m ->
                val later = when (m.groupValues[1]) { "tomorrow" -> 1L; "the day after tomorrow" -> 2L; else -> 0L }
                return m.range to Days(date = today.plusDays(later).toString(), part = part(m.value))
            }
            DAILY.find(t)?.let { m -> return m.range to Days(EVERY_DAY, part = part(m.value)) }
            return ONE.find(t)?.let { m -> m.range to Days(date = next(dayOf(m.groupValues[1]), today), part = part(m.groupValues[2])) }
        }

        override fun step(m: MatchResult): Int {
            val unit = m.groupValues[2].ifEmpty { m.groupValues[4] }
            return when {
                unit.startsWith("half") -> 30
                unit == "hourly" -> 60
                else -> (when (val n = m.groupValues[1]) { "" -> 1; "other" -> 2; else -> numberOf(n) ?: 0 }) * if (unit.startsWith("hour")) 60 else 1
            }
        }
    }

    /** Le prochain jour de ce nom. Aujourd'hui compte : l'heure dira s'il est trop tard ([next]). */
    private fun next(day: Int, today: LocalDate): String = (0L..6L).map { today.plusDays(it) }.first { it.dayOfWeek.value == day }.toString()

    private const val GONE = '\u0001'

    /** Null : la phrase ne dit pas de moment, ou le dit d'une façon que Guidâge ne comprend pas. */
    fun read(phrase: String, now: LocalDateTime = LocalDateTime.now()): Found? {
        val w = if (Lang.french) French else English
        // « à 8 h, 12 h et 20 h » : la virgule sépare deux heures
        val said = Folded(phrase.replace(Regex(",(?= \\d)"), if (Lang.french) " et" else " and"))
        if (w.event.containsMatchIn(said.text)) return null
        // « 8:30 » garde ses deux points, sinon « 10 20 » serait une heure
        var t = said.text.mapIndexed { i, c -> if (c == ' ' && i in 1 until said.text.length - 1 && said.raw[said.place(i..i).first] == ':' && said.text[i - 1].isDigit() && said.text[i + 1].isDigit()) ':' else c }.joinToString("")
        val gone = ArrayList<IntRange>()
        fun cut(r: IntRange) { gone += r; t = t.replaceRange(r, GONE.toString().repeat(r.count())) }

        val step = w.every.find(t)?.let { m -> cut(m.range); w.step(m).takeIf { it in SHORTEST..12 * 60 } ?: return null }
        val window = if (step == null) null else w.window.find(t)?.also { cut(it.range) }
        val hours = if (step == null) w.hours.find(t)?.also { cut(it.range) } else null
        val (range, d) = w.days(t, now.toLocalDate()) ?: (null to null)
        range?.let { cut(it) }
        if (step == null && hours == null && d == null) return null
        // Une deuxième heure, ou un nombre qui reste collé : la phrase dit autre chose
        val one = Regex(w.hour)
        fun times(m: MatchResult) = one.findAll(m.value).map { w.read(it, d?.part ?: Part.NONE) ?: return@map null }.toList()
        val at: List<LocalTime> = when {
            step != null -> {
                val (from, to) = window?.let { m -> times(m).let { l -> (l.getOrNull(0) ?: return null) to (l.getOrNull(1) ?: return null) } } ?: (LocalTime.of(9, 0) to LocalTime.of(19, 0))
                spread(from, to, step) ?: return null
            }
            hours != null -> times(hours).map { it ?: return null }
            else -> listOfNotNull(d!!.part.usual.ifEmpty { null }?.let { LocalTime.parse(it) })
        }.distinct().sorted()
        if (at.size > MOST_HOURS) return null
        // « À 15 h, rappelle-moi… » : aujourd'hui, ou demain s'il est trop tard
        val date = when {
            d != null -> d.date
            step != null -> ""
            else -> now.toLocalDate().let { if (at.any { h -> it.atTime(h) > now }) it else it.plusDays(1) }.toString()
        }
        return Found(at.joinToString(" ") { HHMM.format(it) }, d?.days.orEmpty().takeIf { it != EVERY_DAY }.orEmpty(), date, rest(said, gone, w.edges))
    }

    /** Toutes les [step] minutes, de [from] à [to]. Null : il n'y en a aucune, ou beaucoup trop. */
    fun spread(from: LocalTime, to: LocalTime, step: Int): List<LocalTime>? {
        if (step < SHORTEST) return null
        val a = from.toSecondOfDay() / 60
        val b = to.toSecondOfDay() / 60
        return (a..b step step).map { LocalTime.of(it / 60, it % 60) }.takeIf { it.size in 1..MOST_HOURS }
    }

    /** La phrase sans ce qui dit le moment, ni les virgules et les petits mots qui l'attachaient. */
    private fun rest(said: Folded, gone: List<IntRange>, edges: Regex): String {
        val keep = StringBuilder()
        val holes = gone.map { said.place(it) }
        said.raw.forEachIndexed { i, c -> if (holes.any { i in it }) { if (keep.isNotEmpty() && keep.last() != ' ') keep.append(' ') } else keep.append(c) }
        val text = keep.toString().replace(Regex("\\s+"), " ").replace(Regex(" ?, ?(?=,|$)"), "").trim(' ', ',', ';', ':', '.', '!')
        val f = Folded(text)
        var from = 0
        var to = f.text.length
        edges.findAll(f.text).forEach { m -> if (m.range.first == 0) from = m.range.last + 1 else to = m.range.first }
        return if (from >= to) "" else f.words(from until to).trim(' ', ',', ';', ':')
    }

    val HHMM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    // ------------------------------------------------------------------ la prochaine fois

    /** Les heures d'un réflexe, dans l'ordre. */
    fun hours(param: String): List<LocalTime> = param.split(' ').mapNotNull { try { LocalTime.parse(it) } catch (_: Exception) { null } }.sorted()

    /** Ce jour-là en fait partie. [date] l'emporte sur [days]. */
    fun on(day: LocalDate, days: Set<Int>, date: String): Boolean = when (date.length) {
        0 -> days.isEmpty() || day.dayOfWeek.value in days
        // Le 31 de chaque mois : le dernier jour, quand le mois est plus court
        2 -> (date.toIntOrNull() ?: 0).coerceAtMost(day.lengthOfMonth()) == day.dayOfMonth
        // Le 29 février : le 28, les autres années
        5 -> date == "%02d-%02d".format(day.monthValue, day.dayOfMonth) || date == "02-29" && !day.isLeapYear && day.monthValue == 2 && day.dayOfMonth == 28
        else -> date == day.toString()
    }

    /** [r] marche à ce moment-là : son jour, et entre ses deux heures, qui peuvent passer minuit (« de 22 h à 7 h »). */
    fun within(r: Automations.Rule, at: LocalDateTime): Boolean {
        if (r.days.isNotEmpty() && at.dayOfWeek.value !in r.days) return false
        val (from, to) = listOf(r.from, r.to).map { hours(it).singleOrNull() ?: return true }
        return at.toLocalTime().let { if (from <= to) it in from..to else it >= from || it <= to }
    }

    /** La prochaine fois, après [now]. Null : c'est passé, et cela n'arrivera plus. */
    fun next(r: Automations.Rule, now: LocalDateTime): LocalDateTime? {
        val hours = hours(r.param).ifEmpty { return null }
        return (0L..366L).asSequence().map { now.toLocalDate().plusDays(it) }.filter { on(it, r.days, r.date) }.flatMap { d -> hours.asSequence().map { d.atTime(it) } }.firstOrNull { it > now }
    }

    // ------------------------------------------------------------------ le dire

    /** « Tous les jours à 8 h et 20 h », « Du lundi au vendredi, toutes les 2 heures, de 9 h à 19 h ». */
    fun text(r: Automations.Rule): String {
        val h = hours(r.param)
        val all = h.map { Automations.clock(HHMM.format(it)) }
        val step = h.zipWithNext { a, b -> (b.toSecondOfDay() - a.toSecondOfDay()) / 60 }.distinct().singleOrNull()?.takeIf { h.size > 3 }
        return daysText(r.days, r.date) + when {
            all.isEmpty() -> ""
            step == null -> " " + tr("à {0}", and(all))
            step == 60 -> ", " + tr("toutes les heures, de {0} à {1}", all.first(), all.last())
            step % 60 == 0 -> ", " + tr("toutes les {0} heures, de {1} à {2}", step / 60, all.first(), all.last())
            else -> ", " + tr("toutes les {0} minutes, de {1} à {2}", step, all.first(), all.last())
        }
    }

    /** L'heure qui vient de sonner. */
    fun last(param: String, now: LocalTime = LocalTime.now()): LocalTime = hours(param).ifEmpty { listOf(now) }.let { h -> h.lastOrNull { it <= now } ?: h.last() }

    /** « Tous les jours », « Le lundi et le jeudi », « Le 5 de chaque mois », « Une seule fois, vendredi 8 janvier ». */
    fun daysText(days: Set<Int>, date: String): String = when {
        date.length == 2 -> if (Lang.french) "Le ${nth(date.toInt())} de chaque mois" else "On the ${ordinal(date.toInt())} of every month"
        date.length == 5 -> MonthDay.parse("--$date").atYear(2028).let { if (Lang.french) "Chaque année, le ${nth(it.dayOfMonth)} ${it.month.getDisplayName(TextStyle.FULL, Lang.locale)}" else "Every year on ${dayMonth(it)}" }
        date.isNotEmpty() -> LocalDate.parse(date).let { d -> tr("Une seule fois, {0}", if (Lang.french) "${name(d.dayOfWeek.value)} ${nth(d.dayOfMonth)} ${d.month.getDisplayName(TextStyle.FULL, Lang.locale)}" else "${name(d.dayOfWeek.value)}, ${dayMonth(d)}") }
        days.isEmpty() || days == EVERY_DAY -> tr("Tous les jours")
        days == WEEK -> tr("Du lundi au vendredi")
        days.size == 1 -> name(days.first()).let { if (Lang.french) "Tous les ${it}s" else "Every $it" }
        else -> days.sorted().map { name(it) }.let { if (Lang.french) Lang.cap(and(it.map { d -> "le $d" })) else "Every " + and(it) }
    }

    /** « Seulement le samedi et le dimanche » : les jours où un réflexe marche. */
    fun onlyText(days: Set<Int>): String = days.sorted().map { name(it) }.let { all ->
        when {
            days == WEEK -> tr("seulement du lundi au vendredi")
            Lang.french -> "seulement " + and(all.map { "le $it" })
            else -> "only on " + and(all.map { it + "s" })
        }
    }

    fun name(day: Int): String = DayOfWeek.of(day).getDisplayName(TextStyle.FULL, Lang.locale)
    private fun nth(d: Int) = if (d == 1) "1er" else "$d"
    private fun ordinal(d: Int) = "$d" + if (d in 11..13) "th" else when (d % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
    private fun dayMonth(d: LocalDate) = DateTimeFormatter.ofPattern(if (Lang.locale.country == "US") "MMMM d" else "d MMMM", Lang.locale).format(d)

    /** « a, b et c ». */
    fun and(list: List<String>): String = if (list.size < 2) list.joinToString("") else tr("{0} et {1}", list.dropLast(1).joinToString(", "), list.last())
}
