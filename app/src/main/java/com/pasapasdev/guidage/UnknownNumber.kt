package com.pasapasdev.guidage

/**
 * « À qui est ce numéro ? » : ce qu'un numéro de téléphone dit de lui-même, sans internet. Un appel automatique, un portable, un numéro
 * surtaxé ou un pays étranger se reconnaissent à leurs premiers chiffres. Personne ne peut donner le nom de tous les propriétaires, et
 * Guidâge le dit. L'IA l'explique ensuite avec des mots simples ([AnswerAi]), sans recevoir le numéro d'une personne.
 *
 * Les débuts de numéro et les prix viennent de l'Arcep, les conseils de Service Public (docs/DEVELOPPEMENT.md). Logique pure, sans
 * Android ni réseau (UnknownNumberTest).
 */
object UnknownNumber {

    /** Le service gratuit qui reçoit les signalements de SMS et d'appels indésirables. */
    const val REPORT_SMS = "33700"

    /** « 06 12 34 56 78 ». */
    fun spaced(number: String) = if (number.length == 10 && number.startsWith("0")) number.chunked(2).joinToString(" ") else number

    /** Les pays où un numéro se lit comme en métropole. Ailleurs, [Numbers] sait ce que disent ses premiers chiffres. */
    val FRANCE = setOf("FR", "GP", "MQ", "GF", "RE", "YT", "PM", "BL", "MF")
    val home: Boolean get() = Lang.country in FRANCE

    /** Les numéros d'urgence français, et le nom qu'on leur donne. */
    val EMERGENCY = mapOf(
        "15" to "Un numéro d'urgence : le SAMU", "17" to "Un numéro d'urgence : la police", "18" to "Un numéro d'urgence : les pompiers", "112" to "Un numéro d'urgence : les secours",
        "114" to "Un numéro d'urgence : les secours par SMS", "115" to "Un numéro d'urgence : le SAMU social", "119" to "Un numéro d'urgence : l'enfance en danger",
        "191" to "Un numéro d'urgence : les secours en avion", "196" to "Un numéro d'urgence : les secours en mer"
    )

    enum class Kind {
        CONTACT, EMERGENCY, AUTOMATIC, MOBILE, FIXED, BOX, MACHINE, OVERSEAS, FOREIGN, FREE, NORMAL, PAID, OPERATOR, DIRECTORY, SHORT_FREE, SHORT, SMS, UNKNOWN;

        /** Quelqu'un, dont le nom n'est écrit nulle part. */
        val someone: Boolean get() = this in setOf(AUTOMATIC, MOBILE, FIXED, BOX, OVERSEAS, FOREIGN)
        /** Un service, qui figure dans l'annuaire officiel des numéros surtaxés. */
        val service: Boolean get() = this in setOf(FREE, NORMAL, PAID, DIRECTORY, SHORT_FREE, SHORT, SMS)
        /** On peut vouloir ne plus jamais l'entendre. */
        val blockable: Boolean get() = someone || this == PAID || this == NORMAL
        /** Le numéro d'une entreprise ou d'une administration : l'IA peut savoir laquelle. Celui d'une personne ne quitte jamais le téléphone. */
        val named: Boolean get() = service || this == OPERATOR
        /** Il y a quelque chose à expliquer. Un contact, les secours ou un chiffre qui manque se passent d'IA. */
        val explained: Boolean get() = this != CONTACT && this != EMERGENCY && this != UNKNOWN
    }

    /** [title] : la réponse en quelques mots. [why] : ce qui le fait dire. [tips] : quoi faire. */
    class Info(val kind: Kind, val number: String, val title: String, val why: String, val tips: List<String> = emptyList()) {
        /** Tel que Guidâge le dit : la réponse, la raison, et un seul conseil. */
        val said: String get() = listOf(if (title.last() in TextUtil.ENDS) title else "$title.", why, tips.firstOrNull().orEmpty()).filter { it.isNotBlank() }.joinToString(" ")
    }

    // ------------------------------------------------------------------ reconnaître la question

    /** « À qui est ce numéro ? » : [number] est celui qui est écrit dans la phrase, null s'il reste à donner. */
    class Ask(val number: String?)

