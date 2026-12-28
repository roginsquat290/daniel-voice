package com.daniel.voice

import android.os.SystemClock
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicLong

/**
 * Ce que Daniel vient de dire, pour l'afficher aussi dans ses écrans : tout le monde n'entend pas, tout le monde ne parle pas,
 * et « il n'y a plus de son » se règle mieux avec une réponse écrite.
 */
object Replies {

    /**
     * [waiting] : Daniel attend une réponse. [choices] : celles à toucher ; vide, elle s'écrit.
     * [question] : la question d'une tâche ([Questions]) à laquelle on répond, 0 pour une simple suite de conversation.
     */
    data class Reply(
        val id: Long, val text: String, val detail: String = "", val waiting: Boolean = false, val choices: List<String> = emptyList(),
        val question: Long = 0L, val at: Long = SystemClock.uptimeMillis(),
        /** Écrit par une IA : la réponse peut être signalée. */
        val ai: Boolean = false,
        /** Au-dessus de la question, la mission qui l'attend ; en dessous, ce qui se passe sans réponse. */
        val head: String = "", val hint: String = ""
    )

    @Volatile
    var current: Reply? = null
        private set

    /** Un écran de Daniel affiche les réponses en ce moment. */
    val onScreen: Boolean get() = watchers.isNotEmpty()

    private val ids = AtomicLong()
    private val watchers = CopyOnWriteArraySet<(Reply?) -> Unit>()

    /** Prévenu (sur n'importe quel fil) à chaque réponse, et avec null quand il n'y a plus rien à montrer. */
    fun watch(w: (Reply?) -> Unit) { watchers.add(w) }
    fun unwatch(w: (Reply?) -> Unit) { watchers.remove(w) }

    fun say(text: String) { if (text.isNotBlank()) set(Reply(ids.incrementAndGet(), text, ai = text == aiAnswer)) }

    /** La dernière phrase venue d'une IA, notée juste avant d'être dite. */
    @Volatile
    var aiAnswer: String? = null
        private set
    fun fromAi(text: String): String { aiAnswer = text; return text }

    /** Une question qui attend la suite : « oui » et « non » se touchent, le reste s'écrit. */
    fun ask(text: String) =
        set(Reply(ids.incrementAndGet(), text, waiting = true, choices = if (ConsentGuard.isYesNo(text)) Questions.YES_NO else emptyList()))

    fun ask(q: Questions.Question) = set(Reply(
        ids.incrementAndGet(), q.text, q.detail, waiting = true, choices = q.choices, question = q.id,
        // « … Je te montre où toucher ? » : ce qui précède la question peut venir d'une IA
        ai = aiAnswer?.let { it.isNotEmpty() && q.text.startsWith(it) } == true, head = q.reminder, hint = q.hint(VoiceService.isRunning)
    ))

    /** La question n'attend plus de réponse. */
    fun answered() { if (current?.waiting == true) set(null) }

    fun dismiss() = set(null)

    /** À montrer en revenant dans l'appli : une question ouverte, ou une réponse récente. */
    fun recent(): Reply? = current?.takeIf { it.waiting || SystemClock.uptimeMillis() - it.at < RECENT_MS }

    private fun set(r: Reply?) {
        current = r
        watchers.forEach { try { it(r) } catch (_: Exception) {} }
    }

    private const val RECENT_MS = 3 * 60_000L
}
