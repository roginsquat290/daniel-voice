package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScamDetectorTest {

    private fun level(t: String) = ScamDetector.analyze(t).level

    @Test
    fun classicScamsAreHigh() {
        assertEquals(2, level("Votre colis est en attente. Des frais de livraison de 1,99 EUR sont a regler sous 24h : https://colissimo-suivi.xyz/p"))
        assertEquals(2, level("Assurance Maladie : votre carte Vitale expire. Mettez a jour vos informations ici bit.ly/3abc"))
        assertEquals(2, level("Coucou maman c'est moi, mon téléphone est cassé, c'est mon nouveau numéro, écris moi sur WhatsApp"))
        assertEquals(2, level("ANTAI : vous avez une amende impayée de 35 euros, réglez immédiatement sur https://antai-paiement.com/x pour éviter une majoration"))
        assertEquals(2, level("Votre conseiller bancaire : opération suspecte détectée, communiquez le code reçu par SMS pour bloquer le virement"))
    }

    @Test
    fun ordinaryMessagesAreFine() {
        assertEquals(0, level("Salut, on se retrouve à 19h devant le cinéma ?"))
        assertEquals(0, level("Votre colis Colissimo sera livré demain entre 9h et 13h."))
        assertEquals(0, level("Regarde cette vidéo https://www.youtube.com/watch?v=abc"))
        assertEquals(0, level("Votre déclaration est disponible sur https://www.impots.gouv.fr"))
    }

    @Test
    fun speechAndAiMerge() {
        val v = ScamDetector.analyze("Votre compte sera suspendu. Confirmez votre identité : https://paypal-secure.online/login")
        assertEquals(2, v.level)
        assertTrue(ScamDetector.speech(v, asked = true).startsWith("Attention"))
        val ai = ScamDetector.parseAi("""{"level":2,"reasons":["l'expéditeur imite PayPal"]}""")!!
        val safe = ScamDetector.analyze("Bonjour, voici la facture du mois.")
        assertEquals(2, ScamDetector.merge(safe, ai).level)
        assertTrue(ScamDetector.isMessageApp("com.google.android.apps.messaging"))
        assertTrue(!ScamDetector.isMessageApp("com.google.android.apps.maps"))
    }

    @Test
    fun officialLinkDoesNotExcuseLookalike() {
        assertEquals(2, level("Votre compte sera suspendu : https://ameli-login.com https://www.impots.gouv.fr"))
        // Un domaine qui contient seulement le nom officiel n'est pas officiel
        assertEquals(2, level("Votre compte sera suspendu : https://ameli.fr.ameli-securite.com"))
        assertEquals(0, level("Votre avis est disponible sur https://www.impots.gouv.fr et sur https://www.ameli.fr"))
    }
}
