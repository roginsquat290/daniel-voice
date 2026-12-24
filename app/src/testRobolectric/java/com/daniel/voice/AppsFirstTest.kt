package com.daniel.voice

import android.app.Application
import android.content.Intent
import android.content.IntentFilter
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/**
 * L'appli installée passe avant le site : une phrase dite à Daniel, puis ce qui est vraiment lancé.
 * Comme sur un vrai téléphone, lancer ce que personne ne sait ouvrir échoue.
 */
@RunWith(RobolectricTestRunner::class)
class AppsFirstTest {

    private lateinit var app: Application
    private lateinit var phone: FakeApps
    private lateinit var cp: CommandProcessor
    private val said = mutableListOf<String>()
    private var question: String? = null
    private var answer: ((String) -> Unit)? = null

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        shadowOf(app).checkActivities(true)
        // Plusieurs applis possibles et aucune par défaut : Android affiche sa fenêtre de choix
        shadowOf(app.packageManager).setShouldShowActivityChooser(true)
        phone = FakeApps(app)
        phone.chrome()
        cp = CommandProcessor(app, Prefs(app), object : CommandProcessor.Listener {
            override fun say(text: String) { said.add(text) }
            override fun status(text: String) {}
            override fun stopListening() {}
            override fun needAccessibility() { said.add("ACCESSIBILITE") }
            override fun expectFollowUp(prompt: String, handler: (String) -> Unit) { question = prompt; answer = handler }
        })
    }

    /** Ce qui a été lancé, dans l'ordre (Robolectric rend le plus récent d'abord). */
    private fun opened(): List<Intent> = generateSequence { shadowOf(app).nextStartedActivity }.toList().reversed()

    private fun dire(phrase: String): List<Intent> {
        said.clear(); question = null; answer = null
        opened()
        cp.handle(phrase)
        ShadowLooper.idleMainLooper()
        return opened()
    }

    private fun repondre(phrase: String): List<Intent> {
        val h = answer
        assertNotNull("Daniel n'attend pas de réponse", h)
        question = null; answer = null
        h!!(phrase)
        ShadowLooper.idleMainLooper()
        return opened()
    }

    /** Une seule chose est lancée : l'appli elle-même, et aucune adresse. */
    private fun List<Intent>.isApp(pkg: String) {
        assertEquals("lancé : $this", 1, size)
        assertEquals(pkg, single().target)
        assertNull(single().dataString)
    }

    private fun List<Intent>.isLink(url: String, pkg: String?) {
        assertEquals("lancé : $this", 1, size)
        assertEquals(url, single().dataString)
        assertEquals(pkg, single().target)
    }

    // ------------------------------------------------------------------ ouvrir

    @Test
    fun goingToAServiceOpensItsApp() {
        phone.youtube(); phone.facebook(); phone.leboncoin()
        for (p in listOf("va sur YouTube", "ouvre YouTube", "lance YouTube", "ouvre You Tube s'il te plaît", "YouTube", "ouvre-moi l'appli YouTube", "regarde YouTube", "mets YouTube")) {
            dire(p).isApp(YOUTUBE)
            assertEquals(p, emptyList<String>(), said)
        }
        for (p in listOf(
            "va sur Facebook", "ouvre fb", "va voir Facebook", "ouvre l'application Facebook", "s'il te plaît ouvre Facebook", "Daniel, va sur Facebook", "ouvre s'il te plaît Facebook",
            "retourne sur Facebook", "passe sur Facebook", "ouvre à nouveau Facebook", "je veux Facebook", "connecte-toi sur Facebook", "tu peux m'ouvrir Facebook"
        )) dire(p).isApp(FACEBOOK)
        for (p in listOf("ouvre Leboncoin", "va sur le bon coin", "lance le Bon Coin")) dire(p).isApp(LEBONCOIN)
    }

    @Test
    fun missingAppOpensTheSiteAndSaysSo() {
        dire("va sur Facebook").isLink("https://www.facebook.com", null)
        assertEquals(listOf("Facebook n'est pas installé, j'ouvre le site."), said)
        dire("ouvre YouTube").isLink("https://www.youtube.com", null)
        assertEquals(listOf("YouTube n'est pas installé, j'ouvre le site."), said)
    }

    @Test
    fun askingForTheSiteOpensTheBrowser() {
        phone.leboncoin(); phone.youtube()
        for (p in listOf("va sur le site de Leboncoin", "ouvre le site de Leboncoin", "ouvre le site internet leboncoin", "site Leboncoin")) {
            dire(p).isLink("https://www.leboncoin.fr", CHROME)
            assertTrue("$p : $said", said.isEmpty())
        }
        dire("cherche vélo sur le site de Leboncoin").isLink("https://www.leboncoin.fr/recherche?text=v%C3%A9lo", CHROME)
        // Nommer le navigateur, c'est aussi demander le site
        for (p in listOf("ouvre YouTube sur internet", "va sur YouTube avec Chrome", "ouvre le site de YouTube dans le navigateur")) dire(p).isLink("https://www.youtube.com", CHROME)
        phone.install("Firefox", "org.mozilla.firefox", FakeApps.links())
        dire("ouvre YouTube dans Firefox").isLink("https://www.youtube.com", "org.mozilla.firefox")
        // Adresse inconnue : cherchée sur internet, avec le nom entier
        dire("va sur le site de la Poste").isLink("https://www.google.com/search?q=site%20de%20la%20Poste", null)
        dire("ouvre la page web de la Poste").isLink("https://www.google.com/search?q=page%20web%20de%20la%20Poste", null)
    }

    @Test
    fun theNamedMapAppShowsTheWay() {
        dire("navigue vers Lyon avec Waze")
        assertEquals("Waze n'est pas installé, j'ouvre le site.", said.single())   // aucune appli de cartes
        phone.install("Waze", "com.waze", FakeApps.links("waze.com")); phone.install("Maps", "com.google.android.apps.maps", FakeApps.links("www.google.com"))
        for (p in listOf("navigue vers Lyon avec Waze", "itinéraire vers Lyon sur Waze", "emmène-moi à Lyon avec Waze", "mets l'itinéraire pour Lyon sur Waze")) dire(p).isLink("https://waze.com/ul?q=Lyon", "com.waze")
        dire("va à la gare de Nîmes avec Google Maps").isLink("https://www.google.com/maps/dir/?api=1&destination=la%20gare%20de%20N%C3%AEmes&dir_action=navigate", "com.google.android.apps.maps")
        // Aucune carte nommée : la règle habituelle
        assertTrue(dire("va au marché avec Paul").isEmpty())
    }

    @Test
    fun openAGameShowsTheList() {
        assertEquals(listOf(AppsActivity::class.java.name), dire("ouvre un jeu").map { it.component?.className })
        assertEquals(listOf("Je ne vois pas de jeu sur ton téléphone."), said)
        phone.install("Candy Crush Saga", "com.king.candycrushsaga", category = android.content.pm.ApplicationInfo.CATEGORY_GAME)
        phone.install("Belote", "com.exemple.belote", category = android.content.pm.ApplicationInfo.CATEGORY_GAME)
        assertEquals("jeux", dire("lance un jeu").single().getStringExtra("family"))
        assertEquals(listOf("Tu as 2 jeux : Belote et Candy Crush Saga."), said)
        dire("joue à Candy Crush").isApp("com.king.candycrushsaga")
        // Sans doute un bouton de l'écran
        assertTrue(dire("ouvre le jeu").isEmpty())
    }

    @Test
    fun spokenAddressOpensThePage() {
        dire("va sur marmiton point org").isLink("https://marmiton.org", null)
        dire("va sur le site marmiton.org").isLink("https://marmiton.org", CHROME)
        // Une adresse d'un service installé s'ouvre dans son appli
        phone.leboncoin()
        dire("ouvre www.leboncoin.fr").isLink("https://www.leboncoin.fr", LEBONCOIN)
    }

    @Test
    fun aRemovedAppIsNotOpened() {
        phone.leboncoin()
        dire("ouvre Leboncoin").isApp(LEBONCOIN)
        phone.remove(LEBONCOIN)
        dire("ouvre Leboncoin").isLink("https://www.leboncoin.fr", null)
        assertEquals(listOf("Leboncoin n'est pas installé, j'ouvre le site."), said)
    }

    // ------------------------------------------------------------------ familles

    @Test
    fun twoBanksAsksWhichOne() {
        phone.install("Crédit Mutuel", "com.cm_prod.bad"); phone.install("Revolut", "com.revolut.revolut")
        assertTrue(dire("ouvre ma banque").isEmpty())
        assertEquals("Tu as Crédit Mutuel et Revolut. J'ouvre laquelle ?", question)
        repondre("la deuxième").isApp("com.revolut.revolut")
        dire("ouvre ma banque")
        repondre("crédit mutuel").isApp("com.cm_prod.bad")
        dire("ouvre ma banque")
        assertTrue(repondre("non merci").isEmpty())
        assertEquals("D'accord.", said.last())
        // L'utilisateur est passé à autre chose
        dire("ouvre ma banque")
        repondre("ouvre Chrome").isApp(CHROME)
    }

    @Test
    fun oneBankOpensAtOnce() {
        phone.install("Crédit Mutuel", "com.cm_prod.bad")
        dire("ouvre ma banque").isApp("com.cm_prod.bad")
        assertNull(question)
        phone.remove("com.cm_prod.bad")
        assertTrue(dire("ouvre ma banque").isEmpty())
        assertEquals(listOf("Je ne vois pas d'appli de banque sur ton téléphone."), said)
    }

    // ------------------------------------------------------------------ chercher dedans

    @Test
    fun searchGoesInsideTheInstalledApp() {
        phone.leboncoin(); phone.youtube()
        for (p in listOf("cherche vélo sur leboncoin", "Cherche un vélo sur Le Bon Coin", "trouve-moi un vélo sur Leboncoin s'il te plaît", "ouvre Leboncoin et cherche un vélo")) {
            dire(p).isLink("https://www.leboncoin.fr/recherche?text=v%C3%A9lo", LEBONCOIN)
            assertEquals(p, emptyList<String>(), said)
        }
        val yt = dire("regarde une recette de crêpes sur YouTube").single()
        assertEquals(Intent.ACTION_SEARCH, yt.action); assertEquals(YOUTUBE, yt.target); assertEquals("recette de crêpes", yt.searched)
        assertEquals("chats drôles", dire("youtube chats drôles").single().searched)
    }

    @Test
    fun missingAppSearchesTheSiteAndSaysSo() {
        dire("cherche vélo sur Leboncoin").isLink("https://www.leboncoin.fr/recherche?text=v%C3%A9lo", null)
        assertEquals(listOf("Leboncoin n'est pas installé, j'ouvre le site."), said)
        dire("cherche des chats sur YouTube").isLink("https://www.youtube.com/results?search_query=chats", null)
        assertEquals(listOf("YouTube n'est pas installé, j'ouvre le site."), said)
    }

    @Test
    fun withoutALinkNorScreenControlDanielOpensTheAppAndExplains() {
        phone.facebook()
        dire("cherche Marie Dupont sur Facebook").isApp(FACEBOOK)
        assertTrue(said.single(), said.single().startsWith("J'ai ouvert Facebook. Touche la loupe et écris « Marie Dupont »."))
    }

    @Test
    fun anAppWithAndroidSearchIsSearched() {
        phone.install("Marmiton", "com.marmiton.android", FakeApps.search())
        val i = dire("cherche tarte aux pommes sur Marmiton").single()
        assertEquals(Intent.ACTION_SEARCH, i.action); assertEquals("com.marmiton.android", i.target); assertEquals("tarte aux pommes", i.searched)
    }

    @Test
    fun nothingSaidAsksWhat() {
        phone.leboncoin()
        assertTrue(dire("fais une recherche sur Leboncoin").isEmpty())
        assertEquals("Que veux-tu chercher dans leboncoin ?", question)
        repondre("Un vélo.").isLink("https://www.leboncoin.fr/recherche?text=Un%20v%C3%A9lo", LEBONCOIN)
    }

    @Test
    fun thenSearchContinuesInTheOpenedApp() {
        phone.leboncoin()
        opened()
        cp.handle("ouvre Leboncoin puis cherche un vélo")
        ShadowLooper.idleMainLooper(3, TimeUnit.SECONDS)
        val i = opened()
        assertEquals(listOf(LEBONCOIN, LEBONCOIN), i.map { it.target })
        assertEquals("https://www.leboncoin.fr/recherche?text=v%C3%A9lo", i.last().dataString)
    }

    // ------------------------------------------------------------------ musique

    @Test
    fun musicOnTheNamedApp() {
        phone.deezer(); phone.spotify()
        val i = dire("mets Stromae sur Deezer").single()
        assertEquals(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH, i.action); assertEquals(DEEZER, i.target); assertEquals("Stromae", i.searched)
        // Deezer vient d'être choisi : Daniel ne repose pas la question
        val next = dire("joue la chanson Formidable").single()
        assertNull(question)
        assertEquals(DEEZER, next.target); assertEquals("Formidable", next.searched)
    }

    @Test
    fun severalMusicAppsAsksOnce() {
        phone.deezer(); phone.spotify()
        assertTrue(dire("joue Céline Dion").isEmpty())
        assertEquals("Tu as Deezer et Spotify. Avec laquelle ? Je m'en souviendrai.", question)
        assertEquals(SPOTIFY, repondre("Spotify").single().target)
        val i = dire("écoute Stromae").single()
        assertNull(question); assertEquals(SPOTIFY, i.target); assertEquals("Stromae", i.searched)
    }

    @Test
    fun musicWithoutAMusicAppGoesToYoutube() {
        phone.youtube()
        val i = dire("joue Stromae").single()
        assertEquals(YOUTUBE, i.target); assertEquals("Stromae", i.searched)
    }

    @Test
    fun pauseAndOtherSentencesOpenNothing() {
        phone.deezer(); phone.youtube(); phone.facebook()
        for (p in listOf("mets la musique sur pause", "mets la vidéo en pause", "pause", "chanson suivante", "mets la vidéo en pause sur YouTube", "joue la vidéo")) {
            assertTrue(p, dire(p).isEmpty()); assertTrue("$p : $said", said.isEmpty()); assertNull(p, question)
        }
        // Ni une chanson ni une appli
        for (p in listOf("écoute mon répondeur", "écoute la messagerie vocale", "écoute mes messages", "joue avec moi")) { assertTrue(p, dire(p).isEmpty()); assertNull(p, question) }
        assertEquals("Message personnel", dire("joue la chanson Message personnel").single().searched)
    }

    @Test
    fun anyMusicResumesThenStartsAPlayer() {
        phone.deezer()
        said.clear(); opened()
        cp.handle("mets de la musique")
        ShadowLooper.idleMainLooper(4, TimeUnit.SECONDS)
        // Rien ne s'est remis à jouer : l'appli de musique choisit elle-même
        val i = opened().single()
        assertEquals(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH, i.action); assertEquals(DEEZER, i.target); assertEquals("", i.searched)
        assertTrue(said.toString(), said.isEmpty())
    }

    @Test
    fun theRadioIsAnAppNotASong() {
        phone.deezer(); phone.install("Radio France", "com.radiofrance.radio.radiofrance.android", category = android.content.pm.ApplicationInfo.CATEGORY_AUDIO)
        for (p in listOf("mets la radio", "allume la radio", "écoute la radio", "ouvre la radio", "écoute Radio France")) dire(p).isApp("com.radiofrance.radio.radiofrance.android")
    }

    // ------------------------------------------------------------------ sans IA

    @Test
    fun withoutAiTheRightAppIsAtLeastOpened() {
        phone.facebook(); phone.youtube()
        phone.install("Messages", "com.google.android.apps.messaging", system = true); phone.install("Contacts", "com.google.android.contacts", system = true)
        phone.install("Météo", "com.miui.weather2", system = true); phone.install("Téléphone", "com.google.android.dialer", system = true)
        for (p in listOf("regarde mes messages", "est-ce que j'ai de nouveaux messages", "cherche les messages de Paul", "Messages")) dire(p).isApp("com.google.android.apps.messaging")
        dire("cherche Paul dans mes contacts").isApp("com.google.android.contacts")
        // Une appli au nom banal ne compte que si elle est nommée comme un endroit
        phone.install("Chat", "com.google.android.apps.dynamite")
        assertTrue(dire("publie une photo de mon chat").isEmpty())
        dire("publie une photo dans Chat").isApp("com.google.android.apps.dynamite")
        for (p in listOf("regarde la météo de demain", "la météo de demain", "météo")) dire(p).isApp("com.miui.weather2")
        for (p in listOf(
            "partage cette page sur Facebook", "ouvre la conversation avec Paul sur Facebook", "va sur la page de Paul sur Facebook", "ouvre mes messages Facebook", "regarde mes messages Facebook",
            "ouvre mon profil Facebook", "ouvre Facebook et publie une photo"
        )) {
            dire(p).isApp(FACEBOOK)
            assertTrue(said.single(), said.single().startsWith(if (Edition.AUTONOMOUS_AI) "J'ouvre Facebook. Pour le faire à ta place, il me faut une IA" else "J'ouvre Facebook. La suite est à toi."))
        }
        // Parler d'une appli n'est pas demander de l'ouvrir
        for (p in listOf(
            "ferme Facebook", "désinstalle Facebook", "Facebook ne marche plus", "j'ai un problème avec YouTube", "j'ai perdu mon téléphone", "mets le téléphone sur la table",
            "combien de temps j'ai passé sur Facebook", "le téléphone de Paul est cassé", "ouvre la conversation avec Paul", "va sur la photo de Paul",
            "mets à jour Facebook", "fais la mise à jour de Facebook", "ouvre le dossier X"
        )) assertTrue("« $p » ne doit rien ouvrir", dire(p).isEmpty())
    }

    /** « ouvre X et … » : l'appli, puis la commande simple qui suit. */
    @Test
    fun openThenDoSomethingSimple() {
        phone.facebook(); phone.youtube()
        for ((p, apps) in mapOf("ouvre Facebook et monte le son" to listOf(FACEBOOK), "ouvre Facebook et YouTube" to listOf(FACEBOOK, YOUTUBE))) {
            said.clear(); opened()
            cp.handle(p)
            ShadowLooper.idleMainLooper(3, TimeUnit.SECONDS)
            assertEquals(p, apps, opened().map { it.target }); assertTrue("$p : $said", said.isEmpty())
        }
    }

    @Test
    fun anUnknownNameHeardTwiceIsNotInstalled() {
        assertTrue(dire("ouvre Zorglub").isEmpty())
        assertTrue(said.toString(), said.single().startsWith("Je n'ai pas compris"))
        assertTrue(dire("ouvre Zorglub").isEmpty())
        assertEquals(listOf("Je ne trouve pas « Zorglub » sur ton téléphone."), said)
    }

    @Test
    fun withAiReadyTheSentenceIsLeftToIt() {
        assumeTrue("dans l'édition play, l'IA montre au lieu de faire", Edition.AUTONOMOUS_AI)
        Prefs(app).apiKey = "cle-de-test"
        assertTrue(AiRouter.anyReady(app))
        phone.facebook(); phone.install("Messages", "com.google.android.apps.messaging", system = true); phone.install("Galerie", "com.miui.gallery", system = true)
        // Le contrôle de l'écran est éteint : Daniel le demande avant de confier la tâche à l'IA
        for (p in listOf("regarde mes messages", "partage cette page sur Facebook", "désinstalle Facebook", "ouvre la conversation avec Paul", "ouvre la photo", "ouvre le message")) {
            assertTrue(p, dire(p).isEmpty()); assertEquals(p, listOf("ACCESSIBILITE"), said)
        }
        // Ce qui est clair se fait sans elle
        dire("va sur Facebook").isApp(FACEBOOK); dire("Facebook").isApp(FACEBOOK); dire("ouvre mes messages").isApp("com.google.android.apps.messaging")
        dire("ouvre mes photos").isApp("com.miui.gallery")
    }

    // ------------------------------------------------------------------ questions

    @Test
    fun questionsAreAnsweredAloudAndOnScreen() {
        phone.leboncoin(); phone.deezer(); phone.spotify()
        val yes = dire("est-ce que j'ai Leboncoin ?").single()
        assertEquals(AppsActivity::class.java.name, yes.component?.className)
        assertEquals(listOf("Oui, tu as leboncoin."), said)
        assertTrue(dire("est-ce que Vinted est installé ?").isEmpty())
        assertEquals(listOf("Non, Vinted n'est pas installé."), said)
        assertEquals(AppsActivity::class.java.name, dire("j'ai quoi comme applis de musique ?").single().component?.className)
        assertEquals(listOf("Tu as 2 applis de musique : Deezer et Spotify."), said)
        val n = InstalledApps.of(app).all().distinctBy { it.pkg }.size
        assertTrue(n >= 4)
        for (p in listOf("quelles applis sont installées ?", "combien d'applis j'ai ?")) {
            assertEquals(AppsActivity::class.java.name, dire(p).single().component?.className)
            assertEquals(listOf("Tu as $n applis. Voici la liste."), said)
        }
    }

    // ------------------------------------------------------------------ liens

    @Test
    fun aLinkOpensInTheAppThatKnowsIt() {
        phone.youtube()
        val p = PhoneActions(app)
        opened()
        assertTrue(p.openUrl("https://www.youtube.com/watch?v=abc")); opened().isLink("https://www.youtube.com/watch?v=abc", YOUTUBE)
        assertTrue(p.openUrl("https://www.youtube.com/watch?v=abc", forceBrowser = true)); opened().isLink("https://www.youtube.com/watch?v=abc", CHROME)
        assertTrue(p.openUrl("exemple.fr/page")); opened().isLink("https://exemple.fr/page", null)
        // Facebook est là mais ne déclare pas ses liens : sa page d'accueil ouvre l'appli, une page précise le navigateur
        phone.facebook()
        assertTrue(p.openUrl("https://www.facebook.com/")); opened().isApp(FACEBOOK)
        assertTrue(p.openUrl("https://www.facebook.com/groups/1")); opened().isLink("https://www.facebook.com/groups/1", null)
    }

    // ------------------------------------------------------------------ index

    @Test
    fun theIndexFollowsInstallsAndRemovals() {
        val index = InstalledApps.of(app)
        assertTrue(index === InstalledApps.of(app))
        assertFalse(index.all().any { it.pkg == LEBONCOIN })

        phone.leboncoin()
        assertEquals("leboncoin", index.byPackage(LEBONCOIN)?.label)
        assertTrue("ordre alphabétique", index.all().map { it.label }.let { it.indexOf("Chrome") < it.indexOf("leboncoin") })

        phone.remove(LEBONCOIN)
        assertNull(index.byPackage(LEBONCOIN))

        // Sans signal reçu, le compteur de changements d'Android rattrape
        phone.install("YouTube", YOUTUBE, FakeApps.search(), quiet = true)
        assertNull(index.byPackage(YOUTUBE))
        shadowOf(app.packageManager).addChangedPackage(0, YOUTUBE)
        assertEquals("YouTube", index.byPackage(YOUTUBE)?.label)
        assertEquals(setOf(AppRole.SEARCH), index.byPackage(YOUTUBE)?.roles)
        assertEquals(setOf(AppRole.BROWSER), index.byPackage(CHROME)?.roles)
    }

    @Test
    fun danielStaysPolite() {
        phone.leboncoin()
        val all = mutableListOf<String>()
        for (p in listOf("va sur Facebook", "cherche vélo sur Vinted", "est-ce que j'ai Leboncoin", "quelles applis sont installées", "ouvre ma banque", "ouvre l'appli zorglub", "j'ai quoi comme applis de tricot")) {
            dire(p); all += said; question?.let { all += it }
        }
        assertEquals(all.toString(), 7, all.size)
        all.forEach { s ->
            assertFalse(s, Regex("\\b(vous|votre|vos)\\b").containsMatchIn(s))
            assertFalse(s, Regex("[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}]").containsMatchIn(s))
            assertTrue(s, s.length < 160)
        }
    }

    /** Android range aussi les Paramètres parmi les écrans d'accueil : ce qu'on y touche doit rester retenu par « Regarde-moi faire ». */
    @Test
    fun theSettingsAreNotAHomeScreen() {
        val home = IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_HOME) }
        phone.install("Accueil MIUI", "com.miui.home", home, system = true)
        phone.install("Paramètres", "com.android.settings", home, system = true)
        assertEquals(setOf("com.miui.home"), AppLauncher(app).homes())
    }
}
