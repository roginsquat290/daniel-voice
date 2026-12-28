package com.daniel.voice

import com.daniel.voice.ReadyAnswers.Brand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Les questions les plus posées, telles qu'on les tape ou les dit, et celles qui leur ressemblent mais demandent autre chose. */
class ReadyAnswersTest {

    private fun known(key: String, vararg questions: String) {
        for (q in questions) {
            assertEquals("« $q »", key, ReadyAnswers.key(q))
            assertNull("« $q » est une question, pas un ordre", ReadyAnswers.order(q))
        }
    }

    private fun unknown(vararg questions: String) { for (q in questions) assertNull("« $q »", ReadyAnswers.key(q)) }

    @Test
    fun screenshots() {
        known(
            ReadyAnswers.CAPTURE,
            "comment faire une capture d'écran", "Comment faire une capture d'écran ?", "comment faire une capture d’écran sur mon téléphone", "faire une capture d'écran", "comment faire capture ecran samsung",
            "comment faire un screenshot", "comment faire un screen", "comment prendre une capture d'écran", "comment on fait une impression écran", "comment capturer l'écran", "coment faire une capture d ecran",
            "je n'arrive pas à faire une capture d'écran", "peux-tu m'expliquer comment faire une capture d'écran", "montre-moi comment faire une capture d'écran", "est-ce que tu peux me montrer comment faire une capture d'écran ?",
            "comment faire une capture d'écran samsung a15", "capture d'écran xiaomi", "comment faire une capture d'écran sur un samsung galaxy s24", "faire une capture d'écran redmi note 13 pro", "capture d'écran android",
            "comment faire une capture d'écran longue", "comment faire une capture d'écran qui défile", "quelle est la technique pour faire une capture d'écran", "comment faire une photo d'écran", "comment faire un print screen",
            "comment faire une capture d'écran sans les boutons", "comment faire une capture d'écran sur whatsapp", "Daniel, comment je fais une capture d'écran s'il te plaît", "c'est quoi les touches pour faire une capture d'écran"
        )
        known(
            ReadyAnswers.COMPUTER,
            "comment faire une capture d'écran sur pc", "capture d'écran pc", "capture d'écran sur pc", "comment faire une capture d'écran sur ordinateur", "faire une capture d'écran windows 11", "comment faire un screen sur pc portable",
            "comment faire une capture d'écran sur mac", "capture d'écran mac", "comment faire une impression d'écran sur un ordinateur hp"
        )
        known(
            ReadyAnswers.WHERE,
            "où sont mes captures d'écran", "où trouver mes captures d'écran ?", "où vont les captures d'écran", "comment retrouver mes captures d'écran", "où est enregistrée ma capture d'écran", "montre-moi mes captures d'écran", "dans quel dossier sont les captures d'écran"
        )
    }

    @Test
    fun theOtherQuestions() {
        known(
            ReadyAnswers.QR,
            "comment scanner un qr code", "Comment scanner un QR code ?", "comment lire un code qr", "comment flasher un qr code", "comment scanner un code barre", "je n'arrive pas à scanner un qr code",
            "comment scanner un qr code avec mon téléphone", "comment scanner un qr code samsung", "comment ouvrir un qrcode", "comment lire un flash code"
        )
        known(
            ReadyAnswers.HIDDEN,
            "comment appeler en masqué", "appeler en masqué", "comment appeler en numéro masqué", "comment appeler en inconnu", "appeler en numéro privé", "comment masquer mon numéro", "comment cacher son numéro", "comment appeler en anonyme",
            "comment appeler sans afficher mon numéro", "comment passer un appel masqué", "comment mettre son numéro en masqué", "appel masqué samsung", "comment téléphoner en masqué", "comment masquer son numéro sur xiaomi", "appeler en masqué orange"
        )
        known(
            ReadyAnswers.BLOCKED,
            "comment savoir si on est bloqué sur whatsapp", "comment savoir si quelqu'un m'a bloqué sur whatsapp", "savoir si on m'a bloqué sur WhatsApp", "comment savoir si un contact m'a bloqué sur whatsapp",
            "comment voir si on est bloqué sur whatsapp", "est-ce qu'on m'a bloqué sur whatsapp ?", "suis-je bloqué sur whatsapp", "comment savoir si je suis bloqué sur whats app", "est-ce que cette personne m'a bloqué sur WhatsApp ?"
        )
        known(
            ReadyAnswers.INSTAGRAM,
            "comment supprimer un compte instagram", "supprimer compte instagram", "comment supprimer son compte instagram", "supprimer un compte insta définitivement", "comment fermer mon compte Instagram", "désactiver compte instagram",
            "comment supprimer instagram", "je veux supprimer mon compte instagram", "comment supprimer un compte instagram sur iphone", "comment effacer mon profil instagram", "comment quitter instagram", "comment supprimer un compte instagram sur téléphone"
        )
        known(
            ReadyAnswers.FACEBOOK,
            "comment supprimer un compte facebook", "supprimer compte facebook", "comment supprimer mon compte facebook définitivement", "comment fermer un compte fb", "comment désactiver son compte facebook", "supprimer facebook"
        )
        known(
            ReadyAnswers.PDF,
            "comment modifier un pdf", "modifier un pdf", "modifier un fichier pdf", "comment remplir un pdf", "comment signer un pdf", "comment écrire sur un pdf", "modifier un document pdf gratuitement", "comment modifier un pdf en ligne", "comment éditer un pdf", "comment remplir un formulaire pdf sur mon téléphone"
        )
        known(
            ReadyAnswers.MAIL,
            "comment créer une adresse mail", "créer une adresse mail", "créer une adresse gmail", "comment créer un compte google", "comment créer une boîte mail", "créer un compte gmail", "comment avoir une adresse mail gratuite", "comment faire une adresse mail", "créer une deuxième adresse mail", "créer une adresse e-mail"
        )
        known(
            ReadyAnswers.HOTSPOT,
            "comment faire un partage de connexion", "partage de connexion", "comment partager ma connexion", "comment partager internet avec mon ordinateur", "comment activer le partage de connexion", "comment utiliser mon téléphone comme modem",
            "comment partager la connexion de mon téléphone", "partager sa connexion internet", "comment partager ma 4g"
        )
    }

