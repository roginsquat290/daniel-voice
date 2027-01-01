package com.pasapasdev.guidage

import android.content.Context
import android.content.res.Configuration

/** Comment Guidâge s'affiche : dans sa langue et, avec les grandes lettres, plus gros que le réglage d'Android. */
object Letters {
    const val BIG = 1.35f
    /** Au-delà, un bouton ne tiendrait plus sur un petit écran. */
    private const val MOST = 2f

    /** Ce qui change dans la configuration d'un écran, ou null si rien ne change : la taille des lettres, la langue et le sens de lecture. */
    fun override(ctx: Context): Configuration? {
        val now = ctx.resources.configuration
        val big = Prefs(ctx).bigLetters
        val moved = now.locales.get(0)?.language != Lang.locale.language
        if (!big && !moved) return null
        return Configuration().apply {
            if (big) fontScale = (now.fontScale * BIG).coerceAtMost(maxOf(MOST, now.fontScale))
            // Le sens de lecture suit la langue
            if (moved) setLocale(Lang.locale)
        }
    }

    /** Pour ce que Guidâge pose par-dessus les autres applis. */
    fun on(ctx: Context): Context = override(ctx)?.let { ctx.createConfigurationContext(it) } ?: ctx
}