    private const val NUM = "numeros?(?: de (?:telephone|portable|mobile|fixe|tel))?(?: inconnus?)?"
    private const val THIS = "(?:ce|cet|le|un|ces|les) $NUM"
    private val ASKS = Regex(
        "(?:(?:dis|dites) moi |(?:je |j )?(?:veux|voudrais|aimerais|cherche a|souhaite) (?:savoir |connaitre )?|(?:peux tu |tu peux )(?:me dire |trouver |savoir )?|comment (?:on fait pour |faire pour |je fais pour )?(?:savoir |trouver |connaitre )?|(?:est ce que )?tu sais |savoir |trouver |chercher |cherche |trouve |verifie |verifier )*" +
            "(?:(?:a |de )?qui (?:est|appartient|appartiennent|c est|est ce|sont|correspond|se cache derriere)(?: a)?(?: donc)? $THIS(?: qui (?:m a|m|a) (?:appelee?|telephone))?|" +
            "c est (?:qui|quoi|a qui)(?: donc)? $THIS(?: qui (?:m a|m|a) (?:appelee?|telephone))?|" +
            "qui (?:m a appelee?|m appelle|vient de m appeler|a essaye de m (?:appeler|joindre)|m a telephone|appelle) (?:avec|depuis|au|du|de) $THIS|" +
            "d ou (?:vient|provient|appelle|sort) $THIS|" +
            "(?:identifier|reconnaitre|retrouver) $THIS|" +
            "(?:l |le |la |un |une )?(?:proprietaire|titulaire|nom|identite|origine|provenance) (?:du propri[ae]taire |du titulaire )?(?:d |de |du )(?:ce |un )?$NUM|" +
            "(?:un |c est quoi ce |quel est ce )?numero (?:inconnu|bizarre|suspect|que je ne connais pas)(?: (?:qui )?m (?:a )?(?:appelee?|appelle|harcele))?|" +
            "(?:l |un )?annuaire inversee?|(?:une |la )?recherche inversee?)(?: de telephone| de numero| gratuit(?:e|ement)?| en ligne| sur internet| s il (?:te|vous) plait| stp| svp)*"
    )

    /** Autour d'un numéro écrit : des mots qui ne demandent rien d'autre que de savoir à qui il est… */
    private val AROUND = (
        "a|qui|est|appartient|c|ce|ca|le|la|les|l|numero|de|telephone|portable|mobile|fixe|connais|tu|sais|m|me|appelle|appelee|appele|telephones|vient|d|ou|du|au|avec|depuis|par|un|une|arnaque|arnaques|spam|demarchage|publicite|pub|" +
            "escroquerie|escroc|fiable|sur|dangereux|quel|quelle|pays|indicatif|prefixe|code|commence|region|operateur|identifie|identifier|cherche|chercher|verifie|verifier|dis|moi|je|j|veux|savoir|voudrais|quelqu|surtaxe|payant|gratuit|cher|prix|combien|coute|" +
            "on|ai|ete|recu|appel|sms|message|manque|il|elle|correspond|essaye|joindre|donc|que|quoi|pour|et|s|te|plait|stp|svp|merci|peux|dire|regarde|proprietaire|nom|inconnu|suspect"
        ).split('|').toSet()
    /** … dont au moins un pose la question. « Appelle le 06… » n'en est pas une. */
    private val QUESTION = "qui|connais|ou|arnaque|arnaques|spam|demarchage|escroquerie|escroc|fiable|dangereux|pays|indicatif|region|identifie|identifier|verifie|verifier|surtaxe|payant|gratuit|cher|prix|combien|proprietaire|quoi|inconnu|suspect".split('|').toSet()

    private fun plain(raw: String) = TextUtil.norm(raw).replace("'", " ").replace(Regex("\\s+"), " ").trim()

