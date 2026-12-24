package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Retrouver une appli par le nom dit, sans jamais ouvrir la mauvaise. */
class AppNamesTest {

    private val audio = 1; private val video = 2; private val image = 3; private val social = 4; private val news = 5; private val maps = 6; private val game = 0
    private fun app(label: String, pkg: String, category: Int = -1, vararg roles: AppRole, activity: String = "", system: Boolean = false) =
        InstalledApp(label, pkg, category, roles.toSet(), activity, system)

    /** Un téléphone ordinaire. */
    private val phone = listOf(
        app("Agenda", "com.google.android.calendar", system = true),
        app("Amazon Shopping", "com.amazon.mShop.android.shopping"),
        app("Appareil photo", "com.android.camera", system = true),
        app("BNP Paribas", "net.bnpparibas.mescomptes"),
        app("Calculatrice", "com.miui.calculator", system = true),
        app("Candy Crush Saga", "com.king.candycrushsaga", game),
        app("CANAL+", "com.canal.android.canal", video),
        app("Chrome", "com.android.chrome", -1, AppRole.BROWSER, system = true),
        app("Contacts", "com.google.android.contacts", system = true),
        app("Deezer", "deezer.android.app", audio, AppRole.MUSIC),
        app("Facebook", "com.facebook.katana", social),
        app("France Télévisions", "fr.francetv.pluzz", video),
        app("Galerie", "com.miui.gallery", image, system = true),
        app("Gmail", "com.google.android.gm", -1, AppRole.MAIL, system = true),
        app("Google", "com.google.android.googlequicksearchbox", system = true),
        app("Google Maps", "com.google.android.apps.maps", maps, AppRole.MAPS, system = true),
        app("Horloge", "com.google.android.deskclock", system = true),
        app("Instagram", "com.instagram.android", social),
        app("L'Équipe", "fr.lequipe.lequipe", news),
        app("leboncoin", "fr.leboncoin"),
        app("Ma Banque", "fr.creditagricole.androidapp"),
        app("Messages", "com.google.android.apps.messaging", -1, AppRole.SMS, system = true),
        app("Messenger", "com.facebook.orca", social),
        app("Météo-France", "fr.meteo"),
        app("Météo", "com.miui.weather2", system = true),
        app("Mode d'emploi", "com.fabricant.notice", system = true),
        app("PagesJaunes", "com.pagesjaunes"),
        app("Paramètres", "com.android.settings", system = true),
        app("Play Store", "com.android.vending", system = true),
        app("Spotify", "com.spotify.music", audio, AppRole.MUSIC),
        app("Téléphone", "com.google.android.dialer", system = true),
        app("TF1+", "fr.tf1.mytf1", video),
        app("WhatsApp", "com.whatsapp", social),
        app("YouTube", "com.google.android.youtube", video, AppRole.SEARCH, system = true),
        app("YT Music", "com.google.android.apps.youtube.music", audio, AppRole.MUSIC, system = true),
    )

    private fun match(said: String, apps: List<InstalledApp> = phone, defaultFor: (AppFamily) -> InstalledApp? = { null }) = AppNames.match(said, apps, defaultFor)
    private fun opens(said: String, label: String) = assertEquals(said, label, (match(said) as? AppMatch.One)?.app?.label ?: match(said).toString())

    @Test
    fun saidInManyWays() {
        mapOf(
            "le bon coin" to "leboncoin", "Leboncoin" to "leboncoin", "l'appli Le Bon Coin" to "leboncoin", "you tube" to "YouTube", "youtube" to "YouTube",
            "whats app" to "WhatsApp", "insta" to "Instagram", "fb" to "Facebook", "messenger" to "Messenger", "amazon" to "Amazon Shopping",
            "canal plus" to "CANAL+", "Canal +" to "CANAL+", "canal" to "CANAL+", "tf1" to "TF1+", "l'équipe" to "L'Équipe", "équipe" to "L'Équipe",
            "maps" to "Google Maps", "google maps" to "Google Maps", "youtube music" to "YT Music", "chrome" to "Chrome", "gmail" to "Gmail",
            "candy crush" to "Candy Crush Saga", "france télévision" to "France Télévisions", "pages jaunes" to "PagesJaunes", "les pages jaunes" to "PagesJaunes",
            "météo france" to "Météo-France", "google" to "Google", "crédit agricole" to "Ma Banque", "bnp" to "BNP Paribas", "l'application Contacts" to "Contacts",
            "Leboncoin s'il te plaît" to "leboncoin"
        ).forEach { (said, label) -> opens(said, label) }
    }

