package com.pasapasdev.guidage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Les réponses prêtes qui se montrent dans l'appli ([GuideLibrary.answer]), suivies sur un téléphone simulé, sans aucune IA. */
class GuideAnswersTest {

    private companion object {
        const val PHOTOS = "com.google.android.apps.photos"
        const val INSTAGRAM = "com.instagram.android"
        const val DRIVE = "com.google.android.apps.docs"
        const val WORD = "com.microsoft.office.word"
        const val GMS = "com.google.android.gms"
        const val GOOGLE = "com.google.android.gms"
        fun app(name: String, pkg: String) = InstalledApp(name, pkg)
    }

    private fun steps(key: String, vararg apps: InstalledApp) = GuideLibrary.answer(key, apps.toList())!!.steps

    /** Dès que cette consigne est affichée, l'utilisateur fait [what], au bout d'une seconde. */
    private fun Phone.on(text: String, what: () -> Unit) {
        fun watch() { at(50) { if (cards.lastOrNull()?.second?.text == text) at(1000) { what() } else watch() } }
        watch()
    }
    private fun Phone.texts() = cards.map { it.second.text }.distinct()
    private fun Phone.card(text: String) = cards.last { it.second.text == text }.second

    // ------------------------------------------------------------------ rien à toucher, seulement à regarder

    /** « Une seule coche grise ? » : la consigne reste le temps de regarder, et la personne passe à la suite quand elle veut. */
    @Test
    fun whatIsToBeReadWaitsForThePerson() {
        val list = Page(WHATSAPP, "#WhatsApp", "Paul – Tu viens ? – 12:30", "Nouvelle discussion")
        val chat = Page(WHATSAPP, "Retour", "Paul", "Appel vidéo", "#Coucou – Envoyé", "#Tu es là ? – Envoyé", "Joindre", fields = listOf("Message")).apply {
            zones["Retour"] = Zone(0, 120, 120, 260); zones["Paul"] = Zone(130, 120, 800, 260); zones["Appel vidéo"] = Zone(820, 120, 960, 260)
        }
        val phone = Phone(Page(HOME, "WhatsApp"), Signals.TOUCH).apply { obeys = false; fronts[WHATSAPP] = list; link(list, "Paul – Tu viens ? – 12:30", chat) }
        val ai = Ai(phone, null)
        val goal = "savoir si on m'a bloqué sur WhatsApp"
        val runner = GuideRunner(goal, phone, ai, acts = true)
        val above = "Regarde tout en haut : plus de « en ligne », plus de photo ?"
        val below = "Regarde tes messages : une seule coche grise à chacun ?"
        phone.on("Touche la discussion avec cette personne.") { phone.touch("Paul – Tu viens ? – 12:30") }
        phone.on(above) { phone.at(20_000) { runner.press() } }
        phone.on(below) { runner.press() }
        // Demandé à l'accueil, ce trajet est trouvé comme les autres
        val r = runner.run(Route(GuideLibrary.find(goal, listOf(app("WhatsApp", WHATSAPP)))!!.steps, closed = true))
        assertEquals("${phone.cards}", "Les deux à la fois ? Tu es peut-être bloqué. Un seul signe ne prouve rien.", r.text)
        assertEquals(listOf("J'ouvre WhatsApp.", "Touche la discussion avec cette personne.", above, below), phone.texts())
        assertEquals("le haut de la discussion, avec la flèche et la photo", Zone(0, 120, 800, 260), phone.card(above).zone)
        assertEquals("le message le plus récent", chat.zone("#Tu es là ? – Envoyé"), phone.card(below).zone)
        assertEquals(GuideText.RESUME, phone.card(below).button)
        assertTrue("vingt secondes pour regarder", phone.cards.last { it.second.text == above }.first + 20_000 < phone.clock)
        assertEquals("sans IA", 0, ai.asked.size)
    }

    // ------------------------------------------------------------------ dans l'appli