    /** Un numéro complet, écrit de n'importe quelle façon : « 06 12… », « +33 (0)6… », « 01.62… ». */
    private val FULL = Regex(
        "(?<![\\p{L}\\d+])(?:(?:\\+|00)[\\s\\u00A0.\\-]?[1-9]\\d{0,2}(?:[\\s\\u00A0.\\-()]{0,2}\\d){6,13}|0[\\s\\u00A0.\\-]{0,2}[1-9](?:[\\s\\u00A0.\\-]{0,2}\\d){8})(?![\\p{L}\\d])"
    )
    private val SHORT = Regex("(?<![\\p{L}\\d+])(?:3\\d ?\\d\\d|10\\d\\d|118 ?\\d{3}|[2-8]\\d{4}|1[578]|11[2459]|19[16])(?![\\p{L}\\d])")
    /** « C'est quel pays, +225 ? » */
    private val CODE = Regex("(?<![\\p{L}\\d])(?:\\+|00)\\d{1,3}(?![\\p{L}\\d])")
    /** Il manque un chiffre, ou il y en a trop. */
    private val WRONG = Regex("(?<![\\p{L}\\d+])\\d(?:[\\s\\u00A0.\\-]{0,2}\\d){5,14}(?![\\p{L}\\d])")
    private val CALLING = setOf("numero", "appel", "appelle", "appele", "appelee", "telephone", "sms", "qui", "pays", "indicatif")

    /** [raw] demande à qui est un numéro. Un numéro complet, écrit tout seul, le demande aussi. */
    fun asked(raw: String): Ask? {
        if (!Lang.french || !home) return elsewhere(raw)
        val full = FULL.find(raw)
        val m = full ?: WRONG.find(raw) ?: CODE.find(raw) ?: SHORT.find(raw) ?: return if (ASKS.matches(plain(raw))) Ask(null) else null
        val words = plain(raw.removeRange(m.range)).split(' ').filter { it.isNotEmpty() }
        if (full != null && words.isEmpty()) return Ask(digits(m.value))
        val about = words.all { it in AROUND } && words.any { it in QUESTION } && (full != null || words.any { it in CALLING })
        return if (about) Ask(digits(m.value)) else null
    }

    // ------------------------------------------------------------------ la même question, dans une autre langue ou un autre pays

    /** Un numéro de sept chiffres ou plus, écrit de n'importe quelle façon : « (555) 123-4567 », « +49 171 1234567 ». */
    private val LONG = Regex("(?<![\\p{L}\\d+])(?:\\+|00)?[\\s\\u00A0.\\-(]{0,2}\\d(?:[\\s\\u00A0.\\-()/]{0,3}\\d){6,14}(?![\\p{L}\\d])")
    private val BRIEF = Regex("(?<![\\p{L}\\d+])\\d{3,6}(?![\\p{L}\\d])")
    /** Les mots qui peuvent entourer un numéro sans demander autre chose, et ceux qui posent la question. */
    private val ABOUT = "qui|numero|appeler|appel|telephone|message|sms|inconnu|arnaque|pays|savoir|connaitre|gratuit|prix|ou|trouver|chercher|recevoir|avoir|envoyer|ecrire|quelqu|personne|nom|dire".split('|').toSet()
    private val WHOSE = setOf("qui", "inconnu", "arnaque", "pays", "connaitre", "gratuit", "prix", "ou", "nom")

    private fun elsewhere(raw: String): Ask? {
        val full = (if (home) FULL.find(raw) else null) ?: LONG.find(raw)
        val m = full ?: CODE.find(raw) ?: BRIEF.find(raw)
        val rest = (if (m == null) raw else raw.removeRange(m.range)).trim()
        if (m != null && rest.none { it.isLetter() }) return if (full != null) Ask(digits(m.value)) else null
        if (m == null && plain(raw) == plain(ReadyAnswers.question(ReadyAnswers.NUMBER))) return Ask(null)
        val about = if (Lang.french) ASKS.matches(plain(rest)) || plain(rest).split(' ').let { w -> w.all { it in AROUND } && w.any { it in QUESTION } }
        else Lang.now.book.gloss.read(rest).let { bits ->
            val words = bits.flatMap { it.to.orEmpty() }
            bits.none { it.unknown || it.mark == "!" } && ABOUT.containsAll(words) && words.any { it in WHOSE } && (m != null || "numero" in words || "appeler" in words)
        }
        return if (about) Ask(m?.let { digits(it.value) }) else null
    }

    /** Les numéros complets de cette phrase, comme on les écrit ici. */
    private val whole: Regex get() = if (home) FULL else LONG

    /** [text] n'est rien d'autre qu'un numéro (partagé ou collé). */
    fun only(text: String): String? = text.trim().takeIf { whole.matches(it) }?.let { digits(it) }

