package com.daniel.voice

import com.daniel.voice.AppCatalog.Kind
import com.daniel.voice.AppCatalog.Verb
import com.daniel.voice.AppCatalog.Where
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Le catalogue des grands services et la compréhension de « cherche … sur … ». */
class AppCatalogTest {

    // ------------------------------------------------------------------ catalogue

    @Test
    fun everyRequestedServiceIsThere() {
        val asked = listOf(
            "YouTube", "Facebook", "Leboncoin", "Instagram", "TikTok", "WhatsApp", "Messenger", "Snapchat", "X", "Pinterest", "LinkedIn", "Amazon",
            "Vinted", "eBay", "AliExpress", "Temu", "Spotify", "Deezer", "YouTube Music", "Netflix", "Google Maps", "Waze", "Play Store", "Booking",
            "Airbnb", "Doctolib", "SNCF Connect", "Uber Eats", "Wikipédia", "Reddit", "Twitch"
        )
        asked.forEach { assertEquals(it, AppCatalog.byName(it)?.name) }
    }

    @Test
    fun catalogIsCoherent() {
        val s = AppCatalog.SERVICES
        assertEquals("clés", s.size, s.map { it.key }.toSet().size)
        val pkgs = s.flatMap { it.pkgs }
        assertEquals("paquets", pkgs.size, pkgs.toSet().size)
        // Un nom ne désigne qu'un seul service
        val names = s.flatMap { x -> (x.spoken + x.name).map { AppCatalog.compact(it) }.toSet().map { it to x.key } }
        names.groupBy { it.first }.forEach { (n, l) -> assertEquals("nom partagé : $n", 1, l.size) }
        s.forEach { x ->
            assertTrue(x.key, x.pkgs.isNotEmpty() && x.pkgs.all { Regex("[a-zA-Z][\\w]*(\\.[a-zA-Z][\\w]*)+").matches(it) })
            assertTrue(x.key, x.site.startsWith("https://"))
            assertEquals("${x.key} : son site doit être le sien", x.key, AppCatalog.byUrl(x.site)?.key)
            x.ways.filterIsInstance<AppCatalog.Way.Link>().forEach { assertTrue("${x.key} : ${it.template}", it.template.contains("{q}")) }
            assertEquals("${x.key} : lien d'itinéraire", x.kind == Kind.MAPS, x.route?.contains("{q}") == true)
            x.siteSearch?.let {
                assertTrue(x.key, it.startsWith("https://") && it.contains("{q}"))
                assertEquals(x.key, AppCatalog.byUrl(it)?.key)
            }
        }
    }

    @Test
    fun namesAreFoundHoweverTheyAreSaid() {
        mapOf(
            "le bon coin" to "leboncoin", "Le Bon Coin" to "leboncoin", "bon coin" to "leboncoin", "leboncoin" to "leboncoin",
            "you tube" to "youtube", "YouTube" to "youtube", "whats app" to "whatsapp", "What's App" to "whatsapp", "watsap" to "whatsapp",
            "tik tok" to "tiktok", "insta" to "instagram", "fb" to "facebook", "snap" to "snapchat", "messenger" to "messenger", "twitter" to "x",
            "l'appli Vinted" to "vinted", "l'application Facebook" to "facebook", "mon appli de SNCF Connect" to "sncf", "la SNCF" to "sncf",
            "you tube music" to "youtube_music", "air bnb" to "airbnb", "Wikipedia" to "wikipedia", "google maps" to "maps", "maps" to "maps",
            "le Play Store" to "play_store", "uber eats" to "uber_eats",
            // Ce que la dictée écrit parfois
            "watts app" to "whatsapp", "What's up" to "whatsapp", "insta gramme" to "instagram", "docto libre" to "doctolib", "Uber it" to "uber_eats",
            // Une lettre de travers dans un nom assez long
            "pinterst" to "pinterest", "facebouk" to "facebook", "instagrame" to "instagram"
        ).forEach { (said, key) -> assertEquals(said, key, AppCatalog.byName(said)?.key) }
    }

    @Test
    fun aSentenceIsNotAName() {
        listOf(
            "", "le coin", "bon", "coin", "tube", "ma facture facebook", "j'ai vu une vidéo sur youtube hier soir", "google pay", "google photos", "wave", "temps",
            "la maison", "music", "messages", "ma banque", "Amazonie", "spot", "le mail"
        ).forEach { assertNull(it, AppCatalog.byName(it)) }
    }

