package com.pasapasdev.guidage

import com.pasapasdev.guidage.TaskStep.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** « Montre-moi une tâche » : ce qui est retenu des gestes de l'utilisateur, sans téléphone. */
class TaskRecorderTest {

    private fun tap(label: String, pkg: String = "app") = TaskStep(Kind.TAP, label, pkg = pkg)
    private fun write(field: String, text: String, pkg: String = "app") = TaskStep(Kind.TYPE, field, text, pkg)

    /** Le téléphone pendant la démonstration : ses applis, son clavier, et l'écran juste avant chaque geste. */
    private class Host : TaskRecorder.Host {
        val apps = mapOf(WHATSAPP to "WhatsApp", SETTINGS to "Paramètres")
        var keyboard = false
        var screen: GuideScreen? = null
        val restarted = mutableListOf<String>()
        val later = mutableListOf<(GuideScreen) -> Unit>()
        override fun app(pkg: String, icon: String) = apps[pkg]
        override fun before() = screen
        override fun after(then: (GuideScreen) -> Unit) { later += then }
        override fun restart(pkg: String, name: String) { restarted += name }
        override fun keyboardOpen() = keyboard
    }

    private val host = Host()
    private val rec = TaskRecorder("moi", setOf(HOME), host)
    private var at = 10_000L

    private fun page(pkg: String, name: String, after: Long = 300) { at += after; rec.page(pkg, name, at) }
    private fun touch(vararg parts: String, pkg: String = SETTINGS, view: String = "", zone: Zone? = null, after: Long = 2000, long: Boolean = false, field: Boolean = false, tile: Boolean = false) {
        at += after; rec.tapped(TaskRecorder.Tap(pkg, parts.toList(), view, zone, at, long, field, tile))
    }
    private fun types(text: String, field: String = "Message", pkg: String = WHATSAPP) = text.indices.forEach { at += 150; rec.typed(pkg, field, "", text.take(it + 1), false, at) }
    private fun told() = rec.steps().map { it.told() }

    // ------------------------------------------------------------------ du premier au dernier geste

    /** Ce qui s'est perdu sur un vrai téléphone : l'accueil dit deux fois le nom de l'appli, et personne n'avait noté le retour. */
    @Test
    fun aWholeTaskIsKept() {
        page(HOME, "$HOME.launcher.Launcher")
        touch("Paramètres", "Paramètres", pkg = HOME)
        page(SETTINGS, "$SETTINGS.MiuiSettings")
        assertEquals("elle repart de sa première page", listOf("Paramètres"), host.restarted)
        page(SETTINGS, "$SETTINGS.MiuiSettings")
        touch("Wi-Fi", "MaBox")
        page(SETTINGS, "$SETTINGS.wifi.WifiActivity")
        touch("Retour", pkg = GuidePhone.SYSTEM_UI, view = "com.android.systemui:id/back")
        page(SETTINGS, "$SETTINGS.MiuiSettings")
        touch("Affichage")
        assertEquals(listOf("ouvrir Paramètres", "toucher Wi-Fi", "revenir en arrière", "toucher Affichage"), told())
        val (open, wifi, back) = rec.steps()
        assertEquals(SETTINGS, open.pkg); assertEquals("Wi-Fi – MaBox", wifi.label); assertEquals("$SETTINGS/$SETTINGS.MiuiSettings", back.page); assertEquals(true, back.on)
    }

    /** Un dossier, le tiroir des applis ou une recherche à l'accueil : seule compte l'appli qui s'ouvre. */
    @Test
    fun onlyTheAppThatOpensMatters() {
        touch("Google", "dossier", pkg = HOME); touch("WhatsApp", pkg = HOME)
        page(WHATSAPP, "com.whatsapp.Main"); touch("Marie", pkg = WHATSAPP)
        page(HOME, "$HOME.launcher.Launcher"); page(SETTINGS, "$SETTINGS.Main"); page(HOME, "$HOME.launcher.Launcher")
        page(WHATSAPP, "com.whatsapp.Main"); touch("Appels", pkg = WHATSAPP)
        assertEquals(listOf("ouvrir WhatsApp", "toucher Marie", "ouvrir WhatsApp", "toucher Appels"), told())
    }

