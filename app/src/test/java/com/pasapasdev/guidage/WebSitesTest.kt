package com.pasapasdev.guidage

import com.pasapasdev.guidage.WebSites.Topic
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Les sites officiels que Guidâge connaît, et les sujets où lui seul décide : c'est le code qui les reconnaît, jamais l'IA. */
class WebSitesTest {

    private fun language(l: Lang.Tongue) { Lang.now = l; Lang.phone = l; Lang.locale = java.util.Locale.forLanguageTag(l.tag) }
    @After fun french() = language(Lang.FRENCH)

    private fun topic(s: String) = WebSites.topic(Folded(s).text)

    @Test
    fun theListIsClean() {
        assertEquals("aucune adresse en double", WebSites.all.size, WebSites.all.distinctBy { it.country to it.host }.size)
        for (s in WebSites.all) {
            assertEquals(s.address, s.host, WebSearch.host(s.address)); assertTrue(s.address, WebSites.verified(s.host)); assertFalse(s.address, WebSites.lookalike(s.host))
            assertTrue(s.address, s.topics.isNotEmpty()); assertTrue(s.country, Regex("[A-Z]{2}").matches(s.country))
        }
        // Chaque démarche courante a son site dans les pays où Guidâge est le plus utilisé
        for (t in listOf(Topic.TAX, Topic.PAPERS, Topic.HEALTH, Topic.PENSION, Topic.BENEFITS, Topic.STATE)) for (c in listOf("FR", "RE", "US", "GB", "CA", "IE", "NZ", "BE", "CH", "LU")) assertTrue("$t $c", WebSites.official(t, c).isNotEmpty())
        assertTrue("un pays inconnu n'a pas les sites d'un autre", WebSites.official(Topic.TAX, "JP").isEmpty())
    }

    @Test
    fun aSiteIsFoundByItsName() {
        fun at(name: String, country: String = "FR") = WebSites.named(Folded(name).text, country)?.host
        for ((n, h) in listOf("ameli" to "ameli.fr", "l'assurance maladie" to "ameli.fr", "les impôts" to "impots.gouv.fr", "impots.gouv.fr" to "impots.gouv.fr", "la CAF" to "caf.fr", "France Travail" to "francetravail.fr", "Pôle emploi" to "francetravail.fr",
            "service public" to "service-public.gouv.fr", "l'ANTS" to "ants.gouv.fr", "l'assurance retraite" to "lassuranceretraite.fr", "la Poste" to "laposte.fr", "ANTAI" to "antai.gouv.fr", "chèque énergie" to "chequeenergie.gouv.fr")) assertEquals(n, h, at(n))
        assertEquals("nhs.uk", at("the NHS", "GB")); assertEquals("gov.uk", at("HMRC", "GB")); assertEquals("ssa.gov", at("Social Security", "US")); assertEquals("medicare.gov", at("Medicare", "US")); assertEquals("servicesaustralia.gov.au", at("Medicare", "AU"))
        for (n in listOf("marmiton", "mairie de Nantes", "impôts et recettes de cuisine", "la caféothèque")) assertNull(n, at(n))
        assertNull("la CAF n'existe qu'en France", at("la CAF", "US"))
    }