    @Test
    fun addressesBelongToTheMostPreciseService() {
        mapOf(
            "https://www.youtube.com/watch?v=abc" to "youtube", "https://music.youtube.com/watch?v=abc" to "youtube_music", "https://youtu.be/abc" to "youtube",
            "leboncoin.fr" to "leboncoin", "https://m.facebook.com/groups/1" to "facebook", "https://www.google.com/maps/place/Lyon" to "maps",
            "https://www.google.com/search?q=velo" to "google", "https://fr.wikipedia.org/wiki/Lyon" to "wikipedia", "https://twitter.com/x" to "x"
        ).forEach { (url, key) -> assertEquals(url, key, AppCatalog.byUrl(url)?.key) }
        listOf("https://notyoutube.com", "https://faux-leboncoin.fr", "https://leboncoin.fr.arnaque.com", "https://example.com/youtube.com", "").forEach {
            assertNull(it, AppCatalog.byUrl(it))
        }
    }

    // ------------------------------------------------------------------ adresses dites

    @Test
    fun spokenAddresses() {
        mapOf(
            "marmiton point org" to "https://marmiton.org", "Marmiton.org" to "https://marmiton.org", "www point ameli point fr" to "https://www.ameli.fr",
            "www.impots.gouv.fr" to "https://www.impots.gouv.fr", "service tiret public point fr" to "https://service-public.fr", "allo ciné point fr" to "https://allocine.fr",
            "https://exemple.fr/Page?a=B" to "https://exemple.fr/Page?a=B"
        ).forEach { (said, url) -> assertEquals(said, url, AppCatalog.address(said)) }
        listOf("Facebook", "la banque", "un point fort", "le point de vente", "paul@exemple.fr", "3.5", "il pleut. il fait froid", "marmiton", "").forEach {
            assertNull(it, AppCatalog.address(it))
        }
    }

    // ------------------------------------------------------------------ « cherche … sur … »

    private fun check(said: String, query: String, service: String, where: Where = Where.APP, verb: Verb? = null, openOnly: Boolean = false) {
        val a = AppCatalog.searchRequest(said)
        assertNotNull("pas compris : $said", a); a!!
        assertEquals(said, query, a.query)
        assertEquals(said, service, AppCatalog.byName(a.place)?.key ?: a.place)
        assertEquals(said, where, a.where)
        if (verb != null) assertEquals(said, verb, a.verb)
        assertEquals(said, openOnly, a.openOnly)
    }

    @Test
    fun whatAndWhere() {
        check("cherche vélo sur Leboncoin", "vélo", "leboncoin", verb = Verb.FIND)
        check("Trouve des chaussures sur Vinted", "chaussures", "vinted")
        check("mets Stromae sur Deezer", "Stromae", "deezer", verb = Verb.PLAY)
        check("regarde une recette de crêpes sur YouTube", "recette de crêpes", "youtube", verb = Verb.SHOW)
        check("cherche Marie Dupont sur Facebook", "Marie Dupont", "facebook")
        check("cherche un vélo électrique sur le bon coin", "vélo électrique", "leboncoin")
        check("cherche sur le bon coin un vélo rouge", "vélo rouge", "leboncoin")
        check("Cherche-moi un canapé d'angle sur Leboncoin, s'il te plaît", "canapé d'angle", "leboncoin")
        check("est-ce que tu peux chercher un hôtel à Nîmes sur Booking ?", "hôtel à Nîmes", "booking")
        check("je voudrais trouver une poussette sur Vinted", "poussette", "vinted")
        check("fais une recherche d'appartement à Lyon sur Leboncoin", "appartement à Lyon", "leboncoin")
        check("cherche vélo sur Leboncoin à Lyon", "vélo à Lyon", "leboncoin")
        check("cherche dans l'appli Amazon une cafetière à grains", "cafetière à grains", "amazon")
        check("cherche la place de la Bastille dans Google Maps", "la place de la Bastille", "maps")
        check("écoute la chanson Formidable de Stromae sur Spotify", "Formidable de Stromae", "spotify", verb = Verb.PLAY)
        check("mets de la musique sur Spotify", "de la musique", "spotify", verb = Verb.PLAY)
        check("est-ce qu'il y a des tables basses sur Leboncoin", "tables basses", "leboncoin")
        check("cherche un tuto sur Facebook sur YouTube", "tuto sur Facebook", "youtube")
        check("cherche le sel de Guérande sur Wikipédia", "le sel de Guérande", "wikipedia")
        // Des mots de réglage peuvent aussi être cherchés
        check("cherche le son de la mer sur YouTube", "le son de la mer", "youtube")
        check("cherche mode d'emploi lave-vaisselle sur YouTube", "mode d'emploi lave-vaisselle", "youtube")
        check("cherche mode femme sur Vinted", "mode femme", "vinted")
        check("cherche réglage dérailleur sur YouTube", "réglage dérailleur", "youtube")
        // Un trajet se cherche sur SNCF Connect ; sur une carte, c'est un itinéraire (autre règle)
        check("cherche un trajet Paris Lyon sur SNCF Connect", "trajet Paris Lyon", "sncf")
        listOf("cherche l'itinéraire pour Lyon sur Google Maps", "cherche sur Google Maps l'itinéraire pour Lyon", "cherche les paramètres sur Google Maps").forEach {
            assertNull(it, AppCatalog.searchRequest(it))
        }
        check("regarde les vélos sur Leboncoin", "vélos", "leboncoin")
        check("je voudrais acheter un vélo sur Leboncoin", "vélo", "leboncoin")
        check("cherche Le Petit Prince sur Vinted", "Le Petit Prince", "vinted")
    }

