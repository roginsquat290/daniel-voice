package com.daniel.voice

/**
 * Édition « complet », distribuée par GitHub : tout ce que Daniel sait faire.
 * L'autre édition (src/play) suit les règles de Google Play. Le code partagé ne teste que ces constantes.
 */
object Edition {
    /** Édition publiée sur Google Play. */
    const val PLAY = false

    /** L'IA fait elle-même les gestes (toucher, écrire, défiler) jusqu'au bout de la tâche, et mène des missions. */
    const val AUTONOMOUS_AI = true

    /** Daniel cherche, télécharge et installe lui-même ses mises à jour (GitHub). */
    const val SELF_UPDATE = true

    /** Accès aux fichiers du téléphone : explorateur, rangement, corbeille. */
    const val ALL_FILES = true

    /** Accès aux données d'utilisation des applis : leur taille, leur cache, leur dernière ouverture, leurs données internet. */
    const val APP_USAGE = true

    /** Localisation : le nom du réseau Wi-Fi et les réseaux voisins. */
    const val LOCATION = true

    /** Un SMS peut partir sans passer par l'appli de messages (autorisation SMS). */
    const val DIRECT_SMS = true

    /** Daniel peut demander d'un seul geste à ne pas être mis en veille (économie de batterie). */
    const val ASK_BATTERY = true
}
