package com.pasapasdev.guidage

import com.pasapasdev.guidage.ConsentGuard.Item
import com.pasapasdev.guidage.ConsentGuard.Kind
import com.pasapasdev.guidage.ConsentGuard.Place
import com.pasapasdev.guidage.ConsentGuard.Sight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Le garde-fou : ce qui engage l'utilisateur demande un « oui » avant d'être refait. */
class ConsentGuardTest {

    private val whatsapp = Sight("com.whatsapp", "WhatsApp", Place.CHAT)
    private val gmail = Sight("com.google.android.gm", "Gmail", Place.MAIL)
    private val facebook = Sight("com.facebook.katana", "Facebook", Place.SOCIAL)
    private val amazon = Sight("com.amazon.mShop.android.shopping", "Amazon", Place.OTHER)
    private val other = Sight("com.exemple.appli", "Exemple", Place.OTHER)
    private fun Sight.with(vararg i: Item) = copy(items = i.toList())
    private fun field(typed: String, hint: String = "Message", focused: Boolean = true) = Item(typed.ifEmpty { hint }, true, true, typed, hint, focused)
    private fun text(t: String) = Item(t)
    private fun button(t: String) = Item(t, clickable = true)

    private fun kind(label: String, s: Sight = other) = ConsentGuard.kindOf(label, s)

    // ------------------------------------------------------------------ boutons

    @Test
    fun buttonsThatCommitTheUser() {
        mapOf(
            Kind.SEND to listOf("Envoyer", "ENVOYER", "Envoyer le message", "Envoyer maintenant", "Send", "send button", "message send", "Renvoyer", "Envoyer – Envoyer le message", "Envoyer à Paul", "Valider l'envoi"),
            Kind.CALL to listOf("Appeler", "Appeler Paul", "Appel vidéo", "Appel vocal", "Voice call", "Rappeler"),
            Kind.PUBLISH to listOf("Publier", "Poster", "Post", "Publier l'annonce", "Déposer mon annonce", "Mettre en vente", "Partager maintenant", "Passer en direct", "Envoyer le commentaire"),
            Kind.PAY to listOf(
                "Payer", "Payer 12,50 €", "Acheter", "Acheter maintenant", "Passer la commande", "Valider ma commande", "Confirmer et payer", "Confirmer l'achat", "Confirmer le virement", "Buy now",
                "Place your order", "Commencer l'essai gratuit", "Envoyer de l'argent", "Finaliser la réservation", "Enchérir"
            ),
            Kind.DELETE to listOf(
                "Supprimer", "Supprimer définitivement", "Tout supprimer", "Effacer", "Vider la corbeille", "Désinstaller", "Réinitialiser", "Delete", "Delete all", "Quitter le groupe", "Résilier",
                "Clôturer le compte", "Mettre à la corbeille", "Bloquer"
            ),
            Kind.INSTALL to listOf("Installer", "Install", "Installer quand même"),
            Kind.ALLOW to listOf("Autoriser", "Toujours autoriser", "Allow")
        ).forEach { (k, labels) -> labels.forEach { assertEquals(it, k, kind(it)) } }
    }

    @Test
    fun harmlessButtonsNeverAsk() {
        listOf(
            "", "Rechercher", "Envoyer un message", "Envoyer un SMS", "Envoyer des photos", "Envoyer via Bluetooth", "Envoyer un commentaire", "Annuler", "Ne pas envoyer", "Ne pas supprimer", "Retour",
            "Paramètres", "Commandes", "Mes commandes", "Appels", "Paiements", "Historique des achats", "Ajouter au panier", "S'abonner", "Effacer la recherche", "Effacer le texte", "Supprimer les filtres",
            "Réinitialiser les filtres", "Régler l'alarme", "Suivant", "OK", "Continuer", "Enregistrer", "Autoriser tous les cookies", "Tout accepter", "Messages", "Répondre", "Transférer", "Corbeille",
            "Boutique", "Sendai", "Postes", "Appelez-nous au bureau", "Paul J'ai envoyé le dossier 18:02"
        ).forEach { assertNull(it, kind(it)) }
        assertNull("calculatrice", kind("Effacer", other.copy(pkg = "com.miui.calculator")))
        assertNull("fermer les applis récentes", kind("Tout effacer", other.copy(pkg = "com.android.systemui")))
        assertNull("croix du champ de recherche", kind("Effacer", other.with(field("vélo", "Rechercher"))))
    }

    /** La question citée est celle qui parle du geste, pas un message de la conversation. */
    @Test
    fun anUnrelatedQuestionIsNotQuoted() {
        val chat = whatsapp.with(text("Paul Martin"), text("Tu viens ce soir ?"), button("Supprimer"))
        val q = ConsentGuard.check("tap", "Supprimer", chat)!!.question
        assertFalse(q, "ce soir" in q)
        assertTrue(ConsentGuard.check("tap", "Supprimer", other.with(text("Tu viens ?"), text("Supprimer ce message ?"), button("Supprimer")))!!.question.contains("« Supprimer ce message ? »"))
    }

