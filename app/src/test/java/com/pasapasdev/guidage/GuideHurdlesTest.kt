package com.pasapasdev.guidage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ce que personne n'avait prévu : une publicité par-dessus l'appli, des profils, un album déjà ouvert, la touche du clavier que l'IA oublie,
 * une demande qui veut dire plusieurs choses, une consigne à revoir. Chaque cas vient d'un vrai téléphone.
 */
class GuideHurdlesTest {

    private companion object {
        const val GMAIL = "com.google.android.gm"
        const val TRAIN = "com.vsct.vsc.mobile.horaireetresa.android"
        const val FILMS = "com.netflix.mediaclient"
    }

    private fun tap(vararg on: String, say: String = "") = GuideStep(Act.TAP, on.toList(), say = say)
    private fun type(vararg on: String, say: String = "", text: String = "") = GuideStep(Act.TYPE, on.toList(), say = say, text = text)
    private fun pick(say: String) = GuideStep(Act.PICK, say = say)
    private fun end(say: String) = GuideStep(Act.END, say = say)
    private fun open(app: String) = GuideStep(Act.OPEN, app = app)
    private fun GuidePlanner.first(goal: String) = ask(GuidePlanner.Request(goal, null))!!
    private fun Phone.texts() = cards.map { it.second.text }.fold(emptyList<String>()) { l, t -> if (l.lastOrNull() == t) l else l + t }

    /** L'utilisateur fait [what] dès que cette consigne s'affiche. */
    private fun Phone.on(text: String, after: Long = 1200, what: Phone.() -> Unit) {
        fun watch() { at(100) { if (cards.lastOrNull()?.second?.text == text) at(after) { what() } else watch() } }
        watch()
    }

    // ------------------------------------------------------------------ la touche du clavier

    private fun mails(): Phone {
        val inbox = Page(GMAIL, "Ouvrir le panneau de navigation", "Rechercher dans les messages", "Principale", "Nouveau message")
        val search = Page(GMAIL, "Revenir en arrière", "De", "À", fields = listOf("Rechercher dans les messages.")).apply {
            zones["Revenir en arrière"] = Zone(20, 120, 140, 240); zones["De"] = Zone(40, 300, 200, 390); zones["À"] = Zone(220, 300, 380, 390)
            focus = "Rechercher dans les messages."; key = "Rechercher"
        }
        val found = Page(GMAIL, "Revenir en arrière", "Facture de décembre", "Facture de novembre", "Facture d'octobre")
        return Phone(inbox).apply { apps["Gmail"] = GMAIL; fronts[GMAIL] = inbox; link(inbox, "Rechercher dans les messages", search); link(search, KEY_NAME, found) }
    }

    /** « Manque une étape : appuyer sur la loupe en bas à droite. » L'IA ne l'a pas donnée. */
    @Test
    fun theSearchKeyIsShownEvenWhenTheAiForgetsIt() {
        for (rest in listOf(listOf(end("Tes mails sont là.")), listOf(pick("Touche le mail que tu cherches."), end("C'est lui.")), listOf(tap("Facture de novembre"), end("C'est lui.")))) {
            val phone = mails()
            val ai = Ai(phone, listOf(tap("Rechercher dans les messages"), type("Rechercher dans les messages", say = "Écris le mot que tu cherches.")) + rest)
            phone.on("Écris le mot que tu cherches.") { types("Rechercher dans les messages.", "facture") }
            phone.on("Touche le mail que tu cherches.") { touch("Facture de novembre") }
            val r = GuideRunner("retrouver un mail", phone, ai, acts = true).run(ai.first("retrouver un mail"))
            val card = phone.cards.firstOrNull { it.second.zone == KEY }
            assertEquals("${phone.texts()}", "Quand tu as fini d'écrire, touche la loupe du clavier. C'est en bas à droite.", card?.second?.said)
            assertEquals("${phone.texts()}", rest.last().say, r.text)
            assertTrue("le clavier n'a été touché qu'une fois", phone.touches.count { it.second == KEY_NAME } == 1)
            assertEquals("aucune autre demande", 1, ai.asked.size)
            assertTrue("la touche fait partie du trajet retenu", r.steps.any { it.act == Act.ENTER })
        }
    }

