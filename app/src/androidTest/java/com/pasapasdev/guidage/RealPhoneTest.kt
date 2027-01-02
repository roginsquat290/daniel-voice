package com.pasapasdev.guidage

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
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

    /** Un téléphone neuf montre d'abord les écrans de bienvenue de l'appli. */
    private fun welcomeScreens(pkg: String) {
        val open = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return
        ctx.startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        SystemClock.sleep(4000)
        repeat(5) {
            val node = WELCOME.firstNotNullOfOrNull { name ->
                ui.rootInActiveWindow?.findAccessibilityNodeInfosByText(name)?.firstOrNull { it.isVisibleToUser && it.text?.toString().equals(name, true) }
            } ?: return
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
     */
    private fun follow(goal: String, pkg: String, write: List<String> = emptyList(), stopAt: String = "", choose: (Spot) -> Boolean = { false }) {
        assumeTrue("$pkg n'est pas sur ce téléphone", ctx.packageManager.getLaunchIntentForPackage(pkg) != null)
        val steps = Hand.known(ctx, goal)
        assertTrue("« $goal » n'est pas connu sans IA", steps != null)
        val expected = steps!!.last().say
        ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)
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
        val words = ArrayDeque(write)
        while (!answer.isDone && SystemClock.uptimeMillis() < late) {
            SystemClock.sleep(150)
            val card = cardNow() ?: continue
            if (card != seen) { seen = card; since = SystemClock.uptimeMillis(); log("carte : ${card.said} ${card.zone ?: "(pas d'endroit)"}") }
            // L'endroit est resté le même le temps de le lire ; un endroit déjà touché ne l'est pas une deuxième fois
            if (card.text == done?.text && (card.zone == null || card.zone == done?.zone) || SystemClock.uptimeMillis() - since < 2000) continue
            if (permission()) continue
            val types = card.said.contains("écris", true)
            val zone = card.zone ?: when {
                types && words.isNotEmpty() -> null
                else -> spots().firstOrNull { it.label.isNotBlank() && !it.editable && choose(it) }?.zone ?: continue
            }
            drawn = drawn || card.zone != null && ui.windows.any { it.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }
            if (stopAt.isNotEmpty() && card.zone != null && card.said.contains(stopAt)) { told.add("${card.said} -> ${nameAt(card.zone!!)} (pas touché)"); reached = true; break }
            if (zone == null) { told.add("${card.said} -> écrit"); type(words.removeFirst()); done = card; continue }
            told.add("${card.said} -> ${nameAt(zone)}")
            touch(zone.cx.toFloat(), zone.cy.toFloat())
            // Un seul texte par consigne, même si l'anneau se déplace avec le clavier
            if (types && card.text != done?.text && words.isNotEmpty()) { SystemClock.sleep(1500); type(words.removeFirst()) }
            done = card
        }
        // Ce qui était à l'écran au moment de s'arrêter : le nom du bouton manqué s'y lit
        val left = if (answer.isDone) "" else spots().map { it.label }.filter { it.isNotBlank() }.distinct().take(25).toString()
        if (!answer.isDone) Hand.stop()
        val end = try { answer.get(10, TimeUnit.SECONDS) } catch (e: Exception) { "sans fin : $e" } finally { worker.shutdownNow() }
        log("« $goal » : $told ; fin : $end")
        assertTrue("Rien n'a été entouré pour « $goal ». Dernière carte : ${seen?.said} ; fin : $end", told.isNotEmpty())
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

    private fun touch(x: Float, y: Float) {
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, at: Long) = MotionEvent.obtain(down, at, action, x, y, 0).let { it.source = InputDevice.SOURCE_TOUCHSCREEN; ui.injectInputEvent(it, true); it.recycle() }
        send(MotionEvent.ACTION_DOWN, down)
        SystemClock.sleep(80)
        send(MotionEvent.ACTION_UP, SystemClock.uptimeMillis())
    }

    private companion object {
        val ALLOW = listOf("Lorsque vous utilisez l'application", "Lorsque l'appli est utilisée", "Uniquement cette fois-ci", "Autoriser", "While using the app", "Only this time", "Allow")
        val WELCOME = listOf(
            "Utiliser sans compte", "Use without an account", "Rester déconnecté", "Stay signed out", "Accepter et continuer", "Accept & continue",
            "Ignorer", "Skip", "Plus tard", "Non, merci", "No thanks", "Non merci", "J'ai compris", "OK", "Got it", "Plus", "More"
        )
    }
}