    /** [text] sans le numéro d'une personne : une IA qui répond à une question n'a pas à le recevoir. */
    fun hide(text: String): String = whole.replace(text) { if (ofService(it.value)) it.value else ai("[numéro caché]", "[hidden number]") }

    /** Les numéros que [hide] cache, tels qu'ils sont écrits. */
    fun hidden(text: String): List<String> = whole.findAll(text).map { it.value }.filterNot { ofService(it) }.toList()

    private fun ofService(written: String) = about(digits(written)).kind.named

    /** Le numéro écrit dans [text], quel qu'il soit, ou null. */
    fun first(text: String): String? = (if (home) FULL.find(text) ?: WRONG.find(text) ?: CODE.find(text) ?: SHORT.find(text) else LONG.find(text) ?: CODE.find(text) ?: BRIEF.find(text))?.let { digits(it.value) }

    // ------------------------------------------------------------------ lire le numéro

    /** En France, « +33 6… », « 0033 6… » et « +33 (0)6… » s'écrivent « 06… » ; pareil outre-mer. Un numéro étranger garde son « + ». */
    fun digits(written: String): String {
        val bare = written.replace("(0)", "").filter { it.isDigit() || it == '+' }
        // « 000 » est le numéro des secours en Australie : aucun indicatif ne commence par un zéro
        val n = if (bare.startsWith("00") && bare.getOrElse(2) { '0' } != '0') "+" + bare.drop(2) else bare
        if (!home) return Numbers.of(Lang.country)?.let { c -> if (n.startsWith("+" + c.code)) c.trunk + n.drop(c.code.length + 1).removePrefix(c.trunk) else n } ?: n
        if (!n.startsWith("+")) return n
        val code = HOME.firstOrNull { n.startsWith("+$it") } ?: return n
        val rest = n.drop(code.length + 1).removePrefix("0")
        // Outre-mer, l'indicatif du pays est aussi le début du numéro : +262 692… s'écrit 0692…
        return if (rest.length == 9) "0$rest" else n
    }

    private val HOME = listOf("33", "262", "508", "590", "594", "596")

    /** Par deux chiffres, comme en France, et par trois ailleurs ; un numéro étranger garde son indicatif à part. */
    fun shown(n: String): String {
        val code = if (n.startsWith("+")) code(n) else null
        return when {
            // « 555 123 4567 » : un chiffre ne reste pas seul à la fin
            !home && code == null -> if (n.length <= 6) n else n.chunked(3).let { g -> if (g.last().length == 1) g.dropLast(2) + (g[g.size - 2] + g.last()) else g }.joinToString(" ")
            code != null -> "+$code " + n.drop(code.length + 1).chunked(3).joinToString(" ")
            n.length == 4 -> n.chunked(2).joinToString(" ")
            n.length == 6 -> n.take(3) + " " + n.drop(3)
            else -> spaced(n)
        }.trim()
    }

    /** Débuts réservés aux systèmes automatisés d'appels, en métropole puis outre-mer. */
    private val AUTOMATIC = Regex("0(?:16[23]|27[01]|37[78]|42[45]|56[89]|94[89]|268[89]|598[789]|947[5-9])\\d+")

    private val NO_MESSAGE: String get() = tr("Il n'a pas laissé de message ? Ne le rappelle pas : si c'est important, on te recontactera.")
    private val FAKE: String get() = tr("Le numéro affiché peut être faux. Ta banque ou une administration ne te demandera jamais un code au téléphone.")
    private val CAREFUL: String get() = tr("Ne le rappelle pas si tu ne sais pas qui c'est.")
    private val CHECK: String get() = tr("Vérifie son prix avant d'appeler.")
    private val DIRECTORY: String get() = tr("L'annuaire officiel dit à quel service il appartient.")
    private val COMPANY: String get() = tr("C'est celui d'une entreprise ou d'une administration.")
    private val PAID: String get() = tr("Un numéro surtaxé")
    private val NO_LIST: String get() = tr("Aucun annuaire ne donne le nom de tous les propriétaires.")

    private fun info(n: String, kind: Kind, title: String, why: String, vararg tips: String) = Info(kind, shown(n), title, why, tips.toList())

