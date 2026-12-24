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

    /** L'utilisateur part dans une autre appli, y fait [there], puis revient. */
    private fun leaveAndReturn(there: () -> Unit = {}) = screens.last().run {
        pause().stop(); there(); restart().start().resume().visible().windowFocusChanged(true); ShadowLooper.idleMainLooper()
    }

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

    /** Allumé ne veut pas dire prêt : l'écran dit ce qui manque, avec le bouton qui le règle, puis se tait une fois que c'est fait. */
    @Test fun aSwitchSaysWhatItStillNeeds() {
        val a = open(SettingsActivity.Page.VOICE)
        assertTrue(a.shown().contains("Daniel ne t'entend pas encore : il lui faut le micro."))
        assertTrue("la bulle est allumée par défaut", a.tagged("param_voix_bulle")!!.isShown)
        assertFalse("rien à dire d'un réglage éteint", a.tagged("param_voix_demarrage")!!.isShown)
        texts(a.window.decorView).filterIsInstance<Switch>().first { it.text.startsWith("Démarrer Daniel avec") }.performClick()
        assertTrue("dès qu'il est allumé", a.tagged("param_voix_demarrage")!!.isShown)

        leaveAndReturn {
            shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
            val me = android.content.ComponentName(app, ControlService::class.java).flattenToString()
            android.provider.Settings.Secure.putString(app.contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, me)
        }
        assertFalse(a.shown().contains("ne t'entend pas"))
        assertTrue("il reste à le démarrer", a.tagged("param_voix_demarrer")!!.isShown)
        assertFalse("la bulle passe par le contrôle de l'écran", a.tagged("param_voix_bulle")!!.isShown)
        assertFalse(a.tagged("param_voix_demarrage")!!.isShown)
    }

    @Test fun everyPermissionIsListedWithWhatItIsFor() {
        val shown = open(SettingsActivity.Page.ACCESS).shown()
        assertTrue(shown.contains("Caméra")); assertTrue(shown.contains("pour lire, traduire et décrire ce que tu vises"))
        listOf("Photos, vidéos et musique" to Edition.ALL_FILES, "Tous les fichiers" to Edition.ALL_FILES, "Données d'utilisation" to Edition.APP_USAGE, "Position" to Edition.LOCATION)
            .forEach { (name, wanted) -> assertEquals("$name : seulement si cette édition s'en sert", wanted, shown.contains(name)) }
    }

    @Test fun whatGoesOnlineIsSaidPlainly() {
        val shown = open(SettingsActivity.Page.PRIVACY).shown()
        assertTrue(shown.contains("Le mot « Daniel » est reconnu sur ton téléphone."))
        assertTrue(shown.contains("reconnaissance vocale d'Android")); assertTrue(shown.contains("qui peut la traiter sur internet"))
        assertTrue(shown.contains(if (Edition.AUTONOMOUS_AI) "pendant une tâche, le texte de l'écran" else "le nom des boutons à l'écran, avec son image s'ils n'en ont pas"))
    }

    /** Dans Google AI Studio, Daniel n'est plus à l'écran : l'étape suivante reste en notification, et la clé copiée est proposée au retour. */
    @Test fun theNextStepFollowsIntoTheBrowser() {
        val a = open(SettingsActivity.Page.AI)
        assertFalse("sans IA, il n'y a rien à couper", a.tagged("param_ia_active")!!.isShown)
        val nm = app.getSystemService(android.app.NotificationManager::class.java)
        fun help() = shadowOf(nm).allNotifications.filter { it.extras.getString(android.app.Notification.EXTRA_TEXT).orEmpty().contains("Create API key") }
        a.tagged("param_studio")!!.performClick()
        assertEquals(GeminiKey.URL, shadowOf(a).nextStartedActivity.dataString)
        assertEquals(GeminiKey.NEXT, ShadowToast.getTextOfLatestToast())
        assertEquals(1, help().size)
        assertEquals("un appui ramène ici", SettingsActivity::class.java.name, shadowOf(help().single().contentIntent).savedIntent.component!!.className)

        val key = "AQ." + "Zz1cD2eF3gH4iJ5kL6mN7oP8qR9sT0uV_wX-yZ1aB2cD3eF4gH5iJ"
        leaveAndReturn { copy(key) }
        assertTrue("l'étape est faite", help().isEmpty())
        val d = org.robolectric.shadows.ShadowAlertDialog.getLatestDialog() as android.app.AlertDialog
        assertEquals("Utiliser la clé copiée ?", shadowOf(d).title.toString())
        d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick(); ShadowLooper.idleMainLooper()
        assertEquals(key, prefs.apiKey); assertTrue(a.tagged("param_ia_active")!!.isShown)

        // Une clé en place : plus aucun coup d'œil au presse-papiers, sauf en revenant de Google AI Studio avec une nouvelle
        org.robolectric.shadows.ShadowDialog.reset()
        val other = key.dropLast(3) + "abc"
        leaveAndReturn { copy(other) }
        assertNull(org.robolectric.shadows.ShadowAlertDialog.getLatestDialog())
        a.tagged("param_studio")!!.performClick()
        leaveAndReturn()
        assertTrue(shadowOf(org.robolectric.shadows.ShadowAlertDialog.getLatestDialog() as android.app.AlertDialog).message.contains("à la place de l'ancienne"))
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