    /** Ni « Sur cet appareil », ni rien à faire défiler : ces gestes ne s'affichent pas. */
    @Test
    fun screenshotsAreFoundInTheAlbums() {
        val photos = Page(PHOTOS, "#Photos", "Collections", "Rechercher")
        val albums = Page(PHOTOS, "#Collections", "Favoris", "Corbeille", "Captures d'écran")
        val album = Page(PHOTOS, "#Captures d'écran", "Photo 1", "Photo 2")
        val phone = Phone(Page(HOME, "Photos")).apply { apps["Photos"] = PHOTOS; fronts[PHOTOS] = photos; link(photos, "Collections", albums); link(albums, "Captures d'écran", album) }
        val ai = Ai(phone, null)
        val r = GuideRunner("où sont mes captures", phone, ai, acts = true).run(Route(steps(ReadyAnswers.WHERE, app("Photos", PHOTOS)), closed = true))
        assertEquals("${phone.cards}", "Voici tes captures d'écran.", r.text)
        assertEquals(listOf("Collections", "Captures d'écran"), phone.touches.map { it.second }); assertEquals(0, ai.asked.size)
    }

    /** Le compte ne se supprime pas ici : la personne décide seule, sur la dernière page. */
    @Test
    fun deletingAnAccountStopsBeforeTheEnd() {
        val feed = Page(INSTAGRAM, "Accueil", "Rechercher", "Profil"); val profile = Page(INSTAGRAM, "#marie", "Options", "Modifier le profil")
        val menu = Page(INSTAGRAM, "#Paramètres et activité", "Espace Comptes", "Enregistrements"); val center = Page(INSTAGRAM, "#Espace Comptes", "Profils", "Mot de passe et sécurité", "Informations personnelles")
        val mine = Page(INSTAGRAM, "#Informations personnelles", "Date de naissance", "Propriété et contrôle du compte"); val control = Page(INSTAGRAM, "#Propriété et contrôle du compte", "Contact légataire", "Désactivation ou suppression")
        val which = Page(INSTAGRAM, "#Désactivation ou suppression", "marie – Instagram", "Marie – Facebook"); val last = Page(INSTAGRAM, "#Désactiver ou supprimer", "Désactiver le compte", "Supprimer le compte", "Continuer")
        val phone = Phone(Page(HOME, "Instagram")).apply {
            apps["Instagram"] = INSTAGRAM; fronts[INSTAGRAM] = feed
            link(feed, "Profil", profile); link(profile, "Options", menu); link(menu, "Espace Comptes", center); link(center, "Informations personnelles", mine); link(mine, "Propriété et contrôle du compte", control)
            link(control, "Désactivation ou suppression", which); link(which, "marie – Instagram", last)
        }
        phone.on("Touche le compte à supprimer.") { phone.touch("marie – Instagram") }
        val ai = Ai(phone, null)
        val r = GuideRunner("supprimer un compte Instagram", phone, ai, acts = true).run(Route(steps(ReadyAnswers.INSTAGRAM, app("Instagram", INSTAGRAM)), closed = true))
        assertEquals("${phone.cards}", "Choisis Supprimer le compte, puis Continuer. Tu as trente jours pour changer d'avis.", r.text)
        assertEquals("rien n'est touché sur la dernière page", "marie – Instagram", phone.touches.last().second); assertEquals(0, ai.asked.size)
    }

    // ------------------------------------------------------------------ sur la page qu'un bouton vient d'ouvrir