    @Test
    fun genericButtonsDependOnWhatTheScreenSays() {
        val trash = other.with(text("Supprimer ces 3 photos ?"), text("Elles seront supprimées définitivement."), button("Annuler"), button("OK"))
        assertEquals(Kind.DELETE, kind("OK", trash))
        assertEquals(Kind.DELETE, kind("Continuer", trash))
        assertNull(kind("Annuler", trash))
        val checkout = amazon.with(text("Total de la commande"), text("23,90 €"), button("Valider"))
        assertEquals(Kind.PAY, kind("Valider", checkout))
        assertNull("étape intermédiaire d'un achat", kind("Continuer", checkout))
        assertEquals(Kind.SEND, kind("Oui", gmail.with(text("Envoyer sans objet ?"), button("Oui"))))
        // Un simple bouton « Supprimer » ailleurs sur l'écran ne rend pas « OK » dangereux
        assertNull(kind("OK", other.with(button("Supprimer"), text("Bienvenue"))))
        assertEquals("s'abonner avec un prix", Kind.PAY, kind("S'abonner", other.with(text("9,99 € par mois"))))
        assertEquals("prix seul dans le Play Store", Kind.PAY, kind("4,99 €", Sight("com.android.vending", "Play Store", Place.STORE)))
        assertNull("prix sur une carte d'annonces", kind("450 €", Sight("fr.leboncoin", "Leboncoin")))
    }

    @Test
    fun systemDialogs() {
        val perm = Sight("com.android.permissioncontroller", "Autorisations", Place.PERMISSION).with(text("Autoriser WhatsApp à accéder à tes contacts ?"), button("Autoriser"), button("Ne pas autoriser"))
        assertEquals(Kind.ALLOW, kind("Autoriser", perm))
        assertEquals(Kind.ALLOW, kind("Lorsque l'appli est utilisée", perm))
        assertNull(kind("Ne pas autoriser", perm))
        assertNull(kind("Refuser", perm))
        val uninstall = Sight("com.google.android.packageinstaller", "Programme d'installation", Place.PERMISSION).with(text("Voulez-vous désinstaller cette application ?"), button("OK"))
        assertEquals(Kind.DELETE, kind("OK", uninstall))
        assertEquals(Place.PERMISSION, ConsentGuard.placeOf("com.android.permissioncontroller", null))
        assertEquals(Place.CHAT, ConsentGuard.placeOf("com.google.android.apps.messaging", null, setOf(AppRole.SMS)))
        assertEquals(Place.CHAT, ConsentGuard.placeOf("com.whatsapp", AppCatalog.Kind.CHAT))
    }

    @Test
    fun enterAndUnnamedArrowSendInAConversation() {
        assertEquals(Kind.SEND, ConsentGuard.check("enter", null, whatsapp.with(field("J'arrive")))!!.kind)
        assertNull("recherche dans la messagerie", ConsentGuard.check("enter", null, whatsapp.with(field("Paul", "Rechercher"))))
        assertNull("corps d'un mail : passe à la ligne", ConsentGuard.check("enter", null, gmail.with(field("Bonjour", "Rédiger un e-mail"))))
        assertEquals(Kind.PUBLISH, ConsentGuard.check("enter", null, facebook.with(field("Bravo", "Écrire un commentaire")))!!.kind)
        assertNull("moteur de recherche", ConsentGuard.check("enter", null, other.with(field("météo", "Rechercher ou saisir une adresse web"))))
        // Flèche d'envoi sans nom, à côté d'un message écrit
        assertEquals(Kind.SEND, ConsentGuard.check("tap", "", whatsapp.with(field("J'arrive"), button("")))!!.kind)
        assertNull("rien d'écrit : c'est le micro ou l'appareil photo", ConsentGuard.check("tap", "", whatsapp.with(field(""), button(""))))
        assertEquals(Kind.SEND, ConsentGuard.check("tap_xy", null, whatsapp.with(field("J'arrive")))!!.kind)
        // Un appui long ouvre un menu
        assertNull(ConsentGuard.check("long_press", "Supprimer", other))
        listOf("type", "open").forEach { assertNull(it, ConsentGuard.check(it, null, whatsapp.with(field("J'arrive")))) }
    }

    // ------------------------------------------------------------------ question posée

