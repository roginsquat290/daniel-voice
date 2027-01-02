package com.pasapasdev.guidage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ce que Guidâge reconnaît de lui-même sur un écran qui n'était pas prévu. */
class GuideSightTest {

    /** Vu sur un Pixel 11 et un Pixel 5 : une appli neuve ou trop ancienne demande autre chose d'abord. */
    @Test
    fun anAppMayAskForAnAccountOrAnUpdateFirst() {
        fun page(vararg l: String) = Page("com.google.android.apps.photos", *l).screen()
        assertEquals("Utiliser Messages sans compte", GuideSight.closer(page("#Bienvenue !", "#Connectez-vous à votre compte Google pour profiter du meilleur", "Se connecter", "Utiliser Messages sans compte"), alone = false)?.name)
        GuideSight.gate(page("#Mettre à jour Google Photos", "#Cette version n'est plus disponible. Pour continuer à utiliser Photos, mettez à jour", "Mettre à jour maintenant"))!!.let { assertTrue(it.update); assertEquals("Mettre à jour maintenant", it.name) }
        GuideSight.gate(page("#Conservez vos souvenirs en lieu sûr", "#Vos photos et vidéos seront sauvegardées de manière sécurisée", "Se connecter"))!!.let { assertFalse(it.update); assertEquals("Se connecter", it.name) }
        assertEquals("Connexion", GuideSight.gate(page("Options", "#Connectez-vous à votre compte pour accéder à des applications", "Connexion"))?.name)
        GuideSight.gate(page("Options", "#Connectez-vous à votre compte pour accéder à des applications"))!!.let { assertFalse(it.update); assertNull(it.zone) }
        GuideSight.gate(page("#Mettez à jour votre application", "#Hay una actualización disponible con funciones nuevas", "ACTUALIZAR"))!!.let { assertTrue(it.update); assertEquals("ACTUALIZAR", it.name) }
        assertNull("une appli qui marche sans compte", GuideSight.gate(page("Rechercher", "Notifications", "Se connecter", "Accueil", "Vous")))
        assertNull(GuideSight.gate(page("#Wi-Fi", "Mettre à jour")))
    }


    private fun spot(label: String, l: Int, t: Int, r: Int, b: Int, tap: Boolean = true, field: Boolean = false) = Spot(label, Zone(l, t, r, b), clickable = tap, editable = field)
    private fun screen(vararg s: Spot, shade: Boolean = false) = GuideScreen("com.exemple", s.toList(), W, H, shade)

    @Test
    fun aCrossClosesAWindowThatCameByItself() {
        val title = spot("Avantage Senior", 60, 300, 1000, 400, tap = false)
        for (name in listOf("Fermer", "Fermer la fenêtre", "close", "iv_close", "Close banner", "btn close", "ic_close", "croix", "dismiss", "Fermer – bouton")) {
            val c = GuideSight.closer(screen(title, spot(name, 940, 150, 1060, 270)), alone = true)
            assertEquals(name, Zone(940, 150, 1060, 270), c?.zone)
            assertEquals("$name se voit comme une croix", "", c?.name)
        }
        assertEquals("un bouton en toutes lettres se lit", "Fermer", GuideSight.closer(screen(title, spot("Fermer", 100, 1200, 980, 1320)), alone = true)?.name)
        for (name in listOf("Fermer le compte", "Fermer la session", "Se déconnecter", "Clore mon dossier", "Magasins à proximité fermés")) assertNull(name, GuideSight.closer(screen(title, spot(name, 100, 300, 980, 420)), alone = true))
    }

