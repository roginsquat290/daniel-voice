package com.pasapasdev.guidage

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Sur un vrai téléphone (Firebase Test Lab, docs/DEVELOPPEMENT.md) : active le contrôle de l'écran, demande un pas à pas et touche, comme un
 * doigt, chaque endroit entouré. Ne se lance pas avec les autres tests : il faut un appareil. Aucun compte ni donnée personnelle.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class RealPhoneTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context = instrumentation.targetContext
    /** Sans ce drapeau, Android coupe tous les services d'accessibilité pendant un test. */
    private val ui: UiAutomation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)

    private fun log(text: String) { Log.i("GUIDAGE", text) }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(command)).bufferedReader().use { it.readText().trim() }

    private fun until(ms: Long, ok: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) { if (ok()) return true; SystemClock.sleep(100) }
        return ok()
    }

    @Before
    fun turnOn() {
        Prefs(ctx).apply { welcomed = true; accessConsent = true; setSeen(Tour.GUIDE.key, true); setSeen(Tour.HOME.key, true) }
        ui.serviceInfo = ui.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        shell("input keyevent KEYCODE_WAKEUP"); shell("wm dismiss-keyguard")
        if (ControlService.instance == null) {
            val said = shell("settings put secure enabled_accessibility_services ${ctx.packageName}/${ControlService::class.java.name}") +
                shell("settings put secure accessibility_enabled 1")
            log("activation : ${said.ifEmpty { "ok" }}")
        }
        val on = until(20_000) { ControlService.instance != null }
        assertTrue(
            "Le contrôle de l'écran ne démarre pas sur ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.SDK_INT}). Réglage lu : " +
                Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), on
        )
    }

    @After
    fun tidy() { Hand.stop(); ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME); SystemClock.sleep(1500) }

    @Test
    fun a_le_controle_de_l_ecran_demarre_et_lit_les_parametres() {
        ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        var names = emptyList<String>()
        until(15_000) {
            names = spots().map { it.label }.filter { it.isNotBlank() }
            names.size >= 6
        }
        log("lu dans les Paramètres : ${names.take(20)}")
        assertTrue("Presque rien n'est lu dans les Paramètres : $names", names.size >= 6)
    }

    @Test
    fun b_guide_pour_mettre_une_alarme() = follow("mettre une alarme", "com.google.android.deskclock")

    @Test
    fun c_guide_pour_la_navigation_privee() {
        welcomeScreens("com.android.chrome")
        follow("ouvrir un onglet de navigation privée dans Chrome", "com.android.chrome")
    }

    /** Le contact inventé reste sur le téléphone de Google, effacé après chaque essai. */
    @Test
    fun d_guide_pour_ajouter_un_contact() {
        welcomeScreens("com.google.android.contacts")
        follow("ajouter un contact", "com.google.android.contacts", write = listOf("Essai", "0100000000"))
    }

    /** S'arrête devant « Envoyer », sans y toucher : aucun message ne part. */
    @Test
    fun e_guide_pour_ecrire_un_sms() {
        welcomeScreens("com.google.android.apps.messaging")
        follow("envoyer un SMS", "com.google.android.apps.messaging", write = listOf("0100000000", "Bonjour"), stopAt = "Envoyer") { it.label.filter(Char::isDigit).endsWith("100000000") }
    }

    /** S'arrête devant « Démarrer » : le téléphone ne dit pas forcément où il est. */
    @Test
    fun f_guide_pour_faire_un_itineraire() {
        welcomeScreens("com.google.android.apps.maps")
        follow("faire un itinéraire", "com.google.android.apps.maps", write = listOf("Tour Eiffel"), stopAt = "Démarrer") { it.label.contains("Tour Eiffel", true) }
    }

    @Test
    fun g_guide_pour_modifier_un_contact() = follow("modifier un contact", "com.google.android.contacts") { it.label.contains("Essai") }

    @Test
    fun h_guide_pour_supprimer_un_contact() = follow("supprimer un contact", "com.google.android.contacts") { it.label.contains("Essai") }

    @Test
    fun i_guide_pour_effacer_l_historique() {
        welcomeScreens("com.android.chrome")
        follow("effacer l'historique dans Chrome", "com.android.chrome")
    }

    @Test
    fun j_guide_pour_chercher_une_video() {
        welcomeScreens("com.google.android.youtube")
        follow("chercher une vidéo sur YouTube", "com.google.android.youtube", write = listOf("jardin"))
    }

    @Test
    fun k_guide_pour_partager_une_photo() {
        addPicture()
        welcomeScreens("com.google.android.apps.photos")
        follow("partager une photo dans Google Photos", "com.google.android.apps.photos") { it.clickable && it.label.startsWith("Photo") && it.label.any(Char::isDigit) }
    }

    @Test
    fun l_guide_pour_supprimer_une_photo() {
        addPicture()
        welcomeScreens("com.google.android.apps.photos")
        follow("supprimer une photo dans Google Photos", "com.google.android.apps.photos") { it.clickable && it.label.startsWith("Photo") && it.label.any(Char::isDigit) }
    }

    /** Sans compte, le Play Store ne va pas plus loin que sa page de connexion : on regarde seulement ce que Guidâge y entoure ou y dit. */
    @Test
    fun m_guide_pour_installer_une_application() = follow("installer une application", STORE, write = listOf("meteo"), stopAt = "Installer") { it.clickable && it.label.contains("météo", true) }

    /** La personne part ailleurs au milieu du guidage : la carte la ramène, et le guidage va au bout. */
    @Test
    fun n_la_personne_se_perd_et_revient() = follow("mettre une alarme", "com.google.android.deskclock", stray = true)

    /** « Arrêter » arrête tout de suite, et la carte disparaît. */
    @Test
    fun o_le_bouton_arreter() {
        val pkg = "com.google.android.deskclock"
        assumeTrue("$pkg n'est pas sur ce téléphone", ctx.packageManager.getLaunchIntentForPackage(pkg) != null)
        val worker = Executors.newSingleThreadExecutor()
        val answer = worker.submit<String> { Hand.guide(ctx, "mettre une alarme") }
        try {
            assertTrue("La carte n'apparaît pas", until(20_000) { onCard("Arrêter") != null })
            SystemClock.sleep(1500)
            val b = onCard("Arrêter")!!
            touch(b.exactCenterX(), b.exactCenterY())
            val end = try { answer.get(5, TimeUnit.SECONDS) } catch (e: Exception) { "rien en 5 secondes : $e" }
            assertTrue("« Arrêter » n'arrête pas : $end", end == GuideText.STOPPED)
            assertTrue("La carte reste à l'écran", until(3000) { onCard("Arrêter") == null })
        } finally { Hand.stop(); worker.shutdownNow() }
    }

    /** Chaque page de réglages promise par l'application existe sur ce téléphone, au lieu de la page générale. */
    @Test
    fun p_les_pages_de_reglages() {
        val missing = ArrayList<String>()
        for (e in SettingsGuide.ENTRIES) {
            if (e.actions.none { Intent(it).resolveActivity(ctx.packageManager) != null }) { missing.add(e.label); continue }
            val opened = Hand.open(ctx, e)
            SystemClock.sleep(1200)
            val here = ui.rootInActiveWindow?.packageName?.toString()
            log("réglage ${e.label} : $here")
            if (!opened || here == null || here == ctx.packageName) missing.add("${e.label} (écran : $here)")
        }
        assertTrue("Pages introuvables sur ${Build.MANUFACTURER} ${Build.MODEL} : $missing", missing.isEmpty())
    }

    @Test
    fun y_chaque_ecran_s_ouvre() = screens(big = false)

    @Test
    fun z_chaque_ecran_s_ouvre_en_grandes_lettres() = screens(big = true)

    private fun screens(big: Boolean) {
        val prefs = Prefs(ctx)
        val before = prefs.bigLetters
        prefs.bigLetters = big
        val empty = ArrayList<String>()
        try {
            @Suppress("DEPRECATION")
            val all = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_ACTIVITIES).activities.orEmpty().map { it.name }.filter { it.startsWith(ctx.packageName + ".") }
            assertTrue("aucun écran trouvé", all.size >= 5)
            for (name in all) {
                ctx.startActivity(Intent().setClassName(ctx, name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                SystemClock.sleep(2500)
                val root = ui.rootInActiveWindow
                val words = if (root?.packageName == ctx.packageName) texts(root) else null
                log("écran ${name.substringAfterLast('.')} : ${words?.take(6) ?: "refermé tout seul"}")
                if (words != null && words.size < 2) empty.add(name.substringAfterLast('.'))
                ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)
                SystemClock.sleep(600)
            }
        } finally { prefs.bigLetters = before }
        assertTrue("Écrans vides : $empty", empty.isEmpty())
    }

    private fun texts(n: AccessibilityNodeInfo): List<String> =
        listOfNotNull(n.text?.toString()?.takeIf { it.isNotBlank() }) + (0 until n.childCount).flatMap { i -> n.getChild(i)?.let { texts(it) }.orEmpty() }

    /** La place d'un bouton de la carte, ou null. */
    private fun onCard(name: String): Rect? = ui.windows.filter { it.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }
        .firstNotNullOfOrNull { w -> w.root?.findAccessibilityNodeInfosByText(name)?.firstOrNull { it.isClickable && it.isVisibleToUser } }?.let { n -> Rect().also { n.getBoundsInScreen(it) } }

    /** Une image unie, faite ici : la galerie d'un téléphone neuf est vide. */
    private fun addPicture() {
        assumeTrue("Android trop ancien", Build.VERSION.SDK_INT >= 29)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "essai-${System.currentTimeMillis()}.jpg"); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/Camera")
        }
        val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: throw AssertionError("image refusée")
        ctx.contentResolver.openOutputStream(uri)!!.use { Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(60, 140, 90)) }.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }

    /** Un téléphone neuf montre d'abord les écrans de bienvenue de l'appli. */
    private fun welcomeScreens(pkg: String) {
        val open = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return
        shell("am force-stop $pkg")
        ctx.startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        SystemClock.sleep(4000)
        repeat(8) {
            if (permission()) return@repeat
            val node = WELCOME.firstNotNullOfOrNull { name ->
                ui.rootInActiveWindow?.findAccessibilityNodeInfosByText(name)?.firstOrNull { it.isVisibleToUser && it.text?.toString().equals(name, true) }
            } ?: run { log("après l'accueil de $pkg : ${seenNow()}"); return }
            var n: AccessibilityNodeInfo? = node
            while (n != null && !n.isClickable) n = n.parent
            log("écran de bienvenue : ${node.text}")
            n?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            SystemClock.sleep(2000)
        }
    }

    /**
     * Suit le guidage jusqu'au bout, en ne touchant que ce qui est entouré. [write] : ce que la personne écrit, dans l'ordre des consignes
     * « écris ». [choose] : ce qu'elle choisit quand rien n'est entouré. [stopAt] : la consigne qui suffit, sans y toucher.
     * [stray] : au premier endroit entouré, la personne retourne à l'accueil, puis touche le bouton de la carte qui la ramène.
     */
    private fun follow(goal: String, pkg: String, write: List<String> = emptyList(), stopAt: String = "", stray: Boolean = false, choose: (Spot) -> Boolean = { false }) {
        assumeTrue("$pkg n'est pas sur ce téléphone", ctx.packageManager.getLaunchIntentForPackage(pkg) != null)
        val steps = Hand.known(ctx, goal)
        assertTrue("« $goal » n'est pas connu sans IA", steps != null)
        val expected = steps!!.last().say
        ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)
        // L'appli repart de son premier écran, et non de celui où l'essai d'avant l'a laissée
        shell("am force-stop $pkg")
        SystemClock.sleep(1500)

        val worker = Executors.newSingleThreadExecutor()
        val told = ArrayList<String>()
        val late = SystemClock.uptimeMillis() + 90_000
        val answer = worker.submit<String> { Hand.guide(ctx, goal) { SystemClock.uptimeMillis() > late } }
        var done: GuideCard? = null
        var seen: GuideCard? = null
        var since = 0L
        var drawn = false
        var reached = false
        var strayed = !stray
        val words = ArrayDeque(write)
        val picked = HashSet<String>()
        while (!answer.isDone && SystemClock.uptimeMillis() < late) {
            SystemClock.sleep(150)
            val card = cardNow() ?: continue
            if (card != seen) { seen = card; since = SystemClock.uptimeMillis(); log("carte : ${card.said} ${card.zone ?: "(pas d'endroit)"}") }
            // L'endroit est resté le même le temps de le lire ; un endroit déjà touché ne l'est pas une deuxième fois
            if (card.text == done?.text && (card.zone == null || card.zone == done?.zone) || SystemClock.uptimeMillis() - since < 2000) continue
            if (permission()) continue
            if (!strayed && card.zone != null) {
                strayed = true
                ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)
                val back = until(20_000) { cardNow()?.button?.isNotEmpty() == true }
                told.add("partie à l'accueil -> ${cardNow()?.said}")
                if (back) { SystemClock.sleep(1500); cardNow()?.button?.let { onCard(it) }?.let { touch(it.exactCenterX(), it.exactCenterY()) } }
                continue
            }
            val types = card.said.contains("écris", true)
            if (card.zone == null && card.text in picked) continue
            val zone = card.zone ?: when {
                types && words.isNotEmpty() -> null
                else -> spots().firstOrNull { it.label.isNotBlank() && !it.editable && choose(it) }?.zone ?: continue
            }
            drawn = drawn || card.zone != null && ui.windows.any { it.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }
            if (stopAt.isNotEmpty() && card.zone != null && card.said.contains(stopAt)) { told.add("${card.said} -> ${nameAt(card.zone!!)} (pas touché)"); reached = true; break }
            if (zone == null) { told.add("${card.said} -> écrit"); type(words.removeFirst()); done = card; continue }
            told.add("${card.said} -> ${nameAt(zone)}")
            if (card.zone == null) picked.add(card.text)
            touch(zone.cx.toFloat(), zone.cy.toFloat(), if (card.long || card.said.contains("Garde le doigt")) 1200 else 80)
            // Un seul texte par consigne, même si l'anneau se déplace avec le clavier
            if (types && card.text != done?.text && words.isNotEmpty()) { SystemClock.sleep(1500); type(words.removeFirst()) }
            done = card
        }
        // Ce qui était à l'écran au moment de s'arrêter : le nom du bouton manqué s'y lit
        val left = seenNow()
        if (!answer.isDone) Hand.stop()
        if (pkg == STORE && SIGN_IN.any { it in left }) { worker.shutdownNow(); assumeTrue("Le Play Store demande un compte : $left", false) }
        val end = try { answer.get(10, TimeUnit.SECONDS) } catch (e: Exception) { "sans fin : $e" } finally { worker.shutdownNow() }
        log("« $goal » : $told ; fin : $end")
        assertTrue("Rien n'a été entouré pour « $goal ». Dernière carte : ${seen?.said} ; fin : $end ; à l'écran : $left", told.isNotEmpty())
        assertTrue("La carte n'est pas affichée par-dessus l'appli", drawn)
        assertTrue("« $goal » ne va pas au bout. Gestes : $told ; fin : $end ; attendu : $expected ; dernière carte : ${seen?.said} ; à l'écran : $left", reached || end == expected)
    }

    /** Ce que le guidage affiche en ce moment. */
    private fun cardNow(): GuideCard? = try {
        val runner = read(Hand, "runner")
        runner?.let { read(read(it, "device")!!, "overlay") }?.let { read(it, "shown") } as? GuideCard
    } catch (e: NoSuchFieldException) {
        throw AssertionError("Le guidage a changé de forme : mettre à jour cardNow()", e)
    }

    private fun read(from: Any, field: String): Any? = from.javaClass.getDeclaredField(field).apply { isAccessible = true }.get(from)

    /** Ce qui se trouve vraiment sous l'endroit entouré, pour repérer un anneau mal placé. */
    private fun nameAt(z: Zone): String = spots().filter { it.label.isNotBlank() && z.cx in it.zone.left..it.zone.right && z.cy in it.zone.top..it.zone.bottom }
        .minByOrNull { it.zone.width.toLong() * it.zone.height }?.label ?: "sans nom"

    /** L'écran du moment, pour comprendre un échec sans voir le téléphone. */
    private fun seenNow(): String = "${ui.rootInActiveWindow?.packageName} ${spots().map { it.label.take(60) }.filter { it.isNotBlank() }.distinct().take(40)}"

    /** Ce que Guidâge lit à l'écran, sans ses propres fenêtres ni le clavier. */
    private fun spots(): List<Spot> = ControlService.instance?.let { GuidePhone(it, AppLauncher(ctx), speak = {}, onButton = {}, onLost = {}).screen().spots }.orEmpty()

    private fun type(text: String) { log("écrit : $text"); shell("input text ${text.replace(" ", "%s")}") }

    /** L'appli demande une autorisation : la personne dit oui. */
    private fun permission(): Boolean {
        val root = ui.rootInActiveWindow?.takeIf { it.packageName?.contains("permissioncontroller") == true } ?: return false
        val yes = ALLOW.firstNotNullOfOrNull { name -> root.findAccessibilityNodeInfosByText(name)?.firstOrNull { it.isClickable && it.text?.toString().equals(name, true) } } ?: return false
        log("autorisation : ${yes.text}")
        yes.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        SystemClock.sleep(1000)
        return true
    }

    private fun touch(x: Float, y: Float, hold: Long = 80) {
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, at: Long) = MotionEvent.obtain(down, at, action, x, y, 0).let { it.source = InputDevice.SOURCE_TOUCHSCREEN; ui.injectInputEvent(it, true); it.recycle() }
        send(MotionEvent.ACTION_DOWN, down)
        SystemClock.sleep(hold)
        send(MotionEvent.ACTION_UP, SystemClock.uptimeMillis())
    }

    private companion object {
        const val STORE = "com.android.vending"
        val SIGN_IN = listOf("Se connecter", "Connexion", "Sign in")
        val ALLOW = listOf("Lorsque vous utilisez l'application", "Lorsque l'appli est utilisée", "Uniquement cette fois-ci", "Autoriser", "While using the app", "Only this time", "Allow")
        val WELCOME = listOf(
            "Utiliser sans compte", "Use without an account", "Rester déconnecté", "Stay signed out", "Accepter et continuer", "Accept & continue",
            "Ignorer", "Skip", "Plus tard", "Non, merci", "No thanks", "Non merci", "J'ai compris", "OK", "Got it", "Plus", "More"
        )
    }
}