    /** Un écran de démarrage, un menu ou un chargement ne sont pas des pages où l'on revient. */
    @Test
    fun aBackIsOnlyKeptWhenTheUserWentBack() {
        page(WHATSAPP, "com.whatsapp.Splash"); page(WHATSAPP, "com.whatsapp.Main")
        touch("Marie", pkg = WHATSAPP); page(WHATSAPP, "com.whatsapp.LoadingDialog"); page(WHATSAPP, "com.whatsapp.Conversation", after = 2500)
        // La flèche de l'appli ramène en arrière : c'est un bouton comme un autre
        touch("Revenir en haut de la page", pkg = WHATSAPP); page(WHATSAPP, "com.whatsapp.Main")
        touch("Paul", pkg = WHATSAPP); page(WHATSAPP, "com.whatsapp.Conversation")
        // Un doigt glissé depuis le bord de l'écran ne se voit qu'à la page qui revient
        page(WHATSAPP, "com.whatsapp.Main", after = 4000)
        touch("Appels", pkg = WHATSAPP)
        assertEquals(listOf("ouvrir WhatsApp", "toucher Marie", "toucher Revenir en haut de la page", "toucher Paul", "revenir en arrière", "toucher Appels"), told())
        assertNull("il n'a pas vu le bouton", rec.steps()[4].on)
    }

    @Test
    fun aBackThatOnlyClosesTheKeyboardIsNotKept() {
        page(WHATSAPP, "com.whatsapp.Main"); touch("Marie", pkg = WHATSAPP)
        host.keyboard = true; types("J'arrive")
        rec.onKeyboard(true); touch("Retour", pkg = GuidePhone.SYSTEM_UI, view = "com.android.systemui:id/back"); rec.onKeyboard(false)
        touch("Envoyer", pkg = WHATSAPP)
        assertEquals(listOf("ouvrir WhatsApp", "toucher Marie", "écrire « J'arrive »", "toucher Envoyer"), told())
    }

    /** « Retour » jusqu'à l'accueil, puis une autre appli : elle s'ouvrira par son nom. À la fin, il n'y a rien à quitter. */
    @Test
    fun leavingAnAppIsNotAStep() {
        fun back() = touch("Retour", pkg = GuidePhone.SYSTEM_UI, view = "com.android.systemui:id/back")
        page(WHATSAPP, "com.whatsapp.Main"); touch("Marie", pkg = WHATSAPP); back(); page(HOME, "$HOME.Launcher")
        page(SETTINGS, "$SETTINGS.Main"); touch("Affichage"); page(SETTINGS, "$SETTINGS.Display"); back(); page(SETTINGS, "$SETTINGS.Main")
        assertEquals(listOf("ouvrir WhatsApp", "toucher Marie", "ouvrir Paramètres", "toucher Affichage"), told())
    }

    @Test
    fun theTextIsTheFinalOne() {
        page(WHATSAPP, "com.whatsapp.Main")
        touch("Message", pkg = WHATSAPP, field = true); types("J'arrive")
        touch("Envoyer", pkg = WHATSAPP)
        // Le message parti, le champ se vide tout seul
        at += 50; rec.typed(WHATSAPP, "Message", "", "", false, at)
        assertEquals(listOf("ouvrir WhatsApp", "écrire « J'arrive »", "toucher Envoyer"), told())
    }

    /** Un doigt qui tremble touche deux fois. Deux pages de suite ont un bouton « Suivant ». */
    @Test
    fun aTremblingFingerAndTheSameButtonTwice() {
        page(SETTINGS, "$SETTINGS.Main"); touch("Suivant"); touch("Suivant", after = 200); touch("Suivant", after = 1500)
        assertEquals(listOf("ouvrir Paramètres", "toucher Suivant", "toucher Suivant"), told())
    }

    /** Le nom retenu est celui que le doigt a touché, pas celui que le bouton prend ensuite. */
    @Test
    fun theNameIsTheOneTheFingerSaw() {
        val zone = Zone(0, 200, 1000, 400)
        page(SETTINGS, "$SETTINGS.Main")
        host.screen = GuideScreen(SETTINGS, listOf(Spot("Lire", zone, clickable = true, pkg = SETTINGS, view = "a:id/play")), W, H)
        touch("Pause", view = "a:id/play", zone = zone)
        val s = rec.steps().last()
        assertEquals("Lire", s.label); assertEquals("a:id/play", s.view); assertEquals(462, s.x); assertEquals(125, s.y)
    }

    /** L'interrupteur : ce qui compte est la position où il est resté. */
    @Test
    fun aSwitchIsKeptWithItsPosition() {
        val row = Zone(0, 200, W, 400)
        page(SETTINGS, "$SETTINGS.Wifi"); touch("Wi-Fi", zone = row)
        val after = GuideScreen(SETTINGS, listOf(Spot("Wi-Fi", row, clickable = true, pkg = SETTINGS), Spot("", Zone(900, 260, 1040, 340), checked = true, pkg = SETTINGS)), W, H)
        host.later.forEach { it(after) }
        assertEquals(listOf("ouvrir Paramètres", "activer Wi-Fi"), told())
    }

