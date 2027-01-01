package com.pasapasdev.guidage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** « Montre-moi comment » : lire le trajet de l'IA pendant qu'il arrive, et reconnaître chaque bouton à l'écran. */
class GuideRouteTest {

    private val photo = """{"route":[{"do":"tap","on":["Joindre","Pièce jointe","Attach"],"at":"bas","say":"Touche le trombone."},""" +
        """{"do":"pick","say":"Choisis ta photo {celle que tu veux}."},{"do":"tap","on":"Envoyer","say":"Touche Envoyer, la photo part."},{"do":"end","say":"Ta photo est partie."}]}"""

    // ------------------------------------------------------------------ la réponse de l'IA

    @Test
    fun eachGestureComesOutAsSoonAsItIsWritten() {
        val r = RouteReader()
        val out = mutableListOf<GuideStep>()
        val cut = photo.indexOf("{\"do\":\"pick\"")
        photo.take(cut).chunked(7).forEach { out += r.feed(it) }
        assertEquals("le premier geste est prêt avant la suite", listOf(Act.TAP), out.map { it.act })
        assertEquals(listOf("Joindre", "Pièce jointe", "Attach"), out[0].on)
        assertEquals("bas", out[0].at)
        photo.drop(cut).forEach { out += r.feed(it.toString()) }
        assertEquals(listOf(Act.TAP, Act.PICK, Act.TAP, Act.END), out.map { it.act })
        assertEquals("Choisis ta photo {celle que tu veux}.", out[1].say)
        assertEquals("un seul nom, sans tableau", listOf("Envoyer"), out[2].on)
        assertEquals("Ta photo est partie.", out[3].say)
    }

    @Test
    fun otherWaysOfWritingTheSameRoute() {
        fun acts(s: String) = RouteReader().feed(s).map { it.act }
        assertEquals("un geste par ligne", listOf(Act.OPEN, Act.HOME), acts("{\"do\":\"open\",\"app\":\"WhatsApp\"}\n{\"do\":\"home\"}"))
        assertEquals("dans un bloc de code, avec une phrase devant", listOf(Act.TAP, Act.END), acts("Voici \"le trajet\" :\n```json\n[{\"do\":\"tap\",\"on\":[\"OK\"]},{\"do\":\"end\"}]\n```"))
        assertEquals("un guillemet échappé", "Touche « \"A\" }».", RouteReader().feed("""{"do":"tap","say":"Touche « \"A\" }»."}""").single().say)
        assertEquals("geste inconnu ou phrase : ignorés", emptyList<Act>(), acts("""{"do":"danser"} {"thought":"je réfléchis"} bonjour"""))
        assertEquals("les anciens noms de gestes aussi", listOf(Act.LONG, Act.OPEN), acts("""{"type":"long_press","label":"Paul"}{"type":"open_app","name":"WhatsApp"}"""))
        assertEquals("WhatsApp", RouteReader().feed("""{"type":"open_app","name":"WhatsApp"}""").single().app)
    }

    @Test
    fun nothingIsAddedAfterTheEnd() {
        val r = Route()
        assertFalse(r.complete)
        r.add(GuideStep(Act.TAP)); r.add(GuideStep(Act.END)); r.add(GuideStep(Act.TAP))
        assertEquals(2, r.steps().size)
        assertTrue("le dernier geste est connu : on peut compter", r.complete)
        r.close("coupure"); r.close()
        assertEquals("coupure", r.error)
    }

    @Test
    fun aRouteKeepsItsMeaningOnceSaved() {
        val s = GuideStep(Act.TYPE, listOf("Rechercher", "Search"), "haut", "chaussures", say = "Écris ce que tu cherches.")
        assertEquals(s, GuideStep.of(s.toJson()))
        assertEquals(GuideStep(Act.OPEN, app = "WhatsApp"), GuideStep.of(GuideStep(Act.OPEN, app = "WhatsApp").toJson()))
    }

    // ------------------------------------------------------------------ reconnaître un bouton

    private fun sure(name: String, label: String) = assertTrue("« $name » est « $label » : ${GuideMatch.name(name, label)}", GuideMatch.name(name, label) >= GuideMatch.SURE)
    private fun enough(name: String, label: String) = assertTrue("« $name » ressemble à « $label » : ${GuideMatch.name(name, label)}", GuideMatch.name(name, label) in GuideMatch.ENOUGH until GuideMatch.SURE)
    private fun no(name: String, label: String) = assertTrue("« $name » n'est pas « $label » : ${GuideMatch.name(name, label)}", GuideMatch.name(name, label) < GuideMatch.ENOUGH)