    @Test
    fun families() {
        mapOf(
            "mes mails" to "Gmail", "ma boîte mail" to "Gmail", "les messages" to "Messages", "mes textos" to "Messages", "mes photos" to "Galerie", "la galerie" to "Galerie",
            "le navigateur" to "Chrome", "internet" to "Chrome", "la carte" to "Google Maps", "mon GPS" to "Google Maps", "l'appareil photo" to "Appareil photo",
            "la calculatrice" to "Calculatrice", "le réveil" to "Horloge", "le calendrier" to "Agenda", "les réglages" to "Paramètres", "mes contacts" to "Contacts",
            "la météo" to "Météo", "le répertoire" to "Contacts"
        ).forEach { (said, label) -> opens(said, label) }
    }

    @Test
    fun severalInAFamilyAsks() {
        // « Ma Banque » est aussi le nom d'une appli : seul « la banque » est ambigu
        val banks = match("la banque") as AppMatch.Several
        assertEquals(listOf("BNP Paribas", "Ma Banque"), banks.apps.map { it.label })
        opens("ma banque", "Ma Banque")
        assertEquals(3, (match("la musique") as AppMatch.Several).apps.size)
        // Une seule banque, ou une appli choisie par défaut dans Android : pas de question
        val one = phone.filter { it.label != "Ma Banque" }
        assertEquals("BNP Paribas", (match("ma banque", one) as AppMatch.One).app.label)
        val spotify = phone.first { it.label == "Spotify" }
        assertEquals(AppMatch.One(spotify), match("la musique", defaultFor = { if (it.key == "musique") spotify else null }))
    }

    @Test
    fun missing() {
        assertEquals("vinted", (match("Vinted") as AppMatch.Missing).service.key)
        assertEquals("tiktok", (match("tik tok") as AppMatch.Missing).service.key)
        assertEquals("banque", (match("ma banque", phone.filterNot { AppFamily.byKey("banque")!!.has(it) }) as AppMatch.Empty).family.key)
        // Google Pay n'est pas le Play Store, Google Photos n'est pas Google
        assertEquals(AppMatch.None, match("google pay"))
        assertEquals(AppMatch.None, match("google photos"))
    }

    @Test
    fun noFalsePositive() {
        listOf(
            "où est la météo de demain", "un vélo pas cher sur leboncoin ce soir", "la page", "la télé", "le", "la", "a", "une vidéo de mon chat à la plage", "le mode avion",
            "le wifi", "un truc", "la porte", "mon cœur", "le compte", "la note", "mets la table", "calcule 3 fois 4", "bonjour",
            "envoie un message à Paul", "le chrome du vélo", "la galerie marchande", "les contacts de Paul", "téléphone à maman",
            "raconte-moi une histoire avec un spotify et un deezer dedans", "", "   ", "?"
        ).forEach { assertEquals("« $it » ne doit rien ouvrir", AppMatch.None, match(it).let { m -> if (m is AppMatch.Empty) AppMatch.None else m }) }
    }

    /** « ouvre France » : un mot du nom suffit s'il ne désigne que quelques applis, et Daniel demande laquelle. */
    @Test
    fun oneWordOfTheName() {
        assertEquals(listOf("France Télévisions", "Météo-France"), (match("france") as AppMatch.Several).apps.map { it.label })
        opens("candy", "Candy Crush Saga")
        opens("calc", "Calculatrice")
    }

    @Test
    fun vagueWordIsNotAChoice() {
        val google = listOf("Google Agenda", "Google Drive", "Google Home", "Google Meet", "Google News").mapIndexed { i, l -> app(l, "com.google.app$i") }
        assertEquals(AppMatch.None, match("google one", google))
        assertEquals("Google Drive", (match("drive", google) as AppMatch.One).app.label)
        val credits = listOf(app("Crédit Agricole", "fr.ca"), app("Crédit Mutuel", "fr.cm"))
        assertEquals(2, (match("crédit", credits) as AppMatch.Several).apps.size)
        assertEquals("Crédit Mutuel", (match("crédit mutuel", credits) as AppMatch.One).app.label)
    }

