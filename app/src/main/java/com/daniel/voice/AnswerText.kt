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
        private const val WHO = "Tu es Guidoigt, une application française qui montre comment se servir de son téléphone"
        private const val PLAIN = "Ni titre, ni gras, ni emoji, ni adresse de site."
        private const val SURE = "Voici ce que tu sais de sûr, d'après les aides officielles. Prends ce qui répond à la question. N'invente ni bouton, ni chiffre, ni prix."

        /** La question porte sur le téléphone. [facts] : ce que Guidoigt en sait. [read] : la réponse s'affiche, les étapes peuvent s'écrire. */
        fun aboutPhone(phone: String, facts: String, read: Boolean): String = "$WHO, dans un téléphone Android de marque $phone. Réponds à la question en tutoyant l'utilisateur.\n" +
            (if (read) "Commence par l'essentiel, en deux ou trois phrases courtes, faciles à écouter.\n" +
                "S'il y a plusieurs gestes à faire, écris ensuite les étapes, huit au plus, une par ligne : « 1. … », « 2. … ». Donne le nom exact des boutons.\n"
            else "Dis les gestes à faire, dans l'ordre, en trois ou quatre phrases courtes, faciles à écouter, sans liste. Donne le nom exact des boutons.\n") +
            "$PLAIN\n\n$SURE\n$facts"

        /** « À qui est ce numéro ? » [facts] : ce que disent ses premiers chiffres. */
        fun aboutNumber(facts: String): String = "$WHO. L'utilisateur te demande à qui est un numéro de téléphone. Tutoie-le.\n" +
            "Réponds en trois ou quatre phrases courtes, faciles à écouter, sans liste : ce que l'on sait de ce numéro, puis quoi faire. $PLAIN\n\n$SURE\n$facts"

        /** Une question libre, dont Guidoigt ne sait rien de sûr. */
        fun free(phone: String): String = "$WHO, dans un téléphone Android de marque $phone. Réponds à la question en tutoyant l'utilisateur.\n" +
            "Commence par l'essentiel, en deux ou trois phrases courtes. S'il y a plusieurs gestes à faire, écris ensuite les étapes, huit au plus, une par ligne : « 1. … », « 2. … ».\n" +
            "$PLAIN Si tu n'es pas certain d'un bouton, d'un chiffre ou d'un prix, dis-le au lieu de l'inventer."

        fun facts(a: ReadyAnswers.Answer, buttons: List<ReadyAnswers.Button> = a.buttons): String = buildString {
            append(a.said)
            a.parts.forEach { p -> append('\n').append(p.title).append(" : ").append(p.steps.joinToString(" ")) }
            if (a.good.isNotEmpty()) append("\nBon à savoir : ").append(a.good.joinToString(" "))
            if (a.key == ReadyAnswers.HIDDEN) append("\nSous ta réponse, un champ prépare l'appel masqué : il suffit d'y écrire le numéro.")
            if (buttons.isNotEmpty()) append("\nSous ta réponse, à toucher : ").append(buttons.joinToString(", ") { "« ${it.label} »" }).append('.')
        }

        /** Le numéro d'une personne n'y est pas : l'IA ne le connaît pas, et n'a pas à le recevoir. Celui d'un service, elle peut savoir lequel. */
        fun facts(v: UnknownNumber.Info): String = buildString {
            append(v.title).append(". ").append(v.why)
            if (v.tips.isNotEmpty()) append("\nConseils : ").append(v.tips.joinToString(" "))
            append('\n').append(
                if (v.kind.named) "C'est le ${v.number}. Si tu es certain du service français qui l'utilise, dis son nom. Sinon, dis que l'annuaire officiel le donne."
                else "Tu n'as pas reçu le numéro et personne n'a la liste de tous les noms : dis-le, et ne propose aucun nom."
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

        private fun sentence(t: String) = if (t.last() in ".!?…:;,") t else "$t."
    }
}
