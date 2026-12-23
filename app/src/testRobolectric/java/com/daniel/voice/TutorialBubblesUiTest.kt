package com.daniel.voice

import android.content.Context
import android.content.Intent
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper

/** Les bulles d'aide s'affichent sur les vrais écrans, avancent, se ferment et ne reviennent pas. */
@RunWith(RobolectricTestRunner::class)
class TutorialBubblesUiTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    @Before fun reset() = Prefs(ctx).resetTours()

    private fun idle() {
        ShadowLooper.idleMainLooper(); ShadowLooper.idleMainLooper()
    }

    @Test
    fun tasksTourWalksThroughAndIsRemembered() {
        val a = Robolectric.buildActivity(TasksHubActivity::class.java, Intent(ctx, TasksHubActivity::class.java)).setup().get()
        assertTrue(TutorialBubbles.start(a, Tours.TASKS))
        idle()
        val t = TutorialBubbles.current(a)
        assertNotNull(t)
        val n = if (Edition.AUTONOMOUS_AI) 4 else 3   // l'édition play n'a pas de missions
        assertEquals("Visite guidée · 1 sur $n", t!!.shownCounter)
        assertEquals(Tours.TASKS.steps[0].text, t.shownText)
        repeat(n - 1) { t.pressNext(); idle() }
        assertEquals("Visite guidée · $n sur $n", t.shownCounter)
        t.pressNext(); idle()
        assertNull(TutorialBubbles.current(a))
        assertTrue(Prefs(ctx).isTourSeen("taches"))
        assertFalse(Tutorial.shouldAutoStart(Tours.TASKS, Prefs(ctx)))
    }

    @Test
    fun touchOutsideClosesAndMarksSeen() {
        val a = Robolectric.buildActivity(MaintenanceActivity::class.java, Intent(ctx, MaintenanceActivity::class.java)).setup().get()
        assertTrue(TutorialBubbles.start(a, Tours.MAINTENANCE))
        idle()
        val t = TutorialBubbles.current(a)!!
        // Un seul écran de visite à la fois
        assertFalse(TutorialBubbles.start(a, Tours.MAINTENANCE))
        val down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 1f, 1f, 0)
        t.dispatchTouchEvent(down)
        down.recycle()
        idle()
        assertNull(TutorialBubbles.current(a))
        assertTrue(Prefs(ctx).isTourSeen("entretien"))
        // L'écran redevient lisible par TalkBack
        val content = a.findViewById<ViewGroup>(android.R.id.content)
        assertEquals(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_AUTO, content.getChildAt(0).importantForAccessibility)
    }

    @Test
    fun skipOnHomeAndSettingsResetBringsThemBack() {
        val a = Robolectric.buildActivity(MainActivity::class.java, Intent(ctx, MainActivity::class.java)).setup().get()
        assertTrue(TutorialBubbles.start(a, Tours.HOME))
        idle()
        TutorialBubbles.current(a)!!.pressSkip(); idle()
        assertTrue(Prefs(ctx).isTourSeen("accueil"))
        Prefs(ctx).resetTours()
        assertTrue(Tutorial.shouldAutoStart(Tours.HOME, Prefs(ctx)))
    }

    @Test
    fun everyScreenAnchorsExist() {
        fun anchors(a: android.app.Activity, tour: Tutorial.Tour) {
            val root = a.findViewById<ViewGroup>(android.R.id.content)
            tour.steps.forEach { s ->
                assertNotNull("${tour.key} : ancre absente ${s.anchor}", s.anchor?.let { TutorialBubbles.findAnchor(root, it) })
            }
        }
        anchors(Robolectric.buildActivity(TasksHubActivity::class.java).setup().get(), Tours.TASKS)
        anchors(Robolectric.buildActivity(MaintenanceActivity::class.java).setup().get(), Tours.MAINTENANCE)
        anchors(Robolectric.buildActivity(MissionsActivity::class.java).setup().get(), Tours.MISSIONS)
        anchors(Robolectric.buildActivity(SettingsActivity::class.java).setup().get(), Tours.SETTINGS)
        anchors(Robolectric.buildActivity(MainActivity::class.java).setup().get(), Tours.HOME)
    }
}
