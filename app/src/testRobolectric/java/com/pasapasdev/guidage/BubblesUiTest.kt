package com.pasapasdev.guidage

import android.app.Activity
import android.speech.RecognizerIntent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

/** Les bulles d'aide, sur les vrais écrans : elles montrent chaque bouton, se lisent à voix haute, se ferment et ne reviennent pas. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w360dp-h720dp-xhdpi")
class BubblesUiTest : Screens() {

    private val said = CopyOnWriteArrayList<String>()

    @Before fun setUp() {
        prefs.accessConsent = true; prefs.lastUpdateCheck = System.currentTimeMillis()
        FakeApps(app).dictation()
        Say.heard = { said.add(it) }
    }

    @After fun quiet() { Say.heard = null; Gestures.seen = null; IncludedAi.address = BuildConfig.RELAY_URL }

    private val Activity.bubble get() = Bubbles.current(this)
    private fun Activity.say() = bubble?.text

    private fun Bubbles.finger(x: Float, y: Float): Boolean = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, x, y, 0).let { e -> dispatchTouchEvent(e).also { e.recycle() } }

    /** Chaque bulle de chaque visite montre quelque chose de visible sur son écran. */
    @Test
    fun everyBubbleHasItsButton() {
        fun check(tour: Tour, a: Activity) {
            val root = a.findViewById<ViewGroup>(android.R.id.content)
            for (s in tour.steps) if (s.anchor != null) assertNotNull("${tour.key} : rien ne s'appelle ${s.anchor}", Bubbles.find(root, s.anchor))
        }
        check(Tour.WHOLE, launch(MainActivity::class.java))
        check(Tour.ANSWERS, launch(AnswerActivity::class.java))
        check(Tour.KNACKS, launch(KnacksActivity::class.java))
        check(Tour.REFLEXES, launch(AutomationsActivity::class.java))
        check(Tour.DRAFT, launch(ReflexActivity::class.java, ReflexActivity.said(app, "Quand la batterie est pleine, préviens-moi")))
        check(Tour.SETTINGS, launch(SettingsActivity::class.java))
        check(Tour.ADD_AI, launch(AiSetupActivity::class.java, AiSetupActivity.ownKey(app)))
        IncludedAi.address = "https://relais.test"; check(Tour.INCLUDED_AI, launch(AiSetupActivity::class.java))
        check(Tour.HELP, launch(HelpActivity::class.java))
        Gestures.seen = Gestures.Seen(emptyList(), false)
        check(Tour.NAMING, launch(KnacksActivity::class.java))
        Gestures.seen = null
        Knacks(app).keep("écrire à Marie", listOf(TaskStep(TaskStep.Kind.TAP, "Marie")))
        check(Tour.REDO, launch(KnacksActivity::class.java))
        // « Comment envoyer une photo sur WhatsApp ? », sans IA : la réponse écrite, et le bouton qui montre
        FakeApps(app).install("WhatsApp", "com.whatsapp")
        check(Tour.ANSWER, launch(AnswerActivity::class.java, AnswerActivity.intent(app, "comment envoyer une photo sur WhatsApp")))
    }

    /** La première fois, la visite s'ouvre seule, avance bouton par bouton, et ne revient que si on la demande. */
    @Test
    fun theFirstVisitWalksThroughTheHome() {
        prefs.setSeen(Tour.HOME.key, false)
        val a = launch(MainActivity::class.java); controller<MainActivity>().windowFocusChanged(true); idle(1500)
        val steps = Tour.HOME.steps
        for ((i, s) in steps.withIndex()) {
            assertEquals(s.text, a.say())
            assertEquals("lu à voix haute", s.text, said.last())
            assertTrue("${i + 1} sur ${steps.size}" in a.texts())
            assertEquals("« Passer » n'a plus de sens à la dernière", i < steps.size - 1, a.tagged<View>("bulles:passer")!!.isShown)
            a.touch("bulles:suivant")
        }
        assertNull(a.bubble); assertTrue(prefs.seen("accueil"))
        controller<MainActivity>().pause().resume(); idle(1500); assertNull("elle ne revient pas", a.bubble)
        a.touch("aide"); assertNotNull(a.bubble)
        assertTrue("à la demande, toute la page est expliquée", "1 sur ${Tour.WHOLE.steps.size}" in a.texts())
        a.touch("bulles:passer"); assertNull(a.bubble)
    }

    /** Le reste de l'accueil attend quelques heures : trop de choses à la fois ne se retiennent pas. */
    @Test
    fun theRestComesLater() {
        prefs.setSeen(Tour.MORE.key, false)
        app.getSharedPreferences("guidage", 0).edit().putLong("bulles_accueil", System.currentTimeMillis() - 4 * 3_600_000L).commit()
        val a = launch(MainActivity::class.java); controller<MainActivity>().windowFocusChanged(true); idle(1500)
        assertEquals(Tour.MORE.steps.first().text, a.say())
    }

    /** Un doigt à côté ne ferme rien ; sur le bouton entouré, il le touche vraiment. */
    @Test
    fun aStrayFingerChangesNothing() {
        val a = launch(AnswerActivity::class.java)
        assertTrue(Bubbles.show(a, Tour.ANSWERS)); idle()
        assertFalse("une visite à la fois", Bubbles.show(a, Tour.ANSWERS))
        val b = a.bubble!!
        assertTrue("avalé", b.finger(2f, b.height - 2f)); idle(); assertNotNull(a.bubble)
        val mic = a.tagged<View>("question:micro")!!
        val at = IntArray(2).also { mic.getLocationInWindow(it) }; val from = IntArray(2).also { b.getLocationInWindow(it) }
        assertFalse("rendu au bouton", b.finger(at[0] - from[0] + mic.width / 2f, at[1] - from[1] + mic.height / 2f)); idle()
        assertNull(a.bubble)
        // Le même doigt, posé sur l'écran entier : le micro s'ouvre vraiment
        Bubbles.show(a, Tour.ANSWERS); idle(); started()
        mic.getLocationInWindow(at)
        for (act in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) MotionEvent.obtain(0, 50, act, at[0] + mic.width / 2f, at[1] + mic.height / 2f, 0).let { e -> a.window.decorView.dispatchTouchEvent(e); e.recycle() }
        idle(); assertNull(a.bubble); assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, started().single().action)
    }

    /** L'écran se reconstruit pendant qu'une bulle est lue : la voix s'arrête avec elle. */
    @Test
    fun theVoiceStopsWithTheBubble() {
        val a = launch(SettingsActivity::class.java); Bubbles.show(a, Tour.SETTINGS); idle(); assertTrue(Speaker.talking)
        a.setContentView(View(a)); idle(); assertFalse(Speaker.talking)
    }

    /** Pendant la visite, TalkBack ne lit que la bulle ; ensuite l'écran redevient lisible. */
    @Test
    fun talkBackReadsOnlyTheBubble() {
        val a = launch(SettingsActivity::class.java)
        val page = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        Bubbles.show(a, Tour.SETTINGS); idle()
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS, page.importantForAccessibility)
        a.bubble!!.close(); idle()
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO, page.importantForAccessibility)
    }

    /** En grandes lettres sur un petit téléphone, la bulle tient dans l'écran et ne cache jamais ce qu'elle montre. */
    @Test @Config(qualifiers = "fr-rFR-w320dp-h568dp-xhdpi", fontScale = 1.3f)
    fun theBubbleNeverHidesItsButton() {
        prefs.bigLetters = true
        for ((cls, tour) in listOf(MainActivity::class.java to Tour.WHOLE, SettingsActivity::class.java to Tour.SETTINGS, AnswerActivity::class.java to Tour.ANSWERS, HelpActivity::class.java to Tour.HELP)) {
            val a = launch(cls); Bubbles.show(a, tour); idle()
            while (a.bubble != null) {
                val b = a.bubble!!
                val box = b.getChildAt(0)
                assertTrue("${tour.key} : la bulle sort de l'écran (« ${b.text} »)", box.top >= 0 && box.bottom <= b.height)
                for (t in listOf("bulles:suivant", "bulles:texte")) a.tagged<TextView>(t)!!.let { v -> assertTrue("${tour.key} : « ${v.text} » est coupé", v.layout.height <= v.height - v.paddingTop - v.paddingBottom) }
                val s = tour.steps.first { it.text == b.text }
                val root = a.findViewById<ViewGroup>(android.R.id.content)
                val v = Bubbles.find(root, s.anchor!!)!!
                val at = IntArray(2).also { v.getLocationInWindow(it) }; val from = IntArray(2).also { b.getLocationInWindow(it) }
                val top = at[1] - from[1]; val bottom = top + v.height
                // Une carte plus haute que l'écran ne peut pas être montrée en entier
                if (v.height + box.height < b.height * 0.9) assertTrue("${tour.key} : « ${b.text} » cache ${s.anchor}", box.top >= bottom || box.bottom <= top)
                a.touch("bulles:suivant")
            }
        }
    }
}
