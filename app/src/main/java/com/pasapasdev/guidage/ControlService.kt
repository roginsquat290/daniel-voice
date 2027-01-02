package com.pasapasdev.guidage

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

        /** Notification.CATEGORY_MISSED_CALL, qu'Android nomme depuis sa version 12. */
        private const val MISSED_CALL = "missed_call"
    }

    /** Édition Google Play : activé depuis les réglages d'Android sans l'accord donné dans l'application, le service ne lit rien. */
    private val allowed get() = ConsentActivity.given(this)

    val pill by lazy { Pill(this) }
    private var reflexes: AutomationEngine? = null

    var currentPackage: String = ""
        private set

    /** La page ouverte (« appli/page »), telle que l'appli la nomme. Les fenêtres posées par-dessus n'en sont pas. */
    @Volatile
    var currentPage: String = ""
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (!allowed) { ConsentActivity.open(this); return }
        instance = this
        InstalledApps.of(this).warmUp()
        reflexes?.stop()
        reflexes = AutomationEngine(this) { r, text -> fire(r, text) }.also { it.start() }
        Reminders.look()
        comeBack()
    }

    /** La personne vient d'activer Guidâge depuis un de ses écrans : elle y retourne sans avoir à le chercher. */
    private fun comeBack() {
        val to = Prefs(this).takeComeBack() ?: return
        Handler(Looper.getMainLooper()).postDelayed({
            try {
                startActivity(Intent().setClassName(packageName, to).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            } catch (_: Exception) {
            }
        }, 700)
    }

    /** Fait ce que dit [r], dans l'ordre. Ce qui se dit à voix haute se dit d'un trait : une parole coupe la précédente. */
    private fun fire(r: Automations.Rule, text: String?) {
        val said = r.actions.mapNotNull { c ->
            val d = RuleActions.parse(this, c)
            if (d == null || !RuleActions.run(this, d)) tr("Je n'ai pas pu faire : {0}.", RuleActions.say(c) ?: r.shown) else RuleActions.spoken(this, d, r, text)
        }
        if (said.isNotEmpty()) Say.tell(this, said.joinToString(" "))
    }

    /** L'application vient d'être désactivée par l'utilisateur, ou Android l'arrête. */
    private fun close() {
        if (instance === this) instance = null
        reflexes?.stop(); reflexes = null
        Hand.stop(); Gestures.stop(); Gestures.look(null); Reminders.close()
        pill.hide()
    }

    private var usualDelay = -1L

    /**
     * Android regroupe d'habitude les événements pendant un dixième de seconde avant de les donner. Pendant un guidage ([on]), Guidâge les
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
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            event.packageName?.toString()?.let {
                if (it != packageName) { currentPackage = it; reflexes?.opened(it) }
                TaskRecorder.page(it, event.className?.toString().orEmpty())?.let { page -> currentPage = page }
            }
            Helper.offer(this)
            Reminders.look()
        }
        if (event != null && event.packageName?.toString() != packageName) watcher?.invoke(event)
        if (event != null) recorder?.onEvent(event)
        if (event?.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) {
            val pkg = event.packageName?.toString().orEmpty()
            if (pkg.isNotEmpty() && pkg != packageName) {
                val n = event.parcelableData as? Notification
                val title = n?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                val body = (n?.extras?.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: n?.extras?.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
                // Un avis sans titre ni texte : ce qu'Android en dit
                val said = if (title.isEmpty() && body.isEmpty()) event.text.joinToString(" ") else body
                if (title.isNotBlank() || said.isNotBlank()) reflexes?.notification(pkg, title, said, InstalledApps.of(this).byPackage(pkg)?.label, n?.category == MISSED_CALL)
                // Un message d'une seule personne : dans un groupe, n'importe qui écrit
                if (n != null && n.flags and Notification.FLAG_GROUP_SUMMARY == 0 && !n.extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)) Helper.onMessage(this, pkg, title, body, n.`when`)
            }
        }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean { close(); return super.onUnbind(intent) }

    override fun onDestroy() { close(); super.onDestroy() }

    // ------------------------------------------------------------------ les gestes d'une tâche refaite

    fun home() = performGlobalAction(GLOBAL_ACTION_HOME)

    fun back() = performGlobalAction(GLOBAL_ACTION_BACK)

    /** Ouvre ou referme les réglages rapides. */
    fun quickSettings(open: Boolean) = performGlobalAction(
        if (open) GLOBAL_ACTION_QUICK_SETTINGS else if (Build.VERSION.SDK_INT >= 31) GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE else GLOBAL_ACTION_BACK
    )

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

    /** Touche cet élément. [zone] : sa place, si l'appli n'obéit qu'à un vrai appui. */
    fun click(node: AccessibilityNodeInfo, zone: Zone, long: Boolean = false): Boolean {
        val ok = clickableAncestor(node, long)?.performAction(if (long) AccessibilityNodeInfo.ACTION_LONG_CLICK else AccessibilityNodeInfo.ACTION_CLICK) ?: false
        return ok || tapAt(zone.cx.toFloat(), zone.cy.toFloat(), if (long) 800 else 60)
    }

    private fun tapAt(x: Float, y: Float, durationMs: Long = 60): Boolean {
        val p = Path().apply { moveTo(x, y) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, durationMs))
            .build()
        return dispatchGesture(g, null, null)
    }

    fun setText(field: AccessibilityNodeInfo, text: String): Boolean {
        if (!field.isFocused) field.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        return field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) })
    }

    /** La touche du clavier qui valide ce champ. Avant Android 11, aucune appli ne peut la toucher à la place de l'utilisateur. */
    fun enter(field: AccessibilityNodeInfo): Boolean = Build.VERSION.SDK_INT >= 30 && field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)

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