    @Test
    fun theQuestionSaysExactlyWhatWillHappen() {
        val pay = ConsentGuard.check("tap", "Passer la commande", amazon.with(text("Total : 23,90 €"), button("Passer la commande")))!!
        assertEquals("23,90 €", pay.amount)
        assertTrue(pay.question, pay.question.contains("Amazon") && pay.question.contains("Passer la commande") && pay.question.contains("23,90 €") && pay.question.contains("paiement"))
        val del = ConsentGuard.check("tap", "OK", other.with(text("Supprimer 12 messages ?"), button("OK")))!!
        assertTrue(del.question, del.question.contains("Supprimer 12 messages ?"))
        val chat = ConsentGuard.check("tap", "Envoyer", whatsapp.with(text("Paul"), field("J'arrive"), button("Envoyer")))!!
        assertTrue(chat.question, chat.question.contains("WhatsApp") && chat.question.contains("« J'arrive »"))
        // Un long message est raccourci dans la question
        val long = "Bonjour ".repeat(60).trim()
        val n = ConsentGuard.check("tap", "Envoyer", gmail.with(field(long, "Rédiger")))!!
        assertTrue(n.question.length < 330); assertEquals(long, n.content)
    }

    @Test
    fun amounts() {
        assertEquals("12,50 €", ConsentGuard.amount("Payer 12,50 €", emptyList()))
        assertEquals("1 234,00 €", ConsentGuard.amount("", listOf(text("Livraison 4,99 €"), text("Total TTC 1 234,00 €"))))
        assertEquals("23,90 €", ConsentGuard.amount("", listOf(text("Article 20,00 €"), text("Montant à payer"), text("23,90 €"))))
        assertEquals("deux prix sans total : on ne devine pas", "", ConsentGuard.amount("", listOf(text("20 €"), text("30 €"))))
        assertEquals("30 euros", ConsentGuard.amount("", listOf(text("30 euros"))))
    }

    private fun conversation(name: String, typed: String = "J'arrive") =
        whatsapp.with(button("Revenir en arrière"), button("$name en ligne"), text(name), text("en ligne"), button("Appel vidéo"), text("Tu viens ce soir ?"), field(typed), button("Envoyer"))

    @Test
    fun theQuestionSaysToWhom() {
        val n = ConsentGuard.check("tap", "Envoyer", conversation("Paul Martin"))!!
        assertEquals("J'envoie à « Paul Martin », dans WhatsApp : « J'arrive ». C'est d'accord ?", n.question)
        assertEquals("Paul Martin", n.to)
        val hidden = ConsentGuard.check("tap", "Envoyer", whatsapp.with(button("Retour"), text("12:04"), field("J'arrive"), button("Envoyer")))!!
        assertTrue(hidden.question, hidden.question.contains("Je ne vois pas à qui"))
        assertEquals("un mail n'a pas de conversation en haut de l'écran", "", ConsentGuard.check("tap", "Envoyer", gmail.with(text("Nouveau message"), field("Bonjour", "Rédiger")))!!.to)
    }

    /** Une appli s'installe toujours après un « oui » qui la nomme : le bouton d'une publicité est souvent juste au-dessus du bon. */
    @Test
    fun anInstallNamesTheApp() {
        val results = Sight("com.android.vending", "Play Store", Place.STORE, listOf(
            field("waze", "Rechercher des applis et des jeux"), text("Sponsorisé"), text("Super Cartes GPS"), text("4,1 étoiles"), button("Installer"),
            text("Waze Navigation et trafic"), text("Waze"), text("4,4 étoiles"), button("Installer")
        ))
        val ad = ConsentGuard.check("tap", "Installer", results.copy(target = 4))!!
        val waze = ConsentGuard.check("tap", "Installer", results.copy(target = 8))!!
        assertEquals("J'installe « Super Cartes GPS » depuis Play Store. C'est d'accord ?", ad.question)
        assertEquals("J'installe « Waze Navigation et trafic » depuis Play Store. C'est d'accord ?", waze.question)
    }

    @Test
    fun aPermissionIsReadOut() {
        fun dialog(q: String) = ConsentGuard.check(
            "tap", "Autoriser", Sight("com.android.permissioncontroller", "Autorisations", Place.PERMISSION).with(text(q), button("Autoriser"), button("Ne pas autoriser"))
        )!!
        val contacts = dialog("Autoriser WhatsApp à accéder à tes contacts ?")
        val position = dialog("Autoriser WhatsApp à accéder à la position de cet appareil ?")
        assertTrue(contacts.question, contacts.question.contains("Autoriser WhatsApp à accéder à tes contacts ?"))
    }

    @Test
    fun uninstallingSaysWhichApp() {
        fun dialog(app: String) = ConsentGuard.check("tap", "OK", Sight("com.google.android.packageinstaller", "Programme d'installation", Place.PERMISSION)
            .with(text(app), text("Voulez-vous désinstaller cette application ?"), button("Annuler"), button("OK")))!!
        assertTrue(dialog("WhatsApp").question, dialog("WhatsApp").question.contains("WhatsApp. Voulez-vous désinstaller"))
    }
}
