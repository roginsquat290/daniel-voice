package com.pasapasdev.guidage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** « Montre-moi comment » : les demandes que Guidâge connaît d'avance, et celles qu'il laisse à l'IA. */
class GuideLibraryTest {

    private companion object {
        val WHATSAPP = InstalledApp("WhatsApp", "com.whatsapp")
        val MESSAGES = InstalledApp("Messages", "com.google.android.apps.messaging", roles = setOf(AppRole.SMS))
        val CONTACTS = InstalledApp("Contacts", "com.google.android.contacts")
        val PHONE = InstalledApp("Téléphone", "com.google.android.dialer")
        val PHOTOS = InstalledApp("Photos", "com.google.android.apps.photos")
        val GMAIL = InstalledApp("Gmail", "com.google.android.gm", roles = setOf(AppRole.MAIL))
        val PLAY = InstalledApp("Play Store", "com.android.vending")
        val MAPS = InstalledApp("Maps", "com.google.android.apps.maps")
        val YOUTUBE = InstalledApp("YouTube", "com.google.android.youtube")
        val CHROME = InstalledApp("Chrome", "com.android.chrome", roles = setOf(AppRole.BROWSER))
        val CLOCK = InstalledApp("Horloge", "com.google.android.deskclock")
        val MESSENGER = InstalledApp("Messenger", "com.facebook.orca")
        val OUTLOOK = InstalledApp("Outlook", "com.microsoft.office.outlook", roles = setOf(AppRole.MAIL))
        val GOOGLE = InstalledApp("Google", "com.google.android.googlequicksearchbox")
        val PHONE_APPS = listOf(GOOGLE, WHATSAPP, MESSAGES, CONTACTS, PHONE, PHOTOS, GMAIL, PLAY, MAPS, YOUTUBE, CHROME, CLOCK)
    }

    private fun find(goal: String, apps: List<InstalledApp> = PHONE_APPS, here: String = "") = GuideLibrary.find(goal, apps, here)

    /** L'appli ouverte et la phrase de fin suffisent à reconnaître un trajet. */
    private fun known(app: InstalledApp?, end: String, vararg goals: String) {
        val wrong = goals.map { it to find(it) }.filter { (_, f) -> f == null || f.app != app || f.steps.last().say != end }
        assertEquals(end, emptyList<String>(), wrong.map { (goal, f) -> "$goal : ${f?.app?.label} ${f?.steps?.last()?.say}" })
        assertEquals("prises pour un réglage du téléphone", emptyList<String>(), goals.filter { SettingsGuide.find("comment " + TextUtil.norm(it)) != null })
    }

    /** Les exemples de l'accueil s'affichent sans IA. */
    @Test
    fun theExamplesOfTheHomePageNeedNoAi() {
        val examples = MainActivity.EXAMPLES.map { Phrases.goal(it)!! }
        assertEquals(emptyList<String>(), examples.filter { find(it) == null && WebSearch.of(it) == null && ReadyAnswers.find("comment $it", ReadyAnswers.Brand.entries.first()) == null && SettingsGuide.find("comment " + TextUtil.norm(it)) == null })
    }

