package com.pasapasdev.guidage

import android.content.Context
import android.content.res.Configuration
import android.graphics.Rect
import android.text.SpannableStringBuilder
import android.text.method.TransformationMethod
import android.view.View
import android.widget.TextView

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

/** À l'écran, un guillemet, un deux-points ou un point d'interrogation ne reste jamais seul au bout d'une ligne. Le texte lui-même ne change pas. */
fun <T : TextView> T.steady(): T = apply { transformationMethod = Steady }

private object Steady : TransformationMethod {
    private val LOOSE = Regex("(?<=«) | (?=[»:;?!])")

    override fun getTransformation(source: CharSequence, view: View?): CharSequence {
        if (!LOOSE.containsMatchIn(source)) return source
        return SpannableStringBuilder(source).apply { for (m in LOOSE.findAll(source)) replace(m.range.first, m.range.last + 1, "\u00A0") }
    }

    override fun onFocusChanged(view: View?, source: CharSequence?, focused: Boolean, direction: Int, previous: Rect?) = Unit
}
