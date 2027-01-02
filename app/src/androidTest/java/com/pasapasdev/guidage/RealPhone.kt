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
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Sur un vrai téléphone (Firebase Test Lab, docs/DEVELOPPEMENT.md) : active le contrôle de l'écran, demande un pas à pas et touche, comme un
 * doigt, chaque endroit entouré. Ne se lance pas avec les autres tests : il faut un appareil. Aucun compte ni donnée personnelle.
 */
abstract class RealPhone {

    protected val instrumentation = InstrumentationRegistry.getInstrumentation()
    protected val ctx: Context = instrumentation.targetContext
    /** Sans ce drapeau, Android coupe tous les services d'accessibilité pendant un test. */
    protected val ui: UiAutomation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)

    protected fun log(text: String) { Log.i("GUIDAGE", text) }

    protected fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(command)).bufferedReader().use { it.readText().trim() }

    protected fun until(ms: Long, ok: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) { if (ok()) return true; SystemClock.sleep(100) }
        return ok()
    }

    /** Le téléphone est prêté 45 minutes. Passé ce délai, tout serait perdu : les derniers essais sont alors sautés, et les autres gardés. */
    @Before
    fun turnOn() {
        assumeTrue("Plus le temps : les 40 premières minutes sont passées", SystemClock.elapsedRealtime() - START < 40 * 60_000L)
        Prefs(ctx).apply { welcomed = true; accessConsent = true; setSeen(Tour.GUIDE.key, true); setSeen(Tour.HOME.key, true) }
        ui.serviceInfo = ui.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        shell("input keyevent KEYCODE_WAKEUP"); shell("wm dismiss-keyguard")
        if (ControlService.instance == null) {
            val said = shell("settings put secure enabled_accessibility_services ${ctx.packageName}/${ControlService::class.java.name}") +
                shell("settings put secure accessibility_enabled 1")
            log("activation : ${said.ifEmpty { "ok" }}")
        }
        // Samsung fait découvrir « Entourer pour rechercher » par-dessus tout le reste, et attend que l'on réponde
        shell("settings put secure search_all_entrypoints_enabled 0"); tips()
        shell("cmd location set-location-enabled true")
        val on = until(20_000) { ControlService.instance != null }
        assertTrue(
            "Le contrôle de l'écran ne démarre pas sur ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.SDK_INT}). Réglage lu : " +
                Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), on
        )
    }

    @After
    fun tidy() { Hand.stop(); ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME); SystemClock.sleep(1500) }

    /** Une astuce du téléphone couvre tout l'écran : la personne la ferme. Renvoie vrai s'il y en avait une. */
    protected fun tips(): Boolean {
        fun there() = ui.rootInActiveWindow?.takeIf { it.packageName == "com.android.systemui" }?.takeIf { r -> texts(r).any { t -> TIPS.any { t.contains(it, true) } } }
        val first = there() ?: return false
        log("astuce du téléphone : ${texts(first).take(6)}")
        ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); SystemClock.sleep(1000)
        there()?.let { r -> find(r) { it.isClickable }?.performAction(AccessibilityNodeInfo.ACTION_CLICK); SystemClock.sleep(1000) }
        there()?.let { val m = ctx.resources.displayMetrics; touch(m.widthPixels / 2f, m.heightPixels / 3f); SystemClock.sleep(1000) }
        there()?.let { r -> shell("input keyevent KEYCODE_HOME"); SystemClock.sleep(1000); log("l'astuce reste : ${texts(r)}") }
        return true
    }

    protected fun screens(big: Boolean) {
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

    protected fun texts(n: AccessibilityNodeInfo): List<String> =
        listOfNotNull(n.text?.toString()?.takeIf { it.isNotBlank() }) + (0 until n.childCount).flatMap { i -> n.getChild(i)?.let { texts(it) }.orEmpty() }

    /** La place d'un bouton de la carte, ou null. */
    protected fun onCard(name: String): Rect? = ui.windows.filter { it.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }
        .firstNotNullOfOrNull { w -> w.root?.findAccessibilityNodeInfosByText(name)?.firstOrNull { it.isClickable && it.isVisibleToUser } }?.let { n -> Rect().also { n.getBoundsInScreen(it) } }

    /** Une image unie, faite ici : la galerie d'un téléphone neuf est vide. */
    protected fun addPicture(folder: String = "DCIM/Camera") {
        assumeTrue("Android trop ancien", Build.VERSION.SDK_INT >= 29)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "essai-${System.currentTimeMillis()}.jpg"); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, folder)
        }
        val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: throw AssertionError("image refusée")
        ctx.contentResolver.openOutputStream(uri)!!.use { Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(60, 140, 90)) }.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }

    /** Un téléphone neuf montre d'abord les écrans de bienvenue de l'appli. */
    protected fun welcomeScreens(pkg: String) {
        val open = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return
        shell("am force-stop $pkg")
        ctx.startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        SystemClock.sleep(4000)
        tips()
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
     * [given] : le trajet d'une réponse prête. [meanwhile] : ce qui se passe au premier endroit entouré.
     * [stray] : au premier endroit entouré, la personne retourne à l'accueil, puis touche le bouton de la carte qui la ramène.
     */
    protected fun follow(goal: String, pkg: String, write: List<String> = emptyList(), stopAt: String = "", stray: Boolean = false, given: GuideLibrary.Found? = null, meanwhile: (() -> Unit)? = null, choose: (Spot) -> Boolean = { false }) {
        assumeTrue("$pkg n'est pas sur ce téléphone", ctx.packageManager.getLaunchIntentForPackage(pkg) != null)
        val steps = given?.steps ?: Hand.known(ctx, goal)
        assertTrue("« $goal » n'est pas connu sans IA", steps != null)
        val expected = steps!!.last().say
        ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)
        // L'appli repart de son premier écran, et non de celui où l'essai d'avant l'a laissée
        shell("am force-stop $pkg")
        SystemClock.sleep(1500)
        tips()

        val worker = Executors.newSingleThreadExecutor()
        val told = ArrayList<String>()
        val late = SystemClock.uptimeMillis() + 90_000
        val answer = worker.submit<String> { Hand.guide(ctx, goal, given) { SystemClock.uptimeMillis() > late } }
        var done: GuideCard? = null
        var seen: GuideCard? = null
        var since = 0L
        var drawn = false
        var reached = false
        var strayed = !stray
        var disturbed = meanwhile == null
        val words = ArrayDeque(write)
        // Un choix sans effet se refait, mais pas aussitôt : la page a pu ne pas répondre
        val picked = HashMap<String, Long>()
        var stuck = SystemClock.uptimeMillis()
        var gestures = 0
        while (!answer.isDone && SystemClock.uptimeMillis() < late) {
            SystemClock.sleep(150)
            if (told.size != gestures) { gestures = told.size; stuck = SystemClock.uptimeMillis() }
            // Rien ne se passe plus : inutile de prendre le temps des essais suivants
            if (SystemClock.uptimeMillis() - stuck > 45_000) break
            val card = cardNow() ?: continue
            drawn = drawn || ui.windows.any { it.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }
            if (gate()?.let { card.text == GuideText.gate(it) } == true && SystemClock.uptimeMillis() - since > 2000) break
            if (card != seen) { seen = card; since = SystemClock.uptimeMillis(); log("carte : ${card.said} ${card.zone ?: "(pas d'endroit)"}") }
            if (card.zone == null && card.said.contains("défiler vers le bas") || card.said.startsWith("Fais défiler jusqu") || card.text == GuideText.MORE) { swipeUp(); told.add("défile"); SystemClock.sleep(1200); continue }
            // L'endroit est resté le même le temps de le lire ; un endroit déjà touché ne l'est pas une deuxième fois
            if (card.text == done?.text && (card.zone == null || card.zone == done?.zone) || SystemClock.uptimeMillis() - since < 2000) continue
            if (permission()) continue
            if (!disturbed && card.zone != null) { disturbed = true; meanwhile!!(); told.add("(interruption)"); since = SystemClock.uptimeMillis(); continue }
            if (!strayed && card.zone != null) {
                strayed = true
                ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)
                val back = until(20_000) { cardNow()?.button?.isNotEmpty() == true }
                told.add("partie à l'accueil -> ${cardNow()?.said}")
                if (back) { SystemClock.sleep(1500); cardNow()?.button?.let { onCard(it) }?.let { touch(it.exactCenterX(), it.exactCenterY()) } }
                continue
            }
            val types = card.said.contains("écris", true)
            if (card.zone == null && SystemClock.uptimeMillis() - (picked[card.text] ?: 0L) < 8000) continue
            val zone = card.zone ?: when {
                // Le champ n'est pas encore prêt : ce qui serait écrit se perdrait
                types && words.isNotEmpty() -> if (spots().any { it.editable && it.focused }) null else continue
                else -> spots().firstOrNull { it.label.isNotBlank() && !it.editable && choose(it) }?.zone ?: continue
            }
            if (stopAt.isNotEmpty() && card.zone != null && card.said.contains(stopAt)) { told.add("${card.said} -> ${nameAt(card.zone!!)} (pas touché)"); reached = true; break }
            if (zone == null) { told.add("${card.said} -> écrit"); type(words.removeFirst()); done = card; continue }
            told.add("${card.said} -> ${nameAt(zone)}")
            if (card.zone == null) picked[card.text] = SystemClock.uptimeMillis()
            touch(zone.cx.toFloat(), zone.cy.toFloat(), if (card.long || card.said.contains("Garde le doigt")) 1200 else 80)
            // Un seul texte par consigne, même si l'anneau se déplace avec le clavier
            if (types && card.text != done?.text && words.isNotEmpty()) { SystemClock.sleep(1500); type(words.removeFirst()) }
            done = card
        }
        // Ce qui était à l'écran au moment de s'arrêter : le nom du bouton manqué s'y lit
        val left = seenNow()
        val gate = gate()
        if (!answer.isDone) Hand.stop()
        // Un téléphone prêté n'a pas de compte : Guidâge doit le dire, et l'essai s'arrête là
        if (gate != null) {
            worker.shutdownNow()
            assertTrue("L'appli demande « ${gate.name} », et Guidâge ne le dit pas : ${seen?.said} ; à l'écran : $left", seen?.text == GuideText.gate(gate))
            assumeTrue("Compte ou mise à jour demandés, et Guidâge le dit bien : ${seen?.said}", false)
        }
        val end = try { answer.get(10, TimeUnit.SECONDS) } catch (e: Exception) { "sans fin : $e" } finally { worker.shutdownNow() }
        log("« $goal » : $told ; fin : $end")
        assertTrue("Rien n'a été entouré pour « $goal ». Dernière carte : ${seen?.said} ; fin : $end ; à l'écran : $left", told.isNotEmpty())
        assertTrue("La carte n'est pas affichée par-dessus l'appli. Gestes : $told ; fin : $end ; à l'écran : $left", drawn)
        assertTrue("« $goal » ne va pas au bout. Gestes : $told ; fin : $end ; attendu : $expected ; dernière carte : ${seen?.said} ; à l'écran : $left", reached || end == expected)
    }

    /** Ce que le guidage affiche en ce moment. */
    protected fun cardNow(): GuideCard? = device()?.let { shownBy(it) }

    /** Le téléphone vu par le guidage en cours, ou null. */
    protected fun device(): Any? = read(Hand, "runner")?.let { read(it, "device") }

    protected fun shownBy(phone: Any): GuideCard? = try { read(phone, "overlay")?.let { read(it, "shown") } as? GuideCard } catch (e: NoSuchFieldException) {
        throw AssertionError("Le guidage a changé de forme : mettre à jour shownBy()", e)
    }

    /** Le premier élément de cette fenêtre qui convient. */
    protected fun find(n: AccessibilityNodeInfo?, ok: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? =
        if (n == null) null else if (ok(n)) n else (0 until n.childCount).firstNotNullOfOrNull { find(n.getChild(it), ok) }

    protected fun read(from: Any, field: String): Any? = from.javaClass.getDeclaredField(field).apply { isAccessible = true }.get(from)

    /** Ce qui se trouve vraiment sous l'endroit entouré, pour repérer un anneau mal placé. */
    protected fun nameAt(z: Zone): String = spots().filter { it.label.isNotBlank() && z.cx in it.zone.left..it.zone.right && z.cy in it.zone.top..it.zone.bottom }
        .minByOrNull { it.zone.width.toLong() * it.zone.height }?.label ?: "sans nom"

    /** L'écran du moment, pour comprendre un échec sans voir le téléphone. */
    protected fun seenNow(): String = "${ui.rootInActiveWindow?.packageName} ${spots().map { s -> s.label.take(60).ifBlank { if (s.editable) "(champ sans nom ${s.view.substringAfterLast('/')} ${s.zone}${if (s.focused) ", choisi" else ""})" else "" } }.filter { it.isNotBlank() }.distinct().take(40)} ; champs : ${fields(ui.rootInActiveWindow)}"

    /** Tous les champs, même ceux qu'Android dit cachés : pour comprendre un champ que Guidâge ne trouve pas. */
    private fun fields(n: AccessibilityNodeInfo?): List<String> {
        if (n == null) return emptyList()
        val me = if (!n.isEditable) emptyList() else Rect().let { b -> n.refresh(); n.getBoundsInScreen(b); listOf("${n.hintText}|${n.text}|${n.contentDescription}|${n.viewIdResourceName?.substringAfter('/')}|$b|${if (n.isVisibleToUser) "visible" else "caché"}") }
        return me + (0 until n.childCount).flatMap { fields(n.getChild(it)) }
    }

    /** Un contact inventé, pour les essais qui en ont besoin même si celui qui l'ajoute a échoué. */
    protected fun addContact() {
        val raw = "content://com.android.contacts/raw_contacts"
        if ("Essai" in shell("content query --uri $raw --projection display_name")) return
        shell("content insert --uri $raw --bind account_type:n: --bind account_name:n:")
        val id = Regex("_id=(\\d+)").findAll(shell("content query --uri $raw --projection _id")).lastOrNull()?.groupValues?.get(1) ?: run { log("contact refusé"); return }
        log("contact ajouté : " + shell("content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:Essai"))
        SystemClock.sleep(1500)
    }

    /** Ce que l'appli exige avant de s'ouvrir : un compte, une mise à jour. */
    private fun gate() = ControlService.instance?.let { GuideSight.gate(GuidePhone(it, AppLauncher(ctx), speak = {}, onButton = {}, onLost = {}).screen()) }

    /** Ce que Guidâge lit à l'écran, sans ses propres fenêtres ni le clavier. */
    protected fun spots(): List<Spot> = ControlService.instance?.let { GuidePhone(it, AppLauncher(ctx), speak = {}, onButton = {}, onLost = {}).screen().spots }.orEmpty()

    protected fun type(text: String) { log("écrit : $text"); shell("input text ${text.replace(" ", "%s")}") }

    /** L'appli demande une autorisation : la personne dit oui. */
    protected fun permission(): Boolean {
        val root = ui.rootInActiveWindow?.takeIf { it.packageName?.contains("permissioncontroller") == true } ?: return false
        val yes = ALLOW.firstNotNullOfOrNull { name -> root.findAccessibilityNodeInfosByText(name)?.firstOrNull { it.isClickable && it.text?.toString().equals(name, true) } } ?: return false
        log("autorisation : ${yes.text}")
        yes.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        SystemClock.sleep(1000)
        return true
    }

    private fun swipeUp() {
        val m = ctx.resources.displayMetrics
        shell("input swipe ${m.widthPixels / 2} ${m.heightPixels * 3 / 5} ${m.widthPixels / 2} ${m.heightPixels / 4} 500")
    }

    protected fun touch(x: Float, y: Float, hold: Long = 80) {
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, at: Long) = MotionEvent.obtain(down, at, action, x, y, 0).let { it.source = InputDevice.SOURCE_TOUCHSCREEN; ui.injectInputEvent(it, true); it.recycle() }
        send(MotionEvent.ACTION_DOWN, down)
        SystemClock.sleep(hold)
        send(MotionEvent.ACTION_UP, SystemClock.uptimeMillis())
    }

    protected companion object {
        val START = SystemClock.elapsedRealtime()
        const val STORE = "com.android.vending"
        val TIPS = listOf("entourez", "Entourer pour", "Circle to Search", "circle text")
        val ALLOW = listOf("Lorsque vous utilisez l'application", "Lorsque l'appli est utilisée", "Uniquement cette fois-ci", "Autoriser", "While using the app", "Only this time", "Allow")
        val WELCOME = listOf(
            "Utiliser sans compte", "Use without an account", "Utiliser Messages sans compte", "Use Messages without an account", "Rester déconnecté", "Stay signed out", "Accepter et continuer", "Accept & continue",
            "Ignorer", "Skip", "Plus tard", "Non, merci", "No thanks", "Non merci", "J'ai compris", "OK", "Got it", "Plus", "More"
        )
    }
}
