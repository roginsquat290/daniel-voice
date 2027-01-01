package com.daniel.voice

import java.util.Locale

/**
 * « À qui est ce numéro ? » : ce qu'un numéro de téléphone dit de lui-même, sans internet. Un appel automatique, un portable, un numéro
 * surtaxé ou un pays étranger se reconnaissent à leurs premiers chiffres. Personne ne peut donner le nom de tous les propriétaires, et
 * Guidoigt le dit. L'IA l'explique ensuite avec des mots simples ([AnswerAi]), sans recevoir le numéro d'une personne.
 *
 * Les débuts de numéro et les prix viennent de l'Arcep, les conseils de Service Public (docs/DEVELOPPEMENT.md). Logique pure, sans
 * Android ni réseau (UnknownNumberTest).
 */
object UnknownNumber {

    /** Le service gratuit qui reçoit les signalements de SMS et d'appels indésirables. */
    const val REPORT_SMS = "33700"

    /** « 06 12 34 56 78 ». */
    fun spaced(number: String) = if (number.length == 10 && number.startsWith("0")) number.chunked(2).joinToString(" ") else number

    /** Les numéros d'urgence français, et le nom qu'on leur donne. */
    val EMERGENCY = mapOf(
        "15" to "le SAMU", "17" to "la police", "18" to "les pompiers", "112" to "les secours", "114" to "les secours par SMS",
        "115" to "le SAMU social", "119" to "l'enfance en danger", "191" to "les secours en avion", "196" to "les secours en mer"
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
        /** Tel que Guidoigt le dit : la réponse, la raison, et un seul conseil. */
        val said: String get() = listOf("$title.", why, tips.firstOrNull().orEmpty()).filter { it.isNotBlank() }.joinToString(" ")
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
        val full = FULL.find(raw)
        val m = full ?: WRONG.find(raw) ?: CODE.find(raw) ?: SHORT.find(raw) ?: return if (ASKS.matches(plain(raw))) Ask(null) else null
        val words = plain(raw.removeRange(m.range)).split(' ').filter { it.isNotEmpty() }
        if (full != null && words.isEmpty()) return Ask(digits(m.value))
        val about = words.all { it in AROUND } && words.any { it in QUESTION } && (full != null || words.any { it in CALLING })
        return if (about) Ask(digits(m.value)) else null
    }

    /** [text] n'est rien d'autre qu'un numéro (partagé ou collé). */
    fun only(text: String): String? = text.trim().takeIf { FULL.matches(it) }?.let { digits(it) }

    /** [text] sans le numéro d'une personne : une IA qui répond à une question n'a pas à le recevoir. */
    fun hide(text: String): String = FULL.replace(text) { if (about(digits(it.value)).kind.named) it.value else "[numéro caché]" }

    /** Le numéro écrit dans [text], quel qu'il soit, ou null. */
    fun first(text: String): String? = (FULL.find(text) ?: WRONG.find(text) ?: CODE.find(text) ?: SHORT.find(text))?.let { digits(it.value) }

    // ------------------------------------------------------------------ lire le numéro

    /** En France, « +33 6… », « 0033 6… » et « +33 (0)6… » s'écrivent « 06… » ; pareil outre-mer. Un numéro étranger garde son « + ». */
    fun digits(written: String): String {
        val bare = written.replace("(0)", "").filter { it.isDigit() || it == '+' }
        val n = if (bare.startsWith("00")) "+" + bare.drop(2) else bare
        if (!n.startsWith("+")) return n
        val code = HOME.firstOrNull { n.startsWith("+$it") } ?: return n
        val rest = n.drop(code.length + 1).removePrefix("0")
        // Outre-mer, l'indicatif du pays est aussi le début du numéro : +262 692… s'écrit 0692…
        return if (rest.length == 9) "0$rest" else n
    }

    private val HOME = listOf("33", "262", "508", "590", "594", "596")

    /** Par deux chiffres, comme en France ; un numéro étranger garde son indicatif à part. */
    fun shown(n: String): String {
        val code = if (n.startsWith("+")) code(n) else null
        return when {
            code != null -> "+$code " + n.drop(code.length + 1).chunked(3).joinToString(" ")
            n.length == 4 -> n.chunked(2).joinToString(" ")
            n.length == 6 -> n.take(3) + " " + n.drop(3)
            else -> spaced(n)
        }.trim()
    }

