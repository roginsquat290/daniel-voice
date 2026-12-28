package com.daniel.voice

import android.content.Context

/** Question texte simple avec l'aiguillage mixte (local pour le sensible, Gemini, puis IA payante). */
object AiText {
    /** Tests : tient le rôle de l'IA choisie (reçoit la consigne et la demande). */
    internal var brain: ((String, String) -> String)? = null

    /** null si aucune IA n'est utilisable pour cet usage. */
    fun ready(ctx: Context, usage: String = "chat"): Boolean = AiRouter.anyReady(ctx, usage)

    /** L'IA qui recevrait cette demande, pour le dire avant de l'envoyer. */
    fun first(ctx: Context, prompt: String, usage: String = "chat", agreed: Boolean = false): AiRouter.Engine? =
        AiRouter.order(ctx, !agreed && AiRouter.isSensitive(ctx, prompt), needVision = false, usage = usage).firstOrNull()

    /**
     * Appel bloquant (à faire hors du fil principal). [json] = réponse JSON attendue.
     * [agreed] : la personne vient d'accepter que ce texte sensible parte vers une IA en ligne.
     */
    fun ask(ctx: Context, system: String, prompt: String, usage: String = "chat", json: Boolean = false, agreed: Boolean = false): String {
        val sensitive = !agreed && AiRouter.isSensitive(ctx, prompt)
        val engines = AiRouter.order(ctx, sensitive, needVision = false, usage = usage)
        if (engines.isEmpty()) throw IllegalStateException(
            if (sensitive) AiRouter.sensitiveBlockedMessage(ctx) else "Aucune IA n'est configurée."
        )
        val prefs = Prefs(ctx)
        var last: Exception? = null
        for (e in engines) {
            try {
                return (brain?.invoke(system, prompt) ?: if (e.local) LocalAi.generate(ctx, system, prompt, null)
                else CloudAi.ask(prefs, e.id, system, prompt, null, json)).trim()
            } catch (ex: Exception) {
                last = ex
            }
        }
        throw last ?: IllegalStateException("Aucune IA n'a répondu.")
    }
}