    @Test
    fun openThenSearch() {
        check("ouvre YouTube et cherche des chats drôles", "chats drôles", "youtube")
        check("va sur Leboncoin et trouve-moi une table de ping-pong", "table de ping-pong", "leboncoin")
        check("ouvre Deezer et mets Céline Dion", "Céline Dion", "deezer", verb = Verb.PLAY)
        check("lance YouTube pour regarder un tuto de tricot", "tuto de tricot", "youtube")
        // Sans « et », comme on le dit souvent
        check("va sur Leboncoin chercher un vélo", "vélo", "leboncoin")
        check("ouvre le bon coin cherche une armoire", "armoire", "leboncoin")
        listOf("lance une recherche", "va sur la conversation de Paul et regarde la photo", "ouvre la porte et regarde dehors").forEach { assertNull(it, AppCatalog.searchRequest(it)) }
    }

    @Test
    fun aPageOfAService() {
        check("ouvre la chaîne YouTube de Squeezie", "Squeezie", "youtube", verb = Verb.SHOW)
        check("va sur la page Facebook de la mairie de Lyon", "la mairie de Lyon", "facebook")
        check("montre-moi le compte Instagram d'Orelsan", "Orelsan", "instagram")
        check("la chaîne YouTube du Monde", "Monde", "youtube")
        listOf("ouvre la page de Paul", "ouvre la page Facebook", "montre les photos de Paris", "ouvre le compte de la banque").forEach { assertNull(it, AppCatalog.searchRequest(it)) }
    }

    @Test
    fun sitesWebAndMap() {
        check("cherche vélo sur le site de Leboncoin", "vélo", "leboncoin", Where.SITE)
        check("cherche la météo de demain sur internet", "la météo de demain", "internet", Where.WEB)
        check("cherche un restaurant italien sur Google", "restaurant italien", "google", Where.WEB)
        check("cherche un restaurant sur la carte", "restaurant", "la carte", Where.MAP)
    }

    @Test
    fun nothingToSearchOnlyToOpen() {
        check("regarde mes messages sur WhatsApp", "mes messages", "whatsapp", openOnly = true)
        check("montre-moi mon profil sur Facebook", "mon profil", "facebook", openOnly = true)
        check("regarde la météo sur Google Maps", "la météo", "maps", openOnly = true)
        check("affiche mes commandes sur Amazon", "mes commandes", "amazon", openOnly = true)
        check("regarde la deuxième vidéo sur YouTube", "la deuxième vidéo", "youtube", openOnly = true)
    }

    @Test
    fun otherSentencesAreLeftAlone() {
        listOf(
            "mets la musique sur pause", "cherche mes clés sur la table", "regarde la télé sur la 2", "cherche dans mes photos", "mets une annonce sur Leboncoin",
            "mets le minuteur sur 10 minutes", "cherche les paramètres de notification dans WhatsApp", "mets le son plus fort sur YouTube",
            "mets la vidéo en pause sur YouTube", "mets le son à fond sur Spotify", "mets le mode sombre sur YouTube", "mets la chanson suivante sur Deezer",
            "mets en plein écran sur YouTube", "mets le téléphone sur silencieux", "envoie une photo sur WhatsApp", "partage cette vidéo sur Facebook",
            "cherche le wifi dans les paramètres", "mets la main sur le bouton", "cherche vélo", "mets Stromae", "regarde", "cherche sur", "",
            "écris bonjour sur WhatsApp", "réponds à Paul sur Messenger", "active les notifications sur Facebook",
            "mets un commentaire sur Facebook", "mets un j'aime sur Instagram", "passe une commande sur Amazon"
        ).forEach { assertNull(it, AppCatalog.searchRequest(it)) }
    }

