package com.daniel.voice

import android.app.Application
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inspector.WindowInspector
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/**
 * Un téléphone d'essai : l'agent, le service d'accessibilité et le journal sont les vrais, les écrans sont faux et l'IA est
 * remplacée par un scénario. Ce qui compte : les gestes que l'appli reçoit, et quand.
 */
abstract class AgentOnFakePhone {

    protected val app: Application get() = ApplicationProvider.getApplicationContext()
    protected lateinit var service: ServiceController<ControlService>
    protected lateinit var cp: CommandProcessor
    protected val said = CopyOnWriteArrayList<String>()
    protected val asked = CopyOnWriteArrayList<Questions.Question>()
    /** Gestes reçus par l'appli, dans l'ordre. */
    protected val done = CopyOnWriteArrayList<String>()
    /** Ce que l'IA a reçu à chaque étape. */
    protected val seen = CopyOnWriteArrayList<String>()

    @Before
    fun setUp() {
        FakeApps(app).run { install("WhatsApp", WHATSAPP); install("Amazon", AMAZON); chrome() }
        Prefs(app).apply { apiKey = "cle-de-test"; aiEnabled = true; aiUseScreenshots = false; accessConsent = true; micConsent = true }
        service = Robolectric.buildService(ControlService::class.java).create()
        ControlService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(service.get())
        cp = CommandProcessor(app, Prefs(app), object : CommandProcessor.Listener {
            override fun say(text: String) { said.add(text) }
            override fun status(text: String) {}
            override fun stopListening() {}
            override fun needAccessibility() { said.add("ACCESSIBILITE") }
            override fun expectFollowUp(prompt: String, handler: (String) -> Unit) { said.add(prompt) }
            override fun ask(q: Questions.Question) { asked.add(q) }
        })
    }

    @After
    fun tearDown() {
        cp.cancelAgent()
        Questions.current?.let { Questions.close(it.id) }
        until("fin de la tâche") { !cp.agent.running }
        service.destroy()
    }

    // ------------------------------------------------------------------ faux écran

    private var row = 0

