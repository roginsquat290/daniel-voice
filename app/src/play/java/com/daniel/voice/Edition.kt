package com.daniel.voice

/**
 * Édition « play », pour Google Play. Ses règles interdisent à une IA de choisir et d'enchaîner seule des gestes par
 * l'accessibilité, et réservent plusieurs autorisations à d'autres sortes d'applis (voir src/play/AndroidManifest.xml).
 * Ici, l'IA répond et montre où toucher ; Daniel ne fait que les commandes directes et les règles fixes de l'utilisateur.
 */
object Edition {
    /** Édition publiée sur Google Play. */
    const val PLAY = true

    /** L'IA ne touche jamais l'écran : elle montre où toucher (« Montre-moi comment »). Pas de missions. */
    const val AUTONOMOUS_AI = false

    /** Les mises à jour passent par le Play Store. */
    const val SELF_UPDATE = false

    /** Pas d'accès aux fichiers : l'écran de stockage d'Android à la place de l'explorateur et du rangement. */
    const val ALL_FILES = false

    /** Pas d'accès aux données d'utilisation des applis. */
    const val APP_USAGE = false

    /** Pas de localisation : le nom du Wi-Fi et les réseaux voisins ne sont pas affichés. */
    const val LOCATION = false

    /** Un SMS s'ouvre tout écrit dans l'appli de messages : l'utilisateur touche « Envoyer ». */
    const val DIRECT_SMS = false

    /** La batterie se règle dans la liste d'Android. */
    const val ASK_BATTERY = false
}
