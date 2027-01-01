package com.daniel.voice

/**
 * Ce que Guidoigt demande à l'IA quand on lui pose une question, et la lecture de sa réponse : quelques phrases à dire, puis les étapes à
 * lire. L'IA reçoit ce que Guidoigt sait de sûr, pour ne pas inventer un bouton ou un prix. Logique pure, sans Android ni réseau
 * (AnswerTextTest).
 */
class AnswerText private constructor(
    /** L'essentiel, tel que Guidoigt le dit. */
    val said: String,
    /** Toute la réponse, telle qu'elle s'affiche. */
    val lines: List<Line>,
    /** [said] ne changera plus, même si la suite s'écrit encore. */
    val complete: Boolean
) {
    /** [mark] : « 1. » devant une étape, sinon vide. [first] : l'essentiel, avant les étapes. */
    class Line(val mark: String, val text: String, val first: Boolean) {
        val shown: String get() = mark + text
    }

    /** Toute la réponse, à lire à voix haute : les numéros des étapes ne se disent pas. */
    val whole: String get() = lines.joinToString("\n\n") { it.text }

    companion object {
        private val WHO: String get() = ai("Tu es Guidoigt, une application française qui montre comment se servir de son téléphone", "You are Guidoigt, an app that shows people how to use their phone")
        private val PLAIN: String get() = ai("Ni titre, ni gras, ni emoji, ni adresse de site.", "No headings, no bold, no emoji, no web addresses. Always answer in English, in simple everyday words.")
        private val SURE: String get() = ai(
            "Voici ce que tu sais de sûr, d'après les aides officielles. Prends ce qui répond à la question. N'invente ni bouton, ni chiffre, ni prix.",
            "Here is what you know for certain, from the official help pages. Use what answers the question. Never make up a button, a figure or a price."
        )
        /** Les boutons du téléphone ne sont pas toujours dans la langue de la réponse. */
        private val NAMES: String get() = ai("Donne le nom exact des boutons, tels qu'ils sont écrits sur un téléphone réglé en ${Lang.buttons}.", "Give the exact names of the buttons, as written on a phone set to ${Lang.buttons}.")

        /** La question porte sur le téléphone. [facts] : ce que Guidoigt en sait. [read] : la réponse s'affiche, les étapes peuvent s'écrire. */
        fun aboutPhone(phone: String, facts: String, read: Boolean): String = WHO +
            ai(", dans un téléphone Android de marque $phone. Réponds à la question en tutoyant l'utilisateur.\n", ", on an Android phone made by $phone. Answer the user's question.\n") +
            (if (read) ai("Commence par l'essentiel, en deux ou trois phrases courtes, faciles à écouter.\n" +
                "S'il y a plusieurs gestes à faire, écris ensuite les étapes, huit au plus, une par ligne : « 1. … », « 2. … ». ",
                "Start with the key point, in two or three short sentences that are easy to listen to.\nIf there are several things to do, then write the steps, eight at most, one per line: “1. …”, “2. …”. ")
            else ai("Dis les gestes à faire, dans l'ordre, en trois ou quatre phrases courtes, faciles à écouter, sans liste. ", "Say what to do, in order, in three or four short sentences that are easy to listen to, without a list. ")) +
            "$NAMES\n$PLAIN\n\n$SURE\n$facts"

        /** « À qui est ce numéro ? » [facts] : ce que disent ses premiers chiffres. */
        fun aboutNumber(facts: String): String = WHO + ai(
            ". L'utilisateur te demande à qui est un numéro de téléphone. Tutoie-le.\nRéponds en trois ou quatre phrases courtes, faciles à écouter, sans liste : ce que l'on sait de ce numéro, puis quoi faire.",
            ". The user asks whose phone number this is.\nAnswer in three or four short sentences that are easy to listen to, without a list: what is known about this number, then what to do."
        ) + " $PLAIN\n\n$SURE\n$facts"

        /** Une question libre, dont Guidoigt ne sait rien de sûr. */
        fun free(phone: String): String = WHO + ai(
            ", dans un téléphone Android de marque $phone, réglé en ${Lang.buttons}. Réponds à la question en tutoyant l'utilisateur.\n" +
                "Commence par l'essentiel, en deux ou trois phrases courtes. S'il y a plusieurs gestes à faire, écris ensuite les étapes, huit au plus, une par ligne : « 1. … », « 2. … ».\n" +
                "$PLAIN Si tu n'es pas certain d'un bouton, d'un chiffre ou d'un prix, dis-le au lieu de l'inventer.",
            ", on an Android phone made by $phone and set to ${Lang.buttons}. Answer the user's question.\n" +
                "Start with the key point, in two or three short sentences. If there are several things to do, then write the steps, eight at most, one per line: “1. …”, “2. …”.\n" +
                "$PLAIN If you are not certain of a button, a figure or a price, say so instead of making it up."
        )

        fun facts(a: ReadyAnswers.Answer, buttons: List<ReadyAnswers.Button> = a.buttons): String = buildString {
            append(a.said)
            a.parts.forEach { p -> append('\n').append(p.title).append(" : ").append(p.steps.joinToString(" ")) }
            if (a.good.isNotEmpty()) append(ai("\nBon à savoir : ", "\nGood to know: ")).append(a.good.joinToString(" "))
            if (a.key == ReadyAnswers.HIDDEN) append(ai("\nSous ta réponse, un champ prépare l'appel masqué : il suffit d'y écrire le numéro.", "\nBelow your answer, a field prepares the hidden call: the user only has to write the number there."))
            if (buttons.isNotEmpty()) append(ai("\nSous ta réponse, à toucher : ", "\nBelow your answer, buttons to tap: ")).append(buttons.joinToString(", ") { "« ${it.label} »" }).append('.')
        }

        /** Le numéro d'une personne n'y est pas : l'IA ne le connaît pas, et n'a pas à le recevoir. Celui d'un service, elle peut savoir lequel. */
        fun facts(v: UnknownNumber.Info): String = buildString {
            append(v.title).append(". ").append(v.why)
            if (v.tips.isNotEmpty()) append(ai("\nConseils : ", "\nAdvice: ")).append(v.tips.joinToString(" "))
            append('\n').append(
                if (v.kind.named) ai(
                    "C'est le ${v.number}. Si tu es certain du service ${if (UnknownNumber.home) "français " else ""}qui l'utilise, dis son nom." + if (UnknownNumber.home) " Sinon, dis que l'annuaire officiel le donne." else "",
                    "It is ${v.number}, in ${Lang.inCountry}. If you are certain which service uses it, say its name." + if (UnknownNumber.home) " Otherwise, say that the official directory gives it." else " Otherwise, do not guess."
                ) else ai(
                    "Tu n'as pas reçu le numéro et personne n'a la liste de tous les noms : dis-le, et ne propose aucun nom.",
                    "You were not given the number, and nobody has a list of every name: say so, and do not suggest any name."
                )
            )
        }

        fun facts(steps: List<GuideStep>): String = GuideText.onPaper(steps).mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("\n")

        private val STEP = Regex("^(?:(\\d{1,2})\\s?[.)]|[-•–*])\\s+(.+)$")
        /** Une étape dont le texte n'est pas encore arrivé. */
        private val BARE = Regex("^(?:\\d{1,2}\\s?[.)]?|[-•–*]+)$")
        private val HEADING = Regex("^#{1,6}\\s+")
        /** « **Paramètres** » perd ses marques. Un code comme *#06# reste entier. */
        private val MARKS = Regex("\\*\\*|__|`")

        /** Lit une réponse, même si l'IA n'a pas fini de l'écrire. */
        fun read(raw: String): AnswerText {
            val lines = ArrayList<Line>()
            var first = true
            for (line in raw.lines()) {
                val t = line.filter { c -> !c.isSurrogate() && Character.getType(c).toByte() != Character.OTHER_SYMBOL && c != '\uFE0F' && c != '\u200D' }
                    .replace(MARKS, "").replace(Regex("[ \\t]+"), " ").trim().replace(HEADING, "")
                if (t.isEmpty() || BARE.matches(t)) continue
                val step = STEP.find(t)?.groupValues
                if (step != null) first = false
                lines.add(Line(if (step == null) "" else if (step[1].isEmpty()) "• " else step[1] + ". ", step?.get(2) ?: t, first))
            }
            // « Avec les boutons : » présente les étapes : c'est à lire, pas à dire
            val spoken = lines.filter { it.first && (first || !it.text.endsWith(':')) }.joinToString(" ") { sentence(it.text) }
            return AnswerText(spoken.ifEmpty { lines.joinToString(" ") { sentence(it.text) } }, lines, complete = !first && spoken.isNotEmpty())
        }

        private fun sentence(t: String) = if (t.last() in TextUtil.ENDS) t else "$t."
    }
}
