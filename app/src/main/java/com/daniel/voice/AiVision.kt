package com.daniel.voice

import android.content.Context

/**
 * Questions sur une image (caméra, page scannée) avec l'aiguillage mixte :
 * IA locale pour le sensible, Gemini pour le reste, IA payante en renfort.
 */
object AiVision {

    private const val SYSTEM = "Tu es Daniel, l'assistant vocal d'un téléphone. Tu regardes à travers la caméra arrière. " +
        "Réponds en français, en une à trois phrases courtes et naturelles, faites pour être lues à voix haute. " +
        "Ne décris jamais de détails sensibles sur des personnes (identité, santé, origine)."

    /** Premier moteur qui sera utilisé ("local", "gemini", "claude"…), ou null si aucune IA ne peut voir. */
    fun provider(ctx: Context, usage: String = "vision", sensitive: Boolean = false): String? =
        AiRouter.order(ctx, sensitive, needVision = true, usage = usage).firstOrNull()?.id

    fun unavailableMessage(ctx: Context): String =
        if (LocalAi.installed(ctx) != null)
            "Pour que je voie, il faut l'IA complète Gemma 4, ou une clé Gemini gratuite. L'IA légère ne voit pas les images."
        else "Pour que je voie, installe l'IA intégrée complète, ou ajoute une clé Gemini gratuite dans les réglages."

    /**
     * Appel bloquant. Essaie les IA dans l'ordre et passe à la suivante en cas d'échec.
     * [system] remplace la consigne par défaut (par exemple pour le scan vers PDF).
     */
    fun ask(
        ctx: Context, jpeg: ByteArray, question: String,
        usage: String = "vision", system: String = SYSTEM, sensitiveHint: String = ""
    ): String {
        val sensitive = AiRouter.isSensitive(ctx, question + "\n" + sensitiveHint)
        val engines = AiRouter.order(ctx, sensitive, needVision = true, usage = usage)
        if (engines.isEmpty()) throw IllegalStateException(
            if (sensitive && AiRouter.order(ctx, false, true, usage).isNotEmpty()) AiRouter.sensitiveBlockedMessage(ctx)
            else unavailableMessage(ctx)
        )
        val prefs = Prefs(ctx)
        var last: Exception? = null
        for (e in engines) {
            try {
                return (if (e.local) LocalAi.generate(ctx, system, question, jpeg)
                else CloudAi.ask(prefs, e.id, system, question, jpeg, json = false)).trim()
            } catch (ex: Exception) {
                last = ex
            }
        }
        throw last ?: IllegalStateException(unavailableMessage(ctx))
    }
}