    @Test
    fun aQuickSettingIsKeptANotificationIsNot() {
        touch("Wi-Fi, MaBox", pkg = GuidePhone.SYSTEM_UI, tile = true)
        touch("Marie : on se voit ce soir ?", pkg = GuidePhone.SYSTEM_UI)
        page(WHATSAPP, "com.whatsapp.Main"); touch("Appels", pkg = WHATSAPP)
        assertEquals(listOf("toucher Wi-Fi dans les réglages rapides", "ouvrir WhatsApp", "toucher Appels"), told())
    }

    /** Un bouton sans nom ni repère : l'utilisateur le touchera lui-même. Un long message n'est pas gardé en entier. */
    @Test
    fun whatHasNoNameIsLeftToTheUser() {
        page(SETTINGS, "$SETTINGS.Main"); touch(""); touch("", view = "a:id/plus")
        touch("Un très long message que l'utilisateur a touché et qui ne regarde vraiment personne d'autre que lui")
        assertEquals(listOf("ouvrir Paramètres", "un geste que tu feras toi-même", "toucher un bouton sans nom", "toucher Un très long message que l'utilisateur a touché et qui ne…"), told())
    }

    @Test
    fun nothingToKeep() {
        page(HOME, "$HOME.Launcher"); assertTrue(rec.steps().isEmpty())
        rec.typed(WHATSAPP, "Mot de passe", "", "x", true, at); assertTrue(rec.steps().isEmpty()); assertTrue(TaskRecorder.clean(listOf(TaskStep(Kind.BACK))).isEmpty())
    }

    // ------------------------------------------------------------------ ce qui ne se garde jamais

    @Test
    fun secretsTypedInOrdinaryFieldsAreNotKept() {
        // Numéros d'essai publics, jamais ceux d'une personne
        for (x in listOf(
            write("Numéro", "4111 1111 1111 1111"), write("Compte", "FR14 2004 1010 0505 0001 3M02 606"), write("Compte", "fr1420041010050500013m02606"),
            write("Code de vérification", "482913"), write("CVV", "123"), write("Code SMS", "G-48291"), write("", "482 913"), write("", "G-48291"), write("", "7KX2P9"), write("Chiffre 1 sur 6", "4"),
            write("Mot de passe", "Soleil!bleu-de-juin"), write("Password", "abcdefghijklmnop"), write("Code de secours", "4829 1038 5521"),
            write("Montant", "50", "com.boursorama.android.clients"), tap("7", "com.boursorama.android.clients")
        )) assertTrue("à écarter : $x", TaskRecorder.secret(x))
        for (x in listOf(
            write("Rechercher", "pizza"), write("", "bonjour Marie"), write("", "iphone 15"), write("Code postal", "75001"), write("Message", "rendez-vous à 15 h"),
            write("Quantité", "3"), tap("7", "com.android.calculator2"), tap("Virements", "com.boursorama.android.clients")
        )) assertTrue("à garder : $x", !TaskRecorder.secret(x))
    }

    /** À la place d'un code, la tâche refaite rendra la main : rien de ce qui a été composé n'est gardé. */
    @Test
    fun aCodeTappedOnAKeypadIsNotKept() {
        fun taps(digits: String, pkg: String) = listOf(tap("Ouvrir", pkg)) + digits.map { tap("$it", pkg) } + tap("Valider", pkg)
        for (code in listOf("4829", "1111")) TaskRecorder.clean(taps(code, "com.exemple.coffre")).let { assertEquals(listOf(Kind.TAP, Kind.SECRET, Kind.TAP), it.map { s -> s.kind }); assertEquals(listOf("Ouvrir", "", "Valider"), it.map { s -> s.label }) }
        // Composer un numéro, ou choisir le 3 du mois, reste possible
        assertEquals(6, TaskRecorder.withoutKeypad(taps("3179", "com.google.android.dialer")).size)
        assertEquals(3, TaskRecorder.withoutKeypad(taps("3", "com.exemple.agenda")).size)
    }

    @Test
    fun aPasswordLeavesOnlyAPause() {
        page(WHATSAPP, "com.whatsapp.Main"); touch("Se connecter", pkg = WHATSAPP)
        "azerty".forEach { at += 100; rec.typed(WHATSAPP, "Mot de passe", "", "$it", true, at) }
        at += 100; rec.typed(WHATSAPP, "Code de vérification", "", "482913", false, at)
        touch("Valider", pkg = WHATSAPP)
        assertEquals(listOf("ouvrir WhatsApp", "toucher Se connecter", "ton mot de passe ou ton code, que tu écriras toi-même", "toucher Valider"), told())
        assertTrue(rec.sawPassword)
        assertFalse(TaskStep.json(rec.steps()).toString().contains("482913"))
    }

