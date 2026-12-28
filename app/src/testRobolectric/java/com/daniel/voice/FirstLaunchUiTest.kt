package com.daniel.voice

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import java.util.concurrent.TimeUnit

/** Premier lancement : un résultat en un toucher sans rien régler, puis une étape à la fois. */
@RunWith(RobolectricTestRunner::class)
class FirstLaunchUiTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var c: ActivityController<MainActivity>

    /** Édition Google Play : accords déjà donnés ([ConsentActivity] a son propre test). */
    @Before fun setUp() { Prefs(app).micConsent = true; Prefs(app).accessConsent = true }

    @After fun tearDown() { c.pause().stop().destroy(); ControlService::class.java.declaredFields.firstOrNull { it.name == "instance" }?.let { it.isAccessible = true; it.set(null, null) } }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun home(): Activity { c = Robolectric.buildActivity(MainActivity::class.java); c.setup(); idle(); return c.get() }
    private fun <T : View> Activity.tagged(tag: String): T = window.decorView.findViewWithTag(tag)
    private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    private fun Activity.card() = views(tagged("accueil_etape")).filterIsInstance<TextView>().filter { it.visibility == View.VISIBLE }.map { it.text.toString() }
    private fun Activity.press(label: String) = views(window.decorView).first { it is TextView && it.isShown && it.text.toString() == label }.performClick()
    private fun started() = generateSequence { shadowOf(app).nextStartedService }.mapNotNull { it.action }.toList()

    @Test
    fun examplesComeFirstAndNeedNothing() {
        val a = home()
        val tries: View = a.tagged("accueil_essais"); val page = tries.parent as ViewGroup
        assertTrue("les exemples sont au-dessus des réglages", page.indexOfChild(tries) < page.indexOfChild(a.tagged("accueil_etape")))
        assertFalse("un seul bouton bleu", a.tagged<View>("accueil_demarrer").isShown)
        assertEquals("Étape 1 sur 5 : le micro", a.card().first())
        a.tagged<View>("accueil_arnaque").performClick()
        assertEquals(ScamActivity::class.java.name, shadowOf(app).nextStartedActivity.component!!.className)
        a.tagged<View>("accueil_numero").performClick()
        assertEquals(AnswerActivity::class.java.name, shadowOf(app).nextStartedActivity.component!!.className)
        a.tagged<View>("accueil_capture").performClick(); idle()
        assertEquals(AnswerActivity::class.java.name, shadowOf(app).nextStartedActivity.component!!.className)
        a.tagged<View>("accueil_exemple").performClick(); idle()
        assertTrue(shadowOf(app).nextStartedActivity.dataString!!.contains("youtube.com/results"))
        assertEquals("rien ne se met à l'écoute", emptyList<String>(), started())
    }

    @Test
    fun oneStepAtATime() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
        val a = home()
        assertEquals("Étape 2 sur 5 : le contrôle de l'écran (accessibilité)", a.card().first())
        assertTrue("Daniel peut démarrer sans", "Plus tard, démarrer Daniel sans" in a.card())
        a.press("Plus tard, démarrer Daniel sans"); idle()
        assertEquals(listOf(VoiceService.ACTION_START), started())
    }

    /** Toucher « Parler à Daniel » demande le micro, puis écoute dès qu'il est accordé. */
    @Test
    fun talkingStartsRightAfterTheMicrophoneIsGranted() {
        val a = home()
        a.tagged<View>("accueil_parler").performClick()
        assertEquals(emptyList<String>(), started())
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        a.onRequestPermissionsResult(DanielScreen.REQ_MIC, arrayOf(Manifest.permission.RECORD_AUDIO), intArrayOf(0)); idle()
        assertEquals(listOf(VoiceService.ACTION_LISTEN_NOW), started())
        a.onRequestPermissionsResult(DanielScreen.REQ_MIC, arrayOf(Manifest.permission.RECORD_AUDIO), intArrayOf(0)); idle()
        assertEquals("une seule fois", emptyList<String>(), started())
    }

    /** Après deux refus, Android ne pose plus la question : le bouton mène là où le micro s'autorise encore, au lieu de ne rien faire. */
    @Test
    fun aMicrophoneRefusedTwiceStillHasAWayIn() {
        val a = home(); shadowOf(app).clearNextStartedActivities()
        val mic = Manifest.permission.RECORD_AUDIO
        fun askThenRefuse(seconds: Long, mayAskAgain: Boolean): Intent? {
            a.tagged<View>("accueil_parler").performClick()
            shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(mic, mayAskAgain)
            shadowOf(Looper.getMainLooper()).idleFor(seconds, TimeUnit.SECONDS)
            a.onRequestPermissionsResult(DanielScreen.REQ_MIC, arrayOf(mic), intArrayOf(PackageManager.PERMISSION_DENIED)); idle()
            // La question d'Android est elle-même un écran
            return generateSequence { shadowOf(app).nextStartedActivity }.toList().firstOrNull { it.action != "android.content.pm.action.REQUEST_PERMISSIONS" }
        }
        assertNull("premier refus : on n'insiste pas", askThenRefuse(3, true))
        assertNull("deuxième refus : non plus", askThenRefuse(3, false))
        assertEquals(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, askThenRefuse(0, false)?.action)
        assertTrue(org.robolectric.shadows.ShadowToast.getTextOfLatestToast().contains("Touche « Autorisations »"))
    }
}
