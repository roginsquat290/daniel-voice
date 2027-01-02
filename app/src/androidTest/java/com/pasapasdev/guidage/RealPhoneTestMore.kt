package com.pasapasdev.guidage

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.time.LocalTime
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * La vraie vie : internet, les réflexes, les tours de main, les voix, et un pas à pas sur un téléphone réglé autrement ou dérangé en route.
 * Le plus utile d'abord : si le temps manque, ce sont les derniers essais qui sautent.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class RealPhoneTestMore : RealPhone() {

    private val chrome = "com.android.chrome"
    private val private = "ouvrir un onglet de navigation privée dans Chrome"
    /** Tout ce que Guidâge a dit depuis le début de l'essai. */
    private val heard: MutableList<String> = Collections.synchronizedList(ArrayList())

    @Before fun listen() { Say.heard = { heard.add(it) } }

    /** Le téléphone est rendu comme il était, même après un échec : les essais suivants en dépendent. */
    @After
    fun asBefore() {
        Say.heard = null
        Gestures.stop(); Automations.clear(ctx); AutomationEngine.instance?.reload()
        Lang.choose(ctx, null)
        Prefs(ctx).bigLetters = false
        for (c in listOf("dumpsys battery reset", "settings put system font_scale 1.0", "cmd uimode night no", "settings put system user_rotation 0", "cmd statusbar collapse")) shell(c)
    }

    private fun home() { ui.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME); SystemClock.sleep(1500); tips() }
    private fun front() = ui.rootInActiveWindow?.packageName?.toString().orEmpty()
    private fun settings() { ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)); SystemClock.sleep(3000) }
    private fun press(name: String): Boolean = onCard(name)?.let { touch(it.exactCenterX(), it.exactCenterY()); true } ?: false
    /** Ce qui est écrit dans les fenêtres de Guidâge posées par-dessus les applis. */
    private fun overlay(): List<String> = ui.windows.filter { it.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }.mapNotNull { it.root }.flatMap { texts(it) }

    // ------------------------------------------------------------------ internet

    /** Suit une recherche jusqu'au bout. Renvoie tout ce que la carte a dit. */
    private fun search(goal: String, enough: () -> Boolean): List<String> {
        welcomeScreens(chrome)
        home()
        val worker = Executors.newSingleThreadExecutor()
        val late = SystemClock.uptimeMillis() + 100_000
        val answer = worker.submit<String> { Hand.guide(ctx, goal) { SystemClock.uptimeMillis() > late } }
        val told = ArrayList<String>()
        var phone: Any? = null
        var seen: GuideCard? = null
        var done: GuideCard? = null
        var since = 0L
        var ok = false
        while (!answer.isDone && SystemClock.uptimeMillis() < late) {
            SystemClock.sleep(150)
            if (enough()) { ok = true; break }
            // La page des cookies de Google : la personne choisit
            if (cookies()) continue
            // Une question, avant que le navigateur s'ouvre : la personne choisit la première réponse
            if (done == null) ui.windows.filter { it.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }.firstNotNullOfOrNull { w -> w.root?.let { r -> YES.firstNotNullOfOrNull { n -> r.findAccessibilityNodeInfosByText(n)?.firstOrNull { it.isClickable } } } }
                ?.let { SystemClock.sleep(1000); told.add("choisi : ${it.text}"); it.performAction(AccessibilityNodeInfo.ACTION_CLICK); SystemClock.sleep(1500) }
            phone = device() ?: phone
            val card = phone?.let { shownBy(it) } ?: continue
            if (card != seen) { seen = card; since = SystemClock.uptimeMillis(); if (told.lastOrNull() != card.said) told.add(card.said) }
            val zone = card.zone ?: continue
            if (SystemClock.uptimeMillis() - since < 2000 || card.text == done?.text && zone == done?.zone) continue
            touch(zone.cx.toFloat(), zone.cy.toFloat()); done = card
        }
        ok = ok || until(5000, enough)
        val left = seenNow()
        if (!answer.isDone) Hand.stop()
        val end = try { answer.get(10, TimeUnit.SECONDS) } catch (e: Exception) { "sans fin : $e" } finally { worker.shutdownNow() }
        assertTrue("« $goal » n'arrive pas au bout. Dit : $told ; fin : $end ; à l'écran : $left", ok)
        return told
    }

    private fun cookies(): Boolean {
        if (front() != chrome) return false
        val b = COOKIES.firstNotNullOfOrNull { n -> ui.rootInActiveWindow?.findAccessibilityNodeInfosByText(n)?.firstOrNull { it.isClickable && it.isVisibleToUser && it.text?.toString().equals(n, true) } } ?: return false
        b.performAction(AccessibilityNodeInfo.ACTION_CLICK); SystemClock.sleep(2000)
        return true
    }

    private fun address() = ui.rootInActiveWindow?.findAccessibilityNodeInfosByViewId("$chrome:id/url_bar")?.firstOrNull()?.text?.toString().orEmpty()

    @Test
    fun a_internet_jusqu_au_site_officiel_des_impots() { search("aller sur le site des impôts") { front() == chrome && "impots.gouv.fr" in address() && "google" !in address() } }

    @Test
    fun b_internet_jusqu_aux_resultats() { search("chercher une recette de crêpes sur internet") { overlay().any { it.contains("Voici les résultats") } } }

    // ------------------------------------------------------------------ l'accueil de Guidâge, comme une personne

    @Test
    fun c_la_demande_ecrite_sur_l_accueil() {
        welcomeScreens(chrome)
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        SystemClock.sleep(3000)
        val field = find(ui.rootInActiveWindow) { it.isEditable } ?: throw AssertionError("pas de champ : ${seenNow()}")
        field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, android.os.Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, private) })
        SystemClock.sleep(800)
        val go = ui.rootInActiveWindow?.findAccessibilityNodeInfosByText("Me montrer comment faire")?.firstOrNull { it.isClickable } ?: throw AssertionError("pas de bouton : ${seenNow()}")
        go.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val ok = until(25_000) { cardNow()?.zone != null }
        assertTrue("Rien n'est entouré. Carte : ${cardNow()?.said} ; dit : $heard ; à l'écran : ${seenNow()}", ok && front() == chrome)
    }

    // ------------------------------------------------------------------ les réflexes

    private fun reflex(phrase: String) {
        val r = Automations.read(phrase) ?: throw AssertionError("réflexe pas compris : $phrase")
        Automations.add(ctx, r)
        instrumentation.runOnMainSync { AutomationEngine.instance!!.reload() }
        SystemClock.sleep(1500)
    }

    /** L'heure arrive, la grande carte s'affiche par-dessus le reste, et « C'est fait » la range. */
    @Test
    fun d_un_rappel_sonne_a_l_heure() {
        home()
        val at = LocalTime.now().plusSeconds(75)
        reflex("Tous les jours à ${at.hour} h ${"%02d".format(at.minute)}, rappelle-moi de sortir les poubelles")
        assertTrue("Le rappel n'apparaît pas. Réflexes : ${Automations.all(ctx).map { Automations.describe(it) }} ; par-dessus : ${overlay()} ; dit : $heard", until(100_000) { overlay().any { it.contains("poubelles", true) } })
        SystemClock.sleep(1000)
        assertTrue("pas de bouton « C'est fait » : ${overlay()}", press("C'est fait"))
        assertTrue("La carte reste : ${overlay()}", until(4000) { overlay().none { it.contains("poubelles", true) } })
    }

    @Test
    fun e_les_reflexes_de_la_batterie_et_du_chargeur() {
        shell("dumpsys battery set level 50"); SystemClock.sleep(2000)
        reflex("quand la batterie passe sous 15 %, préviens-moi")
        shell("dumpsys battery set level 12")
        assertTrue("batterie faible : rien n'est dit. Dit : $heard", until(10_000) { heard.any { it.contains("batterie", true) } })
        Automations.clear(ctx)
        shell("dumpsys battery set ac 1"); SystemClock.sleep(1500)
        reflex("quand je débranche le téléphone, dis-moi l'heure")
        heard.clear()
        shell("dumpsys battery unplug")
        assertTrue("chargeur débranché : rien n'est dit", until(10_000) { heard.isNotEmpty() })
    }

    @Test
    fun f_le_reflexe_d_une_appli_ouverte() {
        home()
        reflex("quand j'ouvre Chrome, dis-moi d'appeler Marie")
        ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage(chrome)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        assertTrue("rien n'est dit. Dit : $heard ; par-dessus : ${overlay()}", until(12_000) { (heard + overlay()).any { it.contains("Marie") } })
    }

    // ------------------------------------------------------------------ les tours de main

    /** La personne ouvre les Paramètres et touche une ligne ; Guidâge retient, puis refait. */
    @Test
    fun g_un_tour_de_main_montre_puis_refait() {
        shell("am force-stop com.android.settings")
        var started = false
        instrumentation.runOnMainSync { started = Gestures.watch(ctx) }
        assertTrue("Guidâge ne regarde pas", started)
        SystemClock.sleep(3000)
        settings()
        // Guidâge peut rouvrir l'appli à sa première page
        SystemClock.sleep(3000)
        val row = spots().firstOrNull { s -> s.clickable && s.label.isNotBlank() && s.zone.cy in 300..1800 && ROWS.any { s.label.startsWith(it) } } ?: throw AssertionError("aucune ligne connue : ${seenNow()}")
        touch(row.zone.cx.toFloat(), row.zone.cy.toFloat())
        SystemClock.sleep(3500)
        val there = spots().map { it.label }.filter { it.isNotBlank() }.toSet()
        Gestures.seen = null
        ui.windows.filter { it.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }.firstNotNullOfOrNull { w -> w.root?.let { r -> find(r) { it.isClickable } } }?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            ?: throw AssertionError("pas de pastille : ${overlay()}")
        assertTrue("rien n'est retenu. Dit : $heard", until(8000) { Gestures.seen != null })
        val steps = Gestures.seen!!.steps
        assertTrue("le toucher sur « ${row.label} » n'est pas retenu : ${steps.map { it.told() }}", steps.any { it.kind == TaskStep.Kind.TAP })
        SystemClock.sleep(1500)
        home()
        shell("am force-stop com.android.settings")
        heard.clear()
        Gestures.replay(ctx, Knacks.Knack("essai", steps))
        fun same() = spots().map { it.label }.toSet().let { now -> there.count { it in now } * 2 >= there.size }
        assertTrue("« ${row.label} » n'est pas refait. Gestes : ${steps.map { it.told() }} ; dit : $heard ; à l'écran : ${seenNow()}", until(40_000) { same() && !Gestures.busy })
    }

    // ------------------------------------------------------------------ les voix

    /** Télécharge le paquet comme depuis les paramètres, puis calcule une phrase sur le vrai processeur. En dernier : un arrêt brutal emporterait les essais suivants. */
    @Test
    fun zz_la_voix_naturelle_se_telecharge_et_parle() {
        assumeTrue("ce téléphone n'est pas proposé pour les voix naturelles", VoicePack.fits(ctx))
        try {
            VoicePack.download(ctx, true)
            var p = VoicePack.progress(ctx)
            until(200_000) { SystemClock.sleep(900); p = VoicePack.progress(ctx); p.state in listOf(VoicePack.State.READY, VoicePack.State.FAILED, VoicePack.State.NO_ROOM) }
            assertTrue("téléchargement : ${p.state}, ${p.percent} %", p.state == VoicePack.State.READY)
            val engine = OnnxVoice(VoicePack.dir(ctx))
            try {
                engine.say("Bonjour.", Reader.CLAIRE, "fr", 1f) { true }
                val from = SystemClock.elapsedRealtime()
                val pcm = engine.say("Touche les trois points, en haut à droite.", Reader.CLAIRE, "fr", 1f) { true }
                val took = SystemClock.elapsedRealtime() - from
                val lasts = (pcm?.size ?: 0) * 1000L / NaturalVoice.RATE
                log("voix : calculée en $took ms, dure $lasts ms")
                assertTrue("phrase trop courte : $lasts ms", lasts in 1000..15_000)
                assertTrue("phrase muette", pcm!!.any { it > 1000 })
                // L'application le mesure aussi, et garde alors la voix du téléphone : ce n'est pas une panne, mais le chiffre est à connaître
                assumeTrue("trop lente sur ce téléphone, qui gardera sa propre voix : $took ms pour $lasts ms", took < lasts)
            } finally { engine.close() }
        } finally { VoicePack.delete(ctx) }
    }

    @Test
    fun i_la_voix_du_telephone_parle_francais() {
        var best: String? = null
        var all = 0
        Say.voices(ctx) { v -> all = v.size; best = Speaker.chooseVoice(v, "", "fr", true)?.name }
        assertTrue("aucune voix française, sur $all", until(20_000) { best != null })
    }

    // ------------------------------------------------------------------ le même pas à pas, sur un téléphone réglé autrement

    private fun incognito(goal: String = private, stray: Boolean = false, meanwhile: (() -> Unit)? = null) { welcomeScreens(chrome); follow(goal, chrome, stray = stray, meanwhile = meanwhile) }

    @Test fun j_avec_les_grandes_lettres_d_android() { shell("settings put system font_scale 1.3"); SystemClock.sleep(2000); incognito() }
    @Test fun k_avec_les_grandes_lettres_de_guidage() { Prefs(ctx).bigLetters = true; incognito() }
    @Test fun l_avec_le_theme_sombre() { shell("cmd uimode night yes"); SystemClock.sleep(2000); incognito() }
    @Test fun m_avec_le_telephone_couche() { shell("settings put system accelerometer_rotation 0"); shell("settings put system user_rotation 1"); SystemClock.sleep(2000); incognito() }
    /** Guidâge en anglais sur un téléphone en français : la consigne change, pas le bouton à trouver. */
    @Test fun n_avec_guidage_en_anglais() { Lang.choose(ctx, Lang.ENGLISH); incognito("open an incognito tab in Chrome") }

    // ------------------------------------------------------------------ ce qui arrive en route

    @Test fun o_la_personne_part_et_revient() = incognito(stray = true)
    @Test fun p_le_volet_des_notifications_s_ouvre() = incognito { shell("cmd statusbar expand-notifications"); SystemClock.sleep(3000); shell("cmd statusbar collapse"); SystemClock.sleep(1000) }
    @Test fun q_le_telephone_tourne() = incognito { shell("settings put system accelerometer_rotation 0"); shell("settings put system user_rotation 1"); SystemClock.sleep(3000); shell("settings put system user_rotation 0"); SystemClock.sleep(2000) }

    /** Écran éteint : Guidâge s'arrête sans un mot, et sa carte ne reste pas. */
    @Test
    fun r_l_ecran_s_eteint() {
        welcomeScreens(chrome); home()
        val worker = Executors.newSingleThreadExecutor()
        val answer = worker.submit<String> { Hand.guide(ctx, private) }
        try {
            assertTrue("rien n'est entouré. À l'écran : ${seenNow()}", until(20_000) { cardNow()?.zone != null })
            shell("input keyevent KEYCODE_SLEEP")
            assertTrue("l'écran ne s'éteint pas", until(5000) { !ctx.getSystemService(PowerManager::class.java).isInteractive })
            val end = try { answer.get(20, TimeUnit.SECONDS) } catch (e: Exception) { "rien en 20 secondes : $e" }
            assertTrue("écran éteint, mais : $end", end.isEmpty())
        } finally {
            Hand.stop(); worker.shutdownNow()
            shell("input keyevent KEYCODE_WAKEUP"); shell("wm dismiss-keyguard"); SystemClock.sleep(1500)
        }
        assertTrue("la carte reste : ${overlay()}", until(3000) { onCard("Arrêter") == null })
    }

    /** « C'est fait » passe à la suite, et la flèche remontre la consigne d'avant. */
    @Test
    fun s_les_boutons_de_la_carte() {
        welcomeScreens(chrome); home()
        val worker = Executors.newSingleThreadExecutor()
        worker.submit<String> { Hand.guide(ctx, private) }
        try {
            assertTrue("rien n'est entouré. À l'écran : ${seenNow()}", until(20_000) { cardNow()?.zone != null })
            val first = cardNow()!!.text
            SystemClock.sleep(1500)
            assertTrue("pas de bouton « C'est fait »", press("C'est fait"))
            assertTrue("la consigne ne change pas : ${cardNow()?.text}", until(6000) { cardNow()?.text.let { it != null && it != first } })
            SystemClock.sleep(1500)
            assertTrue("pas de flèche : ${overlay()}", press("Revoir la consigne d'avant"))
            // La carte a pu changer de place sous le doigt : la personne réessaie une fois
            val once = until(4000) { cardNow()?.text == first }
            val between = "${cardNow()?.said} ; ${overlay()}"
            if (!once) { log("flèche sans effet au premier toucher : $between"); press("Revoir la consigne d'avant") }
            assertTrue("la consigne d'avant ne revient pas. Après un toucher : $between ; après deux : ${cardNow()?.said} ; à l'écran : ${seenNow()}", once || until(4000) { cardNow()?.text == first })
        } finally { Hand.stop(); worker.shutdownNow() }
    }

    /** Une deuxième demande remplace la première : une seule carte, puis plus rien. */
    @Test
    fun t_deux_demandes_a_la_suite() {
        Hand.show(ctx, private); SystemClock.sleep(3000)
        Hand.show(ctx, "chercher une vidéo sur YouTube"); SystemClock.sleep(6000)
        val cards = ui.windows.count { w -> w.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY && w.root?.findAccessibilityNodeInfosByText("Arrêter")?.isNotEmpty() == true }
        Hand.stop()
        assertTrue("$cards cartes en même temps", cards <= 1)
        assertTrue("une carte reste : ${overlay()}", until(5000) { onCard("Arrêter") == null })
    }

    // ------------------------------------------------------------------ les photos et les captures

    @Test
    fun u_retrouver_ses_captures_d_ecran() {
        addPicture("Pictures/Screenshots"); addPicture("DCIM/Screenshots")
        val way = GuideLibrary.answer(ReadyAnswers.WHERE, InstalledApps.of(ctx).all())
        assumeTrue("ni Google Photos, ni galerie connue", way?.app != null)
        welcomeScreens(way!!.app!!.pkg)
        follow("où sont mes captures d'écran", way.app!!.pkg, given = way)
    }

    @Test
    fun v_creer_un_album() {
        addPicture(); welcomeScreens(PHOTOS)
        follow("créer un album dans Google Photos", PHOTOS, stopAt = "Ajouter à l'album") { it.clickable && it.label.startsWith("Photo") && it.label.any(Char::isDigit) }
    }

    /** Rien à supprimer : on s'arrête devant « Vider la corbeille ». */
    @Test fun w_vider_la_corbeille_de_photos() { welcomeScreens(PHOTOS); follow("vider la corbeille dans Google Photos", PHOTOS, stopAt = "Touche Vider la corbeille") }

    // ------------------------------------------------------------------ le reste de l'application

    /** Lire l'écran ne doit pas faire attendre, même sur une page longue. */
    @Test
    fun x_l_ecran_se_lit_vite() {
        settings()
        val times = (1..9).map { val t = SystemClock.elapsedRealtime(); spots(); SystemClock.elapsedRealtime() - t }.sorted()
        log("lecture de l'écran : $times ms")
        assertTrue("trop lent : $times ms", times[4] < 600)
    }

    @Test
    fun y_les_applis_la_mise_a_jour_et_une_appli_absente() {
        val apps = InstalledApps.of(ctx).all()
        assertTrue("trop peu d'applis lues : ${apps.map { it.label }}", apps.size >= 8)
        home()
        assertTrue("« paramètres » n'ouvre rien", AppLauncher(ctx).run { find("paramètres")?.let { launch(it) } } == true)
        assertTrue("les paramètres ne s'ouvrent pas : ${front()}", until(6000) { "settings" in front() })
        // Une erreur de réseau ou de lecture ferait échouer l'essai ; null : déjà à jour
        Updater.check(ctx)?.let { assertTrue("version étrange : ${it.version}", Updater.isNewer(it.version, Updater.currentVersion(ctx))) }
        if (ctx.packageManager.getLaunchIntentForPackage("com.whatsapp") == null) {
            val end = Executors.newSingleThreadExecutor().let { w -> try { w.submit<String> { Hand.guide(ctx, "envoyer une photo sur WhatsApp") }.get(20, TimeUnit.SECONDS) } catch (e: Exception) { "" } finally { Hand.stop(); w.shutdownNow() } }
            assertTrue("WhatsApp absent : rien n'est dit", end.isNotBlank())
        }
    }

    @Test
    fun z_chaque_ecran_en_anglais_sombre_et_couche() {
        Lang.choose(ctx, Lang.ENGLISH)
        shell("cmd uimode night yes"); shell("settings put system accelerometer_rotation 0"); shell("settings put system user_rotation 1")
        SystemClock.sleep(2000)
        screens(big = false)
    }

    private companion object {
        const val PHOTOS = "com.google.android.apps.photos"
        val YES = listOf("Aller sur", "Continuer quand même", "Oui")
        val COOKIES = listOf("Tout refuser", "Tout accepter", "Reject all", "Accept all")
        /** Les premières lignes des Paramètres, chez Google et chez Samsung. */
        val ROWS = listOf("Réseau et Internet", "Réseau et internet", "Connexions", "Appareils connectés", "Affichage", "Batterie", "Applications", "Applis", "Son", "Sons")
    }
}