    /** L'IA l'a donnée, et Guidâge a écrit lui-même : rien à « finir d'écrire ». */
    @Test
    fun theKeyIsShownWhenGuidageWrote() {
        val start = Page(SETTINGS, "Wi-Fi", "Rechercher un réglage")
        val search = Page(SETTINGS, "Effacer", fields = listOf("Rechercher")).apply { focus = "Rechercher"; key = "Rechercher" }
        val found = Page(SETTINGS, "Batterie", "Économiseur de batterie")
        val phone = Phone(start).apply { link(start, "Rechercher un réglage", search); link(search, KEY_NAME, found) }
        val ai = Ai(phone, listOf(tap("Rechercher un réglage"), type("Rechercher", text = "batterie"), GuideStep(Act.ENTER, say = "Valide avec ton clavier."), tap("Batterie"), end("Voilà.")))
        val r = GuideRunner("voir la batterie", phone, ai, acts = true).run(ai.first("voir la batterie"))
        assertEquals("${phone.texts()}", "Voilà.", r.text)
        assertEquals("En bas à droite, touche la loupe du clavier.", phone.cards.first { it.second.zone == KEY }.second.said)
    }

    /** Mot de passe, code, banque, santé : le clavier n'est pas regardé. La consigne reste là, sans anneau. */
    @Test
    fun theKeyboardIsNotLookedAtWhenItIsPrivate() {
        fun run(label: String, secret: Boolean = false, hidden: Boolean = false): Phone {
            val page = Page(SETTINGS, "Aide", fields = listOf(label)).apply { focus = label; key = "OK" }
            val looked = ArrayList<String>()
            val inner = Phone(page).apply { obeys = false; on("Touche la flèche ou la coche du clavier.") { press(); at(300) { go(Page(SETTINGS, "C'est bon", "Suite", "Fin")) } } }
            val device = object : GuideDevice by inner {
                override fun enterKey(): EnterKey? { looked.add(label); return inner.enterKey() }
                override fun screen() = inner.screen().let { s -> if (!secret) s else GuideScreen(s.pkg, s.spots.map { if (it.editable) it.copy(password = true) else it }, s.width, s.height, s.shade, s.keyboardTop) }
            }
            val ai = Ai(inner, listOf(GuideStep(Act.ENTER), end("Voilà."))).apply { if (hidden) hides = { true } }
            val r = GuideRunner("valider", device, ai, acts = true).run(ai.first("valider"))
            assertEquals("$label ${inner.texts()}", "Voilà.", r.text)
            assertEquals(label, emptyList<String>(), looked)
            assertTrue(inner.cards.none { it.second.zone == KEY })
            return inner
        }
        run("Mot de passe", secret = true)
        run("Code de vérification")
        run("Montant", hidden = true)
    }

    /** Un message ne se valide pas au clavier : Envoyer est dans l'appli. */
    @Test
    fun aMessageIsNotSentByTheKeyboard() {
        val chat = Page(WHATSAPP, "#Marie", "Joindre", fields = listOf("Message")).apply { key = "Entrée" }
        val phone = Phone(chat)
        val ai = Ai(phone, listOf(type("Message"), end("Touche Envoyer quand tu veux.")))
        phone.on("Écris ton message. Par exemple : Bonjour, comment vas-tu ?") { types("Message", "Coucou") }
        val r = GuideRunner("écrire à Marie", phone, ai, acts = true).run(ai.first("écrire à Marie"))
        assertEquals("${phone.texts()}", GuideRunner.End.DONE, r.end)
        assertFalse("${phone.texts()}", phone.cards.any { it.second.zone == KEY })
    }

    /** Le clavier s'est fermé avant la recherche : Guidâge montre comment le rouvrir. */
    @Test
    fun aKeyboardClosedTooEarlyIsOpenedAgain() {
        val phone = mails().apply { obeys = false }
        val search = phone.run { page.opens.getValue("Rechercher dans les messages")(); page }
        val ai = Ai(phone, listOf(type("Rechercher dans les messages", say = "Écris le mot que tu cherches."), GuideStep(Act.ENTER), end("Voilà.")), first = 100)
        phone.at(1000) { phone.types("Rechercher dans les messages.", "facture") }
        phone.at(4000) { search.focus = ""; phone.marks.window = phone.clock }
        phone.on(GuideText.REOPEN) { touch("Rechercher dans les messages.") }
        phone.at(20_000) { phone.press() }
        val r = GuideRunner("retrouver un mail", phone, ai, acts = true).run(ai.first("retrouver un mail"))
        assertTrue("${phone.texts()}", GuideText.REOPEN in phone.texts())
        assertEquals("${phone.texts()}", "Voilà.", r.text)
    }