    @Test
    fun aCrossIsNotEnoughWhenTheUserOpenedThePage() {
        val cross = spot("Fermer", 20, 120, 140, 240)
        assertNull(GuideSight.closer(screen(cross, spot("Recadrer", 800, 120, 900, 220)), alone = false))
        assertNull("il est en train d'écrire", GuideSight.closer(screen(cross, spot("Objet", 0, 400, W, 500, field = true)), alone = true))
        assertNull("tout en bas, ce n'est pas celle de la page", GuideSight.closer(screen(spot("Fermer", 940, 2100, 1060, 2220)), alone = true))
        for (name in listOf("Plus tard", "Non merci", "Continuer sans accepter", "Tout refuser", "Skip", "No thanks", "Not now")) assertEquals(name, name, GuideSight.closer(screen(spot(name, 100, 1900, 980, 2020)), alone = false)?.name)
        for (name in listOf("Accepter", "Refuser l'appel", "Envoyer", "Annuler", "Suivant")) assertNull(name, GuideSight.closer(screen(spot(name, 100, 1900, 980, 2020)), alone = true))
        assertNull("le volet des notifications", GuideSight.closer(screen(spot("Plus tard", 100, 1900, 980, 2020), shade = true), alone = true))
    }

    @Test
    fun profilesAndAccountsAreRecognized() {
        fun page(title: String, vararg names: String) = screen(spot(title, 100, 300, 980, 400, tap = false), *names.mapIndexed { k, n -> spot(n, 150 + k % 2 * 430, 700 + k / 2 * 550, 500 + k % 2 * 430, 1150 + k / 2 * 550) }.toTypedArray())
        for (t in listOf("Qui est-ce ?", "Qui regarde ?", "Who's watching?", "Choisissez un profil", "Choisis ton profil", "Choose a profile", "Sélectionner un compte", "Choose an account", "Choisir un compte pour continuer vers SNCF")) {
            val who = GuideSight.who(page(t, "Léa", "Papy", "Ajouter un profil"))
            assertEquals(t, listOf("lea", "papy"), who?.names)
            assertEquals(t, Zone(150, 700, 930, 1150), who?.zone)
            assertEquals(t, "compte" in t || "account" in t, who?.account)
        }
        for (t in listOf("Mon profil", "Modifier le profil", "Compte", "Qui peut voir ma photo", "Gérer les comptes", "Photo de profil")) assertNull(t, GuideSight.who(page(t, "Léa", "Papy")))
        assertNull("un seul profil ne se choisit pas dans la page", GuideSight.who(page("Qui est-ce ?", "Léa"))!!.zone)
    }

    @Test
    fun anAlbumIsColumnsOfPictures() {
        fun grid(n: Int, label: (Int) -> String) = screen(*(0 until n).map { k -> spot(label(k), k % 3 * 360, 300 + k / 3 * 360, k % 3 * 360 + 356, 656 + k / 3 * 360) }.toTypedArray())
        assertTrue(GuideSight.album(grid(9) { "" }))
        assertTrue(GuideSight.album(grid(9) { "Photo prise le $it décembre" }))
        assertFalse("trop peu", GuideSight.album(grid(4) { "" }))
        assertFalse("les icônes de l'accueil", GuideSight.album(grid(12) { "Appli $it" }))
        assertFalse("une liste", GuideSight.album(screen(*(0 until 9).map { k -> spot("", 0, k * 200, W, k * 200 + 190) }.toTypedArray())))
    }

    @Test
    fun aSearchIsToldFromAMessage() {
        for (s in listOf("Rechercher", "Rechercher dans les messages", "Search or type URL", "url_bar", "Rechercher des applis et des jeux", "Où allez-vous ?", "search_src_text", "Poser une question")) assertTrue(s, GuideSight.searches(s))
        for (s in listOf("Message", "Objet", "À", "Rédigez un e-mail", "Nom du groupe", "Ajouter une légende", "")) assertFalse(s, GuideSight.searches(s))
    }

    @Test
    fun theKeyThatConfirmsIsKnownByItsName() {
        mapOf("Rechercher" to GuideSight.Key.SEARCH, "Search" to GuideSight.Key.SEARCH, "Envoyer" to GuideSight.Key.SEND, "Suivant" to GuideSight.Key.NEXT, "OK" to GuideSight.Key.DONE, "Terminé" to GuideSight.Key.DONE, "Aller" to GuideSight.Key.GO,
            "Entrée" to GuideSight.Key.LINE, "Enter" to GuideSight.Key.LINE, "Retour à la ligne" to GuideSight.Key.LINE).forEach { (name, key) -> assertEquals(name, key, GuideSight.key(name)) }
        for (name in listOf("a", "Supprimer", "Espace", "Maj", "Émoji", "", "Français (AZERTY)")) assertNull(name, GuideSight.key(name))
        // Sur le téléphone de Florian : clavier de 1568 à 2270, touche de 919 à 1068 et de 2128 à 2243
        val z = GuideSight.keyPlace(Zone(0, 1568, 1080, 2270))
        assertTrue("$z", z.overlap(Zone(919, 2128, 1068, 2243)) > 0.8f)
    }