    @Test
    fun frequentRequestsNeedNoAi() {
        assertTrue("la documentation parle d'une cinquantaine de demandes : ${GuideLibrary.ways.size}", GuideLibrary.ways.size in 50..60)
        known(
            WHATSAPP, "Ton message vocal est parti.",
            "envoyer un message vocal sur WhatsApp", "envoyer un message vocal", "envoyer des messages vocaux avec WhatsApp", "faire un vocal sur WhatsApp", "enregistrer une note vocale dans WhatsApp",
            "on envoie un message vocal sur WhatsApp", "j'envoie un vocal", "on fait pour envoyer un message vocal sur WhatsApp", "faire pour laisser un message vocal", "je peux envoyer un message vocal sur WhatsApp",
            "envoyer un message vocal WhatsApp", "envoyer un message vocal à ma fille", "envoyer un message vocal à Marie sur WhatsApp", "envoyer un message audio par WhatsApp", "s'y prendre pour envoyer un vocal sur WhatsApp",
            "envoyer un message vocal sur WhatsApp s'il te plaît", "envoyer un message vocal à quelqu'un sur WhatsApp", "Envoyer un message vocal sur l'application WhatsApp"
        )
        known(WHATSAPP, "Ta photo est partie.", "envoyer une photo sur WhatsApp", "envoyer des photos sur WhatsApp à Paul", "partager une image avec WhatsApp", "prendre une photo sur WhatsApp", "envoyer une photo de ma galerie sur WhatsApp")
        known(WHATSAPP, "Ta vidéo est partie.", "envoyer une vidéo sur WhatsApp", "envoyer une vidéo à mon frère sur WhatsApp")
        known(WHATSAPP, "Ton document est parti.", "envoyer un document sur WhatsApp", "envoyer un PDF par WhatsApp", "joindre un fichier dans WhatsApp")
        known(WHATSAPP, "Ta position est partie.", "envoyer ma position sur WhatsApp", "partager ma localisation à Marie sur WhatsApp")
        known(WHATSAPP, "Ton message est parti.", "envoyer un message sur WhatsApp", "écrire un message à Marie sur WhatsApp", "envoyer un message WhatsApp à Marie", "écrire à Marie sur WhatsApp", "envoyer un WhatsApp à Marie")
        known(WHATSAPP, "La sauvegarde commence.", "sauvegarder mes discussions sur WhatsApp", "faire une sauvegarde de mes discussions sur WhatsApp", "sauvegarder WhatsApp")
        known(WHATSAPP, "Ça sonne.", "faire un appel vidéo sur WhatsApp", "appeler Marie en vidéo sur WhatsApp", "appeler quelqu'un en visio sur WhatsApp", "appeler Marie sur WhatsApp", "appeler quelqu'un sur WhatsApp", "passer un appel avec WhatsApp", "faire une visio sur WhatsApp", "appeler en vidéo sur WhatsApp")
        known(WHATSAPP, "Le message est supprimé.", "supprimer un message sur WhatsApp", "effacer un message WhatsApp", "supprimer un message pour tout le monde sur WhatsApp")
        known(WHATSAPP, "Ton groupe est créé.", "créer un groupe WhatsApp", "faire un groupe sur WhatsApp", "je crée un groupe sur WhatsApp")
        known(WHATSAPP, "Cette personne ne peut plus t'écrire ni t'appeler.", "bloquer quelqu'un sur WhatsApp", "bloquer un contact sur WhatsApp")
        known(WHATSAPP, "Choisis ta photo, puis valide : c'est fini.", "changer ma photo de profil sur WhatsApp", "changer la photo de profil WhatsApp")
        known(WHATSAPP, "Personne ne voit plus quand tu as lu, et toi non plus.", "désactiver les confirmations de lecture sur WhatsApp", "enlever les coches bleues sur WhatsApp")
        known(WHATSAPP, "Sur l'ordinateur, ouvre web.whatsapp.com, puis vise le carré affiché.", "utiliser WhatsApp sur mon ordinateur", "mettre WhatsApp sur l'ordinateur", "connecter WhatsApp Web")
        known(MESSAGES, "Ton message est parti.", "envoyer un SMS", "écrire un texto à Marie", "envoyer un SMS à quelqu'un")
        known(MESSAGES, "Ta photo est partie.", "envoyer une photo par SMS", "envoyer une photo par SMS à ma sœur")
        known(CONTACTS, "Ton contact est enregistré.", "ajouter un contact", "enregistrer un numéro", "créer un nouveau contact")
        known(CONTACTS, "Le contact est supprimé.", "supprimer un contact")
        known(PHONE, "Ce numéro ne peut plus t'appeler.", "bloquer un numéro", "bloquer un numéro de téléphone")
        known(GMAIL, "Ton mail est parti.", "envoyer un mail", "écrire un e-mail à mon médecin", "envoyer une photo par mail", "envoyer un document par mail à Paul")
        known(GMAIL, "Le mail est dans la corbeille.", "supprimer un mail dans Gmail", "supprimer des mails sur Gmail")
        known(PLAY, "Tes applications se mettent à jour.", "mettre à jour mes applications", "mettre à jour toutes les applications")
        known(PLAY, "Elle s'installe.", "installer une application", "télécharger une nouvelle application")
        known(PHOTOS, "Choisis maintenant la personne ou l'application.", "partager une photo dans Google Photos", "partager une photo avec l'appli Photos")
        known(MAPS, "Cette carte marchera sans internet.", "télécharger une carte hors connexion")
        known(YOUTUBE, "Tu es abonné à cette chaîne.", "m'abonner à une chaîne YouTube", "s'abonner à une chaîne sur YouTube")
        known(CHROME, "Ton historique est effacé.", "effacer l'historique dans Chrome", "effacer l'historique de Chrome", "supprimer mon historique sur Chrome", "effacer mes données de navigation dans Chrome")
        known(null, "Appuie en même temps sur le bouton Marche et sur Volume moins.", "faire une capture d'écran", "je fais une capture d'écran", "prendre une capture d'écran")
    }