    // ------------------------------------------------------------------ une fenêtre s'est ouverte d'elle-même

    private fun train(vararg ad: String, cross: Zone? = Zone(940, 150, 1060, 270)): Phone {
        val home = Page(TRAIN, "Départ", "Arrivée", "Rechercher un billet", "Mes voyages")
        val form = Page(TRAIN, "Aller simple", "Aller-retour", "Valider le trajet")
        val offer = Page(TRAIN, *ad).apply { if (cross != null) zones[ad.last()] = cross }
        return Phone(offer).apply { apps["SNCF Connect"] = TRAIN; fronts[TRAIN] = offer; link(offer, ad.last(), home); link(home, "Rechercher un billet", form) }
    }

    /** « Une page pop-up s'affiche, et elle peut être fermée avec la croix en haut à droite. » */
    @Test
    fun anAdvertisementIsClosedFirst() {
        val cross = Zone(940, 150, 1060, 270)
        for ((phone, text) in listOf(
            train("#Avantage Senior", "J'en profite", "Fermer") to "Une fenêtre s'est ouverte. Ferme-la avec la croix.",
            train("#Nouveauté", "Découvrir", "Plus tard", cross = null) to "Une fenêtre s'est ouverte. Pour continuer, touche « Plus tard ».",
            train("#Vos cookies", "Tout accepter", "Continuer sans accepter", cross = Zone(600, 1900, 1060, 1990)) to "Une fenêtre s'est ouverte. Pour continuer, touche « Continuer sans accepter »."
        )) {
            val ai = Ai(phone, listOf(open("SNCF Connect"), tap("Rechercher un billet"), end("Choisis ton train.")))
            val r = GuideRunner("acheter un billet de train", phone, ai, acts = true, free = setOf(TRAIN)).run(ai.first("acheter un billet de train"), "SNCF Connect")
            assertEquals("${phone.texts()}", "Choisis ton train.", r.text)
            assertTrue("${phone.texts()}", text in phone.texts())
            assertEquals("la croix, puis le bouton ${phone.touches} ${phone.cards}", 2, phone.touches.size)
            assertEquals("l'IA n'a pas eu à regarder", 1, ai.asked.size)
            assertEquals("la publicité ne fait pas partie du trajet", listOf(Act.OPEN, Act.TAP, Act.END), r.steps.map { it.act })
            if (text.endsWith("croix.")) assertEquals("En haut à droite", phone.cards.first { it.second.zone == cross }.second.place)
        }
    }

    /** La croix d'une page que l'utilisateur vient d'ouvrir n'est pas celle d'une publicité : la toucher, ce serait tout perdre. */
    @Test
    fun theCrossOfThePageOneIsWorkingOnIsLeftAlone() {
        val chat = Page(WHATSAPP, "#Marie", "Joindre", "Appel vidéo", fields = listOf("Message"))
        val ready = Page(WHATSAPP, "Fermer", "Recadrer", "Texte", "Dessin").apply { zones["Fermer"] = Zone(20, 120, 140, 240) }
        val sent = Page(WHATSAPP, "#Marie", "Transférer", "Joindre", "Appel vidéo")
        val phone = Phone(chat).apply { link(chat, "Joindre", ready) }
        phone.at(9000) { ready.labels = listOf("Fermer", "Recadrer", "Texte", "Dessin", "Envoyer"); phone.link(ready, "Envoyer", sent); phone.marks.content = phone.clock }
        val ai = Ai(phone, listOf(tap("Joindre"), tap("Envoyer"), end("C'est parti.")), null)
        val r = GuideRunner("envoyer une photo", phone, ai, acts = true).run(ai.first("envoyer une photo"))
        assertEquals("${phone.texts()}", "C'est parti.", r.text)
        assertEquals(listOf("Joindre", "Envoyer"), phone.touches.map { it.second })
        assertFalse("${phone.texts()}", phone.texts().any { "fenêtre" in it })
    }