    /** Ce que l'on sait de [number]. [contact] : le nom sous lequel il est enregistré dans le téléphone. */
    fun about(number: String, contact: String? = null): Info {
        val n = digits(number)
        return when {
            contact != null -> info(n, Kind.CONTACT, tr("C'est {0}", contact), tr("Ce numéro est dans tes contacts."))
            n.startsWith("+") -> foreign(n)
            !home -> abroad(n)
            n in EMERGENCY -> info(n, Kind.EMERGENCY, tr(EMERGENCY.getValue(n)), tr("L'appel est gratuit."))
            n.length == 10 && n.startsWith("0") -> national(n)
            else -> short(n)
        }
    }

    /** Un numéro composé dans un autre pays que la France ([Numbers]). Rien n'est affirmé que ses premiers chiffres ne disent. */
    private fun abroad(n: String): Info {
        val c = Numbers.of(Lang.country)
        return when {
            c?.urgent(n) == true -> info(n, Kind.EMERGENCY, tr("Un numéro d'urgence"), tr("L'appel est gratuit."))
            n.length < 3 -> unknown(n)
            else -> when (c?.sort(n)) {
                Numbers.Sort.FREE -> info(n, Kind.FREE, tr("Un numéro gratuit"), COMPANY)
                Numbers.Sort.PAID -> info(n, Kind.PAID, PAID, tr("L'appeler coûte plus cher qu'un appel normal."), CAREFUL)
                Numbers.Sort.SHARED -> info(n, Kind.PAID, tr("Un numéro de service"), tr("L'appeler peut coûter plus cher qu'un appel normal."), CAREFUL)
                Numbers.Sort.MOBILE -> info(n, Kind.MOBILE, tr("Un téléphone portable"), NO_LIST, NO_MESSAGE, FAKE)
                null -> if (n.length <= 6) info(n, Kind.SHORT, tr("Un numéro court, celui d'un service"), tr("L'appeler ou lui répondre peut être payant."), CAREFUL)
                    else info(n, Kind.FIXED, tr("Un numéro de ton pays"), NO_LIST, NO_MESSAGE, FAKE)
            }
        }
    }

    private fun national(n: String): Info {
        val place = OVERSEAS.keys.firstOrNull { n.startsWith(it) }?.let { OVERSEAS.getValue(it) }
        return when {
            AUTOMATIC.matches(n) -> info(
                n, Kind.AUTOMATIC, tr("Sans doute du démarchage"),
                // Outre-mer, ces débuts comptent cinq chiffres
                tr("Les numéros qui commencent par {0} sont réservés aux appels automatiques : publicité, sondage, service client.", if (n.take(4) in setOf("0268", "0598", "0947")) n.take(5) else start(n)),
                tr("Tu peux l'ignorer et le bloquer."), tr("Depuis août 2026, le démarchage par téléphone est interdit si tu n'as pas donné ton accord."), FAKE
            )
            place != null -> info(
                n, Kind.OVERSEAS, if (Lang.french) "Un téléphone ${if (n[1] == '6') "portable" else "fixe"} ${place.second}" else if (n[1] == '6') tr("Un téléphone portable : {0}", Lang.place(place.first)) else tr("Un téléphone fixe : {0}", Lang.place(place.first)),
                tr("Ça se voit à ses premiers chiffres, {0}.", start(n)), NO_MESSAGE, FAKE
            )
            n.startsWith("0700") -> info(n, Kind.MACHINE, tr("Un objet connecté"), tr("Les numéros qui commencent par 07 00 servent aux machines : alarme, voiture, compteur."))
            n[1] == '6' || n[1] == '7' ->
                info(n, Kind.MOBILE, tr("Un téléphone portable français"), tr("Aucun annuaire ne donne le nom de tous les portables : un numéro n'y est que si son propriétaire l'a demandé."), NO_MESSAGE, FAKE)
            n[1] == '9' -> info(n, Kind.BOX, tr("Une box internet ou une entreprise"), tr("Les numéros en 09 ne sont rattachés à aucune région."), NO_MESSAGE, FAKE)
            n[1] == '8' -> service(n)
            n[1] in REGIONS -> info(n, Kind.FIXED, tr("Un téléphone fixe"), tr("Les numéros en {0} viennent à l'origine {1}, mais servent partout en France depuis 2023.", "0${n[1]}", tr(REGIONS.getValue(n[1]))), NO_MESSAGE, FAKE)
            else -> unknown(n)
        }
    }