    /** Débuts réservés aux systèmes automatisés d'appels, en métropole puis outre-mer. */
    private val AUTOMATIC = Regex("0(?:16[23]|27[01]|37[78]|42[45]|56[89]|94[89]|268[89]|598[789]|947[5-9])\\d+")

    private const val NO_MESSAGE = "Il n'a pas laissé de message ? Ne le rappelle pas : si c'est important, on te recontactera."
    private const val FAKE = "Le numéro affiché peut être faux. Ta banque ou une administration ne te demandera jamais un code au téléphone."
    private const val EXPENSIVE = "80 centimes la minute ou 3 euros l'appel"
    private const val CAREFUL = "Ne le rappelle pas si tu ne sais pas qui c'est."
    private const val CHECK = "Vérifie son prix avant d'appeler."
    private const val DIRECTORY = "L'annuaire officiel dit à quel service il appartient."

    private fun info(n: String, kind: Kind, title: String, why: String, vararg tips: String) = Info(kind, shown(n), title, why, tips.toList())

    /** Ce que l'on sait de [number]. [contact] : le nom sous lequel il est enregistré dans le téléphone. */
    fun about(number: String, contact: String? = null): Info {
        val n = digits(number)
        return when {
            contact != null -> info(n, Kind.CONTACT, "C'est $contact", "Ce numéro est dans tes contacts.")
            n in EMERGENCY -> info(n, Kind.EMERGENCY, "Un numéro d'urgence : ${EMERGENCY[n]}", "L'appel est gratuit.")
            n.startsWith("+") -> foreign(n)
            n.length == 10 && n.startsWith("0") -> national(n)
            else -> short(n)
        }
    }

    private fun national(n: String): Info {
        val place = OVERSEAS.keys.firstOrNull { n.startsWith(it) }
        return when {
            AUTOMATIC.matches(n) -> info(
                n, Kind.AUTOMATIC, "Sans doute du démarchage",
                // Outre-mer, ces débuts comptent cinq chiffres
                "Les numéros qui commencent par ${if (n.take(4) in setOf("0268", "0598", "0947")) n.take(5) else start(n)} sont réservés aux appels automatiques : publicité, sondage, service client.",
                "Tu peux l'ignorer et le bloquer.", "Depuis août 2026, le démarchage par téléphone est interdit si tu n'as pas donné ton accord.", FAKE
            )
            place != null -> info(n, Kind.OVERSEAS, "Un téléphone ${if (n[1] == '6') "portable" else "fixe"} ${OVERSEAS[place]}", "Ça se voit à ses premiers chiffres, ${start(n)}.", NO_MESSAGE, FAKE)
            n.startsWith("0700") -> info(n, Kind.MACHINE, "Un objet connecté", "Les numéros qui commencent par 07 00 servent aux machines : alarme, voiture, compteur.")
            n[1] == '6' || n[1] == '7' ->
                info(n, Kind.MOBILE, "Un téléphone portable français", "Aucun annuaire ne donne le nom de tous les portables : un numéro n'y est que si son propriétaire l'a demandé.", NO_MESSAGE, FAKE)
            n[1] == '9' -> info(n, Kind.BOX, "Une box internet ou une entreprise", "Les numéros en 09 ne sont rattachés à aucune région.", NO_MESSAGE, FAKE)
            n[1] == '8' -> service(n)
            n[1] in REGIONS -> info(n, Kind.FIXED, "Un téléphone fixe", "Les numéros en 0${n[1]} viennent à l'origine ${REGIONS[n[1]]}, mais servent partout en France depuis 2023.", NO_MESSAGE, FAKE)
            else -> unknown(n)
        }
    }

    /** « 01 62 » */
    private fun start(n: String) = n.take(4).chunked(2).joinToString(" ")

    /** Les 08 : de l'appel gratuit au plus cher. */
    private fun service(n: String): Info = when {
        n < "0806" -> info(n, Kind.FREE, "Un numéro vert, gratuit", "C'est celui d'une entreprise ou d'une administration.", DIRECTORY)
        n < "0810" -> info(n, Kind.NORMAL, "Un numéro de service, au prix d'un appel normal", "Les numéros de 08 06 à 08 09 ne sont pas surtaxés.", DIRECTORY)
        n < "0820" -> info(n, Kind.PAID, "Un numéro surtaxé", "L'appeler coûte jusqu'à 6 centimes la minute ou 15 centimes l'appel, en plus du prix de l'appel.", CAREFUL, DIRECTORY)
        n < "0830" -> info(n, Kind.PAID, "Un numéro surtaxé", "L'appeler coûte jusqu'à 20 centimes la minute ou 50 centimes l'appel, en plus du prix de l'appel.", CAREFUL, DIRECTORY)
        n < "0890" -> info(n, Kind.NORMAL, "Un numéro de service", "Les numéros en 08 sont ceux d'entreprises ou d'administrations.", CAREFUL, DIRECTORY)
        else -> info(n, Kind.PAID, "Un numéro surtaxé, parmi les plus chers", "L'appeler coûte jusqu'à $EXPENSIVE, en plus du prix de l'appel.", CAREFUL, DIRECTORY)
    }