    // ------------------------------------------------------------------ plusieurs profils, plusieurs comptes

    /** « Quand il y a plusieurs profils, laisse le choix, indique-les de manière générale. » */
    @Test
    fun profilesAreShownTogetherAndTheChoiceIsLeft() {
        fun page() = Page(FILMS, "#Qui est-ce ?", "Léa", "Papy", "Mamie", "Ajouter un profil").apply {
            zones["Léa"] = Zone(150, 700, 500, 1150); zones["Papy"] = Zone(580, 700, 930, 1150); zones["Mamie"] = Zone(150, 1250, 500, 1700); zones["Ajouter un profil"] = Zone(580, 1250, 930, 1700)
        }
        for (first in listOf(tap("Léa", say = "Touche ton profil."), pick("Choisis ton profil."), tap("Rechercher"))) {
            val who = page()
            val home = Page(FILMS, "Accueil", "Rechercher", "Téléchargements")
            val search = Page(FILMS, "Retour", "Séries", "Films")
            val phone = Phone(who).apply { apps["Netflix"] = FILMS; fronts[FILMS] = who; link(who, "Papy", home); link(home, "Rechercher", search) }
            val ai = Ai(phone, listOf(open("Netflix"), first) + (if (first.on == listOf("Rechercher")) emptyList() else listOf(tap("Rechercher"))) + end("Cherche ton film."))
            phone.at(6000) { phone.touch("Papy") }
            val r = GuideRunner("regarder un film sur Netflix", phone, ai, acts = true, free = setOf(FILMS)).run(ai.first("regarder un film sur Netflix"), "Netflix")
            assertEquals("${phone.texts()}", "Cherche ton film.", r.text)
            assertEquals("aucun n'est montré à sa place", listOf("Papy", "Rechercher"), phone.touches.map { it.second })
            val card = phone.cards.first { it.second.zone != null }.second
            assertEquals("${phone.texts()}", Zone(150, 700, 930, 1700), card.zone)
            assertEquals("aucune autre demande", 1, ai.asked.size)
        }
    }

    /** Le nom est dans la demande : ce profil-là peut être entouré. */
    @Test
    fun aProfileNamedInTheRequestIsShown() {
        val who = Page(FILMS, "#Qui regarde ?", "Léa", "Papy").apply { zones["Léa"] = Zone(150, 700, 500, 1150); zones["Papy"] = Zone(580, 700, 930, 1150) }
        val home = Page(FILMS, "Accueil", "Rechercher", "Téléchargements")
        val phone = Phone(who).apply { link(who, "Papy", home) }
        val ai = Ai(phone, listOf(tap("Papy"), end("Voilà.")))
        assertEquals("Voilà.", GuideRunner("ouvrir le profil de Papy", phone, ai, acts = true).run(ai.first("ouvrir le profil de Papy")).text)
        assertEquals(who.zone("Papy"), phone.rings.first().second.zone)
    }

    // ------------------------------------------------------------------ l'endroit, rien que l'endroit

    /** « L'application entoure le mauvais endroit » : l'album était déjà ouvert, et une photo passait pour la galerie. */
    @Test
    fun anAlbumAlreadyOpenIsNotTheGalleryButton() {
        val photos = (1..9).map { "Photo prise le $it décembre" }
        val album = Page(WHATSAPP, "Fermer", "Récents", *photos.toTypedArray()).apply {
            zones["Fermer"] = Zone(20, 120, 140, 240); zones["Récents"] = Zone(400, 130, 700, 230)
            photos.forEachIndexed { k, p -> zones[p] = Zone(k % 3 * 360, 300 + k / 3 * 360, k % 3 * 360 + 356, 656 + k / 3 * 360) }
        }
        val ready = Page(WHATSAPP, "Recadrer", "Envoyer", fields = listOf("Ajouter une légende"))
        val chat = Page(WHATSAPP, "#Marie", "Appel vidéo", "Joindre", fields = listOf("Message"))
        val phone = Phone(chat).apply { link(chat, "Joindre", album); link(album, photos[4], ready); link(ready, "Envoyer", chat) }
        val ai = Ai(phone, listOf(tap("Joindre"), tap("Galerie", "Photos"), pick("Choisis ta photo."), tap("Envoyer"), end("Ta photo est partie.")), null)
        phone.on("Choisis ta photo.") { touch(photos[4]) }
        val r = GuideRunner("envoyer une photo à Marie", phone, ai, acts = true).run(ai.first("envoyer une photo à Marie"))
        assertEquals("${phone.texts()}", "Ta photo est partie.", r.text)
        assertEquals(listOf("Joindre", photos[4], "Envoyer"), phone.touches.map { it.second })
        assertTrue("aucune photo n'est entourée", phone.cards.none { c -> photos.any { album.zone(it) == c.second.zone } })
        assertEquals("aucune autre demande", 1, ai.asked.size)
    }