    /** « Télécharger Doctolib sur internet » : depuis le Play Store, avec ce nom à écrire. */
    @Test
    fun anAppComesFromThePlayStore() {
        val steps = find("télécharger l'application Doctolib sur internet")!!.also { assertEquals(PLAY, it.app) }.steps
        assertEquals(listOf(Act.OPEN, Act.TAP, Act.TYPE, Act.ENTER, Act.PICK, Act.TAP, Act.END), steps.map { it.act })
        assertEquals("Doctolib", steps[2].text)
        assertEquals("Touche « Doctolib » dans la liste. Passe les lignes « Sponsorisé » : ce sont des publicités.", steps[4].say)
        assertEquals("son nom reste à écrire", "Écris le nom de l'application.", find("installer l'application de ma banque")!!.steps[2].say)
        find("télécharger WhatsApp sur mon téléphone")!!.let { assertEquals(WHATSAPP, it.app); assertEquals("« WhatsApp » est déjà sur ton téléphone.", it.steps.last().say) }
        for (trap in listOf("installer AnyDesk", "télécharger l'application TeamViewer QuickSupport", "télécharger RustDesk sur internet"))
            find(trap)!!.let { assertNull(trap, it.app); assertEquals(1, it.steps.size); assertTrue(it.steps[0].say, "Raccroche" in it.steps[0].say) }
        assertNull("aucun magasin que Guidâge connaisse", find("télécharger l'application Doctolib", PHONE_APPS - PLAY))
        assertTrue("et la recherche sur internet prévient", "magasin d'applications" in WebSearch.plan(WebSearch.Ask("télécharger l'application Doctolib"), "FR")!!.care)
        assertTrue("magasin d'applications" in WebSearch.plan(WebSearch.Ask("télécharger WhatsApp"), "FR")!!.care)
    }

    /** Un mot de plus change la demande : elle part à l'IA. */
    @Test
    fun anythingElseGoesToTheAi() {
        val taken = listOf(
            "envoyer un message vocal programmé sur WhatsApp", "envoyer un message vocal à Marie demain matin", "envoyer un message vocal sans que Marie le voie sur WhatsApp", "écouter un message vocal sur WhatsApp",
            "transcrire un message vocal sur WhatsApp", "récupérer un message supprimé sur WhatsApp", "envoyer une photo en HD sur WhatsApp", "envoyer une photo éphémère sur WhatsApp", "envoyer un message à tous mes contacts sur WhatsApp",
            "envoyer un message vocal sur Messenger", "envoyer une photo sur Instagram", "envoyer une photo", "supprimer un message", "bloquer quelqu'un", "créer un groupe", "vider la corbeille", "modifier une photo", "imprimer une photo",
            "répondre automatiquement aux SMS", "retrouver un SMS supprimé", "faire un virement", "effacer l'historique", "changer de fond d'écran", "", "WhatsApp", "une photo"
        ).mapNotNull { g -> find(g)?.let { "$g : ${it.steps.last().say}" } }
        assertEquals(emptyList<String>(), taken)
    }

    /** Un autre bouton, dans une autre appli du même genre : Guidâge ne devine pas. */
    @Test
    fun theRightAppOrNone() {
        assertNull("l'utilisateur regarde Messenger", find("envoyer un message vocal", PHONE_APPS + MESSENGER, here = MESSENGER.pkg))
        assertEquals("ailleurs, un message vocal se fait sur WhatsApp", WHATSAPP, find("envoyer un message vocal", PHONE_APPS + MESSENGER, here = "com.miui.home")?.app)
        assertEquals("déjà dans WhatsApp, inutile de le nommer", WHATSAPP, find("envoyer une photo", here = WHATSAPP.pkg)?.app)
        assertEquals("et dans Photos, la même phrase partage la photo", PHOTOS, find("envoyer une photo", here = PHOTOS.pkg)?.app)
        assertNull("deux applis de mail", find("envoyer un mail", PHONE_APPS + OUTLOOK))
        assertEquals("nommée, plus de doute", GMAIL, find("envoyer un mail avec Gmail", PHONE_APPS + OUTLOOK)?.app)
        assertNull("WhatsApp n'est pas installé", find("envoyer un message vocal", PHONE_APPS - WHATSAPP))
        assertNull("les SMS sont dans une autre appli", find("envoyer un SMS", listOf(InstalledApp("Messages", "com.android.mms", roles = setOf(AppRole.SMS)))))
        assertEquals("WhatsApp Business", "com.whatsapp.w4b", find("envoyer un message vocal", listOf(InstalledApp("WhatsApp Business", "com.whatsapp.w4b")))?.app?.pkg)
    }