    // ------------------------------------------------------------------ gardé, puis relu

    @Test
    fun whatIsKeptIsReadBackTheSame() {
        val all = listOf(
            TaskStep(Kind.OPEN, "WhatsApp", pkg = WHATSAPP), TaskStep(Kind.TAP, "Wi-Fi – MaBox", pkg = SETTINGS, view = "a:id/b", on = false, x = 500, y = 120), TaskStep(Kind.LONG, "Marie"),
            TaskStep(Kind.TYPE, "Message", "J'arrive", WHATSAPP), TaskStep(Kind.BACK, pkg = WHATSAPP, page = "a/b", on = true), TaskStep(Kind.TILE, "Wi-Fi", on = true), TaskStep(Kind.YOURS), TaskStep(Kind.SECRET)
        )
        assertEquals(all, TaskStep.all(TaskStep.json(all)))
        // Un geste sans nom ne se referait pas : la tâche entière est écartée
        assertNull(TaskStep.all(TaskStep.json(all + TaskStep(Kind.TAP)))); assertNull(TaskStep.all(org.json.JSONArray()))
    }

    // ------------------------------------------------------------------ le retrouver

    private fun spot(label: String, row: Int, view: String = "", pkg: String = WHATSAPP, click: Boolean = true, edit: Boolean = false, checked: Boolean? = null) =
        Spot(label, Zone(0, row * 200, W, row * 200 + 150), clickable = click, editable = edit, pkg = pkg, view = view, checked = checked)
    private fun found(step: TaskStep, vararg spots: Spot) = TaskFinder.find(step, GuideScreen(WHATSAPP, spots.toList(), W, H))?.zone?.top?.div(200)

    @Test
    fun aButtonIsFoundEvenWhenItsDetailsChanged() {
        fun tap(label: String, view: String = "", y: Int = -1) = TaskStep(Kind.TAP, label, pkg = WHATSAPP, view = view, x = if (y < 0) -1 else 500, y = y)
        assertEquals("le même", 1, found(tap("Wi-Fi – MaBox"), spot("Wi-Fi direct", 0), spot("Wi-Fi – MaBox", 1)))
        assertEquals("l'état a changé", 1, found(tap("Wi-Fi – MaBox"), spot("Wi-Fi direct", 0), spot("Wi-Fi – Désactivé", 1)))
        assertEquals("un message est arrivé", 0, found(tap("Messages"), spot("Messages, 3 non lus", 0), spot("Appels", 1)))
        assertEquals("il a été lu", 0, found(tap("Messages, 3 non lus"), spot("Messages", 0), spot("Appels", 1)))
        assertEquals("la photo de Marie vient d'abord", 2, found(tap("Marie"), spot("Paul", 1), spot("Photo de profil – Marie – 10:42", 2)))
        assertEquals("sans nom, son repère suffit", 1, found(tap("", "a:id/plus"), spot("Appels", 0), spot("", 1, "a:id/plus")))
        assertEquals("deux fois le même nom : le plus près de l'endroit montré", 3, found(tap("Plus d'options", y = 270), spot("Plus d'options", 0), spot("Plus d'options", 1), spot("Plus d'options", 3)))
        assertEquals("un texte que l'appli ne dit pas « à toucher »", 1, found(tap("Continuer"), spot("Bienvenue", 0, click = false), spot("Continuer", 1, click = false)))
        // Rien plutôt qu'un bouton qui ressemble
        assertNull(found(tap("iPhone 15"), spot("iPhone 16", 0))); assertNull(found(tap("Lyon, Rhône"), spot("Lyon, Texas", 0))); assertNull(found(tap("Envoyer"), spot("Envoyer de l'argent", 0)))
        assertNull("une autre appli", found(tap("Envoyer"), spot("Envoyer", 0, pkg = SETTINGS))); assertNull(found(tap("Activer", "a:id/x"), spot("Désactiver", 0, "a:id/x")))
    }

    @Test
    fun aTextGoesOnlyInItsField() {
        fun type(field: String, view: String = "") = TaskStep(Kind.TYPE, field, "x", WHATSAPP, view)
        assertEquals(1, found(type("Message"), spot("Message", 0), spot("Message", 1, edit = true)))
        assertNull(found(type("Adresse de livraison"), spot("Rechercher", 0, edit = true)))
        assertEquals("sans nom, le seul champ", 1, found(type(""), spot("Envoyer", 0), spot("Message", 1, edit = true)))
        assertNull("sans nom, et deux champs", found(type(""), spot("À", 0, edit = true), spot("Objet", 1, edit = true)))
    }
}