    /** Trois « Marie » dans la liste : Guidâge ne devine pas. */
    @Test
    fun theSameNameSeveralTimesIsLeftToTheUser() {
        val list = Page(WHATSAPP, "#Contacts", "Marie Dupont", "Marie Martin", "Marie Petit", "Paul")
        val chat = Page(WHATSAPP, "#Marie Martin", "Joindre", "Appel vidéo", fields = listOf("Message"))
        for (signals in listOf(Signals.CLICK, Signals.TOUCH)) {
            val phone = Phone(list, signals).apply { link(list, "Marie Martin", chat) }
            val ai = Ai(phone, listOf(tap("Marie"), tap("Joindre"), end("Choisis.")), null)
            phone.on(GuideText.SEVERAL) { touch("Marie Martin") }
            val r = GuideRunner("envoyer une photo à Marie", phone, ai, acts = true).run(ai.first("envoyer une photo à Marie"))
            assertEquals("$signals ${phone.texts()}", "Choisis.", r.text)
            assertEquals("$signals", listOf("Marie Martin", "Joindre"), phone.touches.map { it.second })
        }
    }

    // ------------------------------------------------------------------ envoyer un mail à Damien

    /** La demande de Florian, du début à la fin, sans IA : à qui, l'objet, le message, et chaque fois quoi écrire. */
    @Test
    fun aMailToSomeoneFromStartToEnd() {
        val gmail = InstalledApp("Gmail", GMAIL, roles = setOf(AppRole.MAIL))
        for (goal in listOf("je veux envoyer un mail à Damien", "envoyer un mail à Damien", "Comment envoyer un mail à Damien ?")) {
            val inbox = Page(GMAIL, "Ouvrir le panneau de navigation", "Rechercher dans les messages", "Principale", "Nouveau message")
            val mail = Page(GMAIL, "Revenir en arrière", "Joindre un fichier", "Envoyer", "#De", "#moi@exemple.fr", "#À", fields = listOf("", "Objet", "Rédigez un e-mail")).apply {
                zones["Revenir en arrière"] = Zone(20, 120, 140, 240); zones["Joindre un fichier"] = Zone(700, 120, 820, 240); zones["Envoyer"] = Zone(840, 120, 960, 240)
                zones["#De"] = Zone(40, 300, 140, 400); zones["#moi@exemple.fr"] = Zone(160, 300, 900, 400); zones["#À"] = Zone(40, 440, 140, 540)
                zones[""] = Zone(160, 440, 1000, 540); zones["Objet"] = Zone(40, 580, 1040, 680); zones["Rédigez un e-mail"] = Zone(40, 720, 1040, 1400)
                zones["Damien Petit"] = Zone(0, 560, W, 700); key = "Suivant"
            }
            val sent = Page(GMAIL, "Ouvrir le panneau de navigation", "Rechercher dans les messages", "Principale", "#Message envoyé", "Annuler", "Nouveau message")
            val phone = Phone(Page(HOME, "Gmail", "Chrome")).apply { apps["Gmail"] = GMAIL; fronts[GMAIL] = inbox; link(inbox, "Nouveau message", mail); link(mail, "Envoyer", sent) }
            val found = GuideLibrary.find(Phrases.goal(goal) ?: goal, listOf(gmail, InstalledApp("WhatsApp", WHATSAPP)))!!
            val ai = Ai(phone, null)
            fun Phone.write(field: String, text: String) { touch(field); at(300) { types(field, text, 120) } }
            phone.on("Écris « Damien ».") { write("", "Dami"); at(1500) { mail.labels = mail.labels + "Damien Petit"; marks.content = clock } }
            phone.on("Touche la bonne personne dans la liste.") { touch("Damien Petit"); at(300) { mail.labels = mail.labels - "Damien Petit"; mail.typed[""] = "Damien Petit"; marks.content = clock } }
            val subject = "Touche cette ligne, puis écris en deux ou trois mots de quoi parle ton mail."
            phone.obeys = false
            phone.on("Touche Nouveau message.") { touch("Nouveau message") }
            phone.on(subject) { write("Objet", "Des nouvelles") }
            phone.on("Quand tu as fini d'écrire, touche ici, puis écris ton message.") { write("Rédigez un e-mail", "Bonjour Damien") }
            phone.on("Quand tu as fini d'écrire, touche Envoyer, le mail part.") { touch("Envoyer") }
            val r = GuideRunner(goal, phone, ai, acts = true, free = setOf(GMAIL)).run(Route(found.steps, closed = true), "Gmail")
            assertEquals("$goal : ${phone.texts()}", "Ton mail est parti.", r.text)
            assertEquals("aucune IA", 0, ai.asked.size)
            assertEquals(listOf("Nouveau message", "", "Damien Petit", "Objet", "Rédigez un e-mail", "Envoyer"), phone.touches.map { it.second })
            val rings = phone.cards.mapNotNull { (_, c) -> c.zone?.let { z -> c.text to z } }.distinct()
            assertEquals("le bon champ chaque fois", mail.zone(""), rings.first { "Damien" in it.first }.second)
            assertEquals(mail.zone("Objet"), rings.first { it.first == subject }.second)
        }
    }