    /** L'icône dit « Agenda », la personne dit « Google Agenda » : la marque doit être celle de l'appli. */
    @Test
    fun brandSaidWithTheName() {
        val apps = listOf(
            app("Agenda", "com.google.android.calendar"), app("Chrome", "com.android.chrome"), app("Photos", "com.google.android.apps.photos"),
            app("Outlook", "com.microsoft.office.outlook"), app("Notes", "com.samsung.android.app.notes"), app("Prime Video", "com.amazon.avod.thirdpartyclient")
        )
        mapOf(
            "Google Agenda" to "Agenda", "Google Chrome" to "Chrome", "l'appli Google Photos" to "Photos", "Microsoft Outlook" to "Outlook", "Samsung Notes" to "Notes",
            "Amazon Prime Video" to "Prime Video"
        ).forEach { (said, label) -> assertEquals(said, label, (match(said, apps) as? AppMatch.One)?.app?.label) }
        listOf("Samsung Agenda", "Google Notes", "Microsoft Photos").forEach { assertEquals(it, AppMatch.None, match(it, apps)) }
    }

    /** Une appli de paiement peut se déclarer pour les adresses mail : elle n'est pas une messagerie. */
    @Test
    fun payingByMailAddressIsNotReadingMail() {
        val apps = phone + app("PayPal", "com.paypal.android.p2pmobile", -1, AppRole.MAIL)
        assertEquals("Gmail", (match("mes mails", apps) as AppMatch.One).app.label)
        assertEquals(listOf("Gmail"), AppFamily.named("mails")!!.of(apps).map { it.label })
        // Deux vraies messageries : Daniel demande
        assertEquals(2, (match("mes mails", apps + app("Spark", "com.readdle.spark", -1, AppRole.MAIL)) as AppMatch.Several).apps.size)
    }

    @Test
    fun twoAppsWithTheSameName() {
        val samsung = app("Messages", "com.samsung.android.messaging", -1, AppRole.SMS, system = true)
        val both = phone + samsung
        assertEquals(samsung, (match("messages", both) { samsung } as AppMatch.One).app)
        assertTrue(match("messages", both) is AppMatch.One)
    }

    @Test
    fun liteVersionCounts() {
        val lite = listOf(app("Lite", "com.facebook.lite"))
        assertEquals("com.facebook.lite", (match("Facebook", lite) as AppMatch.One).app.pkg)
        val both = lite + app("Facebook", "com.facebook.katana")
        assertEquals("com.facebook.katana", (match("Facebook", both) as AppMatch.One).app.pkg)
    }

    @Test
    fun answeringWhichOne() {
        val c = listOf(app("Deezer", "deezer.android.app"), app("Spotify", "com.spotify.music"), app("YT Music", "com.google.android.apps.youtube.music"))
        mapOf(
            "Spotify" to "Spotify", "avec Spotify" to "Spotify", "la deuxième" to "Spotify", "la première" to "Deezer", "la dernière" to "YT Music", "2" to "Spotify",
            "le trois" to "YT Music", "youtube music" to "YT Music", "ouvre Deezer" to "Deezer", "plutôt Deezer" to "Deezer"
        ).forEach { (said, label) -> assertEquals(said, label, AppNames.choose(said, c)?.label) }
        listOf("non", "aucune", "je ne sais pas", "la quatrième", "quelle heure est-il").forEach { assertNull(it, AppNames.choose(it, c)) }
    }

    @Test
    fun familyLists() {
        fun of(name: String) = AppFamily.named(name)?.of(phone)?.map { it.label }
        assertEquals(listOf("Deezer", "Spotify", "YT Music"), of("musique"))
        assertEquals(listOf("Candy Crush Saga"), of("jeux"))
        assertEquals(listOf("CANAL+", "France Télévisions", "TF1+", "YouTube"), of("films"))
        assertEquals(listOf("Facebook", "Instagram"), of("réseaux sociaux"))
        assertEquals(listOf("L'Équipe"), of("actualités"))
        assertEquals(listOf("Amazon Shopping", "leboncoin"), of("shopping"))
        assertEquals(listOf("Messages", "Messenger", "WhatsApp"), of("messagerie"))
        assertEquals(listOf("Météo-France", "Météo"), of("la météo"))
        assertNull(AppFamily.named("mode d'emploi"))
    }