    @Test
    fun theSameButtonUnderAnotherName() {
        sure("Envoyer", "ENVOYER"); sure("Envoyer", "Send"); sure("Search", "Rechercher"); sure("Bouton Envoyer", "Envoyer"); sure("l'icône trombone", "Joindre")
        sure("Paramètres", "Réglages"); sure("Plus d'options", "More options"); sure("Photos", "Photo"); sure("Wi-Fi", "Wi‑Fi"); sure("+", "+")
        sure("Joindre", "Joindre – bouton"); sure("Autoriser la notification", "Autoriser les notifications")
        enough("Rechercher", "Rechercher dans les paramètres"); enough("Paramètres", "Paramètres de l'application"); sure("Confidentialité", "Confidentialité et sécurité")
        no("Envoyer", "Envoyé"); no("Envoyer", "Peux-tu envoyer la photo à maman demain matin ?"); no("Paramètres", "Paris"); no("Wi-Fi", "Bluetooth"); no("OK", "Bloquer"); no("Appeler", "")
        no("Supprimer", "Annuler"); no("Archiver", "Partager")
    }

    private val whatsapp = "com.whatsapp"
    private fun spot(label: String, l: Int, t: Int, r: Int, b: Int, click: Boolean = true) = Spot(label, Zone(l, t, r, b), clickable = click, pkg = whatsapp)
    private fun page(vararg s: Spot) = GuideScreen(whatsapp, s.toList(), 1080, 2400)
    private fun tap(vararg on: String, at: String = "") = GuideStep(Act.TAP, on.toList(), at)

    @Test
    fun theWholeRowIsRingedNotJustItsText() {
        val row = Spot("", Zone(0, 600, 1080, 780), clickable = true)
        val s = page(spot("Paramètres", 40, 100, 500, 180, click = false), row, spot("Confidentialité", 200, 640, 700, 720, click = false))
        assertEquals(row.zone, GuideMatch.find(tap("Confidentialité"), s)!!.zone)
        assertNull("absent de l'écran", GuideMatch.find(tap("Notifications"), s))
        val page = Spot("Discussions Appels Paul Marie", Zone(0, 0, 1080, 2300), clickable = true)
        assertNull("une page entière n'est pas un bouton", GuideMatch.find(tap("Discussions Appels Paul Marie"), page(page)))
    }

    @Test
    fun theButtonBeatsTheTitleAndThePlaceDecidesBetweenTwins() {
        val title = spot("Appels", 40, 100, 300, 180, click = false)
        val top = spot("Appels", 700, 100, 1000, 200)
        val bottom = spot("Appels", 700, 2200, 1000, 2350)
        assertEquals(bottom.zone, GuideMatch.find(tap("Appels"), page(title, bottom))!!.zone)
        assertEquals(top.zone, GuideMatch.find(tap("Appels", at = "haut"), page(bottom, top))!!.zone)
        assertEquals(bottom.zone, GuideMatch.find(tap("Appels", at = "bas droite"), page(top, bottom))!!.zone)
        val exact = spot("Nouveau", 0, 900, 200, 1000)
        assertEquals("le premier nom compte plus que les autres", exact.zone, GuideMatch.find(tap("Nouveau", "Ajouter"), page(spot("Ajouter", 0, 500, 200, 600), exact))!!.zone)
    }

    @Test
    fun theElementTheAiPointedAtIsFoundAgain() {
        val icon = spot("", 900, 100, 1000, 200)
        val step = GuideStep(Act.TAP, say = "Touche la petite icône.", spot = icon)
        assertEquals(100, GuideMatch.find(step, page(icon, spot("Paul", 0, 400, 1080, 560)))!!.score)
        assertEquals("elle a bougé de quelques pixels", Zone(904, 104, 1004, 204), GuideMatch.find(step, page(icon.copy(zone = Zone(904, 104, 1004, 204))))!!.zone)
        assertNull(GuideMatch.find(step, page(spot("", 0, 2000, 100, 2100))))
        val paul = spot("Paul", 0, 400, 1080, 560)
        assertEquals("la liste a bougé", 900, GuideMatch.find(GuideStep(Act.TAP, spot = paul), page(paul.copy(zone = Zone(0, 900, 1080, 1060))))!!.zone.top)
    }