    /** Un seul mot change la demande : la réponse prête ne convient plus. */
    @Test
    fun anotherQuestionIsNotAnswered() {
        unknown(
            "supprimer une photo sur Instagram", "supprime Instagram", "supprimer l'appli Instagram", "supprimer l'application facebook de mon téléphone", "comment supprimer un ami sur facebook", "comment supprimer une story instagram",
            "bloquer quelqu'un sur WhatsApp", "comment bloquer un contact sur whatsapp", "qui j'ai bloqué sur whatsapp", "comment débloquer quelqu'un sur whatsapp", "qui m'appelle en masqué", "comment bloquer les numéros masqués", "comment savoir qui appelle en masqué",
            "comment faire un QR code", "comment créer un qr code", "cherche sur Google comment faire une capture d'écran", "comment faire une capture d'écran sur iphone", "montre-moi les captures", "supprimer mes captures d'écran", "range mes captures par mois",
            "ouvre ma boîte mail", "désactive le partage de connexion", "le partage de connexion ne marche pas", "comment envoyer une capture d'écran à Marie", "comment supprimer une adresse mail", "comment changer mon adresse mail",
            "comment convertir un pdf en word", "envoie le pdf à Paul", "comment envoyer un pdf", "appelle le 06 12 34 56 78 en masqué", "appelle Marie en masqué", "appelle le 15 en masqué", "comment ça va", "ouvre facebook", "", "comment"
        )
    }

    @Test
    fun anOrderIsDoneNotExplained() {
        for (o in listOf("capture d'écran", "fais une capture d'écran", "Fais-moi une capture d'écran s'il te plaît", "prends une capture d'écran", "screenshot", "fais un screenshot", "tu peux faire une capture ?", "fais une copie d'écran", "peux-tu faire une capture d'écran"))
            assertEquals(o, ReadyAnswers.CAPTURE, ReadyAnswers.order(o))
        for (o in listOf("scanne ce QR code", "scanne le qr code", "scanner un QR code", "lis le code QR", "flashe ce qr code", "ouvre le QR code", "tu peux scanner ce qr code ?"))
            assertEquals(o, ReadyAnswers.QR, ReadyAnswers.order(o))
        for (o in listOf("fais une capture d'écran", "scanner un QR code")) assertNull(o, ReadyAnswers.find(o, Brand.OTHER))
        for (o in listOf("supprime les captures", "comment faire une capture", "où est ma capture", "montre les captures")) assertNull(o, ReadyAnswers.order(o))
    }

    /** Les gestes sont ceux du téléphone de l'utilisateur, ou de celui que sa question nomme. */
    @Test
    fun theBrandChangesTheGestures() {
        val question = "comment faire une capture d'écran"
        assertTrue(ReadyAnswers.find(question, Brand.XIAOMI)!!.said.contains("trois doigts"))
        assertTrue(ReadyAnswers.find(question, Brand.SAMSUNG)!!.said.contains("tranche de la main"))
        assertEquals("Appuie en même temps sur le bouton Marche et sur Volume moins.", ReadyAnswers.find(question, Brand.OTHER)!!.said)
        assertTrue(ReadyAnswers.find("$question sur un samsung a15", Brand.XIAOMI)!!.said.contains("tranche de la main"))
        assertTrue(ReadyAnswers.find("$question redmi", Brand.OTHER)!!.said.contains("trois doigts"))
        assertTrue(ReadyAnswers.find("$question sur mac", Brand.OTHER)!!.said.startsWith("Sur un Mac"))
        assertTrue(ReadyAnswers.find("$question sur pc", Brand.OTHER)!!.said.startsWith("Sous Windows"))
        assertEquals(listOf(Brand.XIAOMI, Brand.XIAOMI, Brand.SAMSUNG, Brand.OTHER, Brand.OTHER), listOf("Xiaomi", "POCO", "samsung", "Google", null).map { Brand.of(it) })
    }

    /** Chaque question de la liste se comprend elle-même, et reçoit une réponse courte, qui s'écoute. */
    @Test
    fun theListAnswersItself() {
        for (key in ReadyAnswers.LIST + ReadyAnswers.WHERE) {
            val q = ReadyAnswers.question(key)
            assertTrue(q, q.endsWith(" ?"))
            if (key == ReadyAnswers.NUMBER) { assertNotNull(UnknownNumber.asked(q)); continue }
            assertEquals(q, key, ReadyAnswers.key(q))
            if (key == ReadyAnswers.HOTSPOT) continue
            for (brand in Brand.entries) {
                val a = ReadyAnswers.find(q, brand)!!
                assertEquals(q, a.question)
                assertTrue("trop long à écouter : ${a.said}", a.said.length <= 210)
                assertTrue(a.parts.isNotEmpty() && a.parts.all { it.steps.isNotEmpty() })
                for (b in a.buttons) (b.go as? ReadyAnswers.Go.Other)?.let { assertNotNull(ReadyAnswers.of(it.key, brand)) }
            }
        }
    }
}
