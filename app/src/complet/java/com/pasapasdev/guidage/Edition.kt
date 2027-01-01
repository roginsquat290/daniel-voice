package com.pasapasdev.guidage

/** Édition « complet », distribuée par GitHub. Le code partagé ne teste que ces constantes. */
object Edition {
    /** Édition publiée sur Google Play. */
    const val PLAY = false

    /** L'application cherche, télécharge et installe elle-même ses mises à jour (GitHub). */
    const val SELF_UPDATE = true

    /** Pendant un pas à pas, ouvrir une autre appli que celle nommée et écrire un texte déjà connu, à la place de l'utilisateur. */
    const val GUIDE_ACTS = true

    /** Demander d'un seul geste à ne pas être mis en veille (économie de batterie). */
    const val ASK_BATTERY = true
}
