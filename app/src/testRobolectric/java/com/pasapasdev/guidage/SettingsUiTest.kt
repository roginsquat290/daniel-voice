package com.pasapasdev.guidage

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
    @After fun tearDown() { GeminiKey.check = GeminiKey::test; IncludedAi.address = BuildConfig.RELAY_URL }

    @Test
    fun aCopiedKeyIsCheckedAndKept() {
        val a = launch(AiSetupActivity::class.java)
        assertTrue("ce que deviennent la clé et les questions se lit d'abord", GeminiKey.PRIVACY.all { it in a.texts() })
        a.touch("ia:coller"); assertEquals("", prefs.apiKey)
        clip("  $key \n"); a.touch("ia:coller")
        assertEquals(key, prefs.apiKey)
        a.waitFor("Clé valide")
        assertTrue("il ne reste qu'à continuer", a.tagged<View>("ia:continuer")!!.isShown && !a.tagged<View>("ia:commencer")!!.isShown)
        a.touch("ia:continuer"); assertTrue(a.isFinishing)
    }

    private fun Activity.waitFor(start: String) {
        repeat(100) { if (texts().none { it.startsWith(start) }) { Thread.sleep(10); idle(20) } }
        assertTrue("$start… ${texts()}", texts().any { it.startsWith(start) })
    }

    /** Parti chez Google avec « Commencer » : au retour, la clé copiée est prise sans poser de question. */
    @Test
    fun theKeyIsTakenOnTheWayBack() {
        val a = launch(AiSetupActivity::class.java)
        val c = controller<AiSetupActivity>()
        fun trip(copied: String?) {
            a.touch("ia:commencer"); assertEquals(GeminiKey.URL, started().first().dataString)
            c.windowFocusChanged(false).pause().stop()
            copied?.let { clip(it) }
            c.restart().resume(); c.windowFocusChanged(true); idle()
        }
        trip(null); a.waitFor("Je n'ai pas trouvé de clé copiée"); assertEquals("", prefs.apiKey)
        trip(key); assertEquals(key, prefs.apiKey); assertNull(dialog())
        a.waitFor("Clé valide")
    }

    /** Une clé copiée avant d'ouvrir la page : elle n'est prise qu'après un « oui ». */
    @Test
    fun aKeyFoundByChanceIsOffered() {
        clip(key)
        val a = launch(AiSetupActivity::class.java); controller<AiSetupActivity>().windowFocusChanged(true); idle()
        assertEquals("", prefs.apiKey); dialog()!!.yes()
        assertEquals(key, prefs.apiKey); a.waitFor("Clé valide")
    }

    @Test
    fun theSettingsSayWhereGeminiIs() {
        val a = launch(SettingsActivity::class.java)
        assertTrue(a.tagged<TextView>("param:ia")!!.text.startsWith("Pas encore ajoutée"))
        a.touch("param:ajouter_ia"); assertEquals(AiSetupActivity::class.java.name, started().single().component!!.className)
        prefs.apiKey = key; controller<SettingsActivity>().pause().resume(); idle()
        assertEquals("Prête", a.tagged<TextView>("param:ia")!!.text.toString())
        a.touch("param:ia_active"); assertFalse(AiRouter.ready(app)); assertEquals("En pause", a.tagged<TextView>("param:ia")!!.text.toString())
    }

    /** L'IA incluse : on lit par où passent les demandes, on dit oui, et c'est prêt. */
    @Test
    fun theIncludedAiNeedsOneYes() {
        IncludedAi.address = "https://relais.test"
        val s = launch(SettingsActivity::class.java); assertEquals("Ajouter l'IA", s.tagged<TextView>("param:ajouter_ia")!!.text.toString())
        clip(key)
        val a = launch(AiSetupActivity::class.java); controller<AiSetupActivity>().windowFocusChanged(true); idle()
        assertNull("une clé copiée n'a rien à faire sur cette page", dialog())
        assertTrue("${a.texts()}", (IncludedAi.PRIVACY + IncludedAi.needs).all { it in a.texts() }); assertNotNull(a.tagged<View>("politique")); assertFalse(AiRouter.ready(app))
        a.touch("ia:incluse"); assertTrue(AiRouter.ready(app)); assertEquals("C'est prêt. Pose-moi toutes tes questions.", a.tagged<TextView>("ia:etat")!!.text.toString())
        assertTrue("il ne reste qu'à continuer", a.tagged<View>("ia:continuer")!!.isShown && !a.tagged<View>("ia:incluse")!!.isShown)
        assertTrue("changer d'avis se fait ici aussi", a.tagged<View>("ia:arreter")!!.isShown && a.tagged<View>("ia:changer")!!.isShown)
        a.touch("ia:continuer"); assertTrue(a.isFinishing)
    }

    /** Ensuite : sa propre clé, gratuite, reste possible ; l'effacer ramène à l'IA incluse ; et tout peut s'arrêter. */
    @Test
    fun theOwnKeyStaysPossible() {
        IncludedAi.address = "https://relais.test"; IncludedAi.accept(prefs)
        val s = launch(SettingsActivity::class.java); assertEquals("Prête", s.tagged<TextView>("param:ia")!!.text.toString())
        val a = launch(AiSetupActivity::class.java); assertTrue(a.tagged<View>("ia:continuer")!!.isShown)
        a.touch("ia:changer"); assertTrue(a.isFinishing)
        val own = launch(AiSetupActivity::class.java, started().last()); assertNotNull(own.tagged<View>("ia:commencer")); assertNull(own.tagged<View>("ia:incluse"))
        clip(key); own.touch("ia:coller"); own.waitFor("Clé valide"); assertEquals(key, prefs.apiKey)
        assertEquals("Prête, avec ta clé", launch(SettingsActivity::class.java).tagged<TextView>("param:ia")!!.text.toString())
        own.touch("ia:effacer"); assertEquals("", prefs.apiKey); assertTrue("l'IA incluse reprend", AiRouter.ready(app))
        own.touch("ia:arreter"); assertFalse(AiRouter.ready(app)); assertTrue(own.tagged<View>("ia:incluse")!!.isShown)
    }

    /** La clé change pendant la vérification : rien ne reste écrit sur l'ancienne. */
    @Test
    fun changingTheKeyClearsTheOldResult() {
        val wait = java.util.concurrent.CountDownLatch(1)
        GeminiKey.check = { wait.await(); GeminiKey.interpret(200, "") }
        prefs.apiKey = key
        val a = launch(AiSetupActivity::class.java)
        a.touch("ia:verifier"); assertTrue(a.texts().any { it.startsWith("Je vérifie la clé") })
        a.tagged<EditText>("ia:cle")!!.setText("$key-2"); idle()
        wait.countDown(); Thread.sleep(50); idle()
        assertFalse(a.tagged<View>("ia:etat")!!.isShown)
        // « Effacer ma clé » suit ce qui est écrit
        val clear = a.tagged<View>("ia:effacer")!!.parent as View
        a.tagged<EditText>("ia:cle")!!.setText(""); idle(); assertEquals(View.GONE, clear.visibility)
        a.tagged<EditText>("ia:cle")!!.setText(key); idle(); assertEquals(View.VISIBLE, clear.visibility)
    }

    @Test
    fun choicesAreKept() {
        val a = launch(SettingsActivity::class.java)
        a.touch("param:voix"); assertFalse(prefs.speakReplies)
        a.touch("param:image"); assertFalse(prefs.aiUseScreenshots)
        a.tagged<EditText>("param:sensible")!!.setText("ma mutuelle, journal"); assertTrue(AiRouter.isSensitive(app, "ouvrir mon journal"))
        RouteBook(app).keep("envoyer un dessin à Paul", listOf(GuideStep(Act.TAP, listOf("Joindre")), GuideStep(Act.END)))
        a.touch("param:oublier"); assertTrue(RouteBook(app).all().isEmpty())
        assertEquals("Guidâge ${BuildConfig.VERSION_NAME}", a.tagged<TextView>("param:version")!!.text.toString())
        assertEquals("l'accord se retire dans l'édition Google Play", Edition.PLAY, a.tagged<View>("param:retirer") != null)
    }

    @Test
    fun aKeyOfAnotherServiceIsNotTaken() {
        val a = launch(AiSetupActivity::class.java)
        clip("sk-" + "a".repeat(40)); a.touch("ia:coller")
        assertEquals("", prefs.apiKey)
        assertTrue(org.robolectric.shadows.ShadowToast.getTextOfLatestToast().contains("seulement Gemini"))
    }
}
