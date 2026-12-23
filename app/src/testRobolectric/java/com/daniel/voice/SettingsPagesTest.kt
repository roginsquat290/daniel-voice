package com.daniel.voice

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.Switch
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
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowToast

/** Les paramètres : un menu qui tient sur un écran, une page par sujet, et une clé Gemini qui se colle en un geste. */
@RunWith(RobolectricTestRunner::class)
class SettingsPagesTest {

    private val app: android.app.Application get() = ApplicationProvider.getApplicationContext()
    private val prefs get() = Prefs(app)
    private val screens = mutableListOf<ActivityController<out Activity>>()

    @Before fun offline() { GeminiKey.check = { GeminiKey.interpret(200, "{}") } }

    @After fun close() {
        GeminiKey.check = GeminiKey::test
        screens.forEach { try { it.pause().stop().destroy() } catch (_: Exception) {} }
        ShadowLooper.idleMainLooper()
    }

    private fun open(p: SettingsActivity.Page = SettingsActivity.Page.MENU) =
        Robolectric.buildActivity(SettingsActivity::class.java, SettingsActivity.pageIntent(app, p)).also { screens.add(it) }.setup().get()

    private fun texts(v: View): List<TextView> = (if (v is TextView) listOf(v) else emptyList()) +
        if (v is ViewGroup) (0 until v.childCount).flatMap { texts(v.getChildAt(it)) } else emptyList()
    private fun Activity.shown() = texts(window.decorView).filter { it.isShown }.joinToString("\n") { it.text }
    private fun Activity.tagged(tag: String): View? = window.decorView.findViewWithTag(tag)
    private fun Activity.touch(tag: String) { tagged(tag)!!.performClick(); ShadowLooper.idleMainLooper() }
    private fun copy(t: String) = (app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("", t))

    @Test fun eachTopicHasItsOwnPage() {
        val menu = open()
        assertTrue("le menu dit ce qui manque", menu.shown().contains("À autoriser : le micro et le contrôle de l'écran"))
        assertTrue("et reste un menu : ni champ, ni interrupteur", texts(menu.window.decorView).none { it is EditText || it is Switch })
        mapOf(
            "param_autorisations" to SettingsActivity.Page.ACCESS, "param_voix" to SettingsActivity.Page.VOICE, "param_ia" to SettingsActivity.Page.AI,
            "param_confidentialite" to SettingsActivity.Page.PRIVACY, "param_aide" to SettingsActivity.Page.HELP
        ).forEach { (tag, p) ->
            menu.touch(tag)
            val i = shadowOf(menu).nextStartedActivity
            assertEquals(SettingsActivity::class.java.name, i.component!!.className)
            val a = Robolectric.buildActivity(SettingsActivity::class.java, i).also { screens.add(it) }.setup().get()
            assertTrue("$tag ouvre « ${p.title} »", a.shown().contains(p.title))
            assertNull("pas de menu dans une page", a.tagged("param_autorisations"))
        }
        menu.touch("param_memoire")
        assertEquals(MemoryActivity::class.java.name, shadowOf(menu).nextStartedActivity.component!!.className)
        menu.touch("param_automatisations")
        assertEquals(AutomationsActivity::class.java.name, shadowOf(menu).nextStartedActivity.component!!.className)
    }

    @Test fun aNewGoogleKeyIsPastedInOneTouch() {
        val a = open(SettingsActivity.Page.AI)
        assertFalse("rien à vérifier sans clé", a.tagged("param_verifier")!!.isShown)
        copy("Rendez-vous demain à 10 heures devant la mairie"); a.touch("param_coller")
        assertEquals("", prefs.apiKey); assertTrue(ShadowToast.getTextOfLatestToast().contains("n'est pas une clé"))

        val key = "AQ." + "Ab1cD2eF3gH4iJ5kL6mN7oP8qR9sT0uV_wX-yZ1aB2cD3eF4gH5iJ"
        copy("  $key\n"); a.touch("param_coller")
        assertEquals("collée, donc enregistrée", key, prefs.apiKey)
        repeat(100) { if (!a.shown().contains("Clé valide")) { Thread.sleep(20); ShadowLooper.idleMainLooper() } }
        assertTrue("Daniel vérifie sans qu'on le demande", (a.tagged("param_cle_etat") as TextView).text.startsWith("Clé valide"))
        assertTrue(a.tagged("param_verifier")!!.isShown)
        assertTrue(a.shown().contains("Prête : Gemini"))
    }

    @Test fun choosingAnAiOnlyShowsWhenThereIsAChoice() {
        prefs.apiKey = "AQ." + "Ab1cD2eF3gH4iJ5kL6mN7oP8qR9sT0uV_wX"
        assertFalse(open(SettingsActivity.Page.AI).shown().contains("Laquelle utiliser ?"))
        prefs.setPaidKey(prefs.paidProvider, "sk-" + "abcdefghijklmnopqrstuvwxyz")
        assertTrue(open(SettingsActivity.Page.AI).shown().contains("Laquelle utiliser ?"))
        prefs.setPaidKey(prefs.paidProvider, ""); prefs.aiMode = "local"
        assertTrue("un choix déjà fait peut toujours être changé", open(SettingsActivity.Page.AI).shown().contains("Laquelle utiliser ?"))
    }

    @Test fun theGuideOpensOnTheAiPage() {
        val i = Intent(app, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_GEMINI_GUIDE, true)
        val a = Robolectric.buildActivity(SettingsActivity::class.java, i).also { screens.add(it) }.setup().get()
        assertTrue(a.shown().contains("Ouvrir Google AI Studio")); assertNotNull(a.tagged("param_coller"))
    }
}
