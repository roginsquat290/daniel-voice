package com.pasapasdev.guidage

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.LocaleSpan
import java.util.Locale

/** Choisir la langue de Guidâge. Chacune est écrite dans la sienne : on la reconnaît sans savoir lire les autres. Celle du téléphone est en haut. */
class LanguageActivity : AppScreen() {

    companion object {
        fun intent(ctx: Context): Intent = Intent(ctx, LanguageActivity::class.java)
    }

    /** Rien ne couvre la liste tant que la personne ne lit peut-être pas ce qui est écrit. */
    override fun tour() = if (Lang.unsure() && prefs.tongue.isEmpty()) null else Tour.LANGUAGE

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen()
        topBar(tr("Choisis ta langue"), help = true)
        para(tr("Je te parle dans cette langue. Les boutons de tes applis, eux, gardent celle de ton téléphone."), 17f)
        val first = Lang.usual()
        for (t in listOf(first) + (Lang.ALL - first)) {
            val mine = t === Lang.now
            // Le lecteur d'écran prononce chaque nom dans sa langue
            val name = SpannableString(t.name).apply { setSpan(LocaleSpan(Locale.forLanguageTag(t.tag)), 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE) }
            button("", primary = mine) { Lang.choose(this, t); finish() }.icon(if (mine) R.drawable.ic_check else 0).apply { text = name; big(); tag = "langue:${t.code}" }
        }
    }
}