    @Test
    fun writingGoesToAField() {
        val icon = spot("Rechercher", 900, 100, 1000, 200)
        val field = Spot("Rechercher", Zone(0, 100, 800, 200), editable = true, clickable = true)
        val write = GuideStep(Act.TYPE, listOf("Rechercher"), text = "chaussures")
        assertEquals(field.zone, GuideMatch.find(write, page(icon, field))!!.zone)
        assertEquals("pas encore de champ : le bouton qui l'ouvre", icon.zone, GuideMatch.find(write, page(icon))!!.zone)
        val message = Spot("Bonjour", Zone(0, 2200, 800, 2300), editable = true, focused = true, text = "Bonjour")
        assertEquals("le champ où l'on écrit déjà", message.zone, GuideMatch.find(GuideStep(Act.TYPE, listOf("Message")), page(message, field))!!.zone)
    }

    // ------------------------------------------------------------------ l'écran envoyé à l'IA

    @Test
    fun onlyWhatHelpsToFindAButtonIsSent() {
        val private = "Rappelle-moi ce soir pour le dossier de la banque, je te donnerai le détail."
        val o = GuideMatch.outline(page(
            spot("Retour", 0, 60, 100, 160), spot("Paul", 150, 60, 500, 160, click = false), spot(private, 0, 600, 900, 760, click = false),
            Spot("Je suis en route", Zone(100, 2200, 800, 2300), editable = true, text = "Je suis en route"), spot("Joindre", 820, 2200, 920, 2300), spot("", 950, 2200, 1050, 2300),
            Spot("Notifications", Zone(0, 900, 1080, 1000), clickable = true, checked = true), Spot("", Zone(0, 200, 1080, 2100), scrollable = true)
        ))
        assertFalse("les messages restent sur le téléphone", private in o.text)
        assertFalse("ce que l'utilisateur est en train d'écrire aussi", "en route" in o.text)
        assertEquals(listOf(
            "1 bouton « Retour » haut gauche", "2 texte « Paul » haut gauche", "3 case « Notifications » cochée", "4 champ « (rempli) » bas", "5 bouton « Joindre » bas droite",
            "6 bouton sans nom bas droite", "La page défile."
        ), o.text.trim().lines())
        assertEquals("Joindre", o.spots[4].label)
    }

    /** Une conversation, une boîte de réception, un contact : les noms des boutons et des gens partent, jamais ce qu'ils écrivent. */
    @Test
    fun whatPeopleWriteNeverLeaves() {
        fun sent(vararg s: Spot) = GuideMatch.outline(page(*s)).text
        val field = Spot("Message", Zone(100, 2200, 800, 2300), editable = true, clickable = true)
        val chat = sent(
            spot("Marie", 150, 60, 500, 160, click = false), field, spot("Tu viens ?", 0, 700, 500, 800, click = false),
            Spot("Code 4521 – 12:30", Zone(0, 900, 900, 1000), long = true), spot("Bonne nuit", 0, 400, 500, 480, click = false)
        )
        assertTrue(chat, "« Marie »" in chat && "appui long sans nom" in chat)
        listOf("viens", "4521", "nuit").forEach { assertFalse("$it : $chat", it in chat) }
        // Certaines messageries rendent aussi leurs bulles touchables
        val touchable = sent(
            spot("Marie", 150, 60, 500, 160, click = false), field, Spot("Marie, Tu viens ? 18:30", Zone(0, 700, 500, 800), clickable = true, long = true),
            spot("On se voit demain devant la gare", 0, 900, 900, 1000), spot("Galerie", 0, 1900, 300, 2000), spot("Message vocal", 300, 1900, 700, 2000)
        )
        assertTrue(touchable, listOf("« Marie »", "« Galerie »", "« Message vocal »").all { it in touchable })
        listOf("viens", "gare", "18:30").forEach { assertFalse("$it : $touchable", it in touchable) }
        val open = page(spot("Retour", 0, 60, 100, 160), spot("Résiliation du bail", 0, 300, 900, 400, click = false), spot("Répondre", 0, 2200, 500, 2300))
        assertTrue("le titre d'une page aide l'IA", "bail" in GuideMatch.outline(open).text)
        assertFalse("l'objet d'un mail ne la regarde pas", "bail" in GuideMatch.outline(open, letters = true).text)
        val inbox = sent(
            spot("Marie – Rendez-vous chez le docteur – 12:30", 0, 400, 1080, 560), spot("Paul Martin, Résultat de ton examen, Bonjour, voici le détail", 0, 600, 1080, 760),
            spot("Léa, Ok, 18:30", 0, 100, 1080, 200), spot("Dr. Martin", 0, 210, 1080, 390), spot("06 12 34 56 78", 0, 800, 1080, 960), spot("+33612345678", 0, 1000, 1080, 1160), spot("paul@exemple.fr", 0, 1200, 1080, 1360), spot("Galaxy A54 2024", 0, 1400, 1080, 1560)
        )
        assertTrue(inbox, listOf("« Marie »", "« Paul Martin »", "« Léa »", "« Dr. Martin »", "« Galaxy A54 2024 »").all { it in inbox })
        listOf("Ok", "docteur", "examen", "12 34", "3361", "exemple.fr").forEach { assertFalse("$it : $inbox", it in inbox) }
        assertEquals("la question d'Android est comprise", "1 texte « Autoriser Guidâge ? »\n2 bouton « Refuser » gauche\n3 bouton « Autoriser » droite\n",
            sent(spot("Autoriser Guidâge ?", 200, 1000, 900, 1100, click = false), spot("Refuser", 200, 1200, 500, 1300), spot("Autoriser", 550, 1200, 900, 1300)))
    }