    /** « 01 62 » */
    private fun start(n: String) = n.take(4).chunked(2).joinToString(" ")

    /** Les 08 : de l'appel gratuit au plus cher. */
    private fun service(n: String): Info = when {
        n < "0806" -> info(n, Kind.FREE, tr("Un numéro vert, gratuit"), COMPANY, DIRECTORY)
        n < "0810" -> info(n, Kind.NORMAL, tr("Un numéro de service, au prix d'un appel normal"), tr("Les numéros de 08 06 à 08 09 ne sont pas surtaxés."), DIRECTORY)
        n < "0820" -> info(n, Kind.PAID, PAID, tr("L'appeler coûte jusqu'à 6 centimes la minute ou 15 centimes l'appel, en plus du prix de l'appel."), CAREFUL, DIRECTORY)
        n < "0830" -> info(n, Kind.PAID, PAID, tr("L'appeler coûte jusqu'à 20 centimes la minute ou 50 centimes l'appel, en plus du prix de l'appel."), CAREFUL, DIRECTORY)
        n < "0890" -> info(n, Kind.NORMAL, tr("Un numéro de service"), tr("Les numéros en 08 sont ceux d'entreprises ou d'administrations."), CAREFUL, DIRECTORY)
        else -> info(n, Kind.PAID, tr("Un numéro surtaxé, parmi les plus chers"), tr("L'appeler coûte jusqu'à 80 centimes la minute ou 3 euros l'appel, en plus du prix de l'appel."), CAREFUL, DIRECTORY)
    }

    private fun short(n: String): Info = when {
        Regex("3[01]\\d\\d").matches(n) -> info(n, Kind.SHORT_FREE, tr("Un numéro court, gratuit"), tr("Les numéros en 30 et en 31 sont ceux de services gratuits."), DIRECTORY)
        Regex("3\\d{3}").matches(n) -> info(n, Kind.SHORT, tr("Un numéro court, celui d'un service"), tr("L'appeler peut coûter jusqu'à 80 centimes la minute ou 3 euros l'appel."), CHECK, DIRECTORY)
        Regex("10\\d\\d").matches(n) -> info(n, Kind.OPERATOR, tr("Le service client d'un opérateur"), tr("Les numéros en 10 sont ceux des opérateurs de téléphone."))
        Regex("118\\d{3}").matches(n) -> info(n, Kind.DIRECTORY, tr("Un service de renseignements"), tr("L'appeler peut coûter jusqu'à 80 centimes la minute ou 3 euros l'appel."), CHECK, DIRECTORY)
        n == REPORT_SMS -> info(n, Kind.OPERATOR, tr("Le service qui reçoit les signalements"), tr("C'est au 33700 que l'on signale les SMS et les appels indésirables."))
        Regex("[2-8]\\d{4}").matches(n) -> info(n, Kind.SMS, tr("Un numéro court pour SMS"), tr("Des entreprises s'en servent pour leurs messages : code, livraison, alerte."), tr("Y répondre peut être payant."), DIRECTORY)
        else -> unknown(n)
    }

    private fun unknown(n: String) =
        info(n, Kind.UNKNOWN, tr("Je ne reconnais pas ce numéro"), if (home) tr("Vérifie qu'il ne manque pas un chiffre : un numéro français en compte dix.") else tr("Vérifie qu'il ne manque pas un chiffre."))

    private fun foreign(n: String): Info {
        val code = code(n)?.takeIf { it != "33" || !home } ?: return unknown(n)
        val abroad = tr("Tu n'attends pas d'appel de là-bas ? Ne rappelle pas : l'appel peut coûter cher.")
        val country = country(code) ?: return info(n, Kind.FOREIGN, tr("Un numéro international"), tr("Son indicatif, {0}, n'est celui d'aucun pays en particulier.", "+$code"), abroad, FAKE)
        return info(n, Kind.FOREIGN, tr("Un numéro étranger : {0}", country), tr("Ça se voit à son indicatif, {0}.", "+$code"), abroad, FAKE)
    }

