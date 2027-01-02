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
}
