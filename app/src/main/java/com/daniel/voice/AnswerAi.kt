package com.daniel.voice

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.concurrent.CopyOnWriteArraySet

/**
 * L'IA répond aux questions sur le téléphone : « comment faire une capture d'écran ? », « à qui est ce numéro ? ». Une question ne part
 * qu'une fois, qu'elle soit dite, écrite ou touchée : la voix et l'écran suivent la même réponse pendant qu'elle s'écrit. Sans IA, ou si
 * aucune ne répond, Daniel a sa réponse de secours ([ReadyAnswers], [UnknownNumber]).
 *
 * Tout se passe sur le fil principal, sauf la conversation avec l'IA.
 */
object AnswerAi {

    const val THINKING = "Je réfléchis…"
    const val STILL = "Je réfléchis encore, un instant."
    const val FAILED = "L'IA n'a pas répondu."

    /** Ce qui part : la question, et la consigne avec ce que Daniel sait de sûr. */
    data class Ask(val prompt: String, val system: String)

    enum class State {
        /** La question est partie. */
        WAITING,
        /** La réponse s'écrit. */
        WRITING,
        DONE,
        /** Aucune IA n'a répondu, ou la réponse s'est arrêtée en route. */
        FAILED,
        /** Pas d'IA pour cette question. */
        NONE,
        /** Plus personne ne l'attendait. */
        STOPPED
    }

    class Talk internal constructor(val ask: Ask) {
        internal val raw = StringBuilder()
        internal val followers = CopyOnWriteArraySet<(Talk) -> Unit>()
        internal var relay: AiRelay<String>? = null
        internal var endedAt = 0L

        var state = State.WAITING
            internal set
        var text = AnswerText.read("")
            internal set
        /** L'IA qui répond. */
        var by: AiRouter.Engine? = null
            internal set
        /** Pourquoi aucune n'a répondu. */
        var error: String? = null
            internal set

        val over: Boolean get() = state > State.WRITING
        val missing: Boolean get() = state == State.FAILED || state == State.NONE
        /** Ce qui se dit est entier : la voix commence, même si les étapes s'écrivent encore. */
        val sayable: Boolean get() = state == State.DONE || state == State.WRITING && text.complete
        /** « Gemini », « l'IA du téléphone ». */
        val author: String get() = by?.let { if (it.local) "l'IA du téléphone" else it.label.substringBefore(" (") } ?: "l'IA"
    }

    private val main = Handler(Looper.getMainLooper())
    private var last: Talk? = null

    /** Tests : tient le rôle des IA et du réseau, morceau par morceau. Rien ne reste d'un essai à l'autre. */
    internal var wire: ((Ask, AiRelay.Racer, CloudAi.Call, (String) -> Unit) -> Unit)? = null
        set(v) { field = v; last = null }

    // ------------------------------------------------------------------ ce qui part

    /** Une question que Daniel reconnaît. [raw] : telle qu'elle est posée. */
    fun about(ctx: Context, raw: String, a: ReadyAnswers.Answer) =
        ask(raw, AnswerText.aboutPhone(Build.MANUFACTURER, AnswerText.facts(a, AnswerActivity.buttons(ctx, a)), read = true))

    /** Un chemin que Daniel connaît. [read] : la réponse s'affiche en entier ; sinon elle est seulement dite. */
    fun about(goal: String, steps: List<GuideStep>, read: Boolean) =
        ask("Comment ${goal.replaceFirstChar { it.lowercaseChar() }} ?", AnswerText.aboutPhone(Build.MANUFACTURER, AnswerText.facts(steps), read))

    /** Le numéro d'une personne n'a pas à partir : « comment envoyer un SMS au 06… ? » se passe de lui. */
    private fun ask(prompt: String, system: String) = Ask(UnknownNumber.hide(prompt), UnknownNumber.hide(system))

    /** Un numéro. Null s'il n'y a rien à expliquer : un contact, les secours, un chiffre qui manque. */
    fun about(v: UnknownNumber.Info): Ask? = if (!v.kind.explained) null else
        Ask(if (v.kind.named) "À qui est le ${v.number} ?" else ReadyAnswers.question(ReadyAnswers.NUMBER), AnswerText.aboutNumber(AnswerText.facts(v)))

    private fun engines(ctx: Context, ask: Ask) = AiRouter.order(ctx, AiRouter.isSensitive(ctx, ask.prompt), needVision = false, usage = "chat")

    /** Une IA peut répondre à cette question. */
    fun ready(ctx: Context, ask: Ask): Boolean = engines(ctx, ask).isNotEmpty()

