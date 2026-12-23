package com.daniel.voice

import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicLong

/**
 * La question que Daniel pose pendant une tâche (accord avant un envoi, choix entre deux créneaux) et sa réponse, d'où qu'elle
 * vienne : à la voix, par les boutons de la carte à l'écran, dans la notification, à l'écrit. La première réponse compte.
 * Une seule question à la fois : la tâche attend.
 */
object Questions {

    /**
     * [text] : la question, dite et affichée. [detail] : le texte complet concerné, affiché seulement.
     * [choices] : les réponses à toucher (« Oui », « Non » par défaut) ; vide = réponse libre.
     * [mission] : la mission qui attend cette réponse. Elle a pu être confiée il y a dix minutes : on le rappelle.
     */
    data class Question(val id: Long, val text: String, val detail: String = "", val choices: List<String> = YES_NO, val mission: String = "") {
        val yesNo: Boolean get() = choices == YES_NO

        /** Sous les boutons : les façons de répondre, et ce qui se passe si on ne répond pas. [voice] : Daniel écoute en ce moment. */
        fun hint(voice: Boolean): String =
            if (!yesNo) "" else (if (voice) "Tu peux aussi dire « oui » ou « non ». " else "") + "Sans réponse, je ne fais rien."

        /** Le rappel de la mission, à afficher au-dessus de la question. */
        val reminder: String get() = if (mission.isBlank()) "" else "Pour ta mission : ${mission.trim()}"

        /** Cette phrase répond-elle à la question ? (sinon c'est une autre demande) */
        fun accepts(said: String): Boolean = when {
            said.isBlank() -> false
            yesNo -> AiAgent.classifyAnswer(said) != AiAgent.Companion.Answer.OTHER
            choices.isEmpty() -> !Missions.isStatusRequest(AppCatalog.words(said))
            else -> choice(said) != null
        }

        /** Le choix désigné par [said] (« 14 heures », « le deuxième »), ou null. */
        fun choice(said: String): String? {
            val w = AppCatalog.words(said)
            choices.firstOrNull { AppCatalog.words(it) == w }?.let { return it }
            Regex("^(?:le |la |l )?(premiere?|deuxieme|seconde?|troisieme|quatrieme|derniere?)$").find(w)?.groupValues?.get(1)?.let { r ->
                val i = when {
                    r.startsWith("prem") -> 0
                    r.startsWith("deux") || r.startsWith("second") -> 1
                    r.startsWith("trois") -> 2
                    r.startsWith("quat") -> 3
                    else -> choices.size - 1
                }
                return choices.getOrNull(i)
            }
            return choices.filter { " ${AppCatalog.words(it)} ".contains(" $w ") || " $w ".contains(" ${AppCatalog.words(it)} ") }.singleOrNull()
        }
    }

    val YES_NO = listOf("Oui", "Non")

    @Volatile
    var current: Question? = null
        private set

    private var reply: ((String?) -> Unit)? = null
    private val ids = AtomicLong(System.currentTimeMillis())
    private val watchers = CopyOnWriteArraySet<(Question?) -> Unit>()

    /** Prévenu (sur n'importe quel fil) quand une question s'ouvre, et avec null quand elle se ferme. */
    fun watch(w: (Question?) -> Unit) { watchers.add(w) }
    fun unwatch(w: (Question?) -> Unit) { watchers.remove(w) }

    fun open(text: String, detail: String = "", choices: List<String> = YES_NO, mission: String = "", onReply: (String?) -> Unit): Question {
        val q = Question(ids.incrementAndGet(), text, detail, choices, mission)
        val before = synchronized(this) { reply.also { reply = onReply; current = q } }
        before?.invoke(null)
        tell(q)
        return q
    }

    /** false : cette question n'attend plus de réponse. */
    fun answer(id: Long, text: String?): Boolean {
        val r = synchronized(this) {
            if (current?.id != id) return false
            current = null
            reply.also { reply = null }
        }
        r?.invoke(text)
        tell(null)
        return true
    }

    /** Plus personne n'attend la réponse (délai passé, tâche arrêtée). */
    fun close(id: Long) { answer(id, null) }

    private fun tell(q: Question?) = watchers.forEach { try { it(q) } catch (_: Exception) {} }
}