    /** « Une fois sur deux, il ne guide pas mais ouvre juste Gmail. » */
    @Test
    fun openingTheAppIsNotEnough() {
        val inbox = Page(GMAIL, "Rechercher dans les messages", "Principale", "Nouveau message")
        val mail = Page(GMAIL, "Joindre un fichier", "Envoyer", fields = listOf("Objet"))
        fun phone() = Phone(Page(HOME, "Gmail")).apply { apps["Gmail"] = GMAIL; fronts[GMAIL] = inbox; link(inbox, "Nouveau message", mail) }
        for (short in listOf(listOf(open("Gmail"), end("Gmail est ouvert.")), listOf(open("Gmail")))) {
            val phone = phone()
            val ai = Ai(phone, short, listOf(tap("Nouveau message"), end("Écris ton mail.")))
            val r = GuideRunner("envoyer un mail avec une photo", phone, ai, acts = true).run(ai.first("envoyer un mail avec une photo"))
            assertEquals("${phone.texts()}", "Écris ton mail.", r.text)
            assertEquals(2, ai.asked.size)
            assertTrue(ai.asked[1].missing, "l'application est ouverte" in ai.asked[1].missing)
        }
        // L'IA ne sait pas la suite : Guidâge le dit, au lieu de faire comme si c'était fini
        val phone = phone()
        val ai = Ai(phone, listOf(open("Gmail")), emptyList())
        val r = GuideRunner("envoyer un mail avec une photo", phone, ai, acts = true).run(ai.first("envoyer un mail avec une photo"))
        assertEquals(GuideRunner.End.FAILED, r.end)
        assertEquals("J'ai ouvert Gmail, mais je n'ai pas trouvé la suite. Redemande-moi avec d'autres mots.", r.text)
        // « Ouvre Gmail » : c'est tout ce qui était demandé
        val only = phone()
        val ai2 = Ai(only, listOf(open("Gmail"), end("Gmail est ouvert.")))
        assertEquals("Gmail est ouvert.", GuideRunner("ouvrir Gmail", only, ai2, acts = true).run(ai2.first("ouvrir Gmail")).text)
        assertEquals(1, ai2.asked.size)
    }

    // ------------------------------------------------------------------ une demande qui veut dire plusieurs choses

