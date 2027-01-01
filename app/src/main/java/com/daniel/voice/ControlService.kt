package com.daniel.voice

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.Notification
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Service d'accessibilité : il lit l'écran pour montrer où toucher, regarde et refait les tours de main, et fait vivre les réflexes.
 * Android le garde en marche tant qu'il est activé : l'application n'a besoin ni du micro, ni d'une notification permanente.
 */
class ControlService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: ControlService? = null
            private set

        /** Une tâche est en train d'être montrée ([Gestures]), sinon null. */
        @Volatile
        var recorder: TaskRecorder? = null

        /** « Pas à pas » : reçoit chaque événement de l'écran, sinon null ([GuidePhone]). */
        @Volatile
        var watcher: ((AccessibilityEvent) -> Unit)? = null

        val isRunning: Boolean get() = instance != null
    }

    /** Édition Google Play : activé depuis les réglages d'Android sans l'accord donné dans l'application, le service ne lit rien. */
    private val allowed get() = ConsentActivity.given(this)

    /** Un élément visible à l'écran. */
    data class UiElement(
        val node: AccessibilityNodeInfo, val label: String, val bounds: Rect, val clickable: Boolean, val editable: Boolean,
        val className: String, val pkg: String
    )

    val pill by lazy { Pill(this) }
    private var reflexes: AutomationEngine? = null

    var currentPackage: String = ""
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (!allowed) { ConsentActivity.open(this); return }
        instance = this
        InstalledApps.of(this).warmUp()
        reflexes?.stop()
        reflexes = AutomationEngine(this) { r, text -> fire(r, text) }.also { it.start() }
        comeBack()
    }

    /** La personne vient d'activer Guidoigt depuis un de ses écrans : elle y retourne sans avoir à le chercher. */
    private fun comeBack() {
        val to = Prefs(this).takeComeBack() ?: return
        Handler(Looper.getMainLooper()).postDelayed({
            try {
                startActivity(Intent().setClassName(packageName, to).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            } catch (_: Exception) {
            }
        }, 700)
    }

    private fun fire(r: Automations.Rule, text: String?) {
        when (r.act) {
            Automations.Act.NOTIFY -> Say.tell(this, Automations.notifyText(r))
            Automations.Act.READ -> Say.tell(this, Automations.notifyText(r) + (text?.let { " $it" } ?: ""))
            Automations.Act.COMMAND -> if (RuleActions.parse(this, r.command)?.let { RuleActions.run(this, it) } != true) Say.tell(this, tr("Je n'ai pas pu faire : {0}.", r.shown))
        }
    }

    /** L'application vient d'être désactivée par l'utilisateur, ou Android l'arrête. */
    private fun close() {
        if (instance === this) instance = null
        recorder = null
        reflexes?.stop(); reflexes = null
        Hand.stop(); Gestures.stop()
        pill.hide()
    }

    /** Heure du dernier changement à l'écran (sert à attendre que l'écran soit stable). */
    @Volatile
    private var lastEventAt = 0L

    private var usualDelay = -1L

    /**
     * Android regroupe d'habitude les événements pendant un dixième de seconde avant de les donner. Pendant un guidage ([on]), Guidoigt les
     * reçoit tout de suite : l'endroit suivant s'affiche d'autant plus tôt.
     */
    fun instantEvents(on: Boolean) {
        try {
            val i = serviceInfo ?: return
            if (usualDelay < 0) usualDelay = i.notificationTimeout
            i.notificationTimeout = if (on) 0L else usualDelay
            serviceInfo = i
        } catch (_: Exception) {
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (instance == null) { if (allowed) onServiceConnected() else return }
        if (event != null && event.packageName?.toString() != packageName) {
            lastEventAt = SystemClock.uptimeMillis()
            watcher?.invoke(event)
        }
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            event.packageName?.toString()?.let { if (it != packageName) currentPackage = it }
            Helper.offer(this)
        }
        if (event != null) recorder?.onEvent(event)
        if (event?.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) {
            val pkg = event.packageName?.toString().orEmpty()
            if (pkg.isNotEmpty() && pkg != packageName) {
                val n = event.parcelableData as? Notification
                val title = n?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                val body = (n?.extras?.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: n?.extras?.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
                val text = listOf(title, body).filter { it.isNotEmpty() }.joinToString(" : ").ifBlank { event.text.joinToString(" ") }
                if (text.isNotBlank()) reflexes?.notification(pkg, text, InstalledApps.of(this).byPackage(pkg)?.label)
                // Un message d'une seule personne : dans un groupe, n'importe qui écrit
                if (n != null && n.flags and Notification.FLAG_GROUP_SUMMARY == 0 && !n.extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)) Helper.onMessage(this, pkg, title, body, n.`when`)
            }
        }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean { close(); return super.onUnbind(intent) }

    override fun onDestroy() { close(); super.onDestroy() }

    /**
     * Attend que l'écran ne bouge plus depuis [quietMs] (au plus [maxMs]).
     * Beaucoup plus rapide qu'une pause fixe : on repart dès que l'appli a fini de s'afficher.
     */
    fun waitIdle(quietMs: Long = 250, maxMs: Long = 1500) {
        val start = SystemClock.uptimeMillis()
        Thread.sleep(80)
        while (true) {
            val now = SystemClock.uptimeMillis()
            if (now - lastEventAt >= quietMs || now - start >= maxMs) return
            Thread.sleep(40)
        }
    }

    /** Attend qu'un élément portant ce libellé apparaisse (pour rejouer un raccourci). */
    fun waitFor(label: String, editableOnly: Boolean = false, maxMs: Long = 3000): UiElement? {
        val start = SystemClock.uptimeMillis()
        while (SystemClock.uptimeMillis() - start < maxMs) {
            val els = collectElements()
            val target = TextUtil.norm(label)
            els.firstOrNull { (!editableOnly || it.editable) && it.pkg != packageName && TextUtil.norm(it.label) == target }
                ?.let { return it }
            Thread.sleep(120)
        }
        return findBest(label, editableOnly)
    }

    fun home() = performGlobalAction(GLOBAL_ACTION_HOME)

    // ---------------------------------------------------------------- lecture de l'écran

    private fun roots(): List<AccessibilityNodeInfo> {
        val list = mutableListOf<AccessibilityNodeInfo>()
        try {
            for (w in windows) {
                // La bulle et la carte de question de Guidoigt sont posées par-dessus l'appli : ce n'est pas l'écran de l'appli
                if (w.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue
                w.root?.let { list.add(it) }
            }
        } catch (_: Exception) {
        }
        if (list.isEmpty()) rootInActiveWindow?.let { list.add(it) }
        return list
    }

    private fun nodeLabel(n: AccessibilityNodeInfo): String {
        val parts = mutableListOf<String>()
        n.text?.toString()?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        n.contentDescription?.toString()?.takeIf { it.isNotBlank() && it != n.text?.toString() }
            ?.let { parts.add(it) }
        if (parts.isEmpty() && Build.VERSION.SDK_INT >= 26) {
            n.hintText?.toString()?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        }
        if (parts.isEmpty() && Build.VERSION.SDK_INT >= 28) {
            n.paneTitle?.toString()?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        }
        return parts.joinToString(" – ").replace('\n', ' ').take(120)
    }

    /** Texte des enfants non cliquables (pour donner un nom aux boutons sans libellé). */
    private fun childText(n: AccessibilityNodeInfo, depth: Int = 0): String {
        if (depth > 3) return ""
        val sb = StringBuilder()
        for (i in 0 until n.childCount) {
            val c = n.getChild(i) ?: continue
            val l = nodeLabel(c)
            if (l.isNotEmpty()) sb.append(l).append(' ')
            else sb.append(childText(c, depth + 1))
            if (sb.length > 100) break
        }
        return sb.toString().trim()
    }

    /** Parcourt toutes les fenêtres et renvoie les éléments utiles (à toucher, à remplir, avec du texte), dans l'ordre de lecture. */
    fun collectElements(): List<UiElement> {
        val out = mutableListOf<UiElement>()
        val screen = screenBounds()
        for (root in roots()) walk(root, out, screen, 0)
        return out.sortedWith(compareBy({ it.bounds.top / 24 }, { it.bounds.left }))
    }

    private fun walk(n: AccessibilityNodeInfo, out: MutableList<UiElement>, screen: Rect, depth: Int) {
        if (depth > 60 || out.size > 400) return
        if (!n.isVisibleToUser) return
        val b = Rect()
        n.getBoundsInScreen(b)
        if (!Rect.intersects(b, screen) || b.width() <= 1 || b.height() <= 1) return

        val clickable = n.isClickable || n.isLongClickable
        val editable = n.isEditable
        val scrollable = n.isScrollable
        var label = nodeLabel(n)
        if (label.isEmpty() && (clickable || editable)) label = childText(n)
        if (label.isEmpty() && n.viewIdResourceName != null && clickable) {
            label = n.viewIdResourceName.substringAfter("/").replace('_', ' ')
        }
        val interesting = clickable || editable || scrollable || n.isCheckable || label.isNotEmpty()
        if (interesting && (label.isNotEmpty() || clickable || editable || scrollable)) {
            out.add(
                UiElement(n, label, b, clickable, editable, n.className?.toString()?.substringAfterLast('.') ?: "", n.packageName?.toString() ?: "")
            )
        }
        for (i in 0 until n.childCount) {
            val c = n.getChild(i) ?: continue
            walk(c, out, screen, depth + 1)
        }
    }

    fun screenBounds(): Rect {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= 30) {
            Rect(wm.currentWindowMetrics.bounds)
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            Rect(0, 0, dm.widthPixels, dm.heightPixels)
        }
    }

    private fun clickableAncestor(n: AccessibilityNodeInfo, long: Boolean): AccessibilityNodeInfo? {
        var cur: AccessibilityNodeInfo? = n
        var depth = 0
        while (cur != null && depth < 8) {
            if ((long && cur.isLongClickable) || (!long && cur.isClickable)) return cur
            cur = cur.parent
            depth++
        }
        return null
    }

    fun clickElement(e: UiElement, long: Boolean = false): Boolean {
        val target = clickableAncestor(e.node, long)
        val ok = target?.performAction(
            if (long) AccessibilityNodeInfo.ACTION_LONG_CLICK else AccessibilityNodeInfo.ACTION_CLICK
        ) ?: false
        if (ok) return true
        return tapAt(e.bounds.exactCenterX(), e.bounds.exactCenterY(), if (long) 800 else 60)
    }

    /** Trouve l'élément dont le libellé ressemble le plus à ce qui a été dit. */
    fun findBest(query: String, editableOnly: Boolean = false): UiElement? {
        val els = collectElements().filter { !editableOnly || it.editable }
        var best: UiElement? = null
        var bestScore = 0
        for (e in els) {
            var s = TextUtil.matchScore(query, e.label)
            if (s == 0) continue
            if (e.clickable) s += 5
            if (e.pkg == packageName) s -= 30 // éviter nos propres bulles
            if (s > bestScore) {
                bestScore = s; best = e
            }
        }
        return if (bestScore >= 55) best else null
    }

    fun tapAt(x: Float, y: Float, durationMs: Long = 60): Boolean {
        val p = Path().apply { moveTo(x, y) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, durationMs))
            .build()
        return dispatchGesture(g, null, null)
    }

    private fun focusedEditable(pkg: String): AccessibilityNodeInfo? {
        for (r in roots()) {
            val f = try { r.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) } catch (_: IllegalStateException) { null }
            if (f != null && f.isEditable && (pkg.isEmpty() || f.packageName?.toString() == pkg)) return f
        }
        return collectElements().firstOrNull { it.editable && it.pkg != packageName && (pkg.isEmpty() || it.pkg == pkg) }?.node
    }

    /** Remplit ce champ, ou celui qui a le curseur ; avec [pkg], seulement dans cette appli. */
    fun setText(node: AccessibilityNodeInfo?, text: String, pkg: String = ""): Boolean {
        val target = node ?: focusedEditable(pkg) ?: return false
        if (!target.isFocused) target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) })
    }

    /** Capture d'écran en JPEG réduit (Android 11+). Renvoie null si indisponible. */
    fun captureJpeg(maxSide: Int = 1024, quality: Int = 60): ByteArray? {
        if (Build.VERSION.SDK_INT < 30) return null
        val latch = CountDownLatch(1)
        var bytes: ByteArray? = null
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    try {
                        val hw = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                        result.hardwareBuffer.close()
                        if (hw != null) {
                            val soft = hw.copy(Bitmap.Config.ARGB_8888, false)
                            hw.recycle()
                            val scale = maxSide.toFloat() / maxOf(soft.width, soft.height)
                            val scaled = if (scale < 1f) Bitmap.createScaledBitmap(
                                soft, (soft.width * scale).toInt(), (soft.height * scale).toInt(), true
                            ) else soft
                            val bos = java.io.ByteArrayOutputStream()
                            scaled.compress(Bitmap.CompressFormat.JPEG, quality, bos)
                            bytes = bos.toByteArray()
                        }
                    } catch (_: Exception) {
                    }
                    latch.countDown()
                }

                override fun onFailure(errorCode: Int) {
                    latch.countDown()
                }
            })
        } catch (_: Exception) {
            latch.countDown()
        }
        latch.await(4, TimeUnit.SECONDS)
        return bytes
    }
}