    private fun short(n: String): Info = when {
        Regex("3[01]\\d\\d").matches(n) -> info(n, Kind.SHORT_FREE, "Un numéro court, gratuit", "Les numéros en 30 et en 31 sont ceux de services gratuits.", DIRECTORY)
        Regex("3\\d{3}").matches(n) -> info(n, Kind.SHORT, "Un numéro court, celui d'un service", "L'appeler peut coûter jusqu'à $EXPENSIVE.", CHECK, DIRECTORY)
        Regex("10\\d\\d").matches(n) -> info(n, Kind.OPERATOR, "Le service client d'un opérateur", "Les numéros en 10 sont ceux des opérateurs de téléphone.")
        Regex("118\\d{3}").matches(n) -> info(n, Kind.DIRECTORY, "Un service de renseignements", "L'appeler peut coûter jusqu'à $EXPENSIVE.", CHECK, DIRECTORY)
        n == REPORT_SMS -> info(n, Kind.OPERATOR, "Le service qui reçoit les signalements", "C'est au 33700 que l'on signale les SMS et les appels indésirables.")
        Regex("[2-8]\\d{4}").matches(n) -> info(n, Kind.SMS, "Un numéro court pour SMS", "Des entreprises s'en servent pour leurs messages : code, livraison, alerte.", "Y répondre peut être payant.", DIRECTORY)
        else -> unknown(n)
    }

    private fun unknown(n: String) = info(n, Kind.UNKNOWN, "Je ne reconnais pas ce numéro", "Vérifie qu'il ne manque pas un chiffre : un numéro français en compte dix.")

    private fun foreign(n: String): Info {
        val code = code(n)?.takeIf { it != "33" } ?: return unknown(n)
        val country = country(code) ?: return info(n, Kind.FOREIGN, "Un numéro international", "Son indicatif, +$code, n'est celui d'aucun pays en particulier.", ABROAD, FAKE)
        return info(n, Kind.FOREIGN, "Un numéro étranger : $country", "Ça se voit à son indicatif, +$code.", ABROAD, FAKE)
    }

    private const val ABROAD = "Tu n'attends pas d'appel de là-bas ? Ne rappelle pas : l'appel peut coûter cher."

    /** Le pays de cet indicatif, en français. */
    fun country(code: String): String? = when (code) {
        "1" -> "États-Unis, Canada ou Caraïbes"
        "7" -> "Russie ou Kazakhstan"
        "33" -> "France"
        else -> CODES[code]?.let { Locale.Builder().setRegion(it).build().getDisplayCountry(Locale.FRENCH) }
    }

    /** L'indicatif au début de [n] (« +44… »). Aucun n'est le début d'un autre. */
    private fun code(n: String): String? = n.removePrefix("+").let { d ->
        when {
            d.isEmpty() -> null
            d[0] == '1' || d[0] == '7' -> d.take(1)
            else -> (2..3).map { d.take(it) }.firstOrNull { it in CODES || it in NOWHERE }
        }
    }

    private val REGIONS = mapOf('1' to "d'Île-de-France", '2' to "du Nord-Ouest", '3' to "du Nord-Est", '4' to "du Sud-Est", '5' to "du Sud-Ouest")

    private val OVERSEAS = mapOf(
        "0262" to "de La Réunion", "0263" to "de La Réunion", "0692" to "de La Réunion", "0693" to "de La Réunion", "0269" to "de Mayotte", "0639" to "de Mayotte",
        "0590" to "de Guadeloupe", "0690" to "de Guadeloupe", "0691" to "de Guadeloupe", "0594" to "de Guyane", "0694" to "de Guyane",
        "0596" to "de Martinique", "0696" to "de Martinique", "0697" to "de Martinique", "0508" to "de Saint-Pierre-et-Miquelon"
    )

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
