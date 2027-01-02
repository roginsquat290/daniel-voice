package com.pasapasdev.guidage

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** « Cherche sur internet une recette de crêpes » : ce qui est une recherche, ce qu'il faut écrire, et la lecture des adresses. */
class WebSearchTest {

    private fun language(l: Lang.Tongue) { Lang.now = l; Lang.phone = l; Lang.locale = java.util.Locale.forLanguageTag(l.tag) }
    @After fun french() = language(Lang.FRENCH)

    /** Lignes « phrase = ce qui est cherché ». « site : » avant un site demandé, « adresse : » avant une adresse écrite, « non » pour autre chose qu'une recherche. */
    private fun check(table: String) {
        val wrong = table.trim().lines().filter { it.isNotBlank() }.mapNotNull { line ->
            val phrase = line.substringBefore(" =").trim(); val want = line.substringAfter(" =").trim()
            val got = WebSearch.of(Phrases.goal(phrase) ?: phrase).let { a -> if (a == null) "non" else (if (a.address.isNotEmpty()) "adresse : " else if (a.site) "site : " else "") + a.subject }.trim()
            if (got == want) null else "$phrase\n   voulu  : $want\n   obtenu : $got"
        }
        assertTrue("${wrong.size} phrases\n" + wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test
    fun aSearchIsUnderstoodInFrench() = check("""
Cherche sur internet une recette de crêpes = recette de crêpes
Comment faire une recherche sur internet ? =
Faire une recherche sur Google =
Comment chercher quelque chose sur internet ? =
Comment aller sur internet ? =
Chercher une recette sur internet =
Chercher une recette de tarte aux pommes sur internet = recette de tarte aux pommes
Je voudrais chercher sur Google les horaires de la piscine de Nantes = horaires de la piscine de Nantes
Peux-tu me trouver un fleuriste sur internet à Nantes ? = fleuriste à Nantes
trouve moi un fleuriste à Nantes sur internet = fleuriste à Nantes
Regarde sur internet la météo de demain = météo de demain
La météo de Brest sur internet = météo de Brest
recette de crêpes sur Google = recette de crêpes
Ouvre Google et cherche une boulangerie ouverte = boulangerie ouverte
Va sur internet et trouve-moi les paroles de La Vie en rose = paroles de La Vie en rose
Sur internet, trouve le programme télé de ce soir = programme télé de ce soir
Demande à Google la capitale de l'Australie = capitale de l'Australie
Googler un restaurant italien à Lyon = restaurant italien à Lyon
Faire une recherche sur les dauphins = dauphins
Lance une recherche internet sur les champignons = champignons
recherche internet tremblement de terre = tremblement de terre
Je voudrais des informations sur Victor Hugo sur internet = Victor Hugo
Me renseigner sur les croisières sur internet = croisières
Savoir sur internet qui a gagné le match = qui a gagné le match
Cherche sur internet comment faire un nœud de cravate = comment faire un nœud de cravate
Voir des photos de la tour Eiffel sur internet = photos de la tour Eiffel
Acheter un billet de train sur internet = Acheter un billet de train
Comment acheter des chaussures en ligne ? = acheter des chaussures
Je veux réserver un hôtel en ligne à Biarritz = réserver un hôtel à Biarritz
Payer mes impôts en ligne = Payer mes impôts
Déclarer mes revenus sur internet = Déclarer mes revenus
Comment écouter la radio sur internet ? = écouter la radio
Regarder la télé sur internet = Regarder la télé
Jouer au scrabble sur internet = Jouer au scrabble
Faire mes courses sur internet = Faire mes courses
Demander une carte vitale sur internet = Demander une carte vitale
Cherche sur internet mon compte formation = mon compte formation
Chercher mon compte Ameli sur internet = mon compte Ameli
Chercher mon compte Facebook sur internet = non
""")

    @Test
    fun aSiteOrAnAddressIsUnderstoodInFrench() = check("""
Va sur le site des impôts = site : impôts
Aller sur le site de la CAF = site : CAF
Me connecter sur le site de la CAF = site : CAF
Ouvre le site internet de la SNCF = site : SNCF
Trouver le site officiel de la mairie de Nantes = site : mairie de Nantes
Comment aller sur le site Ameli ? = site : Ameli
Quelle est l'adresse du site de l'assurance retraite ? = site : assurance retraite
Je voudrais aller sur le site Le Bon Coin = site : Le Bon Coin
site de la Poste = site : Poste
Ouvrir un site internet = site :
Va sur marmiton.org = adresse : marmiton.org
www.impots.gouv.fr = adresse : www.impots.gouv.fr
Ouvre le site https://www.service-public.gouv.fr/particuliers = adresse : https://www.service-public.gouv.fr/particuliers
""")

    /** Ce qui se fait dans une appli, dans les réglages ou dans la page ouverte n'est pas une recherche. */
    @Test
    fun theRestIsNotASearch() = check("""
Chercher des vidéos de chats sur YouTube = non
Chercher un itinéraire sur Google Maps = non
Rechercher une photo dans Google Photos = non
Traduire un mot avec Google Traduction = non
Regarder l'historique de Chrome = non
Effacer l'historique de recherche sur Google = non
Voir mes recherches sur Google = non
Voir si Marie est en ligne = non
Ne plus apparaître en ligne sur WhatsApp = non
Envoyer une photo par internet = non
Mettre une vidéo sur internet = non
Partager ma connexion internet = non
Me connecter à internet = non
Je n'ai plus internet = non
Pourquoi internet ne marche pas ? = non
Chercher mon téléphone sur internet = non
Faire une recherche dans mes mails = non
Faire une recherche vocale sur Google = non
Chercher un contact = non
Créer un site internet = non
Envoyer une photo sur WhatsApp = non
Faire une capture d'écran = non
Écrire à marie@exemple.fr = non
Mettre cette page en favori = non
Créer un compte Google = non
Ouvrir Google Chrome = non
Changer de navigateur = non
Installer Chrome = non
""")

    /** Lignes « phrase = appli à installer », « non » si la demande est autre. */
    private fun installs(table: String) {
        val wrong = table.trim().lines().filter { it.isNotBlank() }.mapNotNull { line ->
            val phrase = line.substringBefore(" =").trim(); val want = line.substringAfter(" =").trim()
            val got = WebSearch.install(Phrases.goal(phrase) ?: phrase) ?: "non"
            if (got == want) null else "$phrase\n   voulu  : $want\n   obtenu : $got"
        }
        assertTrue("${wrong.size} phrases\n" + wrong.joinToString("\n"), wrong.isEmpty())
    }

    /** Une appli ne vient jamais d'une page internet. */
    @Test
    fun anAppToInstallIsRecognised() {
        installs("""
Télécharger l'application Doctolib sur internet = Doctolib
Comment installer l'appli de la SNCF ? = la SNCF
Je voudrais télécharger WhatsApp sur mon téléphone = WhatsApp
Installe Facebook = Facebook
télécharger leboncoin gratuitement = leboncoin
Télécharger l'application « Too Good To Go » = Too Good To Go
Avoir l'application Ameli sur mon portable = Ameli
Comment télécharger une application ? =
Télécharger une application gratuite sur internet =
Installer l'application de ma banque =
Installer une application qui s'appelle Signal = Signal
Télécharger une appli pour lire le journal = lire le journal
Installer AnyDesk = AnyDesk
Télécharger TeamViewer QuickSupport sur internet = TeamViewer QuickSupport
Télécharger un film sur internet = non
Télécharger une photo = non
Installer une imprimante = non
Télécharger mon avis d'impôt = non
Installer l'application Netflix sur ma télé = non
Mettre à jour mes applications = non
Mettre l'application Météo sur l'écran d'accueil = non
Supprimer une application = non
Avoir internet = non
""")
        language(Lang.ENGLISH)
        installs("""
How do I download the NHS app? = NHS
Download WhatsApp from the internet = WhatsApp
Install Facebook on my phone = Facebook
Get the app for my bank =
How do I install an app? =
Download a free app =
Install an app called Signal = Signal
Get the Doctolib app from the Play Store = Doctolib
Download an app to read the news = read the news
Install TeamViewer = TeamViewer
Download a movie = non
Download a photo from the internet = non
Get directions = non
Install an app on my TV = non
Get rid of an app = non
Update my apps = non
""")
    }

    @Test
    fun aSearchIsUnderstoodInEnglish() {
        language(Lang.ENGLISH)
        check("""
Search the web for a pancake recipe = pancake recipe
How do I search the internet? =
How do I search for something on Google? =
How do I go on the internet? =
Look up the weather in Boston = weather in Boston
Google cheap flights to Spain = cheap flights to Spain
Search Google for cheap flights = cheap flights
Find a florist online in Leeds = florist in Leeds
Find out on the internet who won the match = who won the match
Open Google and search for a bakery near me = bakery near me
On the internet, find the lyrics of Yesterday = lyrics of Yesterday
The weather in Leeds on Google = weather in Leeds
apple pie recipe on the internet = apple pie recipe
Book a hotel online in Brighton = Book a hotel in Brighton
How can I buy a train ticket online? = buy a train ticket
Please do a search on dolphins = dolphins
I want to look for a used car on the internet = used car
Go to the BBC website = site : BBC
Open the Medicare website = site : Medicare
Show me the website of the city of Boston = site : city of Boston
What is the website for Social Security? = site : Social Security
Open a website = site :
Go to allrecipes.com = adresse : allrecipes.com
www.ssa.gov = adresse : www.ssa.gov
Search for cat videos on YouTube = non
Find a place on Google Maps = non
See if Mary is online = non
Is Mary online? = non
Find my phone online = non
Share my internet connection = non
Connect to the internet = non
Delete my Google history = non
Find a camping site = non
Build a website = non
Post a photo online = non
Send a photo on WhatsApp = non
Take a screenshot = non
Search my emails = non
Write to mary@example.com = non
Install Chrome = non
""")
    }

    // ------------------------------------------------------------------ quoi écrire

    @Test
    fun whatGoesIntoTheBar() {
        fun plan(s: String, c: String = "FR") = WebSearch.of(s)!!.let { WebSearch.plan(it, c) ?: WebSearch.plain(it) }
        plan("va sur le site des impôts").let { assertEquals("www.impots.gouv.fr", it.words); assertTrue(it.direct && it.official); assertEquals(listOf("impots.gouv.fr"), it.hosts) }
        plan("va sur marmiton.org").let { assertEquals("marmiton.org", it.words); assertTrue(it.direct && !it.official); assertEquals("", it.care) }
        plan("www.impots.gouv.fr").let { assertTrue(it.direct && it.official); assertEquals("", it.care) }
        plan("va sur impots-gouv.info").let { assertEquals("www.impots.gouv.fr", it.words); assertTrue(it.care, "impots-gouv.info" in it.care && "impots.gouv.fr" in it.care) }
        plan("va sur www.chronopost-livraison.info").let { assertTrue(it.care, "chronopost-livraison.info" in it.care) }
        plan("cherche sur internet une recette de crêpes").let { assertEquals("recette de crêpes", it.words); assertTrue(it.hosts.isEmpty() && !it.direct && it.care.isEmpty()) }
        plan("ouvre le site de la SNCF").let { assertEquals("SNCF site officiel", it.words); assertTrue(it.hosts.isEmpty()) }
        plan("faire une recherche sur internet").let { assertEquals("", it.words) }
        plan("payer mes impôts en ligne").let { assertEquals("payer mes impôts", it.words); assertEquals("impots.gouv.fr", it.hosts.first()); assertEquals("", it.care) }
        plan("trouver un plombier sur internet").let { assertEquals("plombier", it.words); assertTrue(it.hosts.isEmpty() && it.care.isNotEmpty()) }
        // Le site officiel n'est pas dans les résultats : son adresse s'écrit
        assertEquals("www.impots.gouv.fr", WebSearch.straight(plan("payer mes impôts en ligne")).run { assertTrue(direct); words })
    }

    /** Ce que l'IA rend ne sert que s'il tient dans ce cadre. Une adresse douteuse est oubliée, et les mots restent. */
    @Test
    fun whatTheAiMaySuggest() {
        fun read(words: String, site: String = "", name: String = "") = WebAi.read("""Voici : {"words":"$words","site":"$site","name":"$name"}""")
        read("recette crêpes facile", "https://www.marmiton.org/recettes", "Marmiton")!!.let { assertEquals("recette crêpes facile", it.words); assertEquals("marmiton.org", it.host); assertEquals("Marmiton", it.name) }
        for (bad in listOf("", "marmiton", "marmiton.org:8080", "marmiton.org@exemple.com", "192.168.0.1", "marmitón.org", "xn--marmitn-d0a.org", "google.com", "www.bing.com", "impots-gouv.info", "ma-banque.com", "un site de cuisine", "javascript:alert(1)")) assertEquals(bad, "", read("crêpes", bad, "x")!!.host)
        for (bad in listOf("", " ", "x".repeat(90), "https://www.exemple.com", "va sur exemple.com", "?!")) assertNull(bad, read(bad, "www.marmiton.org"))
        assertEquals("un nom qui cache une adresse", "", read("crêpes", "www.marmiton.org", "impots.gouv.fr")!!.name)
        assertEquals("crêpes", read("« crêpes »")!!.words)
        for (raw in listOf("", "{}", "non", "{\"words\":", "[1,2]")) assertNull(raw, WebAi.read(raw))
    }

    /** La consigne dit la langue et le pays, et rien d'autre de la personne. */
    @Test
    fun whatTheAiReceives() {
        for (l in Lang.ALL) {
            language(l)
            val s = WebAi.system()
            assertTrue(s, "Guidâge" in s && s.length < 2_500)
            val example = Regex("""\{"words".*\}""").find(s)!!.value
            assertTrue(example, WebAi.read(example)!!.run { host.isNotEmpty() && name.isNotEmpty() })
            assertTrue("dauphins" in WebAi.prompt(WebSearch.Ask("dauphins")) && "SNCF" in WebAi.prompt(WebSearch.Ask("SNCF", site = true)))
        }
    }

    // ------------------------------------------------------------------ les adresses

    @Test
    fun anAddressIsReadExactly() {
        for ((a, h) in listOf("https://www.Marmiton.org/recettes?x=1" to "marmiton.org", "marmiton.org" to "marmiton.org", "HTTP://WWW.IMPOTS.GOUV.FR" to "impots.gouv.fr", "fr.wikipedia.org/wiki/Cr%C3%AApe" to "fr.wikipedia.org", " www.gov.uk " to "gov.uk")) assertEquals(a, h, WebSearch.host(a))
        for (a in listOf("", "marmiton", "marmiton.org:443", "a@marmiton.org", "https://impots.gouv.fr@exemple.com", "impôts.gouv.fr", "xn--impts-mta.fr", "127.0.0.1", "marmiton…", "marmiton.org…", "marmiton..org", "-a.com", "chrome://newtab", "about:blank", "recette de crêpes", "ftp://exemple.com")) assertNull(a, WebSearch.host(a))
        for (a in listOf("www.impots.gouv.fr - Accueil", "impots.gouv.fr\u00A0Accueil", "recette de crêpes", "impots.gouv.fr⁄x", "")) assertNull(a, WebSearch.whole(a))
        assertEquals("impots.gouv.fr", WebSearch.whole(" https://www.impots.gouv.fr/accueil "))
        for (h in listOf("google.com", "google.fr", "google.co.uk", "google.com.au", "bing.com", "fr.search.yahoo.com", "duckduckgo.com", "qwant.com", "ecosia.org", "consent.google.com", "search.brave.com")) assertTrue(h, WebSearch.engine(h))
        for (h in listOf("maps.google.com", "google.exemple.com", "notgoogle.com", "googleexemple.com", "google.com.exemple.fr", "marmiton.org", "accounts.google.com")) assertFalse(h, WebSearch.engine(h))
    }

    /** Tous les sites nommés par un texte de la page. Une adresse qui s'y lit mal le rend douteux en entier. */
    @Test
    fun whatALineNames() {
        fun clear(t: String, vararg hosts: String) = WebSearch.named(t).let { assertTrue(t, it.clear); assertEquals(t, hosts.toList(), it.hosts) }
        clear("Crêpes Marmiton https://www.marmiton.org › recettes › recette_crepes", "marmiton.org"); clear("impots.gouv.fr : remboursement https://exemple.com › x", "impots.gouv.fr", "exemple.com")
        clear("L'accueil d'impots.gouv.fr (www.impots.gouv.fr).", "impots.gouv.fr"); clear("https://www.impots.gouv.fr › portail › dema...", "impots.gouv.fr"); clear("https://www.impots.gouv.fr/particulier/ques…", "impots.gouv.fr")
        // Une phrase n'est pas une adresse, même s'il y manque un espace
        clear("La pâte.Ajoutez 3.5 g de sel, 12.01.2027, M.Dupont, J.K.Rowling, etc... 01.23.45.67.89 S.N.C.F. av. J.-C. 10.50 €"); clear("")
        for (t in listOf("https://www.impôts-gouv.com › compte", "impôts-gouv.com", "impots.fr@exemple.com", "https://exemple.com:8080/x", "https://xn--impts-mta.com", "https://service-tres-long-impots…", "impots.gouv.fr…", "https://impots.gouv.fr... ", "exemple。com",
            "https://192.168.1.1/impots", "192.168.1.1", "impots.gouv.fr⁄exemple.com", "impots.gouv.fr\u200B.exemple.com", "www.impots", "http://")) assertFalse(t, WebSearch.named("www.impots.gouv.fr : accueil $t").clear)
        assertFalse("un texte coupé ne dit peut-être pas tout", WebSearch.named("impots.gouv.fr " + "x ".repeat(200)).clear)
        // Où mène un lien que Google fait passer par une de ses pages
        assertEquals("https://www.marmiton.org/recettes?x=1", WebSearch.behind("https://www.google.com/url?sa=t&url=https%3A%2F%2Fwww.marmiton.org%2Frecettes%3Fx%3D1&ved=2")); assertEquals("https://www.impots.gouv.fr/", WebSearch.behind("https://duckduckgo.com/l/?uddg=https%3A%2F%2Fwww.impots.gouv.fr%2F"))
        for (l in listOf("https://exemple.com/url?q=https://www.impots.gouv.fr", "https://www.google.com/search?q=https://www.impots.gouv.fr", "https://www.google.com/aclk?adurl=https://www.impots.gouv.fr", "")) assertEquals(l, WebSearch.behind(l))
    }

    @Test
    fun aStrangeAddressIsSeen() {
        assertTrue(WebSearch.strange("va sur exemple.com")); assertTrue(WebSearch.strange("ouvre impots.gouv.fr.exemple.com")); assertFalse(WebSearch.strange("va sur www.impots.gouv.fr")); assertFalse(WebSearch.strange("envoyer une photo")); assertFalse(WebSearch.strange("écrire à m.dupont"))
        for (s in listOf("ouvre bit.ly/abc", "va sur www.gains", "va sur http://192.168.1.1/x", "va sur HTTP://EXEMPLE.COM")) assertTrue(s, WebSearch.strange(s))
        for (s in listOf("envoie la photo.De rien", "écrire à marie.dupont@exemple.fr", "mettre le réveil à 7.30", "aller sur gov.uk")) assertFalse(s, WebSearch.strange(s))
    }

    /** Sans le contrôle de l'écran, les mêmes étapes se lisent. */
    @Test
    fun theStepsOnPaper() {
        fun paper(s: String) = WebSearch.of(s)!!.let { GuideText.onPaper(WebSearch.steps(WebSearch.plan(it, "FR") ?: WebSearch.plain(it), "Chrome", paper = true)) }
        paper("cherche sur internet une recette de crêpes").let { l -> assertEquals(l.toString(), 5, l.size); assertEquals("Ouvre Chrome.", l[0]); assertTrue(l[1], "barre" in l[1]); assertEquals("Écris « recette de crêpes ».", l[2]); assertTrue(l[4], "Sponsorisé" in l[4]) }
        paper("trouver un plombier sur internet").let { l -> assertEquals(6, l.size); assertTrue(l[0], "proche" in l[0]) }
        paper("payer mes impôts en ligne").let { l -> assertTrue(l.last(), "impots.gouv.fr" in l.last()) }
        paper("va sur le site des impôts").let { l -> assertEquals(4, l.size); assertEquals("Écris « www.impots.gouv.fr ».", l[2]) }
    }
}
