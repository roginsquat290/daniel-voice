package com.daniel.voice

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.FrameLayout
import android.widget.TextView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Service d'accessibilité : c'est lui qui « touche » l'écran à la place de l'utilisateur.
 */
class ControlService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: ControlService? = null
            private set

        /** Notification reçue (paquet, texte) : sert à l'anti-arnaque et aux automatisations « Quand… alors… ». */
        @Volatile
        var onNotification: ((String, String) -> Unit)? = null

        /** « Regarde-moi faire » : enregistrement des gestes en cours, sinon null. */
        @Volatile
        var recorder: TaskRecorder? = null

        /** « Montre-moi comment » : appui de l'utilisateur observé (paquet, libellé). */
        @Volatile
        var onUserClick: ((String, String) -> Unit)? = null

        val isRunning: Boolean get() = instance != null
    }

    /** Édition Google Play : activé depuis les réglages d'Android sans l'accord donné dans Daniel, le service ne lit rien. */
    private val allowed get() = ConsentActivity.given(this, ConsentActivity.ACCESS)

    /** Un élément visible à l'écran, numéroté. */
    data class UiElement(
        val id: Int,
        val node: AccessibilityNodeInfo,
        val label: String,
        val bounds: Rect,
        val clickable: Boolean,
        val editable: Boolean,
        val scrollable: Boolean,
        val checked: Boolean?,
        val className: String,
        val pkg: String,
        val password: Boolean = false
    )

    private val main = Handler(Looper.getMainLooper())
    private var labelsOverlay: View? = null

    @Volatile
    var lastElements: List<UiElement> = emptyList()
        private set

    var currentPackage: String = ""
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (!allowed) { ConsentActivity.open(this, ConsentActivity.ACCESS); return }
        instance = this
        val prefs = Prefs(this)
        if (Permissions.allGood(this)) Permissions.cancelNotification(this)
        if (VoiceService.isRunning) {
            // Réaffiche la bulle via l'accessibilité (plus besoin de l'autorisation de superposition)
            try {
                VoiceService.start(this, VoiceService.ACTION_REFRESH)
            } catch (_: Exception) {
            }
        } else if (prefs.startOnBoot || prefs.wasRunning) {
            // Démarrage automatique (après un redémarrage du téléphone par exemple)
            try {
                VoiceService.start(this)
            } catch (_: Exception) {
            }
        }
    }

    /** Heure du dernier changement à l'écran (sert à attendre que l'écran soit stable). */
    @Volatile
    private var lastEventAt = 0L
    @Volatile private var lastScrollAt = 0L
    @Volatile private var lastWindowAt = 0L
    @Volatile private var lastTextAt = 0L
    /** En guidage, l'utilisateur doit faire défiler la page : on regarde alors ce qui défile. */
    @Volatile var watchingScroll = false

    /** En guidage : depuis [since], l'utilisateur a-t-il fait ce geste ([type] d'action de l'IA) ? Un contenu qui bouge seul ne compte pas. */
    fun movedSince(type: String, since: Long): Boolean = when (type) {
        "scroll", "swipe" -> lastScrollAt > since || lastWindowAt > since
        "enter" -> lastTextAt > since || lastWindowAt > since
        else -> lastWindowAt > since
    }

    /** En guidage : l'utilisateur a-t-il écrit depuis [since], sans rien ajouter depuis [quietMs] ? */
    fun typedSince(since: Long, quietMs: Long): Boolean = lastTextAt > since && SystemClock.uptimeMillis() - lastTextAt >= quietMs

    /** Ce qui défile est la page (au moins un tiers de l'écran), et non une publicité ou un bandeau de photos qui tourne tout seul. */
    private fun isPage(e: AccessibilityEvent): Boolean = try {
        e.source?.let { n -> Rect().also { n.getBoundsInScreen(it) }.height() >= resources.displayMetrics.heightPixels / 3 } ?: true
    } catch (_: Exception) {
        true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (instance == null) { if (allowed) onServiceConnected() else return }
        if (event != null && event.packageName?.toString() != packageName) {
            val now = SystemClock.uptimeMillis()
            lastEventAt = now
            when (event.eventType) {
                AccessibilityEvent.TYPE_VIEW_SCROLLED -> if (!watchingScroll || isPage(event)) lastScrollAt = now
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> lastWindowAt = now
                AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> lastTextAt = now
            }
        }
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            event.packageName?.toString()?.let { if (it != packageName) currentPackage = it }
        }
        if (event != null) recorder?.onEvent(event)
        if (event?.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED && event.packageName?.toString() != packageName) {
            onUserClick?.let { cb -> cb(event.packageName?.toString().orEmpty(), event.text.joinToString(" ").ifBlank { event.contentDescription?.toString().orEmpty() }) }
        }
        if (event?.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) {
            val pkg = event.packageName?.toString().orEmpty()
            if (pkg.isNotEmpty() && pkg != packageName) {
                val n = event.parcelableData as? android.app.Notification
                val extras = n?.extras
                val text = listOfNotNull(
                    extras?.getCharSequence(android.app.Notification.EXTRA_TITLE),
                    extras?.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT) ?: extras?.getCharSequence(android.app.Notification.EXTRA_TEXT)
                ).joinToString(" : ").ifBlank { event.text.joinToString(" ") }
                if (text.isNotBlank()) onNotification?.invoke(pkg, text)
            }
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        hideLabels()
        instance = null
        super.onDestroy()
    }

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

    // ---------------------------------------------------------------- actions globales

    fun back() = performGlobalAction(GLOBAL_ACTION_BACK)
    fun home() = performGlobalAction(GLOBAL_ACTION_HOME)
    fun recents() = performGlobalAction(GLOBAL_ACTION_RECENTS)
    fun notifications() = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
    fun quickSettings() = performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
    fun powerDialog() = performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
    fun splitScreen() = performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)

    fun lockScreen(): Boolean =
        if (Build.VERSION.SDK_INT >= 28) performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) else false

    fun screenshot(): Boolean =
        if (Build.VERSION.SDK_INT >= 28) performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) else false

    fun closeNotifications(): Boolean =
        if (Build.VERSION.SDK_INT >= 31) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE) else back()

    // ---------------------------------------------------------------- lecture de l'écran

    private fun roots(): List<AccessibilityNodeInfo> {
        val list = mutableListOf<AccessibilityNodeInfo>()
        try {
            for (w in windows) {
                // La bulle et la carte de question de Daniel sont posées par-dessus l'appli : ce n'est pas l'écran de l'appli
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

    /**
     * Parcourt toutes les fenêtres et renvoie les éléments utiles (cliquables, éditables, avec du texte…),
     * numérotés de 1 à N dans l'ordre de lecture.
     */
    fun collectElements(): List<UiElement> = peek().also { lastElements = it }

    /** Comme [collectElements], sans changer les numéros en cours : l'IA et « appuie sur 12 » s'en servent encore. */
    fun peek(): List<UiElement> {
        val screen = screenBounds()
        val out = mutableListOf<UiElement>()
        for (root in roots()) {
            walk(root, out, screen, 0)
        }
        // Ordre de lecture : haut → bas, gauche → droite
        out.sortWith(compareBy({ it.bounds.top / 24 }, { it.bounds.left }))
        return out.mapIndexed { i, e -> e.copy(id = i + 1) }
    }

    /** L'appli au premier plan, d'après les fenêtres affichées (le dernier événement reçu peut venir du clavier). */
    fun frontPackage(): String = try {
        val w = windows
        (w.firstOrNull { it.isActive && it.type != AccessibilityWindowInfo.TYPE_INPUT_METHOD && it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }
            ?: w.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION })?.root?.packageName?.toString()
    } catch (_: Exception) {
        null
    } ?: currentPackage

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
                UiElement(
                    id = 0, node = n, label = label, bounds = b,
                    clickable = clickable, editable = editable, scrollable = scrollable,
                    checked = if (n.isCheckable) n.isChecked else null,
                    className = n.className?.toString()?.substringAfterLast('.') ?: "",
                    pkg = n.packageName?.toString() ?: "",
                    password = n.isPassword
                )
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

    /** Texte lisible de l'écran, pour la commande « lis l'écran ». */
    fun readScreenText(): String {
        val els = collectElements()
        return els.filter { it.label.isNotBlank() }
            .map { it.label }
            .distinct()
            .joinToString(". ")
            .take(3000)
    }

    /** Description compacte de l'écran pour le mode IA. */
    fun describeForAi(): String {
        val els = collectElements()
        val s = screenBounds()
        val sb = StringBuilder()
        sb.append("Application au premier plan : ").append(currentPackage.ifEmpty { "inconnue" })
        sb.append("\nÉcran : ").append(s.width()).append('x').append(s.height()).append(" px\n")
        sb.append("Éléments (id | type | libellé | propriétés | zone [gauche,haut,droite,bas]) :\n")
        for (e in els) {
            val props = mutableListOf<String>()
            if (e.clickable) props.add("cliquable")
            if (e.editable) props.add("éditable")
            if (e.scrollable) props.add("défilable")
            e.checked?.let { props.add(if (it) "coché" else "non coché") }
            if (e.node.isFocused) props.add("focus")
            if (!e.node.isEnabled) props.add("désactivé")
            sb.append(e.id).append(" | ").append(e.className).append(" | ")
                .append(e.label.ifEmpty { "(sans libellé)" }).append(" | ")
                .append(props.joinToString(",")).append(" | ")
                .append("[${e.bounds.left},${e.bounds.top},${e.bounds.right},${e.bounds.bottom}]\n")
        }
        return sb.toString()
    }

    // ---------------------------------------------------------------- interactions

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

    fun clickById(id: Int, long: Boolean = false): Boolean {
        val e = lastElements.firstOrNull { it.id == id } ?: return false
        return clickElement(e, long)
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

    fun clickByText(query: String, long: Boolean = false): Boolean {
        val e = findBest(query) ?: return false
        return clickElement(e, long)
    }

    fun tapAt(x: Float, y: Float, durationMs: Long = 60): Boolean {
        val p = Path().apply { moveTo(x, y) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, durationMs))
            .build()
        return dispatchGesture(g, null, null)
    }

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 350): Boolean {
        val p = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, durationMs))
            .build()
        return dispatchGesture(g, null, null)
    }

    enum class Dir { UP, DOWN, LEFT, RIGHT }

    /**
     * Fait défiler. DOWN = voir la suite (le contenu monte), comme quand on dit « descends ».
     */
    fun scroll(dir: Dir, target: UiElement? = null): Boolean {
        val scrollables = target?.let { listOf(it) }
            ?: collectElements().filter { it.scrollable && it.pkg != packageName }
                .sortedByDescending { it.bounds.width() * it.bounds.height() }
        val action = when (dir) {
            Dir.DOWN, Dir.RIGHT -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            Dir.UP, Dir.LEFT -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        if (Build.VERSION.SDK_INT >= 23) {
            val specific = when (dir) {
                Dir.DOWN -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN
                Dir.UP -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP
                Dir.LEFT -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT
                Dir.RIGHT -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT
            }
            for (s in scrollables) {
                if (s.node.actionList.contains(specific) && s.node.performAction(specific.id)) return true
            }
        }
        for (s in scrollables) {
            if (s.node.performAction(action)) return true
        }
        // Pas de liste défilable trouvée : on fait un glissement du doigt.
        val r = target?.bounds ?: screenBounds()
        val cx = r.exactCenterX()
        val cy = r.exactCenterY()
        val dy = r.height() * 0.3f
        val dx = r.width() * 0.35f
        return when (dir) {
            Dir.DOWN -> swipe(cx, cy + dy, cx, cy - dy)
            Dir.UP -> swipe(cx, cy - dy, cx, cy + dy)
            Dir.RIGHT -> swipe(cx + dx, cy, cx - dx, cy)
            Dir.LEFT -> swipe(cx - dx, cy, cx + dx, cy)
        }
    }

    /** Glissement « physique » du doigt (ex. « glisse à gauche » pour changer de photo). */
    fun swipeDir(dir: Dir): Boolean {
        val r = screenBounds()
        val cx = r.exactCenterX()
        val cy = r.exactCenterY()
        val dx = r.width() * 0.38f
        val dy = r.height() * 0.3f
        return when (dir) {
            Dir.LEFT -> swipe(cx + dx, cy, cx - dx, cy)
            Dir.RIGHT -> swipe(cx - dx, cy, cx + dx, cy)
            Dir.UP -> swipe(cx, cy + dy, cx, cy - dy)
            Dir.DOWN -> swipe(cx, cy - dy, cx, cy + dy)
        }
    }

    private fun focusedEditable(): AccessibilityNodeInfo? {
        for (r in roots()) {
            val f = r.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (f != null && f.isEditable) return f
        }
        return collectElements().firstOrNull { it.editable && it.pkg != packageName }?.node
    }

    fun setText(node: AccessibilityNodeInfo?, text: String, append: Boolean): Boolean {
        val target = node ?: focusedEditable() ?: return false
        if (!target.isFocused) target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val current = if (append) {
            val t = target.text?.toString() ?: ""
            val hint = if (Build.VERSION.SDK_INT >= 26) target.hintText?.toString() else null
            if (t == hint || target.isShowingHintTextCompat()) "" else t
        } else ""
        val newText = if (current.isEmpty()) text else "$current $text"
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
        }
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun AccessibilityNodeInfo.isShowingHintTextCompat(): Boolean =
        Build.VERSION.SDK_INT >= 26 && isShowingHintText

    fun typeText(text: String, append: Boolean = true) = setText(null, text, append)

    fun clearText(): Boolean = setText(null, "", false)

    fun setTextById(id: Int, text: String): Boolean {
        val e = lastElements.firstOrNull { it.id == id } ?: return false
        if (!e.editable) {
            clickElement(e)
            waitIdle(150, 700)
            return typeText(text, false)
        }
        return setText(e.node, text, false)
    }

    /**
     * Valide le champ en cours (touche Entrée / Envoyer du clavier). [canSend] : sans touche Entrée, toucher aussi un bouton
     * « Envoyer » visible (jamais pour l'IA tant que l'utilisateur n'a pas dit oui).
     */
    fun pressEnter(canSend: Boolean = true): Boolean {
        val f = focusedEditable()
        if (Build.VERSION.SDK_INT >= 30 && f != null) {
            if (f.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) return true
        }
        return (canSend && (clickByText("envoyer") || clickByText("send"))) || clickByText("rechercher")
    }

    fun toggleById(id: Int): Boolean = clickById(id)

    // ---------------------------------------------------------------- capture d'écran (mode IA)

    /** Capture d'écran en JPEG réduit (Android 11+). Renvoie null si indisponible. */
    fun captureJpeg(maxSide: Int = 1024, quality: Int = 60): ByteArray? {
        if (Build.VERSION.SDK_INT < 30) return null
        hideLabels()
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

    // ---------------------------------------------------------------- numéros à l'écran

    /** Affiche un numéro sur chaque élément cliquable. On dit ensuite « appuie sur 12 ». */
    fun showLabels(): Int {
        val els = collectElements().filter { (it.clickable || it.editable) && it.pkg != packageName }
        main.post {
            hideLabelsNow()
            val wm = getSystemService(WINDOW_SERVICE) as WindowManager
            val frame = FrameLayout(this)
            for (e in els) {
                val tv = TextView(this).apply {
                    text = e.id.toString()
                    setTextColor(Color.WHITE)
                    textSize = 13f
                    setBackgroundColor(Color.argb(220, 230, 20, 90))
                    setPadding(6, 1, 6, 1)
                }
                val lp = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT
                )
                lp.leftMargin = e.bounds.left.coerceAtLeast(0)
                lp.topMargin = e.bounds.top.coerceAtLeast(0)
                frame.addView(tv, lp)
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            )
            params.gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= 28) {
                params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            try {
                wm.addView(frame, params)
                labelsOverlay = frame
            } catch (_: Exception) {
            }
        }
        // Les numéros disparaissent tout seuls après 20 secondes.
        main.postDelayed({ hideLabelsNow() }, 20_000)
        return els.size
    }

    val labelsShown: Boolean get() = labelsOverlay != null

    fun hideLabels() {
        main.post { hideLabelsNow() }
    }

    private fun hideLabelsNow() {
        labelsOverlay?.let {
            try {
                (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it)
            } catch (_: Exception) {
            }
        }
        labelsOverlay = null
    }

    // ------------------------------------------------------------------ « Montre-moi comment » : cercle autour de l'élément à toucher

    private var highlightOverlay: View? = null

    /** Entoure [r] (coordonnées écran) d'un anneau animé, sans bloquer les appuis. */
    fun showHighlight(r: Rect) {
        main.post {
            hideHighlightNow()
            val wm = getSystemService(WINDOW_SERVICE) as WindowManager
            val d = resources.displayMetrics.density
            val v = object : View(this) {
                private val ring = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    style = android.graphics.Paint.Style.STROKE; strokeWidth = 4 * d; color = Color.rgb(34, 211, 238)
                }
                private val glow = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(50, 34, 211, 238) }
                private val start = SystemClock.uptimeMillis()
                override fun onDraw(c: android.graphics.Canvas) {
                    val loc = IntArray(2); getLocationOnScreen(loc)
                    val t = ((SystemClock.uptimeMillis() - start) % 1200) / 1200f
                    val grow = 6 * d + 8 * d * kotlin.math.sin(t * Math.PI).toFloat()
                    val rf = android.graphics.RectF(r.left - loc[0] - grow, r.top - loc[1] - grow, r.right - loc[0] + grow, r.bottom - loc[1] + grow)
                    c.drawRoundRect(rf, 16 * d, 16 * d, glow)
                    c.drawRoundRect(rf, 16 * d, 16 * d, ring)
                    postInvalidateOnAnimation()
                }
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            )
            params.gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= 28) params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            try {
                wm.addView(v, params); highlightOverlay = v
            } catch (_: Exception) {
            }
        }
    }

    fun hideHighlight() = main.post { hideHighlightNow() }

    private fun hideHighlightNow() {
        highlightOverlay?.let { try { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) } catch (_: Exception) {} }
        highlightOverlay = null
    }

    private var pill: View? = null

    /** Petit bouton en haut de l'écran, par-dessus l'appli en cours (« Daniel te regarde : c'est fini »). */
    fun showPill(text: String, onTap: () -> Unit) {
        main.post {
            hidePillNow()
            val d = resources.displayMetrics.density
            fun dp(v: Int) = (v * d).toInt()
            val v = android.widget.Button(this).apply {
                this.text = text; isAllCaps = false; textSize = 15f; setTextColor(Color.WHITE); stateListAnimator = null
                setPadding(dp(18), dp(10), dp(18), dp(10)); minHeight = dp(48); minimumHeight = dp(48)
                setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_check, 0, 0, 0)
                compoundDrawableTintList = android.content.res.ColorStateList.valueOf(Color.WHITE); compoundDrawablePadding = dp(8)
                background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 24 * d; setColor(DanielScreen.NAVY); setStroke(dp(2), DanielScreen.CYAN) }
                filterTouchesWhenObscured = true
                setOnClickListener { hidePillNow(); onTap() }
            }
            val p = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = dp(56); title = "Daniel" }
            try {
                (getSystemService(WINDOW_SERVICE) as WindowManager).addView(v, p); pill = v
            } catch (_: Exception) {
            }
        }
    }

    fun hidePill() = main.post { hidePillNow() }

    private fun hidePillNow() {
        pill?.let { try { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) } catch (_: Exception) {} }
        pill = null
    }
}