    /** Google met plusieurs secondes à afficher sa page : rien ne dit « je ne vois pas » en attendant. */
    @Test
    fun aPageThatOpensSlowlyIsWaitedFor() {
        val loading = Page(GOOGLE, "#Vérification des informations…")
        val sign = Page(GOOGLE, "#Connexion", "Créer un compte", "Suivant", fields = listOf("Adresse e-mail ou téléphone"))
        val who = Page(GOOGLE, "#Pour qui ?", "Pour mon usage personnel", "Pour mon enfant")
        val name = Page(GOOGLE, "#Créer un compte Google", "Suivant", fields = listOf("Prénom", "Nom (facultatif)"))
        val next = Page(GOOGLE, "#Informations générales", "Jour", "Mois", "Année", "Suivant")
        val phone = Phone(Page("com.pasapasdev.guidage", "#Comment créer une adresse mail ?", "Créer mon adresse")).apply { link(sign, "Créer un compte", who); link(who, "Pour mon usage personnel", name); link(name, "Suivant", next) }
        phone.at(600) { phone.go(loading) }; phone.at(6000) { phone.go(sign) }
        phone.on("Touche ici, puis écris ton prénom.") { phone.types("Prénom", "Jeanne") }
        val ai = Ai(phone, null)
        val r = GuideRunner("créer une adresse mail", phone, ai, acts = true, patience = 10_000).run(Route(steps(ReadyAnswers.MAIL), closed = true))
        assertEquals("${phone.cards}", "Continue page par page : ta date de naissance, ton adresse, puis un mot de passe.", r.text)
        assertEquals("aucune autre phrase", emptyList<String>(), phone.texts().filter { it.startsWith("Je ne vois pas") || it.startsWith("Pour continuer") || it == GuideText.LOOKING })
        assertEquals(listOf("Créer un compte", "Pour mon usage personnel", "Prénom", "Suivant"), phone.touches.map { it.second }.distinct())
        assertEquals("aucune IA ne regarde une inscription", 0, ai.asked.size)
    }

    @Test
    fun aPdfIsFilledInDrive() {
        val pdf = Page(DRIVE, "#contrat.pdf", "Partager", "Modifier").apply { zones["Modifier"] = Zone(860, 2050, 1020, 2210) }
        val tools = Page(DRIVE, "Remplissage de formulaire", "Stylo", "Surligneur", "Enregistrer")
        val phone = Phone(pdf).apply { link(pdf, "Modifier", tools) }
        val r = GuideRunner("remplir un PDF", phone, Ai(phone, null), acts = true, patience = 10_000).run(Route(steps(ReadyAnswers.PDF_FILL), closed = true))
        assertEquals("Choisis le formulaire, le stylo ou le surligneur. À la fin, touche Enregistrer.", r.text)
        assertEquals("En bas à droite, touche Modifier.", phone.spoken.first())
    }

    /** « Je ne peux que surligner et dessiner » : pour changer le texte, c'est Word. */
    @Test
    fun thePdfTextIsChangedInWord() {
        for (asks in listOf(true, false)) {
            val pdf = Page(WORD, "#contrat.pdf", "Partager", "Modifier")
            val ask = Page(WORD, "#Word va convertir votre PDF", "Annuler", "OK")
            val doc = Page(WORD, "Enregistrer", "Annuler la frappe", "Rechercher", "Contrat de location")
            val phone = Phone(pdf).apply { link(pdf, "Modifier", if (asks) ask else doc); link(ask, "OK", doc) }
            val r = GuideRunner("modifier un PDF", phone, Ai(phone, null), acts = true, patience = 10_000).run(Route(steps(ReadyAnswers.PDF), closed = true))
            assertEquals("${phone.cards}", "Touche le texte et change-le. À la fin, enregistre-le en PDF.", r.text)
            assertEquals(if (asks) listOf("Modifier", "OK") else listOf("Modifier"), phone.touches.map { it.second })
        }
    }

