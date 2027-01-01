package com.pasapasdev.guidage

/** Des réponses d'IA telles que Guidâge les reçoit, pour les captures d'écran : aucune IA n'est interrogée. */
internal object AnswerSamples {
    const val CAPTURE = "Appuie en même temps sur le bouton Marche et sur Volume moins, une seconde environ. L'image se range dans tes photos.\n\n" +
        "1. Affiche ce que tu veux garder.\n2. Appuie en même temps sur Marche et Volume moins.\n3. Relâche : un aperçu apparaît au bord de l'écran.\n4. Touche-le pour modifier ou partager l'image."
    const val SCREENSHOT = "Press Power and Volume down at the same time, for about one second. The picture goes into your photos.\n\n" +
        "1. Show what you want to keep.\n2. Press Power and Volume down at the same time.\n3. Let go: a small preview appears at the edge of the screen.\n4. Tap it to share or crop it."
    const val NUMBER = "Ce numéro commence par 01 62 : ces numéros sont réservés aux appels automatiques, souvent du démarchage. Personne ne peut te dire le nom de celui qui appelle. " +
        "Ne rappelle pas, et bloque-le s'il insiste."
    const val PHOTO = "Ouvre la discussion, touche le trombone puis Galerie, et choisis ta photo.\n\n1. Ouvre WhatsApp.\n2. Touche la discussion voulue.\n3. En bas à droite, touche le trombone.\n" +
        "4. Touche « Galerie », puis ta photo.\n5. Touche la flèche verte pour l'envoyer."

    /** L'IA répond [text] à toutes les questions. Sans [end], elle est encore en train d'écrire. */
    fun play(text: String, end: Boolean = true) {
        AnswerAi.wire = { _, _, call, write -> if (text.isNotEmpty()) write(text); while (!end && !call.cancelled) Thread.sleep(5) }
    }
}