    /** « J'ai écrit amélioration image et tu m'as ouvert Canva. » */
    @Test
    fun aVagueRequestIsAQuestion() {
        val phone = Phone(Page(HOME, "Canva", "Photos"))
        val ai = Ai(phone, listOf(GuideStep(Act.ASK, listOf("Rendre une photo plus nette", "Agrandir une image", "Éclaircir une photo sombre"), say = "Que veux-tu améliorer ?"), open("Canva")))
        val r = GuideRunner("amélioration image", phone, ai, acts = true).run(ai.first("amélioration image"))
        assertEquals(GuideRunner.End.ASK, r.end)
        assertEquals("Que veux-tu améliorer ?", r.text)
        assertEquals(listOf("Rendre une photo plus nette", "Agrandir une image", "Éclaircir une photo sombre"), r.choices)
        assertTrue("rien ne s'est ouvert", phone.opened.isEmpty())
    }

    // ------------------------------------------------------------------ revoir la consigne d'avant

    /** La flèche « précédent » : la consigne d'avant, puis celle du moment, sans rien perdre. */
    @Test
    fun theInstructionBeforeCanBeSeenAgain() {
        val one = Page(SETTINGS, "Wi-Fi", "Affichage")
        val two = Page(SETTINGS, "#Affichage", "Luminosité", "Taille de police")
        val three = Page(SETTINGS, "#Taille de police", "Petit", "Grand")
        val phone = Phone(one).apply { obeys = false; link(one, "Affichage", two); link(two, "Taille de police", three) }
        val ai = Ai(phone, listOf(tap("Affichage", say = "Touche Affichage."), tap("Taille de police", say = "Touche Taille de police."), tap("Grand", say = "Touche Grand."), end("Tout est plus grand.")))
        val runner = GuideRunner("agrandir les lettres", phone, ai, acts = true)
        phone.at(2000) { phone.touch("Affichage") }
        phone.at(4000) { phone.touch("Taille de police") }
        phone.at(6000) { runner.back() }
        phone.at(8000) { runner.back() }
        phone.at(10_000) { runner.press() }
        phone.at(12_000) { runner.back() }
        // Revenir à l'écran d'avant, ou refaire le geste : la consigne du moment revient d'elle-même
        phone.at(14_000) { phone.touch("Grand"); three.labels = listOf("#Taille de police", "#Très grand", "Terminé"); phone.marks.content = phone.clock }
        val r = runner.run(ai.first("agrandir les lettres"))
        assertEquals("${phone.texts()}", "Tout est plus grand.", r.text)
        assertEquals(listOf("Touche Affichage.", "Touche Taille de police.", "Touche Grand.", "Touche Taille de police.", "Touche Affichage.", "Touche Grand.", "Touche Taille de police.", "Touche Grand."), phone.texts().dropWhile { it != "Touche Affichage." })
        val first = phone.cards.first { it.second.text == "Touche Affichage." }.second
        assertFalse("rien à revoir à la première consigne", first.back)
        assertTrue(phone.cards.first { it.second.text == "Touche Grand." }.second.back)
        val seen = phone.cards.filter { it.second.button == GuideText.RESUME }.map { it.second }
        assertEquals("« Continuer » ramène à la consigne du moment", 3, seen.size)
        assertNull("ce bouton n'est plus à l'écran", seen.first().zone)
        assertTrue("on peut encore remonter", seen[0].back)
        assertFalse("il n'y en a pas d'autre avant", seen[1].back)
        assertEquals("une seule demande à l'IA", 1, ai.asked.size)
    }

    /** Ce qui n'est pas une consigne (« Je regarde où c'est ») ne se revoit pas. */
    @Test
    fun onlyInstructionsAreKept() {
        val one = Page(SETTINGS, "Affichage", "Son")
        val two = Page(SETTINGS, "#Affichage", "Thème", "Veille")
        val phone = Phone(one).apply { link(one, "Affichage", two) }
        val ai = Ai(phone, listOf(tap("Affichage"), tap("Mode sombre"), end("Fini.")), listOf(tap("Thème", say = "Touche Thème."), end("Fini.")))
        val runner = GuideRunner("passer en sombre", phone, ai, acts = true)
        phone.on("Touche Thème.", after = 300) { runner.back() }
        runner.run(ai.first("passer en sombre"))
        val seen = phone.cards.first { it.second.button == GuideText.RESUME }.second
        assertEquals("Touche « Affichage ».", seen.text)
    }
}
