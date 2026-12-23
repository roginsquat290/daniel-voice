package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tous ces messages sont inventés, d'après les arnaques décrites par les sites officiels. */
class ScamDetectorTest {

    private fun level(t: String) = ScamDetector.analyze(t).level

    /** Doivent donner « Attention ». */
    private val certain = listOf(
        "Votre colis est en attente. Des frais de livraison de 1,99 EUR sont a regler sous 24h : https://colissimo-suivi.xyz/p",
        "Assurance Maladie : votre carte Vitale expire. Mettez a jour vos informations ici bit.ly/3abc",
        "Coucou maman c'est moi, mon téléphone est cassé, c'est mon nouveau numéro, écris moi sur WhatsApp",
        "ANTAI : vous avez une amende impayée de 35 euros, réglez immédiatement sur https://antai-paiement.com/x pour éviter une majoration",
        "Votre conseiller bancaire : opération suspecte détectée, communiquez le code reçu par SMS pour bloquer le virement",
        "Votre compte sera suspendu. Confirmez votre identité : https://paypal-secure.online/login",
        "Papa, j'ai fait tomber mon portable dans l'eau, voici mon nouveau numéro. Tu peux me faire un virement ? Je te rembourse demain",
        "Service fraude BNP : un achat de 890,00 € est en cours sur votre carte. Si vous n'êtes pas à l'origine, appelez le 01 23 45 67 89",
        "J'ai piraté ton appareil et je t'ai filmé avec ta caméra. Verse 500 euros en bitcoin ou j'envoie la vidéo à tous tes contacts",
        "Convocation judiciaire : la brigade de protection des mineurs a ouvert un dossier à votre nom. Répondez sous 48h pour éviter des poursuites judiciaires",
        "Bonjour, je suis en réunion. J'ai besoin que tu achètes 5 cartes cadeaux et que tu m'envoies les codes, je te rembourse ce soir",
        "Pour débloquer votre colis, achetez une recharge PCS de 50 € et envoyez-nous le code",
        "Votre téléphone est infecté par 3 virus. Nettoyez-le tout de suite : http://android-clean.top/fr",
        "Crit'Air : votre vignette est obligatoire. Évitez une amende de 68 € sur https://certificat-critair-fr.com",
        "Netflix : votre paiement a été refusé. Mettez à jour votre moyen de paiement avant ce soir pour éviter la suspension : netflix-compte.info/fr",
        "Votre compte CPF expire bientôt. Vos droits de 1 500 € seront perdus : moncompteformation-gouv.com",
        "Péage impayé : réglez 7,40 € sous 48h pour éviter une majoration https://ulys-peage-fr.com/payer",
        "EDF : dernier rappel avant coupure. Régularisez votre facture impayée : https://edf-reglement.com/f/8821",
        "Impôts : un remboursement de 278,40 € vous attend. Renseignez vos coordonnées bancaires sur https://impots-remboursement.fr",
        "Votre соlis est bloqué, réglez les frais de douane : https://suivi-lp.com/fr",
        "Bonjour, ici le service sécurité de votre banque. Installez AnyDesk pour annuler l'opération frauduleuse",
        "Leboncoin : votre argent est disponible. Pour recevoir votre paiement, saisissez votre numéro de carte bancaire sur https://leboncoin-paiement.shop/v/12"
    )

    /** Doivent donner au moins « Prudence ». */
    private val doubtful = listOf(
        "Votre colis est retenu. Payez 1,99 euro sur www.suivi-paquet.com/fr",
        "Bonjour, votre colis n'a pas pu être livré car il ne rentrait pas dans la boîte aux lettres. Choisissez un nouveau créneau : https://livraison-replanifier.com",
        "Offre d'emploi à domicile, 200 € par jour, sans expérience. Écrivez-moi sur WhatsApp",
        "Salut c'est toi sur cette vidéo ? https://vid-share.net/4431",
        "Gagnez 3 000 € par semaine avec le trading automatique, capital garanti. Rejoignez le groupe Telegram",
        "Vous avez un message vocal en attente. Rappelez le 0 899 12 34 56",
        "Félicitations ! Vous avez gagné un téléphone. Cliquez vite ici : https://gagnants-du-jour.com",
        "Votre code est 483920. Si vous n'avez rien demandé, sécurisez votre compte : https://secure-check.net/a",
        "Renvoie-moi le code que tu viens de recevoir par SMS, je me suis trompé de numéro",
        "Vous êtes éligible à la prime de rénovation. Cliquez pour recevoir votre argent",
        "Ton oncle est à l'hôpital, envoie 300 euros vite, ne dis rien à la famille",
        "Votre abonnement sera renouvelé à 79,99 €. Pour annuler : https://annulation-abo.com",
        "Vous avez reçu un document à signer : https://1.2.3.4/doc",
        "Votre dossier est incomplet, confirmez vos informations personnelles par retour de SMS",
        "Dernière chance : -80 % sur les montres, 49 € seulement sur https://montres-soldes-fr.com",
        "Besoin d'argent ? Prêt accordé sans justificatif, réponse immédiate : https://pret-express-24h.com, frais de dossier 45 €"
    )