    @Test
    fun thePersonIsNamed() {
        fun chat(goal: String) = find(goal)!!.steps.first { it.skip == Skip.IN_CHAT }
        chat("envoyer un message vocal à Marie Dupont sur WhatsApp").let { assertEquals("Touche la discussion avec Marie Dupont.", it.say); assertEquals(listOf("Marie Dupont"), it.on) }
        chat("envoyer un message vocal sur WhatsApp à Élodie").let { assertEquals("Touche la discussion avec Élodie.", it.say); assertEquals(listOf("Élodie"), it.on) }
        chat("envoyer un vocal à ma fille").let { assertEquals("Touche la discussion avec ta fille.", it.say); assertEquals("ce nom n'est pas forcément dans WhatsApp", listOf("ma fille"), it.on) }
        chat("appeler mon frère sur WhatsApp").let { assertEquals("Touche la discussion avec ton frère.", it.say) }
        chat("appeler Marie en vidéo sur WhatsApp").let { assertEquals("Touche la discussion avec Marie.", it.say) }
        chat("envoyer un message vocal à quelqu'un").let { assertEquals("Touche la discussion de ton choix.", it.say); assertTrue(it.on.isEmpty()) }
        chat("envoyer un message vocal sur WhatsApp").let { assertEquals("Touche la discussion de ton choix.", it.say); assertTrue(it.on.isEmpty()) }
    }

    /** Chaque trajet se suit : il s'ouvre, il finit, et chaque bouton a un nom à chercher et une consigne courte. */
    @Test
    fun everyRouteIsComplete() {
        assertEquals("rien à montrer", listOf("(faire|prendre)"), GuideLibrary.ways.filter { it.steps.size == 1 }.map { it.asks.toString().substringBefore(' ') })
        for ((asks, steps) in Sentences.ROUTES) {
            assertEquals(asks, Act.END, steps.last().act)
            assertEquals("$asks : une seule fin", 1, steps.count { it.act == Act.END })
            for (s in steps) {
                assertTrue("$asks : ${s.say}", s.say.isNotBlank() && s.say.last() in ".!?")
                assertTrue("trop long pour être lu d'un coup d'œil : ${s.say}", s.say.split(' ').size <= 16)
                assertTrue("un bouton sans nom : ${s.say}", s.act != Act.TAP || s.on.isNotEmpty())
                assertTrue("le téléphone dira où c'est : ${s.say}", GuideText.placeless(s.say, s.on).second.isEmpty() || s.act == Act.PICK || s.act == Act.LOOK || s.act == Act.END)
                assertEquals("garde son sens une fois enregistré", s, GuideStep.of(s.toJson()))
                assertTrue("« vous » : ${s.say}", !Regex("\\b(?:vous|votre|vos|\\p{L}+ez)\\b").containsMatchIn(s.say.replace("Sélectionner votre propre plan", "")))
            }
        }
    }

    /** Un bouton qui engage le dit : aucun avertissement ne doit s'ajouter à la consigne. */
    @Test
    fun aButtonThatEngagesSaysSo() {
        for ((asks, steps) in Sentences.ROUTES) for (s in steps.filter { it.act == Act.TAP }) for (name in s.on) {
            val kind = ConsentGuard.kindOf(name, ConsentGuard.Sight("com.whatsapp", "", ConsentGuard.Place.CHAT))
            assertEquals("$asks : « ${s.say} » pour « $name »", "", GuideText.warning(kind, s.say))
        }
    }

    /** Chrome abrège ce nom dans son menu (textes publiés de Chromium) : sur un vrai téléphone, le guidage s'arrêtait là. « Nouvel onglet », juste au-dessus, n'est pas le bon. */
    @Test
    fun chromeShortensItsIncognitoButton() {
        val step = find("ouvrir la navigation privée dans Chrome")!!.steps.last { it.act == Act.TAP }
        fun menu(vararg names: String) = GuideScreen("com.android.chrome", names.mapIndexed { i, n -> Spot(n, Zone(500, 100 + 130 * i, 1060, 230 + 130 * i), clickable = true) }, 1080, 2340)
        for (name in listOf("Nouvel onglet nav. privée", "Nouv. onglet nav. privée", "Nouvel onglet de navigation privée", "New Incognito tab"))
            assertEquals(name, GuideMatch.find(step, menu("Nouvel onglet", name, "Historique"))?.spot?.label)
        assertNull(GuideMatch.find(step, menu("Nouvel onglet", "Historique", "Favoris")))
    }
}