    protected fun node(label: String, pkg: String, editable: Boolean, clickable: Boolean, onClick: () -> Unit = {}): AccessibilityNodeInfo {
        val n = AccessibilityNodeInfo()
        n.packageName = pkg; n.className = if (editable) "android.widget.EditText" else if (clickable) "android.widget.Button" else "android.widget.TextView"
        if (editable) n.hintText = label else if (clickable) n.contentDescription = label else n.text = label
        n.isClickable = clickable; n.isEditable = editable; n.isFocused = editable; n.isEnabled = true; n.isVisibleToUser = true
        val top = 100 + 120 * row++
        n.setBoundsInScreen(Rect(20, top, 600, top + 100))
        shadowOf(n).setOnPerformActionListener { action: Int, args: Bundle? ->
            when (action) {
                AccessibilityNodeInfo.ACTION_CLICK -> { done.add("touche $label"); onClick(); true }
                AccessibilityNodeInfo.ACTION_SET_TEXT -> {
                    n.text = args?.getCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE)
                    done.add("écrit ${n.text}"); true
                }
                AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id -> { done.add("entrée"); true }
                else -> true
            }
        }
        return n
    }

    protected fun field(hint: String, pkg: String = WHATSAPP) = node(hint, pkg, editable = true, clickable = true)
    protected fun button(label: String, pkg: String = WHATSAPP, onClick: () -> Unit = {}) = node(label, pkg, editable = false, clickable = true, onClick = onClick)
    protected fun text(label: String, pkg: String = WHATSAPP) = node(label, pkg, editable = false, clickable = false)

    protected fun screen(vararg children: AccessibilityNodeInfo) {
        val root = AccessibilityNodeInfo()
        root.packageName = children.first().packageName; root.isVisibleToUser = true
        root.setBoundsInScreen(Rect(0, 0, 1200, 2600))
        children.forEach { shadowOf(root).addChild(it) }
        val w = AccessibilityWindowInfo()
        shadowOf(w).setRoot(root)
        shadowOf(w).setType(AccessibilityWindowInfo.TYPE_APPLICATION)
        shadowOf(service.get()).setWindows(listOf(w))
    }

    protected fun chat() = screen(text("Paul Martin"), text("Tu viens ce soir ?"), field("Message"), button("Envoyer"))

    // ------------------------------------------------------------------ fausse IA

    /** Numéro de l'élément portant ce libellé dans l'écran décrit à l'IA. */
    protected fun String.id(label: String): Int = Regex("(?m)^(\\d+) \\| [^|]* \\| ${Regex.escape(label)}").find(this)?.groupValues?.get(1)?.toInt() ?: error("« $label » absent de :\n$this")

    protected fun act(vararg pairs: Pair<String, Any>) = JSONObject().apply { pairs.forEach { (k, v) -> put(k, v) } }
    protected fun step(vararg actions: JSONObject) = JSONObject().put("thought", "j'avance").put("actions", JSONArray(actions.toList())).toString()
    protected fun finish(summary: String = "C'est fini.") = JSONObject().put("thought", "fin").put("actions", JSONArray()).put("done", true).put("summary", summary).toString()

    /** Une réponse par étape ; ensuite l'IA dit que c'est fini. La relecture d'une mission répond « tout est bon ». */
    protected fun ai(vararg steps: (String) -> String) {
        var i = 0
        cp.agent.brain = { prompt ->
            if (prompt.contains("éléments (id |", ignoreCase = true)) { seen.add(prompt); steps.getOrNull(i++)?.invoke(prompt) ?: finish() }
            else """{"ok": true, "missing": "", "report": "Relu."}"""
        }
    }

    // ------------------------------------------------------------------ « montre-moi comment »

    /** Un trajet entier par demande ; ensuite l'IA dit que c'est fini. */
    protected fun routes(vararg answers: String) {
        var i = 0
        cp.agent.brain = { prompt -> seen.add(prompt); answers.getOrNull(i++) ?: route(act("do" to "end", "say" to "C'est fini.")) }
    }

    protected fun route(vararg steps: JSONObject) = JSONObject().put("route", JSONArray(steps.toList())).toString()
    protected fun tap(label: String, say: String = "") = act("do" to "tap", "on" to JSONArray(listOf(label)), "say" to say)

    /** Les fenêtres de Daniel : l'anneau et la carte. */
    protected fun windows(): List<View> = WindowInspector.getGlobalWindowViews()
    protected fun <T : View> onCard(tag: String): T? = windows().firstNotNullOfOrNull { it.findViewWithTag<T>(tag) }
    /** Toute la consigne : « En bas à droite, touche le trombone. » */
    protected fun sentence(): String = onCard<TextView>("guide:consigne")?.text?.toString().orEmpty().replace('\u00A0', ' ')
    /** La consigne sans l'endroit : « Touche le trombone. » */
    protected fun consigne(): String = plain(sentence())
    protected fun plain(said: String): String = said.replace(PLACE, "").replaceFirstChar { it.uppercaseChar() }

    protected fun event(type: Int, pkg: String = WHATSAPP, fill: AccessibilityEvent.() -> Unit = {}) =
        service.get().onAccessibilityEvent(AccessibilityEvent(type).apply { packageName = pkg; fill() })

    /** Un doigt touche l'appli : la carte de Daniel l'apprend toujours, l'appli ne le dit que si [told]. */
    protected fun touch(label: String, told: Boolean = true) {
        // Un doigt met un instant à se poser : sans cela, l'appui porterait parfois l'heure exacte de la consigne
        ShadowLooper.idleMainLooper(20, TimeUnit.MILLISECONDS)
        val t = SystemClock.uptimeMillis()
        windows().filter { it.findViewWithTag<View>("guide:consigne") != null }.forEach { it.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_OUTSIDE, 0f, 0f, 0)) }
        if (told) event(AccessibilityEvent.TYPE_VIEW_CLICKED) { contentDescription = label }
    }

    protected fun until(what: String, maxMs: Long = 60_000, ok: () -> Boolean) {
        var t = 0L
        while (t < maxMs && !ok()) { ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS); Thread.sleep(6); t += 100 }
        ShadowLooper.idleMainLooper()
        assertTrue("$what : trop long. Gestes $done, dit $said, demandé ${asked.map { it.text }}, IA ${seen.lastOrNull()}", ok())
    }

    protected fun question(n: Int = 1): Questions.Question {
        until("question $n") { asked.size >= n && Questions.current?.id == asked.last().id }
        return asked.last()
    }

    protected fun end() = until("fin") { !cp.agent.running }

    protected companion object {
        const val WHATSAPP = "com.whatsapp"
        const val AMAZON = "com.amazon.mShop.android.shopping"
        val PLACE = Regex("^(?:En (?:haut|bas)|Au milieu|À (?:gauche|droite)|Juste au-dessus)[^,«]*(?:, à (?:gauche|droite))?, ")
    }
}
