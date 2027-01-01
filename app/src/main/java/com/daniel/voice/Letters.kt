package com.daniel.voice

import android.content.Context
import android.content.res.Configuration

/** Les grandes lettres : tout ce que Guidoigt affiche grossit, en plus du réglage d'Android. */
object Letters {
    const val BIG = 1.35f
    /** Au-delà, un bouton ne tiendrait plus sur un petit écran. */
    private const val MOST = 2f

    /** Ce qui change dans la configuration d'un écran, ou null si rien ne change. */
    fun override(ctx: Context): Configuration? {
        if (!Prefs(ctx).bigLetters) return null
        val now = ctx.resources.configuration.fontScale
        return Configuration().apply { fontScale = (now * BIG).coerceAtMost(maxOf(MOST, now)) }
    }

    /** Pour ce que Guidoigt pose par-dessus les autres applis. */
    fun on(ctx: Context): Context = override(ctx)?.let { ctx.createConfigurationContext(it) } ?: ctx
}