    /** Le pays de cet indicatif, dans la langue de Guidâge. */
    fun country(code: String): String? = when (code) {
        "1" -> tr("États-Unis, Canada ou Caraïbes")
        "7" -> tr("Russie ou Kazakhstan")
        else -> CODES[code]?.let { Lang.place(it) }
    }

    /** L'indicatif au début de [n] (« +44… »). Aucun n'est le début d'un autre. */
    private fun code(n: String): String? = n.removePrefix("+").let { d ->
        when {
            d.isEmpty() -> null
            d[0] == '1' || d[0] == '7' -> d.take(1)
            else -> (2..3).map { d.take(it) }.firstOrNull { it in CODES || it in NOWHERE }
        }
    }

    /** LanguagesTest vérifie que chaque langue les a. */
    internal val REGIONS = mapOf('1' to "d'Île-de-France", '2' to "du Nord-Ouest", '3' to "du Nord-Est", '4' to "du Sud-Est", '5' to "du Sud-Ouest")

    /** Le territoire, et comment le dire après « un téléphone ». */
    private val OVERSEAS: Map<String, Pair<String, String>> = mapOf(
        listOf("0262", "0263", "0692", "0693") to ("RE" to "de La Réunion"), listOf("0269", "0639") to ("YT" to "de Mayotte"), listOf("0590", "0690", "0691") to ("GP" to "de Guadeloupe"),
        listOf("0594", "0694") to ("GF" to "de Guyane"), listOf("0596", "0696", "0697") to ("MQ" to "de Martinique"), listOf("0508") to ("PM" to "de Saint-Pierre-et-Miquelon")
    ).flatMap { (starts, place) -> starts.map { it to place } }.toMap()

    /** Satellites et services internationaux. */
    private val NOWHERE = setOf("800", "808", "870", "878", "881", "882", "883", "888", "979")

    /** Indicatif et pays (code ISO), d'après les données de libphonenumber. */
    private val CODES: Map<String, String> by lazy {
        ("20EG 27ZA 30GR 31NL 32BE 33FR 34ES 36HU 39IT 40RO 41CH 43AT 44GB 45DK 46SE 47NO 48PL 49DE 51PE 52MX 53CU 54AR 55BR 56CL 57CO 58VE 60MY 61AU 62ID 63PH 64NZ 65SG 66TH 81JP 82KR 84VN 86CN 90TR 91IN " +
            "92PK 93AF 94LK 95MM 98IR 211SS 212MA 213DZ 216TN 218LY 220GM 221SN 222MR 223ML 224GN 225CI 226BF 227NE 228TG 229BJ 230MU 231LR 232SL 233GH 234NG 235TD 236CF 237CM 238CV 239ST 240GQ 241GA 242CG 243CD " +
            "244AO 245GW 246IO 247AC 248SC 249SD 250RW 251ET 252SO 253DJ 254KE 255TZ 256UG 257BI 258MZ 260ZM 261MG 262RE 263ZW 264NA 265MW 266LS 267BW 268SZ 269KM 290SH 291ER 297AW 298FO 299GL 350GI 351PT 352LU " +
            "353IE 354IS 355AL 356MT 357CY 358FI 359BG 370LT 371LV 372EE 373MD 374AM 375BY 376AD 377MC 378SM 380UA 381RS 382ME 383XK 385HR 386SI 387BA 389MK 420CZ 421SK 423LI 500FK 501BZ 502GT 503SV 504HN 505NI " +
            "506CR 507PA 508PM 509HT 590GP 591BO 592GY 593EC 594GF 595PY 596MQ 597SR 598UY 599CW 670TL 672NF 673BN 674NR 675PG 676TO 677SB 678VU 679FJ 680PW 681WF 682CK 683NU 685WS 686KI 687NC 688TV 689PF 690TK " +
            "691FM 692MH 850KP 852HK 853MO 855KH 856LA 880BD 886TW 960MV 961LB 962JO 963SY 964IQ 965KW 966SA 967YE 968OM 970PS 971AE 972IL 973BH 974QA 975BT 976MN 977NP 992TJ 993TM 994AZ 995GE 996KG 998UZ")
            .split(' ').associate { it.takeWhile { c -> c.isDigit() } to it.dropWhile { c -> c.isDigit() } }
    }
}
