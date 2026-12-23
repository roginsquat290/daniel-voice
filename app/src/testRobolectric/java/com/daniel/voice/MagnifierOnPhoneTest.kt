package com.daniel.voice

import android.app.Application
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/** « Cherche Marie Dupont sur Facebook » par la loupe, avec le vrai service d'accessibilité devant un faux écran Facebook. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class MagnifierOnPhoneTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private lateinit var service: ServiceController<ControlService>
    private lateinit var cp: CommandProcessor
    private val said = CopyOnWriteArrayList<String>()
    /** Gestes reçus par l'appli, dans l'ordre. */
    private val done = CopyOnWriteArrayList<String>()

    @Before
    fun setUp() {
        shadowOf(app).checkActivities(true)
        FakeApps(app).run { facebook(); chrome() }
        Prefs(app).accessConsent = true
        service = Robolectric.buildService(ControlService::class.java).create()
        ControlService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(service.get())
        assertTrue(ControlService.isRunning)
        cp = CommandProcessor(app, Prefs(app), object : CommandProcessor.Listener {
            override fun say(text: String) { said.add(text) }
            override fun status(text: String) {}
            override fun stopListening() {}
            override fun needAccessibility() { said.add("ACCESSIBILITE") }
            override fun expectFollowUp(prompt: String, handler: (String) -> Unit) { said.add(prompt) }
        })
    }

    @After
    fun tearDown() { service.destroy() }

    private var row = 0

    private fun node(label: String, pkg: String = FACEBOOK, editable: Boolean = false, clickable: Boolean = true, onClick: () -> Unit = {}): AccessibilityNodeInfo {
        val n = AccessibilityNodeInfo()
        n.packageName = pkg; n.className = if (editable) "android.widget.EditText" else "android.widget.Button"
        if (editable) n.hintText = label else n.contentDescription = label
        n.isClickable = clickable; n.isEditable = editable; n.isEnabled = true; n.isVisibleToUser = true
        val top = 100 + 120 * row++
        n.setBoundsInScreen(Rect(20, top, 600, top + 100))
        shadowOf(n).setOnPerformActionListener { action: Int, args: Bundle? ->
            when (action) {
                AccessibilityNodeInfo.ACTION_CLICK -> { done.add("touche $label"); onClick(); true }
                AccessibilityNodeInfo.ACTION_SET_TEXT -> { done.add("écrit " + args?.getCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE)); true }
                AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id -> { done.add("valide"); true }
                else -> true
            }
        }
        return n
    }

    private fun screen(vararg children: AccessibilityNodeInfo) {
        val root = AccessibilityNodeInfo()
        root.packageName = children.firstOrNull()?.packageName ?: FACEBOOK; root.isVisibleToUser = true
        root.setBoundsInScreen(Rect(0, 0, 1200, 2600))
        children.forEach { shadowOf(root).addChild(it) }
        val w = AccessibilityWindowInfo()
        shadowOf(w).setRoot(root)
        shadowOf(service.get()).setWindows(listOf(w))
    }

    /** Laisse passer le temps simulé pendant que la recherche travaille dans son fil. */
    private fun wait(maxMs: Long = 30_000, until: () -> Boolean) {
        var t = 0L
        while (t < maxMs && !until()) { ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS); Thread.sleep(12); t += 100 }
        ShadowLooper.idleMainLooper()
        assertTrue("trop long : gestes $done, dit $said", until())
    }

    @Test
    fun searchesFacebookWithItsMagnifier() {
        screen(
            node("Rechercher") { screen(node("Retour"), node("Rechercher sur Facebook", editable = true)) },
            node("Messenger"), node("Quoi de neuf ?", editable = true)
        )
        cp.handle("cherche Marie Dupont sur Facebook")
        assertEquals(FACEBOOK, shadowOf(app).nextStartedActivity?.target)
        assertTrue("la recherche tourne : « stop » doit pouvoir l'arrêter", cp.agentRunning)
        wait { !cp.agentRunning }
        assertEquals(listOf("touche Rechercher", "écrit Marie Dupont", "valide"), done)
        assertEquals(listOf("J'ai cherché « Marie Dupont » dans Facebook."), said)
        assertFalse(TaskStatus.active)
    }

    @Test
    fun withoutAMagnifierDanielSaysSoAndTouchesNothing() {
        screen(node("Accueil"), node("Message", editable = true), node("Envoyer"))
        cp.handle("cherche Marie Dupont sur Facebook")
        wait { !cp.agentRunning }
        assertTrue(done.toString(), done.isEmpty())
        assertTrue(said.single(), said.single().startsWith("J'ai ouvert Facebook, mais je ne trouve pas sa loupe."))
    }

    @Test
    fun stopCancelsTheSearch() {
        screen(node("Accueil"))
        cp.handle("cherche Marie Dupont sur Facebook")
        ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS); Thread.sleep(50)
        cp.cancelAgent()
        assertFalse(cp.agentRunning)
        screen(node("Rechercher"))
        repeat(40) { ShadowLooper.idleMainLooper(200, TimeUnit.MILLISECONDS); Thread.sleep(5) }
        assertTrue(done.toString(), done.isEmpty()); assertTrue(said.toString(), said.isEmpty())
    }

    @Test
    fun aNewRequestReplacesTheSearch() {
        screen(node("Accueil"))
        cp.handle("cherche Marie Dupont sur Facebook")
        assertTrue(cp.agentRunning)
        cp.handle("quelle heure est-il")
        assertFalse(cp.agentRunning)
    }

    /** « ouvre la photo » : celle de l'écran avant l'appli Galerie. */
    @Test
    fun theItemOnScreenComesBeforeTheApp() {
        FakeApps(app).install("Galerie", "com.miui.gallery", system = true)
        screen(node("Photo"), node("Commenter"))
        cp.handle("ouvre la photo")
        assertEquals(listOf("touche Photo"), done)
        assertEquals(null, shadowOf(app).nextStartedActivity)
        screen(node("Commenter"))
        cp.handle("ouvre la photo")
        assertEquals("com.miui.gallery", shadowOf(app).nextStartedActivity?.target)
    }

    /** Un bouton de l'écran porte exactement le nom dit : c'est lui que l'utilisateur désigne. */
    @Test
    fun aNameWrittenOnAButtonTouchesIt() {
        screen(node("Facebook", pkg = "android"), node("Copier le lien", pkg = "android"))
        cp.handle("Facebook")
        assertEquals(listOf("touche Facebook"), done)
        assertEquals(null, shadowOf(app).nextStartedActivity)
        screen(node("Accueil", pkg = "android"))
        cp.handle("Facebook")
        assertEquals(FACEBOOK, shadowOf(app).nextStartedActivity?.target)
    }
}