    @Test
    fun filterWhileTyping() {
        fun f(typed: String) = AppNames.filter(typed, phone).map { it.label }
        assertEquals(phone.size, f("").size)
        assertEquals(listOf("Facebook", "Messenger"), f("faceb"))   // « Facebook Messenger »
        assertEquals(listOf("leboncoin"), f("bon coin"))
        assertEquals(listOf("Instagram"), f("insta"))
        assertEquals(listOf("Météo-France", "Météo"), f("METEO"))
        assertEquals(listOf("Messages", "Messenger", "Google Maps").toSet(), f("m").toSet() intersect setOf("Messages", "Messenger", "Google Maps"))
        assertEquals("Ma Banque", f("ma").first())   // celles qui commencent ainsi d'abord
        assertEquals(emptyList<String>(), f("zzz"))
        assertEquals(emptyList<String>(), f("???"))
    }

    @Test
    fun howToSearchInside() {
        fun by(label: String) = phone.first { it.label == label }.searchBy
        listOf("YouTube", "leboncoin", "Deezer", "Google Maps", "Chrome", "Google", "Play Store").forEach { assertEquals(it, SearchBy.DIRECT, by(it)) }
        listOf("Facebook", "Instagram", "WhatsApp", "Amazon Shopping", "TF1+").forEach { assertEquals(it, SearchBy.MAGNIFIER, by(it)) }
        listOf("Calculatrice", "Horloge", "Ma Banque", "Météo", "Paramètres").forEach { assertEquals(it, SearchBy.NONE, by(it)) }
    }

    // ------------------------------------------------------------------ invite de l'IA

    @Test
    fun promptListsNamesOnly() {
        val b = InstalledApps.promptBlock(phone)
        assertTrue(b, b.startsWith("Applications installées : "))
        assertTrue(b, b.contains("YouTube") && b.contains("leboncoin") && b.contains("Calculatrice"))
        assertFalse(b, b.contains("com.") || b.contains("fr."))
        assertTrue(b, b.contains("plutôt que le site"))
        assertTrue(b, b.length <= 900)
        // Une banque en dit trop sur la personne : pas citée sans raison
        assertFalse(b, b.contains("BNP") || b.contains("Ma Banque"))
    }

    @Test
    fun promptPutsTheRequestFirst() {
        val b = InstalledApps.promptBlock(phone, "ouvre Ma Banque et regarde aussi le bon coin puis Vinted")
        val list = b.substringAfter("Applications installées : ").substringBefore(".\n").split(", ")
        assertEquals(setOf("Ma Banque", "leboncoin"), list.take(2).toSet())
        assertTrue(b, b.contains("Pas installé : Vinted."))
    }

    @Test
    fun promptRespectsTheLimit() {
        val many = (1..300).map { app("Appli numéro $it", "com.exemple.a$it") } + phone
        for (max in listOf(0, 50, 200, 250, 300, 400, 900, 3000, 20_000)) {
            val b = InstalledApps.promptBlock(many, "cherche un vélo sur leboncoin", max)
            assertTrue("$max : ${b.length}", b.length <= max)
            if (max in 300..3000) assertTrue(b, b.contains("leboncoin") && b.contains("liste incomplète"))
            if (max == 20_000) assertFalse(b.contains("liste incomplète"))
        }
        assertTrue(InstalledApps.promptBlock(emptyList()).contains("plutôt que le site"))
    }

    @Test
    fun privateAppsNeedToBeNamed() {
        val apps = listOf(app("Tinder", "com.tinder"), app("Doctolib", "fr.doctolib.www"), app("Ameli", "fr.cnamts.it.activity"), app("Radio France", "com.radiofrance"))
        assertFalse(InstalledApps.promptBlock(apps, "mets la radio").let { it.contains("Tinder") || it.contains("Doctolib") || it.contains("Ameli") })
        assertTrue(InstalledApps.promptBlock(apps, "ouvre doctolib et prends rendez-vous").contains("Doctolib"))
    }