    /** Un compte est déjà sur le téléphone : Android demande l'empreinte avant d'en ajouter un autre. Le guidage attend, puis reprend. */
    @Test
    fun theFingerprintDoesNotStopTheNewAddress() {
        val asks = listOf(
            Page("com.android.systemui", "#Confirmez votre empreinte", "#Touchez le capteur d'empreinte digitale", "Utiliser le schéma", "Annuler", shade = true),
            Page("com.android.systemui", "#Google Play services", "#Verify it's you", "Use PIN", shade = true),
            Page(SETTINGS, "#Saisissez votre code pour continuer", "1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "Effacer"),
            // Android ne laisse parfois rien lire de cette page
            Page("com.google.android.gms")
        )
        for (ask in asks) {
            val start = Page(GMS, "#Connexion", "Créer un compte", "Suivant", fields = listOf("Adresse e-mail ou téléphone"))
            val name = Page(GMS, "#Créer un compte Google", "Suivant", fields = listOf("Prénom", "Nom"))
            val birth = Page(GMS, "#Informations générales", "Suivant", fields = listOf("Jour", "Année"))
            val phone = Phone(ask).apply { link(start, "Créer un compte", name); link(name, "Suivant", birth) }
            // La personne cherche son doigt pendant vingt secondes
            phone.at(20_000) { phone.marks.touch = phone.clock; phone.go(start) }
            fun write() { phone.at(200) { if (phone.page === name && name.focus == "Prénom") phone.types("Prénom", "Marie") else write() } }
            write()
            val ai = Ai(phone, null)
            val r = GuideRunner("créer une adresse mail", phone, ai, acts = true, patience = 10_000).run(Route(steps(ReadyAnswers.MAIL), closed = true))
            val texts = phone.cards.map { it.second.text }.distinct()
            assertEquals("$texts", "Continue page par page : ta date de naissance, ton adresse, puis un mot de passe.", r.text)
            assertTrue("$texts", texts.any { it == if (ask.labels.isEmpty()) GuideText.OPENING else GuideText.LOCK })
            assertEquals("$texts", emptyList<String>(), texts.filter { it.startsWith("Je ne vois pas") || it == GuideText.LOST || it == GuideText.PRIVATE })
            assertEquals("Créer un compte", phone.touches.first().second)
            assertEquals("rien de cette vérification n'est montré à une IA", 0, ai.asked.size)
        }
    }

    // ------------------------------------------------------------------ quand il n'y a pas de trajet

    @Test
    fun withoutTheAppThereIsNothingToShow() {
        for (key in listOf(ReadyAnswers.WHERE, ReadyAnswers.BLOCKED, ReadyAnswers.INSTAGRAM, ReadyAnswers.FACEBOOK)) assertNull(key, GuideLibrary.answer(key, emptyList()))
        for (key in listOf(ReadyAnswers.CAPTURE, ReadyAnswers.COMPUTER, ReadyAnswers.QR, ReadyAnswers.HIDDEN)) assertNull("se dessine : $key", GuideLibrary.answer(key, listOf(app("WhatsApp", WHATSAPP))))
        // Supprimer un compte se lit d'abord : la demande n'ouvre pas Instagram toute seule
        assertNull(GuideLibrary.find("supprimer mon compte Instagram", listOf(app("Instagram", INSTAGRAM))))
    }

    /** Une main montre ce qui ne se dit pas bien : pousser la page, tirer le haut de l'écran. */
    @Test
    fun theHandShowsTheWayOfTheFinger() {
        fun finger(step: GuideStep): String {
            val phone = Phone(Page(SETTINGS, "Wi-Fi", "Bluetooth"))
            val runner = GuideRunner("essai", phone, Ai(phone, null), acts = true)
            phone.at(2000) { runner.stop() }
            runner.run(Route(listOf(step, GuideStep(Act.END)), closed = true))
            return phone.cards.first().second.finger
        }
        assertEquals("la page monte quand on va plus bas", "up", finger(GuideStep(Act.SCROLL, listOf("Système"))))
        assertEquals("down", finger(GuideStep(Act.SCROLL, listOf("Système"), dir = "up")))
        assertEquals("left", finger(GuideStep(Act.SWIPE, dir = "gauche")))
        assertEquals("shade", finger(GuideStep(Act.NOTIFICATIONS))); assertEquals("shade2", finger(GuideStep(Act.QUICK)))
        assertEquals("", finger(GuideStep(Act.TAP, listOf("Wi-Fi"))))
    }
}
