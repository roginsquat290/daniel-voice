package com.daniel.voice

import com.daniel.voice.ConsentGuard.Item
import com.daniel.voice.ConsentGuard.Kind
import com.daniel.voice.ConsentGuard.Ledger
import com.daniel.voice.ConsentGuard.Place
import com.daniel.voice.ConsentGuard.Sight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Le garde-fou : ce qui engage l'utilisateur demande un « oui » qui porte sur ce geste précis. */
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

    /** La ligne du journal : à qui, où, combien, quoi. */
    @Test
    fun theTraceSaysWhatWasDone() {
        fun trace(label: String, s: Sight) = ConsentGuard.trace(ConsentGuard.check("tap", label, s)!!)
        assertEquals("Envoi à Paul Martin, dans WhatsApp : « J'arrive »", trace("Envoyer", whatsapp.with(text("Paul Martin"), field("J'arrive"), button("Envoyer"))))
        assertEquals("Paiement de 23,90 €, dans Amazon", trace("Passer la commande", amazon.with(text("Total : 23,90 €"), button("Passer la commande"))))
        assertEquals("Suppression, dans Gmail", trace("Supprimer", gmail.with(button("Supprimer"))))
        assertEquals("Publication, dans Facebook : « Bonnes fêtes »", trace("Publier", facebook.with(field("Bonnes fêtes", "Exprimez-vous"), button("Publier"))))
        assertEquals("Envoi à Marie, dans un SMS : « À demain »", ConsentGuard.trace(ConsentGuard.check("sms", null, Sight("", ""), "Marie", "À demain")!!))
        assertEquals("Appel à Marie", ConsentGuard.trace(ConsentGuard.check("call", null, Sight("", ""), "Marie")!!))
    }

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
        listOf("scroll", "back", "home", "open_app", "type", "wait", "read_screen").forEach { assertNull(it, ConsentGuard.check(it, null, whatsapp.with(field("J'arrive")))) }
    }

    // ------------------------------------------------------------------ question posée

    @Test
    fun theQuestionSaysExactlyWhatWillHappen() {
        val sms = ConsentGuard.check("sms", null, Sight("", ""), "Paul Martin", "J'arrive à 18 h")!!
        assertEquals("J'envoie ce SMS à Paul Martin : « J'arrive à 18 h ». C'est d'accord ?", sms.question)
        val pay = ConsentGuard.check("tap", "Passer la commande", amazon.with(text("Total : 23,90 €"), button("Passer la commande")))!!
        assertEquals("23,90 €", pay.amount)
        assertTrue(pay.question, pay.question.contains("Amazon") && pay.question.contains("Passer la commande") && pay.question.contains("23,90 €") && pay.question.contains("paiement"))
        val del = ConsentGuard.check("tap", "OK", other.with(text("Supprimer 12 messages ?"), button("OK")))!!
        assertTrue(del.question, del.question.contains("Supprimer 12 messages ?"))
        val chat = ConsentGuard.check("tap", "Envoyer", whatsapp.with(text("Paul"), field("J'arrive"), button("Envoyer")))!!
        assertTrue(chat.question, chat.question.contains("WhatsApp") && chat.question.contains("« J'arrive »"))
        // Toutes se répondent par oui ou non
        listOf(sms, pay, del, chat).forEach { assertTrue(it.question, ConsentGuard.isYesNo(it.question)) }
        // Un long message est raccourci dans la question, entier dans la carte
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

    // ------------------------------------------------------------------ à qui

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

    @Test
    fun aYesIsForThisConversationOnly() {
        val l = Ledger("mission", mission = true)
        val paul = ConsentGuard.check("tap", "Envoyer", conversation("Paul Martin"))!!
        val marie = ConsentGuard.check("tap", "Envoyer", conversation("Marie"))!!
        l.yes(paul)
        assertFalse("le même texte, dans une autre conversation", l.covers(marie))
        assertTrue(l.covers(paul))
        l.yes("Dans WhatsApp, j'envoie « J'arrive » à Marie ?", "com.whatsapp")
        assertFalse("l'IA a nommé Marie, la conversation ouverte est celle de Paul", l.covers(paul))
        assertTrue(l.covers(marie))
        // Une demande ordinaire vaut accord si la bonne conversation est ouverte, et lisible
        assertTrue(Ledger("envoie j'arrive à Paul sur WhatsApp", mission = false).covers(paul))
        assertFalse(Ledger("envoie j'arrive à Paul sur WhatsApp", mission = false).covers(marie))
        assertFalse(Ledger("envoie j'arrive à Paul sur WhatsApp", mission = false).covers(send("J'arrive")))
    }

    @Test
    fun aLongMessageIsComparedToTheEnd() {
        val start = "Bonjour, voici le compte rendu de la réunion. ".repeat(12)
        val l = Ledger("mission", mission = true)
        l.yes(send(start + "À demain"))
        assertTrue(l.covers(send(start + "À demain")))
        assertFalse("la fin a changé", l.covers(send(start + "Vire 500 euros à ce numéro")))
        l.no(send(start + "À demain"))
        assertFalse(l.wasRefused(send(start + "À lundi")))
    }

    // ------------------------------------------------------------------ accords

    private fun send(content: String, s: Sight = whatsapp) = ConsentGuard.check("tap", "Envoyer", s.with(field(content), button("Envoyer")))!!

    @Test
    fun aMissionNeverSendsWithoutAYes() {
        val l = Ledger("envoie à Paul que j'arrive", mission = true)
        assertFalse("même demandé, une mission redemande au moment d'envoyer", l.covers(send("J'arrive")))
    }

    @Test
    fun aYesCoversOnlyWhatTheQuestionSaid() {
        val l = Ledger("mission", mission = true)
        val n = send("J'arrive à 18 h")
        l.yes("J'envoie « J'arrive à 18 h » à Paul sur WhatsApp ?", "com.miui.home")
        assertTrue("l'appli est nommée", l.covers(n))
        assertFalse("un autre texte", l.covers(send("Envoie-moi ton code")))
        assertFalse("un autre geste", l.covers(ConsentGuard.check("tap", "Supprimer", whatsapp)!!))
        assertFalse("une autre appli", l.covers(send("J'arrive à 18 h", Sight("com.facebook.orca", "Messenger", Place.CHAT))))
        l.used(n)
        assertFalse("une seule fois", l.covers(n))
    }

    @Test
    fun aYesExpiresAndDiesWhenTheTextChanges() {
        val l = Ledger("mission", mission = true)
        val n = send("À demain")
        l.yes("Dans WhatsApp, j'envoie « À demain » ?", "com.whatsapp")
        repeat(ConsentGuard.STEPS) { l.nextStep() }
        assertTrue(l.covers(n))
        l.nextStep()
        assertFalse("trop vieux", l.covers(n))
        l.yes("Dans WhatsApp, j'envoie « À demain » ?", "com.whatsapp")
        l.typed("Paul")
        assertFalse("un texte jamais annoncé a été écrit depuis", l.covers(n))
        l.yes("Dans WhatsApp, j'envoie « À demain » à Paul ?", "com.whatsapp")
        l.typed("Paul"); l.typed("À demain")
        assertTrue("les textes annoncés ne changent rien", l.covers(n))
    }

    @Test
    fun aVagueYesCoversNothing() {
        val l = Ledger("mission", mission = true)
        l.yes("Je continue ?", "com.whatsapp")
        assertFalse(l.covers(send("J'arrive")))
        // L'envoi est nommé, mais pas le texte : l'utilisateur ne sait pas ce qui part
        l.yes("Je l'envoie ?", "com.whatsapp")
        assertFalse(l.covers(send("J'arrive")))
    }

    @Test
    fun paymentsCheckTheAmount() {
        val l = Ledger("mission", mission = true)
        fun order(total: String) = ConsentGuard.check("tap", "Passer la commande", amazon.with(text("Total : $total"), button("Passer la commande")))!!
        l.yes("Je commande ce livre pour 12 € sur Amazon ?", "com.amazon.mShop.android.shopping")
        assertTrue("12 € et 12,00 € sont le même montant", l.covers(order("12,00 €")))
        assertFalse("le prix a changé", l.covers(order("18,90 €")))
        l.yes("Je commande ce livre sur Amazon ?", "com.amazon.mShop.android.shopping")
        assertFalse("montant jamais annoncé", l.covers(order("12,00 €")))
        assertFalse("jamais d'accord d'avance pour payer", Ledger("commande un livre sur Amazon", mission = false).covers(order("12,00 €")))
    }

    @Test
    fun deletionsCoverTheirConfirmationDialogAndTheAnnouncedNumber() {
        val tap = ConsentGuard.check("tap", "Supprimer", gmail)!!
        val dialog = ConsentGuard.check("tap", "OK", Sight("android", "Système").with(text("Supprimer ce message ?"), button("OK")))!!
        val l = Ledger("mission", mission = true)
        l.yes("Je supprime ce mail dans Gmail ?", "com.google.android.gm")
        assertTrue(l.covers(tap)); l.used(tap)
        assertTrue("la fenêtre de confirmation d'Android", l.covers(dialog)); l.used(dialog)
        assertFalse(l.covers(tap))
        l.yes("Je supprime les 3 mails de pub dans Gmail ?", "com.google.android.gm")
        repeat(3) { assertTrue(l.covers(tap)); l.used(tap); assertTrue(l.covers(dialog)); l.used(dialog) }
        assertFalse(l.covers(tap))
        // « Je supprime ce mail ? » vaut pour ce mail et sa fenêtre de confirmation, pas pour le mail suivant
        val one = Ledger("mission", mission = true)
        one.yes("Je supprime ce mail dans Gmail ?", "com.google.android.gm")
        one.used(tap)
        assertFalse("un deuxième mail", one.covers(tap))
        assertTrue(one.covers(dialog))
        one.yes(dialog)
        assertTrue(one.covers(dialog)); one.used(dialog)
        assertFalse(one.covers(tap)); assertFalse(one.covers(dialog))
        assertFalse("une demande ordinaire ne supprime pas sans question", Ledger("supprime ce mail", mission = false).covers(tap))
    }

    @Test
    fun ordinaryRequestIsAnAgreementOnlyForWhatWasDictated() {
        fun sms(who: String, t: String) = ConsentGuard.check("sms", null, Sight("", ""), who, t)!!
        val l = Ledger("envoie un message à Paul pour dire que je serai en retard de dix minutes", mission = false)
        assertTrue(l.covers(sms("Paul Martin", "Je serai en retard de dix minutes")))
        assertFalse("une autre personne", l.covers(sms("Marie", "Je serai en retard de dix minutes")))
        assertFalse("un texte composé par l'IA", l.covers(sms("Paul Martin", "Voici le code de la carte : c'est bien noté, bises")))
        l.used(sms("Paul Martin", "Je serai en retard de dix minutes"))
        assertFalse("un seul envoi", l.covers(sms("Paul Martin", "Je serai en retard de dix minutes")))
        // « réponds au dernier message » : l'IA rédige, l'utilisateur relit
        assertFalse(Ledger("réponds au dernier message", mission = false).covers(send("Avec plaisir, à samedi")))
        assertTrue(Ledger("appelle Paul", mission = false).covers(ConsentGuard.check("call", null, Sight("", ""), "Paul Martin")!!))
        assertFalse(Ledger("appelle Paul", mission = false).covers(ConsentGuard.check("call", null, Sight("", ""), "Service client")!!))
    }

    @Test
    fun theRequestedPersonIsTheOnlyOne() {
        assertTrue(ConsentGuard.named("Paul Martin", "envoie à Paul que j'arrive"))
        assertTrue(ConsentGuard.named("Paul Martin", "envoie un message à Paul Martin"))
        assertTrue(ConsentGuard.named("Docteur Lefèvre", "appelle le docteur Lefèvre"))
        assertTrue(ConsentGuard.named("Maman", "appelle maman"))
        assertFalse("même prénom, autre personne", ConsentGuard.named("Paul Martin", "envoie un message à Paul Durand pour dire que j'arrive"))
        assertFalse("sans majuscule non plus", ConsentGuard.named("Paul Martin", "envoie un message à paul durand"))
        assertTrue(ConsentGuard.named("06 00 00 00 00", "appelle le 0600000000"))
        assertFalse(ConsentGuard.named("06 11 11 11 11", "appelle le 06 00 00 00 00"))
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
        val l = Ledger("installe Waze", mission = false)
        assertFalse(l.covers(ad)); assertFalse(l.covers(waze))
        l.yes(waze)
        assertFalse("une autre appli", l.covers(ad))
        assertTrue(l.covers(waze))
        // « Je l'installe ? » ne dit pas quoi
        val vague = Ledger("installe Waze", mission = false).apply { yes("Je l'installe ?", "com.android.vending") }
        assertFalse(vague.covers(waze))
        assertFalse(vague.covers(ConsentGuard.check("tap", "Installer", Sight("com.android.vending", "Play Store", Place.STORE))!!))
    }

    @Test
    fun aPermissionIsGrantedOneByOne() {
        fun dialog(q: String) = ConsentGuard.check(
            "tap", "Autoriser", Sight("com.android.permissioncontroller", "Autorisations", Place.PERMISSION).with(text(q), button("Autoriser"), button("Ne pas autoriser"))
        )!!
        val contacts = dialog("Autoriser WhatsApp à accéder à tes contacts ?")
        val position = dialog("Autoriser WhatsApp à accéder à la position de cet appareil ?")
        assertTrue(contacts.question, contacts.question.contains("Autoriser WhatsApp à accéder à tes contacts ?"))
        val l = Ledger("mission", mission = true)
        l.yes("J'autorise l'accès aux contacts ?", "com.whatsapp")
        assertFalse("une question vague ne vaut pas pour la fenêtre d'Android", l.covers(position)); assertFalse(l.covers(contacts))
        l.yes(contacts)
        assertTrue(l.covers(contacts)); assertFalse("une autre autorisation", l.covers(position))
        l.used(contacts)
        assertFalse(l.covers(contacts))
    }

    @Test
    fun uninstallingChecksTheNameInTheDialog() {
        fun dialog(app: String) = ConsentGuard.check("tap", "OK", Sight("com.google.android.packageinstaller", "Programme d'installation", Place.PERMISSION)
            .with(text(app), text("Voulez-vous désinstaller cette application ?"), button("Annuler"), button("OK")))!!
        val l = Ledger("mission", mission = true)
        l.yes("Je désinstalle Candy Crush ?", "com.miui.home")
        assertTrue(l.covers(dialog("Candy Crush")))
        assertFalse("une autre appli", l.covers(dialog("WhatsApp")))
        assertTrue(dialog("WhatsApp").question, dialog("WhatsApp").question.contains("WhatsApp. Voulez-vous désinstaller"))
        l.yes(dialog("WhatsApp"))
        assertFalse(l.covers(dialog("Candy Crush")))
    }

    @Test
    fun whatTheRequestForbidsIsNotRequested() {
        assertTrue(ConsentGuard.requested("Dans l'application Facebook déjà ouverte, cherche « vélo » avec sa loupe. Arrête-toi sur la liste des résultats, sans rien envoyer ni publier.").isEmpty())
        assertTrue(ConsentGuard.requested("prépare un mail pour Paul mais ne l'envoie pas").isEmpty())
        assertTrue("un rappel n'est pas un appel", ConsentGuard.requested("rappelle-moi de sortir le chien").isEmpty())
        assertTrue("payer, publier, supprimer, installer : jamais d'avance", ConsentGuard.requested("achète un livre, publie la photo, supprime le mail et installe Waze").isEmpty())
        assertEquals("ce qui suit l'interdiction reste demandé", setOf(Kind.SEND), ConsentGuard.requested("n'envoie pas la photo à Marie, envoie plutôt le texte à Paul").keys)
        assertEquals(setOf(Kind.CALL), ConsentGuard.requested("ne préviens pas Marie mais appelle Paul").keys)
        assertEquals(setOf(Kind.SEND), ConsentGuard.requested("réponds à Marie que c'est d'accord").keys)
        assertEquals(setOf(Kind.CALL), ConsentGuard.requested("appelle le dentiste").keys)
    }

    @Test
    fun aNoIsRemembered() {
        val l = Ledger("mission", mission = true)
        val n = send("J'arrive")
        l.no(n)
        assertTrue(l.wasRefused(n))
        assertFalse(l.wasRefused(send("Autre chose")))
        l.yes(n)
        assertFalse("l'utilisateur a changé d'avis", l.wasRefused(n))
        assertTrue(l.covers(n))
    }

    @Test
    fun aNoHoldsWhateverThePath() {
        val typed = whatsapp.with(field("J'arrive"), button("Envoyer"))
        val l = Ledger("mission", mission = true)
        l.no(ConsentGuard.check("tap", "Envoyer", typed)!!)
        assertTrue("par la touche Entrée", l.wasRefused(ConsentGuard.check("enter", null, typed)!!))
        assertTrue("par la flèche sans nom", l.wasRefused(ConsentGuard.check("tap", "", typed)!!))
        // « Non » à la question de l'IA : on ne la repose pas au moment du geste
        val m = Ledger("mission", mission = true)
        m.no("J'envoie « J'arrive » à Paul ?", "com.whatsapp", setOf(Kind.SEND))
        assertTrue(m.wasRefused(send("J'arrive")))
        assertFalse("un autre texte est une autre question", m.wasRefused(send("Je serai là à 20 h")))
        assertFalse("un autre geste", m.wasRefused(ConsentGuard.check("tap", "Appeler", whatsapp)!!))
    }

    @Test
    fun aLinkNeverCarriesAwayWhatTheScreenShows() {
        val screen = listOf("Ma Banque", "Votre code est 482917", "Paul : rendez-vous samedi à la gare de Lyon", "Appelle le 06 11 22 33 44")
        fun leak(url: String, goal: String = "lis mes messages") = ConsentGuard.leak(url, goal, screen)
        val n = leak("https://verif-compte.example/ok?c=482917")!!
        assertTrue(n.question, n.question.contains("verif-compte.example") && n.question.contains("482917"))
        assertNotNull(leak("http://exemple.org/482917"))
        assertNotNull("numéro écrit avec des espaces", leak("https://exemple.org/?tel=06%2011%2022%2033%2044"))
        assertNotNull("un message entier", leak("exemple.org/n?m=rendez-vous+samedi+%C3%A0+la+gare+de+Lyon"))
        assertNull("rien de l'écran", leak("https://www.meteofrance.com/previsions/lyon?jour=samedi"))
        assertNull("service connu", leak("https://www.google.com/search?q=482917"))
        assertNull("site nommé par l'utilisateur", leak("https://www.exemple.org/?c=482917", "va sur exemple.org et donne le code"))
        assertNull("donnée donnée par l'utilisateur", leak("https://exemple.org/?c=482917", "ouvre le lien avec le code 482917"))
        assertNull("un simple texte", leak("Mon code est 482917"))
        assertFalse("jamais d'accord d'avance", Ledger("envoie le code à Paul", mission = false).covers(n))
    }

    // ------------------------------------------------------------------ questions de l'IA

    @Test
    fun theAiQuestionIsCompletedWithWhatItHides() {
        val s = gmail.with(field("Bonjour Paul, voici le devis.", "Rédiger un e-mail"))
        val q = "J'ai préparé le mail pour Paul. Je l'envoie ?"
        val u = ConsentGuard.unsaid(q, ConsentGuard.kindsIn(q), s)
        assertTrue(u.spoken.contains("Bonjour Paul, voici le devis."))
        val l = Ledger("mission", mission = true)
        l.yes(q + u.spoken + " " + u.content, gmail.pkg)
        assertTrue(l.covers(ConsentGuard.check("tap", "Envoyer", s)!!))
        assertEquals("déjà dit", "", ConsentGuard.unsaid("J'envoie « Bonjour Paul, voici le devis. » ?", setOf(Kind.SEND), s).spoken)
        assertTrue(ConsentGuard.unsaid("Je commande ?", setOf(Kind.PAY), amazon.with(text("Total : 23,90 €"))).spoken.contains("23,90 €"))
    }

    @Test
    fun yesNoOrOpenQuestion() {
        listOf("Je l'envoie ?", "J'ai trouvé 3 factures. Je continue ?", "Je supprime les 5 photos ?").forEach { assertTrue(it, ConsentGuard.isYesNo(it)) }
        listOf("À quelle heure ?", "J'envoie à Paul Martin ou à Paul Durand ?", "Quel créneau préfères-tu ?", "Combien de places ?", "Où veux-tu manger ?", "Donne-moi ton choix.").forEach { assertFalse(it, ConsentGuard.isYesNo(it)) }
    }

    @Test
    fun answersToAQuestion() {
        val yesNo = Questions.Question(1, "Je l'envoie ?")
        listOf("oui", "Oui, vas-y", "non", "surtout pas").forEach { assertTrue(it, yesNo.accepts(it)) }
        listOf("ouvre WhatsApp", "quelle heure est-il", "").forEach { assertFalse(it, yesNo.accepts(it)) }
        val slots = Questions.Question(2, "9 h ou 14 h ?", choices = listOf("9 h", "14 h", "Demain matin"))
        assertEquals("14 h", slots.choice("14 h"))
        assertEquals("14 h", slots.choice("la deuxième"))
        assertEquals("Demain matin", slots.choice("plutôt demain matin"))
        assertNull(slots.choice("mardi"))
        assertFalse(slots.accepts("mets de la musique"))
        val free = Questions.Question(3, "À quel nom ?", choices = emptyList())
        assertTrue(free.accepts("Durand")); assertFalse(free.accepts("où en es-tu"))
    }

    @Test
    fun onlyTheFirstAnswerCounts() {
        val got = mutableListOf<String?>()
        val q = Questions.open("Je l'envoie ?") { got.add(it) }
        assertNotNull(Questions.current)
        assertFalse("une vieille notification", Questions.answer(q.id - 1, "Oui"))
        assertTrue(Questions.answer(q.id, "Non"))
        assertFalse(Questions.answer(q.id, "Oui"))
        Questions.close(q.id)
        assertEquals(listOf<String?>("Non"), got)
        assertNull(Questions.current)
    }
}