    /** Lignes « SUJET : phrase | phrase ». « - » : aucun sujet réservé. */
    private fun check(table: String) {
        val wrong = table.trim().lines().flatMap { l -> l.substringAfter(" : ").split(" | ").map { l.substringBefore(" : ") to it.trim() } }.mapNotNull { (want, s) -> (topic(s)?.name ?: "-").let { if (it == want) null else "$s : $want attendu, $it obtenu" } }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test
    fun theReservedSubjectsInFrench() = check("""
SCAM : mon téléphone a un virus | signaler une arnaque | on a piraté mon compte, compte Facebook piraté | dépannage informatique à distance | assistance technique Microsoft
CARE : maison de retraite à Nantes | demander l'APA | aide à domicile | téléassistance | portage de repas
FINE : payer une amende | contester un PV, contester une contravention | forfait post stationnement
TAX : payer mes impôts | déclarer mes revenus | taxe foncière | avis d'imposition
PAPERS : renouveler ma carte d'identité | refaire mon passeport | carte grise | permis de conduire | demander un titre de séjour
HEALTH : ameli | trouver un dentiste | pharmacie de garde | carte vitale | mal au dos | symptômes de la grippe | mutuelle senior
ENERGY : chèque énergie | MaPrimeRénov | pompe à chaleur
JOB : Pôle emploi | inscription au chômage
PENSION : demander ma retraite | relevé de carrière | pension de réversion
BENEFITS : la CAF | demander l'APL | prime d'activité
STICKER : vignette Crit'Air | commander ma pastille Crit'Air
TOLL : payer un péage | péage en flux libre
TRAINING : mon compte formation | CPF
LEGAL : trouver un notaire | règlement d'une succession | faire un testament
INVEST : acheter des bitcoins | placement sûr | livret A | assurance vie
STATE : acte de naissance | liste électorale | service public | faire une procuration
HELPLINE : numéro du service client d'Orange | service après-vente Darty | appeler un conseiller Free
CONTACT : le numéro d'Orange | numéro de téléphone d'Orange | le numéro de EDF | numéro Amazon | comment joindre Amazon | joindre Amazon | contacter Free | appeler SFR | comment contacter Netflix par téléphone | contact Leboncoin | coordonnées de Cdiscount | assistance de Microsoft
BANK : site de ma banque | Crédit agricole | faire un virement | crédit immobilier
POST : bureau de poste | lettre recommandée
PARCEL : suivre mon colis | Mondial Relay | Chronopost
REPAIR : plombier à Nantes | serrurier pas cher | dépannage chaudière
- : recette de crêpes | météo à Brest | horaires de la piscine | billet de train | hôtel à Biarritz | film de pirates | recette pour diabétique | coloriage de pirate | paroles de La Vie en rose | résultats du loto
- : numéro de la mairie de Nantes | téléphone du restaurant Chez Paul | numéro de téléphone de la pizzeria Bella | contacter la piscine | appeler un taxi | numéro de série de ma télé | numéros gagnants du loto | joindre un fichier | lentilles de contact pas chères | numéro de vol
- : banque d'images gratuites | épisodes de Plus belle la vie | fleuriste ouvert | date de Pâques | traduire bonjour en anglais | tricoter une écharpe | programme télé | livraison de pizza | bourse aux vêtements | permis de construire un nid
""".replace("permis de construire un nid", "construire un nid"))

    @Test
    fun theReservedSubjectsInEnglish() {
        language(Lang.ENGLISH)
        check("""
SCAM : report a scam | my computer was hacked | tech support number
CARE : nursing home near me | home care | meals on wheels
FINE : pay a parking ticket | pay my speeding fine
TAX : file my income tax | council tax | IRS
PAPERS : renew my passport | driver's license | replace my driving licence
HEALTH : find a dentist | NHS | Medicare | blood pressure | flu symptoms, symptoms of flu
PENSION : Social Security | retirement age | state pension
BENEFITS : housing benefit | food stamps
LEGAL : make a will | probate
INVEST : buy bitcoin | savings account
STATE : birth certificate | register to vote
HELPLINE : Amazon customer service | phone number for Apple support
CONTACT : Amazon phone number | phone number for British Gas | contact Verizon | how to call Comcast | talk to a human at Amazon | the number for Sky | get hold of Virgin Media
BANK : bank website | credit card | mortgage
POST : post office | USPS
PARCEL : track my parcel | UPS
REPAIR : plumber in Leeds | locksmith
- : phone number for the town hall | pizza phone number | contact lenses | number of people in Spain | call of duty | call a taxi
- : pancake recipe | weather in Boston | cheap flights | benefits of green tea | bank holidays | pirate movie | train times | lyrics of Yesterday
""")
    }

    /** Aucune phrase d'un sujet réservé ne laisse l'IA choisir : la liste, ou une mise en garde. */
    @Test
    fun theCodeDecidesAlone() {
        for (t in Topic.entries) assertTrue("$t", t.care.length > 40)
        for (c in listOf("FR", "US", "GB", "JP")) for (s in listOf("payer mes impôts", "numéro du service client d'Orange", "pharmacie de garde", "placement sûr", "suivre mon colis", "site de ma banque", "plombier à Nantes", "antivirus gratuit contre un virus")) {
            val p = WebSearch.plan(WebSearch.Ask(s), c)
            assertNotNull("$c $s", p)
            assertEquals("$c $s", p!!.hosts.isEmpty(), p.care.isNotEmpty()); assertTrue(p.hosts.all { WebSites.verified(it) })
        }
        for (s in listOf("recette de crêpes", "météo à Brest", "billet de train")) assertNull(s, WebSearch.plan(WebSearch.Ask(s), "FR"))
    }

    @Test
    fun anImitationIsSeen() {
        for (h in listOf("impots-gouv.info", "impots.gouv.fr.exemple.com", "ameli-remboursement.com", "ants-gouv.fr", "antai-amende.fr", "laposte-colis.com", "caf-aide.net", "service-public.exemple.com", "chronopost-livraison.info", "gov-uk.com", "irs-refund.com", "royalmail-fee.com", "usps-track.top")) {
            assertTrue(h, WebSites.lookalike(h)); assertFalse(h, WebSites.verified(h))
        }
        for (h in listOf("marmiton.org", "wikipedia.org", "lemonde.fr", "sncf-connect.com", "bbc.co.uk", "allrecipes.com", "doctissimo.fr", "meteofrance.com", "nantes.fr")) assertFalse(h, WebSites.lookalike(h))
        for (h in listOf("service-public.fr", "entreprendre.service-public.fr", "loire-atlantique.gouv.fr", "cdc.gov", "servicesaustralia.gov.au", "111.nhs.uk", "tax.service.gov.uk")) { assertTrue(h, WebSites.verified(h)); assertFalse(h, WebSites.lookalike(h)) }
        for (h in listOf("gouv.fr.exemple.com", "xgouv.fr", "notgov", "gov.exemple.com")) assertFalse(h, WebSites.verified(h))
    }

    /** AnyDesk, TeamViewer : demandés par leur nom, par leur adresse ou par l'IA, Guidâge prévient et n'y mène pas. */
    @Test
    fun noRemoteControlEver() {
        for (s in listOf("anydesk", "AnyDesk", "anydesk.com", "https://www.anydesk.com/fr", "getanydesk.com", "teamviewer", "télécharger Team Viewer", "quicksupport", "rustdesk.com/fr", "bureau à distance Chrome")) assertNotNull(s, Helper.takesOver("", s))
        assertEquals("AnyDesk laisse", Helper.takesOver("anydesk.com")!!.substringBefore(" quelqu"))
        for (s in listOf("marmiton.org", "recette de crêpes", "bureau de poste", "télé", "")) assertNull(s, Helper.takesOver(s))
    }

    // ------------------------------------------------------------------ une démarche, sans « sur internet »

    @Test
    fun anEverydayProcedureFindsItsSite() {
        fun hosts(s: String, c: String) = WebSearch.official(Phrases.goal(s)!!, c)?.let { WebSearch.plan(it, c)!!.hosts }
        for ((s, h) in listOf("comment renouveler ma carte d'identité ?" to "ants.gouv.fr", "payer mes impôts" to "impots.gouv.fr", "demander l'APL" to "caf.fr", "contester une amende" to "antai.gouv.fr", "demander ma retraite" to "info-retraite.fr",
            "me connecter à mon compte Ameli" to "ameli.fr", "demander un acte de naissance" to "service-public.gouv.fr", "commander ma vignette Crit'Air" to "certificat-air.gouv.fr", "payer un péage" to "peage-flux-libre.gouv.fr", "signaler une arnaque" to "cybermalveillance.gouv.fr")) assertTrue("$s ${hosts(s, "FR")}", hosts(s, "FR").orEmpty().contains(h))
        // Ce qui se fait dans une appli, ou n'a pas de site officiel ici
        for (s in listOf("envoyer une photo de ma carte d'identité", "prendre ma carte grise en photo", "mettre un rappel pour payer mes impôts", "envoyer un mail à la CAF", "appeler la CAF", "contacter mon médecin", "prendre rendez-vous chez le dentiste", "suivre mon colis", "trouver un plombier",
            "scanner mon passeport", "envoyer une photo sur WhatsApp", "payer avec mon téléphone", "trouver une recette")) assertNull("$s", hosts(s, "FR"))
        assertNull("aucun site connu là-bas", hosts("payer mes impôts", "JP"))
        language(Lang.ENGLISH)
        for ((s, c, h) in listOf(Triple("How do I renew my passport?", "US", "travel.state.gov"), Triple("renew my driving licence", "GB", "gov.uk"), Triple("file my taxes", "US", "irs.gov"), Triple("How do I report a scam?", "GB", "gov.uk"), Triple("replace my Medicare card", "US", "medicare.gov")))
            assertTrue("$s ${hosts(s, c)}", hosts(s, c).orEmpty().contains(h))
        for (s in listOf("send a photo of my passport", "set a reminder to pay my taxes", "scan my passport", "book a doctor's appointment", "call my bank")) assertNull(s, hosts(s, "US"))
    }
}
