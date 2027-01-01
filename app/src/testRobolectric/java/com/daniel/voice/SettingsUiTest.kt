package com.daniel.voice

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.DialogInterface
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import android.content.ClipData
import android.content.ClipboardManager
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** Les paramètres : la clé Gemini, la voix, la vie privée. Google n'est jamais contacté. */
@RunWith(RobolectricTestRunner::class)
class SettingsUiTest : Screens() {

    private val key = "AQ." + "a1B2c3D4e5".repeat(4)
    private fun clip(t: String) = app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", t))

    @Before fun setUp() { prefs.accessConsent = true; GeminiKey.check = { GeminiKey.interpret(200, "") } }
    @After fun tearDown() { GeminiKey.check = GeminiKey::test }

    @Test
    fun aCopiedKeyIsCheckedAndKept() {
        val a = launch(SettingsActivity::class.java, SettingsActivity.gemini(app))
        assertTrue("les étapes sont ouvertes", GeminiKey.PRIVACY.all { it in a.texts() })
        assertNull("sans clé, rien à vérifier", a.tagged<View>("param_verifier")!!.takeIf { it.isShown })
        a.touch("param_coller"); assertEquals("", prefs.apiKey)
        clip("  $key \n"); a.touch("param_coller")
        assertEquals(key, prefs.apiKey)
        repeat(100) { if (!a.texts().any { it.startsWith("Clé valide") }) { Thread.sleep(10); idle(20) } }
        assertTrue(a.texts().any { it.startsWith("Clé valide") })
        assertEquals("Prête", a.tagged<TextView>("param:ia")!!.text.toString())
        a.touch("param:ia_active"); assertFalse(AiRouter.ready(app)); assertEquals("En pause", a.tagged<TextView>("param:ia")!!.text.toString())
    }

    /** La clé change pendant la vérification : rien ne reste écrit sur l'ancienne. */
    @Test
    fun changingTheKeyClearsTheOldResult() {
        val wait = java.util.concurrent.CountDownLatch(1)
        GeminiKey.check = { wait.await(); GeminiKey.interpret(200, "") }
        prefs.apiKey = key
        val a = launch(SettingsActivity::class.java)
        a.touch("param_verifier"); assertTrue(a.texts().any { it.startsWith("Je vérifie la clé") })
        a.tagged<EditText>("param:cle")!!.setText("$key-2"); idle()
        wait.countDown(); Thread.sleep(50); idle()
        assertFalse(a.tagged<View>("param_cle_etat")!!.isShown)
    }

    @Test
    fun choicesAreKept() {
        val a = launch(SettingsActivity::class.java)
        a.touch("param:voix"); assertFalse(prefs.speakReplies)
        a.touch("param:image"); assertFalse(prefs.aiUseScreenshots)
        a.tagged<EditText>("param:sensible")!!.setText("ma mutuelle, journal"); assertTrue(AiRouter.isSensitive(app, "ouvrir mon journal"))
        RouteBook(app).keep("envoyer un dessin à Paul", listOf(GuideStep(Act.TAP, listOf("Joindre")), GuideStep(Act.END)))
        a.touch("param:oublier"); assertTrue(RouteBook(app).all().isEmpty())
        assertEquals("Guidoigt ${BuildConfig.VERSION_NAME}", a.tagged<TextView>("param:version")!!.text.toString())
        assertEquals("l'accord se retire dans l'édition Google Play", Edition.PLAY, a.tagged<View>("param:retirer") != null)
    }

    @Test
    fun aKeyOfAnotherServiceIsNotTaken() {
        val a = launch(SettingsActivity::class.java)
        clip("sk-" + "a".repeat(40)); a.touch("param_coller")
        assertEquals("", prefs.apiKey)
        assertTrue(org.robolectric.shadows.ShadowToast.getTextOfLatestToast().contains("seulement Gemini"))
    }
}