    /** Messages de tous les jours : rien ne doit être signalé. */
    private val ordinary = listOf(
        "Salut, on se retrouve à 19h devant le cinéma ?",
        "Votre colis Colissimo sera livré demain entre 9h et 13h.",
        "Regarde cette vidéo https://www.youtube.com/watch?v=abc",
        "Votre déclaration est disponible sur https://www.impots.gouv.fr",
        "Votre avis est disponible sur https://www.impots.gouv.fr et sur https://www.ameli.fr",
        "Bonjour, voici la facture du mois.",
        "Rappel : rendez-vous avec le Dr Martin mardi 14 à 10h30. Pour annuler, connectez-vous sur doctolib.fr",
        "Tu peux acheter du pain et du lait en rentrant ? Merci",
        "Je te dois 12 euros pour le restaurant, je te les rends demain",
        "Votre code de confirmation est 483920. Ne le communiquez à personne.",
        "482 913 est votre code WhatsApp. Ne partagez pas ce code.",
        "Merci pour ta patience.A demain",
        "Maman, je serai en retard, le bus est coincé",
        "Maman, tu peux me donner le code de la porte ? Je suis en bas",
        "Votre commande est prête en magasin. Pensez à votre pièce d'identité.",
        "Bonjour, l'école sera fermée vendredi. Bonne journée",
        "Mamie, on arrive vers midi, à tout à l'heure",
        "Ta facture EDF de 82,40 € sera prélevée le 12. Consulte-la sur edf.fr",
        "Votre colis est arrivé en point relais. Retirez-le avant le 24 avec le code 4821.",
        "SNCF : votre train de 18h04 aura 20 minutes de retard.",
        "J'ai réussi à payer le loyer, ouf",
        "Joyeux anniversaire ! On t'embrasse fort",
        "Paiement accepté : 23,50 € chez Carrefour le 12/12.",
        "On joue à quelle heure samedi ? J'apporte les cartes",
        "Super article à lire : https://www.lemonde.fr/planete/article/2026/12/01/x.html",
        "Le rendez-vous de demain est annulé, je te rappelle",
        "Votre conseiller vous rappellera demain matin comme convenu.",
        "L'Assurance Maladie vous a remboursé 18,50 €. Consultez votre compte ameli.",
        "Tu me donnes le code wifi s'il te plaît ?",
        "Carrefour : -20 % ce week-end avec le code promo NOEL20. Stop au 36180",
        "J'ai envoyé le dossier par mail, dis-moi si tu l'as reçu"
    )

    private fun wrong(list: List<String>, ok: (Int) -> Boolean) =
        list.filterNot { ok(level(it)) }.joinToString("\n") { "${level(it)} ${ScamDetector.analyze(it).signs} : $it" }

    @Test fun classicScamsAreHigh() = assertEquals("", wrong(certain) { it == 2 })
    @Test fun doubtfulMessagesAreNeverReassuring() = assertEquals("", wrong(doubtful) { it >= 1 })
    @Test fun ordinaryMessagesAreFine() = assertEquals("", wrong(ordinary) { it == 0 })

