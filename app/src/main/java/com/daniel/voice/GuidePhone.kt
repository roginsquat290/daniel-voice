package com.daniel.voice

import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Le vrai téléphone, vu par le guidage ([GuideRunner]) : lit l'écran par le service d'accessibilité, note chaque toucher et chaque
 * changement au moment où il arrive, et affiche la consigne ([GuideOverlay]). Il ne touche jamais l'écran : c'est l'utilisateur qui
 * fait les gestes. Dans l'édition complète, il écrit dans un champ vide le texte que l'utilisateur a donné.
 */
class GuidePhone(
    private val acc: ControlService, private val launcher: AppLauncher,
    private val speak: (String) -> Unit,
    /** Un bouton de la carte. */
    private val onButton: (GuideOverlay.Button) -> Unit,
    /** Le contrôle de l'écran vient d'être coupé, ou l'écran éteint ([asleep]). */
    private val onLost: () -> Unit
) : GuideDevice {

    override val marks = Marks()
    override val homes: Set<String> by lazy { launcher.homes() }
    private val index get() = launcher.index
    private val overlay = GuideOverlay(acc, onTouch = { at -> marks.touch = at; wake() }, onButton = onButton)

    /** Le clavier écrit, clignote et propose des mots : ce n'est pas l'appli qui bouge. */
    private val typing = try {
        Settings.Secure.getString(acc.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/').orEmpty()
    } catch (_: Exception) {
        ""
    }

    @Volatile
    private var last = GuideScreen("", emptyList(), 0, 0)
    /** Les fenêtres lues la dernière fois, pour chercher ce qui est plus bas dans la page. */
    private var roots = emptyList<AccessibilityNodeInfo>()

    private val eye: (AccessibilityEvent) -> Unit = { onEvent(it) }

    fun start() {
        ControlService.watcher = eye
        acc.instantEvents(true)
    }

    fun close() {
        if (ControlService.watcher === eye) ControlService.watcher = null
        acc.instantEvents(false)
        overlay.close()
    }

    // ------------------------------------------------------------------ ce qui se passe

    override fun now() = SystemClock.uptimeMillis()

    private val main = Handler(Looper.getMainLooper())
    private val lock = Object()
    private var signals = 0
    private var taken = 0

    override fun wake() = synchronized(lock) { signals++; lock.notifyAll() }

    override fun await(ms: Long) {
        val until = now() + ms
        synchronized(lock) {
            while (signals == taken) {
                val left = until - now()
                if (left <= 0) break
                lock.wait(minOf(left, 100))
            }
            taken = signals
        }
        if (!asleep && !power.isInteractive) asleep = true
        if (asleep || ControlService.instance !== acc) onLost()
    }

    private val power = acc.getSystemService(PowerManager::class.java)

    /** L'utilisateur a éteint l'écran : il n'y a plus rien à montrer, ni à dire. Tant que la carte est là, l'écran ne s'éteint pas tout seul. */
    @Volatile
    var asleep = false
        private set

    override fun pause(ms: Long) = Thread.sleep(ms)

    private fun onEvent(e: AccessibilityEvent) {
        val pkg = e.packageName?.toString().orEmpty()
        if (pkg == typing && pkg.isNotEmpty()) return
        val at = e.eventTime.takeIf { it > 0 } ?: now()
        when (e.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED, AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> {
                val name = e.contentDescription?.toString()?.takeIf { it.isNotBlank() } ?: e.text.filter { !it.isNullOrBlank() }.joinToString(PART)
                // L'événement est repris par Android dès la fin de cette fonction : une copie donne plus tard la place du bouton, sans faire attendre
                val copy = @Suppress("DEPRECATION") AccessibilityEvent.obtain(e)
                marks.click(Click(at, name.take(MAX_LABEL), { zoneOf(copy) }, e.eventType == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED))
            }
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> marks.window = maxOf(marks.window, at)
            // L'heure, le réseau, la batterie : la barre d'état change sans arrêt
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> if (pkg == SYSTEM_UI && !last.shade) return else marks.content = maxOf(marks.content, at)
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> if (byHand(e, at)) marks.scrolled(at) else return
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> marks.text = maxOf(marks.text, at)
            else -> return
        }
        wake()
    }

    private fun zoneOf(e: AccessibilityEvent): Zone? = try {
        e.source?.let { n -> Rect().also { n.getBoundsInScreen(it) } }?.let { Zone(it.left, it.top, it.right, it.bottom) }?.takeIf { it.area > 0 }
    } catch (_: Exception) {
        null
    }

    /** L'utilisateur fait défiler la page : un doigt vient de toucher l'écran. Une publicité ou un bandeau de photos tourne tout seul. */
    private fun byHand(e: AccessibilityEvent, at: Long): Boolean =
        if (marks.touch != 0L) at - marks.touch < 4000 || at - marks.scroll < 700
        else zoneOf(e)?.let { it.height >= acc.resources.displayMetrics.heightPixels / 3 } ?: true

    // ------------------------------------------------------------------ l'écran

    private var refreshedAt = 0L

    override fun screen(): GuideScreen {
        // Certaines applis changent sans le dire : une fois l'écran calme, il est relu en entier, sans se fier à ce qu'Android a gardé
        val calm = marks.last
        if (Build.VERSION.SDK_INT >= 33 && calm != refreshedAt && now() - calm > 400) { refreshedAt = calm; acc.clearCache() }
        val s = try { read() } catch (_: Exception) { GuideScreen(last.pkg, emptyList(), last.width, last.height) }
        if (s.keyboardTop != last.keyboardTop) overlay.keyboard(s.keyboardTop)
        last = s
        overlay.around(GuidePlace.things(s))
        return s
    }

    private fun read(): GuideScreen {
        val size = acc.screenBounds()
        val b = Rect()
        var keyboard = 0
        var system: AccessibilityWindowInfo? = null
        val apps = ArrayList<AccessibilityWindowInfo>()
        for (w in acc.windows) {
            w.getBoundsInScreen(b)
            when (w.type) {
                AccessibilityWindowInfo.TYPE_INPUT_METHOD -> if (b.height() > size.height() / 8) keyboard = b.top
                AccessibilityWindowInfo.TYPE_SYSTEM -> if (system == null && b.width() > size.width() / 2 && b.height() > size.height() * 2 / 5) system = w
                AccessibilityWindowInfo.TYPE_APPLICATION -> if (!w.isInPictureInPictureMode) apps.add(w)
            }
        }
        // Le volet des notifications ouvert par-dessus l'appli. Fermé, il n'a rien de visible.
        system?.root?.let { root ->
            val seen = Reader(size, now()).apply { walk(root, 0) }.sorted()
            if (seen.count { it.label.isNotBlank() } >= 2) { roots = listOf(root); return GuideScreen(SYSTEM_UI, seen, size.width(), size.height(), shade = true, keyboardTop = keyboard) }
        }
        val front = apps.firstOrNull { it.isFocused } ?: apps.firstOrNull { it.isActive } ?: apps.firstOrNull()
        val rootOf = apps.mapNotNull { w -> w.root?.let { w to it } }.toMap()
        val all = rootOf.values.toList().ifEmpty { listOfNotNull(acc.rootInActiveWindow) }
        val pkg = (front?.let { rootOf[it] } ?: all.firstOrNull())?.packageName?.toString() ?: acc.currentPackage
        if (pkg == acc.packageName) return GuideScreen(pkg, emptyList(), size.width(), size.height(), keyboardTop = keyboard)
        val out = Reader(size, now())
        val above = ArrayList<Rect>()
        for (root in all) {
            if (root.packageName?.toString() == acc.packageName) continue
            val from = out.spots.size
            out.walk(root, 0)
            // Ce qu'une autre fenêtre recouvre ne se touche pas
            if (above.isNotEmpty()) out.spots.subList(from, out.spots.size).removeAll { s -> above.any { it.contains(s.zone.cx, s.zone.cy) } }
            above.add(Rect().also { root.getBoundsInScreen(it) })
        }
        roots = all
        return GuideScreen(pkg, out.sorted(), size.width(), size.height(), keyboardTop = keyboard)
    }

    /** Parcourt une fenêtre. Un écran immense (page web) est lu en partie : l'utilisateur n'attend pas. */
    private inner class Reader(private val size: Rect, private val from: Long) {
        val spots = ArrayList<Spot>()
        private var met = 0

        /** Ordre de lecture : haut vers bas, gauche vers droite. */
        fun sorted() = spots.sortedWith(compareBy({ it.zone.top / 24 }, { it.zone.left }))

        fun walk(n: AccessibilityNodeInfo, depth: Int) {
            if (depth > 60 || spots.size >= 400 || ++met > 1500 || met % 50 == 0 && now() - from > 900 || !n.isVisibleToUser) return
            val b = Rect()
            n.getBoundsInScreen(b)
            if (!b.intersect(size) || b.width() <= 1 || b.height() <= 1) return
            val zone = Zone(b.left, b.top, b.right, b.bottom)
            val pkg = n.packageName?.toString().orEmpty()
            val id = n.viewIdResourceName?.substringAfter('/').orEmpty()
            // Le contenu d'une notification ne regarde que l'utilisateur : ni son texte ni son expéditeur ne sont lus
            if (id == "expandableNotificationRow") { spots.add(Spot("Notification", zone, clickable = true, pkg = pkg)); return }
            val field = n.isEditable
            val touch = n.isClickable || n.isLongClickable || n.isCheckable
            val label = when {
                field -> listOfNotNull(n.hintText, n.contentDescription, if (n.isShowingHintText) n.text else null).firstOrNull { it.isNotBlank() }?.toString() ?: id.replace('_', ' ')
                else -> own(n).ifEmpty { if (!touch) "" else inside(n).ifEmpty { id.replace('_', ' ') } }
            }.replace('\n', ' ').trim().take(MAX_LABEL)
            if (label.isNotEmpty() || touch || field || n.isScrollable) spots.add(Spot(
                label, zone, clickable = n.isClickable && n.isEnabled, long = n.isLongClickable, editable = field, focused = n.isFocused, scrollable = n.isScrollable,
                checked = if (n.isCheckable) n.isChecked else null, password = n.isPassword, pkg = pkg,
                text = if (!field || n.isPassword || n.isShowingHintText) "" else n.text?.toString().orEmpty(), ref = n
            ))
            for (i in 0 until n.childCount) walk(n.getChild(i) ?: continue, depth + 1)
        }
    }

    private fun own(n: AccessibilityNodeInfo): String {
        val text = n.text?.toString().orEmpty()
        val said = n.contentDescription?.toString().orEmpty()
        return listOf(text, said).filter { it.isNotBlank() }.distinct().joinToString(PART)
    }

    /** Le nom d'une ligne : son titre d'abord, puis ce qui est écrit dessous. */
    private fun inside(n: AccessibilityNodeInfo): String {
        val parts = ArrayList<String>()
        fun look(p: AccessibilityNodeInfo, depth: Int) {
            for (i in 0 until p.childCount) {
                if (parts.size >= 4 || depth > 5) return
                val c = p.getChild(i) ?: continue
                own(c).let { if (it.isNotEmpty()) parts.add(it) else look(c, depth + 1) }
            }
        }
        look(n, 0)
        return parts.distinct().joinToString(PART)
    }

    override fun hidden(names: List<String>): Int {
        val size = acc.screenBounds()
        val b = Rect()
        val page = Rect()
        for (root in roots) for (name in names.take(3)) for (n in try { root.findAccessibilityNodeInfosByText(name) } catch (_: Exception) { null }.orEmpty()) {
            if (n.isVisibleToUser || GuideMatch.name(listOf(name), own(n)) < GuideMatch.SURE) continue
            n.getBoundsInScreen(b)
            var p = n.parent
            while (p != null && !p.isScrollable) p = p.parent
            p?.getBoundsInScreen(page) ?: continue
            if (b.centerX() !in 0..size.width()) continue // une autre page, sur le côté
            if (b.top >= page.bottom) return 1
            if (b.bottom <= page.top) return -1
        }
        return 0
    }

    // ------------------------------------------------------------------ ce que fait Daniel

    override fun show(card: GuideCard) {
        overlay.show(card, last.keyboardTop)
        TaskStatus.step(card.said)
    }

    override fun say(text: String) = speak(text)

    override fun hush() = main.post { Speaker.hushAll() }.let { }

    /** « Daniel » vient d'être dit : la carte montre qu'il écoute. */
    fun listening(on: Boolean) = overlay.listening(on)

    override fun seen() {
        try {
            val v = if (Build.VERSION.SDK_INT >= 31) acc.getSystemService(VibratorManager::class.java).defaultVibrator else @Suppress("DEPRECATION") acc.getSystemService(Vibrator::class.java)
            v.vibrate(if (Build.VERSION.SDK_INT >= 29) VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK) else VibrationEffect.createOneShot(25, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) {
        }
    }

    override fun packageOf(app: String): String? = launcher.find(app)?.pkg

    override fun appName(pkg: String): String = index.byPackage(pkg)?.label ?: try {
        acc.packageManager.run { getApplicationLabel(getApplicationInfo(pkg, 0)).toString() }
    } catch (_: Exception) {
        "l'application"
    }

    override fun open(pkg: String): Boolean = index.byPackage(pkg)?.let { launcher.launch(it) } == true

    /** Un champ déjà rempli contient peut-être un brouillon : Daniel n'y touche pas. */
    override fun write(field: Spot, text: String): Boolean =
        Edition.AUTONOMOUS_AI && field.text.isBlank() && !field.password && (field.ref as? AccessibilityNodeInfo)?.let { acc.setText(it, text, append = false) } == true

    private var sight: Pair<GuideScreen, ConsentGuard.Sight>? = null

    override fun engages(spot: Spot, screen: GuideScreen): ConsentGuard.Kind? {
        if (spot.label.isBlank()) return null
        val s = sight?.takeIf { it.first === screen }?.second ?: run {
            val app = index.byPackage(screen.pkg)
            val items = screen.spots.map { ConsentGuard.Item(it.label, it.clickable, it.editable, it.text, if (it.editable) it.label else "", it.focused) }
            ConsentGuard.Sight(screen.pkg, app?.label.orEmpty(), ConsentGuard.placeOf(screen.pkg, AppCatalog.byPackage(screen.pkg)?.kind, app?.roles.orEmpty()), items)
        }.also { sight = screen to it }
        return ConsentGuard.kindOf(spot.label, s)
    }

    /** L'image de l'écran sans la carte ni l'anneau, pour une appli qui ne donne pas le nom de ses boutons. */
    fun picture(): ByteArray? = try {
        overlay.veil(true)
        Thread.sleep(60)
        acc.captureJpeg()
    } finally {
        overlay.veil(false)
    }

    private companion object {
        const val SYSTEM_UI = "com.android.systemui"
        const val PART = " – "
        const val MAX_LABEL = 120
    }
}
