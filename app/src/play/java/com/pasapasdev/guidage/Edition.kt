package com.pasapasdev.guidage

/** Édition « play », distribuée par Google Play, dont elle suit les règles. Le code partagé ne teste que ces constantes. */
object Edition {
    /** Édition publiée sur Google Play. */
    const val PLAY = true

    /** L'application cherche, télécharge et installe elle-même ses mises à jour (GitHub). */
    const val SELF_UPDATE = false

    /** Pendant un pas à pas, ouvrir une autre appli que celle nommée et écrire un texte déjà connu, à la place de l'utilisateur. */
    const val GUIDE_ACTS = false

    /** Demander d'un seul geste à ne pas être mis en veille (économie de batterie). */
    const val ASK_BATTERY = false
}