    // ------------------------------------------------------------------ questions

    @Test
    fun questionsAboutApps() {
        fun q(s: String) = AppQuestion.parse(s)
        listOf("combien d'applis j'ai ?", "combien d'applications sont installées sur mon téléphone", "j'ai combien d'applis", "combien ai-je d'applications").forEach {
            assertEquals(it, AppQuestion.Q.Count, q(it))
        }
        listOf(
            "quelles applis sont installées ?", "quelles sont mes applications", "montre-moi mes applis", "liste des applis installées", "liste mes applications",
            "affiche la liste des applications", "mes applis", "quelles applications j'ai sur mon téléphone", "ouvre mes applications"
        ).forEach { assertEquals(it, AppQuestion.Q.All, q(it)) }
        mapOf(
            "j'ai quoi comme applis de musique ?" to "musique", "quelles applis de musique j'ai ?" to "musique", "combien d'applis de banque j'ai" to "banque",
            "est-ce que j'ai une appli de météo" to "météo", "montre-moi mes applis de photos" to "photos", "j'ai quoi comme jeux" to "jeux", "quels jeux j'ai sur mon téléphone" to "jeux",
            "est-ce que j'ai des jeux" to "jeux", "est-ce que j'ai un navigateur" to "navigateur"
        ).forEach { (s, f) -> assertEquals(s, AppQuestion.Q.Of(f), q(s)) }
        mapOf(
            "est-ce que j'ai Leboncoin ?" to ("Leboncoin" to false), "j'ai WhatsApp ?" to ("WhatsApp" to false), "est-ce que j'ai l'appli SNCF Connect" to ("SNCF Connect" to true),
            "est-ce que Vinted est installé" to ("Vinted" to true), "Facebook est-il installé ?" to ("Facebook" to true),
            "est-ce que j'ai Deezer sur mon téléphone" to ("Deezer" to false), "est-ce que l'application Météo-France est installée ?" to ("Météo-France" to true),
            "est-ce que tu as Facebook" to ("Facebook" to false), "j'ai Facebook ou pas ?" to ("Facebook" to false), "Daniel, est-ce que tu vois Deezer" to ("Deezer" to false)
        ).forEach { (s, e) -> assertEquals(s, AppQuestion.Q.Has(e.first, e.second), q(s)) }
    }

    @Test
    fun notQuestionsAboutApps() {
        listOf(
            "est-ce que j'ai des messages", "est-ce que j'ai un rendez-vous demain", "combien j'ai de batterie", "combien d'applis sont ouvertes", "ferme mes applis",
            "quelles applis sont ouvertes", "j'ai mal à la tête mais ça va mieux depuis que j'ai pris mon médicament ce matin", "quel temps fait-il", "applis",
            "application", "mes messages", "j'ai quoi comme messages", "ouvre l'appli photo", "supprime l'appli Vinted", ""
        ).forEach { s ->
            val q = AppQuestion.parse(s)
            // « applis » tout court est la liste
            if (s == "applis") assertEquals(AppQuestion.Q.All, q) else assertNull("$s -> $q", q)
        }
    }

    @Test
    fun theAppWhereItHappensOpensWithoutTheAi() {
        fun place(said: String) = AppNames.place(said, phone)?.label
        mapOf(
            "envoyer une photo sur WhatsApp" to "WhatsApp",
            "créer un groupe dans l'appli WhatsApp" to "WhatsApp",
            "envoyer des messages qui disparaissent sur whats app" to "WhatsApp",
            "mettre une story sur Instagram sans la partager" to "Instagram",
            "changer la sonnerie dans les paramètres" to "Paramètres",
            "joindre un fichier avec Gmail" to "Gmail",
        ).forEach { (said, app) -> assertEquals(said, app, place(said)) }
        listOf(
            "bloquer un numéro", "désinstaller WhatsApp", "couper les notifications dans WhatsApp", "mettre à jour l'application sur Facebook", "supprimer Facebook",
            "partager une vidéo YouTube sur WhatsApp", "envoyer une photo sur Signal", "poser le téléphone sur la table"
        ).forEach { assertNull(it, place(it)) }
    }
}