    @Test
    fun onlyKnownPlacesCount() {
        assertNull(AppCatalog.searchRequest("cherche un pull sur Zalando"))
        val kinds = { n: String -> if (AppCatalog.compact(n) == "zalando") Kind.SHOP else AppCatalog.byName(n)?.kind }
        val a = AppCatalog.searchRequest("cherche un pull bleu sur Zalando", kinds)!!
        assertEquals("pull bleu", a.query); assertEquals("Zalando", a.place)
    }

    @Test
    fun accentsAndCapitalsStay() {
        check("cherche Éléonore Bœuf-Déçu sur Facebook", "Éléonore Bœuf-Déçu", "facebook")
        check("mets L'Été indien sur Deezer", "L'Été indien", "deezer")
        check("cherche « crème brûlée » sur YouTube", "crème brûlée", "youtube")
        // Forme décomposée des accents, comme la donnent certains claviers
        check("cherche ve\u0301lo sur Leboncoin", "ve\u0301lo", "leboncoin")
    }

    @Test
    fun politeEnd() {
        assertEquals("ouvre Leboncoin", AppCatalog.withoutPoliteEnd("ouvre Leboncoin, s'il te plaît Daniel"))
        assertEquals("Leboncoin", AppCatalog.withoutPoliteEnd("Leboncoin s'il te plaît"))
        listOf("ouvre Daniel", "ouvre Daniel, s'il te plaît").forEach { assertEquals("ouvre Daniel", AppCatalog.withoutPoliteEnd(it)) }
        assertEquals("merci", AppCatalog.withoutPoliteEnd("merci"))
        listOf("Daniel, ouvre YouTube", "s'il te plaît ouvre YouTube", "euh ouvre YouTube s'il te plaît", "dis Daniel, ouvre YouTube", "vas-y ouvre YouTube").forEach {
            assertEquals(it, "ouvre YouTube", AppCatalog.withoutPolite(it))
        }
        // Ces mots commencent aussi des noms
        listOf("bon coin", "allez express", "dis-moi si j'ai Facebook", "ouvre Daniel", "Daniel").forEach { assertEquals(it, it, AppCatalog.withoutPolite(it)) }
    }

    @Test
    fun cleaningKeepsNames() {
        assertEquals("recette de crêpes", AppCatalog.clean("une recette de crêpes", Kind.VIDEO))
        assertEquals("Formidable", AppCatalog.clean("la chanson Formidable", Kind.MUSIC))
        assertEquals("Du Bellay", AppCatalog.clean("Du Bellay", Kind.OTHER))
        assertEquals("Un homme debout", AppCatalog.clean("Un homme debout", Kind.MUSIC))
        assertEquals("Paul", AppCatalog.clean("la conversation avec Paul", Kind.CHAT))
        assertEquals("", AppCatalog.clean("  ", Kind.OTHER))
    }

    // ------------------------------------------------------------------ liens

    @Test
    fun linksAreEncoded() {
        assertEquals("https://www.leboncoin.fr/recherche?text=v%C3%A9lo%20%26%20cie", AppCatalog.fill("https://www.leboncoin.fr/recherche?text={q}", "vélo & cie"))
        assertEquals("https://www.airbnb.fr/s/Saint-L%C3%B4%2F50/homes", AppCatalog.fill("https://www.airbnb.fr/s/{q}/homes", " Saint-Lô/50 "))
        assertEquals("https://www.amazon.fr/s?k=th%C3%A9", AppCatalog.siteSearchUrl(AppCatalog.byKey("amazon"), "thé"))
        // Aucun format de recherche vérifié : on ouvrira l'accueil
        assertNull(AppCatalog.siteSearchUrl(AppCatalog.byKey("doctolib"), "dentiste"))
    }

    @Test
    fun anyMusic() {
        listOf("de la musique", "musique", "la musique", "du son", "ma playlist", "quelque chose", "des chansons").forEach { assertTrue(it, AppCatalog.isAnyMusic(it)) }
        listOf("Stromae", "la musique de Star Wars", "musique classique", "chansons françaises").forEach { assertFalse(it, AppCatalog.isAnyMusic(it)) }
    }
}