    // ------------------------------------------------------------------ suivre la réponse

    /**
     * Pose la question, ou rejoint la réponse si elle est déjà demandée. [follower] reçoit aussitôt où elle en est, puis chaque
     * changement. [again] : la reposer.
     */
    fun follow(ctx: Context, ask: Ask, again: Boolean = false, follower: (Talk) -> Unit): Talk {
        val t = last?.takeIf { !again && it.ask == ask && fresh(it) } ?: begin(ctx.applicationContext, ask)
        t.followers.add(follower)
        follower(t)
        return t
    }

    /** [follower] n'attend plus rien. S'il était le dernier et que rien n'est écrit, l'IA s'arrête, sauf si l'écran ne fait que tourner ([keep]). */
    fun leave(t: Talk, keep: Boolean = false, follower: (Talk) -> Unit) {
        t.followers.remove(follower)
        if (!keep && t.followers.isEmpty() && t.state == State.WAITING) end(t, State.STOPPED)
    }

    /** L'écran qui s'ouvre après la voix trouve la même réponse, ou le même échec. */
    private fun fresh(t: Talk) = when (t.state) {
        State.WAITING, State.WRITING -> true
        State.DONE -> now() - t.endedAt < KEEP_MS
        State.FAILED -> now() - t.endedAt < SAME_MS
        State.NONE, State.STOPPED -> false
    }

    private fun begin(ctx: Context, ask: Ask): Talk {
        // Une seule réponse à la fois : l'IA du téléphone ne sait pas en écrire deux
        last?.takeIf { !it.over }?.let { end(it, State.STOPPED) }
        val t = Talk(ask).also { last = it }
        val engines = engines(ctx, ask)
        if (engines.isEmpty()) { end(t, State.NONE); return t }
        val patience = if (engines.any { it.local }) LOCAL_PATIENCE_MS else PATIENCE_MS
        val giveUp = Runnable { if (!t.over) end(t, State.FAILED, "elle met trop de temps") }
        val relay = AiRelay<String>(
            if (AiText.brain != null) listOf(AiRelay.Racer(engines.first(), "", 0)) else AiRelay.racers(engines, Prefs(ctx).aiModel),
            talk = { me, call, give -> talk(ctx, ask, me, call, give) },
            take = { me, piece ->
                main.post {
                    if (t.over) return@post
                    main.removeCallbacks(giveUp); main.postDelayed(giveUp, patience)
                    t.raw.append(piece); t.by = me.engine; t.text = AnswerText.read(t.raw.toString())
                    if (t.text.said.isNotEmpty()) { t.state = State.WRITING; tell(t) }
                }
            },
            over = { why ->
                main.post {
                    main.removeCallbacks(giveUp)
                    if (!t.over) end(t, if (why == null && t.text.said.isNotEmpty()) State.DONE else State.FAILED, why)
                }
            }
        )
        t.relay = relay
        main.postDelayed(giveUp, patience)
        Thread(relay, "daniel-reponse").start()
        return t
    }

    private fun talk(ctx: Context, ask: Ask, me: AiRelay.Racer, call: CloudAi.Call, give: (String) -> Boolean) {
        // Un morceau vide n'est pas le début d'une réponse
        val take = { piece: String -> if (piece.isNotEmpty() && !give(piece)) call.cancel() }
        wire?.let { it(ask, me, call, take); return }
        AiText.brain?.let { take(it(ask.system, ask.prompt)); return }
        val engine = me.engine ?: return
        if (engine.local) LocalAi.stream(ctx, ask.system, ask.prompt, null, call, take)
        else CloudAi.stream(Prefs(ctx), engine.id, ask.system, ask.prompt, null, call, me.model.ifEmpty { Prefs(ctx).aiModel }, json = false, onText = take)
    }

    private fun end(t: Talk, state: State, why: String? = null) {
        t.state = state
        t.error = why
        t.endedAt = now()
        t.relay?.abandon()
        tell(t)
    }

    private fun tell(t: Talk) = t.followers.forEach { it(t) }

    private fun now() = SystemClock.uptimeMillis()

    /** Rien de nouveau depuis ce temps-là : la réponse de secours vaut mieux que l'attente. L'IA du téléphone doit d'abord se charger. */
    private const val PATIENCE_MS = 12_000L
    private const val LOCAL_PATIENCE_MS = 90_000L
    /** La même question, reposée peu après, retrouve sa réponse. */
    private const val KEEP_MS = 10 * 60_000L
    private const val SAME_MS = 5_000L
}