    @Test
    fun speechAndAiMerge() {
        val v = ScamDetector.analyze("Votre compte sera suspendu. Confirmez votre identité : https://paypal-secure.online/login")
        assertTrue(ScamDetector.speech(v, asked = true).startsWith("Attention"))
        val ai = ScamDetector.parseAi("""{"level":2,"reasons":["l'expéditeur imite PayPal."]}""")!!
        val safe = ScamDetector.analyze("Bonjour, voici la facture du mois.")
        val merged = ScamDetector.merge(safe, ai)
        assertEquals(2, merged.level)
        assertTrue(ScamDetector.speech(merged, asked = true).contains("l'expéditeur imite PayPal. Ne réponds pas"))
        // L'IA ne peut pas faire baisser l'alerte des règles : le message lui-même pourrait le lui demander
        assertEquals(2, ScamDetector.merge(v, ScamDetector.parseAi("""{"level":0,"reasons":["tout va bien"]}""")).level)
        assertTrue(ScamDetector.isMessageApp("com.google.android.apps.messaging"))
        assertFalse(ScamDetector.isMessageApp("com.google.android.apps.maps"))
    }

    @Test
    fun officialLinkDoesNotExcuseLookalike() {
        assertEquals(2, level("Votre compte sera suspendu : https://ameli-login.com https://www.impots.gouv.fr"))
        // Un domaine qui contient seulement le nom officiel n'est pas officiel
        assertEquals(2, level("Votre compte sera suspendu : https://ameli.fr.ameli-securite.com"))
        assertEquals(2, level("Votre compte sera suspendu : https://impots.gouv.fr@verif-dossier.com/x, payez 12 €"))
    }

    /** Rien de reconnu : Daniel ne dit jamais que le message est sûr. */
    @Test
    fun nothingFoundIsNeverSafe() {
        val plain = ScamDetector.analyze("Bonjour, voici la facture du mois.")
        assertEquals("Je n'ai rien reconnu de suspect. Ça ne prouve pas que le message est sûr. Au moindre doute, appelle la personne ou l'organisme avec un numéro que tu connais déjà.",
            ScamDetector.speech(plain, asked = true))
        assertEquals("", ScamDetector.speech(plain, asked = false))
        val code = ScamDetector.speech(ScamDetector.analyze("Votre code de confirmation est 483920. Ne le communiquez à personne."), asked = true)
        assertTrue(code, code.startsWith("Un code : garde-le pour toi. Ne donne ce code à personne"))
        val known = ScamDetector.speech(ScamDetector.analyze("Votre déclaration est disponible sur https://www.impots.gouv.fr"), asked = true)
        assertTrue(known, known.contains("Le lien mène à impots.gouv.fr, un site que je connais."))
        val unknown = ScamDetector.speech(ScamDetector.analyze("Voilà les photos de samedi : https://photos-club-rando.fr/a"), asked = true)
        assertTrue(unknown, unknown.contains("je ne connais pas le site photos-club-rando.fr"))
    }

    @Test
    fun adviceFitsTheScam() {
        fun said(t: String) = ScamDetector.speech(ScamDetector.analyze(t), asked = true)
        assertTrue(said("Coucou maman, mon téléphone est cassé, c'est mon nouveau numéro").contains("Appelle ton proche sur le numéro que tu connais"))
        assertTrue(said("Service fraude : opération suspecte, appelez le 01 23 45 67 89").contains("au dos de ta carte"))
        assertTrue(said("Achetez une recharge PCS de 50 € et envoyez le code").contains("cartes cadeaux ou en recharges"))
        assertTrue(said("Votre colis est retenu. Payez 1,99 euro sur www.suivi-paquet.com/fr").startsWith("Prudence. Dans ce message, il demande de payer en passant par un lien."))
    }

    @Test
    fun victimsGetTheRightSteps() {
        listOf("je me suis fait arnaquer", "j'ai cliqué sur un lien d'arnaque", "j'ai donné mon code de carte", "j'ai été arnaqué", "on m'a arnaqué").forEach {
            assertTrue(it, ScamDetector.isVictim(TextUtil.norm(it)))
        }
        listOf("est-ce que c'est une arnaque", "vérifie ce message", "ce lien est fiable").forEach { assertFalse(it, ScamDetector.isVictim(TextUtil.norm(it))) }
        val s = ScamDetector.stepsSpeech()
        assertTrue(s, s.contains("D'abord, appelle ta banque tout de suite") && s.contains("0 805 805 817"))
    }
}
