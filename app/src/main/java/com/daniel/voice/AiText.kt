package com.daniel.voice

import android.content.Context

/** Question texte simple avec l'aiguillage mixte (local pour le sensible, Gemini, puis IA payante). */
object AiText {
    /** null si aucune IA n'est utilisable pour cet usage. */
    fun ready(ctx: Context, usage: String = "chat"): Boolean = AiRouter.anyReady(ctx, usage)

    /** Appel bloquant (à faire hors du fil principal). [json] = réponse JSON attendue. */
    fun ask(ctx: Context, system: String, prompt: String, usage: String = "chat", json: Boolean = false): String {
        val sensitive = AiRouter.isSensitive(ctx, prompt)
        val engines = AiRouter.order(ctx, sensitive, needVision = false, usage = usage)
        if (engines.isEmpty()) throw IllegalStateException(
            if (sensitive) AiRouter.sensitiveBlockedMessage(ctx) else "Aucune IA n'est configurée."
        )
        val prefs = Prefs(ctx)
        var last: Exception? = null
        for (e in engines) {
            try {
                return (if (e.local) LocalAi.generate(ctx, system, prompt, null)
                else CloudAi.ask(prefs, e.id, system, prompt, null, json)).trim()
            } catch (ex: Exception) {
                last = ex
            }
        }
        throw last ?: IllegalStateException("Aucune IA n'a répondu.")
    }
}