    @Test
    fun aScreenIsRecognised() {
        val a = page(spot("Paul", 0, 400, 1080, 560), spot("Marie", 0, 600, 1080, 760), spot("12:45", 0, 0, 100, 40, click = false))
        val later = page(spot("Paul", 0, 400, 1080, 560), spot("Marie", 0, 600, 1080, 760), spot("12:46", 0, 0, 100, 40, click = false))
        assertEquals("l'heure qui change n'est pas un nouvel écran", 1f, a.likeness(later))
        assertEquals(0f, a.likeness(page(spot("Appareil photo", 0, 0, 100, 100))))
        assertEquals("une autre appli", 0f, a.likeness(GuideScreen("com.autre", a.spots, 1080, 2400)))
    }

    // ------------------------------------------------------------------ les phrases

    @Test
    fun whatGuidageSays() {
        val say = GuideText.of(GuideStep(Act.TYPE, listOf("Message"), text = "J'arrive", say = "Écris ton message."))
        assertEquals("le texte exact y est toujours", "Écris ton message. Écris « J'arrive ».", say)
        assertEquals("Écris « J'arrive » à Paul.", GuideText.of(GuideStep(Act.TYPE, text = "J'arrive", say = "Écris « J'arrive » à Paul.")))
        assertEquals("jamais de mot de passe proposé", "Écris ton mot de passe.", GuideText.of(GuideStep(Act.TYPE, text = "1234", say = "Écris 1234."), password = true))
        assertEquals("Touche « Joindre ».", GuideText.of(GuideStep(Act.TAP, listOf("Joindre"))))
        assertEquals("aucun endroit précis", "Garde le doigt appuyé sur ce que tu veux.", GuideText.of(GuideStep(Act.LONG)))
        assertEquals("Touche l'endroit entouré.", GuideText.of(GuideStep(Act.TAP, spot = spot("", 0, 0, 10, 10))))
        assertEquals("le nom lu à l'écran", "Touche « Pièce jointe ».", GuideText.of(GuideStep(Act.TAP, listOf("Joindre")), "Pièce jointe – bouton"))
        assertEquals("Fais défiler vers le bas jusqu'à « Confidentialité ».", GuideText.of(GuideStep(Act.SCROLL, listOf("Confidentialité"))))
        Act.entries.forEach { a ->
            val t = GuideText.of(GuideStep(a, app = "WhatsApp"))
            assertTrue("$a : $t", t.last() in ".?" && !Regex("\\b(vous|votre|vos)\\b").containsMatchIn(t))
        }
    }

    @Test
    fun anAiSentenceIsCleaned() {
        assertEquals("Touche le trombone.", GuideText.clean("  touche   le **trombone** \uD83D\uDCCE\n"))
        assertEquals("Fini !", GuideText.clean("Fini ! \u2705"))
        assertEquals("", GuideText.clean(" "))
        assertTrue(GuideText.clean("mot ".repeat(80)).length <= 161)
    }

    @Test
    fun aButtonThatCommitsAlwaysWarns() {
        assertEquals("Attention, ça part tout de suite.", GuideText.warning(ConsentGuard.Kind.SEND, "Touche le bouton vert."))
        assertEquals("déjà dit par l'IA", "", GuideText.warning(ConsentGuard.Kind.SEND, "Touche Envoyer, le message part."))
        assertEquals("", GuideText.warning(null, "Touche Paul."))
        assertEquals("Attention, ce bouton supprime.", GuideText.warning(ConsentGuard.Kind.DELETE, "Touche l'icône en haut."))
        assertEquals("Attention, c'est un paiement.", GuideText.warning(ConsentGuard.Kind.PAY, "Touche Valider."))
    }
}
