package com.pasapasdev.guidage

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.MonthDay
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit

/**
 * Quand, dans un réflexe à heure fixe : « tous les lundis à 8 h et à 20 h », « every 2 hours from 9 am to 7 pm », « le 12 mars à 10 h ». Ce qui
 * dit le moment se retire de la phrase, où qu'il soit ; le reste dit quoi faire. Aucune IA : un rappel de médicament n'en voit jamais.
 *
 * Les heures sont écrites « 08:00 20:00 ». Une date : « 2027-03-12 » (une seule fois), « 03-12 » (chaque année), « 05 » (chaque mois) ou
 * « 2027-03-12+2 » (un jour sur deux, à partir de celui-là).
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

    /** Un moment de la journée. [usual] : son heure, quand la phrase ne la dit pas. [late] : « 8 h » y veut dire 20 h. */
    private enum class Part(val usual: String, val late: IntRange = IntRange.EMPTY) {
        MORNING("08:00"), BRUNCH("09:00"), NOON("12:00"), LUNCHED("13:00", 1..5), AFTERNOON("15:00", 1..7), TEA("16:00", 1..7), DINNER("19:00", 4..11), EVENING("20:00", 4..11), BED("22:00", 4..11), NONE("")
    }
    private class Days(val days: Set<Int> = emptySet(), val date: String = "", val part: Part = Part.NONE)
    /** « Un jour sur deux », « un lundi sur deux » : tous les [step] jours. [day] : 0 si la phrase ne le dit pas. */
    private class Spaced(val range: IntRange, val step: Int, val day: Int = 0, val part: Part = Part.NONE)
    private enum class Again { WEEK, MONTH, YEAR }

    /** Les mots d'une langue. Chaque expression se cherche dans la phrase sans accents ([Folded]). */
    private abstract class Words(dayNames: String, monthNames: String, private val said: Map<String, Int>, private val nths: Map<String, Int>) {
        private val names = dayNames.split(' ')
        private val months = monthNames.split(' ').map { it.split('/') }
        protected val day = "(?:${names.joinToString("|")})s?"
        protected val month = "(?:${months.flatten().joinToString("|")})"
        /** Les plus longs d'abord : « vingt deux » n'est pas « vingt ». */
        private fun any(words: Collection<String>) = words.sortedByDescending { it.length }.joinToString("|")
        protected val number = "(?:\\d{1,3}|${any(said.keys)})"
        /** Le numéro d'un jour dans le mois. */
        protected val nth = "(?:\\d{1,2}(?:st|nd|rd|th|ers?)?|${any(nths.keys)})"
        /** Une seule heure. */
        abstract val hour: String
        /** Ce que [hour] a trouvé : l'heure, les minutes, « et demie », midi ou minuit, et le moment de la journée. */
        abstract fun pieces(g: List<String>): List<String>
        abstract val hours: Regex
        abstract val window: Regex
        /** « Toutes les deux heures » : 1 combien, 2 de quoi. */
        abstract val every: Regex
        abstract fun step(m: MatchResult): Int
        /** « Dans 20 minutes » : la date et l'heure, ou la date seule s'il s'agit de jours. */
        abstract val later: Regex
        abstract fun after(m: MatchResult, now: LocalDateTime): Pair<LocalDate, LocalTime?>?
        /** « Matin et soir », « trois fois par jour », « après le déjeuner ». */
        abstract fun parts(t: String): Pair<IntRange, List<Part>>?
        /** La phrase attend que quelque chose arrive : ce n'est pas une heure. */
        abstract val event: Regex
        abstract fun days(t: String, today: LocalDate): Pair<IntRange, Days>?
        /** « Chaque semaine », « tous les mois », sans dire le jour. */
        abstract val again: Regex
        abstract fun unit(m: MatchResult): Again
        abstract fun spaced(t: String): Spaced?
        /** Ce que Guidâge ne sait pas répéter : « le premier lundi du mois ». Mieux vaut ne rien comprendre que la moitié. */
        abstract val never: Regex
        /** La même chose, pour ce qui reste une fois le moment lu : « sauf », « jusqu'à mardi », « deux fois par semaine ». */
        abstract val odd: Regex
        abstract val edges: Regex
        /** Cela revient chaque année, même si la phrase ne le dit pas. */
        abstract val yearly: Regex

        fun dayOf(w: String) = names.indexOfFirst { w.trimEnd('s') == it.trimEnd('s') } + 1
        fun daysIn(t: String): List<Int> = Regex("\\b$day\\b").findAll(t).map { dayOf(it.value) }.toList()
        fun monthOf(w: String) = months.indexOfFirst { w in it } + 1
        fun numberOf(w: String): Int? = w.toIntOrNull() ?: said[w]
        fun nthOf(w: String): Int? = nths[w] ?: w.takeWhile { it.isDigit() }.toIntOrNull()
        fun span(from: Int, to: Int): Set<Int> = generateSequence(from) { if (it == to) null else it % 7 + 1 }.toSet()
        fun part(w: String): Part = when {
            Regex("matin|morning").containsMatchIn(w) -> Part.MORNING
            Regex("apres midi|afternoon").containsMatchIn(w) -> Part.AFTERNOON
            Regex("midi|noon|midday").containsMatchIn(w) -> Part.NOON
            Regex("soir|nuit|evening|night").containsMatchIn(w) -> Part.EVENING
            else -> Part.NONE
        }

        /** « Trois fois par jour ». */
        protected fun times(n: Int?): List<Part>? = when (n) {
            1 -> emptyList()
            2 -> listOf(Part.MORNING, Part.EVENING)
            3 -> listOf(Part.MORNING, Part.NOON, Part.EVENING)
            4 -> listOf(Part.MORNING, Part.NOON, Part.TEA, Part.EVENING)
            else -> null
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
                pm && n < 12 || n in p.late -> n + 12
                else -> n
            }
            return if (at in 0..23 && minutes in 0..59) LocalTime.of(at, minutes) else null
        }

        /** Une date sans année : la prochaine fois qu'elle arrive. */
        fun date(day: Int?, month: Int, year: Int?, yearly: Boolean, today: LocalDate): String? = try {
            val md = MonthDay.of(month, day!!)
            if (yearly) "%02d-%02d".format(month, day) else (year?.let { LocalDate.of(it, month, day) } ?: md.atYear(today.year).let { if (it < today) md.atYear(today.year + 1) else it }).toString()
        } catch (_: Exception) { null }

        /** Un délai, à partir de maintenant : à la minute près, ou au jour près. */
        protected fun from(now: LocalDateTime, n: Int, unit: Char): Pair<LocalDate, LocalTime?>? = when (unit) {
            'm' -> (if (now.second == 0 && now.nano == 0) now else now.withSecond(0).withNano(0).plusMinutes(1)).plusMinutes(n.toLong()).let { it.toLocalDate() to it.toLocalTime() }.takeIf { n in 1..24 * 60 }
            'j' -> now.toLocalDate().plusDays(n.toLong()) to null
            else -> now.toLocalDate().plusMonths(n.toLong()) to null
        }.takeIf { n > 0 }
    }

    private object French : Words(
        "lundi mardi mercredi jeudi vendredi samedi dimanche",
        "janvier fevrier mars avril mai juin juillet aout septembre octobre novembre decembre",
        (1..59).associateBy { frenchNumber(it) } + ("une" to 1), (2..31).associateBy { frenchNumber(it) } + mapOf("premier" to 1, "premiers" to 1, "dernier jour" to 31)
    ) {
        override val hour = "(?:(\\d{1,2})(?:(?: ?(?:heures?|h) ?|:)([0-5]\\d)(?! ?(?:heures?|h)\\b)| ?(?:heures?|h)(?: et (demie?|quart))?)|(midi|minuit))( du (?:matin|soir)| de l apres midi)?"
        override fun pieces(g: List<String>) = g.drop(1)
        /** « Tous les jours 8 h » : juste après le jour, le petit mot peut manquer. */
        override val hours = Regex("\\b(?:a|vers|des|pour) $hour(?:(?: et|) (?:a |vers )?$hour)*(?![\\p{L}\\d])|(?<=$GONE |^)$hour(?:(?: et|) (?:a |vers )?$hour)*(?![\\p{L}\\d])")
        override val window = Regex("\\b(?:entre|de|des) $hour (?:et|a|jusqu a) $hour(?![\\p{L}\\d])")
        override val every = Regex("\\b(?:toutes les|tous les|chaque) (?:($number) )?(demi heures?|quarts? d heure|heures?|minutes?)\\b")
        override val later = Regex("\\b(?:dans|d ici) ($number) ?(quarts? d heure|demi heures?|minutes?|min|mn|heures?|h|jours?|semaines?|mois)(?![\\p{L}])(?: et (demie?|quart)\\b| ?([0-5]\\d)(?: ?(?:minutes?|min|mn))?\\b)?")
        override val event = Regex("^(?:guidage )?(?:quand|lorsque|lorsqu|des que|des qu|si|s il|chaque fois|a chaque fois|au moment ou|apres que)\\b")
        override val edges = Regex("^(?:(?:alors|puis|et|il faut|je veux que tu|peux tu|tu) )+|(?: (?:alors|puis|et))+$")
        override val yearly = Regex("\\banniversaire|\\bfete d")
        private const val PART = "(?: (matin|midi|soir|apres midi|nuit)s?)?"
        private const val OF_DAY = "(?:matin|midi|soir|apres midi|nuit)s?"
        private val MANY = "$day(?:(?: et| ou|)(?: tous les| chaque| les?|) $day)*"
        private val RANGE = Regex("\\b(?:du|de) ($day) (?:au|a|jusqu au) ($day)\\b$PART")
        private val WEEKLY = Regex("\\b(?:tous les|chaque|les?) $MANY\\b$PART")
        private val SEVERAL = Regex("\\b$day(?: et|)(?: $day(?: et|))* $day\\b$PART")
        private val ONE = Regex("\\b(?:ce )?($day)(?: prochain| qui vient)?\\b$PART")
        private val WORKING = Regex("\\b(?:en semaine|(?:tous )?les jours (?:de|en) semaine|(?:tous )?les jours ouvres|(?:tous )?les jours ouvrables)\\b$PART")
        private val ENDS = Regex("\\b(?:tous les|chaque|les?) week ?ends?\\b$PART")
        private val THIS_END = Regex("\\bce week ?end\\b$PART")
        private val MONTHLY = Regex("\\b(?:tous )?les? ($nth) (?:de chaque mois|du mois|chaque mois|tous les mois)\\b|\\b(?:tous les mois|chaque mois) le ($nth)(?: du mois)?\\b")
        private val DATE = Regex("\\b(tous les ans |chaque annee )?(le|tous les)(?: $day)? ($nth) ($month)(?: (20\\d\\d))?( tous les ans| chaque annee| de chaque annee)?\\b")
        private val SOON = Regex("\\b(apres demain|demain|aujourd hui|ce|cet|cette)(?: (matin|midi|soir|apres midi|nuit))?\\b")
        private val SOMEDAY = Regex("\\b(?:la semaine prochaine|le mois prochain|l annee prochaine|plus tard|un de ces jours)\\b")
        private val DAILY = Regex("\\b(?:tous les (?:jours|matins|midis|soirs|apres midis?)|toutes les nuits|chaque (?:jour|matin|midi|soir|apres midi|nuit)|le (?:matin|midi|soir)|l apres midi|la nuit|quotidiennement|une fois par jour)\\b")
        private val EXCEPT = Regex("\\b(?:tous les|chaque) (?:jour|matin|midi|soir)s? (?:sauf|excepte|hormis|a part) (?:(?:les? )?week ?ends?|(?:les? )?$MANY)\\b")
        private val SEVERAL_PARTS = Regex("\\b(?:(?:tous les|toutes les|chaque|les?|la|l|a) )?$OF_DAY(?:(?: et| puis|)(?: (?:tous les|toutes les|chaque|les?|la|l|a))? $OF_DAY)+\\b")
        private val PER_DAY = Regex("\\b($number) fois (?:par|chaque) jour\\b")
        private val MEAL = Regex("\\b(avant|apres|pendant|au|aux|avec|a) ((?:(?:chaque|tous les|les?|la|l|mon|mes|de|d|du) )*)(petits? dejeuners?|repas(?: (?:de|du) (?:midi|soir))?|dejeuners?|diners?|soupers?|coucher|me coucher|dormir|aller (?:au lit|me coucher|dormir)|me lever|reveil|lever)\\b")
        override val again = Regex("\\b(?:toutes les (semaine)s|tous les (mois|an)s?|chaque (semaine|mois|annee)|une fois par (semaine|mois|an))\\b")
        override fun unit(m: MatchResult) = m.groupValues.drop(1).first { it.isNotEmpty() }.let { if (it == "semaine") Again.WEEK else if (it == "mois") Again.MONTH else Again.YEAR }
        private val SPACED = Regex("\\b(?:un jour sur ($number)|une semaine sur ($number)|un ($day) sur ($number)|(?:tous|toutes) les ($number) (jours|semaines))\\b$PART")
        override fun spaced(t: String) = SPACED.find(t)?.let { m ->
            val g = m.groupValues
            val n = numberOf(g[1].ifEmpty { g[2] }.ifEmpty { g[4] }.ifEmpty { g[5] }) ?: return null
            // « Tous les quinze jours » : une semaine sur deux
            Spaced(m.range, if (g[1].isNotEmpty()) n else if (g[6] == "jours") when (n) { 15 -> 14; 8 -> 7; else -> n } else n * 7, if (g[3].isEmpty()) 0 else dayOf(g[3]), part(g[7]))
        }
        override val never = Regex("\\b(?:(?:mois|an) sur $number|tous les $number (?:mois|ans)|(?:premier|deuxieme|second|troisieme|quatrieme|dernier|1er|[2-5]e(?:me)?)s? $day|jours? feries?)\\b")
        override val odd = Regex(
            "\\b(?:(?:jour|semaine) sur $number|(?:tous|toutes) les $number (?:jours|semaines)|$number fois (?:par|dans)|sauf|excepte|hormis|" +
                "a partir d(?:e|u|emain)|jusqu (?:a|au) (?:$day|$nth $month|demain)|(?:dans|d ici) (?:$number|quelques) (?:minutes?|heures?|jours?|semaines?|mois|ans?))\\b"
        )

        override fun days(t: String, today: LocalDate): Pair<IntRange, Days>? {
            DATE.find(t)?.let { m ->
                val g = m.groupValues
                return date(nthOf(g[3]), monthOf(g[4]), g[5].toIntOrNull(), g[1].isNotEmpty() || g[6].isNotEmpty() || g[2] == "tous les" || g[5].isEmpty() && yearly.containsMatchIn(t), today)?.let { m.range to Days(date = it) }
            }
            MONTHLY.find(t)?.let { m -> return nthOf(m.groupValues[1].ifEmpty { m.groupValues[2] })?.takeIf { it in 1..31 }?.let { m.range to Days(date = "%02d".format(it)) } }
            EXCEPT.find(t)?.let { m -> return m.range to Days(EVERY_DAY - (if ("week" in m.value) WEEKEND else daysIn(m.value).toSet()), part = part(m.value.split(' ').take(3).joinToString(" "))) }
            RANGE.find(t)?.let { m -> return m.range to Days(span(dayOf(m.groupValues[1]), dayOf(m.groupValues[2])), part = part(m.groupValues[3])) }
            WORKING.find(t)?.let { m -> return m.range to Days(WEEK, part = part(m.groupValues[1])) }
            ENDS.find(t)?.let { m -> return m.range to Days(WEEKEND, part = part(m.groupValues[1])) }
            THIS_END.find(t)?.let { m -> return m.range to Days(date = if (today.dayOfWeek.value == 7) today.toString() else next(6, today), part = part(m.groupValues[1])) }
            (WEEKLY.find(t) ?: SEVERAL.find(t))?.let { m -> return m.range to Days(daysIn(m.value).toSet(), part = part(m.groupValues[1])) }
            DAILY.find(t)?.let { m -> return m.range to Days(EVERY_DAY, part = part(m.value)) }
            SOON.find(t)?.takeIf { it.groupValues[1] in NAMED || it.groupValues[2].isNotEmpty() }?.let { m ->
                val later = when (m.groupValues[1]) { "demain" -> 1L; "apres demain" -> 2L; else -> 0L }
                return m.range to Days(date = today.plusDays(later).toString(), part = part(m.groupValues[2]))
            }
            SOMEDAY.find(t)?.let { m -> return m.range to Days(date = SOME_DAY) }
            return ONE.find(t)?.let { m -> m.range to Days(date = next(dayOf(m.groupValues[1]), today), part = part(m.groupValues[2])) }
        }

        private val NAMED = setOf("demain", "apres demain", "aujourd hui")

        override fun parts(t: String): Pair<IntRange, List<Part>>? {
            SEVERAL_PARTS.find(t)?.let { m -> return m.range to Regex(OF_DAY).findAll(m.value).map { part(it.value) }.toList().distinct() }
            PER_DAY.find(t)?.let { m -> return times(numberOf(m.groupValues[1]))?.ifEmpty { null }?.let { m.range to it } }
            val m = MEAL.find(t) ?: return null
            val (near, which, what) = m.destructured
            val after = near == "apres"
            val morning = if (after) Part.BRUNCH else Part.MORNING
            val noon = if (after) Part.LUNCHED else Part.NOON
            val evening = if (after) Part.EVENING else Part.DINNER
            val at = when {
                "petit" in what || what in setOf("reveil", "lever", "me lever") -> listOf(if ("petit" in what) morning else Part.MORNING)
                "midi" in what || "dejeuner" in what -> listOf(noon)
                "soir" in what || "diner" in what || "souper" in what -> listOf(evening)
                what == "repas" -> if (near == "aux" || Regex("chaque|les|mes").containsMatchIn(which)) listOf(morning, noon, evening) else return null
                near == "a" -> return null
                else -> listOf(Part.BED)
            }
            return m.range to at
        }

        override fun step(m: MatchResult): Int = when {
            m.groupValues[2].startsWith("demi") -> 30
            m.groupValues[2].startsWith("quart") -> 15
            else -> (if (m.groupValues[1].isEmpty()) 1 else numberOf(m.groupValues[1]) ?: 0) * if (m.groupValues[2].startsWith("heure")) 60 else 1
        }

        override fun after(m: MatchResult, now: LocalDateTime): Pair<LocalDate, LocalTime?>? {
            val n = numberOf(m.groupValues[1]) ?: return null
            val more = m.groupValues[4].toIntOrNull() ?: when { m.groupValues[3].startsWith("demi") -> 30; m.groupValues[3] == "quart" -> 15; else -> 0 }
            val what = m.groupValues[2]
            return when {
                what.startsWith("quart") -> from(now, n * 15, 'm')
                what.startsWith("demi") -> from(now, n * 30, 'm')
                what.startsWith("h") -> from(now, n * 60 + more, 'm')
                more != 0 -> null
                what == "mois" -> from(now, n, 'M')
                what.startsWith("m") -> from(now, n, 'm')
                else -> from(now, if (what.startsWith("semaine")) n * 7 else n, 'j')
            }
        }
    }

    private object English : Words(
        "monday tuesday wednesday thursday friday saturday sunday",
        "january/jan february/feb march/mar april/apr may june/jun july/jul august/aug september/sept/sep october/oct november/nov december/dec",
        (1..59).associateBy { englishNumber(it) } + mapOf("a" to 1, "an" to 1), (1..31).associateBy { ordinalWord(it) } + ("last day" to 31)
    ) {
        override val hour = "(?:(?:(half|(?:a )?quarter) past )?(\\d{1,2})(?:h|(?:h|[: ])([0-5]\\d)(?! ?(?:am|pm|o clock)? ?\\d))?(?: o clock)?|(noon|midday|midnight))( ?(?:am|pm|a m|p m)\\b| in the (?:morning|evening|afternoon)| at night)?"
        override fun pieces(g: List<String>) = listOf(g[2], g[3], g[1], g[4], g[5])
        override val hours = Regex("\\b(?:at|around|about|by) $hour(?:(?: (?:and|or)(?: at)?| at) $hour)*(?![\\p{L}\\d]| \\d)|(?<=$GONE |^)(?=\\d{1,2}(?:[: ][0-5]\\d)? ?(?:am|pm|a m|p m|o clock)\\b)$hour(?:(?: (?:and|or)(?: at)?| at) $hour)*(?![\\p{L}\\d]| \\d)")
        override val window = Regex("\\b(?:between|from) $hour (?:and|to|until|till) $hour(?![\\p{L}\\d])")
        override val every = Regex("\\b(?:(?:every|each) (?:($number|other) )?(half(?: an)? hour|hours?|minutes?)|()(hourly))\\b")
        override val later = Regex("\\b(?:in|within) (half an?|a quarter of an|$number) ?(minutes?|mins?|hours?|hrs?|hr|h|days?|weeks?|months?)\\b(?:( and a half)\\b| (?:and )?($number) minutes?\\b)?")
        override val event = Regex("\\b(?:when|whenever|if|once|as soon as|every time|each time)\\b(?! (?:a|per|every|each) )")
        override val edges = Regex("^(?:(?:then|and|please|to|i want you to|can you|could you) )+|(?: (?:then|and|please))+$")
        override val yearly = Regex("\\bbirthdays?\\b|\\banniversary\\b")
        private const val PART = "(?: (morning|noon|afternoon|evening|night)s?)?"
        private const val OF_DAY = "(?:morning|noon|midday|afternoon|evening|night)s?"
        private val MANY = "$day(?:(?: and| or|)(?: on| every| each|) $day)*"
        private val RANGE = Regex("\\b(?:from |every )?($day) (?:to|through|until|till) ($day)\\b$PART")
        private val WEEKLY = Regex("\\b(?:(?:every|each) $day|on $day(?=(?: and| or|)(?: on| every| each|) $day)|(?:on )?(?:${"monday tuesday wednesday thursday friday saturday sunday".split(' ').joinToString("|") { it + "s" }}))(?:(?: and| or|)(?: on| every| each|) $day)*\\b$PART")
        private val ONE = Regex("\\b(?:on |this |next )?($day)\\b$PART")
        private val WORKING = Regex("\\b(?:(?:on |every |each )(?:weekday|week day|working day|business day)s?|weekdays|during the week)\\b$PART")
        private val ENDS = Regex("\\b(?:on|at|every|each|during)(?: the)? week ?ends?\\b$PART")
        private val THIS_END = Regex("\\bthis week ?end\\b$PART")
        private val MONTHLY = Regex("\\b(?:on )?the ($nth) (?:day )?(?:of (?:every|each|the) month|every month|each month)\\b|\\b(?:every month|each month|monthly) on the ($nth)\\b")
        private val DATE = Regex("\\b(every year |each year )?(?:on |every )?(?:the )?(?:($nth) (?:of )?($month)|($month) (?:the )?($nth))\\b(?: (20\\d\\d))?( every year| each year)?")
        private val SOON = Regex("\\b(the day after tomorrow|tomorrow|today|tonight|this)(?: (morning|noon|afternoon|evening|night))?\\b")
        private val SOMEDAY = Regex("\\b(?:next week|next month|next year|later|one of these days)\\b")
        private val DAILY = Regex("\\b(?:(?:every|each) (?:single )?(?:day|morning|noon|afternoon|evening|night)|in the (?:morning|evening|afternoon)s?|at night|everyday|daily|nightly|once (?:a|per|every|each) day)\\b")
        private val EXCEPT = Regex("\\b(?:(?:every|each) (day|morning|noon|afternoon|evening|night)|everyday|daily) (?:except|but not|but|apart from|excluding)(?: on| for)? (?:(?:the )?week ?ends?|$MANY)\\b")
        private val SEVERAL_PARTS = Regex("\\b(?:(?:(?:every|each|in the|at|the) )?$OF_DAY)(?:(?: and| then|)(?: (?:every|each|in the|at|the))? $OF_DAY)+\\b")
        private val PER_DAY = Regex("\\b(twice|$number times) (?:a|per|each|every) day\\b")
        private val MEAL = Regex("\\b(?:(before|after|at|with|during) ((?:(?:every|each|my|the|all) )*)(breakfasts?|lunch(?:es)?|dinners?|suppers?|meals?)|()()(at bedtime|before (?:i go to |going to )?bed|before (?:i )?sleep(?:ing)?))\\b")
        override val again = Regex("\\b(?:(?:every|each) (week|month|year)|(week|month|year)ly|once (?:a|per|every|each) (week|month|year))\\b")
        override fun unit(m: MatchResult) = m.groupValues.drop(1).first { it.isNotEmpty() }.let { if (it == "week") Again.WEEK else if (it == "month") Again.MONTH else Again.YEAR }
        private val SPACED = Regex("\\b(?:(?:every|each) (other|second|third|fourth|$number) (days?|weeks?|mornings?|afternoons?|evenings?|nights?|$day)|fortnightly|every fortnight)\\b$PART")
        override fun spaced(t: String) = SPACED.find(t)?.let { m ->
            val (many, unit, later) = m.destructured
            if (many.isEmpty()) return Spaced(m.range, 14)
            val n = when (many) { "other", "second" -> 2; "third" -> 3; "fourth" -> 4; else -> numberOf(many) ?: return null }
            val day = dayOf(unit)
            Spaced(m.range, if (day > 0 || unit.startsWith("week")) n * 7 else n, day, part(unit).takeIf { it != Part.NONE } ?: part(later))
        }
        override val never = Regex("\\b(?:(?:every|each) (?:other|second|third|fourth|$number) (?:months?|years?)|(?<!every )(?<!each )(?:first|second|third|fourth|fifth|last|[1-5](?:st|nd|rd|th)) $day|$day of (?:the|each|every) month|holidays|bi ?weekly)\\b")
        override val odd = Regex(
            "\\b(?:(?:every|each) (?:other|second|third|fourth|$number) (?:$day|days?|weeks?|mornings?|evenings?|nights?)|(?:twice|$number times) (?:a|per|each|every)|except|but not|excluding|" +
                "(?:starting|until|till) (?:on |from |the )?(?:$day|$nth|$month|tomorrow)|in (?:$number|a few|a couple of) (?:minutes?|hours?|days?|weeks?|months?|years?))\\b"
        )

        override fun days(t: String, today: LocalDate): Pair<IntRange, Days>? {
            DATE.find(t)?.let { m ->
                val g = m.groupValues
                val every = g[1].isNotEmpty() || g[7].isNotEmpty() || m.value.startsWith("every ") || g[6].isEmpty() && yearly.containsMatchIn(t)
                return date(nthOf(g[2].ifEmpty { g[5] }), monthOf(g[3].ifEmpty { g[4] }), g[6].toIntOrNull(), every, today)?.let { m.range to Days(date = it) }
            }
            MONTHLY.find(t)?.let { m -> return nthOf(m.groupValues[1].ifEmpty { m.groupValues[2] })?.takeIf { it in 1..31 }?.let { m.range to Days(date = "%02d".format(it)) } }
            EXCEPT.find(t)?.let { m -> return m.range to Days(EVERY_DAY - (if ("week" in m.value) WEEKEND else daysIn(m.value).toSet()), part = part(m.groupValues[1])) }
            RANGE.find(t)?.let { m -> return m.range to Days(span(dayOf(m.groupValues[1]), dayOf(m.groupValues[2])), part = part(m.groupValues[3])) }
            WORKING.find(t)?.let { m -> return m.range to Days(WEEK, part = part(m.groupValues[1])) }
            ENDS.find(t)?.let { m -> return m.range to Days(WEEKEND, part = part(m.groupValues[1])) }
            THIS_END.find(t)?.let { m -> return m.range to Days(date = if (today.dayOfWeek.value == 7) today.toString() else next(6, today), part = part(m.groupValues[1])) }
            WEEKLY.find(t)?.let { m -> return m.range to Days(daysIn(m.value).toSet(), part = part(m.groupValues[1])) }
            SOON.find(t)?.takeIf { it.groupValues[1] != "this" || it.groupValues[2].isNotEmpty() }?.let { m ->
                val later = when (m.groupValues[1]) { "tomorrow" -> 1L; "the day after tomorrow" -> 2L; else -> 0L }
                return m.range to Days(date = today.plusDays(later).toString(), part = part(m.value))
            }
            DAILY.find(t)?.let { m -> return m.range to Days(EVERY_DAY, part = part(m.value)) }
            SOMEDAY.find(t)?.let { m -> return m.range to Days(date = SOME_DAY) }
            return ONE.find(t)?.let { m -> m.range to Days(date = next(dayOf(m.groupValues[1]), today), part = part(m.groupValues[2])) }
        }

        override fun parts(t: String): Pair<IntRange, List<Part>>? {
            SEVERAL_PARTS.find(t)?.let { m -> return m.range to Regex(OF_DAY).findAll(m.value).map { part(it.value) }.toList().distinct() }
            PER_DAY.find(t)?.let { m -> return times(if (m.groupValues[1] == "twice") 2 else numberOf(m.groupValues[1].substringBeforeLast(' ')))?.ifEmpty { null }?.let { m.range to it } }
            val m = MEAL.find(t) ?: return null
            if (m.groupValues[6].isNotEmpty()) return m.range to listOf(Part.BED)
            val (near, which, what) = m.destructured
            val after = near == "after"
            val morning = if (after) Part.BRUNCH else Part.MORNING
            val noon = if (after) Part.LUNCHED else Part.NOON
            val evening = if (after) Part.EVENING else Part.DINNER
            return m.range to when {
                what.startsWith("breakfast") -> listOf(morning)
                what.startsWith("lunch") -> listOf(noon)
                what.startsWith("meal") -> if (what == "meals" || Regex("every|each|all").containsMatchIn(which)) listOf(morning, noon, evening) else return null
                else -> listOf(evening)
            }
        }

        override fun step(m: MatchResult): Int {
            val unit = m.groupValues[2].ifEmpty { m.groupValues[4] }
            return when {
                unit.startsWith("half") -> 30
                unit == "hourly" -> 60
                else -> (when (val n = m.groupValues[1]) { "" -> 1; "other" -> 2; else -> numberOf(n) ?: 0 }) * if (unit.startsWith("hour")) 60 else 1
            }
        }

        override fun after(m: MatchResult, now: LocalDateTime): Pair<LocalDate, LocalTime?>? {
            val (many, unit, half, extra) = m.destructured
            val hour = unit.startsWith("h")
            val more = if (half.isNotEmpty()) 30 else if (extra.isNotEmpty()) numberOf(extra) ?: return null else 0
            val n = when { many.startsWith("half") -> 30; many.startsWith("a quarter") -> 15; else -> (numberOf(many) ?: return null) * if (hour) 60 else 1 }
            return when {
                hour -> from(now, n + more, 'm')
                more != 0 || many.startsWith("half") || many.startsWith("a quarter") -> null
                unit.startsWith("min") -> from(now, n, 'm')
                unit.startsWith("month") -> from(now, n, 'M')
                else -> from(now, if (unit.startsWith("week")) n * 7 else n, 'j')
            }
        }
    }

    /** 1 à 59, en lettres et sans trait d'union. */
    private fun frenchNumber(n: Int): String {
        val small = "un deux trois quatre cinq six sept huit neuf dix onze douze treize quatorze quinze seize".split(' ')
        val tens = listOf("vingt", "trente", "quarante", "cinquante")
        return if (n <= 16) small[n - 1] else if (n < 20) "dix ${small[n - 11]}" else tens[n / 10 - 2] + when (n % 10) { 0 -> ""; 1 -> " et un"; else -> " ${small[n % 10 - 1]}" }
    }
    private val SMALL = "one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen".split(' ')
    private val TENS = listOf("twenty", "thirty", "forty", "fifty")
    private fun englishNumber(n: Int): String = if (n < 20) SMALL[n - 1] else TENS[n / 10 - 2] + if (n % 10 == 0) "" else " ${SMALL[n % 10 - 1]}"
    /** « Twenty first ». */
    private fun ordinalWord(n: Int): String = when {
        n >= 20 -> if (n % 10 == 0) TENS[n / 10 - 2].dropLast(1) + "ieth" else TENS[n / 10 - 2] + " " + ordinalWord(n % 10)
        else -> mapOf(1 to "first", 2 to "second", 3 to "third", 5 to "fifth", 8 to "eighth", 9 to "ninth", 12 to "twelfth")[n] ?: (SMALL[n - 1] + "th")
    }

    /** Le prochain jour de ce nom. Aujourd'hui compte : l'heure dira s'il est trop tard ([next]). */
    private fun next(day: Int, today: LocalDate): String = (0L..6L).map { today.plusDays(it) }.first { it.dayOfWeek.value == day }.toString()

    /** La place d'un morceau de phrase déjà lu. */
    private const val GONE = '\u0001'

    private val words get() = if (Lang.french) French else English

    /** La phrase dit un moment, que [read] n'a pas compris : « le premier lundi du mois ». */
    fun odd(phrase: String): Boolean = Folded(phrase).text.let { t -> words.run { never.containsMatchIn(t) || odd.containsMatchIn(t) || hours.containsMatchIn(t) || days(t, LocalDate.now()) != null } }

    /** Ce texte parle encore de jours ou de moments. */
    fun vague(text: String): Boolean = VAGUE.containsMatchIn(Folded(text).text)
    private val VAGUE = Regex("\\b(?:semaines?|mois|chaque|tous les|toutes les|matins?|soirs?|sauf|sur deux|quand|lorsque|weeks?|months?|every|each|mornings?|evenings?|nights?|except|daily|weekly|when|whenever)\\b")

    /** Null : la phrase ne dit pas de moment, ou le dit d'une façon que Guidâge ne comprend pas. */
    fun read(phrase: String, now: LocalDateTime = LocalDateTime.now()): Found? {
        val w = words
        // « à 8 h, 12 h et 20 h » : la virgule sépare deux heures
        val said = Folded(phrase.replace(Regex(",(?= \\d)"), if (Lang.french) " et" else " and"))
        if (w.event.containsMatchIn(said.text) || w.never.containsMatchIn(said.text)) return null
        // « 8:30 » garde ses deux points, sinon « 10 20 » serait une heure
        var t = said.text.mapIndexed { i, c -> if (c == ' ' && i in 1 until said.text.length - 1 && said.raw[said.place(i..i).first] == ':' && said.text[i - 1].isDigit() && said.text[i + 1].isDigit()) ':' else c }.joinToString("")
        val gone = ArrayList<IntRange>()
        fun cut(r: IntRange) { gone += r; t = t.replaceRange(r, GONE.toString().repeat(r.count())) }
        fun found(f: Found) = f.takeIf { !w.odd.containsMatchIn(t) }?.copy(rest = rest(said, gone, w.edges))

        w.later.find(t)?.let { m ->
            cut(m.range)
            val (day, hour) = w.after(m, now) ?: return null
            val at = hour?.let { listOf(it) } ?: w.hours.find(t)?.let { h -> cut(h.range); times(w, h, emptyList()) ?: return null }.orEmpty()
            return found(Found(written(at), emptySet(), day.toString(), ""))
        }
        w.every.find(t)?.let { m ->
            cut(m.range)
            val window = w.window.find(t)?.also { cut(it.range) }
            val d = w.days(t, now.toLocalDate())?.also { cut(it.first) }?.second
            val (from, to) = window?.let { times(w, it, emptyList(), sort = false)?.takeIf { l -> l.size == 2 } ?: return null } ?: listOf(LocalTime.of(9, 0), LocalTime.of(19, 0))
            val at = spread(from, to, w.step(m).takeIf { it in SHORTEST..12 * 60 } ?: return null) ?: return null
            return found(Found(written(at), whole(d?.days), d?.date.orEmpty(), ""))
        }
        val first = moment(w, { t }, ::cut, now) ?: return null
        // « Tous les matins à 8 h et tous les soirs à 20 h » : les mêmes jours, deux heures
        val all = ArrayList(first.at)
        while (first.timed && w.hours.containsMatchIn(t) && w.days(t, now.toLocalDate()) != null) {
            val more = moment(w, { t }, ::cut, now) ?: return null
            if (!more.timed || more.days != first.days || more.date != first.date) return null
            all += more.at
        }
        if (all.distinct().size > MOST_HOURS) return null
        // « À 15 h, rappelle-moi… » : aujourd'hui, ou demain s'il est trop tard
        val date = first.date ?: now.toLocalDate().let { if (all.any { h -> it.atTime(h) > now }) it else it.plusDays(1) }.toString()
        return found(Found(written(all), whole(first.days), date, ""))
    }

    private fun written(at: List<LocalTime>) = at.distinct().sorted().joinToString(" ") { HHMM.format(it) }
    private fun whole(days: Set<Int>?): Set<Int> = days.orEmpty().takeIf { it != EVERY_DAY }.orEmpty()

    /** [date] null : la phrase ne dit que l'heure. [timed] : elle la dit vraiment. */
    private class Moment(val at: List<LocalTime>, val days: Set<Int>, val date: String?, val timed: Boolean)

    /** Un jour et ses heures, cherchés dans [t] et retirés au fur et à mesure. */
    private fun moment(w: Words, t: () -> String, cut: (IntRange) -> Unit, now: LocalDateTime): Moment? {
        val today = now.toLocalDate()
        val spaced = w.spaced(t())?.also { cut(it.range) }
        val several = w.parts(t())?.also { cut(it.first) }?.second.orEmpty()
        var hours = w.hours.find(t())?.also { cut(it.range) }
        val said = w.days(t(), today)?.also { cut(it.first) }?.second
        val again = w.again.find(t())?.let { m -> cut(m.range); w.unit(m) }
        if (hours == null) hours = w.hours.find(t())?.also { cut(it.range) }
        val d = when {
            again == null -> said
            said == null -> when (again) { Again.WEEK -> Days(setOf(today.dayOfWeek.value)); Again.MONTH -> Days(date = SOME_MONTHLY); Again.YEAR -> Days(date = SOME_YEARLY) }
            // « Chaque semaine, le jeudi »
            said.date.length > 5 && !said.date.startsWith("?") -> LocalDate.parse(said.date).let { l -> if (again == Again.WEEK) Days(setOf(l.dayOfWeek.value), part = said.part) else Days(date = dated(l, if (again == Again.MONTH) SOME_MONTHLY else SOME_YEARLY), part = said.part) }
            again == Again.WEEK && said.date.isEmpty() || again == Again.MONTH && said.date.length == 2 || again == Again.YEAR && said.date.length == 5 -> said
            else -> return null
        }
        if (hours == null && d == null && several.isEmpty() && spaced == null) return null
        val parts = several.ifEmpty { listOfNotNull((spaced?.part?.takeIf { it != Part.NONE } ?: d?.part)?.takeIf { it != Part.NONE }) }
        val at = hours?.let { times(w, it, parts) ?: return null } ?: parts.map { LocalTime.parse(it.usual) }
        if (spaced != null) {
            // « Une semaine sur deux, le jeudi » : le jour est dit à part
            val day = spaced.day.takeIf { it > 0 } ?: d?.let { s -> if (again != null) return null; s.days.singleOrNull() ?: s.date.takeIf { it.length == 10 && it[0] != '?' }?.let { LocalDate.parse(it).dayOfWeek.value } ?: return null }
            if (spaced.step !in 2..MOST_STEP || day != null && spaced.step % 7 != 0) return null
            val passed = at.isNotEmpty() && at.all { today.atTime(it) <= now }
            val from = (if (passed) today.plusDays(1) else today).let { if (day == null) it else LocalDate.parse(next(day, it)) }
            return Moment(at, emptySet(), "$from+${spaced.step}", hours != null)
        }
        return Moment(at, d?.days ?: if (several.isEmpty()) emptySet() else EVERY_DAY, d?.date ?: if (several.isEmpty()) null else "", hours != null)
    }

    /** Les heures de [m]. « Matin et soir à 8 h » en fait deux. Null : l'une d'elles n'existe pas. */
    private fun times(w: Words, m: MatchResult, parts: List<Part>, sort: Boolean = true): List<LocalTime>? {
        val each = Regex(w.hour).findAll(m.value).toList()
        val spread = if (each.size == 1) parts.ifEmpty { listOf(Part.NONE) } else listOf(parts.singleOrNull() ?: Part.NONE)
        val all = each.flatMap { h -> spread.map { p -> w.read(h, p) ?: return null } }
        return if (sort) all.distinct().sorted() else all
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

    /** Une date à choisir : une seule fois, chaque année, chaque mois. Sa longueur est celle de la vraie. */
    const val SOME_DAY = "????-??-??"
    const val SOME_YEARLY = "??-??"
    const val SOME_MONTHLY = "??"

    /** « Tous les 60 jours » : au-delà, une date se retient mieux. */
    const val MOST_STEP = 60
    /** « 2027-03-12+2 » : son premier jour, et tous les combien. */
    fun spaced(date: String): Pair<LocalDate, Int>? = if ('+' !in date) null else date.split('+').let { (d, n) -> LocalDate.parse(d) to n.toInt() }
    fun spaced(from: LocalDate, step: Int): String = "$from+$step"

    /** [day], écrit comme [like] : une seule fois, chaque année ou chaque mois. */
    fun dated(day: LocalDate, like: String): String = when (like.length) { 2 -> "%02d".format(day.dayOfMonth); 5 -> "%02d-%02d".format(day.monthValue, day.dayOfMonth); else -> day.toString() }

    // ------------------------------------------------------------------ la prochaine fois

    /** Les heures d'un réflexe, dans l'ordre. */
    fun hours(param: String): List<LocalTime> = param.split(' ').mapNotNull { try { LocalTime.parse(it) } catch (_: Exception) { null } }.sorted()

    /** Ce jour-là en fait partie. [date] l'emporte sur [days]. */
    fun on(day: LocalDate, days: Set<Int>, date: String): Boolean = spaced(date)?.let { (from, n) -> day >= from && from.until(day, ChronoUnit.DAYS) % n == 0L } ?: when (date.length) {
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

    /** « Tous les jours à 8 h et 20 h », « Du lundi au vendredi, toutes les 2 heures, de 9 h à 19 h », « Un jour sur deux à 8 h, à partir de demain ». */
    fun text(r: Automations.Rule, today: LocalDate = LocalDate.now()): String {
        val h = hours(r.param)
        val all = h.map { Automations.clock(HHMM.format(it)) }
        val step = h.zipWithNext { a, b -> (b.toSecondOfDay() - a.toSecondOfDay()) / 60 }.distinct().singleOrNull()?.takeIf { h.size > 3 }
        // « Tous les jours sauf le dimanche, à 8 h » : l'heure vaut pour les autres jours
        val at = if (r.days.size > 4 && r.days != WEEK && r.days != EVERY_DAY) ", " else " "
        return daysText(r.days, r.date, today) + when {
            all.isEmpty() -> at + tr("à {0}", RuleActions.HOLE)
            step == null -> at + tr("à {0}", and(all))
            step == 60 -> ", " + tr("toutes les heures, de {0} à {1}", all.first(), all.last())
            step % 60 == 0 -> ", " + tr("toutes les {0} heures, de {1} à {2}", step / 60, all.first(), all.last())
            else -> ", " + tr("toutes les {0} minutes, de {1} à {2}", step, all.first(), all.last())
        } + spaced(r.date)?.first?.takeIf { it > today }?.let { ", " + sinceText(it, today) }.orEmpty()
    }

    /** « à partir de demain ». */
    fun sinceText(from: LocalDate, today: LocalDate = LocalDate.now()): String = when (from) {
        today -> tr("à partir d'aujourd'hui")
        today.plusDays(1) -> tr("à partir de demain")
        else -> tr("à partir du {0}", dayText(from))
    }

    /** L'heure qui vient de sonner. */
    fun last(param: String, now: LocalTime = LocalTime.now()): LocalTime = hours(param).ifEmpty { listOf(now) }.let { h -> h.lastOrNull { it <= now } ?: h.last() }

    /** « Tous les jours », « Le lundi et le jeudi », « Le 5 de chaque mois », « Une seule fois, vendredi 8 janvier ». */
    fun daysText(days: Set<Int>, date: String, today: LocalDate = LocalDate.now()): String = when {
        date == SOME_DAY -> tr("Une seule fois, {0}", RuleActions.HOLE)
        date == SOME_YEARLY -> tr("Chaque année, le {0}", RuleActions.HOLE)
        date == SOME_MONTHLY -> tr("Chaque mois, le {0}", RuleActions.HOLE)
        '+' in date -> spaced(date)!!.let { (from, n) ->
            val day = name(from.dayOfWeek.value)
            when {
                n == 2 -> tr("Un jour sur deux")
                n == 14 -> tr("Une semaine sur deux, le {0}", day)
                n % 7 == 0 -> if (n == 7) daysText(setOf(from.dayOfWeek.value), "") else tr("Toutes les {0} semaines, le {1}", n / 7, day)
                else -> tr("Tous les {0} jours", n)
            }
        }
        // Un mois plus court finit avant ([on])
        date == "31" -> tr("Le dernier jour de chaque mois")
        date.length == 2 -> if (Lang.french) "Le ${nth(date.toInt())} de chaque mois" else "On the ${ordinal(date.toInt())} of every month"
        date.length == 5 -> MonthDay.parse("--$date").atYear(2028).let { if (Lang.french) "Chaque année, le ${nth(it.dayOfMonth)} ${it.month.getDisplayName(TextStyle.FULL, Lang.locale)}" else "Every year on ${dayMonth(it)}" }
        date.isNotEmpty() -> LocalDate.parse(date).let { d -> tr("Une seule fois, {0}", if (d == today) tr("aujourd'hui") else if (d == today.plusDays(1)) tr("demain") else dayText(d)) }
        days.isEmpty() || days == EVERY_DAY -> tr("Tous les jours")
        days == WEEK -> tr("Du lundi au vendredi")
        days.size == 1 -> name(days.first()).let { if (Lang.french) "Tous les ${it}s" else "Every $it" }
        days.size > 4 -> (EVERY_DAY - days).sorted().map { name(it) }.let { out -> if (Lang.french) "Tous les jours sauf " + and(out.map { "le $it" }) else "Every day except " + and(out) }
        else -> days.sorted().map { name(it) }.let { if (Lang.french) Lang.cap(and(it.map { d -> "le $d" })) else "Every " + and(it) }
    }

    /** « vendredi 8 janvier ». */
    fun dayText(d: LocalDate): String = if (Lang.french) "${name(d.dayOfWeek.value)} ${nth(d.dayOfMonth)} ${d.month.getDisplayName(TextStyle.FULL, Lang.locale)}" else "${name(d.dayOfWeek.value)}, ${dayMonth(d)}"

    /** « Seulement le samedi et le dimanche » : les jours où un réflexe marche. */
    fun onlyText(days: Set<Int>): String = days.sorted().map { name(it) }.let { all ->
        when {
            days == WEEK -> tr("seulement du lundi au vendredi")
            days.size > 4 -> (EVERY_DAY - days).sorted().map { name(it) }.let { out -> if (Lang.french) "sauf " + and(out.map { "le $it" }) else "except on " + and(out.map { it + "s" }) }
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