    @Test
    fun everyFieldSaysWhatToWrite() {
        mapOf("À" to GuideField.TO, "À – Destinataires" to GuideField.TO, "To" to GuideField.TO, "Cc" to GuideField.COPY, "Objet" to GuideField.SUBJECT, "Objet *" to GuideField.SUBJECT, "Rédigez un e-mail" to GuideField.BODY, "Message" to GuideField.MESSAGE,
            "Prénom (obligatoire)" to GuideField.FIRST_NAME, "Numéro de téléphone" to GuideField.PHONE, "Code postal" to GuideField.POSTCODE, "Ville" to GuideField.CITY, "Date de naissance" to GuideField.BIRTH, "Départ" to GuideField.LEAVING,
            "Arrivée" to GuideField.GOING, "Nom du groupe" to GuideField.GROUP, "Rechercher dans les messages" to GuideField.SEARCH, "Rechercher ou saisir une adresse Web" to GuideField.URL
        ).forEach { (label, field) -> assertEquals(label, field, GuideField.of(label)) }
        assertNull("rien d'inventé", GuideField.of("Référence du dossier"))
        // Une consigne vague est remplacée, une consigne précise reste
        fun said(label: String, say: String) = GuideText.of(GuideStep(Act.TYPE, listOf(label), say = say))
        assertEquals("Écris le nom ou l'adresse e-mail de la personne.", said("À", "Écris dans le champ « À »."))
        assertEquals("Écris le nom de ton ami.", said("À", "Écris le nom de ton ami."))
        assertEquals("Écris en deux ou trois mots de quoi parle ton mail. Par exemple : Des nouvelles.", said("Objet", "Remplis l'objet."))
        assertEquals("Écris ici ce qui est demandé : « Référence du dossier ».", said("Référence du dossier", ""))
        GuideField.entries.forEach { f -> assertTrue("$f", f.text.endsWith(".") || f.text.endsWith("?")); assertNotNull(f.text) }
    }

    /** Android vérifie qui est là. Ses réglages parlent aussi d'empreinte et de code : rien n'y est demandé. */
    @Test
    fun theFingerprintRequestIsNotASettingsPage() {
        fun lock(vararg labels: String, pkg: String = SETTINGS, shade: Boolean = false) = GuideSight.lock(Page(pkg, *labels, shade = shade).screen())
        assertTrue(lock("#Confirmez votre schéma", "Annuler")); assertTrue(lock("#Dessinez votre schéma pour continuer")); assertTrue(lock("#Confirm your PIN", "Cancel"))
        assertTrue(lock("#Gmail", "#Touchez le capteur d'empreinte digitale", "Annuler", pkg = "com.android.systemui", shade = true))
        assertTrue(lock("#Vérification", "#Confirmez que c'est bien vous", pkg = "com.google.android.gms"))
        assertFalse("la liste des réglages", lock("Wi-Fi", "Bluetooth", "Affichage", "Empreinte, visage et code", "Utiliser un mot de passe", "Batterie", "Son", "Applications"))
        assertFalse("l'ajout d'une empreinte", lock("#Ajouter une empreinte", "#Posez votre doigt sur le capteur", "Plus tard"))
        assertFalse("une autre appli", lock("#Confirmez votre code", "Valider", pkg = WHATSAPP))
        assertFalse("le volet", lock("Wi-Fi", "Bluetooth", "Lampe torche", pkg = "com.android.systemui", shade = true))
        assertFalse("la page de Google", lock("#Connexion", "Créer un compte", "Suivant", pkg = "com.google.android.gms"))
    }
}
